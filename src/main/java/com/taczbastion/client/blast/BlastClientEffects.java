package com.taczbastion.client.blast;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.taczbastion.BastionConfig;
import com.taczbastion.TaczBastionMod;
import com.taczbastion.blast.BlastDetonationEngine;
import com.taczbastion.blast.BlastNetwork;
import com.taczbastion.blast.BlastSounds;
import com.taczbastion.blast.GrenadeSpec;
import com.taczbastion.blast.IncendiaryPoolEntity;
import com.taczbastion.blast.TacticalSmokeCloudEntity;
import com.taczbastion.blast.ThrownGrenadeEntity;
import com.taczbastion.client.ComTacAudioHandler;
import com.taczbastion.client.GogglesEffectHandler;
import com.taczbastion.client.NvgClientHandler;
import com.taczbastion.client.TaskLightSpotlightRenderer;
import com.taczbastion.item.HelmetStorage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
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
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * 战术爆破与投掷物客户端感官特效引擎（P0-5/P0-6 + 光影兜底 + 显存/缓存清理完整版）：
 * - 通过 GameRendererThermalMixin 在 renderLevel 之后、hideGui 判断之前绘制全屏后效，
 *   彻底堵死按 F1 隐藏 HUD 免疫闪光/烟内致盲/催泪的 PvP 漏洞，也不受去暗角/HUD 模组取消 VIGNETTE 影响；
 * - 闪光弹 / 多响震撼弹：2.5~3.6s 全盲保持 + 6.5~9.5s 非线性 t^2.2 慢恢复 + 顽固残影（彻底修复长闪后接弱闪的恢复断崖）；
 * - 光影包下自动降低烟内全屏遮罩起效阈值（0.045F -> 0.97F），弥补光影包自定义大气雾忽略原版 RenderFog 的问题；
 * - 退出服务器/卸载客户端世界时彻底清理静态表、高度场缓存并安全销毁 afterimageTarget GPU 帧缓冲。
 */
@Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class BlastClientEffects {
    public static final byte EFFECT_FLASHBANG = 0;
    public static final byte EFFECT_TINNITUS = 1;
    public static final byte EFFECT_EXPLOSION = 2;
    public static final byte EFFECT_SPOON_EJECT = 3;
    public static final byte EFFECT_THERMOBARIC = 4;
    public static final byte EFFECT_MULTI_BANG = 5;

    private static final ResourceLocation TEX_TEAR_GAS_VIGNETTE =
            ResourceLocation.fromNamespaceAndPath(TaczBastionMod.MODID, "textures/effect/tear_gas_vignette.png");

    private static TextureTarget afterimageTarget;
    private static TextureTarget gasDistortTarget;
    private static boolean pendingAfterimageCapture = false;
    private static boolean afterimageReady = false;
    private static boolean tearGasFilterApplied = false;

    // 非线性慢恢复闪光状态：hold 2.5~3.6s + pow(t, 2.2) 慢衰减 6.5~9.5s
    private static float flashPeakAlpha = 0.0F;
    private static float flashAlpha = 0.0F;
    private static int flashHoldTicks = 0;
    private static int flashFadeTotalTicks = 150;
    private static int flashFadeRemainingTicks = 0;

    // 顽固视网膜残影状态
    private static float afterimagePeakAlpha = 0.0F;
    private static float afterimageAlpha = 0.0F;
    private static int afterimageFadeTotalTicks = 190;
    private static int afterimageFadeRemainingTicks = 0;

    private static float nvgFlashOverexposure = 0.0F;
    private static float thermobaricFlash = 0.0F;

    // 10~16s 水下闷声转清晰耳鸣状态
    private static float tinnitusLevel = 0.0F;
    private static int tinnitusHoldTicks = 0;
    private static int tinnitusMuffleGraceTicks = 0;
    private static TinnitusSoundInstance activeTinnitusSound;

    // 无缝循环火池、铝热与发烟罐持续声景
    private static FirePoolSoundInstance activeFireSound;
    private static ThermitePoolSoundInstance activeThermiteSound;
    private static SmokeVentSoundInstance activeSmokeSound;

    // 逐帧平滑插值烟幕状态
    private static float smoothedSmokeDensity = 0.0F;
    private static float smoothedNonTearSmokeDensity = 0.0F;
    private static float smoothedSmokeR = 0.87F;
    private static float smoothedSmokeG = 0.87F;
    private static float smoothedSmokeB = 0.84F;
    private static long lastSmokeSmoothNs = 0L;

    // 爆破镜头震荡 + 冲击波定向掀仰/FOV脉冲 + 咳嗽三轴抽动
    private static float cameraShakeAmp = 0.0F;
    private static float cameraShakeDecay = 0.84F;
    private static long shakeSeedMs = 0L;

    private static float shockPunchPitch = 0.0F;
    private static float shockPunchYaw = 0.0F;
    private static float shockPunchRoll = 0.0F;
    private static float shockFovKick = 0.0F;
    private static float shockEdgePulse = 0.0F;

    private static float coughJerkPitch = 0.0F;
    private static float coughJerkYaw = 0.0F;
    private static float coughJerkRoll = 0.0F;

    // 硬核 CS 催泪 / 特种气雾刺激状态（含服务端同步吸入残留毒性与恶心/干呕脉冲）
    private static float tearGasIrritation = 0.0F;
    private static GrenadeSpec.GasProfile activeHazardGas = GrenadeSpec.GasProfile.NONE;
    private static int coughCooldownTicks = 18;
    private static int blinkCooldownTicks = 35;
    private static float blinkWaveAlpha = 0.0F;

    private static GrenadeSpec.GasProfile syncedGasProfile = GrenadeSpec.GasProfile.NONE;
    private static float syncedGasIntensity = 0.0F;
    private static float syncedGasResidualSec = 0.0F;
    private static long lastGasSyncMs = 0L;
    private static boolean syncedInCloud = false;
    private static float retchSpikeAlpha = 0.0F;
    private static float retchPitch = 0.0F;
    private static float retchRoll = 0.0F;
    private static float retchFovDip = 0.0F;
    private static int milkFlushTicks = 0;

    private static final List<ScheduledBlastSound> DELAYED_BLAST_SOUNDS = new ArrayList<>();
    private static final List<ScheduledTinnitus> DELAYED_TINNITUS = new ArrayList<>();
    private static final List<WpOctopusTrail> WP_TRAILS = new ArrayList<>();
    private static final List<GroundDustWave> DUST_WAVES = new ArrayList<>();

    private BlastClientEffects() {
    }

    public static void handleEffectPacket(
            byte effectType,
            double x,
            double y,
            double z,
            float intensity,
            float durationSec,
            int extraColorRgb
    ) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.level == null) {
            return;
        }
        float clampedIntensity = Mth.clamp(intensity, 0.0F, 1.5F);
        float safeDuration = Math.max(0.35F, durationSec);

        switch (effectType) {
            case EFFECT_FLASHBANG, EFFECT_MULTI_BANG -> handleFlashbang(mc, player, x, y, z, clampedIntensity, safeDuration, effectType == EFFECT_MULTI_BANG);
            case EFFECT_TINNITUS -> handleTinnitusOnly(player, clampedIntensity, safeDuration);
            case EFFECT_EXPLOSION -> handleExplosion(mc, player, x, y, z, intensity, safeDuration, false, extraColorRgb);
            case EFFECT_THERMOBARIC -> handleExplosion(mc, player, x, y, z, intensity, safeDuration, true, extraColorRgb);
            case EFFECT_SPOON_EJECT -> handleSpoonEject(mc, x, y, z);
            default -> {
            }
        }
    }

    public static void handleGasExposureSync(byte profileId, float intensity, float residualSec, byte flags) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.level == null) {
            return;
        }
        GrenadeSpec.GasProfile profile = GrenadeSpec.GasProfile.fromId(profileId);
        syncedGasProfile = profile;
        syncedGasIntensity = Mth.clamp(intensity, 0.0F, 1.0F);
        syncedGasResidualSec = Math.max(0.0F, residualSec);
        lastGasSyncMs = System.currentTimeMillis();
        syncedInCloud = (flags & BlastNetwork.GAS_FLAG_IN_CLOUD) != 0;

        if ((flags & BlastNetwork.GAS_FLAG_DECONTAMINATED) != 0 && syncedGasIntensity <= 0.01F) {
            milkFlushTicks = 14;
            retchSpikeAlpha = 0.0F;
            retchPitch = 0.0F;
            retchRoll = 0.0F;
            retchFovDip = 0.0F;
            return;
        }

        if (profile.isHazard() && syncedGasIntensity > 0.01F) {
            activeHazardGas = profile;
            tearGasIrritation = Math.max(tearGasIrritation, syncedGasIntensity * 0.72F);
        }

        if ((flags & BlastNetwork.GAS_FLAG_RETCH_PULSE) != 0 && !player.isCreative() && !player.isSpectator()) {
            var rand = mc.level.random;
            float side = rand.nextBoolean() ? 1.0F : -1.0F;
            float scale = Mth.clamp(Math.max(syncedGasIntensity, tearGasIrritation), 0.35F, 1.0F);
            switch (profile) {
                case RIOT_DISORIENT -> {
                    retchPitch = Math.min(18.0F, retchPitch + (10.0F + rand.nextFloat() * 3.5F) * scale);
                    retchRoll = Mth.clamp(retchRoll + side * (8.0F + rand.nextFloat() * 2.5F) * scale, -14.0F, 14.0F);
                    retchFovDip = -0.14F * scale;
                    retchSpikeAlpha = 1.0F;
                    mc.level.playLocalSound(player.getX(), player.getEyeY(), player.getZ(),
                            BlastSounds.BLAST_COUGH.get(), SoundSource.PLAYERS, 0.92F * scale, 0.78F + rand.nextFloat() * 0.12F, false);
                }
                case TOXIN_HEAVY -> {
                    retchPitch = Math.min(14.0F, retchPitch + (4.8F + rand.nextFloat() * 2.7F) * scale);
                    retchRoll = Mth.clamp(retchRoll + side * (6.5F + rand.nextFloat() * 2.5F) * scale, -13.0F, 13.0F);
                    retchFovDip = -0.10F * scale;
                    retchSpikeAlpha = Math.max(retchSpikeAlpha, 0.88F);
                    tinnitusLevel = Math.max(tinnitusLevel, 0.24F * scale);
                    tinnitusHoldTicks = Math.max(tinnitusHoldTicks, 18);
                    mc.level.playLocalSound(player.getX(), player.getEyeY(), player.getZ(),
                            BlastSounds.BLAST_COUGH.get(), SoundSource.PLAYERS, 0.78F * scale, 0.86F + rand.nextFloat() * 0.12F, false);
                }
                case CHOKE_BURST -> {
                    retchPitch = Math.min(15.0F, retchPitch + (6.2F + rand.nextFloat() * 2.6F) * scale);
                    retchRoll = Mth.clamp(retchRoll + side * 4.8F * scale, -10.0F, 10.0F);
                    retchFovDip = -0.12F * scale;
                    retchSpikeAlpha = Math.max(retchSpikeAlpha, 0.96F);
                    mc.level.playLocalSound(player.getX(), player.getEyeY(), player.getZ(),
                            BlastSounds.BLAST_COUGH.get(), SoundSource.PLAYERS, 0.95F * scale, 1.06F + rand.nextFloat() * 0.14F, false);
                }
                default -> {
                    retchPitch = Math.min(12.0F, retchPitch + (3.6F + rand.nextFloat() * 1.9F) * scale);
                    retchRoll = Mth.clamp(retchRoll + side * 3.6F * scale, -8.0F, 8.0F);
                    retchFovDip = -0.07F * scale;
                    retchSpikeAlpha = Math.max(retchSpikeAlpha, 0.65F);
                }
            }
        }
    }

    private static void handleFlashbang(
            Minecraft mc,
            Player player,
            double x,
            double y,
            double z,
            float intensity,
            float durationSec,
            boolean isMultiBang
    ) {
        spawnFlashParticles(mc, x, y, z, isMultiBang);

        float eyeProt = GogglesEffectHandler.getPlayerFlashProtection(player);
        boolean nvgActive = NvgClientHandler.isFirstPersonNvgActive();
        float tinnitusRed = ComTacAudioHandler.getPlayerTinnitusReduction(player);

        float effIntensity;
        float protScale;
        if (nvgActive) {
            effIntensity = Mth.clamp(intensity * 1.28F, 0.0F, 1.0F);
            protScale = 1.15F;
            nvgFlashOverexposure = Math.min(1.5F, Math.max(nvgFlashOverexposure, Mth.clamp(intensity * 1.48F, 0.40F, 1.5F)));
        } else {
            effIntensity = Mth.clamp(intensity * (1.0F - eyeProt), 0.0F, 1.0F);
            protScale = Math.max(0.45F, 1.0F - eyeProt * 0.55F);
        }

        if (effIntensity > 0.08F) {
            pendingAfterimageCapture = true;
            float durScale = Mth.clamp(durationSec / 4.5F, 0.35F, 1.35F) * protScale;
            float holdCurve = effIntensity * effIntensity;

            float holdSec = isMultiBang
                    ? Mth.lerp(holdCurve, 0.28F, 2.2F) * durScale
                    : Mth.lerp(holdCurve, 0.35F, 3.6F) * durScale;
            float fadeSec = isMultiBang
                    ? Mth.lerp(effIntensity, 1.4F, 6.8F) * durScale
                    : Mth.lerp(effIntensity, 1.8F, 9.5F) * durScale;

            int newHold = Math.max(5, Math.round(holdSec * 20.0F));
            int newFade = Math.max(24, Math.round(fadeSec * 20.0F));

            // P0-5 修复：上一轮已归零时直接设为 newFade，否则与当前剩余时长取 max 作为新分母，彻底消除恢复断崖
            flashPeakAlpha = Math.max(flashPeakAlpha, effIntensity);
            flashAlpha = Math.max(flashAlpha, flashPeakAlpha);
            flashHoldTicks = Math.max(flashHoldTicks, newHold);
            if (flashFadeRemainingTicks <= 0) {
                flashFadeTotalTicks = newFade;
                flashFadeRemainingTicks = newFade;
            } else {
                int merged = Math.max(flashFadeRemainingTicks, newFade);
                flashFadeTotalTicks = merged;
                flashFadeRemainingTicks = merged;
            }

            float targetAfter = Mth.clamp(effIntensity * 0.92F, 0.0F, 0.92F);
            int newAfterFade = Math.round(newFade * 1.25F);
            afterimagePeakAlpha = Math.max(afterimagePeakAlpha, targetAfter);
            afterimageAlpha = Math.max(afterimageAlpha, afterimagePeakAlpha);
            if (afterimageFadeRemainingTicks <= 0) {
                afterimageFadeTotalTicks = newAfterFade;
                afterimageFadeRemainingTicks = newAfterFade;
            } else {
                int mergedAfter = Math.max(afterimageFadeRemainingTicks, newAfterFade);
                afterimageFadeTotalTicks = mergedAfter;
                afterimageFadeRemainingTicks = mergedAfter;
            }
        }

        triggerCameraShake(Mth.clamp(intensity * (isMultiBang ? 2.8F : 3.6F), 0.45F, 4.8F), 0.84F);
        float earIntensity = Mth.clamp(intensity * (1.0F - tinnitusRed), 0.0F, 1.0F);
        if (earIntensity > 0.08F) {
            applyTinnitus(earIntensity, Math.max(0.9F, Mth.lerp(earIntensity, 1.1F, 4.0F) * (1.0F - tinnitusRed * 0.40F)));
        }
    }

    private static void handleTinnitusOnly(Player player, float intensity, float durationSec) {
        float tinnitusRed = ComTacAudioHandler.getPlayerTinnitusReduction(player);
        float earIntensity = Mth.clamp(intensity * (1.0F - tinnitusRed), 0.0F, 1.0F);
        triggerCameraShake(Mth.clamp(intensity * 2.4F, 0.35F, 3.8F), 0.85F);
        if (earIntensity > 0.06F) {
            float holdSec = Mth.lerp(earIntensity, 2.2F, 3.8F) * (1.0F - tinnitusRed * 0.40F);
            applyTinnitus(earIntensity, holdSec);
        }
    }

    private static void handleExplosion(
            Minecraft mc,
            Player player,
            double x,
            double y,
            double z,
            float rawIntensityOrRadius,
            float durationSec,
            boolean thermobaric,
            int extraColorRgb
    ) {
        spawnBlastParticles(mc, x, y, z, thermobaric);

        boolean isWpBurst = (extraColorRgb & 0xFFFFFF) == 0xFFFFFF;
        boolean isHeavyC4 = !thermobaric && ((extraColorRgb & 0xFFFFFF) == BlastDetonationEngine.AUDIO_FLAG_HEAVY_C4);
        if (isWpBurst) {
            spawnWpOctopusTrails(mc, x, y, z);
        }

        float visualBlastRadius = rawIntensityOrRadius > 1.5F ? rawIntensityOrRadius : (thermobaric ? 14.0F : 9.0F);
        double groundY = mc.level != null
                ? ThrownGrenadeEntity.findSolidGroundBelow(mc.level, x, y + 0.6D, z, 10)
                : Double.NaN;
        ShockwaveRenderer.spawnShockwave(
                x, y + 0.15D, z,
                Math.min(22.0F, visualBlastRadius * (thermobaric ? 1.15F : 1.02F)),
                groundY, thermobaric, isWpBurst
        );
        if (Double.isFinite(groundY) && Math.abs(y - groundY) <= 8.0D) {
            int waveTicks = thermobaric ? 8 : 6;
            float maxDustRadius = Math.min(18.0F, visualBlastRadius * 1.12F);
            if (DUST_WAVES.size() >= 16) {
                DUST_WAVES.remove(0);
            }
            DUST_WAVES.add(new GroundDustWave(x, groundY, z, 1.2F, maxDustRadius, waveTicks, thermobaric));
        }

        Vec3 eyePos = player.getEyePosition();
        Vec3 blastPos = new Vec3(x, y, z);
        double dist = eyePos.distanceTo(blastPos);
        float occlusion = mc.level != null ? computeBlastOcclusion(mc.level, player, eyePos, blastPos) : 0.0F;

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

        int bodyDelayTicks = dist <= 16.0D
                ? 0
                : Mth.clamp((int) Math.floor((dist - 16.0D) / 17.0D + 0.5D), 0, 10);

        if (dist <= maxDist && mc.level != null) {
            double effDist = Math.max(0.0D, dist - 6.0D);
            float rawAtten = (float) (1.0D / (1.0D + Math.pow(effDist / r0, 1.08D)));
            float edgeFade = dist <= maxDist * 0.78D
                    ? 1.0F
                    : 1.0F - smoothstep01((dist - maxDist * 0.78D) / (maxDist * 0.22D));
            float masterGain = Mth.clamp(basePeak * rawAtten * edgeFade * (1.0F - 0.25F * occlusion), 0.0F, 1.0F);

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

        float localIntensity;
        if (rawIntensityOrRadius > 1.5F) {
            float blastRadius = rawIntensityOrRadius;
            float shockRange = Math.max(20.0F, blastRadius * (thermobaric ? 4.6F : 3.4F));
            float linear = Mth.clamp(1.0F - (float) (dist / shockRange), 0.0F, 1.0F);
            localIntensity = linear * linear;
        } else {
            float distFade = Mth.clamp(1.0F - (float) (dist / 45.0D), 0.0F, 1.0F);
            localIntensity = Mth.clamp(rawIntensityOrRadius, 0.0F, 1.5F) * distFade;
        }

        if (localIntensity <= 0.03F) {
            return;
        }

        float shakeScale = thermobaric ? 7.0F : 4.8F;
        triggerCameraShake(Mth.clamp(localIntensity * shakeScale, 0.18F, thermobaric ? 8.0F : 5.8F), thermobaric ? 0.88F : 0.84F);

        if (localIntensity > 0.06F) {
            Vec3 awayHoriz = new Vec3(eyePos.x - x, 0.0D, eyePos.z - z);
            Vec3 look = player.getLookAngle();
            Vec3 forwardHoriz = new Vec3(look.x, 0.0D, look.z);
            float frontDot = 0.0F;
            float sideDot = 0.0F;
            if (awayHoriz.lengthSqr() > 1.0E-4D && forwardHoriz.lengthSqr() > 1.0E-4D) {
                Vec3 awayNorm = awayHoriz.normalize();
                Vec3 fwdNorm = forwardHoriz.normalize();
                Vec3 rightNorm = new Vec3(-fwdNorm.z, 0.0D, fwdNorm.x);
                frontDot = (float) Mth.clamp(awayNorm.dot(fwdNorm), -1.0D, 1.0D);
                sideDot = (float) Mth.clamp(awayNorm.dot(rightNorm), -1.0D, 1.0D);
            }
            float wallDamp = Mth.lerp(occlusion, 1.0F, 0.52F);
            float punchScale = Mth.clamp(localIntensity * (thermobaric ? 1.35F : 1.0F) * wallDamp, 0.0F, 1.35F);
            shockPunchPitch = Mth.clamp(shockPunchPitch + (-2.8F + frontDot * 3.6F) * punchScale, -9.5F, 8.5F);
            shockPunchRoll = Mth.clamp(shockPunchRoll + sideDot * 7.8F * punchScale, -11.0F, 11.0F);
            shockPunchYaw = Mth.clamp(shockPunchYaw + sideDot * 4.2F * punchScale, -6.5F, 6.5F);
            shockFovKick = Math.max(shockFovKick, Mth.clamp(punchScale * (thermobaric ? 0.15F : 0.105F), 0.0F, 0.16F));
            shockEdgePulse = Math.max(shockEdgePulse, Mth.clamp(punchScale * (thermobaric ? 0.46F : 0.34F), 0.0F, 0.48F));
        }

        if (thermobaric && localIntensity > 0.18F) {
            thermobaricFlash = Math.max(thermobaricFlash, Mth.clamp(localIntensity * 0.62F, 0.0F, 0.68F));
        }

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

    private static void spawnWpOctopusTrails(Minecraft mc, double x, double y, double z) {
        if (mc.level == null) {
            return;
        }
        var rand = mc.level.random;
        int trailCount = 12;
        for (int i = 0; i < trailCount; i++) {
            double yaw = (i / (double) trailCount) * Math.PI * 2.0D + (rand.nextDouble() - 0.5D) * 0.26D;
            double horizSpeed = 0.28D + rand.nextDouble() * 0.22D;
            double vy = 0.26D + rand.nextDouble() * 0.24D;
            double vx = Math.cos(yaw) * horizSpeed;
            double vz = Math.sin(yaw) * horizSpeed;
            WP_TRAILS.add(new WpOctopusTrail(x, y + 0.25D, z, vx, vy, vz, 20 + rand.nextInt(12)));
        }
    }

    private static void handleSpoonEject(Minecraft mc, double x, double y, double z) {
        if (mc.level == null) {
            return;
        }
        mc.level.playLocalSound(x, y, z, BlastSounds.GRENADE_SPOON_FLY.get(), SoundSource.PLAYERS, 0.85F, 1.05F, false);
        var rand = mc.level.random;
        double baseVx = (rand.nextDouble() - 0.5D) * 0.22D;
        double baseVz = (rand.nextDouble() - 0.5D) * 0.22D;
        for (int i = 0; i < 8; i++) {
            double frac = 0.55D + i * 0.08D;
            double vx = baseVx * frac + (rand.nextDouble() - 0.5D) * 0.05D;
            double vy = 0.14D + rand.nextDouble() * 0.12D;
            double vz = baseVz * frac + (rand.nextDouble() - 0.5D) * 0.05D;
            mc.level.addParticle(i % 2 == 0 ? ParticleTypes.CRIT : ParticleTypes.ELECTRIC_SPARK, x, y, z, vx, vy, vz);
        }
        mc.level.addParticle(ParticleTypes.SMOKE, x, y, z, baseVx * 0.2D, 0.04D, baseVz * 0.2D);
    }

    private static void spawnFlashParticles(Minecraft mc, double x, double y, double z, boolean isMultiBang) {
        if (mc.level == null) {
            return;
        }
        // 核心闪爆主光球保留 force=true，外围装饰性火花与烟尘尊重玩家“粒子：最少”画质设置
        mc.level.addParticle(ParticleTypes.FLASH, true, x, y + 0.15D, z, 0.0D, 0.0D, 0.0D);
        var rand = mc.level.random;
        int sparks = isMultiBang ? 14 : 22;
        for (int i = 0; i < sparks; i++) {
            double theta = rand.nextDouble() * Math.PI * 2.0D;
            double phi = (rand.nextDouble() - 0.3D) * Math.PI;
            double spd = 0.18D + rand.nextDouble() * 0.26D;
            mc.level.addParticle(
                    i % 3 == 0 ? ParticleTypes.END_ROD : ParticleTypes.ELECTRIC_SPARK,
                    false, x, y + 0.15D, z,
                    Math.cos(theta) * Math.cos(phi) * spd,
                    Math.sin(phi) * spd + 0.08D,
                    Math.sin(theta) * Math.cos(phi) * spd
            );
        }
        for (int i = 0; i < 6; i++) {
            mc.level.addParticle(ParticleTypes.CLOUD, false, x, y + 0.1D, z,
                    (rand.nextDouble() - 0.5D) * 0.14D, 0.05D + rand.nextDouble() * 0.06D, (rand.nextDouble() - 0.5D) * 0.14D);
        }
    }

    private static void spawnBlastParticles(Minecraft mc, double x, double y, double z, boolean thermobaric) {
        if (mc.level == null) {
            return;
        }
        // 核心爆破主体保留 force=true，外圈冲击波烟尘/火焰/火花尊重“粒子：最少”设置
        mc.level.addParticle(ParticleTypes.EXPLOSION_EMITTER, true, x, y + 0.25D, z, 0.0D, 0.0D, 0.0D);
        var rand = mc.level.random;

        int ringCount = thermobaric ? 36 : 24;
        double ringSpeed = thermobaric ? 0.55D : 0.36D;
        for (int i = 0; i < ringCount; i++) {
            double angle = (i / (double) ringCount) * Math.PI * 2.0D + (rand.nextDouble() - 0.5D) * 0.15D;
            double vx = Math.cos(angle) * ringSpeed * (0.85D + rand.nextDouble() * 0.35D);
            double vz = Math.sin(angle) * ringSpeed * (0.85D + rand.nextDouble() * 0.35D);
            mc.level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, false, x, y + 0.15D, z, vx * 0.45D, 0.04D, vz * 0.45D);
            if (thermobaric) {
                mc.level.addParticle(ParticleTypes.FLAME, false, x, y + 0.25D, z, vx * 0.72D, 0.08D + rand.nextDouble() * 0.16D, vz * 0.72D);
            } else if (i % 2 == 0) {
                mc.level.addParticle(ParticleTypes.LARGE_SMOKE, false, x, y + 0.20D, z, vx * 0.55D, 0.08D, vz * 0.55D);
            }
        }

        int sparkCount = thermobaric ? 30 : 20;
        for (int i = 0; i < sparkCount; i++) {
            double vx = (rand.nextDouble() - 0.5D) * (thermobaric ? 0.85D : 0.65D);
            double vy = 0.18D + rand.nextDouble() * (thermobaric ? 0.55D : 0.40D);
            double vz = (rand.nextDouble() - 0.5D) * (thermobaric ? 0.85D : 0.65D);
            mc.level.addParticle(i % 2 == 0 ? ParticleTypes.LAVA : ParticleTypes.FLAME, false, x, y + 0.2D, z, vx, vy, vz);
        }
    }

    private static void triggerCameraShake(float amp, float decay) {
        if (amp > cameraShakeAmp) {
            cameraShakeAmp = amp;
            cameraShakeDecay = decay;
            shakeSeedMs = System.currentTimeMillis();
        } else {
            cameraShakeAmp = Math.min(8.5F, cameraShakeAmp + amp * 0.35F);
        }
    }

    private static void applyTinnitus(float level, float peakHoldSec) {
        float clamped = Mth.clamp(level, 0.0F, 1.0F);
        tinnitusLevel = Math.max(tinnitusLevel, clamped);
        int hold = Math.max(14, Math.round(Mth.clamp(peakHoldSec, 0.8F, 4.2F) * 20.0F));
        tinnitusHoldTicks = Math.max(tinnitusHoldTicks, hold);
        // 仅跳过起爆当下 2 tick 的环境声压低，保证耳鸣音频本身 0ms 即时响起的同时不把同帧炸裂碎屑砍成 0.14x
        tinnitusMuffleGraceTicks = Math.max(tinnitusMuffleGraceTicks, 2);
    }

    private static void updateSmoothedSmoke(Minecraft mc, Vec3 camPos) {
        if (mc.level == null) {
            smoothedSmokeDensity = 0.0F;
            smoothedNonTearSmokeDensity = 0.0F;
            return;
        }
        long now = System.nanoTime();
        float dt = lastSmokeSmoothNs == 0L ? 0.016F : Mth.clamp((now - lastSmokeSmoothNs) / 1.0E9F, 0.0F, 0.10F);
        lastSmokeSmoothNs = now;

        float rawAll = TacticalSmokeCloudEntity.getLocalSmokeDensity(mc.level, camPos);
        float rawNonTear = TacticalSmokeCloudEntity.getLocalNonTearSmokeDensity(mc.level, camPos);
        float lerpAlpha = 1.0F - (float) Math.exp(-dt * 9.5F);

        boolean freshEntry = smoothedSmokeDensity <= 0.005F && rawAll > 0.005F;
        smoothedSmokeDensity = Mth.lerp(lerpAlpha, smoothedSmokeDensity, rawAll);
        smoothedNonTearSmokeDensity = Mth.lerp(lerpAlpha, smoothedNonTearSmokeDensity, rawNonTear);

        if (smoothedSmokeDensity < 0.002F && rawAll <= 0.001F) {
            smoothedSmokeDensity = 0.0F;
        }
        if (smoothedNonTearSmokeDensity < 0.002F && rawNonTear <= 0.001F) {
            smoothedNonTearSmokeDensity = 0.0F;
        }

        if (rawAll > 0.005F) {
            int rgb = TacticalSmokeCloudEntity.getLocalSmokeColorRgb(mc.level, camPos);
            float tr = ((rgb >> 16) & 0xFF) / 255.0F;
            float tg = ((rgb >> 8) & 0xFF) / 255.0F;
            float tb = (rgb & 0xFF) / 255.0F;
            if (freshEntry) {
                smoothedSmokeR = tr;
                smoothedSmokeG = tg;
                smoothedSmokeB = tb;
            } else {
                smoothedSmokeR = Mth.lerp(lerpAlpha, smoothedSmokeR, tr);
                smoothedSmokeG = Mth.lerp(lerpAlpha, smoothedSmokeG, tg);
                smoothedSmokeB = Mth.lerp(lerpAlpha, smoothedSmokeB, tb);
            }
        }
    }

    // ==================== 供其他客户端渲染器/音效处理器调用的公共状态接口 ====================

    public static float getNvgFlashOverexposure() {
        return Mth.clamp(nvgFlashOverexposure, 0.0F, 1.5F);
    }

    public static float getFlashAlpha() {
        return Mth.clamp(flashAlpha, 0.0F, 1.0F);
    }

    public static float getTinnitusMuffleFactor() {
        if (tinnitusLevel <= 0.015F || tinnitusMuffleGraceTicks > 0) {
            return 1.0F;
        }
        return Mth.clamp(1.0F - 0.86F * tinnitusLevel, 0.14F, 1.0F);
    }

    public static float getBlastTinnitusMuffleFactor() {
        if (tinnitusLevel <= 0.015F) {
            return 1.0F;
        }
        return Mth.clamp(1.0F - 0.22F * tinnitusLevel, 0.78F, 1.0F);
    }

    public static float getTinnitusPitchFactor() {
        if (tinnitusLevel <= 0.015F || tinnitusMuffleGraceTicks > 0) {
            return 1.0F;
        }
        return Mth.clamp(1.0F - 0.22F * tinnitusLevel, 0.78F, 1.0F);
    }

    public static float getCameraShakePitch() {
        float blast = 0.0F;
        if (cameraShakeAmp > 0.015F) {
            float t = (System.currentTimeMillis() - shakeSeedMs) / 1000.0F;
            blast = cameraShakeAmp * (Mth.sin(t * 42.0F) * 0.65F + Mth.cos(t * 67.0F) * 0.35F);
        }
        return blast + shockPunchPitch + coughJerkPitch;
    }

    public static float getCameraShakeYaw() {
        float blast = 0.0F;
        if (cameraShakeAmp > 0.015F) {
            float t = (System.currentTimeMillis() - shakeSeedMs) / 1000.0F;
            blast = cameraShakeAmp * 0.45F * (Mth.sin(t * 31.0F + 0.7F) * 0.60F + Mth.cos(t * 53.0F) * 0.40F);
        }
        return blast + shockPunchYaw + coughJerkYaw;
    }

    public static float getCameraShakeRoll() {
        float blast = 0.0F;
        if (cameraShakeAmp > 0.015F) {
            float t = (System.currentTimeMillis() - shakeSeedMs) / 1000.0F;
            blast = cameraShakeAmp * 0.85F * (Mth.cos(t * 36.0F + 1.1F) * 0.60F + Mth.sin(t * 59.0F) * 0.40F);
        }
        return blast + shockPunchRoll + coughJerkRoll;
    }

    public static float getShockwaveFovModifier() {
        return 1.0F + shockFovKick;
    }

    public static float getGasDistortionPitch() {
        float pitch = retchPitch;
        if (tearGasIrritation > 0.02F && activeHazardGas.isHazard()) {
            float amp = switch (activeHazardGas) {
                case TOXIN_HEAVY -> 2.45F;
                case RIOT_DISORIENT -> 2.85F;
                case CHOKE_BURST -> 1.55F;
                default -> 0.65F;
            } * tearGasIrritation;
            float t = (System.currentTimeMillis() % 120000L) / 1000.0F;
            pitch += amp * (Mth.sin(t * 2.25F) * 0.65F + Mth.cos(t * 3.85F + 0.7F) * 0.35F);
            if (activeHazardGas == GrenadeSpec.GasProfile.TOXIN_HEAVY
                    || activeHazardGas == GrenadeSpec.GasProfile.RIOT_DISORIENT) {
                pitch += (Mth.sin(t * 13.7F) * 0.55F + Mth.cos(t * 19.3F) * 0.45F) * 0.85F * tearGasIrritation;
            }
        }
        return pitch;
    }

    public static float getGasDistortionYaw() {
        if (tearGasIrritation <= 0.02F || !activeHazardGas.isHazard()) {
            return 0.0F;
        }
        float amp = switch (activeHazardGas) {
            case TOXIN_HEAVY -> 2.25F;
            case RIOT_DISORIENT -> 2.55F;
            case CHOKE_BURST -> 1.25F;
            default -> 0.55F;
        } * tearGasIrritation;
        float t = (System.currentTimeMillis() % 120000L) / 1000.0F;
        float yaw = amp * (Mth.cos(t * 1.85F + 1.3F) * 0.62F + Mth.sin(t * 3.30F) * 0.38F);
        if (activeHazardGas == GrenadeSpec.GasProfile.TOXIN_HEAVY
                || activeHazardGas == GrenadeSpec.GasProfile.RIOT_DISORIENT) {
            yaw += (Mth.cos(t * 14.9F + 0.4F) * 0.52F + Mth.sin(t * 21.1F) * 0.48F) * 0.85F * tearGasIrritation;
        }
        return yaw;
    }

    public static float getGasDistortionRoll() {
        float roll = retchRoll;
        if (tearGasIrritation > 0.02F && activeHazardGas.isHazard()) {
            float amp = switch (activeHazardGas) {
                case TOXIN_HEAVY -> 5.80F;
                case RIOT_DISORIENT -> 6.60F;
                case CHOKE_BURST -> 3.20F;
                default -> 1.30F;
            } * tearGasIrritation;
            float t = (System.currentTimeMillis() % 120000L) / 1000.0F;
            roll += amp * (Mth.sin(t * 1.65F) * 0.68F + Mth.cos(t * 2.95F + 0.5F) * 0.32F);
        }
        return roll;
    }

    public static float getGasDistortionFovModifier() {
        float mod = 1.0F + retchFovDip;
        if (tearGasIrritation > 0.02F && activeHazardGas.isHazard()) {
            float amp = switch (activeHazardGas) {
                case TOXIN_HEAVY -> 0.088F;
                case RIOT_DISORIENT -> 0.080F;
                case CHOKE_BURST -> 0.055F;
                default -> 0.022F;
            } * tearGasIrritation;
            float t = (System.currentTimeMillis() % 120000L) / 1000.0F;
            mod += (Mth.sin(t * 2.10F) * 0.68F + Mth.cos(t * 3.70F) * 0.32F) * amp;
        }
        return Mth.clamp(mod, 0.78F, 1.18F);
    }

    /**
     * 当玩家身处浓烟核心、全屏烟幕盲障已基本完全不透明（>=0.945）时返回 true，
     * 供 SmokeCloudRenderer 跳过背后 3D 贴脸大云片，大幅节省 GPU 像素填充率。
     */
    public static boolean isScreenFullyOccludedBySmokeVeil() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return false;
        }
        boolean oculus = TaskLightSpotlightRenderer.isOculusShaderActive();
        float veilStart = oculus ? 0.045F : 0.12F;
        if (smoothedNonTearSmokeDensity <= veilStart) {
            return false;
        }
        float veilMaxAlpha = oculus ? 0.97F : 0.96F;
        float denom = Math.max(0.10F, (oculus ? 0.62F : 0.72F) - veilStart);
        float u = Mth.clamp((smoothedNonTearSmokeDensity - veilStart) / denom, 0.0F, 1.0F);
        float veilAlpha = (u * u * (3.0F - 2.0F * u)) * veilMaxAlpha;
        return veilAlpha >= 0.945F;
    }

    // ==================== GameRenderer.render 后世界阶段统一全屏后效入口（免疫 F1 与去暗角 mod） ====================

    public static void renderPostWorldScreenEffects(float partialTicks) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.level == null) {
            return;
        }

        // 先捕获 3D 最终帧残影（含光影包 final 画面，且不含 HUD/准星）
        if (pendingAfterimageCapture) {
            pendingAfterimageCapture = false;
            captureMainFrameAfterimage();
        }

        // 确保开启光影包跳过 RenderFog 时，烟内平滑密度仍每帧及时刷新
        updateSmoothedSmoke(mc, mc.gameRenderer.getMainCamera().getPosition());

        boolean oculus = TaskLightSpotlightRenderer.isOculusShaderActive();
        float veilStart = oculus ? 0.045F : 0.12F;
        float veilMaxAlpha = oculus ? 0.97F : 0.96F;
        boolean hasSmokeVeil = smoothedNonTearSmokeDensity > veilStart;

        if (!hasSmokeVeil && afterimageAlpha <= 0.01F && flashAlpha <= 0.01F
                && thermobaricFlash <= 0.01F && shockEdgePulse <= 0.01F && tearGasIrritation <= 0.01F) {
            return;
        }

        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();
        boolean darkMode = BastionConfig.FLASHBANG_DARK_MODE.get();
        GuiGraphics g = new GuiGraphics(mc, mc.renderBuffers().bufferSource());

        try {
            // 0) 烟幕内部全盲遮罩（光影模式下起点降至 0.045F 兜底接管烟内致盲）
            if (hasSmokeVeil) {
                float denom = Math.max(0.10F, (oculus ? 0.62F : 0.72F) - veilStart);
                float u = Mth.clamp((smoothedNonTearSmokeDensity - veilStart) / denom, 0.0F, 1.0F);
                float veilAlpha = (u * u * (3.0F - 2.0F * u)) * veilMaxAlpha;
                if (veilAlpha > 0.01F) {
                    float skyFactor = Mth.clamp(0.42F + 0.58F * mc.level.getSkyDarken(partialTicks), 0.42F, 1.0F);
                    int vr = Mth.clamp(Math.round(smoothedSmokeR * skyFactor * 255.0F), 0, 255);
                    int vg = Mth.clamp(Math.round(smoothedSmokeG * skyFactor * 255.0F), 0, 255);
                    int vb = Mth.clamp(Math.round(smoothedSmokeB * skyFactor * 255.0F), 0, 255);
                    int va = Mth.clamp(Math.round(veilAlpha * 255.0F), 0, 255);
                    g.fill(0, 0, w, h, (va << 24) | (vr << 16) | (vg << 8) | vb);
                }
            }

            // 1) 闪光弹视网膜定格残影（afterimage）
            if (afterimageAlpha > 0.01F && afterimageReady && afterimageTarget != null) {
                g.flush();
                drawAfterimageQuad(g, w, h, afterimageAlpha, darkMode);
            }

            // 2) 闪光白屏（或暗色护眼深灰黑屏）
            if (flashAlpha > 0.01F) {
                int alphaByte = Mth.clamp(Math.round(flashAlpha * 255.0F), 0, 255);
                int baseRgb = darkMode ? 0x101520 : 0xFAFCF2;
                g.fill(0, 0, w, h, (alphaByte << 24) | baseRgb);
            }

            // 3) 温压弹近距热浪橙红闪光边缘
            if (thermobaricFlash > 0.01F) {
                int alphaByte = Mth.clamp(Math.round(thermobaricFlash * 140.0F), 0, 180);
                int edgeH = Math.max(24, h / 4);
                int col = (alphaByte << 24) | 0xFF6B1A;
                int clear = 0x00FF6B1A;
                g.fillGradient(0, 0, w, edgeH, col, clear);
                g.fillGradient(0, h - edgeH, w, h, clear, col);
            }

            // 3b) 爆炸气浪冲击波四边瞬时压迫晕影（中性淡灰白，低饱和防抢眼）
            if (shockEdgePulse > 0.01F) {
                int edgeAlpha = Mth.clamp(Math.round(shockEdgePulse * 170.0F), 0, 85);
                if (edgeAlpha > 1) {
                    int edgeH = Math.max(20, h / 6);
                    int edgeW = Math.max(24, w / 7);
                    int col = (edgeAlpha << 24) | 0xE4EBF2;
                    int clear = 0x00E4EBF2;
                    g.fillGradient(0, 0, w, edgeH, col, clear);
                    g.fillGradient(0, h - edgeH, w, h, clear, col);
                    g.flush();
                    drawHorizontalEdgeGradient(g, 0, 0, edgeW, h, col, clear);
                    drawHorizontalEdgeGradient(g, w - edgeW, 0, w, h, clear, col);
                }
            }

            // 4) 硬核 CS 催泪 / VMW 无色气雾直接视野扭曲 + 轻量生理边角反馈（不受 F1 隐藏 HUD 影响）
            if (tearGasIrritation > 0.01F) {
                float eyeProt = GogglesEffectHandler.getPlayerTearGasProtection(player);
                float visualScale = (activeHazardGas.usesHiddenDebuff() || eyeProt < 0.62F) ? 1.0F : 0.30F;
                float vis = Mth.clamp(tearGasIrritation * visualScale, 0.0F, 1.0F);
                if (vis > 0.015F) {
                    renderGasDistortionMesh(mc, g, w, h, vis, activeHazardGas);
                    renderTearGasOverlay(mc, g, w, h, vis);
                }
            }

            g.flush();
        } finally {
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.defaultBlendFunc();
            RenderSystem.enableDepthTest();
        }
    }

    private static void renderTearGasOverlay(Minecraft mc, GuiGraphics g, int w, int h, float vis) {
        float timeSec = (System.currentTimeMillis() % 60000L) / 1000.0F;
        float pulse = 0.86F + 0.14F * Mth.sin(timeSec * 4.5F);
        float bloodPulse = 0.68F + 0.32F * Mth.sin(timeSec * 6.2F + 1.2F);

        if (activeHazardGas == GrenadeSpec.GasProfile.TOXIN_HEAVY) {
            // VMW 风格无色神经毒素：绝不敷任何绿雾/黄滤镜，仅以微弱暗边缺氧感配合屏幕帧缓冲扭曲
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableDepthTest();
            if (!tearGasFilterApplied) {
                mc.getTextureManager().getTexture(TEX_TEAR_GAS_VIGNETTE).setFilter(true, false);
                tearGasFilterApplied = true;
            }
            RenderSystem.setShaderColor(0.08F, 0.09F, 0.10F,
                    Mth.clamp(vis * 0.42F * pulse + retchSpikeAlpha * 0.34F, 0.0F, 0.72F));
            g.blit(TEX_TEAR_GAS_VIGNETTE, 0, 0, w, h, 0.0F, 0.0F, 256, 256, 256, 256);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            float lidMix = Math.max(blinkWaveAlpha * vis * 0.65F, retchSpikeAlpha * 0.55F);
            if (lidMix > 0.04F) {
                float squint = Mth.clamp(lidMix, 0.0F, 0.75F);
                int lidH = Math.round(h * 0.28F * squint);
                int lidAlpha = Mth.clamp(Math.round(squint * 165.0F), 0, 180);
                if (lidH > 0) {
                    g.fillGradient(0, 0, w, lidH, (lidAlpha << 24) | 0x080A0D, 0x080A0D);
                    g.fillGradient(0, h - lidH, w, h, 0x080A0D, (lidAlpha << 24) | 0x080A0D);
                }
            }
            return;
        }

        if (activeHazardGas == GrenadeSpec.GasProfile.CHOKE_BURST) {
            // 速效窒息：收紧的暗色缺氧隧道晕影 + 心跳搏动
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableDepthTest();
            if (!tearGasFilterApplied) {
                mc.getTextureManager().getTexture(TEX_TEAR_GAS_VIGNETTE).setFilter(true, false);
                tearGasFilterApplied = true;
            }
            RenderSystem.setShaderColor(0.05F, 0.06F, 0.08F,
                    Mth.clamp(vis * 0.72F * pulse + retchSpikeAlpha * 0.30F, 0.0F, 0.88F));
            g.blit(TEX_TEAR_GAS_VIGNETTE, 0, 0, w, h, 0.0F, 0.0F, 256, 256, 256, 256);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            return;
        }

        int filmRgb;
        float vr, vg, vb;
        float filmMult;
        float vigMult;
        float bloodMult;
        switch (activeHazardGas) {
            case RIOT_DISORIENT -> {
                filmRgb = 0xC49C34;
                vr = 0.62F; vg = 0.56F; vb = 0.34F;
                filmMult = 0.0F;
                vigMult = 0.36F;
                bloodMult = 0.24F;
            }
            case CORROSIVE_MIST -> {
                filmRgb = 0xB8822A;
                vr = 0.74F; vg = 0.50F; vb = 0.18F;
                filmMult = 0.40F;
                vigMult = 0.55F;
                bloodMult = 0.38F;
            }
            default -> {
                filmRgb = 0xB8CC48;
                vr = 0.74F; vg = 0.82F; vb = 0.28F;
                filmMult = 1.0F;
                vigMult = 0.88F;
                bloodMult = 0.64F;
            }
        }

        if (filmMult > 0.01F) {
            int filmAlpha = Mth.clamp(Math.round(vis * 54.0F * pulse * filmMult), 0, 72);
            if (filmAlpha > 0) {
                g.fill(0, 0, w, h, (filmAlpha << 24) | filmRgb);
            }
        }

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        if (!tearGasFilterApplied) {
            mc.getTextureManager().getTexture(TEX_TEAR_GAS_VIGNETTE).setFilter(true, false);
            tearGasFilterApplied = true;
        }

        RenderSystem.setShaderColor(vr, vg, vb, Mth.clamp(vis * vigMult * pulse, 0.0F, 0.92F));
        g.blit(TEX_TEAR_GAS_VIGNETTE, 0, 0, w, h, 0.0F, 0.0F, 256, 256, 256, 256);

        if (bloodMult > 0.01F) {
            RenderSystem.setShaderColor(0.76F, 0.11F, 0.11F, Mth.clamp(vis * bloodMult * bloodPulse, 0.0F, 0.74F));
            g.blit(TEX_TEAR_GAS_VIGNETTE, 0, 0, w, h, 0.0F, 0.0F, 256, 256, 256, 256);
        }

        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        if (blinkWaveAlpha > 0.02F) {
            float squint = Mth.clamp(blinkWaveAlpha * vis, 0.0F, 1.0F);
            int lidH = Math.round(h * 0.34F * squint);
            int lidAlpha = Mth.clamp(Math.round(squint * 190.0F), 0, 205);
            int lidRgb = 0x161B12;
            if (lidH > 0) {
                g.fillGradient(0, 0, w, lidH, (lidAlpha << 24) | lidRgb, lidRgb);
                g.fillGradient(0, h - lidH, w, h, lidRgb, (lidAlpha << 24) | lidRgb);
            }
            if (activeHazardGas != GrenadeSpec.GasProfile.RIOT_DISORIENT) {
                int tearWashA = Mth.clamp(Math.round(squint * 88.0F * filmMult), 0, 105);
                if (tearWashA > 0) {
                    g.fill(0, 0, w, h, (tearWashA << 24) | 0xDDE8B2);
                }
            }
        }
    }

    // ==================== Forge 客户端事件订阅 ====================

    @SubscribeEvent(priority = EventPriority.LOW, receiveCanceled = true)
    public static void onRenderFog(ViewportEvent.RenderFog event) {
        if (event.getMode() != net.minecraft.client.renderer.FogRenderer.FogMode.FOG_TERRAIN) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        Vec3 camPos = event.getCamera().getPosition();
        updateSmoothedSmoke(mc, camPos);
        float smoothD = smoothedSmokeDensity;
        if (smoothD <= 0.002F) {
            return;
        }

        float origNear = event.getNearPlaneDistance();
        float origFar = event.getFarPlaneDistance();
        boolean isTearOnly = smoothedNonTearSmokeDensity < 0.04F && smoothD > 0.005F;
        float k = smoothD * smoothD;
        float targetFar = Mth.lerp(Mth.clamp(smoothD * 1.4F, 0.0F, 1.0F), origFar, Math.min(origFar, 18.0F));
        targetFar = Mth.lerp(k, targetFar, isTearOnly ? 5.5F : 1.35F);
        float targetNear = Mth.lerp(Mth.clamp(smoothD * 1.6F, 0.0F, 1.0F), origNear, isTearOnly ? 1.2F : 0.15F);

        event.setNearPlaneDistance(Math.min(origNear, targetNear));
        event.setFarPlaneDistance(Math.min(origFar, targetFar));
        event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onComputeFogColor(ViewportEvent.ComputeFogColor event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        float smoothD = smoothedSmokeDensity;
        if (smoothD <= 0.002F) {
            return;
        }
        float skyFactor = Mth.clamp(0.42F + 0.58F * mc.level.getSkyDarken((float) event.getPartialTick()), 0.42F, 1.0F);
        float u = Mth.clamp(smoothD / 0.55F, 0.0F, 1.0F);
        float blend = u * u * (3.0F - 2.0F * u);
        event.setRed(Mth.lerp(blend, event.getRed(), smoothedSmokeR * skyFactor));
        event.setGreen(Mth.lerp(blend, event.getGreen(), smoothedSmokeG * skyFactor));
        event.setBlue(Mth.lerp(blend, event.getBlue(), smoothedSmokeB * skyFactor));
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.level == null || !player.isAlive()) {
            resetAll();
            return;
        }
        if (mc.isPaused()) {
            return;
        }
        DetonatorAnimController.tickClient();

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

        // 2) M34 白磷八爪鱼抛物烟迹粒子步进（装饰粒子 force=false 尊重“粒子：最少”设置）
        if (!WP_TRAILS.isEmpty()) {
            Iterator<WpOctopusTrail> it = WP_TRAILS.iterator();
            while (it.hasNext()) {
                WpOctopusTrail trail = it.next();
                trail.x += trail.vx;
                trail.y += trail.vy;
                trail.z += trail.vz;
                trail.vy -= 0.036D;
                trail.vx *= 0.96D;
                trail.vz *= 0.96D;

                mc.level.addParticle(
                        new DustParticleOptions(new Vector3f(0.96F, 0.97F, 1.0F), 2.8F),
                        false, trail.x, trail.y, trail.z,
                        trail.vx * 0.12D, 0.018D, trail.vz * 0.12D
                );
                if (trail.ticksLeft % 2 == 0) {
                    mc.level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, false, trail.x, trail.y, trail.z, 0.0D, 0.025D, 0.0D);
                }
                if (trail.ticksLeft > 6 && trail.ticksLeft % 3 == 0) {
                    mc.level.addParticle(ParticleTypes.END_ROD, false, trail.x, trail.y, trail.z, 0.0D, 0.0D, 0.0D);
                }
                if (--trail.ticksLeft <= 0) {
                    it.remove();
                }
            }
        }

        // 2b) 贴地高速扬尘冲击波步进（按地表实际方块材质卷起尘屑/水花，respect force=false）
        if (!DUST_WAVES.isEmpty()) {
            var rand = mc.level.random;
            BlockPos.MutableBlockPos groundCursor = new BlockPos.MutableBlockPos();
            Iterator<GroundDustWave> it = DUST_WAVES.iterator();
            while (it.hasNext()) {
                GroundDustWave wave = it.next();
                wave.tickIndex++;
                float frac = Mth.clamp(wave.tickIndex / (float) wave.totalTicks, 0.0F, 1.0F);
                float curR = Mth.lerp((float) Math.pow(frac, 0.65D), wave.startRadius, wave.maxRadius);
                int samples = wave.thermobaric ? 24 : 16;
                double baseAngle = wave.tickIndex * 0.37D;
                for (int i = 0; i < samples; i++) {
                    double ang = baseAngle + (i / (double) samples) * (Math.PI * 2.0D) + (rand.nextDouble() - 0.5D) * 0.22D;
                    double cosA = Math.cos(ang);
                    double sinA = Math.sin(ang);
                    double px = wave.x + cosA * curR;
                    double pz = wave.z + sinA * curR;
                    int bx = Mth.floor(px);
                    int bz = Mth.floor(pz);
                    int startY = Mth.floor(wave.groundY + 1.2D);
                    BlockState surfaceState = null;
                    double spawnY = wave.groundY + 0.12D;
                    for (int dy = 0; dy <= 3; dy++) {
                        groundCursor.set(bx, startY - dy, bz);
                        if (!mc.level.isLoaded(groundCursor)) {
                            break;
                        }
                        BlockState st = mc.level.getBlockState(groundCursor);
                        if (!st.getFluidState().isEmpty()) {
                            surfaceState = st;
                            spawnY = (startY - dy) + 1.05D;
                            break;
                        }
                        if (!st.isAir() && !st.getCollisionShape(mc.level, groundCursor).isEmpty()) {
                            surfaceState = st;
                            spawnY = (startY - dy) + 1.08D;
                            break;
                        }
                    }
                    if (surfaceState == null) {
                        continue;
                    }
                    double outSpeed = (wave.thermobaric ? 0.36D : 0.24D) * (1.15D - 0.55D * frac);
                    double upSpeed = 0.08D + rand.nextDouble() * (wave.thermobaric ? 0.14D : 0.09D);
                    if (!surfaceState.getFluidState().isEmpty()) {
                        mc.level.addParticle(ParticleTypes.SPLASH, false, px, spawnY, pz,
                                cosA * outSpeed, upSpeed * 1.4D, sinA * outSpeed);
                    } else {
                        mc.level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, surfaceState), false,
                                px, spawnY, pz, cosA * outSpeed, upSpeed, sinA * outSpeed);
                    }
                    if ((i & 3) == 0) {
                        mc.level.addParticle(ParticleTypes.CLOUD, false, px, spawnY + 0.08D, pz,
                                cosA * outSpeed * 0.95D, 0.03D + rand.nextDouble() * 0.04D, sinA * outSpeed * 0.95D);
                    }
                }
                if (wave.tickIndex >= wave.totalTicks) {
                    it.remove();
                }
            }
        }

        // 3) 闪光白屏非线性慢恢复
        if (flashHoldTicks > 0) {
            flashHoldTicks--;
            flashAlpha = flashPeakAlpha;
        } else if (flashFadeRemainingTicks > 0) {
            flashFadeRemainingTicks--;
            float t = Mth.clamp(flashFadeRemainingTicks / (float) Math.max(1, flashFadeTotalTicks), 0.0F, 1.0F);
            flashAlpha = flashPeakAlpha * (float) Math.pow(t, 2.2D);
            if (flashFadeRemainingTicks <= 0) {
                flashAlpha = 0.0F;
                flashPeakAlpha = 0.0F;
                flashFadeTotalTicks = 150;
            }
        }

        // 4) 顽固视网膜定格残影衰减
        if (flashHoldTicks > 0) {
            afterimageAlpha = afterimagePeakAlpha;
        } else if (afterimageFadeRemainingTicks > 0) {
            afterimageFadeRemainingTicks--;
            float t = Mth.clamp(afterimageFadeRemainingTicks / (float) Math.max(1, afterimageFadeTotalTicks), 0.0F, 1.0F);
            afterimageAlpha = afterimagePeakAlpha * (float) Math.pow(t, 1.65D);
            if (afterimageFadeRemainingTicks <= 0) {
                afterimageAlpha = 0.0F;
                afterimagePeakAlpha = 0.0F;
                afterimageFadeTotalTicks = 190;
                afterimageReady = false;
            }
        }

        // 5) NVG 强光过曝自动门控回落
        if (nvgFlashOverexposure > 0.0F) {
            nvgFlashOverexposure = Math.max(0.0F, nvgFlashOverexposure * 0.955F - 0.008F);
        }

        // 6) 温压闪光回落
        if (thermobaricFlash > 0.0F) {
            thermobaricFlash = Math.max(0.0F, thermobaricFlash - 0.042F);
        }

        // 7) 爆破镜头震荡、定向气压掀仰与咳嗽三轴抽动回弹
        if (cameraShakeAmp > 0.0F) {
            cameraShakeAmp *= cameraShakeDecay;
            if (cameraShakeAmp < 0.015F) {
                cameraShakeAmp = 0.0F;
            }
        }
        shockPunchPitch *= 0.75F;
        shockPunchYaw *= 0.75F;
        shockPunchRoll *= 0.75F;
        if (Math.abs(shockPunchPitch) < 0.02F) shockPunchPitch = 0.0F;
        if (Math.abs(shockPunchYaw) < 0.02F) shockPunchYaw = 0.0F;
        if (Math.abs(shockPunchRoll) < 0.02F) shockPunchRoll = 0.0F;
        shockFovKick *= 0.70F;
        if (shockFovKick < 0.001F) {
            shockFovKick = 0.0F;
        }
        if (shockEdgePulse > 0.0F) {
            shockEdgePulse = Math.max(0.0F, shockEdgePulse - 0.085F);
        }
        coughJerkPitch *= 0.72F;
        coughJerkYaw *= 0.72F;
        coughJerkRoll *= 0.72F;
        if (Math.abs(coughJerkPitch) < 0.02F) coughJerkPitch = 0.0F;
        if (Math.abs(coughJerkYaw) < 0.02F) coughJerkYaw = 0.0F;
        if (Math.abs(coughJerkRoll) < 0.02F) coughJerkRoll = 0.0F;

        // 8) 硬核 CS 催泪 / 特种气雾刺激度跟踪、服务端残留同步与剧烈干呕痉挛（支持牛奶洗消快速归零）
        boolean gasMasked = HelmetStorage.hasActiveGasMask(player);
        GrenadeSpec.GasProfile activeGas = TacticalSmokeCloudEntity.getLocalHazardGasProfile(mc.level, player.getEyePosition());
        long nowMs = System.currentTimeMillis();
        boolean syncedValid = (nowMs - lastGasSyncMs) < 1600L
                && syncedGasProfile.isHazard()
                && syncedGasResidualSec > 0.05F;
        if (!syncedValid) {
            syncedGasProfile = GrenadeSpec.GasProfile.NONE;
            syncedGasIntensity = 0.0F;
            syncedGasResidualSec = 0.0F;
            syncedInCloud = false;
        }

        if (milkFlushTicks > 0) {
            milkFlushTicks--;
            tearGasIrritation = Math.max(0.0F, tearGasIrritation - 0.14F);
            blinkWaveAlpha = 0.0F;
            if (tearGasIrritation <= 0.01F) {
                activeHazardGas = GrenadeSpec.GasProfile.NONE;
            }
        } else if (syncedValid) {
            activeHazardGas = activeGas.isHazard() ? activeGas : syncedGasProfile;
            float target = activeGas.isHazard() ? Math.max(tearGasIrritation + 0.042F, syncedGasIntensity) : syncedGasIntensity;
            target = Mth.clamp(target, 0.0F, 1.0F);
            if (tearGasIrritation < target) {
                tearGasIrritation = Math.min(target, tearGasIrritation + 0.055F);
            } else {
                tearGasIrritation = Math.max(target, tearGasIrritation - 0.025F);
            }
        } else if (gasMasked) {
            tearGasIrritation = Math.max(0.0F, tearGasIrritation - 0.12F);
            blinkWaveAlpha = 0.0F;
            if (tearGasIrritation <= 0.01F) {
                activeHazardGas = GrenadeSpec.GasProfile.NONE;
            }
        } else if (activeGas.isHazard()) {
            activeHazardGas = activeGas;
            tearGasIrritation = Math.min(1.0F, tearGasIrritation + 0.042F);
        } else if (tearGasIrritation > 0.0F) {
            tearGasIrritation = Math.max(0.0F, tearGasIrritation - 0.010F);
            if (tearGasIrritation <= 0.01F) {
                activeHazardGas = GrenadeSpec.GasProfile.NONE;
            }
        }

        retchPitch *= 0.83F;
        retchRoll *= 0.85F;
        retchFovDip *= 0.86F;
        if (Math.abs(retchPitch) < 0.02F) retchPitch = 0.0F;
        if (Math.abs(retchRoll) < 0.02F) retchRoll = 0.0F;
        if (Math.abs(retchFovDip) < 0.002F) retchFovDip = 0.0F;
        if (retchSpikeAlpha > 0.0F) {
            retchSpikeAlpha = Math.max(0.0F, retchSpikeAlpha - 0.065F);
        }

        boolean allowToxicEffects = (syncedValid || !gasMasked) && tearGasIrritation > 0.22F
                && !player.isCreative() && !player.isSpectator();
        if (allowToxicEffects) {
            if (--blinkCooldownTicks <= 0) {
                blinkWaveAlpha = 1.0F;
                blinkCooldownTicks = 36 + mc.level.random.nextInt(30);
            }
            float eyeProt = GogglesEffectHandler.getPlayerTearGasProtection(player);
            if (syncedValid || activeHazardGas.usesHiddenDebuff() || eyeProt < 0.85F) {
                if (--coughCooldownTicks <= 0) {
                    var rand = mc.level.random;
                    float coughScale = (!activeHazardGas.usesHiddenDebuff() && !syncedValid && eyeProt >= 0.62F) ? 0.45F : 1.0F;
                    boolean stealthGas = activeHazardGas == GrenadeSpec.GasProfile.TOXIN_HEAVY;
                    coughCooldownTicks = stealthGas ? (38 + rand.nextInt(28)) : (22 + rand.nextInt(19));
                    mc.level.playLocalSound(
                            player.getX(), player.getEyeY(), player.getZ(),
                            BlastSounds.BLAST_COUGH.get(),
                            SoundSource.PLAYERS,
                            Mth.clamp((0.68F + 0.32F * tearGasIrritation) * coughScale * (stealthGas ? 0.82F : 1.0F), 0.20F, 1.0F),
                            0.88F + rand.nextFloat() * 0.20F,
                            false
                    );
                    coughJerkPitch += (4.4F + rand.nextFloat() * 2.8F) * coughScale;
                    coughJerkYaw += ((rand.nextFloat() * 2.0F) - 1.0F) * 3.8F * coughScale;
                    coughJerkRoll += ((rand.nextFloat() * 2.0F) - 1.0F) * 5.0F * coughScale;
                }
            }
        } else {
            coughCooldownTicks = Math.min(coughCooldownTicks, 18);
        }
        if (blinkWaveAlpha > 0.0F) {
            blinkWaveAlpha = Math.max(0.0F, blinkWaveAlpha - 0.11F);
        }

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

    @SubscribeEvent
    public static void onClientLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        resetAll();
        TacticalSmokeCloudEntity.clearClientCache();
        IncendiaryPoolEntity.clearClientCache();
        SmokeCloudRenderer.clearHeightCache();
        ShockwaveRenderer.clearAll();
        IncendiaryPoolRenderer.clearSurfaceCache();
        ThrownGrenadeRenderer.clearTransitions();
        ExplosiveClientOverlay.clearAll();
        com.taczbastion.client.screen.TacticalUiNodes.resetAnimations();
        DetonatorAnimController.clear();
        tearGasFilterApplied = false;
        releaseAfterimageTarget();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            resetAll();
            TacticalSmokeCloudEntity.clearClientCache();
            IncendiaryPoolEntity.clearClientCache();
            SmokeCloudRenderer.clearHeightCache();
            ShockwaveRenderer.clearAll();
            IncendiaryPoolRenderer.clearSurfaceCache();
            ThrownGrenadeRenderer.clearTransitions();
            ExplosiveClientOverlay.clearAll();
            com.taczbastion.client.screen.TacticalUiNodes.resetAnimations();
            DetonatorAnimController.clear();
            tearGasFilterApplied = false;
            releaseAfterimageTarget();
        }
    }

    public static void resetFilterFlags() {
        tearGasFilterApplied = false;
    }

    private static void releaseAfterimageTarget() {
        TextureTarget target = afterimageTarget;
        afterimageTarget = null;
        afterimageReady = false;
        TextureTarget gasTarget = gasDistortTarget;
        gasDistortTarget = null;
        destroyTargetSafely(target);
        destroyTargetSafely(gasTarget);
    }

    private static void destroyTargetSafely(TextureTarget target) {
        if (target != null) {
            if (RenderSystem.isOnRenderThread()) {
                target.destroyBuffers();
            } else {
                RenderSystem.recordRenderCall(target::destroyBuffers);
            }
        }
    }

    private static void renderGasDistortionMesh(
            Minecraft mc,
            GuiGraphics g,
            int w,
            int h,
            float vis,
            GrenadeSpec.GasProfile profile
    ) {
        RenderTarget mainTarget = mc.getMainRenderTarget();
        int width = mainTarget.width;
        int height = mainTarget.height;
        if (width <= 0 || height <= 0 || vis <= 0.015F) {
            return;
        }
        g.flush();

        if (gasDistortTarget == null || gasDistortTarget.width != width || gasDistortTarget.height != height) {
            if (gasDistortTarget != null) {
                gasDistortTarget.destroyBuffers();
            }
            gasDistortTarget = new TextureTarget(width, height, false, Minecraft.ON_OSX);
            try {
                GlStateManager._bindTexture(gasDistortTarget.getColorTextureId());
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            } finally {
                GlStateManager._bindTexture(0);
            }
        }

        try {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, mainTarget.frameBufferId);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, gasDistortTarget.frameBufferId);
            GL30.glBlitFramebuffer(
                    0, 0, width, height,
                    0, 0, width, height,
                    GL11.GL_COLOR_BUFFER_BIT,
                    GL11.GL_LINEAR
            );
        } finally {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, 0);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, 0);
            mainTarget.bindWrite(false);
        }

        float waveAmp;
        float ghostOffset;
        float ghostAlpha;
        float zoom;
        float surge = retchSpikeAlpha;
        switch (profile) {
            case TOXIN_HEAVY -> {
                waveAmp = 0.034F * vis + 0.018F * surge;
                ghostOffset = 0.022F * vis + 0.016F * surge;
                ghostAlpha = Mth.clamp(0.42F * vis + 0.16F * surge, 0.0F, 0.56F);
                zoom = Math.max(0.90F, 1.0F - 0.068F * vis - 0.020F * surge);
            }
            case RIOT_DISORIENT -> {
                waveAmp = 0.030F * vis + 0.020F * surge;
                ghostOffset = 0.032F * vis + 0.020F * surge;
                ghostAlpha = Mth.clamp(0.48F * vis + 0.18F * surge, 0.0F, 0.62F);
                zoom = Math.max(0.90F, 1.0F - 0.066F * vis - 0.022F * surge);
            }
            case CHOKE_BURST -> {
                waveAmp = 0.020F * vis + 0.012F * surge;
                ghostOffset = 0.012F * vis + 0.010F * surge;
                ghostAlpha = Mth.clamp(0.30F * vis + 0.12F * surge, 0.0F, 0.44F);
                zoom = Math.max(0.90F, 1.0F - 0.055F * vis - 0.018F * surge);
            }
            case CORROSIVE_MIST -> {
                waveAmp = 0.012F * vis + 0.006F * surge;
                ghostOffset = 0.006F * vis;
                ghostAlpha = 0.18F * vis;
                zoom = Math.max(0.94F, 1.0F - 0.032F * vis);
            }
            default -> {
                waveAmp = 0.008F * vis;
                ghostOffset = 0.006F * vis;
                ghostAlpha = 0.18F * vis;
                zoom = Math.max(0.95F, 1.0F - 0.025F * vis);
            }
        }

        final int cols = 24;
        final int rows = 14;
        float t = (System.currentTimeMillis() % 120000L) / 1000.0F;
        Matrix4f mat = g.pose().last().pose();

        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableBlend();
        try {
            RenderSystem.setShader(GameRenderer::getPositionTexShader);
            RenderSystem.setShaderTexture(0, gasDistortTarget.getColorTextureId());
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            emitDistortionMeshPass(mat, w, h, cols, rows, t, zoom, waveAmp, 0.0F, false);

            if (ghostAlpha > 0.02F) {
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                RenderSystem.setShaderColor(0.95F, 0.97F, 1.00F, Mth.clamp(ghostAlpha, 0.0F, 0.56F));
                emitDistortionMeshPass(mat, w, h, cols, rows, t + 1.35F, Math.max(0.90F, zoom - 0.014F * vis),
                        waveAmp * 0.72F, ghostOffset, true);
                if (vis > 0.42F && (profile == GrenadeSpec.GasProfile.TOXIN_HEAVY
                        || profile == GrenadeSpec.GasProfile.RIOT_DISORIENT)) {
                    RenderSystem.setShaderColor(0.92F, 0.94F, 0.98F, Mth.clamp(ghostAlpha * 0.52F, 0.0F, 0.34F));
                    emitDistortionMeshPass(mat, w, h, cols, rows, t + 2.85F, Math.max(0.90F, zoom - 0.022F * vis),
                            waveAmp * 0.65F, -ghostOffset * 0.85F, true);
                }
            }
        } finally {
            RenderSystem.setShaderTexture(0, 0);
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.defaultBlendFunc();
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
        }
    }

    private static void emitDistortionMeshPass(
            Matrix4f mat,
            int w,
            int h,
            int cols,
            int rows,
            float t,
            float zoom,
            float waveAmp,
            float ghostShift,
            boolean secondaryGhost
    ) {
        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        try {
            buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            for (int iy = 0; iy < rows; iy++) {
                float ny0 = iy / (float) rows;
                float ny1 = (iy + 1) / (float) rows;
                float py0 = h * (1.0F - ny0);
                float py1 = h * (1.0F - ny1);
                for (int ix = 0; ix < cols; ix++) {
                    float nx0 = ix / (float) cols;
                    float nx1 = (ix + 1) / (float) cols;
                    float px0 = w * nx0;
                    float px1 = w * nx1;

                    addWarpedVertex(buf, mat, px0, py0, nx0, ny0, t, zoom, waveAmp, ghostShift, secondaryGhost);
                    addWarpedVertex(buf, mat, px1, py0, nx1, ny0, t, zoom, waveAmp, ghostShift, secondaryGhost);
                    addWarpedVertex(buf, mat, px1, py1, nx1, ny1, t, zoom, waveAmp, ghostShift, secondaryGhost);
                    addWarpedVertex(buf, mat, px0, py1, nx0, ny1, t, zoom, waveAmp, ghostShift, secondaryGhost);
                }
            }
            BufferUploader.drawWithShader(buf.end());
        } finally {
            if (buf.building()) {
                buf.discard();
            }
        }
    }

    private static void addWarpedVertex(
            BufferBuilder buf,
            Matrix4f mat,
            float x,
            float y,
            float nx,
            float ny,
            float t,
            float zoom,
            float waveAmp,
            float ghostShift,
            boolean secondaryGhost
    ) {
        float baseU = 0.5F + (nx - 0.5F) * zoom;
        float baseV = 0.5F + (ny - 0.5F) * zoom;
        float edgeTaper = 0.35F + 0.65F * (1.0F - Math.max(Math.abs(nx - 0.5F), Math.abs(ny - 0.5F)) * 0.45F);
        float du = (Mth.sin(ny * 8.5F + t * 2.4F) * 0.58F
                + Mth.cos(nx * 6.0F - t * 1.9F + 1.1F) * 0.42F) * waveAmp * edgeTaper;
        float dv = (Mth.cos(nx * 9.0F + t * 2.1F) * 0.55F
                + Mth.sin(ny * 7.2F - t * 2.7F + 0.6F) * 0.45F) * waveAmp * edgeTaper;
        if (secondaryGhost) {
            du += Mth.sin(t * 1.85F) * ghostShift;
            dv += Mth.cos(t * 1.45F) * ghostShift * 0.72F;
        }
        float u = Mth.clamp(baseU + du, 0.002F, 0.998F);
        float v = Mth.clamp(baseV + dv, 0.002F, 0.998F);
        buf.vertex(mat, x, y, 0.0F).uv(u, v).endVertex();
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

    private static void resetAll() {
        pendingAfterimageCapture = false;
        afterimageReady = false;
        flashPeakAlpha = 0.0F;
        flashAlpha = 0.0F;
        flashHoldTicks = 0;
        flashFadeTotalTicks = 150;
        flashFadeRemainingTicks = 0;
        afterimagePeakAlpha = 0.0F;
        afterimageAlpha = 0.0F;
        afterimageFadeTotalTicks = 190;
        afterimageFadeRemainingTicks = 0;
        nvgFlashOverexposure = 0.0F;
        thermobaricFlash = 0.0F;
        tinnitusLevel = 0.0F;
        tinnitusHoldTicks = 0;
        tinnitusMuffleGraceTicks = 0;
        smoothedSmokeDensity = 0.0F;
        smoothedNonTearSmokeDensity = 0.0F;
        lastSmokeSmoothNs = 0L;
        cameraShakeAmp = 0.0F;
        shockPunchPitch = 0.0F;
        shockPunchYaw = 0.0F;
        shockPunchRoll = 0.0F;
        shockFovKick = 0.0F;
        shockEdgePulse = 0.0F;
        coughJerkPitch = 0.0F;
        coughJerkYaw = 0.0F;
        coughJerkRoll = 0.0F;
        tearGasIrritation = 0.0F;
        activeHazardGas = GrenadeSpec.GasProfile.NONE;
        blinkWaveAlpha = 0.0F;
        syncedGasProfile = GrenadeSpec.GasProfile.NONE;
        syncedGasIntensity = 0.0F;
        syncedGasResidualSec = 0.0F;
        lastGasSyncMs = 0L;
        syncedInCloud = false;
        retchSpikeAlpha = 0.0F;
        retchPitch = 0.0F;
        retchRoll = 0.0F;
        retchFovDip = 0.0F;
        milkFlushTicks = 0;
        DELAYED_BLAST_SOUNDS.clear();
        DELAYED_TINNITUS.clear();
        WP_TRAILS.clear();
        DUST_WAVES.clear();
        stopTinnitusSound();
        stopFirePoolSound();
        stopThermitePoolSound();
        stopSmokeVentSound();
    }

    private static void captureMainFrameAfterimage() {
        Minecraft mc = Minecraft.getInstance();
        RenderTarget mainTarget = mc.getMainRenderTarget();
        int width = mainTarget.width;
        int height = mainTarget.height;
        if (width <= 0 || height <= 0) {
            return;
        }
        if (afterimageTarget == null || afterimageTarget.width != width || afterimageTarget.height != height) {
            if (afterimageTarget != null) {
                afterimageTarget.destroyBuffers();
            }
            afterimageTarget = new TextureTarget(width, height, false, Minecraft.ON_OSX);
            try {
                GlStateManager._bindTexture(afterimageTarget.getColorTextureId());
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            } finally {
                GlStateManager._bindTexture(0);
            }
        }

        try {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, mainTarget.frameBufferId);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, afterimageTarget.frameBufferId);
            GL30.glBlitFramebuffer(
                    0, 0, width, height,
                    0, 0, width, height,
                    GL11.GL_COLOR_BUFFER_BIT,
                    GL11.GL_LINEAR
            );
        } finally {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, 0);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, 0);
            mainTarget.bindWrite(false);
        }
        afterimageReady = true;
    }

    private static void drawAfterimageQuad(GuiGraphics g, int w, int h, float alpha, boolean darkMode) {
        Matrix4f mat = g.pose().last().pose();
        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        try {
            RenderSystem.setShader(GameRenderer::getPositionTexShader);
            RenderSystem.setShaderTexture(0, afterimageTarget.getColorTextureId());
            if (darkMode) {
                RenderSystem.setShaderColor(0.38F, 0.42F, 0.50F, alpha);
            } else {
                RenderSystem.setShaderColor(1.0F, 1.0F, 0.96F, alpha);
            }
            buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            buf.vertex(mat, 0.0F, (float) h, 0.0F).uv(0.0F, 0.0F).endVertex();
            buf.vertex(mat, (float) w, (float) h, 0.0F).uv(1.0F, 0.0F).endVertex();
            buf.vertex(mat, (float) w, 0.0F, 0.0F).uv(1.0F, 1.0F).endVertex();
            buf.vertex(mat, 0.0F, 0.0F, 0.0F).uv(0.0F, 1.0F).endVertex();
            BufferUploader.drawWithShader(buf.end());
        } finally {
            if (buf.building()) {
                buf.discard();
            }
            RenderSystem.setShaderTexture(0, 0);
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.enableDepthTest();
        }
    }

    private static void drawHorizontalEdgeGradient(GuiGraphics g, int x0, int y0, int x1, int y1, int leftCol, int rightCol) {
        if (x1 <= x0 || y1 <= y0) {
            return;
        }
        int lr = (leftCol >> 16) & 0xFF;
        int lg = (leftCol >> 8) & 0xFF;
        int lb = leftCol & 0xFF;
        int la = (leftCol >>> 24) & 0xFF;
        int rr = (rightCol >> 16) & 0xFF;
        int rg = (rightCol >> 8) & 0xFF;
        int rb = rightCol & 0xFF;
        int ra = (rightCol >>> 24) & 0xFF;

        Matrix4f mat = g.pose().last().pose();
        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        try {
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.setShader(GameRenderer::getPositionColorShader);

            buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            buf.vertex(mat, (float) x0, (float) y1, 0.0F).color(lr, lg, lb, la).endVertex();
            buf.vertex(mat, (float) x1, (float) y1, 0.0F).color(rr, rg, rb, ra).endVertex();
            buf.vertex(mat, (float) x1, (float) y0, 0.0F).color(rr, rg, rb, ra).endVertex();
            buf.vertex(mat, (float) x0, (float) y0, 0.0F).color(lr, lg, lb, la).endVertex();
            BufferUploader.drawWithShader(buf.end());
        } finally {
            if (buf.building()) {
                buf.discard();
            }
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.enableDepthTest();
        }
    }

    private static final class GroundDustWave {
        final double x, groundY, z;
        final float startRadius;
        final float maxRadius;
        final int totalTicks;
        final boolean thermobaric;
        int tickIndex = 0;

        private GroundDustWave(
                double x,
                double groundY,
                double z,
                float startRadius,
                float maxRadius,
                int totalTicks,
                boolean thermobaric
        ) {
            this.x = x;
            this.groundY = groundY;
            this.z = z;
            this.startRadius = startRadius;
            this.maxRadius = maxRadius;
            this.totalTicks = totalTicks;
            this.thermobaric = thermobaric;
        }
    }

    private static Vec3 computeDirectionalAnchor(Vec3 eye, double sx, double sy, double sz) {
        Vec3 dir = new Vec3(sx - eye.x, sy - eye.y, sz - eye.z);
        double len = dir.length();
        return (len > 1.0D) ? eye.add(dir.scale(1.0D / len)) : new Vec3(sx, sy, sz);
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

    private static float computeBlastOcclusion(Level level, Player player, Vec3 eyePos, Vec3 blastPos) {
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
            if (solidBlocks <= 1) {
                thickFactor = 0.38F;
            } else if (solidBlocks == 2) {
                thickFactor = 0.62F;
            } else if (solidBlocks == 3) {
                thickFactor = 0.82F;
            } else {
                thickFactor = 1.00F;
            }
        } else {
            thickFactor = 0.30F;
        }
        return Mth.clamp(blockedRatio * thickFactor, 0.0F, 1.0F);
    }

    private static float computeOutdoorOpenness(Level level, Player player, Vec3 eyePos, Vec3 blastPos) {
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

    private static float smoothstep01(double t) {
        double x = Mth.clamp(t, 0.0D, 1.0D);
        return (float) (x * x * (3.0D - 2.0D * x));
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

    private static final class WpOctopusTrail {
        double x, y, z;
        double vx, vy, vz;
        int ticksLeft;

        private WpOctopusTrail(double x, double y, double z, double vx, double vy, double vz, int ticksLeft) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            this.ticksLeft = ticksLeft;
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
