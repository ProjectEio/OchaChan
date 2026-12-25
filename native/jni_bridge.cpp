#include "bridge.hpp"
#include <jni.h>
#include <cstdint>
#include <cstring>
#include <mutex>
#include <string>
#include <unordered_map>

extern "C" int ocha_extract_entry(int fd, int64_t offset, int64_t packed, int64_t unpacked,
                                  int method, uint32_t expectedCrc, const char *dest,
                                  void (*report)(int64_t));

namespace {

JavaVM *g_vm = nullptr;
jmethodID g_onEvent = nullptr;
std::mutex g_mutex;
std::unordered_map<int64_t, jobject> g_callbacks;

struct ScopedUtf {
    JNIEnv *env;
    jstring str;
    const char *chars;
    ScopedUtf(JNIEnv *e, jstring s) : env(e), str(s), chars(s ? e->GetStringUTFChars(s, nullptr) : nullptr) {}
    ~ScopedUtf() {
        if (str && chars) env->ReleaseStringUTFChars(str, chars);
    }
    const char *c_str() const { return chars ? chars : ""; }
};

void sinkTrampoline(int64_t id, int delivery, int flags, unsigned events, uint8_t *data, size_t length) {
    jobject callback = nullptr;
    {
        std::lock_guard<std::mutex> lock(g_mutex);
        auto it = g_callbacks.find(id);
        if (it != g_callbacks.end()) {
            callback = it->second;
            if (delivery == Closed) {
                g_callbacks.erase(it);
            }
        }
    }

    if (!callback || !g_vm || !g_onEvent) {
        if (data) ocha_release(data);
        return;
    }

    JNIEnv *env = nullptr;
    bool attached = false;
    jint status = g_vm->GetEnv(reinterpret_cast<void **>(&env), JNI_VERSION_1_6);
    if (status == JNI_EDETACHED) {
        if (g_vm->AttachCurrentThread(&env, nullptr) != JNI_OK) {
            if (data) ocha_release(data);
            return;
        }
        attached = true;
    } else if (status != JNI_OK) {
        if (data) ocha_release(data);
        return;
    }

    jbyteArray payload = nullptr;
    if (data && length > 0) {
        payload = env->NewByteArray(static_cast<jsize>(length));
        if (payload) {
            env->SetByteArrayRegion(payload, 0, static_cast<jsize>(length),
                                    reinterpret_cast<const jbyte *>(data));
        }
    }
    if (data) {
        ocha_release(data);
    }

    env->CallVoidMethod(callback, g_onEvent, static_cast<jlong>(id), static_cast<jint>(delivery),
                        static_cast<jint>(flags), static_cast<jint>(events), payload);
    if (env->ExceptionCheck()) {
        env->ExceptionDescribe();
        env->ExceptionClear();
    }
    if (payload) {
        env->DeleteLocalRef(payload);
    }
    if (delivery == Closed) {
        env->DeleteGlobalRef(callback);
    }
    if (attached) {
        g_vm->DetachCurrentThread();
    }
}

} // namespace

extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *) {
    g_vm = vm;
    JNIEnv *env = nullptr;
    if (vm->GetEnv(reinterpret_cast<void **>(&env), JNI_VERSION_1_6) != JNI_OK) {
        return JNI_ERR;
    }
    jclass cls = env->FindClass("dev/ocha/NativeBridge$SessionCallback");
    if (!cls) return JNI_ERR;
    g_onEvent = env->GetMethodID(cls, "onEvent", "(JIII[B)V");
    env->DeleteLocalRef(cls);
    return g_onEvent ? JNI_VERSION_1_6 : JNI_ERR;
}

extern "C" JNIEXPORT jbyteArray JNICALL Java_dev_ocha_NativeBridge_nativeCall(
    JNIEnv *env, jclass, jstring op, jstring code, jstring root, jstring active) {
    ScopedUtf opUtf(env, op);
    ScopedUtf codeUtf(env, code);
    ScopedUtf rootUtf(env, root);
    ScopedUtf activeUtf(env, active);

    size_t outLen = 0;
    uint8_t *buf = ocha_call(opUtf.c_str(), codeUtf.c_str(), rootUtf.c_str(), activeUtf.c_str(), &outLen);
    if (!buf) return nullptr;

    jbyteArray result = env->NewByteArray(static_cast<jsize>(outLen));
    if (result && outLen > 0) {
        env->SetByteArrayRegion(result, 0, static_cast<jsize>(outLen),
                                reinterpret_cast<const jbyte *>(buf));
    }
    ocha_release(buf);
    return result;
}

extern "C" JNIEXPORT jlong JNICALL Java_dev_ocha_NativeBridge_nativeStart(
    JNIEnv *env, jclass, jstring code, jstring root, jstring active, jobject callback) {
    if (!callback) return 0;
    ScopedUtf codeUtf(env, code);
    ScopedUtf rootUtf(env, root);
    ScopedUtf activeUtf(env, active);

    jobject globalRef = env->NewGlobalRef(callback);
    if (!globalRef) return 0;

    int64_t id = 0;
    {
        std::lock_guard<std::mutex> lock(g_mutex);
        id = ocha_start(codeUtf.c_str(), rootUtf.c_str(), activeUtf.c_str(), sinkTrampoline);
        if (id > 0) {
            g_callbacks.emplace(id, globalRef);
        }
    }
    if (id <= 0) {
        env->DeleteGlobalRef(globalRef);
        return 0;
    }
    return static_cast<jlong>(id);
}

extern "C" JNIEXPORT jint JNICALL Java_dev_ocha_NativeBridge_nativeSubmit(
    JNIEnv *env, jclass, jlong id, jint type, jint phase, jint device, jint action,
    jint value, jint revision, jstring code, jfloat x, jfloat y, jint request) {
    ScopedUtf codeUtf(env, code);
    return static_cast<jint>(ocha_submit(
        static_cast<int64_t>(id), static_cast<int>(type), static_cast<int>(phase),
        static_cast<int>(device), static_cast<int>(action), static_cast<int>(value),
        static_cast<unsigned>(revision), code ? codeUtf.c_str() : nullptr,
        static_cast<float>(x), static_cast<float>(y), static_cast<int>(request)));
}

extern "C" JNIEXPORT jint JNICALL Java_dev_ocha_NativeBridge_nativeExtractEntry(
    JNIEnv *env, jclass, jint fd, jlong offset, jlong packed, jlong unpacked,
    jint method, jint expectedCrc, jstring dest) {
    ScopedUtf destUtf(env, dest);
    return static_cast<jint>(ocha_extract_entry(
        static_cast<int>(fd), static_cast<int64_t>(offset), static_cast<int64_t>(packed),
        static_cast<int64_t>(unpacked), static_cast<int>(method),
        static_cast<uint32_t>(expectedCrc), destUtf.c_str(), nullptr));
}
