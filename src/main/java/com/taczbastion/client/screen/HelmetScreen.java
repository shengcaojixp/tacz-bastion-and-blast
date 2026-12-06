package com.taczbastion.client.screen;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockModel;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.taczbastion.BastionConfig;
import com.taczbastion.client.HelmetInspectController;
import com.taczbastion.client.model.ArmorModelPoseHelper;
import com.taczbastion.client.model.BedrockModelManager;
import com.taczbastion.client.model.HelmetMountProfile;
import com.taczbastion.client.renderer.HelmetModuleRenderer;
import com.taczbastion.item.HelmetModuleSpec;
import com.taczbastion.item.HelmetStorage;
import com.taczbastion.item.TacticalHelmetItem;
import com.taczbastion.menu.BaseHeldItemMenu;
import com.taczbastion.menu.HelmetMenu;
import com.taczbastion.network.BastionNetwork;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * 战术头盔 3D 模块化改装终端（对齐 PlateCarrierScreen 蓝图与快装体验）：
 * - 左侧：全高深空战术蓝图 3D 展示台（左键拖拽 360° 旋转、滚轮缩放、点击菱形节点自动聚焦；有可翻折配件时右上角提供极简展开/收起预览）；
 * - 右侧上方：紧凑 2×4 实体槽位条（支持直接拖入/拖出、右键快拆、点击切换选中部位）；
 * - 右侧中部：动态选中部位改装卡（当前已装+一键卸下 + 自动列出背包中所有适配配件，带图标且点击即装/替换，支持滚轮翻页）；
 * - 右侧下方：玩家背包（同步绿色角标提示适配配件，拖拽与点击快装无缝并存）。
 */
public class HelmetScreen extends BaseTacticalContainerScreen<HelmetMenu> {
    private static final int COL_OUTER = 0xFF0E1116;
    private static final int COL_PANEL = 0xFF1D222B;
    private static final int COL_HEADER = 0xFF14181F;
    private static final int COL_CARD_BG = 0xFF141922;
    private static final int COL_STAGE = 0xFF0B0F15;
    private static final int COL_BORDER = 0xFF334155;
    private static final int COL_CYAN = 0xFF38BDF8;
    private static final int COL_GREEN = 0xFF34D399;
    private static final int COL_AMBER = 0xFFF59E0B;
    private static final int COL_RED = 0xFFEF4444;
    private static final int COL_TEXT = 0xFFF1F5F9;
    private static final int COL_SUBTEXT = 0xFFCBD5E1;
    private static final int COL_MUTED = 0xFF64748B;

    private static final int STAGE_X = 6;
    private static final int STAGE_Y = 22;
    private static final int STAGE_W = 188;
    private static final int STAGE_H = 210;

    private static final int PANEL_X = 200;
    private static final int PANEL_W = 180;
    private static final int DOCK_Y = 22;
    private static final int DOCK_H = 50;
    private static final int CARD_Y = 75;
    private static final int CARD_H = 68;

    private static final int CELL_W = 43;
    private static final int CELL_H = 22;

    private static final String[] FULL_SLOT_LABELS = {
            "NVG 底座", "左侧导轨",
            "通讯耳机", "顶部频闪",
            "魔术贴章", "防护面罩",
            "右侧导轨", "后脑配重"
    };

    private static final String[] SHORT_SLOT_LABELS = {
            "夜视", "左轨",
            "耳机", "频闪",
            "贴章", "面罩",
            "右轨", "配重"
    };

    private record ProjectedNode(
            int slotIndex,
            String label,
            float screenX,
            float screenY,
            float depthZ,
            boolean equipped,
            float focusYaw,
            float focusPitch
    ) {
    }

    private record InventoryOption(int invSlot, ItemStack stack) {
    }

    private record HitRect(int x, int y, int w, int h, int actionValue) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final List<ProjectedNode> projectedNodes = new ArrayList<>();
    private final List<HitRect> cardButtons = new ArrayList<>();
    private final HelmetInspectOverlay inspectOverlay = new HelmetInspectOverlay();
    private HitRect scrollUpRect;
    private HitRect scrollDownRect;
    private HitRect previewToggleRect;
    private HitRect classicToImmersiveRect;
    private ItemStack hoveredCardStack = ItemStack.EMPTY;
    private Component hoveredDockTip = null;
    private List<Component> hoveredNodeTip = null;

    private boolean immersiveMode;
    private int selectedSlot = HelmetStorage.SLOT_NVG;
    private int listScrollOffset = 0;
    private boolean previewDeployed = false;

    private float viewYaw = -22.0F;
    private float viewPitch = 12.0F;
    private float targetYaw = -22.0F;
    private float targetPitch = 12.0F;
    private boolean autoRotating = false;
    private float zoomScale = 1.0F;
    private boolean draggingStage = false;

    public HelmetScreen(HelmetMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = 386;
        this.imageHeight = 238;
        this.titleLabelX = 8;
        this.titleLabelY = 6;
        this.inventoryLabelX = 209;
        this.inventoryLabelY = 146;

        // 默认选中首个受支持槽位，打开界面即可直接查看可用配件
        if (!menu.supportsSlot(this.selectedSlot)) {
            this.selectedSlot = 0;
            for (int i = 0; i < HelmetStorage.TOTAL_SLOTS; i++) {
                if (menu.supportsSlot(i)) {
                    this.selectedSlot = i;
                    break;
                }
            }
        }
        this.previewDeployed = isAnyFoldableDeployed(menu.getLiveHeldStack());
        this.immersiveMode = isHeldInHand() && BastionConfig.isImmersiveHelmetInspect();
    }

    public boolean isHeldInHand() {
        BaseHeldItemMenu.ContainerTarget target = this.menu.getTarget();
        return target == BaseHeldItemMenu.ContainerTarget.MAIN_HAND
                || target == BaseHeldItemMenu.ContainerTarget.OFF_HAND;
    }

