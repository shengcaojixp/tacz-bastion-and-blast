package com.taczbastion.blast;

import com.taczbastion.BastionConfig;
import com.taczbastion.entity.BallisticDummyEntity;
import com.taczbastion.entity.LinkedDummyTracker;
import com.taczbastion.item.PlateCarrierItem;
import com.taczbastion.item.PlateCarrierStorage;
import com.taczbastion.util.ArmorSlotHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 战术燃烧弹/燃烧瓶/铝热剂/白磷地面真实火焰方块：
 * - 不蔓延也不烧毁任何木质或可燃建筑方块，仅在原位持续燃烧约 10~15 秒后自动熄灭；
 * - variant=0 燃油火焰（燃烧瓶，可被战术烟幕扑灭）；
 * - variant=1 铝热火焰（AN-M14/ZG-1/DSR-161，自供氧不可被烟幕扑灭，高温融蚀护甲内衬）；
 * - variant=2 白磷火焰（M34 WP，剧烈火花+浓白烟+烧蚀护甲）。
 */
public class TacticalFireBlock extends Block {
    public static final int VARIANT_OIL = 0;
    public static final int VARIANT_THERMITE = 1;
    public static final int VARIANT_WP = 2;

    public static final IntegerProperty VARIANT = IntegerProperty.create("variant", 0, 2);
    public static final IntegerProperty AGE = IntegerProperty.create("age", 0, 15);

    private static final VoxelShape FLAT_SHAPE = Block.box(0.0, 0.0, 0.0, 16.0, 1.0, 16.0);

