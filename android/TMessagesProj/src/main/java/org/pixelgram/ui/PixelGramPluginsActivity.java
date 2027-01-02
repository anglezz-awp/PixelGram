package org.pixelgram.ui;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.InputType;
import android.text.TextUtils;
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
import org.pixelgram.linkguard.LinkGuard;
import org.pixelgram.pixel.PixelHaptics;
import org.pixelgram.pixel.PixelMotion;
import org.pixelgram.pixel.PixelSoundEngine;
import org.pixelgram.plugins.PixelGramPluginEngine;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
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
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * PixelGram Plugin Manager:
 * Install custom .json / .pgplugin / .js plugins from storage or clipboard,
 * create & test command/regex/script plugins inline, and manage built-in scripts.
 */
public class PixelGramPluginsActivity extends BaseFragment {

    private static final int REQ_IMPORT_PLUGIN = 7201;
    private static final int REQ_EXPORT_PLUGINS = 7202;

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_PLUGIN_CHECK = 1;
    private static final int TYPE_SETTINGS = 2;
    private static final int TYPE_INFO = 3;
    private static final int TYPE_SPACER = 4;

    private RecyclerListView listView;
    private ListAdapter listAdapter;
    private final List<PixelGramPluginEngine.PluginEntry> plugins = new ArrayList<>();

    private int rowCount;
    private int lgHeaderRow;
    private int lgEnableRow;
    private int lgOpenSecurityRow;
    private int lgSpacerRow;

    private int actionsHeaderRow;
    private int exteraChannelRow;
    private int crashGuardRow;
    private int installFileRow;
    private int installTextRow;
    private int createPluginRow;
    private int testSandboxRow;
    private int exportPluginsRow;
    private int restoreDefaultsRow;
    private int actionsSpacerRow;

    private int listHeaderRow;
    private int pluginStartRow;
    private int pluginEndRow;
    private int infoRow;

    @Override
    public boolean onFragmentCreate() {
        super.onFragmentCreate();
        reloadPlugins();
        return true;
    }

    private void reloadPlugins() {
        plugins.clear();
        plugins.addAll(PixelGramPluginEngine.getPlugins());
        updateRows();
        if (listAdapter != null) {
            listAdapter.notifyDataSetChanged();
        }
    }

    private void updateRows() {
        rowCount = 0;
        lgHeaderRow = rowCount++;
        lgEnableRow = rowCount++;
        lgOpenSecurityRow = rowCount++;
        lgSpacerRow = rowCount++;

        actionsHeaderRow = rowCount++;
        exteraChannelRow = rowCount++;
        crashGuardRow = rowCount++;
        installFileRow = rowCount++;
        installTextRow = rowCount++;
        createPluginRow = rowCount++;
        testSandboxRow = rowCount++;
        exportPluginsRow = rowCount++;
        restoreDefaultsRow = rowCount++;
        actionsSpacerRow = rowCount++;

        listHeaderRow = rowCount++;
        pluginStartRow = rowCount;
        rowCount += plugins.size();
        pluginEndRow = rowCount;
        infoRow = rowCount++;
    }

