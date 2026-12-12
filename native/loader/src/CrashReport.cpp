#include "CrashReport.h"

#include "diag_log.h"

#include <windows.h>
#include <psapi.h>

#include <QByteArray>
#include <QDateTime>
#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QRegularExpression>
#include <QStringList>

namespace loader {

namespace {

QString nativePath(const QString& p)
{
    return QDir::toNativeSeparators(p);
}

QString win32Text(unsigned long code)
{
    wchar_t* raw = nullptr;
    const DWORD n = FormatMessageW(
        FORMAT_MESSAGE_ALLOCATE_BUFFER | FORMAT_MESSAGE_FROM_SYSTEM |
            FORMAT_MESSAGE_IGNORE_INSERTS,
        nullptr, code, MAKELANGID(LANG_NEUTRAL, SUBLANG_DEFAULT),
        reinterpret_cast<LPWSTR>(&raw), 0, nullptr);
    QString out = n ? QString::fromWCharArray(raw, static_cast<int>(n)).trimmed()
                    : QStringLiteral("(系统无对应文案)");
    if (raw) LocalFree(raw);
    return out;
}

unsigned long codeFromError(const QString& err)
{
    static const QRegularExpression re(QStringLiteral("error (\\d+)"));
    const auto m = re.match(err);
    if (m.hasMatch()) return m.captured(1).toULong();
    static const QRegularExpression re2(QStringLiteral("\\((\\d+)\\)"));
    const auto m2 = re2.match(err);
    if (m2.hasMatch()) return m2.captured(1).toULong();
    return 0;
}

QStringList splitArgs(const QString& cmd)
{
    QStringList out;
    QString cur;
    bool quoted = false;
    for (const QChar c : cmd) {
        if (c == QLatin1Char('"')) { quoted = !quoted; continue; }
        if (!quoted && (c == QLatin1Char(' ') || c == QLatin1Char('\t'))) {
            if (!cur.isEmpty()) { out.append(cur); cur.clear(); }
            continue;
        }
        cur.append(c);
    }
    if (!cur.isEmpty()) out.append(cur);
    return out;
}

QString gameDirFrom(const QString& cmd)
{
    const QStringList a = splitArgs(cmd);
    for (int i = 0; i < a.size(); ++i) {
        if (a.at(i) == QStringLiteral("--gameDir") && i + 1 < a.size()) return a.at(i + 1);
        if (a.at(i).startsWith(QStringLiteral("--gameDir=")))
            return a.at(i).mid(int(qstrlen("--gameDir=")));
    }
    return QString();
}

QString tailFile(const QString& path, int maxLines, qint64 maxBytes)
{
    QFile f(path);
    if (!f.exists()) return QStringLiteral("(不存在) ") + nativePath(path);
    if (!f.open(QIODevice::ReadOnly)) return QStringLiteral("(打不开) ") + nativePath(path);

    const qint64 size = f.size();
    const qint64 start = size > maxBytes ? size - maxBytes : 0;
    if (start > 0) f.seek(start);
    QByteArray data = f.readAll();
    f.close();

    if (start > 0) {
        const int nl = data.indexOf('\n');
        if (nl >= 0) data.remove(0, nl + 1);
    }

    QString text = QString::fromUtf8(data);
    if (text.contains(QChar(0xFFFD))) text = QString::fromLocal8Bit(data);

    QStringList lines = text.split(QLatin1Char('\n'));
    while (!lines.isEmpty() && lines.last().trimmed().isEmpty()) lines.removeLast();
    if (maxLines > 0 && lines.size() > maxLines) lines = lines.mid(lines.size() - maxLines);
    if (lines.isEmpty()) return QStringLiteral("(空) ") + nativePath(path);

    return QStringLiteral("%1\n%2").arg(nativePath(path), lines.join(QLatin1Char('\n')));
}

QString newestIn(const QString& dir, const QStringList& filters)
{
    QDir d(dir);
    if (!d.exists()) return QString();
    const QFileInfoList list = d.entryInfoList(filters, QDir::Files, QDir::Time);
    if (list.isEmpty()) return QString();
    return list.first().absoluteFilePath();
}

bool selfElevated()
{
    HANDLE token = nullptr;
    if (!OpenProcessToken(GetCurrentProcess(), TOKEN_QUERY, &token)) return false;
    TOKEN_ELEVATION elevation{};
    DWORD size = sizeof(elevation);
    const bool ok = GetTokenInformation(token, TokenElevation, &elevation, size, &size) &&
                    elevation.TokenIsElevated != 0;
    CloseHandle(token);
    return ok;
}

QString integrityOf(HANDLE process)
{
    HANDLE token = nullptr;
    if (!OpenProcessToken(process, TOKEN_QUERY, &token)) return QStringLiteral("(未知)");

    DWORD needed = 0;
    GetTokenInformation(token, TokenIntegrityLevel, nullptr, 0, &needed);
    if (needed == 0) { CloseHandle(token); return QStringLiteral("(未知)"); }

    QByteArray buf(int(needed), Qt::Uninitialized);
    QString out = QStringLiteral("(未知)");
    if (GetTokenInformation(token, TokenIntegrityLevel, buf.data(), needed, &needed)) {
        auto* label = reinterpret_cast<TOKEN_MANDATORY_LABEL*>(buf.data());
        DWORD* rid = nullptr;
        if (label && label->Label.Sid) {
            const UCHAR count = *GetSidSubAuthorityCount(label->Label.Sid);
            rid = GetSidSubAuthority(label->Label.Sid, DWORD(count - 1));
        }
        if (rid) {
            switch (*rid) {
                case SECURITY_MANDATORY_UNTRUSTED_RID: out = QStringLiteral("Untrusted"); break;
                case SECURITY_MANDATORY_LOW_RID: out = QStringLiteral("Low"); break;
                case SECURITY_MANDATORY_MEDIUM_RID: out = QStringLiteral("Medium"); break;
                case SECURITY_MANDATORY_HIGH_RID: out = QStringLiteral("High"); break;
                case SECURITY_MANDATORY_SYSTEM_RID: out = QStringLiteral("System"); break;
                default: out = QStringLiteral("0x%1").arg(*rid, 0, 16); break;
            }
        }
    }
    CloseHandle(token);
    return out;
}

struct ProcFacts {
    bool open = false;
    QString image;
    QString bitness;
    QString elevation;
    QString integrity;
    int modules = 0;
    bool hasOpenZen = false;
    bool hasJvm = false;
    bool hasJava = false;
    QString note;
};

ProcFacts inspect(unsigned long pid)
{
    ProcFacts f;
    if (pid == 0) { f.note = QStringLiteral("没有目标 PID"); return f; }

    HANDLE process = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION | PROCESS_VM_READ,
                                 FALSE, DWORD(pid));
    if (!process) {
        f.note = QStringLiteral("OpenProcess 失败 (%1): %2")
                     .arg(GetLastError()).arg(win32Text(GetLastError()));
        return f;
    }
    f.open = true;

