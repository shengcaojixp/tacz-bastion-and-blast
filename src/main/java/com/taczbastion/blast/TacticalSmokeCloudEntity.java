package com.taczbastion.blast;

import com.taczbastion.BastionConfig;
import com.taczbastion.TaczBastionMod;
import com.taczbastion.combat.BlastDamageHandler;
import com.taczbastion.item.HelmetModuleSpec;
import com.taczbastion.item.HelmetStorage;
import com.taczbastion.item.TacticalHelmetItem;
import com.taczbastion.util.ArmorSlotHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MilkBucketItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 战术烟幕 / 多光谱抗红外烟雾 / 白磷高温热升腾烟柱 / CS 催泪瓦斯区域实体：
 * - 同步 DATA_IS_WP（与 blocksThermal 解耦）及 DATA_SPAWN_GAME_TIME（杜绝晚进追踪/重载时双端寿命错位）；
 * - 垂直运动仅由服务端权威计算（冷烟按重力加速度平滑落至最深 192 格地面，M34 白磷烟按热浮力缓升最多 +4.2 格并遇顶棚停止），
 *   客户端通过 lerpTo 做 3-tick 平滑位置插值消除同步抖动；
 * - 非催泪非白磷烟幕在非 NONE 模式下主动扑灭范围内普通燃油火（跳过白磷与铝热高温保护火）；
 * - 监听 LivingChangeTargetEvent 拦截烟幕内与跨烟敌对生物索敌，根治 setTarget(null) 次刻重锁。
 */
@Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class TacticalSmokeCloudEntity extends Entity {
    private static final EntityDataAccessor<Float> DATA_RADIUS =
            SynchedEntityData.defineId(TacticalSmokeCloudEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_DURATION_TICKS =
            SynchedEntityData.defineId(TacticalSmokeCloudEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_COLOR_RGB =
            SynchedEntityData.defineId(TacticalSmokeCloudEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_INSTANT_BURST =
            SynchedEntityData.defineId(TacticalSmokeCloudEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_BLOCKS_THERMAL =
            SynchedEntityData.defineId(TacticalSmokeCloudEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_IS_TEAR_GAS =
            SynchedEntityData.defineId(TacticalSmokeCloudEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Byte> DATA_GAS_PROFILE =
            SynchedEntityData.defineId(TacticalSmokeCloudEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Boolean> DATA_IS_WP =
            SynchedEntityData.defineId(TacticalSmokeCloudEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Long> DATA_SPAWN_GAME_TIME =
            SynchedEntityData.defineId(TacticalSmokeCloudEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Float> DATA_FALL_START_Y =
            SynchedEntityData.defineId(TacticalSmokeCloudEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_TARGET_Y =
            SynchedEntityData.defineId(TacticalSmokeCloudEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Long> DATA_FALL_START_TIME =
            SynchedEntityData.defineId(TacticalSmokeCloudEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Float> DATA_BREACH_X =
            SynchedEntityData.defineId(TacticalSmokeCloudEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_BREACH_Y =
            SynchedEntityData.defineId(TacticalSmokeCloudEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_BREACH_Z =
            SynchedEntityData.defineId(TacticalSmokeCloudEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_BREACH_RADIUS =
            SynchedEntityData.defineId(TacticalSmokeCloudEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Long> DATA_BREACH_START_TIME =
            SynchedEntityData.defineId(TacticalSmokeCloudEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Integer> DATA_BREACH_DURATION_TICKS =
            SynchedEntityData.defineId(TacticalSmokeCloudEntity.class, EntityDataSerializers.INT);

    private static final float MIN_START_RADIUS = 0.6F;
    private static final float EXPAND_TICKS_INSTANT = 7.0F;   // 0.35s explosive snap-expansion
    private static final float EXPAND_TICKS_STANDARD = 44.0F; // 2.2s burning canister bloom
    private static final float FADE_OUT_TICKS = 50.0F;        // 2.5s fade-out

    private static final int MAX_UNDERGROUND_SCAN_DEPTH = 192;
    private static final double FALL_ACCEL = 0.022D;
    private static final double FALL_TERMINAL_VEL = 0.34D;
    private static final double FALL_TERM_TICKS = FALL_TERMINAL_VEL / FALL_ACCEL; // 15.4545t
    private static final double FALL_TERM_DIST = 0.5D * FALL_ACCEL * FALL_TERM_TICKS * FALL_TERM_TICKS; // 2.62727m

    // 客户端与服务端分表追踪，避免单机集成服下同维度 ResourceKey 互相污染
    private static final Map<ResourceKey<Level>, Set<TacticalSmokeCloudEntity>> SERVER_CLOUDS = new ConcurrentHashMap<>();
    private static final Map<ResourceKey<Level>, Set<TacticalSmokeCloudEntity>> CLIENT_CLOUDS = new ConcurrentHashMap<>();

    // 隐蔽气雾静默神经迟滞减速（不发原版药水图标与粒子，前缀 tacz_bnb: 自动被 ClientForgeEvents 抵消畸变 FOV）
    private static final UUID GAS_LETHARGY_UUID = UUID.fromString("b4d91a30-7c28-4f6b-91e4-2c6a8d3f9102");
    private static final String GAS_LETHARGY_NAME = "tacz_bnb:gas_lethargy";
    private static final Map<UUID, Long> GAS_SLOW_EXPIRY_TICK = new ConcurrentHashMap<>();

    // 服务端肺部吸入残留毒性状态（脱离烟区后 6~14 秒持续损伤与致呕，支持牛奶中和/流水加速洗消）
    private static final Map<UUID, InhaledGasState> INHALED_GAS_STATES = new ConcurrentHashMap<>();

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

    private static int gasCleanupTicker = 0;

    private int nextChokeDamageTick = 28;
    private int pendingLegacyAgeTicks = -1;
    private int groundRecheckCooldown = 10;

    @Nullable
    private UUID ownerUuid;
    @Nullable
    private LivingEntity cachedOwner;

    public TacticalSmokeCloudEntity(EntityType<? extends TacticalSmokeCloudEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public static void spawn(Level level, double x, double y, double z, GrenadeSpec spec) {
        spawn(level, x, y, z, spec, null);
    }

    public static void spawn(
            Level level,
            double x,
            double y,
            double z,
            GrenadeSpec spec,
            @Nullable LivingEntity owner
    ) {
        if (level == null || level.isClientSide || spec == null) {
            return;
        }
        TacticalSmokeCloudEntity cloud = new TacticalSmokeCloudEntity(BlastEntities.SMOKE_CLOUD.get(), level);
        cloud.setPos(x, y, z);
        float effRadius = spec.effectiveSmokeRadius();
        float radius = effRadius > 0.5F ? effRadius : 6.8F;
        float effDurSec = spec.effectiveSmokeDurationSec();
        int durationTicks = effDurSec > 0.5F ? Math.round(effDurSec * 20.0F) : 440;
        cloud.setRadius(radius);
        cloud.setDurationTicks(Math.max(80, durationTicks));
        cloud.setColorRgb(spec.smokeColorRgb() & 0xFFFFFF);
        cloud.setInstantBurst(spec.instantSmokeBurst());
        cloud.setBlocksThermal(spec.blocksThermal());
        cloud.setTearGas(spec.isTearGas());
        cloud.setGasProfile(spec.gasProfile());
        boolean wp = spec.category() == GrenadeSpec.Category.WHITE_PHOSPHORUS;
        cloud.setWp(wp);
        long nowTime = level.getGameTime();
        cloud.setSpawnGameTime(nowTime);

        double groundY = findGroundSurfaceBelow(level, x, y, z);
        double targetY = y;
        if (Double.isFinite(groundY)) {
            if (wp) {
                // M34 白磷：贴住燃烧地表上方 0.18m 作为底座，烟柱从地面火点拔升（半空过远时同样平滑落至地面）
                targetY = (y - groundY > 1.2D) ? (groundY + 0.18D) : y;
            } else {
                targetY = groundY;
            }
        }
        cloud.entityData.set(DATA_FALL_START_Y, (float) y);
        cloud.entityData.set(DATA_TARGET_Y, (float) Math.min(y, targetY));
        cloud.entityData.set(DATA_FALL_START_TIME, nowTime);

        if (owner != null) {
            cloud.ownerUuid = owner.getUUID();
            cloud.cachedOwner = owner;
        }
        level.addFreshEntity(cloud);
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_RADIUS, 6.8F);
        this.entityData.define(DATA_DURATION_TICKS, 440);
        this.entityData.define(DATA_COLOR_RGB, 0xDFDDD6);
        this.entityData.define(DATA_INSTANT_BURST, false);
        this.entityData.define(DATA_BLOCKS_THERMAL, false);
        this.entityData.define(DATA_IS_TEAR_GAS, false);
        this.entityData.define(DATA_GAS_PROFILE, (byte) 0);
        this.entityData.define(DATA_IS_WP, false);
        this.entityData.define(DATA_SPAWN_GAME_TIME, 0L);
        this.entityData.define(DATA_FALL_START_Y, 0.0F);
        this.entityData.define(DATA_TARGET_Y, 0.0F);
        this.entityData.define(DATA_FALL_START_TIME, 0L);
        this.entityData.define(DATA_BREACH_X, 0.0F);
        this.entityData.define(DATA_BREACH_Y, 0.0F);
        this.entityData.define(DATA_BREACH_Z, 0.0F);
        this.entityData.define(DATA_BREACH_RADIUS, 0.0F);
        this.entityData.define(DATA_BREACH_START_TIME, 0L);
        this.entityData.define(DATA_BREACH_DURATION_TICKS, 0);
    }

    public float getRadius() {
        return this.entityData.get(DATA_RADIUS);
    }

    public void setRadius(float radius) {
        this.entityData.set(DATA_RADIUS, Math.max(1.2F, radius));
    }

    public int getDurationTicks() {
        return this.entityData.get(DATA_DURATION_TICKS);
    }

    public void setDurationTicks(int ticks) {
        this.entityData.set(DATA_DURATION_TICKS, Math.max(60, ticks));
    }

    public int getColorRgb() {
        return this.entityData.get(DATA_COLOR_RGB);
    }

    public void setColorRgb(int rgb) {
        this.entityData.set(DATA_COLOR_RGB, rgb & 0xFFFFFF);
    }

    public boolean isInstantBurst() {
        return this.entityData.get(DATA_INSTANT_BURST);
    }

    public void setInstantBurst(boolean instant) {
        this.entityData.set(DATA_INSTANT_BURST, instant);
    }

    public boolean blocksThermal() {
        return this.entityData.get(DATA_BLOCKS_THERMAL);
    }

    public void setBlocksThermal(boolean blocksThermal) {
        this.entityData.set(DATA_BLOCKS_THERMAL, blocksThermal);
    }

    public boolean isTearGas() {
        return this.entityData.get(DATA_IS_TEAR_GAS);
    }

    public void setTearGas(boolean tearGas) {
        this.entityData.set(DATA_IS_TEAR_GAS, tearGas);
    }

    public GrenadeSpec.GasProfile getGasProfile() {
        byte raw = this.entityData.get(DATA_GAS_PROFILE);
        GrenadeSpec.GasProfile p = GrenadeSpec.GasProfile.fromId(raw);
        if (p == GrenadeSpec.GasProfile.NONE && isTearGas()) {
            return GrenadeSpec.GasProfile.CS_TEAR;
        }
        return p;
    }

    public void setGasProfile(GrenadeSpec.GasProfile profile) {
        GrenadeSpec.GasProfile safe = profile == null ? GrenadeSpec.GasProfile.NONE : profile;
        this.entityData.set(DATA_GAS_PROFILE, safe.id());
        if (safe.isHazard()) {
            setTearGas(true);
        }
    }

    public boolean isWp() {
        return this.entityData.get(DATA_IS_WP);
    }

    public void setWp(boolean wp) {
        this.entityData.set(DATA_IS_WP, wp);
    }

    public long getSpawnGameTime() {
        return this.entityData.get(DATA_SPAWN_GAME_TIME);
    }

    public void setSpawnGameTime(long spawnGameTime) {
        this.entityData.set(DATA_SPAWN_GAME_TIME, Math.max(0L, spawnGameTime));
    }

    public float getBreachX() {
        return this.entityData.get(DATA_BREACH_X);
    }

    public float getBreachY() {
        return this.entityData.get(DATA_BREACH_Y);
    }

    public float getBreachZ() {
        return this.entityData.get(DATA_BREACH_Z);
    }

    public float getBreachRadius() {
        return this.entityData.get(DATA_BREACH_RADIUS);
    }

    /**
     * 计算爆炸冲击波撕裂烟墙豁口的瞬时强度（0.0 = 闭合完好，1.0 = 完全吹开）：
     * 0~4t 快速撕开 -> 至 36% 时长稳态维持破烟视野 -> 随后按 smoothstep 平滑回拢。
     */
    public float getBreachStrength(float partialTick) {
        long startTime = this.entityData.get(DATA_BREACH_START_TIME);
        int duration = this.entityData.get(DATA_BREACH_DURATION_TICKS);
        float breachRadius = this.entityData.get(DATA_BREACH_RADIUS);
        if (startTime <= 0L || duration <= 0 || this.level() == null || breachRadius <= 0.1F) {
            return 0.0F;
        }
        float elapsed = (float) (this.level().getGameTime() - startTime) + partialTick;
        if (elapsed < 0.0F || elapsed >= duration) {
            return 0.0F;
        }
        if (elapsed < 4.0F) {
            float t = Mth.clamp(elapsed / 4.0F, 0.0F, 1.0F);
            float inv = 1.0F - t;
            return 1.0F - inv * inv * inv;
        }
        float holdEnd = duration * 0.36F;
        if (elapsed <= holdEnd) {
            return 1.0F;
        }
        float u = Mth.clamp((elapsed - holdEnd) / Math.max(1.0F, duration - holdEnd), 0.0F, 1.0F);
        return 1.0F - (u * u * (3.0F - 2.0F * u));
    }

    /**
     * 返回指定位置在当前破烟豁口影响下的烟雾残留系数（1.0 = 未受吹散，0.03 = 豁口核心几乎清空）。
     */
    public float getLocalBreachRetention(Vec3 pos, float partialTick) {
        float strength = getBreachStrength(partialTick);
        if (strength <= 0.01F || pos == null) {
            return 1.0F;
        }
        float breachRadius = getBreachRadius();
        float outerR = breachRadius * 1.25F;
        float coreR = breachRadius * 0.62F;
        double dx = pos.x - getBreachX();
        double dy = pos.y - getBreachY();
        double dz = pos.z - getBreachZ();
        double dSq = dx * dx + dy * dy + dz * dz;
        if (dSq >= (double) outerR * (double) outerR) {
            return 1.0F;
        }
        float d = (float) Math.sqrt(dSq);
        float hole;
        if (d <= coreR) {
            hole = 1.0F;
        } else {
            float u = Mth.clamp((outerR - d) / Math.max(0.1F, outerR - coreR), 0.0F, 1.0F);
            hole = u * u * (3.0F - 2.0F * u);
        }
        return Mth.clamp(1.0F - hole * strength * 0.97F, 0.03F, 1.0F);
    }

    /**
     * 判定穿烟视线/索敌线段是否在云团内部经过被冲击波吹开的透明豁口。
     */
    public boolean isSegmentBreached(Vec3 from, Vec3 to) {
        if (from == null || to == null) {
            return false;
        }
        if (getBreachStrength(0.0F) < 0.42F || getBreachRadius() <= 0.5F) {
            return false;
        }
        Vec3 center = getCloudCenter();
        float radius = getCurrentRadius();
        Vec3 d = to.subtract(from);
        double lenSq = d.lengthSqr();
        if (lenSq < 1.0E-8D) {
            return getLocalBreachRetention(from, 0.0F) < 0.38F;
        }
        Vec3 f = from.subtract(center);
        double b = 2.0D * f.dot(d);
        double c = f.lengthSqr() - (double) radius * (double) radius;
        double disc = b * b - 4.0D * lenSq * c;
        if (disc < 0.0D) {
            return false;
        }
        double sqrtDisc = Math.sqrt(disc);
        double inv2A = 0.5D / lenSq;
        double t0 = Mth.clamp((-b - sqrtDisc) * inv2A, 0.0D, 1.0D);
        double t1 = Mth.clamp((-b + sqrtDisc) * inv2A, 0.0D, 1.0D);
        float r0 = getLocalBreachRetention(from.add(d.scale(Mth.lerp(0.25D, t0, t1))), 0.0F);
        float r1 = getLocalBreachRetention(from.add(d.scale(Mth.lerp(0.50D, t0, t1))), 0.0F);
        float r2 = getLocalBreachRetention(from.add(d.scale(Mth.lerp(0.75D, t0, t1))), 0.0F);
        return Math.max(r0, Math.max(r1, r2)) < 0.38F;
    }

    /**
     * 服务端响应冲击波破烟：设置同步豁口区域与持续时长，并轻微消耗残余烟幕寿命。
     */
    public void applyBlastBreach(Vec3 blastCenter, float breachRadius, int durationTicks, float remainingLifeTrimFraction) {
        if (this.level().isClientSide || blastCenter == null || isRemoved()) {
            return;
        }
        this.entityData.set(DATA_BREACH_X, (float) blastCenter.x);
        this.entityData.set(DATA_BREACH_Y, (float) blastCenter.y);
        this.entityData.set(DATA_BREACH_Z, (float) blastCenter.z);
        this.entityData.set(DATA_BREACH_RADIUS, Math.max(1.0F, breachRadius));
        this.entityData.set(DATA_BREACH_START_TIME, this.level().getGameTime());
        this.entityData.set(DATA_BREACH_DURATION_TICKS, Math.max(10, durationTicks));

        if (remainingLifeTrimFraction > 0.001F) {
            float age = getSyncedAge(0.0F);
            int totalDur = getDurationTicks();
            float remaining = totalDur - age;
            float minRemaining = FADE_OUT_TICKS + 10.0F;
            if (remaining > minRemaining) {
                int trimTicks = Math.round(remaining * Mth.clamp(remainingLifeTrimFraction, 0.0F, 0.5F));
                int newTotalDur = Math.max(Math.round(age + minRemaining), totalDur - trimTicks);
                if (newTotalDur < totalDur) {
                    setDurationTicks(newTotalDur);
                }
            }
        }
    }

    /**
     * CS2 风格爆炸冲击波吹散附近战术烟幕：温压弹豁口最大最久，普通高爆/破片弹次之，白磷起爆较温和。
     */
    public static void applyBlastDispersion(
            ServerLevel level,
            Vec3 blastCenter,
            float blastRadius,
            boolean thermobaric,
            boolean isWp
    ) {
        if (level == null || blastCenter == null || !BastionConfig.isShockwaveDispersesSmoke()) {
            return;
        }
        Set<TacticalSmokeCloudEntity> clouds = SERVER_CLOUDS.get(level.dimension());
        if (clouds == null || clouds.isEmpty()) {
            return;
        }
        float breachR;
        int durTicks;
        float trimFrac;
        if (thermobaric) {
            breachR = Mth.clamp(blastRadius * 0.72F, 5.5F, 12.5F);
            durTicks = 105;
            trimFrac = 0.22F;
        } else if (isWp) {
            breachR = Mth.clamp(blastRadius * 0.52F, 3.6F, 7.5F);
            durTicks = 55;
            trimFrac = 0.08F;
        } else {
            breachR = Mth.clamp(blastRadius * 0.65F, 4.5F, 9.5F);
            durTicks = 75;
            trimFrac = 0.12F;
        }
        for (TacticalSmokeCloudEntity cloud : clouds) {
            if (cloud.isRemoved() || cloud.level() != level) {
                clouds.remove(cloud);
                continue;
            }
            if (cloud.getCurrentOpacity() <= 0.05F) {
                continue;
            }
            double maxReach = cloud.getCurrentRadius() + blastRadius * 0.85F;
            if (blastCenter.distanceToSqr(cloud.getCloudCenter()) <= maxReach * maxReach) {
                cloud.applyBlastBreach(blastCenter, breachR, durTicks, trimFrac);
            }
        }
    }

    /**
     * 服务端与客户端严格对齐的存活刻数（基于同步的 spawnGameTime），消除晚进追踪/重载时重新爆开与渐隐错位。
     */
    public float getSyncedAge(float partialTick) {
        long spawnTime = this.entityData.get(DATA_SPAWN_GAME_TIME);
        if (spawnTime > 0L && this.level() != null) {
            return Math.max(0.0F, (float) (this.level().getGameTime() - spawnTime) + partialTick);
        }
        return Math.max(0.0F, this.tickCount + partialTick);
    }

    @Nullable
    public LivingEntity getOwner() {
        if (this.cachedOwner != null && !this.cachedOwner.isRemoved()) {
            return this.cachedOwner;
        }
        if (this.ownerUuid != null && this.level() instanceof ServerLevel serverLevel) {
            Entity found = serverLevel.getEntity(this.ownerUuid);
            if (found instanceof LivingEntity living) {
                this.cachedOwner = living;
                return living;
            }
        }
        return null;
    }

    public float getExpandProgress(float partialTick) {
        float expandTicks = isInstantBurst() ? EXPAND_TICKS_INSTANT : EXPAND_TICKS_STANDARD;
        float t = Mth.clamp(getSyncedAge(partialTick) / expandTicks, 0.0F, 1.0F);
        // 瞬爆型采用更激进的三次缓出，呈现爆炸式骤然铺开质感
        return isInstantBurst()
                ? 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t)
                : 1.0F - (1.0F - t) * (1.0F - t);
    }

    public float getCurrentRadius() {
        return getCurrentRadius(0.0F);
    }

    public float getCurrentRadius(float partialTick) {
        float maxR = getRadius();
        float expandTicks = isInstantBurst() ? EXPAND_TICKS_INSTANT : EXPAND_TICKS_STANDARD;
        float age = getSyncedAge(partialTick);
        if (age < expandTicks) {
            return Mth.lerp(getExpandProgress(partialTick), MIN_START_RADIUS, maxR);
        }
        float remaining = getDurationTicks() - age;
        if (remaining < FADE_OUT_TICKS) {
            float fade = Mth.clamp(remaining / FADE_OUT_TICKS, 0.0F, 1.0F);
            return maxR * (0.88F + 0.12F * fade);
        }
        return maxR;
    }

    public float getCurrentOpacity() {
        return getCurrentOpacity(0.0F);
    }

    public float getCurrentOpacity(float partialTick) {
        int duration = getDurationTicks();
        float age = getSyncedAge(partialTick);
        if (age >= duration) {
            return 0.0F;
        }
        float rampTicks = isInstantBurst() ? 2.5F : 14.0F;
        float inAlpha = Mth.clamp((age + 1.0F) / rampTicks, 0.20F, 1.0F);
        float remaining = duration - age;
        float outAlpha = remaining < FADE_OUT_TICKS
                ? Mth.clamp(remaining / FADE_OUT_TICKS, 0.0F, 1.0F)
                : 1.0F;
        return inAlpha * outAlpha;
    }

    /**
     * 发烟罐持续喷烟气流的响度包络（在 18~48 ticks 之间顺滑接棒起烟脉冲，持续至约 48%~72% 寿命后渐弱收声）。
     * 瞬爆烟幕与 M34 白磷烟返回 0.0F（各自使用独立爆散 / 烈焰燃烧音效）。
     */
    public float getCanisterVentIntensity() {
        if (isInstantBurst() || isWp() || getGasProfile().isStealthInvisible() || getCurrentOpacity() <= 0.05F) {
            return 0.0F;
        }
        float age = getSyncedAge(0.0F);
        float dur = Math.max(80.0F, getDurationTicks());
        float endTick = dur * 0.72F;
        if (age >= endTick) {
            return 0.0F;
        }
        float rampIn = Mth.clamp((age - 18.0F) / 30.0F, 0.0F, 1.0F);
        float steadyEnd = dur * 0.48F;
        float fadeOut = (age <= steadyEnd)
                ? 1.0F
                : Mth.clamp(1.0F - (age - steadyEnd) / Math.max(20.0F, endTick - steadyEnd), 0.0F, 1.0F);
        return rampIn * fadeOut;
    }

    /**
     * 检索客户端当前距离视点最近且仍在持续喷烟的发烟罐烟幕实体。
     */
    @Nullable
    public static TacticalSmokeCloudEntity getClosestVentingSmoke(Level level, Vec3 pos) {
        if (level == null || !level.isClientSide || pos == null) {
            return null;
        }
        Set<TacticalSmokeCloudEntity> set = CLIENT_CLOUDS.get(level.dimension());
        if (set == null || set.isEmpty()) {
            return null;
        }
        TacticalSmokeCloudEntity best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (TacticalSmokeCloudEntity cloud : set) {
            if (cloud.isRemoved() || cloud.level() != level) {
                set.remove(cloud);
                continue;
            }
            if (cloud.getCanisterVentIntensity() <= 0.03F) {
                continue;
            }
            double dSq = cloud.position().distanceToSqr(pos);
            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                best = cloud;
            }
        }
        return best;
    }

    /**
     * 烟幕有效球心略高于地面，保证立姿玩家眼位位于最厚核心区且底部紧贴地面。
     */
    public Vec3 getCloudCenter() {
        float r = getCurrentRadius();
        double yFrac = isTearGas() ? 0.26D : 0.36D;
        return new Vec3(this.getX(), this.getY() + r * yFrac, this.getZ());
    }

    @Override
    public void onAddedToWorld() {
        super.onAddedToWorld();
        registerActive();
    }

    @Override
    public void onRemovedFromWorld() {
        super.onRemovedFromWorld();
        unregisterActive();
    }

    @Override
    public void remove(RemovalReason reason) {
        unregisterActive();
        super.remove(reason);
    }

    private void registerActive() {
        Level lvl = this.level();
        if (lvl == null) {
            return;
        }
        Map<ResourceKey<Level>, Set<TacticalSmokeCloudEntity>> map = lvl.isClientSide ? CLIENT_CLOUDS : SERVER_CLOUDS;
        map.computeIfAbsent(lvl.dimension(), k -> Collections.newSetFromMap(new ConcurrentHashMap<>())).add(this);
    }

    private void unregisterActive() {
        Level lvl = this.level();
        if (lvl == null) {
            return;
        }
        Map<ResourceKey<Level>, Set<TacticalSmokeCloudEntity>> map = lvl.isClientSide ? CLIENT_CLOUDS : SERVER_CLOUDS;
        Set<TacticalSmokeCloudEntity> set = map.get(lvl.dimension());
        if (set != null) {
            set.remove(this);
        }
    }

    private static Set<TacticalSmokeCloudEntity> getCloudsFor(Level level) {
        if (level == null) {
            return Collections.emptySet();
        }
        Map<ResourceKey<Level>, Set<TacticalSmokeCloudEntity>> map = level.isClientSide ? CLIENT_CLOUDS : SERVER_CLOUDS;
        Set<TacticalSmokeCloudEntity> set = map.get(level.dimension());
        return set == null ? Collections.emptySet() : set;
    }

    public static void clearClientCache() {
        CLIENT_CLOUDS.clear();
    }

    public static void clearClientCache(@Nullable Level level) {
        if (level == null) {
            CLIENT_CLOUDS.clear();
            return;
        }
        CLIENT_CLOUDS.remove(level.dimension());
    }

    public static void clearServerCache() {
        SERVER_CLOUDS.clear();
        GAS_SLOW_EXPIRY_TICK.clear();
        INHALED_GAS_STATES.clear();
    }

    public static void clearServerCache(@Nullable Level level) {
        if (level == null) {
            SERVER_CLOUDS.clear();
            return;
        }
        SERVER_CLOUDS.remove(level.dimension());
    }

    /**
     * 供 SmokeCloudRenderer 全局遍历并深度排序当前客户端活跃烟幕。
     */
    public static Collection<TacticalSmokeCloudEntity> getClientClouds(Level level) {
        if (level == null || !level.isClientSide) {
            return Collections.emptyList();
        }
        Set<TacticalSmokeCloudEntity> set = CLIENT_CLOUDS.get(level.dimension());
        if (set == null || set.isEmpty()) {
            return Collections.emptyList();
        }
        set.removeIf(c -> c.isRemoved() || c.level() != level);
        return Collections.unmodifiableSet(set);
    }

    /**
     * 解析连续重力计算当前帧精确 Y（144Hz 满帧丝滑沉降，彻底消灭 4-tick 同步与 3-tick 插值错拍导致的卡顿）。
     */
    public double getSmoothRenderY(float partialTick) {
        long fallStartTime = this.entityData.get(DATA_FALL_START_TIME);
        if (fallStartTime <= 0L || this.level() == null) {
            return Mth.lerp(partialTick, this.yOld, this.getY());
        }
        double startY = this.entityData.get(DATA_FALL_START_Y);
        double targetY = this.entityData.get(DATA_TARGET_Y);
        if (startY <= targetY + 0.01D) {
            return targetY;
        }
        double t = Math.max(0.0D, (double) (this.level().getGameTime() - fallStartTime) + partialTick);
        double fallen = (t <= FALL_TERM_TICKS)
                ? (0.5D * FALL_ACCEL * t * t)
                : (FALL_TERM_DIST + FALL_TERMINAL_VEL * (t - FALL_TERM_TICKS));
        return Math.max(targetY, startY - fallen);
    }

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps, boolean teleport) {
        // 垂直 Y 由 getSmoothRenderY 按同步解析公式满帧推进；若服务端纠正水平坐标再直接跟随，绝不用 3-tick 错拍插值抢写 Y
        if (teleport) {
            this.setPos(x, y, z);
        } else if (Math.abs(x - this.getX()) > 0.05D || Math.abs(z - this.getZ()) > 0.05D) {
            this.setPos(x, getSmoothRenderY(0.0F), z);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (this.tickCount == 1) {
            registerActive();
        }

        if (!this.level().isClientSide) {
            long nowTime = this.level().getGameTime();
            if (getSpawnGameTime() <= 0L) {
                int legacyAge = Math.max(0, this.pendingLegacyAgeTicks);
                setSpawnGameTime(Math.max(1L, nowTime - legacyAge));
                this.pendingLegacyAgeTicks = -1;
            }
            if (this.entityData.get(DATA_FALL_START_TIME) <= 0L) {
                double groundY = findGroundSurfaceBelow(this.level(), this.getX(), this.getY(), this.getZ());
                double targetY = Double.isFinite(groundY)
                        ? (isWp() ? ((this.getY() - groundY > 1.2D) ? groundY + 0.18D : this.getY()) : groundY)
                        : this.getY();
                this.entityData.set(DATA_FALL_START_Y, (float) this.getY());
                this.entityData.set(DATA_TARGET_Y, (float) Math.min(this.getY(), targetY));
                this.entityData.set(DATA_FALL_START_TIME, nowTime);
            }
        }

        int duration = getDurationTicks();
        if (getSyncedAge(0.0F) >= duration) {
            if (!this.level().isClientSide) {
                this.discard();
            }
            return;
        }

        if (this.level().isClientSide) {
            double smoothY = getSmoothRenderY(0.0F);
            if (Math.abs(smoothY - this.getY()) > 1.0E-4D) {
                this.setPos(this.getX(), smoothY, this.getZ());
            }
            spawnClientCanisterJet();
            return;
        }

        // 每 10 ticks 复查下方地面：若脚下方块被炸穿，平滑续接下一段解析下落
        updateServerVerticalMotion();

        if (this.tickCount == 2 || this.tickCount % 10 == 0) {
            tickServerSmokeMechanics();
        }
        GrenadeSpec.GasProfile gasProfile = getGasProfile();
        if ((isTearGas() || gasProfile.isHazard()) && this.tickCount >= this.nextChokeDamageTick) {
            int interval = gasProfile == GrenadeSpec.GasProfile.CHOKE_BURST ? 20
                    : (gasProfile == GrenadeSpec.GasProfile.TOXIN_HEAVY ? 24 : 28);
            this.nextChokeDamageTick = this.tickCount + interval;
            tickServerTearGasChokeDamage();
        }
    }

    private void updateServerVerticalMotion() {
        double yNow = getSmoothRenderY(0.0F);
        if (Math.abs(yNow - this.getY()) > 1.0E-4D) {
            this.setPos(this.getX(), yNow, this.getZ());
        }
        if (this.groundRecheckCooldown > 0) {
            this.groundRecheckCooldown--;
            return;
        }
        this.groundRecheckCooldown = 10;
        double groundY = findGroundSurfaceBelow(this.level(), this.getX(), yNow, this.getZ());
        if (!Double.isFinite(groundY)) {
            return;
        }
        double desiredTargetY = isWp()
                ? ((yNow - groundY > 1.2D) ? (groundY + 0.18D) : this.entityData.get(DATA_TARGET_Y))
                : groundY;
        float currentTargetY = this.entityData.get(DATA_TARGET_Y);
        if (desiredTargetY < currentTargetY - 0.10D) {
            this.entityData.set(DATA_FALL_START_Y, (float) yNow);
            this.entityData.set(DATA_TARGET_Y, (float) Math.min(yNow, desiredTargetY));
            this.entityData.set(DATA_FALL_START_TIME, this.level().getGameTime());
        }
    }

    private static double findGroundSurfaceBelow(Level level, double x, double startY, double z) {
        int bx = Mth.floor(x);
        int bz = Mth.floor(z);
        int topY = Mth.floor(startY);

        // 若露天无顶棚，直接用 MOTION_BLOCKING 高度表瞬时定位地面/水面（支持任意高空）
        BlockPos abovePos = new BlockPos(bx, topY + 1, bz);
        if (level.isLoaded(abovePos) && level.canSeeSky(abovePos)) {
            int hmY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
            if (hmY <= topY + 1 && hmY > level.getMinBuildHeight()) {
                return hmY;
            }
        }

        // 室内/洞穴/屋檐下：从当前高度向下扫描至最低建筑高度（上限 192 格）
        int minY = Math.max(level.getMinBuildHeight(), topY - MAX_UNDERGROUND_SCAN_DEPTH);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = topY; y >= minY; y--) {
            cursor.set(bx, y, bz);
            if (!level.isLoaded(cursor)) {
                break;
            }
            BlockState state = level.getBlockState(cursor);
            if (!state.getFluidState().isEmpty()) {
                return y + 1.0D;
            }
            if (!state.isAir() && (state.isFaceSturdy(level, cursor, Direction.UP)
                    || !state.getCollisionShape(level, cursor).isEmpty())) {
                return y + 1.0D;
            }
        }
        return Double.NaN;
    }

    private void tickServerSmokeMechanics() {
        float opacity = getCurrentOpacity();
        if (opacity <= 0.12F) {
            return;
        }
        float radius = getCurrentRadius();
        Vec3 center = getCloudCenter();
        double rSq = (double) radius * (double) radius;

        // 1) CS 战术烟幕灭火：仅非催泪、非白磷烟幕在非 NONE 破坏模式且配置开启时扑灭普通燃油/原版火（自动避开白磷与铝热保护火）
        if ((this.tickCount == 2 || this.tickCount == 20 || (this.tickCount % 60) == 0)
                && !isTearGas() && !isWp()
                && BastionConfig.isSmokeExtinguishFire()
                && BastionConfig.BLAST_DESTRUCTION_MODE.get() != BastionConfig.BlastDestructionMode.NONE) {
            int extinguished = TacticalFireBlock.extinguishInRadius(this.level(), this.position(), radius, true);
            if (extinguished > 0 && this.level() instanceof ServerLevel serverLevel) {
                float vol = Mth.clamp(1.15F + extinguished * 0.08F, 1.15F, 2.3F);
                serverLevel.playSound(
                        null,
                        this.getX(), this.getY() + 0.4D, this.getZ(),
                        BlastSounds.BLAST_FIRE_EXTINGUISH.get(),
                        SoundSource.BLOCKS,
                        vol,
                        0.92F + this.random.nextFloat() * 0.16F
                );
                int steamCount = Math.min(26, 8 + extinguished * 2);
                serverLevel.sendParticles(
                        ParticleTypes.CLOUD,
                        this.getX(), this.getY() + 0.45D, this.getZ(),
                        steamCount,
                        radius * 0.45D, 0.35D, radius * 0.45D,
                        0.06D
                );
            }
        }

        // 2) 主动打断非催泪烟幕内与跨烟视线的生物仇恨（配合 LivingChangeTargetEvent 彻底阻止次刻重锁）
        if (!isTearGas()) {
            AABB mobScanBox = new AABB(center, center).inflate(radius + 18.0D);
            for (Mob mob : this.level().getEntitiesOfClass(Mob.class, mobScanBox, Entity::isAlive)) {
                LivingEntity target = mob.getTarget();
                if (target == null) {
                    continue;
                }
                Vec3 mobEye = mob.getEyePosition();
                Vec3 targetEye = target.getEyePosition();
                boolean mobInside = mobEye.distanceToSqr(center) <= rSq && getLocalBreachRetention(mobEye, 0.0F) >= 0.35F;
                boolean targetInside = targetEye.distanceToSqr(center) <= rSq && getLocalBreachRetention(targetEye, 0.0F) >= 0.35F;
                boolean lineBlocked = segmentIntersectsSphere(mobEye, targetEye, center, radius) && !isSegmentBreached(mobEye, targetEye);
                if (mobInside || targetInside || lineBlocked) {
                    mob.setTarget(null);
                    mob.setLastHurtByMob(null);
                }
            }
        }

        // 3) 硬核战术气雾体系：区分 CS 催泪 / 重型毒素 / 失能气雾 / 速爆窒息 / 强酸腐蚀气雾，佩戴战术防毒面具免疫呼吸与眼部负面
        GrenadeSpec.GasProfile gasProfile = getGasProfile();
        if (isTearGas() || gasProfile.isHazard()) {
            AABB gasBox = new AABB(center, center).inflate(radius);
            for (LivingEntity living : this.level().getEntitiesOfClass(LivingEntity.class, gasBox, Entity::isAlive)) {
                if (living instanceof Player p && (p.isCreative() || p.isSpectator())) {
                    continue;
                }
                if (living.getEyePosition().distanceToSqr(center) > rSq
                        && living.position().distanceToSqr(center) > rSq) {
                    continue;
                }
                if (getLocalBreachRetention(living.getEyePosition(), 0.0F) < 0.35F) {
                    continue;
                }
                if (HelmetStorage.hasActiveGasMask(living)) {
                    continue;
                }
                float eyeProt = getServerTearGasProtection(living);
                accumulateGasInhalation(living, gasProfile, getOwner(), eyeProt);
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
    }

    private void tickServerTearGasChokeDamage() {
        GrenadeSpec.GasProfile gasProfile = getGasProfile();
        float tearScale = BastionConfig.getTearGasDamageScale();
        boolean isCorrosive = gasProfile == GrenadeSpec.GasProfile.CORROSIVE_MIST;
        if (tearScale <= 0.001F && !isCorrosive) {
            return;
        }
        float opacity = getCurrentOpacity();
        if (opacity <= 0.14F) {
            return;
        }
        float radius = getCurrentRadius();
        Vec3 center = getCloudCenter();
        double rSq = (double) radius * (double) radius;
        AABB gasBox = new AABB(center, center).inflate(radius);
        LivingEntity owner = getOwner();

        for (LivingEntity living : this.level().getEntitiesOfClass(LivingEntity.class, gasBox, Entity::isAlive)) {
            if (living instanceof Player p && (p.isCreative() || p.isSpectator())) {
                continue;
            }
            if (living.getEyePosition().distanceToSqr(center) > rSq
                    && living.position().distanceToSqr(center) > rSq) {
                continue;
            }
            if (getLocalBreachRetention(living.getEyePosition(), 0.0F) < 0.35F) {
                continue;
            }
            if (isCorrosive) {
                com.taczbastion.combat.BlastDamageHandler.corrodeEquippedArmor(
                        living, 2, 1, 1, BastionConfig.getFireArmorMeltScale());
            }
            if (tearScale <= 0.001F || HelmetStorage.hasActiveGasMask(living)) {
                continue;
            }

            float eyeProt = getServerTearGasProtection(living);
            DamageSource chemDamage = BlastDamageTypes.forGasProfile(this.level(), gasProfile, owner);
            switch (gasProfile) {
                case CS_TEAR, NONE -> {
                    if (eyeProt >= 0.62F) {
                        continue;
                    }
                    // 每 28 ticks 施加 0.75 点呛咳伤害（受配置倍率调节），强制保留至少 2.0 HP
                    float hp = living.getHealth();
                    if (hp > 2.0F) {
                        float dmg = Math.min(0.75F * tearScale, hp - 2.0F);
                        if (dmg > 0.05F) {
                            if (owner != null && owner != living) {
                                living.setLastHurtByMob(owner);
                            }
                            BlastDamageTypes.hurtWithoutKnockback(living, chemDamage, dmg);
                        }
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
                    float hp = living.getHealth();
                    if (hp > 2.0F) {
                        float dmg = Math.min(0.85F * tearScale * factor, hp - 2.0F);
                        if (dmg > 0.05F) {
                            if (owner != null && owner != living) {
                                living.setLastHurtByMob(owner);
                            }
                            BlastDamageTypes.hurtWithoutKnockback(living, chemDamage, dmg);
                        }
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
    private static float getServerTearGasProtection(LivingEntity entity) {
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
        if (gogglesProt > 0.0F && visorProt > 0.0F) {
            return Math.min(0.95F, Math.max(gogglesProt, visorProt) + 0.10F);
        }
        return Math.max(gogglesProt, visorProt);
    }

    /**
     * 轻量发烟罐底部喷口烟流粒子（尊重“粒子：最少”设置，主体积烟墙由 SmokeCloudRenderer 渲染）。
     */
    private void spawnClientCanisterJet() {
        float opacity = getCurrentOpacity();
        int duration = getDurationTicks();
        float syncedAge = getSyncedAge(0.0F);
        if (opacity <= 0.08F || syncedAge > duration * 0.78F) {
            return;
        }

        GrenadeSpec.GasProfile gasProfile = getGasProfile();
        if (gasProfile.isStealthInvisible()) {
            // 无色无味潜行神经毒气：仅前 0.6 秒罐口喷出 2~3 缕极细中性浅灰气丝，此后全隐形
            if (syncedAge <= 12.0F && this.tickCount % 4 == 0) {
                double bx = this.getX() + (this.random.nextDouble() - 0.5D) * 0.16D;
                double by = this.getY() + 0.14D;
                double bz = this.getZ() + (this.random.nextDouble() - 0.5D) * 0.16D;
                this.level().addParticle(
                        new DustParticleOptions(new Vector3f(0.76F, 0.78F, 0.78F), 0.75F),
                        false, bx, by, bz,
                        (this.random.nextDouble() - 0.5D) * 0.02D,
                        0.04D + this.random.nextDouble() * 0.025D,
                        (this.random.nextDouble() - 0.5D) * 0.02D
                );
            }
            return;
        }

        int rgb = getColorRgb();
        float r = ((rgb >> 16) & 0xFF) / 255.0F;
        float g = ((rgb >> 8) & 0xFF) / 255.0F;
        float b = (rgb & 0xFF) / 255.0F;
        float luma = r * 0.299F + g * 0.587F + b * 0.114F;

        double bx = this.getX() + (this.random.nextDouble() - 0.5D) * 0.28D;
        double by = this.getY() + 0.12D;
        double bz = this.getZ() + (this.random.nextDouble() - 0.5D) * 0.28D;
        double jetAngle = (this.getId() * 1.7D) + syncedAge * 0.04D;
        double vx = Math.cos(jetAngle) * 0.055D + (this.random.nextDouble() - 0.5D) * 0.03D;
        double vz = Math.sin(jetAngle) * 0.055D + (this.random.nextDouble() - 0.5D) * 0.03D;
        double vy = 0.065D + this.random.nextDouble() * 0.04D;

        boolean lowProfileMist = gasProfile.isLowProfileMist();
        // 发烟罐喷口细股烟流（低可见微雾在 22 ticks 后停止明显喷射）
        if ((!isInstantBurst() && (!lowProfileMist || syncedAge < 22.0F)) || syncedAge < 18.0F) {
            if (!lowProfileMist || this.tickCount % 2 == 0) {
                Vector3f jetCol = new Vector3f(
                        Mth.clamp(r, 0.04F, 1.0F),
                        Mth.clamp(g, 0.04F, 1.0F),
                        Mth.clamp(b, 0.04F, 1.0F)
                );
                this.level().addParticle(new DustParticleOptions(jetCol, lowProfileMist ? 1.05F : 1.65F),
                        false, bx, by, bz, vx, vy, vz);
            }
            if ((!lowProfileMist && this.tickCount % 2 == 0) || (lowProfileMist && this.tickCount % 4 == 0)) {
                if (luma < 0.22F && !blocksThermal() && !isTearGas()) {
                    this.level().addParticle(ParticleTypes.LARGE_SMOKE, false, bx, by, bz, vx * 0.8D, vy * 0.9D, vz * 0.8D);
                } else {
                    this.level().addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, false, bx, by, bz, vx * 0.5D, vy * 0.7D, vz * 0.5D);
                }
            }
        }

        // 抗红外金属箔烟幕偶发微闪（排除白磷 WP，白磷火花由 IncendiaryPoolEntity 独立表现）
        if (blocksThermal() && !isWp() && this.tickCount % 3 == 0) {
            float rad = getCurrentRadius() * 0.78F;
            double theta = this.random.nextDouble() * Math.PI * 2.0D;
            double dist = Math.sqrt(this.random.nextDouble()) * rad;
            double px = this.getX() + Math.cos(theta) * dist;
            double py = this.getY() + 0.4D + this.random.nextDouble() * rad * 0.65D;
            double pz = this.getZ() + Math.sin(theta) * dist;
            this.level().addParticle(
                    this.random.nextFloat() < 0.35F ? ParticleTypes.ELECTRIC_SPARK : ParticleTypes.WHITE_ASH,
                    false, px, py, pz,
                    (this.random.nextDouble() - 0.5D) * 0.03D, 0.015D, (this.random.nextDouble() - 0.5D) * 0.03D
            );
        }

        // 催泪瓦斯 / 低能见微雾贴地稀疏特征粒子（去除高饱和荧光点云）
        int particleStep = lowProfileMist ? 10 : 4;
        if ((isTearGas() || gasProfile.isHazard()) && this.tickCount % particleStep == 0) {
            float rad = getCurrentRadius() * 0.80F;
            double theta = this.random.nextDouble() * Math.PI * 2.0D;
            double dist = Math.sqrt(this.random.nextDouble()) * rad;
            double px = this.getX() + Math.cos(theta) * dist;
            double py = this.getY() + 0.20D + this.random.nextDouble() * (lowProfileMist ? 0.85D : 1.4D);
            double pz = this.getZ() + Math.sin(theta) * dist;
            switch (gasProfile) {
                case RIOT_DISORIENT -> this.level().addParticle(
                        new DustParticleOptions(new Vector3f(0.64F, 0.62F, 0.46F), 0.95F),
                        false, px, py, pz, 0.0D, 0.010D, 0.0D);
                case CHOKE_BURST -> this.level().addParticle(
                        new DustParticleOptions(new Vector3f(0.56F, 0.63F, 0.64F), 0.90F),
                        false, px, py, pz, 0.0D, 0.012D, 0.0D);
                case CORROSIVE_MIST -> this.level().addParticle(
                        new DustParticleOptions(new Vector3f(0.62F, 0.55F, 0.36F), 1.05F),
                        false, px, py, pz, 0.0D, 0.008D, 0.0D);
                default -> this.level().addParticle(
                        ParticleTypes.SNEEZE, false, px, py, pz, 0.0D, 0.015D, 0.0D);
            }
        }
    }

    // ==================== Forge 事件订阅：彻底阻断跨烟/烟内索敌 + 服务端缓存清理 ====================

    @SubscribeEvent
    public static void onLivingChangeTarget(LivingChangeTargetEvent event) {
        LivingEntity newTarget = event.getNewTarget();
        if (newTarget == null || !(event.getEntity() instanceof Mob mob)) {
            return;
        }
        Level level = mob.level();
        if (level.isClientSide) {
            return;
        }
        Set<TacticalSmokeCloudEntity> clouds = SERVER_CLOUDS.get(level.dimension());
        if (clouds == null || clouds.isEmpty()) {
            return;
        }
        Vec3 mobEye = mob.getEyePosition();
        Vec3 targetEye = newTarget.getEyePosition();
        if (isInsideNonTearSmoke(level, mobEye)
                || isInsideNonTearSmoke(level, targetEye)
                || isLineBlockedByAnySmoke(level, mobEye, targetEye)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof Level level && !level.isClientSide) {
            clearServerCache(level);
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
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

        float baseMinSec = switch (profile) {
            case TOXIN_HEAVY, RIOT_DISORIENT -> 6.5F;
            case CHOKE_BURST -> 6.0F;
            case CORROSIVE_MIST -> 5.5F;
            case CS_TEAR -> (eyeProt >= 0.62F ? 2.5F : 5.0F);
            case NONE -> 0.0F;
        };
        float capSec = (profile == GrenadeSpec.GasProfile.CS_TEAR && eyeProt >= 0.62F) ? 5.0F : 14.0F;
        float prevRes = state.residualSec;
        state.residualSec = Math.min(capSec, Math.max(baseMinSec, state.residualSec + (firstBreath ? 0.0F : 1.15F)));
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

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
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
            float decayMult = 1.0F;
            if (inWater) {
                decayMult *= (state.profile == GrenadeSpec.GasProfile.CORROSIVE_MIST
                        || state.profile == GrenadeSpec.GasProfile.CS_TEAR) ? 3.0F : 2.2F;
                if (!inCloud && !state.waterNotified) {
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
            }
            if (hasMask) {
                decayMult *= 1.65F;
            }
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

        // 1. 脱离气雾后的肺部残留损伤与迟滞（在雾内伤害仍由 tickServerTearGasChokeDamage 统一结算，绝不重复扣血）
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
                float hp = living.getHealth();
                if (hp > 2.0F) {
                    float dmg = Math.min(0.75F * scale, hp - 2.0F);
                    if (dmg > 0.05F) {
                        if (attacker != null && attacker != living) {
                            living.setLastHurtByMob(attacker);
                        }
                        BlastDamageTypes.hurtWithoutKnockback(living, source, dmg);
                    }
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
                float hp = living.getHealth();
                if (hp > 2.0F) {
                    float dmg = Math.min(0.55F * scale, hp - 2.0F);
                    if (dmg > 0.05F) {
                        if (attacker != null && attacker != living) {
                            living.setLastHurtByMob(attacker);
                        }
                        BlastDamageTypes.hurtWithoutKnockback(living, source, dmg);
                    }
                }
            }
            case NONE -> {
            }
        }
    }

    @SubscribeEvent
    public static void onItemUseFinish(LivingEntityUseItemEvent.Finish event) {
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
        double quantizedSlow = Math.round(slowAmount * 40.0D) / 40.0D;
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

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        Player p = event.getEntity();
        if (p == null) {
            return;
        }
        INHALED_GAS_STATES.remove(p.getUUID());
        clearSilentPlayerLethargy(p);
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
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

    @SubscribeEvent
    public static void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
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

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || (++gasCleanupTicker % 200) != 0) {
            return;
        }
        if (!INHALED_GAS_STATES.isEmpty()) {
            long nowMs = System.currentTimeMillis();
            INHALED_GAS_STATES.entrySet().removeIf(e -> nowMs - e.getValue().lastTouchWallMs > 30_000L);
        }
        if (!GAS_SLOW_EXPIRY_TICK.isEmpty()) {
            net.minecraft.server.MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
            if (server != null) {
                GAS_SLOW_EXPIRY_TICK.keySet().removeIf(uuid -> server.getPlayerList().getPlayer(uuid) == null);
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        clearServerCache();
    }

    // ==================== 静态高速查询 API ====================

    /**
     * 判定某坐标是否被任意活跃的非催泪、非白磷战术烟幕覆盖（供燃烧瓶池提前熄灭调用）。
     */
    public static boolean isCoveredByExtinguishingSmoke(Level level, Vec3 pos) {
        if (level == null || pos == null) {
            return false;
        }
        Set<TacticalSmokeCloudEntity> clouds = getCloudsFor(level);
        if (clouds.isEmpty()) {
            return false;
        }
        for (TacticalSmokeCloudEntity cloud : clouds) {
            if (cloud.isRemoved() || cloud.level() != level) {
                clouds.remove(cloud);
                continue;
            }
            if (cloud.isTearGas() || cloud.isWp() || cloud.getCurrentOpacity() <= 0.12F) {
                continue;
            }
            float r = cloud.getCurrentRadius() + 0.6F;
            double dx = pos.x - cloud.getX();
            double dz = pos.z - cloud.getZ();
            double dy = Math.abs(pos.y - cloud.getY());
            if (dx * dx + dz * dz <= (double) r * (double) r && dy <= r + 1.5D) {
                return true;
            }
        }
        return false;
    }

    /**
     * 判定指定坐标是否处于任意非催泪战术烟幕内。
     */
    public static boolean isInsideNonTearSmoke(Level level, Vec3 pos) {
        if (level == null || pos == null) {
            return false;
        }
        Set<TacticalSmokeCloudEntity> clouds = getCloudsFor(level);
        if (clouds.isEmpty()) {
            return false;
        }
        for (TacticalSmokeCloudEntity cloud : clouds) {
            if (cloud.isRemoved() || cloud.level() != level) {
                clouds.remove(cloud);
                continue;
            }
            if (cloud.isTearGas() || cloud.getCurrentOpacity() <= 0.14F) {
                continue;
            }
            float r = cloud.getCurrentRadius();
            if (pos.distanceToSqr(cloud.getCloudCenter()) <= (double) r * (double) r
                    && cloud.getLocalBreachRetention(pos, 0.0F) >= 0.35F) {
                return true;
            }
        }
        return false;
    }

    /**
     * 判定线段 from -> to 是否被任意非催泪活跃烟幕遮断（用于敌对生物视线与索敌阻断）。
     */
    public static boolean isLineBlockedByAnySmoke(Level level, Vec3 from, Vec3 to) {
        if (level == null || from == null || to == null) {
            return false;
        }
        Set<TacticalSmokeCloudEntity> clouds = getCloudsFor(level);
        if (clouds.isEmpty()) {
            return false;
        }
        for (TacticalSmokeCloudEntity cloud : clouds) {
            if (cloud.isRemoved() || cloud.level() != level) {
                clouds.remove(cloud);
                continue;
            }
            if (cloud.isTearGas() || cloud.getCurrentOpacity() <= 0.14F) {
                continue;
            }
            if (segmentIntersectsSphere(from, to, cloud.getCloudCenter(), cloud.getCurrentRadius())
                    && !cloud.isSegmentBreached(from, to)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 精确线段-球体相交检测：判定视点 from 到目标点 to 的连线是否被任意活跃的抗红外（blocksThermal，含白磷）烟幕遮断。
     * 普通战术烟雾不会阻断热成像。
     */
    public static boolean isLineBlockedByIrSmoke(Level level, Vec3 from, Vec3 to) {
        if (level == null || from == null || to == null) {
            return false;
        }
        Set<TacticalSmokeCloudEntity> clouds = getCloudsFor(level);
        if (clouds.isEmpty()) {
            return false;
        }
        for (TacticalSmokeCloudEntity cloud : clouds) {
            if (cloud.isRemoved() || cloud.level() != level) {
                clouds.remove(cloud);
                continue;
            }
            if (!cloud.blocksThermal() || cloud.getCurrentOpacity() <= 0.16F) {
                continue;
            }
            if (segmentIntersectsSphere(from, to, cloud.getCloudCenter(), cloud.getCurrentRadius())
                    && !cloud.isSegmentBreached(from, to)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 返回指定眼位坐标处的局部烟幕浓度（0.0 = 无烟，1.0 = 烟幕核心浓雾），含外缘 38% + 1.2 格软平滑过渡带。
     */
    public static float getLocalSmokeDensity(Level level, Vec3 eyePos) {
        return computeSmokeDensity(level, eyePos, false);
    }

    /**
     * 返回指定眼位处非催泪战术烟幕（白烟/彩色烟/黑油烟/抗红外/白磷烟）的局部浓度，用于驱动第一人称烟内全盲遮罩。
     */
    public static float getLocalNonTearSmokeDensity(Level level, Vec3 eyePos) {
        return computeSmokeDensity(level, eyePos, true);
    }

    private static float computeSmokeDensity(Level level, Vec3 eyePos, boolean excludeTearGas) {
        if (level == null || eyePos == null) {
            return 0.0F;
        }
        Set<TacticalSmokeCloudEntity> clouds = getCloudsFor(level);
        if (clouds.isEmpty()) {
            return 0.0F;
        }
        float remainingClear = 1.0F;
        for (TacticalSmokeCloudEntity cloud : clouds) {
            if (cloud.isRemoved() || cloud.level() != level) {
                clouds.remove(cloud);
                continue;
            }
            if (excludeTearGas && cloud.isTearGas()) {
                continue;
            }
            GrenadeSpec.GasProfile gp = cloud.getGasProfile();
            if (gp.isStealthInvisible()) {
                continue;
            }
            float opacity = cloud.getCurrentOpacity();
            if (opacity <= 0.01F) {
                continue;
            }
            float r = cloud.getCurrentRadius();
            float outerEdge = r + 1.2F;
            double distSq = eyePos.distanceToSqr(cloud.getCloudCenter());
            if (distSq < (double) outerEdge * (double) outerEdge) {
                float dist = (float) Math.sqrt(distSq);
                float coreEdge = r * 0.62F;
                float radial;
                if (dist <= coreEdge) {
                    radial = 1.0F;
                } else {
                    float u = Mth.clamp((outerEdge - dist) / Math.max(0.1F, outerEdge - coreEdge), 0.0F, 1.0F);
                    radial = u * u * (3.0F - 2.0F * u);
                }
                float baseScale = gp.isLowProfileMist() ? 0.14F : (cloud.isTearGas() ? 0.60F : 1.0F);
                float retention = cloud.getLocalBreachRetention(eyePos, 0.0F);
                float d = Mth.clamp(radial * opacity * baseScale * retention, 0.0F, 1.0F);
                remainingClear *= (1.0F - d);
            }
        }
        return Mth.clamp(1.0F - remainingClear, 0.0F, 1.0F);
    }

    /**
     * 返回指定眼位处叠加烟幕的加权 RGB 色彩（无烟时返回默认烟雾灰白 0xDFDDD6），与外缘 1.2 格软过渡保持一致。
     */
    public static int getLocalSmokeColorRgb(Level level, Vec3 eyePos) {
        if (level == null || eyePos == null) {
            return 0xDFDDD6;
        }
        Set<TacticalSmokeCloudEntity> clouds = getCloudsFor(level);
        if (clouds.isEmpty()) {
            return 0xDFDDD6;
        }
        float weightSum = 0.0F;
        float rAcc = 0.0F;
        float gAcc = 0.0F;
        float bAcc = 0.0F;
        for (TacticalSmokeCloudEntity cloud : clouds) {
            if (cloud.isRemoved() || cloud.level() != level) {
                clouds.remove(cloud);
                continue;
            }
            GrenadeSpec.GasProfile gp = cloud.getGasProfile();
            if (gp.isStealthInvisible()) {
                continue;
            }
            float opacity = cloud.getCurrentOpacity();
            if (opacity <= 0.01F) {
                continue;
            }
            float r = cloud.getCurrentRadius();
            float outerEdge = r + 1.2F;
            double distSq = eyePos.distanceToSqr(cloud.getCloudCenter());
            if (distSq < (double) outerEdge * (double) outerEdge) {
                float dist = (float) Math.sqrt(distSq);
                float coreEdge = r * 0.62F;
                float radial;
                if (dist <= coreEdge) {
                    radial = 1.0F;
                } else {
                    float u = Mth.clamp((outerEdge - dist) / Math.max(0.1F, outerEdge - coreEdge), 0.0F, 1.0F);
                    radial = u * u * (3.0F - 2.0F * u);
                }
                float w = Mth.clamp(radial * opacity * cloud.getLocalBreachRetention(eyePos, 0.0F)
                        * (gp.isLowProfileMist() ? 0.25F : 1.0F), 0.0F, 1.0F);
                if (w > 0.001F) {
                    int rgb = cloud.getColorRgb();
                    rAcc += ((rgb >> 16) & 0xFF) * w;
                    gAcc += ((rgb >> 8) & 0xFF) * w;
                    bAcc += (rgb & 0xFF) * w;
                    weightSum += w;
                }
            }
        }
        if (weightSum <= 0.001F) {
            return 0xDFDDD6;
        }
        int rr = Mth.clamp(Math.round(rAcc / weightSum), 0, 255);
        int gg = Mth.clamp(Math.round(gAcc / weightSum), 0, 255);
        int bb = Mth.clamp(Math.round(bAcc / weightSum), 0, 255);
        return (rr << 16) | (gg << 8) | bb;
    }

    /**
     * 判定指定眼位是否处于任意活跃的催泪/刺激气雾范围内。
     */
    public static boolean isInsideTearGas(Level level, Vec3 eyePos) {
        return getLocalHazardGasProfile(level, eyePos).isHazard();
    }

    /**
     * 返回指定眼位当前所处最高优先级刺激/毒素/腐蚀气雾类型（未处于任何有害气雾内返回 NONE）。
     */
    public static GrenadeSpec.GasProfile getLocalHazardGasProfile(Level level, Vec3 eyePos) {
        if (level == null || eyePos == null) {
            return GrenadeSpec.GasProfile.NONE;
        }
        Set<TacticalSmokeCloudEntity> clouds = getCloudsFor(level);
        if (clouds.isEmpty()) {
            return GrenadeSpec.GasProfile.NONE;
        }
        GrenadeSpec.GasProfile best = GrenadeSpec.GasProfile.NONE;
        int bestPriority = 0;
        for (TacticalSmokeCloudEntity cloud : clouds) {
            if (cloud.isRemoved() || cloud.level() != level) {
                clouds.remove(cloud);
                continue;
            }
            GrenadeSpec.GasProfile profile = cloud.getGasProfile();
            if (!profile.isHazard() || cloud.getCurrentOpacity() <= 0.12F) {
                continue;
            }
            float r = cloud.getCurrentRadius();
            if (eyePos.distanceToSqr(cloud.getCloudCenter()) <= (double) r * (double) r
                    && cloud.getLocalBreachRetention(eyePos, 0.0F) >= 0.35F) {
                int prio = gasPriority(profile);
                if (prio > bestPriority) {
                    bestPriority = prio;
                    best = profile;
                }
            }
        }
        return best;
    }

    private static int gasPriority(GrenadeSpec.GasProfile profile) {
        return switch (profile) {
            case CHOKE_BURST -> 5;
            case CORROSIVE_MIST -> 4;
            case TOXIN_HEAVY -> 3;
            case RIOT_DISORIENT -> 2;
            case CS_TEAR -> 1;
            case NONE -> 0;
        };
    }

    private static boolean segmentIntersectsSphere(Vec3 from, Vec3 to, Vec3 center, float radius) {
        double rSq = (double) radius * (double) radius;
        Vec3 dir = to.subtract(from);
        double lenSq = dir.lengthSqr();
        if (lenSq < 1.0E-8D) {
            return from.distanceToSqr(center) <= rSq;
        }
        double t = Mth.clamp(center.subtract(from).dot(dir) / lenSq, 0.0D, 1.0D);
        Vec3 closest = from.add(dir.scale(t));
        return closest.distanceToSqr(center) <= rSq;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.contains("Radius")) {
            setRadius(tag.getFloat("Radius"));
        }
        if (tag.contains("DurationTicks")) {
            setDurationTicks(tag.getInt("DurationTicks"));
        }
        if (tag.contains("ColorRgb")) {
            setColorRgb(tag.getInt("ColorRgb"));
        }
        setInstantBurst(tag.getBoolean("InstantBurst"));
        setBlocksThermal(tag.getBoolean("BlocksThermal"));
        setTearGas(tag.getBoolean("IsTearGas"));
        if (tag.contains("GasProfile")) {
            setGasProfile(GrenadeSpec.GasProfile.fromId(tag.getByte("GasProfile")));
        } else {
            setGasProfile(isTearGas() ? GrenadeSpec.GasProfile.CS_TEAR : GrenadeSpec.GasProfile.NONE);
        }
        setWp(tag.getBoolean("IsWp"));

        if (tag.contains("SpawnGameTime")) {
            setSpawnGameTime(tag.getLong("SpawnGameTime"));
            this.pendingLegacyAgeTicks = -1;
        } else if (tag.contains("AgeTicks")) {
            int legacyAge = Math.max(0, tag.getInt("AgeTicks"));
            this.tickCount = legacyAge;
            if (this.level() != null && this.level().getGameTime() > 0L) {
                setSpawnGameTime(Math.max(1L, this.level().getGameTime() - legacyAge));
                this.pendingLegacyAgeTicks = -1;
            } else {
                this.pendingLegacyAgeTicks = legacyAge;
            }
        }

        if (tag.contains("FallStartY")) {
            this.entityData.set(DATA_FALL_START_Y, tag.getFloat("FallStartY"));
        } else {
            this.entityData.set(DATA_FALL_START_Y, (float) this.getY());
        }
        if (tag.contains("TargetY")) {
            this.entityData.set(DATA_TARGET_Y, tag.getFloat("TargetY"));
        } else {
            this.entityData.set(DATA_TARGET_Y, (float) this.getY());
        }
        this.entityData.set(DATA_FALL_START_TIME, tag.contains("FallStartTime") ? tag.getLong("FallStartTime") : 0L);
        this.entityData.set(DATA_BREACH_X, tag.getFloat("BreachX"));
        this.entityData.set(DATA_BREACH_Y, tag.getFloat("BreachY"));
        this.entityData.set(DATA_BREACH_Z, tag.getFloat("BreachZ"));
        this.entityData.set(DATA_BREACH_RADIUS, Math.max(0.0F, tag.getFloat("BreachRadius")));
        this.entityData.set(DATA_BREACH_START_TIME, Math.max(0L, tag.getLong("BreachStartTime")));
        this.entityData.set(DATA_BREACH_DURATION_TICKS, Math.max(0, tag.getInt("BreachDurationTicks")));
        if (tag.hasUUID("Owner")) {
            this.ownerUuid = tag.getUUID("Owner");
        }
        this.nextChokeDamageTick = this.tickCount + 28;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putFloat("Radius", getRadius());
        tag.putInt("DurationTicks", getDurationTicks());
        tag.putInt("AgeTicks", Math.round(getSyncedAge(0.0F)));
        tag.putLong("SpawnGameTime", getSpawnGameTime());
        tag.putInt("ColorRgb", getColorRgb());
        tag.putBoolean("InstantBurst", isInstantBurst());
        tag.putBoolean("BlocksThermal", blocksThermal());
        tag.putBoolean("IsTearGas", isTearGas());
        tag.putByte("GasProfile", getGasProfile().id());
        tag.putBoolean("IsWp", isWp());
        tag.putFloat("FallStartY", this.entityData.get(DATA_FALL_START_Y));
        tag.putFloat("TargetY", this.entityData.get(DATA_TARGET_Y));
        tag.putLong("FallStartTime", this.entityData.get(DATA_FALL_START_TIME));
        tag.putFloat("BreachX", this.entityData.get(DATA_BREACH_X));
        tag.putFloat("BreachY", this.entityData.get(DATA_BREACH_Y));
        tag.putFloat("BreachZ", this.entityData.get(DATA_BREACH_Z));
        tag.putFloat("BreachRadius", this.entityData.get(DATA_BREACH_RADIUS));
        tag.putLong("BreachStartTime", this.entityData.get(DATA_BREACH_START_TIME));
        tag.putInt("BreachDurationTicks", this.entityData.get(DATA_BREACH_DURATION_TICKS));
        if (this.ownerUuid != null) {
            tag.putUUID("Owner", this.ownerUuid);
        }
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 160.0D * 160.0D;
    }
}
