package org.pixelgram.linkguard;

import android.app.Activity;
import android.content.Context;
import android.net.Uri;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.pixelgram.PixelGramConfig;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.browser.Browser;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.LaunchActivity;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.IDN;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Port of PixelGram Desktop pixelgram_link_guard.cpp.
 * Provides tracking-parameter stripping, shortener expansion, homoglyph/IDN detection,
 * brand typo-squatting Levenshtein checks, LGDB feed matching, RDAP age checks,
 * and an interactive warning dialog before opening suspicious URLs.
 */
public final class LinkGuard {

    private static final int MAX_LGDB_BYTES = 32 * 1024 * 1024;
    private static final String LGDB_FEED_URL = "https://github.com/L0lopop/Link-Guard/releases/download/feeds/full.lgdb";
    private static final String[] LGDB_FEED_URLS = {
            LGDB_FEED_URL,
            "https://gh-proxy.org/https://github.com/L0lopop/Link-Guard/releases/download/feeds/full.lgdb",
            "https://ghfast.top/https://github.com/L0lopop/Link-Guard/releases/download/feeds/full.lgdb",
            "https://ghproxy.net/https://github.com/L0lopop/Link-Guard/releases/download/feeds/full.lgdb"
    };
    private static final ThreadLocal<Boolean> BYPASS_ONCE = new ThreadLocal<>();
    private static final AtomicBoolean INITIALIZED = new AtomicBoolean(false);
    private static final AtomicBoolean UPDATING_DB = new AtomicBoolean(false);
    private static final java.util.concurrent.ExecutorService LINKGUARD_EXEC =
            java.util.concurrent.Executors.newFixedThreadPool(2);

    private static final class PendingAnchor {
        final String url;
        final String text;
        final boolean trustedSource;
        final long atMs;

        PendingAnchor(String url, String text, boolean trustedSource, long atMs) {
            this.url = url;
            this.text = text;
            this.trustedSource = trustedSource;
            this.atMs = atMs;
        }
    }

    private static final java.util.concurrent.atomic.AtomicReference<PendingAnchor> PENDING_ANCHOR =
            new java.util.concurrent.atomic.AtomicReference<>();

    private static volatile LgdbDatabase database = new LgdbDatabase();
    private static volatile long lastDbUpdatedMs = 0L;
    private static volatile String lastUpdateError = "";

    public enum RiskLevel {
        SAFE,
        CAUTION,
        DANGEROUS
    }

    public static final class AnalysisResult {
        public final String url;
        public final String host;
        public final int score;
        public final RiskLevel level;
        public final List<String> reasons;

        public AnalysisResult(String url, String host, int score, RiskLevel level, List<String> reasons) {
            this.url = url;
            this.host = host;
            this.score = Math.min(100, Math.max(0, score));
            this.level = level;
            this.reasons = reasons;
        }
    }

    public interface ProceedCallback {
        void open(Uri finalUri);
    }

    private static final class LgdbDatabase {
        volatile byte[] malwRaw;
        volatile byte[] whitRaw;
        volatile byte[] fr10Raw;
        volatile byte[] fr30Raw;
        final Set<String> platforms = new HashSet<>();
        final Set<String> brands = new HashSet<>();
        final List<String> brandSuffixes = new ArrayList<>();
        final Set<String> riskyTlds = new HashSet<>();
        int totalEntries = 0;

        boolean hasWhitelist(String host) {
            return hashSectionContains(whitRaw, host);
        }

        boolean hasMalicious(String host) {
            return hashSectionContains(malwRaw, host);
        }

        boolean hasFresh10(String host) {
            return hashSectionContains(fr10Raw, host);
        }

        boolean hasFresh30(String host) {
            return hashSectionContains(fr30Raw, host);
        }
    }

    private static final Set<String> TRACKER_PARAMS = new HashSet<>(Arrays.asList(
            "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content",
            "utm_id", "utm_source_platform", "utm_creative_format", "utm_marketing_tactic",
            "fbclid", "gclid", "dclid", "gbraid", "wbraid", "msclkid", "yclid", "ymclid",
            "_openstat", "igshid", "igsh", "si", "ref_src", "ref_url", "mc_cid", "mc_eid",
            "rb_clickid", "wickedid", "twclid", "ttclid", "s_kwcid", "zanpid", "vero_id",
            "__hsfp", "__hssc", "__hstc", "hsCtaTracking", "_ga", "_gl", "oly_anon_id",
            "oly_enc_id", "mkt_tok", "spm", "scm", "aff_id", "click_id"
    ));

    private static final Set<String> TRACKER_AGGRESSIVE_PARAMS = new HashSet<>(Arrays.asList(
            "ref", "referer", "referrer", "ref_src", "ref_url", "si", "spm", "scm",
            "from", "source", "share_source", "share_medium", "share_plat",
            "_branch_match_id", "feature", "trk", "trkcampaign"
    ));

    private static final Set<String> TWO_LEVEL_TLDS = new HashSet<>(Arrays.asList(
            "co.uk", "org.uk", "ac.uk", "gov.uk", "net.uk", "me.uk", "ltd.uk",
            "co.jp", "ac.jp", "ne.jp", "or.jp", "go.jp",
            "com.br", "org.br", "net.br", "com.au", "net.au", "org.au", "edu.au", "gov.au",
            "com.tr", "com.ua", "org.ua", "net.ua", "pp.ua", "in.ua",
            "com.cn", "edu.cn", "net.cn", "org.cn", "gov.cn",
            "co.kr", "co.in", "com.mx", "co.nz", "co.za", "com.sg", "com.hk", "com.tw",
            "com.ar", "com.co", "com.pe", "com.cl", "co.il", "org.il",
            "com.pl", "net.pl", "org.pl", "co.id", "or.id", "com.my", "com.ph", "com.vn",
            "co.th", "com.sa", "com.eg", "com.pk", "com.ng", "com.kz", "org.kz",
            "co.at", "or.at", "com.gr", "com.ro", "com.es", "com.pt",
            "gov.ru", "org.ru", "net.ru", "com.ru", "edu.ru", "ac.ru", "spb.ru", "msk.ru"
    ));

    private static final Set<String> SHORTENERS = new HashSet<>(Arrays.asList(
            "bit.ly", "t.co", "tinyurl.com", "goo.gl", "ow.ly", "is.gd", "buff.ly",
            "adf.ly", "clck.ru", "vk.cc", "cutt.ly", "rb.gy", "shorturl.at", "t.ly",
            "rebrand.ly", "bl.ink", "lnkd.in", "db.tt", "qr.ae", "bit.do", "s.id",
            "tiny.cc", "u.to", "v.gd", "x.co", "yourls.org", "shrtco.de", "qps.ru",
            "clc.to", "gg.gg", "urls.fr", "surl.li", "shorte.st", "short.io",
            "l.ead.me", "dfl.to", "goo.su", "clck.su", "kurl.ru", "shrturi.com", "tlgg.ru"
    ));

    private static final Set<String> DANGEROUS_SCHEMES = new HashSet<>(Arrays.asList(
            "javascript", "vbscript", "data", "file", "ms-msdt", "search-ms", "intent", "content", "android-app"
    ));

    private static final Set<String> DANGEROUS_EXTENSIONS = new HashSet<>(Arrays.asList(
            ".apk", ".xapk", ".apks", ".apkm", ".exe", ".msi", ".bat", ".cmd",
            ".ps1", ".vbs", ".vbe", ".js", ".jse", ".scr", ".pif", ".com",
            ".hta", ".cpl", ".dmg", ".pkg", ".sh", ".jar"
    ));

    private static final Set<String> BUILTIN_RISKY_TLDS = new HashSet<>(Arrays.asList(
            "tk", "ml", "ga", "cf", "gq", "zip", "mov", "icu", "buzz", "top",
            "xyz", "click", "loan", "work", "gq", "rest", "surf", "monster",
            "cam", "cfd", "sbs", "quest", "beauty", "hair", "skin", "makeup"
    ));

