package com.taczbastion.item;

import com.google.common.collect.HashMultimap;
import com.google.common.collect.Multimap;
import com.taczbastion.client.BastionClientExtensions;
import com.taczbastion.menu.BaseHeldItemMenu;
import com.taczbastion.menu.PlateCarrierMenu;
import com.taczbastion.registry.ModSounds;
import com.taczbastion.util.ArmorSlotHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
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
 * 防弹衣 / 携板背心物品：可装备在 Curios 的 plate_carrier 槽位或原版胸甲槽位，内部可装前/后两块防弹插板。
 * 同时支持“右键打开插板仓界面”和“副手拿插板右键快装 / Shift+右键快拆”。
 */
public class PlateCarrierItem extends Item {
    public enum ArmorTier {
        TIER_1("tooltip.tacz_bnb.tier.1", ChatFormatting.GRAY),
        TIER_2("tooltip.tacz_bnb.tier.2", ChatFormatting.GREEN),
        TIER_3_LIGHT("tooltip.tacz_bnb.tier.3_light", ChatFormatting.AQUA),
        TIER_3_BALANCED("tooltip.tacz_bnb.tier.3_balanced", ChatFormatting.BLUE),
        TIER_4("tooltip.tacz_bnb.tier.4", ChatFormatting.GOLD);

        private final String translationKey;
        private final ChatFormatting color;

        ArmorTier(String translationKey, ChatFormatting color) {
            this.translationKey = translationKey;
            this.color = color;
        }

        public String translationKey() {
            return translationKey;
        }

        public ChatFormatting color() {
            return color;
        }
    }

    private static final UUID VANILLA_CHEST_ATTR_UUID = UUID.fromString("b4c2d01e-7a5e-4c72-910b-8c7b888a2002");
    private final String modelKey;
    private final float softArmorMitigation; // 内置凯夫拉软甲的基础减伤（没有插板时兜底）
    private final float speedPenalty;        // 穿戴后的基础移速惩罚比例
    private final int pouchSlots;            // 内置前胸弹匣/战术袋格数
    private final double armorValue;         // 基础原版护甲值（可与原版盔甲叠加）
    private final boolean supportsPlates;    // 是否支持前/后防弹插板（早期纯软甲背心为 false）
    private final boolean supportsModules;   // 是否支持护肩/护裆外挂模块（如 6B45 / IBA / IOTV / MSV）
    @Nullable
    private final String moduleSeries;       // 适配的护肩/护裆模块系列（防止美俄跨系混装）
    @Nullable
    private final String upgradedNameKey;    // 装齐外挂模块后的升级名称（可选）
    private final String softArmorLabelKey;  // 软甲材质说明键（防弹尼龙 / 凯夫拉 / 芳纶）
    private final float blastMitigation;     // 防破片/爆破基础减伤比例
    private final ArmorTier tier;            // 护甲等级与战术定位标签
    private final int backpackSlots;         // 背部突击背包/杂物包格数（0 表示无背包）

    public PlateCarrierItem(
            String modelKey,
            float softArmorMitigation,
            float speedPenalty,
            int linerDurability,
            int pouchSlots,
            double armorValue,
            boolean supportsPlates,
            boolean supportsModules,
            @Nullable String moduleSeries,
            @Nullable String upgradedNameKey
    ) {
        this(modelKey, softArmorMitigation, speedPenalty, linerDurability, pouchSlots, armorValue,
                supportsPlates, supportsModules, moduleSeries, upgradedNameKey,
                "tooltip.tacz_bnb.carrier.soft_armor", softArmorMitigation);
    }

    public PlateCarrierItem(
            String modelKey,
            float softArmorMitigation,
            float speedPenalty,
            int linerDurability,
            int pouchSlots,
            double armorValue,
            boolean supportsPlates,
            boolean supportsModules,
            @Nullable String moduleSeries,
            @Nullable String upgradedNameKey,
            String softArmorLabelKey
    ) {
        this(modelKey, softArmorMitigation, speedPenalty, linerDurability, pouchSlots, armorValue,
                supportsPlates, supportsModules, moduleSeries, upgradedNameKey,
                softArmorLabelKey, softArmorMitigation);
    }

    public PlateCarrierItem(
            String modelKey,
            float softArmorMitigation,
            float speedPenalty,
            int linerDurability,
            int pouchSlots,
            double armorValue,
            boolean supportsPlates,
            boolean supportsModules,
            @Nullable String moduleSeries,
            @Nullable String upgradedNameKey,
            String softArmorLabelKey,
            float blastMitigation
    ) {
        this(modelKey, softArmorMitigation, speedPenalty, linerDurability, pouchSlots, armorValue,
                supportsPlates, supportsModules, moduleSeries, upgradedNameKey,
                softArmorLabelKey, blastMitigation, ArmorTier.TIER_3_BALANCED);
    }

