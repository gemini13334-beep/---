#include <jni.h>
#include <td/telegram/td_json_client.h>

extern "C" JNIEXPORT jint JNICALL Java_app_nexus_messenger_TdNative_createClientId(JNIEnv*, jobject) {
    return td_create_client_id();
}
extern "C" JNIEXPORT void JNICALL Java_app_nexus_messenger_TdNative_send(JNIEnv* env, jobject, jint id, jstring request) {
    if (!request) return;
    const char* value = env->GetStringUTFChars(request, nullptr);
    if (!value) return;
    td_send(id, value);
    env->ReleaseStringUTFChars(request, value);
}
extern "C" JNIEXPORT jstring JNICALL Java_app_nexus_messenger_TdNative_receive(JNIEnv* env, jobject, jdouble timeout) {
    const char* value = td_receive(timeout);
    return value ? env->NewStringUTF(value) : nullptr;
}
extern "C" JNIEXPORT jstring JNICALL Java_app_nexus_messenger_TdNative_execute(JNIEnv* env, jobject, jstring request) {
    if (!request) return nullptr;
    const char* input = env->GetStringUTFChars(request, nullptr);
    if (!input) return nullptr;
    const char* result = td_execute(input);
    jstring output = result ? env->NewStringUTF(result) : nullptr;
    env->ReleaseStringUTFChars(request, input);
    return output;
}
