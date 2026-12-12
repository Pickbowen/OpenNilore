#include "openzen.h"
#include "jvmti_bridge.h"
#include "generated_names.h"
#include "reentry_guard.h"

#include <atomic>
#include <cstring>
#include <string>
#include <utility>
#include <vector>

namespace openzen::jvmtib {

namespace {

    struct ClassBlob {
        std::string internal_name;
        std::vector<unsigned char> bytes;
    };

    jvmtiEnv* g_jvmti = nullptr;
    jclass g_bridge = nullptr;
    jmethodID g_transform = nullptr;
    std::vector<std::string> g_targets;
    std::atomic<bool> g_targets_published{false};

    bool g_bridge_ready = false;
    bool g_prepared = false;


    bool is_target(const char* name) {
        if (!name) return false;
        if (!g_targets_published.load(std::memory_order_acquire)) return false;
        for (const std::string& t : g_targets) {
            if (t == name) return true;
        }
        return false;
    }

    bool clear_pending(JNIEnv* env, const char* where) {
        if (!env->ExceptionCheck()) return false;
        log::error("exception in class load hook (%s)", where);
        env->ExceptionClear();
        return true;
    }

    struct HookGuard {
        const bool outer;
        HookGuard() : outer(openzen::reentry::enter(openzen::reentry::kSlotJvmti)) {}
        ~HookGuard() { if (outer) openzen::reentry::leave(openzen::reentry::kSlotJvmti); }
    };

    void JNICALL class_file_load_hook(jvmtiEnv* jvmti, JNIEnv* env,
                                      jclass, jobject, const char* name, jobject,
                                      jint class_data_len, const unsigned char* class_data,
                                      jint* new_class_data_len, unsigned char** new_class_data) {
        if (!name || !g_bridge || !g_transform) return;
        if (!is_target(name)) return;
        if (openzen::reentry::inside(openzen::reentry::kSlotJvmti)) return;

        HookGuard guard;

        jbyteArray input = env->NewByteArray(class_data_len);
        if (!input) { clear_pending(env, "NewByteArray"); return; }

        env->SetByteArrayRegion(input, 0, class_data_len,
                                reinterpret_cast<const jbyte*>(class_data));
        if (clear_pending(env, "SetByteArrayRegion")) {
            env->DeleteLocalRef(input);
            return;
        }

        jstring jname = env->NewStringUTF(name);
        if (!jname) {
            clear_pending(env, "NewStringUTF");
            env->DeleteLocalRef(input);
            return;
        }

        jobject result = env->CallStaticObjectMethod(g_bridge, g_transform, jname, input);
        if (clear_pending(env, "transform")) {
            result = nullptr;
        }

        if (result) {
            jsize len = env->GetArrayLength(static_cast<jbyteArray>(result));
            unsigned char* out = nullptr;
            if (jvmti->Allocate(len, &out) == JVMTI_ERROR_NONE && out) {
                env->GetByteArrayRegion(static_cast<jbyteArray>(result), 0, len,
                                        reinterpret_cast<jbyte*>(out));
                if (env->ExceptionCheck()) {
                    env->ExceptionClear();
                    jvmti->Deallocate(out);
                } else {
                    *new_class_data_len = len;
                    *new_class_data = out;
                }
            }
            env->DeleteLocalRef(result);
        }

        env->DeleteLocalRef(jname);
        env->DeleteLocalRef(input);
    }

    struct ZipApi {
        jclass zipFileCls = nullptr;
        jmethodID zipFileCtor = nullptr;
        jmethodID entries = nullptr;
        jmethodID close = nullptr;
        jmethodID getInputStream = nullptr;
        jclass enumCls = nullptr;
        jmethodID hasMore = nullptr;
        jmethodID nextEl = nullptr;
        jclass entryCls = nullptr;
        jmethodID entryName = nullptr;
        jmethodID entryIsDir = nullptr;
        jclass streamCls = nullptr;
        jmethodID readAll = nullptr;
        jmethodID streamClose = nullptr;

        bool resolve(JNIEnv* env) {
            zipFileCls = env->FindClass("java/util/zip/ZipFile");
            enumCls = env->FindClass("java/util/Enumeration");
            entryCls = env->FindClass("java/util/zip/ZipEntry");
            streamCls = env->FindClass("java/io/InputStream");
            if (!zipFileCls || !enumCls || !entryCls || !streamCls) return false;

            zipFileCtor = env->GetMethodID(zipFileCls, "<init>", "(Ljava/lang/String;)V");
            entries = env->GetMethodID(zipFileCls, "entries", "()Ljava/util/Enumeration;");
            close = env->GetMethodID(zipFileCls, "close", "()V");
            getInputStream = env->GetMethodID(zipFileCls, "getInputStream",
                                              "(Ljava/util/zip/ZipEntry;)Ljava/io/InputStream;");
            hasMore = env->GetMethodID(enumCls, "hasMoreElements", "()Z");
            nextEl = env->GetMethodID(enumCls, "nextElement", "()Ljava/lang/Object;");
            entryName = env->GetMethodID(entryCls, "getName", "()Ljava/lang/String;");
            entryIsDir = env->GetMethodID(entryCls, "isDirectory", "()Z");
            readAll = env->GetMethodID(streamCls, "readAllBytes", "()[B");
            streamClose = env->GetMethodID(streamCls, "close", "()V");
            return zipFileCtor && entries && getInputStream && hasMore && nextEl
                    && entryName && entryIsDir && readAll && streamClose;
        }
    };

