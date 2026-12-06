package com.taczbastion.blast;

import com.taczbastion.BastionConfig;
import com.taczbastion.combat.BlastDamageHandler;
import com.taczbastion.item.HelmetModuleSpec;
import com.taczbastion.item.HelmetStorage;
import com.taczbastion.item.TacticalHelmetItem;
import com.taczbastion.util.ArmorSlotHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MilkBucketItem;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 战术烟幕催泪瓦斯与特种毒气处理器（纯服务端安全，无任何客户端类依赖）：
 * - 统一管理 CS 催泪、重型神经毒素、失能气雾、速爆窒息与强酸腐蚀气雾效果；
 * - 跟踪脱离烟区后的肺部残留毒性、静默神经迟滞、防毒面具/风镜/面罩减免及牛奶/流水洗消。
 */
final class SmokeGasHazardHandler {
    // 隐蔽气雾静默神经迟滞减速（不发原版药水图标与粒子，前缀 tacz_bnb: 自动被 ClientForgeEvents 抵消畸变 FOV）
    private static final UUID GAS_LETHARGY_UUID = UUID.fromString("b4d91a30-7c28-4f6b-91e4-2c6a8d3f9102");
    private static final String GAS_LETHARGY_NAME = "tacz_bnb:gas_lethargy";
    private static final Map<UUID, Long> GAS_SLOW_EXPIRY_TICK = new ConcurrentHashMap<>();

    // 服务端肺部吸入残留毒性状态（脱离烟区后 6~14 秒持续损伤与致呕，支持牛奶中和/流水加速洗消）
    private static final Map<UUID, InhaledGasState> INHALED_GAS_STATES = new ConcurrentHashMap<>();

    private static int gasCleanupTicker = 0;

    private static final class InhaledGasState {
        GrenadeSpec.GasProfile profile = GrenadeSpec.GasProfile.NONE;
        float residualSec = 0.0F;
        float intensity = 0.0F;
        int damageTimerTicks = 28;
        int retchTimerTicks = 32;
        int syncTimerTicks = 0;
        long lastCloudTouchTick = 0L;
        long lastTouchWallMs = System.currentTimeMillis();
        @Nullable
        UUID attackerUuid;
        boolean waterNotified = false;
    }

    private SmokeGasHazardHandler() {
    }

    static int gasPriority(GrenadeSpec.GasProfile profile) {
        return switch (profile) {
            case CHOKE_BURST -> 5;
            case CORROSIVE_MIST -> 4;
            case TOXIN_HEAVY -> 3;
            case RIOT_DISORIENT -> 2;
            case CS_TEAR -> 1;
            case NONE -> 0;
        };
    }

    static int getChokeIntervalTicks(GrenadeSpec.GasProfile profile) {
        return profile == GrenadeSpec.GasProfile.CHOKE_BURST ? 20
                : (profile == GrenadeSpec.GasProfile.TOXIN_HEAVY ? 24 : 28);
    }

    static float computeCombinedEyeProtection(float gogglesProt, float visorProt) {
        if (gogglesProt > 0.0F && visorProt > 0.0F) {
            return Math.min(0.95F, Math.max(gogglesProt, visorProt) + 0.10F);
        }
        return Math.max(gogglesProt, visorProt);
    }

    static float computeInhaledResidualSec(
            GrenadeSpec.GasProfile profile,
            float eyeProt,
            float currentResidualSec,
            boolean firstBreath
    ) {
        float baseMinSec = switch (profile) {
            case TOXIN_HEAVY, RIOT_DISORIENT -> 6.5F;
            case CHOKE_BURST -> 6.0F;
            case CORROSIVE_MIST -> 5.5F;
            case CS_TEAR -> (eyeProt >= 0.62F ? 2.5F : 5.0F);
            case NONE -> 0.0F;
        };
        float capSec = (profile == GrenadeSpec.GasProfile.CS_TEAR && eyeProt >= 0.62F) ? 5.0F : 14.0F;
        return Math.min(capSec, Math.max(baseMinSec, currentResidualSec + (firstBreath ? 0.0F : 1.15F)));
    }

