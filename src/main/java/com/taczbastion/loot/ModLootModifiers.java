package com.taczbastion.loot;

import com.mojang.serialization.Codec;
import com.taczbastion.TaczBastionMod;
import net.minecraftforge.common.loot.IGlobalLootModifier;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * Forge GlobalLootModifier 序列化器注册表（tacz_bnb:tactical_loot）。
 */
public final class ModLootModifiers {
    public static final DeferredRegister<Codec<? extends IGlobalLootModifier>> SERIALIZERS =
            DeferredRegister.create(ForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, TaczBastionMod.MODID);

    public static final RegistryObject<Codec<TacticalLootModifier>> TACTICAL_LOOT =
            SERIALIZERS.register("tactical_loot", () -> TacticalLootModifier.CODEC);

    private ModLootModifiers() {
    }

    public static void register(IEventBus modEventBus) {
        SERIALIZERS.register(modEventBus);
    }
}
