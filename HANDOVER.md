# TACZ Bastion & Blast (`tacz_bnb`) 项目开发交接文档

> 最后更新：2026-12-05（`0.1.0` 发版收口基线）  
> 适用版本：Minecraft 1.20.1 · Forge 47.4 · JDK-25 构建环境

---

## 1. 环境与构建命令

- **Java 环境**：`G:\MC\MOD  zhizuo\TACZ\工具\jdk-25`
- **常用构建验证命令**（PowerShell）：
  ```powershell
  $env:JAVA_HOME="G:\MC\MOD  zhizuo\TACZ\工具\jdk-25"; ./gradlew.bat build --no-daemon
  ```
- **Mod ID**：`tacz_bnb`（显示名 `TACZ: Bastion & Blast`，当前版本 `0.1.0`）
- **数据驱动工作台配方**：`405` 项（护具装配台 `323` 项 + 军械爆破工作台 `82` 项），可选兼容 **JEI**（零强依赖）
- **已注册物品规模**：护甲/头盔/配件/弹挂/工作台/假人及投掷物/阵地爆破/补给箱全系就绪

---

## 2. 核心目录与关键类索引

### 2.1 物品与数据存储 (`com.taczbastion.item` / `menu` / `network`)
- `TacticalHelmetItem.java`：战术头盔基类，支持爆头减伤、倍率上限、防破片系数、槽位掩码（`SLOT_MASK_*`）、有效护甲计算（`getEffectiveArmorValue`）。
- `HelmetModuleItem.java` / `HelmetModuleSpec.java`：头盔外挂配件定义，含光学配置、面罩覆盖类型（`VisorCoverage`）、防破片加成、电池容量、减震系数等。
- `HelmetStorage.java`：头盔 8 槽位模块序列化（NVG、左右导轨、通讯耳机、顶部频闪、魔术贴章、防护面罩、后脑配重）、开关状态与电量管理。
- `PlateCarrierItem.java` / `PlateCarrierStorage.java` / `ModularArmorPieceItem.java`：携板背心、插板与护肩/护裆模块化系统（美/俄/中三系隔离）。
- `HelmetMenu.java` / `PlateCarrierMenu.java` / `ChestRigMenu.java`：改装台容器菜单。`HelmetMenu` 已支持 `VisorCoverage.LOWER_MANDIBLE` 下颌护甲与 `NVG` 共存，并通过 `getSlotLockReasonKey(int slot)` 提供精确槽位锁定原因。
- `BastionNetwork.java`：网络包注册中心，包含头盔改装一键装卸同步包 `C2SRefitHelmetPacket`。

### 2.2 战斗与弹道 (`com.taczbastion.combat` / `entity`)
- `BallisticDamageHandler.java` / `BlastDamageHandler.java`：TACZ 枪械弹道命中判定、软甲/插板分层削减、头盔与面罩爆头/破片防护。
- `EntityAnatomyProfile.java`：部位命中与人体解剖学判定。
- `BallisticDummyEntity.java` / `LinkedDummyTracker.java` / `LinkedDummyConfig.java`：常规弹道测试假人与**联动弹道测试假人（Linked Ballistic Dummy）**，支持实时同步玩家装备配置、互斥穿戴与保护属性继承。

### 2.3 客户端渲染与交互 (`com.taczbastion.client`)
- **模型与渲染**：
  - `BedrockModelManager.java`：Bedrock `.geo.json` 模型与贴图统一缓存加载。
  - `HelmetModuleRenderer.java` / `HelmetSurfaceSnapper.java`：头盔外挂配件挂载渲染、表面吸附与自发光状态显示。
  - `ModularModuleRenderer.java` / `FlagPatchRenderer.java`：防弹衣护肩/护裆与魔术贴章渲染。
  - `ArmorDecalRenderer.java`：受击弹痕贴花渲染（已修复 Z-depth 穿透与侧面命中定位）。
  - `TacticalGeoItemRenderer.java`：3D 物品栏图标渲染（含已装配子模块同步渲染）。
- **视觉与光学 HUD**：
  - `NvgClientHandler.java` / `NvgPhosphorRenderer.java` / `EnvgThermalRenderer.java` / `NvgOpticsProfile.java`：夜视仪单/双/四目磷光视野与 ENVG-B 热成像融合。
  - `GogglesEffectHandler.java`：风镜与防弹面罩第一人称光学玻璃滤镜覆盖层（960×540 透明防弹罩质感 + 极简边缘框架）。
  - `TaskLightSpotlightRenderer.java` / `TaskLightBlockManager.java`：头盔导轨战术灯白光/红光照明与状态可视化。
  - `ComTacAudioHandler.java`：战术耳机拾音降噪与枪声压缩。
