package com.taczbastion.blast;

import com.taczbastion.client.BastionClientExtensions;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.PinkPetalsBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.fml.DistExecutor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * 通用战术绊雷套件（支持最多 6 个锚点 / 5 段自由转弯折线 + 地雷直连或挂装任意手雷）：
 * - 右键固定锚桩并追加拐角导环，绕开柱子、门框、墙角自由布线；
 * - 右键已部署地雷自动合拢直连，或潜行右键收尾成线（潜行左键撤回上一个拐点）。
 */
public class TripwireKitItem extends Item {
    public static final int MAX_NODES = TripwireEntity.MAX_NODES;
    public static final double MIN_SEG_METERS = TripwireEntity.MIN_SEG_METERS;
    public static final double MAX_SEG_METERS = TripwireEntity.MAX_SEG_METERS;
    public static final double MAX_TOTAL_SPAN_METERS = TripwireEntity.MAX_TOTAL_SPAN_METERS;
    public static final int MAX_WIRE_METERS = 500;

    private static final String TAG_PENDING_NODES = "PendingNodes";
    private static final String TAG_PENDING_DIM = "PendingDim";
    private static final String TAG_PENDING_MINE_ID = "PendingMineId";
    private static final String TAG_PENDING_MINE_UUID = "PendingMineUuid";

    public record AnchorTarget(Vec3 pos, Direction face) {
    }

    public enum SegmentStatus {
        OK,
        TOO_SHORT,
        TOO_LONG,
        TOTAL_TOO_LONG,
        INSUFFICIENT_WIRE,
        BLOCKED
    }

    public record SegmentCheck(SegmentStatus status, double segLen, double totalAfter) {
    }

    public TripwireKitItem() {
        super(new Properties().stacksTo(1).durability(MAX_WIRE_METERS).setNoRepair());
    }

    @Override
    public boolean isRepairable(ItemStack stack) {
        return false;
    }

    @Override
    public boolean isEnchantable(ItemStack stack) {
        return false;
    }

    @Override
    public boolean isBookEnchantable(ItemStack stack, ItemStack book) {
        return false;
    }

    @Override
    public boolean canApplyAtEnchantingTable(ItemStack stack, Enchantment enchantment) {
        return false;
    }

