---
trigger: always_on
description: 添加新战术头盔（TacticalHelmetItem）及模块化头盔配件时的完整检查清单与规范
---

# 新增战术头盔 / 模块化头盔检查清单

每次在本项目（`tacz_bnb`）新增头盔或头盔外挂配件时，必须逐项核对以下规范：

## 1. 模型与贴图规范（Bedrock `.geo.json` + `.png`）
- **必须使用 Blockbench 精细建模**：所有头盔建模任务**必须通过 `blockbench` MCP 在 Blockbench 中进行精细建模与实时可视化预览**，严禁盲写坐标脚本代替 Blockbench 建模；导出前需在 Blockbench 中核对 `8×8×8` 头部包覆尺度、穹顶弧度及导轨/底座位置。
- **严格独立建模 & 贴合尺度**：
  - 玩家/人偶头部为 `8×8×8` 像素（`[-4, 0, -4]` 到 `[4, 8, 4]`），头盔外沿控制在 `±4.35 ~ ±4.45`、穹顶分层收窄至 `y ≈ 9.0 ~ 9.3`，保证既不穿模也不显“大头娃娃”。
  - 禁止套用已有头盔模型改贴图换色（同型号不同迷彩/涂装变体除外）。
  - 坐标系为 Bedrock 标准：`+Y` 向上，`-Z` 为正面，`16` 像素 = `1` 方块。
- **按年代与制式还原现实结构与模块化接口**：
  - **早期钢盔 / 传统全盔**（如美军 M1 / PASGT、苏军 SSh-68、中军 GK80 / QGF-03）：做出真实盔檐/翻边、铆钉、猫眼带、盔罩松紧带或防风镜固定扣。
  - **现代导轨模块化战术盔**（如 Ops-Core FAST MT、ACH/MICH、IHPS、6B47、LShZ、19/21式星空头盔）：
    - 本体标配**基础盔壳 + 前额 NVG 夜视仪底座（墨鱼干，含固定螺丝）+ 两侧导轨 + 侧/顶魔术贴毛面**。
    - 战术配件（**左侧阅读灯/盔灯、右侧/双侧导轨通讯耳罩/耳机、前额 NVG 夜视仪/护目镜、顶部 IR 频闪灯、后脑电池/配重包、魔术贴章**）采用**独立模块化配件**，不在盔壳上焊死，由头盔改装系统按槽位动态渲染。
  - **重型突击面罩盔**（如 Altyn 电焊盔、K6-3、特警防弹面罩盔）：独立做出带观察窗框的厚重防护面罩与机械铰链（可作独立模块化面罩配件或专属结构）。
- **贴图质感**：
  - 禁止纯色塑料块：必须包含织物盔罩纹理/凯夫拉磨砂喷漆颗粒、金属导轨与螺丝高光、磨边做旧及阴影层次。

## 2. 物品注册、创造栏与 Curios 标签
- **[ModItems.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/registry/ModItems.java)**：
  - 注册 `TacticalHelmetItem`（配置 `modelKey`、爆头减伤、爆头倍率上限、耐久、护甲值、是否支持导轨/NVG/面罩模块等）及独立头盔配件物品。
- **[TaczBastionMod.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/TaczBastionMod.java)**：
  - 加入创造模式物品栏（`output.accept(...)`）。
- **Curios 槽位标签**：`src/main/resources/data/curios/tags/items/tactical_helmet.json`
  - 加入 `tacz_bnb:<item_id>`，否则无法穿戴到头盔 Curios 槽位。
- **物品模型 JSON**：`src/main/resources/assets/tacz_bnb/models/item/<item_id>.json`
  - 使用 `"parent": "builtin/entity"` 交由 `TacticalGeoItemRenderer` 渲染 3D 图标。

## 3. 客户端渲染与改装系统
- **[CuriosClientCompat.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/compat/CuriosClientCompat.java)**：
  - 注册 `TacticalCurioRenderer(..., AttachType.HEAD)`。
- **[TacticalGeoItemRenderer.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/renderer/TacticalGeoItemRenderer.java)**：
  - 在 `getSpecs()` 中注册头盔与独立头盔配件的 `ItemRenderSpec`，并确保物品栏渲染时同步渲染已装配的头盔模块。
- **头盔模块化渲染器与改装界面**：
  - 在玩家穿戴、假人及物品栏图标上同步渲染已装配的 NVG/护目镜、阅读灯、耳机、频闪/配重包与面罩。

## 4. 本地化与构建验证
- **[zh_cn.json](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/resources/assets/tacz_bnb/lang/zh_cn.json)** 与 **[en_us.json](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/resources/assets/tacz_bnb/lang/en_us.json)**：
  - 补全头盔与配件中英文名称及模块 Tooltip。
- 修改完成后执行 `./gradlew.bat build --no-daemon` 验证编译通过。