    bool read_class_entries(JNIEnv* env, const ZipApi& api, const std::wstring& jar_path,
                            std::vector<ClassBlob>& out) {
        jstring path = env->NewString(reinterpret_cast<const jchar*>(jar_path.c_str()),
                                      static_cast<jsize>(jar_path.size()));
        if (!path) { clear_pending(env, "NewString(jar path)"); return false; }
        jobject zip = env->NewObject(api.zipFileCls, api.zipFileCtor, path);
        env->DeleteLocalRef(path);
        if (!zip) {
            clear_pending(env, "new ZipFile");
            return false;
        }

        jobject enumeration = env->CallObjectMethod(zip, api.entries);
        if (!enumeration) {
            clear_pending(env, "ZipFile.entries");
            env->CallVoidMethod(zip, api.close);
            env->DeleteLocalRef(zip);
            return false;
        }

        while (!clear_pending(env, "hasMoreElements")
                && env->CallBooleanMethod(enumeration, api.hasMore)) {
            jobject entry = env->CallObjectMethod(enumeration, api.nextEl);
            if (!entry) { clear_pending(env, "nextElement"); break; }

            if (env->CallBooleanMethod(entry, api.entryIsDir)) {
                env->DeleteLocalRef(entry);
                continue;
            }

            jstring jname = static_cast<jstring>(env->CallObjectMethod(entry, api.entryName));
            if (jname) {
                const char* utf = env->GetStringUTFChars(jname, nullptr);
                if (utf) {
                    std::string name(utf);
                    env->ReleaseStringUTFChars(jname, utf);

                    if (name.size() > 6 && name.compare(name.size() - 6, 6, ".class") == 0
                            && name.compare(0, 9, "META-INF/") != 0) {
                        jobject stream = env->CallObjectMethod(zip, api.getInputStream, entry);
                        if (stream) {
                            jbyteArray bytes = static_cast<jbyteArray>(
                                    env->CallObjectMethod(stream, api.readAll));
                            if (clear_pending(env, "readAllBytes")) {
                                bytes = nullptr;
                            }
                            if (bytes) {
                                jsize len = env->GetArrayLength(bytes);
                                ClassBlob blob;
                                blob.internal_name = name.substr(0, name.size() - 6);
                                blob.bytes.resize(static_cast<size_t>(len));
                                env->GetByteArrayRegion(bytes, 0, len,
                                                        reinterpret_cast<jbyte*>(blob.bytes.data()));
                                if (!clear_pending(env, "GetByteArrayRegion")) {
                                    out.push_back(std::move(blob));
                                }
                                env->DeleteLocalRef(bytes);
                            }
                            env->CallVoidMethod(stream, api.streamClose);
                            clear_pending(env, "stream.close");
                            env->DeleteLocalRef(stream);
                        }
                    }
                }
                env->DeleteLocalRef(jname);
            }
            env->DeleteLocalRef(entry);
            clear_pending(env, "entry loop");
        }

        env->CallVoidMethod(zip, api.close);
        clear_pending(env, "ZipFile.close");
        env->DeleteLocalRef(zip);
        return !out.empty();
    }

    bool is_duplicate_definition(JNIEnv* env, jthrowable pending) {
        if (!pending) return false;

        jclass linkage = env->FindClass("java/lang/LinkageError");
        if (!linkage) { env->ExceptionClear(); return false; }
        bool is_linkage = env->IsInstanceOf(pending, linkage) != 0;
        env->DeleteLocalRef(linkage);
        if (!is_linkage) { env->ExceptionClear(); return false; }

        jclass throwable = env->FindClass("java/lang/Throwable");
        if (!throwable) { env->ExceptionClear(); return false; }
        jmethodID getMessage = env->GetMethodID(throwable, "getMessage", "()Ljava/lang/String;");
        env->DeleteLocalRef(throwable);
        if (!getMessage) { env->ExceptionClear(); return false; }

        jstring message = static_cast<jstring>(env->CallObjectMethod(pending, getMessage));
        if (env->ExceptionCheck()) { env->ExceptionClear(); return false; }

        bool duplicate = false;
        if (message) {
            const char* utf = env->GetStringUTFChars(message, nullptr);
            if (utf) {
                duplicate = std::strstr(utf, "duplicate class definition") != nullptr;
                env->ReleaseStringUTFChars(message, utf);
            }
            env->DeleteLocalRef(message);
        }
        env->ExceptionClear();
        return duplicate;
    }

