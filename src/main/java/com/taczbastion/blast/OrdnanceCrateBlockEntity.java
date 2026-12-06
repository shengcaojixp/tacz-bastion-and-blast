package com.taczbastion.blast;

import com.taczbastion.BastionConfig;
import com.taczbastion.item.ChestRigItem;
import com.taczbastion.item.PlateCarrierItem;
import com.taczbastion.item.PlateCarrierStorage;
import com.taczbastion.menu.OrdnanceCrateMenu;
import com.taczbastion.registry.ModSounds;
import com.taczbastion.util.ArmorSlotHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestLidController;
import net.minecraft.world.level.block.entity.ContainerOpenersCounter;
import net.minecraft.world.level.block.entity.LidBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;
import net.minecraftforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * 军用投掷物补给箱方块实体：
 * - 内部维护 (原型[count=1], int count) 独立计数数组，天然支持单格 16 枚大堆叠且永不向外部返回非法超堆叠物品；
 * - 对接 Forged IItemHandler 漏斗自动化存取、潜影盒式整箱打包读写、快拔袋一键补满与背包投掷物一键收纳。
 */
public class OrdnanceCrateBlockEntity extends BlockEntity implements MenuProvider, LidBlockEntity {
    public static final String TAG_SLOTS = "Slots";
    public static final String TAG_TOTAL_COUNT = "TotalCount";
    private static final String TAG_IS_OPEN = "IsOpen";
    private static final String TAG_CUSTOM_NAME = "CustomName";

    private final OrdnanceCrateBlock.Tier tier;
    private final ItemStack[] prototypes;
    private final int[] counts;
    @Nullable
    private Component customName;

    private final ChestLidController chestLidController = new ChestLidController();
    private final ContainerOpenersCounter openersCounter = new ContainerOpenersCounter() {
        @Override
        protected void onOpen(Level level, BlockPos pos, BlockState state) {
            float pitch = OrdnanceCrateBlockEntity.this.tier == OrdnanceCrateBlock.Tier.DIAMOND ? 0.94F : 1.02F;
            level.playSound(null, pos, ModSounds.CRATE_OPEN.get(), SoundSource.BLOCKS, 0.72F, pitch);
        }

        @Override
        protected void onClose(Level level, BlockPos pos, BlockState state) {
            float pitch = OrdnanceCrateBlockEntity.this.tier == OrdnanceCrateBlock.Tier.DIAMOND ? 0.94F : 1.02F;
            level.playSound(null, pos, ModSounds.CRATE_CLOSE.get(), SoundSource.BLOCKS, 0.72F, pitch);
        }

        @Override
        protected void openerCountChanged(Level level, BlockPos pos, BlockState state, int prevCount, int newCount) {
            level.blockEvent(pos, state.getBlock(), 1, newCount);
        }

        @Override
        protected boolean isOwnContainer(Player player) {
            return player.containerMenu instanceof OrdnanceCrateMenu menu
                    && menu.isForBlockEntity(OrdnanceCrateBlockEntity.this);
        }
    };

    private final IItemHandler itemHandler = new CrateItemHandler();
    private LazyOptional<IItemHandler> lazyItemHandler = LazyOptional.empty();

    public OrdnanceCrateBlockEntity(BlockPos pos, BlockState state) {
        super(BlastBlocks.ORDNANCE_CRATE_BE.get(), pos, state);
        this.tier = (state.getBlock() instanceof OrdnanceCrateBlock block)
                ? block.getTier()
                : OrdnanceCrateBlock.Tier.IRON;
        int n = this.tier.slots();
        this.prototypes = new ItemStack[n];
        Arrays.fill(this.prototypes, ItemStack.EMPTY);
        this.counts = new int[n];
    }

    public static boolean isValidOrdnance(ItemStack stack) {
        return !stack.isEmpty() && (stack.getItem() instanceof GrenadeItem
                || stack.getItem() instanceof OrdnanceItem
                || stack.getItem() instanceof TripwireKitItem);
    }

    public static void lidAnimateTick(Level level, BlockPos pos, BlockState state, OrdnanceCrateBlockEntity be) {
        be.chestLidController.tickLid();
    }

    public void startOpen(Player player) {
        if (!this.remove && !player.isSpectator() && this.level != null) {
            this.openersCounter.incrementOpeners(player, this.level, this.getBlockPos(), this.getBlockState());
        }
    }