    public boolean isImmersiveMode() {
        return this.immersiveMode;
    }

    boolean isPreviewDeployed() {
        return this.previewDeployed;
    }

    void togglePreviewDeployed() {
        this.previewDeployed = !this.previewDeployed;
    }

    void toggleImmersiveMode() {
        if (!isHeldInHand()) {
            this.immersiveMode = false;
            return;
        }
        this.immersiveMode = !this.immersiveMode;
        BastionConfig.setImmersiveHelmetInspect(this.immersiveMode);
        this.inspectOverlay.reset();
        this.draggingStage = false;
        if (this.immersiveMode) {
            HelmetInspectController.openSession(
                    resolveHeldHand(),
                    this.menu.getLiveHeldStack(),
                    computeSupportedSlotMask(),
                    this.previewDeployed
            );
        } else {
            HelmetInspectController.beginExit();
        }
    }

    private InteractionHand resolveHeldHand() {
        return this.menu.getTarget() == BaseHeldItemMenu.ContainerTarget.OFF_HAND
                ? InteractionHand.OFF_HAND
                : InteractionHand.MAIN_HAND;
    }

    private int computeSupportedSlotMask() {
        int mask = 0;
        for (int i = 0; i < HelmetStorage.TOTAL_SLOTS; i++) {
            if (this.menu.supportsSlot(i)) {
                mask |= (1 << i);
            }
        }
        return mask;
    }

    @Override
    protected void init() {
        super.init();
        TacticalUiNodes.resetAnimations();
        if (this.immersiveMode && (!HelmetInspectController.isActive() || HelmetInspectController.isExiting())) {
            this.inspectOverlay.reset();
            HelmetInspectController.openSession(
                    resolveHeldHand(),
                    this.menu.getLiveHeldStack(),
                    computeSupportedSlotMask(),
                    this.previewDeployed
            );
        }
    }

    @Override
    public void onClose() {
        if (this.immersiveMode && !HelmetInspectController.isEquipExiting()) {
            HelmetInspectController.beginExit();
        }
        super.onClose();
    }

    @Override
    public void removed() {
        if (this.immersiveMode && !HelmetInspectController.isEquipExiting()) {
            HelmetInspectController.beginExit();
        }
        super.removed();
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        if (this.immersiveMode) {
            float nx = (this.width > 1) ? ((mouseX / (float) this.width) - 0.5F) * 2.0F : 0.0F;
            float ny = (this.height > 1) ? ((mouseY / (float) this.height) - 0.5F) * 2.0F : 0.0F;
            HelmetInspectController.updateCursorNormalized(nx, ny);
            this.inspectOverlay.render(this, guiGraphics, this.font, mouseX, mouseY);
            return;
        }
        super.render(guiGraphics, mouseX, mouseY, partialTick);
    }

    private void selectSlot(int slotIndex, boolean focusCamera) {
        if (slotIndex < 0 || slotIndex >= HelmetStorage.TOTAL_SLOTS) {
            return;
        }
        if (this.selectedSlot != slotIndex) {
            this.selectedSlot = slotIndex;
            this.listScrollOffset = 0;
            this.cardButtons.clear();
            this.scrollUpRect = null;
            this.scrollDownRect = null;
        }
        if (focusCamera) {
            focusSlotAngle(slotIndex);
        }
    }

    private void focusSlotAngle(int slotIndex) {
        ItemStack helmet = menu.getLiveHeldStack();
        String modelKey = helmet.getItem() instanceof TacticalHelmetItem th ? th.getModelKey() : "";
        HelmetMountProfile profile = HelmetMountProfile.get(modelKey);
        for (HelmetMountProfile.NodeAnchor anchor : profile.railNodes()) {
            if (anchor.slotIndex() == slotIndex) {
                focusAngle(anchor.focusYaw(), anchor.focusPitch());
                return;
            }
        }
        if (profile.visorNode() != null && profile.visorNode().slotIndex() == slotIndex) {
            focusAngle(profile.visorNode().focusYaw(), profile.visorNode().focusPitch());
            return;
        }
        switch (slotIndex) {
            case HelmetStorage.SLOT_NVG, HelmetStorage.SLOT_VISOR -> focusAngle(-12.0F, 10.0F);
            case HelmetStorage.SLOT_LEFT_RAIL -> focusAngle(84.0F, 10.0F);
            case HelmetStorage.SLOT_RIGHT_RAIL -> focusAngle(-84.0F, 10.0F);
            case HelmetStorage.SLOT_HEADSET -> focusAngle(-78.0F, 10.0F);
            case HelmetStorage.SLOT_TOP_STROBE -> focusAngle(-20.0F, 42.0F);
            case HelmetStorage.SLOT_COUNTERWEIGHT -> focusAngle(176.0F, 12.0F);
            case HelmetStorage.SLOT_PATCH -> focusAngle(72.0F, 12.0F);
            default -> focusAngle(-22.0F, 12.0F);
        }
    }

    private void focusAngle(float yaw, float pitch) {
        this.targetYaw = yaw;
        this.targetPitch = pitch;
        this.autoRotating = true;
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (autoRotating) {
            float dy = Mth.wrapDegrees(targetYaw - viewYaw);
            float dp = targetPitch - viewPitch;
            viewYaw += dy * 0.24F;
            viewPitch += dp * 0.24F;
            if (Math.abs(dy) < 0.6F && Math.abs(dp) < 0.6F) {
                viewYaw = targetYaw;
                viewPitch = targetPitch;
                autoRotating = false;
            }
        }
    }

