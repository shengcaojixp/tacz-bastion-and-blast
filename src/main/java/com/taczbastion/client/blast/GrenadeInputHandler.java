package com.taczbastion.client.blast;

import com.mojang.blaze3d.platform.InputConstants;
import com.taczbastion.TaczBastionMod;
import com.taczbastion.blast.BlastNetwork;
import com.taczbastion.blast.ExplosiveRaycastHelper;
import com.taczbastion.blast.GrenadeItem;
import com.taczbastion.blast.GrenadePouchBridge;
import com.taczbastion.blast.GrenadeSpec;
import com.taczbastion.blast.TripwireEntity;
import com.taczbastion.client.NvgClientHandler;
import com.taczbastion.item.BallisticPlateItem;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * 投掷物客户端输入调度：
 * 1. `X` 键短按（< 220ms）触发快捷投掷（按 弹挂副包 -> 防弹衣携行袋 -> 背包 优先级抽取当前选定投掷物）；
 *    `X` 键长按（>= 220ms）呼出战术投掷物轮盘（GrenadeRadialScreen）；
 * 2. 手持 GrenadeItem 时拦截鼠标左右键与交互事件：
 *    - 按住左键 = 高抛蓄力，按住右键 = 低手滚动蓄力；
 *    - 蓄力稳持态按下另一鼠标键或 `R` 键 = 弹飞保险握片开始温雷（松手即投）；
 *    - 松开主按住键 = 投出。
 */
public final class GrenadeInputHandler {
    private static final long RADIAL_HOLD_THRESHOLD_MS = 220L;

    public static final KeyMapping KEY_QUICK_THROW = new KeyMapping(
            "key.tacz_bnb.quick_throw",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_X,
            "key.categories.tacz_bnb"
    );

    @Nullable
    private static String selectedGrenadeId = null;
    private static long holdStartMs = -1L;
    private static boolean radialOpenedThisHold = false;
    private static boolean suppressUntilRelease = false;

    private GrenadeInputHandler() {
    }

    @Nullable
    public static String getSelectedGrenadeId() {
        return selectedGrenadeId;
    }

    public static void setSelectedGrenadeId(@Nullable String grenadeId) {
        selectedGrenadeId = grenadeId;
    }

