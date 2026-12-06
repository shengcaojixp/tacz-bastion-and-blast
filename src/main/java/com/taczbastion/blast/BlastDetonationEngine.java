package com.taczbastion.blast;

import com.taczbastion.BastionConfig;
import com.taczbastion.combat.BlastDamageHandler;
import com.taczbastion.entity.BallisticDummyEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.ScaffoldingBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.WebBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 战术爆破引擎（Phase 1 & Phase 2 共享底层）：
 * - 全向爆破（C4 / 压发地雷 / 跳雷空爆 / 绊雷）
 * - 定向扇区爆破（阔剑地雷 "此面向敌" 60° 破片幕）
 * - CQB 定向破门爆破（沿贴附面反方向破门/薄墙并向室内倾泻震爆冲击）
 * - 三高度掩体破片穿透、非生物冲击波推力、连锁殉爆通知与分级地形破坏。
 */
public final class BlastDetonationEngine {
    public static final int MAX_SYMPATHETIC_CHAIN_DEPTH = 6;
    public static final int AUDIO_FLAG_HEAVY_C4 = 0xC40000;

    /**
     * 可被邻近爆破冲击波连锁引爆的已布设爆破实体接口（Phase 2 地雷 / C4 / 绊雷 / 破门条通用）。
     */
    public interface SympatheticExplosive {
        void onSympatheticBlast(Vec3 blastCenter, int nextChainDepth);
    }

    private BlastDetonationEngine() {
    }

    /**
     * 全向球形爆破（支持空爆增益、三高度破片遮挡、温压绕射、外圈气浪、烟幕撕裂与地形分级破坏）。
     */
    public static void detonateOmnidirectional(
            ServerLevel level,
            Vec3 center,
            @Nullable Entity owner,
            @Nullable Entity directEntity,
            float radius,
            float overpressureDmg,
            int shrapnelCount,
            float shrapnelDmg,
            boolean thermobaric,
            float shockMult,
            boolean allowAirburst,
            int sympatheticDepth
    ) {
        detonateOmnidirectional(
                level, center, owner, directEntity,
                radius, overpressureDmg, shrapnelCount, shrapnelDmg,
                thermobaric, shockMult, allowAirburst, sympatheticDepth, true
        );
    }

    public static void detonateOmnidirectional(
            ServerLevel level,
            Vec3 center,
            @Nullable Entity owner,
            @Nullable Entity directEntity,
            float radius,
            float overpressureDmg,
            int shrapnelCount,
            float shrapnelDmg,
            boolean thermobaric,
            float shockMult,
            boolean allowAirburst,
            int sympatheticDepth,
            boolean runBlockDestruction
    ) {
        detonateOmnidirectional(
                level, center, owner, directEntity,
                radius, overpressureDmg, shrapnelCount, shrapnelDmg,
                thermobaric, shockMult, allowAirburst, sympatheticDepth,
                runBlockDestruction, 0
        );
    }

    public static void detonateOmnidirectional(
            ServerLevel level,
            Vec3 center,
            @Nullable Entity owner,
            @Nullable Entity directEntity,
            float radius,
            float overpressureDmg,
            int shrapnelCount,
            float shrapnelDmg,
            boolean thermobaric,
            float shockMult,
            boolean allowAirburst,
            int sympatheticDepth,
            boolean runBlockDestruction,
            int audioFlags
    ) {
        if (level == null || center == null) {
            return;
        }
        float effRadius = Math.max(1.0f, radius * BastionConfig.getExplosiveRadiusScale());
        float effOverpressure = Math.max(0.0f, overpressureDmg * BastionConfig.getExplosiveDamageScale());
        int effShrapnelCount = shrapnelCount > 0
                ? Math.max(0, Math.round(shrapnelCount * BastionConfig.getExplosiveShrapnelCountScale()))
                : 0;
        float effShrapnelDmg = Math.max(0.0f, shrapnelDmg * BastionConfig.getExplosiveDamageScale());

        BlastNetwork.sendEffectNear(
                level, center.x, center.y, center.z,
                165.0D,
                thermobaric ? BlastNetwork.EFFECT_THERMOBARIC : BlastNetwork.EFFECT_EXPLOSION,
                effRadius,
                thermobaric ? 2.6f : 1.5f,
                audioFlags
        );

        applyOmnidirectionalDamage(
                level, center, owner, directEntity,
                effRadius, effOverpressure, effShrapnelCount, effShrapnelDmg,
                thermobaric, shockMult, allowAirburst, false
        );
        applyNonLivingShockwave(
                level, center, directEntity, effRadius,
                thermobaric, false, false, shockMult, sympatheticDepth
        );
        TacticalSmokeCloudEntity.applyBlastDispersion(level, center, effRadius, thermobaric, false);
        if (runBlockDestruction) {
            applyBlockDestruction(level, center, effRadius, thermobaric, owner);
        }
    }

