package com.taczbastion.blast;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 战术烟幕几何曲线、冲击波破烟及毒气残留计算的轻量单元测试（零 Minecraft 运行时依赖）。
 */
class TacticalSmokeCloudMathTest {

    @Test
    void expandRadiusOpacityAndVentIntensityFollowLifecycleCurves() {
        assertEquals(0.875F, SmokeCloudGeometryHelper.computeExpandProgress(3.5F, true), 1.0E-5F);
        assertEquals(0.75F, SmokeCloudGeometryHelper.computeExpandProgress(22.0F, false), 1.0E-5F);

        assertEquals(0.6F, SmokeCloudGeometryHelper.computeCurrentRadius(8.0F, 0.0F, 400, false), 1.0E-5F);
        assertEquals(8.0F, SmokeCloudGeometryHelper.computeCurrentRadius(8.0F, 100.0F, 400, false), 1.0E-5F);
        assertEquals(8.0F * 0.88F, SmokeCloudGeometryHelper.computeCurrentRadius(8.0F, 400.0F, 400, false), 1.0E-5F);

        assertEquals(1.0F, SmokeCloudGeometryHelper.computeCurrentOpacity(50.0F, 400, false), 1.0E-5F);
        assertEquals(0.5F, SmokeCloudGeometryHelper.computeCurrentOpacity(375.0F, 400, false), 1.0E-5F);
        assertEquals(0.0F, SmokeCloudGeometryHelper.computeCurrentOpacity(400.0F, 400, false), 1.0E-5F);

        assertEquals(0.0F, SmokeCloudGeometryHelper.computeCanisterVentIntensity(30.0F, 400, true, false, GrenadeSpec.GasProfile.NONE, 1.0F), 1.0E-5F);
        assertEquals(0.0F, SmokeCloudGeometryHelper.computeCanisterVentIntensity(30.0F, 400, false, true, GrenadeSpec.GasProfile.NONE, 1.0F), 1.0E-5F);
        assertEquals(0.0F, SmokeCloudGeometryHelper.computeCanisterVentIntensity(30.0F, 400, false, false, GrenadeSpec.GasProfile.TOXIN_HEAVY, 1.0F), 1.0E-5F);
        assertEquals(0.0F, SmokeCloudGeometryHelper.computeCanisterVentIntensity(18.0F, 400, false, false, GrenadeSpec.GasProfile.NONE, 1.0F), 1.0E-5F);
        assertEquals(0.5F, SmokeCloudGeometryHelper.computeCanisterVentIntensity(33.0F, 400, false, false, GrenadeSpec.GasProfile.NONE, 1.0F), 1.0E-5F);
        assertEquals(1.0F, SmokeCloudGeometryHelper.computeCanisterVentIntensity(100.0F, 400, false, false, GrenadeSpec.GasProfile.NONE, 1.0F), 1.0E-5F);
        assertEquals(0.5F, SmokeCloudGeometryHelper.computeCanisterVentIntensity(240.0F, 400, false, false, GrenadeSpec.GasProfile.NONE, 1.0F), 1.0E-5F);
        assertEquals(0.0F, SmokeCloudGeometryHelper.computeCanisterVentIntensity(288.0F, 400, false, false, GrenadeSpec.GasProfile.NONE, 1.0F), 1.0E-5F);
    }

