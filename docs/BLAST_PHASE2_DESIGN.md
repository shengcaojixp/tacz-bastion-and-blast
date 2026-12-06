# TACZ: Bastion & Ordnance — Blast Phase 2（投掷物二期）设计契约

本文档为 `tacz_bastion`（Minecraft 1.20.1 / Forge 47.4）投掷物二期系统的权威设计规格与全量清单（共 **32 项**新物品 + 共享爆破引擎），与一期 [BLAST_DESIGN.md](BLAST_DESIGN.md) 完全兼容并共享护甲防破片、CS2 破烟、耳鸣压限与地形破坏分级底层。

---

## 1. 里程碑规划（共 32 项物品）

### Milestone 1：三系战术防毒面具、特种战术气雾弹与共享爆破引擎（7 项物品）

#### 1.1 三系战术防毒面具（`SLOT_VISOR`，可与夜视仪共存）
| 物品 ID | 阵营 | 定位 | 护甲/爆头/防破片 | 核心特性 |
|---|---|---|---|---|
| `helmet_mod_visor_gasmask_m50` | 美系 US | M50 联合勤务双罐战术防毒面具 | `+0.5` / `+3%` / `+6%` | 免疫催泪及全系刺激/窒息/毒素气雾；自带光学滤镜与防弹碎裂贴花；兼容高切头盔与 NVG 共存 |
| `helmet_mod_visor_gasmask_pmk4` | 俄系 RU | PMK-4 现代侧罐战术防毒面具 | `+0.5` / `+3%` / `+6%` | 同上（俄系制式全景眼窗视野） |
| `helmet_mod_visor_gasmask_fmj08` | 中系 CN | FMJ08 单罐军用战术防毒面具 | `+0.5` / `+3%` / `+6%` | 同上（中系制式双目防雾视窗视野） |

- 仅不可加装通用面罩的固定枢轴重盔（俄系重盔 / 中系重盔）与无面罩槽旧盔不可装；其余支持面罩槽位的现代模块化头盔均可在不摘除 NVG 的前提下同时装配防毒面具。

#### 1.2 四款战术气雾/腐蚀弹（并入 `GrenadeSpec` 与 `THROWABLES_TAB`）
| 物品 ID | 阵营 | 类别 | 等级 | 引信 | 核心机制 |
|---|---|---|---|---|---|
| `grenade_us_m96_tox` | 美系 US | `TOXIC_GAS` | T3 | `LEVER_SPOON` | **Tox-96 毒素气雾**：`R10.5m / 26s` 浓绿重型气雾；无防毒面具时造成持续 `POISON`、减速、剧烈咳嗽并可致死；普通风镜仅微弱减伤，**必须防毒面具完全免疫** |
| `grenade_ru_rgdk_riot` | 俄系 RU | `TOXIC_GAS` | T3 | `LEVER_SPOON` | **RGD-K 失能气雾**：`R10.5m / 24s` 芥黄强效防暴迷雾；导致严重晕眩（`CONFUSION`）、虚弱（`WEAKNESS`）、挖掘疲劳、强减速与咳嗽扰瞄；**防毒面具完全免疫** |
| `grenade_cn_df91_choke` | 中系 CN | `TOXIC_GAS` | T4 | `PULL_FRICTION` | **DF-91 速爆窒息弹**：`1.5s` 拉火瞬爆形成 `R9.5m / 20s` 青灰高密度窒息雾团；无防毒面具时引发视野压暗（`DARKNESS`）与高频窒息呛咳伤害；**防毒面具完全免疫** |
| `grenade_tactical_acid_mist` | 通用/US | `CORROSIVE_GAS` | T4 | `LEVER_SPOON` | **M102 酸蚀气雾腐液弹**：`R9.5m / 26s` 琥珀酸雾 + 地表 `R5.2m / 24s` 强酸腐蚀池（无明火）；气雾未戴面具会虚弱呛咳，地面酸池与酸雾会**持续腐蚀穿戴者防弹衣软衬、插板与头盔耐久** |

