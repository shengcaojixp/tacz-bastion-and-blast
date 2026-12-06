package com.taczbastion.client.screen;

import com.mojang.blaze3d.vertex.PoseStack;
import com.taczbastion.blast.GrenadeItem;
import com.taczbastion.blast.OrdnanceItem;
import com.taczbastion.client.ArmorInspectController;
import com.taczbastion.entity.LinkedDummyTracker;
import com.taczbastion.item.BallisticPlateItem;
import com.taczbastion.item.ChestRigItem;
import com.taczbastion.item.ChestRigSpec;
import com.taczbastion.item.FlagPatchItem;
import com.taczbastion.item.ModularArmorPieceItem;
import com.taczbastion.item.PlateCarrierItem;
import com.taczbastion.item.PlateCarrierStorage;
import com.taczbastion.menu.BaseHeldItemMenu;
import com.taczbastion.menu.ChestRigMenu;
import com.taczbastion.menu.PlateCarrierMenu;
import com.taczbastion.network.BastionNetwork;
import com.taczbastion.util.ArmorSlotHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * 实景手持防弹衣 / 战术弹挂全微抽屉覆盖层（无固定大面板）：
 * - 3D 表面实时投影装配锚点与携行袋锚点；
 * - 装备位抽屉：当前已装 + 一键卸下 + 背包适配列表（防弹衣插板同步触发另一只手 3D 塞板/抽板仪式动画）；
 * - 袋位/背包微抽屉（全微抽屉流）：上部紧凑显示已装格位，点击直接取出；下部优先排列适配弹药/投掷物/战术补给，点击即装。
 */
final class ArmorInspectOverlay {
    private static final long POPUP_ANIM_MS = 240L;
    private static final long LOCK_RING_MS = 280L;
    private static final int DRAWER_W = 164;
    private static final int MAX_VISIBLE_OPTIONS = 4;

    private static final int ACT_EQUIP_PART = 0;
    private static final int ACT_UNEQUIP_PART = 1;
    private static final int ACT_TAKE_POUCH = 2;
    private static final int ACT_LOAD_POUCH = 3;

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

    private record DrawerAction(int x, int y, int w, int h, int actionType, int value) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private record InventoryOption(int invSlot, ItemStack stack, int priority) {
    }

    private int activePopupAnchor = -1;
    private long popupStartMs = 0L;
    private int popupScrollOffset = 0;
    private boolean popupSideLocked = false;
    private boolean popupGoRight = true;
    private int lockedCardX = -1;
    private int lockedCardY = -1;
    private int lockedScreenW = -1;
    private int lockedScreenH = -1;
    private long lockRingStartMs = 0L;
    private int lockRingAnchor = -1;

    private boolean draggingArmor = false;
    private float dragAccumDist = 0.0F;

    @Nullable
    private HitRect equipBtnRect = null;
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
    private final List<DrawerAction> drawerActions = new ArrayList<>();

    void reset() {
        closePopup();
        this.popupStartMs = 0L;
        this.popupScrollOffset = 0;
        this.lockRingStartMs = 0L;
        this.lockRingAnchor = -1;
        this.draggingArmor = false;
        this.dragAccumDist = 0.0F;
        this.prevPopupBoundsRect = null;
        clearHitRects();
    }

    boolean hasOpenPopup() {
        return this.activePopupAnchor >= 0;
    }

    void closePopup() {
        this.activePopupAnchor = -1;
        this.popupSideLocked = false;
        this.lockedCardX = -1;
        this.lockedCardY = -1;
    }

    private void openPopupForAnchor(int anchorId, long now) {
        this.activePopupAnchor = anchorId;
        this.popupStartMs = now;
        this.popupScrollOffset = 0;
        this.popupSideLocked = false;
        this.lockedCardX = -1;
        this.lockedCardY = -1;
    }

    private void clearHitRects() {
        this.equipBtnRect = null;
        this.classicBtnRect = null;
        this.popupCloseRect = null;
        this.popupScrollUpRect = null;
        this.popupScrollDownRect = null;
        this.popupBoundsRect = null;
        this.drawerActions.clear();
    }

    void renderCarrier(PlateCarrierScreen screen, GuiGraphics g, Font font, int mouseX, int mouseY) {
        renderCommon(screen, screen.getMenu(), screen.isHeldInHand(), true, g, font, mouseX, mouseY);
    }

    void renderChestRig(ChestRigScreen screen, GuiGraphics g, Font font, int mouseX, int mouseY) {
        renderCommon(screen, screen.getMenu(), screen.isHeldInHand(), false, g, font, mouseX, mouseY);
    }