    public TacticalFireBlock() {
        super(BlockBehaviour.Properties.of()
                .mapColor(MapColor.FIRE)
                .replaceable()
                .noCollission()
                .instabreak()
                .lightLevel(state -> 15)
                .sound(SoundType.WOOL)
                .pushReaction(PushReaction.DESTROY)
                .noLootTable());
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(VARIANT, VARIANT_OIL)
                .setValue(AGE, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(VARIANT, AGE);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return FLAT_SHAPE;
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        if (!level.getFluidState(pos).isEmpty()) {
            return false;
        }
        BlockPos below = pos.below();
        return level.getBlockState(below).isFaceSturdy(level, below, Direction.UP);
    }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean isMoving) {
        super.onPlace(state, level, pos, oldState, isMoving);
        if (!level.isClientSide) {
            if (!canSurvive(state, level, pos)) {
                level.removeBlock(pos, false);
                return;
            }
            if (!oldState.is(this)) {
                level.scheduleTick(pos, this, 16 + level.random.nextInt(7));
            }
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
        if (!canSurvive(state, level, pos)) {
            return Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        int variant = state.getValue(VARIANT);
        boolean extinguishedByRain = level.isRainingAt(pos) && variant != VARIANT_THERMITE;
        if (!canSurvive(state, level, pos) || !level.getFluidState(pos).isEmpty() || extinguishedByRain) {
            level.removeBlock(pos, false);
            return;
        }

        int age = state.getValue(AGE);
        if (age >= 15) {
            level.removeBlock(pos, false);
            return;
        }
        level.setBlock(pos, state.setValue(AGE, age + 1), Block.UPDATE_CLIENTS);
        level.scheduleTick(pos, this, 16 + random.nextInt(7));
    }

    @Override
    public void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (level.isClientSide || !entity.isAlive() || entity.fireImmune()) {
            return;
        }
        if (entity instanceof Player player && (player.isCreative() || player.isSpectator())) {
            return;
        }

        int variant = state.getValue(VARIANT);
        int fireTicks = switch (variant) {
            case VARIANT_THERMITE -> 120;
            case VARIANT_WP -> 100;
            default -> 80;
        };
        if (entity.getRemainingFireTicks() < fireTicks) {
            entity.setRemainingFireTicks(fireTicks);
        }

        if (entity.tickCount % 10 != 0) {
            return;
        }

        float fireDmgScale = BastionConfig.getFireDamageScale();
        if (fireDmgScale > 0.001f) {
            float dmg = switch (variant) {
                case VARIANT_THERMITE -> 3.0f;
                case VARIANT_WP -> 2.5f;
                default -> 1.5f;
            };
            entity.hurt(level.damageSources().inFire(), Math.max(0.5f, dmg * fireDmgScale));
        }

        // 铝热与白磷高温烧蚀防弹衣软质内衬
        float meltScale = BastionConfig.getFireArmorMeltScale();
        if (meltScale > 0.001f && (variant == VARIANT_THERMITE || variant == VARIANT_WP) && entity instanceof LivingEntity living) {
            LivingEntity carrierOwner = LinkedDummyTracker.resolveEffectiveCarrierOwner(living);
            ItemStack carrierStack = ArmorSlotHelper.getEquippedCarrier(carrierOwner);
            if (carrierStack.getItem() instanceof PlateCarrierItem
                    && carrierStack.isDamageableItem()
                    && carrierStack.getMaxDamage() > 0) {
                int wear = Math.max(1, Math.round(((variant == VARIANT_THERMITE) ? 4 : 2) * meltScale));
                PlateCarrierStorage.damageSideSoft(carrierStack, true, wear);
                PlateCarrierStorage.damageSideSoft(carrierStack, false, wear);
                ArmorSlotHelper.saveEquippedCarrier(carrierOwner, carrierStack);
                if (carrierOwner instanceof BallisticDummyEntity dummy) {
                    dummy.syncEquippedGearFlags();
                }
            }
        }
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        int variant = state.getValue(VARIANT);
        double x = pos.getX() + 0.12 + random.nextDouble() * 0.76;
        double y = pos.getY() + 0.08 + random.nextDouble() * 0.24;
        double z = pos.getZ() + 0.12 + random.nextDouble() * 0.76;

        switch (variant) {
            case VARIANT_THERMITE -> {
                level.addParticle(ParticleTypes.ELECTRIC_SPARK,
                        x, y + 0.12, z,
                        (random.nextDouble() - 0.5) * 0.16,
                        0.10 + random.nextDouble() * 0.14,
                        (random.nextDouble() - 0.5) * 0.16);
                if (random.nextFloat() < 0.65f) {
                    level.addParticle(ParticleTypes.END_ROD,
                            x, y + 0.15, z,
                            (random.nextDouble() - 0.5) * 0.08,
                            0.06 + random.nextDouble() * 0.08,
                            (random.nextDouble() - 0.5) * 0.08);
                }
                if (random.nextFloat() < 0.35f) {
                    level.addParticle(ParticleTypes.LAVA, x, y + 0.10, z, 0.0, 0.04, 0.0);
                }
            }
            case VARIANT_WP -> {
                level.addParticle(ParticleTypes.END_ROD,
                        x, y + 0.14, z,
                        (random.nextDouble() - 0.5) * 0.09,
                        0.07 + random.nextDouble() * 0.09,
                        (random.nextDouble() - 0.5) * 0.09);
                if (random.nextFloat() < 0.75f) {
                    level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE,
                            x, y + 0.22, z,
                            (random.nextDouble() - 0.5) * 0.025,
                            0.07 + random.nextDouble() * 0.04,
                            (random.nextDouble() - 0.5) * 0.025);
                }
            }
            default -> {
                if (random.nextFloat() < 0.65f) {
                    level.addParticle(ParticleTypes.FLAME,
                            x, y + 0.12, z,
                            (random.nextDouble() - 0.5) * 0.03,
                            0.04 + random.nextDouble() * 0.04,
                            (random.nextDouble() - 0.5) * 0.03);
                }
                if (random.nextFloat() < 0.25f) {
                    level.addParticle(ParticleTypes.LAVA, x, y + 0.08, z, 0.0, 0.03, 0.0);
                }
                if (random.nextFloat() < 0.45f) {
                    level.addParticle(ParticleTypes.SMOKE,
                            x, y + 0.30, z,
                            (random.nextDouble() - 0.5) * 0.02,
                            0.05 + random.nextDouble() * 0.03,
                            (random.nextDouble() - 0.5) * 0.02);
                }
            }
        }
    }

