package com.taczbastion.blast;

import com.taczbastion.TaczBastionMod;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 全 48 款战术投掷物物品注册表（美系 16 + 俄系 16 + 中系 16）。
 */
public final class BlastItems {
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, TaczBastionMod.MODID);

    public static final RegistryObject<Item> ORDNANCE_CRATE_IRON = ITEMS.register(
            "ordnance_crate_iron",
            () -> new OrdnanceCrateBlockItem(BlastBlocks.ORDNANCE_CRATE_IRON.get())
    );
    public static final RegistryObject<Item> ORDNANCE_CRATE_DIAMOND = ITEMS.register(
            "ordnance_crate_diamond",
            () -> new OrdnanceCrateBlockItem(BlastBlocks.ORDNANCE_CRATE_DIAMOND.get())
    );

    public static final RegistryObject<Item> TOOL_DETONATOR_M57 = ITEMS.register(
            "tool_detonator_m57",
            () -> new DetonatorItem(DetonatorItem.Style.M57_CLACKER)
    );
    public static final RegistryObject<Item> TOOL_DETONATOR_RU_PM4 = ITEMS.register(
            "tool_detonator_ru_pm4",
            () -> new DetonatorItem(DetonatorItem.Style.PM4_ELECTRO)
    );
    public static final RegistryObject<Item> TOOL_TRIPWIRE_KIT = ITEMS.register(
            "tool_tripwire_kit",
            TripwireKitItem::new
    );
    public static final RegistryObject<Item> TOOL_DEFUSE_PLIERS = ITEMS.register(
            "tool_defuse_pliers",
            DefusePliersItem::new
    );
    public static final RegistryObject<Item> TOOL_ETOOL_US_M1967 = ITEMS.register(
            "tool_etool_us_m1967",
            () -> new EntrenchingShovelItem(EntrenchingShovelItem.Style.US_M1967)
    );
    public static final RegistryObject<Item> TOOL_ETOOL_RU_MPL50 = ITEMS.register(
            "tool_etool_ru_mpl50",
            () -> new EntrenchingShovelItem(EntrenchingShovelItem.Style.RU_MPL50)
    );
    public static final RegistryObject<Item> TOOL_ETOOL_CN_WJQ308 = ITEMS.register(
            "tool_etool_cn_wjq308",
            () -> new EntrenchingShovelItem(EntrenchingShovelItem.Style.CN_WJQ308)
    );

    public static final Map<String, RegistryObject<Item>> BY_ID;
    public static final List<RegistryObject<Item>> ALL_IN_ORDER;
    public static final Map<String, RegistryObject<Item>> ORDNANCE_BY_ID;
    public static final List<RegistryObject<Item>> ALL_ORDNANCE_IN_ORDER;

    static {
        Map<String, RegistryObject<Item>> byId = new LinkedHashMap<>(GrenadeSpec.all().size());
        List<RegistryObject<Item>> ordered = new ArrayList<>(GrenadeSpec.all().size());
        for (GrenadeSpec spec : GrenadeSpec.all()) {
            RegistryObject<Item> reg = ITEMS.register(spec.id(), () -> new GrenadeItem(spec));
            byId.put(spec.id(), reg);
            ordered.add(reg);
        }
        BY_ID = Collections.unmodifiableMap(byId);
        ALL_IN_ORDER = Collections.unmodifiableList(ordered);

        Map<String, RegistryObject<Item>> ordById = new LinkedHashMap<>(OrdnanceSpec.all().size());
        List<RegistryObject<Item>> ordOrdered = new ArrayList<>(OrdnanceSpec.all().size());
        for (OrdnanceSpec spec : OrdnanceSpec.all()) {
            RegistryObject<Item> reg = ITEMS.register(spec.id(), () -> new OrdnanceItem(spec));
            ordById.put(spec.id(), reg);
            ordOrdered.add(reg);
        }
        ORDNANCE_BY_ID = Collections.unmodifiableMap(ordById);
        ALL_ORDNANCE_IN_ORDER = Collections.unmodifiableList(ordOrdered);
    }

    private BlastItems() {
    }

    public static void register(IEventBus modEventBus) {
        ITEMS.register(modEventBus);
    }

    @Nullable
    public static Item getItem(@Nullable String id) {
        if (id == null || id.isEmpty()) {
            return null;
        }
        RegistryObject<Item> reg = BY_ID.get(id.toLowerCase(Locale.ROOT));
        return reg != null && reg.isPresent() ? reg.get() : null;
    }

    public static ItemStack createStack(@Nullable String id) {
        Item item = getItem(id);
        return item != null ? new ItemStack(item) : ItemStack.EMPTY;
    }

    @Nullable
    public static Item getOrdnanceItem(@Nullable String id) {
        if (id == null || id.isEmpty()) {
            return null;
        }
        RegistryObject<Item> reg = ORDNANCE_BY_ID.get(id.toLowerCase(Locale.ROOT));
        return reg != null && reg.isPresent() ? reg.get() : null;
    }

    public static ItemStack createOrdnanceStack(@Nullable String id) {
        Item item = getOrdnanceItem(id);
        return item != null ? new ItemStack(item) : ItemStack.EMPTY;
    }
}
