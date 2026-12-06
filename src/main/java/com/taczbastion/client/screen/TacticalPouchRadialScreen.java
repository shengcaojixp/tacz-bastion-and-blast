package com.taczbastion.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import com.taczbastion.menu.BaseHeldItemMenu;
import com.taczbastion.network.BastionNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

import java.util.List;

/**
 * 长按 B 呼出的圆形战术装备轮盘界面：
 * 供玩家快速选择打开已穿戴的“弹挂携行袋”、“防弹衣携行”或“头盔改装”，松开按键或左键点击扇区即可打开。
 */
public class TacticalPouchRadialScreen extends BaseTacticalRadialScreen {
    public record PouchOption(BaseHeldItemMenu.ContainerTarget target, ItemStack stack, Component label, int filled, int total) {
        public int accentRgb() {
            return switch (target) {
                case EQUIPPED_CHEST_RIG -> 0xF59E0B;
                case EQUIPPED_HELMET -> 0x10B981;
                default -> 0x38BDF8;
            };
        }
    }

    private static final float INNER_RADIUS = 32.0F;
    private static final float OUTER_RADIUS = 96.0F;
    private static final float DEADZONE_RADIUS = 26.0F;

    private final List<PouchOption> options;
    private final InputConstants.Key triggerKey;
    private int hoveredIndex = -1;
    private boolean releasedOnce = false;

    public TacticalPouchRadialScreen(List<PouchOption> options, InputConstants.Key triggerKey) {
        super(Component.translatable("gui.tacz_bnb.radial.title"));
        this.options = options;
        this.triggerKey = triggerKey;
    }

