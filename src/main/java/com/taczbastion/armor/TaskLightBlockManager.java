package com.taczbastion.armor;

import com.taczbastion.TaczBastionMod;
import com.taczbastion.entity.BallisticDummyEntity;
import com.taczbastion.item.HelmetStorage;
import com.taczbastion.item.TacticalHelmetItem;
import com.taczbastion.util.ArmorSlotHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 导轨战术灯在开启光影包（Oculus/Iris）时的安全隐形光源兜底管理器：
 * 仅在客户端告知启用光影兜底时于视线前方纯空气格放置临时 LightBlock，绝不覆盖实心方块/水/建筑。
 */
@Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TaskLightBlockManager {
    private static final int MAX_PENDING_REMOVALS_PER_DIM = 256;

    private record PlacedLight(ServerLevel level, BlockPos pos) {
    }

    private static final Map<UUID, PlacedLight> ACTIVE_LIGHTS = new HashMap<>();
    private static final Set<UUID> FALLBACK_ENABLED_PLAYERS = new HashSet<>();
    private static final Map<ResourceKey<Level>, Set<BlockPos>> PENDING_LIGHT_REMOVALS = new HashMap<>();

    private TaskLightBlockManager() {
    }

    public static void setFallbackEnabled(UUID playerId, boolean enabled) {
        if (enabled) {
            FALLBACK_ENABLED_PLAYERS.add(playerId);
        } else {
            FALLBACK_ENABLED_PLAYERS.remove(playerId);
        }
    }

    public static void clearPlayerLight(UUID playerId) {
        PlacedLight prev = ACTIVE_LIGHTS.remove(playerId);
        if (prev == null) {
            return;
        }
        if (prev.level().isLoaded(prev.pos())) {
            removeLightBlock(prev.level(), prev.pos());
        } else {
            Set<BlockPos> pending = PENDING_LIGHT_REMOVALS.computeIfAbsent(
                    prev.level().dimension(), k -> new HashSet<>());
            if (pending.size() < MAX_PENDING_REMOVALS_PER_DIM) {
                pending.add(prev.pos().immutable());
            }
        }
    }

    private static void removeLightBlock(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.is(Blocks.LIGHT)) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) {
            return;
        }
        HelmetStorage.tickBatteryDrain(player);
        UUID id = player.getUUID();
        if (!player.isAlive() || player.isSpectator()) {
            clearPlayerLight(id);
            return;
        }
        if ((player.tickCount & 1) != 0) {
            return;
        }
        if (!FALLBACK_ENABLED_PLAYERS.contains(id)) {
            if (ACTIVE_LIGHTS.containsKey(id)) {
                clearPlayerLight(id);
            }
            return;
        }
        ItemStack helmet = ArmorSlotHelper.getEquippedHelmet(player);
        boolean active = helmet.getItem() instanceof TacticalHelmetItem th
                && th.supportsRailModules()
                && (HelmetStorage.isRailTaskLightPowered(helmet, false)
                        || HelmetStorage.isRailTaskLightPowered(helmet, true));
        if (!active) {
            clearPlayerLight(id);
            return;
        }
        updateEntityLight(player, id, 12);
    }

    public static void updateDummyLight(BallisticDummyEntity dummy) {
        if (dummy.level().isClientSide || !(dummy.level() instanceof ServerLevel)) {
            return;
        }
        // 未启用 Oculus 光影兜底时由客户端聚光灯着色器统一投影，仅在光影模式下放方块兜底
        if (FALLBACK_ENABLED_PLAYERS.isEmpty()) {
            if (ACTIVE_LIGHTS.containsKey(dummy.getUUID())) {
                clearPlayerLight(dummy.getUUID());
            }
            return;
        }
        ItemStack helmet = dummy.getVisualHelmetStack();
        boolean active = helmet.getItem() instanceof TacticalHelmetItem th
                && th.supportsRailModules()
                && (HelmetStorage.isRailTaskLightPowered(helmet, false)
                        || HelmetStorage.isRailTaskLightPowered(helmet, true));
        UUID id = dummy.getUUID();
        if (!active) {
            clearPlayerLight(id);
            return;
        }
        updateEntityLight(dummy, id, 12);
    }

    private static void updateEntityLight(LivingEntity entity, UUID id, int lightLevel) {
        if (!(entity.level() instanceof ServerLevel level)) {
            return;
        }
        BlockPos targetPos = findTargetAirPos(entity);
        PlacedLight prev = ACTIVE_LIGHTS.get(id);
        if (targetPos == null) {
            clearPlayerLight(id);
            return;
        }
        if (prev != null && prev.level() == level && prev.pos().equals(targetPos)) {
            return;
        }
        clearPlayerLight(id);
        if (level.isLoaded(targetPos) && level.getBlockState(targetPos).isAir()) {
            BlockState lightState = Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, lightLevel);
            level.setBlock(targetPos, lightState, 3);
            ACTIVE_LIGHTS.put(id, new PlacedLight(level, targetPos));
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        FALLBACK_ENABLED_PLAYERS.remove(id);
        clearPlayerLight(id);
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        clearPlayerLight(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (!event.getEntity().level().isClientSide) {
            clearPlayerLight(event.getEntity().getUUID());
        }
    }

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel sl) || PENDING_LIGHT_REMOVALS.isEmpty()) {
            return;
        }
        Set<BlockPos> pending = PENDING_LIGHT_REMOVALS.get(sl.dimension());
        if (pending == null || pending.isEmpty()) {
            return;
        }
        ChunkPos chunkPos = event.getChunk().getPos();
        List<BlockPos> toRemove = new ArrayList<>();
        Iterator<BlockPos> it = pending.iterator();
        while (it.hasNext()) {
            BlockPos pos = it.next();
            if ((pos.getX() >> 4) == chunkPos.x && (pos.getZ() >> 4) == chunkPos.z) {
                toRemove.add(pos);
                it.remove();
            }
        }
        if (pending.isEmpty()) {
            PENDING_LIGHT_REMOVALS.remove(sl.dimension());
        }
        if (!toRemove.isEmpty() && sl.getServer() != null) {
            sl.getServer().execute(() -> {
                for (BlockPos p : toRemove) {
                    if (sl.isLoaded(p)) {
                        removeLightBlock(sl, p);
                    }
                }
            });
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel sl)) {
            return;
        }
        Iterator<Map.Entry<UUID, PlacedLight>> it = ACTIVE_LIGHTS.entrySet().iterator();
        while (it.hasNext()) {
            PlacedLight placed = it.next().getValue();
            if (placed.level() == sl) {
                if (sl.isLoaded(placed.pos())) {
                    removeLightBlock(sl, placed.pos());
                }
                it.remove();
            }
        }
        PENDING_LIGHT_REMOVALS.remove(sl.dimension());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        for (PlacedLight placed : ACTIVE_LIGHTS.values()) {
            if (placed.level().isLoaded(placed.pos())) {
                removeLightBlock(placed.level(), placed.pos());
            }
        }
        ACTIVE_LIGHTS.clear();
        FALLBACK_ENABLED_PLAYERS.clear();
        PENDING_LIGHT_REMOVALS.clear();
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        ACTIVE_LIGHTS.clear();
        FALLBACK_ENABLED_PLAYERS.clear();
        PENDING_LIGHT_REMOVALS.clear();
    }

    private static BlockPos findTargetAirPos(LivingEntity entity) {
        Vec3 eye = entity.getEyePosition();
        Vec3 look = entity.getLookAngle();
        Vec3 end = eye.add(look.scale(5.5D));
        BlockHitResult hit = entity.level().clip(new ClipContext(
                eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, entity));
        Vec3 sample = hit.getType() == HitResult.Type.BLOCK
                ? hit.getLocation().subtract(look.scale(0.6D))
                : eye.add(look.scale(3.2D));
        BlockPos pos = BlockPos.containing(sample);
        if (entity.level().getBlockState(pos).isAir()) {
            return pos;
        }
        BlockPos above = pos.above();
        return entity.level().getBlockState(above).isAir() ? above : null;
    }
}
