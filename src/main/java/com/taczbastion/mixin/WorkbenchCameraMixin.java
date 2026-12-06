package com.taczbastion.mixin;

import com.taczbastion.client.WorkbenchCameraController;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 沉浸式工作台相机覆盖：在工作台交互过渡及驻留期间接管主相机朝向与位置。
 */
@Mixin(Camera.class)
public abstract class WorkbenchCameraMixin {
    @Shadow
    private boolean detached;

    @Shadow
    protected abstract void setPosition(Vec3 pos);

    @Shadow
    protected abstract void setRotation(float yRot, float xRot);

    @Inject(method = "setup", at = @At("TAIL"))
    private void taczBastion$applyWorkbenchCamera(
            BlockGetter level,
            Entity entity,
            boolean detached,
            boolean mirrored,
            float partialTick,
            CallbackInfo ci
    ) {
        if (!WorkbenchCameraController.isCameraControlling()) {
            return;
        }
        WorkbenchCameraController.CameraPose pose = WorkbenchCameraController.computeCameraPose((Camera) (Object) this);
        if (pose == null) {
            return;
        }
        this.detached = false;
        setRotation(pose.yaw(), pose.pitch());
        setPosition(pose.position());
    }
}