    /**
     * 由 KeyboardHandlerMixin 转发原始键盘事件：
     * - 负责 `X` 键长短按分流（短按快捷投掷 / 长按开轮盘）；
     * - 手持投掷物稳持态拦截 `R` 键触发弹飞握片温雷。
     */
    public static boolean onRawKeyPress(long windowPointer, int key, int action) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || windowPointer != mc.getWindow().getWindow()) {
            return false;
        }

        // 手持投掷物蓄力态按 R 弹出保险握片开始温雷
        if (mc.screen == null && key == GLFW.GLFW_KEY_R && GrenadeAnimController.isHoldingGrenadeCharge()) {
            if (action == GLFW.GLFW_PRESS) {
                GrenadeAnimController.triggerReleaseSpoon(player);
            }
            return true;
        }

        InputConstants.Key boundKey = KEY_QUICK_THROW.getKey();
        if (boundKey.getType() != InputConstants.Type.KEYSYM || boundKey.getValue() != key) {
            return false;
        }

        if (mc.screen != null || player.isSpectator()) {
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
            resetHoldState();
            if (!opened) {
                triggerQuickThrow(player);
            }
            return true;
        }
        return false;
    }

    public static void triggerQuickThrow(LocalPlayer player) {
        if (player == null || !player.isAlive() || player.isSpectator()) {
            return;
        }
        if (!GrenadeAnimController.isIdle() || isBusyWithOtherFirstPersonAnim(player)) {
            return;
        }
        GrenadePouchBridge.GrenadeSummary preferred = GrenadePouchBridge.findPreferred(player, selectedGrenadeId);
        if (preferred == null) {
            selectedGrenadeId = null;
            notifyNoGrenade(player);
            return;
        }
        selectedGrenadeId = preferred.grenadeId();
        GrenadeAnimController.startQuickThrow(player, preferred);
    }

    private static void notifyNoGrenade(LocalPlayer player) {
        player.playSound(SoundEvents.DISPENSER_FAIL, 0.35F, 1.65F);
        player.displayClientMessage(Component.translatable("hud.tacz_bnb.grenade.none"), true);
    }

    private static boolean isBusyWithOtherFirstPersonAnim(LocalPlayer player) {
        if (NvgClientHandler.isFlippingNvg()) {
            return true;
        }
        return player.isUsingItem() && player.getUseItem().getItem() instanceof BallisticPlateItem;
    }

    private static void resetHoldState() {
        holdStartMs = -1L;
        radialOpenedThisHold = false;
    }

    @Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModBusEvents {
        @SubscribeEvent
        public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
            event.register(KEY_QUICK_THROW);
        }
    }

    @Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
    public static final class ForgeBusEvents {
        @SubscribeEvent
        public static void onClientTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) {
                return;
            }
            GrenadeAnimController.tickClient();

            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            InputConstants.Key boundKey = KEY_QUICK_THROW.getKey();
            boolean keyDown = boundKey.getType() == InputConstants.Type.KEYSYM
                    ? InputConstants.isKeyDown(mc.getWindow().getWindow(), boundKey.getValue())
                    : KEY_QUICK_THROW.isDown();
            if (suppressUntilRelease && !keyDown) {
                suppressUntilRelease = false;
            }
            if (player == null || mc.screen != null) {
                resetHoldState();
                return;
            }

            // 1) 长按 X (>= 220ms) 呼出投掷物选择轮盘
            if (holdStartMs >= 0L && !radialOpenedThisHold) {
                if (!keyDown) {
                    resetHoldState();
                } else if (Util.getMillis() - holdStartMs >= RADIAL_HOLD_THRESHOLD_MS) {
                    radialOpenedThisHold = true;
                    suppressUntilRelease = true;
                    while (KEY_QUICK_THROW.consumeClick()) {
                        // 清空残留按键点击计数
                    }
                    List<GrenadePouchBridge.GrenadeSummary> summaries = GrenadePouchBridge.collectSummaries(player);
                    if (summaries.isEmpty()) {
                        selectedGrenadeId = null;
                        notifyNoGrenade(player);
                    } else {
                        mc.setScreen(new GrenadeRadialScreen(summaries, boundKey, selectedGrenadeId));
                    }
                }
            }

            // 非键盘绑定（如绑定到鼠标侧键）回退为快捷投掷
            while (KEY_QUICK_THROW.consumeClick()) {
                triggerQuickThrow(player);
            }

            // 2) 兜底检测手持蓄力期间鼠标主按键松开（防焦点丢失或事件被其他界面吞掉导致卡手）
            if (GrenadeAnimController.isHoldingGrenadeCharge()) {
                int primaryBtn = GrenadeAnimController.isUnderhand()
                        ? GLFW.GLFW_MOUSE_BUTTON_RIGHT
                        : GLFW.GLFW_MOUSE_BUTTON_LEFT;
                if (GLFW.glfwGetMouseButton(mc.getWindow().getWindow(), primaryBtn) != GLFW.GLFW_PRESS) {
                    GrenadeAnimController.requestReleaseThrow(player);
                }
            }
        }

        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public static void onMouseButtonPre(InputEvent.MouseButton.Pre event) {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            if (player == null || mc.screen != null || !player.isAlive() || player.isSpectator()) {
                return;
            }
            int button = event.getButton();
            if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT && button != GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
                return;
            }

            // 快捷投掷动作期间屏蔽枪械/物品左右键误触发
            if (GrenadeAnimController.isQuickThrowMode()) {
                if (event.getAction() == GLFW.GLFW_PRESS) {
                    event.setCanceled(true);
                }
                return;
            }

            // 已处于手持投掷物蓄力态：处理另一键弹握片温雷或主按键松开投掷
            if (GrenadeAnimController.isHoldingGrenadeCharge()) {
                boolean isPrimary = (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GrenadeAnimController.isUnderhand();
                if (event.getAction() == GLFW.GLFW_PRESS && !isPrimary) {
                    GrenadeAnimController.triggerReleaseSpoon(player);
                    event.setCanceled(true);
                } else if (event.getAction() == GLFW.GLFW_RELEASE && isPrimary) {
                    GrenadeAnimController.requestReleaseThrow(player);
                    event.setCanceled(true);
                } else if (event.getAction() == GLFW.GLFW_PRESS) {
                    event.setCanceled(true);
                }
                return;
            }

            // 主手持 GrenadeItem：优先检查是否对准未挂雷绊线，否则左键高抛 / 右键低滚蓄力
            if (!(player.getMainHandItem().getItem() instanceof GrenadeItem)) {
                return;
            }
            if (event.getAction() == GLFW.GLFW_PRESS) {
                if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
                    TripwireEntity tw = ExplosiveRaycastHelper.findAimedUnloadedTripwire(player, 4.2D);
                    if (tw != null) {
                        BlastNetwork.sendLoadTripwireToServer(tw.getId());
                        player.swing(InteractionHand.MAIN_HAND);
                        event.setCanceled(true);
                        return;
                    }
                }
                if (!GrenadeAnimController.isIdle() || isBusyWithOtherFirstPersonAnim(player)) {
                    event.setCanceled(true);
                    return;
                }
                GrenadeSpec spec = GrenadeSpec.of(player.getMainHandItem());
                if (spec != null) {
                    boolean isUnderhand = (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT);
                    if (GrenadeAnimController.startHeldCharge(player, spec, player.getInventory().selected, isUnderhand)) {
                        selectedGrenadeId = spec.id();
                        event.setCanceled(true);
                    }
                }
            }
        }

        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public static void onInteractionKeyTriggered(InputEvent.InteractionKeyMappingTriggered event) {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            if (player == null || mc.screen != null) {
                return;
            }
            if (GrenadeAnimController.isQuickThrowMode()
                    || GrenadeAnimController.isHoldingGrenadeCharge()
                    || player.getMainHandItem().getItem() instanceof GrenadeItem) {
                if (event.isAttack() || event.isUseItem()) {
                    event.setCanceled(true);
                    event.setSwingHand(false);
                }
            }
        }

        @SubscribeEvent
        public static void onClientLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
            GrenadeAnimController.clearAll();
            resetHoldState();
            suppressUntilRelease = false;
            selectedGrenadeId = null;
        }

        @SubscribeEvent
        public static void onLevelUnload(LevelEvent.Unload event) {
            if (event.getLevel().isClientSide()) {
                GrenadeAnimController.clearAll();
                resetHoldState();
                suppressUntilRelease = false;
            }
        }
    }
}
