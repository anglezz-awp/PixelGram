package org.pixelgram;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * PixelGram Auto-Reply engine:
 * - Rules evaluated top-to-bottom (first match wins)
 * - Filters: time schedule (supports overnight ranges + days of week),
 *   user filter (all DMs / whitelist / blacklist by @username or numeric ID),
 *   and content filter (any / contains keywords / exact match)
 * - Safety guards: private chats only, skips self/bots/service/outgoing/old (>90s),
 *   dedup by msgId, per-rule cooldown, 3s hard per-peer anti-loop throttle,
 *   and identical-text echo guard.
 */
public final class PixelGramAutoReplyManager {

    private static final String PREFS_NAME = "pixelgram_prefs";
    private static final String KEY_ENABLED = "autoReplyEnabled";
    private static final String KEY_COOLDOWN = "autoReplyCooldownMinutes";
    private static final String KEY_DELAY = "autoReplyDelaySeconds";
    private static final String KEY_IGNORE_BOTS = "autoReplyIgnoreBots";
    private static final String KEY_IGNORE_MUTED = "autoReplyIgnoreMuted";
    private static final String KEY_QUOTE = "autoReplyQuoteMessage";
    private static final String KEY_RULES = "autoReplyRulesJson";

    public static final int USER_MODE_ALL = 0;
    public static final int USER_MODE_ONLY = 1;
    public static final int USER_MODE_EXCEPT = 2;

    public static final int MATCH_MODE_ANY = 0;
    public static final int MATCH_MODE_CONTAINS = 1;
    public static final int MATCH_MODE_EXACT = 2;

    public static final class Rule {
        public String id = "";
        public boolean enabled = true;
        public String name = "";
        public String replyText = "";
        public boolean scheduleEnabled = false;
        public int startMinute = 23 * 60; // 23:00
        public int endMinute = 8 * 60;    // 08:00
        public int daysMask = 127;        // bit 0 = Mon .. bit 6 = Sun
        public int userMode = USER_MODE_ALL;
        public String users = "";
        public int matchMode = MATCH_MODE_ANY;
        public String keywords = "";

        public Rule copy() {
            Rule r = new Rule();
            r.id = id;
            r.enabled = enabled;
            r.name = name;
            r.replyText = replyText;
            r.scheduleEnabled = scheduleEnabled;
            r.startMinute = startMinute;
            r.endMinute = endMinute;
            r.daysMask = daysMask;
            r.userMode = userMode;
            r.users = users;
            r.matchMode = matchMode;
            r.keywords = keywords;
            return r;
        }
    }

    private static volatile boolean loaded = false;
    private static volatile boolean enabled = false;
    private static volatile int cooldownMinutes = 10;
    private static volatile int delaySeconds = 2;
    private static volatile boolean ignoreBots = true;
    private static volatile boolean ignoreMuted = false;
    private static volatile boolean quoteMessage = true;
    private static final List<Rule> rules = new ArrayList<>();

    private static final Set<String> processedMessages = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private static final ConcurrentHashMap<String, Long> lastPeerReplyMs = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Long> lastRuleReplyMs = new ConcurrentHashMap<>();

    private PixelGramAutoReplyManager() {}