    private void renderCommon(
            AbstractContainerScreen<?> screen,
            BaseHeldItemMenu menu,
            boolean heldInHand,
            boolean isCarrier,
            GuiGraphics g,
            Font font,
            int mouseX,
            int mouseY
    ) {
        this.prevPopupBoundsRect = this.activePopupAnchor >= 0 ? this.popupBoundsRect : null;
        clearHitRects();
        long now = Util.getMillis();

        int flipReadyAnchor = ArmorInspectController.consumeFlipRevealReadyAnchor();
        if (flipReadyAnchor >= 0) {
            openPopupForAnchor(flipReadyAnchor, now);
            TacticalUiSounds.playButtonClick(1.16F);
        }

        int screenW = screen.width;
        int screenH = screen.height;
        ItemStack gear = menu.getLiveHeldStack();

        // 1. 极轻电影暗角
        g.fillGradient(0, 0, screenW, 28, 0x5804080E, 0x0004080E);
        g.fillGradient(0, Math.max(0, screenH - 26), screenW, screenH, 0x0004080E, 0x6204080E);

        // 2. 左上角装备标题与实时核心参数
        if (!gear.isEmpty()) {
            Component nameComp = TacticalUiWidgets.trimUiToWidth(font, gear.getHoverName(), Math.max(120, screenW / 2 - 20));
            g.drawString(font, nameComp, 10, 9, COL_TEXT, false);
            String stats = isCarrier ? buildCarrierStatsLine(gear) : buildRigStatsLine(gear);
            g.drawString(font, TacticalUiWidgets.uiText(stats), 10, 21, 0xFFD0DCE8, false);
        }

        // 3. 右上角微胶囊（[穿上]、[经典]）
        Component hoveredPillHint = renderTopRightPills(heldInHand, g, font, screenW, mouseX, mouseY);

        // 4. 左下角操控提示
        Component hintText = TacticalUiWidgets.trimUiToWidth(
                font,
                Component.translatable("gui.tacz_bnb.armor_inspect.controls"),
                Math.max(120, screenW - 20)
        );
        g.drawString(font, hintText, 10, screenH - 16, 0xA894A3B8, false);

        // 5. 3D 实时投影锚点
        List<ArmorInspectController.ProjectedAnchor> anchors = ArmorInspectController.getProjectedAnchors();
        float anchorAlpha = ArmorInspectController.getLiftSettledAlpha();
        ArmorInspectController.ProjectedAnchor hoveredAnchor = findHoveredAnchor(anchors, mouseX, mouseY, screenW, screenH);

        if (anchorAlpha > 0.04F && !anchors.isEmpty()) {
            renderProjectedAnchors(g, anchors, hoveredAnchor, anchorAlpha, screenW, screenH, now);
        }

        // 6. 渐进折线与微型抽屉
        ItemStack hoveredDrawerStack = ItemStack.EMPTY;
        if (this.activePopupAnchor >= 0 && anchorAlpha > 0.10F && !ArmorInspectController.isWaitingForFlipReveal()) {
            ArmorInspectController.ProjectedAnchor targetAnchor = findAnchorById(anchors, this.activePopupAnchor);
            if (targetAnchor != null) {
                hoveredDrawerStack = renderLeaderAndMicroDrawer(
                        g, font, menu, gear, targetAnchor, screenW, screenH, mouseX, mouseY, anchorAlpha, now
                );
            }
        }

        // 7. 轻量紧凑悬浮签（不渲染原版紫框 Tooltip）
        if (!hoveredDrawerStack.isEmpty()) {
            Component tip = buildCompactItemTag(hoveredDrawerStack);
            WorkbenchCalloutOverlay.renderCompactTag(g, font, tip, mouseX, mouseY, screenW, screenH, COL_CYAN);
        } else if (hoveredPillHint != null) {
            WorkbenchCalloutOverlay.renderCompactTag(g, font, hoveredPillHint, mouseX, mouseY, screenW, screenH, COL_GREEN);
        } else if (hoveredAnchor != null
                && (hoveredAnchor.anchorId() != this.activePopupAnchor || ArmorInspectController.isWaitingForFlipReveal())) {
            Component tag = buildAnchorHoverTag(menu, gear, hoveredAnchor);
            int accent = hoveredAnchor.occluded() ? COL_AMBER : (hoveredAnchor.equipped() ? COL_GREEN : COL_CYAN);
            WorkbenchCalloutOverlay.renderCompactTag(g, font, tag, mouseX, mouseY, screenW, screenH, accent);
        }
    }

