package com.taczbastion.item;

import com.taczbastion.BastionConfig;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.ItemStackHandler;

/**
 * 战术头盔的 NBT 模块化配件存储工具：
 * 0: 前额 NVG / 护目镜
 * 1: 左侧导轨（阅读灯/盔灯）
 * 2: 导轨通讯耳机
 * 3: 顶部 IR 频闪 / 后脑配重包
 * 4: 侧面魔术贴章（复用 FlagPatchItem）
 * 5: 重型防弹面罩 / 附加额甲
 */
public final class HelmetStorage {
    public static final String TAG_MODULES = "BastionHelmetModules";
    public static final String TAG_NVG_ACTIVE = "BastionNvgActive";
    public static final String TAG_TASK_LIGHT_ACTIVE = "BastionTaskLightActive";
    public static final String TAG_TASK_LIGHT_LEFT_ACTIVE = "BastionTaskLightLeftActive";
    public static final String TAG_TASK_LIGHT_RIGHT_ACTIVE = "BastionTaskLightRightActive";
    public static final String TAG_TASK_LIGHT_LEFT_MODE = "BastionTaskLightLeftMode";
    public static final String TAG_TASK_LIGHT_RIGHT_MODE = "BastionTaskLightRightMode";
    public static final String TAG_IR_STROBE_MODE = "BastionIrStrobeMode";
    public static final String TAG_IR_STROBE_PREF_MODE = "BastionIrStrobePref";
    public static final String TAG_HEADSET_OFF = "BastionHeadsetOff";
    public static final String TAG_GOGGLES_DOWN = "BastionGogglesDown";
    public static final String TAG_VISOR_UP = "BastionVisorUp";
    public static final String TAG_COUNTERWEIGHT_MODE = "BastionCounterweightMode";
    public static final String TAG_COUNTERWEIGHT_PREF_MODE = "BastionCounterweightPref";
    public static final String TAG_BATTERY = "BastionBattery";

    public static final int COUNTERWEIGHT_MODE_BOOST = 0;
    public static final int COUNTERWEIGHT_MODE_ISOLATED = 1;
    public static final int COUNTERWEIGHT_MODE_CUTOFF = 2;

    public static final int DEFAULT_MODULE_BATTERY_MAX = HelmetModuleSpec.DEFAULT_BATTERY_MAX;
    public static final int COUNTERWEIGHT_BATTERY_MAX = HelmetModuleSpec.COUNTERWEIGHT_BATTERY_MAX;

    public static final int TASK_LIGHT_MODE_WHITE = 0;
    public static final int TASK_LIGHT_MODE_RED = 1;
    public static final int TASK_LIGHT_MODE_BOTH = 2;

    /**
     * 判断头盔上的外挂配件当前是否允许生效（未损毁，或配置允许头盔损毁后继续使用配件）。
     */
    public static boolean areElectronicsUsable(ItemStack helmetStack) {
        if (helmetStack == null || helmetStack.isEmpty()) {
            return false;
        }
        if (BastionConfig.isAllowModulesOnBrokenHelmet()) {
            return true;
        }
        return !helmetStack.isDamageableItem() || helmetStack.getDamageValue() < helmetStack.getMaxDamage();
    }

    public static final int IR_STROBE_MODE_OFF = 0;
    public static final int IR_STROBE_MODE_IR = 1;
    public static final int IR_STROBE_MODE_GREEN = 2;

    public static final int SLOT_NVG = 0;
    public static final int SLOT_LEFT_RAIL = 1;
    public static final int SLOT_HEADSET = 2;
    public static final int SLOT_TOP_STROBE = 3;
    public static final int SLOT_PATCH = 4;
    public static final int SLOT_VISOR = 5;
    public static final int SLOT_RIGHT_RAIL = 6;
    public static final int SLOT_COUNTERWEIGHT = 7;
    public static final int TOTAL_SLOTS = 8;

    private HelmetStorage() {
    }

    public static ItemStackHandler loadHandler(ItemStack helmetStack) {
        ItemStackHandler handler = new ItemStackHandler(TOTAL_SLOTS);
        if (helmetStack.isEmpty()) {
            return handler;
        }
        CompoundTag tag = helmetStack.getTagElement(TAG_MODULES);
        if (tag != null) {
            handler.deserializeNBT(tag);
            if (handler.getSlots() < TOTAL_SLOTS) {
                ItemStackHandler upgraded = new ItemStackHandler(TOTAL_SLOTS);
                for (int i = 0; i < handler.getSlots(); i++) {
                    upgraded.setStackInSlot(i, handler.getStackInSlot(i));
                }
                return upgraded;
            }
        }
        return handler;
    }

