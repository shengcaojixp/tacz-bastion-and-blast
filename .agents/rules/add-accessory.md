---
trigger: always_on
description: 添加或重做战术配件（头盔夜视仪/护目镜/阅读灯/耳机/频闪/面罩、护肩/护裆等）时的建模尺度、精细度与注册规范
---

# 新增战术配件检查清单与建模基线

每次在本项目（`tacz_bnb`）新增或优化头盔/防弹衣外挂配件时，必须严格遵守以下比例与精细度规范：

## 1. 现实比例与精细建模规范（严禁过小、过细、火柴盒化）
- **必须使用 Blockbench 精细建模**：所有战术配件（夜视仪、护目镜、阅读灯、耳机、频闪/配重、面罩、护肩/护裆等）**必须通过 `blockbench` MCP 在 Blockbench 中进行精细建模与实时可视化预览**，严禁盲写坐标脚本代替 Blockbench 建模；导出前需在 Blockbench 中对照头部/躯干参考尺度检查目镜位置、耳罩包覆与机械分件细节。
- **建模时必须对照现实型号结构**：每次建模或返修前都要先对照现实装备型号（如 Wilcox L4G24 翻斗臂、AN/PVS-14 + J-Arm、L3Harris GPNVG-18 桥接与电池线、Peltor ComTac 导轨支架与防风麦、Princeton Tec MPLS 蛇颈/导轨盔灯、Hel-Star 6 频闪灯、ESS/Revision 风镜等），做出真实机械分件（燕尾槽锁扣、调焦环、电池盖、旋钮、透气孔、走线与卡扣），严禁简化成几个大块。
- **人物头部参考尺度**：头部箱体为 `8×8×8` 像素（`x ∈ [-4, 4]`, `y ∈ [0, 8]`, `z ∈ [-4, 4]`），双眼中心约在 `x = ±2.0, y = 2.5 ~ 3.8, z = -4.0`（兼顾原版与大眼皮肤）。
- **NVG 夜视仪（PVS-14 / 双目 / GPNVG-18 四目等）**：
  - 镜筒截面必须饱满（`1.45 ~ 1.75px` 见方，带 `1.65 ~ 1.95px` 阶梯物镜圈、调焦环与橡胶眼罩），长度 `2.8 ~ 3.6px`；
  - L4G24 翻斗底座与下拉臂必须厚实有机械感（宽 `1.1 ~ 1.6px`、厚 `0.55 ~ 0.85px`），**目镜眼罩必须真正延伸到双眼前方（`y ≈ 2.35 ~ 3.9`, `z ≈ -4.8 ~ -5.2`）**，双目/四目水平跨度覆盖左右眼区（`x ≈ -3.6 ~ +3.6`）；
  - 必须做出电池仓、旋钮、电源线/LEMO 插头与蓝色/青色光学镀膜镜片层次。
- **战术护目镜**：
  - 镜框宽 `7.6 ~ 8.4px`、高 `1.7 ~ 2.1px`、厚 `0.6 ~ 0.8px`，带鼻梁分体凹槽、上下透气框、深色镀膜镜片与绕盔弹性绑带（架在额头盔檐时需抬高/前移避开前额 NVG 墨鱼干底座，贴合盔壳不穿模）。
- **导轨阅读灯 / 盔灯**：
  - 导轨夹具 + 棱纹电池筒 + 尾部开关 + 扩口灯头 + 凹陷透镜，长 `2.4 ~ 3.0px`、截面 `0.75 ~ 0.95px`，贴合导轨外侧不陷进盔壳。
- **导轨通讯耳机（ComTac / AMP 等）**：
  - 耳罩必须完整覆盖头部侧面耳区（高 `2.0 ~ 2.4px`、深 `2.0 ~ 2.4px`、总厚 `0.85 ~ 1.1px`），包含海绵耳垫、外护壳、拾音麦克风网孔、金属支架臂与弯折防风棉麦杆。
- **顶部 IR 频闪灯 + 后脑配重电池包**：
  - 频闪灯宽 `1.8 ~ 2.2px`，带底座、深红/透明灯罩与侧边拨动开关；配重包宽 `4.8 ~ 5.2px`，带魔术贴顶盖、弹力捆绳与电源走线。
- **重型防弹面罩**：
  - 必须完整覆盖正面面部（`y ≈ 0.1 ~ 5.6`、宽 `9.0 ~ 9.4px`），含左右导轨铰链臂、眉心密封条与边缘包边；透明面屏使用 `RenderType.entityTranslucent` 渲染以透出面部。
- **防弹衣护肩 / 护裆**：
  - 独立建模、贴合手臂顶部（`y = 12.0`）与外侧（`x = ±8.05` 以外），采用上宽下收的阶梯三角肌轮廓，严禁方块积木感。

## 2. 贴图与渲染规范
- **材质层次**：禁止纯色塑料块，必须区分阳极氧化金属、哑光尼龙/聚合物、编织织物、海绵/橡胶与光学镀膜镜片质感，并带边缘高光与阴影。
- **多状态配件外观可视化（模型即状态）**：所有具备多种开关或工作模式的战术配件（如夜视仪翻折/放下、导轨阅读灯白光/红光/全开、IR 频闪灯 IR/可见绿光等），**必须在 3D 模型外观上直接区分不同状态**（通过翻折骨骼角度、点亮对应灯杯/LED 窗自发光蒙版或指示颜色），确保玩家无需依赖文字说明，**在头盔穿戴模型、假人及长按 `N` 战术轮盘的 3D 缩略模型上一眼看清当前所处状态**。
- **战损断电与物理状态分离规范**：
  - 头盔被打爆（耐久归零）时，**严禁在服务端清零机械翻折状态**（如 `setNvgActive(false)` / `setGogglesDown(false)`），3D 模型必须保持原本的放下/收起物理位置；
  - 电子功能（夜视滤镜、盔灯照明、IR 频闪、降噪音频、自发光指示灯等）统一通过 `HelmetStorage.areElectronicsUsable` 受配置 `BastionConfig.ALLOW_MODULES_ON_BROKEN_HELMET`（默认 `false`）控制，但长按 `N` 战术轮盘与物理翻折操作始终可用；
  - 当具有目镜/镜框的配件处于**物理放下但断电失效**状态时，第一人称**必须去掉增益滤镜/去雾效果但保留物理黑框遮罩**（如夜视仪镜筒黑框、护目镜上下边缘暗影），玩家需手动翻起配件才能移除黑框。
- **物品栏三轴居中**：在 [TacticalGeoItemRenderer.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/renderer/TacticalGeoItemRenderer.java) 注册 `ItemRenderSpec` 时，必须填写准确的 `centerXPx`、`centerYPx`、`centerZPx` 与缩放系数，保证偏心配件在 16×16 物品栏格子内居中且大小饱满。

## 3. 代码与资源全流程
- **物品类**：`HelmetModuleItem` / `ModularArmorPieceItem` 必须覆写 `initializeClient` 绑定 `BastionClientExtensions.applyGeoItemRenderer(consumer)`，否则物品栏图标会空白。
- **注册与标签页**：[ModItems.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/registry/ModItems.java)、[TaczBastionMod.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/TaczBastionMod.java)（放入对应标签页）、`models/item/<id>.json`（`"parent": "builtin/entity"`）。
- **本地化与构建**：补全 `zh_cn.json` 与 `en_us.json`，执行 `./gradlew.bat build --no-daemon` 验证通过。
