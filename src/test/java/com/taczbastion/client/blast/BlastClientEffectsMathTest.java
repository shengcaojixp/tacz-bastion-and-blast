package com.taczbastion.client.blast;

import com.taczbastion.blast.GrenadeSpec;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 爆破客户端纯数学与状态曲线轻量单元测试（零 Minecraft / OpenGL 运行时依赖）。
 */
class BlastClientEffectsMathTest {

    @Test
    void flashEffectiveIntensityHandlesBareGogglesAndNvg() {
        assertEquals(0.80F, BlastFlashEffect.computeEffectiveFlashIntensity(0.80F, 0.0F, false), 1.0E-5F);
        assertEquals(0.24F, BlastFlashEffect.computeEffectiveFlashIntensity(0.80F, 0.70F, false), 1.0E-5F);
        assertEquals(0.0F, BlastFlashEffect.computeEffectiveFlashIntensity(0.80F, 1.25F, false), 1.0E-5F);

        // NVG 忽略护目镜减免并放大 1.28x，上限钳位到 1.0
        assertEquals(0.64F, BlastFlashEffect.computeEffectiveFlashIntensity(0.50F, 0.90F, true), 1.0E-5F);
        assertEquals(1.0F, BlastFlashEffect.computeEffectiveFlashIntensity(0.95F, 0.50F, true), 1.0E-5F);
    }

    @Test
    void flashFadeMergeAndDecayCurvesAvoidCliffAndDivideByZero() {
        assertEquals(120, BlastFlashEffect.mergeFadeTicks(0, 120));
        assertEquals(120, BlastFlashEffect.mergeFadeTicks(-5, 120));
        assertEquals(140, BlastFlashEffect.mergeFadeTicks(140, 60));
        assertEquals(160, BlastFlashEffect.mergeFadeTicks(90, 160));

        assertEquals(0.0F, BlastFlashEffect.computeFlashAlpha(1.0F, 0, 100), 1.0E-5F);
        assertEquals(1.0F, BlastFlashEffect.computeFlashAlpha(1.0F, 10, 0), 1.0E-5F);
        float midFlash = BlastFlashEffect.computeFlashAlpha(1.0F, 50, 100);
        assertEquals((float) Math.pow(0.5D, 2.2D), midFlash, 1.0E-5F);

        assertEquals(0.0F, BlastFlashEffect.computeAfterimageAlpha(0.9F, 0, 100), 1.0E-5F);
        float midAfter = BlastFlashEffect.computeAfterimageAlpha(0.9F, 50, 100);
        assertEquals(0.9F * (float) Math.pow(0.5D, 1.65D), midAfter, 1.0E-5F);
    }

    @Test
    void nvgOverexposureDecaysMonotonicallyToZero() {
        float val = 1.5F;
        for (int i = 0; i < 200; i++) {
            float next = BlastFlashEffect.decayNvgOverexposure(val);
            assertTrue(next >= 0.0F && next <= val);
            val = next;
        }
        assertEquals(0.0F, val, 1.0E-5F);
        assertEquals(0.0F, BlastFlashEffect.decayNvgOverexposure(0.0F), 1.0E-5F);
    }

    @Test
    void blastBodyDelayAndMasterGainFollowDistanceAndOcclusion() {
        assertEquals(0, BlastSoundscapeController.computeBodyDelayTicks(0.0D));
        assertEquals(0, BlastSoundscapeController.computeBodyDelayTicks(16.0D));
        assertEquals(1, BlastSoundscapeController.computeBodyDelayTicks(25.0D));
        assertEquals(10, BlastSoundscapeController.computeBodyDelayTicks(500.0D));

        float nearOpen = BlastSoundscapeController.computeBlastMasterGain(4.0D, 120.0F, 26.0D, 1.0F, 0.0F);
        float nearBlocked = BlastSoundscapeController.computeBlastMasterGain(4.0D, 120.0F, 26.0D, 1.0F, 1.0F);
        float midOpen = BlastSoundscapeController.computeBlastMasterGain(45.0D, 120.0F, 26.0D, 1.0F, 0.0F);
        float edgeOpen = BlastSoundscapeController.computeBlastMasterGain(110.0D, 120.0F, 26.0D, 1.0F, 0.0F);
        float outOfRange = BlastSoundscapeController.computeBlastMasterGain(121.0D, 120.0F, 26.0D, 1.0F, 0.0F);

        assertEquals(1.0F, nearOpen, 1.0E-5F);
        assertEquals(0.75F, nearBlocked, 1.0E-5F);
        assertTrue(nearOpen > midOpen && midOpen > edgeOpen && edgeOpen > 0.0F);
        assertEquals(0.0F, outOfRange, 1.0E-5F);
    }

