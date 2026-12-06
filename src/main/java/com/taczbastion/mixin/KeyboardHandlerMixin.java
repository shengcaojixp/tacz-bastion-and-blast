package com.taczbastion.mixin;

import com.taczbastion.client.NvgClientHandler;
import com.taczbastion.client.PouchRadialKeyHandler;
import net.minecraft.client.KeyboardHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 拦截长按 B（或自定义轮盘键）的初始按下事件：
 * - 若玩家未穿戴带口袋的防弹衣/弹挂，完全放行；
 * - 若穿戴了口袋装备：短按松手时补发完整 PRESS+RELEASE 给背包等其他模组；长按达到阈值则直接呼出战术口袋轮盘。
 */
@Mixin(KeyboardHandler.class)
public abstract class KeyboardHandlerMixin {
    @Inject(
            method = "keyPress(JIIII)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void taczBastion$interceptRadialHoldKey(
            long windowPointer,
            int key,
            int scanCode,
            int action,
            int modifiers,
            CallbackInfo ci
    ) {
        if (PouchRadialKeyHandler.isReplayingSyntheticTap()) {
            return;
        }
        KeyboardHandler self = (KeyboardHandler) (Object) this;
        if (PouchRadialKeyHandler.onRawKeyPress(self, windowPointer, key, scanCode, action, modifiers)
                || NvgClientHandler.onRawKeyPress(windowPointer, key, action)
                || com.taczbastion.client.blast.GrenadeInputHandler.onRawKeyPress(windowPointer, key, action)) {
            ci.cancel();
        }
    }
}
