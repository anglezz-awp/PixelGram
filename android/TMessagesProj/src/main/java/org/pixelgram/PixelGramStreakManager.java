package org.pixelgram;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * TikTok-style DM chat streak tracker ("огоньки").
 * Resolves exact uninterrupted streaks against Telegram server history (regular messages only,
 * walking backward with offset_date + limit=20 until the first confirmed gap day) so Android
 * and Desktop (Windows/Linux) always agree 100%.
 */
public final class PixelGramStreakManager {

    private static final String PREFS_NAME = "pixelgram_dm_streaks_v3";
    private static final String RESOLVED_PREFIX = "r_";
    private static final int MAX_DAYS_KEEP = 420;
    private static final long MIN_TIMESTAMP_SEC = 1_400_000_000L;
    private static final int FETCH_LIMIT = 100;
    private static final int MAX_STEPS_PER_PEER = 420;
    private static final int MAX_QUEUE_PEERS = 40;
    private static final long STEP_DELAY_MS = 300L;

    private static final ExecutorService SAVE_EXEC = Executors.newSingleThreadExecutor();
    private static final ConcurrentHashMap<String, Set<Integer>> DAY_MAP = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Integer> RESOLVED_MAP = new ConcurrentHashMap<>();
    private static final AtomicBoolean SAVE_SCHEDULED = new AtomicBoolean(false);
    private static volatile boolean loaded = false;

    private static final Object RESOLVE_LOCK = new Object();
    private static final ArrayDeque<ResolveTask> RESOLVE_QUEUE = new ArrayDeque<>();
    private static final Set<String> QUEUED_KEYS = ConcurrentHashMap.newKeySet();
    private static boolean resolverRunning = false;
    private static volatile boolean floodStopped = false;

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

    private static final class ResolveTask {
        final int account;
        final long dialogId;
        final String key;

