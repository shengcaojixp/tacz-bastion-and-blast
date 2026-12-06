package com.taczbastion.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 胸前魔术贴国旗/士气章物品：可装备在任意防弹衣的胸前魔术贴槽位（chest_flag_patch）上实时显示。
 */
public class FlagPatchItem extends Item {
    private final String flagKey;

    public FlagPatchItem(String flagKey) {
        super(new Properties().stacksTo(1));
        this.flagKey = flagKey;
    }

    public String getFlagKey() {
        return flagKey;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.tacz_bnb.flag_patch.desc").withStyle(ChatFormatting.GRAY));
    }
}
