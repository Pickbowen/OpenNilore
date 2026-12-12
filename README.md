# OpenNilore

Minecraft **NeoForge 1.21.11** 客户端（`mod_id = nilore`，Java 22）。

OpenNilore 有两条独立的载入路径，但跑的是**同一份 Java 客户端代码**：

| 路径 | 载入方式 | 用途 |
| --- | --- | --- |
| **Mod / 开发路径** | `./gradlew runClient`，jar 同时作为 `-javaagent` | 本地调试、改代码 |
| **注入路径** | `OpenNiloreLoader.exe` 把 `OpenNilore.dll` 手动映射进 `javaw.exe`，DLL 再把 jar 注入 JVM | 对已启动的游戏进程使用 |

两条路径最终都汇到 `PatchBootstrap.install()`：自研的 ASM 字节码注入框架在目标类加载/重转换时改写 `Minecraft` 等类，客户端本体由 `Minecraft.tick` 的 prologue 惰性 bootstrap。**没有 Mixin**，31 个原 Mixin 已一对一改写为 `tech.nilore.asm.patch.impl` 下的 patch。

```
.
├── build.gradle                  # jar / agentJar / obfuscateClasses / dll 全在这里
├── gradle.properties             # MC 1.21.11 / NeoForge 21.11.48 / Java 22
├── src/main/java/tech/nilore/
│   ├── asm/patch/                # 字节码注入框架（注解 + 原语 + transformer + 31 个 patch）
│   ├── dll/                      # DLL 侧桥接契约：ModuleInit / ClientInit
│   ├── modules/ commands/ configs/ events/ ui/ utils/ values/ visuals/
│   └── ...
├── native/
│   ├── CMakeLists.txt            # C++17 + /MT 静态 CRT，需要 JAVA_HOME 的 jni.h / jvmti.h
│   ├── dll/                      # 被注入的 OpenNilore.dll（JNI + JVMTI）
│   └── loader/                   # Qt6 Widgets GUI 注入器 OpenNiloreLoader.exe
└── docs/                         # asm-patch-framework / native-injector / commands-and-configs
```

---

## 一、注入是怎么做的

整条链路分四段：**Loader 把 DLL 塞进目标进程 → DLL 等 JVM 并抓游戏类加载器 → JVMTI 挂类加载钩子并重转换 → Java 侧接管**。

### 1. Loader：手动映射，DLL 不落盘

`OpenNiloreLoader.exe` 里以 `RCDATA` 资源嵌着 `OpenNilore.dll`（见 `native/loader/res/loader.rc`），所以分发只有一个 exe。

`native/loader/src/injector.cpp` → `manual_map.cpp` 的流程：

1. 枚举 `javaw.exe` / `java.exe` 进程（`process_list.cpp`），读 PEB 拿工作目录与完整命令行；
2. `enable_debug_privilege()` 先提 `SeDebugPrivilege`——游戏由提权启动器拉起时，不提权连 `OpenProcess` 都失败；
3. `VirtualAllocEx` 在目标里分配内存，按 PE 头逐节写入映像，自己做**重定位**（`IMAGE_REL_BASED_DIR64` / `HIGHLOW`）和**导入表解析**（目标里没有的 DLL 就先远程 `LoadLibraryW` 再回读模块基址）；
4. 用 `remote_call()` 在目标里起线程执行 `DllMain`。三种机制依次尝试，各自被不同的安全产品拦：
   `CreateRemoteThread` → `NtCreateThreadEx`（绕过 kernel32 上的用户态 hook）→ `QueueUserAPC`（不新建线程，JVM 通常有 alertable 线程）。
5. `Native Bypass` 设置开启且直接映射失败时，走 `inject_early`：以原命令行 `CREATE_SUSPENDED` 重启实例，在游戏代码跑起来之前映射，再恢复。

**DLL 用 `/MT` 静态 CRT 编译**是硬要求：手动映射假定导入的 DLL 在两边同基址，`kernel32/user32/ntdll` 是 KnownDLL 成立，`vcruntime140/ucrtbase` 不成立，动态 CRT 会让映射进来的 DLL 通过野指针调 CRT 直接崩掉目标 JVM。

### 2. DLL：DllMain → 隐藏线程 → 等 JVM

`native/dll/src/main.cpp`：

