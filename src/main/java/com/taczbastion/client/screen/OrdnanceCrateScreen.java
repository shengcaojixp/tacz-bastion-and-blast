package com.taczbastion.client.screen;

import com.taczbastion.blast.BlastNetwork;
import com.taczbastion.blast.OrdnanceCrateBlock;
import com.taczbastion.menu.OrdnanceCrateMenu;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/**
 * 军用投掷物补给箱界面：
 * - 铁箱 3×6 / 钻石箱 3×9 整洁布局；
 * - 单格可存大堆叠数量，提供「一键补满」与「存入背包」按钮。
 */
public class OrdnanceCrateScreen extends BaseTacticalContainerScreen<OrdnanceCrateMenu> {
    private static final int COL_CARD_BG = 0xFF121720;
    private static final int COL_CYAN = 0xFF38BDF8;
    private static final int COL_AMBER = 0xFFF59E0B;
    private static final int COL_GREEN = 0xFF22C55E;
    private static final int COL_TEXT = 0xFFF1F5F9;
    private static final int COL_MUTED = 0xFF94A3B8;

    private Component feedbackText = null;
    private int feedbackColor = COL_MUTED;
    private long feedbackExpireMs = 0L;

    public OrdnanceCrateScreen(OrdnanceCrateMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = 196;
        this.imageHeight = 196;
        this.titleLabelX = 8;
        this.titleLabelY = 6;
        this.inventoryLabelX = 17;
        this.inventoryLabelY = 101;
    }

