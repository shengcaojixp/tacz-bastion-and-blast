package com.taczbastion.registry;

import com.taczbastion.TaczBastionMod;
import com.taczbastion.entity.BallisticDummyEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * 实体注册表：注册测试伤害用的人偶靶子等实体
 */
@Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ModEntities {
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, TaczBastionMod.MODID);

    // 弹道测试人偶靶子：略微加高加宽以包住头盔顶壳、顶部频闪与手臂内侧（宽 0.68，高 2.06）
    public static final RegistryObject<EntityType<BallisticDummyEntity>> BALLISTIC_DUMMY = ENTITIES.register(
            "ballistic_dummy",
            () -> EntityType.Builder.<BallisticDummyEntity>of(BallisticDummyEntity::new, MobCategory.MISC)
                    .sized(0.68f, 2.06f)
                    .clientTrackingRange(10)
                    .build("ballistic_dummy")
    );

    private ModEntities() {
    }

    public static void register(IEventBus modEventBus) {
        ENTITIES.register(modEventBus);
    }

    // 给实体注册基础属性（最大生命值、抗击退拉满保证靶子站稳）
    @SubscribeEvent
    public static void onEntityAttributes(EntityAttributeCreationEvent event) {
        event.put(BALLISTIC_DUMMY.get(), BallisticDummyEntity.createAttributes().build());
    }
}
