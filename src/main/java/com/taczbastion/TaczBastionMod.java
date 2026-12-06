package com.taczbastion;

import com.mojang.logging.LogUtils;
import com.taczbastion.blast.BlastBlocks;
import com.taczbastion.blast.BlastEntities;
import com.taczbastion.blast.BlastItems;
import com.taczbastion.blast.BlastSounds;
import com.taczbastion.blast.GrenadeSpec;
import com.taczbastion.blast.OrdnanceSpec;
import com.taczbastion.combat.BallisticDamageHandler;
import com.taczbastion.loot.ModLootModifiers;
import com.taczbastion.network.BastionNetwork;
import com.taczbastion.registry.ModBlocks;
import com.taczbastion.registry.ModEntities;
import com.taczbastion.registry.ModItems;
import com.taczbastion.registry.ModMenus;
import com.taczbastion.registry.ModRecipes;
import com.taczbastion.registry.ModSounds;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;
import org.slf4j.Logger;

/**
 * Mod 主入口类（必须与 mods.toml 里的 modId 一致）
 */
@Mod(TaczBastionMod.MODID)
public class TaczBastionMod {
    public static final String MODID = "tacz_bnb";
    public static final Logger LOGGER = LogUtils.getLogger();

    // 创造模式物品栏标签页注册器
    public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    // 创造模式标签页 1：战术头盔（按 美系 T1-T4 → 俄系 T1-T4 → 中系 T1-T4 排序）
    public static final RegistryObject<CreativeModeTab> HELMETS_TAB = CREATIVE_MODE_TABS.register(
            "helmets",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("creativetab.tacz_bnb.helmets"))
                    .icon(() -> ModItems.OPS_CORE_FAST_MT.get().getDefaultInstance())
                    .displayItems((parameters, output) -> {
                        // ==================== 头盔：美系 T1~T4 → 俄系 T1~T4 → 中系 T1~T4 ====================
                        acceptHelmetsByTier(output, java.util.List.of(
                                ModItems.HELMET_M1.get(),
                                ModItems.HELMET_PASGT.get(),
                                ModItems.HELMET_CVC_DH132.get(),
                                ModItems.HELMET_MICH_2000.get(),
                                ModItems.HELMET_MICH_2001.get(),
                                ModItems.HELMET_USMC_ECH.get(),
                                ModItems.OPS_CORE_FAST_MT.get(),
                                ModItems.HELMET_FAST_SF.get(),
                                ModItems.HELMET_AIRFRAME.get(),
                                ModItems.HELMET_EXFIL.get(),
                                ModItems.HELMET_MTEK_FLUX.get(),
                                ModItems.HELMET_IHPS.get()
                        ));
                        acceptHelmetsByTier(output, java.util.List.of(
                                ModItems.HELMET_SSH68.get(),
                                ModItems.HELMET_6B7_1M.get(),
                                ModItems.HELMET_ZSH1_2M.get(),
                                ModItems.HELMET_K6_3.get(),
                                ModItems.HELMET_ALTYN.get(),
                                ModItems.HELMET_MASKA_1SH.get(),
                                ModItems.HELMET_RYST.get(),
                                ModItems.HELMET_VULKAN5.get(),
                                ModItems.HELMET_6B27.get(),
                                ModItems.HELMET_6B47.get(),
                                ModItems.HELMET_LSHZ1_PLUS.get(),
                                ModItems.HELMET_TOR_L.get()
                        ));
                        acceptHelmetsByTier(output, java.util.List.of(
                                ModItems.HELMET_GK80.get(),
                                ModItems.HELMET_QGF02.get(),
                                ModItems.HELMET_QGF03.get(),
                                ModItems.HELMET_QGF11.get(),
                                ModItems.HELMET_WJ03_RIOT.get(),
                                ModItems.HELMET_PAP_HEAVY_ASSAULT.get(),
                                ModItems.HELMET_SWAT_17.get(),
                                ModItems.HELMET_15A_SPECOPS.get(),
                                ModItems.HELMET_TYPE19_STARRY.get(),
                                ModItems.HELMET_TYPE21_HIGHCUT.get(),
                                ModItems.HELMET_NORINCO_FAST_PE.get(),
                                ModItems.HELMET_CN_NEXTGEN_HEAVY.get()
                        ));
                        // 独立头戴式防毒面具
                        output.accept(ModItems.GASMASK_US_M40.get());
                        output.accept(ModItems.GASMASK_UK_S10.get());
                        output.accept(ModItems.GASMASK_RU_GP5.get());
                        output.accept(ModItems.GASMASK_CN_MF11B.get());
                    })
                    .build()
    );

    // 创造模式标签页 2：头盔外挂配件（每大类内按 美系 T1-T4 → 俄系 T1-T4 → 中系 T1-T4 排序）
    public static final RegistryObject<CreativeModeTab> HELMET_MODULES_TAB = CREATIVE_MODE_TABS.register(
            "helmet_modules",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("creativetab.tacz_bnb.helmet_modules"))
                    .icon(() -> ModItems.HELMET_MOD_NVG_GPNVG18.get().getDefaultInstance())
                    .displayItems((parameters, output) -> {
                        // ==================== 外挂配件：每大类内按 美系 T1~T4 → 俄系 T1~T4 → 中系 T1~T4 ====================
                        // 1. 夜视仪 NVG 与护目镜
                        acceptModulesByTier(output, java.util.List.of(
                                ModItems.HELMET_MOD_NVG_PVS7.get(),
                                ModItems.HELMET_MOD_NVG_PVS14.get(),
                                ModItems.HELMET_MOD_NVG_PVS15.get(),
                                ModItems.HELMET_MOD_NVG_PVS31A.get(),
                                ModItems.HELMET_MOD_NVG_DTNVS.get(),
                                ModItems.HELMET_MOD_NVG_GPNVG18.get(),
                                ModItems.HELMET_MOD_NVG_ENVGB.get()
                        ));
                        acceptModulesByTier(output, java.util.List.of(
                                ModItems.HELMET_MOD_NVG_PNV10T.get(),
                                ModItems.HELMET_MOD_NVG_1PN105.get(),
                                ModItems.HELMET_MOD_NVG_1PN138.get(),
                                ModItems.HELMET_MOD_NVG_PN21K.get(),
                                ModItems.HELMET_MOD_NVG_DEDAL_DVS8.get(),
                                ModItems.HELMET_MOD_NVG_KATOD_ONVS.get()
                        ));
                        acceptModulesByTier(output, java.util.List.of(
                                ModItems.HELMET_MOD_NVG_CN_WGG1.get(),
                                ModItems.HELMET_MOD_NVG_CN_QGF19.get(),
                                ModItems.HELMET_MOD_NVG_CN_TYPE21_BINO.get(),
                                ModItems.HELMET_MOD_NVG_CN_NORINCO_B31.get(),
                                ModItems.HELMET_MOD_NVG_CN_QNVG4.get(),
                                ModItems.HELMET_MOD_NVG_CN_IR5118_FUSION.get()
                        ));
                        output.accept(ModItems.HELMET_MOD_GOGGLES_TACTICAL.get());

                        // 2. 导轨盔灯与战术摄像机
                        acceptModulesByTier(output, java.util.List.of(
                                ModItems.HELMET_MOD_LIGHT_SWITCH.get(),
                                ModItems.HELMET_MOD_TASK_LIGHT.get(),
                                ModItems.HELMET_MOD_LIGHT_CHARGE.get(),
                                ModItems.HELMET_MOD_LIGHT_HL1.get(),
                                ModItems.HELMET_MOD_LIGHT_X300V.get(),
                                ModItems.HELMET_MOD_CAM_MOHOC.get()
                        ));
                        acceptModulesByTier(output, java.util.List.of(
                                ModItems.HELMET_MOD_LIGHT_LUCH_M.get(),
                                ModItems.HELMET_MOD_LIGHT_6E2.get(),
                                ModItems.HELMET_MOD_LIGHT_KLESH_1S.get(),
                                ModItems.HELMET_MOD_LIGHT_ARMYTEK.get(),
                                ModItems.HELMET_MOD_LIGHT_KLESH_2P.get(),
                                ModItems.HELMET_MOD_CAM_STRELETS.get()
                        ));
                        acceptModulesByTier(output, java.util.List.of(
                                ModItems.HELMET_MOD_LIGHT_CN_UT31.get(),
                                ModItems.HELMET_MOD_LIGHT_CN_RSTAR.get(),
                                ModItems.HELMET_MOD_LIGHT_CN_SWAT_T17.get(),
                                ModItems.HELMET_MOD_LIGHT_CN_TA30C.get(),
                                ModItems.HELMET_MOD_LIGHT_CN_FENIX_TK20.get(),
                                ModItems.HELMET_MOD_CAM_CN_DSJ.get()
                        ));

                        // 3. 通讯降噪耳机
                        acceptModulesByTier(output, java.util.List.of(
                                ModItems.HELMET_MOD_HEADSET_COMTAC.get(),
                                ModItems.HELMET_MOD_HEADSET_COMTAC3.get(),
                                ModItems.HELMET_MOD_HEADSET_SORDIN.get(),
                                ModItems.HELMET_MOD_HEADSET_COMTAC6.get(),
                                ModItems.HELMET_MOD_HEADSET_OTTO.get(),
                                ModItems.HELMET_MOD_HEADSET_AMP.get()
                        ));
                        acceptModulesByTier(output, java.util.List.of(
                                ModItems.HELMET_MOD_HEADSET_GSSH01.get(),
                                ModItems.HELMET_MOD_HEADSET_6M2_1.get(),
                                ModItems.HELMET_MOD_HEADSET_SHG7R.get(),
                                ModItems.HELMET_MOD_HEADSET_GSSH_A18.get(),
                                ModItems.HELMET_MOD_HEADSET_545_COMMS.get(),
                                ModItems.HELMET_MOD_HEADSET_STRELETS_PRO.get()
                        ));
                        acceptModulesByTier(output, java.util.List.of(
                                ModItems.HELMET_MOD_HEADSET_CN_EARMOR_M32H.get(),
                                ModItems.HELMET_MOD_HEADSET_CN_SWAT_COMMS.get(),
                                ModItems.HELMET_MOD_HEADSET_CN_TYPE19_BONE.get(),
                                ModItems.HELMET_MOD_HEADSET_CN_PAP_HD.get(),
                                ModItems.HELMET_MOD_HEADSET_CN_TYPE21_TAC.get(),
                                ModItems.HELMET_MOD_HEADSET_CN_NORINCO_PRO.get()
                        ));

                        // 4. 顶部 IR 频闪与识别信标
                        acceptModulesByTier(output, java.util.List.of(
                                ModItems.HELMET_MOD_IR_STROBE.get(),
                                ModItems.HELMET_MOD_STROBE_MS2000.get(),
                                ModItems.HELMET_MOD_STROBE_VIP.get(),
                                ModItems.HELMET_MOD_STROBE_MANTA.get(),
                                ModItems.HELMET_MOD_STROBE_SPARK.get(),
                                ModItems.HELMET_MOD_STROBE_HELSTAR6.get()
                        ));
                        acceptModulesByTier(output, java.util.List.of(
                                ModItems.HELMET_MOD_STROBE_RU_MAYAK.get(),
                                ModItems.HELMET_MOD_STROBE_RU_SVETLYACHOK.get(),
                                ModItems.HELMET_MOD_STROBE_RU_FSS_BEACON.get(),
                                ModItems.HELMET_MOD_STROBE_RU_ARS_IFF.get(),
                                ModItems.HELMET_MOD_STROBE_RU_KOMAR.get(),
                                ModItems.HELMET_MOD_STROBE_RU_KORSAR.get()
                        ));
                        acceptModulesByTier(output, java.util.List.of(
                                ModItems.HELMET_MOD_STROBE_CN_UT10.get(),
                                ModItems.HELMET_MOD_STROBE_CN_UT41.get(),
                                ModItems.HELMET_MOD_STROBE_CN_SPARK_LITE.get(),
                                ModItems.HELMET_MOD_STROBE_CN_IFF_19.get(),
                                ModItems.HELMET_MOD_STROBE_CN_SAR_BEIDOU.get(),
                                ModItems.HELMET_MOD_STROBE_CN_NEXTGEN_IFF.get()
                        ));

                        // 5. 后脑配重与电池包
                        acceptModulesByTier(output, java.util.List.of(
                                ModItems.HELMET_MOD_CW_OPSCORE.get(),
                                ModItems.HELMET_MOD_CW_FERRO.get(),
                                ModItems.HELMET_MOD_CW_PVS31.get(),
                                ModItems.HELMET_MOD_COUNTERWEIGHT.get(),
                                ModItems.HELMET_MOD_CW_MOHAWK.get(),
                                ModItems.HELMET_MOD_CW_WILCOX.get()
                        ));
                        acceptModulesByTier(output, java.util.List.of(
                                ModItems.HELMET_MOD_CW_RU_6B47.get(),
                                ModItems.HELMET_MOD_CW_RU_SSO.get(),
                                ModItems.HELMET_MOD_CW_RU_WARTECH.get(),
                                ModItems.HELMET_MOD_CW_RU_STICH.get(),
                                ModItems.HELMET_MOD_CW_RU_ARS_A24.get(),
                                ModItems.HELMET_MOD_CW_RU_KATOD.get()
                        ));
                        acceptModulesByTier(output, java.util.List.of(
                                ModItems.HELMET_MOD_CW_CN_QGF11.get(),
                                ModItems.HELMET_MOD_CW_CN_STARRY_WL.get(),
                                ModItems.HELMET_MOD_CW_CN_STARRY_ARID.get(),
                                ModItems.HELMET_MOD_CW_CN_SWAT_PACK.get(),
                                ModItems.HELMET_MOD_CW_CN_TYPE21_MOHAWK.get(),
                                ModItems.HELMET_MOD_CW_CN_NORINCO_DUAL.get()
                        ));

                        // 6. 防护面罩与下颌护甲
                        acceptModulesByTier(output, java.util.List.of(
                                ModItems.HELMET_MOD_VISOR_OPSCORE_STEPIN.get(),
                                ModItems.HELMET_MOD_VISOR_EXFIL_BALLISTIC.get(),
                                ModItems.HELMET_MOD_VISOR_MANDIBLE.get(),
                                ModItems.HELMET_MOD_VISOR_OPSCORE_MANDIBLE.get(),
                                ModItems.HELMET_MOD_VISOR_CAIMAN_MANDIBLE.get(),
                                ModItems.HELMET_MOD_VISOR_BATLSKIN_VIPER.get()
                        ));
                        acceptModulesByTier(output, java.util.List.of(
                                ModItems.HELMET_MOD_VISOR_RU_LSHZ1_SHIELD.get(),
                                ModItems.HELMET_MOD_VISOR_RU_TOR_MANDIBLE.get(),
                                ModItems.HELMET_MOD_VISOR_RU_ALTYN.get(),
                                ModItems.HELMET_MOD_VISOR_RU_MASKA.get(),
                                ModItems.HELMET_MOD_VISOR_RU_RYST.get(),
                                ModItems.HELMET_MOD_VISOR_RU_VULKAN5.get()
                        ));
                        acceptModulesByTier(output, java.util.List.of(
                                ModItems.HELMET_MOD_VISOR_CN_SWAT17_SHIELD.get(),
                                ModItems.HELMET_MOD_VISOR_CN_TYPE21_VISOR.get(),
                                ModItems.HELMET_MOD_VISOR_CN_TYPE21_MANDIBLE.get(),
                                ModItems.HELMET_MOD_VISOR_CN_NORINCO_MANDIBLE.get(),
                                ModItems.HELMET_MOD_VISOR_CN_PAP_HEAVY.get(),
                                ModItems.HELMET_MOD_VISOR_CN_NEXTGEN_SHIELD.get()
                        ));
                        // 7. 三系战术防毒面具
                        output.accept(ModItems.HELMET_MOD_VISOR_GASMASK_M50.get());
                        output.accept(ModItems.HELMET_MOD_VISOR_GASMASK_PMK4.get());
                        output.accept(ModItems.HELMET_MOD_VISOR_GASMASK_FMJ08.get());
                    })
                    .build()
    );

    private static void acceptHelmetsByTier(CreativeModeTab.Output output, java.util.List<net.minecraft.world.item.Item> items) {
        items.stream()
                .sorted(java.util.Comparator.comparingInt(item ->
                        item instanceof com.taczbastion.item.TacticalHelmetItem th
                                ? th.getGearTier().ordinal() : 0))
                .forEach(output::accept);
    }

    private static void acceptModulesByTier(CreativeModeTab.Output output, java.util.List<net.minecraft.world.item.Item> items) {
        items.stream()
                .sorted(java.util.Comparator.comparingInt(item -> {
                    if (item instanceof com.taczbastion.item.HelmetModuleItem hm) {
                        var spec = com.taczbastion.item.HelmetModuleSpec.of(hm.getModelKey());
                        return spec != null ? spec.tier().ordinal() : 0;
                    }
                    return 0;
                }))
                .forEach(output::accept);
    }

    // 创造模式标签页 2：护甲 / 防弹衣与外挂护具模块（按 T1-T4 排序）
    public static final RegistryObject<CreativeModeTab> ARMOR_TAB = CREATIVE_MODE_TABS.register(
            "armor",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("creativetab.tacz_bnb.armor"))
                    .icon(() -> ModItems.JPC_2_0.get().getDefaultInstance())
                    .displayItems((parameters, output) -> {
                        // ==================== 美系 T1 ~ T4 防弹衣 + 专属护肩/护裆 ====================
                        output.accept(ModItems.M69_FLAK_VEST.get());
                        output.accept(ModItems.M1955_FLAK_VEST.get());
                        output.accept(ModItems.PASGT_VEST.get());
                        output.accept(ModItems.RBA_VEST.get());
                        output.accept(ModItems.IBA_OTV.get());
                        output.accept(ModItems.KDH_SPCS.get());
                        output.accept(ModItems.CIRAS_MARITIME.get());
                        output.accept(ModItems.JPC_2_0.get());
                        output.accept(ModItems.SPIRITUS_LV119.get());
                        output.accept(ModItems.USMC_SPC.get());
                        output.accept(ModItems.FERRO_FCPC_V5.get());
                        output.accept(ModItems.FIRSTSPEAR_STRANDHOGG.get());
                        output.accept(ModItems.USMC_PC_GEN3.get());
                        output.accept(ModItems.EAGLE_MBAV.get());
                        output.accept(ModItems.LBT_6094.get());
                        output.accept(ModItems.CRYE_AVS.get());
                        output.accept(ModItems.CRYE_CPC.get());
                        output.accept(ModItems.USMC_IMTV.get());
                        output.accept(ModItems.IOTV_GEN4.get());
                        output.accept(ModItems.MSV_VEST.get());
                        // 美系护肩 / 护裆配件
                        output.accept(ModItems.SHOULDER_MODULE_IBA.get());
                        output.accept(ModItems.GROIN_MODULE_IBA.get());
                        output.accept(ModItems.SHOULDER_MODULE_IOTV.get());
                        output.accept(ModItems.GROIN_MODULE_IOTV.get());

                        // ==================== 俄系 T1 ~ T4 防弹衣 + 专属护肩/护裆 ====================
                        output.accept(ModItems.VEST_6B2.get());
                        output.accept(ModItems.VEST_6B3.get());
                        output.accept(ModItems.VEST_6B5.get());
                        output.accept(ModItems.VEST_6B12.get());
                        output.accept(ModItems.VEST_6B13.get());
                        output.accept(ModItems.VEST_6B23_1.get());
                        output.accept(ModItems.VEST_KORA_KULON.get());
                        output.accept(ModItems.VEST_6B46.get());
                        output.accept(ModItems.VEST_ANA_M2.get());
                        output.accept(ModItems.VEST_WARTECH_TV110.get());
                        output.accept(ModItems.VEST_ARS_ARMA_A18.get());
                        output.accept(ModItems.VEST_SSO_PANTSIR.get());
                        output.accept(ModItems.VEST_MODUL_MONOLIT.get());
                        output.accept(ModItems.VEST_6B33.get());
                        output.accept(ModItems.VEST_KORUND_VM.get());
                        output.accept(ModItems.VEST_6B43.get());
                        output.accept(ModItems.BODY_ARMOR_6B45.get());
                        output.accept(ModItems.VEST_FORT_DEFENDER_2.get());
                        output.accept(ModItems.VEST_FORT_REDUT_M.get());
                        output.accept(ModItems.VEST_FORT_GLADIATOR.get());
                        // 俄系护肩 / 护裆配件
                        output.accept(ModItems.SHOULDER_MODULE_6B45.get());
                        output.accept(ModItems.GROIN_MODULE_6B45.get());
                        output.accept(ModItems.SHOULDER_MODULE_6B43.get());
                        output.accept(ModItems.GROIN_MODULE_6B43.get());
                        output.accept(ModItems.SHOULDER_MODULE_DEFENDER_2.get());
                        output.accept(ModItems.GROIN_MODULE_DEFENDER_2.get());
                        output.accept(ModItems.SHOULDER_MODULE_REDUT_M.get());
                        output.accept(ModItems.GROIN_MODULE_REDUT_M.get());
                        output.accept(ModItems.SHOULDER_MODULE_GLADIATOR.get());
                        output.accept(ModItems.GROIN_MODULE_GLADIATOR.get());

                        // ==================== 中系 T1 ~ T4 防弹衣 + 专属护肩/护裆 ====================
                        // T1 早期软甲
                        output.accept(ModItems.VEST_CN_TF95_79.get());
                        output.accept(ModItems.VEST_CN_89.get());
                        // T2 过渡复合 / 巡逻
                        output.accept(ModItems.VEST_CN_94.get());
                        output.accept(ModItems.VEST_CN_04B.get());
                        output.accept(ModItems.VEST_CN_GA_08.get());
                        // T3 轻装高机动 & 现代均衡
                        output.accept(ModItems.VEST_CN_15_SOF.get());
                        output.accept(ModItems.VEST_CN_NORINCO_LPC.get());
                        output.accept(ModItems.VEST_CN_19_LIGHT.get());
                        output.accept(ModItems.VEST_CN_21_SOF.get());
                        output.accept(ModItems.VEST_CN_06_PAP.get());
                        output.accept(ModItems.VEST_CN_12_PAP.get());
                        output.accept(ModItems.VEST_CN_21_STD.get());
                        output.accept(ModItems.VEST_CN_21_ARID.get());
                        // T4 重型模块化
                        output.accept(ModItems.VEST_CN_06.get());
                        output.accept(ModItems.VEST_CN_15_PAP.get());
                        output.accept(ModItems.VEST_CN_17_SWAT.get());
                        output.accept(ModItems.VEST_CN_NORINCO_HPC.get());
                        output.accept(ModItems.VEST_CN_21_HEAVY.get());
                        output.accept(ModItems.VEST_CN_21_PAP.get());
                        output.accept(ModItems.VEST_CN_24_NEXTGEN.get());
                        // 中系护肩 / 护裆配件
                        output.accept(ModItems.SHOULDER_MODULE_CN_06.get());
                        output.accept(ModItems.GROIN_MODULE_CN_06.get());
                        output.accept(ModItems.SHOULDER_MODULE_CN_15.get());
                        output.accept(ModItems.GROIN_MODULE_CN_15.get());
                        output.accept(ModItems.SHOULDER_MODULE_CN_17_SWAT.get());
                        output.accept(ModItems.GROIN_MODULE_CN_17_SWAT.get());
                        output.accept(ModItems.SHOULDER_MODULE_CN_NORINCO_HPC.get());
                        output.accept(ModItems.GROIN_MODULE_CN_NORINCO_HPC.get());
                        output.accept(ModItems.SHOULDER_MODULE_CN_21.get());
                        output.accept(ModItems.GROIN_MODULE_CN_21.get());
                        output.accept(ModItems.SHOULDER_MODULE_CN_21_PAP.get());
                        output.accept(ModItems.GROIN_MODULE_CN_21_PAP.get());
                        output.accept(ModItems.SHOULDER_MODULE_CN_24.get());
                        output.accept(ModItems.GROIN_MODULE_CN_24.get());
                    })
                    .build()
    );

    // 创造模式标签页 4：弹挂（美系 T1-T4 → 俄系 T1-T4 → 中系 T1-T4，共 30 款）
    public static final RegistryObject<CreativeModeTab> CHEST_RIGS_TAB = CREATIVE_MODE_TABS.register(
            "chest_rigs",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("creativetab.tacz_bnb.chest_rigs"))
                    .icon(() -> ModItems.RIG_US_SPIRITUS_MK5.get().getDefaultInstance())
                    .displayItems((parameters, output) -> {
                        // 美系 T1 ~ T4
                        output.accept(ModItems.RIG_US_M1956.get());
                        output.accept(ModItems.RIG_US_ALICE_LC2.get());
                        output.accept(ModItems.RIG_US_LBV88.get());
                        output.accept(ModItems.RIG_US_FLC_MOLLE.get());
                        output.accept(ModItems.RIG_US_TAP_OCP.get());
                        output.accept(ModItems.RIG_US_EAGLE_RRV.get());
                        output.accept(ModItems.RIG_US_MAYFLOWER_UW.get());
                        output.accept(ModItems.RIG_US_HALEY_D3CRM.get());
                        output.accept(ModItems.RIG_US_SPIRITUS_MK5.get());
                        output.accept(ModItems.RIG_US_CRYE_AIRLITE.get());
                        // 俄系 T1 ~ T4
                        output.accept(ModItems.RIG_RU_LIFCHIK.get());
                        output.accept(ModItems.RIG_RU_POYAS_A.get());
                        output.accept(ModItems.RIG_RU_6SH92.get());
                        output.accept(ModItems.RIG_RU_GRAD2.get());
                        output.accept(ModItems.RIG_RU_SMERSH_AK.get());
                        output.accept(ModItems.RIG_RU_6SH112.get());
                        output.accept(ModItems.RIG_RU_ALPHA_RIG.get());
                        output.accept(ModItems.RIG_RU_6SH117.get());
                        output.accept(ModItems.RIG_RU_WARTECH_MK3.get());
                        output.accept(ModItems.RIG_RU_ARS_ARMA_D3CR.get());
                        // 中系 T1 ~ T4
                        output.accept(ModItems.TYPE_56_CHEST_RIG.get());
                        output.accept(ModItems.RIG_CN_TYPE81.get());
                        output.accept(ModItems.RIG_CN_TYPE95_01.get());
                        output.accept(ModItems.RIG_CN_TYPE07_WL.get());
                        output.accept(ModItems.RIG_CN_TYPE07_ARID.get());
                        output.accept(ModItems.RIG_CN_SWAT_TAC.get());
                        output.accept(ModItems.RIG_CN_TYPE15_SOF.get());
                        output.accept(ModItems.RIG_CN_TYPE19_STARRY.get());
                        output.accept(ModItems.RIG_CN_TYPE21_MICRO.get());
                        output.accept(ModItems.RIG_CN_NORINCO_HEAVY.get());
                    })
                    .build()
    );

    // 创造模式标签页 4：防弹插板
    public static final RegistryObject<CreativeModeTab> PLATES_TAB = CREATIVE_MODE_TABS.register(
            "plates",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("creativetab.tacz_bnb.plates"))
                    .icon(() -> ModItems.PLATE_NIJ_4_ESAPI.get().getDefaultInstance())
                    .displayItems((parameters, output) -> {
                        output.accept(ModItems.PLATE_NIJ_2.get());
                        output.accept(ModItems.PLATE_NIJ_3A.get());
                        output.accept(ModItems.PLATE_NIJ_3.get());
                        output.accept(ModItems.PLATE_INTERCEPTOR_ISAPO.get());
                        output.accept(ModItems.PLATE_STEEL_3_PLUS.get());
                        output.accept(ModItems.PLATE_SWIMMER_CUT_3_PLUS.get());
                        output.accept(ModItems.PLATE_SAPI.get());
                        output.accept(ModItems.PLATE_NIJ_RF2.get());
                        output.accept(ModItems.PLATE_SOCOM_SPEAR.get());
                        output.accept(ModItems.PLATE_NIJ_4_ESAPI.get());
                        output.accept(ModItems.PLATE_ESAPI_REV_G.get());
                        output.accept(ModItems.PLATE_ESAPI_REV_J.get());
                        output.accept(ModItems.PLATE_NIJ_RF3.get());
                        output.accept(ModItems.PLATE_XSAPI.get());
                        output.accept(ModItems.PLATE_MSAPI.get());
                        // 俄系插板
                        output.accept(ModItems.PLATE_6B13_ARAMID.get());
                        output.accept(ModItems.PLATE_KORA_KULON_BR2.get());
                        output.accept(ModItems.PLATE_6B12_STEEL.get());
                        output.accept(ModItems.PLATE_6B23_1_STEEL.get());
                        output.accept(ModItems.PLATE_MODUL_MONOLIT.get());
                        output.accept(ModItems.PLATE_KORUND_VM_STEEL.get());
                        output.accept(ModItems.PLATE_6B23_2_CERAMIC.get());
                        output.accept(ModItems.PLATE_FORT_DEFENDER_2.get());
                        output.accept(ModItems.PLATE_GRANIT_4.get());
                        output.accept(ModItems.PLATE_KORUND_VMK_CERAMIC.get());
                        output.accept(ModItems.PLATE_GRANIT_4M.get());
                        output.accept(ModItems.PLATE_FORT_GLADIATOR.get());
                        output.accept(ModItems.PLATE_GRANIT_5A.get());
                        output.accept(ModItems.PLATE_GRANIT_6A.get());
                        output.accept(ModItems.PLATE_FORT_REDUT_T5.get());
                        // 中系插板
                        output.accept(ModItems.PLATE_GA_2_ARAMID.get());
                        output.accept(ModItems.PLATE_04_STEEL.get());
                        output.accept(ModItems.PLATE_GA_4_PE.get());
                        output.accept(ModItems.PLATE_15_PE_LIGHT.get());
                        output.accept(ModItems.PLATE_06_ALUMINA.get());
                        output.accept(ModItems.PLATE_GA_5_ALUMINA.get());
                        output.accept(ModItems.PLATE_19_PE_SIC.get());
                        output.accept(ModItems.PLATE_15_SIC.get());
                        output.accept(ModItems.PLATE_WJ_ASSAULT_GA5.get());
                        output.accept(ModItems.PLATE_21_STD_SIC.get());
                        output.accept(ModItems.PLATE_GA_6_SIC.get());
                        output.accept(ModItems.PLATE_21_ENH_SIC.get());
                        output.accept(ModItems.PLATE_NORINCO_B4C.get());
                        output.accept(ModItems.PLATE_21_B4C_SOF.get());
                        output.accept(ModItems.PLATE_PLA_HEAVY_B4C.get());
                    })
                    .build()
    );

    // 创造模式标签页 5：魔术贴国旗 / 士气章
    public static final RegistryObject<CreativeModeTab> PATCHES_TAB = CREATIVE_MODE_TABS.register(
            "patches",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("creativetab.tacz_bnb.patches"))
                    .icon(() -> ModItems.FLAG_PATCH_CN.get().getDefaultInstance())
                    .displayItems((parameters, output) -> {
                        output.accept(ModItems.FLAG_PATCH_US.get());
                        output.accept(ModItems.FLAG_PATCH_RU.get());
                        output.accept(ModItems.FLAG_PATCH_CN.get());
                        output.accept(ModItems.FLAG_PATCH_UN.get());
                        output.accept(ModItems.FLAG_PATCH_MEDIC.get());
                        output.accept(ModItems.FLAG_PATCH_TACTICAL.get());
                    })
                    .build()
    );

    // 创造模式标签页 6：爆破与战术投掷物（按 破片/进攻/温压 → 闪光/多响 → 烟幕/抗热成像 → 燃烧/白磷/催泪，每大类内 美系 T1-T4 → 俄系 T1-T4 → 中系 T1-T4 排序）
    public static final RegistryObject<CreativeModeTab> THROWABLES_TAB = CREATIVE_MODE_TABS.register(
            "throwables",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("creativetab.tacz_bnb.throwables"))
                    .icon(() -> BlastItems.getItem("grenade_us_m67").getDefaultInstance())
                    .displayItems((parameters, output) -> {
                        // 1. 破片 / 进攻型震荡 / 温压云爆
                        acceptThrowablesGroup(output, spec ->
                                spec.category() == GrenadeSpec.Category.FRAG
                                        || spec.category() == GrenadeSpec.Category.OFFENSIVE
                                        || spec.category() == GrenadeSpec.Category.THERMOBARIC);
                        // 2. 闪光震撼 / 多响连爆
                        acceptThrowablesGroup(output, spec ->
                                spec.category() == GrenadeSpec.Category.FLASH
                                        || spec.category() == GrenadeSpec.Category.MULTI_FLASH);
                        // 3. 战术烟幕 / 抗热成像屏蔽烟幕
                        acceptThrowablesGroup(output, spec ->
                                spec.category() == GrenadeSpec.Category.SMOKE
                                        || spec.category() == GrenadeSpec.Category.IR_SMOKE);
                        // 4. 燃烧 / 白磷 / CS 催泪 / 特种气雾与腐蚀雾弹
                        acceptThrowablesGroup(output, spec ->
                                spec.category() == GrenadeSpec.Category.INCENDIARY
                                        || spec.category() == GrenadeSpec.Category.WHITE_PHOSPHORUS
                                        || spec.category() == GrenadeSpec.Category.TEAR_GAS
                                        || spec.category() == GrenadeSpec.Category.TOXIC_GAS
                                        || spec.category() == GrenadeSpec.Category.CORROSIVE_GAS);
                    })
                    .build()
    );

    // 创造模式标签页 7：阵地布设爆破与排爆工具
    public static final RegistryObject<CreativeModeTab> DEMOLITION_TAB = CREATIVE_MODE_TABS.register(
            "demolition",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("creativetab.tacz_bnb.demolition"))
                    .icon(() -> BlastItems.TOOL_DETONATOR_M57.get().getDefaultInstance())
                    .displayItems((parameters, output) -> {
                        // 1. 战术起爆、排爆与工兵工具 (7)
                        output.accept(BlastItems.TOOL_DETONATOR_M57.get());
                        output.accept(BlastItems.TOOL_DETONATOR_RU_PM4.get());
                        output.accept(BlastItems.TOOL_TRIPWIRE_KIT.get());
                        output.accept(BlastItems.TOOL_DEFUSE_PLIERS.get());
                        output.accept(BlastItems.TOOL_ETOOL_US_M1967.get());
                        output.accept(BlastItems.TOOL_ETOOL_RU_MPL50.get());
                        output.accept(BlastItems.TOOL_ETOOL_CN_WJQ308.get());
                        // 2. 遥控 C4 / 工程装药 (6): US -> RU -> CN
                        acceptOrdnanceGroup(output, spec -> spec.kind() == OrdnanceSpec.OrdnanceKind.REMOTE_C4);
                        // 3. 定向阔剑地雷 (6): US -> RU -> CN
                        acceptOrdnanceGroup(output, spec -> spec.kind() == OrdnanceSpec.OrdnanceKind.CLAYMORE);
                        // 4. 压发与弹跳空爆雷 (6): US -> RU -> CN
                        acceptOrdnanceGroup(output, spec ->
                                spec.kind() == OrdnanceSpec.OrdnanceKind.PRESSURE_MINE
                                        || spec.kind() == OrdnanceSpec.OrdnanceKind.BOUNCING_MINE);
                        // 5. CQB 定向破门爆破条 (3): US -> RU -> CN
                        acceptOrdnanceGroup(output, spec -> spec.kind() == OrdnanceSpec.OrdnanceKind.BREACH_CHARGE);
                    })
                    .build()
    );

    // 创造模式标签页 8：TACZ：壁垒与爆破（工作台、靶场假人、手雷补给箱等基础设施）
    public static final RegistryObject<CreativeModeTab> MISC_TAB = CREATIVE_MODE_TABS.register(
            "misc",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("creativetab.tacz_bnb.misc"))
                    .icon(() -> ModItems.ARMOR_WORKBENCH.get().getDefaultInstance())
                    .displayItems((parameters, output) -> {
                        output.accept(ModItems.ARMOR_WORKBENCH.get());
                        output.accept(ModItems.ORDNANCE_WORKBENCH.get());
                        output.accept(ModItems.BALLISTIC_DUMMY.get());
                        output.accept(ModItems.LINKED_BALLISTIC_DUMMY.get());
                        output.accept(BlastItems.ORDNANCE_CRATE_IRON.get());
                        output.accept(BlastItems.ORDNANCE_CRATE_DIAMOND.get());
                    })
                    .build()
    );

    private static void acceptOrdnanceGroup(
            CreativeModeTab.Output output,
            java.util.function.Predicate<OrdnanceSpec> filter
    ) {
        for (OrdnanceSpec.Faction faction : new OrdnanceSpec.Faction[]{
                OrdnanceSpec.Faction.US, OrdnanceSpec.Faction.RU, OrdnanceSpec.Faction.CN
        }) {
            OrdnanceSpec.byFaction(faction).stream()
                    .filter(filter)
                    .forEach(spec -> {
                        net.minecraft.world.item.Item item = BlastItems.getOrdnanceItem(spec.id());
                        if (item != null) {
                            output.accept(item);
                        }
                    });
        }
    }

    private static void acceptThrowablesGroup(
            CreativeModeTab.Output output,
            java.util.function.Predicate<GrenadeSpec> filter
    ) {
        for (GrenadeSpec.Faction faction : new GrenadeSpec.Faction[]{
                GrenadeSpec.Faction.US, GrenadeSpec.Faction.RU, GrenadeSpec.Faction.CN
        }) {
            GrenadeSpec.byFaction(faction).stream()
                    .filter(filter)
                    .sorted(java.util.Comparator.comparingInt(spec -> spec.tier().ordinal()))
                    .forEach(spec -> {
                        net.minecraft.world.item.Item item = BlastItems.getItem(spec.id());
                        if (item != null) {
                            output.accept(item);
                        }
                    });
        }
    }

    public TaczBastionMod(FMLJavaModLoadingContext context) {
        IEventBus modEventBus = context.getModEventBus();
        modEventBus.addListener(this::commonSetup);
        modEventBus.addListener(this::onModConfigChange);

        // 把物品、方块、实体、界面菜单、配方类型、创造模式标签页挂到 Forge 加载总线上
        ModBlocks.register(modEventBus);
        ModItems.register(modEventBus);
        ModEntities.register(modEventBus);
        ModMenus.register(modEventBus);
        ModRecipes.register(modEventBus);
        ModLootModifiers.register(modEventBus);
        ModSounds.register(modEventBus);
        BlastBlocks.register(modEventBus);
        BlastItems.register(modEventBus);
        BlastEntities.register(modEventBus);
        BlastSounds.register(modEventBus);
        CREATIVE_MODE_TABS.register(modEventBus);

        // 注册游戏内事件监听并加载配置文件
        MinecraftForge.EVENT_BUS.register(this);
        context.registerConfig(ModConfig.Type.COMMON, BastionConfig.SPEC);
        context.registerConfig(ModConfig.Type.CLIENT, BastionConfig.CLIENT_SPEC);
        net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(
                net.minecraftforge.api.distmarker.Dist.CLIENT,
                () -> () -> com.taczbastion.client.ClientSetup.registerConfigScreen(context)
        );
    }

    private void commonSetup(final FMLCommonSetupEvent event) {
        BastionNetwork.register();
        event.enqueueWork(BallisticDamageHandler::registerDummyHeadshotBox);
        LOGGER.info("TACZ: Bastion & Ordnance initialized.");
    }

    private void onModConfigChange(final ModConfigEvent event) {
        // 避免 TACZ 配置重载时清空自定义爆头判定盒
        if (event instanceof ModConfigEvent.Loading || event instanceof ModConfigEvent.Reloading) {
            BallisticDamageHandler.registerDummyHeadshotBox();
        }
    }

    @SubscribeEvent
    public void onServerStarted(ServerStartedEvent event) {
        BallisticDamageHandler.registerDummyHeadshotBox();
    }
}
