package org.pixelgram.ui;

import android.content.Context;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.pixelgram.PixelGramConfig;
import org.pixelgram.linkguard.LinkGuard;
import org.pixelgram.pixel.PixelMotion;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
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
import org.telegram.ui.web.WebBrowserSettings;

/**
 * PixelGram Security & In-App Browser settings screen (LinkGuard + Safe WebView browser).
 */
public class PixelGramSecurityActivity extends BaseFragment {

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_CHECK = 1;
    private static final int TYPE_SETTINGS = 2;
    private static final int TYPE_INFO = 3;
    private static final int TYPE_SPACER = 4;

    private RecyclerListView listView;
    private ListAdapter listAdapter;

    private int rowCount;
    private int browserHeaderRow;
    private int forceInAppRow;
    private int blockDangerRedirectsRow;
    private int tgBrowserSettingsRow;
    private int browserSpacerRow;

    private int lgHeaderRow;
    private int lgEnableRow;
    private int lgShowModeRow;
    private int lgCleanTrackersRow;
    private int lgCleanOutgoingRow;
    private int lgAggressiveCleanRow;
    private int lgExpandShortRow;
    private int lgRdapRow;
    private int lgWhitelistRow;
    private int lgUpdateDbRow;
    private boolean lgUpdateInFlight = false;
    private int infoRow;

    @Override
    public boolean onFragmentCreate() {
        super.onFragmentCreate();
        updateRows();
        return true;
    }

    private void updateRows() {
        rowCount = 0;
        browserHeaderRow = rowCount++;
        forceInAppRow = rowCount++;
        blockDangerRedirectsRow = rowCount++;
        tgBrowserSettingsRow = rowCount++;
        browserSpacerRow = rowCount++;

        lgHeaderRow = rowCount++;
        lgEnableRow = rowCount++;
        lgShowModeRow = rowCount++;
        lgExpandShortRow = rowCount++;
        lgRdapRow = rowCount++;
        lgCleanTrackersRow = rowCount++;
        lgCleanOutgoingRow = rowCount++;
        lgAggressiveCleanRow = rowCount++;
        lgWhitelistRow = rowCount++;
        lgUpdateDbRow = rowCount++;
        infoRow = rowCount++;
    }

    @Override
    public View createView(Context context) {
        boolean ru = PixelGramUiHelper.isRu();
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(ru ? "Браузер и защита" : "Browser & Security");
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

        listView.setOnItemClickListener((v, position) -> onRowClick(v, position));
        listView.setOnItemLongClickListener((v, position) -> {
            showSecuritySettingInfo(position);
            return true;
        });
        return fragmentView;
    }

