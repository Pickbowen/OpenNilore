set(JAR_SOURCE "${CMAKE_SOURCE_DIR}/nilore.jar")
set(JAR_STAGED "${CMAKE_CURRENT_BINARY_DIR}/nilore.jar")

if(NOT EXISTS ${JAR_SOURCE})
    message(WARNING
        "nilore.jar not found at ${JAR_SOURCE}; "
        "did you run the Gradle 'stageNativeJar' task first? "
        "The DLL will be built but the embedded jar resource will be empty.")
    file(WRITE ${JAR_STAGED} "")
else()
    configure_file(${JAR_SOURCE} ${JAR_STAGED} COPYONLY)
endif()

# Minimal agent jar (PatchAgent only). Embedded separately so Agent_OnAttach never
# sees the client jar: instrument.dll appends whatever jar it is given to the system
# class loader, and that copy cannot resolve minecraft@1.21.11 classes.
set(AGENT_JAR_SOURCE "${CMAKE_SOURCE_DIR}/agent.jar")
set(AGENT_JAR_STAGED "${CMAKE_CURRENT_BINARY_DIR}/agent.jar")
if(NOT EXISTS ${AGENT_JAR_SOURCE})
    message(WARNING
        "agent.jar not found at ${AGENT_JAR_SOURCE}; "
        "did you run the Gradle 'agentJar' task first? Patches will not install.")
    file(WRITE ${AGENT_JAR_STAGED} "")
else()
    configure_file(${AGENT_JAR_SOURCE} ${AGENT_JAR_STAGED} COPYONLY)
endif()

add_library(OpenZen SHARED
    src/main.cpp
    src/jvm_attach.cpp
    src/jar_extract.cpp
    src/class_loader.cpp
    src/diagnostics.cpp
    src/hwid_hook.cpp
    src/hwid_wmi.cpp
    src/hwid_wmi_vtbl.cpp
    src/hwid_config.cpp
    src/hwid_firmware.cpp
    src/hwid_disk.cpp
    src/hwid_net.cpp
    src/iat_patch.cpp
    src/inline_hook.cpp
    src/jni_probe.cpp
    src/nt_guard.cpp
    src/spoof_values.cpp
    res/openzen.rc
)

target_include_directories(OpenZen PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/src
    ${CMAKE_CURRENT_SOURCE_DIR}/res
)

# rc.exe needs to find nilore.jar (staged into CMAKE_CURRENT_BINARY_DIR by the
# configure_file above) when assembling RCDATA from openzen.rc.
set_source_files_properties(res/openzen.rc PROPERTIES
    COMPILE_FLAGS "/I\"${CMAKE_CURRENT_BINARY_DIR}\""
)

target_compile_definitions(OpenZen PRIVATE
    OPENZEN_DLL_EXPORTS
)

set_target_properties(OpenZen PROPERTIES
    OUTPUT_NAME "OpenZen"
    PREFIX ""
)

# We do not link jvm.dll: jvm.dll is already loaded in the host process when the
# DLL is injected, and JNI_GetCreatedJavaVMs is provided by it. We only need
# the JNI headers at compile time.
