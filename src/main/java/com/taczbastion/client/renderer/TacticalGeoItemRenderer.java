package com.taczbastion.client.renderer;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockBone;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockCube;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.taczbastion.blast.BlastItems;
import com.taczbastion.blast.DefusePliersItem;
import com.taczbastion.blast.DetonatorItem;
import com.taczbastion.blast.EntrenchingShovelItem;
import com.taczbastion.blast.GrenadeItem;
import com.taczbastion.blast.OrdnanceCrateBlockItem;
import com.taczbastion.client.model.ArmorModelPoseHelper;
import com.taczbastion.client.model.BedrockModelManager;
import com.taczbastion.item.BallisticPlateItem;
import com.taczbastion.item.ChestRigItem;
import com.taczbastion.item.HelmetModuleItem;
import com.taczbastion.item.ModularArmorPieceItem;
import com.taczbastion.item.PlateCarrierItem;
import com.taczbastion.item.TacticalHelmetItem;
import com.taczbastion.registry.ModItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 统一 3D 物品渲染器（类似 TACZ 枪械渲染机制）：
 * 让头盔、防弹衣、弹挂、防弹插板、靶子人偶在物品栏（GUI）、第一人称手持、第三人称手持、掉落物和展示框中均以精细 3D 模型渲染。
 */
public final class TacticalGeoItemRenderer extends BlockEntityWithoutLevelRenderer {
    private static TacticalGeoItemRenderer instance;

    private record ItemRenderSpec(
            String modelKey,
            float centerXPx,
            float centerYPx,
            float centerZPx,
            float guiScale,
            float firstPersonScale,
            float thirdPersonScale,
            float groundScale
    ) {
        private ItemRenderSpec(
                String modelKey,
                float centerYPx,
                float guiScale,
                float firstPersonScale,
                float thirdPersonScale,
                float groundScale
        ) {
            this(modelKey, 0.0F, centerYPx, 0.0F, guiScale, firstPersonScale, thirdPersonScale, groundScale);
        }
    }

    private record TabletopBounds(float minY, float maxY, float width, float height, float depth) {
        float horizSpan() {
            return Math.max(width, depth);
        }

        float maxSpan() {
            return Math.max(height, horizSpan());
        }
    }

    private static volatile Map<Item, ItemRenderSpec> specs;
    private static final Map<Item, ItemRenderSpec> AUTO_SPEC_CACHE = new ConcurrentHashMap<>();
    private static final Map<Item, TabletopBounds> TABLETOP_BOUNDS_CACHE = new ConcurrentHashMap<>();
    private static float lastTabletopAnchorHeight = 0.16F;

