package org.pixelgram.ui;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.pixelgram.ghost.GhostStore;
import org.pixelgram.pixel.PixelHaptics;
import org.pixelgram.pixel.PixelMotion;
import org.pixelgram.pixel.PixelSoundEngine;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenu;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.RecyclerListView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Displays all captured deleted messages, edit revisions, and TTL secret media from Spy DB.
 */
public class PixelGramSpyDbActivity extends BaseFragment {

    private RecyclerListView listView;
    private SpyDbAdapter adapter;
    private TextView emptyView;
    private final List<GhostStore.SpyDbItem> allItems = new ArrayList<>();
    private final List<GhostStore.SpyDbItem> items = new ArrayList<>();
    private String currentFilter = "all"; // "all", "deleted", "edited", "ttl"
    private Long onlyChatId = null;
    private String onlyChatName = "";
    private final java.util.HashSet<Long> excludedChatIds = new java.util.HashSet<>();
    private boolean selectionMode = false;
    private final java.util.HashSet<String> selectedKeys = new java.util.HashSet<>();
    private float lastTouchRawX = -1f;
    private float lastTouchRawY = -1f;
    private long lastLongPressMs = 0L;
    private boolean dragSelectActive = false;
    private int dragLastPos = -1;
    private float dragPointerY = 0f;
    private float dragPointerX = 0f;
    private int dragAutoScrollDir = 0; // -1 up, +1 down, 0 none
    private final Runnable dragAutoScrollRunnable = new Runnable() {
        @Override
        public void run() {
            if (!dragSelectActive || dragAutoScrollDir == 0 || listView == null) {
                return;
            }
            if (!listView.canScrollVertically(dragAutoScrollDir)) {
                dragAutoScrollDir = 0;
                return;
            }
            int dy = dragAutoScrollDir * AndroidUtilities.dp(10);
            listView.scrollBy(0, dy);
            View under = listView.findChildViewUnder(dragPointerX, dragPointerY);
            if (under != null) {
                int pos = listView.getChildAdapterPosition(under);
                if (pos >= 0 && pos < items.size()) {
                    selectDragRange(pos);
                }
            }
            AndroidUtilities.runOnUIThread(this, 16);
        }
    };
    private org.telegram.ui.ActionBar.ActionBarMenuItem saveSelectedMenuItem;
    private org.telegram.ui.ActionBar.ActionBarMenuItem deleteSelectedMenuItem;
    private org.telegram.ui.ActionBar.ActionBarMenuItem forwardSelectedMenuItem;
    private org.telegram.ui.ActionBar.ActionBarMenuItem filterMenuItem;
    private TextView chatAvatarSubtitle;
    private View chatHeader;
    private org.telegram.ui.ActionBar.ActionBarMenuItem copySelectedMenuItem;
    private int loadGeneration;
    private Runnable updateChipStyles;
    private final android.util.LruCache<String, android.graphics.Bitmap> thumbCache =
            new android.util.LruCache<String, android.graphics.Bitmap>(8 * 1024 * 1024) {
                @Override
                protected int sizeOf(String key, android.graphics.Bitmap value) {
                    return value == null ? 0 : value.getByteCount();
                }
            };

    private static String itemKey(GhostStore.SpyDbItem it) {
        if ("edited".equals(it.kind) && it.rowId > 0) {
            return it.kind + ":" + it.account + ":r" + it.rowId;
        }
        return it.kind + ":" + it.account + ":" + it.dialogId + ":" + it.msgId + ":" + it.timestampSec;
    }

    public PixelGramSpyDbActivity() {
        super();
    }

    public PixelGramSpyDbActivity(long dialogId, String dialogTitle) {
        super();
        if (dialogId != 0) {
            this.currentFilter = "all";
            this.onlyChatId = dialogId;
            this.onlyChatName = dialogTitle != null ? dialogTitle : ("ID " + dialogId);
        }
    }

    private boolean prevSecureFlag = false;

    @Override
    public boolean onFragmentCreate() {
        super.onFragmentCreate();
        reloadData();
        return true;
    }

    @Override
    public void onResume() {
        super.onResume();
        Activity act = getParentActivity();
        if (act != null && act.getWindow() != null) {
            int flags = act.getWindow().getAttributes().flags;
            prevSecureFlag = (flags & android.view.WindowManager.LayoutParams.FLAG_SECURE) != 0;
            if (!prevSecureFlag) {
                act.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
            }
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        stopDragSelect();
        Activity act = getParentActivity();
        if (act != null && act.getWindow() != null && !prevSecureFlag) {
            act.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        }
    }

    @Override
    public void onFragmentDestroy() {
        super.onFragmentDestroy();
        thumbCache.evictAll();
    }

    private void reloadData() {
        final int generation = ++loadGeneration;
        final String filter = currentFilter;
        if (updateChipStyles != null) updateChipStyles.run();
        Utilities.globalQueue.postRunnable(() -> {
            List<GhostStore.SpyDbItem> loaded = GhostStore.getSpyDatabaseItemsSync(currentAccount, onlyChatId, filter, 500);
            AndroidUtilities.runOnUIThread(() -> {
                if (generation != loadGeneration) return;
                allItems.clear();
                allItems.addAll(loaded);
                applyChatFilters();
            });
        });
    }

    private void applyChatFilters() {
        items.clear();
        for (GhostStore.SpyDbItem it : allItems) {
            if (onlyChatId != null && it.dialogId != onlyChatId) {
                continue;
            }
            if (excludedChatIds.contains(it.dialogId)) {
                continue;
            }
            items.add(it);
        }
        if (onlyChatId != null) {
            java.util.Collections.sort(items, (a, b) -> Long.compare(a.timestampSec, b.timestampSec));
        }
        if (adapter != null) adapter.notifyDataSetChanged();
        if (emptyView != null) {
            emptyView.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        }
        updateSubtitle();
    }

    private void updateSubtitle() {
        if (actionBar == null) return;
        boolean ru = PixelGramUiHelper.isRu();
        if (copySelectedMenuItem != null) {
            copySelectedMenuItem.setVisibility(selectionMode && !selectedKeys.isEmpty() ? View.VISIBLE : View.GONE);
        }
        if (chatHeader != null) {
            chatHeader.setVisibility(selectionMode ? View.GONE : View.VISIBLE);
            actionBar.setTitle(selectionMode ? String.valueOf(selectedKeys.size()) : null);
        }
        if (selectionMode) {
            String selText = ru ? ("Выбрано: " + selectedKeys.size()) : ("Selected: " + selectedKeys.size());
            actionBar.setSubtitle(selText);
            if (onlyChatId != null && chatAvatarSubtitle != null) {
                chatAvatarSubtitle.setText(selText);
                chatAvatarSubtitle.setTextColor(PixelGramUiHelper.getRoles().primary);
            }
            if (filterMenuItem != null) {
                filterMenuItem.setVisibility(View.GONE);
            }
            if (saveSelectedMenuItem != null) {
                boolean hasFile = false;
                for (GhostStore.SpyDbItem entry : items) {
                    if (selectedKeys.contains(itemKey(entry)) && !TextUtils.isEmpty(entry.savedPath)
                            && new java.io.File(entry.savedPath).isFile()) {
                        hasFile = true;
                        break;
                    }
                }
                saveSelectedMenuItem.setVisibility(hasFile ? View.VISIBLE : View.GONE);
            }
            if (deleteSelectedMenuItem != null) {
                deleteSelectedMenuItem.setVisibility(selectedKeys.isEmpty() ? View.GONE : View.VISIBLE);
            }
            if (forwardSelectedMenuItem != null) {
                forwardSelectedMenuItem.setVisibility(selectedKeys.isEmpty() ? View.GONE : View.VISIBLE);
            }
            return;
        }
        if (filterMenuItem != null) {
            filterMenuItem.setVisibility(View.VISIBLE);
        }
        if (saveSelectedMenuItem != null) {
            saveSelectedMenuItem.setVisibility(View.GONE);
        }
        if (deleteSelectedMenuItem != null) {
            deleteSelectedMenuItem.setVisibility(View.GONE);
        }
        if (forwardSelectedMenuItem != null) {
            forwardSelectedMenuItem.setVisibility(View.GONE);
        }
        if (onlyChatId != null) {
            String sub = org.telegram.messenger.LocaleController.formatPluralString("TaggedMessages", items.size());
            if (chatAvatarSubtitle != null) {
                chatAvatarSubtitle.setText(sub);
                chatAvatarSubtitle.setTextColor(org.telegram.ui.ActionBar.Theme.getColor(org.telegram.ui.ActionBar.Theme.key_actionBarDefaultSubtitle));
            } else {
                actionBar.setSubtitle(sub);
            }
            return;
        }
        String label;
        if ("deleted".equals(currentFilter)) {
            label = org.pixelgram.ui.PixelGramI18n.tr("Удалённые", "Deleted");
        } else if ("edited".equals(currentFilter)) {
            label = org.pixelgram.ui.PixelGramI18n.tr("Изменённые", "Edited");
        } else if ("ttl".equals(currentFilter)) {
            label = org.pixelgram.ui.PixelGramI18n.tr("Таймер (TTL)", "TTL Media");
        } else {
            label = org.pixelgram.ui.PixelGramI18n.tr("Все записи", "All records");
        }
        if (!excludedChatIds.isEmpty()) {
            label += ru ? (" • искл. " + excludedChatIds.size()) : (" • excl. " + excludedChatIds.size());
        }
        actionBar.setSubtitle(label + " • " + items.size());
    }

    @Override
    public View createView(Context context) {
        boolean ru = PixelGramUiHelper.isRu();
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        if (onlyChatId != null) {
            actionBar.setTitle(null);
            LinearLayout headerBox = new LinearLayout(context);
            chatHeader = headerBox;
            headerBox.setOrientation(LinearLayout.HORIZONTAL);
            headerBox.setGravity(Gravity.CENTER_VERTICAL);

            org.telegram.ui.Components.BackupImageView avView = new org.telegram.ui.Components.BackupImageView(context);
            avView.setRoundRadius(AndroidUtilities.dp(20));
            org.telegram.ui.Components.AvatarDrawable ad = new org.telegram.ui.Components.AvatarDrawable();
            if (onlyChatId > 0) {
                org.telegram.tlgen.TLGen_User u = getMessagesController().getUser(onlyChatId);
                if (u != null) {
                    ad.setInfo(currentAccount, u);
                    avView.setForUserOrChat(u, ad);
                } else {
                    ad.setInfo(onlyChatId, onlyChatName, null);
                    avView.setImageDrawable(ad);
                }
            } else if (org.telegram.messenger.DialogObject.isEncryptedDialog(onlyChatId)) {
                org.telegram.tgnet.TLRPC.EncryptedChat ec = getMessagesController().getEncryptedChat(
                        org.telegram.messenger.DialogObject.getEncryptedChatId(onlyChatId));
                org.telegram.tlgen.TLGen_User eu = ec != null ? getMessagesController().getUser(ec.user_id) : null;
                if (eu != null) {
                    ad.setInfo(currentAccount, eu);
                    avView.setForUserOrChat(eu, ad);
                } else {
                    ad.setInfo(onlyChatId, onlyChatName, null);
                    avView.setImageDrawable(ad);
                }
            } else {
                org.telegram.tlgen.TLGen_Chat ch = getMessagesController().getChat(-onlyChatId);
                if (ch != null) {
                    ad.setInfo(currentAccount, ch);
                    avView.setForUserOrChat(ch, ad);
                } else {
                    ad.setInfo(onlyChatId, onlyChatName, null);
                    avView.setImageDrawable(ad);
                }
            }
            headerBox.addView(avView, LayoutHelper.createLinear(38, 38, Gravity.CENTER_VERTICAL, 0, 0, 10, 0));

            LinearLayout titlesCol = new LinearLayout(context);
            titlesCol.setOrientation(LinearLayout.VERTICAL);
            TextView titleTv = new TextView(context);
            titleTv.setText(onlyChatName);
            titleTv.setTextSize(17.5f);
            titleTv.setTypeface(AndroidUtilities.bold());
            titleTv.setSingleLine(true);
            titleTv.setEllipsize(TextUtils.TruncateAt.END);
            titleTv.setTextColor(org.telegram.ui.ActionBar.Theme.getColor(org.telegram.ui.ActionBar.Theme.key_actionBarDefaultTitle));
            titlesCol.addView(titleTv, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

            chatAvatarSubtitle = new TextView(context);
            chatAvatarSubtitle.setTextSize(13f);
            chatAvatarSubtitle.setSingleLine(true);
            chatAvatarSubtitle.setTextColor(org.telegram.ui.ActionBar.Theme.getColor(org.telegram.ui.ActionBar.Theme.key_actionBarDefaultSubtitle));
            titlesCol.addView(chatAvatarSubtitle, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

            headerBox.addView(titlesCol, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
            FrameLayout.LayoutParams headerParams = LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.BOTTOM, 56, 0, 56, 0);
            headerParams.height = ActionBar.getCurrentActionBarHeight();
            actionBar.addView(headerBox, headerParams);
        } else {
            actionBar.setTitle(org.pixelgram.ui.PixelGramI18n.tr("База Шпиона", "Spy Database"));
        }
        updateSubtitle();

        ActionBarMenu menu = actionBar.createMenu();
        copySelectedMenuItem = menu.addItem(5, R.drawable.msg_copy);
        copySelectedMenuItem.setVisibility(View.GONE);
        saveSelectedMenuItem = menu.addItem(3, R.drawable.msg_download);
        saveSelectedMenuItem.setVisibility(View.GONE);
        deleteSelectedMenuItem = menu.addItem(2, R.drawable.msg_delete);
        deleteSelectedMenuItem.setVisibility(View.GONE);
        forwardSelectedMenuItem = menu.addItem(4, R.drawable.msg_forward);
        forwardSelectedMenuItem.setVisibility(View.GONE);
        filterMenuItem = menu.addItem(1, R.drawable.ic_ab_other);
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    if (selectionMode) {
                        exitSelectionMode();
                    } else {
                        finishFragment();
                    }
                } else if (id == 1) {
                    showFilterMenu();
                } else if (id == 2) {
                    deleteSelectedItems();
                } else if (id == 3) {
                    saveSelectedMediaItems();
                } else if (id == 4) {
                    forwardSelectedItems();
                } else if (id == 5) {
                    ArrayList<String> texts = new ArrayList<>();
                    for (GhostStore.SpyDbItem entry : items) {
                        if (selectedKeys.contains(itemKey(entry)) && !TextUtils.isEmpty(entry.text)) texts.add(entry.text);
                    }
                    if (!texts.isEmpty()) copyText(TextUtils.join("\n", texts));
                    exitSelectionMode();
                }
            }
        });

