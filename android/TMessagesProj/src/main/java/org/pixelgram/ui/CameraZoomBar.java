package org.pixelgram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

import org.pixelgram.pixel.PixelHaptics;
import org.telegram.messenger.AndroidUtilities;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Google Camera (Pixel Camera) expandable zoom control:
 * - Collapsed: compact 4-lens pill (e.g. .6 | 1x | 2 | 3 or 5) with tonal active circle.
 * - Hold (~180ms) or drag horizontally (>8dp): expands smoothly into a precision logarithmic
 *   tick-mark ruler with floating live readout (e.g. "3.4×") spanning the full [minZoom, maxZoom] range.
 * - Auto-collapses back to the 4-lens pill 1.4s after finger lift.
 */
public class CameraZoomBar extends View {

    public interface Listener {
        void onZoomRatioChanged(float ratio, boolean fromUser);
        default void onLensSwitchRequested(float targetRatio) {}
    }

    private final List<Float> presetValues = new ArrayList<>();
    private final float[] milestoneStops = {0.5f, 0.6f, 1f, 2f, 3f, 5f, 10f, 15f, 20f, 30f, 50f};

    private float minZoom = 1f;
    private float maxZoom = 10f;
    private float currentZoom = 1f;
    private Listener listener;

    private ValueAnimator zoomAnimator;
    private ValueAnimator expandAnimator;
    private float expandProgress = 0f; // 0 = compact 4-preset pill, 1 = full tick ruler
    private boolean expanded = false;

    private final int touchSlop;
    private float downX, downY;
    private float lastTouchX;
    private float dragAnchorX;
    private float dragAnchorNorm;
    private float dragStartZoom = 1f;
    private boolean draggingRuler = false;
    private boolean pointerDown = false;
    private int pressedPresetIndex = -1;
    private float lastHapticStop = -1f;

    private final Runnable longPressRunnable = () -> {
        if (pointerDown && !expanded) {
            dragAnchorX = lastTouchX;
            dragAnchorNorm = zoomToNormalized(currentZoom);
            draggingRuler = true;
            pressedPresetIndex = -1;
            dragStartZoom = currentZoom;
            setExpanded(true);
            if (zoomAnimator != null) zoomAnimator.cancel();
            try {
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            } catch (Throwable ignored) {
            }
        }
    };

    private final Runnable autoCollapseRunnable = () -> {
        if (!pointerDown && expanded) {
            setExpanded(false);
        }
    };

    private final Paint pillBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint activeCirclePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint presetTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint readoutTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint indicatorPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF pillRect = new RectF();

    private final int readoutAreaH = dp(24);
    private final int pillH = dp(44);
    private final int rulerW = dp(296);