```
DllMain(DLL_PROCESS_ATTACH)
 └─ bootstrap_launcher 线程（几毫秒的短命 launcher）
     └─ ntguard::spawn_hidden(inject_thread)   // ntdll relay，线程不挂在模块上
         └─ inject_thread:
             1. jvm::wait_for_vm(120s)          // Early Mode 下 DLL 可能先于 JVM 被映射
             2. ntguard::install(true)          // PEB 模块链表 unlink + watchdog + IAT/inline hook
             3. HWID 相关面（WMI vtable / 网卡 MAC / SMBIOS / 磁盘 IOCTL）
             4. jar::extract_embedded()         // 把 RCDATA 里的 nilore.jar 释放到 %TEMP%
             5. classes::find_game_class_loader() // JVMTI GetLoadedClasses 找 net/minecraft/client/Minecraft
             6. jvmtib::install(...)            // 见下
             7. jar::delete_silently()          // 落地文件用完即删
```

`g_already_attached` 是原子标志：重复 attach 直接返回；任何一步失败都会把它清回去，允许后续重新注入。第 5 步有 60 次、指数退避（上限 5s）的重试预算，总共约 30 秒。

### 3. JVMTI：类加载钩子 + 重转换

`native/dll/src/jvmti_bridge.cpp` 的 `install()` 顺序是**有依赖的，不能换**：

1. `JavaVM::GetEnv(JVMTI_VERSION_1_2)`；
2. `AddCapabilities`：`can_redefine_classes`、`can_retransform_classes`、`can_generate_all_class_hook_events`；
3. `define_all()`：读 jar 里全部 `.class`，用 `JNIEnv::DefineClass(name, gameLoader, bytes)` 定义到**游戏类加载器**上。多轮循环直到没有新进展——父类必须先于子类定义；`LinkageError` 里的 duplicate 视为已完成；
4. `cache_bridge()`：取 `OZ_BRIDGE_FQCN`（构建期混淆后的 `ModuleInit` 名，见 `native/dll/src/generated_names.h`）的 `transform(String,[B)[B` 方法 ID；
5. 调桥接的 `prepare(jarPath, gameLoader)` → Java 侧解压资源、`ClientInit.startJvmti`、`PatchBootstrap.install()`；
6. 调桥接的 `targets()` 拿到全部需要改写的内部类名，发布到 `g_targets`；
7. `SetEventCallbacks` + `SetEventNotificationMode(CLASS_FILE_LOAD_HOOK)`：之后任何目标类被加载，字节码都会过一遍 `ModuleInit.transform`；
8. `GetLoadedClasses` + `RetransformClasses`，两轮，把**已经加载好**的目标补上。

关键一点：**所有类都定义在游戏加载器上**。若定义到别的 loader，`retransform` 后的 Minecraft 解析不到 patch handler，直接 `NoClassDefFoundError`。

Release 构建（`OPENZEN_RELEASE=1`）**没有** `java.lang.instrument` 回退路径，也没有 `agent.jar` 资源；只有 Debug 构建才走 `legacy_agent_install`（`Agent_OnAttach`）。原因是 `instrument.dll` 会把递给它的 jar 追加到 system class loader 搜索路径，拿客户端 jar 去当 agent 会让 system loader 去定义 `tech.nilore.*`，然后撞 `net/minecraft/client/Minecraft` 的重复定义。

### 4. Java 侧：`ModuleInit` → `ClientInit`

| 类 | 作用 |
| --- | --- |
| `tech.nilore.dll.ModuleInit` | `prepare()` 把 jar 里的非 class 条目解压到临时目录（路径做了 `normalize()` 越界校验）并写入 `svc.resources`；`transform()` 转给 `PatchBootstrap`；`targets()` 暴露要改的类名 |
| `tech.nilore.dll.ClientInit` | `startJvmti(jarPath)` → `PatchBootstrap.install()` |
| `tech.nilore.utils.Resources` | 资源回退：先 `getResourceAsStream`，失败再读 `svc.resources` 目录。**注入路径必须靠它**，因为游戏加载器根本不知道这个 jar 存在 |
| `tech.nilore.asm.patch.loader.PatchAgent` | 只把 `Instrumentation` 塞进系统属性 `nilore.patch.instrumentation`，本身不做任何改写（它在 system loader 里，看不到 mod 类） |

### 5. 类名混淆与注入的耦合

```bash
./gradlew obfuscateClasses    # 就地重写 build/libs/Nilore.jar
```

