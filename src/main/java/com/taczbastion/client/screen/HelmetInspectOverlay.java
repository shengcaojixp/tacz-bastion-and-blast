package com.taczbastion.client.screen;

import com.mojang.blaze3d.vertex.PoseStack;
import com.taczbastion.client.HelmetInspectController;
import com.taczbastion.entity.LinkedDummyTracker;
import com.taczbastion.item.HelmetModuleItem;
import com.taczbastion.item.HelmetModuleSpec;
import com.taczbastion.item.HelmetStorage;
import com.taczbastion.item.TacticalHelmetItem;
import com.taczbastion.menu.HelmetMenu;
import com.taczbastion.network.BastionNetwork;
import com.taczbastion.util.ArmorSlotHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * 实景手持头盔改件覆盖层（无固定大面板）：
 * - 屏幕仅在 3D 手持头盔表面实时渲染投影装配锚点（正面亮环 / 背面低透明虚环）；
 * - 点击正面锚点直接以 240ms 渐进激光折线引出微型改装抽屉；
 * - 点击背面被遮挡锚点触发腕翻亮面旋转动画，转至正面后再瞬出折线小面板；
 * - 右上角提供极简 [戴上]、[展开/收起]、[经典] 胶囊按键。
 */
final class HelmetInspectOverlay {
    private static final long POPUP_ANIM_MS = 240L;
    private static final long LOCK_RING_MS = 280L;
    private static final int DRAWER_W = 152;
    private static final int MAX_VISIBLE_OPTIONS = 4;

    private static final int COL_BG = 0xDF08101A;
    private static final int COL_CYAN = 0xFF38BDF8;
    private static final int COL_GREEN = 0xFF34D399;
    private static final int COL_AMBER = 0xFFF59E0B;
    private static final int COL_RED = 0xFFEF4444;
    private static final int COL_TEXT = 0xFFF1F5F9;
    private static final int COL_MUTED = 0xFF94A3B8;

    private record HitRect(int x, int y, int w, int h, int value) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private record InventoryOption(int invSlot, ItemStack stack) {
    }

    private int activePopupSlot = -1;
    private long popupStartMs = 0L;
    private int popupScrollOffset = 0;
    private boolean popupSideLocked = false;
    private boolean popupGoRight = true;
    private int lockedCardX = -1;
    private int lockedCardY = -1;
    private int lockedScreenW = -1;
    private int lockedScreenH = -1;
    private long lockRingStartMs = 0L;
    private int lockRingSlot = -1;

    private boolean draggingHelmet = false;
    private float dragAccumDist = 0.0F;

    @Nullable
    private HitRect equipBtnRect = null;
    @Nullable
    private HitRect foldBtnRect = null;
    @Nullable
    private HitRect classicBtnRect = null;
    @Nullable
    private HitRect popupCloseRect = null;
    @Nullable
    private HitRect popupScrollUpRect = null;
    @Nullable
    private HitRect popupScrollDownRect = null;
    @Nullable
    private HitRect popupBoundsRect = null;
    @Nullable
    private HitRect prevPopupBoundsRect = null;
    private final List<HitRect> popupActionButtons = new ArrayList<>();

    void reset() {
        closePopup();
        this.popupStartMs = 0L;
        this.popupScrollOffset = 0;
        this.lockRingStartMs = 0L;
        this.lockRingSlot = -1;
        this.draggingHelmet = false;
        this.dragAccumDist = 0.0F;
        this.prevPopupBoundsRect = null;
        clearHitRects();
    }

    private void clearHitRects() {
        this.equipBtnRect = null;
        this.foldBtnRect = null;
        this.classicBtnRect = null;
        this.popupCloseRect = null;
        this.popupScrollUpRect = null;
        this.popupScrollDownRect = null;
        this.popupBoundsRect = null;
        this.popupActionButtons.clear();
    }

