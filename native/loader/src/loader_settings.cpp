#include "loader_settings.h"

#include <windows.h>
#include <shlobj.h>

#include <QDir>
#include <QFile>
#include <QJsonDocument>
#include <QJsonObject>
#include <QStandardPaths>
#include <QVariantMap>

#include <cstdio>

namespace loader_settings {

namespace {

QHash<QString, QVariant> g_cache;

// Opaque directory name under %APPDATA%.
//
// It used to be "OpenNilore": a folder whose name is a direct, permanent pointer
// to this client, sitting in the single most commonly enumerated directory on a
// Windows profile. Anti-cheat sweeps list %APPDATA% as a matter of course, and
// unlike the temp files this one survived every session, so it was the most
// durable artefact the project left on disk.
constexpr wchar_t kSettingsDir[] = L"6b1e0d4a";
constexpr wchar_t kLegacyDir[] = L"OpenNilore";

// One-time migration off the branded path, then removal of the old file and (if
// now empty) the old directory, so nothing named OpenNilore is left behind.
void migrate_legacy(const QString& base) {
    const QString current = QString::fromWCharArray(kSettingsDir);
    const QString legacy = QString::fromWCharArray(kLegacyDir);
    QDir baseDir(base);
    if (baseDir.exists(current)) return;

    QDir oldDir(baseDir.filePath(legacy));
    const QString legacyFile = oldDir.filePath(QStringLiteral("settings.json"));
    if (!QFile::exists(legacyFile)) return;

    baseDir.mkpath(current);
    const QString target = baseDir.filePath(current) + QStringLiteral("/settings.json");
    if (QFile::copy(legacyFile, target)) {
        QFile::remove(legacyFile);
        // rmdir only succeeds when the directory is empty: user files are kept.
        QDir().rmdir(baseDir.filePath(legacy));
    }
}

// Compute %APPDATA%\<opaque>\settings.json (respects FOLDERID_RoamingAppData
// via SHGetKnownFolderPath - not the legacy CSIDL fallback so it works in
// non-roaming scenarios too).
QString settings_file() {
    static const QString path = [] {
        wchar_t* raw = nullptr;
        HRESULT hr = SHGetKnownFolderPath(FOLDERID_RoamingAppData,
                                          KF_FLAG_CREATE, nullptr, &raw);
        if (FAILED(hr) || !raw) return QString();
        QString base = QString::fromWCharArray(raw);
        CoTaskMemFree(raw);
        if (base.isEmpty()) return QString();

        migrate_legacy(base);

        QDir d(base);
        const QString name = QString::fromWCharArray(kSettingsDir);
        if (!d.mkpath(name)) return QString();
        return d.filePath(name) + QStringLiteral("/settings.json");
    }();
    return path;
}

QJsonObject read_json() {
    const QString file = settings_file();
    if (file.isEmpty()) return {};
    QFile f(file);
    if (!f.open(QIODevice::ReadOnly)) return {};
    QByteArray data = f.readAll();
    QJsonParseError err{};
    QJsonDocument doc = QJsonDocument::fromJson(data, &err);
    if (err.error != QJsonParseError::NoError || !doc.isObject()) return {};
    return doc.object();
}

bool write_json(const QJsonObject& obj) {
    const QString file = settings_file();
    if (file.isEmpty()) return false;
    QFile f(file);
    if (!f.open(QIODevice::WriteOnly | QIODevice::Truncate)) return false;
    QJsonDocument doc(obj);
    f.write(doc.toJson(QJsonDocument::Indented));
    f.close();
    return true;
}

} // namespace

std::string settings_path() {
    return settings_file().toStdString();
}

QHash<QString, QVariant> load_all() {
    if (!g_cache.isEmpty()) return g_cache;
    QJsonObject obj = read_json();
    for (auto it = obj.begin(); it != obj.end(); ++it) {
        g_cache.insert(it.key(), it.value().toVariant());
    }
    return g_cache;
}

void save_value(const QString& key, const QVariant& value) {
    QJsonObject obj = read_json();
    obj.insert(key, QJsonValue::fromVariant(value));
    if (write_json(obj)) {
        load_all();              // reload cache
        g_cache.insert(key, value);
    }
}

bool is_hwid_spoof_enabled() {
    QVariant v = load_all().value(kKeyHwidSpoof());
    return v.isValid() && v.toBool();
}

bool is_native_bypass_enabled() {
    QHash<QString, QVariant> all = load_all();
    QVariant v = all.value(kKeyNativeBypass());
    if (v.isValid()) {
        return v.toBool();
    }
    QVariant legacy = all.value(kKeyLegacyEarlyMode());
    return legacy.isValid() && legacy.toBool();
}

QString hwid_custom_value(const QString& key) {
    QVariant v = load_all().value(key);
    return v.isValid() ? v.toString() : QString();
}

int inject_delay_ms() {
    QVariant v = load_all().value(kKeyInjectDelay());
    if (!v.isValid()) return 3000;
    bool ok = false;
    int ms = v.toInt(&ok);
    if (!ok) return 3000;
    if (ms < 0) return 0;
    if (ms > 60000) return 60000;
    return ms;
}

QString payload_path() {
    QVariant v = load_all().value(kKeyPayloadPath());
    return v.isValid() ? v.toString().trimmed() : QString();
}

int inject_mode() {
    QVariant v = load_all().value(kKeyInjectMode());
    if (!v.isValid()) return 0;
    bool ok = false;
    const int mode = v.toInt(&ok);
    if (!ok || mode < 0 || mode > 2) return 0;
    return mode;
}

} // namespace loader_settings