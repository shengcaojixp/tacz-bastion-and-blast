package com.taczbastion.client.screen;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/**
 * 3D 改装界面通用矢量战术菱形节点绘制器（被 HelmetScreen / PlateCarrierScreen / ChestRigScreen 共用）。
 * 特性：
 * 1) 45° 旋转亚像素（0.25x）矢量四向断口准星框，零发糊、零锯齿；
 * 2) 平滑阻尼缩放动效 + 悬停/选中外角标展开脉冲；
 * 3) 未装配态常态降噪小加号、已装配态双层空心菱框 + 发光菱核；
 * 4) 选中态 220ms 渐进 0.5px 极细两段式引导折线引出动效与双行军工短标签（支持装备态翡翠强调与上下左右边界自适应）。
 */
public final class TacticalUiNodes {
    private static final long LEADER_ANIM_MS = 220L;
    private static final int MAX_TAG_W = 82;

    private static final Map<String, Float> HOVER_ANIM = new HashMap<>();
    private static final Map<String, Long> SELECT_START_MS = new HashMap<>();
    private static final Map<String, Boolean> WAS_SELECTED = new HashMap<>();
    private static long lastFrameNs = System.nanoTime();
    private static float lastFrameDt = 0.016F;

    private TacticalUiNodes() {
    }

    public static void resetAnimations() {
        HOVER_ANIM.clear();
        SELECT_START_MS.clear();
        WAS_SELECTED.clear();
    }

    public static void triggerSelectAnim(@Nullable String nodeKey) {
        if (nodeKey != null) {
            SELECT_START_MS.put(nodeKey, Util.getMillis());
            WAS_SELECTED.put(nodeKey, true);
        }
    }

    public static void drawDiamondNode(
            GuiGraphics guiGraphics,
            float screenX,
            float screenY,
            boolean equipped,
            boolean hovered,
            boolean selected
    ) {
        drawDiamondNode(guiGraphics, null, screenX, screenY, equipped, hovered, selected, null, null, 0, 0, -1, -1);
    }

    public static void drawDiamondNode(
            GuiGraphics guiGraphics,
            @Nullable String nodeKey,
            float screenX,
            float screenY,
            boolean equipped,
            boolean hovered,
            boolean selected,
            @Nullable String selectedLabel,
            int stageLeft,
            int stageRight
    ) {
        drawDiamondNode(guiGraphics, nodeKey, screenX, screenY, equipped, hovered, selected,
                selectedLabel, null, stageLeft, stageRight, -1, -1);
    }

