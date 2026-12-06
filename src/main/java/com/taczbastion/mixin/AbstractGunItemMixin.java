package com.taczbastion.mixin;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.gun.AbstractGunItem;
import com.tacz.guns.util.AttachmentDataUtils;
import com.taczbastion.combat.PouchAmmoBridge;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 扩展 TACZ 枪械换弹前提检测，使其能识别穿戴在弹挂与防弹衣弹匣袋内的散装弹药及弹药盒。
 */
@Mixin(value = AbstractGunItem.class, remap = false)
public abstract class AbstractGunItemMixin {
    @Inject(method = "hasInventoryAmmo", at = @At("RETURN"), cancellable = true)
    private void taczBastion$checkPouchHasAmmo(
            LivingEntity shooter,
            ItemStack gunItem,
            boolean needCheckAmmo,
            CallbackInfoReturnable<Boolean> cir
    ) {
        AbstractGunItem self = (AbstractGunItem) (Object) this;
        if (!cir.getReturnValue() && needCheckAmmo && shooter != null
                && self.useInventoryAmmo(gunItem) && !self.useDummyAmmo(gunItem)
                && PouchAmmoBridge.hasAmmoInPouches(shooter, gunItem)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "canReload", at = @At("RETURN"), cancellable = true)
    private void taczBastion$allowReloadFromPouches(
            LivingEntity shooter,
            ItemStack gunItem,
            CallbackInfoReturnable<Boolean> cir
    ) {
        AbstractGunItem self = (AbstractGunItem) (Object) this;
        // 注意：TACZ 中 useInventoryAmmo(gun)==true 仅代表“免换弹直供枪械”，常规弹匣枪该值为 false
        if (cir.getReturnValue() || shooter == null || self.useInventoryAmmo(gunItem) || self.useDummyAmmo(gunItem)) {
            return;
        }
        boolean hasSpace = TimelessAPI.getCommonGunIndex(self.getGunId(gunItem))
                .map(index -> self.getCurrentAmmoCount(gunItem) < AttachmentDataUtils.getAmmoCountWithAttachment(gunItem, index.getGunData()))
                .orElse(false);
        if (hasSpace && PouchAmmoBridge.hasAmmoInPouches(shooter, gunItem)) {
            cir.setReturnValue(true);
        }
    }
}
