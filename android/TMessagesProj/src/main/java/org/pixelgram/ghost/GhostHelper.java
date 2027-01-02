package org.pixelgram.ghost;

import android.text.TextUtils;

import org.pixelgram.PixelGramConfig;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.tgnet.TLRPC;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Runtime hooks for PixelGram Ghost Mode, Anti-Delete badges, Revisions, and NoForwards bypass.
 */
public final class GhostHelper {

    private static final ConcurrentHashMap<String, Long> ALLOW_READ_UNTIL_MS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Boolean> KEEP_LOCALLY_ON_DELETE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, Long> READ_CONTENT_DIALOGS = new ConcurrentHashMap<>();
    private static volatile boolean sessionHideStoryRead = false;

    private GhostHelper() {
    }

    public static void setSessionHideStoryRead(boolean hide) {
        sessionHideStoryRead = hide;
    }

    public static boolean isSessionHideStoryRead() {
        return sessionHideStoryRead;
    }

    public static void recordReadContentDialog(int account, int msgId, long dialogId) {
        if (msgId == 0 || dialogId == 0) {
            return;
        }
        if (READ_CONTENT_DIALOGS.size() > 2048) {
            READ_CONTENT_DIALOGS.clear();
        }
        long key = (((long) account) << 32) | (msgId & 0xFFFFFFFFL);
        READ_CONTENT_DIALOGS.put(key, dialogId);
    }

    public static boolean shouldSendReadReceipts(long dialogId) {
        return shouldSendReadReceipts(org.telegram.messenger.UserConfig.selectedAccount, dialogId);
    }

    public static boolean shouldSendReadReceipts(int currentAccount, long dialogId) {
        if (!PixelGramConfig.dontReadMessages || PixelGramConfig.isGhostExcluded(dialogId)) {
            return true;
        }
        Long until = ALLOW_READ_UNTIL_MS.get(currentAccount + ":" + dialogId);
        if (until != null && System.currentTimeMillis() <= until) {
            return true;
        }
        return false;
    }

    public static boolean shouldSendStoryRead() {
        return !PixelGramConfig.dontReadStories && !sessionHideStoryRead;
    }

    public static boolean shouldPromptStoryGhost() {
        return !PixelGramConfig.dontReadStories && !sessionHideStoryRead && PixelGramConfig.askGhostOnStoryView;
    }

    public static boolean shouldSendOnline() {
        return !PixelGramConfig.dontSendOnline;
    }

