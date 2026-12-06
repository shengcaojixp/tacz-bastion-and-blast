package com.taczbastion.item;

import com.taczbastion.BastionConfig;
import com.taczbastion.blast.GrenadeItem;
import com.taczbastion.blast.OrdnanceCrateBlockItem;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.ItemStackHandler;

/**
 * 防弹衣插板、附属弹匣/携行袋与按部位动态破损数据存取工具：
 * 1. 读写前/后两块插板（0=前板，1=后板）；
 * 2. 读写防弹衣与弹挂携行袋物品及格位填充位掩码（驱动外观鼓包与干瘪状态）；
 * 3. 每当耐久跨过 25% 检查点（75%、50%、25%、0%）时，在具体中弹网格点记录一处破损位掩码（正面九宫格、背面九宫格、头盔六区）。
 */
public final class PlateCarrierStorage {
    public static final int SLOT_FRONT = 0;
    public static final int SLOT_BACK = 1;
    public static final int SLOT_COUNT = 2;

    public static final int MODULE_SHOULDER_LEFT = 0;
    public static final int MODULE_GROIN = 1;
    public static final int MODULE_SHOULDER_RIGHT = 2;
    public static final int MODULE_SLOT_COUNT = 3;

    public static final int TORSO_SCAR_COUNT = 9;
    public static final int HELMET_SCAR_COUNT = 6;

    private static final String TAG_PLATES = "BastionPlates";
    public static final String TAG_MODULES = "BastionModules";
    public static final String TAG_FLAG_PATCH = "BastionFlagPatch";
    public static final String TAG_CARRIER_POUCH = "BastionCarrierPouch";
    public static final String TAG_CARRIER_BACKPACK = "BastionCarrierBackpack";
    public static final String TAG_RIG_POUCH = "BastionPouch";
    public static final String TAG_PLATE_SCARS = "BastionPlateScars";
    public static final String TAG_FRONT_SCARS = "BastionFrontScars";
    public static final String TAG_BACK_SCARS = "BastionBackScars";
    public static final String TAG_HELMET_SCARS = "BastionHelmetScars";
    public static final String TAG_HIT_DECALS = "BastionHitDecals";
    private static final String TAG_FRONT_SOFT_WEAR = "BastionFrontSoftWear";
    private static final String TAG_BACK_SOFT_WEAR = "BastionBackSoftWear";
    private static final int MAX_HIT_DECALS = 8;

    private PlateCarrierStorage() {
    }

