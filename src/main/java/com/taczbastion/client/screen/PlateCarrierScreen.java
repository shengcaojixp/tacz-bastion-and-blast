package com.taczbastion.client.screen;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockModel;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.taczbastion.BastionConfig;
import com.taczbastion.client.ArmorInspectController;
import com.taczbastion.client.model.ArmorModelPoseHelper;
import com.taczbastion.client.model.BedrockModelManager;
import com.taczbastion.item.BallisticPlateItem;
import com.taczbastion.item.ModularArmorPieceItem;
import com.taczbastion.item.PlateCarrierItem;
import com.taczbastion.item.PlateCarrierStorage;
import com.taczbastion.menu.BaseHeldItemMenu;
import com.taczbastion.menu.PlateCarrierMenu;
import com.taczbastion.network.BastionNetwork;
import com.taczbastion.registry.ModItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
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

/**
 * TACZ 风格交互式 3D 护甲改装与弹匣配置界面：
 * - 左侧提供可左键拖动 360° 旋转、滚轮缩放的实时 3D 防弹衣展示台；
 * - 每个可自定义的部位（前后插板、6B45 左右空肩甲位、下腹护裆、随身弹匣袋）在 3D 模型上实时投影悬浮菱形“◆+”图标；
 * - 点击菱形图标后，右侧面板立刻列出背包中可装配的配件或高亮对应弹匣袋槽位，一键实时装拆并即时反映到 3D 外观。
 */
public class PlateCarrierScreen extends AbstractContainerScreen<PlateCarrierMenu> {
    private enum HardpointKind {
        FRONT_PLATE(BastionNetwork.C2SRefitCarrierPacket.CAT_FRONT_PLATE, "gui.tacz_bnb.refit.node.front_plate", -20.0F, 10.0F),
        BACK_PLATE(BastionNetwork.C2SRefitCarrierPacket.CAT_BACK_PLATE, "gui.tacz_bnb.refit.node.back_plate", 162.0F, 12.0F),
        SHOULDER_LEFT(BastionNetwork.C2SRefitCarrierPacket.CAT_SHOULDER_LEFT_MODULE, "gui.tacz_bnb.refit.node.shoulder_left", -34.0F, 14.0F),
        SHOULDER_RIGHT(BastionNetwork.C2SRefitCarrierPacket.CAT_SHOULDER_RIGHT_MODULE, "gui.tacz_bnb.refit.node.shoulder_right", 34.0F, 14.0F),
        GROIN(BastionNetwork.C2SRefitCarrierPacket.CAT_GROIN_MODULE, "gui.tacz_bnb.refit.node.groin", -18.0F, 16.0F),
        FLAG_PATCH(BastionNetwork.C2SRefitCarrierPacket.CAT_FLAG_PATCH, "gui.tacz_bnb.refit.node.flag_patch", -10.0F, 6.0F),
        MAG_POUCHES(-1, "gui.tacz_bnb.refit.node.pouches", -22.0F, 12.0F);

        final int networkCategory;
        final String labelKey;
        final float focusYaw;
        final float focusPitch;

        HardpointKind(int networkCategory, String labelKey, float focusYaw, float focusPitch) {
            this.networkCategory = networkCategory;
            this.labelKey = labelKey;
            this.focusYaw = focusYaw;
            this.focusPitch = focusPitch;
        }
    }

    private record ProjectedNode(
            HardpointKind kind,
            float screenX,
            float screenY,
            float depthZ,
            boolean equipped
    ) {
    }

    private record InventoryOption(int invSlot, ItemStack stack) {
    }

    private record HitRect(int x, int y, int w, int h, int invSlot) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private static final int STAGE_X = 6;
    private static final int STAGE_Y = 22;
    private static final int STAGE_W = 188;
    private static final int STAGE_H = 200;

    private static final int PANEL_X = 200;
    private static final int PANEL_Y = 22;
    private static final int PANEL_W = 172;

    private final List<ProjectedNode> projectedNodes = new ArrayList<>();
    private final List<HitRect> clickableCards = new ArrayList<>();
    private final ArmorInspectOverlay inspectOverlay = new ArmorInspectOverlay();
    private HitRect scrollUpRect;
    private HitRect scrollDownRect;
    private HitRect classicToImmersiveRect;
    private ItemStack hoveredOptionStack = ItemStack.EMPTY;

    private boolean immersiveMode;
    private HardpointKind selectedKind = HardpointKind.FRONT_PLATE;
    private float viewYaw = -22.0F;
    private float viewPitch = 12.0F;
    private float targetYaw = -22.0F;
    private float targetPitch = 12.0F;
    private boolean autoRotating = false;
    private boolean draggingViewport = false;
    private float zoomScale = 1.0F;
    private int listScrollOffset = 0;

