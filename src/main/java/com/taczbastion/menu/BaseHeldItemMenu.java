package com.taczbastion.menu;

import com.taczbastion.util.ArmorSlotHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.ItemStackHandler;

/**
 * Shared menu base for item-backed containers held in a player's hand or equipped in Curios/armor slots,
 * locking the active hotbar slot when held and handling standard Shift-click transfer.
 */
public abstract class BaseHeldItemMenu extends AbstractContainerMenu {
    public enum ContainerTarget {
        MAIN_HAND,
        OFF_HAND,
        EQUIPPED_CARRIER,
        EQUIPPED_CHEST_RIG,
        EQUIPPED_HELMET;

        public static ContainerTarget fromHand(InteractionHand hand) {
            return hand == InteractionHand.OFF_HAND ? OFF_HAND : MAIN_HAND;
        }
    }

    protected final ContainerTarget target;
    protected final Player ownerPlayer;
    protected final ItemStack heldStack;
    protected final Item expectedItem;
    protected final int lockedHotbarSlot;
    protected final int containerSlotCount;
    private final Class<? extends Item> expectedItemClass;
    protected boolean suppressPersist = false;
    protected boolean storageDirty = false;
    private boolean persistingSelf = false;

    protected BaseHeldItemMenu(
            MenuType<?> menuType,
            int containerId,
            Inventory playerInventory,
            InteractionHand hand,
            int containerSlotCount,
            Class<? extends Item> expectedItemClass
    ) {
        this(menuType, containerId, playerInventory, ContainerTarget.fromHand(hand), containerSlotCount, expectedItemClass);
    }

    protected BaseHeldItemMenu(
            MenuType<?> menuType,
            int containerId,
            Inventory playerInventory,
            ContainerTarget target,
            int containerSlotCount,
            Class<? extends Item> expectedItemClass
    ) {
        super(menuType, containerId);
        this.target = target;
        this.ownerPlayer = playerInventory.player;
        this.heldStack = resolveTargetStack(playerInventory.player, target);
        this.expectedItem = this.heldStack.getItem();
        this.lockedHotbarSlot = target == ContainerTarget.MAIN_HAND ? playerInventory.selected : -1;
        this.containerSlotCount = containerSlotCount;
        this.expectedItemClass = expectedItemClass;
    }

    public ContainerTarget getTarget() {
        return target;
    }

    public static ItemStack resolveTargetStack(Player player, ContainerTarget target) {
        return switch (target) {
            case MAIN_HAND -> player.getItemInHand(InteractionHand.MAIN_HAND);
            case OFF_HAND -> player.getItemInHand(InteractionHand.OFF_HAND);
            case EQUIPPED_CARRIER -> ArmorSlotHelper.getEquippedCarrier(player);
            case EQUIPPED_CHEST_RIG -> ArmorSlotHelper.getEquippedChestRig(player);
            case EQUIPPED_HELMET -> ArmorSlotHelper.getEquippedHelmet(player);
        };
    }

    /**
     * 始终返回目标槽位中最新的物品引用（防止客户端槽位网络包替换实例后读到旧副本）
     */
    public ItemStack getLiveHeldStack() {
        ItemStack current = resolveTargetStack(ownerPlayer, target);
        if (current.isEmpty() || !expectedItemClass.isInstance(current.getItem()) || current.getItem() != expectedItem) {
            return ItemStack.EMPTY;
        }
        if (!ownerPlayer.level().isClientSide && (target == ContainerTarget.MAIN_HAND || target == ContainerTarget.OFF_HAND)) {
            return current == this.heldStack ? current : ItemStack.EMPTY;
        }
        return current;
    }

    protected void syncBackIfEquipped(ItemStack live) {
        if (persistingSelf) {
            return;
        }
        persistingSelf = true;
        try {
            if (target == ContainerTarget.EQUIPPED_CARRIER) {
                ArmorSlotHelper.saveEquippedCarrier(ownerPlayer, live);
            } else if (target == ContainerTarget.EQUIPPED_CHEST_RIG) {
                ArmorSlotHelper.saveEquippedChestRig(ownerPlayer, live);
            } else if (target == ContainerTarget.EQUIPPED_HELMET) {
                ArmorSlotHelper.saveEquippedHelmet(ownerPlayer, live);
            }
        } finally {
            persistingSelf = false;
        }
    }

    public final void onExternalTargetUpdated(ContainerTarget updatedTarget, ItemStack updatedStack) {
        if (this.persistingSelf || this.target != updatedTarget) {
            return;
        }
        if (updatedStack.isEmpty() || !expectedItemClass.isInstance(updatedStack.getItem()) || updatedStack.getItem() != expectedItem) {
            return;
        }
        boolean prev = this.suppressPersist;
        this.suppressPersist = true;
        try {
            reloadFromLiveStack(updatedStack);
            this.storageDirty = false;
        } finally {
            this.suppressPersist = prev;
        }
    }

    protected void reloadFromLiveStack(ItemStack live) {
    }

    protected final void markStorageDirty() {
        if (!suppressPersist) {
            storageDirty = true;
            flushStorageIfDirty();
        }
    }