    public static void applyOmnidirectionalDamage(
            ServerLevel level,
            Vec3 center,
            @Nullable Entity owner,
            @Nullable Entity directEntity,
            float radius,
            float overpressureBase,
            int shrapnelSpecCount,
            float shrapnelDmg,
            boolean thermobaric,
            float shockMult,
            boolean allowAirburst,
            boolean igniteHitTargets
    ) {
        double scanRadius = radius * 1.65D;

        boolean airburstEnabled = allowAirburst && BastionConfig.isAirburstEnabled();
        double agl = 0.0D;
        boolean isAirburst = false;
        float aglMult = 1.00f;
        float shrapnelRadiusMult = 1.00f;
        float machStemBonus = 1.00f;
        double maxVerticalDrop = scanRadius;

        if (airburstEnabled) {
            double solidGroundY = ThrownGrenadeEntity.findSolidGroundBelow(level, center.x, center.y, center.z, 48);
            agl = Double.isFinite(solidGroundY) ? Math.max(0.0D, center.y - solidGroundY) : 0.0D;
            isAirburst = agl >= 1.1D;
            float goldenBonus = BastionConfig.getAirburstDamageBonus();

            if (agl < 0.8D) {
                aglMult = 0.86f;
            } else if (agl < 1.5D) {
                aglMult = Mth.lerp((float) ((agl - 0.8D) / 0.7D), 0.86f, goldenBonus);
            } else if (agl <= 6.5D) {
                aglMult = goldenBonus;
            } else {
                aglMult = Mth.lerp(Mth.clamp((float) ((agl - 6.5D) / 18.0D), 0.0f, 1.0f),
                        goldenBonus, Math.min(goldenBonus, 0.78f));
            }

            shrapnelRadiusMult = isAirburst
                    ? Mth.lerp(Mth.clamp((float) ((agl - 6.5D) / 12.0D), 0.0f, 1.0f), 1.15f, 1.00f)
                    : 1.00f;
            machStemBonus = (agl >= 1.2D && agl <= 4.5D) ? 1.10f : 1.00f;
            maxVerticalDrop = Math.max(scanRadius, radius * BastionConfig.getAirburstMaxVerticalDropScale());
        }

        float shrapnelRadius = radius * shrapnelRadiusMult;
        int maxShrapnelHits = Math.max(1, Math.min(54, Math.round(18.0f * BastionConfig.getExplosiveShrapnelCountScale())));

        AABB scanBox = new AABB(
                center.x - scanRadius, center.y - maxVerticalDrop, center.z - scanRadius,
                center.x + scanRadius, center.y + scanRadius, center.z + scanRadius
        );
        List<LivingEntity> nearby = level.getEntitiesOfClass(
                LivingEntity.class,
                scanBox,
                e -> e.isAlive() && !e.isSpectator()
        );

        float tinnitusScale = BastionConfig.getGrenadeExplosionTinnitusScale();
        for (LivingEntity victim : nearby) {
            Vec3 victimCenter = victim.getBoundingBox().getCenter();
            double dx = victimCenter.x - center.x;
            double dz = victimCenter.z - center.z;
            double horizDist = Math.hypot(dx, dz);
            double dy = center.y - victimCenter.y;
            double dist3D = center.distanceTo(victimCenter);

            boolean inOverpressureRange = dist3D <= radius + 0.5D;
            double shrapnelEffDist = (isAirburst && dy > 0.6D) ? Math.hypot(horizDist, dy * 0.42D) : dist3D;
            boolean inShrapnelRange = shrapnelSpecCount > 0
                    && shrapnelEffDist <= shrapnelRadius + 0.5D
                    && (!isAirburst || dy <= maxVerticalDrop);

            boolean damagedByCore = false;
            if (inOverpressureRange || inShrapnelRange) {
                float exposureRatio = computeThreeHeightExposure(level, center, victim, directEntity);
                float overpressure = 0.0f;
                if (inOverpressureRange) {
                    float coverMult = computeOverpressureCoverFactor(exposureRatio, thermobaric);
                    float falloff3D = Mth.clamp(1.0f - (float) (dist3D / radius), 0.0f, 1.0f);
                    overpressure = overpressureBase * (float) Math.pow(falloff3D, 1.05) * coverMult * machStemBonus;
                }

                int hits = 0;
                if (inShrapnelRange && exposureRatio > 0.0f) {
                    float shrapnelFalloff = Mth.clamp(1.0f - (float) (shrapnelEffDist / shrapnelRadius), 0.0f, 1.0f);
                    if (shrapnelFalloff > 0.0f) {
                        hits = Math.max(1, Math.min(maxShrapnelHits, Math.round(
                                (shrapnelSpecCount / 11.0f) * (float) Math.pow(shrapnelFalloff, 0.78) * exposureRatio * aglMult
                        )));
                    }
                }

                if (overpressure > 0.15f || hits > 0) {
                    BlastDamageHandler.applyGrenadeBlast(
                            victim, center, owner, directEntity,
                            overpressure, hits, shrapnelDmg, thermobaric, shockMult
                    );
                    if (igniteHitTargets && !(victim instanceof BallisticDummyEntity)) {
                        victim.setSecondsOnFire(4);
                    }
                    damagedByCore = true;
                }
            }

            if (!damagedByCore && dist3D > radius && dist3D <= scanRadius) {
                float exposureRatio = computeThreeHeightExposure(level, center, victim, directEntity);
                float outerSpan = Math.max(0.5f, (float) scanRadius - radius);
                float outerFactor = Mth.clamp(1.0f - (float) ((dist3D - radius) / outerSpan), 0.0f, 1.0f)
                        * computeOverpressureCoverFactor(exposureRatio, thermobaric);
                if (outerFactor > 0.15f) {
                    BlastDamageHandler.applyOuterShockwavePush(victim, center, outerFactor * shockMult, thermobaric);
                }
            }

            if (tinnitusScale > 0.001f && victim instanceof ServerPlayer sp && dist3D <= scanRadius) {
                float distFactor = Mth.clamp(1.0f - (float) (dist3D / scanRadius), 0.0f, 1.0f);
                float concussiveMult = thermobaric ? 1.35f : (shockMult > 1.15f ? 1.20f : 0.85f);
                float intensity = Mth.clamp(distFactor * concussiveMult * tinnitusScale, 0.0f, 1.0f);
                if (intensity > 0.12f) {
                    float duration = (thermobaric ? 5.0f : 3.2f) * intensity;
                    BlastNetwork.sendEffectToPlayer(
                            sp, BlastNetwork.EFFECT_TINNITUS,
                            center.x, center.y, center.z,
                            intensity, duration, 0
                    );
                }
            }
        }
    }

    /**
     * 前向 3D 定向扇区爆破（用于阔剑地雷 "此面向敌" 弧形破片幕）：
     * - 扇区前方按 3D 夹角与距离倾泻极高密度破片；
     * - 地雷后方仅在贴近背爆半径（backBlastRadius）内受轻微气浪冲击，后方人员相对安全。
     */
    public static void detonateDirectionalCone(
            ServerLevel level,
            Vec3 origin,
            Vec3 forwardDir,
            float halfAngleDeg,
            float range,
            @Nullable Entity owner,
            @Nullable Entity directEntity,
            float overpressureDmg,
            int shrapnelCount,
            float shrapnelDmg,
            float shockMult,
            float backBlastRadius,
            int sympatheticDepth
    ) {
        detonateDirectionalCone(
                level, origin, forwardDir, halfAngleDeg, range, owner, directEntity,
                overpressureDmg, shrapnelCount, shrapnelDmg, shockMult, backBlastRadius,
                sympatheticDepth, true
        );
    }

    public static void detonateDirectionalCone(
            ServerLevel level,
            Vec3 origin,
            Vec3 forwardDir,
            float halfAngleDeg,
            float range,
            @Nullable Entity owner,
            @Nullable Entity directEntity,
            float overpressureDmg,
            int shrapnelCount,
            float shrapnelDmg,
            float shockMult,
            float backBlastRadius,
            int sympatheticDepth,
            boolean runBlockDestruction
    ) {
        detonateDirectionalCone(
                level, origin, forwardDir, halfAngleDeg, range, owner, directEntity,
                overpressureDmg, shrapnelCount, shrapnelDmg, shockMult, backBlastRadius,
                sympatheticDepth, runBlockDestruction, 0
        );
    }