    @Nullable
    private Component renderTopRightPills(
            boolean heldInHand,
            GuiGraphics g,
            Font font,
            int screenW,
            int mouseX,
            int mouseY
    ) {
        Component hoveredHint = null;
        int rx = screenW - 10;
        int py = 8;
        int ph = 15;

        Component classicLabel = TacticalUiWidgets.uiText(Component.translatable("gui.tacz_bnb.armor_inspect.mode_classic"));
        int classicW = Math.max(30, font.width(classicLabel) + 12);
        rx -= classicW;
        boolean classicHover = mouseX >= rx && mouseX < rx + classicW && mouseY >= py && mouseY < py + ph;
        drawMiniPill(g, font, rx, py, classicW, ph, classicLabel, COL_CYAN, classicHover);
        this.classicBtnRect = new HitRect(rx, py, classicW, ph, 0);

        if (heldInHand) {
            Component equipLabel = TacticalUiWidgets.uiText(Component.translatable("gui.tacz_bnb.armor_inspect.equip"));
            int equipW = Math.max(34, font.width(equipLabel) + 14);
            rx -= (equipW + 4);
            boolean equipHover = mouseX >= rx && mouseX < rx + equipW && mouseY >= py && mouseY < py + ph;
            drawMiniPill(g, font, rx, py, equipW, ph, equipLabel, COL_GREEN, equipHover);
            this.equipBtnRect = new HitRect(rx, py, equipW, ph, 0);
            if (equipHover) {
                hoveredHint = Component.translatable("gui.tacz_bnb.armor_inspect.equip_hint");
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
            List<ArmorInspectController.ProjectedAnchor> anchors,
            @Nullable ArmorInspectController.ProjectedAnchor hoveredAnchor,
            float alpha,
            int screenW,
            int screenH,
            long now
    ) {
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(0.0F, 0.0F, 220.0F);
        try {
            for (ArmorInspectController.ProjectedAnchor anchor : anchors) {
                float ax = anchor.normU() * screenW;
                float ay = anchor.normV() * screenH;
                boolean selected = anchor.anchorId() == this.activePopupAnchor;
                boolean hovered = hoveredAnchor == anchor;

                if (anchor.occluded() && !selected) {
                    float occAlpha = alpha * (hovered ? 0.78F : 0.36F);
                    int occCol = hovered ? COL_AMBER : (anchor.equipped() ? COL_GREEN : 0xFFB0C4D8);
                    drawOccludedAnchorGlyph(g, ax, ay, occCol, occAlpha, hovered);
                } else {
                    float frontAlpha = alpha * (selected || hovered ? 1.0F : 0.88F);
                    int ringCol = selected ? COL_CYAN : (anchor.equipped() ? COL_GREEN : (hovered ? 0xFFFFFFFF : 0xFFDCE7F2));
                    drawFrontAnchorGlyph(g, ax, ay, ringCol, frontAlpha, anchor.equipped(), hovered, selected);
                }

                if (this.lockRingAnchor == anchor.anchorId() && this.lockRingStartMs > 0L) {
                    long age = now - this.lockRingStartMs;
                    if (age < LOCK_RING_MS) {
                        float rp = easeOutCubic(age / (float) LOCK_RING_MS);
                        float rad = Mth.lerp(rp, 4.5F, 14.0F);
                        float ra = (1.0F - rp) * 0.85F * alpha;
                        WorkbenchCalloutOverlay.drawCircleRing(g, ax, ay, rad, 0.55F,
                                WorkbenchCalloutOverlay.withAlpha(COL_CYAN, ra));
                    } else {
                        this.lockRingAnchor = -1;
                    }
                }
            }
        } finally {
            pose.popPose();
        }
    }

    private ItemStack renderLeaderAndMicroDrawer(
            GuiGraphics g,
            Font font,
            BaseHeldItemMenu menu,
            ItemStack gear,
            ArmorInspectController.ProjectedAnchor anchor,
            int screenW,
            int screenH,
            int mouseX,
            int mouseY,
            float alpha,
            long now
    ) {
        int anchorId = anchor.anchorId();
        boolean isPouchDrawer = isPouchGroupAnchor(anchorId);

        List<InventoryOption> options = isPouchDrawer
                ? collectPouchQuickLoadOptions(menu, anchorId)
                : collectCompatiblePartOptions(gear, anchorId);
        int maxScroll = Math.max(0, options.size() - MAX_VISIBLE_OPTIONS);
        this.popupScrollOffset = Mth.clamp(this.popupScrollOffset, 0, maxScroll);

        int[] slotRange = isPouchDrawer ? resolvePouchSlotRange(menu, anchorId) : new int[]{0, 0};
        int groupSlots = Math.max(0, slotRange[1] - slotRange[0]);
        int cols = Math.max(1, Math.min(8, groupSlots));
        int gridRows = isPouchDrawer && groupSlots > 0 ? (groupSlots + cols - 1) / cols : 0;

        int visOpts = Math.min(MAX_VISIBLE_OPTIONS, options.size());
        int cardW = DRAWER_W;
        int cardH;
        if (isPouchDrawer) {
            int stripH = 11 + gridRows * 18;
            int optH = 12 + (options.isEmpty() ? 16 : visOpts * 17);
            cardH = 20 + stripH + 4 + optH + 4;
        } else {
            cardH = options.isEmpty() ? 56 : (40 + visOpts * 17 + 3);
        }

        float ax = anchor.normU() * screenW;
        float ay = anchor.normV() * screenH;
        if (!this.popupSideLocked || this.lockedScreenW != screenW || this.lockedScreenH != screenH) {
            this.popupGoRight = Math.abs(ax - screenW * 0.5F) < 20.0F || ax >= screenW * 0.5F;
            int minRightX = Math.min(Math.max(10, screenW - cardW - 10), Math.round(screenW * 0.5F + Math.max(70.0F, screenW * 0.20F)));
            int maxLeftX = Math.max(10, Math.round(screenW * 0.5F - Math.max(70.0F, screenW * 0.20F)) - cardW);
            this.lockedCardX = this.popupGoRight
                    ? Mth.clamp(Math.round(ax + 38.0F), minRightX, Math.max(minRightX, screenW - cardW - 10))
                    : Mth.clamp(Math.round(ax - 38.0F - cardW), 10, maxLeftX);
            this.lockedCardY = Mth.clamp(Math.round(ay - cardH * 0.36F), 30, Math.max(30, screenH - cardH - 24));
            this.lockedScreenW = screenW;
            this.lockedScreenH = screenH;
            this.popupSideLocked = true;
        }
        boolean goRight = this.popupGoRight;
        int cardX = this.lockedCardX;
        int cardY = Mth.clamp(this.lockedCardY, 30, Math.max(30, screenH - cardH - 24));
        this.popupBoundsRect = new HitRect(cardX, cardY, cardW, cardH, anchorId);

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
        float lineP = easeOutCubic(Mth.clamp(t / 0.58F, 0.0F, 1.0F));
        if (lineP > 0.01F) {
            drawProgressiveLeader(ax, ay, elbowX, attachY, attachX, attachY, g, lineP, alpha);
        }

        float cardP = Mth.clamp((t - 0.34F) / 0.66F, 0.0F, 1.0F);
        if (cardP <= 0.02F) {
            return ItemStack.EMPTY;
        }
        float cardUnfold = easeOutQuart(cardP);
        int accent = anchor.equipped() ? COL_GREEN : (isPouchDrawer ? COL_AMBER : COL_CYAN);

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
            g.fill(cardX, cardY, cardX + cardW, cardY + cardH,
                    WorkbenchCalloutOverlay.withAlpha(COL_BG, alpha * 0.92F));
            TacticalUiWidgets.drawOutline(g, cardX, cardY, cardW, cardH,
                    WorkbenchCalloutOverlay.withAlpha(accent, alpha * 0.65F));
            TacticalUiWidgets.drawCornerBrackets(g, cardX, cardY, cardW, cardH, 4,
                    WorkbenchCalloutOverlay.withAlpha(accent, alpha));
            g.fill(cardX, cardY + 2, cardX + 2, cardY + cardH - 2,
                    WorkbenchCalloutOverlay.withAlpha(accent, alpha));

            int textAlphaInt = Mth.clamp(Math.round(alpha * Math.min(1.0F, cardUnfold * 1.4F) * 255.0F), 10, 255);
            boolean drawText = alpha * cardUnfold > 0.06F;

            int closeX = cardX + cardW - 14;
            int closeY = cardY + 3;
            boolean closeHover = mouseX >= closeX && mouseX < closeX + 11 && mouseY >= closeY && mouseY < closeY + 11;
            g.fill(closeX, closeY, closeX + 11, closeY + 11, closeHover ? 0x997F1D1D : 0x66162230);
            TacticalUiWidgets.drawOutline(g, closeX, closeY, 11, 11, closeHover ? COL_RED : 0x5538BDF8);
            this.popupCloseRect = new HitRect(closeX, closeY, 11, 11, 0);

            if (drawText) {
                Component titleComp = TacticalUiWidgets.uiText(Component.translatable(anchor.labelKey()));
                g.drawString(font, titleComp, cardX + 6, cardY + 4,
                        (textAlphaInt << 24) | (COL_CYAN & 0x00FFFFFF), false);
                g.drawString(font, TacticalUiWidgets.uiText("×"), closeX + 3, closeY + 1,
                        (textAlphaInt << 24) | (closeHover ? 0x00FFFFFF : 0x0094A3B8), false);

                Component badgeComp = null;
                int badgeCol = COL_MUTED;
                if (isPouchDrawer) {
                    int filledCnt = countFilledSlots(menu, slotRange[0], slotRange[1]);
                    badgeComp = TacticalUiWidgets.uiText(filledCnt + "/" + groupSlots);
                    badgeCol = filledCnt > 0 ? COL_GREEN : COL_MUTED;
                } else if (maxScroll > 0) {
                    badgeComp = TacticalUiWidgets.uiText((this.popupScrollOffset + 1) + "-"
                            + Math.min(options.size(), this.popupScrollOffset + MAX_VISIBLE_OPTIONS) + "/" + options.size());
                    badgeCol = COL_CYAN;
                } else if (!options.isEmpty()) {
                    badgeComp = TacticalUiWidgets.uiText(Component.translatable("gui.tacz_bnb.helmet_inspect.available", options.size()));
                    badgeCol = COL_GREEN;
                }
                if (badgeComp != null) {
                    int bw = font.width(badgeComp);
                    g.drawString(font, badgeComp, closeX - bw - 4, cardY + 4,
                            (textAlphaInt << 24) | (badgeCol & 0x00FFFFFF), false);
                }
            }

            g.fill(cardX + 4, cardY + 16, cardX + cardW - 4, cardY + 17, 0x3338BDF8);

            if (isPouchDrawer) {
                hoveredStack = renderPouchDrawerBody(
                        g, font, menu, options, slotRange, cols, gridRows,
                        cardX, cardY, cardW, mouseX, mouseY, textAlphaInt, drawText, maxScroll
                );
            } else {
                hoveredStack = renderPartDrawerBody(
                        g, font, gear, anchorId, options,
                        cardX, cardY, cardW, mouseX, mouseY, textAlphaInt, drawText, maxScroll
                );
            }
        } finally {
            pose.popPose();
            if (cardUnfold < 0.995F) {
                g.disableScissor();
            }
        }
        return hoveredStack;
    }

    private ItemStack renderPartDrawerBody(
            GuiGraphics g,
            Font font,
            ItemStack gear,
            int anchorId,
            List<InventoryOption> options,
            int cardX,
            int cardY,
            int cardW,
            int mouseX,
            int mouseY,
            int textAlphaInt,
            boolean drawText,
            int maxScroll
    ) {
        ItemStack hoveredStack = ItemStack.EMPTY;
        ItemStack equipped = getEquippedStackForAnchor(gear, anchorId);
        int curX = cardX + 5;
        int curY = cardY + 19;
        int curW = cardW - 10;

        if (equipped.isEmpty()) {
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

            PoseStack pose = g.pose();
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
            this.drawerActions.add(new DrawerAction(remX, remY, 26, 13, ACT_UNEQUIP_PART, -1));

            if (drawText) {
                Component label = trimGearOptionLabel(font, equipped, curW - 48);
                g.drawString(font, label, curX + 16, curY + 4, (textAlphaInt << 24) | 0x00F1F5F9, false);
                Component remLabel = TacticalUiWidgets.uiText(Component.translatable("gui.tacz_bnb.helmet_inspect.remove"));
                g.drawCenteredString(font, remLabel, remX + 13, remY + 2, (textAlphaInt << 24) | 0x00FEE2E2);
            }
        }

        int listTop = cardY + 39;
        if (options.isEmpty()) {
            if (drawText) {
                Component none = TacticalUiWidgets.uiText(Component.translatable("gui.tacz_bnb.helmet_inspect.no_compatible"));
                g.drawCenteredString(font, none, cardX + cardW / 2, listTop + 2, (textAlphaInt << 24) | 0x0064748B);
            }
            return hoveredStack;
        }

        ItemStack optHover = renderOptionRows(
                g, font, options, curX, listTop, curW, mouseX, mouseY, textAlphaInt, drawText, maxScroll, ACT_EQUIP_PART
        );
        return optHover.isEmpty() ? hoveredStack : optHover;
    }

    private ItemStack renderPouchDrawerBody(
            GuiGraphics g,
            Font font,
            BaseHeldItemMenu menu,
            List<InventoryOption> options,
            int[] slotRange,
            int cols,
            int gridRows,
            int cardX,
            int cardY,
            int cardW,
            int mouseX,
            int mouseY,
            int textAlphaInt,
            boolean drawText,
            int maxScroll
    ) {
        ItemStack hoveredStack = ItemStack.EMPTY;
        int curX = cardX + 5;
        int curW = cardW - 10;
        int yCursor = cardY + 20;

        boolean hasEmpty = hasEmptySlot(menu, slotRange[0], slotRange[1]);
        if (drawText) {
            Component stripHdr = TacticalUiWidgets.uiText(Component.translatable("gui.tacz_bnb.armor_inspect.loaded_strip"));
            g.drawString(font, stripHdr, curX, yCursor, (textAlphaInt << 24) | 0x0094A3B8, false);
            if (!hasEmpty) {
                Component fullBadge = TacticalUiWidgets.uiText(Component.translatable("gui.tacz_bnb.armor_inspect.pouch_full"));
                int fw = font.width(fullBadge);
                g.drawString(font, fullBadge, curX + curW - fw, yCursor, (textAlphaInt << 24) | (COL_AMBER & 0x00FFFFFF), false);
            }
        }
        yCursor += 11;

        PoseStack pose = g.pose();
        int total = Math.max(0, slotRange[1] - slotRange[0]);
        for (int i = 0; i < total; i++) {
            int slotIdx = slotRange[0] + i;
            int col = i % cols;
            int row = i / cols;
            int sx = curX + col * 18;
            int sy = yCursor + row * 18;
            ItemStack st = menu.getSlot(slotIdx).getItem();
            boolean filled = !st.isEmpty();
            boolean cellHover = mouseX >= sx && mouseX < sx + 17 && mouseY >= sy && mouseY < sy + 17;

            g.fill(sx, sy, sx + 17, sy + 17,
                    filled ? (cellHover ? 0xCC2A1B1A : 0xCC112230) : 0x880B121B);
            TacticalUiWidgets.drawOutline(g, sx, sy, 17, 17,
                    filled ? (cellHover ? COL_RED : 0xAA34D399) : 0x552B3B4E);

            if (filled) {
                if (cellHover) {
                    hoveredStack = st;
                }
                pose.pushPose();
                pose.translate(sx + 2.0F, sy + 2.0F, 0.0F);
                pose.scale(0.8125F, 0.8125F, 1.0F);
                g.renderItem(st, 0, 0);
                pose.popPose();

                if (st.getCount() > 1 && drawText) {
                    String cnt = Integer.toString(st.getCount());
                    pose.pushPose();
                    pose.translate(sx + 15.5F, sy + 10.5F, 12.0F);
                    pose.scale(0.70F, 0.70F, 1.0F);
                    int cw = font.width(cnt);
                    g.drawString(font, TacticalUiWidgets.uiText(cnt), -cw, 0,
                            (textAlphaInt << 24) | 0x00FFFFFF, true);
                    pose.popPose();
                } else if (st.isDamageableItem() && st.isDamaged()) {
                    float frac = 1.0F - (float) st.getDamageValue() / Math.max(1, st.getMaxDamage());
                    int barW = Math.max(1, Math.round(13.0F * frac));
                    g.fill(sx + 2, sy + 14, sx + 15, sy + 15, 0xFF000000);
                    g.fill(sx + 2, sy + 14, sx + 2 + barW, sy + 15, frac > 0.45F ? COL_GREEN : COL_AMBER);
                }
                this.drawerActions.add(new DrawerAction(sx, sy, 17, 17, ACT_TAKE_POUCH, slotIdx));
            }
        }

        yCursor += gridRows * 18 + 3;
        g.fill(cardX + 4, yCursor - 2, cardX + cardW - 4, yCursor - 1, 0x2638BDF8);

        if (drawText) {
            Component loadHdr = TacticalUiWidgets.uiText(Component.translatable("gui.tacz_bnb.armor_inspect.quick_load"));
            g.drawString(font, loadHdr, curX, yCursor, (textAlphaInt << 24) | 0x0094A3B8, false);
            if (maxScroll > 0) {
                String pageStr = (this.popupScrollOffset + 1) + "-"
                        + Math.min(options.size(), this.popupScrollOffset + MAX_VISIBLE_OPTIONS) + "/" + options.size();
                int pw = font.width(pageStr);
                g.drawString(font, TacticalUiWidgets.uiText(pageStr), curX + curW - pw, yCursor,
                        (textAlphaInt << 24) | (COL_CYAN & 0x00FFFFFF), false);
            }
        }
        int listTop = yCursor + 11;
        if (options.isEmpty()) {
            if (drawText) {
                Component none = TacticalUiWidgets.uiText(Component.translatable("gui.tacz_bnb.armor_inspect.no_compatible"));
                g.drawCenteredString(font, none, cardX + cardW / 2, listTop + 2, (textAlphaInt << 24) | 0x0064748B);
            }
            return hoveredStack;
        }

        ItemStack optHover = renderOptionRows(
                g, font, options, curX, listTop, curW, mouseX, mouseY, textAlphaInt, drawText, maxScroll, ACT_LOAD_POUCH
        );
        return optHover.isEmpty() ? hoveredStack : optHover;
    }

    private ItemStack renderOptionRows(
            GuiGraphics g,
            Font font,
            List<InventoryOption> options,
            int curX,
            int listTop,
            int curW,
            int mouseX,
            int mouseY,
            int textAlphaInt,
            boolean drawText,
            int maxScroll,
            int actionType
    ) {
        ItemStack hoveredStack = ItemStack.EMPTY;
        int rowW = curW - (maxScroll > 0 ? 11 : 0);
        int showCount = Math.min(MAX_VISIBLE_OPTIONS, options.size() - this.popupScrollOffset);
        PoseStack pose = g.pose();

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
                Component optLabel = trimGearOptionLabel(font, opt.stack(), rowW - 20);
                g.drawString(font, optLabel, curX + 16, ry + 4,
                        (textAlphaInt << 24) | (rowHover ? 0x00FFFFFF : 0x00E2E8F0), false);
            }
            this.drawerActions.add(new DrawerAction(curX, ry, rowW, 16, actionType, opt.invSlot()));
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
        return hoveredStack;
    }

