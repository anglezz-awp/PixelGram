package org.pixelgram.ui;

import android.app.Activity;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.core.content.FileProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.pixelgram.PixelGramConfig;
import org.pixelgram.pixel.PixelHaptics;
import org.pixelgram.pixel.PixelMotion;
import org.pixelgram.pixel.PixelSoundEngine;
import org.pixelgram.proxy.WsProxyServer;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.HeaderCell;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * PixelGram Configs & Reset subscreen.
 */
public class PixelGramConfigsActivity extends BaseFragment {

    private static final int REQ_EXPORT = 7401;
    private static final int REQ_IMPORT = 7402;

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_SETTINGS = 1;
    private static final int TYPE_INFO = 2;

    private RecyclerListView listView;
    private ListAdapter listAdapter;

    private int headerRow;
    private int exportFileRow;
    private int shareTextRow;
    private int importFileRow;
    private int importTextRow;
    private int resetRow;
    private int infoRow;
    private int rowCount;

    @Override
    public boolean onFragmentCreate() {
        super.onFragmentCreate();
        rowCount = 0;
        headerRow = rowCount++;
        exportFileRow = rowCount++;
        shareTextRow = rowCount++;
        importFileRow = rowCount++;
        importTextRow = rowCount++;
        resetRow = rowCount++;
        infoRow = rowCount++;
        return true;
    }