    public static void saveHandler(ItemStack helmetStack, ItemStackHandler handler) {
        if (helmetStack.isEmpty()) {
            return;
        }
        boolean allEmpty = true;
        for (int i = 0; i < handler.getSlots(); i++) {
            if (!handler.getStackInSlot(i).isEmpty()) {
                allEmpty = false;
                break;
            }
        }
        if (allEmpty) {
            helmetStack.removeTagKey(TAG_MODULES);
        } else {
            helmetStack.getOrCreateTag().put(TAG_MODULES, handler.serializeNBT());
        }
    }

    public static ItemStack getModule(ItemStack helmetStack, int slot) {
        if (helmetStack.isEmpty() || slot < 0 || slot >= TOTAL_SLOTS) {
            return ItemStack.EMPTY;
        }
        CompoundTag tag = helmetStack.getTagElement(TAG_MODULES);
        if (tag == null) {
            return ItemStack.EMPTY;
        }
        ItemStackHandler handler = new ItemStackHandler(TOTAL_SLOTS);
        handler.deserializeNBT(tag);
        if (slot >= handler.getSlots()) {
            return ItemStack.EMPTY;
        }
        return handler.getStackInSlot(slot);
    }

    public static boolean hasModule(ItemStack helmetStack, int slot) {
        return !getModule(helmetStack, slot).isEmpty();
    }

    public static String getEquippedNvgKey(ItemStack helmetStack) {
        ItemStack nvg = getModule(helmetStack, SLOT_NVG);
        HelmetModuleSpec spec = HelmetModuleSpec.of(nvg);
        if (spec != null && spec.category() == HelmetModuleSpec.Category.NVG) {
            return spec.modelKey();
        }
        return null;
    }

    public static boolean isNvgActive(ItemStack helmetStack) {
        if (helmetStack.isEmpty() || !helmetStack.hasTag() || getEquippedNvgKey(helmetStack) == null) {
            return false;
        }
        return helmetStack.getTag().getBoolean(TAG_NVG_ACTIVE);
    }

    public static void setNvgActive(ItemStack helmetStack, boolean active) {
        if (helmetStack.isEmpty()) {
            return;
        }
        if (active) {
            helmetStack.getOrCreateTag().putBoolean(TAG_NVG_ACTIVE, true);
        } else if (helmetStack.hasTag()) {
            helmetStack.getTag().remove(TAG_NVG_ACTIVE);
        }
    }

    public static boolean hasTaskLightOnSlot(ItemStack helmetStack, int slot) {
        if (helmetStack.isEmpty()) {
            return false;
        }
        return HelmetModuleSpec.isCategory(getModule(helmetStack, slot), HelmetModuleSpec.Category.TASK_LIGHT);
    }

    public static boolean hasLeftTaskLight(ItemStack helmetStack) {
        return hasTaskLightOnSlot(helmetStack, SLOT_LEFT_RAIL);
    }

    public static boolean hasRightTaskLight(ItemStack helmetStack) {
        return hasTaskLightOnSlot(helmetStack, SLOT_RIGHT_RAIL);
    }

    public static boolean hasTaskLight(ItemStack helmetStack) {
        return hasLeftTaskLight(helmetStack) || hasRightTaskLight(helmetStack);
    }

    public static boolean isRailTaskLightActive(ItemStack helmetStack, boolean rightRail) {
        if (helmetStack.isEmpty() || !helmetStack.hasTag()) {
            return false;
        }
        boolean hasModule = rightRail ? hasRightTaskLight(helmetStack) : hasLeftTaskLight(helmetStack);
        if (!hasModule) {
            return false;
        }
        CompoundTag tag = helmetStack.getTag();
        String key = rightRail ? TAG_TASK_LIGHT_RIGHT_ACTIVE : TAG_TASK_LIGHT_LEFT_ACTIVE;
        if (tag.contains(key)) {
            return tag.getBoolean(key);
        }
        return tag.getBoolean(TAG_TASK_LIGHT_ACTIVE);
    }

