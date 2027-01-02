package org.pixelgram.security;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import org.pixelgram.PixelGramConfig;
import org.pixelgram.plugins.ScamBaseController;
import org.pixelgram.ui.PixelGramSecurityActivity;
import org.pixelgram.ui.PixelGramUiHelper;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.MessageObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Local anti-scam detector for direct chats with non-contacts.
 * Inspects only account flags, registry matches, display name spoofing,
 * and the latest incoming messages already loaded in memory.
 * Zero network requests, zero message text leaves the device.
 */
public final class AntiScamBanner {

    private static final String PREFS_NAME = "pixelgram_antiscam";
    private static final String KEY_DISMISSED = "dismissed_user_ids";

    private static final String[] CODE_PHRASES = {
            "код из смс", "код из sms", "код из телеграм", "код из telegram",
            "код от телеграм", "код от telegram", "код подтверждения", "продиктуй код",
            "пришли код", "скинь код", "назови код", "подтверди вход", "подтверждение входа",
            "облачный пароль", "пароль от аккаунта", "двухфакторн", "sms код", "смс код",
            "login code", "verification code", "2fa code", "confirm login"
    };

    private static final String[] GIVEAWAY_PHRASES = {
            "проголосуй за", "нужен твой голос", "поддержи в голосовании", "голосование за племян",
            "голосование за доч", "голосование за сестр", "забери подарок", "получи подарок",
            "подарил telegram premium", "бесплатный premium", "бесплатно premium",
            "бесплатные звезды", "бесплатно звезды", "выиграл в розыгрыше", "перейди по ссылке чтобы получить",
            "vote for my", "free telegram premium", "free stars", "you won a giveaway"
    };

    private static final String[] AUTHORITY_PHRASES = {
            "безопасный счет", "переведите деньги на", "перевод на безопасн",
            "аккаунт будет удален", "аккаунт заблокир", "аккаунт будет заблокир",
            "ваш аккаунт взломан", "обнаружен подозрительный вход",
            "проверка службы безопасности", "сотрудник мвд", "сотрудник фсб", "сотрудник цб",
            "account will be deleted", "account will be suspended", "suspicious login detected"
    };

    private static final String[] DECOY_MEDIA_WORDS = {
            "фото", "фотки", "видео", "посмотри", "это ты", "узнаешь", "архив",
            "скрины", "чек", "прайс", "photo", "video", "is this you", "check this"
    };

    private static final String[] IMPERSONATION_WORDS = {
            "telegram", "телеграм", "support", "поддержк", "служба безопасн",
            "администратор telegram", "администрация telegram", "moderation", "модераци", "security"
    };

    private static final String[] RISKY_DOC_EXT = {
            ".apk", ".xapk", ".apks", ".apkm", ".exe", ".msi", ".bat", ".cmd", ".ps1", ".scr", ".vbs", ".jar"
    };

    private static Set<String> dismissedCache;

    private AntiScamBanner() {
    }

    public static final class Warning {
        public final boolean critical;
        public final String shortLabel;
        public final List<String> reasons;

        Warning(boolean critical, String shortLabel, List<String> reasons) {
            this.critical = critical;
            this.shortLabel = shortLabel;
            this.reasons = reasons;
        }
    }

