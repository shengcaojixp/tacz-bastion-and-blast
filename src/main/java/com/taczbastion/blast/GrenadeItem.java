package com.taczbastion.blast;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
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
 * 战术投掷物物品基类：
 * - 绑定 {@link GrenadeSpec} 规格数据，按类别堆叠（2~4 枚）；
 * - 接入客户端 3D Bedrock 物品与第一/第三人称拉环投掷扩展；
 * - 屏蔽手持时的原版破坏方块动作，由输入控制器统一处理高抛/低抛与提前放握片拉燃。
 */
public class GrenadeItem extends Item {
    private final GrenadeSpec spec;

    public GrenadeItem(GrenadeSpec spec) {
        super(new Properties().stacksTo(Math.max(1, spec.maxStackSize())));
        this.spec = spec;
    }

    public GrenadeSpec getSpec() {
        return spec;
    }

    public String getModelKey() {
        return spec.id();
    }

    @Override
    public int getMaxStackSize(ItemStack stack) {
        return Math.max(1, spec.effectiveMaxStackSize());
    }

    @Override
    public boolean canAttackBlock(BlockState state, Level level, BlockPos pos, Player player) {
        return false;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return InteractionResultHolder.pass(player.getItemInHand(hand));
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.taczbastion.client.blast.GrenadeClientExtensions.apply(consumer));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        // 1. 分级 · 类别 · 阵营
        tooltip.add(Component.translatable(spec.tier().translationKey())
                .withStyle(spec.tier().color(), ChatFormatting.BOLD)
                .append(Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY))
                .append(Component.translatable(spec.category().translationKey()).withStyle(spec.category().color()))
                .append(Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY))
                .append(Component.translatable(spec.faction().translationKey()).withStyle(ChatFormatting.GRAY)));

        // 2. 引信结构与引信延时
        Component fuseName = Component.translatable(spec.fuseType().translationKey());
        if (spec.fuseType() == GrenadeSpec.FuseType.IMPACT_HYBRID) {
            tooltip.add(Component.translatable(
                    "tooltip.tacz_bnb.grenade.fuse_impact",
                    fuseName,
                    fmt1(spec.impactArmSeconds()),
                    fmt1(spec.effectiveFuseSeconds())
            ).withStyle(ChatFormatting.YELLOW));
        } else if (spec.fuseType() == GrenadeSpec.FuseType.IMPACT_GLASS) {
            tooltip.add(Component.translatable(
                    "tooltip.tacz_bnb.grenade.fuse_glass",
                    fuseName
            ).withStyle(ChatFormatting.GOLD));
        } else {
            tooltip.add(Component.translatable(
                    "tooltip.tacz_bnb.grenade.fuse_timed",
                    fuseName,
                    fmt1(spec.effectiveFuseSeconds())
            ).withStyle(ChatFormatting.GRAY));
        }

        // 3. 爆破与破片参数
        float effBlastRadius = spec.effectiveBlastRadius();
        if (effBlastRadius > 0.0f) {
            tooltip.add(Component.translatable(
                    "tooltip.tacz_bnb.grenade.stat.blast",
                    fmt1(effBlastRadius),
                    fmt1(spec.effectiveOverpressureDamage())
            ).withStyle(ChatFormatting.RED));
            int effShrapnelCount = spec.effectiveShrapnelCount();
            if (effShrapnelCount > 0) {
                tooltip.add(Component.translatable(
                        "tooltip.tacz_bnb.grenade.stat.shrapnel",
                        effShrapnelCount,
                        fmt1(spec.effectiveShrapnelDamage())
                ).withStyle(ChatFormatting.GOLD));
            }
            if (spec.category() == GrenadeSpec.Category.THERMOBARIC) {
                tooltip.add(Component.translatable("tooltip.tacz_bnb.grenade.stat.thermobaric")
                        .withStyle(ChatFormatting.DARK_RED));
            }
        }

        // 4. 闪光与多响参数
        float effFlashRadius = spec.effectiveFlashRadius();
        if (effFlashRadius > 0.0f) {
            if (spec.multiBangCount() > 1) {
                tooltip.add(Component.translatable(
                        "tooltip.tacz_bnb.grenade.stat.multi_flash",
                        spec.multiBangCount(),
                        fmt1(effFlashRadius),
                        fmt1(spec.effectiveFlashDurationSec())
                ).withStyle(ChatFormatting.AQUA));
            } else {
                tooltip.add(Component.translatable(
                        "tooltip.tacz_bnb.grenade.stat.flash",
                        fmt1(effFlashRadius),
                        fmt1(spec.effectiveFlashDurationSec())
                ).withStyle(ChatFormatting.AQUA));
            }
        }

        // 5. 烟幕 / 抗热成像 / 催泪与特种气雾参数
        float effSmokeRadius = spec.effectiveSmokeRadius();
        if (effSmokeRadius > 0.0f) {
            boolean isSpecialGas = spec.category() == GrenadeSpec.Category.TOXIC_GAS
                    || spec.category() == GrenadeSpec.Category.CORROSIVE_GAS;
            tooltip.add(Component.translatable(
                    isSpecialGas
                            ? "tooltip.tacz_bnb.grenade.stat.gas_area"
                            : "tooltip.tacz_bnb.grenade.stat.smoke",
                    fmt1(effSmokeRadius),
                    fmt1(spec.effectiveSmokeDurationSec())
            ).withStyle(ChatFormatting.GREEN));
            if (spec.blocksThermal()) {
                tooltip.add(Component.translatable("tooltip.tacz_bnb.grenade.stat.ir_block")
                        .withStyle(ChatFormatting.LIGHT_PURPLE));
            }
            GrenadeSpec.GasProfile gas = spec.gasProfile();
            switch (gas) {
                case TOXIN_HEAVY -> tooltip.add(Component.translatable("tooltip.tacz_bnb.grenade.stat.toxin_heavy")
                        .withStyle(ChatFormatting.GREEN));
                case RIOT_DISORIENT -> tooltip.add(Component.translatable("tooltip.tacz_bnb.grenade.stat.riot_disorient")
                        .withStyle(ChatFormatting.YELLOW));
                case CHOKE_BURST -> tooltip.add(Component.translatable("tooltip.tacz_bnb.grenade.stat.choke_burst")
                        .withStyle(ChatFormatting.RED));
                case CORROSIVE_MIST -> tooltip.add(Component.translatable(
                        "tooltip.tacz_bnb.grenade.stat.corrosive_mist",
                        fmt1(spec.effectiveFireRadius()),
                        fmt1(spec.effectiveFireDurationSec())
                ).withStyle(ChatFormatting.GOLD));
                case CS_TEAR -> tooltip.add(Component.translatable("tooltip.tacz_bnb.grenade.stat.tear_gas")
                        .withStyle(ChatFormatting.YELLOW));
                case NONE -> {
                }
            }
            if (spec.instantSmokeBurst()) {
                tooltip.add(Component.translatable("tooltip.tacz_bnb.grenade.stat.instant_burst")
                        .withStyle(ChatFormatting.AQUA));
            }
        }

        // 6. 燃烧 / 铝热参数
        float effFireRadius = spec.effectiveFireRadius();
        if (effFireRadius > 0.0f && spec.category() != GrenadeSpec.Category.CORROSIVE_GAS) {
            tooltip.add(Component.translatable(
                    "tooltip.tacz_bnb.grenade.stat.fire",
                    fmt1(effFireRadius),
                    fmt1(spec.effectiveFireDurationSec())
            ).withStyle(ChatFormatting.GOLD));
            if (spec.thermiteMeltMultiplier() > 1.5f) {
                tooltip.add(Component.translatable("tooltip.tacz_bnb.grenade.stat.thermite")
                        .withStyle(ChatFormatting.RED));
            }
        }

        // 7. 操控提示
        tooltip.add(Component.translatable("tooltip.tacz_bnb.grenade.hint.controls")
                .withStyle(ChatFormatting.DARK_GRAY));
    }

    private static String fmt1(float val) {
        return String.format(Locale.ROOT, "%.1f", val);
    }
}
