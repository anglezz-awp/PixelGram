package org.pixelgram.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;

import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.RecyclerView;

import org.pixelgram.PixelGramConfig;
import org.pixelgram.pixel.PixelHaptics;
import org.pixelgram.pixel.PixelMotion;
import org.pixelgram.pixel.PixelSoundEngine;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.RecyclerListView;

/**
 * Shared Pixel Experience UI helpers for PixelGram settings screens:
 * smooth switch animation + Pixel haptics/sounds, Material 3 Expressive cards, and dialogs.
 */
public final class PixelGramUiHelper {

    public interface IntCallback {
        void onSelect(int index);
    }

    public interface TextCallback {
        void onSubmit(String text);
    }

    private PixelGramUiHelper() {
    }

    public static boolean isRu() {
        try {
            return "ru".equalsIgnoreCase(LocaleController.getInstance().getCurrentLocale().getLanguage());
        } catch (Throwable e) {
            return false;
        }
    }

    public static M3SchemeGenerator.Roles getRoles() {
        return M3SchemeGenerator.getCurrentRoles(Theme.isCurrentThemeDark());
    }

    public static void applyActionBarAndCanvas(ActionBar actionBar, View root) {
        M3SchemeGenerator.Roles roles = getRoles();
        boolean useClassicLayout = !PixelGramConfig.usesMaterialColors();
        if (actionBar != null && !useClassicLayout) {
            actionBar.setBackgroundColor(roles.actionBar);
            actionBar.setTitleColor(roles.onActionBar);
            actionBar.setItemsColor(roles.onActionBar, false);
        } else if (actionBar != null) {
            actionBar.setBackgroundColor(Theme.getColor(Theme.key_actionBarDefault));
            actionBar.setTitleColor(Theme.getColor(Theme.key_actionBarDefaultTitle));
            actionBar.setItemsColor(Theme.getColor(Theme.key_actionBarDefaultIcon), false);
        }
        if (root != null) {
            if (!useClassicLayout) {
                root.setBackgroundColor(roles.surfaceContainerLow);
            } else {
                root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
            }
        }
    }

    private static int blendHex(int c1, int c2, float ratio) {
        float inv = 1f - ratio;
        int r = Math.round(((c1 >> 16) & 0xFF) * inv + ((c2 >> 16) & 0xFF) * ratio);
        int g = Math.round(((c1 >> 8) & 0xFF) * inv + ((c2 >> 8) & 0xFF) * ratio);
        int b = Math.round((c1 & 0xFF) * inv + (c2 & 0xFF) * ratio);
        return 0xFF000000 | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
    }

    public static void configureListView(RecyclerListView listView) {
        if (listView == null) return;
        listView.setVerticalScrollBarEnabled(false);
        ScrollMotionBlurController.attach(listView);
        RecyclerView.ItemAnimator animator = listView.getItemAnimator();
        if (animator instanceof DefaultItemAnimator) {
            DefaultItemAnimator dia = (DefaultItemAnimator) animator;
            dia.setSupportsChangeAnimations(false);
            dia.setDelayAnimations(false);
            dia.setMoveDuration(PixelMotion.scaleDuration(220L));
            dia.setAddDuration(PixelMotion.scaleDuration(220L));
            dia.setRemoveDuration(PixelMotion.scaleDuration(180L));
        }
        listView.addOnItemTouchListener(new RecyclerView.SimpleOnItemTouchListener() {
            private View pressedRow;
            private float downX, downY;
            private final Runnable safetyRelease = this::releasePressed;

            private void releasePressed() {
                listView.removeCallbacks(safetyRelease);
                if (pressedRow != null) {
                    View target = pressedRow;
                    pressedRow = null;
                    PixelMotion.springScale(target, 1.0f,
                            androidx.dynamicanimation.animation.SpringForce.STIFFNESS_MEDIUM, 0.78f);
                }
            }

            private void resetAllVisibleChildren() {
                listView.removeCallbacks(safetyRelease);
                pressedRow = null;
                for (int i = 0; i < listView.getChildCount(); i++) {
                    View ch = listView.getChildAt(i);
                    if (ch != null && (ch.getScaleX() != 1f || ch.getScaleY() != 1f)) {
                        ch.setScaleX(1f);
                        ch.setScaleY(1f);
                    }
                }
            }

            {
                listView.getViewTreeObserver().addOnWindowFocusChangeListener(hasFocus -> {
                    if (!hasFocus) resetAllVisibleChildren();
                });
                listView.addOnScrollListener(new RecyclerView.OnScrollListener() {
                    @Override
                    public void onScrollStateChanged(@androidx.annotation.NonNull RecyclerView rv, int newState) {
                        if (newState != RecyclerView.SCROLL_STATE_IDLE) releasePressed();
                    }
                });
                listView.addOnChildAttachStateChangeListener(new RecyclerView.OnChildAttachStateChangeListener() {
                    @Override
                    public void onChildViewAttachedToWindow(@androidx.annotation.NonNull View view) {
                        if (view.getScaleX() != 1f || view.getScaleY() != 1f) {
                            view.setScaleX(1f);
                            view.setScaleY(1f);
                        }
                    }

                    @Override
                    public void onChildViewDetachedFromWindow(@androidx.annotation.NonNull View view) {
                        view.setScaleX(1f);
                        view.setScaleY(1f);
                    }
                });
            }

            @Override
            public boolean onInterceptTouchEvent(@androidx.annotation.NonNull RecyclerView rv, @androidx.annotation.NonNull android.view.MotionEvent e) {
                int act = e.getActionMasked();
                if (act == android.view.MotionEvent.ACTION_DOWN && PixelGramConfig.pixelMotionEnabled) {
                    releasePressed();
                    View child = rv.findChildViewUnder(e.getX(), e.getY());
                    if (child instanceof TextCheckCell || child instanceof TextSettingsCell) {
                        pressedRow = child;
                        downX = e.getX();
                        downY = e.getY();
                        PixelMotion.springScale(child, 0.982f,
                                androidx.dynamicanimation.animation.SpringForce.STIFFNESS_MEDIUM,
                                androidx.dynamicanimation.animation.SpringForce.DAMPING_RATIO_NO_BOUNCY);
                        rv.postDelayed(safetyRelease, 260L);
                    }
                } else if (act == android.view.MotionEvent.ACTION_MOVE && pressedRow != null) {
                    if (Math.hypot(e.getX() - downX, e.getY() - downY) > AndroidUtilities.touchSlop) {
                        releasePressed();
                    }
                } else if (act == android.view.MotionEvent.ACTION_UP || act == android.view.MotionEvent.ACTION_CANCEL) {
                    releasePressed();
                }
                return false;
            }

            @Override
            public void onTouchEvent(@androidx.annotation.NonNull RecyclerView rv, @androidx.annotation.NonNull android.view.MotionEvent e) {
                int act = e.getActionMasked();
                if (act == android.view.MotionEvent.ACTION_UP || act == android.view.MotionEvent.ACTION_CANCEL) {
                    releasePressed();
                }
            }
        });
    }