    boolean mouseClickedCarrier(PlateCarrierScreen screen, double mouseX, double mouseY, int button) {
        return handleMouseClicked(screen.getMenu(), screen.width, screen.height,
                screen::toggleImmersiveMode, ArmorSlotHelper.SLOT_CARRIER, mouseX, mouseY, button);
    }

    boolean mouseClickedChestRig(ChestRigScreen screen, double mouseX, double mouseY, int button) {
        return handleMouseClicked(screen.getMenu(), screen.width, screen.height,
                screen::toggleImmersiveMode, ArmorSlotHelper.SLOT_CHEST_RIG, mouseX, mouseY, button);
    }

    private boolean handleMouseClicked(
            BaseHeldItemMenu menu,
            int screenW,
            int screenH,
            Runnable switchClassicAction,
            String dummySlotId,
            double mouseX,
            double mouseY,
            int button
    ) {
        if (button != 0) {
            return false;
        }
        ItemStack gear = menu.getLiveHeldStack();

        // 1. 右上角微胶囊
        if (this.equipBtnRect != null && this.equipBtnRect.contains(mouseX, mouseY)) {
            TacticalUiSounds.playButtonConfirm(Minecraft.getInstance().getSoundManager());
            if (!LinkedDummyTracker.isClientSlotBlocked(dummySlotId)) {
                ArmorInspectController.beginEquipExit(gear);
            }
            BastionNetwork.sendEquipHeldArmor(menu.containerId);
            return true;
        }
        if (this.classicBtnRect != null && this.classicBtnRect.contains(mouseX, mouseY)) {
            TacticalUiSounds.playButtonClick(1.00F);
            switchClassicAction.run();
            return true;
        }

        // 2. 微抽屉关闭 / 翻页 / 操作按钮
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
        for (DrawerAction act : this.drawerActions) {
            if (act.contains(mouseX, mouseY) && this.activePopupAnchor >= 0) {
                executeDrawerAction(menu, gear, this.activePopupAnchor, act.actionType(), act.value());
                return true;
            }
        }
        if (this.popupBoundsRect != null && this.popupBoundsRect.contains(mouseX, mouseY)) {
            return true;
        }

        // 3. 点击 3D 护具投影锚点
        List<ArmorInspectController.ProjectedAnchor> anchors = ArmorInspectController.getProjectedAnchors();
        ArmorInspectController.ProjectedAnchor hit = findHoveredAnchor(anchors, mouseX, mouseY, screenW, screenH);
        if (hit != null) {
            this.lockRingAnchor = hit.anchorId();
            this.lockRingStartMs = Util.getMillis();
            if (hit.occluded()) {
                closePopup();
                ArmorInspectController.focusAnchor(hit.anchorId(), hit.focusYaw(), hit.focusPitch(), true);
                TacticalUiSounds.playButtonClick(1.04F);
            } else {
                ArmorInspectController.focusAnchor(hit.anchorId(), hit.focusYaw(), hit.focusPitch(), false);
                openPopupForAnchor(hit.anchorId(), Util.getMillis());
                TacticalUiSounds.playButtonClick(1.12F);
            }
            return true;
        }

        // 4. 点击空白收起微抽屉并开始 360° 拖拽翻看
        closePopup();
        this.draggingArmor = true;
        this.dragAccumDist = 0.0F;
        return true;
    }

