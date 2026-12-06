package com.taczbastion.combat;

import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.IAmmoBox;
import com.tacz.guns.api.item.gun.AbstractGunItem;
import com.taczbastion.item.ChestRigItem;
import com.taczbastion.item.PlateCarrierItem;
import com.taczbastion.item.PlateCarrierStorage;
import com.taczbastion.util.ArmorSlotHelper;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;

/**
 * 便携弹药桥接工具：
 * 让 TACZ 枪械换弹（含 Lua 换弹脚本与客户端备弹 HUD 显示）能够直接检索并消耗玩家穿戴在
 * Curios 槽位或原版装备栏上的 56 弹挂携行袋与防弹衣随身弹匣袋中的散装子弹和 TACZ 弹药盒。
 */
public final class PouchAmmoBridge {
    private PouchAmmoBridge() {
    }

    public static boolean hasAmmoInPouches(LivingEntity shooter, ItemStack gunItem) {
        if (shooter == null || gunItem.isEmpty()) {
            return false;
        }
        for (ItemStack gear : getPouchContainers(shooter)) {
            ItemStackHandler handler = loadPouchForItem(gear);
            if (handler == null) {
                continue;
            }
            int ammoLimit = getActiveAmmoSlotLimit(gear, handler);
            for (int i = 0; i < ammoLimit; i++) {
                if (isUsableAmmo(gunItem, handler.getStackInSlot(i))) {
                    return true;
                }
            }
        }
        return false;
    }

    public static int countAmmoInPouches(LivingEntity shooter, ItemStack gunItem) {
        if (shooter == null || gunItem.isEmpty()) {
            return 0;
        }
        int total = 0;
        for (ItemStack gear : getPouchContainers(shooter)) {
            ItemStackHandler handler = loadPouchForItem(gear);
            if (handler == null) {
                continue;
            }
            int ammoLimit = getActiveAmmoSlotLimit(gear, handler);
            for (int i = 0; i < ammoLimit; i++) {
                ItemStack st = handler.getStackInSlot(i);
                if (st.isEmpty()) {
                    continue;
                }
                if (st.getItem() instanceof IAmmo ammo && ammo.isAmmoOfGun(gunItem, st)) {
                    total += Math.min(st.getCount(), 9999 - total);
                } else if (st.getItem() instanceof IAmmoBox box && box.isAmmoBoxOfGun(gunItem, st)) {
                    if (box.isAllTypeCreative(st) || box.isCreative(st)) {
                        return 9999;
                    }
                    int cnt = Math.max(0, box.getAmmoCount(st));
                    total += Math.min(cnt, 9999 - total);
                }
                if (total >= 9999) {
                    return 9999;
                }
            }
        }
        return Math.min(9999, total);
    }

    /**
     * 优先从弹挂携行袋、再从防弹衣弹匣袋抽取最多 neededAmount 发适配弹药（支持散装弹药与弹药盒），
     * 抽弹后立即写回物品 NBT 并更新装备槽位副本以触发客户端外观鼓/瘪实时同步。
     */
    public static int consumeAmmoFromPouches(LivingEntity shooter, AbstractGunItem gun, ItemStack gunItem, int neededAmount) {
        if (shooter == null || gunItem.isEmpty() || neededAmount <= 0) {
            return 0;
        }
        int extractedTotal = 0;
        int remaining = neededAmount;

        ItemStack[] containers = getPouchContainers(shooter);
        for (int idx = 0; idx < containers.length && remaining > 0; idx++) {
            ItemStack carrierOrRig = containers[idx];
            ItemStackHandler pouch = loadPouchForItem(carrierOrRig);
            if (pouch == null) {
                continue;
            }

            int ammoLimit = getActiveAmmoSlotLimit(carrierOrRig, pouch);
            // 若主弹药袋内放了创造模式/全弹种弹药盒，直接满额供弹且不扣减余量
            for (int s = 0; s < ammoLimit; s++) {
                ItemStack st = pouch.getStackInSlot(s);
                if (!st.isEmpty() && st.getItem() instanceof IAmmoBox box
                        && box.isAmmoBoxOfGun(gunItem, st)
                        && (box.isAllTypeCreative(st) || box.isCreative(st))) {
                    return extractedTotal + remaining;
                }
            }

            // 弹挂仅从前 magSlots 格（青框主弹药袋）抽弹；副包/臀包格不参与 R 键自动供弹
            IItemHandler ammoView = ammoLimit < pouch.getSlots()
                    ? new BoundedItemHandler(pouch, ammoLimit)
                    : pouch;
            int taken = gun.findAndExtractInventoryAmmo(ammoView, gunItem, remaining);
            if (taken > 0) {
                ItemStack updated = carrierOrRig.copy();
                savePouchForItem(updated, pouch);
                if (updated.getItem() instanceof ChestRigItem) {
                    ArmorSlotHelper.saveEquippedChestRig(shooter, updated);
                } else if (updated.getItem() instanceof PlateCarrierItem) {
                    ArmorSlotHelper.saveEquippedCarrier(shooter, updated);
                }
                extractedTotal += taken;
                remaining -= taken;
            }
        }
        return extractedTotal;
    }

