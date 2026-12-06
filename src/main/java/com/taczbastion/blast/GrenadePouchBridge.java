package com.taczbastion.blast;

import com.taczbastion.item.ChestRigItem;
import com.taczbastion.item.PlateCarrierItem;
import com.taczbastion.item.PlateCarrierStorage;
import com.taczbastion.util.ArmorSlotHelper;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.ItemStackHandler;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 投掷物三级携行抽取桥接：
 * - Tier 1 ({@link SourceType#CHEST_RIG_UTILITY}, 280ms): 已穿戴战术弹挂的后排副包/臀包格（slot >= magSlots）；
 * - Tier 2 ({@link SourceType#CARRIER_POUCH}, 360ms): 已穿戴防弹衣前胸携行袋（TAG_CARRIER_POUCH）；
 * - Tier 3 ({@link SourceType#INVENTORY}, 550ms): 玩家快捷栏/背包 + 防弹衣突击背包（TAG_CARRIER_BACKPACK）。
 */
public final class GrenadePouchBridge {
    public enum SourceType {
        CHEST_RIG_UTILITY(280),
        CARRIER_POUCH(360),
        INVENTORY(550);

        private final int drawMs;

        SourceType(int drawMs) {
            this.drawMs = drawMs;
        }

        public int drawMs() {
            return drawMs;
        }

        public boolean isFastPouch() {
            return this == CHEST_RIG_UTILITY || this == CARRIER_POUCH;
        }
    }

    public record GrenadeSummary(
            String grenadeId,
            ItemStack sample,
            int pouchCount,
            int bagCount,
            SourceType bestSource
    ) {
        public int totalCount() {
            return pouchCount + bagCount;
        }

        public int drawMs() {
            return bestSource.drawMs();
        }

        @Nullable
        public GrenadeSpec spec() {
            return GrenadeSpec.of(grenadeId);
        }
    }

    private static final class Accumulator {
        final String grenadeId;
        final ItemStack sample;
        int pouchCount;
        int bagCount;
        SourceType bestSource;

        Accumulator(String grenadeId, ItemStack sample, SourceType initialSource) {
            this.grenadeId = grenadeId;
            this.sample = sample.copyWithCount(1);
            this.bestSource = initialSource;
        }

        void add(int count, SourceType source) {
            if (source.isFastPouch()) {
                this.pouchCount += count;
            } else {
                this.bagCount += count;
            }
            if (source.ordinal() < this.bestSource.ordinal()) {
                this.bestSource = source;
            }
        }

        GrenadeSummary build() {
            return new GrenadeSummary(grenadeId, sample, pouchCount, bagCount, bestSource);
        }
    }

    private GrenadePouchBridge() {
    }

    /**
     * 按三级优先级汇总玩家身上全部可用投掷物，供长按 X 轮盘与快捷投掷查询。
     */
    public static List<GrenadeSummary> collectSummaries(@Nullable Player player) {
        if (player == null) {
            return List.of();
        }
        Map<String, Accumulator> map = new LinkedHashMap<>();

        // Tier 1: 已穿戴弹挂副包（slot >= spec.magSlots()）
        ItemStack rigStack = ArmorSlotHelper.getEquippedChestRig(player);
        if (rigStack.getItem() instanceof ChestRigItem rig) {
            int magSlots = Math.max(0, rig.getSpec().magSlots());
            int totalSlots = rig.getPouchSlots();
            if (totalSlots > magSlots) {
                ItemStackHandler handler = ChestRigItem.loadPouch(rigStack);
                int limit = Math.min(totalSlots, handler.getSlots());
                for (int s = magSlots; s < limit; s++) {
                    recordStack(map, handler.getStackInSlot(s), SourceType.CHEST_RIG_UTILITY);
                }
            }
        }

        // Tier 2: 已穿戴防弹衣前胸携行袋
        ItemStack carrierStack = ArmorSlotHelper.getEquippedCarrier(player);
        if (carrierStack.getItem() instanceof PlateCarrierItem pc && pc.getPouchSlots() > 0) {
            ItemStackHandler handler = PlateCarrierStorage.loadPouch(
                    carrierStack, PlateCarrierStorage.TAG_CARRIER_POUCH, pc.getPouchSlots());
            int limit = Math.min(pc.getPouchSlots(), handler.getSlots());
            for (int s = 0; s < limit; s++) {
                recordStack(map, handler.getStackInSlot(s), SourceType.CARRIER_POUCH);
            }
        }

        // Tier 3a: 玩家快捷栏 + 背包 + 副手
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.items.size(); i++) {
            recordStack(map, inv.items.get(i), SourceType.INVENTORY);
        }
        for (int i = 0; i < inv.offhand.size(); i++) {
            recordStack(map, inv.offhand.get(i), SourceType.INVENTORY);
        }

        // Tier 3b: 防弹衣背部突击背包
        if (carrierStack.getItem() instanceof PlateCarrierItem pc && pc.getBackpackSlots() > 0) {
            ItemStackHandler handler = PlateCarrierStorage.loadPouch(
                    carrierStack, PlateCarrierStorage.TAG_CARRIER_BACKPACK, pc.getBackpackSlots());
            int limit = Math.min(pc.getBackpackSlots(), handler.getSlots());
            for (int s = 0; s < limit; s++) {
                recordStack(map, handler.getStackInSlot(s), SourceType.INVENTORY);
            }
        }

        if (map.isEmpty()) {
            return List.of();
        }
        List<GrenadeSummary> result = new ArrayList<>(map.size());
        for (Accumulator acc : map.values()) {
            result.add(acc.build());
        }
        return result;
    }

    /**
     * 优先查找玩家上次选定的投掷物；若耗尽或未指定，则回退至最高优先级槽位中的第一款投掷物。
     */
    @Nullable
    public static GrenadeSummary findPreferred(@Nullable Player player, @Nullable String preferredId) {
        List<GrenadeSummary> summaries = collectSummaries(player);
        if (summaries.isEmpty()) {
            return null;
        }
        if (preferredId != null && !preferredId.isEmpty()) {
            for (GrenadeSummary summary : summaries) {
                if (summary.grenadeId().equals(preferredId)) {
                    return summary;
                }
            }
        }
        return summaries.get(0);
    }

    public static boolean hasGrenade(@Nullable Player player, @Nullable String grenadeId) {
        if (player == null || grenadeId == null || grenadeId.isEmpty()) {
            return false;
        }
        for (GrenadeSummary summary : collectSummaries(player)) {
            if (summary.grenadeId().equals(grenadeId) && summary.totalCount() > 0) {
                return true;
            }
        }
        return false;
    }

    public static int resolveDrawMs(@Nullable Player player, @Nullable String grenadeId) {
        GrenadeSummary summary = findPreferred(player, grenadeId);
        return summary != null ? summary.bestSource().drawMs() : SourceType.INVENTORY.drawMs();
    }

    /**
     * 按三级优先级消耗 1 枚指定投掷物，并即时持久化弹挂/防弹衣 NBT 触发客户端鼓包同步。
     * 创造模式下仅校验玩家持有该投掷物，不扣减数量。
     */
    public static boolean consumeOne(@Nullable Player player, @Nullable String grenadeId, @Nullable SourceType preferredSource) {
        return consumeOne(player, grenadeId, preferredSource, false);
    }

    /**
     * 消耗 1 枚指定投掷物；当 {@code preferMainHand} 为 true（手持直接投掷）时优先扣减主手堆叠。
     */
    public static boolean consumeOne(
            @Nullable Player player,
            @Nullable String grenadeId,
            @Nullable SourceType preferredSource,
            boolean preferMainHand
    ) {
        if (player == null || grenadeId == null || grenadeId.isEmpty()) {
            return false;
        }
        if (player.isCreative()) {
            return hasGrenade(player, grenadeId);
        }

        if (preferMainHand) {
            ItemStack main = player.getMainHandItem();
            if (matchesGrenade(main, grenadeId)) {
                main.shrink(1);
                player.getInventory().setChanged();
                return true;
            }
        }

        SourceType[] order = buildPriorityOrder(preferredSource);
        for (SourceType source : order) {
            boolean consumed = switch (source) {
                case CHEST_RIG_UTILITY -> consumeFromChestRigUtility(player, grenadeId);
                case CARRIER_POUCH -> consumeFromCarrierPouch(player, grenadeId);
                case INVENTORY -> consumeFromInventoryOrBackpack(player, grenadeId);
            };
            if (consumed) {
                return true;
            }
        }
        return false;
    }

    private static SourceType[] buildPriorityOrder(@Nullable SourceType preferred) {
        if (preferred == null || preferred == SourceType.CHEST_RIG_UTILITY) {
            return new SourceType[] {
                    SourceType.CHEST_RIG_UTILITY,
                    SourceType.CARRIER_POUCH,
                    SourceType.INVENTORY
            };
        }
        if (preferred == SourceType.CARRIER_POUCH) {
            return new SourceType[] {
                    SourceType.CARRIER_POUCH,
                    SourceType.CHEST_RIG_UTILITY,
                    SourceType.INVENTORY
            };
        }
        return new SourceType[] {
                SourceType.INVENTORY,
                SourceType.CHEST_RIG_UTILITY,
                SourceType.CARRIER_POUCH
        };
    }

    private static boolean consumeFromChestRigUtility(Player player, String grenadeId) {
        ItemStack rigStack = ArmorSlotHelper.getEquippedChestRig(player);
        if (!(rigStack.getItem() instanceof ChestRigItem rig)) {
            return false;
        }
        int magSlots = Math.max(0, rig.getSpec().magSlots());
        int totalSlots = rig.getPouchSlots();
        if (totalSlots <= magSlots) {
            return false;
        }
        ItemStackHandler handler = ChestRigItem.loadPouch(rigStack);
        int limit = Math.min(totalSlots, handler.getSlots());
        for (int s = magSlots; s < limit; s++) {
            ItemStack st = handler.getStackInSlot(s);
            if (matchesGrenade(st, grenadeId)) {
                ItemStack next = st.copy();
                next.shrink(1);
                handler.setStackInSlot(s, next.isEmpty() ? ItemStack.EMPTY : next);
                ItemStack updatedRig = rigStack.copy();
                ChestRigItem.savePouch(updatedRig, handler);
                ArmorSlotHelper.saveEquippedChestRig(player, updatedRig);
                return true;
            }
        }
        return false;
    }

    private static boolean consumeFromCarrierPouch(Player player, String grenadeId) {
        ItemStack carrierStack = ArmorSlotHelper.getEquippedCarrier(player);
        if (!(carrierStack.getItem() instanceof PlateCarrierItem pc) || pc.getPouchSlots() <= 0) {
            return false;
        }
        ItemStackHandler handler = PlateCarrierStorage.loadPouch(
                carrierStack, PlateCarrierStorage.TAG_CARRIER_POUCH, pc.getPouchSlots());
        int limit = Math.min(pc.getPouchSlots(), handler.getSlots());
        for (int s = 0; s < limit; s++) {
            ItemStack st = handler.getStackInSlot(s);
            if (matchesGrenade(st, grenadeId)) {
                ItemStack next = st.copy();
                next.shrink(1);
                handler.setStackInSlot(s, next.isEmpty() ? ItemStack.EMPTY : next);
                ItemStack updatedCarrier = carrierStack.copy();
                PlateCarrierStorage.savePouch(updatedCarrier, PlateCarrierStorage.TAG_CARRIER_POUCH, handler);
                ArmorSlotHelper.saveEquippedCarrier(player, updatedCarrier);
                return true;
            }
        }
        return false;
    }

    private static boolean consumeFromInventoryOrBackpack(Player player, String grenadeId) {
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.items.size(); i++) {
            ItemStack st = inv.items.get(i);
            if (matchesGrenade(st, grenadeId)) {
                st.shrink(1);
                inv.setChanged();
                return true;
            }
        }
        for (int i = 0; i < inv.offhand.size(); i++) {
            ItemStack st = inv.offhand.get(i);
            if (matchesGrenade(st, grenadeId)) {
                st.shrink(1);
                inv.setChanged();
                return true;
            }
        }
        ItemStack carrierStack = ArmorSlotHelper.getEquippedCarrier(player);
        if (carrierStack.getItem() instanceof PlateCarrierItem pc && pc.getBackpackSlots() > 0) {
            ItemStackHandler handler = PlateCarrierStorage.loadPouch(
                    carrierStack, PlateCarrierStorage.TAG_CARRIER_BACKPACK, pc.getBackpackSlots());
            int limit = Math.min(pc.getBackpackSlots(), handler.getSlots());
            for (int s = 0; s < limit; s++) {
                ItemStack st = handler.getStackInSlot(s);
                if (matchesGrenade(st, grenadeId)) {
                    ItemStack next = st.copy();
                    next.shrink(1);
                    handler.setStackInSlot(s, next.isEmpty() ? ItemStack.EMPTY : next);
                    ItemStack updatedCarrier = carrierStack.copy();
                    PlateCarrierStorage.savePouch(updatedCarrier, PlateCarrierStorage.TAG_CARRIER_BACKPACK, handler);
                    ArmorSlotHelper.saveEquippedCarrier(player, updatedCarrier);
                    return true;
                }
            }
        }
        return false;
    }

    private static void recordStack(Map<String, Accumulator> map, ItemStack stack, SourceType source) {
        if (stack.isEmpty() || !(stack.getItem() instanceof GrenadeItem grenadeItem)) {
            return;
        }
        String id = grenadeItem.getSpec().id();
        Accumulator acc = map.computeIfAbsent(id, k -> new Accumulator(id, stack, source));
        acc.add(stack.getCount(), source);
    }

    private static boolean matchesGrenade(ItemStack stack, String grenadeId) {
        return !stack.isEmpty()
                && stack.getItem() instanceof GrenadeItem grenadeItem
                && grenadeItem.getSpec().id().equals(grenadeId);
    }
}
