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

    // Read the whole file (capped). A fixed 4 KB buffer silently missed the
    // switch whenever settings.json had grown past it, and the failure mode was
    // invisible: the spoof stayed at its compiled-in default and the log said
    // nothing about why.
    static char buf[64 * 1024];
    DWORD read = 0;
    const BOOL ok = ReadFile(file, buf, sizeof buf - 1, &read, nullptr);
    CloseHandle(file);
    if (!ok || read == 0) return fallback;
    buf[read] = 0;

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
    // THE LIST BELOW IS THE WHOLE CONTRACT: a surface whose name is missing
    // here is never armed, no matter what the rest of the module contains.
    // (This is exactly how the WMI vtable spoof - the primary surface - sat
    // unused as dead code while the list shipped as "smbios,net".)
    //
    // THE LIST MUST BE ALL-OR-NOTHING, and that is the most important property
    // of this file. Every identifier below is readable from more than one
    // place, and spoof_values.h states the reason plainly: an anticheat does
    // not need to prove a value is wrong, only that two values disagree.
    //
    //   machine UUID  : WMI Win32_ComputerSystemProduct.UUID | SMBIOS type 1
    //   BIOS serial   : WMI Win32_BIOS.SerialNumber          | SMBIOS type 1
    //   board serial  : WMI Win32_BaseBoard.SerialNumber     | SMBIOS type 2
    //   disk serial   : WMI Win32_DiskDrive.SerialNumber     | DeviceIoControl
    //   volume serial : registry MountedDevices              | GetVolumeInformationW
    //   MAC           : GetAdaptersAddresses                 | GetAdaptersInfo
    //   MachineGuid   : registry only (no second source)
    //
    // "wmi only" is therefore NOT the stealthy subset it looks like: it fakes
    // the WMI answer while SMBIOS still reports the real UUID, which is a
    // contradiction. The old default ("smbios,net") had the same defect
    // mirrored - fake SMBIOS, real WMI. Either every source of an identifier is
    // faked or none is; anything in between is a stronger signal than no spoof.
    //
    //   wmi    COM dispatch-slot spoof. No executable byte touched, so a
    //          prologue or code-integrity check has nothing to find.
    //   wmipx  legacy COM proxy; only used when the vtable surface failed.
    //   smbios GetSystemFirmwareTable - required for the UUID/serial pairs.
    //   disk   DeviceIoControl + GetVolumeInformationW - same reason.
    //   net    iphlpapi!GetAdaptersAddresses - MAC.
    //   reg    MachineGuid / ProductId / ComputerName / registry volume serial
    //          + HKLM\HARDWARE\DESCRIPTION\System\BIOS (BIOSVersion, VBE string,
    //          board/system model). The anticheat imports RegCloseKey, i.e. it
    //          does read the registry - a live MaxHook dump shows the firmware
    //          strings cached in its working set.
    //   wl     WinLicense licence record (WLProjectName / WLSoftwareName /
    //          WLSoftwareVersion / WLProtectionDateTime) + the WinLicenseInstance
    //          mutex. Not hardware, but the licence is machine-bound, so a
    //          record written under the real id contradicts the spoofed one.
    //   time   clock floor. WLProtectionDateTime makes the trial arithmetic
    //          clock-dependent; a floor keeps it from underflowing without ever
    //          moving the clock backwards.
    //   drv    NtQuerySystemInformation(SystemModuleInformation) - drops the
    //          protection driver from the module list, which is what
    //          /checkprotection and WinLicenseDriverVersion read.
    //
    // Every surface except wmi/wmipx patches a live function and is therefore
    // visible to a first-N-bytes hash of that function's prologue: a trampoline
    // hides where the jump goes, not that the jump exists. That cost is accepted
    // because the consistency win above is worth more.
    //
    // The two CPU fields stay real regardless: ProcessorId is a CPUID dump and
    // ProcessorNameString is the brand string from the same instruction. Faking
    // either contradicts a `cpuid` the scanner can run in one line.
    //
    // The order here mirrors install_hwid_surfaces(): clock first (so every
    // later read lands on a stable time line), then the registry/identity
    // surfaces, then the heavy COM one.
    c.surfaces = L"time,report,reg,wl,smbios,drv,disk,net,wmi,wmipx";
    c.force_get_hook = false;
    c.verbose = false;
    c.seed = kIdentitySeed;
    // Capture-only by default. Flipping this to 1 makes the surface answer the
    // hosts listed in report_hosts locally instead of letting them connect; the
    // list ships empty so nothing is forged until the capture log says which
    // endpoints are licence checks and which are telemetry.
    c.report_mode = 0;
    c.report_hosts.clear();
    // See hwid_config.h: deleting the licence record is opt-in, because it
    // reads as "not licensed" on a machine that was already activated.
    c.wl_reset_cache = false;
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
