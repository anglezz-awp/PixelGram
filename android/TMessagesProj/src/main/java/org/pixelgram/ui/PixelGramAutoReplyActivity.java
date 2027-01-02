package org.pixelgram.ui;

import android.app.Activity;
import android.app.TimePickerDialog;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.pixelgram.PixelGramAutoReplyManager;
import org.pixelgram.pixel.PixelHaptics;
import org.pixelgram.pixel.PixelMotion;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Cells.HeaderCell;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextDetailSettingsCell;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.UsersSelectActivity;

import java.util.ArrayList;
import java.util.List;

/**
 * PixelGram Auto-Reply settings screen (Material 3 styled).
 */
public class PixelGramAutoReplyActivity extends BaseFragment {

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_CHECK = 1;
    private static final int TYPE_SETTINGS = 2;
    private static final int TYPE_RULE = 3;
    private static final int TYPE_INFO = 4;
    private static final int TYPE_SPACER = 5;

    private RecyclerListView listView;
    private ListAdapter listAdapter;
    private List<PixelGramAutoReplyManager.Rule> rulesCache = new ArrayList<>();

    private int rowCount;
    private int topSpacerRow;
    private int generalHeaderRow;
    private int masterRow;
    private int cooldownRow;
    private int delayRow;
    private int quoteRow;
    private int ignoreBotsRow;
    private int ignoreMutedRow;
    private int generalSpacerRow;

    private int rulesHeaderRow;
    private int addRuleRow;
    private int rulesStartRow;
    private int rulesEndRow;
    private int infoRow;
    private int endSpacerRow;

    @Override
    public boolean onFragmentCreate() {
        super.onFragmentCreate();
        updateRows();
        return true;
    }

    private void updateRows() {
        rulesCache = PixelGramAutoReplyManager.getRulesSnapshot();
        rowCount = 0;
        topSpacerRow = rowCount++;
        generalHeaderRow = rowCount++;
        masterRow = rowCount++;
        cooldownRow = rowCount++;
        delayRow = rowCount++;
        quoteRow = rowCount++;
        ignoreBotsRow = rowCount++;
        ignoreMutedRow = rowCount++;
        generalSpacerRow = rowCount++;

        rulesHeaderRow = rowCount++;
        addRuleRow = rowCount++;
        rulesStartRow = rowCount;
        rowCount += rulesCache.size();
        rulesEndRow = rowCount;
        infoRow = rowCount++;
        endSpacerRow = rowCount++;
    }

    private void refreshList() {
        updateRows();
        if (listAdapter != null) {
            listAdapter.notifyDataSetChanged();
        }
    }

    @Override
    public View createView(Context context) {
        boolean ru = PixelGramUiHelper.isRu();
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(org.pixelgram.ui.PixelGramI18n.tr("Автоответчик", "Auto-Reply"));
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
        listView.setPadding(0, AndroidUtilities.dp(8), 0, AndroidUtilities.dp(16));
        listView.setClipToPadding(false);
        listView.setLayoutManager(new LinearLayoutManager(context, LinearLayoutManager.VERTICAL, false));
        listAdapter = new ListAdapter(context);
        listView.setAdapter(listAdapter);
        ((FrameLayout) fragmentView).addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        listView.setOnItemClickListener((view, position) -> onRowClick(view, position));
        listView.setOnItemLongClickListener((view, position) -> {
            if (position >= rulesStartRow && position < rulesEndRow) {
                int idx = position - rulesStartRow;
                boolean next = !rulesCache.get(idx).enabled;
                PixelGramAutoReplyManager.toggleRule(idx, next);
                PixelHaptics.tick(view);
                refreshList();
                return true;
            }
            return false;
        });
        return fragmentView;
    }

