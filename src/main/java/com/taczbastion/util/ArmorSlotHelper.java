package com.taczbastion.util;

import com.taczbastion.compat.CuriosCompat;
import com.taczbastion.entity.LinkedDummyTracker;
import com.taczbastion.item.ChestRigItem;
import com.taczbastion.item.PlateCarrierItem;
import com.taczbastion.item.TacticalHelmetItem;
import com.taczbastion.menu.BaseHeldItemMenu;
import com.taczbastion.registry.ModSounds;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * 统一护具槽位读取与互斥工具：
 * 同时兼容 Curios 饰品栏（tactical_helmet / plate_carrier / chest_rig）与原版装备栏（HEAD / CHEST），
 * 优先读取 Curios 槽位，其次回退到原版盔甲槽，并防止同一部位在两侧同时穿戴叠加。
 */
public final class ArmorSlotHelper {
    public static final String SLOT_HELMET = "tactical_helmet";
    public static final String SLOT_CARRIER = "plate_carrier";
    public static final String SLOT_CHEST_RIG = "chest_rig";

    private ArmorSlotHelper() {
    }

    public static ItemStack getEquippedHelmet(LivingEntity entity) {
        if (entity == null) {
            return ItemStack.EMPTY;
        }
        ItemStack curio = CuriosCompat.getCurioStack(entity, SLOT_HELMET, st -> st.getItem() instanceof TacticalHelmetItem);
        if (!curio.isEmpty()) {
            return curio;
        }
        ItemStack vanilla = entity.getItemBySlot(EquipmentSlot.HEAD);
        return vanilla.getItem() instanceof TacticalHelmetItem ? vanilla : ItemStack.EMPTY;
    }

    public static ItemStack getEquippedCarrier(LivingEntity entity) {
        if (entity == null) {
            return ItemStack.EMPTY;
        }
        ItemStack curio = CuriosCompat.getCurioStack(entity, SLOT_CARRIER, st -> st.getItem() instanceof PlateCarrierItem);
        if (!curio.isEmpty()) {
            return curio;
        }
        ItemStack vanilla = entity.getItemBySlot(EquipmentSlot.CHEST);
        return vanilla.getItem() instanceof PlateCarrierItem ? vanilla : ItemStack.EMPTY;
    }

    public static ItemStack getEquippedChestRig(LivingEntity entity) {
        if (entity == null) {
            return ItemStack.EMPTY;
        }
        ItemStack curio = CuriosCompat.getCurioStack(entity, SLOT_CHEST_RIG, st -> st.getItem() instanceof ChestRigItem);
        if (!curio.isEmpty()) {
            return curio;
        }
        ItemStack vanilla = entity.getItemBySlot(EquipmentSlot.CHEST);
        return vanilla.getItem() instanceof ChestRigItem ? vanilla : ItemStack.EMPTY;
    }

    public static void saveEquippedHelmet(LivingEntity entity, ItemStack updated) {
        if (entity == null) {
            return;
        }
        boolean saved = false;
        ItemStack curio = CuriosCompat.getCurioStack(entity, SLOT_HELMET, st -> st.getItem() instanceof TacticalHelmetItem);
        if (!curio.isEmpty() && CuriosCompat.setCurioStack(entity, SLOT_HELMET, updated)) {
            saved = true;
        } else if (entity.getItemBySlot(EquipmentSlot.HEAD).getItem() instanceof TacticalHelmetItem) {
            entity.setItemSlot(EquipmentSlot.HEAD, updated);
            saved = true;
        }
        if (saved) {
            notifyOpenMenu(entity, BaseHeldItemMenu.ContainerTarget.EQUIPPED_HELMET, updated);
        }
    }

    public static void saveEquippedCarrier(LivingEntity entity, ItemStack updated) {
        if (entity == null) {
            return;
        }
        boolean saved = false;
        ItemStack curio = CuriosCompat.getCurioStack(entity, SLOT_CARRIER, st -> st.getItem() instanceof PlateCarrierItem);
        if (!curio.isEmpty() && CuriosCompat.setCurioStack(entity, SLOT_CARRIER, updated)) {
            saved = true;
        } else if (entity.getItemBySlot(EquipmentSlot.CHEST).getItem() instanceof PlateCarrierItem) {
            entity.setItemSlot(EquipmentSlot.CHEST, updated);
            saved = true;
        }
        if (saved) {
            notifyOpenMenu(entity, BaseHeldItemMenu.ContainerTarget.EQUIPPED_CARRIER, updated);
        }
    }

