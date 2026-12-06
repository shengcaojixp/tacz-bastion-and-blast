package com.taczbastion.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.taczbastion.BastionConfig;
import com.taczbastion.TaczBastionMod;
import com.taczbastion.client.renderer.HelmetModuleRenderer;
import com.taczbastion.client.screen.HelmetTacticalRadialScreen;
import com.taczbastion.item.HelmetStorage;
import com.taczbastion.item.TacticalHelmetItem;
import com.taczbastion.network.BastionNetwork;
import com.taczbastion.registry.ModItems;
import com.taczbastion.registry.ModSounds;
import com.taczbastion.util.ArmorSlotHelper;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * 客户端头盔 NVG 夜视仪热键（默认 N）与第一人称光学滤镜/遮罩渲染器：
 * - AN/PVS-14：经典荧光绿夜视滤镜 + 单目圆形视野暗角；
 * - L3Harris GPNVG-18：高清白磷青白滤镜 + 120° 超宽四目全景视野（极少边缘暗角）。
 */
@Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class NvgClientHandler {
    private static final ResourceLocation TEX_MONO_VIGNETTE =
            ResourceLocation.fromNamespaceAndPath(TaczBastionMod.MODID, "textures/gui/nvg_vignette_monocular.png");
    private static final ResourceLocation TEX_MONO_REALISTIC_VIGNETTE =
            ResourceLocation.fromNamespaceAndPath(TaczBastionMod.MODID, "textures/gui/nvg_vignette_monocular_realistic.png");
    private static final ResourceLocation TEX_PANO_VIGNETTE =
            ResourceLocation.fromNamespaceAndPath(TaczBastionMod.MODID, "textures/gui/nvg_vignette_panoramic.png");

    public static final KeyMapping KEY_TOGGLE_NVG = new KeyMapping(
            "key.tacz_bnb.toggle_nvg",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_N,
            "key.categories.tacz_bnb"
    );

    private static final long FLIP_ANIM_DURATION_MS = 560L;
    private static final long RADIAL_HOLD_THRESHOLD_MS = 220L;
    private static final float IGNITION_PROGRESS = 0.75F;
    private static final long BOOT_FLASH_DURATION_MS = 960L;
    private static long animStartMs = 0L;
    private static boolean animActive = false;
    private static boolean animTargetOn = false;
    private static long bootFlashStartMs = 0L;
    private static boolean ignitionTriggeredForCurrentFlip = false;
    private static long holdStartMs = -1L;
    private static boolean radialOpenedThisHold = false;
    private static boolean suppressUntilRelease = false;
    private static final java.util.Set<ResourceLocation> FILTERED_VIGNETTES = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private NvgClientHandler() {
    }

    public static void resetFilterFlags() {
        FILTERED_VIGNETTES.clear();
    }

    public static boolean hasEquippedNvg(Player player) {
        if (player == null) {
            return false;
        }
        ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
        if (!(helmet.getItem() instanceof TacticalHelmetItem th) || !th.supportsRailModules()) {
            return false;
        }
        return HelmetStorage.getEquippedNvgKey(helmet) != null;
    }

    public static boolean hasValidEquippedNvg(Player player) {
        if (!hasEquippedNvg(player)) {
            return false;
        }
        ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
        return HelmetStorage.isModulePowered(helmet, HelmetStorage.SLOT_NVG);
    }

    public static boolean isNvgPhysicallyDown(Player player) {
        if (!hasEquippedNvg(player)) {
            return false;
        }
        if (isFlippingNvg()) {
            float p = getFlipProgress();
            return animTargetOn ? p >= 0.68F : p <= 0.20F;
        }
        ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
        return HelmetStorage.isNvgActive(helmet);
    }

    private static long getFlipDurationMs() {
        Player p = Minecraft.getInstance().player;
        if (p != null) {
            ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(p);
            if (HelmetStorage.isAuxPowerActive(helmet)) {
                return BastionConfig.NVG_FLIP_SPEED_AUX_MS.get();
            }
            if (!HelmetStorage.getModule(helmet, HelmetStorage.SLOT_COUNTERWEIGHT).isEmpty()) {
                return Math.min(BastionConfig.NVG_FLIP_SPEED_BASE_MS.get(), 680);
            }
        }
        return BastionConfig.NVG_FLIP_SPEED_BASE_MS.get();
    }

    public static boolean isFlippingNvg() {
        if (!animActive) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (!hasEquippedNvg(mc.player)) {
            animActive = false;
            bootFlashStartMs = 0L;
            ignitionTriggeredForCurrentFlip = false;
            return false;
        }
        if (System.currentTimeMillis() - animStartMs >= getFlipDurationMs()) {
            if (animTargetOn && !ignitionTriggeredForCurrentFlip) {
                triggerBootIgnitionIfReady(mc.player);
            }
            animActive = false;
            return false;
        }
        return true;
    }

    public static float getFlipProgress() {
        if (!isFlippingNvg()) {
            return 1.0F;
        }
        return Math.max(0.0F, Math.min(1.0F, (System.currentTimeMillis() - animStartMs) / (float) getFlipDurationMs()));
    }

    public static boolean isFlipTargetOn() {
        return animTargetOn;
    }

    /**
     * 计算头盔 3D 模型翻斗臂（nvg_flip）当前插值角度（0° 放下工作，102° 向上翻起收纳）。
     */
    public static float getNvgFlipAngleDeg(boolean serverStateOn) {
        if (!isFlippingNvg()) {
            return serverStateOn ? 0.0F : 102.0F;
        }
        float p = getFlipProgress();
        if (animTargetOn) {
            float t = Math.max(0.0F, Math.min(1.0F, (p - 0.18F) / 0.42F));
            float smooth = t * t * (3.0F - 2.0F * t);
            return 102.0F * (1.0F - smooth);
        } else {
            float t = Math.max(0.0F, Math.min(1.0F, (p - 0.22F) / 0.46F));
            float smooth = t * t * (3.0F - 2.0F * t);
            return 102.0F * smooth;
        }
    }

    /**
     * 计算当前夜视仪光学强度（0.0=关闭，1.0=完全开启），在纯黑蓄力窗末尾拉满，保证揭黑同帧直接进入满强度爆亮。
     */
    public static float getNvgIntensity() {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null) {
            return 0.0F;
        }
        if (!mc.options.getCameraType().isFirstPerson() && !BastionConfig.NVG_IN_THIRD_PERSON.get()) {
            return 0.0F;
        }
        if (!hasValidEquippedNvg(player)) {
            return 0.0F;
        }
        ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
        if (isFlippingNvg()) {
            float p = getFlipProgress();
            if (animTargetOn) {
                float t = Math.max(0.0F, Math.min(1.0F, (p - 0.71F) / 0.04F));
                return t * t * (3.0F - 2.0F * t);
            } else {
                float t = Math.max(0.0F, Math.min(1.0F, (p - 0.12F) / 0.08F));
                return 1.0F - t * t * (3.0F - 2.0F * t);
            }
        }
        return HelmetStorage.isNvgActive(helmet) ? 1.0F : 0.0F;
    }

    /**
     * 眼罩贴脸后的纯黑蓄力遮罩（0.0~1.0）：
     * 扣合后进入 100% 纯黑停顿一拍（0.62~0.75），随后在 0.75 处利落揭开并同步触发爆亮曝光与“哔————”开机声。
     */
    public static float getNvgBlackoutAlpha() {
        if (!isFlippingNvg()) {
            return 0.0F;
        }
        float p = getFlipProgress();
        if (animTargetOn) {
            if (p < 0.56F || p >= 0.80F) {
                return 0.0F;
            }
            if (p < 0.62F) {
                float t = (p - 0.56F) / 0.06F;
                return t * t * (3.0F - 2.0F * t);
            }
            if (p <= 0.75F) {
                return 1.0F;
            }
            float t = (p - 0.75F) / 0.05F;
            return 1.0F - t * t * (3.0F - 2.0F * t);
        } else {
            if (p < 0.08F || p > 0.36F) {
                return 0.0F;
            }
            if (p < 0.14F) {
                float t = (p - 0.08F) / 0.06F;
                return t * t * (3.0F - 2.0F * t);
            }
            if (p <= 0.25F) {
                return 1.0F;
            }
            float t = (p - 0.25F) / 0.11F;
            return 1.0F - t * t * (3.0F - 2.0F * t);
        }
    }

    /**
     * 独立于翻折手部动画的 960ms 像增强管点火过曝 + 自动门控（Auto-Gating）指数回落曲线：
     * 黑屏揭开同帧冲顶 1.65 强曝光，随后前快后慢地平滑压回正常夜视视野。
     */
    public static float getNvgBootBloom() {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || !hasValidEquippedNvg(player) || bootFlashStartMs <= 0L) {
            bootFlashStartMs = 0L;
            return 0.0F;
        }
        if (isFlippingNvg() && !animTargetOn) {
            bootFlashStartMs = 0L;
            return 0.0F;
        }
        long elapsed = System.currentTimeMillis() - bootFlashStartMs;
        if (elapsed < 0L || elapsed >= BOOT_FLASH_DURATION_MS) {
            bootFlashStartMs = 0L;
            return 0.0F;
        }
        float t = elapsed / (float) BOOT_FLASH_DURATION_MS;
        if (t < 0.068F) {
            float u = t / 0.068F;
            return 0.55F + 1.10F * (1.0F - (1.0F - u) * (1.0F - u));
        }
        if (t < 0.135F) {
            float u = (t - 0.068F) / 0.067F;
            return 1.65F - 0.17F * u;
        }
        float u = (t - 0.135F) / 0.865F;
        return 1.48F * (float) Math.pow(1.0F - u, 2.35D);
    }

    private static void checkFlipAudioTriggers(Player player) {
        if (player == null) {
            return;
        }
        if (isFlippingNvg() && animTargetOn && !ignitionTriggeredForCurrentFlip && getFlipProgress() >= IGNITION_PROGRESS) {
            triggerBootIgnitionIfReady(player);
        }
    }

    private static void triggerBootIgnitionIfReady(Player player) {
        ignitionTriggeredForCurrentFlip = true;
        if (player == null || !hasValidEquippedNvg(player)) {
            return;
        }
        bootFlashStartMs = System.currentTimeMillis();
        NvgOpticsProfile profile = NvgOpticsProfile.of(getActiveNvgKey());
        net.minecraft.sounds.SoundEvent powerSound;
        if (profile.isThermalFusion()) {
            powerSound = ModSounds.NVG_POWER_ON_FUSION.get();
        } else if (profile.phosphor() == NvgOpticsProfile.PhosphorType.WHITE_P45) {
            powerSound = ModSounds.NVG_POWER_ON_P45.get();
        } else {
            powerSound = ModSounds.NVG_POWER_ON_P43.get();
        }
        player.playSound(powerSound, 0.78F, 1.0F);
    }

    /**
     * 当前生效的夜视仪强度（保留在所有界面背后的真实目镜视野中，不再因打开背包/设置而突然消失）。
     */
    public static float getEffectiveNvgIntensity() {
        return getNvgIntensity();
    }

    public static boolean isFirstPersonNvgActive() {
        return getNvgIntensity() > 0.01F;
    }

    public static String getActiveNvgKey() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return "";
        }
        String key = HelmetStorage.getEquippedNvgKey(ArmorSlotHelper.getEquippedHelmet(mc.player));
        return key == null ? "" : key;
    }

    @Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModBus {
        @SubscribeEvent
        public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
            event.register(KEY_TOGGLE_NVG);
        }
    }

    public static boolean onRawKeyPress(long windowPointer, int key, int action) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || windowPointer != mc.getWindow().getWindow()) {
            return false;
        }
        InputConstants.Key boundKey = KEY_TOGGLE_NVG.getKey();
        if (boundKey.getType() != InputConstants.Type.KEYSYM || boundKey.getValue() != key) {
            return false;
        }
        if (mc.screen != null) {
            if (action == GLFW.GLFW_RELEASE && suppressUntilRelease) {
                suppressUntilRelease = false;
                holdStartMs = -1L;
                radialOpenedThisHold = false;
            }
            return false;
        }
        if (suppressUntilRelease) {
            if (action == GLFW.GLFW_RELEASE) {
                suppressUntilRelease = false;
                holdStartMs = -1L;
                radialOpenedThisHold = false;
            }
            return true;
        }
        if (collectRadialOptions(mc.player).isEmpty()) {
            holdStartMs = -1L;
            radialOpenedThisHold = false;
            return false;
        }
        if (action == GLFW.GLFW_PRESS) {
            holdStartMs = Util.getMillis();
            radialOpenedThisHold = false;
            return true;
        }
        if (action == GLFW.GLFW_REPEAT) {
            return holdStartMs >= 0L;
        }
        if (action == GLFW.GLFW_RELEASE && holdStartMs >= 0L) {
            boolean opened = radialOpenedThisHold;
            holdStartMs = -1L;
            radialOpenedThisHold = false;
            if (!opened) {
                if (hasEquippedNvg(mc.player)) {
                    triggerNvgToggle(mc.player);
                } else {
                    triggerTaskLightToggle(mc.player);
                }
            }
            return true;
        }
        return false;
    }

    public static boolean triggerNvgToggle(Player player) {
        if (player == null || !hasEquippedNvg(player) || isFlippingNvg()) {
            return false;
        }
        ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
        animTargetOn = !HelmetStorage.isNvgActive(helmet);
        animStartMs = System.currentTimeMillis();
        animActive = true;
        ignitionTriggeredForCurrentFlip = false;
        if (!animTargetOn) {
            bootFlashStartMs = 0L;
            if (hasValidEquippedNvg(player)) {
                NvgOpticsProfile profile = NvgOpticsProfile.of(HelmetStorage.getEquippedNvgKey(helmet));
                float offPitch = profile.isThermalFusion()
                        ? 1.04F
                        : (profile.phosphor() == NvgOpticsProfile.PhosphorType.WHITE_P45 ? 1.00F : 0.93F);
                player.playSound(ModSounds.NVG_POWER_OFF.get(), 0.70F, offPitch);
            }
        }
        player.playSound(
                animTargetOn ? ModSounds.NVG_FLIP_DOWN.get() : ModSounds.NVG_FLIP_UP.get(),
                0.78F,
                1.0F
        );
        BastionNetwork.CHANNEL.sendToServer(new BastionNetwork.C2SToggleHelmetNvgPacket());
        return true;
    }

    public static void triggerTaskLightToggle(Player player) {
        if (player == null) {
            return;
        }
        ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
        if (!(helmet.getItem() instanceof TacticalHelmetItem) || !HelmetStorage.hasTaskLight(helmet)) {
            return;
        }
        boolean next = !HelmetStorage.isTaskLightActive(helmet);
        player.playSound(ModSounds.HELMET_SWITCH_CLICK.get(), 0.54F, next ? 1.06F : 0.92F);
        BastionNetwork.CHANNEL.sendToServer(new BastionNetwork.C2SToggleHelmetTaskLightPacket(
                TaskLightSpotlightRenderer.isOculusShaderActive(), 3, -1
        ));
    }

    public static void triggerRailTaskLightToggle(Player player, boolean rightRail) {
        if (player == null) {
            return;
        }
        ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
        boolean has = rightRail ? HelmetStorage.hasRightTaskLight(helmet) : HelmetStorage.hasLeftTaskLight(helmet);
        if (!(helmet.getItem() instanceof TacticalHelmetItem) || !has) {
            return;
        }
        boolean next = !HelmetStorage.isRailTaskLightActive(helmet, rightRail);
        player.playSound(ModSounds.HELMET_SWITCH_CLICK.get(), 0.54F, next ? 1.06F : 0.92F);
        BastionNetwork.CHANNEL.sendToServer(new BastionNetwork.C2SToggleHelmetTaskLightPacket(
                TaskLightSpotlightRenderer.isOculusShaderActive(), rightRail ? 2 : 1, -1
        ));
    }

    public static void setRailTaskLightMode(Player player, boolean rightRail, int mode) {
        if (player == null) {
            return;
        }
        ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
        boolean has = rightRail ? HelmetStorage.hasRightTaskLight(helmet) : HelmetStorage.hasLeftTaskLight(helmet);
        if (!(helmet.getItem() instanceof TacticalHelmetItem) || !has) {
            return;
        }
        float pitch = mode == HelmetStorage.TASK_LIGHT_MODE_RED ? 0.98F
                : (mode == HelmetStorage.TASK_LIGHT_MODE_BOTH ? 1.12F : 1.05F);
        player.playSound(ModSounds.HELMET_SWITCH_CLICK.get(), 0.54F, pitch);
        BastionNetwork.CHANNEL.sendToServer(new BastionNetwork.C2SToggleHelmetTaskLightPacket(
                TaskLightSpotlightRenderer.isOculusShaderActive(), rightRail ? 2 : 1, mode
        ));
    }

    public static void triggerIrStrobeToggle(Player player) {
        if (player == null) {
            return;
        }
        ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
        if (!(helmet.getItem() instanceof TacticalHelmetItem) || !HelmetStorage.hasIrStrobe(helmet)) {
            return;
        }
        boolean next = !HelmetStorage.isIrStrobeActive(helmet);
        player.playSound(ModSounds.HELMET_SWITCH_CLICK.get(), 0.52F, next ? 1.10F : 0.90F);
        BastionNetwork.CHANNEL.sendToServer(new BastionNetwork.C2SToggleIrStrobePacket(-1));
    }

    public static void setIrStrobeMode(Player player, int mode) {
        if (player == null) {
            return;
        }
        ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
        if (!(helmet.getItem() instanceof TacticalHelmetItem) || !HelmetStorage.hasIrStrobe(helmet)) {
            return;
        }
        float pitch = mode == HelmetStorage.IR_STROBE_MODE_GREEN ? 1.12F : (mode > 0 ? 1.02F : 0.88F);
        player.playSound(ModSounds.HELMET_SWITCH_CLICK.get(), 0.52F, pitch);
        BastionNetwork.CHANNEL.sendToServer(new BastionNetwork.C2SToggleIrStrobePacket(mode));
    }

    public static void triggerHeadsetToggle(Player player) {
        if (player == null) {
            return;
        }
        ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
        if (!(helmet.getItem() instanceof TacticalHelmetItem) || !HelmetStorage.hasHeadset(helmet)) {
            return;
        }
        boolean next = !HelmetStorage.isHeadsetActive(helmet);
        player.playSound(ModSounds.HELMET_SWITCH_CLICK.get(), 0.52F, next ? 1.08F : 0.88F);
        BastionNetwork.CHANNEL.sendToServer(new BastionNetwork.C2SToggleHeadsetPacket());
    }

    public static void triggerGogglesToggle(Player player) {
        if (player == null) {
            return;
        }
        ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
        if (!(helmet.getItem() instanceof TacticalHelmetItem) || !HelmetStorage.hasGoggles(helmet)) {
            return;
        }
        boolean next = !HelmetStorage.isGogglesDown(helmet);
        player.playSound(ModSounds.HELMET_GOGGLES_FLIP.get(), 0.62F, next ? 0.96F : 1.08F);
        BastionNetwork.CHANNEL.sendToServer(new BastionNetwork.C2SToggleGogglesPacket());
    }

    public static void triggerVisorToggle(Player player) {
        if (player == null) {
            return;
        }
        ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
        if (!(helmet.getItem() instanceof TacticalHelmetItem th) || !th.supportsVisor() || !HelmetStorage.hasVisor(helmet)) {
            return;
        }
        boolean next = !HelmetStorage.isVisorDown(helmet);
        player.playSound(ModSounds.HELMET_VISOR_FLIP.get(), 0.68F, next ? 0.94F : 1.08F);
        BastionNetwork.CHANNEL.sendToServer(new BastionNetwork.C2SToggleVisorPacket());
    }

    public static void triggerCounterweightToggle(Player player) {
        if (player == null) {
            return;
        }
        ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
        if (!(helmet.getItem() instanceof TacticalHelmetItem) || !HelmetStorage.hasCounterweight(helmet)) {
            return;
        }
        int cur = HelmetStorage.getCounterweightMode(helmet);
        int next = (cur == HelmetStorage.COUNTERWEIGHT_MODE_CUTOFF)
                ? HelmetStorage.getPreferredCounterweightMode(helmet)
                : HelmetStorage.COUNTERWEIGHT_MODE_CUTOFF;
        float pitch = next == HelmetStorage.COUNTERWEIGHT_MODE_BOOST ? 1.06F
                : (next == HelmetStorage.COUNTERWEIGHT_MODE_ISOLATED ? 0.94F : 0.80F);
        player.playSound(ModSounds.HELMET_SWITCH_CLICK.get(), 0.55F, pitch);
        BastionNetwork.CHANNEL.sendToServer(new BastionNetwork.C2SToggleCounterweightPacket(-1));
    }

    public static void setCounterweightMode(Player player, int mode) {
        if (player == null) {
            return;
        }
        ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
        if (!(helmet.getItem() instanceof TacticalHelmetItem) || !HelmetStorage.hasCounterweight(helmet)) {
            return;
        }
        float pitch = mode == HelmetStorage.COUNTERWEIGHT_MODE_BOOST ? 1.08F
                : (mode == HelmetStorage.COUNTERWEIGHT_MODE_ISOLATED ? 0.94F : 0.82F);
        player.playSound(ModSounds.HELMET_SWITCH_CLICK.get(), 0.55F, pitch);
        BastionNetwork.CHANNEL.sendToServer(new BastionNetwork.C2SToggleCounterweightPacket(mode));
    }

    public static void triggerCameraToggle(Player player) {
        if (player == null) {
            return;
        }
        ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
        if (!(helmet.getItem() instanceof TacticalHelmetItem) || !HelmetStorage.hasCamera(helmet)) {
            return;
        }
        boolean next = !HelmetStorage.isCameraActive(helmet);
        player.playSound(ModSounds.HELMET_SWITCH_CLICK.get(), 0.54F, next ? 1.10F : 0.90F);
        BastionNetwork.CHANNEL.sendToServer(new BastionNetwork.C2SToggleCameraPacket());
    }

    private static ItemStack getPreviewModuleStack(ItemStack helmet, int slot, net.minecraft.world.item.Item fallback) {
        ItemStack stack = HelmetStorage.getModule(helmet, slot);
        return stack.isEmpty() ? fallback.getDefaultInstance() : stack;
    }

    public static List<HelmetTacticalRadialScreen.HelmetOption> collectRadialOptions(Player player) {
        List<HelmetTacticalRadialScreen.HelmetOption> list = new ArrayList<>(3);
        ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
        if (!(helmet.getItem() instanceof TacticalHelmetItem th)
                || (!th.supportsRailModules() && !th.supportsVisor())) {
            return list;
        }
        boolean usable = HelmetStorage.areElectronicsUsable(helmet);
        if (HelmetStorage.getEquippedNvgKey(helmet) != null) {
            ItemStack nvgStack = getPreviewModuleStack(helmet, HelmetStorage.SLOT_NVG, ModItems.HELMET_MOD_NVG_PVS14.get());
            boolean nvgOn = HelmetStorage.isNvgActive(helmet);
            list.add(new HelmetTacticalRadialScreen.HelmetOption(
                    HelmetTacticalRadialScreen.ModuleAction.NVG,
                    HelmetModuleRenderer.makePreviewStack(nvgStack, nvgOn, -1),
                    Component.translatable("gui.tacz_bnb.helmet_radial.nvg"),
                    nvgOn,
                    0x22C55E,
                    -1
            ));
        } else if (HelmetStorage.hasGoggles(helmet)) {
            boolean gogglesDown = HelmetStorage.isGogglesDown(helmet);
            ItemStack gogglesStack = getPreviewModuleStack(helmet, HelmetStorage.SLOT_NVG, ModItems.HELMET_MOD_GOGGLES_TACTICAL.get());
            list.add(new HelmetTacticalRadialScreen.HelmetOption(
                    HelmetTacticalRadialScreen.ModuleAction.GOGGLES,
                    HelmetModuleRenderer.makePreviewStack(gogglesStack, gogglesDown, -1),
                    Component.translatable("gui.tacz_bnb.helmet_radial.goggles"),
                    gogglesDown,
                    0x0EA5E9,
                    -1
            ));
        }
        if (HelmetStorage.hasRightTaskLight(helmet)) {
            int mode = HelmetStorage.getRailTaskLightMode(helmet, true);
            boolean on = HelmetStorage.isRailTaskLightPowered(helmet, true);
            int accent = mode == HelmetStorage.TASK_LIGHT_MODE_RED ? 0xEF4444 : 0xF59E0B;
            ItemStack rightLightStack = getPreviewModuleStack(helmet, HelmetStorage.SLOT_RIGHT_RAIL, ModItems.HELMET_MOD_TASK_LIGHT.get());
            list.add(new HelmetTacticalRadialScreen.HelmetOption(
                    HelmetTacticalRadialScreen.ModuleAction.TASK_LIGHT_RIGHT,
                    HelmetModuleRenderer.makePreviewStack(rightLightStack, on, mode),
                    Component.translatable("gui.tacz_bnb.helmet_radial.task_light_right"),
                    on,
                    accent,
                    mode
            ));
        }
        if (HelmetStorage.hasLeftTaskLight(helmet)) {
            int mode = HelmetStorage.getRailTaskLightMode(helmet, false);
            boolean on = HelmetStorage.isRailTaskLightPowered(helmet, false);
            int accent = mode == HelmetStorage.TASK_LIGHT_MODE_RED ? 0xEF4444 : 0xF59E0B;
            ItemStack leftLightStack = getPreviewModuleStack(helmet, HelmetStorage.SLOT_LEFT_RAIL, ModItems.HELMET_MOD_TASK_LIGHT.get());
            list.add(new HelmetTacticalRadialScreen.HelmetOption(
                    HelmetTacticalRadialScreen.ModuleAction.TASK_LIGHT_LEFT,
                    HelmetModuleRenderer.makePreviewStack(leftLightStack, on, mode),
                    Component.translatable("gui.tacz_bnb.helmet_radial.task_light_left"),
                    on,
                    accent,
                    mode
            ));
        }
        if (HelmetStorage.hasIrStrobe(helmet)) {
            int strobeMode = HelmetStorage.isIrStrobePowered(helmet)
                    ? HelmetStorage.getIrStrobeMode(helmet)
                    : HelmetStorage.IR_STROBE_MODE_OFF;
            boolean on = strobeMode != HelmetStorage.IR_STROBE_MODE_OFF;
            int accent = strobeMode == HelmetStorage.IR_STROBE_MODE_GREEN ? 0x22C55E : 0xA855F7;
            ItemStack strobeStack = getPreviewModuleStack(helmet, HelmetStorage.SLOT_TOP_STROBE, ModItems.HELMET_MOD_IR_STROBE.get());
            list.add(new HelmetTacticalRadialScreen.HelmetOption(
                    HelmetTacticalRadialScreen.ModuleAction.IR_STROBE,
                    HelmetModuleRenderer.makePreviewStack(strobeStack, on, strobeMode),
                    Component.translatable("gui.tacz_bnb.helmet_radial.ir_strobe"),
                    on,
                    accent,
                    strobeMode
            ));
        }
        if (HelmetStorage.hasHeadset(helmet)) {
            boolean headsetOn = HelmetStorage.isHeadsetPowered(helmet);
            ItemStack headsetStack = getPreviewModuleStack(helmet, HelmetStorage.SLOT_HEADSET, ModItems.HELMET_MOD_HEADSET_COMTAC.get());
            list.add(new HelmetTacticalRadialScreen.HelmetOption(
                    HelmetTacticalRadialScreen.ModuleAction.HEADSET,
                    HelmetModuleRenderer.makePreviewStack(headsetStack, headsetOn, -1),
                    Component.translatable("gui.tacz_bnb.helmet_radial.headset"),
                    headsetOn,
                    0x10B981,
                    -1
            ));
        }
        if (HelmetStorage.hasCounterweight(helmet)) {
            ItemStack cwStack = getPreviewModuleStack(helmet, HelmetStorage.SLOT_COUNTERWEIGHT, ModItems.HELMET_MOD_COUNTERWEIGHT.get());
            if (HelmetStorage.hasBattery(cwStack)) {
                int cwMode = HelmetStorage.getCounterweightMode(helmet);
                int cwBat = HelmetStorage.getBattery(cwStack);
                boolean auxOn = usable && cwBat > 0 && cwMode == HelmetStorage.COUNTERWEIGHT_MODE_BOOST;
                int previewCwMode = (!usable || cwBat <= 0) ? HelmetStorage.COUNTERWEIGHT_MODE_CUTOFF : cwMode;
                int accent = (cwBat <= 0 || cwMode == HelmetStorage.COUNTERWEIGHT_MODE_CUTOFF) ? 0xEF4444
                        : (cwMode == HelmetStorage.COUNTERWEIGHT_MODE_BOOST ? 0x06B6D4 : 0xF59E0B);
                list.add(new HelmetTacticalRadialScreen.HelmetOption(
                        HelmetTacticalRadialScreen.ModuleAction.COUNTERWEIGHT,
                        HelmetModuleRenderer.makePreviewStack(cwStack, auxOn, previewCwMode),
                        Component.translatable("gui.tacz_bnb.helmet_radial.counterweight"),
                        auxOn,
                        accent,
                        cwMode
                ));
            }
        }
        int camSlot = HelmetStorage.getCameraSlot(helmet);
        if (camSlot >= 0) {
            boolean camOn = HelmetStorage.isCameraPowered(helmet);
            ItemStack camStack = getPreviewModuleStack(helmet, camSlot, ModItems.HELMET_MOD_CAM_MOHOC.get());
            list.add(new HelmetTacticalRadialScreen.HelmetOption(
                    HelmetTacticalRadialScreen.ModuleAction.CAMERA,
                    HelmetModuleRenderer.makePreviewStack(camStack, camOn, -1),
                    Component.translatable("gui.tacz_bnb.helmet_radial.camera"),
                    camOn,
                    camOn ? 0xEF4444 : 0x22C55E,
                    -1
            ));
        }
        if (HelmetStorage.hasVisor(helmet)
                && !(helmet.getItem() instanceof TacticalHelmetItem gasTh && gasTh.isStandaloneGasMask())) {
            boolean visorDown = HelmetStorage.isVisorDown(helmet);
            ItemStack visorStack = HelmetStorage.getModule(helmet, HelmetStorage.SLOT_VISOR);
            ItemStack iconBase = !visorStack.isEmpty()
                    ? visorStack
                    : (helmet.getItem() instanceof TacticalHelmetItem helmetItem && helmetItem.hasBuiltInVisor()
                            ? helmet
                            : ModItems.HELMET_MOD_VISOR_MANDIBLE.get().getDefaultInstance());
            list.add(new HelmetTacticalRadialScreen.HelmetOption(
                    HelmetTacticalRadialScreen.ModuleAction.VISOR,
                    HelmetModuleRenderer.makePreviewStack(iconBase, visorDown, -1),
                    Component.translatable("gui.tacz_bnb.helmet_radial.visor"),
                    visorDown,
                    0x94A3B8,
                    -1
            ));
        }
        return list;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            checkFlipAudioTriggers(mc.player);
        }
        if (suppressUntilRelease) {
            InputConstants.Key boundKey = KEY_TOGGLE_NVG.getKey();
            boolean stillDown = boundKey.getType() == InputConstants.Type.KEYSYM
                    ? InputConstants.isKeyDown(mc.getWindow().getWindow(), boundKey.getValue())
                    : KEY_TOGGLE_NVG.isDown();
            if (!stillDown) {
                suppressUntilRelease = false;
            }
        }
        if (mc.player == null || mc.screen != null) {
            holdStartMs = -1L;
            radialOpenedThisHold = false;
            return;
        }
        if (holdStartMs >= 0L && !radialOpenedThisHold) {
            InputConstants.Key boundKey = KEY_TOGGLE_NVG.getKey();
            if (boundKey.getType() == InputConstants.Type.KEYSYM
                    && !InputConstants.isKeyDown(mc.getWindow().getWindow(), boundKey.getValue())) {
                holdStartMs = -1L;
                return;
            }
            if (Util.getMillis() - holdStartMs >= RADIAL_HOLD_THRESHOLD_MS) {
                List<HelmetTacticalRadialScreen.HelmetOption> options = collectRadialOptions(mc.player);
                if (!options.isEmpty()) {
                    radialOpenedThisHold = true;
                    suppressUntilRelease = true;
                    while (KEY_TOGGLE_NVG.consumeClick()) {
                        // 清空残留点击计数，避免轮盘关闭后误触发短按夜视仪
                    }
                    mc.setScreen(new HelmetTacticalRadialScreen(options, boundKey));
                }
            }
        }
        while (KEY_TOGGLE_NVG.consumeClick()) {
            // 鼠标绑定等非键盘按键回退到短按切换
            if (hasEquippedNvg(mc.player)) {
                triggerNvgToggle(mc.player);
            } else {
                triggerTaskLightToggle(mc.player);
            }
        }
    }

    @SubscribeEvent
    public static void onRenderGuiOverlayPre(RenderGuiOverlayEvent.Pre event) {
        if (event.getOverlay() != VanillaGuiOverlay.VIGNETTE.type()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        float intensity = getEffectiveNvgIntensity();
        float blackout = getNvgBlackoutAlpha();
        boolean physicalFrameOnly = player != null
                && intensity <= 0.01F
                && mc.options.getCameraType().isFirstPerson()
                && isNvgPhysicallyDown(player);
        if (player == null || mc.options.hideGui || (intensity <= 0.01F && blackout <= 0.01F && !physicalFrameOnly)) {
            return;
        }
        GuiGraphics g = event.getGuiGraphics();
        int w = event.getWindow().getGuiScaledWidth();
        int h = event.getWindow().getGuiScaledHeight();

        if (intensity > 0.01F) {
            ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
            String nvgKey = HelmetStorage.getEquippedNvgKey(helmet);
            if (nvgKey != null) {
                NvgOpticsProfile profile = NvgOpticsProfile.of(nvgKey);
                boolean hasAuxBattery = HelmetStorage.hasModule(helmet, HelmetStorage.SLOT_COUNTERWEIGHT);

                // 若像增强管核心着色器已启用，扫描线/暗角/磷光全由 3D 后处理统一完成；光影包退避时沿用 2D 备用效果
                if (!NvgPhosphorRenderer.isActiveFor(player)) {
                    // 1) 轻量动态光电扫描线（随 intensity 渐入渐出）
                    int scanAlpha = Math.round(profile.fallbackScanAlpha() * intensity);
                    int scanColor = (scanAlpha << 24) | profile.scanColorRgb();
                    int offset = (int) ((System.currentTimeMillis() / 55L) % 3L);
                    for (int y = offset; y < h; y += 3) {
                        g.fill(0, y, w, y + 1, scanColor);
                    }

                    // 2) 现代战争 / 塔科夫风格像增强管开机瞬间过曝与自动门控回落（先于黑框绘制，避免冲淡外部暗角）
                    float bootBloom = Math.min(1.65F, getNvgBootBloom());
                    if (bootBloom > 0.01F) {
                        int bloomAlpha = Math.min(220, Math.round(bootBloom * 128.0F));
                        int bloomColor = (bloomAlpha << 24) | profile.bootBloomRgb();
                        g.fill(0, 0, w, h, bloomColor);
                    }

                    // 3) 光学目镜暗角遮罩（单目支持 经典单目圆孔 / 拟真双目融合 两种模式）
                    if (mc.options.getCameraType().isFirstPerson()) {
                        g.pose().pushPose();
                        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, intensity);
                        if (!profile.isPanoramic()) {
                            drawMonocularVignette(g, w, h, BastionConfig.MONOCULAR_REALISTIC_VIEW.get());
                        } else {
                            drawPanoramicCornerVignette(g, w, h);
                        }
                        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
                        g.pose().popPose();
                    }
                }

                // 4) 左上角极简军工状态标尺
                if (intensity > 0.35F) {
                    int hudAlpha = Math.round(Math.min(1.0F, (intensity - 0.35F) / 0.65F) * 255.0F);
                    boolean aux = HelmetStorage.isAuxPowerActive(helmet);
                    int pct = HelmetStorage.getBatteryPercent(HelmetStorage.getModule(
                            helmet, hasAuxBattery && aux
                                    ? HelmetStorage.SLOT_COUNTERWEIGHT
                                    : HelmetStorage.SLOT_NVG));
                    String modelTag = profile.hudTag();
                    String pwrTag = (aux ? "AUX BATT · " : "INT CELL · ") + pct + "%";
                    int accentRgb = profile.hudAccentRgb();
                    int pwrRgb = pct <= 20
                            ? (((System.currentTimeMillis() / 320L) % 2L == 0L) ? 0xEF4444 : 0xF59E0B)
                            : (aux ? 0x38BDF8 : 0xCBD5E1);
                    int accent = (hudAlpha << 24) | accentRgb;
                    int pwrCol = (hudAlpha << 24) | pwrRgb;
                    int cornerCol = (Math.round(hudAlpha * 0.45F) << 24) | accentRgb;
                    net.minecraft.network.chat.Style hudStyle = net.minecraft.network.chat.Style.EMPTY.withFont(
                            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(TaczBastionMod.MODID, "tactical"));
                    Component modelComp = Component.literal(modelTag).withStyle(hudStyle);
                    Component pwrComp = Component.literal(pwrTag).withStyle(hudStyle);
                    drawOpticalPowerRail(g, 10, 10, pct, hudAlpha, accentRgb);
                    g.pose().pushPose();
                    g.pose().translate(21.0F, 10.0F, 0.0F);
                    g.drawString(mc.font, modelComp, 0, 0, accent, true);
                    g.drawString(mc.font, pwrComp, 0, 11, pwrCol, true);
                    g.pose().popPose();
                    int hudRight = 21 + Math.max(mc.font.width(modelComp), mc.font.width(pwrComp)) + 5;
                    g.fill(hudRight - 4, 10, hudRight, 11, cornerCol);
                    g.fill(hudRight - 1, 10, hudRight, 14, cornerCol);
                    g.fill(hudRight - 4, 29, hudRight, 30, cornerCol);
                    g.fill(hudRight - 1, 26, hudRight, 30, cornerCol);
                }
            }
        } else if (physicalFrameOnly) {
            ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
            String nvgKey = HelmetStorage.getEquippedNvgKey(helmet);
            if (nvgKey != null) {
                NvgOpticsProfile profile = NvgOpticsProfile.of(nvgKey);
                g.pose().pushPose();
                RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
                if (!profile.isPanoramic()) {
                    drawMonocularVignette(g, w, h, BastionConfig.MONOCULAR_REALISTIC_VIEW.get());
                } else {
                    drawPanoramicCornerVignette(g, w, h);
                }
                g.pose().popPose();
            }
        }

        // 5) 眼罩贴脸瞬间的短暂黑屏衔接（先黑再渐变显示夜视仪视角）
        if (blackout > 0.01F && mc.options.getCameraType().isFirstPerson()) {
            int blackAlpha = Math.round(blackout * 255.0F);
            g.fill(0, 0, w, h, blackAlpha << 24);
        }
    }

    private static void drawOpticalPowerRail(GuiGraphics g, int x, int y, int pct, int alpha, int accentRgb) {
        int a = Math.max(0, Math.min(255, alpha));
        int frameCol = (Math.round(a * 0.55F) << 24) | 0x64748B;
        int dimCol = (Math.round(a * 0.28F) << 24) | 0x1E293B;
        int fillRgb = pct > 50 ? accentRgb : (pct > 20 ? 0xF59E0B : 0xEF4444);
        int fillCol = (a << 24) | fillRgb;
        // 极简双像素纵轨微光电池条（去掉粗齿标尺，与右上角 MOHOC 脉冲条对称）
        g.fill(x + 2, y, x + 6, y + 1, frameCol);
        g.fill(x + 2, y + 19, x + 6, y + 20, frameCol);
        int segs = pct <= 0 ? 0 : Math.max(1, Math.min(5, (pct + 19) / 20));
        for (int s = 0; s < 5; s++) {
            int sy0 = y + 15 - s * 3 - s / 2;
            g.fill(x + 3, sy0, x + 5, sy0 + 2, s < segs ? fillCol : dimCol);
        }
    }

    @SubscribeEvent
    public static void onClientLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        holdStartMs = -1L;
        radialOpenedThisHold = false;
        suppressUntilRelease = false;
        animActive = false;
        animStartMs = 0L;
        animTargetOn = false;
        bootFlashStartMs = 0L;
        ignitionTriggeredForCurrentFlip = false;
    }

    private static void drawMonocularVignette(GuiGraphics g, int w, int h, boolean realistic) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        ResourceLocation tex = realistic ? TEX_MONO_REALISTIC_VIGNETTE : TEX_MONO_VIGNETTE;
        if (FILTERED_VIGNETTES.add(tex)) {
            Minecraft.getInstance().getTextureManager().getTexture(tex).setFilter(true, false);
        }
        int side = Math.round(Math.min(w, h) * 1.18F);
        // 拟真双目融合模式下略微左偏（模拟左眼挂单目、右眼瞄准），与着色器 -0.042*Aspect 对齐
        int sqX = (w - side) / 2 + (realistic ? -Math.round(w * 0.042F) : 0);
        int sqY = (h - side) / 2;
        if (sqX > 0) {
            g.blit(tex, 0, 0, sqX, h, 0.0F, 0.0F, 4, 4, 1024, 1024);
        }
        int rightX = sqX + side;
        if (rightX < w) {
            g.blit(tex, rightX, 0, w - rightX, h, 0.0F, 0.0F, 4, 4, 1024, 1024);
        }
        if (sqY > 0) {
            g.blit(tex, Math.max(0, sqX), 0, Math.min(w, side), sqY, 0.0F, 0.0F, 4, 4, 1024, 1024);
            g.blit(tex, Math.max(0, sqX), sqY + side, Math.min(w, side), h - (sqY + side), 0.0F, 0.0F, 4, 4, 1024, 1024);
        }
        g.blit(tex, sqX, sqY, side, side, 0.0F, 0.0F, 1024, 1024, 1024, 1024);
    }

    private static void drawPanoramicCornerVignette(GuiGraphics g, int w, int h) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        if (FILTERED_VIGNETTES.add(TEX_PANO_VIGNETTE)) {
            Minecraft.getInstance().getTextureManager().getTexture(TEX_PANO_VIGNETTE).setFilter(true, false);
        }
        g.blit(TEX_PANO_VIGNETTE, 0, 0, w, h, 0.0F, 0.0F, 1024, 576, 1024, 576);
    }
}
