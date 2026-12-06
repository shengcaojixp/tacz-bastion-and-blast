package com.taczbastion.client.blast;

import com.mojang.blaze3d.vertex.PoseStack;
import com.taczbastion.client.renderer.TacticalGeoItemRenderer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

import java.util.function.Consumer;

/**
 * 投掷物物品的客户端渲染扩展：
 * - 绑定统一 3D BEWLR（TacticalGeoItemRenderer）实现物品栏、掉落物与手持 3D 展示；
 * - 提供第三人称战术持雷姿态（待机轻抬戒备，蓄力/拔环/投掷时由 GrenadeAnimController 接管 6 态双手联动）；
 * - 在 GrenadeAnimController 接管第一人称动画时拦截原版手部变换，避免双重渲染与原版挥手抖动。
 */
public final class GrenadeClientExtensions {
    private static final HumanoidModel.ArmPose GRENADE_READY_POSE = HumanoidModel.ArmPose.create(
            "TACZ_BNB_GRENADE_READY",
            false,
            (model, entity, arm) -> {
                ModelPart activeArm = (arm == HumanoidArm.RIGHT) ? model.rightArm : model.leftArm;
                float dir = (arm == HumanoidArm.RIGHT) ? 1.0F : -1.0F;
                float headPitch = Mth.clamp(model.head.xRot, -0.75F, 0.75F);
                activeArm.xRot = -0.68F + headPitch * 0.30F;
                activeArm.yRot = -0.18F * dir;
                activeArm.zRot = 0.08F * dir;
            }
    );

    private GrenadeClientExtensions() {
    }

    public static void apply(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(new IClientItemExtensions() {
            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                return TacticalGeoItemRenderer.getInstance();
            }

            @Override
            public HumanoidModel.ArmPose getArmPose(LivingEntity entityLiving, InteractionHand hand, ItemStack itemStack) {
                if (hand == InteractionHand.MAIN_HAND && !itemStack.isEmpty()) {
                    return GRENADE_READY_POSE;
                }
                return null;
            }

            @Override
            public boolean applyForgeHandTransform(
                    PoseStack poseStack,
                    LocalPlayer player,
                    HumanoidArm arm,
                    ItemStack itemInHand,
                    float partialTick,
                    float equipProcess,
                    float swingProcess
            ) {
                return GrenadeAnimController.isTakingOverMainHandRender() && arm == player.getMainArm();
            }
        });
    }
}
