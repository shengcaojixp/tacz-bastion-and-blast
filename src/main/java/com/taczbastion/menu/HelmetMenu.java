package com.taczbastion.menu;

import com.taczbastion.item.FlagPatchItem;
import com.taczbastion.item.HelmetModuleItem;
import com.taczbastion.item.HelmetModuleSpec;
import com.taczbastion.item.HelmetStorage;
import com.taczbastion.item.TacticalHelmetItem;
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
 * 战术头盔 3D 模块化改装菜单：
 * 0: 前额 NVG / 护目镜
 * 1: 左侧导轨（阅读灯/盔灯）
 * 2: 导轨通讯耳罩/耳机
 * 3: 顶部 IR 频闪 / 后脑配重电池包
 * 4: 侧面魔术贴章（FlagPatchItem）
 * 5: 重型防弹面罩 / 额甲
 */
public class HelmetMenu extends BaseHeldItemMenu {
    private final ItemStackHandler moduleStorage;
    private final String helmetModelKey;
    private final boolean supportsRailModules;
    private final boolean supportsVisor;
    private final int allowedSlotMask;

    public HelmetMenu(int containerId, Inventory playerInventory, FriendlyByteBuf buf) {
        this(containerId, playerInventory, buf.readEnum(ContainerTarget.class));
    }

    public HelmetMenu(int containerId, Inventory playerInventory, InteractionHand hand) {
        this(containerId, playerInventory, ContainerTarget.fromHand(hand));
    }

    public HelmetMenu(int containerId, Inventory playerInventory, ContainerTarget target) {
        super(ModMenus.HELMET.get(), containerId, playerInventory, target, HelmetStorage.TOTAL_SLOTS, TacticalHelmetItem.class);
        if (this.heldStack.getItem() instanceof TacticalHelmetItem helmet) {
            this.helmetModelKey = helmet.getModelKey();
            this.supportsRailModules = helmet.supportsRailModules();
            this.supportsVisor = helmet.supportsVisor() && !helmet.hasBuiltInVisor();
            int mask = 0;
            for (int i = 0; i < HelmetStorage.TOTAL_SLOTS; i++) {
                if (helmet.supportsSlot(i)) {
                    mask |= (1 << i);
                }
            }
            this.allowedSlotMask = mask;
        } else {
            this.helmetModelKey = "";
            this.supportsRailModules = false;
            this.supportsVisor = false;
            this.allowedSlotMask = 0;
        }

        this.moduleStorage = new ItemStackHandler(HelmetStorage.TOTAL_SLOTS) {
            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return canPlaceInHelmetSlot(slot, stack);
            }

            @Override
            protected void onContentsChanged(int slot) {
                if (!suppressPersist) {
                    storageDirty = true;
                    persistStorage(this);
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

        // 右侧上方 8 个模块化槽位（紧凑 2 行 × 4 列卡片槽位）
        // Row 0: 0=NVG, 1=左轨, 6=右轨, 5=面罩
        // Row 1: 2=耳机, 3=频闪, 7=配重, 4=贴章
        int[] slotX = {204, 249, 204, 249, 339, 339, 294, 294};
        int[] slotY = {27, 27, 51, 51, 51, 27, 27, 51};
        for (int i = 0; i < HelmetStorage.TOTAL_SLOTS; i++) {
            final int slotIdx = i;
            this.addSlot(new SlotItemHandler(moduleStorage, i, slotX[i], slotY[i]) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return canPlaceInHelmetSlot(slotIdx, stack);
                }
            });
        }

        // 玩家背包与快捷栏（居中对齐右侧 180px 面板）
        addPlayerInventorySlots(playerInventory, 209, 156);
    }

    public boolean supportsRailModules() {
        return supportsRailModules;
    }

    public boolean supportsVisor() {
        return supportsVisor;
    }

    public boolean supportsSlot(int slot) {
        return slot >= 0 && slot < HelmetStorage.TOTAL_SLOTS && (allowedSlotMask & (1 << slot)) != 0;
    }

