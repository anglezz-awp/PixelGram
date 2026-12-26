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
        final java.util.concurrent.atomic.AtomicReference<HttpsURLConnection> activeConn = new java.util.concurrent.atomic.AtomicReference<>();
        Runnable cancelAction = () -> {
            cancelled.set(true);
            HttpsURLConnection c = activeConn.getAndSet(null);
            if (c != null) {
                try { c.disconnect(); } catch (Throwable ignored) {}
            }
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

                HttpsURLConnection conn = openAllowedHttps(info.apkUrl);
                activeConn.set(conn);
                try {
                    int code = conn.getResponseCode();
                    if (code != HttpsURLConnection.HTTP_OK) {
                        throw new IllegalStateException("HTTP " + code);
                    }
                    long total = conn.getContentLengthLong();
                    if (total > MAX_APK_BYTES) {
                        throw new SecurityException("APK too large");
                    }
                    MessageDigest sha = MessageDigest.getInstance("SHA-256");
                    try (InputStream in = conn.getInputStream();
                         FileOutputStream out = new FileOutputStream(tmpFile)) {
                        byte[] buf = new byte[32768];
                        long readTotal = 0L;
                        int lastPct = -1;
                        int n;
                        while ((n = in.read(buf)) != -1) {
                            if (cancelled.get()) {
                                break;
                            }
                            readTotal += n;
                            if (readTotal > MAX_APK_BYTES) {
                                throw new SecurityException("APK exceeded size limit");
                            }
                            out.write(buf, 0, n);
                            sha.update(buf, 0, n);
                            if (total > 0) {
                                int pct = (int) Math.min(100, (readTotal * 100L) / total);
                                if (pct != lastPct) {
                                    lastPct = pct;
                                    final int pVal = pct;
                                    final float mbDone = readTotal / (1024f * 1024f);
                                    final float mbTotal = total / (1024f * 1024f);
                                    AndroidUtilities.runOnUIThread(() -> {
                                        if (!progressDlg.isShowing()) return;
                                        progressBar.setIndeterminate(false);
                                        progressBar.setProgress(pVal);
                                        statusTv.setText(String.format(Locale.US,
                                                ru ? "%.1f / %.1f МБ (%d%%)" : "%.1f / %.1f MB (%d%%)",
                                                mbDone, mbTotal, pVal));
                                    });
                                }
                            }
                        }
                        out.flush();
                    }
                    if (cancelled.get()) {
                        tmpFile.delete();
                        return;
                    }
                    if (!TextUtils.isEmpty(expectedSha)) {
                        String actualSha = bytesToHex(sha.digest());
                        if (!expectedSha.equalsIgnoreCase(actualSha)) {
                            tmpFile.delete();
                            throw new SecurityException("SHA-256 mismatch");
                        }
                    }
                    if (apkFile.exists()) apkFile.delete();
                    if (!tmpFile.renameTo(apkFile)) {
                        throw new IllegalStateException("Cannot finalize APK file");
                    }
                } finally {
                    activeConn.compareAndSet(conn, null);
                    conn.disconnect();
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

    private static HttpsURLConnection openAllowedHttps(String rawUrl) throws Exception {
        return openAllowedHttps(rawUrl, null);
    }

    private static HttpsURLConnection openAllowedHttps(String rawUrl, String acceptHeader) throws Exception {
        String current = rawUrl;
        for (int i = 0; i <= MAX_REDIRECTS; i++) {
            if (!isAllowedGitHubUrl(current)) {
                throw new SecurityException("Blocked redirect host");
            }
            URL url = new URL(current);
            HttpsURLConnection conn = (HttpsURLConnection) url.openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(10_000);
            conn.setReadTimeout(20_000);
            conn.setRequestProperty("User-Agent", "PixelGram-Android/" + getCurrentVersion());
            if (!TextUtils.isEmpty(acceptHeader)) {
                conn.setRequestProperty("Accept", acceptHeader);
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
