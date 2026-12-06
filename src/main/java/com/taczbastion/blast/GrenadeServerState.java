package com.taczbastion.blast;

import com.taczbastion.TaczBastionMod;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 服务端投掷物权威状态机：
 * - 追踪正在握雷/预拉燃（Cooking）的玩家会话，由服务端权威倒计时，防篡改且过久拉燃会在手中自爆；
 * - 统一处理 {@link BlastNetwork.C2SGrenadeActionPacket}，校验持有、扣减耗材、生成抛射体并广播第三人称动作；
 * - 若玩家在已松握片/拉火状态下切槽取消或死亡，强制在脚下掉落已拉燃活雷（符合战术写实风险）。
 */
@Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GrenadeServerState {
    private static final int MAX_SAFE_HOLD_TICKS = 600; // 30 秒超时自动复位
    private static final long OVERCOOK_THROW_SUPPRESS_TICKS = 20L; // 手中自爆后 1 秒内屏蔽迟到的松手抛雷包
    private static final long MIN_THROW_INTERVAL_TICKS = 10L;
    private static final long MIN_HOLD_INTERVAL_TICKS = 4L;

    private static final Map<UUID, CookingSession> SESSIONS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> RECENT_OVERCOOK_UNTIL = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_THROW_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_HOLD_TICK = new ConcurrentHashMap<>();

    private static final class CookingSession {
        final String grenadeId;
        final GrenadeSpec spec;
        boolean underhand;
        final boolean quickThrow;
        final boolean preferMainHand;
        @Nullable
        final GrenadePouchBridge.SourceType preferredSource;
        boolean liveCooking;
        boolean consumed = false;
        int fuseRemainingTicks;
        int ageTicks;

        CookingSession(
                String grenadeId,
                GrenadeSpec spec,
                boolean underhand,
                boolean quickThrow,
                boolean preferMainHand,
                @Nullable GrenadePouchBridge.SourceType preferredSource,
                boolean liveCooking
        ) {
            this.grenadeId = grenadeId;
            this.spec = spec;
            this.underhand = underhand;
            this.quickThrow = quickThrow;
            this.preferMainHand = preferMainHand;
            this.preferredSource = preferredSource;
            this.liveCooking = liveCooking;
            this.fuseRemainingTicks = spec.effectiveFuseTicks();
            this.ageTicks = 0;
        }
    }

    private GrenadeServerState() {
    }

    public static void handleActionPacket(ServerPlayer player, BlastNetwork.C2SGrenadeActionPacket msg) {
        if (player == null || !player.isAlive() || player.isSpectator()) {
            return;
        }
        switch (msg.action()) {
            case BlastNetwork.ACTION_START_HOLD -> onStartHold(player, msg);
            case BlastNetwork.ACTION_RELEASE_SPOON -> onReleaseSpoon(player, msg);
            case BlastNetwork.ACTION_THROW -> onThrow(player, msg);
            case BlastNetwork.ACTION_CANCEL -> onCancel(player);
            case BlastNetwork.ACTION_QUICK_THROW -> onQuickThrow(player, msg);
            default -> {
            }
        }
    }

    private static void onStartHold(ServerPlayer player, BlastNetwork.C2SGrenadeActionPacket msg) {
        // 若已有活雷正在倒计时，禁止通过重新 START_HOLD 洗掉倒计时
        CookingSession existing = SESSIONS.get(player.getUUID());
        if (existing != null && existing.liveCooking) {
            return;
        }
        long now = player.level().getGameTime();
        Long lastHold = LAST_HOLD_TICK.get(player.getUUID());
        if (lastHold != null && (now - lastHold) < MIN_HOLD_INTERVAL_TICKS) {
            return;
        }
        LAST_HOLD_TICK.put(player.getUUID(), now);
        RECENT_OVERCOOK_UNTIL.remove(player.getUUID());

        ResolvedGrenade resolved = resolvePlayerGrenade(player, msg.grenadeId(), true);
        if (resolved == null) {
            return;
        }

        // 拔环/拉火动画阶段先进入安全握持，等待客户端拉环完成触发 ACTION_RELEASE_SPOON 后再启动权威倒计时
        CookingSession session = new CookingSession(
                resolved.spec.id(),
                resolved.spec,
                msg.underhand(),
                false,
                resolved.preferMainHand,
                resolved.sourceType,
                false
        );
        SESSIONS.put(player.getUUID(), session);

        // 仅向周围其他玩家播放 3D 拉环音效（本地玩家已由 GrenadeAnimController 按帧同步播放）
        SoundEvent pullSound = switch (resolved.spec.fuseType()) {
            case PULL_FRICTION -> BlastSounds.GRENADE_FRICTION_PULL.get();
            case IMPACT_GLASS -> BlastSounds.BLAST_MOLOTOV_IGNITE.get();
            case LEVER_SPOON, IMPACT_HYBRID -> BlastSounds.GRENADE_PIN_PULL.get();
        };
        player.level().playSound(player, player.getX(), player.getY(), player.getZ(),
                pullSound, SoundSource.PLAYERS, 0.72f, 0.96f + player.getRandom().nextFloat() * 0.08f);

        BlastNetwork.broadcastPose(
                player,
                BlastNetwork.POSE_PIN_PULL,
                resolved.spec.id(),
                msg.underhand()
        );
    }

    private static void onReleaseSpoon(ServerPlayer player, BlastNetwork.C2SGrenadeActionPacket msg) {
        long now = player.level().getGameTime();
        CookingSession session = SESSIONS.get(player.getUUID());
        if (session == null) {
            Long lastThrow = LAST_THROW_TICK.get(player.getUUID());
            if (lastThrow != null && (now - lastThrow) < MIN_THROW_INTERVAL_TICKS) {
                return;
            }
            ResolvedGrenade resolved = resolvePlayerGrenade(player, msg.grenadeId(), true);
            if (resolved == null) {
                return;
            }
            session = new CookingSession(
                    resolved.spec.id(),
                    resolved.spec,
                    msg.underhand(),
                    false,
                    resolved.preferMainHand,
                    resolved.sourceType,
                    false
            );
            SESSIONS.put(player.getUUID(), session);
        }

        session.underhand = msg.underhand();
        // 燃烧瓶（IMPACT_GLASS）点燃布芯不会在手中按时自爆，仅同步举火姿态与其他玩家音效（节流防止刷包刷音）
        if (session.spec.fuseType() == GrenadeSpec.FuseType.IMPACT_GLASS) {
            Long lastIgnite = LAST_HOLD_TICK.get(player.getUUID());
            if (lastIgnite != null && (now - lastIgnite) < MIN_HOLD_INTERVAL_TICKS) {
                return;
            }
            LAST_HOLD_TICK.put(player.getUUID(), now);
            player.level().playSound(player, player.getX(), player.getY(), player.getZ(),
                    BlastSounds.BLAST_MOLOTOV_IGNITE.get(), SoundSource.PLAYERS, 0.45f, 1.35f);
            BlastNetwork.broadcastPose(player, BlastNetwork.POSE_COOKING, session.grenadeId, session.underhand);
            return;
        }

        if (!session.liveCooking) {
            if (!session.consumed
                    && !GrenadePouchBridge.consumeOne(player, session.grenadeId, session.preferredSource, session.preferMainHand)) {
                SESSIONS.remove(player.getUUID());
                BlastNetwork.broadcastPose(player, BlastNetwork.POSE_IDLE, "", false);
                return;
            }
            session.consumed = true;
            session.liveCooking = true;
            if (session.spec.fuseType().hasSpoon()) {
                Vec3 handPos = computeHandOrigin(player, session.underhand);
                // 本地玩家已在 triggerReleaseSpoon 即时触发飞片火花与音效，此处仅同步给追踪的周围玩家
                BlastNetwork.sendEffectToTracking(
                        player, handPos.x, handPos.y, handPos.z,
                        BlastNetwork.EFFECT_SPOON_EJECT, 1.0f, 0.4f, 0
                );
            }
            BlastNetwork.broadcastPose(player, BlastNetwork.POSE_COOKING, session.grenadeId, session.underhand);
        }
    }

    private static void onThrow(ServerPlayer player, BlastNetwork.C2SGrenadeActionPacket msg) {
        CookingSession session = SESSIONS.remove(player.getUUID());
        long now = player.level().getGameTime();
        Long lastThrow = LAST_THROW_TICK.get(player.getUUID());
        if (lastThrow != null && (now - lastThrow) < MIN_THROW_INTERVAL_TICKS && (session == null || !session.liveCooking)) {
            if (session != null && session.liveCooking && session.consumed) {
                dropLiveGrenadeAtPlayer(player, session.spec, Math.max(1, session.fuseRemainingTicks));
            }
            BlastNetwork.broadcastPose(player, BlastNetwork.POSE_IDLE, "", false);
            return;
        }

        GrenadeSpec spec;
        boolean preferMainHand;
        GrenadePouchBridge.SourceType preferredSource;
        boolean wasLiveCooking;
        boolean alreadyConsumed = session != null && session.consumed;
        int fuseRemaining;

        if (session != null) {
            spec = session.spec;
            preferMainHand = session.preferMainHand;
            preferredSource = session.preferredSource;
            wasLiveCooking = session.liveCooking;
            fuseRemaining = wasLiveCooking ? Math.max(1, session.fuseRemainingTicks) : spec.effectiveFuseTicks();
        } else {
            // 若刚刚发生手中自爆，忽略因网络延迟迟到的松手抛雷包，防止连抛第二枚
            Long suppressUntil = RECENT_OVERCOOK_UNTIL.get(player.getUUID());
            if (suppressUntil != null) {
                if (now <= suppressUntil) {
                    BlastNetwork.broadcastPose(player, BlastNetwork.POSE_IDLE, "", false);
                    return;
                }
                RECENT_OVERCOOK_UNTIL.remove(player.getUUID());
            }
            ResolvedGrenade resolved = resolveHeldGrenadeOnly(player, msg.grenadeId());
            if (resolved == null) {
                return;
            }
            spec = resolved.spec;
            preferMainHand = resolved.preferMainHand;
            preferredSource = resolved.sourceType;
            wasLiveCooking = false;
            fuseRemaining = spec.effectiveFuseTicks();
        }

        if (!alreadyConsumed && !GrenadePouchBridge.consumeOne(player, spec.id(), preferredSource, preferMainHand)) {
            BlastNetwork.broadcastPose(player, BlastNetwork.POSE_IDLE, "", false);
            return;
        }
        LAST_THROW_TICK.put(player.getUUID(), now);

        spawnAndLaunchGrenade(player, spec, msg.underhand(), fuseRemaining, wasLiveCooking, !wasLiveCooking);
    }

    private static void onCancel(ServerPlayer player) {
        CookingSession session = SESSIONS.remove(player.getUUID());
        if (session == null) {
            BlastNetwork.broadcastPose(player, BlastNetwork.POSE_IDLE, "", false);
            return;
        }

        if (session.liveCooking) {
            // 握片已飞出或拉火已点燃，切槽/取消时无法安全复原，强制低速落于脚边
            if (session.consumed || GrenadePouchBridge.consumeOne(player, session.grenadeId, session.preferredSource, session.preferMainHand)) {
                dropLiveGrenadeAtPlayer(player, session.spec, Math.max(1, session.fuseRemainingTicks));
            }
        }
        BlastNetwork.broadcastPose(player, BlastNetwork.POSE_IDLE, "", false);
    }

    private static void onQuickThrow(ServerPlayer player, BlastNetwork.C2SGrenadeActionPacket msg) {
        CookingSession existing = SESSIONS.get(player.getUUID());
        if (existing != null && existing.liveCooking) {
            return;
        }
        long now = player.level().getGameTime();
        Long lastThrow = LAST_THROW_TICK.get(player.getUUID());
        if (lastThrow != null && (now - lastThrow) < MIN_THROW_INTERVAL_TICKS) {
            return;
        }

        GrenadePouchBridge.GrenadeSummary summary = GrenadePouchBridge.findPreferred(player, msg.grenadeId());
        if (summary == null) {
            return;
        }
        GrenadeSpec spec = summary.spec();
        if (spec == null) {
            return;
        }
        if (!GrenadePouchBridge.consumeOne(player, spec.id(), summary.bestSource(), false)) {
            return;
        }
        LAST_THROW_TICK.put(player.getUUID(), now);

        spawnAndLaunchGrenade(player, spec, msg.underhand(), spec.effectiveFuseTicks(), false, true);
    }

    private static void spawnAndLaunchGrenade(
            ServerPlayer player,
            GrenadeSpec spec,
            boolean underhand,
            int fuseRemainingTicks,
            boolean wasLiveCooked,
            boolean emitSpoonOnRelease
    ) {
        ServerLevel serverLevel = (ServerLevel) player.level();
        Vec3 spawnPos = computeSafeThrowOrigin(player, underhand);

        ThrownGrenadeEntity entity = new ThrownGrenadeEntity(
                serverLevel, player, spec,
                Math.max(1, fuseRemainingTicks),
                true,
                true,
                wasLiveCooked
        );
        entity.setPos(spawnPos.x, spawnPos.y, spawnPos.z);

        Vec3 look = player.getLookAngle().normalize();
        Vec3 launchDir = underhand
                ? look.add(0.0, 0.05, 0.0).normalize()
                : look.add(0.0, 0.14, 0.0).normalize();
        float baseSpeed = spec.effectiveThrowVelocity(underhand);

        Vec3 playerVel = player.getDeltaMovement();
        Vec3 inherited = new Vec3(
                Mth.clamp(playerVel.x * 0.35, -0.25, 0.25),
                Mth.clamp(playerVel.y * 0.20, -0.15, 0.15),
                Mth.clamp(playerVel.z * 0.35, -0.25, 0.25)
        );
        entity.setDeltaMovement(launchDir.scale(baseSpeed).add(inherited));
        serverLevel.addFreshEntity(entity);

        serverLevel.playSound(player, player.getX(), player.getY(), player.getZ(),
                BlastSounds.GRENADE_THROW.get(), SoundSource.PLAYERS,
                0.85f, 0.94f + player.getRandom().nextFloat() * 0.12f);

        if (emitSpoonOnRelease && spec.fuseType().hasSpoon()) {
            BlastNetwork.sendEffectNear(
                    serverLevel, spawnPos.x, spawnPos.y, spawnPos.z, 24.0,
                    BlastNetwork.EFFECT_SPOON_EJECT, 1.0f, 0.4f, 0
            );
        }

        BlastNetwork.broadcastPose(
                player,
                underhand ? BlastNetwork.POSE_THROW_UNDERHAND : BlastNetwork.POSE_THROW_OVERHAND,
                spec.id(),
                underhand
        );
    }

    private static void dropLiveGrenadeAtPlayer(ServerPlayer player, GrenadeSpec spec, int fuseRemainingTicks) {
        if (!(player.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        Vec3 origin = player.position().add(0.0, 0.9, 0.0);
        ThrownGrenadeEntity entity = new ThrownGrenadeEntity(
                serverLevel, player, spec,
                Math.max(1, fuseRemainingTicks),
                true, true, true
        );
        entity.setPos(origin.x, origin.y, origin.z);
        Vec3 look = player.getLookAngle();
        entity.setDeltaMovement(look.x * 0.18, 0.08, look.z * 0.18);
        serverLevel.addFreshEntity(entity);
    }

    private static void detonateInHand(ServerPlayer player, CookingSession session) {
        if (!(player.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        RECENT_OVERCOOK_UNTIL.put(player.getUUID(), serverLevel.getGameTime() + OVERCOOK_THROW_SUPPRESS_TICKS);
        if (!session.consumed
                && !GrenadePouchBridge.consumeOne(player, session.grenadeId, session.preferredSource, session.preferMainHand)) {
            BlastNetwork.broadcastPose(player, BlastNetwork.POSE_IDLE, "", false);
            return;
        }
        Vec3 handPos = computeHandOrigin(player, session.underhand);
        ThrownGrenadeEntity entity = new ThrownGrenadeEntity(
                serverLevel, player, session.spec,
                0, true, true, true
        );
        entity.setPos(handPos.x, handPos.y, handPos.z);
        serverLevel.addFreshEntity(entity);
        entity.detonateNow();
        BlastNetwork.broadcastPose(player, BlastNetwork.POSE_IDLE, "", false);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || SESSIONS.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        if (server == null) {
            return;
        }

        Iterator<Map.Entry<UUID, CookingSession>> it = SESSIONS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, CookingSession> entry = it.next();
            UUID uuid = entry.getKey();
            CookingSession session = entry.getValue();
            ServerPlayer player = server.getPlayerList().getPlayer(uuid);

            if (player == null) {
                it.remove();
                continue;
            }
            if (!player.isAlive() || player.isSpectator()) {
                it.remove();
                if (session.liveCooking
                        && (session.consumed || GrenadePouchBridge.consumeOne(player, session.grenadeId, session.preferredSource, session.preferMainHand))) {
                    dropLiveGrenadeAtPlayer(player, session.spec, Math.max(1, session.fuseRemainingTicks));
                }
                continue;
            }

            session.ageTicks++;
            if (session.liveCooking) {
                session.fuseRemainingTicks--;
                if (session.fuseRemainingTicks <= 0) {
                    it.remove();
                    detonateInHand(player, session);
                }
            } else {
                // 非活雷握持：切走主手或超过超时阈值自动安全取消
                boolean stillHolding = !session.preferMainHand
                        || (player.getMainHandItem().getItem() instanceof GrenadeItem gi
                        && gi.getSpec().id().equals(session.grenadeId));
                if (!stillHolding || session.ageTicks > MAX_SAFE_HOLD_TICKS) {
                    it.remove();
                    BlastNetwork.broadcastPose(player, BlastNetwork.POSE_IDLE, "", false);
                }
            }
        }
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            CookingSession session = SESSIONS.remove(player.getUUID());
            if (session != null && session.liveCooking
                    && (session.consumed || GrenadePouchBridge.consumeOne(player, session.grenadeId, session.preferredSource, session.preferMainHand))) {
                dropLiveGrenadeAtPlayer(player, session.spec, Math.max(1, session.fuseRemainingTicks));
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID uuid = event.getEntity().getUUID();
        CookingSession removed = SESSIONS.remove(uuid);
        if (removed != null && removed.liveCooking && removed.consumed && event.getEntity() instanceof ServerPlayer sp) {
            dropLiveGrenadeAtPlayer(sp, removed.spec, Math.max(1, removed.fuseRemainingTicks));
        }
        RECENT_OVERCOOK_UNTIL.remove(uuid);
        LAST_THROW_TICK.remove(uuid);
        LAST_HOLD_TICK.remove(uuid);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        SESSIONS.clear();
        RECENT_OVERCOOK_UNTIL.clear();
        LAST_THROW_TICK.clear();
        LAST_HOLD_TICK.clear();
    }

    private record ResolvedGrenade(
            GrenadeSpec spec,
            boolean preferMainHand,
            @Nullable GrenadePouchBridge.SourceType sourceType
    ) {
    }

    @Nullable
    private static ResolvedGrenade resolveHeldGrenadeOnly(ServerPlayer player, @Nullable String requestedId) {
        ItemStack main = player.getMainHandItem();
        if (main.getItem() instanceof GrenadeItem held) {
            if (requestedId == null || requestedId.isEmpty() || held.getSpec().id().equals(requestedId)) {
                return new ResolvedGrenade(held.getSpec(), true, GrenadePouchBridge.SourceType.INVENTORY);
            }
        }
        return null;
    }

    @Nullable
    private static ResolvedGrenade resolvePlayerGrenade(ServerPlayer player, @Nullable String requestedId, boolean checkMainHandFirst) {
        ItemStack main = player.getMainHandItem();
        if (checkMainHandFirst && main.getItem() instanceof GrenadeItem held) {
            if (requestedId == null || requestedId.isEmpty() || held.getSpec().id().equals(requestedId)) {
                return new ResolvedGrenade(held.getSpec(), true, GrenadePouchBridge.SourceType.INVENTORY);
            }
        }
        GrenadePouchBridge.GrenadeSummary summary = GrenadePouchBridge.findPreferred(player, requestedId);
        if (summary != null && summary.spec() != null) {
            if (requestedId != null && !requestedId.isEmpty() && !summary.grenadeId().equals(requestedId)) {
                return null;
            }
            return new ResolvedGrenade(summary.spec(), false, summary.bestSource());
        }
        return null;
    }

    private static Vec3 computeHandOrigin(ServerPlayer player, boolean underhand) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle().normalize();
        Vec3 right = look.cross(new Vec3(0.0, 1.0, 0.0));
        if (right.lengthSqr() < 1.0E-4) {
            right = new Vec3(1.0, 0.0, 0.0);
        } else {
            right = right.normalize();
        }
        return eye.add(look.scale(0.35)).add(right.scale(0.20)).add(0.0, underhand ? -0.24 : -0.08, 0.0);
    }

    private static Vec3 computeSafeThrowOrigin(ServerPlayer player, boolean underhand) {
        Vec3 eye = player.getEyePosition();
        Vec3 desired = computeHandOrigin(player, underhand);
        BlockHitResult clip = player.level().clip(new ClipContext(
                eye, desired, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (clip.getType() != HitResult.Type.MISS) {
            return eye.add(player.getLookAngle().normalize().scale(0.10));
        }
        return desired;
    }
}
