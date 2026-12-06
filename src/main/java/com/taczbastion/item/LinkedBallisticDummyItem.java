package com.taczbastion.item;

import com.taczbastion.client.BastionClientExtensions;
import com.taczbastion.entity.BallisticDummyEntity;
import com.taczbastion.entity.LinkedDummyConfig;
import com.taczbastion.registry.ModEntities;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.fml.DistExecutor;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;

/**
 * 痛感链接测试人偶：
 * - 手持潜行右键打开配置面板（绑定玩家、延迟反馈、伤害倍率/上限、纯反馈 0 伤害等）；
 * - 右键放置在地面后，对其造成的子弹/受击反馈会实时或延迟传输给绑定的玩家。
 */
public class LinkedBallisticDummyItem extends Item {
    public LinkedBallisticDummyItem() {
        super(new Properties().stacksTo(1));
    }

    public static LinkedDummyConfig readConfig(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag != null && tag.contains(LinkedDummyConfig.TAG_LINK_CONFIG)) {
            return LinkedDummyConfig.fromNbt(tag.getCompound(LinkedDummyConfig.TAG_LINK_CONFIG));
        }
        return LinkedDummyConfig.defaults();
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown()) {
            if (level.isClientSide) {
                LinkedDummyConfig cfg = readConfig(stack);
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                        com.taczbastion.client.BastionClientPacketHandlers.handleOpenHeldLinkedDummyScreen(
                                hand == InteractionHand.MAIN_HAND, cfg));
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        return InteractionResultHolder.pass(stack);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        Level level = context.getLevel();
        if (player != null && player.isShiftKeyDown()) {
            if (level.isClientSide) {
                LinkedDummyConfig cfg = readConfig(context.getItemInHand());
                boolean mainHand = context.getHand() == InteractionHand.MAIN_HAND;
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                        com.taczbastion.client.BastionClientPacketHandlers.handleOpenHeldLinkedDummyScreen(mainHand, cfg));
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        if (context.getClickedFace() == Direction.DOWN) {
            return InteractionResult.FAIL;
        }
        BlockPos placePos = context.getClickedPos().relative(context.getClickedFace());
        if (!level.getBlockState(placePos).canBeReplaced()) {
            return InteractionResult.FAIL;
        }

        if (level instanceof ServerLevel serverLevel) {
            BallisticDummyEntity dummy = ModEntities.BALLISTIC_DUMMY.get().create(serverLevel);
            if (dummy == null) {
                return InteractionResult.FAIL;
            }
            float facingYaw = player != null ? player.getYRot() + 180.0f : 0.0f;
            dummy.moveTo(placePos.getX() + 0.5, placePos.getY(), placePos.getZ() + 0.5, facingYaw, 0.0f);
            dummy.setYBodyRot(facingYaw);
            dummy.setYHeadRot(facingYaw);
            if (player != null) {
                dummy.setOwnerUuid(player.getUUID());
            }
            LinkedDummyConfig cfg = readConfig(context.getItemInHand());
            if (player != null && cfg.hasTarget() && !player.getUUID().equals(cfg.targetUuid())
                    && !LinkedDummyConfig.canBindOthers(player)) {
                cfg = cfg.withoutTarget();
                player.displayClientMessage(
                        Component.translatable("message.tacz_bnb.linked_dummy.survival_self_only")
                                .withStyle(ChatFormatting.RED),
                        true
                );
            }
            dummy.setLinkedConfig(true, cfg);
            serverLevel.addFreshEntity(dummy);

            level.playSound(null, dummy.getX(), dummy.getY(), dummy.getZ(),
                    SoundEvents.ARMOR_STAND_PLACE, SoundSource.BLOCKS, 0.75f, 1.15f);
            dummy.gameEvent(GameEvent.ENTITY_PLACE, player);
            if (player == null || !player.isCreative()) {
                context.getItemInHand().shrink(1);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return readConfig(stack).hasTarget();
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> BastionClientExtensions.applyGeoItemRenderer(consumer));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        LinkedDummyConfig cfg = readConfig(stack);
        if (cfg.hasTarget()) {
            tooltip.add(Component.translatable("tooltip.tacz_bnb.linked_dummy.bound", cfg.targetName())
                    .withStyle(ChatFormatting.AQUA));
        } else {
            tooltip.add(Component.translatable("tooltip.tacz_bnb.linked_dummy.unbound")
                    .withStyle(ChatFormatting.YELLOW));
        }
        String modeKey = switch (cfg.feedbackMode()) {
            case LinkedDummyConfig.MODE_FEEDBACK_ONLY -> "tooltip.tacz_bnb.linked_dummy.mode_feedback_only";
            case LinkedDummyConfig.MODE_DAMAGE_ONLY -> "tooltip.tacz_bnb.linked_dummy.mode_damage_only";
            default -> "tooltip.tacz_bnb.linked_dummy.mode_scaled";
        };
        tooltip.add(Component.translatable(modeKey).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.tacz_bnb.linked_dummy.params",
                        cfg.delayMs(), cfg.damageScalePct(),
                        cfg.maxDamageCap() <= 0.01f ? "∞" : String.format("%.1f", cfg.maxDamageCap()))
                .withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("tooltip.tacz_bnb.linked_dummy.hint_1").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.tacz_bnb.linked_dummy.hint_2").withStyle(ChatFormatting.DARK_GRAY));
    }
}
