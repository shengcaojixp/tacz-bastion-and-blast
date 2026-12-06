package com.taczbastion.registry;

import com.taczbastion.TaczBastionMod;
import com.taczbastion.workbench.ArmorWorkbenchBlock;
import com.taczbastion.workbench.OrdnanceWorkbenchBlock;
import com.taczbastion.workbench.TacticalWorkbenchBlockEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * 模组工作台方块与方块实体注册表。
 */
public final class ModBlocks {
    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(ForgeRegistries.BLOCKS, TaczBastionMod.MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, TaczBastionMod.MODID);

    public static final RegistryObject<Block> ARMOR_WORKBENCH = BLOCKS.register(
            "armor_workbench",
            ArmorWorkbenchBlock::new
    );

    public static final RegistryObject<Block> ORDNANCE_WORKBENCH = BLOCKS.register(
            "ordnance_workbench",
            OrdnanceWorkbenchBlock::new
    );

    public static final RegistryObject<BlockEntityType<TacticalWorkbenchBlockEntity>> TACTICAL_WORKBENCH_BE =
            BLOCK_ENTITIES.register(
                    "tactical_workbench",
                    () -> BlockEntityType.Builder.of(
                            TacticalWorkbenchBlockEntity::new,
                            ARMOR_WORKBENCH.get(),
                            ORDNANCE_WORKBENCH.get()
                    ).build(null)
            );

    private ModBlocks() {
    }

    public static void register(IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
        BLOCK_ENTITIES.register(modEventBus);
    }
}
