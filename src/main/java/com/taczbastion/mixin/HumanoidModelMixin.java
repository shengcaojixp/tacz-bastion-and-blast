package com.taczbastion.mixin;

import com.taczbastion.client.NvgClientHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 第三人称头盔夜视仪翻折抬手动画：
 * 在玩家切换头盔 NVG 期间，将副手（默认左手）顺滑抬起至额前支架位置拨动夜视仪后再自然放下。
 */
@Mixin(HumanoidModel.class)
public abstract class HumanoidModelMixin<T extends LivingEntity> {
    @Shadow
    @Final
    public ModelPart leftArm;

    @Shadow
    @Final
    public ModelPart rightArm;

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void taczBastion$applyThirdPersonNvgFlipArm(
            T entity,
            float limbSwing,
            float limbSwingAmount,
            float ageInTicks,
            float netHeadYaw,
            float headPitch,
            CallbackInfo ci
    ) {
        if (entity instanceof Player player
                && player == Minecraft.getInstance().player
                && NvgClientHandler.isFlippingNvg()) {
            float p = NvgClientHandler.getFlipProgress();
            boolean turningOn = NvgClientHandler.isFlipTargetOn();

            float raise = taczBastion$smoothstep(0.06F, 0.26F, p) * (1.0F - taczBastion$smoothstep(0.68F, 0.92F, p));
            if (raise > 0.001F) {
                float pull = turningOn
                        ? taczBastion$smoothstep(0.24F, 0.58F, p)
                        : (1.0F - taczBastion$smoothstep(0.26F, 0.68F, p));

                HumanoidArm offArm = player.getMainArm().getOpposite();
                ModelPart arm = (offArm == HumanoidArm.LEFT) ? this.leftArm : this.rightArm;
                float sideSign = (offArm == HumanoidArm.LEFT) ? -1.0F : 1.0F;

                float targetXRot = -2.28F + 0.36F * pull;
                float targetYRot = -sideSign * 0.42F;
                float targetZRot = sideSign * 0.14F;

                arm.xRot = Mth.lerp(raise, arm.xRot, targetXRot);
                arm.yRot = Mth.lerp(raise, arm.yRot, targetYRot);
                arm.zRot = Mth.lerp(raise, arm.zRot, targetZRot);
            }
        }
        com.taczbastion.client.blast.GrenadeAnimController.applyThirdPersonArmPose(
                (HumanoidModel<?>) (Object) this,
                entity
        );
    }

    @Unique
    private static float taczBastion$smoothstep(float e0, float e1, float x) {
        float t = Mth.clamp((x - e0) / (e1 - e0), 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }
}
