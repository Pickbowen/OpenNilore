#include "MainWindow.h"
#include "SplashScreen.h"
#include "UiTheme.h"
#include "attach_inject.h"
#include "autoquit.h"
#include "diag_log.h"
#include "inject_support.h"

#include <QApplication>
#include <QFont>
#include <QStyleFactory>

int main(int argc, char** argv) {
    // Ask for SeDebugPrivilege before anything touches a target process. A game
    // started by an elevated launcher refuses OpenProcess without it, and the
    // user then sees only "access denied" several screens later. Failure is not
    // fatal - the loader still runs, and the injection path explains what to fix.
    loader::enable_debug_privilege();
    loader::diag::start();

    // The attach backend stages the payload to %TEMP%, and a staged copy cannot
    // be deleted while the JVM has it loaded. Sweep the ones from previous runs
    // here rather than leaving them to accumulate.
    loader::clean_staged_payloads();

    // Debug-only: if the env var is set, auto-quit 1.2 s after the event loop
    // starts so the process can be launched non-interactively and observed
    // for the startup crash (0xC0000005). Keep the variable name non-secret;
    // it is window-dressing for local testing only.
    const bool dbgAutoQuit = qEnvironmentVariableIsSet("OPENZEN_AUTO_QUIT");
    QApplication::setHighDpiScaleFactorRoundingPolicy(
        Qt::HighDpiScaleFactorRoundingPolicy::PassThrough);

    QApplication app(argc, argv);
    if (dbgAutoQuit) {
        loader::dbg::installAutoQuit(&app);
    }
    QApplication::setStyle(QStyleFactory::create(QStringLiteral("Fusion")));

    QFont appFont(loader::ui::uiFontFamily());
    appFont.setPixelSize(12);
    appFont.setStyleStrategy(QFont::PreferAntialias);
    QApplication::setFont(appFont);

    QApplication::setApplicationName(QStringLiteral("OpenNilore Loader"));
    QApplication::setOrganizationName(QStringLiteral("OpenNilore"));

    // Main window is constructed up front but kept hidden until the splash
    // emits finished(), so its windowOpacity starts at 0 (set in showEvent
    // on its first show inside playEntrance()).
    auto* main = new loader::MainWindow();

    auto* splash = new loader::SplashScreen();
    QObject::connect(splash, &loader::SplashScreen::finished, main, [main] {
        main->playEntrance();
    });
    splash->start();

    int rc = app.exec();
    delete main;
    return rc;
}
