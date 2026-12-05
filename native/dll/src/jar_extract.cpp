#include "openzen.h"
#include "resource.h"

#include <vector>

namespace openzen::jar {

namespace {

const void* find_rcdata(HMODULE module_base, WORD id, DWORD& out_size) {
    out_size = 0;
    auto base = reinterpret_cast<BYTE*>(module_base);
    auto dos = reinterpret_cast<PIMAGE_DOS_HEADER>(base);
    if (dos->e_magic != IMAGE_DOS_SIGNATURE) return nullptr;
    auto nt = reinterpret_cast<PIMAGE_NT_HEADERS>(base + dos->e_lfanew);
    if (nt->Signature != IMAGE_NT_SIGNATURE) return nullptr;

    const auto& res_dir = nt->OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_RESOURCE];
    if (res_dir.Size == 0) return nullptr;
    BYTE* root_base = base + res_dir.VirtualAddress;

    auto find_id_child = [&](PIMAGE_RESOURCE_DIRECTORY dir, WORD wanted_id)
            -> PIMAGE_RESOURCE_DIRECTORY_ENTRY {
        auto entry = reinterpret_cast<PIMAGE_RESOURCE_DIRECTORY_ENTRY>(dir + 1);
        WORD total = dir->NumberOfNamedEntries + dir->NumberOfIdEntries;
        for (WORD i = dir->NumberOfNamedEntries; i < total; ++i) {
            auto e = entry + i;
            if (!e->NameIsString && e->Id == wanted_id) return e;
        }
        return nullptr;
    };

    auto root = reinterpret_cast<PIMAGE_RESOURCE_DIRECTORY>(root_base);
    auto type_entry = find_id_child(root, 10);
    if (!type_entry || !type_entry->DataIsDirectory) return nullptr;

    auto name_dir = reinterpret_cast<PIMAGE_RESOURCE_DIRECTORY>(
            root_base + type_entry->OffsetToDirectory);
    auto name_entry = find_id_child(name_dir, id);
    if (!name_entry || !name_entry->DataIsDirectory) return nullptr;

    auto lang_dir = reinterpret_cast<PIMAGE_RESOURCE_DIRECTORY>(
            root_base + name_entry->OffsetToDirectory);
    WORD lang_count = lang_dir->NumberOfNamedEntries + lang_dir->NumberOfIdEntries;
    if (lang_count == 0) return nullptr;
    auto lang_entry = reinterpret_cast<PIMAGE_RESOURCE_DIRECTORY_ENTRY>(lang_dir + 1);
    auto data_entry = reinterpret_cast<PIMAGE_RESOURCE_DATA_ENTRY>(
            root_base + lang_entry->OffsetToData);

    out_size = data_entry->Size;
    return base + data_entry->OffsetToData;
}

} // namespace

void random_token(wchar_t* out, int len) {
    static const wchar_t kChars[] = L"abcdefghijklmnopqrstuvwxyz0123456789";
    LARGE_INTEGER pc;
    QueryPerformanceCounter(&pc);
    unsigned long long seed = static_cast<unsigned long long>(pc.QuadPart)
            ^ (static_cast<unsigned long long>(GetCurrentProcessId()) << 32)
            ^ static_cast<unsigned long long>(GetTickCount64());
    for (int i = 0; i < len; ++i) {
        seed = seed * 6364136223846793005ULL + 1442695040888963407ULL;
        out[i] = kChars[(seed >> 33) % 36];
    }
    out[len] = 0;
}

