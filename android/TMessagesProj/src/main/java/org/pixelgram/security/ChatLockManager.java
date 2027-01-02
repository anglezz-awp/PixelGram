package org.pixelgram.security;

import android.app.Activity;
import android.os.SystemClock;
import android.text.TextUtils;
import android.widget.Toast;

import org.pixelgram.PixelGramConfig;
import org.pixelgram.ui.PixelGramChatLockActivity;
import org.pixelgram.ui.PixelGramI18n;
import org.telegram.messenger.NotificationCenter;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Map;

/**
 * Per-chat passcode lock backed by a salted SHA-256 hash stored locally in PixelGramConfig prefs.
 * Opening lock settings always requires passcode/biometrics when a passcode is already configured.
 */
public final class ChatLockManager {

    public static final long AUTO_LOCK_OFF = -1L;
    public static final long AUTO_LOCK_IMMEDIATE = 0L;

    public static final long[] AUTO_LOCK_VALUES = {
            AUTO_LOCK_OFF,
            AUTO_LOCK_IMMEDIATE,
            60_000L,
            300_000L,
            900_000L,
            3_600_000L
    };

    private static final Map<Long, Long> unlockedAtMs = new HashMap<>();
    private static final SecureRandom RANDOM = new SecureRandom();

    private ChatLockManager() {
    }

    public static synchronized boolean hasPin() {
        return !TextUtils.isEmpty(PixelGramConfig.chatLockPinHash)
                && !TextUtils.isEmpty(PixelGramConfig.chatLockPinSalt);
    }

    public static synchronized boolean isLocked(long dialogId) {
        return dialogId != 0 && hasPin() && PixelGramConfig.lockedChatIds.contains(dialogId);
    }

    public static synchronized boolean isUnlocked(long dialogId) {
        Long ts = unlockedAtMs.get(dialogId);
        if (ts == null) return false;
        long timeout = PixelGramConfig.chatLockAutoLockMs;
        if (timeout > 0 && (SystemClock.elapsedRealtime() - ts) >= timeout) {
            unlockedAtMs.remove(dialogId);
            return false;
        }
        return true;
    }

    public static synchronized boolean needsUnlock(long dialogId) {
        return isLocked(dialogId) && !isUnlocked(dialogId);
    }

    public static synchronized void markUnlocked(long dialogId) {
        unlockedAtMs.put(dialogId, SystemClock.elapsedRealtime());
    }

    public static synchronized void onChatExit(long dialogId) {
        if (dialogId == 0 || !isLocked(dialogId)) return;
        long timeout = PixelGramConfig.chatLockAutoLockMs;
        if (timeout == AUTO_LOCK_IMMEDIATE) {
            unlockedAtMs.remove(dialogId);
        } else if (unlockedAtMs.containsKey(dialogId)) {
            unlockedAtMs.put(dialogId, SystemClock.elapsedRealtime());
        }
    }

    public static synchronized void onAppBackground() {
        if (PixelGramConfig.chatLockOnBackground) {
            unlockedAtMs.clear();
        }
    }

    public static synchronized void clearSessionUnlocks() {
        unlockedAtMs.clear();
    }

    public static synchronized int unlockedCount() {
        return unlockedAtMs.size();
    }

    public static synchronized int lockedCount() {
        return hasPin() ? PixelGramConfig.lockedChatIds.size() : 0;
    }

