package com.taczbastion.registry;

import com.taczbastion.TaczBastionMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * 模组自定义音效注册表。
 */
public final class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUND_EVENTS =
            DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, TaczBastionMod.MODID);

    public static final RegistryObject<SoundEvent> NVG_FLIP_DOWN = registerSound("nvg_flip_down");
    public static final RegistryObject<SoundEvent> NVG_FLIP_UP = registerSound("nvg_flip_up");
    public static final RegistryObject<SoundEvent> NVG_POWER_ON_P43 = registerSound("nvg_power_on_p43");
    public static final RegistryObject<SoundEvent> NVG_POWER_ON_P45 = registerSound("nvg_power_on_p45");
    public static final RegistryObject<SoundEvent> NVG_POWER_ON_FUSION = registerSound("nvg_power_on_fusion");
    public static final RegistryObject<SoundEvent> NVG_POWER_OFF = registerSound("nvg_power_off");

    public static final RegistryObject<SoundEvent> UI_RADIAL_OPEN = registerSound("ui_radial_open");
    public static final RegistryObject<SoundEvent> UI_RADIAL_HOVER = registerSound("ui_radial_hover");
    public static final RegistryObject<SoundEvent> UI_RADIAL_CONFIRM = registerSound("ui_radial_confirm");
    public static final RegistryObject<SoundEvent> UI_RADIAL_CLOSE = registerSound("ui_radial_close");
    public static final RegistryObject<SoundEvent> UI_BUTTON_CLICK = registerSound("ui_button_click");
    public static final RegistryObject<SoundEvent> UI_BUTTON_TOGGLE = registerSound("ui_button_toggle");

    public static final RegistryObject<SoundEvent> HELMET_SWITCH_CLICK = registerSound("helmet_switch_click");
    public static final RegistryObject<SoundEvent> HELMET_VISOR_FLIP = registerSound("helmet_visor_flip");
    public static final RegistryObject<SoundEvent> HELMET_GOGGLES_FLIP = registerSound("helmet_goggles_flip");

    public static final RegistryObject<SoundEvent> PLATE_VELCRO_RIP = registerSound("plate_velcro_rip");
    public static final RegistryObject<SoundEvent> PLATE_SLIDE_IN = registerSound("plate_slide_in");
    public static final RegistryObject<SoundEvent> PLATE_SEAT_THUD = registerSound("plate_seat_thud");
    public static final RegistryObject<SoundEvent> PLATE_PAT_LOCK = registerSound("plate_pat_lock");

    public static final RegistryObject<SoundEvent> ARMOR_RICOCHET = registerSound("armor_ricochet");
    public static final RegistryObject<SoundEvent> ARMOR_IMPACT_PLATE = registerSound("armor_impact_plate");
    public static final RegistryObject<SoundEvent> ARMOR_IMPACT_SOFT = registerSound("armor_impact_soft");
    public static final RegistryObject<SoundEvent> ARMOR_SHATTER = registerSound("armor_shatter");

    public static final RegistryObject<SoundEvent> CRATE_OPEN = registerSound("crate_open");
    public static final RegistryObject<SoundEvent> CRATE_CLOSE = registerSound("crate_close");
    public static final RegistryObject<SoundEvent> CRATE_REFILL = registerSound("crate_refill");

    public static final RegistryObject<SoundEvent> REFIT_EQUIP = registerSound("refit_equip");
    public static final RegistryObject<SoundEvent> REFIT_REMOVE = registerSound("refit_remove");

    private ModSounds() {
    }

    private static RegistryObject<SoundEvent> registerSound(String name) {
        return SOUND_EVENTS.register(
                name,
                () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(TaczBastionMod.MODID, name))
        );
    }

    public static void register(IEventBus modEventBus) {
        SOUND_EVENTS.register(modEventBus);
    }
}
