# 模块移植规范（Southside → tech.nilore）

## 目标

把 Southside 的模块**功能逻辑**原样搬到本地工程。视觉表现（字体、主题、配色、HUD 排版、着色器风格）保持本地实现，不要引入 Southside 的 nanovg/oneconfig 皮肤代码。

## 路径

- 参考源：`C:\Users\44237\Desktop\Southside-3.0.0-ShiftRecode-main\src\main\java\dev\southside`
- 本地目标：`C:\Users\44237\Desktop\OpenNilore-master\src\main\java\tech\nilore`

## 硬性约束

1. **不写任何注释**（含 `//`、`/* */`、javadoc）。反编译残留的 `// $VF: synthetic method` 一律删掉。
2. **不要修改 `modules/ModuleManager.java`**。新模块写好后把需要注册的类名列表写进你的汇报，由整合方统一加注册。
3. **不要运行 gradle**（整工程编译由整合方统一跑）。
4. 不要新增第三方依赖，不要引入 `cc.polyfrost.*`、`dev.southside.*`、`org.lwjgl.nanovg.*`。
5. 类名保持 Southside 原类名；包路径落到本地对应分类下（见分类映射）。
6. 只写你负责的文件，不要动别人负责的模块文件。

## 分类映射

Southside `Category.Combat/Movement/World/Player/Misc/Render/Client` → 本地枚举只有 4 个：
`COMBAT`、`MOVEMENT`、`RENDER`、`MISC`。

- Combat → `Category.COMBAT`，包 `modules/impl/combat`
- Movement → `Category.MOVEMENT`，包 `modules/impl/move`
- World / Player / Misc / Client → `Category.MISC`，包 `modules/impl/misc`
- Render → `Category.RENDER`，包 `modules/impl/render`

## 本地模块写法

```java
package tech.nilore.modules.impl.misc;

import tech.nilore.events.api.EventTarget;
import tech.nilore.events.impl.EventMotion;
import tech.nilore.modules.Category;
import tech.nilore.modules.Module;
import tech.nilore.modules.ModuleInfo;
import tech.nilore.values.ValueBuilder;
import tech.nilore.values.impl.BooleanValue;
import tech.nilore.values.impl.FloatValue;
import tech.nilore.values.impl.ModeValue;

@ModuleInfo(name = "FastPlace", description = "快速放方块", category = Category.MISC)
public class FastPlace extends Module {
   public FloatValue speed = ValueBuilder.create(this, "Speed")
      .setDefaultFloatValue(1.0F)
      .setFloatStep(1.0F)
      .setMinFloatValue(0.0F)
      .setMaxFloatValue(4.0F)
      .build()
      .getFloatValue();

   public BooleanValue onlyBlocks = ValueBuilder.create(this, "Only Blocks")
      .setDefaultBooleanValue(false)
      .build()
      .getBooleanValue();

   public ModeValue mode = ValueBuilder.create(this, "Mode")
      .setModes(new String[]{"A", "B"})
      .setDefaultModeIndex(0)
      .build()
      .getModeValue();

   @EventTarget
   public void onMotion(EventMotion e) {
      if (e.getType() == EventType.PRE) {
      }
   }
}
```

- 取值：`speed.getCurrentValue()`（float）、`flag.getCurrentValue()`（boolean）、`mode.getCurrentMode()` / `mode.isCurrentMode("A")`。
- 可见性：`ValueBuilder.create(this, "X").setVisibility(() -> other.getCurrentValue())`（先确认本地 `ValueBuilder` 有没有 `setVisibility`，有就用，没有就省略可见性逻辑）。
- 开关态：`this.isEnabled()`；模块静态取自身：`Nilore.getInstance().getModuleManager().getModule(MyModule.class)`（取不到会抛 `NoSuchModuleException`，参考 Southside 用 try/catch 包住返回 null 的写法要保留）。
- 事件方法必须是 `public void`、只有一个事件参数、标注 `@EventTarget`。

## 事件对应（必须按实际本地类核对字段再写）

| Southside | 本地 |
| --- | --- |
| `MinecraftClientEvent` | `EventClientTick` / `EventUpdate` |
| `ClientPlayerEntityEvent` | `EventMotion`（`EventType.PRE` 为 tick 开头） |
| `PreTickEvent` | `EventRunTicks` |
| `DirectionEvent`（含 `getPacket()`） | `EventServerPacket`（入站）/ `EventPacket`（双向，带 `EventType`） |
| `DisableRotationEvent` | `EventDisableRotation` |
| `ClientWorldEvent` | `EventClientWorld` |
| `SlowDownEvent` | `EventSlowdown` |
| `SprintingEvent` | `EventSprinting` |
| `FovMultiplierEvent` | `EventUpdateFoV` |
| `RightClickEvent` | `EventRightClick` |
| `KeyPressEvent` / `KeyCodeEvent` | `EventKey` |
| `MessageEvent` | `EventClientChat` |
| `PlayerMoveEvent` | `EventMotion` |
| `ForwardEvent` / `XEvent` / `YEvent` | `EventMoveInput` / `EventStrafe`（核对字段语义） |
| `DrawContextEvent` / `RenderStageEvent` | `EventRender2D` / `EventRender` / `EventRenderAfterWorld` |
| `CameraEvent` | 本地方向：`EventRender` 或 `Render3DUtils` 内已有相机处理，先 grep |

事件的字段名、getter 名必须先读本地类源码确认，禁止照抄 Southside 的 getter（例如 Southside `directionEvent.getPacket()` 在本地是 `event.getPacket()`，但 Southside 的 `getX()/getY()` 之类在本地事件里可能根本不存在）。

## utils 使用

本地 `tech.nilore.utils` 已有大量同类工具（`RotationManager`、`PacketUtils`、`ServerPacketManager`、`MovementUtils`、`PlayerMoveSimulator`、`BlinkUtils`、`BlockLookUtils`、`RaytraceUtils`、`ItemScoreUtils`、`SlotIndexMapper`、`InventoryUtils`、`MillisTimer` 等）。先 grep 确认类与方法签名存在再调用；Southside 有而本地没有的工具类，**不要现场造**，把缺的类名与方法签名写进汇报。

`dev.southside.patch.McAccess` 的等价物是 `tech.nilore.asm.patch.access.Access`：
`Access.get(mc, "rightClickDelay")`、`Access.set(mc, "rightClickDelay", 0)`、`Access.call(...)`。

## 交付

每个模块：写出文件 → 自检（grep 所有被调用的本地类/方法确实存在）→ 汇报：
1. 完成的模块文件路径清单；
2. 需要加入 `ModuleManager` 的类名清单；
3. 缺失的 utils/本地 API 清单（类名+方法签名）；
4. 无法忠实移植的点（说明 Southside 原逻辑与本地架构冲突处）。
