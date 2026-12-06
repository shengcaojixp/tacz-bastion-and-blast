package com.taczbastion.client.blast;

import com.mojang.blaze3d.platform.InputConstants;
import com.taczbastion.TaczBastionMod;
import com.taczbastion.blast.GrenadePouchBridge;
import com.taczbastion.blast.GrenadeSpec;
import com.taczbastion.client.screen.BaseTacticalRadialScreen;
import com.taczbastion.client.screen.TacticalUiSounds;
import com.taczbastion.client.screen.TacticalUiWidgets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.List;

/**
 * 长按 X 呼出的战术投掷物选择轮盘：
 * - 延续暗夜蓝 + 360° 战术刻度外环 + 中心指针 HUD 视觉体系；
 * - 按弹种类别配色（破片/进攻/温压=红橙，震撼/多响=冰蓝，烟雾/红外烟=翠绿/紫，燃烧/白磷/催泪=琥珀）；
 * - 展示 3D 投掷物图标、名称、副包快抽计数（琥珀徽标）与背包计数（灰蓝徽标），松开 X 或左键选定默认快捷投掷物，右键关闭。
 */
public class GrenadeRadialScreen extends BaseTacticalRadialScreen {
    private static final float INNER_RADIUS = 34.0F;
    private static final float DEADZONE_RADIUS = 24.0F;

    private final List<GrenadePouchBridge.GrenadeSummary> summaries;
    private final InputConstants.Key triggerKey;
    @Nullable
    private final String currentSelectedId;

    private int hoveredIndex = -1;
    private boolean releasedOnce = false;

    public GrenadeRadialScreen(
            List<GrenadePouchBridge.GrenadeSummary> summaries,
            InputConstants.Key triggerKey,
            @Nullable String currentSelectedId
    ) {
        super(Component.translatable("gui.tacz_bnb.grenade_radial.title"));
        this.summaries = summaries;
        this.triggerKey = triggerKey;
        this.currentSelectedId = currentSelectedId;
    }

    private float outerRadius() {
        int n = summaries.size();
        if (n <= 6) {
            return 98.0F;
        }
        return Math.min(122.0F, 98.0F + (n - 6) * 4.0F);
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
        if (hoveredIndex >= 0 && hoveredIndex < summaries.size()) {
            GrenadePouchBridge.GrenadeSummary chosen = summaries.get(hoveredIndex);
            GrenadeInputHandler.setSelectedGrenadeId(chosen.grenadeId());
            TacticalUiSounds.playRadialConfirm();
            Minecraft mc = this.minecraft;
            if (mc != null && mc.player != null) {
                mc.player.displayClientMessage(
                        Component.translatable("hud.tacz_bnb.grenade.selected", chosen.sample().getHoverName()),
                        true
                );
            }
        } else {
            TacticalUiSounds.playRadialClose();
        }
        onClose();
    }

