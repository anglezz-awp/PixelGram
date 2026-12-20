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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Pixel Material sound synthesizer powered by SoundPool for zero-latency, click-free polyphonic playback.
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

    private PixelSoundEngine() {
    }

    public static void playTap() {
        if (!PixelGramConfig.pixelSoundsEnabled) return;
        playSound(idTap, 0.85f);
    }

    public static void playToggle(boolean on) {
        if (!PixelGramConfig.pixelSoundsEnabled) return;
        playSound(on ? idSwitchOn : idSwitchOff, 1.0f);
    }

    public static void playSuccess() {
        if (!PixelGramConfig.pixelSoundsEnabled) return;
        playSound(idSuccess, 1.0f);
    }

    public static void playSwipeCancelWhoosh() {
        // Removed per user request
    }

    public static void playRecordSend() {
        if (!PixelGramConfig.pixelSoundsEnabled) return;
        playSound(idRecordSend, 1.0f);
    }

    public static void playBack() {
        if (!PixelGramConfig.pixelSoundsEnabled) return;
        playSound(idBack, 0.9f);
    }

    public static void playMenu() {
        if (!PixelGramConfig.pixelSoundsEnabled) return;
        playSound(idMenu, 0.9f);
    }

    public static void playTab() {
        if (!PixelGramConfig.pixelSoundsEnabled) return;
        playSound(idTab, 0.95f);
    }

    private static volatile long lastPlayMs = 0L;

    private static void playSound(int soundId, float gain) {
        ensureInit();
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastPlayMs < 40L) return;
        lastPlayMs = now;
        SoundPool sp = soundPool;
        if (sp == null || soundId == 0) return;
        float vol = Math.max(0.08f, Math.min(1.0f, (PixelGramConfig.pixelSoundVolume / 100f) * gain));
        try {
            sp.play(soundId, vol, vol, 1, 0, 1.0f);
        } catch (Throwable ignored) {
        }
    }

    private static void ensureInit() {
        if (initialized) return;
        synchronized (PixelSoundEngine.class) {
            if (initialized) return;
            initialized = true;
            INIT_EXEC.execute(() -> {
                try {
                    Context ctx = ApplicationLoader.applicationContext;
                    if (ctx == null) return;
                    SoundPool sp;
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                        sp = new SoundPool.Builder()
                                .setMaxStreams(6)
                                .setAudioAttributes(new AudioAttributes.Builder()
                                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                        .build())
                                .build();
                    } else {
                        sp = new SoundPool(6, AudioManager.STREAM_SYSTEM, 0);
                    }
                    File dir = new File(ctx.getCacheDir(), "pg_sfx");
                    if (!dir.exists()) dir.mkdirs();

                    idTap = loadWav(sp, new File(dir, "tap.wav"), synthesizePop(18, 460f, 780f, 0.36f));
                    idSwitchOn = loadWav(sp, new File(dir, "sw_on.wav"), synthesizePop(26, 540f, 1020f, 0.42f));
                    idSwitchOff = loadWav(sp, new File(dir, "sw_off.wav"), synthesizePop(24, 720f, 360f, 0.38f));
                    idSuccess = loadWav(sp, new File(dir, "success.wav"), synthesizeDualChime());
                    idRecordSend = loadWav(sp, new File(dir, "rec_send.wav"), synthesizePop(32, 620f, 1180f, 0.42f));
                    idBack = loadWav(sp, new File(dir, "back.wav"), synthesizePop(22, 580f, 300f, 0.36f));
                    idMenu = loadWav(sp, new File(dir, "menu.wav"), synthesizePop(20, 520f, 920f, 0.36f));
                    idTab = loadWav(sp, new File(dir, "tab.wav"), synthesizePop(22, 380f, 240f, 0.38f));
                    soundPool = sp;
                } catch (Throwable ignored) {
                }
            });
        }
    }

    private static int loadWav(SoundPool sp, File file, short[] pcm) {
        try (FileOutputStream fos = new FileOutputStream(file)) {
            int dataBytes = pcm.length * 2;
            int totalBytes = 36 + dataBytes;
            byte[] header = new byte[44];
            header[0] = 'R'; header[1] = 'I'; header[2] = 'F'; header[3] = 'F';
            writeIntLE(header, 4, totalBytes);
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

    private static short[] synthesizePop(int durationMs, float fStart, float fEnd, float amplitude) {
        int count = (SAMPLE_RATE * durationMs) / 1000;
        short[] out = new short[count];
        double phase = 0.0;
        for (int i = 0; i < count; i++) {
            double t = (double) i / count;
            double env = Math.sin(Math.min(1.0, t * 5.0) * (Math.PI / 2.0)) * Math.pow(1.0 - t, 2.2);
            double freq = fStart + (fEnd - fStart) * t;
            phase += (2.0 * Math.PI * freq) / SAMPLE_RATE;
            double wave = Math.sin(phase) * 0.85 + Math.sin(phase * 2.0) * 0.15;
            out[i] = (short) (wave * env * amplitude * Short.MAX_VALUE);
        }
        return out;
    }

    private static short[] synthesizeDualChime() {
        int totalMs = 115;
        int count = (SAMPLE_RATE * totalMs) / 1000;
        short[] out = new short[count];
        int split = (SAMPLE_RATE * 46) / 1000;
        double phase1 = 0.0;
        double phase2 = 0.0;
        for (int i = 0; i < count; i++) {
            double sample = 0.0;
            double t1 = (double) i / count;
            double env1 = Math.sin(Math.min(1.0, t1 * 10.0) * (Math.PI / 2.0)) * Math.pow(Math.max(0.0, 1.0 - t1 * 1.4), 2.3);
            phase1 += (2.0 * Math.PI * 880.0) / SAMPLE_RATE;
            sample += Math.sin(phase1) * env1 * 0.25;

            if (i >= split) {
                double t2 = (double) (i - split) / (count - split);
                double env2 = Math.sin(Math.min(1.0, t2 * 9.0) * (Math.PI / 2.0)) * Math.pow(Math.max(0.0, 1.0 - t2), 2.1);
                phase2 += (2.0 * Math.PI * 1318.5) / SAMPLE_RATE;
                sample += Math.sin(phase2) * env2 * 0.30;
            }
            out[i] = (short) (Math.max(-1.0, Math.min(1.0, sample)) * Short.MAX_VALUE);
        }
        return out;
    }

    /**
     * Generates an airy downward swoosh ("пшиииух") combining filtered breath noise
     * and a fast descending sine sweep from 1650 Hz down to 220 Hz over ~215 ms.
     */
    private static short[] synthesizeSwipeWhoosh() {
        int durationMs = 260;
        int count = (SAMPLE_RATE * durationMs) / 1000;
        short[] out = new short[count];
        java.util.Random rng = new java.util.Random(42L);
        double lpNoise = 0.0;
        double prevLp = 0.0;
        double phase = 0.0;
        for (int i = 0; i < count; i++) {
            double t = (double) i / count;
            // Quick swell then long airy tail ("пшиииух")
            double env = Math.sin(Math.min(1.0, t * 5.0) * (Math.PI / 2.0)) * Math.pow(1.0 - t, 1.35);

            // Airy noise sweep (decreasing lowpass cutoff as swipe finishes)
            double white = (rng.nextDouble() * 2.0 - 1.0);
            double alpha = 0.44 * (1.0 - t * 0.72) + 0.06;
            lpNoise = lpNoise + alpha * (white - lpNoise);
            double hpAir = lpNoise - 0.50 * prevLp;
            prevLp = lpNoise;

            // Expressive downward pitch glide 1950 -> 190 Hz
            double freq = 1950.0 * Math.pow(0.097, t);
            phase += (2.0 * Math.PI * freq) / SAMPLE_RATE;
            double tone = Math.sin(phase) * 0.34 * Math.pow(1.0 - t, 1.45);

            double sample = (hpAir * 1.15 + tone) * env * 0.90;
            out[i] = (short) (Math.max(-1.0, Math.min(1.0, sample)) * Short.MAX_VALUE);
        }
        return out;
    }
}
