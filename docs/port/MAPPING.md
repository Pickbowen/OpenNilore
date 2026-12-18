# Southside → tech.nilore 移植映射表

- 参考源：`C:\Users\44237\Desktop\Southside-3.0.0-ShiftRecode-main\src\main\java\dev\southside`
- 本地目标：`C:\Users\44237\Desktop\OpenNilore-master\src\main\java\tech\nilore`
- 快照：`2026-12-13T15:2x+08:00`，本地工程正被多方并行写入（本次扫描期间 modules 98→101、events 46→57、utils 110→124）。凡本文写“本地无”的行，动手前用 glob 复查一次本地同名类；行号会漂移，类名与签名不会。
- 本文只做映射，不改任何 `.java`。

## 0. 结论先行（移植时最容易踩的 9 条）

1. **事件框架同源但不同 API**：Southside `EventBus#postEvent/postCancellableEvent`，本地 `EventManager#call(Event)`；Southside 用 `stage/phase` 字段表达 PRE/POST，本地用 `EventType` 构造参数。
2. **Southside 的 `Stage` 枚举在本地不存在**。凡带 `Stage`/`phase` 的 Southside 事件，本地一律拆成两个类或一个带 `EventType` 的类（见 §1.4）。
3. **`XEvent` = 本地 `EventMotion`**，字段几乎逐项对应，唯一缺口是 `horizontalCollision` 与 `rotationModified`（本地没有）。
4. **`ForwardEvent` = 本地 `EventMoveInput`**，但 Southside 的 8 个布尔量被压缩成 `forward/strafe` 两个 float，且本地事件不可取消。
5. **`ButtonEvent` → `EventMouseClick` 的 state 是反的**：本地 `state = (action == 0)`，即 true 表示松开。
6. **`SlowDownEvent` 语义从“取消”变成“带布尔值”**：Southside `isCancelled()` ⇒ 不减速；本地 `setSlowdown(false)` ⇒ 不减速。
7. **值系统整体换了宿主**：Southside 是 `cc.polyfrost.oneconfig` 的 `Config` 子类字段；本地是 `ValueBuilder.create(this, name)...build().getXxxValue()`，且本地没有 `NumberValue`（只有 `FloatValue`）、没有 `ColorValue`、没有 `KeyBindValue`。
8. **utils 只有 48/322 个类能按名字（精确 47 + 忽略大小写 1）对到本地**；高频的那批（RotationManager、PacketUtils、InventoryUtils、Rotation、RaytraceUtils）本地都有同名类，但**公开方法大量缺失**，直接调用会编译失败。
9. **模块分类 7→4**：`World/Player/Client` 全部落到本地 `Category.MISC` 与包 `modules/impl/misc`（与 `docs/port/CONTRACT.md` 一致）。

---

# 1. 事件映射

## 1.1 事件框架对照

| 项 | Southside | 本地 | 差异与转换 |
|---|---|---|---|
| 事件基类 | 无统一接口；可取消继承 `utils/CancellableEvent`（`isCancelled/setCancelled`） | `events/api/events/Event`（空接口）；可取消继承 `events/api/events/callables/EventCancellable`（`public boolean cancelled`） | 本地所有事件**必须 implements Event**，否则 `EventManager#call` 不认；Southside 的事件类不实现任何接口，移植时补 `implements Event` 或 `extends EventCancellable` |
| 订阅注解 | `dev.southside.event.EventTarget`：`@Target({TYPE, METHOD})`，`int priority() default 0` | `tech.nilore.events.api.EventTarget`：`@Target(METHOD)`，`byte value() default 2` | ①本地只能标方法；②本地是 `value()` 且为 byte，写法 `@EventTarget`（默认 2）或 `@EventTarget(3)`；Southside 的 `@EventTarget(priority = 10)` → 本地映射到 `Priority` 常量：`HIGHEST=4, HIGH=3, MEDIUM=2, LOW=1, LOWEST=0`，**数值越大越先执行**（两边排序方向一致：priority 降序、同优先级按注册先后） |
| 注册 | `EventBus#subscribe(obj)` / `subscribeTarget` / `subscribeStatic` / `subscribeListener`；类级 `@EventTarget` 可直接标在类上 | `EventManager#register(Object)`：反射扫描 `getDeclaredMethods()`，只看一个参数的 `@EventTarget` 方法 | 本地不支持类级注解、不支持静态订阅、不支持 lambda 监听器（Southside 的 `LambdaEventListener/IEventListener/ConsumerEventListener` 在本地无对应） |
| 派发 | `postEvent(obj)`（返回 Object）/ `postCancellable(icancellable)` / `dispatch(obj)` / `post(obj)` | `EventManager#call(Event)`（返回 Event） | 本地只有一种派发；Southside 的 `postCancellable` 返回值用于取回事件对象——本地 `call` 返回同一实例，可直接 `Event e = manager.call(new XEvent(...))` |
| 取消 | `CancellableEvent#isCancelled()/setCancelled(boolean)` | `EventCancellable#isCancelled()/setCancelled(boolean)`、字段 `cancelled` | 语义一致；本地无 `EventStoppable` 的等价——本地 `EventStoppable` 是独立抽象类（`stop()/isStopped()`），Southside 无 |
| 优先级常量 | 无（裸 int） | `events/api/types/Priority`（byte：HIGHEST..LOWEST）+ `VALUE_ARRAY` | 移植 Southside 的 `@EventTarget(priority = N)` 时按相对大小换算成 0..4 |
| 方向枚举 | `dev.southside.event.TransferOrigin {SEND, RECEIVE}` | `events/api/types/EventType {PRE, POST, SEND, RECEIVE, NAME, FOOTER, HEADER, TITLE, SUBTITLE, BLUR, BLUR_TARGETHUD, SHADOW, GLOW}` | 本地把“阶段”和“方向”合并进一个枚举；`TransferOrigin.SEND` ↔ `EventType.SEND`，`RECEIVE` ↔ `RECEIVE` |
| PRE/POST | `dev.southside.event.Stage {PRE, POST}` + `Stage.getStage(String)` + `setCount(int)` | **无对应枚举**；用 `EventType.PRE/POST` 或两个独立事件类 | 见 §1.4 |

## 1.2 42 个事件逐个映射

列说明：**等价**=`是`（字段/语义可直接搬）/`部分`（能对但缺字段）/`否`（本地无该类，需新写或改挂别的钩子）。`本地无` 表示 `events/api`、`events/impl` 里都没有承接者。

