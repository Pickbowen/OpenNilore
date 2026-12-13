#pragma once

#include <windows.h>

#include <string>

// JVMTI attach backend.
//
// The remote-thread path has a structural problem that showed up outside this
// project too: a thread the injector creates is not attached to the JVM, so
// native code loaded there that expects a JNIEnv sees NULL. Loading the DLL
// through the attach mechanism removes that entirely - the JVM loads the
// module itself and calls Agent_OnAttach on a thread it owns.
//
// Mechanism: the JDK ships jcmd, which speaks the attach protocol. Running
//   jcmd <pid> JVMTI.agent_load <dll>
// makes the target JVM load the agent. No custom protocol code, no COM.
//
// Cost, stated plainly: the payload must exist as a file for jcmd to load it,
// so this backend writes the DLL to %TEMP% first. The embedded-only property
// of the LoadLibrary / manual-map backends does not hold here.

namespace loader {

// Locate jcmd next to the given java image. Checks bin\jcmd.exe, then
// bin\jre\bin\jcmd.exe, then falls back to whatever PATH resolves.
// Returns false when nothing is found.
bool locate_jcmd(const std::wstring& java_image, std::wstring& out_path);

// Stage the payload to a temp file and ask the target JVM to load it.
// Returns an empty string on success, else a human-readable error.
std::wstring inject_via_jvmti_attach(DWORD pid, const std::wstring& java_image,
                                     const void* dll_bytes, size_t dll_size);

// Remove staged payload copies left behind by earlier runs. Loaded modules
// cannot be deleted while the process runs, so cleanup happens here instead.
void clean_staged_payloads(DWORD keep_for_pid = 0);

} // namespace loader
