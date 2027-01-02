package org.pixelgram.ui;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.pixelgram.PixelGramConfig;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Cells.HeaderCell;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

/**
 * Dedicated Ghost Mode screen in PixelGram with smooth animated switches.
 */
public class PixelGramGhostActivity extends BaseFragment {

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_CHECK = 1;
    private static final int TYPE_INFO = 2;
    private static final int TYPE_SETTINGS = 3;
    private static final int TYPE_SPACER = 4;

    private RecyclerListView listView;
    private ListAdapter listAdapter;

    private int rowCount;
    private int topSpacerRow;
    private int masterHeaderRow;
    private int masterRow;
    private int masterInfoRow;
    private int optionsHeaderRow;
    private int dontReadMsgRow;
    private int dontReadStoriesRow;
    private int dontOnlineRow;
    private int dontTypingRow;
    private int optionsSpacerRow;
    private int behaviorHeaderRow;
    private int markAfterActionRow;
    private int askStoryGhostRow;
    private int ghostHeaderIconRow;
    private int ghostListModeRow;
    private int exclusionsRow;
    private int bottomInfoRow;
    private int endSpacerRow;

    @Override
    public boolean onFragmentCreate() {
        super.onFragmentCreate();
        rowCount = 0;
        topSpacerRow = rowCount++;
        masterHeaderRow = rowCount++;
        masterRow = rowCount++;
        masterInfoRow = rowCount++;

        optionsHeaderRow = rowCount++;
        dontReadMsgRow = rowCount++;
        dontReadStoriesRow = rowCount++;
        dontOnlineRow = rowCount++;
        dontTypingRow = rowCount++;
        optionsSpacerRow = rowCount++;

        behaviorHeaderRow = rowCount++;
        markAfterActionRow = rowCount++;
        askStoryGhostRow = rowCount++;
        ghostHeaderIconRow = rowCount++;
        ghostListModeRow = rowCount++;
        exclusionsRow = rowCount++;
        bottomInfoRow = rowCount++;
        endSpacerRow = rowCount++;
        return true;
    }