- 只重命名 `tech.nilore.**` 的**类名**，方法名/字段名全部保留 → 反射、JNI 查找、NeoForge 注解扫描、manifest 契约都不受影响；
- 每次构建用 `SecureRandom` 生成 16 字符新名，所有类压平到**同一个随机包**，保证同包 package-private 成员仍可解析；
- 同步改写 manifest 的 `Premain-Class` / `Agent-Class`，丢弃 `SourceFile` 属性（保留行号）和签名文件（重命名会让摘要失效）；
- 输出 `build/rename-mapping.txt`：**每次构建都不同**，要还原堆栈只能靠当次的 mapping；
- 输出 `native/dll/src/generated_names.h` 的 `OZ_BRIDGE_FQCN`，让 DLL 永远按混淆后的名字找 `ModuleInit`。这两处是字节码之外的契约，必须显式传递。

混淆**刻意不绑定到 `jar` 任务**：`runClient` 用同一个 jar 作 `-javaagent`，每次 run 都换随机类名会让调试无法进行。需要混淆产物时显式执行 `obfuscateClasses`（`stageNativeJar` / `dll` 会自动带上它）。

---

## 二、构建 DLL 与 Loader

```bash
./gradlew dll
```

任务链：`obfuscateClasses` → `agentJar` → `stageNativeJar` → `configureNative` → `buildNative` → `packageDist`。

产物：

| 产物 | 说明 |
| --- | --- |
| `native/build/dll/Release/OpenNilore.dll` | 内嵌混淆后的 `nilore.jar`（`IDR_NILORE_JAR` RCDATA） |
| `native/build/loader/Release/OpenNiloreLoader.exe` | Qt6 GUI 注入器，DLL 以 RCDATA 嵌在 exe 里 |
| `build/dist/OpenNiloreLoader.exe` | 最终分发物，单文件 |

可选压缩：装了 `upx` 后 `./gradlew upxCompress` 会对分发包跑 `upx --best --lzma`。

### 前置条件

| 依赖 | 要求 |
| --- | --- |
| **JAVA_HOME** | 必须是带 `include/jni.h`、`include/jvmti.h` 的 JDK（本仓库用 JDK 22）。CMake 配置阶段缺它直接 `FATAL_ERROR` |
| **MSVC** | VS2022，MSVC v143 |
| **CMake** | 3.20+，在 PATH、VS 自带或独立安装皆可（`findCmake()` 三处依次探测） |
| **vcpkg** | manifest 模式，需要 `qtbase[widgets]` 静态 Qt6；`findVcpkg()` 会查 `VCPKG_ROOT`、`C:/vcpkg`、`D:/vcpkg`、`~/vcpkg` |
| **Qt 三元组** | `x64-windows-static`（host 与 target 都是） |

一次性准备 vcpkg：

```bash
git clone https://github.com/microsoft/vcpkg.git C:/vcpkg
C:/vcpkg/bootstrap-vcpkg.bat
```

Qt6 静态库存进 `native/build/vcpkg_installed`（约 2.4 GB），不进全局 `vcpkg/installed`。**首次配置若二进制缓存未命中会回落源码编译，30 分钟到 2 小时**。

### 不走 Gradle 的等价手动流程

```bash
./gradlew obfuscateClasses agentJar stageNativeJar   # 先把 nilore.jar / agent.jar 备好
cmake -S native -B native/build -A x64 \
  -DCMAKE_TOOLCHAIN_FILE=<vcpkg>/scripts/buildsystems/vcpkg.cmake \
  -DVCPKG_TARGET_TRIPLET=x64-windows-static \
  -DVCPKG_HOST_TRIPLET=x64-windows-static
cmake --build native/build --config Release --parallel
```

在 git-bash 里手工传 `/I`、`/D` 这类 MSVC 参数时先 `export MSYS2_ARG_CONV_EXCL='*'`，否则 MSYS 会把 `/ID:/...` 当路径转换掉。Gradle 任务本身不受影响。

清理：`./gradlew cleanNative` 删 `native/build/` 和 `native/nilore.jar`（`clean` 已依赖它）。

### 构建相关的开关