    public static void saveEquippedChestRig(LivingEntity entity, ItemStack updated) {
        if (entity == null) {
            return;
        }
        boolean saved = false;
        ItemStack curio = CuriosCompat.getCurioStack(entity, SLOT_CHEST_RIG, st -> st.getItem() instanceof ChestRigItem);
        if (!curio.isEmpty() && CuriosCompat.setCurioStack(entity, SLOT_CHEST_RIG, updated)) {
            saved = true;
        } else if (entity.getItemBySlot(EquipmentSlot.CHEST).getItem() instanceof ChestRigItem) {
            entity.setItemSlot(EquipmentSlot.CHEST, updated);
            saved = true;
        }
        if (saved) {
            notifyOpenMenu(entity, BaseHeldItemMenu.ContainerTarget.EQUIPPED_CHEST_RIG, updated);
        }
    }

    private static void notifyOpenMenu(LivingEntity entity, BaseHeldItemMenu.ContainerTarget target, ItemStack updated) {
        if (entity instanceof Player player && player.containerMenu instanceof BaseHeldItemMenu menu) {
            menu.onExternalTargetUpdated(target, updated);
        }
    }

    public static boolean canEquipInVanillaSlot(LivingEntity entity, EquipmentSlot slot, ItemStack stack) {
        if (entity == null || stack.isEmpty()) {
            return false;
        }
        if (stack.getItem() instanceof TacticalHelmetItem && slot == EquipmentSlot.HEAD) {
            if (LinkedDummyTracker.isPlayerSlotBlockedByDummy(entity, SLOT_HELMET)) {
                if (entity instanceof Player p) LinkedDummyTracker.warnPlayerBlocked(p, SLOT_HELMET);
                return false;
            }
            return CuriosCompat.getCurioStack(entity, SLOT_HELMET, st -> st.getItem() instanceof TacticalHelmetItem).isEmpty();
        }
        if (stack.getItem() instanceof PlateCarrierItem && slot == EquipmentSlot.CHEST) {
            if (LinkedDummyTracker.isPlayerSlotBlockedByDummy(entity, SLOT_CARRIER)) {
                if (entity instanceof Player p) LinkedDummyTracker.warnPlayerBlocked(p, SLOT_CARRIER);
                return false;
            }
            return CuriosCompat.getCurioStack(entity, SLOT_CARRIER, st -> st.getItem() instanceof PlateCarrierItem).isEmpty();
        }
        if (stack.getItem() instanceof ChestRigItem && slot == EquipmentSlot.CHEST) {
            if (LinkedDummyTracker.isPlayerSlotBlockedByDummy(entity, SLOT_CHEST_RIG)) {
                if (entity instanceof Player p) LinkedDummyTracker.warnPlayerBlocked(p, SLOT_CHEST_RIG);
                return false;
            }
            return CuriosCompat.getCurioStack(entity, SLOT_CHEST_RIG, st -> st.getItem() instanceof ChestRigItem).isEmpty();
        }
        return false;
    }

    public static boolean canEquipInCurioSlot(LivingEntity entity, String slotId, ItemStack stack) {
        if (entity == null || stack.isEmpty()) {
            return true;
        }
        if (SLOT_HELMET.equals(slotId) && stack.getItem() instanceof TacticalHelmetItem) {
            if (LinkedDummyTracker.isPlayerSlotBlockedByDummy(entity, SLOT_HELMET)) {
                if (entity instanceof Player p) LinkedDummyTracker.warnPlayerBlocked(p, SLOT_HELMET);
                return false;
            }
            return !(entity.getItemBySlot(EquipmentSlot.HEAD).getItem() instanceof TacticalHelmetItem);
        }
        if (SLOT_CARRIER.equals(slotId) && stack.getItem() instanceof PlateCarrierItem) {
            if (LinkedDummyTracker.isPlayerSlotBlockedByDummy(entity, SLOT_CARRIER)) {
                if (entity instanceof Player p) LinkedDummyTracker.warnPlayerBlocked(p, SLOT_CARRIER);
                return false;
            }
            return !(entity.getItemBySlot(EquipmentSlot.CHEST).getItem() instanceof PlateCarrierItem);
        }
        if (SLOT_CHEST_RIG.equals(slotId) && stack.getItem() instanceof ChestRigItem) {
            if (LinkedDummyTracker.isPlayerSlotBlockedByDummy(entity, SLOT_CHEST_RIG)) {
                if (entity instanceof Player p) LinkedDummyTracker.warnPlayerBlocked(p, SLOT_CHEST_RIG);
                return false;
            }
            return !(entity.getItemBySlot(EquipmentSlot.CHEST).getItem() instanceof ChestRigItem);
        }
        return true;
    }

