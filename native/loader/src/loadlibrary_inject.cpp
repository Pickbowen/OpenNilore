#include "loadlibrary_inject.h"

#include "diag_log.h"
#include "inject_support.h"

#include <psapi.h>
#include <tlhelp32.h>

#include <QString>

#include <vector>

namespace loader {

namespace {

std::wstring fmt_err(const wchar_t* where, DWORD err)
{
    wchar_t msg[256] = {0};
    FormatMessageW(FORMAT_MESSAGE_FROM_SYSTEM | FORMAT_MESSAGE_IGNORE_INSERTS,
                   nullptr, err, 0, msg, 256, nullptr);
    std::wstring out = where;
    out += L" failed (";
    out += std::to_wstring(err);
    out += L"): ";
    out += msg;
    return out;
}

bool write_file(const std::wstring& path, const void* data, size_t size)
{
    HANDLE file = CreateFileW(path.c_str(), GENERIC_WRITE, 0, nullptr,
                              CREATE_ALWAYS, FILE_ATTRIBUTE_NORMAL, nullptr);
    if (file == INVALID_HANDLE_VALUE) return false;

    const BYTE* cursor = static_cast<const BYTE*>(data);
    size_t left = size;
    bool ok = true;
    while (left > 0) {
        const DWORD chunk = static_cast<DWORD>(left > 0x100000 ? 0x100000 : left);
        DWORD written = 0;
        if (!WriteFile(file, cursor, chunk, &written, nullptr) || written != chunk) {
            ok = false;
            break;
        }
        cursor += chunk;
        left -= chunk;
    }
    CloseHandle(file);
    return ok;
}

bool remote_load_library(HANDLE process, DWORD pid, const std::wstring& dll_path,
                         std::wstring& err)
{
    const SIZE_T bytes = (dll_path.size() + 1) * sizeof(wchar_t);
    void* arg = VirtualAllocEx(process, nullptr, bytes, MEM_COMMIT | MEM_RESERVE,
                               PAGE_READWRITE);
    if (!arg) {
        err = fmt_err(L"VirtualAllocEx (path)", GetLastError());
        return false;
    }

    SIZE_T written = 0;
    if (!WriteProcessMemory(process, arg, dll_path.c_str(), bytes, &written) ||
        written != bytes) {
        err = fmt_err(L"WriteProcessMemory (path)", GetLastError());
        VirtualFreeEx(process, arg, 0, MEM_RELEASE);
        return false;
    }

    auto load = reinterpret_cast<void*>(GetProcAddress(
        GetModuleHandleW(L"kernel32.dll"), "LoadLibraryW"));

    DWORD exit_code = 0;
    DWORD thread_err = 0;
    const bool ran = remote_call(process, pid, load, arg, 10000, &exit_code, &thread_err);
    VirtualFreeEx(process, arg, 0, MEM_RELEASE);

    if (!ran) {
        err = explain_win32(L"remote thread", thread_err);
        return false;
    }
    if (exit_code == 0 && !module_loaded_in(pid, L"OpenNilore.dll")) {
        err = L"LoadLibraryW returned NULL in the target (dependency missing or load refused)";
        return false;
    }
    return true;
}

}

bool module_loaded_in(DWORD pid, const wchar_t* name)
{
    HANDLE snap = CreateToolhelp32Snapshot(TH32CS_SNAPMODULE | TH32CS_SNAPMODULE32, pid);
    if (snap == INVALID_HANDLE_VALUE) return false;

    MODULEENTRY32W entry;
    entry.dwSize = sizeof(entry);
    bool found = false;
    if (Module32FirstW(snap, &entry)) {
        do {
            if (_wcsicmp(entry.szModule, name) == 0) { found = true; break; }
        } while (Module32NextW(snap, &entry));
    }
    CloseHandle(snap);
    return found;
}

std::wstring inject_via_loadlibrary(unsigned long pid, const void* dll_bytes, size_t dll_size)
{
    if (!dll_bytes || dll_size < sizeof(IMAGE_DOS_HEADER)) return L"payload too small";

    enable_debug_privilege();

    HANDLE process = OpenProcess(PROCESS_CREATE_THREAD | PROCESS_QUERY_INFORMATION |
                                     PROCESS_VM_OPERATION | PROCESS_VM_WRITE |
                                     PROCESS_VM_READ,
                                 FALSE, DWORD(pid));
    if (!process) return explain_win32(L"OpenProcess", GetLastError());

    bool target_x86 = false;
    if (target_bitness(process, target_x86) && target_x86) {
        CloseHandle(process);
        return L"Target is a 32-bit Java process; this build ships an x64 payload";
    }

    std::wstring error;
    wchar_t temp[MAX_PATH] = {0};
    const DWORD tempLen = GetTempPathW(MAX_PATH, temp);
    if (tempLen == 0 || tempLen >= MAX_PATH) {
        CloseHandle(process);
        return fmt_err(L"GetTempPath", GetLastError());
    }

    std::wstring dir = temp;
    dir += L"nilore_";
    dir += std::to_wstring(pid);
    dir += L"_";
    dir += std::to_wstring(GetTickCount64() & 0xFFFFFF);
    CreateDirectoryW(dir.c_str(), nullptr);

    const std::wstring dll_path = dir + L"\\OpenNilore.dll";
    if (!write_file(dll_path, dll_bytes, dll_size)) {
        const DWORD err = GetLastError();
        CloseHandle(process);
        return fmt_err(L"write payload", err);
    }
    diag::note(QStringLiteral("payload 释放到 %1").arg(QString::fromStdWString(dll_path)));

    const bool ok = remote_load_library(process, DWORD(pid), dll_path, error);
    CloseHandle(process);

    if (!ok) return error;

    MoveFileExW(dll_path.c_str(), nullptr, MOVEFILE_DELAY_UNTIL_REBOOT);
    diag::note(QStringLiteral("LoadLibraryW 注入成功"));
    return std::wstring();
}

}
