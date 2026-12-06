package com.taczbastion.armor;

import com.taczbastion.client.ClientVisibilityCache;
import com.taczbastion.compat.CuriosCompat;
import com.taczbastion.item.ChestRigItem;
import com.taczbastion.item.PlateCarrierItem;
import com.taczbastion.item.TacticalHelmetItem;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * 玩家战术护甲外观显隐状态管理：
 * - 玩家可通过饰品栏按钮自由切换“显示本模组外观（并覆盖隐藏其他护甲）”或“隐藏本模组外观（恢复原版/其他护甲显示）”。
 */
public final class ArmorVisibilityState {
    public static final String NBT_KEY = "TaczBastionShowGear";
    private static final String[] GEAR_SLOTS = {"tactical_helmet", "plate_carrier", "chest_rig"};

    private ArmorVisibilityState() {
    }

    /**
     * 读取玩家是否开启了“显示本模组战术装备外观”（默认开启）
     */
    public static boolean isTacticalDisplayEnabled(Player player) {
        if (player.level().isClientSide) {
            return ClientVisibilityCache.isVisible(player.getId());
        }
        CompoundTag persisted = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        return !persisted.contains(NBT_KEY, Tag.TAG_BYTE) || persisted.getBoolean(NBT_KEY);
    }

    /**
     * 服务端写入玩家显隐开关状态，保证死亡重生和重新进档后依然保留选择
     */
    public static void setServerDisplayEnabled(ServerPlayer player, boolean enabled) {
        CompoundTag root = player.getPersistentData();
        CompoundTag persisted = root.getCompound(Player.PERSISTED_NBT_TAG);
        persisted.putBoolean(NBT_KEY, enabled);
        root.put(Player.PERSISTED_NBT_TAG, persisted);
    }

    /**
     * 判断玩家当前是否在 Curios 槽位或原版装备栏中穿戴了至少一件可见的本模组战术装备
     */
    public static boolean hasAnyVisibleBastionGear(Player player) {
        if (CuriosCompat.hasAnyVisibleCurioGear(player)) {
            return true;
        }
        Item headItem = player.getItemBySlot(EquipmentSlot.HEAD).getItem();
        if (headItem instanceof TacticalHelmetItem) {
            return true;
        }
        Item chestItem = player.getItemBySlot(EquipmentSlot.CHEST).getItem();
        return chestItem instanceof PlateCarrierItem || chestItem instanceof ChestRigItem;
    }

    /**
     * 判断该玩家当前是否应该隐藏身上的原版/其他模组护甲（开关开启且已装备至少一件可见战术装备）
     */
    public static boolean shouldHideOtherArmor(Player player) {
        return isTacticalDisplayEnabled(player) && hasAnyVisibleBastionGear(player);
    }
}
