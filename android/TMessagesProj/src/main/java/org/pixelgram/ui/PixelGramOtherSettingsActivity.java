package org.pixelgram.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.pixelgram.PixelGramConfig;
import org.pixelgram.pixel.PixelHaptics;
import org.pixelgram.pixel.PixelMotion;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Cells.HeaderCell;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.LaunchActivity;

/**
 * PixelGram Other Settings: UI tweaks, tabs, drawer, maps, downloads, network boost, and Camera.
 */
public class PixelGramOtherSettingsActivity extends BaseFragment {

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_CHECK = 1;
    private static final int TYPE_SETTINGS = 2;
    private static final int TYPE_SPACER = 3;

    private RecyclerListView listView;
    private ListAdapter listAdapter;

    private int rowCount;

    private int chatsHeaderRow;
    private int doubleTapInRow;
    private int doubleTapOutRow;
    private int selBarLeftRow;
    private int selBarRightRow;
    private int ctxReplyRow;
    private int ctxForwardRow;
    private int alwaysHdRow;
    private int autoRevealSpoilersRow;
    private int unlimitedPinsRow;
    private int dmStreaksRow;
    private int disableAdsRow;
    private int localPremiumRow;
    private int chatsSpacerRow;

    private int homeHeaderRow;
    private int archivePullRow;
    private int homeSpacerRow;

    private int camHeaderRow;
    private int camStockRoundRow;
    private int camAdvancedRow;
    private int camSeamlessRow;
    private int camFpsRow;
    private int camStabRow;
    private int camRoundDefaultRow;
    private int camAttachRow;
    private int camRememberRow;
    private int camKeepZoomRow;
    private int camSpacerRow;

    private int sysHeaderRow;
    private int downloadPathRow;
    private int mapProviderRow;
    private int confirmCallsRow;
    private int boostSpeedRow;
    private int endSpacerRow;

    @Override
    public boolean onFragmentCreate() {
        super.onFragmentCreate();
        updateRows();
        return true;
    }

    private void updateRows() {
        rowCount = 0;
        chatsHeaderRow = rowCount++;
        doubleTapInRow = rowCount++;
        doubleTapOutRow = rowCount++;
        selBarLeftRow = rowCount++;
        selBarRightRow = rowCount++;
        ctxReplyRow = rowCount++;
        ctxForwardRow = rowCount++;
        alwaysHdRow = rowCount++;
        autoRevealSpoilersRow = rowCount++;
        unlimitedPinsRow = rowCount++;
        dmStreaksRow = rowCount++;
        disableAdsRow = rowCount++;
        localPremiumRow = rowCount++;
        chatsSpacerRow = rowCount++;

        homeHeaderRow = rowCount++;
        archivePullRow = rowCount++;
        homeSpacerRow = rowCount++;

        camHeaderRow = rowCount++;
        camStockRoundRow = rowCount++;
        camAdvancedRow = rowCount++;
        if (PixelGramConfig.cameraAdvanced) {
            camSeamlessRow = rowCount++;
            camFpsRow = rowCount++;
            camStabRow = rowCount++;
        } else {
            camSeamlessRow = -1;
            camFpsRow = -1;
            camStabRow = -1;
        }
        camRoundDefaultRow = rowCount++;
        camAttachRow = rowCount++;
        camRememberRow = rowCount++;
        camKeepZoomRow = rowCount++;
        camSpacerRow = rowCount++;

        sysHeaderRow = rowCount++;
        downloadPathRow = rowCount++;
        mapProviderRow = rowCount++;
        confirmCallsRow = rowCount++;
        boostSpeedRow = rowCount++;
        endSpacerRow = rowCount++;
    }

    @Override
    public View createView(Context context) {
        boolean ru = PixelGramUiHelper.isRu();
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(org.pixelgram.ui.PixelGramI18n.tr("Прочие настройки", "Other Settings"));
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

        listView.setOnItemClickListener(this::onRowClick);
        listView.setOnItemLongClickListener((v, pos) -> {
            showSettingPreviewDialog(pos);
            return true;
        });
        return fragmentView;
    }