    @Test
    void smoothFallAndRadialFalloffAndDurationTrimComputeAccurately() {
        assertEquals(80.0D, SmokeCloudGeometryHelper.computeSmoothFallY(80.0D, 80.0D, 10.0D), 1.0E-6D);
        assertEquals(98.9D, SmokeCloudGeometryHelper.computeSmoothFallY(100.0D, 80.0D, 10.0D), 1.0E-6D);
        double term20 = SmokeCloudGeometryHelper.computeSmoothFallY(100.0D, 80.0D, 20.0D);
        assertTrue(term20 < 98.9D && term20 > 80.0D);
        assertEquals(80.0D, SmokeCloudGeometryHelper.computeSmoothFallY(100.0D, 80.0D, 200.0D), 1.0E-6D);

        assertEquals(1.0F, SmokeCloudGeometryHelper.computeRadialFalloff(3.1F, 5.0F), 1.0E-5F);
        float midFalloff = SmokeCloudGeometryHelper.computeRadialFalloff(4.65F, 5.0F);
        assertEquals(0.5F, midFalloff, 1.0E-4F);
        assertEquals(0.0F, SmokeCloudGeometryHelper.computeRadialFalloff(6.2F, 5.0F), 1.0E-5F);

        assertEquals(400, SmokeCloudGeometryHelper.computeTrimmedDurationTicks(350.0F, 400, 0.22F));
        assertEquals(334, SmokeCloudGeometryHelper.computeTrimmedDurationTicks(100.0F, 400, 0.22F));
        assertEquals(160, SmokeCloudGeometryHelper.computeTrimmedDurationTicks(100.0F, 180, 0.50F));
    }

    @Test
    void blastBreachStrengthRetentionAndSegmentIntersectionWorkTogether() {
        assertEquals(0.0F, SmokeCloudGeometryHelper.computeBreachStrength(-1.0F, 100, 6.0F), 1.0E-5F);
        assertEquals(0.875F, SmokeCloudGeometryHelper.computeBreachStrength(2.0F, 100, 6.0F), 1.0E-5F);
        assertEquals(1.0F, SmokeCloudGeometryHelper.computeBreachStrength(20.0F, 100, 6.0F), 1.0E-5F);
        assertEquals(0.5F, SmokeCloudGeometryHelper.computeBreachStrength(68.0F, 100, 6.0F), 1.0E-5F);
        assertEquals(0.0F, SmokeCloudGeometryHelper.computeBreachStrength(100.0F, 100, 6.0F), 1.0E-5F);

        assertEquals(0.03F, SmokeCloudGeometryHelper.computeLocalBreachRetention(
                new Vec3(1.0D, 0.0D, 0.0D), 0.0D, 0.0D, 0.0D, 5.0F, 1.0F), 1.0E-5F);
        float edgeRet = SmokeCloudGeometryHelper.computeLocalBreachRetention(
                new Vec3(4.5D, 0.0D, 0.0D), 0.0D, 0.0D, 0.0D, 5.0F, 1.0F);
        assertTrue(edgeRet > 0.03F && edgeRet < 1.0F);
        assertEquals(1.0F, SmokeCloudGeometryHelper.computeLocalBreachRetention(
                new Vec3(6.5D, 0.0D, 0.0D), 0.0D, 0.0D, 0.0D, 5.0F, 1.0F), 1.0E-5F);

        Vec3 cloudCenter = new Vec3(0.0D, 2.0D, 0.0D);
        assertTrue(SmokeCloudGeometryHelper.segmentIntersectsSphere(
                new Vec3(-10.0D, 2.0D, 0.0D), new Vec3(10.0D, 2.0D, 0.0D), cloudCenter, 6.0F));
        assertFalse(SmokeCloudGeometryHelper.segmentIntersectsSphere(
                new Vec3(-10.0D, 10.0D, 0.0D), new Vec3(10.0D, 10.0D, 0.0D), cloudCenter, 6.0F));
        assertTrue(SmokeCloudGeometryHelper.segmentIntersectsSphere(
                new Vec3(1.0D, 2.0D, 0.0D), new Vec3(1.0D, 2.0D, 0.0D), cloudCenter, 6.0F));

        assertTrue(SmokeCloudGeometryHelper.isSegmentBreached(
                new Vec3(-10.0D, 2.0D, 0.0D), new Vec3(10.0D, 2.0D, 0.0D),
                cloudCenter, 6.0F, 0.0D, 2.0D, 0.0D, 8.0F, 1.0F));
        assertFalse(SmokeCloudGeometryHelper.isSegmentBreached(
                new Vec3(-10.0D, 2.0D, 0.0D), new Vec3(10.0D, 2.0D, 0.0D),
                cloudCenter, 6.0F, 0.0D, 2.0D, 0.0D, 8.0F, 0.2F));
    }