    public static void setRailTaskLightActive(ItemStack helmetStack, boolean rightRail, boolean active) {
        if (helmetStack.isEmpty()) {
            return;
        }
        CompoundTag tag = helmetStack.getOrCreateTag();
        if (tag.contains(TAG_TASK_LIGHT_ACTIVE)) {
            boolean legacy = tag.getBoolean(TAG_TASK_LIGHT_ACTIVE);
            tag.remove(TAG_TASK_LIGHT_ACTIVE);
            if (!tag.contains(TAG_TASK_LIGHT_LEFT_ACTIVE) && hasLeftTaskLight(helmetStack)) {
                tag.putBoolean(TAG_TASK_LIGHT_LEFT_ACTIVE, legacy);
            }
            if (!tag.contains(TAG_TASK_LIGHT_RIGHT_ACTIVE) && hasRightTaskLight(helmetStack)) {
                tag.putBoolean(TAG_TASK_LIGHT_RIGHT_ACTIVE, legacy);
            }
        }
        String key = rightRail ? TAG_TASK_LIGHT_RIGHT_ACTIVE : TAG_TASK_LIGHT_LEFT_ACTIVE;
        tag.putBoolean(key, active);
    }

    public static int getRailTaskLightMode(ItemStack helmetStack, boolean rightRail) {
        if (helmetStack.isEmpty() || !helmetStack.hasTag()) {
            return TASK_LIGHT_MODE_WHITE;
        }
        String key = rightRail ? TAG_TASK_LIGHT_RIGHT_MODE : TAG_TASK_LIGHT_LEFT_MODE;
        int mode = helmetStack.getTag().getInt(key);
        return Math.max(TASK_LIGHT_MODE_WHITE, Math.min(TASK_LIGHT_MODE_BOTH, mode));
    }

    public static void setRailTaskLightMode(ItemStack helmetStack, boolean rightRail, int mode) {
        if (helmetStack.isEmpty()) {
            return;
        }
        int clamped = Math.max(TASK_LIGHT_MODE_WHITE, Math.min(TASK_LIGHT_MODE_BOTH, mode));
        String key = rightRail ? TAG_TASK_LIGHT_RIGHT_MODE : TAG_TASK_LIGHT_LEFT_MODE;
        helmetStack.getOrCreateTag().putInt(key, clamped);
    }

    public static boolean isTaskLightActive(ItemStack helmetStack) {
        return isRailTaskLightActive(helmetStack, false) || isRailTaskLightActive(helmetStack, true);
    }

    public static void setTaskLightActive(ItemStack helmetStack, boolean active) {
        if (helmetStack.isEmpty()) {
            return;
        }
        if (!active && !helmetStack.hasTag()) {
            return;
        }
        if (hasLeftTaskLight(helmetStack)) {
            setRailTaskLightActive(helmetStack, false, active);
        }
        if (hasRightTaskLight(helmetStack)) {
            setRailTaskLightActive(helmetStack, true, active);
        }
        if (!active && helmetStack.hasTag()) {
            CompoundTag tag = helmetStack.getTag();
            tag.remove(TAG_TASK_LIGHT_ACTIVE);
            tag.remove(TAG_TASK_LIGHT_LEFT_ACTIVE);
            tag.remove(TAG_TASK_LIGHT_RIGHT_ACTIVE);
        }
    }

    public static boolean hasIrStrobe(ItemStack helmetStack) {
        return HelmetModuleSpec.isCategory(getModule(helmetStack, SLOT_TOP_STROBE), HelmetModuleSpec.Category.IR_STROBE);
    }

    public static int getIrStrobeMode(ItemStack helmetStack) {
        if (helmetStack.isEmpty() || !helmetStack.hasTag() || !hasIrStrobe(helmetStack)) {
            return IR_STROBE_MODE_OFF;
        }
        int mode = helmetStack.getTag().getInt(TAG_IR_STROBE_MODE);
        return (mode >= IR_STROBE_MODE_OFF && mode <= IR_STROBE_MODE_GREEN) ? mode : IR_STROBE_MODE_OFF;
    }

    public static boolean isIrStrobeActive(ItemStack helmetStack) {
        return getIrStrobeMode(helmetStack) != IR_STROBE_MODE_OFF;
    }

