#pragma once

// Kernel-module enumeration surface.
//
// WinLicense ships a helper driver and asks for it in two ways a user-mode
// spoof otherwise cannot reach:
//
//   * /checkprotection               - is the protection layer intact?
//   * WinLicenseDriverVersion        - which driver build is loaded?
//
// Both resolve through NtQuerySystemInformation(SystemModuleInformation), which
// returns the loaded-module list to anyone, no elevation required. Hiding the
// entry is the only way to answer "the driver is not installed" instead of
// "the driver is installed but something is wrong with it" - the second
// answer is itself the alarm.
//
// Removing an element means compacting the array in place and shrinking both
// NumberOfModules and the caller's ReturnLength: leaving the tail in place
// while claiming a shorter list hands the caller stale records, and a caller
// that trusts ReturnLength reads them.

namespace hwid {

// Install the module-list filter. >0 = hooked, 0 = no reachable entry, -1 = failed.
int install_driver_filter();

// True once the filter is live.
bool driver_filter_active();

// Modules dropped so far (for logging / self check).
int driver_filter_hidden();

} // namespace hwid
