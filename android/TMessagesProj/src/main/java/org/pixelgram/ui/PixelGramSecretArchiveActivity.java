package org.pixelgram.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.VideoView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.pixelgram.PixelGramConfig;
import org.pixelgram.ghost.GhostStore;
import org.pixelgram.pixel.PixelHaptics;
import org.pixelgram.pixel.PixelMotion;
import org.pixelgram.pixel.PixelSoundEngine;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Archive viewer for captured self-destructing / view-once / TTL photos and videos.
 */
public class PixelGramSecretArchiveActivity extends BaseFragment {

    private RecyclerListView listView;
    private ArchiveAdapter adapter;
    private TextView emptyView;
    private final List<GhostStore.SecretMediaEntry> entries = new ArrayList<>();
    private final java.util.concurrent.atomic.AtomicInteger loadGeneration = new java.util.concurrent.atomic.AtomicInteger(0);
    private final android.util.LruCache<String, Bitmap> thumbCache =
            new android.util.LruCache<String, Bitmap>(6 * 1024 * 1024) {
                @Override
                protected int sizeOf(String key, Bitmap value) {
                    return value == null ? 0 : value.getByteCount();
                }
            };

    @Override
    public boolean onFragmentCreate() {
        super.onFragmentCreate();
        reloadData();
        return true;
    }

    @Override
    public void onFragmentDestroy() {
        super.onFragmentDestroy();
        thumbCache.evictAll();
    }

    private void reloadData() {
        final int gen = loadGeneration.incrementAndGet();
        Utilities.globalQueue.postRunnable(() -> {
            List<GhostStore.SecretMediaEntry> loaded = GhostStore.getSecretMediaListSync();
            AndroidUtilities.runOnUIThread(() -> {
                if (fragmentView == null || getParentActivity() == null || loadGeneration.get() != gen) {
                    return;
                }
                entries.clear();
                entries.addAll(loaded);
                if (adapter != null) {
                    adapter.notifyDataSetChanged();
                }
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
        actionBar.setTitle(org.pixelgram.ui.PixelGramI18n.tr("Архив исчезающих медиа", "Secret Media Archive"));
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
        adapter = new ArchiveAdapter(context);
        listView.setAdapter(adapter);
        ((FrameLayout) fragmentView).addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        emptyView = new TextView(context);
        emptyView.setText(org.pixelgram.ui.PixelGramI18n.tr("Пока пусто.\nОткрытые и перехваченные фото/видео с таймером появятся здесь автоматически.", "Archive is empty.\nCaptured self-destructing photos and videos will appear here automatically."));
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setTextSize(15);
        emptyView.setPadding(AndroidUtilities.dp(32), 0, AndroidUtilities.dp(32), 0);
        M3SchemeGenerator.Roles roles = PixelGramUiHelper.getRoles();
        emptyView.setTextColor(PixelGramConfig.usesMaterialColors() ? roles.onSurfaceVariant : Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2));
        emptyView.setVisibility(entries.isEmpty() ? View.VISIBLE : View.GONE);
        ((FrameLayout) fragmentView).addView(emptyView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        listView.setOnItemClickListener((v, position) -> {
            if (position >= 0 && position < entries.size()) {
                PixelGramUiHelper.tapFeedback(v);
                openEntryDialog(entries.get(position));
            }
        });

        return fragmentView;
    }

    private void openEntryDialog(GhostStore.SecretMediaEntry entry) {
        Activity act = getParentActivity();
        if (act == null || act.isFinishing()) return;
        boolean ru = PixelGramUiHelper.isRu();
        if (entry == null || android.text.TextUtils.isEmpty(entry.savedPath) || !new java.io.File(entry.savedPath).isFile()) {
            org.telegram.ui.Components.BulletinFactory.of(this).createSimpleBulletin(R.raw.error,
                    org.pixelgram.ui.PixelGramI18n.tr("Файл не найден", "File not found")).show();
            return;
        }
        boolean isVideo = "video".equals(entry.mediaType) || "gif".equals(entry.mediaType);

        LinearLayout container = new LinearLayout(act);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(12), AndroidUtilities.dp(16), AndroidUtilities.dp(8));

        VideoView videoRef = null;
        if (isVideo) {
            VideoView vv = new VideoView(act);
            videoRef = vv;
            vv.setVideoURI(Uri.fromFile(new java.io.File(entry.savedPath)));
            vv.setOnPreparedListener(mp -> {
                mp.setLooping(true);
                vv.start();
            });
            vv.setOnErrorListener((mp, what, extra) -> true);
            container.addView(vv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 300, Gravity.CENTER));
        } else {
            ImageView iv = new ImageView(act);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setAdjustViewBounds(true);
            Bitmap bmp = decodeSampledBitmap(entry.savedPath, 1080, 1080);
            if (bmp != null) {
                iv.setImageBitmap(bmp);
            }
            container.addView(iv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 320, Gravity.CENTER));
        }

        String ttlStr = entry.ttlSeconds > 1000000
                ? (org.pixelgram.ui.PixelGramI18n.tr("Однократное", "View once"))
                : (entry.ttlSeconds + (ru ? " сек." : "s"));
        TextView meta = new TextView(act);
        meta.setPadding(0, AndroidUtilities.dp(10), 0, 0);
        meta.setTextSize(13);
        meta.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2));
        meta.setText((org.pixelgram.ui.PixelGramI18n.tr("Отправитель: ", "Sender: ")) + entry.senderName +
                "\n" + (org.pixelgram.ui.PixelGramI18n.tr("Таймер: ", "Timer: ")) + ttlStr +
                " • " + formatBytes(entry.fileSize));
        container.addView(meta);

