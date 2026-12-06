package com.taczbastion.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.taczbastion.TaczBastionMod;
import com.taczbastion.item.FlagPatchItem;
import com.taczbastion.item.PlateCarrierStorage;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.Map;

/**
 * 在防弹衣胸前预留的 chest_flag_patch 魔术贴位置动态渲染已装配的国旗/士气章贴片。
 */
public final class FlagPatchRenderer {
    private static final float DEFAULT_HALF_W_PX = 1.20F;
    private static final float DEFAULT_HALF_H_PX = 0.80F;
    /** 国旗贴章 32x32 贴图内实际不透明图案区域 (4..28, 8..24)，严格 3:2 比例。 */
    public static final float PATCH_U0 = 4.0F / 32.0F;
    public static final float PATCH_U1 = 28.0F / 32.0F;
    public static final float PATCH_V0 = 8.0F / 32.0F;
    public static final float PATCH_V1 = 24.0F / 32.0F;

    // {centerY_px, baseFrontZ_px, hasFrontPouchesParent (1.0=随前插板鼓包前移0.6px, 0.0=固定)}
    private static final Map<String, float[]> PATCH_ANCHORS = Map.ofEntries(
            Map.entry("body_armor_6b45", new float[]{8.28F, -3.62F, 1.0F}),
            Map.entry("jpc_2_0", new float[]{8.86F, -2.98F, 1.0F}),
            Map.entry("ciras_maritime", new float[]{8.66F, -3.10F, 1.0F}),
            Map.entry("crye_avs", new float[]{8.66F, -3.08F, 1.0F}),
            Map.entry("crye_cpc", new float[]{8.66F, -3.12F, 1.0F}),
            Map.entry("eagle_mbav", new float[]{8.66F, -3.08F, 1.0F}),
            Map.entry("ferro_fcpc_v5", new float[]{8.76F, -3.00F, 1.0F}),
            Map.entry("firstspear_strandhogg", new float[]{8.76F, -3.04F, 1.0F}),
            Map.entry("iba_otv", new float[]{8.46F, -3.39F, 1.0F}),
            Map.entry("iotv_gen4", new float[]{8.56F, -3.52F, 1.0F}),
            Map.entry("kdh_spcs", new float[]{8.66F, -3.06F, 1.0F}),
            Map.entry("lbt_6094", new float[]{8.66F, -3.19F, 1.0F}),
            Map.entry("m1955_flak_vest", new float[]{8.26F, -2.96F, 0.0F}),
            Map.entry("m69_flak_vest", new float[]{8.26F, -3.20F, 1.0F}),
            Map.entry("msv_vest", new float[]{8.66F, -3.29F, 1.0F}),
            Map.entry("pasgt_vest", new float[]{8.26F, -3.26F, 1.0F}),
            Map.entry("rba_vest", new float[]{8.46F, -2.94F, 0.0F}),
            Map.entry("spiritus_lv119", new float[]{8.76F, -2.98F, 1.0F}),
            Map.entry("usmc_imtv", new float[]{8.56F, -3.20F, 1.0F}),
            Map.entry("usmc_pc_gen3", new float[]{8.66F, -3.02F, 1.0F}),
            Map.entry("usmc_spc", new float[]{8.66F, -3.04F, 1.0F}),
            Map.entry("vest_6b2", new float[]{8.86F, -3.03F, 0.0F}),
            Map.entry("vest_6b3", new float[]{8.96F, -3.08F, 1.0F}),
            Map.entry("vest_6b5", new float[]{9.06F, -3.13F, 1.0F}),
            Map.entry("vest_6b12", new float[]{8.86F, -3.16F, 1.0F}),
            Map.entry("vest_6b13", new float[]{8.96F, -3.23F, 1.0F}),
            Map.entry("vest_6b23_1", new float[]{8.96F, -3.20F, 1.0F}),
            Map.entry("vest_kora_kulon", new float[]{9.06F, -3.06F, 1.0F}),
            Map.entry("vest_6b46", new float[]{9.26F, -3.00F, 1.0F}),
            Map.entry("vest_ana_m2", new float[]{9.26F, -3.02F, 1.0F}),
            Map.entry("vest_wartech_tv110", new float[]{9.26F, -3.04F, 1.0F}),
            Map.entry("vest_ars_arma_a18", new float[]{9.16F, -3.12F, 1.0F}),
            Map.entry("vest_sso_pantsir", new float[]{9.16F, -3.12F, 1.0F}),
            Map.entry("vest_modul_monolit", new float[]{9.16F, -3.10F, 1.0F}),
            Map.entry("vest_6b33", new float[]{9.06F, -3.20F, 1.0F}),
            Map.entry("vest_korund_vm", new float[]{9.16F, -3.22F, 1.0F}),
            Map.entry("vest_6b43", new float[]{9.06F, -3.28F, 1.0F}),
            Map.entry("vest_fort_defender_2", new float[]{9.16F, -3.24F, 1.0F}),
            Map.entry("vest_fort_redut_m", new float[]{9.16F, -3.28F, 1.0F}),
            Map.entry("vest_fort_gladiator", new float[]{9.16F, -3.30F, 1.0F}),
            Map.entry("vest_cn_tf95_79", new float[]{8.40F, -3.06F, 0.0F}),
            Map.entry("vest_cn_89", new float[]{8.60F, -3.08F, 0.0F}),
            Map.entry("vest_cn_94", new float[]{8.60F, -3.12F, 1.0F}),
            Map.entry("vest_cn_04b", new float[]{8.50F, -3.10F, 1.0F}),
            Map.entry("vest_cn_06", new float[]{8.70F, -3.24F, 1.0F}),
            Map.entry("vest_cn_06_pap", new float[]{8.70F, -3.16F, 1.0F}),
            Map.entry("vest_cn_ga_08", new float[]{8.70F, -3.06F, 1.0F}),
            Map.entry("vest_cn_12_pap", new float[]{8.80F, -3.14F, 1.0F}),
            Map.entry("vest_cn_15_pap", new float[]{8.80F, -3.22F, 1.0F}),
            Map.entry("vest_cn_15_sof", new float[]{9.00F, -3.02F, 1.0F}),
            Map.entry("vest_cn_17_swat", new float[]{8.80F, -3.24F, 1.0F}),
            Map.entry("vest_cn_norinco_lpc", new float[]{9.00F, -3.00F, 1.0F}),
            Map.entry("vest_cn_norinco_hpc", new float[]{8.80F, -3.24F, 1.0F}),
            Map.entry("vest_cn_19_light", new float[]{9.00F, -3.00F, 1.0F}),
            Map.entry("vest_cn_21_std", new float[]{8.90F, -3.12F, 1.0F}),
            Map.entry("vest_cn_21_arid", new float[]{8.90F, -3.12F, 1.0F}),
            Map.entry("vest_cn_21_heavy", new float[]{8.80F, -3.24F, 1.0F}),
            Map.entry("vest_cn_21_sof", new float[]{9.00F, -3.02F, 1.0F}),
            Map.entry("vest_cn_21_pap", new float[]{8.80F, -3.20F, 1.0F}),
            Map.entry("vest_cn_24_nextgen", new float[]{8.90F, -3.26F, 1.0F})
    );