| # | Southside 事件 | 本地对应类 | Southside 字段/方法（语义） | 本地字段/方法 | 等价 | 转换注意点 |
|---|---|---|---|---|---|---|
| 1 | `MinecraftClientEvent`（空，Cancellable） | `EventClientTick`（`events/impl`） | 无字段。`CoreHooks#beforeHandleKeybinds` 在 `handleKeybinds` 前 `postCancellable`，取消后整段 keybinds 由 `noopHandleKeybinds` 顶替 | 无字段，`extends EventCancellable`。`MinecraftPatch#onBeforeHandleKeybinds` 在 `Minecraft.tick` 的 `BEFORE_INVOKE handleKeybinds` 处 `call` | 部分 | 取消语义不同：Southside 取消=不执行原 `handleKeybinds`（由 patch 顶替），本地 `EventClientTick` 的取消**没有任何副作用**，只作“每 tick 交互前”锚点（AutoClicker 从这里点击）。要复刻“禁 keybinds”必须自己接 `MinecraftPatch` |
| 2 | `PreTickEvent`（空，Cancellable） | `EventClick`（`events/impl`） | 无字段。`CoreHooks#beforeIsUsingItemInKeybinds` 在 `handleKeybinds` 内第一个 `isUsingItem` 前 post，返回 `isCancelled()` 作为“跳过 isUsingItem 分支” | 无字段，`extends EventCancellable`。`MinecraftPatch#onHandleKeybinds`（`BEFORE_INVOKE LocalPlayer/isUsingItem`，`slice startIndex=1, endIndex=1` = ordinal 0） | 部分 | 注入点完全相同；但本地 `EventClick` 被 `GhostHand`/`Scaffold`/`Helper`/`AttackCrystal` 当作“本 tick 右键”使用。移植 `PreTickEvent` 的订阅者（NoSlow/OldHitting 之类）时不要取消 `EventClick`，否则会连带压掉别人的右键 |
| 3 | `ForwardEvent`（Cancellable） | `EventMoveInput`（`events/impl`） | `forward,backward,left,right,sneak,jump,sprint,modified`（8×boolean）；`isX()/setX()`；构造 `(f,b,l,r,sneak,jump,sprint,modified)` | `forward,strafe`（float）、`jump,sneak`（boolean）、`sprint,modified`（boolean）、`sneakSlowDownMultiplier`（double）；`getForward/getStrafe/isJump/isSneak/isSprint/isModified`+setter；构造 `(float forward, float strafe, boolean jump, boolean sneak, double sneakSlowDownMultiplier)` | 部分 | ①四向布尔压成两轴：`forward=+1/-1`、`strafe=+1(右)/-1(左)`；②`setBackward(true)` → `setForward(-1f)`，`setLeft(true)` → `setStrafe(-1f)`；③**本地不可取消**，禁用输入用 `setForward(0)/setStrafe(0)`；④`modified` 语义一致：置 true 后 `KeyboardInputPatch` 不再跑 silent move-fix；⑤本地 `KeyboardInputPatch#onTick`（TAIL）会自己重建 keyPresses，Southside 是 `CoreHooks#onKeyboardInputTickTail`，一一对应 |
| 4 | `DirectionEvent`（Cancellable） | `EventPacket` / `EventGlobalPacket` / `EventPositionItem` | `direction(TransferOrigin)`、`packet(Packet)`、`clientConnection(Connection)`；`getDirection/getPacket/setPacket/getClientConnection`；`isValid() = direction==SEND` | `EventPacket(EventType, Packet<?>)`、`EventGlobalPacket(EventType, Packet<?>)`、`EventPositionItem(Packet<?>)`、`EventServerSetPosition(Packet<?>)`；均 `getPacket/setPacket` | 否 | ①方向用 `EventType.SEND/RECEIVE` 或“按类分家”表达，没有 `TransferOrigin`；②本地**没有 `Connection`/`PacketListener` 字段**，若模块读 `getClientConnection()` 要改成 `Minecraft.getInstance().getConnection().getConnection()`；③改包必须 `setPacket(...)` 写回，本地 patch 读回事件字段；④选类：出站普通包 `EventPacket(SEND,..)`，全量包 `EventGlobalPacket`，位置/物品包 `EventPositionItem` |
| 5 | `XEvent`（Cancellable） | `EventMotion`（`events/impl`） | `x,y,z(double)`、`yaw,pitch(float)`、`onGround,horizontalCollision,rotationModified,forceGroundPacket,forceFullPacket`、`phase(Stage)`；`getPhase/setPhase`、`setProgress(float)`（=改 yaw 且置 rotationModified）、`isRotationModified` | `type(EventType PRE/POST)`、`x,y,z`、`yaw,pitch`、`onGround`、`forceFullPacket`、`forceGroundPacket`；无 `horizontalCollision`、无 `rotationModified`、无 `phase` | 部分 | ①PRE/POST 用构造参数：`new EventMotion(EventType.PRE, x,y,z,yaw,pitch,onGround)`；②**取 yaw**：Southside `XEvent#getYaw()` ↔ 本地 `EventMotion#getYaw()`（同义，都是将发给服务端的朝向）；若拿到的是 `EventStrafe`（`Entity#getInputVector` 的 yaw 参数），要用 `EventStrafe#getYaw()`，两者不是同一个值：`EventMotion.yaw` 是包朝向、`EventStrafe.yaw` 是移动输入参考系；③`horizontalCollision` 本地无字段，本地 `sendPosition` 直接读 `player.horizontalCollision`，模块无法改写；④`setProgress(v)` 直接换成 `setYaw(v)`；⑤本地 `sendPosition` 被取消时只补发 `EventMotion(POST, yaw, pitch)` 后 return |
| 6 | `YEvent` | **不存在** | 目标任务清单里列了 `YEvent`，但 `event/events/` 下 42 个文件里没有它；Y 轴改写走 `XEvent#setY(double)` | — | — | 不要为 `YEvent` 建类；纵向坐标改 `EventMotion#setY` |
| 7 | `YawEvent`（非 Cancellable） | `EventJump`（`events/impl`） | `yaw`；`getYaw/setYaw`。`EntityHooks#onJumpFromGroundHead` 建实例存 `currentJumpEvent`，`modifyJumpYaw` 读取覆盖跳跃朝向 | `yaw`；`getYaw/setYaw`，`implements Event`（不可取消） | 是 | 同注入点（跳跃起跳头 + 起跳朝向改写）；本地 `LivingEntityPatch` 发 `EventJump`。注意 Southside 用静态 `currentJumpEvent` 串两次钩子，本地是构造即传值 |
| 8 | `JumpYawEvent` | `EventStrafe`（`events/impl`） | `yaw`；`getYaw/setYaw` | `yaw`；`getYaw/setYaw` | 是 | 同一注入点：`Entity#getInputVector`（Southside `redirectGetInputVector` ↔ 本地 `EntityPatch#onGetInputVector`，改写 `moveRelative` 的 yaw 实参）。本地把 `EventStrafe#getYaw()` set 回 `invocation.args()[2]` |
| 9 | `HandEvent`（Cancellable） | 无（最近：`EventUpdateHeldItem`） | `hand(InteractionHand)`、`itemStack(ItemStack)`；`getHand/getItemStack/setItemStack`。`RenderHooks` 在手部物品渲染前 post | `EventUpdateHeldItem(InteractionHand hand, ItemStack item)`：`getHand/getItem/setItem` | 否 | 本地字段叫 `item` 不是 `itemStack`；本地事件在 `ItemInHandRendererPatch` 内用于**替换渲染用物品**，Southside 是“渲染前可换 stack”。语义接近但注入点不同，按渲染路径移植时以本地 `EventUpdateHeldItem` 为准 |
| 10 | `CameraEvent` | 无 | `camera(Camera)`、`matrixStack(PoseStack)`、`tickDelta(float)`；`getCamera/getMatrixStack/getMatrix4f()`。`RenderHooks` 相机 setup 后 post | — | 否 | 本地无 Camera 事件；MotionCamera 之类需求要新写事件并挂相机钩子 |
| 11 | `DrawContextEvent` | `EventRender2D` | `drawContext(GuiGraphics)`、`tickDelta(float)`；`getDrawContext/getTickDelta` | `EventRender2D(PoseStack stack, GuiGraphics guiGraphics)`：`getStack/getGuiGraphics` | 部分 | `tickDelta` 本地不给（要就看 `Minecraft.getInstance().getDeltaTracker()`）；注入点：`GameRenderer#render` 内（`GameRendererPatch:140`）↔ `RenderHooks#onDrawContext` |
| 12 | `TransformationEvent`（Cancellable，单例） | 无 | `transformation(ItemTransform)`、`leftHanded(boolean)`、`matrixStack(PoseStack)`；静态 `getTransformationEvent(...)` 复用单例并 `setCancelled(false)` | — | 否 | 本地无；第一人称手部变换改写要新写 |
| 13 | `RenderStageEvent` | `EventRender`（POST）+ `EventRenderAfterWorld`；PRE 侧无 | `phase(Stage)`、`tickDelta(float)` | `EventRender(float renderPartialTicks, PoseStack pMatrixStack)`；`EventRenderAfterWorld` 无字段 | 部分 | Southside PRE 在 `GameRenderer#render` 头，本地**没有 PRE 锚点**；POST（`renderLevel` TAIL）本地连发 `EventRender(partialTicks=true 的 gameTimeDelta, stack)` + `EventRenderAfterWorld`（`GameRendererPatch:73-75`）。`tickDelta` 本地用 `getGameTimeDeltaPartialTick(true)`，Southside 用 `false`——需要完全对齐时用 `false` |
| 14 | `RenderStateEvent`（Cancellable，单例） | 无 | `renderState(ItemEntityRenderState)`、`matrixStack(PoseStack)`、`submitNodeCollector(SubmitNodeCollector)`、`light(int)`；静态 `getRenderStateEvent(...)` | — | 否 | 本地无；掉落物渲染状态替换要新写 |
| 15 | `EntityEvent`（Cancellable） | 无 | `entity(Entity)`、`phase(Stage)`；`NetworkHooks` 用 PRE/POST 包住客户端实体包处理 | — | 否 | 本地 `ClientPacketListenerPatch` 只有包事件，没有实体级 PRE/POST；需要新增 |
| 16 | `EntityAddEvent` | 无 | `entity`、`world(Level)`。`CoreHooks#onEntityAdd` 客户端实体加入 world 时 dispatch | — | 否 | 本地无（可近似用 `EventClientWorld` + 自己扫实体，但不是同一时点） |
| 17 | `EntityRemoveEvent` | 无 | `entity`、`removalReason(Entity.RemovalReason)`、`world` | — | 否 | 本地无 |
| 18 | `PlayerMoveEvent`（Cancellable） | 无 | `x,y,z(double)`；`getX/getY/getZ/setX/setY/setZ`。取消后 `EntityHooks#onLocalPlayerMove` 返回改后的 `Vec3` | — | 否 | 本地等价能力是 `MovementFreezeManager.active` + `EntityPatch#onMove` 直接 `callbackInfo.cancel()`（整段取消，**不能逐轴改写**）。要逐轴改写必须新写事件挂在 `Entity#move` HEAD 并读回 |
| 19 | `PlayerPreMoveEvent`（空，Cancellable） | 无 | 无字段 | — | 否 | 本地无 |
| 20 | `SlowDownEvent`（Cancellable） | `EventSlowdown` | 无字段；`isCancelled()` ⇒ 返回 false（不减速）。`EntityHooks#modifyIsUsingItemInModifyInput` | `slowdown(boolean)`；`isSlowdown/setSlowdown`；`implements Event`（**不可取消**）。`LocalPlayerPatch` 包 `isSlowDueToUsingItem` | 部分 | 语义转换：Southside `if (ev.isCancelled()) return false; else return orig;` → 本地 `event.setSlowdown(false)` 或直接 `return event.isSlowdown()` 且订阅者置 false |
| 21 | `FovMultiplierEvent`（Cancellable） | `EventUpdateFoV` | `fovMultiplier(float)`；`getFovMultiplier/setFovMultiplier`（另有别名 `setFovMultiplier2`） | `fov(float)`；`getFov/setFov`；`implements Event`（不可取消） | 是 | Southside 取消=不改 FOV；本地把 `setFov(原值)` 即可。注入点 `AbstractClientPlayer#getFieldOfViewModifier`（本地 `AbstractClientPlayerPatch:23`）↔ `EntityHooks#onGetFovModifierReturn` |
| 22 | `SprintingEvent`（Cancellable） | `EventSprinting` | `sprinting(boolean)`；`isSprinting/setSprinting`；取消=不发 sprint 包 | 同名同字段同语义，`extends EventCancellable` | 是 | 注入点相同：`sendIsSprinting`（本地 `LocalPlayerPatch#sendIsSprintingWithEvent`）↔ `EntityHooks#sendIsSprintingIfNeeded`。注意与本地 `EventSprint`（每 tick 无字段，`LocalPlayerPatch` 内发）区分：`EventSprint` 对应 Southside 的 `LocalPlayer.tick` 里那次 sprint 钩子 |
| 23 | `MessageEvent`（Cancellable） | `EventClientChat` | `message(String)`；`getMessage/setMessage`；取消=不发 | `message(String)`，**final**；只有 `getMessage()`；`extends EventCancellable`；由 `utils/EventWrapper#onClientChat` 从 NeoForge `ClientChatEvent` 转发 | 部分 | 本地**不能改消息**：`setMessage` 要改到 NeoForge 事件上（在 `EventWrapper` 内 `e.setMessage(...)`）。移植 Southside 里“改写聊天内容”的模块必须改这一层，或给本地事件加 setter |
| 24 | `KeyPressEvent` | 无独立类；由 `EventKey` 覆盖 | `keyCode(int)`；`getKeyCode`。仅 `action==1 && key!=-1 && mc.screen==null` 时发 | `EventKey(int key, boolean state)`：`getKey/isState`。`KeyboardHandlerPatch` 在 `keyPress` HEAD，只过滤 `key==-1` | 否 | 本地缺两层过滤：①没有 `mc.screen == null`；②没有“只按下”。要“按一次”请自己判 `isState()` 去重 |
| 25 | `KeyCodeEvent` | `EventKey` | `keyCode,scancode,action,modifiers`；`getKeyCode/getScancode/getAction/getModifiers` | `key(int)`、`state(boolean)`；`getKey/isState` | 否 | `scancode`、`modifiers` 本地丢弃；`action` 折算 `state = (action != 0)` |
| 26 | `ButtonEvent` | `EventMouseClick` | `button,action,modifiers`；`getButton/getAction/getModifiers` | `key(int)`、`state(boolean)`；`getKey/isState` | 否 | **state 取反**：`MouseHandlerPatch` 内 `new EventMouseClick(buttonInfo.button(), action == 0)`，即 `state=true` 对应 GLFW RELEASE(0)；Southside 直接传原始 action。`modifiers` 丢弃；注入点也不同（本地在 `KeyMapping.set` 之前） |
| 27 | `RightClickEvent`（Cancellable） | `EventRightClick` | 无字段；`utils/ItemUseDispatcher#performAction` 起始 | 无字段，`extends EventCancellable`；`utils/ItemUseDispatcher` 同一位置 | 是 | 直接对应，可取消跳过整次右键 |
| 28 | `ItemUseEvent`（Cancellable） | `EventItemUse` | `hand`、`itemStack`；`getHand/getItemStack` | `EventItemUse(InteractionHand, ItemStack stack)`：`getHand/getStack` | 是 | 字段名 `itemStack`→`stack`；取消=跳过该手 useItem，两边一致 |
| 29 | `StateEvent` | `EventRunTicks` | `state(Stage)`；`getState/setState`。`CoreHooks#onTickHead`（PRE，含 `TimerSpeedManager.setTimerSpeed(1f)`）、`onTickTail`（POST） | `EventRunTicks(EventType type)`：`getType` | 是 | `Stage.PRE/POST` → `EventType.PRE/POST`；注入点 `MinecraftPatch#onTick` HEAD / TAIL。注意 Southside PRE 里顺带重置 timer speed，本地在 `EventRunTicks` 派发前后没做，移植 `Timer` 类模块要自己补 |
| 30 | `PhaseEvent` | 无 | `phase(Stage)` | — | 否 | 本地无（framebuffer draw 前/后） |
| 31 | `ConnectionEvent`（Cancellable） | 无（拆成 `EventPacket`/`EventGlobalPacket`/`EventHandlePacket`/`EventServerPacket`） | `connection(Connection)`、`packetListener(PacketListener)`、`packet(Packet)`、`direction(TransferOrigin)` | 见 §1.2#4 | 否 | 本地没有握在“连接层”的事件，只有包级事件；`packetListener` 字段无处可取 |
| 32 | `CustomPayloadEvent` | 无 | `customPayload(CustomPacketPayload)`；`getCustomPayload` | — | 否 | 本地无；自定义 payload 拦截要新写 |
| 33 | `ServerJoinEvent`（单例） | 无 | 空类，`INSTANCE` | — | 否 | 本地无；可用 NeoForge `ClientPlayerNetworkEvent.LoggingIn` 或 `EventClientWorld` 近似 |
| 34 | `WorldJoinEvent`（单例） | `EventClientWorld` | 空类，`INSTANCE` | `EventClientWorld(ClientLevel level)`：`getLevel` | 部分 | 本地在 `Minecraft#updateLevelInEngines(ClientLevel)` HEAD 发（`MinecraftPatch`），**加入与换维度都发、断线不发**；Southside 是纯“进入世界”。`getLevel()` 是无参单例没有的额外能力 |
| 35 | `DisconnectEvent` | 无 | 空类 | — | 否 | 本地无；断线清理目前靠 `EventShutdown`（关游戏）与 `EventClientWorld`，都不是断线时点 |
| 36 | `ScreenEvent`（Cancellable） | 无 | `screen(Screen)`；取消=`Minecraft#setScreen` 不生效 | — | 否 | 本地无屏开事件；“禁止开某屏”要新写 |
| 37 | `EntityGlowEvent` | 无 | 空类；`EntityHooks#onMoveRelativeTail` 每 tick 发 | — | 否 | 本地无；Glow 模块本地走渲染钩子自己实现 |
| 38 | `BlockStateEvent`（Cancellable） | 无 | `blockState`、`world`、`blockPos`、`entity`；取消=`WebBlock#entityInside` 返回 true 效果 | — | 否 | 本地无。`EntityPatch#onMakeStuckInBlock` 发的是 `EventStuckInBlock(state, Vec3)`，**不是**同一件事（那是卡在方块里的速度乘数） |
| 39 | `CustomEvent` | 无 | 空 `final` 类；OneConfig 每 tick post | — | 否 | 本地无 OneConfig，不需要 |
| 40 | `ClientPlayerEntityEvent`（Cancellable） | `EventUpdate`（`events/impl`） | 空类；`LocalPlayer.tick` 内 `handleKeybinds` 前 post，取消后跳过该 tick 的按键处理 | 空类 `implements Event`；`LocalPlayerPatch#onUpdate`（`BEFORE_INVOKE AbstractClientPlayer/tick`，发完 `EventUpdate`+`EventSprint` 后调 `handleKeybinds`） | 部分 | 本地 `EventUpdate` 不可取消；取消语义需要自己接 patch。与 `EventSprint` 同点连发，别混用 |
| 41 | `ClientWorldEvent` | `EventClientWorld` | `clientWorld(ClientLevel)`；`getClientWorld` | `level(ClientLevel)`；`getLevel` | 是 | getter 名 `getClientWorld()` → `getLevel()` |
| 42 | `DisableRotationEvent` | `EventDisableRotation` | `disableRotation(boolean)`；`isDisableRotation/setDisableRotation`。Southside 由模块持有实例、RotationManager 读 | 同名同字段同语义，`extends EventCancellable`；由 `RotationManager#updateRotations` 在每 tick 旋转处理开始处 `call` | 是 | 本地是“每 tick 派发、监听者置位”，Southside 是“共享实例、随时改”；订阅者写法要从“改字段”改成 `@EventTarget public void onDisable(EventDisableRotation e){ e.setDisableRotation(true); }` |

## 1.3 Southside `@EventTarget` 与本地 `@EventTarget(byte priority)` 的差异

| 维度 | Southside | 本地 |
|---|---|---|
| 声明 | `@Retention(RUNTIME) @Target({TYPE, METHOD})`，`int priority() default 0` | `@Documented @Target(METHOD) @Retention(RUNTIME)`，`byte value() default 2` |
| 用法 | `@EventTarget` / `@EventTarget(priority = 5)` | `@EventTarget`（=2） / `@EventTarget(3)` |
| 数值方向 | 越大越先 | 越大越先（`Priority.HIGHEST=4`） |
| 排序 | `EventBus` 实现内部排序 | `EventManager#sortListValue`：`priority` 降序，再按注册序号升序（先注册先执行） |
| 约束 | 可标类（配合 `subscribeStatic`） | 只能标“恰好一个参数”的方法，且参数类型必须 `implements Event` |
| 移植换算 | `priority = 0` → 本地 `2`（默认 MEDIUM）；`>0` → `3/4`；`<0` → `1/0` | — |

## 1.4 `Stage` / `Phase` 在本地如何落地

本地**没有** `Stage` 枚举，也没有 `phase` 字段。三种落地方式，按 Southside 用法择一：

| Southside 形态 | 本地落地 | 涉及事件 |
|---|---|---|
| 同一事件类带 `Stage`，PRE/POST 各有字段差异（`XEvent`、`EntityEvent`） | 一个类 + 构造参数 `EventType`（本地 `EventMotion`、`EventRunTicks` 就是这么做的） | `XEvent`→`EventMotion(type)`；`StateEvent`→`EventRunTicks(type)` |
| 同一事件的 PRE/POST 只是锚点不同，payload 是 tickDelta 之类 | 拆成两个类（`EventRender` / `EventRenderAfterWorld`）或只保留一侧 | `RenderStageEvent` |
| 事件本身就是“阶段通知”（`PhaseEvent`） | 本地无；要就新建 | `PhaseEvent`、`EntityEvent.phase`、`RenderStateEvent` |

补充：`ClientTickEvent`（Southside 在 `utils/ClientTickEvent.java`，不在 42 个里）在 `beforeRenderTaskRun` 发、Cancellable——本地最近的是 `EventClientTick`，但锚点不同（本地是 `handleKeybinds` 前）。

## 1.5 本地有、Southside 没有的事件（反查表，移植时勿自作主张对号）

