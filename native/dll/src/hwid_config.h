#pragma once

#include <string>

// Configuration for the HWID spoof.
//
// This used to be a file plus environment variables. It is now a constant
// defined in hwid_config.cpp: every failure attributed to "the spoof is not
// running" turned out to live in this layer, and a switch with one useful
// setting does not justify a file, a parser and four environment variables.
//
// The shipped value is: enabled, surface = wmi (the only one that changes no
// executable byte in the process).

namespace hwid {

struct Config {
    bool enabled = true;
    // Must match make_config() in hwid_config.cpp; that function is the one
    // that actually decides. Kept in sync so a reader of this header is not
    // misled about which surfaces are armed.
    //
    // "wmi"/"wmipx" touch no executable byte: the spoof lives in a COM dispatch
    // slot, so a code-integrity or prologue check finds nothing. Every other
    // surface patches a live function and is visible to a prologue byte-hash.
    //
    // The list must stay all-or-nothing: faking one source of an identifier
    // while another source still reports the real value is a contradiction, and
    // spotting a contradiction is all an anticheat needs.
    std::wstring surfaces = L"wmi,wmipx,smbios,net,reg,disk";
    bool force_get_hook = false;   // skip in-place Put, intercept Get directly
    bool verbose = false;          // log every hook decision

    // ---- network capture / forge -------------------------------------
    //
    // MaxHook resolves every import by hashing export names, so an IAT patch
    // never reaches it; hooking the export bodies does (see hwid_report.cpp).
    //
    // 0 = capture only. Every WinHTTP call is logged and nothing is altered.
    //     This is the default because a payload that sees a refused connection
    //     treats it as a protection failure and exits the host within ~50 ms.
    // 1 = forge. Hosts matching report_hosts are answered locally with a
    //     synthetic 200; no socket is opened and every other host still passes
    //     through untouched.
    //
    // Only telemetry-class endpoints can be forged safely: a licence response
    // that is signed cannot be forged, and faking it turns "no network" into
    // "invalid licence" - a louder signal than no spoof at all.
    int report_mode = 0;
    std::wstring report_hosts;     // comma/semicolon separated substrings

    // Drop licence values that disagree with the spoofed profile.
    //
    // Off by default. Deleting the stored WL* record makes a machine that was
    // already activated read as "not licensed", so the default has to be
    // "leave it alone": only a machine whose record was written under the real
    // fingerprint needs the reset, and that is a decision the operator makes.
    bool wl_reset_cache = false;

    // Extra seed mixed into the fake-identity derivation.
    //
    // Without it the fake set is a pure function of the real hardware: the same
    // machine derives the same fake forever, which is good for "does not look
    // like a VM" and useless for "the account got banned, I need a new
    // machine". Changing this value rotates every derived identifier while
    // keeping them internally consistent and stable between runs.
    unsigned long long seed = 0;   // 0 = derive from the hardware only (legacy)
};

const Config& config();

// True when `name` (wmi / net / reg / smbios / disk / wmipx) is in the active
// surface list.
bool surface_on(const char* name);

// Absolute path of the ini, or empty when none was found. Logged at startup so
// it is obvious which configuration was in effect.
const std::wstring& config_path();

} // namespace hwid