    public PlateCarrierItem(
            String modelKey,
            float softArmorMitigation,
            float speedPenalty,
            int linerDurability,
            int pouchSlots,
            double armorValue,
            boolean supportsPlates,
            boolean supportsModules,
            @Nullable String moduleSeries,
            @Nullable String upgradedNameKey,
            String softArmorLabelKey,
            float blastMitigation,
            ArmorTier tier
    ) {
        this(modelKey, softArmorMitigation, speedPenalty, linerDurability, pouchSlots, armorValue,
                supportsPlates, supportsModules, moduleSeries, upgradedNameKey,
                softArmorLabelKey, blastMitigation, tier, 0);
    }

    public PlateCarrierItem(
            String modelKey,
            float softArmorMitigation,
            float speedPenalty,
            int linerDurability,
            int pouchSlots,
            double armorValue,
            boolean supportsPlates,
            boolean supportsModules,
            @Nullable String moduleSeries,
            @Nullable String upgradedNameKey,
            String softArmorLabelKey,
            float blastMitigation,
            ArmorTier tier,
            int backpackSlots
    ) {
        super(new Properties().stacksTo(1).durability(linerDurability));
        this.modelKey = modelKey;
        this.softArmorMitigation = softArmorMitigation;
        this.speedPenalty = speedPenalty;
        this.pouchSlots = pouchSlots;
        this.armorValue = armorValue;
        this.supportsPlates = supportsPlates;
        this.supportsModules = supportsModules;
        this.moduleSeries = moduleSeries;
        this.upgradedNameKey = upgradedNameKey;
        this.softArmorLabelKey = softArmorLabelKey;
        this.blastMitigation = blastMitigation;
        this.tier = tier;
        this.backpackSlots = backpackSlots;
    }

    public String getModelKey() {
        return modelKey;
    }

    public float getSoftArmorMitigation() {
        return softArmorMitigation;
    }

    public ArmorTier getTier() {
        return tier;
    }

    @Override
    public boolean isValidRepairItem(ItemStack toRepair, ItemStack repair) {
        return switch (tier) {
            case TIER_1, TIER_2 -> repair.is(net.minecraft.world.item.Items.LEATHER);
            case TIER_3_LIGHT, TIER_3_BALANCED -> repair.is(net.minecraft.world.item.Items.IRON_INGOT);
            case TIER_4 -> repair.is(net.minecraft.world.item.Items.DIAMOND);
        };
    }

    public int getPouchSlots() {
        return pouchSlots;
    }

    public int getBackpackSlots() {
        return backpackSlots;
    }

    public boolean supportsPlates() {
        return supportsPlates;
    }

    public boolean supportsModules() {
        return supportsModules;
    }

    public boolean isCompatibleModule(ItemStack stack) {
        if (!supportsModules || moduleSeries == null || !(stack.getItem() instanceof ModularArmorPieceItem mod)) {
            return false;
        }
        String targetSeries = mod.getModuleSeries();
        if (moduleSeries.equals(targetSeries)) {
            return true;
        }
        // 美系 DAPS / MOLLE 制式（IBA / IMTV / IOTV / MSV）肩甲与护裆可跨甲通用
        boolean selfUs = "us_iba".equals(moduleSeries) || "us_ocp".equals(moduleSeries);
        boolean modUs = "us_iba".equals(targetSeries) || "us_ocp".equals(targetSeries);
        if (selfUs && modUs) {
            return true;
        }
        // 俄军 Ratnik 体系（6B43 / 6B45）肩甲与护裆同源通用；FORT 系列各自专用
        boolean selfRatnik = "ru_6b45".equals(moduleSeries) || "ru_6b43".equals(moduleSeries);
        boolean modRatnik = "ru_6b45".equals(targetSeries) || "ru_6b43".equals(targetSeries);
        return selfRatnik && modRatnik;
    }

    public double getEffectiveArmorValue(ItemStack stack) {
        double total = armorValue;
        if (supportsModules) {
            if (PlateCarrierStorage.hasLeftShoulderModule(stack)) {
                total += 0.5;
            }
            if (PlateCarrierStorage.hasRightShoulderModule(stack)) {
                total += 0.5;
            }
            if (PlateCarrierStorage.hasGroinModule(stack)) {
                total += 1.0;
            }
        }
        return total;
    }

