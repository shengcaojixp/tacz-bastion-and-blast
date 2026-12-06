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
import com.taczbastion.TaczBastionMod;
import com.taczbastion.blast.BlastNetwork;
import com.taczbastion.blast.BlastSounds;
import com.taczbastion.blast.GrenadeSpec;
import com.taczbastion.blast.TacticalSmokeCloudEntity;
import com.taczbastion.client.GogglesEffectHandler;
import com.taczbastion.item.HelmetStorage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

/**
 * 催泪瓦斯 / 无色隐蔽毒气与腐蚀气雾客户端状态及全屏扭曲视觉引擎：
 * - 跟踪服务端暴露与肺部吸入残留（含牛奶洗消、干呕痉挛与防毒面具/风镜减免）；
 * - 绘制 FBO 帧缓冲波浪畸变网格、重影、隧道晕影与生理眨眼遮罩。
 */
final class BlastGasClientState {
    private static final ResourceLocation TEX_TEAR_GAS_VIGNETTE =
            ResourceLocation.fromNamespaceAndPath(TaczBastionMod.MODID, "textures/effect/tear_gas_vignette.png");

    private static TextureTarget gasDistortTarget;
    private static boolean tearGasFilterApplied = false;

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

    private BlastGasClientState() {
    }

    static float computeGasVisualIntensity(float irritation, GrenadeSpec.GasProfile profile, float eyeProt) {
        float visualScale = (profile.usesHiddenDebuff() || eyeProt < 0.62F) ? 1.0F : 0.30F;
        return Mth.clamp(irritation * visualScale, 0.0F, 1.0F);
    }

    static float computeGasDistortionFov(
            float retchFovDipVal,
            float irritation,
            GrenadeSpec.GasProfile profile,
            float timeSec
    ) {
        float mod = 1.0F + retchFovDipVal;
        if (irritation > 0.02F && profile.isHazard()) {
            float amp = switch (profile) {
                case TOXIN_HEAVY -> 0.088F;
                case RIOT_DISORIENT -> 0.080F;
                case CHOKE_BURST -> 0.055F;
                default -> 0.022F;
            } * irritation;
            mod += (Mth.sin(timeSec * 2.10F) * 0.68F + Mth.cos(timeSec * 3.70F) * 0.32F) * amp;
        }
        return Mth.clamp(mod, 0.78F, 1.18F);
    }

    static void handleGasExposureSync(byte profileId, float intensity, float residualSec, byte flags) {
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
                    BlastSoundscapeController.applyDirectTinnitusBoost(0.24F * scale, 18);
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

    static float getGasDistortionPitch() {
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

    static float getGasDistortionYaw() {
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

    static float getGasDistortionRoll() {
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

    static float getGasDistortionFovModifier() {
        float t = (System.currentTimeMillis() % 120000L) / 1000.0F;
        return computeGasDistortionFov(retchFovDip, tearGasIrritation, activeHazardGas, t);
    }

    static boolean hasActiveIrritation() {
        return tearGasIrritation > 0.01F;
    }

    static void renderPostWorldOverlay(Minecraft mc, Player player, GuiGraphics g, int w, int h) {
        // 4) 硬核 CS 催泪 / VMW 无色气雾直接视野扭曲 + 轻量生理边角反馈（不受 F1 隐藏 HUD 影响）
        if (tearGasIrritation > 0.01F) {
            float eyeProt = GogglesEffectHandler.getPlayerTearGasProtection(player);
            float vis = computeGasVisualIntensity(tearGasIrritation, activeHazardGas, eyeProt);
            if (vis > 0.015F) {
                renderGasDistortionMesh(mc, g, w, h, vis, activeHazardGas);
                renderTearGasOverlay(mc, g, w, h, vis);
            }
        }
    }

    static void tick(Minecraft mc, Player player) {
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
                    BlastCameraFeedback.addCoughJerk(
                            (4.4F + rand.nextFloat() * 2.8F) * coughScale,
                            ((rand.nextFloat() * 2.0F) - 1.0F) * 3.8F * coughScale,
                            ((rand.nextFloat() * 2.0F) - 1.0F) * 5.0F * coughScale
                    );
                }
            }
        } else {
            coughCooldownTicks = Math.min(coughCooldownTicks, 18);
        }
        if (blinkWaveAlpha > 0.0F) {
            blinkWaveAlpha = Math.max(0.0F, blinkWaveAlpha - 0.11F);
        }
    }

    static void resetFilterFlags() {
        tearGasFilterApplied = false;
    }

    static void reset() {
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
    }

    static void releaseGpuResources() {
        tearGasFilterApplied = false;
        TextureTarget gasTarget = gasDistortTarget;
        gasDistortTarget = null;
        BlastClientEffects.destroyTargetSafely(gasTarget);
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
}
