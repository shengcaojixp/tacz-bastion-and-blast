package com.taczbastion.blast;

import com.taczbastion.TaczBastionMod;
import com.taczbastion.registry.ModSounds;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * 服务端战术排爆管理器：
 * 处理玩家使用 {@link DefusePliersItem} 长按右键拆弹进度、距离/持械校验与安全回收返还物品。
 */
@Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DefuseServerManager {
    private static final double MAX_START_RANGE = 4.2D;
    private static final double MAX_HOLD_RANGE = 4.5D;

    private static final class DefuseSession {
        final int targetEntityId;
        final int totalTicks;
        final String labelKey;
        int progressTicks = 0;

        DefuseSession(int targetEntityId, int totalTicks, String labelKey) {
            this.targetEntityId = targetEntityId;
            this.totalTicks = Math.max(10, totalTicks);
            this.labelKey = labelKey;
        }
    }

    private static final Map<UUID, DefuseSession> SESSIONS = new HashMap<>();

    private DefuseServerManager() {
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        SESSIONS.clear();
    }

    public static void startDefuse(ServerPlayer player, int targetEntityId) {
        if (player == null || !player.isAlive() || player.isSpectator()) {
            return;
        }
        if (!(player.getMainHandItem().getItem() instanceof DefusePliersItem)) {
            return;
        }
        Entity target = player.level().getEntity(targetEntityId);
        if (target == null || !target.isAlive() || !isWithinRange(player, target, MAX_START_RANGE)) {
            return;
        }
        int totalTicks;
        String labelKey;
        if (target instanceof PlacedExplosiveEntity exp) {
            OrdnanceSpec spec = exp.getSpec();
            totalTicks = exp.isBuried()
                    ? Math.max(20, Math.round(spec.defuseTicks() * 1.65F))
                    : Math.max(15, spec.defuseTicks());
            labelKey = spec.translationKey();
        } else if (target instanceof TripwireEntity) {
            totalTicks = 20;
            labelKey = "item.tacz_bnb.tool_tripwire_kit";
        } else {
            return;
        }
        SESSIONS.put(player.getUUID(), new DefuseSession(targetEntityId, totalTicks, labelKey));
        BlastNetwork.sendDefuseProgress(player, targetEntityId, 0, totalTicks, labelKey);
    }

    public static void cancelDefuse(ServerPlayer player) {
        if (player == null) {
            return;
        }
        if (SESSIONS.remove(player.getUUID()) != null) {
            BlastNetwork.sendDefuseProgress(player, 0, 0, 0, "");
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || SESSIONS.isEmpty()) {
            return;
        }
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            SESSIONS.clear();
            return;
        }
        Iterator<Map.Entry<UUID, DefuseSession>> it = SESSIONS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, DefuseSession> entry = it.next();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || !player.isAlive() || player.isSpectator()) {
                it.remove();
                continue;
            }
            ItemStack mainHand = player.getMainHandItem();
            if (!(mainHand.getItem() instanceof DefusePliersItem)) {
                it.remove();
                BlastNetwork.sendDefuseProgress(player, 0, 0, 0, "");
                continue;
            }
            DefuseSession session = entry.getValue();
            Entity target = player.level().getEntity(session.targetEntityId);
            if (target == null || !target.isAlive() || !isWithinRange(player, target, MAX_HOLD_RANGE)) {
                it.remove();
                BlastNetwork.sendDefuseProgress(player, 0, 0, 0, "");
                continue;
            }

            session.progressTicks++;
            if (session.progressTicks % 10 == 0) {
                player.level().playSound(null, target.getX(), target.getY(), target.getZ(),
                        ModSounds.HELMET_SWITCH_CLICK.get(), SoundSource.PLAYERS, 0.35F, 1.45F);
            }
            if (session.progressTicks >= session.totalTicks) {
                completeDefuse(player, mainHand, target);
                it.remove();
                BlastNetwork.sendDefuseProgress(player, 0, 0, 0, "");
            } else if (session.progressTicks % 2 == 0) {
                BlastNetwork.sendDefuseProgress(
                        player, session.targetEntityId, session.progressTicks, session.totalTicks, session.labelKey
                );
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() != null) {
            SESSIONS.remove(event.getEntity().getUUID());
        }
    }

    private static void completeDefuse(ServerPlayer player, ItemStack pliers, Entity target) {
        player.level().playSound(null, target.getX(), target.getY(), target.getZ(),
                BlastSounds.DEFUSE_SNIP.get(), SoundSource.PLAYERS, 0.85F, 1.05F);
        pliers.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(InteractionHand.MAIN_HAND));

        if (target instanceof PlacedExplosiveEntity exp) {
            OrdnanceSpec spec = exp.getSpec();
            exp.discard();
            giveOrDrop(player, BlastItems.createOrdnanceStack(spec.id()));
            player.displayClientMessage(Component.translatable(
                    "msg.tacz_bnb.ordnance.defused_explosive",
                    Component.translatable(spec.translationKey())
            ), true);
        } else if (target instanceof TripwireEntity tw) {
            String grenadeId = tw.getGrenadeId();
            int recoveredMeters = tw.getWireCostMeters();
            tw.discard();
            refundTripwireMeters(player, recoveredMeters);
            if (grenadeId != null && !grenadeId.isEmpty()) {
                ItemStack recoveredGrenade = BlastItems.createStack(grenadeId);
                if (!recoveredGrenade.isEmpty()) {
                    giveOrDrop(player, recoveredGrenade);
                }
            }
            player.displayClientMessage(Component.translatable("msg.tacz_bnb.ordnance.defused_tripwire"), true);
        }
    }

    private static void refundTripwireMeters(ServerPlayer player, int meters) {
        int remaining = Math.max(1, meters);
        for (ItemStack invStack : player.getInventory().items) {
            if (remaining <= 0) {
                break;
            }
            remaining = repairKitStack(invStack, remaining);
        }
        for (ItemStack offStack : player.getInventory().offhand) {
            if (remaining <= 0) {
                break;
            }
            remaining = repairKitStack(offStack, remaining);
        }
        while (remaining > 0) {
            int give = Math.min(TripwireKitItem.MAX_WIRE_METERS, remaining);
            giveOrDrop(player, TripwireKitItem.createStackWithRemainingMeters(give));
            remaining -= give;
        }
    }

    private static int repairKitStack(ItemStack invStack, int remaining) {
        if (invStack.getItem() instanceof TripwireKitItem && invStack.isDamageableItem() && invStack.getDamageValue() > 0) {
            int repair = Math.min(invStack.getDamageValue(), remaining);
            invStack.setDamageValue(invStack.getDamageValue() - repair);
            return remaining - repair;
        }
        return remaining;
    }

    private static void giveOrDrop(ServerPlayer player, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
    }

    private static boolean isWithinRange(ServerPlayer player, Entity target, double maxRange) {
        Vec3 eye = player.getEyePosition();
        if (target instanceof TripwireEntity tw) {
            return tw.isWithinRangeOfAnySegment(eye, maxRange);
        }
        return eye.distanceToSqr(target.getBoundingBox().getCenter()) <= maxRange * maxRange;
    }
}