    @Override
    public void tick() {
        super.tick();
        Minecraft mc = this.minecraft;
        if (mc == null || mc.player == null) {
            onClose();
            return;
        }
        if (triggerKey.getType() == InputConstants.Type.KEYSYM
                && !InputConstants.isKeyDown(mc.getWindow().getWindow(), triggerKey.getValue())) {
            if (!releasedOnce) {
                releasedOnce = true;
                confirmSelectionOrClose();
            }
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            updateHover(mouseX, mouseY);
            confirmSelectionOrClose();
            return true;
        }
        if (button == 1) {
            TacticalUiSounds.playRadialClose();
            onClose();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void confirmSelectionOrClose() {
        if (hoveredIndex >= 0 && hoveredIndex < options.size()) {
            PouchOption opt = options.get(hoveredIndex);
            TacticalUiSounds.playRadialConfirm();
            onClose();
            BastionNetwork.CHANNEL.sendToServer(new BastionNetwork.C2SOpenPouchMenuPacket(opt.target()));
        } else {
            TacticalUiSounds.playRadialClose();
            onClose();
        }
    }

    private void updateHover(double mouseX, double mouseY) {
        if (options.isEmpty()) {
            hoveredIndex = -1;
            return;
        }
        double cx = this.width / 2.0;
        double cy = this.height / 2.0;
        double dx = mouseX - cx;
        double dy = mouseY - cy;
        double dist = Math.hypot(dx, dy) / getResponsiveScale();
        if (dist < DEADZONE_RADIUS) {
            hoveredIndex = -1;
            return;
        }
        if (options.size() == 1) {
            hoveredIndex = 0;
            return;
        }
        double angle = Math.atan2(dy, dx);
        if (angle < 0) {
            angle += Math.PI * 2.0;
        }
        double sectorSpan = (Math.PI * 2.0) / options.size();
        double shifted = (angle + Math.PI / 2.0 + sectorSpan / 2.0) % (Math.PI * 2.0);
        int idx = (int) Math.floor(shifted / sectorSpan);
        hoveredIndex = Math.max(0, Math.min(options.size() - 1, idx));
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        updateHover(mouseX, mouseY);
        playHoverTickIfChanged(hoveredIndex, -1);

        float open = updateOpenProgress();
        float uiScale = getResponsiveScale();
        float scale = uiScale * (0.86F + 0.14F * open);
        float cx = this.width / 2.0F;
        float cy = this.height / 2.0F;
        int count = options.size();
        stepHoverWeights(count, hoveredIndex);
        float sectorSpan = (float) (Math.PI * 2.0 / Math.max(1, count));
        float gapRad = count > 1 ? 0.036F : 0.0F;

        guiGraphics.flush();
        Matrix4f mat = guiGraphics.pose().last().pose();
        int centerAccent = 0x38BDF8;
        beginColorPass();
        try {
            drawTacticalOuterTicks(mat, cx, cy, (OUTER_RADIUS + 8.0F) * scale, open * 0.85F);

            for (int i = 0; i < count; i++) {
                PouchOption opt = options.get(i);
                boolean hovered = (i == hoveredIndex);
                float hw = getHoverWeight(i);

                float popIn = 1.5F * hw;
                float popOut = 4.5F * hw;
                float rIn = (INNER_RADIUS + popIn) * scale;
                float rOut = (OUTER_RADIUS + popOut) * scale;

                float centerAngle = (float) (-Math.PI / 2.0 + i * sectorSpan);
                float startAngle = centerAngle - sectorSpan / 2.0F + gapRad;
                float endAngle = centerAngle + sectorSpan / 2.0F - gapRad;

                int accentRgb = opt.accentRgb();
                int fillAlpha = Math.round((186.0F + 42.0F * hw) * open);
                int fillColor = hovered || hw > 0.05F
                        ? mixTint(0x0B111E, accentRgb, 0.24F * hw, fillAlpha)
                        : ((fillAlpha << 24) | 0x0B111E);

                int outerAlpha = Math.round((110.0F + 145.0F * hw) * open);
                int borderColor = ((outerAlpha << 24) | (hw > 0.15F ? accentRgb : 0x334155));
                int innerEdgeColor = scaleAlpha(0x70475569, open);

                drawRingSector(mat, cx, cy, rIn, rOut, startAngle, endAngle, fillColor);
                drawRingSector(mat, cx, cy, rOut - 2.4F, rOut, startAngle, endAngle, borderColor);
                drawRingSector(mat, cx, cy, rIn, rIn + 1.0F, startAngle, endAngle, innerEdgeColor);
            }

            if (hoveredIndex >= 0 && hoveredIndex < count) {
                centerAccent = options.get(hoveredIndex).accentRgb();
            }
            drawCenterHudDisc(mat, cx, cy, (INNER_RADIUS - 3.5F) * scale, mouseX, mouseY, hoveredIndex >= 0, centerAccent, open);
        } finally {
            endColorPass();
        }

        // 物品图标与扇区文字
        for (int i = 0; i < count; i++) {
            PouchOption opt = options.get(i);
            float hw = getHoverWeight(i);
            float centerAngle = (float) (-Math.PI / 2.0 + i * sectorSpan);
            float midRadius = ((INNER_RADIUS + OUTER_RADIUS) * 0.5F + 2.5F * hw) * scale;
            float ix = cx + (float) Math.cos(centerAngle) * midRadius;
            float iy = cy + (float) Math.sin(centerAngle) * midRadius;

            renderScaledItem(guiGraphics, opt.stack(), ix, iy - 6.0F * uiScale, (1.0F + 0.16F * hw) * uiScale);
            int textAlpha = Math.max(24, Math.round(255.0F * open));
            int labelCol = (textAlpha << 24) | (i == hoveredIndex ? 0xF8FAFC : 0xCBD5E1);
            drawCenteredScaled(guiGraphics, opt.label(), ix, iy + 6.0F * uiScale, uiScale, labelCol);

            String capText = opt.filled() + "/" + opt.total();
            int capRgb = opt.filled() >= opt.total() && opt.total() > 0
                    ? 0x4ADE80
                    : (opt.filled() > 0 ? 0xFBBF24 : 0x64748B);
            drawCenteredScaled(guiGraphics, Component.literal(capText), ix, iy + 16.0F * uiScale, uiScale, (textAlpha << 24) | capRgb);
        }

        // 中心容量进度条（悬停时展示）
        if (hoveredIndex >= 0 && hoveredIndex < count && open > 0.55F) {
            PouchOption cur = options.get(hoveredIndex);
            int barW = Math.round(30 * uiScale);
            int barH = Math.max(2, Math.round(3 * uiScale));
            int bx = Math.round(cx - barW * 0.5F);
            int by = Math.round(cy + 4.0F * uiScale);
            float ratio = cur.total() > 0 ? Math.min(1.0F, (float) cur.filled() / cur.total()) : 0.0F;
            int fillW = Math.round(barW * ratio);
            guiGraphics.fill(bx, by, bx + barW, by + barH, 0xCC1E293B);
            if (fillW > 0) {
                guiGraphics.fill(bx, by, bx + fillW, by + barH, (0xFF << 24) | centerAccent);
            }
            String pct = cur.filled() + "/" + cur.total();
            drawCenteredScaled(guiGraphics, Component.literal(pct), cx, cy - 8.0F * uiScale, uiScale, 0xFFF8FAFC);
        }

        int hintAlpha = Math.max(24, Math.round(180.0F * open));
        drawCenteredScaled(guiGraphics,
                Component.translatable("gui.tacz_bnb.radial.hint"),
                cx, cy + (OUTER_RADIUS + 18.0F) * scale, uiScale, (hintAlpha << 24) | 0x94A3B8);

        super.render(guiGraphics, mouseX, mouseY, partialTick);
    }

    private void drawCenteredScaled(GuiGraphics g, Component text, float x, float y, float textScale, int color) {
        Component styled = TacticalUiWidgets.uiText(text);
        g.pose().pushPose();
        g.pose().translate(x, y, 0.0F);
        g.pose().scale(textScale, textScale, 1.0F);
        g.drawCenteredString(this.font, styled, 0, -1, color);
        g.pose().popPose();
    }

    private static int mixTint(int baseRgb, int accentRgb, float t, int alpha) {
        int br = (baseRgb >> 16) & 0xFF;
        int bg = (baseRgb >> 8) & 0xFF;
        int bb = baseRgb & 0xFF;
        int ar = (accentRgb >> 16) & 0xFF;
        int ag = (accentRgb >> 8) & 0xFF;
        int ab = accentRgb & 0xFF;
        int r = Math.round(br + (ar - br) * t);
        int g = Math.round(bg + (ag - bg) * t);
        int b = Math.round(bb + (ab - bb) * t);
        return (alpha << 24) | (r << 16) | (g << 8) | b;
    }
}
