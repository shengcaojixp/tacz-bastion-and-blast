package com.taczbastion.item;

import com.taczbastion.api.event.PlateInsertEvent;
import com.taczbastion.client.BastionClientExtensions;
import com.taczbastion.registry.ModSounds;
import com.taczbastion.util.ArmorSlotHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.DistExecutor;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;

/**
 * 防弹插板物品：放进防弹衣的前/后插板槽后可吸收并减免 TACZ 子弹伤害；
 * 穿戴防弹衣时持插板长按右键可在战地直接补充或替换正面防弹插板。
 */
public class BallisticPlateItem extends Item {
    public static final int USE_DURATION_TICKS = 54;

    private final int protectionTier;   // 防护等级（如 NIJ III / IV）
    private final float bulletReduction; // 基础枪伤减免比例（0..1）
    private final float apResistance;    // 抗穿甲系数（0..1，越高越不怕高穿深弹药）

    public BallisticPlateItem(int protectionTier, float bulletReduction, float apResistance, int maxDurability) {
        super(new Properties().stacksTo(1).durability(maxDurability));
        this.protectionTier = protectionTier;
        this.bulletReduction = bulletReduction;
        this.apResistance = apResistance;
    }

    public int getProtectionTier() {
        return protectionTier;
    }

    /**
     * 映射至工作台 / 战利品箱统一的 T1~T4 装备档位：Lv.1~2→T1，Lv.3→T2，Lv.4→T3，Lv.5→T4。
     */
    public HelmetModuleSpec.GearTier getGearTier() {
        if (protectionTier >= 5) {
            return HelmetModuleSpec.GearTier.TIER_4;
        }
        if (protectionTier == 4) {
            return HelmetModuleSpec.GearTier.TIER_3;
        }
        if (protectionTier == 3) {
            return HelmetModuleSpec.GearTier.TIER_2;
        }
        return HelmetModuleSpec.GearTier.TIER_1;
    }

    public float getBulletReduction() {
        return bulletReduction;
    }

    public float getApResistance() {
        return apResistance;
    }