    public static int getRemainingMeters(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return 0;
        }
        if (!stack.isDamageableItem()) {
            return MAX_WIRE_METERS;
        }
        return Math.max(0, stack.getMaxDamage() - stack.getDamageValue());
    }

    public static int computeWireCostMeters(double spanMeters) {
        return Math.max(1, (int) Math.ceil(Math.max(0.0D, spanMeters)));
    }

    public static ItemStack createStackWithRemainingMeters(int meters) {
        ItemStack stack = new ItemStack(BlastItems.TOOL_TRIPWIRE_KIT.get());
        int clamped = Mth.clamp(meters, 1, MAX_WIRE_METERS);
        stack.setDamageValue(MAX_WIRE_METERS - clamped);
        return stack;
    }

    public static double computePolylineSpan(
            List<TripwireEntity.Node> nodes,
            boolean firstIsMine,
            boolean lastIsMine
    ) {
        if (nodes == null || nodes.size() < 2) {
            return 0.0D;
        }
        int n = nodes.size();
        List<Vec3> pts = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            TripwireEntity.Node node = nodes.get(i);
            boolean isMine = (i == 0 && firstIsMine) || (i == n - 1 && lastIsMine);
            pts.add(TripwireEntity.computeWirePoint(node.anchorPos(), node.face(), isMine));
        }
        return getPendingTotalSpan(pts);
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> BastionClientExtensions.applyGeoItemRenderer(consumer));
    }

    public static boolean hasPendingAnchor(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.hasTag()) {
            return false;
        }
        CompoundTag tag = stack.getTag();
        return tag != null
                && tag.contains(TAG_PENDING_DIM)
                && tag.contains(TAG_PENDING_NODES, Tag.TAG_LIST)
                && !tag.getList(TAG_PENDING_NODES, Tag.TAG_COMPOUND).isEmpty();
    }

    public static boolean isPendingMineAnchor(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.hasTag() && stack.getTag() != null
                && (stack.getTag().contains(TAG_PENDING_MINE_ID) || stack.getTag().hasUUID(TAG_PENDING_MINE_UUID));
    }

    public static String getPendingDim(ItemStack stack) {
        if (!hasPendingAnchor(stack) || stack.getTag() == null) {
            return "";
        }
        return stack.getTag().getString(TAG_PENDING_DIM);
    }

    public static List<TripwireEntity.Node> getPendingNodes(ItemStack stack) {
        if (!hasPendingAnchor(stack) || stack.getTag() == null) {
            return Collections.emptyList();
        }
        ListTag list = stack.getTag().getList(TAG_PENDING_NODES, Tag.TAG_COMPOUND);
        List<TripwireEntity.Node> nodes = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            CompoundTag nt = list.getCompound(i);
            Vec3 pos = new Vec3(nt.getDouble("x"), nt.getDouble("y"), nt.getDouble("z"));
            Direction face = Direction.from3DDataValue(nt.getByte("f") & 0xFF);
            nodes.add(new TripwireEntity.Node(pos, face));
        }
        return nodes;
    }

    public static List<Vec3> getPendingWirePoints(ItemStack stack) {
        List<TripwireEntity.Node> nodes = getPendingNodes(stack);
        if (nodes.isEmpty()) {
            return Collections.emptyList();
        }
        boolean fromMine = isPendingMineAnchor(stack);
        List<Vec3> pts = new ArrayList<>(nodes.size());
        for (int i = 0; i < nodes.size(); i++) {
            TripwireEntity.Node n = nodes.get(i);
            pts.add(TripwireEntity.computeWirePoint(n.anchorPos(), n.face(), i == 0 && fromMine));
        }
        return pts;
    }

    public static double getPendingTotalSpan(List<Vec3> wirePts) {
        double total = 0.0D;
        for (int i = 0; i + 1 < wirePts.size(); i++) {
            total += wirePts.get(i).distanceTo(wirePts.get(i + 1));
        }
        return total;
    }

    @Nullable
    public static Vec3 getPendingPos(ItemStack stack) {
        List<TripwireEntity.Node> nodes = getPendingNodes(stack);
        return nodes.isEmpty() ? null : nodes.get(nodes.size() - 1).anchorPos();
    }

    public static void clearPending(ItemStack stack) {
        if (stack == null || !stack.hasTag()) {
            return;
        }
        CompoundTag tag = stack.getTag();
        if (tag != null) {
            tag.remove(TAG_PENDING_NODES);
            tag.remove(TAG_PENDING_DIM);
            tag.remove(TAG_PENDING_MINE_ID);
            tag.remove(TAG_PENDING_MINE_UUID);
            if (tag.isEmpty()) {
                stack.setTag(null);
            }
        }
    }

    private static void savePendingNodes(
            ItemStack stack,
            String dim,
            List<TripwireEntity.Node> nodes,
            @Nullable PlacedExplosiveEntity mineAnchor
    ) {
        CompoundTag tag = stack.getOrCreateTag();
        ListTag list = new ListTag();
        for (TripwireEntity.Node n : nodes) {
            CompoundTag nt = new CompoundTag();
            nt.putDouble("x", n.anchorPos().x);
            nt.putDouble("y", n.anchorPos().y);
            nt.putDouble("z", n.anchorPos().z);
            nt.putByte("f", (byte) n.face().get3DDataValue());
            list.add(nt);
        }
        tag.put(TAG_PENDING_NODES, list);
        tag.putString(TAG_PENDING_DIM, dim);
        if (mineAnchor != null) {
            tag.putInt(TAG_PENDING_MINE_ID, mineAnchor.getId());
            tag.putUUID(TAG_PENDING_MINE_UUID, mineAnchor.getUUID());
        } else if (nodes.size() <= 1) {
            tag.remove(TAG_PENDING_MINE_ID);
            tag.remove(TAG_PENDING_MINE_UUID);
        }
    }

    @Nullable
    public static AnchorTarget resolveAnchorTarget(Level level, BlockPos pos, Direction face, Vec3 clickLoc) {
        BlockState clickedState = level.getBlockState(pos);
        if (!clickedState.getCollisionShape(level, pos).isEmpty()) {
            return new AnchorTarget(clickLoc, face);
        }
        for (int depth = 1; depth <= 2; depth++) {
            BlockPos belowPos = pos.below(depth);
            BlockState belowState = level.getBlockState(belowPos);
            VoxelShape belowShape = belowState.getCollisionShape(level, belowPos);
            if (!belowShape.isEmpty()) {
                double topY = belowPos.getY() + belowShape.max(Direction.Axis.Y);
                return new AnchorTarget(new Vec3(clickLoc.x, topY, clickLoc.z), Direction.UP);
            }
        }
        BlockPos behindPos = pos.relative(face.getOpposite());
        BlockState behindState = level.getBlockState(behindPos);
        VoxelShape behindShape = behindState.getCollisionShape(level, behindPos);
        if (!behindShape.isEmpty()) {
            double sx = clickLoc.x;
            double sy = clickLoc.y;
            double sz = clickLoc.z;
            switch (face.getAxis()) {
                case X -> sx = behindPos.getX() + (face.getAxisDirection() == Direction.AxisDirection.POSITIVE
                        ? behindShape.max(Direction.Axis.X) : behindShape.min(Direction.Axis.X));
                case Y -> sy = behindPos.getY() + (face.getAxisDirection() == Direction.AxisDirection.POSITIVE
                        ? behindShape.max(Direction.Axis.Y) : behindShape.min(Direction.Axis.Y));
                case Z -> sz = behindPos.getZ() + (face.getAxisDirection() == Direction.AxisDirection.POSITIVE
                        ? behindShape.max(Direction.Axis.Z) : behindShape.min(Direction.Axis.Z));
            }
            return new AnchorTarget(new Vec3(sx, sy, sz), face);
        }
        return null;
    }

    public static SegmentCheck validateSegment(Level level, Vec3 wireStart, Vec3 wireEnd, double existingTotalLen) {
        return validateSegment(level, wireStart, wireEnd, existingTotalLen, Integer.MAX_VALUE);
    }

    public static SegmentCheck validateSegment(
            Level level,
            Vec3 wireStart,
            Vec3 wireEnd,
            double existingTotalLen,
            int maxAvailableMeters
    ) {
        double segLen = wireStart.distanceTo(wireEnd);
        double totalAfter = existingTotalLen + segLen;
        if (segLen < MIN_SEG_METERS) {
            return new SegmentCheck(SegmentStatus.TOO_SHORT, segLen, totalAfter);
        }
        if (segLen > MAX_SEG_METERS) {
            return new SegmentCheck(SegmentStatus.TOO_LONG, segLen, totalAfter);
        }
        if (totalAfter > MAX_TOTAL_SPAN_METERS) {
            return new SegmentCheck(SegmentStatus.TOTAL_TOO_LONG, segLen, totalAfter);
        }
        if (computeWireCostMeters(totalAfter) > maxAvailableMeters) {
            return new SegmentCheck(SegmentStatus.INSUFFICIENT_WIRE, segLen, totalAfter);
        }
        if (!isSegmentClear(level, wireStart, wireEnd)) {
            return new SegmentCheck(SegmentStatus.BLOCKED, segLen, totalAfter);
        }
        return new SegmentCheck(SegmentStatus.OK, segLen, totalAfter);
    }

    public static boolean isSegmentClear(Level level, Vec3 wireStart, Vec3 wireEnd) {
        double len = wireStart.distanceTo(wireEnd);
        if (len <= 0.28D) {
            return true;
        }
        Vec3 dir = wireEnd.subtract(wireStart).scale(1.0D / len);
        double inset = Math.min(0.14D, len * 0.25D);
        Vec3 p0 = wireStart.add(dir.scale(inset));
        Vec3 p1 = wireEnd.subtract(dir.scale(inset));
        if (rayClear(level, p0, p1)) {
            return true;
        }
        // 微小掠边容错（仅 0.06m < 1 像素，绕过半砖/楼梯棱边擦碰，无法穿透实心墙体）
        if (rayClear(level, p0.add(0.0D, 0.06D, 0.0D), p1.add(0.0D, 0.06D, 0.0D))) {
            return true;
        }
        double horizLenSq = dir.x * dir.x + dir.z * dir.z;
        if (horizLenSq > 1.0E-4D) {
            double inv = 0.06D / Math.sqrt(horizLenSq);
            Vec3 side = new Vec3(-dir.z * inv, 0.0D, dir.x * inv);
            if (rayClear(level, p0.add(side), p1.add(side))
                    || rayClear(level, p0.subtract(side), p1.subtract(side))) {
                return true;
            }
        }
        return false;
    }

    private static boolean rayClear(Level level, Vec3 s, Vec3 e) {
        Boolean clear = BlockGetter.traverseBlocks(s, e, null, (ctx, bpos) -> {
            BlockState st = level.getBlockState(bpos);
            if (shouldIgnoreObstruction(level, bpos, st)) {
                return null;
            }
            VoxelShape shape = st.getCollisionShape(level, bpos);
            if (shape.isEmpty()) {
                return null;
            }
            return shape.clip(s, e, bpos) != null ? Boolean.FALSE : null;
        }, ctx -> Boolean.TRUE);
        return Boolean.TRUE.equals(clear);
    }

    private static boolean shouldIgnoreObstruction(Level level, BlockPos pos, BlockState st) {
        if (st.isAir() || st.getCollisionShape(level, pos).isEmpty()) {
            return true;
        }
        if (st.getBlock() instanceof CarpetBlock
                || st.getBlock() instanceof LeavesBlock
                || st.getBlock() instanceof PinkPetalsBlock) {
            return true;
        }
        return st.getBlock() instanceof SnowLayerBlock && st.getValue(SnowLayerBlock.LAYERS) <= 2;
    }

    private static void sendSegmentError(ServerPlayer sp, int availMeters, SegmentCheck check) {
        switch (check.status()) {
            case TOO_SHORT -> sp.displayClientMessage(Component.translatable("msg.tacz_bnb.ordnance.tripwire_too_short"), true);
            case TOO_LONG -> sp.displayClientMessage(Component.translatable("msg.tacz_bnb.ordnance.tripwire_too_long",
                    String.format("%.1f", check.segLen())), true);
            case TOTAL_TOO_LONG -> sp.displayClientMessage(Component.translatable("msg.tacz_bnb.ordnance.tripwire_total_too_long",
                    String.format("%.1f", check.totalAfter())), true);
            case INSUFFICIENT_WIRE -> sp.displayClientMessage(Component.translatable(
                    "msg.tacz_bnb.ordnance.tripwire_insufficient_wire",
                    availMeters,
                    computeWireCostMeters(check.totalAfter())
            ), true);
            case BLOCKED -> sp.displayClientMessage(Component.translatable("msg.tacz_bnb.ordnance.tripwire_blocked"), true);
            default -> {
            }
        }
    }

    public static InteractionResult handleExplosiveInteract(
            ServerPlayer sp,
            ItemStack stack,
            PlacedExplosiveEntity mine
    ) {
        if (!(sp.level() instanceof ServerLevel sl) || !mine.isAlive()
                || mine.getState() != PlacedExplosiveEntity.STATE_IDLE) {
            return InteractionResult.FAIL;
        }
        if (sp.isShiftKeyDown() && hasPendingAnchor(stack)) {
            return finishOrCancelPending(sp, stack);
        }

        String curDim = sl.dimension().location().toString();
        if (hasPendingAnchor(stack) && !curDim.equals(getPendingDim(stack))) {
            clearPending(stack);
        }

        int availMeters = sp.getAbilities().instabuild ? MAX_WIRE_METERS : getRemainingMeters(stack);
        Vec3 mineAnchor = mine.getTripwireAnchorPos();
        if (hasPendingAnchor(stack)) {
            List<TripwireEntity.Node> nodes = getPendingNodes(stack);
            if (isPendingMineAnchor(stack)) {
                if (nodes.size() >= 2) {
                    sp.displayClientMessage(Component.translatable("msg.tacz_bnb.ordnance.tripwire_mine_already_bound"), true);
                    return InteractionResult.FAIL;
                }
            } else if (!nodes.isEmpty()) {
                List<Vec3> wirePts = getPendingWirePoints(stack);
                Vec3 lastWire = wirePts.get(wirePts.size() - 1);
                double existingSpan = getPendingTotalSpan(wirePts);
                SegmentCheck check = validateSegment(sl, lastWire, mineAnchor, existingSpan, availMeters);
                if (check.status() != SegmentStatus.OK) {
                    sendSegmentError(sp, availMeters, check);
                    return InteractionResult.FAIL;
                }
                List<TripwireEntity.Node> completed = new ArrayList<>(nodes);
                completed.add(new TripwireEntity.Node(mineAnchor, mine.getAttachedFace()));
                return finalizePending(sl, sp, stack, completed, mine, false);
            }
        }

        if (availMeters < 1) {
            sp.displayClientMessage(Component.translatable(
                    "msg.tacz_bnb.ordnance.tripwire_insufficient_wire", availMeters, 1), true);
            return InteractionResult.FAIL;
        }
        clearPending(stack);
        List<TripwireEntity.Node> initNodes = List.of(new TripwireEntity.Node(mineAnchor, mine.getAttachedFace()));
        savePendingNodes(stack, curDim, initNodes, mine);
        sl.playSound(null, mineAnchor.x, mineAnchor.y, mineAnchor.z,
                BlastSounds.TRIPWIRE_PLACE.get(), SoundSource.BLOCKS, 0.80F, 1.12F);
        sp.displayClientMessage(Component.translatable(
                "msg.tacz_bnb.ordnance.tripwire_mine_locked",
                Component.translatable(mine.getSpec().translationKey())
        ), true);
        return InteractionResult.CONSUME;
    }

    public static InteractionResult finishOrCancelPending(ServerPlayer sp, ItemStack stack) {
        if (!(sp.level() instanceof ServerLevel sl) || !hasPendingAnchor(stack)) {
            return InteractionResult.PASS;
        }
        String curDim = sl.dimension().location().toString();
        if (!curDim.equals(getPendingDim(stack))) {
            clearPending(stack);
            return InteractionResult.CONSUME;
        }
        List<TripwireEntity.Node> nodes = getPendingNodes(stack);
        if (nodes.size() < 2) {
            clearPending(stack);
            sl.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                    BlastSounds.DEFUSE_SNIP.get(), SoundSource.PLAYERS, 0.70F, 1.15F);
            sp.displayClientMessage(Component.translatable("msg.tacz_bnb.ordnance.tripwire_cancelled"), true);
            return InteractionResult.CONSUME;
        }

        PlacedExplosiveEntity boundMine = null;
        boolean attachFirst = false;
        if (isPendingMineAnchor(stack)) {
            boundMine = resolvePendingMine(sl, stack);
            if (boundMine == null || !boundMine.isAlive() || boundMine.getState() != PlacedExplosiveEntity.STATE_IDLE) {
                clearPending(stack);
                sl.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                        BlastSounds.DEFUSE_SNIP.get(), SoundSource.PLAYERS, 0.70F, 0.95F);
                sp.displayClientMessage(Component.translatable("msg.tacz_bnb.ordnance.tripwire_mine_missing"), true);
                return InteractionResult.CONSUME;
            }
            attachFirst = true;
        }
        return finalizePending(sl, sp, stack, nodes, boundMine, attachFirst);
    }

    public static void handleUndoLastNode(ServerPlayer sp, ItemStack stack) {
        if (!(sp.level() instanceof ServerLevel sl) || !hasPendingAnchor(stack)) {
            return;
        }
        List<TripwireEntity.Node> nodes = new ArrayList<>(getPendingNodes(stack));
        if (nodes.size() <= 1) {
            clearPending(stack);
            sl.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                    BlastSounds.DEFUSE_SNIP.get(), SoundSource.PLAYERS, 0.70F, 1.00F);
            sp.displayClientMessage(Component.translatable("msg.tacz_bnb.ordnance.tripwire_cancelled"), true);
            return;
        }
        nodes.remove(nodes.size() - 1);
        CompoundTag tag = stack.getTag();
        String dim = tag != null ? tag.getString(TAG_PENDING_DIM) : sl.dimension().location().toString();
        PlacedExplosiveEntity mine = isPendingMineAnchor(stack) ? resolvePendingMine(sl, stack) : null;
        savePendingNodes(stack, dim, nodes, mine);
        sl.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                BlastSounds.DEFUSE_SNIP.get(), SoundSource.PLAYERS, 0.65F, 1.28F);
        sp.displayClientMessage(Component.translatable(
                "msg.tacz_bnb.ordnance.tripwire_node_undone",
                nodes.size(),
                MAX_NODES
        ), true);
    }

    @Nullable
    private static PlacedExplosiveEntity resolvePendingMine(ServerLevel sl, ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null) {
            return null;
        }
        if (tag.hasUUID(TAG_PENDING_MINE_UUID)) {
            Entity byUuid = sl.getEntity(tag.getUUID(TAG_PENDING_MINE_UUID));
            if (byUuid instanceof PlacedExplosiveEntity pe) {
                return pe;
            }
        }
        if (tag.contains(TAG_PENDING_MINE_ID)) {
            Entity byId = sl.getEntity(tag.getInt(TAG_PENDING_MINE_ID));
            if (byId instanceof PlacedExplosiveEntity pe) {
                return pe;
            }
        }
        return null;
    }

    private static InteractionResult finalizePending(
            ServerLevel sl,
            ServerPlayer sp,
            ItemStack stack,
            List<TripwireEntity.Node> nodes,
            @Nullable PlacedExplosiveEntity boundMine,
            boolean attachFirstToMine
    ) {
        double totalSpan = computePolylineSpan(
                nodes,
                boundMine != null && attachFirstToMine,
                boundMine != null && !attachFirstToMine
        );
        int wireCost = computeWireCostMeters(totalSpan);
        if (!sp.getAbilities().instabuild) {
            int avail = getRemainingMeters(stack);
            if (avail < wireCost) {
                sp.displayClientMessage(Component.translatable(
                        "msg.tacz_bnb.ordnance.tripwire_insufficient_wire",
                        avail,
                        wireCost
                ), true);
                return InteractionResult.FAIL;
            }
        }

        TripwireEntity created = TripwireEntity.spawnPolyline(sl, nodes, boundMine, attachFirstToMine, sp);
        created.setWireCostMeters(wireCost);
        TripwireEntity.Node lastNode = nodes.get(nodes.size() - 1);
        clearPending(stack);
        if (!sp.getAbilities().instabuild) {
            InteractionHand usedHand = (sp.getOffhandItem() == stack) ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
            int nextDamage = stack.getDamageValue() + wireCost;
            if (nextDamage >= MAX_WIRE_METERS) {
                stack.shrink(1);
                sp.broadcastBreakEvent(usedHand);
            } else {
                stack.setDamageValue(nextDamage);
            }
        }

        sl.playSound(null, lastNode.anchorPos().x, lastNode.anchorPos().y, lastNode.anchorPos().z,
                BlastSounds.TRIPWIRE_PLACE.get(), SoundSource.BLOCKS, 0.85F, 1.08F);

        if (boundMine != null) {
            Vec3 minePos = boundMine.getTripwireAnchorPos();
            sl.playSound(null, minePos.x, minePos.y, minePos.z,
                    BlastSounds.GRENADE_PIN_PULL.get(), SoundSource.BLOCKS, 0.70F, 1.25F);
            sp.displayClientMessage(Component.translatable(
                    "msg.tacz_bnb.ordnance.tripwire_mine_bound",
                    Math.max(1, nodes.size() - 1),
                    Component.translatable(boundMine.getSpec().translationKey())
            ), true);
        } else if (sp.getOffhandItem().getItem() instanceof GrenadeItem) {
            created.loadGrenade(sp, sp.getOffhandItem());
        } else {
            sp.displayClientMessage(Component.translatable(
                    "msg.tacz_bnb.ordnance.tripwire_anchor_b",
                    Math.max(1, nodes.size() - 1)
            ), true);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown() && hasPendingAnchor(stack)) {
            if (!level.isClientSide && player instanceof ServerPlayer sp) {
                finishOrCancelPending(sp, stack);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        return InteractionResultHolder.pass(stack);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        Direction face = ctx.getClickedFace();
        Player player = ctx.getPlayer();
        ItemStack stack = ctx.getItemInHand();

        if (player != null && player.isShiftKeyDown() && hasPendingAnchor(stack)) {
            if (!level.isClientSide && player instanceof ServerPlayer sp) {
                return finishOrCancelPending(sp, stack);
            }
            return InteractionResult.SUCCESS;
        }

        AnchorTarget target = resolveAnchorTarget(level, pos, face, ctx.getClickLocation());
        if (target == null) {
            return InteractionResult.FAIL;
        }

        if (!level.isClientSide && level instanceof ServerLevel sl && player instanceof ServerPlayer sp) {
            String curDim = sl.dimension().location().toString();
            if (hasPendingAnchor(stack) && !curDim.equals(getPendingDim(stack))) {
                clearPending(stack);
            }

            int availMeters = sp.getAbilities().instabuild ? MAX_WIRE_METERS : getRemainingMeters(stack);
            if (!hasPendingAnchor(stack)) {
                if (availMeters < 1) {
                    sp.displayClientMessage(Component.translatable(
                            "msg.tacz_bnb.ordnance.tripwire_insufficient_wire", availMeters, 1), true);
                    return InteractionResult.FAIL;
                }
                List<TripwireEntity.Node> initNodes = List.of(new TripwireEntity.Node(target.pos(), target.face()));
                savePendingNodes(stack, curDim, initNodes, null);
                sl.playSound(null, target.pos().x, target.pos().y, target.pos().z,
                        BlastSounds.TRIPWIRE_PLACE.get(), SoundSource.BLOCKS, 0.80F, 1.02F);
                sp.displayClientMessage(Component.translatable("msg.tacz_bnb.ordnance.tripwire_anchor_a"), true);
                return InteractionResult.CONSUME;
            }

            List<TripwireEntity.Node> nodes = new ArrayList<>(getPendingNodes(stack));
            List<Vec3> wirePts = getPendingWirePoints(stack);
            Vec3 lastWire = wirePts.get(wirePts.size() - 1);
            Vec3 nextWire = TripwireEntity.computeWirePoint(target.pos(), target.face(), false);
            double existingSpan = getPendingTotalSpan(wirePts);

            SegmentCheck check = validateSegment(sl, lastWire, nextWire, existingSpan, availMeters);
            if (check.status() != SegmentStatus.OK) {
                sendSegmentError(sp, availMeters, check);
                return InteractionResult.FAIL;
            }

            nodes.add(new TripwireEntity.Node(target.pos(), target.face()));
            if (nodes.size() >= MAX_NODES) {
                PlacedExplosiveEntity boundMine = isPendingMineAnchor(stack) ? resolvePendingMine(sl, stack) : null;
                boolean attachFirst = boundMine != null;
                if (isPendingMineAnchor(stack)
                        && (boundMine == null || !boundMine.isAlive() || boundMine.getState() != PlacedExplosiveEntity.STATE_IDLE)) {
                    clearPending(stack);
                    sp.displayClientMessage(Component.translatable("msg.tacz_bnb.ordnance.tripwire_mine_missing"), true);
                    return InteractionResult.FAIL;
                }
                return finalizePending(sl, sp, stack, nodes, boundMine, attachFirst);
            }

            PlacedExplosiveEntity mine = isPendingMineAnchor(stack) ? resolvePendingMine(sl, stack) : null;
            savePendingNodes(stack, curDim, nodes, mine);
            sl.playSound(null, target.pos().x, target.pos().y, target.pos().z,
                    BlastSounds.TRIPWIRE_PLACE.get(), SoundSource.BLOCKS,
                    0.82F, 1.02F + 0.05F * nodes.size());
            sp.displayClientMessage(Component.translatable(
                    "msg.tacz_bnb.ordnance.tripwire_node_added",
                    nodes.size() - 1,
                    nodes.size(),
                    MAX_NODES
            ), true);
            return InteractionResult.CONSUME;
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        int rem = getRemainingMeters(stack);
        int max = Math.max(1, stack.getMaxDamage());
        float ratio = (float) rem / (float) max;
        ChatFormatting col = ratio > 0.50F ? ChatFormatting.GREEN : (ratio > 0.15F ? ChatFormatting.YELLOW : ChatFormatting.RED);
        tooltip.add(Component.translatable("tooltip.tacz_bnb.tripwire.remaining", rem, max)
                .withStyle(col));
        tooltip.add(Component.translatable("tooltip.tacz_bnb.tripwire.hint.place")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.tacz_bnb.tripwire.hint.load")
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