    public static boolean shouldBlockNetworkRequest(int currentAccount, org.telegram.tgnet.TLObject object) {
        if (object == null) {
            return false;
        }
        try {
            if (object instanceof org.telegram.tlgen.TLMethod_account_updateStatus) {
                org.telegram.tlgen.TLMethod_account_updateStatus req = (org.telegram.tlgen.TLMethod_account_updateStatus) object;
                return !req.offline && PixelGramConfig.dontSendOnline;
            }
            if (object instanceof org.telegram.tlgen.TLMethod_stories_readStories
                    || object instanceof org.telegram.tlgen.TLMethod_stories_incrementStoryViews) {
                return !shouldSendStoryRead();
            }
            if (object instanceof org.telegram.tlgen.TLMethod_messages_readHistory) {
                long did = org.telegram.messenger.DialogObject.getPeerDialogId(((org.telegram.tlgen.TLMethod_messages_readHistory) object).peer);
                return !shouldSendReadReceipts(currentAccount, did);
            }
            if (object instanceof org.telegram.tlgen.TLMethod_channels_readHistory) {
                org.telegram.tlgen.TLGen_InputChannel ch = ((org.telegram.tlgen.TLMethod_channels_readHistory) object).channel;
                long did = ch != null ? -ch.channel_id : 0L;
                return !shouldSendReadReceipts(currentAccount, did);
            }
            if (object instanceof org.telegram.tlgen.TLMethod_messages_readMessageContents) {
                if (!PixelGramConfig.dontReadMessages) {
                    return false;
                }
                if (PixelGramConfig.ghostExcludedChats.isEmpty()) {
                    return PixelGramConfig.ghostListMode == 0;
                }
                java.util.ArrayList<Integer> ids = ((org.telegram.tlgen.TLMethod_messages_readMessageContents) object).id;
                if (ids != null && !ids.isEmpty()) {
                    boolean hasResolved = false;
                    boolean hasUnresolved = false;
                    for (Integer mid : ids) {
                        if (mid == null) continue;
                        long mapKey = (((long) currentAccount) << 32) | (mid & 0xFFFFFFFFL);
                        Long did = READ_CONTENT_DIALOGS.get(mapKey);
                        if (did != null && did != 0L) {
                            hasResolved = true;
                            if (!shouldSendReadReceipts(currentAccount, did)) {
                                return true;
                            }
                        } else {
                            hasUnresolved = true;
                        }
                    }
                    if (hasUnresolved) {
                        return true;
                    }
                    if (hasResolved) {
                        return false;
                    }
                }
                return true;
            }
            if (object instanceof org.telegram.tlgen.TLMethod_messages_readEncryptedHistory) {
                int chatId = ((org.telegram.tlgen.TLMethod_messages_readEncryptedHistory) object).peer != null
                        ? ((org.telegram.tlgen.TLMethod_messages_readEncryptedHistory) object).peer.chat_id : 0;
                long did = chatId != 0 ? org.telegram.messenger.DialogObject.makeEncryptedDialogId(chatId) : 0L;
                return !shouldSendReadReceipts(currentAccount, did);
            }
            if (object instanceof org.telegram.tlgen.TLMethod_messages_setEncryptedTyping) {
                int chatId = ((org.telegram.tlgen.TLMethod_messages_setEncryptedTyping) object).peer != null
                        ? ((org.telegram.tlgen.TLMethod_messages_setEncryptedTyping) object).peer.chat_id : 0;
                long did = chatId != 0 ? org.telegram.messenger.DialogObject.makeEncryptedDialogId(chatId) : 0L;
                return !shouldSendTyping(did);
            }
            if (object instanceof org.telegram.tlgen.TLMethod_messages_readDiscussion) {
                long did = org.telegram.messenger.DialogObject.getPeerDialogId(((org.telegram.tlgen.TLMethod_messages_readDiscussion) object).peer);
                return !shouldSendReadReceipts(currentAccount, did);
            }
            if (object instanceof org.telegram.tlgen.TLMethod_messages_readReactions) {
                long did = org.telegram.messenger.DialogObject.getPeerDialogId(((org.telegram.tlgen.TLMethod_messages_readReactions) object).peer);
                return !shouldSendReadReceipts(currentAccount, did);
            }
            if (object instanceof org.telegram.tlgen.TLMethod_messages_readSavedHistory) {
                long did = org.telegram.messenger.DialogObject.getPeerDialogId(((org.telegram.tlgen.TLMethod_messages_readSavedHistory) object).peer);
                return !shouldSendReadReceipts(currentAccount, did);
            }
            if (object instanceof org.telegram.tlgen.TLMethod_channels_readMessageContents) {
                org.telegram.tlgen.TLGen_InputChannel ch = ((org.telegram.tlgen.TLMethod_channels_readMessageContents) object).channel;
                long did = ch != null ? -ch.channel_id : 0L;
                return !shouldSendReadReceipts(currentAccount, did);
            }
            if (object instanceof org.telegram.tlgen.TLMethod_messages_readMentions) {
                long did = org.telegram.messenger.DialogObject.getPeerDialogId(((org.telegram.tlgen.TLMethod_messages_readMentions) object).peer);
                return !shouldSendReadReceipts(currentAccount, did);
            }
            if (object instanceof org.telegram.tlgen.TLMethod_messages_setTyping) {
                long did = org.telegram.messenger.DialogObject.getPeerDialogId(((org.telegram.tlgen.TLMethod_messages_setTyping) object).peer);
                return !shouldSendTyping(did);
            }
        } catch (Throwable ignored) {
            if (object instanceof org.telegram.tlgen.TLMethod_messages_readMessageContents
                    && PixelGramConfig.dontReadMessages
                    && (PixelGramConfig.ghostListMode == 0 || !PixelGramConfig.ghostExcludedChats.isEmpty())) {
                return true;
            }
        }
        return false;
    }

    public static boolean shouldSendTyping() {
        return !PixelGramConfig.dontSendTyping;
    }

    public static boolean shouldSendTyping(long dialogId) {
        return !PixelGramConfig.dontSendTyping || PixelGramConfig.isGhostExcluded(dialogId);
    }

