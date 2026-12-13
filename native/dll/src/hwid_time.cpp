#include "hwid_time.h"

#include "hwid_hook.h"
#include "iat_patch.h"
#include "openzen.h"
#include "spoof_values.h"

#include <windows.h>

#include <atomic>
#include <mutex>

namespace hwid {

namespace {

using GetSystemTimeAsFileTime_t = void (WINAPI*)(LPFILETIME);
using GetLocalTime_t            = void (WINAPI*)(LPSYSTEMTIME);
using GetSystemTime_t           = void (WINAPI*)(LPSYSTEMTIME);

GetSystemTimeAsFileTime_t g_real_ft = nullptr;
GetLocalTime_t            g_real_local = nullptr;
GetSystemTime_t           g_real_utc = nullptr;

std::mutex    g_mtx;
bool          g_ready = false;
int           g_hits = 0;
std::atomic<bool> g_seen_ft{false};
std::atomic<bool> g_seen_local{false};

// The floor. A fixed calendar instant, resolved once through the Win32
// conversion so no hand-computed FILETIME constant can be off by a DST hour or
// a leap year. 2026-01-02 00:00:00Z sits one day after the profile's
// WLProtectionDateTime (01/01/2026), which is the same relationship a machine
// installed on release day would show.
const FILETIME& frozen_utc() {
    static const FILETIME kFt = [] {
        SYSTEMTIME st{};
        st.wYear = 2026;
        st.wMonth = 1;
        st.wDay = 2;
        st.wHour = 0;
        st.wMinute = 0;
        st.wSecond = 0;
        FILETIME ft{};
        SystemTimeToFileTime(&st, &ft);   // SYSTEMTIME here is UTC
        return ft;
    }();
    return kFt;
}

const SYSTEMTIME& frozen_local() {
    static const SYSTEMTIME kSt = [] {
        FILETIME ft = frozen_utc();
        FILETIME local{};
        FileTimeToLocalFileTime(&ft, &local);
        SYSTEMTIME st{};
        FileTimeToSystemTime(&local, &st);
        return st;
    }();
    return kSt;
}

bool ft_less(const FILETIME& a, const FILETIME& b) {
    if (a.dwHighDateTime != b.dwHighDateTime) return a.dwHighDateTime < b.dwHighDateTime;
    return a.dwLowDateTime < b.dwLowDateTime;
}

void note(const char* what, std::atomic<bool>& flag) {
    if (!flag.exchange(true)) {
        openzen::log::info("HWID time spoof: first %s read floored", what);
    }
}

void WINAPI HookGetSystemTimeAsFileTime(LPFILETIME out) {
    if (g_real_ft) g_real_ft(out);
    if (!out) return;
    const FILETIME& floor = frozen_utc();
    if (ft_less(*out, floor)) {
        note("GetSystemTimeAsFileTime", g_seen_ft);
        *out = floor;
    }
}

void WINAPI HookGetSystemTime(LPSYSTEMTIME out) {
    if (g_real_utc) g_real_utc(out);
    if (!out) return;
    // GetSystemTime returns UTC, so the UTC floor applies directly. Reusing
    // frozen_local() here would shift the floor by the timezone offset.
    FILETIME cur{};
    FILETIME floor = frozen_utc();
    if (SystemTimeToFileTime(out, &cur) && ft_less(cur, floor)) {
        FileTimeToSystemTime(&floor, out);
    }
}

void WINAPI HookGetLocalTime(LPSYSTEMTIME out) {
    if (g_real_local) g_real_local(out);
    if (!out) return;
    const SYSTEMTIME& floor = frozen_local();
    // Full tuple comparison. The first version compared only the date and let
    // same-day reads before the floor through, which is exactly the window a
    // trial check cares about (it reads the clock in seconds, not days).
    // Never convert a local SYSTEMTIME with SystemTimeToFileTime here: that
    // API reinterprets it as UTC and shifts the floor by the timezone offset.
    const bool earlier =
        out->wYear  < floor.wYear  ||
        (out->wYear  == floor.wYear  && out->wMonth   < floor.wMonth)  ||
        (out->wYear  == floor.wYear  && out->wMonth   == floor.wMonth &&
         out->wDay   < floor.wDay)   ||
        (out->wYear  == floor.wYear  && out->wMonth   == floor.wMonth &&
         out->wDay   == floor.wDay   && out->wHour    < floor.wHour)   ||
        (out->wYear  == floor.wYear  && out->wMonth   == floor.wMonth &&
         out->wDay   == floor.wDay   && out->wHour    == floor.wHour &&
         out->wMinute < floor.wMinute) ||
        (out->wYear  == floor.wYear  && out->wMonth   == floor.wMonth &&
         out->wDay   == floor.wDay   && out->wHour    == floor.wHour &&
         out->wMinute == floor.wMinute && out->wSecond < floor.wSecond);
    if (earlier) {
        note("GetLocalTime", g_seen_local);
        *out = floor;
    }
}

} // namespace

int install_time() {
    std::lock_guard<std::mutex> lk(g_mtx);
    if (g_ready) return g_hits;

    HMODULE k32 = GetModuleHandleA("kernel32.dll");
    if (!k32) return -1;
    if (!g_real_ft) {
        g_real_ft = reinterpret_cast<GetSystemTimeAsFileTime_t>(
            GetProcAddress(k32, "GetSystemTimeAsFileTime"));
    }
    if (!g_real_local) {
        g_real_local = reinterpret_cast<GetLocalTime_t>(
            GetProcAddress(k32, "GetLocalTime"));
    }
    if (!g_real_utc) {
        g_real_utc = reinterpret_cast<GetSystemTime_t>(
            GetProcAddress(k32, "GetSystemTime"));
    }

    static const char* const kHosts[] = {"kernelbase.dll", "kernel32.dll", nullptr};
    int hits = 0;
    void* tramp = nullptr;

    if (g_real_ft && hook_body(kHosts, "GetSystemTimeAsFileTime",
                               reinterpret_cast<void*>(&HookGetSystemTimeAsFileTime), &tramp)) {
        // hook_body hands back the trampoline that reaches the original; keep
        // the pointer it gave us so the hook stays a pure floor and not a
        // replacement.
        g_real_ft = reinterpret_cast<GetSystemTimeAsFileTime_t>(tramp);
        ++hits;
    } else if (install_import("KERNEL32.dll", "GetSystemTimeAsFileTime",
                              reinterpret_cast<void*>(&HookGetSystemTimeAsFileTime)) > 0) {
        ++hits;
    }

    if (g_real_local && hook_body(kHosts, "GetLocalTime",
                                  reinterpret_cast<void*>(&HookGetLocalTime), &tramp)) {
        g_real_local = reinterpret_cast<GetLocalTime_t>(tramp);
        ++hits;
    } else if (install_import("KERNEL32.dll", "GetLocalTime",
                              reinterpret_cast<void*>(&HookGetLocalTime)) > 0) {
        ++hits;
    }

    if (g_real_utc && hook_body(kHosts, "GetSystemTime",
                                reinterpret_cast<void*>(&HookGetSystemTime), &tramp)) {
        g_real_utc = reinterpret_cast<GetSystemTime_t>(tramp);
        ++hits;
    } else if (install_import("KERNEL32.dll", "GetSystemTime",
                              reinterpret_cast<void*>(&HookGetSystemTime)) > 0) {
        ++hits;
    }

    if (hits == 0) return -1;
    g_hits = hits;
    g_ready = true;
    return g_hits;
}

bool time_active() {
    return g_ready;
}

} // namespace hwid
