package com.taczbastion.blast;

import com.taczbastion.TaczBastionMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * 战术投掷物与爆破系统音效注册表（21 组自定义音效）。
 */
public final class BlastSounds {
    public static final DeferredRegister<SoundEvent> SOUND_EVENTS =
            DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, TaczBastionMod.MODID);

    public static final RegistryObject<SoundEvent> GRENADE_PIN_PULL = registerSound("grenade_pin_pull");
    public static final RegistryObject<SoundEvent> GRENADE_FRICTION_PULL = registerSound("grenade_friction_pull");
    public static final RegistryObject<SoundEvent> GRENADE_SPOON_FLY = registerSound("grenade_spoon_fly");
    public static final RegistryObject<SoundEvent> GRENADE_THROW = registerSound("grenade_throw");
    public static final RegistryObject<SoundEvent> GRENADE_BOUNCE_HARD = registerSound("grenade_bounce_hard");
    public static final RegistryObject<SoundEvent> GRENADE_BOUNCE_SOFT = registerSound("grenade_bounce_soft");
    public static final RegistryObject<SoundEvent> GRENADE_GLASS_BREAK = registerSound("grenade_glass_break");
    public static final RegistryObject<SoundEvent> BLAST_FRAG_EXPLODE = registerSound("blast_frag_explode");
    public static final RegistryObject<SoundEvent> BLAST_C4_EXPLODE = registerSound("blast_c4_explode");
    public static final RegistryObject<SoundEvent> BLAST_THERMOBARIC = registerSound("blast_thermobaric");
    public static final RegistryObject<SoundEvent> BLAST_FLASHBANG = registerSound("blast_flashbang");
    public static final RegistryObject<SoundEvent> BLAST_TINNITUS_LOOP = registerSound("blast_tinnitus_loop");
    public static final RegistryObject<SoundEvent> BLAST_SMOKE_POP = registerSound("blast_smoke_pop");
    public static final RegistryObject<SoundEvent> BLAST_SMOKE_LOOP = registerSound("blast_smoke_loop");
    public static final RegistryObject<SoundEvent> BLAST_SMOKE_BURST = registerSound("blast_smoke_burst");
    public static final RegistryObject<SoundEvent> BLAST_THERMITE_IGNITE = registerSound("blast_thermite_ignite");
    public static final RegistryObject<SoundEvent> BLAST_THERMITE_LOOP = registerSound("blast_thermite_loop");
    public static final RegistryObject<SoundEvent> BLAST_FIRE_LOOP = registerSound("blast_fire_loop");
    public static final RegistryObject<SoundEvent> BLAST_MOLOTOV_IGNITE = registerSound("blast_molotov_ignite");
    public static final RegistryObject<SoundEvent> BLAST_EXPLODE_DISTANT = registerSound("blast_explode_distant");
    public static final RegistryObject<SoundEvent> BLAST_FRAG_MID = registerSound("blast_frag_mid");
    public static final RegistryObject<SoundEvent> BLAST_FRAG_FAR = registerSound("blast_frag_far");
    public static final RegistryObject<SoundEvent> BLAST_C4_MID = registerSound("blast_c4_mid");
    public static final RegistryObject<SoundEvent> BLAST_C4_FAR = registerSound("blast_c4_far");
    public static final RegistryObject<SoundEvent> BLAST_THERMOBARIC_MID = registerSound("blast_thermobaric_mid");
    public static final RegistryObject<SoundEvent> BLAST_THERMOBARIC_FAR = registerSound("blast_thermobaric_far");
    public static final RegistryObject<SoundEvent> BLAST_TAIL_LIGHT = registerSound("blast_tail_light");
    public static final RegistryObject<SoundEvent> BLAST_TAIL_HEAVY = registerSound("blast_tail_heavy");
    public static final RegistryObject<SoundEvent> BLAST_COUGH = registerSound("blast_cough");
    public static final RegistryObject<SoundEvent> BLAST_FIRE_EXTINGUISH = registerSound("blast_fire_extinguish");

    public static final RegistryObject<SoundEvent> EXPLOSIVE_PLACE = registerSound("explosive_place");
    public static final RegistryObject<SoundEvent> EXPLOSIVE_BEEP = registerSound("explosive_beep");
    public static final RegistryObject<SoundEvent> DETONATOR_CLICK = registerSound("detonator_click");
    public static final RegistryObject<SoundEvent> MINE_TRIGGER_CLICK = registerSound("mine_trigger_click");
    public static final RegistryObject<SoundEvent> MINE_BOUNCE_LAUNCH = registerSound("mine_bounce_launch");
    public static final RegistryObject<SoundEvent> TRIPWIRE_PLACE = registerSound("tripwire_place");
    public static final RegistryObject<SoundEvent> DEFUSE_SNIP = registerSound("defuse_snip");

    private BlastSounds() {
    }

    private static RegistryObject<SoundEvent> registerSound(String name) {
        return SOUND_EVENTS.register(
                name,
                () -> SoundEvent.createVariableRangeEvent(
                        ResourceLocation.fromNamespaceAndPath(TaczBastionMod.MODID, name))
        );
    }

    public static void register(IEventBus modEventBus) {
        SOUND_EVENTS.register(modEventBus);
    }
}