    void render(HelmetScreen screen, GuiGraphics g, Font font, int mouseX, int mouseY) {
        this.prevPopupBoundsRect = this.activePopupSlot >= 0 ? this.popupBoundsRect : null;
        clearHitRects();
        long now = Util.getMillis();

        int flipReadySlot = HelmetInspectController.consumeFlipRevealReadySlot();
        if (flipReadySlot >= 0) {
            openPopupForSlot(flipReadySlot, now);
            TacticalUiSounds.playButtonClick(1.16F);
        }

        int screenW = screen.width;
        int screenH = screen.height;
        HelmetMenu menu = screen.getMenu();
        ItemStack helmet = menu.getLiveHeldStack();

        // 1. 极轻电影上下暗角（保持 90% 以上真实世界画面通透）
        g.fillGradient(0, 0, screenW, 28, 0x5804080E, 0x0004080E);
        g.fillGradient(0, Math.max(0, screenH - 26), screenW, screenH, 0x0004080E, 0x6204080E);

        // 2. 左上角轻量无框头盔标题与核心护具参数
        if (!helmet.isEmpty()) {
            Component nameComp = TacticalUiWidgets.trimUiToWidth(font, helmet.getHoverName(), Math.max(110, screenW / 2 - 20));
            g.drawString(font, nameComp, 10, 9, COL_TEXT, false);
            if (helmet.getItem() instanceof TacticalHelmetItem th) {
                String stats = buildHelmetStatsLine(th, helmet);
                g.drawString(font, TacticalUiWidgets.uiText(stats), 10, 21, 0xFFD0DCE8, false);
            }
        }

        // 3. 右上角极简控制胶囊栏（[经典]、可选 [展开/收起]、[戴上]）
        Component hoveredPillHint = renderTopRightPills(screen, g, font, helmet, screenW, mouseX, mouseY);

        // 4. 底部极淡操控提示
        Component hintText = TacticalUiWidgets.trimUiToWidth(
                font,
                Component.translatable("gui.tacz_bnb.helmet_inspect.controls"),
                Math.max(120, screenW - 20)
        );
        g.drawString(font, hintText, 10, screenH - 16, 0xA894A3B8, false);

        // 5. 3D 实时投影可装配锚点
        List<HelmetInspectController.ProjectedAnchor> anchors = HelmetInspectController.getProjectedAnchors();
        float anchorAlpha = HelmetInspectController.getLiftSettledAlpha();
        HelmetInspectController.ProjectedAnchor hoveredAnchor = findHoveredAnchor(anchors, mouseX, mouseY, screenW, screenH);

        if (anchorAlpha > 0.04F && !anchors.isEmpty()) {
            renderProjectedAnchors(g, anchors, hoveredAnchor, anchorAlpha, screenW, screenH, now);
        }

        // 6. 点哪折线出哪的微型改装抽屉（仅选中且非翻转等待期渲染）
        ItemStack hoveredDrawerStack = ItemStack.EMPTY;
        if (this.activePopupSlot >= 0 && anchorAlpha > 0.10F && !HelmetInspectController.isWaitingForFlipReveal()) {
            HelmetInspectController.ProjectedAnchor targetAnchor = findAnchorBySlot(anchors, this.activePopupSlot);
            if (targetAnchor != null) {
                hoveredDrawerStack = renderLeaderAndMiniDrawer(
                        screen, g, font, menu, helmet, targetAnchor,
                        screenW, screenH, mouseX, mouseY, anchorAlpha, now
                );
            }
        }

        // 7. 轻量化悬浮微标（悬停按钮 / 悬停未打开的锚点 / 悬停配件槽项）
        if (!hoveredDrawerStack.isEmpty()) {
            Component tip = buildCompactModTag(hoveredDrawerStack);
            WorkbenchCalloutOverlay.renderCompactTag(g, font, tip, mouseX, mouseY, screenW, screenH, COL_CYAN);
        } else if (hoveredPillHint != null) {
            WorkbenchCalloutOverlay.renderCompactTag(g, font, hoveredPillHint, mouseX, mouseY, screenW, screenH, COL_GREEN);
        } else if (hoveredAnchor != null
                && (hoveredAnchor.slotIndex() != this.activePopupSlot || HelmetInspectController.isWaitingForFlipReveal())) {
            Component tag = buildAnchorHoverTag(menu, helmet, hoveredAnchor);
            int accent = hoveredAnchor.occluded() ? COL_AMBER : (hoveredAnchor.equipped() ? COL_GREEN : COL_CYAN);
            WorkbenchCalloutOverlay.renderCompactTag(g, font, tag, mouseX, mouseY, screenW, screenH, accent);
        }
    }

    @Nullable
    private Component renderTopRightPills(
            HelmetScreen screen,
            GuiGraphics g,
            Font font,
            ItemStack helmet,
            int screenW,
            int mouseX,
            int mouseY
    ) {
        Component hoveredHint = null;
        int rx = screenW - 10;
        int py = 8;
        int ph = 15;

        // [经典]
        Component classicLabel = TacticalUiWidgets.uiText(Component.translatable("gui.tacz_bnb.helmet_inspect.mode_classic"));
        int classicW = Math.max(30, font.width(classicLabel) + 12);
        rx -= classicW;
        boolean classicHover = mouseX >= rx && mouseX < rx + classicW && mouseY >= py && mouseY < py + ph;
        drawMiniPill(g, font, rx, py, classicW, ph, classicLabel, COL_CYAN, classicHover);
        this.classicBtnRect = new HitRect(rx, py, classicW, ph, 0);

        // [展开/收起]（有可翻折模块时显示）
        if (HelmetScreen.hasFoldableModule(helmet)) {
            boolean deployed = screen.isPreviewDeployed();
            Component foldLabel = TacticalUiWidgets.uiText(Component.translatable(
                    deployed ? "gui.tacz_bnb.helmet_inspect.fold_stow" : "gui.tacz_bnb.helmet_inspect.fold_open"));
            int foldW = Math.max(32, font.width(foldLabel) + 12);
            rx -= (foldW + 4);
            boolean foldHover = mouseX >= rx && mouseX < rx + foldW && mouseY >= py && mouseY < py + ph;
            drawMiniPill(g, font, rx, py, foldW, ph, foldLabel, deployed ? COL_GREEN : COL_AMBER, foldHover);
            this.foldBtnRect = new HitRect(rx, py, foldW, ph, 0);
        }

        // [戴上]（手持模式显示）
        if (screen.isHeldInHand()) {
            Component equipLabel = TacticalUiWidgets.uiText(Component.translatable("gui.tacz_bnb.helmet_inspect.equip"));
            int equipW = Math.max(34, font.width(equipLabel) + 14);
            rx -= (equipW + 4);
            boolean equipHover = mouseX >= rx && mouseX < rx + equipW && mouseY >= py && mouseY < py + ph;
            drawMiniPill(g, font, rx, py, equipW, ph, equipLabel, COL_GREEN, equipHover);
            this.equipBtnRect = new HitRect(rx, py, equipW, ph, 0);
            if (equipHover) {
                hoveredHint = Component.translatable("gui.tacz_bnb.helmet_inspect.equip_hint");
            }
        }
        return hoveredHint;
    }

    private static void drawMiniPill(
            GuiGraphics g,
            Font font,
            int x,
            int y,
            int w,
            int h,
            Component label,
            int accent,
            boolean hovered
    ) {
        g.fill(x, y, x + w, y + h, hovered ? 0xE614283A : 0xCC09111B);
        TacticalUiWidgets.drawOutline(g, x, y, w, h, hovered ? accent : ((accent & 0x00FFFFFF) | 0x77000000));
        g.fill(x, y + 2, x + 2, y + h - 2, accent);
        g.drawCenteredString(font, label, x + w / 2 + 1, y + 3, hovered ? 0xFFFFFFFF : COL_TEXT);
    }

