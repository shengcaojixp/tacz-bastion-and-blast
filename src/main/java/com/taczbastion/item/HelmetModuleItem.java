package com.taczbastion.item;

import com.taczbastion.client.BastionClientExtensions;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.fml.DistExecutor;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;

/**
 * 模块化战术头盔外挂配件物品：
 * 可在头盔改装界面自由装配到前额 NVG、左侧导轨、通讯耳机、顶部/后脑或重型面罩槽位。
 */
public class HelmetModuleItem extends Item {
    public enum SlotType {
        NVG("nvg"),
        LEFT_RAIL("left_rail"),
        HEADSET("headset"),
        TOP_STROBE("top_strobe"),
        COUNTERWEIGHT("counterweight"),
        VISOR("visor");

        private final String key;

        SlotType(String key) {
            this.key = key;
        }

        public String getKey() {
            return key;
        }
    }

    private final SlotType slotType;
    private final String modelKey;
    private final double bonusArmor;
    private final float bonusHeadshotReduction;

    public HelmetModuleItem(SlotType slotType, String modelKey) {
        this(slotType, modelKey, 0.0, 0.0f);
    }

    public HelmetModuleItem(SlotType slotType, String modelKey, double bonusArmor, float bonusHeadshotReduction) {
        super(new Properties().stacksTo(1));
        this.slotType = slotType;
        this.modelKey = modelKey;
        this.bonusArmor = bonusArmor;
        this.bonusHeadshotReduction = bonusHeadshotReduction;
    }

    public SlotType getSlotType() {
        return slotType;
    }

    public String getModelKey() {
        return modelKey;
    }

    public double getBonusArmor() {
        return bonusArmor;
    }

    public float getBonusHeadshotReduction() {
        return bonusHeadshotReduction;
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> BastionClientExtensions.applyGeoItemRenderer(consumer));
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return HelmetStorage.hasBattery(stack) && HelmetStorage.getBattery(stack) < HelmetStorage.getBatteryMax(stack);
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        int max = HelmetStorage.getBatteryMax(stack);
        if (max <= 0) {
            return 0;
        }
        return Math.round(13.0F * HelmetStorage.getBattery(stack) / (float) max);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        int pct = HelmetStorage.getBatteryPercent(stack);
        if (pct > 50) {
            return 0x22D3EE;
        }
        if (pct > 20) {
            return 0xF59E0B;
        }
        return 0xEF4444;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        HelmetModuleSpec spec = HelmetModuleSpec.of(modelKey);
        if (spec != null) {
            HelmetModuleSpec.GearTier tier = spec.tier();
            tooltip.add(Component.translatable(tier.translationKey()).withStyle(tier.color(), ChatFormatting.BOLD));
        }
        tooltip.add(Component.translatable("tooltip.tacz_bnb.helmet_module.slot." + slotType.getKey())
                .withStyle(ChatFormatting.AQUA));
        if (spec != null && spec.getHelmetCompatTooltipKey() != null) {
            tooltip.add(Component.translatable(spec.getHelmetCompatTooltipKey()).withStyle(ChatFormatting.GOLD));
        }
        String specKey = "tooltip.tacz_bnb.helmet_module.spec." + modelKey;
        tooltip.add(Component.translatable(specKey).withStyle(ChatFormatting.GRAY));
        if (HelmetStorage.hasBattery(stack)) {
            int pct = HelmetStorage.getBatteryPercent(stack);
            ChatFormatting col = pct > 50 ? ChatFormatting.AQUA : (pct > 20 ? ChatFormatting.YELLOW : ChatFormatting.RED);
            tooltip.add(Component.translatable("tooltip.tacz_bnb.helmet_module.battery", pct)
                    .withStyle(col));
        }
        if (bonusArmor > 0.0) {
            tooltip.add(Component.translatable("tooltip.tacz_bnb.helmet_module.armor",
                    String.format("+%.1f", bonusArmor)).withStyle(ChatFormatting.GREEN));
        }
        if (bonusHeadshotReduction > 0.0f) {
            tooltip.add(Component.translatable("tooltip.tacz_bnb.helmet_module.headshot",
                    Math.round(bonusHeadshotReduction * 100.0f)).withStyle(ChatFormatting.GREEN));
        }
        tooltip.add(Component.translatable("tooltip.tacz_bnb.helmet_module.hint")
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