    private static final Set<String> BUILTIN_BAIT_WORDS = new HashSet<>(Arrays.asList(
            "login", "signin", "verify", "verification", "wallet", "airdrop", "claim",
            "seed", "phrase", "recovery", "suspend", "suspended", "security", "update",
            "bonus", "nitro", "gift", "free", "prize", "giveaway", "crypto", "support",
            "helpdesk", "web3", "connect-wallet", "telegram-premium", "check-account"
    ));

    private static final List<String> BUILTIN_BRANDS = Arrays.asList(
            "telegram", "telegra", "fragment", "tonkeeper", "google", "gmail", "youtube",
            "apple", "icloud", "microsoft", "office", "live", "outlook", "github",
            "gitlab", "discord", "steam", "steampowered", "steamcommunity", "epicgames",
            "roblox", "paypal", "stripe", "binance", "coinbase", "kraken", "bybit",
            "okx", "metamask", "trustwallet", "phantom", "ledger", "trezor",
            "amazon", "netflix", "spotify", "instagram", "facebook", "whatsapp",
            "tiktok", "twitter", "twitch", "reddit", "linkedin", "dropbox",
            "cloudflare", "sberbank", "tinkoff", "tbank", "alfabank", "vtb",
            "gosuslugi", "yandex", "vkontakte", "avito", "ozon", "wildberries"
    );

    private static final Map<Character, Character> CONFUSABLES = new HashMap<>();
    static {
        // Cyrillic -> Latin
        CONFUSABLES.put('\u0430', 'a'); CONFUSABLES.put('\u0410', 'a');
        CONFUSABLES.put('\u0432', 'b'); CONFUSABLES.put('\u0412', 'b');
        CONFUSABLES.put('\u0435', 'e'); CONFUSABLES.put('\u0415', 'e');
        CONFUSABLES.put('\u0451', 'e'); CONFUSABLES.put('\u0401', 'e');
        CONFUSABLES.put('\u043a', 'k'); CONFUSABLES.put('\u041a', 'k');
        CONFUSABLES.put('\u043c', 'm'); CONFUSABLES.put('\u041c', 'm');
        CONFUSABLES.put('\u043d', 'h'); CONFUSABLES.put('\u041d', 'h');
        CONFUSABLES.put('\u043e', 'o'); CONFUSABLES.put('\u041e', 'o');
        CONFUSABLES.put('\u0440', 'p'); CONFUSABLES.put('\u0420', 'p');
        CONFUSABLES.put('\u0441', 'c'); CONFUSABLES.put('\u0421', 'c');
        CONFUSABLES.put('\u0442', 't'); CONFUSABLES.put('\u0422', 't');
        CONFUSABLES.put('\u0443', 'y'); CONFUSABLES.put('\u0423', 'y');
        CONFUSABLES.put('\u0445', 'x'); CONFUSABLES.put('\u0425', 'x');
        CONFUSABLES.put('\u0456', 'i'); CONFUSABLES.put('\u0406', 'i');
        CONFUSABLES.put('\u0458', 'j'); CONFUSABLES.put('\u0408', 'j');
        CONFUSABLES.put('\u0455', 's'); CONFUSABLES.put('\u0405', 's');
        CONFUSABLES.put('\u0501', 'd'); CONFUSABLES.put('\u051b', 'q');
        CONFUSABLES.put('\u051d', 'w'); CONFUSABLES.put('\u04cf', 'l');
        // Greek -> Latin
        CONFUSABLES.put('\u03b1', 'a'); CONFUSABLES.put('\u03b5', 'e');
        CONFUSABLES.put('\u03bf', 'o'); CONFUSABLES.put('\u03c1', 'p');
        CONFUSABLES.put('\u03c5', 'y'); CONFUSABLES.put('\u03b9', 'i');
        CONFUSABLES.put('\u03ba', 'k'); CONFUSABLES.put('\u03bd', 'v');
        // Leet digits -> Latin
        CONFUSABLES.put('0', 'o');
        CONFUSABLES.put('1', 'l');
        CONFUSABLES.put('3', 'e');
        CONFUSABLES.put('4', 'a');
        CONFUSABLES.put('5', 's');
        CONFUSABLES.put('7', 't');
        CONFUSABLES.put('8', 'b');
    }

    private LinkGuard() {
    }

    public static void init() {
        if (!INITIALIZED.compareAndSet(false, true)) {
            return;
        }
        LINKGUARD_EXEC.execute(() -> {
            loadLocalDatabase();
            if (PixelGramConfig.linkGuardEnabled && PixelGramConfig.linkGuardUseDatabase) {
                long ageMs = System.currentTimeMillis() - lastDbUpdatedMs;
                if (database.totalEntries == 0 || ageMs > 24L * 3600_000L) {
                    updateDatabase(false, null);
                }
            }
        });
    }

    public static void recordPendingClick(String url, CharSequence visibleText, boolean trustedSource) {
        if (TextUtils.isEmpty(url)) {
            return;
        }
        PENDING_ANCHOR.set(new PendingAnchor(
                url,
                visibleText != null ? visibleText.toString().trim() : "",
                trustedSource,
                android.os.SystemClock.uptimeMillis()
        ));
    }

    private static Activity resolveUiActivity(Context context) {
        Activity a = AndroidUtilities.findActivity(context);
        if (a != null && !a.isFinishing()) {
            return a;
        }
        if (LaunchActivity.instance != null && !LaunchActivity.instance.isFinishing()) {
            return LaunchActivity.instance;
        }
        return null;
    }

    public static String cleanOutgoingUrls(String text) {
        if (!PixelGramConfig.linkGuardEnabled || !PixelGramConfig.linkGuardCleanOutgoing || TextUtils.isEmpty(text) || !text.contains("http")) {
            return text;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("https?://[^\\s<>\"']*[^\\s<>\"'.,;:!?)\\]}»]", java.util.regex.Pattern.CASE_INSENSITIVE)
                .matcher(text);
        StringBuffer sb = new StringBuffer();
        boolean changed = false;
        while (m.find()) {
            String raw = m.group(0);
            try {
                Uri cleaned = cleanTrackers(Uri.parse(raw));
                if (cleaned != null && !cleaned.toString().equals(raw)) {
                    PixelGramConfig.addLinkGuardCleaned(1L);
                    changed = true;
                    m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(cleaned.toString()));
                }
            } catch (Throwable ignore) {
            }
        }
        if (!changed) {
            return text;
        }
        m.appendTail(sb);
        PixelGramConfig.save();
        return sb.toString();
    }

    public static String getDatabaseStatusText() {
        int count = database.totalEntries;
        if (count <= 0) {
            if (!TextUtils.isEmpty(lastUpdateError)) {
                return isRu()
                        ? "Ошибка загрузки (" + lastUpdateError + ")"
                        : "Download failed (" + lastUpdateError + ")";
            }
            return isRu() ? "База не загружена (встроенные правила)" : "Not downloaded (built-in rules active)";
        }
        String dateStr = lastDbUpdatedMs > 0
                ? new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(new Date(lastDbUpdatedMs))
                : "—";
        return isRu()
                ? String.format(Locale.US, "Записей: %d (обновлено: %s)", count, dateStr)
                : String.format(Locale.US, "Entries: %d (updated: %s)", count, dateStr);
    }

