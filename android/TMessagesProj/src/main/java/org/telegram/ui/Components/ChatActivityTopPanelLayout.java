package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;

import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;

import me.vkryl.android.animator.ListAnimator;

public class ChatActivityTopPanelLayout extends AnimatedLinearLayout {
    public ChatActivityTopPanelLayout(@NonNull Context context) {
        super(context);

        setOrientation(LinearLayout.VERTICAL);
        updateColors();
    }

    BlurredBackgroundDrawable backgroundDrawable;

    public void setBlurredBackground(BlurredBackgroundDrawable background) {
        backgroundDrawable = background;
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        checkBoundsAndClipping();
    }

    @Override
    protected void onItemsChanged() {
        super.onItemsChanged();
        checkBoundsAndClipping();
        invalidate();
    }

    @Override
    public void setPadding(int left, int top, int right, int bottom) {
        super.setPadding(left, top, right, bottom);
        checkBoundsAndClipping();
        invalidate();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        return super.dispatchTouchEvent(ev)
                || ev.getAction() == MotionEvent.ACTION_DOWN && backgroundDrawable != null && backgroundDrawable.getBounds().contains((int) ev.getX(), (int) ev.getY());
    }

    private final Path clipPath = new Path();
    private final RectF clipRectF = new RectF();

    private void checkBoundsAndClipping() {
        final float bgHeight = getMetadata().getTotalHeight();
        final float bgAlpha = getMetadata().getTotalVisibility();

        clipRectF.set(getPaddingLeft(), getPaddingTop(), getMeasuredWidth() - getPaddingRight(), getPaddingTop() + bgHeight);

        final float m3R = dp(org.pixelgram.ui.M3Tokens.CHAT_PANEL_RADIUS);
        final float r = Math.min(org.pixelgram.PixelGramConfig.useMaterialChats() ? m3R : dp(18), Math.min(clipRectF.width(), clipRectF.height()) / 2f);
        clipPath.rewind();
        clipPath.addRoundRect(clipRectF, r, r, Path.Direction.CW);

        if (backgroundDrawable != null) {
            backgroundDrawable.setAlpha((int) (bgAlpha * 255));
            backgroundDrawable.setBounds(getPaddingLeft() - dp(7), 0, getMeasuredWidth() - getPaddingRight() + dp(7), getPaddingTop() + getPaddingBottom() + (int) bgHeight);
            backgroundDrawable.setRadius(r);
        }
    }

    public void updateColors() {
        if (backgroundDrawable != null) {
            backgroundDrawable.updateColors();
        }

        final int color = Theme.getColor(Theme.key_windowBackgroundWhite);
        final int alpha = Color.alpha(color);

        invalidate();
    }

    private FragmentContextView callFragmentContextView;

    public void setCallFragmentContextView(FragmentContextView fragmentContextView) {
        callFragmentContextView = fragmentContextView;
        callFragmentContextView.getCapsuleBlobDrawable().setCallback(this);
    }

