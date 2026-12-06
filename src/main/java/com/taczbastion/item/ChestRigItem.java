package com.taczbastion.item;

import com.google.common.collect.HashMultimap;
import com.google.common.collect.Multimap;
import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.IAmmoBox;
import com.taczbastion.client.BastionClientExtensions;
import com.taczbastion.menu.BaseHeldItemMenu;
import com.taczbastion.menu.ChestRigMenu;
import com.taczbastion.util.ArmorSlotHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * 数据驱动战术弹挂物品：
 * - 可穿戴于 Curios chest_rig 槽位或原版胸甲槽位（支持叠加外穿在防弹衣之外）；
 * - 依据 {@link ChestRigSpec} 动态提供 6~15 格弹药/副包携行袋、移速负重与胸前魔术贴章位。
 */
public class ChestRigItem extends Item {
    public static final int POUCH_SLOTS = 6;
    private static final UUID VANILLA_RIG_ATTR_UUID = UUID.fromString("c72f56b4-8a1e-4b3a-9d63-1b04e684e190");

    private final String modelKey;

    public ChestRigItem() {
        this("type_56_chest_rig");
    }

    public ChestRigItem(String modelKey) {
        super(new Properties().stacksTo(1));
        this.modelKey = modelKey;
    }

    public String getModelKey() {
        return modelKey;
    }

    public ChestRigSpec getSpec() {
        return ChestRigSpec.ofOrDefault(modelKey);
    }

    public int getPouchSlots() {
        return getSpec().pouchSlots();
    }

    public float getSpeedPenalty() {
        return getSpec().speedPenalty();
    }

    /** 判断物品是否为 TACZ 弹药或弹药盒（青框主弹药袋专用校验）。 */
    public static boolean isAmmoItem(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        Item item = stack.getItem();
        return item instanceof IAmmo || item instanceof IAmmoBox;
    }

    /**
     * 拟真分工槽位准入校验：
     * - 前 magSlots 格（青框弹药袋）：仅允许放入弹药/弹药盒，直接供 R 键快速换弹；
     * - 后排副包/臀包格（琥珀框）：允许放入任意非嵌套物品（医疗/食物/投掷物/备用弹药），不参与 R 键直接供弹。
     */
    public boolean canPlaceInSlot(int slot, ItemStack stack) {
        if (stack.isEmpty() || slot < 0 || slot >= getPouchSlots()) {
            return false;
        }
        if (PlateCarrierStorage.isContainerItemBlocked(stack)) {
            return false;
        }
        if (slot < getSpec().magSlots()) {
            return isAmmoItem(stack);
        }
        return true;
    }

    public boolean isUtilitySlot(int slot) {
        return slot >= getSpec().magSlots() && slot < getPouchSlots();
    }

    /**
     * 计算当前弹挂动态装载率（0.0 = 空弹挂无负重；1.0 = 满载达到该弹挂最大减速上限）。
     * 按每格堆叠填充比例细腻累加：空载为 0，随开火耗弹实时变轻。
     */
    public float getLoadRatio(ItemStack stack) {
        if (stack.isEmpty()) {
            return 0.0F;
        }
        int totalSlots = getPouchSlots();
        if (totalSlots <= 0) {
            return 0.0F;
        }
        ItemStackHandler pouch = loadPouch(stack);
        float weightSum = 0.0F;
        for (int i = 0; i < Math.min(totalSlots, pouch.getSlots()); i++) {
            ItemStack st = pouch.getStackInSlot(i);
            if (st.isEmpty()) {
                continue;
            }
            if (st.getItem() instanceof IAmmoBox box) {
                if (box.isAllTypeCreative(st) || box.isCreative(st)) {
                    weightSum += 1.0F;
                } else {
                    int cnt = Math.max(0, box.getAmmoCount(st));
                    weightSum += cnt <= 0 ? 0.15F : Mth.clamp(cnt / 60.0F, 0.20F, 1.0F);
                }
            } else {
                int maxStack = Math.max(1, st.getMaxStackSize());
                weightSum += Mth.clamp((float) st.getCount() / maxStack, 0.05F, 1.0F);
            }
        }
        return Mth.clamp(weightSum / totalSlots, 0.0F, 1.0F);
    }

    /** 当前实际生效的动态负重移速惩罚（空弹挂为 0，满载达到 ChestRigSpec.speedPenalty）。 */
    public float getEffectiveSpeedPenalty(ItemStack stack) {
        return getSpec().speedPenalty() * getLoadRatio(stack);
    }

    public boolean supportsFlagPatch() {
        return getSpec().supportsFlagPatch();
    }

    public static int getPouchSlots(ItemStack rigStack) {
        return (rigStack.getItem() instanceof ChestRigItem rig) ? rig.getPouchSlots() : POUCH_SLOTS;
    }

