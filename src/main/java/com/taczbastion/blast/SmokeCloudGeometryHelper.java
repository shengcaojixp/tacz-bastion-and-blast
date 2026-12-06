package com.taczbastion.blast;

import com.taczbastion.BastionConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 战术烟幕几何、生命周期曲线、破烟豁口与空间查询助手（纯服务端安全，无任何客户端类依赖）：
 * - 维护双端分表活跃烟幕索引（避免单机集成服下同维度污染）；
 * - 提供扩散/衰减/发烟罐喷烟包络、连续解析重力沉降、冲击波破烟豁口、地形扫码、
 *   普通烟幕灭火、AI 跨烟索敌阻断及本地烟幕浓度/色彩/毒气类型高速查询 API。
 */
final class SmokeCloudGeometryHelper {
    static final float MIN_START_RADIUS = 0.6F;
    static final float EXPAND_TICKS_INSTANT = 7.0F;   // 0.35s explosive snap-expansion
    static final float EXPAND_TICKS_STANDARD = 44.0F; // 2.2s burning canister bloom
    static final float FADE_OUT_TICKS = 50.0F;        // 2.5s fade-out

    private static final int MAX_UNDERGROUND_SCAN_DEPTH = 192;
    private static final double FALL_ACCEL = 0.022D;
    private static final double FALL_TERMINAL_VEL = 0.34D;
    private static final double FALL_TERM_TICKS = FALL_TERMINAL_VEL / FALL_ACCEL; // 15.4545t
    private static final double FALL_TERM_DIST = 0.5D * FALL_ACCEL * FALL_TERM_TICKS * FALL_TERM_TICKS; // 2.62727m

    // 客户端与服务端分表追踪，避免单机集成服下同维度 ResourceKey 互相污染
    private static final Map<ResourceKey<Level>, Set<TacticalSmokeCloudEntity>> SERVER_CLOUDS = new ConcurrentHashMap<>();
    private static final Map<ResourceKey<Level>, Set<TacticalSmokeCloudEntity>> CLIENT_CLOUDS = new ConcurrentHashMap<>();

    private SmokeCloudGeometryHelper() {
    }

