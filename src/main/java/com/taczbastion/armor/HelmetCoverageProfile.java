package com.taczbastion.armor;

import com.taczbastion.item.HelmetModuleSpec;
import com.taczbastion.item.PlateCarrierStorage;

import java.util.Map;

/**
 * 头盔真实盔壳包覆高度档案（Bedrock 8px 头部坐标系，y ∈ [0, 8]）：
 * 统一供服务端弹道暴露区判定与客户端弹孔渲染钳位复用，保证所见即所得。
 */
public record HelmetCoverageProfile(float sideMinYPx, float backMinYPx) {
    private static final HelmetCoverageProfile DEFAULT = new HelmetCoverageProfile(4.0F, 3.8F);

    private static final Map<String, HelmetCoverageProfile> PROFILES = Map.ofEntries(
            // 美系 12 顶（与 .geo.json 实际盔壳下沿一一对应）
            Map.entry("helmet_m1", new HelmetCoverageProfile(4.72F, 4.38F)),
            Map.entry("helmet_pasgt", new HelmetCoverageProfile(2.65F, 3.85F)),
            Map.entry("helmet_cvc_dh132", new HelmetCoverageProfile(2.00F, 4.15F)),
            Map.entry("helmet_mich_2000", new HelmetCoverageProfile(3.50F, 2.85F)),
            Map.entry("helmet_mich_2001", new HelmetCoverageProfile(5.42F, 3.85F)),
            Map.entry("helmet_usmc_ech", new HelmetCoverageProfile(3.45F, 2.90F)),
            Map.entry("ops_core_fast_mt", new HelmetCoverageProfile(4.00F, 2.42F)),
            Map.entry("helmet_fast_sf", new HelmetCoverageProfile(5.65F, 3.25F)),
            Map.entry("helmet_airframe", new HelmetCoverageProfile(5.38F, 3.15F)),
            Map.entry("helmet_exfil", new HelmetCoverageProfile(5.42F, 3.18F)),
            Map.entry("helmet_mtek_flux", new HelmetCoverageProfile(5.42F, 3.20F)),
            Map.entry("helmet_ihps", new HelmetCoverageProfile(3.95F, 3.00F)),
            // 俄系 12 顶（与 .geo.json 实际盔壳下沿一一对应）
            Map.entry("helmet_ssh68", new HelmetCoverageProfile(4.28F, 4.15F)),
            Map.entry("helmet_6b7_1m", new HelmetCoverageProfile(4.02F, 4.25F)),
            Map.entry("helmet_zsh1_2m", new HelmetCoverageProfile(2.85F, 2.85F)),
            Map.entry("helmet_k6_3", new HelmetCoverageProfile(2.95F, 2.80F)),
            Map.entry("helmet_altyn", new HelmetCoverageProfile(2.85F, 2.85F)),
            Map.entry("helmet_maska_1sh", new HelmetCoverageProfile(2.20F, 1.85F)),
            Map.entry("helmet_ryst", new HelmetCoverageProfile(2.65F, 2.65F)),
            Map.entry("helmet_vulkan5", new HelmetCoverageProfile(1.75F, 1.65F)),
            Map.entry("helmet_6b27", new HelmetCoverageProfile(3.85F, 4.20F)),
            Map.entry("helmet_6b47", new HelmetCoverageProfile(3.95F, 3.70F)),
            Map.entry("helmet_lshz1_plus", new HelmetCoverageProfile(5.60F, 3.20F)),
            Map.entry("helmet_tor_l", new HelmetCoverageProfile(5.42F, 3.10F)),
            // 中系 12 顶（与 .geo.json 实际盔壳下沿一一对应）
            Map.entry("helmet_gk80", new HelmetCoverageProfile(4.35F, 4.22F)),
            Map.entry("helmet_qgf02", new HelmetCoverageProfile(3.95F, 4.15F)),
            Map.entry("helmet_qgf03", new HelmetCoverageProfile(3.45F, 3.45F)),
            Map.entry("helmet_qgf11", new HelmetCoverageProfile(4.25F, 3.85F)),
            Map.entry("helmet_wj03_riot", new HelmetCoverageProfile(3.20F, 1.90F)),
            Map.entry("helmet_pap_heavy_assault", new HelmetCoverageProfile(2.65F, 2.55F)),
            Map.entry("helmet_swat_17", new HelmetCoverageProfile(5.58F, 3.30F)),
            Map.entry("helmet_15a_specops", new HelmetCoverageProfile(5.42F, 3.15F)),
            Map.entry("helmet_type19_starry", new HelmetCoverageProfile(4.45F, 3.60F)),
            Map.entry("helmet_type21_highcut", new HelmetCoverageProfile(5.55F, 3.15F)),
            Map.entry("helmet_norinco_fast_pe", new HelmetCoverageProfile(5.65F, 3.25F)),
            Map.entry("helmet_cn_nextgen_heavy", new HelmetCoverageProfile(1.90F, 1.80F)),
            // 独立头戴式防毒面具（柔质橡胶/防化布套，低防弹遮盖）
            Map.entry("gasmask_us_m40", new HelmetCoverageProfile(5.20F, 3.80F)),
            Map.entry("gasmask_uk_s10", new HelmetCoverageProfile(5.20F, 3.80F)),
            Map.entry("gasmask_ru_gp5", new HelmetCoverageProfile(5.40F, 3.90F)),
            Map.entry("gasmask_cn_mf11b", new HelmetCoverageProfile(5.20F, 3.80F))
    );

