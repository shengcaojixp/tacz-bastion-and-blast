# TACZ: Bastion & Ordnance — Blast 战术投掷物系统设计契约

本文档为 `tacz_bastion`（Minecraft 1.20.1 / Forge 47.4）战术投掷物子系统的权威设计与跨模块接口契约。

---

## 1. 操控与三级携行抽取体系

### 键位与交互
| 操作 | 触发条件 | 行为 |
|---|---|---|
| **短按 `X`** | 按住 `< 220ms` 释放 | 快捷投掷（Quick-Throw）：收起当前主手枪械 → 按来源层级速度抽取选定投掷物 → 拉环高抛 → 抬回主手枪械 |
| **长按 `X`** | 按住 `>= 220ms` | 打开 `GrenadeRadialScreen` 战术投掷物轮盘，松开或左键选定默认快捷投掷物，右键关闭 |
| **手持左键按住** | 主手持 `GrenadeItem` | 进入高抛蓄力（`DRAW` → `PIN_PULL` → `HOLD_SAFE`），松开高抛 |
| **手持右键按住** | 主手持 `GrenadeItem` | 进入低抛滚雷蓄力，松开低抛 |
| **按住时按另一鼠标键 / `R`** | 处于 `HOLD_SAFE` | 提前放握片拉燃（进入 `COOKING`，弹出握片火花与音效，服务端权威倒计时，超时手中自爆） |
| **切槽取消** | `HOLD_SAFE` vs `COOKING` | `HOLD_SAFE` 安全插回保险；已进入 `COOKING`（握片弹出或拉火式）强制在脚边掉落活雷 |

### 三级携行抽取速度（`GrenadePouchBridge.SourceType`）
1. **Tier 1 — `CHEST_RIG_UTILITY` (`280ms`)**：已穿戴战术弹挂（`ChestRigItem`）后排副包/臀包格（`slot >= spec.magSlots()`）。
2. **Tier 2 — `CARRIER_POUCH` (`360ms`)**：已穿戴防弹衣（`PlateCarrierItem`）前胸携行袋（`PlateCarrierStorage.TAG_CARRIER_POUCH`）。
3. **Tier 3 — `INVENTORY` (`550ms`)**：玩家快捷栏、主背包、副手，以及防弹衣背部突击背包（`PlateCarrierStorage.TAG_CARRIER_BACKPACK`）。

---

## 2. 四类引信结构（`GrenadeSpec.FuseType`）

| 引信枚举 | 机制特征 | 适用型号 |
|---|---|---|
| `LEVER_SPOON` | 拔销后握片压紧可安全握持（`HOLD_SAFE`）；松开握片或离手开始倒计时，可主动预拉燃 | 美/俄/中现代无柄手雷、闪光、烟雾、铝热、白磷、催泪 |
| `PULL_FRICTION` | 拉弦/拉火管一旦拉响立即开始倒计时（拔销即进入 `COOKING`），无飞片 | `grenade_cn_type67`, `grenade_cn_type77_1`, `grenade_ru_rdg2b`, `grenade_ru_rdg2ch` |
| `IMPACT_HYBRID` | 双模碰炸/延时引信：离手满 `0.8s` 解除安全保险后触碰硬/软目标即爆，兜底 `3.6s` 定时起爆 | `grenade_ru_rgn`, `grenade_ru_rgo` |
| `IMPACT_GLASS` | 点燃布芯，触碰任意方块或实体立刻碎裂燃烧（`8.0s` 兜底） | `grenade_ru_molotov` |

---

## 3. 全 48 款战术投掷物清单（16 US + 16 RU + 16 CN）

