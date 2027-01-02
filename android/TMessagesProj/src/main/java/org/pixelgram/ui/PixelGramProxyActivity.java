package org.pixelgram.ui;

import android.content.Context;
import android.text.InputType;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.pixelgram.PixelGramConfig;
import org.pixelgram.proxy.WsProxyServer;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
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

/**
 * Dedicated WS-Proxy configuration screen with automatic VPN coexistence
 * and PRO-level transport tuning.
 */
public class PixelGramProxyActivity extends BaseFragment {

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_CHECK = 1;
    private static final int TYPE_SETTINGS = 2;
    private static final int TYPE_INFO = 3;

    private RecyclerListView listView;
    private ListAdapter listAdapter;

    private int rowCount;
    private int mainHeaderRow;
    private int enableRow;
    private int autoDisableVpnRow;
    private int statusRow;
    private int restartRow;
    private int tgProxyListRow;
    private int mainInfoRow;

    private int proHeaderRow;
    private int preferKwsRow;
    private int customDomainRow;
    private int portRow;
    private int timeoutRow;
    private int tlsRow;
    private int secretRow;
    private int copyLinkRow;
    private int proInfoRow;

    @Override
    public boolean onFragmentCreate() {
        super.onFragmentCreate();
        rowCount = 0;
        mainHeaderRow = rowCount++;
        enableRow = rowCount++;
        autoDisableVpnRow = rowCount++;
        statusRow = rowCount++;
        restartRow = rowCount++;
        tgProxyListRow = rowCount++;
        mainInfoRow = rowCount++;

        proHeaderRow = rowCount++;
        preferKwsRow = rowCount++;
        customDomainRow = rowCount++;
        portRow = rowCount++;
        timeoutRow = rowCount++;
        tlsRow = rowCount++;
        secretRow = rowCount++;
        copyLinkRow = rowCount++;
        proInfoRow = rowCount++;
        return true;
    }

    @Override
    public View createView(Context context) {
        boolean ru = PixelGramUiHelper.isRu();
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(ru ? "Прокси" : "Proxy");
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
        listView.setLayoutManager(new LinearLayoutManager(context, LinearLayoutManager.VERTICAL, false));
        listView.setVerticalScrollBarEnabled(false);
        listAdapter = new ListAdapter(context);
        listView.setAdapter(listAdapter);
        ((FrameLayout) fragmentView).addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        listView.setOnItemClickListener((view, position) -> onRowClick(view, position));
        listView.setOnItemLongClickListener((view, position) -> {
            showProxyInfo(position);
            return true;
        });
        return fragmentView;
    }