    @Override
    protected void renderBg(GuiGraphics guiGraphics, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;
        hoveredCardStack = ItemStack.EMPTY;
        hoveredDockTip = null;
        hoveredNodeTip = null;
        previewToggleRect = null;
        classicToImmersiveRect = null;

        // 1. 主界面深空战术暗钢外框（与 PlateCarrierScreen 统一风格）
        TacticalUiWidgets.drawTerminalFrame(guiGraphics, x, y, imageWidth, imageHeight);

        // 2. 左侧全高 3D 战术蓝图展示台
        int sx = x + STAGE_X;
        int sy = y + STAGE_Y;
        TacticalUiWidgets.drawBlueprintStage(guiGraphics, sx, sy, STAGE_W, STAGE_H, 7);

        // 3. 右侧上方：紧凑 2×4 实体槽位背板
        int px = x + PANEL_X;
        int dockY = y + DOCK_Y;
        guiGraphics.fill(px, dockY, px + PANEL_W, dockY + DOCK_H, COL_CARD_BG);
        guiGraphics.renderOutline(px, dockY, PANEL_W, DOCK_H, COL_BORDER);

        // 绘制 8 个 2×4 槽位卡片 + 背包槽位框
        for (Slot slot : this.menu.slots) {
            if (slot.index < HelmetStorage.TOTAL_SLOTS) {
                renderDockCell(guiGraphics, x, y, slot, mouseX, mouseY);
            } else {
                int fx = x + slot.x - 1;
                int fy = y + slot.y - 1;
                drawSlotFrame(guiGraphics, fx, fy);
                if (selectedSlot >= 0 && selectedSlot < HelmetStorage.TOTAL_SLOTS
                        && !slot.getItem().isEmpty()
                        && menu.canPlaceInHelmetSlot(selectedSlot, slot.getItem())) {
                    guiGraphics.renderOutline(fx, fy, 18, 18, 0xAA34D399);
                    guiGraphics.fill(fx + 1, fy + 1, fx + 4, fy + 2, COL_GREEN);
                    guiGraphics.fill(fx + 1, fy + 1, fx + 2, fy + 4, COL_GREEN);
                }
            }
        }

        // 4. 渲染 3D 头盔舞台与节点
        renderHelmet3DStage(guiGraphics, sx, sy, mouseX, mouseY);

        // 5. 右侧中部：动态选中部位改装卡（置于 3D 舞台之后以复用 3DItems 光照状态）
        int cardY = y + CARD_Y;
        guiGraphics.fill(px, cardY, px + PANEL_W, cardY + CARD_H, COL_CARD_BG);
        guiGraphics.renderOutline(px, cardY, PANEL_W, CARD_H, COL_BORDER);
        guiGraphics.fill(px + 1, cardY + 1, px + PANEL_W - 1, cardY + 2, 0x5538BDF8);
        renderSelectedSlotCard(guiGraphics, px, cardY, mouseX, mouseY);

        // 6. 仅当已装配可翻折配件时，在舞台右上角渲染极简“展开/收起”开关
        ItemStack helmet = menu.getLiveHeldStack();
        if (hasFoldableModule(helmet)) {
            int bx = sx + STAGE_W - 36;
            int by = sy + 4;
            int bw = 32;
            int bh = 12;
            boolean hovered = mouseX >= bx && mouseX < bx + bw && mouseY >= by && mouseY < by + bh;
            int accent = previewDeployed ? COL_GREEN : COL_AMBER;
            guiGraphics.fill(bx, by, bx + bw, by + bh, hovered ? 0xE6162A3C : 0xCC0D1622);
            guiGraphics.renderOutline(bx, by, bw, bh, hovered ? accent : 0x99334155);
            guiGraphics.fill(bx, by + 2, bx + 2, by + bh - 2, accent);
            guiGraphics.drawCenteredString(this.font, previewDeployed ? "收起" : "展开",
                    bx + bw / 2 + 1, by + 2, hovered ? 0xFFFFFFFF : COL_TEXT);
            previewToggleRect = new HitRect(bx, by, bw, bh, 0);
        }
        if (isHeldInHand()) {
            int ix = sx + 4;
            int iy = sy + 4;
            int iw = 30;
            int ih = 12;
            boolean hovered = mouseX >= ix && mouseX < ix + iw && mouseY >= iy && mouseY < iy + ih;
            guiGraphics.fill(ix, iy, ix + iw, iy + ih, hovered ? 0xE614283A : 0xCC0D1622);
            guiGraphics.renderOutline(ix, iy, iw, ih, hovered ? COL_CYAN : 0x99334155);
            guiGraphics.fill(ix, iy + 2, ix + 2, iy + ih - 2, COL_CYAN);
            guiGraphics.drawCenteredString(this.font,
                    Component.translatable("gui.tacz_bnb.helmet_inspect.mode_immersive"),
                    ix + iw / 2 + 1, iy + 2, hovered ? 0xFFFFFFFF : COL_TEXT);
            classicToImmersiveRect = new HitRect(ix, iy, iw, ih, 0);
        }
    }