    public static int getPreferredIrStrobeMode(ItemStack helmetStack) {
        if (helmetStack.isEmpty() || !helmetStack.hasTag() || !helmetStack.getTag().contains(TAG_IR_STROBE_PREF_MODE)) {
            return IR_STROBE_MODE_IR;
        }
        int mode = helmetStack.getTag().getInt(TAG_IR_STROBE_PREF_MODE);
        return (mode == IR_STROBE_MODE_GREEN) ? IR_STROBE_MODE_GREEN : IR_STROBE_MODE_IR;
    }

    public static void setIrStrobeMode(ItemStack helmetStack, int mode) {
        if (helmetStack.isEmpty()) {
            return;
        }
        if (mode <= IR_STROBE_MODE_OFF || !hasIrStrobe(helmetStack)) {
            if (helmetStack.hasTag()) {
                helmetStack.getTag().remove(TAG_IR_STROBE_MODE);
            }
            return;
        }
        int clamped = Math.max(IR_STROBE_MODE_IR, Math.min(IR_STROBE_MODE_GREEN, mode));
        helmetStack.getOrCreateTag().putInt(TAG_IR_STROBE_MODE, clamped);
        helmetStack.getOrCreateTag().putInt(TAG_IR_STROBE_PREF_MODE, clamped);
    }

    public static boolean hasHeadset(ItemStack helmetStack) {
        return HelmetModuleSpec.isCategory(getModule(helmetStack, SLOT_HEADSET), HelmetModuleSpec.Category.HEADSET);
    }

    public static boolean isHeadsetActive(ItemStack helmetStack) {
        if (helmetStack.isEmpty() || !hasHeadset(helmetStack)) {
            return false;
        }
        return !helmetStack.hasTag() || !helmetStack.getTag().getBoolean(TAG_HEADSET_OFF);
    }

    public static void setHeadsetActive(ItemStack helmetStack, boolean active) {
        if (helmetStack.isEmpty()) {
            return;
        }
        if (active) {
            if (helmetStack.hasTag()) {
                helmetStack.getTag().remove(TAG_HEADSET_OFF);
            }
            return;
        }
        helmetStack.getOrCreateTag().putBoolean(TAG_HEADSET_OFF, true);
    }

    public static boolean hasGoggles(ItemStack helmetStack) {
        return HelmetModuleSpec.isCategory(getModule(helmetStack, SLOT_NVG), HelmetModuleSpec.Category.GOGGLES);
    }

    public static boolean isGogglesDown(ItemStack helmetStack) {
        if (helmetStack.isEmpty() || !helmetStack.hasTag() || !hasGoggles(helmetStack)) {
            return false;
        }
        return helmetStack.getTag().getBoolean(TAG_GOGGLES_DOWN);
    }

    public static void setGogglesDown(ItemStack helmetStack, boolean down) {
        if (helmetStack.isEmpty()) {
            return;
        }
        if (down && hasGoggles(helmetStack)) {
            helmetStack.getOrCreateTag().putBoolean(TAG_GOGGLES_DOWN, true);
        } else if (helmetStack.hasTag()) {
            helmetStack.getTag().remove(TAG_GOGGLES_DOWN);
        }
    }

    public static boolean hasVisor(ItemStack helmetStack) {
        if (helmetStack.getItem() instanceof TacticalHelmetItem th && (th.hasBuiltInVisor() || th.isStandaloneGasMask())) {
            return true;
        }
        return HelmetModuleSpec.isCategory(getModule(helmetStack, SLOT_VISOR), HelmetModuleSpec.Category.VISOR);
    }

    public static boolean isVisorDown(ItemStack helmetStack) {
        if (!hasVisor(helmetStack)) {
            return false;
        }
        if (helmetStack.getItem() instanceof TacticalHelmetItem th && th.isStandaloneGasMask()) {
            return true;
        }
        return !helmetStack.hasTag() || !helmetStack.getTag().getBoolean(TAG_VISOR_UP);
    }

    /**
     * 服务端与客户端通用的防毒面具穿戴就绪判定（物理密封判定：头盔/面具未彻底损毁 + 独立面具直戴或头盔防毒面具处于下拉佩戴态）。
     */
    public static boolean hasActiveGasMask(@org.jetbrains.annotations.Nullable net.minecraft.world.entity.LivingEntity entity) {
        if (entity == null) {
            return false;
        }
        ItemStack helmet = com.taczbastion.util.ArmorSlotHelper.getEquippedHelmet(entity);
        if (!(helmet.getItem() instanceof TacticalHelmetItem th)) {
            return false;
        }
        if (helmet.isDamageableItem() && helmet.getDamageValue() >= helmet.getMaxDamage()) {
            return false;
        }
        if (th.isStandaloneGasMask()) {
            return true;
        }
        if (!th.supportsVisor() || !hasVisor(helmet) || !isVisorDown(helmet)) {
            return false;
        }
        HelmetModuleSpec spec = HelmetModuleSpec.of(getModule(helmet, SLOT_VISOR));
        return spec != null && spec.isGasMask();
    }

