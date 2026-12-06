package com.taczbastion.client.blast;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.taczbastion.BastionConfig;
import com.taczbastion.TaczBastionMod;
import com.taczbastion.blast.BlastDetonationEngine;
import com.taczbastion.blast.BlastSounds;
import com.taczbastion.blast.IncendiaryPoolEntity;
import com.taczbastion.blast.TacticalSmokeCloudEntity;
import com.taczbastion.blast.ThrownGrenadeEntity;
import com.taczbastion.client.TaskLightSpotlightRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * 战术爆破与投掷物客户端感官特效门面（P0-5/P0-6 + 光影兜底 + 显存/缓存清理完整版）：
 * - 对外保持统一入口、事件订阅与公共状态查询接口，内部按职责分派至：
 *   {@link BlastFlashEffect}、{@link BlastSoundscapeController}、
 *   {@link BlastCameraFeedback} 与 {@link BlastGasClientState}；
 * - 本类直接统筹全屏后效汇总绘制、烟幕雾效平滑与遮罩阈值、爆破/白磷/扬尘世界粒子，
 *   以及断线/卸载客户端世界时的全量状态与 GPU 资源清理。
 */
@Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class BlastClientEffects {
    public static final byte EFFECT_FLASHBANG = 0;
    public static final byte EFFECT_TINNITUS = 1;
    public static final byte EFFECT_EXPLOSION = 2;
    public static final byte EFFECT_SPOON_EJECT = 3;
    public static final byte EFFECT_THERMOBARIC = 4;
    public static final byte EFFECT_MULTI_BANG = 5;

    // 逐帧平滑插值烟幕状态
    private static float smoothedSmokeDensity = 0.0F;
    private static float smoothedNonTearSmokeDensity = 0.0F;
    private static float smoothedSmokeR = 0.87F;
    private static float smoothedSmokeG = 0.87F;
    private static float smoothedSmokeB = 0.84F;
    private static long lastSmokeSmoothNs = 0L;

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
            case EFFECT_TINNITUS -> handleTinnitusOnly(player, clampedIntensity);
            case EFFECT_EXPLOSION -> handleExplosion(mc, player, x, y, z, intensity, false, extraColorRgb);
            case EFFECT_THERMOBARIC -> handleExplosion(mc, player, x, y, z, intensity, true, extraColorRgb);
            case EFFECT_SPOON_EJECT -> handleSpoonEject(mc, x, y, z);
            default -> {
            }
        }
    }

    public static void handleGasExposureSync(byte profileId, float intensity, float residualSec, byte flags) {
        BlastGasClientState.handleGasExposureSync(profileId, intensity, residualSec, flags);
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
        BlastFlashEffect.applyFlashbang(player, intensity, durationSec, isMultiBang);
        BlastCameraFeedback.triggerCameraShake(Mth.clamp(intensity * (isMultiBang ? 2.8F : 3.6F), 0.45F, 4.8F), 0.84F);
        BlastSoundscapeController.applyFlashTinnitus(player, intensity);
    }

    private static void handleTinnitusOnly(Player player, float intensity) {
        BlastCameraFeedback.triggerCameraShake(Mth.clamp(intensity * 2.4F, 0.35F, 3.8F), 0.85F);
        BlastSoundscapeController.applyTinnitusOnly(player, intensity);
    }

    private static void handleExplosion(
            Minecraft mc,
            Player player,
            double x,
            double y,
            double z,
            float rawIntensityOrRadius,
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
        float occlusion = mc.level != null
                ? BlastSoundscapeController.computeBlastOcclusion(mc.level, player, eyePos, blastPos)
                : 0.0F;

        int bodyDelayTicks = BlastSoundscapeController.playExplosionAudio(
                mc, player, x, y, z, visualBlastRadius, thermobaric, isHeavyC4, eyePos, blastPos, dist, occlusion
        );

        float localIntensity = BlastCameraFeedback.computeExplosionLocalIntensity(dist, rawIntensityOrRadius, thermobaric);
        if (localIntensity <= 0.03F) {
            return;
        }

        BlastCameraFeedback.applyExplosionShockwave(player, eyePos, x, z, localIntensity, thermobaric, occlusion);
        if (thermobaric) {
            BlastFlashEffect.applyThermobaricFlash(localIntensity);
        }
        BlastSoundscapeController.applyExplosionTinnitus(player, localIntensity, thermobaric, occlusion, bodyDelayTicks);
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

    static float computeSmokeVeilAlpha(float nonTearSmokeDensity, boolean oculus) {
        float veilStart = oculus ? 0.045F : 0.12F;
        if (nonTearSmokeDensity <= veilStart) {
            return 0.0F;
        }
        float veilMaxAlpha = oculus ? 0.97F : 0.96F;
        float denom = Math.max(0.10F, (oculus ? 0.62F : 0.72F) - veilStart);
        float u = Mth.clamp((nonTearSmokeDensity - veilStart) / denom, 0.0F, 1.0F);
        return (u * u * (3.0F - 2.0F * u)) * veilMaxAlpha;
    }

    // ==================== 供其他客户端渲染器/音效处理器调用的公共状态接口 ====================

    public static float getNvgFlashOverexposure() {
        return BlastFlashEffect.getNvgFlashOverexposure();
    }

    public static float getFlashAlpha() {
        return BlastFlashEffect.getFlashAlpha();
    }

    public static float getTinnitusMuffleFactor() {
        return BlastSoundscapeController.getTinnitusMuffleFactor();
    }

    public static float getBlastTinnitusMuffleFactor() {
        return BlastSoundscapeController.getBlastTinnitusMuffleFactor();
    }

    public static float getTinnitusPitchFactor() {
        return BlastSoundscapeController.getTinnitusPitchFactor();
    }

    public static float getCameraShakePitch() {
        return BlastCameraFeedback.getCameraShakePitch();
    }

    public static float getCameraShakeYaw() {
        return BlastCameraFeedback.getCameraShakeYaw();
    }

    public static float getCameraShakeRoll() {
        return BlastCameraFeedback.getCameraShakeRoll();
    }

    public static float getShockwaveFovModifier() {
        return BlastCameraFeedback.getShockwaveFovModifier();
    }

    public static float getGasDistortionPitch() {
        return BlastGasClientState.getGasDistortionPitch();
    }

    public static float getGasDistortionYaw() {
        return BlastGasClientState.getGasDistortionYaw();
    }

    public static float getGasDistortionRoll() {
        return BlastGasClientState.getGasDistortionRoll();
    }

    public static float getGasDistortionFovModifier() {
        return BlastGasClientState.getGasDistortionFovModifier();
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
        return computeSmokeVeilAlpha(smoothedNonTearSmokeDensity, oculus) >= 0.945F;
    }

    // ==================== GameRenderer.render 后世界阶段统一全屏后效入口（免疫 F1 与去暗角 mod） ====================

    public static void renderPostWorldScreenEffects(float partialTicks) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.level == null) {
            return;
        }

        // 先捕获 3D 最终帧残影（含光影包 final 画面，且不含 HUD/准星）
        BlastFlashEffect.capturePendingAfterimageIfNeeded();

        // 确保开启光影包跳过 RenderFog 时，烟内平滑密度仍每帧及时刷新
        updateSmoothedSmoke(mc, mc.gameRenderer.getMainCamera().getPosition());

        boolean oculus = TaskLightSpotlightRenderer.isOculusShaderActive();
        float veilAlpha = computeSmokeVeilAlpha(smoothedNonTearSmokeDensity, oculus);
        boolean hasSmokeVeil = veilAlpha > 0.01F;

        if (!hasSmokeVeil
                && !BlastFlashEffect.hasActivePostWorldEffect()
                && !BlastCameraFeedback.hasShockEdgePulse()
                && !BlastGasClientState.hasActiveIrritation()) {
            return;
        }

        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();
        boolean darkMode = BastionConfig.FLASHBANG_DARK_MODE.get();
        GuiGraphics g = new GuiGraphics(mc, mc.renderBuffers().bufferSource());

        try {
            // 0) 烟幕内部全盲遮罩（光影模式下起点降至 0.045F 兜底接管烟内致盲）
            if (hasSmokeVeil) {
                float skyFactor = Mth.clamp(0.42F + 0.58F * mc.level.getSkyDarken(partialTicks), 0.42F, 1.0F);
                int vr = Mth.clamp(Math.round(smoothedSmokeR * skyFactor * 255.0F), 0, 255);
                int vg = Mth.clamp(Math.round(smoothedSmokeG * skyFactor * 255.0F), 0, 255);
                int vb = Mth.clamp(Math.round(smoothedSmokeB * skyFactor * 255.0F), 0, 255);
                int va = Mth.clamp(Math.round(veilAlpha * 255.0F), 0, 255);
                g.fill(0, 0, w, h, (va << 24) | (vr << 16) | (vg << 8) | vb);
            }

            // 1-3) 闪光弹视网膜定格残影、闪光白/暗屏、温压弹热浪边缘
            BlastFlashEffect.renderPostWorldOverlay(g, w, h, darkMode);

            // 3b) 爆炸气浪冲击波四边瞬时压迫晕影
            BlastCameraFeedback.renderShockEdgeOverlay(g, w, h);

            // 4) 硬核 CS 催泪 / VMW 无色气雾直接视野扭曲 + 轻量生理边角反馈（不受 F1 隐藏 HUD 影响）
            BlastGasClientState.renderPostWorldOverlay(mc, player, g, w, h);

            g.flush();
        } finally {
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.defaultBlendFunc();
            RenderSystem.enableDepthTest();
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

        // 1 + 1b) 音速同步延迟爆破音效与延迟耳鸣触发
        BlastSoundscapeController.tickDelayedEvents(mc, player);

        // 2 + 2b) M34 白磷八爪鱼抛物烟迹与贴地高速扬尘冲击波粒子步进
        tickWorldParticles(mc);

        // 3 - 6) 闪光白屏、视网膜残影、NVG 过曝与温压闪光衰减
        BlastFlashEffect.tick();

        // 7) 爆破镜头震荡、定向气压掀仰与咳嗽三轴抽动回弹
        BlastCameraFeedback.tick();

        // 8) 硬核 CS 催泪 / 特种气雾刺激度跟踪与生理抽动
        BlastGasClientState.tick(mc, player);

        // 9 + 10) 耳鸣衰减及火池/铝热/发烟罐循环声景
        BlastSoundscapeController.tickLoopsAndTinnitus(mc, player);
    }

    private static void tickWorldParticles(Minecraft mc) {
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
    }

    @SubscribeEvent
    public static void onClientLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        clearAllClientSessionState();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            clearAllClientSessionState();
        }
    }

    public static void resetFilterFlags() {
        BlastGasClientState.resetFilterFlags();
    }

    private static void clearAllClientSessionState() {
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
        BlastFlashEffect.releaseGpuResources();
        BlastGasClientState.releaseGpuResources();
    }

    static void destroyTargetSafely(TextureTarget target) {
        if (target != null) {
            if (RenderSystem.isOnRenderThread()) {
                target.destroyBuffers();
            } else {
                RenderSystem.recordRenderCall(target::destroyBuffers);
            }
        }
    }

    private static void resetAll() {
        BlastFlashEffect.reset();
        BlastSoundscapeController.reset();
        BlastCameraFeedback.reset();
        BlastGasClientState.reset();
        smoothedSmokeDensity = 0.0F;
        smoothedNonTearSmokeDensity = 0.0F;
        lastSmokeSmoothNs = 0L;
        WP_TRAILS.clear();
        DUST_WAVES.clear();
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
}