    @Test
    void gasHazardPrioritiesProtectionAccumulationDecayAndNonLethalDamageMatchRules() {
        assertTrue(SmokeGasHazardHandler.gasPriority(GrenadeSpec.GasProfile.CHOKE_BURST)
                > SmokeGasHazardHandler.gasPriority(GrenadeSpec.GasProfile.CORROSIVE_MIST));
        assertTrue(SmokeGasHazardHandler.gasPriority(GrenadeSpec.GasProfile.CORROSIVE_MIST)
                > SmokeGasHazardHandler.gasPriority(GrenadeSpec.GasProfile.TOXIN_HEAVY));
        assertTrue(SmokeGasHazardHandler.gasPriority(GrenadeSpec.GasProfile.TOXIN_HEAVY)
                > SmokeGasHazardHandler.gasPriority(GrenadeSpec.GasProfile.RIOT_DISORIENT));
        assertTrue(SmokeGasHazardHandler.gasPriority(GrenadeSpec.GasProfile.RIOT_DISORIENT)
                > SmokeGasHazardHandler.gasPriority(GrenadeSpec.GasProfile.CS_TEAR));
        assertEquals(0, SmokeGasHazardHandler.gasPriority(GrenadeSpec.GasProfile.NONE));

        assertEquals(20, SmokeGasHazardHandler.getChokeIntervalTicks(GrenadeSpec.GasProfile.CHOKE_BURST));
        assertEquals(24, SmokeGasHazardHandler.getChokeIntervalTicks(GrenadeSpec.GasProfile.TOXIN_HEAVY));
        assertEquals(28, SmokeGasHazardHandler.getChokeIntervalTicks(GrenadeSpec.GasProfile.CS_TEAR));

        assertEquals(0.78F, SmokeGasHazardHandler.computeCombinedEyeProtection(0.78F, 0.0F), 1.0E-5F);
        assertEquals(0.88F, SmokeGasHazardHandler.computeCombinedEyeProtection(0.78F, 0.65F), 1.0E-5F);
        assertEquals(0.95F, SmokeGasHazardHandler.computeCombinedEyeProtection(0.78F, 0.85F), 1.0E-5F);

        assertEquals(2.5F, SmokeGasHazardHandler.computeInhaledResidualSec(GrenadeSpec.GasProfile.CS_TEAR, 0.78F, 0.0F, true), 1.0E-5F);
        assertEquals(5.0F, SmokeGasHazardHandler.computeInhaledResidualSec(GrenadeSpec.GasProfile.CS_TEAR, 0.78F, 4.5F, false), 1.0E-5F);
        assertEquals(14.0F, SmokeGasHazardHandler.computeInhaledResidualSec(GrenadeSpec.GasProfile.TOXIN_HEAVY, 0.78F, 13.5F, false), 1.0E-5F);

        assertEquals(3.0F * 1.65F, SmokeGasHazardHandler.computeResidualDecayMultiplier(GrenadeSpec.GasProfile.CS_TEAR, true, true), 1.0E-5F);
        assertEquals(2.2F, SmokeGasHazardHandler.computeResidualDecayMultiplier(GrenadeSpec.GasProfile.TOXIN_HEAVY, true, false), 1.0E-5F);

        assertEquals(0.0F, SmokeGasHazardHandler.computeNonLethalGasDamage(1.0F, 2.0F), 1.0E-5F);
        assertEquals(0.4F, SmokeGasHazardHandler.computeNonLethalGasDamage(0.75F, 2.4F), 1.0E-5F);
        assertEquals(0.75F, SmokeGasHazardHandler.computeNonLethalGasDamage(0.75F, 10.0F), 1.0E-5F);

        assertEquals(-0.25D, SmokeGasHazardHandler.quantizeSlowAmount(-0.24D), 1.0E-6D);
        assertEquals(-0.225D, SmokeGasHazardHandler.quantizeSlowAmount(-0.22D), 1.0E-6D);
    }
}
