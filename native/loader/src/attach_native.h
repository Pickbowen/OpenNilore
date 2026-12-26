#pragma once

#include <windows.h>

#include <string>

namespace loader {

// Native HotSpot attach client for `jcmd <pid> JVMTI.agent_load <dll>`.
// Speaks the same protocol as the JDK attach library (remote stub into
// jvm.dll!JVM_EnqueueOperation + named pipe reply) without spawning a second
// JVM for jcmd, which is what makes attach take tens of milliseconds instead
// of ~2 seconds. Returns an empty string on success, else an error message.
std::wstring native_jvmti_agent_load(DWORD pid, const std::wstring& dll_path);

} // namespace loader