    private void renderDockCell(GuiGraphics g, int leftPos, int topPos, Slot slot, int mouseX, int mouseY) {
        int idx = slot.index;
        int cellX = leftPos + slot.x - 3;
        int cellY = topPos + slot.y - 3;
        boolean selected = idx == selectedSlot;
        boolean equipped = !slot.getItem().isEmpty();
        String lockKey = menu.getSlotLockReasonKey(idx);
        boolean locked = menu.isSlotHardLocked(idx) && !equipped;
        boolean hovered = mouseX >= cellX && mouseX < cellX + CELL_W && mouseY >= cellY && mouseY < cellY + CELL_H;

        int bg = selected ? 0xFF132638 : (locked ? 0xFF1B1115 : (hovered ? 0xFF1B2432 : 0xFF0F151E));
        int border = selected ? COL_CYAN : (locked ? 0xFF5C2329 : (hovered ? 0xFF475569 : 0xFF253244));
        g.fill(cellX, cellY, cellX + CELL_W, cellY + CELL_H, bg);
        g.renderOutline(cellX, cellY, CELL_W, CELL_H, border);

        if (equipped) {
            g.fill(cellX, cellY + 2, cellX + 2, cellY + CELL_H - 2, COL_GREEN);
        } else if (selected) {
            g.fill(cellX, cellY + 2, cellX + 2, cellY + CELL_H - 2, COL_CYAN);
        }

        // 左侧实体 18×18 槽位框
        int fx = leftPos + slot.x - 1;
        int fy = topPos + slot.y - 1;
        g.fill(fx, fy, fx + 18, fy + 18, locked ? 0x99160A0D : 0xCC090E15);
        g.renderOutline(fx, fy, 18, 18, selected ? 0xAA38BDF8 : (locked ? 0xFF5C2329 : 0xFF2A384B));
        if (locked) {
            g.fill(fx + 14, fy + 2, fx + 16, fy + 4, COL_RED);
        }

        // 右侧 2 字短标签
        int textColor = selected ? COL_CYAN : (locked ? 0xFF7F4A50 : (equipped ? COL_TEXT : COL_SUBTEXT));
        g.drawString(this.font, SHORT_SLOT_LABELS[idx], cellX + 22, cellY + 7, textColor, false);

        if (hovered) {
            if (equipped) {
                if (this.hoveredSlot != slot) {
                    hoveredCardStack = slot.getItem();
                }
            } else if (locked) {
                hoveredDockTip = Component.literal(FULL_SLOT_LABELS[idx] + " · ").withStyle(ChatFormatting.AQUA)
                        .append(Component.translatable(lockKey).withStyle(ChatFormatting.RED));
            } else {
                hoveredDockTip = Component.literal(FULL_SLOT_LABELS[idx]).withStyle(ChatFormatting.GRAY);
            }
        }
    }

    private void renderSelectedSlotCard(GuiGraphics g, int px, int py, int mouseX, int mouseY) {
        cardButtons.clear();
        scrollUpRect = null;
        scrollDownRect = null;

        int slotIdx = Mth.clamp(selectedSlot, 0, HelmetStorage.TOTAL_SLOTS - 1);
        ItemStack equipped = menu.getSlot(slotIdx).getItem();
        String lockKey = menu.getSlotLockReasonKey(slotIdx);
        boolean hardLocked = menu.isSlotHardLocked(slotIdx) && equipped.isEmpty();
        boolean partialRestrict = lockKey != null && !hardLocked && equipped.isEmpty();

        // 标题行：45° 矢量小菱形 + 槽位名
        TacticalUiNodes.drawHeaderDiamond(g, px + 8.5F, py + 8.0F, !equipped.isEmpty(), hardLocked);

        g.drawString(this.font, FULL_SLOT_LABELS[slotIdx], px + 16, py + 4, hardLocked ? COL_RED : COL_CYAN, false);

        // 当前已装栏（y = py + 15 .. py + 33）
        int curY = py + 15;
        int curW = PANEL_W - 8;
        if (hardLocked) {
            g.fill(px + 4, curY, px + 4 + curW, curY + 18, 0xFF221216);
            g.renderOutline(px + 4, curY, curW, 18, 0xFF7F1D1D);
            String reason = trimToWidth(Component.translatable(lockKey).getString(), curW - 10);
            g.drawString(this.font, reason, px + 8, curY + 5, 0xFFFCA5A5, false);
        } else if (partialRestrict) {
            g.fill(px + 4, curY, px + 4 + curW, curY + 18, 0xFF211A0C);
            g.renderOutline(px + 4, curY, curW, 18, COL_AMBER);
            String reason = trimToWidth(Component.translatable(lockKey).getString(), curW - 10);
            g.drawString(this.font, reason, px + 8, curY + 5, 0xFFFCD34D, false);
        } else if (equipped.isEmpty()) {
            g.fill(px + 4, curY, px + 4 + curW, curY + 18, 0xFF1A2230);
            g.renderOutline(px + 4, curY, curW, 18, 0xFF3B4A60);
            g.drawString(this.font, "空槽位", px + 8, curY + 5, 0xFF94A3B8, false);
        } else {
            boolean rowHover = mouseX >= px + 4 && mouseX < px + 4 + curW - 32
                    && mouseY >= curY && mouseY < curY + 18;
            if (rowHover) {
                hoveredCardStack = equipped;
            }
            g.fill(px + 4, curY, px + 4 + curW, curY + 18, rowHover ? 0xFF233246 : 0xFF1C2736);
            g.renderOutline(px + 4, curY, curW, 18, COL_GREEN);
            g.renderItem(equipped, px + 6, curY + 1);

            String label = buildItemDisplayName(equipped, curW - 58);
            g.drawString(this.font, label, px + 24, curY + 5, COL_TEXT, false);

            int btnX = px + PANEL_W - 34;
            int btnY = curY + 2;
            boolean btnHover = mouseX >= btnX && mouseX < btnX + 28 && mouseY >= btnY && mouseY < btnY + 14;
            g.fill(btnX, btnY, btnX + 28, btnY + 14, btnHover ? 0xFFDC2626 : 0xFF991B1B);
            g.drawCenteredString(this.font, "卸下", btnX + 14, btnY + 3, 0xFFFEE2E2);
            cardButtons.add(new HitRect(btnX, btnY, 28, 14, -1));
        }

        // 背包可用配件列表（y = py + 35 .. py + 66，最多展示 2 行带真实小图标 + 翻页）
        List<InventoryOption> options = hardLocked ? List.of() : collectCompatibleInventoryOptions(slotIdx);
        int maxVisible = 2;
        int maxScroll = Math.max(0, options.size() - maxVisible);
        listScrollOffset = Mth.clamp(listScrollOffset, 0, maxScroll);

        String rightHdr;
        int rightHdrCol;
        if (hardLocked) {
            rightHdr = "已锁定";
            rightHdrCol = COL_RED;
        } else if (maxScroll > 0) {
            rightHdr = (listScrollOffset + 1) + "-" + Math.min(options.size(), listScrollOffset + maxVisible) + "/" + options.size();
            rightHdrCol = COL_CYAN;
        } else if (!options.isEmpty()) {
            rightHdr = "可装 " + options.size();
            rightHdrCol = COL_GREEN;
        } else {
            rightHdr = "无适配";
            rightHdrCol = COL_MUTED;
        }
        int rwHdr = this.font.width(rightHdr);
        g.drawString(this.font, rightHdr, px + PANEL_W - rwHdr - 5, py + 4, rightHdrCol, false);

        if (options.isEmpty()) {
            if (!hardLocked) {
                g.drawCenteredString(this.font, "无可用配件",
                        px + PANEL_W / 2, py + 46, COL_MUTED);
            }
            return;
        }

        int rowH = 15;
        int rowW = PANEL_W - 8 - (maxScroll > 0 ? 12 : 0);
        for (int i = 0; i < Math.min(maxVisible, options.size() - listScrollOffset); i++) {
            InventoryOption opt = options.get(listScrollOffset + i);
            int rx = px + 4;
            int ry = py + 35 + i * (rowH + 1);
            boolean hover = mouseX >= rx && mouseX < rx + rowW && mouseY >= ry && mouseY < ry + rowH;
            if (hover) {
                hoveredCardStack = opt.stack();
            }
            g.fill(rx, ry, rx + rowW, ry + rowH, hover ? 0xFF0E7490 : 0xFF0F172A);
            g.renderOutline(rx, ry, rowW, rowH, hover ? COL_CYAN : COL_BORDER);

            // 0.75x 等比缩略物品图标（12×12，保持 3D 配件模型比例不压扁）
            PoseStack pose = g.pose();
            pose.pushPose();
            pose.translate(rx + 2, ry + 1.5F, 0.0F);
            pose.scale(0.75F, 0.75F, 0.75F);
            g.renderItem(opt.stack(), 0, 0);
            pose.popPose();

            String text = buildItemDisplayName(opt.stack(), rowW - 22);
            g.drawString(this.font, text, rx + 17, ry + 4, hover ? 0xFFFFFFFF : 0xFFE2E8F0, false);
            cardButtons.add(new HitRect(rx, ry, rowW, rowH, opt.invSlot()));
        }

        if (maxScroll > 0) {
            int sbX = px + PANEL_W - 14;
            int upY = py + 35;
            int dnY = py + 51;
            boolean canUp = listScrollOffset > 0;
            boolean canDn = listScrollOffset < maxScroll;
            boolean upHover = canUp && mouseX >= sbX && mouseX < sbX + 10 && mouseY >= upY && mouseY < upY + 15;
            boolean dnHover = canDn && mouseX >= sbX && mouseX < sbX + 10 && mouseY >= dnY && mouseY < dnY + 15;

            g.fill(sbX, upY, sbX + 10, upY + 15, upHover ? 0xFF0E7490 : 0xFF0F172A);
            g.renderOutline(sbX, upY, 10, 15, canUp ? (upHover ? COL_CYAN : 0xFF475569) : 0xFF1E293B);
            TacticalUiWidgets.drawScrollArrow(g, sbX + 5, upY + 6, true, canUp ? 0xFFE2E8F0 : 0xFF475569);

            g.fill(sbX, dnY, sbX + 10, dnY + 15, dnHover ? 0xFF0E7490 : 0xFF0F172A);
            g.renderOutline(sbX, dnY, 10, 15, canDn ? (dnHover ? COL_CYAN : 0xFF475569) : 0xFF1E293B);
            TacticalUiWidgets.drawScrollArrow(g, sbX + 5, dnY + 8, false, canDn ? 0xFFE2E8F0 : 0xFF475569);

            scrollUpRect = canUp ? new HitRect(sbX, upY, 10, 15, -1) : null;
            scrollDownRect = canDn ? new HitRect(sbX, dnY, 10, 15, -1) : null;
        }
    }

