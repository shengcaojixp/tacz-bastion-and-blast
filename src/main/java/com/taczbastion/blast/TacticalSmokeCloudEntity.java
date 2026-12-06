package com.taczbastion.blast;

import com.taczbastion.TaczBastionMod;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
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
import java.util.UUID;

/**
 * 战术烟幕 / 多光谱抗红外烟雾 / 白磷高温热升腾烟柱 / CS 催泪瓦斯区域实体门面：
 * - 维护同步字段（18 项 SynchedEntityData）、NBT 存档兼容、重力垂直运动与罐口粒子；
 * - 对外保持统一静态查询 API 与 Forge 事件入口，内部职责分派至
 *   {@link SmokeCloudGeometryHelper} 与 {@link SmokeGasHazardHandler}。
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

        double groundY = SmokeCloudGeometryHelper.findGroundSurfaceBelow(level, x, y, z);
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

    RandomSource cloudRandom() {
        return this.random;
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
        return SmokeCloudGeometryHelper.computeBreachStrength(elapsed, duration, breachRadius);
    }

    /**
     * 返回指定位置在当前破烟豁口影响下的烟雾残留系数（1.0 = 未受吹散，0.03 = 豁口核心几乎清空）。
     */
    public float getLocalBreachRetention(Vec3 pos, float partialTick) {
        return SmokeCloudGeometryHelper.computeLocalBreachRetention(
                pos,
                getBreachX(),
                getBreachY(),
                getBreachZ(),
                getBreachRadius(),
                getBreachStrength(partialTick)
        );
    }

    /**
     * 判定穿烟视线/索敌线段是否在云团内部经过被冲击波吹开的透明豁口。
     */
    public boolean isSegmentBreached(Vec3 from, Vec3 to) {
        return SmokeCloudGeometryHelper.isSegmentBreached(
                from,
                to,
                getCloudCenter(),
                getCurrentRadius(),
                getBreachX(),
                getBreachY(),
                getBreachZ(),
                getBreachRadius(),
                getBreachStrength(0.0F)
        );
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

        int totalDur = getDurationTicks();
        int newTotalDur = SmokeCloudGeometryHelper.computeTrimmedDurationTicks(
                getSyncedAge(0.0F), totalDur, remainingLifeTrimFraction);
        if (newTotalDur < totalDur) {
            setDurationTicks(newTotalDur);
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
        SmokeCloudGeometryHelper.applyBlastDispersion(level, blastCenter, blastRadius, thermobaric, isWp);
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
        return SmokeCloudGeometryHelper.computeExpandProgress(getSyncedAge(partialTick), isInstantBurst());
    }

    public float getCurrentRadius() {
        return getCurrentRadius(0.0F);
    }

    public float getCurrentRadius(float partialTick) {
        return SmokeCloudGeometryHelper.computeCurrentRadius(
                getRadius(), getSyncedAge(partialTick), getDurationTicks(), isInstantBurst());
    }

    public float getCurrentOpacity() {
        return getCurrentOpacity(0.0F);
    }

    public float getCurrentOpacity(float partialTick) {
        return SmokeCloudGeometryHelper.computeCurrentOpacity(
                getSyncedAge(partialTick), getDurationTicks(), isInstantBurst());
    }

    /**
     * 发烟罐持续喷烟气流的响度包络（在 18~48 ticks 之间顺滑接棒起烟脉冲，持续至约 48%~72% 寿命后渐弱收声）。
     * 瞬爆烟幕与 M34 白磷烟返回 0.0F（各自使用独立爆散 / 烈焰燃烧音效）。
     */
    public float getCanisterVentIntensity() {
        return SmokeCloudGeometryHelper.computeCanisterVentIntensity(
                getSyncedAge(0.0F),
                getDurationTicks(),
                isInstantBurst(),
                isWp(),
                getGasProfile(),
                getCurrentOpacity()
        );
    }

    /**
     * 检索客户端当前距离视点最近且仍在持续喷烟的发烟罐烟幕实体。
     */
    @Nullable
    public static TacticalSmokeCloudEntity getClosestVentingSmoke(Level level, Vec3 pos) {
        return SmokeCloudGeometryHelper.getClosestVentingSmoke(level, pos);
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
        SmokeCloudGeometryHelper.registerActive(this);
    }

    @Override
    public void onRemovedFromWorld() {
        super.onRemovedFromWorld();
        SmokeCloudGeometryHelper.unregisterActive(this);
    }

    @Override
    public void remove(RemovalReason reason) {
        SmokeCloudGeometryHelper.unregisterActive(this);
        super.remove(reason);
    }

    public static void clearClientCache() {
        SmokeCloudGeometryHelper.clearClientCache(null);
    }

    public static void clearClientCache(@Nullable Level level) {
        SmokeCloudGeometryHelper.clearClientCache(level);
    }

    public static void clearServerCache() {
        SmokeCloudGeometryHelper.clearServerClouds(null);
        SmokeGasHazardHandler.clearServerState();
    }

    public static void clearServerCache(@Nullable Level level) {
        SmokeCloudGeometryHelper.clearServerClouds(level);
    }

    /**
     * 供 SmokeCloudRenderer 全局遍历并深度排序当前客户端活跃烟幕。
     */
    public static Collection<TacticalSmokeCloudEntity> getClientClouds(Level level) {
        return SmokeCloudGeometryHelper.getClientClouds(level);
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
        double t = (double) (this.level().getGameTime() - fallStartTime) + partialTick;
        return SmokeCloudGeometryHelper.computeSmoothFallY(startY, targetY, t);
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
            SmokeCloudGeometryHelper.registerActive(this);
        }

        if (!this.level().isClientSide) {
            long nowTime = this.level().getGameTime();
            if (getSpawnGameTime() <= 0L) {
                int legacyAge = Math.max(0, this.pendingLegacyAgeTicks);
                setSpawnGameTime(Math.max(1L, nowTime - legacyAge));
                this.pendingLegacyAgeTicks = -1;
            }
            if (this.entityData.get(DATA_FALL_START_TIME) <= 0L) {
                double groundY = SmokeCloudGeometryHelper.findGroundSurfaceBelow(this.level(), this.getX(), this.getY(), this.getZ());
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
            this.nextChokeDamageTick = this.tickCount + SmokeGasHazardHandler.getChokeIntervalTicks(gasProfile);
            SmokeGasHazardHandler.tickCloudChokeDamage(this);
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
        double groundY = SmokeCloudGeometryHelper.findGroundSurfaceBelow(this.level(), this.getX(), yNow, this.getZ());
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

    private void tickServerSmokeMechanics() {
        float opacity = getCurrentOpacity();
        if (opacity <= 0.12F) {
            return;
        }
        float radius = getCurrentRadius();
        Vec3 center = getCloudCenter();
        double rSq = (double) radius * (double) radius;
        SmokeCloudGeometryHelper.tickServerFireAndMobOcclusion(this, radius, center, rSq);
        SmokeGasHazardHandler.tickCloudGasEffects(this, radius, center, rSq);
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

    // ==================== Forge 事件订阅：统一门面分派至专用处理器 ====================

    @SubscribeEvent
    public static void onLivingChangeTarget(LivingChangeTargetEvent event) {
        SmokeCloudGeometryHelper.handleLivingChangeTarget(event);
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof Level level && !level.isClientSide) {
            clearServerCache(level);
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        SmokeGasHazardHandler.handlePlayerTick(event);
    }

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        SmokeGasHazardHandler.handleLivingTick(event);
    }

    @SubscribeEvent
    public static void onItemUseFinish(LivingEntityUseItemEvent.Finish event) {
        SmokeGasHazardHandler.handleItemUseFinish(event);
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        SmokeGasHazardHandler.handlePlayerLoggedOut(event);
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        SmokeGasHazardHandler.handleLivingDeath(event);
    }

    @SubscribeEvent
    public static void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
        SmokeGasHazardHandler.handleEntityLeaveLevel(event);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        SmokeGasHazardHandler.handleServerTick(event);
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
        return SmokeCloudGeometryHelper.isCoveredByExtinguishingSmoke(level, pos);
    }

    /**
     * 判定指定坐标是否处于任意非催泪战术烟幕内。
     */
    public static boolean isInsideNonTearSmoke(Level level, Vec3 pos) {
        return SmokeCloudGeometryHelper.isInsideNonTearSmoke(level, pos);
    }

    /**
     * 判定线段 from -> to 是否被任意非催泪活跃烟幕遮断（用于敌对生物视线与索敌阻断）。
     */
    public static boolean isLineBlockedByAnySmoke(Level level, Vec3 from, Vec3 to) {
        return SmokeCloudGeometryHelper.isLineBlockedByAnySmoke(level, from, to);
    }

    /**
     * 精确线段-球体相交检测：判定视点 from 到目标点 to 的连线是否被任意活跃的抗红外（blocksThermal，含白磷）烟幕遮断。
     * 普通战术烟雾不会阻断热成像。
     */
    public static boolean isLineBlockedByIrSmoke(Level level, Vec3 from, Vec3 to) {
        return SmokeCloudGeometryHelper.isLineBlockedByIrSmoke(level, from, to);
    }

    /**
     * 返回指定眼位坐标处的局部烟幕浓度（0.0 = 无烟，1.0 = 烟幕核心浓雾），含外缘 38% + 1.2 格软平滑过渡带。
     */
    public static float getLocalSmokeDensity(Level level, Vec3 eyePos) {
        return SmokeCloudGeometryHelper.computeSmokeDensity(level, eyePos, false);
    }

    /**
     * 返回指定眼位处非催泪战术烟幕（白烟/彩色烟/黑油烟/抗红外/白磷烟）的局部浓度，用于驱动第一人称烟内全盲遮罩。
     */
    public static float getLocalNonTearSmokeDensity(Level level, Vec3 eyePos) {
        return SmokeCloudGeometryHelper.computeSmokeDensity(level, eyePos, true);
    }

    /**
     * 返回指定眼位处叠加烟幕的加权 RGB 色彩（无烟时返回默认烟雾灰白 0xDFDDD6），与外缘 1.2 格软过渡保持一致。
     */
    public static int getLocalSmokeColorRgb(Level level, Vec3 eyePos) {
        return SmokeCloudGeometryHelper.getLocalSmokeColorRgb(level, eyePos);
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
        return SmokeCloudGeometryHelper.getLocalHazardGasProfile(level, eyePos);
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
