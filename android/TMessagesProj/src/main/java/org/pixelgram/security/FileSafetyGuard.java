package org.pixelgram.security;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.text.TextUtils;

import org.pixelgram.PixelGramConfig;
import org.pixelgram.ui.PixelGramUiHelper;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.browser.Browser;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Local file safety & lightweight antivirus guard for PixelGram.
 * Performs fast offline inspection before downloading or opening risky/spoofed files:
 * - dangerous executable/installer/script extensions (APK/EXE/BAT/PS1/SCR/...)
 * - BiDi/RTL override spoofing and double-extension tricks (e.g. photo.jpg.apk)
 * - magic-byte mismatch detection (PE/ELF/DEX/ZIP disguised as media/PDF)
 * - ZIP/APK archive contents inspection without extraction (executables inside archive, APK disguised as ZIP)
 * - APK PackageInfo & high-risk permissions analysis (SMS, Accessibility, overlay, install packages, etc.)
 * - local SHA-256 calculation with optional hash-only VirusTotal lookup (no file upload)
 */
public final class FileSafetyGuard {

    private static final long MAX_HASH_BYTES = 150L * 1024L * 1024L;
    private static final int MAX_ZIP_ENTRIES = 4000;
    private static final ThreadLocal<Boolean> BYPASS_OPEN_ONCE = new ThreadLocal<>();

    private static final Set<String> HIGH_RISK_EXT = new HashSet<>(Arrays.asList(
            "apk", "xapk", "apks", "apkm", "aab", "dex", "so",
            "exe", "msi", "msix", "bat", "cmd", "ps1", "psm1",
            "vbs", "vbe", "js", "jse", "wsf", "wsh", "jar",
            "scr", "hta", "lnk", "reg", "com", "pif", "dll",
            "cpl", "sh", "elf", "dmg", "pkg"
    ));

    private static final Set<String> DECOY_EXT = new HashSet<>(Arrays.asList(
            "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "svg",
            "mp4", "mkv", "mov", "avi", "webm", "3gp", "mp3", "wav", "ogg", "m4a", "flac",
            "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "rtf", "csv", "json", "zip", "rar", "7z"
    ));

    private static final Set<String> MEDIA_AND_DOC_EXT = new HashSet<>(Arrays.asList(
            "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif",
            "mp4", "mkv", "mov", "avi", "webm", "3gp",
            "mp3", "wav", "ogg", "m4a", "flac",
            "pdf", "txt", "rtf", "csv"
    ));

    private static final Set<String> ARCHIVE_EXT = new HashSet<>(Arrays.asList(
            "zip", "apk", "xapk", "apks", "apkm", "jar", "aab"
    ));

    private static final Set<String> PLUGIN_EXT = new HashSet<>(Arrays.asList(
            "plugin", "elyx", "eaf"
    ));

    private static final Set<String> ARCHIVE_INNER_DANGER = new HashSet<>(Arrays.asList(
            "apk", "xapk", "apks", "apkm", "exe", "msi", "bat", "cmd", "ps1",
            "vbs", "vbe", "js", "jse", "wsf", "jar", "scr", "hta", "lnk",
            "reg", "com", "pif", "dll", "sh", "elf"
    ));

    private FileSafetyGuard() {
    }

    public static void runBypassingOnce(Runnable action) {
        Boolean prev = BYPASS_OPEN_ONCE.get();
        BYPASS_OPEN_ONCE.set(Boolean.TRUE);
        try {
            action.run();
        } finally {
            if (prev == null) {
                BYPASS_OPEN_ONCE.remove();
            } else {
                BYPASS_OPEN_ONCE.set(prev);
            }
        }
    }

    private static boolean isBypassed() {
        return Boolean.TRUE.equals(BYPASS_OPEN_ONCE.get());
    }

    private static Activity unwrapActivity(Context ctx) {
        Context cur = ctx;
        int depth = 0;
        while (cur instanceof ContextWrapper && depth++ < 12) {
            if (cur instanceof Activity) {
                return (Activity) cur;
            }
            cur = ((ContextWrapper) cur).getBaseContext();
        }
        return null;
    }

