package org.pixelgram.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.pixelgram.PixelGramConfig;
import org.pixelgram.ghost.GhostStore;
import org.pixelgram.pixel.PixelHaptics;
import org.pixelgram.pixel.PixelMotion;
import org.pixelgram.pixel.PixelSoundEngine;
import org.pixelgram.plugins.PixelGramPluginEngine;
import org.pixelgram.proxy.WsProxyServer;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Cells.HeaderCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

/**
 * Clean category-based PixelGram settings hub styled after Google Pixel Settings:
 * - Визуал
 * - Системный прокси
 * - Призрак
 * - Шпион
 * - Плагины
 * - Браузер и защита
 * - Конфиги настроек
 */
public class PixelGramSettingsActivity extends BaseFragment {

    private static final int TYPE_HERO = 0;
    private static final int TYPE_HEADER = 1;
    private static final int TYPE_SETTINGS = 2;
    private static final int TYPE_SPACER = 3;

    private static final String[] VARIANT_NAMES = {
            "TonalSpot", "Expressive", "FruitSalad", "Vibrant", "Neutral",
            "Monochrome", "Rainbow", "Fidelity", "Content", "OLED"
    };

    private RecyclerListView listView;
    private ListAdapter listAdapter;
    private PixelHeroView heroView;
    private int heroTapCount = 0;
    private long lastHeroTapMs = 0L;
    private boolean entranceAnimationPlayed = false;

    private int rowCount;
    private int heroRow;
    private int heroSpacerRow;

    private int mainHeaderRow;
    private int visualRow;
    private int proxyRow;
    private int ghostRow;
    private int spyRow;
    private int autoReplyRow;
    private int mainSpacerRow;

    private int toolsHeaderRow;
    private int pluginsRow;
    private int securityBrowserRow;
    private int speechTranscribeRow;
    private int notificationsRow;
    private int otherSettingsRow;
    private int configsRow;
    private int supportRow;
    private int endSpacerRow;

    @Override
    public boolean onFragmentCreate() {
        super.onFragmentCreate();
        updateRows();
        return true;
    }

    private void updateRows() {
        rowCount = 0;
        heroRow = rowCount++;
        heroSpacerRow = rowCount++;

        mainHeaderRow = rowCount++;
        visualRow = rowCount++;
        proxyRow = rowCount++;
        ghostRow = rowCount++;
        spyRow = rowCount++;
        autoReplyRow = rowCount++;
        mainSpacerRow = rowCount++;

        toolsHeaderRow = rowCount++;
        pluginsRow = rowCount++;
        securityBrowserRow = rowCount++;
        speechTranscribeRow = rowCount++;
        notificationsRow = rowCount++;
        otherSettingsRow = rowCount++;
        configsRow = rowCount++;
        supportRow = rowCount++;
        endSpacerRow = rowCount++;
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle("PixelGram");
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
        listView.setLayoutManager(new LinearLayoutManager(context, LinearLayoutManager.VERTICAL, false));
        listAdapter = new ListAdapter(context);
        listView.setAdapter(listAdapter);
        ((FrameLayout) fragmentView).addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        listView.setOnItemClickListener((view, position) -> onRowClick(view, position));
        listView.setOnItemLongClickListener((view, position) -> {
            showSectionInfoDialog(position);
            return true;
        });
        return fragmentView;
    }

