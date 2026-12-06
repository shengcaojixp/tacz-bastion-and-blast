package com.taczbastion.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.taczbastion.client.EnvgThermalRenderer;
import com.taczbastion.client.blast.BlastClientEffects;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class GameRendererThermalMixin {
    @Inject(method = "renderItemInHand", at = @At("HEAD"))
    private void taczBastion$captureWorldDepthBeforeHand(
            PoseStack poseStack, Camera camera, float partialTick, CallbackInfo ci) {
        EnvgThermalRenderer.captureWorldDepthBeforeHand();
    }

    @Inject(method = "renderItemInHand", at = @At("RETURN"))
    private void taczBastion$captureHandDepthAfterHand(
            PoseStack poseStack, Camera camera, float partialTick, CallbackInfo ci) {
        EnvgThermalRenderer.captureHandDepthAfterHand();
    }

    @Inject(
            method = "render",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/client/Options;hideGui:Z",
                    opcode = Opcodes.GETFIELD,
                    ordinal = 0
            ),
            require = 0
    )
    private void taczBastion$renderPostWorldEffects(float partialTicks, long nanoTime, boolean renderLevel, CallbackInfo ci) {
        BlastClientEffects.renderPostWorldScreenEffects(partialTicks);
    }
}
