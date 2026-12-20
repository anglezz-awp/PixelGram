package org.pixelgram;

import android.content.SharedPreferences;
import org.telegram.messenger.ApplicationLoader;

/** Local drafts for an in-progress edit. Telegram's regular draft only stores new messages. */
public final class PixelGramEditDrafts {
    public static final class Draft {
        public final int messageId;
        public final String text;
        public final boolean caption;

        private Draft(int messageId, String text, boolean caption) {
            this.messageId = messageId;
            this.text = text;
            this.caption = caption;
        }
    }

    private PixelGramEditDrafts() {}

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("pixelgram_edit_drafts", 0);
    }

    private static String key(int account, long dialogId, long threadId) {
        return "draft_" + account + "_" + dialogId + "_" + threadId;
    }

    public static void save(int account, long dialogId, long threadId, int messageId, CharSequence text, boolean caption) {
        if (messageId == 0 || ApplicationLoader.applicationContext == null) return;
        prefs().edit()
                .putInt(key(account, dialogId, threadId) + "_id", messageId)
                .putString(key(account, dialogId, threadId) + "_text", text == null ? "" : text.toString())
                .putBoolean(key(account, dialogId, threadId) + "_caption", caption)
                .apply();
    }

    public static Draft load(int account, long dialogId, long threadId) {
        if (ApplicationLoader.applicationContext == null) return null;
        SharedPreferences p = prefs();
        String key = key(account, dialogId, threadId);
        int messageId = p.getInt(key + "_id", 0);
        if (messageId == 0) return null;
        return new Draft(messageId, p.getString(key + "_text", ""), p.getBoolean(key + "_caption", false));
    }

    public static void clearAccount(int account) {
        if (ApplicationLoader.applicationContext == null) return;
        SharedPreferences store = prefs();
        SharedPreferences.Editor editor = store.edit();
        String prefix = "draft_" + account + "_";
        for (String name : store.getAll().keySet()) {
            if (name.startsWith(prefix)) editor.remove(name);
        }
        editor.apply();
    }

    public static void clear(int account, long dialogId, long threadId) {
        if (ApplicationLoader.applicationContext == null) return;
        String key = key(account, dialogId, threadId);
        prefs().edit().remove(key + "_id").remove(key + "_text").remove(key + "_caption").apply();
    }
}
