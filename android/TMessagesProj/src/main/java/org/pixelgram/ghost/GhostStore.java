package org.pixelgram.ghost;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.pixelgram.PixelGramConfig;
import org.pixelgram.security.PixelGramCrypto;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.secretmedia.EncryptedFileInputStream;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Persistent SQLite store for PixelGram Spy Mode:
 * - Anti-Delete flags & text snapshots
 * - Message Edit Revisions
 * - Captured TTL / Self-Destructing / View-Once media archive
 * - JSON Backup Export & Import
 */
public final class GhostStore extends SQLiteOpenHelper {

    private static final String DB_NAME = "pixelgram_ghost.db";
    private static final int DB_VERSION = 8;

    private static volatile GhostStore instance;
    private static final Set<String> DELETED_KEYS = ConcurrentHashMap.newKeySet();
    private static final ConcurrentHashMap<String, Integer> REVISION_COUNTS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Long> LAST_SEEN_APPROX = new ConcurrentHashMap<>();
    private static volatile boolean cacheWarmed = false;

    public static final class ActivityLogEntry {
        public final long id;
        public final int account;
        public final String eventType; // "read", "online", "offline"
        public final long peerId;
        public final String peerName;
        public final String detail;
        public final long eventTimeSec;
        public final long recordedAtMs;

        public ActivityLogEntry(long id, int account, String eventType, long peerId, String peerName,
                                String detail, long eventTimeSec, long recordedAtMs) {
            this.id = id;
            this.account = account;
            this.eventType = eventType;
            this.peerId = peerId;
            this.peerName = peerName;
            this.detail = detail;
            this.eventTimeSec = eventTimeSec;
            this.recordedAtMs = recordedAtMs;
        }
    }

    public static final class Revision {
        public final int editDate;
        public final String text;

        public Revision(int editDate, String text) {
            this.editDate = editDate;
            this.text = text;
        }
    }

    public static final class SecretMediaEntry {
        public final long id;
        public final int account;
        public final long dialogId;
        public final int msgId;
        public final String senderName;
        public final String mediaType; // "photo", "video", "gif"
        public final int ttlSeconds;
        public final String savedPath;
        public final long fileSize;
        public final long capturedAt;

        public SecretMediaEntry(long id, int account, long dialogId, int msgId, String senderName,
                                String mediaType, int ttlSeconds, String savedPath, long fileSize, long capturedAt) {
            this.id = id;
            this.account = account;
            this.dialogId = dialogId;
            this.msgId = msgId;
            this.senderName = senderName;
            this.mediaType = mediaType;
            this.ttlSeconds = ttlSeconds;
            this.savedPath = savedPath;
            this.fileSize = fileSize;
            this.capturedAt = capturedAt;
        }
    }

    public static final class DeletedSnapshot {
        public final int account;
        public final long dialogId;
        public final int msgId;
        public final String senderName;
        public final long dateSec;
        public final String text;

        public DeletedSnapshot(int account, long dialogId, int msgId, String senderName, long dateSec, String text) {
            this.account = account;
            this.dialogId = dialogId;
            this.msgId = msgId;
            this.senderName = senderName;
            this.dateSec = dateSec;
            this.text = text;
        }
    }

    private GhostStore(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
    }

    public static GhostStore getInstance() {
        if (instance == null) {
            synchronized (GhostStore.class) {
                if (instance == null) {
                    instance = new GhostStore(ApplicationLoader.applicationContext);
                }
            }
        }
        return instance;
    }

    public static File getSecretMediaDir() {
        File dir = new File(ApplicationLoader.applicationContext.getFilesDir(), "pixelgram_secret_media");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }

    private static volatile boolean autoCleanRanOnce = false;