    public static ItemStackHandler loadPouch(ItemStack rigStack) {
        return PlateCarrierStorage.loadPouch(rigStack, PlateCarrierStorage.TAG_RIG_POUCH, getPouchSlots(rigStack));
    }

    public static void savePouch(ItemStack rigStack, ItemStackHandler handler) {
        PlateCarrierStorage.savePouch(rigStack, PlateCarrierStorage.TAG_RIG_POUCH, handler);
    }

    public Multimap<Attribute, AttributeModifier> buildWearerAttributes(UUID uuid, ItemStack stack) {
        Multimap<Attribute, AttributeModifier> modifiers = HashMultimap.create();
        float penalty = getEffectiveSpeedPenalty(stack);
        if (penalty > 0.0001F) {
            modifiers.put(
                    Attributes.MOVEMENT_SPEED,
                    new AttributeModifier(uuid, "tacz_bnb:rig_weight", -penalty, AttributeModifier.Operation.MULTIPLY_TOTAL)
            );
        }
        return modifiers;
    }

    @Override
    public Multimap<Attribute, AttributeModifier> getAttributeModifiers(EquipmentSlot slot, ItemStack stack) {
        if (slot == EquipmentSlot.CHEST) {
            return buildWearerAttributes(VANILLA_RIG_ATTR_UUID, stack);
        }
        return super.getAttributeModifiers(slot, stack);
    }

    @Override
    public @Nullable EquipmentSlot getEquipmentSlot(ItemStack stack) {
        return EquipmentSlot.CHEST;
    }

    @Override
    public boolean canEquip(ItemStack stack, EquipmentSlot armorType, Entity entity) {
        return entity instanceof LivingEntity living
                ? ArmorSlotHelper.canEquipInVanillaSlot(living, armorType, stack)
                : armorType == EquipmentSlot.CHEST;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack rig = player.getItemInHand(hand);
        if (player.isShiftKeyDown()) {
            if (!level.isClientSide && player instanceof ServerPlayer sp && ArmorSlotHelper.tryEquipHeldChestRig(sp, hand)) {
                return InteractionResultHolder.consume(rig);
            }
            return InteractionResultHolder.sidedSuccess(rig, level.isClientSide);
        }
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
            NetworkHooks.openScreen(
                    serverPlayer,
                    new SimpleMenuProvider(
                            (id, inv, p) -> new ChestRigMenu(id, inv, hand),
                            rig.getHoverName()
                    ),
                    buf -> buf.writeEnum(BaseHeldItemMenu.ContainerTarget.fromHand(hand))
            );
        }
        return InteractionResultHolder.sidedSuccess(rig, level.isClientSide);
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> BastionClientExtensions.applyGeoItemRenderer(consumer));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        ChestRigSpec spec = getSpec();
        tooltip.add(Component.translatable(spec.tier().translationKey()).withStyle(spec.tier().color())
                .append(Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY))
                .append(Component.translatable(spec.style().translationKey()).withStyle(spec.style().color())));

        int total = spec.pouchSlots();
        int filled = Integer.bitCount(PlateCarrierStorage.getRigPouchFillMask(stack));
        tooltip.add(Component.translatable("tooltip.tacz_bnb.rig.pouches", filled, total)
                .withStyle(filled > 0 ? ChatFormatting.YELLOW : ChatFormatting.GRAY));

        if (spec.speedPenalty() > 0.0F) {
            float curPenalty = getEffectiveSpeedPenalty(stack);
            String curStr = curPenalty > 0.0005F
                    ? String.format("-%.1f%%", curPenalty * 100.0F)
                    : "0.0%";
            tooltip.add(Component.translatable("tooltip.tacz_bnb.rig.speed_penalty",
                            curStr,
                            String.format("-%.1f%%", spec.speedPenalty() * 100.0F))
                    .withStyle(curPenalty > 0.0005F ? ChatFormatting.AQUA : ChatFormatting.GREEN));
        }

        if (spec.supportsFlagPatch()) {
            ItemStack patch = PlateCarrierStorage.getFlagPatch(stack);
            if (!patch.isEmpty()) {
                tooltip.add(Component.translatable("tooltip.tacz_bnb.rig.patch", patch.getHoverName())
                        .withStyle(ChatFormatting.GREEN));
            } else {
                tooltip.add(Component.translatable("tooltip.tacz_bnb.rig.patch_empty")
                        .withStyle(ChatFormatting.DARK_GRAY));
            }
        }
        tooltip.add(Component.translatable("tooltip.tacz_bnb.rig.hint").withStyle(ChatFormatting.DARK_GRAY));
    }
}
