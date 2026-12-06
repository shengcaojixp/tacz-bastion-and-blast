# TACZ Bastion & Blast (`tacz_bnb`) 开发日志

> 记录重要功能迭代、模型批次、渲染管线修复与 UI 交互升级。

---

## [2026-12-06] 防弹衣与胸挂电影式手持检视、副手 3D 塞板仪式动画与全微抽屉流

1. **第一人称单手托举护具检视与偏仪式感副手 3D 插板动画（[ArmorInspectController.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/ArmorInspectController.java) / [ClientForgeEvents.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/ClientForgeEvents.java)）**：
   - 将低头单手托举、自由 360° 旋转、滚轮微距与背面锚点 `420ms` 腕翻亮面翻转拓展至全部防弹衣与战术弹挂，并支持前置/背板/护肩/护裆/魔术贴/弹匣袋/突击背包/臀包实景投影锚点。
   - 装拆防弹衣前/后插板时触发 `850ms` 塞入 / `720ms` 抽出仪式动画：另一只真实皮肤手臂持对应型号 3D `BallisticPlateItem` 模型对准插板袋口推入或抽出，配合四段式实录音效与插板鼓包（`front_plate_bulge` / `back_plate_bulge`）及魔术贴章的同步顶起/平复，最后完成重心拍实锁定（支持快速连点无缝打断）。
2. **全微抽屉流改件与袋位一键存取（[ArmorInspectOverlay.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/ArmorInspectOverlay.java) / [PlateCarrierScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/PlateCarrierScreen.java) / [ChestRigScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/ChestRigScreen.java) / [BastionJeiPlugin.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/compat/jei/BastionJeiPlugin.java)）**：
   - 实景模式全程零固定背包大面板（并自动屏蔽 JEI 侧边栏）：装备挂点与弹匣袋/副包/突击背包/臀包统一采用折线侧边锁定微抽屉，内置已装格位点击直取与按投掷物/弹药优先级排序的一键装入列表，点击即驱动 3D 鼓包与重量反馈；右上角支持 `[穿上]` 贴胸穿戴动画与 `[经典]`/`[实景]` 一键互切。
3. **服务端一键袋位存取、快捷直穿与配置接入（[ArmorSlotHelper.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/util/ArmorSlotHelper.java) / [BastionNetwork.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/network/BastionNetwork.java) / [RefitPacketHandlers.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/network/RefitPacketHandlers.java) / [PlateCarrierItem.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/item/PlateCarrierItem.java) / [ChestRigItem.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/item/ChestRigItem.java) / [BastionConfig.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/BastionConfig.java) / [BastionConfigScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/BastionConfigScreen.java)）**：
   - 新增 `C2SEquipHeldArmorPacket` 与 `C2SQuickTransferPouchPacket`，支持袋位自动合并/填装与魔术贴章换装、无插板背心及全系胸挂手持 `Shift+右键` 直穿，并在配置终端第 4 页签新增 `IMMERSIVE_ARMOR_INSPECT` 客户端开关与双语本地化。

---

## [2026-12-06] 电影式第一人称单手托举头盔检视与“腕翻亮面”折线改件交互

1. **两段式电影低头运镜与单手真实皮肤托举（[HelmetInspectController.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/HelmetInspectController.java) / [ClientForgeEvents.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/ClientForgeEvents.java)）**：
   - 手持模块化头盔右键后先 `320ms` 平滑低头压视并收紧视野（F5 自动无缝切入第一人称、退镜自动还原），随后单只玩家手臂将全配件实时 3D 头盔托举至视野中央，支持左键 360° 自由翻看、滚轮推拉微距、装拆配件受力回弹与受击自动退出兜底。
2. **点哪折线出哪的零大面板改件 + 背面锚点“腕翻亮面”动效（[HelmetInspectOverlay.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/HelmetInspectOverlay.java) / [HelmetScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/HelmetScreen.java)）**：
   - 实时投影头盔 8 个装配锚点并区分正/反面遮挡：未选中时保持零面板纯净视界；点击正面锚点直接以 `240ms` 渐进 `0.5px` 激光折线展开微型适配配件抽屉；点击背面低透明虚环锚点触发 `420ms` 腕翻弧线旋转动画，待目标面转向正前方瞬间触发折线并展开小面板（亦可在右上角一键切换 `[经典]` 完整背包拖拽面板，并在 [BastionJeiPlugin.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/compat/jei/BastionJeiPlugin.java) 屏蔽实景期 JEI 列表遮挡）。
3. **快捷直戴与设置项接入（[ArmorSlotHelper.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/util/ArmorSlotHelper.java) / [TacticalHelmetItem.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/item/TacticalHelmetItem.java) / [BastionNetwork.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/network/BastionNetwork.java) / [BastionConfig.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/BastionConfig.java) / [BastionConfigScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/BastionConfigScreen.java)）**：
   - 实景检视右上角新增 `[戴上]` 按钮（`C2SEquipHeldHelmetPacket`，附带向上叩戴退镜动画），并新增手持 `Shift + 右键` 直接穿戴/替换头盔；于 [BastionConfigScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/BastionConfigScreen.java) 第 4 页签补充 `IMMERSIVE_HELMET_INSPECT` 开关与双语本地化词条。

---

## [2026-12-05] `0.1.0` 发版收口 · 3D 折线动态引出、联动人偶生存限权、可选 JEI 兼容与专服隔离

1. **实景工作台 3D 折线动态引出与紧凑属性卡（[WorkbenchCalloutOverlay.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/WorkbenchCalloutOverlay.java) / [TacticalWorkbenchBlockEntityRenderer.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/renderer/TacticalWorkbenchBlockEntityRenderer.java) / [TacticalGeoItemRenderer.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/renderer/TacticalGeoItemRenderer.java)）**：
   - 将桌面预览模型的顶心世界坐标每帧反投影至屏幕空间，采用微八角瞄准原点、环形脉冲波纹与 `400ms` 三段式 `0.5px` 激光折线 + 左上角天区暗蓝玻璃属性卡平滑展开动画（悬停配方联动切换 `预览` 状态，经典模式保持原样）；
   - 按 `方案 A` 紧凑遥测收窄卡片占地（`0.85x` 缩放 + `0.34×screenH` 限高），为头盔、防弹衣、胸挂提取 2~3 行核心指标与 Curios/原版重复属性去重，支持按住 `Shift` 展开完整属性，并以无背景紫框的轻量微标替代实景模式原生 Tooltip。
2. **全 3D 改装界面 `220ms` 折线引出动效统一（[TacticalUiNodes.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/TacticalUiNodes.java) / [HelmetScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/HelmetScreen.java) / [PlateCarrierScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/PlateCarrierScreen.java) / [ChestRigScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/ChestRigScreen.java)）**：
   - 将 3D 菱形节点的斜向二段激光折线与 `tactical_ui` 高清标签框升级为选中触发 `220ms` 渐进引出动画（`triggerSelectAnim`）并补齐上下边界自动翻转；同步为 `ChestRigScreen` 接入 3D 投射菱形节点（弹匣包/副包臀包/魔术贴位）、平滑视角聚焦与右侧槽位组高亮框。
3. **痛感联动测试假人生存移除与五层自绑锁定（[LinkedDummyConfig.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/entity/LinkedDummyConfig.java) / [LinkedBallisticDummyItem.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/item/LinkedBallisticDummyItem.java) / [BallisticDummyEntity.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/entity/BallisticDummyEntity.java) / [LinkedDummyConfigScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/LinkedDummyConfigScreen.java)）**：
   - 移除 `linked_ballistic_dummy` 的工作台合成配方（仅保留创造栏测试用途，全量数据驱动配方收口为 **405** 项：护具台 323 + 军械台 82）；
   - 通过放置洗脱 NBT、网络包写盘拦截、实体 `tick()`/痛感转发/回收降级与面板按钮禁用，确保非创造管理员在任何情况下仅能绑定自身，彻底杜绝生存恶意绑人。
4. **可选 JEI 配方兼容与工作台避让（[BastionJeiPlugin.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/compat/jei/BastionJeiPlugin.java) / [WorkbenchJeiCategory.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/compat/jei/WorkbenchJeiCategory.java)）**：
   - 接入 `compileOnly` JEI API 与 `mods.toml` 可选客户端依赖（未安装 JEI 时零强依赖），注册 `armor_workbench` 与 `ordnance_workbench` 两大战术卡片分类展示全部 405 项配方、材料计数、阵营与 T1~T4 分级，并在实景模式下自动排除右侧全息面板区域防遮挡、经典模式下提供标题栏点击直达配方查询。
5. **专服客户端类隔离修复与配置终端第 4 页签补全（[BastionClientPacketHandlers.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/BastionClientPacketHandlers.java) / [BastionNetwork.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/network/BastionNetwork.java) / [BlastNetwork.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/BlastNetwork.java) / [BastionConfigScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/BastionConfigScreen.java)）**：
   - 修复 `S2CWorkbenchPreviewPacket`、`S2CWorkbenchFeedbackPacket`、`S2COrdnanceCrateFeedbackPacket` 与 `LinkedBallisticDummyItem` 在公共类中直接引用 `Minecraft`/客户端界面的专服加载隐患，统一收敛至 `BastionClientPacketHandlers`；
   - 扩充设置终端第 4 页签 `[04] 生存与交互`，接入地形破坏开关、补给箱单格上限、沉浸工作台、重型面罩拟真视窗与耳鸣音量 5 项高频配置（保持联机公共项锁定而本地项随时可调）。

---

## [2026-12-05] 实景沉浸式工作台交互、右侧微倾全息面板与联机桌面实时预览
- **方案 A 台面占位骨骼拆分（Blockbench Bedrock）**：
  - 将 `armor_workbench`（`preview_placeholder` 14 方块：中心插板/夹具 + 左侧头盔架组，并下移闲置头盔与暗化枪灰支柱消除悬空感）与 `ordnance_workbench`（`preview_placeholder` 5 方块 + `preview_clamp` 3 方块，压暗钢夹具色调）拆分为独立占位骨骼；打开工作台时一并隐藏中心占位、头盔架与夹具，将选中 3D 实物按真实包围盒自动放缩并精确居中摆上防静电台垫（修复 +X 符号定位），退出后立即恢复默认摆件。