    private void renderProjectedAnchors(
            GuiGraphics g,
            List<HelmetInspectController.ProjectedAnchor> anchors,
            @Nullable HelmetInspectController.ProjectedAnchor hoveredAnchor,
            float alpha,
            int screenW,
            int screenH,
            long now
    ) {
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(0.0F, 0.0F, 220.0F);
        try {
            for (HelmetInspectController.ProjectedAnchor anchor : anchors) {
                float ax = anchor.normU() * screenW;
                float ay = anchor.normV() * screenH;
                boolean selected = anchor.slotIndex() == this.activePopupSlot;
                boolean hovered = hoveredAnchor == anchor;

                if (anchor.occluded() && !selected) {
                    // 背面被头盔挡住的锚点：半透明分段虚环，直观区分正反面且支持点击翻转亮出
                    float occAlpha = alpha * (hovered ? 0.78F : 0.36F);
                    int occCol = hovered ? COL_AMBER : (anchor.equipped() ? COL_GREEN : 0xFFB0C4D8);
                    drawOccludedAnchorGlyph(g, ax, ay, occCol, occAlpha, hovered);
                } else {
                    float frontAlpha = alpha * (selected || hovered ? 1.0F : 0.88F);
                    int ringCol = selected ? COL_CYAN : (anchor.equipped() ? COL_GREEN : (hovered ? 0xFFFFFFFF : 0xFFDCE7F2));
                    drawFrontAnchorGlyph(g, ax, ay, ringCol, frontAlpha, anchor.equipped(), hovered, selected);
                }

                if (this.lockRingSlot == anchor.slotIndex() && this.lockRingStartMs > 0L) {
                    long age = now - this.lockRingStartMs;
                    if (age < LOCK_RING_MS) {
                        float rp = easeOutCubic(age / (float) LOCK_RING_MS);
                        float rad = Mth.lerp(rp, 4.5F, 14.0F);
                        float ra = (1.0F - rp) * 0.85F * alpha;
                        WorkbenchCalloutOverlay.drawCircleRing(g, ax, ay, rad, 0.55F,
                                WorkbenchCalloutOverlay.withAlpha(COL_CYAN, ra));
                    } else {
                        this.lockRingSlot = -1;
                    }
                }
            }
        } finally {
            pose.popPose();
        }
    }

    private static void drawFrontAnchorGlyph(
            GuiGraphics g,
            float ax,
            float ay,
            int color,
            float alpha,
            boolean equipped,
            boolean hovered,
            boolean selected
    ) {
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(ax, ay, 0.0F);
        pose.scale(0.25F, 0.25F, 1.0F);
        int half = selected ? 20 : (hovered ? 18 : 15);
        int bgCol = WorkbenchCalloutOverlay.withAlpha(0xFF060B12, alpha * 0.78F);
        int rimCol = WorkbenchCalloutOverlay.withAlpha(color, alpha);

        g.fill(-half + 3, -half + 3, half - 3, half - 3, bgCol);
        // 断口准星外框
        g.fill(-half, -half, -half + 7, -half + 2, rimCol);
        g.fill(-half, -half, -half + 2, -half + 7, rimCol);
        g.fill(half - 7, -half, half, -half + 2, rimCol);
        g.fill(half - 2, -half, half, -half + 7, rimCol);
        g.fill(-half, half - 2, -half + 7, half, rimCol);
        g.fill(-half, half - 7, -half + 2, half, rimCol);
        g.fill(half - 7, half - 2, half, half, rimCol);
        g.fill(half - 2, half - 7, half, half, rimCol);

        if (equipped || selected) {
            int coreR = selected ? 5 : 4;
            g.fill(-coreR, -coreR, coreR, coreR, rimCol);
        } else {
            g.fill(-4, -1, 4, 1, rimCol);
            g.fill(-1, -4, 1, 4, rimCol);
        }
        pose.popPose();
    }

    private static void drawOccludedAnchorGlyph(
            GuiGraphics g,
            float ax,
            float ay,
            int color,
            float alpha,
            boolean hovered
    ) {
        float r = hovered ? 5.8F : 4.6F;
        int col = WorkbenchCalloutOverlay.withAlpha(color, alpha);
        float gap = 0.55F;
        float span = 0.90F;
        for (int q = 0; q < 4; q++) {
            float a0 = q * (float) (Math.PI * 0.5D) + gap * 0.5F;
            float a1 = a0 + span;
            float x0 = ax + Mth.cos(a0) * r;
            float y0 = ay + Mth.sin(a0) * r;
            float x1 = ax + Mth.cos(a1) * r;
            float y1 = ay + Mth.sin(a1) * r;
            WorkbenchCalloutOverlay.drawRaySegment(g, x0, y0, x1, y1, 0.50F, col);
        }
        if (hovered) {
            PoseStack pose = g.pose();
            pose.pushPose();
            pose.translate(ax, ay, 0.0F);
            pose.scale(0.25F, 0.25F, 1.0F);
            g.fill(-2, -2, 2, 2, col);
            pose.popPose();
        }
    }