    public float getEffectiveSpeedPenalty(ItemStack stack) {
        float total = speedPenalty;
        if (supportsModules) {
            if (PlateCarrierStorage.hasLeftShoulderModule(stack)) {
                total += 0.008f;
            }
            if (PlateCarrierStorage.hasRightShoulderModule(stack)) {
                total += 0.008f;
            }
            if (PlateCarrierStorage.hasGroinModule(stack)) {
                total += 0.015f;
            }
        }
        return total;
    }

    @Override
    public Component getName(ItemStack stack) {
        if (upgradedNameKey != null
                && supportsModules
                && PlateCarrierStorage.hasLeftShoulderModule(stack)
                && PlateCarrierStorage.hasRightShoulderModule(stack)
                && PlateCarrierStorage.hasGroinModule(stack)) {
            return Component.translatable(upgradedNameKey);
        }
        return super.getName(stack);
    }

    public Multimap<Attribute, AttributeModifier> buildWearerAttributes(UUID uuid, ItemStack stack) {
        Multimap<Attribute, AttributeModifier> modifiers = HashMultimap.create();
        // 原版护甲值：可与原版护甲叠加，在近战/僵尸伤害下生效（耐久耗尽后失效；6B45 装齐模块升级至+10）
        boolean intact = !stack.isDamageableItem() || stack.getDamageValue() < stack.getMaxDamage();
        double effectiveArmor = getEffectiveArmorValue(stack);
        if (effectiveArmor > 0.0 && intact) {
            modifiers.put(
                    Attributes.ARMOR,
                    new AttributeModifier(uuid, "tacz_bnb:carrier_armor", effectiveArmor, AttributeModifier.Operation.ADDITION)
            );
        }
        // 移速惩罚随护肩/护裆组件动态增减
        float effectivePenalty = getEffectiveSpeedPenalty(stack);
        if (effectivePenalty > 0.0f) {
            modifiers.put(
                    Attributes.MOVEMENT_SPEED,
                    new AttributeModifier(uuid, "tacz_bnb:carrier_weight", -effectivePenalty, AttributeModifier.Operation.MULTIPLY_TOTAL)
            );
        }
        return modifiers;
    }