        final VideoView stopRef = videoRef;
        AlertDialog dlg = new AlertDialog.Builder(act)
                .setTitle(entry.senderName)
                .setView(container)
                .setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("В Галерею", "Save to Gallery"), (d, w) -> {
                    GhostStore.saveStoredFileToPublicGalleryAsync(act, entry.savedPath, isVideo);
                })
                .setNeutralButton(org.pixelgram.ui.PixelGramI18n.tr("Удалить", "Delete"), (d, w) -> {
                    Activity a = getParentActivity();
                    if (a == null || a.isFinishing()) return;
                    new AlertDialog.Builder(a)
                            .setTitle(org.pixelgram.ui.PixelGramI18n.tr("Удалить из архива?", "Delete from archive?"))
                            .setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Удалить", "Delete"), (dd, ww) -> {
                                PixelHaptics.warning();
                                Utilities.globalQueue.postRunnable(() -> {
                                    GhostStore.deleteSecretMediaSync(entry.id);
                                    reloadData();
                                });
                            })
                            .setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Отмена", "Cancel"), null)
                            .show();
                })
                .setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Закрыть", "Close"), null)
                .setOnDismissListener(d -> {
                    if (stopRef != null) {
                        try { stopRef.stopPlayback(); } catch (Throwable ignored) {}
                    }
                })
                .create();
        if (dlg.getWindow() != null && !PixelGramConfig.allowSecretScreenshots) {
            dlg.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        }
        dlg.show();
    }

    private static Bitmap decodeSampledBitmap(String path, int reqW, int reqH) {
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, opts);
            int inSample = 1;
            if (opts.outHeight > reqH || opts.outWidth > reqW) {
                int halfH = opts.outHeight / 2;
                int halfW = opts.outWidth / 2;
                while ((halfH / inSample) >= reqH && (halfW / inSample) >= reqW) {
                    inSample *= 2;
                }
            }
            opts.inJustDecodeBounds = false;
            opts.inSampleSize = inSample;
            return BitmapFactory.decodeFile(path, opts);
        } catch (Throwable e) {
            return null;
        }
    }

    private static String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.1f KB", bytes / 1024f);
        return String.format(Locale.US, "%.2f MB", bytes / (1024f * 1024f));
    }

    private class ArchiveAdapter extends RecyclerListView.SelectionAdapter {
        private final Context mContext;
        private final SimpleDateFormat fmt = new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault());

        ArchiveAdapter(Context context) {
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
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(10), AndroidUtilities.dp(14), AndroidUtilities.dp(10));

            ImageView thumb = new ImageView(mContext);
            thumb.setId(1);
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            GradientDrawable thumbBg = new GradientDrawable();
            thumbBg.setColor(0x33667788);
            thumbBg.setCornerRadius(AndroidUtilities.dp(12));
            thumb.setBackground(thumbBg);
            thumb.setClipToOutline(true);
            row.addView(thumb, LayoutHelper.createLinear(52, 52, 0, 0, 12, 0));

            LinearLayout col = new LinearLayout(mContext);
            col.setOrientation(LinearLayout.VERTICAL);

            TextView title = new TextView(mContext);
            title.setId(2);
            title.setTextSize(15);
            title.setSingleLine(true);
            col.addView(title);

            TextView sub = new TextView(mContext);
            sub.setId(3);
            sub.setTextSize(12);
            col.addView(sub);

            row.addView(col, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            row.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            PixelMotion.attachPressSpring(row);
            return new RecyclerListView.Holder(row);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            GhostStore.SecretMediaEntry e = entries.get(position);
            LinearLayout row = (LinearLayout) holder.itemView;
            PixelGramUiHelper.styleCardItem(row, position == 0, position == entries.size() - 1);

            M3SchemeGenerator.Roles roles = PixelGramUiHelper.getRoles();
            ImageView thumb = row.findViewById(1);
            TextView title = row.findViewById(2);
            TextView sub = row.findViewById(3);

            boolean isVideo = "video".equals(e.mediaType) || "gif".equals(e.mediaType);
            if (!isVideo) {
                thumb.clearColorFilter();
                final String path = e.savedPath;
                thumb.setTag(path);
                Bitmap cached = thumbCache.get(path);
                if (cached != null && !cached.isRecycled()) {
                    thumb.setImageBitmap(cached);
                } else {
                    thumb.setImageResource(R.drawable.msg_gallery);
                    Utilities.globalQueue.postRunnable(() -> {
                        Bitmap bmp = decodeSampledBitmap(path, 160, 160);
                        if (bmp != null) {
                            thumbCache.put(path, bmp);
                            AndroidUtilities.runOnUIThread(() -> {
                                if (path.equals(thumb.getTag()) && !bmp.isRecycled()) {
                                    thumb.setImageBitmap(bmp);
                                }
                            });
                        }
                    });
                }
            } else {
                thumb.setTag(null);
                thumb.setImageResource(R.drawable.msg_gallery);
                thumb.setColorFilter(PixelGramConfig.usesMaterialColors() ? roles.primary : Color.WHITE);
            }

            title.setTextColor(PixelGramConfig.usesMaterialColors() ? roles.onSurface : Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
            sub.setTextColor(PixelGramConfig.usesMaterialColors() ? roles.onSurfaceVariant : Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2));

            String typeTag = isVideo ? "🎬 Видео" : "🖼 Фото";
            String ttl = e.ttlSeconds > 1000000 ? "1x" : e.ttlSeconds + "s";
            title.setText(e.senderName + "  •  " + typeTag + " (" + ttl + ")");
            sub.setText(fmt.format(new Date(e.capturedAt)) + "  •  " + formatBytes(e.fileSize));
        }
    }
}
