package com.taczbastion.combat;

import com.taczbastion.entity.BallisticDummyEntity;
import net.minecraft.world.entity.LivingEntity;

/**
 * 实体解剖比例与弹道/贴花映射配置表（单一真相源）：
 * 将不同体型的真实米制高度（护裆下缘、腰线、肩线、头部起止）与弹孔归一化区间统一绑定，
 * 避免假人底座高度或模型缩放导致部位判定、护甲覆盖与 3D 弹孔落点互相错位。
 */
public record EntityAnatomyProfile(
        double groinMinY,
        double waistY,
        double shoulderY,
        double headMinY,
        double headMaxY
) {
    /**
     * 标准玩家/人形实体（总高约 1.80m，腰线 0.67m，肩颈 1.44m，头顶 1.80m）
     */
    public static final EntityAnatomyProfile HUMANOID = new EntityAnatomyProfile(
            0.54,
            0.67,
            1.44,
            1.44,
            1.80
    );

    /**
     * 弹道测试假人（含底座总碰撞箱 2.06m，模型缩放 0.95；腰线 13px=0.772m，肩颈 26px=1.544m，头顶 34px=2.018m）
     */
    public static final EntityAnatomyProfile BALLISTIC_DUMMY = new EntityAnatomyProfile(
            0.65,
            0.772,
            1.544,
            1.544,
            2.018
    );

    public static EntityAnatomyProfile of(LivingEntity entity) {
        if (entity instanceof BallisticDummyEntity) {
            return BALLISTIC_DUMMY;
        }
        double h = Math.max(0.5, entity.getBbHeight());
        if (Math.abs(h - 1.80) < 0.05) {
            return HUMANOID;
        }
        double scale = h / 1.80;
        return new EntityAnatomyProfile(
                HUMANOID.groinMinY * scale,
                HUMANOID.waistY * scale,
                HUMANOID.shoulderY * scale,
                HUMANOID.headMinY * scale,
                HUMANOID.headMaxY * scale
        );
    }

    public float computeTorsoNormY(double localY) {
        return clamp01((float) ((localY - waistY) / Math.max(0.1, shoulderY - waistY)));
    }

    public float computeHeadNormY(double localY) {
        return clamp01((float) ((localY - headMinY) / Math.max(0.1, headMaxY - headMinY)));
    }

    public boolean isHeadshotHeight(double localY) {
        return localY >= headMinY;
    }

    private static float clamp01(float v) {
        return Math.max(0.0F, Math.min(1.0F, v));
    }
}
