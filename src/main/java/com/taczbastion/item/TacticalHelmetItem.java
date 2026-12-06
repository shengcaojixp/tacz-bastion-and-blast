package com.taczbastion.item;

import com.google.common.collect.HashMultimap;
import com.google.common.collect.Multimap;
import com.taczbastion.client.BastionClientExtensions;
import com.taczbastion.menu.BaseHeldItemMenu;
import com.taczbastion.menu.HelmetMenu;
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
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * 战术头盔物品：可装备在 Curios 的 tactical_helmet 槽位或原版头盔槽位，专门减免 TACZ 爆头伤害并提供可叠加的原版近战/常规护甲值；
 * 支持导轨/NVG/面罩模块的现代头盔可右键打开 3D 头盔改装界面自由装配外挂配件。
 */
public class TacticalHelmetItem extends Item {
    private static final UUID VANILLA_HELMET_ARMOR_UUID = UUID.fromString("a2b9f01e-4d5e-4c72-910b-8c7b888a1001");
    public static final int SLOT_MASK_NVG = 1 << HelmetStorage.SLOT_NVG;
    public static final int SLOT_MASK_LEFT_RAIL = 1 << HelmetStorage.SLOT_LEFT_RAIL;
    public static final int SLOT_MASK_HEADSET = 1 << HelmetStorage.SLOT_HEADSET;
    public static final int SLOT_MASK_TOP_STROBE = 1 << HelmetStorage.SLOT_TOP_STROBE;
    public static final int SLOT_MASK_PATCH = 1 << HelmetStorage.SLOT_PATCH;
    public static final int SLOT_MASK_VISOR = 1 << HelmetStorage.SLOT_VISOR;
    public static final int SLOT_MASK_RIGHT_RAIL = 1 << HelmetStorage.SLOT_RIGHT_RAIL;
    public static final int SLOT_MASK_COUNTERWEIGHT = 1 << HelmetStorage.SLOT_COUNTERWEIGHT;

    public static final int SLOTS_ALL_HIGHCUT = SLOT_MASK_NVG | SLOT_MASK_LEFT_RAIL | SLOT_MASK_RIGHT_RAIL
            | SLOT_MASK_HEADSET | SLOT_MASK_TOP_STROBE | SLOT_MASK_PATCH | SLOT_MASK_COUNTERWEIGHT;
    public static final int SLOTS_FULL_SHELL_NVG = SLOT_MASK_NVG | SLOT_MASK_TOP_STROBE
            | SLOT_MASK_PATCH | SLOT_MASK_COUNTERWEIGHT;
    public static final int SLOTS_6B47 = SLOT_MASK_NVG | SLOT_MASK_LEFT_RAIL | SLOT_MASK_TOP_STROBE
            | SLOT_MASK_PATCH | SLOT_MASK_COUNTERWEIGHT;
    public static final int SLOTS_QGF11 = SLOT_MASK_NVG | SLOT_MASK_LEFT_RAIL | SLOT_MASK_RIGHT_RAIL
            | SLOT_MASK_TOP_STROBE | SLOT_MASK_PATCH | SLOT_MASK_COUNTERWEIGHT;
    public static final int SLOTS_HIGHCUT_BUILTIN_COMMS = SLOT_MASK_NVG | SLOT_MASK_LEFT_RAIL
            | SLOT_MASK_RIGHT_RAIL | SLOT_MASK_TOP_STROBE | SLOT_MASK_PATCH | SLOT_MASK_COUNTERWEIGHT;

    private final String modelKey;
    private final float headshotDamageReduction; // 爆头基础伤害减免比例（0..1）
    private final float headshotMultiplierCap;   // 爆头倍率上限（把原本 2.0 倍等高爆头倍率压低）
    private final double armorValue;             // 原版护甲值（可与原版盔甲叠加）
    private final boolean supportsRailModules;   // 是否支持 NVG / 导轨灯 / 耳机 / 频闪 / 魔术贴章模块
    private final boolean supportsVisor;         // 是否支持重型防弹面罩 / 附加额甲
    private final float blastMitigation;         // 防破片/爆炸冲击波减伤比例
    private final boolean hasBuiltInComms;       // 是否自带内置降噪通信耳麦（如 CVC DH-132 / Altyn）
    private final boolean hasBuiltInVisor;       // 是否自带可翻折内置防暴/防弹面罩（如 ZSh-1-2M / K6-3 / WJ-03）
    private final int allowedSlotMask;           // 分槽位挂载权限位掩码（HelmetStorage.SLOT_*）
    private final boolean standaloneGasMask;     // 是否为独立头戴式防毒面具（直戴头盔槽、无需头盔本体）

