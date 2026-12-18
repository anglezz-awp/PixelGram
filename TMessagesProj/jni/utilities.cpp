#include <jni.h>
#include <sys/stat.h>
#include <climits>
#include <unistd.h>
#include <string>
#include <cstring>


thread_local static char buf[PATH_MAX + 1];

extern "C" JNIEXPORT jstring Java_org_telegram_messenger_Utilities_readlink(JNIEnv *env, jclass clazz, jstring path) {
    const char *fileName = env->GetStringUTFChars(path, NULL);
    ssize_t result = readlink(fileName, buf, PATH_MAX);
    jstring value = 0;
    if (result != -1) {
        buf[result] = '\0';
        value = env->NewStringUTF(buf);
    }
    env->ReleaseStringUTFChars(path, fileName);
    return value;
}

extern "C" JNIEXPORT jstring Java_org_telegram_messenger_Utilities_readlinkFd(JNIEnv *env, jclass clazz, int fd) {
    std::string path = "/proc/self/fd/";
    path += fd;
    ssize_t result = readlink(path.c_str(), buf, PATH_MAX);
    jstring value = 0;
    if (result != -1) {
        buf[result] = '\0';
        value = env->NewStringUTF(buf);
    }
    return value;
}

extern "C" JNIEXPORT jboolean Java_org_pixelgram_security_AppIntegrityGuard_nativeVerifyAppIntegrity(JNIEnv *env, jclass clazz, jobject context) {
    if (context == nullptr) return JNI_FALSE;

    jclass ctxClass = env->GetObjectClass(context);
    jmethodID getPkgId = env->GetMethodID(ctxClass, "getPackageName", "()Ljava/lang/String;");
    jstring pkgStr = (jstring) env->CallObjectMethod(context, getPkgId);
    if (env->ExceptionCheck() || pkgStr == nullptr) {
        env->ExceptionClear();
        return JNI_FALSE;
    }
    const char *pkgChars = env->GetStringUTFChars(pkgStr, nullptr);
    bool pkgOk = pkgChars != nullptr && (strcmp(pkgChars, "org.pixelgram.messenger") == 0 || strcmp(pkgChars, "org.pixelgram.messenger.beta") == 0);
    if (pkgChars != nullptr) env->ReleaseStringUTFChars(pkgStr, pkgChars);
    if (!pkgOk) return JNI_FALSE;

    jmethodID getPmId = env->GetMethodID(ctxClass, "getPackageManager", "()Landroid/content/pm/PackageManager;");
    jobject pm = env->CallObjectMethod(context, getPmId);
    if (env->ExceptionCheck() || pm == nullptr) {
        env->ExceptionClear();
        return JNI_FALSE;
    }

    jclass pmClass = env->GetObjectClass(pm);
    jmethodID getPiId = env->GetMethodID(pmClass, "getPackageInfo", "(Ljava/lang/String;I)Landroid/content/pm/PackageInfo;");
    // 0x08000000 = GET_SIGNING_CERTIFICATES, 0x00000040 = GET_SIGNATURES
    jobject pi = env->CallObjectMethod(pm, getPiId, pkgStr, (jint) (0x08000000 | 0x00000040));
    if (env->ExceptionCheck() || pi == nullptr) {
        env->ExceptionClear();
        return JNI_FALSE;
    }

    jclass piClass = env->GetObjectClass(pi);
    jobjectArray sigs = nullptr;
    jfieldID signingInfoField = env->GetFieldID(piClass, "signingInfo", "Landroid/content/pm/SigningInfo;");
    if (!env->ExceptionCheck() && signingInfoField != nullptr) {
        jobject signingInfo = env->GetObjectField(pi, signingInfoField);
        if (signingInfo != nullptr) {
            jclass siClass = env->GetObjectClass(signingInfo);
            jmethodID getApkSigners = env->GetMethodID(siClass, "getApkContentsSigners", "()[Landroid/content/pm/Signature;");
            sigs = (jobjectArray) env->CallObjectMethod(signingInfo, getApkSigners);
            if (env->ExceptionCheck()) {
                env->ExceptionClear();
                sigs = nullptr;
            }
        }
    } else {
        env->ExceptionClear();
    }

    if (sigs == nullptr) {
        jfieldID sigsField = env->GetFieldID(piClass, "signatures", "[Landroid/content/pm/Signature;");
        if (!env->ExceptionCheck() && sigsField != nullptr) {
            sigs = (jobjectArray) env->GetObjectField(pi, sigsField);
        } else {
            env->ExceptionClear();
        }
    }

    if (sigs == nullptr || env->GetArrayLength(sigs) <= 0) {
        return JNI_FALSE;
    }

    jclass mdClass = env->FindClass("java/security/MessageDigest");
    jmethodID getInstanceId = env->GetStaticMethodID(mdClass, "getInstance", "(Ljava/lang/String;)Ljava/security/MessageDigest;");
    jstring sha256Str = env->NewStringUTF("SHA-256");
    jobject md = env->CallStaticObjectMethod(mdClass, getInstanceId, sha256Str);
    jmethodID digestId = env->GetMethodID(mdClass, "digest", "([B)[B");

    jclass sigClass = env->FindClass("android/content/pm/Signature");
    jmethodID toByteArrayId = env->GetMethodID(sigClass, "toByteArray", "()[B");

    const char expected[65] = {
        'f','9','4','6','3','e','0','6','d','2','b','6','f','2','2','5',
        '6','f','b','b','3','5','6','9','2','f','c','a','4','f','a','0',
        'a','f','7','2','5','8','b','d','5','2','1','6','6','1','a','c',
        'f','1','b','7','f','4','9','8','5','5','4','8','8','3','e','1','\0'
    };

    jsize len = env->GetArrayLength(sigs);
    for (jsize i = 0; i < len; i++) {
        jobject sig = env->GetObjectArrayElement(sigs, i);
        if (sig == nullptr) continue;
        jbyteArray raw = (jbyteArray) env->CallObjectMethod(sig, toByteArrayId);
        jbyteArray hash = (jbyteArray) env->CallObjectMethod(md, digestId, raw);
        if (env->ExceptionCheck() || hash == nullptr) {
            env->ExceptionClear();
            continue;
        }
        jsize hlen = env->GetArrayLength(hash);
        if (hlen == 32) {
            jbyte *bytes = env->GetByteArrayElements(hash, nullptr);
            char hex[65];
            static const char digits[] = "0123456789abcdef";
            for (int j = 0; j < 32; j++) {
                unsigned char b = (unsigned char) bytes[j];
                hex[j * 2] = digits[(b >> 4) & 0xF];
                hex[j * 2 + 1] = digits[b & 0xF];
            }
            hex[64] = '\0';
            env->ReleaseByteArrayElements(hash, bytes, JNI_ABORT);
            if (strcmp(hex, expected) == 0) {
                return JNI_TRUE;
            }
        }
    }
    return JNI_FALSE;
}
