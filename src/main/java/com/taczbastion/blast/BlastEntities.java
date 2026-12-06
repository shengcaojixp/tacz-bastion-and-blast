package com.taczbastion.blast;

import com.taczbastion.TaczBastionMod;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * 战术投掷物相关实体注册表：抛射体手雷、战术烟幕云团、持续燃烧池。
 */
public final class BlastEntities {
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, TaczBastionMod.MODID);

    public static final RegistryObject<EntityType<ThrownGrenadeEntity>> THROWN_GRENADE = ENTITIES.register(
            "thrown_grenade",
            () -> EntityType.Builder.<ThrownGrenadeEntity>of(ThrownGrenadeEntity::new, MobCategory.MISC)
                    .sized(0.25f, 0.25f)
                    .clientTrackingRange(8)
                    .updateInterval(2)
                    .build("thrown_grenade")
    );

    public static final RegistryObject<EntityType<TacticalSmokeCloudEntity>> SMOKE_CLOUD = ENTITIES.register(
            "tactical_smoke_cloud",
            () -> EntityType.Builder.<TacticalSmokeCloudEntity>of(TacticalSmokeCloudEntity::new, MobCategory.MISC)
                    .sized(0.5f, 0.5f)
                    .clientTrackingRange(10)
                    .updateInterval(4)
                    .fireImmune()
                    .build("tactical_smoke_cloud")
    );

    public static final RegistryObject<EntityType<IncendiaryPoolEntity>> INCENDIARY_POOL = ENTITIES.register(
            "incendiary_pool",
            () -> EntityType.Builder.<IncendiaryPoolEntity>of(IncendiaryPoolEntity::new, MobCategory.MISC)
                    .sized(0.5f, 0.2f)
                    .clientTrackingRange(10)
                    .updateInterval(4)
                    .fireImmune()
                    .build("incendiary_pool")
    );

    public static final RegistryObject<EntityType<PlacedExplosiveEntity>> PLACED_EXPLOSIVE = ENTITIES.register(
            "placed_explosive",
            () -> EntityType.Builder.<PlacedExplosiveEntity>of(PlacedExplosiveEntity::new, MobCategory.MISC)
                    .sized(0.4f, 0.3f)
                    .clientTrackingRange(10)
                    .updateInterval(2)
                    .build("placed_explosive")
    );

    public static final RegistryObject<EntityType<TripwireEntity>> TRIPWIRE_TRAP = ENTITIES.register(
            "tripwire_trap",
            () -> EntityType.Builder.<TripwireEntity>of(TripwireEntity::new, MobCategory.MISC)
                    .sized(0.36f, 0.36f)
                    .clientTrackingRange(10)
                    .updateInterval(4)
                    .build("tripwire_trap")
    );

    private BlastEntities() {
    }

    public static void register(IEventBus modEventBus) {
        ENTITIES.register(modEventBus);
    }
}