    public static boolean tryEquipHeldHelmet(ServerPlayer player, InteractionHand hand) {
        if (player == null) {
            return false;
        }
        ItemStack held = player.getItemInHand(hand);
        if (held.isEmpty() || !(held.getItem() instanceof TacticalHelmetItem)) {
            return false;
        }
        if (LinkedDummyTracker.isPlayerSlotBlockedByDummy(player, SLOT_HELMET)) {
            LinkedDummyTracker.warnPlayerBlocked(player, SLOT_HELMET);
            return false;
        }
        ItemStack toEquip = held.copyWithCount(1);
        boolean wornInVanilla = player.getItemBySlot(EquipmentSlot.HEAD).getItem() instanceof TacticalHelmetItem;
        if (CuriosCompat.isLoaded() && !wornInVanilla) {
            ItemStack prevCurio = CuriosCompat.getCurioStack(player, SLOT_HELMET, s -> !s.isEmpty()).copy();
            if (CuriosCompat.setCurioStack(player, SLOT_HELMET, toEquip)) {
                finishHandGearSwap(player, hand, held, prevCurio);
                return true;
            }
        }
        ItemStack prevHead = player.getItemBySlot(EquipmentSlot.HEAD).copy();
        player.setItemSlot(EquipmentSlot.HEAD, toEquip);
        finishHandGearSwap(player, hand, held, prevHead);
        return true;
    }

    public static boolean tryEquipHeldCarrier(ServerPlayer player, InteractionHand hand) {
        if (player == null) {
            return false;
        }
        ItemStack held = player.getItemInHand(hand);
        if (held.isEmpty() || !(held.getItem() instanceof PlateCarrierItem)) {
            return false;
        }
        if (LinkedDummyTracker.isPlayerSlotBlockedByDummy(player, SLOT_CARRIER)) {
            LinkedDummyTracker.warnPlayerBlocked(player, SLOT_CARRIER);
            return false;
        }
        ItemStack toEquip = held.copyWithCount(1);
        boolean wornInVanilla = player.getItemBySlot(EquipmentSlot.CHEST).getItem() instanceof PlateCarrierItem;
        if (CuriosCompat.isLoaded() && !wornInVanilla) {
            ItemStack prevCurio = CuriosCompat.getCurioStack(player, SLOT_CARRIER, s -> !s.isEmpty()).copy();
            if (CuriosCompat.setCurioStack(player, SLOT_CARRIER, toEquip)) {
                finishHandGearSwap(player, hand, held, prevCurio);
                return true;
            }
        }
        ItemStack prevChest = player.getItemBySlot(EquipmentSlot.CHEST).copy();
        player.setItemSlot(EquipmentSlot.CHEST, toEquip);
        finishHandGearSwap(player, hand, held, prevChest);
        return true;
    }

    public static boolean tryEquipHeldChestRig(ServerPlayer player, InteractionHand hand) {
        if (player == null) {
            return false;
        }
        ItemStack held = player.getItemInHand(hand);
        if (held.isEmpty() || !(held.getItem() instanceof ChestRigItem)) {
            return false;
        }
        if (LinkedDummyTracker.isPlayerSlotBlockedByDummy(player, SLOT_CHEST_RIG)) {
            LinkedDummyTracker.warnPlayerBlocked(player, SLOT_CHEST_RIG);
            return false;
        }
        ItemStack toEquip = held.copyWithCount(1);
        boolean wornInVanilla = player.getItemBySlot(EquipmentSlot.CHEST).getItem() instanceof ChestRigItem;
        if (CuriosCompat.isLoaded() && !wornInVanilla) {
            ItemStack prevCurio = CuriosCompat.getCurioStack(player, SLOT_CHEST_RIG, s -> !s.isEmpty()).copy();
            if (CuriosCompat.setCurioStack(player, SLOT_CHEST_RIG, toEquip)) {
                finishHandGearSwap(player, hand, held, prevCurio);
                return true;
            }
        }
        ItemStack prevChest = player.getItemBySlot(EquipmentSlot.CHEST).copy();
        player.setItemSlot(EquipmentSlot.CHEST, toEquip);
        finishHandGearSwap(player, hand, held, prevChest);
        return true;
    }

    private static void finishHandGearSwap(ServerPlayer player, InteractionHand hand, ItemStack held, ItemStack prev) {
        if (held.getCount() <= 1) {
            player.setItemInHand(hand, prev);
        } else {
            held.shrink(1);
            if (!prev.isEmpty() && !player.getInventory().add(prev)) {
                player.drop(prev, false);
            }
        }
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                ModSounds.REFIT_EQUIP.get(), SoundSource.PLAYERS, 0.76F, 1.04F);
        player.inventoryMenu.broadcastChanges();
    }
}
