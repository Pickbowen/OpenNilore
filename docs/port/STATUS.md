# 移植状态（Southside → OpenNilore）

最终状态：`gradlew build` **BUILD SUCCESSFUL** · 新代码**零注释** · 注册模块 **65 个**

## 口径

- **视觉层保持本地**：ClickGUI / HUD / Watermark / ArrayList / TargetHud / 主题 / 字体全走本地实现，未引入 `nanovg`、`oneconfig`、`HudValue`。
- **模块功能按 Southside**：本地原有模块逐个对齐；本地没有的模块**不新增**（先前新增的 73 个已全部删除）。
- **utils 类名保持本地，内部逻辑换成 Southside**。

## 最终落地

| 类别 | 内容 |
| --- | --- |
| 三件套覆盖 | `Aura`←KillAura（出刀时点、去射线门、四档旋转 + 灵敏度栅格量化、CPS 8–10）、`Velocity`←Velocity（恒持包、`1.9+` 分支、多目标去重）、`Criticals`（静态 mode、inventoryMenu 取剑） |
| 同义模块合并 | `AttackCrystal`←AutoCrystal、`AutoTools`←AutoTool、`ChestStealer`←Stealer、`InventoryCleaner`←InvManager、`AutoMLG`←AutoBucket、`SafeWalk`←Eagle |
| 既有模块对齐 | AutoHeal（Auto Refill）、Projectile（TNT 弹道）、ChestESP（Range）、ItemTags（合并半径/背景 alpha）、NameProtect（可配置替换名）、TimeChanger（Fast 加速）、AntiBots、AutoClicker、GhostHand、AntiFireball、FastPlace、KillSay、NoFall、Teams、FastWeb、NoJumpDelay、Glow、NoRender |
| utils 逻辑替换 | `RotationManager`（1443→721 行重写：四档原语、灵敏度量化、优先级仲裁、服务端旋转跟踪）、`Rotation`、`PacketUtils`、`ServerPacketManager`、`EnchantmentUtils`、`MovementUtils`、`MovementFreezeManager`、`InventoryUtils`、`BlockLookUtils`、`AimPointUtils` |
| utils 新增（Southside 有、本地无） | ChestTracker、BedTracker、ValuePair、MillisTimer、ElapsedTimer、NanoTimer、SmoothFloat、InterpolatedFloat、FrameTickAccumulator、BoxRaytraceUtils、BlockRaycastHelper、NbsSongParser、NoteBotSongLoader、NoteBlockTuner、HotbarItemFinder、HealthColorUtils、FakePlayerEntity、TimerSpeedManager 等 30 个 |
| 补丁钩子 | `BedTracker`/`ChestTracker` 事件注册；`Nilore` 的 `RotationManager` 双实例修正。（NoPush/HitBox/MotionCamera/KeepSprint 钩子随对应模块删除一并还原，工程回到原状） |

## 已验证等价、未改动

`TriggerBot`、`Sprint`、`Blink`、`Stuck`、`Scaffold`（本地高保真版）、`AutoCrystal` 逻辑（并入 AttackCrystal 前已逐行等价）、`PlayerMoveSimulator`、`ItemScoreUtils`、`SlotIndexMapper`、`SlotIndexRecord`、`MathRandomUtils`、`AttackTracker`、`ItemUseDispatcher`、`InteractionStateFlags`。

## 收尾补齐（本轮）

1. `LocalPlayerPatch#onUpdate`：补 `MovementUtils.countPrimary++`、`count--` 与 `cancel()` 跳过 super tick，时序与 Southside `EntityHooks.beforeLocalPlayerSuperTick` 一致；`@Inject` 在 void 方法的 BEFORE_INVOKE 上 cancel 生成的 POP+RETURN 与其等价，注入字符串未改。未启用模块时 tick 路径不变（`count` 唯一写入者无调用方，恒为 0）。
2. `RayTraceUtils.isIgnoredBlock`：补 `TallGrassBlock`（1.21.11 的 `TallGrassBlock extends VegetationBlock`，`instanceof BushBlock` 不覆盖），全部调用点（Scaffold/AutoMLG/Stuck/ScaffoldRotationUtils）已核对无冲突。
3. `NameTags`：补 `Hide Me`、`Show GodItem`、`Show Murder`、`Distance Scale`；`Hide Vanilla Name` 本地已有更彻底实现（`EntityRendererPatch` 置 `nameTag=null`）故跳过。`Show GodItem`/`Show Murder` 因对应模块已删，按 Southside 判定本体内联为无状态判定。

## 仍存在的有意差异

1. `Disabler` 保留本地深度适配版（`Grim BadPacketsA/B/D/F/P/W/Y`、`ACA FastSwitch/AimStep` 等，被 `ConnectionPatch`/`LocalPlayerPatch`/`ClientPacketListenerPatch`/`MinecraftPatch` 依赖），未按 Southside 重写；本地缺 Southside 的 `BadPacketsX`（Filter additional sprint commands）一项。
2. 本地 `InventoryUtils.isArmor/getToolScore` 保留本地更精确公式（`ItemAttributeModifiers` + `EnchantmentEffectComponents.DAMAGE`），Southside 简化式以重载并存。
3. `FullBright`/`ViewClip`/`MotionBlur`/`Scaffold` 保留本地更强实现（`Scaffold` 差异 8 条已在 `MAPPING.md`/子代理汇报中列明）。
4. 视觉皮肤类模块（Southside 的 ArrayList/TabGUI/Theme/ItemHud/PaperDoll/OldHitting 等 22 个）按约定不搬；本地 `HUD`/`Watermark`/`TargetHud`/`Scoreboard` 为其本地对应物。
5. Southside 的 `Targets` / `EntityTargetUtils` / `GodItemDetector` / `MurderFinder` 等模块本地不存在，相关判定在消费方内联。
6. Southside 的 `DiscordPresence`（需要 discord-ipc 协议栈）与 `ItemPhysics`（需要 item render-state 注入点）未移植；两者所在模块本地原本不存在。
