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
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Tactile ceramic/soft-mechanical UI sound synthesizer powered by SoundPool.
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

    private static final ConcurrentHashMap<Integer, Long> LAST_PLAY_MS = new ConcurrentHashMap<>();

    private PixelSoundEngine() {
    }

    public static void playTap() {
        if (!PixelGramConfig.pixelSoundsEnabled) return;
        playSound(idTap, 0.78f, 35L);
    }

    public static void playToggle(boolean on) {
        if (!PixelGramConfig.pixelSoundsEnabled) return;
        playSound(on ? idSwitchOn : idSwitchOff, 0.90f, 30L);
    }

    public static void playSuccess() {
        if (!PixelGramConfig.pixelSoundsEnabled) return;
        playSound(idSuccess, 0.88f, 80L);
    }

    public static void playSwipeCancelWhoosh() {
        // Removed per user request
    }

    public static void playRecordSend() {
        if (!PixelGramConfig.pixelSoundsEnabled) return;
        playSound(idRecordSend, 0.90f, 60L);
    }

    public static void playBack() {
        if (!PixelGramConfig.pixelSoundsEnabled) return;
        playSound(idBack, 0.75f, 45L);
    }

    public static void playMenu() {
        if (!PixelGramConfig.pixelSoundsEnabled) return;
        playSound(idMenu, 0.78f, 40L);
    }

    public static void playTab() {
        if (!PixelGramConfig.pixelSoundsEnabled) return;
        playSound(idTab, 0.84f, 45L);
    }

    private static void playSound(int soundId, float gain, long cooldownMs) {
        ensureInit();
        SoundPool sp = soundPool;
        if (sp == null || soundId == 0) return;
        long now = android.os.SystemClock.uptimeMillis();
        Long prev = LAST_PLAY_MS.get(soundId);
        if (prev != null && now - prev < cooldownMs) return;
        LAST_PLAY_MS.put(soundId, now);
        float vol = Math.max(0.05f, Math.min(1.0f, (PixelGramConfig.pixelSoundVolume / 100f) * gain));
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
                    File oldDir = new File(ctx.getCacheDir(), "pg_sfx");
                    if (oldDir.exists()) {
                        File[] oldFiles = oldDir.listFiles();
                        if (oldFiles != null) {
                            for (File f : oldFiles) f.delete();
                        }
                        oldDir.delete();
                    }
                    File dir = new File(ctx.getCacheDir(), "pg_sfx_v2");
                    if (!dir.exists()) dir.mkdirs();

                    idTap = loadWav(sp, new File(dir, "tap.wav"), synthesizeCeramicTick(14, 520f, 240f, 0.34f, 0.22f, 11L));
                    idSwitchOn = loadWav(sp, new File(dir, "sw_on.wav"), synthesizeMechanicalToggle(true));
                    idSwitchOff = loadWav(sp, new File(dir, "sw_off.wav"), synthesizeMechanicalToggle(false));
                    idSuccess = loadWav(sp, new File(dir, "success.wav"), synthesizeWarmChord());
                    idRecordSend = loadWav(sp, new File(dir, "rec_send.wav"), synthesizeSoftLift());
                    idBack = loadWav(sp, new File(dir, "back.wav"), synthesizeCeramicTick(18, 430f, 185f, 0.30f, 0.16f, 23L));
                    idMenu = loadWav(sp, new File(dir, "menu.wav"), synthesizeCeramicTick(16, 660f, 390f, 0.30f, 0.20f, 31L));
                    idTab = loadWav(sp, new File(dir, "tab.wav"), synthesizeCeramicTick(18, 300f, 140f, 0.42f, 0.18f, 47L));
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

    /**
     * Soft ceramic/wood tactile tick: ultra-short filtered transient + warm decaying body.
     */
    private static short[] synthesizeCeramicTick(int durationMs, float fStart, float fEnd,
                                                 float bodyAmp, float clickAmp, long seed) {
        int count = (SAMPLE_RATE * durationMs) / 1000;
        short[] out = new short[count];
        Random rng = new Random(seed);
        double phase = 0.0;
        double lp = 0.0;
        double prevLp = 0.0;
        for (int i = 0; i < count; i++) {
            double t = (double) i / count;
            double attack = Math.min(1.0, i / 28.0);
            double bodyEnv = attack * Math.exp(-5.4 * t);
            double freq = fEnd + (fStart - fEnd) * Math.exp(-6.0 * t);
            phase += (2.0 * Math.PI * freq) / SAMPLE_RATE;
            double body = Math.sin(phase) * bodyEnv * bodyAmp;

            // Band-limited micro-transient (~2 ms) for tactile crispness without harshness
            double clickEnv = Math.exp(-26.0 * t);
            double n = rng.nextDouble() * 2.0 - 1.0;
            lp += 0.30 * (n - lp);
            double bp = lp - 0.55 * prevLp;
            prevLp = lp;
            double click = bp * clickEnv * clickAmp;

            double sample = Math.tanh((body + click) * 1.15);
            out[i] = (short) (sample * Short.MAX_VALUE);
        }
        return out;
    }

    /**
     * Subtle two-stage mechanical switch snap (ON lifts pitch, OFF settles lower).
     */
    private static short[] synthesizeMechanicalToggle(boolean on) {
        int totalMs = on ? 38 : 34;
        int count = (SAMPLE_RATE * totalMs) / 1000;
        short[] out = new short[count];
        int split = (SAMPLE_RATE * 11) / 1000;
        Random rng = new Random(on ? 101L : 202L);
        double p1 = 0.0, p2 = 0.0, lp = 0.0;
        for (int i = 0; i < count; i++) {
            double t = (double) i / count;
            double sample = 0.0;

            // Stage 1: soft tactile detent
            if (i < split + 220) {
                double t1 = (double) i / (split + 220);
                double env1 = Math.min(1.0, i / 18.0) * Math.exp(-7.5 * t1);
                p1 += (2.0 * Math.PI * (on ? 410.0 : 490.0)) / SAMPLE_RATE;
                double n = rng.nextDouble() * 2.0 - 1.0;
                lp += 0.25 * (n - lp);
                sample += (Math.sin(p1) * 0.24 + lp * 0.14) * env1;
            }

            // Stage 2: warm tonal settle
            if (i >= split) {
                double t2 = (double) (i - split) / (count - split);
                double env2 = Math.min(1.0, (i - split) / 36.0) * Math.exp(-5.0 * t2);
                double fStart = on ? 520.0 : 430.0;
                double fEnd = on ? 720.0 : 265.0;
                double freq = fEnd + (fStart - fEnd) * Math.exp(-5.5 * t2);
                p2 += (2.0 * Math.PI * freq) / SAMPLE_RATE;
                sample += (Math.sin(p2) * 0.30 + Math.sin(p2 * 2.0) * 0.03) * env2;
            }

            double finalSample = Math.tanh(sample * 1.15) * (1.0 - Math.pow(t, 6.0));
            out[i] = (short) (finalSample * Short.MAX_VALUE);
        }
        return out;
    }

    /**
     * Gentle ascending soft bell triad (F5 -> A5 -> C6) with smooth exponential tails.
     */
    private static short[] synthesizeWarmChord() {
        int totalMs = 175;
        int count = (SAMPLE_RATE * totalMs) / 1000;
        short[] out = new short[count];
        double[] freqs = new double[]{698.46, 880.00, 1046.50};
        int[] starts = new int[]{0, (SAMPLE_RATE * 34) / 1000, (SAMPLE_RATE * 68) / 1000};
        double[] amps = new double[]{0.20, 0.22, 0.26};
        double[] phases = new double[3];
        for (int i = 0; i < count; i++) {
            double s = 0.0;
            for (int k = 0; k < 3; k++) {
                if (i < starts[k]) continue;
                int local = i - starts[k];
                double tk = (double) local / Math.max(1, count - starts[k]);
                double env = Math.min(1.0, local / 140.0) * Math.exp(-4.2 * tk);
                phases[k] += (2.0 * Math.PI * freqs[k]) / SAMPLE_RATE;
                s += (Math.sin(phases[k]) * 0.90 + Math.sin(phases[k] * 2.0) * 0.10) * env * amps[k];
            }
            out[i] = (short) (Math.tanh(s * 1.1) * Short.MAX_VALUE);
        }
        return out;
    }

    /**
     * Soft airy lift for voice/round message send.
     */
    private static short[] synthesizeSoftLift() {
        int durationMs = 46;
        int count = (SAMPLE_RATE * durationMs) / 1000;
        short[] out = new short[count];
        double phase = 0.0;
        double lp = 0.0;
        Random rng = new Random(77L);
        for (int i = 0; i < count; i++) {
            double t = (double) i / count;
            double env = Math.min(1.0, i / 70.0) * Math.exp(-3.8 * t);
            double freq = 390.0 + 360.0 * (1.0 - Math.exp(-5.0 * t));
            phase += (2.0 * Math.PI * freq) / SAMPLE_RATE;
            double n = rng.nextDouble() * 2.0 - 1.0;
            lp += 0.22 * (n - lp);
            double sample = (Math.sin(phase) * 0.32 + lp * 0.08 * Math.exp(-6.0 * t)) * env;
            out[i] = (short) (Math.tanh(sample * 1.1) * Short.MAX_VALUE);
        }
        return out;
    }
}