| 本地事件 | 说明 / 最近的 Southside 事件 |
|---|---|
| `EventAttack(Entity, EventType)` | 本地 `MultiPlayerGameModePatch` 攻击 POST；Southside 无事件，直接在模块里调 |
| `EventAttackSlowdown` | 本地 `PlayerPatch`；Southside 无 |
| `EventAttackYaw(float yaw)` | 本地 `PlayerPatch`；Southside 无（攻击朝向靠 `RotationManager`） |
| `EventClick` | 见 §1.2#2（=`PreTickEvent` 锚点） |
| `EventDestroyBlock(BlockPos, Direction)` | 本地 `MultiPlayerGameModePatch`；Southside 无 |
| `EventFallFlying(float pitch)` | 本地 `LivingEntityPatch`；Southside 无 |
| `EventGlobalPacket` / `EventHandlePacket` / `EventServerPacket` / `EventServerSetPosition` | 本地包层拆分类，对应 `DirectionEvent`/`ConnectionEvent` 的一部分 |
| `EventJump` / `EventStrafe` / `EventRayTrace` / `EventUseItemRayTrace` / `EventRotationAnimation` | 本地旋转/瞄准链路；Southside 用 `YawEvent`/`JumpYawEvent`/`RotationManager` 静态方法实现 |
| `EventRender` / `EventRender2D` / `EventRenderAfterWorld` / `EventRenderScoreboard` / `EventRenderTabOverlay` / `EventShader` | 本地渲染族；Southside 对应 `RenderStageEvent`/`DrawContextEvent` 的一部分，其余无 |
| `EventRespawn` / `EventShutdown` / `EventSprint` / `EventUpdate` | 本地生命周期；Southside 由 `StateEvent`/`ClientPlayerEntityEvent`/`MinecraftClientEvent` 覆盖 |
| `EventSetTitle` / `EventStuckInBlock` / `EventStayingOnGroundSurface` / `EventSlowdown` | 本地无 Southside 同名事件 |

---

# 2. 值系统映射

## 2.1 类型总表

| Southside 类 | 位置 | 本地对应 | 位置 | 备注 |
|---|---|---|---|---|
| `dev.southside.module.values.Value<V>` | `module/values/Value.java` | `tech.nilore.values.Value`（不含泛型） | `values/Value.java` | 本地 `Value` 无泛型、无 `getValue()`；靠 `getXxxValue()` 取子类型 |
| `BooleanValue` | `module/values/BooleanValue.java` | `BooleanValue` | `values/impl/BooleanValue.java` | 同名，语义等价 |
| `NumberValue extends Value<Number>` | `utils/NumberValue.java` | `FloatValue` | `values/impl/FloatValue.java` | **本地没有 `NumberValue`**，一律用 `FloatValue`（float，不再是 Number/double） |
| `IntegerValue` | `utils/IntegerValue.java` | 无 | — | 用 `FloatValue` + `setFloatStep(1)` 近似，或 `ModeValue` |
| `ModeValue extends Value<Integer>` | `utils/ModeValue.java` | `ModeValue`（`getCurrentValue()` 是下标 int） | `values/impl/ModeValue.java` | 同名不同签名，见 §2.2 |
| `StringValue extends Value<String>` | `utils/StringValue.java` | `StringValue` | `values/impl/StringValue.java` | 有坑，见 §2.4 |
| `ColorValue extends Value<OneColor>` | `utils/ColorValue.java`（11 处使用） | **无** | — | 本地无颜色值类型，也无 `OneColor`；见 §2.5 |
| `KeyBindValue extends Value<OneKeyBind>` | `utils/KeyBindValue.java` | **无** | — | 本地模块按键是 `Module#key`（int）+ `ModuleManager` 处理，不是值 |
| `CheckboxValue/ButtonValue/HeaderValue/InfoValue/PageValue/DualBooleanValue/HudValue` | `utils/` | **无** | — | oneconfig UI 元数据，本地 GUI 自绘，不需要 |
| `ValuePair<K,V>` | `utils/ValuePair.java` | **无** | — | 本地 `RotationManager.rotationRequests` 用 `record RotationRequest(Rotation rotation, int priority)` 代替；`utils/ValuePair` 目前已有同名类（见 §3.1），但 `RotationManager` 未使用 |
| `IOption` 接口 | `utils/IOption.java` | 无 | — | 本地无 |
| 容器/注册 | `Module extends cc.polyfrost.oneconfig.config.Config`，值字段由 oneconfig 反射收集 | `HasValue`（`values/HasValue.java`）+ `ValueManager`（`values/ValueManager.java`） | `Module extends HasValue`，`Value` 构造即自注册进 `ValueManager` | 本地注册是构造副作用，别在静态初始化里建值 |

## 2.2 API 对照

| 操作 | Southside | 本地 | 转换 |
|---|---|---|---|
| 声明布尔 | `new BooleanValue("Name", true)`；`(label, desc, def)`；`(label, desc, size, def)` | `ValueBuilder.create(this,"Name").setDefaultBooleanValue(true).build().getBooleanValue()` | size/desc 无对应 |
| 声明数值 | `new NumberValue("Name", value, min, max, increment)`；或 `(label, min, max, desc, instant, value)` | `.setDefaultFloatValue(..).setMinFloatValue(..).setMaxFloatValue(..).setFloatStep(..)` | 参数顺序不同：Southside **值是第 2 个**，本地是 `setDefaultFloatValue` |
| 声明模式 | `new ModeValue("Name", "Def", "A","B","C")`（按默认项字符串定位） | `.setModes("A","B","C").setDefaultModeIndex(i)` | 本地要写**下标**；默认项不是第 0 个时必须自己算 |
| 声明字符串 | `new StringValue(label, placeholder, secure, multiline, desc, size, def)` | `.setDefaultStringValue("...")` | placeholder/secure/multiline 无对应 |
| 取值（布尔） | `field.getValue()` → `Boolean` | `field.getCurrentValue()` → `boolean`，或直接 `field.currentValue`（public） | 自动拆箱，注意 null |
| 取值（数值） | `field.getValue().doubleValue()` / `field.getCurrentValue()`（double） | `field.getCurrentValue()`（**float**） | 需要 double 时显式转换；`getCurrentValueEx()` 同义 |
| 取值（模式） | `field.getValue()` → 下标；`field.getDisplayTextEx()` → 当前项名；`field.matches(s)` | `field.getCurrentValue()` → int；`field.getCurrentMode()` → String；`field.isCurrentMode(s)` | `matches()` → `isCurrentMode()`（都是忽略大小写比较） |
| 设值 | `field.setValue(v)`（`Value#performAction(V)`） | `field.setCurrentValue(v)` | 本地会触发 `update` 回调并在 `FloatValue` 内 clamp |
| 默认值 | `getDefaultValue()` | `getDefaultValue()` | 一致 |
| 范围 | `NumberValue#getMin()/getMax()`（float）、`getIncrement()`、`getStep()`（恒 0） | `FloatValue#getMinValue()/getMaxValue()/getStep()` | `increment` → `step`；`getStep()` 无意义 |
| 可见性 | oneconfig `this.addDependency(dependentLabel, controllerLabel)`（9 处使用） | `ValueBuilder#setVisibility(() -> cond)` | 见 §2.6 |
| 变更回调 | oneconfig `performAction` + `Config.performAction` 反射 | `ValueBuilder#setOnUpdate(v -> ...)` | 本地更直接 |
| 遍历某模块的值 | oneconfig 反射字段 | `ValueManager#getValuesByHasValue(hasValue)` | 本地按 key 过滤 |

## 2.3 三个完整等价片段

### (a) 布尔

```java
// Southside
public final BooleanValue breakBlocks = new BooleanValue("Break Blocks", true);
// 读
if (this.breakBlocks.getValue()) { ... }
// 写
this.breakBlocks.setValue(false);
```

```java
// 本地
private final BooleanValue breakBlocks = ValueBuilder.create(this, "Break Blocks")
        .setDefaultBooleanValue(true)
        .build()
        .getBooleanValue();
// 读
if (this.breakBlocks.getCurrentValue()) { ... }   // 或 this.breakBlocks.currentValue
// 写
this.breakBlocks.setCurrentValue(false);
```

### (b) 数值（带范围与步长）

```java
// Southside：new NumberValue(label, value, min, max, increment)
public final NumberValue range = new NumberValue("Range", 3.0, 1.0, 6.0, 0.1);
// 读
double r = this.range.getCurrentValue();
// 写
this.range.setValue(4.5);
```

```java
// 本地：值/范围/步长分四个 setter 给
private final FloatValue range = ValueBuilder.create(this, "Range")
        .setDefaultFloatValue(3.0F)
        .setMinFloatValue(1.0F)
        .setMaxFloatValue(6.0F)
        .setFloatStep(0.1F)
        .build()
        .getFloatValue();
// 读
float r = this.range.getCurrentValue();
// 写（内部 clamp 到 [1.0, 6.0]）
this.range.setCurrentValue(4.5F);
```

### (c) 模式

```java
// Southside：第二个参数是默认项字符串，下标由 indexOf 算出
public final ModeValue mode = new ModeValue("Mode", "Silent", "Silent", "Rotate", "None");
// 读
if (this.mode.matches("Silent")) { ... }
String shown = this.mode.getDisplayTextEx();
```

```java
// 本地：默认项用下标；"Silent" 是第 0 个
private final ModeValue mode = ValueBuilder.create(this, "Mode")
        .setModes("Silent", "Rotate", "None")
        .setDefaultModeIndex(0)
        .build()
        .getModeValue();
// 读
if (this.mode.isCurrentMode("Silent")) { ... }
String shown = this.mode.getCurrentMode();
```

### (d) 字符串

```java
// Southside
public final StringValue prefix = new StringValue("Prefix", "msg", false, false, "", 1, "gg");
String p = this.prefix.getValue();
```

```java
// 本地
private final StringValue prefix = ValueBuilder.create(this, "Prefix")
        .setDefaultStringValue("gg")
        .build()
        .getStringValue();
String p = this.prefix.getCurrentValue();   // 注意：构造后为 null，见 §2.4
```

## 2.4 值系统的坑（移植必看）

1. **本地 `StringValue` 构造不写 `currentValue`**：`values/impl/StringValue.java` 的构造函数只赋 `defaultValue`，`currentValue` 保持 `null`，直到第一次 `setCurrentValue`。Southside `getValue()` 直接返回默认串。读取字符串默认值的代码必须 `String v = sv.getCurrentValue() == null ? sv.getDefaultValue() : sv.getCurrentValue();`，或在 `onEnable` 里补一次 `setCurrentValue(defaultValue)`。
2. **`NumberValue` → `FloatValue` 是精度降级**：Southside 的 `Number` 可承载 double（如坐标范围 1e7），本地 float 会在 1e7 以上丢精度；`getStep()` 语义从“整数步进”变成“UI 步长 float”。
3. **本地 `FloatValue#setCurrentValue` 会 clamp**，Southside 的 `performAction` 不 clamp；移植依赖越界值的代码（如范围临时放大）行为会变。
4. **`ModeValue` 下标**：Southside 允许 `new ModeValue(label, options[], desc, size, defaultIndex)`，本地只能 `setModes + setDefaultModeIndex`；**默认项不是第 0 项时务必核对下标**（`TargetHUD` 这类 9 个选项的模块最易错）。
5. **本地 `ModeValue#getCurrentValue()` 返回 int**，Southside 返回 `Integer`；`==` 比较请用 `getCurrentValue() == i`，`switch` 也可直接用于 int，但不能用于 `String`——用 `getCurrentMode()` + `switch`。
6. **本地没有 `IntegerValue`**，Southside 用它表示“整数滑块”，落到 `FloatValue` 后 UI 会出现小数位，需要 `setFloatStep(1)` 并在读取处 `(int)`。
7. **本地值必须绑定到 `HasValue`**：`ValueBuilder.create(this, ...)` 的 `this` 必须是 `Module`/`HasValue` 子类，且 `initModule()` 里才 `registerHasValue(this)`。配置读写在 `configs/ConfigsManager`，与 oneconfig 的 JSON 结构不兼容——Southside 的配置键名/结构**不要**照搬。

## 2.5 ColorValue / 主题色在本地怎么办

- 本地**没有** `ColorValue`，也没有 `cc.polyfrost.oneconfig.config.core.OneColor`。
- 可用替代：
  - `tech.nilore.utils.Colors`（enum，`getColor(int r,int g,int b[,int a])` 等静态工具，返回 int ARGB）
  - `tech.nilore.utils.renderer.GradientTheme`（enum，`getColorAt(double position, float saturationScale, float brightnessScale)`、`fromName(String)`、`getNames()`）——客户端主题色渐变
  - `tech.nilore.visuals.VisualConfig` —— 全局视觉配置
- 移植建议：Southside 里 `ColorValue`（11 处使用）的**默认颜色**直接写成 `int` 常量或 `GradientTheme` 取值，把“可编辑颜色”降级为本地主题/硬编码；要做可配置颜色的模块，得先在本地新增 `ColorValue`（`ValueBuilder` 需要扩 `setDefaultColorValue`），或退化为 `StringValue` 存 hex + `Colors` 解析。

## 2.6 可见性 / 依赖写法对照

```java
// Southside（oneconfig）：在构造函数里声明依赖，参数是"被依赖值的 label"
this.addDependency(this.useBlink.getLabel(), this.old.getLabel());
```

```java
// 本地：直接挂在被控值的 builder 上
private final BooleanValue useBlink = ValueBuilder.create(this, "Use Blink")
        .setDefaultBooleanValue(false)
        .setVisibility(() -> this.old.isCurrentMode("Blink"))   // 依赖项在前，本值在后
        .build()
        .getBooleanValue();
```

注意方向：Southside `addDependency(dependent, controller)` 里的 label 是**字符串**，重命名值就会静默断链；本地是 lambda，编译期就能发现。

---

# 3. utils 映射

## 3.0 统计与读表方式