    public void stopOpen(Player player) {
        if (!this.remove && !player.isSpectator() && this.level != null) {
            this.openersCounter.decrementOpeners(player, this.level, this.getBlockPos(), this.getBlockState());
        }
    }

    public void recheckOpen() {
        if (!this.remove && this.level != null) {
            this.openersCounter.recheckOpeners(this.level, this.getBlockPos(), this.getBlockState());
        }
    }

    @Override
    public boolean triggerEvent(int id, int type) {
        if (id == 1) {
            this.chestLidController.shouldBeOpen(type > 0);
            return true;
        }
        return super.triggerEvent(id, type);
    }

    @Override
    public float getOpenNess(float partialTick) {
        return this.chestLidController.getOpenness(partialTick);
    }

    public void setCustomName(@Nullable Component name) {
        this.customName = name;
    }

    public boolean hasCustomName() {
        return this.customName != null;
    }

    @Nullable
    public Component getCustomName() {
        return this.customName;
    }

    public int getAnalogOutputSignal() {
        int total = getTotalGrenadeCount();
        int max = getMaxTotalCapacity();
        if (total <= 0 || max <= 0) {
            return 0;
        }
        return Math.min(15, 1 + (total * 14) / max);
    }

    public OrdnanceCrateBlock.Tier getTier() {
        return tier;
    }

    public int getSlotCount() {
        return tier.slots();
    }

    public int getSlotCapacity() {
        return Math.max(1, BastionConfig.getOrdnanceCrateSlotLimit());
    }

    public int getMaxTotalCapacity() {
        return getSlotCount() * getSlotCapacity();
    }

    public ItemStack getPrototype(int slot) {
        if (slot < 0 || slot >= prototypes.length || counts[slot] <= 0) {
            return ItemStack.EMPTY;
        }
        return prototypes[slot];
    }

    public int getCount(int slot) {
        if (slot < 0 || slot >= counts.length || prototypes[slot].isEmpty()) {
            return 0;
        }
        return counts[slot];
    }

    public boolean isEmpty() {
        for (int i = 0; i < counts.length; i++) {
            if (counts[i] > 0 && !prototypes[i].isEmpty()) {
                return false;
            }
        }
        return true;
    }

    public int getTotalGrenadeCount() {
        int sum = 0;
        for (int i = 0; i < counts.length; i++) {
            if (counts[i] > 0 && !prototypes[i].isEmpty()) {
                sum += counts[i];
            }
        }
        return sum;
    }

    public int getUsedSlotCount() {
        int used = 0;
        for (int i = 0; i < counts.length; i++) {
            if (counts[i] > 0 && !prototypes[i].isEmpty()) {
                used++;
            }
        }
        return used;
    }

    public int getSlotCapForStack(ItemStack stack) {
        return stack.isDamageableItem() ? 1 : getSlotCapacity();
    }

    /**
     * 向指定格位存入投掷物；仅接受 {@link GrenadeItem}。返回实际存入枚数。
     */
    public int insertIntoSlot(int slot, ItemStack stack, boolean simulate) {
        if (slot < 0 || slot >= counts.length || !isValidOrdnance(stack)) {
            return 0;
        }
        int cap = getSlotCapForStack(stack);
        int cur = getCount(slot);
        if (cur > 0 && !ItemHandlerHelper.canItemStacksStack(prototypes[slot], stack)) {
            return 0;
        }
        int room = Math.max(0, cap - cur);
        int move = Math.min(room, stack.getCount());
        if (move <= 0) {
            return 0;
        }
        if (!simulate) {
            if (cur == 0) {
                prototypes[slot] = stack.copyWithCount(1);
            }
            counts[slot] = cur + move;
            markDirtyAndSync();
        }
        return move;
    }

    /**
     * 菜单快速转移失败时的无上限回滚放回（避免超上限旧格位回写时被吞物）。
     */
    public int restoreToSlot(int slot, ItemStack stack) {
        if (slot < 0 || slot >= counts.length || stack.isEmpty() || !isValidOrdnance(stack)) {
            return 0;
        }
        int cur = getCount(slot);
        if (cur > 0 && !ItemHandlerHelper.canItemStacksStack(prototypes[slot], stack)) {
            return 0;
        }
        if (cur == 0) {
            prototypes[slot] = stack.copyWithCount(1);
        }
        counts[slot] = cur + stack.getCount();
        markDirtyAndSync();
        return stack.getCount();
    }

