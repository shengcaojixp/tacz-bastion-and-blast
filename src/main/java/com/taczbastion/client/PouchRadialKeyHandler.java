package com.taczbastion.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.taczbastion.TaczBastionMod;
import com.taczbastion.client.screen.TacticalPouchRadialScreen;
import com.taczbastion.item.ChestRigItem;
import com.taczbastion.item.HelmetStorage;
import com.taczbastion.item.PlateCarrierItem;
import com.taczbastion.item.PlateCarrierStorage;
import com.taczbastion.item.TacticalHelmetItem;
import com.taczbastion.menu.BaseHeldItemMenu;
import com.taczbastion.util.ArmorSlotHelper;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * 长按 B 呼出战术口袋轮盘的按键监听与长短按分流：
 * - 玩家未穿戴带口袋的防弹衣或弹挂时完全放行，无任何效果；
 * - 穿戴了口袋装备时：短按（< 240ms 松手）补发完整按键给背包模组等；长按（>= 240ms）呼出圆形口袋轮盘且不触发背包。
 */
public final class PouchRadialKeyHandler {
    private static final long HOLD_THRESHOLD_MS = 240L;

    public static final KeyMapping KEY_POUCH_RADIAL = new KeyMapping(
            "key.tacz_bnb.pouch_radial",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_B,
            "key.categories.tacz_bnb"
    );

    private static long holdStartMs = -1L;
    private static boolean triggeredThisHold = false;
    private static boolean replayingSyntheticTap = false;
    private static boolean suppressUntilRelease = false;

    private PouchRadialKeyHandler() {
    }

    /**
     * 由 KeyboardHandlerMixin 在游戏内（无界面打开时）调用。
     * @return true 表示本次按键事件已被拦截（等待判定长短按或已补发）。
     */
    public static boolean onRawKeyPress(
            KeyboardHandler handler,
            long windowPointer,
            int key,
            int scanCode,
            int action,
            int modifiers
    ) {
        if (replayingSyntheticTap) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || windowPointer != mc.getWindow().getWindow()) {
            return false;
        }
        InputConstants.Key boundKey = KEY_POUCH_RADIAL.getKey();
        if (boundKey.getType() != InputConstants.Type.KEYSYM || boundKey.getValue() != key) {
            return false;
        }
        if (mc.screen != null) {
            if (action == GLFW.GLFW_RELEASE && suppressUntilRelease) {
                suppressUntilRelease = false;
                resetHoldState();
            }
            return false;
        }
        if (suppressUntilRelease) {
            if (action == GLFW.GLFW_RELEASE) {
                suppressUntilRelease = false;
                resetHoldState();
            }
            return true;
        }
        if (collectOptions(mc.player).isEmpty()) {
            resetHoldState();
            return false;
        }

        if (action == GLFW.GLFW_PRESS) {
            holdStartMs = Util.getMillis();
            triggeredThisHold = false;
            return true;
        }
        if (action == GLFW.GLFW_REPEAT) {
            return holdStartMs >= 0L;
        }
        if (action == GLFW.GLFW_RELEASE && holdStartMs >= 0L) {
            boolean wasTriggered = triggeredThisHold;
            resetHoldState();
            if (!wasTriggered) {
                replayingSyntheticTap = true;
                try {
                    handler.keyPress(windowPointer, key, scanCode, GLFW.GLFW_PRESS, modifiers);
                    handler.keyPress(windowPointer, key, scanCode, GLFW.GLFW_RELEASE, modifiers);
                } finally {
                    replayingSyntheticTap = false;
                }
            }
            return true;
        }
        return false;
    }

    public static boolean isReplayingSyntheticTap() {
        return replayingSyntheticTap;
    }

    private static void resetHoldState() {
        holdStartMs = -1L;
        triggeredThisHold = false;
    }

    @Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModBusEvents {
        @SubscribeEvent
        public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
            event.register(KEY_POUCH_RADIAL);
        }
    }

    @Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
    public static final class ForgeBusEvents {
        @SubscribeEvent
        public static void onClientTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) {
                return;
            }
            Minecraft mc = Minecraft.getInstance();
            Player player = mc.player;
            InputConstants.Key key = KEY_POUCH_RADIAL.getKey();
            boolean keyDown = key.getType() == InputConstants.Type.KEYSYM
                    ? InputConstants.isKeyDown(mc.getWindow().getWindow(), key.getValue())
                    : KEY_POUCH_RADIAL.isDown();
            if (suppressUntilRelease && !keyDown) {
                suppressUntilRelease = false;
            }
            if (player == null || mc.screen != null) {
                resetHoldState();
                return;
            }
            if (holdStartMs < 0L || triggeredThisHold) {
                return;
            }

            if (!keyDown) {
                resetHoldState();
                return;
            }

            if (Util.getMillis() - holdStartMs >= HOLD_THRESHOLD_MS) {
                List<TacticalPouchRadialScreen.PouchOption> options = collectOptions(player);
                if (!options.isEmpty()) {
                    triggeredThisHold = true;
                    suppressUntilRelease = true;
                    mc.setScreen(new TacticalPouchRadialScreen(options, key));
                } else {
                    resetHoldState();
                }
            }
        }

        @SubscribeEvent
        public static void onClientLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
            resetHoldState();
            suppressUntilRelease = false;
            replayingSyntheticTap = false;
        }
    }

    private static List<TacticalPouchRadialScreen.PouchOption> collectOptions(Player player) {
        List<TacticalPouchRadialScreen.PouchOption> options = new ArrayList<>(3);
        ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
        if (helmet.getItem() instanceof TacticalHelmetItem th && th.supportsRefit()) {
            int installed = 0;
            int total = th.getSupportedSlotCount();
            for (int i = 0; i < HelmetStorage.TOTAL_SLOTS; i++) {
                if (th.supportsSlot(i) && !HelmetStorage.getModule(helmet, i).isEmpty()) {
                    installed++;
                }
            }
            options.add(new TacticalPouchRadialScreen.PouchOption(
                    BaseHeldItemMenu.ContainerTarget.EQUIPPED_HELMET,
                    helmet,
                    Component.translatable("gui.tacz_bnb.radial.helmet_refit"),
                    installed,
                    total
            ));
        }
        ItemStack rig = ArmorSlotHelper.getEquippedChestRig(player);
        if (rig.getItem() instanceof ChestRigItem rigItem) {
            int filled = Integer.bitCount(PlateCarrierStorage.getRigPouchFillMask(rig));
            options.add(new TacticalPouchRadialScreen.PouchOption(
                    BaseHeldItemMenu.ContainerTarget.EQUIPPED_CHEST_RIG,
                    rig,
                    Component.translatable("gui.tacz_bnb.radial.chest_rig_pouch"),
                    filled,
                    rigItem.getPouchSlots()
            ));
        }
        ItemStack carrier = ArmorSlotHelper.getEquippedCarrier(player);
        if (carrier.getItem() instanceof PlateCarrierItem pc && (pc.getPouchSlots() > 0 || pc.getBackpackSlots() > 0)) {
            int filled = Integer.bitCount(PlateCarrierStorage.getCarrierPouchFillMask(carrier))
                    + PlateCarrierStorage.getCarrierBackpackFilledCount(carrier);
            int total = pc.getPouchSlots() + pc.getBackpackSlots();
            options.add(new TacticalPouchRadialScreen.PouchOption(
                    BaseHeldItemMenu.ContainerTarget.EQUIPPED_CARRIER,
                    carrier,
                    Component.translatable("gui.tacz_bnb.radial.carrier_pouch"),
                    filled,
                    total
            ));
        }
        return options;
    }
}
