package com.taczbastion.client.model;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockBone;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.taczbastion.TaczBastionMod;
import com.taczbastion.entity.BallisticDummyEntity;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/**
 * 弹道测试人偶靶子的高精度 3D 模型与受击阻尼回弹动画控制器
 */
public class BallisticDummyModel extends EntityModel<BallisticDummyEntity> {
    public static final ModelLayerLocation LAYER_LOCATION =
            new ModelLayerLocation(ResourceLocation.fromNamespaceAndPath(TaczBastionMod.MODID, "ballistic_dummy"), "main");

    // 由 BedrockModelManager 热重载版本号触发重新实例化，避免与手持物品共享骨骼旋转状态
    @Nullable
    private BedrockModel animatedGeoModel;
    @Nullable
    private BedrockModel lastSharedRef;
    private String activeModelKey = "ballistic_dummy";
    private String lastModelKey = "ballistic_dummy";

    private float upperXRot;
    private float upperZRot;
    private float headXRot;
    private float headZRot;

    public BallisticDummyModel(ModelPart ignoredRoot) {
    }

    public static LayerDefinition createBodyLayer() {
        return LayerDefinition.create(new MeshDefinition(), 16, 16);
    }

    public float getUpperXRot() {
        return upperXRot;
    }

    public float getUpperZRot() {
        return upperZRot;
    }

    public float getHeadXRot() {
        return headXRot;
    }

    public float getHeadZRot() {
        return headZRot;
    }

    @Override
    public void setupAnim(BallisticDummyEntity entity, float limbSwing, float limbSwingAmount,
                          float ageInTicks, float netHeadYaw, float headPitch) {
        this.activeModelKey = entity.isLinkedMode() ? "linked_ballistic_dummy" : "ballistic_dummy";
        // 计算受击后的阻尼回弹动画（持续约 22 tick）
        float partialTick = ageInTicks - entity.tickCount;
        float hitAge = (entity.level().getGameTime() - entity.clientLastHitGameTime) + partialTick;

        if (hitAge >= 0.0f && hitAge < 22.0f) {
            float decay = (float) Math.exp(-0.22 * hitAge);
            float swing = (float) Math.cos(hitAge * 0.95);
            float baseRecoil = 0.42f * decay * swing;

            this.upperXRot = baseRecoil;
            this.upperZRot = 0.06f * decay * (float) Math.sin(hitAge * 1.3);

            if (entity.clientLastHeadshot) {
                // 爆头时头部额外剧烈后仰并左右晃动
                this.headXRot = 0.50f * decay * swing;
                this.headZRot = 0.22f * decay * (float) Math.sin(hitAge * 1.6);
            } else {
                this.headXRot = 0.12f * decay * swing;
                this.headZRot = 0.0f;
            }
        } else {
            this.upperXRot = 0.0f;
            this.upperZRot = 0.0f;
            this.headXRot = 0.0f;
            this.headZRot = 0.0f;
        }

        BedrockModel geo = getOrRefreshAnimatedModel();
        if (geo != null) {
            BedrockBone upper = geo.getBone("upper_body");
            if (upper != null) {
                upper.rotation.identity().rotateZYX(this.upperZRot, 0.0F, -this.upperXRot);
            }
            BedrockBone head = geo.getBone("head");
            if (head != null) {
                head.rotation.identity().rotateZYX(this.headZRot, 0.0F, -this.headXRot);
            }
        }
    }

    @Override
    public void renderToBuffer(PoseStack poseStack, VertexConsumer buffer, int packedLight, int packedOverlay,
                               float red, float green, float blue, float alpha) {
        BedrockModel geo = getOrRefreshAnimatedModel();
        if (geo == null) {
            return;
        }
        poseStack.pushPose();
        // 抵消 LivingEntityRenderer 默认的 (-1, -1, 1) 与 Y=-1.501 实体翻转，还原到正立 Bedrock 坐标系
        poseStack.translate(0.0F, 1.501F, 0.0F);
        poseStack.scale(-1.0F, -1.0F, 1.0F);
        geo.renderToBuffer(poseStack, buffer, packedLight, packedOverlay, red, green, blue, alpha);
        poseStack.popPose();
    }

    @Nullable
    private BedrockModel getOrRefreshAnimatedModel() {
        BedrockModel currentShared = BedrockModelManager.INSTANCE.getSharedModel(this.activeModelKey);
        if (currentShared == null) {
            return null;
        }
        if (animatedGeoModel == null || lastSharedRef != currentShared || !this.activeModelKey.equals(this.lastModelKey)) {
            lastSharedRef = currentShared;
            this.lastModelKey = this.activeModelKey;
            animatedGeoModel = BedrockModelManager.INSTANCE.createFreshModel(this.activeModelKey);
        }
        return animatedGeoModel;
    }
}
