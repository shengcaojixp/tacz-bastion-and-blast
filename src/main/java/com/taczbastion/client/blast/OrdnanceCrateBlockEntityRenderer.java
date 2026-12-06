package com.taczbastion.client.blast;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockBone;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.taczbastion.blast.GrenadeItem;
import com.taczbastion.blast.OrdnanceCrateBlock;
import com.taczbastion.blast.OrdnanceCrateBlockEntity;
import com.taczbastion.blast.OrdnanceItem;
import com.taczbastion.blast.TripwireKitItem;
import com.taczbastion.client.model.BedrockModelManager;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 军用投掷物补给箱动态方块实体渲染器：
 * - 渲染 Bedrock 实体箱体并同步箱盖开合曲线动画（ChestLidController）；
 * - 开盖状态下在泡沫分格中按 GUI 槽位 1:1 实时渲染对应型号的 3D 手雷模型。
 */
public class OrdnanceCrateBlockEntityRenderer implements BlockEntityRenderer<OrdnanceCrateBlockEntity> {
    public OrdnanceCrateBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(
            OrdnanceCrateBlockEntity be,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int packedOverlay
    ) {
        OrdnanceCrateBlock.Tier tier = be.getTier();
        String modelKey = (tier == OrdnanceCrateBlock.Tier.DIAMOND)
                ? "ordnance_crate_diamond"
                : "ordnance_crate_iron";
        BedrockModel model = BedrockModelManager.INSTANCE.getSharedModel(modelKey);
        if (model == null) {
            return;
        }
        ResourceLocation texture = BedrockModelManager.INSTANCE.getTexture(modelKey);

        poseStack.pushPose();
        poseStack.translate(0.5F, 0.0F, 0.5F);
        BlockState state = be.getBlockState();
        Direction facing = state.hasProperty(OrdnanceCrateBlock.FACING)
                ? state.getValue(OrdnanceCrateBlock.FACING)
                : Direction.NORTH;
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - facing.toYRot()));

        float openness = be.getOpenNess(partialTick);
        float inv = 1.0F - openness;
        float eased = 1.0F - inv * inv * inv;

        BedrockBone lidBone = model.getBone("crate_lid");
        if (lidBone != null) {
            if (eased > 0.0001F) {
                lidBone.rotation.identity().rotateX(eased * (float) Math.toRadians(102.0F));
            } else {
                lidBone.rotation.identity();
            }
        }

        try {
            model.renderToBuffer(
                    poseStack,
                    bufferSource.getBuffer(RenderType.entityCutoutNoCull(texture)),
                    packedLight,
                    packedOverlay
            );
        } finally {
            if (lidBone != null) {
                lidBone.rotation.identity();
            }
        }

        if (eased > 0.004F) {
            renderInteriorGrenades(be, tier, poseStack, bufferSource, packedLight, packedOverlay);
        }

        poseStack.popPose();
    }

    private static void renderInteriorGrenades(
            OrdnanceCrateBlockEntity be,
            OrdnanceCrateBlock.Tier tier,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int packedOverlay
    ) {
        int slotCount = be.getSlotCount();
        int cols = tier.columns();
        boolean isDiamond = (tier == OrdnanceCrateBlock.Tier.DIAMOND);

        for (int slot = 0; slot < slotCount; slot++) {
            int count = be.getCount(slot);
            if (count <= 0) {
                continue;
            }
            ItemStack proto = be.getPrototype(slot);
            String gKey = null;
            if (proto.getItem() instanceof GrenadeItem gi) {
                gKey = gi.getSpec().id();
            } else if (proto.getItem() instanceof OrdnanceItem oi) {
                gKey = oi.getSpec().id();
            } else if (proto.getItem() instanceof TripwireKitItem) {
                gKey = "tool_tripwire_kit";
            }
            if (gKey == null) {
                continue;
            }
            BedrockModel gModel = BedrockModelManager.INSTANCE.getSharedModel(gKey);
            if (gModel == null) {
                continue;
            }
            ResourceLocation gTex = BedrockModelManager.INSTANCE.getTexture(gKey);

            int col = slot % cols;
            int row = slot / cols;
            float px = isDiamond ? (6.0F - col * 1.5F) / 16.0F : (5.0F - col * 2.0F) / 16.0F;
            float py = isDiamond ? 2.3F / 16.0F : 2.2F / 16.0F;
            float pz = isDiamond ? (3.4F - row * 3.4F) / 16.0F : (3.0F - row * 3.0F) / 16.0F;
            float scale = resolveInteriorScale(gKey, isDiamond);

            poseStack.pushPose();
            poseStack.translate(px, py, pz);
            poseStack.mulPose(Axis.YP.rotationDegrees(((slot * 37) % 25) - 12));
            poseStack.scale(scale, scale, scale);
            RenderType gRt = "grenade_ru_molotov".equals(gKey)
                    ? RenderType.entityTranslucent(gTex)
                    : RenderType.entityCutoutNoCull(gTex);
            gModel.renderToBuffer(poseStack, bufferSource.getBuffer(gRt), packedLight, packedOverlay);
            poseStack.popPose();
        }
    }

    private static float resolveInteriorScale(String modelKey, boolean isDiamond) {
        if ("grenade_cn_type67".equals(modelKey)) {
            return isDiamond ? 0.44F : 0.50F;
        }
        if ("grenade_cn_type77_1".equals(modelKey) || "grenade_ru_molotov".equals(modelKey)) {
            return isDiamond ? 0.46F : 0.55F;
        }
        return isDiamond ? 0.48F : 0.62F;
    }
}