    @Override
    public View createView(Context context) {
        boolean ru = PixelGramUiHelper.isRu();
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(org.pixelgram.ui.PixelGramI18n.tr("Режим призрака", "Ghost Mode"));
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
            showGhostSettingInfo(position);
            return true;
        });
        return fragmentView;
    }

    private void showGhostSettingInfo(int position) {
        android.app.Activity act = getParentActivity();
        if (act == null || act.isFinishing()) return;
        boolean ru = PixelGramUiHelper.isRu();
        String title = null;
        String desc = null;
        if (position == masterRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Включить режим призрака", "Enable Ghost Mode");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Одним нажатием включает или выключает все параметры невидимки ниже.", "Toggles all Ghost Mode stealth options at once.");
        } else if (position == dontReadMsgRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Не читать сообщения", "Don't mark messages read");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Вы можете открывать и читать чаты, но у собеседника сообщения останутся с одной галочкой.", "Lets you read chats without sending read receipts.");
        } else if (position == dontReadStoriesRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Не читать истории", "Don't mark stories read");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Скрывает ваш просмотр чужих историй — вы не появитесь в списке зрителей.", "Hides your views on stories.");
        } else if (position == dontOnlineRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Скрывать статус «в сети»", "Don't send online status");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Не отправляет сигнал «в сети» на сервер Telegram, пока вы пользуетесь приложением.", "Prevents sending online presence updates.");
        } else if (position == dontTypingRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Скрывать статус набора и ГС", "Hide typing & voice action");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Собеседник не увидит «печатает...» или «записывает голосовое/видеосообщение».", "Hides typing and recording indicators.");
        } else if (position == markAfterActionRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Читать после ответа", "Mark read after reply");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Автоматически отмечает чат прочитанным только после того, как вы отправите в него сообщение.", "Marks chat read only after you send a reply.");
        } else if (position == askStoryGhostRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Спрашивать скрытие в историях", "Prompt stealth on stories");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Если скрытие историй выключено, предлагает включить его перед открытием истории.", "Prompts to enable story stealth when opening a story.");
        } else if (position == ghostHeaderIconRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Иконка Призрака в шапке", "Ghost icon in chat list header");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Добавляет кнопку быстрого включения/выключения Призрака на верхнюю панель списка чатов.", "Adds a quick Ghost Mode toggle icon to the chat list ActionBar.");
        } else if (position == ghostListModeRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Режим списка чатов", "Chat list mode");
            desc = org.pixelgram.ui.PixelGramI18n.tr("«Исключения» — Призрак работает везде, кроме выбранных чатов. «Только для» — Призрак работает исключительно в выбранных чатах.", "\"Exclusions\" disables Ghost in picked chats. \"Only for\" enables Ghost exclusively in picked chats.");
        } else if (position == exclusionsRow) {
            boolean onlyMode = PixelGramConfig.ghostListMode == 1;
            title = onlyMode ? (org.pixelgram.ui.PixelGramI18n.tr("Призрак только для чатов", "Ghost only for chats")) : (org.pixelgram.ui.PixelGramI18n.tr("Исключения чатов", "Excluded Chats"));
            desc = onlyMode
                    ? (org.pixelgram.ui.PixelGramI18n.tr("Призрак будет активен только в выбранных чатах; во всех остальных чатах прочтение и онлайн работают как обычно.", "Ghost Mode is active only in the picked chats."))
                    : (org.pixelgram.ui.PixelGramI18n.tr("Выбор чатов, в которых Призрак отключается: прочтение и набор текста в них работают как обычно.", "Chats where Ghost Mode is disabled."));
        }
        if (title == null) return;
        PixelGramUiHelper.showCustomExplainDialog(act, title, desc, (c, after, l, t, rX, b, roles, p, tp, rect) -> {
            float midX = (l + rX) / 2f;
            float midY = (t + b) / 2f;
            if (position == masterRow) {
                p.setColor(after ? roles.primaryContainer : roles.surfaceContainerLowest);
                rect.set(l, t + org.telegram.messenger.AndroidUtilities.dp(6), rX, b - org.telegram.messenger.AndroidUtilities.dp(6));
                c.drawRoundRect(rect, org.telegram.messenger.AndroidUtilities.dp(10), org.telegram.messenger.AndroidUtilities.dp(10), p);
                tp.setTextSize(org.telegram.messenger.AndroidUtilities.dp(11.5f));
                tp.setColor(after ? roles.onPrimaryContainer : roles.onSurfaceVariant);
                c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("👻 Всё скрыто", "👻 All hidden")) : (org.pixelgram.ui.PixelGramI18n.tr("👁 Обычный режим", "👁 Normal mode")), midX, midY + org.telegram.messenger.AndroidUtilities.dp(4), tp);
            } else if (position == dontReadMsgRow) {
                p.setColor(after ? roles.primaryContainer : roles.surfaceContainerLowest);
                rect.set(l, t + org.telegram.messenger.AndroidUtilities.dp(10), rX, b - org.telegram.messenger.AndroidUtilities.dp(10));
                c.drawRoundRect(rect, org.telegram.messenger.AndroidUtilities.dp(10), org.telegram.messenger.AndroidUtilities.dp(10), p);
                tp.setTextSize(org.telegram.messenger.AndroidUtilities.dp(12));
                tp.setColor(after ? roles.onPrimaryContainer : roles.onSurfaceVariant);
                c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("✓ Не прочит.", "✓ Unread")) : (org.pixelgram.ui.PixelGramI18n.tr("✓✓ Прочитано", "✓✓ Read")), midX, midY + org.telegram.messenger.AndroidUtilities.dp(4), tp);
            } else if (position == dontReadStoriesRow) {
                float rad = org.telegram.messenger.AndroidUtilities.dp(20);
                p.setStyle(android.graphics.Paint.Style.STROKE);
                p.setStrokeWidth(org.telegram.messenger.AndroidUtilities.dp(2.5f));
                p.setColor(after ? roles.primary : roles.outline);
                c.drawCircle(midX, midY, rad, p);
                p.setStyle(android.graphics.Paint.Style.FILL);
                p.setColor(roles.surfaceContainerLowest);
                c.drawCircle(midX, midY, rad - org.telegram.messenger.AndroidUtilities.dp(4), p);
                tp.setTextSize(org.telegram.messenger.AndroidUtilities.dp(10));
                tp.setColor(after ? roles.primary : roles.onSurfaceVariant);
                c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("Скрыто", "Hidden")) : (org.pixelgram.ui.PixelGramI18n.tr("Просм.", "Seen")), midX, midY + org.telegram.messenger.AndroidUtilities.dp(3.5f), tp);
            } else if (position == dontOnlineRow) {
                p.setColor(roles.surfaceContainerLowest);
                rect.set(l, t + org.telegram.messenger.AndroidUtilities.dp(14), rX, b - org.telegram.messenger.AndroidUtilities.dp(14));
                c.drawRoundRect(rect, org.telegram.messenger.AndroidUtilities.dp(10), org.telegram.messenger.AndroidUtilities.dp(10), p);
                tp.setTextSize(org.telegram.messenger.AndroidUtilities.dp(11));
                tp.setColor(after ? roles.onSurfaceVariant : 0xFF4CAF50);
                c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("был(а) недавно", "last seen recently")) : (org.pixelgram.ui.PixelGramI18n.tr("● в сети", "● online")), midX, midY + org.telegram.messenger.AndroidUtilities.dp(4), tp);
            } else if (position == dontTypingRow) {
                p.setColor(roles.surfaceContainerLowest);
                rect.set(l, t + org.telegram.messenger.AndroidUtilities.dp(14), rX, b - org.telegram.messenger.AndroidUtilities.dp(14));
                c.drawRoundRect(rect, org.telegram.messenger.AndroidUtilities.dp(10), org.telegram.messenger.AndroidUtilities.dp(10), p);
                tp.setTextSize(org.telegram.messenger.AndroidUtilities.dp(11));
                tp.setColor(after ? roles.primary : roles.onSurfaceVariant);
                c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("Тишина (скрыто)", "Silent (hidden)")) : (org.pixelgram.ui.PixelGramI18n.tr("✎ печатает...", "✎ typing...")), midX, midY + org.telegram.messenger.AndroidUtilities.dp(4), tp);
            } else if (position == markAfterActionRow) {
                p.setColor(after ? roles.primaryContainer : roles.surfaceContainerLowest);
                rect.set(l, t + org.telegram.messenger.AndroidUtilities.dp(8), rX, b - org.telegram.messenger.AndroidUtilities.dp(8));
                c.drawRoundRect(rect, org.telegram.messenger.AndroidUtilities.dp(10), org.telegram.messenger.AndroidUtilities.dp(10), p);
                tp.setTextSize(org.telegram.messenger.AndroidUtilities.dp(10.5f));
                tp.setColor(after ? roles.onPrimaryContainer : roles.onSurfaceVariant);
                c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("Ответ → ✓✓", "Reply → ✓✓")) : (org.pixelgram.ui.PixelGramI18n.tr("Открыл → ✓✓", "Open → ✓✓")), midX, midY + org.telegram.messenger.AndroidUtilities.dp(4), tp);
            } else if (position == askStoryGhostRow) {
                p.setColor(after ? roles.primaryContainer : roles.surfaceContainerLowest);
                rect.set(l, t + org.telegram.messenger.AndroidUtilities.dp(8), rX, b - org.telegram.messenger.AndroidUtilities.dp(8));
                c.drawRoundRect(rect, org.telegram.messenger.AndroidUtilities.dp(10), org.telegram.messenger.AndroidUtilities.dp(10), p);
                tp.setTextSize(org.telegram.messenger.AndroidUtilities.dp(10.5f));
                tp.setColor(after ? roles.onPrimaryContainer : roles.onSurfaceVariant);
                c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("Спросить 👻?", "Ask 👻?")) : (org.pixelgram.ui.PixelGramI18n.tr("Сразу открыть", "Open directly")), midX, midY + org.telegram.messenger.AndroidUtilities.dp(4), tp);
            } else if (position == ghostHeaderIconRow) {
                p.setColor(roles.surfaceContainerLowest);
                rect.set(l, t + org.telegram.messenger.AndroidUtilities.dp(10), rX, t + org.telegram.messenger.AndroidUtilities.dp(40));
                c.drawRoundRect(rect, org.telegram.messenger.AndroidUtilities.dp(8), org.telegram.messenger.AndroidUtilities.dp(8), p);
                tp.setTextSize(org.telegram.messenger.AndroidUtilities.dp(11));
                tp.setColor(roles.onSurface);
                c.drawText(after ? "Telegram    👻  ⋮" : "Telegram         ⋮", midX, t + org.telegram.messenger.AndroidUtilities.dp(29), tp);
            } else {
                p.setColor(after ? roles.primaryContainer : roles.surfaceContainerLowest);
                rect.set(l, t + org.telegram.messenger.AndroidUtilities.dp(8), rX, b - org.telegram.messenger.AndroidUtilities.dp(8));
                c.drawRoundRect(rect, org.telegram.messenger.AndroidUtilities.dp(10), org.telegram.messenger.AndroidUtilities.dp(10), p);
                tp.setTextSize(org.telegram.messenger.AndroidUtilities.dp(10.5f));
                tp.setColor(after ? roles.onPrimaryContainer : roles.onSurfaceVariant);
                c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("Выбранные чаты ✓", "Selected chats ✓")) : (org.pixelgram.ui.PixelGramI18n.tr("Все чаты", "All chats")), midX, midY + org.telegram.messenger.AndroidUtilities.dp(4), tp);
            }
        });
    }

    private void onRowClick(View view, int position) {
        if (position == masterRow) {
            boolean next = PixelGramConfig.activeGhostCount() == 0;
            PixelGramConfig.setMasterGhostMode(next);
            PixelGramUiHelper.animateSwitch(view, next);
            PixelGramUiHelper.animateSwitchAt(listView, dontReadMsgRow, PixelGramConfig.dontReadMessages);
            PixelGramUiHelper.animateSwitchAt(listView, dontReadStoriesRow, PixelGramConfig.dontReadStories);
            PixelGramUiHelper.animateSwitchAt(listView, dontOnlineRow, PixelGramConfig.dontSendOnline);
            PixelGramUiHelper.animateSwitchAt(listView, dontTypingRow, PixelGramConfig.dontSendTyping);
        } else if (position == dontReadMsgRow) {
            PixelGramConfig.dontReadMessages = !PixelGramConfig.dontReadMessages;
            syncMasterAndSave(view, PixelGramConfig.dontReadMessages, false);
        } else if (position == dontReadStoriesRow) {
            PixelGramConfig.dontReadStories = !PixelGramConfig.dontReadStories;
            syncMasterAndSave(view, PixelGramConfig.dontReadStories, false);
        } else if (position == dontOnlineRow) {
            PixelGramConfig.dontSendOnline = !PixelGramConfig.dontSendOnline;
            syncMasterAndSave(view, PixelGramConfig.dontSendOnline, true);
        } else if (position == dontTypingRow) {
            PixelGramConfig.dontSendTyping = !PixelGramConfig.dontSendTyping;
            syncMasterAndSave(view, PixelGramConfig.dontSendTyping, false);
        } else if (position == markAfterActionRow) {
            PixelGramConfig.markReadAfterAction = !PixelGramConfig.markReadAfterAction;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.markReadAfterAction);
        } else if (position == askStoryGhostRow) {
            PixelGramConfig.askGhostOnStoryView = !PixelGramConfig.askGhostOnStoryView;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.askGhostOnStoryView);
        } else if (position == ghostHeaderIconRow) {
            PixelGramConfig.ghostHeaderIcon = !PixelGramConfig.ghostHeaderIcon;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.ghostHeaderIcon);
        } else if (position == ghostListModeRow) {
            boolean ru = PixelGramUiHelper.isRu();
            String[] modes = ru
                    ? new String[]{"Исключать выбранные чаты", "Призрак только для выбранных"}
                    : new String[]{"Exclude selected chats", "Ghost only for selected chats"};
            PixelGramUiHelper.showChoiceDialog(getParentActivity(),
                    org.pixelgram.ui.PixelGramI18n.tr("Режим списка чатов", "Chat List Mode"),
                    modes, PixelGramConfig.ghostListMode, idx -> {
                        PixelGramConfig.ghostListMode = idx;
                        PixelGramConfig.save();
                        if (listAdapter != null) listAdapter.notifyDataSetChanged();
                    });
        } else if (position == exclusionsRow) {
            PixelGramUiHelper.tapFeedback(view);
            boolean ru = PixelGramUiHelper.isRu();
            java.util.ArrayList<Long> initial = new java.util.ArrayList<>(PixelGramConfig.ghostExcludedChats);
            org.telegram.ui.UsersSelectActivity select = new org.telegram.ui.UsersSelectActivity(false, initial, 0);
            select.noChatTypes = true;
            select.allowSelf = false;
            select.allowBots = true;
            select.customTitle = PixelGramConfig.ghostListMode == 1
                    ? (org.pixelgram.ui.PixelGramI18n.tr("Призрак только для", "Ghost Only For"))
                    : (org.pixelgram.ui.PixelGramI18n.tr("Исключения Призрака", "Ghost Exclusions"));
            select.setDelegate((ids, flags) -> {
                PixelGramConfig.setGhostExcludedChats(ids);
                if (listAdapter != null) {
                    listAdapter.notifyItemChanged(exclusionsRow);
                }
            });
            presentFragment(select);
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (listAdapter != null) {
            listAdapter.notifyItemChanged(exclusionsRow);
        }
    }

    private void syncMasterAndSave(View tapped, boolean newVal, boolean toggledOnline) {
        PixelGramConfig.ghostMode = PixelGramConfig.activeGhostCount() > 0;
        PixelGramConfig.save();
        if (toggledOnline) {
            for (int a = 0; a < org.telegram.messenger.UserConfig.MAX_ACCOUNT_COUNT; a++) {
                if (!org.telegram.messenger.UserConfig.getInstance(a).isClientActivated()) continue;
                if (PixelGramConfig.dontSendOnline) {
                    org.pixelgram.ghost.GhostHelper.enforceOfflineIfEnabled(a);
                } else {
                    org.pixelgram.ghost.GhostHelper.restoreOnlineIfDisabled(a);
                }
            }
        }
        PixelGramUiHelper.animateSwitch(tapped, newVal);
        PixelGramUiHelper.animateSwitchAt(listView, masterRow, PixelGramConfig.activeGhostCount() > 0);
    }

    private boolean isFirstInCard(int pos) {
        return pos == masterHeaderRow || pos == optionsHeaderRow || pos == behaviorHeaderRow;
    }

    private boolean isLastInCard(int pos) {
        return pos == masterRow || pos == dontTypingRow || pos == exclusionsRow;
    }

    private class ListAdapter extends RecyclerListView.SelectionAdapter {
        private final Context mContext;

        ListAdapter(Context context) {
            mContext = context;
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            int t = holder.getItemViewType();
            return t == TYPE_CHECK || t == 3;
        }

        @Override
        public int getItemCount() {
            return rowCount;
        }

        @Override
        public int getItemViewType(int position) {
            if (position == topSpacerRow || position == optionsSpacerRow || position == endSpacerRow) {
                return TYPE_SPACER;
            }
            if (position == masterHeaderRow || position == optionsHeaderRow || position == behaviorHeaderRow) {
                return TYPE_HEADER;
            }
            if (position == masterInfoRow || position == bottomInfoRow) {
                return TYPE_INFO;
            }
            if (position == ghostListModeRow || position == exclusionsRow) {
                return TYPE_SETTINGS;
            }
            return TYPE_CHECK;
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
                case TYPE_SETTINGS:
                    view = new org.telegram.ui.Cells.TextSettingsCell(mContext);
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
            int type = holder.getItemViewType();
            if (type == TYPE_SPACER) return;
            boolean ru = PixelGramUiHelper.isRu();
            if (type == TYPE_HEADER || type == TYPE_CHECK || type == TYPE_SETTINGS) {
                PixelGramUiHelper.styleCardItem(holder.itemView, isFirstInCard(position), isLastInCard(position));
            }
            boolean div = !isLastInCard(position);

            if (type == TYPE_HEADER) {
                HeaderCell cell = (HeaderCell) holder.itemView;
                if (position == masterHeaderRow) cell.setText(org.pixelgram.ui.PixelGramI18n.tr("Быстрое управление", "Quick Control"));
                else if (position == optionsHeaderRow) cell.setText(org.pixelgram.ui.PixelGramI18n.tr("Что скрывать", "Stealth Options"));
                else if (position == behaviorHeaderRow) cell.setText(org.pixelgram.ui.PixelGramI18n.tr("Умные исключения", "Smart Exceptions"));
            } else if (type == TYPE_CHECK) {
                TextCheckCell cell = (TextCheckCell) holder.itemView;
                if (position == masterRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Включить режим призрака", "Enable Ghost Mode"),
                            PixelGramConfig.activeGhostCount() > 0, div);
                } else if (position == dontReadMsgRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Не читать сообщения", "Don't mark messages read"),
                            PixelGramConfig.dontReadMessages, div);
                } else if (position == dontReadStoriesRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Не читать истории", "Don't mark stories read"),
                            PixelGramConfig.dontReadStories, div);
                } else if (position == dontOnlineRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Скрывать статус «в сети»", "Don't send online status"),
                            PixelGramConfig.dontSendOnline, div);
                } else if (position == dontTypingRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Скрывать статус набора и ГС", "Hide typing & voice action"),
                            PixelGramConfig.dontSendTyping, div);
                } else if (position == markAfterActionRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Читать после ответа", "Mark read after reply"),
                            PixelGramConfig.markReadAfterAction, div);
                } else if (position == askStoryGhostRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Спрашивать скрытие в историях", "Prompt stealth on stories"),
                            PixelGramConfig.askGhostOnStoryView, div);
                } else if (position == ghostHeaderIconRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Иконка Призрака в шапке", "Ghost icon in header"),
                            PixelGramConfig.ghostHeaderIcon, div);
                }
            } else if (type == TYPE_SETTINGS) {
                org.telegram.ui.Cells.TextSettingsCell sc = (org.telegram.ui.Cells.TextSettingsCell) holder.itemView;
                if (position == ghostListModeRow) {
                    String modeVal = PixelGramConfig.ghostListMode == 1
                            ? (org.pixelgram.ui.PixelGramI18n.tr("Только для", "Only for"))
                            : (org.pixelgram.ui.PixelGramI18n.tr("Исключения", "Exclude"));
                    sc.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Режим списка чатов", "Chat list mode"), modeVal, div);
                } else {
                    int cnt = PixelGramConfig.ghostExcludedChats.size();
                    String lbl = PixelGramConfig.ghostListMode == 1
                            ? (org.pixelgram.ui.PixelGramI18n.tr("Призрак только для чатов", "Ghost only for chats"))
                            : (org.pixelgram.ui.PixelGramI18n.tr("Исключения чатов", "Excluded Chats"));
                    sc.setTextAndValue(lbl, String.valueOf(cnt), div);
                }
            } else if (type == TYPE_INFO) {
                TextInfoPrivacyCell cell = (TextInfoPrivacyCell) holder.itemView;
                if (position == masterInfoRow) {
                    cell.setText(org.pixelgram.ui.PixelGramI18n.tr("Одним переключателем включает или отключает все пункты ниже.", "Toggles all stealth options below at once."));
                } else if (position == bottomInfoRow) {
                    cell.setText(org.pixelgram.ui.PixelGramI18n.tr("«Читать после ответа» отметит чат прочитанным только после отправки сообщения. Если «Не читать истории» выключено, PixelGram предложит включить скрытый просмотр при открытии истории.", "Reads chat only after you send a reply. When story stealth is off, PixelGram offers stealth mode when opening a story."));
                }
            }
        }
    }
}
