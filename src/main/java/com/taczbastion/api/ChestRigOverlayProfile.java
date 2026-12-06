package com.taczbastion.api;

/**
 * 弹挂套穿在防弹衣外侧时的贴合包覆参数（单位：模型像素 px，16px = 1 方块）。
 * 附属模组若新增自定义防弹衣，可通过 {@link BastionApi#registerChestRigOverlayProfile} 注册专属贴合参数。
 */
public record ChestRigOverlayProfile(
        float scaleX,
        float scaleY,
        float frontNoPlatePx,
        float frontWithPlatePx,
        float frontWithPouchesPx,
        float backNoPlatePx,
        float backWithPlatePx
) {
    /** JPC 2.0 轻量化携板背心的默认包覆参数 */
    public static final ChestRigOverlayProfile JPC_DEFAULT = new ChestRigOverlayProfile(
            1.10F, 1.02F, -3.10F, -3.65F, -4.45F, 3.05F, 3.55F
    );

    /** 6B45 重型防弹衣的默认包覆参数 */
    public static final ChestRigOverlayProfile HEAVY_6B45 = new ChestRigOverlayProfile(
            1.21F, 1.04F, -3.45F, -3.72F, -4.45F, 3.05F, 3.68F
    );
}