    public PlateCarrierScreen(PlateCarrierMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = menu.getBackpackSlots() > 0 ? 462 : 378;
        this.imageHeight = 228;
        this.titleLabelX = 8;
        this.titleLabelY = 6;
        this.inventoryLabelX = 204;
        this.inventoryLabelY = 130;
        if (menu.supportsModules()) {
            this.selectedKind = HardpointKind.SHOULDER_RIGHT;
            this.viewYaw = HardpointKind.SHOULDER_RIGHT.focusYaw;
            this.targetYaw = HardpointKind.SHOULDER_RIGHT.focusYaw;
        } else if (!menu.supportsPlates()) {
            this.selectedKind = HardpointKind.MAG_POUCHES;
            this.viewYaw = HardpointKind.MAG_POUCHES.focusYaw;
            this.targetYaw = HardpointKind.MAG_POUCHES.focusYaw;
        }
        this.immersiveMode = isHeldInHand() && BastionConfig.isImmersiveArmorInspect();
    }

    public boolean isHeldInHand() {
        BaseHeldItemMenu.ContainerTarget target = this.menu.getTarget();
        return target == BaseHeldItemMenu.ContainerTarget.MAIN_HAND
                || target == BaseHeldItemMenu.ContainerTarget.OFF_HAND;
    }

    public boolean isImmersiveMode() {
        return this.immersiveMode;
    }

    void toggleImmersiveMode() {
        if (!isHeldInHand()) {
            this.immersiveMode = false;
            return;
        }
        this.immersiveMode = !this.immersiveMode;
        BastionConfig.setImmersiveArmorInspect(this.immersiveMode);
        this.inspectOverlay.reset();
        this.draggingViewport = false;
        if (this.immersiveMode) {
            ArmorInspectController.openSession(
                    ArmorInspectController.Mode.PLATE_CARRIER,
                    resolveHeldHand(),
                    this.menu.getLiveHeldStack()
            );
        } else {
            ArmorInspectController.beginExit();
        }
    }

    private InteractionHand resolveHeldHand() {
        return this.menu.getTarget() == BaseHeldItemMenu.ContainerTarget.OFF_HAND
                ? InteractionHand.OFF_HAND
                : InteractionHand.MAIN_HAND;
    }

    @Override
    protected void init() {
        super.init();
        TacticalUiNodes.resetAnimations();
        if (this.immersiveMode && (!ArmorInspectController.isActive() || ArmorInspectController.isExiting())) {
            this.inspectOverlay.reset();
            ArmorInspectController.openSession(
                    ArmorInspectController.Mode.PLATE_CARRIER,
                    resolveHeldHand(),
                    this.menu.getLiveHeldStack()
            );
        }
    }

    @Override
    public void onClose() {
        if (this.immersiveMode && !ArmorInspectController.isEquipExiting()) {
            ArmorInspectController.beginExit();
        }
        super.onClose();
    }

    @Override
    public void removed() {
        if (this.immersiveMode && !ArmorInspectController.isEquipExiting()) {
            ArmorInspectController.beginExit();
        }
        super.removed();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (autoRotating) {
            float yawDiff = Mth.wrapDegrees(targetYaw - viewYaw);
            float pitchDiff = targetPitch - viewPitch;
            viewYaw += yawDiff * 0.25F;
            viewPitch += pitchDiff * 0.25F;
            if (Math.abs(yawDiff) < 0.8F && Math.abs(pitchDiff) < 0.8F) {
                viewYaw = targetYaw;
                viewPitch = targetPitch;
                autoRotating = false;
            }
        }
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        if (this.immersiveMode) {
            float nx = (this.width > 1) ? ((mouseX / (float) this.width) - 0.5F) * 2.0F : 0.0F;
            float ny = (this.height > 1) ? ((mouseY / (float) this.height) - 0.5F) * 2.0F : 0.0F;
            ArmorInspectController.updateCursorNormalized(nx, ny);
            this.inspectOverlay.renderCarrier(this, guiGraphics, this.font, mouseX, mouseY);
            return;
        }
        renderBackground(guiGraphics);
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        if (!hoveredOptionStack.isEmpty()) {
            guiGraphics.renderTooltip(this.font, hoveredOptionStack, mouseX, mouseY);
        } else {
            renderTooltip(guiGraphics, mouseX, mouseY);
        }
    }

