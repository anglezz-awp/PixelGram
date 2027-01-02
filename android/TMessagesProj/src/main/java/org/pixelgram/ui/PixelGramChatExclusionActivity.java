package org.pixelgram.ui;

import android.content.Context;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.pixelgram.PixelGramConfig;
import org.pixelgram.pixel.PixelMotion;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

import java.util.ArrayList;
import java.util.List;

/**
 * Lets the user exclude specific chats from Spy Mode or Ghost Mode.
 */
public class PixelGramChatExclusionActivity extends BaseFragment {

    public static final int MODE_SPY = 0;
    public static final int MODE_GHOST = 1;

    private final int mode;
    private RecyclerListView listView;
    private Adapter adapter;
    private final List<Long> dialogIds = new ArrayList<>();
    private final List<String> dialogTitles = new ArrayList<>();

    public PixelGramChatExclusionActivity(int mode) {
        this.mode = mode;
    }

    @Override
    public boolean onFragmentCreate() {
        super.onFragmentCreate();
        loadDialogs();
        return true;
    }

    private void loadDialogs() {
        dialogIds.clear();
        dialogTitles.clear();
        ArrayList<org.telegram.tlgen.TLGen_Dialog> dialogs = getMessagesController().getAllDialogs();
        for (int i = 0; i < dialogs.size(); i++) {
            org.telegram.tlgen.TLGen_Dialog d = dialogs.get(i);
            if (d == null || d.id == 0) continue;
            String title = null;
            if (d.id > 0) {
                org.telegram.tlgen.TLGen_User u = getMessagesController().getUser(d.id);
                if (u != null) title = UserObject.getUserName(u);
            } else if (org.telegram.messenger.DialogObject.isEncryptedDialog(d.id)) {
                TLRPC.EncryptedChat ec = getMessagesController().getEncryptedChat(org.telegram.messenger.DialogObject.getEncryptedChatId(d.id));
                if (ec != null) {
                    org.telegram.tlgen.TLGen_User eu = getMessagesController().getUser(ec.user_id);
                    if (eu != null) title = "🔒 " + UserObject.getUserName(eu);
                }
            } else {
                org.telegram.tlgen.TLGen_Chat c = getMessagesController().getChat(-d.id);
                if (c != null && !TextUtils.isEmpty(c.title)) title = c.title;
            }
            if (TextUtils.isEmpty(title)) title = "ID " + d.id;
            dialogIds.add(d.id);
            dialogTitles.add(title);
        }
    }

    @Override
    public View createView(Context context) {
        boolean ru = PixelGramUiHelper.isRu();
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(mode == MODE_SPY
                ? (org.pixelgram.ui.PixelGramI18n.tr("Исключения Шпиона", "Spy Exclusions"))
                : (PixelGramConfig.ghostListMode == 1
                        ? (org.pixelgram.ui.PixelGramI18n.tr("Призрак: только для выбранных", "Ghost: only selected"))
                        : (org.pixelgram.ui.PixelGramI18n.tr("Исключения Призрака", "Ghost Exclusions"))));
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

        listView.setOnItemClickListener((v, pos) -> {
            if (pos >= 0 && pos < dialogIds.size()) {
                long did = dialogIds.get(pos);
                if (mode == MODE_SPY) {
                    PixelGramConfig.toggleSpyExcluded(did);
                    PixelGramUiHelper.animateSwitch(v, PixelGramConfig.isSpyExcluded(did));
                } else {
                    PixelGramConfig.toggleGhostExcluded(did);
                    PixelGramUiHelper.animateSwitch(v, PixelGramConfig.ghostExcludedChats.contains(did));
                }
            }
        });

        return fragmentView;
    }

    private class Adapter extends RecyclerListView.SelectionAdapter {
        private final Context mContext;

        Adapter(Context context) {
            mContext = context;
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            return true;
        }

        @Override
        public int getItemCount() {
            return dialogIds.size();
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            TextCheckCell cell = new TextCheckCell(mContext);
            PixelMotion.attachPressSpring(cell);
            cell.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return new RecyclerListView.Holder(cell);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            TextCheckCell cell = (TextCheckCell) holder.itemView;
            long did = dialogIds.get(position);
            boolean checked = mode == MODE_SPY ? PixelGramConfig.isSpyExcluded(did) : PixelGramConfig.ghostExcludedChats.contains(did);
            PixelGramUiHelper.styleCardItem(cell, position == 0, position == dialogIds.size() - 1);
            cell.setTextAndCheck(dialogTitles.get(position), checked, position < dialogIds.size() - 1);
        }
    }
}