    private ItemStack renderLeaderAndMiniDrawer(
            HelmetScreen screen,
            GuiGraphics g,
            Font font,
            HelmetMenu menu,
            ItemStack helmet,
            HelmetInspectController.ProjectedAnchor anchor,
            int screenW,
            int screenH,
            int mouseX,
            int mouseY,
            float alpha,
            long now
    ) {
        int slotIdx = Mth.clamp(anchor.slotIndex(), 0, HelmetStorage.TOTAL_SLOTS - 1);
        ItemStack equipped = menu.getSlot(slotIdx).getItem();
        if (equipped.isEmpty() && !helmet.isEmpty()) {
            equipped = HelmetStorage.getModule(helmet, slotIdx);
        }
        String lockKey = menu.getSlotLockReasonKey(slotIdx);
        boolean hardLocked = menu.isSlotHardLocked(slotIdx) && equipped.isEmpty();
        boolean partialRestrict = lockKey != null && !hardLocked && equipped.isEmpty();
        List<InventoryOption> options = hardLocked ? List.of() : collectCompatibleOptions(menu);

        int maxScroll = Math.max(0, options.size() - MAX_VISIBLE_OPTIONS);
        this.popupScrollOffset = Mth.clamp(this.popupScrollOffset, 0, maxScroll);
        int visRows = hardLocked ? 0 : Math.min(MAX_VISIBLE_OPTIONS, options.size());
        int bannerH = partialRestrict ? 14 : 0;
        int cardW = DRAWER_W;
        int cardH = hardLocked ? 40 : (bannerH + (options.isEmpty() ? 56 : (40 + visRows * 17 + 3)));

        float ax = anchor.normU() * screenW;
        float ay = anchor.normV() * screenH;
        if (!this.popupSideLocked || this.lockedScreenW != screenW || this.lockedScreenH != screenH) {
            this.popupGoRight = Math.abs(ax - screenW * 0.5F) < 20.0F || ax >= screenW * 0.5F;
            int minRightX = Math.min(Math.max(10, screenW - cardW - 10), Math.round(screenW * 0.5F + Math.max(48.0F, screenW * 0.13F)));
            int maxLeftX = Math.max(10, Math.round(screenW * 0.5F - Math.max(48.0F, screenW * 0.13F)) - cardW);
            this.lockedCardX = this.popupGoRight
                    ? Mth.clamp(Math.round(ax + 38.0F), minRightX, Math.max(minRightX, screenW - cardW - 10))
                    : Mth.clamp(Math.round(ax - 38.0F - cardW), 10, maxLeftX);
            this.lockedCardY = Mth.clamp(Math.round(ay - cardH * 0.38F), 30, Math.max(30, screenH - cardH - 24));
            this.lockedScreenW = screenW;
            this.lockedScreenH = screenH;
            this.popupSideLocked = true;
        }
        boolean goRight = this.popupGoRight;
        int cardX = this.lockedCardX;
        int cardY = Mth.clamp(this.lockedCardY, 30, Math.max(30, screenH - cardH - 24));
        this.popupBoundsRect = new HitRect(cardX, cardY, cardW, cardH, slotIdx);

        float attachX = goRight ? cardX : (cardX + cardW);
        float attachY = cardY + 8.0F;
        float dxTotal = attachX - ax;
        float dyAbs = Math.abs(attachY - ay);
        float elbowX;
        if ((goRight && dxTotal > 10.0F) || (!goRight && dxTotal < -10.0F)) {
            float maxElbow = Math.max(4.0F, Math.abs(dxTotal) - 8.0F);
            float step = Math.min(dyAbs, maxElbow);
            elbowX = goRight ? (ax + step) : (ax - step);
        } else {
            elbowX = ax + dxTotal * 0.5F;
        }

        float t = Mth.clamp((now - this.popupStartMs) / (float) POPUP_ANIM_MS, 0.0F, 1.0F);

        // 第一段：240ms 渐进激光折线从 3D 锚点射出
        float lineP = easeOutCubic(Mth.clamp(t / 0.58F, 0.0F, 1.0F));
        if (lineP > 0.01F) {
            drawProgressiveLeader(ax, ay, elbowX, attachY, attachX, attachY, g, lineP, alpha);
        }

        // 第二段：小面板从连接侧横向裁切展开
        float cardP = Mth.clamp((t - 0.34F) / 0.66F, 0.0F, 1.0F);
        if (cardP <= 0.02F) {
            return ItemStack.EMPTY;
        }
        float cardUnfold = easeOutQuart(cardP);
        int accent = hardLocked ? COL_RED : (!equipped.isEmpty() ? COL_GREEN : (partialRestrict ? COL_AMBER : COL_CYAN));

        int clipX0 = cardX;
        int clipX1 = cardX + cardW;
        if (cardUnfold < 0.995F) {
            int curW = Math.max(4, Mth.ceil(cardW * cardUnfold));
            if (goRight) {
                clipX1 = cardX + curW;
            } else {
                clipX0 = cardX + cardW - curW;
            }
            g.enableScissor(clipX0, cardY, clipX1, cardY + cardH);
        }

        ItemStack hoveredStack = ItemStack.EMPTY;
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(0.0F, 0.0F, 240.0F);
        try {
            int bgCol = WorkbenchCalloutOverlay.withAlpha(COL_BG, alpha * 0.92F);
            int borderCol = WorkbenchCalloutOverlay.withAlpha(accent, alpha * 0.65F);
            g.fill(cardX, cardY, cardX + cardW, cardY + cardH, bgCol);
            TacticalUiWidgets.drawOutline(g, cardX, cardY, cardW, cardH, borderCol);
            TacticalUiWidgets.drawCornerBrackets(g, cardX, cardY, cardW, cardH, 4,
                    WorkbenchCalloutOverlay.withAlpha(accent, alpha));
            g.fill(cardX, cardY + 2, cardX + 2, cardY + cardH - 2,
                    WorkbenchCalloutOverlay.withAlpha(accent, alpha));

            // 标题栏：槽位名 + 状态计数 + 关闭 ×
            int textAlphaInt = Mth.clamp(Math.round(alpha * Math.min(1.0F, cardUnfold * 1.4F) * 255.0F), 10, 255);
            boolean drawText = alpha * cardUnfold > 0.06F;

            int closeX = cardX + cardW - 14;
            int closeY = cardY + 3;
            boolean closeHover = mouseX >= closeX && mouseX < closeX + 11 && mouseY >= closeY && mouseY < closeY + 11;
            g.fill(closeX, closeY, closeX + 11, closeY + 11, closeHover ? 0x997F1D1D : 0x66162230);
            TacticalUiWidgets.drawOutline(g, closeX, closeY, 11, 11, closeHover ? COL_RED : 0x5538BDF8);
            this.popupCloseRect = new HitRect(closeX, closeY, 11, 11, 0);

            if (drawText) {
                g.drawString(font, TacticalUiWidgets.uiText(anchor.label()), cardX + 6, cardY + 4,
                        (textAlphaInt << 24) | ((hardLocked ? COL_RED : COL_CYAN) & 0x00FFFFFF), false);
                g.drawString(font, TacticalUiWidgets.uiText("×"), closeX + 3, closeY + 1,
                        (textAlphaInt << 24) | (closeHover ? 0x00FFFFFF : 0x0094A3B8), false);

                Component badgeComp;
                int badgeCol;
                if (hardLocked) {
                    badgeComp = TacticalUiWidgets.uiText(Component.translatable("gui.tacz_bnb.helmet_inspect.locked"));
                    badgeCol = COL_RED;
                } else if (maxScroll > 0) {
                    badgeComp = TacticalUiWidgets.uiText((this.popupScrollOffset + 1) + "-"
                            + Math.min(options.size(), this.popupScrollOffset + MAX_VISIBLE_OPTIONS) + "/" + options.size());
                    badgeCol = COL_CYAN;
                } else if (!options.isEmpty()) {
                    badgeComp = TacticalUiWidgets.uiText(Component.translatable("gui.tacz_bnb.helmet_inspect.available", options.size()));
                    badgeCol = COL_GREEN;
                } else {
                    badgeComp = null;
                    badgeCol = COL_MUTED;
                }
                if (badgeComp != null) {
                    int bw = font.width(badgeComp);
                    g.drawString(font, badgeComp, closeX - bw - 4, cardY + 4,
                            (textAlphaInt << 24) | (badgeCol & 0x00FFFFFF), false);
                }
            }

            g.fill(cardX + 4, cardY + 16, cardX + cardW - 4, cardY + 17, 0x3338BDF8);

            // 部分兼容提示条（已装 NVG 时仅允许下颌/防毒面具，不锁定检索）
            int curX = cardX + 5;
            int curY = cardY + 19;
            int curW = cardW - 10;
            if (partialRestrict) {
                g.fill(curX, curY, curX + curW, curY + 12, 0xCC241A0B);
                TacticalUiWidgets.drawOutline(g, curX, curY, curW, 12, 0x88F59E0B);
                if (drawText) {
                    Component notice = TacticalUiWidgets.trimUiToWidth(font, Component.translatable(lockKey), curW - 8);
                    g.drawString(font, notice, curX + 4, curY + 2, (textAlphaInt << 24) | 0x00FCD34D, false);
                }
                curY += bannerH;
            }

            // 当前已装 / 空槽 / 硬锁定原因行
            if (hardLocked) {
                g.fill(curX, curY, curX + curW, curY + 17, 0xCC241015);
                TacticalUiWidgets.drawOutline(g, curX, curY, curW, 17, 0x88EF4444);
                if (drawText) {
                    Component reason = TacticalUiWidgets.trimUiToWidth(font, Component.translatable(lockKey), curW - 8);
                    g.drawString(font, reason, curX + 4, curY + 4, (textAlphaInt << 24) | 0x00FCA5A5, false);
                }
            } else if (equipped.isEmpty()) {
                g.fill(curX, curY, curX + curW, curY + 17, 0x99111926);
                TacticalUiWidgets.drawOutline(g, curX, curY, curW, 17, 0x55334155);
                if (drawText) {
                    g.drawString(font,
                            TacticalUiWidgets.uiText(Component.translatable("gui.tacz_bnb.helmet_inspect.empty_slot")),
                            curX + 5, curY + 4, (textAlphaInt << 24) | 0x0094A3B8, false);
                }
            } else {
                boolean curHover = mouseX >= curX && mouseX < curX + curW - 30
                        && mouseY >= curY && mouseY < curY + 17;
                if (curHover) {
                    hoveredStack = equipped;
                }
                g.fill(curX, curY, curX + curW, curY + 17, curHover ? 0xCC1E2F42 : 0xCC13202E);
                TacticalUiWidgets.drawOutline(g, curX, curY, curW, 17, 0xAA34D399);

                pose.pushPose();
                pose.translate(curX + 2.0F, curY + 2.5F, 0.0F);
                pose.scale(0.75F, 0.75F, 0.75F);
                g.renderItem(equipped, 0, 0);
                pose.popPose();

                int remX = curX + curW - 28;
                int remY = curY + 2;
                boolean remHover = mouseX >= remX && mouseX < remX + 26 && mouseY >= remY && mouseY < remY + 13;
                g.fill(remX, remY, remX + 26, remY + 13, remHover ? 0xFFDC2626 : 0xCC7F1D1D);
                TacticalUiWidgets.drawOutline(g, remX, remY, 26, 13, remHover ? 0xFFFCA5A5 : 0x99EF4444);
                this.popupActionButtons.add(new HitRect(remX, remY, 26, 13, -1));

                if (drawText) {
                    Component itemName = trimModLabel(font, equipped, curW - 48);
                    g.drawString(font, itemName, curX + 16, curY + 4, (textAlphaInt << 24) | 0x00F1F5F9, false);
                    Component remLabel = TacticalUiWidgets.uiText(Component.translatable("gui.tacz_bnb.helmet_inspect.remove"));
                    g.drawCenteredString(font, remLabel, remX + 13, remY + 2, (textAlphaInt << 24) | 0x00FEE2E2);
                }
            }

            // 背包可装配配件列表
            if (!hardLocked) {
                int listTop = curY + 20;
                if (options.isEmpty()) {
                    if (drawText) {
                        Component none = TacticalUiWidgets.uiText(
                                Component.translatable("gui.tacz_bnb.helmet_inspect.no_compatible"));
                        g.drawCenteredString(font, none, cardX + cardW / 2, listTop + 2,
                                (textAlphaInt << 24) | 0x0064748B);
                    }
                } else {
                    int rowW = curW - (maxScroll > 0 ? 11 : 0);
                    int showCount = Math.min(MAX_VISIBLE_OPTIONS, options.size() - this.popupScrollOffset);
                    for (int i = 0; i < showCount; i++) {
                        InventoryOption opt = options.get(this.popupScrollOffset + i);
                        int ry = listTop + i * 17;
                        boolean rowHover = mouseX >= curX && mouseX < curX + rowW && mouseY >= ry && mouseY < ry + 16;
                        if (rowHover) {
                            hoveredStack = opt.stack();
                        }
                        g.fill(curX, ry, curX + rowW, ry + 16, rowHover ? 0xDD0E5A72 : 0xBB0D1622);
                        TacticalUiWidgets.drawOutline(g, curX, ry, rowW, 16, rowHover ? COL_CYAN : 0x7726384B);

                        pose.pushPose();
                        pose.translate(curX + 2.0F, ry + 2.0F, 0.0F);
                        pose.scale(0.75F, 0.75F, 0.75F);
                        g.renderItem(opt.stack(), 0, 0);
                        pose.popPose();

                        if (drawText) {
                            Component optLabel = trimModLabel(font, opt.stack(), rowW - 20);
                            g.drawString(font, optLabel, curX + 16, ry + 4,
                                    (textAlphaInt << 24) | (rowHover ? 0x00FFFFFF : 0x00E2E8F0), false);
                        }
                        this.popupActionButtons.add(new HitRect(curX, ry, rowW, 16, opt.invSlot()));
                    }

                    if (maxScroll > 0) {
                        int sbX = curX + curW - 9;
                        int listH = showCount * 17 - 1;
                        int upH = Math.max(10, (listH - 2) / 2);
                        int dnY = listTop + upH + 2;
                        int dnH = Math.max(10, listH - upH - 2);
                        boolean canUp = this.popupScrollOffset > 0;
                        boolean canDn = this.popupScrollOffset < maxScroll;
                        boolean upHover = canUp && mouseX >= sbX && mouseX < sbX + 9 && mouseY >= listTop && mouseY < listTop + upH;
                        boolean dnHover = canDn && mouseX >= sbX && mouseX < sbX + 9 && mouseY >= dnY && mouseY < dnY + dnH;

                        g.fill(sbX, listTop, sbX + 9, listTop + upH, upHover ? 0xDD0E7490 : 0xBB0D1622);
                        TacticalUiWidgets.drawOutline(g, sbX, listTop, 9, upH, canUp ? (upHover ? COL_CYAN : 0xFF334155) : 0xFF1E293B);
                        TacticalUiWidgets.drawScrollArrow(g, sbX + 4, listTop + Math.max(2, upH / 2 - 2), true,
                                canUp ? 0xFFE2E8F0 : 0xFF475569);

                        g.fill(sbX, dnY, sbX + 9, dnY + dnH, dnHover ? 0xDD0E7490 : 0xBB0D1622);
                        TacticalUiWidgets.drawOutline(g, sbX, dnY, 9, dnH, canDn ? (dnHover ? COL_CYAN : 0xFF334155) : 0xFF1E293B);
                        TacticalUiWidgets.drawScrollArrow(g, sbX + 4, dnY + Math.min(dnH - 3, dnH / 2 + 1), false,
                                canDn ? 0xFFE2E8F0 : 0xFF475569);

                        if (canUp) {
                            this.popupScrollUpRect = new HitRect(sbX, listTop, 9, upH, 0);
                        }
                        if (canDn) {
                            this.popupScrollDownRect = new HitRect(sbX, dnY, 9, dnH, 0);
                        }
                    }
                }
            }
        } finally {
            pose.popPose();
            if (cardUnfold < 0.995F) {
                g.disableScissor();
            }
        }
        return hoveredStack;
    }

