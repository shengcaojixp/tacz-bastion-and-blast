package com.taczbastion.menu;

import com.taczbastion.item.ChestRigItem;
import com.taczbastion.item.ChestRigSpec;
import com.taczbastion.item.FlagPatchItem;
import com.taczbastion.item.PlateCarrierItem;
import com.taczbastion.item.PlateCarrierStorage;
import com.taczbastion.network.BastionNetwork;
import com.taczbastion.registry.ModMenus;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.items.SlotItemHandler;

/**
 * 动态容量战术弹挂菜单（支持 6~15 格弹药/副包携行袋 + 可选胸前魔术贴章槽）。
 */
public class ChestRigMenu extends BaseHeldItemMenu {
    private final ChestRigSpec spec;
    private final int pouchSlots;
    private final boolean hasPatchSlot;
    private final ItemStackHandler storage;
    private final ItemStackHandler patchStorage;

    public ChestRigMenu(int containerId, Inventory playerInventory, FriendlyByteBuf buf) {
        this(containerId, playerInventory, buf.readEnum(ContainerTarget.class));
    }

    public ChestRigMenu(int containerId, Inventory playerInventory, InteractionHand hand) {
        this(containerId, playerInventory, ContainerTarget.fromHand(hand));
    }

    public ChestRigMenu(int containerId, Inventory playerInventory, ContainerTarget target) {
        this(containerId, playerInventory, target,
                ChestRigSpec.of(BaseHeldItemMenu.resolveTargetStack(playerInventory.player, target)));
    }

    private ChestRigMenu(int containerId, Inventory playerInventory, ContainerTarget target, ChestRigSpec spec) {
        super(ModMenus.CHEST_RIG.get(), containerId, playerInventory, target,
                spec.pouchSlots() + (spec.supportsFlagPatch() ? 1 : 0), ChestRigItem.class);
        this.spec = spec;
        this.pouchSlots = spec.pouchSlots();
        this.hasPatchSlot = spec.supportsFlagPatch();

        this.storage = new ItemStackHandler(this.pouchSlots) {
            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return canPlaceInPouchSlot(slot, stack);
            }

            @Override
            protected int getStackLimit(int slot, ItemStack stack) {
                return slot >= ChestRigMenu.this.spec.magSlots()
                        ? PlateCarrierStorage.getFastPouchLimitFor(stack)
                        : super.getStackLimit(slot, stack);
            }

            @Override
            protected void onContentsChanged(int slot) {
                if (!suppressPersist) {
                    storageDirty = true;
                    persistAll();
                }
            }
        };

        this.patchStorage = new ItemStackHandler(1) {
            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return stack.getItem() instanceof FlagPatchItem;
            }

            @Override
            public int getSlotLimit(int slot) {
                return 1;
            }

            @Override
            protected void onContentsChanged(int slot) {
                if (!suppressPersist) {
                    storageDirty = true;
                    persistAll();
                }
            }
        };
        this.suppressPersist = true;
        try {
            ItemStack liveInitial = getLiveHeldStack();
            if (!liveInitial.isEmpty()) {
                reloadFromLiveStack(liveInitial);
            }
        } finally {
            this.suppressPersist = false;
        }

        // 右侧携行袋网格：最多 5 列 × 3 行（无魔术贴时在 180px 面板中水平居中；有魔术贴时左对齐留出徽章位）
        int cols = Math.min(5, this.pouchSlots);
        int rows = (this.pouchSlots + cols - 1) / cols;
        int stepX = 20;
        int stepY = 22;
        int gridW = (cols - 1) * stepX + 16;
        int startX = this.hasPatchSlot ? 209 : (200 + (180 - gridW) / 2);
        int startY = rows <= 2 ? 52 : 44;
        for (int i = 0; i < this.pouchSlots; i++) {
            final int slotIdx = i;
            int col = i % cols;
            int row = i / cols;
            this.addSlot(new SlotItemHandler(storage, i, startX + col * stepX, startY + row * stepY) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return canPlaceInPouchSlot(slotIdx, stack);
                }

                @Override
                public int getMaxStackSize(ItemStack stack) {
                    int base = super.getMaxStackSize(stack);
                    return slotIdx >= ChestRigMenu.this.spec.magSlots()
                            ? Math.min(base, PlateCarrierStorage.getFastPouchLimitFor(stack))
                            : base;
                }

                @Override
                public void setChanged() {
                    super.setChanged();
                    markStorageDirty();
                }
            });
        }

        // 可选胸前魔术贴章槽（垂直居中置于网格右侧）
        if (this.hasPatchSlot) {
            this.addSlot(new SlotItemHandler(patchStorage, 0, 339, 68) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return stack.getItem() instanceof FlagPatchItem;
                }

                @Override
                public void setChanged() {
                    super.setChanged();
                    markStorageDirty();
                }
            });
        }

        // 玩家背包与快捷栏（与 HelmetScreen 对齐）
        addPlayerInventorySlots(playerInventory, 209, 156);
    }

    public ChestRigSpec getSpec() {
        return spec;
    }

    public int getPouchSlots() {
        return pouchSlots;
    }

    public boolean hasPatchSlot() {
        return hasPatchSlot;
    }

    public int getPatchSlotIndex() {
        return hasPatchSlot ? pouchSlots : -1;
    }

    private boolean canPlaceInPouchSlot(int slot, ItemStack stack) {
        ItemStack live = getLiveHeldStack();
        if (live.getItem() instanceof ChestRigItem rig) {
            return rig.canPlaceInSlot(slot, stack);
        }
        return !(stack.getItem() instanceof ChestRigItem) && !(stack.getItem() instanceof PlateCarrierItem);
    }

    private void persistAll() {
        ItemStack live = getLiveHeldStack();
        if (live.isEmpty() || !(live.getItem() instanceof ChestRigItem)) {
            return;
        }
        ChestRigItem.savePouch(live, this.storage);
        if (this.hasPatchSlot) {
            PlateCarrierStorage.setFlagPatch(live, this.patchStorage.getStackInSlot(0));
        }
        syncBackIfEquipped(live);
        if (!ownerPlayer.level().isClientSide && ownerPlayer instanceof ServerPlayer sp) {
            BastionNetwork.syncCarrierToClient(sp, containerId, getTarget(), live);
        }
    }

    @Override
    protected ItemStackHandler getStorageHandler() {
        return storage;
    }

    @Override
    protected void reloadFromLiveStack(ItemStack live) {
        this.storage.deserializeNBT(ChestRigItem.loadPouch(live).serializeNBT());
        if (this.hasPatchSlot) {
            this.patchStorage.setStackInSlot(0, PlateCarrierStorage.getFlagPatch(live));
        }
    }

    @Override
    protected void persistStorage(ItemStackHandler handler) {
        persistAll();
    }
}
