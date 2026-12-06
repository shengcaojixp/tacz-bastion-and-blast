package com.taczbastion.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import com.taczbastion.client.NvgClientHandler;
import com.taczbastion.client.NvgOpticsProfile;
import com.taczbastion.client.NvgPhosphorRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 自定义像增强管（I²）夜视仪光照贴图着色：
 * 脱离原版夜视药水效果，直接对 3D 世界 LightTexture 应用非线性暗部增益、绿磷/白磷色温与强光过曝效果。
 */
@Mixin(LightTexture.class)
public abstract class LightTextureMixin {
    @Shadow
    @Final
    private NativeImage lightPixels;

    @Shadow
    private boolean updateLightTexture;

    @Unique
    private float taczBastion$lastIntensity = -1.0F;

    @Unique
    private float taczBastion$lastBloom = -1.0F;

    @Unique
    private String taczBastion$lastNvgKey = "";

    @Inject(method = "updateLightTexture", at = @At("HEAD"))
    private void taczBastion$syncNvgDirtyOnRender(float partialTicks, CallbackInfo ci) {
        float intensity = NvgClientHandler.getEffectiveNvgIntensity();
        float bloom = NvgClientHandler.getNvgBootBloom();
        String key = intensity > 0.01F ? NvgClientHandler.getActiveNvgKey() : "";
        if (Math.abs(intensity - this.taczBastion$lastIntensity) > 0.005F
                || Math.abs(bloom - this.taczBastion$lastBloom) > 0.005F
                || !key.equals(this.taczBastion$lastNvgKey)) {
            this.taczBastion$lastIntensity = intensity;
            this.taczBastion$lastBloom = bloom;
            this.taczBastion$lastNvgKey = key;
            this.updateLightTexture = true;
        }
    }

    @Inject(
            method = "updateLightTexture",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/texture/DynamicTexture;upload()V"
            )
    )
    private void taczBastion$applyNvgPhosphorCurve(float partialTicks, CallbackInfo ci) {
        float intensity = NvgClientHandler.getEffectiveNvgIntensity();
        if (intensity <= 0.01F) {
            return;
        }
        boolean shaderActive = NvgPhosphorRenderer.isActiveFor(Minecraft.getInstance().player);
        boolean isWhitePhosphor = NvgOpticsProfile.of(NvgClientHandler.getActiveNvgKey()).phosphor()
                == NvgOpticsProfile.PhosphorType.WHITE_P45;

        for (int sky = 0; sky < 16; sky++) {
            for (int block = 0; block < 16; block++) {
                int abgr = this.lightPixels.getPixelRGBA(block, sky);
                int r = abgr & 0xFF;
                int g = (abgr >> 8) & 0xFF;
                int b = (abgr >> 16) & 0xFF;
                int a = (abgr >> 24) & 0xFF;

                float origR = r / 255.0F;
                float origG = g / 255.0F;
                float origB = b / 255.0F;

                float lum = Math.max(origR, Math.max(origG, origB));
                // 光电倍增管非线性增益：暗部明显提亮保留层次，开机瞬间模拟 MW 自动门控过曝后回落
                float bootBloom = Math.min(1.5F, NvgClientHandler.getNvgBootBloom());
                float boosted = Math.min(1.0F, (float) Math.pow(lum, 0.34) * 0.88F + 0.16F + bootBloom * 0.32F);
                float bloom = Math.min(1.0F, (lum > 0.72F ? (lum - 0.72F) / 0.28F : 0.0F) + bootBloom * 0.55F);

                float targetR;
                float targetG;
                float targetB;
                if (shaderActive) {
                    targetR = boosted;
                    targetG = boosted;
                    targetB = boosted;
                } else if (isWhitePhosphor) {
                    targetR = boosted * (0.72F + bloom * 0.28F);
                    targetG = boosted * (0.94F + bloom * 0.06F);
                    targetB = boosted;
                } else {
                    targetR = boosted * (0.30F + bloom * 0.60F);
                    targetG = boosted;
                    targetB = boosted * (0.36F + bloom * 0.54F);
                }

                float outR = origR + (targetR - origR) * intensity;
                float outG = origG + (targetG - origG) * intensity;
                float outB = origB + (targetB - origB) * intensity;

                int nr = Math.max(0, Math.min(255, Math.round(outR * 255.0F)));
                int ng = Math.max(0, Math.min(255, Math.round(outG * 255.0F)));
                int nb = Math.max(0, Math.min(255, Math.round(outB * 255.0F)));
                int nextAbgr = (a << 24) | (nb << 16) | (ng << 8) | nr;
                this.lightPixels.setPixelRGBA(block, sky, nextAbgr);
            }
        }
    }
}
