package org.pixelgram.pixel;

import android.content.Context;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.view.HapticFeedbackConstants;
import android.view.View;

import org.pixelgram.PixelGramConfig;
import org.telegram.messenger.ApplicationLoader;

/**
 * Google Pixel inspired LRA haptic feedback engine.
 * Modes: 0 = Crisp (medium-sharp), 1 = Soft (light tap), 2 = Off, 3 = Strong (heavy pulse).
 */
public final class PixelHaptics {

    private static volatile Vibrator cachedVibrator;

    private PixelHaptics() {
    }

    private static Vibrator getVibrator() {
        if (cachedVibrator != null) {
            return cachedVibrator;
        }
        try {
            Context ctx = ApplicationLoader.applicationContext;
            if (ctx == null) return null;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                VibratorManager vm = (VibratorManager) ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
                if (vm != null) {
                    cachedVibrator = vm.getDefaultVibrator();
                }
            } else {
                cachedVibrator = (Vibrator) ctx.getSystemService(Context.VIBRATOR_SERVICE);
            }
        } catch (Throwable ignored) {
        }
        return cachedVibrator;
    }

    public static boolean isEnabled() {
        return PixelGramConfig.pixelHapticMode != 2;
    }

    public static void tick(View view) {
        if (!isEnabled()) return;
        if (PixelGramConfig.pixelHapticMode == 1) {
            vibratePulse(9, 45);
            return;
        }
        if (PixelGramConfig.pixelHapticMode == 3) {
            vibratePulse(30, 255);
            return;
        }
        vibratePulse(16, 155);
    }

    public static void click(View view) {
        if (!isEnabled()) return;
        if (PixelGramConfig.pixelHapticMode == 1) {
            vibratePulse(12, 55);
            return;
        }
        if (PixelGramConfig.pixelHapticMode == 3) {
            vibratePulse(36, 255);
            return;
        }
        vibratePulse(20, 175);
    }

    public static void testStrength(int mode) {
        if (mode == 2) return;
        Vibrator v = getVibrator();
        if (v == null || !v.hasVibrator()) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (mode == 1) {
                    v.vibrate(VibrationEffect.createOneShot(12, 48));
                } else if (mode == 3) {
                    v.vibrate(VibrationEffect.createWaveform(new long[]{0, 38, 35, 32}, new int[]{0, 255, 0, 255}, -1));
                } else {
                    v.vibrate(VibrationEffect.createWaveform(new long[]{0, 18, 28, 16}, new int[]{0, 165, 0, 195}, -1));
                }
            } else {
                v.vibrate(mode == 3 ? 40 : (mode == 1 ? 10 : 22));
            }
        } catch (Throwable ignored) {
        }
    }

    public static void startContinuousTest(int mode) {
        if (mode == 2) {
            stopContinuousTest();
            return;
        }
        Vibrator v = getVibrator();
        if (v == null || !v.hasVibrator()) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                int amp = mode == 1 ? 45 : (mode == 3 ? 255 : 155);
                v.vibrate(VibrationEffect.createWaveform(new long[]{0, 500}, new int[]{0, amp}, 0));
            } else {
                v.vibrate(new long[]{0, 500}, 0);
            }
        } catch (Throwable ignored) {
        }
    }

    public static void stopContinuousTest() {
        Vibrator v = getVibrator();
        if (v == null) return;
        try {
            v.cancel();
        } catch (Throwable ignored) {
        }
    }

    public static void toggle(View view, boolean on) {
        if (!isEnabled()) return;
        Vibrator v = getVibrator();
        if (v == null || !v.hasVibrator()) {
            if (view != null) {
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP,
                        HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
            }
            return;
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                int mode = PixelGramConfig.pixelHapticMode;
                if (mode == 3) {
                    long[] timings = on ? new long[]{0, 24, 24, 32} : new long[]{0, 26, 20, 20};
                    int[] amps = on ? new int[]{0, 230, 0, 255} : new int[]{0, 255, 0, 180};
                    v.vibrate(VibrationEffect.createWaveform(timings, amps, -1));
                } else if (mode == 0) {
                    long[] timings = on ? new long[]{0, 12, 22, 16} : new long[]{0, 14, 18, 10};
                    int[] amps = on ? new int[]{0, 130, 0, 185} : new int[]{0, 155, 0, 95};
                    v.vibrate(VibrationEffect.createWaveform(timings, amps, -1));
                } else {
                    v.vibrate(VibrationEffect.createOneShot(10, 48));
                }
            } else {
                v.vibrate(PixelGramConfig.pixelHapticMode == 3 ? 32 : (PixelGramConfig.pixelHapticMode == 1 ? 8 : 16));
            }
        } catch (Throwable ignored) {
        }
    }

    public static void success() {
        if (!isEnabled()) return;
        Vibrator v = getVibrator();
        if (v == null || !v.hasVibrator()) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                int mode = PixelGramConfig.pixelHapticMode;
                long[] timings = mode == 3 ? new long[]{0, 22, 36, 32} : (mode == 1 ? new long[]{0, 8, 36, 10} : new long[]{0, 14, 40, 20});
                int[] amps = mode == 3
                        ? new int[]{0, 240, 0, 255}
                        : (mode == 1 ? new int[]{0, 45, 0, 60} : new int[]{0, 150, 0, 210});
                v.vibrate(VibrationEffect.createWaveform(timings, amps, -1));
            } else {
                v.vibrate(new long[]{0, 14, 40, 20}, -1);
            }
        } catch (Throwable ignored) {
        }
    }

    public static void warning() {
        if (!isEnabled()) return;
        Vibrator v = getVibrator();
        if (v == null || !v.hasVibrator()) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                int amp = PixelGramConfig.pixelHapticMode == 3 ? 255 : (PixelGramConfig.pixelHapticMode == 1 ? 80 : 195);
                v.vibrate(VibrationEffect.createWaveform(new long[]{0, 22, 42, 26}, new int[]{0, amp, 0, amp}, -1));
            } else {
                v.vibrate(new long[]{0, 22, 42, 26}, -1);
            }
        } catch (Throwable ignored) {
        }
    }

    public static void recordStart(View view) {
        if (!isEnabled() || !PixelGramConfig.pixelRecordHaptics) return;
        Vibrator v = getVibrator();
        if (v != null && v.hasVibrator()) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    int mode = PixelGramConfig.pixelHapticMode;
                    int amp = mode == 3 ? 255 : (mode == 1 ? 65 : 190);
                    long ms = mode == 3 ? 38 : (mode == 1 ? 12 : 22);
                    v.vibrate(VibrationEffect.createOneShot(ms, amp));
                    return;
                }
            } catch (Throwable ignored) {
            }
        }
        if (view != null) {
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS,
                    HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING | HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
        }
    }

    public static void recordLock(View view) {
        if (!isEnabled() || !PixelGramConfig.pixelRecordHaptics) return;
        Vibrator v = getVibrator();
        if (v != null && v.hasVibrator()) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    int mode = PixelGramConfig.pixelHapticMode;
                    long[] timings = mode == 3 ? new long[]{0, 24, 24, 30} : new long[]{0, 14, 26, 18};
                    int[] amps = mode == 3 ? new int[]{0, 235, 0, 255} : (mode == 1 ? new int[]{0, 55, 0, 75} : new int[]{0, 150, 0, 220});
                    v.vibrate(VibrationEffect.createWaveform(timings, amps, -1));
                    return;
                }
            } catch (Throwable ignored) {
            }
        }
        if (view != null) {
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP,
                    HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING | HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
        }
    }

    public static void recordSend(View view) {
        if (!isEnabled() || !PixelGramConfig.pixelRecordHaptics) return;
        Vibrator v = getVibrator();
        if (v != null && v.hasVibrator()) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    int mode = PixelGramConfig.pixelHapticMode;
                    int amp = mode == 3 ? 255 : (mode == 1 ? 55 : 185);
                    long ms = mode == 3 ? 30 : (mode == 1 ? 10 : 18);
                    v.vibrate(VibrationEffect.createOneShot(ms, amp));
                    return;
                }
            } catch (Throwable ignored) {
            }
        }
        if (view != null) {
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP,
                    HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING | HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
        }
    }

    private static volatile long lastGlobalTapMs = 0L;

    /**
     * Debounced global tap feedback for menus, list items, and navigation controls across the whole app.
     */
    public static void globalTap(View view) {
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastGlobalTapMs < 45L) {
            return;
        }
        lastGlobalTapMs = now;
        PixelSoundEngine.playTap();
        if (!isEnabled()) return;
        tick(view);
    }

    private static void vibratePulse(long ms, int amp) {
        Vibrator v = getVibrator();
        if (v == null || !v.hasVibrator()) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(ms, Math.max(1, Math.min(255, amp))));
            } else {
                v.vibrate(ms);
            }
        } catch (Throwable ignored) {
        }
    }
}
