package org.pixelgram;

import android.app.Activity;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.core.graphics.ColorUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.pixelgram.ui.M3SchemeGenerator;
import org.pixelgram.ui.PixelGramUiHelper;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.AlertDialog;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.ref.WeakReference;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.net.ssl.HttpsURLConnection;

/**
 * Checks GitHub Releases for newer PixelGram Android APKs, prompts on launch
 * with Snooze (10 launches) / Ignore, exposes banner status in Settings,
 * and downloads + verifies SHA-256 + launches the system package installer.
 */
public final class PixelGramUpdater {

    private static final String PREFS_NAME = "pixelgram_updater";
    private static final String KEY_SNOOZE_REMAINING = "snooze_remaining";
    private static final String KEY_IGNORED_TAG = "ignored_tag";
    private static final String KEY_LAST_CHECK_MS = "last_check_ms";
    private static final String KEY_CACHED_TAG = "cached_tag";
    private static final String KEY_CACHED_APK_URL = "cached_apk_url";
    private static final String KEY_CACHED_APK_NAME = "cached_apk_name";
    private static final String KEY_CACHED_APK_SIZE = "cached_apk_size";
    private static final String KEY_CACHED_SUMS_URL = "cached_sums_url";

    private static final String LATEST_RELEASE_API = "https://api.github.com/repos/anglezz-awp/PixelGram/releases/latest";
    private static final long CHECK_INTERVAL_MS = 2L * 60L * 1000L; // 2 min cache on launch
    private static final long SETTINGS_CHECK_INTERVAL_MS = 30L * 1000L; // 30 sec in Settings
    private static final int MAX_REDIRECTS = 5;
    private static final long MAX_APK_BYTES = 250L * 1024L * 1024L;
    private static final String LOG_TAG = "PixelGramUpdater";
    private static final String NOTIFICATION_CHANNEL_ID = "pixelgram_updater";
    private static final int NOTIFICATION_ID = 743401;
    private static final long NOTIFICATION_UPDATE_MIN_MS = 450L;
    private static final String OVERLAY_TAG = "pixelgram_updater_overlay";

    private static final int STAGE_IDLE = 0;
    private static final int STAGE_PREPARING = 1;
    private static final int STAGE_DOWNLOADING = 2;
    private static final int STAGE_VERIFYING = 3;
    private static final int STAGE_READY = 4;
    private static final int STAGE_ERROR = 5;