    wchar_t image[MAX_PATH * 2] = {0};
    DWORD imageLen = DWORD(sizeof image / sizeof image[0]);
    if (QueryFullProcessImageNameW(process, 0, image, &imageLen)) {
        f.image = QString::fromWCharArray(image, int(imageLen));
    }

    using IsWow64Process2_t = BOOL (WINAPI*)(HANDLE, USHORT*, USHORT*);
    auto wow2 = reinterpret_cast<IsWow64Process2_t>(
        GetProcAddress(GetModuleHandleW(L"kernel32.dll"), "IsWow64Process2"));
    if (wow2) {
        USHORT procMachine = 0, nativeMachine = 0;
        if (wow2(process, &procMachine, &nativeMachine)) {
            f.bitness = procMachine == IMAGE_FILE_MACHINE_UNKNOWN
                            ? QStringLiteral("64 位 (原生)")
                            : QStringLiteral("32 位 (WOW64)");
        }
    } else {
        BOOL wow = FALSE;
        if (IsWow64Process(process, &wow)) {
            f.bitness = wow ? QStringLiteral("32 位 (WOW64)") : QStringLiteral("64 位 (原生)");
        }
    }

    f.integrity = integrityOf(process);

    HANDLE token = nullptr;
    if (OpenProcessToken(process, TOKEN_QUERY, &token)) {
        TOKEN_ELEVATION e{};
        DWORD sz = sizeof(e);
        if (GetTokenInformation(token, TokenElevation, &e, sz, &sz)) {
            f.elevation = e.TokenIsElevated ? QStringLiteral("已提权") : QStringLiteral("未提权");
        }
        CloseHandle(token);
    }

