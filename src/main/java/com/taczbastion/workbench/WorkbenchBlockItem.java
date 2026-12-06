package com.taczbastion.workbench;

import com.taczbastion.client.BastionClientExtensions;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.fml.DistExecutor;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;

/**
 * 战术工作台物品：绑定 Blockbench 3D 物品渲染器并展示功能说明提示。
 */
public class WorkbenchBlockItem extends BlockItem {
    private final WorkbenchStation station;

    public WorkbenchBlockItem(Block block, WorkbenchStation station) {
        super(block, new Item.Properties());
        this.station = station;
    }

    public WorkbenchStation getStation() {
        return station;
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> BastionClientExtensions.applyGeoItemRenderer(consumer));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        String key = (station == WorkbenchStation.ARMOR)
                ? "tooltip.tacz_bnb.armor_workbench.hint"
                : "tooltip.tacz_bnb.ordnance_workbench.hint";
        tooltip.add(Component.translatable(key).withStyle(ChatFormatting.GRAY));
    }
}
