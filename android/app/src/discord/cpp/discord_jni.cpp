#include <jni.h>
#include "discord_social.h"
#include <string>

namespace {
// Calls and callbacks are pumped on the Android main looper.
// The SDK callback temporarily borrows this environment via Scope.
JNIEnv* env = nullptr;
jclass platform = nullptr;
jmethodID callback = nullptr;
struct Scope {
    JNIEnv* previous;
    explicit Scope(JNIEnv* e) : previous(env) { env=e; }
    ~Scope() { env=previous; }
};
void event(int kind, const char* text, const char*) {
    if (!env || !platform || !callback || env->ExceptionCheck()) return;
    // The bridge only emits static ASCII codes and opaque OAuth tokens.
    auto str=env->NewStringUTF(text);
    if (!str) return;
    env->CallStaticVoidMethod(platform,callback,static_cast<jint>(kind),str);
    env->DeleteLocalRef(str);
}
std::string bytes(JNIEnv* e,jbyteArray a) {
    if (!a) return {};
    auto n=e->GetArrayLength(a);
    if (n<=0 || n>8192) return {};
    std::string result(static_cast<size_t>(n),'\0');
    e->GetByteArrayRegion(a,0,n,reinterpret_cast<jbyte*>(result.data()));
    if (e->ExceptionCheck() || result.find('\0')!=std::string::npos) return {};
    return result;
}
void* handle(jlong n) { return reinterpret_cast<void*>(static_cast<intptr_t>(n)); }
}
#define JNI_METHOD(n) Java_com_bookos_player_discord_DiscordSdkPlatform_##n
extern "C" JNIEXPORT jlong JNICALL JNI_METHOD(create)(JNIEnv* e,jclass owner,jlong id) {
    if (platform) return 0;
    platform=static_cast<jclass>(e->NewGlobalRef(owner));
    if (!platform) return 0;
    callback=e->GetStaticMethodID(platform,"eventFromNative","(ILjava/lang/String;)V");
    auto h=callback ? bp_ds_create(static_cast<uint64_t>(id),event) : nullptr;
    if (!h) { e->DeleteGlobalRef(platform); platform=nullptr; callback=nullptr; }
    return static_cast<jlong>(reinterpret_cast<intptr_t>(h));
}
extern "C" JNIEXPORT void JNICALL JNI_METHOD(pump)(JNIEnv* e,jclass,jlong n) {
    Scope s(e); bp_ds_pump(handle(n));
}
extern "C" JNIEXPORT void JNICALL JNI_METHOD(login)(JNIEnv* e,jclass,jlong n) {
    Scope s(e); bp_ds_login(handle(n));
}
extern "C" JNIEXPORT void JNICALL JNI_METHOD(restore)(JNIEnv* e,jclass,jlong n,jbyteArray refresh) {
    Scope s(e); try { const auto token=bytes(e,refresh); bp_ds_restore(handle(n),token.c_str()); } catch (...) { event(5,"sdk_error",""); }
}
extern "C" JNIEXPORT void JNICALL JNI_METHOD(revoke)(JNIEnv* e,jclass,jlong n,jbyteArray refresh) {
    Scope s(e); try { const auto token=bytes(e,refresh); bp_ds_revoke_stored(handle(n),token.c_str()); } catch (...) { event(5,"revoke_unconfirmed",""); }
}
extern "C" JNIEXPORT void JNICALL JNI_METHOD(activity)(JNIEnv* e,jclass,jlong n,jbyteArray title,jbyteArray artist,jbyteArray album,jbyteArray cover,jlong start,jlong end) {
    Scope s(e);
    try {
        // Java strings use modified UTF-8 via JNI. The Kotlin adapter gives
        // UTF-8 byte arrays instead to keep emojis and non-Latin titles intact.
        const auto t=bytes(e,title), a=bytes(e,artist), g=bytes(e,album), c=bytes(e,cover);
        if (!e->ExceptionCheck()) bp_ds_activity(handle(n),t.c_str(),a.c_str(),g.c_str(),c.c_str(),start,end);
    } catch (...) { event(5,"presence_failed",""); }
}
extern "C" JNIEXPORT void JNICALL JNI_METHOD(clear)(JNIEnv* e,jclass,jlong n) {
    Scope s(e); bp_ds_clear(handle(n));
}
extern "C" JNIEXPORT void JNICALL JNI_METHOD(destroy)(JNIEnv* e,jclass,jlong n) {
    bp_ds_destroy(handle(n));
    if (platform) e->DeleteGlobalRef(platform);
    platform=nullptr; callback=nullptr;
}
