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
import android.graphics.drawable.Drawable;
import android.net.Uri;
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

import org.json.JSONObject;
import org.pixelgram.ui.PixelGramUiHelper;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.MediaDataController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.browser.Browser;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;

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

    public static boolean isPixelGramDeveloper(@Nullable TLRPC.User user) {
        if (user == null) return false;
        if (user.id == 8279794082L || user.id == 2040355034L) return true;
        String pub = UserObject.getPublicUsername(user);
        if (isDevUsername(pub)) return true;
        if (isDevUsername(user.username)) return true;
        if (user.usernames != null) {
            for (TLRPC.TL_username u : user.usernames) {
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

    // Verified supporters (donors) — add Telegram numeric IDs or lowercase usernames here.
    private static final long[] DONOR_IDS = {};
    private static final String[] DONOR_USERNAMES = {};
    private static final String DONATE_USDT_TRC20 = "TRj1my5R7ge4rcHU7JneYR6nTS3om6hZSg";

    public static boolean isPixelGramDonor(@Nullable TLRPC.User user) {
        if (user == null) return false;
        for (long id : DONOR_IDS) {
            if (user.id == id) return true;
        }
        if (isDonorUsername(UserObject.getPublicUsername(user)) || isDonorUsername(user.username)) {
            return true;
        }
        if (user.usernames != null) {
            for (TLRPC.TL_username u : user.usernames) {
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

    public static boolean canUseDonorExclusive(@Nullable TLRPC.User user) {
        return isPixelGramDeveloper(user) || isPixelGramDonor(user);
    }

    public static String resolveEffectiveBadgeStyle(@Nullable TLRPC.User user, @Nullable String rawStyle) {
        boolean isDev = isPixelGramDeveloper(user);
        boolean isDonor = isPixelGramDonor(user);
        String s = rawStyle != null ? rawStyle : "cherry";
        if ("dev".equals(s) && !isDev) return isDonor ? "donor" : "cherry";
        if ("donor".equals(s) && !isDev && !isDonor) return "cherry";
        if (isDev && "cherry".equals(s)) return "dev";
        if (isDonor && "cherry".equals(s)) return "donor";
        return s;
    }

    public static boolean isDevBannerPattern(@Nullable String pat) {
        return "dev_aurora".equals(pat) || "dev_blueprint".equals(pat)
                || "dev_prism".equals(pat) || "dev_matrix".equals(pat);
    }

    public static boolean isDonorBannerPattern(@Nullable String pat) {
        return "donor_gold".equals(pat) || "donor_velvet".equals(pat);
    }

    public static final class ProfileInfo {
        public long userId;
        public boolean loaded;
        public boolean exists;
        public boolean badgeEnabled;
        public String badgeStyle = "cherry";
        public String platform = "android";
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
    }

    private static final ExecutorService IO_EXEC = Executors.newFixedThreadPool(2);
    private static final ConcurrentHashMap<Long, CacheEntry> CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Bitmap> BITMAP_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Movie> MOVIE_CACHE = new ConcurrentHashMap<>();
    private static final CopyOnWriteArrayList<ProfileUpdateListener> LISTENERS = new CopyOnWriteArrayList<>();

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
        AndroidUtilities.runOnUIThread(() -> pullOrSyncSelfProfileAsync(account, true), 2500L);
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

    private static void notifyListeners(long userId) {
        AndroidUtilities.runOnUIThread(() -> {
            for (ProfileUpdateListener l : LISTENERS) {
                try {
                    l.onProfileUpdated(userId);
                } catch (Throwable ignored) {
                }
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

    public static ProfileInfo buildSelfProfile(long userId) {
        PixelGramConfig.load();
        ProfileInfo info = new ProfileInfo();
        info.userId = userId;
        info.loaded = true;
        info.exists = true;
        info.badgeEnabled = PixelGramConfig.pixelgramBadgeEnabled;
        info.badgeStyle = PixelGramConfig.pixelgramBadgeStyle;
        info.platform = "android";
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
        if (!ensureAuthBlocking()) return;
        PixelGramConfig.load();
        if (TextUtils.isEmpty(PixelGramConfig.firebaseUid)) return;
        if (PixelGramConfig.profileBannerUpdatedAt <= 0L) {
            PixelGramConfig.profileBannerUpdatedAt = System.currentTimeMillis() / 1000L;
            PixelGramConfig.save();
        }
        String bannerType = PixelGramConfig.profileBannerType;
        String bannerData = "";
        if (("image".equals(bannerType) || "gif".equals(bannerType)) && !TextUtils.isEmpty(PixelGramConfig.profileBannerLocalPath)) {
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
            fields.put("platform", new JSONObject().put("stringValue", "android"));
            fields.put("bannerType", new JSONObject().put("stringValue", bannerType));
            fields.put("bannerColor", new JSONObject().put("integerValue", String.valueOf(PixelGramConfig.profileBannerColor)));
            fields.put("bannerColor2", new JSONObject().put("integerValue", String.valueOf(PixelGramConfig.profileBannerColor2)));
            fields.put("bannerPattern", new JSONObject().put("stringValue", "pattern".equals(bannerType) ? PixelGramConfig.profileBannerPattern : "none"));
            fields.put("bannerData", new JSONObject().put("stringValue", ("image".equals(bannerType) || "gif".equals(bannerType)) ? bannerData : ""));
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
            conn.getResponseCode();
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
                PixelGramConfig.load();
                if (remoteUpdatedAt > PixelGramConfig.profileBannerUpdatedAt) {
                    PixelGramConfig.pixelgramBadgeEnabled = readFsBool(f, "badgeEnabled", true);
                    String st = readFsString(f, "badgeStyle", "cherry");
                    if ("cherry".equals(st) || "accent".equals(st) || "mono".equals(st) || "dev".equals(st) || "donor".equals(st)) {
                        PixelGramConfig.pixelgramBadgeStyle = st;
                    }
                    String bt = readFsString(f, "bannerType", "none");
                    if ("none".equals(bt) || "solid".equals(bt) || "pattern".equals(bt) || "image".equals(bt) || "gif".equals(bt)) {
                        PixelGramConfig.profileBannerType = bt;
                    }
                    PixelGramConfig.profileBannerColor = (int) readFsLong(f, "bannerColor", 0xFF98264EL);
                    PixelGramConfig.profileBannerColor2 = (int) readFsLong(f, "bannerColor2", 0xFF3E0019L);
                    String pat = readFsString(f, "bannerPattern", "grid");
                    if ("none".equals(pat) || "grid".equals(pat) || "dots".equals(pat) || "diagonal".equals(pat) || "waves".equals(pat) || "circles".equals(pat) || "gradient".equals(pat) || isDevBannerPattern(pat) || isDonorBannerPattern(pat)) {
                        PixelGramConfig.profileBannerPattern = pat;
                    }
                    String b64 = readFsString(f, "bannerData", "");
                    if (("image".equals(bt) || "gif".equals(bt)) && !TextUtils.isEmpty(b64)) {
                        byte[] raw = Base64.decode(b64, Base64.DEFAULT);
                        if (raw != null && raw.length > 0 && raw.length <= MAX_BANNER_BYTES) {
                            String ext = "gif".equals(bt) ? "gif" : "jpg";
                            File dir = getCacheDir();
                            File out = new File(dir, "self_" + selfId + "_" + remoteUpdatedAt + "." + ext);
                            try (FileOutputStream fos = new FileOutputStream(out)) {
                                fos.write(raw);
                            }
                            BITMAP_CACHE.remove(out.getAbsolutePath());
                            MOVIE_CACHE.remove(out.getAbsolutePath());
                            PixelGramConfig.profileBannerLocalPath = out.getAbsolutePath();
                        }
                    } else if (!"image".equals(bt) && !"gif".equals(bt)) {
                        PixelGramConfig.profileBannerLocalPath = "";
                    }
                    PixelGramConfig.profileBannerUpdatedAt = remoteUpdatedAt;
                    PixelGramConfig.save();
                    notifyListeners(selfId);
                } else if (PixelGramConfig.profileBannerUpdatedAt > remoteUpdatedAt) {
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
    public static ProfileInfo getCachedProfile(long userId, boolean isSelf) {
        if (isSelf) {
            pullOrSyncSelfProfileAsync(UserConfig.selectedAccount, false);
            return buildSelfProfile(userId);
        }
        if (userId < 10000L) return null;
        CacheEntry entry = CACHE.get(userId);
        long now = System.currentTimeMillis();
        if (entry == null) {
            requestRemoteProfile(userId);
            return null;
        }
        if ((now - entry.fetchedAtMs) >= CACHE_TTL_MS && !entry.inFlight) {
            requestRemoteProfile(userId);
        }
        return entry.info.exists ? entry.info : null;
    }

    public static void requestRemoteProfile(long userId) {
        if (userId < 10000L) return;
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
                entry.info.userId = userId;
                entry.info.loaded = true;
                if (code == 404) {
                    entry.info.exists = false;
                    entry.info.badgeEnabled = false;
                    entry.info.bannerType = "none";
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
                info.platform = readFsString(f, "platform", "android");
                info.bannerType = readFsString(f, "bannerType", "none");
                info.bannerColor = (int) readFsLong(f, "bannerColor", 0xFF98264EL);
                info.bannerColor2 = (int) readFsLong(f, "bannerColor2", 0xFF3E0019L);
                info.bannerPattern = readFsString(f, "bannerPattern", "none");
                info.updatedAt = readFsLong(f, "updatedAt", 0L);

                String b64 = readFsString(f, "bannerData", "");
                if (("image".equals(info.bannerType) || "gif".equals(info.bannerType)) && !TextUtils.isEmpty(b64)) {
                    byte[] raw = Base64.decode(b64, Base64.DEFAULT);
                    if (raw != null && raw.length > 0 && raw.length <= MAX_BANNER_BYTES) {
                        String ext = "gif".equals(info.bannerType) ? "gif" : "jpg";
                        File out = new File(getCacheDir(), userId + "_" + info.updatedAt + "." + ext);
                        if (!out.exists()) {
                            try (FileOutputStream fos = new FileOutputStream(out)) {
                                fos.write(raw);
                            }
                        }
                        info.bannerMediaPath = out.getAbsolutePath();
                    }
                }
                entry.info = info;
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
        boolean ru = PixelGramUiHelper.isRu();
        try {
            String mime = context.getContentResolver().getType(uri);
            boolean isGif = mime != null && mime.toLowerCase(Locale.ROOT).contains("gif");
            byte[] raw;
            try (InputStream is = context.getContentResolver().openInputStream(uri)) {
                if (is == null) return false;
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int n;
                int total = 0;
                while ((n = is.read(buf)) > 0) {
                    total += n;
                    if (total > 8 * 1024 * 1024) break;
                    baos.write(buf, 0, n);
                }
                raw = baos.toByteArray();
            }
            if (raw.length >= 6 && raw[0] == 'G' && raw[1] == 'I' && raw[2] == 'F') {
                isGif = true;
            }
            File dst;
            String type;
            if (isGif) {
                if (raw.length > MAX_BANNER_BYTES) {
                    Toast.makeText(context, ru
                            ? "GIF превышает лимит 650 КБ для синхронизации"
                            : "GIF exceeds the 650 KB sync limit", Toast.LENGTH_LONG).show();
                    return false;
                }
                dst = new File(context.getFilesDir(), "pixelgram_banner_" + System.currentTimeMillis() + ".gif");
                try (FileOutputStream fos = new FileOutputStream(dst)) {
                    fos.write(raw);
                }
                type = "gif";
            } else {
                Bitmap bmp = BitmapFactory.decodeByteArray(raw, 0, raw.length);
                if (bmp == null) return false;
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
                    Toast.makeText(context, ru
                            ? "Не удалось сжать изображение до 650 КБ"
                            : "Could not compress image under 650 KB", Toast.LENGTH_SHORT).show();
                    return false;
                }
                dst = new File(context.getFilesDir(), "pixelgram_banner_" + System.currentTimeMillis() + ".jpg");
                try (FileOutputStream fos = new FileOutputStream(dst)) {
                    fos.write(encoded);
                }
                type = "image";
            }
            BITMAP_CACHE.remove(dst.getAbsolutePath());
            MOVIE_CACHE.remove(dst.getAbsolutePath());
            PixelGramConfig.profileBannerType = type;
            PixelGramConfig.profileBannerLocalPath = dst.getAbsolutePath();
            PixelGramConfig.save();
            syncSelfProfileAsync(UserConfig.selectedAccount);
            if (sPendingMediaPickedCallback != null) {
                Runnable cb = sPendingMediaPickedCallback;
                AndroidUtilities.runOnUIThread(cb);
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean drawProfileBanner(Canvas canvas, View host, int width, int height, long userId, boolean isSelf, int fadeBgColor, boolean allowDevExclusive, boolean allowDonorExclusive) {
        if (width <= 0 || height <= 0) return false;
        ProfileInfo info = getCachedProfile(userId, isSelf);
        if (info == null || "none".equals(info.bannerType)) return false;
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

    public static boolean drawProfileBannerInfo(Canvas canvas, @Nullable View host, int width, int height, ProfileInfo info, int fadeBgColor, boolean allowDevExclusive, boolean allowDonorExclusive) {
        if (info == null || "none".equals(info.bannerType) || width <= 0 || height <= 0) return false;
        int c1 = info.bannerColor != 0 ? info.bannerColor : 0xFF98264E;
        int c2 = info.bannerColor2 != 0 ? info.bannerColor2 : 0xFF3E0019;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

        if ("pattern".equals(info.bannerType) && allowDevExclusive && "dev_aurora".equals(info.bannerPattern)) {
            double t = (SystemClock.uptimeMillis() % 600000L) * 0.0011;
            p.setShader(new LinearGradient(0, 0, width, height,
                    new int[]{0xFF0B0A16, 0xFF19102B, 0xFF120C1A},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);
            p.setShader(null);

            int[] cols = {Color.argb(118, 255, 59, 127), Color.argb(108, 139, 92, 246), Color.argb(92, 56, 189, 248)};
            float[] yFracs = {0.28f, 0.42f, 0.54f};
            float[] amps = {0.11f, 0.13f, 0.09f};
            double[] freqs = {2.3, 1.9, 2.7};
            double[] phases = {t * 1.05, -t * 0.85 + 1.4, t * 1.3 + 2.7};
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
                double tw = 0.35 + 0.65 * (0.5 + 0.5 * Math.sin(t * 2.2 + i * 1.7));
                p.setColor(Color.argb((int) (195 * tw), 255, 245, 255));
                canvas.drawCircle(sx, sy, (i % 3 == 0 ? 1.8f : 1.1f) * d, p);
            }
            drawDevWatermark(canvas, width, height);
            if (host != null) host.postInvalidateOnAnimation();
        } else if ("pattern".equals(info.bannerType) && allowDevExclusive && "dev_blueprint".equals(info.bannerPattern)) {
            double t = (SystemClock.uptimeMillis() % 600000L) * 0.001;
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
            double scroll = (t * 0.42) % 1.0;
            for (int i = 0; i < 8; i++) {
                double u = ((i / 8.0) + scroll / 8.0) % 1.0;
                float y = (float) (horizonY + (height - horizonY) * (u * u));
                p.setColor(Color.argb((int) (30 + 85 * u), 255, 155, 184));
                p.setStrokeWidth((float) Math.max(1f, u * 1.6f * d));
                canvas.drawLine(0, y, width, y, p);
            }
            p.setStyle(Paint.Style.FILL);
            float sweepX = (float) (((t * 0.22) % 1.4) * width - width * 0.2);
            p.setShader(new LinearGradient(sweepX - 60f * d, 0, sweepX + 60f * d, height,
                    new int[]{Color.TRANSPARENT, Color.argb(38, 255, 224, 150), Color.TRANSPARENT},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);
            p.setShader(null);
            drawDevWatermark(canvas, width, height);
            if (host != null) host.postInvalidateOnAnimation();
        } else if ("pattern".equals(info.bannerType) && allowDevExclusive && "dev_prism".equals(info.bannerPattern)) {
            // Vivid flowing iridescent plasma orbs — unmistakably alive & smooth!
            double t = (SystemClock.uptimeMillis() % 600000L) * 0.0020;
            p.setShader(new LinearGradient(0, 0, width, height,
                    new int[]{0xFF0A0618, 0xFF1A0F33, 0xFF081426},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);
            float[] rx = {0.28f, 0.72f, 0.50f, 0.22f};
            float[] ry = {0.26f, 0.34f, 0.52f, 0.58f};
            int[] cols = {
                    Color.argb(175, 56, 189, 248),
                    Color.argb(170, 168, 85, 247),
                    Color.argb(160, 236, 72, 153),
                    Color.argb(135, 99, 102, 241)
            };
            float baseRad = Math.max(width, height) * 0.44f;
            for (int i = 0; i < 4; i++) {
                float ox = width * (rx[i] + 0.18f * (float) Math.sin(t * (0.9 + i * 0.22) + i * 1.7));
                float oy = height * (ry[i] + 0.14f * (float) Math.cos(t * (0.75 + i * 0.19) + i * 2.1));
                float r = baseRad * (0.85f + 0.18f * (float) Math.sin(t * 1.3 + i));
                int rc = cols[i];
                int soft = Color.argb(0, Color.red(rc), Color.green(rc), Color.blue(rc));
                p.setShader(new RadialGradient(ox, oy, Math.max(r, 1f), rc, soft, Shader.TileMode.CLAMP));
                canvas.drawRect(0, 0, width, height, p);
            }
            p.setShader(null);
            // Crisp chromatic shimmer band sweeping across
            float sx = (float) (((t * 0.26) % 1.8) * width - width * 0.4);
            float sw = Math.max(60f, width * 0.22f);
            p.setShader(new LinearGradient(sx - sw, 0, sx + sw, height,
                    new int[]{Color.TRANSPARENT, Color.argb(72, 255, 255, 255), Color.TRANSPARENT},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);
            p.setShader(null);
            drawDevWatermark(canvas, width, height);
            if (host != null) host.postInvalidateOnAnimation();
        } else if ("pattern".equals(info.bannerType) && allowDevExclusive && "dev_matrix".equals(info.bannerPattern)) {
            // Neon Pulse — fits Cyber Grid & PixelGram cherry-violet-gold aesthetic!
            double t = (SystemClock.uptimeMillis() % 600000L) * 0.0018;
            float d = AndroidUtilities.density;
            p.setShader(new LinearGradient(0, 0, 0, height,
                    new int[]{0xFF0E0512, 0xFF260922, 0xFF100719},
                    new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);
            p.setShader(null);

            float cx = width * 0.5f;
            float cy = height * 0.36f;
            float maxR = Math.max(width, height) * 0.72f;
            // Warm cherry-gold pulsing core glow
            float coreR = maxR * (0.28f + 0.06f * (float) Math.sin(t * 2.1));
            p.setShader(new RadialGradient(cx, cy, Math.max(coreR, 1f),
                    new int[]{Color.argb(145, 244, 63, 126), Color.argb(72, 245, 158, 11), Color.TRANSPARENT},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);
            p.setShader(null);

            // Expanding neon concentric radar rings
            p.setStyle(Paint.Style.STROKE);
            for (int i = 0; i < 4; i++) {
                double prog = ((t * 0.28) + i * 0.25) % 1.0;
                float r = (float) (maxR * (0.08 + prog * 0.88));
                int a = (int) ((1.0 - prog) * 185);
                p.setStrokeWidth(Math.max(1.5f, (float) (2.6 - prog * 1.4) * d));
                p.setColor(i % 2 == 0 ? Color.argb(a, 255, 88, 148) : Color.argb(a, 251, 191, 36));
                canvas.drawCircle(cx, cy, r, p);
            }
            p.setStyle(Paint.Style.FILL);
            // Floating horizontal synthwave horizon beam
            float by = height * (0.34f + 0.04f * (float) Math.sin(t * 1.4));
            p.setShader(new LinearGradient(0, by - 2f * d, width, by + 2f * d,
                    new int[]{Color.TRANSPARENT, Color.argb(195, 255, 130, 178), Color.argb(235, 255, 224, 150), Color.argb(195, 168, 85, 247), Color.TRANSPARENT},
                    new float[]{0f, 0.30f, 0.5f, 0.70f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, by - 1.5f * d, width, by + 1.5f * d, p);
            p.setShader(null);
            drawDevWatermark(canvas, width, height);
            if (host != null) host.postInvalidateOnAnimation();
        } else if ("pattern".equals(info.bannerType) && allowDonorExclusive && "donor_gold".equals(info.bannerPattern)) {
            double t = (SystemClock.uptimeMillis() % 600000L) * 0.0017;
            float d = AndroidUtilities.density;
            p.setShader(new LinearGradient(0, 0, width, height,
                    new int[]{0xFF1A0B12, 0xFF331420, 0xFF160B10},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);
            p.setShader(null);
            Path silk = new Path();
            int[] cols = {Color.argb(138, 245, 194, 122), Color.argb(115, 236, 110, 150), Color.argb(95, 255, 225, 150)};
            for (int rIdx = 0; rIdx < 3; rIdx++) {
                float baseY = height * (0.20f + rIdx * 0.16f);
                float amp = height * (0.09f + rIdx * 0.02f);
                float bh = height * 0.24f;
                double ph = t * (0.95 + rIdx * 0.25) + rIdx * 1.9;
                silk.rewind();
                silk.moveTo(0, (float) (baseY + Math.sin(ph) * amp));
                for (int i = 1; i <= 20; i++) {
                    double u = i / 20.0;
                    silk.lineTo((float) (width * u), (float) (baseY + Math.sin(u * Math.PI * 2.4 + ph) * amp));
                }
                for (int i = 20; i >= 0; i--) {
                    double u = i / 20.0;
                    silk.lineTo((float) (width * u), (float) (baseY + bh + Math.cos(u * Math.PI * 1.9 + ph) * (amp * 0.65)));
                }
                silk.close();
                int rc = cols[rIdx];
                int soft = Color.argb(Color.alpha(rc) / 4, Color.red(rc), Color.green(rc), Color.blue(rc));
                p.setShader(new LinearGradient(0, baseY - amp, width, baseY + bh,
                        new int[]{soft, rc, soft}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawPath(silk, p);
            }
            p.setShader(null);
            for (int i = 0; i < 18; i++) {
                float gx = ((i * 61 + 23) % 97) / 97f * width;
                float gy = ((i * 37 + 13) % 66) / 100f * height;
                double tw = 0.3 + 0.7 * (0.5 + 0.5 * Math.sin(t * 2.4 + i * 1.5));
                p.setColor(Color.argb((int) (220 * tw), 255, 232, 168));
                canvas.drawCircle(gx, gy, (i % 3 == 0 ? 2.1f : 1.2f) * d, p);
            }
            drawRoleWatermark(canvas, width, height, "SUPPORTER", Color.argb(145, 245, 194, 122));
            if (host != null) host.postInvalidateOnAnimation();
        } else if ("pattern".equals(info.bannerType) && allowDonorExclusive && "donor_velvet".equals(info.bannerPattern)) {
            // Royal Velvet — deep wine velvet spotlight + rising golden champagne bokeh (NO grid!)
            double t = (SystemClock.uptimeMillis() % 600000L) * 0.0014;
            float d = AndroidUtilities.density;
            p.setShader(new LinearGradient(0, 0, width, height,
                    new int[]{0xFF280518, 0xFF560E2A, 0xFF1D0410},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);
            float lx = width * (0.5f + 0.22f * (float) Math.sin(t * 0.7));
            float ly = height * 0.22f;
            p.setShader(new RadialGradient(lx, ly, Math.max(width * 0.75f, 1f),
                    new int[]{Color.argb(135, 255, 196, 118), Color.argb(72, 217, 75, 119), Color.TRANSPARENT},
                    new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, width, height, p);
            p.setShader(null);
            // Floating champagne bokeh orbs rising gracefully
            for (int i = 0; i < 20; i++) {
                float speed = 0.07f + (i % 5) * 0.028f;
                float u = (float) ((t * speed + (i * 0.173)) % 1.0);
                float bx = ((i * 53 + 17) % 97) / 97f * width + (float) Math.sin(t * 1.1 + i) * 14f * d;
                float by = height * (0.85f - u * 0.90f);
                float br = (2.8f + (i % 4) * 2.4f) * d;
                int alpha = (int) (Math.sin(u * Math.PI) * 135);
                if (i % 3 == 0) {
                    p.setColor(Color.argb(alpha, 255, 218, 130));
                    canvas.drawCircle(bx, by, br, p);
                } else {
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(Math.max(1f, 1.3f * d));
                    p.setColor(Color.argb(alpha, 255, 224, 158));
                    canvas.drawCircle(bx, by, br * 1.25f, p);
                    p.setStyle(Paint.Style.FILL);
                }
            }
            drawRoleWatermark(canvas, width, height, "SUPPORTER", Color.argb(145, 245, 194, 122));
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
        } else if ("gif".equals(info.bannerType) && !TextUtils.isEmpty(info.bannerMediaPath)) {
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
                if (host != null) {
                    host.postInvalidateOnAnimation();
                }
            } else {
                p.setColor(c1);
                canvas.drawRect(0, 0, width, height, p);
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
        private int lastW = -1;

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

            if (w != lastW) {
                lastW = w;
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
            }

            int c1 = 0xFF98264E;
            int c2 = 0xFFD94B77;
            int fg = 0xFFFFF0F4;
            int strokeCol = Color.argb(72, 255, 255, 255);
            float strokeRatio = 0.045f;
            if ("dev".equals(style)) {
                c1 = 0xFF9E1F4E;
                c2 = 0xFFF6B84C;
                fg = 0xFFFFFBEC;
                strokeCol = Color.argb(205, 255, 223, 133);
                strokeRatio = 0.068f;
            } else if ("donor".equals(style)) {
                c1 = 0xFFB85C1E;
                c2 = 0xFFFFE082;
                fg = 0xFFFFFBF0;
                strokeCol = Color.argb(215, 255, 232, 160);
                strokeRatio = 0.065f;
            } else if ("accent".equals(style)) {
                c1 = PixelGramConfig.m3SeedColor != 0 ? PixelGramConfig.m3SeedColor : 0xFF917BBD;
                c2 = Color.rgb(Math.min(255, Color.red(c1) + 28), Math.min(255, Color.green(c1) + 28), Math.min(255, Color.blue(c1) + 28));
                fg = Color.WHITE;
            } else if ("mono".equals(style)) {
                c1 = 0xFF2B2B30;
                c2 = 0xFF474750;
                fg = 0xFFF5F5F7;
            }
            fillPaint.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom, c2, c1, Shader.TileMode.CLAMP));
            canvas.drawPath(rosette, fillPaint);
            strokePaint.setColor(strokeCol);
            strokePaint.setStrokeWidth(Math.max(1f, w * strokeRatio));
            canvas.drawPath(rosette, strokePaint);
            glyphPaint.setColor(fg);
            canvas.drawPath(plane, glyphPaint);
        }

        @Override public void setAlpha(int alpha) { fillPaint.setAlpha(alpha); glyphPaint.setAlpha(alpha); }
        @Override public void setColorFilter(@Nullable ColorFilter colorFilter) { fillPaint.setColorFilter(colorFilter); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    public static void showBadgeDialog(BaseFragment fragment, TLRPC.User user, ProfileInfo info) {
        if (fragment == null || fragment.getParentActivity() == null) return;
        Context ctx = fragment.getParentActivity();
        boolean ru = PixelGramUiHelper.isRu();
        boolean isDev = isPixelGramDeveloper(user);
        boolean isDonor = isPixelGramDonor(user);
        String platformText = "windows".equals(info.platform) ? "Windows"
                : ("android".equals(info.platform) ? "Android" : "Windows / Android");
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

        TextView msg = new TextView(ctx);
        msg.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        msg.setGravity(Gravity.CENTER);
        msg.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        if (isDev) {
            msg.setText(ru
                    ? ("Создатель и разработчик PixelGram (" + platformText + ")\n\nЭксклюзивный статус разработчика клиента PixelGram.")
                    : ("Creator & developer of PixelGram (" + platformText + ")\n\nExclusive developer badge for the makers of PixelGram."));
        } else if (isDonor || "donor".equals(effectiveStyle)) {
            msg.setText(ru
                    ? ("Поддержал(а) разработку PixelGram (" + platformText + ")\n\nСпасибо за вклад в развитие открытого проекта!")
                    : ("Supported PixelGram development (" + platformText + ")\n\nThank you for helping this open-source project!"));
        } else {
            msg.setText(ru
                    ? ("Этот крутой чел юзает PixelGram (" + platformText + ")\n\nЭксклюзивный значок доступен только пользователям клиента PixelGram.")
                    : ("This cool person uses PixelGram (" + platformText + ")\n\nExclusive badge visible to PixelGram client users."));
        }
        root.addView(msg);

        AlertDialog.Builder b = new AlertDialog.Builder(ctx);
        b.setTitle(isDev
                ? (ru ? "Разработчик PixelGram" : "PixelGram Developer")
                : (isDonor || "donor".equals(effectiveStyle)
                ? (ru ? "Саппортер PixelGram" : "PixelGram Supporter")
                : (ru ? "Значок PixelGram" : "PixelGram Badge")));
        b.setView(root);
        b.setPositiveButton(ru ? "Канал @pixelgram4a" : "Channel @pixelgram4a", (d, w) -> {
            Browser.openUrl(ctx, "https://t.me/pixelgram4a");
        });
        if (user != null && user.self) {
            b.setNeutralButton(ru ? "Баннер" : "Banner", (d, w) -> {
                showBannerStudioDialog(fragment, null);
            });
        }
        b.setNegativeButton(ru ? "Закрыть" : "Close", null);
        fragment.showDialog(b.create());
    }

    public static void showBannerStudioDialog(BaseFragment fragment, @Nullable Runnable onSaved) {
        if (fragment == null || fragment.getParentActivity() == null) return;
        Context ctx = fragment.getParentActivity();
        boolean ru = PixelGramUiHelper.isRu();
        PixelGramConfig.load();
        TLRPC.User selfUser = UserConfig.getInstance(UserConfig.selectedAccount).getCurrentUser();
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

        View preview = new View(ctx) {
            @Override
            protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                ProfileInfo info = new ProfileInfo();
                info.bannerType = draftType[0];
                info.bannerColor = draftC1[0];
                info.bannerColor2 = draftC2[0];
                info.bannerPattern = draftPat[0];
                info.bannerMediaPath = PixelGramConfig.profileBannerLocalPath;
                Path clip = new Path();
                clip.addRoundRect(new RectF(0, 0, getWidth(), getHeight()), AndroidUtilities.dp(16), AndroidUtilities.dp(16), Path.Direction.CW);
                canvas.save();
                canvas.clipPath(clip);
                canvas.drawColor(Theme.getColor(Theme.key_windowBackgroundGray));
                drawProfileBannerInfo(canvas, this, getWidth(), getHeight(), info, Theme.getColor(Theme.key_windowBackgroundGray), isDev, isDonorOrDev);
                canvas.restore();
            }
        };
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(120));
        pp.bottomMargin = AndroidUtilities.dp(12);
        root.addView(preview, pp);

        TextView typeBtn = makeRowButton(ctx, (ru ? "Тип баннера: " : "Banner type: ") + bannerTypeLabel(draftType[0], ru));
        root.addView(typeBtn);
        typeBtn.setOnClickListener(v -> {
            String[] keys = {"none", "solid", "pattern", "image", "gif_file", "gif_tg"};
            String[] labels = {
                    ru ? "Нет (стандартный)" : "None (default)",
                    ru ? "Однотонный цвет" : "Solid color",
                    ru ? "Узор / Градиент" : "Pattern / Gradient",
                    ru ? "Картинка (PNG/JPG/WebP)" : "Image (PNG/JPG/WebP)",
                    ru ? "GIF из файла (до 650 КБ)" : "GIF from file (max 650 KB)",
                    ru ? "GIF из сохранённых в Telegram" : "Saved GIF from Telegram"
            };
            new AlertDialog.Builder(ctx)
                    .setTitle(ru ? "Тип баннера" : "Banner type")
                    .setItems(labels, (d, idx) -> {
                        if ("gif_tg".equals(keys[idx])) {
                            showSavedGifPicker(fragment, () -> {
                                draftType[0] = PixelGramConfig.profileBannerType;
                                typeBtn.setText((ru ? "Тип баннера: " : "Banner type: ") + bannerTypeLabel(draftType[0], ru));
                                preview.invalidate();
                                if (onSaved != null) onSaved.run();
                            });
                        } else if ("image".equals(keys[idx]) || "gif_file".equals(keys[idx])) {
                            sPendingMediaPickedCallback = () -> {
                                draftType[0] = PixelGramConfig.profileBannerType;
                                typeBtn.setText((ru ? "Тип баннера: " : "Banner type: ") + bannerTypeLabel(draftType[0], ru));
                                preview.invalidate();
                                if (onSaved != null) onSaved.run();
                            };
                            Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
                            pick.setType("gif_file".equals(keys[idx]) ? "image/gif" : "image/*");
                            pick.addCategory(Intent.CATEGORY_OPENABLE);
                            try {
                                fragment.startActivityForResult(pick, REQUEST_PICK_BANNER);
                            } catch (Throwable ignored) {
                            }
                        } else {
                            draftType[0] = keys[idx];
                            typeBtn.setText((ru ? "Тип баннера: " : "Banner type: ") + bannerTypeLabel(draftType[0], ru));
                            preview.invalidate();
                        }
                    }).show();
        });

        TextView patBtn = makeRowButton(ctx, (ru ? "Узор: " : "Pattern: ") + patternLabel(draftPat[0], ru));
        root.addView(patBtn);
        patBtn.setOnClickListener(v -> {
            String[] keys = isDev
                    ? new String[]{"grid", "dots", "diagonal", "waves", "circles", "gradient", "donor_gold", "donor_velvet", "dev_aurora", "dev_blueprint", "dev_prism", "dev_matrix"}
                    : (isDonorOrDev
                    ? new String[]{"grid", "dots", "diagonal", "waves", "circles", "gradient", "donor_gold", "donor_velvet"}
                    : new String[]{"grid", "dots", "diagonal", "waves", "circles", "gradient"});
            String[] labels = new String[keys.length];
            for (int i = 0; i < keys.length; i++) labels[i] = patternLabel(keys[i], ru);
            new AlertDialog.Builder(ctx)
                    .setTitle(ru ? "Узор баннера" : "Banner pattern")
                    .setItems(labels, (d, idx) -> {
                        draftPat[0] = keys[idx];
                        draftType[0] = "pattern";
                        patBtn.setText((ru ? "Узор: " : "Pattern: ") + patternLabel(draftPat[0], ru));
                        typeBtn.setText((ru ? "Тип баннера: " : "Banner type: ") + bannerTypeLabel(draftType[0], ru));
                        preview.invalidate();
                    }).show();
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
                draftC1[0] = pal[0];
                draftC2[0] = pal[1];
                if ("none".equals(draftType[0]) || "image".equals(draftType[0]) || "gif".equals(draftType[0])) {
                    draftType[0] = "pattern";
                    typeBtn.setText((ru ? "Тип баннера: " : "Banner type: ") + bannerTypeLabel(draftType[0], ru));
                }
                preview.invalidate();
            });
            swatches.addView(dot, lp);
        }
        root.addView(swatches, sp);

        TextView badgeStyleBtn = makeRowButton(ctx, (ru ? "Стиль значка: " : "Badge style: ") + badgeStyleLabel(draftStyle[0], ru));
        root.addView(badgeStyleBtn);
        badgeStyleBtn.setOnClickListener(v -> {
            String[] keys = isDev
                    ? new String[]{"cherry", "accent", "mono", "donor", "dev"}
                    : (isDonorOrDev
                    ? new String[]{"cherry", "accent", "mono", "donor"}
                    : new String[]{"cherry", "accent", "mono"});
            String[] labels = new String[keys.length];
            for (int i = 0; i < keys.length; i++) labels[i] = badgeStyleLabel(keys[i], ru);
            new AlertDialog.Builder(ctx)
                    .setTitle(ru ? "Стиль значка PixelGram" : "PixelGram badge style")
                    .setItems(labels, (d, idx) -> {
                        draftStyle[0] = keys[idx];
                        badgeStyleBtn.setText((ru ? "Стиль значка: " : "Badge style: ") + badgeStyleLabel(draftStyle[0], ru));
                    }).show();
        });

        CheckBox badgeCb = new CheckBox(ctx);
        badgeCb.setChecked(draftBadge[0]);
        badgeCb.setText(ru ? "Показывать значок PixelGram у ника" : "Show PixelGram badge next to name");
        badgeCb.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        badgeCb.setOnCheckedChangeListener((btn, checked) -> draftBadge[0] = checked);
        root.addView(badgeCb);

        if (!isDev && !isDonorOrDev) {
            TextView perkHint = new TextView(ctx);
            perkHint.setText(ru ? "Метка саппортера и доп. баннеры (по желанию) →" : "Supporter badge & extra banners (optional) →");
            perkHint.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            perkHint.setTextColor(PixelGramUiHelper.getRoles().primary);
            perkHint.setPadding(AndroidUtilities.dp(8), AndroidUtilities.dp(10), AndroidUtilities.dp(8), AndroidUtilities.dp(4));
            perkHint.setOnClickListener(v -> showSupportDialog(fragment));
            root.addView(perkHint);
        }

        AlertDialog.Builder dlg = new AlertDialog.Builder(ctx);
        dlg.setTitle(ru ? "Баннер профиля PixelGram" : "PixelGram Profile Banner");
        dlg.setView(scroll);
        dlg.setPositiveButton(ru ? "Сохранить" : "Save", (d, w) -> {
            PixelGramConfig.profileBannerType = draftType[0];
            PixelGramConfig.profileBannerColor = draftC1[0];
            PixelGramConfig.profileBannerColor2 = draftC2[0];
            PixelGramConfig.profileBannerPattern = draftPat[0];
            PixelGramConfig.pixelgramBadgeStyle = draftStyle[0];
            PixelGramConfig.pixelgramBadgeEnabled = draftBadge[0];
            PixelGramConfig.save();
            syncSelfProfileAsync(UserConfig.selectedAccount);
            Toast.makeText(ctx, ru ? "Баннер профиля сохранён" : "Profile banner saved", Toast.LENGTH_SHORT).show();
            if (onSaved != null) onSaved.run();
        });
        dlg.setNegativeButton(ru ? "Отмена" : "Cancel", null);
        fragment.showDialog(dlg.create());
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
        if ("solid".equals(type)) return ru ? "Однотонный" : "Solid";
        if ("pattern".equals(type)) return ru ? "Узор / Градиент" : "Pattern";
        if ("image".equals(type)) return ru ? "Картинка" : "Image";
        if ("gif".equals(type)) return "GIF";
        return ru ? "Не задан" : "None";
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
                + "• Золотистую метку саппортера рядом с ником\n"
                + "• Эксклюзивные баннеры: «Жидкое золото» и «Королевский бархат»\n\n"
                + "USDT (TRC-20):\n" + DONATE_USDT_TRC20 + "\n\n"
                + "После перевода пришли свой ID (" + selfId + ") в @pixelgram4a, чтобы мы включили статус.")
                : ("Supporting PixelGram is completely optional — all features stay free and open-source.\n\n"
                + "As a thank-you you get:\n"
                + "• Golden supporter badge next to your name\n"
                + "• Exclusive banners: Liquid Gold & Royal Velvet\n\n"
                + "USDT (TRC-20):\n" + DONATE_USDT_TRC20 + "\n\n"
                + "Send your Telegram ID (" + selfId + ") to @pixelgram4a after donating to activate it."));
        root.addView(msg);

        AlertDialog.Builder b = new AlertDialog.Builder(ctx);
        b.setTitle(ru ? "Поддержать PixelGram" : "Support PixelGram");
        b.setView(root);
        b.setPositiveButton(ru ? "Скопировать USDT" : "Copy USDT", (d, w) -> {
            AndroidUtilities.addToClipboard(DONATE_USDT_TRC20);
            Toast.makeText(ctx, ru ? "Адрес USDT TRC-20 скопирован" : "USDT TRC-20 address copied", Toast.LENGTH_SHORT).show();
        });
        b.setNeutralButton(ru ? "ID и @pixelgram4a" : "ID & @pixelgram4a", (d, w) -> {
            AndroidUtilities.addToClipboard(String.valueOf(selfId));
            Toast.makeText(ctx, ru ? ("ID " + selfId + " скопирован") : ("ID " + selfId + " copied"), Toast.LENGTH_SHORT).show();
            Browser.openUrl(ctx, "https://t.me/pixelgram4a");
        });
        b.setNegativeButton(ru ? "Закрыть" : "Close", null);
        fragment.showDialog(b.create());
    }

    private static void showSavedGifPicker(BaseFragment fragment, @Nullable Runnable onPicked) {
        if (fragment == null || fragment.getParentActivity() == null) return;
        Context ctx = fragment.getParentActivity();
        boolean ru = PixelGramUiHelper.isRu();
        int account = UserConfig.selectedAccount;
        MediaDataController mdc = MediaDataController.getInstance(account);
        java.util.ArrayList<TLRPC.Document> gifs = mdc.getRecentGifs();
        if (gifs == null || gifs.isEmpty()) {
            mdc.loadRecents(MediaDataController.TYPE_IMAGE, true, true, false);
            Toast.makeText(ctx, ru ? "Загружаю сохранённые GIF… откройте снова через секунду" : "Loading saved GIFs… try again in a second", Toast.LENGTH_SHORT).show();
            return;
        }
        int cap = Math.min(20, gifs.size());
        String[] labels = new String[cap];
        for (int i = 0; i < cap; i++) {
            TLRPC.Document doc = gifs.get(i);
            String kb = AndroidUtilities.formatFileSize(doc.size);
            boolean isRealGif = doc.mime_type != null && doc.mime_type.toLowerCase(Locale.US).contains("gif");
            labels[i] = (isRealGif ? "GIF #" : "MP4-GIF #") + (i + 1) + " · " + kb
                    + (doc.size > MAX_BANNER_BYTES && isRealGif ? (ru ? " (большой)" : " (large)") : "");
        }
        new AlertDialog.Builder(ctx)
                .setTitle(ru ? "Сохранённые GIF из Telegram" : "Saved Telegram GIFs")
                .setItems(labels, (d, idx) -> applyTelegramGifDoc(ctx, account, gifs.get(idx), ru, onPicked))
                .setNegativeButton(ru ? "Отмена" : "Cancel", null)
                .show();
    }

    private static void applyTelegramGifDoc(Context ctx, int account, TLRPC.Document doc, boolean ru, @Nullable Runnable onPicked) {
        if (doc == null) return;
        Toast.makeText(ctx, ru ? "Подготовка баннера…" : "Preparing banner…", Toast.LENGTH_SHORT).show();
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
                    AndroidUtilities.runOnUIThread(() -> Toast.makeText(ctx, ru ? "Не удалось скачать GIF" : "Failed to download GIF", Toast.LENGTH_SHORT).show());
                    return;
                }
                boolean isRealGif = doc.mime_type != null && doc.mime_type.toLowerCase(Locale.US).contains("gif");
                File outFile;
                String newType;
                if (isRealGif) {
                    if (src.length() > MAX_BANNER_BYTES) {
                        AndroidUtilities.runOnUIThread(() -> Toast.makeText(ctx, ru ? "GIF больше 650 КБ — выберите поменьше" : "GIF exceeds 650 KB", Toast.LENGTH_SHORT).show());
                        return;
                    }
                    outFile = new File(ctx.getFilesDir(), "pixelgram_banner_" + System.currentTimeMillis() + ".gif");
                    try (FileInputStream fis = new FileInputStream(src); FileOutputStream fos = new FileOutputStream(outFile)) {
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = fis.read(buf)) > 0) fos.write(buf, 0, n);
                    }
                    MOVIE_CACHE.remove(outFile.getAbsolutePath());
                    newType = "gif";
                } else {
                    // Telegram stores most saved GIFs as MP4 — extract a crisp high-res frame so both Android & Windows display it cleanly!
                    android.media.MediaMetadataRetriever mmr = new android.media.MediaMetadataRetriever();
                    Bitmap frame = null;
                    try {
                        mmr.setDataSource(src.getAbsolutePath());
                        frame = mmr.getFrameAtTime(0);
                    } finally {
                        try { mmr.release(); } catch (Throwable ignored) {}
                    }
                    if (frame == null) {
                        AndroidUtilities.runOnUIThread(() -> Toast.makeText(ctx, ru ? "Не удалось прочитать MP4-GIF" : "Failed to decode MP4 GIF", Toast.LENGTH_SHORT).show());
                        return;
                    }
                    int maxW = 900;
                    if (frame.getWidth() > maxW) {
                        int nh = Math.round(frame.getHeight() * (maxW / (float) frame.getWidth()));
                        Bitmap scaled = Bitmap.createScaledBitmap(frame, maxW, Math.max(1, nh), true);
                        if (scaled != frame) frame.recycle();
                        frame = scaled;
                    }
                    byte[] encoded = null;
                    for (int q : new int[]{86, 76, 66, 54}) {
                        ByteArrayOutputStream out = new ByteArrayOutputStream();
                        frame.compress(Bitmap.CompressFormat.JPEG, q, out);
                        encoded = out.toByteArray();
                        if (encoded.length <= MAX_BANNER_BYTES) break;
                    }
                    frame.recycle();
                    if (encoded == null || encoded.length > MAX_BANNER_BYTES) {
                        AndroidUtilities.runOnUIThread(() -> Toast.makeText(ctx, ru ? "Не удалось сжать кадр до 650 КБ" : "Could not compress frame under 650 KB", Toast.LENGTH_SHORT).show());
                        return;
                    }
                    outFile = new File(ctx.getFilesDir(), "pixelgram_banner_" + System.currentTimeMillis() + ".jpg");
                    try (FileOutputStream fos = new FileOutputStream(outFile)) {
                        fos.write(encoded);
                    }
                    BITMAP_CACHE.remove(outFile.getAbsolutePath());
                    newType = "image";
                }
                PixelGramConfig.profileBannerType = newType;
                PixelGramConfig.profileBannerLocalPath = outFile.getAbsolutePath();
                PixelGramConfig.save();
                syncSelfProfileAsync(account);
                final boolean wasMp4 = !isRealGif;
                AndroidUtilities.runOnUIThread(() -> {
                    Toast.makeText(ctx, wasMp4
                            ? (ru ? "Telegram хранит эту GIF как MP4 — кадр установлен как баннер" : "Saved GIF is MP4 — frame set as banner")
                            : (ru ? "GIF-баннер установлен!" : "GIF banner applied!"), Toast.LENGTH_SHORT).show();
                    if (onPicked != null) onPicked.run();
                });
            } catch (Throwable t) {
                AndroidUtilities.runOnUIThread(() -> Toast.makeText(ctx, ru ? "Ошибка выбора GIF" : "Failed to pick GIF", Toast.LENGTH_SHORT).show());
            }
        });
    }

    private static String patternLabel(String pat, boolean ru) {
        if ("grid".equals(pat)) return ru ? "Сетка" : "Grid";
        if ("dots".equals(pat)) return ru ? "Точки" : "Dots";
        if ("diagonal".equals(pat)) return ru ? "Диагональ" : "Diagonal";
        if ("waves".equals(pat)) return ru ? "Волны" : "Waves";
        if ("circles".equals(pat)) return ru ? "Круги" : "Circles";
        if ("gradient".equals(pat)) return ru ? "Градиент" : "Gradient";
        if ("donor_gold".equals(pat)) return ru ? "✦ Донатер: Жидкое золото" : "✦ Supporter: Liquid Gold";
        if ("donor_velvet".equals(pat)) return ru ? "✦ Донатер: Королевский бархат" : "✦ Supporter: Royal Velvet";
        if ("dev_aurora".equals(pat)) return ru ? "★ Dev: Северная призма" : "★ Dev: Aurora Prism";
        if ("dev_blueprint".equals(pat)) return ru ? "★ Dev: Кибер-сетка" : "★ Dev: Cyber Grid";
        if ("dev_prism".equals(pat)) return ru ? "★ Dev: Голограмма" : "★ Dev: Holo Prism";
        if ("dev_matrix".equals(pat)) return ru ? "★ Dev: Неон-пульс" : "★ Dev: Neon Pulse";
        return ru ? "Нет" : "None";
    }

    private static String badgeStyleLabel(String s, boolean ru) {
        if ("accent".equals(s)) return ru ? "Акцент темы" : "Theme accent";
        if ("mono".equals(s)) return ru ? "Монохром" : "Monochrome";
        if ("donor".equals(s)) return ru ? "✦ Саппортер (золото)" : "✦ Supporter (Gold)";
        if ("dev".equals(s)) return ru ? "★ Разработчик (золото)" : "★ Developer (Gold)";
        return ru ? "Вишнёвый" : "Cherry";
    }
}