- **改装终端与轮盘 UI**：
  - `HelmetScreen.java`：深空战术蓝图 3D 终端（对齐 `PlateCarrierScreen` 视觉），右侧采用紧凑 `2×4` 实体槽位条 + 护甲同款动态选中部位改装卡（带缩略图一键快装/替换/卸下，同时保留自由拖拽），舞台右上角仅在装配可翻折配件时显示展开/收起预览。
  - `TacticalUiNodes.java` / `TacticalUiWidgets.java`：共享 45° 亚像素矢量菱形节点与标题图标（`drawHeaderDiamond`）、蓝图舞台背景、四角括号、滚动箭头与文本截断组件。
  - `PlateCarrierScreen.java` / `ChestRigScreen.java` / `LinkedDummyConfigScreen.java` / `BastionConfigScreen.java`：携板背心、胸挂、联动假人与配置界面。
  - `HelmetTacticalRadialScreen.java` / `TacticalPouchRadialScreen.java`：长按 `N` 战术轮盘与弹匣包轮盘，支持状态记忆与扇区颜色即时刷新。
- **架构与扩展性底座（2026-11-28 重构收口）**：
  - `HelmetModuleSpec.java` 已统一收拢耳机音频曲线（`HeadsetAudioProfile`）、导轨盔灯光束参数（`TaskLightBeamProfile`）与面罩 HUD/玻璃裂纹规则（`VisorHudProfile`），消除 `ComTacAudioHandler`、`TaskLightSpotlightRenderer`、`GogglesEffectHandler` 中大量散落的字符串 `switch`。
  - `BastionApi.getChestRigOverlayProfileByKey` 已改为自动扫描 `ModItems` 推导并缓存（修复俄系重甲靶子漏配问题，自动兼容所有后续新甲）。
  - `TacticalGeoItemRenderer.resolveSpec` 已支持按物品类型自动回退默认 3D 展示参数（新增弹挂/头盔/防弹衣/插板不再因漏写 `Map.entry` 而白图）。
  - `RefitPacketHandlers.java` 已从 `BastionNetwork.java` 拆离改装服务端业务逻辑；创造模式标签页已将 `头盔` 与 `头盔配件` 拆分为独立页签。

---

## 3. 已完成内容盘点（截至当前版本）

### 3.1 装备体系覆盖
- **头盔（美/俄/中）**：涵盖 M1、PASGT、MICH 2000/2001、USMC ECH、Ops-Core FAST MT/SF、Airframe、EXFIL、MTEK Flux、IHPS、SSh-68、6B7-1M、6B27、6B47、ZSh-1-2M、K6-3、Altyn、Maska-1Sh、Rys-T、Vulkan-5、LShZ-1+、Tor-L、GK80、QGF-02/03/11、WJ-03、PAP 重突、SWAT-17、15A、19 式星空、21 式高切、北方工业 PE 等。
- **防弹衣与插板（美/俄/中）**：涵盖 PASGT、IBA、IOTV Gen4、JPC 2.0、Crye AVS/CPC、Ferro FCPC V5、Spiritus LV119、6B2~6B46、FORT Defender-2/Gladiator/Redut-M、04/06/15/17/19/21/24 式等防弹衣及对应插板与护肩/护裆。
- **头盔配件（美 / 俄 / 中三系 6 大类全面完备，含俄系 36 件 + 中系 36 件）**：
  - **NVG**：美系 PVS-7 / PVS-14 / PVS-15 / PVS-31A / GPNVG-18 / DTNVS / ENVG-B；俄系 PNV-10T / 1PN105 / 1PN138 / PN-21K / Dedal DVS-8 / Katod ONV-S（热融合）；中系 WGG-1 / 19式单目 / 21式双目白磷 / 北方工业 NVD-B31 / QNVG-4 四目白磷全景 / 北方工业 IR-5118 热融合
  - **护目镜**：战术风镜
  - **盔灯/摄像机**：美系 Task Light / SureFire HL1 / Princeton Charge & Switch / X300V / MOHOC；俄系 Luch-M / 6E2 / Klesh-1S / Armytek / Klesh-2P / Strelets-Cam；中系 纳丽德 UT31 / rStar 蛇颈 / 17式特警灯 / TA30C 破窗 / 菲尼克斯 TK20R / DSJ-T1 记录仪（均含左右镜像与自发光）
  - **通讯耳机**：美系 ComTac / III / VI / Ops-Core AMP / MSA Sordin / OTTO；俄系 GSSh-01 / 6M2-1 / Oktava ShG-7R / GSSh-A-18M / 5.45 Design / Strelets-Pro；中系 Earmor M32H / 17式特警 / 19式低姿 / 武警重型防爆 / 21式数字 / 北方工业后置导轨数字耳麦
  - **频闪与配重**：美系 6 频闪 + 6 配重；俄系 6 频闪 + 6 配重；中系 纳丽德 UT10 / UT41 / 21式硅胶贴片 / 19式流线频闪 / 北斗搜救信标 / 新一代双频信标 + QGF-11 配重 / 19星空林地 / 21星空荒漠 / 17特警供电包 / 21莫霍克 / 北方工业双芯铝盒
  - **面罩**：美系 6 款；俄系 6 款（绑定对应俄盔）；中系 17式特警面盾 / 21式高切面盾 / 21式星空下颌甲（与 NVG 共存）/ 北方工业 PE 下颌甲（与 NVG 共存）/ 武警重型突击面罩 / 国产新一代重型复合面盾（全系采用 64×64 写实防弹玻璃 + 原生 960×540 光学柔焦 HUD，并严格绑定对应中系头盔）

