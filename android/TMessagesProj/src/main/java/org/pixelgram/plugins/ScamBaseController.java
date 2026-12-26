package org.pixelgram.plugins;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Native port of scam_base_writer.plugin ("Скам метка из реестра GiD").
 * Parses @GID_ScamBase channel history for scammer Telegram IDs and caches them locally.
 */
public final class ScamBaseController {

    public static final String CHANNEL_USERNAME = "GID_ScamBase";
    public static final String CHANNEL_LINK = "https://t.me/GID_ScamBase";
    private static final String PREFS_NAME = "pixelgram_scam_base";
    private static final long UPDATE_INTERVAL_MS = 30L * 24L * 60L * 60L * 1000L;
    private static final Pattern ID_PATTERN = Pattern.compile("(?<![A-Za-zА-Яа-яЁё])ID\\s+(\\d{6,12})\\b");

    private static final Set<Long> SCAM_IDS = ConcurrentHashMap.newKeySet();
    private static volatile boolean cacheLoaded = false;
    private static final java.util.concurrent.atomic.AtomicBoolean loading = new java.util.concurrent.atomic.AtomicBoolean(false);

    private ScamBaseController() {
    }

    private static SharedPreferences getPrefs() {
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) return null;
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    private static synchronized void loadCacheIfNeeded() {
        if (cacheLoaded) return;
        cacheLoaded = true;
        SharedPreferences p = getPrefs();
        if (p == null) return;
        Set<String> raw = p.getStringSet("scam_user_ids", null);
        if (raw != null) {
            for (String s : raw) {
                try {
                    long uid = Long.parseLong(s);
                    if (uid > 0) SCAM_IDS.add(uid);
                } catch (Throwable ignored) {
                }
            }
        }
    }

    public static boolean isScammer(long userId) {
        if (userId <= 0) {
            return false;
        }
        // Avoid duplicate profile rows when the real Python scam_base_writer plugin is active
        try {
            com.exteragram.messenger.plugins.Plugin pyScam =
                    com.exteragram.messenger.plugins.PluginsController.getInstance().getPlugins().get("scam_base_writer");
            if (pyScam != null && pyScam.isEnabled()) {
                return false;
            }
        } catch (Throwable ignored) {
        }
        if (!PixelGramPluginEngine.isEnabled("scam_base_writer")) {
            return false;
        }
        loadCacheIfNeeded();
        return SCAM_IDS.contains(userId);
    }

    public static int getIdsCount() {
        loadCacheIfNeeded();
        if (!SCAM_IDS.isEmpty()) return SCAM_IDS.size();
        SharedPreferences p = getPrefs();
        return p != null ? p.getInt("ids_count", 0) : 0;
    }

    public static long getLastUpdateMs() {
        SharedPreferences p = getPrefs();
        return p != null ? p.getLong("last_update", 0L) : 0L;
    }

    public static void ensureLoaded(int account) {
        if (!PixelGramPluginEngine.isEnabled("scam_base_writer")) {
            return;
        }
        loadCacheIfNeeded();
        long last = getLastUpdateMs();
        if (SCAM_IDS.isEmpty() || (System.currentTimeMillis() - last > UPDATE_INTERVAL_MS)) {
            refreshAsync(account, null);
        }
    }

    public static void refreshAsync(int account, Runnable onDone) {
        if (!loading.compareAndSet(false, true)) return;

        try {
            TLRPC.TL_contacts_resolveUsername req = new TLRPC.TL_contacts_resolveUsername();
            req.username = CHANNEL_USERNAME;
            ConnectionsManager.getInstance(account).sendRequest(req, (response, error) -> {
                if (error != null || !(response instanceof TLRPC.TL_contacts_resolvedPeer)) {
                    loading.set(false);
                    if (onDone != null) AndroidUtilities.runOnUIThread(onDone);
                    return;
                }
                TLRPC.TL_contacts_resolvedPeer res = (TLRPC.TL_contacts_resolvedPeer) response;
                if (res.chats == null || res.chats.isEmpty()) {
                    loading.set(false);
                    if (onDone != null) AndroidUtilities.runOnUIThread(onDone);
                    return;
                }
                TLRPC.Chat chat = res.chats.get(0);
                if (chat == null || !org.telegram.messenger.ChatObject.isChannel(chat)) {
                    loading.set(false);
                    if (onDone != null) AndroidUtilities.runOnUIThread(onDone);
                    return;
                }
                Set<Long> collected = new HashSet<>();
                loadBatch(account, chat.id, chat.access_hash, 0, 0, collected, onDone);
            });
        } catch (Throwable t) {
            loading.set(false);
            if (onDone != null) AndroidUtilities.runOnUIThread(onDone);
        }
    }

    private static final int MAX_PAGES = 200;

    private static void loadBatch(int account, long channelId, long accessHash, int offsetId, int page, Set<Long> collected, Runnable onDone) {
        TLRPC.TL_messages_getHistory req = new TLRPC.TL_messages_getHistory();
        TLRPC.TL_inputPeerChannel peer = new TLRPC.TL_inputPeerChannel();
        peer.channel_id = channelId;
        peer.access_hash = accessHash;
        req.peer = peer;
        req.offset_id = offsetId;
        req.limit = 100;

        ConnectionsManager.getInstance(account).sendRequest(req, (response, error) -> {
            if (error != null || !(response instanceof TLRPC.messages_Messages)) {
                finishLoading(collected, onDone);
                return;
            }
            TLRPC.messages_Messages msgs = (TLRPC.messages_Messages) response;
            if (msgs.messages == null || msgs.messages.isEmpty()) {
                finishLoading(collected, onDone);
                return;
            }
            int count = msgs.messages.size();
            int minId = 0;
            for (int i = 0; i < count; i++) {
                TLRPC.Message m = msgs.messages.get(i);
                if (m != null) {
                    if (!TextUtils.isEmpty(m.message)) {
                        Matcher matcher = ID_PATTERN.matcher(m.message);
                        while (matcher.find()) {
                            try {
                                long uid = Long.parseLong(matcher.group(1));
                                if (uid > 0) collected.add(uid);
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                    if (m.id > 0 && (minId == 0 || m.id < minId)) {
                        minId = m.id;
                    }
                }
            }
            if (minId > 0 && count >= 100 && page < MAX_PAGES && collected.size() < 200000) {
                final int nextOffset = minId;
                final int nextPage = page + 1;
                AndroidUtilities.runOnUIThread(() -> loadBatch(account, channelId, accessHash, nextOffset, nextPage, collected, onDone), 300);
            } else {
                finishLoading(collected, onDone);
            }
        });
    }

    private static void finishLoading(Set<Long> collected, Runnable onDone) {
        loading.set(false);
        if (!collected.isEmpty() && (SCAM_IDS.isEmpty() || collected.size() >= SCAM_IDS.size() / 2)) {
            SCAM_IDS.clear();
            SCAM_IDS.addAll(collected);
            cacheLoaded = true;
            SharedPreferences p = getPrefs();
            if (p != null) {
                Set<String> strSet = new HashSet<>(collected.size());
                for (Long id : collected) {
                    strSet.add(String.valueOf(id));
                }
                p.edit()
                        .putStringSet("scam_user_ids", strSet)
                        .putLong("last_update", System.currentTimeMillis())
                        .putInt("ids_count", collected.size())
                        .apply();
            }
        }
        if (onDone != null) {
            AndroidUtilities.runOnUIThread(onDone);
        }
    }
}
