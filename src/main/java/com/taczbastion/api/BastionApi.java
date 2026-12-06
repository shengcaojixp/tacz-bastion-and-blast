package com.taczbastion.api;

import com.taczbastion.armor.ArmorVisibilityState;
import com.taczbastion.item.PlateCarrierItem;
import com.taczbastion.item.PlateCarrierStorage;
import com.taczbastion.registry.ModItems;
import com.taczbastion.util.ArmorSlotHelper;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.RegistryObject;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Bastion & Blast（壁垒与爆破）对外公共 API 入口：
 * 供其他模组或附属直接查询穿戴装备、读写防弹衣插板、以及注册扩展适配参数，无需直接侵入内部实现或编写 Mixin。
 */
public final class BastionApi {
    public static final String SLOT_TACTICAL_HELMET = "tactical_helmet";
    public static final String SLOT_PLATE_CARRIER = "plate_carrier";
    public static final String SLOT_CHEST_RIG = "chest_rig";

    private static final Map<Item, ChestRigOverlayProfile> CHEST_RIG_OVERLAY_PROFILES = new ConcurrentHashMap<>();
    private static final Map<String, ChestRigOverlayProfile> MODEL_KEY_OVERLAY_CACHE = new ConcurrentHashMap<>();
    /**
     * 非模块化（无护肩/护裆槽）但盔体厚重的全覆盖/拦截者类背心键集合；
     * 其余所有重型模块化背心（supportsModules()==true，含美/俄/中全系重甲）均自动由 ModItems 推导，无需手写维护。
     */
    private static final Set<String> HEAVY_NON_MODULAR_KEYS = Set.of(
            "m1955_flak_vest", "rba_vest", "ciras_maritime", "kdh_spcs",
            "eagle_mbav", "crye_cpc", "usmc_imtv", "msv_vest",
            "vest_6b33", "vest_korund_vm", "vest_cn_06_pap"
    );

    private BastionApi() {
    }

    /** 获取实体当前装备的战术头盔（兼容 Curios 与原版头盔槽；未装备则返回 {@link ItemStack#EMPTY}）。 */
    public static ItemStack getEquippedHelmet(LivingEntity entity) {
        return ArmorSlotHelper.getEquippedHelmet(entity);
    }

    /** 获取实体当前装备的防弹衣/携板背心（兼容 Curios 与原版胸甲槽；未装备则返回 {@link ItemStack#EMPTY}）。 */
    public static ItemStack getEquippedCarrier(LivingEntity entity) {
        return ArmorSlotHelper.getEquippedCarrier(entity);
    }

    /** 获取实体当前装备的战术弹挂（兼容 Curios 与原版胸甲槽；未装备则返回 {@link ItemStack#EMPTY}）。 */
    public static ItemStack getEquippedChestRig(LivingEntity entity) {
        return ArmorSlotHelper.getEquippedChestRig(entity);
    }

    /** 读取防弹衣正面插板副本。 */
    public static ItemStack getFrontPlate(ItemStack carrier) {
        return PlateCarrierStorage.getPlate(carrier, PlateCarrierStorage.SLOT_FRONT);
    }

    /** 读取防弹衣背面插板副本。 */
    public static ItemStack getBackPlate(ItemStack carrier) {
        return PlateCarrierStorage.getPlate(carrier, PlateCarrierStorage.SLOT_BACK);
    }

    /** 写入防弹衣正面插板（传入 {@link ItemStack#EMPTY} 即清空）。 */
    public static void setFrontPlate(ItemStack carrier, ItemStack plate) {
        PlateCarrierStorage.setPlate(carrier, PlateCarrierStorage.SLOT_FRONT, plate);
    }

    /** 写入防弹衣背面插板（传入 {@link ItemStack#EMPTY} 即清空）。 */
    public static void setBackPlate(ItemStack carrier, ItemStack plate) {
        PlateCarrierStorage.setPlate(carrier, PlateCarrierStorage.SLOT_BACK, plate);
    }

    /** 查询玩家是否开启了模组 3D 战术外观显示开关。 */
    public static boolean isTacticalDisplayEnabled(Player player) {
        return ArmorVisibilityState.isTacticalDisplayEnabled(player);
    }

    /**
     * 为自定义防弹衣注册弹挂外挂包覆参数，避免与外层弹挂穿模重叠。
     */
    public static void registerChestRigOverlayProfile(Item carrierItem, ChestRigOverlayProfile profile) {
        if (carrierItem != null && profile != null) {
            CHEST_RIG_OVERLAY_PROFILES.put(carrierItem, profile);
            if (carrierItem instanceof PlateCarrierItem pc) {
                MODEL_KEY_OVERLAY_CACHE.put(pc.getModelKey(), profile);
            }
        }
    }

    /** 查询指定防弹衣物品对应的弹挂贴合包覆参数；未显式注册时按模块支持度与重甲规则自动推导。 */
    public static ChestRigOverlayProfile getChestRigOverlayProfile(ItemStack carrier) {
        if (carrier.isEmpty()) {
            return ChestRigOverlayProfile.JPC_DEFAULT;
        }
        ChestRigOverlayProfile registered = CHEST_RIG_OVERLAY_PROFILES.get(carrier.getItem());
        if (registered != null) {
            return registered;
        }
        if (carrier.getItem() instanceof PlateCarrierItem pc) {
            if (pc.supportsModules() || HEAVY_NON_MODULAR_KEYS.contains(pc.getModelKey())) {
                return ChestRigOverlayProfile.HEAVY_6B45;
            }
        }
        return ChestRigOverlayProfile.JPC_DEFAULT;
    }

    /** 按模型键查询弹挂贴合包覆参数（供靶子人偶等仅同步 modelKey 的渲染器使用，自动从已注册防弹衣推导并缓存）。 */
    public static ChestRigOverlayProfile getChestRigOverlayProfileByKey(String modelKey) {
        if (modelKey == null || modelKey.isEmpty()) {
            return ChestRigOverlayProfile.JPC_DEFAULT;
        }
        return MODEL_KEY_OVERLAY_CACHE.computeIfAbsent(modelKey, key -> {
            if (HEAVY_NON_MODULAR_KEYS.contains(key)) {
                return ChestRigOverlayProfile.HEAVY_6B45;
            }
            for (RegistryObject<Item> entry : ModItems.ITEMS.getEntries()) {
                if (entry.isPresent() && entry.get() instanceof PlateCarrierItem pc && key.equals(pc.getModelKey())) {
                    ChestRigOverlayProfile explicit = CHEST_RIG_OVERLAY_PROFILES.get(pc);
                    if (explicit != null) {
                        return explicit;
                    }
                    return pc.supportsModules() ? ChestRigOverlayProfile.HEAVY_6B45 : ChestRigOverlayProfile.JPC_DEFAULT;
                }
            }
            return ChestRigOverlayProfile.JPC_DEFAULT;
        });
    }
}
