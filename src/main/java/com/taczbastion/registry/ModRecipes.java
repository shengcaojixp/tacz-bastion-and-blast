package com.taczbastion.registry;

import com.taczbastion.TaczBastionMod;
import com.taczbastion.workbench.TacticalWorkbenchRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * 模组自定义配方类型与序列化器注册表（tacz_bnb:workbench_crafting）。
 */
public final class ModRecipes {
    public static final DeferredRegister<RecipeType<?>> RECIPE_TYPES =
            DeferredRegister.create(ForgeRegistries.RECIPE_TYPES, TaczBastionMod.MODID);
    public static final DeferredRegister<RecipeSerializer<?>> RECIPE_SERIALIZERS =
            DeferredRegister.create(ForgeRegistries.RECIPE_SERIALIZERS, TaczBastionMod.MODID);

    public static final RegistryObject<RecipeType<TacticalWorkbenchRecipe>> WORKBENCH_CRAFTING_TYPE =
            RECIPE_TYPES.register("workbench_crafting", () -> new RecipeType<>() {
                @Override
                public String toString() {
                    return ResourceLocation.fromNamespaceAndPath(TaczBastionMod.MODID, "workbench_crafting").toString();
                }
            });

    public static final RegistryObject<RecipeSerializer<TacticalWorkbenchRecipe>> WORKBENCH_CRAFTING_SERIALIZER =
            RECIPE_SERIALIZERS.register("workbench_crafting", TacticalWorkbenchRecipe.Serializer::new);

    private ModRecipes() {
    }

    public static void register(IEventBus modEventBus) {
        RECIPE_TYPES.register(modEventBus);
        RECIPE_SERIALIZERS.register(modEventBus);
    }
}
