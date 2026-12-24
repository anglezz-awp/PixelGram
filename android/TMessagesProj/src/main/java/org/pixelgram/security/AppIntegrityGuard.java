package org.pixelgram.security;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.os.Process;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BuildVars;

import java.security.MessageDigest;
import java.util.Arrays;

/**
 * Runtime APK signature, package name, and debuggability integrity guard (Java + native JNI).
 * Blocks repackaged, re-signed, or debuggable-patched release APKs from launching.
 */
public final class AppIntegrityGuard {

    // XOR-masked SHA-256 digest of the official PixelGram release certificate
    private static final byte[] MASKED_HASH = {
            (byte) 0xa3, (byte) 0x39, (byte) 0x9a, (byte) 0xcf, (byte) 0x3c, (byte) 0xa5, (byte) 0xca, (byte) 0x78,
            (byte) 0xed, (byte) 0x1c, (byte) 0xf9, (byte) 0x98, (byte) 0x39, (byte) 0xf1, (byte) 0x2f, (byte) 0x25,
            (byte) 0x05, (byte) 0xbd, (byte) 0xac, (byte) 0xa4, (byte) 0x6c, (byte) 0x75, (byte) 0xe9, (byte) 0x01,
            (byte) 0x23, (byte) 0x40, (byte) 0xe8, (byte) 0xd9, (byte) 0x33, (byte) 0xc3, (byte) 0x33, (byte) 0x34
    };

    private AppIntegrityGuard() {
    }

    private static native boolean nativeVerifyAppIntegrity(Context context);

    public static void verifyOrBlock(Context context) {
        if (context == null || BuildVars.DEBUG_VERSION) {
            return;
        }
        boolean notDebuggable = (context.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0;
        boolean javaOk = notDebuggable && verifyJava(context);
        boolean nativeOk = false;
        try {
            nativeOk = nativeVerifyAppIntegrity(context);
        } catch (Throwable ignored) {
        }
        if (!javaOk || !nativeOk) {
            try {
                Toast.makeText(context,
                        "PixelGram: APK integrity mismatch (tampered build blocked)",
                        Toast.LENGTH_LONG).show();
            } catch (Throwable ignored) {
            }
            if (org.telegram.messenger.ApplicationLoader.applicationHandler == null) {
                Process.killProcess(Process.myPid());
                System.exit(1);
                return;
            }
            AndroidUtilities.runOnUIThread(() -> {
                Process.killProcess(Process.myPid());
                System.exit(1);
            }, 900L);
        }
    }

    private static boolean verifyJava(Context context) {
        byte[] expected = new byte[32];
        try {
            String pkg = context.getPackageName();
            if (!"org.pixelgram.messenger".equals(pkg)
                    && !"org.pixelgram.messenger.beta".equals(pkg)
                    && !"org.pixelgram.messenger.web".equals(pkg)) {
                return false;
            }
            PackageManager pm = context.getPackageManager();
            Signature[] sigs;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageInfo pi = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES);
                if (pi.signingInfo == null || pi.signingInfo.hasMultipleSigners()) return false;
                sigs = pi.signingInfo.getSigningCertificateHistory();
            } else {
                PackageInfo pi = pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES);
                sigs = pi.signatures;
            }
            if (sigs == null || sigs.length != 1) {
                return false;
            }
            for (int i = 0; i < 32; i++) {
                expected[i] = (byte) (MASKED_HASH[i] ^ ((i * 37 + 0x5A) & 0xFF));
            }
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (Signature s : sigs) {
                byte[] digest = md.digest(s.toByteArray());
                if (digest != null && digest.length == 32) {
                    int diff = 0;
                    for (int i = 0; i < 32; i++) {
                        diff |= (digest[i] ^ expected[i]);
                    }
                    if (diff == 0) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {
        } finally {
            Arrays.fill(expected, (byte) 0);
        }
        return false;
    }
}