    private void onRowClick(View view, int position) {
        boolean ru = PixelGramUiHelper.isRu();
        if (position == masterRow) {
            boolean next = !PixelGramAutoReplyManager.isEnabled();
            PixelGramAutoReplyManager.setEnabled(next);
            PixelGramUiHelper.animateSwitch(view, next);
        } else if (position == cooldownRow) {
            final int[] mins = new int[]{0, 1, 5, 10, 30, 60, 180, 720, 1440};
            String[] labels = new String[mins.length];
            int sel = 3;
            int cur = PixelGramAutoReplyManager.getCooldownMinutes();
            for (int i = 0; i < mins.length; i++) {
                labels[i] = formatCooldown(mins[i], ru);
                if (mins[i] == cur) sel = i;
            }
            PixelGramUiHelper.showChoiceDialog(getParentActivity(),
                    org.pixelgram.ui.PixelGramI18n.tr("Пауза между ответами (на чат)", "Cooldown per chat"),
                    labels, sel, idx -> {
                        PixelGramAutoReplyManager.setCooldownMinutes(mins[idx]);
                        refreshList();
                    });
        } else if (position == delayRow) {
            final int[] secs = new int[]{0, 1, 2, 3, 5, 10, 15};
            String[] labels = new String[secs.length];
            int sel = 2;
            int cur = PixelGramAutoReplyManager.getDelaySeconds();
            for (int i = 0; i < secs.length; i++) {
                labels[i] = formatDelay(secs[i], ru);
                if (secs[i] == cur) sel = i;
            }
            PixelGramUiHelper.showChoiceDialog(getParentActivity(),
                    org.pixelgram.ui.PixelGramI18n.tr("Задержка перед отправкой", "Reply delay"),
                    labels, sel, idx -> {
                        PixelGramAutoReplyManager.setDelaySeconds(secs[idx]);
                        refreshList();
                    });
        } else if (position == quoteRow) {
            boolean next = !PixelGramAutoReplyManager.isQuoteMessage();
            PixelGramAutoReplyManager.setQuoteMessage(next);
            PixelGramUiHelper.animateSwitch(view, next);
        } else if (position == ignoreBotsRow) {
            boolean next = !PixelGramAutoReplyManager.isIgnoreBots();
            PixelGramAutoReplyManager.setIgnoreBots(next);
            PixelGramUiHelper.animateSwitch(view, next);
        } else if (position == ignoreMutedRow) {
            boolean next = !PixelGramAutoReplyManager.isIgnoreMuted();
            PixelGramAutoReplyManager.setIgnoreMuted(next);
            PixelGramUiHelper.animateSwitch(view, next);
        } else if (position == addRuleRow) {
            PixelGramUiHelper.tapFeedback(view);
            showRuleEditorDialog(-1, null);
        } else if (position >= rulesStartRow && position < rulesEndRow) {
            PixelGramUiHelper.tapFeedback(view);
            int idx = position - rulesStartRow;
            showRuleEditorDialog(idx, rulesCache.get(idx).copy());
        }
    }

    private String formatCooldown(int mins, boolean ru) {
        if (mins <= 0) return org.pixelgram.ui.PixelGramI18n.tr("Без паузы", "No cooldown");
        if (mins < 60) return ru ? (mins + " мин") : (mins + " min");
        return ru ? ((mins / 60) + " ч") : ((mins / 60) + " h");
    }

    private String formatDelay(int sec, boolean ru) {
        if (sec <= 0) return org.pixelgram.ui.PixelGramI18n.tr("Мгновенно", "Instant");
        return ru ? (sec + " сек") : (sec + " sec");
    }

