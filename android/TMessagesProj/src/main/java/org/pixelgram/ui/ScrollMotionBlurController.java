package org.pixelgram.ui;

import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.os.Build;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.recyclerview.widget.RecyclerView;

import org.pixelgram.PixelGramConfig;

import java.lang.ref.WeakReference;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Reusable vertical directional motion-blur controller for long vertical RecyclerViews
 * on Android 12+ (API 31+).
 *
 * Design goals:
 * - Zero overhead when disabled in settings (no scroll listener or Choreographer attached).
 * - Quantized static RenderEffect cache (0.5 px steps up to 8.0 px, radiusX strictly 0) -> 0 per-frame allocations.
 * - Anti-motion-sickness: 0 blur while dragging with finger (SCROLL_STATE_DRAGGING);
 *   activates only on fast inertial flings (SCROLL_STATE_SETTLING) with a deadzone,
 *   quadratic velocity curve, and fast ease-out decay so the last ~120-150 ms and stop are crisp.
 * - Instant reset on idle, detach, visibility change, or screen switch.
 */
public final class ScrollMotionBlurController {

    private static final float STEP_PX = 0.5f;
    private static final int MAX_CACHE_LEVEL = 32; // 32 * 0.5px = 16.0px upper slider cap
    private static final float DEFAULT_MAX_RADIUS_PX = 8.0f;

    // Velocity thresholds in dp/s: normal reading stays strictly at 0 blur.
    private static final float DEADZONE_DP_PER_SEC = 1350f;
    private static final float MAX_VELOCITY_DP_PER_SEC = 5600f;

    // Fast ease-out decay so the final ~120-150 ms of deceleration and stop are sharp.
    private static final float ATTACK_RATE = 22f;
    private static final float DECAY_RATE = 32f;
    private static final float VELOCITY_EMA_ALPHA = 0.42f;
    private static final float STOP_EPSILON_PX = 0.35f;

    @Nullable
    private static RenderEffect[] cachedEffects;

    private static final WeakHashMap<RecyclerView, Instance> ATTACHED = new WeakHashMap<>();

    private ScrollMotionBlurController() {
    }

    /**
     * Attaches the motion blur controller to a vertical RecyclerView container.
     * No-op when running below Android 12 or when disabled in PixelGram settings.
     */
    public static void attach(@Nullable RecyclerView recyclerView) {
        if (recyclerView == null) {
            return;
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !PixelGramConfig.scrollMotionBlurEnabled) {
            detach(recyclerView);
            return;
        }
        synchronized (ATTACHED) {
            if (ATTACHED.containsKey(recyclerView)) {
                return;
            }
            Instance instance = new Instance(recyclerView);
            ATTACHED.put(recyclerView, instance);
        }
    }

    /**
     * Detaches the controller from a specific RecyclerView and clears any active RenderEffect.
     */
    public static void detach(@Nullable RecyclerView recyclerView) {
        if (recyclerView == null) {
            return;
        }
        Instance instance;
        synchronized (ATTACHED) {
            instance = ATTACHED.remove(recyclerView);
        }
        if (instance != null) {
            instance.release();
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            recyclerView.setRenderEffect(null);
        }
    }

    /**
     * Immediately clears blur on a specific RecyclerView (e.g. on chat/tab switch).
     */
    public static void reset(@Nullable RecyclerView recyclerView) {
        if (recyclerView == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return;
        }
        Instance instance;
        synchronized (ATTACHED) {
            instance = ATTACHED.get(recyclerView);
        }
        if (instance != null) {
            instance.resetImmediate();
        } else {
            recyclerView.setRenderEffect(null);
        }
    }

