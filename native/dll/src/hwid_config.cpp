#include "hwid_config.h"

#include <windows.h>
#include <cstring>
#include <string>

namespace hwid {

namespace {

// Honour the loader's HWID Spoof switch. The loader writes it to
// %APPDATA%\6b1e0d4a\settings.json; the game process reads the same file at
// load time, so a toggle takes effect on the next launch without the loader and
// the DLL needing a shared channel. Missing or unreadable file keeps the
// compiled-in default.
//
// The directory used to be "OpenNilore". It is now an opaque token so that a
// %APPDATA% enumeration does not hand over a folder named after this client;
// the loader migrates the old file on first run (see loader_settings.cpp).
bool read_spoof_switch(bool fallback) {
    wchar_t base[MAX_PATH * 2] = {0};
    const DWORD n = GetEnvironmentVariableW(L"APPDATA", base,
                                            static_cast<DWORD>(sizeof base / sizeof base[0]));
    if (n == 0 || n >= sizeof base / sizeof base[0]) return fallback;

    const std::wstring path = std::wstring(base) + L"\\6b1e0d4a\\settings.json";
    HANDLE file = CreateFileW(path.c_str(), GENERIC_READ,
                              FILE_SHARE_READ | FILE_SHARE_WRITE, nullptr,
                              OPEN_EXISTING, FILE_ATTRIBUTE_NORMAL, nullptr);
    if (file == INVALID_HANDLE_VALUE) return fallback;

    char buf[4096] = {0};
    DWORD read = 0;
    const BOOL ok = ReadFile(file, buf, sizeof buf - 1, &read, nullptr);
    CloseHandle(file);
    if (!ok || read == 0) return fallback;

    const char* key = std::strstr(buf, "\"hwidSpoof\"");
    if (!key) return fallback;
    const char* colon = std::strchr(key, ':');
    if (!colon) return fallback;
    ++colon;
    while (*colon == ' ' || *colon == '\t') ++colon;
    if (std::strncmp(colon, "true", 4) == 0) return true;
    if (std::strncmp(colon, "false", 5) == 0) return false;
    return fallback;
}

// The whole configuration surface used to be a file plus four environment
// variables. It is now a constant.
//
// Why: every "the spoof did not do anything" report in this client's history
// traced back to the configuration layer rather than to the hooks - a file
// written with LF that the Windows profile APIs could not split, a stale copy
// in a second directory, an environment variable left over from an experiment.
// None of that is worth keeping for a switch that only has one useful setting.
//
// Change these constants and rebuild if the behaviour ever needs to differ.
constexpr bool kEnabled = true;              // enabled unless the loader switch says no
constexpr unsigned long long kIdentitySeed = 0;  // 0 = derive from the hardware

Config make_config() {
    Config c;
    c.enabled = read_spoof_switch(kEnabled);
    // wmi only.
    //
    // It is the one surface that changes no executable byte anywhere. The MAC
    // surface needs a code-level hook (its caller resolves the import itself,
    // so an IAT patch never reaches it), and every session that had a signed
    // module modified was flagged, while the session that ran with nothing
    // modified was not. Given that evidence, 3 of the 6 collected fields -
    // UUID, disk serial, board serial - are worth more than a 4th field bought
    // with a modified image.
    //
    // The two CPU fields are left real regardless: ProcessorId is a CPUID dump
    // and ProcessorNameString is the brand string from the same instruction.
    // Faking either contradicts a `cpuid` the scanner can run in one line.
    c.surfaces = L"smbios,net";
    c.force_get_hook = false;
    c.verbose = false;
    c.seed = kIdentitySeed;
    return c;
}

} // namespace

const Config& config() {
    static const Config c = make_config();
    return c;
}

// Kept for the log line's format string. There is no file any more.
const std::wstring& config_path() {
    static const std::wstring kNone;
    return kNone;
}

bool surface_on(const char* name) {
    const Config& c = config();
    if (!c.enabled) return false;
    if (!name) return false;

    const std::wstring& list = c.surfaces;
    if (list == L"all") return true;
    if (list == L"none") return false;

    const size_t n = std::strlen(name);
    size_t i = 0;
    while (i < list.size()) {
        while (i < list.size() && (list[i] == L' ' || list[i] == L',')) ++i;
        const size_t start = i;
        while (i < list.size() && list[i] != L',' && list[i] != L' ') ++i;
        const size_t len = i - start;
        if (len == n) {
            bool same = true;
            for (size_t k = 0; k < n; ++k) {
                const wchar_t a = static_cast<wchar_t>(
                    static_cast<unsigned char>(name[k]));
                wchar_t b = list[start + k];
                if (b >= L'A' && b <= L'Z') b = static_cast<wchar_t>(b - L'A' + L'a');
                wchar_t al = a;
                if (al >= L'A' && al <= L'Z') al = static_cast<wchar_t>(al - L'A' + L'a');
                if (al != b) { same = false; break; }
            }
            if (same) return true;
        }
    }
    return false;
}

} // namespace hwid