    HMODULE mods[1024];
    DWORD needed = 0;
    if (EnumProcessModulesEx(process, mods, sizeof mods, &needed, LIST_MODULES_ALL)) {
        const DWORD count = needed / sizeof(HMODULE);
        f.modules = int(count);
        for (DWORD i = 0; i < count; ++i) {
            wchar_t name[MAX_PATH] = {0};
            if (!GetModuleBaseNameW(process, mods[i], name, MAX_PATH)) continue;
            const QString n = QString::fromWCharArray(name);
            if (n.compare(QStringLiteral("OpenNilore.dll"), Qt::CaseInsensitive) == 0) f.hasOpenZen = true;
            if (n.compare(QStringLiteral("jvm.dll"), Qt::CaseInsensitive) == 0) f.hasJvm = true;
            if (n.compare(QStringLiteral("java.dll"), Qt::CaseInsensitive) == 0) f.hasJava = true;
        }
    } else {
        f.note = QStringLiteral("模块枚举失败 (%1)").arg(GetLastError());
    }

    CloseHandle(process);
    return f;
}

QString osDescription()
{
    using RtlGetVersion_t = LONG (WINAPI*)(OSVERSIONINFOW*);
    auto fn = reinterpret_cast<RtlGetVersion_t>(
        GetProcAddress(GetModuleHandleW(L"ntdll.dll"), "RtlGetVersion"));
    OSVERSIONINFOW vi{};
    vi.dwOSVersionInfoSize = sizeof vi;
    if (fn && fn(&vi) == 0) {
        return QStringLiteral("Windows %1.%2 build %3")
            .arg(vi.dwMajorVersion).arg(vi.dwMinorVersion).arg(vi.dwBuildNumber);
    }
    return QStringLiteral("(未知)");
}

QString memoryDescription()
{
    MEMORYSTATUSEX ms{};
    ms.dwLength = sizeof ms;
    if (!GlobalMemoryStatusEx(&ms)) return QStringLiteral("(未知)");
    const double totalGb = double(ms.ullTotalPhys) / (1024.0 * 1024.0 * 1024.0);
    const double freeMb = double(ms.ullAvailPhys) / (1024.0 * 1024.0);
    return QStringLiteral("%1 GB 总计, %2 MB 可用").arg(totalGb, 0, 'f', 1).arg(freeMb, 0, 'f', 0);
}

QString section(const QString& title)
{
    return QStringLiteral("\n========== %1 ==========\n").arg(title);
}

}