    /**
     * 自动优先合并同类格位后再占用空格位。返回实际存入枚数。
     */
    public int insertAnywhere(ItemStack stack, boolean simulate) {
        if (!isValidOrdnance(stack)) {
            return 0;
        }
        int remaining = stack.getCount();
        int cap = getSlotCapForStack(stack);
        int totalInserted = 0;

        // 1) 优先合并已有同类未满格位
        for (int i = 0; i < counts.length && remaining > 0; i++) {
            int cur = getCount(i);
            if (cur > 0 && cur < cap && ItemHandlerHelper.canItemStacksStack(prototypes[i], stack)) {
                int move = Math.min(cap - cur, remaining);
                if (!simulate) {
                    counts[i] = cur + move;
                }
                remaining -= move;
                totalInserted += move;
            }
        }

        // 2) 占入首个空格位
        for (int i = 0; i < counts.length && remaining > 0; i++) {
            if (getCount(i) == 0) {
                int move = Math.min(cap, remaining);
                if (!simulate) {
                    prototypes[i] = stack.copyWithCount(1);
                    counts[i] = move;
                }
                remaining -= move;
                totalInserted += move;
            }
        }

        if (!simulate && totalInserted > 0) {
            markDirtyAndSync();
        }
        return totalInserted;
    }

    /**
     * 从指定格位取出投掷物；返回的 ItemStack 数量严格不超过物品自身单格合法上限（6/3）。
     */
    public ItemStack extractFromSlot(int slot, int maxAmount, boolean simulate) {
        if (slot < 0 || slot >= counts.length || maxAmount <= 0) {
            return ItemStack.EMPTY;
        }
        int cur = getCount(slot);
        if (cur <= 0) {
            return ItemStack.EMPTY;
        }
        ItemStack proto = prototypes[slot];
        int legalCap = Math.max(1, proto.getMaxStackSize());
        int take = Math.min(Math.min(cur, maxAmount), legalCap);
        if (take <= 0) {
            return ItemStack.EMPTY;
        }
        ItemStack result = proto.copyWithCount(take);
        if (!simulate) {
            counts[slot] = cur - take;
            if (counts[slot] <= 0) {
                counts[slot] = 0;
                prototypes[slot] = ItemStack.EMPTY;
            }
            markDirtyAndSync();
        }
        return result;
    }

    /**
     * 跨格抽取指定型号的投掷物（如同时分散在多个格子时合并抽满目标数量），返回实际抽取枚数。
     */
    public int extractMatching(String grenadeId, int maxAmount) {
        if (grenadeId == null || grenadeId.isEmpty() || maxAmount <= 0) {
            return 0;
        }
        int remaining = maxAmount;
        int extracted = 0;
        for (int i = 0; i < counts.length && remaining > 0; i++) {
            int cur = getCount(i);
            if (cur <= 0 || !(prototypes[i].getItem() instanceof GrenadeItem gi)) {
                continue;
            }
            if (!gi.getSpec().id().equals(grenadeId)) {
                continue;
            }
            int take = Math.min(cur, remaining);
            counts[i] = cur - take;
            if (counts[i] <= 0) {
                counts[i] = 0;
                prototypes[i] = ItemStack.EMPTY;
            }
            remaining -= take;
            extracted += take;
        }
        if (extracted > 0) {
            markDirtyAndSync();
        }
        return extracted;
    }