    public static void drawDiamondNode(
            GuiGraphics guiGraphics,
            @Nullable String nodeKey,
            float screenX,
            float screenY,
            boolean equipped,
            boolean hovered,
            boolean selected,
            @Nullable String selectedLabel,
            @Nullable String selectedSubLabel,
            int stageLeft,
            int stageRight,
            int stageTop,
            int stageBottom
    ) {
        long nowNs = System.nanoTime();
        // 同一帧内复用第一次计算的 dt，避免第 2 个起的所有节点动画被锁死在 0.001s
        if (nowNs - lastFrameNs > 500_000L) {
            lastFrameDt = Math.min(0.05F, Math.max(0.001F, (nowNs - lastFrameNs) / 1_000_000_000.0F));
            lastFrameNs = nowNs;
        }
        float dt = lastFrameDt;

        float anim = (hovered || selected) ? 1.0F : 0.0F;
        if (nodeKey != null) {
            float prev = HOVER_ANIM.getOrDefault(nodeKey, anim);
            float factor = 1.0F - (float) Math.exp(-14.0 * dt);
            anim = prev + (anim - prev) * factor;
            HOVER_ANIM.put(nodeKey, anim);

            boolean wasSel = WAS_SELECTED.getOrDefault(nodeKey, false);
            if (selected && !wasSel) {
                SELECT_START_MS.put(nodeKey, Util.getMillis());
            } else if (!selected && wasSel) {
                SELECT_START_MS.remove(nodeKey);
            }
            WAS_SELECTED.put(nodeKey, selected);
        }

        double phase = (System.currentTimeMillis() % 1800L) / 1800.0 * Math.PI * 2.0;
        float pulse = 0.5F + 0.5F * (float) Math.sin(phase);

        // 0.25x 亚像素单位：常态 15.5 -> 悬停/选中 19.0
        float halfF = 15.5F + anim * 3.5F;
        int half = Math.round(halfF);
        int border = 2; // 0.50 GUI px 极细锐利边框

        PoseStack pose = guiGraphics.pose();

        // 1) 45° 旋转战术菱形主体
        pose.pushPose();
        pose.translate(screenX, screenY, 0.0F);
        pose.mulPose(Axis.ZP.rotationDegrees(45.0F));
        pose.scale(0.25F, 0.25F, 1.0F);

        // 暗色半透明底（略微收进断口框内）
        guiGraphics.fill(-half + 2, -half + 2, half - 2, half - 2, 0xA80B121D);

        // 悬停/选中外角标展开 + 选中态呼吸脉冲
        if (anim > 0.02F) {
            float outerAlpha = selected
                    ? (0.28F + (1.0F - pulse) * 0.48F) * anim
                    : 0.36F * anim;
            float outerScale = selected
                    ? (1.16F + pulse * 0.28F)
                    : (1.10F + anim * 0.12F);
            int outerColor = selected
                    ? argb(outerAlpha, 0.22F, 0.74F, 0.97F)
                    : argb(outerAlpha, 0.85F, 0.94F, 1.0F);
            pose.pushPose();
            pose.scale(outerScale, outerScale, 1.0F);
            drawSegmentedDiamond(guiGraphics, half, border, 0.42F, outerColor);
            pose.popPose();
        }

        // 四向断口战术准星主框
        int frameColor;
        if (selected) {
            frameColor = argb(0.88F + pulse * 0.12F, 0.22F, 0.74F, 0.97F);
        } else if (hovered) {
            frameColor = argb(0.98F, 0.90F, 0.96F, 1.0F);
        } else if (equipped) {
            frameColor = argb(0.82F, 0.20F, 0.83F, 0.60F);
        } else {
            frameColor = argb(0.48F + pulse * 0.16F, 0.78F, 0.84F, 0.92F);
        }
        drawSegmentedDiamond(guiGraphics, half, border, 0.34F, frameColor);

        // 已装配态：双层精密小菱框 + 发光菱核
        if (equipped) {
            int innerFrameColor = selected
                    ? argb(0.85F, 0.48F, 0.86F, 1.0F)
                    : argb(0.82F, 0.28F, 0.88F, 0.68F);
            drawHollowSquare(guiGraphics, 8, 2, innerFrameColor);
            int pipColor = selected
                    ? argb(1.0F, 0.72F, 0.93F, 1.0F)
                    : argb(1.0F, 0.52F, 0.96F, 0.78F);
            guiGraphics.fill(-3, -3, 3, 3, pipColor);
        }
        pose.popPose();

        // 2) 未装配态：常态降噪小加号，悬停/选中时亮白略微展开
        if (!equipped) {
            int arm = Math.round(5.0F + anim * 2.0F); // 常态 2.5px 半臂，悬停 3.5px
            float plusAlpha = 0.55F + anim * 0.43F;
            int plusColor = selected
                    ? argb(1.0F, 0.55F, 0.88F, 1.0F)
                    : argb(plusAlpha, 0.92F, 0.95F, 0.99F);
            pose.pushPose();
            pose.translate(screenX, screenY, 0.0F);
            pose.scale(0.25F, 0.25F, 1.0F);
            guiGraphics.fill(-arm, -1, arm, 1, plusColor);
            guiGraphics.fill(-1, -arm, 1, arm, plusColor);
            pose.popPose();
        }

        // 3) 选中态 220ms 渐进引导折线与军工短标签（点击瞬间立即引出，不受自身悬停抑制）
        if (selected && selectedLabel != null && !selectedLabel.isEmpty() && stageRight > stageLeft) {
            float animP = 1.0F;
            if (nodeKey != null) {
                Long startMs = SELECT_START_MS.get(nodeKey);
                if (startMs != null) {
                    animP = Mth.clamp((Util.getMillis() - startMs) / (float) LEADER_ANIM_MS, 0.0F, 1.0F);
                }
            }
            drawSelectedLeaderTag(guiGraphics, screenX, screenY, equipped, selectedLabel, selectedSubLabel,
                    stageLeft, stageRight, stageTop, stageBottom, pulse, animP);
        }
    }