    private FlagPatchRenderer() {
    }

    public static float[] getAnchorPx(String modelKey, boolean hasFrontPlate) {
        float[] anchor = PATCH_ANCHORS.get(modelKey);
        if (anchor == null) {
            return null;
        }
        float zPx = anchor[1] - (hasFrontPlate && anchor[2] > 0.5F ? 0.60F : 0.0F);
        return new float[]{0.0F, anchor[0], zPx};
    }

    public static void renderChestFlagPatch(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int overlayCoords,
            String modelKey,
            ItemStack carrierStack,
            boolean hasFrontPlate
    ) {
        ItemStack patchStack = PlateCarrierStorage.getFlagPatch(carrierStack);
        if (!(patchStack.getItem() instanceof FlagPatchItem flagItem)) {
            return;
        }
        renderChestFlagPatchByKey(
                poseStack, bufferSource, packedLight, overlayCoords,
                modelKey, flagItem.getFlagKey(), hasFrontPlate
        );
    }

    public static void renderChestFlagPatchByKey(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int overlayCoords,
            String modelKey,
            String flagKey,
            boolean hasFrontPlate
    ) {
        if (flagKey == null || flagKey.isEmpty()) {
            return;
        }
        float[] posPx = getAnchorPx(modelKey, hasFrontPlate);
        if (posPx == null) {
            return;
        }

        renderPatchAtAnchor(poseStack, bufferSource, packedLight, overlayCoords, flagKey, posPx,
                DEFAULT_HALF_W_PX, DEFAULT_HALF_H_PX);
    }

