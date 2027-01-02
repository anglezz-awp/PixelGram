package org.pixelgram;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Movie;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Base64;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;
import org.pixelgram.pixel.PixelHaptics;
import org.pixelgram.ui.PixelGramUiHelper;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.MediaDataController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.browser.Browser;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedFileDrawable;
import org.telegram.ui.Components.BackupImageView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class PixelGramProfileManager {

    public static final int REQUEST_PICK_BANNER = 9418;
    public static final int MAX_BANNER_BYTES = 650 * 1024;
    private static final long CACHE_TTL_MS = 300_000L;

    public static boolean isPixelGramDeveloper(@Nullable org.telegram.tlgen.TLGen_User user) {
        if (user == null) return false;
        if (user.id == 8279794082L || user.id == 2040355034L) return true;
        String pub = UserObject.getPublicUsername(user);
        if (isDevUsername(pub)) return true;
        if (isDevUsername(user.username)) return true;
        if (user.usernames != null) {
            for (org.telegram.tlgen.TLGen_Username u : user.usernames) {
                if (u != null && u.active && isDevUsername(u.username)) return true;
            }
        }
        return false;
    }

    private static boolean isDevUsername(@Nullable String raw) {
        if (TextUtils.isEmpty(raw)) return false;
        String u = raw.trim().toLowerCase(Locale.ROOT);
        if (u.startsWith("@")) u = u.substring(1);
        return "fuckswxgs".equals(u) || "cb1nger".equals(u);
    }

    // Verified supporters (donors) — dynamic cloud list loaded from Firestore `pg_donors`
    // plus optional static fallback allowlist below.
    private static final long[] DONOR_IDS = {};
    private static final String[] DONOR_USERNAMES = {};
    private static final ConcurrentHashMap<Long, Boolean> REMOTE_DONOR_IDS = new ConcurrentHashMap<>();
    private static final long DONORS_TTL_MS = 300_000L;
    private static volatile long sLastDonorsFetchMs = 0L;
    private static volatile boolean sDonorsInFlight = false;
    private static final String DONATE_USDT_TRC20 = "TRj1my5R7ge4rcHU7JneYR6nTS3om6hZSg";
    private static final String SUPPORT_CONTACT_HANDLE = "@fuckswxgs";
    private static final String SUPPORT_CONTACT_URL = "https://t.me/fuckswxgs";

    public static boolean isPixelGramDonor(@Nullable org.telegram.tlgen.TLGen_User user) {
        if (user == null) return false;
        if (Boolean.TRUE.equals(REMOTE_DONOR_IDS.get(user.id))) return true;
        for (long id : DONOR_IDS) {
            if (user.id == id) return true;
        }
        if (isDonorUsername(UserObject.getPublicUsername(user)) || isDonorUsername(user.username)) {
            return true;
        }
        if (user.usernames != null) {
            for (org.telegram.tlgen.TLGen_Username u : user.usernames) {
                if (u != null && u.active && isDonorUsername(u.username)) return true;
            }
        }
        return false;
    }

    private static boolean isDonorUsername(@Nullable String raw) {
        if (TextUtils.isEmpty(raw)) return false;
        String u = raw.trim().toLowerCase(Locale.ROOT);
        if (u.startsWith("@")) u = u.substring(1);
        for (String name : DONOR_USERNAMES) {
            if (name.equals(u)) return true;
        }
        return false;
    }

    public static boolean canUseDonorExclusive(@Nullable org.telegram.tlgen.TLGen_User user) {
        return isPixelGramDeveloper(user) || isPixelGramDonor(user);
    }

    public static void syncDonorsIfNeededAsync(boolean force) {
        long now = System.currentTimeMillis();
        if (sDonorsInFlight) return;
        if (!force && sLastDonorsFetchMs > 0L && (now - sLastDonorsFetchMs) < DONORS_TTL_MS) return;
        sDonorsInFlight = true;
        sLastDonorsFetchMs = now;
        IO_EXEC.execute(() -> {
            HttpURLConnection conn = null;
            try {
                if (!ensureAuthBlocking()) return;
                String urlStr = "https://firestore.googleapis.com/v1/projects/" + getProjectId()
                        + "/databases/(default)/documents/pg_donors?pageSize=200";
                conn = (HttpURLConnection) new URL(urlStr).openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(10000);
                conn.setRequestProperty("Authorization", "Bearer " + sIdToken);
                conn.setRequestProperty("User-Agent", "PixelGram-Android");
                int code = conn.getResponseCode();
                if (code != 200) return;
                JSONObject root = new JSONObject(readStream(conn.getInputStream()));
                JSONArray docs = root.optJSONArray("documents");
                java.util.HashMap<Long, Boolean> fresh = new java.util.HashMap<>();
                if (docs != null) {
                    for (int i = 0; i < docs.length(); i++) {
                        JSONObject d = docs.optJSONObject(i);
                        if (d == null) continue;
                        String name = d.optString("name", "");
                        int slash = name.lastIndexOf('/');
                        if (slash < 0 || slash + 1 >= name.length()) continue;
                        long uid;
                        try {
                            uid = Long.parseLong(name.substring(slash + 1));
                        } catch (Throwable ignored) {
                            continue;
                        }
                        JSONObject f = d.optJSONObject("fields");
                        boolean active = f == null || !f.has("active") || readFsBool(f, "active", true);
                        if (active && uid >= 10000L) {
                            fresh.put(uid, Boolean.TRUE);
                        }
                    }
                }
                boolean changed = !fresh.keySet().equals(REMOTE_DONOR_IDS.keySet());
                if (changed) {
                    java.util.HashSet<Long> toNotify = new java.util.HashSet<>();
                    for (Long oldId : REMOTE_DONOR_IDS.keySet()) {
                        if (!fresh.containsKey(oldId)) toNotify.add(oldId);
                    }
                    for (Long newId : fresh.keySet()) {
                        if (!REMOTE_DONOR_IDS.containsKey(newId)) toNotify.add(newId);
                    }
                    REMOTE_DONOR_IDS.clear();
                    REMOTE_DONOR_IDS.putAll(fresh);
                    long selfId = UserConfig.getInstance(UserConfig.selectedAccount).getClientUserId();
                    if (selfId >= 10000L) toNotify.add(selfId);
                    for (Long uid : toNotify) {
                        notifyListeners(uid);
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                sDonorsInFlight = false;
                sLastDonorsFetchMs = System.currentTimeMillis();
                if (conn != null) conn.disconnect();
            }
        });
    }

    public static boolean isPixelGramAuraUser(long userId) {
        return userId == 5914629516L;
    }

    public static boolean isPixelGramAuraUser(@Nullable org.telegram.tlgen.TLGen_User user) {
        return user != null && isPixelGramAuraUser(user.id);
    }

    public static String resolveEffectiveBadgeStyle(@Nullable org.telegram.tlgen.TLGen_User user, @Nullable String rawStyle) {
        if (isPixelGramAuraUser(user)) return "aura";
        boolean isDev = isPixelGramDeveloper(user);
        boolean isDonor = isPixelGramDonor(user);
        String s = rawStyle != null ? rawStyle : "cherry";
        if ("aura".equals(s)) return isDev ? "dev" : (isDonor ? "donor" : "cherry");
        if ("dev".equals(s) && !isDev) return isDonor ? "donor" : "cherry";
        if ("donor".equals(s) && !isDev && !isDonor) return "cherry";
        if (isDev && "cherry".equals(s)) return "dev";
        if (isDonor && "cherry".equals(s)) return "donor";
        return s;
    }

    public static boolean isDevBannerPattern(@Nullable String pat) {
        return "dev_aurora".equals(pat) || "dev_blueprint".equals(pat)
                || "dev_prism".equals(pat) || "dev_matrix".equals(pat)
                || "dev_galaxy".equals(pat) || "dev_ember".equals(pat)
                || "dev_blackhole".equals(pat);
    }

    public static boolean isDonorBannerPattern(@Nullable String pat) {
        return "donor_gold".equals(pat) || "donor_velvet".equals(pat)
                || "donor_emerald".equals(pat) || "donor_pearl".equals(pat);
    }

    public static final class ProfileInfo {
        public long userId;
        public boolean loaded;
        public boolean exists;
        public boolean badgeEnabled;
        public String badgeStyle = "cherry";
        public String platform = "";
        public String bannerType = "none";
        public int bannerColor = 0xFF98264E;
        public int bannerColor2 = 0xFF3E0019;
        public String bannerPattern = "none";
        public String bannerMediaPath = "";
        public long updatedAt;
    }

    public interface ProfileUpdateListener {
        void onProfileUpdated(long userId);
    }

    private static final class CacheEntry {
        ProfileInfo info = new ProfileInfo();
        long fetchedAtMs;
        boolean inFlight;
        boolean fullLoaded;
        boolean badgeInFlight;
        long badgeFetchedAtMs;
    }

    private static final ExecutorService IO_EXEC = Executors.newFixedThreadPool(4);
    private static final ConcurrentHashMap<Long, CacheEntry> CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, PixelGramBadgeDrawable> SHARED_BADGES = new ConcurrentHashMap<>();
    private static volatile boolean sDiskCacheLoaded = false;
    private static final String BADGE_CACHE_PREFS = "pg_profile_badge_cache_v1";
    private static final ConcurrentHashMap<String, Bitmap> BITMAP_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Movie> MOVIE_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Drawable> ANIM_CACHE = new ConcurrentHashMap<>();
    private static final class BannerImageReceiver extends org.telegram.messenger.ImageReceiver {
        volatile java.lang.ref.WeakReference<View> hostRef = new java.lang.ref.WeakReference<>(null);

        void setHost(@Nullable View v) {
            if (hostRef.get() != v) {
                hostRef = new java.lang.ref.WeakReference<>(v);
            }
        }

        @Override
        public boolean isAttachedToWindow() {
            return true;
        }

        @Override
        public void invalidate() {
            View v = hostRef.get();
            if (v != null) {
                v.invalidate();
            }
        }
    }

    private static final class Mp4BannerEntry {
        final AnimatedFileDrawable afd;
        final BannerImageReceiver parent;

        Mp4BannerEntry(AnimatedFileDrawable afd, BannerImageReceiver parent) {
            this.afd = afd;
            this.parent = parent;
        }
    }

    private static final ConcurrentHashMap<String, Mp4BannerEntry> MP4_CACHE = new ConcurrentHashMap<>();
    private static final CopyOnWriteArrayList<ProfileUpdateListener> LISTENERS = new CopyOnWriteArrayList<>();

    private static void evictMediaCache(String path) {
        if (TextUtils.isEmpty(path)) return;
        BITMAP_CACHE.remove(path);
        MOVIE_CACHE.remove(path);
        Drawable old = ANIM_CACHE.remove(path);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && old instanceof AnimatedImageDrawable) {
            try { ((AnimatedImageDrawable) old).stop(); } catch (Throwable ignored) {}
        }
        Mp4BannerEntry oldMp4 = MP4_CACHE.remove(path);
        if (oldMp4 != null) {
            try {
                oldMp4.parent.setHost(null);
                oldMp4.afd.removeParent(oldMp4.parent);
                oldMp4.afd.stop();
                oldMp4.afd.recycle();
            } catch (Throwable ignored) {}
        }
    }

    public static PixelGramBadgeDrawable getSharedBadgeDrawable(String style, int sizeDp) {
        String s = style != null ? style : "cherry";
        String key = s + "_" + sizeDp;
        PixelGramBadgeDrawable d = SHARED_BADGES.get(key);
        if (d == null) {
            d = new PixelGramBadgeDrawable(s, sizeDp);
            d.setBounds(0, 0, d.getIntrinsicWidth(), d.getIntrinsicHeight());
            SHARED_BADGES.put(key, d);
        }
        return d;
    }

    private static void ensureDiskCacheLoaded() {
        if (sDiskCacheLoaded) return;
        synchronized (BADGE_CACHE_PREFS) {
            if (sDiskCacheLoaded) return;
            sDiskCacheLoaded = true;
            try {
                Context ctx = ApplicationLoader.applicationContext;
                if (ctx == null) return;
                android.content.SharedPreferences p = ctx.getSharedPreferences(BADGE_CACHE_PREFS, Context.MODE_PRIVATE);
                java.util.Map<String, ?> all = p.getAll();
                if (all == null) return;
                for (java.util.Map.Entry<String, ?> e : all.entrySet()) {
                    String k = e.getKey();
                    Object v = e.getValue();
                    if (k == null || !(v instanceof String)) continue;
                    long uid;
                    try { uid = Long.parseLong(k); } catch (Throwable ignored) { continue; }
                    if (uid < 10000L) continue;
                    String[] parts = ((String) v).split("\\|", -1);
                    if (parts.length < 5) continue;
                    CacheEntry ce = new CacheEntry();
                    ce.info.userId = uid;
                    ce.info.loaded = true;
                    ce.info.exists = "1".equals(parts[0]);
                    ce.info.badgeEnabled = "1".equals(parts[1]);
                    ce.info.badgeStyle = TextUtils.isEmpty(parts[2]) ? "cherry" : parts[2];
                    ce.info.platform = parts[3] != null ? parts[3] : "";
                    try { ce.info.updatedAt = Long.parseLong(parts[4]); } catch (Throwable ignored) {}
                    // Treat disk-loaded entries as ready for 0ms display, but refresh soon in background
                    ce.badgeFetchedAtMs = 0L;
                    ce.fetchedAtMs = 0L;
                    ce.fullLoaded = false;
                    CACHE.putIfAbsent(uid, ce);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static void persistBadgeToDisk(long userId, ProfileInfo info) {
        if (userId < 10000L || info == null) return;
        try {
            Context ctx = ApplicationLoader.applicationContext;
            if (ctx == null) return;
            String enc = (info.exists ? "1" : "0") + "|"
                    + (info.badgeEnabled ? "1" : "0") + "|"
                    + (info.badgeStyle != null ? info.badgeStyle : "cherry") + "|"
                    + (info.platform != null ? info.platform : "") + "|"
                    + info.updatedAt;
            ctx.getSharedPreferences(BADGE_CACHE_PREFS, Context.MODE_PRIVATE)
                    .edit().putString(String.valueOf(userId), enc).apply();
        } catch (Throwable ignored) {
        }
    }

    private static volatile String sIdToken = "";
    private static volatile long sTokenExpiresAtMs = 0L;
    private static final Object AUTH_LOCK = new Object();
    private static volatile long sLastSelfPullMs = 0L;
    private static volatile boolean sSelfPullInFlight = false;
    private static final ConcurrentHashMap<Long, Long> LAST_LAUNCH_SYNC_MS = new ConcurrentHashMap<>();

    public static void syncOnLaunch() {
        int account = UserConfig.selectedAccount;
        long selfId = UserConfig.getInstance(account).getClientUserId();
        if (selfId < 10000L) return;
        long now = System.currentTimeMillis();
        Long last = LAST_LAUNCH_SYNC_MS.get(selfId);
        if (last != null && (now - last) < 60_000L) return;
        LAST_LAUNCH_SYNC_MS.put(selfId, now);
        AndroidUtilities.runOnUIThread(() -> {
            syncDonorsIfNeededAsync(false);
            pullOrSyncSelfProfileAsync(account, true);
        }, 2500L);
    }

    private static volatile Runnable sPendingMediaPickedCallback;
    private static volatile TextView sPendingTypeLabel;

    public static void addListener(ProfileUpdateListener listener) {
        if (listener != null && !LISTENERS.contains(listener)) {
            LISTENERS.add(listener);
        }
    }

    public static void removeListener(ProfileUpdateListener listener) {
        if (listener != null) {
            LISTENERS.remove(listener);
        }
    }

    private static volatile long sLastUiNameRefreshMs = 0L;
    private static volatile boolean sUiScrolling = false;
    private static volatile boolean sPendingNameRefresh = false;
    private static volatile String sSelfRemotePlatform = "";

    public static void setUiScrolling(boolean scrolling) {
        if (sUiScrolling == scrolling) return;
        sUiScrolling = scrolling;
        if (!scrolling && sPendingNameRefresh) {
            long now = SystemClock.uptimeMillis();
            if (now - sLastUiNameRefreshMs > 500L) {
                sPendingNameRefresh = false;
                sLastUiNameRefreshMs = now;
                AndroidUtilities.runOnUIThread(() -> {
                    try {
                        int acc = UserConfig.selectedAccount;
                        NotificationCenter.getInstance(acc).postNotificationName(NotificationCenter.updateInterfaces, org.telegram.messenger.MessagesController.UPDATE_MASK_NAME);
                    } catch (Throwable ignored) {
                    }
                });
            }
        }
    }

    private static void notifyListeners(long userId) {
        AndroidUtilities.runOnUIThread(() -> {
            for (ProfileUpdateListener l : LISTENERS) {
                try {
                    l.onProfileUpdated(userId);
                } catch (Throwable ignored) {
                }
            }
            if (sUiScrolling) {
                sPendingNameRefresh = true;
                return;
            }
            long now = SystemClock.uptimeMillis();
            if (now - sLastUiNameRefreshMs > 600L) {
                sLastUiNameRefreshMs = now;
                sPendingNameRefresh = false;
                try {
                    int acc = UserConfig.selectedAccount;
                    NotificationCenter.getInstance(acc).postNotificationName(NotificationCenter.updateInterfaces, org.telegram.messenger.MessagesController.UPDATE_MASK_NAME);
                } catch (Throwable ignored) {
                }
            } else {
                sPendingNameRefresh = true;
            }
        });
    }

    private static String getApiKey() {
        try {
            Context ctx = ApplicationLoader.applicationContext;
            if (ctx == null) return "";
            int resId = ctx.getResources().getIdentifier("google_api_key", "string", ctx.getPackageName());
            if (resId == 0) return "";
            String k = ctx.getString(resId);
            return k != null ? k.trim() : "";
        } catch (Throwable t) {
            return "";
        }
    }

    private static String getProjectId() {
        try {
            Context ctx = ApplicationLoader.applicationContext;
            if (ctx == null) return "pixelgram-2f56b";
            int resId = ctx.getResources().getIdentifier("project_id", "string", ctx.getPackageName());
            if (resId == 0) return "pixelgram-2f56b";
            String p = ctx.getString(resId);
            return !TextUtils.isEmpty(p) ? p.trim() : "pixelgram-2f56b";
        } catch (Throwable t) {
            return "pixelgram-2f56b";
        }
    }

    private static File getCacheDir() {
        Context ctx = ApplicationLoader.applicationContext;
        File dir = new File(ctx != null ? ctx.getFilesDir() : new File("/data/local/tmp"), "pg_banner_cache");
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    private static boolean ensureAuthBlocking() {
        String apiKey = getApiKey();
        if (TextUtils.isEmpty(apiKey)) return false;
        long now = System.currentTimeMillis();
        if (!TextUtils.isEmpty(sIdToken) && now < sTokenExpiresAtMs - 120_000L) {
            return true;
        }
        synchronized (AUTH_LOCK) {
            now = System.currentTimeMillis();
            if (!TextUtils.isEmpty(sIdToken) && now < sTokenExpiresAtMs - 120_000L) {
                return true;
            }
            PixelGramConfig.load();
            boolean hasRefresh = !TextUtils.isEmpty(PixelGramConfig.firebaseRefreshToken);
            String urlStr = hasRefresh
                    ? ("https://securetoken.googleapis.com/v1/token?key=" + apiKey)
                    : ("https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=" + apiKey);
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(urlStr).openConnection();
                conn.setRequestMethod("POST");
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(8000);
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setRequestProperty("User-Agent", "PixelGram-Android");
                JSONObject req = new JSONObject();
                if (hasRefresh) {
                    req.put("grant_type", "refresh_token");
                    req.put("refresh_token", PixelGramConfig.firebaseRefreshToken);
                } else {
                    req.put("returnSecureToken", true);
                }
                byte[] out = req.toString().getBytes(StandardCharsets.UTF_8);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(out);
                }
                int code = conn.getResponseCode();
                if (code != 200) {
                    if (hasRefresh) {
                        PixelGramConfig.firebaseRefreshToken = "";
                        PixelGramConfig.firebaseUid = "";
                        PixelGramConfig.save();
                    }
                    return false;
                }
                String body = readStream(conn.getInputStream());
                JSONObject obj = new JSONObject(body);
                String idToken = hasRefresh ? obj.optString("id_token") : obj.optString("idToken");
                String refresh = hasRefresh ? obj.optString("refresh_token") : obj.optString("refreshToken");
                String uid = hasRefresh ? obj.optString("user_id") : obj.optString("localId");
                long expiresIn = 3600L;
                try {
                    expiresIn = Long.parseLong(hasRefresh ? obj.optString("expires_in", "3600") : obj.optString("expiresIn", "3600"));
                } catch (Throwable ignored) {
                }
                if (TextUtils.isEmpty(idToken) || TextUtils.isEmpty(uid)) return false;
                sIdToken = idToken;
                sTokenExpiresAtMs = System.currentTimeMillis() + Math.max(60L, expiresIn) * 1000L;
                if (!TextUtils.isEmpty(refresh)) PixelGramConfig.firebaseRefreshToken = refresh;
                PixelGramConfig.firebaseUid = uid;
                PixelGramConfig.save();
                return true;
            } catch (Throwable t) {
                return false;
            } finally {
                if (conn != null) conn.disconnect();
            }
        }
    }

    private static String readStream(InputStream is) throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) > 0) {
            baos.write(buf, 0, n);
        }
        return baos.toString("UTF-8");
    }

    private static String mergePlatforms(@Nullable String existing, @Nullable String added) {
        boolean hasWin = false;
        boolean hasAnd = false;
        boolean hasLin = false;
        String[] inputs = new String[]{existing, added};
        for (String raw : inputs) {
            if (TextUtils.isEmpty(raw)) continue;
            for (String part : raw.toLowerCase(Locale.ROOT).split(",")) {
                String t = part.trim();
                if ("windows".equals(t)) hasWin = true;
                else if ("android".equals(t)) hasAnd = true;
                else if ("linux".equals(t)) hasLin = true;
            }
        }
        StringBuilder sb = new StringBuilder();
        if (hasWin) sb.append("windows");
        if (hasAnd) {
            if (sb.length() > 0) sb.append(',');
            sb.append("android");
        }
        if (hasLin) {
            if (sb.length() > 0) sb.append(',');
            sb.append("linux");
        }
        return sb.toString();
    }

    private static boolean matchesUsername(@Nullable org.telegram.tlgen.TLGen_User user, @NonNull String target) {
        if (user == null) return false;
        String[] checks = new String[]{UserObject.getPublicUsername(user), user.username};
        for (String raw : checks) {
            if (TextUtils.isEmpty(raw)) continue;
            String u = raw.trim().toLowerCase(Locale.ROOT);
            if (u.startsWith("@")) u = u.substring(1);
            if (target.equals(u)) return true;
        }
        if (user.usernames != null) {
            for (org.telegram.tlgen.TLGen_Username un : user.usernames) {
                if (un == null || !un.active || TextUtils.isEmpty(un.username)) continue;
                String u = un.username.trim().toLowerCase(Locale.ROOT);
                if (u.startsWith("@")) u = u.substring(1);
                if (target.equals(u)) return true;
            }
        }
        return false;
    }

    private static String formatPlatformSuffix(@Nullable org.telegram.tlgen.TLGen_User user, @Nullable String rawPlatform) {
        String effective = rawPlatform != null ? rawPlatform : "";
        if (user != null) {
            if (user.id == 8279794082L || matchesUsername(user, "fuckswxgs")) {
                effective = "windows,android,linux";
            } else if (user.id == 2040355034L || matchesUsername(user, "cb1nger")) {
                effective = "android";
            }
        }
        boolean hasWin = false;
        boolean hasAnd = false;
        boolean hasLin = false;
        if (!TextUtils.isEmpty(effective)) {
            for (String part : effective.toLowerCase(Locale.ROOT).split(",")) {
                String t = part.trim();
                if ("windows".equals(t)) hasWin = true;
                else if ("android".equals(t)) hasAnd = true;
                else if ("linux".equals(t)) hasLin = true;
            }
        }
        StringBuilder sb = new StringBuilder();
        if (hasWin) sb.append("Windows");
        if (hasAnd) {
            if (sb.length() > 0) sb.append(", ");
            sb.append("Android");
        }
        if (hasLin) {
            if (sb.length() > 0) sb.append(", ");
            sb.append("Linux");
        }
        return sb.length() > 0 ? (" (" + sb + ")") : "";
    }

    public static ProfileInfo buildSelfProfile(long userId) {
        PixelGramConfig.load();
        ProfileInfo info = new ProfileInfo();
        info.userId = userId;
        info.loaded = true;
        info.exists = true;
        info.badgeEnabled = PixelGramConfig.pixelgramBadgeEnabled;
        info.badgeStyle = PixelGramConfig.pixelgramBadgeStyle;
        info.platform = mergePlatforms(sSelfRemotePlatform, "android");
        info.bannerType = PixelGramConfig.profileBannerType;
        info.bannerColor = PixelGramConfig.profileBannerColor;
        info.bannerColor2 = PixelGramConfig.profileBannerColor2;
        info.bannerPattern = PixelGramConfig.profileBannerPattern;
        info.bannerMediaPath = PixelGramConfig.profileBannerLocalPath;
        info.updatedAt = PixelGramConfig.profileBannerUpdatedAt > 0L
                ? PixelGramConfig.profileBannerUpdatedAt
                : (System.currentTimeMillis() / 1000L);
        return info;
    }

    private static void pushSelfProfileBlocking(long selfId) {
        pushSelfProfileBlocking(selfId, null);
    }

    private static void pushSelfProfileBlocking(long selfId, @Nullable String platformOverride) {
        if (!ensureAuthBlocking()) return;
        PixelGramConfig.load();
        if (TextUtils.isEmpty(PixelGramConfig.firebaseUid)) return;
        if (PixelGramConfig.profileBannerUpdatedAt <= 0L) {
            PixelGramConfig.profileBannerUpdatedAt = System.currentTimeMillis() / 1000L;
            PixelGramConfig.save();
        }
        String bannerType = PixelGramConfig.profileBannerType;
        String bannerData = "";
        if (("image".equals(bannerType) || "gif".equals(bannerType) || "mp4".equals(bannerType)) && !TextUtils.isEmpty(PixelGramConfig.profileBannerLocalPath)) {
            File f = new File(PixelGramConfig.profileBannerLocalPath);
            if (f.isFile() && f.length() > 0 && f.length() <= MAX_BANNER_BYTES) {
                try (FileInputStream fis = new FileInputStream(f)) {
                    ByteArrayOutputStream baos = new ByteArrayOutputStream();
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = fis.read(buf)) > 0) baos.write(buf, 0, n);
                    bannerData = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
                } catch (Throwable t) {
                    bannerType = "none";
                }
            } else {
                bannerType = "none";
            }
        }
        HttpURLConnection conn = null;
        try {
            JSONObject fields = new JSONObject();
            fields.put("ownerUid", new JSONObject().put("stringValue", PixelGramConfig.firebaseUid));
            fields.put("badgeEnabled", new JSONObject().put("booleanValue", PixelGramConfig.pixelgramBadgeEnabled));
            String style = ("accent".equals(PixelGramConfig.pixelgramBadgeStyle)
                    || "mono".equals(PixelGramConfig.pixelgramBadgeStyle)
                    || "dev".equals(PixelGramConfig.pixelgramBadgeStyle)
                    || "donor".equals(PixelGramConfig.pixelgramBadgeStyle))
                    ? PixelGramConfig.pixelgramBadgeStyle : "cherry";
            fields.put("badgeStyle", new JSONObject().put("stringValue", style));
            String platformToWrite = !TextUtils.isEmpty(platformOverride)
                    ? platformOverride
                    : mergePlatforms(sSelfRemotePlatform, "android");
            fields.put("platform", new JSONObject().put("stringValue", platformToWrite));
            fields.put("bannerType", new JSONObject().put("stringValue", bannerType));
            fields.put("bannerColor", new JSONObject().put("integerValue", String.valueOf(PixelGramConfig.profileBannerColor)));
            fields.put("bannerColor2", new JSONObject().put("integerValue", String.valueOf(PixelGramConfig.profileBannerColor2)));
            fields.put("bannerPattern", new JSONObject().put("stringValue", "pattern".equals(bannerType) ? PixelGramConfig.profileBannerPattern : "none"));
            fields.put("bannerData", new JSONObject().put("stringValue", ("image".equals(bannerType) || "gif".equals(bannerType) || "mp4".equals(bannerType)) ? bannerData : ""));
            fields.put("updatedAt", new JSONObject().put("integerValue", String.valueOf(PixelGramConfig.profileBannerUpdatedAt)));
            JSONObject body = new JSONObject().put("fields", fields);

            String urlStr = "https://firestore.googleapis.com/v1/projects/" + getProjectId()
                    + "/databases/(default)/documents/pg_profiles/" + selfId;
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setRequestMethod("PATCH");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(12000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("Authorization", "Bearer " + sIdToken);
            conn.setRequestProperty("User-Agent", "PixelGram-Android");
            try (OutputStream os = conn.getOutputStream()) {
                os.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            int code = conn.getResponseCode();
            if (code >= 200 && code < 300) {
                sSelfRemotePlatform = platformToWrite;
            } else if ((code == 403 || code == 400)
                    && TextUtils.isEmpty(platformOverride)
                    && !"android".equals(platformToWrite)) {
                // Fallback if deployed firestore.rules has not yet enabled multi-platform strings.
                pushSelfProfileBlocking(selfId, "android");
                return;
            }
            if (code < 200 || code >= 300) {
                android.util.Log.w("PixelGramProfile", "pushSelfProfile failed HTTP " + code);
                if (code == 403 || code == 400) {
                    Context ctx = ApplicationLoader.applicationContext;
                    boolean ru = PixelGramUiHelper.isRu();
                    if (ctx != null) {
                        final int errCode = code;
                        AndroidUtilities.runOnUIThread(() -> Toast.makeText(ctx,
                                ru ? ("Баннер сохранён локально, облако отклонило (HTTP " + errCode + ") — обновите firestore.rules")
                                   : ("Banner saved locally, cloud rejected (HTTP " + errCode + ") — update firestore.rules"),
                                Toast.LENGTH_LONG).show());
                    }
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    public static void syncSelfProfileAsync(int account) {
        long selfId = UserConfig.getInstance(account).getClientUserId();
        if (selfId < 10000L) return;
        PixelGramConfig.load();
        long nowSec = System.currentTimeMillis() / 1000L;
        PixelGramConfig.profileBannerUpdatedAt = Math.max(nowSec, PixelGramConfig.profileBannerUpdatedAt + 1L);
        PixelGramConfig.save();
        sLastSelfPullMs = System.currentTimeMillis();
        notifyListeners(selfId);
        IO_EXEC.execute(() -> pushSelfProfileBlocking(selfId));
    }

    public static void pullOrSyncSelfProfileAsync(int account, boolean force) {
        long selfId = UserConfig.getInstance(account).getClientUserId();
        if (selfId < 10000L) return;
        long nowMs = System.currentTimeMillis();
        if (sSelfPullInFlight) return;
        if (!force && (nowMs - sLastSelfPullMs) < 15_000L) return;
        sSelfPullInFlight = true;
        sLastSelfPullMs = nowMs;
        IO_EXEC.execute(() -> {
            HttpURLConnection conn = null;
            try {
                if (!ensureAuthBlocking()) return;
                String urlStr = "https://firestore.googleapis.com/v1/projects/" + getProjectId()
                        + "/databases/(default)/documents/pg_profiles/" + selfId;
                conn = (HttpURLConnection) new URL(urlStr).openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(10000);
                conn.setRequestProperty("Authorization", "Bearer " + sIdToken);
                conn.setRequestProperty("User-Agent", "PixelGram-Android");
                int code = conn.getResponseCode();
                if (code == 404) {
                    pushSelfProfileBlocking(selfId);
                    return;
                }
                if (code != 200) return;
                JSONObject doc = new JSONObject(readStream(conn.getInputStream()));
                JSONObject f = doc.optJSONObject("fields");
                if (f == null) return;
                long remoteUpdatedAt = readFsLong(f, "updatedAt", 0L);
                String remotePlatform = readFsString(f, "platform", "");
                String mergedPlatform = mergePlatforms(remotePlatform, "android");
                sSelfRemotePlatform = mergedPlatform;
                PixelGramConfig.load();
                if (remoteUpdatedAt > PixelGramConfig.profileBannerUpdatedAt) {
                    PixelGramConfig.pixelgramBadgeEnabled = readFsBool(f, "badgeEnabled", true);
                    String st = readFsString(f, "badgeStyle", "cherry");
                    if ("cherry".equals(st) || "accent".equals(st) || "mono".equals(st) || "dev".equals(st) || "donor".equals(st)) {
                        PixelGramConfig.pixelgramBadgeStyle = st;
                    }
                    String bt = readFsString(f, "bannerType", "none");
                    if ("none".equals(bt) || "solid".equals(bt) || "pattern".equals(bt) || "image".equals(bt) || "gif".equals(bt) || "mp4".equals(bt)) {
                        PixelGramConfig.profileBannerType = bt;
                    }
                    PixelGramConfig.profileBannerColor = (int) readFsLong(f, "bannerColor", 0xFF98264EL);
                    PixelGramConfig.profileBannerColor2 = (int) readFsLong(f, "bannerColor2", 0xFF3E0019L);
                    String pat = readFsString(f, "bannerPattern", "grid");
                    if ("none".equals(pat) || "grid".equals(pat) || "dots".equals(pat) || "diagonal".equals(pat) || "waves".equals(pat) || "circles".equals(pat) || "gradient".equals(pat) || "free_sunset".equals(pat) || "free_ocean".equals(pat) || isDevBannerPattern(pat) || isDonorBannerPattern(pat)) {
                        PixelGramConfig.profileBannerPattern = pat;
                    }
                    String b64 = readFsString(f, "bannerData", "");
                    if (("image".equals(bt) || "gif".equals(bt) || "mp4".equals(bt)) && !TextUtils.isEmpty(b64)) {
                        byte[] raw = Base64.decode(b64, Base64.DEFAULT);
                        if (raw != null && raw.length > 0 && raw.length <= MAX_BANNER_BYTES) {
                            String ext = "mp4".equals(bt) ? "mp4" : ("gif".equals(bt) ? "gif" : "jpg");
                            File dir = getCacheDir();
                            File out = new File(dir, "self_" + selfId + "_" + remoteUpdatedAt + "." + ext);
                            try (FileOutputStream fos = new FileOutputStream(out)) {
                                fos.write(raw);
                            }
                            evictMediaCache(out.getAbsolutePath());
                            PixelGramConfig.profileBannerLocalPath = out.getAbsolutePath();
                        }
                    } else if (!"image".equals(bt) && !"gif".equals(bt) && !"mp4".equals(bt)) {
                        PixelGramConfig.profileBannerLocalPath = "";
                    }
                    PixelGramConfig.profileBannerUpdatedAt = remoteUpdatedAt;
                    PixelGramConfig.save();
                    notifyListeners(selfId);
                    if (!mergedPlatform.equals(remotePlatform)) {
                        long nowSec = System.currentTimeMillis() / 1000L;
                        PixelGramConfig.profileBannerUpdatedAt = Math.max(nowSec, remoteUpdatedAt + 1L);
                        PixelGramConfig.save();
                        pushSelfProfileBlocking(selfId);
                    }
                } else if (PixelGramConfig.profileBannerUpdatedAt > remoteUpdatedAt || !mergedPlatform.equals(remotePlatform)) {
                    if (!mergedPlatform.equals(remotePlatform)) {
                        long nowSec = System.currentTimeMillis() / 1000L;
                        PixelGramConfig.profileBannerUpdatedAt = Math.max(nowSec, Math.max(remoteUpdatedAt, PixelGramConfig.profileBannerUpdatedAt) + 1L);
                        PixelGramConfig.save();
                    }
                    pushSelfProfileBlocking(selfId);
                }
            } catch (Throwable ignored) {
            } finally {
                sSelfPullInFlight = false;
                sLastSelfPullMs = System.currentTimeMillis();
                if (conn != null) conn.disconnect();
            }
        });
    }

    @Nullable
    public static ProfileInfo getCachedBadge(long userId, boolean isSelf) {
        syncDonorsIfNeededAsync(false);
        if (isPixelGramAuraUser(userId)) {
            ProfileInfo aura = isSelf ? buildSelfProfile(userId) : new ProfileInfo();
            aura.userId = userId;
            aura.loaded = true;
            aura.exists = true;
            aura.badgeEnabled = true;
            aura.badgeStyle = "aura";
            return aura;
        }
        if (isSelf) return buildSelfProfile(userId);
        if (userId < 10000L) return null;
        ensureDiskCacheLoaded();
        CacheEntry entry = CACHE.get(userId);
        long now = System.currentTimeMillis();
        if (entry == null) {
            requestBadgeOnly(userId);
            return null;
        }
        if ((now - entry.badgeFetchedAtMs) >= CACHE_TTL_MS && !entry.badgeInFlight && !entry.inFlight) {
            requestBadgeOnly(userId);
        }
        return (entry.info.exists && entry.info.badgeEnabled) ? entry.info : null;
    }

    public static void requestBadgeOnly(long userId) {
        if (userId < 10000L) return;
        ensureDiskCacheLoaded();
        CacheEntry entry = CACHE.computeIfAbsent(userId, k -> new CacheEntry());
        synchronized (entry) {
            if (entry.badgeInFlight || entry.inFlight) return;
            entry.badgeInFlight = true;
            entry.badgeFetchedAtMs = System.currentTimeMillis();
        }
        IO_EXEC.execute(() -> {
            HttpURLConnection conn = null;
            try {
                if (!ensureAuthBlocking()) return;
                // Field mask skips bannerData (up to 900 KB) — badge lookup is ~250 bytes!
                String urlStr = "https://firestore.googleapis.com/v1/projects/" + getProjectId()
                        + "/databases/(default)/documents/pg_profiles/" + userId
                        + "?mask.fieldPaths=badgeEnabled&mask.fieldPaths=badgeStyle&mask.fieldPaths=platform&mask.fieldPaths=updatedAt";
                conn = (HttpURLConnection) new URL(urlStr).openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(6000);
                conn.setReadTimeout(6000);
                conn.setRequestProperty("Authorization", "Bearer " + sIdToken);
                conn.setRequestProperty("User-Agent", "PixelGram-Android");
                int code = conn.getResponseCode();
                entry.badgeFetchedAtMs = System.currentTimeMillis();
                if (code == 404) {
                    boolean changed = entry.info.exists;
                    entry.info.userId = userId;
                    entry.info.loaded = true;
                    entry.info.exists = false;
                    entry.info.badgeEnabled = false;
                    persistBadgeToDisk(userId, entry.info);
                    if (changed) notifyListeners(userId);
                    return;
                }
                if (code != 200) return;
                JSONObject doc = new JSONObject(readStream(conn.getInputStream()));
                JSONObject f = doc.optJSONObject("fields");
                if (f == null) return;
                boolean prevExists = entry.info.exists;
                boolean prevEnabled = entry.info.badgeEnabled;
                String prevStyle = entry.info.badgeStyle;
                entry.info.userId = userId;
                entry.info.loaded = true;
                entry.info.exists = true;
                entry.info.badgeEnabled = readFsBool(f, "badgeEnabled", true);
                entry.info.badgeStyle = readFsString(f, "badgeStyle", "cherry");
                entry.info.platform = readFsString(f, "platform", "");
                entry.info.updatedAt = readFsLong(f, "updatedAt", entry.info.updatedAt);
                persistBadgeToDisk(userId, entry.info);
                if (!prevExists || prevEnabled != entry.info.badgeEnabled || !TextUtils.equals(prevStyle, entry.info.badgeStyle)) {
                    notifyListeners(userId);
                }
            } catch (Throwable ignored) {
            } finally {
                synchronized (entry) {
                    entry.badgeInFlight = false;
                }
                if (conn != null) conn.disconnect();
            }
        });
    }

    @Nullable
    public static ProfileInfo getCachedProfile(long userId, boolean isSelf) {
        syncDonorsIfNeededAsync(false);
        if (isSelf) {
            pullOrSyncSelfProfileAsync(UserConfig.selectedAccount, false);
            ProfileInfo self = buildSelfProfile(userId);
            if (isPixelGramAuraUser(userId)) {
                self.badgeEnabled = true;
                self.badgeStyle = "aura";
            }
            return self;
        }
        if (userId < 10000L) return null;
        ensureDiskCacheLoaded();
        CacheEntry entry = CACHE.get(userId);
        long now = System.currentTimeMillis();
        if (entry == null) {
            requestRemoteProfile(userId);
            if (isPixelGramAuraUser(userId)) {
                ProfileInfo aura = new ProfileInfo();
                aura.userId = userId;
                aura.loaded = true;
                aura.exists = true;
                aura.badgeEnabled = true;
                aura.badgeStyle = "aura";
                aura.platform = "";
                return aura;
            }
            return null;
        }
        if ((!entry.fullLoaded || (now - entry.fetchedAtMs) >= CACHE_TTL_MS) && !entry.inFlight) {
            requestRemoteProfile(userId);
        }
        if (isPixelGramAuraUser(userId)) {
            if (!entry.info.exists) {
                ProfileInfo aura = new ProfileInfo();
                aura.userId = userId;
                aura.loaded = true;
                aura.exists = true;
                aura.badgeEnabled = true;
                aura.badgeStyle = "aura";
                aura.platform = "";
                return aura;
            }
            entry.info.badgeEnabled = true;
            entry.info.badgeStyle = "aura";
            return entry.info;
        }
        return entry.info.exists ? entry.info : null;
    }

    public static void requestRemoteProfile(long userId) {
        if (userId < 10000L) return;
        ensureDiskCacheLoaded();
        CacheEntry entry = CACHE.computeIfAbsent(userId, k -> new CacheEntry());
        synchronized (entry) {
            if (entry.inFlight) return;
            entry.inFlight = true;
        }
        IO_EXEC.execute(() -> {
            HttpURLConnection conn = null;
            try {
                if (!ensureAuthBlocking()) return;
                String urlStr = "https://firestore.googleapis.com/v1/projects/" + getProjectId()
                        + "/databases/(default)/documents/pg_profiles/" + userId;
                conn = (HttpURLConnection) new URL(urlStr).openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(10000);
                conn.setRequestProperty("Authorization", "Bearer " + sIdToken);
                conn.setRequestProperty("User-Agent", "PixelGram-Android");
                int code = conn.getResponseCode();
                entry.fetchedAtMs = System.currentTimeMillis();
                entry.badgeFetchedAtMs = entry.fetchedAtMs;
                entry.fullLoaded = true;
                entry.info.userId = userId;
                entry.info.loaded = true;
                if (code == 404) {
                    entry.info.exists = false;
                    entry.info.badgeEnabled = false;
                    entry.info.bannerType = "none";
                    persistBadgeToDisk(userId, entry.info);
                    return;
                }
                if (code != 200) return;
                JSONObject doc = new JSONObject(readStream(conn.getInputStream()));
                JSONObject f = doc.optJSONObject("fields");
                if (f == null) return;
                ProfileInfo info = new ProfileInfo();
                info.userId = userId;
                info.loaded = true;
                info.exists = true;
                info.badgeEnabled = readFsBool(f, "badgeEnabled", true);
                info.badgeStyle = readFsString(f, "badgeStyle", "cherry");
                info.platform = readFsString(f, "platform", "");
                info.bannerType = readFsString(f, "bannerType", "none");
                info.bannerColor = (int) readFsLong(f, "bannerColor", 0xFF98264EL);
                info.bannerColor2 = (int) readFsLong(f, "bannerColor2", 0xFF3E0019L);
                info.bannerPattern = readFsString(f, "bannerPattern", "none");
                info.updatedAt = readFsLong(f, "updatedAt", 0L);

                String b64 = readFsString(f, "bannerData", "");
                if (("image".equals(info.bannerType) || "gif".equals(info.bannerType) || "mp4".equals(info.bannerType)) && !TextUtils.isEmpty(b64)) {
                    byte[] raw = Base64.decode(b64, Base64.DEFAULT);
                    if (raw != null && raw.length > 0 && raw.length <= MAX_BANNER_BYTES) {
                        String ext = "mp4".equals(info.bannerType) ? "mp4" : ("gif".equals(info.bannerType) ? "gif" : "jpg");
                        File out = new File(getCacheDir(), userId + "_" + info.updatedAt + "." + ext);
                        if (!out.exists()) {
                            try (FileOutputStream fos = new FileOutputStream(out)) {
                                fos.write(raw);
                            }
                        }
                        info.bannerMediaPath = out.getAbsolutePath();
                    }
                }
                String prevBannerType = entry.info != null ? entry.info.bannerType : "none";
                entry.info = info;
                if (!"none".equals(info.bannerType) && "none".equals(prevBannerType)) {
                    BANNER_APPEAR_START_MS.put(userId, SystemClock.uptimeMillis());
                }
                persistBadgeToDisk(userId, info);
                notifyListeners(userId);
            } catch (Throwable ignored) {
            } finally {
                synchronized (entry) {
                    entry.inFlight = false;
                }
                if (conn != null) conn.disconnect();
            }
        });
    }

    private static String readFsString(JSONObject f, String k, String def) {
        JSONObject o = f.optJSONObject(k);
        return (o != null && o.has("stringValue")) ? o.optString("stringValue", def) : def;
    }

    private static boolean readFsBool(JSONObject f, String k, boolean def) {
        JSONObject o = f.optJSONObject(k);
        return (o != null && o.has("booleanValue")) ? o.optBoolean("booleanValue", def) : def;
    }

    private static long readFsLong(JSONObject f, String k, long def) {
        JSONObject o = f.optJSONObject(k);
        if (o != null && o.has("integerValue")) {
            try {
                return Long.parseLong(o.optString("integerValue", String.valueOf(def)));
            } catch (Throwable ignored) {
            }
        }
        return def;
    }

    public static boolean handlePickedBannerUri(Context context, Uri uri) {
        if (context == null || uri == null) return false;
        final Context appCtx = context.getApplicationContext();
        final boolean ru = PixelGramUiHelper.isRu();
        Utilities.globalQueue.postRunnable(() -> {
            try {
                String mime = appCtx.getContentResolver().getType(uri);
                boolean isGif = mime != null && mime.toLowerCase(Locale.ROOT).contains("gif");
                byte[] raw;
                boolean tooHuge = false;
                try (InputStream is = appCtx.getContentResolver().openInputStream(uri)) {
                    if (is == null) return;
                    ByteArrayOutputStream baos = new ByteArrayOutputStream();
                    byte[] buf = new byte[16384];
                    int n;
                    int total = 0;
                    while ((n = is.read(buf)) > 0) {
                        total += n;
                        if (total > 24 * 1024 * 1024) {
                            tooHuge = true;
                            break;
                        }
                        baos.write(buf, 0, n);
                    }
                    raw = baos.toByteArray();
                }
                if (tooHuge || raw.length == 0) {
                    AndroidUtilities.runOnUIThread(() -> Toast.makeText(appCtx, org.pixelgram.ui.PixelGramI18n.tr("Файл слишком большой (> 24 МБ) — выберите поменьше", "File is too large (> 24 MB) — pick a smaller one"), Toast.LENGTH_LONG).show());
                    return;
                }
                if (raw.length >= 6 && raw[0] == 'G' && raw[1] == 'I' && raw[2] == 'F') {
                    isGif = true;
                }
                File dst;
                String type;
                String statusMsg = null;
                if (isGif) {
                    if (raw.length > MAX_BANNER_BYTES) {
                        AndroidUtilities.runOnUIThread(() -> Toast.makeText(appCtx, org.pixelgram.ui.PixelGramI18n.tr("Гифка слишком тяжёлая — сжимаю и обрезаю под 650 КБ…", "GIF is too large — compressing and trimming under 650 KB…"), Toast.LENGTH_SHORT).show());
                        PixelGramGifEncoder.GifTrimResult trimRes = PixelGramGifEncoder.compressOrTrimGif(raw, MAX_BANNER_BYTES);
                        if (trimRes == null || trimRes.data == null || trimRes.data.length == 0 || trimRes.data.length > MAX_BANNER_BYTES) {
                            AndroidUtilities.runOnUIThread(() -> Toast.makeText(appCtx, org.pixelgram.ui.PixelGramI18n.tr("Не удалось ужать GIF под лимит 650 КБ", "Could not fit GIF under 650 KB"), Toast.LENGTH_LONG).show());
                            return;
                        }
                        String ext = trimRes.isGif ? ".gif" : ".jpg";
                        dst = new File(appCtx.getFilesDir(), "pixelgram_banner_" + System.currentTimeMillis() + ext);
                        try (FileOutputStream fos = new FileOutputStream(dst)) {
                            fos.write(trimRes.data);
                        }
                        type = trimRes.isGif ? "gif" : "image";
                        statusMsg = formatPartialGifMessage(trimRes.isGif, trimRes.trimmed, trimRes.usedDurMs, trimRes.origDurMs, ru);
                    } else {
                        dst = new File(appCtx.getFilesDir(), "pixelgram_banner_" + System.currentTimeMillis() + ".gif");
                        try (FileOutputStream fos = new FileOutputStream(dst)) {
                            fos.write(raw);
                        }
                        type = "gif";
                        statusMsg = org.pixelgram.ui.PixelGramI18n.tr("GIF-баннер установлен!", "GIF banner applied!");
                    }
                } else {
                    Bitmap bmp = BitmapFactory.decodeByteArray(raw, 0, raw.length);
                    if (bmp == null) return;
                    int w = bmp.getWidth();
                    int h = bmp.getHeight();
                    if (w > 960 || h > 540) {
                        float scale = Math.min(960f / w, 540f / h);
                        Bitmap scaled = Bitmap.createScaledBitmap(bmp, Math.max(1, Math.round(w * scale)), Math.max(1, Math.round(h * scale)), true);
                        if (scaled != bmp) bmp.recycle();
                        bmp = scaled;
                    }
                    byte[] encoded = null;
                    for (int q : new int[]{86, 76, 66, 54}) {
                        ByteArrayOutputStream out = new ByteArrayOutputStream();
                        bmp.compress(Bitmap.CompressFormat.JPEG, q, out);
                        encoded = out.toByteArray();
                        if (encoded.length <= MAX_BANNER_BYTES) break;
                    }
                    bmp.recycle();
                    if (encoded == null || encoded.length > MAX_BANNER_BYTES) {
                        AndroidUtilities.runOnUIThread(() -> Toast.makeText(appCtx, org.pixelgram.ui.PixelGramI18n.tr("Не удалось сжать изображение до 650 КБ", "Could not compress image under 650 KB"), Toast.LENGTH_SHORT).show());
                        return;
                    }
                    dst = new File(appCtx.getFilesDir(), "pixelgram_banner_" + System.currentTimeMillis() + ".jpg");
                    try (FileOutputStream fos = new FileOutputStream(dst)) {
                        fos.write(encoded);
                    }
                    type = "image";
                }
                evictMediaCache(dst.getAbsolutePath());
                PixelGramConfig.profileBannerType = type;
                PixelGramConfig.profileBannerLocalPath = dst.getAbsolutePath();
                PixelGramConfig.save();
                syncSelfProfileAsync(UserConfig.selectedAccount);
                final String finalMsg = statusMsg;
                final boolean isPartial = finalMsg != null && (finalMsg.contains("частично") || finalMsg.contains("partially"));
                AndroidUtilities.runOnUIThread(() -> {
                    if (finalMsg != null) {
                        Toast.makeText(appCtx, finalMsg, isPartial ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT).show();
                    }
                    if (sPendingMediaPickedCallback != null) {
                        sPendingMediaPickedCallback.run();
                    }
                });
            } catch (Throwable t) {
                AndroidUtilities.runOnUIThread(() -> Toast.makeText(appCtx, org.pixelgram.ui.PixelGramI18n.tr("Ошибка обработки файла баннера", "Failed to process banner file"), Toast.LENGTH_SHORT).show());
            }
        });
        return true;
    }

    private static String formatPartialGifMessage(boolean isAnimated, boolean trimmed, long usedDurMs, long origDurMs, boolean ru) {
        if (!isAnimated) {
            return org.pixelgram.ui.PixelGramI18n.tr("Гифка слишком тяжёлая — загружен только первый кадр (частично)", "GIF is too large — loaded first frame only (partially)");
        }
        if (trimmed && usedDurMs > 0L && origDurMs > 0L) {
            String usedStr = String.format(Locale.US, "%.1f", usedDurMs / 1000.0);
            String origStr = String.format(Locale.US, "%.1f", origDurMs / 1000.0);
            return ru
                    ? ("Гифка слишком тяжёлая — загружена частично (первые " + usedStr + " с из " + origStr + " с)")
                    : ("GIF is too large — loaded partially (first " + usedStr + "s of " + origStr + "s)");
        }
        if (trimmed) {
            return org.pixelgram.ui.PixelGramI18n.tr("Гифка слишком тяжёлая — загружена частично", "GIF is too large — loaded partially");
        }
        return org.pixelgram.ui.PixelGramI18n.tr("Гифка сжата под 650 КБ и установлена", "GIF compressed under 650 KB and applied");
    }

    private static final long BANNER_APPEAR_MS = 220L;
    private static final ConcurrentHashMap<Long, Long> BANNER_APPEAR_START_MS = new ConcurrentHashMap<>();

    public static boolean drawProfileBanner(Canvas canvas, View host, int width, int height, long userId, boolean isSelf, int fadeBgColor, boolean allowDevExclusive, boolean allowDonorExclusive) {
        if (width <= 0 || height <= 0) return false;
        ProfileInfo info = getCachedProfile(userId, isSelf);
        if (info == null || "none".equals(info.bannerType)) return false;
        if (!isSelf) {
            Long startMs = BANNER_APPEAR_START_MS.get(userId);
            if (startMs != null) {
                long elapsed = SystemClock.uptimeMillis() - startMs;
                if (elapsed >= 0L && elapsed < BANNER_APPEAR_MS) {
                    float t = elapsed / (float) BANNER_APPEAR_MS;
                    float eased = 1f - (1f - t) * (1f - t) * (1f - t);
                    int layer = canvas.saveLayerAlpha(0, 0, width, height, Math.round(255 * eased), Canvas.ALL_SAVE_FLAG);
                    boolean drew = drawProfileBannerInfo(canvas, host, width, height, info, fadeBgColor, allowDevExclusive, allowDonorExclusive);
                    canvas.restoreToCount(layer);
                    if (drew && host != null) {
                        host.postInvalidateOnAnimation();
                    }
                    return drew;
                } else {
                    BANNER_APPEAR_START_MS.remove(userId);
                }
            }
        }
        return drawProfileBannerInfo(canvas, host, width, height, info, fadeBgColor, allowDevExclusive, allowDonorExclusive);
    }

    public static boolean drawProfileBanner(Canvas canvas, View host, int width, int height, long userId, boolean isSelf, int fadeBgColor, boolean allowDevExclusive) {
        return drawProfileBanner(canvas, host, width, height, userId, isSelf, fadeBgColor, allowDevExclusive, allowDevExclusive);
    }

    public static boolean drawProfileBanner(Canvas canvas, View host, int width, int height, long userId, boolean isSelf, int fadeBgColor) {
        return drawProfileBanner(canvas, host, width, height, userId, isSelf, fadeBgColor, false);
    }

    /**
     * Subtle Material 3 tonal ambient backdrop for profiles without a custom banner or native peer color.
     * Smoothly fades into fadeBgColor at the bottom edge with zero harsh seam.
     */
    public static void drawFallbackProfileBackdrop(Canvas canvas, int width, int height, int fadeBgColor) {
        if (width <= 0 || height <= 0) return;
        boolean dark = Theme.isCurrentThemeDark();
        org.pixelgram.ui.M3SchemeGenerator.Roles roles = org.pixelgram.ui.M3SchemeGenerator.getCurrentRoles(dark);
        int bg = fadeBgColor != 0 ? fadeBgColor : Theme.getColor(Theme.key_windowBackgroundGray);

        // Soft tonal vertical wash from surfaceContainerHigh into UI background
        Paint basePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        basePaint.setShader(new LinearGradient(0, 0, 0, height,
                new int[]{roles.surfaceContainerHigh, roles.surfaceContainer, bg},
                new float[]{0f, 0.58f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, width, height, basePaint);

        // Ambient M3 primaryContainer radial aura at top-center (quiet tonal depth, not neon glow)
        int auraCol = org.pixelgram.ui.M3Tokens.withAlpha(roles.primaryContainer, dark ? 86 : 64);
        int auraMid = org.pixelgram.ui.M3Tokens.withAlpha(roles.secondaryContainer, dark ? 34 : 26);
        Paint auraPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        auraPaint.setShader(new RadialGradient(
                width * 0.5f, height * 0.12f, Math.max(width * 0.78f, 1f),
                new int[]{auraCol, auraMid, Color.TRANSPARENT},
                new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, width, height, auraPaint);

        // Fine tonal dot lattice (M3 subtle texture)
        Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        dotPaint.setColor(org.pixelgram.ui.M3Tokens.withAlpha(roles.onSurface, dark ? 14 : 12));
        float d = AndroidUtilities.density;
        int step = Math.max(14, Math.round(20 * d));
        float radius = Math.max(1f, 1.2f * d);
        int maxY = Math.round(height * 0.78f);
        for (int y = step / 2; y <= maxY; y += step) {
            for (int x = step / 2; x <= width; x += step) {
                canvas.drawCircle(x, y, radius, dotPaint);
            }
        }

        // Silky bottom fade into exact profile background
        int r = Color.red(bg), g = Color.green(bg), b = Color.blue(bg);
        Paint bottomFade = new Paint(Paint.ANTI_ALIAS_FLAG);
        bottomFade.setShader(new LinearGradient(0, 0, 0, height,
                new int[]{
                        Color.argb(0, r, g, b),
                        Color.argb(0, r, g, b),
                        Color.argb(110, r, g, b),
                        Color.argb(225, r, g, b),
                        Color.argb(255, r, g, b)
                },
                new float[]{0f, 0.44f, 0.68f, 0.86f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, width, height, bottomFade);
    }

    public static boolean drawProfileBanner(Canvas canvas, View host, int width, int height, long userId, boolean isSelf) {
        return drawProfileBanner(canvas, host, width, height, userId, isSelf, Theme.getColor(Theme.key_windowBackgroundGray));
    }

    public static boolean drawProfileBannerInfo(Canvas canvas, @Nullable View host, int width, int height, ProfileInfo info) {
        return drawProfileBannerInfo(canvas, host, width, height, info, Theme.getColor(Theme.key_windowBackgroundGray));
    }

    public static boolean drawProfileBannerInfo(Canvas canvas, @Nullable View host, int width, int height, ProfileInfo info, int fadeBgColor) {
        return drawProfileBannerInfo(canvas, host, width, height, info, fadeBgColor, false);
    }

    public static boolean drawProfileBannerInfo(Canvas canvas, @Nullable View host, int width, int height, ProfileInfo info, int fadeBgColor, boolean allowDevExclusive) {
        return drawProfileBannerInfo(canvas, host, width, height, info, fadeBgColor, allowDevExclusive, allowDevExclusive);
    }

    private static double seamlessUnit(long periodMs) {
        return (SystemClock.uptimeMillis() % periodMs) / (double) periodMs;
    }

    private static double seamlessPhase(long periodMs) {
        return seamlessUnit(periodMs) * (Math.PI * 2.0);
    }

    public static boolean drawProfileBannerInfo(Canvas canvas, @Nullable View host, int width, int height, ProfileInfo info, int fadeBgColor, boolean allowDevExclusive, boolean allowDonorExclusive) {
        if (info == null || "none".equals(info.bannerType) || width <= 0 || height <= 0) return false;
        int c1 = info.bannerColor != 0 ? info.bannerColor : 0xFF98264E;
        int c2 = info.bannerColor2 != 0 ? info.bannerColor2 : 0xFF3E0019;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

        if ("pattern".equals(info.bannerType) && allowDevExclusive && "dev_aurora".equals(info.bannerPattern)) {
            double ph = seamlessPhase(14000L);
            p.setShader(new LinearGradient(0, 0, width, height,
                    new int[]{0xFF0B0A16, 0xFF19102B, 0xFF120C1A},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);
            p.setShader(null);

            int[] cols = {Color.argb(122, 255, 59, 127), Color.argb(112, 139, 92, 246), Color.argb(96, 56, 189, 248)};
            float[] yFracs = {0.28f, 0.42f, 0.54f};
            float[] amps = {0.11f, 0.13f, 0.09f};
            double[] freqs = {2.0, 2.0, 3.0};
            double[] phases = {ph, -ph + 1.4, 2.0 * ph + 2.7};
            float[] thicks = {0.34f, 0.36f, 0.28f};
            Path ribbon = new Path();
            for (int rIdx = 0; rIdx < 3; rIdx++) {
                float baseY = height * yFracs[rIdx];
                float amp = height * amps[rIdx];
                float bandH = height * thicks[rIdx];
                ribbon.rewind();
                ribbon.moveTo(0, (float) (baseY + Math.sin(phases[rIdx]) * amp));
                int segs = 24;
                for (int i = 1; i <= segs; i++) {
                    double u = i / (double) segs;
                    ribbon.lineTo((float) (width * u), (float) (baseY + Math.sin(u * Math.PI * freqs[rIdx] + phases[rIdx]) * amp));
                }
                for (int i = segs; i >= 0; i--) {
                    double u = i / (double) segs;
                    ribbon.lineTo((float) (width * u), (float) (baseY + bandH + Math.cos(u * Math.PI * (freqs[rIdx] * 0.8) + phases[rIdx]) * (amp * 0.7)));
                }
                ribbon.close();
                int rc = cols[rIdx];
                int cSoft = Color.argb(Color.alpha(rc) / 3, Color.red(rc), Color.green(rc), Color.blue(rc));
                p.setShader(new LinearGradient(0, baseY - amp, width, baseY + bandH,
                        new int[]{cSoft, rc, cSoft}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawPath(ribbon, p);
            }
            p.setShader(null);
            float d = AndroidUtilities.density;
            for (int i = 0; i < 24; i++) {
                float sx = ((i * 73 + 19) % 97) / 97f * width;
                float sy = ((i * 41 + 11) % 68) / 100f * height;
                double tw = 0.35 + 0.65 * (0.5 + 0.5 * Math.sin(2.0 * ph + i * 1.7));
                p.setColor(Color.argb((int) (195 * tw), 255, 245, 255));
                canvas.drawCircle(sx, sy, (i % 3 == 0 ? 1.8f : 1.1f) * d, p);
            }
            drawDevWatermark(canvas, width, height);
            if (host != null) host.postInvalidateOnAnimation();
        } else if ("pattern".equals(info.bannerType) && allowDevExclusive && "dev_blueprint".equals(info.bannerPattern)) {
            double uLoop = seamlessUnit(8000L);
            double ph = uLoop * Math.PI * 2.0;
            p.setShader(new LinearGradient(0, 0, 0, height,
                    new int[]{0xFF0E0A10, 0xFF220C1B, 0xFF140B14},
                    new float[]{0f, 0.42f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);
            p.setShader(null);

            float horizonY = height * 0.34f;
            float vx = width * 0.5f;
            float d = AndroidUtilities.density;
            p.setShader(new RadialGradient(vx, horizonY, Math.max(width * 0.6f, 1f),
                    new int[]{Color.argb(96, 244, 63, 126), Color.argb(34, 245, 158, 11), Color.TRANSPARENT},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);
            p.setShader(null);

            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1f, d));
            p.setColor(Color.argb(62, 255, 122, 168));
            for (int i = -7; i <= 7; i++) {
                float bx = vx + i * (width * 0.14f);
                canvas.drawLine(vx + i * 14f * d, horizonY, bx, height, p);
            }
            for (int i = 0; i < 8; i++) {
                double u = ((i / 8.0) + uLoop * 0.5) % 1.0;
                float y = (float) (horizonY + (height - horizonY) * (u * u));
                p.setColor(Color.argb((int) (30 + 85 * u), 255, 155, 184));
                p.setStrokeWidth((float) Math.max(1f, u * 1.6f * d));
                canvas.drawLine(0, y, width, y, p);
            }
            p.setStyle(Paint.Style.FILL);
            float sweepX = (float) (width * (0.5 + 0.56 * Math.sin(ph)));
            p.setShader(new LinearGradient(sweepX - 72f * d, 0, sweepX + 72f * d, height,
                    new int[]{Color.TRANSPARENT, Color.argb(42, 255, 224, 150), Color.TRANSPARENT},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);
            p.setShader(null);
            drawDevWatermark(canvas, width, height);
            if (host != null) host.postInvalidateOnAnimation();
        } else if ("pattern".equals(info.bannerType) && allowDevExclusive && "dev_prism".equals(info.bannerPattern)) {
            // ★ Dev: Holo Prism — optical glass triangular prism splitting an incident laser into a rainbow fan (seamless 12s)
            double ph = seamlessPhase(12000L);
            float d = AndroidUtilities.density;
            p.setShader(new LinearGradient(0, 0, width, height,
                    new int[]{0xFF06030F, 0xFF120A2A, 0xFF050D1D},
                    new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);

            float cx = width * 0.34f;
            float cy = height * 0.38f;
            float size = Math.min(width, height) * 0.25f;
            float tilt = (float) Math.sin(ph) * 6f;

            // Soft ambient aura around prism
            p.setShader(new RadialGradient(cx, cy, Math.max(size * 2.6f, 1f),
                    new int[]{Color.argb(90, 139, 92, 246), Color.argb(42, 56, 189, 248), Color.TRANSPARENT},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);
            p.setShader(null);

            // Incident white-cyan laser ray entering left face
            float inY = cy + (float) Math.sin(ph) * size * 0.08f;
            float hitX = cx - size * 0.34f;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(7.5f * d);
            p.setColor(Color.argb(58, 186, 230, 253));
            canvas.drawLine(0, inY + size * 0.22f, hitX, inY, p);
            p.setStrokeWidth(2.2f * d);
            p.setColor(Color.argb(235, 248, 252, 255));
            canvas.drawLine(0, inY + size * 0.22f, hitX, inY, p);
            p.setStyle(Paint.Style.FILL);

            // Dispersed rainbow spectral fan exiting right face
            int[] specCols = {
                    Color.rgb(244, 63, 94),
                    Color.rgb(251, 146, 60),
                    Color.rgb(250, 204, 21),
                    Color.rgb(52, 211, 153),
                    Color.rgb(56, 189, 248),
                    Color.rgb(168, 85, 247)
            };
            Path ray = new Path();
            float exitX = cx + size * 0.24f;
            float baseSpread = (float) (0.28 + 0.06 * Math.sin(ph * 2.0));
            for (int i = 0; i < specCols.length; i++) {
                float u = i / (float) (specCols.length - 1);
                float a0 = -baseSpread + u * (baseSpread * 1.95f) + (float) Math.sin(ph) * 0.05f;
                float a1 = a0 + (baseSpread * 2.15f) / specCols.length;
                float y0 = cy - size * 0.14f + u * size * 0.28f;
                float reach = width * 0.85f;
                ray.rewind();
                ray.moveTo(exitX, y0);
                ray.lineTo(exitX + (float) Math.cos(a0) * reach, y0 + (float) Math.sin(a0) * reach);
                ray.lineTo(exitX + (float) Math.cos(a1) * reach, y0 + (float) Math.sin(a1) * reach + 8f * d);
                ray.close();
                int rc = specCols[i];
                p.setShader(new LinearGradient(exitX, y0, width, y0 + (float) Math.sin((a0 + a1) * 0.5f) * reach * 0.7f,
                        new int[]{Color.argb(128, Color.red(rc), Color.green(rc), Color.blue(rc)),
                                  Color.argb(62, Color.red(rc), Color.green(rc), Color.blue(rc)),
                                  Color.argb(0, Color.red(rc), Color.green(rc), Color.blue(rc))},
                        new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawPath(ray, p);
            }
            p.setShader(null);

            // Rotating crystalline triangular glass prism
            canvas.save();
            canvas.translate(cx, cy);
            canvas.rotate(tilt);
            Path tri = new Path();
            tri.moveTo(0f, -size);
            tri.lineTo(size * 0.90f, size * 0.68f);
            tri.lineTo(-size * 0.90f, size * 0.68f);
            tri.close();
            p.setShader(new LinearGradient(-size * 0.8f, -size, size * 0.8f, size * 0.7f,
                    new int[]{Color.argb(115, 224, 242, 254), Color.argb(46, 139, 92, 246), Color.argb(95, 244, 114, 182)},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawPath(tri, p);
            p.setShader(null);
            // Internal refractive facet line
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.2f * d);
            p.setColor(Color.argb(120, 255, 255, 255));
            canvas.drawLine(0f, -size, size * 0.14f, size * 0.68f, p);
            // Glowing crisp outer bevel
            p.setStrokeWidth(4.5f * d);
            p.setColor(Color.argb(48, 125, 211, 252));
            canvas.drawPath(tri, p);
            p.setStrokeWidth(1.8f * d);
            p.setColor(Color.argb(230, 240, 249, 255));
            canvas.drawPath(tri, p);
            p.setStyle(Paint.Style.FILL);
            canvas.restore();

            // Tiny prism diamonds catching spectral light
            for (int i = 0; i < 12; i++) {
                float dx = width * (0.46f + ((i * 53 + 7) % 50) / 100f);
                float dy = height * (0.14f + ((i * 37 + 13) % 54) / 100f);
                double tw = 0.25 + 0.75 * (0.5 + 0.5 * Math.sin(ph * 2.0 + i * 1.5));
                float r = (i % 3 == 0 ? 4.2f : 2.6f) * d;
                int sc = specCols[i % specCols.length];
                p.setColor(Color.argb((int) (210 * tw), Color.red(sc), Color.green(sc), Color.blue(sc)));
                Path dm = new Path();
                dm.moveTo(dx, dy - r);
                dm.lineTo(dx + r * 0.65f, dy);
                dm.lineTo(dx, dy + r);
                dm.lineTo(dx - r * 0.65f, dy);
                dm.close();
                canvas.drawPath(dm, p);
            }
            drawDevWatermark(canvas, width, height);
            if (host != null) host.postInvalidateOnAnimation();
        } else if ("pattern".equals(info.bannerType) && allowDevExclusive && "dev_matrix".equals(info.bannerPattern)) {
            // ★ Dev: Neon Pulse (upgraded) — double-glow concentric radar, flying energy sparks & horizon flare (seamless 9s)
            double uLoop = seamlessUnit(9000L);
            double ph = uLoop * Math.PI * 2.0;
            float d = AndroidUtilities.density;
            p.setShader(new LinearGradient(0, 0, 0, height,
                    new int[]{0xFF0A030F, 0xFF2B0824, 0xFF0D0519},
                    new float[]{0f, 0.44f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);
            p.setShader(null);

            float cx = width * 0.5f;
            float cy = height * 0.36f;
            float maxR = Math.max(width, height) * 0.76f;
            float coreR = maxR * (0.30f + 0.07f * (float) Math.sin(ph * 2.0));
            p.setShader(new RadialGradient(cx, cy, Math.max(coreR, 1f),
                    new int[]{Color.argb(185, 244, 63, 126), Color.argb(95, 245, 158, 11), Color.argb(40, 168, 85, 247), Color.TRANSPARENT},
                    new float[]{0f, 0.45f, 0.78f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);
            p.setShader(null);

            // Double-layer neon radar rings (outer soft glow + crisp inner core)
            p.setStyle(Paint.Style.STROKE);
            for (int i = 0; i < 4; i++) {
                double prog = (uLoop * 2.0 + i * 0.25) % 1.0;
                float r = (float) (maxR * (0.08 + prog * 0.88));
                int a = (int) (Math.sin(prog * Math.PI) * 205);
                int rgb = i % 2 == 0 ? Color.rgb(255, 88, 148) : Color.rgb(251, 191, 36);
                p.setStrokeWidth(Math.max(3f, (float) (7.0 - prog * 3.5) * d));
                p.setColor(Color.argb(a / 4, Color.red(rgb), Color.green(rgb), Color.blue(rgb)));
                canvas.drawCircle(cx, cy, r, p);
                p.setStrokeWidth(Math.max(1.4f, (float) (2.4 - prog * 1.2) * d));
                p.setColor(Color.argb(a, Color.red(rgb), Color.green(rgb), Color.blue(rgb)));
                canvas.drawCircle(cx, cy, r, p);
            }
            p.setStyle(Paint.Style.FILL);
            // Outward radial neon sparks
            for (int i = 0; i < 14; i++) {
                double ang = (i * 2.0 * Math.PI / 14.0) + ph * 0.5;
                double sp = (uLoop * (1 + (i % 2)) + i * 0.17) % 1.0;
                float sr = (float) (maxR * (0.08 + sp * 0.65));
                float sx = cx + (float) Math.cos(ang) * sr;
                float sy = cy + (float) Math.sin(ang) * sr * 0.56f;
                int sa = (int) (Math.sin(sp * Math.PI) * 210);
                p.setColor(i % 2 == 0 ? Color.argb(sa, 255, 224, 150) : Color.argb(sa, 255, 118, 168));
                canvas.drawCircle(sx, sy, (1.4f + (1f - (float) sp) * 1.2f) * d, p);
            }
            // Horizon bloom + crisp beam
            float by = height * (0.35f + 0.03f * (float) Math.sin(ph));
            p.setShader(new LinearGradient(0, by - 12f * d, width, by + 12f * d,
                    new int[]{Color.TRANSPARENT, Color.argb(55, 244, 63, 126), Color.argb(90, 255, 224, 150), Color.argb(55, 168, 85, 247), Color.TRANSPARENT},
                    new float[]{0f, 0.30f, 0.5f, 0.70f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, by - 12f * d, width, by + 12f * d, p);
            p.setShader(new LinearGradient(0, by - 2f * d, width, by + 2f * d,
                    new int[]{Color.TRANSPARENT, Color.argb(215, 255, 130, 178), Color.argb(250, 255, 244, 210), Color.argb(215, 168, 85, 247), Color.TRANSPARENT},
                    new float[]{0f, 0.30f, 0.5f, 0.70f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, by - 1.6f * d, width, by + 1.6f * d, p);
            p.setShader(null);
            drawDevWatermark(canvas, width, height);
            if (host != null) host.postInvalidateOnAnimation();
        } else if ("pattern".equals(info.bannerType) && allowDevExclusive && "dev_blackhole".equals(info.bannerPattern)) {
            // ★ Dev: Black Hole (Interstellar Gargantua style) — gravitational lensing arches, photon ring & rotating plasma disk (seamless 16s)
            double uLoop = seamlessUnit(16000L);
            double ph = uLoop * Math.PI * 2.0;
            float d = AndroidUtilities.density;
            p.setShader(new LinearGradient(0, 0, width, height,
                    new int[]{0xFF020105, 0xFF0B050F, 0xFF030308},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);
            p.setShader(null);

            // Distant deep-space starfield with subtle drift
            for (int i = 0; i < 34; i++) {
                float sx = ((i * 83 + 17) % 97) / 97f * width;
                float sy = ((i * 53 + 11) % 78) / 100f * height;
                double tw = 0.25 + 0.75 * (0.5 + 0.5 * Math.sin(ph * 2.0 + i * 1.37));
                p.setColor(i % 5 == 0 ? Color.argb((int) (215 * tw), 255, 228, 180) : Color.argb((int) (185 * tw), 210, 228, 255));
                canvas.drawCircle(sx, sy, (i % 6 == 0 ? 1.8f : 1.0f) * d, p);
            }

            float cx = width * 0.5f;
            float cy = height * 0.40f;
            float bhR = Math.min(width, height) * 0.19f;
            float diskW = bhR * 3.8f;
            float diskH = bhR * 0.46f;

            // Warm relativistic ambient halo
            p.setShader(new RadialGradient(cx, cy, bhR * 4.2f,
                    new int[]{Color.argb(145, 255, 168, 68), Color.argb(72, 234, 88, 12), Color.argb(32, 126, 34, 206), Color.TRANSPARENT},
                    new float[]{0.14f, 0.36f, 0.65f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);
            p.setShader(null);

            canvas.save();
            canvas.translate(cx, cy);
            canvas.rotate(-10f);

            // 1. Gravitational lensing: bent TOP & BOTTOM glowing disk arches curving around shadow
            RectF lensOuter = new RectF(-bhR * 1.34f, -bhR * 1.32f, bhR * 1.34f, bhR * 1.32f);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            // Soft outer halo arch
            p.setStrokeWidth(bhR * 0.42f);
            p.setColor(Color.argb(105, 249, 115, 22));
            canvas.drawArc(lensOuter, 188, 164, false, p);
            // Crisp white-gold inner lens arch
            p.setStrokeWidth(bhR * 0.14f);
            p.setColor(Color.argb(235, 255, 234, 178));
            canvas.drawArc(lensOuter, 192, 156, false, p);
            // Lower bent arch (subtle warm echo)
            RectF lensBot = new RectF(-bhR * 1.24f, -bhR * 1.22f, bhR * 1.24f, bhR * 1.22f);
            p.setStrokeWidth(bhR * 0.24f);
            p.setColor(Color.argb(85, 234, 88, 12));
            canvas.drawArc(lensBot, 12, 156, false, p);
            p.setStrokeWidth(bhR * 0.08f);
            p.setColor(Color.argb(190, 255, 210, 120));
            canvas.drawArc(lensBot, 18, 144, false, p);

            // 2. Event horizon pure black shadow
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF010103);
            canvas.drawCircle(0, 0, bhR * 1.03f, p);

            // 3. Razor-thin glowing photon ring framing the shadow
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1.8f, 2.2f * d));
            p.setColor(Color.argb(230, 255, 242, 200));
            canvas.drawCircle(0, 0, bhR * 1.04f, p);
            p.setStrokeWidth(Math.max(3f, 5.5f * d));
            p.setColor(Color.argb(82, 251, 146, 60));
            canvas.drawCircle(0, 0, bhR * 1.08f, p);

            // 4. Front accretion disk bands crossing in front of the black hole
            RectF diskRect = new RectF(-diskW, -diskH, diskW, diskH);
            p.setStrokeWidth(bhR * 0.44f);
            p.setShader(new LinearGradient(-diskW, 0, diskW, 0,
                    new int[]{Color.TRANSPARENT, Color.argb(150, 217, 70, 39), Color.argb(230, 251, 191, 36), Color.argb(245, 255, 247, 214), Color.argb(225, 249, 115, 22), Color.argb(120, 168, 85, 247), Color.TRANSPARENT},
                    new float[]{0f, 0.16f, 0.36f, 0.50f, 0.66f, 0.85f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawArc(diskRect, 0, 180, false, p);
            p.setStrokeWidth(bhR * 0.13f);
            p.setColor(Color.argb(245, 255, 248, 220));
            p.setShader(new LinearGradient(-diskW * 0.88f, 0, diskW * 0.88f, 0,
                    new int[]{Color.TRANSPARENT, Color.argb(210, 255, 205, 110), Color.argb(255, 255, 252, 240), Color.argb(200, 255, 180, 80), Color.TRANSPARENT},
                    new float[]{0f, 0.25f, 0.5f, 0.75f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawArc(diskRect, 0, 180, false, p);
            p.setShader(null);

            // 5. Orbiting plasma streaks sliding seamlessly across the accretion disk
            for (int i = 0; i < 16; i++) {
                double ang = (ph * (i % 2 == 0 ? 1.0 : 2.0) + i * (Math.PI * 2.0 / 16.0));
                float px = (float) (Math.cos(ang) * diskW * (0.45 + (i % 4) * 0.12));
                float py = (float) (Math.sin(ang) * diskH * (0.72 + (i % 3) * 0.16));
                if (Math.sin(ang) > -0.15) {
                    int a = (int) (130 + 115 * Math.max(0.0, Math.sin(ang)));
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(Color.argb(a, 255, 236, 178));
                    canvas.drawCircle(px, py, (1.5f + (i % 3) * 0.8f) * d, p);
                }
            }
            p.setStrokeCap(Paint.Cap.BUTT);
            p.setStyle(Paint.Style.FILL);
            canvas.restore();

            drawDevWatermark(canvas, width, height);
            if (host != null) host.postInvalidateOnAnimation();
        } else if ("pattern".equals(info.bannerType) && allowDevExclusive && "dev_galaxy".equals(info.bannerPattern)) {
            // ★ Dev: Quasar (upgraded) — double-glow spiral accretion arms + star clusters + glowing core (seamless 16s)
            double ph = seamlessPhase(16000L);
            float d = AndroidUtilities.density;
            p.setShader(new LinearGradient(0, 0, width, height,
                    new int[]{0xFF04020B, 0xFF170833, 0xFF061128},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);

            float cx = width * 0.5f;
            float cy = height * 0.38f;
            float maxR = Math.max(width, height) * 0.56f;
            p.setShader(new RadialGradient(cx, cy, Math.max(maxR, 1f),
                    new int[]{Color.argb(175, 251, 191, 36), Color.argb(145, 168, 85, 247), Color.argb(72, 56, 189, 248), Color.TRANSPARENT},
                    new float[]{0f, 0.28f, 0.62f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);
            p.setShader(null);

            canvas.save();
            canvas.translate(cx, cy);
            canvas.rotate(-14f);
            for (int arm = 0; arm < 3; arm++) {
                double baseA = ph + arm * (Math.PI * 2.0 / 3.0);
                Path sp = new Path();
                for (int s = 0; s <= 30; s++) {
                    double u = s / 30.0;
                    double ang = baseA + u * 2.95;
                    float rx = (float) (maxR * (0.14 + u * 0.84));
                    float ry = rx * 0.34f;
                    float x = (float) (Math.cos(ang) * rx);
                    float y = (float) (Math.sin(ang) * ry);
                    if (s == 0) sp.moveTo(x, y);
                    else sp.lineTo(x, y);
                }
                int armRgb = arm == 0 ? Color.rgb(253, 224, 142) : (arm == 1 ? Color.rgb(192, 132, 252) : Color.rgb(56, 189, 248));
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.ROUND);
                // Soft wide nebula glow arm
                p.setStrokeWidth(7.5f * d);
                p.setColor(Color.argb(46, Color.red(armRgb), Color.green(armRgb), Color.blue(armRgb)));
                canvas.drawPath(sp, p);
                // Crisp bright spiral filament
                p.setStrokeWidth(2.4f * d);
                p.setColor(Color.argb(175, Color.red(armRgb), Color.green(armRgb), Color.blue(armRgb)));
                canvas.drawPath(sp, p);
                // Star knots along arm
                p.setStyle(Paint.Style.FILL);
                for (int k = 1; k <= 4; k++) {
                    double ku = k / 5.0;
                    double ang = baseA + ku * 2.95;
                    float kx = (float) (Math.cos(ang) * maxR * (0.14 + ku * 0.84));
                    float ky = (float) (Math.sin(ang) * maxR * (0.14 + ku * 0.84) * 0.34f);
                    p.setColor(Color.argb(215, 255, 250, 240));
                    canvas.drawCircle(kx, ky, (1.2f + (k % 2) * 0.7f) * d, p);
                }
            }
            p.setStyle(Paint.Style.FILL);
            float coreR = (11f + 2.8f * (float) Math.sin(ph * 2.0)) * d;
            p.setShader(new RadialGradient(0, 0, coreR * 2.8f,
                    new int[]{Color.argb(255, 255, 252, 240), Color.argb(200, 244, 114, 182), Color.argb(75, 168, 85, 247), Color.TRANSPARENT},
                    new float[]{0f, 0.35f, 0.65f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(0, 0, coreR * 2.8f, p);
            p.setShader(null);
            canvas.restore();

            for (int i = 0; i < 34; i++) {
                float sx = ((i * 79 + 13) % 97) / 97f * width;
                float sy = ((i * 47 + 7) % 72) / 100f * height;
                double tw = 0.25 + 0.75 * (0.5 + 0.5 * Math.sin(ph * 2.0 + i * 1.3));
                p.setColor(i % 4 == 0 ? Color.argb((int) (220 * tw), 255, 226, 160) : Color.argb((int) (210 * tw), 224, 242, 254));
                canvas.drawCircle(sx, sy, (i % 5 == 0 ? 2.0f : 1.1f) * d, p);
            }
            drawDevWatermark(canvas, width, height);
            if (host != null) host.postInvalidateOnAnimation();
        } else if ("pattern".equals(info.bannerType) && allowDevExclusive && "dev_ember".equals(info.bannerPattern)) {
            // ★ Dev: Plasma Arc — dual-pole high-voltage magnetic plasma arcs with vertical corona plumes (seamless 10s)
            double uLoop = seamlessUnit(10000L);
            double ph = uLoop * Math.PI * 2.0;
            float d = AndroidUtilities.density;
            p.setShader(new LinearGradient(0, 0, 0, height,
                    new int[]{0xFF0A0208, 0xFF23060F, 0xFF0F040C},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);

            float lx = width * 0.14f;
            float rx = width * 0.86f;
            float py = height * 0.36f;

            // Vertical solar corona pillars behind the two poles
            for (int pole = 0; pole < 2; pole++) {
                float px = pole == 0 ? lx : rx;
                float pulse = 0.85f + 0.15f * (float) Math.sin(ph * 2.0 + pole * Math.PI);
                p.setShader(new RadialGradient(px, py, Math.max(height * 0.62f * pulse, 1f),
                        new int[]{Color.argb(185, 255, 224, 150), Color.argb(120, 249, 115, 22), Color.argb(46, 225, 29, 72), Color.TRANSPARENT},
                        new float[]{0f, 0.25f, 0.58f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawRect(0, 0, width, height, p);
                // Vertical ionization column
                p.setShader(new LinearGradient(px - 28f * d, 0, px + 28f * d, 0,
                        new int[]{Color.TRANSPARENT, Color.argb(45, 251, 146, 60), Color.TRANSPARENT},
                        new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawRect(px - 28f * d, 0, px + 28f * d, height, p);
            }
            p.setShader(null);

            // 4 high-voltage multi-harmonic plasma discharge arcs spanning between the poles
            Path arc = new Path();
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            int[] arcCols = {
                    Color.rgb(249, 115, 22),
                    Color.rgb(244, 63, 94),
                    Color.rgb(192, 38, 211),
                    Color.rgb(253, 224, 142)
            };
            int segs = 28;
            for (int k = 0; k < 4; k++) {
                arc.rewind();
                double dir = (k % 2 == 0) ? 1.0 : -1.0;
                float archSign = (k < 2) ? -1f : 1f;
                float archH = height * (0.14f + (k % 2) * 0.12f);
                for (int i = 0; i <= segs; i++) {
                    double u = i / (double) segs;
                    float env = (float) Math.sin(u * Math.PI);
                    float x = lx + (rx - lx) * (float) u;
                    float jitter = (float) (
                            Math.sin(u * Math.PI * 5.0 + ph * 3.0 * dir + k * 1.4) * 10.0
                            + Math.sin(u * Math.PI * 11.0 - ph * 5.0 + k * 2.1) * 4.5
                    ) * d * env;
                    float y = py + archSign * archH * env * (0.72f + 0.28f * (float) Math.sin(ph * 2.0 + k)) + jitter;
                    if (i == 0) arc.moveTo(x, y);
                    else arc.lineTo(x, y);
                }
                int rgb = arcCols[k];
                p.setStrokeWidth(7.5f * d);
                p.setColor(Color.argb(56, Color.red(rgb), Color.green(rgb), Color.blue(rgb)));
                canvas.drawPath(arc, p);
                p.setStrokeWidth(2.6f * d);
                p.setColor(Color.argb(185, Color.red(rgb), Color.green(rgb), Color.blue(rgb)));
                canvas.drawPath(arc, p);
                p.setStrokeWidth(1.1f * d);
                p.setColor(Color.argb(235, 255, 250, 235));
                canvas.drawPath(arc, p);
            }

            // Pole rings + white-hot nuclei
            p.setStyle(Paint.Style.FILL);
            for (int pole = 0; pole < 2; pole++) {
                float px = pole == 0 ? lx : rx;
                float rCore = (7.5f + 1.8f * (float) Math.sin(ph * 3.0 + pole * 1.5)) * d;
                p.setColor(Color.argb(255, 255, 250, 232));
                canvas.drawCircle(px, py, rCore, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1.3f * d);
                p.setColor(Color.argb(165, 253, 186, 116));
                canvas.drawCircle(px, py, rCore * 2.1f, p);
                p.setStyle(Paint.Style.FILL);
            }

            // Ionized sparks orbiting poles along magnetic loops
            for (int i = 0; i < 16; i++) {
                int pole = i % 2;
                float cxp = pole == 0 ? lx : rx;
                double ang = ph * (pole == 0 ? 2.0 : -2.0) + i * (Math.PI * 2.0 / 8.0);
                float rxO = (22f + (i % 4) * 14f) * d;
                float ryO = (14f + (i % 3) * 12f) * d;
                float sx = cxp + (float) Math.cos(ang) * rxO;
                float sy = py + (float) Math.sin(ang) * ryO;
                p.setColor(Color.argb(210, 255, 232, 175));
                canvas.drawCircle(sx, sy, (1.2f + (i % 2) * 0.7f) * d, p);
            }
            drawDevWatermark(canvas, width, height);
            if (host != null) host.postInvalidateOnAnimation();
        } else if ("pattern".equals(info.bannerType) && allowDonorExclusive && "donor_gold".equals(info.bannerPattern)) {
            // ✦ Supporter: Liquid Gold — sculpted 24K molten gold organic contour pools & kintsugi veins (seamless 14s)
            double ph = seamlessPhase(14000L);
            float d = AndroidUtilities.density;
            p.setShader(new LinearGradient(0, 0, width, height,
                    new int[]{0xFF100B06, 0xFF24170B, 0xFF0B0805},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);

            // Diagonal warm specular molten wash
            float sx = width * (0.5f + 0.36f * (float) Math.sin(ph));
            p.setShader(new RadialGradient(sx, height * 0.28f, Math.max(width * 0.7f, 1f),
                    new int[]{Color.argb(95, 245, 185, 72), Color.argb(35, 180, 118, 30), Color.TRANSPARENT},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);
            p.setShader(null);

            // 3 asymmetric concentric molten-gold organic blob pools (no horizontal sine ribbons!)
            float[] bcx = {0.22f, 0.78f, 0.52f};
            float[] bcy = {0.30f, 0.28f, 0.56f};
            float[] brBase = {0.34f, 0.30f, 0.26f};
            Path blob = new Path();
            for (int m = 0; m < 3; m++) {
                float cxm = width * (bcx[m] + 0.04f * (float) Math.sin(ph + m * 2.0));
                float cym = height * (bcy[m] + 0.04f * (float) Math.cos(ph + m * 1.6));
                float maxR = Math.min(width, height) * brBase[m] * 1.45f;
                for (int ring = 3; ring >= 0; ring--) {
                    float rr = maxR * (0.42f + ring * 0.22f);
                    blob.rewind();
                    int steps = 36;
                    for (int i = 0; i <= steps; i++) {
                        double theta = (Math.PI * 2.0 * i) / steps;
                        double wobble = 1.0
                                + 0.16 * Math.cos(3.0 * theta + ph * (m % 2 == 0 ? 1.0 : -1.0) + m + ring * 0.25)
                                + 0.09 * Math.sin(2.0 * theta - ph + ring * 0.4);
                        float x = (float) (cxm + Math.cos(theta) * rr * wobble * 1.32);
                        float y = (float) (cym + Math.sin(theta) * rr * wobble * 0.88);
                        if (i == 0) blob.moveTo(x, y);
                        else blob.lineTo(x, y);
                    }
                    blob.close();
                    if (ring == 3) {
                        p.setStyle(Paint.Style.FILL);
                        p.setShader(new RadialGradient(cxm - rr * 0.25f, cym - rr * 0.25f, Math.max(rr * 1.6f, 1f),
                                new int[]{Color.argb(120, 198, 134, 42), Color.argb(60, 88, 52, 14), Color.TRANSPARENT},
                                new float[]{0f, 0.65f, 1f}, Shader.TileMode.CLAMP));
                        canvas.drawPath(blob, p);
                        p.setShader(null);
                    }
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth((ring == 0 ? 2.1f : 1.25f) * d);
                    int alpha = 215 - ring * 44;
                    p.setColor(ring % 2 == 0
                            ? Color.argb(alpha, 255, 228, 148)
                            : Color.argb(alpha, 217, 155, 52));
                    canvas.drawPath(blob, p);
                }
            }
            p.setStyle(Paint.Style.FILL);
            // Floating gold-leaf specks
            for (int i = 0; i < 16; i++) {
                float gx = ((i * 71 + 19) % 97) / 97f * width;
                float gy = ((i * 41 + 7) % 68) / 100f * height;
                double tw = 0.25 + 0.75 * (0.5 + 0.5 * Math.sin(ph * 2.0 + i * 1.7));
                p.setColor(Color.argb((int) (220 * tw), 255, 232, 160));
                canvas.drawRect(gx - 1.5f * d, gy - 0.8f * d, gx + 1.5f * d, gy + 0.8f * d, p);
            }
            drawRoleWatermark(canvas, width, height, "SUPPORTER", Color.argb(155, 45, 212, 191));
            if (host != null) host.postInvalidateOnAnimation();
        } else if ("pattern".equals(info.bannerType) && allowDonorExclusive && "donor_velvet".equals(info.bannerPattern)) {
            // ✦ Supporter: Royal Velvet (upgraded) — moving spotlight shafts + rising golden champagne bokeh (seamless 14s)
            double uLoop = seamlessUnit(14000L);
            double ph = uLoop * Math.PI * 2.0;
            float d = AndroidUtilities.density;
            p.setShader(new LinearGradient(0, 0, width, height,
                    new int[]{0xFF280518, 0xFF5D0E2E, 0xFF1A030E},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);
            float lx = width * (0.5f + 0.24f * (float) Math.sin(ph));
            float ly = height * 0.22f;
            p.setShader(new RadialGradient(lx, ly, Math.max(width * 0.78f, 1f),
                    new int[]{Color.argb(155, 255, 196, 118), Color.argb(82, 217, 75, 119), Color.TRANSPARENT},
                    new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);
            // Soft volumetric spotlight beams fanning down
            Path beam = new Path();
            for (int bIdx = -1; bIdx <= 1; bIdx++) {
                float ox = lx + bIdx * width * 0.08f;
                float bx = width * 0.5f + bIdx * width * 0.34f + (float) Math.sin(ph + bIdx) * width * 0.08f;
                beam.rewind();
                beam.moveTo(ox - 10f * d, 0);
                beam.lineTo(ox + 10f * d, 0);
                beam.lineTo(bx + 42f * d, height);
                beam.lineTo(bx - 42f * d, height);
                beam.close();
                p.setShader(new LinearGradient(0, 0, 0, height,
                        new int[]{Color.argb(38, 255, 224, 160), Color.TRANSPARENT},
                        new float[]{0f, 0.9f}, Shader.TileMode.CLAMP));
                canvas.drawPath(beam, p);
            }
            p.setShader(null);
            for (int i = 0; i < 20; i++) {
                int mult = 1 + (i % 2);
                double u = (uLoop * mult + (i * 0.173)) % 1.0;
                float bx = ((i * 53 + 17) % 97) / 97f * width + (float) Math.sin(ph + i) * 14f * d;
                float by = height * (0.85f - (float) u * 0.90f);
                float br = (2.8f + (i % 4) * 2.4f) * d;
                int alpha = (int) (Math.sin(u * Math.PI) * 155);
                if (i % 3 == 0) {
                    p.setColor(Color.argb(alpha / 3, 255, 218, 130));
                    canvas.drawCircle(bx, by, br * 1.8f, p);
                    p.setColor(Color.argb(alpha, 255, 232, 168));
                    canvas.drawCircle(bx, by, br, p);
                } else {
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(Math.max(1f, 1.4f * d));
                    p.setColor(Color.argb(alpha, 255, 224, 158));
                    canvas.drawCircle(bx, by, br * 1.25f, p);
                    p.setStyle(Paint.Style.FILL);
                }
            }
            drawRoleWatermark(canvas, width, height, "SUPPORTER", Color.argb(155, 45, 212, 191));
            if (host != null) host.postInvalidateOnAnimation();
        } else if ("pattern".equals(info.bannerType) && allowDonorExclusive && "donor_emerald".equals(info.bannerPattern)) {
            // ✦ Supporter: Emerald Crystal — faceted cut emerald gemstone planes & shimmering light sweeps (seamless 14s)
            double ph = seamlessPhase(14000L);
            float d = AndroidUtilities.density;
            p.setShader(new LinearGradient(0, 0, width, height,
                    new int[]{0xFF01130F, 0xFF053026, 0xFF021614},
                    new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);

            // Overhead glint sweeping across the cut facets
            float lx = width * (0.5f + 0.42f * (float) Math.sin(ph));
            p.setShader(new RadialGradient(lx, height * 0.22f, Math.max(width * 0.72f, 1f),
                    new int[]{Color.argb(115, 110, 231, 183), Color.argb(46, 16, 185, 129), Color.TRANSPARENT},
                    new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);
            p.setShader(null);

            // Faceted geometric emerald crystal grid (triangles & diamond cuts, zero sine waves!)
            Path facet = new Path();
            float[] fxCenters = {0.14f, 0.38f, 0.64f, 0.86f, 0.27f, 0.52f, 0.76f};
            float[] fyCenters = {0.26f, 0.34f, 0.28f, 0.38f, 0.56f, 0.52f, 0.58f};
            float[] fRadii    = {0.20f, 0.26f, 0.24f, 0.21f, 0.22f, 0.27f, 0.20f};
            for (int c = 0; c < fxCenters.length; c++) {
                float cx = width * fxCenters[c];
                float cy = height * fyCenters[c];
                float rr = Math.min(width, height) * fRadii[c];
                double rot = ph * (c % 2 == 0 ? 0.5 : -0.5) + c * 0.9;
                int sides = 6;
                for (int s = 0; s < sides; s++) {
                    double a0 = rot + s * (Math.PI * 2.0 / sides);
                    double a1 = rot + (s + 1) * (Math.PI * 2.0 / sides);
                    facet.rewind();
                    facet.moveTo(cx, cy);
                    facet.lineTo(cx + (float) Math.cos(a0) * rr * 1.18f, cy + (float) Math.sin(a0) * rr * 0.92f);
                    facet.lineTo(cx + (float) Math.cos(a1) * rr * 1.18f, cy + (float) Math.sin(a1) * rr * 0.92f);
                    facet.close();
                    double spec = 0.5 + 0.5 * Math.cos(a0 - ph * 2.0 + c * 0.8);
                    int fillA = (int) (18 + spec * 78);
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(s % 2 == 0
                            ? Color.argb(fillA, 16, 185, 129)
                            : Color.argb(fillA, 45, 212, 191));
                    canvas.drawPath(facet, p);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(Math.max(1f, 1.05f * d));
                    p.setColor(Color.argb((int) (35 + spec * 110), 167, 243, 208));
                    canvas.drawPath(facet, p);
                }
            }
            p.setStyle(Paint.Style.FILL);
            // Crisp diagonal facet highlight sweep
            float swX = width * (0.5f + 0.58f * (float) Math.sin(ph - 0.5));
            p.setShader(new LinearGradient(swX - 55f * d, 0, swX + 55f * d, height,
                    new int[]{Color.TRANSPARENT, Color.argb(46, 209, 250, 229), Color.TRANSPARENT},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);
            p.setShader(null);
            drawRoleWatermark(canvas, width, height, "SUPPORTER", Color.argb(155, 45, 212, 191));
            if (host != null) host.postInvalidateOnAnimation();
        } else if ("pattern".equals(info.bannerType) && allowDonorExclusive && "donor_pearl".equals(info.bannerPattern)) {
            // ✦ Supporter: Rose Pearl (upgraded) — luminous mother-of-pearl orbs, satin sweep & soft diamond sparkles (seamless 14s)
            double ph = seamlessPhase(14000L);
            float d = AndroidUtilities.density;
            p.setShader(new LinearGradient(0, 0, width, height,
                    new int[]{0xFF28162D, 0xFF472342, 0xFF231938},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);
            float[] px = {0.22f, 0.78f, 0.50f, 0.36f, 0.66f};
            float[] py = {0.24f, 0.28f, 0.44f, 0.58f, 0.54f};
            int[] cols = {
                    Color.argb(165, 251, 207, 232),
                    Color.argb(158, 221, 214, 254),
                    Color.argb(148, 253, 230, 138),
                    Color.argb(138, 186, 230, 253),
                    Color.argb(144, 249, 168, 212)
            };
            double[] fx = {1.0, -1.0, 2.0, -1.0, 1.0};
            double[] fy = {1.0, 2.0, -1.0, 2.0, -2.0};
            float radBase = Math.max(width, height) * 0.42f;
            for (int i = 0; i < 5; i++) {
                float ox = width * (px[i] + 0.14f * (float) Math.sin(ph * fx[i] + i * 1.25));
                float oy = height * (py[i] + 0.11f * (float) Math.cos(ph * fy[i] + i * 1.6));
                float rr = radBase * (0.85f + 0.15f * (float) Math.sin(ph * 2.0 + i));
                int rc = cols[i];
                p.setShader(new RadialGradient(ox, oy, Math.max(rr, 1f), rc, Color.argb(0, Color.red(rc), Color.green(rc), Color.blue(rc)), Shader.TileMode.CLAMP));
                canvas.drawRect(0, 0, width, height, p);
            }
            // Satin sheen sweep
            float sx = (float) (width * (0.5 + 0.46 * Math.sin(ph)));
            float sw = Math.max(64f, width * 0.28f);
            p.setShader(new LinearGradient(sx - sw, 0, sx + sw, height,
                    new int[]{Color.TRANSPARENT, Color.argb(46, 255, 245, 252), Color.TRANSPARENT},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);
            p.setShader(null);
            for (int i = 0; i < 16; i++) {
                float spx = ((i * 57 + 29) % 97) / 97f * width;
                float spy = ((i * 39 + 11) % 64) / 100f * height;
                double tw = 0.25 + 0.75 * (0.5 + 0.5 * Math.sin(ph * 2.0 + i * 1.9));
                float r = (i % 4 == 0 ? 4.2f : 2.2f) * d;
                p.setColor(Color.argb((int) (220 * tw), 255, 248, 252));
                canvas.drawLine(spx - r, spy, spx + r, spy, p);
                canvas.drawLine(spx, spy - r, spx, spy + r, p);
                canvas.drawCircle(spx, spy, 1.1f * d, p);
            }
            drawRoleWatermark(canvas, width, height, "SUPPORTER", Color.argb(155, 45, 212, 191));
            if (host != null) host.postInvalidateOnAnimation();
        } else if ("pattern".equals(info.bannerType) && "free_sunset".equals(info.bannerPattern)) {
            // Free animated banner #1: Sunset Drift — warm plum-coral horizon, breathing sun glow & drifting cloud waves (seamless 14s)
            double ph = seamlessPhase(14000L);
            float d = AndroidUtilities.density;
            p.setShader(new LinearGradient(0, 0, 0, height,
                    new int[]{0xFF231130, 0xFF6B2446, 0xFFBF5A48, 0xFFF2A65A},
                    new float[]{0f, 0.36f, 0.68f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);
            float sunX = width * (0.5f + 0.14f * (float) Math.sin(ph));
            float sunY = height * (0.46f + 0.03f * (float) Math.cos(ph));
            float sunR = Math.min(width, height) * (0.42f + 0.04f * (float) Math.sin(ph * 2.0));
            p.setShader(new RadialGradient(sunX, sunY, Math.max(sunR, 1f),
                    new int[]{Color.argb(175, 255, 232, 168), Color.argb(95, 249, 115, 92), Color.TRANSPARENT},
                    new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);
            p.setShader(null);
            Path cloud = new Path();
            int[] cols = {Color.argb(92, 66, 20, 62), Color.argb(118, 36, 14, 46)};
            for (int rIdx = 0; rIdx < 2; rIdx++) {
                float baseY = height * (0.52f + rIdx * 0.15f);
                float amp = height * (0.06f + rIdx * 0.02f);
                double wph = (rIdx == 0 ? ph : -ph) + rIdx * 2.0;
                cloud.rewind();
                cloud.moveTo(0, height);
                for (int i = 0; i <= 20; i++) {
                    double u = i / 20.0;
                    cloud.lineTo((float) (width * u), (float) (baseY + Math.sin(u * Math.PI * 2.0 + wph) * amp));
                }
                cloud.lineTo(width, height);
                cloud.close();
                p.setColor(cols[rIdx]);
                canvas.drawPath(cloud, p);
            }
            for (int i = 0; i < 14; i++) {
                float sx = ((i * 73 + 11) % 97) / 97f * width;
                float sy = ((i * 31 + 7) % 42) / 100f * height;
                double tw = 0.25 + 0.75 * (0.5 + 0.5 * Math.sin(ph * 2.0 + i * 1.4));
                p.setColor(Color.argb((int) (180 * tw), 255, 244, 224));
                canvas.drawCircle(sx, sy, (i % 4 == 0 ? 1.8f : 1.0f) * d, p);
            }
            if (host != null) host.postInvalidateOnAnimation();
        } else if ("pattern".equals(info.bannerType) && "free_ocean".equals(info.bannerPattern)) {
            // Free animated banner #2: Moonlit Sea — twilight sky, glowing moon, coastal ridge & rippling moon-path reflection (seamless 14s)
            double ph = seamlessPhase(14000L);
            float d = AndroidUtilities.density;
            float horizonY = height * 0.46f;

            // 1. Night sky gradient
            p.setShader(new LinearGradient(0, 0, 0, Math.max(horizonY, 1f),
                    new int[]{0xFF030816, 0xFF071B36, 0xFF103556},
                    new float[]{0f, 0.58f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, horizonY, p);

            // 2. Twinkling stars strictly in upper sky
            p.setShader(null);
            for (int i = 0; i < 20; i++) {
                float sx = ((i * 73 + 11) % 97) / 97f * width;
                float sy = ((i * 29 + 5) % 40) / 100f * height;
                double tw = 0.2 + 0.8 * (0.5 + 0.5 * Math.sin(ph * 2.0 + i * 1.9));
                p.setColor(Color.argb((int) (200 * tw), 224, 242, 254));
                canvas.drawCircle(sx, sy, (i % 5 == 0 ? 1.7f : 0.95f) * d, p);
            }

            // 3. Glowing moon & atmospheric halo
            float moonX = width * 0.72f;
            float moonY = height * 0.21f;
            float moonR = Math.max(8f * d, Math.min(width, height) * 0.095f);
            p.setShader(new RadialGradient(moonX, moonY, moonR * 4.4f,
                    new int[]{Color.argb(120, 186, 230, 253), Color.argb(42, 56, 189, 248), Color.TRANSPARENT},
                    new float[]{0f, 0.46f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(moonX, moonY, moonR * 4.4f, p);
            p.setShader(null);
            p.setColor(0xFFF0F9FF);
            canvas.drawCircle(moonX, moonY, moonR, p);

            // 4. Deep moonlit water surface below horizon
            p.setShader(new LinearGradient(0, horizonY, 0, height,
                    new int[]{0xFF0A2C4A, 0xFF041729, 0xFF020B16},
                    new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, horizonY, width, height, p);
            p.setShader(null);

            // 5. Distant dark coastal island silhouette on left & far right
            Path ridge = new Path();
            ridge.moveTo(0, horizonY);
            ridge.lineTo(0, horizonY - height * 0.08f);
            ridge.quadTo(width * 0.14f, horizonY - height * 0.13f, width * 0.30f, horizonY - height * 0.02f);
            ridge.quadTo(width * 0.42f, horizonY - height * 0.04f, width * 0.50f, horizonY);
            ridge.close();
            p.setColor(0xFF040E1C);
            canvas.drawPath(ridge, p);

            // 6. Calm luminous horizon line
            p.setShader(new LinearGradient(moonX - width * 0.35f, horizonY, moonX + width * 0.35f, horizonY,
                    new int[]{Color.TRANSPARENT, Color.argb(115, 186, 230, 253), Color.TRANSPARENT},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, horizonY - 1f * d, width, horizonY + 1.5f * d, p);
            p.setShader(null);

            // 7. Vertical shimmering moon-path reflection bars on the water
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            int rows = 14;
            for (int rIdx = 0; rIdx < rows; rIdx++) {
                float u = rIdx / (float) (rows - 1);
                float ry = horizonY + 4f * d + u * (height * 0.42f);
                float sway = (float) Math.sin(ph * (rIdx % 2 == 0 ? 2.0 : -2.0) + rIdx * 0.85) * (5f + u * 16f) * d;
                float halfW = (10f + u * 48f) * d * (0.76f + 0.24f * (float) Math.sin(ph * 3.0 + rIdx));
                int a = (int) ((210 - u * 135) * (0.72 + 0.28 * Math.cos(ph * 2.0 + rIdx * 1.1)));
                p.setStrokeWidth((1.5f + u * 2.1f) * d);
                p.setColor(Color.argb(Math.max(16, a), 186, 230, 253));
                canvas.drawLine(moonX + sway - halfW, ry, moonX + sway + halfW, ry, p);
            }
            p.setStyle(Paint.Style.FILL);
            if (host != null) host.postInvalidateOnAnimation();
        } else if ("solid".equals(info.bannerType)) {
            p.setColor(c1);
            canvas.drawRect(0, 0, width, height, p);
            Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
            sheen.setShader(new RadialGradient(width * 0.5f, 0, Math.max(width * 0.85f, 1f),
                    Color.argb(38, 255, 255, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, sheen);
        } else if ("pattern".equals(info.bannerType)) {
            p.setShader(new LinearGradient(0, 0, width, height, c1, c2, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);
            p.setShader(null);
            boolean light = Color.red(c1) * 0.299 + Color.green(c1) * 0.587 + Color.blue(c1) * 0.114 > 155;
            int patCol = light ? Color.argb(42, 0, 0, 0) : Color.argb(42, 255, 255, 255);
            p.setColor(patCol);
            float d = AndroidUtilities.density;
            if ("grid".equals(info.bannerPattern)) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(1f, d));
                int step = Math.max(12, Math.round(22 * d));
                for (int x = 0; x <= width; x += step) canvas.drawLine(x, 0, x, height, p);
                for (int y = 0; y <= height; y += step) canvas.drawLine(0, y, width, y, p);
            } else if ("dots".equals(info.bannerPattern)) {
                p.setStyle(Paint.Style.FILL);
                int step = Math.max(12, Math.round(18 * d));
                float r = 2f * d;
                for (int y = step / 2; y <= height; y += step) {
                    for (int x = step / 2; x <= width; x += step) {
                        canvas.drawCircle(x, y, r, p);
                    }
                }
            } else if ("diagonal".equals(info.bannerPattern)) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2f * d);
                int step = Math.max(12, Math.round(20 * d));
                for (int x = -height; x < width + height; x += step) {
                    canvas.drawLine(x, 0, x - height, height, p);
                }
            } else if ("waves".equals(info.bannerPattern)) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2f * d);
                int stepY = Math.max(14, Math.round(24 * d));
                Path wave = new Path();
                for (int y = stepY / 2; y <= height + stepY; y += stepY) {
                    wave.rewind();
                    wave.moveTo(0, y);
                    for (int x = 0; x <= width + 24; x += 24) {
                        float dy = (float) Math.sin(x * 0.045) * 6f * d;
                        wave.lineTo(x, y + dy);
                    }
                    canvas.drawPath(wave, p);
                }
            } else if ("circles".equals(info.bannerPattern)) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1.5f * d);
                float cx = width / 2f;
                float cy = height / 2f;
                int maxR = Math.max(width, height);
                int step = Math.max(16, Math.round(26 * d));
                for (int r = step; r < maxR; r += step) {
                    canvas.drawCircle(cx, cy, r, p);
                }
            }
        } else if ("image".equals(info.bannerType) && !TextUtils.isEmpty(info.bannerMediaPath)) {
            Bitmap bmp = BITMAP_CACHE.get(info.bannerMediaPath);
            if (bmp == null || bmp.isRecycled()) {
                File f = new File(info.bannerMediaPath);
                if (f.isFile()) {
                    bmp = BitmapFactory.decodeFile(info.bannerMediaPath);
                    if (bmp != null) BITMAP_CACHE.put(info.bannerMediaPath, bmp);
                }
            }
            if (bmp != null && !bmp.isRecycled()) {
                float imgRatio = bmp.getWidth() / (float) Math.max(1, bmp.getHeight());
                float boxRatio = width / (float) Math.max(1, height);
                Rect src;
                if (imgRatio > boxRatio) {
                    int sw = Math.round(bmp.getHeight() * boxRatio);
                    int sx = (bmp.getWidth() - sw) / 2;
                    src = new Rect(sx, 0, sx + sw, bmp.getHeight());
                } else {
                    int sh = Math.round(bmp.getWidth() / Math.max(0.01f, boxRatio));
                    int sy = (bmp.getHeight() - sh) / 2;
                    src = new Rect(0, sy, bmp.getWidth(), sy + sh);
                }
                canvas.drawBitmap(bmp, src, new Rect(0, 0, width, height), p);
            } else {
                p.setColor(c1);
                canvas.drawRect(0, 0, width, height, p);
            }
        } else if ("mp4".equals(info.bannerType) && !TextUtils.isEmpty(info.bannerMediaPath)) {
            Mp4BannerEntry entry = MP4_CACHE.get(info.bannerMediaPath);
            if (entry == null) {
                File f = new File(info.bannerMediaPath);
                if (f.isFile() && f.length() > 0) {
                    try {
                        AnimatedFileDrawable afd = new AnimatedFileDrawable(f, true, 0, 0, null, null, null, 0,
                                UserConfig.selectedAccount, false, 0, 0, null, 0, true);
                        BannerImageReceiver parent = new BannerImageReceiver();
                        parent.setHost(host);
                        // AnimatedFileDrawable refuses to start() or decode frames when parents is empty.
                        afd.addParent(parent);
                        afd.setUseSharedQueue(true);
                        afd.setAllowDecodeSingleFrame(true);
                        if (host != null) afd.setParentView(host);
                        afd.start();
                        entry = new Mp4BannerEntry(afd, parent);
                        MP4_CACHE.put(info.bannerMediaPath, entry);
                    } catch (Throwable t) {
                        android.util.Log.e("PixelGramProfile", "Failed to create MP4 banner decoder", t);
                        entry = null;
                    }
                }
            }
            if (entry != null && entry.afd.getIntrinsicWidth() > 0 && entry.afd.getIntrinsicHeight() > 0
                    && (entry.afd.getDurationMs() > 0 || entry.afd.hasBitmap())) {
                AnimatedFileDrawable afd = entry.afd;
                entry.parent.setHost(host);
                if (host != null) afd.setParentView(host);
                if (!afd.hasParents()) {
                    afd.addParent(entry.parent);
                }
                if (!afd.isRunning()) afd.start();
                int iw = afd.getIntrinsicWidth();
                int ih = afd.getIntrinsicHeight();
                float scale = Math.max(width / (float) iw, height / (float) ih);
                float dw = iw * scale;
                float dh = ih * scale;
                int dx = Math.round((width - dw) / 2f);
                int dy = Math.round((height - dh) / 2f);
                afd.setBounds(dx, dy, dx + Math.round(dw), dy + Math.round(dh));
                afd.draw(canvas);
                if (host != null && (!afd.hasBitmap() || afd.getFps() <= 0)) {
                    host.postInvalidateOnAnimation();
                }
            } else {
                p.setColor(c1);
                canvas.drawRect(0, 0, width, height, p);
            }
        } else if ("gif".equals(info.bannerType) && !TextUtils.isEmpty(info.bannerMediaPath)) {
            boolean drewAnim = false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                Drawable ad = ANIM_CACHE.get(info.bannerMediaPath);
                if (ad == null) {
                    File f = new File(info.bannerMediaPath);
                    if (f.isFile()) {
                        try {
                            ImageDecoder.Source srcDec = ImageDecoder.createSource(f);
                            Drawable decoded = ImageDecoder.decodeDrawable(srcDec);
                            if (decoded instanceof AnimatedImageDrawable) {
                                ((AnimatedImageDrawable) decoded).setRepeatCount(AnimatedImageDrawable.REPEAT_INFINITE);
                                ((AnimatedImageDrawable) decoded).start();
                            }
                            ad = decoded;
                            ANIM_CACHE.put(info.bannerMediaPath, ad);
                        } catch (Throwable ignored) {}
                    }
                }
                if (ad != null && ad.getIntrinsicWidth() > 0 && ad.getIntrinsicHeight() > 0) {
                    if (ad instanceof AnimatedImageDrawable && !((AnimatedImageDrawable) ad).isRunning()) {
                        try { ((AnimatedImageDrawable) ad).start(); } catch (Throwable ignored) {}
                    }
                    int iw = ad.getIntrinsicWidth();
                    int ih = ad.getIntrinsicHeight();
                    float scale = Math.max(width / (float) iw, height / (float) ih);
                    float dw = iw * scale;
                    float dh = ih * scale;
                    int dx = Math.round((width - dw) / 2f);
                    int dy = Math.round((height - dh) / 2f);
                    ad.setBounds(dx, dy, dx + Math.round(dw), dy + Math.round(dh));
                    ad.draw(canvas);
                    drewAnim = true;
                    if (host != null) host.postInvalidateOnAnimation();
                }
            }
            if (!drewAnim) {
                Movie mv = MOVIE_CACHE.get(info.bannerMediaPath);
                if (mv == null) {
                    File f = new File(info.bannerMediaPath);
                    if (f.isFile()) {
                        mv = Movie.decodeFile(info.bannerMediaPath);
                        if (mv != null) MOVIE_CACHE.put(info.bannerMediaPath, mv);
                    }
                }
                if (mv != null && mv.width() > 0 && mv.height() > 0) {
                    int dur = mv.duration();
                    if (dur <= 0) dur = 1000;
                    mv.setTime((int) (SystemClock.uptimeMillis() % dur));
                    float scale = Math.max(width / (float) mv.width(), height / (float) mv.height());
                    float dx = (width - mv.width() * scale) / 2f;
                    float dy = (height - mv.height() * scale) / 2f;
                    canvas.save();
                    canvas.translate(dx, dy);
                    canvas.scale(scale, scale);
                    mv.draw(canvas, 0, 0, p);
                    canvas.restore();
                    if (host != null) host.postInvalidateOnAnimation();
                } else {
                    p.setColor(c1);
                    canvas.drawRect(0, 0, width, height, p);
                }
            }
        }

        // Subtle top scrim for action bar icons + smooth silky bottom fade into UI background
        Paint topScrim = new Paint(Paint.ANTI_ALIAS_FLAG);
        topScrim.setShader(new LinearGradient(0, 0, 0, Math.max(1f, height * 0.34f),
                Color.argb(76, 0, 0, 0), Color.TRANSPARENT, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, width, height, topScrim);

        int bg = fadeBgColor != 0 ? fadeBgColor : Theme.getColor(Theme.key_windowBackgroundGray);
        int r = Color.red(bg), g = Color.green(bg), b = Color.blue(bg);
        Paint bottomFade = new Paint(Paint.ANTI_ALIAS_FLAG);
        bottomFade.setShader(new LinearGradient(0, 0, 0, height,
                new int[]{
                        Color.argb(0, r, g, b),
                        Color.argb(0, r, g, b),
                        Color.argb(96, r, g, b),
                        Color.argb(214, r, g, b),
                        Color.argb(255, r, g, b)
                },
                new float[]{0f, 0.46f, 0.68f, 0.86f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, width, height, bottomFade);
        return true;
    }

    private static void drawDevWatermark(Canvas canvas, int width, int height) {
        drawRoleWatermark(canvas, width, height, "DEV", Color.argb(120, 255, 223, 133));
    }

    private static void drawRoleWatermark(Canvas canvas, int width, int height, String label, int strokeColor) {
        float d = AndroidUtilities.density;
        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(Color.argb(220, 255, 246, 218));
        tp.setTextSize(8.5f * d);
        tp.setTypeface(AndroidUtilities.bold());
        tp.setTextAlign(Paint.Align.CENTER);
        float pw = Math.max(38f * d, tp.measureText(label) + 14f * d);
        float ph = 16f * d;
        RectF pill = new RectF(width - pw - 14f * d, height - ph - 14f * d, width - 14f * d, height - 14f * d);
        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setColor(Color.argb(38, 20, 14, 18));
        canvas.drawRoundRect(pill, ph * 0.5f, ph * 0.5f, bg);
        Paint st = new Paint(Paint.ANTI_ALIAS_FLAG);
        st.setStyle(Paint.Style.STROKE);
        st.setStrokeWidth(Math.max(1f, d));
        st.setColor(strokeColor);
        canvas.drawRoundRect(pill, ph * 0.5f, ph * 0.5f, st);
        Paint.FontMetrics fm = tp.getFontMetrics();
        float ty = pill.centerY() - (fm.ascent + fm.descent) * 0.5f;
        canvas.drawText(label, pill.centerX(), ty, tp);
    }

    public static final class PixelGramBadgeDrawable extends Drawable {
        private final String style;
        private final int sizePx;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glyphPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path rosette = new Path();
        private final Path plane = new Path();
        private final Path heart = new Path();
        private final Path auraStar = new Path();
        private boolean drawHeartGlyph = false;
        private boolean drawAuraGlyph = false;
        private int lastW = -1;
        private int lastH = -1;
        private int lastL = Integer.MIN_VALUE;
        private int lastT = Integer.MIN_VALUE;
        private int lastSeed = Integer.MIN_VALUE;

        public PixelGramBadgeDrawable(String style, int sizeDp) {
            this.style = style != null ? style : "cherry";
            this.sizePx = AndroidUtilities.dp(sizeDp);
            strokePaint.setStyle(Paint.Style.STROKE);
            glyphPaint.setStyle(Paint.Style.FILL);
        }

        @Override
        public int getIntrinsicWidth() { return sizePx; }

        @Override
        public int getIntrinsicHeight() { return sizePx; }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect b = getBounds();
            int w = b.width();
            int h = b.height();
            if (w <= 0 || h <= 0) return;
            int seed = "accent".equals(style) ? PixelGramConfig.m3SeedColor : 0;

            if (w != lastW || h != lastH || b.left != lastL || b.top != lastT || seed != lastSeed) {
                lastW = w;
                lastH = h;
                lastL = b.left;
                lastT = b.top;
                lastSeed = seed;

                rosette.rewind();
                float cx = b.exactCenterX();
                float cy = b.exactCenterY();
                float rx = w / 2f;
                float ry = h / 2f;
                int steps = 72;
                for (int i = 0; i <= steps; i++) {
                    double theta = (2.0 * Math.PI * i) / steps;
                    double r = 0.89 + 0.11 * Math.cos(8.0 * theta);
                    float px = (float) (cx + rx * r * Math.cos(theta));
                    float py = (float) (cy + ry * r * Math.sin(theta));
                    if (i == 0) rosette.moveTo(px, py);
                    else rosette.lineTo(px, py);
                }
                rosette.close();

                float inset = w * 0.14f;
                float ox = b.left + inset;
                float oy = b.top + inset;
                float sx = (w - inset * 2f) / 100f;
                float sy = (h - inset * 2f) / 100f;
                float[][] pts = {
                        {74.5f, 24.5f}, {77.0f, 24.5f}, {78.5f, 26.0f}, {78.5f, 29.5f}, {77.5f, 32.5f},
                        {78.5f, 40.5f}, {75.0f, 44.0f}, {75.0f, 47.0f}, {76.5f, 49.0f}, {76.5f, 51.5f},
                        {72.5f, 56.5f}, {74.5f, 61.0f}, {74.5f, 63.0f}, {71.0f, 67.0f}, {70.0f, 72.5f},
                        {67.0f, 75.0f}, {64.5f, 75.0f}, {52.0f, 66.0f}, {50.5f, 66.0f}, {44.0f, 72.0f},
                        {41.5f, 71.5f}, {42.0f, 61.0f}, {43.0f, 58.5f}, {65.5f, 37.5f}, {65.5f, 35.5f},
                        {63.0f, 36.0f}, {34.0f, 55.5f}, {21.0f, 52.5f}, {19.5f, 51.0f}, {19.5f, 48.5f},
                        {22.5f, 46.5f}, {30.0f, 43.5f}, {33.0f, 40.0f}, {35.0f, 39.5f}, {38.5f, 40.5f},
                        {43.0f, 36.0f}, {48.0f, 36.0f}, {74.0f, 25.0f}
                };
                plane.rewind();
                int n = pts.length;
                float smx = (ox + (pts[n - 1][0] + pts[0][0]) * 0.5f * sx);
                float smy = (oy + (pts[n - 1][1] + pts[0][1]) * 0.5f * sy);
                plane.moveTo(smx, smy);
                for (int i = 0; i < n; i++) {
                    float x0 = ox + pts[i][0] * sx;
                    float y0 = oy + pts[i][1] * sy;
                    float x1 = ox + pts[(i + 1) % n][0] * sx;
                    float y1 = oy + pts[(i + 1) % n][1] * sy;
                    plane.quadTo(x0, y0, (x0 + x1) * 0.5f, (y0 + y1) * 0.5f);
                }
                plane.close();

                int c1 = 0xFF98264E;
                int c2 = 0xFFD94B77;
                int cMid = 0;
                int fg = 0xFFFFF0F4;
                int strokeCol = Color.argb(72, 255, 255, 255);
                float strokeRatio = 0.045f;
                drawHeartGlyph = false;
                drawAuraGlyph = false;
                if ("aura".equals(style)) {
                    c1 = 0xFF2E1065;
                    cMid = 0xFF7C3AED;
                    c2 = 0xFF22D3EE;
                    fg = 0xFFF8FAFC;
                    strokeCol = Color.argb(235, 165, 243, 252);
                    strokeRatio = 0.072f;
                    drawAuraGlyph = true;
                } else if ("dev".equals(style)) {
                    c1 = 0xFF6D0E35;
                    c2 = 0xFFF4B942;
                    fg = 0xFFFFFBEC;
                    strokeCol = Color.argb(235, 255, 226, 138);
                    strokeRatio = 0.072f;
                } else if ("donor".equals(style)) {
                    c1 = 0xFF0F766E;
                    c2 = 0xFF2DD4BF;
                    fg = 0xFFF0FDFA;
                    strokeCol = Color.argb(225, 186, 230, 253);
                    strokeRatio = 0.068f;
                    drawHeartGlyph = true;
                } else if ("accent".equals(style)) {
                    c1 = seed != 0 ? seed : 0xFF917BBD;
                    c2 = Color.rgb(Math.min(255, Color.red(c1) + 28), Math.min(255, Color.green(c1) + 28), Math.min(255, Color.blue(c1) + 28));
                    fg = Color.WHITE;
                } else if ("mono".equals(style)) {
                    c1 = 0xFF2B2B30;
                    c2 = 0xFF474750;
                    fg = 0xFFF5F5F7;
                }
                if (cMid != 0) {
                    fillPaint.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom,
                            new int[]{c2, cMid, c1}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
                } else {
                    fillPaint.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom, c2, c1, Shader.TileMode.CLAMP));
                }
                strokePaint.setColor(strokeCol);
                strokePaint.setStrokeWidth(Math.max(1f, w * strokeRatio));
                glyphPaint.setColor(fg);
                if (drawAuraGlyph) {
                    float scx = b.exactCenterX();
                    float scy = b.exactCenterY();
                    float outerR = w * 0.30f;
                    float innerR = w * 0.095f;
                    auraStar.rewind();
                    auraStar.moveTo(scx, scy - outerR);
                    auraStar.quadTo(scx + innerR * 0.35f, scy - innerR * 0.35f, scx + outerR, scy);
                    auraStar.quadTo(scx + innerR * 0.35f, scy + innerR * 0.35f, scx, scy + outerR);
                    auraStar.quadTo(scx - innerR * 0.35f, scy + innerR * 0.35f, scx - outerR, scy);
                    auraStar.quadTo(scx - innerR * 0.35f, scy - innerR * 0.35f, scx, scy - outerR);
                    auraStar.close();
                } else if (drawHeartGlyph) {
                    float hcx = b.exactCenterX();
                    float hcy = b.exactCenterY() + h * 0.04f;
                    float hs = w * 0.25f;
                    heart.rewind();
                    heart.moveTo(hcx, hcy + hs * 0.85f);
                    heart.cubicTo(hcx - hs * 1.25f, hcy + hs * 0.05f, hcx - hs * 1.15f, hcy - hs * 0.98f, hcx, hcy - hs * 0.34f);
                    heart.cubicTo(hcx + hs * 1.15f, hcy - hs * 0.98f, hcx + hs * 1.25f, hcy + hs * 0.05f, hcx, hcy + hs * 0.85f);
                    heart.close();
                }
            }

            canvas.drawPath(rosette, fillPaint);
            canvas.drawPath(rosette, strokePaint);
            canvas.drawPath(drawAuraGlyph ? auraStar : (drawHeartGlyph ? heart : plane), glyphPaint);
        }

        @Override public void setAlpha(int alpha) { fillPaint.setAlpha(alpha); glyphPaint.setAlpha(alpha); }
        @Override public void setColorFilter(@Nullable ColorFilter colorFilter) { fillPaint.setColorFilter(colorFilter); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    public static void showBadgeDialog(BaseFragment fragment, org.telegram.tlgen.TLGen_User user, ProfileInfo info) {
        if (fragment == null || fragment.getParentActivity() == null) return;
        Context ctx = fragment.getParentActivity();
        boolean ru = PixelGramUiHelper.isRu();
        boolean isDev = isPixelGramDeveloper(user);
        boolean isDonor = isPixelGramDonor(user);
        String platformSuffix = formatPlatformSuffix(user, info.platform);
        String effectiveStyle = resolveEffectiveBadgeStyle(user, info.badgeStyle);

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(AndroidUtilities.dp(24), AndroidUtilities.dp(18), AndroidUtilities.dp(24), AndroidUtilities.dp(8));

        View badgeView = new View(ctx);
        badgeView.setBackground(new PixelGramBadgeDrawable(effectiveStyle, 56));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(AndroidUtilities.dp(60), AndroidUtilities.dp(60));
        bp.bottomMargin = AndroidUtilities.dp(14);
        root.addView(badgeView, bp);

        boolean isAura = isPixelGramAuraUser(user);
        boolean showAsAura = isAura || "aura".equals(effectiveStyle);
        boolean showAsDonor = !showAsAura && ("donor".equals(effectiveStyle) || (!isDev && isDonor));
        boolean showAsDev = !showAsAura && ("dev".equals(effectiveStyle) || (isDev && !showAsDonor));

        TextView msg = new TextView(ctx);
        msg.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        msg.setGravity(Gravity.CENTER);
        msg.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        if (showAsAura) {
            msg.setText("ебать у него ауры.." + platformSuffix
                    + (org.pixelgram.ui.PixelGramI18n.tr("\n\nЭксклюзивный именной значок PixelGram.", "\n\nExclusive custom PixelGram badge.")));
        } else if (showAsDonor) {
            msg.setText(ru
                    ? ("Поддержал(а) разработку PixelGram" + platformSuffix + "\n\nСпасибо за вклад в развитие открытого проекта!"
                    + (isDev ? "\n\nТакже является разработчиком клиента PixelGram." : ""))
                    : ("Supported PixelGram development" + platformSuffix + "\n\nThank you for helping this open-source project!"
                    + (isDev ? "\n\nAlso a developer of the PixelGram client." : "")));
        } else if (showAsDev) {
            msg.setText(ru
                    ? ("Создатель и разработчик PixelGram" + platformSuffix + "\n\nЭксклюзивный статус разработчика клиента PixelGram.")
                    : ("Creator & developer of PixelGram" + platformSuffix + "\n\nExclusive developer badge for the makers of PixelGram."));
        } else {
            msg.setText(ru
                    ? ("Этот крутой чел юзает PixelGram" + platformSuffix + "\n\nЭксклюзивный значок доступен только пользователям клиента PixelGram.")
                    : ("This cool person uses PixelGram" + platformSuffix + "\n\nExclusive badge visible to PixelGram client users."));
        }
        root.addView(msg);

        AlertDialog.Builder b = new AlertDialog.Builder(ctx);
        b.setTitle(showAsAura
                ? (org.pixelgram.ui.PixelGramI18n.tr("✦ Аура PixelGram", "✦ PixelGram Aura"))
                : (showAsDonor
                ? (org.pixelgram.ui.PixelGramI18n.tr("Саппортер PixelGram", "PixelGram Supporter"))
                : (showAsDev
                ? (org.pixelgram.ui.PixelGramI18n.tr("Разработчик PixelGram", "PixelGram Developer"))
                : (org.pixelgram.ui.PixelGramI18n.tr("Значок PixelGram", "PixelGram Badge")))));
        b.setView(root);
        b.setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Канал @pixelgram4a", "Channel @pixelgram4a"), (d, w) -> {
            PixelHaptics.click(root);
            Browser.openUrl(ctx, "https://t.me/pixelgram4a");
        });
        if (user != null && user.self) {
            b.setNeutralButton(org.pixelgram.ui.PixelGramI18n.tr("Баннер", "Banner"), (d, w) -> {
                PixelHaptics.click(root);
                showBannerStudioDialog(fragment, null);
            });
        }
        b.setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Закрыть", "Close"), (d, w) -> PixelHaptics.tick(root));
        fragment.showDialog(b.create());
    }

    public static void showBannerStudioDialog(BaseFragment fragment, @Nullable Runnable onSaved) {
        if (fragment == null || fragment.getParentActivity() == null) return;
        Context ctx = fragment.getParentActivity();
        boolean ru = PixelGramUiHelper.isRu();
        PixelGramConfig.load();
        syncDonorsIfNeededAsync(false);
        org.telegram.tlgen.TLGen_User selfUser = UserConfig.getInstance(UserConfig.selectedAccount).getCurrentUser();
        final boolean isDev = isPixelGramDeveloper(selfUser);
        final boolean isDonorOrDev = canUseDonorExclusive(selfUser);

        final String[] draftType = { PixelGramConfig.profileBannerType };
        final int[] draftC1 = { PixelGramConfig.profileBannerColor };
        final int[] draftC2 = { PixelGramConfig.profileBannerColor2 };
        final String[] draftPat = { TextUtils.isEmpty(PixelGramConfig.profileBannerPattern) ? "grid" : PixelGramConfig.profileBannerPattern };
        final String[] draftStyle = { PixelGramConfig.pixelgramBadgeStyle };
        final boolean[] draftBadge = { PixelGramConfig.pixelgramBadgeEnabled };

        ScrollView scroll = new ScrollView(ctx);
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(AndroidUtilities.dp(18), AndroidUtilities.dp(10), AndroidUtilities.dp(18), AndroidUtilities.dp(10));
        scroll.addView(root);

        final ProfileInfo previewInfo = new ProfileInfo();
        final Path previewClip = new Path();
        final RectF previewRect = new RectF();
        final int previewBg = Theme.getColor(Theme.key_windowBackgroundGray);
        View preview = new View(ctx) {
            @Override
            protected void onSizeChanged(int w, int h, int oldw, int oldh) {
                super.onSizeChanged(w, h, oldw, oldh);
                previewClip.rewind();
                previewRect.set(0, 0, w, h);
                previewClip.addRoundRect(previewRect, AndroidUtilities.dp(16), AndroidUtilities.dp(16), Path.Direction.CW);
            }

            @Override
            protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                previewInfo.bannerType = draftType[0];
                previewInfo.bannerColor = draftC1[0];
                previewInfo.bannerColor2 = draftC2[0];
                previewInfo.bannerPattern = draftPat[0];
                previewInfo.bannerMediaPath = PixelGramConfig.profileBannerLocalPath;
                canvas.save();
                canvas.clipPath(previewClip);
                canvas.drawColor(previewBg);
                drawProfileBannerInfo(canvas, this, getWidth(), getHeight(), previewInfo, previewBg, isDev, isDonorOrDev);
                canvas.restore();
            }
        };
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(120));
        pp.bottomMargin = AndroidUtilities.dp(12);
        root.addView(preview, pp);

        TextView typeBtn = makeRowButton(ctx, (org.pixelgram.ui.PixelGramI18n.tr("Тип баннера: ", "Banner type: ")) + bannerTypeLabel(draftType[0], ru));
        root.addView(typeBtn);
        final Runnable onMediaReady = () -> {
            draftType[0] = PixelGramConfig.profileBannerType;
            typeBtn.setText((org.pixelgram.ui.PixelGramI18n.tr("Тип баннера: ", "Banner type: ")) + bannerTypeLabel(draftType[0], ru));
            preview.invalidate();
            if (onSaved != null) onSaved.run();
        };
        typeBtn.setOnClickListener(v -> {
            PixelHaptics.click(v);
            String[] keys = {"none", "solid", "pattern", "image", "gif_tg", "gif_file"};
            String[] labels = {
                    org.pixelgram.ui.PixelGramI18n.tr("Нет (стандартный)", "None (default)"),
                    org.pixelgram.ui.PixelGramI18n.tr("Однотонный цвет", "Solid color"),
                    org.pixelgram.ui.PixelGramI18n.tr("Узор / Градиент", "Pattern / Gradient"),
                    org.pixelgram.ui.PixelGramI18n.tr("Картинка (PNG/JPG/WebP)", "Image (PNG/JPG/WebP)"),
                    org.pixelgram.ui.PixelGramI18n.tr("GIF из сохранённых в Telegram", "Saved GIF from Telegram"),
                    org.pixelgram.ui.PixelGramI18n.tr("GIF из файла (автосжатие)", "GIF from file (auto-compress)")
            };
            new AlertDialog.Builder(ctx)
                    .setTitle(org.pixelgram.ui.PixelGramI18n.tr("Тип баннера", "Banner type"))
                    .setItems(labels, (d, idx) -> {
                        PixelHaptics.click(v);
                        if ("gif_tg".equals(keys[idx])) {
                            showSavedGifPicker(fragment, onMediaReady);
                        } else if ("image".equals(keys[idx]) || "gif_file".equals(keys[idx])) {
                            launchBannerFilePicker(fragment, "gif_file".equals(keys[idx]), onMediaReady);
                        } else {
                            draftType[0] = keys[idx];
                            typeBtn.setText((org.pixelgram.ui.PixelGramI18n.tr("Тип баннера: ", "Banner type: ")) + bannerTypeLabel(draftType[0], ru));
                            preview.invalidate();
                        }
                    }).show();
        });

        TextView patBtn = makeRowButton(ctx, (org.pixelgram.ui.PixelGramI18n.tr("Узор: ", "Pattern: ")) + patternLabel(draftPat[0], ru));
        root.addView(patBtn);
        patBtn.setOnClickListener(v -> {
            PixelHaptics.click(v);
            String[] keys = isDev
                    ? new String[]{"grid", "dots", "diagonal", "waves", "circles", "gradient",
                    "free_sunset", "free_ocean",
                    "donor_gold", "donor_velvet", "donor_emerald", "donor_pearl",
                    "dev_aurora", "dev_blueprint", "dev_prism", "dev_matrix", "dev_galaxy", "dev_ember", "dev_blackhole"}
                    : (isDonorOrDev
                    ? new String[]{"grid", "dots", "diagonal", "waves", "circles", "gradient",
                    "free_sunset", "free_ocean",
                    "donor_gold", "donor_velvet", "donor_emerald", "donor_pearl"}
                    : new String[]{"grid", "dots", "diagonal", "waves", "circles", "gradient",
                    "free_sunset", "free_ocean"});
            showPatternPickerDialog(ctx, keys, draftPat[0], draftC1[0], draftC2[0], isDev, isDonorOrDev, ru, chosen -> {
                draftPat[0] = chosen;
                draftType[0] = "pattern";
                patBtn.setText((org.pixelgram.ui.PixelGramI18n.tr("Узор: ", "Pattern: ")) + patternLabel(draftPat[0], ru));
                typeBtn.setText((org.pixelgram.ui.PixelGramI18n.tr("Тип баннера: ", "Banner type: ")) + bannerTypeLabel(draftType[0], ru));
                preview.invalidate();
            });
        });

        // Color palette presets
        int[][] palettes = {
                {0xFF98264E, 0xFF3E0019},
                {0xFF6750A4, 0xFF28194E},
                {0xFF1B5FA7, 0xFF0A2444},
                {0xFF1B6D4F, 0xFF082B1E},
                {0xFF9E5A10, 0xFF3B1E04},
                {0xFF2A2A32, 0xFF121216}
        };
        LinearLayout swatches = new LinearLayout(ctx);
        swatches.setOrientation(LinearLayout.HORIZONTAL);
        swatches.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(44));
        sp.topMargin = AndroidUtilities.dp(6);
        sp.bottomMargin = AndroidUtilities.dp(6);
        for (int[] pal : palettes) {
            View dot = new View(ctx) {
                @Override
                protected void onDraw(Canvas c) {
                    Paint dp = new Paint(Paint.ANTI_ALIAS_FLAG);
                    dp.setShader(new LinearGradient(0, 0, getWidth(), getHeight(), pal[0], pal[1], Shader.TileMode.CLAMP));
                    c.drawCircle(getWidth() / 2f, getHeight() / 2f, getWidth() / 2f - AndroidUtilities.dp(2), dp);
                }
            };
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(AndroidUtilities.dp(34), AndroidUtilities.dp(34));
            lp.leftMargin = AndroidUtilities.dp(5);
            lp.rightMargin = AndroidUtilities.dp(5);
            dot.setOnClickListener(v -> {
                PixelHaptics.tick(v);
                draftC1[0] = pal[0];
                draftC2[0] = pal[1];
                if ("none".equals(draftType[0]) || "image".equals(draftType[0]) || "gif".equals(draftType[0]) || "mp4".equals(draftType[0])) {
                    draftType[0] = "pattern";
                    typeBtn.setText((org.pixelgram.ui.PixelGramI18n.tr("Тип баннера: ", "Banner type: ")) + bannerTypeLabel(draftType[0], ru));
                }
                preview.invalidate();
            });
            swatches.addView(dot, lp);
        }
        root.addView(swatches, sp);

        TextView badgeStyleBtn = makeRowButton(ctx, (org.pixelgram.ui.PixelGramI18n.tr("Стиль значка: ", "Badge style: ")) + badgeStyleLabel(draftStyle[0], ru));
        root.addView(badgeStyleBtn);
        badgeStyleBtn.setOnClickListener(v -> {
            PixelHaptics.click(v);
            String[] keys = isDev
                    ? new String[]{"cherry", "accent", "mono", "donor", "dev"}
                    : (isDonorOrDev
                    ? new String[]{"cherry", "accent", "mono", "donor"}
                    : new String[]{"cherry", "accent", "mono"});
            showBadgeStylePickerDialog(ctx, keys, draftStyle[0], ru, chosen -> {
                draftStyle[0] = chosen;
                badgeStyleBtn.setText((org.pixelgram.ui.PixelGramI18n.tr("Стиль значка: ", "Badge style: ")) + badgeStyleLabel(draftStyle[0], ru));
            });
        });

        CheckBox badgeCb = new CheckBox(ctx);
        badgeCb.setChecked(draftBadge[0]);
        badgeCb.setText(org.pixelgram.ui.PixelGramI18n.tr("Показывать значок PixelGram у ника", "Show PixelGram badge next to name"));
        badgeCb.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        badgeCb.setOnCheckedChangeListener((btn, checked) -> {
            PixelHaptics.toggle(btn, checked);
            draftBadge[0] = checked;
        });
        root.addView(badgeCb);

        if (!isDev && !isDonorOrDev) {
            TextView perkHint = new TextView(ctx);
            perkHint.setText(org.pixelgram.ui.PixelGramI18n.tr("Значок саппортера и доп. баннеры (по желанию) →", "Supporter badge & extra banners (optional) →"));
            perkHint.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            perkHint.setTextColor(PixelGramUiHelper.getRoles().primary);
            perkHint.setPadding(AndroidUtilities.dp(8), AndroidUtilities.dp(10), AndroidUtilities.dp(8), AndroidUtilities.dp(4));
            perkHint.setOnClickListener(v -> {
                PixelHaptics.click(v);
                showSupportDialog(fragment);
            });
            root.addView(perkHint);
        }

        AlertDialog.Builder dlg = new AlertDialog.Builder(ctx);
        dlg.setTitle(org.pixelgram.ui.PixelGramI18n.tr("Баннер профиля PixelGram", "PixelGram Profile Banner"));
        dlg.setView(scroll);
        dlg.setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Сохранить", "Save"), (d, w) -> {
            PixelHaptics.success();
            PixelGramConfig.profileBannerType = draftType[0];
            PixelGramConfig.profileBannerColor = draftC1[0];
            PixelGramConfig.profileBannerColor2 = draftC2[0];
            PixelGramConfig.profileBannerPattern = draftPat[0];
            PixelGramConfig.pixelgramBadgeStyle = draftStyle[0];
            PixelGramConfig.pixelgramBadgeEnabled = draftBadge[0];
            PixelGramConfig.save();
            syncSelfProfileAsync(UserConfig.selectedAccount);
            Toast.makeText(ctx, org.pixelgram.ui.PixelGramI18n.tr("Баннер профиля сохранён", "Profile banner saved"), Toast.LENGTH_SHORT).show();
            if (onSaved != null) onSaved.run();
        });
        dlg.setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Отмена", "Cancel"), (d, w) -> PixelHaptics.tick(root));
        fragment.showDialog(dlg.create());
    }

    private interface StringConsumer {
        void accept(String value);
    }

    private static void launchBannerFilePicker(BaseFragment fragment, boolean isGif, @Nullable Runnable onPicked) {
        sPendingMediaPickedCallback = onPicked;
        Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
        pick.setType(isGif ? "image/gif" : "image/*");
        pick.addCategory(Intent.CATEGORY_OPENABLE);
        try {
            fragment.startActivityForResult(pick, REQUEST_PICK_BANNER);
        } catch (Throwable ignored) {
        }
    }

    private static void showPatternPickerDialog(Context ctx, String[] keys, String current, int c1, int c2, boolean isDev, boolean isDonorOrDev, boolean ru, StringConsumer onSelect) {
        ScrollView sv = new ScrollView(ctx);
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(8), AndroidUtilities.dp(12), AndroidUtilities.dp(8));
        sv.addView(list);

        AlertDialog dialog = new AlertDialog.Builder(ctx)
                .setTitle(org.pixelgram.ui.PixelGramI18n.tr("Узор баннера", "Banner pattern"))
                .setView(sv)
                .setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Закрыть", "Close"), (d, w) -> PixelHaptics.tick(sv))
                .create();

        final int bg = Theme.getColor(Theme.key_windowBackgroundGray);
        for (String key : keys) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(AndroidUtilities.dp(8), AndroidUtilities.dp(7), AndroidUtilities.dp(8), AndroidUtilities.dp(7));
            row.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector), 2));

            final ProfileInfo itemInfo = new ProfileInfo();
            itemInfo.bannerType = "pattern";
            itemInfo.bannerPattern = key;
            itemInfo.bannerColor = c1;
            itemInfo.bannerColor2 = c2;
            final Path itemClip = new Path();
            final RectF itemRect = new RectF();
            View thumb = new View(ctx) {
                @Override
                protected void onSizeChanged(int w, int h, int oldw, int oldh) {
                    super.onSizeChanged(w, h, oldw, oldh);
                    itemClip.rewind();
                    itemRect.set(0, 0, w, h);
                    itemClip.addRoundRect(itemRect, AndroidUtilities.dp(8), AndroidUtilities.dp(8), Path.Direction.CW);
                }

                @Override
                protected void onDraw(Canvas canvas) {
                    super.onDraw(canvas);
                    canvas.save();
                    canvas.clipPath(itemClip);
                    drawProfileBannerInfo(canvas, this, getWidth(), getHeight(), itemInfo, bg, isDev, isDonorOrDev);
                    canvas.restore();
                }
            };
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(AndroidUtilities.dp(68), AndroidUtilities.dp(38));
            tp.rightMargin = AndroidUtilities.dp(12);
            row.addView(thumb, tp);

            TextView tv = new TextView(ctx);
            tv.setText(patternLabel(key, ru));
            tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
            tv.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
            tv.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(tv);

            if (key.equals(current)) {
                TextView check = new TextView(ctx);
                check.setText("✓");
                check.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
                check.setTextColor(PixelGramUiHelper.getRoles().primary);
                check.setPadding(AndroidUtilities.dp(6), 0, AndroidUtilities.dp(4), 0);
                row.addView(check);
            }

            row.setOnClickListener(v -> {
                PixelHaptics.click(v);
                onSelect.accept(key);
                dialog.dismiss();
            });
            list.addView(row);
        }
        dialog.show();
    }

    private static void showBadgeStylePickerDialog(Context ctx, String[] keys, String current, boolean ru, StringConsumer onSelect) {
        ScrollView sv = new ScrollView(ctx);
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(8), AndroidUtilities.dp(12), AndroidUtilities.dp(8));
        sv.addView(list);

        AlertDialog dialog = new AlertDialog.Builder(ctx)
                .setTitle(org.pixelgram.ui.PixelGramI18n.tr("Стиль значка PixelGram", "PixelGram badge style"))
                .setView(sv)
                .setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Закрыть", "Close"), (d, w) -> PixelHaptics.tick(sv))
                .create();

        for (String key : keys) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(AndroidUtilities.dp(10), AndroidUtilities.dp(9), AndroidUtilities.dp(10), AndroidUtilities.dp(9));
            row.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector), 2));

            View badgeIcon = new View(ctx);
            badgeIcon.setBackground(new PixelGramBadgeDrawable(key, 28));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(AndroidUtilities.dp(30), AndroidUtilities.dp(30));
            bp.rightMargin = AndroidUtilities.dp(12);
            row.addView(badgeIcon, bp);

            TextView tv = new TextView(ctx);
            tv.setText(badgeStyleLabel(key, ru));
            tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            tv.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
            tv.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(tv);

            if (key.equals(current)) {
                TextView check = new TextView(ctx);
                check.setText("✓");
                check.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
                check.setTextColor(PixelGramUiHelper.getRoles().primary);
                check.setPadding(AndroidUtilities.dp(6), 0, AndroidUtilities.dp(4), 0);
                row.addView(check);
            }

            row.setOnClickListener(v -> {
                PixelHaptics.click(v);
                onSelect.accept(key);
                dialog.dismiss();
            });
            list.addView(row);
        }
        dialog.show();
    }

    private static TextView makeRowButton(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        tv.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        tv.setPadding(AndroidUtilities.dp(8), AndroidUtilities.dp(12), AndroidUtilities.dp(8), AndroidUtilities.dp(12));
        return tv;
    }

    public static String bannerTypeLabel(String type, boolean ru) {
        if ("solid".equals(type)) return org.pixelgram.ui.PixelGramI18n.tr("Однотонный", "Solid");
        if ("pattern".equals(type)) return org.pixelgram.ui.PixelGramI18n.tr("Узор / Градиент", "Pattern");
        if ("image".equals(type)) return org.pixelgram.ui.PixelGramI18n.tr("Картинка", "Image");
        if ("gif".equals(type)) return "GIF";
        if ("mp4".equals(type)) return org.pixelgram.ui.PixelGramI18n.tr("Живая GIF (MP4)", "Animated GIF (MP4)");
        return org.pixelgram.ui.PixelGramI18n.tr("Не задан", "None");
    }

    public static void showSupportDialog(BaseFragment fragment) {
        if (fragment == null || fragment.getParentActivity() == null) return;
        Context ctx = fragment.getParentActivity();
        boolean ru = PixelGramUiHelper.isRu();
        long selfId = UserConfig.getInstance(UserConfig.selectedAccount).getClientUserId();

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(AndroidUtilities.dp(22), AndroidUtilities.dp(16), AndroidUtilities.dp(22), AndroidUtilities.dp(8));

        View badgeView = new View(ctx);
        badgeView.setBackground(new PixelGramBadgeDrawable("donor", 54));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(AndroidUtilities.dp(56), AndroidUtilities.dp(56));
        bp.bottomMargin = AndroidUtilities.dp(12);
        root.addView(badgeView, bp);

        TextView msg = new TextView(ctx);
        msg.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f);
        msg.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        msg.setText(ru
                ? ("Поддержка проекта полностью добровольная — это не навязано, все функции PixelGram остаются бесплатными и с открытым кодом.\n\n"
                + "В знак благодарности выдаём:\n"
                + "• Отдельный изумрудно-бирюзовый значок саппортера с сердечком рядом с ником\n"
                + "• 4 эксклюзивных баннера: «Жидкое золото», «Королевский бархат», «Изумруд» и «Перламутр»\n\n"
                + "USDT (TRC-20):\n" + DONATE_USDT_TRC20 + "\n\n"
                + "После перевода пришли свой ID (" + selfId + ") разработчику " + SUPPORT_CONTACT_HANDLE
                + " — статус включится автоматически через облако без обновления приложения.")
                : ("Supporting PixelGram is completely optional — all features stay free and open-source.\n\n"
                + "As a thank-you you get:\n"
                + "• Distinct emerald-teal supporter heart badge next to your name\n"
                + "• 4 exclusive banners: Liquid Gold, Royal Velvet, Emerald Silk & Rose Pearl\n\n"
                + "USDT (TRC-20):\n" + DONATE_USDT_TRC20 + "\n\n"
                + "Send your Telegram ID (" + selfId + ") to " + SUPPORT_CONTACT_HANDLE
                + " after donating — status activates via cloud with no app update needed."));
        root.addView(msg);

        AlertDialog.Builder b = new AlertDialog.Builder(ctx);
        b.setTitle(org.pixelgram.ui.PixelGramI18n.tr("Поддержать PixelGram", "Support PixelGram"));
        b.setView(root);
        b.setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Скопировать USDT", "Copy USDT"), (d, w) -> {
            PixelHaptics.success();
            AndroidUtilities.addToClipboard(DONATE_USDT_TRC20);
            Toast.makeText(ctx, org.pixelgram.ui.PixelGramI18n.tr("Адрес USDT TRC-20 скопирован", "USDT TRC-20 address copied"), Toast.LENGTH_SHORT).show();
        });
        b.setNeutralButton(ru ? ("Написать " + SUPPORT_CONTACT_HANDLE) : ("Message " + SUPPORT_CONTACT_HANDLE), (d, w) -> {
            PixelHaptics.click(root);
            AndroidUtilities.addToClipboard(String.valueOf(selfId));
            Toast.makeText(ctx, ru ? ("ID " + selfId + " скопирован — отправь его " + SUPPORT_CONTACT_HANDLE)
                    : ("ID " + selfId + " copied — send it to " + SUPPORT_CONTACT_HANDLE), Toast.LENGTH_SHORT).show();
            Browser.openUrl(ctx, SUPPORT_CONTACT_URL);
        });
        b.setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Закрыть", "Close"), (d, w) -> PixelHaptics.tick(root));
        fragment.showDialog(b.create());
    }

    private static void showSavedGifPicker(BaseFragment fragment, @Nullable Runnable onPicked) {
        if (fragment == null || fragment.getParentActivity() == null) return;
        Context ctx = fragment.getParentActivity();
        boolean ru = PixelGramUiHelper.isRu();
        int account = UserConfig.selectedAccount;
        MediaDataController mdc = MediaDataController.getInstance(account);

        ScrollView scroll = new ScrollView(ctx);
        LinearLayout container = new LinearLayout(ctx);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(AndroidUtilities.dp(10), AndroidUtilities.dp(8), AndroidUtilities.dp(10), AndroidUtilities.dp(8));
        scroll.addView(container);

        final boolean[] dismissed = {false};
        final AlertDialog[] dlgRef = new AlertDialog[1];

        final Runnable populateGrid = () -> {
            if (dismissed[0]) return;
            container.removeAllViews();
            java.util.ArrayList<TLRPC.Document> gifs = mdc.getRecentGifs();
            if (gifs == null || gifs.isEmpty()) {
                TextView loading = new TextView(ctx);
                loading.setText(org.pixelgram.ui.PixelGramI18n.tr("Загружаю сохранённые GIF из Telegram…", "Loading saved GIFs from Telegram…"));
                loading.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
                loading.setGravity(Gravity.CENTER);
                loading.setTextColor(Theme.getColor(Theme.key_dialogTextGray2));
                loading.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(28), AndroidUtilities.dp(16), AndroidUtilities.dp(28));
                container.addView(loading);
                return;
            }
            int cols = 3;
            int cap = Math.min(36, gifs.size());
            int cellMargin = AndroidUtilities.dp(3);
            int cellH = AndroidUtilities.dp(92);
            LinearLayout row = null;
            for (int i = 0; i < cap; i++) {
                if (i % cols == 0) {
                    row = new LinearLayout(ctx);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setWeightSum(cols);
                    container.addView(row, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
                }
                final TLRPC.Document doc = gifs.get(i);
                final boolean isRealGif = doc.mime_type != null && doc.mime_type.toLowerCase(Locale.US).contains("gif");
                FrameLayout cell = new FrameLayout(ctx);
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, cellH, 1f);
                cp.setMargins(cellMargin, cellMargin, cellMargin, cellMargin);
                cell.setBackground(Theme.createRoundRectDrawable(AndroidUtilities.dp(10), Theme.getColor(Theme.key_windowBackgroundGray)));

                BackupImageView img = new BackupImageView(ctx);
                img.setRoundRadius(AndroidUtilities.dp(10));
                img.getImageReceiver().setAspectFit(false);
                img.getImageReceiver().setAllowStartAnimation(true);
                img.getImageReceiver().setAutoRepeat(1);
                TLRPC.PhotoSize thumb = FileLoader.getClosestPhotoSizeWithSize(doc.thumbs, 100);
                TLRPC.VideoSize videoThumb = MessageObject.getDocumentVideoThumb(doc);
                ImageLocation loc = videoThumb != null
                        ? ImageLocation.getForDocument(videoThumb, doc)
                        : ImageLocation.getForDocument(doc);
                if (loc != null) {
                    if (videoThumb == null) loc.imageType = FileLoader.IMAGE_TYPE_ANIMATION;
                    img.setImage(loc, "160_160", ImageLocation.getForDocument(thumb, doc), "100_100", null, null, doc.size, 0, doc);
                }
                cell.addView(img, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

                TextView tag = new TextView(ctx);
                String szTxt = AndroidUtilities.formatFileSize(doc.size);
                boolean heavy = doc.size > MAX_BANNER_BYTES;
                tag.setText((isRealGif ? "GIF · " : "MP4 · ") + szTxt);
                tag.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 8.5f);
                tag.setTypeface(AndroidUtilities.bold());
                tag.setTextColor(heavy ? 0xFFFDE68A : Color.WHITE);
                tag.setPadding(AndroidUtilities.dp(5), AndroidUtilities.dp(2), AndroidUtilities.dp(5), AndroidUtilities.dp(2));
                tag.setBackground(Theme.createRoundRectDrawable(AndroidUtilities.dp(6), Color.argb(145, 0, 0, 0)));
                FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START);
                tp.setMargins(AndroidUtilities.dp(5), AndroidUtilities.dp(5), AndroidUtilities.dp(5), AndroidUtilities.dp(5));
                cell.addView(tag, tp);

                cell.setOnClickListener(v -> {
                    PixelHaptics.click(v);
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    applyTelegramGifDoc(ctx, account, doc, ru, onPicked);
                });
                row.addView(cell, cp);
            }
            int rem = cap % cols;
            if (rem != 0 && row != null) {
                for (int k = rem; k < cols; k++) {
                    View spacer = new View(ctx);
                    LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, cellH, 1f);
                    sp.setMargins(cellMargin, cellMargin, cellMargin, cellMargin);
                    row.addView(spacer, sp);
                }
            }
        };

        NotificationCenter.NotificationCenterDelegate recentsDel = (id, acc, args) -> {
            if (id == NotificationCenter.recentDocumentsDidLoad && !dismissed[0]) {
                AndroidUtilities.runOnUIThread(populateGrid);
            }
        };
        NotificationCenter.getInstance(account).addObserver(recentsDel, NotificationCenter.recentDocumentsDidLoad);

        populateGrid.run();
        if (mdc.getRecentGifs() == null || mdc.getRecentGifs().isEmpty()) {
            mdc.loadRecents(MediaDataController.TYPE_IMAGE, true, true, false);
        }

        AlertDialog dlg = new AlertDialog.Builder(ctx)
                .setTitle(org.pixelgram.ui.PixelGramI18n.tr("Сохранённые GIF из Telegram", "Saved Telegram GIFs"))
                .setView(scroll)
                .setNeutralButton(org.pixelgram.ui.PixelGramI18n.tr("Из файла", "From file"), (d, w) -> {
                    PixelHaptics.click(scroll);
                    launchBannerFilePicker(fragment, true, onPicked);
                })
                .setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Отмена", "Cancel"), (d, w) -> PixelHaptics.tick(scroll))
                .create();
        dlg.setOnDismissListener(d -> {
            dismissed[0] = true;
            NotificationCenter.getInstance(account).removeObserver(recentsDel, NotificationCenter.recentDocumentsDidLoad);
        });
        dlgRef[0] = dlg;
        dlg.show();
    }

    private static void applyTelegramGifDoc(Context ctx, int account, TLRPC.Document doc, boolean ru, @Nullable Runnable onPicked) {
        if (doc == null) return;
        Toast.makeText(ctx, org.pixelgram.ui.PixelGramI18n.tr("Подготовка баннера…", "Preparing banner…"), Toast.LENGTH_SHORT).show();
        IO_EXEC.execute(() -> {
            try {
                FileLoader fl = FileLoader.getInstance(account);
                File src = fl.getPathToAttach(doc, true);
                if (src == null || !src.isFile() || src.length() == 0) {
                    final Object lock = new Object();
                    final boolean[] done = {false};
                    NotificationCenter.NotificationCenterDelegate del = (id, acc, args) -> {
                        if (id == NotificationCenter.fileLoaded || id == NotificationCenter.fileLoadFailed) {
                            synchronized (lock) {
                                File cur = fl.getPathToAttach(doc, true);
                                if (id == NotificationCenter.fileLoadFailed || (cur != null && cur.isFile() && cur.length() > 0)) {
                                    done[0] = true;
                                    lock.notifyAll();
                                }
                            }
                        }
                    };
                    AndroidUtilities.runOnUIThread(() -> {
                        NotificationCenter.getInstance(account).addObserver(del, NotificationCenter.fileLoaded);
                        NotificationCenter.getInstance(account).addObserver(del, NotificationCenter.fileLoadFailed);
                        fl.loadFile(doc, doc, FileLoader.PRIORITY_HIGH, 1);
                    });
                    long end = System.currentTimeMillis() + 10000L;
                    synchronized (lock) {
                        while (!done[0] && System.currentTimeMillis() < end) {
                            try { lock.wait(300L); } catch (InterruptedException ignored) { break; }
                        }
                    }
                    AndroidUtilities.runOnUIThread(() -> {
                        NotificationCenter.getInstance(account).removeObserver(del, NotificationCenter.fileLoaded);
                        NotificationCenter.getInstance(account).removeObserver(del, NotificationCenter.fileLoadFailed);
                    });
                    src = fl.getPathToAttach(doc, true);
                }
                if (src == null || !src.isFile() || src.length() == 0) {
                    AndroidUtilities.runOnUIThread(() -> Toast.makeText(ctx, org.pixelgram.ui.PixelGramI18n.tr("Не удалось скачать GIF", "Failed to download GIF"), Toast.LENGTH_SHORT).show());
                    return;
                }
                boolean isRealGif = doc.mime_type != null && doc.mime_type.toLowerCase(Locale.US).contains("gif");
                File outFile;
                String newType;
                String resultMsg;
                boolean partialResult = false;
                if (isRealGif) {
                    if (src.length() > MAX_BANNER_BYTES) {
                        AndroidUtilities.runOnUIThread(() -> Toast.makeText(ctx,
                                org.pixelgram.ui.PixelGramI18n.tr("Гифка слишком тяжёлая — сжимаю и обрезаю под 650 КБ…", "GIF is too large — compressing and trimming under 650 KB…"),
                                Toast.LENGTH_SHORT).show());
                        ByteArrayOutputStream baos = new ByteArrayOutputStream();
                        try (FileInputStream fis = new FileInputStream(src)) {
                            byte[] buf = new byte[16384];
                            int n;
                            int total = 0;
                            while ((n = fis.read(buf)) > 0) {
                                total += n;
                                if (total > 24 * 1024 * 1024) break;
                                baos.write(buf, 0, n);
                            }
                        }
                        PixelGramGifEncoder.GifTrimResult trimRes = PixelGramGifEncoder.compressOrTrimGif(baos.toByteArray(), MAX_BANNER_BYTES);
                        if (trimRes == null || trimRes.data == null || trimRes.data.length == 0 || trimRes.data.length > MAX_BANNER_BYTES) {
                            AndroidUtilities.runOnUIThread(() -> Toast.makeText(ctx,
                                    org.pixelgram.ui.PixelGramI18n.tr("Не удалось ужать GIF под лимит 650 КБ", "Could not fit GIF under 650 KB"), Toast.LENGTH_LONG).show());
                            return;
                        }
                        String ext = trimRes.isGif ? ".gif" : ".jpg";
                        outFile = new File(ctx.getFilesDir(), "pixelgram_banner_" + System.currentTimeMillis() + ext);
                        try (FileOutputStream fos = new FileOutputStream(outFile)) {
                            fos.write(trimRes.data);
                        }
                        evictMediaCache(outFile.getAbsolutePath());
                        newType = trimRes.isGif ? "gif" : "image";
                        partialResult = trimRes.trimmed || !trimRes.isGif;
                        resultMsg = formatPartialGifMessage(trimRes.isGif, trimRes.trimmed, trimRes.usedDurMs, trimRes.origDurMs, ru);
                    } else {
                        outFile = new File(ctx.getFilesDir(), "pixelgram_banner_" + System.currentTimeMillis() + ".gif");
                        try (FileInputStream fis = new FileInputStream(src); FileOutputStream fos = new FileOutputStream(outFile)) {
                            byte[] buf = new byte[8192];
                            int n;
                            while ((n = fis.read(buf)) > 0) fos.write(buf, 0, n);
                        }
                        MOVIE_CACHE.remove(outFile.getAbsolutePath());
                        newType = "gif";
                        resultMsg = org.pixelgram.ui.PixelGramI18n.tr("GIF-баннер установлен!", "GIF banner applied!");
                    }
                } else {
                    // Native Telegram-smooth H.264 MP4 banner (30 fps, full length, zero GIF banding!)
                    if (src.length() <= MAX_BANNER_BYTES) {
                        outFile = new File(ctx.getFilesDir(), "pixelgram_banner_" + System.currentTimeMillis() + ".mp4");
                        try (FileInputStream fis = new FileInputStream(src); FileOutputStream fos = new FileOutputStream(outFile)) {
                            byte[] buf = new byte[8192];
                            int n;
                            while ((n = fis.read(buf)) > 0) fos.write(buf, 0, n);
                        }
                        evictMediaCache(outFile.getAbsolutePath());
                        newType = "mp4";
                        resultMsg = org.pixelgram.ui.PixelGramI18n.tr("Живая MP4-GIF установлена в полном качестве!", "Smooth MP4 GIF banner applied!");
                    } else {
                        AndroidUtilities.runOnUIThread(() -> Toast.makeText(ctx,
                                org.pixelgram.ui.PixelGramI18n.tr("Гифка слишком тяжёлая — сжимаю и при необходимости обрежу до 650 КБ…", "GIF is too large — compressing/trimming under 650 KB…"),
                                Toast.LENGTH_SHORT).show());
                        outFile = new File(ctx.getFilesDir(), "pixelgram_banner_" + System.currentTimeMillis() + ".mp4");
                        PixelGramMp4Compressor.CompressResult compRes = PixelGramMp4Compressor.compressToBannerMp4WithInfo(src, outFile);
                        if (compRes.ok && outFile.isFile() && outFile.length() > 0 && outFile.length() <= MAX_BANNER_BYTES) {
                            evictMediaCache(outFile.getAbsolutePath());
                            newType = "mp4";
                            partialResult = compRes.trimmed;
                            resultMsg = compRes.trimmed
                                    ? formatPartialGifMessage(true, true, compRes.usedDurMs, compRes.origDurMs, ru)
                                    : (org.pixelgram.ui.PixelGramI18n.tr("Живая MP4-GIF сжата под 650 КБ и установлена!", "Smooth MP4 GIF compressed under 650 KB!"));
                        } else {
                            if (outFile.exists()) {
                                //noinspection ResultOfMethodCallIgnored
                                outFile.delete();
                            }
                            byte[] fallbackGif = PixelGramGifEncoder.encodeMp4ToAnimatedGif(src);
                            if (fallbackGif != null && fallbackGif.length > 0 && fallbackGif.length <= MAX_BANNER_BYTES) {
                                outFile = new File(ctx.getFilesDir(), "pixelgram_banner_" + System.currentTimeMillis() + ".gif");
                                try (FileOutputStream fos = new FileOutputStream(outFile)) {
                                    fos.write(fallbackGif);
                                }
                                evictMediaCache(outFile.getAbsolutePath());
                                newType = "gif";
                                partialResult = true;
                                resultMsg = org.pixelgram.ui.PixelGramI18n.tr("Гифка слишком тяжёлая — загружена частично (фрагмент GIF)", "GIF is too large — loaded partially (GIF fragment)");
                            } else {
                                // Last-resort single frame so user isn't blocked completely
                                android.media.MediaMetadataRetriever mmr = new android.media.MediaMetadataRetriever();
                                Bitmap firstBmp = null;
                                try {
                                    mmr.setDataSource(src.getAbsolutePath());
                                    firstBmp = mmr.getFrameAtTime(0L, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                                } catch (Throwable ignored) {
                                } finally {
                                    try { mmr.release(); } catch (Throwable ignored) {}
                                }
                                if (firstBmp == null) {
                                    AndroidUtilities.runOnUIThread(() -> Toast.makeText(ctx,
                                            org.pixelgram.ui.PixelGramI18n.tr("Не удалось сжать гифку под 650 КБ", "Could not compress GIF under 650 KB"), Toast.LENGTH_LONG).show());
                                    return;
                                }
                                int fw = firstBmp.getWidth(), fh = firstBmp.getHeight();
                                if (fw > 640 || fh > 360) {
                                    float sc = Math.min(640f / fw, 360f / fh);
                                    Bitmap scBmp = Bitmap.createScaledBitmap(firstBmp, Math.max(1, Math.round(fw * sc)), Math.max(1, Math.round(fh * sc)), true);
                                    if (scBmp != firstBmp) firstBmp.recycle();
                                    firstBmp = scBmp;
                                }
                                byte[] jpg = null;
                                for (int q : new int[]{82, 70, 56, 42}) {
                                    ByteArrayOutputStream jb = new ByteArrayOutputStream();
                                    firstBmp.compress(Bitmap.CompressFormat.JPEG, q, jb);
                                    byte[] cand = jb.toByteArray();
                                    if (cand.length <= MAX_BANNER_BYTES) { jpg = cand; break; }
                                }
                                firstBmp.recycle();
                                if (jpg == null) {
                                    AndroidUtilities.runOnUIThread(() -> Toast.makeText(ctx,
                                            org.pixelgram.ui.PixelGramI18n.tr("Не удалось сжать гифку под 650 КБ", "Could not compress GIF under 650 KB"), Toast.LENGTH_LONG).show());
                                    return;
                                }
                                outFile = new File(ctx.getFilesDir(), "pixelgram_banner_" + System.currentTimeMillis() + ".jpg");
                                try (FileOutputStream fos = new FileOutputStream(outFile)) {
                                    fos.write(jpg);
                                }
                                evictMediaCache(outFile.getAbsolutePath());
                                newType = "image";
                                partialResult = true;
                                resultMsg = formatPartialGifMessage(false, true, 0L, 0L, ru);
                            }
                        }
                    }
                }
                PixelGramConfig.profileBannerType = newType;
                PixelGramConfig.profileBannerLocalPath = outFile.getAbsolutePath();
                PixelGramConfig.save();
                syncSelfProfileAsync(account);
                final String finalMsg = resultMsg;
                final boolean isPartial = partialResult;
                AndroidUtilities.runOnUIThread(() -> {
                    PixelHaptics.success();
                    Toast.makeText(ctx, finalMsg, isPartial ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT).show();
                    if (onPicked != null) onPicked.run();
                });
            } catch (Throwable t) {
                AndroidUtilities.runOnUIThread(() -> Toast.makeText(ctx, org.pixelgram.ui.PixelGramI18n.tr("Ошибка выбора GIF", "Failed to pick GIF"), Toast.LENGTH_SHORT).show());
            }
        });
    }

    private static String patternLabel(String pat, boolean ru) {
        if ("grid".equals(pat)) return org.pixelgram.ui.PixelGramI18n.tr("Сетка", "Grid");
        if ("dots".equals(pat)) return org.pixelgram.ui.PixelGramI18n.tr("Точки", "Dots");
        if ("diagonal".equals(pat)) return org.pixelgram.ui.PixelGramI18n.tr("Диагональ", "Diagonal");
        if ("waves".equals(pat)) return org.pixelgram.ui.PixelGramI18n.tr("Волны", "Waves");
        if ("circles".equals(pat)) return org.pixelgram.ui.PixelGramI18n.tr("Круги", "Circles");
        if ("gradient".equals(pat)) return org.pixelgram.ui.PixelGramI18n.tr("Градиент", "Gradient");
        if ("free_sunset".equals(pat)) return org.pixelgram.ui.PixelGramI18n.tr("Закат", "Sunset Drift");
        if ("free_ocean".equals(pat)) return org.pixelgram.ui.PixelGramI18n.tr("Ночное море", "Midnight Wave");
        if ("donor_gold".equals(pat)) return org.pixelgram.ui.PixelGramI18n.tr("✦ Донатер: Жидкое золото", "✦ Supporter: Liquid Gold");
        if ("donor_velvet".equals(pat)) return org.pixelgram.ui.PixelGramI18n.tr("✦ Донатер: Королевский бархат", "✦ Supporter: Royal Velvet");
        if ("donor_emerald".equals(pat)) return org.pixelgram.ui.PixelGramI18n.tr("✦ Донатер: Изумруд", "✦ Supporter: Emerald Silk");
        if ("donor_pearl".equals(pat)) return org.pixelgram.ui.PixelGramI18n.tr("✦ Донатер: Перламутр", "✦ Supporter: Rose Pearl");
        if ("dev_aurora".equals(pat)) return org.pixelgram.ui.PixelGramI18n.tr("★ Dev: Северная призма", "★ Dev: Aurora Prism");
        if ("dev_blueprint".equals(pat)) return org.pixelgram.ui.PixelGramI18n.tr("★ Dev: Кибер-сетка", "★ Dev: Cyber Grid");
        if ("dev_prism".equals(pat)) return org.pixelgram.ui.PixelGramI18n.tr("★ Dev: Голограмма", "★ Dev: Holo Prism");
        if ("dev_matrix".equals(pat)) return org.pixelgram.ui.PixelGramI18n.tr("★ Dev: Неон-пульс", "★ Dev: Neon Pulse");
        if ("dev_galaxy".equals(pat)) return org.pixelgram.ui.PixelGramI18n.tr("★ Dev: Квазар", "★ Dev: Quasar");
        if ("dev_ember".equals(pat)) return org.pixelgram.ui.PixelGramI18n.tr("★ Dev: Плазма-разряд", "★ Dev: Plasma Arc");
        if ("dev_blackhole".equals(pat)) return org.pixelgram.ui.PixelGramI18n.tr("★ Dev: Чёрная дыра", "★ Dev: Black Hole");
        return org.pixelgram.ui.PixelGramI18n.tr("Нет", "None");
    }

    private static String badgeStyleLabel(String s, boolean ru) {
        if ("accent".equals(s)) return org.pixelgram.ui.PixelGramI18n.tr("Акцент темы", "Theme accent");
        if ("mono".equals(s)) return org.pixelgram.ui.PixelGramI18n.tr("Монохром", "Monochrome");
        if ("donor".equals(s)) return org.pixelgram.ui.PixelGramI18n.tr("✦ Саппортер (изумруд ♥)", "✦ Supporter (Emerald ♥)");
        if ("dev".equals(s)) return org.pixelgram.ui.PixelGramI18n.tr("★ Разработчик (гранат-золото)", "★ Developer (Crimson Gold)");
        return org.pixelgram.ui.PixelGramI18n.tr("Вишнёвый", "Cherry");
    }
}