    @Override
    protected boolean verifyDrawable(@NonNull Drawable who) {
        return super.verifyDrawable(who) || callFragmentContextView != null && callFragmentContextView.getCapsuleBlobDrawable() == who;
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        if (getMetadata().getTotalVisibility() == 0) return;

        if (org.pixelgram.PixelGramConfig.useMaterialChats() && clipRectF.height() >= 2) {
            org.pixelgram.ui.M3SchemeGenerator.Roles roles = org.pixelgram.ui.M3SchemeGenerator.getCurrentRoles(Theme.isCurrentThemeDark());
            float totalVis = getMetadata().getTotalVisibility();
            float r = Math.min(dp(org.pixelgram.ui.M3Tokens.CHAT_PANEL_RADIUS), Math.min(clipRectF.width(), clipRectF.height()) / 2f);
            android.graphics.Paint cardFill = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            cardFill.setColor(org.pixelgram.ui.M3Tokens.withAlpha(roles.surfaceContainer, Math.round(240 * totalVis)));
            canvas.drawRoundRect(clipRectF, r, r, cardFill);
        } else if (backgroundDrawable != null) {
            backgroundDrawable.draw(canvas);
        }

        boolean callDrawn = false;
        if (callFragmentContextView != null) {
            final int style = callFragmentContextView.getCurrentStyle();
            if (style == FragmentContextView.STYLE_ACTIVE_GROUP_CALL || style == FragmentContextView.STYLE_CONNECTING_GROUP_CALL) {
                for (int a = 0, N = getEntriesCount(); a < N; a++) {
                    final ListAnimator.Entry<AnimatedLinearLayout.Holder> entry = getEntry(a);
                    final float top = getPaddingTop() + entry.getRectF().top;
                    final View view = entry.item.view;
                    final float alpha = entry.getVisibility();
                    if (alpha <= 0) {
                        continue;
                    }

                    if (callFragmentContextView == view || callFragmentContextView.getParent() == view) {
                        final CapsuleBlobDrawable capsuleBlobDrawable = callFragmentContextView.getCapsuleBlobDrawable();

                        final int p = capsuleBlobDrawable.getRequiredInset();
                        final int h = dp(36) + p * 2;
                        capsuleBlobDrawable.setBounds(getPaddingLeft() - p, -p, getMeasuredWidth() - getPaddingRight() + p, -p + h);
                        capsuleBlobDrawable.setAlpha((int) (255 * alpha));
                        canvas.save();
                        canvas.translate(0, top);
                        capsuleBlobDrawable.draw(canvas);
                        canvas.restore();

                        callDrawn = true;
                    }
                }
            }
        }

        canvas.save();
        canvas.clipPath(clipPath);
        for (int a = 0, N = getEntriesCount(); a < N; a++) {
            final ListAnimator.Entry<AnimatedLinearLayout.Holder> entry = getEntry(a);
            final float top = getPaddingTop() + entry.getRectF().top;
            final View view = entry.item.view;

            final float position = entry.getPosition();
            final float alpha = entry.getVisibility() * Math.min(1, position);

            if (alpha <= 0) {
                continue;
            }

            if (callDrawn && callFragmentContextView != null && (callFragmentContextView == view || callFragmentContextView.getParent() == view)) {
                continue;
            }

            if (org.pixelgram.PixelGramConfig.useMaterialChats()) continue;
            final int wasAlpha = Theme.dividerPaint.getAlpha();
            Theme.dividerPaint.setAlpha((int) (wasAlpha * alpha));
            final float offsetL = getPaddingLeft() + dp(16) * (1f - alpha);
            final float offsetR = getPaddingRight() + dp(16) * (1f - alpha);
            canvas.drawLine(offsetL, top, getWidth() - offsetR, top, Theme.dividerPaint);
            Theme.dividerPaint.setAlpha(wasAlpha);
        }

        super.dispatchDraw(canvas);
        if (org.pixelgram.PixelGramConfig.useMaterialChats() && clipRectF.height() >= 2) {
            org.pixelgram.ui.M3SchemeGenerator.Roles roles = org.pixelgram.ui.M3SchemeGenerator.getCurrentRoles(Theme.isCurrentThemeDark());
            float totalVis = getMetadata().getTotalVisibility();
            int divider = org.pixelgram.ui.M3Tokens.withAlpha(roles.outlineVariant, Math.round(44 * totalVis));
            for (int i = 0; i < getEntriesCount(); i++) {
                ListAnimator.Entry<AnimatedLinearLayout.Holder> entry = getEntry(i);
                float y = Math.round(getPaddingTop() + entry.getRectF().top);
                if (y > clipRectF.top + dp(2) && y < clipRectF.bottom - dp(2) && entry.getVisibility() > 0) {
                    canvas.drawRect(clipRectF.left + dp(16), y, clipRectF.right - dp(16), y + Math.max(1f, dp(0.75f)),
                            Theme.fillingPaint(Theme.multAlpha(divider, entry.getVisibility())));
                }
            }
        }
        canvas.restore();
        if (org.pixelgram.PixelGramConfig.useMaterialChats() && clipRectF.height() >= 2) {
            org.pixelgram.ui.M3SchemeGenerator.Roles roles = org.pixelgram.ui.M3SchemeGenerator.getCurrentRoles(Theme.isCurrentThemeDark());
            float totalVis = getMetadata().getTotalVisibility();
            float r = Math.min(dp(org.pixelgram.ui.M3Tokens.CHAT_PANEL_RADIUS), Math.min(clipRectF.width(), clipRectF.height()) / 2f);
            android.graphics.Paint stroke = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            stroke.setStyle(android.graphics.Paint.Style.STROKE);
            stroke.setStrokeWidth(Math.max(1f, dp(1)));
            stroke.setColor(org.pixelgram.ui.M3Tokens.withAlpha(roles.outlineVariant, Math.round(org.pixelgram.ui.M3Tokens.OUTLINE_HAIRLINE_ALPHA * totalVis)));
            canvas.drawRoundRect(clipRectF, r, r, stroke);
        }
    }
}