    int define_all(JNIEnv* env, jobject loader, const std::wstring& jar_path) {
        ZipApi api;
        if (!api.resolve(env)) {
            log::error("java.util.zip API resolution failed");
            return 0;
        }

        std::vector<ClassBlob> blobs;
        if (!read_class_entries(env, api, jar_path, blobs)) {
            log::error("No classes found in jar");
            return 0;
        }

        std::vector<bool> done(blobs.size(), false);
        bool progressed = true;
        int pass = 0;

        while (progressed) {
            progressed = false;
            ++pass;
            for (size_t i = 0; i < blobs.size(); ++i) {
                if (done[i]) continue;
                ClassBlob& blob = blobs[i];
                jclass cls = env->DefineClass(
                        blob.internal_name.c_str(), loader,
                        reinterpret_cast<const jbyte*>(blob.bytes.data()),
                        static_cast<jsize>(blob.bytes.size()));
                if (cls) {
                    env->DeleteLocalRef(cls);
                    done[i] = true;
                    progressed = true;
                } else {
                    bool duplicate = false;
                    if (env->ExceptionCheck()) {
                        jthrowable pending = env->ExceptionOccurred();
                        env->ExceptionClear();
                        duplicate = is_duplicate_definition(env, pending);
                        env->DeleteLocalRef(pending);
                        env->ExceptionClear();
                    }
                    if (duplicate) {
                        done[i] = true;
                        progressed = true;
                    }
                }
            }
            if (pass > 16) break;
        }

        int missing = 0;
        for (bool d : done) if (!d) ++missing;
        log::info("DefineClass: %d unresolved of %d", missing, (int)blobs.size());
        return static_cast<int>(blobs.size()) - missing;
    }

    jclass find_loaded_class(JNIEnv* env, jobject loader, const char* name) {
        if (!name || !loader) return nullptr;

        std::string internal(name);
        for (char& c : internal) {
            if (c == '.') c = '/';
        }

        jint count = 0;
        jclass* classes = nullptr;
        if (g_jvmti->GetClassLoaderClasses(loader, &count, &classes) != JVMTI_ERROR_NONE || !classes) {
            return nullptr;
        }
        const std::string want = "L" + internal + ";";
        jclass found = nullptr;
        for (jint i = 0; i < count && !found; ++i) {
            char* sig = nullptr;
            if (g_jvmti->GetClassSignature(classes[i], &sig, nullptr) == JVMTI_ERROR_NONE && sig) {
                if (want == sig) found = classes[i];
                g_jvmti->Deallocate(reinterpret_cast<unsigned char*>(sig));
            }
        }
        g_jvmti->Deallocate(reinterpret_cast<unsigned char*>(classes));
        env->ExceptionClear();
        return found;
    }

    bool cache_bridge(JNIEnv* env, jobject game_loader) {
        jclass local = find_loaded_class(env, game_loader, OZ_BRIDGE_FQCN);
        if (!local) {
            log::error("bridge class not on the game loader");
            return false;
        }
        g_transform = env->GetStaticMethodID(local, "transform", "(Ljava/lang/String;[B)[B");
        if (!g_transform) {
            env->ExceptionClear();
            return false;
        }
        if (g_bridge) { env->DeleteGlobalRef(g_bridge); g_bridge = nullptr; }
        g_bridge = static_cast<jclass>(env->NewGlobalRef(local));
        if (!g_bridge) return false;
        g_bridge_ready = true;
        return true;
    }