        ResolveTask(int account, long dialogId, String key) {
            this.account = account;
            this.dialogId = dialogId;
            this.key = key;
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
                String k = entry.getKey();
                Object val = entry.getValue();
                if (k.startsWith(RESOLVED_PREFIX) && val instanceof Integer) {
                    int rDay = (Integer) val;
                    if (rDay >= minKeep) {
                        RESOLVED_MAP.put(k.substring(RESOLVED_PREFIX.length()), rDay);
                    }
                    continue;
                }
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
                    DAY_MAP.put(k, set);
                }
            }
        }
    }

    public static int dayKeyFromSec(long dateSec) {
        long ms = dateSec * 1000L;
        long offset = TimeZone.getDefault().getOffset(ms);
        return (int) Math.floor((double) (ms + offset) / 86_400_000.0);
    }

    public static int todayKey() {
        return dayKeyFromSec(System.currentTimeMillis() / 1000L);
    }

    public static int unixStartOfLocalDay(int epochDay) {
        Calendar utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        utc.setTimeInMillis((long) epochDay * 86_400_000L);
        Calendar local = Calendar.getInstance();
        local.clear();
        local.set(
                utc.get(Calendar.YEAR),
                utc.get(Calendar.MONTH),
                utc.get(Calendar.DAY_OF_MONTH),
                0, 0, 0
        );
        return (int) (local.getTimeInMillis() / 1000L);
    }

    private static boolean isEligibleDm(int account, long dialogId) {
        if (dialogId <= 0) return false;
        if (dialogId == 777000L || dialogId == 42777L || dialogId == 333000L) return false;
        try {
            org.telegram.tlgen.TLGen_User u = MessagesController.getInstance(account).getUser(dialogId);
            if (u != null) {
                if (u.bot || UserObject.isUserSelf(u) || UserObject.isDeleted(u) || MessagesController.isSupportUser(u)) {
                    return false;
                }
            }
        } catch (Throwable ignored) {
        }
        return true;
    }

    private static boolean isRegularMessage(TLRPC.Message m) {
        return m != null
                && m.date >= MIN_TIMESTAMP_SEC
                && !(m instanceof TLRPC.TL_messageService)
                && !(m instanceof TLRPC.TL_messageEmpty);
    }

    public static void recordMessage(int account, long dialogId, long dateSec) {
        if (!PixelGramConfig.dmStreaksEnabled || dateSec < MIN_TIMESTAMP_SEC) return;
        if (!isEligibleDm(account, dialogId)) return;
        ensureLoaded();
        int dk = dayKeyFromSec(dateSec);
        int today = todayKey();
        int minKeep = today - MAX_DAYS_KEEP;
        if (dk < minKeep || dk > today + 1) return;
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
        maybeResolveStreak(account, dialogId, (int) dateSec);
    }

    public static void recordMessages(int account, List<TLRPC.Message> messages) {
        if (!PixelGramConfig.dmStreaksEnabled || messages == null || messages.isEmpty()) return;
        ensureLoaded();
        int today = todayKey();
        int minKeep = today - MAX_DAYS_KEEP;
        boolean changed = false;
        for (int i = 0; i < messages.size(); i++) {
            TLRPC.Message m = messages.get(i);
            if (!isRegularMessage(m)) continue;
            long did = m.dialog_id;
            if (did == 0 && m.peer_id != null && m.peer_id.user_id != 0) {
                did = m.peer_id.user_id;
            }
            if (!isEligibleDm(account, did)) continue;
            int dk = dayKeyFromSec(m.date);
            if (dk < minKeep || dk > today + 1) continue;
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
            if (dk >= today - 1) {
                maybeResolveStreak(account, did, m.date);
            }
        }
        if (changed) {
            scheduleSave();
        }
    }

    public static void maybeResolveStreak(int account, long dialogId, int hintDateSec) {
        if (!PixelGramConfig.dmStreaksEnabled || floodStopped || dialogId <= 0) return;
        if (!isEligibleDm(account, dialogId)) return;
        ensureLoaded();
        String key = account + "_" + dialogId;
        if (QUEUED_KEYS.contains(key)) return;

        int today = todayKey();
        Integer rDay = RESOLVED_MAP.get(key);
        if (rDay != null && rDay >= today - 1) return;

        Set<Integer> set = DAY_MAP.get(key);
        boolean active = set != null && (set.contains(today) || set.contains(today - 1));
        if (!active && hintDateSec >= MIN_TIMESTAMP_SEC) {
            int hd = dayKeyFromSec(hintDateSec);
            active = (hd >= today - 1 && hd <= today + 1);
        }
        if (!active) return;

        synchronized (RESOLVE_LOCK) {
            if (QUEUED_KEYS.size() >= MAX_QUEUE_PEERS || !QUEUED_KEYS.add(key)) {
                return;
            }
            RESOLVE_QUEUE.addLast(new ResolveTask(account, dialogId, key));
            if (!resolverRunning) {
                resolverRunning = true;
                AndroidUtilities.runOnUIThread(PixelGramStreakManager::runNextResolve, 150L);
            }
        }
    }

    private static void runNextResolve() {
        ResolveTask task;
        synchronized (RESOLVE_LOCK) {
            if (floodStopped || RESOLVE_QUEUE.isEmpty()) {
                resolverRunning = false;
                return;
            }
            task = RESOLVE_QUEUE.removeFirst();
        }
        continueResolve(task, 0, 0);
    }

    private static void finishResolveTask(String key, boolean markResolved, int resolvedDay) {
        if (markResolved) {
            RESOLVED_MAP.put(key, resolvedDay);
            scheduleSave();
        }
        AndroidUtilities.runOnUIThread(PixelGramStreakManager::runNextResolve, STEP_DELAY_MS);
    }

    private static void continueResolve(ResolveTask task, int step, int fallbackOffsetId) {
        if (floodStopped) {
            synchronized (RESOLVE_LOCK) {
                resolverRunning = false;
            }
            return;
        }
        if (!isEligibleDm(task.account, task.dialogId)) {
            finishResolveTask(task.key, false, 0);
            return;
        }
        org.telegram.tlgen.TLGen_InputPeer inputPeer;
        try {
            inputPeer = MessagesController.getInstance(task.account).getInputPeer(task.dialogId);
        } catch (Throwable ignored) {
            inputPeer = null;
        }
        if (inputPeer == null || inputPeer instanceof org.telegram.tlgen.TLGen_InputPeer_inputPeerEmpty) {
            finishResolveTask(task.key, false, 0);
            return;
        }

        int today = todayKey();
        int minKeep = today - MAX_DAYS_KEEP;
        Integer rDay = RESOLVED_MAP.get(task.key);
        if (rDay != null && rDay >= today - 1) {
            finishResolveTask(task.key, false, 0);
            return;
        }

        Set<Integer> existing = DAY_MAP.get(task.key);
        boolean hasToday = existing != null && existing.contains(today);
        boolean hasYesterday = existing != null && existing.contains(today - 1);

        int prevCursor;
        int offsetId = 0;
        int offsetDate = 0;
        if (fallbackOffsetId > 0) {
            prevCursor = hasToday ? today : (hasYesterday ? (today - 1) : today);
            if (existing != null) {
                while (existing.contains(prevCursor)) prevCursor--;
            }
            offsetId = fallbackOffsetId;
            offsetDate = 0;
        } else if (hasToday) {
            prevCursor = today;
            while (existing.contains(prevCursor)) prevCursor--;
            offsetDate = unixStartOfLocalDay(prevCursor + 1);
        } else if (hasYesterday && step > 0) {
            prevCursor = today - 1;
            while (existing.contains(prevCursor)) prevCursor--;
            offsetDate = unixStartOfLocalDay(prevCursor + 1);
        } else {
            prevCursor = today;
            offsetId = 0;
            offsetDate = 0;
        }

        if (prevCursor < minKeep || step >= MAX_STEPS_PER_PEER) {
            finishResolveTask(task.key, true, today);
            return;
        }

        final int fPrevCursor = prevCursor;
        final int fOffsetDate = offsetDate;

        org.telegram.tlgen.TLMethod_messages_getHistory req = new org.telegram.tlgen.TLMethod_messages_getHistory();
        req.peer = inputPeer;
        req.offset_id = offsetId;
        req.offset_date = offsetDate;
        req.add_offset = 0;
        req.limit = FETCH_LIMIT;
        req.max_id = 0;
        req.min_id = 0;
        req.hash = 0;

        ConnectionsManager.getInstance(task.account).sendRequest(req, (response, error) -> {
            if (error != null) {
                if (error.text != null && error.text.startsWith("FLOOD_WAIT_")) {
                    floodStopped = true;
                    synchronized (RESOLVE_LOCK) {
                        RESOLVE_QUEUE.clear();
                        resolverRunning = false;
                    }
                    return;
                }
                finishResolveTask(task.key, false, 0);
                return;
            }
            if (!(response instanceof org.telegram.tlgen.TLGen_messages_Messages)) {
                finishResolveTask(task.key, false, 0);
                return;
            }
            org.telegram.tlgen.TLGen_messages_Messages res = (org.telegram.tlgen.TLGen_messages_Messages) response;
            int msgCount = res.messages != null ? res.messages.size() : 0;
            int oldestId = 0;
            int oldestDay = Integer.MAX_VALUE;
            boolean anyNewDays = false;

            Set<Integer> set = DAY_MAP.get(task.key);
            if (set == null) {
                set = ConcurrentHashMap.newKeySet();
                Set<Integer> prev = DAY_MAP.putIfAbsent(task.key, set);
                if (prev != null) set = prev;
            }

            if (res.messages != null) {
                for (int i = 0; i < res.messages.size(); i++) {
                    TLRPC.Message m = res.messages.get(i);
                    if (m == null || m.date < MIN_TIMESTAMP_SEC) continue;
                    int day = dayKeyFromSec(m.date);
                    if (day < oldestDay) oldestDay = day;
                    if (oldestId == 0 || m.id < oldestId) oldestId = m.id;
                    if (isRegularMessage(m) && day >= minKeep && day <= today + 1) {
                        if (set.add(day)) {
                            anyNewDays = true;
                        }
                    }
                }
            }

            boolean nowHasToday = set.contains(today);
            boolean nowHasYesterday = set.contains(today - 1);
            boolean hasActive = nowHasToday || nowHasYesterday;
            int newCursor = today;
            if (hasActive) {
                newCursor = nowHasToday ? today : (today - 1);
                while (set.contains(newCursor)) newCursor--;
            }

            if (anyNewDays) {
                scheduleSave();
                AndroidUtilities.runOnUIThread(() -> {
                    try {
                        NotificationCenter.getInstance(task.account).postNotificationName(NotificationCenter.dialogsNeedReload);
                    } catch (Throwable ignored) {
                    }
                });
            }

            boolean confirmedGap = (oldestDay < newCursor) || (msgCount < FETCH_LIMIT);
            boolean done = (msgCount == 0)
                    || !hasActive
                    || (newCursor < minKeep)
                    || (step + 1 >= MAX_STEPS_PER_PEER)
                    || ((fOffsetDate > 0 || step > 0) && newCursor >= fPrevCursor && confirmedGap)
                    || (step == 0 && fOffsetDate == 0 && confirmedGap);

            if (done) {
                if (hasActive) {
                    AndroidUtilities.runOnUIThread(() -> {
                        try {
                            NotificationCenter.getInstance(task.account).postNotificationName(NotificationCenter.dialogsNeedReload);
                        } catch (Throwable ignored) {
                        }
                    });
                }
                finishResolveTask(task.key, true, today);
                return;
            }

            int nextFallbackId = 0;
            if (newCursor >= fPrevCursor) {
                if (oldestId > 0 && oldestId != fallbackOffsetId) {
                    nextFallbackId = oldestId;
                } else {
                    finishResolveTask(task.key, true, today);
                    return;
                }
            }

            final int fNextFallbackId = nextFallbackId;
            AndroidUtilities.runOnUIThread(() -> continueResolve(task, step + 1, fNextFallbackId), STEP_DELAY_MS);
        });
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
        for (Map.Entry<String, Integer> entry : RESOLVED_MAP.entrySet()) {
            Integer rDay = entry.getValue();
            if (rDay != null && rDay >= minKeep) {
                ed.putInt(RESOLVED_PREFIX + entry.getKey(), rDay);
            } else {
                ed.remove(RESOLVED_PREFIX + entry.getKey());
            }
        }
        ed.apply();
    }
}