    public static void onServerFeedback(int containerId, int movedCount, byte action) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof OrdnanceCrateScreen screen && screen.getMenu().containerId == containerId) {
            screen.applyFeedback(movedCount, action);
        }
    }

    private void applyFeedback(int movedCount, byte action) {
        if (action == BlastNetwork.CRATE_ACTION_REFILL_POUCHES) {
            if (movedCount > 0) {
                this.feedbackText = Component.translatable("gui.tacz_bnb.crate.feedback.refilled", movedCount);
                this.feedbackColor = COL_GREEN;
            } else {
                this.feedbackText = Component.translatable("gui.tacz_bnb.crate.feedback.refill_none");
                this.feedbackColor = COL_AMBER;
            }
        } else {
            if (movedCount > 0) {
                this.feedbackText = Component.translatable("gui.tacz_bnb.crate.feedback.deposited", movedCount);
                this.feedbackColor = COL_CYAN;
            } else {
                this.feedbackText = Component.translatable("gui.tacz_bnb.crate.feedback.deposit_none");
                this.feedbackColor = COL_MUTED;
            }
        }
        this.feedbackExpireMs = Util.getMillis() + 2200L;
    }

    @Override
    protected void init() {
        super.init();
        int btnY = this.topPos + 80;
        this.addRenderableWidget(new TacticalCrateButton(
                this.leftPos + 12, btnY, 82, 16,
                Component.translatable("gui.tacz_bnb.crate.btn.refill"),
                true,
                () -> BlastNetwork.sendCrateActionToServer(this.menu.containerId, BlastNetwork.CRATE_ACTION_REFILL_POUCHES)
        ));
        this.addRenderableWidget(new TacticalCrateButton(
                this.leftPos + 102, btnY, 82, 16,
                Component.translatable("gui.tacz_bnb.crate.btn.deposit"),
                false,
                () -> BlastNetwork.sendCrateActionToServer(this.menu.containerId, BlastNetwork.CRATE_ACTION_DEPOSIT_BAG)
        ));
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;
        boolean isDiamond = this.menu.getTier() == OrdnanceCrateBlock.Tier.DIAMOND;
        int tierAccent = isDiamond ? COL_CYAN : COL_AMBER;

        TacticalUiWidgets.drawTerminalFrame(g, x, y, this.imageWidth, this.imageHeight);

        int bayX = x + 12;
        int bayY = y + 20;
        int bayW = 172;
        int bayH = 58;
        g.fill(bayX, bayY, bayX + bayW, bayY + bayH, COL_CARD_BG);
        g.renderOutline(bayX, bayY, bayW, bayH, isDiamond ? 0xFF28485E : 0xFF473A23);
        TacticalUiWidgets.drawCornerBrackets(g, bayX, bayY, bayW, bayH, 5, tierAccent);

        int crateCount = this.menu.getCrateSlotCount();
        for (Slot slot : this.menu.slots) {
            int fx = x + slot.x - 1;
            int fy = y + slot.y - 1;
            if (slot.index < crateCount) {
                boolean filled = slot.hasItem();
                g.fill(fx, fy, fx + 18, fy + 18, filled ? 0xDD111C28 : 0xCC080C12);
                int border = filled
                        ? (isDiamond ? 0xFF2B5972 : 0xFF6B5326)
                        : 0xFF1F2B38;
                g.renderOutline(fx, fy, 18, 18, border);
            } else {
                drawSlotFrame(g, fx, fy);
            }
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(this.font, this.title, this.titleLabelX, this.titleLabelY, COL_TEXT, false);

        if (this.feedbackText != null && Util.getMillis() < this.feedbackExpireMs) {
            String fb = TacticalUiWidgets.trimToWidth(this.font, this.feedbackText.getString(), 88);
            int fw = this.font.width(fb);
            g.drawString(this.font, fb, this.imageWidth - 8 - fw, this.titleLabelY, this.feedbackColor, false);
        }

        g.drawString(this.font, this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, COL_MUTED, false);

        g.pose().pushPose();
        g.pose().translate(0.0F, 0.0F, 200.0F);
        int crateCount = this.menu.getCrateSlotCount();
        for (int i = 0; i < crateCount; i++) {
            Slot slot = this.menu.slots.get(i);
            if (!slot.hasItem()) {
                continue;
            }
            int stored = this.menu.getStoredCount(i);
            if (stored <= 1) {
                continue;
            }
            String num = String.valueOf(stored);
            int tx = slot.x + 17 - this.font.width(num);
            int ty = slot.y + 9;
            g.drawString(this.font, num, tx, ty, 0xFFF8FAFC, true);
        }
        g.pose().popPose();
    }

    private final class TacticalCrateButton extends AbstractButton {
        private final boolean primary;
        private final Runnable onPressAction;

        TacticalCrateButton(int x, int y, int w, int h, Component message, boolean primary, Runnable onPressAction) {
            super(x, y, w, h, message);
            this.primary = primary;
            this.onPressAction = onPressAction;
        }

        @Override
        public void playDownSound(SoundManager handler) {
            if (this.primary) {
                TacticalUiSounds.playButtonConfirm(handler);
            } else {
                TacticalUiSounds.playButtonClick(handler, 1.00F);
            }
        }

        @Override
        public void onPress() {
            this.onPressAction.run();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            boolean hovered = this.isHoveredOrFocused();
            int bgTop = this.primary
                    ? (hovered ? 0xFF0284C7 : 0xFF0E4B68)
                    : (hovered ? 0xFF283545 : 0xFF151E28);
            int bgBot = this.primary
                    ? (hovered ? 0xFF0369A1 : 0xFF093247)
                    : (hovered ? 0xFF1A2532 : 0xFF0F161F);
            int border = this.primary ? COL_CYAN : (hovered ? COL_AMBER : 0xFF324354);

            int x0 = this.getX();
            int y0 = this.getY();
            g.fillGradient(x0, y0, x0 + this.width, y0 + this.height, bgTop, bgBot);
            g.renderOutline(x0, y0, this.width, this.height, border);
            if (this.primary) {
                g.fill(x0, y0, x0 + 3, y0 + this.height, COL_CYAN);
            }
            String txt = TacticalUiWidgets.trimToWidth(OrdnanceCrateScreen.this.font, this.getMessage().getString(), this.width - 8);
            g.drawCenteredString(OrdnanceCrateScreen.this.font, txt,
                    x0 + this.width / 2, y0 + (this.height - 8) / 2, 0xFFF8FAFC);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            this.defaultButtonNarrationText(output);
        }
    }
}
