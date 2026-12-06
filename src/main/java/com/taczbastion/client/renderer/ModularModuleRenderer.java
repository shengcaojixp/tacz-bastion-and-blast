package com.taczbastion.client.renderer;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockBone;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.taczbastion.client.model.BedrockModelManager;
import com.taczbastion.item.ModularArmorPieceItem;
import com.taczbastion.item.PlateCarrierStorage;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

/**
 * 模块化护肩与护裆独立渲染器：
 * 直接读取防弹衣左肩、右肩、护裆槽位中实际装配的 ModularArmorPieceItem 物品，
 * 使用该配件自己的独立 3D 模型与贴图进行渲染（支持左右肩混搭不同型号的护肩）。
 */
public final class ModularModuleRenderer {
    private ModularModuleRenderer() {
    }

    public static void renderCarrierModules(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int overlayCoords,
            ItemStack carrierStack,
            @Nullable HumanoidModel<?> humanoid
    ) {
        String leftKey = getModuleItemKey(PlateCarrierStorage.getModule(carrierStack, PlateCarrierStorage.MODULE_SHOULDER_LEFT));
        String rightKey = getModuleItemKey(PlateCarrierStorage.getModule(carrierStack, PlateCarrierStorage.MODULE_SHOULDER_RIGHT));
        String groinKey = getModuleItemKey(PlateCarrierStorage.getModule(carrierStack, PlateCarrierStorage.MODULE_GROIN));
        renderModulesByKeys(poseStack, bufferSource, packedLight, overlayCoords, leftKey, rightKey, groinKey, humanoid);
    }

    public static void renderModulesByKeys(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int overlayCoords,
            String leftShoulderItemKey,
            String rightShoulderItemKey,
            String groinItemKey,
            @Nullable HumanoidModel<?> humanoid
    ) {
        if (leftShoulderItemKey != null && !leftShoulderItemKey.isEmpty()) {
            renderSingleShoulder(poseStack, bufferSource, packedLight, overlayCoords, leftShoulderItemKey, true, humanoid);
        }
        if (rightShoulderItemKey != null && !rightShoulderItemKey.isEmpty()) {
            renderSingleShoulder(poseStack, bufferSource, packedLight, overlayCoords, rightShoulderItemKey, false, humanoid);
        }
        if (groinItemKey != null && !groinItemKey.isEmpty()) {
            renderGroin(poseStack, bufferSource, packedLight, overlayCoords, groinItemKey, humanoid);
        }
    }

    private static String getModuleItemKey(ItemStack stack) {
        if (stack.isEmpty() || !(stack.getItem() instanceof ModularArmorPieceItem)) {
            return "";
        }
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return id != null ? id.getPath() : "";
    }

    private static void renderSingleShoulder(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int overlayCoords,
            String moduleItemKey,
            boolean isPlayerLeftArm,
            @Nullable HumanoidModel<?> humanoid
    ) {
        // shoulder_module_xxx -> wearable_shoulder_xxx (含独立左右护肩中空包裹模型)
        String geoKey = moduleItemKey.replace("shoulder_module_", "wearable_shoulder_");
        BedrockModel model = BedrockModelManager.INSTANCE.getSharedModel(geoKey);
        if (model == null) {
            return;
        }
        ResourceLocation texture = BedrockModelManager.INSTANCE.getTexture(moduleItemKey);

        BedrockBone leftBone = model.getBone("shoulder_left");
        BedrockBone rightBone = model.getBone("shoulder_right");
        // Bedrock 坐标系经 scale(-1,-1,1) 后，shoulder_right(pivot +5) 位于玩家左臂，shoulder_left(pivot -5) 位于玩家右臂
        if (leftBone != null) {
            leftBone.visible = !isPlayerLeftArm;
            leftBone.rotation.identity();
        }
        if (rightBone != null) {
            rightBone.visible = isPlayerLeftArm;
            rightBone.rotation.identity();
        }

        if (humanoid != null) {
            float bodyPitch = humanoid.body.xRot;
            float bodyYaw = humanoid.body.yRot;
            if (isPlayerLeftArm && rightBone != null) {
                applyShoulderFollow(rightBone, humanoid.leftArm.xRot - bodyPitch, humanoid.leftArm.yRot - bodyYaw, humanoid.leftArm.zRot);
            } else if (!isPlayerLeftArm && leftBone != null) {
                applyShoulderFollow(leftBone, humanoid.rightArm.xRot - bodyPitch, humanoid.rightArm.yRot - bodyYaw, humanoid.rightArm.zRot);
            }
        }

        model.renderToBuffer(
                poseStack,
                bufferSource.getBuffer(RenderType.entityCutoutNoCull(texture)),
                packedLight,
                overlayCoords
        );
    }

