#include "hwid_report.h"

#include <winsock2.h>
#include <windows.h>
#include <winhttp.h>

#include "hwid_config.h"
#include "hwid_hook.h"
#include "iat_patch.h"
#include "inline_hook.h"
#include "nt_guard.h"

#include <atomic>
#include <cstdarg>
#include <cstdio>
#include <cstring>
#include <cwchar>
#include <mutex>
#include <string>
#include <unordered_map>
#include <unordered_set>

// Note on logging: in a release build openzen::log::info is an inline no-op
// (openzen.h), so this surface writes its own file. That is also why the log
// carries everything needed to judge the capture without a debugger attached.

namespace hwid {

namespace {

// ---- log -------------------------------------------------------------------

std::mutex  g_log_mtx;
std::size_t g_log_bytes = 0;
bool        g_log_capped = false;

const std::wstring& log_path() {
    static const std::wstring kPath = [] {
        wchar_t dir[MAX_PATH] = {0};
        std::wstring base;
        const DWORD n = GetTempPathW(MAX_PATH, dir);
        if (n > 0 && n < MAX_PATH) {
            base.assign(dir, n);
        } else {
            base = L"C:\\Windows\\Temp\\";
        }
        if (base.empty() || base.back() != L'\\') base.push_back(L'\\');
        return base + L"nilore_net.log";
    }();
    return kPath;
}

// 8 MB cap. A capture that fills the disk is a worse failure than a capture
// that stops, and the interesting traffic is always in the first few KB.
void nlog(const char* fmt, ...) {
    std::lock_guard<std::mutex> lk(g_log_mtx);
    if (g_log_capped) return;
    if (g_log_bytes > 8u * 1024u * 1024u) {
        g_log_capped = true;
        return;
    }
    FILE* f = _wfopen(log_path().c_str(), L"a");
    if (!f) return;

    char line[4096];
    va_list ap;
    va_start(ap, fmt);
    _vsnprintf_s(line, sizeof line, _TRUNCATE, fmt, ap);
    va_end(ap);

    const size_t len = std::strlen(line);
    fputs(line, f);
    fputc('\n', f);
    fclose(f);
    g_log_bytes += len + 1;
}

void dump(const char* tag, const void* data, std::size_t len) {
    if (!data || len == 0) {
        nlog("    %s: (empty)", tag);
        return;
    }
    const std::size_t cap = len > 1024 ? 1024 : len;
    const unsigned char* b = static_cast<const unsigned char*>(data);
    std::string hex;
    std::string asc;
    hex.reserve(cap * 3);
    asc.reserve(cap);
    for (std::size_t i = 0; i < cap; ++i) {
        char t[4];
        _snprintf_s(t, sizeof t, _TRUNCATE, "%02X ", b[i]);
        hex += t;
        asc += (b[i] >= 0x20 && b[i] < 0x7F) ? static_cast<char>(b[i]) : '.';
    }
    nlog("    %s: len=%llu%s", tag, static_cast<unsigned long long>(len),
         len > cap ? " (truncated)" : "");
    nlog("    %s hex: %s", tag, hex.c_str());
    nlog("    %s txt: %s", tag, asc.c_str());
}

// ---- state -----------------------------------------------------------------

struct ReqInfo {
    std::wstring host;
    std::wstring verb;
    std::wstring path;
};

struct Fake {
    unsigned     magic;
    int          kind;      // 1 = connect, 2 = request
    int          status;
    std::string  body;
    std::size_t  off;
    std::wstring host;
};

constexpr unsigned kMagic = 0xF00DCAFEu;

std::mutex g_map_mtx;
std::unordered_map<void*, ReqInfo> g_reqs;      // real request handles
std::unordered_map<void*, std::wstring> g_conns; // real connect handles -> host
std::unordered_set<void*> g_fakes;              // handles we allocated

std::atomic<int> g_events{0};
std::atomic<bool> g_ready{false};

bool is_fake(void* h) {
    if (!h) return false;
    std::lock_guard<std::mutex> lk(g_map_mtx);
    return g_fakes.count(h) != 0;
}

Fake* as_fake(void* h) {
    if (!h) return nullptr;
    std::lock_guard<std::mutex> lk(g_map_mtx);
    if (!g_fakes.count(h)) return nullptr;
    auto* f = static_cast<Fake*>(h);
    return f->magic == kMagic ? f : nullptr;
}

Fake* new_fake(int kind, const std::wstring& host) {
    auto* f = new Fake();
    f->magic = kMagic;
    f->kind = kind;
    f->status = 200;
    f->off = 0;
    f->host = host;
    // Forge body. Deliberately tiny and neutral: a caller that parses JSON gets
    // a well-formed object, a caller that only checks the status code is happy,
    // and nothing in it claims a licence that could then fail a signature test
    // in a way we cannot predict.
    f->body = "{\"status\":\"ok\",\"code\":0}";
    {
        std::lock_guard<std::mutex> lk(g_map_mtx);
        g_fakes.insert(f);
    }
    return f;
}

void drop_fake(void* h) {
    Fake* f = nullptr;
    {
        std::lock_guard<std::mutex> lk(g_map_mtx);
        auto it = g_fakes.find(h);
        if (it == g_fakes.end()) return;
        f = static_cast<Fake*>(*it);
        g_fakes.erase(it);
    }
    delete f;
}

// ---- host matching ---------------------------------------------------------

bool contains_ci(const std::wstring& hay, const std::wstring& needle) {
    if (needle.empty() || hay.empty() || needle.size() > hay.size()) return false;
    const std::size_t last = hay.size() - needle.size();
    for (std::size_t i = 0; i <= last; ++i) {
        std::size_t k = 0;
        while (k < needle.size()) {
            wchar_t a = hay[i + k];
            wchar_t b = needle[k];
            if (a >= L'A' && a <= L'Z') a = static_cast<wchar_t>(a - L'A' + L'a');
            if (b >= L'A' && b <= L'Z') b = static_cast<wchar_t>(b - L'A' + L'a');
            if (a != b) break;
            ++k;
        }
        if (k == needle.size()) return true;
    }
    return false;
}

bool should_forge(const std::wstring& host) {
    const Config& cfg = config();
    if (cfg.report_mode != 1 || cfg.report_hosts.empty() || host.empty()) return false;
    // Semicolon/comma separated substrings.
    std::wstring list = cfg.report_hosts;
    std::size_t i = 0;
    while (i < list.size()) {
        while (i < list.size() && (list[i] == L',' || list[i] == L';' || list[i] == L' ')) ++i;
        const std::size_t start = i;
        while (i < list.size() && list[i] != L',' && list[i] != L';' && list[i] != L' ') ++i;
        if (i > start) {
            if (contains_ci(host, list.substr(start, i - start))) return true;
        }
    }
    return false;
}

// ---- originals -------------------------------------------------------------

using WinHttpOpen_t = HINTERNET(WINAPI*)(LPCWSTR, DWORD, LPCWSTR, LPCWSTR, DWORD);
using WinHttpConnect_t = HINTERNET(WINAPI*)(HINTERNET, LPCWSTR, INTERNET_PORT, DWORD);
using WinHttpOpenRequest_t = HINTERNET(WINAPI*)(HINTERNET, LPCWSTR, LPCWSTR, LPCWSTR,
                                               LPCWSTR, LPCWSTR*, DWORD);
using WinHttpSendRequest_t = BOOL(WINAPI*)(HINTERNET, LPCWSTR, DWORD, LPVOID, DWORD,
                                         DWORD, DWORD_PTR);
using WinHttpWriteData_t = BOOL(WINAPI*)(HINTERNET, LPVOID, DWORD, LPDWORD);
using WinHttpReceiveResponse_t = BOOL(WINAPI*)(HINTERNET, LPVOID);
using WinHttpReadData_t = BOOL(WINAPI*)(HINTERNET, LPVOID, DWORD, LPDWORD);
using WinHttpQueryHeaders_t = BOOL(WINAPI*)(HINTERNET, DWORD, LPCWSTR, LPVOID, LPDWORD, LPDWORD);
using WinHttpQueryDataAvailable_t = BOOL(WINAPI*)(HINTERNET, LPDWORD);
using WinHttpSetOption_t = BOOL(WINAPI*)(HINTERNET, DWORD, LPVOID, DWORD);
using WinHttpSetTimeouts_t = BOOL(WINAPI*)(HINTERNET, int, int, int, int);
using WinHttpAddRequestHeaders_t = BOOL(WINAPI*)(HINTERNET, LPCWSTR, DWORD, DWORD);
using WinHttpCloseHandle_t = BOOL(WINAPI*)(HINTERNET);

WinHttpOpen_t              g_open = nullptr;
WinHttpConnect_t           g_connect = nullptr;
WinHttpOpenRequest_t       g_open_req = nullptr;
WinHttpSendRequest_t       g_send = nullptr;
WinHttpWriteData_t         g_write = nullptr;
WinHttpReceiveResponse_t   g_recv = nullptr;
WinHttpReadData_t          g_read = nullptr;
WinHttpQueryHeaders_t      g_query_hdr = nullptr;
WinHttpQueryDataAvailable_t g_query_avail = nullptr;
WinHttpSetOption_t         g_set_opt = nullptr;
WinHttpSetTimeouts_t       g_set_timeouts = nullptr;
WinHttpAddRequestHeaders_t g_add_hdr = nullptr;
WinHttpCloseHandle_t       g_close = nullptr;

// ---- hooks -----------------------------------------------------------------

HINTERNET WINAPI HookWinHttpOpen(LPCWSTR agent, DWORD access, LPCWSTR proxy,
                                 LPCWSTR bypass, DWORD flags)
{
    if (!g_open) return nullptr;
    g_events.fetch_add(1);
    nlog("[OPEN] agent=%ls access=%lu proxy=%ls bypass=%ls flags=0x%lX",
         agent ? agent : L"(null)", static_cast<unsigned long>(access),
         proxy ? proxy : L"(null)", bypass ? bypass : L"(null)",
         static_cast<unsigned long>(flags));
    return g_open(agent, access, proxy, bypass, flags);
}

HINTERNET WINAPI HookWinHttpConnect(HINTERNET session, LPCWSTR host,
                                    INTERNET_PORT port, DWORD reserved)
{
    if (!g_connect) return nullptr;
    g_events.fetch_add(1);
    const std::wstring h = host ? host : L"";

    if (should_forge(h)) {
        nlog("[CONNECT] %ls:%u  -> FORGED (no socket opened)", h.c_str(),
             static_cast<unsigned>(port));
        return reinterpret_cast<HINTERNET>(new_fake(1, h));
    }

    nlog("[CONNECT] %ls:%u", h.c_str(), static_cast<unsigned>(port));
    HINTERNET hc = g_connect(session, host, port, reserved);
    if (hc) {
        std::lock_guard<std::mutex> lk(g_map_mtx);
        g_conns[hc] = h;
    }
    return hc;
}

HINTERNET WINAPI HookWinHttpOpenRequest(HINTERNET conn, LPCWSTR verb, LPCWSTR path,
                                        LPCWSTR version, LPCWSTR referrer,
                                        LPCWSTR* accept, DWORD flags)
{
    if (!g_open_req) return nullptr;
    g_events.fetch_add(1);

    if (Fake* f = as_fake(conn)) {
        Fake* r = new_fake(2, f->host);
        nlog("[REQUEST] %ls %ls (forged host %ls)", verb ? verb : L"GET",
             path ? path : L"", f->host.c_str());
        return reinterpret_cast<HINTERNET>(r);
    }

    std::wstring host;
    {
        std::lock_guard<std::mutex> lk(g_map_mtx);
        auto it = g_conns.find(conn);
        if (it != g_conns.end()) host = it->second;
    }
    nlog("[REQUEST] %ls %ls  (host=%ls)", verb ? verb : L"GET", path ? path : L"",
         host.empty() ? L"?" : host.c_str());

    HINTERNET hr = g_open_req(conn, verb, path, version, referrer, accept, flags);
    if (hr) {
        std::lock_guard<std::mutex> lk(g_map_mtx);
        ReqInfo& ri = g_reqs[hr];
        ri.host = host;
        ri.verb = verb ? verb : L"GET";
        ri.path = path ? path : L"";
    }
    return hr;
}

BOOL WINAPI HookWinHttpSendRequest(HINTERNET req, LPCWSTR headers, DWORD hdr_len,
                                   LPVOID body, DWORD body_len, DWORD total,
                                   DWORD_PTR ctx)
{
    if (!g_send) return FALSE;
    g_events.fetch_add(1);

    if (is_fake(req)) {
        nlog("[SEND] forged request: body=%lu total=%lu",
             static_cast<unsigned long>(body_len), static_cast<unsigned long>(total));
        if (headers) {
            const DWORD n = (hdr_len == static_cast<DWORD>(-1)) ? 512u : hdr_len;
            dump("  headers", headers, n > 512u ? 512u : n);
        }
        if (body && body_len) dump("  body", body, body_len);
        return TRUE;   // never leaves the process
    }

    std::wstring host;
    {
        std::lock_guard<std::mutex> lk(g_map_mtx);
        auto it = g_reqs.find(req);
        if (it != g_reqs.end()) host = it->second.host;
    }
    nlog("[SEND] %ls  headers=%lu body=%lu total=%lu", host.empty() ? L"?" : host.c_str(),
         static_cast<unsigned long>(hdr_len), static_cast<unsigned long>(body_len),
         static_cast<unsigned long>(total));
    if (headers) {
        const DWORD n = (hdr_len == static_cast<DWORD>(-1)) ? 512u : hdr_len;
        dump("  headers", headers, n > 512u ? 512u : n);
    }
    if (body && body_len) dump("  body", body, body_len);

    return g_send(req, headers, hdr_len, body, body_len, total, ctx);
}

BOOL WINAPI HookWinHttpWriteData(HINTERNET req, LPVOID buf, DWORD len, LPDWORD written)
{
    if (!g_write) return FALSE;
    g_events.fetch_add(1);

    if (is_fake(req)) {
        nlog("[WRITE] forged request: %lu bytes", static_cast<unsigned long>(len));
        if (buf && len) dump("  body", buf, len);
        if (written) *written = len;
        return TRUE;
    }

    nlog("[WRITE] %lu bytes", static_cast<unsigned long>(len));
    if (buf && len) dump("  body", buf, len);
    return g_write(req, buf, len, written);
}

BOOL WINAPI HookWinHttpReceiveResponse(HINTERNET req, LPVOID reserved)
{
    if (!g_recv) return FALSE;
    g_events.fetch_add(1);

    if (is_fake(req)) {
        nlog("[RESPONSE] forged 200 (served locally)");
        return TRUE;
    }

    const BOOL ok = g_recv(req, reserved);
    // Only a completed response has a status line; querying it here keeps the
    // log in one place instead of hooking the caller's own QueryHeaders calls.
    if (ok && g_query_hdr) {
        DWORD code = 0;
        DWORD len = sizeof code;
        DWORD idx = 0;
        if (g_query_hdr(req, WINHTTP_QUERY_STATUS_CODE | WINHTTP_QUERY_FLAG_NUMBER,
                        nullptr, &code, &len, &idx)) {
            nlog("[RESPONSE] status=%lu", static_cast<unsigned long>(code));
        }
    }
    return ok;
}

BOOL WINAPI HookWinHttpReadData(HINTERNET req, LPVOID buf, DWORD len, LPDWORD got)
{
    if (!g_read) return FALSE;
    g_events.fetch_add(1);

    if (Fake* f = as_fake(req)) {
        const std::size_t left = f->body.size() - f->off;
        if (left == 0) {
            if (got) *got = 0;
            // End of stream looks like error to WinHTTP; this is the documented
            // "no more data" signal and the only thing a caller waits for.
            SetLastError(ERROR_HANDLE_EOF);
            return FALSE;
        }
        const DWORD n = static_cast<DWORD>(left < len ? left : len);
        std::memcpy(buf, f->body.data() + f->off, n);
        f->off += n;
        if (got) *got = n;
        dump("  forged resp", buf, n);
        return TRUE;
    }

    const BOOL ok = g_read(req, buf, len, got);
    if (ok && got && *got) dump("  resp", buf, *got);
    return ok;
}

BOOL WINAPI HookWinHttpQueryHeaders(HINTERNET req, DWORD level, LPCWSTR name,
                                    LPVOID buf, LPDWORD buf_len, LPDWORD idx)
{
    if (!g_query_hdr) return FALSE;

    Fake* f = as_fake(req);
    if (!f) return g_query_hdr(req, level, name, buf, buf_len, idx);

    // Answer the two queries a caller always makes after a 200: the status code
    // and the body length. Anything else gets the generic 200 line; refusing a
    // query on a forged handle is what makes a caller give up.
    if (level & WINHTTP_QUERY_FLAG_NUMBER) {
        if (!buf || !buf_len || *buf_len < sizeof(DWORD)) {
            if (buf_len) *buf_len = sizeof(DWORD);
            SetLastError(ERROR_INSUFFICIENT_BUFFER);
            return FALSE;
        }
        *static_cast<DWORD*>(buf) = static_cast<DWORD>(f->status);
        *buf_len = sizeof(DWORD);
        return TRUE;
    }

    std::wstring text = L"200 OK";
    if (name && _wcsicmp(name, L"Content-Length") == 0) {
        wchar_t n[32];
        _snwprintf_s(n, _countof(n), _TRUNCATE, L"%llu",
                     static_cast<unsigned long long>(f->body.size()));
        text = n;
    }
    const DWORD need = static_cast<DWORD>((text.size() + 1) * sizeof(wchar_t));
    if (!buf || !buf_len || *buf_len < need) {
        if (buf_len) *buf_len = need;
        SetLastError(ERROR_INSUFFICIENT_BUFFER);
        return FALSE;
    }
    std::memcpy(buf, text.c_str(), need);
    *buf_len = need;
    if (idx) *idx = 0;
    return TRUE;
}

BOOL WINAPI HookWinHttpQueryDataAvailable(HINTERNET req, LPDWORD avail)
{
    if (!g_query_avail) return FALSE;

    if (Fake* f = as_fake(req)) {
        const std::size_t left = f->body.size() - f->off;
        if (avail) *avail = static_cast<DWORD>(left);
        return TRUE;
    }
    return g_query_avail(req, avail);
}

BOOL WINAPI HookWinHttpSetOption(HINTERNET h, DWORD option, LPVOID buf, DWORD len)
{
    if (is_fake(h)) return TRUE;   // accept every option on a forged handle
    if (!g_set_opt) return FALSE;
    return g_set_opt(h, option, buf, len);
}

BOOL WINAPI HookWinHttpSetTimeouts(HINTERNET h, int a, int b, int c, int d)
{
    if (is_fake(h)) return TRUE;
    if (!g_set_timeouts) return FALSE;
    return g_set_timeouts(h, a, b, c, d);
}

BOOL WINAPI HookWinHttpAddRequestHeaders(HINTERNET h, LPCWSTR hdrs, DWORD len, DWORD mod)
{
    if (is_fake(h)) {
        nlog("[ADDHEADER] forged: %ls", hdrs ? hdrs : L"");
        return TRUE;
    }
    if (!g_add_hdr) return FALSE;
    return g_add_hdr(h, hdrs, len, mod);
}

BOOL WINAPI HookWinHttpCloseHandle(HINTERNET h)
{
    if (is_fake(h)) {
        drop_fake(h);
        return TRUE;
    }
    BOOL ok = FALSE;
    if (g_close) ok = g_close(h);
    std::lock_guard<std::mutex> lk(g_map_mtx);
    g_conns.erase(h);
    g_reqs.erase(h);
    return ok;
}

// ---- ws2_32 floor ----------------------------------------------------------
//
// WinHTTP sits on Winsock, so this does not add coverage for the payload - it
// answers a different question: does anything in this process open a socket
// that bypasses WinHTTP entirely (raw TLS, a second HTTP stack)? Capture only;
// nothing is ever refused here, because a refused connect is visible.

using Connect_t = int(WSAAPI*)(SOCKET, const sockaddr*, int);
Connect_t g_ws_connect = nullptr;
std::mutex g_ws_mtx;
std::unordered_set<std::string> g_ws_seen;

int WSAAPI HookConnect(SOCKET s, const sockaddr* name, int namelen)
{
    if (!g_ws_connect) return SOCKET_ERROR;
    if (name && name->sa_family == AF_INET && namelen >= static_cast<int>(sizeof(sockaddr_in))) {
        const auto* in = reinterpret_cast<const sockaddr_in*>(name);
        char ip[64] = {0};
        _snprintf_s(ip, sizeof ip, _TRUNCATE, "connect %u.%u.%u.%u:%u",
                    static_cast<unsigned>((in->sin_addr.s_addr >> 24) & 0xFF),
                    static_cast<unsigned>((in->sin_addr.s_addr >> 16) & 0xFF),
                    static_cast<unsigned>((in->sin_addr.s_addr >> 8) & 0xFF),
                    static_cast<unsigned>(in->sin_addr.s_addr & 0xFF),
                    static_cast<unsigned>(in->sin_port));
        bool fresh = false;
        {
            std::lock_guard<std::mutex> lk(g_ws_mtx);
            fresh = g_ws_seen.insert(ip).second;
        }
        if (fresh) nlog("[SOCKET] %s", ip);
    }
    return g_ws_connect(s, name, namelen);
}

// ---- install ---------------------------------------------------------------

// ntguard relay -> inline hook -> import table, in that order. Same hierarchy
// the other surfaces use, and for the same reason: the relay keeps the first
// hop inside ntdll so a prologue hash sees an ordinary kernel32->ntdll jump.
template <typename T>
bool hook_one(HMODULE mod, const char* name, void* detour, T& out) {
    void* target = ntguard::export_of(mod, name);
    if (!target) return false;
    void* original = nullptr;
    static const char* const hosts[] = {"winhttp.dll", nullptr};
    const bool may_patch_code = ntguard::code_hooks_enabled();

    if (may_patch_code && ntguard::hook(target, detour, &original)) {
        out = reinterpret_cast<T>(original);
        nlog("[INSTALL] %s via ntdll relay (%p)", name, target);
        return true;
    }
    if (may_patch_code && install_inline_hook(target, detour, &original)) {
        out = reinterpret_cast<T>(original);
        nlog("[INSTALL] %s via inline hook (%p)", name, target);
        return true;
    }
    // No IAT fallback here on purpose. Patching the import slot makes it point
    // at this detour while the original pointer we would hand back is the
    // *unhooked* entry - the next call then re-enters the detour and recurses
    // until the stack dies. And an IAT patch never reaches a hash resolver
    // anyway, which is the only caller class this surface exists for.
    nlog("[SKIP] %s: no inline hook available (IAT-only would recurse)", name);
    (void)hosts;
    return false;
}

} // namespace

int install_report() {
    if (g_ready.load()) return 1;

    const std::wstring& path = log_path();
    nlog("=== nilore net capture started (log: %ls) ===", path.c_str());

    // Force winhttp resident before the payload resolves anything out of it.
    HMODULE winhttp = LoadLibraryW(L"winhttp.dll");
    if (!winhttp) {
        nlog("[FAIL] LoadLibrary(winhttp) %lu", static_cast<unsigned long>(GetLastError()));
        return -1;
    }
    nlog("[INFO] winhttp.dll at %p", reinterpret_cast<void*>(winhttp));

    int hooked = 0;
    if (hook_one(winhttp, "WinHttpOpen", reinterpret_cast<void*>(&HookWinHttpOpen), g_open)) ++hooked;
    if (hook_one(winhttp, "WinHttpConnect", reinterpret_cast<void*>(&HookWinHttpConnect), g_connect)) ++hooked;
    if (hook_one(winhttp, "WinHttpOpenRequest", reinterpret_cast<void*>(&HookWinHttpOpenRequest), g_open_req)) ++hooked;
    if (hook_one(winhttp, "WinHttpSendRequest", reinterpret_cast<void*>(&HookWinHttpSendRequest), g_send)) ++hooked;
    if (hook_one(winhttp, "WinHttpWriteData", reinterpret_cast<void*>(&HookWinHttpWriteData), g_write)) ++hooked;
    if (hook_one(winhttp, "WinHttpReceiveResponse", reinterpret_cast<void*>(&HookWinHttpReceiveResponse), g_recv)) ++hooked;
    if (hook_one(winhttp, "WinHttpReadData", reinterpret_cast<void*>(&HookWinHttpReadData), g_read)) ++hooked;
    if (hook_one(winhttp, "WinHttpQueryHeaders", reinterpret_cast<void*>(&HookWinHttpQueryHeaders), g_query_hdr)) ++hooked;
    if (hook_one(winhttp, "WinHttpQueryDataAvailable", reinterpret_cast<void*>(&HookWinHttpQueryDataAvailable), g_query_avail)) ++hooked;
    if (hook_one(winhttp, "WinHttpSetOption", reinterpret_cast<void*>(&HookWinHttpSetOption), g_set_opt)) ++hooked;
    if (hook_one(winhttp, "WinHttpSetTimeouts", reinterpret_cast<void*>(&HookWinHttpSetTimeouts), g_set_timeouts)) ++hooked;
    if (hook_one(winhttp, "WinHttpAddRequestHeaders", reinterpret_cast<void*>(&HookWinHttpAddRequestHeaders), g_add_hdr)) ++hooked;
    if (hook_one(winhttp, "WinHttpCloseHandle", reinterpret_cast<void*>(&HookWinHttpCloseHandle), g_close)) ++hooked;

    // Sockets, capture only.
    {
        HMODULE ws2 = GetModuleHandleW(L"ws2_32.dll");
        if (!ws2) ws2 = LoadLibraryW(L"ws2_32.dll");
        if (ws2) {
            void* target = ntguard::export_of(ws2, "connect");
            void* original = nullptr;
            static const char* const hosts[] = {"ws2_32.dll", nullptr};
            if (target && ntguard::code_hooks_enabled() &&
                ntguard::hook(target, reinterpret_cast<void*>(&HookConnect), &original)) {
                g_ws_connect = reinterpret_cast<Connect_t>(original);
                nlog("[INSTALL] connect via ntdll relay (%p)", target);
                ++hooked;
            } else if (target && ntguard::code_hooks_enabled() &&
                       install_inline_hook(target, reinterpret_cast<void*>(&HookConnect), &original)) {
                g_ws_connect = reinterpret_cast<Connect_t>(original);
                nlog("[INSTALL] connect via inline hook (%p)", target);
                ++hooked;
            } else {
                // Same recursion hazard as hook_one: an IAT patch would leave
                // g_ws_connect pointing at the patched slot's forwarder.
                nlog("[SKIP] connect: no inline hook available");
            }
            (void)hosts;
        }
    }

    const Config& cfg = config();
    nlog("[MODE] mode=%d (%s) forge_hosts='%ls'",
         cfg.report_mode,
         cfg.report_mode == 1 ? "forge matched hosts" : "capture only",
         cfg.report_hosts.c_str());
    nlog("[RESULT] %d entry point(s) hooked", hooked);

    if (hooked <= 0) return -1;
    g_ready.store(true);
    return hooked;
}

bool report_active() {
    return g_ready.load();
}

int report_events() {
    return g_events.load();
}

} // namespace hwid
