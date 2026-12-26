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

    private static final int TAG_SPRING_X = 0x7F0A5001;
    private static final int TAG_SPRING_Y = 0x7F0A5002;

    public static void springScale(View view, float targetScale, float stiffness, float damping) {
        if (view == null) return;
        Object oldX = view.getTag(TAG_SPRING_X);
        if (oldX instanceof SpringAnimation) {
            ((SpringAnimation) oldX).cancel();
        }
        Object oldY = view.getTag(TAG_SPRING_Y);
        if (oldY instanceof SpringAnimation) {
            ((SpringAnimation) oldY).cancel();
        }
        if (!PixelGramConfig.pixelMotionEnabled) {
            view.setScaleX(targetScale);
            view.setScaleY(targetScale);
            return;
        }
        int speed = Math.max(50, Math.min(200, PixelGramConfig.pixelMotionSpeed));
        float effectiveStiffness = stiffness * (speed / 100f);
        SpringAnimation sx = new SpringAnimation(view, DynamicAnimation.SCALE_X, targetScale);
        sx.getSpring().setStiffness(effectiveStiffness).setDampingRatio(damping);
        SpringAnimation sy = new SpringAnimation(view, DynamicAnimation.SCALE_Y, targetScale);
        sy.getSpring().setStiffness(effectiveStiffness).setDampingRatio(damping);
        view.setTag(TAG_SPRING_X, sx);
        view.setTag(TAG_SPRING_Y, sy);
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
            // Non-clickable RecyclerView item views never receive ACTION_UP/ACTION_CANCEL from ViewGroup;
            // their press/release springs are handled at the RecyclerListView level (PixelGramUiHelper.configureListView).
            if (!v.isClickable() && !v.isLongClickable() && v.getParent() instanceof androidx.recyclerview.widget.RecyclerView) {
                return false;
            }
            if (!PixelGramConfig.pixelMotionEnabled) {
                if (v.getScaleX() != 1f || v.getScaleY() != 1f) {
                    springScale(v, 1.0f, SpringForce.STIFFNESS_MEDIUM, SpringForce.DAMPING_RATIO_NO_BOUNCY);
                }
                return false;
            }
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
        if (view == null) return;
        view.animate().setListener(null).cancel();
        view.setAlpha(1f);
        view.setTranslationY(0f);
        if (!PixelGramConfig.pixelMotionEnabled || position > 12) return;
        view.setAlpha(0f);
        view.setTranslationY(org.telegram.messenger.AndroidUtilities.dp(10));
        view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(Math.min(180L, position * 20L))
                .setDuration(scaleDuration(280L))
                .setInterpolator(EMPHASIZED_DECELERATE)
                .setListener(new android.animation.AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationCancel(android.animation.Animator animation) {
                        view.animate().setListener(null);
                        view.setAlpha(1f);
                        view.setTranslationY(0f);
                    }

                    @Override
                    public void onAnimationEnd(android.animation.Animator animation) {
                        view.animate().setListener(null);
                        view.setAlpha(1f);
                        view.setTranslationY(0f);
                    }
                })
                .start();
    }
}