    public TacticalHelmetItem(float headshotDamageReduction, float headshotMultiplierCap, int maxDurability, double armorValue) {
        this("ops_core_fast_mt", headshotDamageReduction, headshotMultiplierCap, maxDurability, armorValue, true, true, 0.14f, false);
    }

    public TacticalHelmetItem(
            String modelKey,
            float headshotDamageReduction,
            float headshotMultiplierCap,
            int maxDurability,
            double armorValue,
            boolean supportsRailModules,
            boolean supportsVisor
    ) {
        this(modelKey, headshotDamageReduction, headshotMultiplierCap, maxDurability, armorValue,
                supportsRailModules, supportsVisor, 0.10f, false);
    }

    public TacticalHelmetItem(
            String modelKey,
            float headshotDamageReduction,
            float headshotMultiplierCap,
            int maxDurability,
            double armorValue,
            boolean supportsRailModules,
            boolean supportsVisor,
            float blastMitigation,
            boolean hasBuiltInComms
    ) {
        this(modelKey, headshotDamageReduction, headshotMultiplierCap, maxDurability, armorValue,
                supportsRailModules, supportsVisor, blastMitigation, hasBuiltInComms, false);
    }

    public TacticalHelmetItem(
            String modelKey,
            float headshotDamageReduction,
            float headshotMultiplierCap,
            int maxDurability,
            double armorValue,
            boolean supportsRailModules,
            boolean supportsVisor,
            float blastMitigation,
            boolean hasBuiltInComms,
            boolean hasBuiltInVisor
    ) {
        this(modelKey, headshotDamageReduction, headshotMultiplierCap, maxDurability, armorValue,
                supportsRailModules, supportsVisor, blastMitigation, hasBuiltInComms, hasBuiltInVisor,
                defaultSlotMask(supportsRailModules, supportsVisor, hasBuiltInComms, hasBuiltInVisor));
    }

    public TacticalHelmetItem(
            String modelKey,
            float headshotDamageReduction,
            float headshotMultiplierCap,
            int maxDurability,
            double armorValue,
            boolean supportsRailModules,
            boolean supportsVisor,
            float blastMitigation,
            boolean hasBuiltInComms,
            boolean hasBuiltInVisor,
            int allowedSlotMask
    ) {
        this(modelKey, headshotDamageReduction, headshotMultiplierCap, maxDurability, armorValue,
                supportsRailModules, supportsVisor, blastMitigation, hasBuiltInComms, hasBuiltInVisor,
                allowedSlotMask, false);
    }

    public TacticalHelmetItem(
            String modelKey,
            float headshotDamageReduction,
            float headshotMultiplierCap,
            int maxDurability,
            double armorValue,
            boolean supportsRailModules,
            boolean supportsVisor,
            float blastMitigation,
            boolean hasBuiltInComms,
            boolean hasBuiltInVisor,
            int allowedSlotMask,
            boolean standaloneGasMask
    ) {
        super(new Properties().stacksTo(1).durability(maxDurability));
        this.modelKey = modelKey;
        this.headshotDamageReduction = headshotDamageReduction;
        this.headshotMultiplierCap = headshotMultiplierCap;
        this.armorValue = armorValue;
        this.supportsRailModules = supportsRailModules;
        this.supportsVisor = supportsVisor;
        this.blastMitigation = blastMitigation;
        this.hasBuiltInComms = hasBuiltInComms;
        this.hasBuiltInVisor = hasBuiltInVisor;
        this.allowedSlotMask = allowedSlotMask;
        this.standaloneGasMask = standaloneGasMask;
    }

    public static TacticalHelmetItem standaloneGasMask(
            String modelKey,
            float headshotDamageReduction,
            float headshotMultiplierCap,
            int maxDurability,
            double armorValue,
            float blastMitigation
    ) {
        return new TacticalHelmetItem(
                modelKey, headshotDamageReduction, headshotMultiplierCap, maxDurability, armorValue,
                false, false, blastMitigation, false, true, 0, true
        );
    }