---

## 4. 必须遵守的开发规范（`.agents/rules/`）

1. **Blockbench MCP 强制建模**：所有新增头盔、防弹衣、外挂配件必须使用 `blockbench` MCP 在 Blockbench 中精细建模并截图预览，严禁盲写坐标脚本。
   - 详见：[add-accessory.md](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/.agents/rules/add-accessory.md)、[add-helmet.md](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/.agents/rules/add-helmet.md)、[add-plate-carrier.md](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/.agents/rules/add-plate-carrier.md)。
2. **模型即状态（多状态可视化）**：带开关/模式的配件（NVG 翻折、盔灯白/红/全开、频闪灯模式等）必须在 3D 模型与自发光贴图上直接体现当前状态。
3. **战损断电与物理状态分离**：头盔耐久归零时不清空机械翻折标记；电子功能经由 `HelmetStorage.areElectronicsUsable` 关闭，但保留物理黑框/遮罩与手动翻折能力。
4. **系列隔离与防穿模**：美/俄/中护甲模块严禁跨系混装；下颌护甲（`LOWER_MANDIBLE`）需避开目镜与 NVG 视线区，支持与夜视仪同时装配。

---

## 5. 下一步工作计划

### 5.1 近期目标（✅ 美/俄/中三系头盔外挂配件已全部闭环）
1. **俄系头盔外挂配件补全（✅ 已完成，6 大类 × 6 款 = 36 件）**：
   - 全部在 Blockbench 5.2.2 中独立精建、写实 64×64 防弹玻璃与 960×540 光学柔焦 HUD 重制、俄盔制式面罩适配与重型铁/钛盔听觉惩罚+硬壳抗弹机制完备。
2. **中系头盔外挂配件补全（✅ 已完成，6 大类 × 6 款 = 36 件）**：
   - 全部在 Blockbench 5.2.2 中独立精建并截图检视，涵盖白磷四目全景、热成像融合、蛇颈/破窗灯与 DSJ-T1 记录仪、后置导轨数字耳麦、北斗搜救/新一代双频信标、21 星空林地/荒漠电池包及 6 款中系专属防弹面盾/下颌护甲（全 36 项资产审计 0 错误，Gradle 构建通过）。

### 5.2 美 / 俄 / 中三系战术弹挂体系（✅ 已全部完成，每系 10 款 = 共 30 款）
- **核心架构与 UI 升级**：
  - 新增 `ChestRigSpec.java` 统一管理 30 款弹挂的构型（微胸挂 / 制式 / 腰背装具 / 重型）、T1~T4 分级、6~15 格动态携行容量、移速负重与魔术贴章挂点；
  - `ChestRigMenu.java` & `ChestRigScreen.java` 升级为深空战术 3D 蓝图终端（360° 拖拽预览、装入弹药实时 3D 鼓包与露弹匣头、臀包鼓包骨骼 `buttpack_flat/bulge`、胸前魔术贴章槽位）；
  - `CuriosCompat.java`、`FlagPatchRenderer.java`、`TacticalArmorRenderHelper.java`、`ArmorModelPoseHelper.java` 全链路打通。