    /**
     * 为未选中的悬停节点在上方绘制统一战术青黑轻量浮标。
     */
    public static void drawHoverMicroTag(
            GuiGraphics g,
            float sx,
            float sy,
            Component label,
            int stageLeft,
            int stageRight,
            int stageTop
    ) {
        if (label == null || label.getString().isEmpty()) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        Component styled = TacticalUiWidgets.trimUiToWidth(font, label, MAX_TAG_W + 14);
        int tw = font.width(styled);
        int w = tw + 8;
        int h = 12;
        int tx = Mth.clamp(Math.round(sx - w * 0.5F), stageLeft + 4, Math.max(stageLeft + 4, stageRight - w - 4));
        int ty = Math.max(stageTop + 4, Math.round(sy - 21.0F));

        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(0.0F, 0.0F, 6.0F);
        g.fill(tx, ty, tx + w, ty + h, 0xE209111B);
        TacticalUiWidgets.drawOutline(g, tx, ty, w, h, 0xCC38BDF8);
        g.fill(tx, ty + 1, tx + 2, ty + h - 1, 0xFF38BDF8);
        g.drawString(font, styled, tx + 4, ty + 2, 0xFFF1F5F9, false);
        pose.popPose();
    }

    private static void drawSelectedLeaderTag(
            GuiGraphics g,
            float sx,
            float sy,
            boolean equipped,
            String label,
            @Nullable String subLabel,
            int stageLeft,
            int stageRight,
            int stageTop,
            int stageBottom,
            float pulse,
            float t
    ) {
        Font font = Minecraft.getInstance().font;
        boolean hasSub = subLabel != null && !subLabel.isEmpty();
        int maxTextW = MAX_TAG_W - 10;

        Component topComp = TacticalUiWidgets.trimUiToWidth(font, label, maxTextW);
        Component subComp = hasSub ? TacticalUiWidgets.trimUiToWidth(font, subLabel, maxTextW) : Component.empty();
        int widestText = Math.max(font.width(topComp), hasSub ? font.width(subComp) : 0);
        int tagW = Math.min(MAX_TAG_W, widestText + 11);
        int tagH = hasSub ? 22 : 13;

        boolean canRight = (sx + 18.0F + tagW) <= (stageRight - 4);
        boolean canLeft = (sx - 18.0F - tagW) >= (stageLeft + 4);
        boolean goRight = canRight || (!canLeft && (stageRight - sx) >= (sx - stageLeft));
        int dir = goRight ? 1 : -1;

        boolean hasVertBounds = stageTop >= 0 && stageBottom > stageTop;
        boolean goUp = !hasVertBounds || (sy - 14.0F - tagH * 0.5F >= stageTop + 4.0F);

        float endPref = sx + (goRight ? 18.0F : -18.0F);
        int bx = goRight ? Math.round(endPref) : (Math.round(endPref) - tagW);
        bx = Mth.clamp(bx, stageLeft + 4, Math.max(stageLeft + 4, stageRight - tagW - 4));

        int prefY = Math.round(sy + (goUp ? -14.0F : 14.0F) - tagH * 0.5F);
        int by = hasVertBounds
                ? Mth.clamp(prefY, stageTop + 3, Math.max(stageTop + 3, stageBottom - tagH - 3))
                : prefY;

        float endX = goRight ? bx : (bx + tagW);
        float elbowY = Mth.clamp(by + tagH * 0.5F, by + 4.0F, by + tagH - 4.0F);
        float startX = (endX - sx) * dir >= 10.0F ? (sx + 4.5F * dir) : (sx + 2.5F * dir);
        float startY = sy + (goUp ? -4.5F : 4.5F);

        float availHoriz = Math.max(0.0F, (endX - startX) * dir);
        float elbowX;
        if (availHoriz >= 4.0F) {
            float dy = Math.abs(elbowY - startY);
            float diagDx = Math.min(dy, Math.max(2.5F, availHoriz * 0.55F));
            elbowX = startX + diagDx * dir;
        } else {
            elbowX = endX;
        }

        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(0.0F, 0.0F, 8.0F);
        try {
            // 第一阶段（0 ~ 54%，约 0~119ms）：45° 斜线 + 水平短线渐进激光绘制
            float lineP = Mth.clamp(t / 0.54F, 0.0F, 1.0F);
            float lineEased = easeOutCubic(lineP);
            float len1 = (float) Math.hypot(elbowX - startX, elbowY - startY);
            float len2 = (float) Math.hypot(endX - elbowX, elbowY - elbowY);
            float totalLen = Math.max(1.0F, len1 + len2);
            float drawDist = totalLen * lineEased;

            int coreCol = argb(0.84F + pulse * 0.14F, 0.28F, 0.80F, 0.98F);
            int glowCol = argb(0.28F + pulse * 0.08F, 0.22F, 0.74F, 0.97F);

            float tipX = startX;
            float tipY = startY;
            float seg1Draw = Math.min(drawDist, len1);
            if (seg1Draw > 0.2F && len1 > 0.2F) {
                float r1 = seg1Draw / len1;
                float ex1 = Mth.lerp(r1, startX, elbowX);
                float ey1 = Mth.lerp(r1, startY, elbowY);
                drawRaySegment(g, startX, startY, ex1, ey1, 1.25F, glowCol);
                drawRaySegment(g, startX, startY, ex1, ey1, 0.50F, coreCol);
                tipX = ex1;
                tipY = ey1;
            }
            if (drawDist >= len1 && len1 > 0.2F) {
                // 折点微节点亮起
                pose.pushPose();
                pose.translate(elbowX, elbowY, 0.2F);
                pose.scale(0.25F, 0.25F, 1.0F);
                g.fill(-3, -3, 3, 3, argb(0.95F, 0.78F, 0.95F, 1.0F));
                pose.popPose();

                float seg2Draw = Math.min(drawDist - len1, len2);
                if (seg2Draw > 0.2F && len2 > 0.2F) {
                    float r2 = seg2Draw / len2;
                    float ex2 = Mth.lerp(r2, elbowX, endX);
                    drawRaySegment(g, elbowX, elbowY, ex2, elbowY, 1.25F, glowCol);
                    drawRaySegment(g, elbowX, elbowY, ex2, elbowY, 0.50F, coreCol);
                    tipX = ex2;
                    tipY = elbowY;
                }
            }
            if (lineP > 0.02F && lineP < 0.98F) {
                pose.pushPose();
                pose.translate(tipX, tipY, 0.4F);
                pose.scale(0.25F, 0.25F, 1.0F);
                g.fill(-5, -5, 5, 5, argb(0.42F, 0.22F, 0.74F, 0.97F));
                g.fill(-3, -3, 3, 3, 0xFFF0FDFF);
                pose.popPose();
            }

            // 第二阶段（40% ~ 100%，约 88~220ms）：标签从折线接驳边横向扫开并淡入文本
            float tagRaw = Mth.clamp((t - 0.40F) / 0.48F, 0.0F, 1.0F);
            float tagUnfold = easeOutQuart(tagRaw);
            if (tagUnfold <= 0.02F) {
                return;
            }

            boolean useScissor = tagUnfold < 0.995F;
            int clipX0 = bx;
            int clipX1 = bx + tagW;
            if (useScissor) {
                int curW = Math.max(3, Mth.ceil(tagW * tagUnfold));
                if (goRight) {
                    clipX1 = bx + curW;
                } else {
                    clipX0 = bx + tagW - curW;
                }
                g.enableScissor(clipX0, by - 1, clipX1, by + tagH + 1);
            }

            try {
                g.fill(bx, by, bx + tagW, by + tagH, 0xD409101A);
                pose.pushPose();
                pose.translate(bx, by, 0.2F);
                pose.scale(0.25F, 0.25F, 1.0F);
                int bw = tagW * 4;
                int bh = tagH * 4;
                int borderCol = argb(0.70F, 0.22F, 0.74F, 0.97F);
                g.fill(0, 0, bw, 2, borderCol);
                g.fill(0, bh - 2, bw, bh, borderCol);
                g.fill(0, 0, 2, bh, borderCol);
                g.fill(bw - 2, 0, bw, bh, borderCol);
                int accentCol = equipped ? argb(0.95F, 0.20F, 0.83F, 0.60F) : argb(0.95F, 0.22F, 0.74F, 0.97F);
                if (goRight) {
                    g.fill(0, 0, 6, bh, accentCol);
                } else {
                    g.fill(bw - 6, 0, bw, bh, accentCol);
                }
                pose.popPose();

                float textReveal = easeOutCubic(Mth.clamp((t - 0.56F) / 0.36F, 0.0F, 1.0F));
                if (textReveal > 0.04F) {
                    float slide = (1.0F - textReveal) * 2.0F * dir;
                    int alphaInt = Mth.clamp(Math.round(textReveal * 255.0F), 10, 255);
                    int tx = Math.round(bx + (goRight ? 5.0F : 4.0F) + slide);
                    int topRgb = 0xE2E8F0;
                    g.drawString(font, topComp, tx, by + 2, (alphaInt << 24) | topRgb, false);
                    if (hasSub) {
                        int subRgb = equipped ? 0x34D399 : 0x94A3B8;
                        g.drawString(font, subComp, tx, by + 11, (alphaInt << 24) | subRgb, false);
                    }
                }

                if (useScissor) {
                    int scanX = goRight ? (clipX1 - 1) : clipX0;
                    g.fill(scanX, by, scanX + 1, by + tagH, 0xBB67E8F9);
                }
            } finally {
                if (useScissor) {
                    g.disableScissor();
                }
            }
        } finally {
            pose.popPose();
        }
    }

