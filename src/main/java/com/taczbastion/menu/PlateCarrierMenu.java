package com.taczbastion.menu;

import com.taczbastion.item.BallisticPlateItem;
import com.taczbastion.item.ChestRigItem;
import com.taczbastion.item.ModularArmorPieceItem;
import com.taczbastion.item.PlateCarrierItem;
import com.taczbastion.item.PlateCarrierStorage;
import com.taczbastion.registry.ModMenus;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.items.SlotItemHandler;

/**
 * 防弹衣 3D 改装与随身弹匣袋菜单：
 * - 前/后插板与 6B45 护肩/护裆组件由 3D 界面菱形节点 + 服务端数据包直接从背包安全换装（也支持在背包中 Shift-点击快装）；
 * - 右侧面板提供 3~4 格实体化弹匣袋槽位与玩家背包槽位，支持实时拖放或 Shift-点击塞入弹药/杂物并驱动外观鼓瘪。
 */
public class PlateCarrierMenu extends BaseHeldItemMenu {
    private final ItemStackHandler pouchStorage;
    private final ItemStackHandler backpackStorage;
    private final int pouchSlots;
    private final int backpackSlots;
    private final boolean supportsModules;

    public PlateCarrierMenu(int containerId, Inventory playerInventory, FriendlyByteBuf buf) {
        this(containerId, playerInventory, buf.readEnum(ContainerTarget.class));
    }

    public PlateCarrierMenu(int containerId, Inventory playerInventory, InteractionHand hand) {
        this(containerId, playerInventory, ContainerTarget.fromHand(hand));
    }

    public PlateCarrierMenu(int containerId, Inventory playerInventory, ContainerTarget target) {
        super(
                ModMenus.PLATE_CARRIER.get(),
                containerId,
                playerInventory,
                target,
                resolveTotalStorageSlots(resolveTargetStack(playerInventory.player, target)),
                PlateCarrierItem.class
        );
        ItemStack initialStack = resolveTargetStack(playerInventory.player, target);
        this.pouchSlots = resolvePouchSlots(initialStack);
        this.backpackSlots = resolveBackpackSlots(initialStack);
        this.supportsModules = this.heldStack.getItem() instanceof PlateCarrierItem pc && pc.supportsModules();

        this.pouchStorage = new ItemStackHandler(pouchSlots) {
            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return !PlateCarrierStorage.isContainerItemBlocked(stack);
            }

            @Override
            protected int getStackLimit(int slot, ItemStack stack) {
                return PlateCarrierStorage.getFastPouchLimitFor(stack);
            }

            @Override
            protected void onContentsChanged(int slot) {
                if (!suppressPersist) {
                    storageDirty = true;
                    persistAllStorage();
                }
            }
        };

        this.backpackStorage = new ItemStackHandler(Math.max(0, backpackSlots)) {
            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return !PlateCarrierStorage.isContainerItemBlocked(stack);
            }