    @Test
    void spectralWeightsAreEqualPowerAndShiftWithOcclusion() {
        BlastSoundscapeController.SpectralWeights nearOnly =
                BlastSoundscapeController.computeSpectralWeights(8.0D, 0.0F, 10.0D, 28.0D, 54.0D);
        assertEquals(1.0F, nearOnly.near(), 1.0E-5F);
        assertEquals(0.0F, nearOnly.mid(), 1.0E-5F);
        assertEquals(0.0F, nearOnly.far(), 1.0E-5F);

        BlastSoundscapeController.SpectralWeights nearMid =
                BlastSoundscapeController.computeSpectralWeights(19.0D, 0.0F, 10.0D, 28.0D, 54.0D);
        assertEquals(1.0F, nearMid.near() * nearMid.near() + nearMid.mid() * nearMid.mid(), 1.0E-4F);
        assertEquals(0.0F, nearMid.far(), 1.0E-5F);

        BlastSoundscapeController.SpectralWeights midFar =
                BlastSoundscapeController.computeSpectralWeights(41.0D, 0.0F, 10.0D, 28.0D, 54.0D);
        assertEquals(0.0F, midFar.near(), 1.0E-5F);
        assertEquals(1.0F, midFar.mid() * midFar.mid() + midFar.far() * midFar.far(), 1.0E-4F);

        BlastSoundscapeController.SpectralWeights occluded =
                BlastSoundscapeController.computeSpectralWeights(41.0D, 1.0F, 10.0D, 28.0D, 54.0D);
        assertTrue(occluded.far() > midFar.far());
    }

    @Test
    void wallThicknessAndTinnitusCurvesAndAnchorClampCorrectly() {
        assertEquals(0.38F, BlastSoundscapeController.computeWallThicknessFactor(0), 1.0E-5F);
        assertEquals(0.38F, BlastSoundscapeController.computeWallThicknessFactor(1), 1.0E-5F);
        assertEquals(0.62F, BlastSoundscapeController.computeWallThicknessFactor(2), 1.0E-5F);
        assertEquals(0.82F, BlastSoundscapeController.computeWallThicknessFactor(3), 1.0E-5F);
        assertEquals(1.00F, BlastSoundscapeController.computeWallThicknessFactor(4), 1.0E-5F);

        assertEquals(1.0F, BlastSoundscapeController.computeTinnitusMuffleFactor(0.015F, 0), 1.0E-5F);
        assertEquals(1.0F, BlastSoundscapeController.computeTinnitusMuffleFactor(1.0F, 2), 1.0E-5F);
        assertEquals(0.14F, BlastSoundscapeController.computeTinnitusMuffleFactor(1.0F, 0), 1.0E-5F);
        assertEquals(0.14F, BlastSoundscapeController.computeTinnitusMuffleFactor(1.5F, 0), 1.0E-5F);

        assertEquals(1.0F, BlastSoundscapeController.computeBlastTinnitusMuffleFactor(0.015F), 1.0E-5F);
        assertEquals(0.78F, BlastSoundscapeController.computeBlastTinnitusMuffleFactor(1.0F), 1.0E-5F);

        assertEquals(1.0F, BlastSoundscapeController.computeTinnitusPitchFactor(1.0F, 1), 1.0E-5F);
        assertEquals(0.78F, BlastSoundscapeController.computeTinnitusPitchFactor(1.0F, 0), 1.0E-5F);

        Vec3 eye = new Vec3(10.0D, 64.0D, -5.0D);
        Vec3 closeAnchor = BlastSoundscapeController.computeDirectionalAnchor(eye, 10.5D, 64.0D, -5.0D);
        assertEquals(10.5D, closeAnchor.x, 1.0E-6D);

        Vec3 farAnchor = BlastSoundscapeController.computeDirectionalAnchor(eye, 110.0D, 64.0D, -5.0D);
        assertEquals(1.0D, farAnchor.distanceTo(eye), 1.0E-6D);
        assertEquals(11.0D, farAnchor.x, 1.0E-6D);
    }