    public static synchronized boolean toggleChatLockDirect(int currentAccount, long dialogId) {
        boolean nowLocked;
        if (PixelGramConfig.lockedChatIds.contains(dialogId)) {
            PixelGramConfig.lockedChatIds.remove(dialogId);
            unlockedAtMs.remove(dialogId);
            nowLocked = false;
        } else {
            PixelGramConfig.lockedChatIds.add(dialogId);
            unlockedAtMs.put(dialogId, SystemClock.elapsedRealtime());
            nowLocked = true;
        }
        PixelGramConfig.saveChatLockPrefs();
        NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.dialogsNeedReload);
        return nowLocked;
    }

    public static synchronized void disableAll(int currentAccount) {
        PixelGramConfig.lockedChatIds.clear();
        PixelGramConfig.chatLockPinHash = "";
        PixelGramConfig.chatLockPinSalt = "";
        PixelGramConfig.chatLockPinLength = 0;
        PixelGramConfig.chatLockType = 0;
        unlockedAtMs.clear();
        PixelGramConfig.saveChatLockPrefs();
        NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.dialogsNeedReload);
    }

    public static String autoLockLabel(long ms) {
        if (ms == AUTO_LOCK_OFF) return PixelGramI18n.t("pg_off");
        if (ms == AUTO_LOCK_IMMEDIATE) return PixelGramI18n.t("autolock_immediate_short");
        if (ms == 60_000L) return PixelGramI18n.t("autolock_1m_short");
        if (ms == 300_000L) return PixelGramI18n.t("autolock_5m_short");
        if (ms == 900_000L) return PixelGramI18n.t("autolock_15m_short");
        return PixelGramI18n.t("autolock_1h_short");
    }

    private static String toHex(byte[] bytes) {
        char[] hex = new char[bytes.length * 2];
        final char[] digits = "0123456789abcdef".toCharArray();
        for (int i = 0; i < bytes.length; i++) {
            int v = bytes[i] & 0xFF;
            hex[i * 2] = digits[v >>> 4];
            hex[i * 2 + 1] = digits[v & 0x0F];
        }
        return new String(hex);
    }

    private static String hashSecret(String salt, String secret) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest((salt + ":" + secret).getBytes(StandardCharsets.UTF_8));
            return toHex(digest);
        } catch (Exception e) {
            return "";
        }
    }

    private static void setSecretInternal(int lockType, String secret) {
        byte[] saltBytes = new byte[16];
        RANDOM.nextBytes(saltBytes);
        String salt = toHex(saltBytes);
        String hash = hashSecret(salt, secret);
        synchronized (ChatLockManager.class) {
            PixelGramConfig.chatLockPinSalt = salt;
            PixelGramConfig.chatLockPinHash = hash;
            PixelGramConfig.chatLockType = lockType;
            PixelGramConfig.chatLockPinLength = lockType == ChatLockPasscodeDialog.TYPE_PASSWORD ? 0 : secret.length();
            PixelGramConfig.saveChatLockPrefs();
        }
    }

    private static boolean checkSecretInternal(String secret) {
        if (!hasPin() || secret == null) return false;
        String expected = PixelGramConfig.chatLockPinHash;
        String actual = hashSecret(PixelGramConfig.chatLockPinSalt, secret);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8)
        );
    }

    public static void showSetPinDialog(Activity act, Runnable onSuccess) {
        if (act == null || act.isFinishing()) return;
        String[] types = {
                PixelGramI18n.t("type_pin4"),
                PixelGramI18n.t("type_pin6"),
                PixelGramI18n.t("type_password")
        };
        new AlertDialog.Builder(act)
                .setTitle(PixelGramI18n.t("choose_lock_type"))
                .setItems(types, (d, which) -> {
                    int lockType = which == 1
                            ? ChatLockPasscodeDialog.TYPE_PIN6
                            : (which == 2 ? ChatLockPasscodeDialog.TYPE_PASSWORD : ChatLockPasscodeDialog.TYPE_PIN4);
                    ChatLockPasscodeDialog.showCreate(act, lockType, new ChatLockPasscodeDialog.PinCallback() {
                        @Override
                        public boolean verify(String secret) {
                            return secret != null && secret.length() >= 4;
                        }

                        @Override
                        public void onSuccess(String secret, boolean viaBiometric) {
                            setSecretInternal(lockType, secret);
                            if (onSuccess != null) onSuccess.run();
                        }

                        @Override
                        public void onCancel() {
                        }
                    });
                })
                .setNegativeButton(PixelGramI18n.t("cancel"), null)
                .show();
    }

    public static void showUnlockDialog(Activity act, String title, Runnable onUnlocked, Runnable onCancel) {
        if (act == null || act.isFinishing()) return;
        ChatLockPasscodeDialog.showUnlock(act, title,
                PixelGramConfig.chatLockType,
                PixelGramConfig.chatLockPinLength,
                new ChatLockPasscodeDialog.PinCallback() {
                    @Override
                    public boolean verify(String secret) {
                        return checkSecretInternal(secret);
                    }

                    @Override
                    public void onSuccess(String secret, boolean viaBiometric) {
                        if (!viaBiometric && PixelGramConfig.chatLockType != ChatLockPasscodeDialog.TYPE_PASSWORD
                                && PixelGramConfig.chatLockPinLength <= 0 && secret != null && secret.length() >= 4) {
                            synchronized (ChatLockManager.class) {
                                PixelGramConfig.chatLockPinLength = secret.length();
                                PixelGramConfig.saveChatLockPrefs();
                            }
                        }
                        if (onUnlocked != null) onUnlocked.run();
                    }

                    @Override
                    public void onCancel() {
                        if (onCancel != null) onCancel.run();
                    }
                });
    }

    public static void verifyAndRun(Activity act, long dialogId, String title, Runnable onAllowed) {
        if (!needsUnlock(dialogId)) {
            if (isLocked(dialogId)) markUnlocked(dialogId);
            if (onAllowed != null) onAllowed.run();
            return;
        }
        showUnlockDialog(act, title, () -> {
            markUnlocked(dialogId);
            if (onAllowed != null) onAllowed.run();
        }, null);
    }

    /**
     * Opens the smooth Material 3 PixelGramChatLockActivity.
     * Requires passcode/biometrics before entering if a passcode is already configured.
     * If no passcode exists yet, runs creation flow and then opens settings immediately.
     */
    public static void openSettingsWithAuth(BaseFragment host, int currentAccount, long dialogId) {
        if (host == null) return;
        Activity act = host.getParentActivity();
        if (act == null || act.isFinishing()) return;
        if (!hasPin()) {
            showSetPinDialog(act, () -> {
                if (dialogId != 0) {
                    toggleChatLockDirect(currentAccount, dialogId);
                    Toast.makeText(act, PixelGramI18n.t("chat_locked_toast"), Toast.LENGTH_SHORT).show();
                }
                host.presentFragment(new PixelGramChatLockActivity(dialogId));
            });
            return;
        }
        showUnlockDialog(act, PixelGramI18n.t("lock_settings_action"),
                () -> host.presentFragment(new PixelGramChatLockActivity(dialogId)),
                null);
    }
}
