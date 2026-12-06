package com.taczbastion.workbench;

import com.taczbastion.network.BastionNetwork;
import com.taczbastion.registry.ModBlocks;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * 战术制造台方块实体：提供菜单、2×1 多格裁剪包围盒及瞬态桌面 3D 预览状态同步。
 */
public class TacticalWorkbenchBlockEntity extends BlockEntity implements MenuProvider {
    private static final String TAG_PREVIEW_ITEM = "PreviewItem";
    private static final String TAG_PREVIEW_YAW = "PreviewYaw";
    private static final String TAG_PREVIEW_PITCH = "PreviewPitch";

    private ItemStack previewStack = ItemStack.EMPTY;
    private float previewYaw = -22.0F;
    private float previewPitch = 0.0F;
    @Nullable
    private UUID previewOwner = null;
    private long clientPreviewChangedMs = 0L;
    private long clientCraftPulseMs = 0L;

    public TacticalWorkbenchBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.TACTICAL_WORKBENCH_BE.get(), pos, state);
    }

    public ItemStack getPreviewStack() {
        return previewStack;
    }

    public float getPreviewYaw() {
        return previewYaw;
    }

    public float getPreviewPitch() {
        return previewPitch;
    }

    public long getClientPreviewChangedMs() {
        return clientPreviewChangedMs;
    }

    public long getClientCraftPulseMs() {
        return clientCraftPulseMs;
    }

    public void updatePreviewFromPlayer(UUID owner, ItemStack stack, float yaw, float pitch) {
        this.previewStack = stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1);
        this.previewOwner = this.previewStack.isEmpty() ? null : owner;
        this.previewYaw = yaw;
        this.previewPitch = pitch;
        if (this.level != null && !this.level.isClientSide()) {
            BastionNetwork.broadcastWorkbenchPreview(
                    this.level, this.worldPosition, this.previewStack, this.previewYaw, this.previewPitch, false);
        }
    }

    public void triggerCraftPulse() {
        if (this.level != null && !this.level.isClientSide() && !this.previewStack.isEmpty()) {
            BastionNetwork.broadcastWorkbenchPreview(
                    this.level, this.worldPosition, this.previewStack, this.previewYaw, this.previewPitch, true);
        }
    }

    public void clearPreviewIfOwner(@Nullable UUID playerId) {
        if (playerId != null && playerId.equals(this.previewOwner)) {
            this.previewOwner = null;
            this.previewStack = ItemStack.EMPTY;
            if (this.level != null && !this.level.isClientSide()) {
                BastionNetwork.broadcastWorkbenchPreview(
                        this.level, this.worldPosition, ItemStack.EMPTY, this.previewYaw, this.previewPitch, false);
            }
        }
    }

    public void applySyncedPreview(ItemStack stack, float yaw, float pitch, boolean craftPulse) {
        ItemStack normalized = stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1);
        boolean itemChanged = normalized.isEmpty() != this.previewStack.isEmpty()
                || (!normalized.isEmpty() && !ItemStack.isSameItemSameTags(this.previewStack, normalized));
        this.previewStack = normalized;
        this.previewYaw = yaw;
        this.previewPitch = pitch;
        long now = Util.getMillis();
        if (itemChanged) {
            this.clientPreviewChangedMs = now;
        }
        if (craftPulse) {
            this.clientCraftPulseMs = now;
        }
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = super.getUpdateTag();
        if (!this.previewStack.isEmpty()) {
            tag.put(TAG_PREVIEW_ITEM, this.previewStack.save(new CompoundTag()));
            tag.putFloat(TAG_PREVIEW_YAW, this.previewYaw);
            tag.putFloat(TAG_PREVIEW_PITCH, this.previewPitch);
        }
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag) {
        super.handleUpdateTag(tag);
        if (tag.contains(TAG_PREVIEW_ITEM, Tag.TAG_COMPOUND)) {
            this.previewStack = ItemStack.of(tag.getCompound(TAG_PREVIEW_ITEM));
            this.previewYaw = tag.getFloat(TAG_PREVIEW_YAW);
            this.previewPitch = tag.getFloat(TAG_PREVIEW_PITCH);
            this.clientPreviewChangedMs = Util.getMillis();
        } else {
            this.previewStack = ItemStack.EMPTY;
        }
    }

    public WorkbenchStation getStation() {
        return (getBlockState().getBlock() instanceof OrdnanceWorkbenchBlock)
                ? WorkbenchStation.ORDNANCE
                : WorkbenchStation.ARMOR;
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable(getStation().titleKey());
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        ContainerLevelAccess access = level != null
                ? ContainerLevelAccess.create(level, worldPosition)
                : ContainerLevelAccess.NULL;
        return new TacticalWorkbenchMenu(containerId, playerInventory, worldPosition, getStation(), access);
    }

    @Override
    public AABB getRenderBoundingBox() {
        BlockState state = getBlockState();
        if (state.getBlock() instanceof ArmorWorkbenchBlock && state.hasProperty(ArmorWorkbenchBlock.FACING)) {
            Direction facing = state.getValue(ArmorWorkbenchBlock.FACING);
            BlockPos auxPos = worldPosition.relative(ArmorWorkbenchBlock.getAuxDirection(facing));
            return new AABB(worldPosition).minmax(new AABB(auxPos)).expandTowards(0.0D, 0.65D, 0.0D);
        }
        return new AABB(worldPosition).expandTowards(0.0D, 0.55D, 0.0D);
    }
}
