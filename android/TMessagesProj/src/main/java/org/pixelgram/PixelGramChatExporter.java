package org.pixelgram;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.Switch;
import android.widget.TextView;
import android.view.View;

import androidx.core.content.FileProvider;

import org.pixelgram.ui.PixelGramUiHelper;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Rich offline HTML + ZIP chat exporter for PixelGram Android.
 * Looks like a native Telegram/PixelGram chat with photos, playable voice notes (<audio>),
 * round/standard videos, clickable links, reply jump-links, reactions, search, and dark/light theme.
 */
public final class PixelGramChatExporter {

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static final Pattern URL_PATTERN = Pattern.compile("(https?://[^\\s<>\"]+)", Pattern.CASE_INSENSITIVE);
    private static final long MAX_MEDIA_BYTES = 25L * 1024L * 1024L;

    private PixelGramChatExporter() {
    }

    public static void showExportDialog(BaseFragment fragment, long dialogId, String chatTitle) {
        if (fragment == null) return;
        Activity act = fragment.getParentActivity();
        if (act == null || act.isFinishing()) return;
        boolean ru = PixelGramUiHelper.isRu();
        int account = fragment.getCurrentAccount();

        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(8), AndroidUtilities.dp(20), AndroidUtilities.dp(4));

        TextView desc = new TextView(act);
        desc.setTextSize(13.5f);
        desc.setTextColor(PixelGramUiHelper.getRoles().onSurfaceVariant);
        desc.setText(org.pixelgram.ui.PixelGramI18n.tr("Создаст автономный HTML-чат с фото, голосовыми, видео, ссылками, ответами, поиском и темой. Работает без интернета в любом браузере.", "Creates a self-contained HTML chat with photos, voice notes, videos, links, replies, search and theme toggle."));
        box.addView(desc, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        final int[] limits = {200, 500, 1000, 5000, 0};
        final String[] limitLabels = ru
                ? new String[]{
                        "Последние 200 сообщений",
                        "Последние 500 сообщений",
                        "Последние 1000 сообщений",
                        "Последние 5000 сообщений",
                        "Весь чат (без лимита)"}
                : new String[]{
                        "Last 200 messages",
                        "Last 500 messages",
                        "Last 1000 messages",
                        "Last 5000 messages",
                        "Entire chat (no limit)"};
        final int[] selectedIdx = {1};

        RadioGroup rg = new RadioGroup(act);
        final int[] radioIds = new int[limits.length];
        for (int i = 0; i < limits.length; i++) {
            RadioButton rb = new RadioButton(act);
            int id = View.generateViewId();
            radioIds[i] = id;
            rb.setId(id);
            rb.setText(limitLabels[i]);
            rb.setTextColor(PixelGramUiHelper.getRoles().onSurface);
            rb.setTextSize(14.5f);
            rb.setPadding(AndroidUtilities.dp(6), AndroidUtilities.dp(4), AndroidUtilities.dp(4), AndroidUtilities.dp(4));
            rg.addView(rb, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }
        rg.check(radioIds[selectedIdx[0]]);
        rg.setOnCheckedChangeListener((group, checkedId) -> {
            for (int i = 0; i < radioIds.length; i++) {
                if (radioIds[i] == checkedId) {
                    selectedIdx[0] = i;
                    break;
                }
            }
        });
        box.addView(rg, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));

        final boolean[] downloadMissing = {true};
        box.addView(makeSwitchRow(
                act,
                org.pixelgram.ui.PixelGramI18n.tr("Скачивать фото и ГС", "Download missing media"),
                org.pixelgram.ui.PixelGramI18n.tr("Докачать отсутствующие в кэше", "Fetch photos & voice not in cache"),
                true,
                checked -> downloadMissing[0] = checked
        ), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 4));