    public CameraZoomBar(Context context) {
        super(context);
        touchSlop = Math.max(dp(7), ViewConfiguration.get(context).getScaledTouchSlop() / 2);

        pillBgPaint.setStyle(Paint.Style.FILL);
        pillBgPaint.setColor(Color.argb(198, 16, 17, 22));

        pillStrokePaint.setStyle(Paint.Style.STROKE);
        pillStrokePaint.setStrokeWidth(dpf2(1f));
        pillStrokePaint.setColor(Color.argb(42, 255, 255, 255));

        activeCirclePaint.setStyle(Paint.Style.FILL);

        presetTextPaint.setTextAlign(Paint.Align.CENTER);
        presetTextPaint.setTypeface(AndroidUtilities.bold());
        presetTextPaint.setTextSize(dpf2(12.5f));

        readoutTextPaint.setTextAlign(Paint.Align.CENTER);
        readoutTextPaint.setTypeface(AndroidUtilities.bold());
        readoutTextPaint.setTextSize(dpf2(13f));
        readoutTextPaint.setColor(Color.WHITE);
        readoutTextPaint.setShadowLayer(dpf2(3f), 0f, dpf2(1f), 0xAA000000);

        tickPaint.setStrokeCap(Paint.Cap.ROUND);

        labelPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setTypeface(Typeface.create(AndroidUtilities.bold(), Typeface.NORMAL));
        labelPaint.setTextSize(dpf2(10.5f));

        indicatorPaint.setStyle(Paint.Style.FILL);
        indicatorPaint.setColor(0xFFFF5A5F);

        rebuildPresets(null);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void setShowSlider(boolean show) {
        // Kept for API compatibility; GCam ruler expands dynamically on hold/drag.
    }

    public void setZoomRange(float minRatio, float maxRatio, float currentRatio, float[] customPresets) {
        float newMin = Math.max(0.4f, Math.min(1f, minRatio));
        float newMax = Math.max(newMin + 0.01f, maxRatio);
        boolean rangeChanged = Math.abs(newMin - minZoom) > 0.02f
                || Math.abs(newMax - maxZoom) > 0.05f
                || presetValues.isEmpty();
        minZoom = newMin;
        maxZoom = newMax;
        currentZoom = clamp(currentRatio, minZoom, maxZoom);
        if (rangeChanged) {
            rebuildPresets(customPresets);
            requestLayout();
        }
        invalidate();
    }

    public void setZoomRatio(float ratio) {
        if (zoomAnimator != null && zoomAnimator.isRunning()) {
            zoomAnimator.cancel();
        }
        currentZoom = clamp(ratio, minZoom, maxZoom);
        invalidate();
    }

    public float getCurrentZoom() {
        return currentZoom;
    }

    public float getMinZoom() {
        return minZoom;
    }

    public float getMaxZoom() {
        return maxZoom;
    }

    private void rebuildPresets(float[] customPresets) {
        presetValues.clear();
        if (customPresets != null && customPresets.length > 0) {
            for (float p : customPresets) {
                if (p >= minZoom - 0.05f && p <= maxZoom + 0.05f) {
                    presetValues.add(clamp(p, minZoom, maxZoom));
                }
            }
        }
        if (presetValues.isEmpty()) {
            // Exact 4-lens GCam strip: [Ultrawide (.6)] [Main (1x)] [Crop (2)] [Telephoto (3 or 5)]
            if (minZoom <= 0.78f) {
                float wideVal = Math.max(minZoom, Math.round(minZoom * 10f) / 10f);
                presetValues.add(wideVal);
            }
            presetValues.add(1.0f);
            if (maxZoom >= 2.0f) {
                presetValues.add(2.0f);
            }
            if (maxZoom >= 30f) {
                // Multi-lens telephoto flagship (e.g. OnePlus 3x optical / 50x max): show 3x telephoto as 4th lens
                presetValues.add(3.0f);
            } else if (maxZoom >= 5.0f) {
                presetValues.add(5.0f);
            } else if (maxZoom >= 3.0f) {
                presetValues.add(3.0f);
            }
        }
    }

    private int getCollapsedWidth() {
        int count = Math.max(1, presetValues.size());
        return dp(12) + count * dp(36) + Math.max(0, count - 1) * dp(6);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int maxW = Math.max(rulerW, getCollapsedWidth()) + dp(12);
        int specW = MeasureSpec.getSize(widthMeasureSpec);
        int w = (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY && specW > 0)
                ? specW
                : (specW > 0 ? Math.min(specW, maxW) : maxW);
        setMeasuredDimension(w, readoutAreaH + pillH + dp(4));
    }

    private void setExpanded(boolean exp) {
        removeCallbacks(autoCollapseRunnable);
        if (expanded == exp) {
            if (exp && !pointerDown) {
                postDelayed(autoCollapseRunnable, 1400L);
            }
            return;
        }
        expanded = exp;
        if (expandAnimator != null) expandAnimator.cancel();
        expandAnimator = ValueAnimator.ofFloat(expandProgress, exp ? 1f : 0f);
        expandAnimator.setDuration(exp ? 220L : 200L);
        expandAnimator.setInterpolator(exp ? new OvershootInterpolator(0.75f) : new DecelerateInterpolator());
        expandAnimator.addUpdateListener(a -> {
            expandProgress = (float) a.getAnimatedValue();
            invalidate();
        });
        expandAnimator.start();
        if (exp && !pointerDown) {
            postDelayed(autoCollapseRunnable, 1400L);
        }
    }

    public void animateToZoomRatio(float targetRatio) {
        float clamped = clamp(targetRatio, minZoom, maxZoom);
        if (zoomAnimator != null) zoomAnimator.cancel();
        float start = currentZoom;
        if (Math.abs(start - clamped) < 0.01f) {
            currentZoom = clamped;
            invalidate();
            if (listener != null) listener.onZoomRatioChanged(currentZoom, true);
            return;
        }
        final float fromLog = (float) Math.log(Math.max(0.1f, start));
        final float toLog = (float) Math.log(Math.max(0.1f, clamped));
        zoomAnimator = ValueAnimator.ofFloat(fromLog, toLog);
        zoomAnimator.setDuration(190L);
        zoomAnimator.setInterpolator(new DecelerateInterpolator());
        zoomAnimator.addUpdateListener(anim -> {
            currentZoom = clamp((float) Math.exp((float) anim.getAnimatedValue()), minZoom, maxZoom);
            invalidate();
            if (listener != null) listener.onZoomRatioChanged(currentZoom, true);
        });
        zoomAnimator.start();
    }

    private int findPresetAtX(float x) {
        int count = presetValues.size();
        if (count == 0) return -1;
        float collapsedW = getCollapsedWidth();
        float left = (getWidth() - collapsedW) * 0.5f;
        float right = left + collapsedW;
        if (x < left - dp(6) || x > right + dp(6)) return -1;
        float startX = left + dp(6);
        float step = dp(42);
        int idx = (int) Math.floor((x - startX + dp(3)) / step);
        if (idx < 0) idx = 0;
        if (idx >= count) idx = count - 1;
        return idx;
    }

    private float zoomToNormalized(float zoom) {
        double logMin = Math.log(Math.max(0.1, minZoom));
        double logMax = Math.log(Math.max(minZoom + 0.01, maxZoom));
        double logCur = Math.log(clamp(zoom, minZoom, maxZoom));
        return (float) clamp((float) ((logCur - logMin) / Math.max(1e-6, logMax - logMin)), 0f, 1f);
    }

    private float normalizedToZoom(float norm) {
        double logMin = Math.log(Math.max(0.1, minZoom));
        double logMax = Math.log(Math.max(minZoom + 0.01, maxZoom));
        return clamp((float) Math.exp(logMin + clamp(norm, 0f, 1f) * (logMax - logMin)), minZoom, maxZoom);
    }

    private void applyRulerRelativeX(float x) {
        float w = Math.min(getWidth() - dp(12), rulerW);
        float trackPad = dp(22);
        float trackW = Math.max(1f, w - trackPad * 2f);
        // Slightly higher sweep sensitivity so holding even on the rightmost lens pill (3x/5x)
        // comfortably reaches maxZoom (50x) without running off the screen edge.
        float sensitivityW = Math.max(1f, trackW * 0.72f);
        float rawNorm = dragAnchorNorm + (x - dragAnchorX) / sensitivityW;
        float norm = clamp(rawNorm, 0f, 1f);
        if (rawNorm < 0f) {
            dragAnchorX = x;
            dragAnchorNorm = 0f;
        } else if (rawNorm > 1f) {
            dragAnchorX = x;
            dragAnchorNorm = 1f;
        }
        float nextZoom = normalizedToZoom(norm);

        // Subtle magnetic snap & haptic tick when passing standard optical stops
        for (float stop : milestoneStops) {
            if (stop < minZoom - 0.01f || stop > maxZoom + 0.01f) continue;
            float stopNorm = zoomToNormalized(stop);
            if (Math.abs(norm - stopNorm) < 0.012f) {
                nextZoom = clamp(stop, minZoom, maxZoom);
                if (Math.abs(lastHapticStop - stop) > 0.01f) {
                    lastHapticStop = stop;
                    PixelHaptics.tick(this);
                }
                break;
            }
        }
        if (Math.abs(nextZoom - currentZoom) > 0.003f) {
            currentZoom = nextZoom;
            invalidate();
            if (listener != null) {
                listener.onZoomRatioChanged(currentZoom, true);
            }
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float x = event.getX();
        float y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                float curW = lerp(getCollapsedWidth(), Math.min(getWidth() - dp(12), rulerW), expandProgress);
                float left = (getWidth() - curW) * 0.5f - dp(10);
                float right = (getWidth() + curW) * 0.5f + dp(10);
                if (x < left || x > right || y < readoutAreaH - dp(8)) {
                    return false;
                }
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                pointerDown = true;
                downX = x;
                downY = y;
                lastTouchX = x;
                dragStartZoom = currentZoom;
                dragAnchorX = x;
                dragAnchorNorm = zoomToNormalized(currentZoom);
                draggingRuler = expanded;
                lastHapticStop = -1f;
                pressedPresetIndex = expanded ? -1 : findPresetAtX(x);
                removeCallbacks(autoCollapseRunnable);
                removeCallbacks(longPressRunnable);
                if (!expanded) {
                    postDelayed(longPressRunnable, 180L);
                } else {
                    if (zoomAnimator != null) zoomAnimator.cancel();
                }
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (!pointerDown) return false;
                lastTouchX = x;
                float dx = Math.abs(x - downX);
                if (!draggingRuler && dx > touchSlop) {
                    removeCallbacks(longPressRunnable);
                    dragAnchorX = x;
                    dragAnchorNorm = zoomToNormalized(currentZoom);
                    draggingRuler = true;
                    pressedPresetIndex = -1;
                    if (!expanded) {
                        setExpanded(true);
                        PixelHaptics.tick(this);
                    }
                }
                if (draggingRuler) {
                    if (zoomAnimator != null) zoomAnimator.cancel();
                    applyRulerRelativeX(x);
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                removeCallbacks(longPressRunnable);
                boolean wasDragging = draggingRuler;
                int tapped = pressedPresetIndex;
                pointerDown = false;
                draggingRuler = false;
                pressedPresetIndex = -1;
                if (event.getActionMasked() == MotionEvent.ACTION_UP && !wasDragging && !expanded && tapped >= 0 && tapped < presetValues.size()) {
                    float target = presetValues.get(tapped);
                    PixelHaptics.tick(this);
                    animateToZoomRatio(target);
                    if (listener != null) {
                        listener.onLensSwitchRequested(target);
                    }
                } else if (expanded) {
                    removeCallbacks(autoCollapseRunnable);
                    postDelayed(autoCollapseRunnable, 1400L);
                }
                return true;
            }
        }
        return super.onTouchEvent(event);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float fullW = Math.min(getWidth() - dp(12), rulerW);
        float collapsedW = getCollapsedWidth();
        float p = clamp(expandProgress, 0f, 1f);
        float curW = lerp(collapsedW, fullW, p);
        float cx = getWidth() * 0.5f;
        float top = readoutAreaH;
        float bottom = top + pillH;
        float left = cx - curW * 0.5f;
        float right = cx + curW * 0.5f;

        // Floating zoom readout above ruler when expanded (like GCam "1x" / "3.4x")
        if (p > 0.05f) {
            readoutTextPaint.setAlpha(Math.round(255f * p));
            canvas.drawText(formatReadout(currentZoom), cx, readoutAreaH - dp(6), readoutTextPaint);
        }

        // Main dark GCam capsule background
        pillRect.set(left, top, right, bottom);
        float radius = pillH * 0.5f;
        canvas.drawRoundRect(pillRect, radius, radius, pillBgPaint);
        canvas.drawRoundRect(pillRect, radius, radius, pillStrokePaint);

        M3SchemeGenerator.Roles roles = M3SchemeGenerator.getCurrentRoles(true);
        int activeBg = roles.primaryContainer != 0 ? roles.primaryContainer : 0xFFE8EAED;
        int activeFg = roles.onPrimaryContainer != 0 ? roles.onPrimaryContainer : 0xFF111318;

        // Collapsed 4-lens preset buttons (fade out as ruler expands)
        float presetsAlpha = clamp(1f - p * 2.2f, 0f, 1f);
        if (presetsAlpha > 0.01f && !presetValues.isEmpty()) {
            int activeIdx = findClosestPresetIndex();
            float startX = cx - collapsedW * 0.5f + dp(6);
            float cy = top + pillH * 0.5f;
            float btnR = dp(17);

            for (int i = 0; i < presetValues.size(); i++) {
                float bx = startX + i * dp(42) + dp(18);
                boolean isActive = (i == activeIdx);
                if (isActive) {
                    activeCirclePaint.setColor(activeBg);
                    activeCirclePaint.setAlpha(Math.round(255f * presetsAlpha));
                    canvas.drawCircle(bx, cy, btnR, activeCirclePaint);
                    presetTextPaint.setColor(activeFg);
                    presetTextPaint.setAlpha(Math.round(255f * presetsAlpha));
                    float displayVal = Math.abs(currentZoom - presetValues.get(i)) > 0.15f
                            ? currentZoom
                            : presetValues.get(i);
                    String txt = formatPreset(displayVal, true);
                    canvas.drawText(txt, bx, cy + dp(4.5f), presetTextPaint);
                } else {
                    activeCirclePaint.setColor(Color.argb(Math.round(52f * presetsAlpha), 255, 255, 255));
                    canvas.drawCircle(bx, cy, btnR - dp(1), activeCirclePaint);
                    presetTextPaint.setColor(Color.WHITE);
                    presetTextPaint.setAlpha(Math.round(220f * presetsAlpha));
                    canvas.drawText(formatPreset(presetValues.get(i), false), bx, cy + dp(4.5f), presetTextPaint);
                }
            }
        }

        // Expanded GCam precision tick ruler (fade in as ruler expands)
        float rulerAlpha = clamp((p - 0.25f) / 0.75f, 0f, 1f);
        if (rulerAlpha > 0.01f) {
            float trackPad = dp(22);
            float tLeft = left + trackPad;
            float tRight = right - trackPad;
            float tWidth = Math.max(1f, tRight - tLeft);
            float tickTop = top + dp(11);
            float tickBottom = top + dp(23);

            // Draw fine logarithmic ticks across full [minZoom, maxZoom]
            int totalTicks = 40;
            for (int i = 0; i <= totalTicks; i++) {
                float frac = i / (float) totalTicks;
                float tx = tLeft + frac * tWidth;
                boolean major = (i % 5 == 0);
                tickPaint.setStrokeWidth(dpf2(major ? 1.5f : 1.0f));
                tickPaint.setColor(Color.WHITE);
                tickPaint.setAlpha(Math.round((major ? 195f : 95f) * rulerAlpha));
                float y0 = major ? tickTop : tickTop + dp(3);
                float y1 = major ? tickBottom : tickBottom - dp(2);
                canvas.drawLine(tx, y0, tx, y1, tickPaint);
            }

            // Draw milestone lens labels along the bottom of the ruler (.6, 1, 2, 3, 5, 10, 20, 50)
            float lastLabelX = -1000f;
            labelPaint.setColor(Color.WHITE);
            labelPaint.setAlpha(Math.round(210f * rulerAlpha));
            for (float stop : milestoneStops) {
                if (stop < minZoom - 0.03f || stop > maxZoom + 0.03f) continue;
                float clampedStop = clamp(stop, minZoom, maxZoom);
                if (Math.abs(clampedStop - stop) > 0.08f) continue;
                float sx = tLeft + zoomToNormalized(clampedStop) * tWidth;
                if (sx - lastLabelX < dp(26)) continue;
                lastLabelX = sx;
                canvas.drawText(formatPreset(clampedStop, false), sx, bottom - dp(6), labelPaint);
            }

            // Active zoom needle bar (crisp white/accent vertical bar like GCam)
            float thumbX = tLeft + zoomToNormalized(currentZoom) * tWidth;
            indicatorPaint.setColor(activeBg);
            indicatorPaint.setAlpha(Math.round(255f * rulerAlpha));
            float barW = dpf2(2.6f);
            canvas.drawRoundRect(
                    thumbX - barW * 0.5f,
                    top + dp(7),
                    thumbX + barW * 0.5f,
                    top + dp(26),
                    barW * 0.5f,
                    barW * 0.5f,
                    indicatorPaint
            );
        }
    }

    private int findClosestPresetIndex() {
        int bestIdx = 0;
        float bestDist = Float.MAX_VALUE;
        for (int i = 0; i < presetValues.size(); i++) {
            float d = Math.abs((float) Math.log(Math.max(0.1f, currentZoom))
                    - (float) Math.log(Math.max(0.1f, presetValues.get(i))));
            if (d < bestDist) {
                bestDist = d;
                bestIdx = i;
            }
        }
        return bestIdx;
    }

    private static String formatPreset(float v, boolean active) {
        if (v < 0.95f) {
            String s = String.format(Locale.US, "%.1f", v);
            if (s.startsWith("0.")) s = s.substring(1);
            return active ? s + "×" : s;
        }
        if (v >= 9.95f) {
            int iv = Math.round(v);
            return active ? iv + "×" : String.valueOf(iv);
        }
        if (Math.abs(v - Math.round(v)) < 0.08f) {
            int iv = Math.round(v);
            return active ? iv + "×" : String.valueOf(iv);
        }
        String s = String.format(Locale.US, "%.1f", v);
        return active ? s + "×" : s;
    }

    private static String formatReadout(float v) {
        if (v >= 9.95f) {
            return Math.round(v) + "×";
        }
        if (Math.abs(v - Math.round(v)) < 0.05f) {
            return Math.round(v) + "×";
        }
        return String.format(Locale.US, "%.1f×", v);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(longPressRunnable);
        removeCallbacks(autoCollapseRunnable);
        if (zoomAnimator != null) {
            zoomAnimator.cancel();
            zoomAnimator = null;
        }
        if (expandAnimator != null) {
            expandAnimator.cancel();
            expandAnimator = null;
        }
        super.onDetachedFromWindow();
    }
}