    private TextView makePillButton(Activity act, M3SchemeGenerator.Roles roles, String text, boolean accent) {
        TextView tv = new TextView(act);
        tv.setText(text);
        tv.setTextSize(13.5f);
        tv.setTextColor(accent ? roles.onPrimaryContainer : roles.onSurface);
        tv.setGravity(Gravity.CENTER_VERTICAL);
        tv.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(11), AndroidUtilities.dp(14), AndroidUtilities.dp(11));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(accent ? roles.primaryContainer : roles.surfaceContainerHigh);
        bg.setCornerRadius(AndroidUtilities.dp(12));
        tv.setBackground(bg);
        PixelMotion.attachPressSpring(tv);
        return tv;
    }

    private EditText makeStyledInput(Activity act, M3SchemeGenerator.Roles roles, String hint, String value, boolean multiLine) {
        EditText et = new EditText(act);
        et.setHint(hint);
        et.setText(value != null ? value : "");
        et.setTextSize(14.5f);
        et.setTextColor(roles.onSurface);
        et.setHintTextColor(roles.onSurfaceVariant);
        if (multiLine) {
            et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            et.setMinLines(2);
            et.setMaxLines(4);
            et.setGravity(Gravity.TOP | Gravity.START);
        } else {
            et.setSingleLine(true);
            et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        }
        et.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(10), AndroidUtilities.dp(12), AndroidUtilities.dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(roles.surfaceContainerLow);
        bg.setCornerRadius(AndroidUtilities.dp(12));
        bg.setStroke(AndroidUtilities.dp(1), roles.outlineVariant);
        et.setBackground(bg);
        return et;
    }

    private void showRuleEditorDialog(final int editIndex, PixelGramAutoReplyManager.Rule initial) {
        Activity act = getParentActivity();
        if (act == null || act.isFinishing()) return;
        final boolean ru = PixelGramUiHelper.isRu();
        final boolean isNew = (editIndex < 0 || initial == null);
        final PixelGramAutoReplyManager.Rule draft = isNew ? new PixelGramAutoReplyManager.Rule() : initial.copy();
        final M3SchemeGenerator.Roles roles = PixelGramUiHelper.getRoles();

        ScrollView scroll = new ScrollView(act);
        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = AndroidUtilities.dp(18);
        root.setPadding(pad, AndroidUtilities.dp(8), pad, AndroidUtilities.dp(8));
        scroll.addView(root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.bottomMargin = AndroidUtilities.dp(10);

        final CheckBox enabledCb = new CheckBox(act);
        enabledCb.setText(org.pixelgram.ui.PixelGramI18n.tr("Правило активно", "Rule enabled"));
        enabledCb.setTextColor(roles.onSurface);
        enabledCb.setChecked(draft.enabled);
        enabledCb.setOnCheckedChangeListener((b, v) -> draft.enabled = v);
        root.addView(enabledCb, rowLp);

        final EditText nameEt = makeStyledInput(act, roles,
                org.pixelgram.ui.PixelGramI18n.tr("Название правила (необязательно)", "Rule name (optional)"),
                draft.name, false);
        root.addView(nameEt, rowLp);

        final EditText replyEt = makeStyledInput(act, roles,
                org.pixelgram.ui.PixelGramI18n.tr("Текст ответа (можно {name}, {time})", "Reply text (supports {name}, {time})"),
                draft.replyText, true);
        root.addView(replyEt, rowLp);

        // --- Schedule ---
        final CheckBox schedCb = new CheckBox(act);
        schedCb.setText(org.pixelgram.ui.PixelGramI18n.tr("По времени (расписание)", "By time schedule"));
        schedCb.setTextColor(roles.onSurface);
        schedCb.setChecked(draft.scheduleEnabled);
        root.addView(schedCb, rowLp);

        final LinearLayout schedBox = new LinearLayout(act);
        schedBox.setOrientation(LinearLayout.VERTICAL);
        schedBox.setVisibility(draft.scheduleEnabled ? View.VISIBLE : View.GONE);

        LinearLayout timeRow = new LinearLayout(act);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams halfLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        halfLp.rightMargin = AndroidUtilities.dp(6);
        LinearLayout.LayoutParams halfLp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        halfLp2.leftMargin = AndroidUtilities.dp(6);

        final TextView startBtn = makePillButton(act, roles,
                (org.pixelgram.ui.PixelGramI18n.tr("С: ", "From: ")) + PixelGramAutoReplyManager.formatTime(draft.startMinute), false);
        final TextView endBtn = makePillButton(act, roles,
                (org.pixelgram.ui.PixelGramI18n.tr("До: ", "To: ")) + PixelGramAutoReplyManager.formatTime(draft.endMinute), false);
        startBtn.setOnClickListener(v -> new TimePickerDialog(act, (tp, h, m) -> {
            draft.startMinute = h * 60 + m;
            startBtn.setText((org.pixelgram.ui.PixelGramI18n.tr("С: ", "From: ")) + PixelGramAutoReplyManager.formatTime(draft.startMinute));
        }, draft.startMinute / 60, draft.startMinute % 60, true).show());
        endBtn.setOnClickListener(v -> new TimePickerDialog(act, (tp, h, m) -> {
            draft.endMinute = h * 60 + m;
            endBtn.setText((org.pixelgram.ui.PixelGramI18n.tr("До: ", "To: ")) + PixelGramAutoReplyManager.formatTime(draft.endMinute));
        }, draft.endMinute / 60, draft.endMinute % 60, true).show());
        timeRow.addView(startBtn, halfLp);
        timeRow.addView(endBtn, halfLp2);
        schedBox.addView(timeRow, rowLp);

        final TextView daysBtn = makePillButton(act, roles,
                (org.pixelgram.ui.PixelGramI18n.tr("Дни: ", "Days: ")) + PixelGramAutoReplyManager.formatDays(draft.daysMask, ru), false);
        daysBtn.setOnClickListener(v -> showDaysPickerDialog(act, draft, ru, () ->
                daysBtn.setText((org.pixelgram.ui.PixelGramI18n.tr("Дни: ", "Days: ")) + PixelGramAutoReplyManager.formatDays(draft.daysMask, ru))));
        schedBox.addView(daysBtn, rowLp);
        root.addView(schedBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        schedCb.setOnCheckedChangeListener((b, v) -> {
            draft.scheduleEnabled = v;
            schedBox.setVisibility(v ? View.VISIBLE : View.GONE);
        });

        // --- User filter ---
        final String[] userModeLabels = ru
                ? new String[]{"Все личные чаты", "Только указанные", "Кроме указанных"}
                : new String[]{"All private chats", "Only listed users", "Except listed users"};
        final TextView userModeBtn = makePillButton(act, roles,
                (org.pixelgram.ui.PixelGramI18n.tr("Пользователи: ", "Users: ")) + userModeLabels[draft.userMode], false);
        root.addView(userModeBtn, rowLp);

        final LinearLayout usersBox = new LinearLayout(act);
        usersBox.setOrientation(LinearLayout.VERTICAL);
        usersBox.setVisibility(draft.userMode != PixelGramAutoReplyManager.USER_MODE_ALL ? View.VISIBLE : View.GONE);

        final EditText usersEt = makeStyledInput(act, roles,
                org.pixelgram.ui.PixelGramI18n.tr("@username или ID через запятую", "@username or ID, comma-separated"),
                draft.users, true);
        usersBox.addView(usersEt, rowLp);

        final TextView pickUsersBtn = makePillButton(act, roles,
                org.pixelgram.ui.PixelGramI18n.tr("+ Выбрать пользователей из чатов", "+ Pick users from chats"), true);
        usersBox.addView(pickUsersBtn, rowLp);
        root.addView(usersBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        userModeBtn.setOnClickListener(v -> PixelGramUiHelper.showChoiceDialog(act,
                org.pixelgram.ui.PixelGramI18n.tr("Кому отвечать", "Target users"), userModeLabels, draft.userMode, idx -> {
                    draft.userMode = idx;
                    userModeBtn.setText((org.pixelgram.ui.PixelGramI18n.tr("Пользователи: ", "Users: ")) + userModeLabels[idx]);
                    usersBox.setVisibility(idx != PixelGramAutoReplyManager.USER_MODE_ALL ? View.VISIBLE : View.GONE);
                }));

        // --- Content filter ---
        final String[] matchModeLabels = ru
                ? new String[]{"Любое сообщение", "Содержит слова", "Точное совпадение"}
                : new String[]{"Any message", "Contains keywords", "Exact match"};
        final TextView matchModeBtn = makePillButton(act, roles,
                (org.pixelgram.ui.PixelGramI18n.tr("Содержание: ", "Content: ")) + matchModeLabels[draft.matchMode], false);
        root.addView(matchModeBtn, rowLp);

        final EditText keywordsEt = makeStyledInput(act, roles,
                org.pixelgram.ui.PixelGramI18n.tr("Ключевые слова через запятую (напр. привет, прайс)", "Keywords, comma-separated (e.g. hi, price)"),
                draft.keywords, true);
        keywordsEt.setVisibility(draft.matchMode != PixelGramAutoReplyManager.MATCH_MODE_ANY ? View.VISIBLE : View.GONE);
        root.addView(keywordsEt, rowLp);

        matchModeBtn.setOnClickListener(v -> PixelGramUiHelper.showChoiceDialog(act,
                org.pixelgram.ui.PixelGramI18n.tr("Фильтр по содержанию", "Content filter"), matchModeLabels, draft.matchMode, idx -> {
                    draft.matchMode = idx;
                    matchModeBtn.setText((org.pixelgram.ui.PixelGramI18n.tr("Содержание: ", "Content: ")) + matchModeLabels[idx]);
                    keywordsEt.setVisibility(idx != PixelGramAutoReplyManager.MATCH_MODE_ANY ? View.VISIBLE : View.GONE);
                }));

        AlertDialog.Builder builder = new AlertDialog.Builder(act);
        builder.setTitle(isNew
                ? (org.pixelgram.ui.PixelGramI18n.tr("Новое правило", "New Rule"))
                : (org.pixelgram.ui.PixelGramI18n.tr("Редактировать правило", "Edit Rule")));
        builder.setView(scroll);
        builder.setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Сохранить", "Save"), null);
        builder.setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Отмена", "Cancel"), null);
        if (!isNew) {
            builder.setNeutralButton(org.pixelgram.ui.PixelGramI18n.tr("Удалить", "Delete"), (d, w) -> {
                PixelGramAutoReplyManager.deleteRule(editIndex);
                refreshList();
            });
        }
        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(di -> {
            View pos = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            if (pos != null) {
                pos.setOnClickListener(v -> {
                    String replyText = replyEt.getText() != null ? replyEt.getText().toString().trim() : "";
                    if (replyText.isEmpty()) {
                        Toast.makeText(act, org.pixelgram.ui.PixelGramI18n.tr("Введите текст автоответа", "Enter auto-reply text"), Toast.LENGTH_SHORT).show();
                        return;
                    }
                    draft.name = nameEt.getText() != null ? nameEt.getText().toString().trim() : "";
                    draft.replyText = replyText;
                    draft.users = usersEt.getText() != null ? usersEt.getText().toString().trim() : "";
                    draft.keywords = keywordsEt.getText() != null ? keywordsEt.getText().toString().trim() : "";
                    PixelGramAutoReplyManager.addOrUpdateRule(draft, isNew ? -1 : editIndex);
                    refreshList();
                    dialog.dismiss();
                });
            }
        });

        pickUsersBtn.setOnClickListener(v -> {
            // Preserve current unsaved edits before opening picker
            draft.name = nameEt.getText() != null ? nameEt.getText().toString().trim() : "";
            draft.replyText = replyEt.getText() != null ? replyEt.getText().toString() : "";
            draft.users = usersEt.getText() != null ? usersEt.getText().toString().trim() : "";
            draft.keywords = keywordsEt.getText() != null ? keywordsEt.getText().toString().trim() : "";
            dialog.dismiss();

            ArrayList<Long> preselected = new ArrayList<>();
            for (String tok : PixelGramAutoReplyManager.splitTokens(draft.users)) {
                try {
                    long id = Long.parseLong(tok.trim());
                    if (id > 0) preselected.add(id);
                } catch (Throwable ignored) {}
            }
            UsersSelectActivity select = new UsersSelectActivity(false, preselected, 0);
            select.noChatTypes = true;
            select.allowSelf = false;
            select.allowBots = false;
            select.customTitle = org.pixelgram.ui.PixelGramI18n.tr("Выбрать пользователей", "Pick Users");
            select.setDelegate((ids, flags) -> {
                StringBuilder merged = new StringBuilder();
                // Keep any manual @usernames
                for (String tok : PixelGramAutoReplyManager.splitTokens(draft.users)) {
                    String t = tok.trim();
                    boolean isNum = true;
                    try { Long.parseLong(t); } catch (Throwable e) { isNum = false; }
                    if (!isNum && !t.isEmpty()) {
                        if (merged.length() > 0) merged.append(", ");
                        merged.append(t);
                    }
                }
                for (Long id : ids) {
                    if (id == null || id <= 0) continue;
                    org.telegram.tlgen.TLGen_User u = getMessagesController().getUser(id);
                    String token = (u != null && !TextUtils.isEmpty(u.username))
                            ? ("@" + u.username)
                            : String.valueOf(id);
                    if (merged.length() > 0) merged.append(", ");
                    merged.append(token);
                }
                draft.users = merged.toString();
                AndroidUtilities.runOnUIThread(() -> showRuleEditorDialog(editIndex, draft), 120);
            });
            presentFragment(select);
        });

        showDialog(dialog);
    }

    private void showDaysPickerDialog(Activity act, PixelGramAutoReplyManager.Rule draft, boolean ru, Runnable onUpdated) {
        String[] dayNames = ru
                ? new String[]{"Понедельник", "Вторник", "Среда", "Четверг", "Пятница", "Суббота", "Воскресенье"}
                : new String[]{"Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"};
        final boolean[] checked = new boolean[7];
        for (int i = 0; i < 7; i++) {
            checked[i] = (draft.daysMask & (1 << i)) != 0;
        }
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = AndroidUtilities.dp(18);
        box.setPadding(pad, AndroidUtilities.dp(6), pad, AndroidUtilities.dp(6));
        M3SchemeGenerator.Roles roles = PixelGramUiHelper.getRoles();
        for (int i = 0; i < 7; i++) {
            final int idx = i;
            CheckBox cb = new CheckBox(act);
            cb.setText(dayNames[i]);
            cb.setTextColor(roles.onSurface);
            cb.setChecked(checked[i]);
            cb.setOnCheckedChangeListener((b, v) -> checked[idx] = v);
            box.addView(cb);
        }
        AlertDialog.Builder b = new AlertDialog.Builder(act);
        b.setTitle(org.pixelgram.ui.PixelGramI18n.tr("Дни недели", "Days of week"));
        b.setView(box);
        b.setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Готово", "Done"), (d, w) -> {
            int mask = 0;
            for (int i = 0; i < 7; i++) {
                if (checked[i]) mask |= (1 << i);
            }
            draft.daysMask = (mask == 0) ? 127 : mask;
            if (onUpdated != null) onUpdated.run();
        });
        b.setNeutralButton(org.pixelgram.ui.PixelGramI18n.tr("Каждый день", "Every day"), (d, w) -> {
            draft.daysMask = 127;
            if (onUpdated != null) onUpdated.run();
        });
        b.setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Отмена", "Cancel"), null);
        showDialog(b.create());
    }

    private boolean isFirstInCard(int pos) {
        return pos == generalHeaderRow || pos == rulesHeaderRow;
    }

    private boolean isLastInCard(int pos) {
        if (pos == ignoreMutedRow) return true;
        if (rulesCache.isEmpty()) return pos == addRuleRow;
        return pos == rulesEndRow - 1;
    }

    private class ListAdapter extends RecyclerListView.SelectionAdapter {
        private final Context mContext;

        ListAdapter(Context context) {
            mContext = context;
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            int t = holder.getItemViewType();
            return t == TYPE_CHECK || t == TYPE_SETTINGS || t == TYPE_RULE;
        }

        @Override
        public int getItemCount() {
            return rowCount;
        }

        @Override
        public int getItemViewType(int position) {
            if (position == topSpacerRow || position == generalSpacerRow || position == endSpacerRow) {
                return TYPE_SPACER;
            }
            if (position == generalHeaderRow || position == rulesHeaderRow) {
                return TYPE_HEADER;
            }
            if (position == infoRow) {
                return TYPE_INFO;
            }
            if (position == masterRow || position == quoteRow || position == ignoreBotsRow || position == ignoreMutedRow) {
                return TYPE_CHECK;
            }
            if (position >= rulesStartRow && position < rulesEndRow) {
                return TYPE_RULE;
            }
            return TYPE_SETTINGS;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view;
            switch (viewType) {
                case TYPE_SPACER:
                    View spacer = new View(mContext);
                    spacer.setLayoutParams(new RecyclerView.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(12)));
                    return new RecyclerListView.Holder(spacer);
                case TYPE_HEADER:
                    view = new HeaderCell(mContext);
                    break;
                case TYPE_INFO:
                    view = new TextInfoPrivacyCell(mContext);
                    break;
                case TYPE_CHECK:
                    view = new TextCheckCell(mContext);
                    break;
                case TYPE_RULE:
                    TextDetailSettingsCell detailCell = new TextDetailSettingsCell(mContext);
                    detailCell.setMultilineDetail(true);
                    view = detailCell;
                    break;
                case TYPE_SETTINGS:
                default:
                    view = new TextSettingsCell(mContext);
                    break;
            }
            view.setLayoutParams(new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return new RecyclerListView.Holder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            int type = holder.getItemViewType();
            if (type == TYPE_SPACER) return;
            boolean ru = PixelGramUiHelper.isRu();
            if (type != TYPE_INFO) {
                PixelGramUiHelper.styleCardItem(holder.itemView, isFirstInCard(position), isLastInCard(position));
            }
            boolean div = !isLastInCard(position);

            if (type == TYPE_HEADER) {
                HeaderCell hc = (HeaderCell) holder.itemView;
                hc.setText(position == generalHeaderRow
                        ? (org.pixelgram.ui.PixelGramI18n.tr("Основные настройки", "General"))
                        : (org.pixelgram.ui.PixelGramI18n.tr("Правила автоответа", "Auto-Reply Rules")));
            } else if (type == TYPE_CHECK) {
                TextCheckCell cc = (TextCheckCell) holder.itemView;
                if (position == masterRow) {
                    cc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Включить автоответчик", "Enable Auto-Reply"),
                            PixelGramAutoReplyManager.isEnabled(), div);
                } else if (position == quoteRow) {
                    cc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Отвечать цитатой на сообщение", "Quote triggering message"),
                            PixelGramAutoReplyManager.isQuoteMessage(), div);
                } else if (position == ignoreBotsRow) {
                    cc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Игнорировать ботов", "Ignore bots"),
                            PixelGramAutoReplyManager.isIgnoreBots(), div);
                } else if (position == ignoreMutedRow) {
                    cc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Игнорировать чаты без звука", "Ignore muted chats"),
                            PixelGramAutoReplyManager.isIgnoreMuted(), div);
                }
            } else if (type == TYPE_SETTINGS) {
                TextSettingsCell sc = (TextSettingsCell) holder.itemView;
                if (position == cooldownRow) {
                    sc.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Пауза между ответами", "Cooldown per chat"),
                            formatCooldown(PixelGramAutoReplyManager.getCooldownMinutes(), ru), div);
                } else if (position == delayRow) {
                    sc.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Задержка отправки", "Reply delay"),
                            formatDelay(PixelGramAutoReplyManager.getDelaySeconds(), ru), div);
                } else if (position == addRuleRow) {
                    sc.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("+ Добавить правило", "+ Add rule"),
                            String.valueOf(rulesCache.size()), div);
                }
            } else if (type == TYPE_RULE) {
                TextDetailSettingsCell dc = (TextDetailSettingsCell) holder.itemView;
                int idx = position - rulesStartRow;
                PixelGramAutoReplyManager.Rule r = rulesCache.get(idx);
                String title = !TextUtils.isEmpty(r.name) ? r.name : r.replyText;
                if (title.length() > 36) title = title.substring(0, 36) + "…";
                String prefix = r.enabled ? "● " : "○ ";
                String preview = r.replyText != null ? r.replyText.trim() : "";
                if (preview.length() > 48) preview = preview.substring(0, 48) + "…";
                String detail = PixelGramAutoReplyManager.formatRuleSummary(r, ru) + "\n→ " + preview;
                dc.setTextAndValue(prefix + title, detail, div);
            } else if (type == TYPE_INFO) {
                TextInfoPrivacyCell ic = (TextInfoPrivacyCell) holder.itemView;
                ic.setText(org.pixelgram.ui.PixelGramI18n.tr("Автоответчик работает в личных чатах (ЛС). Правила проверяются сверху вниз — срабатывает первое подходящее. Удерживайте правило для быстрого вкл/выкл. Поддерживаются переменные {name} и {time}.", "Auto-Reply works in private chats. Rules are checked top-to-bottom and the first match replies. Long-press a rule to quickly toggle it. Supports {name} and {time} placeholders."));
            }
        }
    }
}