    /**
     * 一键补满快拔袋：
     * 按【弹挂副包 -> 防弹衣前胸袋 -> 快捷栏/副手已存在手雷槽】顺序，按槽位当前手雷型号自动从箱中补满。
     */
    public int refillPlayerFastPouches(ServerPlayer player) {
        if (player == null) {
            return 0;
        }
        int totalMoved = 0;

        // Tier 1: 已穿戴弹挂副包（slot >= magSlots）
        ItemStack rigStack = ArmorSlotHelper.getEquippedChestRig(player);
        if (rigStack.getItem() instanceof ChestRigItem rig) {
            int magSlots = Math.max(0, rig.getSpec().magSlots());
            int totalSlots = rig.getPouchSlots();
            if (totalSlots > magSlots) {
                ItemStackHandler handler = ChestRigItem.loadPouch(rigStack);
                int limit = Math.min(totalSlots, handler.getSlots());
                boolean rigChanged = false;
                for (int s = magSlots; s < limit; s++) {
                    ItemStack st = handler.getStackInSlot(s);
                    if (st.getItem() instanceof GrenadeItem gi) {
                        int targetCap = PlateCarrierStorage.getFastPouchLimitFor(st);
                        int need = Math.max(0, targetCap - st.getCount());
                        if (need > 0) {
                            int got = extractMatching(gi.getSpec().id(), need);
                            if (got > 0) {
                                handler.setStackInSlot(s, st.copyWithCount(st.getCount() + got));
                                totalMoved += got;
                                rigChanged = true;
                            }
                        }
                    }
                }
                if (rigChanged) {
                    ItemStack updatedRig = rigStack.copy();
                    ChestRigItem.savePouch(updatedRig, handler);
                    ArmorSlotHelper.saveEquippedChestRig(player, updatedRig);
                }
            }
        }

        // Tier 2: 已穿戴防弹衣前胸携行袋
        ItemStack carrierStack = ArmorSlotHelper.getEquippedCarrier(player);
        if (carrierStack.getItem() instanceof PlateCarrierItem pc && pc.getPouchSlots() > 0) {
            ItemStackHandler handler = PlateCarrierStorage.loadPouch(
                    carrierStack, PlateCarrierStorage.TAG_CARRIER_POUCH, pc.getPouchSlots());
            int limit = Math.min(pc.getPouchSlots(), handler.getSlots());
            boolean carrierChanged = false;
            for (int s = 0; s < limit; s++) {
                ItemStack st = handler.getStackInSlot(s);
                if (st.getItem() instanceof GrenadeItem gi) {
                    int targetCap = PlateCarrierStorage.getFastPouchLimitFor(st);
                    int need = Math.max(0, targetCap - st.getCount());
                    if (need > 0) {
                        int got = extractMatching(gi.getSpec().id(), need);
                        if (got > 0) {
                            handler.setStackInSlot(s, st.copyWithCount(st.getCount() + got));
                            totalMoved += got;
                            carrierChanged = true;
                        }
                    }
                }
            }
            if (carrierChanged) {
                ItemStack updatedCarrier = carrierStack.copy();
                PlateCarrierStorage.savePouch(updatedCarrier, PlateCarrierStorage.TAG_CARRIER_POUCH, handler);
                ArmorSlotHelper.saveEquippedCarrier(player, updatedCarrier);
            }
        }

        // Tier 3: 快捷栏 (0..8) 与副手已有未满组手雷顺带补满
        Inventory inv = player.getInventory();
        boolean invChanged = false;
        for (int i = 0; i < 9 && i < inv.items.size(); i++) {
            ItemStack st = inv.items.get(i);
            if (st.getItem() instanceof GrenadeItem gi) {
                int need = Math.max(0, st.getMaxStackSize() - st.getCount());
                if (need > 0) {
                    int got = extractMatching(gi.getSpec().id(), need);
                    if (got > 0) {
                        st.grow(got);
                        totalMoved += got;
                        invChanged = true;
                    }
                }
            }
        }
        for (int i = 0; i < inv.offhand.size(); i++) {
            ItemStack st = inv.offhand.get(i);
            if (st.getItem() instanceof GrenadeItem gi) {
                int need = Math.max(0, st.getMaxStackSize() - st.getCount());
                if (need > 0) {
                    int got = extractMatching(gi.getSpec().id(), need);
                    if (got > 0) {
                        st.grow(got);
                        totalMoved += got;
                        invChanged = true;
                    }
                }
            }
        }
        if (invChanged) {
            inv.setChanged();
        }
        return totalMoved;
    }

    /**
     * 一键存入背包手雷：仅整理玩家主背包 (slots 9..35)，完整保留快捷栏 (0..8) 与快拔袋配装。
     */
    public int depositBackpackGrenades(ServerPlayer player) {
        if (player == null) {
            return 0;
        }
        Inventory inv = player.getInventory();
        int moved = 0;
        for (int i = 9; i < 36 && i < inv.items.size(); i++) {
            ItemStack st = inv.items.get(i);
            if (st.isEmpty() || !(st.getItem() instanceof GrenadeItem)) {
                continue;
            }
            int added = insertAnywhere(st, false);
            if (added > 0) {
                st.shrink(added);
                if (st.isEmpty()) {
                    inv.items.set(i, ItemStack.EMPTY);
                }
                moved += added;
            }
        }
        if (moved > 0) {
            inv.setChanged();
        }
        return moved;
    }

