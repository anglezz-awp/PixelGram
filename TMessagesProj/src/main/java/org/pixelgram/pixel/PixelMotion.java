package org.pixelgram.pixel;

import android.annotation.SuppressLint;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import org.pixelgram.PixelGramConfig;

/**
 * Material 3 Expressive / Google Pixel spring motion helpers.
 */
public final class PixelMotion {

    public static final Interpolator EMPHASIZED_DECELERATE = new PathInterpolator(0.05f, 0.7f, 0.1f, 1.0f);

    private PixelMotion() {
    }

    public static long scaleDuration(long baseMs) {
        if (!PixelGramConfig.pixelMotionEnabled) return 0L;
        int speed = Math.max(50, Math.min(200, PixelGramConfig.pixelMotionSpeed));
        return Math.max(80L, (baseMs * 100L) / speed);
    }

    public static void springScale(View view, float targetScale, float stiffness, float damping) {
        if (view == null) return;
        if (!PixelGramConfig.pixelMotionEnabled) {
            view.setScaleX(targetScale);
            view.setScaleY(targetScale);
            return;
        }
        float effectiveStiffness = stiffness * (PixelGramConfig.pixelMotionSpeed / 100f);
        SpringAnimation sx = new SpringAnimation(view, DynamicAnimation.SCALE_X, targetScale);
        sx.getSpring().setStiffness(effectiveStiffness).setDampingRatio(damping);
        SpringAnimation sy = new SpringAnimation(view, DynamicAnimation.SCALE_Y, targetScale);
        sy.getSpring().setStiffness(effectiveStiffness).setDampingRatio(damping);
        sx.start();
        sy.start();
    }

    public static void popView(View view) {
        if (view == null || !PixelGramConfig.pixelMotionEnabled) return;
        view.setScaleX(0.95f);
        view.setScaleY(0.95f);
        springScale(view, 1.0f, SpringForce.STIFFNESS_MEDIUM, 0.62f);
    }

    @SuppressLint("ClickableViewAccessibility")
    public static void attachPressSpring(View view) {
        if (view == null) return;
        view.setOnTouchListener((v, event) -> {
            if (!PixelGramConfig.pixelMotionEnabled) return false;
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                springScale(v, 0.982f, SpringForce.STIFFNESS_MEDIUM, SpringForce.DAMPING_RATIO_NO_BOUNCY);
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                springScale(v, 1.0f, SpringForce.STIFFNESS_MEDIUM, 0.68f);
            }
            return false;
        });
    }

    public static void animateRowEntrance(View view, int position) {
        if (view == null || !PixelGramConfig.pixelMotionEnabled) return;
        if (position > 12) return;
        view.animate().cancel();
        view.setAlpha(0f);
        view.setTranslationY(24f);
        view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(Math.min(180L, position * 20L))
                .setDuration(scaleDuration(280L))
                .setInterpolator(EMPHASIZED_DECELERATE)
                .start();
    }
}
