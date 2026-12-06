package com.taczbastion.registry;

import com.taczbastion.TaczBastionMod;
import com.taczbastion.item.BallisticDummyItem;
import com.taczbastion.item.BallisticPlateItem;
import com.taczbastion.item.ChestRigItem;
import com.taczbastion.item.FlagPatchItem;
import com.taczbastion.item.HelmetModuleItem;
import com.taczbastion.item.LinkedBallisticDummyItem;
import com.taczbastion.item.ModularArmorPieceItem;
import com.taczbastion.item.PlateCarrierItem;
import com.taczbastion.item.TacticalHelmetItem;
import com.taczbastion.workbench.WorkbenchBlockItem;
import com.taczbastion.workbench.WorkbenchStation;
import net.minecraft.world.item.Item;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * 物品注册表：所有头盔、防弹衣、弹挂、防弹插板都在这里注册
 */
public final class ModItems {
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, TaczBastionMod.MODID);

    // ==================== 战术头盔 ====================
    // [T1 · 越战钢盔] 美军 M1 钢盔：锰钢外盔+衬垫，偏防弹片无现代防弹评级（18% 爆头减伤，12% 防破片，无导轨/NVG）
    public static final RegistryObject<Item> HELMET_M1 = ITEMS.register(
            "helmet_m1",
            () -> new TacticalHelmetItem("helmet_m1", 0.18f, 1.75f, 85, 1.5, false, false, 0.12f, false)
    );
    // [T1~T2 · 冷战凯夫拉] 美军 PASGT 凯夫拉盔：多层芳纶重型防破片全盔（26% 爆头减伤，28% 防破片，无导轨/NVG）
    public static final RegistryObject<Item> HELMET_PASGT = ITEMS.register(
            "helmet_pasgt",
            () -> new TacticalHelmetItem("helmet_pasgt", 0.26f, 1.58f, 115, 2.0, false, false, 0.28f, false)
    );
    // [T1~T2 · 装甲车组] 美军 CVC DH-132 装甲车组防弹盔：防车内崩落破片 + 内置全包耳降噪通信耳麦（24% 爆头减伤，25% 防破片）
    public static final RegistryObject<Item> HELMET_CVC_DH132 = ITEMS.register(
            "helmet_cvc_dh132",
            () -> new TacticalHelmetItem("helmet_cvc_dh132", 0.24f, 1.60f, 110, 1.8, false, false, 0.25f, true)
    );
    // [T2 · 千禧年常规军] 美军 MICH-2000 / ACH：致密芳纶 NIJ IIIA 全盔+前额 NVG 底座（32% 爆头减伤，22% 防破片，无侧导轨）
    public static final RegistryObject<Item> HELMET_MICH_2000 = ITEMS.register(
            "helmet_mich_2000",
            () -> new TacticalHelmetItem("helmet_mich_2000", 0.32f, 1.48f, 120, 2.2, true, false, 0.22f, false, false, TacticalHelmetItem.SLOTS_FULL_SHELL_NVG)
    );
    // [T2 · 早期特战高切] 美军 MICH-2001：狼棕高切露耳+Wilcox 底座（31% 爆头减伤，18% 防破片，无出厂侧导轨）
    public static final RegistryObject<Item> HELMET_MICH_2001 = ITEMS.register(
            "helmet_mich_2001",
            () -> new TacticalHelmetItem("helmet_mich_2001", 0.31f, 1.50f, 110, 2.0, true, false, 0.18f, false, false, TacticalHelmetItem.SLOTS_FULL_SHELL_NVG)
    );
    // [T2~T3 · 海军陆战队] 美军 USMC ECH 增强型作战头盔：UHMWPE 超高聚乙烯壳，具备抗近距步枪弹与高防破片（40% 爆头减伤，32% 防破片，无侧导轨）
    public static final RegistryObject<Item> HELMET_USMC_ECH = ITEMS.register(
            "helmet_usmc_ech",
            () -> new TacticalHelmetItem("helmet_usmc_ech", 0.40f, 1.36f, 155, 2.8, true, false, 0.32f, false, false, TacticalHelmetItem.SLOTS_FULL_SHELL_NVG)
    );
    // 参数：爆头减伤比例(0.35=35%)、爆头伤害倍率上限(1.45倍)、最大耐久(120)、附加原版护甲值(2.5)
    public static final RegistryObject<Item> OPS_CORE_FAST_MT = ITEMS.register(
            "ops_core_fast_mt",
            () -> new TacticalHelmetItem(0.35f, 1.45f, 120, 2.5)
    );
    // [T3~T4 · 超轻高切] Ops-Core FAST SF：碳纤/PE 混合超轻高切，全模块化+面罩（36% 爆头减伤，20% 防破片）
    public static final RegistryObject<Item> HELMET_FAST_SF = ITEMS.register(
            "helmet_fast_sf",
            () -> new TacticalHelmetItem("helmet_fast_sf", 0.36f, 1.42f, 125, 2.4, true, true, 0.20f, false)
    );
    // [T3 · 分体双壳] Crye Precision AirFrame：专利错层双壳通风泄压，全系最高爆炸冲击波泄压减伤（35% 爆头减伤，36% 防破片）
    public static final RegistryObject<Item> HELMET_AIRFRAME = ITEMS.register(
            "helmet_airframe",
            () -> new TacticalHelmetItem("helmet_airframe", 0.35f, 1.44f, 135, 2.5, true, true, 0.36f, false)
    );
    // [T3 · 几何导轨] Team Wendy EXFIL Ballistic：Zorbium 抗钝击+V50 高防破片+BOA 旋钮（37% 爆头减伤，24% 防破片）
    public static final RegistryObject<Item> HELMET_EXFIL = ITEMS.register(
            "helmet_exfil",
            () -> new TacticalHelmetItem("helmet_exfil", 0.37f, 1.40f, 135, 2.5, true, true, 0.24f, false)
    );
    // [T3 · 无螺栓高切] MTEK FLUX：无钻孔连续 UHMWPE 一体壳+M-LOK 侧轨（38% 爆头减伤，22% 防破片）
    public static final RegistryObject<Item> HELMET_MTEK_FLUX = ITEMS.register(
            "helmet_mtek_flux",
            () -> new TacticalHelmetItem("helmet_mtek_flux", 0.38f, 1.38f, 140, 2.6, true, true, 0.22f, false)
    );
    // [T4 · 美军现役旗舰] IHPS 综合头部防护系统：PE/芳纶混合旗舰壳+下颌/面罩接口，顶级防护（44% 爆头减伤，35% 防破片）
    public static final RegistryObject<Item> HELMET_IHPS = ITEMS.register(
            "helmet_ihps",
            () -> new TacticalHelmetItem("helmet_ihps", 0.44f, 1.32f, 165, 3.0, true, true, 0.35f, false)
    );

    // -------------------- 俄系 / 苏系头盔 --------------------
    // [T1 · 苏军冷战经典钢盔] SSh-68：经典大弧度冲压钢盔，基础防破片与手枪弹（20% 爆头减伤，15% 防破片）
    public static final RegistryObject<Item> HELMET_SSH68 = ITEMS.register(
            "helmet_ssh68",
            () -> new TacticalHelmetItem("helmet_ssh68", 0.20f, 1.70f, 95, 1.6, false, false, 0.15f, false)
    );
    // [T2 · 俄军早期芳纶] 6B7-1M：EMR 数码迷彩盔罩+芳纶复合材料（29% 爆头减伤，24% 防破片）
    public static final RegistryObject<Item> HELMET_6B7_1M = ITEMS.register(
            "helmet_6b7_1m",
            () -> new TacticalHelmetItem("helmet_6b7_1m", 0.29f, 1.52f, 115, 2.0, false, false, 0.24f, false)
    );
    // [T2~T3 · 俄内卫防暴突击] ZSh-1-2M：加厚护耳+自带可翻折防暴面盾（33% 爆头减伤，26% 防破片）
    public static final RegistryObject<Item> HELMET_ZSH1_2M = ITEMS.register(
            "helmet_zsh1_2m",
            () -> new TacticalHelmetItem("helmet_zsh1_2m", 0.33f, 1.48f, 130, 2.4, false, true, 0.26f, false, true)
    );
    // [T3 · 钛合金重盔] K6-3：厚重冲压钛合金壳体+自带可翻折钛合金面罩（42% 爆头减伤，38% 防破片，硬壳抗步枪 + 极重闷声）
    public static final RegistryObject<Item> HELMET_K6_3 = ITEMS.register(
            "helmet_k6_3",
            () -> new TacticalHelmetItem("helmet_k6_3", 0.42f, 1.28f, 200, 3.4, false, true, 0.38f, false, true)
    );
    // [T4 · 传奇电焊重盔] Altyn 阿尔金：钛合金重壳+内置无线电削峰（46% 爆头减伤，42% 防破片，硬壳抗步枪 + 重度闷声）
    public static final RegistryObject<Item> HELMET_ALTYN = ITEMS.register(
            "helmet_altyn",
            () -> new TacticalHelmetItem("helmet_altyn", 0.46f, 1.24f, 220, 3.8, false, true, 0.42f, true)
    );
    // [T4 · 重型突击盔] Maska-1Sh：深护耳全钢加厚重盔，极致正面与侧面硬扛（48% 爆头减伤，44% 防破片，高跳弹 + 极重闷声）
    public static final RegistryObject<Item> HELMET_MASKA_1SH = ITEMS.register(
            "helmet_maska_1sh",
            () -> new TacticalHelmetItem("helmet_maska_1sh", 0.48f, 1.22f, 235, 4.0, false, true, 0.44f, false)
    );
    // [T4 · 山猫-T 钛合金] Rys-T：阿尔金升级版钛合金重盔+内置电台削峰，极致重甲防护（50% 爆头减伤，45% 防破片，硬壳抗步枪 + 重度闷声）
    public static final RegistryObject<Item> HELMET_RYST = ITEMS.register(
            "helmet_ryst",
            () -> new TacticalHelmetItem("helmet_ryst", 0.50f, 1.20f, 245, 4.0, false, true, 0.45f, true)
    );
    // [T4 · 火山-5 超重突击] Vulkan-5：俄系最强重型破门突击头盔，极致防步枪与防爆（54% 爆头减伤，48% 防破片，极重闷声）
    public static final RegistryObject<Item> HELMET_VULKAN5 = ITEMS.register(
            "helmet_vulkan5",
            () -> new TacticalHelmetItem("helmet_vulkan5", 0.54f, 1.15f, 270, 4.4, false, true, 0.48f, false)
    );
    // [T2~T3 · 俄军模块化过渡] 6B27：EMR 迷彩盔罩+前额夜视仪底座（32% 爆头减伤，25% 防破片，无侧导轨）
    public static final RegistryObject<Item> HELMET_6B27 = ITEMS.register(
            "helmet_6b27",
            () -> new TacticalHelmetItem("helmet_6b27", 0.32f, 1.48f, 125, 2.3, true, false, 0.25f, false, false, TacticalHelmetItem.SLOTS_FULL_SHELL_NVG)
    );
    // [T3 · “勇士”制式头盔] 6B47：俄军现役主力，EMR 盔罩+单侧导轨+夜视仪底座（35% 爆头减伤，28% 防破片，仅左侧导轨）
    public static final RegistryObject<Item> HELMET_6B47 = ITEMS.register(
            "helmet_6b47",
            () -> new TacticalHelmetItem("helmet_6b47", 0.35f, 1.44f, 140, 2.6, true, false, 0.28f, false, false, TacticalHelmetItem.SLOTS_6B47)
    );
    // [T3~T4 · 俄特战高切] LShZ-1+：俄特种部队高切模块化盔，双侧导轨+三孔底座（37% 爆头减伤，24% 防破片）
    public static final RegistryObject<Item> HELMET_LSHZ1_PLUS = ITEMS.register(
            "helmet_lshz1_plus",
            () -> new TacticalHelmetItem("helmet_lshz1_plus", 0.37f, 1.40f, 135, 2.6, true, true, 0.24f, false)
    );
    // [T4 · 俄现役高切旗舰] Tor-L：高防护芳纶高切盔，双侧导轨+三孔底座+面罩接口（40% 爆头减伤，28% 防破片）
    public static final RegistryObject<Item> HELMET_TOR_L = ITEMS.register(
            "helmet_tor_l",
            () -> new TacticalHelmetItem("helmet_tor_l", 0.40f, 1.36f, 150, 2.8, true, true, 0.28f, false)
    );

    // -------------------- 中系 / PLA / 武警 / 特警头盔 --------------------
    // [T1 · 经典冲压钢盔] GK80：国产第一代制式冲压钢盔，外撇翻边防破片（20% 爆头减伤，15% 防破片）
    public static final RegistryObject<Item> HELMET_GK80 = ITEMS.register(
            "helmet_gk80",
            () -> new TacticalHelmetItem("helmet_gk80", 0.20f, 1.70f, 95, 1.6, false, false, 0.15f, false)
    );
    // [T2 · 早期芳纶全盔] QGF-02：无檐紧凑芳纶复合盔+99/07 丛林盔罩（27% 爆头减伤，22% 防破片）
    public static final RegistryObject<Item> HELMET_QGF02 = ITEMS.register(
            "helmet_qgf02",
            () -> new TacticalHelmetItem("helmet_qgf02", 0.27f, 1.54f, 110, 1.9, false, false, 0.22f, false)
    );
    // [T2 · 全军制式芳纶] QGF-03：经典微翘帽檐+全包护耳+07 林地数码盔罩（30% 爆头减伤，25% 防破片）
    public static final RegistryObject<Item> HELMET_QGF03 = ITEMS.register(
            "helmet_qgf03",
            () -> new TacticalHelmetItem("helmet_qgf03", 0.30f, 1.50f, 120, 2.1, false, false, 0.25f, false)
    );
    // [T2~T3 · 轻量化改进盔] QGF-11：修长流线壳体+07 荒漠数码+集成式单孔底座与紧凑导轨（33% 爆头减伤，26% 防破片，全包护耳无导轨耳机）
    public static final RegistryObject<Item> HELMET_QGF11 = ITEMS.register(
            "helmet_qgf11",
            () -> new TacticalHelmetItem("helmet_qgf11", 0.33f, 1.46f, 125, 2.3, true, false, 0.26f, false, false, TacticalHelmetItem.SLOTS_QGF11)
    );
    // [T2 · 武警防暴处突] WJ-03 武警防暴盔：光滑高圆壳+皮质护颈帘+自带可翻折防暴面盾（25% 爆头减伤，20% 防破片）
    public static final RegistryObject<Item> HELMET_WJ03_RIOT = ITEMS.register(
            "helmet_wj03_riot",
            () -> new TacticalHelmetItem("helmet_wj03_riot", 0.25f, 1.60f, 115, 1.8, false, true, 0.20f, false, true)
    );
    // [T3 · 武警特勤重盔] 武警重型突击防弹盔：深护耳全包重壳+前额防弹眉梁+面罩接口（39% 爆头减伤，35% 防破片）
    public static final RegistryObject<Item> HELMET_PAP_HEAVY_ASSAULT = ITEMS.register(
            "helmet_pap_heavy_assault",
            () -> new TacticalHelmetItem("helmet_pap_heavy_assault", 0.39f, 1.37f, 165, 3.1, false, true, 0.35f, false)
    );
    // [T3 · 公安特警高切] 17式特警高切模块化盔：藏青磨砂壳+双侧导轨+三孔底座+面罩接口（36% 爆头减伤，24% 防破片）
    public static final RegistryObject<Item> HELMET_SWAT_17 = ITEMS.register(
            "helmet_swat_17",
            () -> new TacticalHelmetItem("helmet_swat_17", 0.36f, 1.42f, 135, 2.5, true, true, 0.24f, false)
    );
    // [T3~T4 · 军用高切过渡] 15A 特战高切盔：顶部双加强脊+双侧导轨+三孔底座（38% 爆头减伤，27% 防破片）
    public static final RegistryObject<Item> HELMET_15A_SPECOPS = ITEMS.register(
            "helmet_15a_specops",
            () -> new TacticalHelmetItem("helmet_15a_specops", 0.38f, 1.38f, 145, 2.7, true, true, 0.27f, false)
    );
    // [T3~T4 · 星空全包主力] 19式“星空”战术头盔：21 星空林地+半高切护耳+三孔底座+紧凑导轨（39% 爆头减伤，30% 防破片，全包护耳无导轨耳机）
    public static final RegistryObject<Item> HELMET_TYPE19_STARRY = ITEMS.register(
            "helmet_type19_starry",
            () -> new TacticalHelmetItem("helmet_type19_starry", 0.39f, 1.37f, 150, 2.8, true, false, 0.30f, false, false, TacticalHelmetItem.SLOTS_QGF11)
    );
    // [T4 · 星空高切特战] 21式“星空”高切头盔：21 星空荒漠+分段双槽导轨+交叉弹力绳+三孔底座（41% 爆头减伤，29% 防破片）
    public static final RegistryObject<Item> HELMET_TYPE21_HIGHCUT = ITEMS.register(
            "helmet_type21_highcut",
            () -> new TacticalHelmetItem("helmet_type21_highcut", 0.41f, 1.35f, 155, 2.9, true, true, 0.29f, false)
    );
    // [T4 · 超轻 PE 旗舰] 北方工业 UHMWPE 高切头盔：无螺栓一体高切+顶部加强脊+一体化底座（43% 爆头减伤，31% 防破片）
    public static final RegistryObject<Item> HELMET_NORINCO_FAST_PE = ITEMS.register(
            "helmet_norinco_fast_pe",
            () -> new TacticalHelmetItem("helmet_norinco_fast_pe", 0.43f, 1.33f, 160, 3.0, true, true, 0.31f, false)
    );
    // [T4 · 新一代重型突击] 国产新一代重型全防护突击头盔：双层附加重甲+侧翼护颈+内置通讯+导轨（45% 爆头减伤，40% 防破片）
    public static final RegistryObject<Item> HELMET_CN_NEXTGEN_HEAVY = ITEMS.register(
            "helmet_cn_nextgen_heavy",
            () -> new TacticalHelmetItem("helmet_cn_nextgen_heavy", 0.45f, 1.30f, 190, 3.5, true, true, 0.40f, true)
    );

    // -------------------- 独立头戴式防毒面具（直戴头盔槽 / 全气溶胶与神经毒气免疫） --------------------
    public static final RegistryObject<Item> GASMASK_US_M40 = ITEMS.register(
            "gasmask_us_m40",
            () -> TacticalHelmetItem.standaloneGasMask("gasmask_us_m40", 0.06f, 1.88f, 95, 0.8, 0.08f)
    );
    public static final RegistryObject<Item> GASMASK_UK_S10 = ITEMS.register(
            "gasmask_uk_s10",
            () -> TacticalHelmetItem.standaloneGasMask("gasmask_uk_s10", 0.08f, 1.85f, 105, 1.0, 0.10f)
    );
    public static final RegistryObject<Item> GASMASK_RU_GP5 = ITEMS.register(
            "gasmask_ru_gp5",
            () -> TacticalHelmetItem.standaloneGasMask("gasmask_ru_gp5", 0.04f, 1.92f, 85, 0.6, 0.06f)
    );
    public static final RegistryObject<Item> GASMASK_CN_MF11B = ITEMS.register(
            "gasmask_cn_mf11b",
            () -> TacticalHelmetItem.standaloneGasMask("gasmask_cn_mf11b", 0.07f, 1.86f, 100, 0.9, 0.09f)
    );

    // ==================== 模块化头盔外挂配件 ====================
    public static final RegistryObject<Item> HELMET_MOD_NVG_PVS14 = ITEMS.register(
            "helmet_mod_nvg_pvs14",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.NVG, "helmet_mod_nvg_pvs14")
    );
    public static final RegistryObject<Item> HELMET_MOD_NVG_GPNVG18 = ITEMS.register(
            "helmet_mod_nvg_gpnvg18",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.NVG, "helmet_mod_nvg_gpnvg18")
    );
    public static final RegistryObject<Item> HELMET_MOD_NVG_PVS7 = ITEMS.register(
            "helmet_mod_nvg_pvs7",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.NVG, "helmet_mod_nvg_pvs7")
    );
    public static final RegistryObject<Item> HELMET_MOD_NVG_PVS15 = ITEMS.register(
            "helmet_mod_nvg_pvs15",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.NVG, "helmet_mod_nvg_pvs15")
    );
    public static final RegistryObject<Item> HELMET_MOD_NVG_PVS31A = ITEMS.register(
            "helmet_mod_nvg_pvs31a",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.NVG, "helmet_mod_nvg_pvs31a")
    );
    public static final RegistryObject<Item> HELMET_MOD_NVG_DTNVS = ITEMS.register(
            "helmet_mod_nvg_dtnvs",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.NVG, "helmet_mod_nvg_dtnvs")
    );
    public static final RegistryObject<Item> HELMET_MOD_NVG_ENVGB = ITEMS.register(
            "helmet_mod_nvg_envgb",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.NVG, "helmet_mod_nvg_envgb")
    );
    // 俄系夜视仪 NVG（Batch 1 · 6 款）
    public static final RegistryObject<Item> HELMET_MOD_NVG_PNV10T = ITEMS.register(
            "helmet_mod_nvg_pnv10t",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.NVG, "helmet_mod_nvg_pnv10t")
    );
    public static final RegistryObject<Item> HELMET_MOD_NVG_1PN105 = ITEMS.register(
            "helmet_mod_nvg_1pn105",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.NVG, "helmet_mod_nvg_1pn105")
    );
    public static final RegistryObject<Item> HELMET_MOD_NVG_1PN138 = ITEMS.register(
            "helmet_mod_nvg_1pn138",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.NVG, "helmet_mod_nvg_1pn138")
    );
    public static final RegistryObject<Item> HELMET_MOD_NVG_PN21K = ITEMS.register(
            "helmet_mod_nvg_pn21k",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.NVG, "helmet_mod_nvg_pn21k")
    );
    public static final RegistryObject<Item> HELMET_MOD_NVG_DEDAL_DVS8 = ITEMS.register(
            "helmet_mod_nvg_dedal_dvs8",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.NVG, "helmet_mod_nvg_dedal_dvs8")
    );
    public static final RegistryObject<Item> HELMET_MOD_NVG_KATOD_ONVS = ITEMS.register(
            "helmet_mod_nvg_katod_onvs",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.NVG, "helmet_mod_nvg_katod_onvs")
    );
    // 中系夜视仪 NVG（Batch 1 · 6 款）
    public static final RegistryObject<Item> HELMET_MOD_NVG_CN_WGG1 = ITEMS.register(
            "helmet_mod_nvg_cn_wgg1",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.NVG, "helmet_mod_nvg_cn_wgg1")
    );
    public static final RegistryObject<Item> HELMET_MOD_NVG_CN_QGF19 = ITEMS.register(
            "helmet_mod_nvg_cn_qgf19",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.NVG, "helmet_mod_nvg_cn_qgf19")
    );
    public static final RegistryObject<Item> HELMET_MOD_NVG_CN_TYPE21_BINO = ITEMS.register(
            "helmet_mod_nvg_cn_type21_bino",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.NVG, "helmet_mod_nvg_cn_type21_bino")
    );
    public static final RegistryObject<Item> HELMET_MOD_NVG_CN_NORINCO_B31 = ITEMS.register(
            "helmet_mod_nvg_cn_norinco_b31",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.NVG, "helmet_mod_nvg_cn_norinco_b31")
    );
    public static final RegistryObject<Item> HELMET_MOD_NVG_CN_QNVG4 = ITEMS.register(
            "helmet_mod_nvg_cn_qnvg4",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.NVG, "helmet_mod_nvg_cn_qnvg4")
    );
    public static final RegistryObject<Item> HELMET_MOD_NVG_CN_IR5118_FUSION = ITEMS.register(
            "helmet_mod_nvg_cn_ir5118_fusion",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.NVG, "helmet_mod_nvg_cn_ir5118_fusion")
    );
    public static final RegistryObject<Item> HELMET_MOD_GOGGLES_TACTICAL = ITEMS.register(
            "helmet_mod_goggles_tactical",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.NVG, "helmet_mod_goggles_tactical")
    );
    public static final RegistryObject<Item> HELMET_MOD_TASK_LIGHT = ITEMS.register(
            "helmet_mod_task_light",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.LEFT_RAIL, "helmet_mod_task_light")
    );
    public static final RegistryObject<Item> HELMET_MOD_LIGHT_HL1 = ITEMS.register(
            "helmet_mod_light_hl1",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.LEFT_RAIL, "helmet_mod_light_hl1")
    );
    public static final RegistryObject<Item> HELMET_MOD_LIGHT_CHARGE = ITEMS.register(
            "helmet_mod_light_charge",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.LEFT_RAIL, "helmet_mod_light_charge")
    );
    public static final RegistryObject<Item> HELMET_MOD_LIGHT_SWITCH = ITEMS.register(
            "helmet_mod_light_switch",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.LEFT_RAIL, "helmet_mod_light_switch")
    );
    public static final RegistryObject<Item> HELMET_MOD_LIGHT_X300V = ITEMS.register(
            "helmet_mod_light_x300v",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.LEFT_RAIL, "helmet_mod_light_x300v")
    );
    public static final RegistryObject<Item> HELMET_MOD_CAM_MOHOC = ITEMS.register(
            "helmet_mod_cam_mohoc",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.LEFT_RAIL, "helmet_mod_cam_mohoc")
    );
    // 俄系导轨盔灯与战术摄像机（Batch 2 · 6 款）
    public static final RegistryObject<Item> HELMET_MOD_LIGHT_LUCH_M = ITEMS.register(
            "helmet_mod_light_luch_m",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.LEFT_RAIL, "helmet_mod_light_luch_m")
    );
    public static final RegistryObject<Item> HELMET_MOD_LIGHT_6E2 = ITEMS.register(
            "helmet_mod_light_6e2",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.LEFT_RAIL, "helmet_mod_light_6e2")
    );
    public static final RegistryObject<Item> HELMET_MOD_LIGHT_KLESH_1S = ITEMS.register(
            "helmet_mod_light_klesh_1s",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.LEFT_RAIL, "helmet_mod_light_klesh_1s")
    );
    public static final RegistryObject<Item> HELMET_MOD_LIGHT_ARMYTEK = ITEMS.register(
            "helmet_mod_light_armytek",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.LEFT_RAIL, "helmet_mod_light_armytek")
    );
    public static final RegistryObject<Item> HELMET_MOD_LIGHT_KLESH_2P = ITEMS.register(
            "helmet_mod_light_klesh_2p",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.LEFT_RAIL, "helmet_mod_light_klesh_2p")
    );
    public static final RegistryObject<Item> HELMET_MOD_CAM_STRELETS = ITEMS.register(
            "helmet_mod_cam_strelets",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.LEFT_RAIL, "helmet_mod_cam_strelets")
    );
    // 中系导轨盔灯与战术记录仪（Batch 2 · 6 款）
    public static final RegistryObject<Item> HELMET_MOD_LIGHT_CN_UT31 = ITEMS.register(
            "helmet_mod_light_cn_ut31",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.LEFT_RAIL, "helmet_mod_light_cn_ut31")
    );
    public static final RegistryObject<Item> HELMET_MOD_LIGHT_CN_RSTAR = ITEMS.register(
            "helmet_mod_light_cn_rstar",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.LEFT_RAIL, "helmet_mod_light_cn_rstar")
    );
    public static final RegistryObject<Item> HELMET_MOD_LIGHT_CN_SWAT_T17 = ITEMS.register(
            "helmet_mod_light_cn_swat_t17",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.LEFT_RAIL, "helmet_mod_light_cn_swat_t17")
    );
    public static final RegistryObject<Item> HELMET_MOD_LIGHT_CN_TA30C = ITEMS.register(
            "helmet_mod_light_cn_ta30c",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.LEFT_RAIL, "helmet_mod_light_cn_ta30c")
    );
    public static final RegistryObject<Item> HELMET_MOD_LIGHT_CN_FENIX_TK20 = ITEMS.register(
            "helmet_mod_light_cn_fenix_tk20",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.LEFT_RAIL, "helmet_mod_light_cn_fenix_tk20")
    );
    public static final RegistryObject<Item> HELMET_MOD_CAM_CN_DSJ = ITEMS.register(
            "helmet_mod_cam_cn_dsj",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.LEFT_RAIL, "helmet_mod_cam_cn_dsj")
    );
    public static final RegistryObject<Item> HELMET_MOD_HEADSET_COMTAC = ITEMS.register(
            "helmet_mod_headset_comtac",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.HEADSET, "helmet_mod_headset_comtac")
    );
    public static final RegistryObject<Item> HELMET_MOD_HEADSET_COMTAC3 = ITEMS.register(
            "helmet_mod_headset_comtac3",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.HEADSET, "helmet_mod_headset_comtac3")
    );
    public static final RegistryObject<Item> HELMET_MOD_HEADSET_COMTAC6 = ITEMS.register(
            "helmet_mod_headset_comtac6",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.HEADSET, "helmet_mod_headset_comtac6")
    );
    public static final RegistryObject<Item> HELMET_MOD_HEADSET_AMP = ITEMS.register(
            "helmet_mod_headset_amp",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.HEADSET, "helmet_mod_headset_amp")
    );
    public static final RegistryObject<Item> HELMET_MOD_HEADSET_SORDIN = ITEMS.register(
            "helmet_mod_headset_sordin",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.HEADSET, "helmet_mod_headset_sordin")
    );
    public static final RegistryObject<Item> HELMET_MOD_HEADSET_OTTO = ITEMS.register(
            "helmet_mod_headset_otto",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.HEADSET, "helmet_mod_headset_otto")
    );
    // 俄系战术通讯降噪耳机（Batch 3 · 6 款）
    public static final RegistryObject<Item> HELMET_MOD_HEADSET_GSSH01 = ITEMS.register(
            "helmet_mod_headset_gssh01",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.HEADSET, "helmet_mod_headset_gssh01")
    );
    public static final RegistryObject<Item> HELMET_MOD_HEADSET_6M2_1 = ITEMS.register(
            "helmet_mod_headset_6m2_1",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.HEADSET, "helmet_mod_headset_6m2_1")
    );
    public static final RegistryObject<Item> HELMET_MOD_HEADSET_SHG7R = ITEMS.register(
            "helmet_mod_headset_shg7r",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.HEADSET, "helmet_mod_headset_shg7r")
    );
    public static final RegistryObject<Item> HELMET_MOD_HEADSET_GSSH_A18 = ITEMS.register(
            "helmet_mod_headset_gssh_a18",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.HEADSET, "helmet_mod_headset_gssh_a18")
    );
    public static final RegistryObject<Item> HELMET_MOD_HEADSET_545_COMMS = ITEMS.register(
            "helmet_mod_headset_545_comms",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.HEADSET, "helmet_mod_headset_545_comms")
    );
    public static final RegistryObject<Item> HELMET_MOD_HEADSET_STRELETS_PRO = ITEMS.register(
            "helmet_mod_headset_strelets_pro",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.HEADSET, "helmet_mod_headset_strelets_pro")
    );
    // 中系战术通讯降噪耳机（Batch 3 · 6 款）
    public static final RegistryObject<Item> HELMET_MOD_HEADSET_CN_EARMOR_M32H = ITEMS.register(
            "helmet_mod_headset_cn_earmor_m32h",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.HEADSET, "helmet_mod_headset_cn_earmor_m32h")
    );
    public static final RegistryObject<Item> HELMET_MOD_HEADSET_CN_SWAT_COMMS = ITEMS.register(
            "helmet_mod_headset_cn_swat_comms",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.HEADSET, "helmet_mod_headset_cn_swat_comms")
    );
    public static final RegistryObject<Item> HELMET_MOD_HEADSET_CN_TYPE19_BONE = ITEMS.register(
            "helmet_mod_headset_cn_type19_bone",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.HEADSET, "helmet_mod_headset_cn_type19_bone")
    );
    public static final RegistryObject<Item> HELMET_MOD_HEADSET_CN_PAP_HD = ITEMS.register(
            "helmet_mod_headset_cn_pap_hd",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.HEADSET, "helmet_mod_headset_cn_pap_hd")
    );
    public static final RegistryObject<Item> HELMET_MOD_HEADSET_CN_TYPE21_TAC = ITEMS.register(
            "helmet_mod_headset_cn_type21_tac",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.HEADSET, "helmet_mod_headset_cn_type21_tac")
    );
    public static final RegistryObject<Item> HELMET_MOD_HEADSET_CN_NORINCO_PRO = ITEMS.register(
            "helmet_mod_headset_cn_norinco_pro",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.HEADSET, "helmet_mod_headset_cn_norinco_pro")
    );
    public static final RegistryObject<Item> HELMET_MOD_IR_STROBE = ITEMS.register(
            "helmet_mod_ir_strobe",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.TOP_STROBE, "helmet_mod_ir_strobe")
    );
    public static final RegistryObject<Item> HELMET_MOD_STROBE_MS2000 = ITEMS.register(
            "helmet_mod_strobe_ms2000",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.TOP_STROBE, "helmet_mod_strobe_ms2000")
    );
    public static final RegistryObject<Item> HELMET_MOD_STROBE_MANTA = ITEMS.register(
            "helmet_mod_strobe_manta",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.TOP_STROBE, "helmet_mod_strobe_manta")
    );
    public static final RegistryObject<Item> HELMET_MOD_STROBE_HELSTAR6 = ITEMS.register(
            "helmet_mod_strobe_helstar6",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.TOP_STROBE, "helmet_mod_strobe_helstar6")
    );
    public static final RegistryObject<Item> HELMET_MOD_STROBE_SPARK = ITEMS.register(
            "helmet_mod_strobe_spark",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.TOP_STROBE, "helmet_mod_strobe_spark")
    );
    public static final RegistryObject<Item> HELMET_MOD_STROBE_VIP = ITEMS.register(
            "helmet_mod_strobe_vip",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.TOP_STROBE, "helmet_mod_strobe_vip")
    );
    // 俄系顶部 IR 频闪与识别信标（Batch 4 · 6 款）
    public static final RegistryObject<Item> HELMET_MOD_STROBE_RU_MAYAK = ITEMS.register(
            "helmet_mod_strobe_ru_mayak",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.TOP_STROBE, "helmet_mod_strobe_ru_mayak")
    );
    public static final RegistryObject<Item> HELMET_MOD_STROBE_RU_SVETLYACHOK = ITEMS.register(
            "helmet_mod_strobe_ru_svetlyachok",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.TOP_STROBE, "helmet_mod_strobe_ru_svetlyachok")
    );
    public static final RegistryObject<Item> HELMET_MOD_STROBE_RU_FSS_BEACON = ITEMS.register(
            "helmet_mod_strobe_ru_fss_beacon",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.TOP_STROBE, "helmet_mod_strobe_ru_fss_beacon")
    );
    public static final RegistryObject<Item> HELMET_MOD_STROBE_RU_ARS_IFF = ITEMS.register(
            "helmet_mod_strobe_ru_ars_iff",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.TOP_STROBE, "helmet_mod_strobe_ru_ars_iff")
    );
    public static final RegistryObject<Item> HELMET_MOD_STROBE_RU_KOMAR = ITEMS.register(
            "helmet_mod_strobe_ru_komar",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.TOP_STROBE, "helmet_mod_strobe_ru_komar")
    );
    public static final RegistryObject<Item> HELMET_MOD_STROBE_RU_KORSAR = ITEMS.register(
            "helmet_mod_strobe_ru_korsar",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.TOP_STROBE, "helmet_mod_strobe_ru_korsar")
    );
    // 中系顶部 IR 频闪与识别信标（Batch 4 · 6 款）
    public static final RegistryObject<Item> HELMET_MOD_STROBE_CN_UT10 = ITEMS.register(
            "helmet_mod_strobe_cn_ut10",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.TOP_STROBE, "helmet_mod_strobe_cn_ut10")
    );
    public static final RegistryObject<Item> HELMET_MOD_STROBE_CN_UT41 = ITEMS.register(
            "helmet_mod_strobe_cn_ut41",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.TOP_STROBE, "helmet_mod_strobe_cn_ut41")
    );
    public static final RegistryObject<Item> HELMET_MOD_STROBE_CN_SPARK_LITE = ITEMS.register(
            "helmet_mod_strobe_cn_spark_lite",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.TOP_STROBE, "helmet_mod_strobe_cn_spark_lite")
    );
    public static final RegistryObject<Item> HELMET_MOD_STROBE_CN_IFF_19 = ITEMS.register(
            "helmet_mod_strobe_cn_iff_19",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.TOP_STROBE, "helmet_mod_strobe_cn_iff_19")
    );
    public static final RegistryObject<Item> HELMET_MOD_STROBE_CN_SAR_BEIDOU = ITEMS.register(
            "helmet_mod_strobe_cn_sar_beidou",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.TOP_STROBE, "helmet_mod_strobe_cn_sar_beidou")
    );
    public static final RegistryObject<Item> HELMET_MOD_STROBE_CN_NEXTGEN_IFF = ITEMS.register(
            "helmet_mod_strobe_cn_nextgen_iff",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.TOP_STROBE, "helmet_mod_strobe_cn_nextgen_iff")
    );
    public static final RegistryObject<Item> HELMET_MOD_COUNTERWEIGHT = ITEMS.register(
            "helmet_mod_counterweight",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.COUNTERWEIGHT, "helmet_mod_counterweight")
    );
    public static final RegistryObject<Item> HELMET_MOD_CW_OPSCORE = ITEMS.register(
            "helmet_mod_cw_opscore",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.COUNTERWEIGHT, "helmet_mod_cw_opscore")
    );
    public static final RegistryObject<Item> HELMET_MOD_CW_FERRO = ITEMS.register(
            "helmet_mod_cw_ferro",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.COUNTERWEIGHT, "helmet_mod_cw_ferro")
    );
    public static final RegistryObject<Item> HELMET_MOD_CW_PVS31 = ITEMS.register(
            "helmet_mod_cw_pvs31",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.COUNTERWEIGHT, "helmet_mod_cw_pvs31")
    );
    public static final RegistryObject<Item> HELMET_MOD_CW_MOHAWK = ITEMS.register(
            "helmet_mod_cw_mohawk",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.COUNTERWEIGHT, "helmet_mod_cw_mohawk")
    );
    public static final RegistryObject<Item> HELMET_MOD_CW_WILCOX = ITEMS.register(
            "helmet_mod_cw_wilcox",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.COUNTERWEIGHT, "helmet_mod_cw_wilcox")
    );
    // 俄系后脑配重与电池包（Batch 5 · 6 款）
    public static final RegistryObject<Item> HELMET_MOD_CW_RU_6B47 = ITEMS.register(
            "helmet_mod_cw_ru_6b47",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.COUNTERWEIGHT, "helmet_mod_cw_ru_6b47")
    );
    public static final RegistryObject<Item> HELMET_MOD_CW_RU_SSO = ITEMS.register(
            "helmet_mod_cw_ru_sso",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.COUNTERWEIGHT, "helmet_mod_cw_ru_sso")
    );
    public static final RegistryObject<Item> HELMET_MOD_CW_RU_WARTECH = ITEMS.register(
            "helmet_mod_cw_ru_wartech",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.COUNTERWEIGHT, "helmet_mod_cw_ru_wartech")
    );
    public static final RegistryObject<Item> HELMET_MOD_CW_RU_STICH = ITEMS.register(
            "helmet_mod_cw_ru_stich",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.COUNTERWEIGHT, "helmet_mod_cw_ru_stich")
    );
    public static final RegistryObject<Item> HELMET_MOD_CW_RU_ARS_A24 = ITEMS.register(
            "helmet_mod_cw_ru_ars_a24",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.COUNTERWEIGHT, "helmet_mod_cw_ru_ars_a24")
    );
    public static final RegistryObject<Item> HELMET_MOD_CW_RU_KATOD = ITEMS.register(
            "helmet_mod_cw_ru_katod",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.COUNTERWEIGHT, "helmet_mod_cw_ru_katod")
    );
    // 中系后脑配重与电池包（Batch 5 · 6 款）
    public static final RegistryObject<Item> HELMET_MOD_CW_CN_QGF11 = ITEMS.register(
            "helmet_mod_cw_cn_qgf11",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.COUNTERWEIGHT, "helmet_mod_cw_cn_qgf11")
    );
    public static final RegistryObject<Item> HELMET_MOD_CW_CN_STARRY_WL = ITEMS.register(
            "helmet_mod_cw_cn_starry_wl",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.COUNTERWEIGHT, "helmet_mod_cw_cn_starry_wl")
    );
    public static final RegistryObject<Item> HELMET_MOD_CW_CN_STARRY_ARID = ITEMS.register(
            "helmet_mod_cw_cn_starry_arid",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.COUNTERWEIGHT, "helmet_mod_cw_cn_starry_arid")
    );
    public static final RegistryObject<Item> HELMET_MOD_CW_CN_SWAT_PACK = ITEMS.register(
            "helmet_mod_cw_cn_swat_pack",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.COUNTERWEIGHT, "helmet_mod_cw_cn_swat_pack")
    );
    public static final RegistryObject<Item> HELMET_MOD_CW_CN_TYPE21_MOHAWK = ITEMS.register(
            "helmet_mod_cw_cn_type21_mohawk",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.COUNTERWEIGHT, "helmet_mod_cw_cn_type21_mohawk")
    );
    public static final RegistryObject<Item> HELMET_MOD_CW_CN_NORINCO_DUAL = ITEMS.register(
            "helmet_mod_cw_cn_norinco_dual",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.COUNTERWEIGHT, "helmet_mod_cw_cn_norinco_dual")
    );
    public static final RegistryObject<Item> HELMET_MOD_VISOR_MANDIBLE = ITEMS.register(
            "helmet_mod_visor_mandible",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.VISOR, "helmet_mod_visor_mandible", 1.5, 0.12f)
    );
    public static final RegistryObject<Item> HELMET_MOD_VISOR_OPSCORE_STEPIN = ITEMS.register(
            "helmet_mod_visor_opscore_stepin",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.VISOR, "helmet_mod_visor_opscore_stepin", 0.5, 0.04f)
    );
    public static final RegistryObject<Item> HELMET_MOD_VISOR_EXFIL_BALLISTIC = ITEMS.register(
            "helmet_mod_visor_exfil_ballistic",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.VISOR, "helmet_mod_visor_exfil_ballistic", 1.0, 0.09f)
    );
    public static final RegistryObject<Item> HELMET_MOD_VISOR_OPSCORE_MANDIBLE = ITEMS.register(
            "helmet_mod_visor_opscore_mandible",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.VISOR, "helmet_mod_visor_opscore_mandible", 1.5, 0.14f)
    );
    public static final RegistryObject<Item> HELMET_MOD_VISOR_CAIMAN_MANDIBLE = ITEMS.register(
            "helmet_mod_visor_caiman_mandible",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.VISOR, "helmet_mod_visor_caiman_mandible", 1.5, 0.12f)
    );
    public static final RegistryObject<Item> HELMET_MOD_VISOR_BATLSKIN_VIPER = ITEMS.register(
            "helmet_mod_visor_batlskin_viper",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.VISOR, "helmet_mod_visor_batlskin_viper", 2.5, 0.20f)
    );
    // 俄系防护面罩与下颌护甲（Batch 6 · 6 款，仅适配对应俄系头盔）
    public static final RegistryObject<Item> HELMET_MOD_VISOR_RU_LSHZ1_SHIELD = ITEMS.register(
            "helmet_mod_visor_ru_lshz1_shield",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.VISOR, "helmet_mod_visor_ru_lshz1_shield", 1.2, 0.10f)
    );
    public static final RegistryObject<Item> HELMET_MOD_VISOR_RU_TOR_MANDIBLE = ITEMS.register(
            "helmet_mod_visor_ru_tor_mandible",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.VISOR, "helmet_mod_visor_ru_tor_mandible", 1.5, 0.14f)
    );
    public static final RegistryObject<Item> HELMET_MOD_VISOR_RU_ALTYN = ITEMS.register(
            "helmet_mod_visor_ru_altyn",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.VISOR, "helmet_mod_visor_ru_altyn", 2.0, 0.16f)
    );
    public static final RegistryObject<Item> HELMET_MOD_VISOR_RU_MASKA = ITEMS.register(
            "helmet_mod_visor_ru_maska",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.VISOR, "helmet_mod_visor_ru_maska", 2.5, 0.20f)
    );
    public static final RegistryObject<Item> HELMET_MOD_VISOR_RU_RYST = ITEMS.register(
            "helmet_mod_visor_ru_ryst",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.VISOR, "helmet_mod_visor_ru_ryst", 2.2, 0.18f)
    );
    public static final RegistryObject<Item> HELMET_MOD_VISOR_RU_VULKAN5 = ITEMS.register(
            "helmet_mod_visor_ru_vulkan5",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.VISOR, "helmet_mod_visor_ru_vulkan5", 2.5, 0.22f)
    );
    // 中系专属防护面罩与下颌护甲（Batch 6 · 6 款，仅适配对应中系头盔）
    public static final RegistryObject<Item> HELMET_MOD_VISOR_CN_SWAT17_SHIELD = ITEMS.register(
            "helmet_mod_visor_cn_swat17_shield",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.VISOR, "helmet_mod_visor_cn_swat17_shield", 1.2, 0.10f)
    );
    public static final RegistryObject<Item> HELMET_MOD_VISOR_CN_TYPE21_VISOR = ITEMS.register(
            "helmet_mod_visor_cn_type21_visor",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.VISOR, "helmet_mod_visor_cn_type21_visor", 1.4, 0.11f)
    );
    public static final RegistryObject<Item> HELMET_MOD_VISOR_CN_TYPE21_MANDIBLE = ITEMS.register(
            "helmet_mod_visor_cn_type21_mandible",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.VISOR, "helmet_mod_visor_cn_type21_mandible", 1.6, 0.14f)
    );
    public static final RegistryObject<Item> HELMET_MOD_VISOR_CN_NORINCO_MANDIBLE = ITEMS.register(
            "helmet_mod_visor_cn_norinco_mandible",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.VISOR, "helmet_mod_visor_cn_norinco_mandible", 1.8, 0.15f)
    );
    public static final RegistryObject<Item> HELMET_MOD_VISOR_CN_PAP_HEAVY = ITEMS.register(
            "helmet_mod_visor_cn_pap_heavy",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.VISOR, "helmet_mod_visor_cn_pap_heavy", 2.3, 0.19f)
    );
    public static final RegistryObject<Item> HELMET_MOD_VISOR_CN_NEXTGEN_SHIELD = ITEMS.register(
            "helmet_mod_visor_cn_nextgen_shield",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.VISOR, "helmet_mod_visor_cn_nextgen_shield", 2.6, 0.22f)
    );
    // 三系战术防毒面具（Phase 2 · 美/俄/中三系各 1 款，可与夜视仪共存，免疫全系刺激/窒息/毒素气雾）
    public static final RegistryObject<Item> HELMET_MOD_VISOR_GASMASK_M50 = ITEMS.register(
            "helmet_mod_visor_gasmask_m50",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.VISOR, "helmet_mod_visor_gasmask_m50", 0.5, 0.03f)
    );
    public static final RegistryObject<Item> HELMET_MOD_VISOR_GASMASK_PMK4 = ITEMS.register(
            "helmet_mod_visor_gasmask_pmk4",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.VISOR, "helmet_mod_visor_gasmask_pmk4", 0.5, 0.03f)
    );
    public static final RegistryObject<Item> HELMET_MOD_VISOR_GASMASK_FMJ08 = ITEMS.register(
            "helmet_mod_visor_gasmask_fmj08",
            () -> new HelmetModuleItem(HelmetModuleItem.SlotType.VISOR, "helmet_mod_visor_gasmask_fmj08", 0.5, 0.03f)
    );

    // ==================== 防弹衣 / 携板背心 ====================
    // [T1 · 早期软甲] 美军早期：M1955 海军陆战队防破片背心（越战 USMC 制式，橄榄绿防弹尼龙+玻璃钢护板，42% 防破片抗性，可外搭弹挂）
    public static final RegistryObject<Item> M1955_FLAK_VEST = ITEMS.register(
            "m1955_flak_vest",
            () -> new PlateCarrierItem("m1955_flak_vest", 0.22f, 0.012f, 160, 0, 5.5,
                    false, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor_nylon", 0.42f,
                    PlateCarrierItem.ArmorTier.TIER_1)
    );

    // [T1 · 早期软甲] 美军早期：M69 防破片背心（越战制式，12 层防弹尼龙一体式软甲，40% 防破片抗性，无插板仓与弹匣袋，可外搭弹挂）
    public static final RegistryObject<Item> M69_FLAK_VEST = ITEMS.register(
            "m69_flak_vest",
            () -> new PlateCarrierItem("m69_flak_vest", 0.20f, 0.008f, 140, 0, 5.0,
                    false, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor_nylon", 0.40f,
                    PlateCarrierItem.ArmorTier.TIER_1)
    );

    // [T1 · 早期软甲] 美军冷战：PASGT 凯夫拉防弹衣（1983 年制式，纯软甲无插板仓与弹匣袋，45% 防破片抗性，可外搭弹挂）
    public static final RegistryObject<Item> PASGT_VEST = ITEMS.register(
            "pasgt_vest",
            () -> new PlateCarrierItem("pasgt_vest", 0.25f, 0.015f, 180, 0, 6.0,
                    false, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.45f,
                    PlateCarrierItem.ArmorTier.TIER_1)
    );

    // [T2 · 过渡插板与经典重甲] 美军 90 年代：RBA 游骑兵防弹衣（1993 年摩加迪沙制式，第一件支持前后插板的过渡甲，无内置袋可外搭弹挂）
    public static final RegistryObject<Item> RBA_VEST = ITEMS.register(
            "rba_vest",
            () -> new PlateCarrierItem("rba_vest", 0.22f, 0.015f, 185, 0, 6.5,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.35f,
                    PlateCarrierItem.ArmorTier.TIER_2)
    );

    // [T2 · 过渡插板与经典重甲] 美军千禧年：IBA / OTV 拦截者防弹衣（软甲 + 前后插板 + 3 格弹匣袋 + 可扩展狼棕护肩/护裆，38% 防破片抗性）
    public static final RegistryObject<Item> IBA_OTV = ITEMS.register(
            "iba_otv",
            () -> new PlateCarrierItem("iba_otv", 0.24f, 0.020f, 200, 3, 7.5,
                    true, true, "us_iba", null, "tooltip.tacz_bnb.carrier.soft_armor", 0.38f,
                    PlateCarrierItem.ArmorTier.TIER_2)
    );

    // [T2 · 过渡插板与经典重甲] 美军特战重甲：Eagle CIRAS (Maritime) 战术背心（MJK 卡其，重型软甲 + 前后插板 + 4 格弹匣袋 + 12 格背部水袋包，40% 防破片抗性）
    public static final RegistryObject<Item> CIRAS_MARITIME = ITEMS.register(
            "ciras_maritime",
            () -> new PlateCarrierItem("ciras_maritime", 0.26f, 0.020f, 220, 4, 8.0,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.40f,
                    PlateCarrierItem.ArmorTier.TIER_2, 12)
    );

    // [T2 · 过渡重甲] 美军阿富汗山地：KDH SPCS 士兵携板系统（UCP 数码迷彩，轻量全包软甲 + 前后插板 + 3 格弹匣袋，30% 防破片抗性）
    public static final RegistryObject<Item> KDH_SPCS = ITEMS.register(
            "kdh_spcs",
            () -> new PlateCarrierItem("kdh_spcs", 0.20f, 0.010f, 190, 3, 7.8,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.30f,
                    PlateCarrierItem.ArmorTier.TIER_2)
    );

    // [T3 · 现代均衡] 美军第75游骑兵团：Eagle MBAV 模块化防弹背心（游骑兵绿，重型软甲内衬 + 前后插板 + 4 格弹匣袋 + 12 格背部杂物包，28% 防破片抗性）
    public static final RegistryObject<Item> EAGLE_MBAV = ITEMS.register(
            "eagle_mbav",
            () -> new PlateCarrierItem("eagle_mbav", 0.19f, 0.012f, 215, 4, 8.5,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.28f,
                    PlateCarrierItem.ArmorTier.TIER_3_BALANCED, 12)
    );

    // [T3 · 现代均衡] 美军特战：FirstSpear Strandhögg 激光切割携板背心（狼棕，4点 Tubes 快拆 + 轻量内衬 + 3 格弹匣袋，20% 防破片抗性）
    public static final RegistryObject<Item> FIRSTSPEAR_STRANDHOGG = ITEMS.register(
            "firstspear_strandhogg",
            () -> new PlateCarrierItem("firstspear_strandhogg", 0.15f, 0.004f, 205, 3, 8.5,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.20f,
                    PlateCarrierItem.ArmorTier.TIER_3_BALANCED)
    );

    // [T3 · 现代均衡] Crye Precision CPC 笼式重型携板背心（MultiCam/OCP，CAGE 骨架背负 + 22% 软甲 + 4 格弹匣袋 + 24 格背部突击背包）
    public static final RegistryObject<Item> CRYE_CPC = ITEMS.register(
            "crye_cpc",
            () -> new PlateCarrierItem("crye_cpc", 0.22f, 0.008f, 235, 4, 9.0,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.30f,
                    PlateCarrierItem.ArmorTier.TIER_3_BALANCED, 24)
    );

    // [T3 · 现代均衡] 美军海军陆战队：USMC SPC 可缩放携板背心（狼棕，轻量软甲 + 前后插板 + 3 格弹匣袋，20% 防破片抗性）
    public static final RegistryObject<Item> USMC_SPC = ITEMS.register(
            "usmc_spc",
            () -> new PlateCarrierItem("usmc_spc", 0.14f, 0.008f, 195, 3, 8.0,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.20f,
                    PlateCarrierItem.ArmorTier.TIER_3_BALANCED)
    );

    // [T4 · 重型模块化/旗舰] 美军海军陆战队重甲：USMC IMTV 改进型模块化战术背心（狼棕，重型软甲 + 前后插板 + 4 格弹匣袋 + 可扩展护肩/护裆，44% 防破片抗性）
    public static final RegistryObject<Item> USMC_IMTV = ITEMS.register(
            "usmc_imtv",
            () -> new PlateCarrierItem("usmc_imtv", 0.28f, 0.022f, 245, 4, 9.0,
                    true, true, "us_iba", null, "tooltip.tacz_bnb.carrier.soft_armor", 0.44f,
                    PlateCarrierItem.ArmorTier.TIER_4)
    );

    // [T3 · 现代均衡携板] 美军海军陆战队现役：USMC PC Gen III 第三代轻量化携板背心（狼棕，轻量内衬 + 前后插板 + 3 格弹匣袋，22% 防破片抗性）
    public static final RegistryObject<Item> USMC_PC_GEN3 = ITEMS.register(
            "usmc_pc_gen3",
            () -> new PlateCarrierItem("usmc_pc_gen3", 0.16f, 0.005f, 210, 3, 8.5,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.22f,
                    PlateCarrierItem.ArmorTier.TIER_3_BALANCED)
    );

    // [T3 · 现代均衡携板] 美军特战：LBT-6094 战术携板背心（高耐久 225 + 轻量软甲 + 前后插板 + 4 格弹匣袋，20% 防破片抗性）
    public static final RegistryObject<Item> LBT_6094 = ITEMS.register(
            "lbt_6094",
            () -> new PlateCarrierItem("lbt_6094", 0.15f, 0.010f, 225, 4, 9.0,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.20f,
                    PlateCarrierItem.ArmorTier.TIER_3_BALANCED)
    );

    // [T4 · 重型模块化/旗舰] 美军主力重甲：IOTV Gen 4 改进型外穿战术背心（重型软甲 + 前后插板 + 可扩展 OCP 护肩/护裆，46% 基础防破片抗性）
    public static final RegistryObject<Item> IOTV_GEN4 = ITEMS.register(
            "iotv_gen4",
            () -> new PlateCarrierItem("iotv_gen4", 0.30f, 0.025f, 260, 4, 9.0,
                    true, true, "us_ocp", null, "tooltip.tacz_bnb.carrier.soft_armor", 0.46f,
                    PlateCarrierItem.ArmorTier.TIER_4)
    );

    // [T4 · 重型模块化/旗舰] 美军现役旗舰：MSV 模块化可缩放背心（5 格弹匣袋 + 0.5% 极低移速惩罚 + 可扩展 OCP 护肩/护裆，36% 基础防破片抗性）
    public static final RegistryObject<Item> MSV_VEST = ITEMS.register(
            "msv_vest",
            () -> new PlateCarrierItem("msv_vest", 0.24f, 0.005f, 240, 5, 9.0,
                    true, true, "us_ocp", null, "tooltip.tacz_bnb.carrier.soft_armor", 0.36f,
                    PlateCarrierItem.ArmorTier.TIER_4)
    );

    // [T3 · 极简高机动] Crye Precision JPC 2.0：无内置软甲(0.0f)、无移速惩罚(0.0f)、3 格袋鼠弹匣袋、8.5 点原版护甲
    public static final RegistryObject<Item> JPC_2_0 = ITEMS.register(
            "jpc_2_0",
            () -> new PlateCarrierItem("jpc_2_0", 0.0f, 0.0f, 160, 3, 8.5,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.0f,
                    PlateCarrierItem.ArmorTier.TIER_3_LIGHT)
    );

    // [T3 · 现代均衡携板] Crye Precision AVS 自适应携板系统（MultiCam/OCP，StKSS 骨架减负 + 20% 软甲 + 4 格弹匣袋 + 16 格背部拉链包）
    public static final RegistryObject<Item> CRYE_AVS = ITEMS.register(
            "crye_avs",
            () -> new PlateCarrierItem("crye_avs", 0.20f, 0.005f, 220, 4, 9.0,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.26f,
                    PlateCarrierItem.ArmorTier.TIER_3_BALANCED, 16)
    );

    // [T3 · 现代均衡携板] Ferro Concepts FCPC V5 战术携板背心（游骑兵绿，Cobra 快拆肩扣 + 极低移速惩罚 + 3 格弹匣袋，18% 防破片抗性）
    public static final RegistryObject<Item> FERRO_FCPC_V5 = ITEMS.register(
            "ferro_fcpc_v5",
            () -> new PlateCarrierItem("ferro_fcpc_v5", 0.14f, 0.004f, 200, 3, 8.5,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.18f,
                    PlateCarrierItem.ArmorTier.TIER_3_BALANCED)
    );

    // [T3 · 极简高机动] Spiritus Systems LV-119 战术携板背心（暗夜迷彩 MCB，零移速惩罚 + 微量内衬兜底 + 3 格弹匣袋）
    public static final RegistryObject<Item> SPIRITUS_LV119 = ITEMS.register(
            "spiritus_lv119",
            () -> new PlateCarrierItem("spiritus_lv119", 0.05f, 0.0f, 175, 3, 8.5,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.08f,
                    PlateCarrierItem.ArmorTier.TIER_3_LIGHT)
    );

    // [T4 · 重型模块化/旗舰] 6B45 模块化防弹衣：基础态无护肩/护裆(+8.5护甲, -1%移速, 42%基础防破片抗性)，可拆装专用护肩与护裆升级至 6B45-1(+10.5护甲, -4.1%移速)
    public static final RegistryObject<Item> BODY_ARMOR_6B45 = ITEMS.register(
            "body_armor_6b45",
            () -> new PlateCarrierItem("body_armor_6b45", 0.28f, 0.01f, 240, 4, 8.5,
                    true, true, "ru_6b45", "item.tacz_bnb.body_armor_6b45_1",
                    "tooltip.tacz_bnb.carrier.soft_armor_aramid", 0.42f,
                    PlateCarrierItem.ArmorTier.TIER_4)
    );

    // ==================== 俄系防弹衣 / 携板背心（补充 19 件，共 20 件） ====================
    public static final RegistryObject<Item> VEST_6B2 = ITEMS.register(
            "vest_6b2",
            () -> new PlateCarrierItem("vest_6b2", 0.23f, 0.014f, 165, 0, 6.0,
                    false, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.44f,
                    PlateCarrierItem.ArmorTier.TIER_1)
    );

    public static final RegistryObject<Item> VEST_6B3 = ITEMS.register(
            "vest_6b3",
            () -> new PlateCarrierItem("vest_6b3", 0.25f, 0.016f, 175, 4, 6.5,
                    false, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.45f,
                    PlateCarrierItem.ArmorTier.TIER_1)
    );

    public static final RegistryObject<Item> VEST_6B5 = ITEMS.register(
            "vest_6b5",
            () -> new PlateCarrierItem("vest_6b5", 0.26f, 0.018f, 185, 4, 6.8,
                    false, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.46f,
                    PlateCarrierItem.ArmorTier.TIER_1)
    );

    public static final RegistryObject<Item> VEST_6B12 = ITEMS.register(
            "vest_6b12",
            () -> new PlateCarrierItem("vest_6b12", 0.23f, 0.018f, 195, 0, 7.2,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.38f,
                    PlateCarrierItem.ArmorTier.TIER_2)
    );

    public static final RegistryObject<Item> VEST_6B13 = ITEMS.register(
            "vest_6b13",
            () -> new PlateCarrierItem("vest_6b13", 0.25f, 0.020f, 210, 0, 7.6,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.40f,
                    PlateCarrierItem.ArmorTier.TIER_2)
    );

    public static final RegistryObject<Item> VEST_6B23_1 = ITEMS.register(
            "vest_6b23_1",
            () -> new PlateCarrierItem("vest_6b23_1", 0.24f, 0.018f, 205, 0, 7.5,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.40f,
                    PlateCarrierItem.ArmorTier.TIER_2)
    );

    public static final RegistryObject<Item> VEST_KORA_KULON = ITEMS.register(
            "vest_kora_kulon",
            () -> new PlateCarrierItem("vest_kora_kulon", 0.22f, 0.014f, 190, 2, 7.2,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.36f,
                    PlateCarrierItem.ArmorTier.TIER_2)
    );

    public static final RegistryObject<Item> VEST_6B46 = ITEMS.register(
            "vest_6b46",
            () -> new PlateCarrierItem("vest_6b46", 0.14f, 0.005f, 195, 3, 8.0,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.22f,
                    PlateCarrierItem.ArmorTier.TIER_3_LIGHT)
    );

    public static final RegistryObject<Item> VEST_ANA_M2 = ITEMS.register(
            "vest_ana_m2",
            () -> new PlateCarrierItem("vest_ana_m2", 0.15f, 0.006f, 205, 3, 8.2,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.22f,
                    PlateCarrierItem.ArmorTier.TIER_3_LIGHT)
    );

    public static final RegistryObject<Item> VEST_WARTECH_TV110 = ITEMS.register(
            "vest_wartech_tv110",
            () -> new PlateCarrierItem("vest_wartech_tv110", 0.16f, 0.006f, 205, 3, 8.3,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.24f,
                    PlateCarrierItem.ArmorTier.TIER_3_BALANCED)
    );

    public static final RegistryObject<Item> VEST_ARS_ARMA_A18 = ITEMS.register(
            "vest_ars_arma_a18",
            () -> new PlateCarrierItem("vest_ars_arma_a18", 0.19f, 0.008f, 225, 4, 8.8,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.28f,
                    PlateCarrierItem.ArmorTier.TIER_3_BALANCED, 12)
    );

    public static final RegistryObject<Item> VEST_SSO_PANTSIR = ITEMS.register(
            "vest_sso_pantsir",
            () -> new PlateCarrierItem("vest_sso_pantsir", 0.18f, 0.008f, 220, 4, 8.6,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.26f,
                    PlateCarrierItem.ArmorTier.TIER_3_BALANCED, 12)
    );

    public static final RegistryObject<Item> VEST_MODUL_MONOLIT = ITEMS.register(
            "vest_modul_monolit",
            () -> new PlateCarrierItem("vest_modul_monolit", 0.20f, 0.010f, 215, 3, 8.5,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.30f,
                    PlateCarrierItem.ArmorTier.TIER_3_BALANCED)
    );

    public static final RegistryObject<Item> VEST_6B33 = ITEMS.register(
            "vest_6b33",
            () -> new PlateCarrierItem("vest_6b33", 0.21f, 0.012f, 220, 4, 8.6,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.32f,
                    PlateCarrierItem.ArmorTier.TIER_3_BALANCED)
    );

    public static final RegistryObject<Item> VEST_KORUND_VM = ITEMS.register(
            "vest_korund_vm",
            () -> new PlateCarrierItem("vest_korund_vm", 0.22f, 0.014f, 230, 3, 8.8,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.36f,
                    PlateCarrierItem.ArmorTier.TIER_3_BALANCED)
    );

    public static final RegistryObject<Item> VEST_6B43 = ITEMS.register(
            "vest_6b43",
            () -> new PlateCarrierItem("vest_6b43", 0.28f, 0.022f, 250, 2, 9.8,
                    true, true, "ru_6b43", null, "tooltip.tacz_bnb.carrier.soft_armor_aramid", 0.44f,
                    PlateCarrierItem.ArmorTier.TIER_4, 16)
    );

    public static final RegistryObject<Item> VEST_FORT_DEFENDER_2 = ITEMS.register(
            "vest_fort_defender_2",
            () -> new PlateCarrierItem("vest_fort_defender_2", 0.29f, 0.020f, 255, 4, 10.0,
                    true, true, "ru_defender_2", null, "tooltip.tacz_bnb.carrier.soft_armor_aramid", 0.45f,
                    PlateCarrierItem.ArmorTier.TIER_4, 12)
    );

    public static final RegistryObject<Item> VEST_FORT_REDUT_M = ITEMS.register(
            "vest_fort_redut_m",
            () -> new PlateCarrierItem("vest_fort_redut_m", 0.30f, 0.024f, 265, 4, 10.2,
                    true, true, "ru_redut_m", null, "tooltip.tacz_bnb.carrier.soft_armor_aramid", 0.46f,
                    PlateCarrierItem.ArmorTier.TIER_4, 16)
    );

    public static final RegistryObject<Item> VEST_FORT_GLADIATOR = ITEMS.register(
            "vest_fort_gladiator",
            () -> new PlateCarrierItem("vest_fort_gladiator", 0.31f, 0.024f, 275, 4, 10.5,
                    true, true, "ru_gladiator", null, "tooltip.tacz_bnb.carrier.soft_armor_aramid", 0.48f,
                    PlateCarrierItem.ArmorTier.TIER_4, 24)
    );

    // 俄系重甲专属护肩 / 护裆组件（每套重甲独立配对，不混用 6B45 模块）
    public static final RegistryObject<Item> SHOULDER_MODULE_6B43 = ITEMS.register(
            "shoulder_module_6b43",
            () -> new ModularArmorPieceItem(ModularArmorPieceItem.ModuleType.SHOULDER, "ru_6b43")
    );

    public static final RegistryObject<Item> GROIN_MODULE_6B43 = ITEMS.register(
            "groin_module_6b43",
            () -> new ModularArmorPieceItem(ModularArmorPieceItem.ModuleType.GROIN, "ru_6b43")
    );

    public static final RegistryObject<Item> SHOULDER_MODULE_DEFENDER_2 = ITEMS.register(
            "shoulder_module_defender_2",
            () -> new ModularArmorPieceItem(ModularArmorPieceItem.ModuleType.SHOULDER, "ru_defender_2")
    );

    public static final RegistryObject<Item> GROIN_MODULE_DEFENDER_2 = ITEMS.register(
            "groin_module_defender_2",
            () -> new ModularArmorPieceItem(ModularArmorPieceItem.ModuleType.GROIN, "ru_defender_2")
    );

    public static final RegistryObject<Item> SHOULDER_MODULE_REDUT_M = ITEMS.register(
            "shoulder_module_redut_m",
            () -> new ModularArmorPieceItem(ModularArmorPieceItem.ModuleType.SHOULDER, "ru_redut_m")
    );

    public static final RegistryObject<Item> GROIN_MODULE_REDUT_M = ITEMS.register(
            "groin_module_redut_m",
            () -> new ModularArmorPieceItem(ModularArmorPieceItem.ModuleType.GROIN, "ru_redut_m")
    );

    public static final RegistryObject<Item> SHOULDER_MODULE_GLADIATOR = ITEMS.register(
            "shoulder_module_gladiator",
            () -> new ModularArmorPieceItem(ModularArmorPieceItem.ModuleType.SHOULDER, "ru_gladiator")
    );

    public static final RegistryObject<Item> GROIN_MODULE_GLADIATOR = ITEMS.register(
            "groin_module_gladiator",
            () -> new ModularArmorPieceItem(ModularArmorPieceItem.ModuleType.GROIN, "ru_gladiator")
    );

    // ==================== 中系防弹衣（从早期型号到现役携防一体，20 款独立建模） ====================
    public static final RegistryObject<Item> VEST_CN_TF95_79 = ITEMS.register(
            "vest_cn_tf95_79",
            () -> new PlateCarrierItem("vest_cn_tf95_79", 0.21f, 0.010f, 155, 0, 5.2,
                    false, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor_nylon", 0.40f,
                    PlateCarrierItem.ArmorTier.TIER_1)
    );

    public static final RegistryObject<Item> VEST_CN_89 = ITEMS.register(
            "vest_cn_89",
            () -> new PlateCarrierItem("vest_cn_89", 0.23f, 0.012f, 170, 0, 5.8,
                    false, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.42f,
                    PlateCarrierItem.ArmorTier.TIER_1)
    );

    public static final RegistryObject<Item> VEST_CN_94 = ITEMS.register(
            "vest_cn_94",
            () -> new PlateCarrierItem("vest_cn_94", 0.22f, 0.014f, 185, 0, 6.4,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.36f,
                    PlateCarrierItem.ArmorTier.TIER_2)
    );

    public static final RegistryObject<Item> VEST_CN_04B = ITEMS.register(
            "vest_cn_04b",
            () -> new PlateCarrierItem("vest_cn_04b", 0.24f, 0.014f, 195, 0, 6.8,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.38f,
                    PlateCarrierItem.ArmorTier.TIER_2)
    );

    public static final RegistryObject<Item> VEST_CN_06 = ITEMS.register(
            "vest_cn_06",
            () -> new PlateCarrierItem("vest_cn_06", 0.28f, 0.020f, 240, 4, 9.2,
                    true, true, "cn_06", null, "tooltip.tacz_bnb.carrier.soft_armor_aramid", 0.44f,
                    PlateCarrierItem.ArmorTier.TIER_4, 12)
    );

    public static final RegistryObject<Item> VEST_CN_06_PAP = ITEMS.register(
            "vest_cn_06_pap",
            () -> new PlateCarrierItem("vest_cn_06_pap", 0.24f, 0.014f, 215, 3, 8.2,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.34f,
                    PlateCarrierItem.ArmorTier.TIER_3_BALANCED)
    );

    public static final RegistryObject<Item> VEST_CN_GA_08 = ITEMS.register(
            "vest_cn_ga_08",
            () -> new PlateCarrierItem("vest_cn_ga_08", 0.20f, 0.008f, 185, 2, 7.0,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.28f,
                    PlateCarrierItem.ArmorTier.TIER_2)
    );

    public static final RegistryObject<Item> VEST_CN_12_PAP = ITEMS.register(
            "vest_cn_12_pap",
            () -> new PlateCarrierItem("vest_cn_12_pap", 0.22f, 0.012f, 215, 4, 8.4,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.32f,
                    PlateCarrierItem.ArmorTier.TIER_3_BALANCED)
    );

    public static final RegistryObject<Item> VEST_CN_15_PAP = ITEMS.register(
            "vest_cn_15_pap",
            () -> new PlateCarrierItem("vest_cn_15_pap", 0.28f, 0.018f, 245, 4, 9.5,
                    true, true, "cn_15", null, "tooltip.tacz_bnb.carrier.soft_armor_aramid", 0.42f,
                    PlateCarrierItem.ArmorTier.TIER_4, 12)
    );

    public static final RegistryObject<Item> VEST_CN_15_SOF = ITEMS.register(
            "vest_cn_15_sof",
            () -> new PlateCarrierItem("vest_cn_15_sof", 0.16f, 0.006f, 200, 3, 8.2,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.24f,
                    PlateCarrierItem.ArmorTier.TIER_3_LIGHT)
    );

    public static final RegistryObject<Item> VEST_CN_17_SWAT = ITEMS.register(
            "vest_cn_17_swat",
            () -> new PlateCarrierItem("vest_cn_17_swat", 0.29f, 0.020f, 255, 4, 9.8,
                    true, true, "cn_17_swat", null, "tooltip.tacz_bnb.carrier.soft_armor_aramid", 0.44f,
                    PlateCarrierItem.ArmorTier.TIER_4, 12)
    );

    public static final RegistryObject<Item> VEST_CN_NORINCO_LPC = ITEMS.register(
            "vest_cn_norinco_lpc",
            () -> new PlateCarrierItem("vest_cn_norinco_lpc", 0.16f, 0.006f, 205, 3, 8.3,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor", 0.24f,
                    PlateCarrierItem.ArmorTier.TIER_3_LIGHT)
    );

    public static final RegistryObject<Item> VEST_CN_NORINCO_HPC = ITEMS.register(
            "vest_cn_norinco_hpc",
            () -> new PlateCarrierItem("vest_cn_norinco_hpc", 0.29f, 0.020f, 260, 4, 9.8,
                    true, true, "cn_norinco_hpc", null, "tooltip.tacz_bnb.carrier.soft_armor_aramid", 0.45f,
                    PlateCarrierItem.ArmorTier.TIER_4, 16)
    );

    public static final RegistryObject<Item> VEST_CN_19_LIGHT = ITEMS.register(
            "vest_cn_19_light",
            () -> new PlateCarrierItem("vest_cn_19_light", 0.16f, 0.005f, 205, 3, 8.4,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor_aramid", 0.24f,
                    PlateCarrierItem.ArmorTier.TIER_3_LIGHT)
    );

    public static final RegistryObject<Item> VEST_CN_21_STD = ITEMS.register(
            "vest_cn_21_std",
            () -> new PlateCarrierItem("vest_cn_21_std", 0.22f, 0.010f, 230, 4, 8.8,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor_aramid", 0.34f,
                    PlateCarrierItem.ArmorTier.TIER_3_BALANCED, 12)
    );

    public static final RegistryObject<Item> VEST_CN_21_ARID = ITEMS.register(
            "vest_cn_21_arid",
            () -> new PlateCarrierItem("vest_cn_21_arid", 0.22f, 0.010f, 230, 4, 8.8,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor_aramid", 0.34f,
                    PlateCarrierItem.ArmorTier.TIER_3_BALANCED, 12)
    );

    public static final RegistryObject<Item> VEST_CN_21_HEAVY = ITEMS.register(
            "vest_cn_21_heavy",
            () -> new PlateCarrierItem("vest_cn_21_heavy", 0.30f, 0.018f, 265, 4, 10.2,
                    true, true, "cn_21", null, "tooltip.tacz_bnb.carrier.soft_armor_aramid", 0.46f,
                    PlateCarrierItem.ArmorTier.TIER_4, 16)
    );

    public static final RegistryObject<Item> VEST_CN_21_SOF = ITEMS.register(
            "vest_cn_21_sof",
            () -> new PlateCarrierItem("vest_cn_21_sof", 0.17f, 0.004f, 215, 3, 8.6,
                    true, false, null, null, "tooltip.tacz_bnb.carrier.soft_armor_aramid", 0.25f,
                    PlateCarrierItem.ArmorTier.TIER_3_LIGHT)
    );

    public static final RegistryObject<Item> VEST_CN_21_PAP = ITEMS.register(
            "vest_cn_21_pap",
            () -> new PlateCarrierItem("vest_cn_21_pap", 0.29f, 0.018f, 255, 4, 9.8,
                    true, true, "cn_21_pap", null, "tooltip.tacz_bnb.carrier.soft_armor_aramid", 0.44f,
                    PlateCarrierItem.ArmorTier.TIER_4, 12)
    );

    public static final RegistryObject<Item> VEST_CN_24_NEXTGEN = ITEMS.register(
            "vest_cn_24_nextgen",
            () -> new PlateCarrierItem("vest_cn_24_nextgen", 0.32f, 0.014f, 280, 4, 10.6,
                    true, true, "cn_24", null, "tooltip.tacz_bnb.carrier.soft_armor_aramid", 0.48f,
                    PlateCarrierItem.ArmorTier.TIER_4, 20)
    );

    // 中系重甲专属护肩 / 护裆组件（各自独立模型与贴图，不混用其他体系）
    public static final RegistryObject<Item> SHOULDER_MODULE_CN_06 = ITEMS.register(
            "shoulder_module_cn_06",
            () -> new ModularArmorPieceItem(ModularArmorPieceItem.ModuleType.SHOULDER, "cn_06")
    );
    public static final RegistryObject<Item> GROIN_MODULE_CN_06 = ITEMS.register(
            "groin_module_cn_06",
            () -> new ModularArmorPieceItem(ModularArmorPieceItem.ModuleType.GROIN, "cn_06")
    );
    public static final RegistryObject<Item> SHOULDER_MODULE_CN_15 = ITEMS.register(
            "shoulder_module_cn_15",
            () -> new ModularArmorPieceItem(ModularArmorPieceItem.ModuleType.SHOULDER, "cn_15")
    );
    public static final RegistryObject<Item> GROIN_MODULE_CN_15 = ITEMS.register(
            "groin_module_cn_15",
            () -> new ModularArmorPieceItem(ModularArmorPieceItem.ModuleType.GROIN, "cn_15")
    );
    public static final RegistryObject<Item> SHOULDER_MODULE_CN_17_SWAT = ITEMS.register(
            "shoulder_module_cn_17_swat",
            () -> new ModularArmorPieceItem(ModularArmorPieceItem.ModuleType.SHOULDER, "cn_17_swat")
    );
    public static final RegistryObject<Item> GROIN_MODULE_CN_17_SWAT = ITEMS.register(
            "groin_module_cn_17_swat",
            () -> new ModularArmorPieceItem(ModularArmorPieceItem.ModuleType.GROIN, "cn_17_swat")
    );
    public static final RegistryObject<Item> SHOULDER_MODULE_CN_NORINCO_HPC = ITEMS.register(
            "shoulder_module_cn_norinco_hpc",
            () -> new ModularArmorPieceItem(ModularArmorPieceItem.ModuleType.SHOULDER, "cn_norinco_hpc")
    );
    public static final RegistryObject<Item> GROIN_MODULE_CN_NORINCO_HPC = ITEMS.register(
            "groin_module_cn_norinco_hpc",
            () -> new ModularArmorPieceItem(ModularArmorPieceItem.ModuleType.GROIN, "cn_norinco_hpc")
    );
    public static final RegistryObject<Item> SHOULDER_MODULE_CN_21 = ITEMS.register(
            "shoulder_module_cn_21",
            () -> new ModularArmorPieceItem(ModularArmorPieceItem.ModuleType.SHOULDER, "cn_21")
    );
    public static final RegistryObject<Item> GROIN_MODULE_CN_21 = ITEMS.register(
            "groin_module_cn_21",
            () -> new ModularArmorPieceItem(ModularArmorPieceItem.ModuleType.GROIN, "cn_21")
    );
    public static final RegistryObject<Item> SHOULDER_MODULE_CN_21_PAP = ITEMS.register(
            "shoulder_module_cn_21_pap",
            () -> new ModularArmorPieceItem(ModularArmorPieceItem.ModuleType.SHOULDER, "cn_21_pap")
    );
    public static final RegistryObject<Item> GROIN_MODULE_CN_21_PAP = ITEMS.register(
            "groin_module_cn_21_pap",
            () -> new ModularArmorPieceItem(ModularArmorPieceItem.ModuleType.GROIN, "cn_21_pap")
    );
    public static final RegistryObject<Item> SHOULDER_MODULE_CN_24 = ITEMS.register(
            "shoulder_module_cn_24",
            () -> new ModularArmorPieceItem(ModularArmorPieceItem.ModuleType.SHOULDER, "cn_24")
    );
    public static final RegistryObject<Item> GROIN_MODULE_CN_24 = ITEMS.register(
            "groin_module_cn_24",
            () -> new ModularArmorPieceItem(ModularArmorPieceItem.ModuleType.GROIN, "cn_24")
    );

    // ==================== 可拆卸外挂防护组件 ====================
    public static final RegistryObject<Item> SHOULDER_MODULE_6B45 = ITEMS.register(
            "shoulder_module_6b45",
            () -> new ModularArmorPieceItem(ModularArmorPieceItem.ModuleType.SHOULDER, "ru_6b45")
    );

    public static final RegistryObject<Item> GROIN_MODULE_6B45 = ITEMS.register(
            "groin_module_6b45",
            () -> new ModularArmorPieceItem(ModularArmorPieceItem.ModuleType.GROIN, "ru_6b45")
    );

    public static final RegistryObject<Item> SHOULDER_MODULE_IBA = ITEMS.register(
            "shoulder_module_iba",
            () -> new ModularArmorPieceItem(ModularArmorPieceItem.ModuleType.SHOULDER, "us_iba")
    );

    public static final RegistryObject<Item> GROIN_MODULE_IBA = ITEMS.register(
            "groin_module_iba",
            () -> new ModularArmorPieceItem(ModularArmorPieceItem.ModuleType.GROIN, "us_iba")
    );

    public static final RegistryObject<Item> SHOULDER_MODULE_IOTV = ITEMS.register(
            "shoulder_module_iotv",
            () -> new ModularArmorPieceItem(ModularArmorPieceItem.ModuleType.SHOULDER, "us_ocp")
    );

    public static final RegistryObject<Item> GROIN_MODULE_IOTV = ITEMS.register(
            "groin_module_iotv",
            () -> new ModularArmorPieceItem(ModularArmorPieceItem.ModuleType.GROIN, "us_ocp")
    );

    // ==================== 弹挂 / 胸挂（美系 10 + 俄系 10 + 中系 10 = 共 30 款） ====================
    // 美系 10 款 (US T1 ~ T4)
    public static final RegistryObject<Item> RIG_US_M1956 = registerChestRig("rig_us_m1956");
    public static final RegistryObject<Item> RIG_US_ALICE_LC2 = registerChestRig("rig_us_alice_lc2");
    public static final RegistryObject<Item> RIG_US_LBV88 = registerChestRig("rig_us_lbv88");
    public static final RegistryObject<Item> RIG_US_FLC_MOLLE = registerChestRig("rig_us_flc_molle");
    public static final RegistryObject<Item> RIG_US_TAP_OCP = registerChestRig("rig_us_tap_ocp");
    public static final RegistryObject<Item> RIG_US_EAGLE_RRV = registerChestRig("rig_us_eagle_rrv");
    public static final RegistryObject<Item> RIG_US_MAYFLOWER_UW = registerChestRig("rig_us_mayflower_uw");
    public static final RegistryObject<Item> RIG_US_HALEY_D3CRM = registerChestRig("rig_us_haley_d3crm");
    public static final RegistryObject<Item> RIG_US_SPIRITUS_MK5 = registerChestRig("rig_us_spiritus_mk5");
    public static final RegistryObject<Item> RIG_US_CRYE_AIRLITE = registerChestRig("rig_us_crye_airlite");

    // 俄系 10 款 (RU T1 ~ T4)
    public static final RegistryObject<Item> RIG_RU_LIFCHIK = registerChestRig("rig_ru_lifchik");
    public static final RegistryObject<Item> RIG_RU_POYAS_A = registerChestRig("rig_ru_poyas_a");
    public static final RegistryObject<Item> RIG_RU_6SH92 = registerChestRig("rig_ru_6sh92");
    public static final RegistryObject<Item> RIG_RU_GRAD2 = registerChestRig("rig_ru_grad2");
    public static final RegistryObject<Item> RIG_RU_SMERSH_AK = registerChestRig("rig_ru_smersh_ak");
    public static final RegistryObject<Item> RIG_RU_6SH112 = registerChestRig("rig_ru_6sh112");
    public static final RegistryObject<Item> RIG_RU_ALPHA_RIG = registerChestRig("rig_ru_alpha_rig");
    public static final RegistryObject<Item> RIG_RU_6SH117 = registerChestRig("rig_ru_6sh117");
    public static final RegistryObject<Item> RIG_RU_WARTECH_MK3 = registerChestRig("rig_ru_wartech_mk3");
    public static final RegistryObject<Item> RIG_RU_ARS_ARMA_D3CR = registerChestRig("rig_ru_ars_arma_d3cr");

    // 中系 10 款 (CN T1 ~ T4，含已有 56 式冲锋枪弹挂)
    public static final RegistryObject<Item> TYPE_56_CHEST_RIG = ITEMS.register(
            "type_56_chest_rig",
            ChestRigItem::new
    );
    public static final RegistryObject<Item> RIG_CN_TYPE81 = registerChestRig("rig_cn_type81");
    public static final RegistryObject<Item> RIG_CN_TYPE95_01 = registerChestRig("rig_cn_type95_01");
    public static final RegistryObject<Item> RIG_CN_TYPE07_WL = registerChestRig("rig_cn_type07_wl");
    public static final RegistryObject<Item> RIG_CN_TYPE07_ARID = registerChestRig("rig_cn_type07_arid");
    public static final RegistryObject<Item> RIG_CN_SWAT_TAC = registerChestRig("rig_cn_swat_tac");
    public static final RegistryObject<Item> RIG_CN_TYPE15_SOF = registerChestRig("rig_cn_type15_sof");
    public static final RegistryObject<Item> RIG_CN_TYPE19_STARRY = registerChestRig("rig_cn_type19_starry");
    public static final RegistryObject<Item> RIG_CN_TYPE21_MICRO = registerChestRig("rig_cn_type21_micro");
    public static final RegistryObject<Item> RIG_CN_NORINCO_HEAVY = registerChestRig("rig_cn_norinco_heavy");

    private static RegistryObject<Item> registerChestRig(String id) {
        return ITEMS.register(id, () -> new ChestRigItem(id));
    }

    // ==================== 防弹插板 ====================
    // 参数：防护等级、基础枪伤减免、抗穿甲系数(越高越能抗穿甲弹)、最大耐久
    public static final RegistryObject<Item> PLATE_NIJ_3A = ITEMS.register(
            "plate_nij_3a",
            () -> new BallisticPlateItem(2, 0.42f, 0.20f, 95)
    );

    public static final RegistryObject<Item> PLATE_NIJ_3 = ITEMS.register(
            "plate_nij_3",
            () -> new BallisticPlateItem(3, 0.65f, 0.45f, 120)
    );

    public static final RegistryObject<Item> PLATE_STEEL_3_PLUS = ITEMS.register(
            "plate_steel_3_plus",
            () -> new BallisticPlateItem(3, 0.72f, 0.60f, 210)
    );

    public static final RegistryObject<Item> PLATE_NIJ_4_ESAPI = ITEMS.register(
            "plate_nij_4_esapi",
            () -> new BallisticPlateItem(4, 0.85f, 0.85f, 180)
    );

    public static final RegistryObject<Item> PLATE_XSAPI = ITEMS.register(
            "plate_xsapi",
            () -> new BallisticPlateItem(5, 0.90f, 0.94f, 200)
    );

    public static final RegistryObject<Item> PLATE_NIJ_2 = ITEMS.register(
            "plate_nij_2",
            () -> new BallisticPlateItem(1, 0.34f, 0.12f, 80)
    );

    public static final RegistryObject<Item> PLATE_INTERCEPTOR_ISAPO = ITEMS.register(
            "plate_interceptor_isapo",
            () -> new BallisticPlateItem(3, 0.68f, 0.50f, 130)
    );

    public static final RegistryObject<Item> PLATE_SAPI = ITEMS.register(
            "plate_sapi",
            () -> new BallisticPlateItem(4, 0.78f, 0.72f, 150)
    );

    public static final RegistryObject<Item> PLATE_ESAPI_REV_G = ITEMS.register(
            "plate_esapi_rev_g",
            () -> new BallisticPlateItem(4, 0.87f, 0.88f, 190)
    );

    public static final RegistryObject<Item> PLATE_ESAPI_REV_J = ITEMS.register(
            "plate_esapi_rev_j",
            () -> new BallisticPlateItem(4, 0.88f, 0.90f, 205)
    );

    public static final RegistryObject<Item> PLATE_SOCOM_SPEAR = ITEMS.register(
            "plate_socom_spear",
            () -> new BallisticPlateItem(4, 0.82f, 0.78f, 175)
    );

    public static final RegistryObject<Item> PLATE_SWIMMER_CUT_3_PLUS = ITEMS.register(
            "plate_swimmer_cut_3_plus",
            () -> new BallisticPlateItem(3, 0.74f, 0.66f, 155)
    );

    public static final RegistryObject<Item> PLATE_NIJ_RF2 = ITEMS.register(
            "plate_nij_rf2",
            () -> new BallisticPlateItem(4, 0.80f, 0.82f, 165)
    );

    public static final RegistryObject<Item> PLATE_NIJ_RF3 = ITEMS.register(
            "plate_nij_rf3",
            () -> new BallisticPlateItem(5, 0.89f, 0.92f, 195)
    );

    public static final RegistryObject<Item> PLATE_MSAPI = ITEMS.register(
            "plate_msapi",
            () -> new BallisticPlateItem(5, 0.92f, 0.95f, 220)
    );

    // ==================== 俄系防弹插板（真实俄军 / 内务部 / FORT 制式型号） ====================
    public static final RegistryObject<Item> PLATE_6B13_ARAMID = ITEMS.register(
            "plate_6b13_aramid",
            () -> new BallisticPlateItem(1, 0.32f, 0.12f, 85)
    );

    public static final RegistryObject<Item> PLATE_KORA_KULON_BR2 = ITEMS.register(
            "plate_kora_kulon_br2",
            () -> new BallisticPlateItem(2, 0.48f, 0.28f, 145)
    );

    public static final RegistryObject<Item> PLATE_6B12_STEEL = ITEMS.register(
            "plate_6b12_steel",
            () -> new BallisticPlateItem(3, 0.62f, 0.44f, 180)
    );

    public static final RegistryObject<Item> PLATE_6B23_1_STEEL = ITEMS.register(
            "plate_6b23_1_steel",
            () -> new BallisticPlateItem(3, 0.68f, 0.54f, 200)
    );

    public static final RegistryObject<Item> PLATE_MODUL_MONOLIT = ITEMS.register(
            "plate_modul_monolit",
            () -> new BallisticPlateItem(4, 0.74f, 0.62f, 225)
    );

    public static final RegistryObject<Item> PLATE_KORUND_VM_STEEL = ITEMS.register(
            "plate_korund_vm_steel",
            () -> new BallisticPlateItem(4, 0.78f, 0.70f, 235)
    );

    public static final RegistryObject<Item> PLATE_6B23_2_CERAMIC = ITEMS.register(
            "plate_6b23_2_ceramic",
            () -> new BallisticPlateItem(4, 0.80f, 0.75f, 165)
    );

    public static final RegistryObject<Item> PLATE_FORT_DEFENDER_2 = ITEMS.register(
            "plate_fort_defender_2",
            () -> new BallisticPlateItem(4, 0.81f, 0.76f, 220)
    );

    public static final RegistryObject<Item> PLATE_GRANIT_4 = ITEMS.register(
            "plate_granit_4",
            () -> new BallisticPlateItem(4, 0.82f, 0.79f, 170)
    );

    public static final RegistryObject<Item> PLATE_KORUND_VMK_CERAMIC = ITEMS.register(
            "plate_korund_vmk_ceramic",
            () -> new BallisticPlateItem(4, 0.83f, 0.80f, 185)
    );

    public static final RegistryObject<Item> PLATE_GRANIT_4M = ITEMS.register(
            "plate_granit_4m",
            () -> new BallisticPlateItem(4, 0.85f, 0.84f, 180)
    );

    public static final RegistryObject<Item> PLATE_FORT_GLADIATOR = ITEMS.register(
            "plate_fort_gladiator",
            () -> new BallisticPlateItem(5, 0.88f, 0.89f, 190)
    );

    public static final RegistryObject<Item> PLATE_GRANIT_5A = ITEMS.register(
            "plate_granit_5a",
            () -> new BallisticPlateItem(5, 0.89f, 0.91f, 195)
    );

    public static final RegistryObject<Item> PLATE_GRANIT_6A = ITEMS.register(
            "plate_granit_6a",
            () -> new BallisticPlateItem(5, 0.92f, 0.94f, 210)
    );

    public static final RegistryObject<Item> PLATE_FORT_REDUT_T5 = ITEMS.register(
            "plate_fort_redut_t5",
            () -> new BallisticPlateItem(5, 0.93f, 0.96f, 215)
    );

    // ==================== 中系防弹插板（GA141 / 04-21式 / 北方工业外贸） ====================
    public static final RegistryObject<Item> PLATE_GA_2_ARAMID = ITEMS.register(
            "plate_ga_2_aramid",
            () -> new BallisticPlateItem(1, 0.33f, 0.14f, 90)
    );

    public static final RegistryObject<Item> PLATE_04_STEEL = ITEMS.register(
            "plate_04_steel",
            () -> new BallisticPlateItem(3, 0.64f, 0.48f, 185)
    );

    public static final RegistryObject<Item> PLATE_GA_4_PE = ITEMS.register(
            "plate_ga_4_pe",
            () -> new BallisticPlateItem(3, 0.72f, 0.56f, 145)
    );

    public static final RegistryObject<Item> PLATE_15_PE_LIGHT = ITEMS.register(
            "plate_15_pe_light",
            () -> new BallisticPlateItem(3, 0.74f, 0.64f, 160)
    );

    public static final RegistryObject<Item> PLATE_06_ALUMINA = ITEMS.register(
            "plate_06_alumina",
            () -> new BallisticPlateItem(4, 0.78f, 0.72f, 155)
    );

    public static final RegistryObject<Item> PLATE_GA_5_ALUMINA = ITEMS.register(
            "plate_ga_5_alumina",
            () -> new BallisticPlateItem(4, 0.81f, 0.78f, 170)
    );

    public static final RegistryObject<Item> PLATE_19_PE_SIC = ITEMS.register(
            "plate_19_pe_sic",
            () -> new BallisticPlateItem(4, 0.83f, 0.81f, 175)
    );

    public static final RegistryObject<Item> PLATE_15_SIC = ITEMS.register(
            "plate_15_sic",
            () -> new BallisticPlateItem(4, 0.84f, 0.83f, 180)
    );

    public static final RegistryObject<Item> PLATE_WJ_ASSAULT_GA5 = ITEMS.register(
            "plate_wj_assault_ga5",
            () -> new BallisticPlateItem(4, 0.85f, 0.85f, 185)
    );

    public static final RegistryObject<Item> PLATE_21_STD_SIC = ITEMS.register(
            "plate_21_std_sic",
            () -> new BallisticPlateItem(4, 0.86f, 0.86f, 190)
    );

    public static final RegistryObject<Item> PLATE_GA_6_SIC = ITEMS.register(
            "plate_ga_6_sic",
            () -> new BallisticPlateItem(5, 0.89f, 0.91f, 195)
    );

    public static final RegistryObject<Item> PLATE_21_ENH_SIC = ITEMS.register(
            "plate_21_enh_sic",
            () -> new BallisticPlateItem(5, 0.90f, 0.92f, 205)
    );

    public static final RegistryObject<Item> PLATE_NORINCO_B4C = ITEMS.register(
            "plate_norinco_b4c",
            () -> new BallisticPlateItem(5, 0.91f, 0.93f, 210)
    );

    public static final RegistryObject<Item> PLATE_21_B4C_SOF = ITEMS.register(
            "plate_21_b4c_sof",
            () -> new BallisticPlateItem(5, 0.93f, 0.95f, 200)
    );

    public static final RegistryObject<Item> PLATE_PLA_HEAVY_B4C = ITEMS.register(
            "plate_pla_heavy_b4c",
            () -> new BallisticPlateItem(5, 0.94f, 0.97f, 225)
    );

    // ==================== 训练场测试人偶靶子 ====================
    public static final RegistryObject<Item> BALLISTIC_DUMMY = ITEMS.register(
            "ballistic_dummy",
            BallisticDummyItem::new
    );

    public static final RegistryObject<Item> LINKED_BALLISTIC_DUMMY = ITEMS.register(
            "linked_ballistic_dummy",
            LinkedBallisticDummyItem::new
    );

    // ==================== 胸前魔术贴国旗 / 士气章 ====================
    public static final RegistryObject<Item> FLAG_PATCH_CN = ITEMS.register(
            "flag_patch_cn",
            () -> new FlagPatchItem("cn")
    );

    public static final RegistryObject<Item> FLAG_PATCH_US = ITEMS.register(
            "flag_patch_us",
            () -> new FlagPatchItem("us")
    );

    public static final RegistryObject<Item> FLAG_PATCH_RU = ITEMS.register(
            "flag_patch_ru",
            () -> new FlagPatchItem("ru")
    );

    public static final RegistryObject<Item> FLAG_PATCH_UN = ITEMS.register(
            "flag_patch_un",
            () -> new FlagPatchItem("un")
    );

    public static final RegistryObject<Item> FLAG_PATCH_MEDIC = ITEMS.register(
            "flag_patch_medic",
            () -> new FlagPatchItem("medic")
    );

    public static final RegistryObject<Item> FLAG_PATCH_TACTICAL = ITEMS.register(
            "flag_patch_tactical",
            () -> new FlagPatchItem("tactical")
    );

    // ==================== 专属战术工作台 ====================
    public static final RegistryObject<Item> ARMOR_WORKBENCH = ITEMS.register(
            "armor_workbench",
            () -> new WorkbenchBlockItem(ModBlocks.ARMOR_WORKBENCH.get(), WorkbenchStation.ARMOR)
    );

    public static final RegistryObject<Item> ORDNANCE_WORKBENCH = ITEMS.register(
            "ordnance_workbench",
            () -> new WorkbenchBlockItem(ModBlocks.ORDNANCE_WORKBENCH.get(), WorkbenchStation.ORDNANCE)
    );

    private ModItems() {
    }

    public static void register(IEventBus modEventBus) {
        ITEMS.register(modEventBus);
    }
}