    private static final java.util.concurrent.ExecutorService UPDATER_EXEC =
            java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "pixelgram-updater");
                t.setDaemon(true);
                return t;
            });
    private static final AtomicBoolean DOWNLOADING = new AtomicBoolean(false);
    private static final java.util.concurrent.atomic.AtomicLong DOWNLOAD_GEN = new java.util.concurrent.atomic.AtomicLong(0L);
    private static volatile boolean cancellingActive = false;
    private static final CopyOnWriteArraySet<Runnable> PROGRESS_LISTENERS = new CopyOnWriteArraySet<>();

    private static volatile boolean launchDialogShownThisProcess = false;
    private static volatile boolean checking = false;
    private static volatile ReleaseInfo availableUpdate = null;

    private static volatile int currentStage = STAGE_IDLE;
    private static volatile ReleaseInfo activeDownloadInfo = null;
    private static volatile int progressPercent = -1;
    private static volatile long progressDoneBytes = 0L;
    private static volatile long progressTotalBytes = -1L;
    private static volatile String progressSpeedText = "";
    private static volatile String progressErrorMsg = null;
    private static volatile File readyApkToInstall = null;
    private static volatile String readyApkVersion = null;
    private static volatile boolean overlayHiddenByUser = false;
    private static volatile boolean appInForeground = false;
    private static volatile Runnable currentCancelAction = null;
    private static final Object NOTIFICATION_LOCK = new Object();
    private static final Object STAGE_LOCK = new Object();
    private static volatile long lastNotificationMs = 0L;
    private static volatile int lastNotificationPct = -99;
    private static volatile int lastNotificationStage = -1;
    private static volatile boolean channelCreated = false;

    private static WeakReference<Activity> hostActivityRef = new WeakReference<>(null);
    private static WeakReference<OverlayRefs> overlayRef = new WeakReference<>(null);

    private static final class OverlayRefs {
        final WeakReference<Activity> activityRef;
        final FrameLayout root;
        final ImageView icon;
        final TextView title;
        final TextView subtitle;
        final ProgressBar progressBar;
        final TextView actionBtn;
        final TextView closeBtn;
        int lastPrimary = 0;
        int lastSurfaceHigh = 0;
        int lastSurfaceHighest = 0;
        int lastOutline = 0;
        int lastOnSurface = 0;
        int lastOnSurfaceVar = 0;
        int lastError = 0;
        int lastStageIcon = -1;

        OverlayRefs(Activity activity, FrameLayout root, ImageView icon, TextView title,
                    TextView subtitle, ProgressBar progressBar, TextView actionBtn, TextView closeBtn) {
            this.activityRef = new WeakReference<>(activity);
            this.root = root;
            this.icon = icon;
            this.title = title;
            this.subtitle = subtitle;
            this.progressBar = progressBar;
            this.actionBtn = actionBtn;
            this.closeBtn = closeBtn;
        }
    }

    private static final class FetchResult {
        final boolean ok;
        final ReleaseInfo info;
        FetchResult(boolean ok, ReleaseInfo info) {
            this.ok = ok;
            this.info = info;
        }
    }

    public static final class ReleaseInfo {
        public final String tagName;
        public final String version;
        public final String apkUrl;
        public final String apkName;
        public final long apkSize;
        public final String sumsUrl;

        public ReleaseInfo(String tagName, String version, String apkUrl, String apkName, long apkSize, String sumsUrl) {
            this.tagName = tagName;
            this.version = version;
            this.apkUrl = apkUrl;
            this.apkName = apkName;
            this.apkSize = apkSize;
            this.sumsUrl = sumsUrl;
        }
    }

    private PixelGramUpdater() {
    }

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static String getCurrentVersion() {
        String v = BuildVars.BUILD_VERSION_STRING;
        if (TextUtils.isEmpty(v)) {
            try {
                v = ApplicationLoader.applicationContext.getPackageManager()
                        .getPackageInfo(ApplicationLoader.applicationContext.getPackageName(), 0).versionName;
            } catch (Throwable ignored) {
            }
        }
        return normalizeVersion(v);
    }

    public static ReleaseInfo getAvailableUpdate() {
        if (availableUpdate == null && ApplicationLoader.applicationContext != null) {
            loadCached();
        }
        ReleaseInfo info = availableUpdate;
        if (info != null && !isNewerVersion(info.version, getCurrentVersion())) {
            availableUpdate = null;
            return null;
        }
        return info;
    }

    private static void notifyUpdateStateChanged() {
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.updateInterfaces, 0);
        for (int a = 0; a < org.telegram.messenger.UserConfig.MAX_ACCOUNT_COUNT; a++) {
            NotificationCenter.getInstance(a).postNotificationName(NotificationCenter.updateInterfaces, 0);
        }
    }

    public static void addProgressListener(Runnable listener) {
        if (listener != null) {
            PROGRESS_LISTENERS.add(listener);
        }
    }

    public static void removeProgressListener(Runnable listener) {
        if (listener != null) {
            PROGRESS_LISTENERS.remove(listener);
        }
    }

    private static void notifyProgressListenersOnUi() {
        for (Runnable r : PROGRESS_LISTENERS) {
            try {
                r.run();
            } catch (Throwable ignored) {
            }
        }
    }

    public static boolean isDownloading() {
        return DOWNLOADING.get();
    }

    public static boolean shouldShowBanner() {
        cleanupStaleReadyApk();
        int stage = currentStage;
        return getAvailableUpdate() != null
                || (stage == STAGE_PREPARING || stage == STAGE_DOWNLOADING || stage == STAGE_VERIFYING)
                || (stage == STAGE_READY && readyApkToInstall != null && readyApkToInstall.isFile());
    }

    private static void cleanupStaleReadyApk() {
        File ready = readyApkToInstall;
        String ver = readyApkVersion;
        if (ready == null) {
            return;
        }
        ReleaseInfo upd = getAvailableUpdate();
        boolean supersededByNewer = upd != null && ver != null && isNewerVersion(upd.version, ver);
        if (!ready.isFile() || supersededByNewer || (ver != null && !isNewerVersion(ver, getCurrentVersion()))) {
            try {
                if (ready.exists()) ready.delete();
            } catch (Throwable ignored) {
            }
            readyApkToInstall = null;
            readyApkVersion = null;
            synchronized (STAGE_LOCK) {
                if (currentStage == STAGE_READY) {
                    currentStage = STAGE_IDLE;
                    activeDownloadInfo = null;
                    cancelProgressNotification();
                    AndroidUtilities.runOnUIThread(() -> {
                        if (currentStage == STAGE_IDLE) {
                            removeCurrentOverlay();
                        }
                    });
                }
            }
        }
    }

    public static void onHostResume(Activity activity) {
        if (!isActivityAlive(activity)) {
            return;
        }
        appInForeground = true;
        hostActivityRef = new WeakReference<>(activity);
        cleanupStaleReadyApk();
        if (currentStage != STAGE_IDLE && !overlayHiddenByUser) {
            attachOrUpdateOverlayOnUi(activity);
        }
    }

    public static void onHostPause(Activity activity) {
        Activity cur = hostActivityRef.get();
        if (cur == null || cur == activity) {
            appInForeground = false;
        }
    }

    public static void onHostDestroy(Activity activity) {
        OverlayRefs refs = overlayRef.get();
        if (refs != null) {
            Activity ovAct = refs.activityRef.get();
            if (ovAct == null || ovAct == activity) {
                removeOverlayView(refs);
                overlayRef = new WeakReference<>(null);
            }
        }
        Activity cur = hostActivityRef.get();
        if (cur == activity) {
            appInForeground = false;
            hostActivityRef = new WeakReference<>(null);
        }
    }

    public static void handleBannerClick(Activity activity) {
        cleanupStaleReadyApk();
        if (!isActivityAlive(activity)) {
            activity = hostActivityRef.get();
        }
        if (!isActivityAlive(activity)) {
            return;
        }
        int stage = currentStage;
        if (stage == STAGE_PREPARING || stage == STAGE_DOWNLOADING || stage == STAGE_VERIFYING) {
            overlayHiddenByUser = false;
            attachOrUpdateOverlayOnUi(activity);
            return;
        }
        File ready = readyApkToInstall;
        if (stage == STAGE_READY && ready != null && isSafeApkFile(ready)) {
            launchApkInstaller(activity, ready);
            return;
        }
        ReleaseInfo upd = getAvailableUpdate();
        if (upd == null) {
            upd = activeDownloadInfo;
        }
        if (upd != null) {
            downloadAndInstall(activity, upd);
        }
    }

    public static void checkNowInteractive(Activity activity) {
        if (!isActivityAlive(activity)) {
            activity = hostActivityRef.get();
        }
        if (!isActivityAlive(activity)) {
            return;
        }
        final boolean ru = PixelGramUiHelper.isRu();
        if (currentStage == STAGE_PREPARING || currentStage == STAGE_DOWNLOADING || currentStage == STAGE_VERIFYING || currentStage == STAGE_READY) {
            handleBannerClick(activity);
            return;
        }
        final Activity act = activity;
        final WeakReference<Activity> actRef = new WeakReference<>(act);
        android.widget.Toast.makeText(act, org.pixelgram.ui.PixelGramI18n.tr("Проверка обновлений PixelGram...", "Checking PixelGram updates..."), android.widget.Toast.LENGTH_SHORT).show();
        UPDATER_EXEC.execute(() -> {
            ReleaseInfo found = null;
            boolean ok = false;
            try {
                FetchResult fr = fetchLatestRelease();
                ok = fr.ok;
                if (fr.ok) {
                    found = fr.info;
                    SharedPreferences.Editor ed = prefs().edit().putLong(KEY_LAST_CHECK_MS, System.currentTimeMillis());
                    if (found != null && isNewerVersion(found.version, getCurrentVersion())) {
                        availableUpdate = found;
                        ed.putString(KEY_CACHED_TAG, found.tagName)
                                .putString(KEY_CACHED_APK_URL, found.apkUrl)
                                .putString(KEY_CACHED_APK_NAME, found.apkName)
                                .putLong(KEY_CACHED_APK_SIZE, found.apkSize)
                                .putString(KEY_CACHED_SUMS_URL, found.sumsUrl != null ? found.sumsUrl : "");
                    } else {
                        availableUpdate = null;
                        ed.remove(KEY_CACHED_TAG).remove(KEY_CACHED_APK_URL);
                        found = null;
                    }
                    ed.apply();
                }
            } catch (Throwable ignored) {
            }
            final ReleaseInfo finalFound = found;
            final boolean finalOk = ok;
            AndroidUtilities.runOnUIThread(() -> {
                Activity host = actRef.get();
                if (!isActivityAlive(host)) {
                    return;
                }
                if (finalFound != null) {
                    downloadAndInstall(host, finalFound);
                } else if (finalOk) {
                    android.widget.Toast.makeText(host,
                            ru ? ("Установлена последняя версия PixelGram " + getCurrentVersion())
                                    : ("PixelGram " + getCurrentVersion() + " is up to date"),
                            android.widget.Toast.LENGTH_SHORT).show();
                } else {
                    android.widget.Toast.makeText(host,
                            org.pixelgram.ui.PixelGramI18n.tr("Не удалось проверить обновления", "Failed to check for updates"),
                            android.widget.Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    public static void checkInBackground(Runnable onDone) {
        if (ApplicationLoader.applicationContext == null) {
            return;
        }
        loadCached();
        long lastCheck = prefs().getLong(KEY_LAST_CHECK_MS, 0L);
        long delta = System.currentTimeMillis() - lastCheck;
        if ((delta >= 0 && delta < SETTINGS_CHECK_INTERVAL_MS) || checking || !ApplicationLoader.isNetworkOnline()) {
            if (onDone != null) {
                AndroidUtilities.runOnUIThread(onDone);
            }
            return;
        }
        checking = true;
        UPDATER_EXEC.execute(() -> {
            try {
                FetchResult fr = fetchLatestRelease();
                if (fr.ok) {
                    ReleaseInfo found = fr.info;
                    SharedPreferences.Editor ed = prefs().edit().putLong(KEY_LAST_CHECK_MS, System.currentTimeMillis());
                    if (found != null && isNewerVersion(found.version, getCurrentVersion())) {
                        String prevTag = prefs().getString(KEY_CACHED_TAG, "");
                        if (!TextUtils.equals(prevTag, found.tagName)) {
                            ed.putInt(KEY_SNOOZE_REMAINING, 0);
                        }
                        availableUpdate = found;
                        ed.putString(KEY_CACHED_TAG, found.tagName)
                                .putString(KEY_CACHED_APK_URL, found.apkUrl)
                                .putString(KEY_CACHED_APK_NAME, found.apkName)
                                .putLong(KEY_CACHED_APK_SIZE, found.apkSize)
                                .putString(KEY_CACHED_SUMS_URL, found.sumsUrl != null ? found.sumsUrl : "");
                        android.util.Log.i(LOG_TAG, "Update available: " + found.tagName + " (current: " + getCurrentVersion() + ")");
                    } else {
                        availableUpdate = null;
                        ed.remove(KEY_CACHED_TAG)
                                .remove(KEY_CACHED_APK_URL)
                                .remove(KEY_CACHED_APK_NAME)
                                .remove(KEY_CACHED_APK_SIZE)
                                .remove(KEY_CACHED_SUMS_URL);
                    }
                    ed.apply();
                }
            } catch (Throwable e) {
                android.util.Log.w(LOG_TAG, "Background check failed: " + e.getMessage());
                FileLog.e("PixelGramUpdater background check failed", e);
            } finally {
                checking = false;
            }
            AndroidUtilities.runOnUIThread(() -> {
                notifyProgressListenersOnUi();
                notifyUpdateStateChanged();
                if (onDone != null) {
                    onDone.run();
                }
            });
        });
    }

    public static View createUpdateBannerView(Context context, Activity activity) {
        TextView tv = new TextView(context);
        tv.setTextSize(14);
        tv.setTypeface(AndroidUtilities.bold());
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(AndroidUtilities.dp(18), AndroidUtilities.dp(10), AndroidUtilities.dp(18), AndroidUtilities.dp(10));
        tv.setVisibility(View.GONE);
        tv.setOnClickListener(v -> {
            Activity target = isActivityAlive(activity) ? activity : AndroidUtilities.findActivity(v.getContext());
            handleBannerClick(target);
        });
        final Runnable progressListener = () -> bindUpdateBannerView(tv, activity);
        tv.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                addProgressListener(progressListener);
                bindUpdateBannerView(tv, activity);
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                removeProgressListener(progressListener);
            }
        });
        bindUpdateBannerView(tv, activity);
        return tv;
    }

    public static void bindUpdateBannerView(View bannerView, Activity activity) {
        if (!(bannerView instanceof TextView)) {
            return;
        }
        cleanupStaleReadyApk();
        TextView tv = (TextView) bannerView;
        ReleaseInfo upd = getAvailableUpdate();
        ReleaseInfo active = activeDownloadInfo;
        int stage = currentStage;
        boolean ru = PixelGramUiHelper.isRu();

        boolean showReady = (stage == STAGE_READY && readyApkToInstall != null && readyApkToInstall.isFile());
        boolean showProgress = (stage == STAGE_PREPARING || stage == STAGE_DOWNLOADING || stage == STAGE_VERIFYING);
        if (!showReady && !showProgress && upd == null) {
            tv.setVisibility(View.GONE);
            return;
        }

        M3SchemeGenerator.Roles roles = PixelGramUiHelper.getRoles();
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(showReady ? roles.primary : roles.primaryContainer);
        bg.setCornerRadius(AndroidUtilities.dp(16));
        tv.setBackground(bg);
        tv.setTextColor(showReady ? roles.onPrimary : roles.onPrimaryContainer);

        String ver = active != null ? active.version : (readyApkVersion != null ? readyApkVersion : (upd != null ? upd.version : ""));
        if (showReady) {
            tv.setText(ru
                    ? ("Обновление " + ver + " готово · Установить")
                    : ("Update " + ver + " ready · Install"));
        } else if (stage == STAGE_VERIFYING) {
            tv.setText(ru
                    ? ("Проверка " + ver + "...")
                    : ("Verifying " + ver + "..."));
        } else if (stage == STAGE_PREPARING) {
            tv.setText(ru
                    ? ("Подготовка загрузки " + ver + "...")
                    : ("Preparing download " + ver + "..."));
        } else if (showProgress) {
            String details = formatProgressSummary(ru);
            tv.setText(ru
                    ? ("Загрузка " + ver + ": " + details)
                    : ("Downloading " + ver + ": " + details));
        } else {
            tv.setText(ru
                    ? ("Доступно обновление " + upd.version + " · Скачать")
                    : ("Update available " + upd.version + " · Download"));
        }
        tv.setVisibility(View.VISIBLE);
    }

    private static void loadCached() {
        try {
            SharedPreferences p = prefs();
            String tag = p.getString(KEY_CACHED_TAG, "");
            String url = p.getString(KEY_CACHED_APK_URL, "");
            String name = p.getString(KEY_CACHED_APK_NAME, "");
            long size = p.getLong(KEY_CACHED_APK_SIZE, 0L);
            String sums = p.getString(KEY_CACHED_SUMS_URL, "");
            if (!TextUtils.isEmpty(tag) && isAllowedGitHubUrl(url)) {
                String ver = normalizeVersion(tag);
                if (isNewerVersion(ver, getCurrentVersion())) {
                    availableUpdate = new ReleaseInfo(tag, ver, url, name, size, sums);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    public static void checkOnLaunch(Activity activity) {
        if (activity == null || activity.isFinishing() || launchDialogShownThisProcess) {
            return;
        }
        if (ApplicationLoader.applicationContext == null) {
            return;
        }
        loadCached();

        long lastCheck = prefs().getLong(KEY_LAST_CHECK_MS, 0L);
        long delta = System.currentTimeMillis() - lastCheck;
        if (delta >= 0 && delta < CHECK_INTERVAL_MS && availableUpdate != null) {
            handleLaunchPrompt(activity, availableUpdate);
            return;
        }

        if (checking) {
            return;
        }
        if (!ApplicationLoader.isNetworkOnline()) {
            ReleaseInfo cached = getAvailableUpdate();
            if (cached != null) {
                handleLaunchPrompt(activity, cached);
            }
            return;
        }

        final WeakReference<Activity> launchActRef = new WeakReference<>(activity);
        checking = true;
        UPDATER_EXEC.execute(() -> {
            ReleaseInfo found = null;
            try {
                FetchResult fr = fetchLatestRelease();
                if (fr.ok) {
                    found = fr.info;
                    SharedPreferences.Editor ed = prefs().edit().putLong(KEY_LAST_CHECK_MS, System.currentTimeMillis());
                    if (found != null && isNewerVersion(found.version, getCurrentVersion())) {
                        String prevTag = prefs().getString(KEY_CACHED_TAG, "");
                        if (!TextUtils.equals(prevTag, found.tagName)) {
                            ed.putInt(KEY_SNOOZE_REMAINING, 0);
                        }
                        availableUpdate = found;
                        ed.putString(KEY_CACHED_TAG, found.tagName)
                                .putString(KEY_CACHED_APK_URL, found.apkUrl)
                                .putString(KEY_CACHED_APK_NAME, found.apkName)
                                .putLong(KEY_CACHED_APK_SIZE, found.apkSize)
                                .putString(KEY_CACHED_SUMS_URL, found.sumsUrl != null ? found.sumsUrl : "");
                        android.util.Log.i(LOG_TAG, "Launch check found update: " + found.tagName + " (current: " + getCurrentVersion() + ")");
                    } else {
                        availableUpdate = null;
                        ed.remove(KEY_CACHED_TAG)
                                .remove(KEY_CACHED_APK_URL)
                                .remove(KEY_CACHED_APK_NAME)
                                .remove(KEY_CACHED_APK_SIZE)
                                .remove(KEY_CACHED_SUMS_URL);
                        android.util.Log.i(LOG_TAG, "Up to date: " + getCurrentVersion() + " (remote: " + (found != null ? found.tagName : "null") + ")");
                        found = null;
                    }
                    ed.apply();
                }
            } catch (Throwable e) {
                android.util.Log.w(LOG_TAG, "Launch check failed: " + e.getMessage());
                FileLog.e("PixelGramUpdater check failed", e);
            } finally {
                checking = false;
            }
            final ReleaseInfo result = found != null ? found : getAvailableUpdate();
            AndroidUtilities.runOnUIThread(() -> {
                notifyProgressListenersOnUi();
                notifyUpdateStateChanged();
                Activity act = launchActRef.get();
                if (result != null && isActivityAlive(act)) {
                    handleLaunchPrompt(act, result);
                }
            }, 1200L);
        });
    }

    private static boolean isActivityAlive(Activity activity) {
        return activity != null && !activity.isFinishing() && !activity.isDestroyed();
    }

    private static void handleLaunchPrompt(Activity activity, ReleaseInfo info) {
        if (launchDialogShownThisProcess || !isActivityAlive(activity) || info == null) {
            return;
        }
        SharedPreferences p = prefs();
        String ignoredTag = p.getString(KEY_IGNORED_TAG, "");
        if (TextUtils.equals(ignoredTag, info.tagName)) {
            launchDialogShownThisProcess = true;
            return;
        }
        int snooze = p.getInt(KEY_SNOOZE_REMAINING, 0);
        if (snooze > 0) {
            p.edit().putInt(KEY_SNOOZE_REMAINING, snooze - 1).apply();
            launchDialogShownThisProcess = true;
            return;
        }
        final WeakReference<Activity> promptActRef = new WeakReference<>(activity);
        AndroidUtilities.runOnUIThread(() -> maybeShowLaunchDialog(promptActRef.get(), info), 600L);
    }

    private static void maybeShowLaunchDialog(Activity activity, ReleaseInfo info) {
        if (launchDialogShownThisProcess || !isActivityAlive(activity) || info == null) {
            return;
        }
        String ignoredTag = prefs().getString(KEY_IGNORED_TAG, "");
        if (TextUtils.equals(ignoredTag, info.tagName)) {
            return;
        }
        boolean ru = PixelGramUiHelper.isRu();
        String sizeStr = info.apkSize > 0
                ? String.format(Locale.US, " (%.1f МБ)", info.apkSize / (1024f * 1024f))
                : "";
        if (!ru && info.apkSize > 0) {
            sizeStr = String.format(Locale.US, " (%.1f MB)", info.apkSize / (1024f * 1024f));
        }
        String message = ru
                ? ("Доступна новая версия PixelGram " + info.version + sizeStr
                    + ".\nТекущая версия: " + getCurrentVersion() + ".")
                : ("A new version of PixelGram " + info.version + sizeStr
                    + " is available.\nCurrent version: " + getCurrentVersion() + ".");
        try {
            new AlertDialog.Builder(activity)
                    .setTitle(org.pixelgram.ui.PixelGramI18n.tr("Вышло обновление", "Update available"))
                    .setMessage(message)
                    .setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Скачать", "Download"), (d, w) -> downloadAndInstall(activity, info))
                    .setNeutralButton(org.pixelgram.ui.PixelGramI18n.tr("Не сейчас", "Not now"), (d, w) ->
                            prefs().edit().putInt(KEY_SNOOZE_REMAINING, 10).apply())
                    .setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Больше не показывать", "Don't show again"), (d, w) ->
                            prefs().edit().putString(KEY_IGNORED_TAG, info.tagName).apply())
                    .show();
            launchDialogShownThisProcess = true;
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    public static void downloadAndInstall(Activity activity, ReleaseInfo info) {
        if (info == null || !isAllowedGitHubUrl(info.apkUrl)) {
            return;
        }
        cleanupStaleReadyApk();
        if (isActivityAlive(activity)) {
            hostActivityRef = new WeakReference<>(activity);
        } else {
            activity = hostActivityRef.get();
        }
        if (DOWNLOADING.get()) {
            if (cancellingActive) {
                if (isActivityAlive(activity)) {
                    boolean ruMsg = PixelGramUiHelper.isRu();
                    android.widget.Toast.makeText(activity,
                            ruMsg ? "Отменяется предыдущая загрузка, попробуйте через секунду" : "Cancelling previous download, try again in a moment",
                            android.widget.Toast.LENGTH_SHORT).show();
                }
                return;
            }
            overlayHiddenByUser = false;
            if (isActivityAlive(activity)) {
                attachOrUpdateOverlayOnUi(activity);
            }
            return;
        }
        File ready = readyApkToInstall;
        if (ready != null && TextUtils.equals(readyApkVersion, info.version) && isSafeApkFile(ready)) {
            overlayHiddenByUser = false;
            if (isActivityAlive(activity)) {
                attachOrUpdateOverlayOnUi(activity);
                launchApkInstaller(activity, ready);
            }
            return;
        }
        if (!DOWNLOADING.compareAndSet(false, true)) {
            return;
        }
        boolean ru = PixelGramUiHelper.isRu();
        Context appCtx = ApplicationLoader.applicationContext;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && appCtx != null
                && !appCtx.getPackageManager().canRequestPackageInstalls()) {
            DOWNLOADING.set(false);
            if (isActivityAlive(activity)) {
                final Activity targetAct = activity;
                try {
                    new AlertDialog.Builder(targetAct)
                            .setTitle(org.pixelgram.ui.PixelGramI18n.tr("Разрешение на установку", "Install permission"))
                            .setMessage(org.pixelgram.ui.PixelGramI18n.tr("Разрешите PixelGram установку неизвестных приложений, затем нажмите «Скачать» ещё раз.", "Allow PixelGram to install unknown apps, then tap Download again."))
                            .setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Открыть настройки", "Open settings"), (d, w) -> {
                                try {
                                    Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                            Uri.parse("package:" + targetAct.getPackageName()));
                                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                    targetAct.startActivity(i);
                                } catch (Throwable e) {
                                    FileLog.e(e);
                                }
                            })
                            .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                            .show();
                } catch (Throwable e) {
                    FileLog.e(e);
                }
            }
            return;
        }

        final long myGen = DOWNLOAD_GEN.incrementAndGet();
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        final java.util.concurrent.CopyOnWriteArrayList<HttpsURLConnection> activeConns =
                new java.util.concurrent.CopyOnWriteArrayList<>();
        final Runnable cancelAction = () -> {
            synchronized (STAGE_LOCK) {
                if (!cancelled.compareAndSet(false, true)) {
                    return;
                }
                cancellingActive = true;
                currentStage = STAGE_IDLE;
                progressPercent = -1;
                progressDoneBytes = 0L;
                progressTotalBytes = -1L;
                progressSpeedText = "";
                progressErrorMsg = null;
                overlayHiddenByUser = false;
            }
            final java.util.List<HttpsURLConnection> toClose = new java.util.ArrayList<>(activeConns);
            activeConns.clear();
            if (!toClose.isEmpty()) {
                Thread disconnector = new Thread(() -> {
                    for (HttpsURLConnection c : toClose) {
                        try { c.disconnect(); } catch (Throwable ignored) {}
                    }
                }, "pixelgram-updater-cancel");
                disconnector.setDaemon(true);
                disconnector.start();
            }
            cancelProgressNotification();
            AndroidUtilities.runOnUIThread(() -> {
                if (currentStage == STAGE_IDLE) {
                    removeCurrentOverlay();
                }
                notifyProgressListenersOnUi();
                notifyUpdateStateChanged();
            });
        };

        synchronized (STAGE_LOCK) {
            cancellingActive = false;
            currentCancelAction = cancelAction;
            activeDownloadInfo = info;
            readyApkToInstall = null;
            readyApkVersion = null;
            overlayHiddenByUser = false;
            progressErrorMsg = null;
            progressPercent = -1;
            progressDoneBytes = 0L;
            progressTotalBytes = info.apkSize > 0L ? info.apkSize : -1L;
            progressSpeedText = "";
            currentStage = STAGE_PREPARING;
            lastNotificationMs = 0L;
            lastNotificationPct = -99;
            lastNotificationStage = -1;
        }

        final Activity initialActivity = activity;
        AndroidUtilities.runOnUIThread(() -> {
            if (isActivityAlive(initialActivity)) {
                attachOrUpdateOverlayOnUi(initialActivity);
            }
            notifyProgressListenersOnUi();
            notifyUpdateStateChanged();
        });
        updateProgressNotification(true);

        UPDATER_EXEC.execute(() -> {
            File tmpFile = null;
            File apkFile = null;
            String errorMsg = null;
            try {
                File dir = new File(ApplicationLoader.applicationContext.getCacheDir(), "apk_install");
                if (!dir.exists() && !dir.mkdirs()) {
                    throw new IllegalStateException("Cannot create cache dir");
                }
                String safeVer = info.version.replaceAll("[^0-9A-Za-z._-]", "_");
                apkFile = new File(dir, "pixelgram_update_" + safeVer + ".apk");
                tmpFile = new File(dir, "pixelgram_update_" + safeVer + ".apk.tmp");
                if (!apkFile.getCanonicalPath().startsWith(dir.getCanonicalPath() + File.separator)
                        || !tmpFile.getCanonicalPath().startsWith(dir.getCanonicalPath() + File.separator)) {
                    throw new SecurityException("Invalid output path");
                }

                String expectedSha = null;
                if (!TextUtils.isEmpty(info.sumsUrl) && isAllowedGitHubUrl(info.sumsUrl)) {
                    expectedSha = fetchExpectedSha256(info.sumsUrl, info.apkName, cancelled, activeConns);
                    if (cancelled.get()) {
                        if (tmpFile.exists()) tmpFile.delete();
                        return;
                    }
                    if (TextUtils.isEmpty(expectedSha)) {
                        throw new SecurityException("SHA-256 checksum missing or unreachable");
                    }
                }

                // Probe whether server supports HTTP Range + resolve CDN URL once
                long totalSize = -1L;
                String resolvedUrl = info.apkUrl;
                boolean supportsRange = false;
                try {
                    HttpsURLConnection probe = openAllowedHttps(info.apkUrl, null, "bytes=0-0", cancelled, activeConns);
                    try {
                        int pCode = probe.getResponseCode();
                        String finalU = probe.getURL() != null ? probe.getURL().toString() : null;
                        if (isAllowedGitHubUrl(finalU)) {
                            resolvedUrl = finalU;
                        }
                        if (pCode == HttpsURLConnection.HTTP_PARTIAL) {
                            String cr = probe.getHeaderField("Content-Range");
                            long parsedTotal = parseContentRangeTotal(cr);
                            if (parsedTotal > 0L) {
                                if (parsedTotal > MAX_APK_BYTES) {
                                    throw new SecurityException("APK too large");
                                }
                                totalSize = parsedTotal;
                                supportsRange = true;
                            }
                        } else if (pCode == HttpsURLConnection.HTTP_OK) {
                            long cl = probe.getContentLengthLong();
                            if (cl > MAX_APK_BYTES) {
                                throw new SecurityException("APK too large");
                            }
                            if (cl > 0L) totalSize = cl;
                        }
                    } finally {
                        activeConns.remove(probe);
                        probe.disconnect();
                    }
                } catch (SecurityException se) {
                    throw se;
                } catch (Throwable probeErr) {
                    android.util.Log.w(LOG_TAG, "Range probe failed, falling back to single stream: " + probeErr.getMessage());
                }

                if (cancelled.get()) {
                    if (tmpFile.exists()) tmpFile.delete();
                    return;
                }

                final java.util.concurrent.atomic.AtomicLong readTotal = new java.util.concurrent.atomic.AtomicLong(0L);
                final long startMs = android.os.SystemClock.elapsedRealtime();
                final long[] lastUiMs = {0L};
                final long[] lastSpeedMs = {startMs};
                final long[] lastSpeedBytes = {0L};
                final float[] smoothedBps = {0f};
                final long uiTotal = totalSize > 0L ? totalSize : (info.apkSize > 0L ? info.apkSize : -1L);
                final boolean hasKnownTotal = uiTotal > 0L;

                synchronized (STAGE_LOCK) {
                    if (cancelled.get()) {
                        if (tmpFile.exists()) tmpFile.delete();
                        return;
                    }
                    progressTotalBytes = uiTotal;
                    progressPercent = hasKnownTotal ? 0 : -1;
                    progressDoneBytes = 0L;
                    progressSpeedText = "";
                    currentStage = STAGE_DOWNLOADING;
                }
                AndroidUtilities.runOnUIThread(() -> {
                    if (cancelled.get()) return;
                    updateOverlayOnUi();
                    notifyProgressListenersOnUi();
                });
                updateProgressNotification(true);

                final Object uiLock = new Object();
                Runnable updateUi = () -> {
                    if (cancelled.get()) return;
                    final long done;
                    final int pct;
                    final String speedStr;
                    synchronized (uiLock) {
                        long now = android.os.SystemClock.elapsedRealtime();
                        if (now - lastUiMs[0] < 180L) return;
                        lastUiMs[0] = now;
                        done = readTotal.get();
                        long dtMs = Math.max(1L, now - lastSpeedMs[0]);
                        if (dtMs >= 400L) {
                            float instBps = ((done - lastSpeedBytes[0]) * 1000f) / dtMs;
                            smoothedBps[0] = smoothedBps[0] <= 0f ? instBps : (smoothedBps[0] * 0.6f + instBps * 0.4f);
                            lastSpeedMs[0] = now;
                            lastSpeedBytes[0] = done;
                        }
                        speedStr = formatSpeed(smoothedBps[0], ru);
                        pct = hasKnownTotal ? (int) Math.min(100, (done * 100L) / uiTotal) : -1;
                    }
                    progressDoneBytes = done;
                    progressPercent = pct;
                    progressSpeedText = speedStr;
                    AndroidUtilities.runOnUIThread(() -> {
                        if (cancelled.get()) return;
                        updateOverlayOnUi();
                        notifyProgressListenersOnUi();
                    });
                    updateProgressNotification(false);
                };

                boolean downloaded = false;
                if (supportsRange && totalSize >= 2L * 1024L * 1024L) {
                    downloaded = downloadParallelRanges(
                            resolvedUrl, info.apkUrl, tmpFile, totalSize,
                            cancelled, activeConns, readTotal, updateUi);
                }
                if (!downloaded && !cancelled.get()) {
                    synchronized (STAGE_LOCK) {
                        if (cancelled.get()) {
                            if (tmpFile.exists()) tmpFile.delete();
                            return;
                        }
                        readTotal.set(0L);
                        progressDoneBytes = 0L;
                        progressPercent = hasKnownTotal ? 0 : -1;
                        progressSpeedText = "";
                    }
                    lastSpeedMs[0] = android.os.SystemClock.elapsedRealtime();
                    lastSpeedBytes[0] = 0L;
                    smoothedBps[0] = 0f;
                    AndroidUtilities.runOnUIThread(() -> {
                        if (cancelled.get()) return;
                        updateOverlayOnUi();
                        notifyProgressListenersOnUi();
                    });
                    downloadSingleStream(
                            info.apkUrl, tmpFile, uiTotal,
                            cancelled, activeConns, readTotal, updateUi);
                }

                if (cancelled.get()) {
                    if (tmpFile.exists()) tmpFile.delete();
                    return;
                }

                synchronized (STAGE_LOCK) {
                    if (cancelled.get()) {
                        if (tmpFile.exists()) tmpFile.delete();
                        return;
                    }
                    progressDoneBytes = readTotal.get();
                    progressPercent = 100;
                    progressSpeedText = "";
                    currentStage = STAGE_VERIFYING;
                }
                AndroidUtilities.runOnUIThread(() -> {
                    if (cancelled.get()) return;
                    updateOverlayOnUi();
                    notifyProgressListenersOnUi();
                });
                updateProgressNotification(true);

                if (!TextUtils.isEmpty(expectedSha)) {
                    String actualSha = computeFileSha256(tmpFile, cancelled);
                    if (cancelled.get()) {
                        if (tmpFile.exists()) tmpFile.delete();
                        return;
                    }
                    if (!expectedSha.equalsIgnoreCase(actualSha)) {
                        tmpFile.delete();
                        throw new SecurityException("SHA-256 mismatch");
                    }
                }
                if (apkFile.exists()) apkFile.delete();
                if (!tmpFile.renameTo(apkFile)) {
                    throw new IllegalStateException("Cannot finalize APK file");
                }
            } catch (Throwable e) {
                if (tmpFile != null && tmpFile.exists()) tmpFile.delete();
                if (apkFile != null && apkFile.exists() && errorMsg == null) apkFile.delete();
                errorMsg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                FileLog.e("PixelGramUpdater download failed", e);
            } finally {
                synchronized (STAGE_LOCK) {
                    if (myGen == DOWNLOAD_GEN.get()) {
                        if (currentCancelAction == cancelAction) {
                            currentCancelAction = null;
                        }
                        cancellingActive = false;
                    }
                    DOWNLOADING.set(false);
                }
            }

            if (cancelled.get()) {
                if (apkFile != null && apkFile.exists()) apkFile.delete();
                synchronized (STAGE_LOCK) {
                    if (myGen == DOWNLOAD_GEN.get() && (currentCancelAction == null || currentCancelAction == cancelAction)) {
                        currentStage = STAGE_IDLE;
                    }
                }
                cancelProgressNotification();
                AndroidUtilities.runOnUIThread(() -> {
                    if (currentStage == STAGE_IDLE) {
                        removeCurrentOverlay();
                    }
                    notifyProgressListenersOnUi();
                    notifyUpdateStateChanged();
                });
                return;
            }

            final File readyApk = apkFile;
            final String finalError = errorMsg;
            if (finalError != null || readyApk == null || !readyApk.isFile()) {
                progressErrorMsg = finalError != null ? finalError : (org.pixelgram.ui.PixelGramI18n.tr("Не удалось скачать APK.", "Failed to download APK."));
                currentStage = STAGE_ERROR;
                overlayHiddenByUser = false;
                updateProgressNotification(true);
                AndroidUtilities.runOnUIThread(() -> {
                    Activity host = hostActivityRef.get();
                    if (isActivityAlive(host)) {
                        attachOrUpdateOverlayOnUi(host);
                    }
                    notifyProgressListenersOnUi();
                    notifyUpdateStateChanged();
                });
                return;
            }

            readyApkToInstall = readyApk;
            readyApkVersion = info.version;
            progressErrorMsg = null;
            progressPercent = 100;
            currentStage = STAGE_READY;
            overlayHiddenByUser = false;
            updateProgressNotification(true);
            AndroidUtilities.runOnUIThread(() -> {
                Activity host = hostActivityRef.get();
                if (isActivityAlive(host)) {
                    attachOrUpdateOverlayOnUi(host);
                }
                notifyProgressListenersOnUi();
                notifyUpdateStateChanged();
                if (appInForeground && isActivityAlive(host)) {
                    launchApkInstaller(host, readyApk);
                }
            });
        });
    }

    private static boolean isSafeApkFile(File file) {
        if (file == null || !file.isFile() || ApplicationLoader.applicationContext == null) {
            return false;
        }
        try {
            File dir = new File(ApplicationLoader.applicationContext.getCacheDir(), "apk_install");
            return file.getCanonicalPath().startsWith(dir.getCanonicalPath() + File.separator);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String formatProgressSummary(boolean ru) {
        long done = progressDoneBytes;
        long total = progressTotalBytes;
        int pct = progressPercent;
        String speed = progressSpeedText != null ? progressSpeedText : "";
        float mbDone = done / (1024f * 1024f);
        if (total > 0L && pct >= 0) {
            float mbTotal = total / (1024f * 1024f);
            return String.format(Locale.US,
                    org.pixelgram.ui.PixelGramI18n.tr("%.1f / %.1f МБ (%d%%)%s", "%.1f / %.1f MB (%d%%)%s"),
                    mbDone, mbTotal, pct, speed);
        }
        return String.format(Locale.US,
                org.pixelgram.ui.PixelGramI18n.tr("%.1f МБ%s", "%.1f MB%s"), mbDone, speed);
    }

    private static void attachOrUpdateOverlayOnUi(Activity activity) {
        if (!isActivityAlive(activity) || currentStage == STAGE_IDLE || overlayHiddenByUser) {
            return;
        }
        OverlayRefs refs = overlayRef.get();
        if (refs != null) {
            Activity existingAct = refs.activityRef.get();
            if (existingAct != activity || refs.root.getParent() == null) {
                removeOverlayView(refs);
                refs = null;
                overlayRef = new WeakReference<>(null);
            }
        }
        if (refs == null) {
            View contentView = activity.findViewById(android.R.id.content);
            if (!(contentView instanceof FrameLayout)) {
                return;
            }
            FrameLayout content = (FrameLayout) contentView;
            View stray = content.findViewWithTag(OVERLAY_TAG);
            if (stray != null) {
                content.removeView(stray);
            }
            refs = buildOverlayCard(activity);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP);
            int topInset = Math.max(AndroidUtilities.statusBarHeight, AndroidUtilities.dp(24));
            lp.topMargin = topInset + AndroidUtilities.dp(62);
            lp.leftMargin = AndroidUtilities.dp(12);
            lp.rightMargin = AndroidUtilities.dp(12);
            content.addView(refs.root, lp);
            androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(refs.root, (v, insets) -> {
                androidx.core.graphics.Insets bars = insets.getInsets(
                        androidx.core.view.WindowInsetsCompat.Type.systemBars()
                                | androidx.core.view.WindowInsetsCompat.Type.displayCutout());
                ViewGroup.LayoutParams rawLp = v.getLayoutParams();
                if (rawLp instanceof FrameLayout.LayoutParams) {
                    FrameLayout.LayoutParams flp = (FrameLayout.LayoutParams) rawLp;
                    int newTop = bars.top + AndroidUtilities.dp(62);
                    int newLeft = bars.left + AndroidUtilities.dp(12);
                    int newRight = bars.right + AndroidUtilities.dp(12);
                    if (flp.topMargin != newTop || flp.leftMargin != newLeft || flp.rightMargin != newRight) {
                        flp.topMargin = newTop;
                        flp.leftMargin = newLeft;
                        flp.rightMargin = newRight;
                        v.setLayoutParams(flp);
                    }
                }
                return insets;
            });
            androidx.core.view.ViewCompat.requestApplyInsets(refs.root);
            refs.root.setAlpha(0f);
            refs.root.setTranslationY(-AndroidUtilities.dp(14));
            refs.root.animate().alpha(1f).translationY(0f).setDuration(200).start();
            overlayRef = new WeakReference<>(refs);
        }
        bindOverlayState(refs);
    }

    private static void updateOverlayOnUi() {
        if (currentStage == STAGE_IDLE || overlayHiddenByUser) {
            removeCurrentOverlay();
            return;
        }
        OverlayRefs refs = overlayRef.get();
        if (refs == null || refs.root.getParent() == null) {
            Activity host = hostActivityRef.get();
            if (isActivityAlive(host)) {
                attachOrUpdateOverlayOnUi(host);
            }
            return;
        }
        bindOverlayState(refs);
    }

    private static void removeCurrentOverlay() {
        OverlayRefs refs = overlayRef.get();
        if (refs != null) {
            removeOverlayView(refs);
            overlayRef = new WeakReference<>(null);
        }
    }

    private static void removeOverlayView(OverlayRefs refs) {
        if (refs == null || refs.root == null) return;
        try {
            refs.root.animate().cancel();
            if (refs.root.getParent() instanceof ViewGroup) {
                ((ViewGroup) refs.root.getParent()).removeView(refs.root);
            }
        } catch (Throwable ignored) {
        }
    }

    private static OverlayRefs buildOverlayCard(Activity activity) {
        M3SchemeGenerator.Roles roles = PixelGramUiHelper.getRoles();
        boolean ru = PixelGramUiHelper.isRu();

        FrameLayout card = new FrameLayout(activity);
        card.setTag(OVERLAY_TAG);
        card.setClickable(true);
        card.setFocusable(false);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(roles.surfaceContainerHigh);
        bg.setCornerRadius(AndroidUtilities.dp(18));
        bg.setStroke(Math.max(1, AndroidUtilities.dp(1)), ColorUtils.setAlphaComponent(roles.outlineVariant, 130));
        card.setBackground(bg);
        card.setElevation(AndroidUtilities.dp(8));

        LinearLayout inner = new LinearLayout(activity);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(11), AndroidUtilities.dp(10), AndroidUtilities.dp(11));
        card.addView(inner, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Top row: download icon + title + hide (×) button
        LinearLayout topRow = new LinearLayout(activity);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        ImageView icon = new ImageView(activity);
        icon.setImageResource(R.drawable.msg_download);
        icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        icon.setColorFilter(new PorterDuffColorFilter(roles.primary, PorterDuff.Mode.SRC_IN));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(AndroidUtilities.dp(20), AndroidUtilities.dp(20));
        iconLp.rightMargin = AndroidUtilities.dp(8);
        topRow.addView(icon, iconLp);

        TextView title = new TextView(activity);
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
        title.setTypeface(AndroidUtilities.bold());
        title.setTextColor(roles.onSurface);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        topRow.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView closeBtn = new TextView(activity);
        closeBtn.setText("×");
        closeBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 19);
        closeBtn.setGravity(Gravity.CENTER);
        closeBtn.setTextColor(roles.onSurfaceVariant);
        closeBtn.setContentDescription(org.pixelgram.ui.PixelGramI18n.tr("Скрыть", "Hide"));
        GradientDrawable closeBg = new GradientDrawable();
        closeBg.setShape(GradientDrawable.OVAL);
        closeBg.setColor(ColorUtils.setAlphaComponent(roles.onSurface, 18));
        closeBtn.setBackground(closeBg);
        closeBtn.setOnClickListener(v -> {
            if (currentStage == STAGE_ERROR) {
                currentStage = STAGE_IDLE;
                progressErrorMsg = null;
                cancelProgressNotification();
                overlayHiddenByUser = false;
            } else {
                overlayHiddenByUser = true;
            }
            removeCurrentOverlay();
            notifyProgressListenersOnUi();
        });
        topRow.addView(closeBtn, new LinearLayout.LayoutParams(AndroidUtilities.dp(28), AndroidUtilities.dp(28)));
        inner.addView(topRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Horizontal progress bar with rounded Material You track
        ProgressBar progressBar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        GradientDrawable track = new GradientDrawable();
        track.setColor(roles.surfaceContainerHighest);
        track.setCornerRadius(AndroidUtilities.dp(3));
        GradientDrawable fill = new GradientDrawable();
        fill.setColor(roles.primary);
        fill.setCornerRadius(AndroidUtilities.dp(3));
        ClipDrawable progressClip = new ClipDrawable(fill, Gravity.START, ClipDrawable.HORIZONTAL);
        LayerDrawable barDrawable = new LayerDrawable(new android.graphics.drawable.Drawable[]{track, progressClip});
        barDrawable.setId(0, android.R.id.background);
        barDrawable.setId(1, android.R.id.progress);
        progressBar.setProgressDrawable(barDrawable);
        progressBar.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(roles.primary));
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(6));
        pbLp.topMargin = AndroidUtilities.dp(9);
        pbLp.rightMargin = AndroidUtilities.dp(4);
        inner.addView(progressBar, pbLp);

        // Bottom row: details text + Cancel / Install / Retry button
        LinearLayout bottomRow = new LinearLayout(activity);
        bottomRow.setOrientation(LinearLayout.HORIZONTAL);
        bottomRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brLp.topMargin = AndroidUtilities.dp(7);

        TextView subtitle = new TextView(activity);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        subtitle.setTextColor(roles.onSurfaceVariant);
        subtitle.setSingleLine(true);
        subtitle.setEllipsize(TextUtils.TruncateAt.END);
        bottomRow.addView(subtitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView actionBtn = new TextView(activity);
        actionBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
        actionBtn.setTypeface(AndroidUtilities.bold());
        actionBtn.setGravity(Gravity.CENTER);
        actionBtn.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(5), AndroidUtilities.dp(12), AndroidUtilities.dp(5));
        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actLp.leftMargin = AndroidUtilities.dp(8);
        actLp.rightMargin = AndroidUtilities.dp(4);
        bottomRow.addView(actionBtn, actLp);
        inner.addView(bottomRow, brLp);

        return new OverlayRefs(activity, card, icon, title, subtitle, progressBar, actionBtn, closeBtn);
    }

    private static void bindOverlayState(OverlayRefs refs) {
        boolean ru = PixelGramUiHelper.isRu();
        M3SchemeGenerator.Roles roles = PixelGramUiHelper.getRoles();
        int stage = currentStage;
        ReleaseInfo info = activeDownloadInfo;
        String ver = info != null ? info.version : (readyApkVersion != null ? readyApkVersion : "");

        boolean themeChanged = refs.lastPrimary != roles.primary
                || refs.lastSurfaceHigh != roles.surfaceContainerHigh
                || refs.lastSurfaceHighest != roles.surfaceContainerHighest
                || refs.lastOutline != roles.outlineVariant
                || refs.lastOnSurface != roles.onSurface
                || refs.lastOnSurfaceVar != roles.onSurfaceVariant
                || refs.lastError != roles.error;
        if (themeChanged) {
            refs.lastPrimary = roles.primary;
            refs.lastSurfaceHigh = roles.surfaceContainerHigh;
            refs.lastSurfaceHighest = roles.surfaceContainerHighest;
            refs.lastOutline = roles.outlineVariant;
            refs.lastOnSurface = roles.onSurface;
            refs.lastOnSurfaceVar = roles.onSurfaceVariant;
            refs.lastError = roles.error;
            refs.lastStageIcon = -1;

            GradientDrawable cardBg = new GradientDrawable();
            cardBg.setColor(roles.surfaceContainerHigh);
            cardBg.setCornerRadius(AndroidUtilities.dp(18));
            cardBg.setStroke(Math.max(1, AndroidUtilities.dp(1)), ColorUtils.setAlphaComponent(roles.outlineVariant, 130));
            refs.root.setBackground(cardBg);
            refs.title.setTextColor(roles.onSurface);
            refs.subtitle.setTextColor(roles.onSurfaceVariant);
            refs.closeBtn.setTextColor(roles.onSurfaceVariant);
            GradientDrawable closeBg = new GradientDrawable();
            closeBg.setShape(GradientDrawable.OVAL);
            closeBg.setColor(ColorUtils.setAlphaComponent(roles.onSurface, 18));
            refs.closeBtn.setBackground(closeBg);
            GradientDrawable track = new GradientDrawable();
            track.setColor(roles.surfaceContainerHighest);
            track.setCornerRadius(AndroidUtilities.dp(3));
            GradientDrawable fill = new GradientDrawable();
            fill.setColor(roles.primary);
            fill.setCornerRadius(AndroidUtilities.dp(3));
            ClipDrawable progressClip = new ClipDrawable(fill, Gravity.START, ClipDrawable.HORIZONTAL);
            LayerDrawable barDrawable = new LayerDrawable(new android.graphics.drawable.Drawable[]{track, progressClip});
            barDrawable.setId(0, android.R.id.background);
            barDrawable.setId(1, android.R.id.progress);
            refs.progressBar.setProgressDrawable(barDrawable);
            refs.progressBar.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(roles.primary));
        }
        int iconFlag = stage == STAGE_ERROR ? 1 : 0;
        if (refs.lastStageIcon != iconFlag) {
            refs.lastStageIcon = iconFlag;
            refs.icon.setColorFilter(new PorterDuffColorFilter(
                    stage == STAGE_ERROR ? roles.error : roles.primary, PorterDuff.Mode.SRC_IN));
        }

        if (stage == STAGE_PREPARING) {
            refs.title.setText(ru ? ("Загрузка PixelGram " + ver) : ("Downloading PixelGram " + ver));
            refs.subtitle.setText(org.pixelgram.ui.PixelGramI18n.tr("Подготовка к загрузке...", "Preparing download..."));
            refs.progressBar.setVisibility(View.VISIBLE);
            refs.progressBar.setIndeterminate(true);
            styleActionButton(refs.actionBtn, org.pixelgram.ui.PixelGramI18n.tr("Отмена", "Cancel"),
                    ColorUtils.setAlphaComponent(roles.onSurface, 20), roles.onSurface);
            refs.actionBtn.setVisibility(View.VISIBLE);
            refs.actionBtn.setOnClickListener(v -> {
                Runnable cancel = currentCancelAction;
                if (cancel != null) cancel.run();
            });
        } else if (stage == STAGE_DOWNLOADING) {
            refs.title.setText(ru ? ("Загрузка PixelGram " + ver) : ("Downloading PixelGram " + ver));
            refs.subtitle.setText(formatProgressSummary(ru));
            refs.progressBar.setVisibility(View.VISIBLE);
            int pct = progressPercent;
            if (pct >= 0) {
                refs.progressBar.setIndeterminate(false);
                refs.progressBar.setProgress(pct);
            } else {
                refs.progressBar.setIndeterminate(true);
            }
            styleActionButton(refs.actionBtn, org.pixelgram.ui.PixelGramI18n.tr("Отмена", "Cancel"),
                    ColorUtils.setAlphaComponent(roles.onSurface, 20), roles.onSurface);
            refs.actionBtn.setVisibility(View.VISIBLE);
            refs.actionBtn.setOnClickListener(v -> {
                Runnable cancel = currentCancelAction;
                if (cancel != null) cancel.run();
            });
        } else if (stage == STAGE_VERIFYING) {
            refs.title.setText(ru ? ("Проверка PixelGram " + ver) : ("Verifying PixelGram " + ver));
            refs.subtitle.setText(org.pixelgram.ui.PixelGramI18n.tr("Проверка контрольной суммы SHA-256...", "Verifying SHA-256 checksum..."));
            refs.progressBar.setVisibility(View.VISIBLE);
            refs.progressBar.setIndeterminate(true);
            refs.actionBtn.setVisibility(View.GONE);
        } else if (stage == STAGE_READY) {
            refs.title.setText(ru ? ("PixelGram " + ver + " готов") : ("PixelGram " + ver + " ready"));
            refs.subtitle.setText(org.pixelgram.ui.PixelGramI18n.tr("Можно установить обновление", "Ready to install update"));
            refs.progressBar.setVisibility(View.GONE);
            styleActionButton(refs.actionBtn, org.pixelgram.ui.PixelGramI18n.tr("Установить", "Install"), roles.primary, roles.onPrimary);
            refs.actionBtn.setVisibility(View.VISIBLE);
            refs.actionBtn.setOnClickListener(v -> {
                Activity act = refs.activityRef.get();
                File apk = readyApkToInstall;
                if (isActivityAlive(act) && isSafeApkFile(apk)) {
                    launchApkInstaller(act, apk);
                }
            });
        } else if (stage == STAGE_ERROR) {
            refs.title.setText(org.pixelgram.ui.PixelGramI18n.tr("Ошибка загрузки", "Download failed"));
            String err = progressErrorMsg;
            refs.subtitle.setText(!TextUtils.isEmpty(err) ? err : (org.pixelgram.ui.PixelGramI18n.tr("Не удалось скачать APK", "Failed to download APK")));
            refs.progressBar.setVisibility(View.GONE);
            styleActionButton(refs.actionBtn, org.pixelgram.ui.PixelGramI18n.tr("Повторить", "Retry"), roles.error, roles.onError);
            refs.actionBtn.setVisibility(View.VISIBLE);
            refs.actionBtn.setOnClickListener(v -> {
                Activity act = refs.activityRef.get();
                ReleaseInfo retry = activeDownloadInfo != null ? activeDownloadInfo : getAvailableUpdate();
                if (retry != null && isActivityAlive(act)) {
                    downloadAndInstall(act, retry);
                }
            });
        }
    }

    private static void styleActionButton(TextView btn, String text, int bgColor, int fgColor) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(AndroidUtilities.dp(12));
        btn.setBackground(bg);
        btn.setTextColor(fgColor);
        btn.setText(text);
    }

    private static void ensureNotificationChannel(NotificationManager nm) {
        if (channelCreated || nm == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        try {
            boolean ru = PixelGramUiHelper.isRu();
            NotificationChannel ch = new NotificationChannel(
                    NOTIFICATION_CHANNEL_ID,
                    org.pixelgram.ui.PixelGramI18n.tr("Обновления PixelGram", "PixelGram updates"),
                    NotificationManager.IMPORTANCE_LOW);
            ch.setDescription(org.pixelgram.ui.PixelGramI18n.tr("Прогресс фоновой загрузки обновлений", "Background update download progress"));
            ch.setSound(null, null);
            ch.enableVibration(false);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
            channelCreated = true;
        } catch (Throwable ignored) {
        }
    }

    private static void updateProgressNotification(boolean force) {
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) return;
        if (Build.VERSION.SDK_INT >= 33
                && ContextCompat.checkSelfPermission(ctx, "android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        synchronized (NOTIFICATION_LOCK) {
            int stage = currentStage;
            int pct = progressPercent;
            long now = android.os.SystemClock.elapsedRealtime();
            if (!force && stage == lastNotificationStage && pct == lastNotificationPct
                    && (now - lastNotificationMs) < NOTIFICATION_UPDATE_MIN_MS) {
                return;
            }
            if (!force && stage == STAGE_DOWNLOADING && (now - lastNotificationMs) < NOTIFICATION_UPDATE_MIN_MS) {
                return;
            }
            lastNotificationMs = now;
            lastNotificationPct = pct;
            lastNotificationStage = stage;

            try {
                NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm == null) return;
                if (stage == STAGE_IDLE) {
                    nm.cancel(NOTIFICATION_ID);
                    return;
                }
                ensureNotificationChannel(nm);

                boolean ru = PixelGramUiHelper.isRu();
                ReleaseInfo info = activeDownloadInfo;
                String ver = info != null ? info.version : (readyApkVersion != null ? readyApkVersion : "");
                int piFlags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;

                Intent openAppIntent = new Intent(ctx, org.telegram.ui.LaunchActivity.class);
                openAppIntent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                PendingIntent contentIntent = PendingIntent.getActivity(ctx, NOTIFICATION_ID, openAppIntent, piFlags);

                NotificationCompat.Builder b = new NotificationCompat.Builder(ctx, NOTIFICATION_CHANNEL_ID)
                        .setSmallIcon(R.drawable.msg_download)
                        .setOnlyAlertOnce(true)
                        .setSilent(true)
                        .setContentIntent(contentIntent);

                if (stage == STAGE_PREPARING) {
                    b.setContentTitle(ru ? ("Загрузка PixelGram " + ver) : ("Downloading PixelGram " + ver))
                            .setContentText(org.pixelgram.ui.PixelGramI18n.tr("Подготовка к загрузке...", "Preparing download..."))
                            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                            .setOngoing(true)
                            .setProgress(100, 0, true);
                } else if (stage == STAGE_DOWNLOADING) {
                    boolean indet = pct < 0;
                    b.setContentTitle(ru ? ("Загрузка PixelGram " + ver) : ("Downloading PixelGram " + ver))
                            .setContentText(formatProgressSummary(ru))
                            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                            .setOngoing(true)
                            .setProgress(100, indet ? 0 : pct, indet);
                } else if (stage == STAGE_VERIFYING) {
                    b.setContentTitle(ru ? ("Проверка PixelGram " + ver) : ("Verifying PixelGram " + ver))
                            .setContentText(org.pixelgram.ui.PixelGramI18n.tr("Проверка контрольной суммы SHA-256...", "Verifying SHA-256 checksum..."))
                            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                            .setOngoing(true)
                            .setProgress(100, 0, true);
                } else if (stage == STAGE_READY) {
                    File apk = readyApkToInstall;
                    if (isSafeApkFile(apk)) {
                        try {
                            Uri uri = FileProvider.getUriForFile(ctx,
                                    ApplicationLoader.getApplicationId() + ".provider", apk);
                            Intent installIntent = new Intent(Intent.ACTION_VIEW);
                            installIntent.setDataAndType(uri, "application/vnd.android.package-archive");
                            installIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                            contentIntent = PendingIntent.getActivity(ctx, NOTIFICATION_ID + 1, installIntent, piFlags);
                            b.setContentIntent(contentIntent);
                        } catch (Throwable ignored) {
                        }
                    }
                    b.setContentTitle(ru ? ("PixelGram " + ver + " готов к установке") : ("PixelGram " + ver + " ready to install"))
                            .setContentText(org.pixelgram.ui.PixelGramI18n.tr("Нажмите, чтобы установить обновление", "Tap to install update"))
                            .setOngoing(false)
                            .setAutoCancel(true)
                            .setProgress(0, 0, false);
                } else if (stage == STAGE_ERROR) {
                    String err = progressErrorMsg;
                    b.setContentTitle(org.pixelgram.ui.PixelGramI18n.tr("Ошибка загрузки PixelGram", "PixelGram download failed"))
                            .setContentText(!TextUtils.isEmpty(err) ? err : (org.pixelgram.ui.PixelGramI18n.tr("Не удалось скачать APK", "Failed to download APK")))
                            .setOngoing(false)
                            .setAutoCancel(true)
                            .setProgress(0, 0, false);
                }

                nm.notify(NOTIFICATION_ID, b.build());
            } catch (Throwable ignored) {
            }
        }
    }

    private static void cancelProgressNotification() {
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) return;
        synchronized (NOTIFICATION_LOCK) {
            lastNotificationStage = STAGE_IDLE;
            try {
                NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null) {
                    nm.cancel(NOTIFICATION_ID);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static void launchApkInstaller(Activity activity, File apkFile) {
        try {
            Uri uri = FileProvider.getUriForFile(activity,
                    ApplicationLoader.getApplicationId() + ".provider", apkFile);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, "application/vnd.android.package-archive");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(intent);
        } catch (Throwable e) {
            FileLog.e("PixelGramUpdater install intent failed", e);
            boolean ru = PixelGramUiHelper.isRu();
            new AlertDialog.Builder(activity)
                    .setTitle(org.pixelgram.ui.PixelGramI18n.tr("Не удалось открыть установщик", "Cannot open installer"))
                    .setMessage(e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName())
                    .setPositiveButton("OK", null)
                    .show();
        }
    }

    private static FetchResult fetchLatestRelease() throws Exception {
        HttpsURLConnection conn = openAllowedHttps(LATEST_RELEASE_API, "application/vnd.github+json");
        try {
            int code = conn.getResponseCode();
            if (code != HttpsURLConnection.HTTP_OK) {
                android.util.Log.w(LOG_TAG, "GitHub API returned HTTP " + code);
                return new FetchResult(false, null);
            }
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    sb.append(line);
                    if (sb.length() > 512 * 1024) {
                        break;
                    }
                }
            }
            JSONObject root = new JSONObject(sb.toString());
            if (root.optBoolean("draft", false) || root.optBoolean("prerelease", false)) {
                return new FetchResult(true, null);
            }
            String tagName = root.optString("tag_name", "").trim();
            if (TextUtils.isEmpty(tagName)) {
                return new FetchResult(false, null);
            }
            JSONArray assets = root.optJSONArray("assets");
            if (assets == null) {
                return new FetchResult(true, null);
            }
            String apkUrl = null;
            String apkName = null;
            long apkSize = 0L;
            int bestRank = -1;
            String sumsUrl = null;
            String[] abis = Build.SUPPORTED_ABIS != null ? Build.SUPPORTED_ABIS : new String[0];
            for (int i = 0; i < assets.length(); i++) {
                JSONObject a = assets.optJSONObject(i);
                if (a == null) continue;
                String name = a.optString("name", "");
                String url = a.optString("browser_download_url", "");
                if (!isAllowedGitHubUrl(url)) continue;
                String low = name.toLowerCase(Locale.US);
                if (low.endsWith(".apk")) {
                    int rank = 1;
                    if (low.contains("universal") || (!low.contains("arm64") && !low.contains("armeabi") && !low.contains("x86"))) {
                        rank = 2;
                    }
                    for (int ai = 0; ai < abis.length; ai++) {
                        if (low.contains(abis[ai].toLowerCase(Locale.US))) {
                            rank = Math.max(rank, 10 - Math.min(ai, 5));
                            break;
                        }
                    }
                    if (rank > bestRank) {
                        bestRank = rank;
                        apkUrl = url;
                        apkName = name;
                        apkSize = a.optLong("size", 0L);
                    }
                } else if (name.toUpperCase(Locale.US).startsWith("SHA256SUMS") && name.endsWith(".txt")) {
                    sumsUrl = url;
                }
            }
            if (TextUtils.isEmpty(apkUrl)) {
                return new FetchResult(true, null);
            }
            return new FetchResult(true, new ReleaseInfo(tagName, normalizeVersion(tagName), apkUrl, apkName, apkSize, sumsUrl));
        } finally {
            conn.disconnect();
        }
    }

    private static String fetchExpectedSha256(String sumsUrl, String apkName,
                                                AtomicBoolean cancelled,
                                                java.util.concurrent.CopyOnWriteArrayList<HttpsURLConnection> activeConns) {
        if (TextUtils.isEmpty(sumsUrl) || TextUtils.isEmpty(apkName)) {
            return null;
        }
        HttpsURLConnection conn = null;
        try {
            conn = openAllowedHttps(sumsUrl, null, null, cancelled, activeConns);
            if (conn.getResponseCode() != HttpsURLConnection.HTTP_OK) {
                return null;
            }
            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                int lines = 0;
                while ((line = br.readLine()) != null && lines++ < 500) {
                    if (cancelled != null && cancelled.get()) return null;
                    String trimmed = line.trim();
                    String[] parts = trimmed.split("\\s+", 2);
                    if (parts.length == 2 && parts[0].matches("^[0-9a-fA-F]{64}$")) {
                        String fileField = parts[1].trim();
                        if (fileField.startsWith("*")) fileField = fileField.substring(1).trim();
                        if (fileField.equals(apkName)) {
                            return parts[0];
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (conn != null) {
                if (activeConns != null) activeConns.remove(conn);
                try { conn.disconnect(); } catch (Throwable ignored) {}
            }
        }
        return null;
    }

    private static final int DOWNLOAD_THREADS = 4;
    private static final int IO_BUFFER_BYTES = 128 * 1024;
    private static final long DYNAMIC_CHUNK_BYTES = 2L * 1024L * 1024L;

    private static long parseContentRangeTotal(String contentRange) {
        if (TextUtils.isEmpty(contentRange)) return -1L;
        int slash = contentRange.lastIndexOf('/');
        if (slash < 0 || slash + 1 >= contentRange.length()) return -1L;
        String totalStr = contentRange.substring(slash + 1).trim();
        if ("*".equals(totalStr)) return -1L;
        try {
            return Long.parseLong(totalStr);
        } catch (Throwable ignored) {
            return -1L;
        }
    }

    private static String formatSpeed(float bps, boolean ru) {
        if (bps <= 1024f) return "";
        if (bps >= 1024f * 1024f) {
            return String.format(Locale.US, org.pixelgram.ui.PixelGramI18n.tr(" · %.1f МБ/с", " · %.1f MB/s"), bps / (1024f * 1024f));
        }
        return String.format(Locale.US, org.pixelgram.ui.PixelGramI18n.tr(" · %.0f КБ/с", " · %.0f KB/s"), bps / 1024f);
    }

    private static String computeFileSha256(File file, AtomicBoolean cancelled) throws Exception {
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new java.io.BufferedInputStream(new FileInputStream(file), IO_BUFFER_BYTES)) {
            byte[] buf = new byte[IO_BUFFER_BYTES];
            int n;
            while ((n = in.read(buf)) != -1) {
                if (cancelled != null && cancelled.get()) {
                    throw new java.io.InterruptedIOException("Cancelled");
                }
                sha.update(buf, 0, n);
            }
        }
        return bytesToHex(sha.digest());
    }

    private static boolean downloadParallelRanges(
            String primaryUrl,
            String fallbackUrl,
            File tmpFile,
            long totalSize,
            AtomicBoolean cancelled,
            java.util.concurrent.CopyOnWriteArrayList<HttpsURLConnection> activeConns,
            java.util.concurrent.atomic.AtomicLong readTotal,
            Runnable updateUi
    ) {
        try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(tmpFile, "rw")) {
            raf.setLength(totalSize);
        } catch (Throwable e) {
            android.util.Log.w(LOG_TAG, "Cannot preallocate temp APK: " + e.getMessage());
            return false;
        }

        // Work-stealing dynamic chunk queue (2 MB chunks) keeps all worker threads busy
        // right up to the final megabytes — eliminates the slow single-thread tail at ~70 MB.
        final long chunkSize = Math.max(512L * 1024L, Math.min(DYNAMIC_CHUNK_BYTES, totalSize));
        final int numChunks = (int) ((totalSize + chunkSize - 1L) / chunkSize);
        final int workers = Math.max(1, Math.min(DOWNLOAD_THREADS, numChunks));
        final java.util.concurrent.atomic.AtomicInteger nextChunk = new java.util.concurrent.atomic.AtomicInteger(0);
        final java.util.concurrent.atomic.AtomicInteger completedChunks = new java.util.concurrent.atomic.AtomicInteger(0);
        final AtomicBoolean failed = new AtomicBoolean(false);
        final java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(workers);
        final java.util.List<java.util.concurrent.Future<?>> futures = new java.util.ArrayList<>(workers);
        final java.util.concurrent.CopyOnWriteArrayList<HttpsURLConnection> rangeConns =
                new java.util.concurrent.CopyOnWriteArrayList<>();
        try {
            for (int w = 0; w < workers; w++) {
                futures.add(pool.submit(() -> {
                    byte[] buf = new byte[IO_BUFFER_BYTES];
                    while (!cancelled.get() && !failed.get()) {
                        final int chunkIdx = nextChunk.getAndIncrement();
                        if (chunkIdx >= numChunks) return;
                        final long start = chunkIdx * chunkSize;
                        final long end = Math.min(totalSize - 1L, start + chunkSize - 1L);
                        final long expectedLen = (end - start) + 1L;
                        long written = 0L;

                        for (int attempt = 0; attempt < 3 && written < expectedLen; attempt++) {
                            if (cancelled.get() || failed.get()) return;
                            // Prefer primaryUrl on attempts 0 & 1; only fall back to mirror on final retry
                            String targetUrl = (attempt < 2) ? primaryUrl : fallbackUrl;
                            if (TextUtils.isEmpty(targetUrl)) targetUrl = primaryUrl;
                            long rangeStart = start + written;
                            HttpsURLConnection conn = null;
                            try {
                                conn = openAllowedHttps(targetUrl, null, "bytes=" + rangeStart + "-" + end, cancelled, activeConns, rangeConns, failed);
                                int code = conn.getResponseCode();
                                if (code != HttpsURLConnection.HTTP_PARTIAL) {
                                    throw new IllegalStateException("Chunk " + chunkIdx + " HTTP " + code);
                                }
                                try (InputStream in = new java.io.BufferedInputStream(conn.getInputStream(), IO_BUFFER_BYTES);
                                     java.io.RandomAccessFile raf = new java.io.RandomAccessFile(tmpFile, "rw")) {
                                    raf.seek(rangeStart);
                                    int n;
                                    while (written < expectedLen && (n = in.read(buf, 0, (int) Math.min(buf.length, expectedLen - written))) != -1) {
                                        if (cancelled.get() || failed.get()) return;
                                        raf.write(buf, 0, n);
                                        written += n;
                                        readTotal.addAndGet(n);
                                        updateUi.run();
                                    }
                                }
                            } catch (Throwable e) {
                                if (cancelled.get() || failed.get()) return;
                                android.util.Log.w(LOG_TAG, "Chunk " + chunkIdx + " attempt " + (attempt + 1) + " failed: " + e.getMessage());
                                if (attempt == 2) {
                                    if (failed.compareAndSet(false, true)) {
                                        for (HttpsURLConnection rc : rangeConns) {
                                            try { rc.disconnect(); } catch (Throwable ignored) {}
                                        }
                                    }
                                    return;
                                }
                                try { Thread.sleep(250L * (attempt + 1)); } catch (InterruptedException ie) {
                                    Thread.currentThread().interrupt();
                                    if (failed.compareAndSet(false, true)) {
                                        for (HttpsURLConnection rc : rangeConns) {
                                            try { rc.disconnect(); } catch (Throwable ignored) {}
                                        }
                                    }
                                    return;
                                }
                            } finally {
                                if (conn != null) {
                                    rangeConns.remove(conn);
                                    activeConns.remove(conn);
                                    try { conn.disconnect(); } catch (Throwable ignored) {}
                                }
                            }
                        }
                        if (written == expectedLen) {
                            completedChunks.incrementAndGet();
                        } else if (failed.compareAndSet(false, true)) {
                            for (HttpsURLConnection rc : rangeConns) {
                                try { rc.disconnect(); } catch (Throwable ignored) {}
                            }
                            return;
                        }
                    }
                }));
            }
            for (java.util.concurrent.Future<?> f : futures) {
                try {
                    f.get();
                } catch (Throwable e) {
                    failed.set(true);
                }
            }
        } finally {
            pool.shutdownNow();
        }
        return !failed.get() && !cancelled.get()
                && completedChunks.get() == numChunks
                && readTotal.get() == totalSize;
    }

    private static void downloadSingleStream(
            String apkUrl,
            File tmpFile,
            long knownTotal,
            AtomicBoolean cancelled,
            java.util.concurrent.CopyOnWriteArrayList<HttpsURLConnection> activeConns,
            java.util.concurrent.atomic.AtomicLong readTotal,
            Runnable updateUi
    ) throws Exception {
        Throwable lastErr = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            if (cancelled.get()) return;
            readTotal.set(0L);
            HttpsURLConnection conn = null;
            try {
                conn = openAllowedHttps(apkUrl, null, null, cancelled, activeConns);
                int code = conn.getResponseCode();
                if (code != HttpsURLConnection.HTTP_OK) {
                    throw new IllegalStateException("HTTP " + code);
                }
                long total = conn.getContentLengthLong();
                if (total > MAX_APK_BYTES) {
                    throw new SecurityException("APK too large");
                }
                try (InputStream in = new java.io.BufferedInputStream(conn.getInputStream(), IO_BUFFER_BYTES);
                     java.io.BufferedOutputStream out = new java.io.BufferedOutputStream(new FileOutputStream(tmpFile), IO_BUFFER_BYTES)) {
                    byte[] buf = new byte[IO_BUFFER_BYTES];
                    long done = 0L;
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        if (cancelled.get()) return;
                        done += n;
                        if (done > MAX_APK_BYTES) {
                            throw new SecurityException("APK exceeded size limit");
                        }
                        out.write(buf, 0, n);
                        readTotal.set(done);
                        updateUi.run();
                    }
                    out.flush();
                }
                long finalDone = readTotal.get();
                long expected = total > 0L ? total : knownTotal;
                if (expected > 0L && finalDone != expected) {
                    throw new java.io.IOException("Incomplete download: " + finalDone + "/" + expected);
                }
                return;
            } catch (SecurityException se) {
                throw se;
            } catch (Throwable e) {
                lastErr = e;
                if (cancelled.get()) return;
            } finally {
                if (conn != null) {
                    activeConns.remove(conn);
                    try { conn.disconnect(); } catch (Throwable ignored) {}
                }
            }
        }
        if (lastErr instanceof Exception) throw (Exception) lastErr;
        throw new IllegalStateException(lastErr != null ? lastErr.getMessage() : "Download failed");
    }

    private static HttpsURLConnection openAllowedHttps(String rawUrl) throws Exception {
        return openAllowedHttps(rawUrl, null, null, null, null);
    }

    private static HttpsURLConnection openAllowedHttps(String rawUrl, String acceptHeader) throws Exception {
        return openAllowedHttps(rawUrl, acceptHeader, null, null, null);
    }

    private static HttpsURLConnection openAllowedHttps(String rawUrl, String acceptHeader, String rangeHeader,
                                                       AtomicBoolean cancelled,
                                                       java.util.concurrent.CopyOnWriteArrayList<HttpsURLConnection> activeConns) throws Exception {
        return openAllowedHttps(rawUrl, acceptHeader, rangeHeader, cancelled, activeConns, null);
    }

    private static HttpsURLConnection openAllowedHttps(String rawUrl, String acceptHeader, String rangeHeader,
                                                       AtomicBoolean cancelled,
                                                       java.util.concurrent.CopyOnWriteArrayList<HttpsURLConnection> activeConns,
                                                       java.util.concurrent.CopyOnWriteArrayList<HttpsURLConnection> secondaryConns) throws Exception {
        return openAllowedHttps(rawUrl, acceptHeader, rangeHeader, cancelled, activeConns, secondaryConns, null);
    }

    private static HttpsURLConnection openAllowedHttps(String rawUrl, String acceptHeader, String rangeHeader,
                                                       AtomicBoolean cancelled,
                                                       java.util.concurrent.CopyOnWriteArrayList<HttpsURLConnection> activeConns,
                                                       java.util.concurrent.CopyOnWriteArrayList<HttpsURLConnection> secondaryConns,
                                                       AtomicBoolean secondaryCancel) throws Exception {
        String current = rawUrl;
        for (int i = 0; i <= MAX_REDIRECTS; i++) {
            if ((cancelled != null && cancelled.get()) || (secondaryCancel != null && secondaryCancel.get())) {
                throw new java.io.InterruptedIOException("Cancelled");
            }
            if (!isAllowedGitHubUrl(current)) {
                throw new SecurityException("Blocked redirect host");
            }
            URL url = new URL(current);
            HttpsURLConnection conn = (HttpsURLConnection) url.openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(8_000);
            conn.setReadTimeout(15_000);
            conn.setRequestProperty("User-Agent", "PixelGram-Android/" + getCurrentVersion());
            conn.setRequestProperty("Accept-Encoding", "identity");
            if (!TextUtils.isEmpty(acceptHeader)) {
                conn.setRequestProperty("Accept", acceptHeader);
            }
            if (!TextUtils.isEmpty(rangeHeader)) {
                conn.setRequestProperty("Range", rangeHeader);
            }
            if (activeConns != null) {
                activeConns.add(conn);
            }
            if (secondaryConns != null) {
                secondaryConns.add(conn);
            }
            if ((cancelled != null && cancelled.get()) || (secondaryCancel != null && secondaryCancel.get())) {
                if (secondaryConns != null) secondaryConns.remove(conn);
                if (activeConns != null) activeConns.remove(conn);
                try { conn.disconnect(); } catch (Throwable ignored) {}
                throw new java.io.InterruptedIOException("Cancelled");
            }
            int code;
            try {
                code = conn.getResponseCode();
            } catch (Throwable e) {
                if (secondaryConns != null) secondaryConns.remove(conn);
                if (activeConns != null) activeConns.remove(conn);
                try { conn.disconnect(); } catch (Throwable ignored) {}
                throw e;
            }
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String loc = conn.getHeaderField("Location");
                if (secondaryConns != null) secondaryConns.remove(conn);
                if (activeConns != null) activeConns.remove(conn);
                try { conn.disconnect(); } catch (Throwable ignored) {}
                if (TextUtils.isEmpty(loc)) {
                    throw new IllegalStateException("Empty redirect location");
                }
                current = new URL(url, loc).toString();
                continue;
            }
            return conn;
        }
        throw new IllegalStateException("Too many redirects");
    }

    private static boolean isAllowedGitHubUrl(String rawUrl) {
        if (TextUtils.isEmpty(rawUrl)) {
            return false;
        }
        try {
            URL url = new URL(rawUrl);
            if (!"https".equalsIgnoreCase(url.getProtocol())) {
                return false;
            }
            String host = url.getHost();
            if (TextUtils.isEmpty(host)) {
                return false;
            }
            String h = host.toLowerCase(Locale.US);
            return "api.github.com".equals(h)
                    || "github.com".equals(h)
                    || h.endsWith(".githubusercontent.com");
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String normalizeVersion(String raw) {
        if (raw == null) return "0.0.0";
        String s = raw.trim();
        if (s.startsWith("v") || s.startsWith("V")) {
            s = s.substring(1).trim();
        }
        int dash = s.indexOf('-');
        if (dash > 0) s = s.substring(0, dash);
        int sp = s.indexOf(' ');
        if (sp > 0) s = s.substring(0, sp);
        return s;
    }

    static boolean isNewerVersion(String remote, String local) {
        int[] r = parseParts(normalizeVersion(remote));
        int[] l = parseParts(normalizeVersion(local));
        int len = Math.max(r.length, l.length);
        for (int i = 0; i < len; i++) {
            int rv = i < r.length ? r[i] : 0;
            int lv = i < l.length ? l[i] : 0;
            if (rv != lv) return rv > lv;
        }
        return false;
    }

    private static int[] parseParts(String v) {
        String[] toks = v.split("\\.");
        int[] out = new int[toks.length];
        for (int i = 0; i < toks.length; i++) {
            try {
                out[i] = Integer.parseInt(toks[i].replaceAll("[^0-9]", ""));
            } catch (Throwable ignored) {
                out[i] = 0;
            }
        }
        return out;
    }

    private static String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b & 0xFF));
        }
        return sb.toString();
    }
}
