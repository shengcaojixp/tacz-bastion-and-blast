package com.taczbastion.item;

import net.minecraft.ChatFormatting;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * 战术弹挂全系规格表（美系 10 款 + 俄系 10 款 + 中系 10 款 = 共 30 款）：
 * 将构型、分级、主/副携行袋格数、移速惩罚、魔术贴挂点与 3D 鼓包骨骼数量统一收拢于此，
 * 避免物品、容器菜单、属性系统与渲染器各处硬编码。
 */
public record ChestRigSpec(
        String modelKey,
        Faction faction,
        HelmetModuleSpec.GearTier tier,
        RigStyle style,
        int pouchSlots,
        int magSlots,
        float speedPenalty,
        boolean supportsFlagPatch,
        @Nullable float[] patchAnchorPx,
        int visualPouchCount,
        boolean hasButtpack
) {
    public enum Faction {
        US, RU, CN
    }

    public enum RigStyle {
        MICRO("tooltip.tacz_bnb.rig.style.micro", ChatFormatting.AQUA),
        STANDARD("tooltip.tacz_bnb.rig.style.standard", ChatFormatting.GREEN),
        HARNESS("tooltip.tacz_bnb.rig.style.harness", ChatFormatting.YELLOW),
        HEAVY("tooltip.tacz_bnb.rig.style.heavy", ChatFormatting.GOLD);

        private final String translationKey;
        private final ChatFormatting color;

        RigStyle(String translationKey, ChatFormatting color) {
            this.translationKey = translationKey;
            this.color = color;
        }

        public String translationKey() {
            return translationKey;
        }

        public ChatFormatting color() {
            return color;
        }
    }

    // ==================== 美系 10 款 (US T1 ~ T4) ====================
    public static final ChestRigSpec US_M1956 = new ChestRigSpec(
            "rig_us_m1956", Faction.US, HelmetModuleSpec.GearTier.TIER_1, RigStyle.HARNESS,
            8, 4, 0.020F, false, null, 6, true);
    public static final ChestRigSpec US_ALICE_LC2 = new ChestRigSpec(
            "rig_us_alice_lc2", Faction.US, HelmetModuleSpec.GearTier.TIER_1, RigStyle.HARNESS,
            10, 6, 0.025F, false, null, 6, true);
    public static final ChestRigSpec US_LBV88 = new ChestRigSpec(
            "rig_us_lbv88", Faction.US, HelmetModuleSpec.GearTier.TIER_2, RigStyle.STANDARD,
            8, 6, 0.020F, false, null, 6, false);
    public static final ChestRigSpec US_FLC_MOLLE = new ChestRigSpec(
            "rig_us_flc_molle", Faction.US, HelmetModuleSpec.GearTier.TIER_2, RigStyle.STANDARD,
            10, 6, 0.025F, false, null, 6, false);
    public static final ChestRigSpec US_TAP_OCP = new ChestRigSpec(
            "rig_us_tap_ocp", Faction.US, HelmetModuleSpec.GearTier.TIER_2, RigStyle.STANDARD,
            9, 6, 0.020F, true, new float[]{0.0F, 8.68F, -3.425F, 0.40F}, 6, false);
    public static final ChestRigSpec US_EAGLE_RRV = new ChestRigSpec(
            "rig_us_eagle_rrv", Faction.US, HelmetModuleSpec.GearTier.TIER_3, RigStyle.STANDARD,
            10, 6, 0.025F, true, new float[]{0.0F, 9.62F, -3.405F, 0.58F}, 6, false);
    public static final ChestRigSpec US_MAYFLOWER_UW = new ChestRigSpec(
            "rig_us_mayflower_uw", Faction.US, HelmetModuleSpec.GearTier.TIER_3, RigStyle.HEAVY,
            12, 8, 0.030F, true, new float[]{0.0F, 8.78F, -3.425F, 0.46F}, 6, false);
    public static final ChestRigSpec US_HALEY_D3CRM = new ChestRigSpec(
            "rig_us_haley_d3crm", Faction.US, HelmetModuleSpec.GearTier.TIER_3, RigStyle.MICRO,
            7, 5, 0.005F, true, new float[]{0.0F, 7.12F, -4.345F, 0.52F}, 6, false);
    public static final ChestRigSpec US_SPIRITUS_MK5 = new ChestRigSpec(
            "rig_us_spiritus_mk5", Faction.US, HelmetModuleSpec.GearTier.TIER_4, RigStyle.MICRO,
            9, 6, 0.008F, true, new float[]{0.0F, 6.86F, -4.325F, 0.52F}, 6, false);
    public static final ChestRigSpec US_CRYE_AIRLITE = new ChestRigSpec(
            "rig_us_crye_airlite", Faction.US, HelmetModuleSpec.GearTier.TIER_4, RigStyle.HEAVY,
            14, 9, 0.025F, true, new float[]{0.0F, 9.00F, -3.405F, 0.40F}, 6, true);

    // ==================== 俄系 10 款 (RU T1 ~ T4) ====================
    public static final ChestRigSpec RU_LIFCHIK = new ChestRigSpec(
            "rig_ru_lifchik", Faction.RU, HelmetModuleSpec.GearTier.TIER_1, RigStyle.STANDARD,
            7, 5, 0.015F, false, null, 6, false);
    public static final ChestRigSpec RU_POYAS_A = new ChestRigSpec(
            "rig_ru_poyas_a", Faction.RU, HelmetModuleSpec.GearTier.TIER_1, RigStyle.STANDARD,
            8, 6, 0.020F, false, null, 6, false);
    public static final ChestRigSpec RU_6SH92 = new ChestRigSpec(
            "rig_ru_6sh92", Faction.RU, HelmetModuleSpec.GearTier.TIER_2, RigStyle.STANDARD,
            10, 6, 0.025F, false, null, 6, true);
    public static final ChestRigSpec RU_GRAD2 = new ChestRigSpec(
            "rig_ru_grad2", Faction.RU, HelmetModuleSpec.GearTier.TIER_2, RigStyle.STANDARD,
            10, 6, 0.025F, false, null, 6, false);
    public static final ChestRigSpec RU_SMERSH_AK = new ChestRigSpec(
            "rig_ru_smersh_ak", Faction.RU, HelmetModuleSpec.GearTier.TIER_3, RigStyle.HARNESS,
            14, 8, 0.030F, false, null, 6, true);
    public static final ChestRigSpec RU_6SH112 = new ChestRigSpec(
            "rig_ru_6sh112", Faction.RU, HelmetModuleSpec.GearTier.TIER_3, RigStyle.STANDARD,
            11, 7, 0.025F, false, null, 6, false);
    public static final ChestRigSpec RU_ALPHA_RIG = new ChestRigSpec(
            "rig_ru_alpha_rig", Faction.RU, HelmetModuleSpec.GearTier.TIER_3, RigStyle.HEAVY,
            12, 8, 0.025F, true, new float[]{0.0F, 8.80F, -3.425F, 0.46F}, 6, false);
    public static final ChestRigSpec RU_6SH117 = new ChestRigSpec(
            "rig_ru_6sh117", Faction.RU, HelmetModuleSpec.GearTier.TIER_4, RigStyle.HEAVY,
            15, 9, 0.035F, true, new float[]{0.0F, 9.62F, -3.345F, 0.46F}, 6, true);
    public static final ChestRigSpec RU_WARTECH_MK3 = new ChestRigSpec(
            "rig_ru_wartech_mk3", Faction.RU, HelmetModuleSpec.GearTier.TIER_4, RigStyle.MICRO,
            8, 5, 0.005F, true, new float[]{0.0F, 7.14F, -4.345F, 0.50F}, 6, false);
    public static final ChestRigSpec RU_ARS_ARMA_D3CR = new ChestRigSpec(
            "rig_ru_ars_arma_d3cr", Faction.RU, HelmetModuleSpec.GearTier.TIER_4, RigStyle.MICRO,
            10, 7, 0.010F, true, new float[]{0.0F, 6.85F, -4.325F, 0.50F}, 6, false);

    // ==================== 中系 10 款 (CN T1 ~ T4，含已有 56 式) ====================
    public static final ChestRigSpec CN_TYPE56 = new ChestRigSpec(
            "type_56_chest_rig", Faction.CN, HelmetModuleSpec.GearTier.TIER_1, RigStyle.STANDARD,
            6, 4, 0.010F, false, null, 6, false);
    public static final ChestRigSpec CN_TYPE81 = new ChestRigSpec(
            "rig_cn_type81", Faction.CN, HelmetModuleSpec.GearTier.TIER_1, RigStyle.STANDARD,
            8, 6, 0.015F, false, null, 6, false);
    public static final ChestRigSpec CN_TYPE95_01 = new ChestRigSpec(
            "rig_cn_type95_01", Faction.CN, HelmetModuleSpec.GearTier.TIER_2, RigStyle.STANDARD,
            9, 6, 0.020F, false, null, 6, false);
    public static final ChestRigSpec CN_TYPE07_WL = new ChestRigSpec(
            "rig_cn_type07_wl", Faction.CN, HelmetModuleSpec.GearTier.TIER_2, RigStyle.STANDARD,
            10, 6, 0.022F, false, null, 6, false);
    public static final ChestRigSpec CN_TYPE07_ARID = new ChestRigSpec(
            "rig_cn_type07_arid", Faction.CN, HelmetModuleSpec.GearTier.TIER_2, RigStyle.STANDARD,
            9, 6, 0.018F, true, new float[]{0.0F, 8.56F, -3.405F, 0.46F}, 6, false);
    public static final ChestRigSpec CN_SWAT_TAC = new ChestRigSpec(
            "rig_cn_swat_tac", Faction.CN, HelmetModuleSpec.GearTier.TIER_3, RigStyle.STANDARD,
            10, 6, 0.020F, true, new float[]{0.0F, 9.57F, -3.365F, 0.56F}, 6, false);
    public static final ChestRigSpec CN_TYPE15_SOF = new ChestRigSpec(
            "rig_cn_type15_sof", Faction.CN, HelmetModuleSpec.GearTier.TIER_3, RigStyle.MICRO,
            8, 5, 0.008F, true, new float[]{0.0F, 7.12F, -4.265F, 0.50F}, 6, false);
    public static final ChestRigSpec CN_TYPE19_STARRY = new ChestRigSpec(
            "rig_cn_type19_starry", Faction.CN, HelmetModuleSpec.GearTier.TIER_3, RigStyle.STANDARD,
            11, 7, 0.020F, true, new float[]{0.0F, 8.76F, -3.425F, 0.44F}, 6, false);
    public static final ChestRigSpec CN_TYPE21_MICRO = new ChestRigSpec(
            "rig_cn_type21_micro", Faction.CN, HelmetModuleSpec.GearTier.TIER_4, RigStyle.MICRO,
            9, 6, 0.005F, true, new float[]{0.0F, 6.86F, -4.325F, 0.52F}, 6, false);
    public static final ChestRigSpec CN_NORINCO_HEAVY = new ChestRigSpec(
            "rig_cn_norinco_heavy", Faction.CN, HelmetModuleSpec.GearTier.TIER_4, RigStyle.HEAVY,
            15, 9, 0.030F, true, new float[]{0.0F, 9.16F, -3.445F, 0.52F}, 6, true);

    private static final Map<String, ChestRigSpec> SPECS = Map.ofEntries(
            Map.entry(US_M1956.modelKey, US_M1956),
            Map.entry(US_ALICE_LC2.modelKey, US_ALICE_LC2),
            Map.entry(US_LBV88.modelKey, US_LBV88),
            Map.entry(US_FLC_MOLLE.modelKey, US_FLC_MOLLE),
            Map.entry(US_TAP_OCP.modelKey, US_TAP_OCP),
            Map.entry(US_EAGLE_RRV.modelKey, US_EAGLE_RRV),
            Map.entry(US_MAYFLOWER_UW.modelKey, US_MAYFLOWER_UW),
            Map.entry(US_HALEY_D3CRM.modelKey, US_HALEY_D3CRM),
            Map.entry(US_SPIRITUS_MK5.modelKey, US_SPIRITUS_MK5),
            Map.entry(US_CRYE_AIRLITE.modelKey, US_CRYE_AIRLITE),
            Map.entry(RU_LIFCHIK.modelKey, RU_LIFCHIK),
            Map.entry(RU_POYAS_A.modelKey, RU_POYAS_A),
            Map.entry(RU_6SH92.modelKey, RU_6SH92),
            Map.entry(RU_GRAD2.modelKey, RU_GRAD2),
            Map.entry(RU_SMERSH_AK.modelKey, RU_SMERSH_AK),
            Map.entry(RU_6SH112.modelKey, RU_6SH112),
            Map.entry(RU_ALPHA_RIG.modelKey, RU_ALPHA_RIG),
            Map.entry(RU_6SH117.modelKey, RU_6SH117),
            Map.entry(RU_WARTECH_MK3.modelKey, RU_WARTECH_MK3),
            Map.entry(RU_ARS_ARMA_D3CR.modelKey, RU_ARS_ARMA_D3CR),
            Map.entry(CN_TYPE56.modelKey, CN_TYPE56),
            Map.entry(CN_TYPE81.modelKey, CN_TYPE81),
            Map.entry(CN_TYPE95_01.modelKey, CN_TYPE95_01),
            Map.entry(CN_TYPE07_WL.modelKey, CN_TYPE07_WL),
            Map.entry(CN_TYPE07_ARID.modelKey, CN_TYPE07_ARID),
            Map.entry(CN_SWAT_TAC.modelKey, CN_SWAT_TAC),
            Map.entry(CN_TYPE15_SOF.modelKey, CN_TYPE15_SOF),
            Map.entry(CN_TYPE19_STARRY.modelKey, CN_TYPE19_STARRY),
            Map.entry(CN_TYPE21_MICRO.modelKey, CN_TYPE21_MICRO),
            Map.entry(CN_NORINCO_HEAVY.modelKey, CN_NORINCO_HEAVY)
    );

    @Nullable
    public static ChestRigSpec of(@Nullable String modelKey) {
        return modelKey == null ? null : SPECS.get(modelKey);
    }

    public static ChestRigSpec ofOrDefault(@Nullable String modelKey) {
        ChestRigSpec spec = of(modelKey);
        return spec != null ? spec : CN_TYPE56;
    }

    public static ChestRigSpec of(@Nullable ItemStack stack) {
        if (stack != null && stack.getItem() instanceof ChestRigItem rig) {
            return rig.getSpec();
        }
        return CN_TYPE56;
    }
}
