#pragma once

// Loader persistent settings backed by a small JSON. The loader targets Qt6
// (Qt6::Widgets is found by CMake above), so QJsonDocument is fine here.

#include <QHash>
#include <QStringList>
#include <QVariant>

#include <string>

namespace loader_settings {

// Keys (stable across versions). Keep these strings short & clear so the
// settings JSON stays readable.
inline QString kKeyHwidSpoof()   { return QStringLiteral("hwidSpoof"); }
inline QString kKeyNativeBypass(){ return QStringLiteral("nativeBypass"); }
inline QString kKeyLegacyEarlyMode() { return QStringLiteral("earlyMode"); }
inline QString kKeyMachineGuid() { return QStringLiteral("hwid.machineGuid"); }
inline QString kKeyVolumeSerial(){ return QStringLiteral("hwid.volumeSerial"); }
inline QString kKeyMac()         { return QStringLiteral("hwid.mac"); }
inline QString kKeyComputerName(){ return QStringLiteral("hwid.computerName"); }
inline QString kKeyProductId()   { return QStringLiteral("hwid.productId"); }
inline QString kKeyInjectDelay() { return QStringLiteral("injectDelayMs"); }
inline QString kKeyPayloadPath() { return QStringLiteral("payload.path"); }
inline QString kKeyInjectMode()  { return QStringLiteral("inject.mode"); }

// Path of the settings file. Windows: %APPDATA%\OpenNilore\settings.json
// (load_data_at_startup). Returns empty on failure.
std::string settings_path();

// Load all settings into a QHash<QString,QVariant>. Returns the parsed map
// (empty if missing/corrupt).
QHash<QString, QVariant> load_all();

// Persist the given key/value into the settings store.
void save_value(const QString& key, const QVariant& value);

// Convenience typed accessors.
bool is_hwid_spoof_enabled();
// Native Bypass: relaunch the instance suspended and inject before it resumes, so
// our DLL is already resident before anything the game loads afterwards (the
// AC's loader included) gets a chance to run. Default OFF.
bool is_native_bypass_enabled();
QString hwid_custom_value(const QString& key);

// Extra wait before the injection worker touches the process, in milliseconds
// (default 3000, clamped to 0..60000).
//
// The trigger fires when the Minecraft process appears, but a freshly started
// JVM has not finished loading classes yet - MaxHook looks for
// net/minecraft/* classes the moment it is mapped and does not survive being
// mapped into a JVM that has none of them yet. This window is what separates
// "attached too early" from "the payload rejected this host", and only the user
// can tell how slow their machine starts.
int inject_delay_ms();

// Absolute path of an external payload to inject after the spoofer
// (settings.json `payload.path`). Empty when the user has not chosen one.
QString payload_path();

// Injection backend (settings.json `inject.mode`).
//   0 = auto: JVMTI attach -> LoadLibrary -> manual map (default)
//   1 = JVMTI attach only
//   2 = LoadLibrary only (skips attach)
// The attach backend needs the payload on disk; see attach_inject.h.
int inject_mode();

// For settings.json on disk, we store as a simple JSON object. On Windows we
// keep it under %APPDATA% so it moves with the user profile (what a desktop
// app would expect), not in the exe directory (which would survive uninstall).
} // namespace loader_settings