    private static void drawProgressiveLeader(
            float ax,
            float ay,
            float elbowX,
            float elbowY,
            float attachX,
            float attachY,
            GuiGraphics g,
            float lineP,
            float alpha
    ) {
        float len1 = (float) Math.hypot(elbowX - ax, elbowY - ay);
        float len2 = (float) Math.hypot(attachX - elbowX, attachY - elbowY);
        float total = Math.max(1.0F, len1 + len2);
        float drawDist = total * lineP;
        int coreCol = WorkbenchCalloutOverlay.withAlpha(0xFF67E8F9, 0.92F * alpha);
        int glowCol = WorkbenchCalloutOverlay.withAlpha(COL_CYAN, 0.30F * alpha);

        float tipX = ax;
        float tipY = ay;
        float s1 = Math.min(drawDist, len1);
        if (s1 > 0.25F && len1 > 0.25F) {
            float r1 = s1 / len1;
            float ex = Mth.lerp(r1, ax, elbowX);
            float ey = Mth.lerp(r1, ay, elbowY);
            WorkbenchCalloutOverlay.drawRaySegment(g, ax, ay, ex, ey, 1.5F, glowCol);
            WorkbenchCalloutOverlay.drawRaySegment(g, ax, ay, ex, ey, 0.5F, coreCol);
            tipX = ex;
            tipY = ey;
        }
        if (drawDist >= len1 && len1 > 0.25F) {
            PoseStack pose = g.pose();
            pose.pushPose();
            pose.translate(elbowX, elbowY, 240.0F);
            pose.scale(0.25F, 0.25F, 1.0F);
            g.fill(-3, -3, 3, 3, WorkbenchCalloutOverlay.withAlpha(0xFFCFFAFE, alpha));
            pose.popPose();

            float s2 = Math.min(drawDist - len1, len2);
            if (s2 > 0.25F && len2 > 0.25F) {
                float r2 = s2 / len2;
                float ex = Mth.lerp(r2, elbowX, attachX);
                float ey = Mth.lerp(r2, elbowY, attachY);
                WorkbenchCalloutOverlay.drawRaySegment(g, elbowX, elbowY, ex, ey, 1.5F, glowCol);
                WorkbenchCalloutOverlay.drawRaySegment(g, elbowX, elbowY, ex, ey, 0.5F, coreCol);
                tipX = ex;
                tipY = ey;
            }
        }
        if (lineP > 0.02F && lineP < 0.99F) {
            PoseStack pose = g.pose();
            pose.pushPose();
            pose.translate(tipX, tipY, 242.0F);
            pose.scale(0.25F, 0.25F, 1.0F);
            g.fill(-5, -5, 5, 5, WorkbenchCalloutOverlay.withAlpha(COL_CYAN, 0.45F * alpha));
            g.fill(-3, -3, 3, 3, 0xFFF0FDFF);
            pose.popPose();
        }
    }