QString buildCrashReport(const CrashReportInput& in)
{
    QStringList r;

    r << QStringLiteral("OpenNilore 注入失败报告");
    r << QStringLiteral("生成时间: %1")
             .arg(QDateTime::currentDateTime().toString(QStringLiteral("yyyy-MM-dd HH:mm:ss.zzz")));
    r << QStringLiteral("loader 进程: pid %1, %2")
             .arg(GetCurrentProcessId())
             .arg(selfElevated() ? QStringLiteral("管理员") : QStringLiteral("普通用户"));

    r << section(QStringLiteral("概要"));
    r << QStringLiteral("目标进程: %1 (pid %2)")
             .arg(in.targetName.isEmpty() ? QStringLiteral("(未知)") : in.targetName)
             .arg(in.pid);
    r << QStringLiteral("命令行: %1")
             .arg(in.commandLine.isEmpty() ? QStringLiteral("(空)") : in.commandLine);
    r << QStringLiteral("结果: 注入失败");
    if (in.elapsedMs >= 0) {
        r << QStringLiteral("耗时: %1 ms").arg(in.elapsedMs);
    }

    r << section(QStringLiteral("错误详情"));
    r << QStringLiteral("原始错误: %1")
             .arg(in.error.isEmpty() ? QStringLiteral("(loader 未返回错误文本)") : in.error);
    const unsigned long code = codeFromError(in.error);
    if (code != 0) {
        r << QStringLiteral("错误码: %1 (0x%2)")
                 .arg(code)
                 .arg(code, 8, 16, QLatin1Char('0'));
        r << QStringLiteral("系统译文: %1").arg(win32Text(code));
        if (code == 5) {
            r << QStringLiteral("常见原因: 目标以管理员启动而 loader 不是, 或被安全软件拦截了远程线程");
        } else if (code == 87) {
            r << QStringLiteral("常见原因: 参数不合法, 通常意味着目标位数与 payload 不匹配");
        } else if (code == 1260) {
            r << QStringLiteral("常见原因: 安全策略禁止在此进程中加载未签名模块");
        }
    } else {
        r << QStringLiteral("错误码: (文本中没有数字错误码)");
    }

    const ProcFacts facts = inspect(in.pid);
    r << section(QStringLiteral("目标进程"));
    if (!facts.open) {
        r << QStringLiteral("无法打开目标进程: %1")
                 .arg(facts.note.isEmpty() ? QStringLiteral("(未知)") : facts.note);
    } else {
        r << QStringLiteral("映像: %1")
                 .arg(facts.image.isEmpty() ? QStringLiteral("(未知)") : nativePath(facts.image));
        r << QStringLiteral("位数: %1").arg(facts.bitness.isEmpty() ? QStringLiteral("(未知)") : facts.bitness);
        r << QStringLiteral("令牌: %1 / 完整性级别 %2")
                 .arg(facts.elevation.isEmpty() ? QStringLiteral("(未知)") : facts.elevation)
                 .arg(facts.integrity);
        r << QStringLiteral("模块数: %1").arg(facts.modules);
        r << QStringLiteral("jvm.dll: %1   java.dll: %2   OpenNilore.dll: %3")
                 .arg(facts.hasJvm ? QStringLiteral("已加载") : QStringLiteral("未加载"))
                 .arg(facts.hasJava ? QStringLiteral("已加载") : QStringLiteral("未加载"))
                 .arg(facts.hasOpenZen ? QStringLiteral("已加载 (可能重复注入)")
                                       : QStringLiteral("未加载"));
        if (!facts.note.isEmpty()) r << QStringLiteral("备注: %1").arg(facts.note);
    }

    r << section(QStringLiteral("系统环境"));
    r << QStringLiteral("操作系统: %1").arg(osDescription());
    r << QStringLiteral("物理内存: %1").arg(memoryDescription());
    r << QStringLiteral("JAVA_HOME: %1")
             .arg(qEnvironmentVariable("JAVA_HOME", QStringLiteral("(未设置)")));
    r << QStringLiteral("工作目录: %1").arg(nativePath(QDir::currentPath()));

    r << section(QStringLiteral("注入事件流"));
    r << diag::dump(400);

    const QString gameDir = gameDirFrom(in.commandLine);
    r << section(QStringLiteral("游戏日志"));
    if (gameDir.isEmpty()) {
        r << QStringLiteral("(命令行中没有 --gameDir, 无法定位日志)");
    } else {
        r << tailFile(QDir(gameDir).filePath(QStringLiteral("logs/latest.log")), 200,
                      512 * 1024);
    }

    r << section(QStringLiteral("游戏崩溃报告"));
    if (gameDir.isEmpty()) {
        r << QStringLiteral("(命令行中没有 --gameDir)");
    } else {
        const QString crash = newestIn(QDir(gameDir).filePath(QStringLiteral("crash-reports")),
                                       QStringList{QStringLiteral("crash-*.txt")});
        r << (crash.isEmpty() ? QStringLiteral("(该目录下没有崩溃报告)")
                              : tailFile(crash, 0, 64 * 1024));
    }

    r << section(QStringLiteral("JVM 崩溃日志"));
    {
        QString hsErr;
        if (!gameDir.isEmpty()) {
            hsErr = newestIn(gameDir, QStringList{QStringLiteral("hs_err_pid*.log")});
        }
        if (hsErr.isEmpty()) {
            hsErr = newestIn(QDir::currentPath(), QStringList{QStringLiteral("hs_err_pid*.log")});
        }
        if (hsErr.isEmpty()) {
            hsErr = newestIn(QDir::tempPath(), QStringList{QStringLiteral("hs_err_pid*.log")});
        }
        r << (hsErr.isEmpty() ? QStringLiteral("(未发现 hs_err_pid*.log)")
                              : tailFile(hsErr, 0, 16 * 1024));
    }

    r << QStringLiteral("\n========== 报告结束 ==========");
    return r.join(QLatin1Char('\n'));
}

}