    public static void setVisorDown(ItemStack helmetStack, boolean down) {
        if (helmetStack == null || helmetStack.isEmpty()) {
            return;
        }
        if (helmetStack.getItem() instanceof TacticalHelmetItem th && th.isStandaloneGasMask()) {
            return;
        }
        if (!down) {
            helmetStack.getOrCreateTag().putBoolean(TAG_VISOR_UP, true);
        } else if (helmetStack.hasTag()) {
            helmetStack.getTag().remove(TAG_VISOR_UP);
        }
    }

    public static int getBatteryMax(ItemStack modStack) {
        HelmetModuleSpec spec = HelmetModuleSpec.of(modStack);
        if (spec != null) {
            return spec.batteryMax();
        }
        return modStack != null && modStack.getItem() instanceof HelmetModuleItem ? DEFAULT_MODULE_BATTERY_MAX : 0;
    }

    public static boolean hasBattery(ItemStack modStack) {
        return getBatteryMax(modStack) > 0;
    }

    public static int getBattery(ItemStack modStack) {
        int max = getBatteryMax(modStack);
        if (max <= 0) {
            return 0;
        }
        if (!modStack.hasTag() || !modStack.getTag().contains(TAG_BATTERY)) {
            return max;
        }
        return Math.max(0, Math.min(max, modStack.getTag().getInt(TAG_BATTERY)));
    }

    public static void setBattery(ItemStack modStack, int value) {
        int max = getBatteryMax(modStack);
        if (max <= 0) {
            return;
        }
        int clamped = Math.max(0, Math.min(max, value));
        if (clamped >= max) {
            if (modStack.hasTag()) {
                modStack.getTag().remove(TAG_BATTERY);
            }
        } else {
            modStack.getOrCreateTag().putInt(TAG_BATTERY, clamped);
        }
    }

    public static int getBatteryPercent(ItemStack modStack) {
        int max = getBatteryMax(modStack);
        if (max <= 0) {
            return 100;
        }
        return Math.round((getBattery(modStack) * 100.0F) / max);
    }

    public static boolean hasCounterweight(ItemStack helmetStack) {
        return HelmetModuleSpec.isCategory(getModule(helmetStack, SLOT_COUNTERWEIGHT), HelmetModuleSpec.Category.COUNTERWEIGHT);
    }

    public static int getCounterweightMode(ItemStack helmetStack) {
        if (!hasCounterweight(helmetStack) || !helmetStack.hasTag()) {
            return COUNTERWEIGHT_MODE_BOOST;
        }
        int mode = helmetStack.getTag().getInt(TAG_COUNTERWEIGHT_MODE);
        return (mode >= 0 && mode <= COUNTERWEIGHT_MODE_CUTOFF) ? mode : COUNTERWEIGHT_MODE_BOOST;
    }

    public static int getPreferredCounterweightMode(ItemStack helmetStack) {
        if (helmetStack == null || helmetStack.isEmpty() || !helmetStack.hasTag()
                || !helmetStack.getTag().contains(TAG_COUNTERWEIGHT_PREF_MODE)) {
            return COUNTERWEIGHT_MODE_BOOST;
        }
        int mode = helmetStack.getTag().getInt(TAG_COUNTERWEIGHT_PREF_MODE);
        return (mode == COUNTERWEIGHT_MODE_ISOLATED) ? COUNTERWEIGHT_MODE_ISOLATED : COUNTERWEIGHT_MODE_BOOST;
    }

    public static void setCounterweightMode(ItemStack helmetStack, int mode) {
        if (helmetStack == null || helmetStack.isEmpty()) {
            return;
        }
        int clamped = Math.max(COUNTERWEIGHT_MODE_BOOST, Math.min(COUNTERWEIGHT_MODE_CUTOFF, mode));
        if (clamped == COUNTERWEIGHT_MODE_BOOST) {
            if (helmetStack.hasTag()) {
                helmetStack.getTag().remove(TAG_COUNTERWEIGHT_MODE);
            }
        } else {
            helmetStack.getOrCreateTag().putInt(TAG_COUNTERWEIGHT_MODE, clamped);
        }
        if (clamped != COUNTERWEIGHT_MODE_CUTOFF) {
            helmetStack.getOrCreateTag().putInt(TAG_COUNTERWEIGHT_PREF_MODE, clamped);
        }
    }