    private static boolean hasBidiOverride(String name) {
        if (name == null) return false;
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if ((c >= '\u202A' && c <= '\u202E') || (c >= '\u2066' && c <= '\u2069')) {
                return true;
            }
        }
        return false;
    }

    private static String sanitizeDisplayName(String name) {
        if (TextUtils.isEmpty(name)) return "file";
        StringBuilder sb = new StringBuilder(name.length());
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if ((c >= '\u202A' && c <= '\u202E') || (c >= '\u2066' && c <= '\u2069')) {
                sb.append("[RTL]");
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static String getExtension(String name) {
        if (TextUtils.isEmpty(name)) return "";
        String clean = name.trim();
        int slash = Math.max(clean.lastIndexOf('/'), clean.lastIndexOf('\\'));
        if (slash >= 0) clean = clean.substring(slash + 1);
        int dot = clean.lastIndexOf('.');
        if (dot < 0 || dot == clean.length() - 1) return "";
        return clean.substring(dot + 1).toLowerCase(Locale.US);
    }

    private static String getDoubleExtDecoy(String name, String finalExt) {
        if (TextUtils.isEmpty(name) || !HIGH_RISK_EXT.contains(finalExt)) return null;
        String lower = name.toLowerCase(Locale.US);
        int lastDot = lower.lastIndexOf('.');
        if (lastDot <= 0) return null;
        String base = lower.substring(0, lastDot).trim();
        int prevDot = base.lastIndexOf('.');
        if (prevDot < 0 || prevDot == base.length() - 1) return null;
        String prevExt = base.substring(prevDot + 1).trim();
        if (DECOY_EXT.contains(prevExt)) {
            return prevExt;
        }
        return null;
    }

    private static boolean isMimeClaimingMediaOrDoc(String mime) {
        if (TextUtils.isEmpty(mime)) return false;
        String m = mime.toLowerCase(Locale.US);
        return m.startsWith("image/") || m.startsWith("video/") || m.startsWith("audio/")
                || m.equals("application/pdf") || m.equals("text/plain");
    }

    private static boolean isFromNonContact(int account, MessageObject msg) {
        if (msg == null || msg.isOut()) return false;
        try {
            long senderId = msg.getFromChatId();
            if (senderId > 0) {
                org.telegram.tlgen.TLGen_User u = MessagesController.getInstance(account).getUser(senderId);
                if (u != null && (u.contact || u.self || u.verified)) {
                    return false;
                }
                return ContactsController.getInstance(account).contactsDict.get(senderId) == null;
            }
        } catch (Throwable ignored) {
        }
        return true;
    }

    private static String pickDisplayName(MessageObject msg, File f, String fallbackName) {
        String docName = msg != null ? msg.getDocumentName() : null;
        if (!TextUtils.isEmpty(docName)) return docName;
        if (!TextUtils.isEmpty(fallbackName)) return fallbackName;
        if (f != null) return f.getName();
        return "file";
    }

    /**
     * Checks whether downloading a document should display a pre-download warning dialog.
     * Returns true if intercepted (proceed will be invoked only if user confirms).
     */
    public static boolean maybeWarnBeforeDownload(Context context, int account, MessageObject msg, Runnable proceed) {
        if (!PixelGramConfig.fileShieldEnabled || msg == null || msg.isOut() || proceed == null) {
            return false;
        }
        Activity activity = unwrapActivity(context);
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return false;
        }
        String name = pickDisplayName(msg, null, msg.getFileName());
        String ext = getExtension(name);
        if (PLUGIN_EXT.contains(ext)) {
            return false; // handled by plugin install analyzer
        }
        String mime = msg.getMimeType();
        boolean isApkMime = mime != null && mime.toLowerCase(Locale.US).contains("android.package-archive");
        boolean bidi = hasBidiOverride(name);
        String decoy = getDoubleExtDecoy(name, ext);
        boolean dangerousExt = HIGH_RISK_EXT.contains(ext) || isApkMime;
        boolean mimeMismatch = (dangerousExt && isMimeClaimingMediaOrDoc(mime));

        if (!bidi && decoy == null && !dangerousExt && !mimeMismatch) {
            return false;
        }

        boolean ru = PixelGramUiHelper.isRu();
        boolean nonContact = isFromNonContact(account, msg);
        List<String> reasons = new ArrayList<>();
        if (bidi) {
            reasons.add(org.pixelgram.ui.PixelGramI18n.tr("В имени файла скрыты символы переворота текста (RTL) — так часто маскируют вирус под фото или видео.", "Filename contains hidden RTL override characters often used to spoof extensions."));
        }
        if (decoy != null) {
            reasons.add(ru
                    ? ("Двойное расширение: файл притворяется «." + decoy + "», но на самом деле это «." + ext + "».")
                    : ("Double extension: disguised as ." + decoy + " while actually ." + ext + "."));
        }
        if (mimeMismatch) {
            reasons.add(org.pixelgram.ui.PixelGramI18n.tr("Тип файла (MIME) не совпадает с его расширением.", "File MIME type does not match its extension."));
        }
        if (isApkMime || "apk".equals(ext) || "xapk".equals(ext) || "apks".equals(ext) || "apkm".equals(ext)) {
            reasons.add(org.pixelgram.ui.PixelGramI18n.tr("Установочный пакет Android — может получить доступ к SMS, кодам и данным.", "Android installer package — can request sensitive permissions."));
        } else if (dangerousExt) {
            reasons.add(ru
                    ? ("Исполняемый файл или скрипт («." + ext + "»).")
                    : ("Executable or script file (." + ext + ")."));
        }
        if (nonContact) {
            reasons.add(org.pixelgram.ui.PixelGramI18n.tr("Отправителя нет в ваших контактах.", "Sender is not in your contacts."));
        }

        StringBuilder body = new StringBuilder();
        body.append(org.pixelgram.ui.PixelGramI18n.tr("Файл: ", "File: ")).append(sanitizeDisplayName(name)).append("\n");
        if (msg.getSize() > 0) {
            body.append(org.pixelgram.ui.PixelGramI18n.tr("Размер: ", "Size: ")).append(AndroidUtilities.formatFileSize(msg.getSize())).append("\n");
        }
        body.append("\n").append(org.pixelgram.ui.PixelGramI18n.tr("Причины предупреждения:", "Reasons:"));
        for (String r : reasons) {
            body.append("\n• ").append(r);
        }
        body.append("\n\n").append(org.pixelgram.ui.PixelGramI18n.tr("💡 После скачивания файл дополнительно проверится перед открытием (формат, архив, разрешения APK и SHA-256).\nОтключить защиту можно в Настройки PixelGram → Браузер и защита.", "💡 After download, PixelGram will also scan the file before opening.\nYou can disable this in PixelGram Settings → Browser & Security."));

        new AlertDialog.Builder(activity)
                .setTitle(org.pixelgram.ui.PixelGramI18n.tr("⚠ Подозрительный файл", "⚠ Suspicious file"))
                .setMessage(body.toString())
                .setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Отмена", "Cancel"), null)
                .setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Скачать всё равно", "Download anyway"), (d, w) -> proceed.run())
                .show();
        return true;
    }

    private static final class ScanReport {
        boolean suspicious;
        boolean critical;
        String displayName;
        String sha256;
        String detectedKind;
        String apkPackage;
        String apkVersion;
        final List<String> reasons = new ArrayList<>();
        final List<String> dangerousPerms = new ArrayList<>();
        final List<String> innerRisks = new ArrayList<>();
    }

    /**
     * Checks a local file before opening. Returns true if intercepted (async scan + warning if risky).
     * For ordinary safe media/docs with matching magic bytes, returns false immediately with negligible overhead.
     */
    public static boolean maybeScanBeforeOpen(Activity activity, File file, String fileName, String mimeType, Runnable openAction) {
        if (!PixelGramConfig.fileShieldEnabled || isBypassed() || file == null || !file.exists() || !file.isFile() || openAction == null) {
            return false;
        }
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return false;
        }
        String name = !TextUtils.isEmpty(fileName) ? fileName : file.getName();
        String ext = getExtension(name);
        if (PLUGIN_EXT.contains(ext) || "attheme".equals(ext)) {
            return false;
        }

        boolean ru = PixelGramUiHelper.isRu();
        boolean bidi = hasBidiOverride(name);
        String decoy = getDoubleExtDecoy(name, ext);
        boolean riskyExt = HIGH_RISK_EXT.contains(ext)
                || (mimeType != null && mimeType.toLowerCase(Locale.US).contains("android.package-archive"));
        boolean isArchive = ARCHIVE_EXT.contains(ext);
        String magic = readMagicKind(file);
        boolean magicSpoof = isMagicSpoofed(ext, magic, mimeType);

        // Fast path: ordinary files with matching header and no suspicious filename traits
        if (!bidi && decoy == null && !riskyExt && !isArchive && !magicSpoof) {
            return false;
        }

        final long size = file.length();
        final AlertDialog[] progressHolder = new AlertDialog[1];
        if (size > 3L * 1024L * 1024L) {
            try {
                AlertDialog pd = new AlertDialog(activity, AlertDialog.ALERT_TYPE_SPINNER);
                pd.setCanCancel(false);
                pd.setMessage(org.pixelgram.ui.PixelGramI18n.tr("Проверка файла...", "Scanning file..."));
                pd.show();
                progressHolder[0] = pd;
            } catch (Throwable ignored) {
            }
        }

        Utilities.globalQueue.postRunnable(() -> {
            ScanReport report = buildReport(file, name, ext, mimeType, bidi, decoy, riskyExt, isArchive, magic, magicSpoof, ru);
            AndroidUtilities.runOnUIThread(() -> {
                if (progressHolder[0] != null) {
                    try {
                        progressHolder[0].dismiss();
                    } catch (Throwable ignored) {
                    }
                }
                if (activity.isFinishing() || activity.isDestroyed()) {
                    return;
                }
                if (!report.suspicious) {
                    runBypassingOnce(openAction);
                    return;
                }
                showScanWarningDialog(activity, report, ru, openAction);
            });
        });
        return true;
    }

    private static String readMagicKind(File file) {
        byte[] buf = new byte[16];
        int n;
        try (FileInputStream fis = new FileInputStream(file)) {
            n = fis.read(buf);
        } catch (Throwable t) {
            return null;
        }
        if (n < 4) return null;
        if (buf[0] == 'M' && buf[1] == 'Z') return "PE_EXE";
        if (buf[0] == 0x7F && buf[1] == 'E' && buf[2] == 'L' && buf[3] == 'F') return "ELF";
        if (buf[0] == 'd' && buf[1] == 'e' && buf[2] == 'x' && buf[3] == '\n') return "DEX";
        if (buf[0] == 'P' && buf[1] == 'K' && buf[2] == 0x03 && buf[3] == 0x04) return "ZIP";
        if (buf[0] == '%' && buf[1] == 'P' && buf[2] == 'D' && buf[3] == 'F') return "PDF";
        if (buf[0] == (byte) 0xFF && buf[1] == (byte) 0xD8 && buf[2] == (byte) 0xFF) return "JPEG";
        if (buf[0] == (byte) 0x89 && buf[1] == 'P' && buf[2] == 'N' && buf[3] == 'G') return "PNG";
        if (buf[0] == 'G' && buf[1] == 'I' && buf[2] == 'F' && buf[3] == '8') return "GIF";
        if (buf[0] == '#' && buf[1] == '!') return "SCRIPT";
        return null;
    }

    private static boolean isMagicSpoofed(String ext, String magic, String mimeType) {
        if (magic == null) return false;
        if ("PE_EXE".equals(magic) && !Arrays.asList("exe", "dll", "scr", "msi", "sys", "com").contains(ext)) {
            return true;
        }
        if ("ELF".equals(magic) && !Arrays.asList("elf", "so", "bin").contains(ext)) {
            return true;
        }
        if ("DEX".equals(magic) && !"dex".equals(ext)) {
            return true;
        }
        if ("SCRIPT".equals(magic) && MEDIA_AND_DOC_EXT.contains(ext)) {
            return true;
        }
        if ("ZIP".equals(magic) && (MEDIA_AND_DOC_EXT.contains(ext) || isMimeClaimingMediaOrDoc(mimeType))) {
            // Note: docx/xlsx/pptx are ZIPs, not in MEDIA_AND_DOC_EXT
            return true;
        }
        return false;
    }

    private static ScanReport buildReport(File file, String name, String ext, String mimeType,
                                          boolean bidi, String decoy, boolean riskyExt,
                                          boolean isArchive, String magic, boolean magicSpoof,
                                          boolean ru) {
        ScanReport r = new ScanReport();
        r.displayName = sanitizeDisplayName(name);
        r.detectedKind = magic;

        if (bidi) {
            r.suspicious = true;
            r.critical = true;
            r.reasons.add(org.pixelgram.ui.PixelGramI18n.tr("Скрытые RTL-символы в имени файла (подмена расширения).", "Hidden RTL override characters in filename."));
        }
        if (decoy != null) {
            r.suspicious = true;
            r.critical = true;
            r.reasons.add(ru
                    ? ("Двойное расширение: выглядит как «." + decoy + "», реально «." + ext + "».")
                    : ("Double extension: decoy ." + decoy + ", actual ." + ext + "."));
        }
        if (magicSpoof) {
            r.suspicious = true;
            r.critical = true;
            r.reasons.add(ru
                    ? ("Подмена содержимого: по заголовку файл является " + magic + ", хотя расширение «." + ext + "».")
                    : ("Content spoofing: file header is " + magic + " despite ." + ext + " extension."));
        }

        boolean looksLikeApk = "apk".equals(ext) || "xapk".equals(ext) || "apks".equals(ext) || "apkm".equals(ext)
                || (mimeType != null && mimeType.toLowerCase(Locale.US).contains("android.package-archive"));

        // Inspect ZIP / APK structure without extraction
        if (isArchive || "ZIP".equals(magic)) {
            boolean hasManifest = false;
            boolean hasDex = false;
            int entriesCount = 0;
            try (ZipFile zf = new ZipFile(file)) {
                Enumeration<? extends ZipEntry> en = zf.entries();
                while (en.hasMoreElements()) {
                    ZipEntry e = en.nextElement();
                    entriesCount++;
                    if (entriesCount > MAX_ZIP_ENTRIES) {
                        r.suspicious = true;
                        r.reasons.add(ru
                                ? ("В архиве больше " + MAX_ZIP_ENTRIES + " файлов — проверка содержимого ограничена (возможна zip-бомба).")
                                : ("Archive exceeds " + MAX_ZIP_ENTRIES + " entries (possible zip bomb)."));
                        break;
                    }
                    String ename = e.getName();
                    if (TextUtils.isEmpty(ename)) continue;
                    String elow = ename.toLowerCase(Locale.US);
                    if ("androidmanifest.xml".equals(elow)) hasManifest = true;
                    if (elow.endsWith(".dex")) hasDex = true;
                    if (!looksLikeApk && !"jar".equals(ext)) {
                        String innerExt = getExtension(ename);
                        if (ARCHIVE_INNER_DANGER.contains(innerExt) && r.innerRisks.size() < 5) {
                            r.innerRisks.add(ename);
                        }
                    }
                }
            } catch (Throwable ignored) {
            }

            if (hasManifest && hasDex) {
                looksLikeApk = true;
                if (!"apk".equals(ext) && !"xapk".equals(ext) && !"apks".equals(ext) && !"apkm".equals(ext)) {
                    r.suspicious = true;
                    r.critical = true;
                    r.reasons.add(org.pixelgram.ui.PixelGramI18n.tr("Внутри файла обнаружен скрытый APK-пакет (AndroidManifest.xml + classes.dex)!", "Hidden APK package detected inside file!"));
                }
            }
            if (!r.innerRisks.isEmpty()) {
                r.suspicious = true;
                r.reasons.add(org.pixelgram.ui.PixelGramI18n.tr("Внутри архива найдены исполняемые файлы или скрипты.", "Executable files or scripts found inside archive."));
            }
        }

        if (looksLikeApk) {
            r.suspicious = true;
            inspectApkPermissions(file, r, ru);
            if (r.reasons.isEmpty()) {
                r.reasons.add(org.pixelgram.ui.PixelGramI18n.tr("Установочный файл Android (APK) — устанавливай только из доверенных источников.", "Android installer (APK) — only install from trusted sources."));
            }
        } else if (riskyExt) {
            r.suspicious = true;
            r.reasons.add(ru
                    ? ("Исполняемый файл или скрипт («." + ext + "»).")
                    : ("Executable or script file (." + ext + ")."));
        }

        if (r.suspicious && file.length() <= MAX_HASH_BYTES) {
            r.sha256 = computeSha256(file);
        }
        return r;
    }

    private static void inspectApkPermissions(File file, ScanReport r, boolean ru) {
        try {
            PackageManager pm = ApplicationLoader.applicationContext.getPackageManager();
            PackageInfo pi = pm.getPackageArchiveInfo(file.getAbsolutePath(), PackageManager.GET_PERMISSIONS);
            if (pi == null) return;
            r.apkPackage = pi.packageName;
            r.apkVersion = !TextUtils.isEmpty(pi.versionName) ? pi.versionName : String.valueOf(pi.versionCode);
            if (pi.requestedPermissions == null) return;
            for (String p : pi.requestedPermissions) {
                if (p == null) continue;
                switch (p) {
                    case "android.permission.READ_SMS":
                    case "android.permission.RECEIVE_SMS":
                        addUnique(r.dangerousPerms, org.pixelgram.ui.PixelGramI18n.tr("Чтение SMS (коды входа и банков)", "Read SMS (login/bank codes)"));
                        r.critical = true;
                        break;
                    case "android.permission.SEND_SMS":
                        addUnique(r.dangerousPerms, org.pixelgram.ui.PixelGramI18n.tr("Отправка платных SMS", "Send SMS"));
                        r.critical = true;
                        break;
                    case "android.permission.BIND_ACCESSIBILITY_SERVICE":
                        addUnique(r.dangerousPerms, org.pixelgram.ui.PixelGramI18n.tr("Спец. возможности (полный контроль экрана — частый признак трояна)", "Accessibility Service (full screen control)"));
                        r.critical = true;
                        break;
                    case "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE":
                        addUnique(r.dangerousPerms, org.pixelgram.ui.PixelGramI18n.tr("Чтение всех уведомлений и кодов", "Read all notifications"));
                        r.critical = true;
                        break;
                    case "android.permission.REQUEST_INSTALL_PACKAGES":
                        addUnique(r.dangerousPerms, org.pixelgram.ui.PixelGramI18n.tr("Установка других приложений", "Install other apps"));
                        break;
                    case "android.permission.SYSTEM_ALERT_WINDOW":
                        addUnique(r.dangerousPerms, org.pixelgram.ui.PixelGramI18n.tr("Окна поверх других приложений (риск фишинга)", "Draw overlays over other apps"));
                        break;
                    case "android.permission.READ_CALL_LOG":
                    case "android.permission.PROCESS_OUTGOING_CALLS":
                        addUnique(r.dangerousPerms, org.pixelgram.ui.PixelGramI18n.tr("Доступ к журналу звонков", "Access call log"));
                        break;
                    case "android.permission.READ_CONTACTS":
                        addUnique(r.dangerousPerms, org.pixelgram.ui.PixelGramI18n.tr("Чтение списка контактов", "Read contacts"));
                        break;
                    case "android.permission.MANAGE_EXTERNAL_STORAGE":
                        addUnique(r.dangerousPerms, org.pixelgram.ui.PixelGramI18n.tr("Полный доступ ко всем файлам устройства", "Full storage access"));
                        break;
                    case "android.permission.RECEIVE_BOOT_COMPLETED":
                        addUnique(r.dangerousPerms, org.pixelgram.ui.PixelGramI18n.tr("Автозапуск при включении телефона", "Auto-start on boot"));
                        break;
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static void addUnique(List<String> list, String value) {
        if (!list.contains(value)) list.add(value);
    }

    private static String computeSha256(File file) {
        try (InputStream is = new FileInputStream(file)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[65536];
            int n;
            while ((n = is.read(buf)) > 0) {
                md.update(buf, 0, n);
            }
            byte[] digest = md.digest();
            StringBuilder sb = new StringBuilder(64);
            for (byte b : digest) {
                sb.append(String.format(Locale.US, "%02x", b));
            }
            return sb.toString();
        } catch (Throwable t) {
            return null;
        }
    }

    private static void showScanWarningDialog(Activity activity, ScanReport r, boolean ru, Runnable openAction) {
        StringBuilder sb = new StringBuilder();
        sb.append(org.pixelgram.ui.PixelGramI18n.tr("Файл: ", "File: ")).append(r.displayName);
        if (!TextUtils.isEmpty(r.apkPackage)) {
            sb.append("\n").append(org.pixelgram.ui.PixelGramI18n.tr("Пакет: ", "Package: ")).append(r.apkPackage);
            if (!TextUtils.isEmpty(r.apkVersion)) {
                sb.append(" (v").append(r.apkVersion).append(")");
            }
        }
        sb.append("\n\n").append(org.pixelgram.ui.PixelGramI18n.tr("Что обнаружено:", "Findings:"));
        for (String reason : r.reasons) {
            sb.append("\n• ").append(reason);
        }
        if (!r.innerRisks.isEmpty()) {
            sb.append("\n\n").append(org.pixelgram.ui.PixelGramI18n.tr("Опасные файлы внутри архива:", "Risky files inside archive:"));
            for (String inner : r.innerRisks) {
                sb.append("\n• ").append(sanitizeDisplayName(inner));
            }
        }
        if (!r.dangerousPerms.isEmpty()) {
            sb.append("\n\n").append(org.pixelgram.ui.PixelGramI18n.tr("Опасные разрешения APK:", "Sensitive APK permissions:"));
            for (String perm : r.dangerousPerms) {
                sb.append("\n• ").append(perm);
            }
        }
        if (!TextUtils.isEmpty(r.sha256)) {
            sb.append("\n\nSHA-256: ").append(r.sha256.substring(0, 16)).append("…")
                    .append(r.sha256.substring(48));
            sb.append("\n").append(org.pixelgram.ui.PixelGramI18n.tr("Кнопка «VirusTotal» проверит только хэш SHA-256 — сам файл никуда не загружается.", "\"VirusTotal\" opens a SHA-256 hash lookup — your file is never uploaded."));
        }
        sb.append("\n\n").append(org.pixelgram.ui.PixelGramI18n.tr("💡 Подсказка: локальная проверка не заменяет полноценный антивирус. Отключить её можно в Настройки PixelGram → Браузер и защита.", "💡 Tip: you can disable this check in PixelGram Settings → Browser & Security."));

        AlertDialog.Builder b = new AlertDialog.Builder(activity)
                .setTitle(r.critical
                        ? (org.pixelgram.ui.PixelGramI18n.tr("🚨 Высокий риск: файл опасен", "🚨 High risk file"))
                        : (org.pixelgram.ui.PixelGramI18n.tr("⚠ Проверка файла перед открытием", "⚠ File safety check")))
                .setMessage(sb.toString())
                .setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Отмена", "Cancel"), null)
                .setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Открыть всё равно", "Open anyway"), (d, w) -> runBypassingOnce(openAction));

        if (!TextUtils.isEmpty(r.sha256)) {
            final String vtUrl = "https://www.virustotal.com/gui/file/" + r.sha256;
            b.setNeutralButton("VirusTotal", (d, w) -> {
                try {
                    Browser.openUrl(activity, vtUrl);
                } catch (Throwable ignored) {
                }
            });
        }
        b.show();
    }
}
