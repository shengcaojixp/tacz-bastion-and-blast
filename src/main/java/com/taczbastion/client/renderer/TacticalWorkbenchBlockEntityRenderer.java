package com.taczbastion.client.renderer;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockBone;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockModel;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.taczbastion.client.WorkbenchCameraController;
import com.taczbastion.client.model.BedrockModelManager;
import com.taczbastion.workbench.ArmorWorkbenchBlock;
import com.taczbastion.workbench.OrdnanceWorkbenchBlock;
import com.taczbastion.workbench.TacticalWorkbenchBlockEntity;
import com.taczbastion.workbench.WorkbenchStation;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * 战术护具装配台（2×1 双格）与军械爆破工作台（1×1 单格）3D 方块实体渲染器：
 * - 无交互时展示台面默认占位摆件；
 * - 本地或联机玩家正在挑拣/制作装备时，动态隐藏中心默认占位并把选中装备实体摆上台垫或夹具。
 */
public class TacticalWorkbenchBlockEntityRenderer implements BlockEntityRenderer<TacticalWorkbenchBlockEntity> {
    private static final long POP_DURATION_MS = 180L;
    private static final long CRAFT_PULSE_DURATION_MS = 360L;

    public TacticalWorkbenchBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(
            TacticalWorkbenchBlockEntity be,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int packedOverlay
    ) {
        BlockState state = be.getBlockState();
        boolean isArmor = be.getStation() == WorkbenchStation.ARMOR;
        if (isArmor && state.hasProperty(ArmorWorkbenchBlock.PART)
                && state.getValue(ArmorWorkbenchBlock.PART) != ArmorWorkbenchBlock.WorkbenchPart.MAIN) {
            return;
        }

        String modelKey = isArmor ? "armor_workbench" : "ordnance_workbench";
        BedrockModel model = BedrockModelManager.INSTANCE.getSharedModel(modelKey);
        if (model == null) {
            return;
        }
        ResourceLocation texture = BedrockModelManager.INSTANCE.getTexture(modelKey);

        Direction facing = Direction.NORTH;
        if (isArmor && state.hasProperty(ArmorWorkbenchBlock.FACING)) {
            facing = state.getValue(ArmorWorkbenchBlock.FACING);
        } else if (!isArmor && state.hasProperty(OrdnanceWorkbenchBlock.FACING)) {
            facing = state.getValue(OrdnanceWorkbenchBlock.FACING);
        }

        boolean localViewing = WorkbenchCameraController.isViewing(be.getBlockPos());
        ItemStack previewStack = localViewing
                ? WorkbenchCameraController.getLocalPreviewStack()
                : be.getPreviewStack();
        float previewYaw = localViewing
                ? WorkbenchCameraController.getLocalPreviewYaw()
                : be.getPreviewYaw();
        float previewPitch = localViewing
                ? WorkbenchCameraController.getLocalPreviewPitch()
                : be.getPreviewPitch();
        long previewChangedMs = localViewing
                ? WorkbenchCameraController.getLocalPreviewChangedMs()
                : be.getClientPreviewChangedMs();
        long craftPulseMs = localViewing
                ? WorkbenchCameraController.getLocalCraftPulseMs()
                : be.getClientCraftPulseMs();

        boolean hasPreview = !previewStack.isEmpty();

        BedrockBone placeholderBone = model.getBone("preview_placeholder");
        BedrockBone clampBone = !isArmor ? model.getBone("preview_clamp") : null;
        if (placeholderBone != null) {
            placeholderBone.visible = !hasPreview;
        }
        if (clampBone != null) {
            clampBone.visible = !hasPreview;
        }

        poseStack.pushPose();
        try {
            if (isArmor) {
                Direction auxDir = ArmorWorkbenchBlock.getAuxDirection(facing);
                poseStack.translate(
                        0.5F + auxDir.getStepX() * 0.5F,
                        0.0F,
                        0.5F + auxDir.getStepZ() * 0.5F
                );
            } else {
                poseStack.translate(0.5F, 0.0F, 0.5F);
            }
            poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - facing.toYRot()));
            model.renderToBuffer(
                    poseStack,
                    bufferSource.getBuffer(RenderType.entityCutoutNoCull(texture)),
                    packedLight,
                    packedOverlay
            );