    public final void flushStorageIfDirty() {
        if (!suppressPersist && storageDirty && !persistingSelf && stillValid(ownerPlayer)) {
            persistingSelf = true;
            try {
                persistStorage(getStorageHandler());
                storageDirty = false;
            } finally {
                persistingSelf = false;
            }
        }
    }

    protected void addPlayerInventorySlots(Inventory playerInventory, int leftX, int topY) {
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInventory, col + row * 9 + 9, leftX + col * 18, topY + row * 18));
            }
        }

        int hotbarY = topY + 58;
        for (int col = 0; col < 9; col++) {
            final int slotIndex = col;
            this.addSlot(new Slot(playerInventory, col, leftX + col * 18, hotbarY) {
                @Override
                public boolean mayPickup(Player player) {
                    return slotIndex != lockedHotbarSlot;
                }

                @Override
                public boolean mayPlace(ItemStack stack) {
                    return slotIndex != lockedHotbarSlot;
                }
            });
        }
    }

    private boolean isLockedHotbarMenuSlot(int slotId) {
        if (target != ContainerTarget.MAIN_HAND || lockedHotbarSlot < 0 || slotId < 0 || slotId >= this.slots.size()) {
            return false;
        }
        Slot slot = this.slots.get(slotId);
        return slot.container == ownerPlayer.getInventory() && slot.getContainerSlot() == lockedHotbarSlot;
    }

    @Override
    public boolean canDragTo(Slot slot) {
        if (target == ContainerTarget.MAIN_HAND && lockedHotbarSlot >= 0
                && slot.container == ownerPlayer.getInventory() && slot.getContainerSlot() == lockedHotbarSlot) {
            return false;
        }
        return super.canDragTo(slot);
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (isLockedHotbarMenuSlot(slotId)) {
            return;
        }
        if (clickType == ClickType.SWAP) {
            if (target == ContainerTarget.MAIN_HAND && lockedHotbarSlot >= 0 && button == lockedHotbarSlot) {
                return;
            }
            if (target == ContainerTarget.OFF_HAND && button == 40) {
                return;
            }
        }
        super.clicked(slotId, button, clickType, player);
        flushStorageIfDirty();
    }

    protected abstract ItemStackHandler getStorageHandler();

    protected abstract void persistStorage(ItemStackHandler handler);

    @Override
    public boolean stillValid(Player player) {
        ItemStack current = resolveTargetStack(player, target);
        if (current.isEmpty() || !expectedItemClass.isInstance(current.getItem()) || current.getItem() != expectedItem) {
            return false;
        }
        if (!player.level().isClientSide && (target == ContainerTarget.MAIN_HAND || target == ContainerTarget.OFF_HAND)) {
            return current == this.heldStack;
        }
        return true;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (storageDirty && stillValid(player)) {
            persistStorage(getStorageHandler());
            storageDirty = false;
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }

        ItemStack stackInSlot = slot.getItem();
        ItemStack copy = stackInSlot.copy();

        if (index < containerSlotCount) {
            if (!this.moveItemStackToRespectingSlotLimit(stackInSlot, containerSlotCount, this.slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else if (!this.moveItemStackToRespectingSlotLimit(stackInSlot, 0, containerSlotCount, false)) {
            return ItemStack.EMPTY;
        }

        if (stackInSlot.isEmpty()) {
            slot.set(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        flushStorageIfDirty();
        return copy;
    }

    protected boolean moveItemStackToRespectingSlotLimit(ItemStack stack, int startIndex, int endIndex, boolean reverseDirection) {
        boolean moved = false;
        int i = reverseDirection ? endIndex - 1 : startIndex;
        if (stack.isStackable()) {
            while (!stack.isEmpty() && (reverseDirection ? i >= startIndex : i < endIndex)) {
                Slot targetSlot = this.slots.get(i);
                ItemStack existing = targetSlot.getItem();
                if (!existing.isEmpty() && ItemStack.isSameItemSameTags(stack, existing) && targetSlot.mayPlace(stack)) {
                    int maxSize = Math.min(targetSlot.getMaxStackSize(stack), stack.getMaxStackSize());
                    int combined = existing.getCount() + stack.getCount();
                    if (combined <= maxSize) {
                        stack.setCount(0);
                        existing.setCount(combined);
                        targetSlot.setChanged();
                        moved = true;
                    } else if (existing.getCount() < maxSize) {
                        stack.shrink(maxSize - existing.getCount());
                        existing.setCount(maxSize);
                        targetSlot.setChanged();
                        moved = true;
                    }
                }
                i += reverseDirection ? -1 : 1;
            }
        }

        if (!stack.isEmpty()) {
            i = reverseDirection ? endIndex - 1 : startIndex;
            while (reverseDirection ? i >= startIndex : i < endIndex) {
                Slot targetSlot = this.slots.get(i);
                ItemStack existing = targetSlot.getItem();
                if (existing.isEmpty() && targetSlot.mayPlace(stack)) {
                    int limit = targetSlot.getMaxStackSize(stack);
                    if (stack.getCount() > limit) {
                        targetSlot.setByPlayer(stack.split(limit));
                    } else {
                        targetSlot.setByPlayer(stack.split(stack.getCount()));
                    }
                    targetSlot.setChanged();
                    moved = true;
                    break;
                }
                i += reverseDirection ? -1 : 1;
            }
        }
        return moved;
    }
}
