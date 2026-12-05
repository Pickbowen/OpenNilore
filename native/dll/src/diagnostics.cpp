#include "openzen.h"

#include <cstdarg>
#include <cstdio>
#include <mutex>

#if !defined(OPENZEN_RELEASE)

namespace openzen::log {

namespace {
    std::mutex g_mutex;

    void write_line(const char* level, const char* fmt, va_list ap) {
        std::lock_guard<std::mutex> lock(g_mutex);

        SYSTEMTIME st;
        GetLocalTime(&st);

        char buf[2048];
        int prefix = std::snprintf(buf, sizeof buf, "[%02d:%02d:%02d.%03d %s] ",
                                   st.wHour, st.wMinute, st.wSecond, st.wMilliseconds, level);
        if (prefix < 0) prefix = 0;
        int body = std::vsnprintf(buf + prefix, sizeof buf - prefix - 3, fmt, ap);
        if (body < 0) body = 0;
        int total = prefix + body;
        if (total > (int)sizeof buf - 3) total = (int)sizeof buf - 3;
        buf[total++] = '\r';
        buf[total++] = '\n';
        buf[total] = '\0';

        OutputDebugStringA(buf);
    }
}

void init() {
}

void info(const char* fmt, ...) {
    va_list ap; va_start(ap, fmt);
    write_line("INFO", fmt, ap);
    va_end(ap);
}

void error(const char* fmt, ...) {
    va_list ap; va_start(ap, fmt);
    write_line("ERROR", fmt, ap);
    va_end(ap);
}

} // namespace openzen::log

#endif
