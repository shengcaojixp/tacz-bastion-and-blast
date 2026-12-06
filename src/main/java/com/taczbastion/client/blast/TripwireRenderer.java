package com.taczbastion.client.blast;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockBone;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.taczbastion.blast.TripwireEntity;
import com.taczbastion.client.NvgClientHandler;
import com.taczbastion.client.model.BedrockModelManager;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * 绊发诡雷（多节点锚桩与拐角导环 + 紧绷细钢丝 + 挂载 3D 手雷本体）渲染器。
 */
public class TripwireRenderer extends EntityRenderer<TripwireEntity> {
    private static final String KIT_MODEL_KEY = "tool_tripwire_kit";

    public TripwireRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.0F;
    }

    @Override
    public ResourceLocation getTextureLocation(TripwireEntity entity) {
        return BedrockModelManager.INSTANCE.getTexture(KIT_MODEL_KEY);
    }

    private static void applyStakeOrientation(PoseStack poseStack, Direction face, float yawDeg) {
        switch (face) {
            case UP -> poseStack.mulPose(Axis.YP.rotationDegrees(yawDeg));
            case DOWN -> {
                poseStack.mulPose(Axis.YP.rotationDegrees(yawDeg));
                poseStack.mulPose(Axis.XP.rotationDegrees(180.0F));
            }
            case SOUTH -> poseStack.mulPose(Axis.XP.rotationDegrees(90.0F));
            case NORTH -> poseStack.mulPose(Axis.XP.rotationDegrees(-90.0F));
            case EAST -> poseStack.mulPose(Axis.ZP.rotationDegrees(-90.0F));
            case WEST -> poseStack.mulPose(Axis.ZP.rotationDegrees(90.0F));
        }
    }

    @Override
    public void render(
            TripwireEntity entity,
            float entityYaw,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight
    ) {
        List<TripwireEntity.Node> nodes = entity.getNodes();
        List<Vec3> wirePts = entity.getWirePoints();
        int n = nodes.size();
        if (n == 0) {
            return;
        }
        Vec3 origin = entity.position();

        float baseYawDeg = 0.0F;
        if (wirePts.size() >= 2) {
            Vec3 seg0 = wirePts.get(1).subtract(wirePts.get(0));
            baseYawDeg = (float) (Mth.atan2(seg0.x, seg0.z) * Mth.RAD_TO_DEG);
        }

        BedrockModel kitModel = BedrockModelManager.INSTANCE.getSharedModel(KIT_MODEL_KEY);
        if (kitModel != null) {
            ResourceLocation kitTex = BedrockModelManager.INSTANCE.getTexture(KIT_MODEL_KEY);
            BedrockBone spoolBone = kitModel.getBone("spool");
            boolean prevSpool = spoolBone == null || spoolBone.visible;
            if (spoolBone != null) {
                spoolBone.visible = false;
            }
            try {
                boolean skipFirst = entity.isAttachAToMine();
                boolean skipLast = entity.hasBoundExplosive() && !skipFirst;
                for (int i = 0; i < n; i++) {
                    if ((i == 0 && skipFirst) || (i == n - 1 && skipLast && n >= 2)) {
                        continue;
                    }
                    TripwireEntity.Node node = nodes.get(i);
                    Vec3 rel = node.anchorPos().subtract(origin);
                    float localYaw = baseYawDeg;
                    if (i + 1 < wirePts.size()) {
                        Vec3 d = wirePts.get(i + 1).subtract(wirePts.get(i));
                        localYaw = (float) (Mth.atan2(d.x, d.z) * Mth.RAD_TO_DEG);
                    } else if (i - 1 >= 0 && i < wirePts.size()) {
                        Vec3 d = wirePts.get(i).subtract(wirePts.get(i - 1));
                        localYaw = (float) (Mth.atan2(d.x, d.z) * Mth.RAD_TO_DEG) + 180.0F;
                    }

                    poseStack.pushPose();
                    poseStack.translate(rel.x, rel.y, rel.z);
                    applyStakeOrientation(poseStack, node.face(), localYaw);
                    if (i > 0 && i < n - 1) {
                        poseStack.scale(0.84F, 1.0F, 0.84F);
                    }
                    kitModel.renderToBuffer(
                            poseStack,
                            bufferSource.getBuffer(RenderType.entityCutoutNoCull(kitTex)),
                            packedLight,
                            OverlayTexture.NO_OVERLAY
                    );
                    poseStack.popPose();
                }
            } finally {
                if (spoolBone != null) {
                    spoolBone.visible = prevSpool;
                }
            }
        }

        // 挂载的实体手雷（紧贴首端挂线点旁显示具体型号，便于敌我战术识别）
        if (entity.hasGrenade() && !wirePts.isEmpty()) {
            String grenadeId = entity.getGrenadeId();
            BedrockModel grenadeModel = BedrockModelManager.INSTANCE.getSharedModel(grenadeId);
            if (grenadeModel != null) {
                ResourceLocation gTex = BedrockModelManager.INSTANCE.getTexture(grenadeId);
                RenderType rt = "grenade_ru_molotov".equals(grenadeId)
                        ? RenderType.entityTranslucent(gTex)
                        : RenderType.entityCutoutNoCull(gTex);
                Vec3 gAnchor = wirePts.get(0).subtract(origin);
                poseStack.pushPose();
                poseStack.translate(gAnchor.x, gAnchor.y - 0.05F, gAnchor.z);
                poseStack.mulPose(Axis.YP.rotationDegrees(baseYawDeg + 25.0F));
                poseStack.translate(0.10F, 0.0F, 0.0F);
                poseStack.scale(0.95F, 0.95F, 0.95F);
                grenadeModel.renderToBuffer(poseStack, bufferSource.getBuffer(rt), packedLight, OverlayTexture.NO_OVERLAY);
                poseStack.popPose();
            }
        }

        // 逐段绘制绊线金属丝（普通视距下细窄暗橄榄钢色，开启夜视仪后微增亮反光）
        if (wirePts.size() >= 2) {
            boolean nvgOn = NvgClientHandler.isFirstPersonNvgActive();
            VertexConsumer vc = bufferSource.getBuffer(ExplosiveRenderTypes.TRANSLUCENT_QUADS);
            for (int i = 0; i + 1 < wirePts.size(); i++) {
                Vec3 start = wirePts.get(i).subtract(origin);
                Vec3 end = wirePts.get(i + 1).subtract(origin);
                if (nvgOn) {
                    ExplosiveRenderTypes.drawBeamQuad(poseStack, vc, start, end, 0.0045F, 175, 225, 180, 225);
                } else {
                    ExplosiveRenderTypes.drawBeamQuad(poseStack, vc, start, end, 0.0035F, 90, 102, 86, 205);
                }
            }
        }
    }
}
