package org.pixelgram.ui;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.pixelgram.PixelGramConfig;
import org.pixelgram.ghost.GhostStore;
import org.pixelgram.pixel.PixelHaptics;
import org.pixelgram.pixel.PixelMotion;
import org.pixelgram.pixel.PixelSoundEngine;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Cells.HeaderCell;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * PixelGram Spy Mode screen:
 * Anti-Delete, Message Revisions, Self-Destructing / TTL Media capture & archive viewer,
 * NoForwards bypass, and JSON DB Export/Import.
 */
public class PixelGramSpyActivity extends BaseFragment {

    private static final int REQ_EXPORT_SPY_DB = 7101;
    private static final int REQ_IMPORT_SPY_DB = 7102;

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_CHECK = 1;
    private static final int TYPE_SETTINGS = 2;
    private static final int TYPE_INFO = 3;
    private static final int TYPE_SPACER = 4;

    private RecyclerListView listView;
    private ListAdapter listAdapter;

    private int[] dbStats = new int[3];
    private String pendingExportJson = null;

    private int rowCount;
    private int msgHeaderRow;
    private int antiDeleteRow;
    private int antiDeleteMarkRow;
    private int antiDeleteMarkColorRow;
    private int revisionsRow;
    private int saveSecretChatsRow;
    private int bypassNoForwardsRow;
    private int showPeerIdRow;
    private int spyExclusionsRow;
    private int msgSpacerRow;

    private int ttlHeaderRow;
    private int saveSecretMediaRow;
    private int keepSecretOnExpireRow;
    private int allowSecretScreenshotsRow;
    private int openSecretArchiveRow;
    private int ttlSpacerRow;

    private int activityHeaderRow;
    private int saveReadTimeRow;
    private int saveOnlineTimeRow;
    private int openActivityLogsRow;
    private int activitySpacerRow;

    private int dbHeaderRow;
    private int dbStatsRow;
    private int dbSnapshotsRow;
    private int dbAutoCleanRow;
    private int dbExportRow;
    private int dbImportRow;
    private int dbClearRow;
    private int dbInfoRow;

    @Override
    public boolean onFragmentCreate() {
        super.onFragmentCreate();
        updateRows();
        refreshStats();
        return true;
    }

    private void refreshStats() {
        Utilities.globalQueue.postRunnable(() -> {
            int[] stats = GhostStore.getStatsSync();
            AndroidUtilities.runOnUIThread(() -> {
                if (fragmentView == null || getParentActivity() == null) return;
                dbStats = stats;
                if (listAdapter != null) {
                    boolean ru = PixelGramUiHelper.isRu();
                    PixelGramUiHelper.updateSettingsValueAt(listView, openSecretArchiveRow,
                            org.pixelgram.ui.PixelGramI18n.tr("Архив исчезающих медиа", "Secret Media Archive"),
                            stats[2] + (org.pixelgram.ui.PixelGramI18n.tr(" сохр.", " saved")), false);
                    PixelGramUiHelper.updateSettingsValueAt(listView, dbStatsRow,
                            org.pixelgram.ui.PixelGramI18n.tr("База сообщений", "Message archive"),
                            formatStatsText(ru), true);
                }
            });
        });
    }

    private String formatStatsText(boolean ru) {
        return String.format(Locale.US, "%d / %d / %d", dbStats[0], dbStats[1], dbStats[2]);
    }

    private void updateRows() {
        rowCount = 0;

        msgHeaderRow = rowCount++;
        antiDeleteRow = rowCount++;
        antiDeleteMarkRow = rowCount++;
        antiDeleteMarkColorRow = rowCount++;
        revisionsRow = rowCount++;
        saveSecretChatsRow = rowCount++;
        bypassNoForwardsRow = rowCount++;
        showPeerIdRow = rowCount++;
        spyExclusionsRow = rowCount++;
        msgSpacerRow = rowCount++;

        ttlHeaderRow = rowCount++;
        saveSecretMediaRow = rowCount++;
        keepSecretOnExpireRow = rowCount++;
        allowSecretScreenshotsRow = rowCount++;
        openSecretArchiveRow = rowCount++;
        ttlSpacerRow = rowCount++;

        activityHeaderRow = rowCount++;
        saveReadTimeRow = rowCount++;
        saveOnlineTimeRow = rowCount++;
        openActivityLogsRow = rowCount++;
        activitySpacerRow = rowCount++;

        dbHeaderRow = rowCount++;
        dbStatsRow = rowCount++;
        dbSnapshotsRow = rowCount++;
        dbAutoCleanRow = rowCount++;
        dbExportRow = rowCount++;
        dbImportRow = rowCount++;
        dbClearRow = rowCount++;
        dbInfoRow = rowCount++;
    }

    @Override
    public View createView(Context context) {
        boolean ru = PixelGramUiHelper.isRu();
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(org.pixelgram.ui.PixelGramI18n.tr("Шпион", "Spy"));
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
        listAdapter = new ListAdapter(context);
        listView.setAdapter(listAdapter);
        ((FrameLayout) fragmentView).addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        listView.setOnItemClickListener((v, pos) -> onRowClick(v, pos));
        listView.setOnItemLongClickListener((v, pos) -> {
            showSpySettingInfo(pos);
            return true;
        });
        return fragmentView;
    }

