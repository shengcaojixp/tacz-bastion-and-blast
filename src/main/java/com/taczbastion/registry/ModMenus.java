package com.taczbastion.registry;

import com.taczbastion.TaczBastionMod;
import com.taczbastion.menu.ChestRigMenu;
import com.taczbastion.menu.HelmetMenu;
import com.taczbastion.menu.OrdnanceCrateMenu;
import com.taczbastion.menu.PlateCarrierMenu;
import com.taczbastion.workbench.TacticalWorkbenchMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * Menu type registry for TACZ: Bastion & Ordnance.
 */
public final class ModMenus {
    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(ForgeRegistries.MENU_TYPES, TaczBastionMod.MODID);

    public static final RegistryObject<MenuType<PlateCarrierMenu>> PLATE_CARRIER =
            MENUS.register("plate_carrier", () -> IForgeMenuType.create(PlateCarrierMenu::new));

    public static final RegistryObject<MenuType<ChestRigMenu>> CHEST_RIG =
            MENUS.register("chest_rig", () -> IForgeMenuType.create(ChestRigMenu::new));

    public static final RegistryObject<MenuType<HelmetMenu>> HELMET =
            MENUS.register("helmet", () -> IForgeMenuType.create(HelmetMenu::new));

    public static final RegistryObject<MenuType<OrdnanceCrateMenu>> ORDNANCE_CRATE =
            MENUS.register("ordnance_crate", () -> IForgeMenuType.create(OrdnanceCrateMenu::new));

    public static final RegistryObject<MenuType<TacticalWorkbenchMenu>> WORKBENCH =
            MENUS.register("workbench", () -> IForgeMenuType.create(TacticalWorkbenchMenu::new));

    private ModMenus() {
    }

    public static void register(IEventBus modEventBus) {
        MENUS.register(modEventBus);
    }
}