bool write_resource(_In_ WORD id, _In_ const wchar_t* /*tag*/, std::wstring& out_path) {
    DWORD size = 0;
    const void* data = find_rcdata(g_self_module, id, size);
    if (!data || size == 0) {
        log::error("PE resource lookup (RT_RCDATA) failed for id %u", (unsigned)id);
        return false;
    }

    wchar_t tmp[MAX_PATH];
    const DWORD tmp_len = GetTempPathW(MAX_PATH, tmp);
    if (tmp_len == 0 || tmp_len >= MAX_PATH) {
        log::error("GetTempPath failed or too long: %lu", (unsigned long)tmp_len);
        return false;
    }

    wchar_t token[17];
    random_token(token, 16);

    wchar_t path[MAX_PATH * 2];
    const int written_len = std::swprintf(path, sizeof path / sizeof path[0],
                                          L"%s%s.tmp", tmp, token);
    if (written_len <= 0 || written_len >= (int)(sizeof path / sizeof path[0])) {
        log::error("temp path too long");
        return false;
    }

    HANDLE file = INVALID_HANDLE_VALUE;
    for (int attempt = 0; attempt < 4; ++attempt) {
        file = CreateFileW(path, GENERIC_WRITE,
                           FILE_SHARE_READ | FILE_SHARE_DELETE, nullptr, CREATE_NEW,
                           FILE_ATTRIBUTE_TEMPORARY | FILE_ATTRIBUTE_NOT_CONTENT_INDEXED,
                           nullptr);
        if (file != INVALID_HANDLE_VALUE) break;
        if (GetLastError() != ERROR_FILE_EXISTS) break;
        random_token(token, 16);
        if (std::swprintf(path, sizeof path / sizeof path[0], L"%s%s.tmp", tmp, token) <= 0) {
            break;
        }
    }
    if (file == INVALID_HANDLE_VALUE) {
        log::error("CreateFile %ls failed: %lu", path, GetLastError());
        return false;
    }

    DWORD written = 0;
    BOOL ok = WriteFile(file, data, size, &written, nullptr);
    CloseHandle(file);
    if (!ok || written != size) {
        log::error("WriteFile %ls failed: %lu", path, GetLastError());
        DeleteFileW(path);
        return false;
    }

    out_path.assign(path);
    log::info("Extracted resource %u (%lu bytes)", (unsigned)id, (unsigned long)size);
    return true;
}

void delete_silently(const std::wstring& path) {
    if (path.empty()) return;
    if (DeleteFileW(path.c_str())) return;

    wchar_t tmp[MAX_PATH];
    const DWORD tmp_len = GetTempPathW(MAX_PATH, tmp);
    if (tmp_len == 0 || tmp_len >= MAX_PATH) {
        log::error("could not unlink %ls and no usable temp dir", path.c_str());
        return;
    }

    wchar_t token[17];
    random_token(token, 16);
    wchar_t target[MAX_PATH * 2];
    if (std::swprintf(target, sizeof target / sizeof target[0], L"%s%s.tmp", tmp, token) <= 0) {
        log::error("could not unlink %ls", path.c_str());
        return;
    }

    if (MoveFileExW(path.c_str(), target, MOVEFILE_REPLACE_EXISTING)) return;

    HANDLE file = CreateFileW(path.c_str(), GENERIC_WRITE,
                              FILE_SHARE_READ | FILE_SHARE_WRITE | FILE_SHARE_DELETE,
                              nullptr, OPEN_EXISTING, FILE_ATTRIBUTE_NORMAL, nullptr);
    if (file != INVALID_HANDLE_VALUE) {
        LARGE_INTEGER size{};
        if (GetFileSizeEx(file, &size)) {
            std::vector<char> zeros(64 * 1024, 0);
            LARGE_INTEGER pos{};
            pos.QuadPart = 0;
            SetFilePointerEx(file, pos, nullptr, FILE_BEGIN);
            for (long long left = size.QuadPart; left > 0; ) {
                const DWORD chunk = (DWORD)(left < (long long)zeros.size()
                                            ? left : (long long)zeros.size());
                DWORD written = 0;
                if (!WriteFile(file, zeros.data(), chunk, &written, nullptr) || written == 0) break;
                left -= written;
            }
        }
        CloseHandle(file);
    }
    log::error("could not unlink extracted jar %ls", path.c_str());
}

bool extract_embedded(std::wstring& out_path) {
    return write_resource(IDR_NILORE_JAR, nullptr, out_path);
}

bool extract_embedded_agent(std::wstring& out_path) {
    return write_resource(IDR_NILORE_AGENT, nullptr, out_path);
}

} // namespace openzen::jar