    public boolean canPlaceInHelmetSlot(int slot, ItemStack stack) {
        if (stack.isEmpty() || !supportsSlot(slot)) {
            return false;
        }
        if (slot == HelmetStorage.SLOT_PATCH) {
            return stack.getItem() instanceof FlagPatchItem;
        }
        if (!(stack.getItem() instanceof HelmetModuleItem mod)) {
            return false;
        }
        HelmetModuleSpec spec = HelmetModuleSpec.of(mod.getModelKey());
        if (spec != null && !spec.isCompatibleWithHelmet(this.helmetModelKey)) {
            return false;
        }
        return switch (slot) {
            case HelmetStorage.SLOT_NVG -> mod.getSlotType() == HelmetModuleItem.SlotType.NVG
                    && (!isNvgModule(stack)
                    || moduleStorage.getStackInSlot(HelmetStorage.SLOT_VISOR).isEmpty()
                    || canCoexistWithNvg(moduleStorage.getStackInSlot(HelmetStorage.SLOT_VISOR)));
            case HelmetStorage.SLOT_LEFT_RAIL, HelmetStorage.SLOT_RIGHT_RAIL ->
                    mod.getSlotType() == HelmetModuleItem.SlotType.LEFT_RAIL;
            case HelmetStorage.SLOT_HEADSET -> mod.getSlotType() == HelmetModuleItem.SlotType.HEADSET;
            case HelmetStorage.SLOT_TOP_STROBE -> mod.getSlotType() == HelmetModuleItem.SlotType.TOP_STROBE;
            case HelmetStorage.SLOT_COUNTERWEIGHT -> mod.getSlotType() == HelmetModuleItem.SlotType.COUNTERWEIGHT;
            case HelmetStorage.SLOT_VISOR -> mod.getSlotType() == HelmetModuleItem.SlotType.VISOR
                    && (canCoexistWithNvg(stack) || !isNvgModule(moduleStorage.getStackInSlot(HelmetStorage.SLOT_NVG)));
            default -> false;
        };
    }

    public static boolean isLowerMandible(ItemStack stack) {
        HelmetModuleSpec spec = HelmetModuleSpec.of(stack);
        return spec != null && spec.visorCoverage() == HelmetModuleSpec.VisorCoverage.LOWER_MANDIBLE;
    }

    public static boolean isGasMask(ItemStack stack) {
        HelmetModuleSpec spec = HelmetModuleSpec.of(stack);
        return spec != null && spec.isGasMask();
    }

    public static boolean canCoexistWithNvg(ItemStack stack) {
        return isLowerMandible(stack) || isGasMask(stack);
    }

    public static final String LOCK_NVG_ALLOWS_MANDIBLE_ONLY = "gui.tacz_bnb.helmet_refit.lock.nvg_allows_mandible_only";

    public boolean isSlotHardLocked(int slot) {
        String reason = getSlotLockReasonKey(slot);
        return reason != null && !LOCK_NVG_ALLOWS_MANDIBLE_ONLY.equals(reason);
    }

    public @org.jetbrains.annotations.Nullable String getSlotLockReasonKey(int slot) {
        if (!supportsSlot(slot)) {
            return "gui.tacz_bnb.helmet_refit.lock.unsupported";
        }
        if (slot == HelmetStorage.SLOT_NVG) {
            ItemStack visor = moduleStorage.getStackInSlot(HelmetStorage.SLOT_VISOR);
            if (!visor.isEmpty() && !canCoexistWithNvg(visor)) {
                return "gui.tacz_bnb.helmet_refit.lock.visor_blocks_nvg";
            }
        }
        if (slot == HelmetStorage.SLOT_VISOR && isNvgModule(moduleStorage.getStackInSlot(HelmetStorage.SLOT_NVG))) {
            return LOCK_NVG_ALLOWS_MANDIBLE_ONLY;
        }
        return null;
    }

    private static boolean isNvgModule(ItemStack stack) {
        return stack.getItem() instanceof HelmetModuleItem mod
                && mod.getSlotType() == HelmetModuleItem.SlotType.NVG
                && mod.getModelKey().contains("nvg");
    }

    @Override
    protected ItemStackHandler getStorageHandler() {
        return moduleStorage;
    }

    @Override
    protected void reloadFromLiveStack(ItemStack live) {
        this.moduleStorage.deserializeNBT(HelmetStorage.loadHandler(live).serializeNBT());
    }

    @Override
    protected void persistStorage(ItemStackHandler handler) {
        ItemStack live = getLiveHeldStack();
        if (!live.isEmpty() && live.getItem() instanceof TacticalHelmetItem) {
            HelmetStorage.saveHandler(live, handler);
            syncBackIfEquipped(live);
            if (!ownerPlayer.level().isClientSide && ownerPlayer instanceof ServerPlayer sp) {
                BastionNetwork.syncCarrierToClient(sp, this.containerId, this.target, live);
            }
        }
    }
}
