package org.pixelgram.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.pixelgram.PixelGramConfig;
import org.pixelgram.pixel.PixelHaptics;
import org.pixelgram.pixel.PixelMotion;
import org.pixelgram.pixel.PixelSoundEngine;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

/**
 * Per-element custom color studio: allows picking individual colors for every UI button/component group
 * (ActionBar, Primary Buttons/Switches, Cards, Chat Bubbles, Voice/Composer Bar, Badges).
 */
public class PixelGramColorEditorActivity extends BaseFragment {

    private static final int[] QUICK_COLORS = {
            0xFF6750A4, // Pixel Indigo
            0xFF1A73E8, // Google Blue
            0xFF00897B, // Teal Mint
            0xFFE91E63, // Berry Rose
            0xFFE65100, // Tangerine
            0xFF2E7D32, // Forest Green
            0xFF37474F, // Slate Graphite
            0xFF121216, // Obsidian Dark
            0xFFFFFFFF  // Pure White
    };

    private static final String[] QUICK_NAMES_RU = {
            "Фиолетовый (Pixel)", "Синий (Google Blue)", "Бирюзовый", "Малиновый (Berry)",
            "Оранжевый", "Зелёный", "Графитовый", "Тёмный Обсидиан", "Белый",
            "Ввести #HEX...", "Сбросить (Авто M3)"
    };

    private static final String[] QUICK_NAMES_EN = {
            "Pixel Indigo", "Google Blue", "Teal Mint", "Berry Rose",
            "Tangerine", "Forest Green", "Slate Graphite", "Obsidian Dark", "Pure White",
            "Enter #HEX...", "Reset (Auto M3)"
    };

    private RecyclerListView listView;
    private Adapter adapter;
    private ElementsPreviewView previewView;

    private static final int SLOT_COUNT = 10;

