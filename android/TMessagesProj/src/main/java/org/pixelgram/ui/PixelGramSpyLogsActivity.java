package org.pixelgram.ui;

import android.app.Activity;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.pixelgram.ghost.GhostStore;
import org.pixelgram.pixel.PixelHaptics;
import org.pixelgram.pixel.PixelMotion;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenu;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Spy Activity Log viewer: displays recorded message read timestamps and contact online/last-seen history.
 */
public class PixelGramSpyLogsActivity extends BaseFragment {

    private RecyclerListView listView;
    private LogAdapter adapter;
    private TextView emptyView;
    private final List<GhostStore.ActivityLogEntry> entries = new ArrayList<>();
    private String currentFilter = "all"; // "all", "read", "online"

    @Override
    public boolean onFragmentCreate() {
        super.onFragmentCreate();
        reloadData();
        return true;
    }

    private final java.util.concurrent.atomic.AtomicInteger loadGeneration = new java.util.concurrent.atomic.AtomicInteger(0);

    private void reloadData() {
        final int gen = loadGeneration.incrementAndGet();
        final String filter = currentFilter;
        Utilities.globalQueue.postRunnable(() -> {
            List<GhostStore.ActivityLogEntry> loaded = GhostStore.getActivityLogsSync(currentAccount, filter, 300);
            AndroidUtilities.runOnUIThread(() -> {
                if (fragmentView == null || getParentActivity() == null || loadGeneration.get() != gen) {
                    return;
                }
                entries.clear();
                entries.addAll(loaded);
                if (adapter != null) adapter.notifyDataSetChanged();
                if (emptyView != null) {
                    emptyView.setVisibility(entries.isEmpty() ? View.VISIBLE : View.GONE);
                }
            });
        });
    }