    private String buildItemDisplayName(ItemStack stack, int maxPx) {
        String suffix = "";
        HelmetModuleSpec spec = HelmetModuleSpec.of(stack);
        if (spec != null && spec.hasBattery()) {
            suffix = " " + HelmetStorage.getBatteryPercent(stack) + "%";
        }
        int suffixW = suffix.isEmpty() ? 0 : this.font.width(suffix);
        return trimToWidth(stack.getHoverName().getString(), Math.max(24, maxPx - suffixW)) + suffix;
    }

    private List<InventoryOption> collectCompatibleInventoryOptions(int slotIdx) {
        List<InventoryOption> list = new ArrayList<>();
        if (this.minecraft == null || this.minecraft.player == null) {
            return list;
        }
        Inventory inv = this.minecraft.player.getInventory();
        for (int i = 0; i < inv.items.size(); i++) {
            ItemStack st = inv.items.get(i);
            if (!st.isEmpty() && menu.canPlaceInHelmetSlot(slotIdx, st)) {
                list.add(new InventoryOption(i, st));
            }
        }
        return list;
    }

    static boolean hasFoldableModule(ItemStack helmet) {
        return !helmet.isEmpty() && (HelmetStorage.getEquippedNvgKey(helmet) != null
                || HelmetStorage.hasGoggles(helmet)
                || HelmetStorage.hasVisor(helmet));
    }

    private static boolean isAnyFoldableDeployed(ItemStack helmet) {
        if (helmet.isEmpty()) {
            return false;
        }
        return (HelmetStorage.getEquippedNvgKey(helmet) != null && HelmetStorage.isNvgActive(helmet))
                || (HelmetStorage.hasGoggles(helmet) && HelmetStorage.isGogglesDown(helmet))
                || (HelmetStorage.hasVisor(helmet) && HelmetStorage.isVisorDown(helmet));
    }

