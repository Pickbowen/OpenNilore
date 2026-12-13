#pragma once

#include <windows.h>

// Network capture / forge surface (route 2 of the injection plan).
//
// MaxHook resolves every import by hashing export names - a live dump of the
// decompressed payload contains no API names at all - so an IAT patch never
// reaches it. What it does do, after the hash matches, is call the real export
// body. Hooking those bodies is therefore the only entry point that works, and
// it also happens to be the least visible: nothing in any import table changes.
//
// Two facts make this surface cheap:
//
//   * WinHTTP decrypts TLS itself, so WinHttpSendRequest / WinHttpWriteData give
//     the plaintext request and WinHttpReadData gives the plaintext response.
//     No proxy, no certificate, no MITM.
//
//   * winhttp.dll is force-loaded into this process by the payload's own import
//     shim (it imports WinHttpCloseHandle, a deliberate load-only import). We
//     LoadLibrary it ourselves first, so the hooks are seated before the payload
//     ever resolves an address out of its export table.
//
// Modes (hwid::Config::report_mode):
//   0 capture  - log every WinHTTP call, change nothing. Default.
//   1 forge    - for hosts matching report_hosts, answer locally with a
//                synthetic 200 and never open a socket; every other host is
//                still captured and passed through untouched.
//
// Capture is the default on purpose: a payload that sees a refused connection
// treats it as a protection failure and terminates the host process within
// ~50 ms (measured). Reading the traffic first is what tells us which endpoints
// are licence checks and which are telemetry - only the latter can be faked
// without a signature check failing.

namespace hwid {

// Install the capture hooks. >0 = number of entry points hooked, -1 = failed.
int install_report();

// True once at least one capture hook is live.
bool report_active();

// Events captured so far (for the startup log line).
int report_events();

} // namespace hwid
