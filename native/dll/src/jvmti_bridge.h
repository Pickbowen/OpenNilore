#pragma once

#include <jni.h>
#include <jvmti.h>
#include <string>

namespace openzen::jvmtib {

    bool install(JNIEnv* env, JavaVM* vm, jobject game_loader,
                 const std::wstring& jar_path);

    bool bridge_ready();

    bool prepared();

} // namespace openzen::jvmtib