    private void updateHover(double mouseX, double mouseY) {
        if (summaries.isEmpty()) {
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
        if (summaries.size() == 1) {
            hoveredIndex = 0;
            return;
        }
        double angle = Math.atan2(dy, dx);
        if (angle < 0.0) {
            angle += Math.PI * 2.0;
        }
        double sectorSpan = (Math.PI * 2.0) / summaries.size();
        double shifted = (angle + Math.PI / 2.0 + sectorSpan / 2.0) % (Math.PI * 2.0);
        int idx = (int) Math.floor(shifted / sectorSpan);
        hoveredIndex = Math.max(0, Math.min(summaries.size() - 1, idx));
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
        float outerR = outerRadius();
        int count = summaries.size();
        stepHoverWeights(count, hoveredIndex);
        float sectorSpan = (float) (Math.PI * 2.0 / Math.max(1, count));
        float gapRad = count > 1 ? Math.min(0.032F, sectorSpan * 0.08F) : 0.0F;

        guiGraphics.flush();
        Matrix4f mat = guiGraphics.pose().last().pose();
        int centerAccent = 0x38BDF8;
        beginColorPass();
        try {
            drawTacticalOuterTicks(mat, cx, cy, (outerR + 7.5F) * scale, open * 0.85F);

            for (int i = 0; i < count; i++) {
                GrenadePouchBridge.GrenadeSummary sum = summaries.get(i);
                boolean hovered = (i == hoveredIndex);
                boolean selected = sum.grenadeId().equals(currentSelectedId);
                float hw = getHoverWeight(i);

                float popIn = 1.4F * hw;
                float popOut = 4.6F * hw;
                float rIn = (INNER_RADIUS + popIn) * scale;
                float rOut = (outerR + popOut) * scale;

                float centerAngle = (float) (-Math.PI / 2.0 + i * sectorSpan);
                float startAngle = centerAngle - sectorSpan / 2.0F + gapRad;
                float endAngle = centerAngle + sectorSpan / 2.0F - gapRad;

                int accentRgb = categoryAccentRgb(GrenadeSpec.of(sum.grenadeId()));
                int fillAlpha = Math.round((186.0F + 44.0F * hw) * open);
                float tintMix = hovered || hw > 0.05F
                        ? (0.26F * hw + (selected ? 0.08F : 0.0F))
                        : (selected ? 0.10F : 0.0F);
                int fillColor = tintMix > 0.01F
                        ? mixTint(0x0B111E, accentRgb, tintMix, fillAlpha)
                        : ((fillAlpha << 24) | 0x0B111E);

                int outerAlpha = Math.round(((selected ? 185.0F : 115.0F) + 140.0F * hw) * open);
                int borderColor = (Math.min(255, outerAlpha) << 24)
                        | ((hw > 0.12F || selected) ? accentRgb : 0x334155);
                int innerEdgeColor = selected
                        ? (Math.round(210.0F * open) << 24) | accentRgb
                        : scaleAlpha(0x70475569, open);

                drawRingSector(mat, cx, cy, rIn, rOut, startAngle, endAngle, fillColor);
                drawRingSector(mat, cx, cy, rOut - 2.4F, rOut, startAngle, endAngle, borderColor);
                drawRingSector(mat, cx, cy, rIn, rIn + (selected ? 2.0F : 1.0F), startAngle, endAngle, innerEdgeColor);
            }

            if (hoveredIndex >= 0 && hoveredIndex < count) {
                centerAccent = categoryAccentRgb(GrenadeSpec.of(summaries.get(hoveredIndex).grenadeId()));
            } else if (currentSelectedId != null) {
                centerAccent = categoryAccentRgb(GrenadeSpec.of(currentSelectedId));
            }
            drawCenterHudDisc(mat, cx, cy, (INNER_RADIUS - 3.0F) * scale, mouseX, mouseY, hoveredIndex >= 0, centerAccent, open);
        } finally {
            endColorPass();
        }

        // 扇区 3D 图标、名称与副包/背包分级计数徽标
        int textAlpha = Math.max(24, Math.round(255.0F * open));
        float densityScale = count <= 6 ? 1.0F : (count <= 10 ? 0.88F : 0.78F);

        for (int i = 0; i < count; i++) {
            GrenadePouchBridge.GrenadeSummary sum = summaries.get(i);
            boolean hovered = (i == hoveredIndex);
            float hw = getHoverWeight(i);

            float centerAngle = (float) (-Math.PI / 2.0 + i * sectorSpan);
            float midRadius = ((INNER_RADIUS + outerR) * 0.50F + 2.4F * hw) * scale;
            float ix = cx + (float) Math.cos(centerAngle) * midRadius;
            float iy = cy + (float) Math.sin(centerAngle) * midRadius;

            float iconScale = (0.94F + 0.16F * hw) * densityScale * uiScale;
            renderScaledItem(guiGraphics, sum.sample(), ix, iy - 10.5F * densityScale * uiScale, iconScale);

            String rawName = sum.sample().getHoverName().getString();
            String compactName = abbreviate(rawName, count <= 6 ? 12 : 9);
            int nameCol = (textAlpha << 24) | (hovered ? 0xF8FAFC : 0xCBD5E1);
            drawTacticalCentered(guiGraphics, Component.literal(compactName),
                    ix, iy + 3.0F * densityScale * uiScale, 0.80F * densityScale * uiScale, nameCol);

            // 分离显示副包（琥珀色快抽）与背包（灰蓝色常规抽）计数徽标
            int pouch = sum.pouchCount();
            int bag = sum.bagCount();
            float badgeY = iy + 13.0F * densityScale * uiScale;
            float badgeScale = 0.72F * densityScale * uiScale;

            if (pouch > 0 && bag > 0) {
                Component pouchText = Component.translatable("gui.tacz_bnb.grenade_radial.pouch_badge", pouch);
                Component bagText = Component.translatable("gui.tacz_bnb.grenade_radial.bag_badge", bag);
                drawTacticalCentered(guiGraphics, pouchText, ix, badgeY, badgeScale, (textAlpha << 24) | 0xFBBF24);
                drawTacticalCentered(guiGraphics, bagText, ix, badgeY + 7.5F * densityScale * uiScale, badgeScale, (textAlpha << 24) | 0x94A3B8);
            } else if (pouch > 0) {
                Component pouchText = Component.translatable("gui.tacz_bnb.grenade_radial.pouch_badge", pouch);
                drawTacticalCentered(guiGraphics, pouchText, ix, badgeY, badgeScale, (textAlpha << 24) | 0xFBBF24);
            } else {
                Component bagText = Component.translatable("gui.tacz_bnb.grenade_radial.bag_badge", bag);
                drawTacticalCentered(guiGraphics, bagText, ix, badgeY, badgeScale, (textAlpha << 24) | 0x94A3B8);
            }
        }

        // 中心 HUD 信息：悬停时显示名称 + 掏雷耗时（快抽配色）+ 总数；死区显示标题
        if (hoveredIndex >= 0 && hoveredIndex < count) {
            GrenadePouchBridge.GrenadeSummary cur = summaries.get(hoveredIndex);
            int drawMs = cur.drawMs();
            int speedRgb = switch (cur.bestSource()) {
                case CHEST_RIG_UTILITY -> 0x4ADE80;
                case CARRIER_POUCH -> 0xFBBF24;
                case INVENTORY -> 0x94A3B8;
            };
            String shortTitle = abbreviate(cur.sample().getHoverName().getString(), 11);
            drawTacticalCentered(guiGraphics, Component.literal(shortTitle),
                    cx, cy - 9.5F * uiScale, 0.78F * uiScale, (textAlpha << 24) | 0xF8FAFC);
            drawTacticalCentered(guiGraphics,
                    Component.translatable("gui.tacz_bnb.grenade_radial.fast_draw", drawMs),
                    cx, cy + 0.5F * uiScale, 0.80F * uiScale, (textAlpha << 24) | speedRgb);
            int total = cur.totalCount();
            drawTacticalCentered(guiGraphics, Component.literal("x" + total),
                    cx, cy + 10.0F * uiScale, 0.80F * uiScale, (textAlpha << 24) | centerAccent);
        } else {
            drawTacticalCentered(guiGraphics,
                    Component.translatable("gui.tacz_bnb.grenade_radial.title"),
                    cx, cy - 1.0F * uiScale, 0.86F * uiScale, (textAlpha << 24) | 0xE2E8F0);
        }

        int hintAlpha = Math.max(24, Math.round(180.0F * open));
        drawTacticalCentered(guiGraphics,
                Component.translatable("gui.tacz_bnb.grenade_radial.hint"),
                cx, cy + (outerR + 17.5F) * scale, 0.84F * uiScale, (hintAlpha << 24) | 0x94A3B8);

        super.render(guiGraphics, mouseX, mouseY, partialTick);
    }

    private void drawTacticalCentered(GuiGraphics g, Component text, float x, float y, float textScale, int color) {
        Component styled = TacticalUiWidgets.uiText(text);
        g.pose().pushPose();
        g.pose().translate(x, y, 0.0F);
        g.pose().scale(textScale, textScale, 1.0F);
        g.drawCenteredString(this.font, styled, 0, -4, color);
        g.pose().popPose();
    }

    private static int categoryAccentRgb(@Nullable GrenadeSpec spec) {
        return spec == null ? 0x94A3B8 : spec.category().accentRgb();
    }

    private static String abbreviate(String s, int maxChars) {
        if (s == null || s.length() <= maxChars) {
            return s == null ? "" : s;
        }
        return s.substring(0, Math.max(1, maxChars - 1)) + "…";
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
