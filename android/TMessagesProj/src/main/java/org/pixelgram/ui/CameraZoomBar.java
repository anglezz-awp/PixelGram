package org.pixelgram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.pixelgram.pixel.PixelHaptics;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.Components.LayoutHelper;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * AyuGram / Pixel Camera style zoom control bar with lens preset buttons (0.6x, 1x, 2x, 5x)
 * and smooth logarithmic zoom slider. Shared across round-video & attachment/story cameras.
 */
public class CameraZoomBar extends LinearLayout {

    public interface Listener {
        void onZoomRatioChanged(float ratio, boolean fromUser);
        default void onLensSwitchRequested(float targetRatio) {}
    }

    private final LinearLayout presetsRow;
    private final ZoomTrackView trackView;
    private final List<TextView> presetButtons = new ArrayList<>();
    private final List<Float> presetValues = new ArrayList<>();

    private float minZoom = 1f;
    private float maxZoom = 4f;
    private float currentZoom = 1f;
    private Listener listener;
    private ValueAnimator zoomAnimator;
    private boolean showSlider = true;

    public CameraZoomBar(Context context) {
        super(context);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        boolean gcam = org.pixelgram.PixelGramConfig.fullMaterialDesign;
        if (gcam) {
            setPadding(dp(8), dp(5), dp(8), dp(6));
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(24));
            bg.setColor(Color.argb(178, 16, 18, 24));
            bg.setStroke(dp(1), Color.argb(38, 255, 255, 255));
            setBackground(bg);
        } else {
            setPadding(dp(10), dp(6), dp(10), dp(8));
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(18));
            bg.setColor(Color.argb(156, 16, 18, 24));
            bg.setStroke(dp(1), Color.argb(46, 255, 255, 255));
            setBackground(bg);
        }

        presetsRow = new LinearLayout(context);
        presetsRow.setOrientation(HORIZONTAL);
        presetsRow.setGravity(Gravity.CENTER);
        addView(presetsRow, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

        trackView = new ZoomTrackView(context);
        addView(trackView, LayoutHelper.createLinear(gcam ? 196 : 216, gcam ? 20 : 26, 0, gcam ? 2 : 4, 0, 0));

        rebuildPresets();
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void setShowSlider(boolean show) {
        this.showSlider = show;
        trackView.setVisibility(show ? VISIBLE : GONE);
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
        }
        updateVisualState();
    }

    public void setZoomRatio(float ratio) {
        if (zoomAnimator != null && zoomAnimator.isRunning()) {
            zoomAnimator.cancel();
        }
        currentZoom = clamp(ratio, minZoom, maxZoom);
        updateVisualState();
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

    private void rebuildPresets() {
        rebuildPresets(null);
    }

    private void rebuildPresets(float[] customPresets) {
        presetsRow.removeAllViews();
        presetButtons.clear();
        presetValues.clear();

        if (customPresets != null && customPresets.length > 0) {
            for (float p : customPresets) {
                if (p >= minZoom - 0.05f && p <= maxZoom + 0.05f) {
                    presetValues.add(clamp(p, minZoom, maxZoom));
                }
            }
        }
        if (presetValues.isEmpty()) {
            if (minZoom <= 0.78f) {
                float wideVal = Math.max(minZoom, Math.round(minZoom * 10f) / 10f);
                presetValues.add(wideVal);
            }
            presetValues.add(1.0f);
            if (maxZoom >= 2.0f) {
                presetValues.add(2.0f);
            }
            if (maxZoom >= 3.0f && maxZoom < 12f) {
                presetValues.add(3.0f);
            } else if (maxZoom >= 12f) {
                presetValues.add(3.0f);
                presetValues.add(10.0f);
                presetValues.add(maxZoom >= 50f ? 50.0f : (float) Math.floor(maxZoom));
            }
            if (maxZoom >= 5.0f && maxZoom < 12f) {
                presetValues.add(5.0f);
            }
        }

        boolean gcam = org.pixelgram.PixelGramConfig.fullMaterialDesign;
        for (int i = 0; i < presetValues.size(); i++) {
            final float targetRatio = presetValues.get(i);
            TextView btn = new TextView(getContext());
            btn.setGravity(Gravity.CENTER);
            btn.setSingleLine();
            btn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, gcam ? 12.5f : 12f);
            btn.setTypeface(AndroidUtilities.bold());
            if (gcam) {
                btn.setPadding(dp(4), 0, dp(4), 0);
                btn.setMinWidth(dp(34));
            } else {
                btn.setPadding(dp(presetValues.size() > 5 ? 6 : 8), 0, dp(presetValues.size() > 5 ? 6 : 8), 0);
                btn.setMinWidth(dp(presetValues.size() > 5 ? 30 : 34));
            }
            btn.setOnClickListener(v -> {
                PixelHaptics.tick(v);
                animateToZoomRatio(targetRatio);
                if (listener != null) {
                    listener.onLensSwitchRequested(targetRatio);
                }
            });
            LinearLayout.LayoutParams lp = LayoutHelper.createLinear(gcam ? 34 : LayoutHelper.WRAP_CONTENT, gcam ? 34 : 28);
            if (i > 0) {
                lp.leftMargin = dp(gcam ? 6 : 4);
            }
            presetsRow.addView(btn, lp);
            presetButtons.add(btn);
        }
        updateVisualState();
    }

    public void animateToZoomRatio(float targetRatio) {
        float clamped = clamp(targetRatio, minZoom, maxZoom);
        if (zoomAnimator != null) {
            zoomAnimator.cancel();
        }
        float start = currentZoom;
        if (Math.abs(start - clamped) < 0.01f) {
            currentZoom = clamped;
            updateVisualState();
            if (listener != null) {
                listener.onZoomRatioChanged(currentZoom, true);
            }
            return;
        }
        zoomAnimator = ValueAnimator.ofFloat(start, clamped);
        zoomAnimator.setDuration(180L);
        zoomAnimator.setInterpolator(new DecelerateInterpolator());
        zoomAnimator.addUpdateListener(anim -> {
            currentZoom = (float) anim.getAnimatedValue();
            updateVisualState();
            if (listener != null) {
                listener.onZoomRatioChanged(currentZoom, true);
            }
        });
        zoomAnimator.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (zoomAnimator != null) {
            zoomAnimator.cancel();
            zoomAnimator = null;
        }
        super.onDetachedFromWindow();
    }

    private void updateVisualState() {
        if (presetValues.isEmpty()) return;
        int activeIndex = 0;
        float bestDist = Float.MAX_VALUE;
        for (int i = 0; i < presetValues.size(); i++) {
            float d = Math.abs(presetValues.get(i) - currentZoom);
            if (d < bestDist) {
                bestDist = d;
                activeIndex = i;
            }
        }
        boolean gcam = org.pixelgram.PixelGramConfig.fullMaterialDesign;
        M3SchemeGenerator.Roles roles = gcam ? M3SchemeGenerator.getCurrentRoles(true) : null;
        for (int i = 0; i < presetButtons.size(); i++) {
            TextView btn = presetButtons.get(i);
            float pv = presetValues.get(i);
            boolean active = (i == activeIndex);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(gcam ? 17 : 14));
            if (active) {
                if (gcam && roles != null) {
                    bg.setColor(roles.primaryContainer != 0 ? roles.primaryContainer : 0xFFE8EAF0);
                    btn.setTextColor(roles.onPrimaryContainer != 0 ? roles.onPrimaryContainer : 0xFF141418);
                    btn.setText(formatGCamZoom(currentZoom, true));
                } else {
                    bg.setColor(Color.WHITE);
                    btn.setTextColor(Color.BLACK);
                    btn.setText(formatZoomText(currentZoom));
                }
            } else {
                bg.setColor(gcam ? Color.TRANSPARENT : Color.argb(38, 255, 255, 255));
                btn.setTextColor(Color.argb(232, 255, 255, 255));
                btn.setText(gcam ? formatGCamZoom(pv, false) : formatZoomText(pv));
            }
            btn.setBackground(bg);
        }
        trackView.invalidate();
    }

    private static String formatGCamZoom(float ratio, boolean active) {
        if (ratio < 0.96f) {
            float rounded = Math.round(ratio * 10f) / 10f;
            String s = String.format(Locale.US, "%.1f", rounded);
            if (s.startsWith("0.")) s = s.substring(1); // ".5" / ".6" like Pixel Camera
            return active ? (s + "×") : s;
        }
        if (Math.abs(ratio - Math.round(ratio)) < 0.05f) {
            int n = Math.round(ratio);
            return active ? (n + "×") : String.valueOf(n);
        }
        float rounded = Math.round(ratio * 10f) / 10f;
        String s = String.format(Locale.US, "%.1f", rounded);
        return active ? (s + "×") : s;
    }

    public static String formatZoomText(float ratio) {
        if (Math.abs(ratio - Math.round(ratio)) < 0.05f && ratio >= 1f) {
            return Math.round(ratio) + "x";
        }
        float rounded = Math.round(ratio * 10f) / 10f;
        if (Math.abs(rounded - Math.round(rounded)) < 0.05f && rounded >= 1f) {
            return Math.round(rounded) + "x";
        }
        return String.format(Locale.US, "%.1fx", rounded);
    }

    private float ratioToTrackFraction(float ratio) {
        float r = clamp(ratio, minZoom, maxZoom);
        boolean hasWide = minZoom < 0.96f;
        float split = hasWide ? 0.25f : 0f;
        if (hasWide && r <= 1f) {
            return split * clamp((r - minZoom) / Math.max(0.01f, 1f - minZoom), 0f, 1f);
        }
        if (maxZoom <= 1.01f) {
            return split;
        }
        double num = Math.log(Math.max(1f, r));
        double den = Math.log(Math.max(1.02f, maxZoom));
        float upperFrac = den <= 0 ? 0f : clamp((float) (num / den), 0f, 1f);
        return split + (1f - split) * upperFrac;
    }

    private float trackFractionToRatio(float fraction) {
        float f = clamp(fraction, 0f, 1f);
        boolean hasWide = minZoom < 0.96f;
        float split = hasWide ? 0.25f : 0f;
        if (hasWide && f <= split) {
            float t = split <= 0f ? 1f : f / split;
            return clamp(minZoom + t * (1f - minZoom), minZoom, 1f);
        }
        if (maxZoom <= 1.01f) {
            return 1f;
        }
        float upperFrac = (f - split) / Math.max(0.01f, 1f - split);
        double r = Math.pow(maxZoom, clamp(upperFrac, 0f, 1f));
        return clamp((float) r, 1f, maxZoom);
    }

    private static float clamp(float val, float min, float max) {
        return Math.max(min, Math.min(max, val));
    }

    private final class ZoomTrackView extends View {
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rectTmp = new RectF();
        private boolean dragging;

        ZoomTrackView(Context context) {
            super(context);
            trackPaint.setColor(Color.argb(72, 255, 255, 255));
            fillPaint.setColor(Color.argb(225, 255, 255, 255));
            tickPaint.setColor(Color.argb(170, 255, 255, 255));
            thumbPaint.setColor(Color.WHITE);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (!showSlider) return false;
            int action = event.getActionMasked();
            float pad = dp(10);
            float usableW = Math.max(1f, getWidth() - pad * 2f);
            float frac = clamp((event.getX() - pad) / usableW, 0f, 1f);

            if (action == MotionEvent.ACTION_DOWN) {
                dragging = true;
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (zoomAnimator != null) zoomAnimator.cancel();
                currentZoom = trackFractionToRatio(frac);
                updateVisualState();
                if (listener != null) {
                    listener.onZoomRatioChanged(currentZoom, true);
                }
                PixelHaptics.tick(this);
                return true;
            } else if (action == MotionEvent.ACTION_MOVE && dragging) {
                if (zoomAnimator != null) zoomAnimator.cancel();
                currentZoom = trackFractionToRatio(frac);
                updateVisualState();
                if (listener != null) {
                    listener.onZoomRatioChanged(currentZoom, true);
                }
                return true;
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (dragging) {
                    dragging = false;
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(false);
                    }
                    invalidate();
                }
                return true;
            }
            return super.onTouchEvent(event);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            float pad = dp(10);
            float cy = h * 0.5f;
            float startX = pad;
            float endX = w - pad;
            float trackH = dp(3);
            rectTmp.set(startX, cy - trackH * 0.5f, endX, cy + trackH * 0.5f);
            canvas.drawRoundRect(rectTmp, trackH * 0.5f, trackH * 0.5f, trackPaint);

            float anchorX = startX + (endX - startX) * ratioToTrackFraction(1f);
            float thumbX = startX + (endX - startX) * ratioToTrackFraction(currentZoom);

            float fLeft = Math.min(anchorX, thumbX);
            float fRight = Math.max(anchorX, thumbX);
            rectTmp.set(fLeft, cy - trackH * 0.5f, fRight, cy + trackH * 0.5f);
            canvas.drawRoundRect(rectTmp, trackH * 0.5f, trackH * 0.5f, fillPaint);

            for (int i = 0; i < presetValues.size(); i++) {
                float tx = startX + (endX - startX) * ratioToTrackFraction(presetValues.get(i));
                canvas.drawCircle(tx, cy, dp(2.2f), tickPaint);
            }

            float thumbR = dragging ? dp(8.5f) : dp(7f);
            canvas.drawCircle(thumbX, cy, thumbR, thumbPaint);
        }
    }
}
