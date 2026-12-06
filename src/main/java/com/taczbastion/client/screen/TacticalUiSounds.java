package com.taczbastion.client.screen;

import com.taczbastion.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.sounds.SoundEvent;

/**
 * 战术轮盘与终端界面 UI 音效工具：统一播放基于真实硬件微动/拨盘实录的 UI 音效。
 */
public final class TacticalUiSounds {
    private TacticalUiSounds() {
    }

    public static void playRadialOpen() {
        playUi(ModSounds.UI_RADIAL_OPEN.get(), 1.00F, 0.34F);
    }

    public static void playRadialHover(boolean subMode) {
        playUi(ModSounds.UI_RADIAL_HOVER.get(), subMode ? 1.20F : 1.00F, subMode ? 0.28F : 0.32F);
    }

    public static void playRadialConfirm() {
        playUi(ModSounds.UI_RADIAL_CONFIRM.get(), 1.00F, 0.42F);
    }

    public static void playRadialClose() {
        playUi(ModSounds.UI_RADIAL_CLOSE.get(), 0.95F, 0.26F);
    }

    public static void playButtonClick(float pitch) {
        playUi(ModSounds.UI_BUTTON_CLICK.get(), pitch, 0.42F);
    }

    public static void playButtonClick(SoundManager manager, float pitch) {
        playUi(manager, ModSounds.UI_BUTTON_CLICK.get(), pitch, 0.42F);
    }

    public static void playButtonToggle(float pitch) {
        playUi(ModSounds.UI_BUTTON_TOGGLE.get(), pitch, 0.44F);
    }

    public static void playButtonToggle(SoundManager manager, float pitch) {
        playUi(manager, ModSounds.UI_BUTTON_TOGGLE.get(), pitch, 0.44F);
    }

    public static void playButtonConfirm(SoundManager manager) {
        playUi(manager, ModSounds.UI_RADIAL_CONFIRM.get(), 0.98F, 0.44F);
    }

    private static void playUi(SoundEvent sound, float pitch, float volume) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getSoundManager() != null) {
            playUi(mc.getSoundManager(), sound, pitch, volume);
        }
    }

    private static void playUi(SoundManager manager, SoundEvent sound, float pitch, float volume) {
        if (manager != null) {
            manager.play(SimpleSoundInstance.forUI(sound, pitch, volume));
        }
    }
}