    public void markDirtyAndSync() {
        setChanged();
        if (this.level != null && !this.level.isClientSide) {
            BlockState state = getBlockState();
            this.level.sendBlockUpdated(this.worldPosition, state, state, 3);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        writeContentsToTag(tag);
        if (this.customName != null) {
            tag.putString(TAG_CUSTOM_NAME, Component.Serializer.toJson(this.customName));
        }
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        Arrays.fill(this.prototypes, ItemStack.EMPTY);
        Arrays.fill(this.counts, 0);
        if (tag.contains(TAG_SLOTS, Tag.TAG_LIST)) {
            ListTag list = tag.getList(TAG_SLOTS, Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag entry = list.getCompound(i);
                int slot = entry.getInt("Slot");
                if (slot < 0 || slot >= counts.length) {
                    continue;
                }
                ItemStack proto = ItemStack.of(entry.getCompound("Item"));
                int count = Math.max(0, entry.getInt("Count"));
                if (isValidOrdnance(proto) && count > 0) {
                    this.prototypes[slot] = proto.copyWithCount(1);
                    this.counts[slot] = proto.isDamageableItem() ? 1 : Math.min(count, 64);
                }
            }
        }
        if (tag.contains(TAG_CUSTOM_NAME, Tag.TAG_STRING)) {
            this.customName = Component.Serializer.fromJson(tag.getString(TAG_CUSTOM_NAME));
        } else {
            this.customName = null;
        }
        if (tag.contains(TAG_IS_OPEN)) {
            this.chestLidController.shouldBeOpen(tag.getBoolean(TAG_IS_OPEN));
        }
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = super.getUpdateTag();
        writeContentsToTag(tag);
        tag.putBoolean(TAG_IS_OPEN, this.openersCounter.getOpenerCount() > 0);
        if (this.customName != null) {
            tag.putString(TAG_CUSTOM_NAME, Component.Serializer.toJson(this.customName));
        }
        return tag;
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    public void writeContentsToTag(CompoundTag tag) {
        ListTag list = new ListTag();
        int total = 0;
        for (int i = 0; i < counts.length; i++) {
            if (counts[i] > 0 && !prototypes[i].isEmpty()) {
                CompoundTag entry = new CompoundTag();
                entry.putInt("Slot", i);
                entry.put("Item", prototypes[i].copyWithCount(1).save(new CompoundTag()));
                entry.putInt("Count", counts[i]);
                list.add(entry);
                total += counts[i];
            }
        }
        tag.put(TAG_SLOTS, list);
        tag.putInt(TAG_TOTAL_COUNT, total);
    }

    public void saveToItem(ItemStack stack) {
        CompoundTag beTag = new CompoundTag();
        writeContentsToTag(beTag);
        BlockItem.setBlockEntityData(stack, BlastBlocks.ORDNANCE_CRATE_BE.get(), beTag);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        this.lazyItemHandler = LazyOptional.of(() -> this.itemHandler);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        this.lazyItemHandler.invalidate();
    }

    @Override
    public <T> @NotNull LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (cap == ForgeCapabilities.ITEM_HANDLER) {
            return this.lazyItemHandler.cast();
        }
        return super.getCapability(cap, side);
    }

    @Override
    public Component getDisplayName() {
        return this.customName != null ? this.customName : Component.translatable(this.tier.titleKey());
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new OrdnanceCrateMenu(containerId, playerInventory, this);
    }

    private final class CrateItemHandler implements IItemHandler {
        @Override
        public int getSlots() {
            return getSlotCount();
        }

        @Override
        public @NotNull ItemStack getStackInSlot(int slot) {
            ItemStack proto = getPrototype(slot);
            if (proto.isEmpty()) {
                return ItemStack.EMPTY;
            }
            int cap = Math.max(1, proto.getMaxStackSize());
            return proto.copyWithCount(Math.min(getCount(slot), cap));
        }

        @Override
        public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
            if (stack.isEmpty() || !isItemValid(slot, stack)) {
                return stack;
            }
            int inserted = insertIntoSlot(slot, stack, simulate);
            if (inserted <= 0) {
                return stack;
            }
            if (inserted >= stack.getCount()) {
                return ItemStack.EMPTY;
            }
            return stack.copyWithCount(stack.getCount() - inserted);
        }

        @Override
        public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) {
            return extractFromSlot(slot, amount, simulate);
        }

        @Override
        public int getSlotLimit(int slot) {
            return getSlotCapacity();
        }

        @Override
        public boolean isItemValid(int slot, @NotNull ItemStack stack) {
            return isValidOrdnance(stack);
        }
    }
}
