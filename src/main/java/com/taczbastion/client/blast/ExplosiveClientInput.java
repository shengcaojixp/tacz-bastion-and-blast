package com.taczbastion.client.blast;

import com.taczbastion.TaczBastionMod;
import com.taczbastion.blast.BlastNetwork;
import com.taczbastion.blast.DefusePliersItem;
import com.taczbastion.blast.DetonatorItem;
import com.taczbastion.blast.EntrenchingShovelItem;
import com.taczbastion.blast.ExplosiveRaycastHelper;
import com.taczbastion.blast.PlacedExplosiveEntity;
import com.taczbastion.blast.TripwireKitItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/**
 * 二期爆破工具客户端输入拦截：
 * - 潜行 + 无线起爆器左键：切换「齐爆 / 单爆」模式；
 * - 潜行 + 拌线套件左键：撤回上一个拐角锚点；
 * - 手持排爆钳右键长按瞄准已布设炸药/绊线：发起与维持安全排爆；
 * - 手持工兵铲右键长按瞄准地面炸药/地雷：挖土掩埋隐蔽或起土露出。
 */
@Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ExplosiveClientInput {
    private static boolean localDefusing = false;
    private static boolean localDigging = false;

    private ExplosiveClientInput() {
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onMouseButtonPre(InputEvent.MouseButton.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !player.isAlive() || player.isSpectator()) {
            return;
        }
        int button = event.getButton();
        int action = event.getAction();

        // 1. 起爆器：潜行左键切换齐爆 / 单爆
        if (mc.screen == null && button == GLFW.GLFW_MOUSE_BUTTON_LEFT && action == GLFW.GLFW_PRESS
                && player.isShiftKeyDown()
                && (player.getMainHandItem().getItem() instanceof DetonatorItem
                || player.getOffhandItem().getItem() instanceof DetonatorItem)) {
            BlastNetwork.sendDetonatorToggleMode();
            event.setCanceled(true);
            return;
        }

        // 1.5 通用拌线套件：潜行左键撤回上一个锚点 / 拐角桩（支持主副手）
        net.minecraft.world.item.ItemStack mainKit = player.getMainHandItem();
        net.minecraft.world.item.ItemStack offKit = player.getOffhandItem();
        boolean hasPendingKit = (mainKit.getItem() instanceof TripwireKitItem && TripwireKitItem.hasPendingAnchor(mainKit))
                || (offKit.getItem() instanceof TripwireKitItem && TripwireKitItem.hasPendingAnchor(offKit));
        if (mc.screen == null && button == GLFW.GLFW_MOUSE_BUTTON_LEFT && action == GLFW.GLFW_PRESS
                && player.isShiftKeyDown()
                && hasPendingKit) {
            BlastNetwork.sendTripwireUndo();
            event.setCanceled(true);
            return;
        }

        // 2. 排爆钳与工兵铲：右键长按开始 / 松开取消
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            if (action == GLFW.GLFW_PRESS && mc.screen == null) {
                if (player.getMainHandItem().getItem() instanceof DefusePliersItem) {
                    Entity target = ExplosiveRaycastHelper.findAimedTarget(player, 3.8D);
                    if (target != null) {
                        BlastNetwork.sendDefuseAction((byte) 0, target.getId());
                        localDefusing = true;
                        event.setCanceled(true);
                    }
                } else if (player.getMainHandItem().getItem() instanceof EntrenchingShovelItem) {
                    Entity target = ExplosiveRaycastHelper.findAimedExplosive(player, 4.0D);
                    if (target instanceof PlacedExplosiveEntity) {
                        BlastNetwork.sendEntrenchAction((byte) 0, target.getId());
                        localDigging = true;
                        event.setCanceled(true);
                    }
                }
            } else if (action == GLFW.GLFW_RELEASE) {
                if (localDefusing) {
                    stopLocalDefusing();
                }
                if (localDigging) {
                    stopLocalDigging();
                }
            }
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || (!localDefusing && !localDigging)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        boolean baseHold = player != null
                && player.isAlive()
                && mc.screen == null
                && GLFW.glfwGetMouseButton(mc.getWindow().getWindow(), GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;
        if (localDefusing && !(baseHold && player.getMainHandItem().getItem() instanceof DefusePliersItem)) {
            stopLocalDefusing();
        }
        if (localDigging && !(baseHold && player.getMainHandItem().getItem() instanceof EntrenchingShovelItem)) {
            stopLocalDigging();
        }
    }

    public static void resetLocalState() {
        localDefusing = false;
        localDigging = false;
        EntrenchAnimController.clear();
        ExplosiveClientOverlay.clearDefuseProgress();
        ExplosiveClientOverlay.clearDigProgress();
    }

    @SubscribeEvent
    public static void onClientLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        resetLocalState();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            resetLocalState();
        }
    }

    private static void stopLocalDefusing() {
        localDefusing = false;
        ExplosiveClientOverlay.clearDefuseProgress();
        if (Minecraft.getInstance().getConnection() != null) {
            BlastNetwork.sendDefuseAction((byte) 1, 0);
        }
    }

    private static void stopLocalDigging() {
        localDigging = false;
        EntrenchAnimController.clear();
        ExplosiveClientOverlay.clearDigProgress();
        if (Minecraft.getInstance().getConnection() != null) {
            BlastNetwork.sendEntrenchAction((byte) 1, 0);
        }
    }
}
