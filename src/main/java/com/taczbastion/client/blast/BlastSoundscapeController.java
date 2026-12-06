package com.taczbastion.client.blast;

import com.taczbastion.BastionConfig;
import com.taczbastion.blast.BlastDetonationEngine;
import com.taczbastion.blast.BlastSounds;
import com.taczbastion.blast.IncendiaryPoolEntity;
import com.taczbastion.blast.TacticalSmokeCloudEntity;
import com.taczbastion.client.ComTacAudioHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * 爆破音频声景与耳鸣系统控制器：
 * - 管理远近分层爆破音（near/mid/far + 户外余响尾音）与音速延迟调度；
 * - 管理隔墙遮蔽衰减、开阔度感知、耳鸣闷声/降调曲线及火池/铝热/发烟罐无缝循环声景。
 */
final class BlastSoundscapeController {
    record SpectralWeights(float near, float mid, float far) {
    }

    // 10~16s 水下闷声转清晰耳鸣状态
    private static float tinnitusLevel = 0.0F;
    private static int tinnitusHoldTicks = 0;
    private static int tinnitusMuffleGraceTicks = 0;
    private static TinnitusSoundInstance activeTinnitusSound;

    // 无缝循环火池、铝热与发烟罐持续声景
    private static FirePoolSoundInstance activeFireSound;
    private static ThermitePoolSoundInstance activeThermiteSound;
    private static SmokeVentSoundInstance activeSmokeSound;

    private static final List<ScheduledBlastSound> DELAYED_BLAST_SOUNDS = new ArrayList<>();
    private static final List<ScheduledTinnitus> DELAYED_TINNITUS = new ArrayList<>();

    private BlastSoundscapeController() {
    }

    static float smoothstep01(double t) {
        double x = Mth.clamp(t, 0.0D, 1.0D);
        return (float) (x * x * (3.0D - 2.0D * x));
    }

    static int computeBodyDelayTicks(double dist) {
        return dist <= 16.0D
                ? 0
                : Mth.clamp((int) Math.floor((dist - 16.0D) / 17.0D + 0.5D), 0, 10);
    }

    static float computeBlastMasterGain(double dist, float maxDist, double r0, float basePeak, float occlusion) {
        if (dist > maxDist) {
            return 0.0F;
        }
        double effDist = Math.max(0.0D, dist - 6.0D);
        float rawAtten = (float) (1.0D / (1.0D + Math.pow(effDist / r0, 1.08D)));
        float edgeFade = dist <= maxDist * 0.78D
                ? 1.0F
                : 1.0F - smoothstep01((dist - maxDist * 0.78D) / (maxDist * 0.22D));
        return Mth.clamp(basePeak * rawAtten * edgeFade * (1.0F - 0.25F * occlusion), 0.0F, 1.0F);
    }

    static SpectralWeights computeSpectralWeights(
            double dist,
            float occlusion,
            double dNearFull,
            double dMidPeak,
            double dFarFull
    ) {
        double spectralDist = dist + occlusion * (dFarFull - dNearFull) * 0.45D;
        float wNear = 0.0F;
        float wMid = 0.0F;
        float wFar = 0.0F;
        if (spectralDist <= dNearFull) {
            wNear = 1.0F;
        } else if (spectralDist < dMidPeak) {
            float s = smoothstep01((spectralDist - dNearFull) / (dMidPeak - dNearFull));
            wNear = Mth.cos(s * Mth.HALF_PI);
            wMid = Mth.sin(s * Mth.HALF_PI);
        } else if (spectralDist < dFarFull) {
            float s = smoothstep01((spectralDist - dMidPeak) / (dFarFull - dMidPeak));
            wMid = Mth.cos(s * Mth.HALF_PI);
            wFar = Mth.sin(s * Mth.HALF_PI);
        } else {
            wFar = 1.0F;
        }
        return new SpectralWeights(wNear, wMid, wFar);
    }

    static float computeWallThicknessFactor(int solidBlocks) {
        if (solidBlocks <= 1) {
            return 0.38F;
        } else if (solidBlocks == 2) {
            return 0.62F;
        } else if (solidBlocks == 3) {
            return 0.82F;
        } else {
            return 1.00F;
        }
    }