    @Override
    protected void renderLabels(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        ItemStack helmet = menu.getLiveHeldStack();

        // 顶部标题栏右侧：紧凑战术属性条（护甲 / 爆头 / 破片 / 可选电量）
        String statsText = "";
        if (helmet.getItem() instanceof TacticalHelmetItem th) {
            double totalArmor = th.getEffectiveArmorValue(helmet);
            int headshotPct = Math.round(th.getEffectiveHeadshotDamageReduction(helmet) * 100.0F);
            float blast = th.getBlastMitigation();
            ItemStack visorStack = HelmetStorage.getModule(helmet, HelmetStorage.SLOT_VISOR);
            HelmetModuleSpec visorSpec = HelmetModuleSpec.of(visorStack);
            if (visorSpec != null) {
                blast += visorSpec.visorBlastBonus();
            } else if (HelmetStorage.isGogglesDown(helmet)) {
                blast += 0.12F;
            }
            int blastPct = Math.round(Math.min(0.75F, blast) * 100.0F);
            StringBuilder sb = new StringBuilder();
            sb.append(String.format("护甲:%.1f  爆头:-%d%%  破片:-%d%%", totalArmor, headshotPct, blastPct));
            ItemStack cw = HelmetStorage.getModule(helmet, HelmetStorage.SLOT_COUNTERWEIGHT);
            HelmetModuleSpec cwSpec = HelmetModuleSpec.of(cw);
            if (cwSpec != null && cwSpec.hasBattery()) {
                sb.append("  电:").append(HelmetStorage.getBatteryPercent(cw)).append("%");
            }
            statsText = sb.toString();
            int sw = this.font.width(statsText);
            guiGraphics.drawString(this.font, statsText, this.imageWidth - sw - 8, 6, COL_CYAN, false);
        }

        // 顶部标题栏左侧：头盔名称（自动避让右侧属性）
        int maxTitleW = this.imageWidth - 24 - (statsText.isEmpty() ? 0 : this.font.width(statsText));
        String titleStr = trimToWidth(helmet.isEmpty() ? this.title.getString() : helmet.getHoverName().getString(),
                Math.max(60, maxTitleW));
        guiGraphics.drawString(this.font, titleStr, this.titleLabelX, this.titleLabelY, COL_TEXT, false);

        // 左侧 3D 舞台底部极简操作提示
        guiGraphics.drawCenteredString(this.font, "拖拽旋转 · 滚轮缩放 · 点击节点",
                STAGE_X + STAGE_W / 2, STAGE_Y + STAGE_H - 11, 0xFF7B8FA6);

        // 背包标题
        guiGraphics.drawString(this.font, this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, 0xFF9CA3AF, false);
    }

    @Override
    protected void renderTooltip(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        // 统一单一 Tooltip 出口，避免与 BaseTacticalContainerScreen.render() 叠加重影
        if (!hoveredCardStack.isEmpty()) {
            guiGraphics.renderTooltip(this.font, hoveredCardStack, mouseX, mouseY);
            return;
        }
        if (this.hoveredSlot != null && this.hoveredSlot.hasItem()) {
            super.renderTooltip(guiGraphics, mouseX, mouseY);
            return;
        }
        if (hoveredDockTip != null) {
            guiGraphics.renderTooltip(this.font, hoveredDockTip, mouseX, mouseY);
            return;
        }
        if (hoveredNodeTip != null) {
            guiGraphics.renderTooltip(this.font, hoveredNodeTip, Optional.empty(), mouseX, mouseY);
            return;
        }
        super.renderTooltip(guiGraphics, mouseX, mouseY);
    }

