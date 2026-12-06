package com.taczbastion.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.taczbastion.api.client.BastionClientApi;
import com.taczbastion.client.renderer.TacticalGeoItemRenderer;
import com.taczbastion.item.BallisticPlateItem;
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
 * 客户端物品渲染扩展工厂：统一为所有战术装备和靶子物品挂载 3D BEWLR 渲染器，
 * 并为防弹插板提供第一人称/第三人称战地塞板动画，避免在各 Item 类中堆砌客户端依赖。
 */
public final class BastionClientExtensions {
    private static final HumanoidModel.ArmPose INSERT_PLATE_POSE = HumanoidModel.ArmPose.create(
            "TACZ_BNB_INSERT_PLATE",
            false,
            (model, entity, arm) -> {
                float progress = 0.5f;
                if (entity.isUsingItem()) {
                    progress = Mth.clamp(
                            1.0f - entity.getUseItemRemainingTicks() / (float) BallisticPlateItem.USE_DURATION_TICKS,
                            0.0f,
                            1.0f
                    );
                }
                ModelPart activeArm = (arm == HumanoidArm.RIGHT) ? model.rightArm : model.leftArm;
                ModelPart offArm = (arm == HumanoidArm.RIGHT) ? model.leftArm : model.rightArm;
                float dir = (arm == HumanoidArm.RIGHT) ? 1.0f : -1.0f;
                float offDir = -dir;

                float lift = smoothstep(0.0f, 0.26f, progress);
                float align = smoothstep(0.26f, 0.44f, progress);
                float slide = smoothstep(0.44f, 0.78f, progress);
                float pat = Mth.sin(smoothstep(0.78f, 0.96f, progress) * Mth.PI);

                // 第三人称主手高举至胸口上方，抓握插板上沿从上往下压入前胸袋，最后拍实封口
                activeArm.xRot = -0.75f - 1.05f * lift - 0.15f * align + 1.00f * slide - 0.20f * pat;
                activeArm.yRot = (-0.48f * lift - 0.10f * align + 0.06f * slide) * dir;
                activeArm.zRot = (0.28f * lift - 0.14f * slide + 0.10f * pat) * dir;

                // 副手（通常为左手）同步做出：伸向胸口拉链 -> 向下拉开胸袋 -> 扶住袋口 -> 拉回封口
                float reach = smoothstep(0.00f, 0.18f, progress);
                float unzip = smoothstep(0.18f, 0.42f, progress);
                float zipClose = smoothstep(0.78f, 0.96f, progress);
                offArm.xRot = -0.30f - 1.05f * reach + 0.62f * unzip - 0.28f * zipClose;
                offArm.yRot = (-0.68f * reach + 0.24f * unzip - 0.24f * zipClose) * offDir;
                offArm.zRot = (0.14f * reach + 0.12f * unzip - 0.16f * zipClose) * offDir;
            }
    );

    private BastionClientExtensions() {
    }

    public static void applyGeoItemRenderer(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(new IClientItemExtensions() {
            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                return TacticalGeoItemRenderer.getInstance();
            }
        });
    }

    public static void applyPlateInsertExtensions(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(new IClientItemExtensions() {
            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                return TacticalGeoItemRenderer.getInstance();
            }

            @Override
            public HumanoidModel.ArmPose getArmPose(LivingEntity entityLiving, InteractionHand hand, ItemStack itemStack) {
                if (entityLiving.isUsingItem()
                        && entityLiving.getUsedItemHand() == hand
                        && !BastionClientApi.isThirdPersonPlatePoseOverridden(entityLiving)) {
                    return INSERT_PLATE_POSE;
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
                if (!player.isUsingItem() || BastionClientApi.isFirstPersonPlateAnimOverridden(player)) {
                    return false;
                }
                InteractionHand activeHand = player.getUsedItemHand();
                HumanoidArm activeArm = (activeHand == InteractionHand.MAIN_HAND)
                        ? player.getMainArm()
                        : player.getMainArm().getOpposite();
                if (arm != activeArm) {
                    return false;
                }

                int dir = (arm == HumanoidArm.RIGHT) ? 1 : -1;
                float p = Mth.clamp(
                        1.0f - (player.getUseItemRemainingTicks() - partialTick + 1.0f)
                                / (float) BallisticPlateItem.USE_DURATION_TICKS,
                        0.0f,
                        1.0f
                );

                applyPlateInsertTransform(poseStack, dir, p);
                // 实测模型 0° 为外凸面朝向玩家，180° 为内凹面贴向胸口；从待机 145° 平滑转正 +35° 至 180°
                float orient = smoothstep(0.04f, 0.32f, p);
                poseStack.mulPose(Axis.YP.rotationDegrees(dir * 35.0f * orient));
                return true;
            }
        });
    }

    /**
     * 主手插板与手臂共用的第一人称塞板变换，保证插板与右手在举起、对准、下压和拍实阶段完全同步运动。
     */
    public static void applyPlateInsertTransform(PoseStack poseStack, int dir, float p) {
        float entry = smoothstep(0.00f, 0.24f, p);
        float bring = smoothstep(0.04f, 0.32f, p);
        float align = smoothstep(0.30f, 0.44f, p);
        float slide = smoothstep(0.44f, 0.84f, p);
        float tuck = smoothstep(0.82f, 0.98f, p);

        // 从默认右下手持位平滑抬到胸前中央偏右，最后完全沉入胸口下方避免收尾闪回
        poseStack.translate(dir * 0.56f, -0.52f - 0.16f * (1.0f - entry), -0.72f);

        float alignHover = Mth.sin(align * Mth.PI);
        float patImpulse = Mth.sin(Mth.clamp((p - 0.84f) / 0.14f, 0.0f, 1.0f) * Mth.PI);

        float tx = -dir * (0.40f * bring + 0.02f * align - 0.04f * slide);
        float ty = 0.28f * bring + 0.015f * alignHover - 0.42f * slide - 0.32f * tuck + 0.02f * patImpulse;
        float tz = 0.04f * bring + 0.015f * alignHover + 0.08f * slide;

        poseStack.translate(tx, ty, tz);
        poseStack.mulPose(Axis.YP.rotationDegrees(dir * (16.0f * bring - 4.0f * slide)));
        poseStack.mulPose(Axis.XP.rotationDegrees(-6.0f * bring - 2.0f * alignHover - 10.0f * slide));
        poseStack.mulPose(Axis.ZP.rotationDegrees(dir * (6.0f * bring - 4.0f * slide)));
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float t = Mth.clamp((x - edge0) / (edge1 - edge0), 0.0f, 1.0f);
        return t * t * (3.0f - 2.0f * t);
    }
}