    public static void styleCardItem(View view, boolean isFirst, boolean isLast) {
        if (view == null) return;
        view.setScaleX(1f);
        view.setScaleY(1f);
        boolean useClassicLayout = !PixelGramConfig.usesMaterialColors() && !PixelGramConfig.useMaterialSettings();
        if (useClassicLayout) {
            view.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        } else {
            ThemeBind.updateTree(view, false);
            M3SchemeGenerator.Roles roles = getRoles();
            float large = AndroidUtilities.dp(PixelGramConfig.useMaterialSettings() ? 20 : Math.max(4, Math.min(32, PixelGramConfig.uiCardRadiusDp)));
            float inner = AndroidUtilities.dp(Math.min(4, PixelGramConfig.uiCardRadiusDp));
            float top = isFirst ? large : inner;
            float bottom = isLast ? large : inner;

            float alphaFactor = PixelGramConfig.useMaterialSettings() ? 1f : 1f - (Math.max(0, Math.min(100, PixelGramConfig.uiTransparency)) / 100f) * 0.30f;
            int cardBg = Theme.multAlpha(roles.cardBg, alphaFactor);
            GradientDrawable gd = new GradientDrawable();
            gd.setColor(cardBg);
            if (!PixelGramConfig.useMaterialSettings() && PixelGramConfig.uiTransparency >= 35) {
                int borderColor = Theme.isCurrentThemeDark()
                        ? ((roles.outlineVariant & 0x00FFFFFF) | 0x44000000)
                        : ((roles.outlineVariant & 0x00FFFFFF) | 0x55000000);
                gd.setStroke(AndroidUtilities.dp(0.8f), borderColor);
            }
            gd.setCornerRadii(new float[]{top, top, top, top, bottom, bottom, bottom, bottom});
            view.setBackground(gd);
        }

        if (PixelGramConfig.uiCompactRows) {
            view.setMinimumHeight(AndroidUtilities.dp(44));
        } else {
            view.setMinimumHeight(AndroidUtilities.dp(52));
        }
        if (view instanceof TextCheckCell || view instanceof TextSettingsCell) {
            boolean material = PixelGramConfig.useMaterialSettings();
            if (material) view.setMinimumHeight(AndroidUtilities.dp(PixelGramConfig.uiCompactRows ? 50 : 56));
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setTwoLineTitle(material);
            } else {
                ((TextSettingsCell) view).setTwoLineTitle(material);
            }
            view.setPadding(view.getPaddingLeft(), 0, view.getPaddingRight(), 0);
        }