- **电影级弧线运镜、视野压缩与待机呼吸感（[WorkbenchCameraController.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/WorkbenchCameraController.java) / [WorkbenchCameraMixin.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/mixin/WorkbenchCameraMixin.java)）**：
  - 右键制造台走 `520ms` 二次贝塞尔弧线平滑入镜与轻压弯，压低英雄俯视角并同步压缩视野（FOV `-12°~-16°`）；驻留期间叠加双频呼吸起伏、手持微漂移与鼠标光标微跟随，切选与制造触发瞬态微震，支持滚轮特写、防穿墙裁剪与受击自动退出；右上角提供 `[经典]`/`[实景]` 一键切换开关（`BastionConfig.IMMERSIVE_WORKBENCH_CAMERA`）。
- **右侧透视微倾全息面板与深度分层修复（[HologramPanelTransform.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/HologramPanelTransform.java) / [TacticalWorkbenchScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/TacticalWorkbenchScreen.java)）**：
  - 修复切换透视矩阵前深度缓冲残留导致全息面板被遮挡消失的问题，收紧近/远裁剪面（`450~1800`）并对玻璃底板、交互边框、文字与立体物品按 Z 轴严密分层；采用局部透视 Y 轴 `8.5°` 微偏角 + 3×3 单应逆矩阵保证斜面板精准点击。
- **多人联机台面同步（[TacticalWorkbenchBlockEntity.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/workbench/TacticalWorkbenchBlockEntity.java) / [BastionNetwork.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/network/BastionNetwork.java)）**：
  - 新增 `C2SWorkbenchPreviewPacket` 与 `S2CWorkbenchPreviewPacket`，由服务端校验配方并向周围区块广播瞬态桌面 3D 预览状态与打造震动脉冲，并在关闭容器时清理归属玩家的占位预览。

## [2026-12-05] 工作台字体基线对齐、方案 A+C 图标分栏与 256×256 工业模型重做
- **UI 字体基线与矩形居中修复（[tactical_ui.json](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/resources/assets/tacz_bnb/font/tactical_ui.json) / [TacticalWorkbenchScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/TacticalWorkbenchScreen.java)）**：
  - 将 `tacz_bnb:tactical_ui` 校准为 `size: 10.0`、`shift: [0.0, 1.15]`、`oversample: 6.0`，对齐英文字符与 `minecraft:uniform` 中文基线并消除字符「顶头」现象；
  - 将工作台搜索框切换为无边框 `EditBox` 配合 `116×14` 自定义框体垂直居中渲染，并将次栏筛选按钮统一为 `14px` 偶数高度以消除奇数高度造成的上下偏移。
- **方案 A+C 7 分栏图标标签重构（[WorkbenchStation.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/workbench/WorkbenchStation.java)）**：
  - 顶栏分类升级为 `10×10` 实物微缩图标 + 简洁双字标签，取消所有斜杠分类名，将爆破工作台原「闪光/烟雾」拆分为「震撼（`flash`）」与「烟雾（`smoke`）」独立分栏，双工作台保持对称 **7** 栏；同步重新生成全部 **406** 项工作台配方并校验中英语言键对齐。
- **双工作台 256×256 写实工业风模型重制（Blockbench Bedrock）**：
  - 在 Blockbench 中重制 `armor_workbench`（**101** 个方块、`256×256` 油润胡桃木与防静电台面、铸铁水平垫脚落位 `y=0.0`、磨砂炮铜钢架、军绿抽屉柜与冲孔背板）与 `ordnance_workbench`（**69** 个方块、`256×256` 军绿双门防爆柜与对齐铰链/内嵌锁扣、倾斜数显 `0.42` 测试仪、M67 夹具、5 枚铜雷管、M112 C4 与防爆百叶背板），消除玩具质感与浮空间隙。

## [2026-12-05] 创造栏分栏重组、工作台 T1~T4 修复、字体与文本润色
- **新增独立创造标签栏「TACZ：壁垒与爆破」**：归拢 `armor_workbench`、`ordnance_workbench`、`ballistic_dummy`、`linked_ballistic_dummy`、`ordnance_crate_iron`、`ordnance_crate_diamond` 共 6 个工作台/测试人偶/手雷补给箱，并从护具、投掷物与爆破标签页移出（同步消除爆破工作台重复入口）。
- **配方分级与阵营全面校对**：修复 `HelmetModuleSpec` / `ChestRigSpec` / `ModularArmorPieceItem` 正则与枚举映射问题，重新生成全部 406 项配方——113 项头盔配件、30 项弹挂与 26 项 T4 重甲护肩/护裆按真实 T1~T4 归档与配料，修正 16 项阵营错分，6 款魔术贴章全部改为按贴图配色消耗纯对应颜色羊毛。
- **方案 A 统一分级与铁砧修料修正**：4 款独立防毒面具 `getGearTier()` 统一归入 `TIER_2`；45 块防弹插板 Tooltip 拆分 `[T1]~[T4]` 装备档位与 `防弹等级：Lv.1~Lv.5`，T1 软质芳纶插板铁砧修料由铁锭修正为皮革；`ModularArmorPieceItem` 补充 `[T2]/[T4]` 分级标识与联动。
- **工作台与战利品箱专项修复**：
  - `TacticalWorkbenchMenu` 挂载 36 个不可交互/不可渲染的隐藏背包同步槽位，彻底修复制作后主背包 9~35 格材料数在客户端丢失不刷新的问题；`TacticalWorkbenchRecipe` 增加跨条目模拟预扣校验。
  - `TacticalWorkbenchScreen` 修正初始正面 3/4 3D 预览角（`-28°/14°`）、修复 2D 贴章预览光照、优化批量按钮（`<2` 批禁用并直接展示总产出）、支持库存变化与 `/reload` 实时刷新；启用 `tacz_bnb:tactical_ui` 高分辨率字体并精简工作台与掉落配置文案。
  - `ArmorWorkbenchBlock` 修复爆炸仅波及 `AUX` 副格时的物品掉落与背板选区高度；`TacticalLootModifier` 使用不可变快照确保线程安全、正式启用 `pool_mode` 权重差异并将 T4 重甲组件纳入 Endgame 奖池。

## [2026-12-05] 生存获取体系（双专属 3D 工作台 + 406 项配方 + 结构战利品注入 + 铁砧维修）
- **两台 Blockbench 独立 3D 制造台**：
  - `tacz_bnb:armor_workbench`（**2×1 双格战术护具装配台**，Blockbench `128×128` Bedrock 建模）：双工位胡桃木/防静电胶垫台面、台钳、头盔组装架、NIJ IV 陶瓷插板夹具、凯夫拉布卷与三层军绿工具抽屉柜、带穿孔挂板+蓝图+LED 灯架，`MAIN`/`AUX` 联动安置/同步破坏/唯一掉落。
  - `tacz_bnb:ordnance_workbench`（**1×1 单格军械爆破工作台**，Blockbench `128×128` Bedrock 建模）：ESD 静电接地板面、黄黑警示踢脚板、双门军绿防爆器材柜、倾斜数显爆破电桥测试仪、雷管压接钳、铜雷管盘、手雷夹具、橙色起爆线盘与顶部防爆警示灯。
- **全模组数据驱动配方体系（`tacz_bnb:workbench_crafting`）**：
  - 新增原版工作台前期直造配方（`armor_workbench.json`、`ordnance_workbench.json`）；工作台界面 `TacticalWorkbenchScreen` 支持实时搜索、分类标签、美/俄/中阵营筛选、T1~T4 分级、仅看可造、3D 鼠标旋转预览、缺料高亮及单批/批量（×4）制造。
  - 生成全模组 **406 项**数据驱动工作台配方（护具台 324 项 + 爆破台 82 项），纯原版+TACZ 爽快曲线且严格以 **下界合金碎片 + 紫水晶碎片 + 末影之眼** 封顶。
- **跑图结构宝箱战利品注入 & 铁砧维修**：
  - 新增 `TacticalLootModifier` / `ModLootModifiers`（零冲突 Forge `GlobalLootModifier`），在村庄、掠夺者前哨站、神殿、要塞、林地府邸、下界堡垒/猪灵宝库、远古城市与末地城分层投放 T1~T4 装备与成组投掷物，可在设置界面第 4 标签页「生存战利品」开关并调节全局掉率倍率。
  - 为 `TacticalHelmetItem`、`PlateCarrierItem`、`BallisticPlateItem` 与 `DefusePliersItem` 补充按 T1~T4 分级的皮革/铁锭/钻石铁砧维修（无需下界合金），并通过 `SurvivalAnvilHandler` 同步修复前后软衬磨损 NBT。

## [2026-12-04] 隔墙爆炸声偶发断崖衰减与随机丢失专项修复
- **隔墙遮挡射线重做**（`BlastClientEffects#computeBlastOcclusion`）：探针抬升 `+0.25Y` 并扩展为 5 条对称射线逐格统计穿透实体方块数（按 1~4+ 格映射至 `0.38 ~ 1.00`，擦边降权至 `0.30`），修复斜穿单层墙或贴边漏射导致的遮挡系数阶跃跳变；综合 `masterGain` 隔墙衰减收敛至 `1 - 0.35 * occlusion` 并同步低通距离偏移。
- **耳鸣与远距声波时序同步**（`BlastClientEffects`）：新增 `DELAYED_TINNITUS` 队列使耳鸣随声速延迟（`bodyDelayTicks`）且受隔墙缩放同步触发，消除大爆炸先自发触发强耳鸣把自己主体爆炸声压哑的BUG；新增 `getBlastTinnitusMuffleFactor()`（下限 `0.62F`），防止后续爆炸在耳鸣期被非爆炸通道的 `0.14F` 深度闷声吞没。
- **14 个衍生音频层按 A 计权响度（dBA）重制**（`blast_*_mid/far` & `blast_tail_*`）：按 IEC 61672 A 计权曲线对齐各变体人耳响度，收紧远距图层次低频高通并在限幅中保留瞬态声峰，将同池随机变体感知响度差收窄至 `±0.1 dB`，消除 `Far` 图层 `-10 ~ -14 dBA` 响度断崖。
- **主动降噪耳机压限 NPE 修复**（`ComTacAudioHandler`）：移除 `PlaySoundEvent` 中在 `SoundInstance.resolve()` 之前提前调用 `original.getVolume()` 的危险读取，改为通过 `AdjustedSoundInstance.withSoftKnee(...)` 将 `tacz_bnb:blast_*` 软膝盖压限延后至 `getVolume()` 阶段懒求值，并全量接入 `blastTinnitusMuffle`。

