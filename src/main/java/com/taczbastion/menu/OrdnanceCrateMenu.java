package com.taczbastion.menu;

import com.taczbastion.BastionConfig;
import com.taczbastion.blast.OrdnanceCrateBlock;
import com.taczbastion.blast.OrdnanceCrateBlockEntity;
import com.taczbastion.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

/**
 * 军用投掷物补给箱容器菜单（铁箱 18 格 / 钻石重装箱 27 格，单格最高 16 枚原生大堆叠）：
 * - 箱内格位以「1 枚原型槽 + 独立 DataSlot 真实数量」双通道同步，彻底避免向客户端或原版机制注入非法超堆叠物品；
 * - 服务端权威接管箱内点击（左键取 1 组 6/3 枚或全部存入，右键精准单取/单存 1 枚，Shift 快捷整组转移）。
 */
public class OrdnanceCrateMenu extends AbstractContainerMenu {
    private final BlockPos cratePos;
    private final OrdnanceCrateBlock.Tier tier;
    @Nullable
    private final OrdnanceCrateBlockEntity crate;
    private final int crateSlotCount;
    private final SimpleContainer displayContainer;
    private final int[] syncedCounts;
    private int syncedSlotCapacity;

    public OrdnanceCrateMenu(int containerId, Inventory playerInventory, FriendlyByteBuf buf) {
        this(containerId, playerInventory, buf.readBlockPos(), readTierOrdinal(buf));
    }

    private static int readTierOrdinal(FriendlyByteBuf buf) {
        return buf.readableBytes() > 0 ? buf.readVarInt() : -1;
    }

    private OrdnanceCrateMenu(int containerId, Inventory playerInventory, BlockPos pos, int tierOrd) {
        this(
                containerId,
                playerInventory,
                resolveBlockEntity(playerInventory.player.level(), pos),
                pos,
                resolveTierFromPacket(playerInventory.player.level(), pos, tierOrd)
        );
    }

    private static OrdnanceCrateBlock.Tier resolveTierFromPacket(Level level, BlockPos pos, int tierOrd) {
        OrdnanceCrateBlock.Tier[] values = OrdnanceCrateBlock.Tier.values();
        if (tierOrd >= 0 && tierOrd < values.length) {
            return values[tierOrd];
        }
        return resolveTier(level, pos);
    }

    public OrdnanceCrateMenu(int containerId, Inventory playerInventory, OrdnanceCrateBlockEntity crate) {
        this(containerId, playerInventory, crate, crate.getBlockPos(), crate.getTier());
    }

    private OrdnanceCrateMenu(
            int containerId,
            Inventory playerInventory,
            @Nullable OrdnanceCrateBlockEntity crate,
            BlockPos pos,
            OrdnanceCrateBlock.Tier tier
    ) {
        super(ModMenus.ORDNANCE_CRATE.get(), containerId);
        this.cratePos = pos;
        this.tier = tier;
        this.crate = crate;
        this.crateSlotCount = tier.slots();
        this.displayContainer = new SimpleContainer(this.crateSlotCount);
        this.syncedCounts = new int[this.crateSlotCount];
        this.syncedSlotCapacity = crate != null
                ? crate.getSlotCapacity()
                : Math.max(1, BastionConfig.getOrdnanceCrateSlotLimit());

        int cols = tier.columns();
        int startX = (cols == 6) ? 44 : 17;
        int topY = 24;
        for (int i = 0; i < this.crateSlotCount; i++) {
            int col = i % cols;
            int row = i / cols;
            this.addSlot(new Slot(this.displayContainer, i, startX + col * 18, topY + row * 18) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return OrdnanceCrateBlockEntity.isValidOrdnance(stack);
                }

                @Override
                public boolean mayPickup(Player player) {
                    return true;
                }
            });

