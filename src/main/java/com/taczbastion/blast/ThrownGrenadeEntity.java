package com.taczbastion.blast;

import com.taczbastion.BastionConfig;
import com.taczbastion.combat.BlastDamageHandler;
import com.taczbastion.entity.BallisticDummyEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractGlassBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.StainedGlassBlock;
import net.minecraft.world.level.block.StainedGlassPaneBlock;
import net.minecraft.world.level.block.TintedGlassBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 战术投掷物抛射体实体：
 * - 同步型号 ID、拉环/握片状态、剩余引信与预拉燃标记，供 3D 翻滚渲染器驱动骨骼隐藏；
 * - 区分硬面（石/金属沉重低弹跳）与软面（泥/沙/雪/木高阻尼定落），高速破窗穿玻璃；
 * - 支持四类引信（握片延时、拉火即燃、碰炸/延时双模、玻璃瓶触地即碎燃）；
 * - 爆破采用三高度（脚/胸/头）地形掩体遮蔽采样 + 确定性距离破片分布 + 超压衰减，单次聚合交由 {@link BlastDamageHandler#applyGrenadeBlast} 结算。
 */
public class ThrownGrenadeEntity extends ThrowableProjectile {

    private static final EntityDataAccessor<String> DATA_GRENADE_ID =
            SynchedEntityData.defineId(ThrownGrenadeEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> DATA_PIN_PULLED =
            SynchedEntityData.defineId(ThrownGrenadeEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_SPOON_EJECTED =
            SynchedEntityData.defineId(ThrownGrenadeEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_FUSE_REMAINING =
            SynchedEntityData.defineId(ThrownGrenadeEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_LIVE_COOKED =
            SynchedEntityData.defineId(ThrownGrenadeEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_CAN_SHATTER_GLASS =
            SynchedEntityData.defineId(ThrownGrenadeEntity.class, EntityDataSerializers.BOOLEAN);

    private int serverFuseRemaining = 80;
    private int flightTicks = 0;
    private boolean settled = false;
    private boolean detonated = false;
    private int multiBangRemaining = 0;
    private int multiBangCooldown = 0;
    private int sympatheticChainDepth = 0;
    private boolean sympatheticTriggered = false;

    public ThrownGrenadeEntity(EntityType<? extends ThrownGrenadeEntity> type, Level level) {
        super(type, level);
    }

    public ThrownGrenadeEntity(
            Level level,
            LivingEntity owner,
            GrenadeSpec spec,
            int fuseTicks,
            boolean pinPulled,
            boolean spoonEjected,
            boolean liveCooked
    ) {
        super(BlastEntities.THROWN_GRENADE.get(), owner, level);
        int clampedFuse = Math.max(0, fuseTicks);
        this.serverFuseRemaining = clampedFuse;
        this.entityData.set(DATA_GRENADE_ID, spec.id());
        this.entityData.set(DATA_PIN_PULLED, pinPulled);
        this.entityData.set(DATA_SPOON_EJECTED, spoonEjected);
        this.entityData.set(DATA_FUSE_REMAINING, clampedFuse);
        this.entityData.set(DATA_LIVE_COOKED, liveCooked);
        this.entityData.set(DATA_CAN_SHATTER_GLASS,
                BastionConfig.BLAST_DESTRUCTION_MODE.get() != BastionConfig.BlastDestructionMode.NONE);
    }

    /**
     * 安全生成绊雷诡雷实体：使用无 owner 构造再按需绑定，确保原部署者离线或已阵亡时不触发 NPE。
     */
    public static void spawnBoobyTrap(
            ServerLevel level,
            Vec3 pos,
            @Nullable LivingEntity owner,
            GrenadeSpec spec,
            int fuseTicks,
            int sympatheticDepth
    ) {
        if (level == null || pos == null || spec == null) {
            return;
        }
        ThrownGrenadeEntity entity = new ThrownGrenadeEntity(BlastEntities.THROWN_GRENADE.get(), level);
        entity.setPos(pos.x, pos.y, pos.z);
        if (owner != null) {
            entity.setOwner(owner);
        }
        int clampedFuse = Math.max(1, fuseTicks);
        entity.serverFuseRemaining = clampedFuse;
        entity.sympatheticChainDepth = Math.max(0, sympatheticDepth);
        entity.entityData.set(DATA_GRENADE_ID, spec.id());
        entity.entityData.set(DATA_PIN_PULLED, true);
        entity.entityData.set(DATA_SPOON_EJECTED, true);
        entity.entityData.set(DATA_FUSE_REMAINING, clampedFuse);
        entity.entityData.set(DATA_LIVE_COOKED, true);
        entity.entityData.set(DATA_CAN_SHATTER_GLASS,
                BastionConfig.BLAST_DESTRUCTION_MODE.get() != BastionConfig.BlastDestructionMode.NONE);
        entity.setDeltaMovement(0.0D, 0.05D, 0.0D);
        level.addFreshEntity(entity);
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_GRENADE_ID, GrenadeSpec.US_M67.id());
        this.entityData.define(DATA_PIN_PULLED, true);
        this.entityData.define(DATA_SPOON_EJECTED, true);
        this.entityData.define(DATA_FUSE_REMAINING, 80);
        this.entityData.define(DATA_LIVE_COOKED, false);
        this.entityData.define(DATA_CAN_SHATTER_GLASS, true);
    }

    public String getGrenadeId() {
        return this.entityData.get(DATA_GRENADE_ID);
    }

    /** 供客户端渲染器 {@code ThrownGrenadeRenderer} 直接读取模型键。 */
    public String getModelKey() {
        return getGrenadeId();
    }

    public boolean isPinPulled() {
        return this.entityData.get(DATA_PIN_PULLED);
    }

    public boolean isSpoonEjected() {
        return this.entityData.get(DATA_SPOON_EJECTED);
    }

    public int getFuseRemaining() {
        return !this.level().isClientSide ? this.serverFuseRemaining : this.entityData.get(DATA_FUSE_REMAINING);
    }

    public boolean isLiveCooked() {
        return this.entityData.get(DATA_LIVE_COOKED);
    }

    public boolean canShatterGlass() {
        return this.level().isClientSide
                ? this.entityData.get(DATA_CAN_SHATTER_GLASS)
                : (BastionConfig.BLAST_DESTRUCTION_MODE.get() != BastionConfig.BlastDestructionMode.NONE);
    }

    public GrenadeSpec getSpec() {
        GrenadeSpec spec = GrenadeSpec.of(getGrenadeId());
        return spec != null ? spec : GrenadeSpec.US_M67;
    }

    @Override
    protected float getGravity() {
        return 0.042f;
    }

    @Override
    public void tick() {
        // 多响闪光弹连续脉冲阶段（原地停稳，按间隔依次爆响）
        if (!this.level().isClientSide && this.multiBangRemaining > 0) {
            this.setDeltaMovement(Vec3.ZERO);
            this.multiBangCooldown--;
            if (this.multiBangCooldown <= 0) {
                GrenadeSpec spec = getSpec();
                triggerFlashPulse(spec, true);
                this.multiBangRemaining--;
                this.multiBangCooldown = Math.max(1, spec.multiBangIntervalTicks());
                if (this.multiBangRemaining <= 0) {
                    this.discard();
                }
            }
            return;
        }

        if (this.level().isClientSide && this.settled && !this.isNoGravity()) {
            this.settled = false;
            this.setOnGround(false);
        }

        if (this.settled) {
            if (this.tickCount % 4 == 0) {
                BlockPos below = BlockPos.containing(this.getX(), this.getY() - 0.12, this.getZ());
                BlockState belowState = this.level().getBlockState(below);
                if (belowState.getCollisionShape(this.level(), below).isEmpty()) {
                    this.settled = false;
                    this.setNoGravity(false);
                    this.setOnGround(false);
                }
            }
            if (this.settled) {
                this.setDeltaMovement(Vec3.ZERO);
                this.setOnGround(true);
            }
        } else if (this.level().isClientSide) {
            if (this.isNoGravity() && this.getDeltaMovement().lengthSqr() < 0.002) {
                // 服务端落地静止时同步了 NoGravity 标志，客户端同步置 onGround 供渲染器平稳横卧
                this.setOnGround(true);
            } else if (!this.isNoGravity() && this.getDeltaMovement().lengthSqr() > 0.005D) {
                this.setOnGround(false);
            }
        }

        super.tick();
        this.flightTicks++;

        if (this.level().isClientSide) {
            spawnFlightTrailParticles();
            return;
        }

        if (!this.detonated) {
            this.serverFuseRemaining = Math.max(0, this.serverFuseRemaining - 1);
            if (this.serverFuseRemaining <= 0) {
                detonateNow();
            }
        }
    }

    private void spawnFlightTrailParticles() {
        GrenadeSpec spec = getSpec();
        if (spec.fuseType() == GrenadeSpec.FuseType.IMPACT_GLASS) {
            this.level().addParticle(ParticleTypes.FLAME,
                    this.getX(), this.getY() + 0.14, this.getZ(),
                    (this.random.nextDouble() - 0.5) * 0.02, 0.02, (this.random.nextDouble() - 0.5) * 0.02);
            if (this.tickCount % 2 == 0) {
                this.level().addParticle(ParticleTypes.SMOKE,
                        this.getX(), this.getY() + 0.16, this.getZ(),
                        0.0, 0.025, 0.0);
            }
        } else if (spec.fuseType() == GrenadeSpec.FuseType.PULL_FRICTION || spec.isIncendiary()) {
            if (this.tickCount % 2 == 0) {
                this.level().addParticle(ParticleTypes.SMOKE,
                        this.getX(), this.getY() + 0.10, this.getZ(),
                        0.0, 0.015, 0.0);
            }
        } else if (this.isSpoonEjected() && this.tickCount % 4 == 0) {
            this.level().addParticle(ParticleTypes.SMOKE,
                    this.getX(), this.getY() + 0.08, this.getZ(),
                    0.0, 0.01, 0.0);
        }
    }

    @Override
    public void lerpMotion(double x, double y, double z) {
        if (x * x + y * y + z * z > 0.0025D) {
            this.settled = false;
            this.setOnGround(false);
        }
        super.lerpMotion(x, y, z);
    }

    /**
     * 响应邻近爆炸冲击波的掀飞与贴脸短延迟连锁殉爆（供 Phase 1 手雷与 Phase 2 布设爆破物通用）。
     */
    public void handleNearbyBlast(
            Vec3 blastCenter,
            double dist,
            Vec3 dir,
            float rayTrans,
            double power,
            boolean allowPush,
            boolean allowSymp,
            boolean thermobaric,
            int parentChainDepth
    ) {
        if (this.detonated || this.multiBangRemaining > 0) {
            return;
        }
        boolean sympTriggeredNow = false;
        if (allowSymp && rayTrans > 0.45f) {
            GrenadeSpec otherSpec = getSpec();
            GrenadeSpec.Category cat = otherSpec.category();
            if (otherSpec.fuseType() == GrenadeSpec.FuseType.IMPACT_GLASS && dist < 2.4D) {
                triggerSympatheticDetonation(1, parentChainDepth + 1);
                sympTriggeredNow = true;
            } else if ((cat == GrenadeSpec.Category.FRAG
                    || cat == GrenadeSpec.Category.OFFENSIVE
                    || cat == GrenadeSpec.Category.THERMOBARIC
                    || cat == GrenadeSpec.Category.WHITE_PHOSPHORUS) && dist < 1.25D) {
                float prob = dist < 0.85D ? 1.0f : (thermobaric ? 0.85f : 0.65f);
                if (this.random.nextFloat() < prob) {
                    triggerSympatheticDetonation(2 + this.random.nextInt(3), parentChainDepth + 1);
                    sympTriggeredNow = true;
                }
            }
        }
        if (allowPush && power > 0.04D) {
            double grenadePower = sympTriggeredNow ? power * 0.45D : power;
            double vy = Math.min(0.62D, Math.max(dir.y * grenadePower, 0.16D + grenadePower * 0.34D));
            if (this.settled) {
                vy = Math.max(vy, 0.14D);
            }
            applyBlastImpulse(new Vec3(dir.x * grenadePower, vy, dir.z * grenadePower));
        }
    }

    /** 受到附近爆炸冲击波作用时唤醒静止态并赋予三维掀飞速度。 */
    public void applyBlastImpulse(Vec3 impulse) {
        if (this.level().isClientSide || this.detonated || this.multiBangRemaining > 0 || impulse == null) {
            return;
        }
        if (this.settled) {
            this.setPos(this.getX(), this.getY() + 0.08D, this.getZ());
        }
        this.settled = false;
        this.setNoGravity(false);
        this.setOnGround(false);
        Vec3 nextVel = this.getDeltaMovement().add(impulse);
        double lenSq = nextVel.lengthSqr();
        if (lenSq > 1.85D * 1.85D) {
            nextVel = nextVel.scale(1.85D / Math.sqrt(lenSq));
        }
        this.setDeltaMovement(nextVel);
        this.hasImpulse = true;
        this.hurtMarked = true;
    }

    /** 极近距离遭遇实线爆炸时触发短延迟连锁殉爆（仅限高爆/温压/白磷/玻璃燃烧瓶）。 */
    public void triggerSympatheticDetonation(int delayTicks, int nextChainDepth) {
        if (this.level().isClientSide || this.detonated || this.sympatheticTriggered) {
            return;
        }
        this.sympatheticTriggered = true;
        this.sympatheticChainDepth = Math.max(this.sympatheticChainDepth, nextChainDepth);
        if (getSpec().fuseType() == GrenadeSpec.FuseType.IMPACT_GLASS) {
            this.level().playSound(null, this.getX(), this.getY(), this.getZ(),
                    BlastSounds.GRENADE_GLASS_BREAK.get(), SoundSource.NEUTRAL,
                    1.25f, 0.95f + this.random.nextFloat() * 0.15f);
            this.serverFuseRemaining = Math.min(this.serverFuseRemaining, Math.max(1, delayTicks));
        } else {
            this.serverFuseRemaining = Math.min(this.serverFuseRemaining, Math.max(2, delayTicks));
        }
        this.entityData.set(DATA_FUSE_REMAINING, this.serverFuseRemaining);
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        if (this.detonated) {
            return;
        }
        BlockPos pos = result.getBlockPos();
        BlockState state = this.level().getBlockState(pos);
        GrenadeSpec spec = getSpec();

        // 燃烧瓶（IMPACT_GLASS）：双端立即清零速度防止碎裂前穿墙一帧，服务端即刻碎裂起火
        if (spec.fuseType() == GrenadeSpec.FuseType.IMPACT_GLASS) {
            this.setDeltaMovement(Vec3.ZERO);
            this.setPos(result.getLocation());
            if (!this.level().isClientSide) {
                this.level().playSound(null, this.getX(), this.getY(), this.getZ(),
                        BlastSounds.GRENADE_GLASS_BREAK.get(), SoundSource.NEUTRAL, 1.3f, 0.95f + this.random.nextFloat() * 0.15f);
                detonateNow();
            }
            return;
        }

        // 高速破窗穿透（玻璃方块/玻璃板），客户端按服务端同步的 DATA_CAN_SHATTER_GLASS 预测
        Vec3 vel = this.getDeltaMovement();
        if (isShatterableGlass(state) && vel.lengthSqr() > 0.14 && canShatterGlass()
                && this.level().isLoaded(pos)
                && !state.hasBlockEntity()
                && state.getDestroySpeed(this.level(), pos) >= 0.0f
                && state.getBlock().getExplosionResistance() <= 6.0f) {
            if (!this.level().isClientSide) {
                this.level().destroyBlock(pos, false, this.getOwner());
                this.level().playSound(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                        BlastSounds.GRENADE_GLASS_BREAK.get(), SoundSource.BLOCKS, 1.25f, 0.95f + this.random.nextFloat() * 0.15f);
            }
            this.setDeltaMovement(vel.scale(0.72));
            return;
        }

        // 碰炸/延时双模（RGN / RGO）：离手满解除保险时间后落地即爆
        if (spec.fuseType() == GrenadeSpec.FuseType.IMPACT_HYBRID && this.flightTicks >= spec.impactArmTicks()) {
            if (!this.level().isClientSide) {
                detonateNow();
            }
            return;
        }

        // 沉重军规金属/罐体弹跳：硬面 0.28（烟雾/燃烧罐 0.15 迅速贴地），软面（沙/土/草/木）0.12
        Direction face = result.getDirection();
        Vec3 normal = Vec3.atLowerCornerOf(face.getNormal());
        double vn = vel.dot(normal);
        if (vn >= 0.0) {
            return;
        }

        boolean hard = isHardSurface(state);
        boolean heavyCanister = spec.isSmoke() || spec.isIncendiary();
        double restitution = hard ? (heavyCanister ? 0.15 : 0.28) : 0.12;
        double tangentFriction = hard ? 0.64 : 0.42;

        Vec3 vNormal = normal.scale(vn);
        Vec3 vTangent = vel.subtract(vNormal);
        Vec3 reflected = vTangent.scale(tangentFriction).subtract(vNormal.scale(restitution));

        Vec3 hitLoc = result.getLocation();
        this.setPos(hitLoc.x + normal.x * 0.05, hitLoc.y + normal.y * 0.05, hitLoc.z + normal.z * 0.05);

        if (!this.level().isClientSide && Math.abs(vn) > 0.10) {
            SoundEvent bounceSound = hard ? BlastSounds.GRENADE_BOUNCE_HARD.get() : BlastSounds.GRENADE_BOUNCE_SOFT.get();
            float vol = Mth.clamp((float) (Math.abs(vn) * 1.15), 0.22f, 1.0f);
            float pitch = 0.92f + this.random.nextFloat() * 0.18f;
            this.level().playSound(null, hitLoc.x, hitLoc.y, hitLoc.z, bounceSound, SoundSource.NEUTRAL, vol, pitch);
        }

        if (face == Direction.UP && reflected.lengthSqr() < 0.048) {
            this.settled = true;
            this.setNoGravity(true);
            this.setOnGround(true);
            this.setDeltaMovement(Vec3.ZERO);
        } else {
            this.setOnGround(false);
            this.setDeltaMovement(reflected);
        }
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        if (this.detonated) {
            return;
        }
        Entity target = result.getEntity();
        if (this.flightTicks < 5 && target == this.getOwner()) {
            return;
        }
        GrenadeSpec spec = getSpec();
        if (spec.fuseType() == GrenadeSpec.FuseType.IMPACT_GLASS) {
            this.setDeltaMovement(Vec3.ZERO);
            if (!this.level().isClientSide) {
                this.level().playSound(null, this.getX(), this.getY(), this.getZ(),
                        BlastSounds.GRENADE_GLASS_BREAK.get(), SoundSource.NEUTRAL, 1.3f, 1.0f);
                detonateNow();
            }
            return;
        }
        if (spec.fuseType() == GrenadeSpec.FuseType.IMPACT_HYBRID && this.flightTicks >= spec.impactArmTicks()) {
            if (!this.level().isClientSide) {
                detonateNow();
            }
            return;
        }

        Vec3 vel = this.getDeltaMovement();
        if (!this.level().isClientSide) {
            if (vel.lengthSqr() > 0.25 && target instanceof LivingEntity) {
                target.hurt(this.damageSources().thrown(this, this.getOwner()), 1.0f);
            }
            this.level().playSound(null, this.getX(), this.getY(), this.getZ(),
                    BlastSounds.GRENADE_BOUNCE_SOFT.get(), SoundSource.NEUTRAL, 0.55f, 1.05f);
        }
        this.setDeltaMovement(vel.scale(-0.32).add(0.0, 0.08, 0.0));
    }

    /** 权威起爆入口（既可由引信归零/碰炸触发，也可由手上拉爆过久直接调用）。 */
    public void detonateNow() {
        if (this.level().isClientSide || this.detonated) {
            return;
        }
        this.detonated = true;

        GrenadeSpec spec = getSpec();
        Vec3 center = this.position().add(0.0, 0.18, 0.0);
        Entity owner = this.getOwner();
        LivingEntity ownerLiving = (owner instanceof LivingEntity le) ? le : null;

        switch (spec.category()) {
            case FRAG, OFFENSIVE, THERMOBARIC -> {
                detonateExplosive(spec, center, owner, spec.category() == GrenadeSpec.Category.THERMOBARIC);
                this.discard();
            }
            case FLASH, MULTI_FLASH -> {
                boolean multi = spec.multiBangCount() > 1;
                triggerFlashPulse(spec, multi);
                if (multi) {
                    this.multiBangRemaining = spec.multiBangCount() - 1;
                    this.multiBangCooldown = Math.max(1, spec.multiBangIntervalTicks());
                    this.settled = true;
                    this.setNoGravity(true);
                    this.setDeltaMovement(Vec3.ZERO);
                } else {
                    this.discard();
                }
            }
            case SMOKE, IR_SMOKE, TEAR_GAS, TOXIC_GAS -> {
                SoundEvent smokeSound = spec.instantSmokeBurst()
                        ? BlastSounds.BLAST_SMOKE_BURST.get()
                        : BlastSounds.BLAST_SMOKE_POP.get();
                this.level().playSound(null, center.x, center.y, center.z,
                        smokeSound, SoundSource.NEUTRAL, 3.2f, 0.96f + this.random.nextFloat() * 0.08f);
                TacticalSmokeCloudEntity.spawn(this.level(), center.x, center.y, center.z, spec, ownerLiving);
                this.discard();
            }
            case CORROSIVE_GAS -> {
                this.level().playSound(null, center.x, center.y, center.z,
                        BlastSounds.BLAST_SMOKE_POP.get(), SoundSource.NEUTRAL, 3.2f, 0.94f + this.random.nextFloat() * 0.08f);
                TacticalSmokeCloudEntity.spawn(this.level(), center.x, center.y, center.z, spec, ownerLiving);
                IncendiaryPoolEntity.spawnCorrosive(this.level(), center.x, center.y, center.z,
                        spec.effectiveFireRadius(), spec.effectiveFireDurationSec(), ownerLiving);
                this.discard();
            }
            case INCENDIARY -> {
                SoundEvent fireSound;
                float vol = 3.2f;
                float pitch = 0.95f + this.random.nextFloat() * 0.10f;
                if (spec.fuseType() == GrenadeSpec.FuseType.IMPACT_GLASS) {
                    fireSound = BlastSounds.BLAST_MOLOTOV_IGNITE.get();
                } else if (spec.thermiteMeltMultiplier() > 1.5f) {
                    fireSound = BlastSounds.BLAST_THERMITE_IGNITE.get();
                    vol = 3.4f;
                } else {
                    fireSound = BlastSounds.BLAST_MOLOTOV_IGNITE.get();
                    pitch = 0.86f + this.random.nextFloat() * 0.10f;
                }
                this.level().playSound(null, center.x, center.y, center.z,
                        fireSound, SoundSource.NEUTRAL, vol, pitch);
                IncendiaryPoolEntity.spawn(this.level(), center.x, center.y, center.z, spec, ownerLiving);
                this.discard();
            }
            case WHITE_PHOSPHORUS -> {
                this.level().playSound(null, center.x, center.y, center.z,
                        BlastSounds.BLAST_SMOKE_BURST.get(), SoundSource.NEUTRAL, 3.2f, 1.0f);
                detonateWhitePhosphorusBurst(spec, center, owner);
                IncendiaryPoolEntity.spawn(this.level(), center.x, center.y, center.z, spec, ownerLiving);
                TacticalSmokeCloudEntity.spawn(this.level(), center.x, center.y, center.z, spec, ownerLiving);
                this.discard();
            }
        }
    }

    private void detonateExplosive(GrenadeSpec spec, Vec3 center, Entity owner, boolean thermobaric) {
        ServerLevel serverLevel = (ServerLevel) this.level();
        float radius = Math.max(1.0f, spec.effectiveBlastRadius());

        // 爆炸近/远场定向音效统一由 S2CGrenadeEffectPacket 在客户端穿透墙体分层播放，避免双重爆音或墙体消音
        BlastNetwork.sendEffectNear(
                serverLevel, center.x, center.y, center.z,
                165.0D,
                thermobaric ? BlastNetwork.EFFECT_THERMOBARIC : BlastNetwork.EFFECT_EXPLOSION,
                radius,
                thermobaric ? 2.6f : 1.5f,
                0
        );

        applyShrapnelAndOverpressure(serverLevel, spec, center, owner, thermobaric, false);
        applyShockwaveToNonLivingEntities(serverLevel, spec, center, radius, thermobaric, false, false);
        TacticalSmokeCloudEntity.applyBlastDispersion(serverLevel, center, radius, thermobaric, false);
        applyBlockDestruction(serverLevel, center, radius, thermobaric);
    }

    private void detonateWhitePhosphorusBurst(GrenadeSpec spec, Vec3 center, Entity owner) {
        ServerLevel serverLevel = (ServerLevel) this.level();
        float radius = Math.max(1.0f, spec.effectiveBlastRadius());
        BlastNetwork.sendEffectNear(
                serverLevel, center.x, center.y, center.z,
                165.0D,
                BlastNetwork.EFFECT_EXPLOSION,
                radius * 0.85f,
                1.2f,
                0xFFFFFF
        );
        applyShrapnelAndOverpressure(serverLevel, spec, center, owner, false, true);
        applyShockwaveToNonLivingEntities(serverLevel, spec, center, radius * 0.85f, false, true, false);
        TacticalSmokeCloudEntity.applyBlastDispersion(serverLevel, center, radius * 0.85f, false, true);
        applyBlockDestruction(serverLevel, center, radius * 0.7f, false);
    }

    private void applyShrapnelAndOverpressure(
            ServerLevel serverLevel,
            GrenadeSpec spec,
            Vec3 center,
            Entity owner,
            boolean thermobaric,
            boolean igniteHitTargets
    ) {
        float radius = Math.max(1.0f, spec.effectiveBlastRadius());
        float overpressureBase = spec.effectiveOverpressureDamage();
        int shrapnelSpecCount = Math.max(0, spec.effectiveShrapnelCount());
        float shrapnelDmg = spec.effectiveShrapnelDamage();
        float shockMult = thermobaric
                ? 1.55f
                : (spec.category() == GrenadeSpec.Category.OFFENSIVE ? 1.25f : (igniteHitTargets ? 0.75f : 1.0f));
        BlastDetonationEngine.applyOmnidirectionalDamage(
                serverLevel, center, owner, this,
                radius, overpressureBase, shrapnelSpecCount, shrapnelDmg,
                thermobaric, shockMult, true, igniteHitTargets
        );
    }

    /**
     * 爆炸冲击波无差别物理作用：委托共享 {@link BlastDetonationEngine#applyNonLivingShockwave} 推进与殉爆。
     */
    private void applyShockwaveToNonLivingEntities(
            ServerLevel serverLevel,
            GrenadeSpec spec,
            Vec3 center,
            float radius,
            boolean thermobaric,
            boolean isWp,
            boolean isFlash
    ) {
        float shockMult = thermobaric
                ? 1.55f
                : (spec.category() == GrenadeSpec.Category.OFFENSIVE ? 1.25f : (isWp ? 0.75f : 1.0f));
        BlastDetonationEngine.applyNonLivingShockwave(
                serverLevel, center, this, radius,
                thermobaric, isWp, isFlash, shockMult, this.sympatheticChainDepth
        );
    }

    /**
     * 向下扫描首个实心承载地面或流体顶面 Y（自动忽略空气、树叶与薄软方块，供空爆测高与火池坠地调用）。
     */
    public static double findSolidGroundBelow(Level level, double x, double startY, double z, int maxDepth) {
        if (level == null) {
            return Double.NaN;
        }
        int bx = Mth.floor(x);
        int bz = Mth.floor(z);
        int topY = Mth.floor(startY);
        int minY = Math.max(level.getMinBuildHeight(), topY - Math.max(1, maxDepth));
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = topY; y >= minY; y--) {
            cursor.set(bx, y, bz);
            if (!level.isLoaded(cursor)) {
                break;
            }
            BlockState state = level.getBlockState(cursor);
            if (!state.getFluidState().isEmpty()) {
                return y + 1.0D;
            }
            if (state.isAir() || state.is(BlockTags.LEAVES) || BlastDetonationEngine.isTacticalSoftBlock(state)) {
                continue;
            }
            if (state.isFaceSturdy(level, cursor, Direction.UP)
                    || !state.getCollisionShape(level, cursor).isEmpty()) {
                return y + 1.0D;
            }
        }
        return Double.NaN;
    }

    private void triggerFlashPulse(GrenadeSpec spec, boolean isMultiBang) {
        if (!(this.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        // 略微抬升起爆采样高度，避免地面小台阶或草皮棱角吞掉直视射线
        Vec3 center = this.position().add(0.0, 0.45, 0.0);
        float radius = Math.max(1.5f, spec.effectiveFlashRadius());
        float baseFlashDur = spec.effectiveFlashDurationSec();
        float intensityScale = BastionConfig.getFlashbangIntensityScale();
        boolean allowBounce = BastionConfig.isFlashbangIndirectBounce();
        float wallTinnitusCap = BastionConfig.getFlashbangWallTinnitusRange();

        serverLevel.playSound(null, center.x, center.y, center.z,
                BlastSounds.BLAST_FLASHBANG.get(), SoundSource.BLOCKS,
                6.5f, isMultiBang ? (0.94f + this.random.nextFloat() * 0.18f) : 1.0f);

        serverLevel.sendParticles(ParticleTypes.FLASH, center.x, center.y, center.z, 1, 0.0, 0.0, 0.0, 0.0);
        applyShockwaveToNonLivingEntities(serverLevel, spec, center, 3.2f, false, false, true);

        if (intensityScale <= 0.001f) {
            return;
        }

        // 预设 10 处物理漫反射参考点（高低两层上空 + 内/外两圈四周拐角），覆盖矮墙/门框/廊柱/掩体折角反射
        Vec3[] bounceOffsets = {
                new Vec3(0.0, 1.25, 0.0),
                new Vec3(0.0, 2.30, 0.0),
                new Vec3(1.20, 0.60, 0.0),
                new Vec3(-1.20, 0.60, 0.0),
                new Vec3(0.0, 0.60, 1.20),
                new Vec3(0.0, 0.60, -1.20),
                new Vec3(2.15, 0.65, 0.0),
                new Vec3(-2.15, 0.65, 0.0),
                new Vec3(0.0, 0.65, 2.15),
                new Vec3(0.0, 0.65, -2.15)
        };
        float[] bounceWeights = {0.72f, 0.58f, 0.66f, 0.66f, 0.66f, 0.66f, 0.52f, 0.52f, 0.52f, 0.52f};

        AABB box = new AABB(center, center).inflate(radius);
        List<LivingEntity> targets = serverLevel.getEntitiesOfClass(
                LivingEntity.class,
                box,
                e -> e.isAlive() && !e.isSpectator()
        );

        float mobStrengthScale = Mth.clamp(intensityScale, 0.1f, 2.0f);
        for (LivingEntity entity : targets) {
            Vec3 eye = entity.getEyePosition();
            double dist = center.distanceTo(eye);
            if (dist > radius) {
                continue;
            }
            float normDist = Mth.clamp((float) (dist / radius), 0.0f, 1.0f);
            float nearBoost = (dist < 14.0D) ? (1.0f - (float) (dist / 14.0D)) * 0.14f : 0.0f;
            float rangePower = Mth.clamp((float) Math.pow(1.0f - normDist, 0.76) + nearBoost, 0.0f, 1.0f);
            BlockHitResult directClip = serverLevel.clip(new ClipContext(
                    center, eye, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            boolean hasDirectLos = (directClip.getType() == HitResult.Type.MISS);

            Vec3 bestBouncePoint = null;
            float bestBounceWeight = 0.0f;
            float bounceMaxRange = radius * 0.72f;
            if (allowBounce && !hasDirectLos && dist <= bounceMaxRange) {
                for (int i = 0; i < bounceOffsets.length; i++) {
                    Vec3 bp = center.add(bounceOffsets[i]);
                    if (serverLevel.clip(new ClipContext(center, bp, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this))
                            .getType() != HitResult.Type.MISS) {
                        continue;
                    }
                    if (serverLevel.clip(new ClipContext(bp, eye, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this))
                            .getType() == HitResult.Type.MISS) {
                        float w = bounceWeights[i];
                        if (w > bestBounceWeight) {
                            bestBounceWeight = w;
                            bestBouncePoint = bp;
                        }
                    }
                }
            }

            if (entity instanceof ServerPlayer sp) {
                if (hasDirectLos) {
                    Vec3 toFlash = center.subtract(eye);
                    double dot = toFlash.lengthSqr() > 1.0E-5
                            ? sp.getLookAngle().normalize().dot(toFlash.normalize())
                            : 1.0;
                    float backTurnFloor = Mth.lerp(Mth.clamp((float) (dist / 36.0D), 0.0f, 1.0f), 0.44f, 0.16f);
                    float facingFactor = dot > 0.05
                            ? Mth.lerp((float) Mth.clamp((dot - 0.05) / 0.95, 0.0, 1.0), backTurnFloor + 0.16f, 1.0f)
                            : backTurnFloor;
                    float smokeFactor = TacticalSmokeCloudEntity.isLineBlockedByAnySmoke(serverLevel, center, eye)
                            ? 0.62f
                            : 1.0f;
                    float darkBoost = serverLevel.getMaxLocalRawBrightness(BlockPos.containing(eye)) <= 7 ? 1.15f : 1.0f;
                    float intensity = Mth.clamp(rangePower * facingFactor * smokeFactor * darkBoost * intensityScale, 0.0f, 1.0f);
                    if (intensity >= 0.09f) {
                        float duration = baseFlashDur * Mth.clamp(0.22f + 0.78f * intensity, 0.22f, 1.0f);
                        BlastNetwork.sendEffectToPlayer(
                                sp,
                                isMultiBang ? BlastNetwork.EFFECT_MULTI_BANG : BlastNetwork.EFFECT_FLASHBANG,
                                center.x, center.y, center.z,
                                intensity, duration, 0
                        );
                    }
                } else if (bestBouncePoint != null) {
                    Vec3 toBounce = bestBouncePoint.subtract(eye);
                    double dot = toBounce.lengthSqr() > 1.0E-5
                            ? sp.getLookAngle().normalize().dot(toBounce.normalize())
                            : 1.0;
                    float bouncePower = (float) Math.pow(Mth.clamp(1.0f - (float) (dist / bounceMaxRange), 0.0f, 1.0f), 0.80);
                    float bounceBackFloor = Mth.lerp(Mth.clamp((float) (dist / 28.0D), 0.0f, 1.0f), 0.40f, 0.18f);
                    float facingFactor = dot > 0.05
                            ? Mth.lerp((float) Mth.clamp((dot - 0.05) / 0.95, 0.0, 1.0), bounceBackFloor + 0.20f, 1.0f)
                            : bounceBackFloor;
                    float darkBoost = serverLevel.getMaxLocalRawBrightness(BlockPos.containing(eye)) <= 7 ? 1.18f : 1.0f;
                    float smokeFactor = TacticalSmokeCloudEntity.isLineBlockedByAnySmoke(serverLevel, bestBouncePoint, eye)
                            ? 0.68f
                            : 1.0f;
                    float intensity = Mth.clamp(
                            bouncePower * bestBounceWeight * facingFactor * darkBoost * smokeFactor * intensityScale,
                            0.0f, 0.84f
                    );
                    if (intensity >= 0.09f) {
                        float duration = baseFlashDur * Mth.clamp(0.20f + 0.66f * intensity, 0.20f, 0.82f);
                        BlastNetwork.sendEffectToPlayer(
                                sp,
                                isMultiBang ? BlastNetwork.EFFECT_MULTI_BANG : BlastNetwork.EFFECT_FLASHBANG,
                                bestBouncePoint.x, bestBouncePoint.y, bestBouncePoint.z,
                                intensity, duration, 0
                        );
                    }
                } else {
                    float wallRange = wallTinnitusCap <= 0.01f ? 0.0f : Math.min(wallTinnitusCap, radius * 0.35f);
                    if (wallRange > 0.0f && dist < wallRange) {
                        // 密闭实心墙后不穿墙白屏致盲，但设定距离内仍受 175dB 震爆耳鸣与冲击摇晃
                        float wallFactor = Mth.clamp(1.0f - (float) (dist / wallRange), 0.0f, 1.0f);
                        float tinnitusIntensity = Mth.clamp(wallFactor * 0.78f * intensityScale, 0.12f, 0.78f);
                        BlastNetwork.sendEffectToPlayer(
                                sp, BlastNetwork.EFFECT_TINNITUS,
                                center.x, center.y, center.z,
                                tinnitusIntensity, 3.4f * tinnitusIntensity, 0
                        );
                    }
                }
            } else if (entity instanceof Mob mob) {
                float mobDirectRange = radius * 0.72f;
                float mobBounceRange = radius * 0.50f;
                if (hasDirectLos && dist <= mobDirectRange) {
                    float mobFactor = Mth.clamp(1.0f - (float) (dist / mobDirectRange), 0.0f, 1.0f);
                    int blindTicks = Math.max(35, Math.round(baseFlashDur * 20.0f * (0.42f + 0.58f * mobFactor) * mobStrengthScale));
                    int slowTicks = Math.max(24, Math.round(blindTicks * 0.72f));
                    mob.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, blindTicks, 0));
                    mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, slowTicks, 2));
                    mob.setTarget(null);
                } else if (bestBouncePoint != null && dist <= mobBounceRange) {
                    float mobFactor = Mth.clamp(1.0f - (float) (dist / mobBounceRange), 0.0f, 1.0f);
                    int blindTicks = Math.max(25, Math.round(baseFlashDur * 20.0f * 0.70f * (0.38f + 0.62f * mobFactor) * mobStrengthScale));
                    int slowTicks = Math.max(20, Math.round(blindTicks * 0.75f));
                    mob.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, blindTicks, 0));
                    mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, slowTicks, 2));
                    mob.setTarget(null);
                } else if (dist < 8.0) {
                    mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 45, 1));
                    mob.setTarget(null);
                }
            }
        }
    }

    private void applyBlockDestruction(ServerLevel level, Vec3 center, float blastRadius, boolean thermobaric) {
        BlastDetonationEngine.applyBlockDestruction(level, center, blastRadius, thermobaric, this.getOwner());
    }

    public static boolean isShatterableGlass(BlockState state) {
        if (state.isAir()) {
            return false;
        }
        return state.getBlock() instanceof AbstractGlassBlock
                || state.getBlock() instanceof StainedGlassBlock
                || state.getBlock() instanceof TintedGlassBlock
                || state.getBlock() instanceof StainedGlassPaneBlock
                || state.is(Tags.Blocks.GLASS)
                || state.is(Tags.Blocks.GLASS_PANES)
                || (state.getBlock() instanceof IronBarsBlock && state.getSoundType() == SoundType.GLASS)
                || (state.is(BlockTags.IMPERMEABLE) && state.getSoundType() == SoundType.GLASS);
    }

    private static boolean isHardSurface(BlockState state) {
        SoundType sound = state.getSoundType();
        if (sound == SoundType.GRASS || sound == SoundType.GRAVEL || sound == SoundType.SAND
                || sound == SoundType.SNOW || sound == SoundType.POWDER_SNOW || sound == SoundType.WOOL
                || sound == SoundType.MOSS || sound == SoundType.MUD || sound == SoundType.ROOTED_DIRT
                || sound == SoundType.WOOD || sound == SoundType.BAMBOO_WOOD || sound == SoundType.NETHER_WOOD
                || sound == SoundType.CHERRY_WOOD) {
            return false;
        }
        if (state.is(BlockTags.DIRT) || state.is(BlockTags.SAND) || state.is(BlockTags.WOOL)
                || state.is(BlockTags.WOOL_CARPETS) || state.is(BlockTags.SNOW)
                || state.is(BlockTags.LEAVES) || state.is(BlockTags.PLANKS) || state.is(BlockTags.LOGS)) {
            return false;
        }
        return state.is(BlockTags.MINEABLE_WITH_PICKAXE)
                || sound == SoundType.STONE
                || sound == SoundType.METAL
                || sound == SoundType.ANVIL
                || sound == SoundType.COPPER
                || sound == SoundType.DEEPSLATE
                || sound == SoundType.DEEPSLATE_BRICKS
                || sound == SoundType.NETHER_BRICKS
                || sound == SoundType.GLASS
                || sound == SoundType.BASALT;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("GrenadeId", getGrenadeId());
        tag.putBoolean("PinPulled", isPinPulled());
        tag.putBoolean("SpoonEjected", isSpoonEjected());
        tag.putInt("FuseRemaining", this.serverFuseRemaining);
        tag.putBoolean("LiveCooked", isLiveCooked());
        tag.putBoolean("CanShatterGlass", this.entityData.get(DATA_CAN_SHATTER_GLASS));
        tag.putInt("FlightTicks", this.flightTicks);
        tag.putBoolean("Settled", this.settled);
        tag.putBoolean("Detonated", this.detonated);
        tag.putInt("MultiBangRemaining", this.multiBangRemaining);
        tag.putInt("MultiBangCooldown", this.multiBangCooldown);
        tag.putInt("SympatheticChainDepth", this.sympatheticChainDepth);
        tag.putBoolean("SympatheticTriggered", this.sympatheticTriggered);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("GrenadeId")) {
            this.entityData.set(DATA_GRENADE_ID, tag.getString("GrenadeId"));
        }
        this.entityData.set(DATA_PIN_PULLED, tag.getBoolean("PinPulled"));
        this.entityData.set(DATA_SPOON_EJECTED, tag.getBoolean("SpoonEjected"));
        this.serverFuseRemaining = Math.max(0, tag.getInt("FuseRemaining"));
        this.entityData.set(DATA_FUSE_REMAINING, this.serverFuseRemaining);
        this.entityData.set(DATA_LIVE_COOKED, tag.getBoolean("LiveCooked"));
        if (tag.contains("CanShatterGlass")) {
            this.entityData.set(DATA_CAN_SHATTER_GLASS, tag.getBoolean("CanShatterGlass"));
        }
        this.flightTicks = tag.getInt("FlightTicks");
        this.settled = tag.getBoolean("Settled");
        this.detonated = tag.getBoolean("Detonated");
        this.multiBangRemaining = tag.getInt("MultiBangRemaining");
        this.multiBangCooldown = tag.getInt("MultiBangCooldown");
        this.sympatheticChainDepth = Math.max(0, tag.getInt("SympatheticChainDepth"));
        this.sympatheticTriggered = tag.getBoolean("SympatheticTriggered");
        if (this.settled) {
            this.setNoGravity(true);
        }
    }
}
