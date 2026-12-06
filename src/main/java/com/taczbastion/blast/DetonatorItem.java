package com.taczbastion.blast;

import com.taczbastion.client.BastionClientExtensions;
import com.taczbastion.registry.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.fml.DistExecutor;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

/**
 * 无线战术起爆器（M57 捏发式 / PM-4 电磁起爆器）：
 * - 右键触发当前频道装药（齐爆序列延迟 / 单爆依次起爆）；
 * - 潜行右键切换频道 CH-1..CH-4；潜行左键切换「齐爆 / 单爆」模式；
 * - 潜行对着已部署炸药/阔剑/破门条右键可现场重绑频道。
 */
public class DetonatorItem extends Item {
    public static final String TAG_CHANNEL = "Channel";
    public static final String TAG_SALVO_MODE = "SalvoMode";

    public enum Style {
        M57_CLACKER("tool_detonator_m57", 96.0D, 2),
        PM4_ELECTRO("tool_detonator_ru_pm4", 140.0D, 1);

        private final String modelKey;
        private final double range;
        private final int staggerTicks;

        Style(String modelKey, double range, int staggerTicks) {
            this.modelKey = modelKey;
            this.range = range;
            this.staggerTicks = staggerTicks;
        }

        public String modelKey() {
            return modelKey;
        }

        public double range() {
            return range;
        }

        public int staggerTicks() {
            return staggerTicks;
        }
    }

    private final Style style;

    public DetonatorItem(Style style) {
        super(new Properties().stacksTo(1));
        this.style = style;
    }

    public Style getStyle() {
        return style;
    }

    public String getModelKey() {
        return style.modelKey();
    }

    public static int getChannel(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.hasTag()) {
            return 1;
        }
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(TAG_CHANNEL)) {
            return 1;
        }
        return Mth.clamp(tag.getInt(TAG_CHANNEL), 1, 4);
    }

    public static void setChannel(ItemStack stack, int channel) {
        if (stack != null && !stack.isEmpty()) {
            stack.getOrCreateTag().putInt(TAG_CHANNEL, Mth.clamp(channel, 1, 4));
        }
    }

    public static boolean isSalvoMode(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.hasTag()) {
            return true;
        }
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(TAG_SALVO_MODE)) {
            return true;
        }
        return tag.getBoolean(TAG_SALVO_MODE);
    }

    public static void setSalvoMode(ItemStack stack, boolean salvo) {
        if (stack != null && !stack.isEmpty()) {
            stack.getOrCreateTag().putBoolean(TAG_SALVO_MODE, salvo);
        }
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> BastionClientExtensions.applyGeoItemRenderer(consumer));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown()) {
            if (!level.isClientSide && player instanceof ServerPlayer sp) {
                int nextCh = (getChannel(stack) % 4) + 1;
                setChannel(stack, nextCh);
                level.playSound(null, player.getX(), player.getY(), player.getZ(),
                        ModSounds.HELMET_SWITCH_CLICK.get(), SoundSource.PLAYERS, 0.70F, 1.15F);
                sp.displayClientMessage(Component.translatable("msg.tacz_bnb.ordnance.detonator_channel", nextCh), true);
                BlastNetwork.sendDetonatorAnim(sp, BlastNetwork.DETONATOR_ANIM_SWITCH, style == Style.PM4_ELECTRO, hand);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }

        if (!level.isClientSide && level instanceof ServerLevel sl && player instanceof ServerPlayer sp) {
            int ch = getChannel(stack);
            double range = style.range();
            double rangeSq = range * range;
            AABB scan = player.getBoundingBox().inflate(range);
            List<PlacedExplosiveEntity> matched = sl.getEntitiesOfClass(
                    PlacedExplosiveEntity.class,
                    scan,
                    e -> e.isAlive()
                            && e.isOwnedBy(sp)
                            && e.isRemoteDetonatable()
                            && e.getChannel() == ch
                            && e.getState() == PlacedExplosiveEntity.STATE_IDLE
                            && e.distanceToSqr(sp) <= rangeSq
            );
            if (matched.isEmpty()) {
                level.playSound(null, player.getX(), player.getY(), player.getZ(),
                        ModSounds.HELMET_SWITCH_CLICK.get(), SoundSource.PLAYERS, 0.65F, 0.70F);
                sp.displayClientMessage(Component.translatable("msg.tacz_bnb.ordnance.detonator_empty", ch), true);
                BlastNetwork.sendDetonatorAnim(sp, BlastNetwork.DETONATOR_ANIM_EMPTY, style == Style.PM4_ELECTRO, hand);
                player.getCooldowns().addCooldown(this, 6);
            } else {
                matched.sort(Comparator
                        .comparingInt((PlacedExplosiveEntity e) -> -e.tickCount)
                        .thenComparingDouble(e -> e.distanceToSqr(sp)));
                level.playSound(null, player.getX(), player.getY(), player.getZ(),
                        BlastSounds.DETONATOR_CLICK.get(), SoundSource.PLAYERS, 0.95F, 1.02F);

                if (isSalvoMode(stack)) {
                    for (int i = 0; i < matched.size(); i++) {
                        matched.get(i).triggerRemoteDetonation(sp, 6 + i * style.staggerTicks());
                    }
                    sp.displayClientMessage(Component.translatable(
                            "msg.tacz_bnb.ordnance.detonator_salvo", ch, matched.size()), true);
                } else {
                    matched.get(0).triggerRemoteDetonation(sp, 6);
                    sp.displayClientMessage(Component.translatable(
                            "msg.tacz_bnb.ordnance.detonator_single", ch, matched.size() - 1), true);
                }
                BlastNetwork.sendDetonatorAnim(sp, BlastNetwork.DETONATOR_ANIM_FIRE, style == Style.PM4_ELECTRO, hand);
                player.getCooldowns().addCooldown(this, 12);
            }
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    public static void toggleMode(ServerPlayer player, ItemStack stack) {
        if (player == null || !(stack.getItem() instanceof DetonatorItem det)) {
            return;
        }
        boolean nextSalvo = !isSalvoMode(stack);
        setSalvoMode(stack, nextSalvo);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                ModSounds.HELMET_SWITCH_CLICK.get(), SoundSource.PLAYERS, 0.75F, nextSalvo ? 1.25F : 0.92F);
        player.displayClientMessage(Component.translatable(
                nextSalvo ? "msg.tacz_bnb.ordnance.detonator_mode_salvo"
                        : "msg.tacz_bnb.ordnance.detonator_mode_single"
        ), true);
        InteractionHand heldHand = (player.getOffhandItem() == stack) ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        BlastNetwork.sendDetonatorAnim(player, BlastNetwork.DETONATOR_ANIM_SWITCH, det.getStyle() == Style.PM4_ELECTRO, heldHand);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        int ch = getChannel(stack);
        boolean salvo = isSalvoMode(stack);
        tooltip.add(Component.translatable(
                "tooltip.tacz_bnb.detonator.status",
                ch,
                Component.translatable(salvo
                        ? "hud.tacz_bnb.ordnance.mode_salvo"
                        : "hud.tacz_bnb.ordnance.mode_single"),
                Math.round(style.range())
        ).withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable("tooltip.tacz_bnb.detonator.hint.controls")
                .withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("tooltip.tacz_bnb.detonator.hint.bind")
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