| 位置 | 作用 |
| --- | --- |
| `OPENZEN_RELEASE`（默认 ON） | 静默可发布配置：无日志、无 `java.lang.instrument` 回退、无 RTTI（`/GR-`，避免类型描述符字符串泄露混淆面）、不嵌 `agent.jar` |
| `OPENZEN_DIAG_NO_JAVA` | 只跑到"找到游戏加载器"就退出，用来单独验证映射/attach 是否成功 |
| `OPENZEN_BUILD_REVISION` | 覆盖写入 DLL 的 git 短哈希 |
| `OPENZEN_AUTO_QUIT` | Loader 调试用：事件循环启动 1.2s 后自动退出，便于非交互观察启动崩溃 |

Release 构建里 `openzen::log` 全部编译成空实现，**不会产生日志文件**；要诊断请编 Debug 配置（`cmake --build native/build --config Debug`）。

---

## 三、runClient（开发路径）

```bash
./gradlew runClient
```

`build.gradle` 里 client run 的配置：

```groovy
client {
    client()
    jvmArgument "-javaagent:${layout.buildDirectory.file('libs/Nilore.jar').get().asFile.absolutePath}"
    taskBefore(tasks.named('jar'))
}
```

即：先跑 `jar` 产出 `build/libs/Nilore.jar`，再以 `-javaagent` 把**同一个 jar** 挂进游戏 JVM。这是必需的——字节码注入框架靠 `Instrumentation`，没有 agent 就装不上 transformer。

`jar` 任务的 manifest 自带 agent 三件套，所以 mod jar 同时是合法 agent jar：

```
Premain-Class           : tech.nilore.asm.patch.loader.PatchAgent
Agent-Class             : tech.nilore.asm.patch.loader.PatchAgent
Can-Retransform-Classes : true
```

时序：`PatchAgent.premain` 只发布 `Instrumentation` → mod 构造期 `NiloreModLoader` 调 `PatchBootstrap.install()` → 用 **mod class loader** 建的 `PatchClassFileTransformer` 注册并对已加载目标 `retransformClasses` → 之后加载的目标在类加载时就被改写。因此 `Minecraft.<init>` 这类"构造期已过"的点不可用，客户端初始化改由 `MinecraftPatch` 的 `tick` HEAD 一次性驱动。

> 注意：`runClient` **不要**跑过 `obfuscateClasses`。混淆是就地重写 `build/libs/Nilore.jar`，随机类名会让每次调试的堆栈都对不上。

环境要求：`gradle.properties` 指定的 JDK 22（`org.gradle.java.home=D:/jdk22`），首次运行由 ModDevGradle 下载并反混淆 Minecraft。

---

## 四、使用注入器

1. 正常启动游戏，进到主菜单（或至少让 `javaw.exe` 起来）；
2. 运行 `OpenNiloreLoader.exe`；
3. 实例列表里选目标进程 → 注入（`InjectionOverlay` 显示进度）；
4. 成功后再进世界/切换维度即可看到客户端生效。

注入失败时 `inject_support.cpp` 会把 Win32 错误翻译成具体动作，最常见的三类：游戏由提权启动器拉起而 loader 未提权、AV/HIPS 拦了远程线程创建、JRE 是 32 位而 payload 是 x64。

---

## 五、排查清单

| 现象 | 原因 |
| --- | --- |
| CMake 配置报 `JAVA_HOME must be set` | 环境变量缺 `JAVA_HOME`，或指向的 JRE 没有 `include/jni.h` |
| `CMake not found` / `vcpkg not found` | 见上文前置条件；报错信息里直接给了安装命令 |
| DLL 构建成功但注入即崩 | 检查是否误用了动态 CRT（`/MD`）；手动映射要求 `/MT` |
| 注入成功但功能不生效 | 先确认目标版本是 NeoForge 1.21.11 / Java 22；再看 `targets()` 是否为空（为空时 `install()` 直接返回 false） |
| 堆栈里的类名是一串随机字符 | 那是混淆产物，对照当次构建的 `build/rename-mapping.txt` |
| 需要注入过程中的诊断输出 | 编 Debug DLL；Release 的日志是空实现 |

---

## 六、其它文档

- [`docs/asm-patch-framework.md`](docs/asm-patch-framework.md) — 注入原语与 Mixin 的语义对照、`Slice` 序号语义、正确性自检流程
- [`docs/native-injector.md`](docs/native-injector.md) — native 目录结构与构建记录
- [`docs/commands-and-configs.md`](docs/commands-and-configs.md) — `.help` / `.bind` / `.toggle` / `.config` 等命令与配置档案格式
