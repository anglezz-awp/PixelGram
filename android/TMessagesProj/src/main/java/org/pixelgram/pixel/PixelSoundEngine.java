package org.pixelgram.pixel;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.SoundPool;
import android.os.Build;

import org.pixelgram.PixelGramConfig;
import org.telegram.messenger.ApplicationLoader;

import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Clean, subtle acoustic UI feedback engine powered by SoundPool.
 * Uses pure Hann-windowed sine pulses (no harsh white noise or clipping distortion).
 */
public final class PixelSoundEngine {

    private static final int SAMPLE_RATE = 48000;
    private static final ExecutorService INIT_EXEC = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "pixelgram-sfx-init");
        t.setDaemon(true);
        return t;
    });

    private static volatile SoundPool soundPool;
    private static volatile boolean initialized = false;
    private static volatile int idTap = 0;
    private static volatile int idSwitchOn = 0;
    private static volatile int idSwitchOff = 0;
    private static volatile int idSuccess = 0;
    private static volatile int idRecordSend = 0;
    private static volatile int idBack = 0;
    private static volatile int idMenu = 0;
    private static volatile int idTab = 0;

    private static final class PendingPlay {
        final int slot;
        final float gain;
        final long timeMs;

        PendingPlay(int slot, float gain, long timeMs) {
            this.slot = slot;
            this.gain = gain;
            this.timeMs = timeMs;
        }
    }

    private static final ConcurrentHashMap<Integer, Long> LAST_PLAY_MS = new ConcurrentHashMap<>();
    private static final java.util.Set<Integer> LOADED_IDS = java.util.Collections.newSetFromMap(new ConcurrentHashMap<>());
    private static final int KEY_TAP = 1, KEY_SW_ON = 2, KEY_SW_OFF = 3, KEY_SUCCESS = 4, KEY_REC_SEND = 5, KEY_BACK = 6, KEY_MENU = 7, KEY_TAB = 8;
    private static final java.util.concurrent.atomic.AtomicReference<PendingPlay> PENDING_PLAY = new java.util.concurrent.atomic.AtomicReference<>();
    private static volatile long lastInitFailMs = 0L;

    private PixelSoundEngine() {
    }

    public static void playTap() {
        if (!PixelGramConfig.pixelSoundsEnabled) return;
        playSound(KEY_TAP, idTap, 0.55f, 40L);
    }

    public static void playToggle(boolean on) {
        if (!PixelGramConfig.pixelSoundsEnabled) return;
        playSound(on ? KEY_SW_ON : KEY_SW_OFF, on ? idSwitchOn : idSwitchOff, 0.65f, 35L);
    }

    public static void playSuccess() {
        if (!PixelGramConfig.pixelSoundsEnabled) return;
        playSound(KEY_SUCCESS, idSuccess, 0.60f, 90L);
    }

    public static void playSwipeCancelWhoosh() {
        // Intentionally silent
    }

    public static void playRecordSend() {
        if (!PixelGramConfig.pixelSoundsEnabled) return;
        playSound(KEY_REC_SEND, idRecordSend, 0.62f, 70L);
    }

    public static void playBack() {
        if (!PixelGramConfig.pixelSoundsEnabled) return;
        playSound(KEY_BACK, idBack, 0.50f, 50L);
    }

    public static void playMenu() {
        if (!PixelGramConfig.pixelSoundsEnabled) return;
        playSound(KEY_MENU, idMenu, 0.52f, 45L);
    }

    public static void playTab() {
        if (!PixelGramConfig.pixelSoundsEnabled) return;
        playSound(KEY_TAB, idTab, 0.56f, 45L);
    }

    private static int soundIdForSlot(int slot) {
        switch (slot) {
            case KEY_TAP: return idTap;
            case KEY_SW_ON: return idSwitchOn;
            case KEY_SW_OFF: return idSwitchOff;
            case KEY_SUCCESS: return idSuccess;
            case KEY_REC_SEND: return idRecordSend;
            case KEY_BACK: return idBack;
            case KEY_MENU: return idMenu;
            case KEY_TAB: return idTab;
            default: return 0;
        }
    }

    private static void playSound(int slot, int soundId, float gain, long cooldownMs) {
        if (PixelGramConfig.pixelSoundVolume <= 0) return;
        ensureInit();
        SoundPool sp = soundPool;
        long now = android.os.SystemClock.uptimeMillis();
        if (sp == null || soundId == 0 || !LOADED_IDS.contains(soundId)) {
            PENDING_PLAY.set(new PendingPlay(slot, gain, now));
            return;
        }
        Long prev = LAST_PLAY_MS.get(soundId);
        if (prev != null && now - prev < cooldownMs) return;
        LAST_PLAY_MS.put(soundId, now);
        float vol = Math.max(0.03f, Math.min(0.85f, (PixelGramConfig.pixelSoundVolume / 100f) * gain));
        try {
            sp.play(soundId, vol, vol, 1, 0, 1.0f);
        } catch (Throwable ignored) {
        }
    }

    private static volatile boolean initializing = false;

    private static void ensureInit() {
        if (initialized || initializing) return;
        long failAt = lastInitFailMs;
        if (failAt > 0L && android.os.SystemClock.uptimeMillis() - failAt < 5000L) return;
        synchronized (PixelSoundEngine.class) {
            if (initialized || initializing) return;
            Context ctxCheck = ApplicationLoader.applicationContext;
            if (ctxCheck == null) return;
            initializing = true;
            INIT_EXEC.execute(() -> {
                SoundPool sp = null;
                try {
                    Context ctx = ApplicationLoader.applicationContext;
                    if (ctx == null) return;
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                        sp = new SoundPool.Builder()
                                .setMaxStreams(4)
                                .setAudioAttributes(new AudioAttributes.Builder()
                                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                        .build())
                                .build();
                    } else {
                        sp = new SoundPool(4, AudioManager.STREAM_SYSTEM, 0);
                    }
                    cleanOldDir(new File(ctx.getCacheDir(), "pg_sfx"));
                    cleanOldDir(new File(ctx.getCacheDir(), "pg_sfx_v2"));
                    File dir = new File(ctx.getCacheDir(), "pg_sfx_v3");
                    if (!dir.exists()) dir.mkdirs();

                    // Ultra-clean, subtle woodblock / waterdrop acoustic tones (zero noise, zero distortion)
                    LOADED_IDS.clear();
                    sp.setOnLoadCompleteListener((pool, sampleId, status) -> {
                        if (status == 0) {
                            LOADED_IDS.add(sampleId);
                            PendingPlay p = PENDING_PLAY.get();
                            if (p != null && sampleId == soundIdForSlot(p.slot) && PENDING_PLAY.compareAndSet(p, null)
                                    && PixelGramConfig.pixelSoundsEnabled && PixelGramConfig.pixelSoundVolume > 0) {
                                long now = android.os.SystemClock.uptimeMillis();
                                if (now - p.timeMs <= 500L) {
                                    LAST_PLAY_MS.put(sampleId, now);
                                    float vol = Math.max(0.03f, Math.min(0.85f, (PixelGramConfig.pixelSoundVolume / 100f) * p.gain));
                                    try { pool.play(sampleId, vol, vol, 1, 0, 1.0f); } catch (Throwable ignored) {}
                                }
                            }
                        }
                    });
                    idTap = loadWav(sp, new File(dir, "tap.wav"), synthSoftDrop(12, 320f, 190f, 0.24f));
                    idSwitchOn = loadWav(sp, new File(dir, "sw_on.wav"), synthTwoNote(26, 392f, 523.25f, 0.22f));
                    idSwitchOff = loadWav(sp, new File(dir, "sw_off.wav"), synthTwoNote(24, 440f, 329.63f, 0.20f));
                    idSuccess = loadWav(sp, new File(dir, "success.wav"), synthWarmBell());
                    idRecordSend = loadWav(sp, new File(dir, "rec_send.wav"), synthSoftDrop(28, 340f, 580f, 0.24f));
                    idBack = loadWav(sp, new File(dir, "back.wav"), synthSoftDrop(14, 280f, 165f, 0.20f));
                    idMenu = loadWav(sp, new File(dir, "menu.wav"), synthSoftDrop(14, 420f, 290f, 0.20f));
                    idTab = loadWav(sp, new File(dir, "tab.wav"), synthSoftDrop(13, 240f, 145f, 0.24f));
                    soundPool = sp;
                    initialized = true;
                    PendingPlay p = PENDING_PLAY.get();
                    int pendingId = p != null ? soundIdForSlot(p.slot) : 0;
                    if (pendingId != 0 && LOADED_IDS.contains(pendingId) && PENDING_PLAY.compareAndSet(p, null)
                            && PixelGramConfig.pixelSoundsEnabled && PixelGramConfig.pixelSoundVolume > 0) {
                        long now = android.os.SystemClock.uptimeMillis();
                        if (now - p.timeMs <= 500L) {
                            LAST_PLAY_MS.put(pendingId, now);
                            float vol = Math.max(0.03f, Math.min(0.85f, (PixelGramConfig.pixelSoundVolume / 100f) * p.gain));
                            try { sp.play(pendingId, vol, vol, 1, 0, 1.0f); } catch (Throwable ignored) {}
                        }
                    }
                } catch (Throwable ignored) {
                    lastInitFailMs = android.os.SystemClock.uptimeMillis();
                    if (sp != null && soundPool != sp) {
                        try { sp.release(); } catch (Throwable ignored2) {}
                    }
                } finally {
                    initializing = false;
                }
            });
        }
    }

    private static void cleanOldDir(File dir) {
        if (!dir.exists()) return;
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) f.delete();
        }
        dir.delete();
    }

    private static int loadWav(SoundPool sp, File file, short[] pcm) {
        try (FileOutputStream fos = new FileOutputStream(file)) {
            int dataBytes = pcm.length * 2;
            byte[] header = new byte[44];
            header[0] = 'R'; header[1] = 'I'; header[2] = 'F'; header[3] = 'F';
            writeIntLE(header, 4, 36 + dataBytes);
            header[8] = 'W'; header[9] = 'A'; header[10] = 'V'; header[11] = 'E';
            header[12] = 'f'; header[13] = 'm'; header[14] = 't'; header[15] = ' ';
            writeIntLE(header, 16, 16);
            writeShortLE(header, 20, (short) 1);
            writeShortLE(header, 22, (short) 1);
            writeIntLE(header, 24, SAMPLE_RATE);
            writeIntLE(header, 28, SAMPLE_RATE * 2);
            writeShortLE(header, 32, (short) 2);
            writeShortLE(header, 34, (short) 16);
            header[36] = 'd'; header[37] = 'a'; header[38] = 't'; header[39] = 'a';
            writeIntLE(header, 40, dataBytes);
            fos.write(header);
            byte[] buf = new byte[dataBytes];
            for (int i = 0; i < pcm.length; i++) {
                buf[i * 2] = (byte) (pcm[i] & 0xFF);
                buf[i * 2 + 1] = (byte) ((pcm[i] >> 8) & 0xFF);
            }
            fos.write(buf);
            fos.flush();
            return sp.load(file.getAbsolutePath(), 1);
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static void writeIntLE(byte[] b, int off, int v) {
        b[off] = (byte) (v & 0xFF);
        b[off + 1] = (byte) ((v >> 8) & 0xFF);
        b[off + 2] = (byte) ((v >> 16) & 0xFF);
        b[off + 3] = (byte) ((v >> 24) & 0xFF);
    }

    private static void writeShortLE(byte[] b, int off, short v) {
        b[off] = (byte) (v & 0xFF);
        b[off + 1] = (byte) ((v >> 8) & 0xFF);
    }

    private static short[] synthSoftDrop(int durationMs, float fStart, float fEnd, float amp) {
        int count = (SAMPLE_RATE * durationMs) / 1000;
        short[] out = new short[count];
        double phase = 0.0;
        for (int i = 0; i < count; i++) {
            double t = (double) i / count;
            // Smooth raised-cosine fade-in + exponential decay (zero click artifacts)
            double attack = t < 0.18 ? 0.5 * (1.0 - Math.cos(Math.PI * t / 0.18)) : 1.0;
            double decay = Math.exp(-4.2 * t) * (1.0 - Math.pow(t, 4.0));
            double env = attack * decay;
            double freq = fEnd + (fStart - fEnd) * (1.0 - t) * (1.0 - t);
            phase += (2.0 * Math.PI * freq) / SAMPLE_RATE;
            double s = (Math.sin(phase) * 0.92 + Math.sin(phase * 2.0) * 0.08) * env * amp;
            out[i] = (short) (Math.max(-1.0, Math.min(1.0, s)) * Short.MAX_VALUE);
        }
        return out;
    }

    private static short[] synthTwoNote(int totalMs, float f1, float f2, float amp) {
        int count = (SAMPLE_RATE * totalMs) / 1000;
        short[] out = new short[count];
        int half = count / 2;
        double p1 = 0.0, p2 = 0.0;
        for (int i = 0; i < count; i++) {
            double s = 0.0;
            if (i < half + 180) {
                double t1 = (double) i / (half + 180);
                double a1 = t1 < 0.2 ? 0.5 * (1.0 - Math.cos(Math.PI * t1 / 0.2)) : 1.0;
                double d1 = Math.exp(-4.8 * t1) * (1.0 - Math.pow(t1, 4.0));
                p1 += (2.0 * Math.PI * f1) / SAMPLE_RATE;
                s += Math.sin(p1) * a1 * d1 * amp * 0.72;
            }
            if (i >= half - 80) {
                int j = i - (half - 80);
                int len2 = count - (half - 80);
                double t2 = (double) j / Math.max(1, len2);
                double a2 = t2 < 0.2 ? 0.5 * (1.0 - Math.cos(Math.PI * t2 / 0.2)) : 1.0;
                double d2 = Math.exp(-3.8 * t2) * (1.0 - Math.pow(t2, 4.0));
                p2 += (2.0 * Math.PI * f2) / SAMPLE_RATE;
                s += Math.sin(p2) * a2 * d2 * amp;
            }
            out[i] = (short) (Math.max(-1.0, Math.min(1.0, s)) * Short.MAX_VALUE);
        }
        return out;
    }

    private static short[] synthWarmBell() {
        int count = (SAMPLE_RATE * 110) / 1000;
        short[] out = new short[count];
        double[] freqs = new double[]{523.25, 659.25};
        int[] starts = new int[]{0, (SAMPLE_RATE * 32) / 1000};
        double[] phases = new double[2];
        for (int i = 0; i < count; i++) {
            double s = 0.0;
            for (int k = 0; k < 2; k++) {
                if (i < starts[k]) continue;
                int local = i - starts[k];
                double tk = (double) local / Math.max(1, count - starts[k]);
                double a = tk < 0.08 ? 0.5 * (1.0 - Math.cos(Math.PI * tk / 0.08)) : 1.0;
                double d = Math.exp(-3.6 * tk) * (1.0 - Math.pow(tk, 5.0));
                phases[k] += (2.0 * Math.PI * freqs[k]) / SAMPLE_RATE;
                s += Math.sin(phases[k]) * a * d * (k == 0 ? 0.16 : 0.20);
            }
            out[i] = (short) (Math.max(-1.0, Math.min(1.0, s)) * Short.MAX_VALUE);
        }
        return out;
    }
}