## [2026-12-04] HUD 进度条自适应、TACTICAL 真火回归与工兵铲第三人称握姿修正

### 更新内容
1. **HUD 进度条与起爆器提示条宽度自适应（[ExplosiveClientOverlay.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/blast/ExplosiveClientOverlay.java)）**：
   - `renderActionProgressBar` 改为按实际拼接文本宽度动态撑开背景框与进度条（`Math.max(148, textW + 10)`），彻底消除挖土掩埋/起土/排爆长物品名溢出矩形底框问题；同步为 `renderDetonatorChip` 增加最小宽度自适应保护。
2. **恢复 `TACTICAL` 模式原版真火并升级 `NONE` 回退火焰渲染（[IncendiaryPoolEntity.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/IncendiaryPoolEntity.java) / [IncendiaryPoolRenderer.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/blast/IncendiaryPoolRenderer.java)）**：
   - 回退审计阶段将 `TACTICAL` 误关为虚拟火的限制，`TACTICAL` 与 `FULL` 模式重新铺设并维持原版 `Blocks.FIRE` 真火（仅 `FULL` 模式主动向邻格可燃物蔓延，腐蚀池与 `NONE` 模式仍零方块改动）；
   - 将 `NONE` 模式回退虚拟火焰切换为原版 32 帧 `minecraft:textures/block/fire_0.png` / `fire_1.png` + `RENDERTYPE_ENTITY_CUTOUT_NO_CULL_SHADER` 四面斜倾火焰，彻底消除白底贴片纸片感。
3. **工兵铲第三人称握持姿态对齐原版（[TacticalGeoItemRenderer.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/renderer/TacticalGeoItemRenderer.java)）**：
   - 修正 `XP(66°)` 反向竖直朝天问题，调整为对齐原版 `handheld.json` 握持方向的 `XP(-10°)`、握点偏移 `0.32F` 与 `thirdPersonScale = 0.94f`，铲头稳妥前伸、铲面侧立。

---

## [2026-12-04] 爆炸声场远近距离过渡重构（Near / Mid / Far / Tail 三层等功率混合）

### 更新内容
1. **14 组同源空气吸收派生音效层（[BlastSounds.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/BlastSounds.java) / [sounds.json](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/resources/assets/tacz_bnb/sounds.json) / [SOUNDS_CREDITS.md](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/SOUNDS_CREDITS.md)）**：
   - 基于既有 CC0 实录母带派生 `blast_frag_mid/far`（各 3 变体）、`blast_c4_mid/far`（各 2 变体）、`blast_thermobaric_mid/far` 与无瞬态冲击头的户外低频滚雷尾音 `blast_tail_light` / `blast_tail_heavy`（2 变体），统一瞬态峰值对齐并保持原有 `blast_explode_distant` 等注册向后兼容。
2. **统一音速延迟队列、三层等功率交叉与连续多射线遮挡（[BlastClientEffects.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/blast/BlastClientEffects.java)）**：
   - 将原 `DELAYED_BOOMS` 升级为 `DELAYED_BLAST_SOUNDS`，同一爆炸的 `Near / Mid / Far` 主体层共享统一音速延迟与随机音高同步触发，彻底消除过渡带“双响”与 `58m` 音量倒挂；
   - 引入当量缩放 `yieldScale`、三层等功率 $\cos/\sin$ 交叉、三射线墙体厚度遮挡与户外开阔度 `computeOutdoorOpenness` 尾音缩放，并将声源方向锚点缩至 `1m` 内且保持音量 `<= 1.0F` 以规避 OpenAL 距离衰减斜率折点。
3. **主动降噪耳机 SPL 阈值动态压限（[ComTacAudioHandler.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/ComTacAudioHandler.java)）**：
   - 保留重盔被动闷声，同时将开启主动降噪耳机的爆炸压缩改为 `0.36F` 软拐点阈值动态压限（非本模组爆破声以 `32m` 为界），保留远距离爆破方位与细节清晰度。

---

## [2026-12-04] 模组 ID 正式迁移（`tacz_bastion` → `tacz_bnb`）

### 更新内容
1. **模组命名空间与构件 ID 迁移（`0.1.0` 发版前统一）**：
   - 将 `mod_id` 与构建产物名称由 `tacz_bastion` 迁移为 `tacz_bnb`（输出 JAR：[tacz_bnb-0.1.0.jar](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/build/libs/tacz_bnb-0.1.0.jar)），模组显示名保持 `TACZ: Bastion & Blast` 不变，Java 包结构 `com.taczbastion.*` 保持不变；
   - 同步迁移 `assets/tacz_bnb`、`data/tacz_bnb`、Mixin 配置 [tacz_bnb.mixins.json](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/resources/tacz_bnb.mixins.json)、全量物品/方块/实体/伤害类型/声音/着色器/语言键命名空间，以及开发规则与交接文档。

---

## [2026-12-03] 全库深度代码审计与稳定性/安全/性能系统性修复（Batch A + Batch B）

### 更新内容
1. **Batch A（P0 安全校验、专服隔离、状态一致性与离屏资源生命周期）**：
   - 修复多项多人服务端安全与状态漏洞：绊线耐久消耗与跨维/超距撤回校验（[TripwireKitItem.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/TripwireKitItem.java) / [TripwireEntity.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/TripwireEntity.java)）、拆弹工具持续校验与进度清理（[DefuseServerManager.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/DefuseServerManager.java)）、军械箱仅手雷写入校验（[OrdnanceCrateBlockEntity.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/OrdnanceCrateBlockEntity.java)）、手雷温雷离线清理（[GrenadeServerState.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/GrenadeServerState.java)）、`BastionNetwork` 专服安全隔离（拆出 [BastionClientPacketHandlers.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/BastionClientPacketHandlers.java)）、人偶绑定安全/维度校核与防作弊掩码同步（[BallisticDummyEntity.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/entity/BallisticDummyEntity.java)）、手持容器同步索引校验（[BaseHeldItemMenu.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/menu/BaseHeldItemMenu.java) / [PlateCarrierMenu.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/menu/PlateCarrierMenu.java) / [HelmetMenu.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/menu/HelmetMenu.java) / [ArmorSlotHelper.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/util/ArmorSlotHelper.java)）；
   - 修复人偶与客户端离屏 FBO 资源泄漏及皮肤掩码/可见性切换残留（[PlayerSkinMaskCache.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/renderer/PlayerSkinMaskCache.java) / [PlayerOverlayVisibilityHandler.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/PlayerOverlayVisibilityHandler.java) / [EnvgThermalRenderer.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/EnvgThermalRenderer.java) / [NvgPhosphorRenderer.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/NvgPhosphorRenderer.java) / [TaskLightSpotlightRenderer.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/TaskLightSpotlightRenderer.java)），并恢复头盔模块物理翻折音频状态机。
2. **Batch B · 服务端深化修复（B1–B9）**：
   - 修复战术灯临时方块在未加载区块、死亡、维度卸载及停服时的泄漏并补全权限校验（[TaskLightBlockManager.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/util/TaskLightBlockManager.java)）；
   - 补全 [LinkedDummyTracker.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/entity/LinkedDummyTracker.java)、[BallisticDummyEntity.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/entity/BallisticDummyEntity.java) 的停服/登出/重载清理与 32 位袋位打包修正；
   - 修复头盔断电与配重电源逻辑、防弹背心/头盔模块能力与菜单对称校验、破片重入底线伤害、爆破朝向与方块破坏保护（[HelmetStorage.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/item/HelmetStorage.java) / [BlastDamageHandler.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/combat/BlastDamageHandler.java) / [BlastDetonationEngine.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/BlastDetonationEngine.java)）；
   - 重构烟雾灭火为 `LevelChunkSection` 快速扫描（[TacticalFireBlock.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/TacticalFireBlock.java) / [TacticalSmokeCloudEntity.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/TacticalSmokeCloudEntity.java)），校准 [BlastDamageTypes.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/BlastDamageTypes.java) 击退过滤与 [IncendiaryPoolEntity.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/IncendiaryPoolEntity.java) 波次持久化。
3. **Batch B · 客户端渲染、输入、配置与缓存优化（B10–B16）**：
   - 加固第一人称手雷/起爆器/工兵铲动画取消与防递归（[GrenadeAnimController.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/blast/GrenadeAnimController.java) / [DetonatorAnimController.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/blast/DetonatorAnimController.java) / [EntrenchAnimController.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/blast/EntrenchAnimController.java)）；
   - 为全屏后处理、畸变/残影、烟雾、冲击波与轮盘渲染补齐 `try/finally` GL 状态、帧缓冲绑定、雾效模式过滤与暂停保护（[BlastClientEffects.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/blast/BlastClientEffects.java) / [SmokeCloudRenderer.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/blast/SmokeCloudRenderer.java) / [ShockwaveRenderer.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/blast/ShockwaveRenderer.java)）；
   - 完善 [BastionConfigScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/BastionConfigScreen.java) 配置加载守卫、联机服务端通用项锁定、`onClose()` 放弃修改与脏检查落盘；
   - 修复按键拦截器在聊天/GUI 吞键与卡住释放的问题（[KeyboardHandlerMixin.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/mixin/KeyboardHandlerMixin.java) / [PouchRadialKeyHandler.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/PouchRadialKeyHandler.java) / [NvgClientHandler.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/NvgClientHandler.java) / [GrenadeInputHandler.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/blast/GrenadeInputHandler.java)）；
   - 加固 3D 改装界面与轮盘状态管理（[HelmetScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/HelmetScreen.java) / [PlateCarrierScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/PlateCarrierScreen.java) / [ChestRigScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/ChestRigScreen.java) / [BaseTacticalRadialScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/BaseTacticalRadialScreen.java) / [HelmetTacticalRadialScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/HelmetTacticalRadialScreen.java) / [LinkedDummyConfigScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/LinkedDummyConfigScreen.java)）；
   - 为 [IncendiaryPoolRenderer.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/blast/IncendiaryPoolRenderer.java) 增加 10-tick 地表高度缓存、修复人偶头盔与内置面罩姿态（[ArmorModelPoseHelper.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/model/ArmorModelPoseHelper.java)）、优化视线拾取与起爆器 HUD 节流（[ExplosiveRaycastHelper.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/ExplosiveRaycastHelper.java) / [ExplosiveClientOverlay.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/blast/ExplosiveClientOverlay.java)），并统一纹理过滤一次性注册与资源重载/登出清理（[BedrockModelManager.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/model/BedrockModelManager.java)）。
