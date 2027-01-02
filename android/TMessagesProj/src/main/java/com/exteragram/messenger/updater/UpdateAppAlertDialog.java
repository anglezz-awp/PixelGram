package com.exteragram.messenger.updater;

import android.app.Activity;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

public class UpdateAppAlertDialog extends BottomSheet {
    protected final Activity parentActivity;
    protected final org.telegram.tlgen.TLGen_help_AppUpdate_appUpdate appUpdate;
    protected final int currentAccount;
    protected final LinearLayout linearLayout;
    protected final TextView textView;
    protected final TextView messageTextView;
    protected final TextView changelogTextView;
    protected final FrameLayout buttonContainer;

    public UpdateAppAlertDialog(Activity activity, org.telegram.tlgen.TLGen_help_AppUpdate_appUpdate update, int account) {
        super(activity, false);
        this.parentActivity = activity;
        this.appUpdate = update;
        this.currentAccount = account;

        FrameLayout root = new FrameLayout(activity);
        linearLayout = new LinearLayout(activity);
        linearLayout.setOrientation(LinearLayout.VERTICAL);
        linearLayout.setGravity(Gravity.CENTER_HORIZONTAL);
        root.addView(linearLayout, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP, 0, 0, 0, 72 + getExtraBottomContentHeight()));

        textView = new TextView(activity);
        textView.setText(getTitleText());
        textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        textView.setTypeface(AndroidUtilities.bold());
        textView.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        textView.setGravity(Gravity.CENTER_HORIZONTAL);
        linearLayout.addView(textView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 24, 16, 24, 0));

        messageTextView = new TextView(activity);
        messageTextView.setText(update != null && update.version != null ? update.version : "");
        messageTextView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        messageTextView.setTextColor(getThemedColor(Theme.key_dialogTextGray3));
        messageTextView.setGravity(Gravity.CENTER_HORIZONTAL);
        linearLayout.addView(messageTextView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 24, 4, 24, 0));

        changelogTextView = new TextView(activity);
        changelogTextView.setText(update != null && !TextUtils.isEmpty(update.text) ? update.text : "");
        changelogTextView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        changelogTextView.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        linearLayout.addView(changelogTextView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 24, 12, 24, 12));

        buttonContainer = new FrameLayout(activity);
        TextView doneBtn = new TextView(activity);
        doneBtn.setText(getDoneButtonText());
        doneBtn.setGravity(Gravity.CENTER);
        doneBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        doneBtn.setTypeface(AndroidUtilities.bold());
        doneBtn.setTextColor(getThemedColor(Theme.key_featuredStickers_buttonText));
        doneBtn.setBackground(Theme.createSimpleSelectorRoundRectDrawable(AndroidUtilities.dp(8), getThemedColor(Theme.key_featuredStickers_addButton), getThemedColor(Theme.key_featuredStickers_addButtonPressed)));
        doneBtn.setOnClickListener(v -> onDone());
        buttonContainer.addView(doneBtn, createButtonLayoutParams(12));
        root.addView(buttonContainer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM));
        addContentAfterDoneButton(root);

        setCustomView(root);
    }

    protected FrameLayout.LayoutParams createButtonLayoutParams(int bottomMargin) {
        return LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 48, Gravity.BOTTOM, 16, 8, 16, bottomMargin);
    }

    protected boolean canDismiss() {
        return true;
    }

    protected boolean hasSecondaryButton() {
        return true;
    }

    protected int getExtraBottomContentHeight() {
        return 0;
    }

    protected String getTitleText() {
        return "Update";
    }

    protected String getDoneButtonText() {
        return "Update";
    }

    protected void addContentAfterDoneButton(FrameLayout container) {
    }

    protected void addRemindLaterButton(FrameLayout container, Runnable onClick, boolean divider) {
        android.widget.TextView later = new android.widget.TextView(parentActivity);
        later.setText("Later");
        later.setGravity(Gravity.CENTER);
        later.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        later.setTextColor(getThemedColor(Theme.key_dialogTextBlue2));
        later.setOnClickListener(v -> {
            if (onClick != null) onClick.run();
        });
        container.addView(later, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 40, Gravity.BOTTOM, 16, 0, 16, 4));
    }

    protected void onDone() {
        dismiss();
    }

    protected boolean isActivityGone() {
        return parentActivity == null || parentActivity.isFinishing() || parentActivity.isDestroyed();
    }
}
