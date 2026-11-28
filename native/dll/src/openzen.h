#pragma once

#include <windows.h>
#include <jni.h>
#include <jvmti.h>
#include <string>

namespace openzen {

extern HMODULE g_self_module;

namespace log {
    void init();
    void info(const char* fmt, ...);
    void error(const char* fmt, ...);
}

namespace jar {
    // Extract the IDR_NILORE_JAR resource embedded in OpenNilore.dll into a temporary
    // file under %TEMP%. Returns the absolute path on success.
    bool extract_embedded(std::wstring& out_path);

    // Extract the IDR_NILORE_AGENT resource: the dependency-free agent jar that is
    // handed to Agent_OnAttach. The full client jar must NOT go through the agent,
    // otherwise the JVM appends it to the system class loader and client classes end
    // up defined twice (once there without minecraft@1.21.11 in sight).
    bool extract_embedded_agent(std::wstring& out_path);
}

namespace jvm {
    // Locate the running JavaVM in the current process. Returns nullptr if no
    // JVM is available (the DLL was injected into a non-Java process).
    JavaVM* find_vm();

    // Same object as find_vm(), but waits for the JVM to show up first: Early
    // Mode maps the DLL into the process before the JVM exists. Polls quietly
    // (find_vm() logs every miss) and returns nullptr once timeout_ms is up.
    JavaVM* wait_for_vm(unsigned timeout_ms);

    // Call Agent_OnAttach in the JDK's instrument.dll, pointing it at the given
    // agent jar. After this returns 0 the jar's Agent-Class entry point
    // (PatchAgent.agentmain) will have been invoked and the JDK's
    // InstrumentationImpl will be live.
    jint attach_instrument(JavaVM* vm, const std::wstring& jar_path);
}

namespace classes {
    // Walk loaded classes via JVMTI to find the class loader that defined
    // net.minecraft.client.Minecraft - the Forge GameClassLoader. Returns a
    // local JNI reference (caller manages lifetime).
    jobject find_game_class_loader(JavaVM* vm, JNIEnv* env);

    // Build URLClassLoader(jar, parent=gameLoader) and load DllBootstrap.
    // Returns a local JNI reference to the class.
    jclass load_dll_bootstrap(JNIEnv* env, jobject game_loader,
                              const std::wstring& jar_path);
}

} // namespace openzen
