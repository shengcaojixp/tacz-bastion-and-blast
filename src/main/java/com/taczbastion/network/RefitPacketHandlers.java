package com.taczbastion.network;

import com.taczbastion.item.BallisticPlateItem;
import com.taczbastion.item.FlagPatchItem;
import com.taczbastion.item.HelmetStorage;
import com.taczbastion.item.ModularArmorPieceItem;
import com.taczbastion.item.PlateCarrierItem;
import com.taczbastion.item.PlateCarrierStorage;
import com.taczbastion.menu.BaseHeldItemMenu;
import com.taczbastion.menu.ChestRigMenu;
import com.taczbastion.menu.HelmetMenu;
import com.taczbastion.menu.PlateCarrierMenu;
import com.taczbastion.registry.ModSounds;
import com.taczbastion.util.ArmorSlotHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * 改装终端服务端业务处理器（防弹衣改装 / 头盔改装），
 * 从 BastionNetwork 协议注册类中拆离，保持网络通道定义轻量清晰。
 */
public final class RefitPacketHandlers {
    private RefitPacketHandlers() {
    }

    public static void applyCarrierRefit(ServerPlayer player, PlateCarrierMenu menu, int category, int invSlot) {
        applyCarrierRefit(player, menu, category, invSlot, false);
    }

