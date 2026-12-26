package org.pixelgram.security;

import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.text.TextUtils;
import android.util.Base64;

import org.telegram.messenger.FileLog;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Encrypts sensitive local Spy-mode text snapshots and edit revisions using
 * a hardware/keystore-backed AES-256-GCM key stored in AndroidKeyStore.
 *
 * Ciphertext format: "enc:v1:" + Base64.NO_WRAP(iv[12] || ciphertext_with_tag).
 * Legacy plaintext values (without the prefix) are returned as-is on decrypt
 * for seamless backwards compatibility with existing databases.
 */
public final class PixelGramCrypto {

    private static final String KEY_ALIAS = "pixelgram_ghost_text_v1";
    private static final String ANDROID_KEYSTORE = "AndroidKeyStore";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final String PREFIX_V1 = "enc:v1:";
    private static final int GCM_IV_LENGTH = 12;
    private static final int GCM_TAG_BITS = 128;

    private static final Object LOCK = new Object();
    private static volatile SecretKey cachedKey;

    private PixelGramCrypto() {
    }

    private static SecretKey getOrCreateKey() {
        SecretKey key = cachedKey;
        if (key != null) {
            return key;
        }
        synchronized (LOCK) {
            if (cachedKey != null) {
                return cachedKey;
            }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
                return null;
            }
            try {
                KeyStore keyStore = KeyStore.getInstance(ANDROID_KEYSTORE);
                keyStore.load(null);
                if (keyStore.containsAlias(KEY_ALIAS)) {
                    KeyStore.Entry entry = keyStore.getEntry(KEY_ALIAS, null);
                    if (entry instanceof KeyStore.SecretKeyEntry) {
                        cachedKey = ((KeyStore.SecretKeyEntry) entry).getSecretKey();
                        return cachedKey;
                    }
                    FileLog.e("PixelGramCrypto: existing alias is not a SecretKeyEntry, refusing to overwrite");
                    return null;
                }
                KeyGenerator keyGenerator = KeyGenerator.getInstance(
                        KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE);
                KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(
                        KEY_ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .setRandomizedEncryptionRequired(true)
                        .build();
                keyGenerator.init(spec);
                cachedKey = keyGenerator.generateKey();
                return cachedKey;
            } catch (Throwable e) {
                FileLog.e("PixelGramCrypto: failed to init keystore key", e);
                return null;
            }
        }
    }

    public static String encrypt(String plaintext) {
        if (TextUtils.isEmpty(plaintext)) {
            return plaintext;
        }
        for (int attempt = 0; attempt < 2; attempt++) {
            SecretKey key = getOrCreateKey();
            if (key == null) {
                return null;
            }
            try {
                Cipher cipher = Cipher.getInstance(TRANSFORMATION);
                cipher.init(Cipher.ENCRYPT_MODE, key);
                byte[] iv = cipher.getIV();
                if (iv == null || iv.length != GCM_IV_LENGTH) {
                    return null;
                }
                byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
                byte[] combined = new byte[iv.length + ciphertext.length];
                System.arraycopy(iv, 0, combined, 0, iv.length);
                System.arraycopy(ciphertext, 0, combined, iv.length, ciphertext.length);
                return PREFIX_V1 + Base64.encodeToString(combined, Base64.NO_WRAP);
            } catch (Throwable e) {
                FileLog.e("PixelGramCrypto: encrypt failed (attempt " + attempt + ")", e);
                synchronized (LOCK) {
                    cachedKey = null;
                }
            }
        }
        return null;
    }

    public static String decrypt(String stored) {
        String out = decryptOrNull(stored);
        return out != null ? out : "[Ошибка расшифровки]";
    }

    public static String decryptOrNull(String stored) {
        if (TextUtils.isEmpty(stored) || !stored.startsWith(PREFIX_V1)) {
            return stored;
        }
        String b64 = stored.substring(PREFIX_V1.length());
        byte[] combined;
        try {
            combined = Base64.decode(b64, Base64.NO_WRAP);
        } catch (Throwable e) {
            FileLog.e("PixelGramCrypto: base64 decode failed", e);
            return null;
        }
        if (combined.length < GCM_IV_LENGTH + 16) {
            return null;
        }
        for (int attempt = 0; attempt < 2; attempt++) {
            SecretKey key = getOrCreateKey();
            if (key == null) {
                return null;
            }
            try {
                GCMParameterSpec spec = new GCMParameterSpec(GCM_TAG_BITS, combined, 0, GCM_IV_LENGTH);
                Cipher cipher = Cipher.getInstance(TRANSFORMATION);
                cipher.init(Cipher.DECRYPT_MODE, key, spec);
                byte[] plainBytes = cipher.doFinal(combined, GCM_IV_LENGTH, combined.length - GCM_IV_LENGTH);
                return new String(plainBytes, StandardCharsets.UTF_8);
            } catch (Throwable e) {
                FileLog.e("PixelGramCrypto: decrypt failed (attempt " + attempt + ")", e);
                synchronized (LOCK) {
                    cachedKey = null;
                }
            }
        }
        return null;
    }
}
