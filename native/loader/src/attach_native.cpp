#include "attach_native.h"

#include <sddl.h>

#include <cstdio>
#include <cstring>
#include <string>

namespace loader {

namespace {

struct AttachBlock {
    void* get_module_handle;
    void* get_proc_address;
    char jvm_lib[16];
    char func1[32];
    char func2[32];
    char cmd[16];
    char arg[3][1024];
    char pipename[256];
};

using EnqueueOperationFn = DWORD (WINAPI*)(char*, char*, char*, char*, char*);

#pragma code_seg(push, ".ozstub")
#pragma optimize("", off)
#pragma runtime_checks("", off)
#pragma check_stack(off)
extern "C" __declspec(noinline) DWORD WINAPI attach_thread_stub(AttachBlock* p) {
    using GetModuleHandleFn = HMODULE (WINAPI*)(LPCSTR);
    using GetProcAddressFn = FARPROC (WINAPI*)(HMODULE, LPCSTR);
    auto get_handle = reinterpret_cast<GetModuleHandleFn>(p->get_module_handle);
    auto get_proc = reinterpret_cast<GetProcAddressFn>(p->get_proc_address);
    HMODULE h = get_handle(p->jvm_lib);
    if (!h) return 200;
    auto fn = reinterpret_cast<EnqueueOperationFn>(get_proc(h, p->func1));
    if (!fn) fn = reinterpret_cast<EnqueueOperationFn>(get_proc(h, p->func2));
    if (!fn) return 201;
    return fn(p->cmd, p->arg[0], p->arg[1], p->arg[2], p->pipename);
}
extern "C" __declspec(noinline) void attach_thread_stub_end(void* p) {
    *static_cast<volatile unsigned*>(p) = 0x0A11CE5u;
}
#pragma check_stack
#pragma runtime_checks("", restore)
#pragma optimize("", on)
#pragma code_seg(pop)

void copy_cstr(char* dst, size_t cap, const char* src) {
    if (!cap || !src) return;
    const size_t n = std::strlen(src);
    const size_t copy = n < cap - 1 ? n : cap - 1;
    std::memcpy(dst, src, copy);
    dst[copy] = '\0';
}

HANDLE create_attach_pipe(std::string& pipename) {
    static LONG counter = 0;
    const unsigned r = (static_cast<unsigned>(GetCurrentProcessId()) * 2654435761u)
                     ^ static_cast<unsigned>(GetTickCount())
                     ^ (static_cast<unsigned>(InterlockedIncrement(&counter)) * 40503u);
    char name[128];
    std::snprintf(name, sizeof name, "\\\\.\\pipe\\javatool%u", r & 0x7FFFFFFFu);
    pipename = name;

    wchar_t wname[128];
    if (MultiByteToWideChar(CP_ACP, 0, name, -1, wname, 128) <= 0) {
        return INVALID_HANDLE_VALUE;
    }

    PSECURITY_DESCRIPTOR sd = nullptr;
    if (!ConvertStringSecurityDescriptorToSecurityDescriptorW(
            L"D:(A;OICI;GRGW;;;WD)(A;OICI;GA;;;SY)(A;OICI;GA;;;BA)",
            SDDL_REVISION_1, &sd, nullptr)) {
        sd = nullptr;
    }
    SECURITY_ATTRIBUTES sa{};
    sa.nLength = sizeof sa;
    sa.lpSecurityDescriptor = sd;

    HANDLE pipe = CreateNamedPipeW(
        wname,
        PIPE_ACCESS_INBOUND | FILE_FLAG_OVERLAPPED,
        PIPE_TYPE_BYTE | PIPE_READMODE_BYTE | PIPE_WAIT,
        1, 128, 8192, NMPWAIT_USE_DEFAULT_WAIT,
        sd ? &sa : nullptr);
    if (sd) LocalFree(sd);
    return pipe;
}

std::wstring widen_ascii(const std::string& s, size_t limit = 160) {
    std::wstring out;
    const size_t n = s.size() < limit ? s.size() : limit;
    out.reserve(n);
    for (size_t i = 0; i < n; ++i) {
        const unsigned char c = static_cast<unsigned char>(s[i]);
        out.push_back((c == '\r' || c == '\n') ? L' ' : static_cast<wchar_t>(c));
    }
    return out;
}

} // namespace

std::wstring native_jvmti_agent_load(DWORD pid, const std::wstring& dll_path) {
    char path_ansi[1024] = {0};
    const int path_len = WideCharToMultiByte(CP_ACP, 0, dll_path.c_str(), -1,
                                             path_ansi, sizeof path_ansi, nullptr, nullptr);
    if (path_len <= 0 || path_len >= static_cast<int>(sizeof path_ansi)) {
        return L"payload path too long for the attach command";
    }
    if (std::strchr(path_ansi, ' ') != nullptr) {
        return L"payload path contains spaces (attach command splits on spaces)";
    }

    std::string pipename;
    HANDLE pipe = create_attach_pipe(pipename);
    if (pipe == INVALID_HANDLE_VALUE) {
        return L"CreateNamedPipe failed (" + std::to_wstring(GetLastError()) + L")";
    }

    HANDLE process = OpenProcess(PROCESS_ALL_ACCESS, FALSE, pid);
    if (!process) {
        const DWORD e = GetLastError();
        CloseHandle(pipe);
        return L"OpenProcess failed (" + std::to_wstring(e) + L")";
    }

    const BYTE* stub = reinterpret_cast<const BYTE*>(&attach_thread_stub);
    const BYTE* stub_end = reinterpret_cast<const BYTE*>(&attach_thread_stub_end);
    const ptrdiff_t stub_len = stub_end - stub;
    if (stub_len <= 16 || stub_len > 512) {
        CloseHandle(process);
        CloseHandle(pipe);
        return L"attach stub layout unavailable";
    }

    AttachBlock block{};
    block.get_module_handle = reinterpret_cast<void*>(
        GetProcAddress(GetModuleHandleW(L"kernel32.dll"), "GetModuleHandleA"));
    block.get_proc_address = reinterpret_cast<void*>(
        GetProcAddress(GetModuleHandleW(L"kernel32.dll"), "GetProcAddress"));
    copy_cstr(block.jvm_lib, sizeof block.jvm_lib, "jvm.dll");
    copy_cstr(block.func1, sizeof block.func1, "JVM_EnqueueOperation");
    copy_cstr(block.func2, sizeof block.func2, "_JVM_EnqueueOperation@20");
    copy_cstr(block.cmd, sizeof block.cmd, "jcmd");
    char command[1024];
    std::snprintf(command, sizeof command, "JVMTI.agent_load %s", path_ansi);
    copy_cstr(block.arg[0], sizeof block.arg[0], command);
    copy_cstr(block.pipename, sizeof block.pipename, pipename.c_str());

    void* remote_block = VirtualAllocEx(process, nullptr, sizeof(AttachBlock),
                                        MEM_COMMIT | MEM_RESERVE, PAGE_READWRITE);
    void* remote_code = remote_block
        ? VirtualAllocEx(process, nullptr, static_cast<SIZE_T>(stub_len),
                         MEM_COMMIT | MEM_RESERVE, PAGE_EXECUTE_READWRITE)
        : nullptr;
    if (!remote_block || !remote_code) {
        const DWORD e = GetLastError();
        if (remote_code) VirtualFreeEx(process, remote_code, 0, MEM_RELEASE);
        if (remote_block) VirtualFreeEx(process, remote_block, 0, MEM_RELEASE);
        CloseHandle(process);
        CloseHandle(pipe);
        return L"VirtualAllocEx failed (" + std::to_wstring(e) + L")";
    }

    if (!WriteProcessMemory(process, remote_block, &block, sizeof block, nullptr) ||
        !WriteProcessMemory(process, remote_code, stub,
                            static_cast<SIZE_T>(stub_len), nullptr)) {
        const DWORD e = GetLastError();
        VirtualFreeEx(process, remote_code, 0, MEM_RELEASE);
        VirtualFreeEx(process, remote_block, 0, MEM_RELEASE);
        CloseHandle(process);
        CloseHandle(pipe);
        return L"WriteProcessMemory failed (" + std::to_wstring(e) + L")";
    }

    HANDLE thread = CreateRemoteThread(
        process, nullptr, 0,
        reinterpret_cast<LPTHREAD_START_ROUTINE>(remote_code), remote_block, 0, nullptr);
    if (!thread) {
        const DWORD e = GetLastError();
        VirtualFreeEx(process, remote_code, 0, MEM_RELEASE);
        VirtualFreeEx(process, remote_block, 0, MEM_RELEASE);
        CloseHandle(process);
        CloseHandle(pipe);
        return L"CreateRemoteThread failed (" + std::to_wstring(e) + L")";
    }

    const DWORD wait = WaitForSingleObject(thread, 5000);
    DWORD exit_code = 0;
    if (wait == WAIT_OBJECT_0) GetExitCodeThread(thread, &exit_code);
    CloseHandle(thread);
    VirtualFreeEx(process, remote_code, 0, MEM_RELEASE);
    VirtualFreeEx(process, remote_block, 0, MEM_RELEASE);
    CloseHandle(process);

    if (wait != WAIT_OBJECT_0) {
        CloseHandle(pipe);
        return L"attach enqueue thread timed out";
    }
    if (exit_code != 0) {
        CloseHandle(pipe);
        switch (exit_code) {
            case 200: return L"jvm.dll is not loaded in the target process";
            case 201: return L"target VM has no JVM_EnqueueOperation (attach unsupported)";
            case 100: return L"attach listener disabled in the target VM";
            case 101: return L"attach listener out of operation slots";
            case 102: return L"attach command argument rejected";
            case 103: return L"attach listener internal error";
            default:
                return L"attach enqueue failed (code " + std::to_wstring(exit_code) + L")";
        }
    }

    HANDLE event = CreateEventW(nullptr, TRUE, FALSE, nullptr);
    if (!event) {
        CloseHandle(pipe);
        return L"CreateEvent failed";
    }

    // Wait for the target's attach listener to connect back.
    OVERLAPPED ov{};
    ov.hEvent = event;
    BOOL connected = ConnectNamedPipe(pipe, &ov);
    DWORD connect_err = GetLastError();
    bool hello = false;
    if (connected) {
        hello = true;
    } else if (connect_err == ERROR_IO_PENDING) {
        if (WaitForSingleObject(event, 5000) == WAIT_OBJECT_0) {
            DWORD dummy = 0;
            hello = GetOverlappedResult(pipe, &ov, &dummy, FALSE) != FALSE;
        } else {
            CancelIo(pipe);
        }
    } else if (connect_err == ERROR_PIPE_CONNECTED) {
        hello = true;
    }

    std::string response;
    if (hello) {
        char buf[512];
        for (;;) {
            OVERLAPPED rov{};
            rov.hEvent = event;
            ResetEvent(event);
            BOOL ok = ReadFile(pipe, buf, sizeof buf, nullptr, &rov);
            const DWORD rerr = GetLastError();
            DWORD got = 0;
            if (ok) {
                got = static_cast<DWORD>(rov.InternalHigh);
            } else if (rerr == ERROR_IO_PENDING) {
                if (WaitForSingleObject(event, 5000) != WAIT_OBJECT_0) {
                    CancelIo(pipe);
                    break;
                }
                if (!GetOverlappedResult(pipe, &rov, &got, FALSE)) {
                    break;
                }
            } else {
                break;   // ERROR_BROKEN_PIPE -> target closed its end
            }
            if (got == 0) break;
            response.append(buf, got);
            if (response.size() > 64 * 1024) break;
        }
    }
    CloseHandle(event);
    CloseHandle(pipe);

    if (!hello) {
        return L"target VM did not connect to the attach pipe";
    }
    if (response.empty()) {
        return L"target VM returned no attach response";
    }

    // Reply format: "<status>\n<command output>". Success is status 0 and the
    // diagnostic command reporting "return code: 0".
    const size_t nl = response.find('\n');
    const std::string status_line = response.substr(0, nl == std::string::npos ? response.size() : nl);
    const int status = std::atoi(status_line.c_str());
    if (status != 0 || response.find("return code: 0") == std::string::npos) {
        return L"agent load rejected: " + widen_ascii(response);
    }
    return std::wstring();
}

} // namespace loader