4. **档位 C 架构治理路线图入档**：
   - 于 [HANDOVER.md](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/HANDOVER.md) 新增第 7 节，明确 6 项结构性重构任务。

---

## [2026-12-03] `0.1.0` 文案精简收口、毒气/爆破手感打磨与长期规划入档

### 更新内容
1. **TACZ 爆破二期收口与手感精修**：
   - 完成 21 款阵地布设爆破装药、M57/PM-4 第一人称近景握持起爆动画（[DetonatorAnimController.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/blast/DetonatorAnimController.java)）、多段拐角绊雷（[TripwireKitItem.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/TripwireKitItem.java)）、三系工兵铲（修正第三人称握持朝向，[TacticalGeoItemRenderer.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/renderer/TacticalGeoItemRenderer.java)）、3 款面罩防毒面具 + 4 款独立头戴防毒面具，以及 4 款无色/催吐/窒息/酸蚀气雾弹。
   - 毒气体系引入专属零击退化学伤害类型（[BlastDamageTypes.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/BlastDamageTypes.java)）、脱离毒区后的肺部残留损伤、视觉波动歪斜特效及牛奶/水流洗消。
2. **全模组文案去 AI 味与繁琐提示清理（`0.1.0` 收口）**：
   - 重写 [gradle.properties](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/gradle.properties) 中的模组简介并清除“敬请期待”等模板表达；
   - 精简 [GrenadeItem.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/GrenadeItem.java)、[OrdnanceItem.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/OrdnanceItem.java)、[DefusePliersItem.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/DefusePliersItem.java)、[EntrenchingShovelItem.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/EntrenchingShovelItem.java) 与 [TripwireKitItem.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/TripwireKitItem.java) 的冗余悬浮说明，移除无色毒气的“烟幕半径”误标；
   - 清理 [BastionConfigScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/BastionConfigScreen.java)、[HelmetScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/HelmetScreen.java) 与 [ChestRigScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/ChestRigScreen.java) 伪赛博英语标语与多余引导词；
   - 同步重整 [zh_cn.json](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/resources/assets/tacz_bastion/lang/zh_cn.json) 与 [en_us.json](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/resources/assets/tacz_bastion/lang/en_us.json)（1079 条双语对齐，修复 4 处 `拌线` 错字、`rig.hint` 写死 6 格、19 式配重包标注笔误、`GPNVG-18` 白磷管型描述及全部 `旗舰/顶级/顶尖融合/专为……打造` 营销用语）。
3. **长期版本规划入档**：
   - 于 [HANDOVER.md](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/HANDOVER.md) 新增第 6 节长期规划池（战术医疗/解毒、CQB 盾牌与工事、战术背包与侦检外设、生存闭环）。

---

## [2026-12-01] TACZ 爆破 · 手雷箱哑光重绘、原版开盖动画、箱内 3D 实物预览与去模板化精简

### 更新内容
1. **Bastion 军工哑光重绘与空腔可动箱盖建模（[ordnance_crate_iron.geo.json](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/resources/assets/tacz_bastion/models/bedrock/ordnance_crate_iron.geo.json) / [ordnance_crate_diamond.geo.json](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/resources/assets/tacz_bastion/models/bedrock/ordnance_crate_diamond.geo.json)）**：
   - 将铁/钻补给箱转为 Bedrock 骨骼模型（`crate_base` + `crate_lid`）：铁箱采用 `tacz_bastion` 同系军绿鼠尾草哑光（62 部件，3×6 泡沫分格）、钻石箱采用战术炭钢灰 + 低饱和拉丝钛钢锁扣（73 部件，3×9 泡沫分格 + 泄压阀），顶盖内衬波浪蛋格吸能海绵，`textures/model/ordnance_crate_*.png`（128×128）与 `textures/block/ordnance_crate_*.png`（16×16 破坏粒子采样）同步对齐。
2. **原版开合箱盖动画与开箱实物 3D 展示（[OrdnanceCrateBlockEntity.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/OrdnanceCrateBlockEntity.java) / [OrdnanceCrateBlockEntityRenderer.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/blast/OrdnanceCrateBlockEntityRenderer.java) / [ClientSetup.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/ClientSetup.java)）**：
   - 接入原版 `ChestLidController` + `ContainerOpenersCounter` + `blockEvent` 与客户端 `getUpdateTag()`/`getUpdatePacket()` 同步，开盖平滑抬起 102° 并伴随开关门锁音效；
   - 开盖时按 GUI 槽位 1:1 在泡沫分格中实时渲染对应型号手雷的完整 3D Bedrock 模型（含莫洛托夫半透明渲染）。
3. **仅限手雷校验、防刷修正与完整潜影盒携行机制（[OrdnanceCrateBlock.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/OrdnanceCrateBlock.java) / [OrdnanceCrateBlockItem.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/OrdnanceCrateBlockItem.java) / [OrdnanceCrateMenu.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/menu/OrdnanceCrateMenu.java) / [TacticalGeoItemRenderer.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/renderer/TacticalGeoItemRenderer.java)）**：
   - 新增 `OrdnanceCrateBlockEntity#isValidOrdnance`（严格仅允许 `GrenadeItem`），覆写 `canTakeItemForPickAll` 封堵双击收集漏洞；
   - 补全潜影盒规则：`canFitInsideContainerItems() -> false`、活塞推动破坏（`PushReaction.DESTROY`）、创造中键吸取保留库存、铁砧改名保留、红石比较器信号、以及 BEWLR 3D 手持/物品栏渲染。
4. **去 AI 味交互与提示精简（[OrdnanceCrateScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/OrdnanceCrateScreen.java) / [zh_cn.json](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/resources/assets/tacz_bastion/lang/zh_cn.json) / [en_us.json](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/resources/assets/tacz_bastion/lang/en_us.json)）**：
   - 物品悬浮提示仅在非空时以原版潜影盒形式列出前 5 种手雷数量；GUI 移除容量计数、底部引导条、槽位进度条与额外说明书弹窗，保留干净槽位数量、**`一键补满`** 与 **`存入背包`** 按钮（双语全库 905 词条对齐）。

---

## [2026-12-01] TACZ 爆破 · 手雷二级堆叠（6/3）、快拔上限 2 枚与可放置军用补给箱系统

### 更新内容
1. **个人背包二级手雷堆叠与动态模式（[BastionConfig.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/BastionConfig.java) / [GrenadeSpec.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/GrenadeSpec.java) / [GrenadeItem.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/GrenadeItem.java)）**：
   - 将全系 48 种投掷物划分为常规/轻型雷 **6 枚/格**（25 种）与重型/特种雷 **3 枚/格**（23 种）；
   - 新增 `GrenadeStackMode`（`HARDCORE_1` / `TACTICAL_3_6` 默认 / `RELAXED_6_12`）可在 `tacz_bastion-common.toml` 与内置配置终端实时切换。
2. **快拔格单槽上限 2 枚与补给箱防套娃（[PlateCarrierStorage.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/item/PlateCarrierStorage.java) / [ChestRigMenu.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/menu/ChestRigMenu.java) / [PlateCarrierMenu.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/menu/PlateCarrierMenu.java) / [ChestRigItem.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/item/ChestRigItem.java)）**：
   - 胸挂杂物槽与防弹衣前胸快拔格默认限制每槽最多 **2 枚**手雷（配置项 `fastPouchGrenadeLimit`，支持 `1 / 2 / 4 / 不限`），防弹衣大背包保持不降限；
   - 统一拦截 `ChestRigItem` / `PlateCarrierItem` / `OrdnanceCrateBlockItem` 嵌套塞入容器。
3. **可放置 3D 军用防爆补给箱（铁质 18 格 / 钻石 27 格）与一键补满快拔**：
   - 通过 Blockbench 5.2.2 独立建模与 `128×128` 磨砂贴图制作 [ordnance_crate_iron.json](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/resources/assets/tacz_bastion/models/block/ordnance_crate_iron.json)（39 部件，军绿 4BO 冲压防爆铁箱）与 [ordnance_crate_diamond.json](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/resources/assets/tacz_bastion/models/block/ordnance_crate_diamond.json)（54 部件，炭钢哑光 + 钛青锁扣），爆炸抗性分别达 `120F` 与 `360F`；
   - 新增 [OrdnanceCrateBlock.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/OrdnanceCrateBlock.java)、[OrdnanceCrateBlockEntity.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/OrdnanceCrateBlockEntity.java)、[OrdnanceCrateBlockItem.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/OrdnanceCrateBlockItem.java)、[OrdnanceCrateMenu.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/menu/OrdnanceCrateMenu.java) 与 [OrdnanceCrateScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/OrdnanceCrateScreen.java)，实现单格 **16 枚**大容量屯雷（铁箱 288 枚 / 钻石箱 432 枚）、潜影盒式掉落库存保留、GUI **`[一键补满快拔]`**（按胸挂杂物槽 -> 防弹衣前胸快拔 -> 快捷栏/副手顺序补弹）与 **`[存入背包雷]`** 归并入库，并补全配方、镐掘标签、`BlastNetwork` 双端包及 913 词条双语本地化。

---

## [2026-12-01] TACZ 爆破 · 四层物理冲击波、贴脸分层殉爆、CS2 破烟与三页签配置终端

### 更新内容
1. **非生物实体冲击波与分层殉爆物理（[ThrownGrenadeEntity.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/ThrownGrenadeEntity.java)）**：
   - 修复落地手雷 `settled` / `NoGravity` 双端锁死导致的“纹丝不动”问题（新增 `applyBlastImpulse`、`lerpMotion` 唤醒与渲染恢复翻滚），邻近静止或飞行中的手雷会被冲击波三维掀飞、翻滚并撞墙弹跳。
   - **贴脸分层殉爆与其余炸飞**：在无硬墙遮挡下，`<1.25m` 的高爆/进攻/温压/白磷手雷按概率触发 `2~4 tick` 短延时连锁殉爆（上限 6 层防卡顿），`<2.4m` 燃烧瓶震碎起火；烟雾/抗红外烟/催泪/铝热/闪光永不殉爆，仅被猛烈炸飞；闪光弹亦可对 `3.2m` 内小物施加轻微震动。
   - 同步以冲量掀飞/四散掉落物（**绝不销毁或扣血**）、飞行中箭矢/抛射体、船、矿车、点燃的 TNT、下落方块与经验球。
