package org.pixelgram.security;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.text.method.HideReturnsTransformationMethod;
import android.text.method.PasswordTransformationMethod;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.FragmentActivity;

import org.pixelgram.PixelGramConfig;
import org.pixelgram.pixel.PixelHaptics;
import org.pixelgram.ui.M3SchemeGenerator;
import org.pixelgram.ui.PixelGramI18n;
import org.pixelgram.ui.PixelGramUiHelper;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RLottieImageView;
import org.telegram.ui.Components.ScaleStateListAnimator;
import org.telegram.ui.LaunchActivity;

import java.util.concurrent.Executor;

/**
 * Full-screen zero-lag Telegram-style passcode window for per-chat lock.
 * Uses a static hardware-accelerated gradient (no per-tap full-screen shader redraws),
 * instant 0ms digit verification, clean 0-9 keypad without letters, password mode, and BiometricPrompt.
 */
public final class ChatLockPasscodeDialog extends Dialog {

    public static final int TYPE_PIN4 = 0;
    public static final int TYPE_PIN6 = 1;
    public static final int TYPE_PASSWORD = 2;

    public interface PinCallback {
        boolean verify(String secret);
        void onSuccess(String secret, boolean viaBiometric);
        void onCancel();
    }

    private static final int MAX_LEGACY_PIN_LENGTH = 12;

    private final Activity activity;
    private final boolean createMode;
    private final int lockType;
    private final int expectedLength;
    private final String initialTitle;
    private final String initialSubtitle;
    private final PinCallback callback;

    private FrameLayout rootView;
    private RLottieImageView lockIcon;
    private TextView titleView;
    private TextView subtitleView;

    private PinDotsView dotsView;
    private KeypadButton leftSlotButton;
    private boolean leftSlotIsBiometric = false;

    private EditText passwordField;
    private boolean passwordVisible = false;

    private final StringBuilder entered = new StringBuilder();
    private String pendingFirstSecret = null;
    private boolean finished = false;
    private boolean inputLocked = false;
    private boolean biometricPromptOpen = false;
    private boolean canUseBiometric = false;

    private ChatLockPasscodeDialog(@NonNull Activity activity, boolean createMode, int lockType,
                                   int expectedLength, String title, String subtitle, PinCallback callback) {
        super(activity, R.style.TransparentDialog);
        this.activity = activity;
        this.createMode = createMode;
        this.lockType = lockType;
        this.expectedLength = expectedLength;
        this.initialTitle = title;
        this.initialSubtitle = subtitle;
        this.callback = callback;
        this.canUseBiometric = !createMode && PixelGramConfig.chatLockBiometric
                && isBiometricAvailable(activity, PixelGramConfig.chatLockBiometricClass3Only);
        buildUi();
    }

    public static int biometricAuthenticators(boolean class3Only) {
        return class3Only
                ? BiometricManager.Authenticators.BIOMETRIC_STRONG
                : BiometricManager.Authenticators.BIOMETRIC_WEAK;
    }

