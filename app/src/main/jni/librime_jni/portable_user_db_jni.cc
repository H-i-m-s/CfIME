#include <jni.h>
#include <exception>
#include <string>

#include "jni_text.h"
#include "portable_user_db.h"

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_kingzcheung_xime_settings_PortableUserDbBridge_read(
        JNIEnv* env, jobject, jstring root, jstring local, jstring wire, jint limit) {
    if (!root || !local || !wire || limit <= 0) return nullptr;
    try {
        const auto root_path = CandidateUtf8(env, root);
        const auto local_name = CandidateUtf8(env, local);
        const auto wire_name = CandidateUtf8(env, wire);
        if (env->ExceptionCheck()) return nullptr;
        std::string snapshot;
        if (!cyime::portable::Read(root_path, local_name, wire_name,
                                  static_cast<size_t>(limit), &snapshot)) return nullptr;
        const auto size = static_cast<jsize>(snapshot.size());
        jbyteArray bytes = env->NewByteArray(size);
        if (!bytes) return nullptr;
        env->SetByteArrayRegion(bytes, 0, size,
                                reinterpret_cast<const jbyte*>(snapshot.data()));
        return env->ExceptionCheck() ? nullptr : bytes;
    } catch (const std::exception&) {
        return nullptr;
    }
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_settings_PortableUserDbBridge_merge(
        JNIEnv* env, jobject, jstring root, jstring local, jstring snapshot) {
    if (!root || !local || !snapshot) return JNI_FALSE;
    try {
        const auto root_path = CandidateUtf8(env, root);
        const auto local_name = CandidateUtf8(env, local);
        const auto text = CandidateUtf8(env, snapshot);
        if (env->ExceptionCheck()) return JNI_FALSE;
        return cyime::portable::Merge(root_path, local_name, text) ? JNI_TRUE : JNI_FALSE;
    } catch (const std::exception&) {
        return JNI_FALSE;
    }
}
