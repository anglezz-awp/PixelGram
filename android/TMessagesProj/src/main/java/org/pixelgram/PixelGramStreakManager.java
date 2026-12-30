package org.pixelgram;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Local TikTok-style DM chat streak tracker ("огоньки").
 * Records epoch-day activity buckets from incoming/outgoing/cached private messages
 * and computes consecutive-day streaks without extra network requests.
 */
public final class PixelGramStreakManager {

    private static final String PREFS_NAME = "pixelgram_dm_streaks";
    private static final int MAX_DAYS_KEEP = 420;
    private static final ExecutorService SAVE_EXEC = Executors.newSingleThreadExecutor();
    private static final ConcurrentHashMap<String, Set<Integer>> DAY_MAP = new ConcurrentHashMap<>();
    private static final AtomicBoolean SAVE_SCHEDULED = new AtomicBoolean(false);
    private static volatile boolean loaded = false;

    private PixelGramStreakManager() {
    }

    public static final class StreakInfo {
        public final int days;
        public final boolean activeToday;

        StreakInfo(int days, boolean activeToday) {
            this.days = days;
            this.activeToday = activeToday;
        }
    }

    private static SharedPreferences getPrefs() {
        Context ctx = ApplicationLoader.applicationContext;
        return ctx != null ? ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) : null;
    }

    private static void ensureLoaded() {
        if (loaded) return;
        synchronized (PixelGramStreakManager.class) {
            if (loaded) return;
            loaded = true;
            SharedPreferences p = getPrefs();
            if (p == null) return;
            int minKeep = todayKey() - MAX_DAYS_KEEP;
            Map<String, ?> all = p.getAll();
            for (Map.Entry<String, ?> entry : all.entrySet()) {
                Object val = entry.getValue();
                if (!(val instanceof String)) continue;
                String s = (String) val;
                if (s.isEmpty()) continue;
                Set<Integer> set = ConcurrentHashMap.newKeySet();
                String[] parts = s.split(",");
                for (String part : parts) {
                    try {
                        int d = Integer.parseInt(part);
                        if (d >= minKeep) {
                            set.add(d);
                        }
                    } catch (Throwable ignored) {
                    }
                }
                if (!set.isEmpty()) {
                    DAY_MAP.put(entry.getKey(), set);
                }
            }
        }
    }

    private static volatile long sCachedTzMinute = -1L;
    private static volatile long sCachedTzOffsetMs = 0L;
    private static volatile int sCachedTodayKey = 0;

    public static int dayKeyFromSec(long dateSec) {
        long ms = dateSec * 1000L;
        long now = System.currentTimeMillis();
        long minute = now / 60_000L;
        long offset;
        if (minute == sCachedTzMinute) {
            offset = sCachedTzOffsetMs;
        } else {
            offset = TimeZone.getDefault().getOffset(now);
            sCachedTzOffsetMs = offset;
            sCachedTodayKey = (int) Math.floor((double) (now + offset) / 86_400_000.0);
            sCachedTzMinute = minute;
        }
        return (int) Math.floor((double) (ms + offset) / 86_400_000.0);
    }

    public static int todayKey() {
        long now = System.currentTimeMillis();
        long minute = now / 60_000L;
        if (minute == sCachedTzMinute) {
            return sCachedTodayKey;
        }
        return dayKeyFromSec(now / 1000L);
    }

    private static boolean isEligibleDm(int account, long dialogId) {
        if (dialogId <= 0) return false;
        if (dialogId == 777000L || dialogId == 42777L || dialogId == 333000L) return false;
        try {
            TLRPC.User u = MessagesController.getInstance(account).getUser(dialogId);
            if (u != null) {
                if (u.bot || UserObject.isUserSelf(u) || UserObject.isDeleted(u) || MessagesController.isSupportUser(u)) {
                    return false;
                }
            }
        } catch (Throwable ignored) {
        }
        return true;
    }

    public static void recordMessage(int account, long dialogId, long dateSec) {
        if (!PixelGramConfig.dmStreaksEnabled || dateSec <= 1_400_000_000L) return;
        if (!isEligibleDm(account, dialogId)) return;
        ensureLoaded();
        int dk = dayKeyFromSec(dateSec);
        int minKeep = todayKey() - MAX_DAYS_KEEP;
        if (dk < minKeep) return;
        String mapKey = account + "_" + dialogId;
        Set<Integer> set = DAY_MAP.get(mapKey);
        if (set == null) {
            set = ConcurrentHashMap.newKeySet();
            Set<Integer> prev = DAY_MAP.putIfAbsent(mapKey, set);
            if (prev != null) set = prev;
        }
        if (set.add(dk)) {
            scheduleSave();
        }
    }

    public static void recordMessages(int account, List<TLRPC.Message> messages) {
        if (!PixelGramConfig.dmStreaksEnabled || messages == null || messages.isEmpty()) return;
        ensureLoaded();
        int minKeep = todayKey() - MAX_DAYS_KEEP;
        boolean changed = false;
        for (int i = 0; i < messages.size(); i++) {
            TLRPC.Message m = messages.get(i);
            if (m == null || m.date <= 1_400_000_000L) continue;
            if (m.action instanceof TLRPC.TL_messageActionHistoryClear) continue;
            long did = m.dialog_id;
            if (did == 0 && m.peer_id != null && m.peer_id.user_id != 0) {
                did = m.peer_id.user_id;
            }
            if (!isEligibleDm(account, did)) continue;
            int dk = dayKeyFromSec(m.date);
            if (dk < minKeep) continue;
            String mapKey = account + "_" + did;
            Set<Integer> set = DAY_MAP.get(mapKey);
            if (set == null) {
                set = ConcurrentHashMap.newKeySet();
                Set<Integer> prev = DAY_MAP.putIfAbsent(mapKey, set);
                if (prev != null) set = prev;
            }
            if (set.add(dk)) {
                changed = true;
            }
        }
        if (changed) {
            scheduleSave();
        }
    }

    public static StreakInfo getStreak(int account, long dialogId) {
        if (!PixelGramConfig.dmStreaksEnabled || dialogId <= 0) return null;
        if (!isEligibleDm(account, dialogId)) return null;
        ensureLoaded();
        Set<Integer> set = DAY_MAP.get(account + "_" + dialogId);
        if (set == null || set.size() < 2) return null;
        int today = todayKey();
        boolean hasToday = set.contains(today);
        int cursor = hasToday ? today : (set.contains(today - 1) ? today - 1 : Integer.MIN_VALUE);
        if (cursor == Integer.MIN_VALUE) return null;
        int count = 0;
        while (set.contains(cursor)) {
            count++;
            cursor--;
            if (count >= MAX_DAYS_KEEP) break;
        }
        if (count < 2) return null;
        return new StreakInfo(count, hasToday);
    }

    public static String formatBadge(int account, long dialogId) {
        StreakInfo info = getStreak(account, dialogId);
        if (info == null) return null;
        return (info.activeToday ? "\uD83D\uDD25" : "\u23F3") + info.days;
    }

    private static void scheduleSave() {
        if (!SAVE_SCHEDULED.compareAndSet(false, true)) return;
        SAVE_EXEC.execute(() -> {
            try {
                Thread.sleep(2500L);
            } catch (InterruptedException ignored) {
            }
            SAVE_SCHEDULED.set(false);
            saveNow();
        });
    }

    private static void saveNow() {
        SharedPreferences p = getPrefs();
        if (p == null) return;
        int minKeep = todayKey() - MAX_DAYS_KEEP;
        SharedPreferences.Editor ed = p.edit();
        for (Map.Entry<String, Set<Integer>> entry : DAY_MAP.entrySet()) {
            Set<Integer> set = entry.getValue();
            if (set == null || set.isEmpty()) {
                ed.remove(entry.getKey());
                continue;
            }
            ArrayList<Integer> kept = new ArrayList<>();
            for (Integer d : set) {
                if (d != null && d >= minKeep) {
                    kept.add(d);
                }
            }
            if (kept.isEmpty()) {
                ed.remove(entry.getKey());
            } else {
                ed.putString(entry.getKey(), TextUtils.join(",", kept));
            }
        }
        ed.apply();
    }
}