    static float computeResidualDecayMultiplier(GrenadeSpec.GasProfile profile, boolean inWater, boolean hasMask) {
        float decayMult = 1.0F;
        if (inWater) {
            decayMult *= (profile == GrenadeSpec.GasProfile.CORROSIVE_MIST
                    || profile == GrenadeSpec.GasProfile.CS_TEAR) ? 3.0F : 2.2F;
        }
        if (hasMask) {
            decayMult *= 1.65F;
        }
        return decayMult;
    }

    static float computeNonLethalGasDamage(float rawDamage, float currentHp) {
        if (currentHp <= 2.0F || rawDamage <= 0.0F) {
            return 0.0F;
        }
        return Math.min(rawDamage, currentHp - 2.0F);
    }

    static double quantizeSlowAmount(double slowAmount) {
        return Math.round(slowAmount * 40.0D) / 40.0D;
    }

    static void clearServerState() {
        GAS_SLOW_EXPIRY_TICK.clear();
        INHALED_GAS_STATES.clear();
    }

    static void tickCloudGasEffects(TacticalSmokeCloudEntity cloud, float radius, Vec3 center, double rSq) {
        // 3) 硬核战术气雾体系：区分 CS 催泪 / 重型毒素 / 失能气雾 / 速爆窒息 / 强酸腐蚀气雾，佩戴战术防毒面具免疫呼吸与眼部负面
        GrenadeSpec.GasProfile gasProfile = cloud.getGasProfile();
        if (!cloud.isTearGas() && !gasProfile.isHazard()) {
            return;
        }
        AABB gasBox = new AABB(center, center).inflate(radius);
        LivingEntity owner = cloud.getOwner();
        for (LivingEntity living : cloud.level().getEntitiesOfClass(LivingEntity.class, gasBox, Entity::isAlive)) {
            if (living instanceof Player p && (p.isCreative() || p.isSpectator())) {
                continue;
            }
            if (living.getEyePosition().distanceToSqr(center) > rSq
                    && living.position().distanceToSqr(center) > rSq) {
                continue;
            }
            if (cloud.getLocalBreachRetention(living.getEyePosition(), 0.0F) < 0.35F) {
                continue;
            }
            if (HelmetStorage.hasActiveGasMask(living)) {
                continue;
            }
            float eyeProt = getServerTearGasProtection(living);
            accumulateGasInhalation(living, gasProfile, owner, eyeProt);
            if (living instanceof Player p && gasProfile.usesHiddenDebuff()) {
                // 神经毒素 / 眩晕气雾 / 速效窒息：绝不赋予原版药水图标与粒子，直接施加静默移速迟滞与禁用疾跑
                double slowAmount = switch (gasProfile) {
                    case TOXIN_HEAVY -> -0.24D;
                    case RIOT_DISORIENT -> -0.32D;
                    case CHOKE_BURST -> -0.28D;
                    default -> -0.20D;
                };
                applySilentPlayerLethargy(p, slowAmount, 45);
                continue;
            }
            switch (gasProfile) {
                case CS_TEAR, NONE -> {
                    if (eyeProt >= 0.62F) {
                        living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 36, 0, false, false, true));
                        if (eyeProt < 0.85F && living instanceof Player p) {
                            p.setSprinting(false);
                        }
                        continue;
                    }
                    living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 55, 1, false, true, true));
                    if (living instanceof Player p) {
                        p.setSprinting(false);
                        p.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 100, 0, false, false, true));
                    } else {
                        living.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 50, 0, false, false, true));
                    }
                }
                case TOXIN_HEAVY -> {
                    living.addEffect(new MobEffectInstance(MobEffects.POISON, 65, 0, false, false, false));
                    living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 0, false, false, false));
                }
                case RIOT_DISORIENT -> {
                    living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 1, false, false, false));
                    living.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 70, 1, false, false, false));
                    living.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 70, 1, false, false, false));
                    living.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 55, 0, false, false, false));
                }
                case CHOKE_BURST -> {
                    living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 55, 1, false, false, false));
                    living.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 65, 0, false, false, false));
                }
                case CORROSIVE_MIST -> {
                    living.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 55, 0, false, false, true));
                    living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 45, 0, false, false, true));
                    if (living instanceof Player p) {
                        p.setSprinting(false);
                    }
                }
            }
        }
    }

    static void tickCloudChokeDamage(TacticalSmokeCloudEntity cloud) {
        GrenadeSpec.GasProfile gasProfile = cloud.getGasProfile();
        float tearScale = BastionConfig.getTearGasDamageScale();
        boolean isCorrosive = gasProfile == GrenadeSpec.GasProfile.CORROSIVE_MIST;
        if (tearScale <= 0.001F && !isCorrosive) {
            return;
        }
        float opacity = cloud.getCurrentOpacity();
        if (opacity <= 0.14F) {
            return;
        }
        float radius = cloud.getCurrentRadius();
        Vec3 center = cloud.getCloudCenter();
        double rSq = (double) radius * (double) radius;
        AABB gasBox = new AABB(center, center).inflate(radius);
        LivingEntity owner = cloud.getOwner();

        for (LivingEntity living : cloud.level().getEntitiesOfClass(LivingEntity.class, gasBox, Entity::isAlive)) {
            if (living instanceof Player p && (p.isCreative() || p.isSpectator())) {
                continue;
            }
            if (living.getEyePosition().distanceToSqr(center) > rSq
                    && living.position().distanceToSqr(center) > rSq) {
                continue;
            }
            if (cloud.getLocalBreachRetention(living.getEyePosition(), 0.0F) < 0.35F) {
                continue;
            }
            if (isCorrosive) {
                BlastDamageHandler.corrodeEquippedArmor(
                        living, 2, 1, 1, BastionConfig.getFireArmorMeltScale());
            }
            if (tearScale <= 0.001F || HelmetStorage.hasActiveGasMask(living)) {
                continue;
            }

            float eyeProt = getServerTearGasProtection(living);
            DamageSource chemDamage = BlastDamageTypes.forGasProfile(cloud.level(), gasProfile, owner);
            switch (gasProfile) {
                case CS_TEAR, NONE -> {
                    if (eyeProt >= 0.62F) {
                        continue;
                    }
                    // 每 28 ticks 施加 0.75 点呛咳伤害（受配置倍率调节），强制保留至少 2.0 HP
                    float dmg = computeNonLethalGasDamage(0.75F * tearScale, living.getHealth());
                    if (dmg > 0.05F) {
                        if (owner != null && owner != living) {
                            living.setLastHurtByMob(owner);
                        }
                        BlastDamageTypes.hurtWithoutKnockback(living, chemDamage, dmg);
                    }
                }
                case TOXIN_HEAVY -> {
                    float dmg = 1.45F * tearScale;
                    if (dmg > 0.05F) {
                        if (owner != null && owner != living) {
                            living.setLastHurtByMob(owner);
                        }
                        BlastDamageTypes.hurtWithoutKnockback(living, chemDamage, dmg);
                    }
                }
                case RIOT_DISORIENT -> {
                    float factor = eyeProt >= 0.62F ? 0.75F : 1.0F;
                    float dmg = computeNonLethalGasDamage(0.85F * tearScale * factor, living.getHealth());
                    if (dmg > 0.05F) {
                        if (owner != null && owner != living) {
                            living.setLastHurtByMob(owner);
                        }
                        BlastDamageTypes.hurtWithoutKnockback(living, chemDamage, dmg);
                    }
                }
                case CHOKE_BURST -> {
                    float dmg = 1.75F * tearScale;
                    if (dmg > 0.05F) {
                        if (owner != null && owner != living) {
                            living.setLastHurtByMob(owner);
                        }
                        BlastDamageTypes.hurtWithoutKnockback(living, chemDamage, dmg);
                    }
                }
                case CORROSIVE_MIST -> {
                    float dmg = 0.65F * tearScale;
                    if (dmg > 0.05F) {
                        if (owner != null && owner != living) {
                            living.setLastHurtByMob(owner);
                        }
                        BlastDamageTypes.hurtWithoutKnockback(living, chemDamage, dmg);
                    }
                }
            }
        }
    }

    /**
     * 服务端安全的头盔眼部催泪防护判定（不触碰任何客户端类）。
     */
    static float getServerTearGasProtection(LivingEntity entity) {
        ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(entity);
        if (!(helmet.getItem() instanceof TacticalHelmetItem th)) {
            return 0.0F;
        }
        if (helmet.isDamageableItem() && helmet.getDamageValue() >= helmet.getMaxDamage()) {
            return 0.0F;
        }
        float gogglesProt = (th.supportsRailModules() && HelmetStorage.isGogglesDown(helmet)) ? 0.78F : 0.0F;
        float visorProt = 0.0F;
        if (th.supportsVisor() && HelmetStorage.hasVisor(helmet) && HelmetStorage.isVisorDown(helmet)) {
            ItemStack visorStack = HelmetStorage.getModule(helmet, HelmetStorage.SLOT_VISOR);
            HelmetModuleSpec spec = HelmetModuleSpec.of(visorStack);
            HelmetModuleSpec.VisorCoverage coverage = spec != null
                    ? spec.visorCoverage()
                    : (th.hasBuiltInVisor() ? HelmetModuleSpec.VisorCoverage.FULL_FACE : HelmetModuleSpec.VisorCoverage.NONE);
            if (coverage == HelmetModuleSpec.VisorCoverage.FULL_FACE) {
                visorProt = 0.85F;
            } else if (coverage == HelmetModuleSpec.VisorCoverage.UPPER_EYE) {
                visorProt = 0.65F;
            }
        }
        return computeCombinedEyeProtection(gogglesProt, visorProt);
    }

    static void handlePlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Player p = event.player;
        if (p == null || p.level().isClientSide) {
            return;
        }
        Long expiry = GAS_SLOW_EXPIRY_TICK.get(p.getUUID());
        if (expiry == null) {
            return;
        }
        if (p.level().getGameTime() > expiry
                || !p.isAlive()
                || p.isCreative()
                || p.isSpectator()
                || (HelmetStorage.hasActiveGasMask(p) && !INHALED_GAS_STATES.containsKey(p.getUUID()))) {
            clearSilentPlayerLethargy(p);
        }
    }

    private static void accumulateGasInhalation(
            LivingEntity living,
            GrenadeSpec.GasProfile profile,
            @Nullable LivingEntity owner,
            float eyeProt
    ) {
        if (living == null || living.level().isClientSide || !profile.isHazard()) {
            return;
        }
        if (profile == GrenadeSpec.GasProfile.CS_TEAR && eyeProt >= 0.85F) {
            return;
        }
        long gameTime = living.level().getGameTime();
        boolean firstBreath = !INHALED_GAS_STATES.containsKey(living.getUUID());
        InhaledGasState state = INHALED_GAS_STATES.computeIfAbsent(living.getUUID(), k -> new InhaledGasState());

        if (!state.profile.isHazard() || gasPriority(profile) >= gasPriority(state.profile)) {
            state.profile = profile;
        }
        if (owner != null && owner != living) {
            state.attackerUuid = owner.getUUID();
        }
        state.lastCloudTouchTick = gameTime;
        state.lastTouchWallMs = System.currentTimeMillis();
        state.waterNotified = false;

        float prevRes = state.residualSec;
        state.residualSec = computeInhaledResidualSec(profile, eyeProt, prevRes, firstBreath);
        state.intensity = Mth.clamp(Math.max(state.intensity + 0.18F, state.residualSec / 7.5F), 0.25F, 1.0F);

        if (firstBreath || prevRes < 0.1F) {
            state.damageTimerTicks = 28;
            state.retchTimerTicks = (profile == GrenadeSpec.GasProfile.RIOT_DISORIENT) ? 24 : 36;
        }
        if (living instanceof ServerPlayer sp && state.syncTimerTicks <= 0) {
            BlastNetwork.sendGasExposure(sp, state.profile, state.intensity, state.residualSec, BlastNetwork.GAS_FLAG_IN_CLOUD);
            state.syncTimerTicks = 5;
        }
    }

    static void handleLivingTick(LivingEvent.LivingTickEvent event) {
        if (INHALED_GAS_STATES.isEmpty()) {
            return;
        }
        LivingEntity living = event.getEntity();
        if (living == null || living.level().isClientSide) {
            return;
        }
        InhaledGasState state = INHALED_GAS_STATES.get(living.getUUID());
        if (state == null) {
            return;
        }
        if (!living.isAlive() || (living instanceof Player p && (p.isCreative() || p.isSpectator()))) {
            INHALED_GAS_STATES.remove(living.getUUID());
            if (living instanceof Player p) {
                clearSilentPlayerLethargy(p);
            }
            if (living instanceof ServerPlayer sp) {
                BlastNetwork.sendGasExposure(sp, GrenadeSpec.GasProfile.NONE, 0.0F, 0.0F, (byte) 0);
            }
            return;
        }

        long gameTime = living.level().getGameTime();
        state.lastTouchWallMs = System.currentTimeMillis();
        boolean inCloud = (gameTime - state.lastCloudTouchTick) <= 14L;
        boolean inWater = living.isInWaterRainOrBubble();
        boolean hasMask = HelmetStorage.hasActiveGasMask(living);
        boolean notifyWaterNow = false;

        if (!inCloud || hasMask) {
            if (inWater && !inCloud && !state.waterNotified) {
                state.waterNotified = true;
                notifyWaterNow = true;
                if (state.profile == GrenadeSpec.GasProfile.CORROSIVE_MIST) {
                    living.level().playSound(null, living.getX(), living.getY(), living.getZ(),
                            SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.40F, 1.35F);
                }
                if (living instanceof ServerPlayer sp) {
                    sp.displayClientMessage(Component.translatable("msg.tacz_bnb.gas.water_wash"), true);
                }
            }
            float decayMult = computeResidualDecayMultiplier(state.profile, inWater, hasMask);
            state.residualSec = Math.max(0.0F, state.residualSec - 0.05F * decayMult);
            state.intensity = Mth.clamp(state.residualSec / 7.5F, 0.0F, 1.0F);
        }

        if (state.residualSec <= 0.05F) {
            INHALED_GAS_STATES.remove(living.getUUID());
            if (living instanceof Player p) {
                clearSilentPlayerLethargy(p);
            }
            if (living instanceof ServerPlayer sp) {
                byte clearFlags = inWater ? BlastNetwork.GAS_FLAG_DECONTAMINATED : (byte) 0;
                BlastNetwork.sendGasExposure(sp, GrenadeSpec.GasProfile.NONE, 0.0F, 0.0F, clearFlags);
            }
            return;
        }

        // 1. 脱离气雾后的肺部残留损伤与迟滞（在雾内伤害仍由 tickCloudChokeDamage 统一结算，绝不重复扣血）
        if (!inCloud) {
            if (living instanceof Player p && state.profile.usesHiddenDebuff()) {
                double baseSlow = switch (state.profile) {
                    case TOXIN_HEAVY -> -0.22D;
                    case RIOT_DISORIENT -> -0.30D;
                    case CHOKE_BURST -> -0.26D;
                    default -> -0.18D;
                };
                applySilentPlayerLethargy(p, baseSlow * Mth.clamp(state.intensity, 0.35F, 1.0F), 20);
            }
            if (--state.damageTimerTicks <= 0) {
                state.damageTimerTicks = 30;
                applyResidualGasDamage(living, state, inWater);
            }
        }

        // 2. 雾内与残留期间歇性剧烈干呕/眩晕脉冲（触发第一人称重影狂跳、甩头、轻微消耗饱食度）
        boolean retchPulse = false;
        if (!hasMask && state.intensity > 0.22F && --state.retchTimerTicks <= 0) {
            var rand = living.getRandom();
            state.retchTimerTicks = (state.profile == GrenadeSpec.GasProfile.RIOT_DISORIENT)
                    ? (42 + rand.nextInt(26))
                    : (54 + rand.nextInt(32));
            retchPulse = true;
            if (living instanceof Player p && state.profile == GrenadeSpec.GasProfile.RIOT_DISORIENT) {
                p.causeFoodExhaustion(0.45F);
            }
        }

        if (living instanceof ServerPlayer sp) {
            state.syncTimerTicks--;
            if (retchPulse || notifyWaterNow || state.syncTimerTicks <= 0) {
                byte flags = 0;
                if (retchPulse) flags |= BlastNetwork.GAS_FLAG_RETCH_PULSE;
                if (inCloud && !hasMask) flags |= BlastNetwork.GAS_FLAG_IN_CLOUD;
                BlastNetwork.sendGasExposure(sp, state.profile, state.intensity, state.residualSec, flags);
                state.syncTimerTicks = 5;
            }
        }
    }

    private static void applyResidualGasDamage(LivingEntity living, InhaledGasState state, boolean inWater) {
        float tearScale = BastionConfig.getTearGasDamageScale();
        boolean isCorrosive = state.profile == GrenadeSpec.GasProfile.CORROSIVE_MIST;
        if ((tearScale <= 0.001F && !isCorrosive) || (inWater && (isCorrosive || state.profile == GrenadeSpec.GasProfile.CS_TEAR))) {
            return;
        }
        float scale = Mth.clamp(0.42F + 0.58F * (state.residualSec / 10.0F), 0.40F, 1.0F) * tearScale;
        LivingEntity attacker = null;
        if (state.attackerUuid != null && living.level() instanceof ServerLevel sl) {
            Entity e = sl.getEntity(state.attackerUuid);
            if (e instanceof LivingEntity le) {
                attacker = le;
            }
        }
        DamageSource source = BlastDamageTypes.forGasProfile(living.level(), state.profile, attacker);
        switch (state.profile) {
            case TOXIN_HEAVY -> {
                float dmg = 1.25F * scale;
                if (dmg > 0.05F) {
                    if (attacker != null && attacker != living) {
                        living.setLastHurtByMob(attacker);
                    }
                    BlastDamageTypes.hurtWithoutKnockback(living, source, dmg);
                }
            }
            case CHOKE_BURST -> {
                float dmg = 1.45F * scale;
                if (dmg > 0.05F) {
                    if (attacker != null && attacker != living) {
                        living.setLastHurtByMob(attacker);
                    }
                    BlastDamageTypes.hurtWithoutKnockback(living, source, dmg);
                }
            }
            case RIOT_DISORIENT -> {
                float dmg = computeNonLethalGasDamage(0.75F * scale, living.getHealth());
                if (dmg > 0.05F) {
                    if (attacker != null && attacker != living) {
                        living.setLastHurtByMob(attacker);
                    }
                    BlastDamageTypes.hurtWithoutKnockback(living, source, dmg);
                }
                if (living instanceof Player p) {
                    p.causeFoodExhaustion(0.55F);
                }
            }
            case CORROSIVE_MIST -> {
                if (state.residualSec > 2.5F) {
                    BlastDamageHandler.corrodeEquippedArmor(
                            living, 1, 1, 1, BastionConfig.getFireArmorMeltScale());
                }
                float dmg = 0.60F * scale;
                if (dmg > 0.05F) {
                    if (attacker != null && attacker != living) {
                        living.setLastHurtByMob(attacker);
                    }
                    BlastDamageTypes.hurtWithoutKnockback(living, source, dmg);
                }
            }
            case CS_TEAR -> {
                float eyeProt = getServerTearGasProtection(living);
                if (eyeProt >= 0.62F) {
                    return;
                }
                float dmg = computeNonLethalGasDamage(0.55F * scale, living.getHealth());
                if (dmg > 0.05F) {
                    if (attacker != null && attacker != living) {
                        living.setLastHurtByMob(attacker);
                    }
                    BlastDamageTypes.hurtWithoutKnockback(living, source, dmg);
                }
            }
            case NONE -> {
            }
        }
    }

    static void handleItemUseFinish(LivingEntityUseItemEvent.Finish event) {
        LivingEntity living = event.getEntity();
        if (living == null || living.level().isClientSide) {
            return;
        }
        ItemStack finished = event.getItem();
        if (!(finished.getItem() instanceof MilkBucketItem) && !finished.is(Items.MILK_BUCKET)) {
            return;
        }
        if (INHALED_GAS_STATES.remove(living.getUUID()) != null) {
            if (living instanceof Player p) {
                clearSilentPlayerLethargy(p);
            }
            if (living instanceof ServerPlayer sp) {
                BlastNetwork.sendGasExposure(sp, GrenadeSpec.GasProfile.NONE, 0.0F, 0.0F, BlastNetwork.GAS_FLAG_DECONTAMINATED);
                sp.displayClientMessage(Component.translatable("msg.tacz_bnb.gas.milk_cured"), true);
            }
        }
    }

    private static void applySilentPlayerLethargy(Player player, double slowAmount, int holdTicks) {
        if (player == null || player.level().isClientSide) {
            return;
        }
        player.setSprinting(false);
        GAS_SLOW_EXPIRY_TICK.put(player.getUUID(), player.level().getGameTime() + holdTicks);
        AttributeInstance attr = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (attr == null) {
            return;
        }
        double quantizedSlow = quantizeSlowAmount(slowAmount);
        AttributeModifier existing = attr.getModifier(GAS_LETHARGY_UUID);
        if (existing != null && Math.abs(existing.getAmount() - quantizedSlow) < 1.0E-4D) {
            return;
        }
        if (existing != null) {
            attr.removeModifier(GAS_LETHARGY_UUID);
        }
        attr.addTransientModifier(new AttributeModifier(
                GAS_LETHARGY_UUID, GAS_LETHARGY_NAME, quantizedSlow, AttributeModifier.Operation.MULTIPLY_TOTAL
        ));
    }

    private static void clearSilentPlayerLethargy(Player player) {
        if (player == null) {
            return;
        }
        GAS_SLOW_EXPIRY_TICK.remove(player.getUUID());
        AttributeInstance attr = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (attr != null && attr.getModifier(GAS_LETHARGY_UUID) != null) {
            attr.removeModifier(GAS_LETHARGY_UUID);
        }
    }

    static void handlePlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        Player p = event.getEntity();
        if (p == null) {
            return;
        }
        INHALED_GAS_STATES.remove(p.getUUID());
        clearSilentPlayerLethargy(p);
    }

    static void handleLivingDeath(LivingDeathEvent event) {
        LivingEntity living = event.getEntity();
        if (living == null || living.level().isClientSide) {
            return;
        }
        INHALED_GAS_STATES.remove(living.getUUID());
        if (living instanceof Player p) {
            clearSilentPlayerLethargy(p);
            if (p instanceof ServerPlayer sp) {
                BlastNetwork.sendGasExposure(sp, GrenadeSpec.GasProfile.NONE, 0.0F, 0.0F, (byte) 0);
            }
        }
    }

    static void handleEntityLeaveLevel(EntityLeaveLevelEvent event) {
        if (event.getLevel() == null || event.getLevel().isClientSide()) {
            return;
        }
        if (event.getEntity() instanceof LivingEntity living) {
            INHALED_GAS_STATES.remove(living.getUUID());
            if (living instanceof Player p) {
                clearSilentPlayerLethargy(p);
                if (p instanceof ServerPlayer sp) {
                    BlastNetwork.sendGasExposure(sp, GrenadeSpec.GasProfile.NONE, 0.0F, 0.0F, (byte) 0);
                }
            }
        }
    }

    static void handleServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || (++gasCleanupTicker % 200) != 0) {
            return;
        }
        if (!INHALED_GAS_STATES.isEmpty()) {
            long nowMs = System.currentTimeMillis();
            INHALED_GAS_STATES.entrySet().removeIf(e -> nowMs - e.getValue().lastTouchWallMs > 30_000L);
        }
        if (!GAS_SLOW_EXPIRY_TICK.isEmpty()) {
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            if (server != null) {
                GAS_SLOW_EXPIRY_TICK.keySet().removeIf(uuid -> server.getPlayerList().getPlayer(uuid) == null);
            }
        }
    }
}
