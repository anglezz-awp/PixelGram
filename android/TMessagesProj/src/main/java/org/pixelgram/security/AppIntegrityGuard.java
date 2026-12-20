package org.pixelgram.security;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.os.Process;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BuildVars;

import java.security.MessageDigest;

/**
 * Runtime APK signature & package name integrity guard (Java + native JNI).
 * Blocks repackaged/re-signed APKs from launching.
 */
public final class AppIntegrityGuard {

    private static final String[] EXPECTED_HASH_PARTS = {
            "f9463e06d2b6f225",
            "6fbb35692fca4fa0",
            "af7258bd521661ac",
            "f1b7f498554883e1"
    };

    private AppIntegrityGuard() {
    }

    private static native boolean nativeVerifyAppIntegrity(Context context);

    public static void verifyOrBlock(Context context) {
        if (context == null || BuildVars.DEBUG_VERSION) {
            return;
        }
        boolean javaOk = verifyJava(context);
        boolean nativeOk = false;
        try {
            nativeOk = nativeVerifyAppIntegrity(context);
        } catch (Throwable ignored) {
        }
        if (!javaOk || !nativeOk) {
            try {
                Toast.makeText(context,
                        "PixelGram: APK signature mismatch (tampered build blocked)",
                        Toast.LENGTH_LONG).show();
            } catch (Throwable ignored) {
            }
            AndroidUtilities.runOnUIThread(() -> {
                Process.killProcess(Process.myPid());
                System.exit(1);
            }, 900L);
        }
    }

    private static boolean verifyJava(Context context) {
        try {
            String pkg = context.getPackageName();
            if (!"org.pixelgram.messenger".equals(pkg) && !"org.pixelgram.messenger.beta".equals(pkg)) {
                return false;
            }
            PackageManager pm = context.getPackageManager();
            Signature[] sigs;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageInfo pi = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES);
                if (pi.signingInfo == null) return false;
                sigs = pi.signingInfo.hasMultipleSigners()
                        ? pi.signingInfo.getApkContentsSigners()
                        : pi.signingInfo.getSigningCertificateHistory();
            } else {
                PackageInfo pi = pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES);
                sigs = pi.signatures;
            }
            if (sigs == null || sigs.length == 0) {
                return false;
            }
            String expected = EXPECTED_HASH_PARTS[0] + EXPECTED_HASH_PARTS[1]
                    + EXPECTED_HASH_PARTS[2] + EXPECTED_HASH_PARTS[3];
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (Signature s : sigs) {
                byte[] digest = md.digest(s.toByteArray());
                StringBuilder hex = new StringBuilder(digest.length * 2);
                for (byte b : digest) {
                    hex.append(String.format("%02x", b & 0xff));
                }
                if (expected.equalsIgnoreCase(hex.toString())) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }
}