    private void renderHelmet3DStage(GuiGraphics guiGraphics, int stageX, int stageY, int mouseX, int mouseY) {
        ItemStack helmet = menu.getLiveHeldStack();
        String modelKey = (helmet.getItem() instanceof TacticalHelmetItem h) ? h.getModelKey() : "ops_core_fast_mt";
        BedrockModel model = BedrockModelManager.INSTANCE.getSharedModel(modelKey);
        if (model == null) {
            return;
        }
        ResourceLocation texture = BedrockModelManager.INSTANCE.getTexture(modelKey);

        ItemStack renderHelmet = helmet;
        if (!helmet.isEmpty() && hasFoldableModule(helmet)) {
            renderHelmet = helmet.copy();
            if (HelmetStorage.getEquippedNvgKey(renderHelmet) != null) HelmetStorage.setNvgActive(renderHelmet, previewDeployed);
            if (HelmetStorage.hasGoggles(renderHelmet)) HelmetStorage.setGogglesDown(renderHelmet, previewDeployed);
            if (HelmetStorage.hasVisor(renderHelmet)) HelmetStorage.setVisorDown(renderHelmet, previewDeployed);
        }
        ArmorModelPoseHelper.applyForStack(model, modelKey, renderHelmet);

        float cx = stageX + STAGE_W / 2.0F;
        float cy = stageY + STAGE_H / 2.0F + 6.0F;
        float modelScale = 152.0F * zoomScale;

        PoseStack poseStack = guiGraphics.pose();
        Matrix4f modelMatrix = null;
        guiGraphics.enableScissor(stageX + 1, stageY + 1, stageX + STAGE_W - 1, stageY + STAGE_H - 1);
        try {
            Lighting.setupForEntityInInventory();
            RenderSystem.enableDepthTest();

            poseStack.pushPose();
            try {
                poseStack.translate(cx, cy, 120.0F);
                poseStack.scale(modelScale, -modelScale, -modelScale);
                poseStack.mulPose(Axis.XP.rotationDegrees(viewPitch));
                poseStack.mulPose(Axis.YP.rotationDegrees(viewYaw));
                poseStack.translate(0.0F, -4.5F / 16.0F, 0.0F);

                modelMatrix = new Matrix4f(poseStack.last().pose());

                MultiBufferSource.BufferSource bufferSource = Minecraft.getInstance().renderBuffers().bufferSource();
                model.renderToBuffer(
                        poseStack,
                        bufferSource.getBuffer(RenderType.entityCutoutNoCull(texture)),
                        LightTexture.FULL_BRIGHT,
                        OverlayTexture.NO_OVERLAY
                );
                HelmetModuleRenderer.renderHelmetModules(
                        poseStack, bufferSource, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, renderHelmet
                );
                bufferSource.endBatch();
            } finally {
                poseStack.popPose();
            }
        } finally {
            RenderSystem.disableDepthTest();
            Lighting.setupFor3DItems();
            guiGraphics.disableScissor();
        }

        // 计算并绘制纤细 3D 菱形改装节点
        computeProjectedNodes(helmet, modelMatrix);
        ProjectedNode hovered = findHoveredNode(mouseX, mouseY);
        poseStack.pushPose();
        try {
            poseStack.translate(0.0F, 0.0F, 205.0F);
            for (ProjectedNode node : projectedNodes) {
                ItemStack slotStack = HelmetStorage.getModule(helmet, node.slotIndex());
                String subLabel;
                if (!slotStack.isEmpty()) {
                    subLabel = slotStack.getHoverName().getString();
                } else {
                    String lockKey = menu.getSlotLockReasonKey(node.slotIndex());
                    subLabel = lockKey != null ? Component.translatable(lockKey).getString() : "未装配";
                }
                TacticalUiNodes.drawDiamondNode(
                        guiGraphics,
                        "helmet_" + node.slotIndex(),
                        node.screenX(),
                        node.screenY(),
                        node.equipped(),
                        hovered == node,
                        selectedSlot == node.slotIndex(),
                        node.label(),
                        subLabel,
                        stageX,
                        stageX + STAGE_W,
                        stageY,
                        stageY + STAGE_H
                );
            }
            if (hovered != null && hovered.slotIndex() != selectedSlot) {
                ItemStack installed = HelmetStorage.getModule(helmet, hovered.slotIndex());
                List<Component> tip = new ArrayList<>();
                tip.add(Component.literal(hovered.label()).withStyle(ChatFormatting.AQUA));
                if (!installed.isEmpty()) {
                    tip.add(installed.getHoverName().copy().withStyle(ChatFormatting.GREEN));
                } else {
                    String lockKey = menu.getSlotLockReasonKey(hovered.slotIndex());
                    tip.add(lockKey != null
                            ? Component.translatable(lockKey).withStyle(ChatFormatting.RED)
                            : Component.literal("未装配").withStyle(ChatFormatting.GRAY));
                }
                hoveredNodeTip = tip;
            }
        } finally {
            poseStack.popPose();
        }
    }

    private void computeProjectedNodes(ItemStack helmet, Matrix4f matrix) {
        projectedNodes.clear();
        String modelKey = helmet.getItem() instanceof TacticalHelmetItem th ? th.getModelKey() : "";
        HelmetMountProfile profile = HelmetMountProfile.get(modelKey);
        for (HelmetMountProfile.NodeAnchor anchor : profile.railNodes()) {
            if (menu.supportsSlot(anchor.slotIndex())) {
                addNode(anchor.slotIndex(), anchor.label(), matrix, anchor.x(), anchor.y(), anchor.z(),
                        HelmetStorage.hasModule(helmet, anchor.slotIndex()), anchor.focusYaw(), anchor.focusPitch());
            }
        }
        if (menu.supportsSlot(HelmetStorage.SLOT_VISOR) && profile.visorNode() != null) {
            HelmetMountProfile.NodeAnchor visor = profile.visorNode();
            addNode(visor.slotIndex(), visor.label(), matrix, visor.x(), visor.y(), visor.z(),
                    HelmetStorage.hasModule(helmet, visor.slotIndex()), visor.focusYaw(), visor.focusPitch());
        }
        projectedNodes.sort(Comparator.comparingDouble(ProjectedNode::depthZ));
    }

    private void addNode(int slotIndex, String label, Matrix4f matrix, float px, float py, float pz,
                         boolean equipped, float focusYaw, float focusPitch) {
        Vector4f v = new Vector4f(px / 16.0F, py / 16.0F, pz / 16.0F, 1.0F).mul(matrix);
        projectedNodes.add(new ProjectedNode(slotIndex, label, v.x(), v.y(), v.z(), equipped, focusYaw, focusPitch));
    }

