# Qt-side toggles: AUTOMOC for our Q_OBJECT classes, AUTORCC for any .qrc.
set(CMAKE_AUTOMOC ON)
set(CMAKE_AUTORCC ON)
set(CMAKE_AUTOUIC ON)

find_package(Qt6 6.4 COMPONENTS Widgets REQUIRED)

# Stage the freshly-built OpenNilore.dll into the loader's binary dir so rc.exe
# can pick it up as an RCDATA resource (embedded in the .exe).
set(EMBED_DIR "${CMAKE_CURRENT_BINARY_DIR}/embedded_dll")
add_custom_command(
    OUTPUT  "${EMBED_DIR}/OpenNilore.dll"
    COMMAND ${CMAKE_COMMAND} -E make_directory "${EMBED_DIR}"
    COMMAND ${CMAKE_COMMAND} -E copy $<TARGET_FILE:OpenNilore> "${EMBED_DIR}/OpenNilore.dll"
    DEPENDS OpenNilore
    COMMENT "Staging OpenNilore.dll into loader resources"
)
add_custom_target(stage_dll_for_loader DEPENDS "${EMBED_DIR}/OpenNilore.dll")

qt_add_executable(OpenNiloreLoader WIN32
    src/main.cpp
    src/autoquit.cpp
    src/autoquit.h
    src/MainWindow.cpp
    src/MainWindow.h
    src/SplashScreen.cpp
    src/SplashScreen.h
    src/TitleBar.cpp
    src/TitleBar.h
    src/InstanceList.cpp
    src/InstanceList.h
    src/InstanceRow.cpp
    src/InstanceRow.h
    src/InjectionOverlay.cpp
    src/InjectionOverlay.h
    src/CrashReport.cpp
    src/CrashReport.h
    src/CrashReportDialog.cpp
    src/CrashReportDialog.h
    src/diag_log.cpp
    src/diag_log.h
    src/Sidebar.cpp
    src/Sidebar.h
    src/SettingsPage.cpp
    src/SettingsPage.h
    src/PillSwitch.cpp
    src/PillSwitch.h
    src/UiTheme.h
    src/ThemePage.cpp
    src/ThemePage.h
    src/loader_settings.cpp
    src/loader_settings.h
    src/hwid_spoof.cpp
    src/hwid_spoof.h
    src/process_list.cpp
    src/injector.cpp
    src/attach_inject.cpp
    src/attach_inject.h
    src/attach_native.cpp
    src/attach_native.h
    src/inject_support.cpp
    src/inject_support.h
    src/syscalls.cpp
    src/early_inject.cpp
    src/early_inject.h
    src/manual_map.cpp
    src/loadlibrary_inject.cpp
    src/loadlibrary_inject.h
    src/embedded_dll.cpp
    src/window_title.cpp
    res/loader.rc
)

add_dependencies(OpenNiloreLoader stage_dll_for_loader)

target_include_directories(OpenNiloreLoader PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/src
    ${CMAKE_CURRENT_SOURCE_DIR}/res
)

# Tell rc.exe to look in EMBED_DIR (where OpenNilore.dll was staged) when
# resolving the RCDATA "OpenNilore.dll" reference in loader.rc.
set_source_files_properties(res/loader.rc PROPERTIES
    COMPILE_FLAGS "/I\"${EMBED_DIR}\""
)

target_link_libraries(OpenNiloreLoader PRIVATE
    Qt6::Widgets
    psapi
    shlwapi
    user32
    d3d11
    dxgi
    dwmapi   # DwmSetWindowAttribute for Win11 rounded corners on frameless window
)

# Build-time git revision passed in by Gradle (gradle.properties /
# CI). Stamped into the window title so a built loader can be
# traced back to its source commit.
if(DEFINED OPENZEN_BUILD_REVISION AND NOT OPENZEN_BUILD_REVISION STREQUAL "")
    target_compile_definitions(OpenNiloreLoader PRIVATE
        OPENZEN_BUILD_REVISION="${OPENZEN_BUILD_REVISION}")
endif()

set_target_properties(OpenNiloreLoader PROPERTIES
    OUTPUT_NAME "OpenNiloreLoader"
)

if(MSVC)
    # requireAdministrator: lets the loader OpenProcess / VirtualAllocEx /
    # CreateRemoteThread against javaw.exe even when the launcher was
    # itself started elevated. UAC consent prompts once on launch.
    set_target_properties(OpenNiloreLoader PROPERTIES
        LINK_FLAGS "/SUBSYSTEM:WINDOWS /MANIFESTUAC:\"level='requireAdministrator' uiAccess='false'\""
    )
endif()
