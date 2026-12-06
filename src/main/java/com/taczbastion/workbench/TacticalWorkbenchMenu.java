package com.taczbastion.workbench;

import com.taczbastion.registry.ModBlocks;
import com.taczbastion.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

/**
 * 战术制造台菜单容器（全画布目录 + 3D 预览，材料直接读取与消耗玩家背包）。
 */
public class TacticalWorkbenchMenu extends AbstractContainerMenu {
    private final BlockPos blockPos;
    private final WorkbenchStation station;
    private final ContainerLevelAccess access;

    public TacticalWorkbenchMenu(int containerId, Inventory playerInventory, FriendlyByteBuf extraData) {
        this(
                containerId,
                playerInventory,
                extraData.readBlockPos(),
                extraData.readEnum(WorkbenchStation.class),
                ContainerLevelAccess.NULL
        );
    }

    public TacticalWorkbenchMenu(
            int containerId,
            Inventory playerInventory,
            BlockPos blockPos,
            WorkbenchStation station,
            ContainerLevelAccess access
    ) {
        super(ModMenus.WORKBENCH.get(), containerId);
        this.blockPos = blockPos;
        this.station = station;
        this.access = access;

        // 挂载 36 个不可交互/不可渲染的隐藏背包同步槽位，保证在工作台界面内消耗或获物时主背包 9~35 格也能由原版容器链实时同步
        for (int i = 0; i < 36; i++) {
            this.addSlot(new Slot(playerInventory, i, -10000, -10000) {
                @Override
                public boolean isActive() {
                    return false;
                }

                @Override
                public boolean mayPlace(ItemStack stack) {
                    return false;
                }

                @Override
                public boolean mayPickup(Player player) {
                    return false;
                }
            });
        }
    }

    public BlockPos getBlockPos() {
        return blockPos;
    }

    public WorkbenchStation getStation() {
        return station;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (!player.level().isClientSide()
                && player.level().getBlockEntity(blockPos) instanceof TacticalWorkbenchBlockEntity be) {
            be.clearPreviewIfOwner(player.getUUID());
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        Block targetBlock = (station == WorkbenchStation.ORDNANCE)
                ? ModBlocks.ORDNANCE_WORKBENCH.get()
                : ModBlocks.ARMOR_WORKBENCH.get();
        return stillValid(access, player, targetBlock);
    }
}