    public static void detonateDirectionalCone(
            ServerLevel level,
            Vec3 origin,
            Vec3 forwardDir,
            float halfAngleDeg,
            float range,
            @Nullable Entity owner,
            @Nullable Entity directEntity,
            float overpressureDmg,
            int shrapnelCount,
            float shrapnelDmg,
            float shockMult,
            float backBlastRadius,
            int sympatheticDepth,
            boolean runBlockDestruction,
            int audioFlags
    ) {
        if (level == null || origin == null || forwardDir == null) {
            return;
        }
        Vec3 fwd = forwardDir.lengthSqr() > 1.0E-5 ? forwardDir.normalize() : new Vec3(0.0D, 0.0D, -1.0D);
        float effRange = Math.max(2.0f, range * BastionConfig.getExplosiveRadiusScale());
        float effOverpressure = Math.max(0.0f, overpressureDmg * BastionConfig.getExplosiveDamageScale());
        int effShrapnelCount = shrapnelCount > 0
                ? Math.max(0, Math.round(shrapnelCount * BastionConfig.getExplosiveShrapnelCountScale()))
                : 0;
        float effShrapnelDmg = Math.max(0.0f, shrapnelDmg * BastionConfig.getExplosiveDamageScale());

        Vec3 visualCenter = origin.add(fwd.scale(0.85D));
        BlastNetwork.sendEffectNear(
                level, visualCenter.x, visualCenter.y, visualCenter.z,
                165.0D, BlastNetwork.EFFECT_EXPLOSION,
                Math.min(18.0f, effRange * 0.65f), 1.4f, audioFlags
        );

        // 向前方扇区喷射定向破片火花粒子束
        for (int i = 0; i < 28; i++) {
            double spreadScale = Math.tan(Math.toRadians(Math.min(55.0f, halfAngleDeg))) * 0.85D;
            Vec3 ray = fwd.add(
                    (level.random.nextDouble() - 0.5D) * spreadScale,
                    (level.random.nextDouble() - 0.35D) * spreadScale * 0.65D,
                    (level.random.nextDouble() - 0.5D) * spreadScale
            ).normalize();
            level.sendParticles(
                    (i & 1) == 0 ? ParticleTypes.FLAME : ParticleTypes.CAMPFIRE_COSY_SMOKE,
                    origin.x + ray.x * 0.6D, origin.y + 0.15D + ray.y * 0.4D, origin.z + ray.z * 0.6D,
                    1, ray.x * 0.45D, ray.y * 0.25D, ray.z * 0.45D, 0.18D
            );
        }

        double cosHalf = Math.cos(Math.toRadians(Mth.clamp(halfAngleDeg, 5.0f, 88.0f)));
        int maxHits = Math.max(1, Math.min(48, Math.round(22.0f * BastionConfig.getExplosiveShrapnelCountScale())));
        AABB scanBox = new AABB(origin, origin).inflate(effRange + 2.0D);
        List<LivingEntity> candidates = level.getEntitiesOfClass(
                LivingEntity.class, scanBox, e -> e.isAlive() && !e.isSpectator()
        );

        float tinnitusScale = BastionConfig.getGrenadeExplosionTinnitusScale();
        for (LivingEntity victim : candidates) {
            Vec3 victimCenter = victim.getBoundingBox().getCenter();
            Vec3 toVictim = victimCenter.subtract(origin);
            double dist = toVictim.length();
            if (dist > effRange) {
                continue;
            }
            Vec3 toNorm = dist > 1.0E-4D ? toVictim.scale(1.0D / dist) : fwd;
            double dot = toNorm.dot(fwd);
            boolean inCone = dot >= cosHalf;
            boolean inBackBlast = !inCone && dist <= backBlastRadius;
            if (!inCone && !inBackBlast) {
                continue;
            }

            float exposure = computeThreeHeightExposure(level, origin, victim, directEntity);
            if (inCone) {
                if (exposure <= 0.0f && dist > 2.5D) {
                    continue;
                }
                float falloff = Mth.clamp(1.0f - (float) (dist / effRange), 0.0f, 1.0f);
                float angularFocus = Mth.clamp((float) ((dot - cosHalf) / Math.max(0.05D, 1.0D - cosHalf)), 0.15f, 1.0f);
                float op = effOverpressure * (float) Math.pow(falloff, 1.15D) * (0.65f + 0.35f * angularFocus)
                        * computeOverpressureCoverFactor(exposure, false);
                int hits = 0;
                if (effShrapnelCount > 0 && exposure > 0.0f && falloff > 0.0f) {
                    hits = Math.max(1, Math.min(maxHits, Math.round(
                            (effShrapnelCount / 8.0f) * (float) Math.pow(falloff, 0.65D) * (0.55f + 0.45f * angularFocus) * exposure
                    )));
                }
                if (op > 0.15f || hits > 0) {
                    BlastDamageHandler.applyGrenadeBlast(
                            victim, origin, owner, directEntity,
                            op, hits, effShrapnelDmg, false, shockMult
                    );
                }
            } else {
                // 背爆泄压安全区：仅极近距轻微超压与推力，无杀伤破片
                float backFactor = Mth.clamp(1.0f - (float) (dist / Math.max(0.5f, backBlastRadius)), 0.0f, 1.0f);
                float backOp = Math.min(4.5f, effOverpressure * 0.14f) * backFactor * computeOverpressureCoverFactor(exposure, false);
                if (backOp > 0.25f) {
                    BlastDamageHandler.applyGrenadeBlast(
                            victim, origin, owner, directEntity,
                            backOp, 0, 0.0f, false, 0.55f
                    );
                }
            }

            if (tinnitusScale > 0.001f && victim instanceof ServerPlayer sp && dist <= Math.min(26.0D, effRange)) {
                float distFactor = Mth.clamp(1.0f - (float) (dist / Math.min(26.0D, effRange)), 0.0f, 1.0f);
                float tint = Mth.clamp(distFactor * (inCone ? 0.95f : 0.45f) * tinnitusScale, 0.0f, 1.0f);
                if (tint > 0.12f) {
                    BlastNetwork.sendEffectToPlayer(sp, BlastNetwork.EFFECT_TINNITUS,
                            origin.x, origin.y, origin.z, tint, 2.8f * tint, 0);
                }
            }
        }

        // 前方扇区破烟与非生物推进/殉爆
        Vec3 breachPoint = origin.add(fwd.scale(Math.min(6.0D, effRange * 0.30D)));
        TacticalSmokeCloudEntity.applyBlastDispersion(level, breachPoint, Math.min(14.0f, effRange * 0.45f), false, false);
        applyNonLivingShockwave(level, breachPoint, directEntity, Math.min(11.0f, effRange * 0.42f), false, false, false, shockMult, sympatheticDepth);
        if (runBlockDestruction) {
            applyBlockDestruction(level, origin.add(fwd.scale(0.65D)), Math.min(8.5f, effRange * 0.35f), false, owner);
        }
    }

