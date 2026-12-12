# Native 注入器（DLL + GUI Loader）与类名混淆

从参考实现整体搬迁的 native 注入链路，外加构建期类名混淆。

## 目录

```
native/
├── CMakeLists.txt            # C++17, /MT 静态 CRT, 需要 JAVA_HOME 里的 jni.h / jvmti.h
├── vcpkg.json                # qtbase[widgets]，静态 Qt6
├── dll/                      # 被注入的 DLL：JNI/JVMTI 侧
│   ├── res/openzen.rc        # RCDATA：把 nilore.jar 嵌进 DLL
│   └── src/
│       ├── main.cpp          # DllMain → 隐藏线程 → attach 流程编排
│       ├── jvm_attach.cpp    # JNI_GetCreatedJavaVMs + instrument.dll Agent_OnAttach
│       ├── class_loader.cpp  # JVMTI 找到 Minecraft 的 game loader，URLClassLoader 加载桥接类
│       ├── jar_extract.cpp   # 释放内嵌 jar 到 %TEMP%
│       ├── manual_map.cpp / nt_guard.cpp / iat_patch.cpp / inline_hook.cpp
│       ├── hwid_*.cpp        # 硬件标识相关面（WMI / 磁盘 / 固件 / 网络）
│       └── spoof_values.cpp
└── loader/                   # Qt Widgets GUI 注入器（UI 原样保留）
    └── src/
        ├── MainWindow.cpp / TitleBar.cpp / Sidebar.cpp / SettingsPage.cpp / ThemePage.cpp
        ├── InstanceList.cpp / InstanceRow.cpp / PillSwitch.cpp / SplashScreen.cpp
        ├── InjectionOverlay.cpp     # 注入进度浮层
        ├── early_inject.cpp / inject_support.cpp / manual_map.cpp / process_list.cpp
        └── hwid_spoof.cpp
```

## 构建（已在本机实测通过）

```bash
./gradlew dll        # = stageNativeJar → configureNative → buildNative → packageDist
```

实测产物（2026-11-28，本机）：

| 产物 | 大小 |
| --- | --- |
| `native/build/dll/Release/OpenNilore.dll` | 10.7 MB（内嵌混淆后的 `nilore.jar`，已确认含 `PK` 与 `assets/heypixel`、不含 `tech/nilore` 字符串） |
| `native/build/loader/Release/OpenNiloreLoader.exe` | 29 MB（内嵌 DLL） |

校验方式：直接 `cmake -S native -B native/build -A x64 -DCMAKE_TOOLCHAIN_FILE=<vcpkg>/scripts/buildsystems/vcpkg.cmake` 再 `cmake --build`，或走上面那条 Gradle 链（两者都通过）。

产物：

- `native/build/dll/Release/OpenNilore.dll`（jar 已嵌入）
- `build/dist/OpenNiloreLoader.exe`（DLL 已嵌入 EXE，单文件分发）

前置条件（本机已全部具备）：

| 依赖 | 本机位置 |
| --- | --- |
| `JAVA_HOME` | `D:\jdk17`（提供 `jni.h` / `jvmti.h`） |
| CMake | VS2022 自带：`.../Visual Studio/2022/Community/Common7/IDE/CommonExtensions/Microsoft/CMake/CMake/bin/cmake.exe` |
| MSVC | VS2022 Community（MSVC 14.41 / v143） |
| vcpkg | `D:/vcpkg`（manifest 模式，Qt6 走二进制缓存，配置约 30 秒） |

Qt6 静态库由 vcpkg manifest 装进 `native/build/vcpkg_installed`（约 2.4 GB），不进 `D:/vcpkg\installed`。首次配置若缓存未命中才会回落到源码编译（30 分钟 ~ 2 小时）。

注意：在 git-bash 里手工调 cmake 传 `/I` 之类参数时，需要 `export MSYS2_ARG_CONV_EXCL='*'`，否则 MSYS 会把 `/ID:/...` 当路径转换掉。Gradle 任务不受影响。

## DLL 的注入时序

1. `DllMain` 启动一个只活几毫秒的 launcher，把实际工作交给 ntdll relay 线程（随后 launcher 退出）。
2. 从 RCDATA 释放内嵌 `nilore.jar` 到 `%TEMP%`。
3. 等 JVM 出现（Early Mode 下 DLL 可能先于 JVM 被映射），用 JVMTI 找到 `net/minecraft/client/Minecraft` 的类加载器。
4. 调 JDK `instrument.dll` 的 `Agent_OnAttach` 指向该 jar → 触发我们 jar 的 `Agent-Class`（`PatchAgent.agentmain`），`Instrumentation` 落到 system property。
5. 用 `URLClassLoader(jar, parent = gameLoader)` 加载桥接类，调 `load(String jarPath, ClassLoader gameLoader)`。

## Java 侧桥接（与对面同名契约）

| 类 | 作用 |
| --- | --- |
| `tech.nilore.dll.ModuleInit` | 用 `Instrumentation.redefineModule` 打开 `java.base/java.lang`，反射 `defineClass` 把 jar 内所有类定义到 game loader（多轮重试处理父类依赖）；非 class 条目解压到临时目录并写入 `svc.resources`；最后 `Class.forName(ClientInit).start(jar)` |
| `tech.nilore.dll.ClientInit` | 调 `PatchBootstrap.install()`；客户端本体由 `Minecraft.tick` 的 prologue 惰性 bootstrap，与 mod 路径完全同一条 |
| `tech.nilore.utils.Resources` | 资源回退：先 `getResourceAsStream`，失败再读 `svc.resources` 目录。**DLL 路径必须靠它**，因为 game loader 不知道 jar 的存在 |

`Resources` 已接管全部 5 处 classpath 资源读取（`Shader`、`CustomTextRenderer`、`PotionResolver`、`Aura`、`WmFont`）。

## 类名混淆

```bash
./gradlew obfuscateClasses   # 就地重写 build/libs/Nilore.jar
```

- **只改类名**，方法名/字段名保留 → 反射、JNI 查找、NeoForge 注解扫描、manifest 契约都不受影响。
- 每次构建随机生成 16 字符名，所有类被压平到同一个随机包（保证同包 package-private 成员仍可解析）。
- 改写 `Premain-Class` / `Agent-Class`，保证混淆后的 jar 仍能作为 agent 使用。
- 丢弃 `SourceFile` 属性（保留行号），丢弃签名文件（重命名会让摘要失效），其它条目原样复制。
- 生成 `build/rename-mapping.txt`：**每次构建都不一样**，要还原堆栈只能靠当次 mapping。
- 生成 `native/dll/src/generated_names.h` 里的 `OZ_BRIDGE_FQCN`，让 DLL 始终按混淆后的名字加载 `ModuleInit`。

**刻意不与 `jar` 绑定**：`runClient` 用同一个 jar 作为 `-javaagent`，若每次 run 都换随机类名，调试会变成噩梦。需要混淆产物时显式跑 `obfuscateClasses`（`stageNativeJar` / `dll` 会自动带上它）。

## 与参考实现保持一致的部分

- C++ 内部产品名（`OpenZen` DLL 目标、`OPENZEN_BUILD_REVISION`）原样保留，便于与源项目对拍；改名只需同步 `native/*/CMakeLists.txt` 与 `*.rc`。
- loader 的 Qt UI、注入流程、HWID 相关面、手动映射与 nt guard 逻辑均未改动。