    private static boolean isSafePublicHost(String host) {
        if (TextUtils.isEmpty(host)) return false;
        String clean = host.trim().toLowerCase(Locale.US);
        while (clean.endsWith(".")) {
            clean = clean.substring(0, clean.length() - 1);
        }
        if (clean.startsWith("[") && clean.endsWith("]")) {
            clean = clean.substring(1, clean.length() - 1);
        }
        if (clean.isEmpty() || "localhost".equals(clean) || clean.endsWith(".localhost")
                || clean.endsWith(".local") || clean.endsWith(".internal") || clean.endsWith(".arpa")) {
            return false;
        }
        try {
            java.net.InetAddress[] addrs = java.net.InetAddress.getAllByName(clean);
            if (addrs == null || addrs.length == 0) return false;
            for (java.net.InetAddress addr : addrs) {
                if (addr.isLoopbackAddress() || addr.isAnyLocalAddress()
                        || addr.isLinkLocalAddress() || addr.isSiteLocalAddress()
                        || addr.isMulticastAddress()) {
                    return false;
                }
                byte[] b = addr.getAddress();
                if (b.length == 4) {
                    int b0 = b[0] & 0xFF;
                    int b1 = b[1] & 0xFF;
                    // 0.0.0.0/8, 100.64.0.0/10 (CGNAT), 169.254.0.0/16, 127.0.0.0/8, 10.0.0.0/8, 172.16.0.0/12, 192.168.0.0/16
                    if (b0 == 0 || b0 == 10 || b0 == 127
                            || (b0 == 100 && b1 >= 64 && b1 <= 127)
                            || (b0 == 169 && b1 == 254)
                            || (b0 == 172 && b1 >= 16 && b1 <= 31)
                            || (b0 == 192 && b1 == 168)) {
                        return false;
                    }
                } else if (b.length == 16) {
                    int b0 = b[0] & 0xFF;
                    // IPv6 ULA fc00::/7
                    if ((b0 & 0xFE) == 0xFC) {
                        return false;
                    }
                }
            }
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    private static HttpURLConnection openFollowingRedirects(String initialUrl) throws Exception {
        return openFollowingRedirects(initialUrl, "application/octet-stream,*/*", 12000, 45000);
    }

    private static HttpURLConnection openFollowingRedirects(String initialUrl, String acceptHeader, int connectTimeoutMs, int readTimeoutMs) throws Exception {
        String current = initialUrl;
        for (int hop = 0; hop < 8; hop++) {
            URL url = new URL(current);
            if (!"https".equalsIgnoreCase(url.getProtocol())) {
                throw new java.io.IOException("Non-HTTPS redirect blocked");
            }
            if (!isSafePublicHost(url.getHost())) {
                throw new java.io.IOException("Unsafe redirect host blocked");
            }
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(connectTimeoutMs);
            conn.setReadTimeout(readTimeoutMs);
            conn.setInstanceFollowRedirects(false);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 PixelGram/1.0");
            conn.setRequestProperty("Accept", acceptHeader != null ? acceptHeader : "*/*");
            conn.setRequestProperty("Accept-Encoding", "identity");
            int code;
            try {
                code = conn.getResponseCode();
            } catch (Throwable e) {
                conn.disconnect();
                throw e;
            }
            if (code == HttpURLConnection.HTTP_MOVED_PERM
                    || code == HttpURLConnection.HTTP_MOVED_TEMP
                    || code == HttpURLConnection.HTTP_SEE_OTHER
                    || code == 307 || code == 308) {
                String location = conn.getHeaderField("Location");
                conn.disconnect();
                if (TextUtils.isEmpty(location)) {
                    throw new java.io.IOException("Redirect without Location (HTTP " + code + ")");
                }
                current = new URL(url, location).toString();
                continue;
            }
            return conn;
        }
        throw new java.io.IOException("Too many redirects");
    }

    public static void updateDatabase(boolean showToast, Runnable onComplete) {
        if (!UPDATING_DB.compareAndSet(false, true)) {
            if (onComplete != null) {
                AndroidUtilities.runOnUIThread(onComplete);
            }
            return;
        }
        LINKGUARD_EXEC.execute(() -> {
            boolean ok = false;
            String errSummary = "";
            try {
                File dir = new File(ApplicationLoader.applicationContext.getFilesDir(), "linkguard");
                if (!dir.exists()) {
                    dir.mkdirs();
                }
                File target = new File(dir, "full.lgdb");
                File tmp = new File(dir, "full.lgdb.tmp");

                for (String feedUrl : LGDB_FEED_URLS) {
                    if (tmp.exists()) {
                        tmp.delete();
                    }
                    HttpURLConnection conn = null;
                    try {
                        conn = openFollowingRedirects(feedUrl);
                        int code = conn.getResponseCode();
                        if (code >= 200 && code < 300) {
                            long contentLen = conn.getContentLengthLong();
                            if (contentLen > MAX_LGDB_BYTES) {
                                errSummary = "LGDB too large";
                            } else {
                                long total = 0;
                                try (InputStream in = new BufferedInputStream(conn.getInputStream());
                                     FileOutputStream out = new FileOutputStream(tmp)) {
                                    byte[] buf = new byte[32768];
                                    int n;
                                    while ((n = in.read(buf)) > 0) {
                                        total += n;
                                        if (total > MAX_LGDB_BYTES) {
                                            throw new java.io.IOException("LGDB exceeds max size");
                                        }
                                        out.write(buf, 0, n);
                                    }
                                }
                                LgdbDatabase parsed = parseLgdbFile(tmp);
                                if (parsed != null && parsed.totalEntries > 0) {
                                    if (target.exists()) {
                                        target.delete();
                                    }
                                    if (tmp.renameTo(target)) {
                                        database = parsed;
                                        lastDbUpdatedMs = target.lastModified();
                                        lastUpdateError = "";
                                        PixelGramConfig.linkGuardDbEntries = parsed.totalEntries;
                                        PixelGramConfig.save();
                                        ok = true;
                                        break;
                                    } else {
                                        errSummary = "file save error";
                                    }
                                } else {
                                    tmp.delete();
                                    errSummary = "invalid LGDB";
                                }
                            }
                        } else {
                            errSummary = "HTTP " + code;
                        }
                    } catch (Throwable e) {
                        FileLog.e(e);
                        String msg = e.getMessage();
                        errSummary = e.getClass().getSimpleName() + (TextUtils.isEmpty(msg) ? "" : ": " + msg);
                        if (errSummary.length() > 48) {
                            errSummary = errSummary.substring(0, 48);
                        }
                    } finally {
                        if (conn != null) {
                            try {
                                conn.disconnect();
                            } catch (Throwable ignore) {
                            }
                        }
                    }
                }
            } catch (Throwable e) {
                FileLog.e(e);
                errSummary = e.getClass().getSimpleName();
            } finally {
                if (!ok && !TextUtils.isEmpty(errSummary)) {
                    lastUpdateError = errSummary;
                }
                UPDATING_DB.set(false);
            }

            final boolean success = ok;
            final String failReason = lastUpdateError;
            AndroidUtilities.runOnUIThread(() -> {
                if (showToast) {
                    String failMsg = isRu()
                            ? (TextUtils.isEmpty(failReason) ? "Не удалось обновить базу LinkGuard" : "Не удалось обновить базу LinkGuard (" + failReason + ")")
                            : (TextUtils.isEmpty(failReason) ? "Failed to update LinkGuard DB" : "Failed to update LinkGuard DB (" + failReason + ")");
                    android.widget.Toast.makeText(
                            ApplicationLoader.applicationContext,
                            success ? (isRu() ? "База LinkGuard обновлена (" + database.totalEntries + ")" : "LinkGuard DB updated (" + database.totalEntries + ")")
                                    : failMsg,
                            android.widget.Toast.LENGTH_SHORT
                    ).show();
                }
                if (onComplete != null) {
                    onComplete.run();
                }
            });
        });
    }

    private static void loadLocalDatabase() {
        try {
            File file = new File(new File(ApplicationLoader.applicationContext.getFilesDir(), "linkguard"), "full.lgdb");
            if (file.exists() && file.length() > 16) {
                LgdbDatabase parsed = parseLgdbFile(file);
                if (parsed != null) {
                    database = parsed;
                    lastDbUpdatedMs = file.lastModified();
                    if (PixelGramConfig.linkGuardDbEntries != parsed.totalEntries) {
                        PixelGramConfig.linkGuardDbEntries = parsed.totalEntries;
                        PixelGramConfig.save();
                    }
                }
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    private static LgdbDatabase parseLgdbFile(File file) {
        if (file == null || !file.isFile() || file.length() > MAX_LGDB_BYTES) {
            return null;
        }
        try (FileInputStream fis = new FileInputStream(file)) {
            byte[] all;
            try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
                byte[] buf = new byte[32768];
                int total = 0;
                int r;
                while ((r = fis.read(buf)) > 0) {
                    total += r;
                    if (total > MAX_LGDB_BYTES) {
                        return null;
                    }
                    baos.write(buf, 0, r);
                }
                all = baos.toByteArray();
            }
            // LGDB v1 format: 10-byte Big-Endian header = "LGDB" + uint8 version(1) + uint32 builtDay + uint8 sectionCount
            if (all.length < 10) return null;
            if (all[0] != 'L' || all[1] != 'G' || all[2] != 'D' || all[3] != 'B') {
                return null;
            }
            int version = all[4] & 0xFF;
            int sectionCount = all[9] & 0xFF;
            if (version != 1 || sectionCount <= 0 || sectionCount > 64) {
                return null;
            }
            ByteBuffer bb = ByteBuffer.wrap(all).order(ByteOrder.BIG_ENDIAN);
            LgdbDatabase db = new LgdbDatabase();
            int offset = 10;
            for (int i = 0; i < sectionCount; i++) {
                if (offset + 8 > all.length) return null;
                String tag = new String(all, offset, 4, StandardCharsets.US_ASCII);
                long lenLong = bb.getInt(offset + 4) & 0xFFFFFFFFL;
                offset += 8;
                if (lenLong > all.length - offset) {
                    return null;
                }
                int len = (int) lenLong;
                if ("MALW".equals(tag) || "WHIT".equals(tag) || "FR10".equals(tag) || "FR30".equals(tag)) {
                    byte[] raw = Arrays.copyOfRange(all, offset, offset + len);
                    if (raw.length >= 11) {
                        int count = Math.max(0, ByteBuffer.wrap(raw).order(ByteOrder.BIG_ENDIAN).getInt(1));
                        db.totalEntries += count;
                    }
                    switch (tag) {
                        case "MALW":
                            db.malwRaw = raw;
                            break;
                        case "WHIT":
                            db.whitRaw = raw;
                            break;
                        case "FR10":
                            db.fr10Raw = raw;
                            break;
                        case "FR30":
                            db.fr30Raw = raw;
                            break;
                    }
                } else {
                    String block = new String(all, offset, len, StandardCharsets.UTF_8);
                    String[] lines = block.split("\n");
                    for (String rawLine : lines) {
                        String s = rawLine.trim().toLowerCase(Locale.US);
                        if (s.isEmpty()) continue;
                        switch (tag) {
                            case "PLAT":
                                db.platforms.add(s);
                                db.totalEntries++;
                                break;
                            case "BRND":
                                db.brands.add(s);
                                db.totalEntries++;
                                break;
                            case "SUFX":
                                db.brandSuffixes.add(s);
                                db.totalEntries++;
                                break;
                            case "TLDR":
                                int sp = s.lastIndexOf(' ');
                                String tld = sp > 0 ? s.substring(0, sp).trim() : s;
                                db.riskyTlds.add(tld.startsWith(".") ? tld.substring(1) : tld);
                                db.totalEntries++;
                                break;
                        }
                    }
                }
                offset += len;
            }
            return db;
        } catch (Throwable e) {
            FileLog.e(e);
            return null;
        }
    }

    private static boolean hashSectionContains(byte[] raw, String host) {
        if (raw == null || raw.length < 11 || TextUtils.isEmpty(host)) {
            return false;
        }
        try {
            ByteBuffer bb = ByteBuffer.wrap(raw).order(ByteOrder.BIG_ENDIAN);
            int bits = raw[0] & 0xFF;
            long count = bb.getInt(1) & 0xFFFFFFFFL;
            int block = bb.getShort(5) & 0xFFFF;
            int indexCount = bb.getInt(7);
            if (count == 0 || indexCount <= 0 || bits <= 0 || bits > 64) {
                return false;
            }
            final int indexAt = 11;
            final long dataAt = indexAt + (long) indexCount * 12L;
            if (dataAt > raw.length) {
                return false;
            }
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(host.toLowerCase(Locale.US).getBytes(StandardCharsets.UTF_8));
            long digestVal = ByteBuffer.wrap(digest, 0, 8).order(ByteOrder.BIG_ENDIAN).getLong();
            long key = bits == 64 ? digestVal : (digestVal >>> (64 - bits));

            int low = 0;
            int high = indexCount;
            while (low < high) {
                int mid = (low + high) >>> 1;
                int spot = indexAt + mid * 12;
                long midVal = bb.getLong(spot);
                if (Long.compareUnsigned(midVal, key) <= 0) {
                    low = mid + 1;
                } else {
                    high = mid;
                }
            }
            if (low == 0) {
                return false;
            }
            int spot = indexAt + (low - 1) * 12;
            long value = bb.getLong(spot);
            int start = bb.getInt(spot + 8);
            if (Long.compareUnsigned(value, key) == 0) {
                return true;
            }
            long posL = dataAt + (start & 0xFFFFFFFFL);
            if (posL < dataAt || posL >= raw.length) {
                return false;
            }
            int pos = (int) posL;
            int seen = 0;
            while (seen < block && pos < raw.length) {
                int shift = 0;
                long delta = 0L;
                while (pos < raw.length) {
                    int b = raw[pos++] & 0xFF;
                    delta |= (long) (b & 0x7F) << shift;
                    if ((b & 0x80) == 0) {
                        break;
                    }
                    shift += 7;
                }
                if (seen > 0) {
                    value += delta;
                    int cmp = Long.compareUnsigned(value, key);
                    if (cmp == 0) {
                        return true;
                    }
                    if (cmp > 0) {
                        return false;
                    }
                }
                seen++;
            }
        } catch (Throwable ignore) {
        }
        return false;
    }

    public static boolean isBypassed() {
        return Boolean.TRUE.equals(BYPASS_ONCE.get());
    }

    private static String stripLeadingHttpScheme(String url) {
        if (url == null) return "";
        String lower = url.toLowerCase(Locale.US);
        if (lower.startsWith("https://")) {
            return url.substring(8);
        }
        if (lower.startsWith("http://")) {
            return url.substring(7);
        }
        return url;
    }

    /**
     * Entry point called from Browser.openUrl().
     * Returns cleaned Uri if Browser can proceed synchronously, or null if LinkGuard
     * took over asynchronously (to expand shorteners or prompt the user).
     */
    public static Uri interceptUrl(Context context, Uri originalUri, ProceedCallback proceedCallback) {
        if (!PixelGramConfig.linkGuardEnabled || originalUri == null) {
            return originalUri;
        }

        Uri uri = originalUri;
        String rawStr = uri.toString();
        String anchor = null;
        boolean trustedSource = false;
        PendingAnchor pending = PENDING_ANCHOR.getAndSet(null);
        if (pending != null && android.os.SystemClock.uptimeMillis() - pending.atMs <= 8000L) {
            String a = stripLeadingHttpScheme(rawStr);
            String b = stripLeadingHttpScheme(pending.url);
            if (rawStr.equals(pending.url) || (!TextUtils.isEmpty(a) && a.equals(b))) {
                anchor = pending.text;
                trustedSource = pending.trustedSource;
            }
        }

        String scheme = uri.getScheme() != null ? uri.getScheme().toLowerCase(Locale.US) : "";
        if (TextUtils.isEmpty(scheme) && (rawStr.toLowerCase(Locale.US).startsWith("www.") || rawStr.contains("."))) {
            uri = Uri.parse("https://" + rawStr);
            scheme = "https";
        }
        boolean internal = Browser.isInternalUri(uri, null);

        int removedTrackers = 0;
        if (PixelGramConfig.linkGuardCleanOnOpen && ("http".equals(scheme) || "https".equals(scheme)) && !internal) {
            int beforeCount = countQueryParams(uri);
            Uri cleaned = cleanTrackers(uri);
            if (!cleaned.equals(uri)) {
                removedTrackers = Math.max(1, beforeCount - countQueryParams(cleaned));
                PixelGramConfig.addLinkGuardCleaned(removedTrackers);
                PixelGramConfig.save();
                uri = cleaned;
            }
        }

        String anchorMismatch = detectAnchorSpoof(anchor, uri);
        if (internal && anchorMismatch == null) {
            return uri;
        }

        if (!"http".equals(scheme) && !"https".equals(scheme) && !DANGEROUS_SCHEMES.contains(scheme)) {
            return uri;
        }

        String host = normalizeHost(uri.getHost());
        String reg = extractRegistrableDomain(host);
        boolean isWhitelisted = !TextUtils.isEmpty(host)
                && (PixelGramConfig.linkGuardWhitelist.contains(host) || PixelGramConfig.linkGuardWhitelist.contains(reg));
        if (isWhitelisted && anchorMismatch == null && !hasDangerousExtension(uri.getPath() != null ? uri.getPath().toLowerCase(Locale.US) : "")) {
            return uri;
        }

        boolean isShortener = isShortenerHost(host);
        if (PixelGramConfig.linkGuardExpandShort && isShortener) {
            showCheckingAndExpand(context, uri, anchor, trustedSource, removedTrackers, proceedCallback);
            return null;
        }

        AnalysisResult result = analyzeInternal(uri, -1, anchorMismatch, isShortener, removedTrackers);
        boolean alwaysMode = PixelGramConfig.linkGuardShowMode >= 1;
        boolean shouldWarn = result.score >= (trustedSource ? 25 : 1);

        if (alwaysMode || shouldWarn) {
            if (resolveUiActivity(context) != null) {
                if (shouldWarn) {
                    PixelGramConfig.incrementLinkGuardWarned();
                    PixelGramConfig.save();
                }
                showWarningDialog(context, uri, uri, result, trustedSource, proceedCallback);
            } else if (shouldWarn) {
                // Fail-closed: never silently open a risky URL when no UI activity is available
                AndroidUtilities.runOnUIThread(() -> android.widget.Toast.makeText(
                        ApplicationLoader.applicationContext,
                        isRu() ? "LinkGuard заблокировал подозрительную ссылку" : "LinkGuard blocked a suspicious link",
                        android.widget.Toast.LENGTH_SHORT
                ).show());
            } else {
                return uri;
            }
            return null;
        }

        if (removedTrackers > 0) {
            final int cleanedN = removedTrackers;
            AndroidUtilities.runOnUIThread(() -> android.widget.Toast.makeText(
                    ApplicationLoader.applicationContext,
                    isRu() ? "Убрано меток слежения: " + cleanedN : "Tracking tags removed: " + cleanedN,
                    android.widget.Toast.LENGTH_SHORT
            ).show());
        }
        return uri;
    }

    private static int countQueryParams(Uri uri) {
        if (uri == null || TextUtils.isEmpty(uri.getQuery())) return 0;
        Set<String> n = uri.getQueryParameterNames();
        return n != null ? n.size() : 0;
    }

    private static String normalizeHost(String host) {
        if (host == null) return "";
        String h = host.trim().toLowerCase(Locale.US);
        while (h.endsWith(".")) {
            h = h.substring(0, h.length() - 1);
        }
        while (h.startsWith("www.")) {
            h = h.substring(4);
        }
        return h;
    }

    private static boolean isShortenerHost(String host) {
        if (TextUtils.isEmpty(host)) return false;
        String h = normalizeHost(host);
        return SHORTENERS.contains(h) || SHORTENERS.contains(extractRegistrableDomain(h));
    }

    private static boolean isTrackerKey(String lower) {
        if (lower.startsWith("utm_") || lower.startsWith("pk_") || lower.startsWith("mtm_")
                || lower.startsWith("piwik_") || lower.startsWith("hsa_")
                || lower.startsWith("at_custom") || lower.startsWith("stm_")
                || lower.startsWith("matomo_") || lower.startsWith("sc_")) {
            return true;
        }
        if (TRACKER_PARAMS.contains(lower)) {
            return true;
        }
        return PixelGramConfig.linkGuardAggressive && TRACKER_AGGRESSIVE_PARAMS.contains(lower);
    }

    public static Uri cleanTrackers(Uri uri) {
        try {
            if (uri == null || TextUtils.isEmpty(uri.getQuery())) {
                return uri;
            }
            Set<String> names = uri.getQueryParameterNames();
            if (names == null || names.isEmpty()) {
                return uri;
            }
            boolean modified = false;
            for (String name : names) {
                if (isTrackerKey(name.toLowerCase(Locale.US))) {
                    modified = true;
                    break;
                }
            }
            if (!modified) {
                return uri;
            }
            Uri.Builder builder = uri.buildUpon().clearQuery();
            for (String name : names) {
                if (isTrackerKey(name.toLowerCase(Locale.US))) {
                    continue;
                }
                List<String> vals = uri.getQueryParameters(name);
                for (String v : vals) {
                    builder.appendQueryParameter(name, v);
                }
            }
            return builder.build();
        } catch (Throwable e) {
            return uri;
        }
    }

    private static void showCheckingAndExpand(Context context, Uri startUri, String anchor, boolean trustedSource, int initialCleaned, ProceedCallback proceedCallback) {
        final AlertDialog[] progressHolder = new AlertDialog[1];
        final AtomicBoolean cancelled = new AtomicBoolean(false);

        Activity activity = resolveUiActivity(context);
        if (activity != null && !activity.isFinishing()) {
            try {
                AlertDialog progress = new AlertDialog(activity, AlertDialog.ALERT_TYPE_SPINNER);
                progress.setTitle("LinkGuard");
                progress.setMessage(isRu() ? "Проверка короткой ссылки..." : "Expanding shortened link...");
                progress.setCanceledOnTouchOutside(true);
                progress.setOnCancelListener(d -> cancelled.set(true));
                progressHolder[0] = progress;
                progress.show();
            } catch (Throwable ignore) {
            }
        }

        LINKGUARD_EXEC.execute(() -> {
            Uri finalUri = expandRedirects(startUri);
            int cleanedTotal = initialCleaned;
            if (PixelGramConfig.linkGuardCleanOnOpen) {
                int before = countQueryParams(finalUri);
                Uri cleaned = cleanTrackers(finalUri);
                if (!cleaned.equals(finalUri)) {
                    int delta = Math.max(1, before - countQueryParams(cleaned));
                    cleanedTotal += delta;
                    PixelGramConfig.addLinkGuardCleaned(delta);
                    PixelGramConfig.save();
                    finalUri = cleaned;
                }
            }
            int rdapDays = -1;
            if (PixelGramConfig.linkGuardCheckAge && finalUri.getHost() != null) {
                rdapDays = fetchRdapAgeDays(finalUri.getHost());
            }
            final Uri resolved = finalUri;
            String anchorMismatch = detectAnchorSpoof(anchor, resolved);
            final AnalysisResult result = analyzeInternal(resolved, rdapDays, anchorMismatch, startUri.equals(resolved), cleanedTotal);

            AndroidUtilities.runOnUIThread(() -> {
                if (progressHolder[0] != null) {
                    try {
                        progressHolder[0].dismiss();
                    } catch (Throwable ignore) {
                    }
                }
                if (cancelled.get()) {
                    return;
                }
                boolean alwaysMode = PixelGramConfig.linkGuardShowMode >= 1;
                boolean shouldWarn = result.score >= (trustedSource ? 25 : 1) || !startUri.toString().equals(resolved.toString());
                if (alwaysMode || shouldWarn) {
                    if (resolveUiActivity(context) != null) {
                        if (result.score > 0) {
                            PixelGramConfig.incrementLinkGuardWarned();
                            PixelGramConfig.save();
                        }
                        showWarningDialog(context, startUri, resolved, result, trustedSource, proceedCallback);
                    } else if (shouldWarn) {
                        android.widget.Toast.makeText(
                                ApplicationLoader.applicationContext,
                                isRu() ? "LinkGuard заблокировал подозрительную ссылку" : "LinkGuard blocked a suspicious link",
                                android.widget.Toast.LENGTH_SHORT
                        ).show();
                    } else {
                        proceedWithBypass(resolved, proceedCallback);
                    }
                } else {
                    proceedWithBypass(resolved, proceedCallback);
                }
            });
        });
    }

    private static Uri expandRedirects(Uri startUri) {
        Uri current = startUri;
        for (int hop = 0; hop < 6; hop++) {
            HttpURLConnection conn = null;
            try {
                String scheme = current.getScheme();
                if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
                    break;
                }
                URL url = new URL(current.toString());
                if (!isSafePublicHost(url.getHost())) {
                    break;
                }
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("HEAD");
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(3500);
                conn.setReadTimeout(3500);
                conn.setRequestProperty("User-Agent", "Mozilla/5.0");
                int code = conn.getResponseCode();
                if (code == HttpURLConnection.HTTP_BAD_METHOD || code == 403 || code == 405) {
                    conn.disconnect();
                    conn = (HttpURLConnection) url.openConnection();
                    conn.setRequestMethod("GET");
                    conn.setInstanceFollowRedirects(false);
                    conn.setConnectTimeout(3500);
                    conn.setReadTimeout(3500);
                    code = conn.getResponseCode();
                }
                if (code >= 300 && code < 400) {
                    String loc = conn.getHeaderField("Location");
                    if (TextUtils.isEmpty(loc)) {
                        break;
                    }
                    Uri next = Uri.parse(loc);
                    if (next.isRelative()) {
                        URL abs = new URL(url, loc);
                        next = Uri.parse(abs.toString());
                    }
                    String ns = next.getScheme() != null ? next.getScheme().toLowerCase(Locale.US) : "";
                    if (!"http".equals(ns) && !"https".equals(ns)) {
                        current = next;
                        break;
                    }
                    current = next;
                } else {
                    break;
                }
            } catch (Throwable e) {
                break;
            } finally {
                if (conn != null) {
                    conn.disconnect();
                }
            }
        }
        return current;
    }

    private static int fetchRdapAgeDays(String host) {
        if (TextUtils.isEmpty(host)) return -1;
        HttpURLConnection conn = null;
        try {
            String domain = extractRegistrableDomain(normalizeHost(host));
            if (TextUtils.isEmpty(domain) || isLocalHost(domain) || isIpAddress(domain)) return -1;
            String ascii = IDN.toASCII(domain).toLowerCase(Locale.US);
            if (!ascii.matches("^[a-z0-9](?:[a-z0-9.-]*[a-z0-9])?$") || !isSafePublicHost(ascii)) return -1;
            conn = openFollowingRedirects("https://rdap.org/domain/" + java.net.URLEncoder.encode(ascii, "UTF-8"),
                    "application/rdap+json, application/json", 3000, 3500);
            if (conn.getResponseCode() != 200) {
                return -1;
            }
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            try (InputStream in = conn.getInputStream()) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0) {
                    int remaining = 65536 - baos.size();
                    if (remaining <= 0) break;
                    baos.write(buf, 0, Math.min(n, remaining));
                }
            }
            JSONObject obj = new JSONObject(baos.toString("UTF-8"));
            JSONArray events = obj.optJSONArray("events");
            if (events != null) {
                for (int i = 0; i < events.length(); i++) {
                    JSONObject ev = events.getJSONObject(i);
                    if ("registration".equalsIgnoreCase(ev.optString("eventAction"))) {
                        String dateStr = ev.optString("eventDate");
                        if (!TextUtils.isEmpty(dateStr) && dateStr.length() >= 10) {
                            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
                            sdf.setTimeZone(TimeZone.getTimeZone("UTC"));
                            Date reg = sdf.parse(dateStr.substring(0, 10));
                            if (reg != null) {
                                long diff = System.currentTimeMillis() - reg.getTime();
                                return (int) Math.max(0L, diff / 86400_000L);
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignore) {
        } finally {
            if (conn != null) conn.disconnect();
        }
        return -1;
    }

    private static String detectAnchorSpoof(String anchorText, Uri uri) {
        if (TextUtils.isEmpty(anchorText) || uri == null || TextUtils.isEmpty(uri.getHost())) {
            return null;
        }
        String cleaned = anchorText.replaceAll("[\\u00A0\\u200B-\\u200F\\u202A-\\u202E\\u2060\\uFEFF]", " ").trim();
        String candidate = cleaned.replaceAll("^[<(\\[\"«']+|[>),\\]\"»'.:;!?]+$", "").toLowerCase(Locale.US);
        if (candidate.startsWith("http://")) candidate = candidate.substring(7);
        else if (candidate.startsWith("https://")) candidate = candidate.substring(8);
        int cut = candidate.length();
        for (char delim : new char[]{'/', '?', '#'}) {
            int idx = candidate.indexOf(delim);
            if (idx > 0 && idx < cut) cut = idx;
        }
        candidate = candidate.substring(0, cut);
        int at = candidate.lastIndexOf('@');
        if (at >= 0) candidate = candidate.substring(at + 1);
        int colon = candidate.lastIndexOf(':');
        if (colon > 0 && !candidate.startsWith("[")) candidate = candidate.substring(0, colon);
        if (!candidate.contains(".") || candidate.matches(".*\\s.*")) {
            return null;
        }
        String candNorm = normalizeHost(candidate);
        String candTld = getTld(candNorm);
        boolean looksLikeDomainOrIp = isIpAddress(candNorm)
                || (!TextUtils.isEmpty(candTld) && (candTld.matches("^[a-z]{2,24}$") || candTld.matches("^xn--[a-z0-9-]+$")));
        if (!looksLikeDomainOrIp) {
            return null;
        }
        String shownReg = extractRegistrableDomain(candNorm);
        String realReg = extractRegistrableDomain(normalizeHost(uri.getHost()));
        if (!TextUtils.isEmpty(shownReg) && !TextUtils.isEmpty(realReg) && !shownReg.equals(realReg)) {
            return shownReg;
        }
        return null;
    }

    public static AnalysisResult analyze(Uri uri, int rdapDays) {
        return analyzeInternal(uri, rdapDays, null, false, 0);
    }

    private static AnalysisResult analyzeInternal(Uri uri, int rdapDays, String anchorSpoofHost, boolean unresolvedShortener, int removedTrackers) {
        List<String> reasons = new ArrayList<>();
        int score = 0;
        boolean ru = isRu();

        String rawUrl = uri.toString();
        String scheme = uri.getScheme() != null ? uri.getScheme().toLowerCase(Locale.US) : "";
        String host = normalizeHost(uri.getHost());
        String path = uri.getPath() != null ? uri.getPath().toLowerCase(Locale.US) : "";
        String userInfo = uri.getUserInfo();

        LgdbDatabase db = database;

        if (!TextUtils.isEmpty(anchorSpoofHost)) {
            score += 75;
            reasons.add(ru ? "Подмена текста ссылки: подписана как " + anchorSpoofHost + ", а ведёт на " + extractRegistrableDomain(host)
                    : "Anchor text spoof: displayed as " + anchorSpoofHost + ", opens " + extractRegistrableDomain(host));
        }

        if (unresolvedShortener) {
            score += 20;
            reasons.add(org.pixelgram.ui.PixelGramI18n.tr("Сокращённая ссылка — конечный адрес скрыт", "Shortened URL hides final destination"));
        }

        // 1. Dangerous scheme
        if (DANGEROUS_SCHEMES.contains(scheme)) {
            score += 85;
            reasons.add(ru ? "Опасная схема ссылки: " + scheme + ":" : "Dangerous URI scheme: " + scheme + ":");
        }

        // 2. Credential userinfo spoofing (https://telegram.org@evil.com)
        if (!TextUtils.isEmpty(userInfo)) {
            score += 45;
            reasons.add(ru ? "Обнаружена маскировка через @ в адресе (" + userInfo + ")" : "Misleading '@' credential userinfo (" + userInfo + ")");
        }

        // 3. Malicious DB check BEFORE whitelist (so malicious subdomain cannot be masked by whitelisted parent)
        String regDomain = extractRegistrableDomain(host);
        if (!TextUtils.isEmpty(host) && (db.hasMalicious(host) || db.hasMalicious(regDomain))) {
            score += 95;
            reasons.add(org.pixelgram.ui.PixelGramI18n.tr("Домен найден в базе мошеннических сайтов (LGDB)", "Domain listed in LGDB malicious feeds"));
        }

        // 4. Whitelist fast check (only if not malicious)
        if (score == 0 && !TextUtils.isEmpty(host) && (db.hasWhitelist(host) || db.hasWhitelist(regDomain))) {
            if (hasDangerousExtension(path)) {
                score += 45;
                reasons.add(org.pixelgram.ui.PixelGramI18n.tr("Ссылка ведёт на скачивание исполняемого файла (.apk / .exe)", "Link points to an executable/installer file"));
            }
            return new AnalysisResult(rawUrl, host, score, score >= 60 ? RiskLevel.DANGEROUS : score > 0 ? RiskLevel.CAUTION : RiskLevel.SAFE, reasons);
        }

        // 5. Freshly registered domains (LGDB + RDAP)
        if (!TextUtils.isEmpty(host)) {
            if (db.hasFresh10(host) || db.hasFresh10(regDomain)) {
                score += 40;
                reasons.add(org.pixelgram.ui.PixelGramI18n.tr("Домен зарегистрирован менее 10 дней назад", "Freshly registered domain (< 10 days)"));
            } else if (db.hasFresh30(host) || db.hasFresh30(regDomain)) {
                score += 25;
                reasons.add(org.pixelgram.ui.PixelGramI18n.tr("Свежий домен (менее 30 дней)", "Recently registered domain (< 30 days)"));
            }
            if (rdapDays >= 0 && rdapDays <= 30) {
                score += 35;
                reasons.add(ru ? "RDAP: домен создан " + rdapDays + " дн. назад" : "RDAP: domain registered " + rdapDays + " days ago");
            }
        }

        // 6. Executable extension check
        if (hasDangerousExtension(path)) {
            score += 55;
            reasons.add(ru ? "Прямая загрузка файла (" + getExtension(path) + ") — установка ПО, а не сайт"
                    : "Direct download of executable file (" + getExtension(path) + ")");
        }

        // 7. HTTP without TLS
        if ("http".equals(scheme) && !isLocalHost(host)) {
            score += 18;
            reasons.add(org.pixelgram.ui.PixelGramI18n.tr("Небезопасное соединение HTTP без шифрования (TLS)", "Unencrypted HTTP connection (no HTTPS)"));
        }

        // 8. IP address / loopback host
        if (isLocalHost(host)) {
            score += 40;
            reasons.add(org.pixelgram.ui.PixelGramI18n.tr("Ссылка ведёт на локальный адрес устройства (localhost)", "Link points to a local/loopback address"));
        } else if (isIpAddress(host)) {
            score += 40;
            reasons.add(org.pixelgram.ui.PixelGramI18n.tr("Адрес ведёт на прямой IP вместо домена", "Direct IP host instead of domain name"));
        }

        // 9. Punycode / Homoglyph check
        if (!TextUtils.isEmpty(host)) {
            String unicodeHost;
            try {
                unicodeHost = IDN.toUnicode(host);
            } catch (Throwable e) {
                unicodeHost = host;
            }
            boolean hasPunycode = host.contains("xn--");
            boolean hasMixedScripts = hasMixedScripts(unicodeHost);
            if (hasMixedScripts) {
                score += 75;
                reasons.add(ru ? "Омоглиф-атака: смешаны разные алфавиты (" + unicodeHost + ")" : "Homoglyph attack: mixed alphabets detected (" + unicodeHost + ")");
            } else if (hasPunycode) {
                score += 25;
                reasons.add(ru ? "Домен записан в Punycode (IDN): " + unicodeHost : "Uses Punycode (IDN): " + unicodeHost);
            }

            // 10. Risky TLD
            String tld = getTld(host);
            if (!TextUtils.isEmpty(tld) && (BUILTIN_RISKY_TLDS.contains(tld) || db.riskyTlds.contains(tld))) {
                score += 25;
                reasons.add(ru ? "Рискованная доменная зона (." + tld + ")" : "High-risk TLD (." + tld + ")");
            }

            // 11. Brand impersonation / typo-squatting
            String brandHit = detectBrandImpersonation(host, db);
            if (brandHit != null) {
                score += 65;
                reasons.add(ru ? "Возможная подделка бренда: похоже на «" + brandHit + "»" : "Possible brand impersonation: mimics '" + brandHit + "'");
            }
        }

        // 12. Phishing bait words
        int baitHits = 0;
        String lowerFull = (host + path).toLowerCase(Locale.US);
        for (String bait : BUILTIN_BAIT_WORDS) {
            if (lowerFull.contains(bait)) {
                baitHits++;
            }
        }
        if (baitHits >= 2 || (baitHits >= 1 && score > 0)) {
            score += 20;
            reasons.add(org.pixelgram.ui.PixelGramI18n.tr("Подозрительные слова-приманки в адресе", "Phishing bait keywords in URL"));
        }

        if (removedTrackers > 0 && reasons.isEmpty()) {
            reasons.add(ru ? "Очищено меток слежения: " + removedTrackers : "Tracking parameters removed: " + removedTrackers);
        }

        RiskLevel level = score >= 60 ? RiskLevel.DANGEROUS
                : (score >= 20 ? RiskLevel.CAUTION : RiskLevel.SAFE);

        return new AnalysisResult(rawUrl, host, score, level, reasons);
    }

    private static void showWarningDialog(
            Context context,
            Uri originalUri,
            Uri resolvedUri,
            AnalysisResult result,
            boolean trustedSource,
            ProceedCallback proceedCallback
    ) {
        Activity activity = resolveUiActivity(context);
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            try {
                android.widget.Toast.makeText(
                        ApplicationLoader.applicationContext,
                        isRu() ? "LinkGuard: переход заблокирован (нет активного окна)" : "LinkGuard: link blocked (no active window)",
                        android.widget.Toast.LENGTH_SHORT
                ).show();
            } catch (Throwable ignored) {
            }
            return;
        }

        boolean ru = isRu();
        StringBuilder sb = new StringBuilder();
        String shownDomain = extractRegistrableDomain(normalizeHost(resolvedUri.getHost()));
        if (!TextUtils.isEmpty(shownDomain)) {
            sb.append(org.pixelgram.ui.PixelGramI18n.tr("Домен: ", "Domain: ")).append(shownDomain).append("\n");
        }
        boolean expanded = !originalUri.toString().equals(resolvedUri.toString());
        if (expanded) {
            sb.append(org.pixelgram.ui.PixelGramI18n.tr("Конечный адрес: ", "Leads to: ")).append(resolvedUri.toString()).append("\n");
        }
        sb.append(trustedSource
                ? (org.pixelgram.ui.PixelGramI18n.tr("Источник: ваш контакт\n", "Source: trusted contact\n"))
                : (org.pixelgram.ui.PixelGramI18n.tr("Источник: чужой чат / канал\n", "Source: stranger / channel\n")));
        if (result.score > 0) {
            sb.append(org.pixelgram.ui.PixelGramI18n.tr("Оценка риска: ", "Risk score: ")).append(result.score).append("/100\n");
        }
        if (!result.reasons.isEmpty()) {
            sb.append("\n");
            for (String r : result.reasons) {
                sb.append("• ").append(r).append("\n");
            }
        }
        sb.append("\n").append(resolvedUri.toString());

        String title;
        if (result.level == RiskLevel.DANGEROUS) {
            title = org.pixelgram.ui.PixelGramI18n.tr("⛔ Опасная ссылка", "⛔ Dangerous Link");
        } else if (result.score > 0) {
            title = org.pixelgram.ui.PixelGramI18n.tr("⚠️ Подозрительная ссылка", "⚠️ Suspicious Link");
        } else {
            title = org.pixelgram.ui.PixelGramI18n.tr("🔗 Разбор ссылки", "🔗 Link Breakdown");
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle(title);
        builder.setMessage(sb.toString().trim());
        if (result.level == RiskLevel.DANGEROUS) {
            builder.setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Отмена", "Cancel"), null);
            builder.setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Открыть всё равно", "Open anyway"), (d, w) ->
                    proceedWithBypass(resolvedUri, proceedCallback));
        } else {
            builder.setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Открыть", "Open"), (d, w) ->
                    proceedWithBypass(resolvedUri, proceedCallback));
            builder.setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Отмена", "Cancel"), null);
            if (!TextUtils.isEmpty(shownDomain)) {
                builder.setNeutralButton(org.pixelgram.ui.PixelGramI18n.tr("Доверять", "Trust"), (d, w) -> {
                    PixelGramConfig.linkGuardWhitelist.add(shownDomain);
                    PixelGramConfig.save();
                    android.widget.Toast.makeText(
                            ApplicationLoader.applicationContext,
                            ru ? shownDomain + " добавлен в исключения" : shownDomain + " trusted",
                            android.widget.Toast.LENGTH_SHORT
                    ).show();
                    proceedWithBypass(resolvedUri, proceedCallback);
                });
            }
        }

        AlertDialog dialog = builder.create();
        try {
            dialog.show();
            if (result.level == RiskLevel.DANGEROUS) {
                android.view.View negBtn = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
                if (negBtn instanceof android.widget.TextView) {
                    ((android.widget.TextView) negBtn).setTextColor(0xFFE53935);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static void proceedWithBypass(Uri uri, ProceedCallback proceedCallback) {
        BYPASS_ONCE.set(Boolean.TRUE);
        try {
            proceedCallback.open(uri);
        } finally {
            BYPASS_ONCE.remove();
        }
    }

    private static boolean hasDangerousExtension(String path) {
        if (TextUtils.isEmpty(path)) return false;
        for (String ext : DANGEROUS_EXTENSIONS) {
            if (path.endsWith(ext)) return true;
        }
        return false;
    }

    private static String getExtension(String path) {
        int idx = path.lastIndexOf('.');
        return idx >= 0 ? path.substring(idx) : "";
    }

    private static String getTld(String host) {
        int idx = host.lastIndexOf('.');
        return idx >= 0 && idx + 1 < host.length() ? host.substring(idx + 1) : "";
    }

    private static String extractRegistrableDomain(String host) {
        String norm = normalizeHost(host);
        if (TextUtils.isEmpty(norm)) return "";
        if (isIpAddress(norm) || isLocalHost(norm)) return norm;
        String[] parts = norm.split("\\.");
        if (parts.length <= 2) return norm;
        String tail2 = parts[parts.length - 2] + "." + parts[parts.length - 1];
        if (parts.length >= 3 && TWO_LEVEL_TLDS.contains(tail2)) {
            return parts[parts.length - 3] + "." + tail2;
        }
        return tail2;
    }

    private static boolean isLocalHost(String host) {
        if (TextUtils.isEmpty(host)) return false;
        String h = host.toLowerCase(Locale.US);
        return "localhost".equals(h) || h.endsWith(".localhost")
                || "127.0.0.1".equals(h) || h.startsWith("127.")
                || "0.0.0.0".equals(h) || "::1".equals(h) || "[::1]".equals(h);
    }

    private static boolean isIpAddress(String host) {
        if (TextUtils.isEmpty(host)) return false;
        if (host.startsWith("[") && host.endsWith("]")) return true;
        return host.matches("^\\d{1,3}(\\.\\d{1,3}){3}$") || host.matches("^0x[0-9a-f]+$") || host.matches("^\\d+$");
    }

    private static boolean hasMixedScripts(String s) {
        if (TextUtils.isEmpty(s)) return false;
        Character.UnicodeScript firstScript = null;
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            if (!Character.isLetter(cp)) continue;
            Character.UnicodeScript script = Character.UnicodeScript.of(cp);
            if (script == Character.UnicodeScript.COMMON
                    || script == Character.UnicodeScript.INHERITED
                    || script == Character.UnicodeScript.UNKNOWN) {
                continue;
            }
            if (firstScript == null) {
                firstScript = script;
            } else if (firstScript != script) {
                return true;
            }
        }
        return false;
    }

    private static String normalizeSkeleton(String label) {
        StringBuilder sb = new StringBuilder(label.length());
        for (int i = 0; i < label.length(); i++) {
            char c = Character.toLowerCase(label.charAt(i));
            if (c == '-' || c == '_') continue;
            Character rep = CONFUSABLES.get(c);
            sb.append(rep != null ? rep : c);
        }
        return sb.toString();
    }

    private static String detectBrandImpersonation(String host, LgdbDatabase db) {
        String unicode;
        try {
            unicode = IDN.toUnicode(host).toLowerCase(Locale.US);
        } catch (Throwable e) {
            unicode = host;
        }
        String[] labels = unicode.split("\\.");
        String reg = extractRegistrableDomain(unicode);
        String[] regParts = reg.split("\\.");
        if (labels.length < 2 || regParts.length < 2) return null;
        String sld = regParts[0];
        String skeletonSld = normalizeSkeleton(sld);

        List<String> allBrands = new ArrayList<>(BUILTIN_BRANDS);
        allBrands.addAll(db.brands);
        if (hashSectionContains(db.whitRaw, reg) || hashSectionContains(db.whitRaw, host)) {
            return null;
        }
        if (allBrands.contains(sld)) {
            String tld = getTld(reg);
            if ("com".equals(tld) || "org".equals(tld) || "net".equals(tld) || "io".equals(tld)
                    || "ru".equals(tld) || "me".equals(tld) || "dev".equals(tld) || "app".equals(tld)
                    || "co".equals(tld) || "gov".equals(tld) || "edu".equals(tld) || "tv".equals(tld)) {
                return null;
            }
            // Suspicious TLD carrying a known brand SLD (e.g., telegram.xyz, paypal.click)
            return sld;
        }

        int subdomainCount = Math.max(0, labels.length - regParts.length);
        for (String brand : allBrands) {
            if (brand.length() < 4) continue;
            // Confusable match (e.g. te1egram.org or telegгam.org -> matches skeleton 'telegram'!)
            if (skeletonSld.equals(brand) && !sld.equals(brand)) {
                return brand;
            }
            // Subdomain spoofing like telegram.login-verify.com
            for (int i = 0; i < subdomainCount; i++) {
                String subSkel = normalizeSkeleton(labels[i]);
                if (subSkel.equals(brand) || labels[i].contains(brand + "-")) {
                    if (!sld.equals(brand)) {
                        return brand;
                    }
                }
            }
            // Brand + suspicious suffix inside SLD (e.g. telegram-support.com)
            if (sld.contains(brand) && !sld.equals(brand)) {
                for (String bait : BUILTIN_BAIT_WORDS) {
                    if (sld.contains(bait)) {
                        return brand;
                    }
                }
                for (String sufx : db.brandSuffixes) {
                    if (sld.contains(sufx)) {
                        return brand;
                    }
                }
            }
            // Levenshtein distance <= 1 for short, <= 2 for long brands
            if (Math.abs(skeletonSld.length() - brand.length()) <= 2 && brand.length() >= 6) {
                int dist = levenshtein(skeletonSld, brand);
                int threshold = brand.length() >= 8 ? 2 : 1;
                if (dist > 0 && dist <= threshold) {
                    return brand;
                }
            }
        }
        return null;
    }

    private static int levenshtein(String a, String b) {
        int n = a.length();
        int m = b.length();
        int[] prev = new int[m + 1];
        int[] curr = new int[m + 1];
        for (int j = 0; j <= m; j++) prev[j] = j;
        for (int i = 1; i <= n; i++) {
            curr[0] = i;
            for (int j = 1; j <= m; j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                curr[j] = Math.min(Math.min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] tmp = prev;
            prev = curr;
            curr = tmp;
        }
        return prev[m];
    }

    private static boolean isRu() {
        try {
            String lang = LocaleController.getInstance().getCurrentLocale().getLanguage();
            return "ru".equalsIgnoreCase(lang);
        } catch (Throwable e) {
            return "ru".equalsIgnoreCase(Locale.getDefault().getLanguage());
        }
    }
}
