package com.taczbastion.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.taczbastion.client.EnvgThermalRenderer;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public abstract class LevelRendererThermalMixin {
    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void taczBastion$beginThermalFrame(
            PoseStack poseStack, float partialTick, long finishNanoTime, boolean renderBlockOutline,
            Camera camera, GameRenderer gameRenderer, LightTexture lightTexture, Matrix4f projectionMatrix,
            CallbackInfo ci) {
        EnvgThermalRenderer.beginFrame();
    }

    @ModifyVariable(method = "renderEntity", at = @At("HEAD"), argsOnly = true)
    private MultiBufferSource taczBastion$wrapThermalEntityBuffer(
            MultiBufferSource bufferSource,
            Entity entity, double camX, double camY, double camZ, float partialTick, PoseStack poseStack) {
        return EnvgThermalRenderer.wrap(bufferSource, entity);
    }
}