### 美系 US（16）
| ID | 类别 | 等级 | 引信 | 核心参数 |
|---|---|---|---|---|
| `grenade_us_mk2` | `FRAG` | T1 | `LEVER_SPOON` | 4.5s / R7.5m / 超压12 / 破片42×2.2 |
| `grenade_us_m26a1` | `FRAG` | T1 | `LEVER_SPOON` | 4.2s / R7.8m / 超压13 / 破片48×2.25 |
| `grenade_us_m67` | `FRAG` | T2 | `LEVER_SPOON` | 4.2s / R8.5m / 超压14.5 / 破片58×2.4 |
| `grenade_us_mk3a2` | `OFFENSIVE` | T2 | `LEVER_SPOON` | 4.2s / R6.0m / 超压24 / 破片10×1.5 |
| `grenade_us_m111` | `OFFENSIVE` | T3 | `LEVER_SPOON` | 3.8s / R6.5m / 超压28 / 破片14×1.6 |
| `grenade_us_etmp` | `FRAG` | T4 | `LEVER_SPOON` | 3.8s / R9.5m / 超压20 / 破片76×2.7 |
| `grenade_us_m84` | `FLASH` | T2 | `LEVER_SPOON` | 1.8s / R11.0m / 致盲5.5s |
| `grenade_us_mk141` | `FLASH` | T3 | `LEVER_SPOON` | 1.6s / R13.0m / 致盲6.8s |
| `grenade_us_m7290` | `MULTI_FLASH` | T4 | `LEVER_SPOON` | 1.7s / R12.5m / 5连爆(间隔7t) |
| `grenade_us_m83` | `SMOKE` | T1 | `LEVER_SPOON` | 2.0s / R5.2m / 18s 白烟 |
| `grenade_us_m18_green` | `SMOKE` | T2 | `LEVER_SPOON` | 1.8s / R5.6m / 20s 绿烟 |
| `grenade_us_m18_red` | `SMOKE` | T2 | `LEVER_SPOON` | 1.8s / R5.6m / 20s 红烟 |
| `grenade_us_m106_ir` | `IR_SMOKE` | T4 | `LEVER_SPOON` | 1.2s / R6.4m / 22s 瞬爆+屏蔽热成像 |
| `grenade_us_an_m14` | `INCENDIARY` | T3 | `LEVER_SPOON` | 2.0s / R3.2m / 16s 铝热2.4×熔甲 |
| `grenade_us_m34_wp` | `WHITE_PHOSPHORUS` | T4 | `LEVER_SPOON` | 3.8s / 爆破+瞬爆白烟+燃烧池 |
| `grenade_us_m7a3_cs` | `TEAR_GAS` | T3 | `LEVER_SPOON` | 2.0s / R5.6m / 20s CS催泪 |

### 俄系 RU（16）
| ID | 类别 | 等级 | 引信 | 核心参数 |
|---|---|---|---|---|
| `grenade_ru_rg42` | `FRAG` | T1 | `LEVER_SPOON` | 3.8s / R7.0m / 超压13 / 破片40×2.15 |
| `grenade_ru_f1` | `FRAG` | T2 | `LEVER_SPOON` | 3.8s / R10.0m / 超压13.5 / 破片68×2.55 |
| `grenade_ru_rgd5` | `FRAG` | T2 | `LEVER_SPOON` | 3.6s / R8.0m / 超压14.5 / 破片54×2.35 |
| `grenade_ru_rgn` | `OFFENSIVE` | T3 | `IMPACT_HYBRID` | 0.8s解保/3.6s兜底 / R6.5m / 超压24 |
| `grenade_ru_rgo` | `FRAG` | T4 | `IMPACT_HYBRID` | 0.8s解保/3.6s兜底 / R9.2m / 破片72×2.65 |
| `grenade_ru_rg60tb` | `THERMOBARIC` | T4 | `LEVER_SPOON` | 3.8s / R8.5m / 超压36(温压穿甲) |
| `grenade_ru_zarya2` | `FLASH` | T2 | `LEVER_SPOON` | 2.0s / R11.5m / 致盲5.8s |
| `grenade_ru_zarya3` | `FLASH` | T3 | `LEVER_SPOON` | 1.7s / R13.5m / 致盲7.0s |
| `grenade_ru_fakel` | `MULTI_FLASH` | T4 | `LEVER_SPOON` | 1.8s / R12.5m / 5连爆(间隔7t) |
| `grenade_ru_rdg2b` | `SMOKE` | T1 | `PULL_FRICTION` | 1.8s / R5.4m / 19s 白烟 |
| `grenade_ru_rdg2ch` | `SMOKE` | T2 | `PULL_FRICTION` | 1.8s / R5.8m / 20s 浓黑烟 |
| `grenade_ru_rdgp` | `SMOKE` | T3 | `LEVER_SPOON` | 1.5s / R6.0m / 21s 快速发烟 |
| `grenade_ru_rdgu_ir` | `IR_SMOKE` | T4 | `LEVER_SPOON` | 1.2s / R6.5m / 22s 瞬爆+屏蔽热成像 |
| `grenade_ru_molotov` | `INCENDIARY` | T1 | `IMPACT_GLASS` | 触碰即碎 / R3.8m / 13s 汽油燃烧池 |
| `grenade_ru_zg1` | `INCENDIARY` | T3 | `LEVER_SPOON` | 2.2s / R3.4m / 16s 铝热2.3×熔甲 |
| `grenade_ru_cheryomukha6` | `TEAR_GAS` | T3 | `LEVER_SPOON` | 2.0s / R5.6m / 20s 催泪 |

