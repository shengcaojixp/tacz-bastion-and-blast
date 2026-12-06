package com.taczbastion.loot;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.taczbastion.BastionConfig;
import com.taczbastion.blast.BlastItems;
import com.taczbastion.blast.GrenadeItem;
import com.taczbastion.blast.OrdnanceItem;
import com.taczbastion.item.BallisticPlateItem;
import com.taczbastion.item.ChestRigItem;
import com.taczbastion.item.HelmetModuleItem;
import com.taczbastion.item.HelmetModuleSpec;
import com.taczbastion.item.ModularArmorPieceItem;
import com.taczbastion.item.PlateCarrierItem;
import com.taczbastion.item.TacticalHelmetItem;
import com.taczbastion.registry.ModItems;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraftforge.common.loot.IGlobalLootModifier;
import net.minecraftforge.common.loot.LootModifier;
import net.minecraftforge.registries.RegistryObject;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 原版遗迹/据点奖励箱战利品注入器（零冲突 Forge GlobalLootModifier）：
 * 依据结构危级分层注入 T1~T4 战术头盔、防弹衣、插板、外挂配件、投掷物与爆破工兵装备，
 * 全部由 BastionConfig.LOOT_INJECTION_ENABLED 与 LOOT_INJECTION_CHANCE_SCALE 控制。
 */
public class TacticalLootModifier extends LootModifier {
    public static final Codec<TacticalLootModifier> CODEC = RecordCodecBuilder.create(inst ->
            codecStart(inst)
                    .and(inst.group(
                            ResourceLocation.CODEC.listOf().fieldOf("target_tables").forGetter(m -> m.targetTables),
                            Codec.INT.fieldOf("min_tier").forGetter(m -> m.minTier),
                            Codec.INT.fieldOf("max_tier").forGetter(m -> m.maxTier),
                            Codec.FLOAT.fieldOf("base_chance").forGetter(m -> m.baseChance),
                            Codec.INT.fieldOf("rolls").forGetter(m -> m.rolls),
                            Codec.STRING.optionalFieldOf("pool_mode", "mixed").forGetter(m -> m.poolMode)
                    ))
                    .apply(inst, TacticalLootModifier::new)
    );

    private record LootEntry(Item item, int minStack, int maxStack, int weight) {
        ItemStack createStack(RandomSource random) {
            int maxAllowed = Math.max(1, new ItemStack(item).getMaxStackSize());
            int lo = Math.min(minStack, maxAllowed);
            int hi = Math.min(maxStack, maxAllowed);
            int count = (hi > lo) ? (lo + random.nextInt(hi - lo + 1)) : lo;
            return new ItemStack(item, count);
        }
    }

    private record PoolSnapshot(List<LootEntry> entries, int totalWeight) {
    }

    private final List<ResourceLocation> targetTables;
    private final Set<ResourceLocation> targetTableSet;
    private final int minTier;
    private final int maxTier;
    private final float baseChance;
    private final int rolls;
    private final String poolMode;

    private volatile PoolSnapshot cachedSnapshot;

    public TacticalLootModifier(
            LootItemCondition[] conditionsIn,
            List<ResourceLocation> targetTables,
            int minTier,
            int maxTier,
            float baseChance,
            int rolls,
            String poolMode
    ) {
        super(conditionsIn);
        this.targetTables = List.copyOf(targetTables);
        this.targetTableSet = new HashSet<>(targetTables);
        this.minTier = Mth.clamp(minTier, 1, 4);
        this.maxTier = Mth.clamp(Math.max(this.minTier, maxTier), 1, 4);
        this.baseChance = Mth.clamp(baseChance, 0.0F, 1.0F);
        this.rolls = Math.max(1, rolls);
        this.poolMode = poolMode == null ? "mixed" : poolMode.toLowerCase(Locale.ROOT);
    }

    @Override
    public Codec<? extends IGlobalLootModifier> codec() {
        return CODEC;
    }