- Southside `dev/southside/utils`：**322** 个 `.java`（含子包 `misc/ movement/ network/ player/ render/ renderer/ rotation/ scaffold/ world/ heypixel/ freecookie/`）。
- 本地 `tech.nilore/utils`：扫描时 **124** 个 `.java`（子包 `math/ misc/ movement/ network/ render/ renderer/ renderer/text/ rotation/ scaffold/`）。
- 按类名精确匹配：**47** 个（其中 33 个公开签名完全一致）；仅忽略大小写与符号后才匹配：**1** 个；其余 **274 个无同名文件**。本地 utils 在本次扫描期间从 110 增长到 124 个文件（并行开发），因此这些数字是快照值。
- 子包路径不同（Southside `utils/render/xxx`、本地 `utils/renderer/xxx`；Southside `utils/rotation/Rotation`、本地 `utils/rotation/Rotation`），**以类名 + 签名比对为准，不要按包路径照搬**。
- 下表 3.2 是 322 行全量清单。“结论”列含义：`可直接用`=同名且公开签名完全一致；`需改写`=同名但签名有差（`S:` 仅 Southside 有 / `N:` 仅本地有）；`本地无…`=无同名类，括号里给出本地最接近的承载体系（不代表可直接替换）。
- 由于本地并行开发，行号与“本地无”可能滞后；**动手前用 glob 复查一次**。

## 3.1 高频引用类逐项（移植最先碰到的 21 个）

| Southside | 本地 | 同名 | 可用性 | 差异与改写要点 |
|---|---|---|---|---|
| `utils/RotationManager.java` | `utils/rotation/RotationManager.java` | 是 | 需改写 | 本地缺 Southside 的 57 个 public 成员，含 `setRotation(Rotation)`/`setRotationWithMoveFix`、`getRotationToBlockFace(BlockPos,Direction)`、`getRotationToPos(Vec3)`、`getRotationToEntity(Entity)`、`getBowRotationToEntity(Entity)`、`collectItems(AABB)`、`computePosition(BlockPos,Direction)`、`computeDistance(AABB)`、`getFloatList(...)`、`getVec2fMath`、`computeDouble(...)`、`getPositionRecord`、`getRotationRequests()`。本地独有 `requestRotation(Rotation,int)`、`requestRotationWithMoveFix(Rotation,int,MoveFixMode)`、`canOverridePriority(int)`、`recordServerRotation(float,float)`、`lastSentYaw(float)`、`currentSensitivity()`、`computeRotation(Vec3,Vec3,boolean)`、`getActiveRotation/getCurrentRotation/getServerRotation`、`updateRotations()`、`reset()`。**结构差异**：Southside `rotationRequests` 是 `List<ValuePair<Rotation,Integer>>`，本地是 `List<RotationRequest>`（`record RotationRequest(Rotation rotation, int priority)`）；Southside 共享静态 `DisableRotationEvent` 实例，本地改为每 tick 派发 `EventDisableRotation`；Southside `prevRotation` 本地无（用 `getServerRotation()`） |
| `utils/Rotation.java` | `utils/rotation/Rotation.java` | 是 | 需改写 | **字段可见性变了**：Southside `public float yaw/pitch`，本地 `yaw/pitch` 是包私有——包外必须 `getYaw()/getPitch()`，Southside 里成片的 `rot.yaw` 必须改写。本地无 `targetPosition/sourcePosition` 与 `setProgress(float)`（Southside 用它把 yaw/pitch 量化到 `1.2*(0.6p+0.2)^3` 的倍数）与构造 `(float,float,Vec3,Vec3)`；本地改用 `rotateToYaw/rotateToPitch`。本地独有 `apply()/toPlayer(Player)/onApply(Runnable)/onPost(Runnable)/freeze/distanceSq/task/postTask/updateRotation/fixedSensitivity/subtract/invert/toVec2f/getAngleTo/getDistanceSq` |
| `utils/PacketUtils.java` | `utils/PacketUtils.java` | 是 | 需改写 | 本地只有 4 个：`trackMovementPacket(Packet<?>)`、`sendPacket(Packet<?>)`、`sendSequencedPacket(PredictiveAction)`、`canDelay(Packet<?>)`。Southside 独有 `sendOrApplyPacket/sendOrApplyDirect/isImportantPacket(Packet)/getNetworkSide(Class<?>)/interactItemWithRotation(Rotation)/sendPacket(Packet)`——注意 Southside 签名是**裸 `Packet`**，本地是 `Packet<?>`，调用点泛型要改。本地没有 `interactItemWithRotation`：交互用 `utils/ItemUseDispatcher#pendingInteractRotation()` + `Disabler.isInteractWindowOpen()` 实现 |
| `utils/ServerPacketManager.java` | `utils/network/ServerPacketManager.java` | 是 | 需改写（极小） | 唯一差异：本地多 `handlePacket(Packet<?>, boolean)`；`clear()`/`performAction*()` 等队列方法两边一致 |
| `utils/MovementUtils.java` | `utils/MovementUtils.java` | 是 | 需改写 | 事件处理器签名：`onSprinting(SprintingEvent)` → `onSprinting(EventSprinting)`；`onState(StateEvent)` → `onState(EventRunTicks)`；`onDirection(DirectionEvent)` **本地无对应**（本地没有方向事件处理器，出站包统计需另接 `EventPacket`）。静态计数 `countValue/countData/countRef/value` 两边都有 |
| `utils/PlayerMoveSimulator.java` | `utils/PlayerMoveSimulator.java` | 是 | **可直接用** | 公开签名逐项一致 |
| `utils/BlinkUtils.java` | `utils/BlinkUtils.java` | 是 | 需改写 | 仅事件参数：`onState(StateEvent)` → `onState(EventRunTicks)` |
| `utils/BlockLookUtils.java` | `utils/scaffold/BlockLookUtils.java` | 是 | 需改写 | 只缺 `setConfigCache(Config[])`（oneconfig 反射缓存），删掉该调用即可，其余一致；注意包路径加了 `scaffold/` |
| `utils/RaytraceUtils.java` | `utils/RayTraceUtils.java` | **否（大小写不同）** | 需改写 | Southside 是 `RaytraceUtils`（小写 t），本地 `RayTraceUtils`——import 必须改。Southside 独有 14 个：`computePosition(float,float)`、`isBlockVisible(...)` 4 个重载、`isValid(Entity,Entity)`、`isValidEx(Entity,Entity)` 等；本地独有 20 个：`calculateIntercept(AABB,Vec3,Vec3)`、`calculateViewVector(float,float)`、`didHitBlockFace(...)` 4 个重载 等。**两边是不同 API 集，不是改名即可** |
| `utils/ItemScoreUtils.java` | `utils/ItemScoreUtils.java` | 是 | **可直接用** | 一致 |
| `utils/SlotIndexMapper.java` | `utils/SlotIndexMapper.java` | 是 | **可直接用** | 一致 |
| `utils/InventoryUtils.java` | `utils/InventoryUtils.java` | 是 | 需改写（大） | Southside 独有 43 个（`computeFloat(ItemStack)`/`computeFloatCustom`/`computeFloatDirect`/`computeFloatEx`/`computeFloatImpl`/`computeFloatSafe` 等打分族），本地独有 62 个（`findEmptySlot()`、`getArmorValue(ItemStack)`、`getAxeDamage(...)` 等取值族）。**两边几乎是两套 API**，逐模块按实际调用的方法名落表 |
| `utils/MillisTimer.java` | `utils/MillisTimer.java` | 是 | **可直接用** | 一致（含 `hasTimeElapsed/hasElapsed/getDurationMs/getElapsed/reset/lastTime`） |
| `utils/ValuePair.java` | `utils/ValuePair.java` | 是 | **可直接用** | 公开签名一致（`first/second` + getter/setter）。但本地 `RotationManager` 内部已改用 `record RotationRequest(Rotation,int)`，Southside 里对 `rotationRequests` 的 `ValuePair.getFirst/getSecond` 访问要改成 `.rotation()/.priority()` |
| `utils/NumberValue.java` | `values/impl/FloatValue.java` | 否 | 需改写 | 见 §2（本地无 `NumberValue`，double→float） |
| `utils/ModeValue.java` | `values/impl/ModeValue.java` | 是（不同包） | 需改写 | 见 §2.2/§2.4 |
| `module/values/BooleanValue.java` | `values/impl/BooleanValue.java` | 是（不同包） | 需改写 | 见 §2.3(a) |
| `utils/StringValue.java` | `values/impl/StringValue.java` | 是（不同包） | 需改写 | 见 §2.4 坑 1（`currentValue` 初始为 null） |
| `utils/ColorValue.java`＋`utils/OneConfigColors.java` | **无** | — | 需替代 | 见 §2.5（`utils/Colors`、`utils/renderer/GradientTheme`、`visuals/VisualConfig`） |
| `utils/ChatHelper.java` | `utils/ChatUtils.java` | 否（近名） | 需改写 | Southside **没有 `ChatUtils`**，对应的是 `ChatHelper`：`addMessage(String)`、`sendChatMessage(String)`。本地 `ChatUtils`：`addChatMessage(String)`、`addChatMessage(boolean, String)`、`component(Component)`。映射 `sendChatMessage(s)` → `addChatMessage(s)`；`addMessage(s)` 若原意“只本地显示”需用另一个重载（boolean 语义按本地实现确认） |
| `utils/misc/TimerUtil.java` | `utils/ElapsedTimer.java` / `utils/TickTimeHelper.java` / `utils/MillisTimer.java` | 否 | 需改写 | Southside `TimerUtil`：`getCurrentMS()`、`hasReached(double)`、`reset()`、`passed()`、`getTime()`、`delay(int)`。本地 `ElapsedTimer`：`getStartTime/setStartTime/reset/getElapsedMs/hasElapsed(long)`；`TickTimeHelper#delay(int)/delay(float)`；`MillisTimer` 同 §上。`delay(int)` → `TickTimeHelper#delay(int)`；`hasReached` → `MillisTimer#hasElapsed` |

**关于 `PacketUtil` / `MoveUtils` / `MathUtils` / `TimerUtil` 这几个常被提到的名字**：Southside 源码里**不存在** `PacketUtil`、`MoveUtils`、`MathUtils`、`ChatUtils` 这四个类（实际是 `PacketUtils`、`MovementUtils`、`MathClampUtils`/`MovementMathUtils`、`ChatHelper`）；本地则**都有** `PacketUtils`、`MoveUtils`、`MathUtils`、`ChatUtils`。按 Southside 名找本地会找不到，按本地名找 Southside 会找不到——以本表为准。

## 3.2 全量清单（322 行）

读表图例：`—` 表示该列无值（本地无同名类）。结论里的 `本地无对应实现` = “无同名类，且没有可直接替换的本地类”，绝大多数属于本地未移植的体系（oneconfig 配置/UI、nanovg 文字与 UI 控件、jello 运行时、音乐/歌单、Windows/Unix 进程集成）；若某行属于值系统，已单独标注 `../values/impl/…`（见 §2）。高频类的替代方案一律以 §3.1 为准。

