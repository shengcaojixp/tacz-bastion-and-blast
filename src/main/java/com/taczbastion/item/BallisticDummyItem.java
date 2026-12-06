package com.taczbastion.item;

import com.taczbastion.client.BastionClientExtensions;
import com.taczbastion.entity.BallisticDummyEntity;
import com.taczbastion.registry.ModEntities;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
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
 * 放置“弹道测试人偶靶子”的物品（用法类似盔甲架）
 */
public class BallisticDummyItem extends Item {
    public BallisticDummyItem() {
        super(new Properties().stacksTo(16));
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (context.getClickedFace() == Direction.DOWN) {
            return InteractionResult.FAIL;
        }
        Level level = context.getLevel();
        BlockPos placePos = context.getClickedPos().relative(context.getClickedFace());
        if (!level.getBlockState(placePos).canBeReplaced()) {
            return InteractionResult.FAIL;
        }

        if (level instanceof ServerLevel serverLevel) {
            BallisticDummyEntity dummy = ModEntities.BALLISTIC_DUMMY.get().create(serverLevel);
            if (dummy == null) {
                return InteractionResult.FAIL;
            }
            // 让放置出来的靶子正面朝向玩家
            float facingYaw = context.getPlayer() != null ? context.getPlayer().getYRot() + 180.0f : 0.0f;
            dummy.moveTo(placePos.getX() + 0.5, placePos.getY(), placePos.getZ() + 0.5, facingYaw, 0.0f);
            dummy.setYBodyRot(facingYaw);
            dummy.setYHeadRot(facingYaw);
            if (context.getPlayer() != null) {
                dummy.setOwnerUuid(context.getPlayer().getUUID());
            }
            serverLevel.addFreshEntity(dummy);

            level.playSound(null, dummy.getX(), dummy.getY(), dummy.getZ(),
                    SoundEvents.ARMOR_STAND_PLACE, SoundSource.BLOCKS, 0.75f, 0.9f);
            dummy.gameEvent(GameEvent.ENTITY_PLACE, context.getPlayer());
            if (context.getPlayer() == null || !context.getPlayer().isCreative()) {
                context.getItemInHand().shrink(1);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> BastionClientExtensions.applyGeoItemRenderer(consumer));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.tacz_bnb.dummy.hint_1").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.tacz_bnb.dummy.hint_2").withStyle(ChatFormatting.DARK_GRAY));
    }
}
