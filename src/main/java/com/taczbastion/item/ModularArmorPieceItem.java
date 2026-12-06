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
 * 6B45 可拆卸战术护甲组件（凯夫拉防破片护肩套件 / 下腹防破片护裆组件），
 * 可在战术改装界面中自由装配至 6B45 防弹衣，装配齐整后升级为 6B45-1 全防护构型。
 */
public class ModularArmorPieceItem extends Item {
    public enum ModuleType {
        SHOULDER("tooltip.tacz_bnb.module.shoulder"),
        GROIN("tooltip.tacz_bnb.module.groin");

        private final String descKey;

        ModuleType(String descKey) {
            this.descKey = descKey;
        }
    }

    private final ModuleType moduleType;
    private final String moduleSeries;

    public ModularArmorPieceItem(ModuleType moduleType, String moduleSeries) {
        super(new Properties().stacksTo(1));
        this.moduleType = moduleType;
        this.moduleSeries = moduleSeries;
    }

    public ModuleType getModuleType() {
        return moduleType;
    }

    public String getModuleSeries() {
        return moduleSeries;
    }

    /**
     * 获取防弹外挂所属的统一 T1~T4 装备档位（IBA 轻型护肩/护裆为 T2，其余重甲组件均随宿主重甲归入 T4）。
     */
    public HelmetModuleSpec.GearTier getGearTier() {
        if (moduleSeries != null && moduleSeries.contains("iba")) {
            return HelmetModuleSpec.GearTier.TIER_2;
        }
        return HelmetModuleSpec.GearTier.TIER_4;
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> BastionClientExtensions.applyGeoItemRenderer(consumer));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        HelmetModuleSpec.GearTier tier = getGearTier();
        tooltip.add(Component.translatable(tier.translationKey()).withStyle(tier.color(), ChatFormatting.BOLD));
        String seriesKey = (moduleSeries != null && !moduleSeries.isEmpty()) ? moduleSeries : "ru_6b45";
        String typeSuffix = (moduleType == ModuleType.SHOULDER) ? "shoulder" : "groin";
        tooltip.add(Component.translatable("tooltip.tacz_bnb.module." + seriesKey + "." + typeSuffix)
                .withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("tooltip.tacz_bnb.module." + seriesKey + ".hint")
                .withStyle(ChatFormatting.GRAY));
    }
}