    boolean mouseClicked(HelmetScreen screen, double mouseX, double mouseY, int button) {
        if (button != 0) {
            return false;
        }
        HelmetMenu menu = screen.getMenu();
        ItemStack helmet = menu.getLiveHeldStack();

        // 1. 右上角微胶囊
        if (this.equipBtnRect != null && this.equipBtnRect.contains(mouseX, mouseY)) {
            TacticalUiSounds.playButtonConfirm(Minecraft.getInstance().getSoundManager());
            if (!LinkedDummyTracker.isClientSlotBlocked(ArmorSlotHelper.SLOT_HELMET)) {
                HelmetInspectController.beginEquipExit(helmet);
            }
            BastionNetwork.sendEquipHeldHelmet(menu.containerId);
            return true;
        }
        if (this.foldBtnRect != null && this.foldBtnRect.contains(mouseX, mouseY)) {
            screen.togglePreviewDeployed();
            HelmetInspectController.setPreviewDeployed(screen.isPreviewDeployed());
            TacticalUiSounds.playButtonToggle(screen.isPreviewDeployed() ? 1.06F : 0.94F);
            return true;
        }
        if (this.classicBtnRect != null && this.classicBtnRect.contains(mouseX, mouseY)) {
            TacticalUiSounds.playButtonClick(1.00F);
            screen.toggleImmersiveMode();
            return true;
        }

        // 2. 已展开的微面板交互
        if (this.popupCloseRect != null && this.popupCloseRect.contains(mouseX, mouseY)) {
            closePopup();
            TacticalUiSounds.playButtonClick(0.92F);
            return true;
        }
        if (this.popupScrollUpRect != null && this.popupScrollUpRect.contains(mouseX, mouseY)) {
            this.popupScrollOffset = Math.max(0, this.popupScrollOffset - 1);
            TacticalUiSounds.playButtonClick(1.12F);
            return true;
        }
        if (this.popupScrollDownRect != null && this.popupScrollDownRect.contains(mouseX, mouseY)) {
            this.popupScrollOffset++;
            TacticalUiSounds.playButtonClick(0.95F);
            return true;
        }
        for (HitRect btn : this.popupActionButtons) {
            if (btn.contains(mouseX, mouseY) && this.activePopupSlot >= 0) {
                int actionSlot = btn.value();
                Minecraft mc = Minecraft.getInstance();
                if (actionSlot < 0 || (mc.player != null && actionSlot < mc.player.getInventory().items.size())) {
                    BastionNetwork.CHANNEL.sendToServer(
                            new BastionNetwork.C2SRefitHelmetPacket(menu.containerId, this.activePopupSlot, actionSlot));
                    HelmetInspectController.triggerRefitImpulse(actionSlot >= 0);
                }
                return true;
            }
        }
        if (this.popupBoundsRect != null && this.popupBoundsRect.contains(mouseX, mouseY)) {
            return true;
        }

        // 3. 点击 3D 头盔投影锚点（背面锚点触发腕翻亮面动画，正面直接折线展开）
        List<HelmetInspectController.ProjectedAnchor> anchors = HelmetInspectController.getProjectedAnchors();
        HelmetInspectController.ProjectedAnchor hit = findHoveredAnchor(anchors, mouseX, mouseY, screen.width, screen.height);
        if (hit != null) {
            this.lockRingSlot = hit.slotIndex();
            this.lockRingStartMs = Util.getMillis();
            if (hit.occluded()) {
                closePopup();
                HelmetInspectController.focusAnchor(hit.slotIndex(), hit.focusYaw(), hit.focusPitch(), true);
                TacticalUiSounds.playButtonClick(1.04F);
            } else {
                HelmetInspectController.focusAnchor(hit.slotIndex(), hit.focusYaw(), hit.focusPitch(), false);
                openPopupForSlot(hit.slotIndex(), Util.getMillis());
                TacticalUiSounds.playButtonClick(1.12F);
            }
            return true;
        }

        // 4. 点击空白处收起小面板并开始手动 360° 拖拽翻看头盔
        closePopup();
        this.draggingHelmet = true;
        this.dragAccumDist = 0.0F;
        return true;
    }