- **三系 30 款全独立建模阵容**：
  - **美系 10 款**：M1956 越战装具、ALICE LC-2、LBV-88 斜插马甲、FLC MOLLE、TAP OCP、Eagle RRV、Mayflower UW Gen IV、Haley D3CRM、Spiritus MK5（含侧翼与医疗腹包）、Crye AirLite SLC；
  - **俄系 10 款**：Lifchik、Poyas-A、6Sh92 Flora、ANA Grad-2、SSO Smersh AK 腰背携行、6Sh112 EMR、Wartech Alpha、6Sh117“勇士”全套、Wartech TV-109/MK3、Ars Arma D3CR-RU；
  - **中系 10 款**：56 式冲锋枪弹挂（升级并入）、81 式四联胸挂、01/95 式早期携行具、07 式林地、07 式荒漠侦察、17 式特警快拔、15 式特战轻挂、19 式星空林地、21 式星空荒漠微胸挂、北方工业重型模块化携行系统。

### 5.3 TACZ 爆破 · 三系战术投掷物体系（✅ 已全部完成，美 16 + 俄 16 + 中 16 = 共 48 款）
- **核心架构与服务端机制（`com.taczbastion.blast`）**：
  - `GrenadeSpec.java` / `BlastItems.java` / `GrenadeItem.java`：全 48 款投掷物规格表与物品注册（独立 `THROWABLES_TAB` 创造栏，按 破片/进攻/温压 → 闪光/多响 → 烟幕/抗热成像 → 燃烧/白磷/催泪，每类 美→俄→中 T1~T4 排布）。
  - `GrenadePouchBridge.java`：三级携行快拔抽取（弹挂副包 `280ms` > 防弹衣胸袋 `360ms` > 背包/突击包 `550ms`），联动弹挂/防弹衣鼓包同步与创造模式免消耗。
  - `BlastNetwork.java` / `GrenadeServerState.java`：服务端权威拉燃倒计时状态机、过久拉爆手心自爆与防二次幽灵投掷保护、死亡/活雷取消落雷、多人第三人称动作广播。
  - `ThrownGrenadeEntity.java` / `BlastDamageHandler.java`：硬/软表面真实弹性弹跳与高速破窗穿透、4 类引信（翻片延时 / 拉火即燃 / RGN·RGO 碰炸双模 / 燃烧瓶碎裂）、斐波那契球面破片射线 + 掩体遮蔽 + 超压衰减单次聚合结算（`ThreadLocal` 守卫防二次减伤/无敌帧吞伤，兼容测试人偶与联动假人）。
  - `TacticalSmokeCloudEntity.java` / `IncendiaryPoolEntity.java`：快速扩散与渐隐烟幕（打断敌对生物索敌、抗红外烟幕 `isLineBlockedByIrSmoke` 精确遮断 ENVG-B 热成像轮廓、CS 催泪瓦斯受防风镜/面罩抑制）与燃烧火海（遵循 `BlastDestructionMode` 保护建筑、铝热剂融甲烧蚀与白磷火星白烟）。
- **客户端动画、感官特效与音效（`com.taczbastion.client.blast` & `sounds`）**：
  - `GrenadeAnimController.java` / `GrenadeInputHandler.java` / `GrenadeRadialScreen.java` / `GrenadeClientExtensions.java`：6 态第一/第三人称双手联动与 `body`/`pin`/`spoon` 骨骼动画（手持左键高抛/右键低滚/R或对侧键弹握片温雷，短按 `X` 收枪瞬抛，长按 `X` 投掷物轮盘）。
  - `BlastClientEffects.java` / `ThrownGrenadeRenderer.java` / `NoopEntityRenderer.java`：闪光弹主帧缓冲定格残影 + 护眼暗屏模式（`FLASHBANG_DARK_MODE`）+ NVG 像增强管过曝与自动门控回落 + 耳机衰减后循环耳鸣与环境闷声 + 烟幕相机染色浓雾 + CS 刺眼边晕；`BastionConfigScreen` 新增爆破破坏模式与闪光护眼暗屏卡片。
  - **资源与音频**：48 款一期投掷物全在 Blockbench 5.2.2 独立建模并导出（128×128 RGBA 写实贴图、`body`/`pin`/`spoon` 骨骼完备）、自定义 Ogg Vorbis 音效与双语本地化齐备，详见 [BLAST_DESIGN.md](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/docs/BLAST_DESIGN.md)。