    /**
     * 烟幕灭火接口（CS 战术烟灭燃烧瓶火）：
     * 扑灭指定半径内的 {@link #VARIANT_OIL} 火焰方块（以及 {@code includeVanillaFire} 为 true 时的原版火）；
     * 保留 {@link #VARIANT_THERMITE} 铝热火焰（自供氧反应不可被烟雾窒息）。
     */
    public static int extinguishInRadius(Level level, Vec3 center, float radius, boolean includeVanillaFire) {
        if (level == null || level.isClientSide || center == null || radius <= 0.0f) {
            return 0;
        }
        int rCeil = (int) Math.ceil(radius);
        int yMin = Math.max(level.getMinBuildHeight(), (int) Math.floor(center.y) - 2);
        int yMax = Math.min(level.getMaxBuildHeight() - 1, (int) Math.ceil(center.y) + Math.max(3, Math.min(5, rCeil)));
        if (yMin > yMax) {
            return 0;
        }
        int ox = (int) Math.floor(center.x);
        int oz = (int) Math.floor(center.z);
        double rSqr = (double) radius * (double) radius;

        int minCx = (ox - rCeil) >> 4;
        int maxCx = (ox + rCeil) >> 4;
        int minCz = (oz - rCeil) >> 4;
        int maxCz = (oz + rCeil) >> 4;

        int extinguished = 0;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) {
                    continue;
                }
                int minX = Math.max(ox - rCeil, cx << 4);
                int maxX = Math.min(ox + rCeil, (cx << 4) + 15);
                int minZ = Math.max(oz - rCeil, cz << 4);
                int maxZ = Math.min(oz + rCeil, (cz << 4) + 15);

                int minSec = chunk.getSectionIndex(yMin);
                int maxSec = chunk.getSectionIndex(yMax);
                for (int secIdx = minSec; secIdx <= maxSec; secIdx++) {
                    LevelChunkSection section = chunk.getSection(secIdx);
                    if (section.hasOnlyAir() || !section.maybeHas(st ->
                            st.getBlock() instanceof TacticalFireBlock
                                    || (includeVanillaFire && (st.is(Blocks.FIRE) || st.is(Blocks.SOUL_FIRE))))) {
                        continue;
                    }
                    int secYBase = chunk.getSectionYFromSectionIndex(secIdx) << 4;
                    int secYMin = Math.max(yMin, secYBase);
                    int secYMax = Math.min(yMax, secYBase + 15);

                    for (int x = minX; x <= maxX; x++) {
                        int dx = x - ox;
                        for (int z = minZ; z <= maxZ; z++) {
                            int dz = z - oz;
                            if ((double) (dx * dx + dz * dz) > rSqr) {
                                continue;
                            }
                            for (int y = secYMin; y <= secYMax; y++) {
                                cursor.set(x, y, z);
                                BlockState st = level.getBlockState(cursor);
                                if (st.getBlock() instanceof TacticalFireBlock) {
                                    if (st.getValue(VARIANT) == VARIANT_OIL) {
                                        level.removeBlock(cursor, false);
                                        extinguished++;
                                    }
                                } else if (includeVanillaFire && (st.is(Blocks.FIRE) || st.is(Blocks.SOUL_FIRE))) {
                                    if (IncendiaryPoolEntity.isProtectedHighTempFire(level, cursor)) {
                                        continue;
                                    }
                                    level.removeBlock(cursor, false);
                                    extinguished++;
                                }
                            }
                        }
                    }
                }
            }
        }
        return extinguished;
    }
}
