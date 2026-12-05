#include "openzen.h"
#include "hwid_config.h"
#include "hwid_hook.h"
#include "hwid_wmi.h"
#include "hwid_wmi_vtbl.h"
#include "hwid_firmware.h"
#include "hwid_disk.h"
#include "hwid_net.h"
#include "jni_probe.h"
#include "jvmti_bridge.h"
#include "nt_guard.h"
#include "spoof_values.h"

#include <atomic>
#include <cstdio>
#include <cstring>
#include <ctime>

namespace openzen {
    HMODULE g_self_module = nullptr;
}

namespace {

std::atomic<bool> g_already_attached{false};

void report_install(const char* what, int code) {
    if (code > 0) openzen::log::info("  %-32s active", what);
    else if (code == 0) openzen::log::info("  %-32s armed, no importer yet", what);
    else openzen::log::info("  %-32s unavailable", what);
}

void report_wmi_vtbl(int status) {
    switch (status) {
        case hwid::kWmiVtblFull:
            openzen::log::info("  %-32s active (all slots + self check)",
                               "WMI vtable (UUID/disk/board)");
            break;
        case hwid::kWmiVtblPartial:
            openzen::log::info("  %-32s PARTIAL - see the WMI vtbl lines above",
                               "WMI vtable (UUID/disk/board)");
            break;
        case hwid::kWmiVtblNothing:
            openzen::log::info("  %-32s armed, provider not reachable yet",
                               "WMI vtable (UUID/disk/board)");
            break;
        default:
            openzen::log::info("  %-32s unavailable",
                               "WMI vtable (UUID/disk/board)");
            break;
    }
}

void log_profile() {
    const hwid::SpoofValues& v = hwid::values();
    openzen::log::info("HWID profile (what this process now reports):");
    openzen::log::info("  product_uuid      = %s", hwid::narrow_ascii(v.product_uuid).c_str());
    openzen::log::info("  system_serial     = %s", hwid::narrow_ascii(v.system_serial).c_str());
    openzen::log::info("  baseboard_serial  = %s", hwid::narrow_ascii(v.baseboard_serial).c_str());
    openzen::log::info("  disk_serial       = %s", hwid::narrow_ascii(v.disk_serial).c_str());
    openzen::log::info("  machine_guid      = %s", hwid::narrow_ascii(v.machine_guid).c_str());
    openzen::log::info("  processor_id      = %s (verbatim: CPUID)",
                       hwid::narrow_ascii(v.processor_id).c_str());
}

const char* self_build_stamp() {
    static char buf[40];
    static bool done = false;
    if (done) return buf;
    done = true;

    HMODULE self = openzen::g_self_module;
    if (!self) self = GetModuleHandleW(nullptr);
    auto* dos = reinterpret_cast<IMAGE_DOS_HEADER*>(self);
    if (!self || dos->e_magic != IMAGE_DOS_SIGNATURE) {
        std::snprintf(buf, sizeof buf, "unknown");
        return buf;
    }
    auto* nt = reinterpret_cast<IMAGE_NT_HEADERS*>(
        reinterpret_cast<BYTE*>(self) + dos->e_lfanew);
    const DWORD stamp = nt->FileHeader.TimeDateStamp;
    std::tm tm{};
    const time_t tt = static_cast<time_t>(stamp);
    gmtime_s(&tm, &tt);
    std::snprintf(buf, sizeof buf, "%04d-%02d-%02d.%02d%02dZ",
                  tm.tm_year + 1900, tm.tm_mon + 1, tm.tm_mday, tm.tm_hour, tm.tm_min);
    return buf;
}

void install_hwid_surfaces() {
    const hwid::Config& cfg = hwid::config();

    static std::atomic<bool> config_logged{false};
    if (!config_logged.exchange(true)) {
        openzen::log::info("build %s | hwid enabled=%d surfaces=%ls seed=0x%llX",
                           self_build_stamp(), cfg.enabled ? 1 : 0, cfg.surfaces.c_str(),
                           static_cast<unsigned long long>(cfg.seed));
    }

    if (!cfg.enabled) {   // constant today; kept so the branch cannot be lost
        openzen::log::info("HWID spoof disabled by configuration");
        return;
    }

    hwid::real();
    openzen::log::info("HWID real fingerprint collected (smbios=%d disk=%d)",
                       hwid::real().smbios_ok ? 1 : 0, hwid::real().disk_ok ? 1 : 0);

    static std::atomic<bool> profile_logged{false};
    if (!profile_logged.exchange(true)) log_profile();

    if (hwid::surface_on("wmi")) {
        int vtbl = hwid::install_wmi_vtbl();
        if (vtbl != hwid::kWmiVtblFull) {
            Sleep(300);
            vtbl = hwid::install_wmi_vtbl(true);
        }
        report_wmi_vtbl(vtbl);
        if (!hwid::wmi_vtbl_active() && hwid::surface_on("wmipx")) {
            report_install("WMI COM proxy (legacy)", hwid::install_wmi());
        }
    }
    if (hwid::surface_on("net")) {
        report_install("MAC (GetAdaptersAddresses)", hwid::install_net());
    }
    if (hwid::surface_on("reg")) {
        report_install("registry (legacy)", hwid::install());
    }
    if (hwid::surface_on("smbios")) {
        report_install("SMBIOS table (legacy)", hwid::install_firmware());
    }
    if (hwid::surface_on("disk")) {
        report_install("disk IOCTL (legacy)", hwid::install_disk());
    }

    openzen::log::info("HWID spoof armed: surfaces=%ls",
                       hwid::config().surfaces.c_str());
}

void guarded_install_hwid_surfaces() {
    DWORD fault = 0;
    __try {
        install_hwid_surfaces();
    } __except (EXCEPTION_EXECUTE_HANDLER) {
        fault = GetExceptionCode();
    }

    if (fault != 0) {
        openzen::log::error("HWID install faulted (0x%08lX); spoof skipped this session",
                            static_cast<unsigned long>(fault));
    }
}

constexpr int      kMaxAttempts     = 60;    // 60 * 500ms = 30s budget
constexpr unsigned kJvmWaitMs       = 120000;
constexpr int      kPollMs          = 500;
constexpr DWORD    kPollCapMs       = 5000;  // back-off cap between attempts

bool legacy_agent_install(JNIEnv* env, JavaVM* vm, jobject game_loader,
                          const std::wstring& jar_path) {
    using namespace openzen;

    std::wstring agent_path;
    if (!jar::extract_embedded_agent(agent_path)) {
        log::error("could not extract the agent jar");
        return false;
    }

    jint rc = jvm::attach_instrument(vm, agent_path);
    if (rc != 0) {
        log::error("Agent_OnAttach reported error %d", (int)rc);
    }
    jar::delete_silently(agent_path);

    jclass bridge_cls = classes::load_dll_bootstrap(env, game_loader, jar_path);
    if (!bridge_cls) {
        log::error("could not load the bridge class");
        return false;
    }

    jmethodID load_mid = env->GetStaticMethodID(bridge_cls, "load",
            "(Ljava/lang/String;Ljava/lang/ClassLoader;)V");
    if (!load_mid) {
        log::error("bridge load(String, ClassLoader) not found");
        env->ExceptionClear();
        env->DeleteLocalRef(bridge_cls);
        return false;
    }

    jstring jar_jstr = env->NewString(
            reinterpret_cast<const jchar*>(jar_path.c_str()),
            static_cast<jsize>(jar_path.size()));

    env->CallStaticVoidMethod(bridge_cls, load_mid, jar_jstr, game_loader);
    bool threw = env->ExceptionCheck() != 0;
    if (threw) {
        log::error("bridge load threw");
        env->ExceptionDescribe();
        env->ExceptionClear();
    }

    if (jar_jstr) env->DeleteLocalRef(jar_jstr);
    env->DeleteLocalRef(bridge_cls);
    return !threw;
}

DWORD WINAPI inject_thread(LPVOID) {
    using namespace openzen;

    log::init();
    log::info("bootstrap thread started, pid=%lu", GetCurrentProcessId());

    JavaVM* vm = jvm::wait_for_vm(kJvmWaitMs);
    if (!vm) {
        log::error("No JavaVM after %u ms - bootstrap gives up", kJvmWaitMs);
        return 1;
    }

    report_install("native guard (ntdll relay+watchdog)", ntguard::install(true) ? 1 : 0);

    guarded_install_hwid_surfaces();

    JNIEnv* env = nullptr;
    JavaVMAttachArgs args{};
    args.version = JNI_VERSION_1_8;
    args.name = nullptr;
    args.group = nullptr;
    if (vm->AttachCurrentThreadAsDaemon((void**)&env, &args) != JNI_OK || !env) {
        log::error("AttachCurrentThreadAsDaemon failed");
        return 2;
    }
    log::info("Attached bootstrap thread to JavaVM");

    jnipro::install(vm);

    std::wstring jar_path;
    if (!jar::extract_embedded(jar_path)) {
        vm->DetachCurrentThread();
        return 3;
    }

    jobject game_loader = nullptr;
    for (int attempt = 0; attempt < kMaxAttempts; ++attempt) {
        game_loader = classes::find_game_class_loader(vm, env);
        if (game_loader) break;
        if (attempt + 1 < kMaxAttempts) {
            DWORD wait = kPollMs * (attempt + 1);
            if (wait > kPollCapMs) wait = kPollCapMs;
            log::info("Minecraft class not ready, retrying in %lu ms (attempt %d/%d)",
                      wait, attempt + 1, kMaxAttempts);
            Sleep(wait);
        }
    }

    if (!game_loader) {
        log::error("Minecraft class never became available within deadline; "
                   "clearing idempotence so a later inject can retry");
        g_already_attached.store(false);
        vm->DetachCurrentThread();
        return 4;
    }

    guarded_install_hwid_surfaces();



#if defined(OPENZEN_DIAG_NO_JAVA)
    jar::delete_silently(jar_path);
    env->DeleteLocalRef(game_loader);
    vm->DetachCurrentThread();
    return 0;
#endif

    bool installed = false;

#if defined(OPENZEN_USE_JVMTI)
    installed = jvmtib::install(env, vm, game_loader, jar_path);
    if (!installed && jvmtib::prepared()) {
        jar::delete_silently(jar_path);
        env->DeleteLocalRef(game_loader);
        vm->DetachCurrentThread();
        return 9;
    }
#endif

    if (!installed) {
#if !defined(OPENZEN_JVMTI_ONLY)
        installed = legacy_agent_install(env, vm, game_loader, jar_path);
#endif
    }

    jar::delete_silently(jar_path);

    env->DeleteLocalRef(game_loader);
    vm->DetachCurrentThread();

    if (!installed) {
        log::error("bootstrap failed on both paths");
        g_already_attached.store(false);
        return 8;
    }
    log::info("bootstrap complete");
    return 0;
}

} // namespace

DWORD WINAPI bootstrap_launcher(LPVOID) {
    openzen::log::init();

    for (int attempt = 0; attempt < 40; ++attempt) {
        HANDLE t = ntguard::spawn_hidden(inject_thread, nullptr);
        if (t) {
            CloseHandle(t);
            return 0;
        }
        Sleep(250);
    }
    openzen::log::error("spawn_hidden failed 40x - giving up; clearing idempotence");
    g_already_attached.store(false);
    return 0;
}

BOOL APIENTRY DllMain(HMODULE module, DWORD reason, LPVOID) {
    if (reason == DLL_PROCESS_ATTACH) {
        bool expected = false;
        if (!g_already_attached.compare_exchange_strong(expected, true)) {
            return TRUE;
        }
        openzen::g_self_module = module;
        DisableThreadLibraryCalls(module);
        HANDLE t = CreateThread(nullptr, 0, bootstrap_launcher, nullptr, 0, nullptr);
        if (t) CloseHandle(t);
    }
    return TRUE;
}
