#pragma once

// WinLicense license surface.
//
// The licence record is not hardware, but MaxHook binds it to the same "one
// machine" set: WLProjectName / WLSoftwareName / WLSoftwareVersion identify the
// product and WLProtectionDateTime anchors the trial clock. Two things have to
// happen for that record to be consistent with the spoofed hardware:
//
//   1. The registry reads must answer with the profile values. That part lives
//      in hwid_hook.cpp (pick_fake / pick_fake_subkey), because the same
//      RegQueryValueExW hook covers both surfaces.
//
//   2. A record written under the REAL fingerprint must not survive. The
//      licence is machine-bound, so a stale record says "this machine was
//      already bound to <real id>" and every later check compares the spoofed
//      id against it. That is a contradiction that exists before the first
//      hook runs, so no hook can repair it - the values have to be removed once
//      and rebuilt.
//
// And one runtime behaviour matters more than the record:
//
//   3. WinLicenseInstance is a named mutex. A leftover instance makes the new
//      process read ERROR_ALREADY_EXISTS on its first CreateMutexW and treat
//      itself as a second copy, which is the multi-instance check firing on a
//      machine that only has one instance.

namespace hwid {

// Drop licence values that disagree with the profile. Call BEFORE any hook is
// installed (it needs the real registry values to compare against) and before
// install_wl(). Returns the number of values deleted.
int wl_reset_stale_cache();

// Install the mutex surface. >0 = hooked, 0 = no importer, -1 = failed.
int install_wl();

// True once the mutex surface is live.
bool wl_active();

} // namespace hwid