    public static boolean isCounterweightSwitchOn(ItemStack helmetStack) {
        return hasCounterweight(helmetStack) && getCounterweightMode(helmetStack) == COUNTERWEIGHT_MODE_BOOST;
    }

    public static boolean isCounterweightMasterCutoff(ItemStack helmetStack) {
        return hasCounterweight(helmetStack)
                && hasBattery(getModule(helmetStack, SLOT_COUNTERWEIGHT))
                && getCounterweightMode(helmetStack) == COUNTERWEIGHT_MODE_CUTOFF;
    }

    public static boolean isAuxPowerActive(ItemStack helmetStack) {
        if (!areElectronicsUsable(helmetStack) || !isCounterweightSwitchOn(helmetStack)) {
            return false;
        }
        return getBattery(getModule(helmetStack, SLOT_COUNTERWEIGHT)) > 0;
    }

    public static boolean isModulePowered(ItemStack helmetStack, int slot) {
        if (!areElectronicsUsable(helmetStack) || isCounterweightMasterCutoff(helmetStack)) {
            return false;
        }
        if (isAuxPowerActive(helmetStack)) {
            return true;
        }
        ItemStack modStack = getModule(helmetStack, slot);
        return !modStack.isEmpty() && getBattery(modStack) > 0;
    }

    public static boolean isNvgPowered(ItemStack helmetStack) {
        return isNvgActive(helmetStack) && isModulePowered(helmetStack, SLOT_NVG);
    }

    public static boolean isRailTaskLightPowered(ItemStack helmetStack, boolean rightRail) {
        int slot = rightRail ? SLOT_RIGHT_RAIL : SLOT_LEFT_RAIL;
        return isRailTaskLightActive(helmetStack, rightRail) && isModulePowered(helmetStack, slot);
    }

    public static boolean isIrStrobePowered(ItemStack helmetStack) {
        return getIrStrobeMode(helmetStack) != IR_STROBE_MODE_OFF && isModulePowered(helmetStack, SLOT_TOP_STROBE);
    }

    public static boolean isHeadsetPowered(ItemStack helmetStack) {
        return hasHeadset(helmetStack) && isHeadsetActive(helmetStack) && isModulePowered(helmetStack, SLOT_HEADSET);
    }

    public static final String TAG_CAMERA_ACTIVE = "BastionCameraActive";

    public static int getCameraSlot(ItemStack helmetStack) {
        if (helmetStack.isEmpty()) {
            return -1;
        }
        if (HelmetModuleSpec.isCategory(getModule(helmetStack, SLOT_LEFT_RAIL), HelmetModuleSpec.Category.CAMERA)) {
            return SLOT_LEFT_RAIL;
        }
        if (HelmetModuleSpec.isCategory(getModule(helmetStack, SLOT_RIGHT_RAIL), HelmetModuleSpec.Category.CAMERA)) {
            return SLOT_RIGHT_RAIL;
        }
        return -1;
    }

    public static boolean hasCamera(ItemStack helmetStack) {
        return getCameraSlot(helmetStack) >= 0;
    }

    public static boolean isCameraActive(ItemStack helmetStack) {
        if (helmetStack.isEmpty() || !helmetStack.hasTag() || !hasCamera(helmetStack)) {
            return false;
        }
        return helmetStack.getTag().getBoolean(TAG_CAMERA_ACTIVE);
    }

    public static void setCameraActive(ItemStack helmetStack, boolean active) {
        if (helmetStack.isEmpty()) {
            return;
        }
        helmetStack.getOrCreateTag().putBoolean(TAG_CAMERA_ACTIVE, active);
    }

    public static boolean isCameraPowered(ItemStack helmetStack) {
        int slot = getCameraSlot(helmetStack);
        return slot >= 0 && isCameraActive(helmetStack) && isModulePowered(helmetStack, slot);
    }