    private void executeDrawerAction(BaseHeldItemMenu menu, ItemStack gear, int anchorId, int actionType, int value) {
        Minecraft mc = Minecraft.getInstance();
        if (actionType == ACT_UNEQUIP_PART) {
            if (anchorId == ArmorInspectController.ANCHOR_RIG_PATCH && menu instanceof ChestRigMenu crm) {
                BastionNetwork.sendQuickTransferPouch(
                        menu.containerId,
                        BastionNetwork.C2SQuickTransferPouchPacket.GROUP_RIG_PATCH,
                        crm.getPatchSlotIndex(),
                        true
                );
                ArmorInspectController.triggerRefitImpulse(false);
                return;
            }
            int cat = anchorToCarrierCategory(anchorId);
            if (cat >= 0) {
                boolean isPlate = cat == BastionNetwork.C2SRefitCarrierPacket.CAT_FRONT_PLATE
                        || cat == BastionNetwork.C2SRefitCarrierPacket.CAT_BACK_PLATE;
                if (isPlate) {
                    ItemStack curPlate = getEquippedStackForAnchor(gear, anchorId);
                    ArmorInspectController.triggerPlateAnimation(curPlate,
                            cat == BastionNetwork.C2SRefitCarrierPacket.CAT_BACK_PLATE, false);
                } else {
                    ArmorInspectController.triggerRefitImpulse(false);
                }
                BastionNetwork.CHANNEL.sendToServer(
                        new BastionNetwork.C2SRefitCarrierPacket(menu.containerId, cat, -1, isPlate));
            }
            return;
        }

        if (actionType == ACT_EQUIP_PART) {
            if (mc.player == null || value < 0 || value >= mc.player.getInventory().items.size()) {
                return;
            }
            ItemStack candidate = mc.player.getInventory().items.get(value);
            if (anchorId == ArmorInspectController.ANCHOR_RIG_PATCH) {
                BastionNetwork.sendQuickTransferPouch(
                        menu.containerId,
                        BastionNetwork.C2SQuickTransferPouchPacket.GROUP_RIG_PATCH,
                        value,
                        false
                );
                ArmorInspectController.triggerRefitImpulse(true);
                return;
            }
            int cat = anchorToCarrierCategory(anchorId);
            if (cat >= 0) {
                boolean isPlate = cat == BastionNetwork.C2SRefitCarrierPacket.CAT_FRONT_PLATE
                        || cat == BastionNetwork.C2SRefitCarrierPacket.CAT_BACK_PLATE;
                if (isPlate) {
                    ArmorInspectController.triggerPlateAnimation(candidate,
                            cat == BastionNetwork.C2SRefitCarrierPacket.CAT_BACK_PLATE, true);
                } else {
                    ArmorInspectController.triggerRefitImpulse(true);
                }
                BastionNetwork.CHANNEL.sendToServer(
                        new BastionNetwork.C2SRefitCarrierPacket(menu.containerId, cat, value, isPlate));
            }
            return;
        }

        if (actionType == ACT_TAKE_POUCH || actionType == ACT_LOAD_POUCH) {
            byte group = anchorToPouchGroup(anchorId);
            if (group < 0) {
                return;
            }
            boolean isRemove = actionType == ACT_TAKE_POUCH;
            BastionNetwork.sendQuickTransferPouch(menu.containerId, group, value, isRemove);
            ArmorInspectController.triggerRefitImpulse(!isRemove);
            TacticalUiSounds.playButtonClick(isRemove ? 0.94F : 1.12F);
        }
    }