    private static void renderGroin(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int overlayCoords,
            String groinItemKey,
            @Nullable HumanoidModel<?> humanoid
    ) {
        BedrockModel model = BedrockModelManager.INSTANCE.getSharedModel(groinItemKey);
        if (model == null) {
            return;
        }
        ResourceLocation texture = BedrockModelManager.INSTANCE.getTexture(groinItemKey);
        float legLiftDeg = 0.0F;
        float legSwayDeg = 0.0F;
        float crouchFwdZPx = 0.0F;
        if (humanoid != null) {
            float bodyPitch = humanoid.body.xRot;
            float leftFwd = -(humanoid.leftLeg.xRot - bodyPitch);
            float rightFwd = -(humanoid.rightLeg.xRot - bodyPitch);
            float maxForwardThigh = Math.max(0.0F, Math.max(leftFwd, rightFwd));
            // 走路时双腿交替跨步产生真正的“前掀-后摆”往复摆动；站立时回正到自然垂落角
            float strideEnergy = Math.abs(leftFwd - rightFwd);
            float backSwingDeg = Math.min(8.0F, (float) Math.toDegrees(strideEnergy) * 0.11F);
            float crouchCompDeg = Math.max(0.0F, (float) Math.toDegrees(bodyPitch)) * 1.15F;
            crouchFwdZPx = humanoid.crouching ? -0.75F : 0.0F;
            legLiftDeg = Mth.clamp((float) Math.toDegrees(maxForwardThigh) * 0.38F - backSwingDeg, -7.0F, 18.0F) + crouchCompDeg;
            legSwayDeg = Mth.clamp((float) Math.toDegrees(leftFwd - rightFwd) * 0.045F, -3.0F, 3.0F);
        }

        poseStack.pushPose();
        poseStack.translate(0.0F, -3.7F / 16.0F, (-2.55F + crouchFwdZPx) / 16.0F);
        poseStack.scale(0.84F, 0.84F, 0.84F);
        // 以顶部挂带（y = 7.2px）为枢轴摆动：支持蹲下前掀防穿模 + 前后往复摆动 + 微幅侧摆
        poseStack.translate(0.0F, 7.2F / 16.0F, 0.0F);
        poseStack.mulPose(Axis.XP.rotationDegrees(5.0F + legLiftDeg));
        if (Math.abs(legSwayDeg) > 0.01F) {
            poseStack.mulPose(Axis.ZP.rotationDegrees(legSwayDeg));
        }
        poseStack.translate(0.0F, -7.2F / 16.0F, 0.0F);
        model.renderToBuffer(
                poseStack,
                bufferSource.getBuffer(RenderType.entityCutoutNoCull(texture)),
                packedLight,
                overlayCoords
        );
        poseStack.popPose();
    }

    private static void applyShoulderFollow(BedrockBone bone, float armPitch, float armYaw, float armRoll) {
        float pitch = Mth.clamp(-armPitch * 0.90F, -0.55F, 1.42F);
        float yaw = Mth.clamp(-armYaw * 0.50F, -0.45F, 0.45F);
        float roll = Mth.clamp(armRoll * 0.85F, -0.60F, 0.60F);
        bone.rotation.identity().rotateZYX(roll, yaw, pitch);
    }
}