    private static SharedPreferences getPrefs() {
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) return null;
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static synchronized void ensureLoaded() {
        if (loaded) return;
        loaded = true;
        SharedPreferences p = getPrefs();
        if (p == null) return;
        enabled = p.getBoolean(KEY_ENABLED, false);
        cooldownMinutes = clamp(p.getInt(KEY_COOLDOWN, 10), 0, 1440);
        delaySeconds = clamp(p.getInt(KEY_DELAY, 2), 0, 60);
        ignoreBots = p.getBoolean(KEY_IGNORE_BOTS, true);
        ignoreMuted = p.getBoolean(KEY_IGNORE_MUTED, false);
        quoteMessage = p.getBoolean(KEY_QUOTE, true);

        rules.clear();
        String raw = p.getString(KEY_RULES, "");
        if (!TextUtils.isEmpty(raw)) {
            try {
                JSONArray arr = new JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    Rule r = new Rule();
                    r.id = o.optString("id", "").trim();
                    if (r.id.isEmpty()) {
                        r.id = System.currentTimeMillis() + "_" + i;
                    }
                    r.enabled = o.optBoolean("enabled", true);
                    r.name = o.optString("name", "");
                    r.replyText = o.optString("replyText", "");
                    r.scheduleEnabled = o.optBoolean("scheduleEnabled", false);
                    r.startMinute = clamp(o.optInt("startMinute", 23 * 60), 0, 1439);
                    r.endMinute = clamp(o.optInt("endMinute", 8 * 60), 0, 1439);
                    r.daysMask = o.optInt("daysMask", 127) & 127;
                    if (r.daysMask == 0) r.daysMask = 127;
                    r.userMode = clamp(o.optInt("userMode", USER_MODE_ALL), 0, 2);
                    r.users = o.optString("users", "");
                    r.matchMode = clamp(o.optInt("matchMode", MATCH_MODE_ANY), 0, 2);
                    r.keywords = o.optString("keywords", "");
                    rules.add(r);
                }
            } catch (Throwable ignored) {}
        }
    }

    public static synchronized void save() {
        ensureLoaded();
        SharedPreferences p = getPrefs();
        if (p == null) return;
        JSONArray arr = new JSONArray();
        for (Rule r : rules) {
            try {
                JSONObject o = new JSONObject();
                o.put("id", r.id);
                o.put("enabled", r.enabled);
                o.put("name", r.name != null ? r.name : "");
                o.put("replyText", r.replyText != null ? r.replyText : "");
                o.put("scheduleEnabled", r.scheduleEnabled);
                o.put("startMinute", clamp(r.startMinute, 0, 1439));
                o.put("endMinute", clamp(r.endMinute, 0, 1439));
                o.put("daysMask", (r.daysMask & 127) == 0 ? 127 : (r.daysMask & 127));
                o.put("userMode", clamp(r.userMode, 0, 2));
                o.put("users", r.users != null ? r.users : "");
                o.put("matchMode", clamp(r.matchMode, 0, 2));
                o.put("keywords", r.keywords != null ? r.keywords : "");
                arr.put(o);
            } catch (Throwable ignored) {}
        }
        p.edit()
                .putBoolean(KEY_ENABLED, enabled)
                .putInt(KEY_COOLDOWN, cooldownMinutes)
                .putInt(KEY_DELAY, delaySeconds)
                .putBoolean(KEY_IGNORE_BOTS, ignoreBots)
                .putBoolean(KEY_IGNORE_MUTED, ignoreMuted)
                .putBoolean(KEY_QUOTE, quoteMessage)
                .putString(KEY_RULES, arr.toString())
                .apply();
    }

    public static boolean isEnabled() { ensureLoaded(); return enabled; }
    public static void setEnabled(boolean v) { ensureLoaded(); enabled = v; save(); }

    public static int getCooldownMinutes() { ensureLoaded(); return cooldownMinutes; }
    public static void setCooldownMinutes(int v) { ensureLoaded(); cooldownMinutes = clamp(v, 0, 1440); save(); }

    public static int getDelaySeconds() { ensureLoaded(); return delaySeconds; }
    public static void setDelaySeconds(int v) { ensureLoaded(); delaySeconds = clamp(v, 0, 60); save(); }

    public static boolean isIgnoreBots() { ensureLoaded(); return ignoreBots; }
    public static void setIgnoreBots(boolean v) { ensureLoaded(); ignoreBots = v; save(); }

    public static boolean isIgnoreMuted() { ensureLoaded(); return ignoreMuted; }
    public static void setIgnoreMuted(boolean v) { ensureLoaded(); ignoreMuted = v; save(); }

    public static boolean isQuoteMessage() { ensureLoaded(); return quoteMessage; }
    public static void setQuoteMessage(boolean v) { ensureLoaded(); quoteMessage = v; save(); }

    public static synchronized List<Rule> getRulesSnapshot() {
        ensureLoaded();
        ArrayList<Rule> copy = new ArrayList<>(rules.size());
        for (Rule r : rules) copy.add(r.copy());
        return copy;
    }

    public static synchronized int getActiveRuleCount() {
        ensureLoaded();
        int c = 0;
        for (Rule r : rules) {
            if (r.enabled && r.replyText != null && !r.replyText.trim().isEmpty()) {
                c++;
            }
        }
        return c;
    }

    public static synchronized void addOrUpdateRule(Rule rule, int editIndex) {
        ensureLoaded();
        if (rule.id == null || rule.id.trim().isEmpty()) {
            rule.id = System.currentTimeMillis() + "_" + rules.size();
        }
        if (editIndex >= 0 && editIndex < rules.size()) {
            rules.set(editIndex, rule.copy());
        } else {
            rules.add(rule.copy());
        }
        save();
    }

    public static synchronized void deleteRule(int index) {
        ensureLoaded();
        if (index >= 0 && index < rules.size()) {
            rules.remove(index);
            save();
        }
    }

    public static synchronized void toggleRule(int index, boolean on) {
        ensureLoaded();
        if (index >= 0 && index < rules.size()) {
            rules.get(index).enabled = on;
            save();
        }
    }

    public static String formatTime(int minuteOfDay) {
        int m = clamp(minuteOfDay, 0, 1439);
        return String.format(Locale.US, "%02d:%02d", m / 60, m % 60);
    }

    public static String formatDays(int daysMask, boolean ru) {
        int mask = (daysMask & 127) == 0 ? 127 : (daysMask & 127);
        if (mask == 127) return org.pixelgram.ui.PixelGramI18n.tr("Каждый день", "Every day");
        if (mask == 31) return org.pixelgram.ui.PixelGramI18n.tr("Будни (Пн–Пт)", "Weekdays (Mon–Fri)");
        if (mask == 96) return org.pixelgram.ui.PixelGramI18n.tr("Выходные (Сб–Вс)", "Weekends (Sat–Sun)");
        String[] names = ru
                ? new String[]{"Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс"}
                : new String[]{"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 7; i++) {
            if ((mask & (1 << i)) != 0) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(names[i]);
            }
        }
        return sb.toString();
    }

    public static String formatRuleSummary(Rule rule, boolean ru) {
        StringBuilder sb = new StringBuilder();
        if (rule.scheduleEnabled) {
            sb.append(formatTime(rule.startMinute)).append("–").append(formatTime(rule.endMinute));
            if ((rule.daysMask & 127) != 127) {
                sb.append(" (").append(formatDays(rule.daysMask, ru)).append(")");
            }
        } else {
            sb.append(org.pixelgram.ui.PixelGramI18n.tr("Всегда", "Always"));
        }
        sb.append(" • ");
        if (rule.userMode == USER_MODE_ONLY) {
            sb.append(org.pixelgram.ui.PixelGramI18n.tr("Только: ", "Only: ")).append(splitTokens(rule.users).size());
        } else if (rule.userMode == USER_MODE_EXCEPT) {
            sb.append(org.pixelgram.ui.PixelGramI18n.tr("Кроме: ", "Except: ")).append(splitTokens(rule.users).size());
        } else {
            sb.append(org.pixelgram.ui.PixelGramI18n.tr("Все ЛС", "All DMs"));
        }
        sb.append(" • ");
        if (rule.matchMode == MATCH_MODE_CONTAINS) {
            String kw = rule.keywords != null ? rule.keywords.trim() : "";
            if (kw.length() > 22) kw = kw.substring(0, 22) + "…";
            sb.append(org.pixelgram.ui.PixelGramI18n.tr("Слова: ", "Contains: ")).append(kw);
        } else if (rule.matchMode == MATCH_MODE_EXACT) {
            String kw = rule.keywords != null ? rule.keywords.trim() : "";
            if (kw.length() > 22) kw = kw.substring(0, 22) + "…";
            sb.append(org.pixelgram.ui.PixelGramI18n.tr("Точно: ", "Exact: ")).append(kw);
        } else {
            sb.append(org.pixelgram.ui.PixelGramI18n.tr("Любой текст", "Any text"));
        }
        return sb.toString();
    }

    public static void handleIncomingMessages(int currentAccount, ArrayList<MessageObject> messageObjects) {
        ensureLoaded();
        if (!enabled || messageObjects == null || messageObjects.isEmpty()) {
            return;
        }
        List<Rule> snapshot = getRulesSnapshot();
        if (snapshot.isEmpty()) {
            return;
        }
        final long selfId = UserConfig.getInstance(currentAccount).getClientUserId();
        final int serverNow = ConnectionsManager.getInstance(currentAccount).getCurrentTime();
        final MessagesController mc = MessagesController.getInstance(currentAccount);
        final Calendar cal = Calendar.getInstance();
        final long nowMs = System.currentTimeMillis();
        final long cooldownMs = (long) clamp(cooldownMinutes, 0, 1440) * 60_000L;
        final int delayMs = clamp(delaySeconds, 0, 60) * 1000;
        final boolean shouldIgnoreBots = ignoreBots;
        final boolean shouldIgnoreMuted = ignoreMuted;
        final boolean shouldQuote = quoteMessage;

        for (int i = 0; i < messageObjects.size(); i++) {
            final MessageObject msg = messageObjects.get(i);
            if (msg == null || msg.messageOwner == null || msg.isOutOwner()) {
                continue;
            }
            if (msg.messageOwner.action != null || msg.isImportedForward()) {
                continue;
            }
            final long dialogId = msg.getDialogId();
            if (!DialogObject.isUserDialog(dialogId) || dialogId == selfId || UserObject.isService(dialogId)) {
                continue;
            }
            // Freshness guard: only react to real-time messages (<= 90s old)
            int msgDate = msg.messageOwner.date;
            if (msgDate <= 0 || Math.abs(serverNow - msgDate) > 90) {
                continue;
            }
            final org.telegram.tlgen.TLGen_User user = mc.getUser(dialogId);
            if (user != null) {
                if (user.self || user.support) continue;
                if (shouldIgnoreBots && user.bot) continue;
            }
            if (shouldIgnoreMuted && mc.isDialogMuted(dialogId, 0)) {
                continue;
            }

            final String msgKey = currentAccount + ":" + dialogId + ":" + msg.getId();
            if (!processedMessages.add(msgKey)) {
                continue;
            }
            if (processedMessages.size() > 2048) {
                processedMessages.clear();
                processedMessages.add(msgKey);
            }

            final String peerKey = currentAccount + ":" + dialogId;
            Long prevPeer = lastPeerReplyMs.get(peerKey);
            if (prevPeer != null && (nowMs - prevPeer) < 3000L) {
                continue;
            }

            final String incomingText = msg.messageOwner.message != null ? msg.messageOwner.message : "";
            Rule matched = null;
            String resolvedReply = null;

            for (Rule r : snapshot) {
                if (!r.enabled || r.replyText == null || r.replyText.trim().isEmpty()) {
                    continue;
                }
                if (!matchesSchedule(r, cal)) {
                    continue;
                }
                if (!matchesUser(r, dialogId, user)) {
                    continue;
                }
                if (!matchesContent(r, incomingText)) {
                    continue;
                }
                String ruleKey = currentAccount + ":" + dialogId + ":" + r.id;
                if (cooldownMs > 0) {
                    Long prevRule = lastRuleReplyMs.get(ruleKey);
                    if (prevRule != null && (nowMs - prevRule) < cooldownMs) {
                        continue;
                    }
                }
                String expanded = expandPlaceholders(r.replyText.trim(), user, cal);
                if (expanded.isEmpty()) {
                    continue;
                }
                // Anti-loop: never echo back an identical auto-reply text
                if (incomingText.trim().equalsIgnoreCase(expanded)) {
                    continue;
                }
                matched = r;
                resolvedReply = expanded;
                break;
            }

            if (matched == null || resolvedReply == null) {
                continue;
            }

            lastPeerReplyMs.put(peerKey, nowMs);
            lastRuleReplyMs.put(currentAccount + ":" + dialogId + ":" + matched.id, nowMs);

            final String finalReply = resolvedReply;
            final MessageObject triggerMsg = shouldQuote ? msg : null;
            AndroidUtilities.runOnUIThread(() -> {
                try {
                    if (!UserConfig.getInstance(currentAccount).isClientActivated()) {
                        return;
                    }
                    SendMessagesHelper.SendMessageParams params = SendMessagesHelper.SendMessageParams.of(
                            finalReply,
                            dialogId,
                            triggerMsg,
                            null,
                            null,
                            true,
                            null,
                            null,
                            null,
                            true,
                            0,
                            0,
                            null,
                            false
                    );
                    SendMessagesHelper.getInstance(currentAccount).sendMessage(params);
                } catch (Throwable ignored) {}
            }, Math.max(150, delayMs));
        }
    }

    private static boolean matchesSchedule(Rule rule, Calendar cal) {
        if (!rule.scheduleEnabled) return true;
        int mask = (rule.daysMask & 127) == 0 ? 127 : (rule.daysMask & 127);
        // Calendar: SUNDAY=1, MONDAY=2..SATURDAY=7 -> map to Mon=0..Sun=6
        int calDow = cal.get(Calendar.DAY_OF_WEEK);
        int dow0 = (calDow == Calendar.SUNDAY) ? 6 : (calDow - Calendar.MONDAY);
        int todayBit = 1 << dow0;
        int yesterdayBit = 1 << ((dow0 + 6) % 7);
        int curMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
        int start = clamp(rule.startMinute, 0, 1439);
        int end = clamp(rule.endMinute, 0, 1439);

        if (start == end) {
            return (mask & todayBit) != 0;
        }
        if (start < end) {
            return ((mask & todayBit) != 0) && (curMin >= start && curMin < end);
        }
        // Overnight wrap (e.g. 23:00 -> 08:00)
        if (curMin >= start) {
            return (mask & todayBit) != 0;
        }
        if (curMin < end) {
            return (mask & yesterdayBit) != 0;
        }
        return false;
    }

    private static boolean matchesUser(Rule rule, long userId, org.telegram.tlgen.TLGen_User user) {
        if (rule.userMode == USER_MODE_ALL) return true;
        boolean listed = isUserInSpec(userId, user, rule.users);
        return rule.userMode == USER_MODE_ONLY ? listed : !listed;
    }

    private static boolean isUserInSpec(long userId, org.telegram.tlgen.TLGen_User user, String spec) {
        if (TextUtils.isEmpty(spec)) return false;
        String uidStr = String.valueOf(userId);
        Set<String> handles = new HashSet<>();
        if (user != null) {
            if (!TextUtils.isEmpty(user.username)) {
                handles.add(user.username.trim().toLowerCase(Locale.ROOT));
            }
            if (user.usernames != null) {
                for (org.telegram.tlgen.TLGen_Username u : user.usernames) {
                    if (u != null && u.active && !TextUtils.isEmpty(u.username)) {
                        handles.add(u.username.trim().toLowerCase(Locale.ROOT));
                    }
                }
            }
        }
        for (String token : splitTokens(spec)) {
            String[] subs = token.split("\\s+");
            for (String sub : subs) {
                String norm = sub.trim();
                while (norm.startsWith("@")) {
                    norm = norm.substring(1);
                }
                norm = norm.trim().toLowerCase(Locale.ROOT);
                if (norm.isEmpty()) continue;
                if (norm.equals(uidStr) || handles.contains(norm)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean matchesContent(Rule rule, String incomingText) {
        if (rule.matchMode == MATCH_MODE_ANY) return true;
        String text = incomingText != null ? incomingText.trim() : "";
        if (text.isEmpty()) return false;
        List<String> kws = splitTokens(rule.keywords);
        if (kws.isEmpty()) return true;
        String lowerText = text.toLowerCase(Locale.ROOT);
        for (String kw : kws) {
            String lkw = kw.toLowerCase(Locale.ROOT);
            if (rule.matchMode == MATCH_MODE_CONTAINS) {
                if (lowerText.contains(lkw)) return true;
            } else if (rule.matchMode == MATCH_MODE_EXACT) {
                if (lowerText.equals(lkw)) return true;
            }
        }
        return false;
    }

    private static String expandPlaceholders(String template, org.telegram.tlgen.TLGen_User user, Calendar cal) {
        String name = "";
        if (user != null) {
            if (!TextUtils.isEmpty(user.first_name)) {
                name = user.first_name.trim();
            } else if (!TextUtils.isEmpty(user.username)) {
                name = user.username.trim();
            }
        }
        String timeStr = String.format(Locale.US, "%02d:%02d",
                cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE));
        String out = template
                .replace("{name}", name).replace("{NAME}", name)
                .replace("{time}", timeStr).replace("{TIME}", timeStr);
        return out.trim();
    }

    public static List<String> splitTokens(String raw) {
        ArrayList<String> out = new ArrayList<>();
        if (TextUtils.isEmpty(raw)) return out;
        String[] parts = raw.split("[,;\r\n]+");
        for (String p : parts) {
            String t = p.trim();
            if (!t.isEmpty()) out.add(t);
        }
        return out;
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}