    boolean mouseReleased(int button) {
        if (button == 0) {
            this.draggingArmor = false;
        }
        return false;
    }

    boolean mouseDragged(int button, double dragX, double dragY) {
        if (button == 0 && this.draggingArmor) {
            this.dragAccumDist += (float) Math.hypot(dragX, dragY);
            if (this.dragAccumDist > 4.0F) {
                closePopup();
            }
            ArmorInspectController.applyManualDrag((float) dragX, (float) dragY);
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
        ArmorInspectController.adjustZoom((float) delta * 0.14F);
        return true;
    }

    @Nullable
    private ArmorInspectController.ProjectedAnchor findHoveredAnchor(
            List<ArmorInspectController.ProjectedAnchor> anchors,
            double mouseX,
            double mouseY,
            int screenW,
            int screenH
    ) {
        if ((this.activePopupAnchor >= 0 && this.prevPopupBoundsRect != null && this.prevPopupBoundsRect.contains(mouseX, mouseY))
                || (this.popupBoundsRect != null && this.popupBoundsRect.contains(mouseX, mouseY))
                || (this.equipBtnRect != null && this.equipBtnRect.contains(mouseX, mouseY))
                || (this.classicBtnRect != null && this.classicBtnRect.contains(mouseX, mouseY))) {
            return null;
        }
        ArmorInspectController.ProjectedAnchor best = null;
        double bestDistSq = 12.0D * 12.0D;
        float bestDepth = -Float.MAX_VALUE;
        for (ArmorInspectController.ProjectedAnchor anchor : anchors) {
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
    private static ArmorInspectController.ProjectedAnchor findAnchorById(
            List<ArmorInspectController.ProjectedAnchor> anchors,
            int anchorId
    ) {
        for (ArmorInspectController.ProjectedAnchor a : anchors) {
            if (a.anchorId() == anchorId) {
                return a;
            }
        }
        return null;
    }

    private static boolean isPouchGroupAnchor(int anchorId) {
        return anchorId == ArmorInspectController.ANCHOR_CARRIER_POUCHES
                || anchorId == ArmorInspectController.ANCHOR_CARRIER_BACKPACK
                || anchorId == ArmorInspectController.ANCHOR_RIG_MAG
                || anchorId == ArmorInspectController.ANCHOR_RIG_UTILITY;
    }

    private static byte anchorToPouchGroup(int anchorId) {
        return switch (anchorId) {
            case ArmorInspectController.ANCHOR_CARRIER_POUCHES -> BastionNetwork.C2SQuickTransferPouchPacket.GROUP_CARRIER_POUCH;
            case ArmorInspectController.ANCHOR_CARRIER_BACKPACK -> BastionNetwork.C2SQuickTransferPouchPacket.GROUP_CARRIER_BACKPACK;
            case ArmorInspectController.ANCHOR_RIG_MAG -> BastionNetwork.C2SQuickTransferPouchPacket.GROUP_RIG_MAG;
            case ArmorInspectController.ANCHOR_RIG_UTILITY -> BastionNetwork.C2SQuickTransferPouchPacket.GROUP_RIG_UTILITY;
            default -> -1;
        };
    }

    private static int anchorToCarrierCategory(int anchorId) {
        return switch (anchorId) {
            case ArmorInspectController.ANCHOR_FRONT_PLATE -> BastionNetwork.C2SRefitCarrierPacket.CAT_FRONT_PLATE;
            case ArmorInspectController.ANCHOR_BACK_PLATE -> BastionNetwork.C2SRefitCarrierPacket.CAT_BACK_PLATE;
            case ArmorInspectController.ANCHOR_FLAG_PATCH -> BastionNetwork.C2SRefitCarrierPacket.CAT_FLAG_PATCH;
            case ArmorInspectController.ANCHOR_SHOULDER_LEFT -> BastionNetwork.C2SRefitCarrierPacket.CAT_SHOULDER_LEFT_MODULE;
            case ArmorInspectController.ANCHOR_SHOULDER_RIGHT -> BastionNetwork.C2SRefitCarrierPacket.CAT_SHOULDER_RIGHT_MODULE;
            case ArmorInspectController.ANCHOR_GROIN -> BastionNetwork.C2SRefitCarrierPacket.CAT_GROIN_MODULE;
            default -> -1;
        };
    }

    private static int[] resolvePouchSlotRange(BaseHeldItemMenu menu, int anchorId) {
        if (anchorId == ArmorInspectController.ANCHOR_CARRIER_POUCHES && menu instanceof PlateCarrierMenu pcm) {
            return new int[]{0, pcm.getPouchSlots()};
        }
        if (anchorId == ArmorInspectController.ANCHOR_CARRIER_BACKPACK && menu instanceof PlateCarrierMenu pcm) {
            return new int[]{pcm.getPouchSlots(), pcm.getPouchSlots() + pcm.getBackpackSlots()};
        }
        if (anchorId == ArmorInspectController.ANCHOR_RIG_MAG && menu instanceof ChestRigMenu crm) {
            return new int[]{0, Math.min(crm.getSpec().magSlots(), crm.getPouchSlots())};
        }
        if (anchorId == ArmorInspectController.ANCHOR_RIG_UTILITY && menu instanceof ChestRigMenu crm) {
            return new int[]{Math.min(crm.getSpec().magSlots(), crm.getPouchSlots()), crm.getPouchSlots()};
        }
        return new int[]{0, 0};
    }

    private static int countFilledSlots(BaseHeldItemMenu menu, int startSlot, int endSlot) {
        int c = 0;
        for (int s = startSlot; s < endSlot; s++) {
            if (menu.getSlot(s).hasItem()) {
                c++;
            }
        }
        return c;
    }

    private static boolean hasEmptySlot(BaseHeldItemMenu menu, int startSlot, int endSlot) {
        for (int s = startSlot; s < endSlot; s++) {
            if (!menu.getSlot(s).hasItem()) {
                return true;
            }
        }
        return false;
    }

    private static ItemStack getEquippedStackForAnchor(ItemStack gear, int anchorId) {
        if (gear.isEmpty()) {
            return ItemStack.EMPTY;
        }
        return switch (anchorId) {
            case ArmorInspectController.ANCHOR_FRONT_PLATE -> PlateCarrierStorage.getPlate(gear, PlateCarrierStorage.SLOT_FRONT);
            case ArmorInspectController.ANCHOR_BACK_PLATE -> PlateCarrierStorage.getPlate(gear, PlateCarrierStorage.SLOT_BACK);
            case ArmorInspectController.ANCHOR_SHOULDER_LEFT -> PlateCarrierStorage.getModule(gear, PlateCarrierStorage.MODULE_SHOULDER_LEFT);
            case ArmorInspectController.ANCHOR_SHOULDER_RIGHT -> PlateCarrierStorage.getModule(gear, PlateCarrierStorage.MODULE_SHOULDER_RIGHT);
            case ArmorInspectController.ANCHOR_GROIN -> PlateCarrierStorage.getModule(gear, PlateCarrierStorage.MODULE_GROIN);
            case ArmorInspectController.ANCHOR_FLAG_PATCH, ArmorInspectController.ANCHOR_RIG_PATCH ->
                    PlateCarrierStorage.getFlagPatch(gear);
            default -> ItemStack.EMPTY;
        };
    }

    private static List<InventoryOption> collectCompatiblePartOptions(ItemStack gear, int anchorId) {
        List<InventoryOption> list = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return list;
        }
        PlateCarrierItem pc = gear.getItem() instanceof PlateCarrierItem p ? p : null;
        Inventory inv = mc.player.getInventory();
        for (int i = 0; i < inv.items.size(); i++) {
            ItemStack st = inv.items.get(i);
            if (st.isEmpty()) {
                continue;
            }
            boolean match = switch (anchorId) {
                case ArmorInspectController.ANCHOR_FRONT_PLATE, ArmorInspectController.ANCHOR_BACK_PLATE ->
                        pc != null && pc.supportsPlates() && st.getItem() instanceof BallisticPlateItem;
                case ArmorInspectController.ANCHOR_SHOULDER_LEFT, ArmorInspectController.ANCHOR_SHOULDER_RIGHT ->
                        pc != null && pc.isCompatibleModule(st)
                                && st.getItem() instanceof ModularArmorPieceItem mod
                                && mod.getModuleType() == ModularArmorPieceItem.ModuleType.SHOULDER;
                case ArmorInspectController.ANCHOR_GROIN ->
                        pc != null && pc.isCompatibleModule(st)
                                && st.getItem() instanceof ModularArmorPieceItem mod
                                && mod.getModuleType() == ModularArmorPieceItem.ModuleType.GROIN;
                case ArmorInspectController.ANCHOR_FLAG_PATCH, ArmorInspectController.ANCHOR_RIG_PATCH ->
                        st.getItem() instanceof FlagPatchItem;
                default -> false;
            };
            if (match) {
                list.add(new InventoryOption(i, st, 0));
            }
        }
        return list;
    }

    private static List<InventoryOption> collectPouchQuickLoadOptions(BaseHeldItemMenu menu, int anchorId) {
        List<InventoryOption> list = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return list;
        }
        ItemStack liveHeld = menu.getLiveHeldStack();
        boolean magOnly = anchorId == ArmorInspectController.ANCHOR_RIG_MAG;
        Inventory inv = mc.player.getInventory();
        for (int i = 0; i < inv.items.size(); i++) {
            ItemStack st = inv.items.get(i);
            if (st.isEmpty() || st == liveHeld || PlateCarrierStorage.isContainerItemBlocked(st)) {
                continue;
            }
            if (magOnly && !ChestRigItem.isAmmoItem(st)) {
                continue;
            }
            int prio;
            if (st.getItem() instanceof GrenadeItem || st.getItem() instanceof OrdnanceItem) {
                prio = 0;
            } else if (ChestRigItem.isAmmoItem(st)) {
                prio = 1;
            } else if (st.getItem() instanceof BallisticPlateItem
                    || st.getItem() instanceof ModularArmorPieceItem
                    || st.getItem() instanceof FlagPatchItem) {
                prio = 2;
            } else {
                prio = 3;
            }
            list.add(new InventoryOption(i, st, prio));
        }
        list.sort((a, b) -> {
            int cmp = Integer.compare(a.priority(), b.priority());
            return cmp != 0 ? cmp : Integer.compare(a.invSlot(), b.invSlot());
        });
        return list;
    }

    private static Component trimGearOptionLabel(Font font, ItemStack stack, int maxPx) {
        String suffix = "";
        if (stack.getCount() > 1) {
            suffix = " ×" + stack.getCount();
        } else if (stack.isDamageableItem() && stack.getItem() instanceof BallisticPlateItem) {
            suffix = " " + (stack.getMaxDamage() - stack.getDamageValue());
        }
        int suffixW = suffix.isEmpty() ? 0 : font.width(TacticalUiWidgets.uiText(suffix));
        int nameBudget = Math.max(24, maxPx - suffixW);
        Component trimmed = TacticalUiWidgets.trimUiToWidth(font, stack.getHoverName(), nameBudget);
        return suffix.isEmpty()
                ? trimmed
                : trimmed.copy().append(TacticalUiWidgets.uiText(suffix).withStyle(ChatFormatting.AQUA));
    }

    private static Component buildCompactItemTag(ItemStack stack) {
        String name = stack.getHoverName().getString();
        if (stack.getItem() instanceof BallisticPlateItem plate) {
            int rem = plate.getMaxDamage() - stack.getDamageValue();
            return Component.literal(name + " · Lv." + plate.getProtectionTier() + " · " + rem + "/" + plate.getMaxDamage());
        }
        if (stack.getCount() > 1) {
            return Component.literal(name + " ×" + stack.getCount());
        }
        return Component.literal(name);
    }

    private static Component buildAnchorHoverTag(
            BaseHeldItemMenu menu,
            ItemStack gear,
            ArmorInspectController.ProjectedAnchor anchor
    ) {
        Component labelComp = Component.translatable(anchor.labelKey());
        if (anchor.occluded()) {
            return labelComp.copy().append(" · ")
                    .append(Component.translatable("gui.tacz_bnb.armor_inspect.flip_hint").withStyle(ChatFormatting.GOLD));
        }
        if (isPouchGroupAnchor(anchor.anchorId())) {
            int[] range = resolvePouchSlotRange(menu, anchor.anchorId());
            int total = Math.max(0, range[1] - range[0]);
            int filled = countFilledSlots(menu, range[0], range[1]);
            return labelComp.copy().append(" · ")
                    .append(Component.literal(filled + "/" + total)
                            .withStyle(filled > 0 ? ChatFormatting.GREEN : ChatFormatting.GRAY));
        }
        ItemStack installed = getEquippedStackForAnchor(gear, anchor.anchorId());
        if (!installed.isEmpty()) {
            return labelComp.copy().append(" · ")
                    .append(installed.getHoverName().copy().withStyle(ChatFormatting.GREEN));
        }
        return labelComp.copy().append(" · ")
                .append(Component.translatable("gui.tacz_bnb.helmet_inspect.empty_slot").withStyle(ChatFormatting.GRAY));
    }

    private static String buildCarrierStatsLine(ItemStack carrier) {
        if (!(carrier.getItem() instanceof PlateCarrierItem pc)) {
            return "";
        }
        String armorStr = formatNum(pc.getEffectiveArmorValue(carrier));
        String speedStr = String.format("%.1f", pc.getEffectiveSpeedPenalty(carrier) * 100.0F);
        String base = Component.translatable("gui.tacz_bnb.refit.stats", armorStr, speedStr).getString();
        if (pc.supportsPlates()) {
            boolean f = PlateCarrierStorage.hasPlate(carrier, PlateCarrierStorage.SLOT_FRONT);
            boolean b = PlateCarrierStorage.hasPlate(carrier, PlateCarrierStorage.SLOT_BACK);
            return base + "  ·  " + Component.translatable("gui.tacz_bnb.refit.node.front_plate").getString()
                    + (f ? "✓" : "○") + " "
                    + Component.translatable("gui.tacz_bnb.refit.node.back_plate").getString()
                    + (b ? "✓" : "○");
        }
        return base;
    }

    private static String buildRigStatsLine(ItemStack rig) {
        if (!(rig.getItem() instanceof ChestRigItem rigItem)) {
            return "";
        }
        ChestRigSpec spec = rigItem.getSpec();
        int filled = Integer.bitCount(PlateCarrierStorage.getRigPouchFillMask(rig));
        float curPenalty = rigItem.getEffectiveSpeedPenalty(rig);
        String speedStr = curPenalty > 0.0005F
                ? String.format("-%.1f%%", curPenalty * 100.0F)
                : "0.0%";
        return Component.translatable("tooltip.tacz_bnb.rig.pouches", filled, spec.pouchSlots()).getString()
                + "  |  " + speedStr;
    }

    private static String formatNum(double v) {
        if (Math.abs(v - Math.round(v)) < 0.05) {
            return Long.toString(Math.round(v));
        }
        return String.format("%.1f", v);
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

    private static float easeOutCubic(float p) {
        float inv = 1.0F - Mth.clamp(p, 0.0F, 1.0F);
        return 1.0F - inv * inv * inv;
    }

    private static float easeOutQuart(float p) {
        float inv = 1.0F - Mth.clamp(p, 0.0F, 1.0F);
        return 1.0F - inv * inv * inv * inv;
    }
}
