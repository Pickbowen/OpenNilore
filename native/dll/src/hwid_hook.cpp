#include "hwid_hook.h"

#include <windows.h>
#include <winternl.h>

#include <atomic>
#include <cstring>
#include <cwchar>
#include <mutex>
#include <string>
#include <vector>

#include "openzen.h"
#include "iat_patch.h"
#include "inline_hook.h"
#include "nt_guard.h"
#include "spoof_values.h"

namespace hwid {

bool hook_body(const char* const* hosts, const char* name, void* hook, void** original) {
    for (int i = 0; hosts && hosts[i]; ++i) {
        HMODULE mod = GetModuleHandleA(hosts[i]);
        if (!mod) continue;
        void* target = reinterpret_cast<void*>(GetProcAddress(mod, name));
        if (!target) continue;
        if (ntguard::hook(target, hook, original)) {
            openzen::log::info("body hook (ntdll relay) on %s!%s", hosts[i], name);
            return true;
        }
    }
    for (int i = 0; hosts && hosts[i]; ++i) {
        HMODULE mod = GetModuleHandleA(hosts[i]);
        if (!mod) continue;
        void* target = reinterpret_cast<void*>(GetProcAddress(mod, name));
        if (!target) continue;
        if (install_inline_hook(target, hook, original)) {
            openzen::log::info("body hook (inline) on %s!%s", hosts[i], name);
            return true;
        }
    }
    return false;
}

// Number of IAT slots patched (for logging / verification).
std::atomic<LONG> g_patch_count{0};

namespace {

// ---- the real RegQueryValueExW we route to after spoofing -----------------
typedef LSTATUS (WINAPI* RegQueryValueExW_t)(
    HKEY, LPCWSTR, LPDWORD, LPDWORD, LPBYTE, LPDWORD);

// Resolved on first use: at injection time advapi32 may not be loaded yet, and
// a hook that cannot be armed yet must still be registered for later modules.
RegQueryValueExW_t g_real = nullptr;

std::mutex g_mtx;
bool       g_active = false;

// ---- registry key path -----------------------------------------------------
// Matching on the value name alone rewrote any unrelated key that happened to
// hold a "ProductId" or "ComputerName" value. NtQueryKey gives the opened key's
// full path so the read can be tied to the one location Windows stores it in.

typedef NTSTATUS (NTAPI* NtQueryKey_t)(HANDLE, DWORD, PVOID, ULONG, PULONG);
constexpr DWORD kKeyNameInformation = 3;   // KEY_INFORMATION_CLASS::KeyNameInformation

struct KeyNameInfo {
    ULONG NameLength;
    WCHAR Name[1];
};

NtQueryKey_t nt_query_key() {
    static NtQueryKey_t fn = reinterpret_cast<NtQueryKey_t>(
        GetProcAddress(GetModuleHandleA("ntdll.dll"), "NtQueryKey"));
    return fn;
}

bool key_path_matches(HKEY key, const wchar_t* suffix) {
    NtQueryKey_t fn = nt_query_key();
    if (!fn || !key) return false;
    ULONG size = 0;
    fn(key, kKeyNameInformation, nullptr, 0, &size);
    if (size == 0 || size > 8 * 1024) return false;
    std::vector<BYTE> buf(size + sizeof(WCHAR) * 2);
    ULONG got = 0;
    if (fn(key, kKeyNameInformation, buf.data(), static_cast<ULONG>(buf.size()), &got) < 0) {
        return false;
    }
    auto* info = reinterpret_cast<KeyNameInfo*>(buf.data());
    if (info->NameLength == 0) return false;
    // A hooked/redirected NtQueryKey can report success with a length that
    // exceeds what it wrote; building the path from that length would read
    // past the buffer.
    if (info->NameLength > got || info->NameLength > buf.size() - sizeof(ULONG)) return false;
    std::wstring path(info->Name, info->NameLength / sizeof(WCHAR));
    size_t n = wcslen(suffix);
    if (path.size() < n) return false;
    return _wcsicmp(path.c_str() + (path.size() - n), suffix) == 0;
}

// ---- fingerprint dispatch -------------------------------------------------
const std::wstring* pick_fake(HKEY key, LPCWSTR name) {
    const SpoofValues& v = values();
    if (_wcsicmp(name, L"MachineGuid") == 0) {
        return key_path_matches(key, L"\\REGISTRY\\MACHINE\\SOFTWARE\\MICROSOFT\\CRYPTOGRAPHY")
                ? &v.machine_guid : nullptr;
    }
    if (_wcsicmp(name, L"ProductId") == 0) {
        return key_path_matches(key, L"\\WINDOWS NT\\CURRENTVERSION")
                ? &v.product_id : nullptr;
    }
    if (_wcsicmp(name, L"ComputerName") == 0) {
        return key_path_matches(key, L"\\CONTROL\\COMPUTERNAME\\COMPUTERNAME")
                ? &v.computer_name : nullptr;
    }
    if (_wcsicmp(name, L"VolumeSerialNumber") == 0) {
        return key_path_matches(key, L"\\REGISTRY\\MACHINE\\SYSTEM\\MOUNTEDDEVICES")
                ? &v.volume_serial : nullptr;
    }

    // Firmware surface: HKLM\HARDWARE\DESCRIPTION\System\BIOS.
    //
    // MaxHook reads this key directly (RegQueryValueExW) and caches the strings
    // in its working set, so leaving it real while GetSystemFirmwareTable is
    // faked hands it two descriptions of one chip. The board/system entries are
    // the verbatim model strings the SMBIOS table also carries; only the serial
    // and the version token are derived.
    if (key_path_matches(key, L"\\HARDWARE\\DESCRIPTION\\SYSTEM\\BIOS")) {
        if (_wcsicmp(name, L"BIOSVendor") == 0) return &v.bios_vendor;
        if (_wcsicmp(name, L"BIOSVersion") == 0) return &v.bios_version;
        if (_wcsicmp(name, L"BIOSReleaseDate") == 0) return &v.bios_release_date;
        if (_wcsicmp(name, L"VideoBiosVersion") == 0) return &v.vbe_string;
        if (_wcsicmp(name, L"BaseBoardManufacturer") == 0) return &v.baseboard_manufacturer;
        if (_wcsicmp(name, L"BaseBoardProduct") == 0) return &v.baseboard_product;
        if (_wcsicmp(name, L"BaseBoardVersion") == 0) return &v.baseboard_version;
        if (_wcsicmp(name, L"SystemManufacturer") == 0) return &v.product_vendor;
        if (_wcsicmp(name, L"SystemProductName") == 0) return &v.product_name;
        if (_wcsicmp(name, L"SystemVersion") == 0) return &v.product_version;
    }

    // WinLicense license record. Matching on the suffix covers both hives
    // (HKLM and HKCU write the same Software\WinLicense path). The values are
    // constants from the profile: they name the product, and the trial clock
    // has to agree with the frozen time surface in hwid_time.cpp.
    if (key_path_matches(key, L"\\SOFTWARE\\WINLICENSE") ||
        key_path_matches(key, L"\\SOFTWARE\\WLKT")) {
        if (_wcsicmp(name, L"WLProjectName") == 0) return &v.wl_project;
        if (_wcsicmp(name, L"WLSoftwareName") == 0) return &v.wl_software_name;
        if (_wcsicmp(name, L"WLSoftwareVersion") == 0) return &v.wl_software_version;
        if (_wcsicmp(name, L"WLProtectionDateTime") == 0) return &v.wl_protection_time;
    }
    return nullptr;
}

// VideoBiosVersion is stored as REG_MULTI_SZ on every machine that reports it
// (it is a list of VBE option strings). Answering REG_SZ for that value hands
// the caller a buffer it will parse as a list - it reads past the single string
// into whatever follows. Everything else here really is REG_SZ.
bool is_multi_sz_value(LPCWSTR name) {
    return name && _wcsicmp(name, L"VideoBiosVersion") == 0;
}

// Writes a wstring as either REG_SZ or REG_MULTI_SZ, honouring the caller's
// size probe. Returns the status the caller should see.
LSTATUS deliver_string(const std::wstring& value, bool multi_sz,
                       LPDWORD type, PVOID data, LPDWORD cb_data) {
    const DWORD chars = static_cast<DWORD>(value.size());
    if (multi_sz) {
        // REG_MULTI_SZ layout: <string>\0\0, so one entry plus the extra
        // terminator. Size is in bytes and must cover both terminators.
        const DWORD need = (chars + 2) * static_cast<DWORD>(sizeof(wchar_t));
        if (type) *type = REG_MULTI_SZ;
        if (!data) {
            if (cb_data) *cb_data = need;
            return ERROR_SUCCESS;
        }
        if (cb_data && *cb_data >= need) {
            wchar_t* dst = static_cast<wchar_t*>(data);
            std::memcpy(dst, value.c_str(), chars * sizeof(wchar_t));
            dst[chars] = L'\0';
            dst[chars + 1] = L'\0';
            *cb_data = need;
            return ERROR_SUCCESS;
        }
        if (cb_data) *cb_data = need;
        return ERROR_MORE_DATA;
    }

    const DWORD need = (chars + 1) * static_cast<DWORD>(sizeof(wchar_t));
    if (type) *type = REG_SZ;
    if (!data) {
        if (cb_data) *cb_data = need;
        return ERROR_SUCCESS;
    }
    if (cb_data && *cb_data >= need) {
        std::memcpy(data, value.c_str(), need);
        *cb_data = need;
        return ERROR_SUCCESS;
    }
    if (cb_data) *cb_data = need;
    return ERROR_MORE_DATA;
}

RegQueryValueExW_t real_reg_query();

// MaxHook reads MachineGuid through RegGetValueW, whose implementation never
// calls RegQueryValueExW across the IAT, so the registry hook has to cover
// both entry points.
using RegGetValueW_t = LSTATUS (WINAPI*)(HKEY, LPCWSTR, LPCWSTR, DWORD,
                                         LPDWORD, PVOID, LPDWORD);
RegGetValueW_t g_real_reg_get = nullptr;

RegGetValueW_t real_reg_get() {
    if (g_real_reg_get) return g_real_reg_get;
    HMODULE advapi = GetModuleHandleA("advapi32.dll");
    if (!advapi) return nullptr;
    g_real_reg_get = reinterpret_cast<RegGetValueW_t>(
        GetProcAddress(advapi, "RegGetValueW"));
    return g_real_reg_get;
}

bool subkey_ends_with(const wchar_t* subkey, const wchar_t* suffix) {
    if (!subkey || !suffix) return false;
    size_t a = wcslen(subkey);
    size_t b = wcslen(suffix);
    if (a < b) return false;
    return _wcsicmp(subkey + (a - b), suffix) == 0;
}

const std::wstring* pick_fake_subkey(const wchar_t* subkey, LPCWSTR name) {
    const SpoofValues& v = values();
    if (_wcsicmp(name, L"MachineGuid") == 0) {
        return subkey_ends_with(subkey, L"SOFTWARE\\MICROSOFT\\CRYPTOGRAPHY")
                   ? &v.machine_guid : nullptr;
    }
    if (_wcsicmp(name, L"ProductId") == 0) {
        return subkey_ends_with(subkey, L"SOFTWARE\\MICROSOFT\\WINDOWS NT\\CURRENTVERSION")
                   ? &v.product_id : nullptr;
    }
    if (_wcsicmp(name, L"ComputerName") == 0) {
        return subkey_ends_with(subkey, L"COMPUTERNAME\\COMPUTERNAME")
                   ? &v.computer_name : nullptr;
    }
    // Same two surfaces as pick_fake(), reached through RegGetValueW. MaxHook
    // is known to use this entry point for MachineGuid, and there is no reason
    // to assume the firmware reads go through the other one.
    if (subkey_ends_with(subkey, L"HARDWARE\\DESCRIPTION\\SYSTEM\\BIOS")) {
        if (_wcsicmp(name, L"BIOSVendor") == 0) return &v.bios_vendor;
        if (_wcsicmp(name, L"BIOSVersion") == 0) return &v.bios_version;
        if (_wcsicmp(name, L"BIOSReleaseDate") == 0) return &v.bios_release_date;
        if (_wcsicmp(name, L"VideoBiosVersion") == 0) return &v.vbe_string;
        if (_wcsicmp(name, L"BaseBoardManufacturer") == 0) return &v.baseboard_manufacturer;
        if (_wcsicmp(name, L"BaseBoardProduct") == 0) return &v.baseboard_product;
        if (_wcsicmp(name, L"BaseBoardVersion") == 0) return &v.baseboard_version;
        if (_wcsicmp(name, L"SystemManufacturer") == 0) return &v.product_vendor;
        if (_wcsicmp(name, L"SystemProductName") == 0) return &v.product_name;
        if (_wcsicmp(name, L"SystemVersion") == 0) return &v.product_version;
    }
    if (subkey_ends_with(subkey, L"SOFTWARE\\WINLICENSE") ||
        subkey_ends_with(subkey, L"SOFTWARE\\WLKT")) {
        if (_wcsicmp(name, L"WLProjectName") == 0) return &v.wl_project;
        if (_wcsicmp(name, L"WLSoftwareName") == 0) return &v.wl_software_name;
        if (_wcsicmp(name, L"WLSoftwareVersion") == 0) return &v.wl_software_version;
        if (_wcsicmp(name, L"WLProtectionDateTime") == 0) return &v.wl_protection_time;
    }
    return nullptr;
}

LSTATUS WINAPI HookRegGetValueW(HKEY key, LPCWSTR subkey, LPCWSTR name, DWORD flags,
                                LPDWORD type, PVOID data, LPDWORD cbData)
{
    if (name && subkey) {
        const std::wstring* fake = pick_fake_subkey(subkey, name);
        if (fake && !fake->empty()) {
            return deliver_string(*fake, is_multi_sz_value(name), type, data, cbData);
        }
    }
    RegGetValueW_t real = real_reg_get();
    if (!real) return ERROR_PROC_NOT_FOUND;
    return real(key, subkey, name, flags, type, data, cbData);
}

// ---- the hook -------------------------------------------------------------
// Answered entirely from the fake set, without calling the real function: the
// old order (real call first, replace after) leaked the real length on the
// size-probe pass, and a fake value longer than the real one could never be
// returned to a caller that allocates exactly what the probe reported.
LSTATUS WINAPI HookRegQueryValueExW(
    HKEY key, LPCWSTR name, LPDWORD reserved, LPDWORD type,
    LPBYTE data, LPDWORD cbData)
{
    if (name) {
        const std::wstring* fake = pick_fake(key, name);
        if (fake && !fake->empty()) {
            return deliver_string(*fake, is_multi_sz_value(name), type, data, cbData);
        }
    }
    RegQueryValueExW_t real = real_reg_query();
    if (!real) return ERROR_PROC_NOT_FOUND;
    return real(key, name, reserved, type, data, cbData);
}

RegQueryValueExW_t real_reg_query() {
    if (g_real) return g_real;
    HMODULE advapi = GetModuleHandleA("advapi32.dll");
    if (!advapi) return nullptr;
    g_real = reinterpret_cast<RegQueryValueExW_t>(
        GetProcAddress(advapi, "RegQueryValueExW"));
    return g_real;
}

// Hook the *body* of a registry API instead of the import tables.
//
// The anticheat in this process resolves APIs itself: it walks the PEB module
// list, hashes every export name with fnv-1a (per-site random basis) and calls
// the address it gets. A pointer obtained that way never passes through any
// module's import table, so every IAT slot we patch is invisible to it - it
// keeps reading the real value while the game and the JVM see the fake.
//
// On Windows 10+ the advapi32 export is a forwarder (`jmp kernelbase!...`),
// which cannot carry a 5-byte rel32 and would be pointless to patch anyway, so
// the implementation in kernelbase is the target. ntguard keeps the first hop
// and the trampoline inside ntdll's image: a prologue check of the hooked
// function then reads as an ordinary kernel32 -> ntdll jump, and a VirtualQuery
// sweep finds no private executable page.
bool hook_registry_body(const char* name, void* hook, void** original) {
    static const char* const kHosts[] = {"kernelbase.dll", "advapi32.dll", nullptr};
    return hook_body(kHosts, name, hook, original);
}

} // namespace

int install() {
    std::lock_guard<std::mutex> lk(g_mtx);
    if (g_active) return g_patch_count;

    // Generate the per-process set before the hook can be reached, so a first
    // read from another thread never pays for the initialisation.
    values();

    int hooked = 0;
    void* trampoline = nullptr;

    // Body hooks first: only these cover a caller that resolved the API through
    // the PEB export tables instead of an import table.
    if (hook_registry_body("RegQueryValueExW",
                           reinterpret_cast<void*>(&HookRegQueryValueExW), &trampoline)) {
        g_real = reinterpret_cast<RegQueryValueExW_t>(trampoline);
        ++hooked;
    }
    trampoline = nullptr;
    if (hook_registry_body("RegGetValueW",
                           reinterpret_cast<void*>(&HookRegGetValueW), &trampoline)) {
        g_real_reg_get = reinterpret_cast<RegGetValueW_t>(trampoline);
        ++hooked;
    }

    // Whatever the body hook could not take still gets the import-table patch,
    // which at least covers the game and the JVM. Never both for one function:
    // a body hook plus an IAT hook on the same callee would forward into the
    // trampoline twice.
    if (!g_real) {
        hooked += install_import("ADVAPI32.dll", "RegQueryValueExW",
                                 reinterpret_cast<void*>(&HookRegQueryValueExW));
    }
    if (!g_real_reg_get) {
        hooked += install_import("ADVAPI32.dll", "RegGetValueW",
                                 reinterpret_cast<void*>(&HookRegGetValueW));
    }

    g_patch_count = hooked;
    g_active = hooked > 0;
    return hooked;
}

bool active() {
    return g_active;
}

} // namespace hwid