### 5.4 TACZ 爆破二期 · 阵地爆破物、绊雷/工兵铲与防化防毒体系（✅ 已完成）
- **阵地布设爆破与工兵工具（`com.taczbastion.blast`）**：
  - 21 款布设爆破装药（遥控 C4 / 定向阔剑 / 压发地雷 / 抛射跳雷 / CQB 破门条）、2 款无线起爆器（[DetonatorItem.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/DetonatorItem.java) M57 / PM-4，支持第一人称握持按键动画与频道齐爆/单爆）、多段拐角[TripwireKitItem.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/TripwireKitItem.java)（最多 6 节点挂雷或直连地雷）、[DefusePliersItem.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/DefusePliersItem.java) 无损拆雷与三系[EntrenchingShovelItem.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/EntrenchingShovelItem.java) 挖土掩埋/起土；
  - 共享爆破引擎 [BlastDetonationEngine.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/BlastDetonationEngine.java) 与 [OrdnanceSpec.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/OrdnanceSpec.java)，详见 [BLAST_PHASE2_DESIGN.md](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/docs/BLAST_PHASE2_DESIGN.md)。
- **防毒面具与无色隐蔽毒气 / 残留机制**：
  - 3 款头盔挂载面罩型防毒面具（M50 / PMK-4 / FMJ08）与 4 款独立头戴防毒面具（M40 / S10 / GP-5 / MF11B）；
  - 4 款特种气雾弹（M96 神经毒气 / RGDK-12 / DF-91 / XM-40 酸雾）支持无可见烟云、无状态栏图标、肺部残留持续损伤与视觉扭曲/干呕抖动，搭配牛奶解毒/水流冲刷减缓及定制零击退伤害类型 [BlastDamageTypes.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/BlastDamageTypes.java)。

### 5.5 生存制造闭环、实景 3D 交互与发版收口（✅ 已完成）
- **双专属 3D 制造台与全量配方体系（405 项）**：
  - [ArmorWorkbenchBlock.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/workbench/ArmorWorkbenchBlock.java)（2×1 双格护具装配台）与 [OrdnanceWorkbenchBlock.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/workbench/OrdnanceWorkbenchBlock.java)（1×1 军械爆破工作台）已落地 256×256 写实建模、405 项 `tacz_bnb:workbench_crafting` 数据驱动配方、结构宝箱分层战利品注入（`TacticalLootModifier`）及分级铁砧维修；
  - 实景工作台支持 `520ms` 运镜聚焦、真实桌面 3D 预览、右侧微倾全息面板、`400ms` 顶心折线动态引出与紧凑属性卡（`WorkbenchCalloutOverlay` + `Shift` 完整属性），并全量统一 [HelmetScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/HelmetScreen.java) / [PlateCarrierScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/PlateCarrierScreen.java) / [ChestRigScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/ChestRigScreen.java) 的 `220ms` 3D 折线引出动效。
- **可选 JEI 集成、联机安全与配置终端完善**：
  - 新增可选 [BastionJeiPlugin.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/compat/jei/BastionJeiPlugin.java) 与 [WorkbenchJeiCategory.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/compat/jei/WorkbenchJeiCategory.java)（`compileOnly` API + `mods.toml` 可选客户端依赖），支持双工作台分类查询与全息右侧面板区域避让；
  - 痛感联动测试假人移除生存获取配方并落地五层自绑锁定（仅创造管理员可绑定他人）；修复 `BastionNetwork` / `BlastNetwork` / `LinkedBallisticDummyItem` 的专服客户端类加载隔离，并将 [BastionConfigScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/BastionConfigScreen.java) 第 4 页签拓展至 4 项公共规则 + 3 项本地体验设置。

---

## 6. 长期版本规划（`0.2.0+` 储备方向，暂不挤入 `0.1.0`）

`0.1.0` 版本优先聚焦现有护甲、光电、投掷物与二期爆破系统的稳定性、手感与文本洁净度；以下 4 个大方向已纳入长期规划池，后续按版本节奏逐步拆期推进：

1. **方向 A：战术医疗与战地创伤 / 解毒系统**
   - 美/俄/中三系止血带、压缩绷带、IFAK / AI-2 / 急救包、肾上腺素/止痛针及**阿托品抗毒自动注射器**（专门承接无色毒气肺部残留，提供战地解毒闭环）；
   - Blockbench 精建医疗物件与第一人称扎针、缠绷带、拧止血带动画；可配置的创伤档位（流血/震荡开关，兼顾拟真与休闲体验）。