    /**
     * 右侧改装卡标题专用矢量小菱形图标（45° 旋转 0.25x 亚像素矢量绘制，完全替代锯齿像素点阵）：
     * - equipped=true: 翡翠绿呼吸外框 + 精致内嵌菱核
     * - locked=true:   暗红警示外框 + 极细红色 ×
     * - 未装配:        战术青外框 + 极细白色 +
     */
    public static void drawHeaderDiamond(GuiGraphics g, float cx, float cy, boolean equipped, boolean locked) {
        double phase = (System.currentTimeMillis() % 1800L) / 1800.0 * Math.PI * 2.0;
        float pulse = 0.5F + 0.5F * (float) Math.sin(phase);

        int half = 12;   // 0.25x 单位 -> 边长 6px（对角线 ~8.5px，与 9px 字体高度精准对齐）
        int border = 2;  // 0.50 GUI px 锐利连续斜边

        int frameColor;
        if (locked) {
            frameColor = argb(0.85F + pulse * 0.12F, 0.94F, 0.27F, 0.27F);
        } else if (equipped) {
            frameColor = argb(0.82F + pulse * 0.16F, 0.20F, 0.83F, 0.60F);
        } else {
            frameColor = argb(0.80F + pulse * 0.18F, 0.22F, 0.74F, 0.97F);
        }

        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(cx, cy, 0.0F);
        pose.mulPose(Axis.ZP.rotationDegrees(45.0F));
        pose.scale(0.25F, 0.25F, 1.0F);

        // 暗色底托
        g.fill(-half + 1, -half + 1, half - 1, half - 1, locked ? 0xCC210E12 : 0xCC0B121D);
        // 连续 45° 矢量外框（无锯齿点阵）
        drawHollowSquare(g, half, border, frameColor);

        if (equipped) {
            // 精致实心发光小菱核（真正菱形，不是粗十字）
            int coreColor = argb(0.95F, 0.43F, 0.92F, 0.72F);
            g.fill(-4, -4, 4, 4, coreColor);
        } else if (locked) {
            // 45° 旋转坐标系下的水平/垂直条即正视的 ×
            int xColor = argb(0.95F, 0.97F, 0.44F, 0.44F);
            g.fill(-6, -1, 6, 1, xColor);
            g.fill(-1, -6, 1, 6, xColor);
        }
        pose.popPose();

        if (!equipped && !locked) {
            // 正视极细 0.5px 白色 + 号
            pose.pushPose();
            pose.translate(cx, cy, 0.0F);
            pose.scale(0.25F, 0.25F, 1.0F);
            int plusColor = argb(0.95F, 0.92F, 0.96F, 1.0F);
            g.fill(-6, -1, 6, 1, plusColor);
            g.fill(-1, -6, 1, 6, plusColor);
            pose.popPose();
        }
    }

