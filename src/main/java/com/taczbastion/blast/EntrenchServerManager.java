package com.taczbastion.blast;

import com.taczbastion.TaczBastionMod;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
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
 * 服务端工兵铲挖坑掩埋 / 起土露出管理器：
 * 处理玩家手持 {@link EntrenchingShovelItem} 长按右键瞄准已布设地雷时的挖掘节奏、土块粒子与掩埋进度同步。
 */
@Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class EntrenchServerManager {
    private static final double MAX_START_RANGE = 4.2D;
    private static final double MAX_HOLD_RANGE = 4.6D;

    private static final class DigSession {
        final int targetEntityId;
        final int totalTicks;
        final boolean unearthing;
        final String labelKey;
        int progressTicks = 0;

        DigSession(int targetEntityId, int totalTicks, boolean unearthing, String labelKey) {
            this.targetEntityId = targetEntityId;
            this.totalTicks = Math.max(8, totalTicks);
            this.unearthing = unearthing;
            this.labelKey = labelKey;
        }
    }

    private static final Map<UUID, DigSession> SESSIONS = new HashMap<>();

    private EntrenchServerManager() {
    }

    public static void startDig(ServerPlayer player, int targetEntityId) {
        if (player == null || !player.isAlive() || player.isSpectator()) {
            return;
        }
        ItemStack mainHand = player.getMainHandItem();
        if (!(mainHand.getItem() instanceof EntrenchingShovelItem shovel)) {
            return;
        }
        Entity rawTarget = player.level().getEntity(targetEntityId);
        if (!(rawTarget instanceof PlacedExplosiveEntity exp)
                || !exp.isAlive()
                || exp.getState() != PlacedExplosiveEntity.STATE_IDLE
                || !isWithinRange(player, exp, MAX_START_RANGE)) {
            return;
        }
        if (!exp.isBuried()) {
            if (!exp.isBuryableOrdnanceType()) {
                player.displayClientMessage(Component.translatable("msg.tacz_bnb.ordnance.cannot_bury_type"), true);
                return;
            }
            if (!exp.isOnDiggableGround()) {
                player.level().playSound(null, exp.getX(), exp.getY(), exp.getZ(),
                        SoundEvents.ANVIL_PLACE, SoundSource.BLOCKS, 0.28F, 1.85F);
                player.displayClientMessage(Component.translatable("msg.tacz_bnb.ordnance.hard_ground"), true);
                return;
            }
        }
        boolean unearthing = exp.isBuried();
        int totalTicks = unearthing
                ? Math.max(10, shovel.getStyle().buryTicks() - 2)
                : shovel.getStyle().buryTicks();
        String labelKey = exp.getSpec().translationKey();

        SESSIONS.put(player.getUUID(), new DigSession(targetEntityId, totalTicks, unearthing, labelKey));
        BlastNetwork.sendEntrenchProgress(player, targetEntityId, 0, totalTicks, unearthing, labelKey);
    }

    public static void cancelDig(ServerPlayer player) {
        if (player == null) {
            return;
        }
        DigSession removed = SESSIONS.remove(player.getUUID());
        if (removed != null) {
            Entity e = player.level().getEntity(removed.targetEntityId);
            if (e instanceof PlacedExplosiveEntity exp && exp.isAlive()) {
                exp.setBuryProgress(exp.isBuried() ? 1.0F : 0.0F);
            }
            BlastNetwork.sendEntrenchProgress(player, 0, 0, 0, false, "");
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
        Iterator<Map.Entry<UUID, DigSession>> it = SESSIONS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, DigSession> entry = it.next();
            DigSession session = entry.getValue();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || !player.isAlive() || player.isSpectator()) {
                if (player != null) {
                    abortSession(player, session, it);
                } else {
                    for (ServerLevel lvl : server.getAllLevels()) {
                        Entity e = lvl.getEntity(session.targetEntityId);
                        if (e instanceof PlacedExplosiveEntity exp && exp.isAlive()) {
                            exp.setBuryProgress(exp.isBuried() ? 1.0F : 0.0F);
                            break;
                        }
                    }
                    it.remove();
                }
                continue;
            }
            ItemStack mainHand = player.getMainHandItem();
            if (!(mainHand.getItem() instanceof EntrenchingShovelItem)) {
                abortSession(player, session, it);
                continue;
            }
            Entity rawTarget = player.level().getEntity(session.targetEntityId);
            if (!(rawTarget instanceof PlacedExplosiveEntity exp)
                    || !exp.isAlive()
                    || exp.getState() != PlacedExplosiveEntity.STATE_IDLE
                    || !isWithinRange(player, exp, MAX_HOLD_RANGE)
                    || (!session.unearthing && !exp.isOnDiggableGround())) {
                abortSession(player, session, it);
                continue;
            }

            session.progressTicks++;
            float ratio = Math.min(1.0F, (float) session.progressTicks / session.totalTicks);
            exp.setBuryProgress(session.unearthing ? (1.0F - ratio) : ratio);

            if (session.progressTicks == 2 || session.progressTicks % 5 == 0) {
                player.swing(InteractionHand.MAIN_HAND, true);
                playDigStrokeEffects(player, exp);
            }

            if (session.progressTicks >= session.totalTicks) {
                completeDig(player, mainHand, exp, session.unearthing);
                it.remove();
                BlastNetwork.sendEntrenchProgress(player, 0, 0, 0, false, "");
            } else if (session.progressTicks % 2 == 0) {
                BlastNetwork.sendEntrenchProgress(
                        player,
                        session.targetEntityId,
                        session.progressTicks,
                        session.totalTicks,
                        session.unearthing,
                        session.labelKey
                );
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        SESSIONS.clear();
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() == null) {
            return;
        }
        DigSession removed = SESSIONS.remove(event.getEntity().getUUID());
        if (removed != null && event.getEntity().level() != null) {
            Entity e = event.getEntity().level().getEntity(removed.targetEntityId);
            if (e instanceof PlacedExplosiveEntity exp && exp.isAlive()) {
                exp.setBuryProgress(exp.isBuried() ? 1.0F : 0.0F);
            }
        }
    }

    private static void abortSession(ServerPlayer player, DigSession session, Iterator<Map.Entry<UUID, DigSession>> it) {
        it.remove();
        Entity e = player.level().getEntity(session.targetEntityId);
        if (e instanceof PlacedExplosiveEntity exp && exp.isAlive()) {
            exp.setBuryProgress(exp.isBuried() ? 1.0F : 0.0F);
        }
        BlastNetwork.sendEntrenchProgress(player, 0, 0, 0, false, "");
    }

    private static void playDigStrokeEffects(ServerPlayer player, PlacedExplosiveEntity exp) {
        if (!(player.level() instanceof ServerLevel sl)) {
            return;
        }
        BlockState groundState = sl.getBlockState(exp.getSupportingBlockPos());
        float pitch = 0.92F + sl.random.nextFloat() * 0.22F;
        if (!groundState.isAir()) {
            sl.playSound(null, exp.getX(), exp.getY(), exp.getZ(),
                    groundState.getSoundType().getHitSound(), SoundSource.BLOCKS, 0.55F, pitch);
            sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, groundState),
                    exp.getX(), exp.getY() + 0.06D, exp.getZ(),
                    8, 0.14D, 0.12D, 0.14D, 0.09D);
        }
        sl.playSound(null, exp.getX(), exp.getY(), exp.getZ(),
                SoundEvents.SHOVEL_FLATTEN, SoundSource.PLAYERS, 0.42F, pitch);
    }

    private static void completeDig(
            ServerPlayer player,
            ItemStack shovel,
            PlacedExplosiveEntity exp,
            boolean unearthing
    ) {
        exp.setBuried(!unearthing);
        shovel.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(InteractionHand.MAIN_HAND));

        if (player.level() instanceof ServerLevel sl) {
            BlockState groundState = sl.getBlockState(exp.getSupportingBlockPos());
            sl.playSound(null, exp.getX(), exp.getY(), exp.getZ(),
                    SoundEvents.SHOVEL_FLATTEN, SoundSource.PLAYERS, 0.78F, unearthing ? 1.15F : 0.90F);
            if (!groundState.isAir()) {
                sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, groundState),
                        exp.getX(), exp.getY() + 0.07D, exp.getZ(),
                        12, 0.16D, 0.12D, 0.16D, 0.11D);
            }
        }
        player.displayClientMessage(Component.translatable(
                unearthing ? "msg.tacz_bnb.ordnance.mine_unearthed" : "msg.tacz_bnb.ordnance.mine_buried",
                Component.translatable(exp.getSpec().translationKey())
        ), true);
    }

    private static boolean isWithinRange(ServerPlayer player, PlacedExplosiveEntity exp, double maxRange) {
        Vec3 eye = player.getEyePosition();
        return eye.distanceToSqr(exp.getBoundingBox().getCenter()) <= maxRange * maxRange;
    }
}