    @Override
    public View createView(Context context) {
        boolean ru = PixelGramUiHelper.isRu();
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(org.pixelgram.ui.PixelGramI18n.tr("Конфиги настроек", "Settings Configs"));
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
            showConfigInfo(pos);
            return true;
        });
        return fragmentView;
    }

    private void showConfigInfo(int pos) {
        android.app.Activity act = getParentActivity();
        if (act == null || act.isFinishing()) return;
        boolean ru = PixelGramUiHelper.isRu();
        String title = null, desc = null;
        if (pos == exportFileRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Экспорт в файл (.json)", "Export to file (.json)");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Сохраняет все настройки PixelGram (темы, цвета, прокси, призрак, шпион) в JSON-файл на устройстве.", "Saves all PixelGram settings to a JSON file.");
        } else if (pos == shareTextRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Поделиться конфигом (.json)", "Share config (.json)");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Сохраняет настройки во временный файл pixelgram_config_ГГГГММДД_ЧЧмм.json и отправляет его как файл (не обрезается в Telegram).", "Shares full settings as a timestamped .json file attachment.");
        } else if (pos == importFileRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Импорт из файла", "Import from file");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Загружает и применяет настройки PixelGram из ранее сохранённого JSON-файла.", "Imports PixelGram settings from a JSON file.");
        } else if (pos == importTextRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Импорт из буфера", "Import from clipboard");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Читает JSON-конфиг из буфера обмена и сразу применяет настройки.", "Imports JSON config from clipboard.");
        } else if (pos == resetRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Сбросить настройки", "Reset settings");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Возвращает все параметры PixelGram к заводским значениям по умолчанию.", "Resets all PixelGram settings to defaults.");
        }
        if (title == null) return;
        PixelGramUiHelper.showCustomExplainDialog(act, title, desc, (c, after, l, t, rX, b, roles, p, tp, rect) -> {
            float midX = (l + rX) / 2f;
            float midY = (t + b) / 2f;
            p.setColor(after ? roles.primaryContainer : roles.surfaceContainerLowest);
            rect.set(l, t + AndroidUtilities.dp(8), rX, b - AndroidUtilities.dp(8));
            c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), p);
            tp.setTextSize(AndroidUtilities.dp(10.5f));
            tp.setColor(after ? roles.onPrimaryContainer : roles.onSurfaceVariant);
            if (pos == exportFileRow) {
                c.drawText(after ? "pixelgram.json ↑" : (org.pixelgram.ui.PixelGramI18n.tr("Настройки", "Settings")), midX, midY + AndroidUtilities.dp(4), tp);
            } else if (pos == shareTextRow) {
                c.drawText(after ? "config.json ↗" : (org.pixelgram.ui.PixelGramI18n.tr("Настройки", "Settings")), midX, midY + AndroidUtilities.dp(4), tp);
            } else if (pos == importFileRow) {
                c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("Применено ✓", "Applied ✓")) : "pixelgram.json ↓", midX, midY + AndroidUtilities.dp(4), tp);
            } else if (pos == importTextRow) {
                c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("Применено ✓", "Applied ✓")) : "📋 → { json }", midX, midY + AndroidUtilities.dp(4), tp);
            } else {
                c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("↺ Заводские", "↺ Defaults")) : (org.pixelgram.ui.PixelGramI18n.tr("Кастомные", "Custom")), midX, midY + AndroidUtilities.dp(4), tp);
            }
        });
    }

    private void onRowClick(View view, int position) {
        boolean ru = PixelGramUiHelper.isRu();
        if (position == exportFileRow) {
            PixelGramUiHelper.tapFeedback(view);
            String stamp = new SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(new Date());
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("application/json");
            intent.putExtra(Intent.EXTRA_TITLE, "pixelgram_config_" + stamp + ".json");
            try {
                startActivityForResult(intent, REQ_EXPORT);
            } catch (Throwable e) {
                AndroidUtilities.addToClipboard(PixelGramConfig.exportConfigJson());
                BulletinFactory.of(this).createSimpleBulletin(R.raw.copy,
                        org.pixelgram.ui.PixelGramI18n.tr("Конфиг скопирован в буфер", "Config copied to clipboard")).show();
            }
        } else if (position == shareTextRow) {
            Activity act = getParentActivity();
            if (act == null || act.isFinishing()) return;
            PixelGramUiHelper.tapFeedback(view);
            final String json = PixelGramConfig.exportConfigJson();
            final String fileName = "pixelgram_config_" + new SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(new Date()) + ".json";
            Utilities.globalQueue.postRunnable(() -> {
                File shareFile = null;
                try {
                    File dir = new File(act.getFilesDir(), "cache/configs");
                    if (!dir.exists() && !dir.mkdirs()) {
                        File ext = act.getExternalFilesDir(null);
                        if (ext != null) {
                            dir = new File(ext, "configs");
                            dir.mkdirs();
                        }
                    }
                    if (dir.isDirectory()) {
                        File[] old = dir.listFiles();
                        if (old != null) {
                            for (File f : old) {
                                if (f != null && f.isFile() && f.getName().startsWith("pixelgram_config_")) {
                                    //noinspection ResultOfMethodCallIgnored
                                    f.delete();
                                }
                            }
                        }
                        File dst = new File(dir, fileName);
                        try (FileOutputStream fos = new FileOutputStream(dst)) {
                            fos.write(json.getBytes(StandardCharsets.UTF_8));
                            fos.flush();
                        }
                        shareFile = dst;
                    }
                } catch (Throwable e) {
                    FileLog.e(e);
                }
                final File finalFile = shareFile;
                AndroidUtilities.runOnUIThread(() -> {
                    Activity cur = getParentActivity();
                    if (cur == null || cur.isFinishing()) return;
                    try {
                        if (finalFile != null && finalFile.isFile()) {
                            Uri uri = FileProvider.getUriForFile(cur, ApplicationLoader.getApplicationId() + ".provider", finalFile);
                            Intent share = new Intent(Intent.ACTION_SEND);
                            share.setType("application/json");
                            share.putExtra(Intent.EXTRA_STREAM, uri);
                            share.setClipData(ClipData.newRawUri(fileName, uri));
                            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            cur.startActivity(Intent.createChooser(share, org.pixelgram.ui.PixelGramI18n.tr("Поделиться конфигом PixelGram", "Share PixelGram Config")));
                            return;
                        }
                    } catch (Throwable e) {
                        FileLog.e(e);
                    }
                    AndroidUtilities.addToClipboard(json);
                    BulletinFactory.of(this).createSimpleBulletin(R.raw.copy,
                            org.pixelgram.ui.PixelGramI18n.tr("Конфиг скопирован в буфер", "Config copied to clipboard")).show();
                });
            });
        } else if (position == importFileRow) {
            PixelGramUiHelper.tapFeedback(view);
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            startActivityForResult(intent, REQ_IMPORT);
        } else if (position == importTextRow) {
            PixelGramUiHelper.showInputDialog(getParentActivity(),
                    org.pixelgram.ui.PixelGramI18n.tr("Импорт конфига из JSON", "Import Config JSON"),
                    "{ \"format\": \"pixelgram-config\", ... }", "",
                    InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE,
                    this::applyImportedConfig);
        } else if (position == resetRow) {
            if (getParentActivity() == null || getParentActivity().isFinishing()) return;
            PixelHaptics.warning();
            new AlertDialog.Builder(getParentActivity())
                    .setTitle(org.pixelgram.ui.PixelGramI18n.tr("Сбросить настройки PixelGram?", "Reset PixelGram Settings?"))
                    .setMessage(org.pixelgram.ui.PixelGramI18n.tr("Все визуальные, прокси и приватные параметры вернутся к стандартным.", "All visual, proxy, and privacy settings will be restored to defaults."))
                    .setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Сбросить", "Reset"), (d, w) -> {
                        PixelGramConfig.resetToDefaults();
                        Utilities.globalQueue.postRunnable(() -> {
                            if (PixelGramConfig.wsProxyEnabled) WsProxyServer.restart();
                            else WsProxyServer.stop();
                        });
                        PixelHaptics.success();
                        PixelSoundEngine.playSuccess();
                        Theme.refreshThemeColors();
                        PixelGramUiHelper.applyActionBarAndCanvas(actionBar, fragmentView);
                        if (listAdapter != null) listAdapter.notifyDataSetChanged();
                        BulletinFactory.of(this).createSimpleBulletin(R.raw.done,
                                org.pixelgram.ui.PixelGramI18n.tr("Настройки сброшены", "Settings reset to defaults")).show();
                    })
                    .setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Отмена", "Cancel"), null)
                    .show();
        }
    }

    private void applyImportedConfig(String json) {
        boolean ru = PixelGramUiHelper.isRu();
        Activity act = getParentActivity();
        if (fragmentView == null || act == null) {
            return;
        }
        if (json == null || json.trim().isEmpty()) {
            PixelHaptics.warning();
            BulletinFactory.of(this).createSimpleBulletin(R.raw.error,
                    org.pixelgram.ui.PixelGramI18n.tr("Файл пуст или слишком большой (макс. 2 МБ)", "File is empty or too large (max 2 MB)")).show();
            return;
        }
        java.util.List<String> riskyChanges = new java.util.ArrayList<>();
        try {
            org.json.JSONObject root = new org.json.JSONObject(json);
            if (!"pixelgram-config".equals(root.optString("format"))) {
                PixelHaptics.warning();
                BulletinFactory.of(this).createSimpleBulletin(R.raw.error,
                        org.pixelgram.ui.PixelGramI18n.tr("Неверный формат конфига", "Invalid config format")).show();
                return;
            }
            org.json.JSONObject proxy = root.optJSONObject("proxy");
            if (proxy != null) {
                if (proxy.has("wsProxyDisableTls") && proxy.optBoolean("wsProxyDisableTls", PixelGramConfig.wsProxyDisableTls) && !PixelGramConfig.wsProxyDisableTls) {
                    riskyChanges.add(org.pixelgram.ui.PixelGramI18n.tr("• Отключение TLS для WS-Proxy (ws://)", "• Disable TLS for WS-Proxy (ws://)"));
                }
                if (proxy.has("wsProxyCustomDomain")) {
                    String dom = proxy.optString("wsProxyCustomDomain", "").trim();
                    if (!dom.isEmpty() && !dom.equals(PixelGramConfig.wsProxyCustomDomain)) {
                        riskyChanges.add(ru ? ("• Свой домен WS-Proxy: " + dom) : ("• Custom WS-Proxy domain: " + dom));
                    }
                }
            }
            org.json.JSONObject spy = root.optJSONObject("spy");
            if (spy != null) {
                if (spy.optBoolean("allowSecretScreenshots", PixelGramConfig.allowSecretScreenshots) && !PixelGramConfig.allowSecretScreenshots) {
                    riskyChanges.add(org.pixelgram.ui.PixelGramI18n.tr("• Разрешить скриншоты в секретных чатах", "• Allow screenshots in secret chats"));
                }
                if (spy.optBoolean("saveSecretMedia", PixelGramConfig.saveSecretMedia) && !PixelGramConfig.saveSecretMedia) {
                    riskyChanges.add(org.pixelgram.ui.PixelGramI18n.tr("• Сохранять TTL/секретные медиа", "• Save TTL/secret media"));
                }
                if (spy.optBoolean("saveSecretChats", PixelGramConfig.saveSecretChats) && !PixelGramConfig.saveSecretChats) {
                    riskyChanges.add(org.pixelgram.ui.PixelGramI18n.tr("• Сохранять секретные чаты", "• Save secret chats"));
                }
            }
            org.json.JSONObject lg = root.optJSONObject("linkGuard");
            if (lg != null) {
                if (lg.has("enabled") && !lg.optBoolean("enabled", true) && PixelGramConfig.linkGuardEnabled) {
                    riskyChanges.add(org.pixelgram.ui.PixelGramI18n.tr("• Отключение защиты LinkGuard", "• Disable LinkGuard protection"));
                }
                if (lg.has("browserBlockDangerousRedirects") && !lg.optBoolean("browserBlockDangerousRedirects", true) && PixelGramConfig.browserBlockDangerousRedirects) {
                    riskyChanges.add(org.pixelgram.ui.PixelGramI18n.tr("• Отключение блокировки опасных редиректов", "• Disable dangerous redirect blocking"));
                }
                if (lg.has("whitelist") && lg.optJSONArray("whitelist") != null && lg.optJSONArray("whitelist").length() > 0) {
                    riskyChanges.add(ru
                            ? ("• Замена белого списка LinkGuard (" + lg.optJSONArray("whitelist").length() + " дом.)")
                            : ("• Replace LinkGuard whitelist (" + lg.optJSONArray("whitelist").length() + " domains)"));
                }
            }
        } catch (Throwable e) {
            PixelHaptics.warning();
            BulletinFactory.of(this).createSimpleBulletin(R.raw.error,
                    org.pixelgram.ui.PixelGramI18n.tr("Неверный формат конфига", "Invalid config format")).show();
            return;
        }
        if (!riskyChanges.isEmpty()) {
            StringBuilder msg = new StringBuilder(org.pixelgram.ui.PixelGramI18n.tr("Конфиг меняет чувствительные параметры безопасности:\n\n", "This config changes sensitive security settings:\n\n"));
            for (String s : riskyChanges) {
                msg.append(s).append('\n');
            }
            msg.append(org.pixelgram.ui.PixelGramI18n.tr("\nПрименить эти изменения?", "\nApply these changes?"));
            new AlertDialog.Builder(act)
                    .setTitle(org.pixelgram.ui.PixelGramI18n.tr("Подтвердите импорт конфига", "Confirm config import"))
                    .setMessage(msg.toString())
                    .setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Применить", "Apply"), (d, w) -> doApplyImportedConfig(json))
                    .setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Отмена", "Cancel"), null)
                    .show();
            return;
        }
        doApplyImportedConfig(json);
    }

    private void doApplyImportedConfig(String json) {
        boolean ru = PixelGramUiHelper.isRu();
        if (fragmentView == null || getParentActivity() == null) {
            return;
        }
        if (PixelGramConfig.importConfigJson(json)) {
            PixelHaptics.success();
            PixelSoundEngine.playSuccess();
            final boolean enableProxy = PixelGramConfig.wsProxyEnabled;
            Utilities.globalQueue.postRunnable(() -> {
                if (enableProxy) WsProxyServer.restart();
                else WsProxyServer.stop();
            });
            Theme.refreshThemeColors();
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.didSetNewTheme, false, false);
            PixelGramUiHelper.applyActionBarAndCanvas(actionBar, fragmentView);
            if (listAdapter != null) listAdapter.notifyDataSetChanged();
            BulletinFactory.of(this).createSimpleBulletin(R.raw.done,
                    org.pixelgram.ui.PixelGramI18n.tr("Конфиг применён!", "Config applied!")).show();
        } else {
            PixelHaptics.warning();
            BulletinFactory.of(this).createSimpleBulletin(R.raw.error,
                    org.pixelgram.ui.PixelGramI18n.tr("Неверный формат конфига", "Invalid config format")).show();
        }
    }

    @Override
    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        Activity act = getParentActivity();
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null || act == null) {
            return;
        }
        final Uri uri = data.getData();
        final android.content.ContentResolver cr = act.getContentResolver();
        final boolean ru = PixelGramUiHelper.isRu();
        if (requestCode == REQ_EXPORT) {
            final byte[] jsonBytes = PixelGramConfig.exportConfigJson().getBytes(StandardCharsets.UTF_8);
            Utilities.globalQueue.postRunnable(() -> {
                boolean ok = false;
                try (OutputStream os = cr.openOutputStream(uri)) {
                    if (os != null) {
                        os.write(jsonBytes);
                        os.flush();
                        ok = true;
                    }
                } catch (Throwable e) {
                    FileLog.e(e);
                }
                final boolean saved = ok;
                AndroidUtilities.runOnUIThread(() -> {
                    if (fragmentView == null || getParentActivity() == null) return;
                    if (saved) {
                        PixelHaptics.success();
                        PixelSoundEngine.playSuccess();
                        BulletinFactory.of(this).createSimpleBulletin(R.raw.ic_download,
                                org.pixelgram.ui.PixelGramI18n.tr("Конфиг сохранён", "Config saved")).show();
                    } else {
                        PixelHaptics.warning();
                        BulletinFactory.of(this).createSimpleBulletin(R.raw.error,
                                org.pixelgram.ui.PixelGramI18n.tr("Не удалось сохранить конфиг", "Failed to save config")).show();
                    }
                });
            });
        } else if (requestCode == REQ_IMPORT) {
            Utilities.globalQueue.postRunnable(() -> {
                String payload = "";
                try (InputStream is = cr.openInputStream(uri)) {
                    if (is != null) {
                        try (InputStreamReader reader = new InputStreamReader(is, StandardCharsets.UTF_8)) {
                            StringBuilder sb = new StringBuilder();
                            char[] buf = new char[8192];
                            int total = 0;
                            int maxChars = 2 * 1024 * 1024;
                            int read;
                            boolean overflow = false;
                            while ((read = reader.read(buf)) != -1) {
                                total += read;
                                if (total > maxChars) {
                                    overflow = true;
                                    break;
                                }
                                sb.append(buf, 0, read);
                            }
                            payload = overflow ? "" : sb.toString();
                        }
                    }
                } catch (Throwable e) {
                    FileLog.e(e);
                }
                final String finalPayload = payload;
                AndroidUtilities.runOnUIThread(() -> applyImportedConfig(finalPayload));
            });
        }
    }

    private class ListAdapter extends RecyclerListView.SelectionAdapter {
        private final Context mContext;

        ListAdapter(Context context) {
            mContext = context;
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            return holder.getItemViewType() == TYPE_SETTINGS;
        }

        @Override
        public int getItemCount() {
            return rowCount;
        }

        @Override
        public int getItemViewType(int position) {
            if (position == headerRow) return TYPE_HEADER;
            if (position == infoRow) return TYPE_INFO;
            return TYPE_SETTINGS;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v;
            if (viewType == TYPE_HEADER) v = new HeaderCell(mContext);
            else if (viewType == TYPE_INFO) v = new TextInfoPrivacyCell(mContext);
            else {
                v = new TextSettingsCell(mContext);
                PixelMotion.attachPressSpring(v);
            }
            v.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return new RecyclerListView.Holder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            boolean ru = PixelGramUiHelper.isRu();
            int t = holder.getItemViewType();
            if (t != TYPE_INFO) {
                PixelGramUiHelper.styleCardItem(holder.itemView, position == headerRow, position == resetRow);
            }
            if (t == TYPE_HEADER) {
                ((HeaderCell) holder.itemView).setText(org.pixelgram.ui.PixelGramI18n.tr("Перенос и резервные копии", "Backup & Portability"));
            } else if (t == TYPE_SETTINGS) {
                TextSettingsCell sc = (TextSettingsCell) holder.itemView;
                if (position == exportFileRow) sc.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Экспорт конфига в файл", "Export Config to File"), ".json", true);
                else if (position == shareTextRow) sc.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Поделиться конфигом", "Share Config"), ".json", true);
                else if (position == importFileRow) sc.setText(org.pixelgram.ui.PixelGramI18n.tr("Импорт конфига из файла", "Import Config from File"), true);
                else if (position == importTextRow) sc.setText(org.pixelgram.ui.PixelGramI18n.tr("Вставить JSON конфига", "Paste Config JSON"), true);
                else if (position == resetRow) sc.setText(org.pixelgram.ui.PixelGramI18n.tr("Сбросить настройки PixelGram", "Reset PixelGram Settings"), false);
            } else if (t == TYPE_INFO) {
                ((TextInfoPrivacyCell) holder.itemView).setText(org.pixelgram.ui.PixelGramI18n.tr("Конфиг включает палитру Material You, цвета кнопок и элементов, настройки прокси, призрака, шпиона и LinkGuard.", "Config exports Material You palette, per-element colors, proxy, ghost, spy, and LinkGuard preferences."));
            }
        }
    }
}