    @Test
    void explosionLocalIntensityHandlesRadiusAndLegacyIntensityModes() {
        float fragCenter = BlastCameraFeedback.computeExplosionLocalIntensity(0.0D, 10.0F, false);
        float fragHalf = BlastCameraFeedback.computeExplosionLocalIntensity(17.0D, 10.0F, false);
        float thermoHalf = BlastCameraFeedback.computeExplosionLocalIntensity(17.0D, 10.0F, true);
        float fragOut = BlastCameraFeedback.computeExplosionLocalIntensity(40.0D, 10.0F, false);

        assertEquals(1.0F, fragCenter, 1.0E-5F);
        assertEquals(0.25F, fragHalf, 1.0E-5F);
        assertTrue(thermoHalf > fragHalf);
        assertEquals(0.0F, fragOut, 1.0E-5F);

        assertEquals(0.75F, BlastCameraFeedback.computeExplosionLocalIntensity(22.5D, 1.5F, false), 1.0E-5F);
        assertEquals(0.50F, BlastCameraFeedback.computeExplosionLocalIntensity(22.5D, 1.0F, false), 1.0E-5F);
        assertEquals(0.0F, BlastCameraFeedback.computeExplosionLocalIntensity(50.0D, 1.0F, false), 1.0E-5F);
    }

    @Test
    void gasVisualIntensityAndFovClampRespectGasProfiles() {
        assertEquals(0.80F, BlastGasClientState.computeGasVisualIntensity(0.80F, GrenadeSpec.GasProfile.CS_TEAR, 0.50F), 1.0E-5F);
        assertEquals(0.24F, BlastGasClientState.computeGasVisualIntensity(0.80F, GrenadeSpec.GasProfile.CS_TEAR, 0.70F), 1.0E-5F);

        // 神经毒素 / 失能气雾 / 速效窒息绕过普通护目镜视觉削减
        assertEquals(0.80F, BlastGasClientState.computeGasVisualIntensity(0.80F, GrenadeSpec.GasProfile.TOXIN_HEAVY, 0.90F), 1.0E-5F);
        assertEquals(0.80F, BlastGasClientState.computeGasVisualIntensity(0.80F, GrenadeSpec.GasProfile.RIOT_DISORIENT, 0.90F), 1.0E-5F);
        assertEquals(0.80F, BlastGasClientState.computeGasVisualIntensity(0.80F, GrenadeSpec.GasProfile.CHOKE_BURST, 0.90F), 1.0E-5F);

        assertEquals(0.90F, BlastGasClientState.computeGasDistortionFov(-0.10F, 0.0F, GrenadeSpec.GasProfile.NONE, 1.0F), 1.0E-5F);
        assertEquals(0.78F, BlastGasClientState.computeGasDistortionFov(-0.35F, 1.0F, GrenadeSpec.GasProfile.TOXIN_HEAVY, 2.0F), 1.0E-5F);
        assertEquals(1.18F, BlastGasClientState.computeGasDistortionFov(0.30F, 1.0F, GrenadeSpec.GasProfile.TOXIN_HEAVY, 0.5F), 1.0E-5F);
    }

    @Test
    void smokeVeilAlphaMatchesVanillaAndOculusOcclusionThresholds() {
        assertEquals(0.0F, BlastClientEffects.computeSmokeVeilAlpha(0.12F, false), 1.0E-5F);
        assertTrue(BlastClientEffects.computeSmokeVeilAlpha(0.10F, true) > 0.0F);
        assertEquals(0.0F, BlastClientEffects.computeSmokeVeilAlpha(0.045F, true), 1.0E-5F);

        float midVanilla = BlastClientEffects.computeSmokeVeilAlpha(0.42F, false);
        float fullVanilla = BlastClientEffects.computeSmokeVeilAlpha(0.75F, false);
        assertTrue(midVanilla > 0.40F && midVanilla < 0.60F);
        assertEquals(0.96F, fullVanilla, 1.0E-5F);
        assertTrue(fullVanilla >= 0.945F);

        float fullOculus = BlastClientEffects.computeSmokeVeilAlpha(0.65F, true);
        assertEquals(0.97F, fullOculus, 1.0E-5F);
        assertTrue(fullOculus >= 0.945F);
    }
}