    public boolean isStandaloneGasMask() {
        return standaloneGasMask;
    }

    private static int defaultSlotMask(boolean supportsRailModules, boolean supportsVisor,
                                       boolean hasBuiltInComms, boolean hasBuiltInVisor) {
        int mask = 0;
        if (supportsRailModules) {
            mask |= hasBuiltInComms ? SLOTS_HIGHCUT_BUILTIN_COMMS : SLOTS_ALL_HIGHCUT;
        }
        if (supportsVisor && !hasBuiltInVisor) {
            mask |= SLOT_MASK_VISOR;
        }
        return mask;
    }

    public boolean supportsSlot(int slot) {
        return slot >= 0 && slot < HelmetStorage.TOTAL_SLOTS && (allowedSlotMask & (1 << slot)) != 0;
    }

    public float getBlastMitigation() {
        return blastMitigation;
    }

    public boolean hasBuiltInComms() {
        return hasBuiltInComms;
    }

    public boolean hasBuiltInVisor() {
        return hasBuiltInVisor;
    }

    public String getModelKey() {
        return modelKey;
    }

    public boolean supportsRailModules() {
        return supportsRailModules;
    }

    public boolean supportsVisor() {
        return supportsVisor;
    }

    public float getHeadshotDamageReduction() {
        return headshotDamageReduction;
    }

    public record AcousticProfile(
            float tacticalScale,
            float visorDownMultiplier,
            float pitchScale,
            float blastScale,
            float gunNearScale,
            float gunFarScale,
            boolean allowsBuiltInAmplify,
            @Nullable String penaltyTooltipKey
    ) {
        public static final AcousticProfile OPEN = new AcousticProfile(
                1.0F, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F, true, null
        );

        public boolean isMuffled() {
            return tacticalScale < 0.99F;
        }
    }

    public record HardShellProfile(
            float rifleFactor,
            float sniperFactor,
            float armorIgnoreResistance,
            float wearFactor,
            float ricochetChance
    ) {
    }

    public AcousticProfile getAcousticProfile() {
        return switch (modelKey) {
            case "helmet_maska_1sh" -> new AcousticProfile(
                    0.40F, 0.80F, 0.86F, 0.58F, 0.62F, 0.72F, false,
                    "tooltip.tacz_bnb.helmet.audio_muffle.severe"
            );
            case "helmet_vulkan5" -> new AcousticProfile(
                    0.42F, 0.82F, 0.86F, 0.56F, 0.62F, 0.72F, false,
                    "tooltip.tacz_bnb.helmet.audio_muffle.severe"
            );
            case "helmet_k6_3" -> new AcousticProfile(
                    0.45F, 0.82F, 0.88F, 0.60F, 0.65F, 0.75F, false,
                    "tooltip.tacz_bnb.helmet.audio_muffle.severe"
            );
            case "helmet_altyn" -> new AcousticProfile(
                    0.52F, 0.82F, 0.90F, 0.42F, 0.54F, 0.78F, false,
                    "tooltip.tacz_bnb.helmet.audio_muffle.heavy"
            );
            case "helmet_ryst" -> new AcousticProfile(
                    0.58F, 0.84F, 0.91F, 0.40F, 0.52F, 0.80F, false,
                    "tooltip.tacz_bnb.helmet.audio_muffle.heavy"
            );
            case "helmet_zsh1_2m", "helmet_pap_heavy_assault", "helmet_wj03_riot" -> new AcousticProfile(
                    0.72F, 0.88F, 0.94F, 0.76F, 0.80F, 0.86F, false,
                    "tooltip.tacz_bnb.helmet.audio_muffle.moderate"
            );
            case "helmet_ssh68" -> new AcousticProfile(
                    0.82F, 1.0F, 0.96F, 0.85F, 0.88F, 0.92F, false,
                    "tooltip.tacz_bnb.helmet.audio_muffle.moderate"
            );
            default -> AcousticProfile.OPEN;
        };
    }

