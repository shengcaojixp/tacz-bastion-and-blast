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
import com.taczbastion.client.renderer.FlagPatchRenderer;
import com.taczbastion.item.ChestRigItem;
import com.taczbastion.item.ChestRigSpec;
import com.taczbastion.item.PlateCarrierStorage;
import com.taczbastion.menu.BaseHeldItemMenu;
import com.taczbastion.menu.ChestRigMenu;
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

/**
 * 战术弹挂 3D 蓝图携行终端（统一 HelmetScreen / PlateCarrierScreen 深空战术蓝图风格）：
 * - 左侧：全高 3D 展示台（左键拖拽 360° 旋转、滚轮缩放、点击 3D 菱形节点自动聚焦并引出折线、装弹实时鼓包与露弹匣头反馈、魔术贴章即时预览）；
 * - 右侧上方：自适应 6~15 格弹匣/副包携行网（主弹药格青边 + 副包/臀包琥珀边 + 可选魔术贴章位）；
 * - 右侧下方：玩家背包（拖拽与 Shift 快装无缝联动）。
 */
public class ChestRigScreen extends BaseTacticalContainerScreen<ChestRigMenu> {
    private enum RigNodeKind {
        MAG_POUCHES,
        UTILITY_POUCHES,
        FLAG_PATCH
    }

    private record ProjectedNode(
            RigNodeKind kind,
            String label,
            String subLabel,
            float screenX,
            float screenY,
            float depthZ,
            boolean equipped,
            float focusYaw,
            float focusPitch
    ) {
    }

    private static final int COL_CARD_BG = 0xFF141922;
    private static final int COL_BORDER = 0xFF334155;
    private static final int COL_CYAN = 0xFF38BDF8;
    private static final int COL_GREEN = 0xFF34D399;
    private static final int COL_AMBER = 0xFFF59E0B;
    private static final int COL_TEXT = 0xFFF1F5F9;

    private static final int STAGE_X = 6;
    private static final int STAGE_Y = 22;
    private static final int STAGE_W = 188;
    private static final int STAGE_H = 210;

    private static final int PANEL_X = 200;
    private static final int PANEL_W = 180;
    private static final int POUCH_CARD_Y = 22;
    private static final int POUCH_CARD_H = 120;

    private record HitRect(int x, int y, int w, int h) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final List<ProjectedNode> projectedNodes = new ArrayList<>();
    private final ArmorInspectOverlay inspectOverlay = new ArmorInspectOverlay();
    private HitRect classicToImmersiveRect;
    private boolean immersiveMode;
    private RigNodeKind selectedNode = RigNodeKind.MAG_POUCHES;
    private float viewYaw = -22.0F;
    private float viewPitch = 10.0F;
    private float targetYaw = -22.0F;
    private float targetPitch = 10.0F;
    private boolean autoRotating = false;
    private float zoomScale = 1.0F;
    private boolean draggingStage = false;

