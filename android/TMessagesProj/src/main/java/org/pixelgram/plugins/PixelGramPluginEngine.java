package org.pixelgram.plugins;

import android.content.Context;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PixelGram user-installable Plugin Engine.
 * Supports .pgplugin / .json manifests and .js header scripts for chat commands,
 * regex replacements, and text transformations.
 */
public final class PixelGramPluginEngine {

    public static final String TYPE_BUILTIN = "builtin";
    public static final String TYPE_COMMAND = "command";
    public static final String TYPE_REPLACE = "replace";
    public static final String TYPE_SCRIPT = "script";

    public static final class PluginEntry {
        public String id;
        public String name;
        public String author;
        public String version;
        public String description;
        public volatile boolean enabled;
        public boolean builtIn;
        public String type; // builtin | command | replace | script
        public String match; // trigger command (.cmd) or regex/substring
        public String script; // action script, replacement template ($text), or JS-like expr
        public long installedAt;

        public JSONObject toJson() {
            JSONObject obj = new JSONObject();
            try {
                obj.put("id", id);
                obj.put("name", name);
                obj.put("author", author);
                obj.put("version", version);
                obj.put("description", description);
                obj.put("enabled", enabled);
                obj.put("builtIn", builtIn);
                obj.put("type", type);
                obj.put("match", match != null ? match : "");
                obj.put("script", script != null ? script : "");
                obj.put("installedAt", installedAt);
            } catch (Throwable ignored) {
            }
            return obj;
        }

        public static PluginEntry fromJson(JSONObject obj) {
            if (obj == null) return null;
            PluginEntry e = new PluginEntry();
            e.id = obj.optString("id", "plg_" + System.currentTimeMillis());
            e.name = obj.optString("name", "Unnamed Plugin");
            e.author = obj.optString("author", "User");
            e.version = obj.optString("version", "1.0");
            e.description = obj.optString("description", "");
            e.enabled = obj.optBoolean("enabled", true);
            e.builtIn = obj.optBoolean("builtIn", false);
            e.type = obj.optString("type", TYPE_COMMAND);
            e.match = obj.optString("match", "");
            e.script = obj.optString("script", "");
            e.installedAt = obj.optLong("installedAt", System.currentTimeMillis());
            return e;
        }
    }

    private static final List<PluginEntry> PLUGINS = new CopyOnWriteArrayList<>();
    private static final Object PLUGINS_LOCK = new Object();
    private static final java.util.concurrent.ExecutorService SAVE_EXEC = java.util.concurrent.Executors.newSingleThreadExecutor();
    private static volatile boolean initialized = false;

    private PixelGramPluginEngine() {
    }

    private static File getStoreFile() {
        Context ctx = ApplicationLoader.applicationContext;
        return new File(ctx.getFilesDir(), "pixelgram_plugins.json");
    }

    private static volatile boolean safeModeTriggered = false;
    private static volatile boolean crashHandlerInstalled = false;