2. **玩家与生物 3D 击退、踉跄失衡与第一人称感官冲击（[BlastDamageHandler.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/combat/BlastDamageHandler.java) / [BlastClientEffects.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/blast/BlastClientEffects.java) / [ClientForgeEvents.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/ClientForgeEvents.java)）**：
   - 按破片/进攻/温压分级增强 3D 掀飞冲量，新增杀伤圈外围气浪推力 `applyOuterShockwavePush`、打断疾跑与 `1~2s` 短暂踉跄减速。
   - 新增基于爆心方位的第一人称**定向镜头掀仰/侧倾**、瞬间 **FOV 气压扩展回弹**（`getShockwaveFovModifier`）及四边中性淡灰气压瞬闪晕影。
3. **3D 激波球壳渲染与贴地扬尘扫掠（[ShockwaveRenderer.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/blast/ShockwaveRenderer.java) / `shockwave_wave.png` / [BlastClientEffects.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/blast/BlastClientEffects.java)）**：
   - 新增双管线（Oculus/Iris + 原版 `AFTER_LEVEL`）兼容的菲涅尔凝结激波球壳、温压弹燃料空气二次热浪内壳及贴地马赫杆冲刷环，配合实时材质匹配的环形地面扬尘波。
4. **CS2 风格爆炸冲击波短暂破烟（[TacticalSmokeCloudEntity.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/TacticalSmokeCloudEntity.java) / [SmokeCloudRenderer.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/blast/SmokeCloudRenderer.java)）**：
   - 新增同步豁口数据，高爆/进攻/温压/白磷爆破可在附近烟幕中快速撕开 `2.7~5.2s` 视野豁口并向外推挤云片（同步打通玩家防盲、生物索敌与催泪判定），随后平滑重新合拢。
5. **配置拓展与 3 页签战术设置界面（[BastionConfig.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/BastionConfig.java) / [BastionConfigScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/BastionConfigScreen.java)）**：
   - 新增 `shockwaveAffectsEntities`、`grenadeSympatheticDetonation`、`shockwaveDispersesSmoke` 3 项开关；配置界面升级为 **3 页签 30 项可视化调控**，同步更新中英本地化（888 词条 100% 对齐）。

---

## [2026-12-01] TACZ 爆破 · 全系投掷物/烟雾/闪光/燃烧/空爆可配置化升级

### 更新内容
1. **通用配置体系拓展（[BastionConfig.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/BastionConfig.java) `config/tacz_bastion-common.toml`）**：
   - 在完全保留既有 `allowModulesOnBrokenHelmet` 与 `blastDestructionMode` 根配置的前提下，新增 5 大分区共计 **24 项**玩家/服主可自由调节参数（内置 `SPEC.isLoaded()` 安全回退防止初始化提前读取异常）：
     - `[blast_explosive]`：爆破杀伤半径、超压与破片伤害、破片生成密度、空爆机制开关、黄金空爆增益与最大下坠落差倍率、冲击波击退与护甲损耗倍率。
     - `[blast_flashbang]`：闪光致盲范围、时长、强度（含生物眩晕）、拐角漫反射开关与实心墙震荡耳鸣穿墙距离上限。
     - `[blast_smoke]`：烟幕与催泪瓦斯半径/时长、战术烟灭普通火开关、CS 催泪瓦斯呛咳伤害倍率。
     - `[blast_incendiary]`：燃烧瓶/铝热/白磷火池半径、持续时间、燃烧伤害与熔蚀软甲耐久倍率。
     - `[blast_general]`：定时引信倒计时倍率、投掷初速倍率与爆炸耳鸣震荡倍率。
   - **全局逻辑与界面实时联动**：[GrenadeSpec.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/GrenadeSpec.java) 新增 `effective*()` 访问器，串联 [GrenadeItem.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/GrenadeItem.java) Tooltip、抛射体引信/初速、空爆与闪光结算、[BlastDamageHandler.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/combat/BlastDamageHandler.java) 磨损/击退、[TacticalSmokeCloudEntity.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/TacticalSmokeCloudEntity.java)、[IncendiaryPoolEntity.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/IncendiaryPoolEntity.java) 及 [TacticalFireBlock.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/TacticalFireBlock.java)。
2. **游戏内战术终端配置界面升级为双标签页（[BastionConfigScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/BastionConfigScreen.java)）**：
   - 新增 `[01] 护具与光学设置` 与 `[02] 爆破、烟雾与闪光平衡` 切换标签栏，支持在游戏内 `Mods -> Config` 直接调节 10 项高频爆破/烟雾/闪光/燃烧/引信倍率及空爆开关（自动识别 `.toml` 自定义浮点精度）。

---

## [2026-12-01] TACZ 爆破 · 真实空爆高杀伤物理、铝热/烟雾声景拆分与军规干脆爆裂音效精修

### 更新内容
1. **手雷空爆杀伤力学重构与半空火池坠地（[ThrownGrenadeEntity.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/ThrownGrenadeEntity.java) / [IncendiaryPoolEntity.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/IncendiaryPoolEntity.java)）**：
   - 新增离地高度测算 `findSolidGroundBelow`（自动跳过空气、树叶与薄软方块）：还原真实空爆与地爆差异——地面起爆受土壤吸收惩罚（`0.86×`），离地 **`1.5~6.5m` 黄金空爆带**获得 **`1.38×` 俯射破片增幅**、`1.15×` 破片延伸与 **`1.10×` 马赫杆超压加成**；中高空空爆对正下方锥形落区按水平距与低垂直阻力投影计算，彻底解决正上方空爆吃不到底下伤害的问题。
   - 新增多次穿透射线 `computeShrapnelRayTransmission`：破片可穿透树叶、玻璃（`0.88×`）、花草、栅栏（`0.95×`）等薄软遮挡，仅被实心墙体彻底拦截。
   - `IncendiaryPoolEntity.spawn` 新增半空坠地寻址与熔渣/火液下坠粒子轨迹：铝热、白磷与燃烧瓶在半空引爆时自动落到实心地面形成真火池，不再悬空干烧。
2. **烟雾罐、铝热燃烧弹与干脆无雷声爆炸实录音效重构（[BlastSounds.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/BlastSounds.java) / [BlastClientEffects.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/blast/BlastClientEffects.java) / [SOUNDS_CREDITS.md](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/SOUNDS_CREDITS.md)）**：
   - 新增 3 组专用声景（全系共 21 组事件 / 34 个 44.1kHz Mono Ogg Vorbis 实录文件，全部来自 CC0 / 公有领域库）：
     - **发烟罐重制**：移除 `350Hz` 高通导致的短促喷漆听感，改为浑厚中低频高压喷烟脉冲 `blast_smoke_pop`（`3.45s`）+ 无缝衔接的 `5.0s` 持续喷烟循环 `blast_smoke_loop`（`TacticalSmokeCloudEntity.getCanisterVentIntensity` 随产烟阶段渐弱收声）；`blast_smoke_burst` 改为干脆气压爆散。
     - **铝热燃烧弹独立化**：解除燃烧弹对烟雾音效的复用，为 `AN-M14` / `ZG-1` / `DSR-161` 配备专属 `blast_thermite_ignite`（M201A1 引信咔哒 -> 信号弹引燃 -> 猛烈喷灯喷射轰鸣 + 白炽熔渣噼啪炸裂）与 `5.5s` 专属持续喷燃循环 `blast_thermite_loop`。
     - **军规干脆破片爆裂 & 去雷声**：彻底移除远场长混响与雷声素材，重做 3 组极快瞬态干脆破片爆裂变体（`blast_frag_explode` 1~3，`0.86~0.91s` 带碎石破片散落尾音）、紧凑重压温压爆响与干净远距闷砰（`blast_explode_distant` 1~2），并将客户端远距延迟回响叠播门槛由 `18m` 推远至 `38m`。

---

## [2026-12-01] TACZ 爆破 · 全系 20 项实录拟音音效替换与多变体扩容

### 更新内容
- **全系 20 项音效全面替换为 CC0 1.0 / 公有领域实录拟音（[SOUNDS_CREDITS.md](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/SOUNDS_CREDITS.md)）**：
  - 全部 30 个音频文件（44100 Hz Mono Ogg Vorbis，峰值全部控制在 `-1.0 dB ~ -6.4 dB` 无削波）均基于 OpenGameArt（`CC0`）、Wikimedia Commons（`Public Domain`）与 `lavenderdotpet/CC0-Public-Domain-Sounds`（`CC0 1.0`）实录素材混缩剪辑，彻底告别电子合成音感。
  - **机械操作 & 投掷**：`nvg_flip_down`/`nvg_flip_up` 改为真实机械塑料与金属卡扣翻折锁止声；`grenade_pin_pull`/`grenade_friction_pull`/`grenade_spoon_fly`/`grenade_throw` 分别采用真实钥匙环+金属滑销、粗拉绳擦火+导火索呲响、弹簧铁片弹飞及手臂甩风。
  - **爆炸 & 燃烧 & 烟幕 & 生理反应**：破片/温压/闪光/远距爆炸采用真实室外爆震、燃料空气冲击波与高频气爆脆响；`blast_fire_loop`（`6.00s`）采用真实噼啪燃烧篝火与火焰气流做等功率无接缝循环；`blast_smoke_pop`/`blast_smoke_burst`/`blast_fire_extinguish` 采用真实高压蒸汽/气雾泄压喷射声；`blast_cough` 替换为 3 段真实人声呛咳；`blast_tinnitus_loop`（`4.00s`）采用实录低通 `<135Hz` 颅内闷压声底叠加柔和生理高频耳鸣无缝循环。
  - **多变体随机池（[sounds.json](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/resources/assets/tacz_bastion/sounds.json)）**：为 `grenade_bounce_hard`（3）、`grenade_bounce_soft`（3）、`grenade_glass_break`（2）、`blast_frag_explode`（2）、`blast_flashbang`（2）、`blast_explode_distant`（2）、`blast_cough`（3）配置多实录变体，大幅降低连续投掷重复听感。