#### 1.3 共享爆破引擎 `BlastDetonationEngine`
为二期全部布设爆破物提供统一服务端权威爆破原语（全部自动接入 `BastionConfig.BLAST_DESTRUCTION_MODE`、`BlastDamageHandler`、`TacticalSmokeCloudEntity.applyBlastDispersion`、3D 激波与声景）：
- `detonateOmnidirectional(...)`：全向球形超压 + 三高度遮蔽破片射线 + 空爆支持 + 外圈气浪推力 + 周边雷械掀飞与贴脸殉爆通知；
- `detonateDirectionalCone(...)`：前向 3D 锥角定向破片扇区（背爆面极小安全泄压区，正面高密度破片穿墙遮挡结算）；
- `detonateBreachCharge(...)`：贴附面法线反向定向破障（`TACTICAL` 模式下破坏门/活板门/玻璃/木板及轻中质隔墙，保留容器方块实体与基岩/黑曜石）并向室内倾泻定向超压/可选震爆闪光。

---

### Milestone 2 & 3：阵地布设爆破物与战术排爆工具（25 项物品）

#### 2.1 遥控 C4 炸药包（6 项）
- **US**：`explosive_us_m112_c4`（标准粘附塑胶炸药块）、`explosive_us_m183_satchel`（重型爆破炸药包）
- **RU**：`explosive_ru_sz4_charge`（SZ-4 工程爆破装药）、`explosive_ru_uz3_thermobaric`（UZ-3 温压遥控装药，强穿甲超压）
- **CN**：`explosive_cn_type80_c4`（80 式军用塑胶爆破块）、`explosive_cn_dsz161_shaped`（DSZ-161 定向聚能爆破包）

#### 2.2 定向破片地雷“此面向敌”（6 项，支持 IR 红外激光 / 无线起爆双模）
- **US**：`mine_us_m18a1_claymore`（M18A1 阔剑地雷）、`mine_us_m18a2_wide`（M18A2 广角定向地雷）
- **RU**：`mine_ru_mon50`（MON-50 定向反步兵雷）、`mine_ru_mon90`（MON-90 重型远程定向雷）
- **CN**：`mine_cn_type66`（66 式定向破片地雷）、`mine_cn_glj08_smart`（GLJ-08 智能双模定向雷）

#### 2.3 压发与跳雷系列（6 项）
- **US**：`mine_us_m14_toe_popper`（M14 压发防步兵雷）、`mine_us_m16_bouncing`（M16 弹跳空爆破片雷，触发后抛升至 ~1.35m 黄金空爆高度起爆）
- **RU**：`mine_ru_pmn2`（PMN-2 压发雷）、`mine_ru_ozm72_bouncing`（OZM-72“女巫”弹跳破片雷）
- **CN**：`mine_cn_type72a`（72A 式塑料防步兵雷）、`mine_cn_type69_bouncing`（69 式抛射空爆雷）

#### 2.4 CQB 定向破门爆破条（3 项）
- **US**：`breach_us_m11_frame`（M11 门框速破爆破条）
- **RU**：`breach_ru_kz6_strip`（KZ-6 聚能破墙爆破条）
- **CN**：`breach_cn_pbc18_charge`（PBC-18 破门震爆复合装药，破障同时向室内释放震爆致盲锥）

#### 2.5 战术引爆与排爆工具（4 项）
- `tool_detonator_m57`：M57 捏发式无线起爆器（支持频道切换、单爆/齐爆）
- `tool_detonator_ru_pm4`：PM-4 工程电磁起爆器
- `tool_tripwire_kit`：通用绊雷套件（两点拉线部署，支持现场装填一期/二期任意 `GrenadeItem` 作为诡雷载荷）
- `tool_defuse_pliers`：战术排爆钳（安全剪断绊线并回收挂雷，或长按安全拆除并回收已布设 C4/阔剑/压发雷/破门条）

---

## 2. 二期核心交互与反制规则
1. **IR 红外触发线隐蔽与夜视仪反制**：阔剑地雷在红外激光模式下肉眼仅见极微弱发射窗红点，佩戴并开启任意有效夜视仪（NVG）时可见清晰激光束与照射落点。
2. **枪弹与爆破殉爆**：所有已布设实弹均拥有碰撞体积，可被枪弹击中或邻近爆炸触发连锁殉爆（接入 `SympatheticExplosive` 接口）。
3. **排爆回收**：使用 `tool_defuse_pliers` 剪断绊线可安全拆除诡雷并返还所挂载手雷；长按对准已部署爆炸物可安全退弹回收。
4. **跳雷黄金空爆**：`mine_*_bouncing` 触发后伴随抛射筒点火声垂直弹起至约 `1.35m` 高空执行黄金空爆破片覆盖，贴地匍匐或掩体后可大幅规避部分破片。
5. **破门条定向室内清理**：吸附门框或薄墙后仅向背面室内释放高强度破障与震爆冲击，贴靠侧操作员保持安全。
