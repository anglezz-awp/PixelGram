#include <jni.h>
#include <sys/stat.h>
#include <climits>
#include <unistd.h>
#include <string>
#include <cstring>


thread_local static char buf[PATH_MAX + 1];

extern "C" JNIEXPORT jstring Java_org_telegram_messenger_Utilities_readlink(JNIEnv *env, jclass clazz, jstring path) {
    if (path == nullptr) return nullptr;
    const char *fileName = env->GetStringUTFChars(path, NULL);
    if (fileName == nullptr) return nullptr;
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
    path += std::to_string(fd);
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
    bool pkgOk = pkgChars != nullptr && (
            strcmp(pkgChars, "org.pixelgram.messenger") == 0
            || strcmp(pkgChars, "org.pixelgram.messenger.beta") == 0
            || strcmp(pkgChars, "org.pixelgram.messenger.web") == 0);
    if (pkgChars != nullptr) env->ReleaseStringUTFChars(pkgStr, pkgChars);
    if (!pkgOk) return JNI_FALSE;

    jmethodID getAppInfoId = env->GetMethodID(ctxClass, "getApplicationInfo", "()Landroid/content/pm/ApplicationInfo;");
    if (env->ExceptionCheck() || getAppInfoId == nullptr) {
        env->ExceptionClear();
        return JNI_FALSE;
    }
    jobject appInfo = env->CallObjectMethod(context, getAppInfoId);
    if (env->ExceptionCheck() || appInfo == nullptr) {
        env->ExceptionClear();
        return JNI_FALSE;
    }
    jclass aiClass = env->GetObjectClass(appInfo);
    jfieldID flagsId = env->GetFieldID(aiClass, "flags", "I");
    if (env->ExceptionCheck() || flagsId == nullptr) {
        env->ExceptionClear();
        return JNI_FALSE;
    }
    jint flags = env->GetIntField(appInfo, flagsId);
    // ApplicationInfo.FLAG_DEBUGGABLE == 2
    if ((flags & 2) != 0) {
        return JNI_FALSE;
    }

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
            jmethodID hasMultiId = env->GetMethodID(siClass, "hasMultipleSigners", "()Z");
            if (env->ExceptionCheck() || hasMultiId == nullptr) {
                env->ExceptionClear();
                return JNI_FALSE;
            }
            jboolean hasMulti = env->CallBooleanMethod(signingInfo, hasMultiId);
            if (env->ExceptionCheck() || hasMulti) {
                env->ExceptionClear();
                return JNI_FALSE;
            }
            jmethodID getSignersId = env->GetMethodID(siClass, "getSigningCertificateHistory", "()[Landroid/content/pm/Signature;");
            if (!env->ExceptionCheck() && getSignersId != nullptr) {
                sigs = (jobjectArray) env->CallObjectMethod(signingInfo, getSignersId);
                if (env->ExceptionCheck()) {
                    env->ExceptionClear();
                    sigs = nullptr;
                }
            } else {
                env->ExceptionClear();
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

    if (sigs == nullptr || env->GetArrayLength(sigs) != 1) {
        return JNI_FALSE;
    }

    jclass mdClass = env->FindClass("java/security/MessageDigest");
    if (env->ExceptionCheck() || mdClass == nullptr) {
        env->ExceptionClear();
        return JNI_FALSE;
    }
    jmethodID getInstanceId = env->GetStaticMethodID(mdClass, "getInstance", "(Ljava/lang/String;)Ljava/security/MessageDigest;");
    jstring sha256Str = env->NewStringUTF("SHA-256");
    if (env->ExceptionCheck() || getInstanceId == nullptr || sha256Str == nullptr) {
        env->ExceptionClear();
        return JNI_FALSE;
    }
    jobject md = env->CallStaticObjectMethod(mdClass, getInstanceId, sha256Str);
    jmethodID digestId = env->GetMethodID(mdClass, "digest", "([B)[B");
    if (env->ExceptionCheck() || md == nullptr || digestId == nullptr) {
        env->ExceptionClear();
        return JNI_FALSE;
    }

    jclass sigClass = env->FindClass("android/content/pm/Signature");
    if (env->ExceptionCheck() || sigClass == nullptr) {
        env->ExceptionClear();
        return JNI_FALSE;
    }
    jmethodID toByteArrayId = env->GetMethodID(sigClass, "toByteArray", "()[B");
    if (env->ExceptionCheck() || toByteArrayId == nullptr) {
        env->ExceptionClear();
        return JNI_FALSE;
    }

    static const unsigned char maskedExpected[32] = {
        0xa3, 0x39, 0x9a, 0xcf, 0x3c, 0xa5, 0xca, 0x78,
        0xed, 0x1c, 0xf9, 0x98, 0x39, 0xf1, 0x2f, 0x25,
        0x05, 0xbd, 0xac, 0xa4, 0x6c, 0x75, 0xe9, 0x01,
        0x23, 0x40, 0xe8, 0xd9, 0x33, 0xc3, 0x33, 0x34
    };
    unsigned char expectedRaw[32];
    for (int k = 0; k < 32; k++) {
        expectedRaw[k] = (unsigned char) (maskedExpected[k] ^ ((k * 37 + 0x5A) & 0xFF));
    }

    jboolean matched = JNI_FALSE;
    jsize len = env->GetArrayLength(sigs);
    for (jsize i = 0; i < len; i++) {
        jobject sig = env->GetObjectArrayElement(sigs, i);
        if (sig == nullptr) continue;
        jbyteArray raw = (jbyteArray) env->CallObjectMethod(sig, toByteArrayId);
        if (env->ExceptionCheck() || raw == nullptr) {
            env->ExceptionClear();
            continue;
        }
        jbyteArray hash = (jbyteArray) env->CallObjectMethod(md, digestId, raw);
        if (env->ExceptionCheck() || hash == nullptr) {
            env->ExceptionClear();
            continue;
        }
        jsize hlen = env->GetArrayLength(hash);
        if (hlen == 32) {
            jbyte *bytes = env->GetByteArrayElements(hash, nullptr);
            if (bytes != nullptr) {
                unsigned char diff = 0;
                for (int j = 0; j < 32; j++) {
                    diff |= ((unsigned char) bytes[j]) ^ expectedRaw[j];
                }
                env->ReleaseByteArrayElements(hash, bytes, JNI_ABORT);
                if (diff == 0) {
                    matched = JNI_TRUE;
                    break;
                }
            }
        }
    }
    volatile unsigned char *wipe = expectedRaw;
    for (int k = 0; k < 32; k++) wipe[k] = 0;
    return matched;
}
