package com.taczbastion.blast;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 绊发诡雷实体（支持最多 6 个锚点 / 5 段自由转弯折线 + 挂载任意一期/二期战术手雷或直连已布设地雷）：
 * - 锚点 0 为实体基准坐标，其余锚点与拐角导环以相对位移存储在 {@link #DATA_NODES_TAG} 中，确保任意世界坐标亚毫米不抖动；
 * - 任一段绊线被触碰、枪弹击断或受邻近爆炸波及时，安全触发挂载手雷或关联地雷。
 */
public class TripwireEntity extends Entity implements BlastDetonationEngine.SympatheticExplosive {
    public static final int MAX_NODES = 6;
    public static final double MIN_SEG_METERS = 0.25D;
    public static final double MAX_SEG_METERS = 12.0D;
    public static final double MAX_TOTAL_SPAN_METERS = 24.0D;

    public record Node(Vec3 anchorPos, Direction face) {
    }

    private static final EntityDataAccessor<Float> DATA_B_DX =
            SynchedEntityData.defineId(TripwireEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_B_DY =
            SynchedEntityData.defineId(TripwireEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_B_DZ =
            SynchedEntityData.defineId(TripwireEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> DATA_HAS_B =
            SynchedEntityData.defineId(TripwireEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_FACE_A =
            SynchedEntityData.defineId(TripwireEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_FACE_B =
            SynchedEntityData.defineId(TripwireEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<String> DATA_GRENADE_ID =
            SynchedEntityData.defineId(TripwireEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> DATA_ARMED =
            SynchedEntityData.defineId(TripwireEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Optional<UUID>> DATA_OWNER_UUID =
            SynchedEntityData.defineId(TripwireEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Integer> DATA_BOUND_EXPLOSIVE_ID =
            SynchedEntityData.defineId(TripwireEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_ATTACH_A_TO_MINE =
            SynchedEntityData.defineId(TripwireEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<CompoundTag> DATA_NODES_TAG =
            SynchedEntityData.defineId(TripwireEntity.class, EntityDataSerializers.COMPOUND_TAG);

    private int armTicksRemaining = 0;
    private boolean triggered = false;
    private int wireCostMeters = 0;
    private int missingBoundMineTicks = 0;
    @Nullable
    private UUID boundExplosiveUuid;

    @Nullable
    private CompoundTag cachedNodesTag;
    @Nullable
    private Vec3 cachedBasePos;
    @Nullable
    private List<Node> cachedNodes;

    public TripwireEntity(EntityType<? extends TripwireEntity> type, Level level) {
        super(type, level);
        this.blocksBuilding = false;
        this.noPhysics = true;
    }

    public static Vec3 computeWirePoint(Vec3 anchorPos, Direction face, boolean isMine) {
        if (isMine) {
            return anchorPos;
        }
        double dist = (face == Direction.UP) ? 0.15D : 0.14D;
        return anchorPos.add(face.getStepX() * dist, face.getStepY() * dist, face.getStepZ() * dist);
    }

    public static TripwireEntity spawnPolyline(
            ServerLevel level,
            List<Node> nodes,
            @Nullable PlacedExplosiveEntity boundMine,
            boolean attachFirstToMine,
            ServerPlayer owner
    ) {
        if (nodes == null || nodes.isEmpty()) {
            throw new IllegalArgumentException("Tripwire polyline requires at least 1 node");
        }
        TripwireEntity entity = new TripwireEntity(BlastEntities.TRIPWIRE_TRAP.get(), level);
        Vec3 base = nodes.get(0).anchorPos();
        entity.setPos(base.x, base.y, base.z);
        entity.entityData.set(DATA_OWNER_UUID, Optional.of(owner.getUUID()));
        entity.setNodes(nodes);
        if (boundMine != null) {
            entity.entityData.set(DATA_ATTACH_A_TO_MINE, attachFirstToMine);
            entity.entityData.set(DATA_BOUND_EXPLOSIVE_ID, boundMine.getId());
            entity.boundExplosiveUuid = boundMine.getUUID();
            entity.armTicksRemaining = 20;
            entity.entityData.set(DATA_ARMED, false);
        }
        level.addFreshEntity(entity);
        return entity;
    }

    public static TripwireEntity spawnAnchorA(
            ServerLevel level,
            Vec3 posA,
            Direction faceA,
            ServerPlayer owner
    ) {
        return spawnPolyline(level, List.of(new Node(posA, faceA)), null, false, owner);
    }

    public static TripwireEntity spawnBoundFromMine(
            ServerLevel level,
            PlacedExplosiveEntity mine,
            Vec3 posB,
            Direction faceB,
            ServerPlayer owner
    ) {
        List<Node> nodes = List.of(
                new Node(mine.getTripwireAnchorPos(), mine.getAttachedFace()),
                new Node(posB, faceB)
        );
        return spawnPolyline(level, nodes, mine, true, owner);
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_B_DX, 0.0F);
        this.entityData.define(DATA_B_DY, 0.0F);
        this.entityData.define(DATA_B_DZ, 0.0F);
        this.entityData.define(DATA_HAS_B, false);
        this.entityData.define(DATA_FACE_A, Direction.UP.get3DDataValue());
        this.entityData.define(DATA_FACE_B, Direction.UP.get3DDataValue());
        this.entityData.define(DATA_GRENADE_ID, "");
        this.entityData.define(DATA_ARMED, false);
        this.entityData.define(DATA_OWNER_UUID, Optional.empty());
        this.entityData.define(DATA_BOUND_EXPLOSIVE_ID, -1);
        this.entityData.define(DATA_ATTACH_A_TO_MINE, false);
        this.entityData.define(DATA_NODES_TAG, new CompoundTag());
    }

    @Override
    public boolean isPickable() {
        return !this.isRemoved() && !this.triggered;
    }

    @Override
    public boolean isAttackable() {
        return !this.isRemoved() && !this.triggered;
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
        List<Node> nodes = getNodes();
        if (nodes.isEmpty()) {
            Vec3 p = position();
            return new AABB(p, p).inflate(0.5D);
        }
        double minX = Double.POSITIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY;
        double minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        double maxZ = Double.NEGATIVE_INFINITY;
        for (Node n : nodes) {
            Vec3 p = n.anchorPos();
            if (p.x < minX) minX = p.x;
            if (p.y < minY) minY = p.y;
            if (p.z < minZ) minZ = p.z;
            if (p.x > maxX) maxX = p.x;
            if (p.y > maxY) maxY = p.y;
            if (p.z > maxZ) maxZ = p.z;
        }
        return new AABB(minX, minY, minZ, maxX, maxY, maxZ).inflate(0.65D);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 96.0D * 96.0D;
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }

    public void setNodes(List<Node> nodes) {
        if (nodes == null || nodes.isEmpty()) {
            return;
        }
        Vec3 base = position();
        CompoundTag wrapper = new CompoundTag();
        ListTag list = new ListTag();
        int count = Math.min(MAX_NODES, nodes.size());
        for (int i = 0; i < count; i++) {
            Node n = nodes.get(i);
            Vec3 delta = (i == 0) ? Vec3.ZERO : n.anchorPos().subtract(base);
            CompoundTag nt = new CompoundTag();
            nt.putFloat("dx", (float) delta.x);
            nt.putFloat("dy", (float) delta.y);
            nt.putFloat("dz", (float) delta.z);
            nt.putByte("f", (byte) n.face().get3DDataValue());
            list.add(nt);
        }
        wrapper.put("N", list);
        this.entityData.set(DATA_NODES_TAG, wrapper);

        Node first = nodes.get(0);
        Node last = nodes.get(count - 1);
        Vec3 lastDelta = last.anchorPos().subtract(base);
        this.entityData.set(DATA_FACE_A, first.face().get3DDataValue());
        this.entityData.set(DATA_FACE_B, last.face().get3DDataValue());
        this.entityData.set(DATA_B_DX, (float) lastDelta.x);
        this.entityData.set(DATA_B_DY, (float) lastDelta.y);
        this.entityData.set(DATA_B_DZ, (float) lastDelta.z);
        this.entityData.set(DATA_HAS_B, count >= 2);
        this.cachedNodes = null;
    }

    public List<Node> getNodes() {
        CompoundTag raw = this.entityData.get(DATA_NODES_TAG);
        Vec3 base = position();
        if (this.cachedNodes != null && this.cachedNodesTag == raw && base.equals(this.cachedBasePos)) {
            return this.cachedNodes;
        }
        List<Node> decoded = new ArrayList<>();
        if (raw.contains("N", Tag.TAG_LIST)) {
            ListTag list = raw.getList("N", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag nt = list.getCompound(i);
                Vec3 pos = base.add(nt.getFloat("dx"), nt.getFloat("dy"), nt.getFloat("dz"));
                Direction face = Direction.from3DDataValue(nt.getByte("f") & 0xFF);
                decoded.add(new Node(pos, face));
            }
        }
        if (decoded.isEmpty()) {
            decoded.add(new Node(base, getFaceA()));
            if (this.entityData.get(DATA_HAS_B)) {
                decoded.add(new Node(
                        base.add(this.entityData.get(DATA_B_DX), this.entityData.get(DATA_B_DY), this.entityData.get(DATA_B_DZ)),
                        getFaceB()
                ));
            }
        }
        this.cachedNodesTag = raw;
        this.cachedBasePos = base;
        this.cachedNodes = Collections.unmodifiableList(decoded);
        return this.cachedNodes;
    }

    public int getNodeCount() {
        return getNodes().size();
    }

    public double getTotalWireSpanMeters() {
        List<Vec3> pts = getWirePoints();
        return TripwireKitItem.getPendingTotalSpan(pts);
    }

    public int getWireLengthMeters() {
        return TripwireKitItem.computeWireCostMeters(getTotalWireSpanMeters());
    }

    public List<Vec3> getWirePoints() {
        List<Node> nodes = getNodes();
        int n = nodes.size();
        List<Vec3> pts = new ArrayList<>(n);
        boolean firstMine = isAttachAToMine();
        boolean lastMine = hasBoundExplosive() && !firstMine;
        for (int i = 0; i < n; i++) {
            Node node = nodes.get(i);
            boolean isMine = (i == 0 && firstMine) || (i == n - 1 && lastMine);
            pts.add(computeWirePoint(node.anchorPos(), node.face(), isMine));
        }
        return pts;
    }

    public boolean isWithinRangeOfAnySegment(Vec3 point, double maxRange) {
        double maxSq = maxRange * maxRange;
        List<Node> nodes = getNodes();
        for (Node n : nodes) {
            if (point.distanceToSqr(n.anchorPos()) <= maxSq) {
                return true;
            }
        }
        List<Vec3> wirePts = getWirePoints();
        for (int i = 0; i + 1 < wirePts.size(); i++) {
            if (ExplosiveRaycastHelper.pointToSegmentDistanceSq(point, wirePts.get(i), wirePts.get(i + 1)) <= maxSq) {
                return true;
            }
        }
        return false;
    }

    public boolean hasAnchorB() {
        return this.entityData.get(DATA_HAS_B) || getNodeCount() >= 2;
    }

    public boolean hasGrenade() {
        String id = getGrenadeId();
        return id != null && !id.isEmpty();
    }

    public boolean hasBoundExplosive() {
        return this.entityData.get(DATA_BOUND_EXPLOSIVE_ID) >= 0 || this.boundExplosiveUuid != null;
    }

    public boolean isAttachAToMine() {
        return this.entityData.get(DATA_ATTACH_A_TO_MINE);
    }

    public Vec3 getWireStartPos() {
        List<Vec3> pts = getWirePoints();
        return pts.isEmpty() ? position() : pts.get(0);
    }

    public Vec3 getWireEndPos() {
        List<Vec3> pts = getWirePoints();
        return pts.isEmpty() ? position() : pts.get(pts.size() - 1);
    }

    public Vec3 getAnchorAPos() {
        return position();
    }

    public Vec3 getAnchorBPos() {
        List<Node> nodes = getNodes();
        if (nodes.size() >= 2) {
            return nodes.get(nodes.size() - 1).anchorPos();
        }
        return position().add(
                this.entityData.get(DATA_B_DX),
                this.entityData.get(DATA_B_DY),
                this.entityData.get(DATA_B_DZ)
        );
    }

    public float getAnchorBDx() {
        return this.entityData.get(DATA_B_DX);
    }

    public float getAnchorBDy() {
        return this.entityData.get(DATA_B_DY);
    }

    public float getAnchorBDz() {
        return this.entityData.get(DATA_B_DZ);
    }

    public Direction getFaceA() {
        return Direction.from3DDataValue(this.entityData.get(DATA_FACE_A));
    }

    public Direction getFaceB() {
        return Direction.from3DDataValue(this.entityData.get(DATA_FACE_B));
    }

    public String getGrenadeId() {
        return this.entityData.get(DATA_GRENADE_ID);
    }

    public boolean isArmed() {
        return this.entityData.get(DATA_ARMED);
    }

    @Nullable
    public UUID getOwnerUuid() {
        return this.entityData.get(DATA_OWNER_UUID).orElse(null);
    }

    public void setAnchorB(Vec3 posB, Direction faceB) {
        setNodes(List.of(new Node(position(), getFaceA()), new Node(posB, faceB)));
    }

    public void bindToExplosiveAtB(PlacedExplosiveEntity mine) {
        List<Node> existing = new ArrayList<>(getNodes());
        if (existing.isEmpty()) {
            existing.add(new Node(position(), getFaceA()));
        }
        existing.add(new Node(mine.getTripwireAnchorPos(), mine.getAttachedFace()));
        setNodes(existing);
        this.entityData.set(DATA_ATTACH_A_TO_MINE, false);
        this.entityData.set(DATA_BOUND_EXPLOSIVE_ID, mine.getId());
        this.boundExplosiveUuid = mine.getUUID();
        this.entityData.set(DATA_ARMED, false);
        this.armTicksRemaining = 20;
    }

    public boolean loadGrenade(ServerPlayer player, ItemStack stack) {
        if (!hasAnchorB() || hasGrenade() || hasBoundExplosive() || !(stack.getItem() instanceof GrenadeItem gi)) {
            return false;
        }
        GrenadeSpec spec = gi.getSpec();
        Component loadedName = stack.getHoverName().copy();
        this.entityData.set(DATA_GRENADE_ID, spec.id());
        this.entityData.set(DATA_ARMED, false);
        this.armTicksRemaining = 20;
        if (!player.getAbilities().instabuild) {
            stack.shrink(1);
        }
        this.level().playSound(null, getX(), getY(), getZ(),
                BlastSounds.GRENADE_PIN_PULL.get(), SoundSource.BLOCKS, 0.85F, 1.08F);
        player.displayClientMessage(Component.translatable(
                "msg.tacz_bnb.ordnance.tripwire_loaded",
                loadedName
        ), true);
        return true;
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide || this.triggered) {
            return;
        }
        ServerLevel serverLevel = (ServerLevel) this.level();
        PlacedExplosiveEntity boundMine = null;
        if (this.boundExplosiveUuid != null) {
            BlockPos checkPos = isAttachAToMine() ? blockPosition() : BlockPos.containing(getAnchorBPos());
            boolean entitiesLoaded = serverLevel.isLoaded(checkPos)
                    && serverLevel.areEntitiesLoaded(ChunkPos.asLong(checkPos.getX() >> 4, checkPos.getZ() >> 4));
            boundMine = resolveBoundExplosive(serverLevel);
            if (boundMine != null) {
                this.missingBoundMineTicks = 0;
                if (!boundMine.isAlive() || boundMine.getState() != PlacedExplosiveEntity.STATE_IDLE) {
                    discard();
                    return;
                }
                if (this.entityData.get(DATA_BOUND_EXPLOSIVE_ID) != boundMine.getId()) {
                    this.entityData.set(DATA_BOUND_EXPLOSIVE_ID, boundMine.getId());
                }
            } else if (entitiesLoaded) {
                if (++this.missingBoundMineTicks >= 20) {
                    discard();
                    return;
                }
            }
        }

        boolean readyPayload = hasGrenade() || hasBoundExplosive();
        if (this.armTicksRemaining > 0) {
            this.armTicksRemaining--;
            if (this.armTicksRemaining == 0 && readyPayload) {
                this.entityData.set(DATA_ARMED, true);
                serverLevel.playSound(null, getX(), getY(), getZ(),
                        BlastSounds.EXPLOSIVE_BEEP.get(), SoundSource.BLOCKS, 0.35F, 1.55F);
            }
            return;
        }

        if (isArmed() && hasAnchorB() && readyPayload && (this.tickCount % 2 == 0)) {
            List<Vec3> wirePts = getWirePoints();
            if (wirePts.size() < 2) {
                return;
            }
            double minX = Double.POSITIVE_INFINITY;
            double minY = Double.POSITIVE_INFINITY;
            double minZ = Double.POSITIVE_INFINITY;
            double maxX = Double.NEGATIVE_INFINITY;
            double maxY = Double.NEGATIVE_INFINITY;
            double maxZ = Double.NEGATIVE_INFINITY;
            for (Vec3 p : wirePts) {
                if (p.x < minX) minX = p.x;
                if (p.y < minY) minY = p.y;
                if (p.z < minZ) minZ = p.z;
                if (p.x > maxX) maxX = p.x;
                if (p.y > maxY) maxY = p.y;
                if (p.z > maxZ) maxZ = p.z;
            }
            AABB scan = new AABB(minX, minY, minZ, maxX, maxY, maxZ).inflate(0.35D);
            boolean checkIff = boundMine != null && boundMine.getSpec().iffFriendly();
            UUID ownerUuid = getOwnerUuid();
            LivingEntity ownerEntity = checkIff ? resolveLivingOwner(serverLevel) : null;
            List<LivingEntity> candidates = serverLevel.getEntitiesOfClass(
                    LivingEntity.class, scan, e -> e.isAlive() && !e.isSpectator()
            );
            for (LivingEntity target : candidates) {
                if (checkIff) {
                    if (ownerUuid != null && ownerUuid.equals(target.getUUID())) {
                        continue;
                    }
                    if (ownerEntity != null && ownerEntity.isAlliedTo(target)) {
                        continue;
                    }
                }
                AABB targetBox = target.getBoundingBox();
                for (int i = 0; i + 1 < wirePts.size(); i++) {
                    if (targetBox.clip(wirePts.get(i), wirePts.get(i + 1)).isPresent()) {
                        triggerTripwire(target, 0);
                        return;
                    }
                }
            }
        }
    }

    public void triggerTripwire(@Nullable Entity triggerer, int chainDepth) {
        if (this.triggered || !(this.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        this.triggered = true;
        if (this.boundExplosiveUuid != null) {
            PlacedExplosiveEntity mine = resolveBoundExplosive(serverLevel);
            if (mine != null && mine.isAlive()) {
                mine.triggerFromTripwire(triggerer, chainDepth);
                serverLevel.playSound(null, getX(), getY(), getZ(),
                        BlastSounds.GRENADE_PIN_PULL.get(), SoundSource.BLOCKS, 0.85F, 1.25F);
            } else {
                serverLevel.playSound(null, getX(), getY(), getZ(),
                        BlastSounds.DEFUSE_SNIP.get(), SoundSource.BLOCKS, 0.65F, 1.10F);
            }
            discard();
            return;
        }
        GrenadeSpec spec = GrenadeSpec.of(getGrenadeId());
        if (spec != null) {
            LivingEntity owner = resolveLivingOwner(serverLevel);
            if (owner == null && triggerer instanceof LivingEntity le) {
                owner = le;
            }
            int boobyFuse = (spec.fuseType() == GrenadeSpec.FuseType.IMPACT_HYBRID
                    || spec.fuseType() == GrenadeSpec.FuseType.IMPACT_GLASS)
                    ? 1
                    : Math.min(spec.fuseTicks(), 8);
            ThrownGrenadeEntity.spawnBoobyTrap(
                    serverLevel,
                    getWireStartPos(),
                    owner,
                    spec,
                    boobyFuse,
                    chainDepth
            );
            serverLevel.playSound(null, getX(), getY(), getZ(),
                    BlastSounds.GRENADE_PIN_PULL.get(), SoundSource.BLOCKS, 0.90F, 1.25F);
            serverLevel.playSound(null, getX(), getY(), getZ(),
                    BlastSounds.GRENADE_SPOON_FLY.get(), SoundSource.BLOCKS, 0.85F, 1.15F);
        } else {
            serverLevel.playSound(null, getX(), getY(), getZ(),
                    BlastSounds.DEFUSE_SNIP.get(), SoundSource.BLOCKS, 0.65F, 1.10F);
        }
        discard();
    }

    @Nullable
    private PlacedExplosiveEntity resolveBoundExplosive(ServerLevel level) {
        if (this.boundExplosiveUuid == null) {
            return null;
        }
        Entity e = level.getEntity(this.boundExplosiveUuid);
        return e instanceof PlacedExplosiveEntity pe ? pe : null;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (this.triggered || this.level().isClientSide) {
            return false;
        }
        triggerTripwire(source.getEntity(), 0);
        return true;
    }

    @Override
    public void onSympatheticBlast(Vec3 blastCenter, int nextChainDepth) {
        if (!this.triggered) {
            triggerTripwire(null, nextChainDepth);
        }
    }

    @Nullable
    private LivingEntity resolveLivingOwner(ServerLevel level) {
        UUID uuid = getOwnerUuid();
        if (uuid == null) {
            return null;
        }
        Entity e = level.getEntity(uuid);
        return e instanceof LivingEntity le ? le : null;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        this.entityData.set(DATA_B_DX, tag.getFloat("BDx"));
        this.entityData.set(DATA_B_DY, tag.getFloat("BDy"));
        this.entityData.set(DATA_B_DZ, tag.getFloat("BDz"));
        this.entityData.set(DATA_HAS_B, tag.getBoolean("HasB"));
        this.entityData.set(DATA_FACE_A, tag.getInt("FaceA"));
        this.entityData.set(DATA_FACE_B, tag.getInt("FaceB"));
        this.entityData.set(DATA_GRENADE_ID, tag.getString("GrenadeId"));
        this.entityData.set(DATA_ARMED, tag.getBoolean("Armed"));
        if (tag.hasUUID("Owner")) {
            this.entityData.set(DATA_OWNER_UUID, Optional.of(tag.getUUID("Owner")));
        }
        this.entityData.set(DATA_ATTACH_A_TO_MINE, tag.getBoolean("AttachAToMine"));
        if (tag.hasUUID("BoundExplosiveUuid")) {
            this.boundExplosiveUuid = tag.getUUID("BoundExplosiveUuid");
            this.entityData.set(DATA_BOUND_EXPLOSIVE_ID, 0);
        }
        if (tag.contains("NodesData", Tag.TAG_COMPOUND)) {
            this.entityData.set(DATA_NODES_TAG, tag.getCompound("NodesData").copy());
        } else if (tag.getBoolean("HasB")) {
            CompoundTag wrapper = new CompoundTag();
            ListTag list = new ListTag();
            CompoundTag n0 = new CompoundTag();
            n0.putFloat("dx", 0.0F);
            n0.putFloat("dy", 0.0F);
            n0.putFloat("dz", 0.0F);
            n0.putByte("f", (byte) tag.getInt("FaceA"));
            CompoundTag n1 = new CompoundTag();
            n1.putFloat("dx", tag.getFloat("BDx"));
            n1.putFloat("dy", tag.getFloat("BDy"));
            n1.putFloat("dz", tag.getFloat("BDz"));
            n1.putByte("f", (byte) tag.getInt("FaceB"));
            list.add(n0);
            list.add(n1);
            wrapper.put("N", list);
            this.entityData.set(DATA_NODES_TAG, wrapper);
        }
        this.cachedNodes = null;
        this.armTicksRemaining = tag.getInt("ArmTicks");
        this.wireCostMeters = tag.contains("WireCostMeters") ? Math.max(0, tag.getInt("WireCostMeters")) : 0;
    }

    public void setWireCostMeters(int meters) {
        this.wireCostMeters = Math.max(1, meters);
    }

    public int getWireCostMeters() {
        return this.wireCostMeters > 0 ? this.wireCostMeters : getWireLengthMeters();
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putFloat("BDx", getAnchorBDx());
        tag.putFloat("BDy", getAnchorBDy());
        tag.putFloat("BDz", getAnchorBDz());
        tag.putBoolean("HasB", hasAnchorB());
        tag.putInt("FaceA", getFaceA().get3DDataValue());
        tag.putInt("FaceB", getFaceB().get3DDataValue());
        tag.putString("GrenadeId", getGrenadeId());
        tag.putBoolean("Armed", isArmed());
        tag.putBoolean("AttachAToMine", isAttachAToMine());
        tag.put("NodesData", this.entityData.get(DATA_NODES_TAG).copy());
        if (this.boundExplosiveUuid != null) {
            tag.putUUID("BoundExplosiveUuid", this.boundExplosiveUuid);
        }
        UUID owner = getOwnerUuid();
        if (owner != null) {
            tag.putUUID("Owner", owner);
        }
        tag.putInt("ArmTicks", this.armTicksRemaining);
        if (this.wireCostMeters > 0) {
            tag.putInt("WireCostMeters", this.wireCostMeters);
        }
    }
}