    public ChestRigScreen(ChestRigMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = 386;
        this.imageHeight = 238;
        this.titleLabelX = 8;
        this.titleLabelY = 6;
        this.inventoryLabelX = 209;
        this.inventoryLabelY = 146;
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
        this.draggingStage = false;
        if (this.immersiveMode) {
            ArmorInspectController.openSession(
                    ArmorInspectController.Mode.CHEST_RIG,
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
                    ArmorInspectController.Mode.CHEST_RIG,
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
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (this.immersiveMode) {
            float nx = (this.width > 1) ? ((mouseX / (float) this.width) - 0.5F) * 2.0F : 0.0F;
            float ny = (this.height > 1) ? ((mouseY / (float) this.height) - 0.5F) * 2.0F : 0.0F;
            ArmorInspectController.updateCursorNormalized(nx, ny);
            this.inspectOverlay.renderChestRig(this, g, this.font, mouseX, mouseY);
            return;
        }
        super.render(g, mouseX, mouseY, partialTick);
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
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;
        this.classicToImmersiveRect = null;

        // 1. 深空战术暗钢主面板与顶部青色分割线
        TacticalUiWidgets.drawTerminalFrame(g, x, y, imageWidth, imageHeight);

        // 2. 左侧全高 3D 蓝图舞台
        int sx = x + STAGE_X;
        int sy = y + STAGE_Y;
        TacticalUiWidgets.drawBlueprintStage(g, sx, sy, STAGE_W, STAGE_H, 8);

        // 3. 右侧携行袋卡片底座
        int px = x + PANEL_X;
        int py = y + POUCH_CARD_Y;
        g.fill(px, py, px + PANEL_W, py + POUCH_CARD_H, COL_CARD_BG);
        g.renderOutline(px, py, PANEL_W, POUCH_CARD_H, COL_BORDER);
        g.fill(px + 1, py + 1, px + PANEL_W - 1, py + 2, 0x5538BDF8);

        // 可选右侧魔术贴章小框（仅在支持魔术贴时显示，精简去掉多余文字信息盒）
        if (menu.hasPatchSlot()) {
            int infoX = px + 118;
            int infoW = PANEL_W - 124;
            g.fill(infoX, py + 30, infoX + infoW, py + 76, 0xFF0F151E);
            g.renderOutline(infoX, py + 30, infoW, 46,
                    selectedNode == RigNodeKind.FLAG_PATCH ? 0xAA34D399 : 0xFF284255);
            g.fill(infoX, py + 32, infoX + 2, py + 74, COL_GREEN);
        }

        // 4. 绘制所有槽位底框（主弹药格青框 / 副包格琥珀框 / 魔术贴格绿框 / 背包标准框）
        ChestRigSpec spec = menu.getSpec();
        int pouchCount = menu.getPouchSlots();
        int patchIdx = menu.getPatchSlotIndex();
        for (Slot slot : this.menu.slots) {
            int fx = x + slot.x - 1;
            int fy = y + slot.y - 1;
            if (slot.index < pouchCount) {
                boolean isMag = slot.index < spec.magSlots();
                boolean filled = slot.hasItem();
                boolean groupSel = isMag ? selectedNode == RigNodeKind.MAG_POUCHES
                        : selectedNode == RigNodeKind.UTILITY_POUCHES;
                g.fill(fx, fy, fx + 18, fy + 18, filled ? 0xDD132230 : 0xCC090E15);
                int border;
                if (isMag) {
                    border = groupSel ? (filled ? 0xFF67E8F9 : COL_CYAN) : (filled ? COL_CYAN : 0xFF2B4A62);
                } else {
                    border = groupSel ? (filled ? 0xFFFBBF24 : COL_AMBER) : (filled ? COL_AMBER : 0xFF524124);
                }
                g.renderOutline(fx, fy, 18, 18, border);
                g.fill(fx + 2, fy + 1, fx + 6, fy + 2, isMag ? COL_CYAN : COL_AMBER);
            } else if (slot.index == patchIdx) {
                boolean filled = slot.hasItem();
                g.fill(fx, fy, fx + 18, fy + 18, 0xCC090E15);
                int border = selectedNode == RigNodeKind.FLAG_PATCH
                        ? (filled ? 0xFF4ADE80 : COL_GREEN)
                        : (filled ? COL_GREEN : 0xFF2A4C44);
                g.renderOutline(fx, fy, 18, 18, border);
            } else {
                drawSlotFrame(g, fx, fy);
            }
        }

        // 5. 渲染左侧 3D 弹挂实时模型与交互式 3D 菱形节点
        renderRig3DStage(g, sx, sy, mouseX, mouseY);

        if (isHeldInHand()) {
            int ix = sx + 4;
            int iy = sy + 4;
            int iw = 30;
            int ih = 12;
            boolean hovered = mouseX >= ix && mouseX < ix + iw && mouseY >= iy && mouseY < iy + ih;
            g.fill(ix, iy, ix + iw, iy + ih, hovered ? 0xE614283A : 0xCC0D1622);
            g.renderOutline(ix, iy, iw, ih, hovered ? COL_CYAN : 0x99334155);
            g.fill(ix, iy + 2, ix + 2, iy + ih - 2, COL_CYAN);
            g.drawCenteredString(this.font,
                    Component.translatable("gui.tacz_bnb.armor_inspect.mode_immersive"),
                    ix + iw / 2 + 1, iy + 2, hovered ? 0xFFFFFFFF : COL_TEXT);
            this.classicToImmersiveRect = new HitRect(ix, iy, iw, ih);
        }
    }

    private void renderRig3DStage(GuiGraphics g, int stageX, int stageY, int mouseX, int mouseY) {
        ItemStack rig = menu.getLiveHeldStack();
        ChestRigSpec spec = menu.getSpec();
        String modelKey = (rig.getItem() instanceof ChestRigItem r) ? r.getModelKey() : spec.modelKey();
        BedrockModel model = BedrockModelManager.INSTANCE.getSharedModel(modelKey);
        if (model == null) {
            return;
        }
        ArmorModelPoseHelper.applyForStack(model, modelKey, rig);
        ResourceLocation texture = BedrockModelManager.INSTANCE.getTexture(modelKey);

        float cx = stageX + STAGE_W / 2.0F;
        float cy = stageY + STAGE_H / 2.0F + 6.0F;
        float modelScale = 128.0F * zoomScale;

        PoseStack pose = g.pose();
        Matrix4f modelMatrix = null;
        g.enableScissor(stageX + 1, stageY + 1, stageX + STAGE_W - 1, stageY + STAGE_H - 1);
        try {
            Lighting.setupForEntityInInventory();
            RenderSystem.enableDepthTest();

            pose.pushPose();
            try {
                pose.translate(cx, cy, 120.0F);
                pose.scale(modelScale, -modelScale, -modelScale);
                pose.mulPose(Axis.XP.rotationDegrees(viewPitch));
                pose.mulPose(Axis.YP.rotationDegrees(viewYaw));
                pose.translate(0.0F, -6.2F / 16.0F, 0.0F);

                modelMatrix = new Matrix4f(pose.last().pose());

                MultiBufferSource.BufferSource bufferSource = Minecraft.getInstance().renderBuffers().bufferSource();
                model.renderToBuffer(
                        pose,
                        bufferSource.getBuffer(RenderType.entityCutoutNoCull(texture)),
                        LightTexture.FULL_BRIGHT,
                        OverlayTexture.NO_OVERLAY
                );
                FlagPatchRenderer.renderChestRigFlagPatch(
                        pose, bufferSource, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, modelKey, rig
                );
                bufferSource.endBatch();
            } finally {
                pose.popPose();
            }
        } finally {
            RenderSystem.disableDepthTest();
            Lighting.setupFor3DItems();
            g.disableScissor();
        }

        if (modelMatrix == null) {
            return;
        }
        computeProjectedNodes(spec, modelMatrix);
        ProjectedNode hovered = findHoveredNode(mouseX, mouseY);
        pose.pushPose();
        try {
            pose.translate(0.0F, 0.0F, 205.0F);
            for (ProjectedNode node : projectedNodes) {
                TacticalUiNodes.drawDiamondNode(
                        g,
                        "rig_" + node.kind().name(),
                        node.screenX(),
                        node.screenY(),
                        node.equipped(),
                        hovered == node,
                        selectedNode == node.kind(),
                        node.label(),
                        node.subLabel(),
                        stageX,
                        stageX + STAGE_W,
                        stageY,
                        stageY + STAGE_H
                );
            }
            if (hovered != null && hovered.kind() != selectedNode) {
                TacticalUiNodes.drawHoverMicroTag(
                        g,
                        hovered.screenX(),
                        hovered.screenY(),
                        Component.literal(hovered.label()),
                        stageX,
                        stageX + STAGE_W,
                        stageY
                );
            }
        } finally {
            pose.popPose();
        }
    }

    private void computeProjectedNodes(ChestRigSpec spec, Matrix4f matrix) {
        projectedNodes.clear();
        int magSlots = Math.min(spec.magSlots(), menu.getPouchSlots());
        int magFilled = 0;
        for (int i = 0; i < magSlots; i++) {
            if (menu.getSlot(i).hasItem()) {
                magFilled++;
            }
        }
        addRigNode(RigNodeKind.MAG_POUCHES, "主弹药袋", magFilled + "/" + magSlots,
                matrix, 0.0F, 4.4F, -4.1F, magFilled > 0, -18.0F, 10.0F);

        int totalSlots = menu.getPouchSlots();
        if (totalSlots > magSlots) {
            int utilSlots = totalSlots - magSlots;
            int utilFilled = 0;
            for (int i = magSlots; i < totalSlots; i++) {
                if (menu.getSlot(i).hasItem()) {
                    utilFilled++;
                }
            }
            if (spec.hasButtpack()) {
                addRigNode(RigNodeKind.UTILITY_POUCHES, "副包携行", utilFilled + "/" + utilSlots,
                        matrix, 0.0F, 3.8F, 3.6F, utilFilled > 0, 164.0F, 12.0F);
            } else {
                addRigNode(RigNodeKind.UTILITY_POUCHES, "副包携行", utilFilled + "/" + utilSlots,
                        matrix, -4.8F, 4.4F, -2.2F, utilFilled > 0, -42.0F, 10.0F);
            }
        }

        int patchIdx = menu.getPatchSlotIndex();
        if (patchIdx >= 0 && spec.patchAnchorPx() != null) {
            ItemStack patch = menu.getSlot(patchIdx).getItem();
            float[] a = spec.patchAnchorPx();
            addRigNode(RigNodeKind.FLAG_PATCH, "魔术贴章",
                    patch.isEmpty() ? "未装配" : patch.getHoverName().getString(),
                    matrix, a[0], a[1], a[2] - 0.18F, !patch.isEmpty(), -10.0F, 6.0F);
        }
        projectedNodes.sort(Comparator.comparingDouble(ProjectedNode::depthZ));
    }

    private void addRigNode(
            RigNodeKind kind,
            String label,
            String subLabel,
            Matrix4f matrix,
            float px,
            float py,
            float pz,
            boolean equipped,
            float focusYaw,
            float focusPitch
    ) {
        Vector4f v = new Vector4f(px / 16.0F, py / 16.0F, pz / 16.0F, 1.0F).mul(matrix);
        projectedNodes.add(new ProjectedNode(kind, label, subLabel, v.x(), v.y(), v.z(), equipped, focusYaw, focusPitch));
    }

    private ProjectedNode findHoveredNode(double mouseX, double mouseY) {
        ProjectedNode best = null;
        double bestDistSq = 11.5 * 11.5;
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
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        ItemStack rig = menu.getLiveHeldStack();
        ChestRigSpec spec = menu.getSpec();
        int filled = Integer.bitCount(PlateCarrierStorage.getRigPouchFillMask(rig));

        float curPenalty = (rig.getItem() instanceof ChestRigItem rigItem)
                ? rigItem.getEffectiveSpeedPenalty(rig)
                : 0.0F;
        String speedStr = curPenalty > 0.0005F
                ? String.format("-%.1f%%", curPenalty * 100.0F)
                : "0.0%";
        String stats = String.format("容量:%d/%d  移速:%s",
                filled, spec.pouchSlots(), speedStr);
        int sw = this.font.width(stats);
        g.drawString(this.font, stats, this.imageWidth - sw - 8, 6, COL_CYAN, false);

        int maxTitleW = this.imageWidth - sw - 24;
        String name = TacticalUiWidgets.trimToWidth(this.font,
                rig.isEmpty() ? this.title.getString() : rig.getHoverName().getString(), Math.max(60, maxTitleW));
        g.drawString(this.font, name, this.titleLabelX, this.titleLabelY, COL_TEXT, false);

        // 左侧舞台底部提示
        g.drawCenteredString(this.font, "拖拽旋转 · 滚轮缩放 · 点击节点",
                STAGE_X + STAGE_W / 2, STAGE_Y + STAGE_H - 11, 0xFF7B8FA6);

        // 右侧携行区标题与精简色标图例
        TacticalUiNodes.drawHeaderDiamond(g, PANEL_X + 9.0F, POUCH_CARD_Y + 9.5F, filled > 0, false);
        g.drawString(this.font, "战术携行袋", PANEL_X + 17, POUCH_CARD_Y + 6, COL_CYAN, false);

        int legY = POUCH_CARD_Y + POUCH_CARD_H - 12;
        g.fill(PANEL_X + 8, legY + 2, PANEL_X + 12, legY + 6, COL_CYAN);
        g.drawString(this.font, "弹药", PANEL_X + 15, legY, 0xFF94A3B8, false);
        if (spec.pouchSlots() > spec.magSlots()) {
            g.fill(PANEL_X + 44, legY + 2, PANEL_X + 48, legY + 6, COL_AMBER);
            g.drawString(this.font, "副包", PANEL_X + 51, legY, 0xFF94A3B8, false);
        }

        if (menu.hasPatchSlot()) {
            int infoX = PANEL_X + 118;
            int infoW = PANEL_W - 124;
            g.drawCenteredString(this.font, "魔术贴章", infoX + infoW / 2, POUCH_CARD_Y + 34, COL_GREEN);
        }

        // 玩家背包标题
        g.drawString(this.font, this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, 0xFF9CA3AF, false);
    }

    @Override
    protected void renderTooltip(GuiGraphics g, int mouseX, int mouseY) {
        if (this.hoveredSlot != null && !this.hoveredSlot.hasItem()) {
            if (this.hoveredSlot.index == menu.getPatchSlotIndex()) {
                g.renderTooltip(this.font, Component.literal("魔术贴章").withStyle(ChatFormatting.GREEN), mouseX, mouseY);
                return;
            }
            if (this.hoveredSlot.index < menu.getPouchSlots()) {
                boolean isMag = this.hoveredSlot.index < menu.getSpec().magSlots();
                Component tip = isMag
                        ? Component.literal("弹药袋").withStyle(ChatFormatting.AQUA)
                        : Component.literal("副包").withStyle(ChatFormatting.YELLOW);
                g.renderTooltip(this.font, tip, mouseX, mouseY);
                return;
            }
        }
        super.renderTooltip(g, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (this.immersiveMode) {
            if (button == 1 && this.inspectOverlay.hasOpenPopup()) {
                this.inspectOverlay.closePopup();
                TacticalUiSounds.playButtonClick(0.92F);
                return true;
            }
            this.inspectOverlay.mouseClickedChestRig(this, mouseX, mouseY, button);
            return true;
        }
        if (button == 0) {
            if (classicToImmersiveRect != null && classicToImmersiveRect.contains(mouseX, mouseY)) {
                TacticalUiSounds.playButtonClick(1.06F);
                toggleImmersiveMode();
                return true;
            }
            ProjectedNode hit = findHoveredNode(mouseX, mouseY);
            if (hit != null) {
                this.selectedNode = hit.kind();
                TacticalUiNodes.triggerSelectAnim("rig_" + hit.kind().name());
                this.targetYaw = hit.focusYaw();
                this.targetPitch = hit.focusPitch();
                this.autoRotating = true;
                TacticalUiSounds.playButtonClick(1.10F);
                return true;
            }
        }
        int sx = this.leftPos + STAGE_X;
        int sy = this.topPos + STAGE_Y;
        if (button == 0 && mouseX >= sx && mouseX <= sx + STAGE_W && mouseY >= sy && mouseY <= sy + STAGE_H) {
            draggingStage = true;
            autoRotating = false;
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
}