        ViewGroup.LayoutParams lp = view.getLayoutParams();
        if (lp instanceof RecyclerView.MarginLayoutParams) {
            RecyclerView.MarginLayoutParams mlp = (RecyclerView.MarginLayoutParams) lp;
            int side = !useClassicLayout ? AndroidUtilities.dp(PixelGramConfig.uiCardMarginDp) : 0;
            int bottomMargin = (!useClassicLayout && !isLast) ? AndroidUtilities.dp(PixelGramConfig.uiCardGapDp) : 0;
            if (mlp.leftMargin != side || mlp.rightMargin != side || mlp.bottomMargin != bottomMargin) {
                mlp.leftMargin = side;
                mlp.rightMargin = side;
                mlp.bottomMargin = bottomMargin;
                view.setLayoutParams(mlp);
            }
        }
    }

    /**
     * Smoothly animates a TextCheckCell switch with Pixel Haptics + Sound without rebinding RecyclerView.
     */
    public static void animateSwitch(View view, boolean checked) {
        PixelHaptics.toggle(view, checked);
        PixelSoundEngine.playToggle(checked);
        if (view instanceof TextCheckCell) {
            ((TextCheckCell) view).setChecked(checked);
            PixelMotion.popView(view);
        }
    }

    public static void tapFeedback(View view) {
        PixelHaptics.click(view);
        PixelSoundEngine.playTap();
    }

    public static void animateSwitchAt(RecyclerListView listView, int position, boolean checked) {
        if (listView == null || position < 0) return;
        RecyclerView.ViewHolder vh = listView.findViewHolderForAdapterPosition(position);
        if (vh != null && vh.itemView instanceof TextCheckCell) {
            ((TextCheckCell) vh.itemView).setChecked(checked);
        } else if (listView.getAdapter() != null) {
            listView.getAdapter().notifyItemChanged(position);
        }
    }

    public static void updateSettingsValueAt(RecyclerListView listView, int position, CharSequence title, CharSequence value, boolean divider) {
        if (listView == null || position < 0) return;
        RecyclerView.ViewHolder vh = listView.findViewHolderForAdapterPosition(position);
        if (vh != null && vh.itemView instanceof TextSettingsCell) {
            ((TextSettingsCell) vh.itemView).setTextAndValue(title, value, true, divider);
        } else if (listView.getAdapter() != null) {
            listView.getAdapter().notifyItemChanged(position);
        }
    }

    public static void showChoiceDialog(Activity activity, String title, String[] items, int selected, IntCallback cb) {
        showChoiceDialog(activity, title, items, selected, null, cb);
    }

    public static void showChoiceDialog(Activity activity, String title, String[] items, int selected, View footer, IntCallback cb) {
        if (activity == null || activity.isFinishing()) return;
        PixelHaptics.click(null);
        PixelSoundEngine.playTap();
        String[] display = new String[items.length];
        for (int i = 0; i < items.length; i++) {
            display[i] = (i == selected ? "✓  " : "    ") + items[i];
        }
        AlertDialog.Builder choices = new AlertDialog.Builder(activity);
        if (footer != null) choices.setView(footer);
        choices.setTitle(title)
                .setItems(display, (d, which) -> {
                    PixelHaptics.tick(null);
                    PixelSoundEngine.playTap();
                    cb.onSelect(which);
                })
                .setNegativeButton(LocaleController.getString(footer == null ? R.string.Cancel : R.string.Done), null)
                .show();
    }

    public static void showInputDialog(Activity activity, String title, String hint, String initial, int inputType, TextCallback cb) {
        if (activity == null || activity.isFinishing()) return;
        PixelHaptics.click(null);
        EditText edit = new EditText(activity);
        edit.setText(initial != null ? initial : "");
        edit.setHint(hint != null ? hint : "");
        edit.setInputType(inputType);
        edit.setSingleLine(false);
        edit.setMaxLines(6);
        edit.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        edit.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteHintText));
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(8), AndroidUtilities.dp(20), AndroidUtilities.dp(4));
        box.addView(edit);

        new AlertDialog.Builder(activity)
                .setTitle(title)
                .setView(box)
                .setPositiveButton(LocaleController.getString(R.string.OK), (d, w) -> {
                    PixelHaptics.success();
                    PixelSoundEngine.playSuccess();
                    cb.onSubmit(edit.getText().toString().trim());
                })
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .show();
    }

    private static final float[][] snowPoints = {
                {0.05f, 0.12f, 1.00f, 0.28f}, {0.13f, 0.45f, 0.75f, 0.34f},
                {0.22f, 0.24f, 1.08f, 0.24f}, {0.31f, 0.68f, 0.85f, 0.31f},
                {0.40f, 0.18f, 0.92f, 0.27f}, {0.49f, 0.54f, 0.72f, 0.36f},
                {0.58f, 0.30f, 1.05f, 0.22f}, {0.66f, 0.75f, 0.80f, 0.33f},
                {0.75f, 0.20f, 0.96f, 0.26f}, {0.84f, 0.60f, 0.74f, 0.35f},
                {0.92f, 0.36f, 1.04f, 0.25f}, {0.18f, 0.84f, 0.68f, 0.38f},
                {0.45f, 0.88f, 0.90f, 0.29f}, {0.72f, 0.46f, 0.78f, 0.32f},
                {0.88f, 0.80f, 0.86f, 0.30f}, {0.09f, 0.58f, 0.82f, 0.28f}
        };

    public static float snowFade(float y) {
        float t = Math.max(0f, Math.min(1f, Math.min(y / 0.1f, (1f - y) / 0.22f)));
        return t * t * (3f - 2f * t);
    }

    private static final long SNOW_EPOCH_NS = System.nanoTime();
    private static Paint headerSnowPaint;
    private static android.graphics.Bitmap snowCrystalLight;
    private static android.graphics.Bitmap snowCrystalDark;
    private static final android.graphics.RectF snowDstRect = new android.graphics.RectF();

    private static android.graphics.Bitmap getSnowCrystal(boolean isDark) {
        android.graphics.Bitmap existing = isDark ? snowCrystalDark : snowCrystalLight;
        if (existing != null && !existing.isRecycled()) {
            return existing;
        }
        int size = Math.max(36, AndroidUtilities.dp(18f));
        android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(
                size, size, android.graphics.Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        float cx = size * 0.5f;
        float cy = size * 0.5f;
        float r = size * 0.42f;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(isDark ? 0xFFFFFFFF : 0xFF4B7BEC);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(Math.max(1.6f, size * 0.068f));
        for (int a = 0; a < 6; a++) {
            double rad = a * (Math.PI / 3.0);
            float cos = (float) Math.cos(rad);
            float sin = (float) Math.sin(rad);
            c.drawLine(cx, cy, cx + cos * r, cy + sin * r, p);
            float bx = cx + cos * (r * 0.62f);
            float by = cy + sin * (r * 0.62f);
            float branchLen = r * 0.30f;
            for (int side = -1; side <= 1; side += 2) {
                double br = rad + side * (Math.PI / 3.0);
                c.drawLine(bx, by,
                        bx + (float) Math.cos(br) * branchLen,
                        by + (float) Math.sin(br) * branchLen, p);
            }
        }
        if (isDark) {
            snowCrystalDark = bmp;
        } else {
            snowCrystalLight = bmp;
        }
        return bmp;
    }

    public static void drawHeaderSnow(Canvas canvas, int width, float maxH, boolean isDark) {
        drawHeaderSnow(null, canvas, width, maxH, isDark);
    }

    public static void drawHeaderSnow(View host, Canvas canvas, int width, float maxH, boolean isDark) {
        drawSnow(host, canvas, width, maxH, isDark, false);
    }

    public static void drawSnow(View host, Canvas canvas, int width, float maxH, boolean isDark, boolean chat) {
        if (canvas == null || width <= 0 || maxH <= 0) return;
        if (headerSnowPaint == null) {
            headerSnowPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        }
        double tSec = (System.nanoTime() - SNOW_EPOCH_NS) * 1e-9;
        int baseTint = isDark ? 0xFFFFFFFF : 0xFF4B7BEC;
        android.graphics.Bitmap crystal = getSnowCrystal(isDark);
        float[][] pts = snowPoints;
        int count = pts.length * (chat ? 3 : 1);
        float swayAmp = AndroidUtilities.dp(8f);
        float topPad = AndroidUtilities.dp(6f);
        canvas.save();
        canvas.clipRect(0, 0, width, maxH);
        for (int i = 0; i < count; i++) {
            int k = i % pts.length;
            float xBase = pts[k][0];
            float yBase = pts[k][1];
            float s = pts[k][2];
            float speed = pts[k][3] * (chat ? 0.22f : 1f);
            float yFrac = (float) ((yBase + i * 0.137 + tSec * speed) % 1.15);
            if (yFrac < 0f) yFrac += 1.15f;
            float sway = (float) Math.sin(tSec * 1.4 + i * 1.3) * swayAmp;
            float px = width * ((xBase + (i / pts.length) * 0.327f) % 1f) + sway;
            float py = maxH * yFrac - topPad;
            int alpha = isDark ? (i % 2 == 0 ? 0x9E : 0x6A) : (i % 2 == 0 ? 0x8C : 0x58);
            alpha = Math.round(alpha * snowFade(py / maxH) * (chat ? 0.66f : 1f));
            if (alpha <= 0) continue;
            if (i % 3 == 0) {
                float half = AndroidUtilities.dp(6.5f * s);
                float angle = (float) ((tSec * (i % 2 == 0 ? 28.0 : -22.0) + i * 37.0) % 360.0);
                headerSnowPaint.setColor(0xFFFFFFFF);
                headerSnowPaint.setAlpha(alpha);
                snowDstRect.set(px - half, py - half, px + half, py + half);
                canvas.save();
                canvas.rotate(angle, px, py);
                canvas.drawBitmap(crystal, null, snowDstRect, headerSnowPaint);
                canvas.restore();
            } else {
                headerSnowPaint.setColor((baseTint & 0x00FFFFFF) | (alpha << 24));
                canvas.drawCircle(px, py, AndroidUtilities.dp(2.3f * s), headerSnowPaint);
            }
        }
        canvas.restore();
        if (host != null && (chat || PixelGramConfig.yougramSnowfall)
                && host.isAttachedToWindow() && host.getWindowVisibility() == View.VISIBLE
                && !org.telegram.messenger.ApplicationLoader.mainInterfaceStopped
                && !org.telegram.messenger.ApplicationLoader.mainInterfacePaused) {
            // Cap gentle snowfall to ~30 FPS (4x fewer GPU redraws on 120Hz OLEDs vs VSync loop)
            if (chat) {
                host.postInvalidateDelayed(33L);
            } else {
                host.postInvalidateDelayed(33L, 0, 0, width, (int) Math.ceil(maxH));
            }
        }
    }

    public static final int EXPLAIN_TOGGLE = 0;
    public static final int EXPLAIN_GHOST = 1;
    public static final int EXPLAIN_SPY = 2;
    public static final int EXPLAIN_SHIELD = 3;
    public static final int EXPLAIN_PROXY = 4;
    public static final int EXPLAIN_JSON = 5;
    public static final int EXPLAIN_NOTIFY = 6;
    public static final int EXPLAIN_TIMER = 7;
    public static final int EXPLAIN_VOICE = 8;
    public static final int EXPLAIN_OTHER = 9;

    public static final class GhostHeaderDrawable extends android.graphics.drawable.Drawable {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint eyePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path path = new android.graphics.Path();
        private boolean enabled;
        private int iconColor = Color.WHITE;
        private boolean hasCustomColor = false;
        private int alpha = 255;
        private final android.graphics.DashPathEffect dashEffect = new android.graphics.DashPathEffect(
                new float[]{AndroidUtilities.dp(2.8f), AndroidUtilities.dp(2.2f)}, 0f);

        public GhostHeaderDrawable(boolean enabled) {
            this.enabled = enabled;
            fillPaint.setStyle(Paint.Style.FILL);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
            eyePaint.setStyle(Paint.Style.FILL);
            eyePaint.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR));
        }

        public void setGhostEnabled(boolean enabled) {
            if (this.enabled != enabled) {
                this.enabled = enabled;
                invalidateSelf();
            }
        }

        public void setIconColor(int color) {
            this.iconColor = color;
            this.hasCustomColor = true;
            invalidateSelf();
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter colorFilter) {
            fillPaint.setColorFilter(colorFilter);
            strokePaint.setColorFilter(colorFilter);
        }

        @Override
        public void setAlpha(int alpha) {
            int clamped = Math.max(0, Math.min(255, alpha));
            if (this.alpha != clamped) {
                this.alpha = clamped;
                invalidateSelf();
            }
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }

        @Override
        public int getIntrinsicWidth() {
            return AndroidUtilities.dp(28);
        }

        @Override
        public int getIntrinsicHeight() {
            return AndroidUtilities.dp(28);
        }

        @Override
        public void draw(Canvas canvas) {
            android.graphics.Rect b = getBounds();
            float w = b.width();
            float h = b.height();
            if (w <= 0 || h <= 0) return;
            float cx = b.left + w / 2f;
            float top = b.top + h * 0.08f;
            float bot = b.top + h * 0.92f;
            float left = b.left + w * 0.11f;
            float right = b.left + w * 0.89f;
            float gw = right - left;
            float arcBot = top + gw * 0.52f;

            path.reset();
            path.moveTo(left, arcBot);
            path.cubicTo(left, top - gw * 0.04f, right, top - gw * 0.04f, right, arcBot);
            path.lineTo(right, bot - h * 0.06f);
            float seg = gw / 3f;
            float waveH = h * 0.08f;
            path.quadTo(right - seg * 0.5f, bot + waveH * 0.4f, right - seg, bot - waveH);
            path.quadTo(right - seg * 1.5f, bot - waveH * 2.1f, right - seg * 2f, bot - waveH);
            path.quadTo(left + seg * 0.5f, bot + waveH * 0.4f, left, bot - h * 0.06f);
            path.close();

            int c = hasCustomColor ? iconColor : Theme.getColor(Theme.key_actionBarDefaultIcon);
            if (c == 0) c = iconColor;

            float eyeY = top + (bot - top) * 0.42f;
            float eyeDx = gw * 0.18f;
            float eyeR = Math.max(1.5f, gw * 0.085f);

            if (enabled) {
                int saved = canvas.saveLayer(b.left, b.top, b.right, b.bottom, null);
                fillPaint.setColor(c);
                fillPaint.setAlpha(alpha);
                canvas.drawPath(path, fillPaint);
                canvas.drawCircle(cx - eyeDx, eyeY, eyeR, eyePaint);
                canvas.drawCircle(cx + eyeDx, eyeY, eyeR, eyePaint);
                canvas.restoreToCount(saved);
            } else {
                strokePaint.setColor(c);
                strokePaint.setAlpha(Math.round(145 * (alpha / 255f)));
                strokePaint.setStrokeWidth(AndroidUtilities.dp(1.7f));
                strokePaint.setPathEffect(dashEffect);
                canvas.drawPath(path, strokePaint);
                fillPaint.setColor(c);
                fillPaint.setAlpha(Math.round(135 * (alpha / 255f)));
                canvas.drawCircle(cx - eyeDx, eyeY, eyeR * 0.85f, fillPaint);
                canvas.drawCircle(cx + eyeDx, eyeY, eyeR * 0.85f, fillPaint);
            }
        }
    }

    public interface ExplainCardDrawer {
        void drawCard(Canvas c, boolean after, float bodyL, float bodyTop, float bodyR, float bodyBtm,
                      M3SchemeGenerator.Roles roles, Paint p, Paint tp, android.graphics.RectF r);
    }

    public static void showCustomExplainDialog(Activity act, String title, String desc, ExplainCardDrawer drawer) {
        if (act == null || act.isFinishing() || title == null || drawer == null) return;
        PixelHaptics.tick(null);
        boolean ru = isRu();

        LinearLayout wrap = new LinearLayout(act);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(8), AndroidUtilities.dp(20), AndroidUtilities.dp(4));

        View graphic = new View(act) {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final android.graphics.RectF r = new android.graphics.RectF();

            @Override
            protected void onDraw(Canvas c) {
                super.onDraw(c);
                M3SchemeGenerator.Roles roles = getRoles();
                int w = getWidth();
                int h = getHeight();
                if (w <= 0 || h <= 0) return;

                int gap = AndroidUtilities.dp(14);
                float cardW = (w - gap) / 2f;
                float cardH = h;
                float rad = AndroidUtilities.dp(14);

                for (int side = 0; side < 2; side++) {
                    boolean after = side == 1;
                    float left = side == 0 ? 0f : (cardW + gap);
                    float right = left + cardW;
                    float midX = (left + right) / 2f;

                    p.setStyle(Paint.Style.FILL);
                    p.setColor(roles.surfaceContainerHigh);
                    r.set(left, 0, right, cardH);
                    c.drawRoundRect(r, rad, rad, p);

                    tp.setTextAlign(Paint.Align.CENTER);
                    tp.setTextSize(AndroidUtilities.dp(11.5f));
                    tp.setColor(after ? roles.primary : roles.onSurfaceVariant);
                    c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("После", "After")) : (org.pixelgram.ui.PixelGramI18n.tr("До", "Before")), midX, AndroidUtilities.dp(18), tp);

                    drawer.drawCard(c, after,
                            left + AndroidUtilities.dp(10), AndroidUtilities.dp(26),
                            right - AndroidUtilities.dp(10), cardH - AndroidUtilities.dp(10),
                            roles, p, tp, r);
                }
                tp.setTextAlign(Paint.Align.CENTER);
                tp.setTextSize(AndroidUtilities.dp(13));
                tp.setColor(roles.primary);
                c.drawText("→", w / 2f, cardH * 0.57f + AndroidUtilities.dp(4), tp);
            }
        };
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(128));
        glp.bottomMargin = AndroidUtilities.dp(12);
        wrap.addView(graphic, glp);

        android.widget.TextView msgTv = new android.widget.TextView(act);
        msgTv.setText(desc);
        msgTv.setTextSize(14);
        msgTv.setTextColor(getRoles().onSurfaceVariant);
        wrap.addView(msgTv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        new AlertDialog.Builder(act)
                .setTitle(title)
                .setView(wrap)
                .setPositiveButton("OK", null)
                .show();
    }

    public static void showVisualExplainDialog(Activity act, String title, String desc, int mode) {
        if (act == null || act.isFinishing() || title == null) return;
        PixelHaptics.tick(null);
        boolean ru = isRu();

        LinearLayout wrap = new LinearLayout(act);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(8), AndroidUtilities.dp(20), AndroidUtilities.dp(4));

        View graphic = new View(act) {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final android.graphics.RectF r = new android.graphics.RectF();

            @Override
            protected void onDraw(Canvas c) {
                super.onDraw(c);
                M3SchemeGenerator.Roles roles = getRoles();
                int w = getWidth();
                int h = getHeight();
                if (w <= 0 || h <= 0) return;

                int gap = AndroidUtilities.dp(14);
                float cardW = (w - gap) / 2f;
                float cardH = h;
                float rad = AndroidUtilities.dp(14);

                for (int side = 0; side < 2; side++) {
                    boolean after = side == 1;
                    float left = side == 0 ? 0f : (cardW + gap);
                    float right = left + cardW;
                    float midX = (left + right) / 2f;
                    float midY = cardH * 0.57f;

                    p.setStyle(Paint.Style.FILL);
                    p.setColor(roles.surfaceContainerHigh);
                    r.set(left, 0, right, cardH);
                    c.drawRoundRect(r, rad, rad, p);

                    tp.setTextAlign(Paint.Align.CENTER);
                    tp.setTextSize(AndroidUtilities.dp(11.5f));
                    tp.setColor(after ? roles.primary : roles.onSurfaceVariant);
                    c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("После", "After")) : (org.pixelgram.ui.PixelGramI18n.tr("До", "Before")), midX, AndroidUtilities.dp(18), tp);

                    float bodyL = left + AndroidUtilities.dp(12);
                    float bodyR = right - AndroidUtilities.dp(12);
                    float bodyTop = AndroidUtilities.dp(28);
                    float bodyBtm = cardH - AndroidUtilities.dp(10);

                    if (mode == EXPLAIN_GHOST) {
                        // Chat bubble before (✓✓ В сети) vs after (✓ Скрыто)
                        p.setColor(roles.surfaceContainerLowest);
                        r.set(bodyL, bodyTop, bodyR, bodyTop + AndroidUtilities.dp(22));
                        c.drawRoundRect(r, AndroidUtilities.dp(8), AndroidUtilities.dp(8), p);
                        tp.setTextSize(AndroidUtilities.dp(10.5f));
                        tp.setColor(after ? roles.primary : 0xFF4CAF50);
                        c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("👻 Призрак", "👻 Stealth")) : (org.pixelgram.ui.PixelGramI18n.tr("● в сети", "● online")),
                                midX, bodyTop + AndroidUtilities.dp(14.5f), tp);

                        p.setColor(after ? roles.primaryContainer : roles.surfaceContainerLowest);
                        r.set(bodyL + AndroidUtilities.dp(10), bodyTop + AndroidUtilities.dp(28), bodyR, bodyBtm);
                        c.drawRoundRect(r, AndroidUtilities.dp(10), AndroidUtilities.dp(10), p);
                        tp.setTextSize(AndroidUtilities.dp(11.5f));
                        tp.setColor(after ? roles.onPrimaryContainer : roles.onSurfaceVariant);
                        c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("✓ Не прочит.", "✓ Unread")) : (org.pixelgram.ui.PixelGramI18n.tr("✓✓ Прочит.", "✓✓ Read")),
                                (bodyL + AndroidUtilities.dp(10) + bodyR) / 2f, bodyTop + AndroidUtilities.dp(50), tp);
                    } else if (mode == EXPLAIN_SPY) {
                        // Empty deleted message vs saved bubble with trash mark
                        if (!after) {
                            p.setStyle(Paint.Style.STROKE);
                            p.setStrokeWidth(AndroidUtilities.dp(1.2f));
                            p.setColor(roles.outline);
                            r.set(bodyL, bodyTop + AndroidUtilities.dp(8), bodyR, bodyBtm - AndroidUtilities.dp(8));
                            c.drawRoundRect(r, AndroidUtilities.dp(10), AndroidUtilities.dp(10), p);
                            p.setStyle(Paint.Style.FILL);
                            tp.setTextSize(AndroidUtilities.dp(11));
                            tp.setColor(roles.onSurfaceVariant);
                            c.drawText(org.pixelgram.ui.PixelGramI18n.tr("Пусто (удалено)", "Gone (deleted)"), midX, midY + AndroidUtilities.dp(4), tp);
                        } else {
                            p.setColor(roles.primaryContainer);
                            r.set(bodyL, bodyTop + AndroidUtilities.dp(4), bodyR, bodyBtm - AndroidUtilities.dp(4));
                            c.drawRoundRect(r, AndroidUtilities.dp(10), AndroidUtilities.dp(10), p);
                            tp.setTextSize(AndroidUtilities.dp(11));
                            tp.setColor(roles.onPrimaryContainer);
                            c.drawText(org.pixelgram.ui.PixelGramI18n.tr("Текст сохранён", "Saved text"), midX, bodyTop + AndroidUtilities.dp(26), tp);
                            tp.setTextSize(AndroidUtilities.dp(10));
                            tp.setColor(roles.primary);
                            c.drawText(org.pixelgram.ui.PixelGramI18n.tr("🗑 удалено • 14:20", "🗑 deleted • 14:20"), midX, bodyTop + AndroidUtilities.dp(44), tp);
                        }
                    } else if (mode == EXPLAIN_SHIELD) {
                        p.setColor(after ? roles.primaryContainer : roles.surfaceContainerLowest);
                        r.set(bodyL, bodyTop + AndroidUtilities.dp(6), bodyR, bodyBtm - AndroidUtilities.dp(6));
                        c.drawRoundRect(r, AndroidUtilities.dp(10), AndroidUtilities.dp(10), p);
                        tp.setTextSize(AndroidUtilities.dp(10.5f));
                        tp.setColor(after ? roles.onPrimaryContainer : 0xFFE57373);
                        c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("🛡 Проверено", "🛡 Protected")) : "scam.link/?utm=",
                                midX, midY - AndroidUtilities.dp(4), tp);
                        tp.setTextSize(AndroidUtilities.dp(9.5f));
                        tp.setColor(roles.onSurfaceVariant);
                        c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("Трекеры убраны", "Trackers stripped")) : (org.pixelgram.ui.PixelGramI18n.tr("Без защиты", "Unchecked")),
                                midX, midY + AndroidUtilities.dp(14), tp);
                    } else if (mode == EXPLAIN_PROXY) {
                        p.setColor(after ? roles.primaryContainer : roles.surfaceContainerLowest);
                        r.set(bodyL, bodyTop + AndroidUtilities.dp(8), bodyR, bodyBtm - AndroidUtilities.dp(8));
                        c.drawRoundRect(r, AndroidUtilities.dp(10), AndroidUtilities.dp(10), p);
                        p.setColor(after ? 0xFF4CAF50 : 0xFFE57373);
                        c.drawCircle(bodyL + AndroidUtilities.dp(14), midY, AndroidUtilities.dp(5), p);
                        tp.setTextSize(AndroidUtilities.dp(11));
                        tp.setColor(after ? roles.onPrimaryContainer : roles.onSurfaceVariant);
                        c.drawText(after ? "MTProto • 38ms" : (org.pixelgram.ui.PixelGramI18n.tr("Нет сети...", "Connecting...")),
                                midX + AndroidUtilities.dp(6), midY + AndroidUtilities.dp(4), tp);
                    } else if (mode == EXPLAIN_JSON) {
                        p.setColor(after ? roles.primaryContainer : roles.surfaceContainerLowest);
                        r.set(bodyL, bodyTop + AndroidUtilities.dp(6), bodyR, bodyBtm - AndroidUtilities.dp(6));
                        c.drawRoundRect(r, AndroidUtilities.dp(10), AndroidUtilities.dp(10), p);
                        tp.setTextSize(AndroidUtilities.dp(11));
                        tp.setColor(after ? roles.onPrimaryContainer : roles.onSurfaceVariant);
                        c.drawText(after ? "config.json" : (org.pixelgram.ui.PixelGramI18n.tr("Ручная настр.", "Manual setup")),
                                midX, midY - AndroidUtilities.dp(3), tp);
                        tp.setTextSize(AndroidUtilities.dp(9.5f));
                        tp.setColor(roles.primary);
                        c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("Экспорт / Импорт ✓", "Export / Import ✓")) : (org.pixelgram.ui.PixelGramI18n.tr("По одному", "One by one")),
                                midX, midY + AndroidUtilities.dp(14), tp);
                    } else if (mode == EXPLAIN_NOTIFY) {
                        // Notification shade mock: persistent notification vs clean shade
                        p.setColor(roles.surfaceContainerLowest);
                        r.set(bodyL, bodyTop, bodyR, bodyBtm);
                        c.drawRoundRect(r, AndroidUtilities.dp(10), AndroidUtilities.dp(10), p);
                        if (!after) {
                            p.setColor(roles.primaryContainer);
                            r.set(bodyL + AndroidUtilities.dp(6), bodyTop + AndroidUtilities.dp(8), bodyR - AndroidUtilities.dp(6), bodyTop + AndroidUtilities.dp(42));
                            c.drawRoundRect(r, AndroidUtilities.dp(8), AndroidUtilities.dp(8), p);
                            tp.setTextSize(AndroidUtilities.dp(10));
                            tp.setColor(roles.onPrimaryContainer);
                            c.drawText("PixelGram", midX, bodyTop + AndroidUtilities.dp(22), tp);
                            tp.setTextSize(AndroidUtilities.dp(9));
                            c.drawText(org.pixelgram.ui.PixelGramI18n.tr("Ожидание...", "Waiting..."), midX, bodyTop + AndroidUtilities.dp(35), tp);
                        } else {
                            tp.setTextSize(AndroidUtilities.dp(10.5f));
                            tp.setColor(roles.onSurfaceVariant);
                            c.drawText(org.pixelgram.ui.PixelGramI18n.tr("Шторка чистая ✓", "Clean shade ✓"), midX, midY + AndroidUtilities.dp(4), tp);
                        }
                    } else if (mode == EXPLAIN_TIMER) {
                        p.setColor(after ? roles.primaryContainer : roles.surfaceContainerLowest);
                        r.set(bodyL, bodyTop + AndroidUtilities.dp(6), bodyR, bodyBtm - AndroidUtilities.dp(6));
                        c.drawRoundRect(r, AndroidUtilities.dp(10), AndroidUtilities.dp(10), p);
                        tp.setTextSize(AndroidUtilities.dp(11));
                        tp.setColor(after ? roles.onPrimaryContainer : roles.onSurfaceVariant);
                        c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("Авто-очистка", "Auto-clean")) : (org.pixelgram.ui.PixelGramI18n.tr("Хранить всё", "Keep all")),
                                midX, midY - AndroidUtilities.dp(3), tp);
                        tp.setTextSize(AndroidUtilities.dp(10));
                        tp.setColor(roles.primary);
                        c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("Старше N дн. 🗑", "Older than N d 🗑")) : "120 MB+",
                                midX, midY + AndroidUtilities.dp(14), tp);
                    } else if (mode == EXPLAIN_VOICE) {
                        p.setColor(roles.primaryContainer);
                        r.set(bodyL, bodyTop + AndroidUtilities.dp(4), bodyR, bodyTop + AndroidUtilities.dp(28));
                        c.drawRoundRect(r, AndroidUtilities.dp(9), AndroidUtilities.dp(9), p);
                        tp.setTextSize(AndroidUtilities.dp(10.5f));
                        tp.setColor(roles.onPrimaryContainer);
                        c.drawText("▶ ||||||| 0:18", midX, bodyTop + AndroidUtilities.dp(20), tp);
                        if (after) {
                            p.setColor(roles.surfaceContainerLowest);
                            r.set(bodyL, bodyTop + AndroidUtilities.dp(32), bodyR, bodyBtm);
                            c.drawRoundRect(r, AndroidUtilities.dp(8), AndroidUtilities.dp(8), p);
                            tp.setTextSize(AndroidUtilities.dp(10));
                            tp.setColor(roles.onSurface);
                            c.drawText(org.pixelgram.ui.PixelGramI18n.tr("«Привет, всё ок!»", "\"Hi, all good!\""), midX, bodyTop + AndroidUtilities.dp(50), tp);
                        }
                    } else if (mode == EXPLAIN_OTHER) {
                        p.setColor(after ? roles.primaryContainer : roles.surfaceContainerLowest);
                        r.set(bodyL, bodyTop + AndroidUtilities.dp(6), bodyR, bodyBtm - AndroidUtilities.dp(6));
                        c.drawRoundRect(r, AndroidUtilities.dp(10), AndroidUtilities.dp(10), p);
                        tp.setTextSize(AndroidUtilities.dp(11));
                        tp.setColor(after ? roles.onPrimaryContainer : roles.onSurfaceVariant);
                        c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("Настроено ✓", "Customized ✓")) : (org.pixelgram.ui.PixelGramI18n.tr("Стандарт", "Default")),
                                midX, midY + AndroidUtilities.dp(4), tp);
                    } else {
                        // Material 3 Switch toggle off vs on
                        float swW = AndroidUtilities.dp(48);
                        float swH = AndroidUtilities.dp(26);
                        r.set(midX - swW / 2f, midY - swH / 2f, midX + swW / 2f, midY + swH / 2f);
                        p.setColor(after ? roles.primary : roles.surfaceContainerLowest);
                        c.drawRoundRect(r, swH / 2f, swH / 2f, p);
                        if (!after) {
                            p.setStyle(Paint.Style.STROKE);
                            p.setStrokeWidth(AndroidUtilities.dp(1.5f));
                            p.setColor(roles.outline);
                            c.drawRoundRect(r, swH / 2f, swH / 2f, p);
                            p.setStyle(Paint.Style.FILL);
                        }
                        float knobR = after ? AndroidUtilities.dp(9) : AndroidUtilities.dp(7);
                        float knobX = after ? (r.right - AndroidUtilities.dp(13)) : (r.left + AndroidUtilities.dp(13));
                        p.setColor(after ? roles.onPrimary : roles.outline);
                        c.drawCircle(knobX, midY, knobR, p);
                    }
                }
                tp.setTextAlign(Paint.Align.CENTER);
                tp.setTextSize(AndroidUtilities.dp(13));
                tp.setColor(roles.primary);
                c.drawText("→", w / 2f, cardH * 0.57f + AndroidUtilities.dp(4), tp);
            }
        };
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(128));
        glp.bottomMargin = AndroidUtilities.dp(12);
        wrap.addView(graphic, glp);

        android.widget.TextView msgTv = new android.widget.TextView(act);
        msgTv.setText(desc);
        msgTv.setTextSize(14);
        msgTv.setTextColor(getRoles().onSurfaceVariant);
        wrap.addView(msgTv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        new AlertDialog.Builder(act)
                .setTitle(title)
                .setView(wrap)
                .setPositiveButton("OK", null)
                .show();
    }

    public static boolean isIgnoringBatteryOptimizations(Context ctx) {
        if (ctx == null || android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.M) return true;
        try {
            android.os.PowerManager pm = (android.os.PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
            return pm == null || pm.isIgnoringBatteryOptimizations(ctx.getPackageName());
        } catch (Throwable ignored) {
            return true;
        }
    }

    public static void requestIgnoreBatteryOptimizations(Activity act) {
        if (act == null || act.isFinishing() || android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.M) return;
        try {
            android.content.Intent intent = new android.content.Intent(
                    android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    android.net.Uri.parse("package:" + act.getPackageName()));
            act.startActivity(intent);
        } catch (Throwable e) {
            try {
                act.startActivity(new android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Throwable ignored) {}
        }
    }

    public static void showBatteryOptimizationDialog(Activity act) {
        if (act == null || act.isFinishing()) return;
        boolean ru = isRu();
        boolean ignored = isIgnoringBatteryOptimizations(act);
        new AlertDialog.Builder(act)
                .setTitle(org.pixelgram.ui.PixelGramI18n.tr("Быстрые уведомления в фоне", "Instant Background Notifications"))
                .setMessage(ignored
                        ? (org.pixelgram.ui.PixelGramI18n.tr("Оптимизация батареи для PixelGram уже отключена — фоновое соединение работает без ограничений.", "Battery optimization is already disabled for PixelGram."))
                        : (org.pixelgram.ui.PixelGramI18n.tr("Чтобы уведомления о сообщениях и звонках приходили мгновенно напрямую от серверов Telegram (без задержек 10–20 сек), отключите оптимизацию батареи для PixelGram.", "To receive message and call notifications instantly via direct background connection without 10–20s delays, disable battery optimization for PixelGram.")))
                .setPositiveButton(ignored
                        ? LocaleController.getString(R.string.OK)
                        : (org.pixelgram.ui.PixelGramI18n.tr("Отключить оптимизацию", "Disable optimization")), (d, w) -> {
                    if (!ignored) {
                        requestIgnoreBatteryOptimizations(act);
                    }
                })
                .setNegativeButton(ignored ? null : (org.pixelgram.ui.PixelGramI18n.tr("Позже", "Later")), null)
                .show();
    }

    public static Context contextOrNull(View view) {
        return view != null ? view.getContext() : null;
    }
}