    public static void warmCacheAsync() {
        if (cacheWarmed) return;
        Utilities.globalQueue.postRunnable(() -> {
            if (cacheWarmed) return;
            try {
                SQLiteDatabase db = getInstance().getReadableDatabase();
                try (Cursor c = db.rawQuery("SELECT account, dialog_id, msg_id FROM deleted_messages ORDER BY deleted_at DESC LIMIT 15000", null)) {
                    while (c.moveToNext()) {
                        DELETED_KEYS.add(makeKey(c.getInt(0), c.getLong(1), c.getInt(2)));
                    }
                }
                try (Cursor c = db.rawQuery("SELECT account, dialog_id, msg_id, COUNT(*) FROM revisions GROUP BY account, dialog_id, msg_id", null)) {
                    while (c.moveToNext()) {
                        REVISION_COUNTS.put(makeKey(c.getInt(0), c.getLong(1), c.getInt(2)), c.getInt(3));
                    }
                }
                try (Cursor c = db.rawQuery("SELECT account, user_id, seen_sec FROM last_seen_approx", null)) {
                    while (c.moveToNext()) {
                        LAST_SEEN_APPROX.put(c.getInt(0) + ":" + c.getLong(1), c.getLong(2));
                    }
                }
                cacheWarmed = true;
                if (!autoCleanRanOnce) {
                    autoCleanRanOnce = true;
                    runAutoCleanAsync();
                }
            } catch (Throwable e) {
                FileLog.e(e);
            }
        });
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS deleted_messages (" +
                "account INTEGER NOT NULL, " +
                "dialog_id INTEGER NOT NULL, " +
                "msg_id INTEGER NOT NULL, " +
                "deleted_at INTEGER NOT NULL, " +
                "PRIMARY KEY(account, dialog_id, msg_id))");
        db.execSQL("CREATE TABLE IF NOT EXISTS revisions (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "account INTEGER NOT NULL, " +
                "dialog_id INTEGER NOT NULL, " +
                "msg_id INTEGER NOT NULL, " +
                "edit_date INTEGER NOT NULL, " +
                "text TEXT NOT NULL, " +
                "is_out INTEGER DEFAULT -1, " +
                "captured_at INTEGER DEFAULT 0)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_revisions_lookup ON revisions(account, dialog_id, msg_id)");
        createV2Tables(db);
        createV3Tables(db);
        createV4Tables(db);
        ensureV5Columns(db);
        createV6Tables(db);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            createV2Tables(db);
        }
        if (oldVersion < 3) {
            createV3Tables(db);
        }
        if (oldVersion < 4) {
            createV4Tables(db);
        }
        if (oldVersion < 5) {
            ensureV5Columns(db);
        }
        if (oldVersion < 6) {
            createV6Tables(db);
        }
        if (oldVersion < 7) {
            try {
                db.execSQL("CREATE INDEX IF NOT EXISTS idx_activity_peer_type_time ON activity_log(account, peer_id, event_type, recorded_at DESC)");
            } catch (Throwable ignored) {}
        }
        if (oldVersion < 8) {
            try {
                db.execSQL("ALTER TABLE revisions ADD COLUMN captured_at INTEGER DEFAULT 0");
            } catch (Throwable ignored) {}
        }
    }

    private void createV6Tables(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS last_seen_approx (" +
                "account INTEGER NOT NULL, " +
                "user_id INTEGER NOT NULL, " +
                "seen_sec INTEGER NOT NULL, " +
                "PRIMARY KEY(account, user_id))");
    }

    private void ensureV5Columns(SQLiteDatabase db) {
        try {
            db.execSQL("ALTER TABLE revisions ADD COLUMN is_out INTEGER DEFAULT -1");
        } catch (Throwable ignored) {
        }
        try {
            db.execSQL("ALTER TABLE deleted_snapshots ADD COLUMN is_out INTEGER DEFAULT -1");
        } catch (Throwable ignored) {
        }
    }

    private void createV4Tables(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS read_outbox_marks (" +
                "account INTEGER NOT NULL, " +
                "dialog_id INTEGER NOT NULL, " +
                "max_id INTEGER NOT NULL, " +
                "read_time INTEGER NOT NULL, " +
                "PRIMARY KEY(account, dialog_id, max_id))");
    }

    private void createV3Tables(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS activity_log (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "account INTEGER NOT NULL, " +
                "event_type TEXT NOT NULL, " +
                "peer_id INTEGER NOT NULL, " +
                "peer_name TEXT NOT NULL, " +
                "detail TEXT NOT NULL, " +
                "event_time INTEGER NOT NULL, " +
                "recorded_at INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_activity_time ON activity_log(recorded_at DESC)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_activity_peer_type_time ON activity_log(account, peer_id, event_type, recorded_at DESC)");
    }

    private void createV2Tables(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS secret_media (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "account INTEGER NOT NULL, " +
                "dialog_id INTEGER NOT NULL, " +
                "msg_id INTEGER NOT NULL, " +
                "sender_name TEXT NOT NULL, " +
                "media_type TEXT NOT NULL, " +
                "ttl_seconds INTEGER NOT NULL, " +
                "saved_path TEXT NOT NULL, " +
                "file_size INTEGER NOT NULL, " +
                "captured_at INTEGER NOT NULL, " +
                "UNIQUE(account, dialog_id, msg_id))");
        db.execSQL("CREATE TABLE IF NOT EXISTS deleted_snapshots (" +
                "account INTEGER NOT NULL, " +
                "dialog_id INTEGER NOT NULL, " +
                "msg_id INTEGER NOT NULL, " +
                "sender_name TEXT NOT NULL, " +
                "date_sec INTEGER NOT NULL, " +
                "text TEXT NOT NULL, " +
                "PRIMARY KEY(account, dialog_id, msg_id))");
    }

    private static String makeKey(int account, long dialogId, int msgId) {
        return account + ":" + dialogId + ":" + msgId;
    }

    public static void markDeleted(int account, long dialogId, List<Integer> msgIds) {
        if (msgIds == null || msgIds.isEmpty()) return;
        long now = System.currentTimeMillis() / 1000L;
        List<Integer> copy = new ArrayList<>(msgIds);
        boolean changed = false;
        for (int id : copy) {
            changed |= DELETED_KEYS.add(makeKey(account, dialogId, id));
        }
        if (changed) {
            org.telegram.messenger.AndroidUtilities.runOnUIThread(() ->
                    org.telegram.messenger.NotificationCenter.getInstance(account).postNotificationName(
                            org.telegram.messenger.NotificationCenter.pixelGramDeletionMarked, dialogId, copy));
        }
        Utilities.globalQueue.postRunnable(() -> {
            SQLiteDatabase db = null;
            try {
                db = getInstance().getWritableDatabase();
                db.beginTransaction();
                for (int id : copy) {
                    ContentValues cv = new ContentValues(4);
                    cv.put("account", account);
                    cv.put("dialog_id", dialogId);
                    cv.put("msg_id", id);
                    cv.put("deleted_at", now);
                    db.insertWithOnConflict("deleted_messages", null, cv, SQLiteDatabase.CONFLICT_IGNORE);
                }
                db.setTransactionSuccessful();
            } catch (Throwable e) {
                FileLog.e(e);
            } finally {
                if (db != null) {
                    try {
                        db.endTransaction();
                    } catch (Throwable ignore) {
                    }
                }
            }
        });
    }

    public static void saveDeletedSnapshotAsync(int account, long dialogId, int msgId, String senderName, long dateSec, String text) {
        saveDeletedSnapshotAsync(account, dialogId, msgId, senderName, dateSec, text, false);
    }

    public static void saveDeletedSnapshotAsync(int account, long dialogId, int msgId, String senderName, long dateSec, String text, boolean isOut) {
        if (msgId == 0 || TextUtils.isEmpty(text)) return;
        final String safeSender = senderName != null ? senderName : "";
        final long safeDate = dateSec > 0 ? dateSec : (System.currentTimeMillis() / 1000L);
        Utilities.globalQueue.postRunnable(() -> {
            try {
                SQLiteDatabase db = getInstance().getWritableDatabase();
                ContentValues sv = new ContentValues(7);
                sv.put("account", account);
                sv.put("dialog_id", dialogId);
                sv.put("msg_id", msgId);
                sv.put("sender_name", safeSender);
                sv.put("date_sec", safeDate);
                String encText = PixelGramCrypto.encrypt(text);
                if (encText == null) {
                    return;
                }
                sv.put("text", encText);
                sv.put("is_out", isOut ? 1 : 0);
                db.insertWithOnConflict("deleted_snapshots", null, sv, SQLiteDatabase.CONFLICT_REPLACE);
            } catch (Throwable e) {
                FileLog.e(e);
            }
        });
    }

    public static String extractMessagePreviewText(TLRPC.Message msg) {
        if (msg == null) return "";
        String mediaTag = describeMessageMedia(msg);
        if (!TextUtils.isEmpty(msg.message) && !TextUtils.isEmpty(mediaTag)) {
            return mediaTag + " " + msg.message;
        } else if (!TextUtils.isEmpty(msg.message)) {
            return msg.message;
        } else if (!TextUtils.isEmpty(mediaTag)) {
            return mediaTag;
        }
        return "";
    }

    public static boolean isMessageDeleted(MessageObject messageObject) {
        if (messageObject == null || messageObject.messageOwner == null) return false;
        int acc = messageObject.currentAccount;
        int id = messageObject.getId();
        long dialogId = messageObject.getDialogId();
        if (DELETED_KEYS.contains(makeKey(acc, dialogId, id))) {
            return true;
        }
        if (dialogId > 0 || !ChatObject.isChannel(MessagesController.getInstance(acc).getChat(-dialogId))) {
            return DELETED_KEYS.contains(makeKey(acc, 0L, id));
        }
        return false;
    }

    public static void capturePreviousRevision(int account, TLRPC.Message oldMsg, TLRPC.Message newMsg) {
        if (oldMsg == null || newMsg == null) return;
        String oldText = oldMsg.message != null ? oldMsg.message.trim() : "";
        String newText = newMsg.message != null ? newMsg.message.trim() : "";
        if (TextUtils.isEmpty(oldText) || oldText.equals(newText)) {
            return;
        }
        long dialogId = newMsg.dialog_id != 0 ? newMsg.dialog_id : MessageObject.getDialogId(newMsg);
        int msgId = newMsg.id;
        int prevDate = oldMsg.edit_date != 0 ? oldMsg.edit_date : oldMsg.date;
        final int isOutVal = (oldMsg.out || newMsg.out) ? 1 : 0;

        Utilities.globalQueue.postRunnable(() -> {
            try {
                SQLiteDatabase db = getInstance().getWritableDatabase();
                String lastText = null;
                try (Cursor c = db.rawQuery(
                        "SELECT text FROM revisions WHERE account=? AND dialog_id=? AND msg_id=? ORDER BY id DESC LIMIT 1",
                        new String[]{String.valueOf(account), String.valueOf(dialogId), String.valueOf(msgId)})) {
                    if (c.moveToFirst()) {
                        lastText = PixelGramCrypto.decrypt(c.getString(0));
                    }
                }
                if (oldText.equals(lastText)) {
                    return;
                }
                ContentValues cv = new ContentValues(7);
                cv.put("account", account);
                cv.put("dialog_id", dialogId);
                cv.put("msg_id", msgId);
                cv.put("edit_date", prevDate);
                String encOldText = PixelGramCrypto.encrypt(oldText);
                if (encOldText == null) {
                    return;
                }
                cv.put("text", encOldText);
                cv.put("is_out", isOutVal);
                cv.put("captured_at", System.currentTimeMillis() / 1000L);
                db.insert("revisions", null, cv);

                String key = makeKey(account, dialogId, msgId);
                REVISION_COUNTS.merge(key, 1, Integer::sum);
            } catch (Throwable e) {
                FileLog.e(e);
            }
        });
    }

    public static int getRevisionCount(MessageObject messageObject) {
        if (messageObject == null) return 0;
        Integer count = REVISION_COUNTS.get(makeKey(
                messageObject.currentAccount,
                messageObject.getDialogId(),
                messageObject.getId()
        ));
        return count != null ? count : 0;
    }

    public static List<Revision> getRevisionsSync(int account, long dialogId, int msgId) {
        List<Revision> list = new ArrayList<>();
        try {
            SQLiteDatabase db = getInstance().getReadableDatabase();
            try (Cursor c = db.rawQuery(
                    "SELECT edit_date, text FROM revisions WHERE account=? AND dialog_id=? AND msg_id=? ORDER BY id ASC",
                    new String[]{String.valueOf(account), String.valueOf(dialogId), String.valueOf(msgId)})) {
                while (c.moveToNext()) {
                    list.add(new Revision(c.getInt(0), PixelGramCrypto.decrypt(c.getString(1))));
                }
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
        return list;
    }

    public static void showRevisionsDialog(Context context, int account, MessageObject messageObject) {
        if (context == null || messageObject == null) return;
        long dialogId = messageObject.getDialogId();
        int msgId = messageObject.getId();
        String currentText = messageObject.messageOwner != null && messageObject.messageOwner.message != null
                ? messageObject.messageOwner.message : "";

        Utilities.globalQueue.postRunnable(() -> {
            List<Revision> revs = getRevisionsSync(account, dialogId, msgId);
            AndroidUtilities.runOnUIThread(() -> {
                Activity activity = AndroidUtilities.findActivity(context);
                if (activity == null || activity.isFinishing()) return;

                boolean ru = isRu();
                if (revs.isEmpty()) {
                    AlertDialog.Builder b = new AlertDialog.Builder(activity);
                    b.setTitle(org.pixelgram.ui.PixelGramI18n.tr("История изменений", "Message Revisions"));
                    b.setMessage(org.pixelgram.ui.PixelGramI18n.tr("Сохранённых предыдущих версий не найдено.", "No saved revisions found."));
                    b.setPositiveButton("OK", null);
                    b.show();
                    return;
                }

                SimpleDateFormat fmt = new SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault());
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < revs.size(); i++) {
                    Revision rev = revs.get(i);
                    String dt = rev.editDate > 0 ? fmt.format(new Date(rev.editDate * 1000L)) : "—";
                    sb.append(org.pixelgram.ui.PixelGramI18n.tr("Версия ", "Version ")).append(i + 1).append(" (").append(dt).append("):\n");
                    sb.append(rev.text).append("\n\n");
                }
                if (!TextUtils.isEmpty(currentText)) {
                    sb.append(org.pixelgram.ui.PixelGramI18n.tr("Текущая версия:\n", "Current version:\n")).append(currentText);
                }

                AlertDialog.Builder b = new AlertDialog.Builder(activity);
                b.setTitle(ru ? "История изменений (" + revs.size() + ")" : "Message Revisions (" + revs.size() + ")");
                b.setMessage(sb.toString().trim());
                b.setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Закрыть", "Close"), null);
                b.setNeutralButton(org.pixelgram.ui.PixelGramI18n.tr("Копировать всё", "Copy All"), (d, w) -> AndroidUtilities.addToClipboard(sb.toString().trim()));
                b.show();
            });
        });
    }

    /**
     * Captures a self-destructing / view-once / TTL photo, video or GIF into permanent archive,
     * decrypting .enc cache files automatically when a matching .enc.key exists.
     */
    public static void captureSecretMediaAsync(int account, MessageObject messageObject, File explicitFile) {
        if (!PixelGramConfig.saveSecretMedia || messageObject == null || messageObject.messageOwner == null) {
            return;
        }
        final TLRPC.Message owner = messageObject.messageOwner;
        final long dialogId = messageObject.getDialogId();
        final int msgId = messageObject.getId();
        final int ttl = Math.max(owner.ttl, MessageObject.getMedia(owner) != null ? MessageObject.getMedia(owner).ttl_seconds : 0);
        final String mediaType;
        final String ext;
        if (messageObject.isGif()) {
            mediaType = "gif";
            ext = ".mp4";
        } else if (messageObject.isVideo() || messageObject.isRoundVideo()) {
            mediaType = "video";
            ext = ".mp4";
        } else if (messageObject.isVoice()) {
            mediaType = "voice";
            ext = ".ogg";
        } else {
            mediaType = "photo";
            ext = ".jpg";
        }
        final String senderName = resolveSenderName(account, messageObject);

        Utilities.globalQueue.postRunnable(() -> {
            try {
                File source = resolveBestSourceFile(account, messageObject, explicitFile);
                if (source == null || !source.exists() || source.length() <= 0) {
                    return;
                }
                SQLiteDatabase db = getInstance().getWritableDatabase();
                try (Cursor c = db.rawQuery(
                        "SELECT saved_path, file_size FROM secret_media WHERE account=? AND dialog_id=? AND msg_id=?",
                        new String[]{String.valueOf(account), String.valueOf(dialogId), String.valueOf(msgId)})) {
                    if (c.moveToFirst()) {
                        String existing = c.getString(0);
                        long sz = c.getLong(1);
                        if (!TextUtils.isEmpty(existing) && new File(existing).exists() && sz > 0) {
                            return;
                        }
                    }
                }

                String fileName = "ttl_" + account + "_" + Math.abs(dialogId) + "_" + msgId + "_" + System.currentTimeMillis() + ext;
                File dest = new File(getSecretMediaDir(), fileName);
                boolean copied = copyOrDecryptFile(source, dest);
                if (!copied || !dest.exists() || dest.length() <= 0) {
                    if (dest.exists()) dest.delete();
                    return;
                }

                ContentValues cv = new ContentValues(10);
                cv.put("account", account);
                cv.put("dialog_id", dialogId);
                cv.put("msg_id", msgId);
                cv.put("sender_name", senderName);
                cv.put("media_type", mediaType);
                cv.put("ttl_seconds", ttl);
                cv.put("saved_path", dest.getAbsolutePath());
                cv.put("file_size", dest.length());
                cv.put("captured_at", System.currentTimeMillis());
                db.insertWithOnConflict("secret_media", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
            } catch (Throwable e) {
                FileLog.e(e);
            }
        });
    }

    public static void captureSecretMediaByIdsAsync(int account, long dialogId, List<Integer> msgIds) {
        if (!PixelGramConfig.saveSecretMedia || msgIds == null || msgIds.isEmpty()) {
            return;
        }
        List<Integer> copy = new ArrayList<>(msgIds);
        Utilities.globalQueue.postRunnable(() -> {
            try {
                MessagesStorage storage = MessagesStorage.getInstance(account);
                for (int mid : copy) {
                    TLRPC.Message msg = storage.getMessage(dialogId, mid);
                    if (msg != null && MessageObject.isSecretMedia(msg)) {
                        MessageObject obj = new MessageObject(account, msg, false, false);
                        captureSecretMediaAsync(account, obj, null);
                    }
                }
            } catch (Throwable e) {
                FileLog.e(e);
            }
        });
    }

    private static File resolveBestSourceFile(int account, MessageObject messageObject, File explicit) {
        if (explicit != null && explicit.exists() && explicit.length() > 0) {
            return explicit;
        }
        try {
            if (!TextUtils.isEmpty(messageObject.messageOwner.attachPath)) {
                File f = new File(messageObject.messageOwner.attachPath);
                if (f.exists() && f.length() > 0) return f;
            }
            FileLoader fl = FileLoader.getInstance(account);
            TLRPC.Document doc = messageObject.getDocument();
            if (doc != null) {
                File docFile = fl.getPathToMessage(messageObject.messageOwner);
                if (docFile != null) {
                    File enc = new File(docFile.getAbsolutePath() + ".enc");
                    if (enc.exists() && enc.length() > 0) return enc;
                    if (docFile.exists() && docFile.length() > 0) return docFile;
                }
                File cacheDoc = fl.getPathToAttach(doc, null, true);
                if (cacheDoc != null) {
                    File enc = new File(cacheDoc.getAbsolutePath() + ".enc");
                    if (enc.exists() && enc.length() > 0) return enc;
                    if (cacheDoc.exists() && cacheDoc.length() > 0) return cacheDoc;
                }
            } else if (messageObject.photoThumbs != null && !messageObject.photoThumbs.isEmpty()) {
                TLRPC.PhotoSize sizeFull = FileLoader.getClosestPhotoSizeWithSize(messageObject.photoThumbs, AndroidUtilities.getPhotoSize());
                if (sizeFull != null) {
                    File photoFile = fl.getPathToAttach(sizeFull, null, false);
                    if (photoFile != null) {
                        File enc = new File(photoFile.getAbsolutePath() + ".enc");
                        if (enc.exists() && enc.length() > 0) return enc;
                        if (photoFile.exists() && photoFile.length() > 0) return photoFile;
                    }
                    File cachePhoto = fl.getPathToAttach(sizeFull, null, true);
                    if (cachePhoto != null) {
                        File enc = new File(cachePhoto.getAbsolutePath() + ".enc");
                        if (enc.exists() && enc.length() > 0) return enc;
                        if (cachePhoto.exists() && cachePhoto.length() > 0) return cachePhoto;
                    }
                }
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
        return null;
    }

    /** Returns a durable plaintext copy of a TTL attachment for a resend operation. */
    public static File getForwardableSecretMediaFileSync(int account, MessageObject messageObject) {
        if (messageObject == null || messageObject.messageOwner == null) {
            return null;
        }
        try {
            SQLiteDatabase db = getInstance().getReadableDatabase();
            try (Cursor c = db.rawQuery(
                    "SELECT saved_path FROM secret_media WHERE account=? AND dialog_id=? AND msg_id=?",
                    new String[]{String.valueOf(account), String.valueOf(messageObject.getDialogId()), String.valueOf(messageObject.getId())})) {
                if (c.moveToFirst()) {
                    String savedPath = c.getString(0);
                    if (!TextUtils.isEmpty(savedPath)) {
                        File saved = new File(savedPath);
                        if (saved.isFile() && saved.length() > 0 && isPathInsideDir(saved, getSecretMediaDir())) {
                            return saved;
                        }
                    }
                }
            }
            File source = resolveBestSourceFile(account, messageObject, null);
            if (source == null || !source.isFile() || source.length() <= 0) {
                return null;
            }
            if (!source.getName().endsWith(".enc")) {
                return source;
            }
            String extension = messageObject.isVoice() ? ".ogg"
                    : (messageObject.isVideo() || messageObject.isRoundVideo() || messageObject.isGif() ? ".mp4" : ".jpg");
            long did = messageObject.getDialogId();
            String didTag = (did < 0 ? "g" : "u") + Math.abs(did);
            File forwardCopy = new File(ApplicationLoader.applicationContext.getCacheDir(),
                    "pg_forward_ttl_" + account + "_" + didTag + "_" + messageObject.getId() + extension);
            if (forwardCopy.isFile() && forwardCopy.length() > 0) {
                return forwardCopy;
            }
            return copyOrDecryptFile(source, forwardCopy) && forwardCopy.isFile() && forwardCopy.length() > 0 ? forwardCopy : null;
        } catch (Throwable e) {
            FileLog.e("PixelGram TTL forward source lookup failed", e);
            return null;
        }
    }

    private static boolean copyOrDecryptFile(File source, File dest) {
        try {
            File keyFile = null;
            if (source.getName().endsWith(".enc")) {
                String baseName = source.getName();
                File k1 = new File(FileLoader.getInternalCacheDir(), baseName + ".key");
                File k2 = new File(source.getParentFile(), baseName + ".key");
                if (k1.exists()) keyFile = k1;
                else if (k2.exists()) keyFile = k2;
                if (keyFile == null) {
                    return false; // Refuse to copy raw ciphertext without its .key file
                }
            }
            InputStream in = (keyFile != null)
                    ? new EncryptedFileInputStream(source, keyFile)
                    : new FileInputStream(source);
            try (InputStream is = in; FileOutputStream fos = new FileOutputStream(dest)) {
                byte[] buf = new byte[16384];
                int read;
                while ((read = is.read(buf)) > 0) {
                    fos.write(buf, 0, read);
                }
                fos.flush();
                return true;
            }
        } catch (Throwable e) {
            FileLog.e("PixelGram secret media copy failed", e);
            return false;
        }
    }

    private static String resolveSenderName(int account, MessageObject messageObject) {
        try {
            long fromId = messageObject.getSenderId();
            if (fromId > 0) {
                org.telegram.tlgen.TLGen_User u = MessagesController.getInstance(account).getUser(fromId);
                if (u != null) return UserObject.getUserName(u);
            }
            long did = messageObject.getDialogId();
            if (did > 0) {
                org.telegram.tlgen.TLGen_User u = MessagesController.getInstance(account).getUser(did);
                if (u != null) return UserObject.getUserName(u);
            } else {
                org.telegram.tlgen.TLGen_Chat c = MessagesController.getInstance(account).getChat(-did);
                if (c != null && !TextUtils.isEmpty(c.title)) return c.title;
            }
        } catch (Throwable ignored) {
        }
        return "User #" + Math.abs(messageObject.getDialogId());
    }

    public static List<SecretMediaEntry> getSecretMediaListSync() {
        List<SecretMediaEntry> result = new ArrayList<>();
        try {
            SQLiteDatabase db = getInstance().getReadableDatabase();
            try (Cursor c = db.rawQuery(
                    "SELECT id, account, dialog_id, msg_id, sender_name, media_type, ttl_seconds, saved_path, file_size, captured_at " +
                            "FROM secret_media ORDER BY captured_at DESC", null)) {
                while (c.moveToNext()) {
                    String path = c.getString(7);
                    if (!TextUtils.isEmpty(path) && new File(path).exists()) {
                        result.add(new SecretMediaEntry(
                                c.getLong(0), c.getInt(1), c.getLong(2), c.getInt(3),
                                c.getString(4), c.getString(5), c.getInt(6),
                                path, c.getLong(8), c.getLong(9)
                        ));
                    }
                }
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
        return result;
    }

    public static void saveMessageMediaToPublicGalleryAsync(Activity activity, int account, MessageObject messageObject, android.graphics.Bitmap fallbackBitmap) {
        if (messageObject == null) return;
        final boolean isVideo = messageObject.isVideo() || messageObject.isRoundVideo() || messageObject.isGif();
        Utilities.globalQueue.postRunnable(() -> {
            boolean saved = false;
            try {
                File tmp = null;
                try {
                    File src = resolveBestSourceFile(account, messageObject, null);
                    if (src != null && src.exists() && src.length() > 0) {
                        tmp = new File(ApplicationLoader.applicationContext.getCacheDir(),
                                "pg_pub_" + System.currentTimeMillis() + (isVideo ? ".mp4" : ".jpg"));
                        if (copyOrDecryptFile(src, tmp)) {
                            saved = writePublicGalleryFile(tmp, isVideo);
                        }
                    } else if (fallbackBitmap != null && !fallbackBitmap.isRecycled()) {
                        tmp = new File(ApplicationLoader.applicationContext.getCacheDir(),
                                "pg_pub_" + System.currentTimeMillis() + ".jpg");
                        try (FileOutputStream fos = new FileOutputStream(tmp)) {
                            fallbackBitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 96, fos);
                        }
                        saved = writePublicGalleryFile(tmp, false);
                    }
                } finally {
                    if (tmp != null && tmp.exists()) {
                        tmp.delete();
                    }
                }
            } catch (Throwable e) {
                FileLog.e(e);
            }
            final boolean ok = saved;
            AndroidUtilities.runOnUIThread(() -> {
                if (activity != null && !activity.isFinishing()) {
                    String msg = isRu()
                            ? (ok ? "Сохранено в Галерею (Pictures/PixelGram)" : "Не удалось сохранить медиа")
                            : (ok ? "Saved to Gallery (Pictures/PixelGram)" : "Failed to save media");
                    android.widget.Toast.makeText(activity, msg, android.widget.Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    public static boolean isPathInsideDir(File target, File baseDir) {
        if (target == null || baseDir == null) return false;
        try {
            String base = baseDir.getCanonicalPath();
            String sep = base.endsWith(File.separator) ? "" : File.separator;
            return target.getCanonicalPath().startsWith(base + sep);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static final java.util.concurrent.atomic.AtomicLong ACTIVITY_LOG_GEN = new java.util.concurrent.atomic.AtomicLong(0L);

    public static File getPreviewDir() {
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) return null;
        File filesCacheRoot = new File(ctx.getFilesDir(), "cache");
        File previewDir = new File(filesCacheRoot, "pg_preview");
        if (!previewDir.exists()) previewDir.mkdirs();
        return previewDir;
    }

    public static void cleanupPreviewDir(long maxAgeMs) {
        try {
            File previewDir = getPreviewDir();
            if (previewDir == null || !previewDir.isDirectory()) return;
            long cutoff = maxAgeMs <= 0 ? Long.MAX_VALUE : (System.currentTimeMillis() - maxAgeMs);
            File[] files = previewDir.listFiles();
            if (files != null) {
                for (File f : files) {
                    if (f.isFile() && (maxAgeMs <= 0 || f.lastModified() < cutoff)) {
                        f.delete();
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    public static void deletePreviewForPath(String savedPath) {
        if (TextUtils.isEmpty(savedPath)) return;
        try {
            File canon = new File(savedPath).getCanonicalFile();
            String hash = Utilities.MD5(canon.getPath());
            if (TextUtils.isEmpty(hash)) return;
            File previewDir = getPreviewDir();
            if (previewDir == null || !previewDir.isDirectory()) return;
            File[] files = previewDir.listFiles();
            if (files != null) {
                for (File f : files) {
                    if (f.isFile() && f.getName().startsWith(hash)) {
                        f.delete();
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    public static boolean isAllowedMediaFile(File file) {
        if (file == null) return false;
        if (isPathInsideDir(file, getSecretMediaDir())) {
            return true;
        }
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx != null) {
            if (isPathInsideDir(file, ctx.getCacheDir())) return true;
            File extCache = ctx.getExternalCacheDir();
            if (extCache != null && isPathInsideDir(file, extCache)) return true;
        }
        File appFilesDir = null;
        if (ctx != null) {
            try { appFilesDir = ctx.getFilesDir().getCanonicalFile(); } catch (Throwable ignored) {}
        }
        int[] mediaDirs = {
                FileLoader.MEDIA_DIR_IMAGE,
                FileLoader.MEDIA_DIR_VIDEO,
                FileLoader.MEDIA_DIR_AUDIO,
                FileLoader.MEDIA_DIR_DOCUMENT,
                FileLoader.MEDIA_DIR_FILES,
                FileLoader.MEDIA_DIR_CACHE
        };
        for (int dirType : mediaDirs) {
            try {
                if (appFilesDir == null) continue; // fail-closed
                File d = FileLoader.getDirectory(dirType);
                if (d == null) continue;
                File canonD = d.getCanonicalFile();
                // Never allow root internal filesDir or any parent of it (would expose databases/ and shared_prefs/)
                if (canonD.equals(appFilesDir) || isPathInsideDir(appFilesDir, canonD)) continue;
                if (isPathInsideDir(file, canonD)) return true;
            } catch (Throwable ignored) {}
        }
        return false;
    }

    public static void saveStoredFileToPublicGalleryAsync(Activity activity, String path, boolean isVideo) {
        if (TextUtils.isEmpty(path)) return;
        Utilities.globalQueue.postRunnable(() -> {
            boolean ok = false;
            try {
                File f = new File(path);
                if (isAllowedMediaFile(f) && f.exists() && f.length() > 0) {
                    ok = writePublicGalleryFile(f, isVideo);
                }
            } catch (Throwable e) {
                FileLog.e(e);
            }
            final boolean success = ok;
            AndroidUtilities.runOnUIThread(() -> {
                if (activity != null && !activity.isFinishing()) {
                    String msg = isRu()
                            ? (success ? "Экспортировано в Галерею" : "Ошибка сохранения")
                            : (success ? "Exported to Gallery" : "Export failed");
                    android.widget.Toast.makeText(activity, msg, android.widget.Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private static boolean writePublicGalleryFile(File sourceFile, boolean isVideo) {
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null || sourceFile == null || !sourceFile.exists()) return false;
        String name = "PixelGram_TTL_" + System.currentTimeMillis() + (isVideo ? ".mp4" : ".jpg");
        String mime = isVideo ? "video/mp4" : "image/jpeg";
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                ContentValues cv = new ContentValues();
                cv.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name);
                cv.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, mime);
                cv.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1);
                cv.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH,
                        (isVideo ? android.os.Environment.DIRECTORY_MOVIES : android.os.Environment.DIRECTORY_PICTURES) + "/PixelGram");
                android.net.Uri uri = ctx.getContentResolver().insert(
                        isVideo ? android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                                : android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
                if (uri != null) {
                    boolean wrote = false;
                    try (InputStream is = new FileInputStream(sourceFile);
                         java.io.OutputStream os = ctx.getContentResolver().openOutputStream(uri)) {
                        if (os != null) {
                            byte[] buf = new byte[16384];
                            int n;
                            while ((n = is.read(buf)) > 0) {
                                os.write(buf, 0, n);
                            }
                            os.flush();
                            wrote = true;
                        }
                    } catch (Throwable inner) {
                        FileLog.e(inner);
                    }
                    if (!wrote) {
                        try {
                            ctx.getContentResolver().delete(uri, null, null);
                        } catch (Throwable ignored) {
                        }
                        return false;
                    }
                    cv.clear();
                    cv.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0);
                    ctx.getContentResolver().update(uri, cv, null, null);
                    return true;
                }
            } else {
                File dir = new File(android.os.Environment.getExternalStoragePublicDirectory(
                        isVideo ? android.os.Environment.DIRECTORY_MOVIES : android.os.Environment.DIRECTORY_PICTURES), "PixelGram");
                if (!dir.exists()) dir.mkdirs();
                File dst = new File(dir, name);
                try (InputStream is = new FileInputStream(sourceFile);
                     FileOutputStream os = new FileOutputStream(dst)) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = is.read(buf)) > 0) {
                        os.write(buf, 0, n);
                    }
                    os.flush();
                }
                android.media.MediaScannerConnection.scanFile(ctx, new String[]{dst.getAbsolutePath()}, new String[]{mime}, null);
                return true;
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
        return false;
    }

    private static void safeDeleteMediaFile(String path) {
        if (TextUtils.isEmpty(path)) return;
        try {
            File f = new File(path);
            if (isPathInsideDir(f, getSecretMediaDir())) {
                f.delete();
            }
        } catch (Throwable ignored) {
        }
    }

    public static void deleteSecretMediaSync(long id) {
        try {
            SQLiteDatabase db = getInstance().getWritableDatabase();
            try (Cursor c = db.rawQuery("SELECT saved_path FROM secret_media WHERE id=?", new String[]{String.valueOf(id)})) {
                if (c.moveToFirst()) {
                    safeDeleteMediaFile(c.getString(0));
                }
            }
            db.delete("secret_media", "id=?", new String[]{String.valueOf(id)});
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    public static List<DeletedSnapshot> getDeletedSnapshotsSync(int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 5000));
        List<DeletedSnapshot> list = new ArrayList<>();
        try {
            SQLiteDatabase db = getInstance().getReadableDatabase();
            try (Cursor c = db.rawQuery(
                    "SELECT account, dialog_id, msg_id, sender_name, date_sec, text FROM deleted_snapshots ORDER BY date_sec DESC LIMIT " + safeLimit, null)) {
                while (c.moveToNext()) {
                    list.add(new DeletedSnapshot(c.getInt(0), c.getLong(1), c.getInt(2),
                            c.getString(3), c.getLong(4), PixelGramCrypto.decrypt(c.getString(5))));
                }
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
        return list;
    }

    /**
     * Returns [deletedMessagesCount, revisionsCount, secretMediaCount].
     */
    public static int[] getStatsSync() {
        int[] stats = new int[3];
        try {
            SQLiteDatabase db = getInstance().getReadableDatabase();
            try (Cursor c = db.rawQuery("SELECT COUNT(*) FROM deleted_messages", null)) {
                if (c.moveToFirst()) stats[0] = c.getInt(0);
            }
            try (Cursor c = db.rawQuery("SELECT COUNT(*) FROM revisions", null)) {
                if (c.moveToFirst()) stats[1] = c.getInt(0);
            }
            int missingMedia = 0;
            try (Cursor c = db.rawQuery("SELECT saved_path FROM secret_media", null)) {
                while (c.moveToNext()) {
                    String p = c.getString(0);
                    if (!TextUtils.isEmpty(p) && new File(p).exists()) {
                        stats[2]++;
                    } else {
                        missingMedia++;
                    }
                }
            }
            if (missingMedia > 0) {
                // Keep stats consistent with getSecretMediaListSync()
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
        return stats;
    }

    /**
     * Exports Anti-Delete DB (including recovered message text snapshots from Telegram storage),
     * Edit Revisions, and Secret Media metadata into a portable JSON backup.
     */
    public static String exportDatabaseJson(int account) {
        try {
            SQLiteDatabase db = getInstance().getReadableDatabase();
            JSONObject root = new JSONObject();
            root.put("format", "pixelgram-spy-backup");
            root.put("version", 2);
            root.put("exportedAt", System.currentTimeMillis());

            JSONArray deletedArr = new JSONArray();
            MessagesStorage storage = null;
            try {
                storage = MessagesStorage.getInstance(account);
            } catch (Throwable ignored) {
            }

            java.util.HashMap<String, String[]> snapMap = new java.util.HashMap<>();
            try (Cursor sc = db.rawQuery("SELECT account, dialog_id, msg_id, sender_name, date_sec, text, is_out FROM deleted_snapshots", null)) {
                while (sc.moveToNext()) {
                    snapMap.put(makeKey(sc.getInt(0), sc.getLong(1), sc.getInt(2)),
                            new String[]{sc.getString(3), String.valueOf(sc.getLong(4)), sc.getString(5), sc.isNull(6) ? "-1" : String.valueOf(sc.getInt(6))});
                }
            }

            try (Cursor c = db.rawQuery("SELECT account, dialog_id, msg_id, deleted_at FROM deleted_messages ORDER BY deleted_at DESC", null)) {
                while (c.moveToNext()) {
                    int acc = c.getInt(0);
                    long did = c.getLong(1);
                    int mid = c.getInt(2);
                    long delAt = c.getLong(3);

                    JSONObject item = new JSONObject();
                    item.put("account", acc);
                    item.put("dialogId", did);
                    item.put("msgId", mid);
                    item.put("deletedAt", delAt);

                    String text = "";
                    String sender = "";
                    long msgDate = 0;
                    int isOutFlag = -1;

                    if (storage != null && acc == account && did != 0) {
                        try {
                            TLRPC.Message msg = storage.getMessage(did, mid);
                            if (msg != null) {
                                if (!TextUtils.isEmpty(msg.message)) text = msg.message;
                                msgDate = msg.date;
                                isOutFlag = msg.out ? 1 : 0;
                                long fromId = msg.from_id != null ? MessageObject.getPeerId(msg.from_id) : did;
                                if (fromId > 0) {
                                    org.telegram.tlgen.TLGen_User u = MessagesController.getInstance(account).getUser(fromId);
                                    if (u != null) sender = UserObject.getUserName(u);
                                }
                            }
                        } catch (Throwable ignored) {
                        }
                    }

                    if (TextUtils.isEmpty(text)) {
                        String[] snap = snapMap.get(makeKey(acc, did, mid));
                        if (snap != null) {
                            sender = snap[0];
                            try { msgDate = Long.parseLong(snap[1]); } catch (Throwable ignored) {}
                            text = PixelGramCrypto.decrypt(snap[2]);
                            if (isOutFlag == -1) {
                                try { isOutFlag = Integer.parseInt(snap[3]); } catch (Throwable ignored) {}
                            }
                        }
                    }

                    if (!TextUtils.isEmpty(text)) item.put("text", text);
                    if (!TextUtils.isEmpty(sender)) item.put("senderName", sender);
                    if (msgDate > 0) item.put("date", msgDate);
                    if (isOutFlag == 0 || isOutFlag == 1) item.put("isOut", isOutFlag == 1);
                    deletedArr.put(item);
                }
            }
            root.put("deletedMessages", deletedArr);

            JSONArray revArr = new JSONArray();
            try (Cursor c = db.rawQuery("SELECT account, dialog_id, msg_id, edit_date, text, is_out, captured_at FROM revisions ORDER BY id ASC", null)) {
                while (c.moveToNext()) {
                    JSONObject item = new JSONObject();
                    item.put("account", c.getInt(0));
                    item.put("dialogId", c.getLong(1));
                    item.put("msgId", c.getInt(2));
                    item.put("editDate", c.getInt(3));
                    item.put("text", PixelGramCrypto.decrypt(c.getString(4)));
                    int outFlag = c.isNull(5) ? -1 : c.getInt(5);
                    if (outFlag == 0 || outFlag == 1) {
                        item.put("isOut", outFlag == 1);
                    }
                    long capAt = c.isNull(6) ? 0L : c.getLong(6);
                    if (capAt > 0L) {
                        item.put("capturedAt", capAt);
                    }
                    revArr.put(item);
                }
            }
            root.put("revisions", revArr);

            JSONArray secArr = new JSONArray();
            try (Cursor c = db.rawQuery("SELECT sender_name, media_type, ttl_seconds, file_size, captured_at FROM secret_media ORDER BY captured_at DESC", null)) {
                while (c.moveToNext()) {
                    JSONObject item = new JSONObject();
                    item.put("senderName", c.getString(0));
                    item.put("mediaType", c.getString(1));
                    item.put("ttlSeconds", c.getInt(2));
                    item.put("fileSize", c.getLong(3));
                    item.put("capturedAt", c.getLong(4));
                    secArr.put(item);
                }
            }
            root.put("secretMediaMeta", secArr);

            return root.toString(2);
        } catch (Throwable e) {
            FileLog.e(e);
            return "{}";
        }
    }

    /**
     * Imports Anti-Delete DB & Revisions from JSON. Returns [importedDeleted, importedRevisions].
     */
    public static int[] importDatabaseJson(int account, String jsonText) {
        int[] counts = new int[2];
        if (TextUtils.isEmpty(jsonText)) return counts;
        SQLiteDatabase db = null;
        boolean committed = false;
        java.util.ArrayList<String> pendingDeletedKeys = new java.util.ArrayList<>();
        java.util.HashMap<String, Integer> pendingRevDeltas = new java.util.HashMap<>();
        try {
            JSONObject root = new JSONObject(jsonText);
            JSONArray deletedArr = root.optJSONArray("deletedMessages");
            if (deletedArr == null) deletedArr = root.optJSONArray("deleted");
            JSONArray revArr = root.optJSONArray("revisions");

            db = getInstance().getWritableDatabase();
            db.beginTransaction();

            if (deletedArr != null) {
                for (int i = 0; i < deletedArr.length(); i++) {
                    JSONObject obj = deletedArr.optJSONObject(i);
                    if (obj == null) continue;
                    int acc = obj.has("account") ? obj.optInt("account", account) : account;
                    long did = obj.optLong("dialogId", obj.optLong("dialog_id", 0));
                    int mid = obj.optInt("msgId", obj.optInt("msg_id", obj.optInt("id", 0)));
                    long delAt = obj.optLong("deletedAt", obj.optLong("deleted_at", System.currentTimeMillis() / 1000L));
                    if (mid == 0) continue;

                    ContentValues cv = new ContentValues(4);
                    cv.put("account", acc);
                    cv.put("dialog_id", did);
                    cv.put("msg_id", mid);
                    cv.put("deleted_at", delAt);
                    long rowId = db.insertWithOnConflict("deleted_messages", null, cv, SQLiteDatabase.CONFLICT_IGNORE);
                    if (rowId != -1) {
                        counts[0]++;
                        pendingDeletedKeys.add(makeKey(acc, did, mid));
                    }

                    String text = obj.optString("text", "");
                    if (!TextUtils.isEmpty(text)) {
                        String encSnap = PixelGramCrypto.encrypt(text);
                        if (encSnap != null) {
                            int isOutVal = -1;
                            Object rawOut = obj.opt("isOut");
                            if (rawOut instanceof Boolean) {
                                isOutVal = ((Boolean) rawOut) ? 1 : 0;
                            } else if (rawOut instanceof Number) {
                                int n = ((Number) rawOut).intValue();
                                if (n == 0 || n == 1) isOutVal = n;
                            }
                            ContentValues sv = new ContentValues(7);
                            sv.put("account", acc);
                            sv.put("dialog_id", did);
                            sv.put("msg_id", mid);
                            sv.put("sender_name", obj.optString("senderName", ""));
                            sv.put("date_sec", obj.optLong("date", delAt));
                            sv.put("text", encSnap);
                            sv.put("is_out", isOutVal);
                            // CONFLICT_IGNORE fills missing snapshots on re-import without overwriting existing ones
                            db.insertWithOnConflict("deleted_snapshots", null, sv, SQLiteDatabase.CONFLICT_IGNORE);
                        }
                    }
                }
            }

            if (revArr != null) {
                for (int i = 0; i < revArr.length(); i++) {
                    JSONObject obj = revArr.optJSONObject(i);
                    if (obj == null) continue;
                    int acc = obj.optInt("account", account);
                    long did = obj.optLong("dialogId", 0);
                    int mid = obj.optInt("msgId", 0);
                    int editDate = obj.optInt("editDate", 0);
                    String text = obj.optString("text", "");
                    if (mid == 0 || TextUtils.isEmpty(text)) continue;

                    boolean exists = false;
                    try (Cursor c = db.rawQuery(
                            "SELECT text FROM revisions WHERE account=? AND dialog_id=? AND msg_id=? AND edit_date=?",
                            new String[]{String.valueOf(acc), String.valueOf(did), String.valueOf(mid), String.valueOf(editDate)})) {
                        while (c.moveToNext()) {
                            if (text.equals(PixelGramCrypto.decrypt(c.getString(0)))) {
                                exists = true;
                                break;
                            }
                        }
                    }
                    if (!exists) {
                        ContentValues cv = new ContentValues(7);
                        cv.put("account", acc);
                        cv.put("dialog_id", did);
                        cv.put("msg_id", mid);
                        cv.put("edit_date", editDate);
                        String encRev = PixelGramCrypto.encrypt(text);
                        if (encRev == null) continue;
                        cv.put("text", encRev);
                        int revOutVal = -1;
                        Object rawRevOut = obj.opt("isOut");
                        if (rawRevOut instanceof Boolean) {
                            revOutVal = ((Boolean) rawRevOut) ? 1 : 0;
                        } else if (rawRevOut instanceof Number) {
                            int n = ((Number) rawRevOut).intValue();
                            if (n == 0 || n == 1) revOutVal = n;
                        }
                        cv.put("is_out", revOutVal);
                        long capAt = obj.optLong("capturedAt", 0L);
                        if (capAt <= 0L) {
                            capAt = editDate > 0 ? editDate : (System.currentTimeMillis() / 1000L);
                        }
                        cv.put("captured_at", capAt);
                        db.insert("revisions", null, cv);
                        counts[1]++;
                        String key = makeKey(acc, did, mid);
                        Integer prev = pendingRevDeltas.get(key);
                        pendingRevDeltas.put(key, prev == null ? 1 : prev + 1);
                    }
                }
            }

            db.setTransactionSuccessful();
            committed = true;
        } catch (Throwable e) {
            FileLog.e(e);
            counts[0] = 0;
            counts[1] = 0;
        } finally {
            if (db != null) {
                try {
                    db.endTransaction();
                } catch (Throwable ignore) {
                }
            }
        }
        if (committed) {
            DELETED_KEYS.addAll(pendingDeletedKeys);
            for (java.util.Map.Entry<String, Integer> entry : pendingRevDeltas.entrySet()) {
                REVISION_COUNTS.merge(entry.getKey(), entry.getValue(), Integer::sum);
            }
        }
        return counts;
    }

    public static void clearAll() {
        ACTIVITY_LOG_GEN.incrementAndGet();
        DELETED_KEYS.clear();
        REVISION_COUNTS.clear();
        LAST_LOGGED_EVENT.clear();
        USER_WAS_ONLINE.clear();
        LAST_OFFLINE_EXPIRES.clear();
        LAST_SEEN_APPROX.clear();
        LAST_PERSISTED_SEEN.clear();
        Utilities.globalQueue.postRunnable(() -> {
            try {
                SQLiteDatabase db = getInstance().getWritableDatabase();
                db.delete("deleted_messages", null, null);
                db.delete("revisions", null, null);
                db.delete("deleted_snapshots", null, null);
                db.delete("secret_media", null, null);
                db.delete("activity_log", null, null);
                db.delete("read_outbox_marks", null, null);
                db.delete("last_seen_approx", null, null);
                File dir = getSecretMediaDir();
                File[] files = dir.listFiles();
                if (files != null) {
                    for (File f : files) {
                        f.delete();
                    }
                }
                cleanupPreviewDir(0L);
                if (ApplicationLoader.applicationContext != null) {
                    File cacheDir = ApplicationLoader.applicationContext.getCacheDir();
                    if (cacheDir != null) {
                        File[] cacheFiles = cacheDir.listFiles();
                        if (cacheFiles != null) {
                            for (File cf : cacheFiles) {
                                if (cf.isFile() && cf.getName().startsWith("pg_forward_ttl_")) {
                                    cf.delete();
                                }
                            }
                        }
                    }
                }
            } catch (Throwable e) {
                FileLog.e(e);
            }
        });
    }

    private static final ConcurrentHashMap<String, Long> LAST_LOGGED_EVENT = new ConcurrentHashMap<>();

    public static void recordReadOutboxAsync(int account, long dialogId, int maxId, int serverDate) {
        if (dialogId == 0 || maxId <= 0) {
            return;
        }
        final long evSec = serverDate > 0 ? serverDate : (System.currentTimeMillis() / 1000L);
        Utilities.globalQueue.postRunnable(() -> {
            try {
                SQLiteDatabase db = getInstance().getWritableDatabase();
                ContentValues rcv = new ContentValues(4);
                rcv.put("account", account);
                rcv.put("dialog_id", dialogId);
                rcv.put("max_id", maxId);
                rcv.put("read_time", evSec);
                db.insertWithOnConflict("read_outbox_marks", null, rcv, SQLiteDatabase.CONFLICT_REPLACE);
            } catch (Throwable ignored) {
            }
            if (!PixelGramConfig.saveReadHistoryTime) {
                return;
            }
            String key = account + ":read:" + dialogId;
            Long prevMax = LAST_LOGGED_EVENT.get(key);
            if (prevMax != null && (long) maxId <= prevMax) {
                return;
            }
            LAST_LOGGED_EVENT.put(key, (long) maxId);
            try {
                String name = resolvePeerName(account, dialogId);
                String detail = isRu() ? "Прочитал(а) до сообщения #" + maxId : "Read up to msg #" + maxId;
                insertActivityLog(account, "read", dialogId, name, detail, evSec);
            } catch (Throwable e) {
                FileLog.e(e);
            }
        });
    }

    public static long getReadTimeForMessageSync(int account, long dialogId, int msgId) {
        if (dialogId == 0 || msgId <= 0) return 0L;
        try {
            SQLiteDatabase db = getInstance().getReadableDatabase();
            try (Cursor c = db.rawQuery(
                    "SELECT read_time FROM read_outbox_marks WHERE account=? AND dialog_id=? AND max_id>=? ORDER BY max_id ASC LIMIT 1",
                    new String[]{String.valueOf(account), String.valueOf(dialogId), String.valueOf(msgId)})) {
                if (c.moveToFirst()) {
                    return c.getLong(0);
                }
            }
        } catch (Throwable ignored) {
        }
        return 0L;
    }

    public static final class UserActivitySummary {
        public final ActivityLogEntry lastOnline;
        public final ActivityLogEntry lastOffline;
        public final List<ActivityLogEntry> recentEvents;

        public UserActivitySummary(ActivityLogEntry lastOnline, ActivityLogEntry lastOffline, List<ActivityLogEntry> recentEvents) {
            this.lastOnline = lastOnline;
            this.lastOffline = lastOffline;
            this.recentEvents = recentEvents;
        }
    }

    private static final java.util.concurrent.ConcurrentHashMap<String, Boolean> USER_WAS_ONLINE =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.ConcurrentHashMap<String, Long> LAST_OFFLINE_EXPIRES =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.ConcurrentHashMap<String, Long> LAST_PERSISTED_SEEN =
            new java.util.concurrent.ConcurrentHashMap<>();

    public static ActivityLogEntry getLatestUserActivitySync(int account, long userId) {
        if (userId <= 0) return null;
        try {
            SQLiteDatabase db = getInstance().getReadableDatabase();
            try (Cursor c = db.rawQuery(
                    "SELECT id, account, event_type, peer_id, peer_name, detail, event_time, recorded_at FROM activity_log " +
                            "WHERE account=? AND peer_id=? AND event_type IN ('online','offline') ORDER BY recorded_at DESC LIMIT 1",
                    new String[]{String.valueOf(account), String.valueOf(userId)})) {
                if (c.moveToFirst()) {
                    return new ActivityLogEntry(
                            c.getLong(0), c.getInt(1), c.getString(2), c.getLong(3),
                            c.getString(4), c.getString(5), c.getLong(6), c.getLong(7));
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    public static UserActivitySummary getUserActivitySummarySync(int account, long userId) {
        if (userId <= 0) return new UserActivitySummary(null, null, java.util.Collections.emptyList());
        ActivityLogEntry lastOnline = null;
        ActivityLogEntry lastOffline = null;
        List<ActivityLogEntry> recent = new ArrayList<>();
        try {
            SQLiteDatabase db = getInstance().getReadableDatabase();
            String[] args = new String[]{String.valueOf(account), String.valueOf(userId)};
            try (Cursor c = db.rawQuery(
                    "SELECT id, account, event_type, peer_id, peer_name, detail, event_time, recorded_at FROM activity_log " +
                            "WHERE account=? AND peer_id=? AND event_type='online' ORDER BY recorded_at DESC LIMIT 1", args)) {
                if (c.moveToFirst()) {
                    lastOnline = new ActivityLogEntry(c.getLong(0), c.getInt(1), c.getString(2), c.getLong(3),
                            c.getString(4), c.getString(5), c.getLong(6), c.getLong(7));
                }
            }
            try (Cursor c = db.rawQuery(
                    "SELECT id, account, event_type, peer_id, peer_name, detail, event_time, recorded_at FROM activity_log " +
                            "WHERE account=? AND peer_id=? AND event_type='offline' ORDER BY recorded_at DESC LIMIT 1", args)) {
                if (c.moveToFirst()) {
                    lastOffline = new ActivityLogEntry(c.getLong(0), c.getInt(1), c.getString(2), c.getLong(3),
                            c.getString(4), c.getString(5), c.getLong(6), c.getLong(7));
                }
            }
            try (Cursor c = db.rawQuery(
                    "SELECT id, account, event_type, peer_id, peer_name, detail, event_time, recorded_at FROM activity_log " +
                            "WHERE account=? AND peer_id=? AND event_type IN ('online','offline') ORDER BY recorded_at DESC LIMIT 6", args)) {
                while (c.moveToNext()) {
                    recent.add(new ActivityLogEntry(c.getLong(0), c.getInt(1), c.getString(2), c.getLong(3),
                            c.getString(4), c.getString(5), c.getLong(6), c.getLong(7)));
                }
            }
        } catch (Throwable ignored) {
        }
        return new UserActivitySummary(lastOnline, lastOffline, recent);
    }

    public static long getApproxLastSeen(int account, long userId) {
        if (userId <= 0) return 0L;
        Long v = LAST_SEEN_APPROX.get(account + ":" + userId);
        return v != null ? v : 0L;
    }

    private static long getServerNowSec(int account) {
        try {
            int t = ConnectionsManager.getInstance(account).getCurrentTime();
            if (t > 1_000_000_000) {
                return t;
            }
        } catch (Throwable ignored) {
        }
        return System.currentTimeMillis() / 1000L;
    }

    public static void recordApproxLastSeen(int account, long userId, long seenSec) {
        if (!PixelGramConfig.saveLastSeenHistory || userId <= 0 || seenSec <= 0) {
            return;
        }
        long serverNow = getServerNowSec(account);
        if (seenSec > serverNow + 60L) {
            seenSec = serverNow;
        }
        final long finalSeenSec = seenSec;
        String key = account + ":" + userId;
        Long prev = LAST_SEEN_APPROX.get(key);
        if (prev != null && finalSeenSec <= prev) {
            return;
        }
        LAST_SEEN_APPROX.put(key, finalSeenSec);
        Long persisted = LAST_PERSISTED_SEEN.get(key);
        if (persisted != null && finalSeenSec - persisted < 15L) {
            return;
        }
        LAST_PERSISTED_SEEN.put(key, finalSeenSec);
        Utilities.globalQueue.postRunnable(() -> {
            try {
                SQLiteDatabase db = getInstance().getWritableDatabase();
                ContentValues cv = new ContentValues(3);
                cv.put("account", account);
                cv.put("user_id", userId);
                cv.put("seen_sec", finalSeenSec);
                db.insertWithOnConflict("last_seen_approx", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
            } catch (Throwable ignored) {
            }
        });
    }

    public static void recordUserStatusAsync(int account, long userId, org.telegram.tlgen.TLGen_UserStatus status) {
        if (!PixelGramConfig.saveLastSeenHistory || userId <= 0 || status == null) {
            return;
        }
        String userKey = account + ":" + userId;
        String type;
        long evSec;
        long serverNow = getServerNowSec(account);
        boolean hiddenExit = false;
        if (status instanceof org.telegram.tlgen.TLGen_UserStatus_userStatusOnline) {
            type = "online";
            evSec = serverNow;
            recordApproxLastSeen(account, userId, evSec);
            Boolean prevOnline = USER_WAS_ONLINE.put(userKey, Boolean.TRUE);
            String dedupKey = account + ":online:" + userId;
            long nowMs = System.currentTimeMillis();
            Long prevMs = LAST_LOGGED_EVENT.get(dedupKey);
            if (Boolean.TRUE.equals(prevOnline) && prevMs != null && Math.abs(nowMs - prevMs) < 90000L) {
                return;
            }
            if (prevOnline == null) {
                LAST_LOGGED_EVENT.put(dedupKey, nowMs);
                final long finalEvSec = evSec;
                final long gen = ACTIVITY_LOG_GEN.get();
                Utilities.globalQueue.postRunnable(() -> {
                    if (ACTIVITY_LOG_GEN.get() != gen) return;
                    ActivityLogEntry previous = getLatestUserActivitySync(account, userId);
                    if (previous != null && "online".equals(previous.eventType)
                            && Math.abs(finalEvSec - previous.eventTimeSec) < 90L) {
                        return;
                    }
                    String name = resolvePeerName(account, userId);
                    String detail = isRu() ? "Зашёл(а) в сеть" : "Entered online";
                    if (ACTIVITY_LOG_GEN.get() != gen) return;
                    insertActivityLog(account, "online", userId, name, detail, finalEvSec);
                });
                return;
            }
            LAST_LOGGED_EVENT.put(dedupKey, nowMs);
        } else if (status instanceof org.telegram.tlgen.TLGen_UserStatus_userStatusOffline) {
            type = "offline";
            evSec = status.expires > 0 ? Math.min(status.expires, serverNow + 60L) : serverNow;
            recordApproxLastSeen(account, userId, evSec);
            USER_WAS_ONLINE.put(userKey, Boolean.FALSE);
            if (status.expires > 0) {
                Long prevExp = LAST_OFFLINE_EXPIRES.put(userKey, evSec);
                if (prevExp != null && prevExp == evSec) {
                    return;
                }
            }
            String dedupKey = account + ":offline:" + userId;
            long nowMs = System.currentTimeMillis();
            Long prevMs = LAST_LOGGED_EVENT.get(dedupKey);
            if (status.expires <= 0 && prevMs != null && Math.abs(nowMs - prevMs) < 15000L) {
                return;
            }
            LAST_LOGGED_EVENT.put(dedupKey, nowMs);
        } else {
            // If user hides exact last seen (recently/last_week/etc.), detect online -> offline exit transition in memory!
            Boolean wasOnline = USER_WAS_ONLINE.put(userKey, Boolean.FALSE);
            if (!Boolean.TRUE.equals(wasOnline)) {
                return;
            }
            type = "offline";
            evSec = serverNow;
            recordApproxLastSeen(account, userId, evSec);
            hiddenExit = true;
            String dedupKey = account + ":offline:" + userId;
            LAST_LOGGED_EVENT.put(dedupKey, System.currentTimeMillis());
        }

        final boolean finalHiddenExit = hiddenExit;
        final long finalEvSec = evSec;
        Utilities.globalQueue.postRunnable(() -> {
            try {
                String name = resolvePeerName(account, userId);
                String detail;
                if ("online".equals(type)) {
                    detail = isRu() ? "Зашёл(а) в сеть" : "Entered online";
                } else if (finalHiddenExit) {
                    detail = isRu() ? "Вышел(а) из сети (скрыто)" : "Left online (hidden)";
                } else {
                    detail = isRu() ? "Вышел(а) из сети" : "Left online";
                }
                insertActivityLog(account, type, userId, name, detail, finalEvSec);
            } catch (Throwable e) {
                FileLog.e(e);
            }
        });
    }

    private static void insertActivityLog(int account, String type, long peerId, String peerName, String detail, long eventSec) {
        try {
            SQLiteDatabase db = getInstance().getWritableDatabase();
            ContentValues cv = new ContentValues(7);
            cv.put("account", account);
            cv.put("event_type", type);
            cv.put("peer_id", peerId);
            cv.put("peer_name", peerName);
            cv.put("detail", detail);
            cv.put("event_time", eventSec);
            cv.put("recorded_at", System.currentTimeMillis());
            db.insert("activity_log", null, cv);
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    public static List<ActivityLogEntry> getActivityLogsSync(String filterType, int limit) {
        return getActivityLogsSync(UserConfig.selectedAccount, filterType, limit);
    }

    public static List<ActivityLogEntry> getActivityLogsSync(int account, String filterType, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 5000));
        List<ActivityLogEntry> out = new ArrayList<>();
        try {
            SQLiteDatabase db = getInstance().getReadableDatabase();
            String sql;
            String[] args = new String[]{String.valueOf(account)};
            if ("read".equals(filterType)) {
                sql = "SELECT id, account, event_type, peer_id, peer_name, detail, event_time, recorded_at FROM activity_log WHERE account=? AND event_type='read' ORDER BY event_time DESC, recorded_at DESC LIMIT " + safeLimit;
            } else if ("online".equals(filterType)) {
                sql = "SELECT id, account, event_type, peer_id, peer_name, detail, event_time, recorded_at FROM activity_log WHERE account=? AND event_type IN ('online','offline') ORDER BY event_time DESC, recorded_at DESC LIMIT " + safeLimit;
            } else {
                sql = "SELECT id, account, event_type, peer_id, peer_name, detail, event_time, recorded_at FROM activity_log WHERE account=? ORDER BY event_time DESC, recorded_at DESC LIMIT " + safeLimit;
            }
            try (Cursor c = db.rawQuery(sql, args)) {
                while (c.moveToNext()) {
                    out.add(new ActivityLogEntry(
                            c.getLong(0), c.getInt(1), c.getString(2), c.getLong(3),
                            c.getString(4), c.getString(5), c.getLong(6), c.getLong(7)
                    ));
                }
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
        return out;
    }

    public static void deleteSpyDbItemSync(String kind, int account, long dialogId, int msgId) {
        deleteSpyDbItemSync(kind, account, dialogId, msgId, -1L, -1L);
    }

    public static void deleteSpyDbItemSync(String kind, int account, long dialogId, int msgId, long editDateSec) {
        deleteSpyDbItemSync(kind, account, dialogId, msgId, editDateSec, -1L);
    }

    public static void deleteSpyDbItemSync(String kind, int account, long dialogId, int msgId, long editDateSec, long revRowId) {
        try {
            SQLiteDatabase db = getInstance().getWritableDatabase();
            String[] args = new String[]{String.valueOf(account), String.valueOf(dialogId), String.valueOf(msgId)};
            if ("deleted".equals(kind)) {
                db.delete("deleted_messages", "account=? AND dialog_id=? AND msg_id=?", args);
                db.delete("deleted_snapshots", "account=? AND dialog_id=? AND msg_id=?", args);
                DELETED_KEYS.remove(makeKey(account, dialogId, msgId));
            } else if ("edited".equals(kind)) {
                if (revRowId > 0) {
                    db.delete("revisions", "id=? AND account=? AND dialog_id=? AND msg_id=?",
                            new String[]{String.valueOf(revRowId), String.valueOf(account), String.valueOf(dialogId), String.valueOf(msgId)});
                    int remain = 0;
                    try (Cursor c = db.rawQuery("SELECT COUNT(*) FROM revisions WHERE account=? AND dialog_id=? AND msg_id=?", args)) {
                        if (c.moveToFirst()) remain = c.getInt(0);
                    }
                    String key = makeKey(account, dialogId, msgId);
                    if (remain > 0) REVISION_COUNTS.put(key, remain);
                    else REVISION_COUNTS.remove(key);
                } else if (editDateSec > 0) {
                    db.delete("revisions", "account=? AND dialog_id=? AND msg_id=? AND edit_date=?",
                            new String[]{String.valueOf(account), String.valueOf(dialogId), String.valueOf(msgId), String.valueOf(editDateSec)});
                    int remain = 0;
                    try (Cursor c = db.rawQuery("SELECT COUNT(*) FROM revisions WHERE account=? AND dialog_id=? AND msg_id=?", args)) {
                        if (c.moveToFirst()) remain = c.getInt(0);
                    }
                    String key = makeKey(account, dialogId, msgId);
                    if (remain > 0) REVISION_COUNTS.put(key, remain);
                    else REVISION_COUNTS.remove(key);
                } else {
                    db.delete("revisions", "account=? AND dialog_id=? AND msg_id=?", args);
                    REVISION_COUNTS.remove(makeKey(account, dialogId, msgId));
                }
            } else if ("ttl".equals(kind)) {
                String savedPath = null;
                try (Cursor c = db.rawQuery("SELECT saved_path FROM secret_media WHERE account=? AND dialog_id=? AND msg_id=?", args)) {
                    if (c.moveToFirst()) {
                        savedPath = c.getString(0);
                    }
                }
                db.delete("secret_media", "account=? AND dialog_id=? AND msg_id=?", args);
                deletePreviewForPath(savedPath);
                safeDeleteMediaFile(savedPath);
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    public static final int CLEAN_MASK_DELETED = 1;
    public static final int CLEAN_MASK_REVISIONS = 2;
    public static final int CLEAN_MASK_TTL = 4;
    public static final int CLEAN_MASK_ACTIVITY = 8;

    public static void clearActivityLogsAsync() {
        clearActivityLogsAsync(UserConfig.selectedAccount);
    }

    public static void clearActivityLogsAsync(int account) {
        ACTIVITY_LOG_GEN.incrementAndGet();
        String userPrefix = account + ":";
        LAST_LOGGED_EVENT.keySet().removeIf(k -> k.startsWith(userPrefix));
        USER_WAS_ONLINE.keySet().removeIf(k -> k.startsWith(userPrefix));
        LAST_OFFLINE_EXPIRES.keySet().removeIf(k -> k.startsWith(userPrefix));
        Utilities.globalQueue.postRunnable(() -> {
            try {
                getInstance().getWritableDatabase().delete("activity_log", "account=?", new String[]{String.valueOf(account)});
            } catch (Throwable e) {
                FileLog.e(e);
            }
        });
    }

    public static int cleanOlderThanSync(int days, int mask) {
        if (days <= 0 || mask == 0) return 0;
        long cutoffMs = System.currentTimeMillis() - (long) days * 86_400_000L;
        long cutoffSec = cutoffMs / 1000L;
        int totalRemoved = 0;
        java.util.ArrayList<String> removedDeletedKeys = new java.util.ArrayList<>();
        java.util.HashMap<String, Integer> removedRevCounts = new java.util.HashMap<>();
        java.util.ArrayList<String> ttlPathsToDelete = new java.util.ArrayList<>();
        SQLiteDatabase db = null;
        boolean committed = false;
        try {
            db = getInstance().getWritableDatabase();
            db.beginTransaction();
            if ((mask & CLEAN_MASK_DELETED) != 0) {
                try (Cursor c = db.rawQuery("SELECT account, dialog_id, msg_id FROM deleted_messages WHERE deleted_at < ?",
                        new String[]{String.valueOf(cutoffSec)})) {
                    while (c.moveToNext()) {
                        removedDeletedKeys.add(makeKey(c.getInt(0), c.getLong(1), c.getInt(2)));
                    }
                }
                db.execSQL("DELETE FROM deleted_snapshots WHERE EXISTS (SELECT 1 FROM deleted_messages dm " +
                        "WHERE dm.account=deleted_snapshots.account AND dm.dialog_id=deleted_snapshots.dialog_id " +
                        "AND dm.msg_id=deleted_snapshots.msg_id AND dm.deleted_at < ?)", new Object[]{cutoffSec});
                int d = db.delete("deleted_messages", "deleted_at < ?", new String[]{String.valueOf(cutoffSec)});
                totalRemoved += d;
            }
            if ((mask & CLEAN_MASK_REVISIONS) != 0) {
                try (Cursor c = db.rawQuery("SELECT account, dialog_id, msg_id, COUNT(*) FROM revisions WHERE COALESCE(NULLIF(captured_at, 0), edit_date) < ? GROUP BY account, dialog_id, msg_id",
                        new String[]{String.valueOf(cutoffSec)})) {
                    while (c.moveToNext()) {
                        removedRevCounts.put(makeKey(c.getInt(0), c.getLong(1), c.getInt(2)), c.getInt(3));
                    }
                }
                totalRemoved += db.delete("revisions", "COALESCE(NULLIF(captured_at, 0), edit_date) < ?", new String[]{String.valueOf(cutoffSec)});
            }
            if ((mask & CLEAN_MASK_TTL) != 0) {
                try (Cursor c = db.rawQuery("SELECT saved_path FROM secret_media WHERE captured_at < ?", new String[]{String.valueOf(cutoffMs)})) {
                    while (c.moveToNext()) {
                        String sp = c.getString(0);
                        if (!TextUtils.isEmpty(sp)) ttlPathsToDelete.add(sp);
                    }
                }
                totalRemoved += db.delete("secret_media", "captured_at < ?", new String[]{String.valueOf(cutoffMs)});
            }
            if ((mask & CLEAN_MASK_ACTIVITY) != 0) {
                totalRemoved += db.delete("activity_log", "recorded_at < ?", new String[]{String.valueOf(cutoffMs)});
            }
            db.setTransactionSuccessful();
            committed = true;
        } catch (Throwable e) {
            FileLog.e(e);
        } finally {
            if (db != null) {
                try {
                    db.endTransaction();
                } catch (Throwable ignore) {}
            }
        }
        if (committed) {
            for (String sp : ttlPathsToDelete) {
                deletePreviewForPath(sp);
                safeDeleteMediaFile(sp);
            }
            if (!removedDeletedKeys.isEmpty()) {
                DELETED_KEYS.removeAll(removedDeletedKeys);
            }
            if (!removedRevCounts.isEmpty()) {
                for (java.util.Map.Entry<String, Integer> entry : removedRevCounts.entrySet()) {
                    final int removed = entry.getValue();
                    REVISION_COUNTS.computeIfPresent(entry.getKey(), (k, cur) -> cur > removed ? cur - removed : null);
                }
            }
        }
        return totalRemoved;
    }

    public static void runAutoCleanAsync() {
        final int days = PixelGramConfig.spyAutoCleanDays;
        final int mask = PixelGramConfig.spyAutoCleanMask;
        if (days <= 0 || mask == 0) return;
        Utilities.globalQueue.postRunnable(() -> {
            cleanOlderThanSync(days, mask);
            cleanupPreviewDir(3600_000L);
            try {
                Context ctx = ApplicationLoader.applicationContext;
                if (ctx != null && ctx.getCacheDir() != null) {
                    long cutoff = System.currentTimeMillis() - 3600_000L;
                    File[] cacheFiles = ctx.getCacheDir().listFiles();
                    if (cacheFiles != null) {
                        for (File cf : cacheFiles) {
                            if (cf.isFile() && cf.getName().startsWith("pg_forward_ttl_") && cf.lastModified() < cutoff) {
                                cf.delete();
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        });
    }

    public static final class SpyDbItem {
        public final String kind; // "deleted", "edited", "ttl"
        public final int account;
        public final long dialogId;
        public final int msgId;
        public final String peerName;
        public final String text;
        public final String savedPath;
        public final long timestampSec;
        public final boolean isOut;
        public final long rowId;

        public SpyDbItem(String kind, int account, long dialogId, int msgId, String peerName, String text, String savedPath, long timestampSec) {
            this(kind, account, dialogId, msgId, peerName, text, savedPath, timestampSec, false, -1L);
        }

        public SpyDbItem(String kind, int account, long dialogId, int msgId, String peerName, String text, String savedPath, long timestampSec, boolean isOut) {
            this(kind, account, dialogId, msgId, peerName, text, savedPath, timestampSec, isOut, -1L);
        }

        public SpyDbItem(String kind, int account, long dialogId, int msgId, String peerName, String text, String savedPath, long timestampSec, boolean isOut, long rowId) {
            this.kind = kind;
            this.account = account;
            this.dialogId = dialogId;
            this.msgId = msgId;
            this.peerName = peerName != null ? peerName : "";
            this.text = text != null ? text : "";
            this.savedPath = savedPath != null ? savedPath : "";
            this.timestampSec = timestampSec;
            this.isOut = isOut;
            this.rowId = rowId;
        }
    }

    private static long normalizeSec(long ts) {
        return ts > 10_000_000_000L ? ts / 1000L : ts;
    }

    private static String describeMessageMedia(TLRPC.Message msg) {
        if (msg == null || msg.media == null
                || msg.media instanceof TLRPC.TL_messageMediaEmpty
                || msg.media instanceof TLRPC.TL_messageMediaUnsupported
                || msg.media instanceof TLRPC.TL_messageMediaWebPage) {
            return "";
        }
        if (msg.media instanceof TLRPC.TL_messageMediaPhoto) {
            return "[Фото]";
        }
        if (msg.media instanceof TLRPC.TL_messageMediaDocument) {
            if (MessageObject.isRoundVideoMessage(msg)) return "[Видеосообщение (кружок)]";
            if (MessageObject.isVoiceMessage(msg)) return "[Голосовое сообщение]";
            if (MessageObject.isStickerMessage(msg)) return "[Стикер]";
            if (MessageObject.isGifMessage(msg)) return "[GIF]";
            if (MessageObject.isVideoMessage(msg)) return "[Видео]";
            String name = FileLoader.getDocumentFileName(msg.media.document);
            return TextUtils.isEmpty(name) ? "[Файл]" : "[Файл: " + name + "]";
        }
        if (msg.media instanceof TLRPC.TL_messageMediaGeo || msg.media instanceof TLRPC.TL_messageMediaGeoLive) {
            return "[Геолокация]";
        }
        if (msg.media instanceof TLRPC.TL_messageMediaContact) {
            return "[Контакт]";
        }
        if (msg.media instanceof TLRPC.TL_messageMediaPoll) {
            return "[Опрос]";
        }
        if (msg.media instanceof TLRPC.TL_messageMediaDice) {
            return "[Эмодзи / Кубик]";
        }
        return "[Медиа / Вложение]";
    }

    private static String resolveCachedMediaPath(int account, TLRPC.Message msg) {
        if (msg == null || msg.media == null) return "";
        try {
            File f = FileLoader.getInstance(account).getPathToMessage(msg);
            if (f != null && f.exists() && f.length() > 0) {
                return f.getAbsolutePath();
            }
            if (msg.media instanceof TLRPC.TL_messageMediaPhoto && msg.media.photo != null && msg.media.photo.sizes != null) {
                TLRPC.PhotoSize ps = FileLoader.getClosestPhotoSizeWithSize(msg.media.photo.sizes, AndroidUtilities.getPhotoSize());
                if (ps != null) {
                    File pf = FileLoader.getInstance(account).getPathToAttach(ps, true);
                    if (pf != null && pf.exists() && pf.length() > 0) {
                        return pf.getAbsolutePath();
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    public static MessageObject getMessageObjectSync(int account, long dialogId, int msgId, String fallbackPath, long dateSec) {
        try {
            if (dialogId != 0 && msgId > 0) {
                TLRPC.Message msg = MessagesStorage.getInstance(account).getMessage(dialogId, msgId);
                if (msg != null && msg.media != null) {
                    return new MessageObject(account, msg, false, true);
                }
            }
            if (!TextUtils.isEmpty(fallbackPath)) {
                File f = new File(fallbackPath);
                if (f.exists() && f.length() > 0 && !fallbackPath.endsWith(".mp4") && !fallbackPath.endsWith(".ogg")) {
                    android.graphics.BitmapFactory.Options opts = new android.graphics.BitmapFactory.Options();
                    opts.inJustDecodeBounds = true;
                    android.graphics.BitmapFactory.decodeFile(fallbackPath, opts);
                    int w = Math.max(1, opts.outWidth);
                    int h = Math.max(1, opts.outHeight);

                    TLRPC.TL_message m = new TLRPC.TL_message();
                    m.id = msgId > 0 ? msgId : 1;
                    m.dialog_id = dialogId;
                    m.date = (int) (dateSec > 0 ? dateSec : (System.currentTimeMillis() / 1000L));
                    m.attachPath = fallbackPath;
                    m.message = "";
                    m.peer_id = MessagesController.getInstance(account).getPeer(dialogId);
                    m.from_id = m.peer_id;
                    TLRPC.TL_messageMediaPhoto media = new TLRPC.TL_messageMediaPhoto();
                    TLRPC.TL_photo photo = new TLRPC.TL_photo();
                    photo.id = m.id;
                    photo.date = m.date;
                    TLRPC.TL_photoSize ps = new TLRPC.TL_photoSize();
                    ps.type = "y";
                    ps.w = w;
                    ps.h = h;
                    ps.size = (int) f.length();
                    ps.location = new TLRPC.TL_fileLocationUnavailable();
                    photo.sizes.add(ps);
                    media.photo = photo;
                    m.media = media;
                    return new MessageObject(account, m, false, true);
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public static List<SpyDbItem> getSpyDatabaseItemsSync(int account, Long dialogId, String filterType, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 2000));
        String scope = dialogId == null ? " WHERE account=?" : " WHERE account=? AND dialog_id=?";
        String[] params = dialogId == null ? new String[]{String.valueOf(account)}
                : new String[]{String.valueOf(account), String.valueOf(dialogId)};
        List<SpyDbItem> out = new ArrayList<>();
        try {
            SQLiteDatabase db = getInstance().getReadableDatabase();
            MessagesStorage storage = null;
            try {
                storage = MessagesStorage.getInstance(account);
            } catch (Throwable ignored) {
            }
            boolean wantDeleted = "all".equals(filterType) || "deleted".equals(filterType);
            boolean wantEdited = "all".equals(filterType) || "edited".equals(filterType);
            boolean wantTtl = "all".equals(filterType) || "ttl".equals(filterType);

            if (wantDeleted) {
                java.util.HashMap<String, Object[]> snapCache = new java.util.HashMap<>();
                try (Cursor sc = db.rawQuery("SELECT account, dialog_id, msg_id, sender_name, date_sec, text, is_out FROM deleted_snapshots" + scope, params)) {
                    while (sc.moveToNext()) {
                        snapCache.put(makeKey(sc.getInt(0), sc.getLong(1), sc.getInt(2)),
                                new Object[]{sc.getString(3), sc.getLong(4), sc.getString(5), !sc.isNull(6) && sc.getInt(6) == 1});
                    }
                }
                try (Cursor c = db.rawQuery("SELECT account, dialog_id, msg_id, deleted_at FROM deleted_messages" + scope + " ORDER BY deleted_at DESC LIMIT " + safeLimit, params)) {
                    while (c.moveToNext()) {
                        int acc = c.getInt(0);
                        long did = c.getLong(1);
                        int mid = c.getInt(2);
                        long delSec = normalizeSec(c.getLong(3));
                        String peer = resolvePeerName(acc, did);
                        String text = "";
                        String savedPath = "";
                        boolean isOut = false;
                        if (storage != null && acc == account && did != 0) {
                            try {
                                TLRPC.Message msg = storage.getMessage(did, mid);
                                if (msg != null) {
                                    isOut = msg.out;
                                    String mediaTag = describeMessageMedia(msg);
                                    if (!TextUtils.isEmpty(msg.message) && !TextUtils.isEmpty(mediaTag)) {
                                        text = mediaTag + " " + msg.message;
                                    } else if (!TextUtils.isEmpty(msg.message)) {
                                        text = msg.message;
                                    } else if (!TextUtils.isEmpty(mediaTag)) {
                                        text = mediaTag;
                                    }
                                    savedPath = resolveCachedMediaPath(acc, msg);
                                    if (delSec <= 0 && msg.date > 0) delSec = msg.date;
                                }
                            } catch (Throwable ignored) {
                            }
                        }
                        if (TextUtils.isEmpty(text)) {
                            Object[] snap = snapCache.get(makeKey(acc, did, mid));
                            if (snap != null) {
                                String snapSender = (String) snap[0];
                                if (!TextUtils.isEmpty(snapSender) && peer.startsWith("ID ")) {
                                    peer = snapSender;
                                }
                                if (delSec <= 0) delSec = normalizeSec((Long) snap[1]);
                                text = PixelGramCrypto.decrypt((String) snap[2]);
                                if (!isOut && Boolean.TRUE.equals(snap[3])) {
                                    isOut = true;
                                }
                            }
                        }
                        if (TextUtils.isEmpty(text)) {
                            boolean ru = org.pixelgram.ui.PixelGramUiHelper.isRu();
                            text = ru
                                    ? ("💬 Сообщение #" + mid + " (удалено до сохранения текста)")
                                    : ("💬 Message #" + mid + " (deleted before text snapshot)");
                        }
                        out.add(new SpyDbItem("deleted", acc, did, mid, peer, text, savedPath, delSec, isOut));
                    }
                }
            }

            if (wantEdited) {
                try (Cursor c = db.rawQuery("SELECT id, account, dialog_id, msg_id, edit_date, text, is_out FROM revisions" + scope + " ORDER BY id DESC LIMIT " + safeLimit, params)) {
                    while (c.moveToNext()) {
                        long revId = c.getLong(0);
                        int acc = c.getInt(1);
                        long did = c.getLong(2);
                        int mid = c.getInt(3);
                        long editSec = normalizeSec(c.getLong(4));
                        String text = PixelGramCrypto.decrypt(c.getString(5));
                        int outFlag = c.isNull(6) ? -1 : c.getInt(6);
                        boolean isOut = outFlag == 1;
                        if (outFlag == -1 && storage != null && acc == account && did != 0) {
                            try {
                                TLRPC.Message msg = storage.getMessage(did, mid);
                                if (msg != null) {
                                    isOut = msg.out;
                                }
                            } catch (Throwable ignored) {
                            }
                        }
                        String peer = resolvePeerName(acc, did);
                        out.add(new SpyDbItem("edited", acc, did, mid, peer, text, "", editSec, isOut, revId));
                    }
                }
            }

            if (wantTtl) {
                try (Cursor c = db.rawQuery("SELECT account, dialog_id, msg_id, sender_name, media_type, ttl_seconds, saved_path, captured_at FROM secret_media" + scope + " ORDER BY captured_at DESC LIMIT " + safeLimit, params)) {
                    while (c.moveToNext()) {
                        int acc = c.getInt(0);
                        long did = c.getLong(1);
                        int mid = c.getInt(2);
                        String sender = c.getString(3);
                        String mediaType = c.getString(4);
                        int ttl = c.getInt(5);
                        String path = c.getString(6);
                        long capSec = normalizeSec(c.getLong(7));
                        String peer = !TextUtils.isEmpty(sender) ? sender : resolvePeerName(acc, did);
                        String desc = mediaType + " • TTL " + ttl + "s";
                        out.add(new SpyDbItem("ttl", acc, did, mid, peer, desc, path, capSec));
                    }
                }
            }

            java.util.Collections.sort(out, (a, b) -> Long.compare(b.timestampSec, a.timestampSec));
            if (out.size() > safeLimit) {
                return new ArrayList<>(out.subList(0, safeLimit));
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
        return out;
    }

    private static String resolvePeerName(int account, long dialogId) {
        try {
            if (dialogId > 0) {
                org.telegram.tlgen.TLGen_User u = MessagesController.getInstance(account).getUser(dialogId);
                if (u != null) return UserObject.getUserName(u);
            } else if (dialogId < 0) {
                org.telegram.tlgen.TLGen_Chat c = MessagesController.getInstance(account).getChat(-dialogId);
                if (c != null && !TextUtils.isEmpty(c.title)) return c.title;
            }
        } catch (Throwable ignored) {
        }
        return "ID " + dialogId;
    }

    private static boolean isRu() {
        try {
            return "ru".equalsIgnoreCase(LocaleController.getInstance().getCurrentLocale().getLanguage());
        } catch (Throwable e) {
            return "ru".equalsIgnoreCase(Locale.getDefault().getLanguage());
        }
    }
}
