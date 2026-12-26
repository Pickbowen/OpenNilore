#include "openzen.h"
#include "hwid_config.h"
#include "nt_guard.h"
#include "hwid_hook.h"
#include "hwid_wmi.h"
#include "hwid_wmi_vtbl.h"
#include "hwid_firmware.h"
#include "hwid_disk.h"
#include "hwid_net.h"
#include "hwid_drv.h"
#include "hwid_time.h"
#include "hwid_wl.h"
#include "hwid_report.h"
#include "spoof_values.h"

#include <windows.h>
#include <jni.h>

namespace {

// Guard and spoof installation that must happen on the agent thread itself:
// both are pure hook installs and return quickly, so doing them here puts the
// HWID surfaces in place before anything else in the JVM can read a
// fingerprint. The Java-side work (jar extraction, class loader, JVMTI agent)
// is long-running and polls for the game class, so it stays on the hidden
// bootstrap thread - an agent that blocks here would time out the caller.
void install_native_surfaces() {
    ::openzen::log::init();

    const int guard = ::ntguard::install(true);
    if (guard > 0) ::openzen::log::info("  %-32s active", "native guard (ntdll relay+watchdog)");
    else ::openzen::log::info("  %-32s armed, no importer yet", "native guard (ntdll relay+watchdog)");

    const hwid::Config& cfg = hwid::config();
    if (!cfg.enabled) {
        ::openzen::log::info("HWID spoof disabled by configuration");
        return;
    }

    hwid::real();
    if (hwid::surface_on("wl")) {
        hwid::wl_reset_stale_cache();
    }
    if (hwid::surface_on("time")) {
        ::openzen::log::info("  %-32s %s", "clock floor (trial anchor)",
                             hwid::install_time() > 0 ? "active" : "unavailable");
    }
    if (hwid::surface_on("report")) {
        ::openzen::log::info("  %-32s %s", "network capture (WinHTTP)",
                             hwid::install_report() > 0 ? "active" : "unavailable");
    }
    if (hwid::surface_on("reg")) {
        ::openzen::log::info("  %-32s %s", "registry (legacy)",
                             hwid::install() > 0 ? "active" : "unavailable");
    }
    if (hwid::surface_on("wl")) {
        ::openzen::log::info("  %-32s %s", "WinLicense record/mutex",
                             hwid::install_wl() > 0 ? "active" : "unavailable");
    }
    if (hwid::surface_on("smbios")) {
        ::openzen::log::info("  %-32s %s", "SMBIOS table (legacy)",
                             hwid::install_firmware() > 0 ? "active" : "unavailable");
    }
    if (hwid::surface_on("drv")) {
        ::openzen::log::info("  %-32s %s", "driver list filter",
                             hwid::install_driver_filter() > 0 ? "active" : "unavailable");
    }
    if (hwid::surface_on("disk")) {
        ::openzen::log::info("  %-32s %s", "disk IOCTL (legacy)",
                             hwid::install_disk() > 0 ? "active" : "unavailable");
    }
    if (hwid::surface_on("net")) {
        ::openzen::log::info("  %-32s %s", "MAC (GetAdaptersAddresses)",
                             hwid::install_net() > 0 ? "active" : "unavailable");
    }
}

// Shared entry for both agent flavours. The JVM hands us a live JavaVM on a
// thread it owns, so the surfaces go on immediately and the rest of the
// bootstrap runs from the same place the injected path uses.
DWORD WINAPI agent_bootstrap(LPVOID arg) {
    return ::openzen::bootstrap_body(static_cast<JavaVM*>(arg));
}

jint agent_entry(JavaVM* vm, const char* flavour) {
    if (!vm) return JNI_ERR;

    // Loading the module as an agent also runs DllMain, whose bootstrap thread
    // reaches the same point; exactly one of them may install and bootstrap.
    if (::openzen::claim_bootstrap()) {
        ::openzen::log::init();
        ::openzen::log::info("agent: %s entered, pid=%lu thread=%lu",
                             flavour, GetCurrentProcessId(), GetCurrentThreadId());
        install_native_surfaces();

        HANDLE t = ::ntguard::spawn_hidden(&agent_bootstrap, vm);
        if (t) {
            CloseHandle(t);
        } else {
            ::openzen::log::error("agent: could not spawn the bootstrap thread");
            ::openzen::release_bootstrap();
        }
    } else {
        ::openzen::log::info("agent: %s arrived, bootstrap already claimed", flavour);
    }

    // Returning promptly matters: the attach API waits for this to return and
    // the Java-side bootstrap can poll for the game class for tens of seconds.
    return JNI_OK;
}

} // namespace

extern "C" __declspec(dllexport) jint JNICALL
Agent_OnLoad(JavaVM* vm, char* options, void* reserved) {
    (void)options;
    (void)reserved;
    return agent_entry(vm, "Agent_OnLoad");
}

extern "C" __declspec(dllexport) jint JNICALL
Agent_OnAttach(JavaVM* vm, char* options, void* reserved) {
    (void)options;
    (void)reserved;
    return agent_entry(vm, "Agent_OnAttach");
}

extern "C" __declspec(dllexport) void JNICALL
Agent_OnUnload(JavaVM* vm) {
    (void)vm;
    ::openzen::log::info("agent: unloaded");
}
