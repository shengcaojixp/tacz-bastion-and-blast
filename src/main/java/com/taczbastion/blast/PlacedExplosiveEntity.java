package com.taczbastion.blast;

import com.taczbastion.TaczBastionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 阵地布设爆破实体（统一承载 21 款二期实弹）：
 * - 遥控 C4 / 工程装药（全向 / 温压 / DSZ-161 定向聚能）
 * - 阔剑定向地雷（支持 IR 红外激光自动触发 + 起爆器遥控双模，GLJ-08 支持敌我识别）
 * - 压发防步兵地雷与抛射空爆跳雷（触发后平滑抛升至黄金空爆高度引爆）
 * - CQB 破门爆破条（支持遥控或潜行右键 3 秒定时，沿贴附法线反方向定向破障）
 */
public class PlacedExplosiveEntity extends Entity implements BlastDetonationEngine.SympatheticExplosive {
    public static final int STATE_IDLE = 0;
    public static final int STATE_COUNTDOWN = 1;
    public static final int STATE_BOUNCING = 2;

    private static final EntityDataAccessor<String> DATA_SPEC_ID =
            SynchedEntityData.defineId(PlacedExplosiveEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> DATA_ATTACHED_FACE =
            SynchedEntityData.defineId(PlacedExplosiveEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_FACING_YAW =
            SynchedEntityData.defineId(PlacedExplosiveEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_CHANNEL =
            SynchedEntityData.defineId(PlacedExplosiveEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_ARMED =
            SynchedEntityData.defineId(PlacedExplosiveEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_LASER_ENABLED =
            SynchedEntityData.defineId(PlacedExplosiveEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> DATA_LASER_END_DIST =
            SynchedEntityData.defineId(PlacedExplosiveEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_STATE =
            SynchedEntityData.defineId(PlacedExplosiveEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_STATE_TICKS =
            SynchedEntityData.defineId(PlacedExplosiveEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Optional<UUID>> DATA_OWNER_UUID =
            SynchedEntityData.defineId(PlacedExplosiveEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Boolean> DATA_BURIED =
            SynchedEntityData.defineId(PlacedExplosiveEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> DATA_BURY_PROGRESS =
            SynchedEntityData.defineId(PlacedExplosiveEntity.class, EntityDataSerializers.FLOAT);

    @Nullable
    private BlockPos attachedBlockPos;
    private int armTicksRemaining = 15;
    private int countdownTicks = 0;
    private int bounceTicks = 0;
    private float bounceStartY = 0.0F;
    private int sympatheticChainDepth = 0;
    private boolean detonated = false;
    private boolean fallingToGround = false;

    private static final int MAX_DETONATIONS_PER_TICK = 5;
    private static long lastDetonateBudgetTick = Long.MIN_VALUE;
    private static int detonationsThisTick = 0;

    private static boolean tryConsumeDetonationBudget(ServerLevel level) {
        long tick = level.getGameTime();
        if (tick != lastDetonateBudgetTick) {
            lastDetonateBudgetTick = tick;
            detonationsThisTick = 0;
        }
        if (detonationsThisTick >= MAX_DETONATIONS_PER_TICK) {
            return false;
        }
        detonationsThisTick++;
        return true;
    }

    public PlacedExplosiveEntity(EntityType<? extends PlacedExplosiveEntity> type, Level level) {
        super(type, level);
        this.blocksBuilding = true;
        this.noPhysics = true;
    }

    public static PlacedExplosiveEntity placeOnSurface(
            ServerLevel level,
            ServerPlayer player,
            OrdnanceSpec spec,
            BlockPos clickedPos,
            Direction face,
            Vec3 clickLoc,
            int channel
    ) {
        PlacedExplosiveEntity entity = new PlacedExplosiveEntity(BlastEntities.PLACED_EXPLOSIVE.get(), level);
        entity.entityData.set(DATA_SPEC_ID, spec.id());
        entity.entityData.set(DATA_ATTACHED_FACE, face.get3DDataValue());
        entity.entityData.set(DATA_FACING_YAW, Mth.wrapDegrees(player.getYRot()));
        entity.entityData.set(DATA_CHANNEL, Mth.clamp(channel, 1, 4));
        entity.entityData.set(DATA_ARMED, spec.armDelayTicks() <= 0);
        entity.entityData.set(DATA_LASER_ENABLED, spec.supportsIrLaser());
        entity.entityData.set(DATA_LASER_END_DIST, spec.supportsIrLaser() ? spec.triggerRange() : 0.0F);
        entity.entityData.set(DATA_STATE, STATE_IDLE);
        entity.entityData.set(DATA_STATE_TICKS, 0);
        entity.entityData.set(DATA_OWNER_UUID, Optional.of(player.getUUID()));
        entity.attachedBlockPos = clickedPos.immutable();
        entity.armTicksRemaining = Math.max(0, spec.armDelayTicks());
        entity.refreshDimensions();

        double x = clickLoc.x;
        double y = clickLoc.y;
        double z = clickLoc.z;
        if (face == Direction.DOWN) {
            y -= spec.hitboxHeight();
        } else if (face != Direction.UP) {
            x += face.getStepX() * 0.08D;
            y -= spec.hitboxHeight() * 0.5D;
            z += face.getStepZ() * 0.08D;
        }
        entity.setPos(x, y, z);
        if (spec.supportsIrLaser()) {
            entity.updateClaymoreLaserDist(level, spec);
        }
        level.addFreshEntity(entity);
        return entity;
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_SPEC_ID, OrdnanceSpec.US_M112_C4.id());
        this.entityData.define(DATA_ATTACHED_FACE, Direction.UP.get3DDataValue());
        this.entityData.define(DATA_FACING_YAW, 0.0F);
        this.entityData.define(DATA_CHANNEL, 1);
        this.entityData.define(DATA_ARMED, false);
        this.entityData.define(DATA_LASER_ENABLED, false);
        this.entityData.define(DATA_LASER_END_DIST, 0.0F);
        this.entityData.define(DATA_STATE, STATE_IDLE);
        this.entityData.define(DATA_STATE_TICKS, 0);
        this.entityData.define(DATA_OWNER_UUID, Optional.empty());
        this.entityData.define(DATA_BURIED, false);
        this.entityData.define(DATA_BURY_PROGRESS, 0.0F);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_SPEC_ID.equals(key)) {
            this.refreshDimensions();
        }
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        OrdnanceSpec spec = getSpec();
        return EntityDimensions.fixed(spec.hitboxWidth(), spec.hitboxHeight());
    }

    @Override
    public boolean isPickable() {
        return !this.isRemoved() && !this.detonated;
    }

    @Override
    public boolean isAttackable() {
        return !this.isRemoved() && !this.detonated;
    }

    @Override
    public boolean canBeCollidedWith() {
        return false;
    }

    @Override
    protected Entity.MovementEmission getMovementEmission() {
        return Entity.MovementEmission.NONE;
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        AABB box = super.getBoundingBoxForCulling().inflate(0.25D);
        OrdnanceSpec spec = getSpec();
        if (spec.kind() == OrdnanceSpec.OrdnanceKind.CLAYMORE && isLaserEnabled()) {
            Vec3 origin = getLaserOrigin();
            Vec3 end = origin.add(getForwardVector().scale(Math.max(1.0F, getLaserEndDist())));
            box = box.minmax(new AABB(origin, end).inflate(0.5D));
        }
        return box;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 96.0D * 96.0D;
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }

    public String getSpecId() {
        return this.entityData.get(DATA_SPEC_ID);
    }

    public OrdnanceSpec getSpec() {
        OrdnanceSpec spec = OrdnanceSpec.byId(getSpecId());
        return spec != null ? spec : OrdnanceSpec.US_M112_C4;
    }

    public Direction getAttachedFace() {
        return Direction.from3DDataValue(this.entityData.get(DATA_ATTACHED_FACE));
    }

    public float getFacingYaw() {
        return this.entityData.get(DATA_FACING_YAW);
    }

    public int getChannel() {
        return this.entityData.get(DATA_CHANNEL);
    }

    public boolean isArmed() {
        return this.entityData.get(DATA_ARMED);
    }

    public boolean isLaserEnabled() {
        return this.entityData.get(DATA_LASER_ENABLED);
    }

    public float getLaserEndDist() {
        return this.entityData.get(DATA_LASER_END_DIST);
    }

    public int getState() {
        return this.entityData.get(DATA_STATE);
    }

    public int getStateTicks() {
        return this.entityData.get(DATA_STATE_TICKS);
    }

    @Nullable
    public UUID getOwnerUuid() {
        return this.entityData.get(DATA_OWNER_UUID).orElse(null);
    }

    public boolean isOwnedBy(@Nullable Player player) {
        if (player == null) {
            return false;
        }
        UUID owner = getOwnerUuid();
        return owner != null && owner.equals(player.getUUID());
    }

    public boolean isRemoteDetonatable() {
        return getSpec().isRemoteDetonatable();
    }

    public Vec3 getForwardVector() {
        float rad = getFacingYaw() * Mth.DEG_TO_RAD;
        return new Vec3(-Mth.sin(rad), 0.0D, Mth.cos(rad));
    }

    public Vec3 getOutwardNormal() {
        return Vec3.atLowerCornerOf(getAttachedFace().getNormal());
    }

    public Vec3 getLaserOrigin() {
        double forwardOffset = 0.065D;
        double lensHeight = switch (getSpec().id()) {
            case "mine_ru_mon90" -> 0.395D;
            case "mine_cn_type66" -> 0.330D;
            case "mine_cn_glj08_smart" -> 0.340D;
            default -> 0.240D;
        };
        return position().add(0.0D, lensHeight, 0.0D).add(getForwardVector().scale(forwardOffset));
    }

    public Vec3 getTripwireAnchorPos() {
        if (isBuried()) {
            return position().add(0.0D, 0.032D, 0.0D);
        }
        if (getAttachedFace() == Direction.UP) {
            return position().add(0.0D, Mth.clamp(getSpec().hitboxHeight() * 0.68D, 0.09D, 0.24D), 0.0D);
        }
        return position().add(0.0D, getSpec().hitboxHeight() * 0.5D, 0.0D);
    }

    public boolean isBuried() {
        return this.entityData.get(DATA_BURIED);
    }

    public float getBuryProgress() {
        return this.entityData.get(DATA_BURY_PROGRESS);
    }

    public void setBuryProgress(float progress) {
        this.entityData.set(DATA_BURY_PROGRESS, Mth.clamp(progress, 0.0F, 1.0F));
    }

    public void setBuried(boolean buried) {
        this.entityData.set(DATA_BURIED, buried);
        this.entityData.set(DATA_BURY_PROGRESS, buried ? 1.0F : 0.0F);
    }

    public BlockPos getSupportingBlockPos() {
        return this.attachedBlockPos != null
                ? this.attachedBlockPos
                : BlockPos.containing(getX(), getY() - 0.08D, getZ());
    }

    public boolean isBuryableOrdnanceType() {
        OrdnanceSpec.OrdnanceKind kind = getSpec().kind();
        return kind == OrdnanceSpec.OrdnanceKind.PRESSURE_MINE
                || kind == OrdnanceSpec.OrdnanceKind.BOUNCING_MINE
                || kind == OrdnanceSpec.OrdnanceKind.REMOTE_C4;
    }

    public boolean isOnDiggableGround() {
        if (getAttachedFace() != Direction.UP) {
            return false;
        }
        BlockPos support = getSupportingBlockPos();
        return this.level().getBlockState(support).is(BlockTags.MINEABLE_WITH_SHOVEL);
    }

    private void launchBouncingMine(ServerLevel level) {
        level.playSound(null, getX(), getY(), getZ(),
                BlastSounds.MINE_TRIGGER_CLICK.get(), SoundSource.BLOCKS, 0.95F, 1.12F);
        level.playSound(null, getX(), getY(), getZ(),
                BlastSounds.MINE_BOUNCE_LAUNCH.get(), SoundSource.BLOCKS, 0.95F, 1.05F);
        if (isBuried()) {
            BlockState groundState = level.getBlockState(getSupportingBlockPos());
            setBuried(false);
            if (!groundState.isAir()) {
                level.playSound(null, getX(), getY(), getZ(),
                        groundState.getSoundType().getBreakSound(), SoundSource.BLOCKS, 0.85F, 0.92F);
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, groundState),
                        getX(), getY() + 0.06D, getZ(), 18, 0.18D, 0.14D, 0.18D, 0.14D);
            }
        }
        level.sendParticles(ParticleTypes.FLAME, getX(), getY() + 0.08D, getZ(), 6, 0.08D, 0.04D, 0.08D, 0.04D);
        level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, getX(), getY() + 0.08D, getZ(), 6, 0.08D, 0.04D, 0.08D, 0.02D);
        this.bounceStartY = (float) getY();
        this.bounceTicks = 0;
        this.entityData.set(DATA_STATE, STATE_BOUNCING);
        this.entityData.set(DATA_STATE_TICKS, 0);
    }

    public void triggerFromTripwire(@Nullable Entity triggerer, int chainDepth) {
        if (this.detonated || getState() != STATE_IDLE || !(level() instanceof ServerLevel sl)) {
            return;
        }
        this.sympatheticChainDepth = Math.max(this.sympatheticChainDepth, chainDepth);
        OrdnanceSpec spec = getSpec();
        if (spec.kind() == OrdnanceSpec.OrdnanceKind.BOUNCING_MINE) {
            launchBouncingMine(sl);
        } else {
            sl.playSound(null, getX(), getY(), getZ(),
                    BlastSounds.MINE_TRIGGER_CLICK.get(), SoundSource.BLOCKS, 0.95F, 1.12F);
            this.countdownTicks = Math.max(2, spec.triggerFuseTicks());
            this.entityData.set(DATA_STATE, STATE_COUNTDOWN);
            this.entityData.set(DATA_STATE_TICKS, this.countdownTicks);
        }
    }

    public void triggerRemoteDetonation(@Nullable Entity triggerer, int delayTicks) {
        if (this.detonated || getState() != STATE_IDLE || !(level() instanceof ServerLevel)) {
            return;
        }
        int clamped = Math.max(1, delayTicks);
        this.countdownTicks = clamped;
        this.entityData.set(DATA_STATE, STATE_COUNTDOWN);
        this.entityData.set(DATA_STATE_TICKS, clamped);
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide || this.detonated) {
            return;
        }
        ServerLevel serverLevel = (ServerLevel) this.level();
        OrdnanceSpec spec = getSpec();
        int state = getState();

        // 1. 支撑方块检测：破门条失支撑安全掉落，常规炸药/地雷坠落回地面
        if (state != STATE_BOUNCING && !this.fallingToGround && this.tickCount % 4 == 0 && this.attachedBlockPos != null) {
            if (serverLevel.isLoaded(this.attachedBlockPos) && serverLevel.getBlockState(this.attachedBlockPos).isAir()) {
                if (spec.kind() == OrdnanceSpec.OrdnanceKind.BREACH_CHARGE) {
                    if (state == STATE_COUNTDOWN) {
                        detonateNow(resolveOwner(serverLevel), this.sympatheticChainDepth);
                        return;
                    }
                    Item item = BlastItems.getOrdnanceItem(spec.id());
                    if (item != null) {
                        spawnAtLocation(new ItemStack(item));
                    }
                    discard();
                    return;
                }
                this.fallingToGround = true;
                if (isBuried()) {
                    setBuried(false);
                }
            }
        }

        // 2. 失支撑自由坠落贴地
        if (this.fallingToGround) {
            double nextY = getY() - 0.22D;
            BlockPos checkPos = BlockPos.containing(getX(), nextY - 0.02D, getZ());
            if (serverLevel.isLoaded(checkPos) && !serverLevel.getBlockState(checkPos).getCollisionShape(serverLevel, checkPos).isEmpty()) {
                double topY = checkPos.getY() + serverLevel.getBlockState(checkPos).getCollisionShape(serverLevel, checkPos).max(Direction.Axis.Y);
                setPos(getX(), Math.max(nextY, topY), getZ());
                this.attachedBlockPos = checkPos;
                this.entityData.set(DATA_ATTACHED_FACE, Direction.UP.get3DDataValue());
                this.fallingToGround = false;
                serverLevel.playSound(null, getX(), getY(), getZ(),
                        BlastSounds.GRENADE_BOUNCE_SOFT.get(), SoundSource.BLOCKS, 0.50F, 0.95F);
            } else {
                setPos(getX(), nextY, getZ());
                if (getY() < serverLevel.getMinBuildHeight() - 8) {
                    discard();
                    return;
                }
            }
        }

        // 3. 待机部署预备计时
        if (this.armTicksRemaining > 0) {
            this.armTicksRemaining--;
            if (this.armTicksRemaining == 0) {
                this.entityData.set(DATA_ARMED, true);
                serverLevel.playSound(null, getX(), getY(), getZ(),
                        BlastSounds.EXPLOSIVE_BEEP.get(), SoundSource.BLOCKS, 0.45F, 1.35F);
                if (spec.kind() == OrdnanceSpec.OrdnanceKind.CLAYMORE && isLaserEnabled()) {
                    updateClaymoreLaserDist(serverLevel, spec);
                }
            }
        }

        // 4. 倒计时引爆态（遥控延迟 / 压发瞬延 / 破门定时 / 连锁殉爆）
        if (state == STATE_COUNTDOWN) {
            this.countdownTicks--;
            this.entityData.set(DATA_STATE_TICKS, Math.max(0, this.countdownTicks));
            if (spec.kind() == OrdnanceSpec.OrdnanceKind.BREACH_CHARGE && this.countdownTicks > 0) {
                boolean beep = (this.countdownTicks > 30 && this.countdownTicks % 15 == 0)
                        || (this.countdownTicks > 15 && this.countdownTicks <= 30 && this.countdownTicks % 8 == 0)
                        || (this.countdownTicks <= 15 && this.countdownTicks % 4 == 0);
                if (beep) {
                    float pitch = 1.15F + 0.65F * (1.0F - this.countdownTicks / 60.0F);
                    serverLevel.playSound(null, getX(), getY(), getZ(),
                            BlastSounds.EXPLOSIVE_BEEP.get(), SoundSource.BLOCKS, 0.70F, pitch);
                }
            }
            if (this.countdownTicks <= 0) {
                if (!tryConsumeDetonationBudget(serverLevel)) {
                    this.countdownTicks = 1;
                    this.entityData.set(DATA_STATE_TICKS, 1);
                    return;
                }
                detonateNow(resolveOwner(serverLevel), this.sympatheticChainDepth);
            }
            return;
        }

        // 5. 跳雷垂直抛升空爆态
        if (state == STATE_BOUNCING) {
            this.bounceTicks++;
            this.entityData.set(DATA_STATE_TICKS, this.bounceTicks);
            int total = Math.max(1, spec.triggerFuseTicks());
            float t = Mth.clamp((float) this.bounceTicks / total, 0.0F, 1.0F);
            float eased = 1.0F - (1.0F - t) * (1.0F - t);
            double desiredY = this.bounceStartY + spec.bounceHeight() * eased;

            Vec3 curHead = new Vec3(getX(), getY() + spec.hitboxHeight(), getZ());
            Vec3 targetHead = new Vec3(getX(), desiredY + spec.hitboxHeight(), getZ());
            BlockHitResult ceilHit = serverLevel.clip(new ClipContext(
                    curHead, targetHead, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this
            ));
            double clampedY = desiredY;
            if (ceilHit.getType() != HitResult.Type.MISS) {
                clampedY = Math.max(getY(), ceilHit.getLocation().y - spec.hitboxHeight() - 0.04D);
            }
            setPos(getX(), clampedY, getZ());
            serverLevel.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE,
                    getX(), getY(), getZ(), 2, 0.04D, 0.02D, 0.04D, 0.01D);

            if (this.bounceTicks >= total) {
                if (!tryConsumeDetonationBudget(serverLevel)) {
                    return;
                }
                detonateNow(resolveOwner(serverLevel), this.sympatheticChainDepth);
            }
            return;
        }

        // 6. 武装待命触发检测（每 2 tick 扫描一次，低开销高响应）
        if (state == STATE_IDLE && isArmed() && (this.tickCount % 2 == 0)) {
            if (spec.kind() == OrdnanceSpec.OrdnanceKind.CLAYMORE && isLaserEnabled()) {
                tickClaymoreLaserTrigger(serverLevel, spec);
            } else if (spec.kind() == OrdnanceSpec.OrdnanceKind.PRESSURE_MINE
                    || spec.kind() == OrdnanceSpec.OrdnanceKind.BOUNCING_MINE) {
                tickMineProximityTrigger(serverLevel, spec);
            }
        }
    }

    private float updateClaymoreLaserDist(ServerLevel level, OrdnanceSpec spec) {
        Vec3 origin = getLaserOrigin();
        Vec3 fwd = getForwardVector();
        Vec3 maxEnd = origin.add(fwd.scale(spec.triggerRange()));
        BlockHitResult hit = level.clip(new ClipContext(
                origin, maxEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this
        ));
        float dist = (hit.getType() != HitResult.Type.MISS)
                ? (float) origin.distanceTo(hit.getLocation())
                : spec.triggerRange();
        if (Math.abs(dist - getLaserEndDist()) > 0.04F) {
            this.entityData.set(DATA_LASER_END_DIST, dist);
        }
        return dist;
    }

    private void tickClaymoreLaserTrigger(ServerLevel level, OrdnanceSpec spec) {
        float beamLen = updateClaymoreLaserDist(level, spec);
        Vec3 origin = getLaserOrigin();
        Vec3 end = origin.add(getForwardVector().scale(beamLen));
        AABB scan = new AABB(origin, end).inflate(0.35D);
        LivingEntity ownerEntity = resolveOwner(level);
        UUID ownerUuid = getOwnerUuid();

        List<LivingEntity> list = level.getEntitiesOfClass(
                LivingEntity.class, scan, e -> e.isAlive() && !e.isSpectator()
        );
        for (LivingEntity target : list) {
            if (spec.iffFriendly()) {
                if (ownerUuid != null && ownerUuid.equals(target.getUUID())) {
                    continue;
                }
                if (ownerEntity != null && ownerEntity.isAlliedTo(target)) {
                    continue;
                }
            }
            if (target.getBoundingBox().clip(origin, end).isPresent()) {
                level.playSound(null, getX(), getY(), getZ(),
                        BlastSounds.MINE_TRIGGER_CLICK.get(), SoundSource.BLOCKS, 0.90F, 1.15F);
                this.countdownTicks = Math.max(1, spec.triggerFuseTicks());
                this.entityData.set(DATA_STATE, STATE_COUNTDOWN);
                this.entityData.set(DATA_STATE_TICKS, this.countdownTicks);
                return;
            }
        }
    }

    private void tickMineProximityTrigger(ServerLevel level, OrdnanceSpec spec) {
        double r = spec.triggerRange();
        double rSq = r * r;
        AABB scan = getBoundingBox().inflate(r, 0.48D, r);
        List<LivingEntity> list = level.getEntitiesOfClass(
                LivingEntity.class, scan, e -> e.isAlive() && !e.isSpectator()
        );
        for (LivingEntity target : list) {
            double dx = target.getX() - getX();
            double dz = target.getZ() - getZ();
            if (dx * dx + dz * dz > rSq) {
                continue;
            }
            if (Math.abs(target.getY() - getY()) > 0.48D) {
                continue;
            }
            if (spec.kind() == OrdnanceSpec.OrdnanceKind.PRESSURE_MINE) {
                level.playSound(null, getX(), getY(), getZ(),
                        BlastSounds.MINE_TRIGGER_CLICK.get(), SoundSource.BLOCKS, 0.95F, 1.10F);
                this.countdownTicks = Math.max(1, spec.triggerFuseTicks());
                this.entityData.set(DATA_STATE, STATE_COUNTDOWN);
                this.entityData.set(DATA_STATE_TICKS, this.countdownTicks);
            } else {
                launchBouncingMine(level);
            }
            return;
        }
    }

    public void detonateNow(@Nullable Entity triggerer, int chainDepth) {
        if (this.detonated || !(this.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        this.detonated = true;
        OrdnanceSpec spec = getSpec();
        Vec3 blastCenter = position().add(0.0D, spec.hitboxHeight() * 0.5D, 0.0D);
        Entity owner = resolveOwner(serverLevel);
        if (owner == null) {
            owner = triggerer;
        }
        Direction face = getAttachedFace();
        Vec3 fwd = getForwardVector();
        Vec3 outward = getOutwardNormal();
        BlockPos anchorPos = this.attachedBlockPos != null
                ? this.attachedBlockPos
                : blockPosition().relative(face.getOpposite());

        discard();

        switch (spec.kind()) {
            case REMOTE_C4 -> {
                if (spec.isDirectional()) {
                    Vec3 jetDir = (face == Direction.UP || face == Direction.DOWN)
                            ? fwd
                            : Vec3.atLowerCornerOf(face.getOpposite().getNormal());
                    BlastDetonationEngine.applyOrdnanceTerrainDestruction(serverLevel, blastCenter, spec, face, fwd, owner);
                    BlastDetonationEngine.detonateDirectionalCone(
                            serverLevel, blastCenter, jetDir,
                            spec.coneHalfAngleDeg(), spec.coneRange(),
                            owner, this,
                            spec.overpressureDamage(), spec.shrapnelCount(), spec.shrapnelDamage(),
                            spec.shockMult(), spec.backBlastRadius(), chainDepth, false,
                            BlastDetonationEngine.AUDIO_FLAG_HEAVY_C4
                    );
                } else {
                    BlastDetonationEngine.detonateOmnidirectional(
                            serverLevel, blastCenter, owner, this,
                            spec.blastRadius(), spec.overpressureDamage(),
                            spec.shrapnelCount(), spec.shrapnelDamage(),
                            spec.thermobaric(), spec.shockMult(), false, chainDepth, false,
                            spec.thermobaric() ? 0 : BlastDetonationEngine.AUDIO_FLAG_HEAVY_C4
                    );
                    BlastDetonationEngine.applyOrdnanceTerrainDestruction(serverLevel, blastCenter, spec, face, fwd, owner);
                }
            }
            case CLAYMORE -> {
                BlastDetonationEngine.detonateDirectionalCone(
                        serverLevel, blastCenter, fwd,
                        spec.coneHalfAngleDeg(), spec.coneRange(),
                        owner, this,
                        spec.overpressureDamage(), spec.shrapnelCount(), spec.shrapnelDamage(),
                        spec.shockMult(), spec.backBlastRadius(), chainDepth, false
                );
                BlastDetonationEngine.applyOrdnanceTerrainDestruction(serverLevel, blastCenter, spec, face, fwd, owner);
            }
            case PRESSURE_MINE -> {
                BlastDetonationEngine.detonateOmnidirectional(
                        serverLevel, blastCenter, owner, this,
                        spec.blastRadius(), spec.overpressureDamage(),
                        spec.shrapnelCount(), spec.shrapnelDamage(),
                        false, spec.shockMult(), false, chainDepth, false
                );
                BlastDetonationEngine.applyOrdnanceTerrainDestruction(serverLevel, blastCenter, spec, face, fwd, owner);
            }
            case BOUNCING_MINE -> {
                BlastDetonationEngine.detonateOmnidirectional(
                        serverLevel, blastCenter, owner, this,
                        spec.blastRadius(), spec.overpressureDamage(),
                        spec.shrapnelCount(), spec.shrapnelDamage(),
                        false, spec.shockMult(), true, chainDepth, false
                );
                BlastDetonationEngine.applyOrdnanceTerrainDestruction(serverLevel, blastCenter, spec, face, fwd, owner);
            }
            case BREACH_CHARGE -> BlastDetonationEngine.detonateBreachCharge(
                    serverLevel, anchorPos, face, owner, this,
                    spec.blastRadius(), spec.overpressureDamage(),
                    spec.breachFlash(), spec.breachPowerTier()
            );
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (this.detonated || !(this.level() instanceof ServerLevel)) {
            return false;
        }
        if (source.is(DamageTypeTags.IS_EXPLOSION)) {
            int nextDepth = Math.min(BlastDetonationEngine.MAX_SYMPATHETIC_CHAIN_DEPTH, this.sympatheticChainDepth + 1);
            onSympatheticBlast(position(), nextDepth);
            return true;
        }
        if (source.is(DamageTypeTags.IS_PROJECTILE)
                || source.getDirectEntity() != null
                || amount >= 2.0F) {
            detonateNow(source.getEntity(), 0);
            return true;
        }
        this.level().playSound(null, getX(), getY(), getZ(),
                BlastSounds.GRENADE_BOUNCE_HARD.get(), SoundSource.BLOCKS, 0.45F, 1.20F);
        return false;
    }

    @Override
    public void onSympatheticBlast(Vec3 blastCenter, int nextChainDepth) {
        if (!this.detonated && getState() == STATE_IDLE) {
            this.sympatheticChainDepth = Math.max(this.sympatheticChainDepth, nextChainDepth);
            this.countdownTicks = 2;
            this.entityData.set(DATA_STATE, STATE_COUNTDOWN);
            this.entityData.set(DATA_STATE_TICKS, 2);
        }
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (held.getItem() instanceof DefusePliersItem || held.getItem() instanceof EntrenchingShovelItem) {
            return InteractionResult.PASS;
        }
        if (held.getItem() instanceof TripwireKitItem) {
            if (player.isShiftKeyDown() && TripwireKitItem.hasPendingAnchor(held)) {
                if (player instanceof ServerPlayer sp) {
                    return TripwireKitItem.finishOrCancelPending(sp, held);
                }
                return InteractionResult.SUCCESS;
            }
            if (player instanceof ServerPlayer sp) {
                return TripwireKitItem.handleExplosiveInteract(sp, held, this);
            }
            return InteractionResult.sidedSuccess(this.level().isClientSide);
        }
        if (!(player instanceof ServerPlayer sp)) {
            return InteractionResult.sidedSuccess(this.level().isClientSide);
        }
        OrdnanceSpec spec = getSpec();

        // 1. 潜行 + 起爆器右键：将遥控炸药/阔剑/破门条重绑到当前起爆器频道
        if (player.isShiftKeyDown() && held.getItem() instanceof DetonatorItem && isRemoteDetonatable()
                && (isOwnedBy(sp) || sp.isCreative())) {
            int ch = DetonatorItem.getChannel(held);
            this.entityData.set(DATA_CHANNEL, ch);
            this.level().playSound(null, getX(), getY(), getZ(),
                    BlastSounds.DETONATOR_CLICK.get(), SoundSource.PLAYERS, 0.80F, 1.15F);
            sp.displayClientMessage(Component.translatable("msg.tacz_bnb.ordnance.channel_bound", ch), true);
            return InteractionResult.CONSUME;
        }

        // 2. 潜行右键自有阔剑：在 IR 红外激光触发 / 纯遥控双模间切换
        if (player.isShiftKeyDown() && spec.kind() == OrdnanceSpec.OrdnanceKind.CLAYMORE
                && (isOwnedBy(sp) || sp.isCreative())) {
            boolean nextLaser = !isLaserEnabled();
            this.entityData.set(DATA_LASER_ENABLED, nextLaser);
            if (nextLaser && this.level() instanceof ServerLevel sl) {
                updateClaymoreLaserDist(sl, spec);
            }
            this.level().playSound(null, getX(), getY(), getZ(),
                    BlastSounds.EXPLOSIVE_BEEP.get(), SoundSource.BLOCKS, 0.65F, nextLaser ? 1.45F : 0.95F);
            sp.displayClientMessage(Component.translatable(
                    nextLaser ? "msg.tacz_bnb.ordnance.claymore_mode_ir"
                            : "msg.tacz_bnb.ordnance.claymore_mode_remote"
            ), true);
            return InteractionResult.CONSUME;
        }

        // 3. 潜行右键破门爆破条：手动启动 3.0 秒安全定时倒计时
        if (player.isShiftKeyDown() && spec.kind() == OrdnanceSpec.OrdnanceKind.BREACH_CHARGE
                && getState() == STATE_IDLE) {
            this.countdownTicks = 60;
            this.entityData.set(DATA_STATE, STATE_COUNTDOWN);
            this.entityData.set(DATA_STATE_TICKS, 60);
            this.level().playSound(null, getX(), getY(), getZ(),
                    BlastSounds.EXPLOSIVE_BEEP.get(), SoundSource.BLOCKS, 0.75F, 1.15F);
            sp.displayClientMessage(Component.translatable("msg.tacz_bnb.ordnance.breach_countdown"), true);
            return InteractionResult.CONSUME;
        }

        return InteractionResult.PASS;
    }

    @Nullable
    private LivingEntity resolveOwner(ServerLevel level) {
        UUID uuid = getOwnerUuid();
        if (uuid == null) {
            return null;
        }
        Entity e = level.getEntity(uuid);
        return e instanceof LivingEntity le ? le : null;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.contains("SpecId")) {
            String id = tag.getString("SpecId");
            if (OrdnanceSpec.byId(id) != null) {
                this.entityData.set(DATA_SPEC_ID, id);
            }
        }
        if (tag.contains("AttachedFace")) {
            this.entityData.set(DATA_ATTACHED_FACE, tag.getInt("AttachedFace"));
        }
        this.entityData.set(DATA_FACING_YAW, tag.getFloat("FacingYaw"));
        this.entityData.set(DATA_CHANNEL, Mth.clamp(tag.getInt("Channel"), 1, 4));
        this.entityData.set(DATA_ARMED, tag.getBoolean("Armed"));
        this.entityData.set(DATA_LASER_ENABLED, tag.getBoolean("LaserEnabled"));
        this.entityData.set(DATA_LASER_END_DIST, tag.getFloat("LaserEndDist"));
        this.entityData.set(DATA_STATE, tag.getInt("State"));
        this.entityData.set(DATA_STATE_TICKS, tag.getInt("StateTicks"));
        if (tag.hasUUID("Owner")) {
            this.entityData.set(DATA_OWNER_UUID, Optional.of(tag.getUUID("Owner")));
        }
        if (tag.contains("AttachedBlock")) {
            this.attachedBlockPos = NbtUtils.readBlockPos(tag.getCompound("AttachedBlock"));
        }
        this.armTicksRemaining = tag.getInt("ArmTicks");
        this.countdownTicks = tag.getInt("CountdownTicks");
        this.bounceTicks = tag.getInt("BounceTicks");
        this.bounceStartY = tag.getFloat("BounceStartY");
        this.sympatheticChainDepth = tag.getInt("ChainDepth");
        this.fallingToGround = tag.getBoolean("Falling");
        setBuried(tag.getBoolean("Buried"));
        this.refreshDimensions();
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putString("SpecId", getSpecId());
        tag.putInt("AttachedFace", getAttachedFace().get3DDataValue());
        tag.putFloat("FacingYaw", getFacingYaw());
        tag.putInt("Channel", getChannel());
        tag.putBoolean("Armed", isArmed());
        tag.putBoolean("LaserEnabled", isLaserEnabled());
        tag.putFloat("LaserEndDist", getLaserEndDist());
        tag.putInt("State", getState());
        tag.putInt("StateTicks", getStateTicks());
        UUID owner = getOwnerUuid();
        if (owner != null) {
            tag.putUUID("Owner", owner);
        }
        if (this.attachedBlockPos != null) {
            tag.put("AttachedBlock", NbtUtils.writeBlockPos(this.attachedBlockPos));
        }
        tag.putInt("ArmTicks", this.armTicksRemaining);
        tag.putInt("CountdownTicks", this.countdownTicks);
        tag.putInt("BounceTicks", this.bounceTicks);
        tag.putFloat("BounceStartY", this.bounceStartY);
        tag.putInt("ChainDepth", this.sympatheticChainDepth);
        tag.putBoolean("Falling", this.fallingToGround);
        tag.putBoolean("Buried", isBuried());
    }
}