    @Override
    public View createView(Context context) {
        boolean ru = PixelGramUiHelper.isRu();
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(org.pixelgram.ui.PixelGramI18n.tr("Цвета по элементам", "Per-Element Colors"));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });

        fragmentView = new FrameLayout(context);
        PixelGramUiHelper.applyActionBarAndCanvas(actionBar, fragmentView);

        listView = new RecyclerListView(context);
        PixelGramUiHelper.configureListView(listView);
        listView.setLayoutManager(new LinearLayoutManager(context));
        adapter = new Adapter(context);
        listView.setAdapter(adapter);
        ((FrameLayout) fragmentView).addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        listView.setOnItemClickListener((v, pos) -> onRowClick(v, pos));
        listView.setOnItemLongClickListener((v, pos) -> {
            showColorSlotInfo(pos);
            return true;
        });
        return fragmentView;
    }

    private void showColorSlotInfo(int position) {
        Activity act = getParentActivity();
        if (act == null || act.isFinishing() || position < 0) return;
        boolean ru = PixelGramUiHelper.isRu();
        int slot = position - 1;
        String[] titlesRu = {
                "Основной цвет (Primary)", "Фон верхней панели", "Текст и иконки панели",
                "Фон карточек", "Исходящее сообщение", "Текст исходящего",
                "Входящее сообщение", "Фон панели ввода", "Кнопка отправки / микрофона",
                "Значки непрочитанного"
        };
        String[] descRu = {
                "Задаёт главный акцент для кнопок, активных тумблеров и ссылок (переопределяет базовый цвет M3).",
                "Меняет заливку верхней шапки (ActionBar) в чатах и настройках.",
                "Меняет цвет заголовка и иконок действий на верхней панели.",
                "Задаёт цвет фона скруглённых карточек и блоков в настройках.",
                "Переопределяет цвет пузыря ваших отправленных сообщений.",
                "Меняет цвет текста внутри ваших отправленных сообщений.",
                "Переопределяет цвет пузыря сообщений от собеседника.",
                "Меняет фон нижней строки ввода текста в чате.",
                "Задаёт цвет кнопок отправки, микрофона и кружка справа от поля ввода.",
                "Меняет цвет кружков-счётчиков непрочитанных сообщений."
        };
        String[] titlesEn = {
                "Primary Accent", "ActionBar Background", "ActionBar Text & Icons",
                "Cards Background", "Outgoing Bubble", "Outgoing Text",
                "Incoming Bubble", "Composer Background", "Send / Mic Button",
                "Unread Badges"
        };
        String[] descEn = {
                "Overrides the main accent used for buttons, active switches, and links.",
                "Changes the top ActionBar fill color across chats and settings.",
                "Changes the title and icon tint in the top ActionBar.",
                "Sets the background fill of rounded cards in settings.",
                "Overrides the bubble fill color of your outgoing messages.",
                "Changes the text color inside outgoing message bubbles.",
                "Overrides the bubble fill color of incoming messages.",
                "Changes the bottom chat message input bar background.",
                "Sets the color of send, microphone, and video-note buttons.",
                "Changes unread message counter badge colors."
        };
        String title;
        String desc;
        if (slot >= 0 && slot < titlesRu.length) {
            title = ru ? titlesRu[slot] : titlesEn[slot];
            desc = ru ? descRu[slot] : descEn[slot];
        } else if (position == SLOT_COUNT + 1) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Сбросить цвета элементов", "Reset element colors");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Сбрасывает все ручные переопределения цветов элементов обратно к автоматической палитре Material You.", "Clears all per-element color overrides and restores automatic Material You colors.");
        } else {
            return;
        }
        PixelHaptics.tick(listView);
        new AlertDialog.Builder(act)
                .setTitle(title)
                .setMessage(desc)
                .setPositiveButton("OK", null)
                .show();
    }

    private void onRowClick(View view, int position) {
        boolean ru = PixelGramUiHelper.isRu();
        int slot = position - 1;
        if (slot >= 0 && slot < SLOT_COUNT) {
            showColorPickerForSlot(slot);
        } else if (position == SLOT_COUNT + 1) {
            PixelHaptics.warning();
            PixelGramConfig.customColorPrimary = 0;
            PixelGramConfig.customColorActionBarBg = 0;
            PixelGramConfig.customColorActionBarFg = 0;
            PixelGramConfig.customColorCardBg = 0;
            PixelGramConfig.customColorOutBubble = 0;
            PixelGramConfig.customColorOutBubbleText = 0;
            PixelGramConfig.customColorInBubble = 0;
            PixelGramConfig.customColorComposerBg = 0;
            PixelGramConfig.customColorComposerBtn = 0;
            PixelGramConfig.customColorBadge = 0;
            PixelGramConfig.save();
            applyThemeRefresh();
        }
    }

    private void applyThemeRefresh() {
        Theme.refreshThemeColors();
        PixelGramUiHelper.applyActionBarAndCanvas(actionBar, fragmentView);
        if (previewView != null) {
            previewView.invalidate();
            PixelMotion.popView(previewView);
        }
        if (adapter != null) {
            adapter.notifyDataSetChanged();
        }
    }

    private int getSlotColor(int slot) {
        switch (slot) {
            case 0: return PixelGramConfig.customColorPrimary;
            case 1: return PixelGramConfig.customColorActionBarBg;
            case 2: return PixelGramConfig.customColorActionBarFg;
            case 3: return PixelGramConfig.customColorCardBg;
            case 4: return PixelGramConfig.customColorOutBubble;
            case 5: return PixelGramConfig.customColorOutBubbleText;
            case 6: return PixelGramConfig.customColorInBubble;
            case 7: return PixelGramConfig.customColorComposerBg;
            case 8: return PixelGramConfig.customColorComposerBtn;
            case 9: return PixelGramConfig.customColorBadge;
            default: return 0;
        }
    }

    private void setSlotColor(int slot, int color) {
        switch (slot) {
            case 0:
                if (color != 0) PixelGramConfig.m3UseSystemAccent = false;
                PixelGramConfig.customColorPrimary = color;
                break;
            case 1: PixelGramConfig.customColorActionBarBg = color; break;
            case 2: PixelGramConfig.customColorActionBarFg = color; break;
            case 3: PixelGramConfig.customColorCardBg = color; break;
            case 4: PixelGramConfig.customColorOutBubble = color; break;
            case 5: PixelGramConfig.customColorOutBubbleText = color; break;
            case 6: PixelGramConfig.customColorInBubble = color; break;
            case 7: PixelGramConfig.customColorComposerBg = color; break;
            case 8: PixelGramConfig.customColorComposerBtn = color; break;
            case 9: PixelGramConfig.customColorBadge = color; break;
        }
        if (color != 0) {
            PixelGramConfig.m3Enabled = true;
        }
        PixelGramConfig.save();
        applyThemeRefresh();
    }

    private String getSlotTitle(int slot, boolean ru) {
        switch (slot) {
            case 0: return org.pixelgram.ui.PixelGramI18n.tr("Кнопки, свитчи и акценты", "Buttons, Switches & Accents");
            case 1: return org.pixelgram.ui.PixelGramI18n.tr("Верхняя панель (фон)", "Top ActionBar (Background)");
            case 2: return org.pixelgram.ui.PixelGramI18n.tr("Кнопки и текст верхней панели", "Top ActionBar (Icons & Title)");
            case 3: return org.pixelgram.ui.PixelGramI18n.tr("Карточки и блоки настроек", "Settings Cards & Containers");
            case 4: return org.pixelgram.ui.PixelGramI18n.tr("Пузыри исходящих сообщений", "Outgoing Chat Bubbles");
            case 5: return org.pixelgram.ui.PixelGramI18n.tr("Текст исходящих сообщений", "Outgoing Message Text");
            case 6: return org.pixelgram.ui.PixelGramI18n.tr("Пузыри входящих сообщений", "Incoming Chat Bubbles");
            case 7: return org.pixelgram.ui.PixelGramI18n.tr("Панель ввода чата (фон)", "Chat Input Bar (Background)");
            case 8: return org.pixelgram.ui.PixelGramI18n.tr("Кнопки микрофона ГС и отправки", "Voice Mic, Attach & Send Buttons");
            case 9: return org.pixelgram.ui.PixelGramI18n.tr("Счётчики и бейджи уведомлений", "Unread Counters & Badges");
            default: return "";
        }
    }

    private void showColorPickerForSlot(int slot) {
        Activity act = getParentActivity();
        if (act == null || act.isFinishing()) return;
        boolean ru = PixelGramUiHelper.isRu();
        String[] labels = ru ? QUICK_NAMES_RU : QUICK_NAMES_EN;
        PixelGramUiHelper.showChoiceDialog(act, getSlotTitle(slot, ru), labels, -1, idx -> {
            if (idx < QUICK_COLORS.length) {
                PixelHaptics.success();
                PixelSoundEngine.playSuccess();
                setSlotColor(slot, QUICK_COLORS[idx]);
            } else if (idx == QUICK_COLORS.length) {
                showHexInputDialog(slot);
            } else {
                PixelHaptics.tick(null);
                setSlotColor(slot, 0);
            }
        });
    }

    private void showHexInputDialog(int slot) {
        Activity act = getParentActivity();
        if (act == null || act.isFinishing()) return;
        boolean ru = PixelGramUiHelper.isRu();
        int cur = getSlotColor(slot);
        M3SchemeGenerator.Roles r = PixelGramUiHelper.getRoles();
        int[] defaults = {r.accentFill, r.actionBar, r.onActionBar, r.surfaceContainer, r.outBubble,
                r.onOutBubble, r.inBubble, r.composer, r.composerSend, r.badge};
        String init = String.format("#%06X", (cur != 0 ? cur : defaults[slot]) & 0xFFFFFF);
        EditText edit = new EditText(act);
        edit.setText(init);
        edit.setHint("#RRGGBB");
        edit.setSingleLine(true);
        edit.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        LinearLayout box = new LinearLayout(act);
        box.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(8), AndroidUtilities.dp(20), 0);
        box.addView(edit, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        AlertDialog dialog = new AlertDialog.Builder(act)
                .setTitle(getSlotTitle(slot, ru))
                .setView(box)
                .setPositiveButton(LocaleController.getString(R.string.OK), (d, w) -> {
                    String raw = edit.getText().toString().trim();
                    int parsed = Color.parseColor(raw.startsWith("#") ? raw : "#" + raw);
                    PixelHaptics.success();
                    PixelSoundEngine.playSuccess();
                    setSlotColor(slot, parsed);
                })
                .setNeutralButton(org.pixelgram.ui.PixelGramI18n.tr("Авто (M3)", "Auto (M3)"), (d, w) -> setSlotColor(slot, 0))
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .show();
        View apply = dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE);
        edit.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(android.text.Editable s) {
                boolean valid = s.toString().trim().matches("#?[0-9a-fA-F]{6}");
                apply.setEnabled(valid);
                apply.setAlpha(valid ? 1f : 0.38f);
                edit.setError(valid ? null : (org.pixelgram.ui.PixelGramI18n.tr("Нужно 6 символов HEX", "Enter six hex digits")));
            }
        });
    }

    private static final class ElementsPreviewView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        ElementsPreviewView(Context context) {
            super(context);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(AndroidUtilities.dp(178), MeasureSpec.EXACTLY));
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            super.onDraw(canvas);
            M3SchemeGenerator.Roles r = PixelGramUiHelper.getRoles();
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            int margin = AndroidUtilities.dp(12);
            float cardR = AndroidUtilities.dp(22);
            rect.set(margin, AndroidUtilities.dp(8), w - margin, h - AndroidUtilities.dp(4));
            paint.setColor(Theme.isCurrentThemeDark() ? r.surfaceContainerLowest : r.surfaceDim);
            canvas.drawRoundRect(rect, cardR, cardR, paint);

            // Top mini ActionBar
            int abBg = r.actionBar;
            int abFg = r.onActionBar;
            rect.set(margin, AndroidUtilities.dp(8), w - margin, AndroidUtilities.dp(48));
            paint.setColor(abBg);
            canvas.drawRoundRect(rect, cardR, cardR, paint);
            textPaint.setTypeface(Typeface.DEFAULT_BOLD);
            textPaint.setTextSize(AndroidUtilities.dp(14));
            textPaint.setColor(abFg);
            canvas.drawText("←  PixelGram Chat", margin + AndroidUtilities.dp(16), AndroidUtilities.dp(33), textPaint);

            // Badge circle in ActionBar right
            int badge = r.badge;
            paint.setColor(badge);
            canvas.drawCircle(w - margin - AndroidUtilities.dp(24), AndroidUtilities.dp(28), AndroidUtilities.dp(10), paint);

            // In & Out Bubbles
            rect.set(margin + AndroidUtilities.dp(14), AndroidUtilities.dp(58), w * 0.58f, AndroidUtilities.dp(88));
            paint.setColor(r.inBubble);
            canvas.drawRoundRect(rect, AndroidUtilities.dp(14), AndroidUtilities.dp(14), paint);

            rect.set(w * 0.40f, AndroidUtilities.dp(94), w - margin - AndroidUtilities.dp(14), AndroidUtilities.dp(124));
            paint.setColor(r.outBubble);
            canvas.drawRoundRect(rect, AndroidUtilities.dp(14), AndroidUtilities.dp(14), paint);
            textPaint.setTypeface(Typeface.DEFAULT);
            textPaint.setTextSize(AndroidUtilities.dp(12));
            textPaint.setColor(r.onOutBubble);
            canvas.drawText("Свой цвет кнопок и чата", w * 0.43f, AndroidUtilities.dp(113), textPaint);

            // Composer bar at bottom + Voice Mic button
            int compBg = r.composer;
            int compBtn = r.composerSend;
            rect.set(margin + AndroidUtilities.dp(10), h - AndroidUtilities.dp(42), w - margin - AndroidUtilities.dp(50), h - AndroidUtilities.dp(12));
            paint.setColor(compBg);
            canvas.drawRoundRect(rect, AndroidUtilities.dp(15), AndroidUtilities.dp(15), paint);

            paint.setColor(compBtn);
            canvas.drawCircle(w - margin - AndroidUtilities.dp(26), h - AndroidUtilities.dp(27), AndroidUtilities.dp(14), paint);
        }
    }

    private class Adapter extends RecyclerListView.SelectionAdapter {
        private final Context mContext;

        Adapter(Context context) {
            mContext = context;
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            return holder.getAdapterPosition() > 0;
        }

        @Override
        public int getItemCount() {
            return SLOT_COUNT + 2;
        }

        @Override
        public int getItemViewType(int position) {
            return position == 0 ? 0 : 1;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            if (viewType == 0) {
                previewView = new ElementsPreviewView(mContext);
                return new RecyclerListView.Holder(previewView);
            }
            LinearLayout row = new LinearLayout(mContext);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(13), AndroidUtilities.dp(16), AndroidUtilities.dp(13));

            LinearLayout col = new LinearLayout(mContext);
            col.setOrientation(LinearLayout.VERTICAL);

            TextView title = new TextView(mContext);
            title.setId(1);
            title.setTextSize(15);
            col.addView(title);

            TextView sub = new TextView(mContext);
            sub.setId(2);
            sub.setTextSize(12);
            col.addView(sub);

            row.addView(col, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

            View swatch = new View(mContext);
            swatch.setId(3);
            row.addView(swatch, LayoutHelper.createLinear(26, 26, Gravity.CENTER_VERTICAL, 12, 0, 0, 0));

            row.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            PixelMotion.attachPressSpring(row);
            return new RecyclerListView.Holder(row);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            if (position == 0) {
                ((ElementsPreviewView) holder.itemView).invalidate();
                return;
            }
            boolean ru = PixelGramUiHelper.isRu();
            LinearLayout row = (LinearLayout) holder.itemView;
            PixelGramUiHelper.styleCardItem(row, position == 1, position == SLOT_COUNT + 1);
            M3SchemeGenerator.Roles roles = PixelGramUiHelper.getRoles();

            TextView title = row.findViewById(1);
            TextView sub = row.findViewById(2);
            View swatch = row.findViewById(3);

            int slot = position - 1;
            if (slot < SLOT_COUNT) {
                title.setText(getSlotTitle(slot, ru));
                title.setTextColor(roles.onSurface);
                int c = getSlotColor(slot);
                if (c != 0) {
                    sub.setText(String.format("#%06X", c & 0xFFFFFF));
                    sub.setTextColor(roles.primary);
                } else {
                    sub.setText(org.pixelgram.ui.PixelGramI18n.tr("Авто (Material You)", "Auto (Material You)"));
                    sub.setTextColor(roles.onSurfaceVariant);
                }
                GradientDrawable gd = new GradientDrawable();
                gd.setShape(GradientDrawable.OVAL);
                gd.setColor(c != 0 ? (c | 0xFF000000) : roles.primary);
                gd.setStroke(AndroidUtilities.dp(1.5f), roles.outlineVariant);
                swatch.setVisibility(View.VISIBLE);
                swatch.setBackground(gd);
            } else {
                title.setText(org.pixelgram.ui.PixelGramI18n.tr("Сбросить все цвета элементов", "Reset all per-element colors"));
                title.setTextColor(roles.error);
                sub.setText(org.pixelgram.ui.PixelGramI18n.tr("Вернуть раскраску к общей теме M3", "Revert all overrides back to Material You"));
                sub.setTextColor(roles.onSurfaceVariant);
                swatch.setVisibility(View.GONE);
            }
        }
    }
}
