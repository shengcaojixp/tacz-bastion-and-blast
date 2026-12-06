---
trigger: always_on
description: 添加新防弹衣（PlateCarrierItem）及模块化护肩/护裆组件时的完整检查清单与规范
---

# 新增防弹衣 / 携板背心检查清单

每次在本项目（`tacz_bnb`）新增防弹衣或重型模块化护甲时，必须逐项核对以下内容，避免遗漏渲染、槽位、兼容或质感细节：

## 1. 模型与贴图规范（Bedrock `.geo.json` + `.png`）
- **必须使用 Blockbench 精细建模**：所有防弹衣及护肩/护裆建模任务**必须通过 `blockbench` MCP 在 Blockbench 中进行精细建模与实时可视化预览**，严禁盲写坐标脚本代替 Blockbench 建模；导出前需在 Blockbench 中截图核对肩带贴合、魔术贴位置与整体比例。
- **模型路径**：`src/main/resources/assets/tacz_bnb/models/bedrock/<modelKey>.geo.json`
  - **严格独立建模**：每新增一款防弹衣，都必须进行**独立建模**，禁止直接套用已有背心模型改贴图换色（同型号多涂装变体除外）。
  - **考据现实结构**：必须按照现实中对应型号防弹衣的真实结构特征建模（例如：版型轮廓、肩带/快拆扣结构、护颈/腰封形制、MOLLE 织带排布、外露拉链与口袋层次等）。
  - **预留魔术贴接口**：胸前（及背部若有需要）必须预留真实的**魔术贴（Velcro）毛面接口区域**（模型厚度与贴图毛面质感均需体现），并与 `FlagPatchRenderer` 的挂点坐标精准对齐。
  - 坐标系为 Bedrock 标准：`+Y` 向上，`-Z` 为正面（胸前），`16` 像素 = `1` 方块。
  - 若需支持护肩/护裆等模块化外挂，**护肩与护裆必须拆分为独立模型**（如 `shoulder_module_<id>.geo.json`、`groin_module_<id>.geo.json`），不要直接把 6B45 的模块硬套到其他重甲上。
- **贴图路径**：`src/main/resources/assets/tacz_bnb/textures/model/<modelKey>.png`
  - 禁止纯色色块/玩具塑料质感：必须包含织物纹理噪点、缝线/MOLLE 织带阴影、边缘高光、扣具金属/尼龙质感及适度做旧层次。

## 2. 物品注册、创造栏与 Curios 标签
- **[ModItems.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/registry/ModItems.java)**：
  - 注册 `PlateCarrierItem`，正确配置 `modelKey`、`softArmorMitigation`、`speedPenalty`、`linerDurability`、`pouchSlots`、`armorValue`、`supportsPlates`、`supportsModules`、`moduleSeries`、`upgradedNameKey` 等参数。
  - 若有专属护肩/护裆组件，同步注册 `ModularArmorPieceItem`，并指定正确的 `moduleSeries`（同系通用或独立专属，严禁美俄跨系混装）。
- **[TaczBastionMod.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/TaczBastionMod.java)**：
  - 将新防弹衣及配套护肩/护裆加入创造模式物品栏（`output.accept(...)`）。
- **Curios 槽位标签**：`src/main/resources/data/curios/tags/items/plate_carrier.json`
  - 将 `tacz_bnb:<item_id>` 加入标签，否则无法穿戴到防弹衣 Curios 槽位。
- **物品模型 JSON**：`src/main/resources/assets/tacz_bnb/models/item/<item_id>.json`
  - 使用 `"parent": "builtin/entity"` 交由 `TacticalGeoItemRenderer` 渲染 3D 图标。

## 3. 客户端渲染与穿戴适配
- **[CuriosClientCompat.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/compat/CuriosClientCompat.java)**：
  - 调用 `CuriosRendererRegistry.register(...)` 注册 `TacticalCurioRenderer`。
- **[TacticalGeoItemRenderer.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/renderer/TacticalGeoItemRenderer.java)**：
  - 在 `getSpecs()` 中添加 `ItemRenderSpec`（背心与独立护肩/护裆模块均需注册），调整好 `centerYPx` 与各视角缩放。
  - （注：`renderByItem` 已自动为 `PlateCarrierItem` 渲染胸前魔术贴章与已装配的肩/裆模块）。
- **[FlagPatchRenderer.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/renderer/FlagPatchRenderer.java)**：
  - 为新 `modelKey` 配置胸前魔术贴章挂点坐标，避免浮空或穿模。
- **[ArmorModelPoseHelper.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/model/ArmorModelPoseHelper.java)**：
  - 核对手臂/腿部骨骼随动规则及 `PlateCarrierItem` 姿态调整。
- **[BastionApi.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/api/BastionApi.java) / [ChestRigOverlayProfile.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/api/ChestRigOverlayProfile.java)**：
  - 为新背心匹配胸挂外穿包覆参数（`ChestRigOverlayProfile`），防止外穿胸挂穿模。

## 4. 改装界面与模块化渲染
- **[PlateCarrierScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/PlateCarrierScreen.java)**：
  - 若为支持护肩/护裆的重型防弹衣，确认是否需要在重甲判定或 3D 节点投影位置中补充适配。
- **[ModularModuleRenderer.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/renderer/ModularModuleRenderer.java)**：
  - 确认新增护肩/护裆 `ModularArmorPieceItem` 的模型 key 能被正确映射渲染（独立模型 + 独立贴图，支持左右肩混搭）。

## 5. 本地化与构建验证
- **[zh_cn.json](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/resources/assets/tacz_bnb/lang/zh_cn.json)** 与 **[en_us.json](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/resources/assets/tacz_bnb/lang/en_us.json)**：
  - 补全物品名、升级名称（若有）、模块化系列 Tooltip。
- 修改完成后执行 `./gradlew.bat build --no-daemon` 验证编译通过。
