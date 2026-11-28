#include "loader.h"
#include "manual_map.h"

#include "early_inject.h"
#include "loader_settings.h"

namespace loader {

std::wstring inject(DWORD pid) {
    const void* dll_data = nullptr;
    size_t dll_size = 0;
    if (!get_embedded_dll(dll_data, dll_size)) {
        return L"Embedded OpenNilore.dll resource not found in loader EXE";
    }
    return inject_in_memory(pid, dll_data, dll_size);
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

} // namespace loader