    private void showSpySettingInfo(int position) {
        Activity act = getParentActivity();
        if (act == null || act.isFinishing()) return;
        boolean ru = PixelGramUiHelper.isRu();
        String title = null;
        String desc = null;
        if (position == antiDeleteRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Анти-удаление сообщений", "Anti-Delete messages");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Сохраняет сообщения, которые собеседник удалил для всех, и помечает их в чате.", "Keeps messages deleted by others and marks them in chat.");
        } else if (position == antiDeleteMarkRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Метка удалённых", "Deleted mark");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Выбирает, как обозначать удалённые сообщения в чате: словом «удалено», иконкой 🗑, без метки или своим текстом/эмодзи.", "Chooses how deleted messages are marked: text, 🗑 icon, hidden, or custom text/emoji.");
        } else if (position == antiDeleteMarkColorRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Цвет метки удалённых", "Deleted mark color");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Задаёт цвет текстовой или иконочной метки удалённого сообщения рядом со временем.", "Sets the tint color of the deleted-message mark near the timestamp.");
        } else if (position == revisionsRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("История изменений (редакции)", "Save edit revisions");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Записывает предыдущие версии сообщений перед тем, как собеседник их отредактирует.", "Saves previous versions of messages before edits.");
        } else if (position == saveSecretChatsRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Сохранять секретные чаты", "Anti-delete in secret chats");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Перехватывает команды удаления сообщений и очистки истории в секретных чатах, оставляя сообщения локально с пометкой удаления.", "Prevents deletion and history flush in secret chats locally.");
        } else if (position == bypassNoForwardsRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Обход запрета пересылки", "Bypass copy/forward limits");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Разрешает копировать текст, сохранять медиа и пересылать сообщения из каналов и чатов с запретом копирования.", "Allows copying, saving, and forwarding from protected chats.");
        } else if (position == showPeerIdRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Показывать Peer ID", "Show Peer ID");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Отображает числовой ID и дата-центр (DC) в профилях пользователей, групп и каналов.", "Displays numeric Peer ID and DC info in profiles.");
        } else if (position == spyExclusionsRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Исключения чатов", "Excluded Chats");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Выбор чатов, в которых Шпион не будет сохранять удалённые сообщения и историю правок.", "Chats excluded from Spy Mode capture.");
        } else if (position == saveSecretMediaRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Сохранять таймерные медиа", "Capture TTL photos & videos");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Автоматически копирует исчезающие фото и видео с таймером в защищённый архив.", "Automatically saves self-destructing photos and videos.");
        } else if (position == keepSecretOnExpireRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Не стирать кэш по таймеру", "Keep media after expire");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Не удаляет закешированный файл исчезающего медиа после истечения таймера просмотра.", "Keeps cached TTL media files after timer expires.");
        } else if (position == allowSecretScreenshotsRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Разрешить скриншоты TTL", "Allow TTL screenshots");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Снимает системный запрет FLAG_SECURE и позволяет делать скриншоты при просмотре исчезающих фото и видео.", "Allows taking screenshots in Secret Media Viewer.");
        } else if (position == openSecretArchiveRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Архив исчезающих медиа", "Secret Media Archive");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Открывает сохранённые исчезающие фото и видео с возможностью сохранить их в галерею.", "Opens saved self-destructing media archive.");
        } else if (position == saveReadTimeRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Сохранять дату чтения", "Save message read date");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Запоминает время прочтения сообщений и показывает его при нажатии на сообщение.", "Saves read timestamps shown on message tap.");
        } else if (position == saveOnlineTimeRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("История статусов контактов", "Contact status history");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Запоминает обновления статуса, которые Telegram передал приложению. Если точное время скрыто настройками приватности, восстановить его нельзя.", "Stores status updates delivered by Telegram. Exact times hidden by privacy settings cannot be recovered.");
        } else if (position == openActivityLogsRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Журнал активности", "Activity Logs");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Открывает историю зафиксированных входов в сеть и прочтений.", "Opens logged online and read activity.");
        } else if (position == dbAutoCleanRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Автоочистка базы", "Database auto-clean");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Автоматически удаляет старые записи выбранных категорий по истечении заданного количества дней.", "Automatically deletes old spy database records after the chosen number of days.");
        } else if (position == dbStatsRow || position == dbSnapshotsRow || position == dbExportRow || position == dbImportRow || position == dbClearRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("База Шпиона", "Spy Database");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Просмотр всех удалёнок и редакций, экспорт и импорт базы через JSON-файл и очистка.", "Browse deleted/edited DB, export/import JSON file, or clear records.");
        }
        if (title == null) return;
        PixelGramUiHelper.showCustomExplainDialog(act, title, desc, (c, after, l, t, rX, b, roles, p, tp, rect) -> {
            float midX = (l + rX) / 2f;
            float midY = (t + b) / 2f;
            if (position == antiDeleteRow || position == saveSecretChatsRow) {
                if (!after) {
                    p.setStyle(android.graphics.Paint.Style.STROKE);
                    p.setStrokeWidth(AndroidUtilities.dp(1.2f));
                    p.setColor(roles.outline);
                    rect.set(l, t + AndroidUtilities.dp(10), rX, b - AndroidUtilities.dp(10));
                    c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), p);
                    p.setStyle(android.graphics.Paint.Style.FILL);
                    tp.setTextSize(AndroidUtilities.dp(10.5f));
                    tp.setColor(roles.onSurfaceVariant);
                    c.drawText(org.pixelgram.ui.PixelGramI18n.tr("Удалено собесед.", "Deleted by peer"), midX, midY + AndroidUtilities.dp(4), tp);
                } else {
                    p.setColor(roles.primaryContainer);
                    rect.set(l, t + AndroidUtilities.dp(6), rX, b - AndroidUtilities.dp(6));
                    c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), p);
                    tp.setTextSize(AndroidUtilities.dp(10.5f));
                    tp.setColor(roles.onPrimaryContainer);
                    c.drawText(position == saveSecretChatsRow ? (org.pixelgram.ui.PixelGramI18n.tr("🔒 Секрет сохр.", "🔒 Secret kept")) : (org.pixelgram.ui.PixelGramI18n.tr("Текст сохранён", "Text kept")), midX, midY - AndroidUtilities.dp(4), tp);
                    tp.setTextSize(AndroidUtilities.dp(9.5f));
                    tp.setColor(roles.primary);
                    c.drawText(org.pixelgram.ui.PixelGramI18n.tr("🗑 удалено", "🗑 deleted"), midX, midY + AndroidUtilities.dp(14), tp);
                }
            } else if (position == antiDeleteMarkRow || position == antiDeleteMarkColorRow) {
                p.setColor(roles.surfaceContainerLowest);
                rect.set(l, t + AndroidUtilities.dp(12), rX, b - AndroidUtilities.dp(12));
                c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), p);
                tp.setTextSize(AndroidUtilities.dp(11.5f));
                tp.setColor(after ? (position == antiDeleteMarkColorRow ? 0xFFE91E63 : roles.primary) : roles.onSurfaceVariant);
                c.drawText(after ? (position == antiDeleteMarkColorRow ? (org.pixelgram.ui.PixelGramI18n.tr("удалено (цвет)", "deleted (color)")) : "🗑 / свой текст") : (org.pixelgram.ui.PixelGramI18n.tr("удалено", "deleted")), midX, midY + AndroidUtilities.dp(4), tp);
            } else if (position == revisionsRow) {
                p.setColor(after ? roles.primaryContainer : roles.surfaceContainerLowest);
                rect.set(l, t + AndroidUtilities.dp(8), rX, b - AndroidUtilities.dp(8));
                c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), p);
                tp.setTextSize(AndroidUtilities.dp(10.5f));
                tp.setColor(after ? roles.onPrimaryContainer : roles.onSurfaceVariant);
                c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("Версия 1 → 2 ✓", "Rev 1 → 2 ✓")) : (org.pixelgram.ui.PixelGramI18n.tr("Только новый", "Latest only")), midX, midY + AndroidUtilities.dp(4), tp);
            } else if (position == bypassNoForwardsRow) {
                p.setColor(after ? roles.primaryContainer : roles.surfaceContainerLowest);
                rect.set(l, t + AndroidUtilities.dp(10), rX, b - AndroidUtilities.dp(10));
                c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), p);
                tp.setTextSize(AndroidUtilities.dp(10.5f));
                tp.setColor(after ? roles.onPrimaryContainer : 0xFFE57373);
                c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("Копировать ✓", "Copy / Fwd ✓")) : (org.pixelgram.ui.PixelGramI18n.tr("⛔ Запрещено", "⛔ Blocked")), midX, midY + AndroidUtilities.dp(4), tp);
            } else if (position == showPeerIdRow) {
                p.setColor(after ? roles.primaryContainer : roles.surfaceContainerLowest);
                rect.set(l, t + AndroidUtilities.dp(10), rX, b - AndroidUtilities.dp(10));
                c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), p);
                tp.setTextSize(AndroidUtilities.dp(10.5f));
                tp.setColor(after ? roles.onPrimaryContainer : roles.onSurfaceVariant);
                c.drawText(after ? "ID: 123456 • DC2" : "@username", midX, midY + AndroidUtilities.dp(4), tp);
            } else if (position == saveSecretMediaRow || position == keepSecretOnExpireRow || position == allowSecretScreenshotsRow || position == openSecretArchiveRow) {
                p.setColor(after ? roles.primaryContainer : roles.surfaceContainerLowest);
                rect.set(l, t + AndroidUtilities.dp(8), rX, b - AndroidUtilities.dp(8));
                c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), p);
                tp.setTextSize(AndroidUtilities.dp(10.5f));
                tp.setColor(after ? roles.onPrimaryContainer : roles.onSurfaceVariant);
                if (position == allowSecretScreenshotsRow) {
                    c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("📸 Скрин можно", "📸 Shot OK")) : (org.pixelgram.ui.PixelGramI18n.tr("⛔ Чёрный экран", "⛔ Blocked")), midX, midY + AndroidUtilities.dp(4), tp);
                } else {
                    c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("🖼 В архиве ✓", "🖼 Archived ✓")) : (org.pixelgram.ui.PixelGramI18n.tr("💣 5с сгорело", "💣 5s expired")), midX, midY + AndroidUtilities.dp(4), tp);
                }
            } else if (position == saveReadTimeRow) {
                p.setColor(after ? roles.primaryContainer : roles.surfaceContainerLowest);
                rect.set(l, t + AndroidUtilities.dp(10), rX, b - AndroidUtilities.dp(10));
                c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), p);
                tp.setTextSize(AndroidUtilities.dp(10.5f));
                tp.setColor(after ? roles.onPrimaryContainer : roles.onSurfaceVariant);
                c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("Прочитано 15:20", "Read 15:20")) : (org.pixelgram.ui.PixelGramI18n.tr("Нет времени", "No time")), midX, midY + AndroidUtilities.dp(4), tp);
            } else if (position == saveOnlineTimeRow || position == openActivityLogsRow) {
                p.setColor(after ? roles.primaryContainer : roles.surfaceContainerLowest);
                rect.set(l, t + AndroidUtilities.dp(8), rX, b - AndroidUtilities.dp(8));
                c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), p);
                tp.setTextSize(AndroidUtilities.dp(10));
                tp.setColor(after ? roles.onPrimaryContainer : roles.onSurfaceVariant);
                c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("14:10 → 14:25", "14:10 → 14:25")) : (org.pixelgram.ui.PixelGramI18n.tr("был(а) недавно", "recently")), midX, midY + AndroidUtilities.dp(4), tp);
            } else if (position == spyExclusionsRow) {
                p.setColor(after ? roles.primaryContainer : roles.surfaceContainerLowest);
                rect.set(l, t + AndroidUtilities.dp(8), rX, b - AndroidUtilities.dp(8));
                c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), p);
                tp.setTextSize(AndroidUtilities.dp(10.5f));
                tp.setColor(after ? roles.onPrimaryContainer : roles.onSurfaceVariant);
                c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("Без выбранных ✓", "Excluded ✓")) : (org.pixelgram.ui.PixelGramI18n.tr("Все чаты", "All chats")), midX, midY + AndroidUtilities.dp(4), tp);
            } else if (position == dbAutoCleanRow) {
                p.setColor(after ? roles.primaryContainer : roles.surfaceContainerLowest);
                rect.set(l, t + AndroidUtilities.dp(8), rX, b - AndroidUtilities.dp(8));
                c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), p);
                tp.setTextSize(AndroidUtilities.dp(10.5f));
                tp.setColor(after ? roles.onPrimaryContainer : roles.onSurfaceVariant);
                c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("Старше N дн. 🗑", "Older N d 🗑")) : (org.pixelgram.ui.PixelGramI18n.tr("Копится вечно", "Grows forever")), midX, midY + AndroidUtilities.dp(4), tp);
            } else {
                p.setColor(after ? roles.primaryContainer : roles.surfaceContainerLowest);
                rect.set(l, t + AndroidUtilities.dp(8), rX, b - AndroidUtilities.dp(8));
                c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), p);
                tp.setTextSize(AndroidUtilities.dp(10.5f));
                tp.setColor(after ? roles.onPrimaryContainer : roles.onSurfaceVariant);
                c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("База / JSON ✓", "DB / JSON ✓")) : (org.pixelgram.ui.PixelGramI18n.tr("Локально", "Local")), midX, midY + AndroidUtilities.dp(4), tp);
            }
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshStats();
        if (listAdapter != null) {
            listAdapter.notifyDataSetChanged();
        }
    }

    private void onRowClick(View view, int position) {
        boolean ru = PixelGramUiHelper.isRu();
        if (position == antiDeleteRow) {
            PixelGramConfig.antiDelete = !PixelGramConfig.antiDelete;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.antiDelete);
        } else if (position == antiDeleteMarkRow) {
            String[] items = ru
                    ? new String[]{"Текст (удалено)", "Значок (🗑)", "Не помечать", "Свой (текст / эмодзи)"}
                    : new String[]{"Text (deleted)", "Icon (🗑)", "No mark", "Custom (text / emoji)"};
            PixelGramUiHelper.showChoiceDialog(getParentActivity(),
                    org.pixelgram.ui.PixelGramI18n.tr("Метка удалённых", "Deleted mark"), items, PixelGramConfig.antiDeleteMark, idx -> {
                        if (idx == 3) {
                            android.widget.EditText et = new android.widget.EditText(getParentActivity());
                            et.setSingleLine(true);
                            et.setText(PixelGramConfig.antiDeleteCustomMark);
                            et.setSelection(et.getText().length());
                            new AlertDialog.Builder(getParentActivity())
                                    .setTitle(org.pixelgram.ui.PixelGramI18n.tr("Своя метка (текст или эмодзи)", "Custom mark (text or emoji)"))
                                    .setView(et)
                                    .setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Сохранить", "Save"), (d, w) -> {
                                        String val = et.getText().toString().trim();
                                        PixelGramConfig.antiDeleteCustomMark = val.isEmpty() ? "удалено" : val;
                                        PixelGramConfig.antiDeleteMark = 3;
                                        PixelGramConfig.save();
                                        PixelGramUiHelper.updateSettingsValueAt(listView, antiDeleteMarkRow,
                                                org.pixelgram.ui.PixelGramI18n.tr("Метка удалённых", "Deleted mark"),
                                                PixelGramConfig.antiDeleteCustomMark, true);
                                    })
                                    .setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Отмена", "Cancel"), null)
                                    .show();
                        } else {
                            PixelGramConfig.antiDeleteMark = idx;
                            PixelGramConfig.save();
                            String[] vals = ru ? new String[]{"удалено", "🗑", "Нет"} : new String[]{"deleted", "🗑", "None"};
                            PixelGramUiHelper.updateSettingsValueAt(listView, antiDeleteMarkRow,
                                    org.pixelgram.ui.PixelGramI18n.tr("Метка удалённых", "Deleted mark"),
                                    vals[Math.max(0, Math.min(2, idx))], true);
                        }
                    });
        } else if (position == antiDeleteMarkColorRow) {
            String[] colorNames = ru
                    ? new String[]{"По умолчанию", "Красный", "Оранжевый", "Зелёный", "Синий", "Фиолетовый", "Розовый"}
                    : new String[]{"Default", "Red", "Orange", "Green", "Blue", "Purple", "Pink"};
            int[] colorVals = new int[]{0, 0xFFFF5252, 0xFFFF9800, 0xFF4CAF50, 0xFF448AFF, 0xFFAB47BC, 0xFFEC407A};
            int cur = 0;
            for (int i = 0; i < colorVals.length; i++) {
                if (colorVals[i] == PixelGramConfig.antiDeleteMarkColor) {
                    cur = i;
                    break;
                }
            }
            PixelGramUiHelper.showChoiceDialog(getParentActivity(),
                    org.pixelgram.ui.PixelGramI18n.tr("Цвет текстовой метки", "Text mark color"), colorNames, cur, idx -> {
                        PixelGramConfig.antiDeleteMarkColor = colorVals[idx];
                        PixelGramConfig.save();
                        PixelGramUiHelper.updateSettingsValueAt(listView, antiDeleteMarkColorRow,
                                org.pixelgram.ui.PixelGramI18n.tr("Цвет метки удалённых", "Deleted mark color"),
                                colorNames[idx], true);
                    });
        } else if (position == revisionsRow) {
            PixelGramConfig.saveMessageRevisions = !PixelGramConfig.saveMessageRevisions;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.saveMessageRevisions);
        } else if (position == saveSecretChatsRow) {
            PixelGramConfig.saveSecretChats = !PixelGramConfig.saveSecretChats;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.saveSecretChats);
        } else if (position == bypassNoForwardsRow) {
            PixelGramConfig.bypassForwardProtection = !PixelGramConfig.bypassForwardProtection;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.bypassForwardProtection);
        } else if (position == showPeerIdRow) {
            PixelGramConfig.showPeerId = !PixelGramConfig.showPeerId;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.showPeerId);
        } else if (position == spyExclusionsRow) {
            PixelGramUiHelper.tapFeedback(view);
            java.util.ArrayList<Long> initial = new java.util.ArrayList<>(PixelGramConfig.spyExcludedChats);
            org.telegram.ui.UsersSelectActivity select = new org.telegram.ui.UsersSelectActivity(false, initial, 0);
            select.noChatTypes = true;
            select.allowSelf = false;
            select.allowBots = true;
            select.customTitle = org.pixelgram.ui.PixelGramI18n.tr("Исключения Шпиона", "Spy Exclusions");
            select.setDelegate((ids, flags) -> PixelGramConfig.setSpyExcludedChats(ids));
            presentFragment(select);
        } else if (position == saveSecretMediaRow) {
            PixelGramConfig.saveSecretMedia = !PixelGramConfig.saveSecretMedia;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.saveSecretMedia);
        } else if (position == keepSecretOnExpireRow) {
            PixelGramConfig.keepSecretMediaOnExpire = !PixelGramConfig.keepSecretMediaOnExpire;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.keepSecretMediaOnExpire);
        } else if (position == allowSecretScreenshotsRow) {
            PixelGramConfig.allowSecretScreenshots = !PixelGramConfig.allowSecretScreenshots;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.allowSecretScreenshots);
        } else if (position == openSecretArchiveRow) {
            PixelGramUiHelper.tapFeedback(view);
            presentFragment(new PixelGramSecretArchiveActivity());
        } else if (position == saveReadTimeRow) {
            PixelGramConfig.saveReadHistoryTime = !PixelGramConfig.saveReadHistoryTime;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.saveReadHistoryTime);
        } else if (position == saveOnlineTimeRow) {
            PixelGramConfig.saveLastSeenHistory = !PixelGramConfig.saveLastSeenHistory;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.saveLastSeenHistory);
        } else if (position == openActivityLogsRow) {
            PixelGramUiHelper.tapFeedback(view);
            presentFragment(new PixelGramSpyLogsActivity());
        } else if (position == dbStatsRow) {
            PixelGramUiHelper.tapFeedback(view);
            presentFragment(new PixelGramSpyDbActivity());
        } else if (position == dbSnapshotsRow) {
            PixelGramUiHelper.tapFeedback(view);
            showSnapshotsDialog();
        } else if (position == dbAutoCleanRow) {
            PixelGramUiHelper.tapFeedback(view);
            showAutoCleanDialog();
        } else if (position == dbExportRow) {
            PixelGramUiHelper.tapFeedback(view);
            startExportDb();
        } else if (position == dbImportRow) {
            PixelGramUiHelper.tapFeedback(view);
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            startActivityForResult(intent, REQ_IMPORT_SPY_DB);
        } else if (position == dbClearRow) {
            PixelHaptics.warning();
            new AlertDialog.Builder(getParentActivity())
                    .setTitle(org.pixelgram.ui.PixelGramI18n.tr("Очистить базу Шпиона?", "Clear Spy Database?"))
                    .setMessage(org.pixelgram.ui.PixelGramI18n.tr("Будут удалены все пометки удалённых сообщений, редакции и сохранённые медиа с таймером.", "This will erase deleted markers, edit history, and captured TTL media."))
                    .setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Очистить", "Clear"), (d, w) -> {
                        GhostStore.clearAll();
                        PixelHaptics.success();
                        BulletinFactory.of(this).createSimpleBulletin(R.raw.ic_delete,
                                org.pixelgram.ui.PixelGramI18n.tr("База Шпиона очищена", "Spy DB cleared")).show();
                        AndroidUtilities.runOnUIThread(this::refreshStats, 300);
                    })
                    .setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Отмена", "Cancel"), null)
                    .show();
        }
    }

    private void showStatsDetailsDialog() {
        boolean ru = PixelGramUiHelper.isRu();
        Utilities.globalQueue.postRunnable(() -> {
            int[] stats = GhostStore.getStatsSync();
            int activityCount = GhostStore.getActivityLogsSync("all", 5000).size();
            long dbBytes = 0L;
            try {
                java.io.File dbFile = getParentActivity() != null
                        ? getParentActivity().getDatabasePath("pixelgram_ghost.db")
                        : null;
                if (dbFile != null && dbFile.exists()) {
                    dbBytes = dbFile.length();
                }
            } catch (Throwable ignored) {
            }
            final long finalBytes = dbBytes;
            final int finalActivity = activityCount;
            AndroidUtilities.runOnUIThread(() -> {
                if (fragmentView == null || getParentActivity() == null) return;
                dbStats = stats;
                if (listAdapter != null) {
                    PixelGramUiHelper.updateSettingsValueAt(listView, dbStatsRow,
                            org.pixelgram.ui.PixelGramI18n.tr("База сообщений", "Message archive"),
                            formatStatsText(ru), true);
                }
                Activity act = getParentActivity();
                if (act == null || act.isFinishing()) return;
                String sizeStr = finalBytes >= 1024L * 1024L
                        ? String.format(Locale.US, "%.2f МБ", finalBytes / (1024.0 * 1024.0))
                        : String.format(Locale.US, "%.1f КБ", finalBytes / 1024.0);
                String msg = ru
                        ? String.format(Locale.US,
                        "• Удалённых сообщений: %d\n• Историй редакций: %d\n• Таймерных медиа (TTL): %d\n• Событий прочтения / сети: %d\n• Размер базы: %s",
                        stats[0], stats[1], stats[2], finalActivity, sizeStr)
                        : String.format(Locale.US,
                        "• Deleted messages: %d\n• Edit revisions: %d\n• TTL media saved: %d\n• Read / Online logs: %d\n• Database size: %s",
                        stats[0], stats[1], stats[2], finalActivity, sizeStr);
                new AlertDialog.Builder(act)
                        .setTitle(org.pixelgram.ui.PixelGramI18n.tr("База сообщений", "Message archive"))
                        .setMessage(msg)
                        .setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Снимки", "Snapshots"), (d, w) -> showSnapshotsDialog())
                        .setNeutralButton(org.pixelgram.ui.PixelGramI18n.tr("Журнал", "Activity Log"), (d, w) -> presentFragment(new PixelGramSpyLogsActivity()))
                        .setNegativeButton(LocaleController.getString(R.string.Close), null)
                        .show();
            });
        });
    }

    private void showSnapshotsDialog() {
        boolean ru = PixelGramUiHelper.isRu();
        Utilities.globalQueue.postRunnable(() -> {
            List<GhostStore.DeletedSnapshot> snaps = GhostStore.getDeletedSnapshotsSync(50);
            AndroidUtilities.runOnUIThread(() -> {
                Activity act = getParentActivity();
                if (act == null || act.isFinishing()) return;
                if (snaps.isEmpty()) {
                    BulletinFactory.of(this).createSimpleBulletin(R.raw.info,
                            org.pixelgram.ui.PixelGramI18n.tr("Импортированных текстовых снимков пока нет", "No imported text snapshots yet")).show();
                    return;
                }
                SimpleDateFormat fmt = new SimpleDateFormat("dd.MM HH:mm", Locale.getDefault());
                StringBuilder sb = new StringBuilder();
                for (GhostStore.DeletedSnapshot s : snaps) {
                    sb.append("[").append(fmt.format(new Date(s.dateSec * 1000L))).append("] ");
                    if (!s.senderName.isEmpty()) sb.append(s.senderName).append(": ");
                    sb.append(s.text).append("\n\n");
                }
                new AlertDialog.Builder(act)
                        .setTitle(ru ? "Снимки удалёнок (" + snaps.size() + ")" : "Deleted Snapshots (" + snaps.size() + ")")
                        .setMessage(sb.toString().trim())
                        .setPositiveButton("OK", null)
                        .setNeutralButton(org.pixelgram.ui.PixelGramI18n.tr("Копировать", "Copy"), (d, w) -> AndroidUtilities.addToClipboard(sb.toString().trim()))
                        .show();
            });
        });
    }

    private void startExportDb() {
        boolean ru = PixelGramUiHelper.isRu();
        BulletinFactory.of(this).createSimpleBulletin(R.raw.ic_download,
                org.pixelgram.ui.PixelGramI18n.tr("Подготовка экспорта базы...", "Preparing Spy DB export...")).show();
        Utilities.globalQueue.postRunnable(() -> {
            String json = GhostStore.exportDatabaseJson(currentAccount);
            AndroidUtilities.runOnUIThread(() -> {
                pendingExportJson = json;
                String stamp = new SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(new Date());
                Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("application/json");
                intent.putExtra(Intent.EXTRA_TITLE, "pixelgram_spy_backup_" + stamp + ".json");
                try {
                    startActivityForResult(intent, REQ_EXPORT_SPY_DB);
                } catch (Throwable e) {
                    AndroidUtilities.addToClipboard(json);
                    BulletinFactory.of(this).createSimpleBulletin(R.raw.copy,
                            org.pixelgram.ui.PixelGramI18n.tr("База скопирована в буфер обмена", "Database copied to clipboard")).show();
                }
            });
        });
    }

    private void showAutoCleanDialog() {
        Activity act = getParentActivity();
        if (act == null) return;
        boolean ru = PixelGramUiHelper.isRu();

        ScrollView scroll = new ScrollView(act);
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = AndroidUtilities.dp(20);
        box.setPadding(pad, AndroidUtilities.dp(8), pad, AndroidUtilities.dp(4));
        scroll.addView(box);

        TextView daysTitle = new TextView(act);
        daysTitle.setTextSize(14);
        daysTitle.setTextColor(org.telegram.ui.ActionBar.Theme.getColor(org.telegram.ui.ActionBar.Theme.key_dialogTextBlue2));
        daysTitle.setText(org.pixelgram.ui.PixelGramI18n.tr("Срок хранения (дней, 0 = выкл):", "Retention period (days, 0 = off):"));
        box.addView(daysTitle);

        EditText daysInput = new EditText(act);
        daysInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        daysInput.setTextColor(org.telegram.ui.ActionBar.Theme.getColor(org.telegram.ui.ActionBar.Theme.key_dialogTextBlack));
        daysInput.setHintTextColor(org.telegram.ui.ActionBar.Theme.getColor(org.telegram.ui.ActionBar.Theme.key_dialogTextGray3));
        daysInput.setHint(org.pixelgram.ui.PixelGramI18n.tr("Например: 30", "e.g. 30"));
        daysInput.setText(String.valueOf(Math.max(0, PixelGramConfig.spyAutoCleanDays)));
        daysInput.setSelection(daysInput.getText().length());
        box.addView(daysInput);

        LinearLayout presetsRow = new LinearLayout(act);
        presetsRow.setOrientation(LinearLayout.HORIZONTAL);
        presetsRow.setPadding(0, AndroidUtilities.dp(4), 0, AndroidUtilities.dp(12));
        int[] presets = {0, 7, 30, 90};
        for (int p : presets) {
            TextView chip = new TextView(act);
            chip.setTextSize(13);
            chip.setPadding(AndroidUtilities.dp(10), AndroidUtilities.dp(6), AndroidUtilities.dp(10), AndroidUtilities.dp(6));
            chip.setTextColor(org.telegram.ui.ActionBar.Theme.getColor(org.telegram.ui.ActionBar.Theme.key_dialogTextBlue2));
            chip.setText(p == 0 ? (org.pixelgram.ui.PixelGramI18n.tr("Выкл", "Off")) : (p + (ru ? "д" : "d")));
            chip.setOnClickListener(v -> {
                PixelHaptics.tick(v);
                daysInput.setText(String.valueOf(p));
                daysInput.setSelection(daysInput.getText().length());
            });
            presetsRow.addView(chip);
        }
        box.addView(presetsRow);

        TextView whatTitle = new TextView(act);
        whatTitle.setTextSize(14);
        whatTitle.setTextColor(org.telegram.ui.ActionBar.Theme.getColor(org.telegram.ui.ActionBar.Theme.key_dialogTextBlue2));
        whatTitle.setText(org.pixelgram.ui.PixelGramI18n.tr("Что очищать:", "What to clean:"));
        whatTitle.setPadding(0, 0, 0, AndroidUtilities.dp(4));
        box.addView(whatTitle);

        int textColor = org.telegram.ui.ActionBar.Theme.getColor(org.telegram.ui.ActionBar.Theme.key_dialogTextBlack);
        CheckBox cbDeleted = new CheckBox(act);
        cbDeleted.setTextColor(textColor);
        cbDeleted.setText(org.pixelgram.ui.PixelGramI18n.tr("Удалённые сообщения и снимки", "Deleted messages & snapshots"));
        cbDeleted.setChecked((PixelGramConfig.spyAutoCleanMask & GhostStore.CLEAN_MASK_DELETED) != 0);
        box.addView(cbDeleted);

        CheckBox cbEdits = new CheckBox(act);
        cbEdits.setTextColor(textColor);
        cbEdits.setText(org.pixelgram.ui.PixelGramI18n.tr("История изменений (редакции)", "Edit revisions history"));
        cbEdits.setChecked((PixelGramConfig.spyAutoCleanMask & GhostStore.CLEAN_MASK_REVISIONS) != 0);
        box.addView(cbEdits);

        CheckBox cbTtl = new CheckBox(act);
        cbTtl.setTextColor(textColor);
        cbTtl.setText(org.pixelgram.ui.PixelGramI18n.tr("Архив исчезающих медиа (TTL)", "Secret TTL media archive"));
        cbTtl.setChecked((PixelGramConfig.spyAutoCleanMask & GhostStore.CLEAN_MASK_TTL) != 0);
        box.addView(cbTtl);

        CheckBox cbLogs = new CheckBox(act);
        cbLogs.setTextColor(textColor);
        cbLogs.setText(org.pixelgram.ui.PixelGramI18n.tr("История активности", "Read & online activity log"));
        cbLogs.setChecked((PixelGramConfig.spyAutoCleanMask & GhostStore.CLEAN_MASK_ACTIVITY) != 0);
        box.addView(cbLogs);

        java.util.function.IntSupplier buildMask = () -> {
            int m = 0;
            if (cbDeleted.isChecked()) m |= GhostStore.CLEAN_MASK_DELETED;
            if (cbEdits.isChecked()) m |= GhostStore.CLEAN_MASK_REVISIONS;
            if (cbTtl.isChecked()) m |= GhostStore.CLEAN_MASK_TTL;
            if (cbLogs.isChecked()) m |= GhostStore.CLEAN_MASK_ACTIVITY;
            return m;
        };

        new AlertDialog.Builder(act)
                .setTitle(org.pixelgram.ui.PixelGramI18n.tr("Автоочистка базы", "Database auto-clean"))
                .setView(scroll)
                .setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Сохранить", "Save"), (d, w) -> {
                    int days = 0;
                    try {
                        days = Integer.parseInt(daysInput.getText().toString().trim());
                    } catch (Throwable ignore) {}
                    days = Math.max(0, Math.min(3650, days));
                    PixelGramConfig.spyAutoCleanDays = days;
                    PixelGramConfig.spyAutoCleanMask = buildMask.getAsInt();
                    PixelGramConfig.save();
                    String val = days > 0 ? (days + (org.pixelgram.ui.PixelGramI18n.tr(" дн.", " d"))) : (org.pixelgram.ui.PixelGramI18n.tr("Выкл", "Off"));
                    PixelGramUiHelper.updateSettingsValueAt(listView, dbAutoCleanRow,
                            org.pixelgram.ui.PixelGramI18n.tr("Автоочистка базы", "Database auto-clean"), val, true);
                    GhostStore.runAutoCleanAsync();
                })
                .setNeutralButton(org.pixelgram.ui.PixelGramI18n.tr("Очистить сейчас", "Clean now"), (d, w) -> {
                    int days = 0;
                    try {
                        days = Integer.parseInt(daysInput.getText().toString().trim());
                    } catch (Throwable ignore) {}
                    days = Math.max(0, Math.min(3650, days));
                    int mask = buildMask.getAsInt();
                    PixelGramConfig.spyAutoCleanDays = days;
                    PixelGramConfig.spyAutoCleanMask = mask;
                    PixelGramConfig.save();
                    String val = days > 0 ? (days + (org.pixelgram.ui.PixelGramI18n.tr(" дн.", " d"))) : (org.pixelgram.ui.PixelGramI18n.tr("Выкл", "Off"));
                    PixelGramUiHelper.updateSettingsValueAt(listView, dbAutoCleanRow,
                            org.pixelgram.ui.PixelGramI18n.tr("Автоочистка базы", "Database auto-clean"), val, true);
                    if (days <= 0 || mask == 0) {
                        BulletinFactory.of(this).createSimpleBulletin(R.raw.info,
                                org.pixelgram.ui.PixelGramI18n.tr("Укажите срок (> 0 дней) и категории", "Specify days (> 0) and categories")).show();
                        return;
                    }
                    final int finalDays = days;
                    Utilities.globalQueue.postRunnable(() -> {
                        int removed = GhostStore.cleanOlderThanSync(finalDays, mask);
                        AndroidUtilities.runOnUIThread(() -> {
                            if (fragmentView == null || getParentActivity() == null) return;
                            PixelHaptics.success();
                            PixelSoundEngine.playSuccess();
                            refreshStats();
                            BulletinFactory.of(this).createSimpleBulletin(R.raw.ic_delete,
                                    ru ? ("Удалено записей: " + removed) : ("Removed entries: " + removed)).show();
                        });
                    });
                })
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .show();
    }

    private void importJsonString(String json) {
        boolean ru = PixelGramUiHelper.isRu();
        Utilities.globalQueue.postRunnable(() -> {
            int[] res = GhostStore.importDatabaseJson(currentAccount, json);
            AndroidUtilities.runOnUIThread(() -> {
                if (fragmentView == null || getParentActivity() == null) return;
                PixelHaptics.success();
                PixelSoundEngine.playSuccess();
                refreshStats();
                BulletinFactory.of(this).createSimpleBulletin(R.raw.ic_download,
                        ru
                                ? String.format(Locale.US, "Импортировано: удалёнок %d, редакций %d", res[0], res[1])
                                : String.format(Locale.US, "Imported: %d deleted, %d revisions", res[0], res[1])
                ).show();
            });
        });
    }

    @Override
    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null || getParentActivity() == null) {
            return;
        }
        Uri uri = data.getData();
        boolean ru = PixelGramUiHelper.isRu();
        if (requestCode == REQ_EXPORT_SPY_DB) {
            final String cachedPayload = pendingExportJson;
            pendingExportJson = null;
            final android.content.ContentResolver cr = getParentActivity().getContentResolver();
            final int acc = currentAccount;
            Utilities.globalQueue.postRunnable(() -> {
                String payload = cachedPayload != null ? cachedPayload : GhostStore.exportDatabaseJson(acc);
                boolean ok = false;
                try (OutputStream os = cr.openOutputStream(uri)) {
                    if (os != null) {
                        os.write(payload.getBytes(StandardCharsets.UTF_8));
                        os.flush();
                        ok = true;
                    }
                } catch (Throwable e) {
                    FileLog.e(e);
                }
                boolean finalOk = ok;
                AndroidUtilities.runOnUIThread(() -> {
                    if (fragmentView == null || getParentActivity() == null) return;
                    if (finalOk) {
                        PixelHaptics.success();
                        PixelSoundEngine.playSuccess();
                    }
                    BulletinFactory.of(this).createSimpleBulletin(
                            finalOk ? R.raw.ic_download : R.raw.error,
                            finalOk ? (org.pixelgram.ui.PixelGramI18n.tr("База Шпиона экспортирована", "Spy DB exported"))
                                    : (org.pixelgram.ui.PixelGramI18n.tr("Ошибка экспорта", "Export failed"))
                    ).show();
                });
            });
        } else if (requestCode == REQ_IMPORT_SPY_DB) {
            final android.content.ContentResolver cr = getParentActivity().getContentResolver();
            Utilities.globalQueue.postRunnable(() -> {
                StringBuilder sb = new StringBuilder();
                boolean readOk = false;
                boolean tooLarge = false;
                final int maxChars = 4 * 1024 * 1024;
                try (InputStream is = cr.openInputStream(uri)) {
                    if (is != null) {
                        try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                            String line;
                            while ((line = br.readLine()) != null) {
                                if (sb.length() + line.length() > maxChars) {
                                    tooLarge = true;
                                    break;
                                }
                                sb.append(line).append('\n');
                            }
                            readOk = !tooLarge;
                        }
                    }
                } catch (Throwable e) {
                    FileLog.e(e);
                }
                final boolean ok = readOk && sb.length() > 0;
                final boolean overLimit = tooLarge;
                final String text = sb.toString();
                AndroidUtilities.runOnUIThread(() -> {
                    if (fragmentView == null || getParentActivity() == null) return;
                    if (!ok) {
                        PixelHaptics.warning();
                        BulletinFactory.of(this).createSimpleBulletin(R.raw.error,
                                overLimit ? (org.pixelgram.ui.PixelGramI18n.tr("Файл слишком большой (макс. 4 МБ)", "File too large (max 4 MB)"))
                                        : (org.pixelgram.ui.PixelGramI18n.tr("Не удалось прочитать файл", "Failed to read file"))).show();
                        return;
                    }
                    importJsonString(text);
                });
            });
        }
    }

    private boolean isFirstInCard(int position) {
        return position == msgHeaderRow || position == ttlHeaderRow || position == activityHeaderRow || position == dbHeaderRow;
    }

    private boolean isLastInCard(int position) {
        return position == spyExclusionsRow || position == openSecretArchiveRow || position == openActivityLogsRow || position == dbClearRow;
    }

    private class ListAdapter extends RecyclerListView.SelectionAdapter {
        private final Context mContext;

        ListAdapter(Context context) {
            mContext = context;
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            int t = holder.getItemViewType();
            return t == TYPE_CHECK || t == TYPE_SETTINGS;
        }

        @Override
        public int getItemCount() {
            return rowCount;
        }

        @Override
        public int getItemViewType(int position) {
            if (position == msgHeaderRow || position == ttlHeaderRow || position == activityHeaderRow || position == dbHeaderRow) {
                return TYPE_HEADER;
            }
            if (position == msgSpacerRow || position == ttlSpacerRow || position == activitySpacerRow) {
                return TYPE_SPACER;
            }
            if (position == dbInfoRow) {
                return TYPE_INFO;
            }
            if (position == antiDeleteMarkRow || position == antiDeleteMarkColorRow || position == spyExclusionsRow || position == openSecretArchiveRow || position == openActivityLogsRow
                    || position == dbStatsRow || position == dbSnapshotsRow || position == dbAutoCleanRow
                    || position == dbExportRow || position == dbImportRow || position == dbClearRow) {
                return TYPE_SETTINGS;
            }
            return TYPE_CHECK;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v;
            switch (viewType) {
                case TYPE_HEADER:
                    v = new HeaderCell(mContext);
                    break;
                case TYPE_CHECK:
                    v = new TextCheckCell(mContext);
                    PixelMotion.attachPressSpring(v);
                    break;
                case TYPE_SETTINGS:
                    v = new TextSettingsCell(mContext);
                    PixelMotion.attachPressSpring(v);
                    break;
                case TYPE_INFO:
                    v = new TextInfoPrivacyCell(mContext);
                    break;
                case TYPE_SPACER:
                default:
                    v = new View(mContext);
                    v.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(10)));
                    return new RecyclerListView.Holder(v);
            }
            v.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return new RecyclerListView.Holder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            int type = holder.getItemViewType();
            boolean ru = PixelGramUiHelper.isRu();
            if (type == TYPE_SPACER) return;

            if (type != TYPE_INFO) {
                PixelGramUiHelper.styleCardItem(holder.itemView, isFirstInCard(position), isLastInCard(position));
            }

            if (type == TYPE_HEADER) {
                HeaderCell hc = (HeaderCell) holder.itemView;
                if (position == msgHeaderRow) {
                    hc.setText(org.pixelgram.ui.PixelGramI18n.tr("Сообщения и анти-удаление", "Messages & Anti-Delete"));
                } else if (position == ttlHeaderRow) {
                    hc.setText(org.pixelgram.ui.PixelGramI18n.tr("Исчезающие фото и видео", "Self-Destructing Media"));
                } else if (position == activityHeaderRow) {
                    hc.setText(org.pixelgram.ui.PixelGramI18n.tr("Даты чтения и входа в сеть", "Read & Last-Seen Tracker"));
                } else if (position == dbHeaderRow) {
                    hc.setText(org.pixelgram.ui.PixelGramI18n.tr("База удалёнок (Экспорт / Импорт)", "Deleted DB Backup"));
                }
            } else if (type == TYPE_CHECK) {
                TextCheckCell tc = (TextCheckCell) holder.itemView;
                if (position == antiDeleteRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Анти-удаление сообщений", "Anti-Delete messages"), PixelGramConfig.antiDelete, true);
                } else if (position == revisionsRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("История изменений (редакции)", "Save edit revisions"), PixelGramConfig.saveMessageRevisions, true);
                } else if (position == saveSecretChatsRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Сохранять секретные чаты", "Anti-delete in secret chats"), PixelGramConfig.saveSecretChats, true);
                } else if (position == bypassNoForwardsRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Обход запрета пересылки", "Bypass copy/forward limits"), PixelGramConfig.bypassForwardProtection, true);
                } else if (position == showPeerIdRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Показывать Peer ID", "Show Peer ID"), PixelGramConfig.showPeerId, true);
                } else if (position == saveSecretMediaRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Сохранять таймерные медиа", "Capture TTL photos & videos"), PixelGramConfig.saveSecretMedia, true);
                } else if (position == keepSecretOnExpireRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Не стирать кэш по таймеру", "Keep media after expire"), PixelGramConfig.keepSecretMediaOnExpire, true);
                } else if (position == allowSecretScreenshotsRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Разрешить скриншоты TTL", "Allow TTL screenshots"), PixelGramConfig.allowSecretScreenshots, true);
                } else if (position == saveReadTimeRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Сохранять дату чтения", "Save message read date"), PixelGramConfig.saveReadHistoryTime, true);
                } else if (position == saveOnlineTimeRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Сохранять последний онлайн", "Save last seen"), PixelGramConfig.saveLastSeenHistory, true);
                }
            } else if (type == TYPE_SETTINGS) {
                TextSettingsCell sc = (TextSettingsCell) holder.itemView;
                if (position == antiDeleteMarkRow) {
                    String markVal;
                    if (PixelGramConfig.antiDeleteMark == 3) {
                        markVal = PixelGramConfig.antiDeleteCustomMark;
                    } else {
                        String[] marks = ru ? new String[]{"удалено", "🗑", "Нет"} : new String[]{"deleted", "🗑", "None"};
                        markVal = marks[Math.max(0, Math.min(2, PixelGramConfig.antiDeleteMark))];
                    }
                    sc.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Метка удалённых", "Deleted mark"), markVal, true);
                } else if (position == antiDeleteMarkColorRow) {
                    String[] colorNames = ru
                            ? new String[]{"По умолчанию", "Красный", "Оранжевый", "Зелёный", "Синий", "Фиолетовый", "Розовый"}
                            : new String[]{"Default", "Red", "Orange", "Green", "Blue", "Purple", "Pink"};
                    int[] colorVals = new int[]{0, 0xFFFF5252, 0xFFFF9800, 0xFF4CAF50, 0xFF448AFF, 0xFFAB47BC, 0xFFEC407A};
                    String colLabel = colorNames[0];
                    for (int i = 0; i < colorVals.length; i++) {
                        if (colorVals[i] == PixelGramConfig.antiDeleteMarkColor) {
                            colLabel = colorNames[i];
                            break;
                        }
                    }
                    sc.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Цвет метки удалённых", "Deleted mark color"), colLabel, true);
                } else if (position == spyExclusionsRow) {
                    sc.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Исключения чатов", "Excluded Chats"),
                            String.valueOf(PixelGramConfig.spyExcludedChats.size()), false);
                } else if (position == openSecretArchiveRow) {
                    sc.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Архив исчезающих медиа", "Secret Media Archive"),
                            dbStats[2] + (org.pixelgram.ui.PixelGramI18n.tr(" сохр.", " saved")), false);
                } else if (position == openActivityLogsRow) {
                    sc.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("История активности", "Activity History"),
                            org.pixelgram.ui.PixelGramI18n.tr("Открыть", "Open"), false);
                } else if (position == dbStatsRow) {
                    sc.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("База сообщений", "Message archive"), formatStatsText(ru), true);
                } else if (position == dbSnapshotsRow) {
                    sc.setText(org.pixelgram.ui.PixelGramI18n.tr("Снимки удалённых сообщений", "Deleted text snapshots"), true);
                } else if (position == dbAutoCleanRow) {
                    String val = PixelGramConfig.spyAutoCleanDays > 0
                            ? (PixelGramConfig.spyAutoCleanDays + (org.pixelgram.ui.PixelGramI18n.tr(" дн.", " d")))
                            : (org.pixelgram.ui.PixelGramI18n.tr("Выкл", "Off"));
                    sc.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Автоочистка базы", "Database auto-clean"), val, true);
                } else if (position == dbExportRow) {
                    sc.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Экспорт базы (.json)", "Export DB (.json)"), "JSON", true);
                } else if (position == dbImportRow) {
                    sc.setText(org.pixelgram.ui.PixelGramI18n.tr("Импорт базы из файла", "Import DB from file"), true);
                } else if (position == dbClearRow) {
                    sc.setText(org.pixelgram.ui.PixelGramI18n.tr("Очистить базу Шпиона", "Clear Spy Database"), false);
                }
            } else if (type == TYPE_INFO) {
                ((TextInfoPrivacyCell) holder.itemView).setText(org.pixelgram.ui.PixelGramI18n.tr("Исчезающие фото и видео автоматически расшифровываются в Архив при открытии или перед срабатыванием таймера. Базу удалённых сообщений можно переносить между устройствами в JSON.", "Disappearing photos and videos are automatically decrypted to Archive on view or before expiration. Anti-Delete history can be exported/imported as JSON."));
            }
        }
    }
}