    std::vector<jclass> collect_loaded_targets(JNIEnv* env) {
        std::vector<jclass> found;
        jint count = 0;
        jclass* classes = nullptr;
        if (g_jvmti->GetLoadedClasses(&count, &classes) != JVMTI_ERROR_NONE || !classes) {
            return found;
        }
        for (jint i = 0; i < count; ++i) {
            char* sig = nullptr;
            if (g_jvmti->GetClassSignature(classes[i], &sig, nullptr) != JVMTI_ERROR_NONE) continue;
            if (sig) {
                std::string signature(sig);
                if (signature.size() > 2 && signature.front() == 'L' && signature.back() == ';') {
                    std::string internal = signature.substr(1, signature.size() - 2);
                    if (is_target(internal.c_str())) found.push_back(classes[i]);
                }
                g_jvmti->Deallocate(reinterpret_cast<unsigned char*>(sig));
            }
        }
        g_jvmti->Deallocate(reinterpret_cast<unsigned char*>(classes));
        return found;
    }

} // namespace

bool install(JNIEnv* env, JavaVM* vm, jobject game_loader,
             const std::wstring& jar_path) {
    if (vm->GetEnv(reinterpret_cast<void**>(&g_jvmti), JVMTI_VERSION_1_2) != JNI_OK || !g_jvmti) {
        return false;
    }

    jvmtiCapabilities caps{};
    caps.can_redefine_classes = 1;
    caps.can_retransform_classes = 1;
    caps.can_generate_all_class_hook_events = 1;
    if (g_jvmti->AddCapabilities(&caps) != JVMTI_ERROR_NONE) {
        return false;
    }

    if (define_all(env, game_loader, jar_path) <= 0) {
        return false;
    }

    if (!cache_bridge(env, game_loader)) {
        return false;
    }

    {
        jclass bridge = find_loaded_class(env, game_loader, OZ_BRIDGE_FQCN);
        if (!bridge) return false;
        jmethodID prepare = env->GetStaticMethodID(bridge, "prepare",
                                                   "(Ljava/lang/String;Ljava/lang/ClassLoader;)V");
        if (!prepare) { env->ExceptionClear(); env->DeleteLocalRef(bridge); return false; }
        jstring path = env->NewString(reinterpret_cast<const jchar*>(jar_path.c_str()),
                                      static_cast<jsize>(jar_path.size()));
        env->CallStaticVoidMethod(bridge, prepare, path, game_loader);
        bool threw = env->ExceptionCheck();
        if (threw) env->ExceptionClear();
        if (path) env->DeleteLocalRef(path);
        env->DeleteLocalRef(bridge);
        if (threw) return false;
        g_prepared = true;
    }

    {
        jclass bridge = find_loaded_class(env, game_loader, OZ_BRIDGE_FQCN);
        if (!bridge) return false;
        jmethodID targets = env->GetStaticMethodID(bridge, "targets", "()[Ljava/lang/String;");
        if (!targets) { env->ExceptionClear(); env->DeleteLocalRef(bridge); return false; }
        jobjectArray arr = static_cast<jobjectArray>(
                env->CallStaticObjectMethod(bridge, targets));
        if (env->ExceptionCheck()) {
            env->ExceptionClear();
            arr = nullptr;
        }
        if (arr) {
            jsize n = env->GetArrayLength(arr);
            for (jsize i = 0; i < n; ++i) {
                jstring s = static_cast<jstring>(env->GetObjectArrayElement(arr, i));
                if (!s) continue;
                const char* utf = env->GetStringUTFChars(s, nullptr);
                if (utf) {
                    g_targets.emplace_back(utf);
                    env->ReleaseStringUTFChars(s, utf);
                }
                env->DeleteLocalRef(s);
            }
            env->DeleteLocalRef(arr);
        }
        env->DeleteLocalRef(bridge);
        g_targets_published.store(true, std::memory_order_release);
    }

    if (g_targets.empty()) {
        return false;
    }

    jvmtiEventCallbacks callbacks{};
    callbacks.ClassFileLoadHook = &class_file_load_hook;
    if (g_jvmti->SetEventCallbacks(&callbacks, sizeof(callbacks)) != JVMTI_ERROR_NONE) {
        return false;
    }
    if (g_jvmti->SetEventNotificationMode(JVMTI_ENABLE, JVMTI_EVENT_CLASS_FILE_LOAD_HOOK, nullptr)
            != JVMTI_ERROR_NONE) {
        return false;
    }

    int total_ok = 0;
    int total_failed = 0;
    for (int round = 0; round < 2; ++round) {
        std::vector<jclass> loaded = collect_loaded_targets(env);
        if (loaded.empty()) break;
        int ok = 0;
        int failed = 0;
        for (jclass target : loaded) {
            jvmtiError one = g_jvmti->RetransformClasses(1, &target);
            if (one == JVMTI_ERROR_NONE) {
                ++ok;
            } else {
                ++failed;
                char* sig = nullptr;
                if (g_jvmti->GetClassSignature(target, &sig, nullptr) == JVMTI_ERROR_NONE && sig) {
                    log::error("retransform %s failed: %d", sig, (int)one);
                    g_jvmti->Deallocate(reinterpret_cast<unsigned char*>(sig));
                }
            }
            env->DeleteLocalRef(target);
        }
        total_ok += ok;
        total_failed += failed;
        if (ok == 0) break;
    }

    if (total_ok == 0 && total_failed > 0) {
        return false;
    }
    log::info("retransform: %d ok, %d failed", total_ok, total_failed);
    return true;
}

bool bridge_ready() {
    return g_bridge_ready;
}

bool prepared() {
    return g_prepared;
}

} // namespace openzen::jvmtib
