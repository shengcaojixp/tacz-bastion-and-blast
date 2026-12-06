package com.taczbastion.blast;

import com.taczbastion.BastionConfig;
import com.taczbastion.TaczBastionMod;
import com.taczbastion.entity.BallisticDummyEntity;
import com.taczbastion.entity.LinkedDummyTracker;
import com.taczbastion.item.PlateCarrierItem;
import com.taczbastion.item.PlateCarrierStorage;
import com.taczbastion.registry.ModSounds;
import com.taczbastion.util.ArmorSlotHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 燃烧弹 / 铝热剂（AN-M14 / ZG-1 / DSR-161）/ 白磷（M34 WP）/ 燃烧瓶持续燃料火海区域实体：
 * - 同步 DATA_SPAWN_GAME_TIME 与 DATA_NO_BLOCK_FIRE，解决晚进追踪年龄错位与服务端 NONE 模式配置同步问题；
 * - 维护服务端活跃火池表 SERVER_POOLS 与 isProtectedHighTempFire，确保普通/白磷烟幕绝不误灭白磷与铝热高温真火；
 * - 在 TACTICAL 与 FULL 模式下铺设并维持真实 Minecraft 原版火焰（Blocks.FIRE / BaseFireBlock），NONE 模式零方块改动；
 * - 灼烧伤害归因投掷者（setLastHurtByMob），白磷客户端按飞溅燃点喷出白黄炽热火星与独立雪白烟柱（尊重粒子设置）。
 */