    public static void onUserActionInDialog(int currentAccount, long dialogId) {
        if (PixelGramConfig.dontSendOnline) {
            enforceOfflineIfEnabled(currentAccount);
        }
        if (!PixelGramConfig.dontReadMessages || !PixelGramConfig.markReadAfterAction || dialogId == 0) {
            return;
        }
        ALLOW_READ_UNTIL_MS.put(currentAccount + ":" + dialogId, System.currentTimeMillis() + 5000L);
        MessagesController mc = MessagesController.getInstance(currentAccount);
        org.telegram.tlgen.TLGen_Dialog dialog = mc.dialogs_dict.get(dialogId);
        if (dialog != null && dialog.top_message > 0) {
            mc.markDialogAsRead(dialogId, dialog.top_message, dialog.top_message, dialog.last_message_date, false, 0, 0, true, 0);
        }
    }

    private static final Runnable[] PENDING_OFFLINE = new Runnable[org.telegram.messenger.UserConfig.MAX_ACCOUNT_COUNT];

    public static void enforceOfflineIfEnabled(int currentAccount) {
        if (!PixelGramConfig.dontSendOnline || currentAccount < 0 || currentAccount >= PENDING_OFFLINE.length) {
            return;
        }
        Runnable sendOffline = () -> {
            try {
                if (!PixelGramConfig.dontSendOnline) return;
                org.telegram.messenger.MessagesController mc = org.telegram.messenger.MessagesController.getInstance(currentAccount);
                long selfId = org.telegram.messenger.UserConfig.getInstance(currentAccount).getClientUserId();
                org.telegram.tlgen.TLGen_User selfUser = mc.getUser(selfId);
                if (selfUser != null && selfUser.status instanceof org.telegram.tlgen.TLGen_UserStatus_userStatusOnline) {
                    org.telegram.tlgen.TLGen_UserStatus_userStatusOffline off = new org.telegram.tlgen.TLGen_UserStatus_userStatusOffline();
                    off.expires = org.telegram.tgnet.ConnectionsManager.getInstance(currentAccount).getCurrentTime();
                    selfUser.status = off;
                    mc.onlinePrivacy.remove(selfId);
                    org.telegram.messenger.NotificationCenter.getInstance(currentAccount)
                            .postNotificationName(org.telegram.messenger.NotificationCenter.updateInterfaces,
                                    org.telegram.messenger.MessagesController.UPDATE_MASK_STATUS);
                }
                org.telegram.tlgen.TLMethod_account_updateStatus req = new org.telegram.tlgen.TLMethod_account_updateStatus();
                req.offline = true;
                org.telegram.tgnet.ConnectionsManager.getInstance(currentAccount).sendRequest(req, (r, e) -> {});
            } catch (Throwable ignored) {
            }
        };
        synchronized (PENDING_OFFLINE) {
            Runnable prev = PENDING_OFFLINE[currentAccount];
            if (prev != null) {
                org.telegram.messenger.AndroidUtilities.cancelRunOnUIThread(prev);
            }
            PENDING_OFFLINE[currentAccount] = sendOffline;
            org.telegram.messenger.AndroidUtilities.runOnUIThread(sendOffline, 350L);
        }
    }

    public static void restoreOnlineIfDisabled(int currentAccount) {
        if (PixelGramConfig.dontSendOnline) {
            return;
        }
        try {
            org.telegram.tlgen.TLMethod_account_updateStatus req = new org.telegram.tlgen.TLMethod_account_updateStatus();
            req.offline = false;
            org.telegram.tgnet.ConnectionsManager.getInstance(currentAccount).sendRequest(req, (r, e) -> {});
        } catch (Throwable ignored) {
        }
    }

    public static boolean isMessageSendRequest(org.telegram.tgnet.TLObject object) {
        return object instanceof TLRPC.TL_messages_sendMessage
                || object instanceof TLRPC.TL_messages_sendMedia
                || object instanceof org.telegram.tlgen.TLMethod_messages_sendMultiMedia
                || object instanceof org.telegram.tlgen.TLMethod_messages_forwardMessages
                || object instanceof org.telegram.tlgen.TLMethod_messages_sendReaction
                || object instanceof org.telegram.tlgen.TLMethod_messages_editMessage;
    }

    public static void enforceOfflineAfterSend(int currentAccount) {
        enforceOfflineIfEnabled(currentAccount);
    }

