package com.taczbastion.mixin;

import com.tacz.guns.api.item.gun.AbstractGunItem;
import com.tacz.guns.item.ModernKineticGunScriptAPI;
import com.taczbastion.combat.PouchAmmoBridge;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 拦截 TACZ 枪械换弹脚本 API 的弹药检测与消耗流程：
 * 换弹时优先从弹挂携行袋与防弹衣弹匣袋提取弹药（含弹药盒），不足部分再从玩家主背包抽取。
 */
@Mixin(value = ModernKineticGunScriptAPI.class, remap = false)
public abstract class ModernKineticGunScriptAPIMixin {
    @Shadow
    private LivingEntity shooter;

    @Shadow
    private ItemStack itemStack;

    @Shadow
    private AbstractGunItem abstractGunItem;

    @Shadow
    public abstract boolean useInventoryAmmo();

    @Shadow
    public abstract boolean isReloadingNeedConsumeAmmo();

    @Inject(method = "hasAmmoToConsume", at = @At("RETURN"), cancellable = true)
    private void taczBastion$scriptHasAmmoInPouches(CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValue()
                && shooter != null
                && isReloadingNeedConsumeAmmo()
                && !abstractGunItem.useDummyAmmo(itemStack)
                && PouchAmmoBridge.hasAmmoInPouches(shooter, itemStack)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "consumeAmmoFromPlayer", at = @At("HEAD"), cancellable = true)
    private void taczBastion$consumeFromPouchesFirst(int neededAmount, CallbackInfoReturnable<Integer> cir) {
        if (shooter == null
                || !isReloadingNeedConsumeAmmo()
                || abstractGunItem.useDummyAmmo(itemStack)) {
            return;
        }
        int fromPouches = PouchAmmoBridge.consumeAmmoFromPouches(shooter, abstractGunItem, itemStack, neededAmount);
        if (fromPouches <= 0) {
            return; // 携带袋里没有适配弹药，继续走 TACZ 原版玩家背包扣弹
        }
        int remaining = neededAmount - fromPouches;
        int fromInventory = 0;
        if (remaining > 0) {
            fromInventory = shooter.getCapability(ForgeCapabilities.ITEM_HANDLER, null)
                    .map(handler -> abstractGunItem.findAndExtractInventoryAmmo(handler, itemStack, remaining))
                    .orElse(0);
        }
        cir.setReturnValue(fromPouches + fromInventory);
    }
}
