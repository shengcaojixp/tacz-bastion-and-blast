package com.taczbastion.blast;

import com.taczbastion.BastionConfig;
import com.taczbastion.item.HelmetModuleSpec;
import net.minecraft.ChatFormatting;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 战术投掷物全系规格表（美系 16 款 + 俄系 16 款 + 中系 16 款 = 共 48 款）：
 * 统一维护阵营、类别、分级、引信结构、爆破/破片/闪光/烟雾/燃烧参数与堆叠上限，
 * 供物品注册、抛射体实体、烟幕/燃烧实体、客户端渲染与战术轮盘共享。
 */
public record GrenadeSpec(
        String id,
        Faction faction,
        Category category,
        HelmetModuleSpec.GearTier tier,
        FuseType fuseType,
        float fuseSeconds,
        float impactArmSeconds,
        float blastRadius,
        float overpressureDamage,
        int shrapnelCount,
        float shrapnelDamage,
        float flashRadius,
        float flashDurationSec,
        int multiBangCount,
        int multiBangIntervalTicks,
        float smokeRadius,
        float smokeDurationSec,
        int smokeColorRgb,
        boolean instantSmokeBurst,
        boolean blocksThermal,
        boolean isTearGas,
        float fireRadius,
        float fireDurationSec,
        float thermiteMeltMultiplier,
        int maxStackSize
) {
    public enum Faction {
        US("tooltip.tacz_bnb.grenade.faction.us"),
        RU("tooltip.tacz_bnb.grenade.faction.ru"),
        CN("tooltip.tacz_bnb.grenade.faction.cn");

        private final String translationKey;

        Faction(String translationKey) {
            this.translationKey = translationKey;
        }

        public String translationKey() {
            return translationKey;
        }
    }

    public enum Category {
        FRAG("tooltip.tacz_bnb.grenade.category.frag", ChatFormatting.RED, 0xEF4444),
        OFFENSIVE("tooltip.tacz_bnb.grenade.category.offensive", ChatFormatting.GOLD, 0xF97316),
        THERMOBARIC("tooltip.tacz_bnb.grenade.category.thermobaric", ChatFormatting.DARK_RED, 0xDC2626),
        FLASH("tooltip.tacz_bnb.grenade.category.flash", ChatFormatting.AQUA, 0x38BDF8),
        MULTI_FLASH("tooltip.tacz_bnb.grenade.category.multi_flash", ChatFormatting.WHITE, 0x7DD3FC),
        SMOKE("tooltip.tacz_bnb.grenade.category.smoke", ChatFormatting.GREEN, 0x10B981),
        IR_SMOKE("tooltip.tacz_bnb.grenade.category.ir_smoke", ChatFormatting.LIGHT_PURPLE, 0xA855F7),
        INCENDIARY("tooltip.tacz_bnb.grenade.category.incendiary", ChatFormatting.GOLD, 0xF59E0B),
        WHITE_PHOSPHORUS("tooltip.tacz_bnb.grenade.category.white_phosphorus", ChatFormatting.YELLOW, 0xFACC15),
        TEAR_GAS("tooltip.tacz_bnb.grenade.category.tear_gas", ChatFormatting.YELLOW, 0xC4D672),
        TOXIC_GAS("tooltip.tacz_bnb.grenade.category.toxic_gas", ChatFormatting.GREEN, 0x84CC16),
        CORROSIVE_GAS("tooltip.tacz_bnb.grenade.category.corrosive_gas", ChatFormatting.GOLD, 0xCA8A04);

        private final String translationKey;
        private final ChatFormatting color;
        private final int accentRgb;

        Category(String translationKey, ChatFormatting color, int accentRgb) {
            this.translationKey = translationKey;
            this.color = color;
            this.accentRgb = accentRgb;
        }

        public String translationKey() {
            return translationKey;
        }

        public ChatFormatting color() {
            return color;
        }

        public int accentRgb() {
            return accentRgb;
        }
    }

    public enum FuseType {
        LEVER_SPOON("tooltip.tacz_bnb.grenade.fuse.lever_spoon"),
        PULL_FRICTION("tooltip.tacz_bnb.grenade.fuse.pull_friction"),
        IMPACT_HYBRID("tooltip.tacz_bnb.grenade.fuse.impact_hybrid"),
        IMPACT_GLASS("tooltip.tacz_bnb.grenade.fuse.impact_glass");

        private final String translationKey;

        FuseType(String translationKey) {
            this.translationKey = translationKey;
        }

        public String translationKey() {
            return translationKey;
        }

        public boolean hasSpoon() {
            return this == LEVER_SPOON || this == IMPACT_HYBRID;
        }

        public boolean cooksOnPinPull() {
            return this == PULL_FRICTION;
        }

        public boolean isImpact() {
            return this == IMPACT_HYBRID || this == IMPACT_GLASS;
        }
    }

    public enum GasProfile {
        NONE((byte) 0),
        CS_TEAR((byte) 1),
        TOXIN_HEAVY((byte) 2),
        RIOT_DISORIENT((byte) 3),
        CHOKE_BURST((byte) 4),
        CORROSIVE_MIST((byte) 5);

        private final byte id;

        GasProfile(byte id) {
            this.id = id;
        }

        public byte id() {
            return id;
        }

        public boolean isHazard() {
            return this != NONE;
        }

        /** 无色无味潜行神经毒气（VMW 风格）：不渲染烟团，无持续发烟与粒子，无状态图标，仅凭视野直接扭曲与失衡提示 */
        public boolean isStealthInvisible() {
            return this == TOXIN_HEAVY;
        }

        /** 低浓度微薄刺激气雾（RGDK-12 / DF-91 / XM-40）：极淡贴地微雾，不充当掩体烟墙 */
        public boolean isLowProfileMist() {
            return this == RIOT_DISORIENT || this == CHOKE_BURST || this == CORROSIVE_MIST;
        }

        /** 不向玩家 HUD 显示原版药水图标与粒子，直接通过感官后效 + 静默移速衰减作用于目标 */
        public boolean usesHiddenDebuff() {
            return this == TOXIN_HEAVY || this == RIOT_DISORIENT || this == CHOKE_BURST;
        }

        public static GasProfile fromId(byte id) {
            for (GasProfile p : values()) {
                if (p.id == id) {
                    return p;
                }
            }
            return NONE;
        }
    }

    // ==================== 美系 US (16) ====================
    public static final GrenadeSpec US_MK2 = frag(
            "grenade_us_mk2", Faction.US, Category.FRAG, HelmetModuleSpec.GearTier.TIER_1, FuseType.LEVER_SPOON,
            4.5f, 0.0f, 14.5f, 88.0f, 90, 11.00f, 6);
    public static final GrenadeSpec US_M26A1 = frag(
            "grenade_us_m26a1", Faction.US, Category.FRAG, HelmetModuleSpec.GearTier.TIER_1, FuseType.LEVER_SPOON,
            4.2f, 0.0f, 15.0f, 93.0f, 96, 11.60f, 6);
    public static final GrenadeSpec US_M67 = frag(
            "grenade_us_m67", Faction.US, Category.FRAG, HelmetModuleSpec.GearTier.TIER_2, FuseType.LEVER_SPOON,
            4.2f, 0.0f, 16.0f, 108.0f, 110, 13.00f, 6);
    public static final GrenadeSpec US_MK3A2 = frag(
            "grenade_us_mk3a2", Faction.US, Category.OFFENSIVE, HelmetModuleSpec.GearTier.TIER_2, FuseType.LEVER_SPOON,
            4.2f, 0.0f, 12.5f, 116.0f, 30, 8.00f, 3);
    public static final GrenadeSpec US_M111 = frag(
            "grenade_us_m111", Faction.US, Category.OFFENSIVE, HelmetModuleSpec.GearTier.TIER_3, FuseType.LEVER_SPOON,
            3.8f, 0.0f, 13.5f, 130.0f, 34, 8.00f, 3);
    public static final GrenadeSpec US_ETMP = frag(
            "grenade_us_etmp", Faction.US, Category.FRAG, HelmetModuleSpec.GearTier.TIER_4, FuseType.LEVER_SPOON,
            3.8f, 0.0f, 18.0f, 124.0f, 140, 14.40f, 3);
    public static final GrenadeSpec US_M84 = flash(
            "grenade_us_m84", Faction.US, Category.FLASH, HelmetModuleSpec.GearTier.TIER_2, FuseType.LEVER_SPOON,
            1.8f, 54.0f, 4.4f, 1, 7, 6);
    public static final GrenadeSpec US_MK141 = flash(
            "grenade_us_mk141", Faction.US, Category.FLASH, HelmetModuleSpec.GearTier.TIER_3, FuseType.LEVER_SPOON,
            1.6f, 64.0f, 5.3f, 1, 7, 6);
    public static final GrenadeSpec US_M7290 = flash(
            "grenade_us_m7290", Faction.US, Category.MULTI_FLASH, HelmetModuleSpec.GearTier.TIER_4, FuseType.LEVER_SPOON,
            1.7f, 60.0f, 3.2f, 5, 7, 3);
    public static final GrenadeSpec US_M83 = smoke(
            "grenade_us_m83", Faction.US, Category.SMOKE, HelmetModuleSpec.GearTier.TIER_1, FuseType.LEVER_SPOON,
            2.0f, 14.0f, 30.0f, 0xDFDDD6, false, false, false, 6);
    public static final GrenadeSpec US_M18_GREEN = smoke(
            "grenade_us_m18_green", Faction.US, Category.SMOKE, HelmetModuleSpec.GearTier.TIER_2, FuseType.LEVER_SPOON,
            1.8f, 12.5f, 32.0f, 0x28D458, false, false, false, 6);
    public static final GrenadeSpec US_M18_RED = smoke(
            "grenade_us_m18_red", Faction.US, Category.SMOKE, HelmetModuleSpec.GearTier.TIER_2, FuseType.LEVER_SPOON,
            1.8f, 12.5f, 32.0f, 0xE02438, false, false, false, 6);
    public static final GrenadeSpec US_M106_IR = smoke(
            "grenade_us_m106_ir", Faction.US, Category.IR_SMOKE, HelmetModuleSpec.GearTier.TIER_4, FuseType.LEVER_SPOON,
            1.2f, 15.0f, 30.0f, 0x5A6068, true, true, false, 3);
    public static final GrenadeSpec US_AN_M14 = incendiary(
            "grenade_us_an_m14", Faction.US, HelmetModuleSpec.GearTier.TIER_3, FuseType.LEVER_SPOON,
            2.0f, 5.5f, 18.0f, 2.4f, 3);
    public static final GrenadeSpec US_M34_WP = new GrenadeSpec(
            "grenade_us_m34_wp", Faction.US, Category.WHITE_PHOSPHORUS, HelmetModuleSpec.GearTier.TIER_4, FuseType.LEVER_SPOON,
            3.8f, 0.0f,
            13.0f, 72.0f, 60, 10.00f,
            0.0f, 0.0f, 1, 7,
            13.0f, 26.0f, 0xF4F7FA, true, true, false,
            7.5f, 15.0f, 1.7f, 3);
    public static final GrenadeSpec US_M7A3_CS = smoke(
            "grenade_us_m7a3_cs", Faction.US, Category.TEAR_GAS, HelmetModuleSpec.GearTier.TIER_3, FuseType.LEVER_SPOON,
            2.0f, 14.5f, 32.0f, 0xCBD86C, false, false, true, 3);
    public static final GrenadeSpec US_M96_TOX = smoke(
            "grenade_us_m96_tox", Faction.US, Category.TOXIC_GAS, HelmetModuleSpec.GearTier.TIER_3, FuseType.LEVER_SPOON,
            2.0f, 15.5f, 30.0f, 0x8FB84A, false, false, true, 3);
    public static final GrenadeSpec TACTICAL_ACID_MIST = new GrenadeSpec(
            "grenade_tactical_acid_mist", Faction.US, Category.CORROSIVE_GAS, HelmetModuleSpec.GearTier.TIER_4, FuseType.LEVER_SPOON,
            2.0f, 0.0f,
            0.0f, 0.0f, 0, 0.0f,
            0.0f, 0.0f, 1, 7,
            13.5f, 30.0f, 0xB89336, false, false, true,
            7.2f, 28.0f, 2.2f, 3);

    // ==================== 俄系 RU (16) ====================
    public static final GrenadeSpec RU_RG42 = frag(
            "grenade_ru_rg42", Faction.RU, Category.FRAG, HelmetModuleSpec.GearTier.TIER_1, FuseType.LEVER_SPOON,
            3.8f, 0.0f, 14.5f, 90.0f, 90, 11.00f, 6);
    public static final GrenadeSpec RU_F1 = frag(
            "grenade_ru_f1", Faction.RU, Category.FRAG, HelmetModuleSpec.GearTier.TIER_2, FuseType.LEVER_SPOON,
            3.8f, 0.0f, 17.2f, 104.0f, 126, 12.80f, 3);
    public static final GrenadeSpec RU_RGD5 = frag(
            "grenade_ru_rgd5", Faction.RU, Category.FRAG, HelmetModuleSpec.GearTier.TIER_2, FuseType.LEVER_SPOON,
            3.6f, 0.0f, 15.5f, 102.0f, 104, 12.40f, 6);
    public static final GrenadeSpec RU_RGN = frag(
            "grenade_ru_rgn", Faction.RU, Category.OFFENSIVE, HelmetModuleSpec.GearTier.TIER_3, FuseType.IMPACT_HYBRID,
            3.6f, 0.8f, 13.0f, 124.0f, 40, 8.00f, 3);
    public static final GrenadeSpec RU_RGO = frag(
            "grenade_ru_rgo", Faction.RU, Category.FRAG, HelmetModuleSpec.GearTier.TIER_4, FuseType.IMPACT_HYBRID,
            3.6f, 0.8f, 17.6f, 116.0f, 134, 13.80f, 3);
    public static final GrenadeSpec RU_RG60TB = frag(
            "grenade_ru_rg60tb", Faction.RU, Category.THERMOBARIC, HelmetModuleSpec.GearTier.TIER_4, FuseType.LEVER_SPOON,
            3.8f, 0.0f, 19.0f, 156.0f, 24, 9.00f, 3);
    public static final GrenadeSpec RU_ZARYA2 = flash(
            "grenade_ru_zarya2", Faction.RU, Category.FLASH, HelmetModuleSpec.GearTier.TIER_2, FuseType.LEVER_SPOON,
            2.0f, 56.0f, 4.6f, 1, 7, 6);
    public static final GrenadeSpec RU_ZARYA3 = flash(
            "grenade_ru_zarya3", Faction.RU, Category.FLASH, HelmetModuleSpec.GearTier.TIER_3, FuseType.LEVER_SPOON,
            1.7f, 66.0f, 5.5f, 1, 7, 6);
    public static final GrenadeSpec RU_FAKEL = flash(
            "grenade_ru_fakel", Faction.RU, Category.MULTI_FLASH, HelmetModuleSpec.GearTier.TIER_4, FuseType.LEVER_SPOON,
            1.8f, 60.0f, 3.2f, 5, 7, 3);
    public static final GrenadeSpec RU_RDG2B = smoke(
            "grenade_ru_rdg2b", Faction.RU, Category.SMOKE, HelmetModuleSpec.GearTier.TIER_1, FuseType.PULL_FRICTION,
            1.8f, 13.5f, 30.0f, 0xE4E2DB, false, false, false, 6);
    public static final GrenadeSpec RU_RDG2CH = smoke(
            "grenade_ru_rdg2ch", Faction.RU, Category.SMOKE, HelmetModuleSpec.GearTier.TIER_2, FuseType.PULL_FRICTION,
            1.8f, 14.0f, 30.0f, 0x16181B, false, false, false, 6);
    public static final GrenadeSpec RU_RDGP = smoke(
            "grenade_ru_rdgp", Faction.RU, Category.SMOKE, HelmetModuleSpec.GearTier.TIER_3, FuseType.LEVER_SPOON,
            1.5f, 14.0f, 30.0f, 0xDFDDD6, false, false, false, 6);
    public static final GrenadeSpec RU_RDGU_IR = smoke(
            "grenade_ru_rdgu_ir", Faction.RU, Category.IR_SMOKE, HelmetModuleSpec.GearTier.TIER_4, FuseType.LEVER_SPOON,
            1.2f, 15.0f, 30.0f, 0x5A6068, true, true, false, 3);
    public static final GrenadeSpec RU_MOLOTOV = incendiary(
            "grenade_ru_molotov", Faction.RU, HelmetModuleSpec.GearTier.TIER_1, FuseType.IMPACT_GLASS,
            8.0f, 8.0f, 16.0f, 1.0f, 6);
    public static final GrenadeSpec RU_ZG1 = incendiary(
            "grenade_ru_zg1", Faction.RU, HelmetModuleSpec.GearTier.TIER_3, FuseType.LEVER_SPOON,
            2.2f, 5.5f, 18.0f, 2.3f, 3);
    public static final GrenadeSpec RU_CHERYOMUKHA6 = smoke(
            "grenade_ru_cheryomukha6", Faction.RU, Category.TEAR_GAS, HelmetModuleSpec.GearTier.TIER_3, FuseType.LEVER_SPOON,
            2.0f, 14.5f, 32.0f, 0xCBD86C, false, false, true, 3);
    public static final GrenadeSpec RU_RGDK_RIOT = smoke(
            "grenade_ru_rgdk_riot", Faction.RU, Category.TOXIC_GAS, HelmetModuleSpec.GearTier.TIER_3, FuseType.LEVER_SPOON,
            1.9f, 15.0f, 28.0f, 0xC4BC58, false, false, true, 3);

    // ==================== 中系 CN (16) ====================
    public static final GrenadeSpec CN_TYPE67 = frag(
            "grenade_cn_type67", Faction.CN, Category.FRAG, HelmetModuleSpec.GearTier.TIER_1, FuseType.PULL_FRICTION,
            3.4f, 0.0f, 14.8f, 92.0f, 92, 11.20f, 6);
    public static final GrenadeSpec CN_TYPE77_1 = frag(
            "grenade_cn_type77_1", Faction.CN, Category.FRAG, HelmetModuleSpec.GearTier.TIER_2, FuseType.PULL_FRICTION,
            3.3f, 0.0f, 15.2f, 98.0f, 100, 12.00f, 6);
    public static final GrenadeSpec CN_TYPE82_2 = frag(
            "grenade_cn_type82_2", Faction.CN, Category.FRAG, HelmetModuleSpec.GearTier.TIER_2, FuseType.LEVER_SPOON,
            3.5f, 0.0f, 15.8f, 105.0f, 108, 12.80f, 6);
    public static final GrenadeSpec CN_TYPE86 = frag(
            "grenade_cn_type86", Faction.CN, Category.FRAG, HelmetModuleSpec.GearTier.TIER_3, FuseType.LEVER_SPOON,
            3.4f, 0.0f, 16.8f, 110.0f, 122, 12.40f, 6);
    public static final GrenadeSpec CN_DSS161 = frag(
            "grenade_cn_dss161", Faction.CN, Category.OFFENSIVE, HelmetModuleSpec.GearTier.TIER_3, FuseType.LEVER_SPOON,
            3.5f, 0.0f, 14.0f, 136.0f, 36, 8.00f, 3);
    public static final GrenadeSpec CN_DSY151 = frag(
            "grenade_cn_dsy151", Faction.CN, Category.THERMOBARIC, HelmetModuleSpec.GearTier.TIER_4, FuseType.LEVER_SPOON,
            3.6f, 0.0f, 20.0f, 170.0f, 24, 9.00f, 3);
    public static final GrenadeSpec CN_JZ1 = flash(
            "grenade_cn_jz1", Faction.CN, Category.FLASH, HelmetModuleSpec.GearTier.TIER_2, FuseType.LEVER_SPOON,
            1.9f, 56.0f, 4.5f, 1, 7, 6);
    public static final GrenadeSpec CN_DSB151 = flash(
            "grenade_cn_dsb151", Faction.CN, Category.FLASH, HelmetModuleSpec.GearTier.TIER_3, FuseType.LEVER_SPOON,
            1.6f, 65.0f, 5.4f, 1, 7, 6);
    public static final GrenadeSpec CN_FB9 = flash(
            "grenade_cn_fb9", Faction.CN, Category.MULTI_FLASH, HelmetModuleSpec.GearTier.TIER_4, FuseType.LEVER_SPOON,
            1.7f, 62.0f, 3.2f, 5, 7, 3);
    public static final GrenadeSpec CN_TYPE82_SMOKE = smoke(
            "grenade_cn_type82_smoke", Faction.CN, Category.SMOKE, HelmetModuleSpec.GearTier.TIER_1, FuseType.LEVER_SPOON,
            1.9f, 14.0f, 30.0f, 0xDFDDD6, false, false, false, 6);
    public static final GrenadeSpec CN_DSF161_ORANGE = smoke(
            "grenade_cn_dsf161_orange", Faction.CN, Category.SMOKE, HelmetModuleSpec.GearTier.TIER_2, FuseType.LEVER_SPOON,
            1.7f, 12.5f, 32.0f, 0xF26518, false, false, false, 6);
    public static final GrenadeSpec CN_DSF161_GREEN = smoke(
            "grenade_cn_dsf161_green", Faction.CN, Category.SMOKE, HelmetModuleSpec.GearTier.TIER_2, FuseType.LEVER_SPOON,
            1.7f, 12.5f, 32.0f, 0x22C55E, false, false, false, 6);
    public static final GrenadeSpec CN_IR_SMOKE = smoke(
            "grenade_cn_ir_smoke", Faction.CN, Category.IR_SMOKE, HelmetModuleSpec.GearTier.TIER_4, FuseType.LEVER_SPOON,
            1.2f, 15.0f, 30.0f, 0x5A6068, true, true, false, 3);
    public static final GrenadeSpec CN_TYPE62_INC = incendiary(
            "grenade_cn_type62_inc", Faction.CN, HelmetModuleSpec.GearTier.TIER_2, FuseType.LEVER_SPOON,
            2.2f, 7.0f, 16.0f, 1.5f, 3);
    public static final GrenadeSpec CN_DSR161 = incendiary(
            "grenade_cn_dsr161", Faction.CN, HelmetModuleSpec.GearTier.TIER_4, FuseType.LEVER_SPOON,
            2.0f, 5.5f, 18.0f, 2.6f, 3);
    public static final GrenadeSpec CN_CS_RIOT = smoke(
            "grenade_cn_cs_riot", Faction.CN, Category.TEAR_GAS, HelmetModuleSpec.GearTier.TIER_3, FuseType.LEVER_SPOON,
            1.9f, 14.5f, 32.0f, 0xCBD86C, false, false, true, 3);
    public static final GrenadeSpec CN_DF91_CHOKE = smoke(
            "grenade_cn_df91_choke", Faction.CN, Category.TOXIC_GAS, HelmetModuleSpec.GearTier.TIER_4, FuseType.PULL_FRICTION,
            1.5f, 14.0f, 25.0f, 0x74A8A4, true, false, true, 3);

    private static final List<GrenadeSpec> ALL = List.of(
            // US (18)
            US_MK2, US_M26A1, US_M67, US_MK3A2, US_M111, US_ETMP,
            US_M84, US_MK141, US_M7290,
            US_M83, US_M18_GREEN, US_M18_RED, US_M106_IR,
            US_AN_M14, US_M34_WP, US_M7A3_CS, US_M96_TOX, TACTICAL_ACID_MIST,
            // RU (17)
            RU_RG42, RU_F1, RU_RGD5, RU_RGN, RU_RGO, RU_RG60TB,
            RU_ZARYA2, RU_ZARYA3, RU_FAKEL,
            RU_RDG2B, RU_RDG2CH, RU_RDGP, RU_RDGU_IR,
            RU_MOLOTOV, RU_ZG1, RU_CHERYOMUKHA6, RU_RGDK_RIOT,
            // CN (17)
            CN_TYPE67, CN_TYPE77_1, CN_TYPE82_2, CN_TYPE86, CN_DSS161, CN_DSY151,
            CN_JZ1, CN_DSB151, CN_FB9,
            CN_TYPE82_SMOKE, CN_DSF161_ORANGE, CN_DSF161_GREEN, CN_IR_SMOKE,
            CN_TYPE62_INC, CN_DSR161, CN_CS_RIOT, CN_DF91_CHOKE
    );

    private static final Map<String, GrenadeSpec> BY_ID;
    private static final Map<Faction, List<GrenadeSpec>> BY_FACTION;

    static {
        Map<String, GrenadeSpec> map = new LinkedHashMap<>(ALL.size());
        EnumMap<Faction, java.util.ArrayList<GrenadeSpec>> factionLists = new EnumMap<>(Faction.class);
        for (Faction f : Faction.values()) {
            factionLists.put(f, new java.util.ArrayList<>());
        }
        for (GrenadeSpec spec : ALL) {
            map.put(spec.id, spec);
            factionLists.get(spec.faction).add(spec);
        }
        BY_ID = Collections.unmodifiableMap(map);
        EnumMap<Faction, List<GrenadeSpec>> frozen = new EnumMap<>(Faction.class);
        for (Map.Entry<Faction, java.util.ArrayList<GrenadeSpec>> e : factionLists.entrySet()) {
            frozen.put(e.getKey(), Collections.unmodifiableList(e.getValue()));
        }
        BY_FACTION = Collections.unmodifiableMap(frozen);
    }

    private static GrenadeSpec frag(
            String id, Faction faction, Category category, HelmetModuleSpec.GearTier tier, FuseType fuseType,
            float fuseSeconds, float impactArmSeconds, float blastRadius, float overpressureDamage,
            int shrapnelCount, float shrapnelDamage, int maxStackSize
    ) {
        return new GrenadeSpec(
                id, faction, category, tier, fuseType,
                fuseSeconds, impactArmSeconds,
                blastRadius, overpressureDamage, shrapnelCount, shrapnelDamage,
                0.0f, 0.0f, 1, 7,
                0.0f, 0.0f, 0, false, false, false,
                0.0f, 0.0f, 0.0f,
                maxStackSize
        );
    }

    private static GrenadeSpec flash(
            String id, Faction faction, Category category, HelmetModuleSpec.GearTier tier, FuseType fuseType,
            float fuseSeconds, float flashRadius, float flashDurationSec,
            int multiBangCount, int multiBangIntervalTicks, int maxStackSize
    ) {
        return new GrenadeSpec(
                id, faction, category, tier, fuseType,
                fuseSeconds, 0.0f,
                0.0f, 0.0f, 0, 0.0f,
                flashRadius, flashDurationSec, multiBangCount, multiBangIntervalTicks,
                0.0f, 0.0f, 0, false, false, false,
                0.0f, 0.0f, 0.0f,
                maxStackSize
        );
    }

    private static GrenadeSpec smoke(
            String id, Faction faction, Category category, HelmetModuleSpec.GearTier tier, FuseType fuseType,
            float fuseSeconds, float smokeRadius, float smokeDurationSec, int smokeColorRgb,
            boolean instantSmokeBurst, boolean blocksThermal, boolean isTearGas, int maxStackSize
    ) {
        return new GrenadeSpec(
                id, faction, category, tier, fuseType,
                fuseSeconds, 0.0f,
                0.0f, 0.0f, 0, 0.0f,
                0.0f, 0.0f, 1, 7,
                smokeRadius, smokeDurationSec, smokeColorRgb, instantSmokeBurst, blocksThermal, isTearGas,
                0.0f, 0.0f, 0.0f,
                maxStackSize
        );
    }

    private static GrenadeSpec incendiary(
            String id, Faction faction, HelmetModuleSpec.GearTier tier, FuseType fuseType,
            float fuseSeconds, float fireRadius, float fireDurationSec, float thermiteMeltMultiplier, int maxStackSize
    ) {
        return new GrenadeSpec(
                id, faction, Category.INCENDIARY, tier, fuseType,
                fuseSeconds, 0.0f,
                0.0f, 0.0f, 0, 0.0f,
                0.0f, 0.0f, 1, 7,
                0.0f, 0.0f, 0, false, false, false,
                fireRadius, fireDurationSec, thermiteMeltMultiplier,
                maxStackSize
        );
    }

    @Nullable
    public static GrenadeSpec of(@Nullable String id) {
        if (id == null || id.isEmpty()) {
            return null;
        }
        return BY_ID.get(id.toLowerCase(Locale.ROOT));
    }

    @Nullable
    public static GrenadeSpec of(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        if (stack.getItem() instanceof GrenadeItem grenadeItem) {
            return grenadeItem.getSpec();
        }
        return null;
    }

    public static List<GrenadeSpec> all() {
        return ALL;
    }

    public static List<GrenadeSpec> byFaction(Faction faction) {
        if (faction == null) {
            return List.of();
        }
        return BY_FACTION.getOrDefault(faction, List.of());
    }

    public int fuseTicks() {
        return Math.max(1, Math.round(fuseSeconds * 20.0f));
    }

    public int impactArmTicks() {
        return Math.max(0, Math.round(impactArmSeconds * 20.0f));
    }

    public int smokeDurationTicks() {
        return Math.max(0, Math.round(smokeDurationSec * 20.0f));
    }

    public int fireDurationTicks() {
        return Math.max(0, Math.round(fireDurationSec * 20.0f));
    }

    public boolean isExplosive() {
        return category == Category.FRAG || category == Category.OFFENSIVE || category == Category.THERMOBARIC;
    }

    public boolean isFlash() {
        return category == Category.FLASH || category == Category.MULTI_FLASH;
    }

    public boolean isSmoke() {
        return category == Category.SMOKE
                || category == Category.IR_SMOKE
                || category == Category.TEAR_GAS
                || category == Category.TOXIC_GAS
                || category == Category.CORROSIVE_GAS;
    }

    public GasProfile gasProfile() {
        return switch (id) {
            case "grenade_us_m96_tox" -> GasProfile.TOXIN_HEAVY;
            case "grenade_ru_rgdk_riot" -> GasProfile.RIOT_DISORIENT;
            case "grenade_cn_df91_choke" -> GasProfile.CHOKE_BURST;
            case "grenade_tactical_acid_mist" -> GasProfile.CORROSIVE_MIST;
            default -> isTearGas ? GasProfile.CS_TEAR : GasProfile.NONE;
        };
    }

    public boolean isIncendiary() {
        return category == Category.INCENDIARY || category == Category.WHITE_PHOSPHORUS;
    }

    public boolean isStickGrenade() {
        return "grenade_cn_type67".equals(id) || "grenade_cn_type77_1".equals(id);
    }

    /** 投掷基础初速（方块/tick）：木柄/轻型卵形弹抛距更远，重型发烟/铝热弹略沉。 */
    public float baseThrowVelocity(boolean underhand) {
        if (underhand) {
            return 0.62f;
        }
        if (isStickGrenade()) {
            return 1.38f;
        }
        return switch (category) {
            case FRAG, OFFENSIVE, FLASH -> 1.32f;
            case MULTI_FLASH, THERMOBARIC -> 1.22f;
            case SMOKE, IR_SMOKE, TEAR_GAS -> 1.18f;
            case TOXIC_GAS, CORROSIVE_GAS -> 1.16f;
            case INCENDIARY, WHITE_PHOSPHORUS -> fuseType == FuseType.IMPACT_GLASS ? 1.24f : 1.16f;
        };
    }

    public float effectiveFuseSeconds() {
        return Math.max(0.25f, fuseSeconds * BastionConfig.getGrenadeFuseTimeScale());
    }

    public int effectiveFuseTicks() {
        return Math.max(5, Math.round(effectiveFuseSeconds() * 20.0f));
    }

    public float effectiveBlastRadius() {
        return blastRadius > 0.0f ? Math.max(1.0f, blastRadius * BastionConfig.getExplosiveRadiusScale()) : 0.0f;
    }

    public float effectiveOverpressureDamage() {
        return overpressureDamage * BastionConfig.getExplosiveDamageScale();
    }

    public int effectiveShrapnelCount() {
        return shrapnelCount > 0 ? Math.max(0, Math.round(shrapnelCount * BastionConfig.getExplosiveShrapnelCountScale())) : 0;
    }

    public float effectiveShrapnelDamage() {
        return shrapnelDamage * BastionConfig.getExplosiveDamageScale();
    }

    public float effectiveFlashRadius() {
        return flashRadius > 0.0f ? Math.max(1.5f, flashRadius * BastionConfig.getFlashbangRadiusScale()) : 0.0f;
    }

    public float effectiveFlashDurationSec() {
        return flashDurationSec > 0.0f ? Math.max(0.25f, flashDurationSec * BastionConfig.getFlashbangDurationScale()) : 0.0f;
    }

    public float effectiveSmokeRadius() {
        return smokeRadius > 0.0f ? Math.max(1.5f, smokeRadius * BastionConfig.getSmokeRadiusScale()) : 0.0f;
    }

    public float effectiveSmokeDurationSec() {
        return smokeDurationSec > 0.0f ? Math.max(3.0f, smokeDurationSec * BastionConfig.getSmokeDurationScale()) : 0.0f;
    }

    public float effectiveFireRadius() {
        return fireRadius > 0.0f ? Math.max(1.2f, fireRadius * BastionConfig.getFireRadiusScale()) : 0.0f;
    }

    public float effectiveFireDurationSec() {
        return fireDurationSec > 0.0f ? Math.max(3.0f, fireDurationSec * BastionConfig.getFireDurationScale()) : 0.0f;
    }

    public float effectiveThrowVelocity(boolean underhand) {
        return baseThrowVelocity(underhand) * BastionConfig.getGrenadeThrowVelocityScale();
    }

    public int effectiveMaxStackSize() {
        return switch (BastionConfig.getGrenadeStackMode()) {
            case HARDCORE_1 -> 1;
            case TACTICAL_3_6 -> maxStackSize;
            case RELAXED_6_12 -> Math.min(64, maxStackSize * 2);
        };
    }
}