    @Nullable
    public HardShellProfile getHardShellProfile() {
        return switch (modelKey) {
            case "helmet_vulkan5" -> new HardShellProfile(0.92F, 0.58F, 0.55F, 0.65F, 0.30F);
            case "helmet_ryst" -> new HardShellProfile(0.88F, 0.52F, 0.50F, 0.68F, 0.28F);
            case "helmet_maska_1sh" -> new HardShellProfile(0.86F, 0.50F, 0.50F, 0.66F, 0.32F);
            case "helmet_altyn" -> new HardShellProfile(0.84F, 0.48F, 0.45F, 0.70F, 0.26F);
            case "helmet_k6_3" -> new HardShellProfile(0.80F, 0.44F, 0.42F, 0.74F, 0.24F);
            case "helmet_cn_nextgen_heavy" -> new HardShellProfile(0.85F, 0.50F, 0.48F, 0.70F, 0.24F);
            case "helmet_pap_heavy_assault" -> new HardShellProfile(0.78F, 0.42F, 0.40F, 0.75F, 0.18F);
            case "helmet_zsh1_2m" -> new HardShellProfile(0.64F, 0.32F, 0.25F, 0.84F, 0.14F);
            default -> null;
        };
    }

    public float getEffectiveHeadshotDamageReduction(ItemStack stack) {
        float total = headshotDamageReduction;
        if (supportsVisor && (!HelmetStorage.hasVisor(stack) || HelmetStorage.isVisorDown(stack))) {
            ItemStack visor = HelmetStorage.getModule(stack, HelmetStorage.SLOT_VISOR);
            if (visor.getItem() instanceof HelmetModuleItem mod) {
                total = Math.min(0.85f, total + mod.getBonusHeadshotReduction());
            }
        }
        return total;
    }

    public double getEffectiveArmorValue(ItemStack stack) {
        double total = armorValue;
        if (supportsVisor) {
            ItemStack visor = HelmetStorage.getModule(stack, HelmetStorage.SLOT_VISOR);
            if (visor.getItem() instanceof HelmetModuleItem mod) {
                total += mod.getBonusArmor();
            }
        }
        return total;
    }

    public float getHeadshotMultiplierCap() {
        return headshotMultiplierCap;
    }

    public Multimap<Attribute, AttributeModifier> buildWearerAttributes(UUID uuid, ItemStack stack) {
        Multimap<Attribute, AttributeModifier> modifiers = HashMultimap.create();
        boolean intact = !stack.isDamageableItem() || stack.getDamageValue() < stack.getMaxDamage();
        double effectiveArmor = getEffectiveArmorValue(stack);
        if (effectiveArmor > 0.0 && intact) {
            modifiers.put(
                    Attributes.ARMOR,
                    new AttributeModifier(uuid, "tacz_bnb:helmet_armor", effectiveArmor, AttributeModifier.Operation.ADDITION)
            );
        }
        return modifiers;
    }

    @Override
    public Multimap<Attribute, AttributeModifier> getAttributeModifiers(EquipmentSlot slot, ItemStack stack) {
        if (slot == EquipmentSlot.HEAD) {
            return buildWearerAttributes(VANILLA_HELMET_ARMOR_UUID, stack);
        }
        return super.getAttributeModifiers(slot, stack);
    }

    @Override
    public @Nullable EquipmentSlot getEquipmentSlot(ItemStack stack) {
        return EquipmentSlot.HEAD;
    }

    @Override
    public boolean canEquip(ItemStack stack, EquipmentSlot armorType, Entity entity) {
        return entity instanceof LivingEntity living
                ? ArmorSlotHelper.canEquipInVanillaSlot(living, armorType, stack)
                : armorType == EquipmentSlot.HEAD;
    }

    public int getSupportedSlotCount() {
        int count = 0;
        for (int i = 0; i < HelmetStorage.TOTAL_SLOTS; i++) {
            if (supportsSlot(i)) {
                count++;
            }
        }
        return count;
    }

    public boolean supportsRefit() {
        return getSupportedSlotCount() > 0;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (player.isShiftKeyDown() && supportsRefit()) {
            if (level.isClientSide) {
                return InteractionResultHolder.sidedSuccess(held, true);
            }
            if (player instanceof ServerPlayer serverPlayer && ArmorSlotHelper.tryEquipHeldHelmet(serverPlayer, hand)) {
                return InteractionResultHolder.consume(player.getItemInHand(hand));
            }
            return InteractionResultHolder.fail(held);
        }
        if (!supportsRefit()) {
            if (ArmorSlotHelper.canEquipInVanillaSlot(player, EquipmentSlot.HEAD, held)) {
                ItemStack currentHead = player.getItemBySlot(EquipmentSlot.HEAD);
                if (currentHead.isEmpty()) {
                    if (!level.isClientSide) {
                        player.setItemSlot(EquipmentSlot.HEAD, held.copyWithCount(1));
                        if (!player.isCreative()) {
                            held.shrink(1);
                        }
                        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                                ModSounds.REFIT_EQUIP.get(), SoundSource.PLAYERS, 0.74f, 1.04f);
                    }
                    return InteractionResultHolder.sidedSuccess(held, level.isClientSide);
                }
            }
            return super.use(level, player, hand);
        }