    /**
     * 根据子弹穿甲率（armorIgnore: 0..1）计算插板实际生效的减伤比例
     */
    public float getEffectiveMitigation(float armorIgnore) {
        float clampedAp = Math.max(0.0f, Math.min(1.0f, armorIgnore));
        float apPenalty = clampedAp * (1.0f - apResistance);
        // 即使面对高穿甲弹，插板未碎时仍至少保留 15% 的基础缓冲
        return Math.max(0.15f, bulletReduction * (1.0f - apPenalty * 0.75f));
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return USE_DURATION_TICKS;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.CUSTOM;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack heldPlate = player.getItemInHand(hand);
        ItemStack carrier = getEquippedCarrier(player);
        if (carrier.isEmpty() || !(carrier.getItem() instanceof PlateCarrierItem pc) || !pc.supportsPlates()) {
            return InteractionResultHolder.pass(heldPlate);
        }
        ItemStack currentFront = PlateCarrierStorage.getPlate(carrier, PlateCarrierStorage.SLOT_FRONT);
        if (!canFieldReplaceFrontPlate(currentFront, heldPlate)) {
            if (!level.isClientSide) {
                player.displayClientMessage(
                        Component.translatable("message.tacz_bnb.plate_front_full").withStyle(ChatFormatting.YELLOW),
                        true
                );
            }
            return InteractionResultHolder.fail(heldPlate);
        }

        player.startUsingItem(hand);
        if (!level.isClientSide) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    ModSounds.REFIT_REMOVE.get(), SoundSource.PLAYERS, 0.42f, 1.04f);
        }
        return InteractionResultHolder.consume(heldPlate);
    }

    @Override
    public void onUseTick(Level level, LivingEntity living, ItemStack stack, int remainingUseTicks) {
        if (level.isClientSide) {
            return;
        }
        if (remainingUseTicks == 35) {
            // 副手扯开胸前魔术贴翻盖声（真实魔术贴撕开实录）
            level.playSound(null, living.getX(), living.getY(), living.getZ(),
                    ModSounds.PLATE_VELCRO_RIP.get(), SoundSource.PLAYERS, 0.74f, 1.00f);
        } else if (remainingUseTicks == 30) {
            level.playSound(null, living.getX(), living.getY(), living.getZ(),
                    ModSounds.PLATE_SLIDE_IN.get(), SoundSource.PLAYERS, 0.70f, 1.00f);
        } else if (remainingUseTicks == 14) {
            level.playSound(null, living.getX(), living.getY(), living.getZ(),
                    ModSounds.PLATE_SEAT_THUD.get(), SoundSource.PLAYERS, 0.66f, 1.00f);
        }
    }

    @Override
    public ItemStack finishUsingItem(ItemStack heldPlate, Level level, LivingEntity living) {
        if (level.isClientSide || !(living instanceof Player player)) {
            return heldPlate;
        }
        ItemStack carrier = getEquippedCarrier(player);
        if (carrier.isEmpty() || !(carrier.getItem() instanceof PlateCarrierItem pc) || !pc.supportsPlates()) {
            return heldPlate;
        }
        ItemStack currentFront = PlateCarrierStorage.getPlate(carrier, PlateCarrierStorage.SLOT_FRONT).copy();
        if (!canFieldReplaceFrontPlate(currentFront, heldPlate)) {
            return heldPlate;
        }

        ItemStack updatedCarrier = carrier.copy();
        ItemStack toInstall = heldPlate.copyWithCount(1);
        PlateInsertEvent.Pre preEvent = new PlateInsertEvent.Pre(player, updatedCarrier, currentFront, toInstall);
        if (MinecraftForge.EVENT_BUS.post(preEvent)) {
            return heldPlate;
        }
        toInstall = preEvent.getNewPlate();
        PlateCarrierStorage.setPlate(updatedCarrier, PlateCarrierStorage.SLOT_FRONT, toInstall);
        ArmorSlotHelper.saveEquippedCarrier(player, updatedCarrier);

        ItemStack returnedStack = heldPlate;
        if (!player.getAbilities().instabuild) {
            heldPlate.shrink(1);
        }
        if (!currentFront.isEmpty()) {
            if (heldPlate.isEmpty() && !player.getAbilities().instabuild) {
                returnedStack = currentFront;
            } else if (!player.getInventory().add(currentFront)) {
                player.drop(currentFront, false);
            }
        }

        MinecraftForge.EVENT_BUS.post(new PlateInsertEvent.Post(player, updatedCarrier, currentFront, toInstall));

        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                ModSounds.PLATE_PAT_LOCK.get(), SoundSource.PLAYERS, 0.82f, 1.00f);
        player.displayClientMessage(
                Component.translatable("message.tacz_bnb.plate_front_installed", toInstall.getHoverName())
                        .withStyle(ChatFormatting.GREEN),
                true
        );
        return returnedStack;
    }

    public static boolean canFieldReplaceFrontPlate(ItemStack currentFront, ItemStack heldPlate) {
        if (currentFront.isEmpty()) {
            return true;
        }
        if (currentFront.getItem() != heldPlate.getItem()) {
            return true;
        }
        int curRem = currentFront.getMaxDamage() - currentFront.getDamageValue();
        int newRem = heldPlate.getMaxDamage() - heldPlate.getDamageValue();
        return currentFront.getDamageValue() > 0 && newRem > curRem;
    }

    private static ItemStack getEquippedCarrier(Player player) {
        return ArmorSlotHelper.getEquippedCarrier(player);
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> BastionClientExtensions.applyPlateInsertExtensions(consumer));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        HelmetModuleSpec.GearTier gearTier = getGearTier();
        tooltip.add(Component.translatable(gearTier.translationKey()).withStyle(gearTier.color(), ChatFormatting.BOLD));
        tooltip.add(Component.translatable("tooltip.tacz_bnb.plate.tier", protectionTier)
                .withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable(
                "tooltip.tacz_bnb.plate.reduction",
                Math.round(bulletReduction * 100),
                Math.round(apResistance * 100)
        ).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.tacz_bnb.plate.hint").withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    public boolean isValidRepairItem(ItemStack toRepair, ItemStack repair) {
        if (protectionTier <= 2) {
            return repair.is(net.minecraft.world.item.Items.LEATHER);
        }
        if (protectionTier <= 4) {
            return repair.is(net.minecraft.world.item.Items.IRON_INGOT);
        }
        return repair.is(net.minecraft.world.item.Items.DIAMOND);
    }
}