    public static void markKeepLocallyOnDelete(long dialogId, List<Integer> msgIds) {
        markKeepLocallyOnDelete(org.telegram.messenger.UserConfig.selectedAccount, dialogId, msgIds);
    }

    public static void markKeepLocallyOnDelete(int currentAccount, long dialogId, List<Integer> msgIds) {
        if (msgIds == null || msgIds.isEmpty()) return;
        for (Integer id : msgIds) {
            if (id != null) {
                KEEP_LOCALLY_ON_DELETE.put(currentAccount + ":" + dialogId + ":" + id, Boolean.TRUE);
            }
        }
    }

    public static boolean consumeKeepLocallyOnDelete(long dialogId, List<Integer> msgIds) {
        return consumeKeepLocallyOnDelete(org.telegram.messenger.UserConfig.selectedAccount, dialogId, msgIds);
    }

    public static boolean consumeKeepLocallyOnDelete(int currentAccount, long dialogId, List<Integer> msgIds) {
        if (msgIds == null || msgIds.isEmpty() || KEEP_LOCALLY_ON_DELETE.isEmpty()) {
            return false;
        }
        boolean matched = false;
        for (Integer id : msgIds) {
            if (id != null && KEEP_LOCALLY_ON_DELETE.remove(currentAccount + ":" + dialogId + ":" + id) != null) {
                matched = true;
            }
        }
        return matched;
    }

    public static boolean bypassNoForwards() {
        return PixelGramConfig.bypassForwardProtection;
    }

    public static boolean handleAntiDelete(int currentAccount, long key, List<Integer> msgIds) {
        if (!PixelGramConfig.antiDelete || msgIds == null || msgIds.isEmpty() || (key != 0 && PixelGramConfig.isSpyExcluded(key))) {
            return false;
        }
        MessagesController mc = MessagesController.getInstance(currentAccount);
        MessagesStorage storage = MessagesStorage.getInstance(currentAccount);
        java.util.ArrayList<Integer> missingIds = new java.util.ArrayList<>();
        boolean handledAny = false;
        for (Integer idObj : msgIds) {
            if (idObj == null) continue;
            int id = idObj;
            MessageObject obj = mc.dialogMessagesByIds.get(id);
            if (obj != null && obj.messageOwner != null && (key == 0 || obj.getDialogId() == key)) {
                long realDid = key != 0 ? key : obj.getDialogId();
                if (PixelGramConfig.isSpyExcluded(realDid)) continue;
                handledAny = true;
                GhostStore.markDeleted(currentAccount, realDid, java.util.Collections.singletonList(id));
                String text = GhostStore.extractMessagePreviewText(obj.messageOwner);
                long dt = obj.messageOwner.date > 0 ? obj.messageOwner.date : (System.currentTimeMillis() / 1000L);
                String sender = "";
                try {
                    long fromId = MessageObject.getFromChatId(obj.messageOwner);
                    if (fromId > 0) {
                        org.telegram.tlgen.TLGen_User u = mc.getUser(fromId);
                        if (u != null) sender = org.telegram.messenger.UserObject.getUserName(u);
                    } else if (fromId < 0) {
                        org.telegram.tlgen.TLGen_Chat ch = mc.getChat(-fromId);
                        if (ch != null && ch.title != null) sender = ch.title;
                    }
                } catch (Throwable ignored) {}
                GhostStore.saveDeletedSnapshotAsync(currentAccount, realDid, id, sender, dt, text, obj.isOutOwner());
            } else {
                missingIds.add(id);
                if (key != 0) {
                    handledAny = true;
                    GhostStore.markDeleted(currentAccount, key, java.util.Collections.singletonList(id));
                }
            }
        }
        if (!missingIds.isEmpty()) {
            storage.getStorageQueue().postRunnable(() -> {
                java.util.ArrayList<Integer> deleteNormally = new java.util.ArrayList<>();
                for (int id : missingIds) {
                    try {
                        TLRPC.Message msg = key != 0
                                ? storage.getMessageInternal(key, id)
                                : storage.findMessageByMidInternal(id);
                        if (msg != null) {
                            long realDid = key != 0 ? key : MessageObject.getDialogId(msg);
                            if (realDid != 0 && !PixelGramConfig.isSpyExcluded(realDid)) {
                                GhostStore.markDeleted(currentAccount, realDid, java.util.Collections.singletonList(id));
                                String text = GhostStore.extractMessagePreviewText(msg);
                                long dt = msg.date > 0 ? msg.date : (System.currentTimeMillis() / 1000L);
                                GhostStore.saveDeletedSnapshotAsync(currentAccount, realDid, id, "", dt, text, msg.out);
                            } else if (key == 0) {
                                deleteNormally.add(id);
                            }
                        } else if (key == 0) {
                            deleteNormally.add(id);
                        }
                    } catch (Throwable ignored) {
                    }
                }
                if (!deleteNormally.isEmpty() && key == 0) {
                    final java.util.ArrayList<Integer> toDel = deleteNormally;
                    try {
                        storage.markMessagesAsDeleted(0, toDel, false, true, 0, 0);
                        storage.updateDialogsWithDeletedMessages(0, 0, toDel, null);
                    } catch (Throwable ignored) {}
                    org.telegram.messenger.AndroidUtilities.runOnUIThread(() -> {
                        try {
                            for (int id : toDel) {
                                MessageObject obj = mc.dialogMessagesByIds.get(id);
                                if (obj != null) {
                                    obj.deleted = true;
                                }
                            }
                            org.telegram.messenger.NotificationCenter.getInstance(currentAccount)
                                    .postNotificationName(org.telegram.messenger.NotificationCenter.messagesDeleted, toDel, 0L, false);
                        } catch (Throwable ignored) {}
                    });
                }
            });
            if (key != 0) {
                handledAny = true;
            }
        }
        return handledAny || (key == 0 && !missingIds.isEmpty());
    }

