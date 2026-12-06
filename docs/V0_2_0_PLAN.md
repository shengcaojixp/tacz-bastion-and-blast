# TACZ Bastion & Blast (`tacz_bnb`) — v0.2.0「战术威胁与战地探索」总规划

- **当前基线**：`0.1.0`（已完成全量稳定性、安全与热修收口，产物 [tacz_bnb-0.1.0.jar](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/build/libs/tacz_bnb-0.1.0.jar)）
- **当前状态**：规划已定稿，待 M0 实机锁基线后开工
- **工程交接基线**：详见 [HANDOVER.md](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/HANDOVER.md)（`0.2.0` 新增实体/装备/方块与结构建模须持续严格遵守 `.agents/rules/` 中的 Blockbench MCP 精细建模规范）

---

## 1. [优先级 1 / M0 前置与全程贯穿] 大文件债治理与模块化拆分策略

### 核心原则
- **严禁推倒重写**：现行 `0.1.0` 逻辑已经过热修验证，禁止一次性大手术破坏既有稳定性。
- **门面保留 + 职责外迁**：保持既有对外入口类名、事件签名与外部调用方式不变，将内部相对独立的子系统逐步迁出至同包下专职小类。
- **纯搬运不顺手调参**：拆分所在提交仅做代码移动与职责切分，禁止趁机修改数值、音效或渲染参数，确保异常零歧义定位。
- **顺手沉淀 JUnit 单测**：拆到不依赖客户端渲染的纯计算逻辑（如衰减、耐久防溢出、快拔上限、起爆预算等）时，抽离 `static` 工具方法并补建轻量 JUnit 单测，逐步改变当前 `test NO-SOURCE` 状态。

### 三阶段拆分节奏
- **阶段 0（`0.1.0` 实机验收与锁基线）**：
  - 先拿 `0.1.0` 成品包进游戏完成实测，确认热修无问题后打 Git Commit / Tag 锁定黄金基线；**本阶段不做任何大类拆分**。
- **阶段 1（M0 开工前必拆 2 刀，严格“一刀一验一提交”）**：
  1. **[BlastClientEffects.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/blast/BlastClientEffects.java)（2305 行）** → 保留门面，拆为 `BlastFlashEffect`（白屏/残影/NVG 过曝抑制）、`BlastSoundscapeController`（耳鸣/延迟爆音/火与烟循环声景）、`BlastCameraFeedback`（屏震/冲击波与咳嗽视角晃动）、`BlastGasClientState`（催泪与毒气视觉状态/解毒同步）。
     - *冒烟验收*：投掷闪光弹、高爆雷、催泪弹、燃烧瓶实机核验视觉、声景及退档/退出世界清理。
  2. **[TacticalSmokeCloudEntity.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/TacticalSmokeCloudEntity.java)（2012 行）** → 拆分为烟雾实体外壳（生命周期/NBT/同步）、毒气与催泪效果处理器、扩散与视线遮挡计算辅助类。
     - *冒烟验收*：普通烟、催泪、毒气实机核验防毒面具减免、AI 失明遮挡与存档重载。