        final boolean[] includeVideo = {true};
        box.addView(makeSwitchRow(
                act,
                org.pixelgram.ui.PixelGramI18n.tr("Видео и кружки", "Videos & round messages"),
                org.pixelgram.ui.PixelGramI18n.tr("Включать файлы до 25 МБ", "Include files up to 25 MB"),
                true,
                checked -> includeVideo[0] = checked
        ), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 4));

        new AlertDialog.Builder(act)
                .setTitle(org.pixelgram.ui.PixelGramI18n.tr("Экспорт чата (HTML + ZIP)", "Export Chat (HTML + ZIP)"))
                .setView(box)
                .setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Экспортировать", "Export"), (d, w) ->
                        startExport(fragment, account, dialogId, chatTitle, limits[selectedIdx[0]], downloadMissing[0], includeVideo[0]))
                .setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Отмена", "Cancel"), null)
                .show();
    }

    private interface BoolCallback {
        void call(boolean value);
    }

    private static LinearLayout makeSwitchRow(Activity act, String title, String subtitle, boolean initial, BoolCallback onChange) {
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(AndroidUtilities.dp(4), AndroidUtilities.dp(8), AndroidUtilities.dp(2), AndroidUtilities.dp(8));
        row.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector), 2));

        LinearLayout texts = new LinearLayout(act);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView tv = new TextView(act);
        tv.setText(title);
        tv.setTextSize(14.5f);
        tv.setTextColor(PixelGramUiHelper.getRoles().onSurface);
        texts.addView(tv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        TextView sub = new TextView(act);
        sub.setText(subtitle);
        sub.setTextSize(12f);
        sub.setTextColor(PixelGramUiHelper.getRoles().onSurfaceVariant);
        texts.addView(sub, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 1, 0, 0));
        row.addView(texts, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 0, 0, 10, 0));

        Switch sw = new Switch(act);
        sw.setChecked(initial);
        sw.setClickable(false);
        sw.setFocusable(false);
        org.pixelgram.ui.M3SchemeGenerator.Roles roles = PixelGramUiHelper.getRoles();
        int[][] states = new int[][]{
                new int[]{android.R.attr.state_checked},
                new int[]{}
        };
        sw.setThumbTintList(new android.content.res.ColorStateList(states, new int[]{
                roles.primary,
                roles.onSurfaceVariant
        }));
        sw.setTrackTintList(new android.content.res.ColorStateList(states, new int[]{
                org.pixelgram.ui.M3Tokens.withAlpha(roles.primary, 115),
                org.pixelgram.ui.M3Tokens.withAlpha(roles.outlineVariant, 120)
        }));
        row.addView(sw, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

        row.setOnClickListener(v -> {
            boolean next = !sw.isChecked();
            sw.setChecked(next);
            onChange.call(next);
        });
        return row;
    }

    private static void startExport(BaseFragment fragment, int account, long dialogId, String chatTitle,
                                    int maxMessages, boolean downloadMissing, boolean includeVideo) {
        Activity act = fragment.getParentActivity();
        if (act == null || act.isFinishing()) return;
        boolean ru = PixelGramUiHelper.isRu();
        AtomicBoolean cancelled = new AtomicBoolean(false);

        LinearLayout pBox = new LinearLayout(act);
        pBox.setOrientation(LinearLayout.VERTICAL);
        pBox.setPadding(AndroidUtilities.dp(24), AndroidUtilities.dp(18), AndroidUtilities.dp(24), AndroidUtilities.dp(12));
        TextView statusTv = new TextView(act);
        statusTv.setTextSize(14);
        statusTv.setTextColor(PixelGramUiHelper.getRoles().onSurface);
        statusTv.setText(org.pixelgram.ui.PixelGramI18n.tr("Подготовка истории...", "Preparing history..."));
        pBox.addView(statusTv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));
        ProgressBar pb = new ProgressBar(act, null, android.R.attr.progressBarStyleHorizontal);
        pb.setIndeterminate(true);
        pBox.addView(pb, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        AlertDialog progressDialog = new AlertDialog.Builder(act)
                .setTitle(org.pixelgram.ui.PixelGramI18n.tr("Экспорт чата...", "Exporting chat..."))
                .setView(pBox)
                .setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Отмена", "Cancel"), (d, w) -> cancelled.set(true))
                .create();
        progressDialog.setCanceledOnTouchOutside(false);
        progressDialog.show();

        org.telegram.tlgen.TLGen_InputPeer inputPeer = MessagesController.getInstance(account).getInputPeer(dialogId);
        if (inputPeer == null || inputPeer instanceof org.telegram.tlgen.TLGen_InputPeer_inputPeerEmpty) {
            progressDialog.dismiss();
            BulletinFactory.of(fragment).createErrorBulletin(org.pixelgram.ui.PixelGramI18n.tr("Чат недоступен для экспорта", "Chat unavailable")).show();
            return;
        }

        List<TLRPC.Message> collected = new ArrayList<>();
        Set<Integer> seenIds = new HashSet<>();
        Map<Long, String> senderNames = new HashMap<>();
        int[] totalKnown = {0};
        fetchHistoryPage(account, inputPeer, 0, maxMessages, collected, seenIds, senderNames, totalKnown, cancelled,
                count -> AndroidUtilities.runOnUIThread(() -> {
                    String txt;
                    if (maxMessages > 0) {
                        txt = ru ? ("Загружено сообщений: " + count + " / " + maxMessages)
                                : ("Loaded messages: " + count + " / " + maxMessages);
                    } else if (totalKnown[0] > 0) {
                        txt = ru ? ("Загружено сообщений: " + count + " / ~" + totalKnown[0])
                                : ("Loaded messages: " + count + " / ~" + totalKnown[0]);
                    } else {
                        txt = ru ? ("Загружено сообщений: " + count)
                                : ("Loaded messages: " + count);
                    }
                    statusTv.setText(txt);
                }),
                waitSec -> AndroidUtilities.runOnUIThread(() ->
                        statusTv.setText(ru ? ("Пауза Telegram (" + waitSec + " сек) — продолжаю...")
                                : ("Telegram rate limit (" + waitSec + "s) — resuming..."))),
                () -> {
                    if (cancelled.get()) {
                        AndroidUtilities.runOnUIThread(progressDialog::dismiss);
                        return;
                    }
                    EXEC.execute(() -> buildArchive(fragment, account, dialogId, chatTitle, collected, senderNames,
                            downloadMissing, includeVideo, cancelled, progressDialog, statusTv, pb));
                });
    }

    private static void fetchHistoryPage(int account, org.telegram.tlgen.TLGen_InputPeer peer, int offsetId, int maxMessages,
                                         List<TLRPC.Message> collected, Set<Integer> seenIds,
                                         Map<Long, String> senderNames, int[] totalKnown,
                                         AtomicBoolean cancelled, IntCallback onProgress, IntCallback onFloodWait,
                                         Runnable onDone) {
        boolean unlimited = maxMessages <= 0;
        if (cancelled.get() || (!unlimited && collected.size() >= maxMessages)) {
            onDone.run();
            return;
        }
        int remaining = unlimited ? 100 : Math.min(100, maxMessages - collected.size());
        org.telegram.tlgen.TLMethod_messages_getHistory req = new org.telegram.tlgen.TLMethod_messages_getHistory();
        req.peer = peer;
        req.offset_id = offsetId;
        req.limit = remaining;
        ConnectionsManager.getInstance(account).sendRequest(req, (response, error) -> {
            if (cancelled.get()) {
                onDone.run();
                return;
            }
            if (error != null) {
                if (error.text != null && error.text.startsWith("FLOOD_WAIT_")) {
                    int waitSec = 5;
                    try {
                        waitSec = Math.max(1, Integer.parseInt(error.text.substring("FLOOD_WAIT_".length())));
                    } catch (Throwable ignored) {
                    }
                    if (waitSec <= 120) {
                        onFloodWait.call(waitSec);
                        long delayMs = (waitSec + 1L) * 1000L;
                        AndroidUtilities.runOnUIThread(
                                () -> fetchHistoryPage(account, peer, offsetId, maxMessages, collected, seenIds, senderNames, totalKnown, cancelled, onProgress, onFloodWait, onDone),
                                delayMs
                        );
                        return;
                    }
                }
                onDone.run();
                return;
            }
            if (!(response instanceof org.telegram.tlgen.TLGen_messages_Messages)) {
                onDone.run();
                return;
            }
            org.telegram.tlgen.TLGen_messages_Messages res = (org.telegram.tlgen.TLGen_messages_Messages) response;
            if (res.count > totalKnown[0]) {
                totalKnown[0] = res.count;
            }
            if (res.users != null) {
                for (org.telegram.tlgen.TLGen_User u : res.users) {
                    if (u != null) senderNames.put(u.id, UserObject.getUserName(u));
                }
            }
            if (res.chats != null) {
                for (org.telegram.tlgen.TLGen_Chat c : res.chats) {
                    if (c != null && !TextUtils.isEmpty(c.title)) senderNames.put(-c.id, c.title);
                }
            }
            if (res.messages == null || res.messages.isEmpty()) {
                onDone.run();
                return;
            }
            int minId = offsetId;
            int added = 0;
            for (TLRPC.Message m : res.messages) {
                if (m == null) continue;
                if (m.id > 0 && (minId == 0 || m.id < minId)) {
                    minId = m.id;
                }
                if (m.id > 0 && !seenIds.add(m.id)) {
                    continue;
                }
                collected.add(m);
                added++;
            }
            onProgress.call(collected.size());
            boolean hasMore = added > 0 && minId > 0 && (minId != offsetId || offsetId == 0)
                    && (unlimited || collected.size() < maxMessages)
                    && (res.messages.size() >= remaining || (res.count > 0 && collected.size() < res.count));
            if (hasMore) {
                final int nextOff = minId;
                AndroidUtilities.runOnUIThread(
                        () -> fetchHistoryPage(account, peer, nextOff, maxMessages, collected, seenIds, senderNames, totalKnown, cancelled, onProgress, onFloodWait, onDone),
                        240L
                );
            } else {
                onDone.run();
            }
        });
    }

    private interface IntCallback {
        void call(int value);
    }

    private static void buildArchive(BaseFragment fragment, int account, long dialogId, String chatTitle,
                                     List<TLRPC.Message> messages, Map<Long, String> senderNames,
                                     boolean downloadMissing, boolean includeVideo, AtomicBoolean cancelled,
                                     AlertDialog progressDialog, TextView statusTv, ProgressBar pb) {
        boolean ru = PixelGramUiHelper.isRu();
        try {
            Collections.sort(messages, (a, b) -> {
                if (a.date != b.date) return Integer.compare(a.date, b.date);
                return Integer.compare(a.id, b.id);
            });

            String safeTitle = safeFileName(TextUtils.isEmpty(chatTitle) ? ("chat_" + dialogId) : chatTitle);
            String stamp = new SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US).format(new Date());
            String folderName = "PixelGram_" + safeTitle + "_" + stamp;

            File rootBase = new File(ApplicationLoader.applicationContext.getExternalFilesDir(null), "PixelGramExports");
            File exportDir = new File(rootBase, folderName);
            File mediaDir = new File(exportDir, "media");
            if (!mediaDir.exists()) mediaDir.mkdirs();

            long selfId = UserConfig.getInstance(account).getClientUserId();
            Map<Integer, String> replySnippets = new HashMap<>(messages.size());
            for (TLRPC.Message m : messages) {
                if (m != null && m.id > 0 && !TextUtils.isEmpty(m.message)) {
                    String sn = m.message.replace('\n', ' ');
                    if (sn.length() > 80) sn = sn.substring(0, 77) + "...";
                    replySnippets.put(m.id, sn);
                }
            }

            AndroidUtilities.runOnUIThread(() -> {
                pb.setIndeterminate(false);
                pb.setMax(Math.max(1, messages.size()));
                pb.setProgress(0);
            });

            int photoCount = 0;
            int voiceCount = 0;
            int videoCount = 0;
            int fileCount = 0;
            int uiStep = messages.size() > 5000 ? 25 : 8;
            File bodyTmpFile = new File(exportDir, ".body.tmp");
            StringBuilder rowBuf = new StringBuilder(1024);
            SimpleDateFormat dayFmt = new SimpleDateFormat("d MMMM yyyy", ru ? new Locale("ru") : Locale.US);
            SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm", Locale.getDefault());
            String lastDay = "";

            try (BufferedWriter bw = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(bodyTmpFile), StandardCharsets.UTF_8), 65536)) {
                for (int idx = 0; idx < messages.size(); idx++) {
                    if (cancelled.get()) break;
                    TLRPC.Message m = messages.get(idx);
                    if (m == null) continue;
                    final int curIdx = idx + 1;
                    if (curIdx % uiStep == 0 || curIdx == messages.size()) {
                        AndroidUtilities.runOnUIThread(() -> {
                            pb.setProgress(curIdx);
                            statusTv.setText(ru ? ("Экспорт: " + curIdx + " / " + messages.size())
                                    : ("Exporting: " + curIdx + " / " + messages.size()));
                        });
                    }

                    rowBuf.setLength(0);
                    String dayStr = dayFmt.format(new Date(m.date * 1000L));
                    if (!dayStr.equals(lastDay)) {
                        lastDay = dayStr;
                        rowBuf.append("<div class=\"day\"><span>").append(esc(dayStr)).append("</span></div>\n");
                    }

                    long senderId = getSenderId(m, dialogId);
                    boolean out = m.out || (senderId == selfId && dialogId != selfId);
                    String sender = resolveSender(account, senderId, senderNames, out, ru);
                    String timeStr = timeFmt.format(new Date(m.date * 1000L));

                    String kindTag = "text";
                    StringBuilder mediaHtml = new StringBuilder();

                    MessageObject mo = null;
                    if (m.media != null && !(m.media instanceof TLRPC.TL_messageMediaEmpty)
                            && !(m.media instanceof TLRPC.TL_messageMediaWebPage)) {
                        try {
                            mo = new MessageObject(account, m, false, false);
                        } catch (Throwable ignored) {
                        }
                    }

                    if (mo != null && (mo.isPhoto() || mo.isVoice() || (includeVideo && (mo.isVideo() || mo.isRoundVideo())) || mo.isMusic() || mo.isDocument())) {
                        boolean wantDownload = downloadMissing && (mo.isPhoto() || mo.isVoice() || (includeVideo && mo.isRoundVideo()));
                        File src = resolveMediaFile(account, mo, wantDownload, cancelled);
                        if (src != null && src.isFile() && src.length() > 0 && src.length() <= MAX_MEDIA_BYTES) {
                            String ext = guessExt(src.getName(), mo);
                            String outName = (mo.isPhoto() ? "photo_" : mo.isVoice() ? "voice_" : mo.isRoundVideo() ? "circle_" : mo.isVideo() ? "video_" : "file_") + m.id + ext;
                            File dst = new File(mediaDir, outName);
                            copyFile(src, dst);
                            String rel = "media/" + outName;
                            if (mo.isPhoto()) {
                                photoCount++;
                                kindTag = "photo";
                                mediaHtml.append("<img class=\"photo\" loading=\"lazy\" src=\"").append(rel).append("\" onclick=\"openBox(this.src)\" alt=\"photo\">");
                            } else if (mo.isVoice()) {
                                voiceCount++;
                                kindTag = "voice";
                                int durSec = Math.max(0, (int) Math.round(mo.getDuration()));
                                mediaHtml.append("<div class=\"voice-wrap\"><span class=\"vtag\">&#127908; ")
                                        .append(formatDur(durSec)).append("</span><audio controls preload=\"none\" src=\"").append(rel).append("\"></audio></div>");
                            } else if (mo.isRoundVideo()) {
                                videoCount++;
                                kindTag = "video";
                                mediaHtml.append("<video class=\"circle\" controls preload=\"none\" src=\"").append(rel).append("\"></video>");
                            } else if (mo.isVideo()) {
                                videoCount++;
                                kindTag = "video";
                                mediaHtml.append("<video class=\"vid\" controls preload=\"none\" src=\"").append(rel).append("\"></video>");
                            } else {
                                fileCount++;
                                String docName = mo.getDocumentName();
                                if (TextUtils.isEmpty(docName)) docName = outName;
                                mediaHtml.append("<a class=\"file\" href=\"").append(rel).append("\" download>&#128206; ")
                                        .append(esc(docName)).append(" (").append(AndroidUtilities.formatFileSize(src.length())).append(")</a>");
                            }
                        } else if (mo.isPhoto()) {
                            mediaHtml.append("<div class=\"miss\">[Фото не скачано]</div>");
                        } else if (mo.isVoice()) {
                            mediaHtml.append("<div class=\"miss\">[Голосовое не скачано]</div>");
                        } else if (mo.isVideo() || mo.isRoundVideo()) {
                            mediaHtml.append("<div class=\"miss\">[Видео не включено / &gt;25 МБ]</div>");
                        }
                    }

                    String textRaw = m.message != null ? m.message : "";
                    boolean hasLink = URL_PATTERN.matcher(textRaw).find();
                    if (hasLink && "text".equals(kindTag)) kindTag = "link";

                    rowBuf.append("<div id=\"msg-").append(m.id).append("\" class=\"msg ").append(out ? "out" : "in")
                            .append("\" data-kind=\"").append(kindTag).append(hasLink ? " link" : "").append("\">");
                    if (!out) {
                        rowBuf.append("<div class=\"sender\">").append(esc(sender)).append("</div>");
                    }
                    if (m.fwd_from != null) {
                        String fwd = !TextUtils.isEmpty(m.fwd_from.from_name) ? m.fwd_from.from_name : (org.pixelgram.ui.PixelGramI18n.tr("Переслано", "Forwarded"));
                        rowBuf.append("<div class=\"fwd\">&#8618; ").append(esc(fwd)).append("</div>");
                    }
                    if (m.reply_to != null && m.reply_to.reply_to_msg_id > 0) {
                        String rSnippet = replySnippets.get(m.reply_to.reply_to_msg_id);
                        if (TextUtils.isEmpty(rSnippet)) {
                            rSnippet = ru ? ("Сообщение #" + m.reply_to.reply_to_msg_id) : ("Message #" + m.reply_to.reply_to_msg_id);
                        }
                        rowBuf.append("<a class=\"reply\" href=\"#msg-").append(m.reply_to.reply_to_msg_id).append("\">")
                                .append(esc(rSnippet)).append("</a>");
                    }
                    rowBuf.append(mediaHtml);
                    if (!textRaw.isEmpty()) {
                        rowBuf.append("<div class=\"txt\">").append(linkifyEscaped(textRaw)).append("</div>");
                    }
                    if (m.media instanceof TLRPC.TL_messageMediaWebPage) {
                        org.telegram.tlgen.TLGen_WebPage wp = ((TLRPC.TL_messageMediaWebPage) m.media).webpage;
                        if (wp != null && !TextUtils.isEmpty(wp.url) && !textRaw.contains(wp.url)) {
                            rowBuf.append("<a class=\"wp\" href=\"").append(esc(wp.url)).append("\" target=\"_blank\" rel=\"noopener\">")
                                    .append(esc(!TextUtils.isEmpty(wp.title) ? wp.title : wp.url)).append("</a>");
                        }
                    }
                    if (m.reactions != null && m.reactions.results != null && !m.reactions.results.isEmpty()) {
                        rowBuf.append("<div class=\"reacts\">");
                        for (TLRPC.ReactionCount rc : m.reactions.results) {
                            if (rc != null && rc.reaction instanceof TLRPC.TL_reactionEmoji) {
                                String em = ((TLRPC.TL_reactionEmoji) rc.reaction).emoticon;
                                rowBuf.append("<span>").append(esc(em)).append(" ").append(rc.count).append("</span>");
                            }
                        }
                        rowBuf.append("</div>");
                    }
                    rowBuf.append("<div class=\"meta\">").append(m.edit_date > 0 ? (org.pixelgram.ui.PixelGramI18n.tr("изм. ", "edited ")) : "")
                            .append(esc(timeStr)).append("</div></div>\n");
                    bw.write(rowBuf.toString());
                }
            }

            if (cancelled.get()) {
                deleteRec(exportDir);
                AndroidUtilities.runOnUIThread(progressDialog::dismiss);
                return;
            }

            String titleSafe = TextUtils.isEmpty(chatTitle) ? ("Chat " + dialogId) : chatTitle;
            File htmlFile = new File(exportDir, "index.html");
            try (OutputStream outStream = new BufferedOutputStream(new FileOutputStream(htmlFile), 65536)) {
                outStream.write(buildHtmlHeader(titleSafe, messages.size(), photoCount, voiceCount, videoCount, fileCount, ru).getBytes(StandardCharsets.UTF_8));
                try (InputStream bodyIn = new BufferedInputStream(new FileInputStream(bodyTmpFile), 65536)) {
                    byte[] copyBuf = new byte[32768];
                    int n;
                    while ((n = bodyIn.read(copyBuf)) > 0) {
                        outStream.write(copyBuf, 0, n);
                    }
                }
                outStream.write(buildHtmlFooter().getBytes(StandardCharsets.UTF_8));
                outStream.flush();
            } finally {
                //noinspection ResultOfMethodCallIgnored
                bodyTmpFile.delete();
            }

            AndroidUtilities.runOnUIThread(() -> {
                pb.setIndeterminate(true);
                statusTv.setText(org.pixelgram.ui.PixelGramI18n.tr("Упаковка в ZIP...", "Packing ZIP archive..."));
            });

            File zipFile = new File(rootBase, folderName + ".zip");
            zipDirectory(exportDir, zipFile);
            String downloadsPath = saveZipToDownloads(zipFile, folderName + ".zip");

            final int totalM = messages.size();
            final int fPhotos = photoCount, fVoices = voiceCount, fVideos = videoCount;
            AndroidUtilities.runOnUIThread(() -> {
                progressDialog.dismiss();
                Activity act = fragment.getParentActivity();
                if (act == null || act.isFinishing()) return;
                String summary = ru
                        ? ("Сообщений: " + totalM + "\nФото: " + fPhotos + " · ГС: " + fVoices + " · Видео: " + fVideos
                                + "\n\nФайл сохранён:\n" + downloadsPath)
                        : ("Messages: " + totalM + "\nPhotos: " + fPhotos + " · Voice: " + fVoices + " · Video: " + fVideos
                                + "\n\nSaved to:\n" + downloadsPath);
                new AlertDialog.Builder(act)
                        .setTitle(org.pixelgram.ui.PixelGramI18n.tr("Экспорт готов!", "Export Complete!"))
                        .setMessage(summary)
                        .setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Открыть чат", "Open Chat"), (d, w) -> openWithProvider(act, htmlFile, "text/html", false))
                        .setNeutralButton(org.pixelgram.ui.PixelGramI18n.tr("Поделиться ZIP", "Share ZIP"), (d, w) -> openWithProvider(act, zipFile, "application/zip", true))
                        .setNegativeButton("OK", null)
                        .show();
            });
        } catch (Throwable t) {
            AndroidUtilities.runOnUIThread(() -> {
                progressDialog.dismiss();
                BulletinFactory.of(fragment).createErrorBulletin(
                        ru ? ("Ошибка экспорта: " + t.getMessage()) : ("Export failed: " + t.getMessage())).show();
            });
        }
    }

    private static File resolveMediaFile(int account, MessageObject mo, boolean downloadIfMissing, AtomicBoolean cancelled) {
        try {
            FileLoader fl = FileLoader.getInstance(account);
            File f = fl.getPathToMessage(mo.messageOwner);
            if (f != null && f.isFile() && f.length() > 0) return f;
            if (!downloadIfMissing || cancelled.get()) return null;

            final Object lock = new Object();
            final boolean[] done = {false};
            final NotificationCenter.NotificationCenterDelegate del = (id, acc, args) -> {
                if (id == NotificationCenter.fileLoaded || id == NotificationCenter.fileLoadFailed) {
                    synchronized (lock) {
                        File cur = fl.getPathToMessage(mo.messageOwner);
                        if (id == NotificationCenter.fileLoadFailed || (cur != null && cur.isFile() && cur.length() > 0)) {
                            done[0] = true;
                            lock.notifyAll();
                        }
                    }
                }
            };
            AndroidUtilities.runOnUIThread(() -> {
                NotificationCenter.getInstance(account).addObserver(del, NotificationCenter.fileLoaded);
                NotificationCenter.getInstance(account).addObserver(del, NotificationCenter.fileLoadFailed);
                if (mo.isPhoto() && mo.photoThumbs != null && !mo.photoThumbs.isEmpty()) {
                    TLRPC.PhotoSize best = FileLoader.getClosestPhotoSizeWithSize(mo.photoThumbs, 1280);
                    if (best != null) {
                        fl.loadFile(org.telegram.messenger.ImageLocation.getForPhoto(best, mo.photoThumbsObject instanceof TLRPC.Photo ? (TLRPC.Photo) mo.photoThumbsObject : null),
                                mo, "jpg", FileLoader.PRIORITY_HIGH, 0);
                    }
                } else if (mo.getDocument() != null) {
                    fl.loadFile(mo.getDocument(), mo, FileLoader.PRIORITY_HIGH, 0);
                }
            });
            long deadline = System.currentTimeMillis() + 8000L;
            synchronized (lock) {
                while (!done[0] && !cancelled.get() && System.currentTimeMillis() < deadline) {
                    try {
                        lock.wait(400L);
                    } catch (InterruptedException ignored) {
                        break;
                    }
                }
            }
            AndroidUtilities.runOnUIThread(() -> {
                NotificationCenter.getInstance(account).removeObserver(del, NotificationCenter.fileLoaded);
                NotificationCenter.getInstance(account).removeObserver(del, NotificationCenter.fileLoadFailed);
            });
            f = fl.getPathToMessage(mo.messageOwner);
            return (f != null && f.isFile() && f.length() > 0) ? f : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static long getSenderId(TLRPC.Message m, long dialogId) {
        if (m.from_id != null) {
            if (m.from_id.user_id != 0) return m.from_id.user_id;
            if (m.from_id.channel_id != 0) return -m.from_id.channel_id;
            if (m.from_id.chat_id != 0) return -m.from_id.chat_id;
        }
        return dialogId;
    }

    private static String resolveSender(int account, long senderId, Map<Long, String> cache, boolean out, boolean ru) {
        if (out) return org.pixelgram.ui.PixelGramI18n.tr("Вы", "You");
        String n = cache.get(senderId);
        if (!TextUtils.isEmpty(n)) return n;
        if (senderId > 0) {
            org.telegram.tlgen.TLGen_User u = MessagesController.getInstance(account).getUser(senderId);
            if (u != null) return UserObject.getUserName(u);
        } else if (senderId < 0) {
            org.telegram.tlgen.TLGen_Chat c = MessagesController.getInstance(account).getChat(-senderId);
            if (c != null && !TextUtils.isEmpty(c.title)) return c.title;
        }
        return "ID " + Math.abs(senderId);
    }

    private static String guessExt(String name, MessageObject mo) {
        int dot = name != null ? name.lastIndexOf('.') : -1;
        if (dot >= 0 && dot < name.length() - 1 && name.length() - dot <= 6) {
            String ext = name.substring(dot).toLowerCase(Locale.US);
            if (ext.matches("\\.[a-z0-9]+")) return ext;
        }
        if (mo.isPhoto()) return ".jpg";
        if (mo.isVoice()) return ".ogg";
        if (mo.isVideo() || mo.isRoundVideo()) return ".mp4";
        return ".bin";
    }

    private static String formatDur(int sec) {
        return String.format(Locale.US, "%d:%02d", sec / 60, sec % 60);
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    private static String linkifyEscaped(String raw) {
        Matcher m = URL_PATTERN.matcher(raw);
        StringBuilder out = new StringBuilder(raw.length() + 32);
        int last = 0;
        while (m.find()) {
            out.append(esc(raw.substring(last, m.start())).replace("\n", "<br>"));
            String url = esc(m.group(1));
            out.append("<a href=\"").append(url).append("\" target=\"_blank\" rel=\"noopener\">").append(url).append("</a>");
            last = m.end();
        }
        out.append(esc(raw.substring(last)).replace("\n", "<br>"));
        return out.toString();
    }

    private static String buildHtmlHeader(String title, int count, int photos, int voices, int videos, int files, boolean ru) {
        String exportedAt = new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(new Date());
        return "<!DOCTYPE html><html lang=\"" + (org.pixelgram.ui.PixelGramI18n.tr("ru", "en")) + "\"><head><meta charset=\"UTF-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                + "<title>" + esc(title) + " — PixelGram Export</title><style>"
                + ":root{--bg:#0e0c14;--surf:#181523;--in:#201c2d;--out:#5d3c7a;--txt:#f4f1f9;--mut:#a8a0b8;--acc:#c8b6ff;--bd:rgba(255,255,255,.09)}"
                + "body.light{--bg:#f2f0f6;--surf:#ffffff;--in:#ffffff;--out:#e4d9ff;--txt:#1b1724;--mut:#645d75;--acc:#6c4bb8;--bd:rgba(0,0,0,.09)}"
                + "*{box-sizing:border-box}body{margin:0;background:var(--bg);color:var(--txt);font:15px/1.45 -apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif}"
                + "header{position:sticky;top:0;z-index:20;background:var(--surf);border-bottom:1px solid var(--bd);padding:12px 16px;backdrop-filter:blur(12px)}"
                + ".hrow{display:flex;align-items:center;justify-content:space-between;gap:12px;max-width:860px;margin:0 auto}"
                + "h1{margin:0;font-size:18px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}"
                + ".sub{font-size:12px;color:var(--mut);margin-top:2px}"
                + ".btn{background:var(--in);color:var(--txt);border:1px solid var(--bd);border-radius:99px;padding:6px 12px;cursor:pointer;font-size:13px}"
                + ".tools{display:flex;gap:8px;flex-wrap:wrap;max-width:860px;margin:10px auto 0;align-items:center}"
                + ".tools input{flex:1;min-width:160px;background:var(--bg);color:var(--txt);border:1px solid var(--bd);border-radius:99px;padding:7px 14px;outline:none}"
                + ".chip{border:1px solid var(--bd);background:transparent;color:var(--mut);padding:5px 11px;border-radius:99px;cursor:pointer;font-size:12px}"
                + ".chip.act{background:var(--acc);color:#120d1d;border-color:transparent;font-weight:600}"
                + "main{max-width:860px;margin:0 auto;padding:18px 14px 48px;display:flex;flex-direction:column;gap:8px}"
                + ".day{text-align:center;margin:14px 0 6px}.day span{background:var(--surf);border:1px solid var(--bd);padding:4px 12px;border-radius:99px;font-size:12px;color:var(--mut)}"
                + ".msg{max-width:82%;padding:9px 13px;border-radius:18px;border:1px solid var(--bd);word-wrap:break-word}"
                + ".msg.in{align-self:flex-start;background:var(--in);border-bottom-left-radius:6px}"
                + ".msg.out{align-self:flex-end;background:var(--out);border-bottom-right-radius:6px}"
                + ".sender{font-weight:700;font-size:12.5px;color:var(--acc);margin-bottom:3px}"
                + ".fwd{font-size:12px;color:var(--acc);margin-bottom:4px}"
                + ".reply{display:block;text-decoration:none;color:var(--mut);border-left:3px solid var(--acc);padding:2px 8px;margin-bottom:5px;font-size:12.5px;background:rgba(128,128,128,.12);border-radius:6px}"
                + ".txt a,.wp{color:var(--acc)}.photo{display:block;max-width:100%;max-height:420px;border-radius:12px;margin:4px 0;cursor:zoom-in}"
                + ".voice-wrap{display:flex;align-items:center;gap:8px;flex-wrap:wrap;margin:4px 0}.vtag{font-size:12px;color:var(--acc);font-weight:600}"
                + "audio{max-width:260px;height:36px}.vid{max-width:100%;max-height:380px;border-radius:12px;margin:4px 0}"
                + ".circle{width:230px;height:230px;border-radius:50%;object-fit:cover;margin:4px 0;display:block}"
                + ".file{display:inline-block;padding:8px 12px;background:rgba(128,128,128,.16);border-radius:12px;color:var(--txt);text-decoration:none;margin:4px 0}"
                + ".wp{display:block;margin-top:5px;font-size:13px;padding:6px 10px;border-left:3px solid var(--acc);background:rgba(128,128,128,.12);border-radius:6px;text-decoration:none}"
                + ".reacts{display:flex;gap:6px;margin-top:5px;flex-wrap:wrap}.reacts span{font-size:12px;background:rgba(128,128,128,.18);padding:2px 8px;border-radius:99px}"
                + ".miss{font-size:12.5px;color:var(--mut);font-style:italic;margin:3px 0}"
                + ".meta{font-size:11px;color:var(--mut);text-align:right;margin-top:3px}.hidden{display:none!important}"
                + "#box{position:fixed;inset:0;background:rgba(0,0,0,.92);display:none;align-items:center;justify-content:center;z-index:99}"
                + "#box img{max-width:95vw;max-height:92vh;border-radius:8px}"
                + "</style></head><body>"
                + "<header><div class=\"hrow\"><div><h1>" + esc(title) + "</h1><div class=\"sub\">"
                + count + (org.pixelgram.ui.PixelGramI18n.tr(" сообщ. · ", " msgs · ")) + photos + (org.pixelgram.ui.PixelGramI18n.tr(" фото · ", " photos · "))
                + voices + (org.pixelgram.ui.PixelGramI18n.tr(" ГС · ", " voice · ")) + videos + (org.pixelgram.ui.PixelGramI18n.tr(" видео · ", " video · "))
                + files + (org.pixelgram.ui.PixelGramI18n.tr(" файлов · ", " files · ")) + esc(exportedAt)
                + "</div></div><button class=\"btn\" onclick=\"document.body.classList.toggle('light')\">&#9728;/&#127769;</button></div>"
                + "<div class=\"tools\"><input id=\"q\" placeholder=\"" + (org.pixelgram.ui.PixelGramI18n.tr("Поиск по чату...", "Search messages...")) + "\" oninput=\"flt()\">"
                + "<button class=\"chip act\" onclick=\"setK('all',this)\">" + (org.pixelgram.ui.PixelGramI18n.tr("Все", "All")) + "</button>"
                + "<button class=\"chip\" onclick=\"setK('photo',this)\">" + (org.pixelgram.ui.PixelGramI18n.tr("Фото", "Photos")) + "</button>"
                + "<button class=\"chip\" onclick=\"setK('voice',this)\">" + (org.pixelgram.ui.PixelGramI18n.tr("ГС", "Voice")) + "</button>"
                + "<button class=\"chip\" onclick=\"setK('video',this)\">" + (org.pixelgram.ui.PixelGramI18n.tr("Видео", "Video")) + "</button>"
                + "<button class=\"chip\" onclick=\"setK('link',this)\">" + (org.pixelgram.ui.PixelGramI18n.tr("Ссылки", "Links")) + "</button>"
                + "</div></header><main>";
    }

    private static String buildHtmlFooter() {
        return "</main>"
                + "<div id=\"box\" onclick=\"this.style.display='none'\"><img id=\"bimg\"></div>"
                + "<script>let curK='all';function openBox(s){document.getElementById('bimg').src=s;document.getElementById('box').style.display='flex'}"
                + "function setK(k,b){curK=k;document.querySelectorAll('.chip').forEach(c=>c.classList.remove('act'));b.classList.add('act');flt()}"
                + "function flt(){const q=document.getElementById('q').value.toLowerCase();document.querySelectorAll('.msg').forEach(m=>{"
                + "const okK=curK==='all'||(m.dataset.kind||'').includes(curK);const okQ=!q||m.textContent.toLowerCase().includes(q);"
                + "m.classList.toggle('hidden',!(okK&&okQ));});}</script></body></html>";
    }

    private static String saveZipToDownloads(File zipFile, String fileName) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentResolver cr = ApplicationLoader.applicationContext.getContentResolver();
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
                cv.put(MediaStore.Downloads.MIME_TYPE, "application/zip");
                cv.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/PixelGramExports");
                Uri uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (uri != null) {
                    try (OutputStream os = cr.openOutputStream(uri);
                         InputStream is = new FileInputStream(zipFile)) {
                        if (os != null) {
                            byte[] buf = new byte[16384];
                            int n;
                            while ((n = is.read(buf)) > 0) os.write(buf, 0, n);
                        }
                    }
                    return "Downloads/PixelGramExports/" + fileName;
                }
            } else {
                File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "PixelGramExports");
                if (!dir.exists()) dir.mkdirs();
                File dst = new File(dir, fileName);
                copyFile(zipFile, dst);
                return dst.getAbsolutePath();
            }
        } catch (Throwable ignored) {
        }
        return zipFile.getAbsolutePath();
    }

    private static void openWithProvider(Activity act, File file, String mime, boolean share) {
        try {
            Uri uri = FileProvider.getUriForFile(act, ApplicationLoader.getApplicationId() + ".provider", file);
            Intent intent = new Intent(share ? Intent.ACTION_SEND : Intent.ACTION_VIEW);
            if (share) {
                intent.setType(mime);
                intent.putExtra(Intent.EXTRA_STREAM, uri);
            } else {
                intent.setDataAndType(uri, mime);
            }
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            act.startActivity(share ? Intent.createChooser(intent, file.getName()) : intent);
        } catch (Throwable t) {
            android.widget.Toast.makeText(act, t.getMessage(), android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    private static void copyFile(File src, File dst) throws Exception {
        try (InputStream in = new BufferedInputStream(new FileInputStream(src));
             OutputStream out = new BufferedOutputStream(new FileOutputStream(dst))) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
    }

    private static void zipDirectory(File dir, File zipFile) throws Exception {
        try (ZipOutputStream zos = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(zipFile)))) {
            addDirToZip(dir, dir, zos);
        }
    }

    private static void addDirToZip(File root, File cur, ZipOutputStream zos) throws Exception {
        File[] files = cur.listFiles();
        if (files == null) return;
        byte[] buf = new byte[16384];
        for (File f : files) {
            if (f.isDirectory()) {
                addDirToZip(root, f, zos);
            } else {
                String rel = root.toURI().relativize(f.toURI()).getPath();
                zos.putNextEntry(new ZipEntry(rel));
                try (InputStream in = new BufferedInputStream(new FileInputStream(f))) {
                    int n;
                    while ((n = in.read(buf)) > 0) zos.write(buf, 0, n);
                }
                zos.closeEntry();
            }
        }
    }

    private static void deleteRec(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) {
                for (File c : children) deleteRec(c);
            }
        }
        f.delete();
    }

    private static String safeFileName(String s) {
        String clean = s.replaceAll("[^A-Za-zА-Яа-яЁё0-9_\\- ]+", "_").trim();
        if (clean.isEmpty()) return "chat";
        if (clean.length() > 36) clean = clean.substring(0, 36);
        return clean.replace(' ', '_');
    }
}
