package com.taczbastion.client;

import com.taczbastion.TaczBastionMod;
import com.taczbastion.client.screen.LinkedDummyConfigScreen;
import com.taczbastion.client.screen.OrdnanceCrateScreen;
import com.taczbastion.client.screen.TacticalWorkbenchScreen;
import com.taczbastion.entity.LinkedDummyConfig;
import com.taczbastion.entity.LinkedDummyTracker;
import com.taczbastion.item.ChestRigItem;
import com.taczbastion.item.PlateCarrierItem;
import com.taczbastion.item.TacticalHelmetItem;
import com.taczbastion.menu.BaseHeldItemMenu;
import com.taczbastion.workbench.TacticalWorkbenchBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 仅客户端执行的 BastionNetwork S2C 处理器隔离类，避免公共网络包类直接加载客户端类。
 */
@Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class BastionClientPacketHandlers {
    private BastionClientPacketHandlers() {
    }

    @SubscribeEvent
    public static void onClientLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        LinkedDummyTracker.setClientBlockedMask(0);
    }

    public static void handleSyncArmorDisplay(int entityId, boolean enabled) {
        ClientVisibilityCache.setVisible(entityId, enabled);
    }

    public static void handleSyncCarrierStack(BaseHeldItemMenu.ContainerTarget target, CompoundTag tag) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        ItemStack targetStack = BaseHeldItemMenu.resolveTargetStack(mc.player, target);
        if (!targetStack.isEmpty() && (targetStack.getItem() instanceof PlateCarrierItem
                || targetStack.getItem() instanceof ChestRigItem
                || targetStack.getItem() instanceof TacticalHelmetItem)) {
            targetStack.setTag(tag == null || tag.isEmpty() ? null : tag.copy());
        }
    }

    public static void handleHeadshotFlinch(
            boolean helmetProtected,
            int hitSideSign,
            boolean triggerFlinch,
            boolean triggerHurtFlash
    ) {
        Minecraft mc = Minecraft.getInstance();
        if (triggerFlinch) {
            ClientForgeEvents.triggerHeadshotFlinch(helmetProtected, hitSideSign);
        }
        if (triggerHurtFlash && mc.player != null) {
            mc.player.hurtTime = 10;
            mc.player.hurtDuration = 10;
        }
    }

    public static void handleOpenLinkedDummyScreen(
            int entityId,
            LinkedDummyConfig config,
            ItemStack helmet,
            ItemStack carrier,
            ItemStack rig
    ) {
        LinkedDummyConfigScreen.openForEntity(entityId, config, helmet, carrier, rig);
    }

    public static void handleLinkedBlockedMask(int mask) {
        LinkedDummyTracker.setClientBlockedMask(mask);
    }

    public static void handleDummyGearUpdate(int entityId, ItemStack helmet, ItemStack carrier, ItemStack rig) {
        LinkedDummyConfigScreen.updateGearIfOpen(entityId, helmet, carrier, rig);
    }

    public static void handleWorkbenchFeedback(int containerId, int craftedCount, boolean success) {
        TacticalWorkbenchScreen.onServerFeedback(containerId, craftedCount, success);
    }

    public static void handleWorkbenchPreview(BlockPos pos, ItemStack stack, float yaw, float pitch, boolean craftPulse) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(pos) instanceof TacticalWorkbenchBlockEntity be) {
            be.applySyncedPreview(stack, yaw, pitch, craftPulse);
        }
    }

    public static void handleOrdnanceCrateFeedback(int containerId, int movedCount, byte action) {
        OrdnanceCrateScreen.onServerFeedback(containerId, movedCount, action);
    }

    public static void handleOpenHeldLinkedDummyScreen(boolean mainHand, LinkedDummyConfig config) {
        LinkedDummyConfigScreen.openForHeldItem(mainHand, config);
    }
}