### 中系 CN（16）
| ID | 类别 | 等级 | 引信 | 核心参数 |
|---|---|---|---|---|
| `grenade_cn_type67` | `FRAG` | T1 | `PULL_FRICTION` | 3.4s / R7.5m / 超压13.5 / 破片44×2.2 |
| `grenade_cn_type77_1` | `FRAG` | T2 | `PULL_FRICTION` | 3.3s / R8.0m / 超压14 / 破片52×2.35 |
| `grenade_cn_type82_2` | `FRAG` | T2 | `LEVER_SPOON` | 3.5s / R8.4m / 超压14.5 / 破片58×2.4 |
| `grenade_cn_type86` | `FRAG` | T3 | `LEVER_SPOON` | 3.4s / R9.0m / 超压15.5 / 破片68×2.55 |
| `grenade_cn_dss161` | `OFFENSIVE` | T3 | `LEVER_SPOON` | 3.5s / R6.5m / 超压28.5 / 破片16×1.65 |
| `grenade_cn_dsy151` | `THERMOBARIC` | T4 | `LEVER_SPOON` | 3.6s / R8.8m / 超压37(温压穿甲) |
| `grenade_cn_jz1` | `FLASH` | T2 | `LEVER_SPOON` | 1.9s / R11.2m / 致盲5.6s |
| `grenade_cn_dsb151` | `FLASH` | T3 | `LEVER_SPOON` | 1.6s / R13.4m / 致盲6.9s |
| `grenade_cn_fb9` | `MULTI_FLASH` | T4 | `LEVER_SPOON` | 1.7s / R12.8m / 5连爆(间隔7t) |
| `grenade_cn_type82_smoke` | `SMOKE` | T1 | `LEVER_SPOON` | 1.9s / R5.4m / 19s 白烟 |
| `grenade_cn_dsf161_orange` | `SMOKE` | T2 | `LEVER_SPOON` | 1.7s / R5.7m / 20s 橙烟 |
| `grenade_cn_dsf161_green` | `SMOKE` | T2 | `LEVER_SPOON` | 1.7s / R5.7m / 20s 绿烟 |
| `grenade_cn_ir_smoke` | `IR_SMOKE` | T4 | `LEVER_SPOON` | 1.2s / R6.5m / 22s 瞬爆+屏蔽热成像 |
| `grenade_cn_type62_inc` | `INCENDIARY` | T2 | `LEVER_SPOON` | 2.2s / R3.4m / 14s 燃烧1.5× |
| `grenade_cn_dsr161` | `INCENDIARY` | T4 | `LEVER_SPOON` | 2.0s / R3.6m / 17.5s 高能铝热2.6× |
| `grenade_cn_cs_riot` | `TEAR_GAS` | T3 | `LEVER_SPOON` | 1.9s / R5.6m / 20s 防暴催泪 |

---

## 4. `BlastDamageHandler` 集成契约

- 入口方法：
  ```java
  BlastDamageHandler.applyGrenadeBlast(
      LivingEntity victim, Vec3 blastCenter,
      @Nullable Entity owner, @Nullable Entity directEntity,
      float overpressureDmg, int shrapnelHits, float shrapnelDmgPerHit,
      boolean thermobaric
  );
  ```
- **单次聚合与防重入**：`ThrownGrenadeEntity` 先通过斐波那契球面破片射线（受 `ClipContext.Block.COLLIDER` 地形掩体遮挡）统计单目标命中的破片数并叠加距离/掩体衰减超压，再调用一次 `applyGrenadeBlast`；内部经 `ThreadLocal<BlastResult>` 守卫，防止 `victim.hurt(explosion)` 触发的 `LivingHurtEvent` 与 `BallisticDummyEntity.hurt` 二次减伤或重复磨损护甲。
- **护甲差异化防护**：
  - 破片减伤可达 `min(0.85, armorProt * 1.10)`；
  - 普通超压减伤 `armorProt * 0.60`；
  - 温压超压（`thermobaric = true`）绕射穿透至 `armorProt * 0.28`，并对防弹衣朝向侧软甲施加 `1.35×` 灼烧磨损。

