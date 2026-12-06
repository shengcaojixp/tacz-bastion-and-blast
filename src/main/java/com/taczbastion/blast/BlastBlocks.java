package com.taczbastion.blast;

import com.taczbastion.TaczBastionMod;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * 战术爆破、燃烧与军用补给箱方块及方块实体注册表。
 */
public final class BlastBlocks {
    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(ForgeRegistries.BLOCKS, TaczBastionMod.MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, TaczBastionMod.MODID);

    public static final RegistryObject<Block> TACTICAL_FIRE = BLOCKS.register(
            "tactical_fire",
            TacticalFireBlock::new
    );

    public static final RegistryObject<Block> ORDNANCE_CRATE_IRON = BLOCKS.register(
            "ordnance_crate_iron",
            () -> new OrdnanceCrateBlock(OrdnanceCrateBlock.Tier.IRON)
    );

    public static final RegistryObject<Block> ORDNANCE_CRATE_DIAMOND = BLOCKS.register(
            "ordnance_crate_diamond",
            () -> new OrdnanceCrateBlock(OrdnanceCrateBlock.Tier.DIAMOND)
    );

    public static final RegistryObject<BlockEntityType<OrdnanceCrateBlockEntity>> ORDNANCE_CRATE_BE =
            BLOCK_ENTITIES.register(
                    "ordnance_crate",
                    () -> BlockEntityType.Builder.of(
                            OrdnanceCrateBlockEntity::new,
                            ORDNANCE_CRATE_IRON.get(),
                            ORDNANCE_CRATE_DIAMOND.get()
                    ).build(null)
            );

    private BlastBlocks() {
    }

    public static void register(IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
        BLOCK_ENTITIES.register(modEventBus);
    }
}