        fragmentView = new FrameLayout(context);
        PixelGramUiHelper.applyActionBarAndCanvas(actionBar, fragmentView);
        if (onlyChatId != null) {
            android.graphics.drawable.Drawable wp = org.telegram.ui.ActionBar.Theme.getCachedWallpaper();
            if (wp != null) {
                fragmentView.setBackground(wp);
            }
        }

        HorizontalScrollView chipsScroll = new HorizontalScrollView(context);
        chipsScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout chipsBar = new LinearLayout(context);
        chipsBar.setOrientation(LinearLayout.HORIZONTAL);
        chipsBar.setGravity(Gravity.CENTER_VERTICAL);
        chipsBar.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(6), AndroidUtilities.dp(12), AndroidUtilities.dp(6));
        chipsScroll.addView(chipsBar, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.MATCH_PARENT));
        final String[] filterKeys = {"all", "deleted", "edited", "ttl"};
        final String[] filterLabels = ru
                ? new String[]{"Все", "Удалённые", "Изменённые", "TTL"}
                : new String[]{"All", "Deleted", "Edited", "TTL"};
        final TextView[] chipViews = new TextView[filterKeys.length];
        updateChipStyles = () -> {
            M3SchemeGenerator.Roles r = PixelGramUiHelper.getRoles();
            for (int i = 0; i < filterKeys.length; i++) {
                boolean active = filterKeys[i].equals(currentFilter);
                android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
                bg.setColor(active ? r.primary : r.surfaceContainerHigh);
                bg.setCornerRadius(AndroidUtilities.dp(16));
                chipViews[i].setBackground(bg);
                chipViews[i].setTextColor(active ? r.onPrimary : r.onSurface);
            }
        };
        for (int i = 0; i < filterKeys.length; i++) {
            final int idx = i;
            TextView tv = new TextView(context);
            tv.setText(filterLabels[i]);
            tv.setSingleLine(true);
            tv.setTextSize(13);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(AndroidUtilities.dp(11), AndroidUtilities.dp(5), AndroidUtilities.dp(11), AndroidUtilities.dp(5));
            tv.setOnClickListener(v -> {
                PixelHaptics.tick(v);
                if (selectionMode) exitSelectionMode();
                currentFilter = filterKeys[idx];
                reloadData();
            });
            chipViews[i] = tv;
            chipsBar.addView(tv, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 8, 0));
        }
        updateChipStyles.run();
        if (onlyChatId == null) ((FrameLayout) fragmentView).addView(chipsScroll, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 48, Gravity.TOP));

        listView = new RecyclerListView(context);
        PixelGramUiHelper.configureListView(listView);
        LinearLayoutManager lm = new LinearLayoutManager(context);
        if (onlyChatId != null) {
            lm.setStackFromEnd(true);
        }
        listView.setLayoutManager(lm);
        adapter = new SpyDbAdapter(context);
        listView.setAdapter(adapter);
        ((FrameLayout) fragmentView).addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.FILL, 0, onlyChatId == null ? 48 : 0, 0, 0));
        listView.addOnItemTouchListener(new RecyclerView.SimpleOnItemTouchListener() {
            @Override
            public boolean onInterceptTouchEvent(@NonNull RecyclerView rv, @NonNull android.view.MotionEvent e) {
                int act = e.getActionMasked();
                if (act == android.view.MotionEvent.ACTION_DOWN) {
                    lastTouchRawX = e.getRawX();
                    lastTouchRawY = e.getRawY();
                    dragPointerX = e.getX();
                    dragPointerY = e.getY();
                } else if (dragSelectActive && act == android.view.MotionEvent.ACTION_MOVE) {
                    handleDragSelectMove(e);
                    return true;
                } else if (dragSelectActive && (act == android.view.MotionEvent.ACTION_UP || act == android.view.MotionEvent.ACTION_CANCEL)) {
                    stopDragSelect();
                }
                return false;
            }

            @Override
            public void onTouchEvent(@NonNull RecyclerView rv, @NonNull android.view.MotionEvent e) {
                int act = e.getActionMasked();
                if (act == android.view.MotionEvent.ACTION_MOVE) {
                    handleDragSelectMove(e);
                } else if (act == android.view.MotionEvent.ACTION_UP || act == android.view.MotionEvent.ACTION_CANCEL) {
                    stopDragSelect();
                }
            }
        });
        listView.setOnItemClickListener((view, position) -> handleMessagePress(view, position, false));
        listView.setOnItemLongClickListener((view, position) -> {
            handleMessagePress(view, position, true);
            return true;
        });

        emptyView = new TextView(context);
        emptyView.setText(org.pixelgram.ui.PixelGramI18n.tr("Записей пока нет.\nЗдесь появятся все удалённые сообщения, истории редактирования и медиа с таймером.", "No records yet.\nDeleted messages, edit histories, and TTL media will appear here."));
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setTextSize(15);
        emptyView.setPadding(AndroidUtilities.dp(32), 0, AndroidUtilities.dp(32), 0);
        emptyView.setTextColor(PixelGramUiHelper.getRoles().onSurfaceVariant);
        emptyView.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        ((FrameLayout) fragmentView).addView(emptyView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        return fragmentView;
    }

    @Override
    public boolean onBackPressed(boolean invoked) {
        if (selectionMode) {
            if (invoked) exitSelectionMode();
            return false;
        }
        return super.onBackPressed(invoked);
    }

    private void toggleItemSelection(GhostStore.SpyDbItem it) {
        String k = itemKey(it);
        if (selectedKeys.contains(k)) {
            selectedKeys.remove(k);
            if (selectedKeys.isEmpty()) {
                selectionMode = false;
            }
        } else {
            selectedKeys.add(k);
        }
        PixelHaptics.tick(listView);
        updateSubtitle();
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    private void exitSelectionMode() {
        stopDragSelect();
        selectionMode = false;
        selectedKeys.clear();
        updateSubtitle();
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    private void forwardSelectedItems() {
        if (selectedKeys.isEmpty()) return;
        final ArrayList<GhostStore.SpyDbItem> selected = new ArrayList<>();
        for (GhostStore.SpyDbItem it : items) {
            if (selectedKeys.contains(itemKey(it))) selected.add(it);
        }
        forwardSpyItems(selected);
    }

    private void forwardSpyItems(List<GhostStore.SpyDbItem> sourceItems) {
        if (sourceItems == null || sourceItems.isEmpty()) return;
        final ArrayList<GhostStore.SpyDbItem> selected = new ArrayList<>(sourceItems);
        Utilities.globalQueue.postRunnable(() -> {
            final ArrayList<org.telegram.messenger.MessageObject> originals = new ArrayList<>();
            final ArrayList<String> localPhotoPaths = new ArrayList<>();
            final ArrayList<String> localVideoPaths = new ArrayList<>();
            final ArrayList<String[]> localAudioPaths = new ArrayList<>(); // [path, mime]
            final ArrayList<String> fallbackText = new ArrayList<>();
            for (GhostStore.SpyDbItem it : selected) {
                if ("edited".equals(it.kind)) {
                    if (!TextUtils.isEmpty(it.text)) fallbackText.add(it.text);
                    continue;
                }
                if ("ttl".equals(it.kind)) {
                    if (!TextUtils.isEmpty(it.savedPath)) {
                        java.io.File file = GhostStore.getForwardableSecretMediaFileSync(it.account,
                                GhostStore.getMessageObjectSync(it.account, it.dialogId, it.msgId, it.savedPath, it.timestampSec));
                        if (file == null) {
                            file = new java.io.File(it.savedPath);
                        }
                        if (file.isFile() && file.length() > 0 && !file.getName().toLowerCase(java.util.Locale.US).endsWith(".enc")
                                && GhostStore.isAllowedMediaFile(file)) {
                            String low = file.getName().toLowerCase(java.util.Locale.US);
                            if (low.endsWith(".jpg") || low.endsWith(".jpeg") || low.endsWith(".png") || low.endsWith(".webp")) {
                                localPhotoPaths.add(file.getAbsolutePath());
                            } else if (low.endsWith(".mp4")) {
                                localVideoPaths.add(file.getAbsolutePath());
                            } else if (low.endsWith(".ogg") || low.endsWith(".mp3") || low.endsWith(".m4a")) {
                                String mime = low.endsWith(".ogg") ? "audio/ogg" : (low.endsWith(".mp3") ? "audio/mpeg" : "audio/mp4");
                                localAudioPaths.add(new String[]{file.getAbsolutePath(), mime});
                            } else if (!TextUtils.isEmpty(it.text)) {
                                fallbackText.add(it.text);
                            }
                            continue;
                        }
                    }
                    if (!TextUtils.isEmpty(it.text)) {
                        fallbackText.add(it.text);
                    }
                    continue;
                }
                org.telegram.messenger.MessageObject message = GhostStore.getMessageObjectSync(
                        it.account, it.dialogId, it.msgId, it.savedPath, it.timestampSec);
                if (message != null && message.messageOwner != null && !TextUtils.isEmpty(message.messageOwner.attachPath)
                        && message.messageOwner.media instanceof org.telegram.tgnet.TLRPC.TL_messageMediaPhoto
                        && message.messageOwner.media.photo != null
                        && message.messageOwner.media.photo.sizes != null
                        && !message.messageOwner.media.photo.sizes.isEmpty()
                        && message.messageOwner.media.photo.sizes.get(0).location instanceof org.telegram.tgnet.TLRPC.TL_fileLocationUnavailable) {
                    java.io.File ap = new java.io.File(message.messageOwner.attachPath);
                    if (ap.isFile() && ap.length() > 0 && GhostStore.isAllowedMediaFile(ap)) {
                        localPhotoPaths.add(ap.getAbsolutePath());
                    } else if (!TextUtils.isEmpty(it.text)) {
                        fallbackText.add(it.text);
                    }
                } else if (message != null && message.messageOwner != null
                        && (message.messageOwner.media != null || !TextUtils.isEmpty(message.messageOwner.message))) {
                    originals.add(message);
                } else if (!TextUtils.isEmpty(it.text)) {
                    fallbackText.add(it.text);
                }
            }
            AndroidUtilities.runOnUIThread(() -> {
                if (originals.isEmpty() && localPhotoPaths.isEmpty() && localVideoPaths.isEmpty()
                        && localAudioPaths.isEmpty() && fallbackText.isEmpty()) {
                    boolean ru = PixelGramUiHelper.isRu();
                    BulletinFactory.of(this).createSimpleBulletin(R.raw.info,
                            org.pixelgram.ui.PixelGramI18n.tr("Нет данных для пересылки", "No message data to forward")).show();
                    return;
                }
                Bundle args = new Bundle();
                args.putBoolean("onlySelect", true);
                args.putInt("dialogsType", org.telegram.ui.DialogsActivity.DIALOGS_TYPE_FORWARD);
                org.telegram.ui.DialogsActivity da = new org.telegram.ui.DialogsActivity(args);
                da.setDelegate((fragment, dids, message, param, notify, scheduleDate, scheduleRepeatPeriod, topicsFragment) -> {
                    org.telegram.messenger.AccountInstance acc = org.telegram.messenger.AccountInstance.getInstance(currentAccount);
                    for (int i = 0; i < dids.size(); i++) {
                        long targetDid = dids.get(i).dialogId;
                        if (!originals.isEmpty()) {
                            org.telegram.messenger.SendMessagesHelper.getInstance(currentAccount)
                                    .sendMessage(new ArrayList<>(originals), targetDid, false, false, true, 0, 0);
                        }
                        for (String photoPath : localPhotoPaths) {
                            org.telegram.messenger.SendMessagesHelper.prepareSendingPhoto(
                                    acc, photoPath, null, targetDid, null, null, null, null, null, null, null, 0, null, true, 0, 0, null);
                        }
                        for (String videoPath : localVideoPaths) {
                            org.telegram.messenger.SendMessagesHelper.prepareSendingVideo(
                                    acc, videoPath, null, null, null, targetDid, null, null, null, null, null, 0, null, true, 0, 0, false, false, null, null, 0, 0);
                        }
                        for (String[] audio : localAudioPaths) {
                            org.telegram.messenger.SendMessagesHelper.prepareSendingDocument(
                                    acc, audio[0], audio[0], null, null, audio[1], targetDid, null, null, null, null, null, true, 0, null, null, false);
                        }
                        for (String text : fallbackText) {
                            org.telegram.messenger.SendMessagesHelper.getInstance(currentAccount).sendMessage(
                                    org.telegram.messenger.SendMessagesHelper.SendMessageParams.of(
                                            text, targetDid, null, null, null, true, null, null, null, true, 0, 0, null, false));
                        }
                    }
                    fragment.finishFragment();
                    int total = originals.size() + localPhotoPaths.size() + localVideoPaths.size() + localAudioPaths.size() + fallbackText.size();
                    boolean ru = PixelGramUiHelper.isRu();
                    BulletinFactory.of(this).createSimpleBulletin(R.raw.forward,
                            ru ? ("Переслано сообщений: " + total)
                                    : ("Forwarded messages: " + total)).show();
                    exitSelectionMode();
                    return true;
                });
                presentFragment(da);
            });
        });
    }

    private void saveSelectedMediaItems() {
        if (selectedKeys.isEmpty()) return;
        Activity act = getParentActivity();
        if (act == null || act.isFinishing()) return;
        boolean ru = PixelGramUiHelper.isRu();
        final List<String> paths = new ArrayList<>();
        for (GhostStore.SpyDbItem it : items) {
            if (selectedKeys.contains(itemKey(it)) && !TextUtils.isEmpty(it.savedPath)) {
                paths.add(it.savedPath);
            }
        }
        if (paths.isEmpty()) {
            BulletinFactory.of(this).createSimpleBulletin(R.raw.info,
                    org.pixelgram.ui.PixelGramI18n.tr("В выбранных нет сохранённых медиафайлов", "No cached media files in selection")).show();
            return;
        }
        new AlertDialog.Builder(act)
                .setTitle(org.pixelgram.ui.PixelGramI18n.tr("Сохранить в Загрузки?", "Save to Downloads?"))
                .setMessage(ru
                        ? "Медиафайлы (" + paths.size() + ") будут скопированы в общедоступную папку Downloads/PixelGram без шифрования. Другие приложения и галерея получат к ним доступ."
                        : "Media files (" + paths.size() + ") will be copied unencrypted to the public Downloads/PixelGram folder, making them visible to other apps and the gallery.")
                .setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Сохранить", "Save"), (d, w) -> Utilities.globalQueue.postRunnable(() -> {
                    int saved = 0;
                    for (String p : paths) {
                        if (saveFileToDownloads(act, p)) saved++;
                    }
                    final int count = saved;
                    AndroidUtilities.runOnUIThread(() -> {
                        if (fragmentView == null || getParentActivity() == null) return;
                        PixelHaptics.success();
                        PixelSoundEngine.playSuccess();
                        exitSelectionMode();
                        BulletinFactory.of(this).createSimpleBulletin(R.raw.ic_save_to_gallery,
                                ru ? ("Сохранено в публичные Загрузки/PixelGram: " + count) : ("Saved to public Downloads/PixelGram: " + count)).show();
                    });
                }))
                .setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Отмена", "Cancel"), null)
                .show();
    }

    private boolean saveFileToDownloads(Context ctx, String srcPath) {
        if (ctx == null || TextUtils.isEmpty(srcPath)) return false;
        java.io.File src = new java.io.File(srcPath);
        if (!GhostStore.isAllowedMediaFile(src) || !src.exists() || src.length() <= 0) return false;
        try {
            String baseName = src.getName();
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                android.content.ContentValues cv = new android.content.ContentValues();
                cv.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, baseName);
                cv.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS + "/PixelGram");
                cv.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1);
                android.net.Uri uri = ctx.getContentResolver().insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (uri == null) return false;
                try (java.io.FileInputStream in = new java.io.FileInputStream(src);
                     java.io.OutputStream out = ctx.getContentResolver().openOutputStream(uri)) {
                    if (out == null) {
                        ctx.getContentResolver().delete(uri, null, null);
                        return false;
                    }
                    byte[] buf = new byte[8192];
                    int r;
                    while ((r = in.read(buf)) != -1) {
                        out.write(buf, 0, r);
                    }
                } catch (Throwable e) {
                    ctx.getContentResolver().delete(uri, null, null);
                    return false;
                }
                cv.clear();
                cv.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0);
                ctx.getContentResolver().update(uri, cv, null, null);
                return true;
            }
            java.io.File dir = new java.io.File(
                    android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS),
                    "PixelGram");
            if (!dir.exists()) dir.mkdirs();
            java.io.File dst = new java.io.File(dir, baseName);
            if (dst.exists()) {
                int dot = baseName.lastIndexOf('.');
                String prefix = dot > 0 ? baseName.substring(0, dot) : baseName;
                String ext = dot > 0 ? baseName.substring(dot) : "";
                dst = new java.io.File(dir, prefix + "_" + System.currentTimeMillis() + ext);
            }
            try (java.io.FileInputStream in = new java.io.FileInputStream(src);
                 java.io.FileOutputStream out = new java.io.FileOutputStream(dst)) {
                byte[] buf = new byte[8192];
                int r;
                while ((r = in.read(buf)) != -1) {
                    out.write(buf, 0, r);
                }
            }
            android.media.MediaScannerConnection.scanFile(ctx, new String[]{dst.getAbsolutePath()}, null, null);
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    private void deleteSelectedItems() {
        if (selectedKeys.isEmpty()) return;
        final List<GhostStore.SpyDbItem> toDelete = new ArrayList<>();
        for (GhostStore.SpyDbItem it : items) {
            if (selectedKeys.contains(itemKey(it))) {
                toDelete.add(it);
            }
        }
        confirmDelete(toDelete);
    }

    private void confirmDelete(List<GhostStore.SpyDbItem> toDelete) {
        Activity act = getParentActivity();
        if (act == null || act.isFinishing() || toDelete.isEmpty()) return;
        boolean ru = PixelGramUiHelper.isRu();
        new AlertDialog.Builder(act)
                .setTitle(org.pixelgram.ui.PixelGramI18n.tr("Удалить выбранные?", "Delete selected?"))
                .setMessage(ru ? ("Будет удалено записей: " + toDelete.size()) : ("Records to delete: " + toDelete.size()))
                .setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Удалить", "Delete"), (d, w) -> {
                    PixelHaptics.warning();
                    Utilities.globalQueue.postRunnable(() -> {
                        for (GhostStore.SpyDbItem it : toDelete) {
                            GhostStore.deleteSpyDbItemSync(it.kind, it.account, it.dialogId, it.msgId, it.timestampSec, it.rowId);
                        }
                        AndroidUtilities.runOnUIThread(() -> {
                            allItems.removeAll(toDelete);
                            exitSelectionMode();
                            applyChatFilters();
                        });
                    });
                })
                .setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Отмена", "Cancel"), null)
                .show();
    }

    private void stopDragSelect() {
        dragSelectActive = false;
        dragAutoScrollDir = 0;
        dragLastPos = -1;
        AndroidUtilities.cancelRunOnUIThread(dragAutoScrollRunnable);
    }

    private void handleDragSelectMove(android.view.MotionEvent e) {
        if (!dragSelectActive || listView == null) return;
        dragPointerX = e.getX();
        dragPointerY = e.getY();
        View under = listView.findChildViewUnder(dragPointerX, dragPointerY);
        if (under != null) {
            int pos = listView.getChildAdapterPosition(under);
            if (pos >= 0 && pos < items.size()) {
                selectDragRange(pos);
            }
        }
        int edge = AndroidUtilities.dp(68);
        int h = listView.getHeight();
        int newDir = 0;
        if (dragPointerY < edge) newDir = -1;
        else if (h > 0 && dragPointerY > h - edge) newDir = 1;
        if (newDir != dragAutoScrollDir) {
            dragAutoScrollDir = newDir;
            AndroidUtilities.cancelRunOnUIThread(dragAutoScrollRunnable);
            if (newDir != 0) {
                AndroidUtilities.runOnUIThread(dragAutoScrollRunnable, 16);
            }
        }
    }

    private void selectDragRange(int curPos) {
        if (curPos < 0 || curPos >= items.size()) return;
        if (dragLastPos < 0) dragLastPos = curPos;
        int from = Math.min(dragLastPos, curPos);
        int to = Math.max(dragLastPos, curPos);
        boolean changed = false;
        for (int i = from; i <= to; i++) {
            String k = itemKey(items.get(i));
            if (selectedKeys.add(k)) {
                changed = true;
            }
        }
        dragLastPos = curPos;
        if (changed) {
            boolean wasSel = selectionMode;
            selectionMode = true;
            PixelHaptics.tick(listView);
            updateSubtitle();
            if (adapter != null) {
                if (!wasSel) {
                    adapter.notifyDataSetChanged();
                } else {
                    adapter.notifyItemRangeChanged(from, to - from + 1);
                }
            }
        }
    }

    private void selectItemOnLongPress(View anchor, int position, GhostStore.SpyDbItem it) {
        if (it == null) return;
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastLongPressMs < 250L) {
            return;
        }
        lastLongPressMs = now;
        String k = itemKey(it);
        selectionMode = true;
        selectedKeys.add(k);
        dragSelectActive = true;
        dragLastPos = position;
        dragAutoScrollDir = 0;
        if (listView != null && listView.getParent() != null) {
            listView.getParent().requestDisallowInterceptTouchEvent(true);
        }
        PixelHaptics.tick(anchor != null ? anchor : listView);
        updateSubtitle();
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    private String findClickedUrl(TextView tv, float rawX, float rawY) {
        if (tv == null || tv.getVisibility() != View.VISIBLE || rawX < 0f || rawY < 0f) return null;
        CharSequence cs = tv.getText();
        if (!(cs instanceof android.text.Spanned)) return null;
        android.text.Layout layout = tv.getLayout();
        if (layout == null) return null;
        int[] loc = new int[2];
        tv.getLocationOnScreen(loc);
        float localX = rawX - loc[0] - tv.getTotalPaddingLeft() + tv.getScrollX();
        float localY = rawY - loc[1] - tv.getTotalPaddingTop() + tv.getScrollY();
        if (localX < 0 || localY < 0 || localY > layout.getHeight()) return null;
        int line = layout.getLineForVertical((int) localY);
        if (localX < layout.getLineLeft(line) || localX > layout.getLineRight(line)) return null;
        int off = layout.getOffsetForHorizontal(line, localX);
        android.text.style.URLSpan[] spans = ((android.text.Spanned) cs).getSpans(off, off, android.text.style.URLSpan.class);
        if (spans != null && spans.length > 0 && !TextUtils.isEmpty(spans[0].getURL())) {
            return spans[0].getURL();
        }
        return null;
    }

    private CharSequence linkifyMessageText(String rawText, int linkColor) {
        if (TextUtils.isEmpty(rawText)) return "";
        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder(rawText);
        try {
            android.text.util.Linkify.addLinks(sb, android.text.util.Linkify.WEB_URLS);
            android.text.style.URLSpan[] spans = sb.getSpans(0, sb.length(), android.text.style.URLSpan.class);
            for (android.text.style.URLSpan sp : spans) {
                int s = sb.getSpanStart(sp);
                int e = sb.getSpanEnd(sp);
                sb.setSpan(new android.text.style.ForegroundColorSpan(linkColor), s, e, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        } catch (Throwable ignored) {
        }
        return sb;
    }

    private void handleMessagePress(View row, int position, boolean longPress) {
        if (position < 0 || position >= items.size()) return;
        GhostStore.SpyDbItem item = items.get(position);
        if (longPress) {
            selectItemOnLongPress(row, position, item);
            return;
        }
        if (selectionMode) {
            toggleItemSelection(item);
            return;
        }
        if (onlyChatId == null && item.dialogId != 0) {
            presentFragment(new PixelGramSpyDbActivity(item.dialogId, item.peerName));
            return;
        }
        View bubble = row.getTag() instanceof View ? (View) row.getTag() : row;
        if (onlyChatId != null && bubble instanceof LinearLayout) {
            LinearLayout bl = (LinearLayout) bubble;
            if (!TextUtils.isEmpty(item.savedPath)) {
                View maybeThumb = bl.getChildAt(0);
                if (maybeThumb instanceof ImageView && maybeThumb.getVisibility() == View.VISIBLE && lastTouchRawX >= 0f && lastTouchRawY >= 0f) {
                    android.graphics.Rect rect = new android.graphics.Rect();
                    if (maybeThumb.getGlobalVisibleRect(rect)
                            && rect.contains(Math.round(lastTouchRawX), Math.round(lastTouchRawY))) {
                        openSpyMediaViewer(item, item.savedPath);
                        return;
                    }
                }
            }
            if (bl.getChildCount() > 1 && bl.getChildAt(1) instanceof TextView) {
                String clickedUrl = findClickedUrl((TextView) bl.getChildAt(1), lastTouchRawX, lastTouchRawY);
                if (!TextUtils.isEmpty(clickedUrl) && getParentActivity() != null) {
                    org.telegram.messenger.browser.Browser.openUrl(getParentActivity(), clickedUrl);
                    return;
                }
            }
        }
        showMessageOptions(bubble, item);
    }

    private void showMessageOptions(View bubble, GhostStore.SpyDbItem item) {
        boolean media = !TextUtils.isEmpty(item.savedPath) && new java.io.File(item.savedPath).isFile();
        boolean ru = PixelGramUiHelper.isRu();
        ItemOptions options = ItemOptions.makeOptions(this, bubble);
        boolean hasSource = item.dialogId != 0 && item.msgId > 0;
        options.addIf(hasSource, R.drawable.menu_reply, org.pixelgram.ui.PixelGramI18n.tr("Ответить", "Reply"), () -> openSource(item, true));
        options.add(R.drawable.msg_forward, org.pixelgram.ui.PixelGramI18n.tr("Переслать", "Forward"), () ->
                forwardSpyItems(java.util.Collections.singletonList(item)));
        options.addIf(!TextUtils.isEmpty(item.text), R.drawable.msg_copy, org.pixelgram.ui.PixelGramI18n.tr("Копировать", "Copy"), () -> copyText(item.text));
        options.add(R.drawable.msg_select, org.pixelgram.ui.PixelGramI18n.tr("Выбрать", "Select"), () -> {
            selectionMode = true;
            toggleItemSelection(item);
        });
        options.add(R.drawable.msg_recent, org.pixelgram.ui.PixelGramI18n.tr("История", "History"), () -> showHistory(item));
        options.addIf(hasSource, R.drawable.msg_message, org.pixelgram.ui.PixelGramI18n.tr("Показать в чате", "Show in chat"), () -> openSource(item, false));
        options.addIf(media, R.drawable.msg_gallery, org.pixelgram.ui.PixelGramI18n.tr("Открыть медиа", "Open media"), () -> openSpyMediaViewer(item, item.savedPath));
        options.add(R.drawable.msg_info, org.pixelgram.ui.PixelGramI18n.tr("Сведения", "Details"), () -> {
            Activity act = getParentActivity();
            if (act == null || act.isFinishing()) return;
            String dt = new SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault()).format(new Date(item.timestampSec * 1000L));
            new AlertDialog.Builder(act)
                    .setTitle(org.pixelgram.ui.PixelGramI18n.tr("Сведения о сообщении", "Message details"))
                    .setMessage("ID " + item.msgId + "\n" + dt + "\n" + item.peerName + "\n\n" + item.text)
                    .setPositiveButton("OK", null).show();
        });
        options.add(R.drawable.msg_delete, org.pixelgram.ui.PixelGramI18n.tr("Удалить из базы", "Delete from database"), true, () ->
                confirmDelete(java.util.Collections.singletonList(item)));
        options.show();
    }

    private void openSource(GhostStore.SpyDbItem item, boolean reply) {
        Bundle args = new Bundle();
        if (org.telegram.messenger.DialogObject.isEncryptedDialog(item.dialogId)) {
            args.putInt("enc_id", org.telegram.messenger.DialogObject.getEncryptedChatId(item.dialogId));
        } else if (item.dialogId > 0) {
            args.putLong("user_id", item.dialogId);
        } else {
            args.putLong("chat_id", -item.dialogId);
        }
        args.putInt("message_id", item.msgId);
        if (reply) args.putInt("reply_to", item.msgId);
        presentFragment(new ChatActivity(args));
    }

    private void copyText(String text) {
        Activity act = getParentActivity();
        if (act != null && !TextUtils.isEmpty(text)) {
            try {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) act.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    android.content.ClipData clip = android.content.ClipData.newPlainText("PixelGram", text);
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                        android.os.PersistableBundle extras = new android.os.PersistableBundle();
                        extras.putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true);
                        clip.getDescription().setExtras(extras);
                    }
                    cm.setPrimaryClip(clip);
                }
            } catch (Throwable ignored) {
                AndroidUtilities.addToClipboard(text);
            }
        } else {
            AndroidUtilities.addToClipboard(text);
        }
        BulletinFactory.of(this).createSimpleBulletin(R.raw.copy,
                PixelGramUiHelper.isRu() ? "Текст скопирован" : "Text copied").show();
    }

    private void showHistory(GhostStore.SpyDbItem item) {
        Utilities.globalQueue.postRunnable(() -> {
            List<GhostStore.Revision> revisions = GhostStore.getRevisionsSync(item.account, item.dialogId, item.msgId);
            AndroidUtilities.runOnUIThread(() -> {
                if (getParentActivity() == null) return;
                boolean ru = PixelGramUiHelper.isRu();
                SimpleDateFormat format = new SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault());
                StringBuilder body = new StringBuilder();
                for (GhostStore.Revision revision : revisions) {
                    if (body.length() > 0) body.append("\n\n");
                    body.append(format.format(new Date(revision.editDate * 1000L))).append("\n").append(revision.text);
                }
                new AlertDialog.Builder(getParentActivity())
                        .setTitle(org.pixelgram.ui.PixelGramI18n.tr("История изменений", "Edit history"))
                        .setMessage(body.length() > 0 ? body : (org.pixelgram.ui.PixelGramI18n.tr("Нет сохранённых правок", "No saved edits")))
                        .setPositiveButton("OK", null).show();
            });
        });
    }

    private void openSpyMediaViewer(GhostStore.SpyDbItem item, String fallbackPath) {
        Activity act = getParentActivity();
        if (act == null || act.isFinishing() || item == null) return;
        Utilities.globalQueue.postRunnable(() -> {
            org.telegram.messenger.MessageObject msgObj = GhostStore.getMessageObjectSync(
                    item.account, item.dialogId, item.msgId, fallbackPath, item.timestampSec);
            AndroidUtilities.runOnUIThread(() -> {
                if (msgObj != null && msgObj.messageOwner != null && msgObj.messageOwner.media != null) {
                    try {
                        org.telegram.ui.PhotoViewer.getInstance().setParentActivity(this);
                        boolean opened = org.telegram.ui.PhotoViewer.getInstance().openPhoto(
                                msgObj, item.dialogId, 0, 0,
                                new org.telegram.ui.PhotoViewer.EmptyPhotoViewerProvider(), false);
                        if (opened) {
                            return;
                        }
                    } catch (Throwable ignored) {}
                }
                if (!TextUtils.isEmpty(fallbackPath)) {
                    String low = fallbackPath.toLowerCase(java.util.Locale.US);
                    if (low.endsWith(".mp4") || low.endsWith(".ogg") || low.endsWith(".mp3") || low.endsWith(".m4a")) {
                        openExternalMediaViewer(fallbackPath, low.endsWith(".mp4"));
                        return;
                    }
                }
                openFullPhotoPreview(fallbackPath);
            });
        });
    }

    private void openExternalMediaViewer(String path, boolean isVideo) {
        Activity act = getParentActivity();
        if (act == null || act.isFinishing() || TextUtils.isEmpty(path)) return;
        boolean ru = PixelGramUiHelper.isRu();
        Utilities.globalQueue.postRunnable(() -> {
            java.io.File targetFile = null;
            try {
                java.io.File f = new java.io.File(path);
                if (!f.isFile() || f.length() <= 0 || !GhostStore.isAllowedMediaFile(f)) {
                    AndroidUtilities.runOnUIThread(() -> {
                        if (!act.isFinishing()) {
                            android.widget.Toast.makeText(act, org.pixelgram.ui.PixelGramI18n.tr("Файл недоступен", "File unavailable"), android.widget.Toast.LENGTH_SHORT).show();
                        }
                    });
                    return;
                }
                java.io.File filesCacheRoot = new java.io.File(act.getFilesDir(), "cache").getCanonicalFile();
                java.io.File canon = f.getCanonicalFile();
                if (canon.getPath().startsWith(filesCacheRoot.getPath() + java.io.File.separator)) {
                    targetFile = canon;
                } else {
                    GhostStore.cleanupPreviewDir(3600_000L);
                    java.io.File previewDir = GhostStore.getPreviewDir();
                    if (previewDir == null) {
                        throw new java.io.IOException("Preview dir unavailable");
                    }
                    String rawName = f.getName();
                    int dot = rawName.lastIndexOf('.');
                    String ext = dot >= 0 ? rawName.substring(dot).toLowerCase(java.util.Locale.US).replaceAll("[^.a-z0-9]", "") : (isVideo ? ".mp4" : ".ogg");
                    String hash = org.telegram.messenger.Utilities.MD5(canon.getPath());
                    String baseName = (!TextUtils.isEmpty(hash) ? hash : ("m" + System.nanoTime())) + ext;
                    java.io.File dst = new java.io.File(previewDir, baseName);
                    if (!dst.isFile() || dst.length() != canon.length()) {
                        java.io.File tmp = new java.io.File(previewDir, baseName + ".tmp");
                        try (java.io.FileInputStream in = new java.io.FileInputStream(canon);
                             java.io.FileOutputStream out = new java.io.FileOutputStream(tmp)) {
                            byte[] buf = new byte[16384];
                            int n;
                            while ((n = in.read(buf)) > 0) {
                                out.write(buf, 0, n);
                            }
                            out.flush();
                        } catch (Throwable copyErr) {
                            tmp.delete();
                            throw copyErr;
                        }
                        if (!tmp.renameTo(dst)) {
                            tmp.delete();
                            throw new java.io.IOException("Rename preview failed");
                        }
                    }
                    targetFile = dst;
                }
            } catch (Throwable ignored) {
                targetFile = null;
            }
            final java.io.File shareFile = targetFile;
            AndroidUtilities.runOnUIThread(() -> {
                if (act.isFinishing()) return;
                if (shareFile == null || !shareFile.isFile()) {
                    android.widget.Toast.makeText(act, org.pixelgram.ui.PixelGramI18n.tr("Файл недоступен", "File unavailable"), android.widget.Toast.LENGTH_SHORT).show();
                    return;
                }
                try {
                    android.net.Uri uri = androidx.core.content.FileProvider.getUriForFile(
                            act, org.telegram.messenger.ApplicationLoader.getApplicationId() + ".provider", shareFile);
                    android.content.Intent intent = new android.content.Intent(android.content.Intent.ACTION_VIEW);
                    intent.setDataAndType(uri, isVideo ? "video/*" : "audio/*");
                    intent.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    act.startActivity(intent);
                } catch (Throwable e) {
                    android.widget.Toast.makeText(act, org.pixelgram.ui.PixelGramI18n.tr("Нет приложения для воспроизведения", "No app to play media"), android.widget.Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void openFullPhotoPreview(String path) {
        Activity act = getParentActivity();
        if (act == null || act.isFinishing() || act.isDestroyed() || TextUtils.isEmpty(path)) return;
        java.io.File file = new java.io.File(path);
        if (!file.exists()) return;
        boolean ru = PixelGramUiHelper.isRu();
        try {
            android.graphics.BitmapFactory.Options opts = new android.graphics.BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeFile(path, opts);
            int sample = 1;
            while (opts.outWidth / sample > 2048 || opts.outHeight / sample > 2048) {
                sample *= 2;
            }
            opts.inJustDecodeBounds = false;
            opts.inSampleSize = sample;
            android.graphics.Bitmap bmp = android.graphics.BitmapFactory.decodeFile(path, opts);
            if (bmp == null) return;

            FrameLayout root = new FrameLayout(act);
            root.setBackgroundColor(0xEE000000);
            ImageView fullImg = new ImageView(act);
            fullImg.setScaleType(ImageView.ScaleType.FIT_CENTER);
            fullImg.setImageBitmap(bmp);
            root.addView(fullImg, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

            TextView saveBtn = new TextView(act);
            saveBtn.setText(org.pixelgram.ui.PixelGramI18n.tr("Сохранить", "Save"));
            saveBtn.setTextColor(0xFFFFFFFF);
            saveBtn.setTextSize(14);
            saveBtn.setPadding(AndroidUtilities.dp(18), AndroidUtilities.dp(10), AndroidUtilities.dp(18), AndroidUtilities.dp(10));
            android.graphics.drawable.GradientDrawable sbg = new android.graphics.drawable.GradientDrawable();
            sbg.setColor(0x88000000);
            sbg.setCornerRadius(AndroidUtilities.dp(20));
            saveBtn.setBackground(sbg);
            root.addView(saveBtn, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT,
                    Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, 0, 0, 28));

            android.app.Dialog dlg = new android.app.Dialog(act, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
            if (dlg.getWindow() != null) {
                dlg.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
            }
            dlg.setContentView(root);
            saveBtn.setOnClickListener(v -> {
                PixelHaptics.tick(v);
                new AlertDialog.Builder(act)
                        .setTitle(org.pixelgram.ui.PixelGramI18n.tr("Сохранить в Загрузки?", "Save to Downloads?"))
                        .setMessage(org.pixelgram.ui.PixelGramI18n.tr("Файл будет скопирован в общедоступную папку Downloads/PixelGram без шифрования. Другие приложения и галерея получат к нему доступ.", "This file will be copied unencrypted to the public Downloads/PixelGram folder, making it visible to other apps and the gallery."))
                        .setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Сохранить", "Save"), (d, w) -> Utilities.globalQueue.postRunnable(() -> {
                            boolean ok = saveFileToDownloads(act, path);
                            AndroidUtilities.runOnUIThread(() -> {
                                if (act.isFinishing()) return;
                                if (ok) {
                                    PixelHaptics.success();
                                    PixelSoundEngine.playSuccess();
                                    android.widget.Toast.makeText(act,
                                            org.pixelgram.ui.PixelGramI18n.tr("Сохранено в публичные Загрузки/PixelGram", "Saved to public Downloads/PixelGram"),
                                            android.widget.Toast.LENGTH_SHORT).show();
                                } else {
                                    PixelHaptics.warning();
                                    android.widget.Toast.makeText(act,
                                            org.pixelgram.ui.PixelGramI18n.tr("Не удалось сохранить файл", "Failed to save file"),
                                            android.widget.Toast.LENGTH_SHORT).show();
                                }
                            });
                        }))
                        .setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Отмена", "Cancel"), null)
                        .show();
            });
            fullImg.setOnClickListener(v -> dlg.dismiss());
            root.setOnClickListener(v -> dlg.dismiss());
            dlg.show();
        } catch (Throwable ignore) {}
    }

    private void showFilterMenu() {
        Activity act = getParentActivity();
        if (act == null || act.isFinishing()) return;
        boolean ru = PixelGramUiHelper.isRu();
        if (onlyChatId != null) {
            String[] filters = {"all", "deleted", "edited", "ttl"};
            PixelGramUiHelper.showChoiceDialog(act, org.pixelgram.ui.PixelGramI18n.tr("Сообщения", "Messages"),
                    ru ? new String[]{"Все", "Удалённые", "Изменённые", "С таймером"}
                            : new String[]{"All", "Deleted", "Edited", "Timed"},
                    java.util.Arrays.asList(filters).indexOf(currentFilter), index -> {
                        currentFilter = filters[index];
                        reloadData();
                    });
            return;
        }
        boolean hasChatFilter = !excludedChatIds.isEmpty();
        String[] opts = ru
                ? (hasChatFilter
                ? new String[]{"Все записи", "Только удалённые", "Только изменённые", "Только с таймером (TTL)", "Выбрать конкретный чат...", "Исключить чат...", "Сбросить фильтр чатов"}
                : new String[]{"Все записи", "Только удалённые", "Только изменённые", "Только с таймером (TTL)", "Выбрать конкретный чат...", "Исключить чат..."})
                : (hasChatFilter
                ? new String[]{"All records", "Deleted only", "Edited only", "TTL media only", "Select specific chat...", "Exclude chat...", "Reset chat filter"}
                : new String[]{"All records", "Deleted only", "Edited only", "TTL media only", "Select specific chat...", "Exclude chat..."});
        new AlertDialog.Builder(act)
                .setTitle(org.pixelgram.ui.PixelGramI18n.tr("Фильтр базы Шпиона", "Filter Spy Database"))
                .setItems(opts, (d, which) -> {
                    PixelHaptics.tick(listView);
                    if (which == 0) {
                        currentFilter = "all";
                        reloadData();
                    } else if (which == 1) {
                        currentFilter = "deleted";
                        reloadData();
                    } else if (which == 2) {
                        currentFilter = "edited";
                        reloadData();
                    } else if (which == 3) {
                        currentFilter = "ttl";
                        reloadData();
                    } else if (which == 4) {
                        showChatPickerDialog(false);
                    } else if (which == 5) {
                        showChatPickerDialog(true);
                    } else {
                        onlyChatId = null;
                        onlyChatName = "";
                        excludedChatIds.clear();
                        applyChatFilters();
                    }
                })
                .show();
    }

    private void showChatPickerDialog(boolean excludeMode) {
        Activity act = getParentActivity();
        if (act == null || act.isFinishing()) return;
        boolean ru = PixelGramUiHelper.isRu();
        java.util.LinkedHashMap<Long, String> chatNames = new java.util.LinkedHashMap<>();
        java.util.HashMap<Long, Integer> chatCounts = new java.util.HashMap<>();
        for (GhostStore.SpyDbItem it : allItems) {
            if (it.dialogId == 0) continue;
            if (!chatNames.containsKey(it.dialogId)) {
                chatNames.put(it.dialogId, TextUtils.isEmpty(it.peerName) ? ("ID " + it.dialogId) : it.peerName);
            }
            Integer prev = chatCounts.get(it.dialogId);
            chatCounts.put(it.dialogId, prev == null ? 1 : prev + 1);
        }
        if (chatNames.isEmpty()) {
            BulletinFactory.of(this).createSimpleBulletin(R.raw.info,
                    org.pixelgram.ui.PixelGramI18n.tr("В текущей выборке нет чатов", "No chats in current list")).show();
            return;
        }
        final List<Long> ids = new ArrayList<>(chatNames.keySet());
        String[] labels = new String[ids.size()];
        for (int i = 0; i < ids.size(); i++) {
            long id = ids.get(i);
            String name = chatNames.get(id);
            int cnt = chatCounts.get(id);
            String mark = "";
            if (excludeMode && excludedChatIds.contains(id)) {
                mark = org.pixelgram.ui.PixelGramI18n.tr(" [исключён]", " [excluded]");
            } else if (!excludeMode && onlyChatId != null && onlyChatId == id) {
                mark = " ✓";
            }
            labels[i] = name + " (" + cnt + ")" + mark;
        }
        new AlertDialog.Builder(act)
                .setTitle(excludeMode
                        ? (org.pixelgram.ui.PixelGramI18n.tr("Исключить / вернуть чат", "Exclude / Restore Chat"))
                        : (org.pixelgram.ui.PixelGramI18n.tr("Выбрать конкретный чат", "Select Specific Chat")))
                .setItems(labels, (d, which) -> {
                    PixelHaptics.tick(listView);
                    long id = ids.get(which);
                    if (excludeMode) {
                        if (excludedChatIds.contains(id)) {
                            excludedChatIds.remove(id);
                        } else {
                            excludedChatIds.add(id);
                            if (onlyChatId != null && onlyChatId == id) {
                                onlyChatId = null;
                                onlyChatName = "";
                            }
                        }
                    } else {
                        presentFragment(new PixelGramSpyDbActivity(id, chatNames.get(id)));
                        return;
                    }
                    applyChatFilters();
                })
                .setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Назад", "Back"), null)
                .show();
    }

    private class SpyDbAdapter extends RecyclerListView.SelectionAdapter {
        private final Context context;
        private final SimpleDateFormat fmt = new SimpleDateFormat("dd.MM HH:mm", Locale.getDefault());
        private final SimpleDateFormat timeOnlyFmt = new SimpleDateFormat("HH:mm", Locale.getDefault());
        private final SimpleDateFormat dayFmt = new SimpleDateFormat("d MMMM", Locale.getDefault());

        SpyDbAdapter(Context context) {
            this.context = context;
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            return true;
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        @Override
        public int getItemViewType(int position) {
            return onlyChatId != null ? 1 : 0;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            if (viewType == 1) {
                LinearLayout row = new LinearLayout(context);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(2), AndroidUtilities.dp(12), AndroidUtilities.dp(4));
                row.setLayoutParams(new RecyclerView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                TextView datePill = new TextView(context);
                datePill.setTextSize(12);
                datePill.setTypeface(AndroidUtilities.bold());
                datePill.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(4), AndroidUtilities.dp(12), AndroidUtilities.dp(4));
                LinearLayout.LayoutParams dlp = LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL);
                dlp.topMargin = AndroidUtilities.dp(6);
                dlp.bottomMargin = AndroidUtilities.dp(6);
                row.addView(datePill, dlp);

                LinearLayout contentRow = new LinearLayout(context);
                contentRow.setOrientation(LinearLayout.HORIZONTAL);
                contentRow.setGravity(Gravity.CENTER_VERTICAL);
                row.addView(contentRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

                TextView checkCircle = new TextView(context);
                checkCircle.setGravity(Gravity.CENTER);
                checkCircle.setTextSize(13f);
                checkCircle.setTypeface(AndroidUtilities.bold());
                checkCircle.setVisibility(View.GONE);
                LinearLayout.LayoutParams clp = LayoutHelper.createLinear(22, 22, Gravity.CENTER_VERTICAL);
                clp.rightMargin = AndroidUtilities.dp(10);
                contentRow.addView(checkCircle, clp);

                FrameLayout bubbleSlot = new FrameLayout(context);
                contentRow.addView(bubbleSlot, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

                LinearLayout bubbleWrap = new LinearLayout(context);
                bubbleWrap.setOrientation(LinearLayout.VERTICAL);
                bubbleWrap.setPadding(AndroidUtilities.dp(13), AndroidUtilities.dp(8), AndroidUtilities.dp(12), AndroidUtilities.dp(7));
                row.setTag(bubbleWrap);
                FrameLayout.LayoutParams blp = LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT);
                blp.rightMargin = AndroidUtilities.dp(48);
                bubbleSlot.addView(bubbleWrap, blp);

                ImageView mediaThumb = new ImageView(context);
                mediaThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
                mediaThumb.setClipToOutline(true);
                mediaThumb.setOutlineProvider(new android.view.ViewOutlineProvider() {
                    @Override
                    public void getOutline(View view, android.graphics.Outline outline) {
                        outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), AndroidUtilities.dp(10));
                    }
                });
                mediaThumb.setVisibility(View.GONE);
                LinearLayout.LayoutParams ilp = LayoutHelper.createLinear(210, 170);
                ilp.bottomMargin = AndroidUtilities.dp(6);
                bubbleWrap.addView(mediaThumb, ilp);

                TextView body = new TextView(context);
                body.setTextSize(15);
                body.setTextIsSelectable(false);
                bubbleWrap.addView(body, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

                TextView meta = new TextView(context);
                meta.setTextSize(11.5f);
                meta.setPadding(0, AndroidUtilities.dp(3), 0, 0);
                LinearLayout.LayoutParams mlp = LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.RIGHT);
                bubbleWrap.addView(meta, mlp);

                return new RecyclerListView.Holder(row);
            }

            LinearLayout card = new LinearLayout(context);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(12), AndroidUtilities.dp(16), AndroidUtilities.dp(12));
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(AndroidUtilities.dp(12), AndroidUtilities.dp(4), AndroidUtilities.dp(12), AndroidUtilities.dp(4));
            card.setLayoutParams(lp);
            PixelMotion.attachPressSpring(card);

            LinearLayout top = new LinearLayout(context);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);

            TextView badge = new TextView(context);
            badge.setTextSize(12);
            badge.setSingleLine(true);
            badge.setTypeface(AndroidUtilities.bold());
            top.addView(badge, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

            TextView time = new TextView(context);
            time.setTextSize(12);
            time.setSingleLine(true);
            top.addView(time, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

            card.addView(top, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            TextView body = new TextView(context);
            body.setTextSize(14.5f);
            body.setMaxLines(4);
            body.setEllipsize(TextUtils.TruncateAt.END);
            body.setPadding(0, AndroidUtilities.dp(4), 0, 0);
            card.addView(body, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            return new RecyclerListView.Holder(card);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            GhostStore.SpyDbItem e = items.get(position);
            M3SchemeGenerator.Roles r = PixelGramUiHelper.getRoles();
            boolean ru = PixelGramUiHelper.isRu();

            if (holder.getItemViewType() == 1) {
                LinearLayout row = (LinearLayout) holder.itemView;
                TextView datePill = (TextView) row.getChildAt(0);
                LinearLayout contentRow = (LinearLayout) row.getChildAt(1);
                TextView checkCircle = (TextView) contentRow.getChildAt(0);
                FrameLayout bubbleSlot = (FrameLayout) contentRow.getChildAt(1);
                LinearLayout bubbleWrap = (LinearLayout) bubbleSlot.getChildAt(0);
                ImageView mediaThumb = (ImageView) bubbleWrap.getChildAt(0);
                TextView body = (TextView) bubbleWrap.getChildAt(1);
                TextView meta = (TextView) bubbleWrap.getChildAt(2);

                String dayStr = e.timestampSec > 0 ? dayFmt.format(new Date(e.timestampSec * 1000L)) : "";
                boolean showDay = !TextUtils.isEmpty(dayStr);
                if (showDay && position > 0) {
                    GhostStore.SpyDbItem prev = items.get(position - 1);
                    String prevDay = prev.timestampSec > 0 ? dayFmt.format(new Date(prev.timestampSec * 1000L)) : "";
                    if (dayStr.equals(prevDay)) showDay = false;
                }
                datePill.setVisibility(showDay ? View.VISIBLE : View.GONE);
                if (showDay) {
                    datePill.setText(dayStr);
                    datePill.setTextColor(r.onSurface);
                    android.graphics.drawable.GradientDrawable dbg = new android.graphics.drawable.GradientDrawable();
                    dbg.setColor(r.surfaceContainerHigh);
                    dbg.setCornerRadius(AndroidUtilities.dp(12));
                    datePill.setBackground(dbg);
                }

                FrameLayout.LayoutParams blp = (FrameLayout.LayoutParams) bubbleWrap.getLayoutParams();
                blp.gravity = e.isOut ? Gravity.RIGHT : Gravity.LEFT;
                blp.leftMargin = e.isOut ? AndroidUtilities.dp(40) : 0;
                blp.rightMargin = e.isOut ? 0 : AndroidUtilities.dp(40);
                bubbleWrap.setLayoutParams(blp);

                boolean isSelected = selectionMode && selectedKeys.contains(itemKey(e));
                row.setBackgroundColor(isSelected
                        ? androidx.core.graphics.ColorUtils.setAlphaComponent(r.primary, 52)
                        : android.graphics.Color.TRANSPARENT);

                if (selectionMode) {
                    checkCircle.setVisibility(View.VISIBLE);
                    android.graphics.drawable.GradientDrawable cbg = new android.graphics.drawable.GradientDrawable();
                    cbg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                    if (isSelected) {
                        cbg.setColor(r.primary);
                        checkCircle.setText("✓");
                        checkCircle.setTextColor(r.onPrimary);
                    } else {
                        cbg.setColor(android.graphics.Color.TRANSPARENT);
                        cbg.setStroke(AndroidUtilities.dp(1.5f), androidx.core.graphics.ColorUtils.setAlphaComponent(r.onSurfaceVariant, 160));
                        checkCircle.setText("");
                    }
                    checkCircle.setBackground(cbg);
                } else {
                    checkCircle.setVisibility(View.GONE);
                }

                android.graphics.drawable.GradientDrawable bbg = new android.graphics.drawable.GradientDrawable();
                int baseBubble = org.telegram.ui.ActionBar.Theme.getColor(e.isOut
                        ? org.telegram.ui.ActionBar.Theme.key_chat_outBubble
                        : org.telegram.ui.ActionBar.Theme.key_chat_inBubble);
                if (baseBubble == 0) baseBubble = r.surfaceContainerHigh;
                int bubbleBg = isSelected
                        ? androidx.core.graphics.ColorUtils.blendARGB(baseBubble, r.primary, 0.28f)
                        : baseBubble;
                bbg.setColor(bubbleBg);
                if (isSelected) {
                    bbg.setStroke(AndroidUtilities.dp(2f), r.primary);
                }
                bbg.setCornerRadius(AndroidUtilities.dp(16));
                bubbleWrap.setBackground(bbg);

        boolean hasThumb = false;
                if (!TextUtils.isEmpty(e.savedPath)) {
                    final String path = e.savedPath;
                    android.graphics.Bitmap cachedBmp = thumbCache.get(path);
                    if (cachedBmp != null && !cachedBmp.isRecycled()) {
                        mediaThumb.setTag(path);
                        mediaThumb.setImageBitmap(cachedBmp);
                        mediaThumb.setVisibility(View.VISIBLE);
                        hasThumb = true;
                    } else {
                        String lowPath = path.toLowerCase(java.util.Locale.US);
                        if (!lowPath.endsWith(".mp4") && !lowPath.endsWith(".ogg") && !lowPath.endsWith(".mp3") && !lowPath.endsWith(".m4a")) {
                        mediaThumb.setTag(path);
                        mediaThumb.setVisibility(View.VISIBLE);
                        mediaThumb.setImageDrawable(null);
                        hasThumb = true;
                        Utilities.globalQueue.postRunnable(() -> {
                            java.io.File mf = new java.io.File(path);
                            if (!mf.exists() || mf.length() <= 0) {
                                AndroidUtilities.runOnUIThread(() -> {
                                    if (path.equals(mediaThumb.getTag())) {
                                        mediaThumb.setImageDrawable(null);
                                        mediaThumb.setVisibility(View.GONE);
                                    }
                                });
                                return;
                            }
                            try {
                                android.graphics.BitmapFactory.Options opts = new android.graphics.BitmapFactory.Options();
                                opts.inJustDecodeBounds = true;
                                android.graphics.BitmapFactory.decodeFile(path, opts);
                                int sample = 1;
                                while (opts.outWidth / sample > 640 || opts.outHeight / sample > 640) {
                                    sample *= 2;
                                }
                                opts.inJustDecodeBounds = false;
                                opts.inSampleSize = sample;
                                android.graphics.Bitmap bmp = android.graphics.BitmapFactory.decodeFile(path, opts);
                                if (bmp != null) {
                                    thumbCache.put(path, bmp);
                                    AndroidUtilities.runOnUIThread(() -> {
                                        if (path.equals(mediaThumb.getTag()) && !bmp.isRecycled()) {
                                            mediaThumb.setImageBitmap(bmp);
                                            mediaThumb.setVisibility(View.VISIBLE);
                                        }
                                    });
                                } else {
                                    AndroidUtilities.runOnUIThread(() -> {
                                        if (path.equals(mediaThumb.getTag())) {
                                            mediaThumb.setImageDrawable(null);
                                            mediaThumb.setVisibility(View.GONE);
                                        }
                                    });
                                }
                            } catch (Throwable ignore) {
                                AndroidUtilities.runOnUIThread(() -> {
                                    if (path.equals(mediaThumb.getTag())) {
                                        mediaThumb.setImageDrawable(null);
                                        mediaThumb.setVisibility(View.GONE);
                                    }
                                });
                            }
                        });
                        }
                    }
                }
                if (!hasThumb) {
                    mediaThumb.setTag(null);
                    mediaThumb.setImageDrawable(null);
                    mediaThumb.setVisibility(View.GONE);
                }
                mediaThumb.setOnClickListener(null);
                mediaThumb.setOnLongClickListener(null);
                mediaThumb.setClickable(false);
                mediaThumb.setLongClickable(false);
                bubbleWrap.setOnClickListener(null);
                bubbleWrap.setOnLongClickListener(null);
                bubbleWrap.setClickable(false);
                bubbleWrap.setLongClickable(false);
                row.setOnClickListener(null);
                row.setOnLongClickListener(null);
                row.setClickable(false);
                row.setLongClickable(false);
                boolean hasLink = !TextUtils.isEmpty(e.text) && android.util.Patterns.WEB_URL.matcher(e.text).find();
                if (hasThumb && !hasLink && ("[Фото]".equals(e.text) || TextUtils.isEmpty(e.text))) {
                    body.setVisibility(View.GONE);
                } else {
                    body.setVisibility(View.VISIBLE);
                    int linkClr = org.telegram.ui.ActionBar.Theme.getColor(e.isOut
                            ? org.telegram.ui.ActionBar.Theme.key_chat_messageLinkOut
                            : org.telegram.ui.ActionBar.Theme.key_chat_messageLinkIn);
                    if (linkClr == 0) linkClr = r.primary;
                    body.setText(linkifyMessageText(e.text, linkClr));
                    int textClr = org.telegram.ui.ActionBar.Theme.getColor(e.isOut
                            ? org.telegram.ui.ActionBar.Theme.key_chat_messageTextOut
                            : org.telegram.ui.ActionBar.Theme.key_chat_messageTextIn);
                    body.setTextColor(textClr != 0 ? textClr : r.onSurface);
                }
                String timeStr = e.timestampSec > 0 ? timeOnlyFmt.format(new Date(e.timestampSec * 1000L)) : "";
                String markToken;
                String tag;
                int tagColor;
                if ("edited".equals(e.kind)) {
                    markToken = org.pixelgram.ui.PixelGramI18n.tr("изм.", "edit");
                    tag = "✏️ " + markToken + " ";
                    tagColor = r.tertiary;
                } else if ("ttl".equals(e.kind)) {
                    markToken = "⏱";
                    tag = "⏱ ";
                    tagColor = r.secondary;
                } else if (org.pixelgram.PixelGramConfig.antiDeleteMark == 2) {
                    markToken = "";
                    tag = "";
                    tagColor = 0;
                } else {
                    markToken = org.pixelgram.PixelGramConfig.antiDeleteMark == 3
                            ? (TextUtils.isEmpty(org.pixelgram.PixelGramConfig.antiDeleteCustomMark) ? "🗑" : org.pixelgram.PixelGramConfig.antiDeleteCustomMark.trim())
                            : (org.pixelgram.PixelGramConfig.antiDeleteMark == 0 ? (org.pixelgram.ui.PixelGramI18n.tr("удалено", "deleted")) : "🗑");
                    tag = markToken + " ";
                    tagColor = org.pixelgram.PixelGramConfig.antiDeleteMarkColor;
                }
                meta.setText(org.pixelgram.ghost.GhostHelper.tintMarkInText(tag + timeStr, markToken, tagColor));
                meta.setTextColor(org.telegram.ui.ActionBar.Theme.getColor(e.isOut
                        ? org.telegram.ui.ActionBar.Theme.key_chat_outTimeText
                        : org.telegram.ui.ActionBar.Theme.key_chat_inTimeText));
                return;
            }

            LinearLayout card = (LinearLayout) holder.itemView;
            LinearLayout top = (LinearLayout) card.getChildAt(0);
            TextView badge = (TextView) top.getChildAt(0);
            TextView time = (TextView) top.getChildAt(1);
            TextView body = (TextView) card.getChildAt(1);

            PixelGramUiHelper.styleCardItem(card, position == 0, position == items.size() - 1);
            boolean isSelected = selectionMode && selectedKeys.contains(itemKey(e));
            if (isSelected) {
                if (card.getBackground() instanceof android.graphics.drawable.GradientDrawable) {
                    android.graphics.drawable.GradientDrawable gd = (android.graphics.drawable.GradientDrawable) card.getBackground().mutate();
                    gd.setColor(androidx.core.graphics.ColorUtils.blendARGB(r.surfaceContainerHigh, r.primary, 0.25f));
                    gd.setStroke(AndroidUtilities.dp(2f), r.primary);
                } else {
                    card.setBackgroundColor(androidx.core.graphics.ColorUtils.setAlphaComponent(r.primary, 52));
                }
            }
            String prefix;
            int badgeColor;
            if ("edited".equals(e.kind)) {
                prefix = org.pixelgram.ui.PixelGramI18n.tr("✏️ Изменено • ", "✏️ Edited • ");
                badgeColor = r.tertiary;
            } else if ("ttl".equals(e.kind)) {
                prefix = org.pixelgram.ui.PixelGramI18n.tr("⏱ Таймер • ", "⏱ TTL • ");
                badgeColor = r.secondary;
            } else {
                prefix = org.pixelgram.ui.PixelGramI18n.tr("🗑 Удалено • ", "🗑 Deleted • ");
                badgeColor = r.primary;
            }
            badge.setText((isSelected ? "✓ " : "") + prefix + e.peerName);
            badge.setTextColor(badgeColor);
            time.setText(e.timestampSec > 0 ? fmt.format(new Date(e.timestampSec * 1000L)) : "");
            time.setTextColor(r.onSurfaceVariant);
            body.setText(linkifyMessageText(e.text, r.primary));
            body.setTextColor(r.onSurface);
        }
    }
}
