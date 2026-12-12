#pragma once

// Time surface for the injected process.
//
// WinLicense anchors its trial/expiry arithmetic on WLProtectionDateTime (the
// instant the license record was written) and re-reads the clock on every
// check. Two things follow, and both are visible to a scanner that only calls
// GetSystemTimeAsFileTime once:
//
//   1. Moving the clock BACKWARDS makes "elapsed > trial" false for a while,
//      which is the obvious way to extend a trial - and the obvious thing to
//      look for.
//   2. Moving it FORWARDS past the anchor makes the remaining-days value
//      underflow, which reads as a corrupt record rather than a fresh install.
//
// So this surface does not move the clock. It pins a floor: the process never
// sees a time earlier than a fixed instant derived from the profile, and every
// read after that is the real wall clock (monotonic, never decreasing). That is
// the shape a machine that was installed at the anchor and left running would
// present, with no jump discontinuity for a caller to notice.

namespace hwid {

// Install the clock floor. >0 = hooked, 0 = no importer found, -1 = failed.
int install_time();

// True once the floor is live.
bool time_active();

} // namespace hwid