    static float computeTinnitusMuffleFactor(float level, int muffleGraceTicks) {
        if (level <= 0.015F || muffleGraceTicks > 0) {
            return 1.0F;
        }
        return Mth.clamp(1.0F - 0.86F * level, 0.14F, 1.0F);
    }

    static float computeBlastTinnitusMuffleFactor(float level) {
        if (level <= 0.015F) {
            return 1.0F;
        }
        return Mth.clamp(1.0F - 0.22F * level, 0.78F, 1.0F);
    }

    static float computeTinnitusPitchFactor(float level, int muffleGraceTicks) {
        if (level <= 0.015F || muffleGraceTicks > 0) {
            return 1.0F;
        }
        return Mth.clamp(1.0F - 0.22F * level, 0.78F, 1.0F);
    }

    static Vec3 computeDirectionalAnchor(Vec3 eye, double sx, double sy, double sz) {
        Vec3 dir = new Vec3(sx - eye.x, sy - eye.y, sz - eye.z);
        double len = dir.length();
        return (len > 1.0D) ? eye.add(dir.scale(1.0D / len)) : new Vec3(sx, sy, sz);
    }

    static void applyTinnitus(float level, float peakHoldSec) {
        float clamped = Mth.clamp(level, 0.0F, 1.0F);
        tinnitusLevel = Math.max(tinnitusLevel, clamped);
        int hold = Math.max(14, Math.round(Mth.clamp(peakHoldSec, 0.8F, 4.2F) * 20.0F));
        tinnitusHoldTicks = Math.max(tinnitusHoldTicks, hold);
        // 仅跳过起爆当下 2 tick 的环境声压低，保证耳鸣音频本身 0ms 即时响起的同时不把同帧炸裂碎屑砍成 0.14x
        tinnitusMuffleGraceTicks = Math.max(tinnitusMuffleGraceTicks, 2);
    }

    static void applyDirectTinnitusBoost(float minLevel, int minHoldTicks) {
        tinnitusLevel = Math.max(tinnitusLevel, minLevel);
        tinnitusHoldTicks = Math.max(tinnitusHoldTicks, minHoldTicks);
    }

    static void applyFlashTinnitus(Player player, float intensity) {
        float tinnitusRed = ComTacAudioHandler.getPlayerTinnitusReduction(player);
        float earIntensity = Mth.clamp(intensity * (1.0F - tinnitusRed), 0.0F, 1.0F);
        if (earIntensity > 0.08F) {
            applyTinnitus(earIntensity, Math.max(0.9F, Mth.lerp(earIntensity, 1.1F, 4.0F) * (1.0F - tinnitusRed * 0.40F)));
        }
    }

    static void applyTinnitusOnly(Player player, float intensity) {
        float tinnitusRed = ComTacAudioHandler.getPlayerTinnitusReduction(player);
        float earIntensity = Mth.clamp(intensity * (1.0F - tinnitusRed), 0.0F, 1.0F);
        if (earIntensity > 0.06F) {
            float holdSec = Mth.lerp(earIntensity, 2.2F, 3.8F) * (1.0F - tinnitusRed * 0.40F);
            applyTinnitus(earIntensity, holdSec);
        }
    }