    private TacticalGeoItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(),
                Minecraft.getInstance().getEntityModels());
    }

    public static float getLastTabletopAnchorHeight() {
        return lastTabletopAnchorHeight;
    }

    public static TacticalGeoItemRenderer getInstance() {
        if (instance == null) {
            instance = new TacticalGeoItemRenderer();
        }
        return instance;
    }

    private static Map<Item, ItemRenderSpec> getSpecs() {
        if (specs == null) {
            specs = Map.ofEntries(
                    Map.entry(ModItems.HELMET_M1.get(),
                            new ItemRenderSpec("helmet_m1", 4.6f, 1.15f, 0.90f, 0.84f, 1.05f)),
                    Map.entry(ModItems.HELMET_PASGT.get(),
                            new ItemRenderSpec("helmet_pasgt", 4.5f, 1.12f, 0.88f, 0.82f, 1.02f)),
                    Map.entry(ModItems.HELMET_CVC_DH132.get(),
                            new ItemRenderSpec("helmet_cvc_dh132", 4.5f, 1.10f, 0.86f, 0.80f, 1.00f)),
                    Map.entry(ModItems.HELMET_MICH_2000.get(),
                            new ItemRenderSpec("helmet_mich_2000", 4.5f, 1.15f, 0.90f, 0.84f, 1.05f)),
                    Map.entry(ModItems.HELMET_MICH_2001.get(),
                            new ItemRenderSpec("helmet_mich_2001", 4.6f, 1.16f, 0.91f, 0.84f, 1.05f)),
                    Map.entry(ModItems.HELMET_USMC_ECH.get(),
                            new ItemRenderSpec("helmet_usmc_ech", 4.5f, 1.14f, 0.89f, 0.83f, 1.04f)),
                    Map.entry(ModItems.OPS_CORE_FAST_MT.get(),
                            new ItemRenderSpec("ops_core_fast_mt", 4.5f, 1.18f, 0.92f, 0.84f, 1.05f)),
                    Map.entry(ModItems.HELMET_FAST_SF.get(),
                            new ItemRenderSpec("helmet_fast_sf", 4.6f, 1.18f, 0.92f, 0.84f, 1.05f)),
                    Map.entry(ModItems.HELMET_AIRFRAME.get(),
                            new ItemRenderSpec("helmet_airframe", 4.6f, 1.16f, 0.91f, 0.84f, 1.05f)),
                    Map.entry(ModItems.HELMET_EXFIL.get(),
                            new ItemRenderSpec("helmet_exfil", 4.6f, 1.16f, 0.91f, 0.84f, 1.05f)),
                    Map.entry(ModItems.HELMET_MTEK_FLUX.get(),
                            new ItemRenderSpec("helmet_mtek_flux", 4.6f, 1.16f, 0.91f, 0.84f, 1.05f)),
                    Map.entry(ModItems.HELMET_IHPS.get(),
                            new ItemRenderSpec("helmet_ihps", 4.5f, 1.14f, 0.89f, 0.83f, 1.04f)),
                    Map.entry(ModItems.HELMET_SSH68.get(),
                            new ItemRenderSpec("helmet_ssh68", 4.5f, 1.14f, 0.89f, 0.83f, 1.04f)),
                    Map.entry(ModItems.HELMET_6B7_1M.get(),
                            new ItemRenderSpec("helmet_6b7_1m", 4.5f, 1.14f, 0.89f, 0.83f, 1.04f)),
                    Map.entry(ModItems.HELMET_ZSH1_2M.get(),
                            new ItemRenderSpec("helmet_zsh1_2m", 4.3f, 1.08f, 0.85f, 0.80f, 1.00f)),
                    Map.entry(ModItems.HELMET_K6_3.get(),
                            new ItemRenderSpec("helmet_k6_3", 4.3f, 1.08f, 0.85f, 0.80f, 1.00f)),
                    Map.entry(ModItems.HELMET_ALTYN.get(),
                            new ItemRenderSpec("helmet_altyn", 4.3f, 1.06f, 0.84f, 0.79f, 0.99f)),
                    Map.entry(ModItems.HELMET_MASKA_1SH.get(),
                            new ItemRenderSpec("helmet_maska_1sh", 4.3f, 1.08f, 0.85f, 0.80f, 1.00f)),
                    Map.entry(ModItems.HELMET_RYST.get(),
                            new ItemRenderSpec("helmet_ryst", 4.3f, 1.06f, 0.84f, 0.79f, 0.99f)),
                    Map.entry(ModItems.HELMET_VULKAN5.get(),
                            new ItemRenderSpec("helmet_vulkan5", 4.2f, 1.04f, 0.83f, 0.78f, 0.98f)),
                    Map.entry(ModItems.HELMET_6B27.get(),
                            new ItemRenderSpec("helmet_6b27", 4.5f, 1.14f, 0.89f, 0.83f, 1.04f)),
                    Map.entry(ModItems.HELMET_6B47.get(),
                            new ItemRenderSpec("helmet_6b47", 4.5f, 1.14f, 0.89f, 0.83f, 1.04f)),
                    Map.entry(ModItems.HELMET_LSHZ1_PLUS.get(),
                            new ItemRenderSpec("helmet_lshz1_plus", 4.6f, 1.18f, 0.92f, 0.84f, 1.05f)),
                    Map.entry(ModItems.HELMET_TOR_L.get(),
                            new ItemRenderSpec("helmet_tor_l", 4.6f, 1.16f, 0.91f, 0.84f, 1.05f)),
                    Map.entry(ModItems.HELMET_GK80.get(),
                            new ItemRenderSpec("helmet_gk80", 4.5f, 1.14f, 0.89f, 0.83f, 1.04f)),
                    Map.entry(ModItems.HELMET_QGF02.get(),
                            new ItemRenderSpec("helmet_qgf02", 4.5f, 1.14f, 0.89f, 0.83f, 1.04f)),
                    Map.entry(ModItems.HELMET_QGF03.get(),
                            new ItemRenderSpec("helmet_qgf03", 4.5f, 1.14f, 0.89f, 0.83f, 1.04f)),
                    Map.entry(ModItems.HELMET_QGF11.get(),
                            new ItemRenderSpec("helmet_qgf11", 4.5f, 1.16f, 0.91f, 0.84f, 1.05f)),
                    Map.entry(ModItems.HELMET_WJ03_RIOT.get(),
                            new ItemRenderSpec("helmet_wj03_riot", 4.3f, 1.08f, 0.85f, 0.80f, 1.00f)),
                    Map.entry(ModItems.HELMET_PAP_HEAVY_ASSAULT.get(),
                            new ItemRenderSpec("helmet_pap_heavy_assault", 4.3f, 1.08f, 0.85f, 0.80f, 1.00f)),
                    Map.entry(ModItems.HELMET_SWAT_17.get(),
                            new ItemRenderSpec("helmet_swat_17", 4.6f, 1.18f, 0.92f, 0.84f, 1.05f)),
                    Map.entry(ModItems.HELMET_15A_SPECOPS.get(),
                            new ItemRenderSpec("helmet_15a_specops", 4.6f, 1.18f, 0.92f, 0.84f, 1.05f)),
                    Map.entry(ModItems.HELMET_TYPE19_STARRY.get(),
                            new ItemRenderSpec("helmet_type19_starry", 4.5f, 1.16f, 0.91f, 0.84f, 1.05f)),
                    Map.entry(ModItems.HELMET_TYPE21_HIGHCUT.get(),
                            new ItemRenderSpec("helmet_type21_highcut", 4.6f, 1.16f, 0.91f, 0.84f, 1.05f)),
                    Map.entry(ModItems.HELMET_NORINCO_FAST_PE.get(),
                            new ItemRenderSpec("helmet_norinco_fast_pe", 4.6f, 1.18f, 0.92f, 0.84f, 1.05f)),
                    Map.entry(ModItems.HELMET_CN_NEXTGEN_HEAVY.get(),
                            new ItemRenderSpec("helmet_cn_nextgen_heavy", 4.2f, 1.04f, 0.83f, 0.78f, 0.98f)),
                    Map.entry(ModItems.GASMASK_US_M40.get(),
                            new ItemRenderSpec("gasmask_us_m40", 0.00f, 4.30f, -1.23f, 0.98f, 0.80f, 0.74f, 0.92f)),
                    Map.entry(ModItems.GASMASK_UK_S10.get(),
                            new ItemRenderSpec("gasmask_uk_s10", 0.00f, 4.30f, -1.26f, 0.98f, 0.80f, 0.74f, 0.92f)),
                    Map.entry(ModItems.GASMASK_RU_GP5.get(),
                            new ItemRenderSpec("gasmask_ru_gp5", 0.00f, 2.93f, -1.22f, 0.96f, 0.78f, 0.72f, 0.90f)),
                    Map.entry(ModItems.GASMASK_CN_MF11B.get(),
                            new ItemRenderSpec("gasmask_cn_mf11b", 0.00f, 4.30f, -1.23f, 0.98f, 0.80f, 0.74f, 0.92f)),
                    Map.entry(ModItems.M1955_FLAK_VEST.get(),
                            new ItemRenderSpec("m1955_flak_vest", 6.2f, 0.90f, 0.82f, 0.76f, 0.96f)),
                    Map.entry(ModItems.M69_FLAK_VEST.get(),
                            new ItemRenderSpec("m69_flak_vest", 6.2f, 0.92f, 0.82f, 0.76f, 0.96f)),
                    Map.entry(ModItems.KDH_SPCS.get(),
                            new ItemRenderSpec("kdh_spcs", 6.2f, 0.90f, 0.82f, 0.76f, 0.96f)),
                    Map.entry(ModItems.EAGLE_MBAV.get(),
                            new ItemRenderSpec("eagle_mbav", 6.2f, 0.88f, 0.82f, 0.76f, 0.95f)),
                    Map.entry(ModItems.FIRSTSPEAR_STRANDHOGG.get(),
                            new ItemRenderSpec("firstspear_strandhogg", 6.2f, 0.94f, 0.84f, 0.78f, 0.98f)),
                    Map.entry(ModItems.CRYE_CPC.get(),
                            new ItemRenderSpec("crye_cpc", 6.2f, 0.86f, 0.80f, 0.75f, 0.94f)),
                    Map.entry(ModItems.PASGT_VEST.get(),
                            new ItemRenderSpec("pasgt_vest", 6.2f, 0.90f, 0.82f, 0.76f, 0.96f)),
                    Map.entry(ModItems.RBA_VEST.get(),
                            new ItemRenderSpec("rba_vest", 6.2f, 0.90f, 0.82f, 0.76f, 0.96f)),
                    Map.entry(ModItems.IBA_OTV.get(),
                            new ItemRenderSpec("iba_otv", 6.2f, 0.86f, 0.80f, 0.75f, 0.94f)),
                    Map.entry(ModItems.CIRAS_MARITIME.get(),
                            new ItemRenderSpec("ciras_maritime", 6.2f, 0.86f, 0.80f, 0.75f, 0.94f)),
                    Map.entry(ModItems.USMC_SPC.get(),
                            new ItemRenderSpec("usmc_spc", 6.2f, 0.92f, 0.84f, 0.78f, 0.98f)),
                    Map.entry(ModItems.USMC_IMTV.get(),
                            new ItemRenderSpec("usmc_imtv", 6.2f, 0.82f, 0.78f, 0.74f, 0.92f)),
                    Map.entry(ModItems.USMC_PC_GEN3.get(),
                            new ItemRenderSpec("usmc_pc_gen3", 6.2f, 0.94f, 0.84f, 0.78f, 0.98f)),
                    Map.entry(ModItems.LBT_6094.get(),
                            new ItemRenderSpec("lbt_6094", 6.2f, 0.92f, 0.84f, 0.78f, 0.98f)),
                    Map.entry(ModItems.IOTV_GEN4.get(),
                            new ItemRenderSpec("iotv_gen4", 6.2f, 0.82f, 0.78f, 0.74f, 0.92f)),
                    Map.entry(ModItems.MSV_VEST.get(),
                            new ItemRenderSpec("msv_vest", 6.2f, 0.88f, 0.82f, 0.76f, 0.96f)),
                    Map.entry(ModItems.JPC_2_0.get(),
                            new ItemRenderSpec("jpc_2_0", 6.2f, 0.98f, 0.86f, 0.80f, 1.00f)),
                    Map.entry(ModItems.CRYE_AVS.get(),
                            new ItemRenderSpec("crye_avs", 6.2f, 0.92f, 0.84f, 0.78f, 0.98f)),
                    Map.entry(ModItems.FERRO_FCPC_V5.get(),
                            new ItemRenderSpec("ferro_fcpc_v5", 6.2f, 0.94f, 0.84f, 0.78f, 0.98f)),
                    Map.entry(ModItems.SPIRITUS_LV119.get(),
                            new ItemRenderSpec("spiritus_lv119", 6.2f, 0.96f, 0.86f, 0.80f, 1.00f)),
                    Map.entry(ModItems.BODY_ARMOR_6B45.get(),
                            new ItemRenderSpec("body_armor_6b45", 6.2f, 0.84f, 0.78f, 0.74f, 0.92f)),
                    Map.entry(ModItems.VEST_6B2.get(),
                            new ItemRenderSpec("vest_6b2", 6.2f, 0.88f, 0.80f, 0.74f, 0.92f)),
                    Map.entry(ModItems.VEST_6B3.get(),
                            new ItemRenderSpec("vest_6b3", 6.2f, 0.88f, 0.80f, 0.74f, 0.92f)),
                    Map.entry(ModItems.VEST_6B5.get(),
                            new ItemRenderSpec("vest_6b5", 6.2f, 0.88f, 0.80f, 0.74f, 0.92f)),
                    Map.entry(ModItems.VEST_6B12.get(),
                            new ItemRenderSpec("vest_6b12", 6.2f, 0.88f, 0.80f, 0.74f, 0.92f)),
                    Map.entry(ModItems.VEST_6B13.get(),
                            new ItemRenderSpec("vest_6b13", 6.2f, 0.88f, 0.80f, 0.74f, 0.92f)),
                    Map.entry(ModItems.VEST_6B23_1.get(),
                            new ItemRenderSpec("vest_6b23_1", 6.2f, 0.88f, 0.80f, 0.74f, 0.92f)),
                    Map.entry(ModItems.VEST_KORA_KULON.get(),
                            new ItemRenderSpec("vest_kora_kulon", 6.2f, 0.88f, 0.80f, 0.74f, 0.92f)),
                    Map.entry(ModItems.VEST_6B46.get(),
                            new ItemRenderSpec("vest_6b46", 6.2f, 0.94f, 0.84f, 0.78f, 0.98f)),
                    Map.entry(ModItems.VEST_ANA_M2.get(),
                            new ItemRenderSpec("vest_ana_m2", 6.2f, 0.94f, 0.84f, 0.78f, 0.98f)),
                    Map.entry(ModItems.VEST_WARTECH_TV110.get(),
                            new ItemRenderSpec("vest_wartech_tv110", 6.2f, 0.94f, 0.84f, 0.78f, 0.98f)),
                    Map.entry(ModItems.VEST_ARS_ARMA_A18.get(),
                            new ItemRenderSpec("vest_ars_arma_a18", 6.2f, 0.90f, 0.82f, 0.76f, 0.96f)),
                    Map.entry(ModItems.VEST_SSO_PANTSIR.get(),
                            new ItemRenderSpec("vest_sso_pantsir", 6.2f, 0.90f, 0.82f, 0.76f, 0.96f)),
                    Map.entry(ModItems.VEST_MODUL_MONOLIT.get(),
                            new ItemRenderSpec("vest_modul_monolit", 6.2f, 0.90f, 0.82f, 0.76f, 0.96f)),
                    Map.entry(ModItems.VEST_6B33.get(),
                            new ItemRenderSpec("vest_6b33", 6.2f, 0.88f, 0.80f, 0.74f, 0.94f)),
                    Map.entry(ModItems.VEST_KORUND_VM.get(),
                            new ItemRenderSpec("vest_korund_vm", 6.2f, 0.88f, 0.80f, 0.74f, 0.94f)),
                    Map.entry(ModItems.VEST_6B43.get(),
                            new ItemRenderSpec("vest_6b43", 6.2f, 0.84f, 0.78f, 0.74f, 0.92f)),
                    Map.entry(ModItems.VEST_FORT_DEFENDER_2.get(),
                            new ItemRenderSpec("vest_fort_defender_2", 6.2f, 0.84f, 0.78f, 0.74f, 0.92f)),
                    Map.entry(ModItems.VEST_FORT_REDUT_M.get(),
                            new ItemRenderSpec("vest_fort_redut_m", 6.2f, 0.84f, 0.78f, 0.74f, 0.92f)),
                    Map.entry(ModItems.VEST_FORT_GLADIATOR.get(),
                            new ItemRenderSpec("vest_fort_gladiator", 6.2f, 0.84f, 0.78f, 0.74f, 0.92f)),
                    Map.entry(ModItems.SHOULDER_MODULE_6B45.get(),
                            new ItemRenderSpec("shoulder_module_6b45", 4.6f, 1.28f, 0.92f, 0.84f, 1.05f)),
                    Map.entry(ModItems.GROIN_MODULE_6B45.get(),
                            new ItemRenderSpec("groin_module_6b45", 4.2f, 1.15f, 0.88f, 0.80f, 0.98f)),
                    Map.entry(ModItems.SHOULDER_MODULE_6B43.get(),
                            new ItemRenderSpec("shoulder_module_6b43", 4.6f, 1.28f, 0.92f, 0.84f, 1.05f)),
                    Map.entry(ModItems.GROIN_MODULE_6B43.get(),
                            new ItemRenderSpec("groin_module_6b43", 4.2f, 1.15f, 0.88f, 0.80f, 0.98f)),
                    Map.entry(ModItems.SHOULDER_MODULE_DEFENDER_2.get(),
                            new ItemRenderSpec("shoulder_module_defender_2", 4.6f, 1.28f, 0.92f, 0.84f, 1.05f)),
                    Map.entry(ModItems.GROIN_MODULE_DEFENDER_2.get(),
                            new ItemRenderSpec("groin_module_defender_2", 4.2f, 1.15f, 0.88f, 0.80f, 0.98f)),
                    Map.entry(ModItems.SHOULDER_MODULE_REDUT_M.get(),
                            new ItemRenderSpec("shoulder_module_redut_m", 4.6f, 1.28f, 0.92f, 0.84f, 1.05f)),
                    Map.entry(ModItems.GROIN_MODULE_REDUT_M.get(),
                            new ItemRenderSpec("groin_module_redut_m", 4.2f, 1.15f, 0.88f, 0.80f, 0.98f)),
                    Map.entry(ModItems.SHOULDER_MODULE_GLADIATOR.get(),
                            new ItemRenderSpec("shoulder_module_gladiator", 4.6f, 1.28f, 0.92f, 0.84f, 1.05f)),
                    Map.entry(ModItems.GROIN_MODULE_GLADIATOR.get(),
                            new ItemRenderSpec("groin_module_gladiator", 4.2f, 1.15f, 0.88f, 0.80f, 0.98f)),
                    Map.entry(ModItems.VEST_CN_TF95_79.get(),
                            new ItemRenderSpec("vest_cn_tf95_79", 6.2f, 0.95f, 0.88f, 0.78f, 1.00f)),
                    Map.entry(ModItems.VEST_CN_89.get(),
                            new ItemRenderSpec("vest_cn_89", 6.2f, 0.95f, 0.88f, 0.78f, 1.00f)),
                    Map.entry(ModItems.VEST_CN_94.get(),
                            new ItemRenderSpec("vest_cn_94", 6.2f, 0.95f, 0.88f, 0.78f, 1.00f)),
                    Map.entry(ModItems.VEST_CN_04B.get(),
                            new ItemRenderSpec("vest_cn_04b", 6.2f, 0.95f, 0.88f, 0.78f, 1.00f)),
                    Map.entry(ModItems.VEST_CN_06.get(),
                            new ItemRenderSpec("vest_cn_06", 6.2f, 0.88f, 0.82f, 0.74f, 0.94f)),
                    Map.entry(ModItems.VEST_CN_06_PAP.get(),
                            new ItemRenderSpec("vest_cn_06_pap", 6.2f, 0.92f, 0.86f, 0.76f, 0.98f)),
                    Map.entry(ModItems.VEST_CN_GA_08.get(),
                            new ItemRenderSpec("vest_cn_ga_08", 6.2f, 0.96f, 0.88f, 0.78f, 1.00f)),
                    Map.entry(ModItems.VEST_CN_12_PAP.get(),
                            new ItemRenderSpec("vest_cn_12_pap", 6.2f, 0.92f, 0.86f, 0.76f, 0.98f)),
                    Map.entry(ModItems.VEST_CN_15_PAP.get(),
                            new ItemRenderSpec("vest_cn_15_pap", 6.2f, 0.88f, 0.82f, 0.74f, 0.94f)),
                    Map.entry(ModItems.VEST_CN_15_SOF.get(),
                            new ItemRenderSpec("vest_cn_15_sof", 6.2f, 0.98f, 0.88f, 0.78f, 1.02f)),
                    Map.entry(ModItems.VEST_CN_17_SWAT.get(),
                            new ItemRenderSpec("vest_cn_17_swat", 6.2f, 0.88f, 0.82f, 0.74f, 0.94f)),
                    Map.entry(ModItems.VEST_CN_NORINCO_LPC.get(),
                            new ItemRenderSpec("vest_cn_norinco_lpc", 6.2f, 0.98f, 0.88f, 0.78f, 1.02f)),
                    Map.entry(ModItems.VEST_CN_NORINCO_HPC.get(),
                            new ItemRenderSpec("vest_cn_norinco_hpc", 6.2f, 0.88f, 0.82f, 0.74f, 0.94f)),
                    Map.entry(ModItems.VEST_CN_19_LIGHT.get(),
                            new ItemRenderSpec("vest_cn_19_light", 6.2f, 0.98f, 0.88f, 0.78f, 1.02f)),
                    Map.entry(ModItems.VEST_CN_21_STD.get(),
                            new ItemRenderSpec("vest_cn_21_std", 6.2f, 0.92f, 0.86f, 0.76f, 0.98f)),
                    Map.entry(ModItems.VEST_CN_21_ARID.get(),
                            new ItemRenderSpec("vest_cn_21_arid", 6.2f, 0.92f, 0.86f, 0.76f, 0.98f)),
                    Map.entry(ModItems.VEST_CN_21_HEAVY.get(),
                            new ItemRenderSpec("vest_cn_21_heavy", 6.2f, 0.88f, 0.82f, 0.74f, 0.94f)),
                    Map.entry(ModItems.VEST_CN_21_SOF.get(),
                            new ItemRenderSpec("vest_cn_21_sof", 6.2f, 0.98f, 0.88f, 0.78f, 1.02f)),
                    Map.entry(ModItems.VEST_CN_21_PAP.get(),
                            new ItemRenderSpec("vest_cn_21_pap", 6.2f, 0.88f, 0.82f, 0.74f, 0.94f)),
                    Map.entry(ModItems.VEST_CN_24_NEXTGEN.get(),
                            new ItemRenderSpec("vest_cn_24_nextgen", 6.2f, 0.88f, 0.82f, 0.74f, 0.94f)),
                    Map.entry(ModItems.SHOULDER_MODULE_CN_06.get(),
                            new ItemRenderSpec("shoulder_module_cn_06", 4.6f, 1.28f, 0.92f, 0.84f, 1.05f)),
                    Map.entry(ModItems.GROIN_MODULE_CN_06.get(),
                            new ItemRenderSpec("groin_module_cn_06", 4.2f, 1.15f, 0.88f, 0.80f, 0.98f)),
                    Map.entry(ModItems.SHOULDER_MODULE_CN_15.get(),
                            new ItemRenderSpec("shoulder_module_cn_15", 4.6f, 1.28f, 0.92f, 0.84f, 1.05f)),
                    Map.entry(ModItems.GROIN_MODULE_CN_15.get(),
                            new ItemRenderSpec("groin_module_cn_15", 4.2f, 1.15f, 0.88f, 0.80f, 0.98f)),
                    Map.entry(ModItems.SHOULDER_MODULE_CN_17_SWAT.get(),
                            new ItemRenderSpec("shoulder_module_cn_17_swat", 4.6f, 1.28f, 0.92f, 0.84f, 1.05f)),
                    Map.entry(ModItems.GROIN_MODULE_CN_17_SWAT.get(),
                            new ItemRenderSpec("groin_module_cn_17_swat", 4.2f, 1.15f, 0.88f, 0.80f, 0.98f)),
                    Map.entry(ModItems.SHOULDER_MODULE_CN_NORINCO_HPC.get(),
                            new ItemRenderSpec("shoulder_module_cn_norinco_hpc", 4.6f, 1.28f, 0.92f, 0.84f, 1.05f)),
                    Map.entry(ModItems.GROIN_MODULE_CN_NORINCO_HPC.get(),
                            new ItemRenderSpec("groin_module_cn_norinco_hpc", 4.2f, 1.15f, 0.88f, 0.80f, 0.98f)),
                    Map.entry(ModItems.SHOULDER_MODULE_CN_21.get(),
                            new ItemRenderSpec("shoulder_module_cn_21", 4.6f, 1.28f, 0.92f, 0.84f, 1.05f)),
                    Map.entry(ModItems.GROIN_MODULE_CN_21.get(),
                            new ItemRenderSpec("groin_module_cn_21", 4.2f, 1.15f, 0.88f, 0.80f, 0.98f)),
                    Map.entry(ModItems.SHOULDER_MODULE_CN_21_PAP.get(),
                            new ItemRenderSpec("shoulder_module_cn_21_pap", 4.6f, 1.28f, 0.92f, 0.84f, 1.05f)),
                    Map.entry(ModItems.GROIN_MODULE_CN_21_PAP.get(),
                            new ItemRenderSpec("groin_module_cn_21_pap", 4.2f, 1.15f, 0.88f, 0.80f, 0.98f)),
                    Map.entry(ModItems.SHOULDER_MODULE_CN_24.get(),
                            new ItemRenderSpec("shoulder_module_cn_24", 4.6f, 1.28f, 0.92f, 0.84f, 1.05f)),
                    Map.entry(ModItems.GROIN_MODULE_CN_24.get(),
                            new ItemRenderSpec("groin_module_cn_24", 4.2f, 1.15f, 0.88f, 0.80f, 0.98f)),
                    Map.entry(ModItems.HELMET_MOD_NVG_PVS14.get(),
                            new ItemRenderSpec("helmet_mod_nvg_pvs14", -0.8f, 4.6f, -6.3f, 2.05f, 1.35f, 1.15f, 1.45f)),
                    Map.entry(ModItems.HELMET_MOD_NVG_GPNVG18.get(),
                            new ItemRenderSpec("helmet_mod_nvg_gpnvg18", 0.0f, 4.6f, -6.4f, 1.85f, 1.25f, 1.05f, 1.35f)),
                    Map.entry(ModItems.HELMET_MOD_NVG_PVS7.get(),
                            new ItemRenderSpec("helmet_mod_nvg_pvs7", 0.0f, 4.3f, -6.4f, 2.05f, 1.35f, 1.15f, 1.45f)),
                    Map.entry(ModItems.HELMET_MOD_NVG_PVS15.get(),
                            new ItemRenderSpec("helmet_mod_nvg_pvs15", 0.0f, 4.3f, -6.4f, 1.95f, 1.30f, 1.10f, 1.40f)),
                    Map.entry(ModItems.HELMET_MOD_NVG_PVS31A.get(),
                            new ItemRenderSpec("helmet_mod_nvg_pvs31a", 0.0f, 4.3f, -6.4f, 1.95f, 1.30f, 1.10f, 1.40f)),
                    Map.entry(ModItems.HELMET_MOD_NVG_DTNVS.get(),
                            new ItemRenderSpec("helmet_mod_nvg_dtnvs", 0.0f, 4.3f, -6.4f, 1.95f, 1.30f, 1.10f, 1.40f)),
                    Map.entry(ModItems.HELMET_MOD_NVG_ENVGB.get(),
                            new ItemRenderSpec("helmet_mod_nvg_envgb", -0.3f, 4.3f, -6.4f, 1.85f, 1.25f, 1.05f, 1.35f)),
                    Map.entry(ModItems.HELMET_MOD_NVG_PNV10T.get(),
                            new ItemRenderSpec("helmet_mod_nvg_pnv10t", 0.0f, 4.45f, -6.7f, 1.92f, 1.28f, 1.08f, 1.38f)),
                    Map.entry(ModItems.HELMET_MOD_NVG_1PN105.get(),
                            new ItemRenderSpec("helmet_mod_nvg_1pn105", 0.0f, 4.45f, -6.5f, 1.92f, 1.28f, 1.08f, 1.38f)),
                    Map.entry(ModItems.HELMET_MOD_NVG_1PN138.get(),
                            new ItemRenderSpec("helmet_mod_nvg_1pn138", -0.95f, 4.50f, -6.6f, 2.00f, 1.32f, 1.12f, 1.42f)),
                    Map.entry(ModItems.HELMET_MOD_NVG_PN21K.get(),
                            new ItemRenderSpec("helmet_mod_nvg_pn21k", 0.0f, 4.45f, -6.7f, 1.86f, 1.25f, 1.05f, 1.35f)),
                    Map.entry(ModItems.HELMET_MOD_NVG_DEDAL_DVS8.get(),
                            new ItemRenderSpec("helmet_mod_nvg_dedal_dvs8", 0.0f, 4.45f, -6.7f, 1.92f, 1.28f, 1.08f, 1.38f)),
                    Map.entry(ModItems.HELMET_MOD_NVG_KATOD_ONVS.get(),
                            new ItemRenderSpec("helmet_mod_nvg_katod_onvs", -0.50f, 4.45f, -6.7f, 1.80f, 1.22f, 1.02f, 1.32f)),
                    Map.entry(ModItems.HELMET_MOD_NVG_CN_WGG1.get(),
                            new ItemRenderSpec("helmet_mod_nvg_cn_wgg1", 0.0f, 4.35f, -6.5f, 1.98f, 1.32f, 1.12f, 1.42f)),
                    Map.entry(ModItems.HELMET_MOD_NVG_CN_QGF19.get(),
                            new ItemRenderSpec("helmet_mod_nvg_cn_qgf19", -0.8f, 4.55f, -6.4f, 2.04f, 1.34f, 1.14f, 1.44f)),
                    Map.entry(ModItems.HELMET_MOD_NVG_CN_TYPE21_BINO.get(),
                            new ItemRenderSpec("helmet_mod_nvg_cn_type21_bino", 0.0f, 4.40f, -6.4f, 1.96f, 1.30f, 1.10f, 1.40f)),
                    Map.entry(ModItems.HELMET_MOD_NVG_CN_NORINCO_B31.get(),
                            new ItemRenderSpec("helmet_mod_nvg_cn_norinco_b31", 0.08f, 4.45f, -6.75f, 1.88f, 1.26f, 1.06f, 1.36f)),
                    Map.entry(ModItems.HELMET_MOD_NVG_CN_QNVG4.get(),
                            new ItemRenderSpec("helmet_mod_nvg_cn_qnvg4", 0.0f, 4.55f, -6.5f, 1.84f, 1.24f, 1.04f, 1.34f)),
                    Map.entry(ModItems.HELMET_MOD_NVG_CN_IR5118_FUSION.get(),
                            new ItemRenderSpec("helmet_mod_nvg_cn_ir5118_fusion", -0.22f, 4.45f, -6.75f, 1.78f, 1.22f, 1.02f, 1.32f)),
                    Map.entry(ModItems.HELMET_MOD_GOGGLES_TACTICAL.get(),
                            new ItemRenderSpec("helmet_mod_goggles_tactical", 0.0f, 4.2f, -0.4f, 1.18f, 0.90f, 0.82f, 1.00f)),
                    Map.entry(ModItems.HELMET_MOD_TASK_LIGHT.get(),
                            new ItemRenderSpec("helmet_mod_task_light", -5.3f, 5.9f, -1.4f, 3.80f, 1.90f, 1.60f, 2.20f)),
                    Map.entry(ModItems.HELMET_MOD_LIGHT_HL1.get(),
                            new ItemRenderSpec("helmet_mod_light_hl1", -5.5f, 5.9f, -1.8f, 3.60f, 1.85f, 1.55f, 2.10f)),
                    Map.entry(ModItems.HELMET_MOD_LIGHT_CHARGE.get(),
                            new ItemRenderSpec("helmet_mod_light_charge", -5.3f, 5.8f, -2.0f, 3.40f, 1.75f, 1.50f, 2.00f)),
                    Map.entry(ModItems.HELMET_MOD_LIGHT_SWITCH.get(),
                            new ItemRenderSpec("helmet_mod_light_switch", -5.1f, 5.8f, -1.9f, 4.00f, 1.95f, 1.65f, 2.25f)),
                    Map.entry(ModItems.HELMET_MOD_LIGHT_X300V.get(),
                            new ItemRenderSpec("helmet_mod_light_x300v", -5.5f, 5.85f, -2.2f, 3.20f, 1.65f, 1.40f, 1.90f)),
                    Map.entry(ModItems.HELMET_MOD_CAM_MOHOC.get(),
                            new ItemRenderSpec("helmet_mod_cam_mohoc", -5.5f, 6.1f, -1.85f, 3.30f, 1.70f, 1.45f, 1.95f)),
                    Map.entry(ModItems.HELMET_MOD_LIGHT_LUCH_M.get(),
                            new ItemRenderSpec("helmet_mod_light_luch_m", -5.15f, 5.80f, -1.95f, 3.80f, 1.90f, 1.60f, 2.20f)),
                    Map.entry(ModItems.HELMET_MOD_LIGHT_6E2.get(),
                            new ItemRenderSpec("helmet_mod_light_6e2", -5.45f, 5.90f, -1.85f, 3.55f, 1.82f, 1.52f, 2.08f)),
                    Map.entry(ModItems.HELMET_MOD_LIGHT_KLESH_1S.get(),
                            new ItemRenderSpec("helmet_mod_light_klesh_1s", -5.48f, 5.92f, -1.95f, 3.45f, 1.78f, 1.50f, 2.02f)),
                    Map.entry(ModItems.HELMET_MOD_LIGHT_ARMYTEK.get(),
                            new ItemRenderSpec("helmet_mod_light_armytek", -5.42f, 5.92f, -2.05f, 3.25f, 1.68f, 1.42f, 1.92f)),
                    Map.entry(ModItems.HELMET_MOD_LIGHT_KLESH_2P.get(),
                            new ItemRenderSpec("helmet_mod_light_klesh_2p", -5.52f, 5.96f, -2.15f, 3.15f, 1.62f, 1.38f, 1.88f)),
                    Map.entry(ModItems.HELMET_MOD_CAM_STRELETS.get(),
                            new ItemRenderSpec("helmet_mod_cam_strelets", -5.45f, 6.12f, -1.90f, 3.25f, 1.68f, 1.42f, 1.92f)),
                    Map.entry(ModItems.HELMET_MOD_LIGHT_CN_UT31.get(),
                            new ItemRenderSpec("helmet_mod_light_cn_ut31", -5.32f, 5.88f, -1.78f, 3.85f, 1.92f, 1.62f, 2.22f)),
                    Map.entry(ModItems.HELMET_MOD_LIGHT_CN_RSTAR.get(),
                            new ItemRenderSpec("helmet_mod_light_cn_rstar", -5.36f, 5.76f, -2.42f, 3.35f, 1.72f, 1.46f, 1.98f)),
                    Map.entry(ModItems.HELMET_MOD_LIGHT_CN_SWAT_T17.get(),
                            new ItemRenderSpec("helmet_mod_light_cn_swat_t17", -5.48f, 5.78f, -2.02f, 3.35f, 1.72f, 1.46f, 1.98f)),
                    Map.entry(ModItems.HELMET_MOD_LIGHT_CN_TA30C.get(),
                            new ItemRenderSpec("helmet_mod_light_cn_ta30c", -5.48f, 5.78f, -2.14f, 3.20f, 1.66f, 1.40f, 1.90f)),
                    Map.entry(ModItems.HELMET_MOD_LIGHT_CN_FENIX_TK20.get(),
                            new ItemRenderSpec("helmet_mod_light_cn_fenix_tk20", -5.54f, 5.80f, -2.40f, 3.05f, 1.58f, 1.34f, 1.82f)),
                    Map.entry(ModItems.HELMET_MOD_CAM_CN_DSJ.get(),
                            new ItemRenderSpec("helmet_mod_cam_cn_dsj", -5.44f, 6.02f, -2.06f, 3.25f, 1.68f, 1.42f, 1.92f)),
                    Map.entry(ModItems.HELMET_MOD_HEADSET_COMTAC.get(),
                            new ItemRenderSpec("helmet_mod_headset_comtac", 0.0f, 4.0f, -0.6f, 1.32f, 0.96f, 0.86f, 1.05f)),
                    Map.entry(ModItems.HELMET_MOD_HEADSET_COMTAC3.get(),
                            new ItemRenderSpec("helmet_mod_headset_comtac3", 0.0f, 3.85f, -0.65f, 1.24f, 0.92f, 0.82f, 1.00f)),
                    Map.entry(ModItems.HELMET_MOD_HEADSET_COMTAC6.get(),
                            new ItemRenderSpec("helmet_mod_headset_comtac6", 0.0f, 3.85f, -0.65f, 1.24f, 0.92f, 0.82f, 1.00f)),
                    Map.entry(ModItems.HELMET_MOD_HEADSET_AMP.get(),
                            new ItemRenderSpec("helmet_mod_headset_amp", 0.0f, 3.85f, -0.65f, 1.24f, 0.92f, 0.82f, 1.00f)),
                    Map.entry(ModItems.HELMET_MOD_HEADSET_SORDIN.get(),
                            new ItemRenderSpec("helmet_mod_headset_sordin", 0.0f, 3.85f, -0.65f, 1.28f, 0.94f, 0.84f, 1.02f)),
                    Map.entry(ModItems.HELMET_MOD_HEADSET_OTTO.get(),
                            new ItemRenderSpec("helmet_mod_headset_otto", 0.0f, 3.85f, -0.65f, 1.22f, 0.90f, 0.80f, 0.98f)),
                    Map.entry(ModItems.HELMET_MOD_HEADSET_GSSH01.get(),
                            new ItemRenderSpec("helmet_mod_headset_gssh01", 0.0f, 4.00f, 0.70f, 1.28f, 0.94f, 0.84f, 1.02f)),
                    Map.entry(ModItems.HELMET_MOD_HEADSET_6M2_1.get(),
                            new ItemRenderSpec("helmet_mod_headset_6m2_1", 0.0f, 3.85f, -0.55f, 1.24f, 0.92f, 0.82f, 1.00f)),
                    Map.entry(ModItems.HELMET_MOD_HEADSET_SHG7R.get(),
                            new ItemRenderSpec("helmet_mod_headset_shg7r", 0.0f, 3.85f, -0.55f, 1.24f, 0.92f, 0.82f, 1.00f)),
                    Map.entry(ModItems.HELMET_MOD_HEADSET_GSSH_A18.get(),
                            new ItemRenderSpec("helmet_mod_headset_gssh_a18", 0.0f, 3.85f, -0.55f, 1.20f, 0.90f, 0.80f, 0.98f)),
                    Map.entry(ModItems.HELMET_MOD_HEADSET_545_COMMS.get(),
                            new ItemRenderSpec("helmet_mod_headset_545_comms", 0.0f, 3.85f, -0.55f, 1.24f, 0.92f, 0.82f, 1.00f)),
                    Map.entry(ModItems.HELMET_MOD_HEADSET_STRELETS_PRO.get(),
                            new ItemRenderSpec("helmet_mod_headset_strelets_pro", 0.0f, 3.80f, -0.45f, 1.22f, 0.90f, 0.80f, 0.98f)),
                    Map.entry(ModItems.HELMET_MOD_HEADSET_CN_EARMOR_M32H.get(),
                            new ItemRenderSpec("helmet_mod_headset_cn_earmor_m32h", 0.0f, 3.85f, -0.60f, 1.26f, 0.92f, 0.82f, 1.00f)),
                    Map.entry(ModItems.HELMET_MOD_HEADSET_CN_SWAT_COMMS.get(),
                            new ItemRenderSpec("helmet_mod_headset_cn_swat_comms", 0.0f, 3.85f, -0.60f, 1.24f, 0.92f, 0.82f, 1.00f)),
                    Map.entry(ModItems.HELMET_MOD_HEADSET_CN_TYPE19_BONE.get(),
                            new ItemRenderSpec("helmet_mod_headset_cn_type19_bone", 0.0f, 3.85f, -0.60f, 1.28f, 0.94f, 0.84f, 1.02f)),
                    Map.entry(ModItems.HELMET_MOD_HEADSET_CN_PAP_HD.get(),
                            new ItemRenderSpec("helmet_mod_headset_cn_pap_hd", 0.0f, 3.85f, -0.60f, 1.20f, 0.90f, 0.80f, 0.98f)),
                    Map.entry(ModItems.HELMET_MOD_HEADSET_CN_TYPE21_TAC.get(),
                            new ItemRenderSpec("helmet_mod_headset_cn_type21_tac", 0.0f, 3.85f, -0.60f, 1.24f, 0.92f, 0.82f, 1.00f)),
                    Map.entry(ModItems.HELMET_MOD_HEADSET_CN_NORINCO_PRO.get(),
                            new ItemRenderSpec("helmet_mod_headset_cn_norinco_pro", 0.0f, 3.65f, 0.10f, 1.18f, 0.88f, 0.78f, 0.96f)),
                    Map.entry(ModItems.HELMET_MOD_IR_STROBE.get(),
                            new ItemRenderSpec("helmet_mod_ir_strobe", 0.0f, 9.58f, 0.15f, 4.50f, 2.20f, 1.80f, 2.50f)),
                    Map.entry(ModItems.HELMET_MOD_STROBE_MS2000.get(),
                            new ItemRenderSpec("helmet_mod_strobe_ms2000", 0.0f, 9.65f, 0.10f, 4.40f, 2.15f, 1.75f, 2.45f)),
                    Map.entry(ModItems.HELMET_MOD_STROBE_MANTA.get(),
                            new ItemRenderSpec("helmet_mod_strobe_manta", 0.0f, 9.55f, 0.05f, 4.50f, 2.20f, 1.80f, 2.50f)),
                    Map.entry(ModItems.HELMET_MOD_STROBE_HELSTAR6.get(),
                            new ItemRenderSpec("helmet_mod_strobe_helstar6", 0.0f, 9.65f, 0.05f, 4.50f, 2.20f, 1.80f, 2.50f)),
                    Map.entry(ModItems.HELMET_MOD_STROBE_SPARK.get(),
                            new ItemRenderSpec("helmet_mod_strobe_spark", 0.0f, 9.38f, 0.0f, 5.40f, 2.60f, 2.10f, 2.90f)),
                    Map.entry(ModItems.HELMET_MOD_STROBE_VIP.get(),
                            new ItemRenderSpec("helmet_mod_strobe_vip", 0.0f, 9.65f, 0.0f, 4.70f, 2.30f, 1.90f, 2.60f)),
                    Map.entry(ModItems.HELMET_MOD_STROBE_RU_MAYAK.get(),
                            new ItemRenderSpec("helmet_mod_strobe_ru_mayak", 0.0f, 10.00f, 0.0f, 4.40f, 2.15f, 1.75f, 2.45f)),
                    Map.entry(ModItems.HELMET_MOD_STROBE_RU_SVETLYACHOK.get(),
                            new ItemRenderSpec("helmet_mod_strobe_ru_svetlyachok", 0.0f, 9.80f, 0.0f, 5.20f, 2.50f, 2.05f, 2.85f)),
                    Map.entry(ModItems.HELMET_MOD_STROBE_RU_FSS_BEACON.get(),
                            new ItemRenderSpec("helmet_mod_strobe_ru_fss_beacon", 0.0f, 10.05f, 0.0f, 4.40f, 2.15f, 1.75f, 2.45f)),
                    Map.entry(ModItems.HELMET_MOD_STROBE_RU_ARS_IFF.get(),
                            new ItemRenderSpec("helmet_mod_strobe_ru_ars_iff", 0.0f, 9.92f, 0.0f, 4.30f, 2.10f, 1.72f, 2.40f)),
                    Map.entry(ModItems.HELMET_MOD_STROBE_RU_KOMAR.get(),
                            new ItemRenderSpec("helmet_mod_strobe_ru_komar", 0.0f, 10.08f, 0.0f, 4.45f, 2.18f, 1.78f, 2.48f)),
                    Map.entry(ModItems.HELMET_MOD_STROBE_RU_KORSAR.get(),
                            new ItemRenderSpec("helmet_mod_strobe_ru_korsar", 0.0f, 10.02f, 0.05f, 4.30f, 2.10f, 1.72f, 2.40f)),
                    Map.entry(ModItems.HELMET_MOD_STROBE_CN_UT10.get(),
                            new ItemRenderSpec("helmet_mod_strobe_cn_ut10", 0.0f, 10.12f, 0.0f, 4.45f, 2.18f, 1.78f, 2.48f)),
                    Map.entry(ModItems.HELMET_MOD_STROBE_CN_UT41.get(),
                            new ItemRenderSpec("helmet_mod_strobe_cn_ut41", 0.0f, 10.18f, 0.0f, 4.35f, 2.12f, 1.74f, 2.42f)),
                    Map.entry(ModItems.HELMET_MOD_STROBE_CN_SPARK_LITE.get(),
                            new ItemRenderSpec("helmet_mod_strobe_cn_spark_lite", 0.0f, 10.00f, 0.0f, 5.15f, 2.48f, 2.02f, 2.82f)),
                    Map.entry(ModItems.HELMET_MOD_STROBE_CN_IFF_19.get(),
                            new ItemRenderSpec("helmet_mod_strobe_cn_iff_19", 0.0f, 10.14f, 0.0f, 4.25f, 2.08f, 1.70f, 2.38f)),
                    Map.entry(ModItems.HELMET_MOD_STROBE_CN_SAR_BEIDOU.get(),
                            new ItemRenderSpec("helmet_mod_strobe_cn_sar_beidou", 0.0f, 10.22f, 0.0f, 4.35f, 2.12f, 1.74f, 2.42f)),
                    Map.entry(ModItems.HELMET_MOD_STROBE_CN_NEXTGEN_IFF.get(),
                            new ItemRenderSpec("helmet_mod_strobe_cn_nextgen_iff", 0.0f, 10.20f, 0.0f, 4.20f, 2.06f, 1.68f, 2.36f)),
                    Map.entry(ModItems.HELMET_MOD_COUNTERWEIGHT.get(),
                            new ItemRenderSpec("helmet_mod_counterweight", 0.0f, 5.20f, 4.75f, 2.50f, 1.35f, 1.15f, 1.50f)),
                    Map.entry(ModItems.HELMET_MOD_CW_OPSCORE.get(),
                            new ItemRenderSpec("helmet_mod_cw_opscore", 0.0f, 5.15f, 4.80f, 2.55f, 1.38f, 1.18f, 1.52f)),
                    Map.entry(ModItems.HELMET_MOD_CW_FERRO.get(),
                            new ItemRenderSpec("helmet_mod_cw_ferro", 0.0f, 5.05f, 4.75f, 2.55f, 1.38f, 1.18f, 1.52f)),
                    Map.entry(ModItems.HELMET_MOD_CW_PVS31.get(),
                            new ItemRenderSpec("helmet_mod_cw_pvs31", 0.0f, 5.15f, 4.80f, 2.75f, 1.45f, 1.25f, 1.62f)),
                    Map.entry(ModItems.HELMET_MOD_CW_MOHAWK.get(),
                            new ItemRenderSpec("helmet_mod_cw_mohawk", 0.0f, 5.35f, 4.75f, 2.45f, 1.32f, 1.12f, 1.48f)),
                    Map.entry(ModItems.HELMET_MOD_CW_WILCOX.get(),
                            new ItemRenderSpec("helmet_mod_cw_wilcox", 0.0f, 5.10f, 4.80f, 2.50f, 1.35f, 1.15f, 1.50f)),
                    Map.entry(ModItems.HELMET_MOD_CW_RU_6B47.get(),
                            new ItemRenderSpec("helmet_mod_cw_ru_6b47", 0.0f, 5.15f, 4.80f, 2.55f, 1.38f, 1.18f, 1.52f)),
                    Map.entry(ModItems.HELMET_MOD_CW_RU_SSO.get(),
                            new ItemRenderSpec("helmet_mod_cw_ru_sso", 0.0f, 5.18f, 4.80f, 2.52f, 1.36f, 1.16f, 1.50f)),
                    Map.entry(ModItems.HELMET_MOD_CW_RU_WARTECH.get(),
                            new ItemRenderSpec("helmet_mod_cw_ru_wartech", 0.0f, 5.15f, 4.80f, 2.50f, 1.35f, 1.15f, 1.50f)),
                    Map.entry(ModItems.HELMET_MOD_CW_RU_STICH.get(),
                            new ItemRenderSpec("helmet_mod_cw_ru_stich", 0.0f, 5.20f, 4.80f, 2.48f, 1.34f, 1.14f, 1.48f)),
                    Map.entry(ModItems.HELMET_MOD_CW_RU_ARS_A24.get(),
                            new ItemRenderSpec("helmet_mod_cw_ru_ars_a24", 0.0f, 5.55f, 4.75f, 2.38f, 1.28f, 1.10f, 1.44f)),
                    Map.entry(ModItems.HELMET_MOD_CW_RU_KATOD.get(),
                            new ItemRenderSpec("helmet_mod_cw_ru_katod", 0.0f, 5.20f, 4.85f, 2.48f, 1.34f, 1.14f, 1.48f)),
                    Map.entry(ModItems.HELMET_MOD_CW_CN_QGF11.get(),
                            new ItemRenderSpec("helmet_mod_cw_cn_qgf11", 0.0f, 4.75f, 5.10f, 2.55f, 1.38f, 1.18f, 1.52f)),
                    Map.entry(ModItems.HELMET_MOD_CW_CN_STARRY_WL.get(),
                            new ItemRenderSpec("helmet_mod_cw_cn_starry_wl", 0.0f, 4.80f, 5.20f, 2.50f, 1.35f, 1.15f, 1.50f)),
                    Map.entry(ModItems.HELMET_MOD_CW_CN_STARRY_ARID.get(),
                            new ItemRenderSpec("helmet_mod_cw_cn_starry_arid", 0.0f, 4.80f, 5.25f, 2.48f, 1.34f, 1.14f, 1.48f)),
                    Map.entry(ModItems.HELMET_MOD_CW_CN_SWAT_PACK.get(),
                            new ItemRenderSpec("helmet_mod_cw_cn_swat_pack", 0.0f, 4.85f, 5.25f, 2.46f, 1.33f, 1.13f, 1.47f)),
                    Map.entry(ModItems.HELMET_MOD_CW_CN_TYPE21_MOHAWK.get(),
                            new ItemRenderSpec("helmet_mod_cw_cn_type21_mohawk", 0.0f, 5.45f, 5.05f, 2.32f, 1.26f, 1.08f, 1.40f)),
                    Map.entry(ModItems.HELMET_MOD_CW_CN_NORINCO_DUAL.get(),
                            new ItemRenderSpec("helmet_mod_cw_cn_norinco_dual", 0.0f, 4.95f, 5.30f, 2.46f, 1.33f, 1.13f, 1.47f)),
                    Map.entry(ModItems.HELMET_MOD_VISOR_MANDIBLE.get(),
                            new ItemRenderSpec("helmet_mod_visor_mandible", 0.0f, 2.8f, -2.4f, 1.08f, 0.86f, 0.78f, 0.94f)),
                    Map.entry(ModItems.HELMET_MOD_VISOR_OPSCORE_STEPIN.get(),
                            new ItemRenderSpec("helmet_mod_visor_opscore_stepin", 0.0f, 3.8f, -3.2f, 1.36f, 1.04f, 0.92f, 1.12f)),
                    Map.entry(ModItems.HELMET_MOD_VISOR_EXFIL_BALLISTIC.get(),
                            new ItemRenderSpec("helmet_mod_visor_exfil_ballistic", 0.0f, 2.8f, -2.5f, 1.18f, 0.94f, 0.84f, 1.02f)),
                    Map.entry(ModItems.HELMET_MOD_VISOR_OPSCORE_MANDIBLE.get(),
                            new ItemRenderSpec("helmet_mod_visor_opscore_mandible", 0.0f, 1.8f, -3.0f, 1.28f, 1.00f, 0.90f, 1.08f)),
                    Map.entry(ModItems.HELMET_MOD_VISOR_CAIMAN_MANDIBLE.get(),
                            new ItemRenderSpec("helmet_mod_visor_caiman_mandible", 0.0f, 1.8f, -3.0f, 1.28f, 1.00f, 0.90f, 1.08f)),
                    Map.entry(ModItems.HELMET_MOD_VISOR_BATLSKIN_VIPER.get(),
                            new ItemRenderSpec("helmet_mod_visor_batlskin_viper", 0.0f, 2.8f, -2.6f, 1.18f, 0.94f, 0.84f, 1.02f)),
                    Map.entry(ModItems.HELMET_MOD_VISOR_RU_LSHZ1_SHIELD.get(),
                            new ItemRenderSpec("helmet_mod_visor_ru_lshz1_shield", 0.0f, 2.8f, -2.6f, 1.14f, 0.90f, 0.82f, 0.98f)),
                    Map.entry(ModItems.HELMET_MOD_VISOR_RU_TOR_MANDIBLE.get(),
                            new ItemRenderSpec("helmet_mod_visor_ru_tor_mandible", 0.0f, 2.2f, -2.8f, 1.24f, 0.96f, 0.86f, 1.04f)),
                    Map.entry(ModItems.HELMET_MOD_VISOR_RU_ALTYN.get(),
                            new ItemRenderSpec("helmet_mod_visor_ru_altyn", 0.0f, 2.9f, -2.7f, 1.08f, 0.86f, 0.78f, 0.94f)),
                    Map.entry(ModItems.HELMET_MOD_VISOR_RU_MASKA.get(),
                            new ItemRenderSpec("helmet_mod_visor_ru_maska", 0.0f, 2.9f, -2.8f, 1.08f, 0.86f, 0.78f, 0.94f)),
                    Map.entry(ModItems.HELMET_MOD_VISOR_RU_RYST.get(),
                            new ItemRenderSpec("helmet_mod_visor_ru_ryst", 0.0f, 2.9f, -2.8f, 1.06f, 0.84f, 0.76f, 0.92f)),
                    Map.entry(ModItems.HELMET_MOD_VISOR_RU_VULKAN5.get(),
                            new ItemRenderSpec("helmet_mod_visor_ru_vulkan5", 0.0f, 2.9f, -3.0f, 1.04f, 0.82f, 0.74f, 0.90f)),
                    Map.entry(ModItems.HELMET_MOD_VISOR_CN_SWAT17_SHIELD.get(),
                            new ItemRenderSpec("helmet_mod_visor_cn_swat17_shield", 0.0f, 2.8f, -2.6f, 1.14f, 0.90f, 0.82f, 0.98f)),
                    Map.entry(ModItems.HELMET_MOD_VISOR_CN_TYPE21_VISOR.get(),
                            new ItemRenderSpec("helmet_mod_visor_cn_type21_visor", 0.0f, 2.8f, -2.6f, 1.12f, 0.89f, 0.81f, 0.97f)),
                    Map.entry(ModItems.HELMET_MOD_VISOR_CN_TYPE21_MANDIBLE.get(),
                            new ItemRenderSpec("helmet_mod_visor_cn_type21_mandible", 0.0f, 2.2f, -2.8f, 1.24f, 0.96f, 0.86f, 1.04f)),
                    Map.entry(ModItems.HELMET_MOD_VISOR_CN_NORINCO_MANDIBLE.get(),
                            new ItemRenderSpec("helmet_mod_visor_cn_norinco_mandible", 0.0f, 2.2f, -2.9f, 1.24f, 0.96f, 0.86f, 1.04f)),
                    Map.entry(ModItems.HELMET_MOD_VISOR_CN_PAP_HEAVY.get(),
                            new ItemRenderSpec("helmet_mod_visor_cn_pap_heavy", 0.0f, 2.9f, -2.8f, 1.06f, 0.84f, 0.76f, 0.92f)),
                    Map.entry(ModItems.HELMET_MOD_VISOR_CN_NEXTGEN_SHIELD.get(),
                            new ItemRenderSpec("helmet_mod_visor_cn_nextgen_shield", 0.0f, 2.9f, -3.1f, 1.02f, 0.80f, 0.72f, 0.88f)),
                    Map.entry(ModItems.HELMET_MOD_VISOR_GASMASK_M50.get(),
                            new ItemRenderSpec("helmet_mod_visor_gasmask_m50", 0.00f, 3.08f, -2.83f, 1.18f, 0.90f, 0.80f, 0.98f)),
                    Map.entry(ModItems.HELMET_MOD_VISOR_GASMASK_PMK4.get(),
                            new ItemRenderSpec("helmet_mod_visor_gasmask_pmk4", 0.00f, 3.08f, -3.38f, 1.14f, 0.88f, 0.78f, 0.96f)),
                    Map.entry(ModItems.HELMET_MOD_VISOR_GASMASK_FMJ08.get(),
                            new ItemRenderSpec("helmet_mod_visor_gasmask_fmj08", 0.00f, 3.07f, -3.47f, 1.14f, 0.88f, 0.78f, 0.96f)),
                    Map.entry(ModItems.SHOULDER_MODULE_IBA.get(),
                            new ItemRenderSpec("shoulder_module_iba", 4.6f, 1.28f, 0.92f, 0.84f, 1.05f)),
                    Map.entry(ModItems.GROIN_MODULE_IBA.get(),
                            new ItemRenderSpec("groin_module_iba", 4.2f, 1.15f, 0.88f, 0.80f, 0.98f)),
                    Map.entry(ModItems.SHOULDER_MODULE_IOTV.get(),
                            new ItemRenderSpec("shoulder_module_iotv", 4.6f, 1.28f, 0.92f, 0.84f, 1.05f)),
                    Map.entry(ModItems.GROIN_MODULE_IOTV.get(),
                            new ItemRenderSpec("groin_module_iotv", 4.2f, 1.15f, 0.88f, 0.80f, 0.98f)),
                    Map.entry(ModItems.TYPE_56_CHEST_RIG.get(),
                            new ItemRenderSpec("type_56_chest_rig", 6.0f, 0.94f, 0.84f, 0.78f, 0.96f)),
                    Map.entry(ModItems.PLATE_NIJ_3A.get(),
                            new ItemRenderSpec("plate_nij_3a", 6.2f, 1.05f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_NIJ_3.get(),
                            new ItemRenderSpec("plate_nij_3", 6.2f, 1.05f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_STEEL_3_PLUS.get(),
                            new ItemRenderSpec("plate_steel_3_plus", 6.2f, 1.05f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_NIJ_4_ESAPI.get(),
                            new ItemRenderSpec("plate_nij_4_esapi", 6.4f, 1.02f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_XSAPI.get(),
                            new ItemRenderSpec("plate_xsapi", 6.4f, 1.02f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_NIJ_2.get(),
                            new ItemRenderSpec("plate_nij_2", 6.2f, 1.05f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_INTERCEPTOR_ISAPO.get(),
                            new ItemRenderSpec("plate_interceptor_isapo", 6.4f, 1.02f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_SAPI.get(),
                            new ItemRenderSpec("plate_sapi", 6.4f, 1.02f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_ESAPI_REV_G.get(),
                            new ItemRenderSpec("plate_esapi_rev_g", 6.4f, 1.02f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_ESAPI_REV_J.get(),
                            new ItemRenderSpec("plate_esapi_rev_j", 6.4f, 1.02f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_SOCOM_SPEAR.get(),
                            new ItemRenderSpec("plate_socom_spear", 6.2f, 1.05f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_SWIMMER_CUT_3_PLUS.get(),
                            new ItemRenderSpec("plate_swimmer_cut_3_plus", 6.2f, 1.05f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_NIJ_RF2.get(),
                            new ItemRenderSpec("plate_nij_rf2", 6.2f, 1.05f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_NIJ_RF3.get(),
                            new ItemRenderSpec("plate_nij_rf3", 6.4f, 1.02f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_MSAPI.get(),
                            new ItemRenderSpec("plate_msapi", 6.4f, 1.02f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_6B13_ARAMID.get(),
                            new ItemRenderSpec("plate_6b13_aramid", 6.2f, 1.05f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_KORA_KULON_BR2.get(),
                            new ItemRenderSpec("plate_kora_kulon_br2", 6.2f, 1.05f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_6B12_STEEL.get(),
                            new ItemRenderSpec("plate_6b12_steel", 6.2f, 1.05f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_6B23_1_STEEL.get(),
                            new ItemRenderSpec("plate_6b23_1_steel", 6.2f, 1.05f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_MODUL_MONOLIT.get(),
                            new ItemRenderSpec("plate_modul_monolit", 6.4f, 1.02f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_KORUND_VM_STEEL.get(),
                            new ItemRenderSpec("plate_korund_vm_steel", 6.4f, 1.02f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_6B23_2_CERAMIC.get(),
                            new ItemRenderSpec("plate_6b23_2_ceramic", 6.4f, 1.02f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_FORT_DEFENDER_2.get(),
                            new ItemRenderSpec("plate_fort_defender_2", 6.4f, 1.02f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_GRANIT_4.get(),
                            new ItemRenderSpec("plate_granit_4", 6.4f, 1.02f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_KORUND_VMK_CERAMIC.get(),
                            new ItemRenderSpec("plate_korund_vmk_ceramic", 6.4f, 1.02f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_GRANIT_4M.get(),
                            new ItemRenderSpec("plate_granit_4m", 6.4f, 1.02f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_FORT_GLADIATOR.get(),
                            new ItemRenderSpec("plate_fort_gladiator", 6.4f, 1.02f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_GRANIT_5A.get(),
                            new ItemRenderSpec("plate_granit_5a", 6.4f, 1.02f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_GRANIT_6A.get(),
                            new ItemRenderSpec("plate_granit_6a", 6.4f, 1.02f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_FORT_REDUT_T5.get(),
                            new ItemRenderSpec("plate_fort_redut_t5", 6.4f, 1.02f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_GA_2_ARAMID.get(),
                            new ItemRenderSpec("plate_ga_2_aramid", 6.2f, 1.05f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_04_STEEL.get(),
                            new ItemRenderSpec("plate_04_steel", 6.2f, 1.05f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_GA_4_PE.get(),
                            new ItemRenderSpec("plate_ga_4_pe", 6.2f, 1.05f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_15_PE_LIGHT.get(),
                            new ItemRenderSpec("plate_15_pe_light", 6.2f, 1.05f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_06_ALUMINA.get(),
                            new ItemRenderSpec("plate_06_alumina", 6.4f, 1.02f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_GA_5_ALUMINA.get(),
                            new ItemRenderSpec("plate_ga_5_alumina", 6.4f, 1.02f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_19_PE_SIC.get(),
                            new ItemRenderSpec("plate_19_pe_sic", 6.4f, 1.02f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_15_SIC.get(),
                            new ItemRenderSpec("plate_15_sic", 6.4f, 1.02f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_WJ_ASSAULT_GA5.get(),
                            new ItemRenderSpec("plate_wj_assault_ga5", 6.4f, 1.02f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_21_STD_SIC.get(),
                            new ItemRenderSpec("plate_21_std_sic", 6.4f, 1.02f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_GA_6_SIC.get(),
                            new ItemRenderSpec("plate_ga_6_sic", 6.4f, 1.02f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_21_ENH_SIC.get(),
                            new ItemRenderSpec("plate_21_enh_sic", 6.4f, 1.02f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_NORINCO_B4C.get(),
                            new ItemRenderSpec("plate_norinco_b4c", 6.4f, 1.02f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_21_B4C_SOF.get(),
                            new ItemRenderSpec("plate_21_b4c_sof", 6.4f, 1.02f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.PLATE_PLA_HEAVY_B4C.get(),
                            new ItemRenderSpec("plate_pla_heavy_b4c", 6.4f, 1.02f, 1.32f, 1.18f, 1.08f)),
                    Map.entry(ModItems.BALLISTIC_DUMMY.get(),
                            new ItemRenderSpec("ballistic_dummy", 17.0f, 0.44f, 0.36f, 0.32f, 0.40f)),
                    Map.entry(ModItems.LINKED_BALLISTIC_DUMMY.get(),
                            new ItemRenderSpec("linked_ballistic_dummy", 17.0f, 0.44f, 0.36f, 0.32f, 0.40f)),
                    Map.entry(BlastItems.ORDNANCE_CRATE_IRON.get(),
                            new ItemRenderSpec("ordnance_crate_iron", 4.9f, 0.86f, 0.56f, 0.52f, 0.72f)),
                    Map.entry(BlastItems.ORDNANCE_CRATE_DIAMOND.get(),
                            new ItemRenderSpec("ordnance_crate_diamond", 5.4f, 0.80f, 0.52f, 0.48f, 0.68f)),
                    Map.entry(ModItems.ARMOR_WORKBENCH.get(),
                            new ItemRenderSpec("armor_workbench", 10.0f, 0.44f, 0.34f, 0.30f, 0.38f)),
                    Map.entry(ModItems.ORDNANCE_WORKBENCH.get(),
                            new ItemRenderSpec("ordnance_workbench", 9.5f, 0.68f, 0.46f, 0.40f, 0.56f))
            );
        }
        return specs;
    }

    /**
     * 优先命中手工精调的 ItemRenderSpec；若未显式登记，则按物品类型自动推导默认 3D 展示参数并缓存，
     * 避免后续新增弹挂/头盔/防弹衣/插板时漏登记导致物品栏空白。
     */
    private static ItemRenderSpec resolveSpec(Item item) {
        ItemRenderSpec explicit = getSpecs().get(item);
        if (explicit != null) {
            return explicit;
        }
        return AUTO_SPEC_CACHE.computeIfAbsent(item, key -> {
            if (key instanceof com.taczbastion.item.TacticalHelmetItem th) {
                return new ItemRenderSpec(th.getModelKey(), 4.5f, 1.15f, 0.90f, 0.84f, 1.05f);
            }
            if (key instanceof com.taczbastion.item.PlateCarrierItem pc) {
                return new ItemRenderSpec(pc.getModelKey(), 6.0f, pc.supportsModules() ? 0.92f : 1.04f, 0.78f, 0.72f, 0.92f);
            }
            if (key instanceof com.taczbastion.item.HelmetModuleItem hm) {
                return switch (hm.getSlotType()) {
                    case NVG -> new ItemRenderSpec(hm.getModelKey(), 0.0f, 4.45f, -6.6f, 1.92f, 1.28f, 1.08f, 1.38f);
                    case LEFT_RAIL -> new ItemRenderSpec(hm.getModelKey(), -5.4f, 5.9f, -1.9f, 3.45f, 1.78f, 1.50f, 2.02f);
                    case HEADSET -> new ItemRenderSpec(hm.getModelKey(), 0.0f, 4.0f, 0.2f, 1.12f, 0.88f, 0.80f, 0.96f);
                    case TOP_STROBE -> new ItemRenderSpec(hm.getModelKey(), 0.0f, 9.6f, 0.0f, 3.80f, 1.90f, 1.60f, 2.15f);
                    case COUNTERWEIGHT -> new ItemRenderSpec(hm.getModelKey(), 0.0f, 4.5f, 5.2f, 2.15f, 1.38f, 1.18f, 1.50f);
                    case VISOR -> new ItemRenderSpec(hm.getModelKey(), 0.0f, 3.5f, -4.5f, 1.48f, 1.05f, 0.95f, 1.18f);
                };
            }
            ResourceLocation regId = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(key);
            if (regId == null) {
                return null;
            }
            String path = regId.getPath();
            if (key instanceof com.taczbastion.item.ModularArmorPieceItem mod) {
                return mod.getModuleType() == com.taczbastion.item.ModularArmorPieceItem.ModuleType.SHOULDER
                        ? new ItemRenderSpec(path, 8.8f, 1.05f, 0.84f, 0.76f, 0.94f)
                        : new ItemRenderSpec(path, 4.2f, 1.15f, 0.88f, 0.80f, 0.98f);
            }
            if (key instanceof com.taczbastion.item.ChestRigItem) {
                return new ItemRenderSpec(path, 6.2f, 1.05f, 0.85f, 0.78f, 0.96f);
            }
            if (key instanceof com.taczbastion.item.BallisticPlateItem) {
                return new ItemRenderSpec(path, 6.4f, 1.02f, 1.32f, 1.18f, 1.08f);
            }
            if (key instanceof com.taczbastion.blast.GrenadeItem grenade) {
                com.taczbastion.blast.GrenadeSpec gSpec = grenade.getSpec();
                String id = gSpec.id();
                if ("grenade_cn_type67".equals(id)) {
                    return new ItemRenderSpec(id, 0.0f, 5.1f, 0.0f, 1.30f, 0.72f, 0.68f, 0.92f);
                }
                if ("grenade_cn_type77_1".equals(id)) {
                    return new ItemRenderSpec(id, 0.0f, 3.9f, 0.0f, 1.65f, 0.78f, 0.72f, 1.00f);
                }
                if ("grenade_ru_molotov".equals(id)) {
                    return new ItemRenderSpec(id, 0.0f, 3.7f, 0.0f, 1.72f, 0.76f, 0.72f, 1.00f);
                }
                if (gSpec.isSmoke() || gSpec.isFlash() || gSpec.isIncendiary()
                        || gSpec.category() == com.taczbastion.blast.GrenadeSpec.Category.THERMOBARIC
                        || gSpec.category() == com.taczbastion.blast.GrenadeSpec.Category.OFFENSIVE
                        || "grenade_us_etmp".equals(id)
                        || "grenade_ru_rg42".equals(id)) {
                    return new ItemRenderSpec(id, 0.0f, 2.9f, 0.0f, 2.05f, 0.80f, 0.74f, 1.05f);
                }
                return new ItemRenderSpec(id, 0.0f, 2.5f, 0.0f, 2.30f, 0.86f, 0.78f, 1.12f);
            }
            if (key instanceof com.taczbastion.blast.OrdnanceItem oi) {
                com.taczbastion.blast.OrdnanceSpec oSpec = oi.getSpec();
                String id = oSpec.id();
                return switch (id) {
                    case "explosive_us_m112_c4" -> new ItemRenderSpec(id, 0.0f, 1.79f, 0.0f, 1.82f, 0.88f, 0.80f, 1.05f);
                    case "explosive_us_m183_satchel" -> new ItemRenderSpec(id, 0.0f, 2.49f, -0.05f, 1.40f, 0.82f, 0.76f, 0.98f);
                    case "explosive_ru_sz4_charge" -> new ItemRenderSpec(id, 0.0f, 1.81f, -0.06f, 1.82f, 0.88f, 0.80f, 1.05f);
                    case "explosive_ru_uz3_thermobaric" -> new ItemRenderSpec(id, 0.07f, 2.14f, 0.0f, 1.62f, 0.86f, 0.78f, 1.02f);
                    case "explosive_cn_type80_c4" -> new ItemRenderSpec(id, 0.0f, 1.72f, 0.0f, 1.88f, 0.88f, 0.80f, 1.05f);
                    case "explosive_cn_dsz161_shaped" -> new ItemRenderSpec(id, 0.0f, 2.08f, 0.0f, 1.68f, 0.86f, 0.78f, 1.02f);
                    case "mine_us_m18a1_claymore" -> new ItemRenderSpec(id, 0.0f, 2.87f, -0.01f, 1.56f, 0.82f, 0.76f, 0.98f);
                    case "mine_us_m18a2_wide" -> new ItemRenderSpec(id, 0.0f, 2.91f, 0.19f, 1.38f, 0.80f, 0.74f, 0.95f);
                    case "mine_ru_mon50" -> new ItemRenderSpec(id, 0.0f, 2.96f, 0.01f, 1.56f, 0.82f, 0.76f, 0.98f);
                    case "mine_ru_mon90" -> new ItemRenderSpec(id, 0.0f, 3.53f, -0.03f, 1.22f, 0.78f, 0.72f, 0.92f);
                    case "mine_cn_type66" -> new ItemRenderSpec(id, 0.0f, 2.88f, 0.0f, 1.48f, 0.82f, 0.76f, 0.96f);
                    case "mine_cn_glj08_smart" -> new ItemRenderSpec(id, 0.0f, 3.06f, 0.0f, 1.44f, 0.80f, 0.74f, 0.96f);
                    case "mine_us_m14_toe_popper" -> new ItemRenderSpec(id, 0.0f, 1.19f, 0.0f, 2.25f, 0.90f, 0.82f, 1.10f);
                    case "mine_ru_pmn2" -> new ItemRenderSpec(id, -0.17f, 1.28f, -0.02f, 1.72f, 0.86f, 0.78f, 1.04f);
                    case "mine_cn_type72a" -> new ItemRenderSpec(id, -0.31f, 1.14f, -0.03f, 2.15f, 0.90f, 0.82f, 1.08f);
                    case "mine_us_m16_bouncing" -> new ItemRenderSpec(id, 0.0f, 2.27f, 0.0f, 2.12f, 0.88f, 0.80f, 1.06f);
                    case "mine_ru_ozm72_bouncing" -> new ItemRenderSpec(id, 0.0f, 2.28f, 0.0f, 1.98f, 0.86f, 0.78f, 1.04f);
                    case "mine_cn_type69_bouncing" -> new ItemRenderSpec(id, 0.0f, 2.24f, 0.0f, 2.12f, 0.88f, 0.80f, 1.06f);
                    case "breach_us_m11_frame" -> new ItemRenderSpec(id, 0.0f, 0.79f, 0.0f, 1.48f, 0.82f, 0.76f, 0.96f);
                    case "breach_ru_kz6_strip" -> new ItemRenderSpec(id, -0.33f, 0.84f, 0.0f, 1.34f, 0.80f, 0.74f, 0.94f);
                    case "breach_cn_pbc18_charge" -> new ItemRenderSpec(id, 0.0f, 0.96f, 0.0f, 1.48f, 0.82f, 0.76f, 0.96f);
                    default -> {
                        float cy = Math.max(1.2f, oSpec.hitboxHeight() * 8.0f);
                        yield new ItemRenderSpec(id, 0.0f, cy, 0.0f, 1.70f, 0.84f, 0.78f, 1.00f);
                    }
                };
            }
            if (key instanceof com.taczbastion.blast.DetonatorItem det) {
                String modelKey = det.getModelKey();
                if ("tool_detonator_ru_pm4".equals(modelKey)) {
                    return new ItemRenderSpec(modelKey, -0.43f, 2.86f, -0.04f, 2.02f, 0.92f, 0.82f, 1.08f);
                }
                return new ItemRenderSpec(modelKey, -0.35f, 3.61f, -0.02f, 1.72f, 0.92f, 0.82f, 1.08f);
            }
            if (key instanceof com.taczbastion.blast.TripwireKitItem) {
                return new ItemRenderSpec(path, -0.87f, 1.39f, -0.04f, 2.25f, 0.92f, 0.82f, 1.08f);
            }
            if (key instanceof com.taczbastion.blast.DefusePliersItem) {
                return new ItemRenderSpec(path, 0.0f, 3.18f, 0.0f, 1.85f, 0.92f, 0.82f, 1.04f);
            }
            if (key instanceof com.taczbastion.blast.EntrenchingShovelItem etool) {
                String modelKey = etool.getModelKey();
                return switch (modelKey) {
                    case "tool_etool_us_m1967" ->
                            new ItemRenderSpec(modelKey, 0.0f, 9.85f, 0.0f, 0.80f, 1.08f, 0.94f, 1.02f);
                    case "tool_etool_ru_mpl50" ->
                            new ItemRenderSpec(modelKey, 0.0f, 9.82f, 0.0f, 0.82f, 1.08f, 0.94f, 1.02f);
                    case "tool_etool_cn_wjq308" ->
                            new ItemRenderSpec(modelKey, 0.0f, 10.00f, 0.0f, 0.80f, 1.08f, 0.94f, 1.02f);
                    default ->
                            new ItemRenderSpec(modelKey, 0.0f, 9.89f, 0.0f, 0.80f, 1.08f, 0.94f, 1.02f);
                };
            }
            return null;
        });
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext displayContext, PoseStack poseStack,
                             MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
        ItemRenderSpec spec = resolveSpec(stack.getItem());
        if (spec == null) {
            return;
        }
        BedrockModel model = BedrockModelManager.INSTANCE.getSharedModel(spec.modelKey());
        if (model == null) {
            return;
        }
        ResourceLocation texture = BedrockModelManager.INSTANCE.getTexture(spec.modelKey());
        ArmorModelPoseHelper.applyForStack(model, spec.modelKey(), stack);
        HelmetModuleRenderer.applyPreviewPose(model, spec.modelKey(), stack);
        if (stack.getItem() instanceof OrdnanceCrateBlockItem) {
            BedrockBone lidBone = model.getBone("crate_lid");
            if (lidBone != null) {
                lidBone.rotation.identity();
            }
        }

        poseStack.pushPose();
        try {
            // 先定位到物品方块盒中心 (0.5, 0.5, 0.5) 再做视角变换
            poseStack.translate(0.5F, 0.5F, 0.5F);
            applyContextTransform(poseStack, displayContext, spec);
            boolean isCarrier = stack.getItem() instanceof com.taczbastion.item.PlateCarrierItem;
            if (isCarrier && displayContext == ItemDisplayContext.GUI
                    && (com.taczbastion.item.PlateCarrierStorage.hasLeftShoulderModule(stack)
                    || com.taczbastion.item.PlateCarrierStorage.hasRightShoulderModule(stack))) {
                // 装了肩甲后整体更宽，物品栏适当缩小避免边缘裁切
                poseStack.scale(0.86F, 0.86F, 0.86F);
            }
            if (displayContext == ItemDisplayContext.GUI && spec.modelKey().contains("nvg")
                    && stack.hasTag() && stack.getTag().contains(HelmetModuleRenderer.TAG_PREVIEW_ACTIVE)
                    && !stack.getTag().getBoolean(HelmetModuleRenderer.TAG_PREVIEW_ACTIVE)) {
                // 关闭翻折态在 GUI 预览中稍微下移并略收缩放，确保 L4G24 架子与翻起镜筒完整同框
                poseStack.translate(0.0F, -0.10F, 0.0F);
                poseStack.scale(0.84F, 0.84F, 0.84F);
            }
            // 把模型自身的几何中心平移到旋转支点（SimpleBedrockModel 在此坐标系下 X 轴取反）
            poseStack.translate(spec.centerXPx() / 16.0F, -spec.centerYPx() / 16.0F, -spec.centerZPx() / 16.0F);

            boolean translucent = isTranslucentModel(spec.modelKey());
            model.renderToBuffer(
                    poseStack,
                    bufferSource.getBuffer(translucent
                            ? RenderType.entityTranslucent(texture)
                            : RenderType.entityCutoutNoCull(texture)),
                    packedLight,
                    packedOverlay
            );
            HelmetModuleRenderer.renderPreviewEmissive(poseStack, bufferSource, spec.modelKey(), stack, packedOverlay);
            HelmetModuleRenderer.resetPreviewPose(model, spec.modelKey());
            if (isCarrier) {
                FlagPatchRenderer.renderChestFlagPatch(
                        poseStack, bufferSource, packedLight, packedOverlay,
                        spec.modelKey(), stack,
                        com.taczbastion.item.PlateCarrierStorage.hasPlate(stack, com.taczbastion.item.PlateCarrierStorage.SLOT_FRONT)
                );
                ModularModuleRenderer.renderCarrierModules(
                        poseStack, bufferSource, packedLight, packedOverlay, stack, null
                );
            } else if (stack.getItem() instanceof com.taczbastion.item.TacticalHelmetItem) {
                HelmetModuleRenderer.renderHelmetModules(
                        poseStack, bufferSource, packedLight, packedOverlay, stack
                );
            } else if (stack.getItem() instanceof com.taczbastion.item.ChestRigItem) {
                FlagPatchRenderer.renderChestRigFlagPatch(
                        poseStack, bufferSource, packedLight, packedOverlay,
                        spec.modelKey(), stack
                );
            }
        } finally {
            HelmetModuleRenderer.resetPreviewPose(model, spec.modelKey());
            poseStack.popPose();
        }
    }

    private static void applyContextTransform(PoseStack poseStack, ItemDisplayContext ctx, ItemRenderSpec spec) {
        switch (ctx) {
            case GUI -> {
                // 3/4 等轴俯视展示角：让物品栏内所有装备像 TACZ 枪械一样呈立体 3D 展示
                poseStack.scale(spec.guiScale(), spec.guiScale(), spec.guiScale());
                if (spec.modelKey().startsWith("tool_etool_")) {
                    poseStack.mulPose(Axis.ZP.rotationDegrees(-38.0F));
                }
                float pitch = spec.modelKey().startsWith("breach_") ? 44.0F : 22.0F;
                poseStack.mulPose(Axis.XP.rotationDegrees(pitch));
                poseStack.mulPose(Axis.YP.rotationDegrees(148.0F));
            }
            case FIRST_PERSON_RIGHT_HAND, FIRST_PERSON_LEFT_HAND -> {
                int side = (ctx == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND) ? 1 : -1;
                boolean isPlate = spec.modelKey().startsWith("plate_");
                poseStack.translate(side * 0.04F, -0.02F, -0.06F);
                if (spec.modelKey().startsWith("tool_etool_")) {
                    poseStack.translate(0.0F, 0.24F, 0.0F);
                }
                poseStack.scale(spec.firstPersonScale(), spec.firstPersonScale(), spec.firstPersonScale());
                poseStack.mulPose(Axis.XP.rotationDegrees(8.0F));
                poseStack.mulPose(Axis.YP.rotationDegrees(isPlate ? (side * 145.0F) : (side * 135.0F)));
            }
            case THIRD_PERSON_RIGHT_HAND, THIRD_PERSON_LEFT_HAND -> {
                int side = (ctx == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND) ? 1 : -1;
                if (spec.modelKey().startsWith("tool_etool_")) {
                    // 对齐原版铲类第三人称握姿（ItemInHandLayer 已预旋 XP(-90) + YP(180)，+Y 朝前、+Z 朝上）
                    poseStack.translate(0.0F, 0.02F, 0.03F);
                    poseStack.scale(spec.thirdPersonScale(), spec.thirdPersonScale(), spec.thirdPersonScale());
                    poseStack.mulPose(Axis.XP.rotationDegrees(-10.0F));
                    poseStack.mulPose(Axis.YP.rotationDegrees(side * 90.0F));
                    poseStack.translate(0.0F, 0.32F, 0.0F);
                    break;
                }
                poseStack.translate(0.0F, 0.08F, 0.02F);
                poseStack.scale(spec.thirdPersonScale(), spec.thirdPersonScale(), spec.thirdPersonScale());
                poseStack.mulPose(Axis.XP.rotationDegrees(15.0F));
                poseStack.mulPose(Axis.YP.rotationDegrees(side * 160.0F));
            }
            case GROUND -> {
                poseStack.translate(0.0F, -0.02F, 0.0F);
                poseStack.scale(spec.groundScale(), spec.groundScale(), spec.groundScale());
            }
            case FIXED -> {
                float s = spec.guiScale() * 0.95F;
                poseStack.scale(s, s, s);
                poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
            }
            case HEAD -> {
                poseStack.scale(0.85F, 0.85F, 0.85F);
            }
            default -> poseStack.scale(spec.groundScale(), spec.groundScale(), spec.groundScale());
        }
    }

    private static boolean isTranslucentModel(String modelKey) {
        return "helmet_zsh1_2m".equals(modelKey)
                || "helmet_wj03_riot".equals(modelKey)
                || "helmet_k6_3".equals(modelKey)
                || "grenade_ru_molotov".equals(modelKey)
                || modelKey.startsWith("helmet_mod_visor_gasmask_")
                || modelKey.startsWith("gasmask_");
    }

    /**
     * 供工作台 3D 预览舞台使用：复用物品注册的 ItemRenderSpec 居中/缩放并按玩家拖拽角渲染完整 Bedrock 模型。
     */
    public static boolean renderCustomPreview(
            ItemStack stack,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            float yawDeg,
            float pitchDeg
    ) {
        if (stack.isEmpty()) {
            return false;
        }
        ItemRenderSpec spec = resolveSpec(stack.getItem());
        if (spec == null) {
            return false;
        }
        BedrockModel model = BedrockModelManager.INSTANCE.getSharedModel(spec.modelKey());
        if (model == null) {
            return false;
        }
        ResourceLocation texture = BedrockModelManager.INSTANCE.getTexture(spec.modelKey());
        ArmorModelPoseHelper.applyForStack(model, spec.modelKey(), stack);
        HelmetModuleRenderer.applyPreviewPose(model, spec.modelKey(), stack);
        if (stack.getItem() instanceof OrdnanceCrateBlockItem) {
            BedrockBone lidBone = model.getBone("crate_lid");
            if (lidBone != null) {
                lidBone.rotation.identity();
            }
        }

        poseStack.pushPose();
        try {
            float previewScale = spec.guiScale()
                    * (stack.getItem() instanceof com.taczbastion.item.HelmetModuleItem ? 0.86F : 1.0F);
            poseStack.scale(previewScale, previewScale, previewScale);
            poseStack.mulPose(Axis.XP.rotationDegrees(pitchDeg));
            poseStack.mulPose(Axis.YP.rotationDegrees(yawDeg));
            poseStack.translate(spec.centerXPx() / 16.0F, -spec.centerYPx() / 16.0F, -spec.centerZPx() / 16.0F);

            model.renderToBuffer(
                    poseStack,
                    bufferSource.getBuffer(isTranslucentModel(spec.modelKey())
                            ? RenderType.entityTranslucent(texture)
                            : RenderType.entityCutoutNoCull(texture)),
                    LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY
            );
            HelmetModuleRenderer.renderPreviewEmissive(
                    poseStack, bufferSource, spec.modelKey(), stack, OverlayTexture.NO_OVERLAY
            );
            return true;
        } finally {
            HelmetModuleRenderer.resetPreviewPose(model, spec.modelKey());
            poseStack.popPose();
        }
    }

    /**
     * 供现实世界工作台台面使用：按物品真实包围盒自动放缩并贴合台垫/夹具表面渲染。
     */
    public static boolean renderWorldTabletopPreview(
            ItemStack stack,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            int packedOverlay,
            float yawDeg,
            float pitchDeg,
            boolean isOrdnanceBench,
            boolean insideClamp
    ) {
        if (stack.isEmpty()) {
            return false;
        }
        ItemRenderSpec spec = resolveSpec(stack.getItem());
        if (spec == null) {
            return false;
        }
        BedrockModel model = BedrockModelManager.INSTANCE.getSharedModel(spec.modelKey());
        if (model == null) {
            return false;
        }
        ResourceLocation texture = BedrockModelManager.INSTANCE.getTexture(spec.modelKey());
        ArmorModelPoseHelper.applyForStack(model, spec.modelKey(), stack);
        HelmetModuleRenderer.applyPreviewPose(model, spec.modelKey(), stack);
        if (stack.getItem() instanceof OrdnanceCrateBlockItem) {
            BedrockBone lidBone = model.getBone("crate_lid");
            if (lidBone != null) {
                lidBone.rotation.identity();
            }
        }

        try {
            TabletopBounds bounds = TABLETOP_BOUNDS_CACHE.computeIfAbsent(
                    stack.getItem(), item -> computeModelBounds(model, spec));
            float worldScale = computeTabletopScale(stack.getItem(), bounds, spec, isOrdnanceBench, insideClamp);
            float basePitch = resolveRestingPitch(stack.getItem());
            float clampedDragPitch = Mth.clamp(pitchDeg * 0.25F, -10.0F, 18.0F);
            float finalPitch = basePitch + clampedDragPitch;

            float halfH = Math.max(0.02F, bounds.height() * 0.5F);
            float halfD = Math.max(0.02F, bounds.depth() * 0.5F);
            float pitchRad = Math.abs(finalPitch) * Mth.DEG_TO_RAD;
            float tiltClearance = Math.max(0.0F,
                    halfD * Mth.sin(pitchRad) - halfH * (1.0F - Mth.cos(pitchRad)));
            float centerYFromModel = (bounds.minY() + bounds.maxY()) * 0.5F;
            float anchorShiftY = (spec.centerYPx() / 16.0F) - centerYFromModel;
            float liftY = (centerYFromModel - bounds.minY() + tiltClearance) * worldScale;
            lastTabletopAnchorHeight = Mth.clamp(liftY + halfH * worldScale * 0.40F, 0.08F, 0.52F);

            int sky = LightTexture.sky(packedLight);
            int block = Math.max(LightTexture.block(packedLight), 6);
            int worldLight = LightTexture.pack(block, sky);

            poseStack.pushPose();
            try {
                poseStack.translate(0.0F, liftY, 0.0F);
                poseStack.scale(worldScale, worldScale, worldScale);
                poseStack.mulPose(Axis.YP.rotationDegrees(yawDeg));
                poseStack.mulPose(Axis.XP.rotationDegrees(finalPitch));
                if (stack.getItem() instanceof EntrenchingShovelItem) {
                    poseStack.mulPose(Axis.ZP.rotationDegrees(-24.0F));
                }
                poseStack.translate(
                        spec.centerXPx() / 16.0F,
                        -(spec.centerYPx() / 16.0F) + anchorShiftY,
                        -spec.centerZPx() / 16.0F
                );

                model.renderToBuffer(
                        poseStack,
                        bufferSource.getBuffer(isTranslucentModel(spec.modelKey())
                                ? RenderType.entityTranslucent(texture)
                                : RenderType.entityCutoutNoCull(texture)),
                        worldLight,
                        packedOverlay
                );
                HelmetModuleRenderer.renderPreviewEmissive(
                        poseStack, bufferSource, spec.modelKey(), stack, packedOverlay
                );
                if (stack.getItem() instanceof PlateCarrierItem) {
                    FlagPatchRenderer.renderChestFlagPatch(
                            poseStack, bufferSource, worldLight, packedOverlay,
                            spec.modelKey(), stack, false
                    );
                    ModularModuleRenderer.renderCarrierModules(
                            poseStack, bufferSource, worldLight, packedOverlay, stack, null
                    );
                } else if (stack.getItem() instanceof TacticalHelmetItem) {
                    HelmetModuleRenderer.renderHelmetModules(
                            poseStack, bufferSource, worldLight, packedOverlay, stack
                    );
                } else if (stack.getItem() instanceof ChestRigItem) {
                    FlagPatchRenderer.renderChestRigFlagPatch(
                            poseStack, bufferSource, worldLight, packedOverlay,
                            spec.modelKey(), stack
                    );
                }
                return true;
            } finally {
                poseStack.popPose();
            }
        } finally {
            HelmetModuleRenderer.resetPreviewPose(model, spec.modelKey());
        }
    }

    private static float computeTabletopScale(
            Item item,
            TabletopBounds bounds,
            ItemRenderSpec spec,
            boolean isOrdnanceBench,
            boolean insideClamp
    ) {
        if (isOrdnanceBench) {
            if (insideClamp || item instanceof GrenadeItem) {
                float byHoriz = 0.18F / Math.max(0.06F, bounds.horizSpan());
                float byHeight = 0.26F / Math.max(0.06F, bounds.height());
                return Mth.clamp(Math.min(byHoriz, byHeight), 0.52F, 0.88F);
            }
            if (item instanceof OrdnanceCrateBlockItem) {
                return Mth.clamp(0.32F / Math.max(0.10F, bounds.maxSpan()), 0.24F, 0.42F);
            }
            if (item instanceof EntrenchingShovelItem) {
                return Mth.clamp(0.38F / Math.max(0.10F, bounds.maxSpan()), 0.26F, 0.44F);
            }
            return Mth.clamp(0.29F / Math.max(0.08F, bounds.maxSpan()), 0.36F, 0.95F);
        }

        if (item instanceof PlateCarrierItem || item instanceof ChestRigItem) {
            return Mth.clamp(0.46F / Math.max(0.10F, bounds.maxSpan()), 0.44F, 0.78F);
        }
        if (item instanceof TacticalHelmetItem) {
            return Mth.clamp(0.42F / Math.max(0.10F, bounds.maxSpan()), 0.46F, 0.76F);
        }
        if (item instanceof BallisticPlateItem || item instanceof ModularArmorPieceItem) {
            return Mth.clamp(0.38F / Math.max(0.10F, bounds.maxSpan()), 0.42F, 0.78F);
        }
        if (item instanceof HelmetModuleItem) {
            return Mth.clamp(0.34F / Math.max(0.06F, bounds.maxSpan()), 0.44F, 1.50F);
        }
        if (item == ModItems.BALLISTIC_DUMMY.get() || item == ModItems.LINKED_BALLISTIC_DUMMY.get()) {
            return Mth.clamp(0.56F / Math.max(0.20F, bounds.maxSpan()), 0.20F, 0.34F);
        }
        return Mth.clamp(0.36F / Math.max(0.10F, bounds.maxSpan()), 0.24F, 0.85F) * Math.min(1.15F, Math.max(0.85F, spec.guiScale()));
    }

    private static float resolveRestingPitch(Item item) {
        if (item instanceof PlateCarrierItem || item instanceof ChestRigItem) {
            return -8.0F;
        }
        if (item instanceof BallisticPlateItem) {
            return -14.0F;
        }
        if (item instanceof DetonatorItem || item instanceof DefusePliersItem) {
            return -12.0F;
        }
        return 0.0F;
    }

    private static TabletopBounds computeModelBounds(BedrockModel model, ItemRenderSpec spec) {
        float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY, minZ = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY, maxZ = Float.NEGATIVE_INFINITY;
        Vector3f tmp = new Vector3f();
        boolean found = false;

        for (BedrockBone bone : model.getBoneIndexes()) {
            if (!isBoneChainVisible(bone) || bone.cubes.isEmpty()) {
                continue;
            }
            Matrix4f mat = bone.getGlobalTransform();
            for (BedrockCube cube : bone.cubes) {
                float x0 = cube.x();
                float y0 = cube.y();
                float z0 = cube.z();
                float x1 = x0 + cube.width();
                float y1 = y0 + cube.height();
                float z1 = z0 + cube.depth();
                for (int mask = 0; mask < 8; mask++) {
                    tmp.set(
                            (mask & 1) == 0 ? x0 : x1,
                            (mask & 2) == 0 ? y0 : y1,
                            (mask & 4) == 0 ? z0 : z1
                    );
                    mat.transformPosition(tmp);
                    minX = Math.min(minX, tmp.x);
                    maxX = Math.max(maxX, tmp.x);
                    minY = Math.min(minY, tmp.y);
                    maxY = Math.max(maxY, tmp.y);
                    minZ = Math.min(minZ, tmp.z);
                    maxZ = Math.max(maxZ, tmp.z);
                    found = true;
                }
            }
        }
        if (!found) {
            float cy = spec.centerYPx() / 16.0F;
            return new TabletopBounds(0.0F, Math.max(0.25F, cy * 2.0F), 0.35F, Math.max(0.25F, cy * 2.0F), 0.35F);
        }
        return new TabletopBounds(
                minY,
                maxY,
                Math.max(0.04F, maxX - minX),
                Math.max(0.04F, maxY - minY),
                Math.max(0.04F, maxZ - minZ)
        );
    }

    private static boolean isBoneChainVisible(BedrockBone bone) {
        BedrockBone cur = bone;
        while (cur != null) {
            if (!cur.visible) {
                return false;
            }
            cur = cur.parent;
        }
        return true;
    }
}