            @Override
            protected void onContentsChanged(int slot) {
                if (!suppressPersist) {
                    storageDirty = true;
                    persistAllStorage();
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

        // 右侧战术面板内的随身弹匣/战术袋槽位（居中排布于 x=284 附近）
        int startX = 285 - (pouchSlots * 18) / 2;
        for (int i = 0; i < pouchSlots; i++) {
            this.addSlot(new SlotItemHandler(pouchStorage, i, startX + i * 18, 105) {
                @Override
                public int getMaxStackSize(ItemStack stack) {
                    return Math.min(super.getMaxStackSize(stack), PlateCarrierStorage.getFastPouchLimitFor(stack));
                }

                @Override
                public void setChanged() {
                    super.setChanged();
                    markStorageDirty();
                }
            });
        }

        // 背部突击背包槽位（4 列网格，位于右侧扩展面板 x=381, y=44）
        for (int i = 0; i < backpackSlots; i++) {
            int col = i % 4;
            int row = i / 4;
            this.addSlot(new SlotItemHandler(backpackStorage, i, 381 + col * 18, 44 + row * 18) {
                @Override
                public void setChanged() {
                    super.setChanged();
                    markStorageDirty();
                }
            });
        }

        // 右下角 9x4 玩家背包槽位（与 176px 标准宽匹配：x=204..366）
        addPlayerInventorySlots(playerInventory, 204, 140);
    }

    private static int resolveTotalStorageSlots(ItemStack stack) {
        return resolvePouchSlots(stack) + resolveBackpackSlots(stack);
    }

    private static int resolvePouchSlots(ItemStack stack) {
        return (stack.getItem() instanceof PlateCarrierItem pc)
                ? Math.max(0, pc.getPouchSlots())
                : 0;
    }

    private static int resolveBackpackSlots(ItemStack stack) {
        return (stack.getItem() instanceof PlateCarrierItem pc && pc.getBackpackSlots() > 0)
                ? pc.getBackpackSlots()
                : 0;
    }

    public ItemStack getHeldStack() {
        return getLiveHeldStack();
    }

    public int getPouchSlots() {
        return pouchSlots;
    }

    public int getBackpackSlots() {
        return backpackSlots;
    }

    public boolean supportsPlates() {
        return getHeldStack().getItem() instanceof PlateCarrierItem pc && pc.supportsPlates();
    }

    public boolean supportsModules() {
        return supportsModules;
    }

    @Override
    protected ItemStackHandler getStorageHandler() {
        return pouchStorage;
    }

    private void persistAllStorage() {
        persistStorage(pouchStorage);
    }

    @Override
    protected void reloadFromLiveStack(ItemStack live) {
        this.pouchStorage.deserializeNBT(
                PlateCarrierStorage.loadPouch(live, PlateCarrierStorage.TAG_CARRIER_POUCH, pouchSlots).serializeNBT()
        );
        if (backpackSlots > 0) {
            this.backpackStorage.deserializeNBT(
                    PlateCarrierStorage.loadPouch(live, PlateCarrierStorage.TAG_CARRIER_BACKPACK, backpackSlots).serializeNBT()
            );
        }
    }

    @Override
    protected void persistStorage(ItemStackHandler handler) {
        ItemStack live = getLiveHeldStack();
        if (live.isEmpty() || !(live.getItem() instanceof PlateCarrierItem)) {
            return;
        }
        PlateCarrierStorage.savePouch(live, PlateCarrierStorage.TAG_CARRIER_POUCH, pouchStorage);
        if (backpackSlots > 0) {
            PlateCarrierStorage.savePouch(live, PlateCarrierStorage.TAG_CARRIER_BACKPACK, backpackStorage);
        }
        syncBackIfEquipped(live);
        if (!ownerPlayer.level().isClientSide && ownerPlayer instanceof net.minecraft.server.level.ServerPlayer sp) {
            com.taczbastion.network.BastionNetwork.syncCarrierToClient(sp, containerId, getTarget(), live);
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = this.slots.get(index);
        ItemStack liveCarrier = getLiveHeldStack();
        if (liveCarrier.isEmpty()) {
            return ItemStack.EMPTY;
        }
        if (index >= containerSlotCount && slot.hasItem()) {
            ItemStack clicked = slot.getItem();
            // Shift-点击防弹插板或模块配件时，优先直接装入对应空槽位
            if (supportsPlates() && clicked.getItem() instanceof BallisticPlateItem) {
                if (PlateCarrierStorage.getPlate(liveCarrier, PlateCarrierStorage.SLOT_FRONT).isEmpty()) {
                    return quickInstallSingle(player, slot, clicked,
                            s -> PlateCarrierStorage.setPlate(liveCarrier, PlateCarrierStorage.SLOT_FRONT, s));
                }
                if (PlateCarrierStorage.getPlate(liveCarrier, PlateCarrierStorage.SLOT_BACK).isEmpty()) {
                    return quickInstallSingle(player, slot, clicked,
                            s -> PlateCarrierStorage.setPlate(liveCarrier, PlateCarrierStorage.SLOT_BACK, s));
                }
            } else if (supportsModules()
                    && liveCarrier.getItem() instanceof PlateCarrierItem pc
                    && pc.isCompatibleModule(clicked)
                    && clicked.getItem() instanceof ModularArmorPieceItem mod) {
                if (mod.getModuleType() == ModularArmorPieceItem.ModuleType.SHOULDER) {
                    int targetSlot = PlateCarrierStorage.getModule(liveCarrier, PlateCarrierStorage.MODULE_SHOULDER_LEFT).isEmpty()
                            ? PlateCarrierStorage.MODULE_SHOULDER_LEFT
                            : PlateCarrierStorage.MODULE_SHOULDER_RIGHT;
                    if (PlateCarrierStorage.getModule(liveCarrier, targetSlot).isEmpty()) {
                        return quickInstallSingle(player, slot, clicked,
                                s -> PlateCarrierStorage.setModule(liveCarrier, targetSlot, s));
                    }
                } else if (PlateCarrierStorage.getModule(liveCarrier, PlateCarrierStorage.MODULE_GROIN).isEmpty()) {
                    return quickInstallSingle(player, slot, clicked,
                            s -> PlateCarrierStorage.setModule(liveCarrier, PlateCarrierStorage.MODULE_GROIN, s));
                }
            }
        }
        return super.quickMoveStack(player, index);
    }

    private ItemStack quickInstallSingle(Player player, Slot slot, ItemStack clicked, java.util.function.Consumer<ItemStack> installer) {
        if (!player.level().isClientSide) {
            ItemStack one = clicked.copyWithCount(1);
            clicked.shrink(1);
            if (clicked.isEmpty()) {
                slot.set(ItemStack.EMPTY);
            } else {
                slot.setChanged();
            }
            installer.accept(one);
            syncBackIfEquipped(getLiveHeldStack());
            broadcastChanges();
            if (player instanceof net.minecraft.server.level.ServerPlayer sp) {
                com.taczbastion.network.BastionNetwork.syncCarrierToClient(sp, containerId, getTarget(), getLiveHeldStack());
            }
        }
        return ItemStack.EMPTY;
    }
}