    static int playExplosionAudio(
            Minecraft mc,
            Player player,
            double x,
            double y,
            double z,
            float visualBlastRadius,
            boolean thermobaric,
            boolean isHeavyC4,
            Vec3 eyePos,
            Vec3 blastPos,
            double dist,
            float occlusion
    ) {
        float yieldScale;
        float maxDist;
        double r0;
        float basePeak;
        double dNearFull;
        double dMidPeak;
        double dFarFull;
        SoundEvent nearSfx;
        SoundEvent midSfx;
        SoundEvent farSfx;
        SoundEvent tailSfx;

        if (thermobaric) {
            yieldScale = Mth.clamp(visualBlastRadius / 15.0F, 1.05F, 1.55F);
            maxDist = 165.0F;
            r0 = 42.0D * yieldScale;
            basePeak = 1.00F;
            dNearFull = 16.0D;
            dMidPeak = 44.0D;
            dFarFull = 82.0D;
            nearSfx = BlastSounds.BLAST_THERMOBARIC.get();
            midSfx = BlastSounds.BLAST_THERMOBARIC_MID.get();
            farSfx = BlastSounds.BLAST_THERMOBARIC_FAR.get();
            tailSfx = BlastSounds.BLAST_TAIL_HEAVY.get();
        } else if (isHeavyC4) {
            yieldScale = Mth.clamp(visualBlastRadius / 12.0F, 0.95F, 1.50F);
            maxDist = 165.0F;
            r0 = 38.0D * yieldScale;
            basePeak = 1.00F;
            dNearFull = 14.0D;
            dMidPeak = 38.0D;
            dFarFull = 72.0D;
            nearSfx = BlastSounds.BLAST_C4_EXPLODE.get();
            midSfx = BlastSounds.BLAST_C4_MID.get();
            farSfx = BlastSounds.BLAST_C4_FAR.get();
            tailSfx = BlastSounds.BLAST_TAIL_HEAVY.get();
        } else {
            yieldScale = Mth.clamp(visualBlastRadius / 12.0F, 0.72F, 1.35F);
            maxDist = Mth.clamp(108.0F * yieldScale, 85.0F, 140.0F);
            r0 = 26.0D * yieldScale;
            basePeak = 1.00F;
            dNearFull = 10.0D;
            dMidPeak = 28.0D;
            dFarFull = 54.0D;
            nearSfx = BlastSounds.BLAST_FRAG_EXPLODE.get();
            midSfx = BlastSounds.BLAST_FRAG_MID.get();
            farSfx = BlastSounds.BLAST_FRAG_FAR.get();
            tailSfx = BlastSounds.BLAST_TAIL_LIGHT.get();
        }

        int bodyDelayTicks = computeBodyDelayTicks(dist);

        if (dist <= maxDist && mc.level != null) {
            float masterGain = computeBlastMasterGain(dist, maxDist, r0, basePeak, occlusion);
            SpectralWeights weights = computeSpectralWeights(dist, occlusion, dNearFull, dMidPeak, dFarFull);
            float wNear = weights.near();
            float wMid = weights.mid();
            float wFar = weights.far();

            float rand = mc.level.random.nextFloat();
            float sharedPitch = (0.97F + rand * 0.06F) * (1.0F - 0.025F * occlusion);

            float midLayer = Math.max(wMid, 0.42F * wNear);
            scheduleOrPlayBlastSound(mc, eyePos, bodyDelayTicks, nearSfx, x, y, z, masterGain * wNear, sharedPitch);
            scheduleOrPlayBlastSound(mc, eyePos, bodyDelayTicks, midSfx, x, y, z, masterGain * midLayer, sharedPitch * 0.96F);
            scheduleOrPlayBlastSound(mc, eyePos, bodyDelayTicks, farSfx, x, y, z, masterGain * wFar, sharedPitch);

            float openness = computeOutdoorOpenness(mc.level, player, eyePos, blastPos);
            float tailVol;
            if (thermobaric) {
                float distTail = Mth.lerp(smoothstep01((dist - 8.0D) / 26.0D), 0.48F, 1.0F);
                tailVol = masterGain * 0.72F * distTail * (0.35F + 0.65F * openness);
            } else if (isHeavyC4) {
                float distTail = Mth.lerp(smoothstep01((dist - 8.0D) / 26.0D), 0.44F, 1.0F);
                tailVol = masterGain * 0.62F * distTail * (0.35F + 0.65F * openness);
            } else {
                float distTail = Mth.lerp(smoothstep01((dist - 10.0D) / 28.0D), 0.35F, 1.0F);
                tailVol = masterGain * 0.46F * distTail * (0.30F + 0.70F * openness);
            }
            float tailPitch = sharedPitch * (thermobaric ? 0.94F : 0.98F);
            scheduleOrPlayBlastSound(mc, eyePos, bodyDelayTicks + 1, tailSfx, x, y, z, tailVol, tailPitch);
        }

        return bodyDelayTicks;
    }