    /**
     * Detaches all live controllers and clears all RenderEffects (called when user disables the setting).
     */
    public static void clearAllAttached() {
        synchronized (ATTACHED) {
            Iterator<Map.Entry<RecyclerView, Instance>> it = ATTACHED.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<RecyclerView, Instance> entry = it.next();
                Instance instance = entry.getValue();
                if (instance != null) {
                    instance.release();
                }
                it.remove();
            }
        }
    }

    @RequiresApi(api = Build.VERSION_CODES.S)
    @Nullable
    private static RenderEffect getCachedBlurEffect(int level) {
        if (level <= 0) {
            return null;
        }
        if (level > MAX_CACHE_LEVEL) {
            level = MAX_CACHE_LEVEL;
        }
        if (cachedEffects == null) {
            RenderEffect[] table = new RenderEffect[MAX_CACHE_LEVEL + 1];
            for (int i = 1; i <= MAX_CACHE_LEVEL; i++) {
                table[i] = RenderEffect.createBlurEffect(0f, i * STEP_PX, Shader.TileMode.CLAMP);
            }
            cachedEffects = table;
        }
        return cachedEffects[level];
    }

    @RequiresApi(api = Build.VERSION_CODES.S)
    private static final class Instance extends RecyclerView.OnScrollListener
            implements View.OnAttachStateChangeListener, Choreographer.FrameCallback {

        private final WeakReference<RecyclerView> viewRef;
        private final float density;

        private int scrollState = RecyclerView.SCROLL_STATE_IDLE;
        private int accumDyPx = 0;
        private float smoothedVelocityDpPerSec = 0f;
        private float currentRadiusPx = 0f;
        private int lastAppliedLevel = 0;
        private long lastFrameTimeNanos = 0L;
        private long lastScrollEventMs = 0L;
        private boolean frameCallbackPosted = false;
        private boolean released = false;

        Instance(@NonNull RecyclerView rv) {
            this.viewRef = new WeakReference<>(rv);
            float d = rv.getResources().getDisplayMetrics().density;
            this.density = d > 0f ? d : 1f;
            rv.addOnScrollListener(this);
            rv.addOnAttachStateChangeListener(this);
        }

        @Override
        public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
            if (released) {
                return;
            }
            scrollState = newState;
            if (!PixelGramConfig.scrollMotionBlurEnabled) {
                resetImmediate();
                return;
            }
            if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                resetImmediate();
            } else if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                // Zero blur during finger drag; clear any lingering fling blur immediately.
                accumDyPx = 0;
                smoothedVelocityDpPerSec = 0f;
                if (currentRadiusPx > 0f || lastAppliedLevel != 0) {
                    resetImmediate();
                }
            } else if (newState == RecyclerView.SCROLL_STATE_SETTLING) {
                lastScrollEventMs = SystemClock.uptimeMillis();
                ensureFrameLoop();
            }
        }

        @Override
        public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
            if (released || dy == 0) {
                return;
            }
            if (!PixelGramConfig.scrollMotionBlurEnabled) {
                if (lastAppliedLevel != 0) {
                    resetImmediate();
                }
                return;
            }
            if (scrollState != RecyclerView.SCROLL_STATE_SETTLING) {
                return;
            }
            accumDyPx += Math.abs(dy);
            lastScrollEventMs = SystemClock.uptimeMillis();
            ensureFrameLoop();
        }

        @Override
        public void doFrame(long frameTimeNanos) {
            frameCallbackPosted = false;
            RecyclerView rv = viewRef.get();
            if (released || rv == null || !PixelGramConfig.scrollMotionBlurEnabled
                    || !rv.isAttachedToWindow() || rv.getWindowVisibility() != View.VISIBLE
                    || rv.getVisibility() != View.VISIBLE) {
                resetImmediate();
                return;
            }

            float dtSec;
            if (lastFrameTimeNanos == 0L) {
                dtSec = 1f / 60f;
            } else {
                dtSec = (frameTimeNanos - lastFrameTimeNanos) * 1e-9f;
                if (dtSec < 0.002f) {
                    dtSec = 0.002f;
                } else if (dtSec > 0.05f) {
                    dtSec = 0.05f;
                }
            }
            lastFrameTimeNanos = frameTimeNanos;

            final long nowMs = SystemClock.uptimeMillis();
            final boolean isSettling = (scrollState == RecyclerView.SCROLL_STATE_SETTLING)
                    && (nowMs - lastScrollEventMs < 64L);

            float instantVelDpPerSec = 0f;
            if (isSettling && accumDyPx > 0) {
                instantVelDpPerSec = (accumDyPx / density) / dtSec;
            }
            accumDyPx = 0;

            if (instantVelDpPerSec > smoothedVelocityDpPerSec) {
                smoothedVelocityDpPerSec += (instantVelDpPerSec - smoothedVelocityDpPerSec) * VELOCITY_EMA_ALPHA;
            } else {
                // Fast velocity drop-off when fling slows down.
                float velDecay = 1f - (float) Math.exp(-26f * dtSec);
                smoothedVelocityDpPerSec += (instantVelDpPerSec - smoothedVelocityDpPerSec) * velDecay;
            }

            float configuredMaxPx = Math.max(2f, Math.min(16f, PixelGramConfig.scrollMotionBlurRadiusPx));
            if (configuredMaxPx <= 0f) {
                configuredMaxPx = DEFAULT_MAX_RADIUS_PX;
            }
            float targetRadiusPx = 0f;
            if (isSettling && smoothedVelocityDpPerSec > DEADZONE_DP_PER_SEC) {
                float norm = (smoothedVelocityDpPerSec - DEADZONE_DP_PER_SEC)
                        / (MAX_VELOCITY_DP_PER_SEC - DEADZONE_DP_PER_SEC);
                if (norm > 1f) {
                    norm = 1f;
                }
                // Non-linear quadratic curve: 0 on normal reading, visible only on fast fling.
                targetRadiusPx = configuredMaxPx * norm * norm;
            }

            float rate = (targetRadiusPx > currentRadiusPx) ? ATTACK_RATE : DECAY_RATE;
            float alpha = 1f - (float) Math.exp(-rate * dtSec);
            currentRadiusPx += (targetRadiusPx - currentRadiusPx) * alpha;

            if (targetRadiusPx == 0f && currentRadiusPx < STOP_EPSILON_PX) {
                currentRadiusPx = 0f;
            }

            int level = (currentRadiusPx < STOP_EPSILON_PX)
                    ? 0
                    : Math.min(MAX_CACHE_LEVEL, Math.round(currentRadiusPx / STEP_PX));

            if (level != lastAppliedLevel) {
                rv.setRenderEffect(getCachedBlurEffect(level));
                lastAppliedLevel = level;
            }

            if (scrollState == RecyclerView.SCROLL_STATE_SETTLING || currentRadiusPx > 0f || lastAppliedLevel > 0) {
                frameCallbackPosted = true;
                Choreographer.getInstance().postFrameCallback(this);
            } else {
                lastFrameTimeNanos = 0L;
            }
        }

        private void ensureFrameLoop() {
            if (!frameCallbackPosted && !released) {
                frameCallbackPosted = true;
                lastFrameTimeNanos = 0L;
                Choreographer.getInstance().postFrameCallback(this);
            }
        }

        void resetImmediate() {
            if (frameCallbackPosted) {
                Choreographer.getInstance().removeFrameCallback(this);
                frameCallbackPosted = false;
            }
            accumDyPx = 0;
            smoothedVelocityDpPerSec = 0f;
            currentRadiusPx = 0f;
            lastFrameTimeNanos = 0L;
            RecyclerView rv = viewRef.get();
            if (rv != null && lastAppliedLevel != 0) {
                rv.setRenderEffect(null);
            }
            lastAppliedLevel = 0;
        }

        void release() {
            if (released) {
                return;
            }
            released = true;
            resetImmediate();
            RecyclerView rv = viewRef.get();
            if (rv != null) {
                rv.removeOnScrollListener(this);
                rv.removeOnAttachStateChangeListener(this);
                rv.setRenderEffect(null);
            }
        }

        @Override
        public void onViewAttachedToWindow(@NonNull View v) {
            if (!PixelGramConfig.scrollMotionBlurEnabled) {
                resetImmediate();
            }
        }

        @Override
        public void onViewDetachedFromWindow(@NonNull View v) {
            scrollState = RecyclerView.SCROLL_STATE_IDLE;
            resetImmediate();
        }
    }
}