@Mod.EventBusSubscriber(modid = TaczBastionMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class IncendiaryPoolEntity extends Entity {
    private static final EntityDataAccessor<Float> DATA_RADIUS =
            SynchedEntityData.defineId(IncendiaryPoolEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_DURATION_TICKS =
            SynchedEntityData.defineId(IncendiaryPoolEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_THERMITE_MULT =
            SynchedEntityData.defineId(IncendiaryPoolEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> DATA_IS_WP =
            SynchedEntityData.defineId(IncendiaryPoolEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_IS_CORROSIVE =
            SynchedEntityData.defineId(IncendiaryPoolEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Long> DATA_SPAWN_GAME_TIME =
            SynchedEntityData.defineId(IncendiaryPoolEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Boolean> DATA_NO_BLOCK_FIRE =
            SynchedEntityData.defineId(IncendiaryPoolEntity.class, EntityDataSerializers.BOOLEAN);

    private static final float SPREAD_TICKS = 10.0F;
    private static final float FADE_OUT_TICKS = 40.0F;

    private static final Map<ResourceKey<Level>, Set<IncendiaryPoolEntity>> SERVER_POOLS = new ConcurrentHashMap<>();
    private static final Map<ResourceKey<Level>, Set<IncendiaryPoolEntity>> CLIENT_POOLS = new ConcurrentHashMap<>();

    // 服务端持久燃料格表：每 14 ticks 持续复燃已熄灭的沙/石地面真火，直到燃料池寿终
    private final Set<BlockPos> fuelTiles = new HashSet<>();

    private int pendingLegacyAgeTicks = -1;
    private int completedFireWaves = 0;

    @Nullable
    private UUID ownerUuid;
    @Nullable
    private LivingEntity cachedOwner;

    public IncendiaryPoolEntity(EntityType<? extends IncendiaryPoolEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public static void spawn(Level level, double x, double y, double z, GrenadeSpec spec, @Nullable LivingEntity owner) {
        if (level == null || level.isClientSide || spec == null) {
            return;
        }
        double spawnY = y;
        boolean isThermiteOrWp = spec.thermiteMeltMultiplier() > 1.5F
                || spec.category() == GrenadeSpec.Category.WHITE_PHOSPHORUS;
        double groundY = ThrownGrenadeEntity.findSolidGroundBelow(level, x, y, z, 64);
        if (Double.isFinite(groundY) && y - groundY > 1.2D) {
            BlockPos surfacePos = BlockPos.containing(x, groundY - 0.1D, z);
            BlockState surfaceState = level.getBlockState(surfacePos);
            if (surfaceState.getFluidState().isEmpty() || isThermiteOrWp) {
                spawnY = groundY + 0.05D;
            }
        }

        IncendiaryPoolEntity pool = new IncendiaryPoolEntity(BlastEntities.INCENDIARY_POOL.get(), level);
        pool.setPos(x, spawnY, z);
        float effFireRadius = spec.effectiveFireRadius();
        float radius = effFireRadius > 0.5F ? effFireRadius : 5.5F;
        float effFireDur = spec.effectiveFireDurationSec();
        int durationTicks = effFireDur > 0.5F ? Math.round(effFireDur * 20.0F) : 320;
        pool.setRadius(radius);
        pool.setDurationTicks(Math.max(80, durationTicks));
        pool.setThermiteMult(Math.max(0.5F, spec.thermiteMeltMultiplier()));
        pool.setWp(spec.category() == GrenadeSpec.Category.WHITE_PHOSPHORUS);
        pool.setSpawnGameTime(level.getGameTime());
        pool.setNoBlockFire(shouldDisableBlockFire(false));
        if (owner != null) {
            pool.ownerUuid = owner.getUUID();
            pool.cachedOwner = owner;
        }
        level.addFreshEntity(pool);

        // 半空起爆时沿落点垂直补画灼热熔渣/燃油坠落轨迹，直观衔接地面火海
        if (spawnY < y - 0.5D && level instanceof ServerLevel sl) {
            int steps = Mth.clamp((int) Math.ceil((y - spawnY) * 2.2D), 4, 24);
            for (int i = 0; i <= steps; i++) {
                double t = i / (double) steps;
                double py = Mth.lerp(t, y, spawnY);
                double jx = (sl.random.nextDouble() - 0.5D) * 0.45D * t;
                double jz = (sl.random.nextDouble() - 0.5D) * 0.45D * t;
                sl.sendParticles(isThermiteOrWp ? ParticleTypes.END_ROD : ParticleTypes.FLAME,
                        x + jx, py, z + jz, 1, 0.08D, 0.02D, 0.08D, 0.02D);
                if ((i & 1) == 0) {
                    sl.sendParticles(ParticleTypes.LAVA,
                            x + jx * 0.6D, py, z + jz * 0.6D, 1, 0.05D, 0.01D, 0.05D, 0.01D);
                }
            }
        }
    }

    /**
     * 生成无明火强酸腐蚀地面液体池（吸附到地面上方，持续腐蚀护具与灼伤站立目标）。
     */
    public static void spawnCorrosive(
            Level level,
            double x,
            double y,
            double z,
            float radius,
            float durationSec,
            @Nullable LivingEntity owner
    ) {
        if (level == null || level.isClientSide) {
            return;
        }
        double spawnY = y;
        double groundY = ThrownGrenadeEntity.findSolidGroundBelow(level, x, y, z, 64);
        if (Double.isFinite(groundY)) {
            spawnY = groundY + 0.04D;
        }
        IncendiaryPoolEntity pool = new IncendiaryPoolEntity(BlastEntities.INCENDIARY_POOL.get(), level);
        pool.setPos(x, spawnY, z);
        pool.setRadius(radius > 0.5F ? radius : 5.2F);
        pool.setDurationTicks(Math.max(80, Math.round((durationSec > 0.5F ? durationSec : 24.0F) * 20.0F)));
        pool.setThermiteMult(1.0F);
        pool.setWp(false);
        pool.setCorrosive(true);
        pool.setSpawnGameTime(level.getGameTime());
        pool.setNoBlockFire(true);
        if (owner != null) {
            pool.ownerUuid = owner.getUUID();
            pool.cachedOwner = owner;
        }
        level.addFreshEntity(pool);
    }

    private static boolean shouldDisableBlockFire(boolean corrosive) {
        return corrosive || BastionConfig.BLAST_DESTRUCTION_MODE.get() == BastionConfig.BlastDestructionMode.NONE;
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_RADIUS, 5.5F);
        this.entityData.define(DATA_DURATION_TICKS, 320);
        this.entityData.define(DATA_THERMITE_MULT, 1.0F);
        this.entityData.define(DATA_IS_WP, false);
        this.entityData.define(DATA_IS_CORROSIVE, false);
        this.entityData.define(DATA_SPAWN_GAME_TIME, 0L);
        this.entityData.define(DATA_NO_BLOCK_FIRE, false);
    }

    public float getRadius() {
        return this.entityData.get(DATA_RADIUS);
    }

    public void setRadius(float radius) {
        this.entityData.set(DATA_RADIUS, Math.max(1.2F, radius));
    }

    public int getDurationTicks() {
        return this.entityData.get(DATA_DURATION_TICKS);
    }

    public void setDurationTicks(int ticks) {
        this.entityData.set(DATA_DURATION_TICKS, Math.max(60, ticks));
    }

    public float getThermiteMult() {
        return this.entityData.get(DATA_THERMITE_MULT);
    }

    public void setThermiteMult(float mult) {
        this.entityData.set(DATA_THERMITE_MULT, Math.max(0.5F, mult));
    }

    public boolean isWp() {
        return this.entityData.get(DATA_IS_WP);
    }

    public void setWp(boolean isWp) {
        this.entityData.set(DATA_IS_WP, isWp);
    }

    public boolean isCorrosive() {
        return this.entityData.get(DATA_IS_CORROSIVE);
    }

    public void setCorrosive(boolean corrosive) {
        this.entityData.set(DATA_IS_CORROSIVE, corrosive);
    }

    public long getSpawnGameTime() {
        return this.entityData.get(DATA_SPAWN_GAME_TIME);
    }

    public void setSpawnGameTime(long gameTime) {
        this.entityData.set(DATA_SPAWN_GAME_TIME, Math.max(0L, gameTime));
    }

    public boolean isNoBlockFire() {
        return this.entityData.get(DATA_NO_BLOCK_FIRE);
    }

    public void setNoBlockFire(boolean noBlockFire) {
        this.entityData.set(DATA_NO_BLOCK_FIRE, noBlockFire);
    }

    public float getSyncedAge(float partialTick) {
        long spawnTime = this.entityData.get(DATA_SPAWN_GAME_TIME);
        if (spawnTime > 0L && this.level() != null) {
            return Math.max(0.0F, (float) (this.level().getGameTime() - spawnTime) + partialTick);
        }
        return Math.max(0.0F, this.tickCount + partialTick);
    }

    public int getFireVariant() {
        if (isWp()) {
            return TacticalFireBlock.VARIANT_WP;
        }
        if (getThermiteMult() > 1.5F) {
            return TacticalFireBlock.VARIANT_THERMITE;
        }
        return TacticalFireBlock.VARIANT_OIL;
    }

    public float getCurrentRadius() {
        return getCurrentRadius(0.0F);
    }

    public float getCurrentRadius(float partialTick) {
        float maxR = getRadius();
        float age = getSyncedAge(partialTick);
        if (age < SPREAD_TICKS) {
            float t = Mth.clamp(age / SPREAD_TICKS, 0.0F, 1.0F);
            return Mth.lerp(1.0F - (1.0F - t) * (1.0F - t), 0.75F, maxR);
        }
        return maxR;
    }

    public float getCurrentIntensity() {
        return getCurrentIntensity(0.0F);
    }

    public float getCurrentIntensity(float partialTick) {
        int duration = getDurationTicks();
        float age = getSyncedAge(partialTick);
        if (age >= duration) {
            return 0.0F;
        }
        float remaining = duration - age;
        if (remaining < FADE_OUT_TICKS) {
            return Mth.clamp(remaining / FADE_OUT_TICKS, 0.0F, 1.0F);
        }
        return 1.0F;
    }

    @Nullable
    public LivingEntity getOwner() {
        if (this.cachedOwner != null && !this.cachedOwner.isRemoved()) {
            return this.cachedOwner;
        }
        if (this.ownerUuid != null && this.level() instanceof ServerLevel serverLevel) {
            Entity found = serverLevel.getEntity(this.ownerUuid);
            if (found instanceof LivingEntity living) {
                this.cachedOwner = living;
                return living;
            }
        }
        return null;
    }

    @Override
    public void onAddedToWorld() {
        super.onAddedToWorld();
        registerActivePool();
    }

    @Override
    public void onRemovedFromWorld() {
        super.onRemovedFromWorld();
        unregisterActivePool();
    }

    @Override
    public void remove(RemovalReason reason) {
        unregisterActivePool();
        super.remove(reason);
    }

    private void registerActivePool() {
        Level lvl = this.level();
        if (lvl == null) {
            return;
        }
        Map<ResourceKey<Level>, Set<IncendiaryPoolEntity>> map = lvl.isClientSide ? CLIENT_POOLS : SERVER_POOLS;
        map.computeIfAbsent(lvl.dimension(), k -> Collections.newSetFromMap(new ConcurrentHashMap<>())).add(this);
    }

    private void unregisterActivePool() {
        Level lvl = this.level();
        if (lvl == null) {
            return;
        }
        Map<ResourceKey<Level>, Set<IncendiaryPoolEntity>> map = lvl.isClientSide ? CLIENT_POOLS : SERVER_POOLS;
        Set<IncendiaryPoolEntity> set = map.get(lvl.dimension());
        if (set != null) {
            set.remove(this);
        }
    }

    public static void clearClientCache() {
        CLIENT_POOLS.clear();
    }

    public static void clearClientCache(@Nullable Level level) {
        if (level == null) {
            CLIENT_POOLS.clear();
            return;
        }
        CLIENT_POOLS.remove(level.dimension());
    }

    public static void clearServerCache() {
        SERVER_POOLS.clear();
    }

    public static void clearServerCache(@Nullable Level level) {
        if (level == null) {
            SERVER_POOLS.clear();
            return;
        }
        SERVER_POOLS.remove(level.dimension());
    }

    /**
     * 服务端高温火焰保护判定：
     * 凡处于任意活跃且 intensity > 0.05F 的白磷（isWp）或铝热剂（thermiteMult > 1.5F）火池
     * 水平半径 +1.5F、垂直 ±3 格内的火焰方块，禁止被任何战术烟幕扑灭。
     */
    public static boolean isProtectedHighTempFire(Level level, BlockPos pos) {
        if (level == null || level.isClientSide || pos == null) {
            return false;
        }
        Set<IncendiaryPoolEntity> set = SERVER_POOLS.get(level.dimension());
        if (set == null || set.isEmpty()) {
            return false;
        }
        double px = pos.getX() + 0.5D;
        double py = pos.getY() + 0.5D;
        double pz = pos.getZ() + 0.5D;
        for (IncendiaryPoolEntity pool : set) {
            if (pool.isRemoved() || pool.level() != level) {
                set.remove(pool);
                continue;
            }
            if (pool.isCorrosive() || (!pool.isWp() && pool.getThermiteMult() <= 1.5F)) {
                continue;
            }
            if (pool.getCurrentIntensity() <= 0.05F) {
                continue;
            }
            if (Math.abs(py - pool.getY()) > 3.5D) {
                continue;
            }
            double r = pool.getRadius() + 1.5D;
            double dx = px - pool.getX();
            double dz = pz - pool.getZ();
            if (dx * dx + dz * dz <= r * r) {
                return true;
            }
        }
        return false;
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof Level level && !level.isClientSide) {
            clearServerCache(level);
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        clearServerCache();
    }

    public static double getNearestPoolDistanceSq(Level level, Vec3 pos) {
        IncendiaryPoolEntity closest = getClosestPool(level, pos);
        return closest == null ? Double.MAX_VALUE : closest.position().distanceToSqr(pos);
    }

    @Nullable
    public static IncendiaryPoolEntity getClosestPool(Level level, Vec3 pos) {
        return findClosestPool(level, pos, null);
    }

    /**
     * 按火池类型（普通燃油/白磷 vs 高温铝热剂）筛选客户端最近活跃火池，供声景实例分轨驱动。
     */
    @Nullable
    public static IncendiaryPoolEntity getClosestPoolFiltered(Level level, Vec3 pos, boolean wantThermite) {
        return findClosestPool(level, pos, wantThermite);
    }

    @Nullable
    private static IncendiaryPoolEntity findClosestPool(Level level, Vec3 pos, @Nullable Boolean wantThermite) {
        if (level == null || !level.isClientSide || pos == null) {
            return null;
        }
        Set<IncendiaryPoolEntity> set = CLIENT_POOLS.get(level.dimension());
        if (set == null || set.isEmpty()) {
            return null;
        }
        IncendiaryPoolEntity best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (IncendiaryPoolEntity pool : set) {
            if (pool.isRemoved() || pool.level() != level) {
                set.remove(pool);
                continue;
            }
            if (pool.isCorrosive() || pool.getCurrentIntensity() <= 0.04F) {
                continue;
            }
            if (wantThermite != null && (pool.getThermiteMult() > 1.5F) != wantThermite.booleanValue()) {
                continue;
            }
            double dSq = pool.position().distanceToSqr(pos);
            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                best = pool;
            }
        }
        return best;
    }

    @Override
    public void tick() {
        super.tick();
        if (this.tickCount == 1) {
            registerActivePool();
        }

        if (!this.level().isClientSide) {
            if (getSpawnGameTime() <= 0L) {
                int legacyAge = Math.max(0, this.pendingLegacyAgeTicks);
                setSpawnGameTime(Math.max(1L, this.level().getGameTime() - legacyAge));
                this.pendingLegacyAgeTicks = -1;
            }
            if (this.tickCount == 1) {
                setNoBlockFire(shouldDisableBlockFire(isCorrosive()));
            }
        }

        int duration = getDurationTicks();
        float age = getSyncedAge(0.0F);
        if (age >= duration) {
            if (!this.level().isClientSide) {
                this.discard();
            }
            return;
        }

        if (this.level().isClientSide) {
            spawnClientFireParticles();
            return;
        }

        if (isCorrosive()) {
            if (this.tickCount % 18 == 0) {
                tickCorrodeEntities();
            }
            return;
        }

        // CS 战术烟幕灭火：普通燃油/莫洛托夫池（非铝热剂、非白磷）被非催泪非白磷烟幕覆盖时立即扑灭原版真火并产生蒸汽
        if (this.tickCount % 5 == 0
                && BastionConfig.isSmokeExtinguishFire()
                && getThermiteMult() <= 1.5F
                && !isWp()
                && TacticalSmokeCloudEntity.isCoveredByExtinguishingSmoke(this.level(), this.position())) {
            if (!isNoBlockFire()) {
                TacticalFireBlock.extinguishInRadius(this.level(), this.position(), getRadius() + 2.2F, true);
            }
            if (this.level() instanceof ServerLevel serverLevel) {
                serverLevel.playSound(
                        null,
                        this.getX(), this.getY() + 0.35D, this.getZ(),
                        BlastSounds.BLAST_FIRE_EXTINGUISH.get(),
                        SoundSource.BLOCKS,
                        1.7F,
                        0.95F + this.random.nextFloat() * 0.14F
                );
                serverLevel.sendParticles(
                        ParticleTypes.CLOUD,
                        this.getX(), this.getY() + 0.35D, this.getZ(),
                        22,
                        getRadius() * 0.45D, 0.35D, getRadius() * 0.45D,
                        0.06D
                );
            }
            this.discard();
            return;
        }

        // 1) 前 10 ticks 分波次向外溅射铺设真实 Minecraft 原版火并记录持久燃料格 fuelTiles
        if (this.tickCount == 1 && this.completedFireWaves < 1) {
            spreadRealMinecraftFire(1);
            this.completedFireWaves = 1;
        } else if (this.tickCount == 5 && this.completedFireWaves < 2) {
            spreadRealMinecraftFire(5);
            this.completedFireWaves = 2;
        } else if (this.tickCount == 10 && this.completedFireWaves < 3) {
            spreadRealMinecraftFire(10);
            this.completedFireWaves = 3;
        }

        // 2) 每 14 ticks 维持并复燃已自然熄灭的燃料格真火，同时允许外缘引燃草木
        if (this.tickCount > 10 && this.tickCount % 14 == 0 && age < duration - 24.0F) {
            maintainFuelPoolFire();
        }

        // 3) 每 10 ticks 执行高烈度持续火焰灼烧（5~9 DPS）与防弹衣软质内衬高温融蚀
        if (this.tickCount % 10 == 0) {
            tickBurnEntities();
        }
    }

    private void spreadRealMinecraftFire(int waveTick) {
        if (isNoBlockFire() || BastionConfig.BLAST_DESTRUCTION_MODE.get() == BastionConfig.BlastDestructionMode.NONE) {
            return;
        }
        float maxR = getRadius();
        boolean isThermite = getThermiteMult() > 1.5F;
        boolean wp = isWp();
        int baseY = Mth.floor(this.getY());

        if (wp) {
            // 白磷（M34 WP）：向四周溅射 7~9 处分离真火燃烧点
            if (waveTick > 5) {
                return;
            }
            int spots = 7 + (Math.abs(this.getId()) % 3);
            long seed = this.getId() * 0x9E3779B97F4A7C15L;
            for (int i = 0; i < spots; i++) {
                float frac = (waveTick == 1) ? 0.55F : 1.0F;
                double angle = (i / (double) spots) * Math.PI * 2.0D + ((seed ^ (i * 97L)) & 31) * 0.03D;
                double dist = (0.30D + (((seed >>> (i * 3)) & 15) / 15.0D) * 0.80D) * maxR * frac;
                int bx = Mth.floor(this.getX() + Math.cos(angle) * dist);
                int bz = Mth.floor(this.getZ() + Math.sin(angle) * dist);
                tryPlaceRealFireColumn(bx, baseY, bz, true);
                if ((i & 1) == 0) {
                    tryPlaceRealFireColumn(bx + (this.random.nextBoolean() ? 1 : -1), baseY, bz, true);
                }
            }
            return;
        }

        if (isThermite) {
            // 铝热剂：紧凑极高温核心真火（radius * 0.65）
            float coreR = Math.max(1.5F, maxR * 0.65F);
            int rCeil = Mth.ceil(coreR);
            int cx = Mth.floor(this.getX());
            int cz = Mth.floor(this.getZ());
            for (int dx = -rCeil; dx <= rCeil; dx++) {
                for (int dz = -rCeil; dz <= rCeil; dz++) {
                    double dist = Math.sqrt(dx * dx + dz * dz);
                    if (dist <= coreR && (dist < 1.35D || this.random.nextFloat() < 0.86F)) {
                        tryPlaceRealFireColumn(cx + dx, baseY, cz + dz, true);
                    }
                }
            }
            return;
        }

        // 燃烧瓶 / 凝固汽油（Molotov / 62式）：前 10 ticks 由内向外宽广不规则溅射铺开真实火焰
        float waveFrac = (waveTick == 1) ? 0.52F : ((waveTick == 5) ? 0.82F : 1.02F);
        float activeR = maxR * waveFrac;
        int rCeil = Mth.ceil(activeR);
        int cx = Mth.floor(this.getX());
        int cz = Mth.floor(this.getZ());
        for (int dx = -rCeil; dx <= rCeil; dx++) {
            for (int dz = -rCeil; dz <= rCeil; dz++) {
                double dist = Math.sqrt(dx * dx + dz * dz);
                double ang = Math.atan2(dz, dx);
                double edgeJitter = 0.82D + 0.24D * Math.sin(ang * 3.0D + this.getId()) + 0.12D * Math.cos(ang * 5.0D - this.getId());
                double effectiveEdge = activeR * edgeJitter;
                if (dist > effectiveEdge) {
                    continue;
                }
                float fillChance = dist < maxR * 0.48F ? 0.92F : 0.72F;
                if (this.random.nextFloat() <= fillChance) {
                    tryPlaceRealFireColumn(cx + dx, baseY, cz + dz, true);
                }
            }
        }
    }

    /**
     * 每 14 ticks 维护持续燃料池真火：对所有因石头/沙地自然熄灭的 fuelTiles 立即重新点燃 Blocks.FIRE，
     * 同时避开进水格与被非催泪非白磷烟幕覆盖的燃油格，并适度引燃周边草木。
     */
    private void maintainFuelPoolFire() {
        if (isNoBlockFire() || BastionConfig.BLAST_DESTRUCTION_MODE.get() == BastionConfig.BlastDestructionMode.NONE) {
            return;
        }
        if (this.fuelTiles.isEmpty()) {
            return;
        }
        boolean canSmokeSmother = BastionConfig.isSmokeExtinguishFire() && getThermiteMult() <= 1.5F && !isWp();

        Iterator<BlockPos> it = this.fuelTiles.iterator();
        while (it.hasNext()) {
            BlockPos pos = it.next();
            if (!this.level().isLoaded(pos)) {
                continue;
            }
            BlockState state = this.level().getBlockState(pos);
            if (!state.getFluidState().isEmpty()) {
                it.remove();
                continue;
            }
            if (canSmokeSmother
                    && TacticalSmokeCloudEntity.isCoveredByExtinguishingSmoke(this.level(), Vec3.atCenterOf(pos))) {
                continue;
            }
            if (state.getBlock() instanceof BaseFireBlock) {
                if (BastionConfig.BLAST_DESTRUCTION_MODE.get() == BastionConfig.BlastDestructionMode.FULL
                        && this.random.nextFloat() < 0.08F) {
                    tryIgniteAdjacentFlammable(pos);
                }
                continue;
            }
            if (state.isAir() || state.canBeReplaced()) {
                BlockPos belowPos = pos.below();
                BlockState belowState = this.level().getBlockState(belowPos);
                boolean sturdyBase = belowState.getFluidState().isEmpty()
                        && belowState.isFaceSturdy(this.level(), belowPos, Direction.UP);
                if (sturdyBase || hasFlammableNeighbor(pos)) {
                    if (!isBlockMutationBlocked(pos)) {
                        BlockState fireState = BaseFireBlock.getState(this.level(), pos);
                        if (fireState.canSurvive(this.level(), pos)) {
                            this.level().setBlockAndUpdate(pos, fireState);
                        }
                    }
                }
            }
        }
    }

    private boolean isBlockMutationBlocked(BlockPos pos) {
        if (this.level() instanceof ServerLevel sl && getOwner() instanceof Player p && sl.getServer() != null) {
            return sl.getServer().isUnderSpawnProtection(sl, pos, p);
        }
        return false;
    }

    private void tryIgniteAdjacentFlammable(BlockPos center) {
        Direction dir = Direction.Plane.HORIZONTAL.getRandomDirection(this.random);
        BlockPos neighbor = center.relative(dir);
        if (!this.level().isLoaded(neighbor) || isBlockMutationBlocked(neighbor)) {
            return;
        }
        BlockState neighborState = this.level().getBlockState(neighbor);
        if (neighborState.isFlammable(this.level(), neighbor, dir.getOpposite())) {
            BlockPos above = neighbor.above();
            if (!this.level().isLoaded(above) || isBlockMutationBlocked(above)) {
                return;
            }
            BlockState aboveState = this.level().getBlockState(above);
            if ((aboveState.isAir() || aboveState.canBeReplaced()) && aboveState.getFluidState().isEmpty()) {
                BlockState fireState = BaseFireBlock.getState(this.level(), above);
                if (fireState.canSurvive(this.level(), above)) {
                    this.level().setBlockAndUpdate(above, fireState);
                }
            }
        }
    }

    private void tryPlaceRealFireColumn(int bx, int baseY, int bz, boolean recordFuelTile) {
        for (int dy = 2; dy >= -3; dy--) {
            BlockPos pos = new BlockPos(bx, baseY + dy, bz);
            if (!this.level().isLoaded(pos) || isBlockMutationBlocked(pos)) {
                continue;
            }
            BlockState state = this.level().getBlockState(pos);
            if (!state.getFluidState().isEmpty()) {
                continue;
            }
            if (state.getBlock() instanceof BaseFireBlock) {
                if (recordFuelTile) {
                    this.fuelTiles.add(pos.immutable());
                }
                return;
            }

            boolean replaceable = state.isAir() || state.canBeReplaced();
            if (replaceable) {
                BlockPos belowPos = pos.below();
                BlockState belowState = this.level().getBlockState(belowPos);
                boolean sturdyBase = belowState.getFluidState().isEmpty()
                        && belowState.isFaceSturdy(this.level(), belowPos, Direction.UP);
                boolean flammableNeighbor = hasFlammableNeighbor(pos);
                if (sturdyBase || flammableNeighbor) {
                    BlockState fireState = BaseFireBlock.getState(this.level(), pos);
                    if (fireState.canSurvive(this.level(), pos)) {
                        this.level().setBlockAndUpdate(pos, fireState);
                        if (recordFuelTile) {
                            this.fuelTiles.add(pos.immutable());
                        }
                        return;
                    }
                }
            } else if (state.isFlammable(this.level(), pos, Direction.UP)) {
                BlockPos above = pos.above();
                BlockState aboveState = this.level().getBlockState(above);
                if ((aboveState.isAir() || aboveState.canBeReplaced()) && aboveState.getFluidState().isEmpty()) {
                    BlockState fireState = BaseFireBlock.getState(this.level(), above);
                    if (fireState.canSurvive(this.level(), above)) {
                        this.level().setBlockAndUpdate(above, fireState);
                        if (recordFuelTile) {
                            this.fuelTiles.add(above.immutable());
                        }
                        return;
                    }
                }
            }
        }
    }

    private boolean hasFlammableNeighbor(BlockPos pos) {
        for (Direction dir : Direction.values()) {
            BlockPos adj = pos.relative(dir);
            if (!this.level().isLoaded(adj)) {
                continue;
            }
            if (this.level().getBlockState(adj).isFlammable(this.level(), adj, dir.getOpposite())) {
                return true;
            }
        }
        return false;
    }

    private void tickBurnEntities() {
        float intensity = getCurrentIntensity();
        if (intensity <= 0.10F) {
            return;
        }
        float r = getCurrentRadius();
        double rSq = (double) r * (double) r;
        float thermiteMult = getThermiteMult();
        boolean isThermite = thermiteMult > 1.5F;
        boolean wp = isWp();
        LivingEntity owner = getOwner();

        AABB burnBox = new AABB(
                this.getX() - r, this.getY() - 1.5D, this.getZ() - r,
                this.getX() + r, this.getY() + 2.4D, this.getZ() + r
        );

        for (LivingEntity living : this.level().getEntitiesOfClass(LivingEntity.class, burnBox, Entity::isAlive)) {
            if (living instanceof Player p && (p.isCreative() || p.isSpectator())) {
                continue;
            }
            double dx = living.getX() - this.getX();
            double dz = living.getZ() - this.getZ();
            if (dx * dx + dz * dz > rSq) {
                continue;
            }
            if (living.getY() < this.getY() - 1.5D || living.getY() > this.getY() + 2.3D) {
                continue;
            }

            // 1) 高烈度持续火焰伤害（受 fireDamageScale 调节；默认油火 5 DPS，白磷 7 DPS，铝热 9 DPS），归因投掷者
            float fireDmgScale = BastionConfig.getFireDamageScale();
            float baseBurnDmg = isThermite ? 4.5F : (wp ? 3.5F : 2.5F);
            float fadeScale = intensity < 0.25F ? 0.65F : 1.0F;
            living.setSecondsOnFire(isThermite ? 7 : (wp ? 8 : 5));
            if (fireDmgScale > 0.001F) {
                float dmg = Math.max(0.5F, baseBurnDmg * fadeScale * fireDmgScale);
                if (owner != null && owner != living) {
                    living.setLastHurtByMob(owner);
                }
                living.hurt(this.level().damageSources().inFire(), dmg);
            }

            // 2) 高温快速融蚀防弹衣软质内衬
            float meltScale = BastionConfig.getFireArmorMeltScale();
            LivingEntity carrierOwner = LinkedDummyTracker.resolveEffectiveCarrierOwner(living);
            ItemStack carrier = ArmorSlotHelper.getEquippedCarrier(carrierOwner);
            if (meltScale > 0.001F && carrier.getItem() instanceof PlateCarrierItem && carrier.isDamageableItem() && carrier.getMaxDamage() > 0) {
                int frontWear = Math.max(1, Math.round((isThermite ? 3.2F : (wp ? 2.2F : 1.6F)) * thermiteMult * meltScale));
                int backWear = Math.max(1, Math.round(frontWear * 0.70F));
                int prevFront = PlateCarrierStorage.getSideSoftWear(carrier, true);
                int nextFront = PlateCarrierStorage.damageSideSoft(carrier, true, frontWear);
                int prevBack = PlateCarrierStorage.getSideSoftWear(carrier, false);
                int nextBack = PlateCarrierStorage.damageSideSoft(carrier, false, backWear);
                ArmorSlotHelper.saveEquippedCarrier(carrierOwner, carrier);
                if (carrierOwner instanceof BallisticDummyEntity dummy && carrierOwner != living) {
                    dummy.syncEquippedGearFlags();
                }
                if ((prevFront < carrier.getMaxDamage() && nextFront >= carrier.getMaxDamage())
                        || (prevBack < carrier.getMaxDamage() && nextBack >= carrier.getMaxDamage())) {
                    this.level().playSound(null, living.getX(), living.getY(), living.getZ(),
                            ModSounds.ARMOR_SHATTER.get(), SoundSource.PLAYERS, 0.85F, 0.84F);
                } else if (isThermite && this.random.nextFloat() < 0.45F) {
                    this.level().playSound(null, living.getX(), living.getY(), living.getZ(),
                            SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.40F, 1.55F);
                }
            }
        }
    }

    private void tickCorrodeEntities() {
        float intensity = getCurrentIntensity();
        if (intensity <= 0.10F) {
            return;
        }
        float r = getCurrentRadius();
        double rSq = (double) r * (double) r;
        LivingEntity owner = getOwner();
        float dmgScale = BastionConfig.getFireDamageScale();
        float meltScale = BastionConfig.getFireArmorMeltScale();

        AABB box = new AABB(
                this.getX() - r, this.getY() - 1.5D, this.getZ() - r,
                this.getX() + r, this.getY() + 2.0D, this.getZ() + r
        );
        for (LivingEntity living : this.level().getEntitiesOfClass(LivingEntity.class, box, Entity::isAlive)) {
            if (living instanceof Player p && (p.isCreative() || p.isSpectator())) {
                continue;
            }
            double dx = living.getX() - this.getX();
            double dz = living.getZ() - this.getZ();
            if (dx * dx + dz * dz > rSq || Math.abs(living.getY() - this.getY()) > 1.8D) {
                continue;
            }
            living.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                    net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN, 35, 0, false, false, true));
            if (dmgScale > 0.001F) {
                float dmg = Math.max(0.5F, 1.4F * (intensity < 0.25F ? 0.65F : 1.0F) * dmgScale);
                if (owner != null && owner != living) {
                    living.setLastHurtByMob(owner);
                }
                BlastDamageTypes.hurtWithoutKnockback(
                        living, BlastDamageTypes.create(this.level(), BlastDamageTypes.CHEMICAL_ACID, owner), dmg);
            }
            if (meltScale > 0.001F) {
                com.taczbastion.combat.BlastDamageHandler.corrodeEquippedArmor(living, 6, 4, 4, meltScale);
                if (this.random.nextFloat() < 0.50F) {
                    this.level().playSound(null, living.getX(), living.getY(), living.getZ(),
                            SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.32F, 1.45F);
                }
            }
        }
    }

    private void spawnClientFireParticles() {
        float intensity = getCurrentIntensity();
        if (intensity <= 0.04F) {
            return;
        }
        float r = getCurrentRadius();
        if (isCorrosive()) {
            int count = Math.max(2, Math.round(5.0F * intensity));
            DustParticleOptions acidAmber = new DustParticleOptions(new Vector3f(0.72F, 0.58F, 0.21F), 1.55F);
            DustParticleOptions acidOlive = new DustParticleOptions(new Vector3f(0.56F, 0.66F, 0.20F), 1.45F);
            for (int i = 0; i < count; i++) {
                double angle = this.random.nextDouble() * Math.PI * 2.0D;
                double dist = Math.sqrt(this.random.nextDouble()) * r * 0.90D;
                double px = this.getX() + Math.cos(angle) * dist;
                double pz = this.getZ() + Math.sin(angle) * dist;
                double py = findSurfaceY(px, this.getY(), pz) + 0.08D;
                this.level().addParticle((i & 1) == 0 ? acidAmber : acidOlive, false, px, py, pz,
                        (this.random.nextDouble() - 0.5D) * 0.02D, 0.028D + this.random.nextDouble() * 0.02D,
                        (this.random.nextDouble() - 0.5D) * 0.02D);
                if (i == 0 && this.tickCount % 3 == 0) {
                    this.level().addParticle(ParticleTypes.SNEEZE, false, px, py + 0.14D, pz, 0.0D, 0.025D, 0.0D);
                }
            }
            return;
        }
        boolean isThermite = getThermiteMult() > 1.5F;
        boolean wp = isWp();
        boolean noBlocksMode = isNoBlockFire();

        if (isThermite) {
            int sparkShower = Math.max(3, Math.round(8.0F * intensity));
            for (int i = 0; i < sparkShower; i++) {
                double angle = this.random.nextDouble() * Math.PI * 2.0D;
                double dist = Math.sqrt(this.random.nextDouble()) * Math.min(2.2D, r * 0.48D);
                double px = this.getX() + Math.cos(angle) * dist;
                double pz = this.getZ() + Math.sin(angle) * dist;
                double py = findSurfaceY(px, this.getY(), pz) + 0.12D;

                double spreadX = (this.random.nextDouble() - 0.5D) * 0.18D;
                double spreadZ = (this.random.nextDouble() - 0.5D) * 0.18D;
                double upVel = 0.24D + this.random.nextDouble() * 0.26D;

                int mod = i % 3;
                if (mod == 0) {
                    this.level().addParticle(ParticleTypes.ELECTRIC_SPARK, false, px, py, pz, spreadX, upVel, spreadZ);
                } else if (mod == 1) {
                    this.level().addParticle(ParticleTypes.END_ROD, false, px, py, pz, spreadX * 0.7D, upVel * 0.85D, spreadZ * 0.7D);
                } else {
                    this.level().addParticle(ParticleTypes.LAVA, false, px, py, pz, spreadX * 0.9D, upVel * 0.7D, spreadZ * 0.9D);
                }
                if (i == 0) {
                    this.level().addParticle(
                            new DustParticleOptions(new Vector3f(1.0F, 0.96F, 0.80F), 2.1F),
                            false, px, py + 0.10D, pz, 0.0D, 0.04D, 0.0D
                    );
                }
            }
            return;
        }

        if (wp) {
            // M34 白磷：按固定飞溅燃点持续喷出白黄炽热火星（END_ROD/ELECTRIC_SPARK/LAVA）与独立缓升雪白浓烟柱
            int spots = 7 + (Math.abs(this.getId()) % 3);
            long seed = this.getId() * 0x9E3779B97F4A7C15L;
            DustParticleOptions snowWhitePlume = new DustParticleOptions(new Vector3f(0.96F, 0.98F, 1.0F), 2.75F);
            DustParticleOptions hotCoreGlow = new DustParticleOptions(new Vector3f(1.0F, 0.97F, 0.78F), 1.65F);

            for (int i = 0; i < spots; i++) {
                // 逐帧轮询部分燃点保持流畅高密视觉与轻量开销
                if (((i + this.tickCount) & 1) != 0 && this.random.nextFloat() > intensity * 0.65F) {
                    continue;
                }
                double angle = (i / (double) spots) * Math.PI * 2.0D + ((seed ^ (i * 97L)) & 31) * 0.03D;
                double dist = (0.30D + (((seed >>> (i * 3)) & 15) / 15.0D) * 0.80D) * r;
                double px = this.getX() + Math.cos(angle) * dist + (this.random.nextDouble() - 0.5D) * 0.35D;
                double pz = this.getZ() + Math.sin(angle) * dist + (this.random.nextDouble() - 0.5D) * 0.35D;
                double py = findSurfaceY(px, this.getY(), pz) + 0.12D;

                // 白黄炽热火花喷溅
                this.level().addParticle(ParticleTypes.END_ROD, false, px, py + 0.06D, pz,
                        (this.random.nextDouble() - 0.5D) * 0.12D,
                        0.11D + this.random.nextDouble() * 0.12D,
                        (this.random.nextDouble() - 0.5D) * 0.12D);
                if (this.random.nextFloat() < 0.70F * intensity) {
                    this.level().addParticle(ParticleTypes.ELECTRIC_SPARK, false, px, py + 0.08D, pz,
                            (this.random.nextDouble() - 0.5D) * 0.18D,
                            0.14D + this.random.nextDouble() * 0.15D,
                            (this.random.nextDouble() - 0.5D) * 0.18D);
                }
                if (this.random.nextFloat() < 0.55F * intensity) {
                    this.level().addParticle(ParticleTypes.LAVA, false, px, py, pz,
                            (this.random.nextDouble() - 0.5D) * 0.12D,
                            0.10D + this.random.nextDouble() * 0.09D,
                            (this.random.nextDouble() - 0.5D) * 0.12D);
                }
                if ((i + this.tickCount) % 4 == 0) {
                    this.level().addParticle(hotCoreGlow, false, px, py + 0.08D, pz, 0.0D, 0.03D, 0.0D);
                }

                // 各燃点独立缓缓升腾的雪白 P2O5 浓烟柱
                this.level().addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, false, px, py + 0.32D, pz,
                        (this.random.nextDouble() - 0.5D) * 0.018D,
                        0.062D + this.random.nextDouble() * 0.028D,
                        (this.random.nextDouble() - 0.5D) * 0.018D);
                if (this.random.nextFloat() < 0.72F * intensity) {
                    this.level().addParticle(snowWhitePlume, false, px, py + 0.58D, pz,
                            (this.random.nextDouble() - 0.5D) * 0.015D,
                            0.052D + this.random.nextDouble() * 0.022D,
                            (this.random.nextDouble() - 0.5D) * 0.015D);
                }
            }
            return;
        }

        int count = Math.max(2, Math.round((noBlocksMode ? 8.0F : 3.5F) * intensity));
        for (int i = 0; i < count; i++) {
            double angle = this.random.nextDouble() * Math.PI * 2.0D;
            double dist = Math.sqrt(this.random.nextDouble()) * r * 0.90D;
            double px = this.getX() + Math.cos(angle) * dist;
            double pz = this.getZ() + Math.sin(angle) * dist;
            double py = findSurfaceY(px, this.getY(), pz) + 0.08D;

            if (noBlocksMode || i % 2 == 0) {
                this.level().addParticle(ParticleTypes.FLAME, false, px, py, pz,
                        (this.random.nextDouble() - 0.5D) * 0.025D, 0.045D + this.random.nextDouble() * 0.04D,
                        (this.random.nextDouble() - 0.5D) * 0.025D);
            }
            if (i % 2 == 1) {
                this.level().addParticle(ParticleTypes.LARGE_SMOKE, false, px, py + 0.42D, pz,
                        (this.random.nextDouble() - 0.5D) * 0.018D, 0.052D, (this.random.nextDouble() - 0.5D) * 0.018D);
            }
        }
    }

    private double findSurfaceY(double x, double baseY, double z) {
        int bx = Mth.floor(x);
        int bz = Mth.floor(z);
        int startY = Mth.floor(baseY) + 2;
        for (int y = startY; y >= startY - 5; y--) {
            BlockPos pos = new BlockPos(bx, y, bz);
            BlockState below = this.level().getBlockState(pos.below());
            if ((this.level().isEmptyBlock(pos) || this.level().getBlockState(pos).getBlock() instanceof BaseFireBlock)
                    && !below.isAir() && below.isFaceSturdy(this.level(), pos.below(), Direction.UP)) {
                return y;
            }
        }
        return baseY;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.contains("Radius")) {
            setRadius(tag.getFloat("Radius"));
        }
        if (tag.contains("DurationTicks")) {
            setDurationTicks(tag.getInt("DurationTicks"));
        }
        if (tag.contains("ThermiteMult")) {
            setThermiteMult(tag.getFloat("ThermiteMult"));
        }
        setWp(tag.getBoolean("IsWp"));
        setCorrosive(tag.getBoolean("IsCorrosive"));
        if (tag.contains("NoBlockFire")) {
            setNoBlockFire(tag.getBoolean("NoBlockFire"));
        }
        if (tag.contains("SpawnGameTime")) {
            setSpawnGameTime(tag.getLong("SpawnGameTime"));
            this.pendingLegacyAgeTicks = -1;
        } else if (tag.contains("AgeTicks")) {
            int legacyAge = Math.max(0, tag.getInt("AgeTicks"));
            this.tickCount = legacyAge;
            if (this.level() != null && this.level().getGameTime() > 0L) {
                setSpawnGameTime(Math.max(1L, this.level().getGameTime() - legacyAge));
                this.pendingLegacyAgeTicks = -1;
            } else {
                this.pendingLegacyAgeTicks = legacyAge;
            }
        }
        if (tag.hasUUID("Owner")) {
            this.ownerUuid = tag.getUUID("Owner");
        }
        this.fuelTiles.clear();
        if (tag.contains("FuelTiles")) {
            for (long packed : tag.getLongArray("FuelTiles")) {
                this.fuelTiles.add(BlockPos.of(packed));
            }
        }
        if (tag.contains("CompletedFireWaves")) {
            this.completedFireWaves = Mth.clamp(tag.getInt("CompletedFireWaves"), 0, 3);
        } else {
            int loadedAge = Math.round(getSyncedAge(0.0F));
            this.completedFireWaves = (loadedAge > 10 || !this.fuelTiles.isEmpty()) ? 3 : 0;
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putFloat("Radius", getRadius());
        tag.putInt("DurationTicks", getDurationTicks());
        tag.putInt("AgeTicks", Math.round(getSyncedAge(0.0F)));
        tag.putLong("SpawnGameTime", getSpawnGameTime());
        tag.putBoolean("NoBlockFire", isNoBlockFire());
        tag.putInt("CompletedFireWaves", this.completedFireWaves);
        tag.putFloat("ThermiteMult", getThermiteMult());
        tag.putBoolean("IsWp", isWp());
        tag.putBoolean("IsCorrosive", isCorrosive());
        if (this.ownerUuid != null) {
            tag.putUUID("Owner", this.ownerUuid);
        }
        if (!this.fuelTiles.isEmpty()) {
            long[] packed = new long[this.fuelTiles.size()];
            int i = 0;
            for (BlockPos pos : this.fuelTiles) {
                packed[i++] = pos.asLong();
            }
            tag.putLongArray("FuelTiles", packed);
        }
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 140.0D * 140.0D;
    }
}