    private void showProxyInfo(int position) {
        android.app.Activity act = getParentActivity();
        if (act == null || act.isFinishing()) return;
        boolean ru = PixelGramUiHelper.isRu();
        String title = null, desc = null;
        if (position == enableRow) {
            title = ru ? "Встроенный WS-Прокси" : "Built-in WS-Proxy";
            desc = ru ? "Запускает локальный WebSocket-прокси внутри приложения для обхода блокировок Telegram без стороннего VPN." : "Runs a local WebSocket proxy inside PixelGram.";
        } else if (position == autoDisableVpnRow) {
            title = ru ? "Авто-пауза при VPN" : "Auto-pause on VPN";
            desc = ru ? "Автоматически отключает встроенный прокси, если на устройстве уже активен системный VPN." : "Automatically pauses proxy when a system VPN is active.";
        } else if (position == statusRow || position == restartRow) {
            title = ru ? "Статус и перезапуск" : "Status & Restart";
            desc = ru ? "Показывает текущее состояние прокси-сервера и позволяет перезапустить его в один клик." : "Shows proxy state and allows restarting it.";
        } else if (position == tgProxyListRow) {
            title = ru ? "Прокси Telegram" : "Telegram Proxies";
            desc = ru ? "Открывает стандартный список MTProto/SOCKS5 прокси Telegram." : "Opens standard Telegram proxy list.";
        } else if (position == preferKwsRow) {
            title = ru ? "Предпочитать kws" : "Prefer kws";
            desc = ru ? "Использует оптимизированный маршрут kws-доменов Telegram для более стабильного соединения." : "Prefers kws endpoints for better stability.";
        } else if (position == customDomainRow) {
            title = ru ? "Свой домен / хост" : "Custom domain";
            desc = ru ? "Позволяет указать собственный WebSocket-хост или IP для подключения." : "Specify a custom WebSocket host.";
        } else if (position == portRow) {
            title = ru ? "Локальный порт" : "Local port";
            desc = ru ? "Порт на 127.0.0.1, на котором работает локальный прокси." : "Localhost port used by the proxy.";
        } else if (position == timeoutRow) {
            title = ru ? "Таймаут подключения" : "Connect timeout";
            desc = ru ? "Максимальное время ожидания ответа от сервера перед переподключением." : "Connection timeout before retry.";
        } else if (position == tlsRow) {
            title = ru ? "Режим TLS" : "TLS Mode";
            desc = ru ? "Шифрование соединения через TLS (рекомендуется оставлять включённым)." : "TLS encryption for proxy traffic.";
        } else if (position == secretRow) {
            title = ru ? "Секретный ключ" : "Secret";
            desc = ru ? "Уникальный 32-символьный ключ прокси-сессии." : "32-char proxy secret.";
        } else if (position == copyLinkRow) {
            title = ru ? "Копировать ссылку прокси" : "Copy proxy link";
            desc = ru ? "Копирует локальную ссылку tg://proxy в буфер обмена." : "Copies tg://proxy link to clipboard.";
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
            if (position == autoDisableVpnRow) {
                c.drawText(after ? (ru ? "VPN ON → Пауза" : "VPN ON → Paused") : (ru ? "Конфликт с VPN" : "VPN conflict"), midX, midY + AndroidUtilities.dp(4), tp);
            } else if (position == preferKwsRow) {
                c.drawText(after ? "kws.telegram.org ✓" : (ru ? "Обычный маршрут" : "Default route"), midX, midY + AndroidUtilities.dp(4), tp);
            } else if (position == customDomainRow) {
                c.drawText(after ? "ws.myhost.com" : "auto-host", midX, midY + AndroidUtilities.dp(4), tp);
            } else if (position == portRow) {
                c.drawText(after ? "127.0.0.1:10808" : "port :auto", midX, midY + AndroidUtilities.dp(4), tp);
            } else if (position == timeoutRow) {
                c.drawText(after ? (ru ? "Таймаут: 5 сек" : "Timeout: 5s") : "default", midX, midY + AndroidUtilities.dp(4), tp);
            } else if (position == tlsRow) {
                c.drawText(after ? (ru ? "🔒 TLS шифрование" : "🔒 TLS encrypted") : (ru ? "🔓 Без TLS" : "🔓 Plain"), midX, midY + AndroidUtilities.dp(4), tp);
            } else if (position == secretRow) {
                c.drawText(after ? "dd00...a1b2 ✓" : "key", midX, midY + AndroidUtilities.dp(4), tp);
            } else if (position == copyLinkRow) {
                c.drawText(after ? "tg://proxy?... 📋" : (ru ? "В буфер" : "To clipboard"), midX, midY + AndroidUtilities.dp(4), tp);
            } else {
                c.drawText(after ? "MTProto • 38ms ✓" : (ru ? "Подключение..." : "Connecting..."), midX, midY + AndroidUtilities.dp(4), tp);
            }
        });
    }

    private void onRowClick(View view, int position) {
        boolean ru = PixelGramUiHelper.isRu();
        if (position == enableRow) {
            PixelGramConfig.wsProxyEnabled = !PixelGramConfig.wsProxyEnabled;
            PixelGramConfig.save();
            final boolean enabled = PixelGramConfig.wsProxyEnabled;
            PixelGramUiHelper.animateSwitch(view, enabled);
            Utilities.globalQueue.postRunnable(() -> {
                if (enabled) {
                    WsProxyServer.start();
                } else {
                    WsProxyServer.stop();
                }
                AndroidUtilities.runOnUIThread(() -> {
                    if (fragmentView != null) updateStatusCell();
                });
            });
        } else if (position == autoDisableVpnRow) {
            PixelGramConfig.wsProxyAutoDisableOnVpn = !PixelGramConfig.wsProxyAutoDisableOnVpn;
            PixelGramConfig.save();
            final boolean autoDisable = PixelGramConfig.wsProxyAutoDisableOnVpn;
            PixelGramUiHelper.animateSwitch(view, autoDisable);
            Utilities.globalQueue.postRunnable(() -> {
                WsProxyServer.onAutoDisableSettingChanged(autoDisable);
                AndroidUtilities.runOnUIThread(() -> {
                    if (fragmentView != null) updateStatusCell();
                });
            });
        } else if (position == restartRow) {
            Utilities.globalQueue.postRunnable(() -> {
                WsProxyServer.restart();
                AndroidUtilities.runOnUIThread(() -> {
                    if (fragmentView == null) return;
                    updateStatusCell();
                    BulletinFactory.of(this).createSimpleBulletin(R.raw.ic_save_to_gallery,
                            ru ? "WS-Proxy перезапущен" : "WS-Proxy restarted").show();
                });
            });
        } else if (position == tgProxyListRow) {
            PixelGramUiHelper.tapFeedback(view);
            presentFragment(new org.telegram.ui.ProxyListActivity());
        } else if (position == preferKwsRow) {
            PixelGramConfig.wsProxyPreferKws = !PixelGramConfig.wsProxyPreferKws;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.wsProxyPreferKws);
            if (PixelGramConfig.wsProxyEnabled) {
                Utilities.globalQueue.postRunnable(() -> {
                    WsProxyServer.restart();
                    AndroidUtilities.runOnUIThread(() -> {
                        if (fragmentView != null) updateStatusCell();
                    });
                });
            } else {
                updateStatusCell();
            }
        } else if (position == customDomainRow) {
            showDomainDialog();
        } else if (position == portRow) {
            showPortDialog();
        } else if (position == timeoutRow) {
            String[] labels = ru
                    ? new String[]{"3 000 ms (Быстро)", "4 500 ms (Средне)", "6 000 ms (По умолчанию)", "8 000 ms (Стабильно)"}
                    : new String[]{"3 000 ms (Fast)", "4 500 ms (Balanced)", "6 000 ms (Default)", "8 000 ms (Stable)"};
            int[] values = new int[]{3000, 4500, 6000, 8000};
            int sel = 2;
            for (int i = 0; i < values.length; i++) {
                if (PixelGramConfig.wsProxyConnectTimeoutMs == values[i]) {
                    sel = i;
                    break;
                }
            }
            PixelGramUiHelper.showChoiceDialog(getParentActivity(),
                    ru ? "Таймаут WS-соединения" : "WS Connect Timeout", labels, sel, idx -> {
                        PixelGramConfig.wsProxyConnectTimeoutMs = values[idx];
                        PixelGramConfig.save();
                        PixelGramUiHelper.updateSettingsValueAt(listView, timeoutRow,
                                ru ? "Таймаут подключения" : "Connect Timeout",
                                PixelGramConfig.wsProxyConnectTimeoutMs + " ms", true);
                    });
        } else if (position == tlsRow) {
            if (!PixelGramConfig.wsProxyDisableTls && getParentActivity() != null) {
                new AlertDialog.Builder(getParentActivity())
                        .setTitle(ru ? "Отключить TLS для CF-зеркал?" : "Disable TLS for CF mirrors?")
                        .setMessage(ru
                                ? "Соединение с CF-зеркалами пойдёт без TLS (ws://:80). На официальном kws*.web.telegram.org TLS всегда остаётся включённым. Продолжить?"
                                : "Connections to CF mirrors will use unencrypted ws://:80. Official kws*.web.telegram.org always keeps TLS enabled. Continue?")
                        .setPositiveButton(ru ? "Отключить TLS" : "Disable TLS", (d, w) -> {
                            PixelGramConfig.wsProxyDisableTls = true;
                            PixelGramConfig.save();
                            PixelGramUiHelper.animateSwitch(view, true);
                            restartProxyAsync();
                        })
                        .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                        .show();
            } else {
                PixelGramConfig.wsProxyDisableTls = false;
                PixelGramConfig.save();
                PixelGramUiHelper.animateSwitch(view, false);
                restartProxyAsync();
            }
        } else if (position == secretRow) {
            if (getParentActivity() == null) return;
            new AlertDialog.Builder(getParentActivity())
                    .setTitle(ru ? "Секрет MTProto" : "MTProto Secret")
                    .setMessage(WsProxyServer.getFullSecret())
                    .setPositiveButton(ru ? "Новый секрет" : "Regenerate", (d, w) -> {
                        PixelGramConfig.wsProxySecret = PixelGramConfig.generateRandomSecret();
                        PixelGramConfig.save();
                        restartProxyAsync();
                        PixelGramUiHelper.updateSettingsValueAt(listView, secretRow,
                                ru ? "Секрет (сменить)" : "Secret",
                                shortSecret(), true);
                        BulletinFactory.of(this).createSimpleBulletin(R.raw.ic_save_to_gallery,
                                ru ? "Секрет обновлён" : "Secret regenerated").show();
                    })
                    .setNeutralButton(ru ? "Копировать" : "Copy", (d, w) -> copySensitiveSecret(WsProxyServer.getFullSecret()))
                    .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                    .show();
        } else if (position == copyLinkRow) {
            int port = WsProxyServer.getActivePort();
            if (port <= 0) {
                BulletinFactory.of(this).createErrorBulletin(ru ? "Прокси сейчас не запущен" : "Proxy is not running").show();
                return;
            }
            String link = "https://t.me/proxy?server=127.0.0.1&port=" + port
                    + "&secret=" + WsProxyServer.getFullSecret();
            copySensitiveSecret(link);
            BulletinFactory.of(this).createCopyBulletin(ru ? "Прокси-ссылка скопирована" : "Proxy link copied").show();
        }
    }

    private void restartProxyAsync() {
        if (!PixelGramConfig.wsProxyEnabled) {
            updateStatusCell();
            return;
        }
        Utilities.globalQueue.postRunnable(() -> {
            WsProxyServer.restart();
            AndroidUtilities.runOnUIThread(() -> {
                if (fragmentView != null) {
                    updateStatusCell();
                }
            });
        });
    }

    private void copySensitiveSecret(String secret) {
        if (getParentActivity() == null || TextUtils.isEmpty(secret)) return;
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getParentActivity().getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                android.content.ClipData clip = android.content.ClipData.newPlainText("MTProto Secret", secret);
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                    android.os.PersistableBundle extras = new android.os.PersistableBundle();
                    extras.putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true);
                    clip.getDescription().setExtras(extras);
                }
                cm.setPrimaryClip(clip);
            }
        } catch (Throwable ignored) {
            AndroidUtilities.addToClipboard(secret);
        }
    }

    private String buildProxyInfoText(boolean ru) {
        String base = ru
                ? "Когда на телефоне включается системный VPN (например Pixelflow), WS-Proxy автоматически ставится на паузу, чтобы не делать двойной туннель. После выключения VPN прокси запускается снова."
                : "Automatically pauses local WS-Proxy while a system VPN is active, and resumes once the VPN disconnects.";
        String lastOk = WsProxyServer.getLastConnectedSummary();
        String lastErr = WsProxyServer.getLastErrorSummary();
        StringBuilder sb = new StringBuilder(base);
        if (!TextUtils.isEmpty(lastOk)) {
            sb.append("\n\n").append(ru ? "Последний рабочий шлюз: " : "Last working relay: ").append(lastOk);
        }
        if (!TextUtils.isEmpty(lastErr)) {
            sb.append(!TextUtils.isEmpty(lastOk) ? "\n" : "\n\n")
                    .append(ru ? "Последняя ошибка: " : "Last error: ").append(lastErr);
        }
        return sb.toString();
    }

    private void updateStatusCell() {
        boolean ru = PixelGramUiHelper.isRu();
        String vpnNote = WsProxyServer.isVpnActive() ? (ru ? " · VPN активен" : " · VPN active") : "";
        String val = WsProxyServer.getStatusText() + " · " + WsProxyServer.getActiveSessionCount() + vpnNote;
        PixelGramUiHelper.updateSettingsValueAt(listView, statusRow,
                ru ? "Статус" : "Status", val, true);
        PixelGramUiHelper.updateSettingsValueAt(listView, copyLinkRow,
                ru ? "Копировать tg://proxy" : "Copy tg://proxy link",
                "127.0.0.1:" + WsProxyServer.getActivePort(), false);
        if (listAdapter != null) {
            listAdapter.notifyItemChanged(mainInfoRow);
        }
    }

    private String shortSecret() {
        String s = WsProxyServer.getFullSecret();
        return s.length() > 14 ? s.substring(0, 6) + "..." + s.substring(s.length() - 6) : s;
    }

    private void showDomainDialog() {
        if (getParentActivity() == null) return;
        boolean ru = PixelGramUiHelper.isRu();
        String[] domains = WsProxyServer.getCfDomains();
        String[] options = new String[domains.length + 2];
        options[0] = ru ? "Автоматический перебор (все CF-зеркала)" : "Auto failover (all CF mirrors)";
        options[1] = ru ? "Ввести свой домен..." : "Enter custom domain...";
        for (int i = 0; i < domains.length; i++) {
            options[i + 2] = domains[i];
        }
        PixelGramUiHelper.showChoiceDialog(getParentActivity(),
                ru ? "Домен Cloudflare для PRO" : "PRO Cloudflare Domain", options, -1, idx -> {
                    if (idx == 0) {
                        PixelGramConfig.wsProxyCustomDomain = "";
                        PixelGramConfig.save();
                        restartProxyAsync();
                        PixelGramUiHelper.updateSettingsValueAt(listView, customDomainRow,
                                ru ? "Домен зеркала CF" : "Custom CF Mirror",
                                ru ? "Авто" : "Auto", true);
                    } else if (idx == 1) {
                        showCustomDomainInputDialog();
                    } else {
                        PixelGramConfig.wsProxyCustomDomain = domains[idx - 2];
                        PixelGramConfig.save();
                        restartProxyAsync();
                        PixelGramUiHelper.updateSettingsValueAt(listView, customDomainRow,
                                ru ? "Домен зеркала CF" : "Custom CF Mirror",
                                PixelGramConfig.wsProxyCustomDomain, true);
                    }
                });
    }

    private void showCustomDomainInputDialog() {
        if (getParentActivity() == null) return;
        boolean ru = PixelGramUiHelper.isRu();
        EditText edit = new EditText(getParentActivity());
        edit.setHint("example.co.uk");
        edit.setText(PixelGramConfig.wsProxyCustomDomain);
        edit.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        int pad = AndroidUtilities.dp(20);
        FrameLayout container = new FrameLayout(getParentActivity());
        container.setPadding(pad, AndroidUtilities.dp(8), pad, 0);
        container.addView(edit, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        new AlertDialog.Builder(getParentActivity())
                .setTitle(ru ? "Свой домен WS-Proxy" : "Custom WS-Proxy Domain")
                .setView(container)
                .setPositiveButton(LocaleController.getString(R.string.OK), (d, w) -> {
                    String candidate = edit.getText().toString().trim();
                    if (!PixelGramConfig.isValidCustomDomain(candidate)) {
                        BulletinFactory.of(this).createErrorBulletin(
                                ru ? "Некорректный домен (без http://, порта и пути)" : "Invalid domain (hostname only, no scheme/port/path)"
                        ).show();
                        return;
                    }
                    PixelGramConfig.wsProxyCustomDomain = candidate;
                    PixelGramConfig.save();
                    restartProxyAsync();
                    PixelGramUiHelper.updateSettingsValueAt(listView, customDomainRow,
                            ru ? "Домен зеркала CF" : "Custom CF Mirror",
                            TextUtils.isEmpty(PixelGramConfig.wsProxyCustomDomain) ? (ru ? "Авто" : "Auto") : PixelGramConfig.wsProxyCustomDomain,
                            true);
                })
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .show();
    }

    private void showPortDialog() {
        android.app.Activity act = getParentActivity();
        if (act == null || act.isFinishing()) return;
        boolean ru = PixelGramUiHelper.isRu();
        EditText edit = new EditText(act);
        edit.setInputType(InputType.TYPE_CLASS_NUMBER);
        edit.setText(String.valueOf(PixelGramConfig.wsProxyPort));
        edit.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        int pad = AndroidUtilities.dp(20);
        FrameLayout container = new FrameLayout(act);
        container.setPadding(pad, AndroidUtilities.dp(8), pad, 0);
        container.addView(edit, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        new AlertDialog.Builder(act)
                .setTitle(ru ? "Порт локального WS-Proxy" : "Local WS-Proxy Port")
                .setView(container)
                .setPositiveButton(LocaleController.getString(R.string.OK), (d, w) -> {
                    try {
                        int port = Integer.parseInt(edit.getText().toString().trim());
                        if (port >= 1024 && port <= 65535) {
                            PixelGramConfig.wsProxyPort = port;
                            PixelGramConfig.save();
                            restartProxyAsync();
                            PixelGramUiHelper.updateSettingsValueAt(listView, portRow,
                                    ru ? "Локальный порт" : "Local Port",
                                    String.valueOf(port), true);
                            return;
                        }
                    } catch (Throwable ignored) {
                    }
                    BulletinFactory.of(this).createErrorBulletin(
                            ru ? "Порт должен быть от 1024 до 65535" : "Port must be between 1024 and 65535").show();
                })
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .show();
    }

    private boolean isFirstInCard(int pos) {
        return pos == mainHeaderRow || pos == proHeaderRow;
    }

    private boolean isLastInCard(int pos) {
        return pos == tgProxyListRow || pos == copyLinkRow;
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
            if (position == mainHeaderRow || position == proHeaderRow) return TYPE_HEADER;
            if (position == mainInfoRow || position == proInfoRow) return TYPE_INFO;
            if (position == enableRow || position == autoDisableVpnRow || position == preferKwsRow || position == tlsRow) {
                return TYPE_CHECK;
            }
            return TYPE_SETTINGS;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view;
            switch (viewType) {
                case TYPE_HEADER:
                    view = new HeaderCell(mContext);
                    break;
                case TYPE_SETTINGS:
                    view = new TextSettingsCell(mContext);
                    break;
                case TYPE_INFO:
                    view = new TextInfoPrivacyCell(mContext);
                    break;
                case TYPE_CHECK:
                default:
                    view = new TextCheckCell(mContext);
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
            if (type == TYPE_HEADER || type == TYPE_CHECK || type == TYPE_SETTINGS) {
                PixelGramUiHelper.styleCardItem(holder.itemView, isFirstInCard(position), isLastInCard(position));
            }
            boolean div = !isLastInCard(position);

            if (type == TYPE_HEADER) {
                HeaderCell cell = (HeaderCell) holder.itemView;
                if (position == mainHeaderRow) cell.setText(ru ? "Работа WS-Proxy и VPN" : "WS-Proxy & VPN");
                else if (position == proHeaderRow) cell.setText(ru ? "Для PRO (Тонкая настройка)" : "PRO Settings");
            } else if (type == TYPE_CHECK) {
                TextCheckCell cell = (TextCheckCell) holder.itemView;
                if (position == enableRow) {
                    cell.setTextAndCheck(ru ? "Включить встроенный WS-Proxy" : "Enable WS-Proxy",
                            PixelGramConfig.wsProxyEnabled, div);
                } else if (position == autoDisableVpnRow) {
                    cell.setTextAndCheck(ru ? "Отключать с VPN" : "Disable with VPN",
                            PixelGramConfig.wsProxyAutoDisableOnVpn, div);
                } else if (position == preferKwsRow) {
                    cell.setTextAndCheck(ru ? "Приоритет kws*.web.telegram.org" : "Prefer direct kws*.web.telegram.org",
                            PixelGramConfig.wsProxyPreferKws, div);
                } else if (position == tlsRow) {
                    cell.setTextAndCheck(ru ? "Отключить TLS для CF-зеркал (ws://)" : "Disable TLS for CF mirrors (ws://)",
                            PixelGramConfig.wsProxyDisableTls, div);
                }
            } else if (type == TYPE_SETTINGS) {
                TextSettingsCell cell = (TextSettingsCell) holder.itemView;
                if (position == statusRow) {
                    String vpnNote = WsProxyServer.isVpnActive() ? (ru ? " · VPN активен" : " · VPN active") : "";
                    cell.setTextAndValue(ru ? "Статус" : "Status",
                            WsProxyServer.getStatusText() + " · " + WsProxyServer.getActiveSessionCount() + vpnNote, div);
                } else if (position == restartRow) {
                    cell.setText(ru ? "Перезапустить прокси сейчас" : "Restart proxy now", div);
                } else if (position == tgProxyListRow) {
                    cell.setText(ru ? "Список прокси Telegram" : "Telegram Proxy List", div);
                } else if (position == customDomainRow) {
                    String val = TextUtils.isEmpty(PixelGramConfig.wsProxyCustomDomain) ? (ru ? "Авто" : "Auto") : PixelGramConfig.wsProxyCustomDomain;
                    cell.setTextAndValue(ru ? "Домен зеркала CF" : "Custom CF Mirror", val, div);
                } else if (position == portRow) {
                    cell.setTextAndValue(ru ? "Локальный порт" : "Local Port", String.valueOf(PixelGramConfig.wsProxyPort), div);
                } else if (position == timeoutRow) {
                    cell.setTextAndValue(ru ? "Таймаут подключения" : "Connect Timeout", PixelGramConfig.wsProxyConnectTimeoutMs + " ms", div);
                } else if (position == secretRow) {
                    cell.setTextAndValue(ru ? "Секрет (сменить)" : "Secret", shortSecret(), div);
                } else if (position == copyLinkRow) {
                    cell.setTextAndValue(ru ? "Копировать tg://proxy" : "Copy tg://proxy link", "127.0.0.1:" + WsProxyServer.getActivePort(), div);
                }
            } else if (type == TYPE_INFO) {
                TextInfoPrivacyCell cell = (TextInfoPrivacyCell) holder.itemView;
                if (position == mainInfoRow) {
                    cell.setText(buildProxyInfoText(ru));
                } else if (position == proInfoRow) {
                    cell.setText(ru
                            ? "PRO-настройки позволяют выбрать конкретный домен зеркала Cloudflare, таймаут рукопожатия или приоритет прямого шлюза Telegram."
                            : "PRO settings allow overriding the Cloudflare mirror domain, handshake timeout, and proxy secret.");
                }
            }
        }
    }
}