    private static void drawRaySegment(GuiGraphics g, float x0, float y0, float x1, float y1, float thicknessPx, int color) {
        if (((color >>> 24) & 0xFF) < 2) {
            return;
        }
        float dx = x1 - x0;
        float dy = y1 - y0;
        float len = (float) Math.hypot(dx, dy);
        if (len < 0.20F) {
            return;
        }
        float angleRad = (float) Math.atan2(dy, dx);
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(x0, y0, 0.0F);
        pose.mulPose(Axis.ZP.rotation(angleRad));
        pose.scale(0.25F, 0.25F, 1.0F);
        int lenQ = Math.max(1, Math.round(len * 4.0F));
        int halfThickQ = Math.max(1, Math.round(thicknessPx * 2.0F));
        g.fill(0, -halfThickQ, lenQ, halfThickQ, color);
        pose.popPose();
    }

    /**
     * 绘制四向断口菱形角标（在 45° 旋转坐标系下即四边中段留空的角标方框）。
     */
    private static void drawSegmentedDiamond(GuiGraphics g, int half, int thickness, float gapRatio, int color) {
        int gapHalf = Math.max(2, Math.round(half * gapRatio));
        // 上边左右两段
        g.fill(-half, -half, -gapHalf, -half + thickness, color);
        g.fill(gapHalf, -half, half, -half + thickness, color);
        // 下边左右两段
        g.fill(-half, half - thickness, -gapHalf, half, color);
        g.fill(gapHalf, half - thickness, half, half, color);
        // 左边上下两段
        g.fill(-half, -half + thickness, -half + thickness, -gapHalf, color);
        g.fill(-half, gapHalf, -half + thickness, half - thickness, color);
        // 右边上下两段
        g.fill(half - thickness, -half + thickness, half, -gapHalf, color);
        g.fill(half - thickness, gapHalf, half, half - thickness, color);
    }

    private static void drawHollowSquare(GuiGraphics g, int half, int thickness, int color) {
        g.fill(-half, -half, half, -half + thickness, color);
        g.fill(-half, half - thickness, half, half, color);
        g.fill(-half, -half + thickness, -half + thickness, half - thickness, color);
        g.fill(half - thickness, -half + thickness, half, half - thickness, color);
    }

    private static float easeOutCubic(float p) {
        float inv = 1.0F - Mth.clamp(p, 0.0F, 1.0F);
        return 1.0F - inv * inv * inv;
    }

    private static float easeOutQuart(float p) {
        float inv = 1.0F - Mth.clamp(p, 0.0F, 1.0F);
        return 1.0F - inv * inv * inv * inv;
    }

    private static int argb(float a, float r, float g, float b) {
        int ia = Math.max(0, Math.min(255, Math.round(a * 255.0F)));
        int ir = Math.max(0, Math.min(255, Math.round(r * 255.0F)));
        int ig = Math.max(0, Math.min(255, Math.round(g * 255.0F)));
        int ib = Math.max(0, Math.min(255, Math.round(b * 255.0F)));
        return (ia << 24) | (ir << 16) | (ig << 8) | ib;
    }
}
