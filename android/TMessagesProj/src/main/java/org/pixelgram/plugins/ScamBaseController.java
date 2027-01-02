package org.pixelgram.plugins;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import org.pixelgram.PixelGramConfig;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.ChatObject;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Multi-registry public Telegram scam database controller.
 * Supported open Telegram channels:
 * - @GID_ScamBase ("Скам База | GID | Мошенники")
 * - @baza_scamoeda ("База Скамоеда")
 * - @baza_GSNS ("База Мошенников | Гарант Сервис | GSNS")
 * Parses numeric Telegram IDs from channel history and caches them locally per registry.
 */
public final class ScamBaseController {

    public static final String CHANNEL_USERNAME = "GID_ScamBase";
    public static final String CHANNEL_LINK = "https://t.me/GID_ScamBase";

    private static final String PREFS_NAME = "pixelgram_scam_base";
    private static final long UPDATE_INTERVAL_MS = 30L * 24L * 60L * 60L * 1000L;
    private static final Pattern ID_PATTERN = Pattern.compile(
            "(?<![A-Za-zА-Яа-яЁё])(?:#?ID|айди)\\s*[:—–\\-]?\\s*(\\d{6,12})\\b",
            Pattern.CASE_INSENSITIVE
    );

    public static final class Registry {
        public final String key;
        public final String title;
        public final String username;
        public final String link;
        public final int maxPages;
        public final boolean isExtra;
        final Set<Long> ids = ConcurrentHashMap.newKeySet();

        Registry(String key, String title, String username, int maxPages, boolean isExtra) {
            this.key = key;
            this.title = title;
            this.username = username;
            this.link = "https://t.me/" + username;
            this.maxPages = maxPages;
            this.isExtra = isExtra;
        }
    }

    private static final Registry REG_GID = new Registry("gid", "GiD", "GID_ScamBase", 1200, false);
    private static final Registry REG_SCAMOED = new Registry("scamoed", "Скамоед", "baza_scamoeda", 30, true);
    private static final Registry REG_GSNS = new Registry("gsns", "GSNS", "baza_GSNS", 30, true);
    private static final Registry[] REGISTRIES = {REG_GID, REG_SCAMOED, REG_GSNS};

