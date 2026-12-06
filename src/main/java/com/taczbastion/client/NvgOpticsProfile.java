package com.taczbastion.client;

import com.taczbastion.BastionConfig;

import java.util.Map;

/**
 * 夜视仪光学配置表：将每款夜视仪的磷光色（绿磷/白磷）、第一/第三人称光学视野形态、
 * 着色器噪点尺度、备用 HUD 标签与主题色统一绑定在一起，消除第一人称与第三人称参数脱节。
 */
public record NvgOpticsProfile(
        String modelKey,
        PhosphorType phosphor,
        TubeGeometry tubeGeometry,
        float baseGrainScale,
        String hudTag,
        int hudAccentRgb,
        int scanColorRgb,
        int bootBloomRgb,
        float fallbackScanAlpha
) {
    public enum PhosphorType {
        GREEN_P43(0.0F),
        WHITE_P45(1.0F);

        private final float shaderValue;

        PhosphorType(float shaderValue) {
            this.shaderValue = shaderValue;
        }

        public float shaderValue() {
            return shaderValue;
        }
    }

    public enum TubeGeometry {
        MONOCULAR,
        BI_OCULAR_SINGLE,
        BINOCULAR,
        PANORAMIC_QUAD
    }

    public static final NvgOpticsProfile PVS14 = new NvgOpticsProfile(
            "helmet_mod_nvg_pvs14",
            PhosphorType.GREEN_P43,
            TubeGeometry.MONOCULAR,
            1.0F,
            "AN/PVS-14 // P43",
            0x4ADE80,
            0x061C0C,
            0x86EFAC,
            13.0F
    );

    public static final NvgOpticsProfile GPNVG18 = new NvgOpticsProfile(
            "helmet_mod_nvg_gpnvg18",
            PhosphorType.WHITE_P45,
            TubeGeometry.PANORAMIC_QUAD,
            1.35F,
            "GPNVG-18 // WP",
            0x7DD3FC,
            0x081C26,
            0xBAE6FD,
            10.0F
    );

    public static final NvgOpticsProfile PVS7 = new NvgOpticsProfile(
            "helmet_mod_nvg_pvs7",
            PhosphorType.GREEN_P43,
            TubeGeometry.BI_OCULAR_SINGLE,
            0.90F,
            "AN/PVS-7 // P43",
            0x4ADE80,
            0x061C0C,
            0x86EFAC,
            14.0F
    );

    public static final NvgOpticsProfile PVS15 = new NvgOpticsProfile(
            "helmet_mod_nvg_pvs15",
            PhosphorType.GREEN_P43,
            TubeGeometry.BINOCULAR,
            1.05F,
            "AN/PVS-15 // P43",
            0x4ADE80,
            0x061C0C,
            0x86EFAC,
            12.0F
    );

    public static final NvgOpticsProfile PVS31A = new NvgOpticsProfile(
            "helmet_mod_nvg_pvs31a",
            PhosphorType.WHITE_P45,
            TubeGeometry.BINOCULAR,
            1.28F,
            "AN/PVS-31A // WP",
            0x7DD3FC,
            0x081C26,
            0xBAE6FD,
            10.0F
    );

    public static final NvgOpticsProfile DTNVS = new NvgOpticsProfile(
            "helmet_mod_nvg_dtnvs",
            PhosphorType.WHITE_P45,
            TubeGeometry.BINOCULAR,
            1.25F,
            "DTNVS // WP",
            0x7DD3FC,
            0x081C26,
            0xBAE6FD,
            10.0F
    );

    public static final NvgOpticsProfile ENVGB = new NvgOpticsProfile(
            "helmet_mod_nvg_envgb",
            PhosphorType.WHITE_P45,
            TubeGeometry.BINOCULAR,
            1.40F,
            "ENVG-B // FUSION",
            0xFBBF24,
            0x0C1A24,
            0xFDE68A,
            9.0F
    );

    public static final NvgOpticsProfile PNV10T = new NvgOpticsProfile(
            "helmet_mod_nvg_pnv10t",
            PhosphorType.GREEN_P43,
            TubeGeometry.BI_OCULAR_SINGLE,
            0.92F,
            "PNV-10T // P43",
            0x4ADE80,
            0x061C0C,
            0x86EFAC,
            14.0F
    );

    public static final NvgOpticsProfile RU_1PN105 = new NvgOpticsProfile(
            "helmet_mod_nvg_1pn105",
            PhosphorType.GREEN_P43,
            TubeGeometry.BI_OCULAR_SINGLE,
            0.96F,
            "1PN105 // P43",
            0x4ADE80,
            0x061C0C,
            0x86EFAC,
            13.5F
    );

    public static final NvgOpticsProfile RU_1PN138 = new NvgOpticsProfile(
            "helmet_mod_nvg_1pn138",
            PhosphorType.GREEN_P43,
            TubeGeometry.MONOCULAR,
            1.02F,
            "1PN138 // RATNIK",
            0x4ADE80,
            0x061C0C,
            0x86EFAC,
            13.0F
    );

    public static final NvgOpticsProfile PN21K = new NvgOpticsProfile(
            "helmet_mod_nvg_pn21k",
            PhosphorType.GREEN_P43,
            TubeGeometry.BINOCULAR,
            1.12F,
            "PN-21K // DUAL",
            0x4ADE80,
            0x061C0C,
            0x86EFAC,
            11.5F
    );

    public static final NvgOpticsProfile DEDAL_DVS8 = new NvgOpticsProfile(
            "helmet_mod_nvg_dedal_dvs8",
            PhosphorType.WHITE_P45,
            TubeGeometry.BINOCULAR,
            1.30F,
            "DEDAL DVS-8 // WP",
            0x7DD3FC,
            0x081C26,
            0xBAE6FD,
            10.0F
    );

    public static final NvgOpticsProfile KATOD_ONVS = new NvgOpticsProfile(
            "helmet_mod_nvg_katod_onvs",
            PhosphorType.WHITE_P45,
            TubeGeometry.BINOCULAR,
            1.40F,
            "KATOD ONV-S // FUSION",
            0xFBBF24,
            0x0C1A24,
            0xFDE68A,
            9.0F
    );

    public static final NvgOpticsProfile CN_WGG1 = new NvgOpticsProfile(
            "helmet_mod_nvg_cn_wgg1",
            PhosphorType.GREEN_P43,
            TubeGeometry.BI_OCULAR_SINGLE,
            0.90F,
            "WGG-1 // P43",
            0x4ADE80,
            0x061C0C,
            0x86EFAC,
            14.0F
    );

    public static final NvgOpticsProfile CN_QGF19 = new NvgOpticsProfile(
            "helmet_mod_nvg_cn_qgf19",
            PhosphorType.GREEN_P43,
            TubeGeometry.MONOCULAR,
            1.02F,
            "TYPE-19 // P43",
            0x4ADE80,
            0x061C0C,
            0x86EFAC,
            12.5F
    );

    public static final NvgOpticsProfile CN_TYPE21_BINO = new NvgOpticsProfile(
            "helmet_mod_nvg_cn_type21_bino",
            PhosphorType.WHITE_P45,
            TubeGeometry.BINOCULAR,
            1.28F,
            "TYPE-21 // WP",
            0x7DD3FC,
            0x081C26,
            0xBAE6FD,
            10.0F
    );

    public static final NvgOpticsProfile CN_NORINCO_B31 = new NvgOpticsProfile(
            "helmet_mod_nvg_cn_norinco_b31",
            PhosphorType.WHITE_P45,
            TubeGeometry.BINOCULAR,
            1.30F,
            "NVD-B31 // WP",
            0x7DD3FC,
            0x081C26,
            0xBAE6FD,
            10.0F
    );

    public static final NvgOpticsProfile CN_QNVG4 = new NvgOpticsProfile(
            "helmet_mod_nvg_cn_qnvg4",
            PhosphorType.WHITE_P45,
            TubeGeometry.PANORAMIC_QUAD,
            1.36F,
            "QNVG-4 // WP QUAD",
            0x7DD3FC,
            0x081C26,
            0xBAE6FD,
            9.5F
    );

    public static final NvgOpticsProfile CN_IR5118_FUSION = new NvgOpticsProfile(
            "helmet_mod_nvg_cn_ir5118_fusion",
            PhosphorType.WHITE_P45,
            TubeGeometry.BINOCULAR,
            1.40F,
            "IR-5118 // FUSION",
            0xFBBF24,
            0x0C1A24,
            0xFDE68A,
            9.0F
    );

    private static final Map<String, NvgOpticsProfile> PROFILES = Map.ofEntries(
            Map.entry(PVS14.modelKey, PVS14),
            Map.entry(GPNVG18.modelKey, GPNVG18),
            Map.entry(PVS7.modelKey, PVS7),
            Map.entry(PVS15.modelKey, PVS15),
            Map.entry(PVS31A.modelKey, PVS31A),
            Map.entry(DTNVS.modelKey, DTNVS),
            Map.entry(ENVGB.modelKey, ENVGB),
            Map.entry(PNV10T.modelKey, PNV10T),
            Map.entry(RU_1PN105.modelKey, RU_1PN105),
            Map.entry(RU_1PN138.modelKey, RU_1PN138),
            Map.entry(PN21K.modelKey, PN21K),
            Map.entry(DEDAL_DVS8.modelKey, DEDAL_DVS8),
            Map.entry(KATOD_ONVS.modelKey, KATOD_ONVS),
            Map.entry(CN_WGG1.modelKey, CN_WGG1),
            Map.entry(CN_QGF19.modelKey, CN_QGF19),
            Map.entry(CN_TYPE21_BINO.modelKey, CN_TYPE21_BINO),
            Map.entry(CN_NORINCO_B31.modelKey, CN_NORINCO_B31),
            Map.entry(CN_QNVG4.modelKey, CN_QNVG4),
            Map.entry(CN_IR5118_FUSION.modelKey, CN_IR5118_FUSION)
    );

    public static NvgOpticsProfile of(String nvgKey) {
        if (nvgKey == null) {
            return PVS14;
        }
        return PROFILES.getOrDefault(nvgKey, PVS14);
    }

    public boolean isPanoramic() {
        return tubeGeometry == TubeGeometry.PANORAMIC_QUAD;
    }

    public boolean isThermalFusion() {
        return "helmet_mod_nvg_envgb".equals(modelKey)
                || "helmet_mod_nvg_katod_onvs".equals(modelKey)
                || "helmet_mod_nvg_cn_ir5118_fusion".equals(modelKey);
    }

    public float resolveGrainScale(boolean auxPowerActive) {
        return auxPowerActive ? 0.45F : baseGrainScale;
    }

    /**
     * 着色器管型参数：
     * - 0.0: 全黑遮挡单圆（PVS-7 单管双目 / 经典单目）
     * - 1.0: 拟真单目 + 暗夜裸眼余光（PVS-14）
     * - 2.0: 四目全景拼接（GPNVG-18）
     * - 3.0: 第三人称全屏（无黑圈遮罩）
     * - 4.0: 标准双目微交叠双圆（PVS-15 / PVS-31A / DTNVS / ENVG-B）
     */
    public float resolveShaderTubeShape(boolean firstPerson) {
        if (!firstPerson) {
            return 3.0F;
        }
        return switch (tubeGeometry) {
            case PANORAMIC_QUAD -> 2.0F;
            case BINOCULAR -> 4.0F;
            case BI_OCULAR_SINGLE -> 0.0F;
            case MONOCULAR -> BastionConfig.MONOCULAR_REALISTIC_VIEW.get() ? 1.0F : 0.0F;
        };
    }
}