    public static void captureEditBeforeStorageUpdate(int currentAccount, TLRPC.Message newMsg) {
        if (!PixelGramConfig.saveMessageRevisions || newMsg == null) {
            return;
        }
        long dialogId = newMsg.dialog_id != 0 ? newMsg.dialog_id : MessageObject.getDialogId(newMsg);
        if (PixelGramConfig.isSpyExcluded(dialogId)) {
            return;
        }
        int msgId = newMsg.id;
        // Query storage DB directly on storageQueue (never call blocking getMessage() inside storageQueue!)
        MessagesStorage storage = MessagesStorage.getInstance(currentAccount);
        storage.getStorageQueue().postRunnable(() -> {
            TLRPC.Message oldMsg = storage.getMessageInternal(dialogId, msgId);
            if (oldMsg != null) {
                GhostStore.capturePreviousRevision(currentAccount, oldMsg, newMsg);
            }
        });
    }

    public static String decorateTimeString(MessageObject current, String baseTime) {
        if (current == null || TextUtils.isEmpty(baseTime)) {
            return baseTime;
        }
        String prefix = "";
        if (PixelGramConfig.antiDelete && GhostStore.isMessageDeleted(current)) {
            boolean ru = isRu();
            switch (PixelGramConfig.antiDeleteMark) {
                case 0: // Text
                    prefix = org.pixelgram.ui.PixelGramI18n.tr("удалено  ", "deleted  ");
                    break;
                case 1: // Emoji
                    prefix = "🗑 ";
                    break;
                case 2: // Hidden
                    prefix = "";
                    break;
                case 3: // Custom text or emoji
                default:
                    String custom = PixelGramConfig.antiDeleteCustomMark;
                    prefix = TextUtils.isEmpty(custom) ? "🗑 " : (custom.trim() + " ");
                    break;
            }
        }
        if (PixelGramConfig.saveMessageRevisions && GhostStore.getRevisionCount(current) > 0) {
            int count = GhostStore.getRevisionCount(current);
            prefix += "[" + count + "] ";
        }
        return prefix.isEmpty() ? baseTime : prefix + baseTime;
    }

    public static CharSequence applyMarkColor(MessageObject current, CharSequence timeCs) {
        if (current == null || timeCs == null || PixelGramConfig.antiDeleteMarkColor == 0) {
            return timeCs;
        }
        if (!PixelGramConfig.antiDelete || PixelGramConfig.antiDeleteMark == 2 || !GhostStore.isMessageDeleted(current)) {
            return timeCs;
        }
        String mark;
        boolean ru = isRu();
        switch (PixelGramConfig.antiDeleteMark) {
            case 0:
                mark = org.pixelgram.ui.PixelGramI18n.tr("удалено", "deleted");
                break;
            case 1:
                mark = "🗑";
                break;
            case 3:
                mark = TextUtils.isEmpty(PixelGramConfig.antiDeleteCustomMark) ? "🗑" : PixelGramConfig.antiDeleteCustomMark.trim();
                break;
            default:
                return timeCs;
        }
        return tintMarkInText(timeCs, mark, PixelGramConfig.antiDeleteMarkColor);
    }

