package org.pixelgram.ui;

import android.app.Activity;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.pixelgram.PixelGramConfig;
import org.pixelgram.security.ChatLockManager;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Cells.HeaderCell;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

/**
 * Smooth Material 3 Expressive settings screen for per-chat lock.
 * Always gated behind existing passcode/biometrics via ChatLockManager.openSettingsWithAuth().
 */
public class PixelGramChatLockActivity extends BaseFragment {

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_CHECK = 1;
    private static final int TYPE_SETTINGS = 2;
    private static final int TYPE_INFO = 3;
    private static final int TYPE_SPACER = 4;

    private final long targetDialogId;

    private RecyclerListView listView;
    private ListAdapter listAdapter;

    private int rowCount;
    private int thisChatHeaderRow = -1;
    private int thisChatToggleRow = -1;
    private int thisChatSpacerRow = -1;

    private int bioHeaderRow;
    private int bioToggleRow;
    private int bioClassRow;
    private int bioSpacerRow;

    private int timerHeaderRow;
    private int lockOnBgRow;
    private int autoLockRow;
    private int changePinRow;
    private int removeAllRow;
    private int infoRow;

    public PixelGramChatLockActivity() {
        this(0L);
    }

    public PixelGramChatLockActivity(long dialogId) {
        this.targetDialogId = dialogId;
    }

    @Override
    public boolean onFragmentCreate() {
        super.onFragmentCreate();
        updateRows();
        return true;
    }

    private void updateRows() {
        rowCount = 0;
        if (targetDialogId != 0) {
            thisChatHeaderRow = rowCount++;
            thisChatToggleRow = rowCount++;
            thisChatSpacerRow = rowCount++;
        } else {
            thisChatHeaderRow = -1;
            thisChatToggleRow = -1;
            thisChatSpacerRow = -1;
        }
        bioHeaderRow = rowCount++;
        bioToggleRow = rowCount++;
        bioClassRow = rowCount++;
        bioSpacerRow = rowCount++;

        timerHeaderRow = rowCount++;
        lockOnBgRow = rowCount++;
        autoLockRow = rowCount++;
        changePinRow = rowCount++;
        removeAllRow = rowCount++;
        infoRow = rowCount++;
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(PixelGramI18n.t("lock_settings_action"));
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
        PixelGramUiHelper.configureListView(listView);
        listAdapter = new ListAdapter(context);
        listView.setAdapter(listAdapter);
        ((FrameLayout) fragmentView).addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        listView.setOnItemClickListener(this::onRowClick);
        return fragmentView;
    }