            if (hasPreview) {
                renderTabletopPreview(
                        be, poseStack, bufferSource, packedLight, packedOverlay,
                        isArmor, localViewing, previewStack, previewYaw, previewPitch,
                        previewChangedMs, craftPulseMs
                );
            }
        } finally {
            if (placeholderBone != null) {
                placeholderBone.visible = true;
            }
            if (clampBone != null) {
                clampBone.visible = true;
            }
            poseStack.popPose();
        }
    }

    private static void renderTabletopPreview(
            TacticalWorkbenchBlockEntity be,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int packedOverlay,
            boolean isArmor,
            boolean localViewing,
            ItemStack previewStack,
            float previewYaw,
            float previewPitch,
            long previewChangedMs,
            long craftPulseMs
    ) {
        long now = Util.getMillis();
        float popScale = 1.0F;
        float popDropY = 0.0F;
        if (previewChangedMs > 0L) {
            long age = Math.max(0L, now - previewChangedMs);
            if (age < POP_DURATION_MS) {
                float p = age / (float) POP_DURATION_MS;
                float easeOut = 1.0F - (1.0F - p) * (1.0F - p) * (1.0F - p);
                popScale = 0.90F + 0.10F * easeOut;
                popDropY = 0.045F * (1.0F - easeOut);
            }
        }

        float pulseScale = 1.0F;
        float pulseHopY = 0.0F;
        if (craftPulseMs > 0L) {
            long pulseAge = Math.max(0L, now - craftPulseMs);
            if (pulseAge < CRAFT_PULSE_DURATION_MS) {
                float pp = pulseAge / (float) CRAFT_PULSE_DURATION_MS;
                float bounce = Mth.sin(pp * Mth.PI);
                pulseScale = 1.0F + 0.06F * bounce;
                pulseHopY = 0.04F * bounce;
            }
        }

        poseStack.pushPose();
        try {
            if (isArmor) {
                poseStack.translate(1.2F / 16.0F, 14.55F / 16.0F, -0.35F / 16.0F);
            } else {
                poseStack.translate(-0.10F / 16.0F, 14.64F / 16.0F, -1.90F / 16.0F);
            }
            poseStack.translate(0.0F, popDropY + pulseHopY, 0.0F);
            float combinedScale = popScale * pulseScale;
            poseStack.scale(combinedScale, combinedScale, combinedScale);

            boolean rendered = TacticalGeoItemRenderer.renderWorldTabletopPreview(
                    previewStack,
                    poseStack,
                    bufferSource,
                    packedLight,
                    packedOverlay,
                    previewYaw,
                    previewPitch,
                    !isArmor,
                    false
            );
            if (localViewing) {
                float anchorY = rendered ? TacticalGeoItemRenderer.getLastTabletopAnchorHeight() : 0.14F;
                Matrix4f proj = RenderSystem.getProjectionMatrix();
                // 光影模组阴影 Pass 为正交矩阵（m33 == 1），仅采集主相机透视帧的屏幕投影点
                if (Math.abs(proj.m33()) < 0.001F) {
                    Matrix4f mv = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(poseStack.last().pose());
                    Vector4f clip = new Vector4f(0.0F, anchorY, 0.0F, 1.0F).mul(new Matrix4f(proj).mul(mv));
                    if (clip.w > 0.05F) {
                        float ndcX = clip.x / clip.w;
                        float ndcY = clip.y / clip.w;
                        if (ndcX >= -1.2F && ndcX <= 1.2F && ndcY >= -1.2F && ndcY <= 1.2F) {
                            WorkbenchCameraController.updateProjectedAnchor(0.5F + ndcX * 0.5F, 0.5F - ndcY * 0.5F);
                        }
                    }
                }
            }
            if (!rendered) {
                int sky = LightTexture.sky(packedLight);
                int block = Math.max(LightTexture.block(packedLight), 6);
                int boostedLight = LightTexture.pack(block, sky);
                poseStack.translate(0.0F, 0.055F, 0.0F);
                poseStack.mulPose(Axis.YP.rotationDegrees(180.0F + previewYaw));
                poseStack.mulPose(Axis.XP.rotationDegrees(-62.0F + Mth.clamp(previewPitch * 0.2F, -10.0F, 15.0F)));
                poseStack.scale(0.32F, 0.32F, 0.32F);
                Minecraft.getInstance().getItemRenderer().renderStatic(
                        previewStack,
                        ItemDisplayContext.FIXED,
                        boostedLight,
                        packedOverlay,
                        poseStack,
                        bufferSource,
                        be.getLevel(),
                        0
                );
            }
        } finally {
            poseStack.popPose();
        }
    }
}