    boolean mouseReleased(int button) {
        if (button == 0) {
            this.draggingHelmet = false;
        }
        return false;
    }

    boolean mouseDragged(int button, double dragX, double dragY) {
        if (button == 0 && this.draggingHelmet) {
            this.dragAccumDist += (float) Math.hypot(dragX, dragY);
            if (this.dragAccumDist > 4.0F) {
                closePopup();
            }
            HelmetInspectController.applyManualDrag((float) dragX, (float) dragY);
            return true;
        }
        return false;
    }

    boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (this.popupBoundsRect != null && this.popupBoundsRect.contains(mouseX, mouseY)) {
            if (delta > 0) {
                this.popupScrollOffset = Math.max(0, this.popupScrollOffset - 1);
            } else if (delta < 0) {
                this.popupScrollOffset++;
            }
            return true;
        }
        HelmetInspectController.adjustZoom((float) delta * 0.14F);
        return true;
    }

    private void closePopup() {
        this.activePopupSlot = -1;
        this.popupSideLocked = false;
        this.lockedCardX = -1;
        this.lockedCardY = -1;
    }

    private void openPopupForSlot(int slotIndex, long now) {
        this.activePopupSlot = slotIndex;
        this.popupStartMs = now;
        this.popupScrollOffset = 0;
        this.popupSideLocked = false;
        this.lockedCardX = -1;
        this.lockedCardY = -1;
    }

    @Nullable
    private HelmetInspectController.ProjectedAnchor findHoveredAnchor(
            List<HelmetInspectController.ProjectedAnchor> anchors,
            double mouseX,
            double mouseY,
            int screenW,
            int screenH
    ) {
        if ((this.activePopupSlot >= 0 && this.prevPopupBoundsRect != null && this.prevPopupBoundsRect.contains(mouseX, mouseY))
                || (this.popupBoundsRect != null && this.popupBoundsRect.contains(mouseX, mouseY))
                || (this.equipBtnRect != null && this.equipBtnRect.contains(mouseX, mouseY))
                || (this.foldBtnRect != null && this.foldBtnRect.contains(mouseX, mouseY))
                || (this.classicBtnRect != null && this.classicBtnRect.contains(mouseX, mouseY))) {
            return null;
        }
        HelmetInspectController.ProjectedAnchor best = null;
        double bestDistSq = 11.5D * 11.5D;
        float bestDepth = -Float.MAX_VALUE;
        for (HelmetInspectController.ProjectedAnchor anchor : anchors) {
            float ax = anchor.normU() * screenW;
            float ay = anchor.normV() * screenH;
            double dx = mouseX - ax;
            double dy = mouseY - ay;
            double distSq = dx * dx + dy * dy;
            if (distSq <= bestDistSq
                    && (best == null || anchor.depthZ() > bestDepth + 0.04F || distSq < bestDistSq - 9.0D)) {
                bestDistSq = distSq;
                bestDepth = anchor.depthZ();
                best = anchor;
            }
        }
        return best;
    }

    @Nullable
    private static HelmetInspectController.ProjectedAnchor findAnchorBySlot(
            List<HelmetInspectController.ProjectedAnchor> anchors,
            int slotIndex
    ) {
        for (HelmetInspectController.ProjectedAnchor a : anchors) {
            if (a.slotIndex() == slotIndex) {
                return a;
            }
        }
        return null;
    }

    private List<InventoryOption> collectCompatibleOptions(HelmetMenu menu) {
        List<InventoryOption> list = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || this.activePopupSlot < 0) {
            return list;
        }
        Inventory inv = mc.player.getInventory();
        for (int i = 0; i < inv.items.size(); i++) {
            ItemStack st = inv.items.get(i);
            if (!st.isEmpty() && menu.canPlaceInHelmetSlot(this.activePopupSlot, st)) {
                list.add(new InventoryOption(i, st));
            }
        }
        return list;
    }

    private static Component trimModLabel(Font font, ItemStack stack, int maxPx) {
        String suffix = "";
        HelmetModuleSpec spec = HelmetModuleSpec.of(stack);
        if (spec != null && spec.hasBattery()) {
            suffix = " " + HelmetStorage.getBatteryPercent(stack) + "%";
        }
        int suffixW = suffix.isEmpty() ? 0 : font.width(TacticalUiWidgets.uiText(suffix));
        int nameBudget = Math.max(24, maxPx - suffixW);
        Component trimmed = TacticalUiWidgets.trimUiToWidth(font, stack.getHoverName(), nameBudget);
        return suffix.isEmpty()
                ? trimmed
                : trimmed.copy().append(TacticalUiWidgets.uiText(suffix).withStyle(ChatFormatting.AQUA));
    }

    private static Component buildCompactModTag(ItemStack stack) {
        String name = stack.getHoverName().getString();
        HelmetModuleSpec spec = HelmetModuleSpec.of(stack);
        if (spec != null && spec.hasBattery()) {
            return Component.literal(name + " · " + HelmetStorage.getBatteryPercent(stack) + "%");
        }
        if (stack.getItem() instanceof HelmetModuleItem mod && mod.getBonusHeadshotReduction() > 0.001F) {
            return Component.literal(name + " · +" + Math.round(mod.getBonusHeadshotReduction() * 100.0F) + "%");
        }
        return Component.literal(name);
    }

    private static Component buildAnchorHoverTag(
            HelmetMenu menu,
            ItemStack helmet,
            HelmetInspectController.ProjectedAnchor anchor
    ) {
        if (anchor.occluded()) {
            return Component.literal(anchor.label() + " · ")
                    .append(Component.translatable("gui.tacz_bnb.helmet_inspect.click_flip").withStyle(ChatFormatting.GOLD));
        }
        ItemStack installed = menu.getSlot(anchor.slotIndex()).getItem();
        if (installed.isEmpty() && !helmet.isEmpty()) {
            installed = HelmetStorage.getModule(helmet, anchor.slotIndex());
        }
        if (!installed.isEmpty()) {
            return Component.literal(anchor.label() + " · ")
                    .append(installed.getHoverName().copy().withStyle(ChatFormatting.GREEN));
        }
        String lockKey = menu.getSlotLockReasonKey(anchor.slotIndex());
        if (lockKey != null) {
            ChatFormatting lockColor = menu.isSlotHardLocked(anchor.slotIndex())
                    ? ChatFormatting.RED
                    : ChatFormatting.GOLD;
            return Component.literal(anchor.label() + " · ")
                    .append(Component.translatable(lockKey).withStyle(lockColor));
        }
        return Component.literal(anchor.label() + " · ")
                .append(Component.translatable("gui.tacz_bnb.helmet_inspect.empty_slot").withStyle(ChatFormatting.GRAY));
    }

    private static String buildHelmetStatsLine(TacticalHelmetItem th, ItemStack helmet) {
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
        sb.append(Component.translatable("gui.tacz_bnb.workbench.spec.armor", formatNum(totalArmor)).getString())
                .append("  ")
                .append(Component.translatable("gui.tacz_bnb.workbench.spec.headshot",
                        headshotPct, String.format("%.2f", th.getHeadshotMultiplierCap())).getString())
                .append("  ")
                .append(Component.translatable("gui.tacz_bnb.workbench.spec.blast", blastPct).getString());
        ItemStack cw = HelmetStorage.getModule(helmet, HelmetStorage.SLOT_COUNTERWEIGHT);
        HelmetModuleSpec cwSpec = HelmetModuleSpec.of(cw);
        if (cwSpec != null && cwSpec.hasBattery()) {
            sb.append("  ").append(HelmetStorage.getBatteryPercent(cw)).append("%");
        }
        return sb.toString();
    }

    private static String formatNum(double v) {
        if (Math.abs(v - Math.round(v)) < 0.05) {
            return Long.toString(Math.round(v));
        }
        return String.format("%.1f", v);
    }

    private static float easeOutCubic(float p) {
        float inv = 1.0F - Mth.clamp(p, 0.0F, 1.0F);
        return 1.0F - inv * inv * inv;
    }

    private static float easeOutQuart(float p) {
        float inv = 1.0F - Mth.clamp(p, 0.0F, 1.0F);
        return 1.0F - inv * inv * inv * inv;
    }
}
