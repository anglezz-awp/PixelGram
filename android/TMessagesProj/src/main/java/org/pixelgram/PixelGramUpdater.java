package org.pixelgram;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.core.content.FileProvider;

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
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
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
    private static final java.util.concurrent.ExecutorService UPDATER_EXEC =
            java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "pixelgram-updater");
                t.setDaemon(true);
                return t;
            });
    private static final AtomicBoolean DOWNLOADING = new AtomicBoolean(false);

    private static volatile boolean launchDialogShownThisProcess = false;
    private static volatile boolean checking = false;
    private static volatile ReleaseInfo availableUpdate = null;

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
            ReleaseInfo upd = getAvailableUpdate();
            Activity target = activity != null ? activity : AndroidUtilities.findActivity(v.getContext());
            if (upd != null && target != null && !target.isFinishing()) {
                downloadAndInstall(target, upd);
            }
        });
        bindUpdateBannerView(tv, activity);
        return tv;
    }

    public static void bindUpdateBannerView(View bannerView, Activity activity) {
        if (!(bannerView instanceof TextView)) {
            return;
        }
        TextView tv = (TextView) bannerView;
        ReleaseInfo upd = getAvailableUpdate();
        if (upd == null) {
            tv.setVisibility(View.GONE);
            return;
        }
        boolean ru = PixelGramUiHelper.isRu();
        M3SchemeGenerator.Roles roles = PixelGramUiHelper.getRoles();
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(roles.primaryContainer);
        bg.setCornerRadius(AndroidUtilities.dp(16));
        tv.setBackground(bg);
        tv.setTextColor(roles.onPrimaryContainer);
        tv.setText(ru ? ("Доступно обновление " + upd.version + " · Скачать") : ("Update available " + upd.version + " · Download"));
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
                notifyUpdateStateChanged();
                if (result != null && !activity.isFinishing()) {
                    handleLaunchPrompt(activity, result);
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
        AndroidUtilities.runOnUIThread(() -> maybeShowLaunchDialog(activity, info), 600L);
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
                    .setTitle(ru ? "Вышло обновление" : "Update available")
                    .setMessage(message)
                    .setPositiveButton(ru ? "Скачать" : "Download", (d, w) -> downloadAndInstall(activity, info))
                    .setNeutralButton(ru ? "Не сейчас" : "Not now", (d, w) ->
                            prefs().edit().putInt(KEY_SNOOZE_REMAINING, 10).apply())
                    .setNegativeButton(ru ? "Больше не показывать" : "Don't show again", (d, w) ->
                            prefs().edit().putString(KEY_IGNORED_TAG, info.tagName).apply())
                    .show();
            launchDialogShownThisProcess = true;
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    public static void downloadAndInstall(Activity activity, ReleaseInfo info) {
        if (!isActivityAlive(activity) || info == null || !isAllowedGitHubUrl(info.apkUrl)) {
            return;
        }
        if (!DOWNLOADING.compareAndSet(false, true)) {
            return;
        }
        boolean ru = PixelGramUiHelper.isRu();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && !activity.getPackageManager().canRequestPackageInstalls()) {
            DOWNLOADING.set(false);
            try {
                new AlertDialog.Builder(activity)
                        .setTitle(ru ? "Разрешение на установку" : "Install permission")
                        .setMessage(ru
                                ? "Разрешите PixelGram установку неизвестных приложений, затем нажмите «Скачать» ещё раз."
                                : "Allow PixelGram to install unknown apps, then tap Download again.")
                        .setPositiveButton(ru ? "Открыть настройки" : "Open settings", (d, w) -> {
                            try {
                                Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                        Uri.parse("package:" + activity.getPackageName()));
                                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                activity.startActivity(i);
                            } catch (Throwable e) {
                                FileLog.e(e);
                            }
                        })
                        .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                        .show();
            } catch (Throwable e) {
                FileLog.e(e);
            }
            return;
        }

        final AtomicBoolean cancelled = new AtomicBoolean(false);
        final java.util.concurrent.CopyOnWriteArrayList<HttpsURLConnection> activeConns =
                new java.util.concurrent.CopyOnWriteArrayList<>();
        Runnable cancelAction = () -> {
            cancelled.set(true);
            for (HttpsURLConnection c : activeConns) {
                try { c.disconnect(); } catch (Throwable ignored) {}
            }
            activeConns.clear();
        };

        M3SchemeGenerator.Roles roles = PixelGramUiHelper.getRoles();
        LinearLayout container = new LinearLayout(activity);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(AndroidUtilities.dp(24), AndroidUtilities.dp(16), AndroidUtilities.dp(24), AndroidUtilities.dp(8));

        TextView statusTv = new TextView(activity);
        statusTv.setText(ru ? "Подготовка к загрузке..." : "Preparing download...");
        statusTv.setTextSize(14);
        statusTv.setTextColor(roles.onSurface);
        container.addView(statusTv);

        ProgressBar progressBar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setIndeterminate(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = AndroidUtilities.dp(12);
        container.addView(progressBar, lp);

        AlertDialog progressDlg;
        try {
            progressDlg = new AlertDialog.Builder(activity)
                    .setTitle(ru ? ("Загрузка PixelGram " + info.version) : ("Downloading PixelGram " + info.version))
                    .setView(container)
                    .setNegativeButton(LocaleController.getString(R.string.Cancel), (d, w) -> cancelAction.run())
                    .setOnDismissListener(d -> cancelAction.run())
                    .create();
            progressDlg.setCancelable(false);
            progressDlg.show();
        } catch (Throwable e) {
            DOWNLOADING.set(false);
            FileLog.e(e);
            return;
        }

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
                    expectedSha = fetchExpectedSha256(info.sumsUrl, info.apkName);
                    if (TextUtils.isEmpty(expectedSha)) {
                        throw new SecurityException("SHA-256 checksum missing or unreachable");
                    }
                }

                // Probe whether server supports HTTP Range + resolve CDN URL once
                long totalSize = -1L;
                String resolvedUrl = info.apkUrl;
                boolean supportsRange = false;
                try {
                    HttpsURLConnection probe = openAllowedHttps(info.apkUrl, null, "bytes=0-0");
                    activeConns.add(probe);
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
                final long uiTotal = totalSize;

                final Object uiLock = new Object();
                Runnable updateUi = () -> {
                    final String text;
                    final int pct;
                    final boolean hasTotal = uiTotal > 0L;
                    synchronized (uiLock) {
                        long now = android.os.SystemClock.elapsedRealtime();
                        if (now - lastUiMs[0] < 180L) return;
                        lastUiMs[0] = now;
                        long done = readTotal.get();
                        long dtMs = Math.max(1L, now - lastSpeedMs[0]);
                        if (dtMs >= 400L) {
                            float instBps = ((done - lastSpeedBytes[0]) * 1000f) / dtMs;
                            smoothedBps[0] = smoothedBps[0] <= 0f ? instBps : (smoothedBps[0] * 0.6f + instBps * 0.4f);
                            lastSpeedMs[0] = now;
                            lastSpeedBytes[0] = done;
                        }
                        String speedStr = formatSpeed(smoothedBps[0], ru);
                        if (hasTotal) {
                            pct = (int) Math.min(100, (done * 100L) / uiTotal);
                            float mbDone = done / (1024f * 1024f);
                            float mbTotal = uiTotal / (1024f * 1024f);
                            text = String.format(Locale.US,
                                    ru ? "%.1f / %.1f МБ (%d%%)%s" : "%.1f / %.1f MB (%d%%)%s",
                                    mbDone, mbTotal, pct, speedStr);
                        } else {
                            pct = 0;
                            float mbDone = done / (1024f * 1024f);
                            text = String.format(Locale.US,
                                    ru ? "%.1f МБ%s" : "%.1f MB%s", mbDone, speedStr);
                        }
                    }
                    AndroidUtilities.runOnUIThread(() -> {
                        if (!progressDlg.isShowing()) return;
                        if (hasTotal) {
                            progressBar.setIndeterminate(false);
                            progressBar.setProgress(pct);
                        }
                        statusTv.setText(text);
                    });
                };

                boolean downloaded = false;
                if (supportsRange && totalSize >= 2L * 1024L * 1024L) {
                    downloaded = downloadParallelRanges(
                            resolvedUrl, info.apkUrl, tmpFile, totalSize,
                            cancelled, activeConns, readTotal, updateUi);
                }
                if (!downloaded && !cancelled.get()) {
                    readTotal.set(0L);
                    lastSpeedMs[0] = android.os.SystemClock.elapsedRealtime();
                    lastSpeedBytes[0] = 0L;
                    smoothedBps[0] = 0f;
                    downloadSingleStream(
                            info.apkUrl, tmpFile, uiTotal,
                            cancelled, activeConns, readTotal, updateUi);
                }

                if (cancelled.get()) {
                    if (tmpFile.exists()) tmpFile.delete();
                    return;
                }
                if (!TextUtils.isEmpty(expectedSha)) {
                    String actualSha = computeFileSha256(tmpFile);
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
                DOWNLOADING.set(false);
            }

            final File readyApk = apkFile;
            final String finalError = errorMsg;
            AndroidUtilities.runOnUIThread(() -> {
                try {
                    if (progressDlg.isShowing()) progressDlg.dismiss();
                } catch (Throwable ignored) {
                }
                if (cancelled.get() || !isActivityAlive(activity)) {
                    if (readyApk != null && readyApk.exists()) readyApk.delete();
                    return;
                }
                if (finalError != null || readyApk == null || !readyApk.isFile()) {
                    try {
                        new AlertDialog.Builder(activity)
                                .setTitle(ru ? "Ошибка загрузки" : "Download failed")
                                .setMessage(finalError != null ? finalError : (ru ? "Не удалось скачать APK." : "Failed to download APK."))
                                .setPositiveButton("OK", null)
                                .show();
                    } catch (Throwable ignored) {
                    }
                    return;
                }
                launchApkInstaller(activity, readyApk);
            });
        });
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
                    .setTitle(ru ? "Не удалось открыть установщик" : "Cannot open installer")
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

    private static String fetchExpectedSha256(String sumsUrl, String apkName) {
        if (TextUtils.isEmpty(sumsUrl) || TextUtils.isEmpty(apkName)) {
            return null;
        }
        HttpsURLConnection conn = null;
        try {
            conn = openAllowedHttps(sumsUrl);
            if (conn.getResponseCode() != HttpsURLConnection.HTTP_OK) {
                return null;
            }
            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                int lines = 0;
                while ((line = br.readLine()) != null && lines++ < 500) {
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
            if (conn != null) conn.disconnect();
        }
        return null;
    }

    private static final int DOWNLOAD_THREADS = 4;
    private static final int IO_BUFFER_BYTES = 128 * 1024;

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
            return String.format(Locale.US, ru ? " · %.1f МБ/с" : " · %.1f MB/s", bps / (1024f * 1024f));
        }
        return String.format(Locale.US, ru ? " · %.0f КБ/с" : " · %.0f KB/s", bps / 1024f);
    }

    private static String computeFileSha256(File file) throws Exception {
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new java.io.BufferedInputStream(new FileInputStream(file), IO_BUFFER_BYTES)) {
            byte[] buf = new byte[IO_BUFFER_BYTES];
            int n;
            while ((n = in.read(buf)) != -1) {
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

        final int chunks = DOWNLOAD_THREADS;
        final long chunkSize = (totalSize + chunks - 1L) / chunks;
        final AtomicBoolean failed = new AtomicBoolean(false);
        final java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(chunks);
        final java.util.List<java.util.concurrent.Future<?>> futures = new java.util.ArrayList<>(chunks);

        try {
            for (int i = 0; i < chunks; i++) {
                final long start = i * chunkSize;
                if (start >= totalSize) break;
                final long end = Math.min(totalSize - 1L, start + chunkSize - 1L);
                final long expectedLen = (end - start) + 1L;
                final int partIdx = i;
                futures.add(pool.submit(() -> {
                    long written = 0L;
                    byte[] buf = new byte[IO_BUFFER_BYTES];
                    for (int attempt = 0; attempt < 3 && written < expectedLen; attempt++) {
                        if (cancelled.get() || failed.get()) return;
                        String targetUrl = (attempt == 0) ? primaryUrl : fallbackUrl;
                        long rangeStart = start + written;
                        HttpsURLConnection conn = null;
                        try {
                            conn = openAllowedHttps(targetUrl, null, "bytes=" + rangeStart + "-" + end);
                            activeConns.add(conn);
                            int code = conn.getResponseCode();
                            if (code != HttpsURLConnection.HTTP_PARTIAL) {
                                throw new IllegalStateException("Part " + partIdx + " HTTP " + code);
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
                            android.util.Log.w(LOG_TAG, "Part " + partIdx + " attempt " + (attempt + 1) + " failed: " + e.getMessage());
                            if (attempt == 2) {
                                failed.set(true);
                                return;
                            }
                            try { Thread.sleep(300L * (attempt + 1)); } catch (InterruptedException ie) {
                                Thread.currentThread().interrupt();
                                failed.set(true);
                                return;
                            }
                        } finally {
                            if (conn != null) {
                                activeConns.remove(conn);
                                try { conn.disconnect(); } catch (Throwable ignored) {}
                            }
                        }
                    }
                    if (written != expectedLen) {
                        failed.set(true);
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
        return !failed.get() && !cancelled.get() && readTotal.get() == totalSize;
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
                conn = openAllowedHttps(apkUrl, null, null);
                activeConns.add(conn);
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
        return openAllowedHttps(rawUrl, null, null);
    }

    private static HttpsURLConnection openAllowedHttps(String rawUrl, String acceptHeader) throws Exception {
        return openAllowedHttps(rawUrl, acceptHeader, null);
    }

    private static HttpsURLConnection openAllowedHttps(String rawUrl, String acceptHeader, String rangeHeader) throws Exception {
        String current = rawUrl;
        for (int i = 0; i <= MAX_REDIRECTS; i++) {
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
            int code;
            try {
                code = conn.getResponseCode();
            } catch (Throwable e) {
                conn.disconnect();
                throw e;
            }
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String loc = conn.getHeaderField("Location");
                conn.disconnect();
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
