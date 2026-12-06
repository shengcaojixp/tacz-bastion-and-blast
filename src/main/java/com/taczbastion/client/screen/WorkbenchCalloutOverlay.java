package com.taczbastion.client.screen;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.taczbastion.client.WorkbenchCameraController;
import com.taczbastion.item.ChestRigItem;
import com.taczbastion.item.ChestRigSpec;
import com.taczbastion.item.PlateCarrierItem;
import com.taczbastion.item.TacticalHelmetItem;
import com.taczbastion.workbench.TacticalWorkbenchRecipe;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentContents;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * 实景工作台左上角 3D 折线引出与全息战术介绍卡叠加层：
 * - 常态（方案 A）：自动清洗 Curios 与原版重复属性行并合并关键参数，以 0.85x 紧凑 HUD 尺度停靠左上角蓝天区，完全不遮挡台面 3D 模型；
 * - 按住 Shift 临时展开（0.90x）完整属性列表（仍自动剔除 Curios 重复词条段），松开即时恢复紧凑态；
 * - 实时读取台面 3D 模型投影锚点，通过简洁无菱形的光学定点（暗环垫底 + 发光亮芯 + 20 段圆形锁定波纹）引出渐进两段激光折线；
 * - 悬停右侧网格其他配方时平滑过渡至“预览”态（折线弱化为虚线、标题栏标示预览徽章），移开平滑恢复当前台面物品；
 * - 同时提供轻量迷你战术提示签（{@link #renderCompactTag}），取代实景模式下所有原版紫框 Tooltip。
 */
public final class WorkbenchCalloutOverlay {
    private static final long TOTAL_ANIM_MS = 400L;
    private static final long SWAP_FADE_MS = 110L;
    private static final long CRAFT_RING_MS = 380L;

    private static final float COMPACT_SCALE = 0.85F;
    private static final float EXPANDED_SCALE = 0.90F;
    private static final int COMPACT_MAX_BODY_LINES = 4;

    private static final int COL_CARD_BG = 0xC8090F17;
    private static final int COL_TEXT = 0xFFF1F5F9;
    private static final int COL_MUTED_LIGHT = 0xFF94A3B8;
    private static final int COL_AMBER = 0xFFF59E0B;
    private static final int COL_CYAN = 0xFF38BDF8;
    private static final int COL_GREEN = 0xFF22C55E;

    private record BodyRow(FormattedCharSequence seq, boolean spacer) {
    }

    private record CachedCardLayout(
            ResourceLocation recipeId,
            int maxLogicalW,
            int maxLogicalH,
            boolean expanded,
            boolean hasMoreDetails,
            int cardW,
            int cardH,
            int lineStep,
            String rawName,
            String tierTag,
            int tierColor,
            List<BodyRow> bodyRows
    ) {
    }

    private boolean armedAfterEnter = false;
    private long animStartMs = 0L;
    private long lastFrameMs = 0L;
    private float previewBlend = 0.0F;
    @Nullable
    private ResourceLocation lastDisplayedRecipeId = null;
    private boolean lastExpanded = false;
    private long previewSwapMs = 0L;

    @Nullable
    private CachedCardLayout cachedLayout = null;

    public void reset() {
        this.armedAfterEnter = false;
        this.animStartMs = 0L;
        this.lastFrameMs = 0L;
        this.previewBlend = 0.0F;
        this.lastDisplayedRecipeId = null;
        this.lastExpanded = false;
        this.previewSwapMs = 0L;
        this.cachedLayout = null;
    }

    public void onSelectionChanged() {
        if (this.armedAfterEnter) {
            this.animStartMs = Util.getMillis();
        }
        this.previewBlend = 0.0F;
        this.previewSwapMs = 0L;
    }

    public void render(
            GuiGraphics g,
            Font font,
            int screenW,
            int screenH,
            int holoX,
            @Nullable TacticalWorkbenchRecipe selectedRecipe,
            @Nullable TacticalWorkbenchRecipe hoveredRecipe,
            float enterProgress,
            long now
    ) {
        if (selectedRecipe == null) {
            this.lastDisplayedRecipeId = null;
            this.cachedLayout = null;
            return;
        }

        if (!this.armedAfterEnter) {
            if (enterProgress < 0.62F) {
                return;
            }
            this.armedAfterEnter = true;
            this.animStartMs = now;
            this.lastDisplayedRecipeId = selectedRecipe.getId();
        }

        float dt = this.lastFrameMs > 0L
                ? Mth.clamp((now - this.lastFrameMs) / 1000.0F, 0.001F, 0.05F)
                : 0.016F;
        this.lastFrameMs = now;

        boolean previewingOther = hoveredRecipe != null && hoveredRecipe != selectedRecipe;
        TacticalWorkbenchRecipe shownRecipe = previewingOther ? hoveredRecipe : selectedRecipe;

        float targetPreviewBlend = previewingOther ? 1.0F : 0.0F;
        float blendFactor = 1.0F - (float) Math.exp(-dt * 12.0F);
        this.previewBlend += (targetPreviewBlend - this.previewBlend) * blendFactor;
        if (Math.abs(this.previewBlend - targetPreviewBlend) < 0.005F) {
            this.previewBlend = targetPreviewBlend;
        }

        float t = Mth.clamp((now - this.animStartMs) / (float) TOTAL_ANIM_MS, 0.0F, 1.0F);
        boolean expanded = Screen.hasShiftDown();
        if (expanded != this.lastExpanded) {
            this.lastExpanded = expanded;
            this.cachedLayout = null;
            if (t > 0.70F) {
                this.previewSwapMs = now;
            }
        }
        if (!Objects.equals(shownRecipe.getId(), this.lastDisplayedRecipeId)) {
            this.lastDisplayedRecipeId = shownRecipe.getId();
            if (t > 0.70F) {
                this.previewSwapMs = now;
            }
        }

        float scale = expanded ? EXPANDED_SCALE : COMPACT_SCALE;
        int cardX = 10;
        int cardY = 10;
        int maxPhysW = Mth.clamp(holoX - 24, 118, expanded ? 196 : 172);
        int maxPhysH = expanded
                ? Math.max(88, screenH - 34 - cardY)
                : Mth.clamp(Math.round(screenH * 0.34F), 60, 88);
        int maxLogicalW = Math.max(118, Math.round(maxPhysW / scale));
        int maxLogicalH = Math.max(54, Math.round(maxPhysH / scale));

        CachedCardLayout layout = getOrBuildLayout(font, shownRecipe, maxLogicalW, maxLogicalH, expanded);
        int physW = Math.round(layout.cardW() * scale);
        int physH = Math.round(layout.cardH() * scale);

        // 解析台面 3D 模型真实投影点，未就绪时使用平滑后备坐标
        float ax = WorkbenchCameraController.hasFreshProjectedAnchor()
                ? WorkbenchCameraController.getProjectedAnchorU() * screenW
                : Math.min(holoX * 0.58F, screenW * 0.36F);
        float ay = WorkbenchCameraController.hasFreshProjectedAnchor()
                ? WorkbenchCameraController.getProjectedAnchorV() * screenH
                : screenH * 0.54F;

        // 自适应两段折线端点与接入方向（0 = 无折线/重叠，1 = 接入卡片右边界，2 = 接入卡片底边界）
        int attachMode = 0;
        float attachX = cardX + physW;
        float attachY = cardY + physH * 0.5F;
        float elbowX = attachX;
        float elbowY = attachY;

        if (ax > cardX + physW + 12.0F && ax < holoX - 4.0F) {
            attachMode = 1;
            attachX = cardX + physW;
            attachY = Mth.clamp(ay - 28.0F, cardY + 12.0F, cardY + physH - 8.0F);
            float dy = Math.abs(ay - attachY);
            float minShelf = Math.max(10.0F, (ax - attachX) * 0.36F);
            elbowX = Math.max(attachX + minShelf, ax - dy);
            elbowY = attachY;
        } else if (ay > cardY + physH + 8.0F && ax > 10.0F && ax < holoX - 4.0F) {
            attachMode = 2;
            attachX = Mth.clamp(ax - 18.0F, cardX + 16.0F, cardX + physW - 12.0F);
            attachY = cardY + physH;
            elbowX = attachX;
            elbowY = attachY + Math.max(8.0F, (ay - attachY) * 0.42F);
        }

        // 第一拍（0 ~ 24%）：简洁非菱形光学锚点锁定 + 圆形扩展波纹
        float pinAlpha = smoothstep(0.00F, 0.18F, t);
        if (attachMode != 0 && pinAlpha > 0.02F) {
            float pinVisibleAlpha = pinAlpha * Mth.lerp(this.previewBlend, 1.0F, 0.45F);
            drawPrecisionOriginPin(g, ax, ay, pinVisibleAlpha, t, now);
        }

        // 第二拍（14% ~ 56%）：两段式折线从 3D 模型处渐进绘制
        float lineP = Mth.clamp((t - 0.14F) / 0.42F, 0.0F, 1.0F);
        if (attachMode != 0 && lineP > 0.01F) {
            float lineEased = easeOutCubic(lineP);
            drawProgressiveLeaderLine(g, ax, ay, elbowX, elbowY, attachX, attachY, lineEased, lineP, this.previewBlend);
        }

        // 第三拍（48% ~ 100%）：深空战术玻璃卡自连接端展开 + 条目逐行扫入
        float cardP = Mth.clamp((t - 0.48F) / 0.34F, 0.0F, 1.0F);
        if (cardP > 0.01F) {
            float cardUnfold = easeOutQuart(cardP);
            drawUnfoldingCard(
                    g, font, layout, cardX, cardY, physW, physH, scale,
                    attachMode, attachX, attachY, t, cardUnfold, previewingOther, now
            );
        }
    }

    private void drawPrecisionOriginPin(GuiGraphics g, float ax, float ay, float alpha, float t, long now) {
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(ax, ay, 240.0F);
        pose.scale(0.25F, 0.25F, 1.0F);

        int bgAlpha = Math.round(alpha * 184.0F);
        int bgCol = (bgAlpha << 24) | 0x060B12;
        // 轴对齐 3 rects 微八角暗底垫（彻底区别于头盔 45° 菱形节点）
        g.fill(-7, -4, 7, 4, bgCol);
        g.fill(-4, -7, 4, 7, bgCol);
        g.fill(-6, -6, 6, 6, bgCol);

        int rimCol = withAlpha(COL_CYAN, alpha * 0.85F);
        g.fill(-7, -4, -6, 4, rimCol);
        g.fill(6, -4, 7, 4, rimCol);
        g.fill(-4, -7, 4, -6, rimCol);
        g.fill(-4, 6, 4, 7, rimCol);

        // 1.5px 亮青白中心光点
        int coreCol = withAlpha(0xFFE8FAFF, alpha);
        g.fill(-3, -3, 3, 3, coreCol);
        pose.popPose();

        // 初始锁定 20 段圆形扩展脉冲波纹
        if (t > 0.0F && t < 0.44F) {
            float rp = easeOutCubic(Mth.clamp(t / 0.44F, 0.0F, 1.0F));
            float radius = Mth.lerp(rp, 2.2F, 10.5F);
            float ringAlpha = (1.0F - rp) * 0.82F * alpha;
            drawCircleRing(g, ax, ay, radius, 0.50F, withAlpha(COL_CYAN, ringAlpha));
        }

        // 打造脉冲响应：翡翠绿扩散圆形波纹
        long craftMs = WorkbenchCameraController.getLocalCraftPulseMs();
        if (craftMs > 0L) {
            long age = Math.max(0L, now - craftMs);
            if (age < CRAFT_RING_MS) {
                float cp = easeOutCubic(age / (float) CRAFT_RING_MS);
                float cRadius = Mth.lerp(cp, 3.0F, 15.0F);
                float cAlpha = (1.0F - cp) * 0.90F;
                drawCircleRing(g, ax, ay, cRadius, 0.70F, withAlpha(COL_GREEN, cAlpha));
            }
        }
    }

    private void drawProgressiveLeaderLine(
            GuiGraphics g,
            float ax,
            float ay,
            float elbowX,
            float elbowY,
            float attachX,
            float attachY,
            float lineEased,
            float rawLineP,
            float curPreviewBlend
    ) {
        float len1 = (float) Math.hypot(elbowX - ax, elbowY - ay);
        float len2 = (float) Math.hypot(attachX - elbowX, attachY - elbowY);
        float totalLen = Math.max(1.0F, len1 + len2);
        float drawDist = totalLen * lineEased;

        float baseAlpha = Mth.lerp(curPreviewBlend, 0.90F, 0.28F);
        int coreColor = withAlpha(0xFF67E8F9, baseAlpha);
        int glowColor = withAlpha(COL_CYAN, baseAlpha * 0.28F);
        boolean dashed = curPreviewBlend > 0.14F;

        float tipX = ax;
        float tipY = ay;

        float seg1Draw = Math.min(drawDist, len1);
        if (seg1Draw > 0.25F && len1 > 0.25F) {
            float ratio1 = seg1Draw / len1;
            float ex1 = Mth.lerp(ratio1, ax, elbowX);
            float ey1 = Mth.lerp(ratio1, ay, elbowY);
            drawStyledRay(g, ax, ay, ex1, ey1, coreColor, glowColor, dashed, curPreviewBlend);
            tipX = ex1;
            tipY = ey1;
        }

        if (drawDist >= len1 && len1 > 0.25F) {
            // 折线拐点亮起微节点
            PoseStack pose = g.pose();
            pose.pushPose();
            pose.translate(elbowX, elbowY, 240.0F);
            pose.scale(0.25F, 0.25F, 1.0F);
            g.fill(-3, -3, 3, 3, withAlpha(0xFFCFFAFE, baseAlpha));
            pose.popPose();

            float seg2Draw = Math.min(drawDist - len1, len2);
            if (seg2Draw > 0.25F && len2 > 0.25F) {
                float ratio2 = seg2Draw / len2;
                float ex2 = Mth.lerp(ratio2, elbowX, attachX);
                float ey2 = Mth.lerp(ratio2, elbowY, attachY);
                drawStyledRay(g, elbowX, elbowY, ex2, ey2, coreColor, glowColor, dashed, curPreviewBlend);
                tipX = ex2;
                tipY = ey2;
            }
        }

        // 绘制过程中的前端引导亮点
        if (rawLineP > 0.02F && rawLineP < 0.99F) {
            PoseStack pose = g.pose();
            pose.pushPose();
            pose.translate(tipX, tipY, 242.0F);
            pose.scale(0.25F, 0.25F, 1.0F);
            g.fill(-6, -6, 6, 6, withAlpha(COL_CYAN, 0.45F));
            g.fill(-4, -4, 4, 4, 0xFFF0FDFF);
            pose.popPose();
        }
    }

    private void drawStyledRay(
            GuiGraphics g,
            float x0,
            float y0,
            float x1,
            float y1,
            int coreColor,
            int glowColor,
            boolean dashed,
            float curPreviewBlend
    ) {
        if (!dashed) {
            drawRaySegment(g, x0, y0, x1, y1, 1.5F, glowColor);
            drawRaySegment(g, x0, y0, x1, y1, 0.5F, coreColor);
            return;
        }
        float total = (float) Math.hypot(x1 - x0, y1 - y0);
        if (total < 0.5F) {
            return;
        }
        float dashStep = 7.0F;
        float dashOn = Mth.lerp(curPreviewBlend, dashStep, 3.8F);
        float pos = 0.0F;
        while (pos < total) {
            float endPos = Math.min(total, pos + dashOn);
            float t0 = pos / total;
            float t1 = endPos / total;
            float sx = Mth.lerp(t0, x0, x1);
            float sy = Mth.lerp(t0, y0, y1);
            float ex = Mth.lerp(t1, x0, x1);
            float ey = Mth.lerp(t1, y0, y1);
            drawRaySegment(g, sx, sy, ex, ey, 0.5F, coreColor);
            pos += dashStep;
        }
    }

    private void drawUnfoldingCard(
            GuiGraphics g,
            Font font,
            CachedCardLayout layout,
            int cardX,
            int cardY,
            int physW,
            int physH,
            float scale,
            int attachMode,
            float attachX,
            float attachY,
            float t,
            float cardUnfold,
            boolean previewingOther,
            long now
    ) {
        int cardW = layout.cardW();
        int cardH = layout.cardH();

        boolean useScissor = cardUnfold < 0.995F;
        int clipX0 = cardX;
        int clipY0 = cardY;
        int clipX1 = cardX + physW;
        int clipY1 = cardY + physH;

        if (useScissor) {
            if (attachMode == 1) {
                int curW = Math.max(4, Mth.ceil(physW * cardUnfold));
                clipX0 = cardX + physW - curW;
            } else if (attachMode == 2) {
                int curH = Math.max(4, Mth.ceil(physH * cardUnfold));
                clipY0 = cardY + physH - curH;
            } else {
                int curH = Math.max(4, Mth.ceil(physH * cardUnfold));
                clipY1 = cardY + curH;
            }
            g.enableScissor(clipX0, clipY0, clipX1, clipY1);
        }

        try {
            PoseStack pose = g.pose();
            pose.pushPose();
            pose.translate(cardX, cardY, 245.0F);
            pose.scale(scale, scale, 1.0F);
            try {
                // 1. 深空半透明玻璃底板 + 细微全息扫描纹
                g.fill(0, 0, cardW, cardH, COL_CARD_BG);
                for (int sy = 3; sy < cardH - 3; sy += 4) {
                    g.fill(2, sy, cardW - 2, sy + 1, 0x0B38BDF8);
                }

                // 左侧分级色强调竖条（预览态掺入暖琥珀警示色调）
                int accentColor = lerpRgb(layout.tierColor(), COL_AMBER, this.previewBlend * 0.65F);
                g.fill(0, 2, 2, cardH - 2, accentColor);

                // 极细青色外框 + 四角准星括号
                int borderCol = lerpRgb(0x6638BDF8, 0x99F59E0B, this.previewBlend * 0.55F);
                TacticalUiWidgets.drawOutline(g, 0, 0, cardW, cardH, borderCol);
                int bracketCol = previewingOther ? COL_AMBER : COL_CYAN;
                TacticalUiWidgets.drawCornerBrackets(g, 0, 0, cardW, cardH, 6, bracketCol);

                // 连接点金属接驳缺口（由物理像素换算至卡片逻辑空间对齐折线终点）
                if (attachMode == 1) {
                    int localNy = Math.round(Mth.clamp((attachY - cardY) / scale, 3.0F, cardH - 4.0F));
                    g.fill(cardW - 2, localNy - 2, cardW, localNy + 3, COL_CYAN);
                } else if (attachMode == 2) {
                    int localNx = Math.round(Mth.clamp((attachX - cardX) / scale, 4.0F, cardW - 5.0F));
                    g.fill(localNx - 2, cardH - 2, localNx + 3, cardH, COL_CYAN);
                }

                // 悬停切物或切换 Shift 展开时的 110ms 快速重扫淡入因子
                float swapFactor = 1.0F;
                if (this.previewSwapMs > 0L) {
                    long swapAge = Math.max(0L, now - this.previewSwapMs);
                    if (swapAge < SWAP_FADE_MS) {
                        swapFactor = 0.25F + 0.75F * easeOutCubic(swapAge / (float) SWAP_FADE_MS);
                    } else {
                        this.previewSwapMs = 0L;
                    }
                }

                // 2. 卡片标题栏（物品名 + 右侧分级/预览徽章）
                float headerFade = Mth.clamp((t - 0.54F) / 0.18F, 0.0F, 1.0F) * swapFactor;
                if (headerFade > 0.04F) {
                    int textX = 7;
                    int rightX = cardW - 6;
                    int hdrY = 5;

                    Component badgeComp;
                    int badgeW;
                    if (previewingOther) {
                        badgeComp = TacticalUiWidgets.uiText(Component.translatable("gui.tacz_bnb.workbench.callout_preview"));
                        badgeW = font.width(badgeComp) + 6;
                        int bx = rightX - badgeW;
                        g.fill(bx, hdrY - 1, bx + badgeW, hdrY + 9, withAlpha(0xFF452408, headerFade * 0.90F));
                        TacticalUiWidgets.drawOutline(g, bx, hdrY - 1, badgeW, 10, withAlpha(COL_AMBER, headerFade * 0.85F));
                        int bAlpha = Mth.clamp(Math.round(headerFade * 255.0F), 10, 255);
                        g.drawString(font, badgeComp, bx + 3, hdrY, (bAlpha << 24) | 0xFCD34D, false);
                    } else {
                        badgeComp = TacticalUiWidgets.uiText(layout.tierTag());
                        badgeW = font.width(badgeComp);
                        int tAlpha = Mth.clamp(Math.round(headerFade * 255.0F), 10, 255);
                        g.drawString(font, badgeComp, rightX - badgeW, hdrY, (tAlpha << 24) | (layout.tierColor() & 0x00FFFFFF), false);
                    }

                    int maxNameW = Math.max(32, cardW - 18 - badgeW);
                    Component titleComp = TacticalUiWidgets.trimUiToWidth(font, layout.rawName(), maxNameW);
                    int nameAlpha = Mth.clamp(Math.round(headerFade * 255.0F), 10, 255);
                    g.drawString(font, titleComp, textX, hdrY, (nameAlpha << 24) | (COL_TEXT & 0x00FFFFFF), false);
                }

                // 分隔线
                float divAlpha = Mth.clamp((t - 0.56F) / 0.16F, 0.0F, 1.0F);
                if (divAlpha > 0.04F) {
                    g.fill(6, 16, cardW - 6, 17, withAlpha(COL_CYAN, 0.30F * divAlpha));
                }

                // 3. 参数条目逐行错峰滑入
                int bodyY = 20;
                int lineIdx = 0;
                for (BodyRow row : layout.bodyRows()) {
                    if (row.spacer()) {
                        bodyY += 4;
                        continue;
                    }
                    float rowStart = 0.58F + Math.min(8, lineIdx) * 0.026F;
                    float rowReveal = easeOutCubic(Mth.clamp((t - rowStart) / 0.18F, 0.0F, 1.0F)) * swapFactor;
                    if (rowReveal > 0.04F) {
                        float slideOffset = (1.0F - rowReveal) * 3.0F;
                        int alphaInt = Mth.clamp(Math.round(rowReveal * 255.0F), 10, 255);
                        g.drawString(
                                font,
                                row.seq(),
                                Math.round(7 + slideOffset),
                                bodyY,
                                (alphaInt << 24) | (COL_TEXT & 0x00FFFFFF),
                                false
                        );
                    }
                    bodyY += layout.lineStep();
                    lineIdx++;
                }

                // 4. 紧凑态 [Shift] 完整属性角标
                if (!layout.expanded() && layout.hasMoreDetails()) {
                    float footReveal = easeOutCubic(Mth.clamp((t - 0.68F) / 0.20F, 0.0F, 1.0F)) * swapFactor;
                    if (footReveal > 0.04F) {
                        int footY = cardH - 11;
                        g.fill(6, footY - 2, cardW - 6, footY - 1, withAlpha(COL_CYAN, 0.18F * footReveal));
                        Component hintComp = TacticalUiWidgets.uiText(Component.translatable("gui.tacz_bnb.workbench.callout_shift_more"));
                        int hintW = font.width(hintComp);
                        int alphaInt = Mth.clamp(Math.round(footReveal * 215.0F), 10, 255);
                        g.drawString(font, hintComp, cardW - 6 - hintW, footY, (alphaInt << 24) | 0x7DD3FC, false);
                    }
                }
            } finally {
                pose.popPose();
            }

            // 展开收尾扫描光刃（按物理边界绘制保持 1px 锐度）
            if (useScissor) {
                PoseStack poseScan = g.pose();
                poseScan.pushPose();
                poseScan.translate(0.0F, 0.0F, 246.0F);
                if (attachMode == 1) {
                    g.fill(clipX0, clipY0 + 1, clipX0 + 1, clipY1 - 1, 0xAA67E8F9);
                } else if (attachMode == 2) {
                    g.fill(clipX0 + 1, clipY0, clipX1 - 1, clipY0 + 1, 0xAA67E8F9);
                } else {
                    g.fill(clipX0 + 1, clipY1 - 1, clipX1 - 1, clipY1, 0xAA67E8F9);
                }
                poseScan.popPose();
            }
        } finally {
            if (useScissor) {
                g.disableScissor();
            }
        }
    }

    private CachedCardLayout getOrBuildLayout(
            Font font,
            TacticalWorkbenchRecipe recipe,
            int maxLogicalW,
            int maxLogicalH,
            boolean expanded
    ) {
        if (this.cachedLayout != null
                && Objects.equals(this.cachedLayout.recipeId(), recipe.getId())
                && this.cachedLayout.maxLogicalW() == maxLogicalW
                && this.cachedLayout.maxLogicalH() == maxLogicalH
                && this.cachedLayout.expanded() == expanded) {
            return this.cachedLayout;
        }

        ItemStack stack = recipe.resultTemplate();
        String rawName = stack.getHoverName().getString();
        String tierTag = "T" + recipe.tier()
                + ("neutral".equals(recipe.faction()) ? "" : "·" + recipe.faction().toUpperCase(Locale.ROOT));
        int tierColor = TacticalWorkbenchScreen.getTierColor(recipe.tier());

        List<Component> sourceLines;
        boolean hasMoreDetails = false;

        if (!expanded && stack.getItem() instanceof TacticalHelmetItem th) {
            sourceLines = buildCompactHelmetLines(th, stack);
            hasMoreDetails = true;
        } else if (!expanded && stack.getItem() instanceof PlateCarrierItem pc) {
            sourceLines = buildCompactCarrierLines(pc, stack);
            hasMoreDetails = true;
        } else if (!expanded && stack.getItem() instanceof ChestRigItem rig) {
            sourceLines = buildCompactRigLines(rig);
            hasMoreDetails = true;
        } else {
            Player player = Minecraft.getInstance().player;
            List<Component> rawLines = stack.getTooltipLines(player, TooltipFlag.Default.NORMAL);
            FilteredResult filtered = filterTooltipLines(rawLines, expanded);
            sourceLines = filtered.lines();
            hasMoreDetails = filtered.skippedAny();
        }

        int wrapMaxW = Math.max(96, maxLogicalW - 16);
        int widestLine = font.width(TacticalUiWidgets.uiText(rawName)) + font.width(TacticalUiWidgets.uiText(tierTag)) + 16;

        List<BodyRow> parsedRows = new ArrayList<>();
        for (Component srcLine : sourceLines) {
            if (srcLine.getString().trim().isEmpty()) {
                if (!parsedRows.isEmpty() && !parsedRows.get(parsedRows.size() - 1).spacer()) {
                    parsedRows.add(new BodyRow(FormattedCharSequence.EMPTY, true));
                }
                continue;
            }
            MutableComponent styled = restyleForUi(srcLine);
            List<FormattedCharSequence> wrapped = font.split(styled, wrapMaxW);
            for (FormattedCharSequence seq : wrapped) {
                if (!expanded && parsedRows.size() >= COMPACT_MAX_BODY_LINES) {
                    hasMoreDetails = true;
                    break;
                }
                widestLine = Math.max(widestLine, font.width(seq));
                parsedRows.add(new BodyRow(seq, false));
            }
            if (!expanded && parsedRows.size() >= COMPACT_MAX_BODY_LINES) {
                break;
            }
        }
        while (!parsedRows.isEmpty() && parsedRows.get(parsedRows.size() - 1).spacer()) {
            parsedRows.remove(parsedRows.size() - 1);
        }

        if (!expanded && hasMoreDetails) {
            widestLine = Math.max(widestLine,
                    font.width(TacticalUiWidgets.uiText(Component.translatable("gui.tacz_bnb.workbench.callout_shift_more"))));
        }

        int lineStep = parsedRows.size() > 6 ? 9 : 10;
        int footerReserve = (!expanded && hasMoreDetails) ? 12 : 4;
        int availBodyH = Math.max(18, maxLogicalH - 20 - footerReserve);
        List<BodyRow> fittedRows = new ArrayList<>();
        int usedH = 0;
        for (BodyRow row : parsedRows) {
            int rowH = row.spacer() ? 4 : lineStep;
            if (usedH + rowH > availBodyH) {
                hasMoreDetails = true;
                if (!fittedRows.isEmpty()) {
                    fittedRows.set(fittedRows.size() - 1,
                            new BodyRow(TacticalUiWidgets.uiText("…").withStyle(s -> s.withColor(TextColor.fromRgb(0x94A3B8))).getVisualOrderText(), false));
                }
                break;
            }
            fittedRows.add(row);
            usedH += rowH;
        }

        int cardW = Mth.clamp(widestLine + 16, 122, maxLogicalW);
        int cardH = Math.max(30, 20 + usedH + ((!expanded && hasMoreDetails) ? 12 : 4));

        this.cachedLayout = new CachedCardLayout(
                recipe.getId(),
                maxLogicalW,
                maxLogicalH,
                expanded,
                hasMoreDetails,
                cardW,
                cardH,
                lineStep,
                rawName,
                tierTag,
                tierColor,
                List.copyOf(fittedRows)
        );
        return this.cachedLayout;
    }

    private static List<Component> buildCompactHelmetLines(TacticalHelmetItem th, ItemStack stack) {
        List<Component> out = new ArrayList<>();
        double armor = th.getEffectiveArmorValue(stack);
        int headshotPct = Math.round(th.getEffectiveHeadshotDamageReduction(stack) * 100.0F);
        String capStr = String.format(Locale.ROOT, "%.2f", th.getHeadshotMultiplierCap());

        MutableComponent line1 = Component.empty();
        if (armor > 0.05) {
            line1.append(Component.translatable("gui.tacz_bnb.workbench.spec.armor", fmtArmor(armor))
                    .withStyle(ChatFormatting.BLUE))
                    .append(sep());
        }
        line1.append(Component.translatable("gui.tacz_bnb.workbench.spec.headshot", headshotPct, capStr)
                .withStyle(ChatFormatting.AQUA));
        out.add(line1);

        int blastPct = Math.round(th.getBlastMitigation() * 100.0F);
        TacticalHelmetItem.HardShellProfile hard = th.getHardShellProfile();
        if (blastPct > 0 || hard != null) {
            MutableComponent line2 = Component.empty();
            if (blastPct > 0) {
                line2.append(Component.translatable("gui.tacz_bnb.workbench.spec.blast", blastPct)
                        .withStyle(ChatFormatting.DARK_AQUA));
            }
            if (hard != null) {
                if (blastPct > 0) {
                    line2.append(sep());
                }
                line2.append(Component.translatable("gui.tacz_bnb.workbench.spec.ricochet",
                        Math.round(hard.ricochetChance() * 100.0F)).withStyle(ChatFormatting.GOLD));
            }
            out.add(line2);
        }

        List<Component> traits = new ArrayList<>();
        TacticalHelmetItem.AcousticProfile acoustic = th.getAcousticProfile();
        if (th.isStandaloneGasMask()) {
            traits.add(Component.translatable("gui.tacz_bnb.workbench.spec.gasmask").withStyle(ChatFormatting.GREEN));
        } else {
            if (th.hasBuiltInComms() && acoustic.allowsBuiltInAmplify()) {
                traits.add(Component.translatable("gui.tacz_bnb.workbench.spec.builtin_comms").withStyle(ChatFormatting.GREEN));
            }
            if (th.hasBuiltInVisor()) {
                traits.add(Component.translatable("gui.tacz_bnb.workbench.spec.builtin_visor").withStyle(ChatFormatting.GREEN));
            }
            if (th.supportsRefit()) {
                traits.add(Component.translatable("gui.tacz_bnb.workbench.spec.refit_slots", th.getSupportedSlotCount())
                        .withStyle(ChatFormatting.GRAY));
            }
            if (acoustic.penaltyTooltipKey() != null) {
                traits.add(Component.translatable(acoustic.penaltyTooltipKey()).withStyle(ChatFormatting.RED));
            }
        }
        if (!traits.isEmpty()) {
            out.add(joinWithSep(traits));
        }
        return out;
    }

    private static List<Component> buildCompactCarrierLines(PlateCarrierItem pc, ItemStack stack) {
        List<Component> out = new ArrayList<>();
        double armor = pc.getEffectiveArmorValue(stack);
        float soft = pc.getSoftArmorMitigation();
        float speed = pc.getEffectiveSpeedPenalty(stack);

        List<Component> row1 = new ArrayList<>();
        if (armor > 0.05) {
            row1.add(Component.translatable("gui.tacz_bnb.workbench.spec.armor", fmtArmor(armor))
                    .withStyle(ChatFormatting.BLUE));
        }
        if (soft > 0.0F) {
            row1.add(Component.translatable("gui.tacz_bnb.workbench.spec.soft_armor",
                    Math.round(soft * 100.0F), stack.getMaxDamage()).withStyle(ChatFormatting.AQUA));
        }
        if (speed > 0.0005F) {
            row1.add(Component.translatable("gui.tacz_bnb.workbench.spec.speed",
                    String.format(Locale.ROOT, "%.1f", speed * 100.0F)).withStyle(ChatFormatting.RED));
        }
        if (!row1.isEmpty()) {
            out.add(joinWithSep(row1));
        }

        List<Component> row2 = new ArrayList<>();
        int blastPct = Math.round(pc.getEffectiveBlastMitigation(stack) * 100.0F);
        if (blastPct > 0) {
            row2.add(Component.translatable("gui.tacz_bnb.workbench.spec.blast", blastPct)
                    .withStyle(ChatFormatting.DARK_AQUA));
        }
        if (!pc.supportsPlates() && !pc.supportsModules() && pc.getPouchSlots() <= 0 && pc.getBackpackSlots() <= 0) {
            row2.add(Component.translatable("gui.tacz_bnb.workbench.spec.soft_only").withStyle(ChatFormatting.GRAY));
        } else {
            if (pc.supportsPlates()) {
                row2.add(Component.translatable("gui.tacz_bnb.workbench.spec.plates").withStyle(ChatFormatting.GRAY));
            }
            if (pc.supportsModules()) {
                row2.add(Component.translatable("gui.tacz_bnb.workbench.spec.modules").withStyle(ChatFormatting.GRAY));
            }
            if (pc.getPouchSlots() > 0) {
                row2.add(Component.translatable("gui.tacz_bnb.workbench.spec.pouches", pc.getPouchSlots())
                        .withStyle(ChatFormatting.YELLOW));
            }
            if (pc.getBackpackSlots() > 0) {
                row2.add(Component.translatable("gui.tacz_bnb.workbench.spec.backpack", pc.getBackpackSlots())
                        .withStyle(ChatFormatting.AQUA));
            }
        }
        if (!row2.isEmpty()) {
            out.add(joinWithSep(row2));
        }
        return out;
    }

    private static List<Component> buildCompactRigLines(ChestRigItem rig) {
        List<Component> out = new ArrayList<>();
        ChestRigSpec spec = rig.getSpec();

        List<Component> row1 = new ArrayList<>();
        row1.add(Component.translatable(spec.style().translationKey()).withStyle(spec.style().color()));
        row1.add(Component.translatable("gui.tacz_bnb.workbench.spec.mag_slots", spec.magSlots())
                .withStyle(ChatFormatting.AQUA));
        if (spec.pouchSlots() > spec.magSlots()) {
            row1.add(Component.translatable("gui.tacz_bnb.workbench.spec.util_slots", spec.pouchSlots() - spec.magSlots())
                    .withStyle(ChatFormatting.YELLOW));
        }
        out.add(joinWithSep(row1));

        List<Component> row2 = new ArrayList<>();
        if (spec.speedPenalty() > 0.0F) {
            row2.add(Component.translatable("gui.tacz_bnb.workbench.spec.speed_loaded",
                    String.format(Locale.ROOT, "%.1f", spec.speedPenalty() * 100.0F)).withStyle(ChatFormatting.GRAY));
        }
        if (spec.supportsFlagPatch()) {
            row2.add(Component.translatable("gui.tacz_bnb.workbench.spec.patch_slot").withStyle(ChatFormatting.GREEN));
        }
        if (!row2.isEmpty()) {
            out.add(joinWithSep(row2));
        }
        return out;
    }

    private record FilteredResult(List<Component> lines, boolean skippedAny) {
    }

    private static FilteredResult filterTooltipLines(List<Component> rawLines, boolean expanded) {
        List<Component> out = new ArrayList<>();
        boolean skippedAny = false;
        boolean seenAnyModHeader = false;
        boolean inVanillaModBlock = false;
        boolean inCuriosModBlock = false;
        Set<String> seenCompact = new HashSet<>();

        for (int i = 1; i < rawLines.size(); i++) {
            Component line = rawLines.get(i);
            String trimmed = line.getString().trim();

            if (trimmed.isEmpty()) {
                inVanillaModBlock = false;
                inCuriosModBlock = false;
                if (expanded && !out.isEmpty() && !out.get(out.size() - 1).getString().trim().isEmpty()) {
                    out.add(line);
                }
                continue;
            }

            if (isVanillaModifierHeader(line, trimmed)) {
                inCuriosModBlock = false;
                inVanillaModBlock = true;
                seenAnyModHeader = true;
                if (!expanded) {
                    skippedAny = true;
                    continue;
                }
                out.add(line);
                continue;
            }

            if (isCuriosModifierHeader(line, trimmed)) {
                inVanillaModBlock = false;
                inCuriosModBlock = true;
                if (!expanded || seenAnyModHeader) {
                    if (!expanded) {
                        skippedAny = true;
                    }
                    // 清理紧邻在重复段之前的孤立空行
                    while (!out.isEmpty() && out.get(out.size() - 1).getString().trim().isEmpty()) {
                        out.remove(out.size() - 1);
                    }
                    continue;
                }
                out.add(line);
                continue;
            }

            if ((inVanillaModBlock || inCuriosModBlock) && isModifierEntryLine(line, trimmed)) {
                if (!expanded || (inCuriosModBlock && seenAnyModHeader)) {
                    if (!expanded) {
                        skippedAny = true;
                    }
                    continue;
                }
            } else {
                inVanillaModBlock = false;
                inCuriosModBlock = false;
            }

            if (!expanded) {
                if (isSlotLine(line, trimmed) || isStandaloneTierLine(trimmed)) {
                    skippedAny = true;
                    continue;
                }
                if (!seenCompact.add(trimmed)) {
                    skippedAny = true;
                    continue;
                }
            }

            out.add(line);
        }

        while (!out.isEmpty() && out.get(out.size() - 1).getString().trim().isEmpty()) {
            out.remove(out.size() - 1);
        }
        return new FilteredResult(out, skippedAny);
    }

    private static boolean isSlotLine(Component c, String trimmed) {
        return containsTranslationPrefix(c, "curios.slot")
                || trimmed.startsWith("栏位：")
                || trimmed.startsWith("栏位:")
                || trimmed.toLowerCase(Locale.ROOT).startsWith("slot:");
    }

    private static boolean isStandaloneTierLine(String trimmed) {
        if (trimmed.startsWith("【") && trimmed.endsWith("】")) {
            return true;
        }
        return (trimmed.startsWith("[T") || trimmed.startsWith("T")) && trimmed.length() <= 8;
    }

    private static boolean isVanillaModifierHeader(Component c, String trimmed) {
        return containsTranslationPrefix(c, "item.modifiers.")
                || trimmed.startsWith("穿在身上时")
                || trimmed.startsWith("戴在头上时")
                || trimmed.startsWith("在主手时")
                || trimmed.startsWith("When on ")
                || trimmed.startsWith("When in ");
    }

    private static boolean isCuriosModifierHeader(Component c, String trimmed) {
        return containsTranslationPrefix(c, "curios.modifiers.")
                || trimmed.startsWith("佩戴在")
                || trimmed.startsWith("When worn in ");
    }

    private static boolean isModifierEntryLine(Component c, String trimmed) {
        return trimmed.startsWith("+")
                || trimmed.startsWith("-")
                || containsTranslationPrefix(c, "attribute.modifier.");
    }

    private static boolean containsTranslationPrefix(Component c, String prefix) {
        if (c.getContents() instanceof TranslatableContents tc && tc.getKey().startsWith(prefix)) {
            return true;
        }
        for (Component sib : c.getSiblings()) {
            if (containsTranslationPrefix(sib, prefix)) {
                return true;
            }
        }
        return false;
    }

    private static MutableComponent sep() {
        return Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY);
    }

    private static MutableComponent joinWithSep(List<Component> parts) {
        MutableComponent combined = Component.empty();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) {
                combined.append(sep());
            }
            combined.append(parts.get(i));
        }
        return combined;
    }

    private static String fmtArmor(double v) {
        if (Math.abs(v - Math.round(v)) < 0.05) {
            return Long.toString(Math.round(v));
        }
        return String.format(Locale.ROOT, "%.1f", v);
    }

    /**
     * 实景模式下替换底部材料与按钮的原版紫框悬浮提示，统一渲染为轻量化青黑全息单行标签。
     */
    public static void renderCompactTag(
            GuiGraphics g,
            Font font,
            Component text,
            int cursorX,
            int cursorY,
            int screenW,
            int screenH,
            int accentColor
    ) {
        if (text == null || text.getString().isEmpty()) {
            return;
        }
        Component styled = restyleForUi(text);
        int maxTextW = Math.max(80, screenW - 28);
        if (font.width(styled) > maxTextW) {
            styled = TacticalUiWidgets.trimUiToWidth(font, text, maxTextW);
        }
        int tw = font.width(styled);
        int w = tw + 12;
        int h = 14;
        int x = Mth.clamp(cursorX + 8, 6, Math.max(6, screenW - w - 6));
        int y = cursorY - h - 6;
        if (y < 6) {
            y = Math.min(Math.max(6, screenH - h - 6), cursorY + 12);
        }

        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(0.0F, 0.0F, 320.0F);
        g.fill(x, y, x + w, y + h, 0xDF080E16);
        g.fill(x, y + 1, x + 2, y + h - 1, accentColor);
        TacticalUiWidgets.drawOutline(g, x, y, w, h, 0x8838BDF8);
        g.drawString(font, styled, x + 6, y + 3, COL_TEXT, false);
        pose.popPose();
    }

    /**
     * 递归将物品 Tooltip 组件替换为高分辨率战术 UI 字体，并提亮暗黑背景中过暗的提示灰字。
     */
    private static MutableComponent restyleForUi(Component src) {
        ComponentContents contents = src.getContents();
        MutableComponent out;
        if (contents instanceof TranslatableContents tc) {
            Object[] args = tc.getArgs();
            Object[] mapped = new Object[args.length];
            for (int i = 0; i < args.length; i++) {
                mapped[i] = args[i] instanceof Component c ? restyleForUi(c) : args[i];
            }
            out = tc.getFallback() != null
                    ? Component.translatableWithFallback(tc.getKey(), tc.getFallback(), mapped)
                    : Component.translatable(tc.getKey(), mapped);
        } else {
            out = src.plainCopy();
        }
        Style st = src.getStyle();
        Style newStyle = st.withFont(TacticalUiWidgets.UI_FONT);
        TextColor tcCol = st.getColor();
        if (tcCol != null && tcCol.getValue() == 0x555555) {
            newStyle = newStyle.withColor(TextColor.fromRgb(0x94A3B8));
        }
        out.setStyle(newStyle);
        for (Component sib : src.getSiblings()) {
            out.append(restyleForUi(sib));
        }
        return out;
    }

    public static void drawCircleRing(GuiGraphics g, float cx, float cy, float radius, float thicknessPx, int color) {
        if (radius < 0.5F || ((color >>> 24) & 0xFF) < 2) {
            return;
        }
        final int segments = 20;
        float step = (float) (Math.PI * 2.0 / segments);
        for (int i = 0; i < segments; i++) {
            float a0 = i * step;
            float a1 = (i + 1) * step;
            float x0 = cx + Mth.cos(a0) * radius;
            float y0 = cy + Mth.sin(a0) * radius;
            float x1 = cx + Mth.cos(a1) * radius;
            float y1 = cy + Mth.sin(a1) * radius;
            drawRaySegment(g, x0, y0, x1, y1, thicknessPx, color);
        }
    }

    public static void drawRaySegment(GuiGraphics g, float x0, float y0, float x1, float y1, float thicknessPx, int color) {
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
        pose.translate(x0, y0, 240.0F);
        pose.mulPose(Axis.ZP.rotation(angleRad));
        pose.scale(0.25F, 0.25F, 1.0F);
        int lenQ = Math.max(1, Math.round(len * 4.0F));
        int halfThickQ = Math.max(1, Math.round(thicknessPx * 2.0F));
        g.fill(0, -halfThickQ, lenQ, halfThickQ, color);
        pose.popPose();
    }

    private static float easeOutCubic(float p) {
        float inv = 1.0F - Mth.clamp(p, 0.0F, 1.0F);
        return 1.0F - inv * inv * inv;
    }

    private static float easeOutQuart(float p) {
        float inv = 1.0F - Mth.clamp(p, 0.0F, 1.0F);
        return 1.0F - inv * inv * inv * inv;
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float t = Mth.clamp((x - edge0) / Math.max(1.0E-4F, edge1 - edge0), 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    public static int withAlpha(int argb, float alpha01) {
        int a = Mth.clamp(Math.round(Mth.clamp(alpha01, 0.0F, 1.0F) * 255.0F), 0, 255);
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    private static int lerpRgb(int argbA, int argbB, float t) {
        float k = Mth.clamp(t, 0.0F, 1.0F);
        int aa = (argbA >>> 24) & 0xFF;
        int ra = (argbA >>> 16) & 0xFF;
        int ga = (argbA >>> 8) & 0xFF;
        int ba = argbA & 0xFF;
        int ab = (argbB >>> 24) & 0xFF;
        int rb = (argbB >>> 16) & 0xFF;
        int gb = (argbB >>> 8) & 0xFF;
        int bb = argbB & 0xFF;
        int a = Math.round(aa + (ab - aa) * k);
        int r = Math.round(ra + (rb - ra) * k);
        int g = Math.round(ga + (gb - ga) * k);
        int b = Math.round(ba + (bb - ba) * k);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
