package com.taczbastion.client.screen;

import com.taczbastion.entity.LinkedDummyConfig;
import com.taczbastion.network.BastionNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * 痛感链接测试人偶战术终端配置界面（与模组 BastionConfigScreen 视觉同化）：
 * - 左侧：目标玩家绑定、反馈模式（纯反馈0伤害/缩放伤害+反馈/仅伤害）、延迟毫秒、伤害倍率、单次上限、防致死锁血；
 * - 右侧（放置后打开）：人偶战术装备栏（战术头盔 / 防弹衣 / 弹挂），支持点击卸下或一键全部卸下。
 */
public class LinkedDummyConfigScreen extends Screen {
    private static final int COL_BG_DARK = 0xEC060A0F;
    private static final int COL_PANEL = 0xDE0B121B;
    private static final int COL_CARD_IDLE = 0xCC101A24;
    private static final int COL_CARD_HOVER = 0xEB162738;
    private static final int COL_CYAN = 0xFF38BDF8;
    private static final int COL_BORDER_IDLE = 0xFF1B3042;
    private static final int COL_AMBER = 0xFFF59E0B;
    private static final int COL_GREEN = 0xFF22C55E;
    private static final int COL_RED = 0xFFEF4444;
    private static final int COL_MUTED = 0xFF64748B;
    private static final int COL_TEXT = 0xFFE2E8F0;

    private static final int LEFT_COL_W = 240;
    private static final int GEAR_COL_W = 144;
    private static final int PANEL_H = 212;

    private final int entityId;
    private final boolean mainHand;

    private @Nullable UUID targetUuid;
    private String targetName;
    private int delayMs;
    private int damageScalePct;
    private float maxDamageCap;
    private int feedbackMode;
    private boolean nonLethal;
    private boolean forwardNonGunHits;

    private ItemStack dummyHelmet;
    private ItemStack dummyCarrier;
    private ItemStack dummyRig;

    private final List<PlayerInfo> onlinePlayers = new ArrayList<>();
    private int playerCycleIndex = 0;

    private TacButton modeBtn;
    private TacButton nonLethalBtn;
    private TacButton nonGunBtn;
    private TacButton cyclePlayerBtn;
    private final TacButton[] scaleStepBtns = new TacButton[4];
    private final GearSlotButton[] gearSlotBtns = new GearSlotButton[3];
    private TacButton unequipAllBtn;

    private int panelX;
    private int panelY;
    private int panelW;

    private LinkedDummyConfigScreen(
            int entityId,
            boolean mainHand,
            LinkedDummyConfig initial,
            ItemStack helmet,
            ItemStack carrier,
            ItemStack rig
    ) {
        super(Component.translatable("screen.tacz_bnb.linked_dummy.title"));
        this.entityId = entityId;
        this.mainHand = mainHand;
        LinkedDummyConfig cfg = initial != null ? initial.clamped() : LinkedDummyConfig.defaults();
        this.targetUuid = cfg.targetUuid();
        this.targetName = cfg.targetName();
        this.delayMs = cfg.delayMs();
        this.damageScalePct = cfg.damageScalePct();
        this.maxDamageCap = cfg.maxDamageCap();
        this.feedbackMode = cfg.feedbackMode();
        this.nonLethal = cfg.nonLethal();
        this.forwardNonGunHits = cfg.forwardNonGunHits();
        this.dummyHelmet = helmet == null ? ItemStack.EMPTY : helmet.copy();
        this.dummyCarrier = carrier == null ? ItemStack.EMPTY : carrier.copy();
        this.dummyRig = rig == null ? ItemStack.EMPTY : rig.copy();
    }

    public static void openForHeldItem(boolean mainHand, LinkedDummyConfig initial) {
        Minecraft.getInstance().setScreen(new LinkedDummyConfigScreen(
                -1, mainHand, initial, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY));
    }

    public static void openForEntity(
            int entityId,
            LinkedDummyConfig initial,
            ItemStack helmet,
            ItemStack carrier,
            ItemStack rig
    ) {
        Minecraft.getInstance().setScreen(new LinkedDummyConfigScreen(
                entityId, true, initial, helmet, carrier, rig));
    }

