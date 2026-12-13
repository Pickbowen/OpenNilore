#include "loader.h"
#include "attach_inject.h"
#include "manual_map.h"

#include "diag_log.h"
#include "early_inject.h"
#include "loadlibrary_inject.h"
#include "loader_settings.h"

namespace loader {

std::wstring inject(DWORD pid) {
    const void* dll_data = nullptr;
    size_t dll_size = 0;
    if (!get_embedded_dll(dll_data, dll_size)) {
        return L"Embedded OpenNilore.dll resource not found in loader EXE";
    }

    if (module_loaded_in(pid, L"OpenNilore.dll")) {
        diag::note(QStringLiteral("目标已加载 OpenNilore.dll，跳过重复注入"));
        return std::wstring();
    }

    // The target's own image path tells us which JVM to ask, so read it once
    // and reuse it for the attach backend.
    std::wstring java_image;
    {
        HANDLE process = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, FALSE, pid);
        if (process) {
            wchar_t buf[MAX_PATH * 2] = {0};
            DWORD size = static_cast<DWORD>(sizeof buf / sizeof buf[0]);
            if (QueryFullProcessImageNameW(process, 0, buf, &size)) {
                java_image.assign(buf, size);
            }
            CloseHandle(process);
        }
    }

    // Attach first. It hands the module to the JVM, which loads it on a thread
    // it owns and calls Agent_OnAttach there - so any native code that expects
    // a live JNIEnv gets one. The remote-thread backends below cannot offer
    // that, which is why they are fallbacks rather than the default.
    if (loader_settings::inject_mode() != 2 && !java_image.empty()) {
        std::wstring attach_err =
            inject_via_jvmti_attach(pid, java_image, dll_data, dll_size);
        if (attach_err.empty()) return attach_err;
        diag::note(QStringLiteral("JVMTI attach 失败，回退: ")
                   + QString::fromStdWString(attach_err));
        if (loader_settings::inject_mode() == 1) return attach_err;
    }

    std::wstring fast = inject_via_loadlibrary(pid, dll_data, dll_size);
    if (fast.empty()) return fast;

    diag::note(QStringLiteral("LoadLibrary 路径失败，回退 manual map: ") + QString::fromStdWString(fast));
    std::wstring slow = inject_in_memory(pid, dll_data, dll_size);
    if (slow.empty()) return slow;

    return fast;
}

std::wstring inject_with_bypass(DWORD pid, const std::wstring& command_line,
                                DWORD& out_pid) {
    out_pid = pid;

    // Fast path first: a plain map into the process that is already running is
    // the quickest thing the loader can do, and on an unprotected instance it
    // succeeds immediately. Restarting the game suspended is only worth its
    // cost when the direct map is actually refused.
    std::wstring direct = inject(pid);
    if (direct.empty()) {
        return direct;
    }

    if (!loader_settings::is_native_bypass_enabled() || command_line.empty()) {
        return direct;
    }

    DWORD new_pid = 0;
    std::wstring early = inject_early(pid, command_line, new_pid);
    if (early.empty()) {
        out_pid = new_pid;
        return early;
    }

    // Both paths refused: report why the direct one failed, it is the one the
    // user is looking at.
    return direct;
}

// ---- external payloads -----------------------------------------------------

namespace {
std::wstring base_name(const std::wstring& path) {
    const size_t pos = path.find_last_of(L"\\/");
    return pos == std::wstring::npos ? path : path.substr(pos + 1);
}
} // namespace

bool read_file_bytes(const std::wstring& path, std::vector<BYTE>& out, size_t max_bytes) {
    out.clear();
    HANDLE file = CreateFileW(path.c_str(), GENERIC_READ, FILE_SHARE_READ, nullptr,
                              OPEN_EXISTING, FILE_ATTRIBUTE_NORMAL, nullptr);
    if (file == INVALID_HANDLE_VALUE) return false;

    LARGE_INTEGER size{};
    if (!GetFileSizeEx(file, &size) || size.QuadPart <= 0 ||
        static_cast<unsigned long long>(size.QuadPart) > max_bytes) {
        CloseHandle(file);
        return false;
    }
    out.resize(static_cast<size_t>(size.QuadPart));
    DWORD read = 0;
    const BOOL ok = ReadFile(file, out.data(), static_cast<DWORD>(out.size()), &read, nullptr);
    CloseHandle(file);
    if (!ok || read != out.size()) {
        out.clear();
        return false;
    }
    return true;
}

bool still_alive(DWORD pid, DWORD ms) {
    HANDLE h = OpenProcess(SYNCHRONIZE | PROCESS_QUERY_LIMITED_INFORMATION, FALSE, pid);
    if (!h) return false;
    const DWORD wait = WaitForSingleObject(h, ms);
    // WAIT_TIMEOUT means it is still running; WAIT_OBJECT_0 means it exited.
    CloseHandle(h);
    return wait == WAIT_TIMEOUT;
}

bool wait_for_module(DWORD pid, const wchar_t* name, DWORD timeout_ms) {
    for (DWORD waited = 0; waited <= timeout_ms; waited += 100) {
        if (module_loaded_in(pid, name)) return true;
        Sleep(100);
    }
    return module_loaded_in(pid, name);
}

std::wstring inject_file(DWORD pid, const std::wstring& dll_path) {
    std::vector<BYTE> bytes;
    if (!read_file_bytes(dll_path, bytes)) {
        return L"cannot read payload: " + dll_path;
    }

    // manual_map cannot map the same module twice, and a second LoadLibrary
    // would just bump the refcount - either way the payload's entry point runs
    // once. Skip instead of pretending to have re-injected.
    const std::wstring name = base_name(dll_path);
    if (module_loaded_in(pid, name.c_str())) {
        diag::note(QStringLiteral("目标已加载 %1，跳过重复注入")
                       .arg(QString::fromStdWString(name)));
        return std::wstring();
    }

    std::wstring fast = inject_via_loadlibrary(pid, bytes.data(), bytes.size());
    if (fast.empty()) return fast;

    diag::note(QStringLiteral("LoadLibrary 路径失败，回退 manual map: ")
               + QString::fromStdWString(fast));
    std::wstring slow = inject_in_memory(pid, bytes.data(), bytes.size());
    if (slow.empty()) return slow;
    return fast;
}

std::wstring inject_pair(DWORD pid, const std::wstring& spoofer_path,
                         const std::wstring& payload_path, DWORD wait_ms) {
    // 1. Spoofer first. Its hooks are installed from its entry point, so the
    //    moment it is in the module list the surfaces are live.
    std::wstring err = inject_file(pid, spoofer_path);
    if (!err.empty()) return L"spoofer: " + err;

    // 2. Wait for the module rather than sleeping a fixed amount: on a cold
    //    JVM the DllMain can take a while, and injecting the payload before the
    //    hooks exist defeats the whole ordering.
    const std::wstring spoof_name = base_name(spoofer_path);
    if (!wait_for_module(pid, spoof_name.c_str(), wait_ms)) {
        return L"spoofer loaded but did not appear in the module list within "
             + std::to_wstring(wait_ms) + L" ms";
    }

    // 3. Payload. Anything it reads from here on is the spoofed set.
    err = inject_file(pid, payload_path);
    if (!err.empty()) return L"payload: " + err;
    return std::wstring();
}

} // namespace loader