    @Override
    protected @NotNull ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> generatedLoot, LootContext context) {
        if (!BastionConfig.isLootInjectionEnabled()) {
            return generatedLoot;
        }
        if (!targetTableSet.contains(context.getQueriedLootTableId())) {
            return generatedLoot;
        }
        float effectiveChance = Mth.clamp(baseChance * BastionConfig.getLootInjectionChanceScale(), 0.0F, 1.0F);
        if (effectiveChance <= 0.001F) {
            return generatedLoot;
        }

        PoolSnapshot snapshot = ensurePoolBuilt();
        if (snapshot.entries().isEmpty() || snapshot.totalWeight() <= 0) {
            return generatedLoot;
        }

        RandomSource random = context.getRandom();
        for (int i = 0; i < rolls; i++) {
            if (random.nextFloat() < effectiveChance) {
                LootEntry picked = pickWeighted(random, snapshot);
                if (picked != null) {
                    generatedLoot.add(picked.createStack(random));
                }
            }
        }
        return generatedLoot;
    }

    private static LootEntry pickWeighted(RandomSource random, PoolSnapshot snapshot) {
        int roll = random.nextInt(snapshot.totalWeight());
        int acc = 0;
        for (LootEntry entry : snapshot.entries()) {
            acc += entry.weight();
            if (roll < acc) {
                return entry;
            }
        }
        return snapshot.entries().get(snapshot.entries().size() - 1);
    }

    private PoolSnapshot ensurePoolBuilt() {
        PoolSnapshot snapshot = this.cachedSnapshot;
        if (snapshot != null) {
            return snapshot;
        }
        List<LootEntry> entries = new ArrayList<>();
        int totalWeight = 0;

        for (RegistryObject<Item> reg : ModItems.ITEMS.getEntries()) {
            if (!reg.isPresent()) {
                continue;
            }
            Item item = reg.get();
            LootEntry entry = classifyModItem(item);
            if (entry != null && entry.weight() > 0) {
                entries.add(entry);
                totalWeight += entry.weight();
            }
        }

        for (RegistryObject<Item> reg : BlastItems.ITEMS.getEntries()) {
            if (!reg.isPresent()) {
                continue;
            }
            Item item = reg.get();
            LootEntry entry = classifyBlastItem(item);
            if (entry != null && entry.weight() > 0) {
                entries.add(entry);
                totalWeight += entry.weight();
            }
        }

        PoolSnapshot built = new PoolSnapshot(List.copyOf(entries), totalWeight);
        this.cachedSnapshot = built;
        return built;
    }

    private int scaleWeight(String group, int base) {
        float mul = switch (poolMode) {
            case "starter" -> switch (group) {
                case "helmet", "vest", "plate" -> 1.40F;
                case "tool" -> 1.35F;
                case "ordnance" -> 0.50F;
                default -> 1.00F;
            };
            case "military" -> switch (group) {
                case "plate", "vest", "grenade" -> 1.30F;
                default -> 1.00F;
            };
            case "outpost" -> switch (group) {
                case "grenade" -> 1.60F;
                case "ordnance" -> 1.40F;
                case "rig" -> 1.30F;
                default -> 1.00F;
            };
            case "tactical" -> switch (group) {
                case "helmet_mod" -> 1.50F;
                case "plate" -> 1.30F;
                case "vest", "grenade" -> 1.20F;
                default -> 1.00F;
            };
            case "endgame" -> switch (group) {
                case "armor_mod" -> 1.80F;
                case "helmet_mod" -> 1.60F;
                case "vest" -> 1.40F;
                case "plate", "ordnance" -> 1.30F;
                default -> 1.00F;
            };
            default -> 1.00F;
        };
        return Math.max(1, Math.round(base * mul));
    }

    private boolean inTier(int tier) {
        return tier >= minTier && tier <= maxTier;
    }

    private LootEntry classifyModItem(Item item) {
        if (item instanceof TacticalHelmetItem th) {
            int tier = th.getGearTier().ordinal() + 1;
            return inTier(tier) ? new LootEntry(item, 1, 1, scaleWeight("helmet", 4)) : null;
        }
        if (item instanceof PlateCarrierItem pc) {
            int tier = switch (pc.getTier()) {
                case TIER_1 -> 1;
                case TIER_2 -> 2;
                case TIER_3_LIGHT, TIER_3_BALANCED -> 3;
                case TIER_4 -> 4;
            };
            return inTier(tier) ? new LootEntry(item, 1, 1, scaleWeight("vest", 4)) : null;
        }
        if (item instanceof ChestRigItem rig) {
            int tier = rig.getSpec().tier().ordinal() + 1;
            return inTier(tier) ? new LootEntry(item, 1, 1, scaleWeight("rig", 4)) : null;
        }
        if (item instanceof BallisticPlateItem plate) {
            int tier = plate.getGearTier().ordinal() + 1;
            return inTier(tier) ? new LootEntry(item, 1, 1, scaleWeight("plate", 7)) : null;
        }
        if (item instanceof HelmetModuleItem hm) {
            HelmetModuleSpec spec = HelmetModuleSpec.of(hm.getModelKey());
            int tier = spec != null ? (spec.tier().ordinal() + 1) : 2;
            return inTier(tier) ? new LootEntry(item, 1, 1, scaleWeight("helmet_mod", 3)) : null;
        }
        if (item instanceof ModularArmorPieceItem mod) {
            int tier = mod.getGearTier().ordinal() + 1;
            return inTier(tier) ? new LootEntry(item, 1, 1, scaleWeight("armor_mod", 2)) : null;
        }
        return null;
    }

    private LootEntry classifyBlastItem(Item item) {
        if (item instanceof GrenadeItem gi) {
            int tier = gi.getSpec().tier().ordinal() + 1;
            if (!inTier(tier)) {
                return null;
            }
            int maxStack = tier >= 4 ? 2 : 4;
            return new LootEntry(item, 2, maxStack, scaleWeight("grenade", 6));
        }
        if (item instanceof OrdnanceItem oi) {
            int tier = oi.getSpec().tier().ordinal() + 1;
            if (!inTier(tier)) {
                return null;
            }
            int maxStack = tier >= 4 ? 1 : 2;
            return new LootEntry(item, 1, maxStack, scaleWeight("ordnance", 3));
        }
        if (item == BlastItems.TOOL_DEFUSE_PLIERS.get()
                || item == BlastItems.TOOL_TRIPWIRE_KIT.get()
                || item == BlastItems.TOOL_ETOOL_US_M1967.get()
                || item == BlastItems.TOOL_ETOOL_RU_MPL50.get()
                || item == BlastItems.TOOL_ETOOL_CN_WJQ308.get()) {
            return inTier(1) ? new LootEntry(item, 1, 1, scaleWeight("tool", 4)) : null;
        }
        if (item == BlastItems.TOOL_DETONATOR_M57.get() || item == BlastItems.TOOL_DETONATOR_RU_PM4.get()) {
            return inTier(2) ? new LootEntry(item, 1, 1, scaleWeight("tool", 3)) : null;
        }
        return null;
    }
}
