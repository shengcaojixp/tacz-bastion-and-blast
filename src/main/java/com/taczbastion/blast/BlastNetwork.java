package com.taczbastion.blast;

import com.taczbastion.menu.OrdnanceCrateMenu;
import com.taczbastion.network.BastionNetwork;
import com.taczbastion.registry.ModSounds;
import net.minecraft.Util;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * 战术投掷物网络数据包注册与发送封装：
 * 复用主通道 {@link BastionNetwork#CHANNEL}，统一由 {@link #register(SimpleChannel, IntSupplier)} 注册。
 */
public final class BlastNetwork {
    public static final byte ACTION_START_HOLD = 0;
    public static final byte ACTION_RELEASE_SPOON = 1;
    public static final byte ACTION_THROW = 2;
    public static final byte ACTION_CANCEL = 3;
    public static final byte ACTION_QUICK_THROW = 4;

    public static final byte EFFECT_FLASHBANG = 0;
    public static final byte EFFECT_TINNITUS = 1;
    public static final byte EFFECT_EXPLOSION = 2;
    public static final byte EFFECT_SPOON_EJECT = 3;
    public static final byte EFFECT_THERMOBARIC = 4;
    public static final byte EFFECT_MULTI_BANG = 5;

    /** 与 GrenadeAnimController 严格一致的 7 态动作码（供多人第三人称姿态广播）。 */
    public static final byte POSE_IDLE = 0;
    public static final byte POSE_DRAW = 1;
    public static final byte POSE_PIN_PULL = 2;
    public static final byte POSE_HOLD_SAFE = 3;
    public static final byte POSE_COOKING = 4;
    public static final byte POSE_THROW_OVERHAND = 5;
    public static final byte POSE_THROW_UNDERHAND = 6;

    public static final byte CRATE_ACTION_REFILL_POUCHES = 0;
    public static final byte CRATE_ACTION_DEPOSIT_BAG = 1;

    public static final byte DETONATOR_ANIM_FIRE = 0;
    public static final byte DETONATOR_ANIM_EMPTY = 1;
    public static final byte DETONATOR_ANIM_SWITCH = 2;

    public static final byte GAS_FLAG_RETCH_PULSE = 1;
    public static final byte GAS_FLAG_DECONTAMINATED = 2;
    public static final byte GAS_FLAG_IN_CLOUD = 4;

    private static SimpleChannel channel = BastionNetwork.CHANNEL;
    private static final Map<UUID, Long> LAST_DETONATOR_TOGGLE_MS = new ConcurrentHashMap<>();

    private BlastNetwork() {
    }

    public static void register(SimpleChannel targetChannel, IntSupplier nextId) {
        channel = targetChannel;

        targetChannel.messageBuilder(C2SGrenadeActionPacket.class, nextId.getAsInt(), NetworkDirection.PLAY_TO_SERVER)
                .encoder((msg, buf) -> {
                    buf.writeByte(msg.action());
                    buf.writeBoolean(msg.underhand());
                    buf.writeUtf(msg.grenadeId() == null ? "" : msg.grenadeId(), 64);
                    buf.writeVarInt(msg.cookedTicks());
                })
                .decoder(buf -> new C2SGrenadeActionPacket(
                        buf.readByte(),
                        buf.readBoolean(),
                        buf.readUtf(64),
                        buf.readVarInt()
                ))
                .consumerMainThread(C2SGrenadeActionPacket::handle)
                .add();

        targetChannel.messageBuilder(S2CGrenadeEffectPacket.class, nextId.getAsInt(), NetworkDirection.PLAY_TO_CLIENT)
                .encoder((msg, buf) -> {
                    buf.writeByte(msg.effectType());
                    buf.writeDouble(msg.x());
                    buf.writeDouble(msg.y());
                    buf.writeDouble(msg.z());
                    buf.writeFloat(msg.intensity());
                    buf.writeFloat(msg.durationSec());
                    buf.writeInt(msg.extraColorRgb());
                })
                .decoder(buf -> new S2CGrenadeEffectPacket(
                        buf.readByte(),
                        buf.readDouble(),
                        buf.readDouble(),
                        buf.readDouble(),
                        buf.readFloat(),
                        buf.readFloat(),
                        buf.readInt()
                ))
                .consumerMainThread(S2CGrenadeEffectPacket::handle)
                .add();

        targetChannel.messageBuilder(S2CPlayerGrenadePosePacket.class, nextId.getAsInt(), NetworkDirection.PLAY_TO_CLIENT)
                .encoder((msg, buf) -> {
                    buf.writeInt(msg.entityId());
                    buf.writeByte(msg.animState());
                    buf.writeUtf(msg.modelKey() == null ? "" : msg.modelKey(), 64);
                    buf.writeBoolean(msg.underhand());
                })
                .decoder(buf -> new S2CPlayerGrenadePosePacket(
                        buf.readInt(),
                        buf.readByte(),
                        buf.readUtf(64),
                        buf.readBoolean()
                ))
                .consumerMainThread(S2CPlayerGrenadePosePacket::handle)
                .add();

        targetChannel.messageBuilder(C2SOrdnanceCrateActionPacket.class, nextId.getAsInt(), NetworkDirection.PLAY_TO_SERVER)
                .encoder((msg, buf) -> {
                    buf.writeInt(msg.containerId());
                    buf.writeByte(msg.action());
                })
                .decoder(buf -> new C2SOrdnanceCrateActionPacket(buf.readInt(), buf.readByte()))
                .consumerMainThread(C2SOrdnanceCrateActionPacket::handle)
                .add();

        targetChannel.messageBuilder(S2COrdnanceCrateFeedbackPacket.class, nextId.getAsInt(), NetworkDirection.PLAY_TO_CLIENT)
                .encoder((msg, buf) -> {
                    buf.writeInt(msg.containerId());
                    buf.writeInt(msg.movedCount());
                    buf.writeByte(msg.action());
                })
                .decoder(buf -> new S2COrdnanceCrateFeedbackPacket(buf.readInt(), buf.readInt(), buf.readByte()))
                .consumerMainThread(S2COrdnanceCrateFeedbackPacket::handle)
                .add();

        targetChannel.messageBuilder(C2SDetonatorToggleModePacket.class, nextId.getAsInt(), NetworkDirection.PLAY_TO_SERVER)
                .encoder((msg, buf) -> {})
                .decoder(buf -> new C2SDetonatorToggleModePacket())
                .consumerMainThread(C2SDetonatorToggleModePacket::handle)
                .add();

        targetChannel.messageBuilder(C2SLoadTripwirePacket.class, nextId.getAsInt(), NetworkDirection.PLAY_TO_SERVER)
                .encoder((msg, buf) -> buf.writeInt(msg.tripwireEntityId()))
                .decoder(buf -> new C2SLoadTripwirePacket(buf.readInt()))
                .consumerMainThread(C2SLoadTripwirePacket::handle)
                .add();

        targetChannel.messageBuilder(C2SDefuseActionPacket.class, nextId.getAsInt(), NetworkDirection.PLAY_TO_SERVER)
                .encoder((msg, buf) -> {
                    buf.writeByte(msg.action());
                    buf.writeInt(msg.targetEntityId());
                })
                .decoder(buf -> new C2SDefuseActionPacket(buf.readByte(), buf.readInt()))
                .consumerMainThread(C2SDefuseActionPacket::handle)
                .add();

        targetChannel.messageBuilder(C2STripwireUndoPacket.class, nextId.getAsInt(), NetworkDirection.PLAY_TO_SERVER)
                .encoder((msg, buf) -> {})
                .decoder(buf -> new C2STripwireUndoPacket())
                .consumerMainThread(C2STripwireUndoPacket::handle)
                .add();

        targetChannel.messageBuilder(S2CDefuseProgressPacket.class, nextId.getAsInt(), NetworkDirection.PLAY_TO_CLIENT)
                .encoder((msg, buf) -> {
                    buf.writeInt(msg.targetEntityId());
                    buf.writeInt(msg.progressTicks());
                    buf.writeInt(msg.totalTicks());
                    buf.writeUtf(msg.labelKey() == null ? "" : msg.labelKey(), 128);
                })
                .decoder(buf -> new S2CDefuseProgressPacket(
                        buf.readInt(),
                        buf.readInt(),
                        buf.readInt(),
                        buf.readUtf(128)
                ))
                .consumerMainThread(S2CDefuseProgressPacket::handle)
                .add();

        targetChannel.messageBuilder(C2SEntrenchActionPacket.class, nextId.getAsInt(), NetworkDirection.PLAY_TO_SERVER)
                .encoder((msg, buf) -> {
                    buf.writeByte(msg.action());
                    buf.writeInt(msg.targetEntityId());
                })
                .decoder(buf -> new C2SEntrenchActionPacket(buf.readByte(), buf.readInt()))
                .consumerMainThread(C2SEntrenchActionPacket::handle)
                .add();

        targetChannel.messageBuilder(S2CEntrenchProgressPacket.class, nextId.getAsInt(), NetworkDirection.PLAY_TO_CLIENT)
                .encoder((msg, buf) -> {
                    buf.writeInt(msg.targetEntityId());
                    buf.writeInt(msg.progressTicks());
                    buf.writeInt(msg.totalTicks());
                    buf.writeBoolean(msg.unearthing());
                    buf.writeUtf(msg.labelKey() == null ? "" : msg.labelKey(), 128);
                })
                .decoder(buf -> new S2CEntrenchProgressPacket(
                        buf.readInt(),
                        buf.readInt(),
                        buf.readInt(),
                        buf.readBoolean(),
                        buf.readUtf(128)
                ))
                .consumerMainThread(S2CEntrenchProgressPacket::handle)
                .add();

        targetChannel.messageBuilder(S2CDetonatorAnimPacket.class, nextId.getAsInt(), NetworkDirection.PLAY_TO_CLIENT)
                .encoder((msg, buf) -> {
                    buf.writeByte(msg.action());
                    buf.writeBoolean(msg.isPm4());
                    buf.writeByte(msg.handOrdinal());
                })
                .decoder(buf -> new S2CDetonatorAnimPacket(buf.readByte(), buf.readBoolean(), buf.readByte()))
                .consumerMainThread(S2CDetonatorAnimPacket::handle)
                .add();

        targetChannel.messageBuilder(S2CGasExposurePacket.class, nextId.getAsInt(), NetworkDirection.PLAY_TO_CLIENT)
                .encoder((msg, buf) -> {
                    buf.writeByte(msg.gasProfileId());
                    buf.writeFloat(msg.intensity());
                    buf.writeFloat(msg.residualSec());
                    buf.writeByte(msg.flags());
                })
                .decoder(buf -> new S2CGasExposurePacket(
                        buf.readByte(), buf.readFloat(), buf.readFloat(), buf.readByte()
                ))
                .consumerMainThread(S2CGasExposurePacket::handle)
                .add();
    }

    public static void sendGasExposure(
            ServerPlayer player,
            GrenadeSpec.GasProfile profile,
            float intensity,
            float residualSec,
            byte flags
    ) {
        if (player == null) {
            return;
        }
        channel.send(
                PacketDistributor.PLAYER.with(() -> player),
                new S2CGasExposurePacket(profile.id(), intensity, residualSec, flags)
        );
    }

    public static void sendDetonatorAnim(ServerPlayer player, byte action, boolean isPm4, InteractionHand hand) {
        if (player == null) {
            return;
        }
        channel.send(
                PacketDistributor.PLAYER.with(() -> player),
                new S2CDetonatorAnimPacket(action, isPm4, (byte) (hand == InteractionHand.OFF_HAND ? 1 : 0))
        );
    }

    public static void sendDetonatorToggleMode() {
        channel.sendToServer(new C2SDetonatorToggleModePacket());
    }

    public static void sendLoadTripwireToServer(int tripwireEntityId) {
        channel.sendToServer(new C2SLoadTripwirePacket(tripwireEntityId));
    }

    public static void sendDefuseAction(byte action, int targetEntityId) {
        channel.sendToServer(new C2SDefuseActionPacket(action, targetEntityId));
    }

    public static void sendEntrenchAction(byte action, int targetEntityId) {
        channel.sendToServer(new C2SEntrenchActionPacket(action, targetEntityId));
    }

    public static void sendEntrenchProgress(
            ServerPlayer player,
            int targetEntityId,
            int progressTicks,
            int totalTicks,
            boolean unearthing,
            String labelKey
    ) {
        channel.send(
                PacketDistributor.PLAYER.with(() -> player),
                new S2CEntrenchProgressPacket(
                        targetEntityId, progressTicks, totalTicks, unearthing, labelKey == null ? "" : labelKey
                )
        );
    }

    public static void sendTripwireUndo() {
        channel.sendToServer(new C2STripwireUndoPacket());
    }

    public static void sendDefuseProgress(
            ServerPlayer player,
            int targetEntityId,
            int progressTicks,
            int totalTicks,
            String labelKey
    ) {
        channel.send(
                PacketDistributor.PLAYER.with(() -> player),
                new S2CDefuseProgressPacket(targetEntityId, progressTicks, totalTicks, labelKey == null ? "" : labelKey)
        );
    }

    public static void sendCrateActionToServer(int containerId, byte action) {
        channel.sendToServer(new C2SOrdnanceCrateActionPacket(containerId, action));
    }

    public static void sendActionToServer(byte action, boolean underhand, String grenadeId, int cookedTicks) {
        channel.sendToServer(new C2SGrenadeActionPacket(
                action, underhand, grenadeId == null ? "" : grenadeId, Math.max(0, cookedTicks)));
    }

    public static void sendEffectToPlayer(
            ServerPlayer player,
            byte effectType,
            double x,
            double y,
            double z,
            float intensity,
            float durationSec,
            int extraColorRgb
    ) {
        channel.send(
                PacketDistributor.PLAYER.with(() -> player),
                new S2CGrenadeEffectPacket(effectType, x, y, z, intensity, durationSec, extraColorRgb)
        );
    }

    public static void sendEffectNear(
            ServerLevel level,
            double x,
            double y,
            double z,
            double radius,
            byte effectType,
            float intensity,
            float durationSec,
            int extraColorRgb
    ) {
        channel.send(
                PacketDistributor.NEAR.with(() -> new PacketDistributor.TargetPoint(x, y, z, radius, level.dimension())),
                new S2CGrenadeEffectPacket(effectType, x, y, z, intensity, durationSec, extraColorRgb)
        );
    }

    /** 仅向追踪 source 的其他玩家发送特效（本地玩家已由客户端即时播放时使用，避免双声/双特效）。 */
    public static void sendEffectToTracking(
            ServerPlayer source,
            double x,
            double y,
            double z,
            byte effectType,
            float intensity,
            float durationSec,
            int extraColorRgb
    ) {
        channel.send(
                PacketDistributor.TRACKING_ENTITY.with(() -> source),
                new S2CGrenadeEffectPacket(effectType, x, y, z, intensity, durationSec, extraColorRgb)
        );
    }

    public static void broadcastPose(ServerPlayer source, byte animState, String modelKey, boolean underhand) {
        channel.send(
                PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> source),
                new S2CPlayerGrenadePosePacket(source.getId(), animState, modelKey == null ? "" : modelKey, underhand)
        );
    }

    public record C2SGrenadeActionPacket(
            byte action,
            boolean underhand,
            String grenadeId,
            int cookedTicks
    ) {
        private static void handle(C2SGrenadeActionPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ServerPlayer sender = ctx.getSender();
            if (sender != null) {
                GrenadeServerState.handleActionPacket(sender, msg);
            }
            ctx.setPacketHandled(true);
        }
    }

    public record S2CGrenadeEffectPacket(
            byte effectType,
            double x,
            double y,
            double z,
            float intensity,
            float durationSec,
            int extraColorRgb
    ) {
        private static void handle(S2CGrenadeEffectPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    com.taczbastion.client.blast.BlastClientEffects.handleEffectPacket(
                            msg.effectType(),
                            msg.x(),
                            msg.y(),
                            msg.z(),
                            msg.intensity(),
                            msg.durationSec(),
                            msg.extraColorRgb()
                    ));
            ctx.setPacketHandled(true);
        }
    }

    public record S2CPlayerGrenadePosePacket(
            int entityId,
            byte animState,
            String modelKey,
            boolean underhand
    ) {
        private static void handle(S2CPlayerGrenadePosePacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    com.taczbastion.client.blast.GrenadeAnimController.handleRemotePose(
                            msg.entityId(),
                            msg.animState(),
                            msg.modelKey(),
                            msg.underhand()
                    ));
            ctx.setPacketHandled(true);
        }
    }

    public record C2SOrdnanceCrateActionPacket(int containerId, byte action) {
        private static void handle(C2SOrdnanceCrateActionPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ServerPlayer sender = ctx.getSender();
            if (sender != null && sender.isAlive() && !sender.isSpectator()
                    && sender.containerMenu instanceof OrdnanceCrateMenu menu
                    && menu.containerId == msg.containerId()
                    && menu.stillValid(sender)) {
                int moved;
                if (msg.action() == CRATE_ACTION_REFILL_POUCHES) {
                    moved = menu.refillPlayerFastPouches(sender);
                } else if (msg.action() == CRATE_ACTION_DEPOSIT_BAG) {
                    moved = menu.depositBackpackGrenades(sender);
                } else {
                    ctx.setPacketHandled(true);
                    return;
                }
                if (moved > 0) {
                    sender.level().playSound(null, sender.getX(), sender.getY(), sender.getZ(),
                            ModSounds.CRATE_REFILL.get(), SoundSource.PLAYERS, 0.74F,
                            msg.action() == CRATE_ACTION_REFILL_POUCHES ? 1.06F : 0.92F);
                }
                channel.send(
                        PacketDistributor.PLAYER.with(() -> sender),
                        new S2COrdnanceCrateFeedbackPacket(msg.containerId(), moved, msg.action())
                );
            }
            ctx.setPacketHandled(true);
        }
    }

    public record S2COrdnanceCrateFeedbackPacket(int containerId, int movedCount, byte action) {
        private static void handle(S2COrdnanceCrateFeedbackPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    com.taczbastion.client.BastionClientPacketHandlers.handleOrdnanceCrateFeedback(
                            msg.containerId(),
                            msg.movedCount(),
                            msg.action()
                    ));
            ctx.setPacketHandled(true);
        }
    }

    public record C2SDetonatorToggleModePacket() {
        private static void handle(C2SDetonatorToggleModePacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ServerPlayer sender = ctx.getSender();
            if (sender != null && sender.isAlive() && !sender.isSpectator()) {
                long now = Util.getMillis();
                Long prev = LAST_DETONATOR_TOGGLE_MS.get(sender.getUUID());
                if (prev == null || (now - prev) >= 100L) {
                    if (LAST_DETONATOR_TOGGLE_MS.size() > 256) {
                        LAST_DETONATOR_TOGGLE_MS.clear();
                    }
                    LAST_DETONATOR_TOGGLE_MS.put(sender.getUUID(), now);
                    net.minecraft.world.item.ItemStack main = sender.getMainHandItem();
                    if (main.getItem() instanceof DetonatorItem) {
                        DetonatorItem.toggleMode(sender, main);
                    } else {
                        net.minecraft.world.item.ItemStack off = sender.getOffhandItem();
                        if (off.getItem() instanceof DetonatorItem) {
                            DetonatorItem.toggleMode(sender, off);
                        }
                    }
                }
            }
            ctx.setPacketHandled(true);
        }
    }

    public record C2SLoadTripwirePacket(int tripwireEntityId) {
        private static void handle(C2SLoadTripwirePacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ServerPlayer sender = ctx.getSender();
            if (sender != null && sender.isAlive() && !sender.isSpectator()
                    && sender.getMainHandItem().getItem() instanceof GrenadeItem
                    && sender.level().getEntity(msg.tripwireEntityId()) instanceof TripwireEntity tw
                    && tw.isAlive() && tw.hasAnchorB() && !tw.hasGrenade() && !tw.hasBoundExplosive()) {
                if (tw.isWithinRangeOfAnySegment(sender.getEyePosition(), 5.2D)) {
                    tw.loadGrenade(sender, sender.getMainHandItem());
                }
            }
            ctx.setPacketHandled(true);
        }
    }

    public record C2STripwireUndoPacket() {
        private static void handle(C2STripwireUndoPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ServerPlayer sender = ctx.getSender();
            if (sender != null && sender.isAlive() && !sender.isSpectator()) {
                net.minecraft.world.item.ItemStack main = sender.getMainHandItem();
                if (main.getItem() instanceof TripwireKitItem && TripwireKitItem.hasPendingAnchor(main)) {
                    TripwireKitItem.handleUndoLastNode(sender, main);
                } else {
                    net.minecraft.world.item.ItemStack off = sender.getOffhandItem();
                    if (off.getItem() instanceof TripwireKitItem && TripwireKitItem.hasPendingAnchor(off)) {
                        TripwireKitItem.handleUndoLastNode(sender, off);
                    }
                }
            }
            ctx.setPacketHandled(true);
        }
    }

    public record C2SDefuseActionPacket(byte action, int targetEntityId) {
        private static void handle(C2SDefuseActionPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ServerPlayer sender = ctx.getSender();
            if (sender != null) {
                if (msg.action() == 0) {
                    DefuseServerManager.startDefuse(sender, msg.targetEntityId());
                } else {
                    DefuseServerManager.cancelDefuse(sender);
                }
            }
            ctx.setPacketHandled(true);
        }
    }

    public record S2CDefuseProgressPacket(int targetEntityId, int progressTicks, int totalTicks, String labelKey) {
        private static void handle(S2CDefuseProgressPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    com.taczbastion.client.blast.ExplosiveClientOverlay.updateDefuseProgress(
                            msg.targetEntityId(),
                            msg.progressTicks(),
                            msg.totalTicks(),
                            msg.labelKey()
                    ));
            ctx.setPacketHandled(true);
        }
    }

    public record C2SEntrenchActionPacket(byte action, int targetEntityId) {
        private static void handle(C2SEntrenchActionPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ServerPlayer sender = ctx.getSender();
            if (sender != null) {
                if (msg.action() == 0) {
                    EntrenchServerManager.startDig(sender, msg.targetEntityId());
                } else {
                    EntrenchServerManager.cancelDig(sender);
                }
            }
            ctx.setPacketHandled(true);
        }
    }

    public record S2CEntrenchProgressPacket(
            int targetEntityId,
            int progressTicks,
            int totalTicks,
            boolean unearthing,
            String labelKey
    ) {
        private static void handle(S2CEntrenchProgressPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
                com.taczbastion.client.blast.EntrenchAnimController.updateProgress(
                        msg.targetEntityId(),
                        msg.progressTicks(),
                        msg.totalTicks(),
                        msg.unearthing()
                );
                com.taczbastion.client.blast.ExplosiveClientOverlay.updateDigProgress(
                        msg.targetEntityId(),
                        msg.progressTicks(),
                        msg.totalTicks(),
                        msg.unearthing(),
                        msg.labelKey()
                );
            });
            ctx.setPacketHandled(true);
        }
    }

    public record S2CDetonatorAnimPacket(byte action, boolean isPm4, byte handOrdinal) {
        private static void handle(S2CDetonatorAnimPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    com.taczbastion.client.blast.DetonatorAnimController.trigger(
                            msg.action(),
                            msg.isPm4(),
                            msg.handOrdinal()
                    ));
            ctx.setPacketHandled(true);
        }
    }

    public record S2CGasExposurePacket(byte gasProfileId, float intensity, float residualSec, byte flags) {
        private static void handle(S2CGasExposurePacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                    com.taczbastion.client.blast.BlastClientEffects.handleGasExposureSync(
                            msg.gasProfileId(),
                            msg.intensity(),
                            msg.residualSec(),
                            msg.flags()
                    ));
            ctx.setPacketHandled(true);
        }
    }
}