- **阶段 2（M1–M3 开发期间“触达即拆” + 新代码完全隔离）**：
  - **新代码完全隔离**：`0.2.0` 新增生物、方块、道具、世界生成全部建入独立新包与新注册类（如 `com.taczbastion.threat` 下的 `ThreatEntities`、`ThreatItems`、`ThreatBlocks`、`ThreatWorldgen`），**严禁继续向 [ModItems.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/registry/ModItems.java)（1583 行）等老旧大类堆砌代码**，新文件单类目标控制在 300～600 行；
  - **旧大类触达即拆**：未触碰的老大类保持原样不硬拆，开发过程中触及对应模块时再顺手外迁：
    - [TacticalWorkbenchScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/TacticalWorkbenchScreen.java)（1750 行）
    - [ArmorInspectOverlay.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/ArmorInspectOverlay.java)（1383 行）
    - [ArmorInspectController.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/ArmorInspectController.java)（1342 行）
    - [BlastDetonationEngine.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/BlastDetonationEngine.java)（1328 行）
    - [BastionConfigScreen.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/BastionConfigScreen.java)（1268 行）
    - [TacticalGeoItemRenderer.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/renderer/TacticalGeoItemRenderer.java)（1234 行）
    - [GrenadeAnimController.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/blast/GrenadeAnimController.java)（1213 行）
    - [IncendiaryPoolEntity.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/IncendiaryPoolEntity.java)（1118 行）
    - [WorkbenchCalloutOverlay.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/client/screen/WorkbenchCalloutOverlay.java)（1102 行）
  - 结合 [HANDOVER.md 第 7 节](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/HANDOVER.md#L153-L168) 同步逐步推进：`ClientStateRegistry` 客户端缓存/生命周期收口、网络层按业务域拆包、声明式配置界面与专服公共规则同步。

---

## 2. [M1] 5 种战术敌对生物与 TACZ 弹道联动框架

### 通用枪械联动框架
- **真实走护甲结算**：接入 TACZ `EntityHurtByGunEvent.Pre`（由 [BallisticDamageHandler.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/combat/BallisticDamageHandler.java) 统一接管），确保玩家穿戴的防弹衣软衬/插板、头盔、面罩裂纹、弹痕贴花与 ComTac 枪声压限全链路原生生效。
- **任意枪包零崩溃兜底**：按阵营优先匹配当前加载的 TACZ 真实枪械 ID 与口径弹道；若玩家删除默认枪包或更换第三方枪包导致 ID 缺失，自动无缝回退至模组内置兜底枪械模型与标准弹道，保证开火与渲染永不崩溃或哑火。

### 外观建模与复用取舍原则
- **武装人形怪底衣与姿态修正**：沿用原版人形骨架，替换僵尸亮蓝短袖/紫裤子为做旧深色作训服与战术护具底衣，并修正僵尸双手水平僵直平举姿态为双手端枪瞄准/低姿持枪。
- **战损护具白名单复用与经济闭环**：僵尸按兵种与所属阵营白名单复用现有机甲/头盔模型（生成即带 **15%～45% 战损残耐久与半碎插板**，渲染层轻微压暗做旧），支持实战打裂面罩、打碎胸板；击杀后低概率掉落对应战损残装/残板（衔接铁砧分级维修）及对应口径弹药与投掷物，绝不白送满耐久神装冲垮工作台体系。
- **骷髅轻量专属伪装件**：严禁给细骨骷髅套穿厚重携板背心，改为通过 Blockbench MCP 独立精建轻量**破损吉利伪装披肩/兜帽**。
- **非人形特色怪独立建模**：非人形特色怪均在 Blockbench 中独立精建专属外形与可打断弱点。

### 5 种战术兵种规格
1. **T1–T2 武装僵尸步枪兵**：做旧作训服 + 老式钢盔（M1 / SSh-68 / GK80）+ 轻型胸挂（ALICE / Lifchik / 56 式），中距离 3 连短点射并带 `2.5s` 明显换弹空档。
2. **T3–T4 重甲僵尸突破手**：现代头盔或重盔（低概率装配受损面罩或泛暗绿光的故障单/双目 NVG）+ 贴身制式防弹衣（JPC / IBA / 6B45 / 19 式），冲锋枪/霰弹近距离压迫推进，携带 **1～2 颗限量真实投掷物**（闪光/破片/烟雾，投完即止）。
3. **吉利服骷髅狙击兵**：破损吉利伪装披肩/兜帽，远程架点锁敌；开火前强制释放 **`1.2s～1.8s` 红外激光瞄准线 + 镜片反光闪点（Glint）** 预警窗口，高穿甲慢射速，投掷烟雾弹可立即切断其视野锁定。
4. **C4 重装防爆苦力怕（纯军事工兵风）**：
   - 严禁沾染任何现实宗教、民族或服饰元素；
   - 外观为缩小版战术携板背心 + MOLLE 织带/扎带捆绑多块 M112 C4 塑胶炸药、闪烁红灯引信与铜色导爆索；
   - 胸甲极高抗弹，**头部无甲为精准爆头弱点**；精准击中胸口 C4 炸药块可直接提前引爆并连带炸翻周围敌怪；爆炸结算直连 [BlastDetonationEngine.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/BlastDetonationEngine.java)。
5. **战术投弹幻翼**：高空盘旋，俯冲前触发呼啸音效提示并向下空投 `ThrownGrenadeEntity`（闪光弹/烟雾弹/小型破片雷/燃烧弹）；挂弹可被玩家防空点射直接在半空打爆。

### 生成策略与破坏规则配置
- **分层生成（默认克制，体验可扩展）**：武装兵种默认以军事结构驻守为主，野外夜晚仅以极低概率生成巡逻小队或战术投弹幻翼；全部支持 [BastionConfig.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/BastionConfig.java) 开关与倍率调节（是否允许野外刷新、野外倍率、结构生成密度、怪物枪械伤害倍率）。
- **怪物与机关破坏隔离**：新增 `MOB_EXPLOSIVE_GRIEFING`（`INHERIT` / `NONE` / `TACTICAL` / `FULL`，默认 `INHERIT` 跟随 `BLAST_DESTRUCTION_MODE`，且自动尊重原版 `mobGriefing = false`）。

---

## 3. [M2] 防化反制小闭环、军械箱升级与多人领地兼容

- **手持化学侦检报警器**：Blockbench 精建手持终端，在主/副手执持扫描无色隐蔽毒气与未触发毒气喷口，距离越近蜂鸣越急促且指示灯跳转告警。
- **阿托品抗毒自动注射针**：Blockbench 精建 + 第一人称扎针动作动画，一键清除无色毒气肺部残留，替代“背一背包牛奶下地堡”。
- **工兵爆破箱（[OrdnanceCrateBlockEntity.java](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/src/main/java/com/taczbastion/blast/OrdnanceCrateBlockEntity.java)）升级**：兼容收纳与一键补给二期 C4、地雷、阔剑、破门条、绊雷与排爆钳，直接作为地堡军械库核心交互补给点。
- **第三方领地/保护模组事件兼容**：在现有原版出生点保护（`isUnderSpawnProtection`）基础上，补充可选 Forge `BlockEvent.BreakEvent` / `ExplosionEvent.Detonate` 校验钩子，支持 FTB Chunks、WorldGuard、Residence 等领地插件正常拦截爆破拆块与引燃。

---

## 4. [M3] 7 种军工防爆/机关方块与三阵营军事结构

### 7 种核心军工方块（以方块 Tag 对接爆破引擎 + 开放工作台安全屋合成）
通过 `tacz_bnb:bunker_blastproof` 与 `tacz_bnb:bunker_breachable` 方块 Tag 对接 `BlastDetonationEngine`，并开放合理成本工作台配方供玩家自建安全屋：
1. **`bunker_concrete`（钢筋防爆混凝土）**：地堡主承重墙与宝库外壳，高硬度、完全免疫普通手雷、C4 苦力怕及常规贴墙 C4。
2. **`bunker_concrete_hazard`（黄黑警示条纹防爆混凝土）**：用于门框、拐角与危险边界标识，同级抗爆。
3. **`bunker_breach_wall`（裂纹可破障混凝土墙）**：抗稿子硬挖与普通破片雷，**专吃 CQB 破门条（M11 / KZ-6 / PBC-18）及聚能重装药（DSZ-161 / M183）一发轰开**。
4. **`bunker_blast_door`（军用防爆气密门）**：抗徒手与手雷冲击，可通过地堡内部控制开关开启，或直接贴破门条强行破门突入。
5. **`bunker_bulletproof_glass`（重型防弹观察玻璃）**：可供通道内外互相观测；免疫普通手枪/冲锋枪弹与破片，高穿甲狙击连击或爆破可击穿震碎。
6. **`bunker_vent_grate`（金属通风格栅） & `bunker_gas_trap`（伪装毒气喷口）**：两者外观高度近似，但毒气喷口内藏黄铜气阀并可在触发前发出 `0.8s` 泄气预响（“咔嗒 + 嘶嘶”），释放无色隐蔽毒气；可被**化学侦检报警器**标出并由**排爆钳**安全拆除。
7. **`bunker_cage_light`（防爆笼式工业灯）**：悬挂于走廊顶部或墙面，**支持被枪弹直接打碎熄灭**，营造熄灯暗战、依赖 NVG 与导轨战术灯推进的实战氛围。

### 3 级三阵营主题 Jigsaw 军事结构
每座哨所或地堡生成时随机绑定 **US / RU / CN 三阵营之一**——建筑徽记涂装、驻守兵种装备制式与军械箱战利品全部按阵营成套匹配：
1. **T1–T2 荒野雷区 / 废弃检查站**：警示牌、铁丝网、半掩埋压发雷/跳雷（适配工兵铲探挖与排爆钳拆弹）、少量哨兵与军用补给。
2. **T2–T3 前沿军事哨所 / 瞭望塔**：塔顶部署骷髅狙击兵，入口与楼梯死角架设红外阔剑/绊雷，内藏中阶护具与补给箱。
3. **T3–T4 地下军事防空地堡 / 战备库**：
   - 抗 C4 防爆混凝土主墙 + 可破障薄弱墙/防爆气密门；
   - **墙背反挖墙 C4 陷阱**：捷径封堵易挖墙背面贴真实 `PlacedExplosiveEntity` C4，强行挖穿触发失支撑起爆（抗 C4 主墙保持完整并将超压反射回走廊）；
   - 红外阔剑（开 NVG 清晰可见激光束）、隐蔽毒气喷口、可打碎照明工业灯；
   - 深处军械库刷新高阶插板、四目/热融合夜视仪、特种爆破道具与扩展版工兵爆破箱。

### 收尾压测与兼容回归
- 多人高并发压力测试（多烟雾团 + 多燃烧池 + 武装怪群混战 + 连锁爆破）。
- 核心环境组合回归清单：`Forge 1.20.1 + TACZ 1.2.x + Curios 5.x + Embeddium + Oculus`。

---

## 5. 长期储备池（`0.3.0+`，暂不挤入 `0.2.0`）

延续 [HANDOVER.md 第 6 节](file:///g:/MC/MOD%20%20zhizuo/TACZ/tacz_armor_addon/HANDOVER.md#L134-L150) 中不纳入本轮的大系统：
- 完整战地创伤与医疗包体系（止血带、压缩绷带、IFAK / AI-2、肾上腺素/止痛针及流血/震荡机制）；
- CQB 轻重防弹防爆盾牌（观察窗裂纹、单手副武器联动）与沙袋/刀片铁丝网/反载具雷阵地工事；
- 独立 Curios 背部槽 3D 战术背包/无线电背囊与激光测距望远镜/微型侦察无人机。