    static float computeExpandProgress(float syncedAge, boolean instantBurst) {
        float expandTicks = instantBurst ? EXPAND_TICKS_INSTANT : EXPAND_TICKS_STANDARD;
        float t = Mth.clamp(syncedAge / expandTicks, 0.0F, 1.0F);
        // 瞬爆型采用更激进的三次缓出，呈现爆炸式骤然铺开质感
        return instantBurst
                ? 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t)
                : 1.0F - (1.0F - t) * (1.0F - t);
    }

    static float computeCurrentRadius(float maxRadius, float syncedAge, int durationTicks, boolean instantBurst) {
        float expandTicks = instantBurst ? EXPAND_TICKS_INSTANT : EXPAND_TICKS_STANDARD;
        if (syncedAge < expandTicks) {
            return Mth.lerp(computeExpandProgress(syncedAge, instantBurst), MIN_START_RADIUS, maxRadius);
        }
        float remaining = durationTicks - syncedAge;
        if (remaining < FADE_OUT_TICKS) {
            float fade = Mth.clamp(remaining / FADE_OUT_TICKS, 0.0F, 1.0F);
            return maxRadius * (0.88F + 0.12F * fade);
        }
        return maxRadius;
    }

    static float computeCurrentOpacity(float syncedAge, int durationTicks, boolean instantBurst) {
        if (syncedAge >= durationTicks) {
            return 0.0F;
        }
        float rampTicks = instantBurst ? 2.5F : 14.0F;
        float inAlpha = Mth.clamp((syncedAge + 1.0F) / rampTicks, 0.20F, 1.0F);
        float remaining = durationTicks - syncedAge;
        float outAlpha = remaining < FADE_OUT_TICKS
                ? Mth.clamp(remaining / FADE_OUT_TICKS, 0.0F, 1.0F)
                : 1.0F;
        return inAlpha * outAlpha;
    }

    static float computeCanisterVentIntensity(
            float syncedAge,
            int durationTicks,
            boolean instantBurst,
            boolean isWp,
            GrenadeSpec.GasProfile profile,
            float currentOpacity
    ) {
        if (instantBurst || isWp || profile.isStealthInvisible() || currentOpacity <= 0.05F) {
            return 0.0F;
        }
        float dur = Math.max(80.0F, durationTicks);
        float endTick = dur * 0.72F;
        if (syncedAge >= endTick) {
            return 0.0F;
        }
        float rampIn = Mth.clamp((syncedAge - 18.0F) / 30.0F, 0.0F, 1.0F);
        float steadyEnd = dur * 0.48F;
        float fadeOut = (syncedAge <= steadyEnd)
                ? 1.0F
                : Mth.clamp(1.0F - (syncedAge - steadyEnd) / Math.max(20.0F, endTick - steadyEnd), 0.0F, 1.0F);
        return rampIn * fadeOut;
    }

    static double computeSmoothFallY(double startY, double targetY, double elapsedTicks) {
        if (startY <= targetY + 0.01D) {
            return targetY;
        }
        double t = Math.max(0.0D, elapsedTicks);
        double fallen = (t <= FALL_TERM_TICKS)
                ? (0.5D * FALL_ACCEL * t * t)
                : (FALL_TERM_DIST + FALL_TERMINAL_VEL * (t - FALL_TERM_TICKS));
        return Math.max(targetY, startY - fallen);
    }

    static float computeBreachStrength(float elapsedTicks, int durationTicks, float breachRadius) {
        if (durationTicks <= 0 || breachRadius <= 0.1F) {
            return 0.0F;
        }
        if (elapsedTicks < 0.0F || elapsedTicks >= durationTicks) {
            return 0.0F;
        }
        if (elapsedTicks < 4.0F) {
            float t = Mth.clamp(elapsedTicks / 4.0F, 0.0F, 1.0F);
            float inv = 1.0F - t;
            return 1.0F - inv * inv * inv;
        }
        float holdEnd = durationTicks * 0.36F;
        if (elapsedTicks <= holdEnd) {
            return 1.0F;
        }
        float u = Mth.clamp((elapsedTicks - holdEnd) / Math.max(1.0F, durationTicks - holdEnd), 0.0F, 1.0F);
        return 1.0F - (u * u * (3.0F - 2.0F * u));
    }

    static float computeLocalBreachRetention(
            Vec3 pos,
            double breachX,
            double breachY,
            double breachZ,
            float breachRadius,
            float breachStrength
    ) {
        if (breachStrength <= 0.01F || pos == null || breachRadius <= 0.1F) {
            return 1.0F;
        }
        float outerR = breachRadius * 1.25F;
        float coreR = breachRadius * 0.62F;
        double dx = pos.x - breachX;
        double dy = pos.y - breachY;
        double dz = pos.z - breachZ;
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
        return Mth.clamp(1.0F - hole * breachStrength * 0.97F, 0.03F, 1.0F);
    }

    static float computeRadialFalloff(float dist, float radius) {
        float outerEdge = radius + 1.2F;
        if (dist >= outerEdge) {
            return 0.0F;
        }
        float coreEdge = radius * 0.62F;
        if (dist <= coreEdge) {
            return 1.0F;
        }
        float u = Mth.clamp((outerEdge - dist) / Math.max(0.1F, outerEdge - coreEdge), 0.0F, 1.0F);
        return u * u * (3.0F - 2.0F * u);
    }

    static boolean segmentIntersectsSphere(Vec3 from, Vec3 to, Vec3 center, float radius) {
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

    static boolean isSegmentBreached(
            Vec3 from,
            Vec3 to,
            Vec3 cloudCenter,
            float cloudRadius,
            double breachX,
            double breachY,
            double breachZ,
            float breachRadius,
            float breachStrength
    ) {
        if (from == null || to == null) {
            return false;
        }
        if (breachStrength < 0.42F || breachRadius <= 0.5F) {
            return false;
        }
        Vec3 d = to.subtract(from);
        double lenSq = d.lengthSqr();
        if (lenSq < 1.0E-8D) {
            return computeLocalBreachRetention(from, breachX, breachY, breachZ, breachRadius, breachStrength) < 0.38F;
        }
        Vec3 f = from.subtract(cloudCenter);
        double b = 2.0D * f.dot(d);
        double c = f.lengthSqr() - (double) cloudRadius * (double) cloudRadius;
        double disc = b * b - 4.0D * lenSq * c;
        if (disc < 0.0D) {
            return false;
        }
        double sqrtDisc = Math.sqrt(disc);
        double inv2A = 0.5D / lenSq;
        double t0 = Mth.clamp((-b - sqrtDisc) * inv2A, 0.0D, 1.0D);
        double t1 = Mth.clamp((-b + sqrtDisc) * inv2A, 0.0D, 1.0D);
        float r0 = computeLocalBreachRetention(from.add(d.scale(Mth.lerp(0.25D, t0, t1))), breachX, breachY, breachZ, breachRadius, breachStrength);
        float r1 = computeLocalBreachRetention(from.add(d.scale(Mth.lerp(0.50D, t0, t1))), breachX, breachY, breachZ, breachRadius, breachStrength);
        float r2 = computeLocalBreachRetention(from.add(d.scale(Mth.lerp(0.75D, t0, t1))), breachX, breachY, breachZ, breachRadius, breachStrength);
        return Math.max(r0, Math.max(r1, r2)) < 0.38F;
    }

    static int computeTrimmedDurationTicks(float age, int totalDur, float remainingLifeTrimFraction) {
        if (remainingLifeTrimFraction <= 0.001F) {
            return totalDur;
        }
        float remaining = totalDur - age;
        float minRemaining = FADE_OUT_TICKS + 10.0F;
        if (remaining > minRemaining) {
            int trimTicks = Math.round(remaining * Mth.clamp(remainingLifeTrimFraction, 0.0F, 0.5F));
            int newTotalDur = Math.max(Math.round(age + minRemaining), totalDur - trimTicks);
            if (newTotalDur < totalDur) {
                return newTotalDur;
            }
        }
        return totalDur;
    }

    static void registerActive(TacticalSmokeCloudEntity cloud) {
        Level lvl = cloud.level();
        if (lvl == null) {
            return;
        }
        Map<ResourceKey<Level>, Set<TacticalSmokeCloudEntity>> map = lvl.isClientSide ? CLIENT_CLOUDS : SERVER_CLOUDS;
        map.computeIfAbsent(lvl.dimension(), k -> Collections.newSetFromMap(new ConcurrentHashMap<>())).add(cloud);
    }

    static void unregisterActive(TacticalSmokeCloudEntity cloud) {
        Level lvl = cloud.level();
        if (lvl == null) {
            return;
        }
        Map<ResourceKey<Level>, Set<TacticalSmokeCloudEntity>> map = lvl.isClientSide ? CLIENT_CLOUDS : SERVER_CLOUDS;
        Set<TacticalSmokeCloudEntity> set = map.get(lvl.dimension());
        if (set != null) {
            set.remove(cloud);
        }
    }

    static Set<TacticalSmokeCloudEntity> getCloudsFor(Level level) {
        if (level == null) {
            return Collections.emptySet();
        }
        Map<ResourceKey<Level>, Set<TacticalSmokeCloudEntity>> map = level.isClientSide ? CLIENT_CLOUDS : SERVER_CLOUDS;
        Set<TacticalSmokeCloudEntity> set = map.get(level.dimension());
        return set == null ? Collections.emptySet() : set;
    }

    static void clearClientCache(@Nullable Level level) {
        if (level == null) {
            CLIENT_CLOUDS.clear();
            return;
        }
        CLIENT_CLOUDS.remove(level.dimension());
    }

    static void clearServerClouds(@Nullable Level level) {
        if (level == null) {
            SERVER_CLOUDS.clear();
            return;
        }
        SERVER_CLOUDS.remove(level.dimension());
    }

    static Collection<TacticalSmokeCloudEntity> getClientClouds(Level level) {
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

    static double findGroundSurfaceBelow(Level level, double x, double startY, double z) {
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

    static void applyBlastDispersion(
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

    static void tickServerFireAndMobOcclusion(TacticalSmokeCloudEntity cloud, float radius, Vec3 center, double rSq) {
        int ticks = cloud.tickCount;
        // 1) CS 战术烟幕灭火：仅非催泪、非白磷烟幕在非 NONE 破坏模式且配置开启时扑灭普通燃油/原版火（自动避开白磷与铝热保护火）
        if ((ticks == 2 || ticks == 20 || (ticks % 60) == 0)
                && !cloud.isTearGas() && !cloud.isWp()
                && BastionConfig.isSmokeExtinguishFire()
                && BastionConfig.BLAST_DESTRUCTION_MODE.get() != BastionConfig.BlastDestructionMode.NONE) {
            int extinguished = TacticalFireBlock.extinguishInRadius(cloud.level(), cloud.position(), radius, true);
            if (extinguished > 0 && cloud.level() instanceof ServerLevel serverLevel) {
                float vol = Mth.clamp(1.15F + extinguished * 0.08F, 1.15F, 2.3F);
                serverLevel.playSound(
                        null,
                        cloud.getX(), cloud.getY() + 0.4D, cloud.getZ(),
                        BlastSounds.BLAST_FIRE_EXTINGUISH.get(),
                        SoundSource.BLOCKS,
                        vol,
                        0.92F + cloud.cloudRandom().nextFloat() * 0.16F
                );
                int steamCount = Math.min(26, 8 + extinguished * 2);
                serverLevel.sendParticles(
                        ParticleTypes.CLOUD,
                        cloud.getX(), cloud.getY() + 0.45D, cloud.getZ(),
                        steamCount,
                        radius * 0.45D, 0.35D, radius * 0.45D,
                        0.06D
                );
            }
        }

        // 2) 主动打断非催泪烟幕内与跨烟视线的生物仇恨（配合 LivingChangeTargetEvent 彻底阻止次刻重锁）
        if (!cloud.isTearGas()) {
            AABB mobScanBox = new AABB(center, center).inflate(radius + 18.0D);
            for (Mob mob : cloud.level().getEntitiesOfClass(Mob.class, mobScanBox, Entity::isAlive)) {
                LivingEntity target = mob.getTarget();
                if (target == null) {
                    continue;
                }
                Vec3 mobEye = mob.getEyePosition();
                Vec3 targetEye = target.getEyePosition();
                boolean mobInside = mobEye.distanceToSqr(center) <= rSq && cloud.getLocalBreachRetention(mobEye, 0.0F) >= 0.35F;
                boolean targetInside = targetEye.distanceToSqr(center) <= rSq && cloud.getLocalBreachRetention(targetEye, 0.0F) >= 0.35F;
                boolean lineBlocked = segmentIntersectsSphere(mobEye, targetEye, center, radius) && !cloud.isSegmentBreached(mobEye, targetEye);
                if (mobInside || targetInside || lineBlocked) {
                    mob.setTarget(null);
                    mob.setLastHurtByMob(null);
                }
            }
        }
    }

    static void handleLivingChangeTarget(LivingChangeTargetEvent event) {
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

    @Nullable
    static TacticalSmokeCloudEntity getClosestVentingSmoke(Level level, Vec3 pos) {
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

    static boolean isCoveredByExtinguishingSmoke(Level level, Vec3 pos) {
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

    static boolean isInsideNonTearSmoke(Level level, Vec3 pos) {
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

    static boolean isLineBlockedByAnySmoke(Level level, Vec3 from, Vec3 to) {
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

    static boolean isLineBlockedByIrSmoke(Level level, Vec3 from, Vec3 to) {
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

    static float computeSmokeDensity(Level level, Vec3 eyePos, boolean excludeTearGas) {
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
                float radial = computeRadialFalloff(dist, r);
                float baseScale = gp.isLowProfileMist() ? 0.14F : (cloud.isTearGas() ? 0.60F : 1.0F);
                float retention = cloud.getLocalBreachRetention(eyePos, 0.0F);
                float d = Mth.clamp(radial * opacity * baseScale * retention, 0.0F, 1.0F);
                remainingClear *= (1.0F - d);
            }
        }
        return Mth.clamp(1.0F - remainingClear, 0.0F, 1.0F);
    }

    static int getLocalSmokeColorRgb(Level level, Vec3 eyePos) {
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
                float radial = computeRadialFalloff(dist, r);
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

    static GrenadeSpec.GasProfile getLocalHazardGasProfile(Level level, Vec3 eyePos) {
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
                int prio = SmokeGasHazardHandler.gasPriority(profile);
                if (prio > bestPriority) {
                    bestPriority = prio;
                    best = profile;
                }
            }
        }
        return best;
    }
}
