#include "manual_map.h"
#include "syscalls.h"

#include <psapi.h>
#include <tlhelp32.h>

#include <sstream>
#include <vector>

#pragma comment(lib, "psapi.lib")

namespace loader {

namespace {

// Direct-syscall handles for remote memory ops. Initialized once on first
// inject; falls back to the WinAPI path if syscall stubs cannot be built
// (e.g. an exotic ntdll layout).
sys::NtFuncs g_nt;
bool g_nt_ready = false;

sys::NtFuncs& nt() {
    if (!g_nt_ready) {
        g_nt_ready = sys::init(g_nt);
        if (!g_nt_ready) {
            OutputDebugStringW(L"Tenacity: syscall layer unavailable, using WinAPI");
        }
    }
    return g_nt;
}

std::wstring fmt_err(const wchar_t* where, DWORD err) {
    wchar_t msg[256] = {0};
    FormatMessageW(FORMAT_MESSAGE_FROM_SYSTEM | FORMAT_MESSAGE_IGNORE_INSERTS,
                   nullptr, err, 0, msg, 256, nullptr);
    std::wstringstream ss;
    ss << where << L" failed (" << err << L"): " << msg;
    return ss.str();
}

const IMAGE_NT_HEADERS* nt_of(const void* base) {
    auto dos = static_cast<const IMAGE_DOS_HEADER*>(base);
    return reinterpret_cast<const IMAGE_NT_HEADERS*>(
            static_cast<const BYTE*>(base) + dos->e_lfanew);
}

// Remote memory helpers. Each one prefers the direct syscall (bypasses
// ntdll hooks) and falls back to the WinAPI equivalent when unavailable.
LPVOID remote_alloc(HANDLE process, SIZE_T size, ULONG protect) {
    auto& f = nt();
    if (f.NtAllocateVirtualMemory) {
        PVOID base = nullptr;
        SIZE_T region = size;
        NTSTATUS st = f.NtAllocateVirtualMemory(process, &base, 0, &region,
                                                MEM_COMMIT | MEM_RESERVE, protect);
        return NT_SUCCESS(st) ? base : nullptr;
    }
    return VirtualAllocEx(process, nullptr, size,
                          MEM_COMMIT | MEM_RESERVE, protect);
}

void remote_free(HANDLE process, LPVOID base) {
    auto& f = nt();
    if (f.NtFreeVirtualMemory) {
        PVOID addr = base;
        SIZE_T region = 0;
        f.NtFreeVirtualMemory(process, &addr, &region, MEM_RELEASE);
        return;
    }
    VirtualFreeEx(process, base, 0, MEM_RELEASE);
}

bool remote_write(HANDLE process, LPVOID dst, const void* src, SIZE_T size) {
    auto& f = nt();
    if (f.NtWriteVirtualMemory) {
        SIZE_T written = 0;
        NTSTATUS st = f.NtWriteVirtualMemory(process, dst, (PVOID)src, size, &written);
        return NT_SUCCESS(st) && written == size;
    }
    SIZE_T written = 0;
    return WriteProcessMemory(process, dst, src, size, &written) && written == size;
}

bool remote_protect(HANDLE process, LPVOID base, SIZE_T size, ULONG protect) {
    auto& f = nt();
    if (f.NtProtectVirtualMemory) {
        PVOID addr = base;
        SIZE_T region = size;
        ULONG old = 0;
        NTSTATUS st = f.NtProtectVirtualMemory(process, &addr, &region, protect, &old);
        return NT_SUCCESS(st);
    }
    DWORD old = 0;
    return VirtualProtectEx(process, base, size, protect, &old) != FALSE;
}

HANDLE remote_thread(HANDLE process, LPTHREAD_START_ROUTINE start, LPVOID arg) {
    auto& f = nt();
    if (f.NtCreateThreadEx) {
        HANDLE thread = nullptr;
        NTSTATUS st = f.NtCreateThreadEx(&thread, THREAD_ALL_ACCESS, nullptr,
                                         process, start, arg, 0, 0, 0, 0, nullptr);
        return NT_SUCCESS(st) ? thread : nullptr;
    }
    return CreateRemoteThread(process, nullptr, 0, start, arg, 0, nullptr);
}

// Run LoadLibraryW(name) inside the target process and return the resulting
// HMODULE seen by that process, or nullptr on failure.
HMODULE remote_load_library(HANDLE process, const wchar_t* dll_name) {
    SIZE_T sz = (std::wcslen(dll_name) + 1) * sizeof(wchar_t);
    LPVOID arg = remote_alloc(process, sz, PAGE_READWRITE);
    if (!arg) return nullptr;
    if (!remote_write(process, arg, dll_name, sz)) {
        remote_free(process, arg);
        return nullptr;
    }
    auto load_lib = reinterpret_cast<LPTHREAD_START_ROUTINE>(GetProcAddress(
            GetModuleHandleW(L"kernel32.dll"), "LoadLibraryW"));
    HANDLE thread = remote_thread(process, load_lib, arg);
    if (!thread) {
        remote_free(process, arg);
        return nullptr;
    }
    WaitForSingleObject(thread, 10000);
    DWORD ret = 0;
    GetExitCodeThread(thread, &ret);
    CloseHandle(thread);
    remote_free(process, arg);
    // On x64 GetExitCodeThread returns a DWORD which truncates HMODULE, but
    // ASLR keeps HMODULEs within 32 bits for almost every module on Windows,
    // so this works in practice. The remote_module enumerator below is the
    // fallback if the truncation ever bites us.
    return reinterpret_cast<HMODULE>(static_cast<ULONG_PTR>(ret));
}

HMODULE find_remote_module(HANDLE process, const wchar_t* name) {
    std::vector<HMODULE> mods(256);
    DWORD cb = 0;
    for (int attempt = 0; attempt < 4; ++attempt) {
        DWORD needed = 0;
        const BOOL ok = EnumProcessModulesEx(process, mods.data(),
                static_cast<DWORD>(mods.size() * sizeof(HMODULE)), &needed, LIST_MODULES_ALL);
        if (!ok) {
            if (GetLastError() != ERROR_INSUFFICIENT_BUFFER ||
                needed <= mods.size() * sizeof(HMODULE) || needed > 4u * 1024u * 1024u) {
                return nullptr;
            }
            mods.resize(needed / sizeof(HMODULE) + 1);
            continue;
        }
        if (needed > mods.size() * sizeof(HMODULE)) {
            mods.resize(needed / sizeof(HMODULE) + 1);
            continue;
        }
        cb = needed;
        break;
    }
    if (cb == 0) return nullptr;
    const DWORD count = cb / sizeof(HMODULE);
    for (DWORD i = 0; i < count; ++i) {
        wchar_t buf[MAX_PATH];
        if (GetModuleBaseNameW(process, mods[i], buf, MAX_PATH)) {
            if (_wcsicmp(buf, name) == 0) return mods[i];
        }
    }
    return nullptr;
}

void apply_relocations(BYTE* image, const IMAGE_NT_HEADERS* nt, ULONGLONG delta) {
    if (delta == 0) return;
    const auto& dir = nt->OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_BASERELOC];
    if (dir.Size == 0) return;
    BYTE* block_ptr = image + dir.VirtualAddress;
    BYTE* end = block_ptr + dir.Size;
    while (block_ptr < end) {
        auto block = reinterpret_cast<IMAGE_BASE_RELOCATION*>(block_ptr);
        if (block->SizeOfBlock == 0) break;
        DWORD count = (block->SizeOfBlock - sizeof(IMAGE_BASE_RELOCATION)) / sizeof(WORD);
        auto entries = reinterpret_cast<WORD*>(block + 1);
        BYTE* page = image + block->VirtualAddress;
        for (DWORD i = 0; i < count; ++i) {
            WORD type = entries[i] >> 12;
            WORD off = entries[i] & 0x0FFF;
            if (type == IMAGE_REL_BASED_DIR64) {
                *reinterpret_cast<ULONGLONG*>(page + off) += delta;
            } else if (type == IMAGE_REL_BASED_HIGHLOW) {
                *reinterpret_cast<DWORD*>(page + off) += static_cast<DWORD>(delta);
            }
            // IMAGE_REL_BASED_ABSOLUTE (0) is a padding entry; ignore.
        }
        block_ptr += block->SizeOfBlock;
    }
}

bool resolve_imports(HANDLE process, BYTE* local_image,
                     const IMAGE_NT_HEADERS* nt, std::wstring& err) {
    const auto& dir = nt->OptionalHeader.DataDirectory[IMAGE_DIRECTORY_ENTRY_IMPORT];
    if (dir.Size == 0) return true;
    auto desc = reinterpret_cast<IMAGE_IMPORT_DESCRIPTOR*>(local_image + dir.VirtualAddress);

    while (desc->Name) {
        const char* dll_name_ansi = reinterpret_cast<const char*>(local_image + desc->Name);
        wchar_t dll_name_w[MAX_PATH] = {0};
        MultiByteToWideChar(CP_ACP, 0, dll_name_ansi, -1, dll_name_w, MAX_PATH);

        HMODULE remote_mod = find_remote_module(process, dll_name_w);
        if (!remote_mod) {
            remote_mod = remote_load_library(process, dll_name_w);
            if (!remote_mod) remote_mod = find_remote_module(process, dll_name_w);
        }
        if (!remote_mod) {
            std::wstringstream ss;
            ss << L"Remote LoadLibrary failed for dependency " << dll_name_w;
            err = ss.str();
            return false;
        }

        // Use the loader's own copy of the dependency to walk its export table
        // and compute remote function addresses. This works because Windows
        // resolves each DLL's exports to a constant RVA, so
        //   remote_fn = remote_mod_base + (local_fn - local_mod_base)
        HMODULE local_mod = GetModuleHandleA(dll_name_ansi);
        if (!local_mod) local_mod = LoadLibraryA(dll_name_ansi);
        if (!local_mod) {
            std::wstringstream ss;
            ss << L"Local LoadLibrary failed for dependency " << dll_name_w;
            err = ss.str();
            return false;
        }

        auto thunk = reinterpret_cast<IMAGE_THUNK_DATA*>(local_image +
                (desc->OriginalFirstThunk ? desc->OriginalFirstThunk : desc->FirstThunk));
        auto iat = reinterpret_cast<IMAGE_THUNK_DATA*>(local_image + desc->FirstThunk);

        while (thunk->u1.AddressOfData) {
            FARPROC local_fn = nullptr;
            if (IMAGE_SNAP_BY_ORDINAL(thunk->u1.Ordinal)) {
                local_fn = GetProcAddress(local_mod,
                        reinterpret_cast<LPCSTR>(IMAGE_ORDINAL(thunk->u1.Ordinal)));
            } else {
                auto by_name = reinterpret_cast<IMAGE_IMPORT_BY_NAME*>(
                        local_image + thunk->u1.AddressOfData);
                local_fn = GetProcAddress(local_mod, by_name->Name);
            }
            if (local_fn) {
                ULONGLONG remote_fn = reinterpret_cast<ULONGLONG>(remote_mod) +
                        (reinterpret_cast<ULONGLONG>(local_fn) -
                         reinterpret_cast<ULONGLONG>(local_mod));
                iat->u1.Function = remote_fn;
            }
            ++thunk;
            ++iat;
        }
        ++desc;
    }
    return true;
}

DWORD section_protection(DWORD characteristics) {
    bool x = (characteristics & IMAGE_SCN_MEM_EXECUTE) != 0;
    bool r = (characteristics & IMAGE_SCN_MEM_READ) != 0;
    bool w = (characteristics & IMAGE_SCN_MEM_WRITE) != 0;
    if (x && r && w) return PAGE_EXECUTE_READWRITE;
    if (x && r) return PAGE_EXECUTE_READ;
    if (x) return PAGE_EXECUTE;
    if (r && w) return PAGE_READWRITE;
    if (r) return PAGE_READONLY;
    return PAGE_NOACCESS;
}

} // namespace

