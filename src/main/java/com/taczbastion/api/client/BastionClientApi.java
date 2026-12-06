package com.taczbastion.api.client;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.taczbastion.client.renderer.TacticalCurioRenderer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

/**
 * Bastion & Blast（壁垒与爆破）客户端动画与动作模组扩展 API：
 * 专为未来的“更多弯曲（Mo' Bends 风格）”等全身/第一人称动作优化模组预留，
 * 允许外部模组接管 3D 护具骨骼随动、或覆盖内置的补甲第一/三人称手部动画。
 */
public final class BastionClientApi {
    @FunctionalInterface
    public interface ArmorArticulationHook {
        /**
         * 在 3D 战术护具模型提交渲染前回调。
         * 外部动作模组可直接调整 {@code poseStack}（如跟随弯曲上半身倾角）或微调 {@code model} 的骨骼旋转。
         */
        void onApplyArmorArticulation(
                LivingEntity entity,
                ItemStack stack,
                String modelKey,
                TacticalCurioRenderer.AttachType attachType,
                BedrockModel model,
                HumanoidModel<?> humanoid,
                PoseStack poseStack,
                float partialTicks
        );
    }

    private static final List<ArmorArticulationHook> ARTICULATION_HOOKS = new CopyOnWriteArrayList<>();
    private static final List<Predicate<Player>> FIRST_PERSON_PLATE_ANIM_OVERRIDES = new CopyOnWriteArrayList<>();
    private static final List<Predicate<LivingEntity>> THIRD_PERSON_PLATE_POSE_OVERRIDES = new CopyOnWriteArrayList<>();

    private BastionClientApi() {
    }

    /** 注册 3D 护具骨骼随动/弯曲适配钩子（供外部动作模组驱动护肩、护裆或躯干倾角）。 */
    public static void registerArmorArticulationHook(ArmorArticulationHook hook) {
        if (hook != null) {
            ARTICULATION_HOOKS.add(hook);
        }
    }

    /**
     * 注册第一人称补甲动画接管判定：
     * 当任意已注册判定返回 {@code true} 时，本模组将跳过内置的第一人称插板手部与镜头晃动变换，交由外部动作模组接管。
     */
    public static void registerFirstPersonPlateAnimOverride(Predicate<Player> overridePredicate) {
        if (overridePredicate != null) {
            FIRST_PERSON_PLATE_ANIM_OVERRIDES.add(overridePredicate);
        }
    }

    /**
     * 注册第三人称补甲 ArmPose 接管判定：
     * 当任意已注册判定返回 {@code true} 时，本模组不再强制覆盖 {@code HumanoidModel} 手臂姿态，交由外部动作模组接管。
     */
    public static void registerThirdPersonPlatePoseOverride(Predicate<LivingEntity> overridePredicate) {
        if (overridePredicate != null) {
            THIRD_PERSON_PLATE_POSE_OVERRIDES.add(overridePredicate);
        }
    }

    public static void invokeArmorArticulationHooks(
            LivingEntity entity,
            ItemStack stack,
            String modelKey,
            TacticalCurioRenderer.AttachType attachType,
            BedrockModel model,
            HumanoidModel<?> humanoid,
            PoseStack poseStack,
            float partialTicks
    ) {
        for (ArmorArticulationHook hook : ARTICULATION_HOOKS) {
            hook.onApplyArmorArticulation(entity, stack, modelKey, attachType, model, humanoid, poseStack, partialTicks);
        }
    }

    public static boolean isFirstPersonPlateAnimOverridden(Player player) {
        for (Predicate<Player> predicate : FIRST_PERSON_PLATE_ANIM_OVERRIDES) {
            if (predicate.test(player)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isThirdPersonPlatePoseOverridden(LivingEntity entity) {
        for (Predicate<LivingEntity> predicate : THIRD_PERSON_PLATE_POSE_OVERRIDES) {
            if (predicate.test(entity)) {
                return true;
            }
        }
        return false;
    }
}