    private static volatile boolean cacheLoaded = false;
    private static final AtomicBoolean loading = new AtomicBoolean(false);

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
        // Legacy key migration for GiD
        loadSet(p, "ids_gid", REG_GID.ids);
        if (REG_GID.ids.isEmpty()) {
            loadSet(p, "scam_user_ids", REG_GID.ids);
        }
        loadSet(p, "ids_scamoed", REG_SCAMOED.ids);
        loadSet(p, "ids_gsns", REG_GSNS.ids);
    }

    private static void loadSet(SharedPreferences p, String key, Set<Long> target) {
        Set<String> raw = p.getStringSet(key, null);
        if (raw == null) return;
        for (String s : raw) {
            try {
                long uid = Long.parseLong(s);
                if (uid > 0) target.add(uid);
            } catch (Throwable ignored) {
            }
        }
    }

    public static boolean isGidEnabled() {
        try {
            com.exteragram.messenger.plugins.Plugin pyScam =
                    com.exteragram.messenger.plugins.PluginsController.getInstance().getPlugins().get("scam_base_writer");
            if (pyScam != null && pyScam.isEnabled()) {
                return false;
            }
        } catch (Throwable ignored) {
        }
        return PixelGramConfig.gidScamBaseEnabled;
    }

    public static boolean hasAnyEnabled() {
        return isGidEnabled() || PixelGramConfig.extraScamBasesEnabled;
    }

    private static boolean isRegistryEnabled(Registry reg) {
        if (reg.isExtra) {
            return PixelGramConfig.extraScamBasesEnabled;
        }
        return isGidEnabled();
    }

    public static boolean isScammer(long userId) {
        if (userId <= 0) return false;
        loadCacheIfNeeded();
        for (Registry reg : REGISTRIES) {
            if (isRegistryEnabled(reg) && reg.ids.contains(userId)) {
                return true;
            }
        }
        return false;
    }

    public static String getMatchSummary(long userId) {
        if (userId <= 0) return null;
        loadCacheIfNeeded();
        List<String> matched = new ArrayList<>();
        for (Registry reg : REGISTRIES) {
            if (isRegistryEnabled(reg) && reg.ids.contains(userId)) {
                matched.add(reg.title);
            }
        }
        if (matched.isEmpty()) return null;
        return TextUtils.join(", ", matched);
    }

    public static String getMatchLink(long userId) {
        if (userId > 0) {
            loadCacheIfNeeded();
            for (Registry reg : REGISTRIES) {
                if (isRegistryEnabled(reg) && reg.ids.contains(userId)) {
                    return reg.link;
                }
            }
        }
        return CHANNEL_LINK;
    }

    public static int getIdsCount() {
        loadCacheIfNeeded();
        Set<Long> unique = new HashSet<>();
        for (Registry reg : REGISTRIES) {
            if (isRegistryEnabled(reg)) {
                unique.addAll(reg.ids);
            }
        }
        return unique.size();
    }

    public static int getGidCount() {
        loadCacheIfNeeded();
        return REG_GID.ids.size();
    }

    public static int getScamoedCount() {
        loadCacheIfNeeded();
        return REG_SCAMOED.ids.size();
    }

    public static int getGsnsCount() {
        loadCacheIfNeeded();
        return REG_GSNS.ids.size();
    }

    public static String getSourceCountsSummary() {
        loadCacheIfNeeded();
        return "GiD: " + REG_GID.ids.size()
                + " · Скамоед: " + REG_SCAMOED.ids.size()
                + " · GSNS: " + REG_GSNS.ids.size();
    }

    public static long getLastUpdateMs() {
        SharedPreferences p = getPrefs();
        if (p == null) return 0L;
        long best = p.getLong("last_update", 0L);
        for (Registry reg : REGISTRIES) {
            long ts = p.getLong("last_update_" + reg.key, 0L);
            if (ts > best) best = ts;
        }
        return best;
    }

    public static void ensureLoaded(int account) {
        loadCacheIfNeeded();
        SharedPreferences p = getPrefs();
        long now = System.currentTimeMillis();
        boolean needRefresh = false;
        for (Registry reg : REGISTRIES) {
            if (!isRegistryEnabled(reg)) continue;
            long last = p != null ? p.getLong("last_update_" + reg.key, 0L) : 0L;
            if (!reg.isExtra && last == 0L && p != null) {
                last = p.getLong("last_update", 0L);
            }
            if (reg.ids.isEmpty() || (now - last > UPDATE_INTERVAL_MS)) {
                needRefresh = true;
                break;
            }
        }
        if (needRefresh) {
            refreshAllAsync(account, PixelGramConfig.extraScamBasesEnabled, null);
        }
    }

    public static void refreshAsync(int account, Runnable onDone) {
        refreshAllAsync(account, PixelGramConfig.extraScamBasesEnabled, onDone);
    }

    public static void refreshAllAsync(int account, boolean includeExtra, Runnable onDone) {
        if (!loading.compareAndSet(false, true)) return;
        loadCacheIfNeeded();
        List<Registry> queue = new ArrayList<>();
        if (isGidEnabled()) {
            queue.add(REG_GID);
        }
        if (includeExtra) {
            queue.add(REG_SCAMOED);
            queue.add(REG_GSNS);
        }
        if (queue.isEmpty()) {
            loading.set(false);
            if (onDone != null) AndroidUtilities.runOnUIThread(onDone);
            return;
        }
        fetchNextRegistry(account, queue, 0, onDone);
    }

    private static void fetchNextRegistry(int account, List<Registry> queue, int index, Runnable onDone) {
        if (index >= queue.size()) {
            loading.set(false);
            if (onDone != null) AndroidUtilities.runOnUIThread(onDone);
            return;
        }
        Registry reg = queue.get(index);
        try {
            org.telegram.tlgen.TLMethod_contacts_resolveUsername req = new org.telegram.tlgen.TLMethod_contacts_resolveUsername();
            req.username = reg.username;
            ConnectionsManager.getInstance(account).sendRequest(req, (response, error) -> {
                if (error != null || !(response instanceof org.telegram.tlgen.TLGen_contacts_ResolvedPeer)) {
                    AndroidUtilities.runOnUIThread(() -> fetchNextRegistry(account, queue, index + 1, onDone), 250);
                    return;
                }
                org.telegram.tlgen.TLGen_contacts_ResolvedPeer res = (org.telegram.tlgen.TLGen_contacts_ResolvedPeer) response;
                if (res.chats == null || res.chats.isEmpty()) {
                    AndroidUtilities.runOnUIThread(() -> fetchNextRegistry(account, queue, index + 1, onDone), 250);
                    return;
                }
                org.telegram.tlgen.TLGen_Chat chat = res.chats.get(0);
                if (chat == null || !ChatObject.isChannel(chat)) {
                    AndroidUtilities.runOnUIThread(() -> fetchNextRegistry(account, queue, index + 1, onDone), 250);
                    return;
                }
                Set<Long> collected = new HashSet<>();
                loadBatch(account, reg, chat.id, chat.access_hash, 0, 0, collected,
                        () -> AndroidUtilities.runOnUIThread(() -> fetchNextRegistry(account, queue, index + 1, onDone), 300));
            });
        } catch (Throwable t) {
            AndroidUtilities.runOnUIThread(() -> fetchNextRegistry(account, queue, index + 1, onDone), 250);
        }
    }

    private static void loadBatch(int account, Registry reg, long channelId, long accessHash,
                                  int offsetId, int page, Set<Long> collected, Runnable onRegistryDone) {
        org.telegram.tlgen.TLMethod_messages_getHistory req = new org.telegram.tlgen.TLMethod_messages_getHistory();
        org.telegram.tlgen.TLGen_InputPeer_inputPeerChannel peer = new org.telegram.tlgen.TLGen_InputPeer_inputPeerChannel();
        peer.channel_id = channelId;
        peer.access_hash = accessHash;
        req.peer = peer;
        req.offset_id = offsetId;
        req.limit = 100;

        ConnectionsManager.getInstance(account).sendRequest(req, (response, error) -> {
            if (error != null || !(response instanceof org.telegram.tlgen.TLGen_messages_Messages)) {
                finishRegistry(reg, collected, onRegistryDone);
                return;
            }
            org.telegram.tlgen.TLGen_messages_Messages msgs = (org.telegram.tlgen.TLGen_messages_Messages) response;
            if (msgs.messages == null || msgs.messages.isEmpty()) {
                finishRegistry(reg, collected, onRegistryDone);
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
            if (minId > 0 && count >= 100 && page < reg.maxPages && collected.size() < 500000) {
                final int nextOffset = minId;
                final int nextPage = page + 1;
                AndroidUtilities.runOnUIThread(
                        () -> loadBatch(account, reg, channelId, accessHash, nextOffset, nextPage, collected, onRegistryDone),
                        220
                );
            } else {
                finishRegistry(reg, collected, onRegistryDone);
            }
        });
    }

    private static void finishRegistry(Registry reg, Set<Long> collected, Runnable onRegistryDone) {
        if (!collected.isEmpty() && (reg.ids.isEmpty() || collected.size() >= reg.ids.size() / 2)) {
            reg.ids.clear();
            reg.ids.addAll(collected);
            cacheLoaded = true;
            SharedPreferences p = getPrefs();
            if (p != null) {
                Set<String> strSet = new HashSet<>(collected.size());
                for (Long id : collected) {
                    strSet.add(String.valueOf(id));
                }
                SharedPreferences.Editor ed = p.edit()
                        .putStringSet("ids_" + reg.key, strSet)
                        .putLong("last_update_" + reg.key, System.currentTimeMillis())
                        .putInt("ids_count_" + reg.key, collected.size());
                if (reg == REG_GID) {
                    ed.putStringSet("scam_user_ids", strSet)
                            .putLong("last_update", System.currentTimeMillis())
                            .putInt("ids_count", collected.size());
                }
                ed.apply();
            }
        }
        if (onRegistryDone != null) {
            onRegistryDone.run();
        }
    }
}
