package com.taczbastion.workbench;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 2×1 双格战术护具装配台方块：
 * - MAIN 主体格持有 BlockEntity 并负责整体渲染与物品掉落；
 * - AUX 副格沿 facing.getClockWise()（朝向正面时为玩家视角左侧）延伸，点击两格均打开同一装配台菜单；
 * - 任意一格被破坏或炸毁时同步清理另一半并确保仅掉落 1 个工作台。
 */
public class ArmorWorkbenchBlock extends BaseEntityBlock {
    public enum WorkbenchPart implements StringRepresentable {
        MAIN("main"),
        AUX("aux");

        private final String serializedName;

        WorkbenchPart(String serializedName) {
            this.serializedName = serializedName;
        }

        @Override
        public String getSerializedName() {
            return serializedName;
        }
    }

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<WorkbenchPart> PART = EnumProperty.create("part", WorkbenchPart.class);

    private static final VoxelShape TABLE_NS = Block.box(0.0D, 0.0D, 0.6D, 16.0D, 15.0D, 15.4D);
    private static final VoxelShape TABLE_EW = Block.box(0.6D, 0.0D, 0.0D, 15.4D, 15.0D, 16.0D);
    private static final VoxelShape SHAPE_NORTH = Shapes.or(TABLE_NS, Block.box(0.0D, 15.0D, 13.0D, 16.0D, 22.0D, 15.6D));
    private static final VoxelShape SHAPE_SOUTH = Shapes.or(TABLE_NS, Block.box(0.0D, 15.0D, 0.4D, 16.0D, 22.0D, 3.0D));
    private static final VoxelShape SHAPE_EAST = Shapes.or(TABLE_EW, Block.box(0.4D, 15.0D, 0.0D, 3.0D, 22.0D, 16.0D));
    private static final VoxelShape SHAPE_WEST = Shapes.or(TABLE_EW, Block.box(13.0D, 15.0D, 0.0D, 15.6D, 22.0D, 16.0D));

    public ArmorWorkbenchBlock() {
        super(BlockBehaviour.Properties.of()
                .mapColor(MapColor.METAL)
                .sound(SoundType.METAL)
                .strength(2.4F, 32.0F)
                .noOcclusion()
                .pushReaction(PushReaction.BLOCK));
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(PART, WorkbenchPart.MAIN));
    }

    public static Direction getAuxDirection(Direction facing) {
        return facing.getClockWise();
    }

    public static BlockPos getRootPos(BlockPos pos, BlockState state) {
        if (state.getValue(PART) == WorkbenchPart.MAIN) {
            return pos;
        }
        return pos.relative(state.getValue(FACING).getCounterClockWise());
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PART);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction facing = context.getHorizontalDirection().getOpposite();
        BlockPos mainPos = context.getClickedPos();
        BlockPos auxPos = mainPos.relative(getAuxDirection(facing));
        Level level = context.getLevel();
        if (!level.isInWorldBounds(auxPos) || !level.getWorldBorder().isWithinBounds(auxPos)) {
            return null;
        }
        if (!level.getBlockState(auxPos).canBeReplaced(context)) {
            return null;
        }
        return this.defaultBlockState()
                .setValue(FACING, facing)
                .setValue(PART, WorkbenchPart.MAIN);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && state.getValue(PART) == WorkbenchPart.MAIN) {
            Direction facing = state.getValue(FACING);
            BlockPos auxPos = pos.relative(getAuxDirection(facing));
            BlockState auxState = this.defaultBlockState()
                    .setValue(FACING, facing)
                    .setValue(PART, WorkbenchPart.AUX);
            level.setBlock(auxPos, auxState, Block.UPDATE_ALL);
            level.blockUpdated(pos, Blocks.AIR);
            state.updateNeighbourShapes(level, pos, Block.UPDATE_ALL);
        }
    }

    @Override
    public BlockState updateShape(
            BlockState state,
            Direction direction,
            BlockState neighborState,
            LevelAccessor level,
            BlockPos pos,
            BlockPos neighborPos
    ) {
        Direction facing = state.getValue(FACING);
        WorkbenchPart part = state.getValue(PART);
        Direction partnerDir = (part == WorkbenchPart.MAIN)
                ? getAuxDirection(facing)
                : facing.getCounterClockWise();
        if (direction == partnerDir) {
            WorkbenchPart expectedPart = (part == WorkbenchPart.MAIN) ? WorkbenchPart.AUX : WorkbenchPart.MAIN;
            if (!neighborState.is(this)
                    || neighborState.getValue(PART) != expectedPart
                    || neighborState.getValue(FACING) != facing) {
                return Blocks.AIR.defaultBlockState();
            }
        }
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    @Override
    public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide) {
            Direction facing = state.getValue(FACING);
            if (state.getValue(PART) == WorkbenchPart.AUX) {
                BlockPos mainPos = pos.relative(facing.getCounterClockWise());
                BlockState mainState = level.getBlockState(mainPos);
                if (mainState.is(this) && mainState.getValue(PART) == WorkbenchPart.MAIN) {
                    if (player.isCreative()) {
                        level.setBlock(mainPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
                    } else {
                        level.destroyBlock(mainPos, true, player);
                    }
                }
            } else {
                BlockPos auxPos = pos.relative(getAuxDirection(facing));
                BlockState auxState = level.getBlockState(auxPos);
                if (auxState.is(this) && auxState.getValue(PART) == WorkbenchPart.AUX) {
                    level.setBlock(auxPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
                }
            }
        }
        super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    public void onBlockExploded(BlockState state, Level level, BlockPos pos, Explosion explosion) {
        if (!level.isClientSide && state.getValue(PART) == WorkbenchPart.AUX) {
            BlockPos mainPos = getRootPos(pos, state);
            BlockState mainState = level.getBlockState(mainPos);
            if (mainState.is(this) && mainState.getValue(PART) == WorkbenchPart.MAIN) {
                level.destroyBlock(mainPos, true);
            }
        }
        super.onBlockExploded(state, level, pos, explosion);
    }

    @Override
    public List<ItemStack> getDrops(BlockState state, LootParams.Builder builder) {
        if (state.getValue(PART) == WorkbenchPart.MAIN) {
            return List.of(new ItemStack(this));
        }
        return List.of();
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
        return switch (state.getValue(FACING)) {
            case SOUTH -> SHAPE_SOUTH;
            case EAST -> SHAPE_EAST;
            case WEST -> SHAPE_WEST;
            default -> SHAPE_NORTH;
        };
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction dir = state.getValue(FACING);
        return (dir == Direction.EAST || dir == Direction.WEST) ? TABLE_EW : TABLE_NS;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(PART) == WorkbenchPart.MAIN ? new TacticalWorkbenchBlockEntity(pos, state) : null;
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
        BlockPos rootPos = getRootPos(pos, state);
        if (player instanceof ServerPlayer sp
                && level.getBlockEntity(rootPos) instanceof TacticalWorkbenchBlockEntity be) {
            NetworkHooks.openScreen(sp, be, buf -> {
                buf.writeBlockPos(rootPos);
                buf.writeEnum(WorkbenchStation.ARMOR);
            });
        }
        return InteractionResult.CONSUME;
    }
}
