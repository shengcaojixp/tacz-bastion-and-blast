package com.taczbastion.blast;

import com.taczbastion.client.BastionClientExtensions;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShovelItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.fml.DistExecutor;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;

/**
 * 军用工兵铲（US M1967 三折铲 / RU MPL-50 木柄直铲 / CN WJQ-308 多功能铲）：
 * - 具备标准铁级挖掘与防身近战能力；
 * - 准星对准可掩埋的压发雷、抛射跳雷或地面遥控 C4 长按右键即可挖土掩埋隐蔽（或将已埋地雷安全起土露出）。
 */
public class EntrenchingShovelItem extends ShovelItem {
    public enum Style {
        US_M1967("tool_etool_us_m1967", OrdnanceSpec.Faction.US, 18, 2.5F, -2.5F, 360),
        RU_MPL50("tool_etool_ru_mpl50", OrdnanceSpec.Faction.RU, 18, 3.5F, -2.6F, 420),
        CN_WJQ308("tool_etool_cn_wjq308", OrdnanceSpec.Faction.CN, 15, 3.0F, -2.5F, 400);

        private final String modelKey;
        private final OrdnanceSpec.Faction faction;
        private final int buryTicks;
        private final float attackDamageBonus;
        private final float attackSpeed;
        private final int durability;

        Style(
                String modelKey,
                OrdnanceSpec.Faction faction,
                int buryTicks,
                float attackDamageBonus,
                float attackSpeed,
                int durability
        ) {
            this.modelKey = modelKey;
            this.faction = faction;
            this.buryTicks = buryTicks;
            this.attackDamageBonus = attackDamageBonus;
            this.attackSpeed = attackSpeed;
            this.durability = durability;
        }

        public String modelKey() {
            return modelKey;
        }

        public OrdnanceSpec.Faction faction() {
            return faction;
        }

        public int buryTicks() {
            return buryTicks;
        }

        public float attackDamageBonus() {
            return attackDamageBonus;
        }

        public float attackSpeed() {
            return attackSpeed;
        }

        public int durability() {
            return durability;
        }
    }

    private final Style style;

    public EntrenchingShovelItem(Style style) {
        super(Tiers.IRON, style.attackDamageBonus(), style.attackSpeed(),
                new Item.Properties().stacksTo(1).durability(style.durability()));
        this.style = style;
    }

    public Style getStyle() {
        return style;
    }

    public String getModelKey() {
        return style.modelKey();
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> BastionClientExtensions.applyGeoItemRenderer(consumer));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable(
                "tooltip.tacz_bnb.etool.stats",
                Component.translatable(this.style.faction().translationKey()),
                String.format("%.2f", this.style.buryTicks() / 20.0F)
        ).withStyle(ChatFormatting.YELLOW));
        tooltip.add(Component.translatable("tooltip.tacz_bnb.etool.hint")
                .withStyle(ChatFormatting.DARK_GRAY));
        super.appendHoverText(stack, level, tooltip, flag);
    }
}
