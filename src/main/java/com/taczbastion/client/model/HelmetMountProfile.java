package com.taczbastion.client.model;

import com.taczbastion.item.HelmetStorage;

import java.util.List;
import java.util.Map;

/**
 * 头盔型号挂载点配置表：
 * 按头盔 modelKey 集中管理侧面魔术贴章挂点与 3D 改装界面节点坐标，
 * 新增头盔型号时只需在此注册档案，无需修改渲染器或界面硬编码。
 */
public record HelmetMountProfile(
        float patchX,
        float patchY,
        float patchZ,
        float patchYawDeg,
        float patchHalfW,
        float patchHalfH,
        List<NodeAnchor> railNodes,
        NodeAnchor visorNode
) {
    public record NodeAnchor(
            int slotIndex,
            String label,
            float x,
            float y,
            float z,
            float focusYaw,
            float focusPitch
    ) {
    }

    private static HelmetMountProfile sidePatch(float patchX, float patchY, float patchZ, float halfH) {
        // 国旗贴章严格 3:2 比例（halfW = halfH * 1.5），yaw = -90° 使正面朝向 +X 外侧且左端朝向头盔前方 -Z（不左右镜像）
        float halfW = halfH * 1.5F;
        return new HelmetMountProfile(
                patchX, patchY, patchZ, -90.0F, halfW, halfH,
                List.of(
                        new NodeAnchor(HelmetStorage.SLOT_NVG, "NVG 底座", 0.0F, 6.6F, -5.1F, -15.0F, 12.0F),
                        new NodeAnchor(HelmetStorage.SLOT_LEFT_RAIL, "左侧导轨", 5.0F, 5.9F, -1.4F, 90.0F, 12.0F),
                        new NodeAnchor(HelmetStorage.SLOT_RIGHT_RAIL, "右侧导轨", -5.0F, 5.9F, -1.4F, -90.0F, 12.0F),
                        new NodeAnchor(HelmetStorage.SLOT_HEADSET, "通讯耳机", 5.0F, 3.6F, 0.0F, 90.0F, 10.0F),
                        new NodeAnchor(HelmetStorage.SLOT_TOP_STROBE, "顶部频闪", 0.0F, 9.7F, 0.2F, 155.0F, -42.0F),
                        new NodeAnchor(HelmetStorage.SLOT_COUNTERWEIGHT, "后脑配重", 0.0F, 5.2F, 4.9F, 180.0F, 8.0F),
                        new NodeAnchor(HelmetStorage.SLOT_PATCH, "魔术贴章", patchX + 0.08F, patchY, patchZ, 90.0F, 10.0F)
                ),
                new NodeAnchor(HelmetStorage.SLOT_VISOR, "防护面罩", 0.0F, 2.8F, -5.0F, -12.0F, 8.0F)
        );
    }

    public static final HelmetMountProfile DEFAULT_FAST_MT = sidePatch(4.505F, 7.30F, -0.10F, 0.46F);

    private static final Map<String, HelmetMountProfile> PROFILES = Map.ofEntries(
            // 美系模块化头盔（坐标按各型号 .geo.json 侧面魔术贴/盔壳实际外表面 +0.025px 紧贴标定）
            Map.entry("ops_core_fast_mt", DEFAULT_FAST_MT),
            Map.entry("helmet_mich_2000", sidePatch(4.545F, 6.42F, 0.00F, 0.48F)),
            Map.entry("helmet_mich_2001", sidePatch(4.525F, 6.44F, 0.00F, 0.48F)),
            Map.entry("helmet_usmc_ech", sidePatch(4.565F, 7.20F, 0.00F, 0.44F)),
            Map.entry("helmet_fast_sf", sidePatch(4.425F, 6.95F, -0.30F, 0.36F)),
            Map.entry("helmet_airframe", sidePatch(4.565F, 6.94F, -0.80F, 0.35F)),
            Map.entry("helmet_exfil", sidePatch(4.505F, 6.96F, 0.25F, 0.34F)),
            Map.entry("helmet_mtek_flux", sidePatch(4.485F, 6.88F, -0.05F, 0.38F)),
            Map.entry("helmet_ihps", sidePatch(4.545F, 6.95F, 0.15F, 0.37F)),
            // 俄系模块化头盔
            Map.entry("helmet_6b27", sidePatch(4.565F, 6.42F, 0.00F, 0.48F)),
            Map.entry("helmet_6b47", sidePatch(4.565F, 6.88F, 0.00F, 0.38F)),
            Map.entry("helmet_lshz1_plus", sidePatch(4.485F, 6.93F, 0.00F, 0.37F)),
            Map.entry("helmet_tor_l", sidePatch(4.565F, 6.92F, 0.00F, 0.39F)),
            // 中系模块化头盔
            Map.entry("helmet_qgf11", sidePatch(4.525F, 6.87F, 0.00F, 0.38F)),
            Map.entry("helmet_swat_17", sidePatch(4.485F, 6.93F, 0.00F, 0.37F)),
            Map.entry("helmet_15a_specops", sidePatch(4.505F, 6.90F, 0.00F, 0.38F)),
            Map.entry("helmet_type19_starry", sidePatch(4.545F, 6.90F, 0.00F, 0.38F)),
            Map.entry("helmet_type21_highcut", sidePatch(4.505F, 6.90F, 0.00F, 0.38F)),
            Map.entry("helmet_norinco_fast_pe", sidePatch(4.465F, 6.91F, 0.00F, 0.37F)),
            Map.entry("helmet_cn_nextgen_heavy", sidePatch(4.905F, 6.82F, 0.00F, 0.38F))
    );

    public static HelmetMountProfile get(String modelKey) {
        if (modelKey == null || modelKey.isEmpty()) {
            return DEFAULT_FAST_MT;
        }
        return PROFILES.getOrDefault(modelKey, DEFAULT_FAST_MT);
    }
}