    /** 渲染支持胸前魔术贴章的现代战术弹挂徽章（按各型号魔术贴实际尺寸严格 3:2 贴合，不悬浮、不超出顶缘）。 */
    public static void renderChestRigFlagPatch(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int overlayCoords,
            String modelKey,
            ItemStack rigStack
    ) {
        com.taczbastion.item.ChestRigSpec spec = com.taczbastion.item.ChestRigSpec.of(modelKey);
        if (spec == null || !spec.supportsFlagPatch() || spec.patchAnchorPx() == null) {
            return;
        }
        ItemStack patchStack = PlateCarrierStorage.getFlagPatch(rigStack);
        if (!(patchStack.getItem() instanceof FlagPatchItem flagItem)) {
            return;
        }
        float[] anchor = spec.patchAnchorPx();
        float halfHPx = anchor.length >= 4 ? anchor[3] : 0.48F;
        float halfWPx = halfHPx * 1.5F;
        renderPatchAtAnchor(poseStack, bufferSource, packedLight, overlayCoords, flagItem.getFlagKey(),
                anchor, halfWPx, halfHPx);
    }

    private static void renderPatchAtAnchor(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int overlayCoords,
            String flagKey,
            float[] posPx,
            float halfWPx,
            float halfHPx
    ) {
        ResourceLocation tex = ResourceLocation.fromNamespaceAndPath(
                TaczBastionMod.MODID,
                "textures/item/flag_patch_" + flagKey + ".png"
        );
        VertexConsumer consumer = bufferSource.getBuffer(RenderType.entityCutoutNoCull(tex));
        float halfW = halfWPx / 16.0F;
        float halfH = halfHPx / 16.0F;

        poseStack.pushPose();
        poseStack.translate(posPx[0] / 16.0F, posPx[1] / 16.0F, posPx[2] / 16.0F);
        Matrix4f pose = poseStack.last().pose();
        Matrix3f normal = poseStack.last().normal();

        consumer.vertex(pose, -halfW, -halfH, 0.0F).color(255, 255, 255, 255).uv(PATCH_U0, PATCH_V1)
                .overlayCoords(overlayCoords).uv2(packedLight).normal(normal, 0.0F, 0.0F, -1.0F).endVertex();
        consumer.vertex(pose, halfW, -halfH, 0.0F).color(255, 255, 255, 255).uv(PATCH_U1, PATCH_V1)
                .overlayCoords(overlayCoords).uv2(packedLight).normal(normal, 0.0F, 0.0F, -1.0F).endVertex();
        consumer.vertex(pose, halfW, halfH, 0.0F).color(255, 255, 255, 255).uv(PATCH_U1, PATCH_V0)
                .overlayCoords(overlayCoords).uv2(packedLight).normal(normal, 0.0F, 0.0F, -1.0F).endVertex();
        consumer.vertex(pose, -halfW, halfH, 0.0F).color(255, 255, 255, 255).uv(PATCH_U0, PATCH_V0)
                .overlayCoords(overlayCoords).uv2(packedLight).normal(normal, 0.0F, 0.0F, -1.0F).endVertex();

        poseStack.popPose();
    }
}