            final int idx = i;
            this.addDataSlot(new DataSlot() {
                @Override
                public int get() {
                    return OrdnanceCrateMenu.this.crate != null
                            ? OrdnanceCrateMenu.this.crate.getCount(idx)
                            : OrdnanceCrateMenu.this.syncedCounts[idx];
                }

                @Override
                public void set(int value) {
                    OrdnanceCrateMenu.this.syncedCounts[idx] = Math.max(0, value);
                }
            });
        }

        this.addDataSlot(new DataSlot() {
            @Override
            public int get() {
                return OrdnanceCrateMenu.this.crate != null
                        ? OrdnanceCrateMenu.this.crate.getSlotCapacity()
                        : OrdnanceCrateMenu.this.syncedSlotCapacity;
            }

            @Override
            public void set(int value) {
                OrdnanceCrateMenu.this.syncedSlotCapacity = Math.max(1, value);
            }
        });

        // 玩家主背包 9×3 + 快捷栏 9×1
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInventory, col + row * 9 + 9, 17 + col * 18, 112 + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInventory, col, 17 + col * 18, 170));
        }

        if (!playerInventory.player.level().isClientSide && crate != null) {
            syncDisplayPrototypesFromCrate();
            crate.startOpen(playerInventory.player);
        }
    }

    public boolean isForBlockEntity(OrdnanceCrateBlockEntity other) {
        return this.crate == other;
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return slot.index >= this.crateSlotCount;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (!player.level().isClientSide && this.crate != null) {
            this.crate.stopOpen(player);
        }
    }

    @Nullable
    private static OrdnanceCrateBlockEntity resolveBlockEntity(Level level, BlockPos pos) {
        BlockEntity be = level.getBlockEntity(pos);
        return (be instanceof OrdnanceCrateBlockEntity crate) ? crate : null;
    }

    private static OrdnanceCrateBlock.Tier resolveTier(Level level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof OrdnanceCrateBlockEntity crate) {
            return crate.getTier();
        }
        if (level.getBlockState(pos).getBlock() instanceof OrdnanceCrateBlock block) {
            return block.getTier();
        }
        return OrdnanceCrateBlock.Tier.IRON;
    }

    public OrdnanceCrateBlock.Tier getTier() {
        return tier;
    }

    public BlockPos getCratePos() {
        return cratePos;
    }

    public int getCrateSlotCount() {
        return crateSlotCount;
    }

    public int getStoredCount(int slot) {
        if (slot < 0 || slot >= crateSlotCount) {
            return 0;
        }
        if (this.crate != null && this.crate.getLevel() != null && !this.crate.getLevel().isClientSide) {
            return this.crate.getCount(slot);
        }
        return this.syncedCounts[slot];
    }

    public int getSlotCapacity() {
        if (this.crate != null && this.crate.getLevel() != null && !this.crate.getLevel().isClientSide) {
            return this.crate.getSlotCapacity();
        }
        return Math.max(1, this.syncedSlotCapacity);
    }

    public int getTotalStoredCount() {
        if (this.crate != null && this.crate.getLevel() != null && !this.crate.getLevel().isClientSide) {
            return this.crate.getTotalGrenadeCount();
        }
        int total = 0;
        for (int i = 0; i < crateSlotCount; i++) {
            if (!this.slots.get(i).getItem().isEmpty() && this.syncedCounts[i] > 0) {
                total += this.syncedCounts[i];
            }
        }
        return total;
    }

    public int getMaxTotalCapacity() {
        return crateSlotCount * getSlotCapacity();
    }

    public void syncDisplayPrototypesFromCrate() {
        if (this.crate == null || this.crate.getLevel() == null || this.crate.getLevel().isClientSide) {
            return;
        }
        for (int i = 0; i < crateSlotCount; i++) {
            int count = this.crate.getCount(i);
            ItemStack desired = count > 0 ? this.crate.getPrototype(i).copyWithCount(1) : ItemStack.EMPTY;
            ItemStack current = this.displayContainer.getItem(i);
            if (desired.isEmpty()) {
                if (!current.isEmpty()) {
                    this.displayContainer.setItem(i, ItemStack.EMPTY);
                }
            } else if (current.isEmpty() || !ItemStack.isSameItemSameTags(current, desired) || current.getCount() != 1) {
                this.displayContainer.setItem(i, desired);
            }
            this.syncedCounts[i] = count;
        }
    }

    public int refillPlayerFastPouches(ServerPlayer player) {
        if (this.crate == null) {
            return 0;
        }
        int moved = this.crate.refillPlayerFastPouches(player);
        syncDisplayPrototypesFromCrate();
        broadcastChanges();
        return moved;
    }

    public int depositBackpackGrenades(ServerPlayer player) {
        if (this.crate == null) {
            return 0;
        }
        int moved = this.crate.depositBackpackGrenades(player);
        syncDisplayPrototypesFromCrate();
        broadcastChanges();
        return moved;
    }

    @Override
    public void broadcastChanges() {
        syncDisplayPrototypesFromCrate();
        super.broadcastChanges();
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (slotId >= 0 && slotId < crateSlotCount) {
            if (player.level().isClientSide || this.crate == null) {
                return;
            }
            ItemStack carried = getCarried();
            if (clickType == ClickType.PICKUP) {
                if (!carried.isEmpty()) {
                    if (OrdnanceCrateBlockEntity.isValidOrdnance(carried)) {
                        ItemStack toInsert = (button == 1) ? carried.copyWithCount(1) : carried;
                        int inserted = this.crate.insertIntoSlot(slotId, toInsert, false);
                        if (inserted > 0) {
                            carried.shrink(inserted);
                            if (carried.isEmpty()) {
                                setCarried(ItemStack.EMPTY);
                            }
                        }
                    }
                } else {
                    ItemStack proto = this.crate.getPrototype(slotId);
                    if (!proto.isEmpty()) {
                        int want = (button == 1) ? 1 : Math.max(1, proto.getMaxStackSize());
                        ItemStack out = this.crate.extractFromSlot(slotId, want, false);
                        if (!out.isEmpty()) {
                            setCarried(out);
                        }
                    }
                }
            } else if (clickType == ClickType.QUICK_MOVE) {
                ItemStack proto = this.crate.getPrototype(slotId);
                if (!proto.isEmpty()) {
                    int want = Math.max(1, proto.getMaxStackSize());
                    ItemStack extracted = this.crate.extractFromSlot(slotId, want, false);
                    if (!extracted.isEmpty()) {
                        this.moveItemStackTo(extracted, crateSlotCount, this.slots.size(), true);
                        if (!extracted.isEmpty()) {
                            int restored = this.crate.restoreToSlot(slotId, extracted);
                            extracted.shrink(restored);
                            if (!extracted.isEmpty()) {
                                player.drop(extracted, false);
                            }
                        }
                    }
                }
            } else if (clickType == ClickType.CLONE && player.getAbilities().instabuild && carried.isEmpty()) {
                ItemStack proto = this.crate.getPrototype(slotId);
                if (!proto.isEmpty()) {
                    setCarried(proto.copyWithCount(Math.max(1, proto.getMaxStackSize())));
                }
            } else if (clickType == ClickType.THROW && carried.isEmpty()) {
                ItemStack proto = this.crate.getPrototype(slotId);
                if (!proto.isEmpty()) {
                    int want = (button == 1) ? Math.max(1, proto.getMaxStackSize()) : 1;
                    ItemStack dropped = this.crate.extractFromSlot(slotId, want, false);
                    if (!dropped.isEmpty()) {
                        player.drop(dropped, true);
                    }
                }
            }
            syncDisplayPrototypesFromCrate();
            broadcastChanges();
            return;
        }
        super.clicked(slotId, button, clickType, player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (player.level().isClientSide || this.crate == null) {
            return ItemStack.EMPTY;
        }
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        if (index < crateSlotCount) {
            ItemStack proto = this.crate.getPrototype(index);
            if (proto.isEmpty()) {
                return ItemStack.EMPTY;
            }
            ItemStack extracted = this.crate.extractFromSlot(index, Math.max(1, proto.getMaxStackSize()), false);
            if (extracted.isEmpty()) {
                return ItemStack.EMPTY;
            }
            ItemStack orig = extracted.copy();
            this.moveItemStackTo(extracted, crateSlotCount, this.slots.size(), true);
            if (!extracted.isEmpty()) {
                int restored = this.crate.restoreToSlot(index, extracted);
                extracted.shrink(restored);
                if (!extracted.isEmpty()) {
                    player.drop(extracted, false);
                }
            }
            syncDisplayPrototypesFromCrate();
            broadcastChanges();
            return orig;
        }

        ItemStack stack = slot.getItem();
        if (!OrdnanceCrateBlockEntity.isValidOrdnance(stack)) {
            return ItemStack.EMPTY;
        }
        ItemStack orig = stack.copy();
        int moved = this.crate.insertAnywhere(stack, false);
        if (moved <= 0) {
            return ItemStack.EMPTY;
        }
        stack.shrink(moved);
        if (stack.isEmpty()) {
            slot.set(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        syncDisplayPrototypesFromCrate();
        broadcastChanges();
        return orig;
    }

    @Override
    public boolean stillValid(Player player) {
        Level level = player.level();
        if (this.crate != null && level.getBlockEntity(this.cratePos) != this.crate) {
            return false;
        }
        if (!(level.getBlockState(this.cratePos).getBlock() instanceof OrdnanceCrateBlock)) {
            return false;
        }
        return player.distanceToSqr(
                this.cratePos.getX() + 0.5D,
                this.cratePos.getY() + 0.5D,
                this.cratePos.getZ() + 0.5D
        ) <= 64.0D;
    }
}