    public static ItemStackHandler load(ItemStack carrierStack) {
        ItemStackHandler handler = new ItemStackHandler(SLOT_COUNT) {
            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return stack.getItem() instanceof BallisticPlateItem;
            }

            @Override
            public int getSlotLimit(int slot) {
                return 1;
            }
        };
        CompoundTag tag = carrierStack.getTag();
        if (tag != null && tag.contains(TAG_PLATES, Tag.TAG_COMPOUND)) {
            handler.deserializeNBT(tag.getCompound(TAG_PLATES));
        }
        return handler;
    }

    public static void save(ItemStack carrierStack, ItemStackHandler handler) {
        carrierStack.getOrCreateTag().put(TAG_PLATES, handler.serializeNBT());
    }

    public static int getFastPouchLimitFor(ItemStack stack) {
        if (stack.isEmpty()) {
            return 64;
        }
        int itemMax = Math.max(1, stack.getMaxStackSize());
        if (stack.getItem() instanceof GrenadeItem) {
            int cap = BastionConfig.getFastPouchGrenadeLimit();
            return cap > 0 ? Math.min(itemMax, cap) : itemMax;
        }
        return itemMax;
    }

    public static boolean isContainerItemBlocked(ItemStack stack) {
        return stack.getItem() instanceof ChestRigItem
                || stack.getItem() instanceof PlateCarrierItem
                || stack.getItem() instanceof OrdnanceCrateBlockItem;
    }

    public static ItemStackHandler loadPouch(ItemStack containerStack, String nbtKey, int pouchSlots) {
        boolean isFastPouch = TAG_CARRIER_POUCH.equals(nbtKey) || TAG_RIG_POUCH.equals(nbtKey);
        ItemStackHandler handler = new ItemStackHandler(pouchSlots) {
            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                // 禁止套娃：不能把防弹衣、弹挂或军用补给箱放进随身弹匣/携行袋
                return !isContainerItemBlocked(stack);
            }

            @Override
            protected int getStackLimit(int slot, ItemStack stack) {
                return isFastPouch ? getFastPouchLimitFor(stack) : super.getStackLimit(slot, stack);
            }
        };
        CompoundTag tag = containerStack.getTag();
        if (tag != null && tag.contains(nbtKey, Tag.TAG_COMPOUND)) {
            handler.deserializeNBT(tag.getCompound(nbtKey));
        }
        return handler;
    }

    public static void savePouch(ItemStack containerStack, String nbtKey, ItemStackHandler handler) {
        containerStack.getOrCreateTag().put(nbtKey, handler.serializeNBT());
    }

    /**
     * 零分配扫描携行袋/弹匣袋 NBT，返回各格位是否非空的位掩码（bit i=1 表示第 i 格有物品）
     */
    public static int getPouchFillMask(ItemStack containerStack, String nbtKey, int pouchSlots) {
        CompoundTag root = containerStack.getTag();
        if (root == null || !root.contains(nbtKey, Tag.TAG_COMPOUND)) {
            return 0;
        }
        CompoundTag pouchTag = root.getCompound(nbtKey);
        if (!pouchTag.contains("Items", Tag.TAG_LIST)) {
            return 0;
        }
        ListTag items = pouchTag.getList("Items", Tag.TAG_COMPOUND);
        int mask = 0;
        for (int i = 0; i < items.size(); i++) {
            CompoundTag entry = items.getCompound(i);
            int slot = entry.getByte("Slot") & 255;
            if (slot < pouchSlots && entry.getByte("Count") > 0) {
                mask |= (1 << slot);
            }
        }
        return mask;
    }

    public static int getCarrierPouchFillMask(ItemStack carrierStack) {
        int slots = (carrierStack.getItem() instanceof PlateCarrierItem pc) ? pc.getPouchSlots() : 0;
        return slots > 0 ? getPouchFillMask(carrierStack, TAG_CARRIER_POUCH, slots) : 0;
    }

    public static int getCarrierBackpackFilledCount(ItemStack carrierStack) {
        int slots = (carrierStack.getItem() instanceof PlateCarrierItem pc) ? pc.getBackpackSlots() : 0;
        return slots > 0 ? Integer.bitCount(getPouchFillMask(carrierStack, TAG_CARRIER_BACKPACK, slots)) : 0;
    }

    public static int getRigPouchFillMask(ItemStack rigStack) {
        int slots = ChestRigItem.getPouchSlots(rigStack);
        return getPouchFillMask(rigStack, TAG_RIG_POUCH, slots);
    }

    public static ItemStack getPlate(ItemStack carrierStack, int slot) {
        return load(carrierStack).getStackInSlot(slot);
    }

    public static boolean hasPlate(ItemStack carrierStack, int slot) {
        return !getPlate(carrierStack, slot).isEmpty();
    }

    public static void setPlate(ItemStack carrierStack, int slot, ItemStack plateStack) {
        ItemStackHandler handler = load(carrierStack);
        handler.setStackInSlot(slot, plateStack);
        save(carrierStack, handler);
    }

    public static ItemStackHandler loadModules(ItemStack carrierStack) {
        ItemStackHandler handler = new ItemStackHandler(MODULE_SLOT_COUNT) {
            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                if (!(stack.getItem() instanceof ModularArmorPieceItem mod)) {
                    return false;
                }
                return ((slot == MODULE_SHOULDER_LEFT || slot == MODULE_SHOULDER_RIGHT)
                        && mod.getModuleType() == ModularArmorPieceItem.ModuleType.SHOULDER)
                        || (slot == MODULE_GROIN && mod.getModuleType() == ModularArmorPieceItem.ModuleType.GROIN);
            }

            @Override
            public int getSlotLimit(int slot) {
                return 1;
            }
        };
        CompoundTag tag = carrierStack.getTag();
        if (tag != null && tag.contains(TAG_MODULES, Tag.TAG_COMPOUND)) {
            handler.deserializeNBT(tag.getCompound(TAG_MODULES));
            ensureMinSlots(handler, MODULE_SLOT_COUNT);
        }
        return handler;
    }

    private static void ensureMinSlots(ItemStackHandler handler, int minSlots) {
        if (handler.getSlots() >= minSlots) {
            return;
        }
        ItemStack[] existing = new ItemStack[handler.getSlots()];
        for (int i = 0; i < existing.length; i++) {
            existing[i] = handler.getStackInSlot(i);
        }
        handler.setSize(minSlots);
        for (int i = 0; i < existing.length; i++) {
            handler.setStackInSlot(i, existing[i]);
        }
    }

    public static void saveModules(ItemStack carrierStack, ItemStackHandler handler) {
        carrierStack.getOrCreateTag().put(TAG_MODULES, handler.serializeNBT());
    }

    public static ItemStack getModule(ItemStack carrierStack, int moduleSlot) {
        return loadModules(carrierStack).getStackInSlot(moduleSlot);
    }

    public static void setModule(ItemStack carrierStack, int moduleSlot, ItemStack moduleStack) {
        ItemStackHandler handler = loadModules(carrierStack);
        handler.setStackInSlot(moduleSlot, moduleStack);
        saveModules(carrierStack, handler);
    }

    public static boolean hasLeftShoulderModule(ItemStack carrierStack) {
        return (getPouchFillMask(carrierStack, TAG_MODULES, MODULE_SLOT_COUNT) & (1 << MODULE_SHOULDER_LEFT)) != 0;
    }

    public static boolean hasRightShoulderModule(ItemStack carrierStack) {
        return (getPouchFillMask(carrierStack, TAG_MODULES, MODULE_SLOT_COUNT) & (1 << MODULE_SHOULDER_RIGHT)) != 0;
    }

    public static boolean hasGroinModule(ItemStack carrierStack) {
        return (getPouchFillMask(carrierStack, TAG_MODULES, MODULE_SLOT_COUNT) & (1 << MODULE_GROIN)) != 0;
    }

    public static ItemStack getFlagPatch(ItemStack carrierStack) {
        CompoundTag tag = carrierStack.getTag();
        if (tag == null || !tag.contains(TAG_FLAG_PATCH, Tag.TAG_COMPOUND)) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = ItemStack.of(tag.getCompound(TAG_FLAG_PATCH));
        return stack.getItem() instanceof FlagPatchItem ? stack : ItemStack.EMPTY;
    }

    public static boolean hasFlagPatch(ItemStack carrierStack) {
        return !getFlagPatch(carrierStack).isEmpty();
    }

    public static void setFlagPatch(ItemStack carrierStack, ItemStack patchStack) {
        if (patchStack.isEmpty()) {
            CompoundTag tag = carrierStack.getTag();
            if (tag != null) {
                tag.remove(TAG_FLAG_PATCH);
            }
            return;
        }
        CompoundTag saved = new CompoundTag();
        patchStack.copyWithCount(1).save(saved);
        carrierStack.getOrCreateTag().put(TAG_FLAG_PATCH, saved);
    }

    /**
     * 计算剩余耐久处于第几档 25% 破损检查点：0(>75%), 1(<=75%), 2(<=50%), 3(<=25%), 4(0%)
     */
    public static int getQuarterWearStep(int damageValue, int maxDamage) {
        if (maxDamage <= 0 || damageValue <= 0) {
            return 0;
        }
        if (damageValue >= maxDamage) {
            return 4;
        }
        float remaining = 1.0f - (float) damageValue / (float) maxDamage;
        if (remaining > 0.75f) {
            return 0;
        }
        if (remaining > 0.50f) {
            return 1;
        }
        if (remaining > 0.25f) {
            return 2;
        }
        return 3;
    }

    /**
     * 当这次打击使耐久跨过 25% 检查点时，把弹痕刻到本次命中的具体部位格子；若该格已破，则扩散到最近的完好相邻格
     */
    public static void recordHitScar(ItemStack stack, String nbtKey, int preferredIdx, int maxSpots, int stepsCrossed) {
        if (stack.isEmpty() || stepsCrossed <= 0 || maxSpots <= 0) {
            return;
        }
        CompoundTag tag = stack.getOrCreateTag();
        int mask = tag.getInt(nbtKey);
        int clampedPref = Math.max(0, Math.min(maxSpots - 1, preferredIdx));

        for (int n = 0; n < stepsCrossed; n++) {
            int chosen = findNearestUnsetSpot(mask, clampedPref, maxSpots);
            if (chosen >= 0) {
                mask |= (1 << chosen);
            }
        }
        tag.putInt(nbtKey, mask);
    }

    private static int findNearestUnsetSpot(int mask, int preferredIdx, int maxSpots) {
        if ((mask & (1 << preferredIdx)) == 0) {
            return preferredIdx;
        }
        if (maxSpots == TORSO_SCAR_COUNT) {
            int prefRow = preferredIdx / 3;
            int prefCol = preferredIdx % 3;
            int best = -1;
            int bestDist = Integer.MAX_VALUE;
            for (int idx = 0; idx < TORSO_SCAR_COUNT; idx++) {
                if ((mask & (1 << idx)) != 0) {
                    continue;
                }
                int dist = Math.abs(idx / 3 - prefRow) + Math.abs(idx % 3 - prefCol);
                if (dist < bestDist) {
                    bestDist = dist;
                    best = idx;
                }
            }
            return best;
        }
        for (int offset = 1; offset < maxSpots; offset++) {
            int idx = (preferredIdx + offset) % maxSpots;
            if ((mask & (1 << idx)) == 0) {
                return idx;
            }
        }
        return -1;
    }

    public static int getScarsMask(ItemStack stack, String nbtKey) {
        if (stack.isEmpty()) {
            return 0;
        }
        // 物品满耐久或被铁砧修好时自动清除战损痕迹
        if (stack.isDamageableItem() && stack.getDamageValue() <= 0) {
            return 0;
        }
        CompoundTag tag = stack.getTag();
        return tag == null ? 0 : tag.getInt(nbtKey);
    }

    /**
     * 获取防弹衣正面/背面当前应当展示的 9 位破损位掩码（插板自身弹痕 | 软甲内衬该面弹痕）
     */
    public static int getCarrierSideScarsMask(ItemStack carrierStack, int slot) {
        if (carrierStack.isEmpty()) {
            return 0;
        }
        String carrierKey = (slot == SLOT_FRONT) ? TAG_FRONT_SCARS : TAG_BACK_SCARS;
        int carrierMask = getScarsMask(carrierStack, carrierKey);

        ItemStack plate = getPlate(carrierStack, slot);
        int plateMask = getScarsMask(plate, TAG_PLATE_SCARS);
        // 若旧物品未带位掩码但已有耐久损耗（例如指令修改耐久），按 25% 检查点兜底补齐默认中心弹痕
        if (plateMask == 0 && !plate.isEmpty() && plate.isDamageableItem()) {
            int steps = getQuarterWearStep(plate.getDamageValue(), plate.getMaxDamage());
            int[] fallbackOrder = {4, 1, 7, 3};
            for (int i = 0; i < Math.min(steps, fallbackOrder.length); i++) {
                plateMask |= (1 << fallbackOrder[i]);
            }
        }
        return (carrierMask | plateMask) & 0x1FF;
    }

    public static int getHelmetScarsMask(ItemStack helmetStack) {
        int mask = getScarsMask(helmetStack, TAG_HELMET_SCARS);
        if (mask == 0 && !helmetStack.isEmpty() && helmetStack.isDamageableItem()) {
            int steps = getQuarterWearStep(helmetStack.getDamageValue(), helmetStack.getMaxDamage());
            int[] fallbackOrder = {1, 0, 2, 5};
            for (int i = 0; i < Math.min(steps, fallbackOrder.length); i++) {
                mask |= (1 << fallbackOrder[i]);
            }
        }
        return mask & 0x3F;
    }

    public static final int DECAL_SIDE_BACK = 0;
    public static final int DECAL_SIDE_FRONT = 1;
    public static final int DECAL_SIDE_LEFT = 2;
    public static final int DECAL_SIDE_RIGHT = 3;

    public static int packHitDecal(boolean frontHit, float normX, float normY, int rotByte) {
        return packHitDecal(frontHit ? DECAL_SIDE_FRONT : DECAL_SIDE_BACK, normX, normY, rotByte);
    }

    public static int packHitDecal(int side, float normX, float normY, int rotByte) {
        int xByte = Math.max(0, Math.min(255, Math.round(normX * 255.0F)));
        int yByte = Math.max(0, Math.min(255, Math.round(normY * 255.0F)));
        int rByte = rotByte & 0xFF;
        int sideLow = side & 1;
        int sideHigh = (side >>> 1) & 1;
        return sideLow | (xByte << 1) | (yByte << 9) | (rByte << 17) | (sideHigh << 25);
    }

    public static boolean isDecalFront(int packed) {
        return (packed & 1) != 0;
    }

    public static int getDecalSide(int packed) {
        return (packed & 1) | (((packed >>> 25) & 1) << 1);
    }

    public static float getDecalNormX(int packed) {
        return ((packed >>> 1) & 0xFF) / 255.0F;
    }

    public static float getDecalNormY(int packed) {
        return ((packed >>> 9) & 0xFF) / 255.0F;
    }

    public static float getDecalRotDeg(int packed) {
        return (((packed >>> 17) & 0xFF) / 255.0F) * 360.0F;
    }

    public static void recordHitDecal(ItemStack stack, boolean frontHit, float normX, float normY, int rotByte) {
        recordHitDecal(stack, frontHit ? DECAL_SIDE_FRONT : DECAL_SIDE_BACK, normX, normY, rotByte);
    }

    public static void recordHitDecal(ItemStack stack, int side, float normX, float normY, int rotByte) {
        if (stack.isEmpty()) {
            return;
        }
        int packed = packHitDecal(side, normX, normY, rotByte);
        int[] prev = getHitDecals(stack);
        for (int i = 0; i < prev.length; i++) {
            int existing = prev[i];
            if (getDecalSide(existing) == side
                    && Math.abs(getDecalNormX(existing) - normX) < 0.08F
                    && Math.abs(getDecalNormY(existing) - normY) < 0.08F) {
                int[] updated = prev.clone();
                updated[i] = packed;
                stack.getOrCreateTag().putIntArray(TAG_HIT_DECALS, updated);
                return;
            }
        }
        int len = Math.min(prev.length + 1, MAX_HIT_DECALS);
        int[] next = new int[len];
        int start = (prev.length >= MAX_HIT_DECALS) ? (prev.length - MAX_HIT_DECALS + 1) : 0;
        System.arraycopy(prev, start, next, 0, len - 1);
        next[len - 1] = packed;
        stack.getOrCreateTag().putIntArray(TAG_HIT_DECALS, next);
    }

    public static int[] getHitDecals(ItemStack stack) {
        if (stack.isEmpty() || (stack.isDamageableItem() && stack.getDamageValue() <= 0)) {
            return new int[0];
        }
        CompoundTag tag = stack.getTag();
        return (tag != null && tag.contains(TAG_HIT_DECALS, Tag.TAG_INT_ARRAY))
                ? tag.getIntArray(TAG_HIT_DECALS)
                : new int[0];
    }

    /** 合并防弹衣内衬与前/后插板上的所有精确弹痕坐标 */
    public static int[] getCarrierCombinedDecals(ItemStack carrierStack) {
        if (carrierStack.isEmpty()) {
            return new int[0];
        }
        int[] base = getHitDecals(carrierStack);
        int[] front = getHitDecals(getPlate(carrierStack, SLOT_FRONT));
        int[] back = getHitDecals(getPlate(carrierStack, SLOT_BACK));
        if (front.length == 0 && back.length == 0) {
            return base;
        }
        int[] combined = new int[base.length + front.length + back.length];
        int pos = 0;
        System.arraycopy(base, 0, combined, pos, base.length);
        pos += base.length;
        System.arraycopy(front, 0, combined, pos, front.length);
        pos += front.length;
        System.arraycopy(back, 0, combined, pos, back.length);
        return combined;
    }

    public static int getSideSoftWear(ItemStack carrierStack, boolean front) {
        if (carrierStack.isEmpty()) {
            return 0;
        }
        if (carrierStack.isDamageableItem() && carrierStack.getDamageValue() <= 0) {
            return 0;
        }
        int max = carrierStack.getMaxDamage();
        String key = front ? TAG_FRONT_SOFT_WEAR : TAG_BACK_SOFT_WEAR;
        CompoundTag tag = carrierStack.getTag();
        int rawSide = (tag != null && tag.contains(key, Tag.TAG_INT))
                ? Math.max(0, Math.min(max, tag.getInt(key)))
                : carrierStack.getDamageValue();
        if (carrierStack.isDamageableItem() && max > 0 && tag != null
                && (tag.contains(TAG_FRONT_SOFT_WEAR, Tag.TAG_INT) || tag.contains(TAG_BACK_SOFT_WEAR, Tag.TAG_INT))) {
            int rawFront = tag.contains(TAG_FRONT_SOFT_WEAR, Tag.TAG_INT)
                    ? Math.max(0, Math.min(max, tag.getInt(TAG_FRONT_SOFT_WEAR)))
                    : 0;
            int rawBack = tag.contains(TAG_BACK_SOFT_WEAR, Tag.TAG_INT)
                    ? Math.max(0, Math.min(max, tag.getInt(TAG_BACK_SOFT_WEAR)))
                    : 0;
            int sum = rawFront + rawBack;
            int dmg = carrierStack.getDamageValue();
            if (sum > 0 && dmg * 2 < sum - 1) {
                float ratio = (dmg * 2.0F) / sum;
                int scaledFront = Math.min(max, Math.round(rawFront * ratio));
                int scaledBack = Math.min(max, Math.round(rawBack * ratio));
                while (scaledFront + scaledBack > dmg * 2) {
                    if (scaledFront >= scaledBack && scaledFront > 0) {
                        scaledFront--;
                    } else if (scaledBack > 0) {
                        scaledBack--;
                    } else {
                        break;
                    }
                }
                return front ? scaledFront : scaledBack;
            }
        }
        return rawSide;
    }

    public static boolean isSideSoftBroken(ItemStack carrierStack, boolean front) {
        if (carrierStack.isEmpty()) {
            return true;
        }
        if (!carrierStack.isDamageableItem() || carrierStack.getMaxDamage() <= 0) {
            return false;
        }
        return getSideSoftWear(carrierStack, front) >= carrierStack.getMaxDamage();
    }

    public static int damageSideSoft(ItemStack carrierStack, boolean front, int amount) {
        if (carrierStack.isEmpty() || !carrierStack.isDamageableItem() || amount <= 0) {
            return 0;
        }
        int max = carrierStack.getMaxDamage();
        int frontWear = getSideSoftWear(carrierStack, true);
        int backWear = getSideSoftWear(carrierStack, false);
        int prevSide = front ? frontWear : backWear;
        int nextSide = (int) Math.min((long) max, (long) prevSide + Math.max(0, amount));
        if (front) {
            frontWear = nextSide;
        } else {
            backWear = nextSide;
        }
        CompoundTag tag = carrierStack.getOrCreateTag();
        tag.putInt(TAG_FRONT_SOFT_WEAR, frontWear);
        tag.putInt(TAG_BACK_SOFT_WEAR, backWear);
        // 同步平均磨损到原版耐久条（向上取整，确保单面仅磨损1点时耐久条也不为0，避免被误判为满耐久修复）
        int totalWear = frontWear + backWear;
        carrierStack.setDamageValue(totalWear > 0 ? Math.min(max, (totalWear + 1) / 2) : 0);
        return nextSide;
    }

    /**
     * 铁砧维修后，将前后软甲内衬 NBT 磨损与修复后的耐久条按比例对齐（若完全修好则清零前后磨损）。
     */
    public static void syncSoftWearAfterRepair(ItemStack carrierStack) {
        if (carrierStack.isEmpty() || !carrierStack.isDamageableItem() || !carrierStack.hasTag()) {
            return;
        }
        CompoundTag tag = carrierStack.getTag();
        if (tag == null || (!tag.contains(TAG_FRONT_SOFT_WEAR, Tag.TAG_INT) && !tag.contains(TAG_BACK_SOFT_WEAR, Tag.TAG_INT))) {
            return;
        }
        int dmg = Math.max(0, carrierStack.getDamageValue());
        if (dmg <= 0) {
            tag.putInt(TAG_FRONT_SOFT_WEAR, 0);
            tag.putInt(TAG_BACK_SOFT_WEAR, 0);
            return;
        }
        int front = getSideSoftWear(carrierStack, true);
        int back = getSideSoftWear(carrierStack, false);
        tag.putInt(TAG_FRONT_SOFT_WEAR, front);
        tag.putInt(TAG_BACK_SOFT_WEAR, back);
    }
}