    @Override
    public View createView(Context context) {
        boolean ru = PixelGramUiHelper.isRu();
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(org.pixelgram.ui.PixelGramI18n.tr("Плагины и Защита", "Plugins & Protection"));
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

        listView.setOnItemClickListener((view, position) -> onRowClick(view, position));
        listView.setOnItemLongClickListener((view, position) -> {
            if (position >= pluginStartRow && position < pluginEndRow) {
                PixelHaptics.click(view);
                showPluginDetailsDialog(plugins.get(position - pluginStartRow));
                return true;
            }
            Activity act = getParentActivity();
            if (act == null || act.isFinishing()) return false;
            String title = null;
            String desc = null;
            if (position == lgEnableRow || position == lgOpenSecurityRow) {
                title = org.pixelgram.ui.PixelGramI18n.tr("LinkGuard — защита ссылок", "LinkGuard Protection");
                desc = org.pixelgram.ui.PixelGramI18n.tr("Проверяет внешние ссылки перед открытием, раскрывает сокращатели и убирает трекеры.", "Inspects external links, expands short URLs and strips trackers.");
            } else if (position == exteraChannelRow) {
                title = org.pixelgram.ui.PixelGramI18n.tr("Канал плагинов ExteraGram", "ExteraGram Plugins Channel");
                desc = org.pixelgram.ui.PixelGramI18n.tr("Открывает Telegram-канал с готовыми .plugin файлами сообщества.", "Opens Telegram channel with community .plugin files.");
            } else if (position == crashGuardRow) {
                title = org.pixelgram.ui.PixelGramI18n.tr("Безопасный режим плагинов", "Plugin Safe Mode");
                desc = org.pixelgram.ui.PixelGramI18n.tr("Автоматически отключает проблемный плагин, если он вызвал сбой при запуске.", "Automatically disables a plugin if it causes a startup crash.");
            } else if (position == installFileRow || position == installTextRow) {
                title = org.pixelgram.ui.PixelGramI18n.tr("Установка плагина", "Install Plugin");
                desc = org.pixelgram.ui.PixelGramI18n.tr("Позволяет установить .plugin из файла на телефоне или из кода в буфере обмена.", "Installs a .plugin from file or clipboard.");
            } else if (position == createPluginRow || position == testSandboxRow) {
                title = org.pixelgram.ui.PixelGramI18n.tr("Конструктор и песочница", "Builder & Sandbox");
                desc = org.pixelgram.ui.PixelGramI18n.tr("Создание своего мини-плагина и безопасная проверка его команд.", "Create and test custom plugins safely.");
            } else if (position == exportPluginsRow || position == restoreDefaultsRow) {
                title = org.pixelgram.ui.PixelGramI18n.tr("Бэкап и сброс плагинов", "Export & Restore Plugins");
                desc = org.pixelgram.ui.PixelGramI18n.tr("Сохраняет список плагинов или восстанавливает встроенные плагины.", "Exports plugins list or restores built-in plugins.");
            }
            if (title == null) return false;
            PixelGramUiHelper.showCustomExplainDialog(act, title, desc, (c, after, l, t, rX, b, roles, p, tp, rect) -> {
                float midX = (l + rX) / 2f;
                float midY = (t + b) / 2f;
                p.setColor(after ? roles.primaryContainer : roles.surfaceContainerLowest);
                rect.set(l, t + AndroidUtilities.dp(8), rX, b - AndroidUtilities.dp(8));
                c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), p);
                tp.setTextSize(AndroidUtilities.dp(10.5f));
                tp.setColor(after ? roles.onPrimaryContainer : roles.onSurfaceVariant);
                if (position == crashGuardRow) {
                    c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("🛡 Сбой пойман ✓", "🛡 Safe Mode ✓")) : (org.pixelgram.ui.PixelGramI18n.tr("Краш цикл", "Crash loop")), midX, midY + AndroidUtilities.dp(4), tp);
                } else if (position == lgEnableRow || position == lgOpenSecurityRow) {
                    c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("🛡 Ссылка чиста ✓", "🛡 Link safe ✓")) : "scam.link/?utm=", midX, midY + AndroidUtilities.dp(4), tp);
                } else {
                    c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("🧩 Плагин активен", "🧩 Plugin active")) : (org.pixelgram.ui.PixelGramI18n.tr("Стандарт", "Default")), midX, midY + AndroidUtilities.dp(4), tp);
                }
            });
            return true;
        });

        return fragmentView;
    }

    @Override
    public void onResume() {
        super.onResume();
        reloadPlugins();
        if (PixelGramPluginEngine.consumeSafeModeTriggered()) {
            boolean ru = PixelGramUiHelper.isRu();
            BulletinFactory.of(this).createSimpleBulletin(R.raw.info,
                    org.pixelgram.ui.PixelGramI18n.tr("Безопасный режим: плагины отключены после сбоя", "Safe Mode: plugins disabled after crash")).show();
        }
    }

    private void onRowClick(View view, int position) {
        boolean ru = PixelGramUiHelper.isRu();
        if (position == lgEnableRow) {
            PixelGramConfig.linkGuardEnabled = !PixelGramConfig.linkGuardEnabled;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.linkGuardEnabled);
            String lgStatus = PixelGramConfig.linkGuardEnabled ? "ON" : "OFF";
            if (PixelGramConfig.linkGuardDbEntries > 0) {
                lgStatus += " • " + (PixelGramConfig.linkGuardDbEntries / 1000) + "k";
            }
            PixelGramUiHelper.updateSettingsValueAt(listView, lgOpenSecurityRow,
                    org.pixelgram.ui.PixelGramI18n.tr("Браузер и защита (LinkGuard)", "Browser & Protection (LinkGuard)"),
                    lgStatus, false);
        } else if (position == lgOpenSecurityRow) {
            PixelGramUiHelper.tapFeedback(view);
            presentFragment(new PixelGramSecurityActivity());
        } else if (position == exteraChannelRow) {
            android.app.Activity act = getParentActivity();
            if (act == null || act.isFinishing()) return;
            PixelHaptics.tick(view);
            org.telegram.messenger.browser.Browser.openUrl(act, "https://t.me/exteraPlugins");
        } else if (position == crashGuardRow) {
            boolean next = !PixelGramPluginEngine.isCrashGuardEnabled();
            PixelGramPluginEngine.setCrashGuardEnabled(next);
            PixelGramUiHelper.animateSwitch(view, next);
        } else if (position == installFileRow) {
            PixelGramUiHelper.tapFeedback(view);
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            try {
                startActivityForResult(intent, REQ_IMPORT_PLUGIN);
            } catch (Throwable e) {
                FileLog.e(e);
                BulletinFactory.of(this).createErrorBulletin(
                        org.pixelgram.ui.PixelGramI18n.tr("Не удалось открыть выбор файла", "Cannot open file picker")).show();
            }
        } else if (position == installTextRow) {
            String sample = "// @name Pixel Tag\n// @command .tag\n// @description Подпись Pixel\n$text + \" ✨ [Pixel]\"";
            PixelGramUiHelper.showInputDialog(getParentActivity(),
                    org.pixelgram.ui.PixelGramI18n.tr("Установить плагин (JSON / JS)", "Install Plugin (JSON / JS)"),
                    sample, "",
                    InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE,
                    raw -> {
                        int count = PixelGramPluginEngine.importFromSource(raw);
                        if (count > 0) {
                            PixelHaptics.success();
                            PixelSoundEngine.playSuccess();
                            reloadPlugins();
                            BulletinFactory.of(this).createSimpleBulletin(R.raw.ic_download,
                                    ru ? "Установлено плагинов: " + count : "Installed plugins: " + count).show();
                        } else {
                            PixelHaptics.warning();
                            BulletinFactory.of(this).createSimpleBulletin(R.raw.error,
                                    org.pixelgram.ui.PixelGramI18n.tr("Не удалось распознать плагин", "Could not parse plugin")).show();
                        }
                    });
        } else if (position == createPluginRow) {
            showCreateOrEditDialog(null);
        } else if (position == testSandboxRow) {
            showSandboxTestDialog();
        } else if (position == exportPluginsRow) {
            PixelGramUiHelper.tapFeedback(view);
            String stamp = new SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(new Date());
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("application/json");
            intent.putExtra(Intent.EXTRA_TITLE, "pixelgram_plugins_" + stamp + ".json");
            try {
                startActivityForResult(intent, REQ_EXPORT_PLUGINS);
            } catch (Throwable e) {
                AndroidUtilities.addToClipboard(PixelGramPluginEngine.exportAllJson());
                BulletinFactory.of(this).createSimpleBulletin(R.raw.copy,
                        org.pixelgram.ui.PixelGramI18n.tr("Плагины скопированы в буфер", "Plugins copied to clipboard")).show();
            }
        } else if (position == restoreDefaultsRow) {
            PixelGramPluginEngine.installDefaults(true);
            PixelHaptics.success();
            PixelSoundEngine.playSuccess();
            reloadPlugins();
            BulletinFactory.of(this).createSimpleBulletin(R.raw.done,
                    org.pixelgram.ui.PixelGramI18n.tr("Пример плагина добавлен", "Sample plugin added")).show();
        } else if (position >= pluginStartRow && position < pluginEndRow) {
            PixelGramPluginEngine.PluginEntry entry = plugins.get(position - pluginStartRow);
            entry.enabled = !entry.enabled;
            PixelGramPluginEngine.setEnabled(entry.id, entry.enabled);
            PixelGramUiHelper.animateSwitch(view, entry.enabled);
        }
    }

    private void showPluginDetailsDialog(PixelGramPluginEngine.PluginEntry entry) {
        Activity act = getParentActivity();
        if (act == null || act.isFinishing()) return;
        boolean ru = PixelGramUiHelper.isRu();
        StringBuilder msg = new StringBuilder();
        msg.append(org.pixelgram.ui.PixelGramI18n.tr("Автор: ", "Author: ")).append(entry.author)
                .append("  •  v").append(entry.version).append("\n")
                .append(org.pixelgram.ui.PixelGramI18n.tr("Тип: ", "Type: ")).append(entry.type).append("\n");
        if (!TextUtils.isEmpty(entry.match)) {
            msg.append(org.pixelgram.ui.PixelGramI18n.tr("Триггер: ", "Trigger: ")).append(entry.match).append("\n");
        }
        if (!TextUtils.isEmpty(entry.description)) {
            msg.append("\n").append(entry.description).append("\n");
        }
        if (!TextUtils.isEmpty(entry.script)) {
            msg.append("\nScript:\n").append(entry.script);
        }

        if ("scam_base_writer".equals(entry.id)) {
            int cnt = org.pixelgram.plugins.ScamBaseController.getIdsCount();
            long lastMs = org.pixelgram.plugins.ScamBaseController.getLastUpdateMs();
            String lastStr = lastMs > 0
                    ? new java.text.SimpleDateFormat("dd.MM.yyyy HH:mm", java.util.Locale.getDefault()).format(new java.util.Date(lastMs))
                    : (org.pixelgram.ui.PixelGramI18n.tr("ещё не обновлялась", "never"));
            msg.append("\n\n").append(org.pixelgram.ui.PixelGramI18n.tr("ID в базе: ", "IDs in DB: ")).append(cnt)
                    .append("\n").append(org.pixelgram.ui.PixelGramI18n.tr("Обновлено: ", "Updated: ")).append(lastStr);
        }

        AlertDialog.Builder b = new AlertDialog.Builder(act)
                .setTitle(entry.name)
                .setMessage(msg.toString().trim());

        if ("scam_base_writer".equals(entry.id)) {
            b.setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Экспорт JSON", "Export JSON"), (d, w) -> {
                AndroidUtilities.addToClipboard(entry.toJson().toString());
                BulletinFactory.of(this).createSimpleBulletin(R.raw.copy,
                        org.pixelgram.ui.PixelGramI18n.tr("JSON плагина скопирован", "Plugin JSON copied")).show();
            });
            b.setNeutralButton(org.pixelgram.ui.PixelGramI18n.tr("Обновить базу GiD", "Refresh GiD DB"), (d, w) -> {
                PixelHaptics.tick(listView);
                BulletinFactory.of(this).createSimpleBulletin(R.raw.ic_download,
                        org.pixelgram.ui.PixelGramI18n.tr("Обновление @GID_ScamBase...", "Refreshing @GID_ScamBase...")).show();
                org.pixelgram.plugins.ScamBaseController.refreshAsync(currentAccount, () -> {
                    if (fragmentView == null || getParentActivity() == null) return;
                    int cnt = org.pixelgram.plugins.ScamBaseController.getIdsCount();
                    BulletinFactory.of(this).createSimpleBulletin(R.raw.info,
                            ru ? ("База GiD обновлена: " + cnt + " ID") : ("GiD DB updated: " + cnt + " IDs")).show();
                });
            });
            b.setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Закрыть", "Close"), null);
        } else {
            b.setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Закрыть", "Close"), null);
            b.setNeutralButton(org.pixelgram.ui.PixelGramI18n.tr("Экспорт JSON", "Copy JSON"), (d, w) -> {
                AndroidUtilities.addToClipboard(entry.toJson().toString());
                BulletinFactory.of(this).createSimpleBulletin(R.raw.copy,
                        org.pixelgram.ui.PixelGramI18n.tr("JSON плагина скопирован", "Plugin JSON copied")).show();
            });
            if (!entry.builtIn) {
                b.setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Удалить", "Delete"), (d, w) -> {
                    PixelHaptics.warning();
                    PixelGramPluginEngine.removePlugin(entry.id);
                    reloadPlugins();
                });
            }
        }
        b.show();
    }

    private void showCreateOrEditDialog(PixelGramPluginEngine.PluginEntry existing) {
        Activity act = getParentActivity();
        if (act == null || act.isFinishing()) return;
        boolean ru = PixelGramUiHelper.isRu();
        PixelGramUiHelper.tapFeedback(null);

        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(8), AndroidUtilities.dp(20), AndroidUtilities.dp(4));

        EditText nameEt = new EditText(act);
        nameEt.setHint(org.pixelgram.ui.PixelGramI18n.tr("Название (напр. Моя команда)", "Plugin Name"));
        nameEt.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        box.addView(nameEt);

        EditText triggerEt = new EditText(act);
        triggerEt.setHint(org.pixelgram.ui.PixelGramI18n.tr("Команда или RegEx (напр. .hi)", "Command or RegEx (e.g. .hi)"));
        triggerEt.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        box.addView(triggerEt);

        EditText scriptEt = new EditText(act);
        scriptEt.setHint(org.pixelgram.ui.PixelGramI18n.tr("Шаблон / JS (напр. $text + \" 🔥\" или text.toUpperCase())", "Template / JS (e.g. $text + \" 🔥\" or text.toUpperCase())"));
        scriptEt.setSingleLine(false);
        scriptEt.setMaxLines(5);
        scriptEt.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        box.addView(scriptEt);

        if (existing != null) {
            nameEt.setText(existing.name);
            triggerEt.setText(existing.match);
            scriptEt.setText(existing.script);
        }

        new AlertDialog.Builder(act)
                .setTitle(org.pixelgram.ui.PixelGramI18n.tr("Создать свой плагин", "Create Custom Plugin"))
                .setView(box)
                .setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Сохранить", "Save"), (d, w) -> {
                    String name = nameEt.getText().toString().trim();
                    String trig = triggerEt.getText().toString().trim();
                    String scr = scriptEt.getText().toString().trim();
                    if (name.isEmpty()) name = "Custom Plugin";
                    if (scr.isEmpty()) return;

                    PixelGramPluginEngine.PluginEntry e = existing != null ? existing : new PixelGramPluginEngine.PluginEntry();
                    if (existing == null) {
                        e.id = "usr_" + System.currentTimeMillis();
                        e.author = "You";
                        e.version = "1.0";
                        e.installedAt = System.currentTimeMillis();
                    }
                    e.name = name;
                    e.match = trig;
                    e.script = scr;
                    e.enabled = true;
                    e.builtIn = false;
                    e.type = trig.startsWith(".") ? PixelGramPluginEngine.TYPE_COMMAND
                            : (scr.contains("text.") ? PixelGramPluginEngine.TYPE_SCRIPT : PixelGramPluginEngine.TYPE_REPLACE);
                    e.description = ru ? "Пользовательский плагин (" + trig + ")" : "User plugin (" + trig + ")";
                    PixelGramPluginEngine.upsertPlugin(e);
                    PixelHaptics.success();
                    PixelSoundEngine.playSuccess();
                    reloadPlugins();
                })
                .setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Отмена", "Cancel"), null)
                .show();
    }

    private void showSandboxTestDialog() {
        boolean ru = PixelGramUiHelper.isRu();
        PixelGramUiHelper.showInputDialog(getParentActivity(),
                org.pixelgram.ui.PixelGramI18n.tr("Тест плагинов (песочница)", "Test Plugins Sandbox"),
                ".shrug Привет", ".calc 256*4",
                InputType.TYPE_CLASS_TEXT,
                input -> {
                    Activity act = getParentActivity();
                    if (act == null || act.isFinishing()) return;
                    String output = PixelGramPluginEngine.processOutgoingText(input);
                    new AlertDialog.Builder(act)
                            .setTitle(org.pixelgram.ui.PixelGramI18n.tr("Результат", "Result"))
                            .setMessage((org.pixelgram.ui.PixelGramI18n.tr("Вход: ", "Input: ")) + input + "\n\n" + (org.pixelgram.ui.PixelGramI18n.tr("Выход: ", "Output: ")) + output)
                            .setPositiveButton("OK", null)
                            .setNeutralButton(org.pixelgram.ui.PixelGramI18n.tr("Копировать", "Copy"), (d, w) -> AndroidUtilities.addToClipboard(output))
                            .show();
                });
    }

    @Override
    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null || getParentActivity() == null) {
            return;
        }
        Uri uri = data.getData();
        boolean ru = PixelGramUiHelper.isRu();
        if (requestCode == REQ_IMPORT_PLUGIN) {
            final android.content.ContentResolver cr = getParentActivity().getContentResolver();
            org.telegram.messenger.Utilities.globalQueue.postRunnable(() -> {
                StringBuilder sb = new StringBuilder();
                boolean ok = false;
                boolean tooLarge = false;
                final int maxChars = 2 * 1024 * 1024;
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
                            ok = !tooLarge;
                        }
                    }
                } catch (Throwable e) {
                    FileLog.e(e);
                }
                final boolean readOk = ok;
                final boolean overLimit = tooLarge;
                final int count = readOk ? PixelGramPluginEngine.importFromSource(sb.toString()) : 0;
                org.telegram.messenger.AndroidUtilities.runOnUIThread(() -> {
                    if (fragmentView == null || getParentActivity() == null) return;
                    if (count > 0) {
                        PixelHaptics.success();
                        PixelSoundEngine.playSuccess();
                        reloadPlugins();
                        BulletinFactory.of(this).createSimpleBulletin(R.raw.ic_download,
                                ru ? "Плагин установлен (" + count + ")" : "Plugin installed (" + count + ")").show();
                    } else {
                        PixelHaptics.warning();
                        BulletinFactory.of(this).createSimpleBulletin(R.raw.error,
                                overLimit ? (org.pixelgram.ui.PixelGramI18n.tr("Файл слишком большой (макс. 2 МБ)", "File too large (max 2 MB)"))
                                        : (org.pixelgram.ui.PixelGramI18n.tr("Неверный формат файла плагина", "Invalid plugin file format"))).show();
                    }
                });
            });
        } else if (requestCode == REQ_EXPORT_PLUGINS) {
            final android.content.ContentResolver cr = getParentActivity().getContentResolver();
            final byte[] bytes = PixelGramPluginEngine.exportAllJson().getBytes(StandardCharsets.UTF_8);
            org.telegram.messenger.Utilities.globalQueue.postRunnable(() -> {
                boolean ok = false;
                try (OutputStream os = cr.openOutputStream(uri)) {
                    if (os != null) {
                        os.write(bytes);
                        os.flush();
                        ok = true;
                    }
                } catch (Throwable e) {
                    FileLog.e(e);
                }
                final boolean finalOk = ok;
                org.telegram.messenger.AndroidUtilities.runOnUIThread(() -> {
                    if (fragmentView == null || getParentActivity() == null) return;
                    if (finalOk) {
                        PixelHaptics.success();
                        PixelSoundEngine.playSuccess();
                    }
                    BulletinFactory.of(this).createSimpleBulletin(
                            finalOk ? R.raw.ic_download : R.raw.error,
                            finalOk ? (org.pixelgram.ui.PixelGramI18n.tr("Плагины экспортированы", "Plugins exported"))
                                    : (org.pixelgram.ui.PixelGramI18n.tr("Ошибка экспорта плагинов", "Plugin export failed"))).show();
                });
            });
        }
    }

    private boolean isFirstInCard(int position) {
        return position == lgHeaderRow || position == actionsHeaderRow || position == listHeaderRow;
    }

    private boolean isLastInCard(int position) {
        return position == lgOpenSecurityRow || position == restoreDefaultsRow
                || (pluginEndRow > listHeaderRow + 1 ? position == (pluginEndRow - 1) : position == listHeaderRow);
    }

    private class ListAdapter extends RecyclerListView.SelectionAdapter {
        private final Context mContext;

        ListAdapter(Context context) {
            mContext = context;
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            int t = holder.getItemViewType();
            return t == TYPE_SETTINGS || t == TYPE_PLUGIN_CHECK;
        }

        @Override
        public int getItemCount() {
            return rowCount;
        }

        @Override
        public int getItemViewType(int position) {
            if (position == lgHeaderRow || position == actionsHeaderRow || position == listHeaderRow) return TYPE_HEADER;
            if (position == lgSpacerRow || position == actionsSpacerRow) return TYPE_SPACER;
            if (position == infoRow) return TYPE_INFO;
            if (position == lgEnableRow || position == crashGuardRow || (position >= pluginStartRow && position < pluginEndRow)) return TYPE_PLUGIN_CHECK;
            return TYPE_SETTINGS;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v;
            switch (viewType) {
                case TYPE_HEADER:
                    v = new HeaderCell(mContext);
                    break;
                case TYPE_PLUGIN_CHECK:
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
            int t = holder.getItemViewType();
            boolean ru = PixelGramUiHelper.isRu();
            if (t == TYPE_SPACER) return;
            if (t != TYPE_INFO) {
                PixelGramUiHelper.styleCardItem(holder.itemView, isFirstInCard(position), isLastInCard(position));
            }
            if (t == TYPE_HEADER) {
                HeaderCell hc = (HeaderCell) holder.itemView;
                if (position == lgHeaderRow) {
                    hc.setText(org.pixelgram.ui.PixelGramI18n.tr("LinkGuard и защита", "LinkGuard & Security"));
                } else {
                    hc.setText(position == actionsHeaderRow
                            ? (org.pixelgram.ui.PixelGramI18n.tr("Установка и создание", "Install & Author"))
                            : (ru ? "Установленные плагины (" + plugins.size() + ")" : "Installed Plugins (" + plugins.size() + ")"));
                }
            } else if (t == TYPE_SETTINGS) {
                TextSettingsCell sc = (TextSettingsCell) holder.itemView;
                if (position == lgOpenSecurityRow) {
                    String status = (PixelGramConfig.linkGuardEnabled ? "ON" : "OFF");
                    if (PixelGramConfig.linkGuardDbEntries > 0) {
                        status += " • " + (PixelGramConfig.linkGuardDbEntries / 1000) + "k";
                    }
                    sc.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Браузер и защита (LinkGuard)", "Browser & Protection (LinkGuard)"), status, false);
                } else if (position == exteraChannelRow) {
                    sc.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Канал плагинов exteraGram", "exteraGram Plugins Channel"), "@exteraPlugins", true);
                } else if (position == installFileRow) {
                    sc.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Установить плагин из файла", "Install plugin from file"), ".json / .js", true);
                } else if (position == installTextRow) {
                    sc.setText(org.pixelgram.ui.PixelGramI18n.tr("Вставить код плагина (JSON / JS)", "Paste plugin code (JSON / JS)"), true);
                } else if (position == createPluginRow) {
                    sc.setText(org.pixelgram.ui.PixelGramI18n.tr("Создать свой плагин-команду", "Create custom command plugin"), true);
                } else if (position == testSandboxRow) {
                    sc.setText(org.pixelgram.ui.PixelGramI18n.tr("Протестировать плагины", "Test plugins sandbox"), true);
                } else if (position == exportPluginsRow) {
                    sc.setText(org.pixelgram.ui.PixelGramI18n.tr("Экспортировать все плагины (.json)", "Export all plugins (.json)"), true);
                } else if (position == restoreDefaultsRow) {
                    sc.setText(org.pixelgram.ui.PixelGramI18n.tr("Добавить пример плагина (.shrug)", "Add sample plugin (.shrug)"), false);
                }
            } else if (t == TYPE_PLUGIN_CHECK) {
                TextCheckCell tc = (TextCheckCell) holder.itemView;
                if (position == lgEnableRow) {
                    tc.setTextAndValueAndCheck(
                            org.pixelgram.ui.PixelGramI18n.tr("LinkGuard: защита ссылок", "LinkGuard: Link Protection"),
                            org.pixelgram.ui.PixelGramI18n.tr("Проверка фишинга, трекеров и редиректов", "Checks phishing, trackers and redirects"),
                            PixelGramConfig.linkGuardEnabled, true, true);
                } else if (position == crashGuardRow) {
                    tc.setTextAndValueAndCheck(
                            org.pixelgram.ui.PixelGramI18n.tr("Безопасный режим (анти-краш)", "Safe Mode (Crash Guard)"),
                            org.pixelgram.ui.PixelGramI18n.tr("Отключает плагины при повторных сбоях", "Auto-disables plugins on crash loop"),
                            PixelGramPluginEngine.isCrashGuardEnabled(), true, true);
                } else {
                    PixelGramPluginEngine.PluginEntry e = plugins.get(position - pluginStartRow);
                    String sub = !TextUtils.isEmpty(e.description) ? e.description : (e.type + " • " + e.match);
                    tc.setTextAndValueAndCheck(e.name, sub, e.enabled, true, position < pluginEndRow - 1);
                }
            } else if (t == TYPE_INFO) {
                ((TextInfoPrivacyCell) holder.itemView).setText(org.pixelgram.ui.PixelGramI18n.tr("Примечание: не все плагины из сторонних каналов (@exteraPlugins) могут работать корректно. Долгое нажатие на плагин открывает детали, экспорт JSON и удаление.", "Note: not all plugins from external channels (@exteraPlugins) may work properly. Long-press a plugin to inspect, copy JSON, or delete."));
            }
        }
    }
}