    public static void updateGearIfOpen(int entityId, ItemStack helmet, ItemStack carrier, ItemStack rig) {
        if (Minecraft.getInstance().screen instanceof LinkedDummyConfigScreen scr && scr.entityId == entityId) {
            scr.dummyHelmet = helmet == null ? ItemStack.EMPTY : helmet.copy();
            scr.dummyCarrier = carrier == null ? ItemStack.EMPTY : carrier.copy();
            scr.dummyRig = rig == null ? ItemStack.EMPTY : rig.copy();
            scr.refreshGearSlotButtons();
        }
    }

    private boolean hasPlacedEntity() {
        return this.entityId >= 0;
    }

    @Override
    protected void init() {
        super.init();
        this.onlinePlayers.clear();
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() != null) {
            for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
                if (info != null && info.getProfile() != null
                        && info.getProfile().getId() != null
                        && info.getProfile().getName() != null
                        && !info.getProfile().getName().isBlank()) {
                    this.onlinePlayers.add(info);
                }
            }
            this.onlinePlayers.sort(Comparator.comparing(info -> info.getProfile().getName().toLowerCase(Locale.ROOT)));
        }

        this.panelW = hasPlacedEntity() ? (LEFT_COL_W + GEAR_COL_W + 14) : (LEFT_COL_W + 20);
        this.panelX = (this.width - this.panelW) / 2;
        this.panelY = (this.height - PANEL_H) / 2;

        int x = this.panelX + 10;
        int btnW = hasPlacedEntity() ? (LEFT_COL_W - 10) : (this.panelW - 20);

        // 第1行：绑定自己 / 切换在线玩家 / 解绑
        int y = this.panelY + 40;
        int thirdW = (btnW - 6) / 3;
        addRenderableWidget(new TacButton(
                x, y, thirdW, 17,
                Component.translatable("screen.tacz_bnb.linked_dummy.bind_self"),
                COL_CYAN,
                this::bindSelf
        ));

        this.cyclePlayerBtn = addRenderableWidget(new TacButton(
                x + thirdW + 3, y, thirdW, 17,
                Component.translatable("screen.tacz_bnb.linked_dummy.cycle_player"),
                COL_CYAN,
                this::cycleOnlinePlayer
        ));
        boolean allowOthers = canLocalBindOthers();
        this.cyclePlayerBtn.active = allowOthers && !this.onlinePlayers.isEmpty();
        if (!allowOthers && this.targetUuid != null && mc.player != null
                && !this.targetUuid.equals(mc.player.getUUID())) {
            this.targetUuid = null;
            this.targetName = "";
        }

        addRenderableWidget(new TacButton(
                x + (thirdW + 3) * 2, y, thirdW, 17,
                Component.translatable("screen.tacz_bnb.linked_dummy.unbind"),
                COL_AMBER,
                () -> {
                    this.targetUuid = null;
                    this.targetName = "";
                }
        ));

        // 第2行：反馈模式切换
        y += 21;
        this.modeBtn = addRenderableWidget(new TacButton(
                x, y, btnW, 17,
                getModeLabel(),
                getModeAccent(),
                () -> {
                    this.feedbackMode = (this.feedbackMode + 1) % 3;
                    this.modeBtn.setMessage(getModeLabel());
                    this.modeBtn.setAccent(getModeAccent());
                    refreshScaleButtons();
                }
        ));

        // 第3行：伤害延迟（ms）
        y += 22;
        int stepW = 34;
        addRenderableWidget(new TacButton(x, y, stepW, 17, Component.literal("-500"), COL_CYAN, () -> adjustDelay(-500)));
        addRenderableWidget(new TacButton(x + stepW + 2, y, stepW, 17, Component.literal("-100"), COL_CYAN, () -> adjustDelay(-100)));
        addRenderableWidget(new TacButton(x + btnW - stepW * 2 - 2, y, stepW, 17, Component.literal("+100"), COL_CYAN, () -> adjustDelay(100)));
        addRenderableWidget(new TacButton(x + btnW - stepW, y, stepW, 17, Component.literal("+500"), COL_CYAN, () -> adjustDelay(500)));

        // 第4行：反馈伤害倍率（%）
        y += 21;
        this.scaleStepBtns[0] = addRenderableWidget(new TacButton(x, y, stepW, 17, Component.literal("-25%"), COL_CYAN, () -> adjustScale(-25)));
        this.scaleStepBtns[1] = addRenderableWidget(new TacButton(x + stepW + 2, y, stepW, 17, Component.literal("-10%"), COL_CYAN, () -> adjustScale(-10)));
        this.scaleStepBtns[2] = addRenderableWidget(new TacButton(x + btnW - stepW * 2 - 2, y, stepW, 17, Component.literal("+10%"), COL_CYAN, () -> adjustScale(10)));
        this.scaleStepBtns[3] = addRenderableWidget(new TacButton(x + btnW - stepW, y, stepW, 17, Component.literal("+25%"), COL_CYAN, () -> adjustScale(25)));
        refreshScaleButtons();

        // 第5行：单次伤害上限
        y += 21;
        addRenderableWidget(new TacButton(x, y, stepW, 17, Component.literal("-5.0"), COL_CYAN, () -> adjustCap(-5.0F)));
        addRenderableWidget(new TacButton(x + stepW + 2, y, stepW, 17, Component.literal("-1.0"), COL_CYAN, () -> adjustCap(-1.0F)));
        addRenderableWidget(new TacButton(x + btnW - stepW * 2 - 2, y, stepW, 17, Component.literal("+1.0"), COL_CYAN, () -> adjustCap(1.0F)));
        addRenderableWidget(new TacButton(x + btnW - stepW, y, stepW, 17, Component.literal("+5.0"), COL_CYAN, () -> adjustCap(5.0F)));

        // 第6行：防致死锁血 & 转发非枪械伤害
        y += 22;
        int halfW = (btnW - 4) / 2;
        this.nonLethalBtn = addRenderableWidget(new TacButton(
                x, y, halfW, 17,
                getNonLethalLabel(),
                this.nonLethal ? COL_GREEN : COL_RED,
                () -> {
                    this.nonLethal = !this.nonLethal;
                    this.nonLethalBtn.setMessage(getNonLethalLabel());
                    this.nonLethalBtn.setAccent(this.nonLethal ? COL_GREEN : COL_RED);
                }
        ));

        this.nonGunBtn = addRenderableWidget(new TacButton(
                x + halfW + 4, y, halfW, 17,
                getNonGunLabel(),
                this.forwardNonGunHits ? COL_GREEN : COL_MUTED,
                () -> {
                    this.forwardNonGunHits = !this.forwardNonGunHits;
                    this.nonGunBtn.setMessage(getNonGunLabel());
                    this.nonGunBtn.setAccent(this.forwardNonGunHits ? COL_GREEN : COL_MUTED);
                }
        ));

        // 底部：保存 / 取消
        y += 24;
        addRenderableWidget(new TacButton(
                x, y, halfW, 19,
                Component.translatable("screen.tacz_bnb.linked_dummy.save"),
                COL_GREEN,
                this::saveAndClose
        ));

        addRenderableWidget(new TacButton(
                x + halfW + 4, y, halfW, 19,
                Component.translatable("screen.tacz_bnb.linked_dummy.cancel"),
                COL_MUTED,
                this::onClose
        ));

        // 右侧：放置后的“人偶战术装备栏”
        if (hasPlacedEntity()) {
            int gx = this.panelX + LEFT_COL_W + 10;
            int gy = this.panelY + 40;
            int gw = GEAR_COL_W - 6;

            String[] slotNames = {
                    "curios.identifier.tactical_helmet",
                    "curios.identifier.plate_carrier",
                    "curios.identifier.chest_rig"
            };
            for (int i = 0; i < 3; i++) {
                final int slotIdx = i;
                this.gearSlotBtns[i] = addRenderableWidget(new GearSlotButton(
                        gx, gy + i * 38, gw, 34,
                        Component.translatable(slotNames[i]),
                        () -> sendGearAction(slotIdx)
                ));
            }
            this.unequipAllBtn = addRenderableWidget(new TacButton(
                    gx, gy + 3 * 38 + 4, gw, 19,
                    Component.translatable("screen.tacz_bnb.linked_dummy.unequip_all"),
                    COL_AMBER,
                    () -> sendGearAction(-1)
            ));
            refreshGearSlotButtons();
        }
    }

    private void sendGearAction(int slotIndex) {
        if (hasPlacedEntity()) {
            BastionNetwork.CHANNEL.sendToServer(
                    new BastionNetwork.C2SDummyGearActionPacket(this.entityId, slotIndex));
        }
    }

    private void refreshGearSlotButtons() {
        if (!hasPlacedEntity()) {
            return;
        }
        if (this.gearSlotBtns[0] != null) this.gearSlotBtns[0].setStack(this.dummyHelmet);
        if (this.gearSlotBtns[1] != null) this.gearSlotBtns[1].setStack(this.dummyCarrier);
        if (this.gearSlotBtns[2] != null) this.gearSlotBtns[2].setStack(this.dummyRig);
        if (this.unequipAllBtn != null) {
            this.unequipAllBtn.active = !this.dummyHelmet.isEmpty()
                    || !this.dummyCarrier.isEmpty()
                    || !this.dummyRig.isEmpty();
        }
    }

    private void refreshScaleButtons() {
        boolean enabled = this.feedbackMode != LinkedDummyConfig.MODE_FEEDBACK_ONLY;
        for (TacButton btn : this.scaleStepBtns) {
            if (btn != null) {
                btn.active = enabled;
            }
        }
    }

    private boolean canLocalBindOthers() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && LinkedDummyConfig.canBindOthers(mc.player);
    }

    private void bindSelf() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            this.targetUuid = mc.player.getUUID();
            this.targetName = mc.player.getGameProfile().getName();
        }
    }

    private void cycleOnlinePlayer() {
        if (!canLocalBindOthers() || this.onlinePlayers.isEmpty()) {
            return;
        }
        this.playerCycleIndex = (this.playerCycleIndex + 1) % this.onlinePlayers.size();
        PlayerInfo info = this.onlinePlayers.get(this.playerCycleIndex);
        this.targetUuid = info.getProfile().getId();
        String name = info.getProfile().getName();
        this.targetName = name != null ? name : "";
    }

    private void adjustDelay(int delta) {
        this.delayMs = Math.max(0, Math.min(5000, this.delayMs + delta));
    }

    private void adjustScale(int delta) {
        this.damageScalePct = Math.max(0, Math.min(200, this.damageScalePct + delta));
    }

    private void adjustCap(float delta) {
        this.maxDamageCap = Math.max(0.0F, Math.min(100.0F, Math.round((this.maxDamageCap + delta) * 10.0F) / 10.0F));
    }

    private int getModeAccent() {
        return switch (this.feedbackMode) {
            case LinkedDummyConfig.MODE_FEEDBACK_ONLY -> COL_CYAN;
            case LinkedDummyConfig.MODE_DAMAGE_ONLY -> COL_AMBER;
            default -> COL_GREEN;
        };
    }

    private Component getModeLabel() {
        String key = switch (this.feedbackMode) {
            case LinkedDummyConfig.MODE_FEEDBACK_ONLY -> "screen.tacz_bnb.linked_dummy.mode_feedback_only";
            case LinkedDummyConfig.MODE_DAMAGE_ONLY -> "screen.tacz_bnb.linked_dummy.mode_damage_only";
            default -> "screen.tacz_bnb.linked_dummy.mode_scaled";
        };
        return Component.translatable(key);
    }

    private Component getNonLethalLabel() {
        return Component.translatable(
                this.nonLethal
                        ? "screen.tacz_bnb.linked_dummy.non_lethal_on"
                        : "screen.tacz_bnb.linked_dummy.non_lethal_off"
        );
    }

    private Component getNonGunLabel() {
        return Component.translatable(
                this.forwardNonGunHits
                        ? "screen.tacz_bnb.linked_dummy.non_gun_on"
                        : "screen.tacz_bnb.linked_dummy.non_gun_off"
        );
    }

    private void saveAndClose() {
        Minecraft mc = Minecraft.getInstance();
        if (!canLocalBindOthers() && this.targetUuid != null && mc.player != null
                && !this.targetUuid.equals(mc.player.getUUID())) {
            this.targetUuid = null;
            this.targetName = "";
        }
        LinkedDummyConfig cfg = new LinkedDummyConfig(
                this.targetUuid,
                this.targetName,
                this.delayMs,
                this.damageScalePct,
                this.maxDamageCap,
                this.feedbackMode,
                this.nonLethal,
                this.forwardNonGunHits
        ).clamped();
        BastionNetwork.CHANNEL.sendToServer(
                new BastionNetwork.C2SSaveLinkedDummyConfigPacket(this.entityId, this.mainHand, cfg));
        onClose();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, this.width, this.height, COL_BG_DARK);

        // 主战术终端面板
        g.fill(this.panelX, this.panelY, this.panelX + this.panelW, this.panelY + PANEL_H, COL_PANEL);
        g.renderOutline(this.panelX, this.panelY, this.panelW, PANEL_H, COL_BORDER_IDLE);
        drawCornerBrackets(g, this.panelX, this.panelY, this.panelW, PANEL_H, COL_CYAN);

        // 顶部标题栏
        g.fill(this.panelX + 1, this.panelY + 1, this.panelX + this.panelW - 1, this.panelY + 20, 0xFF0F1926);
        g.fill(this.panelX + 1, this.panelY + 20, this.panelX + this.panelW - 1, this.panelY + 21, COL_CYAN);
        g.drawString(this.font, this.title, this.panelX + 10, this.panelY + 6, COL_TEXT, false);

        int leftAreaW = hasPlacedEntity() ? LEFT_COL_W : this.panelW;
        String boundText = (this.targetUuid != null && this.targetName != null && !this.targetName.isEmpty())
                ? Component.translatable("screen.tacz_bnb.linked_dummy.bound_status", this.targetName).getString()
                : Component.translatable("screen.tacz_bnb.linked_dummy.unbound_status").getString();
        int boundColor = (this.targetUuid != null) ? COL_CYAN : COL_AMBER;
        g.drawCenteredString(this.font, boundText, this.panelX + leftAreaW / 2, this.panelY + 26, boundColor);

        if (hasPlacedEntity()) {
            int divX = this.panelX + LEFT_COL_W + 4;
            g.fill(divX, this.panelY + 25, divX + 1, this.panelY + PANEL_H - 10, COL_BORDER_IDLE);
            g.drawCenteredString(
                    this.font,
                    Component.translatable("screen.tacz_bnb.linked_dummy.gear_header"),
                    this.panelX + LEFT_COL_W + 10 + (GEAR_COL_W - 6) / 2,
                    this.panelY + 26,
                    COL_CYAN
            );
        }

        super.render(g, mouseX, mouseY, partialTick);

        int centerX = this.panelX + 10 + (hasPlacedEntity() ? (LEFT_COL_W - 10) : (this.panelW - 20)) / 2;
        int row3Y = this.panelY + 40 + 21 + 22 + 5;
        String delayStr = this.delayMs == 0
                ? Component.translatable("screen.tacz_bnb.linked_dummy.delay_instant").getString()
                : Component.translatable("screen.tacz_bnb.linked_dummy.delay_ms", this.delayMs).getString();
        g.drawCenteredString(this.font, delayStr, centerX, row3Y, COL_TEXT);

        int row4Y = row3Y + 21;
        String scaleStr = this.feedbackMode == LinkedDummyConfig.MODE_FEEDBACK_ONLY
                ? Component.translatable("screen.tacz_bnb.linked_dummy.scale_disabled").getString()
                : Component.translatable("screen.tacz_bnb.linked_dummy.scale_pct", this.damageScalePct).getString();
        g.drawCenteredString(this.font, scaleStr, centerX, row4Y,
                this.feedbackMode == LinkedDummyConfig.MODE_FEEDBACK_ONLY ? COL_MUTED : COL_TEXT);

        int row5Y = row4Y + 21;
        String capStr = this.maxDamageCap <= 0.01F
                ? Component.translatable("screen.tacz_bnb.linked_dummy.cap_unlimited").getString()
                : Component.translatable("screen.tacz_bnb.linked_dummy.cap_value",
                        String.format("%.1f", this.maxDamageCap)).getString();
        g.drawCenteredString(this.font, capStr, centerX, row5Y, COL_TEXT);

        if (!canLocalBindOthers() && this.cyclePlayerBtn != null
                && mouseX >= this.cyclePlayerBtn.getX()
                && mouseX < this.cyclePlayerBtn.getX() + this.cyclePlayerBtn.getWidth()
                && mouseY >= this.cyclePlayerBtn.getY()
                && mouseY < this.cyclePlayerBtn.getY() + this.cyclePlayerBtn.getHeight()) {
            g.renderTooltip(
                    this.font,
                    Component.translatable("screen.tacz_bnb.linked_dummy.self_only_hint"),
                    mouseX,
                    mouseY
            );
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static void drawCornerBrackets(GuiGraphics g, int x, int y, int w, int h, int color) {
        TacticalUiWidgets.drawCornerBrackets(g, x, y, w, h, 6, color);
    }

    private final class TacButton extends AbstractButton {
        private final Runnable onClick;
        private int accent;

        private TacButton(int x, int y, int w, int h, Component msg, int accent, Runnable onClick) {
            super(x, y, w, h, msg);
            this.accent = accent;
            this.onClick = onClick;
        }

        public void setAccent(int accent) {
            this.accent = accent;
        }

        @Override
        public void playDownSound(SoundManager handler) {
            TacticalUiSounds.playButtonClick(handler, this.accent == COL_GREEN ? 0.98F : 1.05F);
        }

        @Override
        public void onPress() {
            this.onClick.run();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            boolean hovered = this.active && this.isHoveredOrFocused();
            int bg = !this.active ? 0x880B121B : (hovered ? COL_CARD_HOVER : COL_CARD_IDLE);
            int border = !this.active ? 0xFF13202E : (hovered ? this.accent : COL_BORDER_IDLE);

            g.fill(getX(), getY(), getX() + this.width, getY() + this.height, bg);
            g.renderOutline(getX(), getY(), this.width, this.height, border);
            if (this.active) {
                g.fill(getX(), getY() + 2, getX() + 2, getY() + this.height - 2, this.accent);
            }
            int textColor = !this.active ? COL_MUTED : (hovered ? 0xFFFFFFFF : COL_TEXT);
            g.drawCenteredString(font, getMessage(), getX() + this.width / 2, getY() + (this.height - 8) / 2, textColor);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    private final class GearSlotButton extends AbstractButton {
        private final Component slotTitle;
        private final Runnable onClick;
        private ItemStack stack = ItemStack.EMPTY;

        private GearSlotButton(int x, int y, int w, int h, Component slotTitle, Runnable onClick) {
            super(x, y, w, h, slotTitle);
            this.slotTitle = slotTitle;
            this.onClick = onClick;
        }

        public void setStack(ItemStack stack) {
            this.stack = stack == null ? ItemStack.EMPTY : stack;
        }

        @Override
        public void playDownSound(SoundManager handler) {
            TacticalUiSounds.playButtonToggle(handler, this.stack.isEmpty() ? 1.06F : 0.94F);
        }

        @Override
        public void onPress() {
            this.onClick.run();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            boolean hovered = this.isHoveredOrFocused();
            boolean occupied = !this.stack.isEmpty();
            int accent = occupied ? COL_CYAN : COL_MUTED;
            int bg = hovered ? COL_CARD_HOVER : COL_CARD_IDLE;
            int border = hovered ? accent : COL_BORDER_IDLE;

            g.fill(getX(), getY(), getX() + this.width, getY() + this.height, bg);
            g.renderOutline(getX(), getY(), this.width, this.height, border);
            g.fill(getX(), getY() + 2, getX() + 2, getY() + this.height - 2, accent);

            // 左侧 20x20 物品槽框
            int boxX = getX() + 6;
            int boxY = getY() + (this.height - 20) / 2;
            g.fill(boxX, boxY, boxX + 20, boxY + 20, 0xFF070C12);
            g.renderOutline(boxX, boxY, 20, 20, occupied ? COL_CYAN : 0xFF233547);

            if (occupied) {
                g.renderItem(this.stack, boxX + 2, boxY + 2);
                g.renderItemDecorations(font, this.stack, boxX + 2, boxY + 2);
            }

            int textX = boxX + 25;
            int maxTextW = this.width - 34;
            g.drawString(font, this.slotTitle, textX, getY() + 6, COL_MUTED, false);

            if (occupied) {
                String name = font.plainSubstrByWidth(this.stack.getHoverName().getString(), maxTextW);
                g.drawString(font, name, textX, getY() + 17, COL_TEXT, false);
                String actionHint = hovered
                        ? Component.translatable("screen.tacz_bnb.linked_dummy.click_unequip").getString()
                        : (this.stack.isDamageableItem()
                                ? (this.stack.getMaxDamage() - this.stack.getDamageValue()) + "/" + this.stack.getMaxDamage()
                                : "");
                if (!actionHint.isEmpty()) {
                    g.drawString(font, actionHint, textX, getY() + 27, hovered ? COL_AMBER : COL_GREEN, false);
                }
            } else {
                String emptyHint = hovered
                        ? Component.translatable("screen.tacz_bnb.linked_dummy.click_equip_hand").getString()
                        : Component.translatable("screen.tacz_bnb.linked_dummy.slot_empty").getString();
                g.drawString(font, emptyHint, textX, getY() + 19, hovered ? COL_CYAN : COL_MUTED, false);
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
