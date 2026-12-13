#include "hwid_wl.h"

#include "hwid_config.h"
#include "hwid_hook.h"
#include "iat_patch.h"
#include "openzen.h"
#include "spoof_values.h"

#include <windows.h>

#include <atomic>
#include <cstdio>
#include <cwchar>
#include <mutex>
#include <string>

namespace hwid {

namespace {

using CreateMutexW_t = HANDLE (WINAPI*)(LPSECURITY_ATTRIBUTES, BOOL, LPCWSTR);

CreateMutexW_t g_real_mutex = nullptr;
std::mutex     g_mtx;
bool           g_ready = false;
std::atomic<bool> g_seen{false};

bool name_has_instance(const wchar_t* name) {
    return name && std::wcsstr(name, L"WinLicenseInstance") != nullptr;
}

// A second copy of the client leaves the mutex behind in the same session, and
// WinLicense reads ERROR_ALREADY_EXISTS as "another instance is running". The
// hook answers the same handle but clears the error, so the check sees a fresh
// first instance; when the object genuinely cannot be created, it retries under
// a unique name rather than reporting failure.
HANDLE WINAPI HookCreateMutexW(LPSECURITY_ATTRIBUTES sa, BOOL initial, LPCWSTR name) {
    if (!g_real_mutex) return nullptr;
    if (!name_has_instance(name)) return g_real_mutex(sa, initial, name);

    if (!g_seen.exchange(true)) {
        openzen::log::info("HWID WinLicense spoof: first instance mutex intercepted");
    }

    HANDLE h = g_real_mutex(sa, initial, name);
    if (h) {
        SetLastError(ERROR_SUCCESS);
        return h;
    }
    wchar_t unique[160] = {0};
    _snwprintf_s(unique, _countof(unique), _TRUNCATE, L"%s_%lu_%lu",
                 name, GetCurrentProcessId(), GetTickCount());
    h = g_real_mutex(sa, initial, unique);
    if (h) SetLastError(ERROR_SUCCESS);
    return h;
}

// One value at a time: read it, compare against the profile, delete on a
// mismatch. Deleting unconditionally would throw away a cache that is already
// correct and force a re-activation on every launch.
int prune_values(HKEY root, const wchar_t* subkey, const SpoofValues& v) {
    HKEY key = nullptr;
    if (RegOpenKeyExW(root, subkey, 0, KEY_READ | KEY_WRITE | KEY_WOW64_64KEY,
                      &key) != ERROR_SUCCESS) {
        return 0;
    }

    struct Pair { const wchar_t* name; const std::wstring* want; };
    const Pair pairs[] = {
        {L"WLProjectName",        &v.wl_project},
        {L"WLSoftwareName",       &v.wl_software_name},
        {L"WLSoftwareVersion",    &v.wl_software_version},
        {L"WLProtectionDateTime", &v.wl_protection_time},
    };

    int deleted = 0;
    for (const Pair& p : pairs) {
        wchar_t buf[512] = {0};
        DWORD bytes = sizeof buf;
        DWORD type = 0;
        const LSTATUS st = RegQueryValueExW(key, p.name, nullptr, &type,
                                          reinterpret_cast<LPBYTE>(buf), &bytes);
        if (st != ERROR_SUCCESS) continue;              // absent: nothing to fix
        if (p.want->empty()) continue;                  // profile says "leave it"
        if ((type == REG_SZ || type == REG_EXPAND_SZ || type == REG_MULTI_SZ) &&
            _wcsicmp(buf, p.want->c_str()) == 0) {
            continue;                                   // already consistent
        }
        if (RegDeleteValueW(key, p.name) == ERROR_SUCCESS) {
            ++deleted;
            openzen::log::info("HWID WinLicense cache: dropped stale %ls from %ls",
                               p.name, subkey);
        }
    }
    RegCloseKey(key);
    return deleted;
}

} // namespace

int wl_reset_stale_cache() {
    // Opt-in only. A machine that is already activated keeps its record; only
    // one whose record was written under the real fingerprint needs the reset,
    // and wiping it unasked would turn a working install into an unlicensed one.
    if (!config().wl_reset_cache) {
        openzen::log::info("HWID WinLicense cache: kept (wl_reset_cache is off; "
                           "set it before switching masks to rebuild the record)");
        return 0;
    }

    const SpoofValues& v = values();
    int deleted = 0;
    static const wchar_t* const kKeys[] = {
        L"SOFTWARE\\WinLicense",
        L"SOFTWARE\\WLkt",
    };
    for (const wchar_t* sub : kKeys) {
        deleted += prune_values(HKEY_CURRENT_USER, sub, v);
        deleted += prune_values(HKEY_LOCAL_MACHINE, sub, v);
    }
    if (deleted > 0) {
        openzen::log::info("HWID WinLicense cache: %d stale value(s) cleared; "
                           "the record will be rebuilt against the spoofed machine", deleted);
    }
    return deleted;
}

int install_wl() {
    std::lock_guard<std::mutex> lk(g_mtx);
    if (g_ready) return 1;

    HMODULE k32 = GetModuleHandleA("kernel32.dll");
    if (!k32) return -1;
    g_real_mutex = reinterpret_cast<CreateMutexW_t>(GetProcAddress(k32, "CreateMutexW"));
    if (!g_real_mutex) return -1;

    static const char* const kHosts[] = {"kernelbase.dll", "kernel32.dll", nullptr};
    void* tramp = nullptr;
    if (hook_body(kHosts, "CreateMutexW",
                  reinterpret_cast<void*>(&HookCreateMutexW), &tramp)) {
        g_real_mutex = reinterpret_cast<CreateMutexW_t>(tramp);
        g_ready = true;
        return 1;
    }
    if (install_import("KERNEL32.dll", "CreateMutexW",
                       reinterpret_cast<void*>(&HookCreateMutexW)) > 0) {
        g_ready = true;
        return 1;
    }
    return -1;
}

bool wl_active() {
    return g_ready;
}

} // namespace hwid
