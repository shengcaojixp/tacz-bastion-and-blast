package com.taczbastion.blast;

import com.taczbastion.client.BastionClientExtensions;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * 军用投掷物补给箱物品：
 * - 单格不可堆叠且禁止装入其他潜影盒/收纳袋（如潜影盒规则），可随身携带或放置使用；
 * - 悬停提示沿用原版潜影盒风格，仅在非空时列出前 5 种手雷数量。
 */
public class OrdnanceCrateBlockItem extends BlockItem {
    public OrdnanceCrateBlockItem(Block block) {
        super(block, new Item.Properties().stacksTo(1));
    }

    @Override
    public boolean canFitInsideContainerItems() {
        return false;
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> BastionClientExtensions.applyGeoItemRenderer(consumer));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);

        CompoundTag beTag = BlockItem.getBlockEntityData(stack);
        if (beTag == null || !beTag.contains(OrdnanceCrateBlockEntity.TAG_SLOTS, Tag.TAG_LIST)) {
            return;
        }
        ListTag list = beTag.getList(OrdnanceCrateBlockEntity.TAG_SLOTS, Tag.TAG_COMPOUND);
        if (list.isEmpty()) {
            return;
        }

        Map<String, StockEntry> aggregated = new LinkedHashMap<>();
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            ItemStack proto = ItemStack.of(entry.getCompound("Item"));
            int count = Math.max(0, entry.getInt("Count"));
            if (!OrdnanceCrateBlockEntity.isValidOrdnance(proto) || count <= 0) {
                continue;
            }
            String name = proto.getHoverName().getString();
            StockEntry cur = aggregated.get(name);
            if (cur == null) {
                aggregated.put(name, new StockEntry(name, count));
            } else {
                cur.count += count;
            }
        }

        if (aggregated.isEmpty()) {
            return;
        }

        int shown = 0;
        for (StockEntry entry : aggregated.values()) {
            if (shown >= 5) {
                tooltip.add(Component.translatable("container.shulkerBox.more", aggregated.size() - 5)
                        .withStyle(ChatFormatting.ITALIC, ChatFormatting.GRAY));
                break;
            }
            tooltip.add(Component.literal(entry.name + " x" + entry.count)
                    .withStyle(ChatFormatting.GRAY));
            shown++;
        }
    }

    private static final class StockEntry {
        final String name;
        int count;

        StockEntry(String name, int count) {
            this.name = name;
            this.count = count;
        }
    }
}
