package com.taczbastion.blast;

import com.taczbastion.client.BastionClientExtensions;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.fml.DistExecutor;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * 阵地布设爆破物品（统一覆盖 21 款遥控 C4 / 定向阔剑 / 压发地雷 / 抛射跳雷 / 破门爆破条）。
 */
public class OrdnanceItem extends Item {
    private final OrdnanceSpec spec;

    public OrdnanceItem(OrdnanceSpec spec) {
        super(new Properties().stacksTo(Math.max(1, spec.maxStack())));
        this.spec = spec;
    }

    public OrdnanceSpec getSpec() {
        return spec;
    }

    public String getModelKey() {
        return spec.id();
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> BastionClientExtensions.applyGeoItemRenderer(consumer));
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        Direction face = ctx.getClickedFace();
        BlockState state = level.getBlockState(pos);
        Player player = ctx.getPlayer();

        boolean validSurface = switch (spec.surface()) {
            case FLOOR_ONLY -> face == Direction.UP
                    && !state.getCollisionShape(level, pos).isEmpty()
                    && state.isFaceSturdy(level, pos, Direction.UP);
            case WALL_OR_DOOR -> face.getAxis().isHorizontal()
                    && !state.getCollisionShape(level, pos).isEmpty();
            case ANY_SURFACE -> !state.getCollisionShape(level, pos).isEmpty();
        };

        if (!validSurface) {
            if (!level.isClientSide && player instanceof ServerPlayer sp) {
                sp.displayClientMessage(Component.translatable("msg.tacz_bnb.ordnance.invalid_surface"), true);
            }
            return InteractionResult.FAIL;
        }

        if (!level.isClientSide && level instanceof ServerLevel serverLevel && player instanceof ServerPlayer sp) {
            int bindChannel = findPreferredChannel(sp);
            PlacedExplosiveEntity.placeOnSurface(
                    serverLevel, sp, spec, pos, face, ctx.getClickLocation(), bindChannel
            );
            if (!sp.getAbilities().instabuild) {
                ctx.getItemInHand().shrink(1);
            }
            serverLevel.playSound(null, ctx.getClickLocation().x, ctx.getClickLocation().y, ctx.getClickLocation().z,
                    BlastSounds.EXPLOSIVE_PLACE.get(), SoundSource.BLOCKS, 0.85F, 0.96F);

            switch (spec.kind()) {
                case REMOTE_C4 -> sp.displayClientMessage(Component.translatable(
                        "msg.tacz_bnb.ordnance.placed_remote", bindChannel), true);
                case CLAYMORE -> sp.displayClientMessage(Component.translatable(
                        "msg.tacz_bnb.ordnance.placed_claymore", bindChannel), true);
                case BREACH_CHARGE -> sp.displayClientMessage(Component.translatable(
                        "msg.tacz_bnb.ordnance.placed_breach", bindChannel), true);
                case PRESSURE_MINE, BOUNCING_MINE -> sp.displayClientMessage(Component.translatable(
                        "msg.tacz_bnb.ordnance.placed_mine",
                        fmt1(spec.armDelayTicks() / 20.0F)), true);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private static int findPreferredChannel(Player player) {
        ItemStack off = player.getOffhandItem();
        if (off.getItem() instanceof DetonatorItem) {
            return DetonatorItem.getChannel(off);
        }
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.items.size(); i++) {
            ItemStack st = inv.items.get(i);
            if (st.getItem() instanceof DetonatorItem) {
                return DetonatorItem.getChannel(st);
            }
        }
        return 1;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable(spec.tier().translationKey())
                .withStyle(spec.tier().color(), ChatFormatting.BOLD)
                .append(Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY))
                .append(Component.translatable(spec.kind().translationKey()).withStyle(spec.kind().color()))
                .append(Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY))
                .append(Component.translatable(spec.faction().translationKey()).withStyle(ChatFormatting.GRAY)));

        if (spec.isDirectional()) {
            tooltip.add(Component.translatable(
                    "tooltip.tacz_bnb.ordnance.stat.cone",
                    Math.round(spec.coneHalfAngleDeg() * 2.0F),
                    fmt1(spec.coneRange()),
                    spec.shrapnelCount(),
                    fmt1(spec.shrapnelDamage())
            ).withStyle(ChatFormatting.GOLD));
            if (spec.iffFriendly()) {
                tooltip.add(Component.translatable("tooltip.tacz_bnb.ordnance.stat.iff")
                        .withStyle(ChatFormatting.AQUA));
            }
        } else if (spec.kind() == OrdnanceSpec.OrdnanceKind.BREACH_CHARGE) {
            tooltip.add(Component.translatable(
                    "tooltip.tacz_bnb.ordnance.stat.breach",
                    spec.breachPowerTier(),
                    fmt1(spec.blastRadius()),
                    fmt1(spec.overpressureDamage())
            ).withStyle(ChatFormatting.LIGHT_PURPLE));
            if (spec.breachFlash()) {
                tooltip.add(Component.translatable("tooltip.tacz_bnb.ordnance.stat.breach_flash")
                        .withStyle(ChatFormatting.AQUA));
            }
        } else {
            tooltip.add(Component.translatable(
                    "tooltip.tacz_bnb.ordnance.stat.blast",
                    fmt1(spec.blastRadius()),
                    fmt1(spec.overpressureDamage()),
                    spec.shrapnelCount(),
                    fmt1(spec.shrapnelDamage())
            ).withStyle(ChatFormatting.RED));
            if (spec.thermobaric()) {
                tooltip.add(Component.translatable("tooltip.tacz_bnb.grenade.stat.thermobaric")
                        .withStyle(ChatFormatting.DARK_RED));
            }
        }

        if (spec.kind() == OrdnanceSpec.OrdnanceKind.BOUNCING_MINE) {
            tooltip.add(Component.translatable(
                    "tooltip.tacz_bnb.ordnance.stat.bounce",
                    fmt1(spec.bounceHeight()),
                    fmt1(spec.triggerRange())
            ).withStyle(ChatFormatting.AQUA));
        } else if (spec.kind() == OrdnanceSpec.OrdnanceKind.PRESSURE_MINE) {
            tooltip.add(Component.translatable(
                    "tooltip.tacz_bnb.ordnance.stat.trigger",
                    fmt1(spec.triggerRange())
            ).withStyle(ChatFormatting.YELLOW));
        } else if (spec.kind() == OrdnanceSpec.OrdnanceKind.CLAYMORE) {
            tooltip.add(Component.translatable(
                    "tooltip.tacz_bnb.ordnance.stat.ir_laser",
                    fmt1(spec.triggerRange())
            ).withStyle(ChatFormatting.RED));
        }

        tooltip.add(Component.translatable(
                "tooltip.tacz_bnb.ordnance.stat.defuse",
                fmt1(spec.defuseTicks() / 20.0F)
        ).withStyle(ChatFormatting.GRAY));

        String hintKey = switch (spec.kind()) {
            case REMOTE_C4 -> "tooltip.tacz_bnb.ordnance.hint.remote";
            case CLAYMORE -> "tooltip.tacz_bnb.ordnance.hint.claymore";
            case PRESSURE_MINE, BOUNCING_MINE -> "tooltip.tacz_bnb.ordnance.hint.mine";
            case BREACH_CHARGE -> "tooltip.tacz_bnb.ordnance.hint.breach";
        };
        tooltip.add(Component.translatable(hintKey).withStyle(ChatFormatting.DARK_GRAY));
    }

    private static String fmt1(float val) {
        return String.format(Locale.ROOT, "%.1f", val);
    }
}
