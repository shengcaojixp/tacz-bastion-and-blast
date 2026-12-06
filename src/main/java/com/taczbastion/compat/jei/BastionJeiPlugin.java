package com.taczbastion.compat.jei;

import com.taczbastion.TaczBastionMod;
import com.taczbastion.client.screen.ChestRigScreen;
import com.taczbastion.client.screen.HelmetScreen;
import com.taczbastion.client.screen.PlateCarrierScreen;
import com.taczbastion.client.screen.TacticalWorkbenchScreen;
import com.taczbastion.registry.ModItems;
import com.taczbastion.registry.ModRecipes;
import com.taczbastion.workbench.TacticalWorkbenchRecipe;
import com.taczbastion.workbench.WorkbenchStation;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.handlers.IGuiClickableArea;
import mezz.jei.api.gui.handlers.IGuiContainerHandler;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

/**
 * 可选 JEI 兼容插件：向 JEI 暴露护具装配台与军械爆破工作台的全部数据驱动配方，
 * 并在实景全息工作台模式下自动避让右侧悬浮面板区域。
 */
@JeiPlugin
public final class BastionJeiPlugin implements IModPlugin {
    private static final ResourceLocation PLUGIN_UID =
            ResourceLocation.fromNamespaceAndPath(TaczBastionMod.MODID, "jei_plugin");

    public static final RecipeType<TacticalWorkbenchRecipe> ARMOR_WORKBENCH =
            RecipeType.create(TaczBastionMod.MODID, "armor_workbench", TacticalWorkbenchRecipe.class);

    public static final RecipeType<TacticalWorkbenchRecipe> ORDNANCE_WORKBENCH =
            RecipeType.create(TaczBastionMod.MODID, "ordnance_workbench", TacticalWorkbenchRecipe.class);

    private static final Comparator<TacticalWorkbenchRecipe> RECIPE_ORDER = Comparator
            .comparingInt(TacticalWorkbenchRecipe::tier)
            .thenComparingInt(TacticalWorkbenchRecipe::sortOrder)
            .thenComparing(r -> r.getId().toString());

    @Override
    public ResourceLocation getPluginUid() {
        return PLUGIN_UID;
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        IGuiHelper guiHelper = registration.getJeiHelpers().getGuiHelper();
        registration.addRecipeCategories(
                new WorkbenchJeiCategory(guiHelper, ARMOR_WORKBENCH, WorkbenchStation.ARMOR, ModItems.ARMOR_WORKBENCH.get()),
                new WorkbenchJeiCategory(guiHelper, ORDNANCE_WORKBENCH, WorkbenchStation.ORDNANCE, ModItems.ORDNANCE_WORKBENCH.get())
        );
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        List<TacticalWorkbenchRecipe> all = level.getRecipeManager()
                .getAllRecipesFor(ModRecipes.WORKBENCH_CRAFTING_TYPE.get());
        List<TacticalWorkbenchRecipe> armorRecipes = new ArrayList<>();
        List<TacticalWorkbenchRecipe> ordnanceRecipes = new ArrayList<>();
        for (TacticalWorkbenchRecipe recipe : all) {
            if (recipe.station() == WorkbenchStation.ORDNANCE) {
                ordnanceRecipes.add(recipe);
            } else {
                armorRecipes.add(recipe);
            }
        }
        armorRecipes.sort(RECIPE_ORDER);
        ordnanceRecipes.sort(RECIPE_ORDER);
        registration.addRecipes(ARMOR_WORKBENCH, armorRecipes);
        registration.addRecipes(ORDNANCE_WORKBENCH, ordnanceRecipes);
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        registration.addRecipeCatalyst(new ItemStack(ModItems.ARMOR_WORKBENCH.get()), ARMOR_WORKBENCH);
        registration.addRecipeCatalyst(new ItemStack(ModItems.ORDNANCE_WORKBENCH.get()), ORDNANCE_WORKBENCH);
    }

    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        registration.addGuiContainerHandler(TacticalWorkbenchScreen.class, new IGuiContainerHandler<>() {
            @Override
            public List<Rect2i> getGuiExtraAreas(TacticalWorkbenchScreen screen) {
                if (!screen.isImmersiveMode()) {
                    return List.of();
                }
                int excludeX = Math.max(0, screen.getHoloX() - 10);
                int excludeW = Math.max(0, screen.width - excludeX);
                return List.of(new Rect2i(excludeX, 0, excludeW, screen.height));
            }

            @Override
            public Collection<IGuiClickableArea> getGuiClickableAreas(
                    TacticalWorkbenchScreen screen,
                    double guiMouseX,
                    double guiMouseY
            ) {
                if (screen.isImmersiveMode()) {
                    return List.of();
                }
                RecipeType<TacticalWorkbenchRecipe> targetType =
                        screen.getStation() == WorkbenchStation.ORDNANCE ? ORDNANCE_WORKBENCH : ARMOR_WORKBENCH;
                return List.of(IGuiClickableArea.createBasic(6, 4, 100, 14, targetType));
            }
        });
        registration.addGuiContainerHandler(HelmetScreen.class, new IGuiContainerHandler<>() {
            @Override
            public List<Rect2i> getGuiExtraAreas(HelmetScreen screen) {
                if (!screen.isImmersiveMode()) {
                    return List.of();
                }
                return List.of(new Rect2i(0, 0, screen.width, screen.height));
            }
        });
        registration.addGuiContainerHandler(PlateCarrierScreen.class, new IGuiContainerHandler<>() {
            @Override
            public List<Rect2i> getGuiExtraAreas(PlateCarrierScreen screen) {
                if (!screen.isImmersiveMode()) {
                    return List.of();
                }
                return List.of(new Rect2i(0, 0, screen.width, screen.height));
            }
        });
        registration.addGuiContainerHandler(ChestRigScreen.class, new IGuiContainerHandler<>() {
            @Override
            public List<Rect2i> getGuiExtraAreas(ChestRigScreen screen) {
                if (!screen.isImmersiveMode()) {
                    return List.of();
                }
                return List.of(new Rect2i(0, 0, screen.width, screen.height));
            }
        });
    }
}