    public static boolean isBiometricAvailable(Activity activity, boolean class3Only) {
        if (activity == null || Build.VERSION.SDK_INT < 23) return false;
        try {
            return BiometricManager.from(activity).canAuthenticate(biometricAuthenticators(class3Only))
                    == BiometricManager.BIOMETRIC_SUCCESS;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void showUnlock(Activity activity, String chatTitle, int lockType,
                                  int expectedLength, PinCallback callback) {
        if (activity == null || activity.isFinishing()) return;
        String title = TextUtils.isEmpty(chatTitle)
                ? PixelGramI18n.t(lockType == TYPE_PASSWORD ? "enter_password" : "enter_passcode")
                : chatTitle;
        new ChatLockPasscodeDialog(activity, false, lockType, expectedLength, title, PixelGramI18n.t("locked_chat"), callback).show();
    }

    public static void showCreate(Activity activity, int lockType, PinCallback callback) {
        if (activity == null || activity.isFinishing()) return;
        String title = PixelGramI18n.t(lockType == TYPE_PASSWORD ? "create_password" : "create_passcode");
        String sub = PixelGramI18n.t(lockType == TYPE_PASSWORD ? "sub_password" : (lockType == TYPE_PIN6 ? "sub_pin6" : "sub_pin4"));
        new ChatLockPasscodeDialog(activity, true, lockType, lockType == TYPE_PIN6 ? 6 : 4, title, sub, callback).show();
    }

    private GradientDrawable buildBackground() {
        int c1, c2, c3;
        try {
            M3SchemeGenerator.Roles r = PixelGramUiHelper.getRoles();
            int base = Theme.isCurrentThemeDark()
                    ? r.surfaceContainerLowest
                    : ColorUtils.blendARGB(r.primary, 0xFF121C27, 0.74f);
            c1 = ColorUtils.blendARGB(base, r.primary, 0.34f);
            c2 = ColorUtils.blendARGB(base, r.secondary, 0.24f);
            c3 = ColorUtils.blendARGB(base, 0xFF0A0F15, 0.62f);
        } catch (Throwable ignored) {
            c1 = 0xFF23394D;
            c2 = 0xFF162533;
            c3 = 0xFF0E1721;
        }
        return new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{c1, c2, c3});
    }

    private void buildUi() {
        AndroidUtilities.enableEdgeToEdge(getWindow());

        rootView = new FrameLayout(activity);
        rootView.setBackground(buildBackground());

        ImageView backBtn = new ImageView(activity);
        backBtn.setImageResource(R.drawable.ic_ab_back);
        backBtn.setColorFilter(0xFFFFFFFF);
        backBtn.setScaleType(ImageView.ScaleType.CENTER);
        backBtn.setBackgroundResource(R.drawable.bar_selector_lock);
        backBtn.setContentDescription(PixelGramI18n.t("back"));
        backBtn.setOnClickListener(v -> cancelAndDismiss());
        rootView.addView(backBtn, LayoutHelper.createFrame(52, 52, Gravity.TOP | Gravity.LEFT, 8, 12, 0, 0));

        ViewCompat.setOnApplyWindowInsetsListener(rootView, (v, insets) -> {
            int top = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top;
            int bottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom;
            int ime = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom;
            FrameLayout.LayoutParams blp = (FrameLayout.LayoutParams) backBtn.getLayoutParams();
            blp.topMargin = top + AndroidUtilities.dp(6);
            backBtn.setLayoutParams(blp);
            v.setPadding(0, 0, 0, Math.max(bottom, ime));
            return WindowInsetsCompat.CONSUMED;
        });

        LinearLayout center = new LinearLayout(activity);
        center.setOrientation(LinearLayout.VERTICAL);
        center.setGravity(Gravity.CENTER_HORIZONTAL);
        rootView.addView(center, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER, 24, 0, 24, 0));

        lockIcon = new RLottieImageView(activity);
        lockIcon.setAnimation(R.raw.passcode_lock, 58, 58);
        lockIcon.setAutoRepeat(false);
        center.addView(lockIcon, LayoutHelper.createLinear(58, 58, Gravity.CENTER_HORIZONTAL, 0, 0, 0, 14));

        titleView = new TextView(activity);
        titleView.setText(initialTitle);
        titleView.setTextColor(0xFFFFFFFF);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 19);
        titleView.setTypeface(AndroidUtilities.bold());
        titleView.setGravity(Gravity.CENTER_HORIZONTAL);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        center.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 16, 0, 16, 4));

        subtitleView = new TextView(activity);
        subtitleView.setText(initialSubtitle);
        subtitleView.setTextColor(0xCCFFFFFF);
        subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        subtitleView.setGravity(Gravity.CENTER_HORIZONTAL);
        center.addView(subtitleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 16, 0, 16, 22));

        if (lockType == TYPE_PASSWORD) {
            buildPasswordInput(center);
        } else {
            buildPinKeypad(center);
        }
    }

    private void buildPasswordInput(LinearLayout center) {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(AndroidUtilities.dp(16));
        bg.setColor(0x26FFFFFF);
        bg.setStroke(AndroidUtilities.dp(1), 0x38FFFFFF);
        box.setBackground(bg);
        box.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(4), AndroidUtilities.dp(6), AndroidUtilities.dp(4));

        passwordField = new EditText(activity);
        passwordField.setSingleLine(true);
        passwordField.setBackground(null);
        passwordField.setTextColor(0xFFFFFFFF);
        passwordField.setHintTextColor(0x99FFFFFF);
        passwordField.setHint(PixelGramI18n.t(createMode ? "create_password" : "enter_password"));
        passwordField.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17);
        passwordField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        passwordField.setTransformationMethod(PasswordTransformationMethod.getInstance());
        passwordField.setImeOptions(EditorInfo.IME_ACTION_DONE);
        passwordField.setTypeface(Typeface.DEFAULT);
        passwordField.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submitPassword();
                return true;
            }
            return false;
        });
        box.addView(passwordField, LayoutHelper.createLinear(0, 48, 1f));

        ImageView eyeBtn = new ImageView(activity);
        eyeBtn.setImageResource(R.drawable.msg_secret);
        eyeBtn.setColorFilter(0xCCFFFFFF);
        eyeBtn.setScaleType(ImageView.ScaleType.CENTER);
        eyeBtn.setBackgroundResource(R.drawable.bar_selector_lock);
        eyeBtn.setAlpha(0.65f);
        eyeBtn.setOnClickListener(v -> {
            passwordVisible = !passwordVisible;
            int sel = passwordField.getSelectionEnd();
            passwordField.setTransformationMethod(passwordVisible
                    ? HideReturnsTransformationMethod.getInstance()
                    : PasswordTransformationMethod.getInstance());
            passwordField.setSelection(Math.max(0, Math.min(sel, passwordField.length())));
            eyeBtn.setAlpha(passwordVisible ? 1f : 0.65f);
        });
        box.addView(eyeBtn, LayoutHelper.createLinear(42, 42));

        center.addView(box, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 12, 0, 12, 18));

        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER);

        if (canUseBiometric) {
            KeypadButton bioBtn = new KeypadButton(activity);
            ScaleStateListAnimator.apply(bioBtn, 0.1f, 1.3f);
            bioBtn.setIcon(R.drawable.fingerprint);
            bioBtn.setContentDescription(PixelGramI18n.t("biometric_prompt_title"));
            bioBtn.setOnClickListener(v -> triggerBiometric());
            actions.addView(bioBtn, LayoutHelper.createLinear(56, 56, 0, 0, 16, 0));
        }

        KeypadButton okBtn = new KeypadButton(activity);
        ScaleStateListAnimator.apply(okBtn, 0.1f, 1.3f);
        okBtn.setIcon(R.drawable.passcode_check);
        okBtn.setContentDescription(PixelGramI18n.t("confirm"));
        okBtn.setOnClickListener(v -> submitPassword());
        actions.addView(okBtn, LayoutHelper.createLinear(56, 56));

        center.addView(actions, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL));
    }

    private void buildPinKeypad(LinearLayout center) {
        int baseDots = createMode
                ? (lockType == TYPE_PIN6 ? 6 : 4)
                : (expectedLength > 0 ? Math.min(expectedLength, MAX_LEGACY_PIN_LENGTH) : (lockType == TYPE_PIN6 ? 6 : 4));
        dotsView = new PinDotsView(activity, baseDots);
        center.addView(dotsView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 28, Gravity.CENTER_HORIZONTAL, 0, 0, 0, 30));

        LinearLayout keypad = new LinearLayout(activity);
        keypad.setOrientation(LinearLayout.VERTICAL);
        keypad.setGravity(Gravity.CENTER_HORIZONTAL);

        int[][] grid = {
                {1, 2, 3},
                {4, 5, 6},
                {7, 8, 9},
                {-1, 0, -2}
        };
        int btnSize = 72;
        int hGap = 24;
        int vGap = 16;

        for (int row = 0; row < grid.length; row++) {
            LinearLayout rowLayout = new LinearLayout(activity);
            rowLayout.setOrientation(LinearLayout.HORIZONTAL);
            rowLayout.setGravity(Gravity.CENTER);
            for (int col = 0; col < 3; col++) {
                int code = grid[row][col];
                KeypadButton btn = new KeypadButton(activity);
                ScaleStateListAnimator.apply(btn, 0.12f, 1.4f);
                if (code >= 0) {
                    btn.setDigit(code);
                    btn.setContentDescription(String.valueOf(code));
                    final int digit = code;
                    btn.setOnClickListener(v -> onDigitPressed(v, digit));
                } else if (code == -1) {
                    leftSlotButton = btn;
                    updateLeftSlot();
                    btn.setOnClickListener(v -> {
                        if (leftSlotIsBiometric) triggerBiometric();
                        else onConfirmPressed();
                    });
                } else {
                    btn.setIcon(R.drawable.filled_clear);
                    btn.setContentDescription(PixelGramI18n.t("backspace"));
                    btn.setOnClickListener(this::onBackspacePressed);
                    btn.setOnLongClickListener(v -> {
                        clearInput(false);
                        return true;
                    });
                }
                rowLayout.addView(btn, LayoutHelper.createLinear(btnSize, btnSize, 0, 0, col < 2 ? hGap : 0, 0));
            }
            keypad.addView(rowLayout, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 0, 0, 0, row < 3 ? vGap : 0));
        }

        center.addView(keypad, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL));
    }

    private void updateLeftSlot() {
        if (leftSlotButton == null) return;
        boolean needLegacyCheck = !createMode && (expectedLength <= 0 || (expectedLength != 4 && expectedLength != 6)) && entered.length() >= 4;
        if (needLegacyCheck) {
            leftSlotIsBiometric = false;
            leftSlotButton.setIcon(R.drawable.passcode_check);
            leftSlotButton.setContentDescription(PixelGramI18n.t("confirm"));
            leftSlotButton.setVisibility(View.VISIBLE);
        } else if (canUseBiometric) {
            leftSlotIsBiometric = true;
            leftSlotButton.setIcon(R.drawable.fingerprint);
            leftSlotButton.setContentDescription(PixelGramI18n.t("biometric_prompt_title"));
            leftSlotButton.setVisibility(View.VISIBLE);
        } else {
            leftSlotIsBiometric = false;
            leftSlotButton.setVisibility(View.INVISIBLE);
        }
    }

    private int createTargetLength() {
        return lockType == TYPE_PIN6 ? 6 : 4;
    }

    private void onDigitPressed(View v, int digit) {
        if (finished || inputLocked || lockType == TYPE_PASSWORD) return;
        int maxLen = createMode ? createTargetLength() : MAX_LEGACY_PIN_LENGTH;
        if (entered.length() >= maxLen) return;

        entered.append(digit);
        dotsView.setFilledCount(entered.length());
        updateLeftSlot();
        v.post(() -> PixelHaptics.tick(v));

        // Zero artificial delay: verify/advance instantaneously
        String cur = entered.toString();
        if (createMode) {
            if (cur.length() == createTargetLength()) {
                handleCreateStep(cur);
            }
        } else {
            if (expectedLength > 0 && cur.length() == expectedLength) {
                verifySecret(cur);
            } else if (expectedLength <= 0 && cur.length() >= 4 && callback != null && callback.verify(cur)) {
                completeSuccess(cur, false);
            }
        }
    }

    private void onBackspacePressed(View v) {
        if (finished || inputLocked || entered.length() == 0) return;
        entered.deleteCharAt(entered.length() - 1);
        dotsView.setFilledCount(entered.length());
        updateLeftSlot();
        v.post(() -> PixelHaptics.tick(v));
    }

    private void onConfirmPressed() {
        if (finished || inputLocked || createMode || entered.length() < 4) return;
        verifySecret(entered.toString());
    }

    private void submitPassword() {
        if (finished || inputLocked || passwordField == null) return;
        String value = passwordField.getText().toString();
        if (createMode) {
            if (value.length() < 4) {
                showErrorAndClear(PixelGramI18n.t("password_too_short"));
                return;
            }
            handleCreateStep(value);
        } else if (!value.isEmpty()) {
            verifySecret(value);
        }
    }

    private void handleCreateStep(String secret) {
        if (finished) return;
        if (pendingFirstSecret == null) {
            pendingFirstSecret = secret;
            entered.setLength(0);
            if (dotsView != null) dotsView.setFilledCount(0);
            if (passwordField != null) passwordField.setText("");
            titleView.setText(PixelGramI18n.t(lockType == TYPE_PASSWORD ? "repeat_password" : "repeat_passcode"));
            subtitleView.setText(PixelGramI18n.t("repeat_same"));
            subtitleView.setTextColor(0xCCFFFFFF);
            updateLeftSlot();
        } else if (pendingFirstSecret.equals(secret)) {
            completeSuccess(secret, false);
        } else {
            pendingFirstSecret = null;
            showErrorAndClear(PixelGramI18n.t("passcodes_mismatch"));
            titleView.setText(PixelGramI18n.t(lockType == TYPE_PASSWORD ? "create_password" : "create_passcode"));
        }
    }

    private void verifySecret(String secret) {
        if (finished) return;
        if (callback != null && callback.verify(secret)) {
            completeSuccess(secret, false);
        } else {
            showErrorAndClear(PixelGramI18n.t("wrong_passcode"));
        }
    }

    private void triggerBiometric() {
        if (finished || !canUseBiometric || biometricPromptOpen) return;
        FragmentActivity host = LaunchActivity.instance != null
                ? LaunchActivity.instance
                : (activity instanceof FragmentActivity ? (FragmentActivity) activity : null);
        if (host == null || host.isFinishing()) return;
        try {
            biometricPromptOpen = true;
            Executor executor = ContextCompat.getMainExecutor(host);
            BiometricPrompt prompt = new BiometricPrompt(host, executor, new BiometricPrompt.AuthenticationCallback() {
                @Override
                public void onAuthenticationError(int errorCode, @NonNull CharSequence errString) {
                    biometricPromptOpen = false;
                }

                @Override
                public void onAuthenticationSucceeded(@NonNull BiometricPrompt.AuthenticationResult result) {
                    biometricPromptOpen = false;
                    completeSuccess("", true);
                }

                @Override
                public void onAuthenticationFailed() {
                    PixelHaptics.warning();
                }
            });
            BiometricPrompt.PromptInfo info = new BiometricPrompt.PromptInfo.Builder()
                    .setTitle(PixelGramI18n.t("biometric_prompt_title"))
                    .setSubtitle(PixelGramI18n.t("biometric_prompt_sub"))
                    .setNegativeButtonText(PixelGramI18n.t("use_passcode"))
                    .setAllowedAuthenticators(biometricAuthenticators(PixelGramConfig.chatLockBiometricClass3Only))
                    .build();
            prompt.authenticate(info);
        } catch (Throwable ignored) {
            biometricPromptOpen = false;
        }
    }

    private void completeSuccess(String secret, boolean viaBiometric) {
        if (finished) return;
        finished = true;
        if (passwordField != null) AndroidUtilities.hideKeyboard(passwordField);
        rootView.post(PixelHaptics::success);
        super.dismiss();
        if (callback != null) callback.onSuccess(secret, viaBiometric);
    }

    private void showErrorAndClear(String message) {
        inputLocked = true;
        rootView.post(PixelHaptics::warning);
        subtitleView.setText(message);
        subtitleView.setTextColor(0xFFFFB4AB);
        View shakeTarget = lockType == TYPE_PASSWORD ? passwordField : dotsView;
        if (shakeTarget != null) AndroidUtilities.shakeView(shakeTarget);
        AndroidUtilities.runOnUIThread(() -> {
            clearInput(true);
            inputLocked = false;
        }, 160);
    }

    private void clearInput(boolean keepSubtitle) {
        entered.setLength(0);
        if (dotsView != null) dotsView.setFilledCount(0);
        if (passwordField != null) passwordField.setText("");
        updateLeftSlot();
        if (!keepSubtitle) {
            subtitleView.setText(initialSubtitle);
            subtitleView.setTextColor(0xCCFFFFFF);
        }
    }

    private void cancelAndDismiss() {
        if (finished) return;
        finished = true;
        if (passwordField != null) AndroidUtilities.hideKeyboard(passwordField);
        super.dismiss();
        if (callback != null) callback.onCancel();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Window window = getWindow();
        if (window != null) {
            window.setWindowAnimations(R.style.DialogNoAnimation);
            setContentView(rootView, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            WindowManager.LayoutParams params = window.getAttributes();
            params.width = ViewGroup.LayoutParams.MATCH_PARENT;
            params.height = ViewGroup.LayoutParams.MATCH_PARENT;
            params.gravity = Gravity.FILL;
            params.dimAmount = 0f;
            params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
            params.flags &= ~WindowManager.LayoutParams.FLAG_DIM_BEHIND;
            params.flags |= WindowManager.LayoutParams.FLAG_SECURE
                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                    | WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS;
            window.setAttributes(params);
            AndroidUtilities.setLightNavigationBar(this, false);
        }
        if (lockIcon != null) {
            try {
                lockIcon.setProgress(0f);
            } catch (Throwable ignored) {
            }
        }
        if (lockType == TYPE_PASSWORD && passwordField != null && !canUseBiometric) {
            AndroidUtilities.runOnUIThread(() -> {
                if (!finished && passwordField != null) {
                    passwordField.requestFocus();
                    AndroidUtilities.showKeyboard(passwordField);
                }
            }, 80);
        }
        if (canUseBiometric) {
            AndroidUtilities.runOnUIThread(this::triggerBiometric, 100);
        }
    }

    @Override
    public void onBackPressed() {
        cancelAndDismiss();
    }

    @Override
    public boolean dispatchKeyEvent(@NonNull KeyEvent event) {
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP && event.getRepeatCount() == 0) {
            cancelAndDismiss();
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    private static final class PinDotsView extends View {
        private final int minDots;
        private int filled = 0;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        PinDotsView(Activity ctx, int minDots) {
            super(ctx);
            this.minDots = Math.max(4, minDots);
            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(0xFFFFFFFF);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(AndroidUtilities.dpf2(1.5f));
            strokePaint.setColor(0x99FFFFFF);
        }

        void setFilledCount(int count) {
            this.filled = Math.max(0, count);
            invalidate();
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            int count = Math.max(minDots, filled);
            float radius = AndroidUtilities.dpf2(count > 8 ? 5.5f : (count > 5 ? 6.5f : 7f));
            float gap = AndroidUtilities.dpf2(count > 8 ? 14f : (count > 5 ? 19f : 22f));
            float startX = getWidth() / 2f - ((count - 1) * gap) / 2f;
            float cy = getHeight() / 2f;
            for (int i = 0; i < count; i++) {
                canvas.drawCircle(startX + i * gap, cy, radius, i < filled ? fillPaint : strokePaint);
            }
        }
    }

    private static final class KeypadButton extends FrameLayout {
        private final TextView digitTv;
        private final ImageView iconView;

        KeypadButton(Activity ctx) {
            super(ctx);
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setColor(0x24FFFFFF);
            bg.setStroke(AndroidUtilities.dp(1), 0x26FFFFFF);
            setBackground(bg);
            setForeground(Theme.createSimpleSelectorRoundRectDrawable(AndroidUtilities.dp(36), 0, 0x33FFFFFF));

            digitTv = new TextView(ctx);
            digitTv.setTextColor(0xFFFFFFFF);
            digitTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 28);
            digitTv.setGravity(Gravity.CENTER);
            digitTv.setIncludeFontPadding(false);
            addView(digitTv, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER));

            iconView = new ImageView(ctx);
            iconView.setColorFilter(0xFFFFFFFF);
            iconView.setScaleType(ImageView.ScaleType.CENTER);
            iconView.setVisibility(GONE);
            addView(iconView, LayoutHelper.createFrame(28, 28, Gravity.CENTER));
        }

        void setDigit(int num) {
            iconView.setVisibility(GONE);
            digitTv.setVisibility(VISIBLE);
            digitTv.setText(String.valueOf(num));
        }

        void setIcon(int resId) {
            digitTv.setVisibility(GONE);
            iconView.setVisibility(VISIBLE);
            iconView.setImageResource(resId);
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName("android.widget.Button");
        }
    }
}