    private static android.content.SharedPreferences getPrefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("pixelgram_plugins_prefs", Context.MODE_PRIVATE);
    }

    public static boolean isCrashGuardEnabled() {
        if (ApplicationLoader.applicationContext == null) return true;
        return getPrefs().getBoolean("crash_guard_enabled", true);
    }

    public static void setCrashGuardEnabled(boolean enabled) {
        if (ApplicationLoader.applicationContext == null) return;
        getPrefs().edit().putBoolean("crash_guard_enabled", enabled).apply();
    }

    public static boolean consumeSafeModeTriggered() {
        boolean v = safeModeTriggered;
        safeModeTriggered = false;
        return v;
    }

    public static synchronized void init() {
        if (initialized || ApplicationLoader.applicationContext == null) {
            return;
        }
        initialized = true;
        loadFromDisk();

        android.content.SharedPreferences prefs = getPrefs();
        if (!prefs.getBoolean("scam_base_writer_preinstalled", false)) {
            PluginEntry scam = makeBuiltin("scam_base_writer", "Скам метка из реестра GiD",
                    "0patient v Hoffman", "1.0.0",
                    "Парсит канал @GID_ScamBase и помечает мошенников красной строкой в профиле",
                    true, "@GID_ScamBase");
            scam.builtIn = false;
            addIfMissing(scam);
            for (PluginEntry e : PLUGINS) {
                if ("scam_base_writer".equals(e.id)) {
                    e.builtIn = false;
                }
            }
            prefs.edit().putBoolean("scam_base_writer_preinstalled", true).apply();
            saveToDisk();
        } else {
            for (PluginEntry e : PLUGINS) {
                if ("scam_base_writer".equals(e.id) && e.builtIn) {
                    e.builtIn = false;
                    saveToDisk();
                    break;
                }
            }
        }

        if (isCrashGuardEnabled()) {
            int streak = prefs.getInt("crash_streak", 0);
            if (streak >= 2 && getEnabledCountInternal() > 0) {
                for (PluginEntry e : PLUGINS) {
                    e.enabled = false;
                }
                saveToDisk();
                safeModeTriggered = true;
                prefs.edit().putInt("crash_streak", 0).apply();
            }
            installCrashGuard();
            org.telegram.messenger.AndroidUtilities.runOnUIThread(() -> {
                try {
                    getPrefs().edit().putInt("crash_streak", 0).apply();
                } catch (Throwable ignored) {
                }
            }, 15000L);
        }
    }

    private static int getEnabledCountInternal() {
        int c = 0;
        for (PluginEntry e : PLUGINS) {
            if (e.enabled) c++;
        }
        return c;
    }

    public static void installCrashGuard() {
        if (crashHandlerInstalled) return;
        crashHandlerInstalled = true;
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try {
                if (isCrashGuardEnabled() && getEnabledCountInternal() > 0 && ApplicationLoader.applicationContext != null) {
                    android.content.SharedPreferences prefs = getPrefs();
                    int next = prefs.getInt("crash_streak", 0) + 1;
                    prefs.edit().putInt("crash_streak", next).commit();
                }
            } catch (Throwable ignored) {
            }
            if (prev != null) {
                prev.uncaughtException(t, e);
            }
        });
    }

    public static void installDefaults(boolean keepUserPlugins) {
        if (!keepUserPlugins) {
            PLUGINS.clear();
            saveToDisk();
            return;
        }
        addIfMissing(makeBuiltin("smart_commands", "Smart Commands (.shrug, .calc, .time)",
                "PixelGram", "1.2",
                "Команды в чате: .shrug, .tableflip, .unflip, .time, .len <текст>, .calc <пример>",
                true, ".shrug/.calc/.time"));
        addIfMissing(makeBuiltin("scam_base_writer", "Скам-метка GiD (@GID_ScamBase)",
                "@GID_ScamBase", "1.0",
                "Проверяет профили пользователей по базе @GID_ScamBase и показывает предупреждение.",
                true, "@GID_ScamBase"));
        saveToDisk();
    }

    private static PluginEntry makeBuiltin(String id, String name, String author, String ver, String desc, boolean enabled, String match) {
        PluginEntry e = new PluginEntry();
        e.id = id;
        e.name = name;
        e.author = author;
        e.version = ver;
        e.description = desc;
        e.enabled = enabled;
        e.builtIn = true;
        e.type = TYPE_BUILTIN;
        e.match = match;
        e.script = "";
        e.installedAt = System.currentTimeMillis();
        return e;
    }

    private static void addIfMissing(PluginEntry entry) {
        for (PluginEntry existing : PLUGINS) {
            if (existing.id.equals(entry.id)) {
                return;
            }
        }
        PLUGINS.add(entry);
    }

    public static List<PluginEntry> getPlugins() {
        init();
        return new ArrayList<>(PLUGINS);
    }

    public static int getEnabledCount() {
        init();
        int c = 0;
        for (PluginEntry e : PLUGINS) {
            if (e.enabled) c++;
        }
        return c;
    }

    public static boolean isEnabled(String id) {
        init();
        for (PluginEntry e : PLUGINS) {
            if (e.id.equals(id)) {
                return e.enabled;
            }
        }
        return false;
    }

    public static void setEnabled(String id, boolean enabled) {
        init();
        for (PluginEntry e : PLUGINS) {
            if (e.id.equals(id)) {
                e.enabled = enabled;
                saveToDisk();
                return;
            }
        }
    }

    public static void removePlugin(String id) {
        init();
        for (int i = PLUGINS.size() - 1; i >= 0; i--) {
            if (PLUGINS.get(i).id.equals(id)) {
                PLUGINS.remove(i);
            }
        }
        saveToDisk();
    }

    public static boolean upsertPlugin(PluginEntry entry) {
        init();
        if (entry == null || TextUtils.isEmpty(entry.id) || "scam_base_writer".equals(entry.id)) return false;
        synchronized (PLUGINS_LOCK) {
            for (int i = 0; i < PLUGINS.size(); i++) {
                if (PLUGINS.get(i).id.equals(entry.id)) {
                    PLUGINS.set(i, entry);
                    saveToDisk();
                    return true;
                }
            }
            PLUGINS.add(0, entry);
        }
        saveToDisk();
        return true;
    }

    /**
     * Installs one or many plugins from JSON (.pgplugin / .json) or JavaScript (.js with // @headers).
     * Returns count of installed/updated plugins.
     */
    public static int importFromSource(String raw) {
        init();
        if (TextUtils.isEmpty(raw)) return 0;
        String trimmed = raw.trim();
        int count = 0;

        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            try {
                if (trimmed.startsWith("[")) {
                    JSONArray arr = new JSONArray(trimmed);
                    for (int i = 0; i < arr.length(); i++) {
                        PluginEntry e = PluginEntry.fromJson(arr.optJSONObject(i));
                        if (e != null) {
                            e.builtIn = false;
                            if (upsertPlugin(e)) count++;
                        }
                    }
                    return count;
                } else {
                    JSONObject obj = new JSONObject(trimmed);
                    if (obj.has("plugins") && obj.optJSONArray("plugins") != null) {
                        JSONArray arr = obj.optJSONArray("plugins");
                        for (int i = 0; i < arr.length(); i++) {
                            PluginEntry e = PluginEntry.fromJson(arr.optJSONObject(i));
                            if (e != null) {
                                e.builtIn = false;
                                if (upsertPlugin(e)) count++;
                            }
                        }
                        return count;
                    } else if (obj.has("name") || obj.has("script") || obj.has("match")) {
                        PluginEntry e = PluginEntry.fromJson(obj);
                        if (e != null) {
                            e.builtIn = false;
                            return upsertPlugin(e) ? 1 : 0;
                        }
                    }
                }
                return 0;
            } catch (Throwable e) {
                FileLog.e(e);
                return 0;
            }
        }

        // Parse .js script format with // @name, // @author, // @command, // @match, // @description
        PluginEntry jsPlugin = new PluginEntry();
        jsPlugin.id = "js_" + java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        jsPlugin.name = extractHeader(trimmed, "name", "Custom JS Plugin");
        jsPlugin.author = extractHeader(trimmed, "author", "User");
        jsPlugin.version = extractHeader(trimmed, "version", "1.0");
        jsPlugin.description = extractHeader(trimmed, "description", "Пользовательский JS-скрипт");
        String cmd = extractHeader(trimmed, "command", "");
        String match = extractHeader(trimmed, "match", cmd);
        jsPlugin.type = !TextUtils.isEmpty(cmd) ? TYPE_COMMAND : TYPE_SCRIPT;
        jsPlugin.match = !TextUtils.isEmpty(cmd) ? cmd : match;
        jsPlugin.script = trimmed;
        jsPlugin.enabled = true;
        jsPlugin.builtIn = false;
        jsPlugin.installedAt = System.currentTimeMillis();
        if (!TextUtils.isEmpty(jsPlugin.script)) {
            upsertPlugin(jsPlugin);
            return 1;
        }
        return 0;
    }

    private static String extractHeader(String code, String key, String fallback) {
        Pattern p = Pattern.compile("(?im)^\\s*(?://|#)\\s*@" + Pattern.quote(key) + "\\s+(.+)$");
        Matcher m = p.matcher(code);
        if (m.find()) {
            return m.group(1).trim();
        }
        return fallback;
    }

    public static String exportAllJson() {
        init();
        try {
            JSONObject root = new JSONObject();
            root.put("format", "pixelgram-plugin-bundle");
            root.put("version", 1);
            JSONArray arr = new JSONArray();
            for (PluginEntry e : PLUGINS) {
                arr.put(e.toJson());
            }
            root.put("plugins", arr);
            return root.toString(2);
        } catch (Throwable e) {
            return "{}";
        }
    }

    /**
     * Runs all enabled plugins against outgoing text before sending.
     */
    public static String processOutgoingText(String input) {
        init();
        if (input == null || input.isEmpty()) {
            return input;
        }
        String text = input;
        for (PluginEntry e : PLUGINS) {
            if (!e.enabled) continue;
            try {
                if (TYPE_BUILTIN.equals(e.type)) {
                    text = runBuiltin(e.id, text);
                } else if (TYPE_COMMAND.equals(e.type)) {
                    text = runCommandPlugin(e, text);
                } else if (TYPE_REPLACE.equals(e.type)) {
                    text = runReplacePlugin(e, text);
                } else if (TYPE_SCRIPT.equals(e.type)) {
                    text = runScriptExpression(e, text);
                }
            } catch (Throwable err) {
                FileLog.e("Plugin execution error: " + e.id, err);
            }
        }
        return text;
    }

    private static String runBuiltin(String id, String text) {
        if ("zw_cleaner".equals(id)) {
            return text.replace("\u200B", "").replace("\u200C", "").replace("\u200D", "").replace("\uFEFF", "");
        }
        String trimmed = text.trim();
        if ("smart_commands".equals(id)) {
            if (trimmed.equals(".shrug") || trimmed.startsWith(".shrug ")) {
                String rest = trimmed.length() > 6 ? trimmed.substring(6).trim() : "";
                return (rest.isEmpty() ? "" : rest + " ") + "¯\\_(ツ)_/¯";
            }
            if (trimmed.equals(".tableflip") || trimmed.startsWith(".tableflip ")) {
                String rest = trimmed.length() > 10 ? trimmed.substring(10).trim() : "";
                return (rest.isEmpty() ? "" : rest + " ") + "(╯°□°)╯︵ ┻━┻";
            }
            if (trimmed.equals(".unflip")) {
                return "┬─┬ノ( º _ ºノ)";
            }
            if (trimmed.equals(".time")) {
                return new SimpleDateFormat("HH:mm:ss (dd.MM.yyyy)", Locale.getDefault()).format(new Date());
            }
            if (trimmed.startsWith(".len ")) {
                String body = trimmed.substring(5);
                return body + " [" + body.length() + " симв.]";
            }
            if (trimmed.startsWith(".calc ")) {
                String expr = trimmed.substring(6).trim();
                try {
                    double res = evalMath(expr);
                    String fmt = (res == Math.floor(res) && !Double.isInfinite(res))
                            ? String.valueOf((long) res)
                            : String.format(Locale.US, "%.4f", res).replaceAll("0+$", "").replaceAll("\\.$", "");
                    return expr + " = " + fmt;
                } catch (Throwable ignored) {
                }
            }
        } else if ("case_tools".equals(id)) {
            if (trimmed.startsWith(".upper ")) {
                return trimmed.substring(7).toUpperCase(Locale.getDefault());
            }
            if (trimmed.startsWith(".lower ")) {
                return trimmed.substring(7).toLowerCase(Locale.getDefault());
            }
            if (trimmed.startsWith(".mock ")) {
                String body = trimmed.substring(6);
                StringBuilder sb = new StringBuilder(body.length());
                for (int i = 0; i < body.length(); i++) {
                    char ch = body.charAt(i);
                    sb.append((i % 2 == 0) ? Character.toLowerCase(ch) : Character.toUpperCase(ch));
                }
                return sb.toString();
            }
        } else if ("format_tools".equals(id)) {
            if (trimmed.startsWith(".reverse ")) {
                return new StringBuilder(trimmed.substring(9)).reverse().toString();
            }
            if (trimmed.startsWith(".mono ")) {
                return "`" + trimmed.substring(6) + "`";
            }
            if (trimmed.startsWith(".quote ")) {
                return "❝ " + trimmed.substring(7) + " ❞";
            }
        }
        return text;
    }

    private static String runCommandPlugin(PluginEntry e, String text) {
        if (TextUtils.isEmpty(e.match)) return text;
        String cmd = e.match.trim();
        String trimmed = text.trim();
        if (!trimmed.equals(cmd) && !trimmed.startsWith(cmd + " ")) {
            return text;
        }
        String arg = trimmed.length() > cmd.length() ? trimmed.substring(cmd.length()).trim() : "";
        if (TextUtils.isEmpty(e.script)) return text;
        String expr = e.script.trim();
        if (expr.contains("$text") || !expr.contains("text.")) {
            if (expr.contains("$text")) {
                return expr.replace("$text", arg);
            }
            return runScriptTransform(expr, arg);
        }
        return runScriptTransform(expr, arg);
    }

    private static final int MAX_REGEX_PATTERN_LEN = 256;
    private static final int MAX_REGEX_INPUT_LEN = 4096;
    private static final Pattern REDOS_NESTED_QUANTIFIER = Pattern.compile("\\([^()]*[+*][^()]*\\)[+*]");

    private static boolean isPotentiallyUnsafeRegex(String pattern, String input) {
        return pattern.length() > MAX_REGEX_PATTERN_LEN
                || input.length() > MAX_REGEX_INPUT_LEN
                || REDOS_NESTED_QUANTIFIER.matcher(pattern).find();
    }

    private static String runReplacePlugin(PluginEntry e, String text) {
        if (TextUtils.isEmpty(e.match)) return text;
        String rep = e.script != null ? e.script : "";
        if (isPotentiallyUnsafeRegex(e.match, text)) {
            return text.replace(e.match, rep);
        }
        try {
            Pattern p = Pattern.compile(e.match);
            try {
                return p.matcher(text).replaceAll(rep);
            } catch (IllegalArgumentException | IndexOutOfBoundsException badRep) {
                return p.matcher(text).replaceAll(Matcher.quoteReplacement(rep));
            }
        } catch (Throwable ignored) {
            return text.replace(e.match, rep);
        }
    }

    private static String runScriptExpression(PluginEntry e, String text) {
        if (TextUtils.isEmpty(e.script)) return text;
        if (!TextUtils.isEmpty(e.match)) {
            if (isPotentiallyUnsafeRegex(e.match, text)) {
                if (!text.contains(e.match)) {
                    return text;
                }
            } else {
                try {
                    if (!Pattern.compile(e.match).matcher(text).find()) {
                        return text;
                    }
                } catch (Throwable ignored) {
                    if (!text.contains(e.match)) {
                        return text;
                    }
                }
            }
        }
        return runScriptTransform(e.script, text);
    }

    /**
     * Executes lightweight JS-like string pipeline or $text template synchronously.
     * Supports: text.toUpperCase(), text.toLowerCase(), text.trim(), text.reverse(),
     * text.replace("a","b"), prefix + text, text + suffix, or $text templates.
     */
    public static String runScriptTransform(String script, String text) {
        if (TextUtils.isEmpty(script)) return text;
        String body = script;
        // Extract last return statement or last non-comment expression
        String[] lines = script.split("\\r?\\n");
        String candidate = null;
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.isEmpty() || line.startsWith("//") || line.startsWith("#") || line.equals("{") || line.equals("}")) {
                continue;
            }
            if (line.startsWith("function ")) continue;
            if (line.startsWith("return ")) {
                line = line.substring(7).trim();
            }
            if (line.endsWith(";")) {
                line = line.substring(0, line.length() - 1).trim();
            }
            candidate = line;
        }
        if (candidate == null) candidate = body.trim();

        if (candidate.contains("$text")) {
            String tpl = candidate;
            if (tpl.length() >= 2 && ((tpl.startsWith("\"") && tpl.endsWith("\""))
                    || (tpl.startsWith("'") && tpl.endsWith("'")))) {
                tpl = tpl.substring(1, tpl.length() - 1);
            }
            return tpl.replace("$text", text);
        }

        String out = text;
        Matcher chainM = Pattern.compile("\\.(toUpperCase|toLowerCase|trim|reverse)\\(\\)|\\.replace\\(\\s*[\"']([^\"']*)[\"']\\s*,\\s*[\"']([^\"']*)[\"']\\s*\\)").matcher(candidate);
        while (chainM.find()) {
            String fn = chainM.group(1);
            if ("toUpperCase".equals(fn)) out = out.toUpperCase(Locale.getDefault());
            else if ("toLowerCase".equals(fn)) out = out.toLowerCase(Locale.getDefault());
            else if ("trim".equals(fn)) out = out.trim();
            else if ("reverse".equals(fn)) out = new StringBuilder(out).reverse().toString();
            else if (chainM.group(2) != null) out = out.replace(chainM.group(2), chainM.group(3));
        }

        Matcher suffixM = Pattern.compile("text(?:\\.[a-zA-Z0-9_()\"', ]+)*\\s*\\+\\s*[\"']([^\"']*)[\"']").matcher(candidate);
        if (suffixM.find()) {
            out = out + suffixM.group(1);
        }
        Matcher prefixM = Pattern.compile("[\"']([^\"']*)[\"']\\s*\\+\\s*text").matcher(candidate);
        if (prefixM.find()) {
            out = prefixM.group(1) + out;
        }
        return out;
    }

    private static double evalMath(final String str) {
        return new Object() {
            int pos = -1, ch;
            void nextChar() { ch = (++pos < str.length()) ? str.charAt(pos) : -1; }
            boolean eat(int charToEat) {
                while (ch == ' ') nextChar();
                if (ch == charToEat) { nextChar(); return true; }
                return false;
            }
            double parse() {
                nextChar();
                double x = parseExpression();
                if (pos < str.length()) throw new RuntimeException("Unexpected");
                return x;
            }
            double parseExpression() {
                double x = parseTerm();
                for (;;) {
                    if (eat('+')) x += parseTerm();
                    else if (eat('-')) x -= parseTerm();
                    else return x;
                }
            }
            double parseTerm() {
                double x = parseFactor();
                for (;;) {
                    if (eat('*') || eat('×')) x *= parseFactor();
                    else if (eat('/') || eat('÷')) x /= parseFactor();
                    else return x;
                }
            }
            double parseFactor() {
                if (eat('+')) return parseFactor();
                if (eat('-')) return -parseFactor();
                double x;
                int startPos = this.pos;
                if (eat('(')) {
                    x = parseExpression();
                    if (!eat(')')) {
                        throw new RuntimeException("Missing ')'");
                    }
                } else if ((ch >= '0' && ch <= '9') || ch == '.') {
                    while ((ch >= '0' && ch <= '9') || ch == '.') nextChar();
                    x = Double.parseDouble(str.substring(startPos, this.pos));
                } else {
                    throw new RuntimeException("Unexpected");
                }
                if (eat('^')) x = Math.pow(x, parseFactor());
                return x;
            }
        }.parse();
    }

    private static void loadFromDisk() {
        File f = getStoreFile();
        if (!f.exists()) return;
        try (FileInputStream fis = new FileInputStream(f);
             java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = fis.read(buf)) > 0) {
                bos.write(buf, 0, n);
            }
            if (bos.size() == 0) return;
            JSONArray arr = new JSONArray(bos.toString("UTF-8"));
            PLUGINS.clear();
            boolean droppedBuiltin = false;
            for (int i = 0; i < arr.length(); i++) {
                PluginEntry e = PluginEntry.fromJson(arr.optJSONObject(i));
                if (e != null) {
                    if (e.builtIn && !"smart_commands".equals(e.id) && !"scam_base_writer".equals(e.id)) {
                        droppedBuiltin = true;
                        continue;
                    }
                    PLUGINS.add(e);
                }
            }
            if (droppedBuiltin) {
                saveToDisk();
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    private static void saveToDisk() {
        final JSONArray arr = new JSONArray();
        for (PluginEntry e : PLUGINS) {
            arr.put(e.toJson());
        }
        final String payload;
        try {
            payload = arr.toString(2);
        } catch (Throwable e) {
            FileLog.e(e);
            return;
        }
        SAVE_EXEC.execute(() -> {
            try {
                File f = getStoreFile();
                File tmp = new File(f.getParentFile(), f.getName() + ".tmp");
                try (FileOutputStream fos = new FileOutputStream(tmp)) {
                    fos.write(payload.getBytes(StandardCharsets.UTF_8));
                    fos.flush();
                    fos.getFD().sync();
                }
                if (!tmp.renameTo(f)) {
                    FileLog.w("PixelGramPluginEngine: renameTo failed for " + f.getName());
                    tmp.delete();
                }
            } catch (Throwable e) {
                FileLog.e(e);
            }
        });
    }
}