    public static CharSequence tintMarkInText(CharSequence text, String mark, int color) {
        if (text == null || TextUtils.isEmpty(mark) || color == 0) {
            return text;
        }
        String s = text.toString();
        int idx = s.indexOf(mark);
        if (idx < 0) return text;
        android.text.SpannableStringBuilder ssb = new android.text.SpannableStringBuilder(text);
        if (containsEmojiOrPictograph(mark)) {
            android.graphics.drawable.Drawable tinted = buildTintedMarkDrawable(mark, color);
            if (tinted != null) {
                int sz = org.telegram.messenger.AndroidUtilities.dp(12.5f);
                tinted.setBounds(0, 0, sz, sz);
                ssb.setSpan(new CenteredImageSpan(tinted), idx, idx + mark.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                return ssb;
            }
        }
        ssb.setSpan(new android.text.style.ForegroundColorSpan(color),
                idx, idx + mark.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return ssb;
    }

    private static boolean containsEmojiOrPictograph(String s) {
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            if (cp >= 0x2600 && cp <= 0x27BF) return true;
            if (cp >= 0x1F000 && cp <= 0x1FAFF) return true;
            if (cp == 0xFE0F || cp == 0x200D) return true;
            i += Character.charCount(cp);
        }
        return false;
    }

    private static android.graphics.drawable.Drawable buildTintedMarkDrawable(String mark, int color) {
        android.content.Context ctx = org.telegram.messenger.ApplicationLoader.applicationContext;
        if (ctx == null) return null;
        try {
            int sizePx = org.telegram.messenger.AndroidUtilities.dp(13f);
            if ("🗑".equals(mark) || "🗑️".equals(mark)) {
                android.graphics.drawable.Drawable d = androidx.core.content.ContextCompat.getDrawable(ctx, org.telegram.messenger.R.drawable.msg_delete);
                if (d != null) {
                    d = d.mutate();
                    d.setColorFilter(new android.graphics.PorterDuffColorFilter(color, android.graphics.PorterDuff.Mode.SRC_IN));
                    return d;
                }
            }
            // Render custom emoji/sticker glyph to a small bitmap and tint its alpha mask solidly
            int bmpSize = Math.max(24, sizePx * 2);
            android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(bmpSize, bmpSize, android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas c = new android.graphics.Canvas(bmp);
            android.text.TextPaint tp = new android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            tp.setTextAlign(android.graphics.Paint.Align.CENTER);
            tp.setTextSize(bmpSize * 0.78f);
            tp.setColor(0xFFFFFFFF);
            android.graphics.Paint.FontMetrics fm = tp.getFontMetrics();
            float baseline = (bmpSize - (fm.bottom - fm.top)) / 2f - fm.top;
            c.drawText(mark, bmpSize / 2f, baseline, tp);
            android.graphics.drawable.BitmapDrawable bd = new android.graphics.drawable.BitmapDrawable(ctx.getResources(), bmp);
            bd.setColorFilter(new android.graphics.PorterDuffColorFilter(color, android.graphics.PorterDuff.Mode.SRC_IN));
            return bd;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static final class CenteredImageSpan extends android.text.style.ImageSpan {
        CenteredImageSpan(android.graphics.drawable.Drawable d) {
            super(d, ALIGN_BOTTOM);
        }

        @Override
        public void draw(android.graphics.Canvas canvas, CharSequence text, int start, int end,
                         float x, int top, int y, int bottom, android.graphics.Paint paint) {
            android.graphics.drawable.Drawable b = getDrawable();
            canvas.save();
            android.graphics.Paint.FontMetricsInt fm = paint.getFontMetricsInt();
            int centerY = y + (fm.descent + fm.ascent) / 2;
            int transY = centerY - b.getBounds().height() / 2;
            canvas.translate(x, transY);
            b.draw(canvas);
            canvas.restore();
        }
    }

    private static boolean isRu() {
        try {
            return "ru".equalsIgnoreCase(LocaleController.getInstance().getCurrentLocale().getLanguage());
        } catch (Throwable e) {
            return "ru".equalsIgnoreCase(Locale.getDefault().getLanguage());
        }
    }
}
