package com.taczbastion.blast;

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
 * 阵地布设爆破物全系规格表（21 项）：
 * 涵盖遥控 C4 炸药包、定向阔剑地雷（支持 IR 红外触发 / 无线双模）、压发与跳雷、CQB 定向破门条。
 */
public record OrdnanceSpec(
        String id,
        Faction faction,
        OrdnanceKind kind,
        HelmetModuleSpec.GearTier tier,
        PlacementSurface surface,
        int maxStack,
        int armDelayTicks,
        float blastRadius,
        float overpressureDamage,
        int shrapnelCount,
        float shrapnelDamage,
        boolean thermobaric,
        float shockMult,
        float coneHalfAngleDeg,
        float coneRange,
        float backBlastRadius,
        float triggerRange,
        float bounceHeight,
        int triggerFuseTicks,
        int breachPowerTier,
        boolean breachFlash,
        int defuseTicks,
        float hitboxWidth,
        float hitboxHeight,
        boolean supportsIrLaser,
        boolean iffFriendly,
        int laserColorRgb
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

    public enum OrdnanceKind {
        REMOTE_C4("tooltip.tacz_bnb.ordnance.kind.remote_c4", ChatFormatting.GOLD, 0xF59E0B),
        CLAYMORE("tooltip.tacz_bnb.ordnance.kind.claymore", ChatFormatting.RED, 0xEF4444),
        PRESSURE_MINE("tooltip.tacz_bnb.ordnance.kind.pressure_mine", ChatFormatting.YELLOW, 0xEAB308),
        BOUNCING_MINE("tooltip.tacz_bnb.ordnance.kind.bouncing_mine", ChatFormatting.AQUA, 0x06B6D4),
        BREACH_CHARGE("tooltip.tacz_bnb.ordnance.kind.breach_charge", ChatFormatting.LIGHT_PURPLE, 0xA855F7);

        private final String translationKey;
        private final ChatFormatting color;
        private final int accentRgb;

        OrdnanceKind(String translationKey, ChatFormatting color, int accentRgb) {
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

    public enum PlacementSurface {
        ANY_SURFACE,
        FLOOR_ONLY,
        WALL_OR_DOOR
    }

    // ==================== 2.1 遥控 C4 / 工程装药 (6) ====================
    public static final OrdnanceSpec US_M112_C4 = remoteC4(
            "explosive_us_m112_c4", Faction.US, HelmetModuleSpec.GearTier.TIER_2, 4,
            6.8f, 72.0f, 40, 8.4f, false, 1.15f, 35, 0.42f, 0.22f);

    public static final OrdnanceSpec US_M183_SATCHEL = remoteC4(
            "explosive_us_m183_satchel", Faction.US, HelmetModuleSpec.GearTier.TIER_4, 2,
            10.5f, 114.0f, 80, 10.2f, false, 1.45f, 55, 0.56f, 0.34f);

    public static final OrdnanceSpec RU_SZ4_CHARGE = remoteC4(
            "explosive_ru_sz4_charge", Faction.RU, HelmetModuleSpec.GearTier.TIER_2, 4,
            7.4f, 81.0f, 48, 9.0f, false, 1.22f, 38, 0.44f, 0.24f);

    public static final OrdnanceSpec RU_UZ3_THERMOBARIC = remoteC4(
            "explosive_ru_uz3_thermobaric", Faction.RU, HelmetModuleSpec.GearTier.TIER_4, 2,
            9.8f, 132.0f, 16, 7.2f, true, 1.55f, 52, 0.50f, 0.32f);

    public static final OrdnanceSpec CN_TYPE80_C4 = remoteC4(
            "explosive_cn_type80_c4", Faction.CN, HelmetModuleSpec.GearTier.TIER_2, 4,
            7.0f, 75.0f, 44, 8.7f, false, 1.18f, 35, 0.42f, 0.22f);

    public static final OrdnanceSpec CN_DSZ161_SHAPED = new OrdnanceSpec(
            "explosive_cn_dsz161_shaped", Faction.CN, OrdnanceKind.REMOTE_C4, HelmetModuleSpec.GearTier.TIER_3,
            PlacementSurface.ANY_SURFACE, 3, 15,
            0.0f, 108.0f, 110, 11.4f, false, 1.30f,
            32.0f, 14.0f, 2.6f,
            0.0f, 0.0f, 0, 0, false,
            44, 0.46f, 0.28f, false, false, 0
    );

    // ==================== 2.2 定向破片地雷“此面向敌” (6) ====================
    public static final OrdnanceSpec US_M18A1_CLAYMORE = claymore(
            "mine_us_m18a1_claymore", Faction.US, HelmetModuleSpec.GearTier.TIER_2, 3,
            30.0f, 18.0f, 54.0f, 140, 10.2f, 2.2f, 8.0f, 1.15f, 40, 0.48f, 0.36f, false, 0xFF2222);

    public static final OrdnanceSpec US_M18A2_WIDE = claymore(
            "mine_us_m18a2_wide", Faction.US, HelmetModuleSpec.GearTier.TIER_3, 3,
            45.0f, 15.0f, 45.0f, 165, 9.3f, 2.4f, 7.5f, 1.15f, 42, 0.52f, 0.36f, false, 0xFF2222);

    public static final OrdnanceSpec RU_MON50 = claymore(
            "mine_ru_mon50", Faction.RU, HelmetModuleSpec.GearTier.TIER_2, 3,
            28.0f, 20.0f, 60.0f, 155, 10.8f, 2.5f, 8.5f, 1.20f, 40, 0.50f, 0.38f, false, 0xFF2222);

    public static final OrdnanceSpec RU_MON90 = claymore(
            "mine_ru_mon90", Faction.RU, HelmetModuleSpec.GearTier.TIER_4, 2,
            27.0f, 28.0f, 84.0f, 220, 12.6f, 3.2f, 11.5f, 1.38f, 55, 0.62f, 0.44f, false, 0xFF1818);

    public static final OrdnanceSpec CN_TYPE66 = claymore(
            "mine_cn_type66", Faction.CN, HelmetModuleSpec.GearTier.TIER_2, 3,
            30.0f, 18.5f, 55.5f, 148, 10.2f, 2.2f, 8.0f, 1.16f, 40, 0.48f, 0.36f, false, 0xFF2222);

    public static final OrdnanceSpec CN_GLJ08_SMART = claymore(
            "mine_cn_glj08_smart", Faction.CN, HelmetModuleSpec.GearTier.TIER_4, 3,
            34.0f, 22.0f, 66.0f, 185, 11.4f, 2.0f, 10.0f, 1.25f, 48, 0.50f, 0.38f, true, 0xFF4030);

    // ==================== 2.3 压发与跳雷系列 (6) ====================
    public static final OrdnanceSpec US_M14_TOE_POPPER = pressureMine(
            "mine_us_m14_toe_popper", Faction.US, HelmetModuleSpec.GearTier.TIER_1, 35,
            3.8f, 54.0f, 28, 7.8f, 0.85f, 0.72f, 4, 30, 0.28f, 0.14f);

    public static final OrdnanceSpec RU_PMN2 = pressureMine(
            "mine_ru_pmn2", Faction.RU, HelmetModuleSpec.GearTier.TIER_2, 35,
            5.2f, 81.0f, 48, 9.0f, 1.05f, 0.88f, 4, 36, 0.36f, 0.16f);

    public static final OrdnanceSpec CN_TYPE72A = pressureMine(
            "mine_cn_type72a", Faction.CN, HelmetModuleSpec.GearTier.TIER_2, 25,
            4.5f, 66.0f, 36, 8.4f, 0.95f, 0.80f, 3, 32, 0.30f, 0.14f);

    public static final OrdnanceSpec US_M16_BOUNCING = bouncingMine(
            "mine_us_m16_bouncing", Faction.US, HelmetModuleSpec.GearTier.TIER_3, 3,
            9.5f, 54.0f, 170, 10.5f, 1.10f, 1.05f, 1.35f, 8, 45, 0.34f, 0.24f);

    public static final OrdnanceSpec RU_OZM72_BOUNCING = bouncingMine(
            "mine_ru_ozm72_bouncing", Faction.RU, HelmetModuleSpec.GearTier.TIER_4, 2,
            11.5f, 66.0f, 225, 11.7f, 1.25f, 1.15f, 1.45f, 9, 52, 0.38f, 0.28f);

    public static final OrdnanceSpec CN_TYPE69_BOUNCING = bouncingMine(
            "mine_cn_type69_bouncing", Faction.CN, HelmetModuleSpec.GearTier.TIER_3, 3,
            10.2f, 60.0f, 190, 10.8f, 1.15f, 1.08f, 1.40f, 8, 46, 0.34f, 0.25f);

    // ==================== 2.4 CQB 定向破门爆破条 (3) ====================
    public static final OrdnanceSpec BREACH_US_M11_FRAME = breachCharge(
            "breach_us_m11_frame", Faction.US, HelmetModuleSpec.GearTier.TIER_2,
            6.8f, 57.0f, 1.10f, 1, false, 32, 0.48f, 0.48f);

    public static final OrdnanceSpec BREACH_RU_KZ6_STRIP = breachCharge(
            "breach_ru_kz6_strip", Faction.RU, HelmetModuleSpec.GearTier.TIER_3,
            8.2f, 78.0f, 1.25f, 2, false, 42, 0.54f, 0.50f);

    public static final OrdnanceSpec BREACH_CN_PBC18_CHARGE = breachCharge(
            "breach_cn_pbc18_charge", Faction.CN, HelmetModuleSpec.GearTier.TIER_4,
            9.0f, 66.0f, 1.25f, 2, true, 45, 0.50f, 0.50f);

    private static final List<OrdnanceSpec> ALL = List.of(
            US_M112_C4, US_M183_SATCHEL,
            RU_SZ4_CHARGE, RU_UZ3_THERMOBARIC,
            CN_TYPE80_C4, CN_DSZ161_SHAPED,
            US_M18A1_CLAYMORE, US_M18A2_WIDE,
            RU_MON50, RU_MON90,
            CN_TYPE66, CN_GLJ08_SMART,
            US_M14_TOE_POPPER, US_M16_BOUNCING,
            RU_PMN2, RU_OZM72_BOUNCING,
            CN_TYPE72A, CN_TYPE69_BOUNCING,
            BREACH_US_M11_FRAME, BREACH_RU_KZ6_STRIP, BREACH_CN_PBC18_CHARGE
    );

    private static final Map<String, OrdnanceSpec> BY_ID;
    private static final Map<Faction, List<OrdnanceSpec>> BY_FACTION;
    private static final Map<OrdnanceKind, List<OrdnanceSpec>> BY_KIND;

    static {
        Map<String, OrdnanceSpec> byId = new LinkedHashMap<>(ALL.size());
        Map<Faction, java.util.ArrayList<OrdnanceSpec>> byFaction = new EnumMap<>(Faction.class);
        Map<OrdnanceKind, java.util.ArrayList<OrdnanceSpec>> byKind = new EnumMap<>(OrdnanceKind.class);
        for (Faction f : Faction.values()) {
            byFaction.put(f, new java.util.ArrayList<>());
        }
        for (OrdnanceKind k : OrdnanceKind.values()) {
            byKind.put(k, new java.util.ArrayList<>());
        }
        for (OrdnanceSpec spec : ALL) {
            byId.put(spec.id(), spec);
            byFaction.get(spec.faction()).add(spec);
            byKind.get(spec.kind()).add(spec);
        }
        BY_ID = Collections.unmodifiableMap(byId);
        Map<Faction, List<OrdnanceSpec>> frozenFaction = new EnumMap<>(Faction.class);
        byFaction.forEach((k, v) -> frozenFaction.put(k, List.copyOf(v)));
        BY_FACTION = Collections.unmodifiableMap(frozenFaction);

        Map<OrdnanceKind, List<OrdnanceSpec>> frozenKind = new EnumMap<>(OrdnanceKind.class);
        byKind.forEach((k, v) -> frozenKind.put(k, List.copyOf(v)));
        BY_KIND = Collections.unmodifiableMap(frozenKind);
    }

    private static OrdnanceSpec remoteC4(
            String id, Faction faction, HelmetModuleSpec.GearTier tier, int stack,
            float blastRadius, float overpressure, int shrapnelCount, float shrapnelDmg,
            boolean thermobaric, float shockMult, int defuseTicks, float w, float h
    ) {
        return new OrdnanceSpec(
                id, faction, OrdnanceKind.REMOTE_C4, tier, PlacementSurface.ANY_SURFACE, stack, 15,
                blastRadius, overpressure, shrapnelCount, shrapnelDmg, thermobaric, shockMult,
                0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0, 0, false,
                defuseTicks, w, h, false, false, 0
        );
    }

    private static OrdnanceSpec claymore(
            String id, Faction faction, HelmetModuleSpec.GearTier tier, int stack,
            float halfAngleDeg, float coneRange, float overpressure, int shrapnelCount, float shrapnelDmg,
            float backBlastRadius, float triggerRange, float shockMult,
            int defuseTicks, float w, float h, boolean iffFriendly, int laserColorRgb
    ) {
        return new OrdnanceSpec(
                id, faction, OrdnanceKind.CLAYMORE, tier, PlacementSurface.FLOOR_ONLY, stack, 30,
                0.0f, overpressure, shrapnelCount, shrapnelDmg, false, shockMult,
                halfAngleDeg, coneRange, backBlastRadius, triggerRange, 0.0f, 3, 0, false,
                defuseTicks, w, h, true, iffFriendly, laserColorRgb
        );
    }

    private static OrdnanceSpec pressureMine(
            String id, Faction faction, HelmetModuleSpec.GearTier tier, int armDelay,
            float blastRadius, float overpressure, int shrapnelCount, float shrapnelDmg, float shockMult,
            float triggerRange, int triggerFuse, int defuseTicks, float w, float h
    ) {
        return new OrdnanceSpec(
                id, faction, OrdnanceKind.PRESSURE_MINE, tier, PlacementSurface.FLOOR_ONLY, 4, armDelay,
                blastRadius, overpressure, shrapnelCount, shrapnelDmg, false, shockMult,
                0.0f, 0.0f, 0.0f, triggerRange, 0.0f, triggerFuse, 0, false,
                defuseTicks, w, h, false, false, 0
        );
    }

    private static OrdnanceSpec bouncingMine(
            String id, Faction faction, HelmetModuleSpec.GearTier tier, int stack,
            float blastRadius, float overpressure, int shrapnelCount, float shrapnelDmg, float shockMult,
            float triggerRange, float bounceHeight, int triggerFuse, int defuseTicks, float w, float h
    ) {
        return new OrdnanceSpec(
                id, faction, OrdnanceKind.BOUNCING_MINE, tier, PlacementSurface.FLOOR_ONLY, stack, 35,
                blastRadius, overpressure, shrapnelCount, shrapnelDmg, false, shockMult,
                0.0f, 0.0f, 0.0f, triggerRange, bounceHeight, triggerFuse, 0, false,
                defuseTicks, w, h, false, false, 0
        );
    }

    private static OrdnanceSpec breachCharge(
            String id, Faction faction, HelmetModuleSpec.GearTier tier,
            float interiorRange, float overpressure, float shockMult,
            int breachPowerTier, boolean breachFlash, int defuseTicks, float w, float h
    ) {
        return new OrdnanceSpec(
                id, faction, OrdnanceKind.BREACH_CHARGE, tier, PlacementSurface.WALL_OR_DOOR, 3, 15,
                interiorRange, overpressure, 0, 0.0f, true, shockMult,
                0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0, breachPowerTier, breachFlash,
                defuseTicks, w, h, false, false, 0
        );
    }

    public static List<OrdnanceSpec> all() {
        return ALL;
    }

    @Nullable
    public static OrdnanceSpec byId(@Nullable String id) {
        if (id == null || id.isEmpty()) {
            return null;
        }
        return BY_ID.get(id.toLowerCase(Locale.ROOT));
    }

    public static List<OrdnanceSpec> byFaction(Faction faction) {
        return BY_FACTION.getOrDefault(faction, List.of());
    }

    public static List<OrdnanceSpec> byKind(OrdnanceKind kind) {
        return BY_KIND.getOrDefault(kind, List.of());
    }

    @Nullable
    public static OrdnanceSpec of(@Nullable ItemStack stack) {
        if (stack != null && stack.getItem() instanceof OrdnanceItem item) {
            return item.getSpec();
        }
        return null;
    }

    public boolean isRemoteDetonatable() {
        return kind == OrdnanceKind.REMOTE_C4 || kind == OrdnanceKind.CLAYMORE || kind == OrdnanceKind.BREACH_CHARGE;
    }

    public boolean isDirectional() {
        return coneHalfAngleDeg > 0.0f && coneRange > 0.0f;
    }

    public String translationKey() {
        return "item.tacz_bnb." + id;
    }
}
