package com.taczbastion.mixin;

import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.client.gameplay.ClientAmmoCount;
import com.taczbastion.combat.PouchAmmoBridge;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 将弹挂与防弹衣弹匣袋里的弹药及弹药盒余量一并计入 TACZ 右下角 HUD 备弹数量显示。
 */
@Mixin(value = ClientAmmoCount.class, remap = false)
public final class ClientAmmoCountMixin {
    @Inject(method = "get", at = @At("RETURN"), cancellable = true)
    private static void taczBastion$includePouchAmmoCount(
            LocalPlayer player,
            ItemStack gunItem,
            IGun iGun,
            CallbackInfoReturnable<Integer> cir
    ) {
        int current = cir.getReturnValue();
        if (current >= 9999 || player == null || !IGunOperator.fromLivingEntity(player).needCheckAmmo()
                || iGun.useDummyAmmo(gunItem)) {
            return;
        }
        int extra = PouchAmmoBridge.countAmmoInPouches(player, gunItem);
        if (extra > 0) {
            cir.setReturnValue(Math.min(9999, current + extra));
        }
    }
}