2. **方向 B：CQB 攻防装备与阵地工事**
   - 美/俄/中轻重防弹防爆盾牌（观察窗弹痕与玻璃裂纹，支持单手副武器或掩护推进）；
   - 可部署战术工事：沙袋掩体、刀片铁丝网（阻滞挂伤，可被排爆钳剪断或 C4 爆破）、加固防爆门/门楔，以及反载具/反装甲重型地雷（AT Mine）。
3. **方向 C：战术背负与单兵侦察 / 防化外设**
   - 美/俄/中三系 3D 战术背包、突击包与无线电背囊（独立 Curios 背部槽，自动贴合现有携板背心防穿模）；
   - 单兵特种外设：手持式化学侦检报警器（专克无色无味毒气）、激光测距望远镜、微型战术侦察球/无人机。
4. **方向 D：生存模式扩展与联机压测**
   - （✅ `0.1.0` 已落地双工作台 405 项配方、宝箱掉落池、JEI 可选兼容及设置界面第 4 页签高频参数）；
   - 后续按需扩展工兵爆破箱（[OrdnanceCrateBlockEntity.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/OrdnanceCrateBlockEntity.java) 兼容阵地装药与工具）、补全二期细分配置并完成多人联机压测。

---

## 7. 架构治理与代码重构规划（档位 C，排入 `0.1.x` / `0.2.0` 迭代）

本轮审计中 `Batch A`（P0 阻断项）与 `Batch B`（B1–B16 稳定/安全/性能项）已全部落地；以下 6 项涉及跨模块拆分、数据驱动重组与测试基础设施的重构任务划入**档位 C**，按后续版本节奏逐步推进：

1. **网络层按业务域拆包**
   - 将 [BastionNetwork.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/network/BastionNetwork.java) 与 [BlastNetwork.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/BlastNetwork.java) 内部庞大嵌套包类按域（护甲改装、光电与外设、人偶链接、爆破与绊线、状态同步）拆分为独立包文件，共用编解码与服务端校验工具，保持双端协议包 ID 与边界严格隔离。
2. **超大单体类职责拆解**
   - 拆分 [BlastClientEffects.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/blast/BlastClientEffects.java)（雾效/致盲残影、毒气畸变 FBO、声景实例管理与粒子计时器）、[GrenadeAnimController.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/blast/GrenadeAnimController.java)（本地状态机、第一人称骨骼绑定、第三人称远端姿态同步）、[TacticalGeoItemRenderer.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/renderer/TacticalGeoItemRenderer.java)（静态规格表外置至注册表/数据表）与 [ModItems.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/registry/ModItems.java)（按护甲/头盔模块/爆破物分组登记）。
3. **数据驱动模型与半透明渲染元数据收敛**
   - 将散落在 [TacticalGeoItemRenderer.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/renderer/TacticalGeoItemRenderer.java)、[TacticalArmorRenderHelper.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/renderer/TacticalArmorRenderHelper.java) 与 [BallisticDummyRenderer.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/renderer/BallisticDummyRenderer.java) 中的 `translucent` 模型白名单、视角变换与挂点偏置收敛为统一只读规格表。
4. **客户端生命周期、缓存与纹理过滤统一注册中心**
   - 建立统一 `ClientStateRegistry`，将各渲染器/处理器中的缓存清理（`clearCache`）、纹理过滤复位（`resetFilterFlags`）与 `LoggingOut` / `LevelEvent.Unload` / `ResourceManagerReload` 回调收口到单一生命周期调度点，消除遗漏风险。
5. **配置界面声明式重构与专服配置同步**
   - 将 [BastionConfigScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/BastionConfigScreen.java) 重构为绑定 `ForgeConfigSpec.ConfigValue` 的声明式条目表（支持滚动分页与搜索），并为多人联机补充只读服务端公共配置同步展示，彻底消除手写 30 字段镜像与遗漏。
6. **自动化 GameTest / 单元测试与 CI 资产校验门禁**
   - 基于 Forge GameTest 与 JUnit 补齐护甲插板/头盔断电、爆破锥面/绊线跨区块/军械箱容量边界自动化测试，并将资产/本地化审计脚本与专服客户端类泄露扫描接入标准构建/CI 检查流程。