        if (level.isClientSide) {
            return InteractionResultHolder.sidedSuccess(held, true);
        }

        if (player instanceof ServerPlayer serverPlayer) {
            NetworkHooks.openScreen(
                    serverPlayer,
                    new SimpleMenuProvider(
                            (id, inv, p) -> new HelmetMenu(id, inv, hand),
                            held.getHoverName()
                    ),
                    buf -> buf.writeEnum(BaseHeldItemMenu.ContainerTarget.fromHand(hand))
            );
        }
        return InteractionResultHolder.consume(held);
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> BastionClientExtensions.applyGeoItemRenderer(consumer));
    }

    public HelmetModuleSpec.GearTier getGearTier() {
        if (standaloneGasMask) {
            return HelmetModuleSpec.GearTier.TIER_2;
        }
        if (headshotDamageReduction >= 0.41f) {
            return HelmetModuleSpec.GearTier.TIER_4;
        }
        if (headshotDamageReduction >= 0.34f) {
            return HelmetModuleSpec.GearTier.TIER_3;
        }
        if (headshotDamageReduction >= 0.25f) {
            return HelmetModuleSpec.GearTier.TIER_2;
        }
        return HelmetModuleSpec.GearTier.TIER_1;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        HelmetModuleSpec.GearTier tier = getGearTier();
        tooltip.add(Component.translatable(tier.translationKey()).withStyle(tier.color(), ChatFormatting.BOLD));
        float effectiveRed = getEffectiveHeadshotDamageReduction(stack);
        tooltip.add(Component.translatable(
                "tooltip.tacz_bnb.helmet.protection",
                Math.round(effectiveRed * 100),
                String.format("%.2f", headshotMultiplierCap)
        ).withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("tooltip.tacz_bnb.helmet.blast_resistance", Math.round(blastMitigation * 100))
                .withStyle(ChatFormatting.DARK_AQUA));
        HardShellProfile hardShell = getHardShellProfile();
        if (hardShell != null) {
            tooltip.add(Component.translatable(
                    "tooltip.tacz_bnb.helmet.hard_shell",
                    Math.round(hardShell.ricochetChance() * 100.0F)
            ).withStyle(ChatFormatting.GOLD));
        }
        AcousticProfile acoustic = getAcousticProfile();
        if (acoustic.penaltyTooltipKey() != null) {
            tooltip.add(Component.translatable(acoustic.penaltyTooltipKey())
                    .withStyle(ChatFormatting.RED));
        }
        if (hasBuiltInComms && acoustic.allowsBuiltInAmplify()) {
            tooltip.add(Component.translatable("tooltip.tacz_bnb.helmet.builtin_comms")
                    .withStyle(ChatFormatting.GREEN));
        }
        if (standaloneGasMask) {
            tooltip.add(Component.translatable("tooltip.tacz_bnb.helmet.standalone_gasmask")
                    .withStyle(ChatFormatting.GREEN));
        } else if (hasBuiltInVisor) {
            tooltip.add(Component.translatable("tooltip.tacz_bnb.helmet.builtin_visor")
                    .withStyle(ChatFormatting.GREEN));
        }
        if (supportsRefit()) {
            tooltip.add(Component.translatable("tooltip.tacz_bnb.helmet.modular_hint")
                    .withStyle(ChatFormatting.GRAY));
        }
    }

    @Override
    public boolean isValidRepairItem(ItemStack toRepair, ItemStack repair) {
        if (standaloneGasMask) {
            return repair.is(net.minecraft.world.item.Items.LEATHER);
        }
        return switch (getGearTier()) {
            case TIER_1, TIER_2 -> repair.is(net.minecraft.world.item.Items.IRON_INGOT);
            case TIER_3, TIER_4 -> repair.is(net.minecraft.world.item.Items.DIAMOND);
        };
    }
}
