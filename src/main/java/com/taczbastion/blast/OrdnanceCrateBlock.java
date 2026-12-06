package com.taczbastion.blast;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 可放置地面的防爆军用投掷物补给箱（铁质 18 格 / 钻石重装 27 格，单格原生收纳 16 枚手雷）：
 * - 高抗爆阻尼（铁箱 120 / 钻石重装箱 360）防止基地测试或交火误炸毁箱；
 * - 潜影盒式整箱带走机制：挖掘或创造破坏非空箱时完整保留内部全部投掷物；
 * - 4 向水平朝向旋转，匹配 Blockbench 实体箱脚与防撞包角碰撞轮廓。
 */
public class OrdnanceCrateBlock extends BaseEntityBlock {
    public enum Tier {
        IRON(18, 6, 3, 2.4F, 120.0F, "block.tacz_bnb.ordnance_crate_iron"),
        DIAMOND(27, 9, 3, 3.0F, 360.0F, "block.tacz_bnb.ordnance_crate_diamond");

        private final int slots;
        private final int columns;
        private final int rows;
        private final float hardness;
        private final float explosionResistance;
        private final String titleKey;

        Tier(int slots, int columns, int rows, float hardness, float explosionResistance, String titleKey) {
            this.slots = slots;
            this.columns = columns;
            this.rows = rows;
            this.hardness = hardness;
            this.explosionResistance = explosionResistance;
            this.titleKey = titleKey;
        }

        public int slots() {
            return slots;
        }

        public int columns() {
            return columns;
        }

        public int rows() {
            return rows;
        }

        public float hardness() {
            return hardness;
        }

        public float explosionResistance() {
            return explosionResistance;
        }

        public String titleKey() {
            return titleKey;
        }
    }

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    private static final VoxelShape SHAPE_IRON_NS = Block.box(0.8D, 0.0D, 2.4D, 15.2D, 9.8D, 13.6D);
    private static final VoxelShape SHAPE_IRON_EW = Block.box(2.4D, 0.0D, 0.8D, 13.6D, 9.8D, 15.2D);
    private static final VoxelShape SHAPE_DIAMOND_NS = Block.box(0.4D, 0.0D, 1.8D, 15.6D, 10.8D, 14.2D);
    private static final VoxelShape SHAPE_DIAMOND_EW = Block.box(1.8D, 0.0D, 0.4D, 14.2D, 10.8D, 15.6D);

    private final Tier tier;

    public OrdnanceCrateBlock(Tier tier) {
        super(BlockBehaviour.Properties.of()
                .mapColor(MapColor.METAL)
                .sound(SoundType.METAL)
                .strength(tier.hardness(), tier.explosionResistance())
                .noOcclusion()
                .pushReaction(PushReaction.DESTROY));
        this.tier = tier;
        this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    public Tier getTier() {
        return tier;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction dir = state.getValue(FACING);
        boolean ew = (dir == Direction.EAST || dir == Direction.WEST);
        if (this.tier == Tier.DIAMOND) {
            return ew ? SHAPE_DIAMOND_EW : SHAPE_DIAMOND_NS;
        }
        return ew ? SHAPE_IRON_EW : SHAPE_IRON_NS;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new OrdnanceCrateBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide
                ? createTickerHelper(type, BlastBlocks.ORDNANCE_CRATE_BE.get(), OrdnanceCrateBlockEntity::lidAnimateTick)
                : null;
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (level.getBlockEntity(pos) instanceof OrdnanceCrateBlockEntity crate) {
            crate.recheckOpen();
        }
    }

    @Override
    public InteractionResult use(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            InteractionHand hand,
            BlockHitResult hit
    ) {
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof OrdnanceCrateBlockEntity crate) {
            NetworkHooks.openScreen(sp, crate, buf -> {
                buf.writeBlockPos(pos);
                buf.writeVarInt(crate.getTier().ordinal());
            });
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof OrdnanceCrateBlockEntity crate) {
            if (stack.hasCustomHoverName()) {
                crate.setCustomName(stack.getHoverName());
            }
            crate.markDirtyAndSync();
        }
    }

    @Override
    public ItemStack getCloneItemStack(BlockGetter level, BlockPos pos, BlockState state) {
        ItemStack stack = super.getCloneItemStack(level, pos, state);
        if (level.getBlockEntity(pos) instanceof OrdnanceCrateBlockEntity crate) {
            if (!crate.isEmpty()) {
                crate.saveToItem(stack);
            }
            if (crate.hasCustomName()) {
                stack.setHoverName(crate.getCustomName());
            }
        }
        return stack;
    }

    @Override
    public boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    public int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof OrdnanceCrateBlockEntity crate) {
            return crate.getAnalogOutputSignal();
        }
        return 0;
    }

    @Override
    public List<ItemStack> getDrops(BlockState state, LootParams.Builder builder) {
        BlockEntity be = builder.getOptionalParameter(LootContextParams.BLOCK_ENTITY);
        ItemStack drop = new ItemStack(this);
        if (be instanceof OrdnanceCrateBlockEntity crate) {
            if (!crate.isEmpty()) {
                crate.saveToItem(drop);
            }
            if (crate.hasCustomName()) {
                drop.setHoverName(crate.getCustomName());
            }
        }
        return List.of(drop);
    }

    @Override
    public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && player.isCreative()) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof OrdnanceCrateBlockEntity crate && (!crate.isEmpty() || crate.hasCustomName())) {
                ItemStack drop = new ItemStack(this);
                if (!crate.isEmpty()) {
                    crate.saveToItem(drop);
                }
                if (crate.hasCustomName()) {
                    drop.setHoverName(crate.getCustomName());
                }
                ItemEntity itemEntity = new ItemEntity(
                        level, pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D, drop);
                itemEntity.setDefaultPickUpDelay();
                level.addFreshEntity(itemEntity);
            }
        }
        super.playerWillDestroy(level, pos, state, player);
    }
}
