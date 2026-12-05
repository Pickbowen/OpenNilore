#pragma once

#include <windows.h>
#include <jni.h>
#include <jvmti.h>
#include <string>

namespace openzen {

extern HMODULE g_self_module;

namespace log {
#if defined(OPENZEN_RELEASE)
    inline void init() {}
    template <typename... A> inline void info(const char*, A&&...) {}
    template <typename... A> inline void error(const char*, A&&...) {}
#else
    void init();
    void info(const char* fmt, ...);
    void error(const char* fmt, ...);
#endif
}

namespace jar {
    bool extract_embedded(std::wstring& out_path);

    bool extract_embedded_agent(std::wstring& out_path);

    void delete_silently(const std::wstring& path);
}

namespace jvm {
    JavaVM* find_vm();

    JavaVM* wait_for_vm(unsigned timeout_ms);

    jint attach_instrument(JavaVM* vm, const std::wstring& jar_path);
}

namespace classes {
    jobject find_game_class_loader(JavaVM* vm, JNIEnv* env);

    jclass load_dll_bootstrap(JNIEnv* env, jobject game_loader,
                              const std::wstring& jar_path);
}

} // namespace openzen