    private static synchronized Set<String> getDismissed() {
        if (dismissedCache != null) {
            return dismissedCache;
        }
        dismissedCache = new HashSet<>();
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx != null) {
            SharedPreferences p = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            Set<String> stored = p.getStringSet(KEY_DISMISSED, null);
            if (stored != null) {
                dismissedCache.addAll(stored);
            }
        }
        return dismissedCache;
    }

    public static synchronized void dismissForUser(long userId) {
        if (userId <= 0) return;
        Set<String> set = getDismissed();
        set.add(String.valueOf(userId));
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx != null) {
            ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putStringSet(KEY_DISMISSED, new HashSet<>(set))
                    .apply();
        }
    }

    private static synchronized boolean isDismissed(long userId) {
        return getDismissed().contains(String.valueOf(userId));
    }

    public static Warning evaluate(int account, org.telegram.tlgen.TLGen_User user, org.telegram.tlgen.TLGen_Chat chat, TLRPC.EncryptedChat encryptedChat, List<MessageObject> messages) {
        if (!PixelGramConfig.antiScamBannerEnabled || user == null || chat != null || encryptedChat != null) {
            return null;
        }
        if (user.self || user.verified || user.id <= 0 || user.id == 777000L || user.id == 42777L) {
            return null;
        }
        if (isDismissed(user.id)) {
            return null;
        }

        boolean ru = PixelGramUiHelper.isRu();
        boolean isContact = user.contact || ContactsController.getInstance(account).contactsDict.get(user.id) != null;

        boolean critical = false;
        String headline = null;
        List<String> reasons = new ArrayList<>();

        // Always flag Telegram's native scam/fake or open scam-registry matches even for contacts
        if (user.scam || user.fake) {
            critical = true;
            headline = org.pixelgram.ui.PixelGramI18n.tr("аккаунт помечен Telegram (SCAM/FAKE)", "account flagged by Telegram (SCAM/FAKE)");
            reasons.add(org.pixelgram.ui.PixelGramI18n.tr("Официальный флаг Telegram: этот аккаунт помечен как мошеннический или поддельный.", "Official Telegram flag marks this account as scam or fake."));
        }
        String regMatch = ScamBaseController.getMatchSummary(user.id);
        if (regMatch != null) {
            critical = true;
            if (headline == null) {
                headline = ru ? ("найден в скам-базе (" + regMatch + ")") : ("listed in scam base (" + regMatch + ")");
            }
            reasons.add(ru
                    ? ("ID пользователя найден в открытой скам-базе: " + regMatch + ".")
                    : ("User ID found in public scam registry: " + regMatch + "."));
        }

        // Pattern & impersonation checks only run for non-contacts to avoid false alarms with friends
        if (!isContact) {
            String displayName = ((user.first_name != null ? user.first_name : "") + " "
                    + (user.last_name != null ? user.last_name : "")).trim();
            String normName = normalize(displayName);
            boolean mixedHomoglyph = hasMixedCyrillicAndLatinInWord(displayName);
            boolean claimsSupport = containsAny(normName, IMPERSONATION_WORDS);
            if (claimsSupport && (!user.bot || mixedHomoglyph)) {
                critical = true;
                if (headline == null) {
                    headline = org.pixelgram.ui.PixelGramI18n.tr("возможная подмена поддержки/Telegram", "possible Telegram/support impersonation");
                }
                reasons.add(org.pixelgram.ui.PixelGramI18n.tr("Имя похоже на службу поддержки или официальный Telegram, но синей галочки верификации нет.", "Display name mimics official Telegram/support without verification badge."));
            } else if (mixedHomoglyph) {
                if (headline == null) {
                    headline = org.pixelgram.ui.PixelGramI18n.tr("подмена букв в имени", "mixed-script lookalike name");
                }
                reasons.add(org.pixelgram.ui.PixelGramI18n.tr("В одном слове имени смешаны кириллица и латиница — так маскируются под чужой аккаунт.", "Name mixes Cyrillic and Latin characters in a single word (impersonation trick)."));
            }

            if (messages != null && !messages.isEmpty()) {
                boolean hitCode = false;
                boolean hitGiveaway = false;
                boolean hitAuthority = false;
                boolean hitFakeMediaApk = false;
                int checked = 0;
                for (int i = 0; i < messages.size() && checked < 25; i++) {
                    MessageObject m = messages.get(i);
                    if (m == null || m.isOut()) continue;
                    checked++;
                    CharSequence textCs = !TextUtils.isEmpty(m.messageText) ? m.messageText : m.caption;
                    String text = textCs != null ? normalize(textCs.toString()) : "";
                    if (!hitCode && containsAny(text, CODE_PHRASES)) {
                        hitCode = true;
                        critical = true;
                        if (headline == null) headline = org.pixelgram.ui.PixelGramI18n.tr("похоже на запрос кода входа", "login/2FA code phishing");
                        reasons.add(org.pixelgram.ui.PixelGramI18n.tr("В сообщениях упоминается код из SMS/Telegram, 2FA или подтверждение входа. Никому не передавайте коды!", "Incoming messages ask for login/SMS/2FA codes. Never share codes!"));
                    }
                    if (!hitAuthority && containsAny(text, AUTHORITY_PHRASES)) {
                        hitAuthority = true;
                        critical = true;
                        if (headline == null) headline = org.pixelgram.ui.PixelGramI18n.tr("признаки схемы «поддержка / безопасный счёт»", "impersonation / threat scam");
                        reasons.add(org.pixelgram.ui.PixelGramI18n.tr("В сообщениях есть угрозы блокировки аккаунта, просьба перевода или ссылки на «службу безопасности».", "Messages contain account-ban threats or security-service pressure."));
                    }
                    if (!hitGiveaway && containsAny(text, GIVEAWAY_PHRASES)) {
                        hitGiveaway = true;
                        if (headline == null) headline = org.pixelgram.ui.PixelGramI18n.tr("похоже на фейковое голосование / подарок", "possible phishing vote / giveaway");
                        reasons.add(org.pixelgram.ui.PixelGramI18n.tr("Встречается призыв проголосовать, забрать подарок или получить бесплатный Premium/Stars — частая схема фишинга.", "Messages match common vote/giveaway phishing lures."));
                    }
                    if (!hitFakeMediaApk && m.getDocument() != null) {
                        String dn = m.getDocumentName() != null ? m.getDocumentName().toLowerCase(Locale.US) : "";
                        boolean riskyDoc = false;
                        for (String e : RISKY_DOC_EXT) {
                            if (dn.endsWith(e)) {
                                riskyDoc = true;
                                break;
                            }
                        }
                        if (riskyDoc && (containsAny(text, DECOY_MEDIA_WORDS) || containsAny(normalize(dn), DECOY_MEDIA_WORDS))) {
                            hitFakeMediaApk = true;
                            critical = true;
                            if (headline == null) headline = org.pixelgram.ui.PixelGramI18n.tr("опасный файл под видом фото/видео", "risky file disguised as media");
                            reasons.add(ru
                                    ? ("Прислан исполняемый файл («" + dn + "») под видом фото, видео или чека — так распространяют трояны.")
                                    : ("Executable file (" + dn + ") disguised as photo/video/receipt."));
                        }
                    }
                }
            }
        }

        if (reasons.isEmpty()) {
            return null;
        }
        String label = ru
                ? ("⚠ Антискам: " + headline + " · Нажмите")
                : ("⚠ Anti-scam: " + headline + " · Tap for info");
        return new Warning(critical, label, reasons);
    }

    public static void showDetailsDialog(BaseFragment fragment, long userId, Warning warning) {
        if (fragment == null || warning == null) return;
        Activity activity = fragment.getParentActivity();
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        boolean ru = PixelGramUiHelper.isRu();
        StringBuilder sb = new StringBuilder();
        for (String r : warning.reasons) {
            sb.append("• ").append(r).append("\n");
        }
        sb.append("\n").append(org.pixelgram.ui.PixelGramI18n.tr("Анализ выполнен полностью локально на вашем устройстве — переписка никуда не отправляется.\n\n💡 Эту проверку можно отключить в Настройки PixelGram → Браузер и защита.", "Analysis runs completely offline on your device — no messages leave your phone.\n\n💡 You can disable this check in PixelGram Settings → Browser & Security."));

        new AlertDialog.Builder(activity)
                .setTitle(warning.critical
                        ? (org.pixelgram.ui.PixelGramI18n.tr("🚨 Осторожно: признаки мошенничества", "🚨 High scam risk"))
                        : (org.pixelgram.ui.PixelGramI18n.tr("⚠ Подозрительная активность", "⚠ Suspicious activity")))
                .setMessage(sb.toString().trim())
                .setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Понятно", "Got it"), null)
                .setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Скрыть здесь", "Hide for chat"), (d, w) -> {
                    dismissForUser(userId);
                    if (fragment instanceof org.telegram.ui.ChatActivity) {
                        ((org.telegram.ui.ChatActivity) fragment).updateTopPanel(true);
                    }
                })
                .setNeutralButton(org.pixelgram.ui.PixelGramI18n.tr("Настройки", "Settings"), (d, w) ->
                        fragment.presentFragment(new PixelGramSecurityActivity()))
                .show();
    }

    private static String normalize(String input) {
        if (TextUtils.isEmpty(input)) return "";
        StringBuilder sb = new StringBuilder(input.length());
        boolean lastSpace = false;
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if ((c >= '\u200B' && c <= '\u200F') || c == '\u2060' || c == '\uFEFF') {
                continue;
            }
            c = Character.toLowerCase(c);
            if (c == 'ё') c = 'е';
            if (Character.isWhitespace(c)) {
                if (!lastSpace) {
                    sb.append(' ');
                    lastSpace = true;
                }
            } else {
                sb.append(c);
                lastSpace = false;
            }
        }
        return sb.toString().trim();
    }

    private static boolean containsAny(String haystack, String[] needles) {
        if (TextUtils.isEmpty(haystack)) return false;
        for (String n : needles) {
            if (haystack.contains(n)) return true;
        }
        return false;
    }

    private static boolean hasMixedCyrillicAndLatinInWord(String text) {
        if (TextUtils.isEmpty(text)) return false;
        String[] words = text.split("\\s+");
        for (String w : words) {
            boolean hasCyr = false;
            boolean hasLat = false;
            for (int i = 0; i < w.length(); i++) {
                char c = w.charAt(i);
                if ((c >= 'А' && c <= 'я') || c == 'Ё' || c == 'ё') hasCyr = true;
                else if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) hasLat = true;
                if (hasCyr && hasLat) return true;
            }
        }
        return false;
    }
}
