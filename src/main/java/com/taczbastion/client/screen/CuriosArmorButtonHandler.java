package com.taczbastion.client.screen;

import com.taczbastion.TaczBastionMod;
import com.taczbastion.armor.ArmorVisibilityState;
import com.taczbastion.client.ClientVisibilityCache;
import com.taczbastion.compat.CuriosClientCompat;
import com.taczbastion.compat.CuriosCompat;
import com.taczbastion.network.BastionNetwork;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 在 Curios 饰品栏界面添加“战术显示: 开/关”按钮，供玩家自主控制是否渲染本模组装备并覆盖隐藏其他护甲
 */
@Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class CuriosArmorButtonHandler {
    private static final int BTN_WIDTH = 74;
    private static final int BTN_HEIGHT = 16;

    private CuriosArmorButtonHandler() {
    }

    @SubscribeEvent
    public static void onScreenInit(ScreenEvent.Init.Post event) {
        if (!CuriosCompat.isLoaded()) {
            return;
        }
        Screen screen = event.getScreen();
        if (CuriosClientCompat.isCuriosScreen(screen)) {
            event.addListener(new TacticalDisplayToggleButton(screen));
        }
    }

    @SubscribeEvent
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientVisibilityCache.clear();
    }

    private static Component buildLabel(boolean enabled) {
        return Component.translatable(
                enabled ? "gui.tacz_bnb.armor_display.on" : "gui.tacz_bnb.armor_display.off"
        ).withStyle(enabled ? ChatFormatting.GREEN : ChatFormatting.GRAY);
    }

    private static void toggleCurrentPlayerDisplay() {
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        boolean nextState = !ArmorVisibilityState.isTacticalDisplayEnabled(player);
        ClientVisibilityCache.setVisible(player.getId(), nextState);
        BastionNetwork.CHANNEL.sendToServer(new BastionNetwork.C2SToggleArmorDisplayPacket(nextState));
    }

    private static final class TacticalDisplayToggleButton extends Button {
        private final Screen parent;

        private TacticalDisplayToggleButton(Screen parent) {
            super(
                    CuriosClientCompat.getToggleButtonX(parent, BTN_WIDTH),
                    CuriosClientCompat.getToggleButtonY(parent),
                    BTN_WIDTH,
                    BTN_HEIGHT,
                    buildLabel(isLocalEnabled()),
                    btn -> toggleCurrentPlayerDisplay(),
                    DEFAULT_NARRATION
            );
            this.parent = parent;
            this.setTooltip(Tooltip.create(Component.translatable("tooltip.tacz_bnb.armor_display_toggle")));
        }

        @Override
        public void playDownSound(SoundManager handler) {
            TacticalUiSounds.playButtonToggle(handler, isLocalEnabled() ? 0.92F : 1.08F);
        }

        @Override
        protected void renderWidget(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
            this.setX(CuriosClientCompat.getToggleButtonX(parent, BTN_WIDTH));
            this.setY(CuriosClientCompat.getToggleButtonY(parent));
            this.setMessage(buildLabel(isLocalEnabled()));
            super.renderWidget(guiGraphics, mouseX, mouseY, partialTick);
        }
    }

    private static boolean isLocalEnabled() {
        Player player = Minecraft.getInstance().player;
        return player == null || ArmorVisibilityState.isTacticalDisplayEnabled(player);
    }
}
