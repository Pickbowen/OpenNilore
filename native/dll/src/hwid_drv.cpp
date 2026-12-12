#include "hwid_drv.h"

#include "hwid_hook.h"
#include "openzen.h"

#include <windows.h>

#include <atomic>
#include <cstring>
#include <mutex>

namespace hwid {

namespace {

// ntdll's definitions are not in the SDK headers; these are the documented
// layouts ntifs.h uses and NtQuerySystemInformation returns verbatim.
struct RtlProcessModuleInformation {
    HANDLE  Section;
    PVOID   MappedBase;
    PVOID   ImageBase;
    ULONG   ImageSize;
    ULONG   Flags;
    USHORT  LoadOrderIndex;
    USHORT  InitOrderIndex;
    USHORT  LoadCount;
    USHORT  OffsetToFileName;
    UCHAR   FullPathName[256];
};

struct RtlProcessModules {
    ULONG NumberOfModules;
    RtlProcessModuleInformation Modules[1];
};

constexpr ULONG kSystemModuleInformation = 0xB;

using NtQuerySystemInformation_t = LONG (WINAPI*)(ULONG, PVOID, ULONG, PULONG);

NtQuerySystemInformation_t g_real = nullptr;
std::mutex    g_mtx;
bool          g_ready = false;
std::atomic<int> g_hidden{0};

bool match_at_i(const char* p, const char* needle, size_t n) {
    for (size_t k = 0; k < n; ++k) {
        char a = p[k];
        char b = needle[k];
        if (!a) return false;            // never read past the caller's string
        if (a >= 'A' && a <= 'Z') a = static_cast<char>(a - 'A' + 'a');
        if (b >= 'A' && b <= 'Z') b = static_cast<char>(b - 'A' + 'a');
        if (a != b) return false;
    }
    return true;
}

bool contains_i(const char* hay, const char* needle) {
    if (!hay || !needle) return false;
    const size_t n = std::strlen(needle);
    if (n == 0) return false;
    for (const char* p = hay; *p; ++p) {
        if (match_at_i(p, needle, n)) return true;
    }
    return false;
}

// Only the three names that actually belong to this protection layer. "wl" or
// a bare "drv" substring would also match unrelated vendor drivers (WLAN,
// watchdogs), and hiding a driver the machine really has is a contradiction of
// its own.
bool is_protection_driver(const RtlProcessModuleInformation& m) {
    const char* path = reinterpret_cast<const char*>(m.FullPathName);
    return contains_i(path, "winlicense") ||
           contains_i(path, "oreans") ||
           contains_i(path, "xprot");
}

LONG WINAPI HookNtQuerySystemInformation(ULONG cls, PVOID buf, ULONG len, PULONG ret) {
    if (!g_real) return static_cast<LONG>(0xC0000001L);   // STATUS_UNSUCCESSFUL

    const LONG st = g_real(cls, buf, len, ret);
    if (cls != kSystemModuleInformation || !buf || st < 0) return st;
    if (len < sizeof(RtlProcessModules)) return st;

    auto* mods = static_cast<RtlProcessModules*>(buf);
    const ULONG total = mods->NumberOfModules;
    if (total == 0) return st;
    // Guard against a truncated buffer: the caller may have asked for a prefix.
    const ULONG max_in_buffer =
        static_cast<ULONG>((len - offsetof(RtlProcessModules, Modules)) /
                           sizeof(RtlProcessModuleInformation));
    const ULONG count = total < max_in_buffer ? total : max_in_buffer;

    ULONG write = 0;
    ULONG removed = 0;
    for (ULONG i = 0; i < count; ++i) {
        if (is_protection_driver(mods->Modules[i])) {
            ++removed;
            continue;
        }
        if (write != i) mods->Modules[write] = mods->Modules[i];
        ++write;
    }
    if (removed == 0) return st;

    mods->NumberOfModules = write;
    // Shrink the reported length by exactly the bytes no longer present, so a
    // caller that allocates from ReturnLength gets a list that ends where the
    // array ends. Leaving the old length while compacting is worse than not
    // filtering: the tail is stale records that still describe the driver.
    if (ret) {
        const ULONG dropped = removed * static_cast<ULONG>(sizeof(RtlProcessModuleInformation));
        *ret = (*ret > dropped) ? (*ret - dropped) : 0;
    }
    const int now = g_hidden.fetch_add(static_cast<int>(removed)) + static_cast<int>(removed);
    if (now == static_cast<int>(removed)) {
        openzen::log::info("HWID driver filter: hid %lu module(s) from SystemModuleInformation",
                           static_cast<unsigned long>(removed));
    }
    return st;
}

} // namespace

int install_driver_filter() {
    std::lock_guard<std::mutex> lk(g_mtx);
    if (g_ready) return 1;

    HMODULE ntdll = GetModuleHandleA("ntdll.dll");
    if (!ntdll) return -1;
    g_real = reinterpret_cast<NtQuerySystemInformation_t>(
        GetProcAddress(ntdll, "NtQuerySystemInformation"));
    if (!g_real) return -1;

    static const char* const kHosts[] = {"ntdll.dll", nullptr};
    void* tramp = nullptr;
    if (hook_body(kHosts, "NtQuerySystemInformation",
                  reinterpret_cast<void*>(&HookNtQuerySystemInformation), &tramp)) {
        g_real = reinterpret_cast<NtQuerySystemInformation_t>(tramp);
        g_ready = true;
        return 1;
    }
    return -1;
}

bool driver_filter_active() {
    return g_ready;
}

int driver_filter_hidden() {
    return g_hidden.load();
}

} // namespace hwid