    private ProjectedNode findHoveredNode(double mouseX, double mouseY) {
        ProjectedNode best = null;
        double bestDistSq = 10.5 * 10.5;
        float bestDepth = -Float.MAX_VALUE;
        for (ProjectedNode node : projectedNodes) {
            double dx = mouseX - node.screenX();
            double dy = mouseY - node.screenY();
            double distSq = dx * dx + dy * dy;
            if (distSq <= bestDistSq && (best == null || node.depthZ() > bestDepth + 0.05F || distSq < bestDistSq - 9.0)) {
                bestDistSq = distSq;
                bestDepth = node.depthZ();
                best = node;
            }
        }
        return best;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (this.immersiveMode) {
            this.inspectOverlay.mouseClicked(this, mouseX, mouseY, button);
            return true;
        }
        if (button == 0) {
            if (classicToImmersiveRect != null && classicToImmersiveRect.contains(mouseX, mouseY)) {
                TacticalUiSounds.playButtonClick(1.06F);
                toggleImmersiveMode();
                return true;
            }
            // 1. 舞台右上角展开/收起开关
            if (previewToggleRect != null && previewToggleRect.contains(mouseX, mouseY)) {
                this.previewDeployed = !this.previewDeployed;
                TacticalUiSounds.playButtonToggle(this.previewDeployed ? 1.06F : 0.94F);
                return true;
            }
            // 2. 改装卡翻页按钮
            if (scrollUpRect != null && scrollUpRect.contains(mouseX, mouseY)) {
                this.listScrollOffset = Math.max(0, this.listScrollOffset - 1);
                TacticalUiSounds.playButtonClick(1.12F);
                return true;
            }
            if (scrollDownRect != null && scrollDownRect.contains(mouseX, mouseY)) {
                this.listScrollOffset++;
                TacticalUiSounds.playButtonClick(0.95F);
                return true;
            }
            // 3. 改装卡内 [卸下] 或 背包可用配件一键装配
            for (HitRect rect : cardButtons) {
                if (rect.contains(mouseX, mouseY)) {
                    int actionSlot = rect.actionValue();
                    if (actionSlot < 0 || (this.minecraft != null && this.minecraft.player != null
                            && actionSlot < this.minecraft.player.getInventory().items.size())) {
                        BastionNetwork.CHANNEL.sendToServer(
                                new BastionNetwork.C2SRefitHelmetPacket(menu.containerId, selectedSlot, actionSlot));
                        cardButtons.clear();
                        scrollUpRect = null;
                        scrollDownRect = null;
                    }
                    return true;
                }
            }
            // 4. 3D 菱形节点点击选中并旋转聚焦
            ProjectedNode hit = findHoveredNode(mouseX, mouseY);
            if (hit != null) {
                selectSlot(hit.slotIndex(), false);
                TacticalUiNodes.triggerSelectAnim("helmet_" + hit.slotIndex());
                focusAngle(hit.focusYaw(), hit.focusPitch());
                TacticalUiSounds.playButtonClick(1.10F);
                return true;
            }
            // 5. 点击 2×4 槽位卡片区域（若点在右侧文字区，直接选中；若点在 18×18 实体槽位上则同步选中并保留原版拖拽能力）
            for (int i = 0; i < HelmetStorage.TOTAL_SLOTS; i++) {
                Slot slot = menu.getSlot(i);
                int cellX = this.leftPos + slot.x - 3;
                int cellY = this.topPos + slot.y - 3;
                if (mouseX >= cellX && mouseX < cellX + CELL_W && mouseY >= cellY && mouseY < cellY + CELL_H) {
                    selectSlot(i, true);
                    TacticalUiSounds.playButtonClick(1.04F);
                    boolean onSlotIcon = mouseX >= this.leftPos + slot.x - 1 && mouseX < this.leftPos + slot.x + 17
                            && mouseY >= this.topPos + slot.y - 1 && mouseY < this.topPos + slot.y + 17;
                    if (!onSlotIcon) {
                        return true;
                    }
                    break;
                }
            }
        }

        // 右键快捷装拆：空手右键 2×4 槽位立即卸下；选中槽位后右键背包匹配物品立即装配
        if (button == 1 && this.menu.getCarried().isEmpty() && this.hoveredSlot != null) {
            int sIdx = this.hoveredSlot.index;
            if (sIdx < HelmetStorage.TOTAL_SLOTS && !this.hoveredSlot.getItem().isEmpty()) {
                selectSlot(sIdx, false);
                BastionNetwork.CHANNEL.sendToServer(
                        new BastionNetwork.C2SRefitHelmetPacket(menu.containerId, sIdx, -1));
                return true;
            }
            if (sIdx >= HelmetStorage.TOTAL_SLOTS && selectedSlot >= 0 && selectedSlot < HelmetStorage.TOTAL_SLOTS) {
                ItemStack invStack = this.hoveredSlot.getItem();
                if (!invStack.isEmpty() && menu.canPlaceInHelmetSlot(selectedSlot, invStack)) {
                    int playerInvSlot = this.hoveredSlot.getSlotIndex();
                    BastionNetwork.CHANNEL.sendToServer(
                            new BastionNetwork.C2SRefitHelmetPacket(menu.containerId, selectedSlot, playerInvSlot));
                    return true;
                }
            }
        }

        int sx = this.leftPos + STAGE_X;
        int sy = this.topPos + STAGE_Y;
        if (button == 0 && mouseX >= sx && mouseX <= sx + STAGE_W && mouseY >= sy && mouseY <= sy + STAGE_H) {
            autoRotating = false;
            draggingStage = true;
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (this.immersiveMode) {
            this.inspectOverlay.mouseReleased(button);
            return true;
        }
        if (button == 0) {
            draggingStage = false;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (this.immersiveMode) {
            this.inspectOverlay.mouseDragged(button, dragX, dragY);
            return true;
        }
        if (draggingStage && button == 0) {
            viewYaw += (float) dragX * 0.9F;
            viewPitch = Mth.clamp(viewPitch + (float) dragY * 0.7F, -65.0F, 65.0F);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (this.immersiveMode) {
            if (this.inspectOverlay.mouseScrolled(mouseX, mouseY, delta)) {
                return true;
            }
            return super.mouseScrolled(mouseX, mouseY, delta);
        }
        int sx = this.leftPos + STAGE_X;
        int sy = this.topPos + STAGE_Y;
        if (mouseX >= sx && mouseX <= sx + STAGE_W && mouseY >= sy && mouseY <= sy + STAGE_H) {
            zoomScale = Mth.clamp(zoomScale + (float) delta * 0.1F, 0.65F, 1.85F);
            return true;
        }
        int cx = this.leftPos + PANEL_X;
        int cy = this.topPos + CARD_Y;
        if (mouseX >= cx && mouseX <= cx + PANEL_W && mouseY >= cy && mouseY <= cy + CARD_H) {
            if (delta > 0) {
                this.listScrollOffset = Math.max(0, this.listScrollOffset - 1);
            } else if (delta < 0) {
                this.listScrollOffset++;
            }
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (this.immersiveMode) {
            if (keyCode == 256 && this.shouldCloseOnEsc()) {
                this.onClose();
                return true;
            }
            if (this.minecraft != null && this.minecraft.options.keyInventory.matches(keyCode, scanCode)) {
                this.onClose();
                return true;
            }
            return false;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private String trimToWidth(String str, int maxPx) {
        return TacticalUiWidgets.trimToWidth(this.font, str, maxPx);
    }
}
