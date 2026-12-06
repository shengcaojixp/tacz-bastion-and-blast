package com.taczbastion.mixin;

import com.taczbastion.client.PlayerOverlayVisibilityHandler;
import com.taczbastion.client.renderer.PlayerSkinMaskCache;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 穿戴可见战术头盔且启用 MASK 模式时，将玩家皮肤替换为已清除头顶/后脑 hat 区域的缓存遮罩纹理，
 * 在消除头盔穿模的同时保留正面立体刘海。
 */
@Mixin(PlayerRenderer.class)
public abstract class PlayerRendererMixin {
    @Inject(
            method = "getTextureLocation(Lnet/minecraft/client/player/AbstractClientPlayer;)Lnet/minecraft/resources/ResourceLocation;",
            at = @At("RETURN"),
            cancellable = true
    )
    private void taczBastion$maskHelmetHatLayer(AbstractClientPlayer player, CallbackInfoReturnable<ResourceLocation> cir) {
        int maskFlags = PlayerOverlayVisibilityHandler.getSkinMaskFlags(player);
        if (maskFlags < 0) {
            return;
        }
        cir.setReturnValue(PlayerSkinMaskCache.getOrCreateMaskedSkin(cir.getReturnValue(), maskFlags));
    }
}