| # | Southside（utils/ 下） | 本地（utils/ 下） | 类名相同 | 公开签名差异（S=仅 Southside 有 / N=仅本地有） | 结论 |
|---|---|---|---|---|---|
| 1 | AimPointUtils.java | rotation/AimPointUtils.java | 是 | S:computeRotation(AimPointUtils.Inner) / N:computeRotation(Inner) | 需改写（本地缺方法，调用会编译失败） |
| 2 | ArgbColorUtils.java | — | — | — | 本地无对应实现 |
| 3 | AssetHelper.java | — | — | — | 本地无对应实现 |
| 4 | AttackTracker.java | AttackTracker.java | 是 | S:onClientWorld(ClientWorldEvent) / N:onClientWorld(EventClientWorld) | 需改写（本地缺方法，调用会编译失败） |
| 5 | BasicButton.java | — | — | — | 本地无对应实现 |
| 6 | BasicElement.java | — | — | — | 本地无对应实现 |
| 7 | BedTracker.java | BedTracker.java | 是 | S:onClientWorld(ClientWorldEvent), onState(StateEvent) / N:onClientWorld(EventClientWorld), onTick(EventRunTicks) | 需改写（本地缺方法，调用会编译失败） |
| 8 | BlinkStutterCheck.java | — | — | — | 本地无对应实现 |
| 9 | BlinkUtils.java | BlinkUtils.java | 是 | S:onState(StateEvent) / N:onState(tech.nilore.events.impl.EventRunTicks) | 需改写（本地缺方法，调用会编译失败） |
| 10 | BlockBreakHelper.java | — | — | — | 本地无对应实现 |
| 11 | BlockLineTracker.java | — | — | — | 本地无对应实现 |
| 12 | BlockLookUtils.java | scaffold/BlockLookUtils.java | 是 | S:setConfigCache(Config[]) / N:— | 需改写（本地缺方法，调用会编译失败） |
| 13 | BlockPlaceFinder.java | — | — | — | 本地无对应实现 |
| 14 | BlockRaycastHelper.java | — | — | — | 本地无对应实现 |
| 15 | BlockRotationHelper.java | — | — | — | 本地无对应实现 |
| 16 | BlurConditionHelper.java | — | — | — | 本地无（同类能力：utils/renderer/* 的 GL/Shader/Framebuffer/GlowUtils/PostProcessRenderer） |
| 17 | BoundsCheckUtils.java | — | — | — | 本地无对应实现 |
| 18 | BoxMeshRenderer.java | — | — | — | 本地无（同类能力：utils/renderer/* 的 GL/Shader/Framebuffer/GlowUtils/PostProcessRenderer） |
| 19 | BoxRaytraceUtils.java | BoxRaytraceUtils.java | 是 | 一致 | 可直接用 |
| 20 | ButtonValue.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 21 | CancellableEvent.java | — | — | — | 本地无（事件框架在 events/api + events/impl） |
| 22 | CfgField.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 23 | CfgSection.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 24 | ChainedAnimation.java | — | — | — | 本地无（同类能力：utils/AnimationUtils、utils/SmoothAnimationTimer、utils/render/jello/animation/Easing） |
| 25 | ChatAnimationRenderer.java | — | — | — | 本地无（同类能力：utils/AnimationUtils、utils/SmoothAnimationTimer、utils/render/jello/animation/Easing） |
| 26 | ChatFormatCode.java | — | — | — | 本地无对应实现 |
| 27 | ChatHelper.java | — | — | — | 本地无对应实现 |
| 28 | ChatLineAnimation.java | — | — | — | 本地无（同类能力：utils/AnimationUtils、utils/SmoothAnimationTimer、utils/render/jello/animation/Easing） |
| 29 | CheckboxValue.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 30 | ChestOpenEvent.java | — | — | — | 本地无（事件框架在 events/api + events/impl） |
| 31 | ChestTracker.java | ChestTracker.java | 是 | S:onClientWorld(ClientWorldEvent), onDirection(DirectionEvent) / N:onClientWorld(EventClientWorld), onGlobalPacket(EventGlobalPacket) | 需改写（本地缺方法，调用会编译失败） |
| 32 | ClientBrandSpoofer.java | — | — | — | 本地无对应实现 |
| 33 | ClientPosArgumentType.java | — | — | — | 本地无对应实现 |
| 34 | ClientTickEvent.java | — | — | — | 本地无（事件框架在 events/api + events/impl） |
| 35 | ColorAnimation.java | — | — | — | 本地无（同类能力：utils/AnimationUtils、utils/SmoothAnimationTimer、utils/render/jello/animation/Easing） |
| 36 | ColorUtils.java | — | — | — | 本地无对应实现 |
| 37 | ColorValue.java | — | — | — | 本地无颜色值类型（无 `OneColor`）；用 `utils/Colors`、`utils/renderer/GradientTheme` 替代，见 §2.5 |
| 38 | ConfigButtonOption.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 39 | ConfigCheckboxOption.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 40 | ConfigColorOption.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 41 | ConfigCore.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 42 | ConfigDropdownOption.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 43 | ConfigDualOption.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 44 | ConfigField.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 45 | ConfigHeaderOption.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 46 | ConfigInfoOption.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 47 | ConfigKeyBindOption.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 48 | ConfigLoader.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 49 | ConfigNumberOption.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 50 | ConfigPageOption.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 51 | ConfigReflectionException.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 52 | ConfigSliderOption.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 53 | ConfigSwitchOption.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 54 | ConfigTextOption.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 55 | ConsumerEventListener.java | — | — | — | 本地无（事件框架在 events/api + events/impl） |
| 56 | CubicBezierAnimation.java | — | — | — | 本地无（同类能力：utils/AnimationUtils、utils/SmoothAnimationTimer、utils/render/jello/animation/Easing） |
| 57 | CustomPayloadHelper.java | — | — | — | 本地无对应实现 |
| 58 | DiscordUser.java | — | — | — | 本地无（音乐/标签页/系统集成相关） |
| 59 | DropdownButton.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 60 | DualBooleanValue.java | — | — | — | 本地无对应实现 |
| 61 | DummyAnimation.java | — | — | — | 本地无（同类能力：utils/AnimationUtils、utils/SmoothAnimationTimer、utils/render/jello/animation/Easing） |
| 62 | EaseInBackAnimation.java | — | — | — | 本地无（同类能力：utils/AnimationUtils、utils/SmoothAnimationTimer、utils/render/jello/animation/Easing） |
| 63 | EaseInOutCubicAnimation.java | — | — | — | 本地无（同类能力：utils/AnimationUtils、utils/SmoothAnimationTimer、utils/render/jello/animation/Easing） |
| 64 | EaseLinearCentered.java | — | — | — | 本地无（同类能力：utils/AnimationUtils、utils/SmoothAnimationTimer、utils/render/jello/animation/Easing） |
| 65 | EaseOutBackAnimation.java | — | — | — | 本地无（同类能力：utils/AnimationUtils、utils/SmoothAnimationTimer、utils/render/jello/animation/Easing） |
| 66 | EaseOutQuadAnimation.java | — | — | — | 本地无（同类能力：utils/AnimationUtils、utils/SmoothAnimationTimer、utils/render/jello/animation/Easing） |
| 67 | ElapsedTimer.java | ElapsedTimer.java | 是 | 一致 | 可直接用 |
| 68 | EnchantmentUtils.java | EnchantmentUtils.java | 是 | 一致 | 可直接用 |
| 69 | EntityDistanceUtils.java | — | — | — | 本地无对应实现 |
| 70 | EntityPositionHistory.java | — | — | — | 本地无对应实现 |
| 71 | EntityRenderBounds.java | — | — | — | 本地无（同类能力：utils/renderer/* 的 GL/Shader/Framebuffer/GlowUtils/PostProcessRenderer） |
| 72 | EntityTargetUtils.java | — | — | — | 本地无对应实现 |
| 73 | EnumArgumentType.java | — | — | — | 本地无对应实现 |
| 74 | EventPriority.java | — | — | — | 本地无（事件框架在 events/api + events/impl） |
| 75 | FabricPlatformImpl.java | — | — | — | 本地无（本地为 NeoForge 直接调用，无平台抽象层） |
| 76 | FakePlayerEntity.java | FakePlayerEntity.java | 是 | 一致 | 可直接用 |
| 77 | FastWebCheck.java | — | — | — | 本地无对应实现 |
| 78 | FontHelper.java | — | — | — | 本地无（文字渲染在 utils/renderer/text/*） |
| 79 | FontResourceLoader.java | — | — | — | 本地无（文字渲染在 utils/renderer/text/*） |
| 80 | FragmentShader.java | — | — | — | 本地无（同类能力：utils/renderer/* 的 GL/Shader/Framebuffer/GlowUtils/PostProcessRenderer） |
| 81 | FrameDelayTask.java | — | — | — | 本地无对应实现 |
| 82 | FrameTickAccumulator.java | FrameTickAccumulator.java | 是 | 一致 | 可直接用 |
| 83 | FrustumUtils.java | — | — | — | 本地无（同类能力：utils/renderer/* 的 GL/Shader/Framebuffer/GlowUtils/PostProcessRenderer） |
| 84 | FuzzySearchUtils.java | — | — | — | 本地无对应实现 |
| 85 | GLPlatformImpl.java | — | — | — | 本地无（同类能力：utils/renderer/* 的 GL/Shader/Framebuffer/GlowUtils/PostProcessRenderer） |
| 86 | GlStateNode.java | — | — | — | 本地无（同类能力：utils/renderer/* 的 GL/Shader/Framebuffer/GlowUtils/PostProcessRenderer） |
| 87 | GsonExclude.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 88 | GsonUtils.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 89 | GuiNotificationManager.java | — | — | — | 本地无（同类能力：modules/impl/render/targethud/*、render/HUD、ui/notification/*） |
| 90 | GuiPage.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 91 | GuiPlatformImpl.java | — | — | — | 本地无（本地为 NeoForge 直接调用，无平台抽象层） |
| 92 | GuiUtils.java | — | — | — | 本地无（同类能力：modules/impl/render/targethud/*、render/HUD、ui/notification/*） |
| 93 | HeadLookController.java | — | — | — | 本地无对应实现 |
| 94 | HeaderValue.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 95 | HealthColorUtils.java | HealthColorUtils.java | 是 | 一致 | 可直接用 |
| 96 | HeldItemAnimationGuard.java | — | — | — | 本地无（同类能力：utils/AnimationUtils、utils/SmoothAnimationTimer、utils/render/jello/animation/Easing） |
| 97 | HiddenItemsKit.java | — | — | — | 本地无对应实现 |
| 98 | HotbarItemFinder.java | HotbarItemFinder.java | 是 | 一致 | 可直接用 |
| 99 | HttpClientUtils.java | — | — | — | 本地无对应实现 |
| 100 | HudCore.java | — | — | — | 本地无（同类能力：modules/impl/render/targethud/*、render/HUD、ui/notification/*） |
| 101 | HudDragOffset.java | — | — | — | 本地无（同类能力：modules/impl/render/targethud/*、render/HUD、ui/notification/*） |
| 102 | HudNotification.java | — | — | — | 本地无（同类能力：modules/impl/render/targethud/*、render/HUD、ui/notification/*） |
| 103 | HudPosition.java | — | — | — | 本地无（同类能力：modules/impl/render/targethud/*、render/HUD、ui/notification/*） |
| 104 | HudSnapLine.java | — | — | — | 本地无（同类能力：modules/impl/render/targethud/*、render/HUD、ui/notification/*） |
| 105 | HudValue.java | — | — | — | 本地无（同类能力：modules/impl/render/targethud/*、render/HUD、ui/notification/*） |
| 106 | I18nPlatformImpl.java | — | — | — | 本地无（本地为 NeoForge 直接调用，无平台抽象层） |
| 107 | IASCompat.java | — | — | — | 本地无对应实现 |
| 108 | IBakedQuadVertices.java | — | — | — | 本地无（同类能力：utils/renderer/* 的 GL/Shader/Framebuffer/GlowUtils/PostProcessRenderer） |
| 109 | IBlurHandler.java | — | — | — | 本地无（同类能力：utils/renderer/* 的 GL/Shader/Framebuffer/GlowUtils/PostProcessRenderer） |
| 110 | IBlurScreen.java | — | — | — | 本地无（同类能力：utils/renderer/* 的 GL/Shader/Framebuffer/GlowUtils/PostProcessRenderer） |
| 111 | ICancellable.java | — | — | — | 本地无（事件框架在 events/api + events/impl） |
| 112 | IChatFeedback.java | — | — | — | 本地无对应实现 |
| 113 | IConfigMigrator.java | — | — | — | 本地无对应实现 |
| 114 | IEntityInterpolation.java | — | — | — | 本地无对应实现 |
| 115 | IEntityStateHolder.java | — | — | — | 本地无对应实现 |
| 116 | IEventListener.java | — | — | — | 本地无（事件框架在 events/api + events/impl） |
| 117 | IFocusableOption.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 118 | IGLPlatform.java | — | — | — | 本地无（本地为 NeoForge 直接调用，无平台抽象层） |
| 119 | IGameRendererExt.java | — | — | — | 本地无对应实现 |
| 120 | IGuiLifecycle.java | — | — | — | 本地无对应实现 |
| 121 | IGuiPlatform.java | — | — | — | 本地无（本地为 NeoForge 直接调用，无平台抽象层） |
| 122 | IHackerCheck.java | — | — | — | 本地无对应实现 |
| 123 | IHackerPlayerCheck.java | — | — | — | 本地无对应实现 |
| 124 | IHackerTickCheck.java | — | — | — | 本地无对应实现 |
| 125 | II18nPlatform.java | — | — | — | 本地无（本地为 NeoForge 直接调用，无平台抽象层） |
| 126 | IImeTextTarget.java | — | — | — | 本地无对应实现 |
| 127 | IIntegratedServerExt.java | — | — | — | 本地无对应实现 |
| 128 | IMinecraft.java | — | — | — | 本地无对应实现 |
| 129 | IMinecraftClientExt.java | — | — | — | 本地无对应实现 |
| 130 | IMousePlatform.java | — | — | — | 本地无（本地为 NeoForge 直接调用，无平台抽象层） |
| 131 | IMutableVec3d.java | — | — | — | 本地无对应实现 |
| 132 | IObjectFactory.java | — | — | — | 本地无对应实现 |
| 133 | IOption.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 134 | IPauseControlScreen.java | — | — | — | 本地无对应实现 |
| 135 | IPostPassUniforms.java | — | — | — | 本地无（同类能力：utils/renderer/* 的 GL/Shader/Framebuffer/GlowUtils/PostProcessRenderer） |
| 136 | ISerializable.java | — | — | — | 本地无对应实现 |
| 137 | IServerPlatform.java | — | — | — | 本地无（本地为 NeoForge 直接调用，无平台抽象层） |
| 138 | IShaderConsumer.java | — | — | — | 本地无（同类能力：utils/renderer/* 的 GL/Shader/Framebuffer/GlowUtils/PostProcessRenderer） |
| 139 | ISmoothInterpolator.java | — | — | — | 本地无对应实现 |
| 140 | IText.java | — | — | — | 本地无（文字渲染在 utils/renderer/text/*） |
| 141 | ITickCounterAccessor.java | — | — | — | 本地无对应实现 |
| 142 | ImageAsset.java | — | — | — | 本地无（文字渲染在 utils/renderer/text/*） |
| 143 | ImmutableVec3d.java | — | — | — | 本地无对应实现 |
| 144 | InfoValue.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 145 | InputHandler.java | — | — | — | 本地无对应实现 |
| 146 | IntHolder.java | — | — | — | 本地无对应实现 |
| 147 | IntegerValue.java | — | — | — | 本地无对应实现 |
| 148 | InteractionStateFlags.java | — | — | — | 本地无对应实现 |
| 149 | InternalConfig.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 150 | InterpolatedFloat.java | InterpolatedFloat.java | 是 | 一致 | 可直接用 |
| 151 | InventorySlotClassifier.java | — | — | — | 本地无对应实现 |
| 152 | InventoryUtils.java | InventoryUtils.java | 是 | S:computeFloat(ItemStack), computeFloatCustom(ItemStack), computeFloatDirect(ItemStack), computeFloatEx(ItemStack), computeFloatImpl(ItemStack), computeFloatSafe(ItemStack) …(+37) / N:findEmptyInventory(), findEmptySlot(), getAllItems(), getArmorValue(ItemStack), getAttributeValue(ItemStack,Holder<Attribute>,EquipmentSlot), getAxeDamage(ItemStack) …(+56) | 需改写（本地缺方法，调用会编译失败） |
| 153 | IsoDateDeserializer.java | — | — | — | 本地无对应实现 |
| 154 | ItemScoreUtils.java | ItemScoreUtils.java | 是 | 一致 | 可直接用 |
| 155 | ItemUseDispatcher.java | ItemUseDispatcher.java | 是 | S:— / N:applyInteractRotation(Player), forceInteractRotation(ServerboundUseItemPacket), pendingInteractRotation(), restoreInteractRotation(Player) | 需改写（本地多方法，签名不完全一致） |
| 156 | JsonConfigMigrator.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 157 | JsonParserUtils.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 158 | KeyBindHandler.java | — | — | — | 本地无对应实现 |
| 159 | KeyBindValue.java | — | — | — | 本地无对应实现 |
| 160 | KeyboardInputEvent.java | — | — | — | 本地无（事件框架在 events/api + events/impl） |
| 161 | LabColorGradient.java | — | — | — | 本地无对应实现 |
| 162 | LambdaEventListener.java | — | — | — | 本地无（事件框架在 events/api + events/impl） |
| 163 | LegacyTextRenderer.java | — | — | — | 本地无（文字渲染在 utils/renderer/text/*） |
| 164 | LinearAnimation.java | — | — | — | 本地无（同类能力：utils/AnimationUtils、utils/SmoothAnimationTimer、utils/render/jello/animation/Easing） |
| 165 | LinearOffsetAnimation.java | — | — | — | 本地无（同类能力：utils/AnimationUtils、utils/SmoothAnimationTimer、utils/render/jello/animation/Easing） |
| 166 | LoadedBlockEntityIterator.java | — | — | — | 本地无对应实现 |
| 167 | LoadedChunkIterator.java | — | — | — | 本地无对应实现 |
| 168 | LwjglManager.java | — | — | — | 本地无对应实现 |
| 169 | MathClampUtils.java | — | — | — | 本地无对应实现 |
| 170 | MathRandomUtils.java | MathRandomUtils.java | 是 | 一致 | 可直接用 |
| 171 | MillisTimer.java | MillisTimer.java | 是 | 一致 | 可直接用 |
| 172 | MinecraftAccess.java | — | — | — | 本地无对应实现 |
| 173 | MinecraftColorTable.java | — | — | — | 本地无对应实现 |
| 174 | MissHitResult.java | — | — | — | 本地无对应实现 |
| 175 | ModCard.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 176 | ModConfigPage.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 177 | ModData.java | — | — | — | 本地无对应实现 |
| 178 | ModeValue.java | ../values/impl/ModeValue.java | 是 | 不在 utils 下 | 需改写：`getValue()/getDisplayTextEx()/matches()` → `getCurrentValue()/getCurrentMode()/isCurrentMode()`，见 §2.2、§2.4 |
| 179 | ModelViewStack.java | — | — | — | 本地无对应实现 |
| 180 | ModsPage.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 181 | MousePlatformImpl.java | — | — | — | 本地无（本地为 NeoForge 直接调用，无平台抽象层） |
| 182 | MousePositionHelper.java | — | — | — | 本地无对应实现 |
| 183 | MovementFreezeManager.java | movement/MovementFreezeManager.java | 是 | S:onClientPlayerEntity(ClientPlayerEntityEvent), onEntityGlowEvent2(PlayerPreMoveEvent), onState(StateEvent), performAction(Vec3) / N:isValid(), onTick(EventRunTicks), onUpdate(EventUpdate) | 需改写（本地缺方法，调用会编译失败） |
| 184 | MovementInputState.java | — | — | — | 本地无对应实现 |
| 185 | MovementMathUtils.java | — | — | — | 本地无对应实现 |
| 186 | MovementUtils.java | MovementUtils.java | 是 | S:onDirection(DirectionEvent), onSprinting(SprintingEvent), onState(StateEvent) / N:onSprinting(EventSprinting), onState(EventRunTicks) | 需改写（本地缺方法，调用会编译失败） |
| 187 | MusicAudioPlayer.java | — | — | — | 本地无（音乐/标签页/系统集成相关） |
| 188 | MusicCoverCache.java | — | — | — | 本地无（音乐/标签页/系统集成相关） |
| 189 | MusicPlayerController.java | — | — | — | 本地无（音乐/标签页/系统集成相关） |
| 190 | MusicPlayerPage.java | — | — | — | 本地无（音乐/标签页/系统集成相关） |
| 191 | MutablePair.java | — | — | — | 本地无对应实现 |
| 192 | MutableVec3d.java | — | — | — | 本地无对应实现 |
| 193 | NanoFontManager.java | — | — | — | 本地无（文字渲染在 utils/renderer/text/*） |
| 194 | NanoSmoothFloat.java | — | — | — | 本地无（文字渲染在 utils/renderer/text/*） |
| 195 | NanoTimer.java | NanoTimer.java | 是 | 一致 | 可直接用 |
| 196 | NanoVGHelper.java | — | — | — | 本地无（文字渲染在 utils/renderer/text/*） |
| 197 | NanoVGImage.java | — | — | — | 本地无（文字渲染在 utils/renderer/text/*） |
| 198 | NanoVGTextWrapper.java | — | — | — | 本地无（文字渲染在 utils/renderer/text/*） |
| 199 | NativeBufferUtils.java | — | — | — | 本地无（同类能力：utils/renderer/* 的 GL/Shader/Framebuffer/GlowUtils/PostProcessRenderer） |
| 200 | NbsSongParser.java | — | — | — | 本地无（音乐/标签页/系统集成相关） |
| 201 | NetEaseMusicCrypto.java | — | — | — | 本地无（同类能力：utils/AnimationUtils、utils/SmoothAnimationTimer、utils/render/jello/animation/Easing） |
| 202 | NetworkReadyEvent.java | — | — | — | 本地无（事件框架在 events/api + events/impl） |
| 203 | NoLambdaFactoryException.java | — | — | — | 本地无（事件框架在 events/api + events/impl） |
| 204 | NoteBlockTuner.java | — | — | — | 本地无（音乐/标签页/系统集成相关） |
| 205 | NoteBotSongLoader.java | — | — | — | 本地无对应实现 |
| 206 | NumberValue.java | ../values/impl/FloatValue.java | 否 | 本地无 `NumberValue` | 需改写：`Number`/double → float，`getValue()/getCurrentValue()` → `getCurrentValue()`，见 §2.2、§2.4 |
| 207 | ObjectPool.java | — | — | — | 本地无对应实现 |
| 208 | OneConfigColors.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 209 | OneConfigCore.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 210 | OneConfigEventManager.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 211 | OneConfigFont.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 212 | OneConfigFonts.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 213 | OneConfigGui.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 214 | OneConfigIcon.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 215 | OneConfigImages.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 216 | OneConfigInitEvent.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 217 | OneConfigMultithreading.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 218 | OneConfigPlatform.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 219 | OneConfigScreen.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 220 | OneConfigStringUtils.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 221 | OneConfigSvgs.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 222 | OneConfigTextRenderer.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 223 | OneKeyBind.java | — | — | — | 本地无对应实现 |
| 224 | OptionCategory.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 225 | OptionPage.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 226 | OptionSubcategory.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 227 | OrbitEventBus.java | — | — | — | 本地无（事件框架在 events/api + events/impl） |
| 228 | PacketBlockBreaker.java | — | — | — | 本地无对应实现 |
| 229 | PacketDispatchHook.java | — | — | — | 本地无对应实现 |
| 230 | PacketSentEvent.java | — | — | — | 本地无（事件框架在 events/api + events/impl） |
| 231 | PacketUtils.java | PacketUtils.java | 是 | S:getNetworkSide(Class<?>), interactItemWithRotation(Rotation), isImportantPacket(Packet), sendOrApplyDirect(Packet), sendOrApplyPacket(Packet), sendPacket(Packet) …(+1) / N:canDelay(Packet<?>), sendPacket(Packet<?>) | 需改写（本地缺方法，调用会编译失败） |
| 232 | PageValue.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 233 | PaperDollHud.java | — | — | — | 本地无（同类能力：modules/impl/render/targethud/*、render/HUD、ui/notification/*） |
| 234 | Pathfinder.java | — | — | — | 本地无对应实现 |
| 235 | PingSpoofManager.java | — | — | — | 本地无对应实现 |
| 236 | PlayerMoveSimulator.java | PlayerMoveSimulator.java | 是 | 一致 | 可直接用 |
| 237 | PotionEffectsHud.java | — | — | — | 本地无（同类能力：modules/impl/render/targethud/*、render/HUD、ui/notification/*） |
| 238 | ProjectileSimulator.java | — | — | — | 本地无对应实现 |
| 239 | QueuedPacket.java | — | — | — | 本地无对应实现 |
| 240 | RainbowColorUtils.java | — | — | — | 本地无对应实现 |
| 241 | RaytraceUtils.java | RayTraceUtils.java | 否 | S:computePosition(float,float), isBlockVisible(Entity,Entity,Rotation,double,double), isBlockVisible(Level,Player,Rotation,Direction,BlockPos,boolean), isBlockVisible(Vec3,Vec3,BlockPos,Direction,Double), isValid(Entity,Entity), isValidEx(Entity,Entity) …(+8) / N:calculateIntercept(AABB,Vec3,Vec3), calculateViewVector(float,float), didHitBlockFace( Player,float,float,BlockPos,Direction,boolean,Predicate<BlockState>), didHitBlockFace( Rotation,BlockPos,Direction,boolean,Predicate<BlockState>), didHitBlockFace(Player,float,float,BlockPos,Direction,boolean), didHitBlockFace(Rotation,BlockPos,Direction,boolean) …(+14) | 需改写（本地缺方法，调用会编译失败）；类名大小写不同 |
| 242 | RenderConstants.java | — | — | — | 本地无（同类能力：utils/renderer/* 的 GL/Shader/Framebuffer/GlowUtils/PostProcessRenderer） |
| 243 | RenderContextHolder.java | — | — | — | 本地无（同类能力：utils/renderer/* 的 GL/Shader/Framebuffer/GlowUtils/PostProcessRenderer） |
| 244 | RenderDrawBuffer.java | — | — | — | 本地无（同类能力：utils/renderer/* 的 GL/Shader/Framebuffer/GlowUtils/PostProcessRenderer） |
| 245 | RenderTestHud.java | — | — | — | 本地无对应实现 |
| 246 | Rotation.java | rotation/Rotation.java | 是 | S:getSourcePosition(), getTargetPosition(), new(float,float,Vec3,Vec3), setProgress(float), setSourcePosition(Vec3), setTargetPosition(Vec3) / N:apply(), equals(Object), fixedSensitivity(Float), getAngleTo(Rotation), getDistanceSq(), getPostTask() …(+21) | 需改写（本地缺方法，调用会编译失败） |
| 247 | RotationManager.java | rotation/RotationManager.java | 是 | S:Entry(AABB,double), collectItems(AABB), collectItems(AABB,Direction,Vec3,float), computeDistance(AABB), computeDouble(double,double,double), computeDouble(float,double,double) …(+57) / N:RotationRequest(Rotation,int), computeRotation(net.minecraft.world.phys.Vec3,net.minecraft.world.phys.Vec3,boolean), currentSensitivity(), lastSentYaw(float), onAnimation(EventRotationAnimation), onAttack(EventAttackYaw) …(+11) | 需改写（本地缺方法，调用会编译失败） |
| 248 | RotationSnapCheck.java | — | — | — | 本地无对应实现 |
| 249 | ScissorHelper.java | — | — | — | 本地无（同类能力：utils/renderer/* 的 GL/Shader/Framebuffer/GlowUtils/PostProcessRenderer） |
| 250 | ScissorRect.java | — | — | — | 本地无（同类能力：utils/renderer/* 的 GL/Shader/Framebuffer/GlowUtils/PostProcessRenderer） |
| 251 | ScrollConstants.java | — | — | — | 本地无对应实现 |
| 252 | ServerPacketEvent.java | — | — | — | 本地无（事件框架在 events/api + events/impl） |
| 253 | ServerPacketManager.java | network/ServerPacketManager.java | 是 | S:— / N:handlePacket(Packet<?>,boolean) | 需改写（本地多方法，签名不完全一致） |
| 254 | ServerPlatformImpl.java | — | — | — | 本地无（本地为 NeoForge 直接调用，无平台抽象层） |
| 255 | SliderWidget.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 256 | SlotIndexMapper.java | SlotIndexMapper.java | 是 | 一致 | 可直接用 |
| 257 | SmoothEasing.java | — | — | — | 本地无（同类能力：utils/AnimationUtils、utils/SmoothAnimationTimer、utils/render/jello/animation/Easing） |
| 258 | SmoothFloat.java | SmoothFloat.java | 是 | 一致 | 可直接用 |
| 259 | SouthsideSounds.java | — | — | — | 本地无对应实现 |
| 260 | SpeedThresholdCheck.java | — | — | — | 本地无对应实现 |
| 261 | StateFlagHolder.java | — | — | — | 本地无对应实现 |
| 262 | StickerHud.java | — | — | — | 本地无（同类能力：modules/impl/render/targethud/*、render/HUD、ui/notification/*） |
| 263 | StringValue.java | ../values/impl/StringValue.java | 是 | 不在 utils 下 | 需改写：`currentValue` 构造后为 null（见 §2.4 坑 1），其余同义 |
| 264 | SvgAsset.java | — | — | — | 本地无（文字渲染在 utils/renderer/text/*） |
| 265 | SystemTrayHelper.java | — | — | — | 本地无（音乐/标签页/系统集成相关） |
| 266 | TargetHudBlockRate.java | — | — | — | 本地无（同类能力：modules/impl/render/targethud/*、render/HUD、ui/notification/*） |
| 267 | TargetHudCompact.java | — | — | — | 本地无（同类能力：modules/impl/render/targethud/*、render/HUD、ui/notification/*） |
| 268 | TargetHudLarge.java | — | — | — | 本地无（同类能力：modules/impl/render/targethud/*、render/HUD、ui/notification/*） |
| 269 | TargetHudModern.java | — | — | — | 本地无（同类能力：modules/impl/render/targethud/*、render/HUD、ui/notification/*） |
| 270 | TargetHudPill.java | — | — | — | 本地无（同类能力：modules/impl/render/targethud/*、render/HUD、ui/notification/*） |
| 271 | TargetHudRect.java | — | — | — | 本地无（同类能力：modules/impl/render/targethud/*、render/HUD、ui/notification/*） |
| 272 | TargetHudRounded.java | — | — | — | 本地无（同类能力：modules/impl/render/targethud/*、render/HUD、ui/notification/*） |
| 273 | TargetHudSimple.java | — | — | — | 本地无（同类能力：modules/impl/render/targethud/*、render/HUD、ui/notification/*） |
| 274 | TickDelayTask.java | — | — | — | 本地无对应实现 |
| 275 | TimerSpeedManager.java | TimerSpeedManager.java | 是 | 一致 | 可直接用 |
| 276 | ToastNotification.java | — | — | — | 本地无（同类能力：modules/impl/render/targethud/*、render/HUD、ui/notification/*） |
| 277 | TooltipRenderer.java | — | — | — | 本地无（同类能力：modules/impl/render/targethud/*、render/HUD、ui/notification/*） |
| 278 | TowerCheck.java | — | — | — | 本地无对应实现 |
| 279 | UiAnimation.java | — | — | — | 本地无（同类能力：utils/AnimationUtils、utils/SmoothAnimationTimer、utils/render/jello/animation/Easing） |
| 280 | UnixIpcConnection.java | — | — | — | 本地无（音乐/标签页/系统集成相关） |
| 281 | ValuePair.java | ValuePair.java | 是 | 一致 | 可直接用 |
| 282 | Vec2fMath.java | — | — | — | 本地无对应实现 |
| 283 | Vec3dMath.java | — | — | — | 本地无对应实现 |
| 284 | VertexShader.java | — | — | — | 本地无（同类能力：utils/renderer/* 的 GL/Shader/Framebuffer/GlowUtils/PostProcessRenderer） |
| 285 | VigilanceProperty.java | — | — | — | 本地无（本地配置体系：configs/ConfigsManager、LiveConfig、SavedConfigs） |
| 286 | VoidCheckUtils.java | — | — | — | 本地无对应实现 |
| 287 | Win32ImeBackend.java | — | — | — | 本地无（音乐/标签页/系统集成相关） |
| 288 | WinIpcConnection.java | — | — | — | 本地无（音乐/标签页/系统集成相关） |
| 289 | WindowMetrics.java | — | — | — | 本地无对应实现 |
| 290 | WingsFeatureRenderer.java | — | — | — | 本地无对应实现 |
| 291 | WorldBlockEntityUtils.java | — | — | — | 本地无对应实现 |
| 292 | WorldBoxRenderer.java | — | — | — | 本地无（同类能力：utils/renderer/* 的 GL/Shader/Framebuffer/GlowUtils/PostProcessRenderer） |
| 293 | WorldRendererAccessor.java | — | — | — | 本地无（同类能力：utils/renderer/* 的 GL/Shader/Framebuffer/GlowUtils/PostProcessRenderer） |
| 294 | WorldTimeController.java | — | — | — | 本地无对应实现 |
| 295 | YawSnapUtils.java | — | — | — | 本地无对应实现 |
| 296 | freecookie/FreeCookieAPI.java | — | — | — | 本地无对应实现 |
| 297 | heypixel/HeypixelViaversionItemTransfer.java | heypixel/HeypixelViaversionItemTransfer.java | 是 | 一致 | 可直接用 |
| 298 | heypixel/VIPList.java | — | — | — | 本地无对应实现 |
| 299 | math/RandomUtils.java | math/RandomUtils.java | 是 | 一致 | 可直接用 |
| 300 | misc/AIWalkController.java | — | — | — | 本地无对应实现 |
| 301 | misc/AdjustedYawRecord.java | misc/AdjustedYawRecord.java | 是 | 一致 | 可直接用 |
| 302 | misc/BezierUtil.java | misc/BezierUtil.java | 是 | 一致 | 可直接用 |
| 303 | misc/ModelRecord.java | misc/ModelRecord.java | 是 | 一致 | 可直接用 |
| 304 | misc/NotesRecord.java | misc/NotesRecord.java | 是 | 一致 | 可直接用 |
| 305 | misc/OpcodeRecord.java | — | — | — | 本地无对应实现 |
| 306 | misc/PointRecord.java | — | — | — | 本地无对应实现 |
| 307 | misc/PosRecord.java | misc/PosRecord.java | 是 | 一致 | 可直接用 |
| 308 | misc/PositionRecord.java | — | — | — | 本地无对应实现 |
| 309 | misc/REDType.java | misc/REDType.java | 是 | 一致 | 可直接用 |
| 310 | misc/SlotIndexRecord.java | misc/SlotIndexRecord.java | 是 | 一致 | 可直接用 |
| 311 | misc/StartRecord.java | misc/StartRecord.java | 是 | 一致 | 可直接用 |
| 312 | misc/TextRecord.java | misc/TextRecord.java | 是 | 一致 | 可直接用 |
| 313 | misc/TimerUtil.java | misc/TimerUtil.java | 是 | 一致 | 可直接用 |
| 314 | network/ProtectionUtils.java | network/ProtectionUtils.java | 是 | 一致 | 可直接用 |
| 315 | player/ReportUtils.java | — | — | — | 本地无对应实现 |
| 316 | render/MarkDrawer.java | — | — | — | 本地无对应实现 |
| 317 | render/WingsModel.java | render/WingsModel.java | 是 | 一致 | 可直接用 |
| 318 | render/jello/JelloBlur.java | — | — | — | 本地无 jello 运行时（仅 utils/render/jello/animation/Easing 存在） |
| 319 | render/jello/ShaderUtil.java | — | — | — | 本地无 jello 运行时（仅 utils/render/jello/animation/Easing 存在） |
| 320 | render/jello/animation/Easing.java | render/jello/animation/Easing.java | 是 | 一致 | 可直接用 |
| 321 | rotation/MoveFixMode.java | rotation/MoveFixMode.java | 是 | 一致 | 可直接用 |
| 322 | world/ProjectileUtil.java | — | — | — | 本地无对应实现 |

---

# 4. 模块清单映射

## 4.1 分类枚举映射（7 → 4）

本地 `modules/Category.java` 只有 `COMBAT / MOVEMENT / RENDER / MISC`。按 `docs/port/CONTRACT.md` 的统一约定：

| Southside 分类 | 模块数 | 本地枚举 | 本地包 | 备注 |
|---|---|---|---|---|
| `Combat` | 20 | `Category.COMBAT` | `modules/impl/combat` | 一一对应 |
| `Movement` | 16 | `Category.MOVEMENT` | `modules/impl/move` | 本地目录名是 **move**，不是 movement |
| `Render` | 40 | `Category.RENDER` | `modules/impl/render` | 一一对应 |
| `World` | 7 | `Category.MISC` | `modules/impl/misc` | 本地无 WORLD 枚举 |
| `Player` | 21 | `Category.MISC` | `modules/impl/misc` | 本地无 PLAYER 枚举 |
| `Misc` | 21 | `Category.MISC` | `modules/impl/misc` | 一一对应 |
| `Client` | 9 | `Category.MISC` | `modules/impl/misc` | 本地无 CLIENT 枚举；本地客户端类模块多数已并入 `render`（HUD/Watermark/TargetHud） |
| `world/sca/Line` | 1 | — | 辅助类，非模块 | 不注册，落到 `move/` 或 `misc/` 的工具子包 |

合计 Southside `module/impl` 下 **135 个 `.java` = 134 个模块 + 1 个辅助类（`world/sca/Line`）**。
本地 `modules/impl` 当前 **163 个 `.java`**：`combat/`25、`misc/`48、`move/`21、`render/`69（`render/` 含 `targethud/`、`watermark/`、`visuals/`、`arraylist/`、`projectiles/` 下的样式与辅助类，不是模块）。
Southside 分类的模块数按 `module/impl` 目录实测：Combat 20、Render 40、Misc 21、Player 21、Movement 16、Client 9、World 7。

## 4.2 已存在的跨分类/跨包不一致（不要按 Southside 的包照搬）

| Southside 模块 | Southside 分类 | 本地位置 | 差异类型 |
|---|---|---|---|
| `combat/AntiFireball` | Combat | `misc/AntiFireball` | 本地归 MISC |
| `combat/AutoCrystal` | Combat | `combat/AttackCrystal` | 类名不同，显示名 `CrystalAura` |
| `combat/KillAura` | Combat | `combat/Aura` | 类名不同，显示名 `KillAura` |
| `misc/AntiBot` | Misc | `combat/AntiBots` | 本地归 COMBAT |
| `player/Blink` | Player | `move/Blink` | 本地归 MOVEMENT |
| `player/Stuck` | Player | `move/Stuck` | 本地归 MOVEMENT |
| `player/GhostHand` | Player | `combat/GhostHand` | 本地归 COMBAT |
| `player/NoFall` | Player | `misc/NoFall` | 本地归 MISC |
| `world/Scaffold` | World | `move/Scaffold` | 本地归 MOVEMENT |
| `world/FastPlace` | World | `misc/FastPlace` | 本地归 MISC |
| `world/LightningTracker` | World | `misc/LightningTracker` | 本地归 MISC |
| `client/Watermark` | Client | `render/Watermark` | 本地归 RENDER |
| `render/Projectile` | Render | `render/Projectile`（显示名 `Projectiles`） | 显示名复数 |
| `render/ScoreBoard` | Render | `render/Scoreboard` | 大小写不同 |
| `render/ItemTag` | Render | `render/ItemTags` | 类名复数 |
| `render/TargetHUD` | Render | `render/TargetHud` | 大小写不同 |
| `render/OldHitting` | Render | `render/Animations` | 类名不同（旧版挥手动画） |
| `render/PotionEffects` | Render | `render/EffectDisplay` | 类名不同 |
| `render/WorldManager` | Render | `render/TimeChanger` | 类名不同（时间/天气） |
| `player/InvManager` | Player | `misc/InventoryCleaner`（显示名 `InventoryManager`） | 类名不同 |
| `player/Stealer` | Player | `misc/ChestStealer` | 类名不同 |
| `player/AutoBucket` | Player | `move/AutoMLG` | 类名不同（落地水/灭火） |
| `player/Eagle` | Player | `move/SafeWalk` | 类名不同（蹲边行走） |
| `combat/AutoRod` | Combat | `combat/AutoThrow` | 近义，非等价 |
| `combat/BowAimAssist` | Combat | `combat/AimAssist` | 近义，非等价 |
| `misc/AutoGApple` | Misc | `combat/AutoHeal` | 近义，非等价 |
| `client/MCF` | Client | `misc/ClientFriend` | 近义（中键加好友） |

## 4.3 本地显示名与类名不同的模块（按 Southside 的 `name` 字符串匹配时会踩到）

| 本地类 | `@ModuleInfo.name` |
|---|---|
| `combat/Aura` | `KillAura` |
| `combat/AttackCrystal` | `CrystalAura` |
| `render/Projectile` | `Projectiles` |
| `misc/InventoryCleaner` | `InventoryManager` |
| `misc/ItemTracker` | `EffectTags` |
| `render/TargetHud` | `TargetHud` |
| `render/ScoreboardSpoof` | `ServerNameSpoof` |
| `render/ClickGUIModule` | `ClickGUI` |

## 4.4 逐模块清单（135 行，按 Southside 路径排序）

“说明”列：`同名`=本地已有同名类且在对应包；`同名（分类/包不同）`=类名相同但本地落在别的分类/包；`人工判定`=按功能判定（含“本地无”与近义映射）。
| # | Southside（module/impl/…） | Southside 分类 | 本地（modules/impl/…） | 分类落点 | 说明 |
|---|---|---|---|---|---|
| 1 | client/ArrayList.java | Client | render/HUD（列表行由 render/arraylist/ArrayListRowRenderer 绘制） | MISC + misc/ | 人工判定 |
| 2 | client/ClientSettings.java | Client | 本地无（音效/通知开关散在 render/HUD 与 ui/notification） | MISC + misc/ | 人工判定 |
| 3 | client/MCF.java | Client | misc/ClientFriend | MISC + misc/ | 人工判定 |
| 4 | client/Notification.java | Client | 本地无（通知类是 ui/notification/Notification，非模块） | MISC + misc/ | 人工判定 |
| 5 | client/Renders.java | Client | 本地无（渲染开关分散在 render/* 各模块） | MISC + misc/ | 人工判定 |
| 6 | client/TabGUI.java | Client | 本地无 | MISC + misc/ |  |
| 7 | client/Targets.java | Client | 本地无（仅有朋友表 misc/ClientFriend，无敌方目标表） | MISC + misc/ | 人工判定 |
| 8 | client/Theme.java | Client | 本地无（主题在 visuals/VisualConfig） | MISC + misc/ | 人工判定 |
| 9 | client/Watermark.java | Client | render/Watermark.java | MISC + misc/ | 同名（分类/包不同） |
| 10 | combat/AntiFireball.java | Combat | misc/AntiFireball.java | COMBAT + combat/ | 同名（分类/包不同） |
| 11 | combat/AutoClicker.java | Combat | combat/AutoClicker.java | COMBAT + combat/ | 同名 |
| 12 | combat/AutoCrystal.java | Combat | combat/AttackCrystal | COMBAT + combat/ | 人工判定 |
| 13 | combat/AutoKnockBack.java | Combat | 本地无 | COMBAT + combat/ |  |
| 14 | combat/AutoRod.java | Combat | combat/AutoThrow（近义：投掷物自动使用） | COMBAT + combat/ | 人工判定 |
| 15 | combat/BackTrack.java | Combat | combat/BackTrack.java | COMBAT + combat/ | 同名 |
| 16 | combat/BalanceHitSelect.java | Combat | combat/BalanceHitSelect.java | COMBAT + combat/ | 同名 |
| 17 | combat/BedAura.java | Combat | combat/BedAura.java | COMBAT + combat/ | 同名 |
| 18 | combat/BowAimAssist.java | Combat | combat/AimAssist | COMBAT + combat/ | 人工判定 |
| 19 | combat/BowSpammer.java | Combat | combat/BowSpammer.java | COMBAT + combat/ | 同名 |
| 20 | combat/Criticals.java | Combat | combat/Criticals.java | COMBAT + combat/ | 同名 |
| 21 | combat/FeetCity.java | Combat | combat/FeetCity.java | COMBAT + combat/ | 同名 |
| 22 | combat/GrimFull.java | Combat | combat/GrimFull.java | COMBAT + combat/ | 同名 |
| 23 | combat/HitBox.java | Combat | combat/HitBox.java | COMBAT + combat/ | 同名 |
| 24 | combat/KBController.java | Combat | combat/KBController.java | COMBAT + combat/ | 同名 |
| 25 | combat/KillAura.java | Combat | combat/Aura | COMBAT + combat/ | 人工判定 |
| 26 | combat/SuperKnockBack.java | Combat | combat/SuperKnockBack.java | COMBAT + combat/ | 同名 |
| 27 | combat/TimerRange.java | Combat | combat/TimerRange.java | COMBAT + combat/ | 同名 |
| 28 | combat/TriggerBot.java | Combat | combat/TriggerBot.java | COMBAT + combat/ | 同名 |
| 29 | combat/Velocity.java | Combat | combat/Velocity.java | COMBAT + combat/ | 同名 |
| 30 | misc/AntiBot.java | Misc | combat/AntiBots（注意本地归 COMBAT） | MISC + misc/ | 人工判定 |
| 31 | misc/AntiExploit.java | Misc | misc/AntiExploit.java | MISC + misc/ | 同名 |
| 32 | misc/AntiNick.java | Misc | misc/AntiNick.java | MISC + misc/ | 同名 |
| 33 | misc/AntiStaff.java | Misc | misc/AntiStaff.java | MISC + misc/ | 同名 |
| 34 | misc/AutoGApple.java | Misc | combat/AutoHeal | MISC + misc/ | 人工判定 |
| 35 | misc/AutoPixelParty.java | Misc | misc/AutoPixelParty.java | MISC + misc/ | 同名 |
| 36 | misc/AutoPlay.java | Misc | misc/AutoPlay.java | MISC + misc/ | 同名 |
| 37 | misc/BedwarsHelper.java | Misc | misc/BedwarsHelper.java | MISC + misc/ | 同名 |
| 38 | misc/BlockHunter.java | Misc | misc/BlockHunter.java | MISC + misc/ | 同名 |
| 39 | misc/ChatBypass.java | Misc | misc/ChatBypass.java | MISC + misc/ | 同名 |
| 40 | misc/ClientSpoof.java | Misc | misc/ClientSpoof.java | MISC + misc/ | 同名 |
| 41 | misc/Disabler.java | Misc | misc/Disabler.java | MISC + misc/ | 同名 |
| 42 | misc/DiscordPresence.java | Misc | 本地无 | MISC + misc/ |  |
| 43 | misc/FakeLag.java | Misc | 本地无（与 move/Blink 机制接近但语义不同） | MISC + misc/ | 人工判定 |
| 44 | misc/FuckOffHand.java | Misc | misc/FuckOffHand.java | MISC + misc/ | 同名 |
| 45 | misc/GodItemDetector.java | Misc | misc/GodItemDetector.java | MISC + misc/ | 同名 |
| 46 | misc/HackerDetector.java | Misc | misc/HackerDetector.java | MISC + misc/ | 同名 |
| 47 | misc/KillSay.java | Misc | misc/KillSay.java | MISC + misc/ | 同名 |
| 48 | misc/MatchingBypass.java | Misc | misc/MatchingBypass.java | MISC + misc/ | 同名 |
| 49 | misc/MurderFinder.java | Misc | misc/MurderFinder.java | MISC + misc/ | 同名 |
| 50 | misc/Teams.java | Misc | misc/Teams.java | MISC + misc/ | 同名 |
| 51 | movement/FastWeb.java | Movement | move/FastWeb.java | MOVEMENT + move/ | 同名（分类/包不同） |
| 52 | movement/Flight.java | Movement | move/Flight.java | MOVEMENT + move/ | 同名（分类/包不同） |
| 53 | movement/GrimFly.java | Movement | move/GrimFly.java | MOVEMENT + move/ | 同名（分类/包不同） |
| 54 | movement/InventoryMove.java | Movement | move/InventoryMove.java | MOVEMENT + move/ | 同名（分类/包不同） |
| 55 | movement/KeepSprint.java | Movement | 本地无（无模块；EventSprinting 提供等价钩子） | MOVEMENT + move/ | 人工判定 |
| 56 | movement/LongJump.java | Movement | move/LongJump.java | MOVEMENT + move/ | 同名（分类/包不同） |
| 57 | movement/LongJump2.java | Movement | move/LongJump2.java | MOVEMENT + move/ | 同名（分类/包不同） |
| 58 | movement/NoJumpDelay.java | Movement | move/NoJumpDelay.java | MOVEMENT + move/ | 同名（分类/包不同） |
| 59 | movement/NoPush.java | Movement | move/NoPush.java | MOVEMENT + move/ | 同名（分类/包不同） |
| 60 | movement/NoSlow.java | Movement | move/NoSlow.java | MOVEMENT + move/ | 同名（分类/包不同） |
| 61 | movement/Speed.java | Movement | move/Speed.java | MOVEMENT + move/ | 同名（分类/包不同） |
| 62 | movement/Spider.java | Movement | move/Spider.java | MOVEMENT + move/ | 同名（分类/包不同） |
| 63 | movement/Sprint.java | Movement | move/Sprint.java | MOVEMENT + move/ | 同名（分类/包不同） |
| 64 | movement/StrafeFix.java | Movement | 本地无（无模块；EventStrafe + MoveFixMode 提供钩子） | MOVEMENT + move/ | 人工判定 |
| 65 | movement/TP2Bed.java | Movement | move/TP2Bed.java | MOVEMENT + move/ | 同名（分类/包不同） |
| 66 | movement/Timer.java | Movement | 本地无 | MOVEMENT + move/ |  |
| 67 | player/AntiVoid.java | Player | misc/AntiVoid.java | MISC + misc/ | 同名（分类/包不同） |
| 68 | player/AntiWeb.java | Player | misc/AntiWeb.java | MISC + misc/ | 同名（分类/包不同） |
| 69 | player/AutoBucket.java | Player | move/AutoMLG | MISC + misc/ | 人工判定 |
| 70 | player/AutoOffhand.java | Player | misc/AutoOffhand.java | MISC + misc/ | 同名（分类/包不同） |
| 71 | player/AutoPot.java | Player | misc/AutoPot.java | MISC + misc/ | 同名（分类/包不同） |
| 72 | player/AutoSoup.java | Player | misc/AutoSoup.java | MISC + misc/ | 同名（分类/包不同） |
| 73 | player/AutoTool.java | Player | misc/AutoTool.java | MISC + misc/ | 同名（分类/包不同） |
| 74 | player/AutoTotem.java | Player | misc/AutoTotem.java | MISC + misc/ | 同名（分类/包不同） |
| 75 | player/AutoTrap.java | Player | misc/AutoTrap.java | MISC + misc/ | 同名（分类/包不同） |
| 76 | player/Blink.java | Player | move/Blink.java | MISC + misc/ | 同名（分类/包不同） |
| 77 | player/BlockIn.java | Player | misc/BlockIn.java | MISC + misc/ | 同名（分类/包不同） |
| 78 | player/Eagle.java | Player | move/SafeWalk | MISC + misc/ | 人工判定 |
| 79 | player/GhostHand.java | Player | combat/GhostHand.java | MISC + misc/ | 同名（分类/包不同） |
| 80 | player/HealthBypass.java | Player | misc/HealthBypass.java | MISC + misc/ | 同名（分类/包不同） |
| 81 | player/InvManager.java | Player | misc/InventoryCleaner | MISC + misc/ | 人工判定 |
| 82 | player/KeyPearl.java | Player | misc/KeyPearl.java | MISC + misc/ | 同名（分类/包不同） |
| 83 | player/NoFall.java | Player | misc/NoFall.java | MISC + misc/ | 同名（分类/包不同） |
| 84 | player/NoteBot.java | Player | 本地无 | MISC + misc/ |  |
| 85 | player/QuickbarManager.java | Player | misc/QuickbarManager.java | MISC + misc/ | 同名（分类/包不同） |
| 86 | player/Stealer.java | Player | misc/ChestStealer | MISC + misc/ | 人工判定 |
| 87 | player/Stuck.java | Player | move/Stuck.java | MISC + misc/ | 同名（分类/包不同） |
| 88 | render/BedShow.java | Render | render/BedShow.java | RENDER + render/ | 同名 |
| 89 | render/BrokenClouds.java | Render | 本地无 | RENDER + render/ |  |
| 90 | render/Chatting.java | Render | 本地无 | RENDER + render/ |  |
| 91 | render/ChestESP.java | Render | render/ChestESP.java | RENDER + render/ | 同名 |
| 92 | render/Compass.java | Render | render/Compass.java | RENDER + render/ | 同名 |
| 93 | render/CriticalParticle.java | Render | render/CriticalParticle.java | RENDER + render/ | 同名 |
| 94 | render/CustomFOV.java | Render | render/CustomFOV.java | RENDER + render/ | 同名 |
| 95 | render/Detector.java | Render | 本地无 | RENDER + render/ |  |
| 96 | render/ESP2D.java | Render | render/ESP2D.java | RENDER + render/ | 同名 |
| 97 | render/FakerVSBin.java | Render | 本地无 | RENDER + render/ |  |
| 98 | render/FullBright.java | Render | render/FullBright.java | RENDER + render/ | 同名 |
| 99 | render/Glow.java | Render | render/Glow.java | RENDER + render/ | 同名 |
| 100 | render/HUD.java | Render | render/HUD.java | RENDER + render/ | 同名 |
| 101 | render/InventoryHUD.java | Render | 本地无 | RENDER + render/ |  |
| 102 | render/IronESP.java | Render | render/IronESP.java | RENDER + render/ | 同名 |
| 103 | render/Item2D.java | Render | 本地无 | RENDER + render/ |  |
| 104 | render/ItemHighlight.java | Render | render/ItemHighlight.java | RENDER + render/ | 同名 |
| 105 | render/ItemHud.java | Render | 本地无 | RENDER + render/ |  |
| 106 | render/ItemPhysics.java | Render | 本地无 | RENDER + render/ |  |
| 107 | render/ItemTag.java | Render | render/ItemTags | RENDER + render/ | 人工判定 |
| 108 | render/KillEffect.java | Render | render/KillEffect.java | RENDER + render/ | 同名 |
| 109 | render/LineBreakFormattor.java | Render | 本地无 | RENDER + render/ |  |
| 110 | render/MotionBlur.java | Render | render/MotionBlur.java | RENDER + render/ | 同名 |
| 111 | render/MotionCamera.java | Render | render/MotionCamera.java | RENDER + render/ | 同名 |
| 112 | render/NameProtect.java | Render | render/NameProtect.java | RENDER + render/ | 同名 |
| 113 | render/NameTags.java | Render | render/NameTags.java | RENDER + render/ | 同名 |
| 114 | render/NoRender.java | Render | render/NoRender.java | RENDER + render/ | 同名 |
| 115 | render/OldHitting.java | Render | render/Animations | RENDER + render/ | 人工判定 |
| 116 | render/PaperDoll.java | Render | 本地无 | RENDER + render/ |  |
| 117 | render/PlayerAppearance.java | Render | 本地无 | RENDER + render/ |  |
| 118 | render/PotionEffects.java | Render | render/EffectDisplay | RENDER + render/ | 人工判定 |
| 119 | render/Projectile.java | Render | render/Projectile.java | RENDER + render/ | 同名 |
| 120 | render/RainLove.java | Render | 本地无 | RENDER + render/ |  |
| 121 | render/RenderTest.java | Render | 本地无 | RENDER + render/ |  |
| 122 | render/ScoreBoard.java | Render | render/Scoreboard | RENDER + render/ | 人工判定 |
| 123 | render/TNTips.java | Render | render/TNTips.java | RENDER + render/ | 同名 |
| 124 | render/TargetHUD.java | Render | render/TargetHud | RENDER + render/ | 人工判定 |
| 125 | render/TimerChange.java | Render | 本地无 | RENDER + render/ |  |
| 126 | render/ViewClip.java | Render | render/ViewClip.java | RENDER + render/ | 同名 |
| 127 | render/WorldManager.java | Render | render/TimeChanger | RENDER + render/ | 人工判定 |
| 128 | world/AntiLiquid.java | World | 本地无 | MISC + misc/ |  |
| 129 | world/ChestAura.java | World | 本地无 | MISC + misc/ |  |
| 130 | world/ChestWreck.java | World | 本地无 | MISC + misc/ |  |
| 131 | world/EntityEditor.java | World | 本地无 | MISC + misc/ |  |
| 132 | world/FastPlace.java | World | misc/FastPlace（本地归 MISC） | MISC + misc/ | 人工判定 |
| 133 | world/LightningTracker.java | World | misc/LightningTracker（本地归 MISC） | MISC + misc/ | 人工判定 |
| 134 | world/Scaffold.java | World | move/Scaffold | MISC + misc/ | 人工判定 |
| 135 | world/sca/Line.java | ? | 本地无（辅助类，非模块） |  | 人工判定 |

---

# 附录 A. 移植检查清单（按顺序照做）

1. **事件类**：Southside 事件 → 本地 `events/impl`；补 `implements Event` 或 `extends EventCancellable`；`@EventTarget` 换成 `tech.nilore.events.api.EventTarget`（`byte value`，默认 2）；构造参数里的 `Stage` 换成 `EventType`。
2. **订阅点**：Southside `getEventBus().postCancellable(new XEvent(...))` → 本地 `EventManager#call(new XEvent(...))`；要读回事件就接返回值（`Event e = manager.call(new X(...))`）。
3. **字段取值**：`XEvent#getYaw/getPitch` → `EventMotion#getYaw/getPitch`；`ForwardEvent#isForward/isLeft` → `EventMoveInput#getForward/getStrafe`（+1/-1）；`MessageEvent#getMessage` → `EventClientChat#getMessage`（无 setter）；`SprintingEvent#isSprinting` → `EventSprinting#isSprinting`；`FovMultiplierEvent#getFovMultiplier` → `EventUpdateFoV#getFov`；`SlowDownEvent` 取消 → `EventSlowdown#setSlowdown(false)`；`ButtonEvent#getAction` → `EventMouseClick#isState()`（**注意取反**）。
4. **值声明**：`new XValue(...)` → `ValueBuilder.create(this, "...").set...(..).build().getXxxValue()`；数值用 `FloatValue` 并补齐 min/max/step；模式默认项换算成下标。
5. **值读取**：`field.getValue()` → `field.getCurrentValue()`；模式串比较 `matches(s)` → `isCurrentMode(s)`；字符串注意 `currentValue` 初始 null。
6. **依赖（可见性）**：`addDependency(a,b)` → 被控值 builder 上 `.setVisibility(() -> b.<cond>)`。
7. **工具类**：先查 §3.1 是否“可直接用”；`需改写` 的按差异列补方法或改用本地 API；类名大小写（`RaytraceUtils`→`RayTraceUtils`）与子包（`render`→`renderer`、`rotation/`、`scaffold/`）必须改 import。
8. **模块**：类名保持 Southside 原名；`@ModuleInfo(name, description, category)` 用本地枚举；分类按 §4.1；不要改 `ModuleManager`，把要注册的类名汇报给整合方（CONTRACT.md 约束）。
9. **禁止项**（CONTRACT.md）：不写注释；不引入 `cc.polyfrost.*` / `dev.southside.*` / `org.lwjgl.nanovg.*`；不跑 gradle；不动别人的模块文件。

# 附录 B. 本次核对的原始依据

| 项 | 结果 |
|---|---|
| Southside `event/` 文件 | 4 个框架类（`EventBus`/`EventTarget`/`Stage`/`TransferOrigin`）+ `event/events/` **42** 个事件（与任务给的 42 个一致；任务清单里的 `YEvent` 不存在，`YawEvent` 存在） |
| 本地 `events/` 文件 | `api` 10 个 + `impl` 46 个（扫描时已增长到 57 个文件，含他人新增） |
| Southside `module/values` | `Value.java`、`BooleanValue.java` 两个；其余值类在 `utils/`（`NumberValue/ModeValue/StringValue/ColorValue/KeyBindValue/IntegerValue/...`） |
| 本地 `values/` | `Value/HasValue/HasValueManager/ValueBuilder/ValueType/ValueManager` + `impl/{BooleanValue,FloatValue,ModeValue,StringValue}` |
| utils 比对 | Southside 322 vs 本地 124：精确同名 33、忽略大小写 36、无同名 286 |
| 模块比对 | Southside 135（134 模块 + 1 辅助）vs 本地 155 文件（含样式/辅助） |
| 事件触发点核对 | Southside `patch/hooks/{CoreHooks,EntityHooks,NetworkHooks,RenderHooks}.java` ↔ 本地 `asm/patch/impl/*.java` |
