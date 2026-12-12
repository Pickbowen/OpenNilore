#pragma once

#include <windows.h>
#include <string>
#include <vector>

namespace loader {

struct JavaProcess {
    DWORD pid;
    std::wstring image_name;
    std::wstring command_line;
    std::wstring window_title;
    std::wstring window_class;
};

struct WindowInfo {
    std::wstring title;
    std::wstring class_name;
};

// Enumerate processes whose image is javaw.exe / java.exe.
std::vector<JavaProcess> list_java_processes();

// Working directory the target process was started with (PEB CurrentDirectory).
// Empty when it cannot be read.
std::wstring read_working_directory(HANDLE process);

// Environment block of the target process (PEB ProcessParameters.Environment), in
// the UTF-16 "KEY=VALUE\0...\0\0" form CreateProcess wants. Empty when it cannot
// be read or does not validate.
std::vector<wchar_t> read_environment_block(HANDLE process);

// Map the embedded OpenNilore.dll directly into the target process and run its
// DllMain via shellcode. The DLL bytes never touch disk. Returns an empty
// string on success or a human-readable error message.
std::wstring inject(DWORD pid);

// Inject with respect to the Native Bypass setting: when it is on, the instance is
// relaunched as CREATE_SUSPENDED and the DLL is mapped in before any of the game's
// own code runs. Falls back to a plain injection into the running process when the
// relaunch is not possible, so a bypass failure never leaves the user with nothing.
// out_pid receives the pid that actually holds the DLL (the new one after a relaunch).
std::wstring inject_with_bypass(DWORD pid, const std::wstring& command_line, DWORD& out_pid);

// ---- external payloads -----------------------------------------------------
//
// The loader ships one embedded payload, but the HWID spoof also has to be
// applied to a payload that is not ours (MaxHook.dll, produced by the same
// vendor as the anti-cheat under study). Reading it from disk keeps the code
// path identical: the bytes go through the same loadlibrary/manual-map pair, so
// nothing about the injection mechanics changes - only where the image comes
// from.

// Read a DLL from disk. Refuses files over `max_bytes` so a wrong pick cannot
// spend the whole address space.
bool read_file_bytes(const std::wstring& path, std::vector<BYTE>& out,
                     size_t max_bytes = 256u * 1024 * 1024);

// Inject a DLL from disk. Returns an empty string on success.
std::wstring inject_file(DWORD pid, const std::wstring& dll_path);

// Two-stage injection, in this order:
//
//   1. the spoofer (our DLL: it arms the HWID surfaces),
//   2. wait until that module is actually in the target's module list,
//   3. the payload (MaxHook).
//
// The order is not a preference. The payload reads the machine fingerprint as
// soon as its entry point runs, so a spoof installed afterwards only changes
// what the *next* launch sees. Waiting on the module list rather than on a
// timer is what makes step 2 deterministic - the spoofer installs its hooks
// from its own entry point, so "module present" is the first moment the
// surfaces can be armed.
std::wstring inject_pair(DWORD pid, const std::wstring& spoofer_path,
                         const std::wstring& payload_path, DWORD wait_ms = 5000);

// True when the process is still alive after `ms` (or exits gracefully inside
// that window). Used to tell "payload refused this host" from "injection failed".
bool still_alive(DWORD pid, DWORD ms);

// Wait until `name` appears in the target's module list. Returns false on timeout.
bool wait_for_module(DWORD pid, const wchar_t* name, DWORD timeout_ms);

// Return a pointer into the loader EXE's resource section that holds the
// embedded OpenNilore.dll along with its byte size. The pointer remains valid
// for the lifetime of the loader process.
bool get_embedded_dll(const void*& out_data, size_t& out_size);

// Walk top-level windows and return the title + class name of the most
// informative window belonging to the given pid (longest title wins).
// Returns empty strings if none found.
WindowInfo window_info_for(DWORD pid);

} // namespace loader