    private void showSectionInfoDialog(int position) {
        android.app.Activity act = getParentActivity();
        if (act == null || act.isFinishing()) return;
        boolean ru = PixelGramUiHelper.isRu();
        String title = null;
        String desc = null;
        if (position == notificationsRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Уведомления и Push-служба", "Notifications & Push Service");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Управляет доставкой уведомлений: при работающем Firebase Push постоянное уведомление в шторке не требуется, а фоновая Foreground-служба включается только как резерв (например, без Google Play Services или при жёстком энергосбережении).", "Manages notifications delivery: with Firebase Push active no persistent notification is needed; the foreground service serves only as a fallback when Play Services are unavailable.");
        } else if (position == visualRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Кастом", "Custom");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Темы Material You, цвета акцента, формы аватаров, фон чата, скругления, снежинки и настройки интерфейса.", "Themes, colors, shapes, backgrounds, and UI tweaks.");
        } else if (position == proxyRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("WS-Прокси", "WS-Proxy");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Встроенный WebSocket-прокси для обхода блокировок без стороннего VPN.", "Built-in WebSocket proxy.");
        } else if (position == ghostRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Режим призрака", "Ghost Mode");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Скрывает чтение сообщений, историй, статус «в сети» и набор текста.", "Hides read receipts, online status, and typing.");
        } else if (position == spyRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Шпион", "Spy");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Сохраняет удалённые сообщения, историю редактирования и таймерные медиа.", "Saves deleted messages, edit history, and TTL media.");
        } else if (position == autoReplyRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Автоответчик", "Auto-Reply");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Автоматические ответы в личных чатах по расписанию, выбранным пользователям и ключевым словам.", "Automatic replies in private chats by time schedule, target users, and message keywords.");
        } else if (position == pluginsRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Плагины", "Plugins");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Движок Python-плагинов (совместим с exteraGram): установка и управление .plugin файлами, настройки плагинов и безопасный режим с анализом сбоев (кнопка «i» в шапке).", "Python plugin engine (exteraGram-compatible): install and manage .plugin files, configure plugin settings, and open safe mode / crash analyzer from the header info button.");
        } else if (position == securityBrowserRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Безопасность и браузер", "Security & Browser");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Настройки встроенного браузера, приватности и защиты данных.", "In-app browser and security options.");
        } else if (position == speechTranscribeRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Расшифровка речи", "Speech Transcription");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Локальная расшифровка голосовых и видеосообщений в текст.", "Local voice-to-text transcription.");
        } else if (position == otherSettingsRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Прочие настройки", "Other Settings");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Двойное нажатие, камера, загрузка файлов, карты и ускорение сети.", "Double tap, camera, downloads, maps, and speed boost.");
        } else if (position == configsRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Конфиги и сброс", "Configs & Reset");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Экспорт и импорт всех настроек PixelGram в файл.", "Export and import PixelGram settings.");
        } else if (position == supportRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Поддержать проект", "Support PixelGram");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Ненавязчивый добровольный донат: все функции бесплатны, а в знак благодарности выдаётся отдельный изумрудный значок саппортера и 4 эксклюзивных баннера.", "Completely optional donation: all features stay free; thank-you perks include a distinct emerald supporter badge and 4 exclusive banners.");
        }
        if (title == null) return;
        if (position == pluginsRow) {
            PixelGramUiHelper.showCustomExplainDialog(act, title, desc, (c, after, l, t, rX, b, r2, p, tp, rect) -> {
                float midX = (l + rX) / 2f;
                float midY = (t + b) / 2f;
                p.setColor(after ? r2.primaryContainer : r2.surfaceContainerLowest);
                rect.set(l, t + AndroidUtilities.dp(8), rX, b - AndroidUtilities.dp(8));
                c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), p);
                tp.setTextSize(AndroidUtilities.dp(10.5f));
                tp.setColor(after ? r2.onPrimaryContainer : r2.onSurfaceVariant);
                c.drawText(after ? "🐍 .plugin (Python)" : (org.pixelgram.ui.PixelGramI18n.tr("Стандарт", "Default")), midX, midY + AndroidUtilities.dp(4), tp);
            });
            return;
        }
        int mode = PixelGramUiHelper.EXPLAIN_TOGGLE;
        if (position == notificationsRow) mode = PixelGramUiHelper.EXPLAIN_NOTIFY;
        else if (position == ghostRow) mode = PixelGramUiHelper.EXPLAIN_GHOST;
        else if (position == spyRow) mode = PixelGramUiHelper.EXPLAIN_SPY;
        else if (position == proxyRow) mode = PixelGramUiHelper.EXPLAIN_PROXY;
        else if (position == securityBrowserRow) mode = PixelGramUiHelper.EXPLAIN_SHIELD;
        else if (position == speechTranscribeRow) mode = PixelGramUiHelper.EXPLAIN_VOICE;
        else if (position == otherSettingsRow) mode = PixelGramUiHelper.EXPLAIN_OTHER;
        else if (position == configsRow) mode = PixelGramUiHelper.EXPLAIN_JSON;
        PixelGramUiHelper.showVisualExplainDialog(act, title, desc, mode);
    }

    @Override
    public void onResume() {
        super.onResume();
        updateRows();
        PixelGramUiHelper.applyActionBarAndCanvas(actionBar, fragmentView);
        if (listAdapter != null) {
            listAdapter.notifyDataSetChanged();
        }
    }

    private void onRowClick(View view, int position) {
        if (position == heroRow) {
            PixelHaptics.success();
            PixelSoundEngine.playSuccess();
            PixelMotion.popView(view);
            long now = System.currentTimeMillis();
            if (now - lastHeroTapMs > 2500L) {
                heroTapCount = 0;
            }
            lastHeroTapMs = now;
            heroTapCount++;
            if (heroTapCount >= 10) {
                heroTapCount = 0;
                showEasterEggVideo();
            }
        } else if (position == visualRow) {
            PixelGramUiHelper.tapFeedback(view);
            presentFragment(new PixelGramThemesActivity());
        } else if (position == proxyRow) {
            PixelGramUiHelper.tapFeedback(view);
            presentFragment(new PixelGramProxyActivity());
        } else if (position == ghostRow) {
            PixelGramUiHelper.tapFeedback(view);
            presentFragment(new PixelGramGhostActivity());
        } else if (position == spyRow) {
            PixelGramUiHelper.tapFeedback(view);
            presentFragment(new PixelGramSpyActivity());
        } else if (position == autoReplyRow) {
            PixelGramUiHelper.tapFeedback(view);
            presentFragment(new PixelGramAutoReplyActivity());
        } else if (position == pluginsRow) {
            PixelGramUiHelper.tapFeedback(view);
            presentFragment(new com.exteragram.messenger.plugins.ui.PluginsActivity());
        } else if (position == securityBrowserRow) {
            PixelGramUiHelper.tapFeedback(view);
            presentFragment(new PixelGramSecurityActivity());
        } else if (position == speechTranscribeRow) {
            PixelGramUiHelper.tapFeedback(view);
            if (!PixelGramConfig.freeLocalTranscription) {
                PixelGramConfig.freeLocalTranscription = true;
                PixelGramConfig.save();
            }
            presentFragment(new org.telegram.ui.Dictation.SpeechSettingsActivity());
        } else if (position == notificationsRow) {
            PixelGramUiHelper.tapFeedback(view);
            showNotificationsControlDialog();
        } else if (position == otherSettingsRow) {
            PixelGramUiHelper.tapFeedback(view);
            presentFragment(new PixelGramOtherSettingsActivity());
        } else if (position == configsRow) {
            PixelGramUiHelper.tapFeedback(view);
            presentFragment(new PixelGramConfigsActivity());
        } else if (position == supportRow) {
            PixelGramUiHelper.tapFeedback(view);
            org.pixelgram.PixelGramProfileManager.showSupportDialog(this);
        }
    }

    private boolean isFirstInCard(int position) {
        return position == mainHeaderRow || position == toolsHeaderRow;
    }

    private boolean isLastInCard(int position) {
        return position == autoReplyRow || position == supportRow;
    }

    private String notificationStatus(boolean ru) {
        android.app.Activity activity = getParentActivity();
        if (activity != null && !androidx.core.app.NotificationManagerCompat.from(activity).areNotificationsEnabled()) {
            return org.pixelgram.ui.PixelGramI18n.tr("Отключены в Android", "Disabled in Android");
        }
        String status = org.telegram.messenger.SharedConfig.pushStringStatus;
        if ("__NO_GOOGLE_PLAY_SERVICES__".equals(status)) {
            return org.pixelgram.ui.PixelGramI18n.tr("Нет Google Play Services", "No Google Play services");
        }
        if ("__FIREBASE_FAILED__".equals(status)) {
            return org.pixelgram.ui.PixelGramI18n.tr("Ошибка Firebase", "Firebase error");
        }
        if (getMessagesController().pushRegistrationFailed) {
            switch (getMessagesController().pushAppCheck) {
                case CHECKING: return org.pixelgram.ui.PixelGramI18n.tr("Проверка сеанса…", "Checking session…");
                case DIFFERENT: return org.pixelgram.ui.PixelGramI18n.tr("Другой API ID сеанса", "Different session API ID");
                case MATCH: return org.pixelgram.ui.PixelGramI18n.tr("Telegram не видит ключ FCM", "FCM key unavailable to Telegram");
                default: return org.pixelgram.ui.PixelGramI18n.tr("Ошибка регистрации в Telegram", "Telegram registration failed");
            }
        }
        if (getUserConfig().registeredForPush && !getMessagesController().registeringForPush
                && android.text.TextUtils.isEmpty(status)
                && !android.text.TextUtils.isEmpty(org.telegram.messenger.SharedConfig.pushString)) {
            return org.pixelgram.ui.PixelGramI18n.tr("Push зарегистрирован", "Push registered");
        }
        return org.pixelgram.ui.PixelGramI18n.tr("Регистрация push…", "Registering push…");
    }

    private String notificationDetails(boolean ru) {
        String status = notificationStatus(ru);
        String error = getMessagesController().pushRegistrationError;
        if (error == null) {
            return status + "\n\n" + (org.pixelgram.ui.PixelGramI18n.tr("Для push через Firebase постоянное уведомление не требуется. Если push не работает, можно включить резервную службу.", "Firebase push works without a persistent notification. Enable the backup service if push is unavailable."));
        }
        String details = status + "\n" + error;
        switch (getMessagesController().pushAppCheck) {
            case DIFFERENT:
                return details + "\n\n" + (org.pixelgram.ui.PixelGramI18n.tr("Telegram связывает этот сеанс с прежним приложением. Для проверки добавьте другой аккаунт в обновлённую версию. Выходить из текущего аккаунта не нужно.", "Telegram links this session to a different app. Try adding another account in the updated version without signing out."));
            case MATCH:
                return details + "\n\n" + (org.pixelgram.ui.PixelGramI18n.tr("API ID сеанса совпадает. Сервер Telegram пока не видит ключ FCM приложения. Повторите регистрацию позже.", "The session API ID matches. Telegram cannot find the app’s FCM key yet. Retry later."));
            case UNKNOWN:
                return details + "\n\n" + (org.pixelgram.ui.PixelGramI18n.tr("Не удалось сверить API ID сеанса.", "Could not verify the session API ID."));
            default:
                return details;
        }
    }

    private void showNotificationsControlDialog() {
        android.app.Activity act = getParentActivity();
        if (act == null || act.isFinishing()) return;
        boolean ru = PixelGramUiHelper.isRu();
        android.content.SharedPreferences prefs = org.telegram.messenger.MessagesController.getGlobalNotificationsSettings();
        boolean pushOn = prefs.getBoolean("pushService", false);

        android.widget.LinearLayout box = new android.widget.LinearLayout(act);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = AndroidUtilities.dp(20);
        box.setPadding(pad, AndroidUtilities.dp(6), pad, AndroidUtilities.dp(4));

        android.widget.TextView infoTv = new android.widget.TextView(act);
        infoTv.setTextSize(13.5f);
        infoTv.setTextColor(PixelGramUiHelper.getRoles().onSurfaceVariant);
        infoTv.setText(notificationDetails(ru));
        infoTv.setPadding(0, 0, 0, AndroidUtilities.dp(10));
        box.addView(infoTv);

        final org.telegram.ui.ActionBar.AlertDialog[] dlgRef = new org.telegram.ui.ActionBar.AlertDialog[1];
        String[] opts = ru
                ? new String[]{
                pushOn ? "Отключить резервную службу" : "Включить резервную службу",
                "Настройки уведомлений Telegram",
                "Каналы уведомлений Android",
                "Повторить регистрацию push"
        }
                : new String[]{
                pushOn ? "Disable backup service" : "Enable backup service",
                "Telegram notification settings",
                "Android notification channels",
                "Retry push registration"
        };

        M3SchemeGenerator.Roles roles = PixelGramUiHelper.getRoles();
        for (int i = 0; i < opts.length; i++) {
            final int which = i;
            android.widget.TextView btn = new android.widget.TextView(act);
            btn.setText(opts[i]);
            btn.setTextSize(14.5f);
            btn.setSingleLine(false);
            btn.setTextColor(which == 3 ? roles.onPrimaryContainer : roles.onSurface);
            int hPad = AndroidUtilities.dp(14);
            int vPad = AndroidUtilities.dp(12);
            btn.setPadding(hPad, vPad, hPad, vPad);
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setColor(which == 3 ? roles.primaryContainer : roles.surfaceContainerHigh);
            bg.setCornerRadius(AndroidUtilities.dp(12));
            btn.setBackground(bg);
            PixelMotion.attachPressSpring(btn);
            btn.setOnLongClickListener(v -> {
                String eTitle = opts[which];
                String eDesc;
                if (which == 0) {
                    eDesc = org.pixelgram.ui.PixelGramI18n.tr("Резервная служба оставляет постоянное уведомление и помогает поддерживать фоновое соединение.", "The backup service shows a persistent notification to help maintain a background connection.");
                } else if (which == 1) {
                    eDesc = org.pixelgram.ui.PixelGramI18n.tr("Открывает стандартные настройки уведомлений для личных чатов, групп, каналов и фонового соединения.", "Opens standard Telegram notification settings.");
                } else if (which == 2) {
                    eDesc = org.pixelgram.ui.PixelGramI18n.tr("Открывает системные каналы уведомлений Android — там можно свернуть канал или настроить звук.", "Opens Android system notification channels.");
                } else {
                    eDesc = org.pixelgram.ui.PixelGramI18n.tr("Запрашивает токен Firebase и повторно регистрирует его в Telegram.", "Requests a Firebase token and registers it with Telegram again.");
                }
                PixelGramUiHelper.showCustomExplainDialog(act, eTitle, eDesc, (c, after, l, t, rX, b, r2, p, tp, rect) -> {
                    float midX = (l + rX) / 2f;
                    float midY = (t + b) / 2f;
                    p.setColor(after ? r2.primaryContainer : r2.surfaceContainerLowest);
                    rect.set(l, t + AndroidUtilities.dp(8), rX, b - AndroidUtilities.dp(8));
                    c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), p);
                    tp.setTextSize(AndroidUtilities.dp(10.5f));
                    tp.setColor(after ? r2.onPrimaryContainer : r2.onSurfaceVariant);
                    if (which == 0) {
                        c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("Резервная служба", "Backup service")) : "Push", midX, midY + AndroidUtilities.dp(4), tp);
                    } else if (which == 3) {
                        c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("⚡ 0–1 сек ✓", "⚡ Instant ✓")) : (org.pixelgram.ui.PixelGramI18n.tr("⏱ Сон 10–20с", "⏱ Doze 10–20s")), midX, midY + AndroidUtilities.dp(4), tp);
                    } else {
                        c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("Настроено ✓", "Configured ✓")) : (org.pixelgram.ui.PixelGramI18n.tr("Стандарт", "Default")), midX, midY + AndroidUtilities.dp(4), tp);
                    }
                });
                return true;
            });
            btn.setOnClickListener(v -> {
                PixelHaptics.tick(v);
                if (dlgRef[0] != null) dlgRef[0].dismiss();
                if (which == 0) {
                    boolean next = !pushOn;
                    prefs.edit().putBoolean("pushService", next).apply();
                    org.telegram.messenger.ApplicationLoader.startPushService();
                    PixelGramUiHelper.updateSettingsValueAt(listView, notificationsRow,
                            org.pixelgram.ui.PixelGramI18n.tr("Уведомления / Push", "Notifications & Push"),
                            notificationStatus(ru), true);
                } else if (which == 1) {
                    presentFragment(new org.telegram.ui.NotificationsSettingsActivity());
                } else if (which == 2) {
                    try {
                        android.content.Intent intent = new android.content.Intent();
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                            intent.setAction(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                            intent.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, act.getPackageName());
                        } else {
                            intent.setAction("android.settings.APP_NOTIFICATION_SETTINGS");
                            intent.putExtra("app_package", act.getPackageName());
                            intent.putExtra("app_uid", act.getApplicationInfo().uid);
                        }
                        act.startActivity(intent);
                    } catch (Throwable ignored) {
                    }
                } else {
                    org.telegram.messenger.PushListenerController.IPushListenerServiceProvider provider =
                            org.telegram.messenger.ApplicationLoader.getPushProvider();
                    if (provider.hasServices()) {
                        provider.onRequestPushToken();
                        android.widget.Toast.makeText(act, org.pixelgram.ui.PixelGramI18n.tr("Запрошена регистрация push", "Push registration requested"),
                                android.widget.Toast.LENGTH_SHORT).show();
                    } else {
                        android.widget.Toast.makeText(act, notificationStatus(ru), android.widget.Toast.LENGTH_SHORT).show();
                    }
                    AndroidUtilities.runOnUIThread(() -> {
                        if (getParentActivity() != null && listView != null) {
                            PixelGramUiHelper.updateSettingsValueAt(listView, notificationsRow,
                                    org.pixelgram.ui.PixelGramI18n.tr("Уведомления / Push", "Notifications & Push"),
                                    notificationStatus(ru), !isLastInCard(notificationsRow));
                        }
                    }, 2500);
                }
            });
            android.widget.LinearLayout.LayoutParams blp = LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT);
            blp.bottomMargin = AndroidUtilities.dp(8);
            box.addView(btn, blp);
        }

        dlgRef[0] = new org.telegram.ui.ActionBar.AlertDialog.Builder(act)
                .setTitle(org.pixelgram.ui.PixelGramI18n.tr("Управление уведомлениями", "Notifications Control"))
                .setView(box)
                .setNegativeButton(org.telegram.messenger.LocaleController.getString(R.string.Cancel), null)
                .show();
        infoTv.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!infoTv.isAttachedToWindow() || getParentActivity() == null) return;
                String details = notificationDetails(ru);
                if (!android.text.TextUtils.equals(details, infoTv.getText())) {
                    infoTv.setText(details);
                    if (listView != null) {
                        PixelGramUiHelper.updateSettingsValueAt(listView, notificationsRow,
                                org.pixelgram.ui.PixelGramI18n.tr("Уведомления / Push", "Notifications & Push"),
                                notificationStatus(ru), !isLastInCard(notificationsRow));
                    }
                }
                infoTv.postDelayed(this, 1000);
            }
        }, 1000);
    }

    private void showEasterEggVideo() {
        android.app.Activity act = getParentActivity();
        if (act == null || act.isFinishing()) return;
        try {
            final android.app.Dialog dialog = new android.app.Dialog(act, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
            FrameLayout root = new FrameLayout(act);
            root.setBackgroundColor(android.graphics.Color.BLACK);

            final android.widget.VideoView videoView = new android.widget.VideoView(act);
            FrameLayout.LayoutParams vlp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, android.view.Gravity.CENTER);
            root.addView(videoView, vlp);

            android.widget.TextView closeBtn = new android.widget.TextView(act);
            closeBtn.setText("✕");
            closeBtn.setTextColor(android.graphics.Color.WHITE);
            closeBtn.setTextSize(20);
            closeBtn.setPadding(AndroidUtilities.dp(18), AndroidUtilities.dp(18), AndroidUtilities.dp(18), AndroidUtilities.dp(18));
            closeBtn.setOnClickListener(v -> {
                try { videoView.stopPlayback(); } catch (Throwable ignored) {}
                dialog.dismiss();
            });
            root.addView(closeBtn, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, android.view.Gravity.TOP | android.view.Gravity.END, 0, 12, 8, 0));

            android.net.Uri uri = android.net.Uri.parse("android.resource://" + act.getPackageName() + "/" + R.raw.pixelgram_easter_egg);
            videoView.setVideoURI(uri);
            videoView.setOnPreparedListener(mp -> {
                mp.setLooping(false);
                videoView.start();
            });
            videoView.setOnCompletionListener(mp -> {
                try { dialog.dismiss(); } catch (Throwable ignored) {}
            });
            videoView.setOnErrorListener((mp, what, extra) -> {
                try { dialog.dismiss(); } catch (Throwable ignored) {}
                return true;
            });
            dialog.setOnDismissListener(d -> {
                try { videoView.stopPlayback(); } catch (Throwable ignored) {}
            });
            dialog.setContentView(root);
            dialog.show();
        } catch (Throwable ignored) {
        }
    }

    /**
     * Google Pixel Settings Hero Card displaying PixelGram status pills cleanly.
     */
    private static final class PixelHeroView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        PixelHeroView(Context context) {
            super(context);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(AndroidUtilities.dp(116), MeasureSpec.EXACTLY));
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            super.onDraw(canvas);
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            M3SchemeGenerator.Roles roles = PixelGramUiHelper.getRoles();
            int margin = AndroidUtilities.dp(Math.max(4, PixelGramConfig.uiCardMarginDp));
            float radius = PixelGramConfig.useMaterialSettings() ? AndroidUtilities.dp(24) : AndroidUtilities.dp(Math.max(10, Math.min(32, PixelGramConfig.uiCardRadiusDp)));
            rect.set(margin, AndroidUtilities.dp(8), w - margin, h);

            if (PixelGramConfig.useMaterialSettings()) {
                paint.setColor(roles.primaryContainer);
            } else {
                paint.setShader(new LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                        roles.primaryContainer, roles.surfaceContainerHigh, Shader.TileMode.CLAMP));
            }
            canvas.drawRoundRect(rect, radius, radius, paint);
            paint.setShader(null);

            textPaint.setTypeface(Typeface.DEFAULT_BOLD);
            textPaint.setTextSize(AndroidUtilities.dp(22));
            textPaint.setColor(roles.onPrimaryContainer);
            canvas.drawText("PixelGram", margin + AndroidUtilities.dp(18), AndroidUtilities.dp(42), textPaint);

            boolean ru = PixelGramUiHelper.isRu();
            textPaint.setTypeface(Typeface.DEFAULT);
            textPaint.setTextSize(AndroidUtilities.dp(13));
            textPaint.setColor((roles.onPrimaryContainer & 0x00FFFFFF) | 0xCC000000);
            int plCount = PixelGramPluginEngine.getEnabledCount();
            String subtitle = ru
                    ? (plCount > 0 ? "Призрак: " + PixelGramConfig.activeGhostCount() + "/4  •  Плагины: " + plCount
                    : "Призрак: " + PixelGramConfig.activeGhostCount() + "/4  •  Кастом Pixel")
                    : (plCount > 0 ? "Ghost: " + PixelGramConfig.activeGhostCount() + "/4  •  Plugins: " + plCount
                    : "Ghost: " + PixelGramConfig.activeGhostCount() + "/4  •  Pixel Custom");
            canvas.drawText(subtitle, margin + AndroidUtilities.dp(18), AndroidUtilities.dp(64), textPaint);

            String[] pills = new String[]{
                    WsProxyServer.isRunning()
                            ? (org.pixelgram.ui.PixelGramI18n.tr("Прокси Вкл", "Proxy On"))
                            : (WsProxyServer.isPausedByVpn() ? (org.pixelgram.ui.PixelGramI18n.tr("Пауза VPN", "VPN Pause")) : (org.pixelgram.ui.PixelGramI18n.tr("Прокси Выкл", "Proxy Off"))),
                    PixelGramConfig.saveSecretMedia ? (org.pixelgram.ui.PixelGramI18n.tr("TTL Архив", "TTL Archive")) : (org.pixelgram.ui.PixelGramI18n.tr("TTL Выкл", "TTL Off")),
                    PixelGramConfig.useMaterialSettings() ? "Material 3" : PixelGramConfig.usesMaterialColors() ? "Material You" : "Classic UI"
            };
            float px = margin + AndroidUtilities.dp(18);
            float py = AndroidUtilities.dp(78);
            float ph = AndroidUtilities.dp(24);
            textPaint.setTextSize(AndroidUtilities.dp(11.5f));
            textPaint.setTypeface(Typeface.DEFAULT_BOLD);
            for (String p : pills) {
                float tw = textPaint.measureText(p);
                float pw = tw + AndroidUtilities.dp(18);
                if (px + pw > w - margin - AndroidUtilities.dp(12)) break;
                rect.set(px, py, px + pw, py + ph);
                paint.setColor(PixelGramConfig.useMaterialSettings() ? roles.surface : (roles.surface & 0x00FFFFFF) | 0xBB000000);
                canvas.drawRoundRect(rect, ph * 0.5f, ph * 0.5f, paint);
                textPaint.setColor(roles.onSurface);
                canvas.drawText(p, px + AndroidUtilities.dp(9), py + AndroidUtilities.dp(16), textPaint);
                px += pw + AndroidUtilities.dp(8);
            }
        }
    }

    private class ListAdapter extends RecyclerListView.SelectionAdapter {
        private final Context mContext;

        ListAdapter(Context context) {
            mContext = context;
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            int type = holder.getItemViewType();
            return type == TYPE_HERO || type == TYPE_SETTINGS;
        }

        @Override
        public int getItemCount() {
            return rowCount;
        }

        @Override
        public int getItemViewType(int position) {
            if (position == heroRow) return TYPE_HERO;
            if (position == mainHeaderRow || position == toolsHeaderRow) return TYPE_HEADER;
            if (position == heroSpacerRow || position == mainSpacerRow || position == endSpacerRow) return TYPE_SPACER;
            return TYPE_SETTINGS;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view;
            switch (viewType) {
                case TYPE_HERO:
                    heroView = new PixelHeroView(mContext);
                    PixelMotion.attachPressSpring(heroView);
                    return new RecyclerListView.Holder(heroView);
                case TYPE_HEADER:
                    view = new HeaderCell(mContext);
                    break;
                case TYPE_SPACER:
                    View spacer = new View(mContext);
                    spacer.setLayoutParams(new RecyclerView.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(12)));
                    return new RecyclerListView.Holder(spacer);
                case TYPE_SETTINGS:
                default:
                    view = new TextSettingsCell(mContext);
                    PixelMotion.attachPressSpring(view);
                    break;
            }
            view.setLayoutParams(new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return new RecyclerListView.Holder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            boolean ru = PixelGramUiHelper.isRu();
            int type = holder.getItemViewType();
            if (type == TYPE_SPACER) return;
            if (type == TYPE_HERO) {
                ((PixelHeroView) holder.itemView).invalidate();
                if (!entranceAnimationPlayed) {
                    PixelMotion.animateRowEntrance(holder.itemView, position);
                } else {
                    holder.itemView.animate().cancel();
                    holder.itemView.setAlpha(1f);
                    holder.itemView.setTranslationY(0f);
                }
                return;
            }

            PixelGramUiHelper.styleCardItem(holder.itemView, isFirstInCard(position), isLastInCard(position));
            if (!entranceAnimationPlayed) {
                PixelMotion.animateRowEntrance(holder.itemView, position);
                if (position >= notificationsRow) {
                    entranceAnimationPlayed = true;
                }
            } else {
                holder.itemView.animate().cancel();
                holder.itemView.setAlpha(1f);
                holder.itemView.setTranslationY(0f);
            }
            boolean div = !isLastInCard(position);

            if (type == TYPE_HEADER) {
                HeaderCell cell = (HeaderCell) holder.itemView;
                cell.setText(position == mainHeaderRow
                        ? PixelGramI18n.t("pg_cat_core")
                        : PixelGramI18n.t("pg_cat_tools"));
            } else {
                TextSettingsCell cell = (TextSettingsCell) holder.itemView;
                if (position == visualRow) {
                    String val = PixelGramConfig.usesMaterialColors()
                            ? VARIANT_NAMES[Math.max(0, Math.min(VARIANT_NAMES.length - 1, PixelGramConfig.m3Variant))]
                            : "Classic UI";
                    cell.setTextAndValue(PixelGramI18n.t("pg_custom"), val, div);
                } else if (position == proxyRow) {
                    String pVal = WsProxyServer.isPausedByVpn()
                            ? PixelGramI18n.t("pg_vpn_pause")
                            : (WsProxyServer.isRunning() ? PixelGramI18n.t("pg_on") : PixelGramI18n.t("pg_off"));
                    cell.setTextAndValue(PixelGramI18n.t("pg_proxy"), pVal, div);
                } else if (position == ghostRow) {
                    int active = PixelGramConfig.activeGhostCount();
                    String val = PixelGramConfig.ghostMode
                            ? (PixelGramI18n.t("pg_on") + " (" + active + "/4)")
                            : (active > 0 ? active + "/4" : PixelGramI18n.t("pg_off"));
                    cell.setTextAndValue(PixelGramI18n.t("pg_ghost"), val, div);
                } else if (position == spyRow) {
                    int[] st = GhostStore.getStatsSync();
                    cell.setTextAndValue(PixelGramI18n.t("pg_spy"),
                            st[0] + " / " + st[2], div);
                } else if (position == autoReplyRow) {
                    int active = org.pixelgram.PixelGramAutoReplyManager.getActiveRuleCount();
                    String val = org.pixelgram.PixelGramAutoReplyManager.isEnabled()
                            ? (PixelGramI18n.t("pg_on") + " (" + active + ")")
                            : PixelGramI18n.t("pg_off");
                    cell.setTextAndValue(PixelGramI18n.t("pg_autoreply"), val, div);
                } else if (position == pluginsRow) {
                    int pl = PixelGramPluginEngine.getEnabledCount();
                    cell.setTextAndValue(PixelGramI18n.t("pg_plugins"),
                            pl + PixelGramI18n.t("pg_active_short"), div);
                } else if (position == securityBrowserRow) {
                    cell.setTextAndValue(PixelGramI18n.t("pg_security"),
                            PixelGramConfig.linkGuardEnabled ? "LinkGuard ON" : "OFF", div);
                } else if (position == speechTranscribeRow) {
                    boolean ready = org.telegram.ui.Dictation.DictationAsr.anyDownloaded();
                    cell.setTextAndValue(PixelGramI18n.t("pg_transcribe"),
                            ready ? PixelGramI18n.t("pg_ready_free") : PixelGramI18n.t("pg_setup_lang"), div);
                } else if (position == notificationsRow) {
                    cell.setTextAndValue(PixelGramI18n.t("pg_push"),
                            notificationStatus(ru), div);
                } else if (position == otherSettingsRow) {
                    cell.setTextAndValue(PixelGramI18n.t("pg_other"),
                            PixelGramI18n.t("pg_other_val"), div);
                } else if (position == configsRow) {
                    cell.setTextAndValue(PixelGramI18n.t("pg_configs"),
                            "JSON", div);
                } else if (position == supportRow) {
                    cell.setTextAndValue(PixelGramI18n.t("pg_support"),
                            PixelGramI18n.t("pg_support_val"), div);
                }
            }
        }
    }
}
