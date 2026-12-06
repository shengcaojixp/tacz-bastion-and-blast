package com.taczbastion.armor;

import com.taczbastion.TaczBastionMod;
import com.taczbastion.network.BastionNetwork;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 玩家登录、重生、切换维度及进入其他玩家视野时，自动同步“战术护甲显隐开关”状态
 */
@Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class PlayerVisibilityEvents {
    private PlayerVisibilityEvents() {
    }

    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            BastionNetwork.syncToTrackingAndSelf(serverPlayer);
        }
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            BastionNetwork.syncToTrackingAndSelf(serverPlayer);
        }
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            BastionNetwork.syncToTrackingAndSelf(serverPlayer);
        }
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof ServerPlayer targetPlayer
                && event.getEntity() instanceof ServerPlayer watcher) {
            BastionNetwork.syncTargetToWatcher(targetPlayer, watcher);
        }
    }
}