    static void applyExplosionTinnitus(
            Player player,
            float localIntensity,
            boolean thermobaric,
            float occlusion,
            int bodyDelayTicks
    ) {
        if (localIntensity > 0.28F) {
            float tinnitusRed = ComTacAudioHandler.getPlayerTinnitusReduction(player);
            float wallTinScale = Mth.lerp(occlusion, 1.0F, 0.35F);
            float earIntensity = Mth.clamp(localIntensity * (thermobaric ? 1.15F : 0.90F) * wallTinScale * (1.0F - tinnitusRed), 0.0F, 1.0F);
            if (earIntensity > 0.08F) {
                float holdSec = Mth.lerp(earIntensity, 2.5F, 4.0F) * (1.0F - tinnitusRed * 0.40F);
                if (bodyDelayTicks <= 0) {
                    applyTinnitus(earIntensity, holdSec);
                } else if (DELAYED_TINNITUS.size() < 16) {
                    DELAYED_TINNITUS.add(new ScheduledTinnitus(bodyDelayTicks, earIntensity, holdSec));
                }
            }
        }
    }

    static float computeBlastOcclusion(Level level, Player player, Vec3 eyePos, Vec3 blastPos) {
        Vec3 blastProbe = blastPos.add(0.0D, 0.25D, 0.0D);
        double dist = eyePos.distanceTo(blastProbe);
        if (dist <= 0.75D) {
            return 0.0F;
        }
        Vec3 horiz = new Vec3(blastProbe.x - eyePos.x, 0.0D, blastProbe.z - eyePos.z);
        Vec3 side = horiz.lengthSqr() > 1.0E-4D
                ? new Vec3(-horiz.z, 0.0D, horiz.x).normalize().scale(0.48D)
                : new Vec3(0.48D, 0.0D, 0.0D);

        BlockHitResult centerClip = level.clip(new ClipContext(
                eyePos, blastProbe, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        BlockHitResult upClip = level.clip(new ClipContext(
                eyePos.add(0.0D, 0.35D, 0.0D), blastProbe.add(0.0D, 0.45D, 0.0D),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        BlockHitResult downClip = level.clip(new ClipContext(
                eyePos.add(0.0D, -0.35D, 0.0D), blastProbe.add(0.0D, -0.10D, 0.0D),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        BlockHitResult leftClip = level.clip(new ClipContext(
                eyePos.subtract(side), blastProbe.subtract(side),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        BlockHitResult rightClip = level.clip(new ClipContext(
                eyePos.add(side), blastProbe.add(side),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));

        int blockedCount = 0;
        if (centerClip.getType() == HitResult.Type.BLOCK) blockedCount++;
        if (upClip.getType() == HitResult.Type.BLOCK) blockedCount++;
        if (downClip.getType() == HitResult.Type.BLOCK) blockedCount++;
        if (leftClip.getType() == HitResult.Type.BLOCK) blockedCount++;
        if (rightClip.getType() == HitResult.Type.BLOCK) blockedCount++;
        if (blockedCount == 0) {
            return 0.0F;
        }

        float blockedRatio = blockedCount / 5.0F;
        float thickFactor;
        if (centerClip.getType() == HitResult.Type.BLOCK) {
            Vec3 hitLoc = centerClip.getLocation();
            Vec3 dir = blastProbe.subtract(eyePos).normalize();
            double remaining = Math.min(5.0D, Math.max(0.0D, blastProbe.distanceTo(hitLoc)));
            int solidBlocks = 0;
            long lastKey = Long.MIN_VALUE;
            BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
            for (int step = 0; step < 10; step++) {
                double d = 0.08D + step * 0.5D;
                if (d >= remaining) {
                    break;
                }
                double px = hitLoc.x + dir.x * d;
                double py = hitLoc.y + dir.y * d;
                double pz = hitLoc.z + dir.z * d;
                cursor.set(Mth.floor(px), Mth.floor(py), Mth.floor(pz));
                long key = cursor.asLong();
                if (key == lastKey) {
                    continue;
                }
                lastKey = key;
                if (!level.isLoaded(cursor)) {
                    continue;
                }
                BlockState state = level.getBlockState(cursor);
                if (!state.isAir() && !state.getCollisionShape(level, cursor).isEmpty()) {
                    solidBlocks++;
                    if (solidBlocks >= 4) {
                        break;
                    }
                }
            }
            thickFactor = computeWallThicknessFactor(solidBlocks);
        } else {
            thickFactor = 0.30F;
        }
        return Mth.clamp(blockedRatio * thickFactor, 0.0F, 1.0F);
    }

    static float computeOutdoorOpenness(Level level, Player player, Vec3 eyePos, Vec3 blastPos) {
        Vec3 blastUp = blastPos.add(0.0D, 0.3D, 0.0D);
        Vec3[] origins = {blastUp, blastUp, blastUp, eyePos};
        Vec3[] offsets = {
                new Vec3(0.0D, 18.0D, 0.0D),
                new Vec3(10.32D, 14.74D, 0.0D),
                new Vec3(-10.32D, 14.74D, 0.0D),
                new Vec3(0.0D, 18.0D, 0.0D)
        };
        int clear = 0;
        for (int i = 0; i < origins.length; i++) {
            BlockHitResult clip = level.clip(new ClipContext(
                    origins[i], origins[i].add(offsets[i]),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            if (clip.getType() == HitResult.Type.MISS) {
                clear++;
            }
        }
        return clear / 4.0F;
    }

    static float getTinnitusMuffleFactor() {
        return computeTinnitusMuffleFactor(tinnitusLevel, tinnitusMuffleGraceTicks);
    }

    static float getBlastTinnitusMuffleFactor() {
        return computeBlastTinnitusMuffleFactor(tinnitusLevel);
    }

    static float getTinnitusPitchFactor() {
        return computeTinnitusPitchFactor(tinnitusLevel, tinnitusMuffleGraceTicks);
    }

    static void tickDelayedEvents(Minecraft mc, Player player) {
        // 1) 音速同步延迟多层次爆破音效派发
        if (!DELAYED_BLAST_SOUNDS.isEmpty()) {
            Vec3 eye = player.getEyePosition();
            Iterator<ScheduledBlastSound> it = DELAYED_BLAST_SOUNDS.iterator();
            while (it.hasNext()) {
                ScheduledBlastSound entry = it.next();
                if (--entry.delayTicks <= 0) {
                    Vec3 anchor = computeDirectionalAnchor(eye, entry.x, entry.y, entry.z);
                    mc.getSoundManager().play(new SimpleSoundInstance(
                            entry.sound,
                            SoundSource.BLOCKS,
                            entry.volume,
                            entry.pitch,
                            SoundInstance.createUnseededRandom(),
                            anchor.x, anchor.y, anchor.z
                    ));
                    it.remove();
                }
            }
        }

        // 1b) 与声浪同步到达的延迟耳鸣触发（保证爆炸声本身先发声，不被自身耳鸣消音）
        if (!DELAYED_TINNITUS.isEmpty()) {
            Iterator<ScheduledTinnitus> tinIt = DELAYED_TINNITUS.iterator();
            while (tinIt.hasNext()) {
                ScheduledTinnitus entry = tinIt.next();
                if (--entry.delayTicks <= 0) {
                    applyTinnitus(entry.earIntensity, entry.holdSec);
                    tinIt.remove();
                }
            }
        }
    }

    static void tickLoopsAndTinnitus(Minecraft mc, Player player) {
        // 9) 10~16s 超慢水下闷声转清晰耳鸣衰减
        if (tinnitusMuffleGraceTicks > 0) {
            tinnitusMuffleGraceTicks--;
        }
        if (tinnitusHoldTicks > 0) {
            tinnitusHoldTicks--;
        } else if (tinnitusLevel > 0.0F) {
            tinnitusLevel *= 0.989F;
            if (tinnitusLevel < 0.02F) {
                tinnitusLevel = 0.0F;
            }
        }
        updateTinnitusSound(mc);

        // 10) 无缝循环火池、铝热与发烟罐持续声景
        updateFirePoolSound(mc, player);
        updateThermitePoolSound(mc, player);
        updateSmokeVentSound(mc, player);
    }

    static void reset() {
        tinnitusLevel = 0.0F;
        tinnitusHoldTicks = 0;
        tinnitusMuffleGraceTicks = 0;
        DELAYED_BLAST_SOUNDS.clear();
        DELAYED_TINNITUS.clear();
        stopTinnitusSound();
        stopFirePoolSound();
        stopThermitePoolSound();
        stopSmokeVentSound();
    }

    private static void scheduleOrPlayBlastSound(
            Minecraft mc,
            Vec3 eye,
            int delayTicks,
            SoundEvent sound,
            double x,
            double y,
            double z,
            float volume,
            float pitch
    ) {
        float clampedVol = Mth.clamp(volume, 0.0F, 1.0F);
        if (clampedVol < 0.015F) {
            return;
        }
        if (delayTicks <= 0) {
            Vec3 anchor = computeDirectionalAnchor(eye, x, y, z);
            mc.getSoundManager().play(new SimpleSoundInstance(
                    sound,
                    SoundSource.BLOCKS,
                    clampedVol,
                    pitch,
                    SoundInstance.createUnseededRandom(),
                    anchor.x, anchor.y, anchor.z
            ));
        } else if (DELAYED_BLAST_SOUNDS.size() < 64) {
            DELAYED_BLAST_SOUNDS.add(new ScheduledBlastSound(delayTicks, sound, x, y, z, clampedVol, pitch));
        }
    }

    private static void updateTinnitusSound(Minecraft mc) {
        float cfgScale = BastionConfig.TINNITUS_VOLUME_SCALE.get().floatValue();
        boolean shouldPlay = tinnitusLevel > 0.02F && cfgScale > 0.001F
                && mc.options.getSoundSourceVolume(SoundSource.MASTER) > 0.001F
                && mc.options.getSoundSourceVolume(SoundSource.PLAYERS) > 0.001F;
        if (!shouldPlay) {
            stopTinnitusSound();
            return;
        }
        if (activeTinnitusSound == null
                || activeTinnitusSound.isStopped()
                || !mc.getSoundManager().isActive(activeTinnitusSound)) {
            stopTinnitusSound();
            activeTinnitusSound = new TinnitusSoundInstance();
            mc.getSoundManager().play(activeTinnitusSound);
        }
    }

    private static void stopTinnitusSound() {
        if (activeTinnitusSound != null) {
            activeTinnitusSound.forceStop();
            activeTinnitusSound = null;
        }
    }

    private static void updateFirePoolSound(Minecraft mc, Player player) {
        IncendiaryPoolEntity closest = IncendiaryPoolEntity.getClosestPoolFiltered(mc.level, player.getEyePosition(), false);
        boolean inRange = closest != null && closest.position().distanceToSqr(player.getEyePosition()) < 26.0D * 26.0D;
        boolean audible = mc.options.getSoundSourceVolume(SoundSource.MASTER) > 0.001F
                && mc.options.getSoundSourceVolume(SoundSource.BLOCKS) > 0.001F;
        if (inRange && audible) {
            if (activeFireSound == null
                    || activeFireSound.isStopped()
                    || !mc.getSoundManager().isActive(activeFireSound)) {
                stopFirePoolSound();
                activeFireSound = new FirePoolSoundInstance();
                mc.getSoundManager().play(activeFireSound);
            }
        } else if (activeFireSound != null
                && (!audible || activeFireSound.isStopped() || !mc.getSoundManager().isActive(activeFireSound))) {
            stopFirePoolSound();
        }
    }

    private static void stopFirePoolSound() {
        if (activeFireSound != null) {
            activeFireSound.forceStop();
            activeFireSound = null;
        }
    }

    private static void updateThermitePoolSound(Minecraft mc, Player player) {
        IncendiaryPoolEntity closest = IncendiaryPoolEntity.getClosestPoolFiltered(mc.level, player.getEyePosition(), true);
        boolean inRange = closest != null && closest.position().distanceToSqr(player.getEyePosition()) < 26.0D * 26.0D;
        boolean audible = mc.options.getSoundSourceVolume(SoundSource.MASTER) > 0.001F
                && mc.options.getSoundSourceVolume(SoundSource.BLOCKS) > 0.001F;
        if (inRange && audible) {
            if (activeThermiteSound == null
                    || activeThermiteSound.isStopped()
                    || !mc.getSoundManager().isActive(activeThermiteSound)) {
                stopThermitePoolSound();
                activeThermiteSound = new ThermitePoolSoundInstance();
                mc.getSoundManager().play(activeThermiteSound);
            }
        } else if (activeThermiteSound != null
                && (!audible || activeThermiteSound.isStopped() || !mc.getSoundManager().isActive(activeThermiteSound))) {
            stopThermitePoolSound();
        }
    }

    private static void stopThermitePoolSound() {
        if (activeThermiteSound != null) {
            activeThermiteSound.forceStop();
            activeThermiteSound = null;
        }
    }

    private static void updateSmokeVentSound(Minecraft mc, Player player) {
        TacticalSmokeCloudEntity closest = TacticalSmokeCloudEntity.getClosestVentingSmoke(mc.level, player.getEyePosition());
        boolean inRange = closest != null && closest.position().distanceToSqr(player.getEyePosition()) < 22.0D * 22.0D;
        boolean audible = mc.options.getSoundSourceVolume(SoundSource.MASTER) > 0.001F
                && mc.options.getSoundSourceVolume(SoundSource.NEUTRAL) > 0.001F;
        if (inRange && audible) {
            if (activeSmokeSound == null
                    || activeSmokeSound.isStopped()
                    || !mc.getSoundManager().isActive(activeSmokeSound)) {
                stopSmokeVentSound();
                activeSmokeSound = new SmokeVentSoundInstance();
                mc.getSoundManager().play(activeSmokeSound);
            }
        } else if (activeSmokeSound != null
                && (!audible || activeSmokeSound.isStopped() || !mc.getSoundManager().isActive(activeSmokeSound))) {
            stopSmokeVentSound();
        }
    }

    private static void stopSmokeVentSound() {
        if (activeSmokeSound != null) {
            activeSmokeSound.forceStop();
            activeSmokeSound = null;
        }
    }

    private static final class ScheduledTinnitus {
        int delayTicks;
        final float earIntensity;
        final float holdSec;

        private ScheduledTinnitus(int delayTicks, float earIntensity, float holdSec) {
            this.delayTicks = delayTicks;
            this.earIntensity = earIntensity;
            this.holdSec = holdSec;
        }
    }

    private static final class ScheduledBlastSound {
        int delayTicks;
        final SoundEvent sound;
        final double x, y, z;
        final float volume;
        final float pitch;

        private ScheduledBlastSound(int delayTicks, SoundEvent sound, double x, double y, double z, float volume, float pitch) {
            this.delayTicks = delayTicks;
            this.sound = sound;
            this.x = x;
            this.y = y;
            this.z = z;
            this.volume = volume;
            this.pitch = pitch;
        }
    }

    /**
     * 区域持续循环声景基类：统一处理 3D 方向锚定、平方距离衰减、耳鸣消音降调与平滑淡出终止。
     */
    private abstract static class AnchoredZoneSoundInstance extends AbstractTickableSoundInstance {
        protected AnchoredZoneSoundInstance(SoundEvent soundEvent, SoundSource source) {
            super(soundEvent, source, SoundInstance.createUnseededRandom());
            this.looping = true;
            this.delay = 0;
            this.relative = false;
            this.attenuation = Attenuation.LINEAR;
            this.pitch = 1.0F;
            this.volume = 0.02F;
        }

        @Override
        public void tick() {
            Minecraft mc = Minecraft.getInstance();
            Player player = mc.player;
            if (player == null || mc.level == null || !player.isAlive()) {
                this.stop();
                return;
            }
            if (!tickZoneSound(mc, player)) {
                fadeOutStep();
            }
        }

        protected abstract boolean tickZoneSound(Minecraft mc, Player player);

        protected void applySpatialAttenuation(Player player, Vec3 sourcePos, float maxRange, float intensityGain, float basePitch) {
            Vec3 eye = player.getEyePosition();
            double dist = eye.distanceTo(sourcePos);
            float distFactor = Mth.clamp(1.0F - (float) (dist / maxRange), 0.0F, 1.0F);
            float targetVol = distFactor * distFactor * intensityGain * getTinnitusMuffleFactor();

            Vec3 dir = sourcePos.subtract(eye);
            Vec3 anchor = (dist > 4.0D) ? eye.add(dir.scale(4.0D / dist)) : sourcePos;
            this.x = anchor.x;
            this.y = anchor.y;
            this.z = anchor.z;

            float targetPitch = basePitch * getTinnitusPitchFactor();
            this.pitch = Mth.lerp(0.15F, this.pitch, targetPitch);
            this.volume = Mth.lerp(0.22F, this.volume, targetVol);
            if (targetVol <= 0.005F && this.volume <= 0.005F) {
                this.stop();
            }
        }

        protected void fadeOutStep() {
            this.volume = Math.max(0.0F, this.volume - 0.08F);
            if (this.volume <= 0.005F) {
                this.stop();
            }
        }

        protected void forceStop() {
            this.stop();
        }
    }

    /**
     * 连续无缝循环的普通燃油/白磷燃烧池火焰声（6.0s 等功率无缝循环音频 + 平滑方向定位）。
     */
    private static final class FirePoolSoundInstance extends AnchoredZoneSoundInstance {
        private FirePoolSoundInstance() {
            super(BlastSounds.BLAST_FIRE_LOOP.get(), SoundSource.BLOCKS);
        }

        @Override
        protected boolean tickZoneSound(Minecraft mc, Player player) {
            IncendiaryPoolEntity pool = IncendiaryPoolEntity.getClosestPoolFiltered(mc.level, player.getEyePosition(), false);
            if (pool == null) {
                return false;
            }
            applySpatialAttenuation(player, pool.position(), 24.0F + pool.getRadius(),
                    pool.getCurrentIntensity() * 1.15F, 0.98F);
            return true;
        }
    }

    /**
     * 连续无缝循环的铝热剂极高温火区声景（5.5s 强力喷灯喷射 + 白炽熔渣噼啪炸响）。
     */
    private static final class ThermitePoolSoundInstance extends AnchoredZoneSoundInstance {
        private ThermitePoolSoundInstance() {
            super(BlastSounds.BLAST_THERMITE_LOOP.get(), SoundSource.BLOCKS);
        }

        @Override
        protected boolean tickZoneSound(Minecraft mc, Player player) {
            IncendiaryPoolEntity pool = IncendiaryPoolEntity.getClosestPoolFiltered(mc.level, player.getEyePosition(), true);
            if (pool == null) {
                return false;
            }
            applySpatialAttenuation(player, pool.position(), 24.0F + pool.getRadius(),
                    pool.getCurrentIntensity() * 1.18F, 0.98F);
            return true;
        }
    }

    /**
     * 连续无缝循环的发烟罐高压喷烟泄气声景（5.0s 中低频浑厚气流喷涌，衔接起烟脉冲并随产烟阶段渐收）。
     */
    private static final class SmokeVentSoundInstance extends AnchoredZoneSoundInstance {
        private SmokeVentSoundInstance() {
            super(BlastSounds.BLAST_SMOKE_LOOP.get(), SoundSource.NEUTRAL);
        }

        @Override
        protected boolean tickZoneSound(Minecraft mc, Player player) {
            TacticalSmokeCloudEntity cloud = TacticalSmokeCloudEntity.getClosestVentingSmoke(mc.level, player.getEyePosition());
            if (cloud == null) {
                return false;
            }
            applySpatialAttenuation(player, cloud.position(), 22.0F,
                    cloud.getCanisterVentIntensity() * 0.56F, 0.96F);
            return true;
        }
    }

    /**
     * 动态随耳鸣强度与配置缩放音量的无缝循环耳鸣声实例。
     */
    private static final class TinnitusSoundInstance extends AbstractTickableSoundInstance {
        private TinnitusSoundInstance() {
            super(BlastSounds.BLAST_TINNITUS_LOOP.get(), SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
            this.looping = true;
            this.delay = 0;
            this.relative = true;
            this.attenuation = Attenuation.NONE;
            this.pitch = 1.0F;
            this.volume = 0.01F;
        }

        @Override
        public void tick() {
            Minecraft mc = Minecraft.getInstance();
            float cfgScale = BastionConfig.TINNITUS_VOLUME_SCALE.get().floatValue();
            if (mc.player == null || !mc.player.isAlive() || tinnitusLevel <= 0.015F || cfgScale <= 0.001F) {
                this.stop();
                return;
            }
            this.volume = Mth.clamp(tinnitusLevel * cfgScale * 0.68F, 0.001F, 0.85F);
            this.pitch = 0.96F + 0.07F * tinnitusLevel;
        }

        protected void forceStop() {
            this.stop();
        }
    }
}