---

## [2026-12-01] TACZ 爆破 · 全 48 款投掷物贴图统一为本模组沉稳军用哑光像素风

### 更新内容
- **全 48 款投掷物纹理重绘与风格统一**（仅重绘 `src/main/resources/assets/tacz_bastion/textures/model/grenade_*.png`，零改动 `.geo.json` 与 UV）：
  - 对照本模组头盔/防弹衣贴图标准，压制高亮反光与过饱和撞色，整体平均高饱和度（P90）从 `0.335` 降至 `0.299`（峰值从 `0.824` 降至 `0.693`）。
  - 彻底移除引信颈环菱形交叉网格噪点（改为均匀发黑发蓝哑光金属颗粒）、移除镀铬镜面扫光线与握片格子纹（改为均匀珠光哑光钢与压印浅折痕）、大幅弱化罐体斑马凹凸条纹与铸铁黑橙棋盘格，并收稳莫洛托夫瓶身反光与67式木柄波浪条纹。
  - 在 Blockbench 5.2.2 对 `US M84`、`US M34 WP`、`US Mk 2`、`CN Type 67`、`RU Molotov` 5 大类代表模型完成多品类实时渲染核验。

---

## [2026-12-01] TACZ 爆破 · 烟幕零跳变渲染与全系闪光弹 3 倍致盲半径拓展

### 更新内容
1. **彻底根治转动视角时烟幕单帧闪现变形问题（`SmokeCloudRenderer`）**：
   - 废弃依赖相机视锥的 `visibleClouds.size()` 阶梯 `overlapScale` 开关，改由 `computeWorldOverlapFactor` 在世界空间计算烟团真实球体交叠程度，视角左右/上下偏转不再影响任何云片的数量或尺寸。
   - 彻底解除每片云的层级（核心/中环/底裙/顶冠）与动态 `puffCount` 的绑定，改为基于固定索引哈希 `(i * 37 + 13) % 100` 分配层位，减片时保留云片纹丝不动、零瞬移洗牌。
   - 将多烟重叠减片与 `38m~105m` 距离 LOD（含抗红外金属微闪在 `38m~58m` 的消退）全部改为连续 `smoothstep` + 单片 `lodAlpha` 软淡出（10% 过渡带），保持 GPU Overdraw 省电优化的同时实现转头与走动全程丝滑零突变。
2. **全 9 款闪光弹致盲有效范围扩展约 3 倍与远近曲线优化（`GrenadeSpec` / `ThrownGrenadeEntity` / `BlastClientEffects`）**：
   - 9 款闪光弹/震撼弹有效半径由 `18.0~22.0m` 整体扩展至 `54.0~66.0m`（`M84=54m`、`Zarya-2/JZ-1=56m`、`M7290/Fakel=60m`、`FB-9=62m`、`Mk141=64m`、`DSB-151=65m`、`Zarya-3=66m`），声响传播提升至 `6.5f`。
   - 扩展至 10 处上空/内圈/外圈物理漫反射角点；直视与反射均升级为连续烛光衰减曲线（近距 14m 内额外增强，背身近距惩罚底限平滑过渡至远距温和致盲），密闭实心墙后震荡耳鸣封顶 18m 防止超远穿墙不适，生物眩晕覆盖直视 `0.72×` 半径、反射 `0.50×` 半径。
   - 客户端 `BlastClientEffects.handleFlashbang` 将有效触发门槛降至 `0.08F` 并对全白保持时间采用二次曲线缩放（近距维持强致盲，远距轻闪表现为短促锐利眩光与适度耳鸣）。

---

## [2026-12-01] TACZ 爆破 · 真镂空闪光弹、三层闪光弹遮挡、丝滑沉降烟幕、过绘优化与手雷威力翻倍

### 更新内容
1. **9 款闪光弹真 3D 镂空瘦长笼框重构（Blockbench 5.2.2 实时建模导出与截图核验）**：
   - 将 8 款圆柱/六棱闪光弹（`M84`、`Mk 141`、`M7290`、`Zarya-2`、`Fakel`、`JZ-1`、`DSB-151`、`FB-9`）重构为真实通透 6 柱镂空金属笼框结构（筒宽 `1.62~1.74px`、`H/W ≈ 3.30~3.47`），透过真实泄压空气窗清晰露出 `0.86~0.90px` 亮银拉丝内芯；同步微调 `ThrownGrenadeRenderer` 倒伏贴地偏移（`0.84px` / `1.02px`）。
   - 俄系 `Zarya-3` 保持真实紧凑防滚构型（橡胶钉靴外径 `2.04px`、`H=5.08px`），并升级中/上段真实镂空泄压窗与可见内芯。
2. **闪光弹三层物理遮挡与反射致盲（`ThrownGrenadeEntity`）**：
   - 将单条贴地 `VISUAL` 射线升级为抬高 `+0.45m` 的 `COLLIDER` 直视检测（含烟幕衰减）、6 点物理反弹间接视线（解决 1 格台阶/箱角/门框直接吞闪问题，含夜间 `1.18×` 环境增幅与生物 65% 眩晕）以及全密封墙后近距震荡耳鸣。
3. **烟幕 60–144 FPS 解析重力沉降、M34 白磷贴地起烟与 GPU 过绘优化（`TacticalSmokeCloudEntity` / `SmokeCloudRenderer` / `BlastClientEffects`）**：
   - 新增 `DATA_FALL_START_Y` / `DATA_TARGET_Y` / `DATA_FALL_START_TIME` 同步字段与客户端解析 $C^1$ 重力平滑轨迹 `getSmoothRenderY(partialTick)`，彻底消除 4-tick 同步 / 3-tick `lerpTo` 造成的 5Hz 一顿一顿卡顿感；底部地面被破坏时自动动态续落。
   - M34 白磷燃烧烟幕底层稳固锚定在地面火点上方（`groundY + 0.18`），上层热浮烟柱向上翻涌拉伸（`heightScale = 1.68`），不再整团离地漂浮。
   - 玩家完全身处全盲烟幕内（`isScreenFullyOccludedBySmokeVeil()` ≥ `0.945F`）时直接跳过 3D 体积云片绘制，并加入多烟叠加密度自适应削减（`78%/62%/48%`）与 `48m/85m` 两档距离 LOD，显著降低 GPU 填充率开销。
4. **全系爆炸/白磷手雷杀伤翻倍与护甲损耗平衡（`GrenadeSpec` / `BlastDamageHandler`）**：
   - 全部 19 款破片/进攻/温压/白磷手雷的超压与破片基础伤害统一翻倍（`×2.0`），同时将护甲耐久磨损基准按 `0.55×` 缩放，兼顾高致命性与防弹衣续航。

---

## [2026-12-01] TACZ 爆破 · 闪光弹瘦身、烟雾沉降/防透穿、M34 真实白磷与光影兼容升级

### 更新内容
1. **9 款闪光弹真实比例重塑（Blockbench 5.2.2 实时建模导出）**：
   - 将 8 款圆柱/六棱闪光弹（`M84`、`Mk 141`、`M7290`、`Zarya-2`、`Fakel`、`JZ-1`、`DSB-151`、`FB-9`）收瘦拉长至现实修长比例（筒宽 `1.88~2.04px`、总高 `5.44~6.04px`、`H/W ≈ 2.83~2.95`），并同步收细引信颈与贴身握片。
   - 俄系 `Zarya-3` 按现实紧凑构型（`W=2.28px, H=5.04px`）还原双半圆桶与 8 颗突出底部防滚橡胶钉靴。
2. **体积烟幕管线重构与 Oculus/Iris 光影双管线兼容（`SmokeCloudRenderer` / `TacticalSmokeCloudEntity`）**：
   - 弃用 MC 1.20.1 中不采样光照且 `alpha<0.1` 硬裁切的 `position_color_tex_lightmap`，全面升级为 `DefaultVertexFormat.NEW_ENTITY` + `RENDERTYPE_ENTITY_TRANSLUCENT_SHADER`，修复夜间全亮、远距无雾与消散硬切问题。
   - **双管线分流**：原版无光影走 `Stage.AFTER_LEVEL`（配合 `RenderSystem.getInverseViewRotationMatrix()` 恢复视图矩阵 + `FogRenderer.setupFog`），彻底根除原版白云/水体/粒子/Fabulous 合成透穿；开启 Oculus/Iris 光影包时切换至 `Stage.AFTER_PARTICLES` + `BufferSource.endBatch` 接入 `gbuffers_entities_translucent`，并在 `TaskLightSpotlightRenderer` 新增 `isOculusRenderingShadowPass()` 跳过阴影遍。
   - 移除烟幕地面扫描 18 格硬编码上限（露天直读 `MOTION_BLOCKING`，室内最深扫 192 格），服务端重力加速沉降配合客户端 `lerpTo` 平滑跟随；渲染侧引入 `7×7` 高度场缓存与 `<3` 格 Hermite 渐进披覆曲线，根除高空悬空与低空 9 格瞬移砸地；新增 `LivingChangeTargetEvent` 索敌遮断与 `SpawnGameTime` 年龄同步。
3. **M34 白磷弹真实火烟机制还原与防闪烁保护（`GrenadeSpec` / `TacticalFireBlock` / `IncendiaryPoolEntity` / `IncendiaryPoolRenderer`）**：
   - 解耦 `DATA_IS_WP` 与 `blocksThermal`（`US_M34_WP` 同步开启热成像遮蔽），白磷烟幕不再扑灭火焰，且 `TacticalFireBlock.extinguishInRadius` 主动保护活跃白磷与铝热剂高温火池，彻底消除每 10t/14t 交替闪烁。
   - 白磷烟具备 `+4.2` 格热浮力缓缓升腾；飞溅燃点持续喷射白黄火星与独立上升雪白烟柱。
   - 修复 `IncendiaryPoolRenderer` 原版 `BufferSource` 焦痕/火焰串批缺陷，升级焦痕至 `NEW_ENTITY` + `POLYGON_OFFSET_LAYERING` 并将虚火与 `NONE` 模式标记由服务端同步。