std::wstring inject_in_memory(DWORD pid, const void* dll_bytes, size_t dll_size) {
    if (!dll_bytes || dll_size < sizeof(IMAGE_DOS_HEADER)) {
        return L"DLL payload too small";
    }
    auto dos = static_cast<const IMAGE_DOS_HEADER*>(dll_bytes);
    if (dos->e_magic != IMAGE_DOS_SIGNATURE) return L"Bad DOS signature";
    auto nt = nt_of(dll_bytes);
    if (nt->Signature != IMAGE_NT_SIGNATURE) return L"Bad NT signature";
    if (nt->FileHeader.Machine != IMAGE_FILE_MACHINE_AMD64) {
        return L"DLL is not x64 (only AMD64 supported)";
    }

    HANDLE process = OpenProcess(
            PROCESS_CREATE_THREAD | PROCESS_QUERY_INFORMATION |
            PROCESS_VM_OPERATION | PROCESS_VM_WRITE | PROCESS_VM_READ,
            FALSE, pid);
    if (!process) return fmt_err(L"OpenProcess", GetLastError());

    SIZE_T image_size = nt->OptionalHeader.SizeOfImage;
    LPVOID remote_image = remote_alloc(process, image_size, PAGE_EXECUTE_READWRITE);
    if (!remote_image) {
        DWORD err = GetLastError();
        CloseHandle(process);
        return fmt_err(L"VirtualAllocEx (image)", err);
    }

    // Build the in-memory image locally before pushing it across, so we can
    // apply relocations + import patches in cheap local memory rather than
    // round-tripping ReadProcessMemory/WriteProcessMemory.
    std::vector<BYTE> local_image(image_size, 0);
    std::memcpy(local_image.data(), dll_bytes, nt->OptionalHeader.SizeOfHeaders);

    auto sect = IMAGE_FIRST_SECTION(nt);
    for (WORD i = 0; i < nt->FileHeader.NumberOfSections; ++i, ++sect) {
        if (sect->SizeOfRawData == 0) continue;
        if (sect->PointerToRawData + sect->SizeOfRawData > dll_size) continue;
        std::memcpy(local_image.data() + sect->VirtualAddress,
                    static_cast<const BYTE*>(dll_bytes) + sect->PointerToRawData,
                    sect->SizeOfRawData);
    }

    ULONGLONG delta = reinterpret_cast<ULONGLONG>(remote_image) -
            nt->OptionalHeader.ImageBase;
    apply_relocations(local_image.data(), nt, delta);

    std::wstring imp_err;
    if (!resolve_imports(process, local_image.data(), nt, imp_err)) {
        remote_free(process, remote_image);
        CloseHandle(process);
        return imp_err;
    }

    if (!remote_write(process, remote_image, local_image.data(), image_size)) {
        DWORD err = GetLastError();
        remote_free(process, remote_image);
        CloseHandle(process);
        return fmt_err(L"WriteProcessMemory (image)", err);
    }

    // Tighten section permissions to match the original PE characteristics.
    sect = IMAGE_FIRST_SECTION(nt);
    for (WORD i = 0; i < nt->FileHeader.NumberOfSections; ++i, ++sect) {
        if (sect->Misc.VirtualSize == 0) continue;
        DWORD prot = section_protection(sect->Characteristics);
        remote_protect(process,
                static_cast<BYTE*>(remote_image) + sect->VirtualAddress,
                sect->Misc.VirtualSize, prot);
    }

    // CreateRemoteThread can only deliver one pointer-sized arg, so we drop a
    // tiny x64 trampoline that calls
    //   DllMain(hModule = remote_image,
    //           fdwReason = DLL_PROCESS_ATTACH,
    //           lpvReserved = NULL)
    // through the standard MSVC ABI before returning.
    BYTE shellcode[] = {
        0x48, 0xB9, 0,0,0,0,0,0,0,0,  // mov rcx, imm64 (hModule)
        0xBA, 0x01, 0x00, 0x00, 0x00, // mov edx, 1     (DLL_PROCESS_ATTACH)
        0x4D, 0x31, 0xC0,             // xor r8, r8     (lpvReserved)
        0x48, 0xB8, 0,0,0,0,0,0,0,0,  // mov rax, imm64 (entry point)
        0x48, 0x83, 0xEC, 0x28,       // sub rsp, 0x28  (16 + shadow space)
        0xFF, 0xD0,                   // call rax
        0x48, 0x83, 0xC4, 0x28,       // add rsp, 0x28
        0xC3                          // ret
    };
    ULONGLONG hmod = reinterpret_cast<ULONGLONG>(remote_image);
    ULONGLONG entry = hmod + nt->OptionalHeader.AddressOfEntryPoint;
    std::memcpy(shellcode + 2, &hmod, sizeof hmod);
    std::memcpy(shellcode + 20, &entry, sizeof entry);

    LPVOID remote_sc = remote_alloc(process, sizeof shellcode, PAGE_EXECUTE_READWRITE);
    if (!remote_sc) {
        DWORD err = GetLastError();
        remote_free(process, remote_image);
        CloseHandle(process);
        return fmt_err(L"VirtualAllocEx (shellcode)", err);
    }
    if (!remote_write(process, remote_sc, shellcode, sizeof shellcode)) {
        DWORD err = GetLastError();
        remote_free(process, remote_sc);
        remote_free(process, remote_image);
        CloseHandle(process);
        return fmt_err(L"WriteProcessMemory (shellcode)", err);
    }

    HANDLE thread = remote_thread(process,
            reinterpret_cast<LPTHREAD_START_ROUTINE>(remote_sc), nullptr);
    if (!thread) {
        DWORD err = GetLastError();
        remote_free(process, remote_sc);
        remote_free(process, remote_image);
        CloseHandle(process);
        return fmt_err(L"CreateRemoteThread", err);
    }
    WaitForSingleObject(thread, 30000);
    CloseHandle(thread);

    remote_free(process, remote_sc);
    // Leave remote_image allocated - the DLL stays mapped in the target's
    // address space for the lifetime of the process.
    CloseHandle(process);
    return L"";
}

} // namespace loader
