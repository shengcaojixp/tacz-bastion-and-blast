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
import com.taczbastion.client.GogglesEffectHandler;
import com.taczbastion.client.NvgClientHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * 闪光弹 / 多响震撼弹与温压热浪闪光客户端状态机与全屏后效渲染器：
 * - 管理 2.5~3.6s 全盲保持 + t^2.2 非线性慢恢复 + 顽固视网膜定格残影；
 * - 管理夜视仪强光过曝（NVG auto-gating 回落）与温压近距橙红边缘闪光。
 */
final class BlastFlashEffect {
    private static TextureTarget afterimageTarget;
    private static boolean pendingAfterimageCapture = false;
    private static boolean afterimageReady = false;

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

    private BlastFlashEffect() {
    }

    static float computeEffectiveFlashIntensity(float intensity, float eyeProt, boolean nvgActive) {
        if (nvgActive) {
            return Mth.clamp(intensity * 1.28F, 0.0F, 1.0F);
        }
        return Mth.clamp(intensity * (1.0F - eyeProt), 0.0F, 1.0F);
    }

    static int mergeFadeTicks(int currentRemainingTicks, int newFadeTicks) {
        if (currentRemainingTicks <= 0) {
            return newFadeTicks;
        }
        return Math.max(currentRemainingTicks, newFadeTicks);
    }

    static float computeFlashAlpha(float peakAlpha, int remainingTicks, int totalTicks) {
        if (remainingTicks <= 0) {
            return 0.0F;
        }
        float t = Mth.clamp(remainingTicks / (float) Math.max(1, totalTicks), 0.0F, 1.0F);
        return peakAlpha * (float) Math.pow(t, 2.2D);
    }

    static float computeAfterimageAlpha(float peakAlpha, int remainingTicks, int totalTicks) {
        if (remainingTicks <= 0) {
            return 0.0F;
        }
        float t = Mth.clamp(remainingTicks / (float) Math.max(1, totalTicks), 0.0F, 1.0F);
        return peakAlpha * (float) Math.pow(t, 1.65D);
    }

    static float decayNvgOverexposure(float current) {
        if (current <= 0.0F) {
            return 0.0F;
        }
        return Math.max(0.0F, current * 0.955F - 0.008F);
    }

    static void applyFlashbang(Player player, float intensity, float durationSec, boolean isMultiBang) {
        float eyeProt = GogglesEffectHandler.getPlayerFlashProtection(player);
        boolean nvgActive = NvgClientHandler.isFirstPersonNvgActive();

        float effIntensity = computeEffectiveFlashIntensity(intensity, eyeProt, nvgActive);
        float protScale;
        if (nvgActive) {
            protScale = 1.15F;
            nvgFlashOverexposure = Math.min(1.5F, Math.max(nvgFlashOverexposure, Mth.clamp(intensity * 1.48F, 0.40F, 1.5F)));
        } else {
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
            int mergedFlashFade = mergeFadeTicks(flashFadeRemainingTicks, newFade);
            flashFadeTotalTicks = mergedFlashFade;
            flashFadeRemainingTicks = mergedFlashFade;

            float targetAfter = Mth.clamp(effIntensity * 0.92F, 0.0F, 0.92F);
            int newAfterFade = Math.round(newFade * 1.25F);
            afterimagePeakAlpha = Math.max(afterimagePeakAlpha, targetAfter);
            afterimageAlpha = Math.max(afterimageAlpha, afterimagePeakAlpha);
            int mergedAfterFade = mergeFadeTicks(afterimageFadeRemainingTicks, newAfterFade);
            afterimageFadeTotalTicks = mergedAfterFade;
            afterimageFadeRemainingTicks = mergedAfterFade;
        }
    }

    static void applyThermobaricFlash(float localIntensity) {
        if (localIntensity > 0.18F) {
            thermobaricFlash = Math.max(thermobaricFlash, Mth.clamp(localIntensity * 0.62F, 0.0F, 0.68F));
        }
    }

    static float getNvgFlashOverexposure() {
        return Mth.clamp(nvgFlashOverexposure, 0.0F, 1.5F);
    }

    static float getFlashAlpha() {
        return Mth.clamp(flashAlpha, 0.0F, 1.0F);
    }

    static boolean hasActivePostWorldEffect() {
        return afterimageAlpha > 0.01F || flashAlpha > 0.01F || thermobaricFlash > 0.01F;
    }

    static void capturePendingAfterimageIfNeeded() {
        if (pendingAfterimageCapture) {
            pendingAfterimageCapture = false;
            captureMainFrameAfterimage();
        }
    }

    static void renderPostWorldOverlay(GuiGraphics g, int w, int h, boolean darkMode) {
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
    }

    static void tick() {
        // 3) 闪光白屏非线性慢恢复
        if (flashHoldTicks > 0) {
            flashHoldTicks--;
            flashAlpha = flashPeakAlpha;
        } else if (flashFadeRemainingTicks > 0) {
            flashFadeRemainingTicks--;
            flashAlpha = computeFlashAlpha(flashPeakAlpha, flashFadeRemainingTicks, flashFadeTotalTicks);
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
            afterimageAlpha = computeAfterimageAlpha(afterimagePeakAlpha, afterimageFadeRemainingTicks, afterimageFadeTotalTicks);
            if (afterimageFadeRemainingTicks <= 0) {
                afterimageAlpha = 0.0F;
                afterimagePeakAlpha = 0.0F;
                afterimageFadeTotalTicks = 190;
                afterimageReady = false;
            }
        }

        // 5) NVG 强光过曝自动门控回落
        nvgFlashOverexposure = decayNvgOverexposure(nvgFlashOverexposure);

        // 6) 温压闪光回落
        if (thermobaricFlash > 0.0F) {
            thermobaricFlash = Math.max(0.0F, thermobaricFlash - 0.042F);
        }
    }

    static void reset() {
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
    }

    static void releaseGpuResources() {
        TextureTarget target = afterimageTarget;
        afterimageTarget = null;
        afterimageReady = false;
        BlastClientEffects.destroyTargetSafely(target);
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
}