    private static ItemStack[] getPouchContainers(LivingEntity shooter) {
        return new ItemStack[] {
                ArmorSlotHelper.getEquippedChestRig(shooter),
                ArmorSlotHelper.getEquippedCarrier(shooter)
        };
    }

    private static boolean isUsableAmmo(ItemStack gunItem, ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        if (stack.getItem() instanceof IAmmo ammo) {
            return ammo.isAmmoOfGun(gunItem, stack);
        }
        if (stack.getItem() instanceof IAmmoBox box && box.isAmmoBoxOfGun(gunItem, stack)) {
            return box.isAllTypeCreative(stack) || box.isCreative(stack) || box.getAmmoCount(stack) > 0;
        }
        return false;
    }

    private static ItemStackHandler loadPouchForItem(ItemStack stack) {
        if (stack.isEmpty()) {
            return null;
        }
        if (stack.getItem() instanceof ChestRigItem) {
            return ChestRigItem.loadPouch(stack);
        }
        if (stack.getItem() instanceof PlateCarrierItem pc && pc.getPouchSlots() > 0) {
            return PlateCarrierStorage.loadPouch(stack, PlateCarrierStorage.TAG_CARRIER_POUCH, pc.getPouchSlots());
        }
        return null;
    }

    private static int getActiveAmmoSlotLimit(ItemStack gear, ItemStackHandler handler) {
        if (gear.getItem() instanceof ChestRigItem rig) {
            return Math.min(handler.getSlots(), Math.max(0, rig.getSpec().magSlots()));
        }
        return handler.getSlots();
    }

    /** 仅暴露前 maxSlots 格的只读边界包装，使弹挂副包不参与 TACZ 自动换弹抽弹。 */
    private static final class BoundedItemHandler implements IItemHandler {
        private final ItemStackHandler delegate;
        private final int maxSlots;

        private BoundedItemHandler(ItemStackHandler delegate, int maxSlots) {
            this.delegate = delegate;
            this.maxSlots = maxSlots;
        }

        @Override
        public int getSlots() {
            return maxSlots;
        }

        @Override
        public @NotNull ItemStack getStackInSlot(int slot) {
            return slot >= 0 && slot < maxSlots ? delegate.getStackInSlot(slot) : ItemStack.EMPTY;
        }

        @Override
        public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
            return slot >= 0 && slot < maxSlots ? delegate.insertItem(slot, stack, simulate) : stack;
        }

        @Override
        public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
            return slot >= 0 && slot < maxSlots ? delegate.extractItem(slot, amount, simulate) : ItemStack.EMPTY;
        }

        @Override
        public int getSlotLimit(int slot) {
            return slot >= 0 && slot < maxSlots ? delegate.getSlotLimit(slot) : 0;
        }

        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return slot >= 0 && slot < maxSlots && delegate.isItemValid(slot, stack);
        }
    }

    private static void savePouchForItem(ItemStack stack, ItemStackHandler pouch) {
        if (stack.getItem() instanceof ChestRigItem) {
            ChestRigItem.savePouch(stack, pouch);
        } else if (stack.getItem() instanceof PlateCarrierItem) {
            PlateCarrierStorage.savePouch(stack, PlateCarrierStorage.TAG_CARRIER_POUCH, pouch);
        }
    }
}