    @Override
    public View createView(Context context) {
        boolean ru = PixelGramUiHelper.isRu();
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(org.pixelgram.ui.PixelGramI18n.tr("Журнал активности", "Activity Log"));
        ActionBarMenu menu = actionBar.createMenu();
        menu.addItem(1, R.drawable.ic_ab_other);
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                } else if (id == 1) {
                    showFilterAndClearMenu();
                }
            }
        });

        fragmentView = new FrameLayout(context);
        PixelGramUiHelper.applyActionBarAndCanvas(actionBar, fragmentView);

        listView = new RecyclerListView(context);
        PixelGramUiHelper.configureListView(listView);
        listView.setLayoutManager(new LinearLayoutManager(context));
        adapter = new LogAdapter(context);
        listView.setAdapter(adapter);
        ((FrameLayout) fragmentView).addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        emptyView = new TextView(context);
        emptyView.setText(org.pixelgram.ui.PixelGramI18n.tr("Журнал пока пуст.\nЗдесь будут фиксироваться даты прочтения ваших сообщений и время последнего онлайна контактов.", "Log is empty.\nRead timestamps and contact online/offline events will appear here."));
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setTextSize(15);
        emptyView.setPadding(AndroidUtilities.dp(32), 0, AndroidUtilities.dp(32), 0);
        emptyView.setTextColor(PixelGramUiHelper.getRoles().onSurfaceVariant);
        emptyView.setVisibility(entries.isEmpty() ? View.VISIBLE : View.GONE);
        ((FrameLayout) fragmentView).addView(emptyView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        listView.setOnItemClickListener((v, pos) -> {
            if (pos >= 0 && pos < entries.size()) {
                PixelGramUiHelper.tapFeedback(v);
                GhostStore.ActivityLogEntry e = entries.get(pos);
                if (e.peerId != 0) {
                    android.os.Bundle args = new android.os.Bundle();
                    boolean openOk = false;
                    if (org.telegram.messenger.DialogObject.isEncryptedDialog(e.peerId)) {
                        org.telegram.tgnet.TLRPC.EncryptedChat ec = getMessagesController().getEncryptedChat(
                                org.telegram.messenger.DialogObject.getEncryptedChatId(e.peerId));
                        if (ec != null && ec.user_id != 0) {
                            args.putLong("user_id", ec.user_id);
                            openOk = presentFragment(new org.telegram.ui.ProfileActivity(args));
                        }
                    } else if (e.peerId > 0) {
                        if (getMessagesController().getUser(e.peerId) != null) {
                            args.putLong("user_id", e.peerId);
                            openOk = presentFragment(new org.telegram.ui.ProfileActivity(args));
                        }
                    } else {
                        if (getMessagesController().getChat(-e.peerId) != null) {
                            args.putLong("chat_id", -e.peerId);
                            openOk = presentFragment(new org.telegram.ui.ProfileActivity(args));
                        }
                    }
                    if (!openOk) {
                        String dt = new SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault()).format(new Date(e.eventTimeSec * 1000L));
                        AndroidUtilities.addToClipboard(e.peerName + " • " + e.detail + " • " + dt);
                        BulletinFactory.of(this).createSimpleBulletin(R.raw.copy,
                                org.pixelgram.ui.PixelGramI18n.tr("Профиль недоступен — запись скопирована", "Profile unavailable — entry copied")).show();
                    }
                } else {
                    String dt = new SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault()).format(new Date(e.eventTimeSec * 1000L));
                    AndroidUtilities.addToClipboard(e.peerName + " • " + e.detail + " • " + dt);
                    BulletinFactory.of(this).createSimpleBulletin(R.raw.copy,
                            org.pixelgram.ui.PixelGramI18n.tr("Запись скопирована", "Entry copied")).show();
                }
            }
        });
        listView.setOnItemLongClickListener((v, pos) -> {
            if (pos >= 0 && pos < entries.size()) {
                PixelHaptics.tick(v);
                GhostStore.ActivityLogEntry e = entries.get(pos);
                String dt = new SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault()).format(new Date(e.eventTimeSec * 1000L));
                AndroidUtilities.addToClipboard(e.peerName + " • " + e.detail + " • " + dt);
                BulletinFactory.of(this).createSimpleBulletin(R.raw.copy,
                        org.pixelgram.ui.PixelGramI18n.tr("Запись скопирована", "Entry copied")).show();
                return true;
            }
            return false;
        });

        return fragmentView;
    }

    private void showFilterAndClearMenu() {
        Activity act = getParentActivity();
        if (act == null || act.isFinishing()) return;
        boolean ru = PixelGramUiHelper.isRu();
        String[] opts = ru
                ? new String[]{"Показать всё", "Только прочтения сообщений", "Только онлайн / последний вход", "Очистить журнал"}
                : new String[]{"Show all", "Only read timestamps", "Only online / last seen", "Clear log"};
        int selectedIdx = "read".equals(currentFilter) ? 1 : ("online".equals(currentFilter) ? 2 : 0);
        PixelGramUiHelper.showChoiceDialog(act, org.pixelgram.ui.PixelGramI18n.tr("Фильтр журнала", "Filter Log"), opts, selectedIdx, idx -> {
            if (idx == 0) currentFilter = "all";
            else if (idx == 1) currentFilter = "read";
            else if (idx == 2) currentFilter = "online";
            else {
                Activity a = getParentActivity();
                if (a == null || a.isFinishing()) return;
                new org.telegram.ui.ActionBar.AlertDialog.Builder(a)
                        .setTitle(org.pixelgram.ui.PixelGramI18n.tr("Очистить журнал активности?", "Clear activity log?"))
                        .setMessage(org.pixelgram.ui.PixelGramI18n.tr("Все записи онлайн/офлайн и прочтений будут удалены.", "All activity log entries will be deleted."))
                        .setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Очистить", "Clear"), (d, w) -> {
                            PixelHaptics.warning();
                            loadGeneration.incrementAndGet();
                            GhostStore.clearActivityLogsAsync(currentAccount);
                            entries.clear();
                            if (adapter != null) adapter.notifyDataSetChanged();
                            if (emptyView != null) emptyView.setVisibility(View.VISIBLE);
                        })
                        .setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Отмена", "Cancel"), null)
                        .show();
                return;
            }
            reloadData();
        });
    }

    private class LogAdapter extends RecyclerListView.SelectionAdapter {
        private final Context mContext;
        private final SimpleDateFormat fmt = new SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault());

        LogAdapter(Context context) {
            mContext = context;
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            return true;
        }

        @Override
        public int getItemCount() {
            return entries.size();
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LinearLayout row = new LinearLayout(mContext);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(12), AndroidUtilities.dp(16), AndroidUtilities.dp(12));

            TextView title = new TextView(mContext);
            title.setId(1);
            title.setTextSize(15);
            row.addView(title);

            TextView sub = new TextView(mContext);
            sub.setId(2);
            sub.setTextSize(12.5f);
            row.addView(sub);

            row.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            PixelMotion.attachPressSpring(row);
            return new RecyclerListView.Holder(row);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            GhostStore.ActivityLogEntry e = entries.get(position);
            LinearLayout row = (LinearLayout) holder.itemView;
            PixelGramUiHelper.styleCardItem(row, position == 0, position == entries.size() - 1);

            M3SchemeGenerator.Roles roles = PixelGramUiHelper.getRoles();
            TextView title = row.findViewById(1);
            TextView sub = row.findViewById(2);

            String icon = "read".equals(e.eventType) ? "👁 " : ("online".equals(e.eventType) ? "🟢 " : "⚪ ");
            title.setText(icon + e.peerName);
            title.setTextColor(roles.onSurface);

            String dt = fmt.format(new Date(e.eventTimeSec * 1000L));
            sub.setText(e.detail + "  •  " + dt);
            sub.setTextColor("read".equals(e.eventType) || "online".equals(e.eventType) ? roles.primary : roles.onSurfaceVariant);
        }
    }
}