    public static HelmetCoverageProfile of(String modelKey) {
        if (modelKey == null || modelKey.isEmpty()) {
            return DEFAULT;
        }
        return PROFILES.getOrDefault(modelKey, DEFAULT);
    }

    /**
     * 判断命中点是否落在当前头盔未覆盖的裸露头部区域（无面罩正面下方、高切/常规盔耳下或后颈下方）。
     */
    public static boolean isExposedHeadHit(
            String modelKey,
            int hitSide,
            float headNormY,
            double absLateral,
            boolean hasVisor
    ) {
        return isExposedHeadHit(
                modelKey, hitSide, headNormY, absLateral,
                hasVisor ? HelmetModuleSpec.VisorCoverage.FULL_FACE : HelmetModuleSpec.VisorCoverage.NONE
        );
    }

    /**
     * 按面罩覆盖区间（全脸 / 上半脸护目 / 下半脸下颚）判断命中点是否落在裸露头部区域。
     */
    public static boolean isExposedHeadHit(
            String modelKey,
            int hitSide,
            float headNormY,
            double absLateral,
            HelmetModuleSpec.VisorCoverage visorCoverage
    ) {
        HelmetCoverageProfile profile = of(modelKey);
        float hitYPx = 0.4F + headNormY * 7.4F;
        boolean coversUpper = visorCoverage == HelmetModuleSpec.VisorCoverage.FULL_FACE
                || visorCoverage == HelmetModuleSpec.VisorCoverage.UPPER_EYE;
        boolean coversLower = visorCoverage == HelmetModuleSpec.VisorCoverage.FULL_FACE
                || visorCoverage == HelmetModuleSpec.VisorCoverage.LOWER_MANDIBLE;
        if (hitSide == PlateCarrierStorage.DECAL_SIDE_FRONT) {
            if (absLateral <= 0.15) {
                if (headNormY >= 0.60F) {
                    return false;
                }
                if (headNormY >= 0.36F) {
                    return !coversUpper;
                }
                if (headNormY >= 0.28F) {
                    return !(coversUpper || coversLower);
                }
                return !coversLower;
            }
            boolean sideCovered = (headNormY >= 0.32F) ? coversUpper : coversLower;
            return hitYPx < profile.sideMinYPx() - 0.25F && !sideCovered;
        }
        if (hitSide == PlateCarrierStorage.DECAL_SIDE_LEFT || hitSide == PlateCarrierStorage.DECAL_SIDE_RIGHT) {
            if (hitYPx >= profile.sideMinYPx() - 0.25F) {
                return false;
            }
            if (visorCoverage == HelmetModuleSpec.VisorCoverage.LOWER_MANDIBLE && hitYPx < 2.05F) {
                return false;
            }
            if (visorCoverage == HelmetModuleSpec.VisorCoverage.FULL_FACE && hitYPx < 5.35F) {
                return false;
            }
            return true;
        }
        return hitYPx < profile.backMinYPx() - 0.25F;
    }
}
