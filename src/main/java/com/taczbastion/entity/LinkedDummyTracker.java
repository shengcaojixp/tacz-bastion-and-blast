package com.taczbastion.entity;

import com.taczbastion.TaczBastionMod;
import com.taczbastion.network.BastionNetwork;
import com.taczbastion.util.ArmorSlotHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 痛感链接测试人偶全局追踪器：
 * 1. 维护服务端已放置的链接人偶索引；
 * 2. 执行“绑定者 vs 链接人偶”的同槽位装备互斥校验与提示；
 * 3. 当绑定者未穿戴某槽位护具时，允许继承链接人偶身上对应护具的弹道/防破片减伤效果。
 */
@Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class LinkedDummyTracker {
    public static final int MASK_HELMET = 1 << 0;
    public static final int MASK_CARRIER = 1 << 1;
    public static final int MASK_CHEST_RIG = 1 << 2;

    private static final Map<UUID, BallisticDummyEntity> ACTIVE_LINKED_DUMMIES = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_WARN_MS = new ConcurrentHashMap<>();
    private static volatile int clientBlockedMask = 0;

    private LinkedDummyTracker() {
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        ACTIVE_LINKED_DUMMIES.clear();
        LAST_WARN_MS.clear();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof Level level && !level.isClientSide) {
            ACTIVE_LINKED_DUMMIES.entrySet().removeIf(entry -> {
                BallisticDummyEntity dummy = entry.getValue();
                return dummy == null || dummy.level() == level || dummy.isRemoved();
            });
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            syncBlockedMaskForPlayer(sp);
        }
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            syncBlockedMaskForPlayer(sp);
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() != null) {
            LAST_WARN_MS.remove(event.getEntity().getUUID());
        }
    }

    public static void setClientBlockedMask(int mask) {
        clientBlockedMask = mask;
    }

    public static boolean isClientSlotBlocked(String slotId) {
        int bit = slotBit(slotId);
        return bit != 0 && (clientBlockedMask & bit) != 0;
    }

    public static int slotBit(String slotId) {
        if (ArmorSlotHelper.SLOT_HELMET.equals(slotId)) {
            return MASK_HELMET;
        }
        if (ArmorSlotHelper.SLOT_CARRIER.equals(slotId)) {
            return MASK_CARRIER;
        }
        if (ArmorSlotHelper.SLOT_CHEST_RIG.equals(slotId)) {
            return MASK_CHEST_RIG;
        }
        return 0;
    }

    public static void register(BallisticDummyEntity dummy) {
        if (dummy == null || dummy.level().isClientSide) {
            return;
        }
        if (dummy.isLinkedMode() && dummy.isAlive()) {
            ACTIVE_LINKED_DUMMIES.put(dummy.getUUID(), dummy);
        } else {
            ACTIVE_LINKED_DUMMIES.remove(dummy.getUUID());
        }
    }

    public static void unregister(BallisticDummyEntity dummy) {
        if (dummy == null || dummy.level().isClientSide) {
            return;
        }
        ACTIVE_LINKED_DUMMIES.remove(dummy.getUUID());
        UUID targetUuid = dummy.getLinkConfig().targetUuid();
        if (targetUuid != null && dummy.getServer() != null) {
            ServerPlayer target = dummy.getServer().getPlayerList().getPlayer(targetUuid);
            if (target != null) {
                syncBlockedMaskForPlayer(target);
            }
        }
    }

    public static @Nullable BallisticDummyEntity findBoundDummyWithSlot(
            UUID targetPlayerUuid,
            String slotId,
            @Nullable UUID excludeDummyUuid
    ) {
        return findBoundDummyWithSlot(null, targetPlayerUuid, slotId, excludeDummyUuid);
    }

    public static @Nullable BallisticDummyEntity findBoundDummyWithSlot(
            @Nullable MinecraftServer server,
            UUID targetPlayerUuid,
            String slotId,
            @Nullable UUID excludeDummyUuid
    ) {
        if (targetPlayerUuid == null) {
            return null;
        }
        Iterator<Map.Entry<UUID, BallisticDummyEntity>> it = ACTIVE_LINKED_DUMMIES.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, BallisticDummyEntity> entry = it.next();
            BallisticDummyEntity dummy = entry.getValue();
            if (dummy == null || !dummy.isAlive() || dummy.isRemoved() || !dummy.isLinkedMode()) {
                it.remove();
                continue;
            }
            if (server != null && dummy.level().getServer() != server) {
                continue;
            }
            if (excludeDummyUuid != null && excludeDummyUuid.equals(dummy.getUUID())) {
                continue;
            }
            UUID bound = dummy.getLinkConfig().targetUuid();
            if (targetPlayerUuid.equals(bound) && !getGearInSlot(dummy, slotId).isEmpty()) {
                return dummy;
            }
        }
        return null;
    }

    public static ItemStack getGearInSlot(LivingEntity entity, String slotId) {
        if (entity == null) {
            return ItemStack.EMPTY;
        }
        if (ArmorSlotHelper.SLOT_HELMET.equals(slotId)) {
            return ArmorSlotHelper.getEquippedHelmet(entity);
        }
        if (ArmorSlotHelper.SLOT_CARRIER.equals(slotId)) {
            return ArmorSlotHelper.getEquippedCarrier(entity);
        }
        if (ArmorSlotHelper.SLOT_CHEST_RIG.equals(slotId)) {
            return ArmorSlotHelper.getEquippedChestRig(entity);
        }
        return ItemStack.EMPTY;
    }

    public static int computeBlockedMask(ServerPlayer player) {
        if (player == null) {
            return 0;
        }
        int mask = 0;
        UUID pid = player.getUUID();
        MinecraftServer server = player.getServer();
        if (findBoundDummyWithSlot(server, pid, ArmorSlotHelper.SLOT_HELMET, null) != null) {
            mask |= MASK_HELMET;
        }
        if (findBoundDummyWithSlot(server, pid, ArmorSlotHelper.SLOT_CARRIER, null) != null) {
            mask |= MASK_CARRIER;
        }
        if (findBoundDummyWithSlot(server, pid, ArmorSlotHelper.SLOT_CHEST_RIG, null) != null) {
            mask |= MASK_CHEST_RIG;
        }
        return mask;
    }

    public static void syncBlockedMaskForPlayer(@Nullable ServerPlayer player) {
        if (player == null) {
            return;
        }
        BastionNetwork.sendLinkedBlockedMask(player, computeBlockedMask(player));
    }

    public static void syncBlockedMaskByUuid(@Nullable MinecraftServer server, @Nullable UUID playerUuid) {
        if (server == null || playerUuid == null) {
            return;
        }
        ServerPlayer player = server.getPlayerList().getPlayer(playerUuid);
        if (player != null) {
            syncBlockedMaskForPlayer(player);
        }
    }

    public static boolean isPlayerSlotBlockedByDummy(LivingEntity entity, String slotId) {
        if (entity == null) {
            return false;
        }
        if (entity.level().isClientSide) {
            return isClientSlotBlocked(slotId);
        }
        if (entity instanceof ServerPlayer sp) {
            return findBoundDummyWithSlot(sp.getServer(), sp.getUUID(), slotId, null) != null;
        }
        return false;
    }

    public static void warnPlayerBlocked(Player player, String slotId) {
        if (player == null || player.level().isClientSide) {
            return;
        }
        long now = System.currentTimeMillis();
        Long last = LAST_WARN_MS.get(player.getUUID());
        if (last != null && now - last < 1200L) {
            return;
        }
        LAST_WARN_MS.put(player.getUUID(), now);
        String slotKey = switch (slotId) {
            case ArmorSlotHelper.SLOT_HELMET -> "curios.identifier.tactical_helmet";
            case ArmorSlotHelper.SLOT_CARRIER -> "curios.identifier.plate_carrier";
            case ArmorSlotHelper.SLOT_CHEST_RIG -> "curios.identifier.chest_rig";
            default -> slotId;
        };
        player.displayClientMessage(
                Component.translatable("message.tacz_bnb.linked_dummy.player_slot_blocked",
                                Component.translatable(slotKey))
                        .withStyle(ChatFormatting.RED),
                true
        );
    }

    /**
     * 解析受击者实际生效的头盔持有者（本人优先，未穿戴时回退到其绑定的痛感链接人偶）。
     */
    public static LivingEntity resolveEffectiveHelmetOwner(LivingEntity victim) {
        if (!ArmorSlotHelper.getEquippedHelmet(victim).isEmpty()) {
            return victim;
        }
        if (victim instanceof ServerPlayer sp) {
            BallisticDummyEntity dummy = findBoundDummyWithSlot(sp.getServer(), sp.getUUID(), ArmorSlotHelper.SLOT_HELMET, null);
            if (dummy != null) {
                return dummy;
            }
        }
        return victim;
    }

    /**
     * 解析受击者实际生效的防弹衣持有者（本人优先，未穿戴时回退到其绑定的痛感链接人偶）。
     */
    public static LivingEntity resolveEffectiveCarrierOwner(LivingEntity victim) {
        if (!ArmorSlotHelper.getEquippedCarrier(victim).isEmpty()) {
            return victim;
        }
        if (victim instanceof ServerPlayer sp) {
            BallisticDummyEntity dummy = findBoundDummyWithSlot(sp.getServer(), sp.getUUID(), ArmorSlotHelper.SLOT_CARRIER, null);
            if (dummy != null) {
                return dummy;
            }
        }
        return victim;
    }
}
