# tech.nilore.asm.patch — 自研字节码注入框架

对标参考实现的 `asm/patchify`（注解驱动 ASM 注入），本仓库版本已按 1.21.11 / NeoForge 21.11.48 / Java 22 重做：

- **无 SRG 重映射层**：NeoForge 21.x 运行期就是 official（mojmap）名，注解里的方法名/描述符直接命中目标，不再需要 `mapping.srg` 与 `Bootstrap.remapMethod`。
- **包名归我们**：`tech.nilore.asm.patch.*`，与 `tech.nilore` 命名一致。
- **原语按需扩展**：参考实现只支持 `@Inject` / `@Overwrite` / `@WrapInvoke` / `@ModifyLocals`，本版把 Mixin 侧的 `@Redirect`、`@ModifyArg`、`@ModifyExpressionValue`、`@ModifyVariable` 全部折叠进 `@WrapInvoke` / `@ModifyLocals` 两个原语，避免原语爆炸。
- **序号语义修正**：`Slice(startIndex/endIndex)` 的序号在**原始方法体快照**上计数，不是在被前面 handler 改写过的指令表上计数——否则同一个方法里两个 `@WrapInvoke` 指向同一个调用点时，第二个必然落空（自检曾精确抓到这个问题）。

## 目录

| 路径 | 作用 |
| --- | --- |
| `annotation/` | `@Patch`、`@Inject`、`@At`、`@Slice`、`@Overwrite`、`@WrapInvoke`、`@ModifyLocals`、`@Transform`、`@Local` |
| `runtime/` | `CallbackInfo`、`Invocation`/`InvocationImpl`、`MethodWrapper`、`ILocals`/`Locals` |
| `loader/` | `PatchTransformer`（注入器）、`PatchClassFileTransformer`、`PatchClassWriter`、`PatchAgent`、`PatchRegistry`、`PatchReport`、`ASMHelpers` |
| `access/` | `Access`：静态 handler 访问目标私有字段/方法的反射桥（替代 `@Shadow` / `@Accessor`） |
| `impl/` | 31 个具体 patch，一对一替换原 `tech.mixin` 下的 31 个 Mixin |
| `PatchBootstrap` | 注册 + 安装入口，由 `NiloreModLoader` 构造期调用 |

## 注入原语与栈语义

每个注入序列都保证：落空路径与 `cancel()` 路径的求值栈都是干净的（不会把多余值留在 `RETURN` 前）。

| 原语 | 语义 | 等价的 Mixin 写法 |
| --- | --- | --- |
| `@Inject(at = HEAD)` | 方法入口调用 handler；`CallbackInfo.result` 预置该返回类型的零值 | `@Inject(at = @At("HEAD"), cancellable = true)` |
| `@Inject(at = TAIL)` | 每个 `RETURN` 前调用 handler；`CallbackInfo.result` 预置当前返回值 | `@Inject(at = @At("RETURN"), cancellable = true)` |
| `@Inject(BEFORE_INVOKE / AFTER_INVOKE)` | 在指定调用点前/后调用 handler | `@Inject(at = @At(value = "INVOKE", target = ..., shift = BEFORE/AFTER))` |
| `@WrapInvoke` | 删除该调用点，改调 handler，由 handler 返回调用点应有的值 | `@Redirect` / `@ModifyArg` / `@ModifyExpressionValue` |
| `@ModifyLocals` | 在锚点读写指定局部变量槽并写回 | `@ModifyVariable` |
| `@Overwrite` | 方法体整体替换为一次 handler 调用（原指令留作死代码） | `@Overwrite` |
| `@Transform` | 直接拿到 `MethodNode` 手写 ASM | 无（Mixin 侧要写 `@ModifyConstant` 等专用注入器） |
| `@Local(slot)` | 把目标方法某个局部槽传给 handler 参数 | `@Local` |
| `Access.get/set/call` | 访问目标私有成员 | `@Shadow` / `@Accessor` / `@Invoker` |

`Slice` 的 `startIndex/endIndex` 是 **1 基、闭区间**，`startIndex = N, endIndex = N` 对应 Mixin 的 `ordinal = N - 1`。

## 挂载方式

1. `jar` 任务的 manifest 带上 `Premain-Class` / `Agent-Class` / `Can-Retransform-Classes: true`，mod jar 同时是 agent jar。
2. `runClient` 通过 `jvmArgument("-javaagent:.../Nilore.jar")` + `taskBefore(jar)` 自动带上 agent。
3. `PatchAgent.premain` 只把 `Instrumentation` 塞进 system property——它在 system class loader 里，看不到 mod 类，所以不做任何实际工作。
4. `PatchBootstrap.install()` 在 mod 构造期取回 `Instrumentation`，用**mod class loader** 侧创建的 `PatchClassFileTransformer` 注册并 `retransformClasses` 已加载的目标；之后加载的目标在类加载时被就地改写。
5. 因此 `Minecraft.<init>` 这种"构造期已过"的注入点不再可用，客户端初始化改由 `MinecraftPatch` 的 `tick` HEAD 一次性 bootstrap 驱动。

## 正确性保障

迁移期用过一次性自检 harness：对**真实 merged jar** 逐类应用 patch，统计每个 handler 是否真的出现在改写后的字节码里，再用 `PatchClassWriter` 重算栈帧、交给 ASM `CheckClassAdapter.verify` 做数据流校验、最后在隔离 ClassLoader 里 `defineClass` 让 HotSpot 校验器再跑一遍。

该 harness 已从仓库移除（不带脚手架进交付物）。它当时抓到过三类真问题，修复都留在框架里：

1. `@WrapInvoke` 的 `Invocation` 尾参数没计入 handler 参数校验；
2. 序号在被前面 wrap 改写过的指令表上计数，导致同一调用点的第二个 wrap 必然落空；
3. `@ModifyLocals` 回写路径栈不守恒。

调整框架本体时，建议临时恢复同类离线校验，而不是只靠 `runClient` 肉眼观察。

## 与参考实现的差异清单

| 项 | 参考实现 | 本实现 | 原因 |
| --- | --- | --- | --- |
| 映射 | 运行期 mojmap→SRG 重映射（`mapping.srg`） | 无，直接 mojmap | NeoForge 21.x 运行期即 official 名 |
| 包名 | `asm.patchify.*` | `tech.nilore.asm.patch.*` | 与本仓库命名一致 |
| 序号基准 | 在改写后的指令表上计数 | 在原始快照上计数，并跳过已消费节点 | 修复多 wrap 同点必然落空的问题 |
| `@ModifyLocals` | `ILocals.set` 返回值未出栈，栈不守恒 | 每次 `set` 后 `POP`，栈守恒 | 参考实现该路径实际不可用 |
| `@Inject(HEAD)` | cancel 分支残留一个引用在栈上 | 先 `ASTORE` 回调局部再判 cancelled，落空路径 `POP` 干净 | 避免依赖 JVM 对非空栈 `RETURN` 的容忍 |
| `WrapInvoke` 参数装配 | 用 `SWAP` 链把参数垫到回调引用下方 | 回调/Invocation 先存局部槽，最后 `ALOAD` | `SWAP` 链在 long/double 上极易写错 |
| `@Accessor` 体系 | 只有注解、无实现 | `Access` 反射桥 + 调用点改写 | 原实现是死 API |
| 校验 | 无 | 迁移期四重离线校验（handler 注入检查 + ASM 数据流 + HotSpot defineClass） | 描述符/锚点错误必须暴露 |