    @Override
    public Multimap<Attribute, AttributeModifier> getAttributeModifiers(EquipmentSlot slot, ItemStack stack) {
        if (slot == EquipmentSlot.CHEST) {
            return buildWearerAttributes(VANILLA_CHEST_ATTR_UUID, stack);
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
        ItemStack carrier = player.getItemInHand(hand);
        if (!supportsPlates && !supportsModules && pouchSlots <= 0 && backpackSlots <= 0) {
            if (ArmorSlotHelper.canEquipInVanillaSlot(player, EquipmentSlot.CHEST, carrier)
                    && player.getItemBySlot(EquipmentSlot.CHEST).isEmpty()) {
                if (!level.isClientSide) {
                    player.setItemSlot(EquipmentSlot.CHEST, carrier.copyWithCount(1));
                    if (!player.isCreative()) {
                        carrier.shrink(1);
                    }
                    level.playSound(null, player.getX(), player.getY(), player.getZ(),
                            ModSounds.REFIT_EQUIP.get(), SoundSource.PLAYERS, 0.74f, 0.94f);
                }
                return InteractionResultHolder.sidedSuccess(carrier, level.isClientSide);
            }
            return InteractionResultHolder.pass(carrier);
        }
        if (level.isClientSide) {
            return InteractionResultHolder.sidedSuccess(carrier, true);
        }

        InteractionHand otherHand = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        ItemStack otherStack = player.getItemInHand(otherHand);

        // 方案 B（快装）：另一只手拿着防弹插板时，右键直接装入空插板槽
        if (supportsPlates && otherStack.getItem() instanceof BallisticPlateItem) {
            return tryQuickInsert(level, player, carrier, otherStack);
        }

        // 方案 B（快拆）：蹲下（Shift）+ 右键快速拆出一块插板（先拆后板，再拆前板）；无插板槽的背心 Shift+右键直接穿戴
        if (player.isShiftKeyDown()) {
            if (supportsPlates) {
                return tryQuickRemove(level, player, carrier);
            }
            if (player instanceof ServerPlayer sp && ArmorSlotHelper.tryEquipHeldCarrier(sp, hand)) {
                return InteractionResultHolder.consume(carrier);
            }
            return InteractionResultHolder.pass(carrier);
        }

        // 方案 A（界面）：普通右键打开 2 格前/后插板管理界面
        if (player instanceof ServerPlayer serverPlayer) {
            NetworkHooks.openScreen(
                    serverPlayer,
                    new SimpleMenuProvider(
                            (id, inv, p) -> new PlateCarrierMenu(id, inv, hand),
                            carrier.getHoverName()
                    ),
                    buf -> buf.writeEnum(BaseHeldItemMenu.ContainerTarget.fromHand(hand))
            );
        }
        return InteractionResultHolder.sidedSuccess(carrier, false);
    }

    // 快速装入插板（优先装前板，前板满了再装后板）
    private InteractionResultHolder<ItemStack> tryQuickInsert(Level level, Player player, ItemStack carrier, ItemStack plateSource) {
        ItemStackHandler handler = PlateCarrierStorage.load(carrier);
        int targetSlot = handler.getStackInSlot(PlateCarrierStorage.SLOT_FRONT).isEmpty()
                ? PlateCarrierStorage.SLOT_FRONT
                : (handler.getStackInSlot(PlateCarrierStorage.SLOT_BACK).isEmpty() ? PlateCarrierStorage.SLOT_BACK : -1);

        if (targetSlot == -1) {
            player.displayClientMessage(Component.translatable("message.tacz_bnb.carrier_full").withStyle(ChatFormatting.YELLOW), true);
            return InteractionResultHolder.fail(carrier);
        }

        ItemStack inserted = plateSource.copyWithCount(1);
        handler.setStackInSlot(targetSlot, inserted);
        PlateCarrierStorage.save(carrier, handler);
        plateSource.shrink(1);

        level.playSound(null, player.getX(), player.getY(), player.getZ(), ModSounds.PLATE_PAT_LOCK.get(), SoundSource.PLAYERS, 0.78f, 1.00f);
        String slotKey = targetSlot == PlateCarrierStorage.SLOT_FRONT ? "gui.tacz_bnb.front_plate" : "gui.tacz_bnb.back_plate";
        player.displayClientMessage(
                Component.translatable("message.tacz_bnb.plate_inserted", inserted.getHoverName(), Component.translatable(slotKey))
                        .withStyle(ChatFormatting.GREEN),
                true
        );
        return InteractionResultHolder.consume(carrier);
    }

    // 快速拆下插板并放回玩家背包
    private InteractionResultHolder<ItemStack> tryQuickRemove(Level level, Player player, ItemStack carrier) {
        ItemStackHandler handler = PlateCarrierStorage.load(carrier);
        int targetSlot = !handler.getStackInSlot(PlateCarrierStorage.SLOT_BACK).isEmpty()
                ? PlateCarrierStorage.SLOT_BACK
                : (!handler.getStackInSlot(PlateCarrierStorage.SLOT_FRONT).isEmpty() ? PlateCarrierStorage.SLOT_FRONT : -1);

        if (targetSlot == -1) {
            player.displayClientMessage(Component.translatable("message.tacz_bnb.carrier_empty").withStyle(ChatFormatting.YELLOW), true);
            return InteractionResultHolder.fail(carrier);
        }

        ItemStack removed = handler.getStackInSlot(targetSlot).copy();
        handler.setStackInSlot(targetSlot, ItemStack.EMPTY);
        PlateCarrierStorage.save(carrier, handler);

        if (!player.getInventory().add(removed)) {
            player.drop(removed, false);
        }

        level.playSound(null, player.getX(), player.getY(), player.getZ(), ModSounds.REFIT_REMOVE.get(), SoundSource.PLAYERS, 0.74f, 1.00f);
        String slotKey = targetSlot == PlateCarrierStorage.SLOT_FRONT ? "gui.tacz_bnb.front_plate" : "gui.tacz_bnb.back_plate";
        player.displayClientMessage(
                Component.translatable("message.tacz_bnb.plate_removed", removed.getHoverName(), Component.translatable(slotKey))
                        .withStyle(ChatFormatting.AQUA),
                true
        );
        return InteractionResultHolder.consume(carrier);
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> BastionClientExtensions.applyGeoItemRenderer(consumer));
    }