---

## 5. 跨模块接口与本地化键契约

### 实体与网络接口
- `BlastItems.register(IEventBus)`, `BlastEntities.register(IEventBus)`, `BlastSounds.register(IEventBus)`
- `BlastNetwork.register(SimpleChannel channel, IntSupplier nextId)`
  - `C2SGrenadeActionPacket(byte action, boolean underhand, String grenadeId, int cookedTicks)`
  - `S2CGrenadeEffectPacket(byte effectType, double x, double y, double z, float intensity, float durationSec, int extraColorRgb)` → `BlastClientEffects.handleEffectPacket(...)`
  - `S2CPlayerGrenadePosePacket(int entityId, byte animState, String modelKey, boolean underhand)` → `GrenadeAnimController.handleRemotePose(...)`
- `TacticalSmokeCloudEntity.spawn(Level, double, double, double, GrenadeSpec)`
- `IncendiaryPoolEntity.spawn(Level, double, double, double, GrenadeSpec, @Nullable LivingEntity)`
- `GrenadeClientExtensions.apply(Consumer<IClientItemExtensions>)`

### 配置文件键（`BastionConfig`）
- `COMMON`: `BLAST_DESTRUCTION_MODE` (`TACTICAL` | `FULL` | `NONE`, default `TACTICAL`)
- `CLIENT`: `FLASHBANG_DARK_MODE` (default `false`), `TINNITUS_VOLUME_SCALE` (default `0.85`, range `0.0..1.0`)

### 物品 Tooltip 本地化键（供 `blast-audio` 对齐）
- 阵营：`tooltip.tacz_bastion.grenade.faction.{us,ru,cn}`
- 类别：`tooltip.tacz_bastion.grenade.category.{frag,offensive,thermobaric,flash,multi_flash,smoke,ir_smoke,incendiary,white_phosphorus,tear_gas}`
- 引信：`tooltip.tacz_bastion.grenade.fuse.{lever_spoon,pull_friction,impact_hybrid,impact_glass}`
- 引信行：`tooltip.tacz_bastion.grenade.fuse_timed` (`%s (%ss)`), `fuse_impact` (`%s (%ss / %ss)`), `fuse_glass` (`%s`)
- 数值行：`tooltip.tacz_bastion.grenade.stat.{blast,shrapnel,thermobaric,flash,multi_flash,smoke,ir_block,tear_gas,instant_burst,fire,thermite}`
- 操作提示：`tooltip.tacz_bastion.grenade.hint.{controls,quick_throw}`

---

## 6. Swarm 文件所有权表

| 角色 | 独占文件范围 |
|---|---|
| `blast-core` | `docs/BLAST_DESIGN.md`, `BastionConfig.java`, `BlastDamageHandler.java`, `blast/{GrenadeSpec,BlastSounds,BlastEntities,BlastItems,GrenadeItem,GrenadePouchBridge,BlastNetwork,GrenadeServerState,ThrownGrenadeEntity}.java` |
| `blast-fx` | `blast/{TacticalSmokeCloudEntity,IncendiaryPoolEntity}.java`, `client/blast/{BlastClientEffects,ThrownGrenadeRenderer,NoopEntityRenderer}.java`, `ComTacAudioHandler.java`, `GogglesEffectHandler.java`, `EnvgThermalRenderer.java`, `NvgPhosphorRenderer.java`, `nvg_phosphor.fsh` |
| `blast-anim` | `client/blast/{GrenadeAnimController,GrenadeClientExtensions,GrenadeInputHandler,GrenadeRadialScreen}.java`, `KeyboardHandlerMixin.java`, `HumanoidModelMixin.java`, `ClientForgeEvents.java` |
| `blast-audio` | 15× `sounds/*.ogg`, `sounds.json`, 48× `models/item/grenade_*.json`, `docs/BLAST_LANG_SNIPPET.json` |
| `blast-models` | 48× `models/bedrock/grenade_*.geo.json`, 48× `textures/model/grenade_*.png` |
| integrator | `TaczBastionMod.java`, `BastionNetwork.java`, `ClientSetup.java`, `TacticalGeoItemRenderer.java`, `BastionConfigScreen.java`, `lang/{zh_cn,en_us}.json` |