    private void showSettingPreviewDialog(int position) {
        if (position < 0) return;
        Activity act = getParentActivity();
        if (act == null || act.isFinishing()) return;
        boolean ru = PixelGramUiHelper.isRu();
        String title = "";
        String desc = "";

        if (position == doubleTapInRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Двойное нажатие на входящие", "Double tap on incoming");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Выбирает действие (реакция, ответ, копирование, пересылка), которое сработает при двойном нажатии на чужое сообщение.", "Sets action on double tap for incoming messages.");
        } else if (position == doubleTapOutRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Двойное нажатие на исходящие", "Double tap on outgoing");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Выбирает действие (реакция, ответ, копирование, пересылка, редактирование, удаление) при двойном нажатии на своё сообщение.", "Sets action on double tap for outgoing messages.");
        } else if (position == selBarLeftRow || position == selBarRightRow) {
            title = position == selBarLeftRow
                    ? (org.pixelgram.ui.PixelGramI18n.tr("Нижняя кнопка выделения (слева)", "Selection bar button (left)"))
                    : (org.pixelgram.ui.PixelGramI18n.tr("Нижняя кнопка выделения (справа)", "Selection bar button (right)"));
            desc = org.pixelgram.ui.PixelGramI18n.tr("Заменяет стандартные кнопки «Ответить» / «Переслать» на нижней панели при выделении сообщений — например, на «Переслать без автора», «Копировать», «Удалить», «Закрепить» или скрывает кнопку.", "Replaces the bottom selection bar Reply / Forward buttons with Forward without author, Copy, Delete, Pin, or hides them.");
        } else if (position == ctxReplyRow || position == ctxForwardRow) {
            title = position == ctxReplyRow
                    ? (org.pixelgram.ui.PixelGramI18n.tr("Меню сообщения: «Ответить»", "Context menu: Reply"))
                    : (org.pixelgram.ui.PixelGramI18n.tr("Меню сообщения: «Переслать»", "Context menu: Forward"));
            desc = org.pixelgram.ui.PixelGramI18n.tr("Позволяет заменить или скрыть пункт «Ответить» / «Переслать» в контекстном меню сообщения, например на «Переслать без автора».", "Replaces or hides the Reply / Forward entry in the message context menu (e.g. with Forward without author).");
        } else if (position == alwaysHdRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Отправлять фото всегда в HD", "Always send photos in HD");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Автоматически включает высокое разрешение (HD) при отправке фотографий.", "Automatically enables HD quality for outgoing photos.");
        } else if (position == autoRevealSpoilersRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Автораскрытие скрытых сообщений", "Auto-reveal hidden messages");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Автоматически раскрывает скрытый текст (спойлеры) и скрытые фото/видео в чатах без нажатия.", "Automatically reveals spoiler text and hidden media in chats without tapping.");
        } else if (position == unlimitedPinsRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Бесконечные закрепы", "Unlimited pinned chats");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Снимает лимит Telegram на количество закреплённых чатов. Закрепы сверх лимита сохраняются локально на устройстве.", "Removes Telegram's pinned chat limit. Pins beyond the server limit are stored locally on device.");
        } else if (position == dmStreaksRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Огоньки в ЛС (стрики)", "DM Chat Streaks");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Как в TikTok: считает дни переписки подряд в личных чатах и показывает 🔥 рядом с временем (или ⏳, если сегодня ещё не писали). Работает полностью локально.", "Counts consecutive active days in DMs and displays 🔥 next to timestamps (or ⏳ if today has no message yet). 100% local.");
        } else if (position == disableAdsRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Отключить рекламу", "Disable ads");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Скрывает рекламные сообщения Telegram в каналах, поиске и каналы «Спонсор прокси».", "Hides sponsored ads in channels, search, and Proxy Sponsor channels.");
        } else if (position == localPremiumRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Локальный Premium", "Local Premium");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Локально разблокирует клиентские функции интерфейса Telegram Premium (без серверной подписки).", "Unlocks client-side Premium UI features locally.");
        } else if (position == archivePullRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Открывать архив свайпом вниз", "Open archive on pull down");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Отпустите список после появления скрытого архива, чтобы сразу открыть его.", "Pull down until the hidden archive appears and release to open it.");
        } else if (position == camStockRoundRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Стоковая камера в кружках", "Stock video circle camera");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Возвращает стандартную камеру Telegram при записи кружков вместо интерфейса GCam от PixelGram. По умолчанию выключено (активен GCam).", "Uses Telegram's stock round-video UI instead of PixelGram's GCam deck. Off by default (GCam enabled).");
        } else if (position == camAdvancedRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Расширенные настройки камеры", "Advanced camera");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Настройки камеры для видеосообщений. Доступные режимы зависят от устройства.", "Video message camera controls depend on device support.");
        } else if (position == camSeamlessRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Бесшовное переключение объективов", "Seamless lens switching");
            desc = org.pixelgram.ui.PixelGramI18n.tr("При записи кружков на Android 11 и новее разрешает системе выбирать объектив при зуме. При выключении используется цифровой зум от 1×.", "Allow Android 11+ to switch lenses while zooming in video messages. Turn off for digital zoom from 1×.");
        } else if (position == camFpsRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Расширенный диапазон FPS", "Extended FPS range");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Запрашивает до 60 кадров/с для кружков. Если камера не поддерживает режим, используется 30 кадров/с.", "Requests up to 60 fps for video messages, with a 30 fps fallback.");
        } else if (position == camStabRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Стабилизация камеры", "Camera stabilization");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Запрашивает стабилизацию видео при записи кружков, если камера поддерживает её.", "Requests stabilization for video messages when supported.");
        } else if (position == camRoundDefaultRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Камера в видеосообщениях", "Video message camera");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Выбирает, какая камера открывается по умолчанию при записи кружка: фронтальная, задняя, последняя использованная или спрашивать при каждой записи.", "Selects which camera opens for video circles: front, rear, last used, or ask on record.");
        } else if (position == camAttachRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Камера в нижней панели", "Camera in attach bar");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Показывает живую кнопку камеры прямо на нижней панели вложений вместо сетки галереи.", "Shows live camera tile in the attachment panel.");
        } else if (position == camRememberRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Запоминать последнюю камеру", "Remember last camera");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Автоматически открывает последний использованный модуль камеры (фронтальную/заднюю) при следующей записи.", "Remembers the last used camera for video messages.");
        } else if (position == camKeepZoomRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Фиксированный зум в кружках", "Keep zoom in video circles");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Сохраняет выбранный уровень приближения после того, как вы отпустите палец от экрана во время записи кружка.", "Keeps zoom level after releasing finger in video messages.");
        } else if (position == downloadPathRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Путь хранения загрузок", "Download path");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Выбор папки, куда сохраняются скачанные файлы и медиа.", "Choose where downloaded files are saved.");
        } else if (position == mapProviderRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Выбор карт", "Map provider");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Выбор приложения карт для открытия геолокаций: система, Google Maps, Яндекс Карты или 2ГИС.", "Select map app for opening locations.");
        } else if (position == confirmCallsRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Подтверждение перед звонком", "Confirm before call");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Перед исходящим звонком появится запрос. Отмена закроет его без вызова.", "Ask before placing a call. Cancel closes the prompt without calling.");
        } else if (position == boostSpeedRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Ускорение скачивания", "Boost downloads");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Изменяет число параллельных запросов при скачивании. Итоговая скорость зависит от сети и сервера.", "Adjusts parallel download requests. Actual speed depends on the network and server.");
        } else {
            return;
        }

        PixelHaptics.tick(listView);
        M3SchemeGenerator.Roles r = PixelGramUiHelper.getRoles();
        android.widget.LinearLayout box = new android.widget.LinearLayout(act);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = AndroidUtilities.dp(18);
        box.setPadding(pad, AndroidUtilities.dp(8), pad, AndroidUtilities.dp(8));

        android.widget.TextView descTv = new android.widget.TextView(act);
        descTv.setText(desc);
        descTv.setTextSize(14);
        descTv.setTextColor(r.onSurface);
        box.addView(descTv);

        if (position != confirmCallsRow) {
            SettingScreenshotPreviewView previewView = new SettingScreenshotPreviewView(act, position, r, ru);
            box.addView(previewView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 152, 0, 12, 0, 0));
        }

        new AlertDialog.Builder(act)
                .setTitle(title)
                .setView(box)
                .setPositiveButton("OK", null)
                .show();
    }

    private final class SettingScreenshotPreviewView extends View {
        private final int pos;
        private final M3SchemeGenerator.Roles roles;
        private final boolean ru;
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint textPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF rect = new android.graphics.RectF();

        SettingScreenshotPreviewView(Context context, int pos, M3SchemeGenerator.Roles roles, boolean ru) {
            super(context);
            this.pos = pos;
            this.roles = roles;
            this.ru = ru;
        }

        @Override
        protected void onDraw(android.graphics.Canvas canvas) {
            super.onDraw(canvas);
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            float gap = AndroidUtilities.dp(10);
            float cardW = (w - gap) / 2f;
            float r = AndroidUtilities.dp(14);

            drawPhoneCard(canvas, 0, 0, cardW, h, r, false);
            drawPhoneCard(canvas, cardW + gap, 0, cardW * 2f + gap, h, r, true);
        }

        private void drawPhoneCard(android.graphics.Canvas canvas, float l, float t, float rgt, float btm, float rad, boolean after) {
            // Card background
            paint.setStyle(android.graphics.Paint.Style.FILL);
            paint.setColor(roles.surfaceContainerHigh);
            rect.set(l, t, rgt, btm);
            canvas.drawRoundRect(rect, rad, rad, paint);

            // Border
            paint.setStyle(android.graphics.Paint.Style.STROKE);
            paint.setStrokeWidth(AndroidUtilities.dp(after ? 1.5f : 1f));
            paint.setColor(after ? roles.primary : (roles.outlineVariant & 0x66FFFFFF));
            canvas.drawRoundRect(rect, rad, rad, paint);
            paint.setStyle(android.graphics.Paint.Style.FILL);

            float cw = rgt - l;
            float ch = btm - t;

            // Header strip inside mini screenshot
            paint.setColor(roles.surfaceContainer);
            rect.set(l + AndroidUtilities.dp(6), t + AndroidUtilities.dp(6), rgt - AndroidUtilities.dp(6), t + AndroidUtilities.dp(28));
            canvas.drawRoundRect(rect, AndroidUtilities.dp(8), AndroidUtilities.dp(8), paint);

            textPaint.setTypeface(AndroidUtilities.bold());
            textPaint.setTextSize(AndroidUtilities.dp(10));
            textPaint.setTextAlign(android.graphics.Paint.Align.LEFT);
            textPaint.setColor(after ? roles.primary : roles.onSurfaceVariant);
            canvas.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("ПОСЛЕ", "AFTER")) : (org.pixelgram.ui.PixelGramI18n.tr("ДО", "BEFORE")), l + AndroidUtilities.dp(12), t + AndroidUtilities.dp(20), textPaint);

            float bodyTop = t + AndroidUtilities.dp(34);
            float bodyBtm = btm - AndroidUtilities.dp(8);
            float bodyL = l + AndroidUtilities.dp(8);
            float bodyR = rgt - AndroidUtilities.dp(8);
            float bodyW = bodyR - bodyL;
            float midX = (bodyL + bodyR) / 2f;
            float midY = (bodyTop + bodyBtm) / 2f;

            if (pos == doubleTapInRow || pos == doubleTapOutRow) {
                paint.setColor(pos == doubleTapOutRow ? roles.primary : roles.surfaceContainerLowest);
                rect.set(bodyL + AndroidUtilities.dp(4), midY - AndroidUtilities.dp(22), bodyR - AndroidUtilities.dp(4), midY + AndroidUtilities.dp(14));
                canvas.drawRoundRect(rect, AndroidUtilities.dp(12), AndroidUtilities.dp(12), paint);
                textPaint.setColor(pos == doubleTapOutRow ? roles.onPrimary : roles.onSurface);
                textPaint.setTextSize(AndroidUtilities.dp(10));
                canvas.drawText(org.pixelgram.ui.PixelGramI18n.tr("2× тап", "2× tap"), rect.left + AndroidUtilities.dp(10), midY - AndroidUtilities.dp(1), textPaint);
                paint.setColor(roles.secondaryContainer);
                rect.set(midX - AndroidUtilities.dp(26), midY + AndroidUtilities.dp(6), midX + AndroidUtilities.dp(26), midY + AndroidUtilities.dp(26));
                canvas.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                textPaint.setColor(roles.onSecondaryContainer);
                textPaint.setTextAlign(android.graphics.Paint.Align.CENTER);
                canvas.drawText(after ? "↩️ / 📋" : "❤️", midX, midY + AndroidUtilities.dp(20), textPaint);
                textPaint.setTextAlign(android.graphics.Paint.Align.LEFT);
            } else if (pos == alwaysHdRow) {
                paint.setColor(roles.secondaryContainer);
                rect.set(bodyL + bodyW * 0.14f, bodyTop + AndroidUtilities.dp(4), bodyR - bodyW * 0.14f, bodyBtm - AndroidUtilities.dp(4));
                canvas.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                paint.setColor(after ? roles.primary : roles.onSurfaceVariant);
                android.graphics.RectF badge = new android.graphics.RectF(rect.right - AndroidUtilities.dp(34), rect.top + AndroidUtilities.dp(6), rect.right - AndroidUtilities.dp(6), rect.top + AndroidUtilities.dp(22));
                canvas.drawRoundRect(badge, AndroidUtilities.dp(6), AndroidUtilities.dp(6), paint);
                textPaint.setColor(roles.onPrimary);
                textPaint.setTextSize(AndroidUtilities.dp(9));
                textPaint.setTextAlign(android.graphics.Paint.Align.CENTER);
                canvas.drawText(after ? "HD" : "SD", badge.centerX(), badge.centerY() + AndroidUtilities.dp(3), textPaint);
                textPaint.setTextAlign(android.graphics.Paint.Align.LEFT);
            } else if (pos == disableAdsRow) {
                paint.setColor(roles.surfaceContainerLowest);
                rect.set(bodyL, bodyTop + AndroidUtilities.dp(6), bodyR, bodyTop + AndroidUtilities.dp(40));
                canvas.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                textPaint.setColor(roles.onSurface);
                textPaint.setTextSize(AndroidUtilities.dp(10));
                canvas.drawText(org.pixelgram.ui.PixelGramI18n.tr("Пост канала", "Channel post"), rect.left + AndroidUtilities.dp(8), rect.top + AndroidUtilities.dp(21), textPaint);
                if (!after) {
                    paint.setColor(0x33FF5252);
                    rect.set(bodyL, bodyTop + AndroidUtilities.dp(46), bodyR, bodyBtm - AndroidUtilities.dp(4));
                    canvas.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                    textPaint.setColor(0xFFFF6B6B);
                    canvas.drawText(org.pixelgram.ui.PixelGramI18n.tr("Реклама", "Sponsored"), rect.left + AndroidUtilities.dp(8), rect.top + AndroidUtilities.dp(22), textPaint);
                } else {
                    textPaint.setColor(roles.primary);
                    canvas.drawText(org.pixelgram.ui.PixelGramI18n.tr("✓ Без рекламы", "✓ Ad-free"), bodyL + AndroidUtilities.dp(8), bodyTop + AndroidUtilities.dp(66), textPaint);
                }
            } else if (pos == localPremiumRow) {
                paint.setColor(roles.surfaceContainerLowest);
                rect.set(bodyL, midY - AndroidUtilities.dp(22), bodyR, midY + AndroidUtilities.dp(22));
                canvas.drawRoundRect(rect, AndroidUtilities.dp(12), AndroidUtilities.dp(12), paint);
                paint.setColor(after ? roles.primary : roles.outlineVariant);
                canvas.drawCircle(bodyL + AndroidUtilities.dp(20), midY, AndroidUtilities.dp(12), paint);
                textPaint.setColor(roles.onSurface);
                textPaint.setTextSize(AndroidUtilities.dp(11));
                canvas.drawText(after ? "User ★" : "User", bodyL + AndroidUtilities.dp(38), midY + AndroidUtilities.dp(4), textPaint);
            } else if (pos == archivePullRow) {
                paint.setColor(roles.primaryContainer);
                rect.set(bodyL, bodyTop + AndroidUtilities.dp(6), bodyR, bodyTop + AndroidUtilities.dp(36));
                canvas.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                textPaint.setColor(roles.onPrimaryContainer);
                textPaint.setTextSize(AndroidUtilities.dp(9.5f));
                textPaint.setTextAlign(android.graphics.Paint.Align.CENTER);
                canvas.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("↓ Сразу Архив", "↓ Open Archive")) : (org.pixelgram.ui.PixelGramI18n.tr("↓ Показать Архив", "↓ Reveal Archive")), midX, rect.centerY() + AndroidUtilities.dp(3), textPaint);
                textPaint.setTextAlign(android.graphics.Paint.Align.LEFT);
            } else if (pos == camStockRoundRow) {
                paint.setColor(0xFF1A1C22);
                rect.set(bodyL + AndroidUtilities.dp(4), bodyTop + AndroidUtilities.dp(2), bodyR - AndroidUtilities.dp(4), bodyBtm - AndroidUtilities.dp(4));
                canvas.drawRoundRect(rect, AndroidUtilities.dp(12), AndroidUtilities.dp(12), paint);
                paint.setColor(after ? 0xFF3E424D : roles.primary);
                canvas.drawCircle(midX, midY - AndroidUtilities.dp(10), AndroidUtilities.dp(14), paint);
                textPaint.setColor(Color.WHITE);
                textPaint.setTextSize(AndroidUtilities.dp(9f));
                textPaint.setTextAlign(android.graphics.Paint.Align.CENTER);
                canvas.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("Сток TG", "Stock TG")) : "GCam PixelGram", midX, bodyBtm - AndroidUtilities.dp(11), textPaint);
                textPaint.setTextAlign(android.graphics.Paint.Align.LEFT);
            } else if (pos == camAdvancedRow) {
                paint.setColor(0xFF1A1C22);
                rect.set(bodyL + AndroidUtilities.dp(4), bodyTop + AndroidUtilities.dp(2), bodyR - AndroidUtilities.dp(4), bodyBtm - AndroidUtilities.dp(4));
                canvas.drawRoundRect(rect, AndroidUtilities.dp(12), AndroidUtilities.dp(12), paint);
                paint.setColor(after ? roles.primary : 0xFF3E424D);
                canvas.drawCircle(midX, midY - AndroidUtilities.dp(8), AndroidUtilities.dp(14), paint);
                textPaint.setColor(Color.WHITE);
                textPaint.setTextSize(AndroidUtilities.dp(8.5f));
                textPaint.setTextAlign(android.graphics.Paint.Align.CENTER);
                canvas.drawText(after ? "0.6x • 60fps • EIS" : (org.pixelgram.ui.PixelGramI18n.tr("Стандарт", "Basic")), midX, bodyBtm - AndroidUtilities.dp(11), textPaint);
                textPaint.setTextAlign(android.graphics.Paint.Align.LEFT);
            } else if (pos == camSeamlessRow) {
                paint.setColor(0xFF1A1C22);
                rect.set(bodyL + AndroidUtilities.dp(4), bodyTop + AndroidUtilities.dp(2), bodyR - AndroidUtilities.dp(4), bodyBtm - AndroidUtilities.dp(4));
                canvas.drawRoundRect(rect, AndroidUtilities.dp(12), AndroidUtilities.dp(12), paint);
                paint.setColor(after ? roles.primary : 0xFF4A4E5A);
                android.graphics.RectF bar = new android.graphics.RectF(bodyL + AndroidUtilities.dp(12), midY - AndroidUtilities.dp(11), bodyR - AndroidUtilities.dp(12), midY + AndroidUtilities.dp(11));
                canvas.drawRoundRect(bar, AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                textPaint.setColor(Color.WHITE);
                textPaint.setTextSize(AndroidUtilities.dp(9f));
                textPaint.setTextAlign(android.graphics.Paint.Align.CENTER);
                canvas.drawText(after ? "0.6x  1x  3x" : (org.pixelgram.ui.PixelGramI18n.tr("1x (сброс)", "1x (reset)")), midX, midY + AndroidUtilities.dp(3), textPaint);
                textPaint.setTextAlign(android.graphics.Paint.Align.LEFT);
            } else if (pos == camFpsRow) {
                paint.setColor(0xFF1A1C22);
                rect.set(bodyL + AndroidUtilities.dp(4), bodyTop + AndroidUtilities.dp(2), bodyR - AndroidUtilities.dp(4), bodyBtm - AndroidUtilities.dp(4));
                canvas.drawRoundRect(rect, AndroidUtilities.dp(12), AndroidUtilities.dp(12), paint);
                paint.setColor(after ? roles.primary : 0xFF3E424D);
                android.graphics.RectF pill = new android.graphics.RectF(midX - AndroidUtilities.dp(28), midY - AndroidUtilities.dp(13), midX + AndroidUtilities.dp(28), midY + AndroidUtilities.dp(13));
                canvas.drawRoundRect(pill, AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                textPaint.setColor(Color.WHITE);
                textPaint.setTextSize(AndroidUtilities.dp(11f));
                textPaint.setTextAlign(android.graphics.Paint.Align.CENTER);
                canvas.drawText(after ? "60 FPS" : "30 FPS", midX, midY + AndroidUtilities.dp(4), textPaint);
                textPaint.setTextAlign(android.graphics.Paint.Align.LEFT);
            } else if (pos == camStabRow) {
                paint.setColor(0xFF1A1C22);
                rect.set(bodyL + AndroidUtilities.dp(4), bodyTop + AndroidUtilities.dp(2), bodyR - AndroidUtilities.dp(4), bodyBtm - AndroidUtilities.dp(4));
                canvas.drawRoundRect(rect, AndroidUtilities.dp(12), AndroidUtilities.dp(12), paint);
                paint.setStyle(android.graphics.Paint.Style.STROKE);
                paint.setStrokeWidth(AndroidUtilities.dp(2f));
                paint.setColor(after ? roles.primary : 0xFFFF6B6B);
                float tilt = after ? 0f : AndroidUtilities.dp(4);
                android.graphics.RectF frame = new android.graphics.RectF(bodyL + AndroidUtilities.dp(14), bodyTop + AndroidUtilities.dp(10) + tilt, bodyR - AndroidUtilities.dp(14), bodyBtm - AndroidUtilities.dp(12) - tilt);
                canvas.drawRoundRect(frame, AndroidUtilities.dp(8), AndroidUtilities.dp(8), paint);
                paint.setStyle(android.graphics.Paint.Style.FILL);
                textPaint.setColor(Color.WHITE);
                textPaint.setTextSize(AndroidUtilities.dp(9.5f));
                textPaint.setTextAlign(android.graphics.Paint.Align.CENTER);
                canvas.drawText(after ? "OIS / EIS ✓" : (org.pixelgram.ui.PixelGramI18n.tr("Тряска 〰", "Shaky 〰")), midX, midY + AndroidUtilities.dp(3), textPaint);
                textPaint.setTextAlign(android.graphics.Paint.Align.LEFT);
            } else if (pos == camRoundDefaultRow) {
                paint.setColor(0xFF1A1C22);
                rect.set(bodyL + AndroidUtilities.dp(4), bodyTop + AndroidUtilities.dp(2), bodyR - AndroidUtilities.dp(4), bodyBtm - AndroidUtilities.dp(4));
                canvas.drawRoundRect(rect, AndroidUtilities.dp(12), AndroidUtilities.dp(12), paint);
                paint.setColor(after ? roles.primary : roles.secondaryContainer);
                canvas.drawCircle(midX, midY - AndroidUtilities.dp(6), AndroidUtilities.dp(20), paint);
                textPaint.setColor(after ? roles.onPrimary : roles.onSecondaryContainer);
                textPaint.setTextSize(AndroidUtilities.dp(11f));
                textPaint.setTextAlign(android.graphics.Paint.Align.CENTER);
                canvas.drawText(after
                        ? (PixelGramConfig.cameraRoundDefault == 3 ? "❓" : (PixelGramConfig.cameraRoundDefault == 2 ? "🔄" : "🏔"))
                        : "🤳", midX, midY - AndroidUtilities.dp(2), textPaint);
                textPaint.setColor(Color.WHITE);
                textPaint.setTextSize(AndroidUtilities.dp(8.5f));
                canvas.drawText(after
                        ? (PixelGramConfig.cameraRoundDefault == 3 ? (org.pixelgram.ui.PixelGramI18n.tr("Спрос.", "Ask"))
                        : (PixelGramConfig.cameraRoundDefault == 2 ? (org.pixelgram.ui.PixelGramI18n.tr("Посл.", "Last"))
                        : (org.pixelgram.ui.PixelGramI18n.tr("Задняя", "Rear"))))
                        : (org.pixelgram.ui.PixelGramI18n.tr("Фронт.", "Front")), midX, bodyBtm - AndroidUtilities.dp(9), textPaint);
                textPaint.setTextAlign(android.graphics.Paint.Align.LEFT);
            } else if (pos == camAttachRow) {
                if (!after) {
                    paint.setColor(roles.surfaceContainerLowest);
                    rect.set(bodyL, bodyTop + AndroidUtilities.dp(4), bodyR, bodyBtm - AndroidUtilities.dp(4));
                    canvas.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                    paint.setColor(0xFF2B2F3A);
                    android.graphics.RectF camTile = new android.graphics.RectF(bodyL + AndroidUtilities.dp(6), bodyTop + AndroidUtilities.dp(10), midX - AndroidUtilities.dp(2), bodyBtm - AndroidUtilities.dp(22));
                    canvas.drawRoundRect(camTile, AndroidUtilities.dp(6), AndroidUtilities.dp(6), paint);
                    textPaint.setColor(Color.WHITE);
                    textPaint.setTextSize(AndroidUtilities.dp(11f));
                    textPaint.setTextAlign(android.graphics.Paint.Align.CENTER);
                    canvas.drawText("📷", camTile.centerX(), camTile.centerY() + AndroidUtilities.dp(4), textPaint);
                    paint.setColor(roles.secondaryContainer);
                    android.graphics.RectF phTile = new android.graphics.RectF(midX + AndroidUtilities.dp(2), bodyTop + AndroidUtilities.dp(10), bodyR - AndroidUtilities.dp(6), bodyBtm - AndroidUtilities.dp(22));
                    canvas.drawRoundRect(phTile, AndroidUtilities.dp(6), AndroidUtilities.dp(6), paint);
                } else {
                    paint.setColor(roles.secondaryContainer);
                    rect.set(bodyL, bodyTop + AndroidUtilities.dp(4), bodyR, bodyBtm - AndroidUtilities.dp(34));
                    canvas.drawRoundRect(rect, AndroidUtilities.dp(8), AndroidUtilities.dp(8), paint);
                    paint.setColor(roles.surfaceContainerLowest);
                    rect.set(bodyL, bodyBtm - AndroidUtilities.dp(28), bodyR, bodyBtm - AndroidUtilities.dp(4));
                    canvas.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                    textPaint.setColor(roles.primary);
                    textPaint.setTextSize(AndroidUtilities.dp(8.5f));
                    textPaint.setTextAlign(android.graphics.Paint.Align.CENTER);
                    canvas.drawText(org.pixelgram.ui.PixelGramI18n.tr("📷  🖼  📄", "📷  🖼  📄"), midX, bodyBtm - AndroidUtilities.dp(13), textPaint);
                }
                textPaint.setTextAlign(android.graphics.Paint.Align.LEFT);
            } else if (pos == camRememberRow) {
                paint.setColor(0xFF1A1C22);
                rect.set(bodyL + AndroidUtilities.dp(4), bodyTop + AndroidUtilities.dp(2), bodyR - AndroidUtilities.dp(4), bodyBtm - AndroidUtilities.dp(4));
                canvas.drawRoundRect(rect, AndroidUtilities.dp(12), AndroidUtilities.dp(12), paint);
                paint.setColor(after ? roles.primary : 0xFF3E424D);
                canvas.drawCircle(midX, midY - AndroidUtilities.dp(6), AndroidUtilities.dp(16), paint);
                textPaint.setColor(Color.WHITE);
                textPaint.setTextSize(AndroidUtilities.dp(9f));
                textPaint.setTextAlign(android.graphics.Paint.Align.CENTER);
                canvas.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("Запомн. ✓", "Saved ✓")) : (org.pixelgram.ui.PixelGramI18n.tr("Всегда фронт.", "Always front")), midX, bodyBtm - AndroidUtilities.dp(10), textPaint);
                textPaint.setTextAlign(android.graphics.Paint.Align.LEFT);
            } else if (pos == camKeepZoomRow) {
                paint.setColor(0xFF1A1C22);
                rect.set(bodyL + AndroidUtilities.dp(4), bodyTop + AndroidUtilities.dp(2), bodyR - AndroidUtilities.dp(4), bodyBtm - AndroidUtilities.dp(4));
                canvas.drawRoundRect(rect, AndroidUtilities.dp(12), AndroidUtilities.dp(12), paint);
                paint.setColor(after ? roles.primary : 0xFF3E424D);
                canvas.drawCircle(midX, midY - AndroidUtilities.dp(6), AndroidUtilities.dp(17), paint);
                textPaint.setColor(Color.WHITE);
                textPaint.setTextSize(AndroidUtilities.dp(10f));
                textPaint.setTextAlign(android.graphics.Paint.Align.CENTER);
                canvas.drawText(after ? "2.5x 🔒" : "2.5x → 1x", midX, bodyBtm - AndroidUtilities.dp(10), textPaint);
                textPaint.setTextAlign(android.graphics.Paint.Align.LEFT);
            } else if (pos == selBarLeftRow || pos == selBarRightRow) {
                // Bottom selection action bar: Reply/Forward vs custom action (e.g. Forward without author)
                paint.setColor(roles.surfaceContainerLowest);
                rect.set(bodyL, bodyTop + AndroidUtilities.dp(4), bodyR, bodyBtm - AndroidUtilities.dp(34));
                canvas.drawRoundRect(rect, AndroidUtilities.dp(9), AndroidUtilities.dp(9), paint);
                paint.setColor(roles.primaryContainer);
                rect.set(bodyL + AndroidUtilities.dp(8), bodyTop + AndroidUtilities.dp(14), bodyR - AndroidUtilities.dp(18), bodyTop + AndroidUtilities.dp(40));
                canvas.drawRoundRect(rect, AndroidUtilities.dp(9), AndroidUtilities.dp(9), paint);
                textPaint.setColor(roles.onPrimaryContainer);
                textPaint.setTextSize(AndroidUtilities.dp(8.5f));
                textPaint.setTextAlign(android.graphics.Paint.Align.LEFT);
                canvas.drawText(org.pixelgram.ui.PixelGramI18n.tr("✓ Выбрано 1", "✓ Selected 1"), rect.left + AndroidUtilities.dp(8), rect.centerY() + AndroidUtilities.dp(3), textPaint);
                // Two bottom buttons
                float btnTop = bodyBtm - AndroidUtilities.dp(28);
                float btnBtm = bodyBtm - AndroidUtilities.dp(4);
                float midGap = AndroidUtilities.dp(4);
                paint.setColor((!after || pos == selBarRightRow) ? roles.surfaceContainerLowest : roles.primary);
                rect.set(bodyL, btnTop, midX - midGap / 2f, btnBtm);
                canvas.drawRoundRect(rect, AndroidUtilities.dp(12), AndroidUtilities.dp(12), paint);
                paint.setColor((!after || pos == selBarLeftRow) ? roles.surfaceContainerLowest : roles.primary);
                rect.set(midX + midGap / 2f, btnTop, bodyR, btnBtm);
                canvas.drawRoundRect(rect, AndroidUtilities.dp(12), AndroidUtilities.dp(12), paint);
                textPaint.setTextSize(AndroidUtilities.dp(7.8f));
                textPaint.setTextAlign(android.graphics.Paint.Align.CENTER);
                textPaint.setColor((after && pos == selBarLeftRow) ? roles.onPrimary : roles.onSurface);
                canvas.drawText(after && pos == selBarLeftRow ? (org.pixelgram.ui.PixelGramI18n.tr("Без авт.", "No auth.")) : (org.pixelgram.ui.PixelGramI18n.tr("Ответить", "Reply")), (bodyL + midX - midGap / 2f) / 2f, (btnTop + btnBtm) / 2f + AndroidUtilities.dp(2.8f), textPaint);
                textPaint.setColor((after && pos == selBarRightRow) ? roles.onPrimary : roles.onSurface);
                canvas.drawText(after && pos == selBarRightRow ? (org.pixelgram.ui.PixelGramI18n.tr("Без авт.", "No auth.")) : (org.pixelgram.ui.PixelGramI18n.tr("Пересл.", "Forward")), (midX + midGap / 2f + bodyR) / 2f, (btnTop + btnBtm) / 2f + AndroidUtilities.dp(2.8f), textPaint);
                textPaint.setTextAlign(android.graphics.Paint.Align.LEFT);
            } else if (pos == ctxReplyRow || pos == ctxForwardRow) {
                // Message context menu rows
                paint.setColor(roles.surfaceContainerLowest);
                rect.set(bodyL, bodyTop + AndroidUtilities.dp(4), bodyR, bodyBtm - AndroidUtilities.dp(4));
                canvas.drawRoundRect(rect, AndroidUtilities.dp(12), AndroidUtilities.dp(12), paint);
                String[] rows = after
                        ? (pos == ctxReplyRow
                        ? (ru ? new String[]{"Без автора", "Переслать", "Копировать"} : new String[]{"No author", "Forward", "Copy"})
                        : (ru ? new String[]{"Ответить", "Без автора", "Копировать"} : new String[]{"Reply", "No author", "Copy"}))
                        : (ru ? new String[]{"Ответить", "Переслать", "Копировать"} : new String[]{"Reply", "Forward", "Copy"});
                for (int i = 0; i < 3; i++) {
                    float ry = bodyTop + AndroidUtilities.dp(14 + i * 28);
                    boolean hl = after && ((pos == ctxReplyRow && i == 0) || (pos == ctxForwardRow && i == 1));
                    if (hl) {
                        paint.setColor(roles.primaryContainer);
                        rect.set(bodyL + AndroidUtilities.dp(6), ry - AndroidUtilities.dp(4), bodyR - AndroidUtilities.dp(6), ry + AndroidUtilities.dp(20));
                        canvas.drawRoundRect(rect, AndroidUtilities.dp(7), AndroidUtilities.dp(7), paint);
                    }
                    textPaint.setColor(hl ? roles.primary : roles.onSurface);
                    textPaint.setTextSize(AndroidUtilities.dp(9.5f));
                    canvas.drawText(rows[i], bodyL + AndroidUtilities.dp(14), ry + AndroidUtilities.dp(11), textPaint);
                }
            } else if (pos == autoRevealSpoilersRow) {
                // Hidden spoiler text & blurred photo vs auto-revealed
                paint.setColor(roles.surfaceContainerLowest);
                rect.set(bodyL, bodyTop + AndroidUtilities.dp(4), bodyR, bodyBtm - AndroidUtilities.dp(4));
                canvas.drawRoundRect(rect, AndroidUtilities.dp(12), AndroidUtilities.dp(12), paint);
                android.graphics.RectF media = new android.graphics.RectF(bodyL + AndroidUtilities.dp(10), bodyTop + AndroidUtilities.dp(12), bodyR - AndroidUtilities.dp(10), bodyTop + AndroidUtilities.dp(56));
                if (!after) {
                    paint.setColor(0xFF4F4B57);
                    canvas.drawRoundRect(media, AndroidUtilities.dp(9), AndroidUtilities.dp(9), paint);
                    paint.setColor(0x55FFFFFF);
                    for (int k = 0; k < 18; k++) {
                        float sx = media.left + AndroidUtilities.dp(8 + (k * 17) % 86);
                        float sy = media.top + AndroidUtilities.dp(8 + (k * 13) % 30);
                        canvas.drawCircle(sx, sy, AndroidUtilities.dp(1.4f), paint);
                    }
                    textPaint.setColor(Color.WHITE);
                    textPaint.setTextSize(AndroidUtilities.dp(8.5f));
                    textPaint.setTextAlign(android.graphics.Paint.Align.CENTER);
                    canvas.drawText(org.pixelgram.ui.PixelGramI18n.tr("Скрыто", "Spoiler"), media.centerX(), media.centerY() + AndroidUtilities.dp(3), textPaint);
                    paint.setColor(0xFF5A5663);
                    canvas.drawRoundRect(new android.graphics.RectF(bodyL + AndroidUtilities.dp(10), bodyTop + AndroidUtilities.dp(66), bodyR - AndroidUtilities.dp(18), bodyTop + AndroidUtilities.dp(84)), AndroidUtilities.dp(6), AndroidUtilities.dp(6), paint);
                } else {
                    paint.setColor(roles.primaryContainer);
                    canvas.drawRoundRect(media, AndroidUtilities.dp(9), AndroidUtilities.dp(9), paint);
                    textPaint.setColor(roles.primary);
                    textPaint.setTextSize(AndroidUtilities.dp(11));
                    textPaint.setTextAlign(android.graphics.Paint.Align.CENTER);
                    canvas.drawText("🖼", media.centerX(), media.centerY() + AndroidUtilities.dp(4), textPaint);
                    textPaint.setColor(roles.onSurface);
                    textPaint.setTextSize(AndroidUtilities.dp(9f));
                    canvas.drawText(org.pixelgram.ui.PixelGramI18n.tr("Секрет раскрыт ✓", "Spoiler shown ✓"), midX, bodyTop + AndroidUtilities.dp(79), textPaint);
                }
                textPaint.setTextAlign(android.graphics.Paint.Align.LEFT);
            } else if (pos == unlimitedPinsRow) {
                // Pinned chats limit (5/5) vs unlimited local pins (∞)
                paint.setColor(roles.surfaceContainerLowest);
                rect.set(bodyL, bodyTop + AndroidUtilities.dp(4), bodyR, bodyBtm - AndroidUtilities.dp(4));
                canvas.drawRoundRect(rect, AndroidUtilities.dp(12), AndroidUtilities.dp(12), paint);
                int cnt = after ? 4 : 3;
                for (int i = 0; i < cnt; i++) {
                    float ry = bodyTop + AndroidUtilities.dp(12 + i * 21);
                    paint.setColor(i == 3 ? roles.primaryContainer : roles.surfaceContainerHigh);
                    canvas.drawRoundRect(new android.graphics.RectF(bodyL + AndroidUtilities.dp(8), ry, bodyR - AndroidUtilities.dp(8), ry + AndroidUtilities.dp(16)), AndroidUtilities.dp(6), AndroidUtilities.dp(6), paint);
                    textPaint.setColor(i == 3 ? roles.primary : roles.onSurface);
                    textPaint.setTextSize(AndroidUtilities.dp(8f));
                    canvas.drawText(ru ? ("📌 Чат " + (i + 1)) : ("📌 Chat " + (i + 1)), bodyL + AndroidUtilities.dp(14), ry + AndroidUtilities.dp(11), textPaint);
                }
                textPaint.setTextAlign(android.graphics.Paint.Align.CENTER);
                textPaint.setTextSize(AndroidUtilities.dp(8.5f));
                textPaint.setColor(after ? roles.primary : 0xFFFF6B6B);
                canvas.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("∞ локально", "∞ local pins")) : (org.pixelgram.ui.PixelGramI18n.tr("Лимит 5/5", "Limit 5/5")), midX, bodyBtm - AndroidUtilities.dp(9), textPaint);
                textPaint.setTextAlign(android.graphics.Paint.Align.LEFT);
            } else if (pos == dmStreaksRow) {
                // DM chat list row: plain time vs 🔥 12 / ⏳ 12 streak badge
                paint.setColor(roles.surfaceContainerLowest);
                rect.set(bodyL, bodyTop + AndroidUtilities.dp(4), bodyR, bodyBtm - AndroidUtilities.dp(4));
                canvas.drawRoundRect(rect, AndroidUtilities.dp(12), AndroidUtilities.dp(12), paint);
                for (int i = 0; i < 2; i++) {
                    float ry = bodyTop + AndroidUtilities.dp(24 + i * 44);
                    paint.setColor(i == 0 ? roles.primaryContainer : roles.secondaryContainer);
                    canvas.drawCircle(bodyL + AndroidUtilities.dp(18), ry + AndroidUtilities.dp(4), AndroidUtilities.dp(11), paint);
                    textPaint.setColor(roles.onSurface);
                    textPaint.setTextSize(AndroidUtilities.dp(9.5f));
                    canvas.drawText(i == 0 ? (org.pixelgram.ui.PixelGramI18n.tr("Аня", "Anna")) : (org.pixelgram.ui.PixelGramI18n.tr("Макс", "Max")), bodyL + AndroidUtilities.dp(34), ry + AndroidUtilities.dp(2), textPaint);
                    textPaint.setTextAlign(android.graphics.Paint.Align.RIGHT);
                    textPaint.setTextSize(AndroidUtilities.dp(8.5f));
                    if (after) {
                        textPaint.setColor(i == 0 ? 0xFFFF7A18 : roles.onSurfaceVariant);
                        canvas.drawText(i == 0 ? "🔥12  14:25" : "⏳5  12:10", bodyR - AndroidUtilities.dp(8), ry + AndroidUtilities.dp(2), textPaint);
                    } else {
                        textPaint.setColor(roles.onSurfaceVariant);
                        canvas.drawText(i == 0 ? "14:25" : "12:10", bodyR - AndroidUtilities.dp(8), ry + AndroidUtilities.dp(2), textPaint);
                    }
                    textPaint.setTextAlign(android.graphics.Paint.Align.LEFT);
                    paint.setColor(roles.outlineVariant);
                    canvas.drawRoundRect(new android.graphics.RectF(bodyL + AndroidUtilities.dp(34), ry + AndroidUtilities.dp(8), bodyR - AndroidUtilities.dp(24), ry + AndroidUtilities.dp(12)), AndroidUtilities.dp(2), AndroidUtilities.dp(2), paint);
                }
            } else if (pos == downloadPathRow || pos == mapProviderRow || pos == boostSpeedRow) {
                paint.setColor(roles.surfaceContainerLowest);
                rect.set(bodyL, midY - AndroidUtilities.dp(18), bodyR, midY + AndroidUtilities.dp(18));
                canvas.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                textPaint.setColor(after ? roles.primary : roles.onSurface);
                textPaint.setTextSize(AndroidUtilities.dp(9.5f));
                textPaint.setTextAlign(android.graphics.Paint.Align.CENTER);
                String txt;
                if (pos == downloadPathRow) txt = after ? "Downloads/PixelGram" : "Android/data/...";
                else if (pos == mapProviderRow) txt = after ? "Яндекс / 2ГИС" : "Google Maps";
                else txt = after ? "12× 512 KB" : "4× 128 KB";
                canvas.drawText(txt, midX, midY + AndroidUtilities.dp(3), textPaint);
                textPaint.setTextAlign(android.graphics.Paint.Align.LEFT);
            }
        }
    }

    private void applyUiRefresh() {
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.mainUserInfoChanged);
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.dialogsNeedReload);
        AndroidUtilities.runOnUIThread(() -> {
            if (LaunchActivity.instance != null && !LaunchActivity.instance.isFinishing()) {
                LaunchActivity.instance.rebuildAllFragments(false);
            }
        }, 180L);
    }

    private void onRowClick(View view, int position) {
        if (position < 0) return;
        boolean ru = PixelGramUiHelper.isRu();
        if (position == doubleTapInRow) {
            String[] opts = ru
                    ? new String[]{"Реакция", "Ответить", "Копировать", "Переслать", "Перевести", "Ничего"}
                    : new String[]{"Reaction", "Reply", "Copy", "Forward", "Translate", "None"};
            PixelGramUiHelper.showChoiceDialog(getParentActivity(),
                    org.pixelgram.ui.PixelGramI18n.tr("Двойное нажатие (входящие)", "Double Tap (Incoming)"), opts, PixelGramConfig.doubleTapInAction, idx -> {
                        PixelGramConfig.doubleTapInAction = idx;
                        PixelGramConfig.save();
                        PixelGramUiHelper.updateSettingsValueAt(listView, doubleTapInRow,
                                org.pixelgram.ui.PixelGramI18n.tr("Двойное нажатие (входящие)", "Double tap (incoming)"), opts[idx], true);
                    });
        } else if (position == doubleTapOutRow) {
            String[] opts = ru
                    ? new String[]{"Реакция", "Ответить", "Копировать", "Переслать", "Изменить", "Удалить", "Ничего"}
                    : new String[]{"Reaction", "Reply", "Copy", "Forward", "Edit", "Delete", "None"};
            PixelGramUiHelper.showChoiceDialog(getParentActivity(),
                    org.pixelgram.ui.PixelGramI18n.tr("Двойное нажатие (исходящие)", "Double Tap (Outgoing)"), opts, PixelGramConfig.doubleTapOutAction, idx -> {
                        PixelGramConfig.doubleTapOutAction = idx;
                        PixelGramConfig.save();
                        PixelGramUiHelper.updateSettingsValueAt(listView, doubleTapOutRow,
                                org.pixelgram.ui.PixelGramI18n.tr("Двойное нажатие (исходящие)", "Double tap (outgoing)"), opts[idx], true);
                    });
        } else if (position == selBarLeftRow || position == selBarRightRow) {
            boolean isLeft = position == selBarLeftRow;
            String[] opts = ru
                    ? new String[]{"Ответить", "Переслать", "Переслать без автора", "Копировать", "Удалить", "Закрепить", "Скрыть"}
                    : new String[]{"Reply", "Forward", "Forward without author", "Copy", "Delete", "Pin", "Hide"};
            String label = isLeft
                    ? (org.pixelgram.ui.PixelGramI18n.tr("Нижняя кнопка (слева)", "Selection bar (left)"))
                    : (org.pixelgram.ui.PixelGramI18n.tr("Нижняя кнопка (справа)", "Selection bar (right)"));
            int cur = isLeft ? PixelGramConfig.selBarLeftAction : PixelGramConfig.selBarRightAction;
            PixelGramUiHelper.showChoiceDialog(getParentActivity(), label, opts, cur, idx -> {
                if (isLeft) PixelGramConfig.selBarLeftAction = idx;
                else PixelGramConfig.selBarRightAction = idx;
                PixelGramConfig.save();
                PixelGramUiHelper.updateSettingsValueAt(listView, position, label, opts[idx], true);
            });
        } else if (position == ctxReplyRow || position == ctxForwardRow) {
            boolean isReply = position == ctxReplyRow;
            String[] opts = ru
                    ? new String[]{"Ответить", "Переслать", "Переслать без автора", "Скрыть"}
                    : new String[]{"Reply", "Forward", "Forward without author", "Hide"};
            String label = isReply
                    ? (org.pixelgram.ui.PixelGramI18n.tr("Меню: «Ответить»", "Context menu: Reply"))
                    : (org.pixelgram.ui.PixelGramI18n.tr("Меню: «Переслать»", "Context menu: Forward"));
            int cur = isReply ? PixelGramConfig.ctxReplyAction : PixelGramConfig.ctxForwardAction;
            PixelGramUiHelper.showChoiceDialog(getParentActivity(), label, opts, cur, idx -> {
                if (isReply) PixelGramConfig.ctxReplyAction = idx;
                else PixelGramConfig.ctxForwardAction = idx;
                PixelGramConfig.save();
                PixelGramUiHelper.updateSettingsValueAt(listView, position, label, opts[idx], true);
            });
        } else if (position == alwaysHdRow) {
            PixelGramConfig.alwaysSendHdPhotos = !PixelGramConfig.alwaysSendHdPhotos;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.alwaysSendHdPhotos);
        } else if (position == autoRevealSpoilersRow) {
            PixelGramConfig.autoRevealSpoilers = !PixelGramConfig.autoRevealSpoilers;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.autoRevealSpoilers);
        } else if (position == unlimitedPinsRow) {
            PixelGramConfig.unlimitedPinnedChats = !PixelGramConfig.unlimitedPinnedChats;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.unlimitedPinnedChats);
        } else if (position == dmStreaksRow) {
            PixelGramConfig.dmStreaksEnabled = !PixelGramConfig.dmStreaksEnabled;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.dmStreaksEnabled);
            applyUiRefresh();
        } else if (position == disableAdsRow) {
            PixelGramConfig.disableAds = !PixelGramConfig.disableAds;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.disableAds);
            org.telegram.messenger.MessagesController.getInstance(currentAccount).updateProxyPromoVisibility();
        } else if (position == localPremiumRow) {
            PixelGramConfig.localPremium = !PixelGramConfig.localPremium;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.localPremium);
            applyUiRefresh();
        } else if (position == archivePullRow) {
            PixelGramConfig.openArchiveOnPullDown = !PixelGramConfig.openArchiveOnPullDown;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.openArchiveOnPullDown);
        } else if (position == camStockRoundRow) {
            PixelGramConfig.customCameraEnabled = !PixelGramConfig.customCameraEnabled;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, !PixelGramConfig.customCameraEnabled);
        } else if (position == camAdvancedRow) {
            PixelGramConfig.cameraAdvanced = !PixelGramConfig.cameraAdvanced;
            PixelGramConfig.save();
            PixelHaptics.toggle(view, PixelGramConfig.cameraAdvanced);
            updateRows();
            if (listAdapter != null) listAdapter.notifyDataSetChanged();
        } else if (position == camSeamlessRow) {
            PixelGramConfig.cameraSeamlessSwitch = !PixelGramConfig.cameraSeamlessSwitch;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.cameraSeamlessSwitch);
            if (listAdapter != null) listAdapter.notifyItemChanged(camAdvancedRow);
        } else if (position == camFpsRow) {
            PixelGramConfig.cameraExtendedFps = !PixelGramConfig.cameraExtendedFps;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.cameraExtendedFps);
            if (listAdapter != null) listAdapter.notifyItemChanged(camAdvancedRow);
        } else if (position == camStabRow) {
            PixelGramConfig.cameraStabilization = !PixelGramConfig.cameraStabilization;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.cameraStabilization);
            if (listAdapter != null) listAdapter.notifyItemChanged(camAdvancedRow);
        } else if (position == camRoundDefaultRow) {
            String[] opts = ru
                    ? new String[]{"Фронтальная", "Основная", "Последняя", "Спрашивать при записи"}
                    : new String[]{"Front", "Back", "Last used", "Ask on record"};
            String[] shortOpts = ru
                    ? new String[]{"Фронтальная", "Основная", "Последняя", "Спрашивать"}
                    : new String[]{"Front", "Back", "Last", "Ask"};
            int curIdx = PixelGramConfig.cameraRememberLast ? 2 : Math.max(0, Math.min(opts.length - 1, PixelGramConfig.cameraRoundDefault));
            PixelGramUiHelper.showChoiceDialog(getParentActivity(),
                    org.pixelgram.ui.PixelGramI18n.tr("Камера в видеосообщениях", "Video Message Camera"), opts, curIdx, idx -> {
                        PixelGramConfig.cameraRoundDefault = idx;
                        PixelGramConfig.cameraRememberLast = idx == 2;
                        if (listAdapter != null) listAdapter.notifyItemChanged(camRememberRow);
                        PixelGramConfig.save();
                        PixelGramUiHelper.updateSettingsValueAt(listView, camRoundDefaultRow,
                                org.pixelgram.ui.PixelGramI18n.tr("Камера в видеосообщениях", "Video circle camera"), shortOpts[idx], true);
                    });
        } else if (position == camAttachRow) {
            PixelGramConfig.cameraInAttachBar = !PixelGramConfig.cameraInAttachBar;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.cameraInAttachBar);
        } else if (position == camRememberRow) {
            PixelGramConfig.cameraRememberLast = !(PixelGramConfig.cameraRememberLast || PixelGramConfig.cameraRoundDefault == 2);
            if (PixelGramConfig.cameraRememberLast) {
                PixelGramConfig.cameraRoundDefault = 2;
            } else if (PixelGramConfig.cameraRoundDefault == 2 || PixelGramConfig.cameraRoundDefault == 3) {
                PixelGramConfig.cameraRoundDefault = 0;
            }
            if (listAdapter != null) listAdapter.notifyItemChanged(camRoundDefaultRow);
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.cameraRememberLast);
        } else if (position == camKeepZoomRow) {
            PixelGramConfig.roundKeepZoom = !PixelGramConfig.roundKeepZoom;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.roundKeepZoom);
        } else if (position == downloadPathRow) {
            String[] opts = ru
                    ? new String[]{"Стандартный (Telegram)", "Загрузки (Downloads/PixelGram)", "Папка приложения"}
                    : new String[]{"Default (Telegram)", "Downloads/PixelGram", "App Internal"};
            PixelGramUiHelper.showChoiceDialog(getParentActivity(),
                    org.pixelgram.ui.PixelGramI18n.tr("Путь хранения загрузок", "Download Path"), opts, PixelGramConfig.downloadPathMode, idx -> {
                        PixelGramConfig.downloadPathMode = idx;
                        PixelGramConfig.save();
                        PixelGramUiHelper.updateSettingsValueAt(listView, downloadPathRow,
                                org.pixelgram.ui.PixelGramI18n.tr("Путь хранения загрузок", "Download path"), opts[idx], true);
                    });
        } else if (position == mapProviderRow) {
            String[] opts = ru
                    ? new String[]{"Спрашивать / Система", "Google Maps", "Яндекс Карты", "2ГИС"}
                    : new String[]{"Ask / System", "Google Maps", "Yandex Maps", "2GIS"};
            PixelGramUiHelper.showChoiceDialog(getParentActivity(),
                    org.pixelgram.ui.PixelGramI18n.tr("Выбор карт", "Map Provider"), opts, PixelGramConfig.mapProvider, idx -> {
                        PixelGramConfig.mapProvider = idx;
                        PixelGramConfig.save();
                        PixelGramUiHelper.updateSettingsValueAt(listView, mapProviderRow,
                                org.pixelgram.ui.PixelGramI18n.tr("Выбор карт", "Map provider"), opts[idx], true);
                    });
        } else if (position == confirmCallsRow) {
            PixelGramConfig.confirmCalls = !PixelGramConfig.confirmCalls;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.confirmCalls);
        } else if (position == boostSpeedRow) {
            PixelGramConfig.boostNetworkSpeed = !PixelGramConfig.boostNetworkSpeed;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.boostNetworkSpeed);
        }
    }

    private void showMultiCheckDialog(Activity act, String title, String[] labels, boolean[] checked, Runnable onSave) {
        boolean ru = PixelGramUiHelper.isRu();
        android.widget.LinearLayout box = new android.widget.LinearLayout(act);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextCheckCell cell = new TextCheckCell(act);
            cell.setTextAndCheck(labels[i], checked[i], i < labels.length - 1);
            cell.setOnClickListener(v -> {
                checked[idx] = !checked[idx];
                PixelGramUiHelper.animateSwitch(v, checked[idx]);
            });
            box.addView(cell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }
        new AlertDialog.Builder(act)
                .setTitle(title)
                .setView(box)
                .setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Сохранить", "Save"), (d, w) -> onSave.run())
                .setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Отмена", "Cancel"), null)
                .show();
    }

    private boolean isFirstInCard(int pos) {
        return pos == chatsHeaderRow || pos == homeHeaderRow || pos == camHeaderRow || pos == sysHeaderRow;
    }

    private boolean isLastInCard(int pos) {
        return pos == localPremiumRow || pos == archivePullRow || pos == camKeepZoomRow || pos == boostSpeedRow;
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
            if (position == chatsHeaderRow || position == homeHeaderRow || position == camHeaderRow || position == sysHeaderRow) {
                return TYPE_HEADER;
            }
            if (position == chatsSpacerRow || position == homeSpacerRow || position == camSpacerRow || position == endSpacerRow) {
                return TYPE_SPACER;
            }
            if (position == doubleTapInRow || position == doubleTapOutRow
                    || position == selBarLeftRow || position == selBarRightRow
                    || position == ctxReplyRow || position == ctxForwardRow
                    || position == camRoundDefaultRow || position == downloadPathRow || position == mapProviderRow) {
                return TYPE_SETTINGS;
            }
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
            int t = holder.getItemViewType();
            if (t == TYPE_SPACER) return;
            boolean ru = PixelGramUiHelper.isRu();
            boolean div = !isLastInCard(position);
            PixelGramUiHelper.styleCardItem(holder.itemView, isFirstInCard(position), isLastInCard(position));

            if (t == TYPE_HEADER) {
                HeaderCell hc = (HeaderCell) holder.itemView;
                if (position == chatsHeaderRow) hc.setText(org.pixelgram.ui.PixelGramI18n.tr("Чаты и сообщения", "Chats & Messages"));
                else if (position == homeHeaderRow) hc.setText(org.pixelgram.ui.PixelGramI18n.tr("Главный экран и вкладки", "Home & Tabs"));
                else if (position == camHeaderRow) hc.setText(org.pixelgram.ui.PixelGramI18n.tr("Камера", "Camera"));
                else hc.setText(org.pixelgram.ui.PixelGramI18n.tr("Система, файлы и карты", "System, Files & Maps"));
            } else if (t == TYPE_SETTINGS) {
                TextSettingsCell sc = (TextSettingsCell) holder.itemView;
                if (position == doubleTapInRow) {
                    String[] opts = ru ? new String[]{"Реакция", "Ответить", "Копировать", "Переслать", "Перевести", "Нет"}
                            : new String[]{"Reaction", "Reply", "Copy", "Forward", "Translate", "None"};
                    sc.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Двойное нажатие (входящие)", "Double tap (incoming)"),
                            opts[Math.max(0, Math.min(opts.length - 1, PixelGramConfig.doubleTapInAction))], div);
                } else if (position == doubleTapOutRow) {
                    String[] opts = ru ? new String[]{"Реакция", "Ответить", "Копировать", "Переслать", "Изменить", "Удалить", "Нет"}
                            : new String[]{"Reaction", "Reply", "Copy", "Forward", "Edit", "Delete", "None"};
                    sc.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Двойное нажатие (исходящие)", "Double tap (outgoing)"),
                            opts[Math.max(0, Math.min(opts.length - 1, PixelGramConfig.doubleTapOutAction))], div);
                } else if (position == selBarLeftRow || position == selBarRightRow) {
                    boolean isLeft = position == selBarLeftRow;
                    String[] opts = ru
                            ? new String[]{"Ответить", "Переслать", "Без автора", "Копировать", "Удалить", "Закрепить", "Скрыто"}
                            : new String[]{"Reply", "Forward", "No author", "Copy", "Delete", "Pin", "Hidden"};
                    int val = isLeft ? PixelGramConfig.selBarLeftAction : PixelGramConfig.selBarRightAction;
                    sc.setTextAndValue(isLeft ? (org.pixelgram.ui.PixelGramI18n.tr("Нижняя кнопка (слева)", "Selection bar (left)"))
                                    : (org.pixelgram.ui.PixelGramI18n.tr("Нижняя кнопка (справа)", "Selection bar (right)")),
                            opts[Math.max(0, Math.min(opts.length - 1, val))], div);
                } else if (position == ctxReplyRow || position == ctxForwardRow) {
                    boolean isReply = position == ctxReplyRow;
                    String[] opts = ru
                            ? new String[]{"Ответить", "Переслать", "Без автора", "Скрыто"}
                            : new String[]{"Reply", "Forward", "No author", "Hidden"};
                    int val = isReply ? PixelGramConfig.ctxReplyAction : PixelGramConfig.ctxForwardAction;
                    sc.setTextAndValue(isReply ? (org.pixelgram.ui.PixelGramI18n.tr("Меню: «Ответить»", "Context menu: Reply"))
                                    : (org.pixelgram.ui.PixelGramI18n.tr("Меню: «Переслать»", "Context menu: Forward")),
                            opts[Math.max(0, Math.min(opts.length - 1, val))], div);
                } else if (position == camRoundDefaultRow) {
                    String[] opts = ru ? new String[]{"Фронтальная", "Основная", "Последняя", "Спрашивать"} : new String[]{"Front", "Back", "Last", "Ask"};
                    sc.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Камера в видеосообщениях", "Video circle camera"),
                            opts[PixelGramConfig.cameraRememberLast ? 2 : Math.max(0, Math.min(opts.length - 1, PixelGramConfig.cameraRoundDefault))], div);
                } else if (position == downloadPathRow) {
                    String[] opts = ru ? new String[]{"Telegram", "Downloads/PixelGram", "Папка приложения"}
                            : new String[]{"Telegram", "Downloads/PixelGram", "App Internal"};
                    sc.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Путь хранения загрузок", "Download path"),
                            opts[Math.max(0, Math.min(opts.length - 1, PixelGramConfig.downloadPathMode))], div);
                } else if (position == mapProviderRow) {
                    String[] opts = ru ? new String[]{"Спрашивать", "Google", "Яндекс", "2ГИС"}
                            : new String[]{"Ask", "Google", "Yandex", "2GIS"};
                    sc.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Выбор карт", "Map provider"),
                            opts[Math.max(0, Math.min(opts.length - 1, PixelGramConfig.mapProvider))], div);
                }
            } else {
                TextCheckCell tc = (TextCheckCell) holder.itemView;
                if (position == alwaysHdRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Отправлять фото всегда в HD", "Always send photos in HD"), PixelGramConfig.alwaysSendHdPhotos, div);
                } else if (position == autoRevealSpoilersRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Автораскрытие скрытых сообщений", "Auto-reveal hidden messages"), PixelGramConfig.autoRevealSpoilers, div);
                } else if (position == unlimitedPinsRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Бесконечные закрепы", "Unlimited pinned chats"), PixelGramConfig.unlimitedPinnedChats, div);
                } else if (position == dmStreaksRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Огоньки в ЛС (стрики 🔥)", "DM Chat Streaks (🔥)"), PixelGramConfig.dmStreaksEnabled, div);
                } else if (position == disableAdsRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Отключить рекламу", "Disable ads"), PixelGramConfig.disableAds, div);
                } else if (position == localPremiumRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Локальный Premium", "Local Premium"), PixelGramConfig.localPremium, div);
                } else if (position == archivePullRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Открывать архив свайпом вниз", "Open archive on pull down"), PixelGramConfig.openArchiveOnPullDown, div);
                } else if (position == camStockRoundRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Стоковая камера в кружках", "Stock video circle camera"), !PixelGramConfig.customCameraEnabled, div);
                } else if (position == camAdvancedRow) {
                    int cnt = (PixelGramConfig.cameraSeamlessSwitch ? 1 : 0) + (PixelGramConfig.cameraExtendedFps ? 1 : 0) + (PixelGramConfig.cameraStabilization ? 1 : 0);
                    tc.setTextAndCheck((org.pixelgram.ui.PixelGramI18n.tr("Расширенные настройки  ", "Advanced settings  ")) + cnt + "/3", PixelGramConfig.cameraAdvanced, div);
                } else if (position == camSeamlessRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("  • Бесшовное переключение", "  • Seamless switching"), PixelGramConfig.cameraSeamlessSwitch, div);
                } else if (position == camFpsRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("  • Расширенный диапазон FPS", "  • Extended FPS range"), PixelGramConfig.cameraExtendedFps, div);
                } else if (position == camStabRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("  • Стабилизация", "  • Stabilization"), PixelGramConfig.cameraStabilization, div);
                } else if (position == camAttachRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Камера в нижней панели", "Camera in attachment bar"), PixelGramConfig.cameraInAttachBar, div);
                } else if (position == camRememberRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Запоминать последнюю камеру", "Remember last camera"), PixelGramConfig.cameraRememberLast || PixelGramConfig.cameraRoundDefault == 2, div);
                } else if (position == camKeepZoomRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Фиксированный зум", "Fixed zoom"), PixelGramConfig.roundKeepZoom, div);
                } else if (position == confirmCallsRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Подтверждение перед звонком", "Confirm before call"), PixelGramConfig.confirmCalls, div);
                } else if (position == boostSpeedRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Ускорение скачивания", "Boost downloads"), PixelGramConfig.boostNetworkSpeed, div);
                }
            }
        }
    }
}