    public static void applyCarrierRefit(
            ServerPlayer player,
            PlateCarrierMenu menu,
            int category,
            int invSlot,
            boolean animated
    ) {
        ItemStack carrier = menu.getHeldStack();
        if (!(carrier.getItem() instanceof PlateCarrierItem pc)) {
            return;
        }
        if ((category == BastionNetwork.C2SRefitCarrierPacket.CAT_FRONT_PLATE
                || category == BastionNetwork.C2SRefitCarrierPacket.CAT_BACK_PLATE) && !pc.supportsPlates()) {
            return;
        }
        if ((category == BastionNetwork.C2SRefitCarrierPacket.CAT_SHOULDER_LEFT_MODULE
                || category == BastionNetwork.C2SRefitCarrierPacket.CAT_SHOULDER_RIGHT_MODULE
                || category == BastionNetwork.C2SRefitCarrierPacket.CAT_GROIN_MODULE) && !pc.supportsModules()) {
            return;
        }

        boolean isPlateCat = category == BastionNetwork.C2SRefitCarrierPacket.CAT_FRONT_PLATE
                || category == BastionNetwork.C2SRefitCarrierPacket.CAT_BACK_PLATE;
        ServerPlayer soundExclude = (animated && isPlateCat) ? player : null;

        Inventory inv = player.getInventory();
        ItemStack current = switch (category) {
            case BastionNetwork.C2SRefitCarrierPacket.CAT_FRONT_PLATE ->
                    PlateCarrierStorage.getPlate(carrier, PlateCarrierStorage.SLOT_FRONT);
            case BastionNetwork.C2SRefitCarrierPacket.CAT_BACK_PLATE ->
                    PlateCarrierStorage.getPlate(carrier, PlateCarrierStorage.SLOT_BACK);
            case BastionNetwork.C2SRefitCarrierPacket.CAT_SHOULDER_LEFT_MODULE ->
                    PlateCarrierStorage.getModule(carrier, PlateCarrierStorage.MODULE_SHOULDER_LEFT);
            case BastionNetwork.C2SRefitCarrierPacket.CAT_SHOULDER_RIGHT_MODULE ->
                    PlateCarrierStorage.getModule(carrier, PlateCarrierStorage.MODULE_SHOULDER_RIGHT);
            case BastionNetwork.C2SRefitCarrierPacket.CAT_GROIN_MODULE ->
                    PlateCarrierStorage.getModule(carrier, PlateCarrierStorage.MODULE_GROIN);
            case BastionNetwork.C2SRefitCarrierPacket.CAT_FLAG_PATCH ->
                    PlateCarrierStorage.getFlagPatch(carrier);
            default -> ItemStack.EMPTY;
        };

        if (invSlot < 0) {
            if (current.isEmpty()) {
                return;
            }
            setCarrierTargetStack(carrier, category, ItemStack.EMPTY);
            if (!inv.add(current)) {
                player.drop(current, false);
            }
            player.level().playSound(soundExclude, player.getX(), player.getY(), player.getZ(),
                    ModSounds.REFIT_REMOVE.get(), SoundSource.PLAYERS, 0.68f, 1.02f);
        } else {
            if (invSlot >= inv.getContainerSize()) {
                return;
            }
            ItemStack candidate = inv.getItem(invSlot);
            if (!isCarrierCompatible(pc, category, candidate)) {
                return;
            }
            ItemStack toInstall = candidate.copyWithCount(1);
            candidate.shrink(1);
            setCarrierTargetStack(carrier, category, toInstall);
            if (!current.isEmpty()) {
                if (candidate.isEmpty()) {
                    inv.setItem(invSlot, current);
                } else if (!inv.add(current)) {
                    player.drop(current, false);
                }
            }
            if (isPlateCat) {
                player.level().playSound(soundExclude, player.getX(), player.getY(), player.getZ(),
                        ModSounds.PLATE_PAT_LOCK.get(), SoundSource.PLAYERS, 0.74f, 1.02f);
            } else if (category == BastionNetwork.C2SRefitCarrierPacket.CAT_FLAG_PATCH) {
                player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                        ModSounds.PLATE_VELCRO_RIP.get(), SoundSource.PLAYERS, 0.54f, 1.18f);
            } else {
                player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                        ModSounds.REFIT_EQUIP.get(), SoundSource.PLAYERS, 0.72f, 1.00f);
            }
        }

        inv.setChanged();
        if (menu.getTarget() == BaseHeldItemMenu.ContainerTarget.EQUIPPED_CARRIER) {
            ArmorSlotHelper.saveEquippedCarrier(player, carrier);
        }
        menu.broadcastChanges();
        player.inventoryMenu.broadcastChanges();
        BastionNetwork.syncCarrierToClient(player, menu.containerId, menu.getTarget(), carrier);
    }

    private static boolean isCarrierCompatible(PlateCarrierItem pc, int category, ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        return switch (category) {
            case BastionNetwork.C2SRefitCarrierPacket.CAT_FRONT_PLATE,
                    BastionNetwork.C2SRefitCarrierPacket.CAT_BACK_PLATE ->
                    pc.supportsPlates() && stack.getItem() instanceof BallisticPlateItem;
            case BastionNetwork.C2SRefitCarrierPacket.CAT_SHOULDER_LEFT_MODULE,
                    BastionNetwork.C2SRefitCarrierPacket.CAT_SHOULDER_RIGHT_MODULE ->
                    pc.isCompatibleModule(stack)
                            && stack.getItem() instanceof ModularArmorPieceItem mod
                            && mod.getModuleType() == ModularArmorPieceItem.ModuleType.SHOULDER;
            case BastionNetwork.C2SRefitCarrierPacket.CAT_GROIN_MODULE ->
                    pc.isCompatibleModule(stack)
                            && stack.getItem() instanceof ModularArmorPieceItem mod
                            && mod.getModuleType() == ModularArmorPieceItem.ModuleType.GROIN;
            case BastionNetwork.C2SRefitCarrierPacket.CAT_FLAG_PATCH ->
                    stack.getItem() instanceof FlagPatchItem;
            default -> false;
        };
    }

    private static void setCarrierTargetStack(ItemStack carrier, int category, ItemStack value) {
        switch (category) {
            case BastionNetwork.C2SRefitCarrierPacket.CAT_FRONT_PLATE ->
                    PlateCarrierStorage.setPlate(carrier, PlateCarrierStorage.SLOT_FRONT, value);
            case BastionNetwork.C2SRefitCarrierPacket.CAT_BACK_PLATE ->
                    PlateCarrierStorage.setPlate(carrier, PlateCarrierStorage.SLOT_BACK, value);
            case BastionNetwork.C2SRefitCarrierPacket.CAT_SHOULDER_LEFT_MODULE ->
                    PlateCarrierStorage.setModule(carrier, PlateCarrierStorage.MODULE_SHOULDER_LEFT, value);
            case BastionNetwork.C2SRefitCarrierPacket.CAT_SHOULDER_RIGHT_MODULE ->
                    PlateCarrierStorage.setModule(carrier, PlateCarrierStorage.MODULE_SHOULDER_RIGHT, value);
            case BastionNetwork.C2SRefitCarrierPacket.CAT_GROIN_MODULE ->
                    PlateCarrierStorage.setModule(carrier, PlateCarrierStorage.MODULE_GROIN, value);
            case BastionNetwork.C2SRefitCarrierPacket.CAT_FLAG_PATCH ->
                    PlateCarrierStorage.setFlagPatch(carrier, value);
            default -> {
            }
        }
    }

    public static void applyHelmetRefit(ServerPlayer player, HelmetMenu menu, int targetSlot, int invSlot) {
        if (invSlot == -2) {
            boolean changed = false;
            for (int s = 0; s < HelmetStorage.TOTAL_SLOTS; s++) {
                ItemStack cur = menu.getSlot(s).getItem();
                if (!cur.isEmpty()) {
                    ItemStack copy = cur.copy();
                    menu.getSlot(s).set(ItemStack.EMPTY);
                    if (!player.getInventory().add(copy)) {
                        player.drop(copy, false);
                    }
                    changed = true;
                }
            }
            if (changed) {
                syncEquippedHelmet(player, menu);
                menu.broadcastChanges();
                player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                        ModSounds.REFIT_REMOVE.get(), SoundSource.PLAYERS, 0.64F, 1.04F);
            }
            return;
        }

        if (targetSlot < 0 || targetSlot >= HelmetStorage.TOTAL_SLOTS) {
            return;
        }
        if (invSlot < 0) {
            ItemStack cur = menu.getSlot(targetSlot).getItem();
            if (!cur.isEmpty()) {
                ItemStack copy = cur.copy();
                menu.getSlot(targetSlot).set(ItemStack.EMPTY);
                if (!player.getInventory().add(copy)) {
                    player.drop(copy, false);
                }
                syncEquippedHelmet(player, menu);
                menu.broadcastChanges();
                player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                        ModSounds.REFIT_REMOVE.get(), SoundSource.PLAYERS, 0.64F, 1.04F);
            }
            return;
        }

        Inventory inv = player.getInventory();
        if (invSlot >= inv.items.size()) {
            return;
        }
        ItemStack candidate = inv.items.get(invSlot);
        if (candidate.isEmpty() || !menu.canPlaceInHelmetSlot(targetSlot, candidate)) {
            return;
        }
        ItemStack toInsert = candidate.copyWithCount(1);
        ItemStack prev = menu.getSlot(targetSlot).getItem().copy();
        candidate.shrink(1);
        if (candidate.isEmpty()) {
            inv.items.set(invSlot, ItemStack.EMPTY);
        }
        menu.getSlot(targetSlot).set(toInsert);
        if (!prev.isEmpty()) {
            if (inv.items.get(invSlot).isEmpty()) {
                inv.items.set(invSlot, prev);
            } else if (!inv.add(prev)) {
                player.drop(prev, false);
            }
        }
        syncEquippedHelmet(player, menu);
        menu.broadcastChanges();
        if (targetSlot == HelmetStorage.SLOT_PATCH) {
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    ModSounds.PLATE_VELCRO_RIP.get(), SoundSource.PLAYERS, 0.50F, 1.22F);
        } else {
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    ModSounds.REFIT_EQUIP.get(), SoundSource.PLAYERS, 0.68F, 1.06F);
        }
    }

    private static void syncEquippedHelmet(ServerPlayer player, HelmetMenu menu) {
        ItemStack helmet = menu.getLiveHeldStack();
        if (helmet.isEmpty()) {
            return;
        }
        if (menu.getTarget() == BaseHeldItemMenu.ContainerTarget.EQUIPPED_HELMET) {
            ArmorSlotHelper.saveEquippedHelmet(player, helmet);
        }
        player.inventoryMenu.broadcastChanges();
        BastionNetwork.syncCarrierToClient(player, menu.containerId, menu.getTarget(), helmet);
    }

    public static void equipHeldHelmetFromMenu(ServerPlayer player, HelmetMenu menu) {
        menu.flushStorageIfDirty();
        BaseHeldItemMenu.ContainerTarget target = menu.getTarget();
        if (target != BaseHeldItemMenu.ContainerTarget.MAIN_HAND && target != BaseHeldItemMenu.ContainerTarget.OFF_HAND) {
            return;
        }
        InteractionHand hand = target == BaseHeldItemMenu.ContainerTarget.OFF_HAND
                ? InteractionHand.OFF_HAND
                : InteractionHand.MAIN_HAND;
        if (ArmorSlotHelper.tryEquipHeldHelmet(player, hand)) {
            player.closeContainer();
        }
    }

    public static void equipHeldCarrierFromMenu(ServerPlayer player, PlateCarrierMenu menu) {
        menu.flushStorageIfDirty();
        BaseHeldItemMenu.ContainerTarget target = menu.getTarget();
        if (target != BaseHeldItemMenu.ContainerTarget.MAIN_HAND && target != BaseHeldItemMenu.ContainerTarget.OFF_HAND) {
            return;
        }
        InteractionHand hand = target == BaseHeldItemMenu.ContainerTarget.OFF_HAND
                ? InteractionHand.OFF_HAND
                : InteractionHand.MAIN_HAND;
        if (ArmorSlotHelper.tryEquipHeldCarrier(player, hand)) {
            player.closeContainer();
        }
    }

    public static void equipHeldChestRigFromMenu(ServerPlayer player, ChestRigMenu menu) {
        menu.flushStorageIfDirty();
        BaseHeldItemMenu.ContainerTarget target = menu.getTarget();
        if (target != BaseHeldItemMenu.ContainerTarget.MAIN_HAND && target != BaseHeldItemMenu.ContainerTarget.OFF_HAND) {
            return;
        }
        InteractionHand hand = target == BaseHeldItemMenu.ContainerTarget.OFF_HAND
                ? InteractionHand.OFF_HAND
                : InteractionHand.MAIN_HAND;
        if (ArmorSlotHelper.tryEquipHeldChestRig(player, hand)) {
            player.closeContainer();
        }
    }

    public static void handleQuickTransferPouch(ServerPlayer player, byte group, int slotIndex, boolean isRemove) {
        if (!(player.containerMenu instanceof BaseHeldItemMenu heldMenu)) {
            return;
        }
        Inventory inv = player.getInventory();
        int startSlot = -1;
        int endSlot = -1;

        if (group == BastionNetwork.C2SQuickTransferPouchPacket.GROUP_CARRIER_POUCH
                && heldMenu instanceof PlateCarrierMenu pcm) {
            startSlot = 0;
            endSlot = pcm.getPouchSlots();
        } else if (group == BastionNetwork.C2SQuickTransferPouchPacket.GROUP_CARRIER_BACKPACK
                && heldMenu instanceof PlateCarrierMenu pcm) {
            startSlot = pcm.getPouchSlots();
            endSlot = pcm.getPouchSlots() + pcm.getBackpackSlots();
        } else if (group == BastionNetwork.C2SQuickTransferPouchPacket.GROUP_RIG_MAG
                && heldMenu instanceof ChestRigMenu crm) {
            startSlot = 0;
            endSlot = Math.min(crm.getSpec().magSlots(), crm.getPouchSlots());
        } else if (group == BastionNetwork.C2SQuickTransferPouchPacket.GROUP_RIG_UTILITY
                && heldMenu instanceof ChestRigMenu crm) {
            startSlot = Math.min(crm.getSpec().magSlots(), crm.getPouchSlots());
            endSlot = crm.getPouchSlots();
        } else if (group == BastionNetwork.C2SQuickTransferPouchPacket.GROUP_RIG_PATCH
                && heldMenu instanceof ChestRigMenu crm && crm.hasPatchSlot()) {
            int patchIdx = crm.getPatchSlotIndex();
            Slot patchSlot = crm.getSlot(patchIdx);
            if (isRemove) {
                ItemStack cur = patchSlot.getItem().copy();
                if (cur.isEmpty()) {
                    return;
                }
                patchSlot.set(ItemStack.EMPTY);
                if (!inv.add(cur)) {
                    player.drop(cur, false);
                }
                inv.setChanged();
                crm.broadcastChanges();
                player.inventoryMenu.broadcastChanges();
                player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                        ModSounds.PLATE_VELCRO_RIP.get(), SoundSource.PLAYERS, 0.52F, 1.15F);
            } else {
                if (slotIndex < 0 || slotIndex >= inv.items.size()) {
                    return;
                }
                ItemStack candidate = inv.items.get(slotIndex);
                if (candidate.isEmpty() || !(candidate.getItem() instanceof FlagPatchItem)) {
                    return;
                }
                ItemStack toInsert = candidate.copyWithCount(1);
                ItemStack prev = patchSlot.getItem().copy();
                candidate.shrink(1);
                if (candidate.isEmpty()) {
                    inv.items.set(slotIndex, ItemStack.EMPTY);
                }
                patchSlot.set(toInsert);
                if (!prev.isEmpty()) {
                    if (inv.items.get(slotIndex).isEmpty()) {
                        inv.items.set(slotIndex, prev);
                    } else if (!inv.add(prev)) {
                        player.drop(prev, false);
                    }
                }
                inv.setChanged();
                crm.broadcastChanges();
                player.inventoryMenu.broadcastChanges();
                player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                        ModSounds.PLATE_VELCRO_RIP.get(), SoundSource.PLAYERS, 0.52F, 1.22F);
            }
            return;
        }

        if (startSlot < 0 || endSlot <= startSlot) {
            return;
        }

        if (isRemove) {
            if (slotIndex < startSlot || slotIndex >= endSlot) {
                return;
            }
            Slot srcSlot = heldMenu.getSlot(slotIndex);
            ItemStack cur = srcSlot.getItem().copy();
            if (cur.isEmpty()) {
                return;
            }
            srcSlot.set(ItemStack.EMPTY);
            if (!inv.add(cur)) {
                player.drop(cur, false);
            }
            inv.setChanged();
            heldMenu.broadcastChanges();
            player.inventoryMenu.broadcastChanges();
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    ModSounds.REFIT_REMOVE.get(), SoundSource.PLAYERS, 0.58F, 1.08F);
            return;
        }

        if (slotIndex < 0 || slotIndex >= inv.items.size()) {
            return;
        }
        ItemStack candidate = inv.items.get(slotIndex);
        ItemStack liveHeld = heldMenu.getLiveHeldStack();
        if (candidate.isEmpty() || candidate == liveHeld || PlateCarrierStorage.isContainerItemBlocked(candidate)) {
            return;
        }

        int moved = 0;
        // 优先合并到同类未满格位
        for (int s = startSlot; s < endSlot && !candidate.isEmpty(); s++) {
            Slot dst = heldMenu.getSlot(s);
            ItemStack existing = dst.getItem();
            if (!existing.isEmpty() && dst.mayPlace(candidate) && ItemStack.isSameItemSameTags(existing, candidate)) {
                int maxStack = Math.min(dst.getMaxStackSize(candidate), existing.getMaxStackSize());
                int room = maxStack - existing.getCount();
                if (room > 0) {
                    int add = Math.min(room, candidate.getCount());
                    ItemStack merged = existing.copy();
                    merged.grow(add);
                    candidate.shrink(add);
                    dst.set(merged);
                    moved += add;
                    break;
                }
            }
        }
        // 未能合并时，填入首个兼容空袋位
        if (moved == 0) {
            for (int s = startSlot; s < endSlot; s++) {
                Slot dst = heldMenu.getSlot(s);
                if (!dst.hasItem() && dst.mayPlace(candidate)) {
                    int maxStack = Math.min(dst.getMaxStackSize(candidate), candidate.getMaxStackSize());
                    int add = Math.min(maxStack, candidate.getCount());
                    if (add > 0) {
                        dst.set(candidate.split(add));
                        moved += add;
                        break;
                    }
                }
            }
        }

        if (candidate.isEmpty()) {
            inv.items.set(slotIndex, ItemStack.EMPTY);
        }
        if (moved > 0) {
            inv.setChanged();
            heldMenu.broadcastChanges();
            player.inventoryMenu.broadcastChanges();
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    ModSounds.REFIT_EQUIP.get(), SoundSource.PLAYERS, 0.60F, 1.12F);
        }
    }
}