4. **全屏特效防逃课与跨模块 P0 漏洞修复（`GameRendererThermalMixin` / `BlastClientEffects` / `ThrownGrenadeEntity` / `ThrownGrenadeRenderer`）**：
   - 通过 `GameRendererThermalMixin` 注入 `GameRenderer.render` 世界后阶段，彻底堵死按 `F1` 隐藏 HUD 或去暗角模组免疫闪光/烟盲/催泪的漏洞，并在光影包失效 `RenderFog` 时降低烟内全屏遮罩起点（`0.045F`）兜底致盲。
   - 修复闪光/残影长闪接弱闪恢复断崖、客户端/服务端缓存卸载清理与手雷 `onGround` 分型号平滑倒伏。

---

## [2026-12-01] TACZ 爆破 · 全 48 款投掷物 TACZ 工业级哑光精修与最终定版

### 更新内容
1. **全 48 款高精度微体素结构定版（Blockbench 5.2.2 全量重导与 17 款多角度截图实检）**：
   - 将全系 48 款投掷物精修至 `35~57` 块（均值 `51.3`）高效 TACZ 工业精度，所有八角/六角分段层级采用 `0.016~0.018px` 极细防闪烁偏移并通过 2D SAT 重叠检验，彻底消除顶盖锯齿与 Z-Fighting。
   - 统一升级纤细真实五金件：`0.13px` 贴合弧形保险握片、击发铰耳、弯曲开口销尾端与 `0.10px` 精致圆形细钢丝拉环；八角内缩凹槽严格收于罐体轮廓内零四角凸出。
2. **沉稳哑光 TACZ 质感贴图定版（48 × 128×128 RGBA）**：
   - 彻底去除单格描边线框与杂乱噪点，统一为低饱和哑光烤漆/锻造铸铁微油锈凹槽/细腻拉丝金属引信/温润桦木纹/通透烟熏绿莫洛托夫瓶身（零标签串色）与严格居中的顶盖/气孔 UV 映射。

---

## [2026-12-01] TACZ 爆破 · 物理、杀伤、烟幕与燃烧池全面强化

### 更新内容
1. **沉重军规投掷物理与三高度暴露破片杀伤模型（`GrenadeSpec` / `ThrownGrenadeEntity`）**：
   - 大幅降低硬/软表面反弹弹性（硬面 `0.28`、发烟/燃烧罐 `0.15`、软面 `0.12`）并提高滚动阻尼与静止阈值（`0.048`），彻底消除手雷像橡胶球弹飞的问题。
   - 全面上调破片/重型破片/进攻/温压/白磷/闪光/烟幕/燃烧全系作用半径（破片 `14.5~18m`、温压 `19~20m`、烟幕 `11.5~15m`、燃烧 `5.5~8m`），并以脚/胸/头三高度地形遮蔽 LOS 暴露采样取代随机盲射射线（墙后严格吃 `0` 破片，无掩体中距稳定命中 3~10 枚破片）。
2. **修复烟雾水面/粒子透穿 Bug、重力沉降与地形披覆超大烟墙（`SmokeCloudRenderer` / `TacticalSmokeCloudEntity`）**：
   - 将全量体积烟幕迁移至 `RenderLevelStageEvent.Stage.AFTER_PARTICLES` 全局由远及近深度排序绘制，彻底根除海水与粒子渲染在烟雾前方的 X-Ray 穿帮。
   - 烟幕实体新增空中自动沉降贴地（`-0.18` 格/tick）与每云团 `+3..-9` 格地形披覆采样，配合 112 团 `5.4~8.6m` 大云团顺坡覆地无缝遮蔽。
3. **持久燃料格复燃火海与暗化焦炭贴花（`IncendiaryPoolEntity` / `IncendiaryPoolRenderer`）**：
   - 燃烧池记录持久 `fuelTiles`（支持 NBT 存档）并每 `14` ticks 自动复燃熄灭格的真实 `Blocks.FIRE`（跳过水体与被非催泪烟幕扑灭的区域），同步强化火海持续烧伤（5~9 DPS）与压暗 `incendiary_scorch.png` 焦痕贴花。

---

## [2026-11-30] TACZ 爆破 · 全 48 款投掷物微体素模型与哑光军规贴图重制

### 更新内容
1. **全 48 款投掷物 3D 模型 Blockbench 5.2.2 全面重制（零顶盖 Z-Fighting）**：
   - 彻底移除易在顶/底盖产生斑马纹闪烁的共面 Y 轴旋转堆叠片，全面重构为对齐 TACZ 枪械与 Bastion 护甲风格的干练正交阶梯微体素结构（每款 `12~29` 块实体块、所有重叠平面保证 `>= 0.05px` 间距、加厚 `0.22~0.24px` 握片与 `0.17px` 哑光钢拉环），完整保留 `body`/`pin`/`spoon` 骨骼合约并经 17 组正面/顶盖/底盖截图实检通过。
2. **1:1 对齐 Bastion/TACZ 哑光军规做旧贴图体系**：
   - 重绘全部 48 张 `128×128 RGBA` 贴图，去除高饱和卡通标签、大号文字贴纸与亮黄拉环，统一采用低饱和哑光军绿/4BO/解放军橄榄/铸铁/枪灰/旧桦木/烟熏玻璃配色与轻微刮擦细识别色环。
3. **第一/第三人称与掉落物掌心写实比例校准**：
   - 同步收紧 `TacticalGeoItemRenderer.java` 与 `GrenadeAnimController.java` 中全部 5 档投掷物手持缩放（长木柄 `0.72` / 短柄 `0.78` / 燃烧瓶 `0.76` / 圆柱罐 `0.80` / 卵形破片 `0.86`），保持物品栏图标饱满的同时消除手持过大和拉环切态跳变。

---

## [2026-11-30] TACZ 爆破 · 实测打磨波次（伤害、大烟幕、真火与音频）

### 更新内容
1. **破片/温压杀伤力与半径加强（`GrenadeSpec` / `ThrownGrenadeEntity`）**：
   - 全面上调全系破片/进攻/温压/白磷手雷爆破半径（9~14.5m）、超压伤害（24~54）与破片射线数（20~128 枚），将 70% 破片射线偏置至水平低仰角交战带（`y ∈ [-0.35, +0.65]`）并柔化超压距离衰减曲线（`pow(1.12)`），确保无掩体目标致命而掩体与护甲仍具高战术价值。
2. **超大不透明体积烟幕与平滑边缘过渡（`SmokeCloudRenderer` / `TacticalSmokeCloudEntity` / `BlastClientEffects`）**：
   - 扩大全系烟幕半径至 `8.5~11.5m`，升级为 104 槽 4 层实心体积云团（86~90 团 `4.2~6.8m` 云球 + 实心高原 `tactical_smoke_puff.png`），实现内外真正完全遮蔽；新增外缘 38% 柔滑过渡、实时帧插值雾距与烟内全屏遮蔽幕布，彻底消除烟边硬跳变。
3. **无条纹催泪晕影、真方块火与穿墙/无缝音频（`IncendiaryPoolEntity` / `BlastClientEffects` / `ComTacAudioHandler`）**：
   - 用 256×256 柔边径向贴图 `tear_gas_vignette.png` 替换矩形条纹，彻底消除催泪边缘竖条。
   - 燃烧池在 `TACTICAL` 与 `FULL` 模式下铺设真实 `Blocks.FIRE` 并保留烟雾灭火机制，接入无缝循环 `FirePoolSoundInstance` 消除燃烧声卡顿；爆破音效改由客户端空间化 165m 穿墙直达 + 音速延迟远距轰鸣，并调整 ComTac 耳机爆炸压限下限（`>= 0.50F`）与 `TickableSoundInstance` 放行。

---

## [2026-11-28] TACZ 爆破 · Phase 1 感官与视觉全面重制

### 更新内容
1. **3D 体积广告牌烟幕系统（`SmokeCloudRenderer`）与烟雾灭火机制**：
   - 基于 `tactical_smoke_puff.png` + 不写深度双线性平滑半透明管线与由远及近严格排序，呈现 36~42 团大尺寸贴地滚涌云团（6 类形态：白烟立体穹顶、彩色信号高柱、黑油浓烟、0.35s 抗红外石墨烟+金属箔亮斑、白磷高柱、贴地催泪黄绿雾）。
   - 非催泪烟幕每 10 ticks 扑灭范围内燃油火与莫洛托夫燃烧池（铝热剂自供氧不可扑灭），伴随蒸汽嘶鸣（`blast_fire_extinguish`）。
2. **真实物理战术火焰方块（`BlastBlocks.TACTICAL_FIRE` / `TacticalFireBlock`）与地形贴合焦痕（`IncendiaryPoolRenderer`）**：
   - 新增 3 变体不蔓延战术火方块（燃油 / 铝热剂 / 白磷，自动 10~15s 燃尽且不烧毁玩家建筑），配合 16 帧动态火焰贴图与贴合地形起伏的 `incendiary_scorch.png` 灼热焦滩；零方块模式（`NONE`）下自动渲染交叉动态火片。
3. **重度沉浸式感官冲击（`BlastClientEffects` / `ComTacAudioHandler` / `ThrownGrenadeEntity`）**：
   - 闪光弹延长致盲与 `t^2.2` 缓慢残影恢复；耳鸣升级为 10~16s 水下闷声-降调渐清曲线（`getTinnitusPitchFactor`）。
   - 150m 战场音速延迟远距离低频爆炸轰鸣（`blast_explode_distant`）与 M34 白磷 12 缕弧线白烟尾迹。
   - 硬核 CS 催泪瓦斯折磨机制：持续积攒刺激度与 6s 残余流泪闪烁、血丝边晕与每 24~44t 咳嗽抽搐偏航/俯仰/滚转抖动（`blast_cough` + `getCameraShakeYaw`），佩戴风镜/面罩可抑制视觉刺痛。

---

## [2026-11-28] TACZ 爆破 · 48 款三系投掷物系统实装

