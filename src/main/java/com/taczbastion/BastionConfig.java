package com.taczbastion;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;

/**
 * Configuration for TACZ: Bastion & Ordnance.
 */
@Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public class BastionConfig {
    public enum HelmetOverlayMode {
        MASK,
        HIDE,
        NONE
    }

    public enum TaskLightVolumetricQuality {
        AUTO(-1),
        ULTRA(48),
        HIGH(28),
        MEDIUM(14),
        LOW(8),
        OFF(0);

        private final int steps;

        TaskLightVolumetricQuality(int steps) {
            this.steps = steps;
        }

        public int getSteps() {
            return this.steps;
        }
    }

    public enum BlastDestructionMode {
        TACTICAL,
        FULL,
        NONE
    }

    public enum GrenadeStackMode {
        HARDCORE_1,
        TACTICAL_3_6,
        RELAXED_6_12
    }

    private static final ForgeConfigSpec.Builder COMMON_BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec.BooleanValue ALLOW_MODULES_ON_BROKEN_HELMET = COMMON_BUILDER
            .comment("Allow helmet tactical modules (NVG, goggles, task lights, IR strobe, ComTac headset) to remain toggleable and functional even when the helmet is broken (0 durability). Default false.")
            .define("allowModulesOnBrokenHelmet", false);
    public static final ForgeConfigSpec.EnumValue<BlastDestructionMode> BLAST_DESTRUCTION_MODE = COMMON_BUILDER
            .comment("Block destruction behavior for tactical grenades and throwables: TACTICAL (break glass/leaves/soft cover and allow incendiary fire spread, no blast craters), FULL (craters and enhanced fire spread), NONE (zero block changes or fire placement). Default TACTICAL.")
            .defineEnum("blastDestructionMode", BlastDestructionMode.TACTICAL);
    public static final ForgeConfigSpec.BooleanValue ORDNANCE_TERRAIN_DESTRUCTION = COMMON_BUILDER
            .comment("Allow emplaced demolition ordnance (C4, satchels, breach charges, mines) to perform tiered realistic terrain/wall destruction even in TACTICAL mode (still completely disabled when blastDestructionMode = NONE). Default true.")
            .define("ordnanceTerrainDestruction", true);

    // ---- Explosives, Overpressure, Shrapnel & Airburst ----
    static {
        COMMON_BUILDER.comment("Explosive blast radius, shrapnel, airburst lethality, knockback and armor wear multipliers")
                .push("blast_explosive");
    }
    public static final ForgeConfigSpec.DoubleValue EXPLOSIVE_RADIUS_SCALE = COMMON_BUILDER
            .comment("Global multiplier for explosive grenade blast & lethal radii (frag, offensive, thermobaric, WP burst). Default 1.0.")
            .defineInRange("explosiveRadiusScale", 1.0, 0.2, 4.0);
    public static final ForgeConfigSpec.DoubleValue EXPLOSIVE_DAMAGE_SCALE = COMMON_BUILDER
            .comment("Global multiplier for grenade overpressure & shrapnel damage. Default 1.0.")
            .defineInRange("explosiveDamageScale", 1.0, 0.0, 5.0);
    public static final ForgeConfigSpec.DoubleValue EXPLOSIVE_SHRAPNEL_COUNT_SCALE = COMMON_BUILDER
            .comment("Global multiplier for grenade shrapnel fragment count & hit density. Default 1.0.")
            .defineInRange("explosiveShrapnelCountScale", 1.0, 0.0, 3.0);
    public static final ForgeConfigSpec.BooleanValue AIRBURST_ENABLED = COMMON_BUILDER
            .comment("Enable realistic airburst mechanics (elevated detonations rain high-density shrapnel downward with ground-reflection Mach-stem bonus). Default true.")
            .define("airburstEnabled", true);
    public static final ForgeConfigSpec.DoubleValue AIRBURST_DAMAGE_BONUS = COMMON_BUILDER
            .comment("Golden airburst band (1.5~6.5m above ground) shrapnel hit multiplier. Default 1.38.")
            .defineInRange("airburstDamageBonus", 1.38, 1.0, 3.0);
    public static final ForgeConfigSpec.DoubleValue AIRBURST_MAX_VERTICAL_DROP_SCALE = COMMON_BUILDER
            .comment("Downward airburst shrapnel cone reach multiplier relative to blastRadius. Default 2.15.")
            .defineInRange("airburstMaxVerticalDropScale", 2.15, 1.0, 4.0);
    public static final ForgeConfigSpec.DoubleValue EXPLOSIVE_KNOCKBACK_SCALE = COMMON_BUILDER
            .comment("Global multiplier for explosive shockwave radial knockback. Default 1.0 (0.0 disables push).")
            .defineInRange("explosiveKnockbackScale", 1.0, 0.0, 3.0);
    public static final ForgeConfigSpec.BooleanValue SHOCKWAVE_AFFECTS_ENTITIES = COMMON_BUILDER
            .comment("Allow explosive shockwaves to physically launch/deflect nearby non-living entities (other grenades, dropped items without destroying them, projectiles, boats, minecarts, primed TNT). Default true.")
            .define("shockwaveAffectsEntities", true);
    public static final ForgeConfigSpec.BooleanValue GRENADE_SYMPATHETIC_DETONATION = COMMON_BUILDER
            .comment("Allow point-blank clear-LOS explosions (< 1.25m) to trigger short-delay sympathetic detonation on explosive/WP grenades (and shatter glass Molotovs within 2.4m); further grenades are purely blasted away. Default true.")
            .define("grenadeSympatheticDetonation", true);
    public static final ForgeConfigSpec.DoubleValue EXPLOSIVE_ARMOR_WEAR_SCALE = COMMON_BUILDER
            .comment("Global multiplier for helmet/plate/liner durability wear caused by grenade blasts. Default 1.0 (0.0 disables wear).")
            .defineInRange("explosiveArmorWearScale", 1.0, 0.0, 3.0);
    static {
        COMMON_BUILDER.pop();
        COMMON_BUILDER.comment("Flashbang & multi-bang effective radius, blind duration, bounce & occluded tinnitus settings")
                .push("blast_flashbang");
    }

    // ---- Flashbang & Stun ----
    public static final ForgeConfigSpec.DoubleValue FLASHBANG_RADIUS_SCALE = COMMON_BUILDER
            .comment("Global multiplier for flashbang effective range. Default 1.0.")
            .defineInRange("flashbangRadiusScale", 1.0, 0.1, 4.0);
    public static final ForgeConfigSpec.DoubleValue FLASHBANG_DURATION_SCALE = COMMON_BUILDER
            .comment("Global multiplier for flashbang blinding & stun duration. Default 1.0.")
            .defineInRange("flashbangDurationScale", 1.0, 0.1, 4.0);
    public static final ForgeConfigSpec.DoubleValue FLASHBANG_INTENSITY_SCALE = COMMON_BUILDER
            .comment("Global multiplier for flashbang blind intensity & mob stun strength. Default 1.0 (0.0 disables blinding).")
            .defineInRange("flashbangIntensityScale", 1.0, 0.0, 2.0);
    public static final ForgeConfigSpec.BooleanValue FLASHBANG_INDIRECT_BOUNCE = COMMON_BUILDER
            .comment("Allow flashbang light to bounce around low walls, doorframes and corners. Default true.")
            .define("flashbangIndirectBounce", true);
    public static final ForgeConfigSpec.DoubleValue FLASHBANG_WALL_TINNITUS_RANGE = COMMON_BUILDER
            .comment("Maximum range in blocks for flashbang concussive ear-ringing & shake through solid sealed walls. Default 18.0 (0.0 disables).")
            .defineInRange("flashbangWallTinnitusRange", 18.0, 0.0, 48.0);
    static {
        COMMON_BUILDER.pop();
        COMMON_BUILDER.comment("Smoke canister, IR smoke & CS tear gas radius, duration and mechanics")
                .push("blast_smoke");
    }

    // ---- Smoke & Tear Gas ----
    public static final ForgeConfigSpec.DoubleValue SMOKE_RADIUS_SCALE = COMMON_BUILDER
            .comment("Global multiplier for smoke, IR aerosol, white phosphorus cloud & tear gas radius. Default 1.0.")
            .defineInRange("smokeRadiusScale", 1.0, 0.2, 3.5);
    public static final ForgeConfigSpec.DoubleValue SMOKE_DURATION_SCALE = COMMON_BUILDER
            .comment("Global multiplier for smoke & tear gas cloud duration. Default 1.0.")
            .defineInRange("smokeDurationScale", 1.0, 0.1, 5.0);
    public static final ForgeConfigSpec.BooleanValue SMOKE_EXTINGUISH_FIRE = COMMON_BUILDER
            .comment("Allow non-WP non-tear tactical smoke clouds to smother ordinary oil/Molotov fires (never extinguishes thermite/WP). Default true.")
            .define("smokeExtinguishFire", true);
    public static final ForgeConfigSpec.BooleanValue SHOCKWAVE_DISPERSES_SMOKE = COMMON_BUILDER
            .comment("Allow explosive, thermobaric and WP shockwaves to temporarily blow open a clear gap in nearby tactical smoke clouds (CS2-style blast clearing). Default true.")
            .define("shockwaveDispersesSmoke", true);
    public static final ForgeConfigSpec.DoubleValue TEAR_GAS_DAMAGE_SCALE = COMMON_BUILDER
            .comment("Global multiplier for CS tear gas choke damage. Default 1.0 (0.0 disables HP damage, keeps cough/slow).")
            .defineInRange("tearGasDamageScale", 1.0, 0.0, 4.0);
    static {
        COMMON_BUILDER.pop();
        COMMON_BUILDER.comment("Incendiary, Molotov, thermite & white phosphorus pool radius, duration, burn damage & armor melt")
                .push("blast_incendiary");
    }

    // ---- Incendiary / Thermite / WP ----
    public static final ForgeConfigSpec.DoubleValue FIRE_RADIUS_SCALE = COMMON_BUILDER
            .comment("Global multiplier for Molotov, incendiary, thermite & WP fire pool radius. Default 1.0.")
            .defineInRange("fireRadiusScale", 1.0, 0.2, 3.5);
    public static final ForgeConfigSpec.DoubleValue FIRE_DURATION_SCALE = COMMON_BUILDER
            .comment("Global multiplier for incendiary, thermite & WP pool duration. Default 1.0.")
            .defineInRange("fireDurationScale", 1.0, 0.1, 5.0);
    public static final ForgeConfigSpec.DoubleValue FIRE_DAMAGE_SCALE = COMMON_BUILDER
            .comment("Global multiplier for direct fire & thermite burn damage per tick. Default 1.0.")
            .defineInRange("fireDamageScale", 1.0, 0.0, 4.0);
    public static final ForgeConfigSpec.DoubleValue FIRE_ARMOR_MELT_SCALE = COMMON_BUILDER
            .comment("Global multiplier for thermite/WP/fire soft armor liner melting wear. Default 1.0.")
            .defineInRange("fireArmorMeltScale", 1.0, 0.0, 3.0);
    static {
        COMMON_BUILDER.pop();
        COMMON_BUILDER.comment("General grenade fuse timing, throw speed and concussion tinnitus")
                .push("blast_general");
    }

    // ---- General Fuse, Throw & Concussion ----
    public static final ForgeConfigSpec.DoubleValue GRENADE_FUSE_TIME_SCALE = COMMON_BUILDER
            .comment("Global multiplier for grenade timed fuse duration. Default 1.0.")
            .defineInRange("grenadeFuseTimeScale", 1.0, 0.25, 3.0);
    public static final ForgeConfigSpec.DoubleValue GRENADE_THROW_VELOCITY_SCALE = COMMON_BUILDER
            .comment("Global multiplier for grenade overhand/underhand throw velocity. Default 1.0.")
            .defineInRange("grenadeThrowVelocityScale", 1.0, 0.4, 2.5);
    public static final ForgeConfigSpec.DoubleValue GRENADE_EXPLOSION_TINNITUS_SCALE = COMMON_BUILDER
            .comment("Global multiplier for explosion shockwave ear-ringing concussion intensity. Default 1.0 (0.0 disables).")
            .defineInRange("grenadeExplosionTinnitusScale", 1.0, 0.0, 2.0);
    public static final ForgeConfigSpec.EnumValue<GrenadeStackMode> GRENADE_STACK_MODE = COMMON_BUILDER
            .comment("Personal inventory stack limit mode for grenades: HARDCORE_1 (all 1 per slot), TACTICAL_3_6 (6 standard / 3 heavy-special, default), RELAXED_6_12 (12 standard / 6 heavy-special).")
            .defineEnum("grenadeStackMode", GrenadeStackMode.TACTICAL_3_6);
    public static final ForgeConfigSpec.IntValue FAST_POUCH_GRENADE_LIMIT = COMMON_BUILDER
            .comment("Maximum grenades per chest-rig utility or plate-carrier front chest fast-draw pouch slot (0 disables fast-pouch cap). Default 2.")
            .defineInRange("fastPouchGrenadeLimit", 2, 0, 16);
    public static final ForgeConfigSpec.IntValue ORDNANCE_CRATE_SLOT_LIMIT = COMMON_BUILDER
            .comment("Maximum grenades per bulk slot inside Iron/Diamond Ordnance Supply Crates. Default 16.")
            .defineInRange("ordnanceCrateSlotLimit", 16, 4, 64);
    static {
        COMMON_BUILDER.pop();
        COMMON_BUILDER.comment("Survival structure chest loot injection settings")
                .push("survival_loot");
    }

    // ---- Survival Loot Injection ----
    public static final ForgeConfigSpec.BooleanValue LOOT_INJECTION_ENABLED = COMMON_BUILDER
            .comment("Enable GlobalLootModifier injection of tactical armor, plates, modules, throwables and ordnance into vanilla structure chests. Default true.")
            .define("lootInjectionEnabled", true);
    public static final ForgeConfigSpec.DoubleValue LOOT_INJECTION_CHANCE_SCALE = COMMON_BUILDER
            .comment("Global multiplier for tactical loot chest spawn chances (0.0 disables, 1.0 default, up to 3.0x).")
            .defineInRange("lootInjectionChanceScale", 1.0, 0.0, 3.0);
    static {
        COMMON_BUILDER.pop();
    }

    public static final ForgeConfigSpec SPEC = COMMON_BUILDER.build();

    private static final ForgeConfigSpec.Builder CLIENT_BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec.EnumValue<HelmetOverlayMode> HELMET_OVERLAY_MODE = CLIENT_BUILDER
            .comment("How to handle the player skin's outer hat layer when wearing a visible tactical helmet: MASK (keep front bangs, hide helmet-covered top/back), HIDE (hide entire hat), NONE (keep unchanged).")
            .defineEnum("helmetSkinOverlayMode", HelmetOverlayMode.MASK);
    public static final ForgeConfigSpec.BooleanValue HIDE_JACKET_WITH_ARMOR = CLIENT_BUILDER
            .comment("Automatically hide the player skin's outer jacket (and sleeves when shoulder armor is attached) while wearing visible body armor or a chest rig.")
            .define("hideSkinJacketWithArmor", true);
    public static final ForgeConfigSpec.BooleanValue NVG_IN_THIRD_PERSON = CLIENT_BUILDER
            .comment("Whether helmet NVG optics (light amplification and HUD overlay) also remain active in third-person camera views. Default false (first-person only).")
            .define("nvgInThirdPerson", false);
    public static final ForgeConfigSpec.BooleanValue MONOCULAR_REALISTIC_VIEW = CLIENT_BUILDER
            .comment("Monocular NVG (AN/PVS-14) view mode: false = classic centered circular vignette, true = realistic binocular fusion with translucent peripheral awareness.")
            .define("monocularRealisticView", true);
    public static final ForgeConfigSpec.BooleanValue REALISTIC_VISOR_OVERLAY = CLIENT_BUILDER
            .comment("Enable realistic first-person viewport restrictions for armored visors (wide titanium slit for Altyn/K6-3, narrow steel slit for Maska-1Sch). Disable to use light edge shading only.")
            .define("realisticVisorOverlay", true);
    public static final ForgeConfigSpec.EnumValue<TaskLightVolumetricQuality> TASK_LIGHT_VOLUMETRIC_QUALITY = CLIENT_BUILDER
            .comment("3D volumetric light-cone sampling quality for helmet task lights: AUTO (detect GPU tier), ULTRA (48 steps), HIGH (28 steps), MEDIUM (14 steps), LOW (8 steps), OFF (disable air cone, keep surface spotlight).")
            .defineEnum("taskLightVolumetricQuality", TaskLightVolumetricQuality.AUTO);
    public static final ForgeConfigSpec.IntValue NVG_FLIP_SPEED_BASE_MS = CLIENT_BUILDER
            .comment("NVG flip-down/up animation duration in milliseconds without an active counterweight battery pack. Default 820.")
            .defineInRange("nvgFlipDurationBaseMs", 820, 250, 2000);
    public static final ForgeConfigSpec.IntValue NVG_FLIP_SPEED_AUX_MS = CLIENT_BUILDER
            .comment("NVG flip-down/up animation duration in milliseconds when boosted by an active counterweight battery pack. Default 560.")
            .defineInRange("nvgFlipDurationAuxMs", 560, 200, 1500);
    public static final ForgeConfigSpec.BooleanValue FLASHBANG_DARK_MODE = CLIENT_BUILDER
            .comment("Use an eye-friendly dark slate-black fade instead of bright whiteout when blinded by flashbangs. Default false.")
            .define("flashbangDarkMode", false);
    public static final ForgeConfigSpec.DoubleValue TINNITUS_VOLUME_SCALE = CLIENT_BUILDER
            .comment("Volume scale for blast and flashbang ear-ringing tinnitus audio (0.0 disables audio, 1.0 full volume). Default 0.85.")
            .defineInRange("tinnitusVolumeScale", 0.85, 0.0, 1.0);
    public static final ForgeConfigSpec.BooleanValue IMMERSIVE_WORKBENCH_CAMERA = CLIENT_BUILDER
            .comment("Enable immersive diegetic workbench mode (smooth focus camera, real tabletop 3D preview and tilted right holographic panel). Disable to use the classic centered flat panel. Default true.")
            .define("immersiveWorkbenchCamera", true);
    public static final ForgeConfigSpec.BooleanValue IMMERSIVE_HELMET_INSPECT = CLIENT_BUILDER
            .comment("Enable cinematic first-person in-hand helmet inspection and diegetic anchor refit when right-clicking a held helmet. Disable to use the classic centered refit panel. Default true.")
            .define("immersiveHelmetInspect", true);
    public static final ForgeConfigSpec.BooleanValue IMMERSIVE_ARMOR_INSPECT = CLIENT_BUILDER
            .comment("Enable cinematic first-person in-hand plate carrier and chest rig inspection with micro-drawer refit when right-clicking held armor. Disable to use classic centered panels. Default true.")
            .define("immersiveArmorInspect", true);
    public static final ForgeConfigSpec CLIENT_SPEC = CLIENT_BUILDER.build();

    @SubscribeEvent
    static void onLoad(final ModConfigEvent event) {
        // ForgeConfigSpec values are read directly via .get() after load/reload.
    }

    private static float safeFloat(ForgeConfigSpec.DoubleValue val, float fallback) {
        return SPEC.isLoaded() ? val.get().floatValue() : fallback;
    }

    private static boolean safeBool(ForgeConfigSpec.BooleanValue val, boolean fallback) {
        return SPEC.isLoaded() ? val.get() : fallback;
    }

    private static int safeInt(ForgeConfigSpec.IntValue val, int fallback) {
        return SPEC.isLoaded() ? val.get() : fallback;
    }

    private static <T extends Enum<T>> T safeEnum(ForgeConfigSpec.EnumValue<T> val, T fallback) {
        return SPEC.isLoaded() ? val.get() : fallback;
    }

    public static boolean isAllowModulesOnBrokenHelmet() {
        return safeBool(ALLOW_MODULES_ON_BROKEN_HELMET, false);
    }

    public static float getExplosiveRadiusScale() {
        return safeFloat(EXPLOSIVE_RADIUS_SCALE, 1.0f);
    }

    public static float getExplosiveDamageScale() {
        return safeFloat(EXPLOSIVE_DAMAGE_SCALE, 1.0f);
    }

    public static float getExplosiveShrapnelCountScale() {
        return safeFloat(EXPLOSIVE_SHRAPNEL_COUNT_SCALE, 1.0f);
    }

    public static boolean isAirburstEnabled() {
        return safeBool(AIRBURST_ENABLED, true);
    }

    public static float getAirburstDamageBonus() {
        return safeFloat(AIRBURST_DAMAGE_BONUS, 1.38f);
    }

    public static float getAirburstMaxVerticalDropScale() {
        return safeFloat(AIRBURST_MAX_VERTICAL_DROP_SCALE, 2.15f);
    }

    public static float getExplosiveKnockbackScale() {
        return safeFloat(EXPLOSIVE_KNOCKBACK_SCALE, 1.0f);
    }

    public static boolean isShockwaveAffectsEntities() {
        return safeBool(SHOCKWAVE_AFFECTS_ENTITIES, true);
    }

    public static boolean isGrenadeSympatheticDetonation() {
        return safeBool(GRENADE_SYMPATHETIC_DETONATION, true);
    }

    public static float getExplosiveArmorWearScale() {
        return safeFloat(EXPLOSIVE_ARMOR_WEAR_SCALE, 1.0f);
    }

    public static boolean isOrdnanceTerrainDestructionEnabled() {
        return safeBool(ORDNANCE_TERRAIN_DESTRUCTION, true);
    }

    public static float getFlashbangRadiusScale() {
        return safeFloat(FLASHBANG_RADIUS_SCALE, 1.0f);
    }

    public static float getFlashbangDurationScale() {
        return safeFloat(FLASHBANG_DURATION_SCALE, 1.0f);
    }

    public static float getFlashbangIntensityScale() {
        return safeFloat(FLASHBANG_INTENSITY_SCALE, 1.0f);
    }

    public static boolean isFlashbangIndirectBounce() {
        return safeBool(FLASHBANG_INDIRECT_BOUNCE, true);
    }

    public static float getFlashbangWallTinnitusRange() {
        return safeFloat(FLASHBANG_WALL_TINNITUS_RANGE, 18.0f);
    }

    public static float getSmokeRadiusScale() {
        return safeFloat(SMOKE_RADIUS_SCALE, 1.0f);
    }

    public static float getSmokeDurationScale() {
        return safeFloat(SMOKE_DURATION_SCALE, 1.0f);
    }

    public static boolean isSmokeExtinguishFire() {
        return safeBool(SMOKE_EXTINGUISH_FIRE, true);
    }

    public static boolean isShockwaveDispersesSmoke() {
        return safeBool(SHOCKWAVE_DISPERSES_SMOKE, true);
    }

    public static float getTearGasDamageScale() {
        return safeFloat(TEAR_GAS_DAMAGE_SCALE, 1.0f);
    }

    public static float getFireRadiusScale() {
        return safeFloat(FIRE_RADIUS_SCALE, 1.0f);
    }

    public static float getFireDurationScale() {
        return safeFloat(FIRE_DURATION_SCALE, 1.0f);
    }

    public static float getFireDamageScale() {
        return safeFloat(FIRE_DAMAGE_SCALE, 1.0f);
    }

    public static float getFireArmorMeltScale() {
        return safeFloat(FIRE_ARMOR_MELT_SCALE, 1.0f);
    }

    public static float getGrenadeFuseTimeScale() {
        return safeFloat(GRENADE_FUSE_TIME_SCALE, 1.0f);
    }

    public static float getGrenadeThrowVelocityScale() {
        return safeFloat(GRENADE_THROW_VELOCITY_SCALE, 1.0f);
    }

    public static float getGrenadeExplosionTinnitusScale() {
        return safeFloat(GRENADE_EXPLOSION_TINNITUS_SCALE, 1.0f);
    }

    public static GrenadeStackMode getGrenadeStackMode() {
        return safeEnum(GRENADE_STACK_MODE, GrenadeStackMode.TACTICAL_3_6);
    }

    public static int getFastPouchGrenadeLimit() {
        return safeInt(FAST_POUCH_GRENADE_LIMIT, 2);
    }

    public static int getOrdnanceCrateSlotLimit() {
        return safeInt(ORDNANCE_CRATE_SLOT_LIMIT, 16);
    }

    public static boolean isLootInjectionEnabled() {
        return safeBool(LOOT_INJECTION_ENABLED, true);
    }

    public static float getLootInjectionChanceScale() {
        return safeFloat(LOOT_INJECTION_CHANCE_SCALE, 1.0f);
    }

    public static boolean isImmersiveWorkbenchCamera() {
        return CLIENT_SPEC.isLoaded() ? IMMERSIVE_WORKBENCH_CAMERA.get() : true;
    }

    public static void setImmersiveWorkbenchCamera(boolean enabled) {
        if (CLIENT_SPEC.isLoaded()) {
            IMMERSIVE_WORKBENCH_CAMERA.set(enabled);
            CLIENT_SPEC.save();
        }
    }

    public static boolean isImmersiveHelmetInspect() {
        return CLIENT_SPEC.isLoaded() ? IMMERSIVE_HELMET_INSPECT.get() : true;
    }

    public static void setImmersiveHelmetInspect(boolean enabled) {
        if (CLIENT_SPEC.isLoaded()) {
            IMMERSIVE_HELMET_INSPECT.set(enabled);
            CLIENT_SPEC.save();
        }
    }

    public static boolean isImmersiveArmorInspect() {
        return CLIENT_SPEC.isLoaded() ? IMMERSIVE_ARMOR_INSPECT.get() : true;
    }

    public static void setImmersiveArmorInspect(boolean enabled) {
        if (CLIENT_SPEC.isLoaded()) {
            IMMERSIVE_ARMOR_INSPECT.set(enabled);
            CLIENT_SPEC.save();
        }
    }
}