    public float getEffectiveBlastMitigation(ItemStack stack) {
        float total = blastMitigation;
        if (supportsModules) {
            if (PlateCarrierStorage.hasLeftShoulderModule(stack)) {
                total += 0.06f;
            }
            if (PlateCarrierStorage.hasRightShoulderModule(stack)) {
                total += 0.06f;
            }
            if (PlateCarrierStorage.hasGroinModule(stack)) {
                total += 0.10f;
            }
        }
        return Math.min(0.70f, total);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable(tier.translationKey()).withStyle(tier.color(), ChatFormatting.BOLD));
        if (softArmorMitigation > 0.0f) {
            tooltip.add(Component.translatable(softArmorLabelKey, Math.round(softArmorMitigation * 100))
                    .withStyle(ChatFormatting.AQUA));
            int max = stack.getMaxDamage();
            int frontRem = Math.max(0, max - PlateCarrierStorage.getSideSoftWear(stack, true));
            int backRem = Math.max(0, max - PlateCarrierStorage.getSideSoftWear(stack, false));
            tooltip.add(Component.translatable("tooltip.tacz_bnb.carrier.side_durability",
                    frontRem, max, backRem, max)
                    .withStyle(ChatFormatting.GRAY));
        }
        float effectiveBlast = getEffectiveBlastMitigation(stack);
        if (effectiveBlast > 0.0f) {
            tooltip.add(Component.translatable("tooltip.tacz_bnb.carrier.blast_resistance", Math.round(effectiveBlast * 100))
                    .withStyle(ChatFormatting.DARK_AQUA));
        }
        float effectivePenalty = getEffectiveSpeedPenalty(stack);
        if (effectivePenalty > 0.0f) {
            tooltip.add(Component.translatable("tooltip.tacz_bnb.carrier.speed_penalty", String.format("%.1f", effectivePenalty * 100.0f))
                    .withStyle(ChatFormatting.RED));
        }

        if (supportsPlates) {
            ItemStackHandler handler = PlateCarrierStorage.load(stack);
            tooltip.add(formatPlateLine("tooltip.tacz_bnb.carrier.front_plate", handler.getStackInSlot(PlateCarrierStorage.SLOT_FRONT)));
            tooltip.add(formatPlateLine("tooltip.tacz_bnb.carrier.back_plate", handler.getStackInSlot(PlateCarrierStorage.SLOT_BACK)));
        }
        if (supportsModules) {
            ItemStackHandler mods = PlateCarrierStorage.loadModules(stack);
            tooltip.add(formatModuleLine("tooltip.tacz_bnb.carrier.shoulder_left", mods.getStackInSlot(PlateCarrierStorage.MODULE_SHOULDER_LEFT)));
            tooltip.add(formatModuleLine("tooltip.tacz_bnb.carrier.shoulder_right", mods.getStackInSlot(PlateCarrierStorage.MODULE_SHOULDER_RIGHT)));
            tooltip.add(formatModuleLine("tooltip.tacz_bnb.carrier.groin_module", mods.getStackInSlot(PlateCarrierStorage.MODULE_GROIN)));
        }
        if (pouchSlots > 0) {
            int filledPouches = Integer.bitCount(PlateCarrierStorage.getCarrierPouchFillMask(stack));
            tooltip.add(Component.translatable("tooltip.tacz_bnb.carrier.pouches", filledPouches, pouchSlots)
                    .withStyle(filledPouches > 0 ? ChatFormatting.YELLOW : ChatFormatting.GRAY));
        }
        if (backpackSlots > 0) {
            int filledPack = PlateCarrierStorage.getCarrierBackpackFilledCount(stack);
            tooltip.add(Component.translatable("tooltip.tacz_bnb.carrier.backpack", filledPack, backpackSlots)
                    .withStyle(filledPack > 0 ? ChatFormatting.AQUA : ChatFormatting.GRAY));
        }
        if (!supportsPlates && !supportsModules && pouchSlots <= 0 && backpackSlots <= 0) {
            tooltip.add(Component.translatable("tooltip.tacz_bnb.carrier.soft_only_hint").withStyle(ChatFormatting.DARK_GRAY));
        } else {
            tooltip.add(Component.translatable("tooltip.tacz_bnb.carrier.hint").withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    private static Component formatModuleLine(String key, ItemStack mod) {
        if (mod.isEmpty()) {
            return Component.translatable(key, Component.translatable("tooltip.tacz_bnb.carrier.empty"))
                    .withStyle(ChatFormatting.GRAY);
        }
        return Component.translatable(key, mod.getHoverName()).withStyle(ChatFormatting.AQUA);
    }

    private static Component formatPlateLine(String key, ItemStack plate) {
        if (plate.isEmpty()) {
            return Component.translatable(key, Component.translatable("tooltip.tacz_bnb.carrier.empty"))
                    .withStyle(ChatFormatting.GRAY);
        }
        int remaining = plate.getMaxDamage() - plate.getDamageValue();
        Component value = Component.literal("")
                .append(plate.getHoverName())
                .append(" (" + remaining + "/" + plate.getMaxDamage() + ")");
        return Component.translatable(key, value).withStyle(ChatFormatting.GREEN);
    }
}