    @Override
    protected void renderBg(GuiGraphics guiGraphics, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;
        this.classicToImmersiveRect = null;

        // 主界面战术暗钢外框与标题栏
        TacticalUiWidgets.drawTerminalFrame(guiGraphics, x, y, imageWidth, imageHeight);

        // 左侧 3D 蓝图展示台背景与网格线
        int sx = x + STAGE_X;
        int sy = y + STAGE_Y;
        TacticalUiWidgets.drawBlueprintStage(guiGraphics, sx, sy, STAGE_W, STAGE_H, 9);

        // 右侧：槽位背板与配件选择卡底座
        int px = x + PANEL_X;
        int py = y + PANEL_Y;
        guiGraphics.fill(px, py, px + PANEL_W, py + 68, 0xFF141922);
        guiGraphics.fill(px, py + 67, px + PANEL_W, py + 68, 0xFF334155);

        int pouchHeaderColor = selectedKind == HardpointKind.MAG_POUCHES ? 0xFF38BDF8 : 0xFF334155;
        guiGraphics.fill(px, py + 71, px + PANEL_W, py + 104, 0xFF151A23);
        drawOutline(guiGraphics, px, py + 71, PANEL_W, 33, pouchHeaderColor);

        if (menu.getBackpackSlots() > 0) {
            int bx = x + 375;
            int by = py;
            int rows = (menu.getBackpackSlots() + 3) / 4;
            int bh = 26 + rows * 18;
            guiGraphics.fill(bx, by, bx + 82, by + bh, 0xFF141922);
            drawOutline(guiGraphics, bx, by, 82, bh, 0xFF334155);
        }

        for (Slot slot : this.menu.slots) {
            BaseTacticalContainerScreen.drawSlotFrame(guiGraphics, x + slot.x - 1, y + slot.y - 1);
        }

        renderCarrier3DStage(guiGraphics, sx, sy, mouseX, mouseY);
        renderRightRefitCards(guiGraphics, px, py, mouseX, mouseY);

        if (isHeldInHand()) {
            int ix = sx + 4;
            int iy = sy + 4;
            int iw = 30;
            int ih = 12;
            boolean hovered = mouseX >= ix && mouseX < ix + iw && mouseY >= iy && mouseY < iy + ih;
            guiGraphics.fill(ix, iy, ix + iw, iy + ih, hovered ? 0xE614283A : 0xCC0D1622);
            guiGraphics.renderOutline(ix, iy, iw, ih, hovered ? 0xFF38BDF8 : 0x99334155);
            guiGraphics.fill(ix, iy + 2, ix + 2, iy + ih - 2, 0xFF38BDF8);
            guiGraphics.drawCenteredString(this.font,
                    Component.translatable("gui.tacz_bnb.armor_inspect.mode_immersive"),
                    ix + iw / 2 + 1, iy + 2, hovered ? 0xFFFFFFFF : 0xFFF1F5F9);
            this.classicToImmersiveRect = new HitRect(ix, iy, iw, ih, -1);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        ItemStack carrier = menu.getHeldStack();
        guiGraphics.drawString(this.font, carrier.getHoverName(), this.titleLabelX, this.titleLabelY, 0xF1F5F9, false);

        if (carrier.getItem() instanceof PlateCarrierItem pc) {
            int armorPts = (int) Math.round(pc.getEffectiveArmorValue(carrier));
            String speedStr = String.format("%.1f", pc.getEffectiveSpeedPenalty(carrier) * 100.0f);
            Component stats = Component.translatable("gui.tacz_bnb.refit.stats", armorPts, speedStr);
            int w = this.font.width(stats);
            guiGraphics.drawString(this.font, stats, this.imageWidth - w - 8, 6, 0x38BDF8, false);
        }

        // 左侧舞台底部提示条
        Component dragHint = Component.translatable("gui.tacz_bnb.refit.drag_hint");
        guiGraphics.drawCenteredString(this.font, dragHint, STAGE_X + STAGE_W / 2, STAGE_Y + STAGE_H - 12, 0x94A3B8);

        // 弹匣袋标题与背包标题
        int pouchFill = Integer.bitCount(PlateCarrierStorage.getCarrierPouchFillMask(carrier));
        Component pouchTitle = Component.translatable("tooltip.tacz_bnb.carrier.pouches", pouchFill, menu.getPouchSlots());
        guiGraphics.drawString(this.font, pouchTitle, PANEL_X + 4, PANEL_Y + 74,
                selectedKind == HardpointKind.MAG_POUCHES ? 0x38BDF8 : 0xCBD5E1, false);
        if (menu.getBackpackSlots() > 0) {
            int packFill = PlateCarrierStorage.getCarrierBackpackFilledCount(carrier);
            Component packTitle = Component.translatable("gui.tacz_bnb.refit.backpack", packFill, menu.getBackpackSlots());
            guiGraphics.drawString(this.font, packTitle, 379, PANEL_Y + 6, 0x38BDF8, false);
        }
        guiGraphics.drawString(this.font, this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, 0x9CA3AF, false);
    }

    private void renderCarrier3DStage(GuiGraphics guiGraphics, int stageX, int stageY, int mouseX, int mouseY) {
        ItemStack carrier = menu.getHeldStack();
        String modelKey = (carrier.getItem() instanceof PlateCarrierItem pc) ? pc.getModelKey() : "jpc_2_0";
        boolean isHeavy = (carrier.getItem() instanceof PlateCarrierItem pc2 && pc2.supportsModules())
                || "body_armor_6b45".equals(modelKey) || "iotv_gen4".equals(modelKey) || "iba_otv".equals(modelKey);
        BedrockModel model = BedrockModelManager.INSTANCE.getSharedModel(modelKey);
        if (model == null) {
            return;
        }

        ArmorModelPoseHelper.applyForStack(model, modelKey, carrier);
        ResourceLocation texture = BedrockModelManager.INSTANCE.getTexture(modelKey);

        float cx = stageX + STAGE_W / 2.0F;
        float cy = stageY + STAGE_H / 2.0F + 4.0F;
        float modelScale = (isHeavy ? 112.0F : 122.0F) * zoomScale;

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
                poseStack.translate(0.0F, -6.0F / 16.0F, 0.0F);

                modelMatrix = new Matrix4f(poseStack.last().pose());

                MultiBufferSource.BufferSource bufferSource = Minecraft.getInstance().renderBuffers().bufferSource();
                model.renderToBuffer(
                        poseStack,
                        bufferSource.getBuffer(RenderType.entityCutoutNoCull(texture)),
                        LightTexture.FULL_BRIGHT,
                        OverlayTexture.NO_OVERLAY
                );
                com.taczbastion.client.renderer.FlagPatchRenderer.renderChestFlagPatch(
                        poseStack,
                        bufferSource,
                        LightTexture.FULL_BRIGHT,
                        OverlayTexture.NO_OVERLAY,
                        modelKey,
                        carrier,
                        menu.supportsPlates() && PlateCarrierStorage.hasPlate(carrier, PlateCarrierStorage.SLOT_FRONT)
                );
                com.taczbastion.client.renderer.ModularModuleRenderer.renderCarrierModules(
                        poseStack,
                        bufferSource,
                        LightTexture.FULL_BRIGHT,
                        OverlayTexture.NO_OVERLAY,
                        carrier,
                        null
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

        // 计算并绘制悬浮 3D 菱形“◆+”装配图标
        computeProjectedNodes(carrier, menu.supportsPlates(), menu.supportsModules(), modelMatrix);
        ProjectedNode hovered = findHoveredNode(mouseX, mouseY);

        poseStack.pushPose();
        try {
            poseStack.translate(0.0F, 0.0F, 205.0F);
            for (ProjectedNode node : projectedNodes) {
                boolean isHovered = hovered == node;
                boolean isSelected = selectedKind == node.kind();
                drawDiamondNode(guiGraphics, carrier, node, isHovered, isSelected, stageX, stageX + STAGE_W, stageY, stageY + STAGE_H);
            }
            if (hovered != null && hovered.kind() != selectedKind) {
                TacticalUiNodes.drawHoverMicroTag(
                        guiGraphics,
                        hovered.screenX(),
                        hovered.screenY(),
                        Component.translatable(hovered.kind().labelKey),
                        stageX,
                        stageX + STAGE_W,
                        stageY
                );
            }
        } finally {
            poseStack.popPose();
        }
    }

    private void computeProjectedNodes(ItemStack carrier, boolean supportsPlates, boolean supportsModules, Matrix4f matrix) {
        projectedNodes.clear();
        boolean hasFront = supportsPlates && PlateCarrierStorage.hasPlate(carrier, PlateCarrierStorage.SLOT_FRONT);
        boolean hasBack = supportsPlates && PlateCarrierStorage.hasPlate(carrier, PlateCarrierStorage.SLOT_BACK);
        boolean hasPouches = PlateCarrierStorage.getCarrierPouchFillMask(carrier) != 0;

        if (supportsPlates) {
            addProjectedNode(HardpointKind.FRONT_PLATE, matrix, 0.0F, 7.8F, hasFront ? -3.9F : -3.2F, hasFront);
            addProjectedNode(HardpointKind.BACK_PLATE, matrix, 0.0F, 7.8F, hasBack ? 3.7F : 2.9F, hasBack);
        }
        addProjectedNode(HardpointKind.MAG_POUCHES, matrix, 0.0F, 3.8F, hasFront ? -4.5F : -3.9F, hasPouches);
        String modelKey = carrier.getItem() instanceof PlateCarrierItem pc ? pc.getModelKey() : "";
        float[] flagAnchor = com.taczbastion.client.renderer.FlagPatchRenderer.getAnchorPx(modelKey, hasFront);
        if (flagAnchor != null) {
            addProjectedNode(HardpointKind.FLAG_PATCH, matrix,
                    flagAnchor[0], flagAnchor[1], flagAnchor[2] - 0.18F,
                    PlateCarrierStorage.hasFlagPatch(carrier));
        }

        if (supportsModules) {
            boolean hasLeftShoulder = PlateCarrierStorage.hasLeftShoulderModule(carrier);
            boolean hasRightShoulder = PlateCarrierStorage.hasRightShoulderModule(carrier);
            boolean hasGroin = PlateCarrierStorage.hasGroinModule(carrier);
            // BedrockModel 加载时会对 X 取反：shoulder_right（玩家左肩）位于 +X/-X 翻转后的 -6.3F，shoulder_left（玩家右肩）位于 +6.3F
            addProjectedNode(HardpointKind.SHOULDER_LEFT, matrix, -6.3F, 11.4F, 0.0F, hasLeftShoulder);
            addProjectedNode(HardpointKind.SHOULDER_RIGHT, matrix, 6.3F, 11.4F, 0.0F, hasRightShoulder);
            addProjectedNode(HardpointKind.GROIN, matrix, 0.0F, -0.3F, -3.0F, hasGroin);
        }

        // 先绘制背面/远端节点，最后绘制近端节点避免覆盖交互判定
        projectedNodes.sort(Comparator.comparingDouble(ProjectedNode::depthZ));
    }

    private void addProjectedNode(HardpointKind kind, Matrix4f matrix, float px, float py, float pz, boolean equipped) {
        Vector4f v = new Vector4f(px / 16.0F, py / 16.0F, pz / 16.0F, 1.0F).mul(matrix);
        projectedNodes.add(new ProjectedNode(kind, v.x(), v.y(), v.z(), equipped));
    }

    private void drawDiamondNode(
            GuiGraphics guiGraphics,
            ItemStack carrier,
            ProjectedNode node,
            boolean hovered,
            boolean selected,
            int stageLeft,
            int stageRight,
            int stageTop,
            int stageBottom
    ) {
        String label = Component.translatable(node.kind().labelKey).getString();
        String subLabel = resolveNodeSubLabel(carrier, node.kind());
        TacticalUiNodes.drawDiamondNode(
                guiGraphics,
                "carrier_" + node.kind().name(),
                node.screenX(),
                node.screenY(),
                node.equipped(),
                hovered,
                selected,
                label,
                subLabel,
                stageLeft,
                stageRight,
                stageTop,
                stageBottom
        );
    }

    private String resolveNodeSubLabel(ItemStack carrier, HardpointKind kind) {
        if (kind == HardpointKind.MAG_POUCHES) {
            return Integer.bitCount(PlateCarrierStorage.getCarrierPouchFillMask(carrier)) + "/" + menu.getPouchSlots();
        }
        ItemStack installed = getStackForKind(carrier, kind);
        if (!installed.isEmpty()) {
            return installed.getHoverName().getString();
        }
        return Component.translatable("tooltip.tacz_bnb.carrier.empty").getString();
    }

    private void renderRightRefitCards(GuiGraphics guiGraphics, int px, int py, int mouseX, int mouseY) {
        clickableCards.clear();
        scrollUpRect = null;
        scrollDownRect = null;
        hoveredOptionStack = ItemStack.EMPTY;

        // 在右侧标题旁绘制与舞台一致的 45° 矢量小菱形图标
        ItemStack carrier = menu.getHeldStack();
        boolean curInstalled = selectedKind != HardpointKind.MAG_POUCHES
                ? !getCurrentStackForSelected(carrier).isEmpty()
                : PlateCarrierStorage.getCarrierPouchFillMask(carrier) != 0;
        TacticalUiNodes.drawHeaderDiamond(guiGraphics, px + 8.5F, py + 7.5F, curInstalled, false);

        Component header = Component.translatable(selectedKind.labelKey);
        guiGraphics.drawString(this.font, header, px + 16, py + 4, 0xFF38BDF8, false);
        if (selectedKind == HardpointKind.MAG_POUCHES) {
            guiGraphics.drawWordWrap(
                    this.font,
                    Component.translatable("gui.tacz_bnb.refit.pouch_tip"),
                    px + 5,
                    py + 18,
                    PANEL_W - 10,
                    0x94A3B8
            );
            return;
        }

        // 当前已装备槽位卡
        ItemStack equipped = getCurrentStackForSelected(carrier);
        int curY = py + 16;
        guiGraphics.fill(px + 4, curY, px + PANEL_W - 4, curY + 18, 0xFF1E293B);
        drawOutline(guiGraphics, px + 4, curY, PANEL_W - 8, 18, equipped.isEmpty() ? 0xFF475569 : 0xFF34D399);

        if (equipped.isEmpty()) {
            guiGraphics.drawString(this.font, Component.translatable("tooltip.tacz_bnb.carrier.empty"),
                    px + 9, curY + 5, 0x94A3B8, false);
        } else {
            guiGraphics.renderItem(equipped, px + 6, curY + 1);
            String label = trimToWidth(equipped.getHoverName().getString(), 94);
            guiGraphics.drawString(this.font, label, px + 24, curY + 5, 0xFFF1F5F9, false);

            int btnX = px + PANEL_W - 36;
            int btnY = curY + 2;
            boolean btnHover = mouseX >= btnX && mouseX < btnX + 30 && mouseY >= btnY && mouseY < btnY + 14;
            guiGraphics.fill(btnX, btnY, btnX + 30, btnY + 14, btnHover ? 0xFFDC2626 : 0xFF991B1B);
            guiGraphics.drawCenteredString(this.font, Component.translatable("gui.tacz_bnb.refit.unequip"),
                    btnX + 15, btnY + 3, 0xFFFEE2E2);
            clickableCards.add(new HitRect(btnX, btnY, 30, 14, -1));
        }

        // 背包可用配件列表
        List<InventoryOption> options = collectCompatibleInventoryOptions();
        Component availTitle = Component.translatable("gui.tacz_bnb.refit.available");
        guiGraphics.drawString(this.font, availTitle, px + 4, py + 36, 0x94A3B8, false);
        if (options.isEmpty()) {
            guiGraphics.drawString(this.font, Component.translatable("gui.tacz_bnb.refit.no_parts"),
                    px + 8, py + 50, 0x64748B, false);
            return;
        }

        int maxVisible = 2;
        int rowH = 11;
        int maxScroll = Math.max(0, options.size() - maxVisible);
        listScrollOffset = Mth.clamp(listScrollOffset, 0, maxScroll);

        if (maxScroll > 0) {
            String pageStr = (listScrollOffset + 1) + "-" + Math.min(options.size(), listScrollOffset + maxVisible) + "/" + options.size();
            int pw = this.font.width(pageStr);
            guiGraphics.drawString(this.font, pageStr, px + PANEL_W - pw - 4, py + 36, 0x38BDF8, false);
        }

        int rw = PANEL_W - 8 - (maxScroll > 0 ? 12 : 0);
        for (int i = 0; i < Math.min(maxVisible, options.size() - listScrollOffset); i++) {
            InventoryOption opt = options.get(listScrollOffset + i);
            int rx = px + 4;
            int ry = py + 45 + i * (rowH + 1);
            boolean hover = mouseX >= rx && mouseX < rx + rw && mouseY >= ry && mouseY < ry + rowH;
            if (hover) {
                hoveredOptionStack = opt.stack();
            }
            guiGraphics.fill(rx, ry, rx + rw, ry + rowH, hover ? 0xFF0E7490 : 0xFF0F172A);
            drawOutline(guiGraphics, rx, ry, rw, rowH, hover ? 0xFF38BDF8 : 0xFF334155);

            String text = "+ " + trimToWidth(opt.stack().getHoverName().getString(), rw - 38);
            if (opt.stack().isDamageableItem()) {
                int rem = opt.stack().getMaxDamage() - opt.stack().getDamageValue();
                text = trimToWidth(opt.stack().getHoverName().getString(), rw - 42) + " " + rem;
            }
            guiGraphics.drawString(this.font, text, rx + 4, ry + 2, 0xFFE2E8F0, false);
            clickableCards.add(new HitRect(rx, ry, rw, rowH, opt.invSlot()));
        }

        if (maxScroll > 0) {
            int sbX = px + PANEL_W - 14;
            int upY = py + 45;
            int dnY = py + 57;
            boolean canUp = listScrollOffset > 0;
            boolean canDn = listScrollOffset < maxScroll;
            boolean upHover = canUp && mouseX >= sbX && mouseX < sbX + 10 && mouseY >= upY && mouseY < upY + 11;
            boolean dnHover = canDn && mouseX >= sbX && mouseX < sbX + 10 && mouseY >= dnY && mouseY < dnY + 11;

            guiGraphics.fill(sbX, upY, sbX + 10, upY + 11, upHover ? 0xFF0E7490 : 0xFF0F172A);
            TacticalUiWidgets.drawOutline(guiGraphics, sbX, upY, 10, 11, canUp ? (upHover ? 0xFF38BDF8 : 0xFF475569) : 0xFF1E293B);
            TacticalUiWidgets.drawScrollArrow(guiGraphics, sbX + 5, upY + 4, true, canUp ? 0xFFE2E8F0 : 0xFF475569);

            guiGraphics.fill(sbX, dnY, sbX + 10, dnY + 11, dnHover ? 0xFF0E7490 : 0xFF0F172A);
            TacticalUiWidgets.drawOutline(guiGraphics, sbX, dnY, 10, 11, canDn ? (dnHover ? 0xFF38BDF8 : 0xFF475569) : 0xFF1E293B);
            TacticalUiWidgets.drawScrollArrow(guiGraphics, sbX + 5, dnY + 6, false, canDn ? 0xFFE2E8F0 : 0xFF475569);

            scrollUpRect = canUp ? new HitRect(sbX, upY, 10, 11, -1) : null;
            scrollDownRect = canDn ? new HitRect(sbX, dnY, 10, 11, -1) : null;
        }
    }

    private List<InventoryOption> collectCompatibleInventoryOptions() {
        List<InventoryOption> list = new ArrayList<>();
        if (this.minecraft == null || this.minecraft.player == null) {
            return list;
        }
        ItemStack carrier = menu.getHeldStack();
        PlateCarrierItem carrierItem = (carrier.getItem() instanceof PlateCarrierItem pc) ? pc : null;
        Inventory inv = this.minecraft.player.getInventory();
        for (int i = 0; i < inv.items.size(); i++) {
            ItemStack st = inv.items.get(i);
            if (st.isEmpty()) {
                continue;
            }
            boolean match = switch (selectedKind) {
                case FRONT_PLATE, BACK_PLATE -> st.getItem() instanceof BallisticPlateItem;
                case SHOULDER_LEFT, SHOULDER_RIGHT -> carrierItem != null && carrierItem.isCompatibleModule(st)
                        && st.getItem() instanceof ModularArmorPieceItem mod
                        && mod.getModuleType() == ModularArmorPieceItem.ModuleType.SHOULDER;
                case GROIN -> carrierItem != null && carrierItem.isCompatibleModule(st)
                        && st.getItem() instanceof ModularArmorPieceItem mod
                        && mod.getModuleType() == ModularArmorPieceItem.ModuleType.GROIN;
                case FLAG_PATCH -> st.getItem() instanceof com.taczbastion.item.FlagPatchItem;
                default -> false;
            };
            if (match) {
                list.add(new InventoryOption(i, st));
            }
        }
        return list;
    }

    private ItemStack getCurrentStackForSelected(ItemStack carrier) {
        return getStackForKind(carrier, selectedKind);
    }

    private ItemStack getStackForKind(ItemStack carrier, HardpointKind kind) {
        return switch (kind) {
            case FRONT_PLATE -> PlateCarrierStorage.getPlate(carrier, PlateCarrierStorage.SLOT_FRONT);
            case BACK_PLATE -> PlateCarrierStorage.getPlate(carrier, PlateCarrierStorage.SLOT_BACK);
            case SHOULDER_LEFT -> PlateCarrierStorage.getModule(carrier, PlateCarrierStorage.MODULE_SHOULDER_LEFT);
            case SHOULDER_RIGHT -> PlateCarrierStorage.getModule(carrier, PlateCarrierStorage.MODULE_SHOULDER_RIGHT);
            case GROIN -> PlateCarrierStorage.getModule(carrier, PlateCarrierStorage.MODULE_GROIN);
            case FLAG_PATCH -> PlateCarrierStorage.getFlagPatch(carrier);
            default -> ItemStack.EMPTY;
        };
    }

    private ProjectedNode findHoveredNode(double mouseX, double mouseY) {
        ProjectedNode best = null;
        double bestDistSq = 12.0 * 12.0;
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
            if (button == 1 && this.inspectOverlay.hasOpenPopup()) {
                this.inspectOverlay.closePopup();
                TacticalUiSounds.playButtonClick(0.92F);
                return true;
            }
            if (this.inspectOverlay.mouseClickedCarrier(this, mouseX, mouseY, button)) {
                return true;
            }
            return true;
        }
        if (button == 0) {
            if (classicToImmersiveRect != null && classicToImmersiveRect.contains(mouseX, mouseY)) {
                TacticalUiSounds.playButtonClick(1.06F);
                toggleImmersiveMode();
                return true;
            }
            if (scrollUpRect != null && scrollUpRect.contains(mouseX, mouseY)) {
                this.listScrollOffset = Math.max(0, this.listScrollOffset - 1);
                TacticalUiSounds.playButtonClick(1.12F);
                return true;
            }
            if (scrollDownRect != null && scrollDownRect.contains(mouseX, mouseY)) {
                int maxScroll = Math.max(0, collectCompatibleInventoryOptions().size() - 2);
                this.listScrollOffset = Math.min(maxScroll, this.listScrollOffset + 1);
                TacticalUiSounds.playButtonClick(0.95F);
                return true;
            }
            // 1) 优先检测右侧配件卡片点击（装配 / 卸下）
            for (HitRect card : clickableCards) {
                if (card.contains(mouseX, mouseY) && selectedKind.networkCategory >= 0) {
                    int invSlot = card.invSlot();
                    if (invSlot < 0 || (this.minecraft != null && this.minecraft.player != null
                            && invSlot < this.minecraft.player.getInventory().items.size())) {
                        BastionNetwork.CHANNEL.sendToServer(new BastionNetwork.C2SRefitCarrierPacket(
                                menu.containerId,
                                selectedKind.networkCategory,
                                invSlot
                        ));
                        clickableCards.clear();
                        scrollUpRect = null;
                        scrollDownRect = null;
                    }
                    return true;
                }
            }

            // 2) 检测 3D 护甲上的悬浮菱形节点“◆+”
            ProjectedNode hitNode = findHoveredNode(mouseX, mouseY);
            if (hitNode != null) {
                this.selectedKind = hitNode.kind();
                TacticalUiNodes.triggerSelectAnim("carrier_" + hitNode.kind().name());
                this.listScrollOffset = 0;
                clickableCards.clear();
                scrollUpRect = null;
                scrollDownRect = null;
                this.targetYaw = hitNode.kind().focusYaw;
                this.targetPitch = hitNode.kind().focusPitch;
                this.autoRotating = true;
                TacticalUiSounds.playButtonClick(1.10F);
                return true;
            }

            // 3) 落在左侧 3D 舞台内则开始拖动旋转
            int sx = this.leftPos + STAGE_X;
            int sy = this.topPos + STAGE_Y;
            if (mouseX >= sx && mouseX < sx + STAGE_W && mouseY >= sy && mouseY < sy + STAGE_H) {
                this.draggingViewport = true;
                this.autoRotating = false;
                return true;
            }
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
            this.draggingViewport = false;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (this.immersiveMode) {
            this.inspectOverlay.mouseDragged(button, dragX, dragY);
            return true;
        }
        if (button == 0 && draggingViewport) {
            this.viewYaw -= (float) dragX * 1.4F;
            this.viewPitch = Mth.clamp(this.viewPitch + (float) dragY * 1.1F, -45.0F, 55.0F);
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
        if (mouseX >= sx && mouseX < sx + STAGE_W && mouseY >= sy && mouseY < sy + STAGE_H) {
            this.zoomScale = Mth.clamp(this.zoomScale + (float) delta * 0.08F, 0.72F, 1.38F);
            return true;
        }
        int px = this.leftPos + PANEL_X;
        int py = this.topPos + PANEL_Y;
        if (mouseX >= px && mouseX < px + PANEL_W && mouseY >= py && mouseY < py + 70) {
            int maxScroll = Math.max(0, collectCompatibleInventoryOptions().size() - 2);
            this.listScrollOffset = Mth.clamp(this.listScrollOffset + (delta > 0 ? -1 : 1), 0, maxScroll);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (this.immersiveMode) {
            if (keyCode == 256) {
                if (this.inspectOverlay.hasOpenPopup()) {
                    this.inspectOverlay.closePopup();
                    TacticalUiSounds.playButtonClick(0.92F);
                    return true;
                }
                if (this.shouldCloseOnEsc()) {
                    this.onClose();
                    return true;
                }
            }
            if (this.minecraft != null && this.minecraft.options.keyInventory.matches(keyCode, scanCode)) {
                this.onClose();
                return true;
            }
            return false;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private String trimToWidth(String text, int maxW) {
        return TacticalUiWidgets.trimToWidth(this.font, text, maxW);
    }

    private static void drawOutline(GuiGraphics g, int x, int y, int w, int h, int color) {
        TacticalUiWidgets.drawOutline(g, x, y, w, h, color);
    }
}
