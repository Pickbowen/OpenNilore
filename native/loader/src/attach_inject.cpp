#include "attach_inject.h"

#include "attach_native.h"
#include "diag_log.h"

#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QProcess>
#include <QString>
#include <QStringList>

#include <cstdio>
#include <vector>

namespace loader {

namespace {

std::wstring wide(const QString& s) {
    return std::wstring(reinterpret_cast<const wchar_t*>(s.utf16()), s.size());
}

QString qstr(const std::wstring& s) {
    return QString::fromStdWString(s);
}

// jcmd lives beside java.exe in a JDK, and one level deeper in a JRE layout.
QString jcmd_for_image(const QString& java_image) {
    const QFileInfo info(java_image);
    const QString bin_dir = info.absolutePath();

    const QStringList candidates = {
        bin_dir + QStringLiteral("/jcmd.exe"),
        bin_dir + QStringLiteral("/jre/bin/jcmd.exe"),
        bin_dir + QStringLiteral("/../jcmd.exe"),
    };
    for (const QString& c : candidates) {
        if (QFileInfo::exists(c)) return QFileInfo(c).absoluteFilePath();
    }

    // PATH lookup: honour JAVA_HOME and the default install location before
    // giving up, because a launcher-managed JRE may not carry jcmd at all.
    const QString java_home = qgetenv("JAVA_HOME");
    if (!java_home.isEmpty()) {
        const QString p = java_home + QStringLiteral("/bin/jcmd.exe");
        if (QFileInfo::exists(p)) return p;
    }

    return QStringLiteral("jcmd.exe");
}

// Run jcmd with a hard timeout. The attach protocol can stall when the target
// is mid-GC or already gone, and a hung loader overlay is a worse failure than
// a clean timeout.
bool run_jcmd(const QString& exe, const QStringList& args, int timeout_ms,
              int& out_exit, QString& out_stdout, QString& out_stderr) {
    QProcess p;
    p.setProgram(exe);
    p.setArguments(args);
    p.setProcessChannelMode(QProcess::SeparateChannels);
    p.start();
    if (!p.waitForStarted(5000)) {
        out_stderr = QStringLiteral("jcmd did not start");
        return false;
    }
    if (!p.waitForFinished(timeout_ms)) {
        p.kill();
        p.waitForFinished(2000);
        out_stderr = QStringLiteral("jcmd timed out after %1 ms").arg(timeout_ms);
        return false;
    }
    out_exit = p.exitCode();
    out_stdout = QString::fromLocal8Bit(p.readAllStandardOutput());
    out_stderr = QString::fromLocal8Bit(p.readAllStandardError());
    return true;
}

// jcmd reports success as "Agent loaded into <pid>" (or similar) on stdout and
// a non-zero exit otherwise. Both are checked, because a JVM that refuses attach
// still exits 0 on some builds while printing the exception.
bool looks_like_success(const QString& out, const QString& err, int exit_code) {
    if (exit_code != 0) return false;
    const QString all = out + err;
    if (all.contains(QStringLiteral("Exception"), Qt::CaseInsensitive)) return false;
    if (all.contains(QStringLiteral("not supported"), Qt::CaseInsensitive)) return false;
    if (all.contains(QStringLiteral("Agent failed"), Qt::CaseInsensitive)) return false;
    if (all.contains(QStringLiteral("Can't load agent"), Qt::CaseInsensitive)) return false;
    return true;
}

bool plain_ascii_no_space(const QString& path) {
    for (QChar c : path) {
        if (c.unicode() > 0x7F || c == QLatin1Char(' ')) return false;
    }
    return true;
}

// The attach command is space separated and travels as ANSI, so the staged
// path must be plain ASCII without spaces. %TEMP% normally is; a profile name
// with a space or non-ASCII characters falls back to %ProgramData%.
QString stage_root() {
    const QString temp = QDir::tempPath();
    if (plain_ascii_no_space(temp)) return temp;
    wchar_t pd[MAX_PATH] = {0};
    const DWORD n = GetEnvironmentVariableW(L"ProgramData", pd, MAX_PATH);
    if (n > 0 && n < MAX_PATH) return QString::fromWCharArray(pd, static_cast<int>(n));
    return temp;
}

} // namespace

bool locate_jcmd(const std::wstring& java_image, std::wstring& out_path) {
    const QString found = jcmd_for_image(qstr(java_image));
    if (found.isEmpty()) return false;
    if (found.startsWith(QStringLiteral("jcmd.exe"))) {
        // PATH fallback; report it so the caller can log that it is unverified.
        out_path = L"jcmd.exe";
        return true;
    }
    out_path = wide(found);
    return true;
}

void clean_staged_payloads(DWORD keep_for_pid) {
    QStringList roots;
    roots << QDir::tempPath();
    wchar_t pd[MAX_PATH] = {0};
    const DWORD n = GetEnvironmentVariableW(L"ProgramData", pd, MAX_PATH);
    if (n > 0 && n < MAX_PATH) {
        roots << QString::fromWCharArray(pd, static_cast<int>(n));
    }

    for (const QString& root : roots) {
        QDir d(root);

        // Current layout: one subdirectory per attach so the loaded module
        // keeps the plain "OpenNilore.dll" base name (callers wait on that
        // name).
        const QStringList stage_dirs = d.entryList(
            QStringList{QStringLiteral("nilore_*")}, QDir::Dirs | QDir::NoDotAndDotDot);
        for (const QString& name : stage_dirs) {
            if (keep_for_pid != 0 &&
                name.contains(QStringLiteral("_%1_").arg(keep_for_pid))) {
                continue;
            }
            const QString path = root + QStringLiteral("/") + name;
            // Only touch directories this code created.
            if (!QFileInfo::exists(path + QStringLiteral("/OpenNilore.dll"))) continue;
            QDir(path).removeRecursively();
        }

        // Legacy flat files from earlier builds.
        const QStringList entries = d.entryList(
            QStringList{QStringLiteral("OpenNilore_*.dll")}, QDir::Files);
        for (const QString& name : entries) {
            if (keep_for_pid != 0 &&
                name.contains(QStringLiteral("_%1_").arg(keep_for_pid))) {
                continue;
            }
            QFile::remove(root + QStringLiteral("/") + name);
        }
    }
}

std::wstring inject_via_jvmti_attach(DWORD pid, const std::wstring& java_image,
                                     const void* dll_bytes, size_t dll_size) {
    if (!dll_bytes || dll_size < sizeof(IMAGE_DOS_HEADER)) {
        return L"payload too small";
    }

    // The attach mechanism loads a file, so the embedded payload has to land on
    // disk for this backend. Names are per-pid + tick so two runs never
    // collide, and cleanup keeps the temp directory from growing. The DLL sits
    // in a unique subdirectory under its real name: callers poll the module
    // list for "OpenNilore.dll", which only matches when the file base name is
    // not decorated.
    const QString root = stage_root();
    const QString stage_dir = root
        + QStringLiteral("/nilore_%1_%2").arg(pid).arg(GetTickCount64());
    if (!QDir().mkpath(stage_dir)) {
        return L"cannot create payload staging directory";
    }
    const QString staged = stage_dir + QStringLiteral("/OpenNilore.dll");

    {
        QFile f(staged);
        if (!f.open(QIODevice::WriteOnly | QIODevice::Truncate)) {
            return L"cannot stage payload to disk (jvmti attach needs a file)";
        }
        const qint64 written = f.write(static_cast<const char*>(dll_bytes),
                                      static_cast<qint64>(dll_size));
        f.close();
        if (written != static_cast<qint64>(dll_size)) {
            QDir(stage_dir).removeRecursively();
            return L"staged payload write incomplete";
        }
    }
    diag::note(QStringLiteral("JVMTI attach: payload staged at %1").arg(staged));

    // Fast path: speak the attach protocol directly instead of launching jcmd
    // (jcmd is itself a JVM, ~1.8s of startup before it even attaches).
    const std::wstring native_err = native_jvmti_agent_load(pid, wide(staged));
    if (native_err.empty()) {
        diag::note(QStringLiteral("JVMTI attach: agent loaded (native)"));
        return std::wstring();
    }
    diag::note(QStringLiteral("JVMTI attach: native 失败，回退 jcmd: ") + qstr(native_err));

    std::wstring jcmd;
    if (!locate_jcmd(java_image, jcmd)) {
        QDir(stage_dir).removeRecursively();
        return L"jcmd not found beside the target JVM (attach backend unavailable)";
    }

    const QString exe = qstr(jcmd);
    const QStringList args{
        QString::number(pid),
        QStringLiteral("JVMTI.agent_load"),
        staged,
    };
    diag::note(QStringLiteral("JVMTI attach: %1 %2").arg(exe, args.join(QLatin1Char(' '))));

    int exit_code = -1;
    QString out;
    QString err;
    if (!run_jcmd(exe, args, 30000, exit_code, out, err)) {
        QDir(stage_dir).removeRecursively();
        return wide(err);
    }

    if (!looks_like_success(out, err, exit_code)) {
        QDir(stage_dir).removeRecursively();
        const QString detail = (err + out).trimmed();
        return wide(QStringLiteral("jcmd JVMTI.agent_load failed (exit %1): %2")
                        .arg(exit_code)
                        .arg(detail.left(400)));
    }

    diag::note(QStringLiteral("JVMTI attach: agent loaded (exit %1)").arg(exit_code));
    // Left on disk: the JVM holds the module open. clean_staged_payloads()
    // sweeps these on the next loader run.
    return std::wstring();
}

} // namespace loader