    private void showSecuritySettingInfo(int position) {
        android.app.Activity act = getParentActivity();
        if (act == null || act.isFinishing()) return;
        boolean ru = PixelGramUiHelper.isRu();
        String title = null;
        String desc = null;
        if (position == forceInAppRow) {
            title = ru ? "Открывать ссылки во встроенном браузере" : "Open links in in-app browser";
            desc = ru ? "Перехватывает внешние ссылки и открывает их внутри защищённого встроенного браузера Telegram/PixelGram." : "Opens external links inside the built-in browser.";
        } else if (position == blockDangerRedirectsRow) {
            title = ru ? "Блокировать опасные редиректы" : "Block dangerous redirects";
            desc = ru ? "Предотвращает скрытые перенаправления на фишинговые, вредоносные и небезопасные домены." : "Blocks suspicious redirects to phishing or malicious domains.";
        } else if (position == tgBrowserSettingsRow) {
            title = ru ? "Настройки браузера Telegram" : "Telegram Browser Settings";
            desc = ru ? "Открывает встроенные настройки браузера Telegram (история, кэш, движок)." : "Opens native Telegram browser settings.";
        } else if (position == lgEnableRow) {
            title = ru ? "Включить LinkGuard" : "Enable LinkGuard";
            desc = ru ? "Антифишинговый модуль: проверяет каждую ссылку перед открытием, предупреждает о подмене доменов и трекерах." : "Anti-phishing guard that inspects links before opening.";
        } else if (position == lgShowModeRow) {
            title = ru ? "Когда показывать карточку" : "When to show card";
            desc = ru ? "Определяет, показывать ли окно проверки LinkGuard для всех ссылок или только для подозрительных." : "Controls whether LinkGuard dialog appears for all links or only suspicious ones.";
        } else if (position == lgExpandShortRow) {
            title = ru ? "Раскрывать короткие ссылки" : "Expand short URLs";
            desc = ru ? "Автоматически разворачивает сокращённые ссылки (bit.ly, clck.ru, t.co и т.д.) до конечного адреса." : "Resolves shortened URLs to their final destination before opening.";
        } else if (position == lgRdapRow) {
            title = ru ? "Проверять возраст домена (RDAP)" : "Check domain age (RDAP)";
            desc = ru ? "Запрашивает дату регистрации домена и предупреждает, если сайт создан совсем недавно (частый признак фишинга)." : "Checks domain registration age via RDAP.";
        } else if (position == lgCleanTrackersRow) {
            title = ru ? "Очищать трекеры при открытии" : "Strip trackers on open";
            desc = ru ? "Удаляет UTM-метки и рекламные трекеры (utm_*, fbclid, gclid и т.д.) из ссылок перед открытием." : "Strips tracking parameters from URLs before opening.";
        } else if (position == lgCleanOutgoingRow) {
            title = ru ? "Очищать трекеры при отправке" : "Strip trackers on send";
            desc = ru ? "Автоматически удаляет трекинг-параметры из ссылок, которые вы отправляете в чаты." : "Automatically strips tracking parameters from outgoing links.";
        } else if (position == lgAggressiveCleanRow) {
            title = ru ? "Агрессивная очистка параметров" : "Aggressive parameter stripping";
            desc = ru ? "Удаляет дополнительные реферальные и аналитические параметры, оставляя только чистый адрес." : "Removes additional tracking/referral query parameters.";
        } else if (position == lgWhitelistRow) {
            title = ru ? "Белый список доменов" : "Domain Whitelist";
            desc = ru ? "Список доверенных сайтов, для которых LinkGuard не будет показывать предупреждения." : "Trusted domains skipped by LinkGuard alerts.";
        } else if (position == lgUpdateDbRow) {
            title = ru ? "Обновить базу фишинга" : "Update Phishing Database";
            desc = ru ? "Загружает свежие списки опасных и фишинговых доменов." : "Downloads latest phishing domain blocklists.";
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
            if (position == forceInAppRow) {
                c.drawText(after ? (ru ? "Внутри PixelGram ✓" : "In-App Browser ✓") : (ru ? "Внешний Chrome" : "External Browser"), midX, midY + AndroidUtilities.dp(4), tp);
            } else if (position == blockDangerRedirectsRow) {
                c.drawText(after ? (ru ? "🛡 Редирект остановлен" : "🛡 Redirect blocked") : (ru ? "⚠ Скрытый переход" : "⚠ Silent redirect"), midX, midY + AndroidUtilities.dp(4), tp);
            } else if (position == lgShowModeRow) {
                c.drawText(after ? (ru ? "Карточка: домен+риск" : "Card: domain+risk") : (ru ? "Сразу открыть" : "Open directly"), midX, midY + AndroidUtilities.dp(4), tp);
            } else if (position == lgExpandShortRow) {
                c.drawText(after ? "example.com/page" : "bit.ly/3xYz...", midX, midY + AndroidUtilities.dp(4), tp);
            } else if (position == lgRdapRow) {
                c.drawText(after ? (ru ? "Домену 2 дня ⚠" : "Age: 2 days ⚠") : (ru ? "Возраст скрыт" : "Unknown age"), midX, midY + AndroidUtilities.dp(4), tp);
            } else if (position == lgCleanTrackersRow || position == lgCleanOutgoingRow || position == lgAggressiveCleanRow) {
                c.drawText(after ? "site.com/item ✓" : "site.com/?utm=1&fb=", midX, midY + AndroidUtilities.dp(4), tp);
            } else if (position == lgWhitelistRow) {
                c.drawText(after ? (ru ? "Доверенные: +1 ✓" : "Trusted: +1 ✓") : (ru ? "Проверять все" : "Check all"), midX, midY + AndroidUtilities.dp(4), tp);
            } else if (position == lgUpdateDbRow) {
                c.drawText(after ? (ru ? "База обновлена ✓" : "DB updated ✓") : (ru ? "Старая база" : "Old list"), midX, midY + AndroidUtilities.dp(4), tp);
            } else {
                c.drawText(after ? (ru ? "🛡 Защита ON" : "🛡 LinkGuard ON") : (ru ? "Без проверки" : "No check"), midX, midY + AndroidUtilities.dp(4), tp);
            }
        });
    }

    private void onRowClick(View view, int position) {
        boolean ru = PixelGramUiHelper.isRu();
        if (position == forceInAppRow) {
            PixelGramConfig.forceInAppBrowser = !PixelGramConfig.forceInAppBrowser;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.forceInAppBrowser);
        } else if (position == blockDangerRedirectsRow) {
            PixelGramConfig.browserBlockDangerousRedirects = !PixelGramConfig.browserBlockDangerousRedirects;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.browserBlockDangerousRedirects);
        } else if (position == tgBrowserSettingsRow) {
            PixelGramUiHelper.tapFeedback(view);
            presentFragment(new WebBrowserSettings(null));
        } else if (position == lgEnableRow) {
            PixelGramConfig.linkGuardEnabled = !PixelGramConfig.linkGuardEnabled;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.linkGuardEnabled);
        } else if (position == lgShowModeRow) {
            String[] items = ru
                    ? new String[]{"При подозрении", "Всегда (разбор каждой ссылки)"}
                    : new String[]{"If suspicious", "Always (inspect every link)"};
            PixelGramUiHelper.showChoiceDialog(getParentActivity(),
                    ru ? "Показывать предупреждение" : "Show Breakdown",
                    items, PixelGramConfig.linkGuardShowMode, idx -> {
                        PixelGramConfig.linkGuardShowMode = idx;
                        PixelGramConfig.save();
                        PixelGramUiHelper.updateSettingsValueAt(listView, lgShowModeRow,
                                ru ? "Показывать предупреждение" : "Show warning", items[idx], true);
                    });
        } else if (position == lgCleanTrackersRow) {
            PixelGramConfig.linkGuardCleanOnOpen = !PixelGramConfig.linkGuardCleanOnOpen;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.linkGuardCleanOnOpen);
        } else if (position == lgCleanOutgoingRow) {
            PixelGramConfig.linkGuardCleanOutgoing = !PixelGramConfig.linkGuardCleanOutgoing;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.linkGuardCleanOutgoing);
        } else if (position == lgAggressiveCleanRow) {
            PixelGramConfig.linkGuardAggressive = !PixelGramConfig.linkGuardAggressive;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.linkGuardAggressive);
        } else if (position == lgExpandShortRow) {
            PixelGramConfig.linkGuardExpandShort = !PixelGramConfig.linkGuardExpandShort;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.linkGuardExpandShort);
        } else if (position == lgRdapRow) {
            PixelGramConfig.linkGuardCheckAge = !PixelGramConfig.linkGuardCheckAge;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.linkGuardCheckAge);
        } else if (position == lgWhitelistRow) {
            showWhitelistDialog();
        } else if (position == lgUpdateDbRow) {
            if (lgUpdateInFlight) {
                return;
            }
            lgUpdateInFlight = true;
            PixelGramUiHelper.tapFeedback(view);
            BulletinFactory.of(this).createSimpleBulletin(R.raw.ic_download,
                    ru ? "Обновление базы LinkGuard..." : "Updating LinkGuard DB...").show();
            LinkGuard.updateDatabase(true, () -> {
                lgUpdateInFlight = false;
                if (fragmentView != null && listAdapter != null) {
                    listAdapter.notifyItemChanged(lgUpdateDbRow);
                    listAdapter.notifyItemChanged(infoRow);
                }
            });
        }
    }

    private void showWhitelistDialog() {
        if (getParentActivity() == null) return;
        boolean ru = PixelGramUiHelper.isRu();
        java.util.List<String> list = new java.util.ArrayList<>(PixelGramConfig.linkGuardWhitelist);
        java.util.Collections.sort(list);
        String[] choices = new String[list.size() + 1];
        choices[0] = ru ? "+ Добавить домен" : "+ Add domain";
        for (int i = 0; i < list.size(); i++) {
            choices[i + 1] = (ru ? "Удалить: " : "Remove: ") + list.get(i);
        }
        new AlertDialog.Builder(getParentActivity())
                .setTitle(ru ? "Исключения LinkGuard" : "LinkGuard Exceptions")
                .setItems(choices, (d, which) -> {
                    if (which == 0) {
                        PixelGramUiHelper.showInputDialog(getParentActivity(),
                                ru ? "Добавить домен" : "Add domain",
                                "example.com", "",
                                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI,
                                raw -> {
                                    String clean = raw.toLowerCase(java.util.Locale.US)
                                            .replace("https://", "").replace("http://", "")
                                            .split("/")[0].replaceAll("^www\\.", "").trim();
                                    if (!clean.isEmpty() && clean.contains(".")) {
                                        PixelGramConfig.linkGuardWhitelist.add(clean);
                                        PixelGramConfig.save();
                                        if (listAdapter != null) listAdapter.notifyItemChanged(lgWhitelistRow);
                                    }
                                });
                    } else {
                        String target = list.get(which - 1);
                        PixelGramConfig.linkGuardWhitelist.remove(target);
                        PixelGramConfig.save();
                        if (listAdapter != null) listAdapter.notifyItemChanged(lgWhitelistRow);
                    }
                })
                .setNegativeButton(ru ? "Закрыть" : "Close", null)
                .show();
    }

    private boolean isFirstInCard(int position) {
        return position == browserHeaderRow || position == lgHeaderRow;
    }

    private boolean isLastInCard(int position) {
        return position == tgBrowserSettingsRow || position == lgUpdateDbRow;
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
            if (position == browserHeaderRow || position == lgHeaderRow) return TYPE_HEADER;
            if (position == browserSpacerRow) return TYPE_SPACER;
            if (position == infoRow) return TYPE_INFO;
            if (position == tgBrowserSettingsRow || position == lgShowModeRow
                    || position == lgWhitelistRow || position == lgUpdateDbRow) return TYPE_SETTINGS;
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
                case TYPE_SETTINGS:
                    v = new TextSettingsCell(mContext);
                    PixelMotion.attachPressSpring(v);
                    break;
                case TYPE_INFO:
                    v = new TextInfoPrivacyCell(mContext);
                    break;
                case TYPE_SPACER:
                    v = new View(mContext);
                    v.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(10)));
                    return new RecyclerListView.Holder(v);
                case TYPE_CHECK:
                default:
                    v = new TextCheckCell(mContext);
                    PixelMotion.attachPressSpring(v);
                    break;
            }
            v.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return new RecyclerListView.Holder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            boolean ru = PixelGramUiHelper.isRu();
            int t = holder.getItemViewType();
            if (t == TYPE_SPACER) return;
            if (t != TYPE_INFO) {
                PixelGramUiHelper.styleCardItem(holder.itemView, isFirstInCard(position), isLastInCard(position));
            }
            boolean div = !isLastInCard(position);

            if (t == TYPE_HEADER) {
                ((HeaderCell) holder.itemView).setText(position == browserHeaderRow
                        ? (ru ? "Встроенный браузер Telegram" : "Built-in Telegram Browser")
                        : (ru ? "Защита ссылок (LinkGuard)" : "LinkGuard Protection"));
            } else if (t == TYPE_CHECK) {
                TextCheckCell tc = (TextCheckCell) holder.itemView;
                if (position == forceInAppRow) {
                    tc.setTextAndCheck(ru ? "Открывать ссылки внутри PixelGram" : "Open links inside PixelGram",
                            PixelGramConfig.forceInAppBrowser, div);
                } else if (position == blockDangerRedirectsRow) {
                    tc.setTextAndCheck(ru ? "Блокировать опасные переходы и APK в браузере" : "Block dangerous redirects in browser",
                            PixelGramConfig.browserBlockDangerousRedirects, div);
                } else if (position == lgEnableRow) {
                    tc.setTextAndCheck(ru ? "Проверять ссылки перед открытием" : "Check links before opening",
                            PixelGramConfig.linkGuardEnabled, div);
                } else if (position == lgExpandShortRow) {
                    tc.setTextAndCheck(ru ? "Раскрывать короткие ссылки" : "Expand short links",
                            PixelGramConfig.linkGuardExpandShort, div);
                } else if (position == lgRdapRow) {
                    tc.setTextAndCheck(ru ? "Проверка возраста домена (RDAP)" : "Check domain age (RDAP)",
                            PixelGramConfig.linkGuardCheckAge, div);
                } else if (position == lgCleanTrackersRow) {
                    tc.setTextAndCheck(ru ? "Чистить метки при переходе" : "Strip tracking params on open",
                            PixelGramConfig.linkGuardCleanOnOpen, div);
                } else if (position == lgCleanOutgoingRow) {
                    tc.setTextAndCheck(ru ? "Чистить метки в моих сообщениях" : "Strip trackers in outgoing messages",
                            PixelGramConfig.linkGuardCleanOutgoing, div);
                } else if (position == lgAggressiveCleanRow) {
                    tc.setTextAndCheck(ru ? "Агрессивная чистка меток (ref, si, spm)" : "Aggressive tracker stripping",
                            PixelGramConfig.linkGuardAggressive, div);
                }
            } else if (t == TYPE_SETTINGS) {
                TextSettingsCell sc = (TextSettingsCell) holder.itemView;
                if (position == tgBrowserSettingsRow) {
                    sc.setText(ru ? "Параметры браузера (Кэш, Cookies, Исключения)" : "Telegram Browser Settings", div);
                } else if (position == lgShowModeRow) {
                    String m = PixelGramConfig.linkGuardShowMode >= 1
                            ? (ru ? "Всегда" : "Always")
                            : (ru ? "При подозрении" : "Suspicious");
                    sc.setTextAndValue(ru ? "Показывать разбор" : "Show Breakdown", m, div);
                } else if (position == lgWhitelistRow) {
                    int n = PixelGramConfig.linkGuardWhitelist.size();
                    sc.setTextAndValue(ru ? "Исключения (Домены)" : "Exceptions (Whitelist)",
                            n > 0 ? String.valueOf(n) : (ru ? "Пусто" : "Empty"), div);
                } else if (position == lgUpdateDbRow) {
                    sc.setTextAndValue(ru ? "Обновить базу угроз LGDB" : "Update LGDB Threat Feed",
                            PixelGramConfig.linkGuardDbEntries > 0 ? String.valueOf(PixelGramConfig.linkGuardDbEntries) : "", div);
                }
            } else if (t == TYPE_INFO) {
                ((TextInfoPrivacyCell) holder.itemView).setText(LinkGuard.getDatabaseStatusText());
            }
        }
    }
}
