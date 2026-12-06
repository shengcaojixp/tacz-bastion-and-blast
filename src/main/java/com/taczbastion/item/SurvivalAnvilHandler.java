package com.taczbastion.item;

import com.taczbastion.TaczBastionMod;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.player.AnvilRepairEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 铁砧维修后同步防弹衣前后软衬 NBT 磨损字段，避免修好耐久条后残留旧的半面击穿标记。
 */
@Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SurvivalAnvilHandler {
    private SurvivalAnvilHandler() {
    }

    @SubscribeEvent
    public static void onAnvilRepair(AnvilRepairEvent event) {
        ItemStack output = event.getOutput();
        if (!output.isEmpty() && output.getItem() instanceof PlateCarrierItem) {
            PlateCarrierStorage.syncSoftWearAfterRepair(output);
        }
    }
}
