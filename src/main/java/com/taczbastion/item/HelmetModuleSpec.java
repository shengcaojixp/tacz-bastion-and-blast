package com.taczbastion.item;

import net.minecraft.ChatFormatting;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * 头盔外挂配件规格表：将每款配件的类别、分级、电池容量与外置电池包供电权重收拢到同一处，
 * 避免 HelmetStorage、渲染器与服务端耗电逻辑各自硬编码 modelKey 字符串。
 */
public record HelmetModuleSpec(
        String modelKey,
        Category category,
        GearTier tier,
        int batteryMax,
        int auxDrainWeight
) {
    public enum GearTier {
        TIER_1("tooltip.tacz_bnb.gear_tier.1", ChatFormatting.GRAY),
        TIER_2("tooltip.tacz_bnb.gear_tier.2", ChatFormatting.GREEN),
        TIER_3("tooltip.tacz_bnb.gear_tier.3", ChatFormatting.AQUA),
        TIER_4("tooltip.tacz_bnb.gear_tier.4", ChatFormatting.GOLD);

        private final String translationKey;
        private final ChatFormatting color;

        GearTier(String translationKey, ChatFormatting color) {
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

    public enum Category {
        NVG,
        GOGGLES,
        TASK_LIGHT,
        HEADSET,
        IR_STROBE,
        COUNTERWEIGHT,
        VISOR,
        CAMERA
    }

    public enum VisorCoverage {
        NONE,
        FULL_FACE,
        UPPER_EYE,
        LOWER_MANDIBLE
    }

    /** 耳机音频压限与拾音放大规格（集中维护，消除 ComTacAudioHandler 中散落的字符串 switch）。 */
    public record HeadsetAudioProfile(
            float blastScale,
            float gunScale,
            float gunDist,
            float pickupScale,
            float pickupMax
    ) {
        public static final HeadsetAudioProfile DEFAULT = new HeadsetAudioProfile(0.38F, 0.56F, 14.0F, 2.40F, 1.60F);
        public static final HeadsetAudioProfile ENTRY_T1 = new HeadsetAudioProfile(0.42F, 0.60F, 14.0F, 2.30F, 1.60F);
        public static final HeadsetAudioProfile MID_SORDIN = new HeadsetAudioProfile(0.42F, 0.60F, 14.0F, 2.50F, 1.60F);
        public static final HeadsetAudioProfile MID_COMMS = new HeadsetAudioProfile(0.38F, 0.56F, 14.0F, 2.50F, 1.60F);
        public static final HeadsetAudioProfile MID_SHG = new HeadsetAudioProfile(0.35F, 0.52F, 14.0F, 2.40F, 1.60F);
        public static final HeadsetAudioProfile MID_BONE = new HeadsetAudioProfile(0.35F, 0.52F, 14.0F, 2.45F, 1.60F);
        public static final HeadsetAudioProfile HEAVY_SUPPRESS = new HeadsetAudioProfile(0.26F, 0.42F, 16.0F, 2.35F, 1.60F);
        public static final HeadsetAudioProfile TAC_PRO = new HeadsetAudioProfile(0.32F, 0.48F, 14.0F, 2.65F, 1.60F);
        public static final HeadsetAudioProfile FLAGSHIP_DIGITAL = new HeadsetAudioProfile(0.30F, 0.45F, 14.0F, 2.85F, 1.80F);

        public float effectiveBlastScale(boolean auxBoost) {
            return auxBoost ? blastScale * 0.85F : blastScale;
        }

        public float effectiveGunScale(boolean auxBoost) {
            return auxBoost ? gunScale * 0.85F : gunScale;
        }

        public float effectivePickupScale(boolean auxBoost) {
            return auxBoost ? pickupScale * 1.15F : pickupScale;
        }
    }

    /** 导轨战术灯白光/红光射程与亮度规格（集中维护，消除 TaskLightSpotlightRenderer 中的字符串 switch）。 */
    public record TaskLightBeamProfile(
            float whiteRange,
            float redRange,
            float whitePower,
            float redPower
    ) {
        public static final TaskLightBeamProfile DEFAULT = new TaskLightBeamProfile(20.0F, 8.0F, 0.98F, 0.55F);
        public static final TaskLightBeamProfile T1_MICRO = new TaskLightBeamProfile(14.0F, 6.0F, 0.85F, 0.50F);
        public static final TaskLightBeamProfile T2_RSTAR = new TaskLightBeamProfile(20.0F, 8.0F, 1.00F, 0.58F);
        public static final TaskLightBeamProfile T2_6E2 = new TaskLightBeamProfile(21.0F, 8.5F, 1.00F, 0.58F);
        public static final TaskLightBeamProfile T2_TAC = new TaskLightBeamProfile(22.0F, 9.0F, 1.04F, 0.60F);
        public static final TaskLightBeamProfile T3_ARMYTEK = new TaskLightBeamProfile(24.0F, 10.0F, 1.08F, 0.62F);
        public static final TaskLightBeamProfile T3_TA30C = new TaskLightBeamProfile(25.0F, 10.5F, 1.08F, 0.62F);
        public static final TaskLightBeamProfile T3_HIGH = new TaskLightBeamProfile(28.0F, 11.0F, 1.12F, 0.65F);

        public float resolveRange(boolean isRed, boolean auxBoost) {
            float base = isRed ? redRange : whiteRange;
            return auxBoost ? base * 1.22F : base;
        }

        public float resolvePower(boolean isRed, boolean auxBoost) {
            float base = isRed ? redPower : whitePower;
            return auxBoost ? base * 1.15F : base;
        }
    }

    /** 面罩/头盔内置面盾第一人称 HUD 贴图与防弹玻璃裂纹规则（集中维护，消除 GogglesEffectHandler 硬编码）。 */
    public record VisorHudProfile(
            String texturePath,
            boolean hasBallisticGlass,
            boolean windowedTitanium
    ) {
        public static final VisorHudProfile DEFAULT_POLY = new VisorHudProfile("textures/gui/visor_polycarbonate.png", true, false);
    }

    public static final int DEFAULT_BATTERY_MAX = 3600;
    public static final int COUNTERWEIGHT_BATTERY_MAX = 14400;

    public static final HelmetModuleSpec NVG_PVS14 = new HelmetModuleSpec(
            "helmet_mod_nvg_pvs14", Category.NVG, GearTier.TIER_2, DEFAULT_BATTERY_MAX, 1
    );
    public static final HelmetModuleSpec NVG_GPNVG18 = new HelmetModuleSpec(
            "helmet_mod_nvg_gpnvg18", Category.NVG, GearTier.TIER_4, DEFAULT_BATTERY_MAX, 2
    );
    public static final HelmetModuleSpec NVG_PVS7 = new HelmetModuleSpec(
            "helmet_mod_nvg_pvs7", Category.NVG, GearTier.TIER_1, DEFAULT_BATTERY_MAX, 1
    );
    public static final HelmetModuleSpec NVG_PVS15 = new HelmetModuleSpec(
            "helmet_mod_nvg_pvs15", Category.NVG, GearTier.TIER_2, DEFAULT_BATTERY_MAX, 1
    );
    public static final HelmetModuleSpec NVG_PVS31A = new HelmetModuleSpec(
            "helmet_mod_nvg_pvs31a", Category.NVG, GearTier.TIER_3, 4200, 1
    );
    public static final HelmetModuleSpec NVG_DTNVS = new HelmetModuleSpec(
            "helmet_mod_nvg_dtnvs", Category.NVG, GearTier.TIER_3, 3800, 1
    );
    public static final HelmetModuleSpec NVG_ENVGB = new HelmetModuleSpec(
            "helmet_mod_nvg_envgb", Category.NVG, GearTier.TIER_4, DEFAULT_BATTERY_MAX, 2
    );
    public static final HelmetModuleSpec NVG_PNV10T = new HelmetModuleSpec(
            "helmet_mod_nvg_pnv10t", Category.NVG, GearTier.TIER_1, DEFAULT_BATTERY_MAX, 1
    );
    public static final HelmetModuleSpec NVG_1PN105 = new HelmetModuleSpec(
            "helmet_mod_nvg_1pn105", Category.NVG, GearTier.TIER_1, DEFAULT_BATTERY_MAX, 1
    );
    public static final HelmetModuleSpec NVG_1PN138 = new HelmetModuleSpec(
            "helmet_mod_nvg_1pn138", Category.NVG, GearTier.TIER_2, DEFAULT_BATTERY_MAX, 1
    );
    public static final HelmetModuleSpec NVG_PN21K = new HelmetModuleSpec(
            "helmet_mod_nvg_pn21k", Category.NVG, GearTier.TIER_3, 3800, 1
    );
    public static final HelmetModuleSpec NVG_DEDAL_DVS8 = new HelmetModuleSpec(
            "helmet_mod_nvg_dedal_dvs8", Category.NVG, GearTier.TIER_3, 4200, 1
    );
    public static final HelmetModuleSpec NVG_KATOD_ONVS = new HelmetModuleSpec(
            "helmet_mod_nvg_katod_onvs", Category.NVG, GearTier.TIER_4, DEFAULT_BATTERY_MAX, 2
    );
    public static final HelmetModuleSpec NVG_CN_WGG1 = new HelmetModuleSpec(
            "helmet_mod_nvg_cn_wgg1", Category.NVG, GearTier.TIER_1, DEFAULT_BATTERY_MAX, 1
    );
    public static final HelmetModuleSpec NVG_CN_QGF19 = new HelmetModuleSpec(
            "helmet_mod_nvg_cn_qgf19", Category.NVG, GearTier.TIER_2, DEFAULT_BATTERY_MAX, 1
    );
    public static final HelmetModuleSpec NVG_CN_TYPE21_BINO = new HelmetModuleSpec(
            "helmet_mod_nvg_cn_type21_bino", Category.NVG, GearTier.TIER_3, 4000, 1
    );
    public static final HelmetModuleSpec NVG_CN_NORINCO_B31 = new HelmetModuleSpec(
            "helmet_mod_nvg_cn_norinco_b31", Category.NVG, GearTier.TIER_3, 4200, 1
    );
    public static final HelmetModuleSpec NVG_CN_QNVG4 = new HelmetModuleSpec(
            "helmet_mod_nvg_cn_qnvg4", Category.NVG, GearTier.TIER_4, DEFAULT_BATTERY_MAX, 2
    );
    public static final HelmetModuleSpec NVG_CN_IR5118_FUSION = new HelmetModuleSpec(
            "helmet_mod_nvg_cn_ir5118_fusion", Category.NVG, GearTier.TIER_4, DEFAULT_BATTERY_MAX, 2
    );
    public static final HelmetModuleSpec GOGGLES_TACTICAL = new HelmetModuleSpec(
            "helmet_mod_goggles_tactical", Category.GOGGLES, GearTier.TIER_2, 0, 0
    );
    public static final HelmetModuleSpec TASK_LIGHT = new HelmetModuleSpec(
            "helmet_mod_task_light", Category.TASK_LIGHT, GearTier.TIER_2, DEFAULT_BATTERY_MAX, 1
    );
    public static final HelmetModuleSpec LIGHT_HL1 = new HelmetModuleSpec(
            "helmet_mod_light_hl1", Category.TASK_LIGHT, GearTier.TIER_2, DEFAULT_BATTERY_MAX, 1
    );
    public static final HelmetModuleSpec LIGHT_CHARGE = new HelmetModuleSpec(
            "helmet_mod_light_charge", Category.TASK_LIGHT, GearTier.TIER_2, DEFAULT_BATTERY_MAX, 1
    );
    public static final HelmetModuleSpec LIGHT_SWITCH = new HelmetModuleSpec(
            "helmet_mod_light_switch", Category.TASK_LIGHT, GearTier.TIER_1, 2400, 1
    );
    public static final HelmetModuleSpec LIGHT_X300V = new HelmetModuleSpec(
            "helmet_mod_light_x300v", Category.TASK_LIGHT, GearTier.TIER_3, 4200, 1
    );
    public static final HelmetModuleSpec CAM_MOHOC = new HelmetModuleSpec(
            "helmet_mod_cam_mohoc", Category.CAMERA, GearTier.TIER_4, DEFAULT_BATTERY_MAX, 0
    );
    public static final HelmetModuleSpec LIGHT_LUCH_M = new HelmetModuleSpec(
            "helmet_mod_light_luch_m", Category.TASK_LIGHT, GearTier.TIER_1, 2400, 1
    );
    public static final HelmetModuleSpec LIGHT_6E2 = new HelmetModuleSpec(
            "helmet_mod_light_6e2", Category.TASK_LIGHT, GearTier.TIER_2, DEFAULT_BATTERY_MAX, 1
    );
    public static final HelmetModuleSpec LIGHT_KLESH_1S = new HelmetModuleSpec(
            "helmet_mod_light_klesh_1s", Category.TASK_LIGHT, GearTier.TIER_2, DEFAULT_BATTERY_MAX, 1
    );
    public static final HelmetModuleSpec LIGHT_ARMYTEK = new HelmetModuleSpec(
            "helmet_mod_light_armytek", Category.TASK_LIGHT, GearTier.TIER_3, 4000, 1
    );
    public static final HelmetModuleSpec LIGHT_KLESH_2P = new HelmetModuleSpec(
            "helmet_mod_light_klesh_2p", Category.TASK_LIGHT, GearTier.TIER_3, 4200, 1
    );
    public static final HelmetModuleSpec CAM_STRELETS = new HelmetModuleSpec(
            "helmet_mod_cam_strelets", Category.CAMERA, GearTier.TIER_4, DEFAULT_BATTERY_MAX, 0
    );
    public static final HelmetModuleSpec LIGHT_CN_UT31 = new HelmetModuleSpec(
            "helmet_mod_light_cn_ut31", Category.TASK_LIGHT, GearTier.TIER_1, 2400, 1
    );
    public static final HelmetModuleSpec LIGHT_CN_RSTAR = new HelmetModuleSpec(
            "helmet_mod_light_cn_rstar", Category.TASK_LIGHT, GearTier.TIER_2, DEFAULT_BATTERY_MAX, 1
    );
    public static final HelmetModuleSpec LIGHT_CN_SWAT_T17 = new HelmetModuleSpec(
            "helmet_mod_light_cn_swat_t17", Category.TASK_LIGHT, GearTier.TIER_2, DEFAULT_BATTERY_MAX, 1
    );
    public static final HelmetModuleSpec LIGHT_CN_TA30C = new HelmetModuleSpec(
            "helmet_mod_light_cn_ta30c", Category.TASK_LIGHT, GearTier.TIER_3, 4000, 1
    );
    public static final HelmetModuleSpec LIGHT_CN_FENIX_TK20 = new HelmetModuleSpec(
            "helmet_mod_light_cn_fenix_tk20", Category.TASK_LIGHT, GearTier.TIER_3, 4200, 1
    );
    public static final HelmetModuleSpec CAM_CN_DSJ = new HelmetModuleSpec(
            "helmet_mod_cam_cn_dsj", Category.CAMERA, GearTier.TIER_4, DEFAULT_BATTERY_MAX, 0
    );
    public static final HelmetModuleSpec HEADSET_COMTAC = new HelmetModuleSpec(
            "helmet_mod_headset_comtac", Category.HEADSET, GearTier.TIER_1, DEFAULT_BATTERY_MAX, 1
    );
    public static final HelmetModuleSpec HEADSET_COMTAC3 = new HelmetModuleSpec(
            "helmet_mod_headset_comtac3", Category.HEADSET, GearTier.TIER_2, DEFAULT_BATTERY_MAX, 1
    );
    public static final HelmetModuleSpec HEADSET_COMTAC6 = new HelmetModuleSpec(
            "helmet_mod_headset_comtac6", Category.HEADSET, GearTier.TIER_3, 4200, 1
    );
    public static final HelmetModuleSpec HEADSET_AMP = new HelmetModuleSpec(
            "helmet_mod_headset_amp", Category.HEADSET, GearTier.TIER_4, 4200, 1
    );
    public static final HelmetModuleSpec HEADSET_SORDIN = new HelmetModuleSpec(
            "helmet_mod_headset_sordin", Category.HEADSET, GearTier.TIER_2, DEFAULT_BATTERY_MAX, 1
    );
    public static final HelmetModuleSpec HEADSET_OTTO = new HelmetModuleSpec(
            "helmet_mod_headset_otto", Category.HEADSET, GearTier.TIER_3, 4200, 1
    );
    public static final HelmetModuleSpec HEADSET_GSSH01 = new HelmetModuleSpec(
            "helmet_mod_headset_gssh01", Category.HEADSET, GearTier.TIER_1, DEFAULT_BATTERY_MAX, 1
    );
    public static final HelmetModuleSpec HEADSET_6M2_1 = new HelmetModuleSpec(
            "helmet_mod_headset_6m2_1", Category.HEADSET, GearTier.TIER_2, DEFAULT_BATTERY_MAX, 1
    );
    public static final HelmetModuleSpec HEADSET_SHG7R = new HelmetModuleSpec(
            "helmet_mod_headset_shg7r", Category.HEADSET, GearTier.TIER_2, DEFAULT_BATTERY_MAX, 1
    );
    public static final HelmetModuleSpec HEADSET_GSSH_A18 = new HelmetModuleSpec(
            "helmet_mod_headset_gssh_a18", Category.HEADSET, GearTier.TIER_3, 4200, 1
    );
    public static final HelmetModuleSpec HEADSET_545_COMMS = new HelmetModuleSpec(
            "helmet_mod_headset_545_comms", Category.HEADSET, GearTier.TIER_3, 4200, 1
    );
    public static final HelmetModuleSpec HEADSET_STRELETS_PRO = new HelmetModuleSpec(
            "helmet_mod_headset_strelets_pro", Category.HEADSET, GearTier.TIER_4, 4500, 1
    );
    public static final HelmetModuleSpec HEADSET_CN_EARMOR_M32H = new HelmetModuleSpec(
            "helmet_mod_headset_cn_earmor_m32h", Category.HEADSET, GearTier.TIER_1, DEFAULT_BATTERY_MAX, 1
    );
    public static final HelmetModuleSpec HEADSET_CN_SWAT_COMMS = new HelmetModuleSpec(
            "helmet_mod_headset_cn_swat_comms", Category.HEADSET, GearTier.TIER_2, DEFAULT_BATTERY_MAX, 1
    );
    public static final HelmetModuleSpec HEADSET_CN_TYPE19_BONE = new HelmetModuleSpec(
            "helmet_mod_headset_cn_type19_bone", Category.HEADSET, GearTier.TIER_2, DEFAULT_BATTERY_MAX, 1
    );
    public static final HelmetModuleSpec HEADSET_CN_PAP_HD = new HelmetModuleSpec(
            "helmet_mod_headset_cn_pap_hd", Category.HEADSET, GearTier.TIER_3, 4200, 1
    );
    public static final HelmetModuleSpec HEADSET_CN_TYPE21_TAC = new HelmetModuleSpec(
            "helmet_mod_headset_cn_type21_tac", Category.HEADSET, GearTier.TIER_3, 4200, 1
    );
    public static final HelmetModuleSpec HEADSET_CN_NORINCO_PRO = new HelmetModuleSpec(
            "helmet_mod_headset_cn_norinco_pro", Category.HEADSET, GearTier.TIER_4, 4500, 1
    );
    public static final HelmetModuleSpec IR_STROBE = new HelmetModuleSpec(
            "helmet_mod_ir_strobe", Category.IR_STROBE, GearTier.TIER_1, DEFAULT_BATTERY_MAX, 1
    );
    public static final HelmetModuleSpec STROBE_MS2000 = new HelmetModuleSpec(
            "helmet_mod_strobe_ms2000", Category.IR_STROBE, GearTier.TIER_1, DEFAULT_BATTERY_MAX, 1
    );
    public static final HelmetModuleSpec STROBE_MANTA = new HelmetModuleSpec(
            "helmet_mod_strobe_manta", Category.IR_STROBE, GearTier.TIER_2, 4200, 1
    );
    public static final HelmetModuleSpec STROBE_HELSTAR6 = new HelmetModuleSpec(
            "helmet_mod_strobe_helstar6", Category.IR_STROBE, GearTier.TIER_3, 4200, 1
    );
    public static final HelmetModuleSpec STROBE_SPARK = new HelmetModuleSpec(
            "helmet_mod_strobe_spark", Category.IR_STROBE, GearTier.TIER_3, 7200, 1
    );
    public static final HelmetModuleSpec STROBE_VIP = new HelmetModuleSpec(
            "helmet_mod_strobe_vip", Category.IR_STROBE, GearTier.TIER_2, DEFAULT_BATTERY_MAX, 1
    );
    public static final HelmetModuleSpec STROBE_RU_MAYAK = new HelmetModuleSpec(
            "helmet_mod_strobe_ru_mayak", Category.IR_STROBE, GearTier.TIER_1, DEFAULT_BATTERY_MAX, 1
    );
    public static final HelmetModuleSpec STROBE_RU_SVETLYACHOK = new HelmetModuleSpec(
            "helmet_mod_strobe_ru_svetlyachok", Category.IR_STROBE, GearTier.TIER_2, 7200, 1
    );
    public static final HelmetModuleSpec STROBE_RU_FSS_BEACON = new HelmetModuleSpec(
            "helmet_mod_strobe_ru_fss_beacon", Category.IR_STROBE, GearTier.TIER_2, DEFAULT_BATTERY_MAX, 1
    );
    public static final HelmetModuleSpec STROBE_RU_ARS_IFF = new HelmetModuleSpec(
            "helmet_mod_strobe_ru_ars_iff", Category.IR_STROBE, GearTier.TIER_3, 4200, 1
    );
    public static final HelmetModuleSpec STROBE_RU_KOMAR = new HelmetModuleSpec(
            "helmet_mod_strobe_ru_komar", Category.IR_STROBE, GearTier.TIER_3, 5400, 1
    );
    public static final HelmetModuleSpec STROBE_RU_KORSAR = new HelmetModuleSpec(
            "helmet_mod_strobe_ru_korsar", Category.IR_STROBE, GearTier.TIER_4, 4800, 1
    );
    public static final HelmetModuleSpec STROBE_CN_UT10 = new HelmetModuleSpec(
            "helmet_mod_strobe_cn_ut10", Category.IR_STROBE, GearTier.TIER_1, DEFAULT_BATTERY_MAX, 1
    );
    public static final HelmetModuleSpec STROBE_CN_UT41 = new HelmetModuleSpec(
            "helmet_mod_strobe_cn_ut41", Category.IR_STROBE, GearTier.TIER_2, 4200, 1
    );
    public static final HelmetModuleSpec STROBE_CN_SPARK_LITE = new HelmetModuleSpec(
            "helmet_mod_strobe_cn_spark_lite", Category.IR_STROBE, GearTier.TIER_2, 7200, 1
    );
    public static final HelmetModuleSpec STROBE_CN_IFF_19 = new HelmetModuleSpec(
            "helmet_mod_strobe_cn_iff_19", Category.IR_STROBE, GearTier.TIER_3, 4200, 1
    );
    public static final HelmetModuleSpec STROBE_CN_SAR_BEIDOU = new HelmetModuleSpec(
            "helmet_mod_strobe_cn_sar_beidou", Category.IR_STROBE, GearTier.TIER_3, 5400, 1
    );
    public static final HelmetModuleSpec STROBE_CN_NEXTGEN_IFF = new HelmetModuleSpec(
            "helmet_mod_strobe_cn_nextgen_iff", Category.IR_STROBE, GearTier.TIER_4, 4800, 1
    );
    public static final HelmetModuleSpec COUNTERWEIGHT = new HelmetModuleSpec(
            "helmet_mod_counterweight", Category.COUNTERWEIGHT, GearTier.TIER_3, COUNTERWEIGHT_BATTERY_MAX, 0
    );
    public static final HelmetModuleSpec CW_OPSCORE = new HelmetModuleSpec(
            "helmet_mod_cw_opscore", Category.COUNTERWEIGHT, GearTier.TIER_1, 0, 0
    );
    public static final HelmetModuleSpec CW_FERRO = new HelmetModuleSpec(
            "helmet_mod_cw_ferro", Category.COUNTERWEIGHT, GearTier.TIER_2, 12000, 0
    );
    public static final HelmetModuleSpec CW_PVS31 = new HelmetModuleSpec(
            "helmet_mod_cw_pvs31", Category.COUNTERWEIGHT, GearTier.TIER_2, 14400, 0
    );
    public static final HelmetModuleSpec CW_MOHAWK = new HelmetModuleSpec(
            "helmet_mod_cw_mohawk", Category.COUNTERWEIGHT, GearTier.TIER_3, 18000, 0
    );
    public static final HelmetModuleSpec CW_WILCOX = new HelmetModuleSpec(
            "helmet_mod_cw_wilcox", Category.COUNTERWEIGHT, GearTier.TIER_4, 21600, 0
    );
    public static final HelmetModuleSpec CW_RU_6B47 = new HelmetModuleSpec(
            "helmet_mod_cw_ru_6b47", Category.COUNTERWEIGHT, GearTier.TIER_1, 0, 0
    );
    public static final HelmetModuleSpec CW_RU_SSO = new HelmetModuleSpec(
            "helmet_mod_cw_ru_sso", Category.COUNTERWEIGHT, GearTier.TIER_2, 12000, 0
    );
    public static final HelmetModuleSpec CW_RU_WARTECH = new HelmetModuleSpec(
            "helmet_mod_cw_ru_wartech", Category.COUNTERWEIGHT, GearTier.TIER_2, 14400, 0
    );
    public static final HelmetModuleSpec CW_RU_STICH = new HelmetModuleSpec(
            "helmet_mod_cw_ru_stich", Category.COUNTERWEIGHT, GearTier.TIER_3, 16000, 0
    );
    public static final HelmetModuleSpec CW_RU_ARS_A24 = new HelmetModuleSpec(
            "helmet_mod_cw_ru_ars_a24", Category.COUNTERWEIGHT, GearTier.TIER_3, 18000, 0
    );
    public static final HelmetModuleSpec CW_RU_KATOD = new HelmetModuleSpec(
            "helmet_mod_cw_ru_katod", Category.COUNTERWEIGHT, GearTier.TIER_4, 21600, 0
    );
    public static final HelmetModuleSpec CW_CN_QGF11 = new HelmetModuleSpec(
            "helmet_mod_cw_cn_qgf11", Category.COUNTERWEIGHT, GearTier.TIER_1, 0, 0
    );
    public static final HelmetModuleSpec CW_CN_STARRY_WL = new HelmetModuleSpec(
            "helmet_mod_cw_cn_starry_wl", Category.COUNTERWEIGHT, GearTier.TIER_2, 12000, 0
    );
    public static final HelmetModuleSpec CW_CN_STARRY_ARID = new HelmetModuleSpec(
            "helmet_mod_cw_cn_starry_arid", Category.COUNTERWEIGHT, GearTier.TIER_2, 14400, 0
    );
    public static final HelmetModuleSpec CW_CN_SWAT_PACK = new HelmetModuleSpec(
            "helmet_mod_cw_cn_swat_pack", Category.COUNTERWEIGHT, GearTier.TIER_3, 16000, 0
    );
    public static final HelmetModuleSpec CW_CN_TYPE21_MOHAWK = new HelmetModuleSpec(
            "helmet_mod_cw_cn_type21_mohawk", Category.COUNTERWEIGHT, GearTier.TIER_3, 18000, 0
    );
    public static final HelmetModuleSpec CW_CN_NORINCO_DUAL = new HelmetModuleSpec(
            "helmet_mod_cw_cn_norinco_dual", Category.COUNTERWEIGHT, GearTier.TIER_4, 21600, 0
    );
    public static final HelmetModuleSpec VISOR_MANDIBLE = new HelmetModuleSpec(
            "helmet_mod_visor_mandible", Category.VISOR, GearTier.TIER_3, 0, 0
    );
    public static final HelmetModuleSpec VISOR_OPSCORE_STEPIN = new HelmetModuleSpec(
            "helmet_mod_visor_opscore_stepin", Category.VISOR, GearTier.TIER_1, 0, 0
    );
    public static final HelmetModuleSpec VISOR_EXFIL_BALLISTIC = new HelmetModuleSpec(
            "helmet_mod_visor_exfil_ballistic", Category.VISOR, GearTier.TIER_2, 0, 0
    );
    public static final HelmetModuleSpec VISOR_OPSCORE_MANDIBLE = new HelmetModuleSpec(
            "helmet_mod_visor_opscore_mandible", Category.VISOR, GearTier.TIER_3, 0, 0
    );
    public static final HelmetModuleSpec VISOR_CAIMAN_MANDIBLE = new HelmetModuleSpec(
            "helmet_mod_visor_caiman_mandible", Category.VISOR, GearTier.TIER_3, 0, 0
    );
    public static final HelmetModuleSpec VISOR_BATLSKIN_VIPER = new HelmetModuleSpec(
            "helmet_mod_visor_batlskin_viper", Category.VISOR, GearTier.TIER_4, 0, 0
    );
    public static final HelmetModuleSpec VISOR_RU_LSHZ1_SHIELD = new HelmetModuleSpec(
            "helmet_mod_visor_ru_lshz1_shield", Category.VISOR, GearTier.TIER_2, 0, 0
    );
    public static final HelmetModuleSpec VISOR_RU_TOR_MANDIBLE = new HelmetModuleSpec(
            "helmet_mod_visor_ru_tor_mandible", Category.VISOR, GearTier.TIER_3, 0, 0
    );
    public static final HelmetModuleSpec VISOR_RU_ALTYN = new HelmetModuleSpec(
            "helmet_mod_visor_ru_altyn", Category.VISOR, GearTier.TIER_3, 0, 0
    );
    public static final HelmetModuleSpec VISOR_RU_MASKA = new HelmetModuleSpec(
            "helmet_mod_visor_ru_maska", Category.VISOR, GearTier.TIER_3, 0, 0
    );
    public static final HelmetModuleSpec VISOR_RU_RYST = new HelmetModuleSpec(
            "helmet_mod_visor_ru_ryst", Category.VISOR, GearTier.TIER_4, 0, 0
    );
    public static final HelmetModuleSpec VISOR_RU_VULKAN5 = new HelmetModuleSpec(
            "helmet_mod_visor_ru_vulkan5", Category.VISOR, GearTier.TIER_4, 0, 0
    );
    public static final HelmetModuleSpec VISOR_CN_SWAT17_SHIELD = new HelmetModuleSpec(
            "helmet_mod_visor_cn_swat17_shield", Category.VISOR, GearTier.TIER_2, 0, 0
    );
    public static final HelmetModuleSpec VISOR_CN_TYPE21_VISOR = new HelmetModuleSpec(
            "helmet_mod_visor_cn_type21_visor", Category.VISOR, GearTier.TIER_2, 0, 0
    );
    public static final HelmetModuleSpec VISOR_CN_TYPE21_MANDIBLE = new HelmetModuleSpec(
            "helmet_mod_visor_cn_type21_mandible", Category.VISOR, GearTier.TIER_3, 0, 0
    );
    public static final HelmetModuleSpec VISOR_CN_NORINCO_MANDIBLE = new HelmetModuleSpec(
            "helmet_mod_visor_cn_norinco_mandible", Category.VISOR, GearTier.TIER_3, 0, 0
    );
    public static final HelmetModuleSpec VISOR_CN_PAP_HEAVY = new HelmetModuleSpec(
            "helmet_mod_visor_cn_pap_heavy", Category.VISOR, GearTier.TIER_4, 0, 0
    );
    public static final HelmetModuleSpec VISOR_CN_NEXTGEN_SHIELD = new HelmetModuleSpec(
            "helmet_mod_visor_cn_nextgen_shield", Category.VISOR, GearTier.TIER_4, 0, 0
    );
    public static final HelmetModuleSpec VISOR_GASMASK_M50 = new HelmetModuleSpec(
            "helmet_mod_visor_gasmask_m50", Category.VISOR, GearTier.TIER_3, 0, 0
    );
    public static final HelmetModuleSpec VISOR_GASMASK_PMK4 = new HelmetModuleSpec(
            "helmet_mod_visor_gasmask_pmk4", Category.VISOR, GearTier.TIER_3, 0, 0
    );
    public static final HelmetModuleSpec VISOR_GASMASK_FMJ08 = new HelmetModuleSpec(
            "helmet_mod_visor_gasmask_fmj08", Category.VISOR, GearTier.TIER_3, 0, 0
    );

    private static final Map<String, HelmetModuleSpec> SPECS = Map.ofEntries(
            Map.entry(NVG_PVS14.modelKey, NVG_PVS14),
            Map.entry(NVG_GPNVG18.modelKey, NVG_GPNVG18),
            Map.entry(NVG_PVS7.modelKey, NVG_PVS7),
            Map.entry(NVG_PVS15.modelKey, NVG_PVS15),
            Map.entry(NVG_PVS31A.modelKey, NVG_PVS31A),
            Map.entry(NVG_DTNVS.modelKey, NVG_DTNVS),
            Map.entry(NVG_ENVGB.modelKey, NVG_ENVGB),
            Map.entry(NVG_PNV10T.modelKey, NVG_PNV10T),
            Map.entry(NVG_1PN105.modelKey, NVG_1PN105),
            Map.entry(NVG_1PN138.modelKey, NVG_1PN138),
            Map.entry(NVG_PN21K.modelKey, NVG_PN21K),
            Map.entry(NVG_DEDAL_DVS8.modelKey, NVG_DEDAL_DVS8),
            Map.entry(NVG_KATOD_ONVS.modelKey, NVG_KATOD_ONVS),
            Map.entry(NVG_CN_WGG1.modelKey, NVG_CN_WGG1),
            Map.entry(NVG_CN_QGF19.modelKey, NVG_CN_QGF19),
            Map.entry(NVG_CN_TYPE21_BINO.modelKey, NVG_CN_TYPE21_BINO),
            Map.entry(NVG_CN_NORINCO_B31.modelKey, NVG_CN_NORINCO_B31),
            Map.entry(NVG_CN_QNVG4.modelKey, NVG_CN_QNVG4),
            Map.entry(NVG_CN_IR5118_FUSION.modelKey, NVG_CN_IR5118_FUSION),
            Map.entry(GOGGLES_TACTICAL.modelKey, GOGGLES_TACTICAL),
            Map.entry(TASK_LIGHT.modelKey, TASK_LIGHT),
            Map.entry(LIGHT_HL1.modelKey, LIGHT_HL1),
            Map.entry(LIGHT_CHARGE.modelKey, LIGHT_CHARGE),
            Map.entry(LIGHT_SWITCH.modelKey, LIGHT_SWITCH),
            Map.entry(LIGHT_X300V.modelKey, LIGHT_X300V),
            Map.entry(CAM_MOHOC.modelKey, CAM_MOHOC),
            Map.entry(LIGHT_LUCH_M.modelKey, LIGHT_LUCH_M),
            Map.entry(LIGHT_6E2.modelKey, LIGHT_6E2),
            Map.entry(LIGHT_KLESH_1S.modelKey, LIGHT_KLESH_1S),
            Map.entry(LIGHT_ARMYTEK.modelKey, LIGHT_ARMYTEK),
            Map.entry(LIGHT_KLESH_2P.modelKey, LIGHT_KLESH_2P),
            Map.entry(CAM_STRELETS.modelKey, CAM_STRELETS),
            Map.entry(LIGHT_CN_UT31.modelKey, LIGHT_CN_UT31),
            Map.entry(LIGHT_CN_RSTAR.modelKey, LIGHT_CN_RSTAR),
            Map.entry(LIGHT_CN_SWAT_T17.modelKey, LIGHT_CN_SWAT_T17),
            Map.entry(LIGHT_CN_TA30C.modelKey, LIGHT_CN_TA30C),
            Map.entry(LIGHT_CN_FENIX_TK20.modelKey, LIGHT_CN_FENIX_TK20),
            Map.entry(CAM_CN_DSJ.modelKey, CAM_CN_DSJ),
            Map.entry(HEADSET_COMTAC.modelKey, HEADSET_COMTAC),
            Map.entry(HEADSET_COMTAC3.modelKey, HEADSET_COMTAC3),
            Map.entry(HEADSET_COMTAC6.modelKey, HEADSET_COMTAC6),
            Map.entry(HEADSET_AMP.modelKey, HEADSET_AMP),
            Map.entry(HEADSET_SORDIN.modelKey, HEADSET_SORDIN),
            Map.entry(HEADSET_OTTO.modelKey, HEADSET_OTTO),
            Map.entry(HEADSET_GSSH01.modelKey, HEADSET_GSSH01),
            Map.entry(HEADSET_6M2_1.modelKey, HEADSET_6M2_1),
            Map.entry(HEADSET_SHG7R.modelKey, HEADSET_SHG7R),
            Map.entry(HEADSET_GSSH_A18.modelKey, HEADSET_GSSH_A18),
            Map.entry(HEADSET_545_COMMS.modelKey, HEADSET_545_COMMS),
            Map.entry(HEADSET_STRELETS_PRO.modelKey, HEADSET_STRELETS_PRO),
            Map.entry(HEADSET_CN_EARMOR_M32H.modelKey, HEADSET_CN_EARMOR_M32H),
            Map.entry(HEADSET_CN_SWAT_COMMS.modelKey, HEADSET_CN_SWAT_COMMS),
            Map.entry(HEADSET_CN_TYPE19_BONE.modelKey, HEADSET_CN_TYPE19_BONE),
            Map.entry(HEADSET_CN_PAP_HD.modelKey, HEADSET_CN_PAP_HD),
            Map.entry(HEADSET_CN_TYPE21_TAC.modelKey, HEADSET_CN_TYPE21_TAC),
            Map.entry(HEADSET_CN_NORINCO_PRO.modelKey, HEADSET_CN_NORINCO_PRO),
            Map.entry(IR_STROBE.modelKey, IR_STROBE),
            Map.entry(STROBE_MS2000.modelKey, STROBE_MS2000),
            Map.entry(STROBE_MANTA.modelKey, STROBE_MANTA),
            Map.entry(STROBE_HELSTAR6.modelKey, STROBE_HELSTAR6),
            Map.entry(STROBE_SPARK.modelKey, STROBE_SPARK),
            Map.entry(STROBE_VIP.modelKey, STROBE_VIP),
            Map.entry(STROBE_RU_MAYAK.modelKey, STROBE_RU_MAYAK),
            Map.entry(STROBE_RU_SVETLYACHOK.modelKey, STROBE_RU_SVETLYACHOK),
            Map.entry(STROBE_RU_FSS_BEACON.modelKey, STROBE_RU_FSS_BEACON),
            Map.entry(STROBE_RU_ARS_IFF.modelKey, STROBE_RU_ARS_IFF),
            Map.entry(STROBE_RU_KOMAR.modelKey, STROBE_RU_KOMAR),
            Map.entry(STROBE_RU_KORSAR.modelKey, STROBE_RU_KORSAR),
            Map.entry(STROBE_CN_UT10.modelKey, STROBE_CN_UT10),
            Map.entry(STROBE_CN_UT41.modelKey, STROBE_CN_UT41),
            Map.entry(STROBE_CN_SPARK_LITE.modelKey, STROBE_CN_SPARK_LITE),
            Map.entry(STROBE_CN_IFF_19.modelKey, STROBE_CN_IFF_19),
            Map.entry(STROBE_CN_SAR_BEIDOU.modelKey, STROBE_CN_SAR_BEIDOU),
            Map.entry(STROBE_CN_NEXTGEN_IFF.modelKey, STROBE_CN_NEXTGEN_IFF),
            Map.entry(COUNTERWEIGHT.modelKey, COUNTERWEIGHT),
            Map.entry(CW_OPSCORE.modelKey, CW_OPSCORE),
            Map.entry(CW_FERRO.modelKey, CW_FERRO),
            Map.entry(CW_PVS31.modelKey, CW_PVS31),
            Map.entry(CW_MOHAWK.modelKey, CW_MOHAWK),
            Map.entry(CW_WILCOX.modelKey, CW_WILCOX),
            Map.entry(CW_RU_6B47.modelKey, CW_RU_6B47),
            Map.entry(CW_RU_SSO.modelKey, CW_RU_SSO),
            Map.entry(CW_RU_WARTECH.modelKey, CW_RU_WARTECH),
            Map.entry(CW_RU_STICH.modelKey, CW_RU_STICH),
            Map.entry(CW_RU_ARS_A24.modelKey, CW_RU_ARS_A24),
            Map.entry(CW_RU_KATOD.modelKey, CW_RU_KATOD),
            Map.entry(CW_CN_QGF11.modelKey, CW_CN_QGF11),
            Map.entry(CW_CN_STARRY_WL.modelKey, CW_CN_STARRY_WL),
            Map.entry(CW_CN_STARRY_ARID.modelKey, CW_CN_STARRY_ARID),
            Map.entry(CW_CN_SWAT_PACK.modelKey, CW_CN_SWAT_PACK),
            Map.entry(CW_CN_TYPE21_MOHAWK.modelKey, CW_CN_TYPE21_MOHAWK),
            Map.entry(CW_CN_NORINCO_DUAL.modelKey, CW_CN_NORINCO_DUAL),
            Map.entry(VISOR_MANDIBLE.modelKey, VISOR_MANDIBLE),
            Map.entry(VISOR_OPSCORE_STEPIN.modelKey, VISOR_OPSCORE_STEPIN),
            Map.entry(VISOR_EXFIL_BALLISTIC.modelKey, VISOR_EXFIL_BALLISTIC),
            Map.entry(VISOR_OPSCORE_MANDIBLE.modelKey, VISOR_OPSCORE_MANDIBLE),
            Map.entry(VISOR_CAIMAN_MANDIBLE.modelKey, VISOR_CAIMAN_MANDIBLE),
            Map.entry(VISOR_BATLSKIN_VIPER.modelKey, VISOR_BATLSKIN_VIPER),
            Map.entry(VISOR_RU_LSHZ1_SHIELD.modelKey, VISOR_RU_LSHZ1_SHIELD),
            Map.entry(VISOR_RU_TOR_MANDIBLE.modelKey, VISOR_RU_TOR_MANDIBLE),
            Map.entry(VISOR_RU_ALTYN.modelKey, VISOR_RU_ALTYN),
            Map.entry(VISOR_RU_MASKA.modelKey, VISOR_RU_MASKA),
            Map.entry(VISOR_RU_RYST.modelKey, VISOR_RU_RYST),
            Map.entry(VISOR_RU_VULKAN5.modelKey, VISOR_RU_VULKAN5),
            Map.entry(VISOR_CN_SWAT17_SHIELD.modelKey, VISOR_CN_SWAT17_SHIELD),
            Map.entry(VISOR_CN_TYPE21_VISOR.modelKey, VISOR_CN_TYPE21_VISOR),
            Map.entry(VISOR_CN_TYPE21_MANDIBLE.modelKey, VISOR_CN_TYPE21_MANDIBLE),
            Map.entry(VISOR_CN_NORINCO_MANDIBLE.modelKey, VISOR_CN_NORINCO_MANDIBLE),
            Map.entry(VISOR_CN_PAP_HEAVY.modelKey, VISOR_CN_PAP_HEAVY),
            Map.entry(VISOR_CN_NEXTGEN_SHIELD.modelKey, VISOR_CN_NEXTGEN_SHIELD),
            Map.entry(VISOR_GASMASK_M50.modelKey, VISOR_GASMASK_M50),
            Map.entry(VISOR_GASMASK_PMK4.modelKey, VISOR_GASMASK_PMK4),
            Map.entry(VISOR_GASMASK_FMJ08.modelKey, VISOR_GASMASK_FMJ08)
    );

    @Nullable
    public static HelmetModuleSpec of(@Nullable String modelKey) {
        if (modelKey == null) {
            return null;
        }
        return SPECS.get(modelKey);
    }

    @Nullable
    public static HelmetModuleSpec of(@Nullable ItemStack stack) {
        if (stack == null || !(stack.getItem() instanceof HelmetModuleItem mod)) {
            return null;
        }
        return SPECS.get(mod.getModelKey());
    }

    public static boolean isCategory(@Nullable ItemStack stack, Category category) {
        HelmetModuleSpec spec = of(stack);
        return spec != null && spec.category == category;
    }

    public boolean hasBattery() {
        return batteryMax > 0;
    }

    public boolean isGasMask() {
        return "helmet_mod_visor_gasmask_m50".equals(modelKey)
                || "helmet_mod_visor_gasmask_pmk4".equals(modelKey)
                || "helmet_mod_visor_gasmask_fmj08".equals(modelKey);
    }

    public VisorCoverage visorCoverage() {
        if (category != Category.VISOR) {
            return VisorCoverage.NONE;
        }
        return switch (modelKey) {
            case "helmet_mod_visor_opscore_stepin" -> VisorCoverage.UPPER_EYE;
            case "helmet_mod_visor_opscore_mandible", "helmet_mod_visor_caiman_mandible",
                    "helmet_mod_visor_ru_tor_mandible",
                    "helmet_mod_visor_cn_type21_mandible", "helmet_mod_visor_cn_norinco_mandible" -> VisorCoverage.LOWER_MANDIBLE;
            default -> VisorCoverage.FULL_FACE;
        };
    }

    public float visorBlastBonus() {
        if (category != Category.VISOR) {
            return 0.0f;
        }
        return switch (modelKey) {
            case "helmet_mod_visor_gasmask_m50", "helmet_mod_visor_gasmask_pmk4", "helmet_mod_visor_gasmask_fmj08" -> 0.06f;
            case "helmet_mod_visor_opscore_stepin", "helmet_mod_visor_opscore_mandible" -> 0.10f;
            case "helmet_mod_visor_caiman_mandible" -> 0.08f;
            case "helmet_mod_visor_exfil_ballistic", "helmet_mod_visor_ru_lshz1_shield",
                    "helmet_mod_visor_ru_tor_mandible",
                    "helmet_mod_visor_cn_swat17_shield", "helmet_mod_visor_cn_type21_mandible" -> 0.12f;
            case "helmet_mod_visor_cn_type21_visor", "helmet_mod_visor_cn_norinco_mandible" -> 0.14f;
            case "helmet_mod_visor_mandible" -> 0.15f;
            case "helmet_mod_visor_ru_altyn" -> 0.18f;
            case "helmet_mod_visor_ru_ryst", "helmet_mod_visor_cn_pap_heavy" -> 0.20f;
            case "helmet_mod_visor_batlskin_viper", "helmet_mod_visor_ru_maska" -> 0.22f;
            case "helmet_mod_visor_ru_vulkan5", "helmet_mod_visor_cn_nextgen_shield" -> 0.24f;
            default -> 0.10f;
        };
    }

    public float visorFlinchFactor() {
        if (category != Category.VISOR) {
            return 1.0f;
        }
        return switch (modelKey) {
            case "helmet_mod_visor_cn_nextgen_shield" -> 0.58f;
            case "helmet_mod_visor_ru_vulkan5" -> 0.60f;
            case "helmet_mod_visor_batlskin_viper", "helmet_mod_visor_ru_maska" -> 0.65f;
            case "helmet_mod_visor_cn_pap_heavy" -> 0.72f;
            case "helmet_mod_visor_ru_ryst" -> 0.75f;
            case "helmet_mod_visor_ru_altyn" -> 0.85f;
            default -> 1.0f;
        };
    }

    public static boolean isRussianHeavyHelmet(@Nullable String helmetModelKey) {
        if (helmetModelKey == null) {
            return false;
        }
        return switch (helmetModelKey) {
            case "helmet_altyn", "helmet_maska_1sh", "helmet_ryst", "helmet_vulkan5" -> true;
            default -> false;
        };
    }

    public static boolean isChineseHeavyHelmet(@Nullable String helmetModelKey) {
        if (helmetModelKey == null) {
            return false;
        }
        return "helmet_pap_heavy_assault".equals(helmetModelKey)
                || "helmet_cn_nextgen_heavy".equals(helmetModelKey);
    }

    public static boolean isChineseHighCutHelmet(@Nullable String helmetModelKey) {
        if (helmetModelKey == null) {
            return false;
        }
        return switch (helmetModelKey) {
            case "helmet_swat_17", "helmet_15a_specops", "helmet_type21_highcut", "helmet_norinco_fast_pe" -> true;
            default -> false;
        };
    }

    /**
     * 写实头盔面罩制式适配校验：
     * - 俄系重型面罩 1 对 1 绑定各自专属俄系重盔（Altyn / Maska-1Sh / Rys-T / Vulkan-5）；
     * - 俄系高切面盾与下颌护甲（LShZ-1+ / TOR-L）仅适配俄系高切盔（LShZ-1+ / Tor-L）；
     * - 中系重型面罩 1 对 1 绑定武警重型突击防弹盔与国产新一代重型突击头盔；
     * - 中系高切面盾与下颌护甲仅适配中系高切盔（17式特警 / 15A / 21式高切 / 北方工业 PE）；
     * - 非专属导轨面罩无法安装至采用专用转轴的俄系与中系重盔上。
     */
    public boolean isCompatibleWithHelmet(@Nullable String helmetModelKey) {
        if (category != Category.VISOR) {
            return true;
        }
        if (helmetModelKey == null || helmetModelKey.isEmpty()) {
            return false;
        }
        return switch (modelKey) {
            case "helmet_mod_visor_ru_altyn" -> "helmet_altyn".equals(helmetModelKey);
            case "helmet_mod_visor_ru_maska" -> "helmet_maska_1sh".equals(helmetModelKey);
            case "helmet_mod_visor_ru_ryst" -> "helmet_ryst".equals(helmetModelKey);
            case "helmet_mod_visor_ru_vulkan5" -> "helmet_vulkan5".equals(helmetModelKey);
            case "helmet_mod_visor_ru_lshz1_shield", "helmet_mod_visor_ru_tor_mandible" ->
                    "helmet_lshz1_plus".equals(helmetModelKey) || "helmet_tor_l".equals(helmetModelKey);
            case "helmet_mod_visor_cn_pap_heavy" -> "helmet_pap_heavy_assault".equals(helmetModelKey);
            case "helmet_mod_visor_cn_nextgen_shield" -> "helmet_cn_nextgen_heavy".equals(helmetModelKey);
            case "helmet_mod_visor_cn_swat17_shield", "helmet_mod_visor_cn_type21_visor",
                    "helmet_mod_visor_cn_type21_mandible", "helmet_mod_visor_cn_norinco_mandible" ->
                    isChineseHighCutHelmet(helmetModelKey);
            default -> !isRussianHeavyHelmet(helmetModelKey) && !isChineseHeavyHelmet(helmetModelKey);
        };
    }

    private static final Map<String, HeadsetAudioProfile> HEADSET_AUDIO = Map.ofEntries(
            Map.entry(HEADSET_OTTO.modelKey, HeadsetAudioProfile.HEAVY_SUPPRESS),
            Map.entry(HEADSET_GSSH_A18.modelKey, HeadsetAudioProfile.HEAVY_SUPPRESS),
            Map.entry(HEADSET_CN_PAP_HD.modelKey, HeadsetAudioProfile.HEAVY_SUPPRESS),
            Map.entry(HEADSET_AMP.modelKey, HeadsetAudioProfile.FLAGSHIP_DIGITAL),
            Map.entry(HEADSET_STRELETS_PRO.modelKey, HeadsetAudioProfile.FLAGSHIP_DIGITAL),
            Map.entry(HEADSET_CN_NORINCO_PRO.modelKey, HeadsetAudioProfile.FLAGSHIP_DIGITAL),
            Map.entry(HEADSET_COMTAC6.modelKey, HeadsetAudioProfile.TAC_PRO),
            Map.entry(HEADSET_545_COMMS.modelKey, HeadsetAudioProfile.TAC_PRO),
            Map.entry(HEADSET_CN_TYPE21_TAC.modelKey, HeadsetAudioProfile.TAC_PRO),
            Map.entry(HEADSET_SHG7R.modelKey, HeadsetAudioProfile.MID_SHG),
            Map.entry(HEADSET_CN_TYPE19_BONE.modelKey, HeadsetAudioProfile.MID_BONE),
            Map.entry(HEADSET_SORDIN.modelKey, HeadsetAudioProfile.MID_SORDIN),
            Map.entry(HEADSET_6M2_1.modelKey, HeadsetAudioProfile.MID_COMMS),
            Map.entry(HEADSET_CN_SWAT_COMMS.modelKey, HeadsetAudioProfile.MID_COMMS),
            Map.entry(HEADSET_GSSH01.modelKey, HeadsetAudioProfile.ENTRY_T1),
            Map.entry(HEADSET_CN_EARMOR_M32H.modelKey, HeadsetAudioProfile.ENTRY_T1)
    );

    private static final Map<String, TaskLightBeamProfile> TASK_LIGHT_BEAMS = Map.ofEntries(
            Map.entry(LIGHT_X300V.modelKey, TaskLightBeamProfile.T3_HIGH),
            Map.entry(LIGHT_KLESH_2P.modelKey, TaskLightBeamProfile.T3_HIGH),
            Map.entry(LIGHT_CN_FENIX_TK20.modelKey, TaskLightBeamProfile.T3_HIGH),
            Map.entry(LIGHT_CN_TA30C.modelKey, TaskLightBeamProfile.T3_TA30C),
            Map.entry(LIGHT_ARMYTEK.modelKey, TaskLightBeamProfile.T3_ARMYTEK),
            Map.entry(LIGHT_HL1.modelKey, TaskLightBeamProfile.T2_TAC),
            Map.entry(LIGHT_KLESH_1S.modelKey, TaskLightBeamProfile.T2_TAC),
            Map.entry(LIGHT_CN_SWAT_T17.modelKey, TaskLightBeamProfile.T2_TAC),
            Map.entry(LIGHT_6E2.modelKey, TaskLightBeamProfile.T2_6E2),
            Map.entry(LIGHT_CN_RSTAR.modelKey, TaskLightBeamProfile.T2_RSTAR),
            Map.entry(LIGHT_SWITCH.modelKey, TaskLightBeamProfile.T1_MICRO),
            Map.entry(LIGHT_LUCH_M.modelKey, TaskLightBeamProfile.T1_MICRO),
            Map.entry(LIGHT_CN_UT31.modelKey, TaskLightBeamProfile.T1_MICRO)
    );

    private static final Map<String, VisorHudProfile> VISOR_HUDS = Map.ofEntries(
            Map.entry(VISOR_OPSCORE_STEPIN.modelKey, new VisorHudProfile("textures/gui/visor_opscore_stepin.png", true, false)),
            Map.entry(VISOR_EXFIL_BALLISTIC.modelKey, new VisorHudProfile("textures/gui/visor_exfil_ballistic.png", true, false)),
            Map.entry(VISOR_MANDIBLE.modelKey, new VisorHudProfile("textures/gui/visor_crye_modular.png", true, false)),
            Map.entry(VISOR_OPSCORE_MANDIBLE.modelKey, new VisorHudProfile("textures/gui/visor_opscore_gunsight.png", false, false)),
            Map.entry(VISOR_CAIMAN_MANDIBLE.modelKey, new VisorHudProfile("textures/gui/visor_caiman_mandible.png", false, false)),
            Map.entry(VISOR_BATLSKIN_VIPER.modelKey, new VisorHudProfile("textures/gui/visor_batlskin_viper.png", true, false)),
            Map.entry(VISOR_RU_LSHZ1_SHIELD.modelKey, new VisorHudProfile("textures/gui/visor_ru_lshz1_shield.png", true, false)),
            Map.entry(VISOR_RU_TOR_MANDIBLE.modelKey, new VisorHudProfile("textures/gui/visor_ru_tor_mandible.png", false, false)),
            Map.entry(VISOR_RU_ALTYN.modelKey, new VisorHudProfile("textures/gui/visor_altyn_window.png", true, true)),
            Map.entry(VISOR_RU_MASKA.modelKey, new VisorHudProfile("textures/gui/visor_maska_slit.png", false, false)),
            Map.entry(VISOR_RU_RYST.modelKey, new VisorHudProfile("textures/gui/visor_ru_ryst.png", true, true)),
            Map.entry(VISOR_RU_VULKAN5.modelKey, new VisorHudProfile("textures/gui/visor_ru_vulkan5.png", true, false)),
            Map.entry(VISOR_CN_SWAT17_SHIELD.modelKey, new VisorHudProfile("textures/gui/visor_cn_swat17_shield.png", true, false)),
            Map.entry(VISOR_CN_TYPE21_VISOR.modelKey, new VisorHudProfile("textures/gui/visor_cn_type21_visor.png", true, false)),
            Map.entry(VISOR_CN_TYPE21_MANDIBLE.modelKey, new VisorHudProfile("textures/gui/visor_cn_type21_mandible.png", false, false)),
            Map.entry(VISOR_CN_NORINCO_MANDIBLE.modelKey, new VisorHudProfile("textures/gui/visor_cn_norinco_mandible.png", false, false)),
            Map.entry(VISOR_CN_PAP_HEAVY.modelKey, new VisorHudProfile("textures/gui/visor_cn_pap_heavy.png", true, true)),
            Map.entry(VISOR_CN_NEXTGEN_SHIELD.modelKey, new VisorHudProfile("textures/gui/visor_cn_nextgen_shield.png", true, false)),
            Map.entry(VISOR_GASMASK_M50.modelKey, new VisorHudProfile("textures/gui/visor_gasmask_m50.png", true, false)),
            Map.entry(VISOR_GASMASK_PMK4.modelKey, new VisorHudProfile("textures/gui/visor_gasmask_pmk4.png", true, false)),
            Map.entry(VISOR_GASMASK_FMJ08.modelKey, new VisorHudProfile("textures/gui/visor_gasmask_fmj08.png", true, false))
    );

    private static final Map<String, VisorHudProfile> BUILTIN_HELMET_VISOR_HUDS = Map.ofEntries(
            Map.entry("helmet_maska_1sh", new VisorHudProfile("textures/gui/visor_maska_slit.png", false, false)),
            Map.entry("helmet_altyn", new VisorHudProfile("textures/gui/visor_altyn_window.png", true, true)),
            Map.entry("helmet_k6_3", new VisorHudProfile("textures/gui/visor_altyn_window.png", true, true)),
            Map.entry("helmet_ryst", new VisorHudProfile("textures/gui/visor_ru_ryst.png", true, true)),
            Map.entry("helmet_vulkan5", new VisorHudProfile("textures/gui/visor_ru_vulkan5.png", true, false)),
            Map.entry("helmet_pap_heavy_assault", new VisorHudProfile("textures/gui/visor_cn_pap_heavy.png", true, true)),
            Map.entry("helmet_cn_nextgen_heavy", new VisorHudProfile("textures/gui/visor_cn_nextgen_shield.png", true, false)),
            Map.entry("gasmask_us_m40", new VisorHudProfile("textures/gui/visor_gasmask_m40.png", true, false)),
            Map.entry("gasmask_uk_s10", new VisorHudProfile("textures/gui/visor_gasmask_s10.png", true, false)),
            Map.entry("gasmask_ru_gp5", new VisorHudProfile("textures/gui/visor_gasmask_gp5.png", true, false)),
            Map.entry("gasmask_cn_mf11b", new VisorHudProfile("textures/gui/visor_gasmask_mf11b.png", true, false))
    );

    public static HeadsetAudioProfile headsetAudioOf(@Nullable String modelKey) {
        if (modelKey == null || modelKey.isEmpty()) {
            return HeadsetAudioProfile.DEFAULT;
        }
        return HEADSET_AUDIO.getOrDefault(modelKey, HeadsetAudioProfile.DEFAULT);
    }

    public static TaskLightBeamProfile taskLightBeamOf(@Nullable String modelKey) {
        if (modelKey == null || modelKey.isEmpty()) {
            return TaskLightBeamProfile.DEFAULT;
        }
        return TASK_LIGHT_BEAMS.getOrDefault(modelKey, TaskLightBeamProfile.DEFAULT);
    }

    public static VisorHudProfile resolveVisorHud(@Nullable HelmetModuleSpec visorSpec, @Nullable String helmetModelKey) {
        if (visorSpec != null) {
            return VISOR_HUDS.getOrDefault(visorSpec.modelKey, VisorHudProfile.DEFAULT_POLY);
        }
        if (helmetModelKey != null && !helmetModelKey.isEmpty()) {
            return BUILTIN_HELMET_VISOR_HUDS.getOrDefault(helmetModelKey, VisorHudProfile.DEFAULT_POLY);
        }
        return VisorHudProfile.DEFAULT_POLY;
    }

    @Nullable
    public String getHelmetCompatTooltipKey() {
        if (category != Category.VISOR) {
            return null;
        }
        return switch (modelKey) {
            case "helmet_mod_visor_ru_altyn" -> "tooltip.tacz_bnb.helmet_module.compat.altyn";
            case "helmet_mod_visor_ru_maska" -> "tooltip.tacz_bnb.helmet_module.compat.maska_1sh";
            case "helmet_mod_visor_ru_ryst" -> "tooltip.tacz_bnb.helmet_module.compat.ryst";
            case "helmet_mod_visor_ru_vulkan5" -> "tooltip.tacz_bnb.helmet_module.compat.vulkan5";
            case "helmet_mod_visor_ru_lshz1_shield", "helmet_mod_visor_ru_tor_mandible" ->
                    "tooltip.tacz_bnb.helmet_module.compat.ru_highcut";
            case "helmet_mod_visor_cn_pap_heavy" -> "tooltip.tacz_bnb.helmet_module.compat.pap_heavy";
            case "helmet_mod_visor_cn_nextgen_shield" -> "tooltip.tacz_bnb.helmet_module.compat.cn_nextgen_heavy";
            case "helmet_mod_visor_cn_swat17_shield", "helmet_mod_visor_cn_type21_visor",
                    "helmet_mod_visor_cn_type21_mandible", "helmet_mod_visor_cn_norinco_mandible" ->
                    "tooltip.tacz_bnb.helmet_module.compat.cn_highcut";
            default -> null;
        };
    }
}