    /**
     * 服务端每秒消耗一次头盔电子配件电量（优先消耗后脑电池包，无电池包/耗尽则消耗配件内置电池）。
     */
    public static void tickBatteryDrain(net.minecraft.world.entity.player.Player player) {
        if (player == null || player.level().isClientSide || player.isCreative() || (player.tickCount % 20) != 0) {
            return;
        }
        ItemStack helmet = com.taczbastion.util.ArmorSlotHelper.getEquippedHelmet(player);
        if (!(helmet.getItem() instanceof TacticalHelmetItem)
                || !areElectronicsUsable(helmet)
                || isCounterweightMasterCutoff(helmet)) {
            return;
        }
        String nvgKey = getEquippedNvgKey(helmet);
        boolean nvgOn = nvgKey != null && isNvgActive(helmet);
        boolean leftLightOn = isRailTaskLightActive(helmet, false);
        boolean rightLightOn = isRailTaskLightActive(helmet, true);
        boolean strobeOn = hasIrStrobe(helmet) && getIrStrobeMode(helmet) != IR_STROBE_MODE_OFF;
        boolean headsetOn = hasHeadset(helmet) && isHeadsetActive(helmet);
        ItemStack leftRailMod = getModule(helmet, SLOT_LEFT_RAIL);
        ItemStack rightRailMod = getModule(helmet, SLOT_RIGHT_RAIL);
        boolean cameraActive = isCameraActive(helmet);
        boolean leftCam = cameraActive && HelmetModuleSpec.isCategory(leftRailMod, HelmetModuleSpec.Category.CAMERA);
        boolean rightCam = cameraActive && HelmetModuleSpec.isCategory(rightRailMod, HelmetModuleSpec.Category.CAMERA);

        int auxDrainWeight = 0;
        if (nvgOn) {
            HelmetModuleSpec nvgSpec = HelmetModuleSpec.of(nvgKey);
            auxDrainWeight += nvgSpec != null ? nvgSpec.auxDrainWeight() : 1;
        }
        if (leftLightOn) {
            auxDrainWeight += getRailTaskLightMode(helmet, false) == TASK_LIGHT_MODE_BOTH ? 2 : 1;
        }
        if (rightLightOn) {
            auxDrainWeight += getRailTaskLightMode(helmet, true) == TASK_LIGHT_MODE_BOTH ? 2 : 1;
        }
        if (strobeOn) {
            auxDrainWeight += 1;
        }
        if (headsetOn) {
            auxDrainWeight += 1;
        }
        if (leftCam) {
            HelmetModuleSpec camSpec = HelmetModuleSpec.of(leftRailMod);
            auxDrainWeight += camSpec != null ? camSpec.auxDrainWeight() : 0;
        }
        if (rightCam) {
            HelmetModuleSpec camSpec = HelmetModuleSpec.of(rightRailMod);
            auxDrainWeight += camSpec != null ? camSpec.auxDrainWeight() : 0;
        }
        boolean anyActive = nvgOn || leftLightOn || rightLightOn || strobeOn || headsetOn || leftCam || rightCam;
        if (!anyActive) {
            return;
        }

        boolean dirty = false;
        ItemStackHandler handler = loadHandler(helmet);
        if (isAuxPowerActive(helmet)) {
            if (auxDrainWeight > 0) {
                ItemStack cw = handler.getStackInSlot(SLOT_COUNTERWEIGHT);
                int cur = getBattery(cw);
                if (cur > 0) {
                    setBattery(cw, cur - auxDrainWeight);
                    handler.setStackInSlot(SLOT_COUNTERWEIGHT, cw);
                    dirty = true;
                }
            }
        } else {
            int[] slots = {SLOT_NVG, SLOT_LEFT_RAIL, SLOT_RIGHT_RAIL, SLOT_TOP_STROBE, SLOT_HEADSET};
            boolean[] actives = {
                    nvgOn,
                    leftLightOn || leftCam,
                    rightLightOn || rightCam,
                    strobeOn,
                    headsetOn
            };
            for (int i = 0; i < slots.length; i++) {
                if (!actives[i]) {
                    continue;
                }
                ItemStack mod = handler.getStackInSlot(slots[i]);
                int cur = getBattery(mod);
                if (cur > 0) {
                    setBattery(mod, cur - 1);
                    handler.setStackInSlot(slots[i], mod);
                    dirty = true;
                }
            }
        }
        if (dirty) {
            saveHandler(helmet, handler);
            com.taczbastion.util.ArmorSlotHelper.saveEquippedHelmet(player, helmet);
        }
    }
}