    private void onRowClick(View view, int position) {
        Activity act = getParentActivity();
        if (act == null || act.isFinishing()) return;

        if (position == thisChatToggleRow && targetDialogId != 0) {
            boolean nowLocked = ChatLockManager.toggleChatLockDirect(currentAccount, targetDialogId);
            PixelGramUiHelper.animateSwitch(view, nowLocked);
            Toast.makeText(act,
                    PixelGramI18n.t(nowLocked ? "chat_locked_toast" : "chat_unlocked_toast"),
                    Toast.LENGTH_SHORT).show();
        } else if (position == bioToggleRow) {
            PixelGramConfig.chatLockBiometric = !PixelGramConfig.chatLockBiometric;
            PixelGramConfig.saveChatLockPrefs();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.chatLockBiometric);
        } else if (position == bioClassRow) {
            String[] opts = new String[]{
                    PixelGramI18n.t("bio_class3"),
                    PixelGramI18n.t("bio_class2")
            };
            int cur = PixelGramConfig.chatLockBiometricClass3Only ? 0 : 1;
            PixelGramUiHelper.showChoiceDialog(act, PixelGramI18n.t("bio_class_title"), opts, cur, idx -> {
                PixelGramConfig.chatLockBiometricClass3Only = (idx == 0);
                PixelGramConfig.saveChatLockPrefs();
                refreshRow(bioClassRow);
            });
        } else if (position == lockOnBgRow) {
            PixelGramConfig.chatLockOnBackground = !PixelGramConfig.chatLockOnBackground;
            PixelGramConfig.saveChatLockPrefs();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.chatLockOnBackground);
        } else if (position == autoLockRow) {
            long[] values = ChatLockManager.AUTO_LOCK_VALUES;
            String[] opts = new String[values.length];
            int cur = 3;
            for (int i = 0; i < values.length; i++) {
                opts[i] = ChatLockManager.autoLockLabel(values[i]);
                if (PixelGramConfig.chatLockAutoLockMs == values[i]) cur = i;
            }
            PixelGramUiHelper.showChoiceDialog(act, PixelGramI18n.t("autolock_timer_title"), opts, cur, idx -> {
                PixelGramConfig.chatLockAutoLockMs = values[idx];
                PixelGramConfig.saveChatLockPrefs();
                refreshRow(autoLockRow);
            });
        } else if (position == changePinRow) {
            ChatLockManager.showSetPinDialog(act, () -> {
                Toast.makeText(act, PixelGramI18n.t("pin_updated_toast"), Toast.LENGTH_SHORT).show();
                if (listAdapter != null) listAdapter.notifyDataSetChanged();
            });
        } else if (position == removeAllRow) {
            ChatLockManager.showUnlockDialog(act, PixelGramI18n.t("confirm"), () -> {
                ChatLockManager.disableAll(currentAccount);
                Toast.makeText(act, PixelGramI18n.t("chat_unlocked_toast"), Toast.LENGTH_SHORT).show();
                finishFragment();
            }, null);
        }
    }

    private void refreshRow(int pos) {
        if (listAdapter != null && pos >= 0) {
            listAdapter.notifyItemChanged(pos);
        }
    }

    private boolean isHeader(int pos) {
        return pos == thisChatHeaderRow || pos == bioHeaderRow || pos == timerHeaderRow;
    }

    private boolean isSpacerOrInfo(int pos) {
        return pos == thisChatSpacerRow || pos == bioSpacerRow || pos == infoRow;
    }

    private boolean isLastInCard(int pos) {
        int next = pos + 1;
        return next >= rowCount || isHeader(next) || isSpacerOrInfo(next);
    }

    private class ListAdapter extends RecyclerListView.SelectionAdapter {
        private final Context ctx;

        ListAdapter(Context ctx) {
            this.ctx = ctx;
        }

        @Override
        public int getItemCount() {
            return rowCount;
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            int pos = holder.getAdapterPosition();
            return !isHeader(pos) && !isSpacerOrInfo(pos);
        }

        @Override
        public int getItemViewType(int position) {
            if (isHeader(position)) return TYPE_HEADER;
            if (position == thisChatToggleRow || position == bioToggleRow || position == lockOnBgRow) return TYPE_CHECK;
            if (position == infoRow) return TYPE_INFO;
            if (position == thisChatSpacerRow || position == bioSpacerRow) return TYPE_SPACER;
            return TYPE_SETTINGS;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v;
            if (viewType == TYPE_HEADER) {
                v = new HeaderCell(ctx);
            } else if (viewType == TYPE_CHECK) {
                v = new TextCheckCell(ctx);
            } else if (viewType == TYPE_INFO) {
                v = new TextInfoPrivacyCell(ctx);
            } else if (viewType == TYPE_SPACER) {
                View s = new View(ctx);
                s.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(12)));
                v = s;
            } else {
                v = new TextSettingsCell(ctx);
            }
            return new RecyclerListView.Holder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            int t = holder.getItemViewType();
            if (t == TYPE_SPACER) return;
            if (t == TYPE_INFO) {
                ((TextInfoPrivacyCell) holder.itemView).setText(PixelGramI18n.t("chat_lock_desc"));
                return;
            }

            boolean firstInCard = isHeader(position);
            boolean lastInCard = isLastInCard(position);
            boolean div = !lastInCard;
            PixelGramUiHelper.styleCardItem(holder.itemView, firstInCard, lastInCard);

            if (t == TYPE_HEADER) {
                HeaderCell hc = (HeaderCell) holder.itemView;
                if (position == thisChatHeaderRow) hc.setText(PixelGramI18n.t("lock_this_chat_hdr"));
                else if (position == bioHeaderRow) hc.setText(PixelGramI18n.t("bio_header"));
                else hc.setText(PixelGramI18n.t("timer_header"));
            } else if (t == TYPE_CHECK) {
                TextCheckCell tc = (TextCheckCell) holder.itemView;
                if (position == thisChatToggleRow) {
                    tc.setTextAndCheck(PixelGramI18n.t("lock_chat_action"), ChatLockManager.isLocked(targetDialogId), div);
                } else if (position == bioToggleRow) {
                    tc.setTextAndCheck(PixelGramI18n.t("bio_enable_label"), PixelGramConfig.chatLockBiometric, div);
                } else if (position == lockOnBgRow) {
                    tc.setTextAndCheck(PixelGramI18n.t("lock_on_bg_label"), PixelGramConfig.chatLockOnBackground, div);
                }
            } else if (t == TYPE_SETTINGS) {
                TextSettingsCell sc = (TextSettingsCell) holder.itemView;
                sc.setTextColor(PixelGramUiHelper.getRoles().onSurface);
                if (position == bioClassRow) {
                    sc.setTextAndValue(PixelGramI18n.t("bio_class_title"),
                            PixelGramConfig.chatLockBiometricClass3Only ? "Class 3" : "Class 2", div);
                } else if (position == autoLockRow) {
                    sc.setTextAndValue(PixelGramI18n.t("autolock_timer_title"),
                            ChatLockManager.autoLockLabel(PixelGramConfig.chatLockAutoLockMs), div);
                } else if (position == changePinRow) {
                    String typeTag = PixelGramConfig.chatLockType == 1 ? "PIN 6"
                            : (PixelGramConfig.chatLockType == 2 ? PixelGramI18n.t("pass_short") : "PIN 4");
                    sc.setTextAndValue(PixelGramI18n.t("change_pin_short"), typeTag, div);
                } else if (position == removeAllRow) {
                    sc.setTextColor(0xFFE53935);
                    sc.setText(PixelGramI18n.t("remove_all_locks"), div);
                }
            }
        }
    }
}