### 改动概览
- 新增包 `com.taczbastion.blast`（`GrenadeSpec`, `BlastItems`, `BlastEntities`, `BlastSounds`, `GrenadeItem`, `GrenadePouchBridge`, `BlastNetwork`, `GrenadeServerState`, `ThrownGrenadeEntity`, `TacticalSmokeCloudEntity`, `IncendiaryPoolEntity`）与 `com.taczbastion.client.blast`（`GrenadeAnimController`, `GrenadeClientExtensions`, `GrenadeInputHandler`, `GrenadeRadialScreen`, `BlastClientEffects`, `ThrownGrenadeRenderer`, `NoopEntityRenderer`）。
- 集成入口：`TaczBastionMod.java`（新增 `THROWABLES_TAB` 创造页签）、`BastionNetwork.java`、`ClientSetup.java`、`TacticalGeoItemRenderer.java`、`BastionConfig.java`、`BastionConfigScreen.java`、`BlastDamageHandler.java`、`ComTacAudioHandler.java`、`GogglesEffectHandler.java`、`EnvgThermalRenderer.java`、`NvgPhosphorRenderer.java`、`ClientForgeEvents.java`、`KeyboardHandlerMixin.java`、`HumanoidModelMixin.java`、`sounds.json`、`zh_cn.json`、`en_us.json`、`docs/BLAST_DESIGN.md`。

### 更新内容
1. **48 款美/俄/中三系战术投掷物（Blockbench 5.2.2 全独立精细建模）**：
   - 美系 16 款（Mk 2 / M26A1 / M67 / Mk 3A2 / M111 / ET-MP / M84 / Mk 141 / M7290 / M83 / M18 绿·红 / M106 IR / AN-M14 / M34 WP / M7A3 CS）、俄系 16 款（RG-42 / F-1 / RGD-5 / RGN / RGO / RG-60TB / Zarya-2·3 / Fakel / RDG-2B·2Ch·P·U IR / 莫洛托夫燃烧瓶 / ZG-1 / Cheryomukha-6）、中系 16 款（67 式木柄 / 77-1 短柄 / 82-2 / 86 式 / DSS-161 / DSY-151 / JZ-1 / DSB-151 / FB-9 / 82 烟 / DSF-161 橙·绿 / 国产抗红外烟 / 62 燃 / DSR-161 / CS 防暴催泪）。
   - 全部导出 128×128 RGBA 写实贴图与含 `body`/`pin`/`spoon` 骨骼的 Bedrock `.geo.json` 模型，燃烧瓶支持半透明玻璃与火芯渲染。
2. **写实抛投物理、四类引信与防破片聚合结算**：
   - 支持硬/软材质差异化弹跳、高速破窗穿玻璃、`LEVER_SPOON` / `PULL_FRICTION` / `IMPACT_HYBRID`（RGN/RGO）/ `IMPACT_GLASS` 四类引信与手心过久拉爆自毁。
   - 破片弹采用斐波那契球面射线 + 掩体遮蔽 + 超压衰减单次聚合交由 `BlastDamageHandler.applyGrenadeBlast` 结算，防无敌帧吞伤并兼容测试人偶与联动假人；新增 `BlastDestructionMode`（`TACTICAL`/`FULL`/`NONE`）。
3. **三级携行快拔、`X` 键瞬抛/轮盘与 6 态双手骨骼动画**：
   - 弹挂副包（280ms）> 防弹衣胸袋（360ms）> 背包（550ms）优先抽取；短按 `X` 持枪收枪瞬抛、长按 `X` 呼出投掷物选择轮盘；手持支持左键高抛、右键低滚、`R`/对侧键弹握片温雷与高频镜头/手部微颤。
4. **多感官战损特效与 15 组自定义 Ogg 音效**：
   - 闪光弹主帧缓冲定格残影 + `FLASHBANG_DARK_MODE` 护眼暗屏 + NVG 过曝白炽与自动门控回落；抗红外烟幕精确遮断 ENVG-B 热成像轮廓；CS 催泪瓦斯受防风镜/全脸面罩防护；耳鸣循环音与 ComTac 主动降噪/头盔隔音联动。

---

## [2026-11-27] 头盔改装终端重构与交互升级

### 改动文件
- `src/main/java/com/taczbastion/client/screen/HelmetScreen.java`
- `src/main/java/com/taczbastion/menu/HelmetMenu.java`
- `src/main/java/com/taczbastion/network/BastionNetwork.java`
- `src/main/resources/assets/tacz_bastion/lang/zh_cn.json`
- `src/main/resources/assets/tacz_bastion/lang/en_us.json`

### 更新内容
1. **战术终端界面重设计**：统一为深海军蓝底色（`0xEE0B121B`）+ 青色 L 型角标，与携板背心改装界面保持一致风格。
2. **3D 预览控制增强**：
   - 新增顶部/底部快捷视角切换按钮：**正 / 侧 / 背**。
   - 新增 **展开预览 / 收起预览** 切换开关，可在改装台内直接预览夜视仪、风镜与面罩放下状态。
3. **实时战术属性面板**：在 3D 预览下方新增 `renderStatsBar`，实时计算并展示有效护甲、爆头减伤、防破片率以及后脑配重/电池包电量状态。
4. **一键装卸与背包高亮**：
   - 新增 `C2SRefitHelmetPacket` 网络同步包，支持**选中槽位后背包兼容物品绿色高亮 + 右键一键装入/替换**。
   - 新增右侧 **卸下选中** 与 **全部卸下** 快捷按钮。
5. **下颌护甲与 NVG 共存 & 锁定提示**：
   - 调整 `HelmetMenu.canPlaceInHelmetSlot`，允许 `VisorCoverage.LOWER_MANDIBLE` 下颌护甲与 `NVG` 共存。
   - 新增 `getSlotLockReasonKey`，针对不支持的槽位或冲突槽位提供锁定样式与红色悬浮原因提示（`gui.tacz_bastion.helmet_refit.lock.*`）。

---

## [近期完成] Batch 6 美系面罩/下颌护甲与全系透明防弹面罩视野升级

### 更新内容
1. **Batch 6 美系头盔防护配件（Blockbench 精细建模）**：
   - 新增 5 款美系面罩与下颌护甲：`Ops-Core Step-In`、`Ops-Core Gunsight` 下颌护甲、`Galvion Caiman` 下颌护甲、`Team Wendy EXFIL` 防弹面罩、`Revision Batlskin Viper` 重型面罩。
   - 采用 3 段式弧面结构，并优化下颌护甲高度确保不遮挡目镜与 NVG 视线。
2. **第一人称透明防弹面罩 HUD 滤镜（`GogglesEffectHandler`）**：
   - 移除传统大黑框遮挡，升级为 `960×540` 高清防弹聚碳酸酯/玻璃质感透明滤镜，仅保留极简边缘框体与光学反光/防雾层次，兼顾沉浸感与战场视野通透度。
3. **弹痕贴花定位修复（`ArmorDecalRenderer`）**：
   - 修复受击弹痕贴花在斜向/侧面命中时的 Z-depth 穿透与坐标偏移问题。

---

## [近期完成] 联动弹道测试假人、配重包机制与战术轮盘优化

### 更新内容
1. **联动弹道测试假人（`linked_ballistic_dummy`）**：
   - 完成专属模型、实体（`BallisticDummyEntity` / `LinkedDummyTracker`）与配置终端（`LinkedDummyConfigScreen`）。
   - 支持穿戴装备同步、互斥穿戴判定与护甲/爆头/破片属性继承测试。
2. **后脑配重/电池包被动效果**：
   - 装配后脑配重包后提供翻折加速（`<= 680ms`）与受击头部晃动抑制（`-50%` headshot flinch dampening）。
3. **战术轮盘记忆与状态即时反馈**：
   - `HelmetTacticalRadialScreen` 支持记忆切换项状态与扇区颜色即时刷新，配合头盔配件自发光/翻折骨骼实现“模型即状态”。

---

## [2026-12-04] 起爆器模型贴图全面重置 & 独立防毒面具头发遮罩/绑带微扩

### 更新内容
1. **两款起爆器全重置（Blockbench 精细建模 + 128×128 独立 UV 贴图）**：
   - `tool_detonator_m57`（43 cubes）：保留细巧写实战术折叠短天线（带滚花 SMA 铜环底座、折叠铰链与橡胶应力护套），重塑倒角 OD-7 尼龙机身、掌纹防滑肋、正面做旧 `M57` 军规喷漆铭牌、熏黑连续性测试窗（移除玩具亮色 LED）、双针插口与防尘盖、镂空钢质挂绳 D 环，并将磷酸盐发黑钢丝 `safety_bail` 外扩至完整包覆 `clacker_lever` 外部，保持一称视角动画枢轴兼容。
   - `tool_detonator_ru_pm4`（43 cubes）：苏/俄锤纹橄榄灰铸铝/搪瓷外壳配冷轧钢包角防撞条、铆接黑底白字 `ПМ-4` 西里尔铭牌、熏黑装甲测试视窗、顶部氧化黄铜/酚醛胶木 `+/-` 接线柱与工业暗氧化红胶木按压柱塞（`pm4_button`）、暗色酚醛摇把（`pm4_crank`）及右侧镂空钢质背带环，验证 360° 摇把旋转与柱塞 `-0.56` 下压零穿模。
2. **独立绑带式防毒面具皮肤 `hat` 外层局部遮罩 & 绑带外扩（微扩勒在立体头发外）**：
   - 新增 `PlayerSkinMaskCache.FLAG_STANDALONE_GASMASK_FACE`，配合 `PlayerOverlayVisibilityHandler` 仅保留 `gasmask_ru_gp5` 全包覆头罩为 `HatCoverMode.FULL_HIDE`，将 `gasmask_us_m40`、`gasmask_uk_s10`、`gasmask_cn_mf11b` 改为 `MASK_PARTIAL` 仅清除面罩遮挡区（`u=40, v=11, w=8, h=5`），完整保留皮肤头顶、后脑与双侧立体头发。
   - 同步微扩 `M40` / `S10` / `MF-11B` 头带、扣具与后脑垫至 `±4.50` / `Y=8.50` 外层外侧并补齐腮部锚定耳片，更新 `TacticalGeoItemRenderer` 五款物品三轴居中参数。

---

## 构建记录
- `2026-12-01`：`./gradlew.bat build --no-daemon` -> `BUILD SUCCESSFUL in 20s`（`tacz_bastion-0.1.0.jar`，8,834,757 bytes）
- `2026-12-01`：`./gradlew.bat build --no-daemon` -> `BUILD SUCCESSFUL in 31s`（`tacz_bastion-0.1.0.jar`，8,833,156 bytes）
- `2026-12-01`：`./gradlew.bat build --no-daemon` -> `BUILD SUCCESSFUL in 22s`
- `2026-11-27`：`./gradlew.bat build --no-daemon` -> `BUILD SUCCESSFUL in 13s`