    /**
     * CQB 定向破门爆破条：
     * - 贴附面（attachedFace）一侧的操作员安全，仅对背面（attachedFace.getOpposite()）门窗/墙体进行定向破障，
     *   并向室内 65° 锥角喷射震荡超压与可选闪光震撼（PBC-18）。
     */
    public static void detonateBreachCharge(
            ServerLevel level,
            BlockPos attachedBlockPos,
            Direction attachedFace,
            @Nullable Entity owner,
            @Nullable Entity directEntity,
            float interiorRange,
            float overpressureDmg,
            boolean includeFlash,
            int breachPowerTier
    ) {
        if (level == null || attachedBlockPos == null || attachedFace == null) {
            return;
        }
        Direction interiorDir = attachedFace.getOpposite();
        Vec3 frontOrigin = Vec3.atCenterOf(attachedBlockPos).add(Vec3.atLowerCornerOf(attachedFace.getNormal()).scale(0.55D));
        Vec3 interiorOrigin = Vec3.atCenterOf(attachedBlockPos).add(Vec3.atLowerCornerOf(interiorDir.getNormal()).scale(0.75D));
        Vec3 interiorFwd = Vec3.atLowerCornerOf(interiorDir.getNormal());

        BlastNetwork.sendEffectNear(
                level, interiorOrigin.x, interiorOrigin.y, interiorOrigin.z,
                165.0D, BlastNetwork.EFFECT_EXPLOSION,
                Math.max(5.5f, interiorRange * 0.85f), 1.35f, AUDIO_FLAG_HEAVY_C4
        );

        // 1) 定向破障（遵守 BLAST_DESTRUCTION_MODE 与 ORDNANCE_TERRAIN_DESTRUCTION）
        applyDirectionalBreachBlocks(level, attachedBlockPos, interiorDir, breachPowerTier, includeFlash, owner);

        // 2) 向室内 65° 锥区释放定向超压震荡（贴附面外侧操作员免受室内破障冲击，仅极近贴脸留有轻微后坐震感）
        float effRange = Math.max(3.0f, interiorRange * BastionConfig.getExplosiveRadiusScale());
        float effOp = Math.max(0.0f, overpressureDmg * BastionConfig.getExplosiveDamageScale());
        double cosCone = Math.cos(Math.toRadians(65.0D));

        AABB scanBox = new AABB(interiorOrigin, interiorOrigin).inflate(effRange + 2.0D);
        List<LivingEntity> candidates = level.getEntitiesOfClass(
                LivingEntity.class, scanBox, e -> e.isAlive() && !e.isSpectator()
        );
        float tinnitusScale = BastionConfig.getGrenadeExplosionTinnitusScale();
        float flashScale = BastionConfig.getFlashbangIntensityScale();

        for (LivingEntity victim : candidates) {
            Vec3 vc = victim.getBoundingBox().getCenter();
            Vec3 fromWallCenter = vc.subtract(Vec3.atCenterOf(attachedBlockPos));
            double alongInterior = fromWallCenter.dot(interiorFwd);
            double dist = vc.distanceTo(interiorOrigin);
            if (dist > effRange) {
                continue;
            }
            if (alongInterior < -0.15D) {
                // 在贴附面安全侧：仅保留极轻微耳鸣感（提示引爆），不受伤害与击飞
                if (tinnitusScale > 0.001f && victim instanceof ServerPlayer sp && dist < 4.5D) {
                    BlastNetwork.sendEffectToPlayer(sp, BlastNetwork.EFFECT_TINNITUS,
                            frontOrigin.x, frontOrigin.y, frontOrigin.z, 0.22f * tinnitusScale, 0.9f, 0);
                }
                continue;
            }
            Vec3 toNorm = dist > 1.0E-4D ? vc.subtract(interiorOrigin).scale(1.0D / dist) : interiorFwd;
            if (toNorm.dot(interiorFwd) < cosCone && dist > 1.6D) {
                continue;
            }
            float exposure = computeThreeHeightExposure(level, interiorOrigin, victim, directEntity);
            if (exposure <= 0.0f && dist > 2.0D) {
                continue;
            }
            float falloff = Mth.clamp(1.0f - (float) (dist / effRange), 0.0f, 1.0f);
            float op = effOp * (float) Math.pow(falloff, 1.05D) * computeOverpressureCoverFactor(exposure, true);
            if (op > 0.20f) {
                BlastDamageHandler.applyGrenadeBlast(
                        victim, interiorOrigin, owner, directEntity,
                        op, 0, 0.0f, true, 1.25f
                );
            }
            if (tinnitusScale > 0.001f && victim instanceof ServerPlayer sp) {
                float tint = Mth.clamp(falloff * 0.95f * tinnitusScale, 0.12f, 1.0f);
                BlastNetwork.sendEffectToPlayer(sp, BlastNetwork.EFFECT_TINNITUS,
                        interiorOrigin.x, interiorOrigin.y, interiorOrigin.z, tint, 3.0f * tint, 0);
            }
            if (includeFlash && flashScale > 0.001f) {
                if (victim instanceof ServerPlayer sp) {
                    Vec3 toOrigin = interiorOrigin.subtract(sp.getEyePosition());
                    double dot = toOrigin.lengthSqr() > 1.0E-5 ? sp.getLookAngle().normalize().dot(toOrigin.normalize()) : 1.0;
                    float facing = dot > 0.0 ? Mth.lerp((float) dot, 0.55f, 1.0f) : 0.42f;
                    float fInt = Mth.clamp(falloff * facing * flashScale, 0.0f, 1.0f);
                    if (fInt >= 0.10f) {
                        BlastNetwork.sendEffectToPlayer(sp, BlastNetwork.EFFECT_FLASHBANG,
                                interiorOrigin.x, interiorOrigin.y, interiorOrigin.z, fInt, 4.2f * fInt, 0);
                    }
                } else if (victim instanceof Mob mob) {
                    int ticks = Math.max(40, Math.round(90.0f * falloff));
                    mob.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, ticks, 0));
                    mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, 2));
                    mob.setTarget(null);
                }
            }
        }

        if (includeFlash) {
            level.sendParticles(ParticleTypes.FLASH, interiorOrigin.x, interiorOrigin.y, interiorOrigin.z, 1, 0, 0, 0, 0);
        }
        TacticalSmokeCloudEntity.applyBlastDispersion(level, interiorOrigin, effRange * 0.85f, true, false);
        applyNonLivingShockwave(level, interiorOrigin, directEntity, effRange * 0.85f, true, false, false, 1.25f, MAX_SYMPATHETIC_CHAIN_DEPTH);
    }

    private static void applyDirectionalBreachBlocks(
            ServerLevel level,
            BlockPos anchor,
            Direction interiorDir,
            int breachPowerTier,
            boolean includeFlash,
            @Nullable Entity owner
    ) {
        BastionConfig.BlastDestructionMode mode = BastionConfig.BLAST_DESTRUCTION_MODE.get();
        if (mode == BastionConfig.BlastDestructionMode.NONE) {
            return;
        }
        boolean allowStruct = (mode == BastionConfig.BlastDestructionMode.FULL)
                || BastionConfig.isOrdnanceTerrainDestructionEnabled();
        boolean heavyCutter = breachPowerTier >= 2 && !includeFlash;
        int depthMax;
        float maxRes;
        if (mode == BastionConfig.BlastDestructionMode.FULL) {
            depthMax = 4;
            maxRes = 12.0f;
        } else if (!allowStruct) {
            depthMax = (breachPowerTier >= 2) ? 2 : 1;
            maxRes = (breachPowerTier >= 2) ? 6.5f : 4.0f;
        } else if (heavyCutter) {
            // KZ-6 聚能切线装药：强力破厚砖石/混凝土墙体（深 4~5 格，破坏范围 2×）
            depthMax = 4;
            maxRes = 10.0f;
        } else if (breachPowerTier >= 2) {
            // PBC-18 复合破门震爆条：破重门窗与双层砖石墙（深 2~3 格）
            depthMax = 2;
            maxRes = 8.0f;
        } else {
            // M11 速破门框条：迅速炸开木门、原木与双层轻型隔墙（深 2 格）
            depthMax = 2;
            maxRes = 6.0f;
        }

        Direction[] perpAxes = switch (interiorDir.getAxis()) {
            case X -> new Direction[]{Direction.NORTH, Direction.UP};
            case Y -> new Direction[]{Direction.EAST, Direction.SOUTH};
            case Z -> new Direction[]{Direction.EAST, Direction.UP};
        };

        BlastBreakBudget budget = new BlastBreakBudget();
        for (int depth = 0; depth <= depthMax; depth++) {
            for (int u = -2; u <= 2; u++) {
                for (int v = -2; v <= 2; v++) {
                    if (depth == 0 && (Math.abs(u) + Math.abs(v) > 3)) {
                        continue;
                    }
                    if (depth == 1 && (Math.abs(u) > 1 || Math.abs(v) > 1)) {
                        continue;
                    }
                    if (depth == 2 && ((heavyCutter || mode == BastionConfig.BlastDestructionMode.FULL)
                            ? (Math.abs(u) > 1 || Math.abs(v) > 1)
                            : (Math.abs(u) + Math.abs(v) > 1))) {
                        continue;
                    }
                    if (depth == 3 && (Math.abs(u) + Math.abs(v) > 1)) {
                        continue;
                    }
                    if (depth >= 4 && (u != 0 || v != 0)) {
                        continue;
                    }
                    BlockPos target = anchor
                            .relative(interiorDir, depth)
                            .relative(perpAxes[0], u)
                            .relative(perpAxes[1], v);
                    if (!level.isLoaded(target)) {
                        continue;
                    }
                    BlockState state = level.getBlockState(target);
                    boolean isDoorOrTrapdoor = state.getBlock() instanceof DoorBlock
                            || state.getBlock() instanceof TrapDoorBlock
                            || state.is(BlockTags.DOORS)
                            || state.is(BlockTags.TRAPDOORS);
                    boolean isDoorOrSoft = isDoorOrTrapdoor || isTacticalSoftBlock(state);
                    if (!canSafelyDestroyBlock(level, target, state, maxRes)) {
                        continue;
                    }
                    boolean innerThreeCross = Math.abs(u) + Math.abs(v) <= 2;
                    if (mode == BastionConfig.BlastDestructionMode.FULL || allowStruct) {
                        if (depth == 0 || innerThreeCross || isDoorOrSoft) {
                            boolean drop = !isDoorOrSoft && level.random.nextFloat() < 0.30f;
                            destroyBlastBlock(level, target, drop, owner, budget);
                        }
                    } else {
                        boolean isStructuralBreach = breachPowerTier >= 2 && depth == 0 && innerThreeCross
                                && state.getBlock().getExplosionResistance() <= maxRes;
                        boolean isWoodCover = state.is(BlockTags.PLANKS)
                                || state.is(BlockTags.LOGS)
                                || state.is(BlockTags.FENCES)
                                || state.is(BlockTags.FENCE_GATES);
                        if (isDoorOrSoft || isWoodCover || isStructuralBreach) {
                            destroyBlastBlock(level, target, false, owner, budget);
                        }
                    }
                }
            }
        }
    }

    /**
     * 非生物实体冲击波推进与连锁殉爆（与一期 {@link ThrownGrenadeEntity} 共用逻辑）。
     */
    public static void applyNonLivingShockwave(
            ServerLevel level,
            Vec3 center,
            @Nullable Entity directEntity,
            float radius,
            boolean thermobaric,
            boolean isWp,
            boolean isFlash,
            float shockMult,
            int sympatheticChainDepth
    ) {
        if (!BastionConfig.isShockwaveAffectsEntities()) {
            return;
        }
        float knockbackScale = BastionConfig.getExplosiveKnockbackScale();
        boolean allowPush = knockbackScale > 0.001f;
        boolean allowSymp = !isFlash && BastionConfig.isGrenadeSympatheticDetonation()
                && sympatheticChainDepth < MAX_SYMPATHETIC_CHAIN_DEPTH;
        if (!allowPush && !allowSymp) {
            return;
        }

        double shockRadius;
        double baseImpulse;
        if (isFlash) {
            shockRadius = 3.2D;
            baseImpulse = 0.24D;
        } else if (thermobaric) {
            shockRadius = radius * 1.45D;
            baseImpulse = 1.28D;
        } else if (shockMult > 1.15f) {
            shockRadius = radius * 1.32D;
            baseImpulse = 1.06D;
        } else if (isWp) {
            shockRadius = radius * 0.95D;
            baseImpulse = 0.62D;
        } else {
            shockRadius = radius * 1.22D;
            baseImpulse = 0.90D;
        }

        AABB shockBox = new AABB(center, center).inflate(shockRadius);
        List<Entity> candidates = level.getEntitiesOfClass(
                Entity.class,
                shockBox,
                e -> e != directEntity && e.isAlive()
                        && !(e instanceof LivingEntity)
                        && !(e instanceof TacticalSmokeCloudEntity)
                        && !(e instanceof IncendiaryPoolEntity)
        );
        if (candidates.isEmpty()) {
            return;
        }

        for (Entity e : candidates) {
            if (e instanceof HangingEntity || e instanceof AreaEffectCloud
                    || e instanceof Marker || e instanceof Display || e instanceof Interaction) {
                continue;
            }
            Vec3 targetPos = e.getBoundingBox().getCenter();
            Vec3 delta = targetPos.subtract(center);
            double dist = delta.length();
            if (dist > shockRadius) {
                continue;
            }

            float rayTrans = computeShrapnelRayTransmission(level, center, targetPos.add(0.0D, 0.08D, 0.0D), directEntity);
            if (e instanceof SympatheticExplosive symp) {
                if (allowSymp) {
                    tryTriggerSympatheticEntity(symp, center, dist, rayTrans, thermobaric, sympatheticChainDepth + 1);
                }
                continue;
            }

            float coverMult = (rayTrans <= 0.01f && !thermobaric)
                    ? 0.10f
                    : computeOverpressureCoverFactor(rayTrans, thermobaric);

            Vec3 dir;
            if (dist >= 0.06D) {
                dir = delta.scale(1.0D / dist);
            } else {
                double ang = level.random.nextDouble() * Math.PI * 2.0D;
                dir = new Vec3(Math.cos(ang), 0.35D, Math.sin(ang)).normalize();
            }

            double falloff = Mth.clamp(1.0D - dist / shockRadius, 0.0D, 1.0D);
            double power = Math.pow(falloff, 0.85D) * coverMult * baseImpulse * knockbackScale;

            if (e instanceof ThrownGrenadeEntity other) {
                other.handleNearbyBlast(center, dist, dir, rayTrans, power, allowPush, allowSymp, thermobaric, sympatheticChainDepth);
                continue;
            }

            if (!allowPush) {
                continue;
            }

            if (e instanceof ItemEntity item) {
                if (power > 0.04D) {
                    double itemPower = Math.min(1.25D, power * 0.95D);
                    double vy = Mth.clamp(Math.max(dir.y * itemPower, 0.18D + itemPower * 0.34D), 0.14D, 0.62D);
                    Vec3 next = item.getDeltaMovement().add(dir.x * itemPower, vy, dir.z * itemPower);
                    double lenSq = next.lengthSqr();
                    if (lenSq > 1.45D * 1.45D) {
                        next = next.scale(1.45D / Math.sqrt(lenSq));
                    }
                    item.setOnGround(false);
                    item.setDeltaMovement(next);
                    item.hasImpulse = true;
                    item.hurtMarked = true;
                }
            } else if (e instanceof Projectile proj) {
                if (proj instanceof AbstractArrow arrow && arrow.onGround()) {
                    continue;
                }
                if (power > 0.05D) {
                    Vec3 pushVec = dir.scale(power * 0.95D).add(0.0D, Math.min(0.38D, power * 0.25D), 0.0D);
                    proj.setDeltaMovement(proj.getDeltaMovement().add(pushVec));
                    proj.hasImpulse = true;
                    proj.hurtMarked = true;
                }
            } else if (e instanceof Boat || e instanceof AbstractMinecart || e instanceof PrimedTnt
                    || e instanceof FallingBlockEntity || e instanceof ExperienceOrb) {
                double weightMult = (e instanceof Boat || e instanceof AbstractMinecart)
                        ? 0.52D
                        : ((e instanceof PrimedTnt) ? 0.88D : 0.92D);
                double mp = power * weightMult;
                if (mp > 0.04D) {
                    double vy = Mth.clamp(Math.max(dir.y * mp, 0.12D + mp * 0.28D), 0.10D, 0.52D);
                    e.setDeltaMovement(e.getDeltaMovement().add(dir.x * mp, vy, dir.z * mp));
                    e.hasImpulse = true;
                    e.hurtMarked = true;
                }
            }
        }
    }

    public static void tryTriggerSympatheticEntity(
            SympatheticExplosive target,
            Vec3 blastCenter,
            double dist,
            float rayTrans,
            boolean thermobaric,
            int nextChainDepth
    ) {
        if (target == null || nextChainDepth > MAX_SYMPATHETIC_CHAIN_DEPTH) {
            return;
        }
        double threshold = thermobaric ? 2.8D : 2.1D;
        if (dist <= threshold && (rayTrans > 0.45f || (thermobaric && dist <= 1.25D))) {
            target.onSympatheticBlast(blastCenter, nextChainDepth);
        }
    }

    public static float computeThreeHeightExposure(
            ServerLevel level,
            Vec3 center,
            LivingEntity victim,
            @Nullable Entity clipIgnore
    ) {
        AABB bb = victim.getBoundingBox();
        if (bb.inflate(0.15).contains(center)) {
            return 1.0f;
        }
        double cx = (bb.minX + bb.maxX) * 0.5;
        double cz = (bb.minZ + bb.maxZ) * 0.5;
        Vec3 feet = new Vec3(cx, Mth.lerp(0.18, bb.minY, bb.maxY), cz);
        Vec3 chest = bb.getCenter();
        Vec3 head = victim.getEyePosition();

        float sum = computeShrapnelRayTransmission(level, center, feet, clipIgnore)
                + computeShrapnelRayTransmission(level, center, chest, clipIgnore)
                + computeShrapnelRayTransmission(level, center, head, clipIgnore);
        return Mth.clamp(sum / 3.0f, 0.0f, 1.0f);
    }

    public static float computeShrapnelRayTransmission(
            ServerLevel level,
            Vec3 from,
            Vec3 to,
            @Nullable Entity clipIgnore
    ) {
        Vec3 delta = to.subtract(from);
        double totalLen = delta.length();
        if (totalLen < 1.0E-4D) {
            return 1.0f;
        }
        Vec3 dir = delta.scale(1.0D / totalLen);
        Vec3 cur = from;
        float transmission = 1.0f;

        for (int step = 0; step < 8; step++) {
            double remSq = cur.distanceToSqr(to);
            if (remSq < 1.0E-4D) {
                return transmission;
            }
            BlockHitResult hit = level.clip(new ClipContext(
                    cur, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, clipIgnore));
            if (hit.getType() == HitResult.Type.MISS) {
                return transmission;
            }
            BlockState hitState = level.getBlockState(hit.getBlockPos());
            if (ThrownGrenadeEntity.isShatterableGlass(hitState) || hitState.is(Blocks.ICE) || hitState.is(Blocks.FROSTED_ICE)) {
                transmission *= 0.88f;
            } else if (isTacticalSoftBlock(hitState)
                    || hitState.is(BlockTags.FENCES)
                    || hitState.is(BlockTags.FENCE_GATES)
                    || hitState.is(BlockTags.BANNERS)
                    || hitState.is(BlockTags.SIGNS)) {
                transmission *= 0.95f;
            } else {
                return 0.0f;
            }

            Vec3 next = hit.getLocation().add(dir.scale(0.12D));
            if (next.subtract(to).dot(dir) >= 0.0D) {
                return transmission;
            }
            if (next.distanceToSqr(to) >= remSq - 1.0E-4D) {
                next = cur.add(dir.scale(0.25D));
                if (next.subtract(to).dot(dir) >= 0.0D) {
                    return transmission;
                }
                if (next.distanceToSqr(to) >= remSq - 1.0E-4D) {
                    break;
                }
            }
            cur = next;
        }
        return transmission;
    }

    public static float computeOverpressureCoverFactor(float exposureRatio, boolean thermobaric) {
        if (exposureRatio >= 0.99f) {
            return 1.0f;
        }
        if (exposureRatio > 0.0f) {
            return thermobaric ? (0.72f + 0.28f * exposureRatio) : (0.50f + 0.50f * exposureRatio);
        }
        return thermobaric ? 0.45f : 0.20f;
    }

    /**
     * 二期阵地布设爆破物分级地形破坏引擎：
     * - NONE 模式完全零破坏；
     * - TACTICAL 模式下若启用 {@link BastionConfig#ORDNANCE_TERRAIN_DESTRUCTION}，
     *   则按装药当量与种类（重型 C4/温压深坑 > 常规 C4 > DSZ-161 聚能穿孔 > 压发雷浅坑 > 阔剑/跳雷清障）执行真实地形破坏，
     *   同时严格保护基岩、黑曜石与箱子/工作台等功能性方块实体；
     * - FULL 模式进一步扩大弹坑深度与破坏范围。
     */
    public static void applyOrdnanceTerrainDestruction(
            ServerLevel level,
            Vec3 center,
            OrdnanceSpec spec,
            Direction attachedFace,
            Vec3 forwardDir,
            @Nullable Entity owner
    ) {
        if (level == null || center == null || spec == null) {
            return;
        }
        BastionConfig.BlastDestructionMode mode = BastionConfig.BLAST_DESTRUCTION_MODE.get();
        if (mode == BastionConfig.BlastDestructionMode.NONE) {
            return;
        }
        boolean fullMode = (mode == BastionConfig.BlastDestructionMode.FULL);
        if (!fullMode && !BastionConfig.isOrdnanceTerrainDestructionEnabled()) {
            float radius = spec.isDirectional() ? Math.min(8.5f, spec.coneRange() * 0.35f) : spec.blastRadius();
            applyBlockDestruction(level, center, radius, spec.thermobaric(), owner);
            return;
        }

        BlastBreakBudget budget = new BlastBreakBudget();
        switch (spec.kind()) {
            case REMOTE_C4 -> {
                if (spec.isDirectional()) {
                    // DSZ-161 定向聚能爆破包（2× 穿孔深度与扩孔口径）
                    Vec3 jetDir = (attachedFace == Direction.UP || attachedFace == Direction.DOWN)
                            ? (forwardDir.lengthSqr() > 1.0E-5 ? forwardDir.normalize() : new Vec3(0.0D, 0.0D, -1.0D))
                            : Vec3.atLowerCornerOf(attachedFace.getOpposite().getNormal());
                    carveDirectionalJetTunnel(level, center, jetDir, fullMode ? 8.4f : 6.8f, fullMode ? 3.2f : 2.6f, 10.5f, owner, budget);
                    clearSoftSphere(level, center.add(jetDir.scale(2.5D)), 8.4f, owner, budget);
                } else if (spec.blastRadius() >= 9.0f) {
                    // 重型装药：M183 炸药包 / RU UZ-3 温压遥控装药（2× 破片与弹坑破坏范围）
                    float r = fullMode ? 9.6f : 6.7f;
                    carveOrdnanceCrater(level, center, r, 10.5f, 7.0f, owner, budget);
                    clearSoftSphere(level, center, r + 4.5f, owner, budget);
                } else {
                    // 常规塑胶 C4：M112 / SZ-4 / 80 式 C4（2× 破石/砌体破坏范围）
                    float r = fullMode ? 6.8f : 4.5f;
                    carveOrdnanceCrater(level, center, r, 8.0f, 6.0f, owner, budget);
                    clearSoftSphere(level, center, r + 3.5f, owner, budget);
                }
            }
            case PRESSURE_MINE -> {
                // 压发地雷：浅中层地面弹坑（2× 半径并可掀翻表层砖石）
                Vec3 pitCenter = center.add(0.0D, -0.35D, 0.0D);
                float r = (spec.blastRadius() >= 4.5f ? 3.7f : 2.7f) + (fullMode ? 1.2f : 0.0f);
                float maxRes = fullMode ? 7.5f : 6.0f;
                carveOrdnanceCrater(level, pitCenter, r, maxRes, maxRes * 0.85f, owner, budget);
                clearSoftSphere(level, center, 6.4f, owner, budget);
            }
            case CLAYMORE -> {
                Vec3 fwd = forwardDir.lengthSqr() > 1.0E-5 ? forwardDir.normalize() : new Vec3(0.0D, 0.0D, -1.0D);
                double cosCone = Math.cos(Math.toRadians(Mth.clamp(spec.coneHalfAngleDeg(), 10.0f, 75.0f)));
                float maxRange = fullMode ? 10.4f : 9.0f;
                float maxStructRes = fullMode ? 7.0f : 6.0f;
                BlockPos originPos = BlockPos.containing(center);
                int r = Mth.ceil(maxRange);
                BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
                for (int dx = -r; dx <= r; dx++) {
                    for (int dy = -3; dy <= 4; dy++) {
                        for (int dz = -r; dz <= r; dz++) {
                            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
                            if (dist < 0.2D || dist > maxRange) {
                                continue;
                            }
                            Vec3 dir = new Vec3(dx, dy, dz).scale(1.0D / dist);
                            if (dir.dot(fwd) < cosCone) {
                                continue;
                            }
                            cursor.set(originPos.getX() + dx, originPos.getY() + dy, originPos.getZ() + dz);
                            if (!level.isLoaded(cursor)) {
                                continue;
                            }
                            BlockState state = level.getBlockState(cursor);
                            boolean clearable = isTacticalSoftBlock(state)
                                    || state.getBlock() instanceof DoorBlock
                                    || state.getBlock() instanceof TrapDoorBlock
                                    || state.is(BlockTags.DOORS)
                                    || state.is(BlockTags.PLANKS)
                                    || state.is(BlockTags.FENCES)
                                    || state.is(BlockTags.FENCE_GATES)
                                    || dist <= (fullMode ? 4.8D : 3.6D);
                            if (clearable && canSafelyDestroyBlock(level, cursor, state, maxStructRes)) {
                                destroyBlastBlock(level, cursor, level.random.nextFloat() < 0.25f, owner, budget);
                            }
                        }
                    }
                }
            }
            case BOUNCING_MINE -> {
                clearSoftSphere(level, center, fullMode ? 13.0f : 11.0f, owner, budget);
                carveOrdnanceCrater(level, center, fullMode ? 5.2f : 2.6f, 6.0f, 3.5f, owner, budget);
            }
            case BREACH_CHARGE -> {
                // Handled in detonateBreachCharge -> applyDirectionalBreachBlocks
            }
        }
    }

    private static void carveOrdnanceCrater(
            ServerLevel level,
            Vec3 center,
            float craterRadius,
            float innerMaxRes,
            float outerMaxRes,
            @Nullable Entity owner,
            BlastBreakBudget budget
    ) {
        BlockPos origin = BlockPos.containing(center);
        int r = Mth.ceil(craterRadius);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (dist > craterRadius) {
                        continue;
                    }
                    cursor.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                    if (!level.isLoaded(cursor)) {
                        continue;
                    }
                    BlockState state = level.getBlockState(cursor);
                    float maxRes = (dist < craterRadius * 0.65D) ? innerMaxRes : outerMaxRes;
                    if (canSafelyDestroyBlock(level, cursor, state, maxRes)) {
                        destroyBlastBlock(level, cursor, level.random.nextFloat() < 0.28f, owner, budget);
                    }
                }
            }
        }
    }

    private static void carveDirectionalJetTunnel(
            ServerLevel level,
            Vec3 origin,
            Vec3 jetDir,
            float length,
            float radius,
            float maxRes,
            @Nullable Entity owner,
            BlastBreakBudget budget
    ) {
        int r = Mth.ceil(radius + 1.0f);
        int steps = Mth.ceil(length * 2.0f);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int step = 0; step <= steps; step++) {
            float along = (step / (float) steps) * length;
            Vec3 sampleCenter = origin.add(jetDir.scale(along));
            float taperRadius = radius * (1.0f - 0.35f * (along / length));
            double rSq = taperRadius * taperRadius;
            BlockPos base = BlockPos.containing(sampleCenter);
            for (int dx = -r; dx <= r; dx++) {
                for (int dy = -r; dy <= r; dy++) {
                    for (int dz = -r; dz <= r; dz++) {
                        if (dx * dx + dy * dy + dz * dz > rSq) {
                            continue;
                        }
                        cursor.set(base.getX() + dx, base.getY() + dy, base.getZ() + dz);
                        if (!level.isLoaded(cursor)) {
                            continue;
                        }
                        BlockState state = level.getBlockState(cursor);
                        if (canSafelyDestroyBlock(level, cursor, state, maxRes)) {
                            destroyBlastBlock(level, cursor, level.random.nextFloat() < 0.25f, owner, budget);
                        }
                    }
                }
            }
        }
    }

    private static void clearSoftSphere(ServerLevel level, Vec3 center, float radius, @Nullable Entity owner, BlastBreakBudget budget) {
        BlockPos origin = BlockPos.containing(center);
        int r = Mth.clamp(Math.round(radius), 2, 16);
        double rSq = r * r;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (dx * dx + dy * dy + dz * dz > rSq) {
                        continue;
                    }
                    cursor.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                    if (!level.isLoaded(cursor)) {
                        continue;
                    }
                    BlockState state = level.getBlockState(cursor);
                    boolean clearSoft = isTacticalSoftBlock(state)
                            || state.getBlock() instanceof DoorBlock
                            || state.getBlock() instanceof TrapDoorBlock
                            || state.is(BlockTags.DOORS)
                            || state.is(BlockTags.TRAPDOORS)
                            || state.is(BlockTags.FENCES)
                            || state.is(BlockTags.FENCE_GATES);
                    if (clearSoft && canSafelyDestroyBlock(level, cursor, state, 6.0f)) {
                        destroyBlastBlock(level, cursor, false, owner, budget);
                    }
                }
            }
        }
    }

    private static boolean canSafelyDestroyBlock(ServerLevel level, BlockPos pos, BlockState state, float maxResistance) {
        if (state.isAir() || state.getDestroySpeed(level, pos) < 0.0f) {
            return false;
        }
        boolean isDoorLike = state.getBlock() instanceof DoorBlock
                || state.getBlock() instanceof TrapDoorBlock
                || state.is(BlockTags.DOORS)
                || state.is(BlockTags.TRAPDOORS);
        if (state.hasBlockEntity() && !isDoorLike) {
            return false;
        }
        return state.getBlock().getExplosionResistance() <= Math.min(12.0f, maxResistance);
    }

    public static void applyBlockDestruction(
            ServerLevel level,
            Vec3 center,
            float blastRadius,
            boolean thermobaric,
            @Nullable Entity owner
    ) {
        BastionConfig.BlastDestructionMode mode = BastionConfig.BLAST_DESTRUCTION_MODE.get();
        if (mode == BastionConfig.BlastDestructionMode.NONE) {
            return;
        }

        BlastBreakBudget budget = new BlastBreakBudget();
        BlockPos origin = BlockPos.containing(center);
        if (mode == BastionConfig.BlastDestructionMode.TACTICAL) {
            int r = Mth.clamp(Math.round(blastRadius * 0.55f), 2, 8);
            double rSqr = r * r;
            BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
            for (int dx = -r; dx <= r; dx++) {
                for (int dy = -r; dy <= r; dy++) {
                    for (int dz = -r; dz <= r; dz++) {
                        if (dx * dx + dy * dy + dz * dz > rSqr) {
                            continue;
                        }
                        cursor.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                        if (!level.isLoaded(cursor)) {
                            continue;
                        }
                        BlockState state = level.getBlockState(cursor);
                        if (!state.isAir()
                                && !state.hasBlockEntity()
                                && state.getDestroySpeed(level, cursor) >= 0.0f
                                && state.getBlock().getExplosionResistance() <= 6.0f
                                && isTacticalSoftBlock(state)) {
                            destroyBlastBlock(level, cursor, false, owner, budget);
                        }
                    }
                }
            }
            return;
        }

        float craterRadius = thermobaric
                ? Mth.clamp(3.2f * (blastRadius / 19.0f), 1.8f, 6.0f)
                : Mth.clamp(blastRadius * 0.30f, 1.8f, 5.5f);
        int r = Mth.ceil(craterRadius);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (dist > craterRadius) {
                        continue;
                    }
                    cursor.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                    if (!level.isLoaded(cursor)) {
                        continue;
                    }
                    BlockState state = level.getBlockState(cursor);
                    if (state.isAir() || state.hasBlockEntity()) {
                        continue;
                    }
                    float hardness = state.getDestroySpeed(level, cursor);
                    if (hardness < 0.0f) {
                        continue;
                    }
                    float resistance = state.getBlock().getExplosionResistance();
                    float maxRes = (dist < craterRadius * 0.65) ? 9.0f : 4.0f;
                    if (resistance <= maxRes) {
                        destroyBlastBlock(level, cursor, level.random.nextFloat() < 0.25f, owner, budget);
                    }
                }
            }
        }
    }

    private static final class BlastBreakBudget {
        int brokenCount = 0;
        int particleBursts = 0;
        int glassSfxCount = 0;
        int softSfxCount = 0;
        int debrisSfxCount = 0;
    }

    /**
     * 爆破静默清块：避免循环调用 level.destroyBlock 触发几十上百个叠加的 2001 方块破坏音效盖过爆炸声，
     * 同时完整保留掉落物、流体置换、GameEvent 与限频飞溅碎屑粒子，并为玻璃/植被软块/碎石提供上限受控的即时破坏音。
     */
    private static boolean destroyBlastBlock(
            ServerLevel level,
            BlockPos pos,
            boolean dropBlock,
            @Nullable Entity owner,
            BlastBreakBudget budget
    ) {
        if (owner instanceof ServerPlayer sp && level.getServer() != null
                && level.getServer().isUnderSpawnProtection(level, pos, sp)) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) {
            return false;
        }
        FluidState fluid = level.getFluidState(pos);
        if (dropBlock) {
            BlockEntity be = state.hasBlockEntity() ? level.getBlockEntity(pos) : null;
            Block.dropResources(state, level, pos, be, owner, ItemStack.EMPTY);
        }
        boolean removed = level.setBlock(pos, fluid.createLegacyBlock(), 3);
        if (!removed) {
            return false;
        }
        level.gameEvent(GameEvent.BLOCK_DESTROY, pos, GameEvent.Context.of(owner, state));
        budget.brokenCount++;

        if (budget.particleBursts < 18 && (budget.brokenCount <= 6 || level.random.nextInt(4) == 0)) {
            budget.particleBursts++;
            level.sendParticles(
                    new BlockParticleOption(ParticleTypes.BLOCK, state),
                    pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D,
                    4, 0.35D, 0.35D, 0.35D, 0.14D
            );
        }

        double sx = pos.getX() + 0.5D;
        double sy = pos.getY() + 0.5D;
        double sz = pos.getZ() + 0.5D;
        if (ThrownGrenadeEntity.isShatterableGlass(state)) {
            if (budget.glassSfxCount == 0) {
                budget.glassSfxCount++;
                level.playSound(null, sx, sy, sz, BlastSounds.GRENADE_GLASS_BREAK.get(), SoundSource.BLOCKS,
                        1.15f, 0.94f + level.random.nextFloat() * 0.16f);
            } else if (budget.glassSfxCount == 1 && budget.brokenCount >= 4) {
                budget.glassSfxCount++;
                level.playSound(null, sx, sy, sz, BlastSounds.GRENADE_GLASS_BREAK.get(), SoundSource.BLOCKS,
                        0.85f, 0.88f + level.random.nextFloat() * 0.18f);
            }
        } else if (isTacticalSoftBlock(state)) {
            SoundEvent softSound = state.getSoundType(level, pos, owner).getBreakSound();
            if (budget.softSfxCount == 0) {
                budget.softSfxCount++;
                level.playSound(null, sx, sy, sz, softSound, SoundSource.BLOCKS,
                        1.15f, 0.90f + level.random.nextFloat() * 0.18f);
            } else if (budget.softSfxCount == 1 && budget.brokenCount >= 4) {
                budget.softSfxCount++;
                level.playSound(null, sx, sy, sz, softSound, SoundSource.BLOCKS,
                        0.95f, 0.84f + level.random.nextFloat() * 0.22f);
            } else if (budget.softSfxCount == 2 && budget.brokenCount >= 10) {
                budget.softSfxCount++;
                level.playSound(null, sx, sy, sz, softSound, SoundSource.BLOCKS,
                        0.80f, 0.80f + level.random.nextFloat() * 0.20f);
            }
        } else {
            SoundEvent debrisSound = state.getSoundType(level, pos, owner).getBreakSound();
            if (budget.debrisSfxCount == 0) {
                budget.debrisSfxCount++;
                level.playSound(null, sx, sy, sz, debrisSound, SoundSource.BLOCKS,
                        1.05f, 0.78f + level.random.nextFloat() * 0.14f);
            } else if (budget.debrisSfxCount == 1 && budget.brokenCount >= 8) {
                budget.debrisSfxCount++;
                level.playSound(null, sx, sy, sz, debrisSound, SoundSource.BLOCKS,
                        0.80f, 0.72f + level.random.nextFloat() * 0.16f);
            }
        }
        return true;
    }

    public static boolean isTacticalSoftBlock(BlockState state) {
        if (ThrownGrenadeEntity.isShatterableGlass(state)) {
            return true;
        }
        return state.is(BlockTags.LEAVES)
                || state.is(BlockTags.FLOWERS)
                || state.is(BlockTags.CROPS)
                || state.is(BlockTags.SNOW)
                || state.getBlock() instanceof BushBlock
                || state.getBlock() instanceof WebBlock
                || state.getBlock() instanceof FlowerPotBlock
                || state.getBlock() instanceof ScaffoldingBlock
                || state.is(Blocks.ICE)
                || state.is(Blocks.FROSTED_ICE);
    }
}
