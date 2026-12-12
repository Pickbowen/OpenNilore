#include "diag_log.h"

#include <windows.h>

#include <QMutex>
#include <QMutexLocker>
#include <QStringList>
#include <QVector>

#include <atomic>
#include <thread>

namespace loader::diag {

namespace {

constexpr int kRingLimit = 4000;

QMutex g_mutex;
QVector<QString> g_lines;
std::atomic<bool> g_started{false};
std::atomic<bool> g_stop{false};
std::thread g_thread;

void append(const QString& line)
{
    QMutexLocker lock(&g_mutex);
    g_lines.append(line);
    if (g_lines.size() > kRingLimit) {
        g_lines.remove(0, g_lines.size() - kRingLimit);
    }
}

void capture_loop()
{
    const wchar_t* kBuffer = L"DBWIN_BUFFER";
    const wchar_t* kReady  = L"DBWIN_BUFFER_READY";
    const wchar_t* kData   = L"DBWIN_DATA_READY";

    HANDLE mapping = CreateFileMappingW(INVALID_HANDLE_VALUE, nullptr, PAGE_READWRITE,
                                        0, 4096, kBuffer);
    if (!mapping) {
        append(QStringLiteral("[diag] DBWIN buffer unavailable (%1); target diagnostics not captured")
                   .arg(GetLastError()));
        return;
    }

    void* view = MapViewOfFile(mapping, FILE_MAP_READ, 0, 0, 4096);
    if (!view) {
        CloseHandle(mapping);
        append(QStringLiteral("[diag] DBWIN map failed (%1)").arg(GetLastError()));
        return;
    }

    HANDLE ready = CreateEventW(nullptr, FALSE, FALSE, kReady);
    HANDLE data  = CreateEventW(nullptr, FALSE, FALSE, kData);
    if (!ready || !data) {
        UnmapViewOfFile(view);
        CloseHandle(mapping);
        append(QStringLiteral("[diag] DBWIN events unavailable (%1); a debugger may own them")
                   .arg(GetLastError()));
        return;
    }

    append(QStringLiteral("[diag] DBWIN capture started"));

    while (!g_stop.load()) {
        SetEvent(ready);
        const DWORD wait = WaitForSingleObject(data, 200);
        if (wait != WAIT_OBJECT_0) continue;

        const DWORD pid = *static_cast<const DWORD*>(view);
        const char* text = static_cast<const char*>(view) + sizeof(DWORD);
        QString line = QString::fromLocal8Bit(text).trimmed();
        if (!line.isEmpty()) {
            append(QStringLiteral("[pid %1] %2").arg(pid).arg(line));
        }
    }

    CloseHandle(data);
    CloseHandle(ready);
    UnmapViewOfFile(view);
    CloseHandle(mapping);
    append(QStringLiteral("[diag] DBWIN capture stopped"));
}

}

void start()
{
    if (g_started.exchange(true)) return;
    g_stop.store(false);
    g_thread = std::thread(capture_loop);
    g_thread.detach();
}

void note(const QString& line)
{
    append(QStringLiteral("[loader] ") + line);
}

QString dump(int maxLines)
{
    QMutexLocker lock(&g_mutex);
    const int total = g_lines.size();
    const int from = total > maxLines ? total - maxLines : 0;
    QStringList out;
    out.reserve(total - from);
    for (int i = from; i < total; ++i) {
        out.append(g_lines.at(i));
    }
    if (out.isEmpty()) return QStringLiteral("(no events)");
    return out.join(QLatin1Char('\n'));
}

}
