package org.pixelgram.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.pixelgram.PixelGramConfig;
import org.pixelgram.linkguard.LinkGuard;
import org.pixelgram.pixel.PixelMotion;
import org.pixelgram.plugins.ScamBaseController;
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
    private int chatLockHeaderRow;
    private int chatLockRow;
    private int chatLockSpacerRow;
    private int browserHeaderRow;
    private int forceInAppRow;
    private int blockDangerRedirectsRow;
    private int tgBrowserSettingsRow;
    private int browserSpacerRow;

    private int scamHeaderRow;
    private int fileShieldRow;
    private int antiScamBannerRow;
    private int gidScamBaseRow;
    private int extraScamBasesRow;
    private int scamBasesRefreshRow;
    private int scamBasesInfoRow;
    private boolean scamUpdateInFlight = false;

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
        chatLockHeaderRow = rowCount++;
        chatLockRow = rowCount++;
        chatLockSpacerRow = rowCount++;
        browserHeaderRow = rowCount++;
        forceInAppRow = rowCount++;
        blockDangerRedirectsRow = rowCount++;
        tgBrowserSettingsRow = rowCount++;
        browserSpacerRow = rowCount++;

        scamHeaderRow = rowCount++;
        fileShieldRow = rowCount++;
        antiScamBannerRow = rowCount++;
        gidScamBaseRow = rowCount++;
        extraScamBasesRow = rowCount++;
        scamBasesRefreshRow = rowCount++;
        scamBasesInfoRow = rowCount++;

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
        actionBar.setTitle(org.pixelgram.ui.PixelGramI18n.tr("Браузер и защита", "Browser & Security"));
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
        if (position == chatLockRow) {
            title = PixelGramI18n.t("chat_lock_title");
            desc = PixelGramI18n.t("chat_lock_desc");
        } else if (position == forceInAppRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Открывать ссылки во встроенном браузере", "Open links in in-app browser");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Перехватывает внешние ссылки и открывает их внутри защищённого встроенного браузера Telegram/PixelGram.", "Opens external links inside the built-in browser.");
        } else if (position == blockDangerRedirectsRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Блокировать опасные редиректы", "Block dangerous redirects");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Предотвращает скрытые перенаправления на фишинговые, вредоносные и небезопасные домены.", "Blocks suspicious redirects to phishing or malicious domains.");
        } else if (position == tgBrowserSettingsRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Настройки браузера Telegram", "Telegram Browser Settings");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Открывает встроенные настройки браузера Telegram (история, кэш, движок).", "Opens native Telegram browser settings.");
        } else if (position == lgEnableRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Включить LinkGuard", "Enable LinkGuard");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Антифишинговый модуль: проверяет каждую ссылку перед открытием, предупреждает о подмене доменов и трекерах.", "Anti-phishing guard that inspects links before opening.");
        } else if (position == lgShowModeRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Когда показывать карточку", "When to show card");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Определяет, показывать ли окно проверки LinkGuard для всех ссылок или только для подозрительных.", "Controls whether LinkGuard dialog appears for all links or only suspicious ones.");
        } else if (position == lgExpandShortRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Раскрывать короткие ссылки", "Expand short URLs");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Автоматически разворачивает сокращённые ссылки (bit.ly, clck.ru, t.co и т.д.) до конечного адреса.", "Resolves shortened URLs to their final destination before opening.");
        } else if (position == lgRdapRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Проверять возраст домена (RDAP)", "Check domain age (RDAP)");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Запрашивает дату регистрации домена и предупреждает, если сайт создан совсем недавно (частый признак фишинга).", "Checks domain registration age via RDAP.");
        } else if (position == lgCleanTrackersRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Очищать трекеры при открытии", "Strip trackers on open");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Удаляет UTM-метки и рекламные трекеры (utm_*, fbclid, gclid и т.д.) из ссылок перед открытием.", "Strips tracking parameters from URLs before opening.");
        } else if (position == lgCleanOutgoingRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Очищать трекеры при отправке", "Strip trackers on send");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Автоматически удаляет трекинг-параметры из ссылок, которые вы отправляете в чаты.", "Automatically strips tracking parameters from outgoing links.");
        } else if (position == lgAggressiveCleanRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Агрессивная очистка параметров", "Aggressive parameter stripping");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Удаляет дополнительные реферальные и аналитические параметры, оставляя только чистый адрес.", "Removes additional tracking/referral query parameters.");
        } else if (position == lgWhitelistRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Белый список доменов", "Domain Whitelist");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Список доверенных сайтов, для которых LinkGuard не будет показывать предупреждения.", "Trusted domains skipped by LinkGuard alerts.");
        } else if (position == lgUpdateDbRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Обновить базу фишинга", "Update Phishing Database");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Загружает свежие списки опасных и фишинговых доменов.", "Downloads latest phishing domain blocklists.");
        } else if (position == fileShieldRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Антивирус и защита файлов", "File Safety & Antivirus");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Перед скачиванием и открытием проверяет расширение, скрытые RTL-символы, двойные расширения (фото.jpg.apk), подмену заголовка файла, опасные файлы внутри ZIP/APK, опасные разрешения APK (SMS, спец. возможности) и считает SHA-256 с опцией проверки хэша в VirusTotal. Можно отключить в любой момент.", "Scans risky/spoofed files before downloading or opening.");
        } else if (position == antiScamBannerRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Антискам-баннер в ЛС", "DM Anti-Scam Banner");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Локальный офлайн-фильтр по словам прямо в памяти телефона (без интернета, переписка никуда не отправляется, код открыт). Проверяет чаты с не-контактами на флаги SCAM/FAKE, скам-базы, подмену поддержки, запросы кодов входа, фейковые голосования и APK под видом фото. Можно отключить здесь.", "Offline in-memory keyword check for DMs from non-contacts (open source, nothing leaves device).");
        } else if (position == gidScamBaseRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Основная скам-база GiD", "Primary GiD Scam Base");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Кэширует открытый канал @GID_ScamBase на устройстве и помечает найденных мошенников красной строкой в профиле. В профиле любого пользователя также доступна кнопка «Проверить ID в @GID_ScamBase» (в меню ⋮).", "Caches public @GID_ScamBase channel locally and marks matches in profiles. You can also check any user ID via the profile ⋮ menu.");
        } else if (position == extraScamBasesRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Доп. открытые скам-базы", "Extra Public Scam Bases");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Подключает открытые каналы @baza_scamoeda и @baza_GSNS вместе с основной базой GiD. Все 3 скам-базы теперь управляются здесь, а не в разделе «Плагины».", "Adds @baza_scamoeda and @baza_GSNS registries alongside GiD. All 3 bases are managed here.");
        } else if (position == scamBasesRefreshRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Обновить скам-базы", "Refresh Scam Bases");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Загружает свежие ID мошенников из активных открытых каналов прямо через Telegram API.", "Downloads latest scammer IDs from open registries.");
        }
        if (title == null) return;
        LinearLayout wrap = new LinearLayout(act);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(8), AndroidUtilities.dp(20), AndroidUtilities.dp(4));

        View previewGraphic = new SecuritySettingPreviewView(act, position, ru);
        wrap.addView(previewGraphic, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 208, 0, 0, 0, 12));

        TextView msgTv = new TextView(act);
        msgTv.setText(desc);
        msgTv.setTextSize(14);
        msgTv.setTextColor(PixelGramUiHelper.getRoles().onSurfaceVariant);
        wrap.addView(msgTv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        new AlertDialog.Builder(act)
                .setTitle(title)
                .setView(wrap)
                .setPositiveButton("OK", null)
                .show();
    }

    private final class SecuritySettingPreviewView extends View {
        private final int pos;
        private final boolean ru;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();

        SecuritySettingPreviewView(Context context, int pos, boolean ru) {
            super(context);
            this.pos = pos;
            this.ru = ru;
        }

        @Override
        protected void onDraw(@NonNull Canvas c) {
            super.onDraw(c);
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;
            M3SchemeGenerator.Roles r = PixelGramUiHelper.getRoles();
            float gap = AndroidUtilities.dp(10);
            float cardW = (w - gap) / 2f;
            float rad = AndroidUtilities.dp(14);

            drawSide(c, 0, 0, cardW, h, rad, false, r);
            drawSide(c, cardW + gap, 0, w, h, rad, true, r);

            tp.setColor(r.primary);
            tp.setTextSize(AndroidUtilities.dp(14));
            tp.setTypeface(AndroidUtilities.bold());
            tp.setTextAlign(Paint.Align.CENTER);
            c.drawText("→", w / 2f, h / 2f + AndroidUtilities.dp(5), tp);
            tp.setTypeface(Typeface.DEFAULT);
            tp.setTextAlign(Paint.Align.LEFT);
        }

        private void drawShield(Canvas c, float cx, float cy, float sz, int fillColor) {
            path.reset();
            path.moveTo(cx, cy - sz);
            path.lineTo(cx + sz * 0.85f, cy - sz * 0.58f);
            path.lineTo(cx + sz * 0.72f, cy + sz * 0.25f);
            path.quadTo(cx + sz * 0.42f, cy + sz * 0.78f, cx, cy + sz);
            path.quadTo(cx - sz * 0.42f, cy + sz * 0.78f, cx - sz * 0.72f, cy + sz * 0.25f);
            path.lineTo(cx - sz * 0.85f, cy - sz * 0.58f);
            path.close();
            p.setStyle(Paint.Style.FILL);
            p.setColor(fillColor);
            c.drawPath(path, p);
        }

        private void drawChip(Canvas c, float l, float t, float rgt, float btm, int bg, int fg, String label, float sp) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(bg);
            rect.set(l, t, rgt, btm);
            float rad = (btm - t) / 2f;
            c.drawRoundRect(rect, rad, rad, p);
            tp.setColor(fg);
            tp.setTextSize(AndroidUtilities.dp(sp));
            tp.setTypeface(AndroidUtilities.bold());
            tp.setTextAlign(Paint.Align.CENTER);
            c.drawText(label, (l + rgt) / 2f, (t + btm) / 2f + AndroidUtilities.dp(sp * 0.34f), tp);
            tp.setTypeface(Typeface.DEFAULT);
            tp.setTextAlign(Paint.Align.LEFT);
        }

        private void drawSide(Canvas c, float l, float t, float rgt, float btm, float rad, boolean after, M3SchemeGenerator.Roles r) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(r.surfaceContainerHigh);
            rect.set(l, t, rgt, btm);
            c.drawRoundRect(rect, rad, rad, p);

            tp.setColor(after ? r.primary : r.onSurfaceVariant);
            tp.setTextSize(AndroidUtilities.dp(10));
            tp.setTypeface(after ? AndroidUtilities.bold() : Typeface.DEFAULT);
            tp.setTextAlign(Paint.Align.CENTER);
            c.drawText(after ? PixelGramI18n.t("after") : PixelGramI18n.t("before"), (l + rgt) / 2f, t + AndroidUtilities.dp(15), tp);
            tp.setTypeface(Typeface.DEFAULT);
            tp.setTextAlign(Paint.Align.LEFT);

            float bl = l + AndroidUtilities.dp(9);
            float br = rgt - AndroidUtilities.dp(9);
            float bt = t + AndroidUtilities.dp(22);
            float bb = btm - AndroidUtilities.dp(9);
            float mx = (bl + br) / 2f;
            float my = (bt + bb) / 2f;
            int red = 0xFFE53935;
            int amber = 0xFFF57C00;
            int green = 0xFF2E7D32;

            // Mini phone canvas
            p.setColor(r.surfaceContainerLowest);
            rect.set(bl, bt, br, bb);
            c.drawRoundRect(rect, AndroidUtilities.dp(11), AndroidUtilities.dp(11), p);

            if (pos == chatLockRow) {
                // Visual mini chat list -> masked row + fullscreen PIN keypad (no text pills)
                float hdrB = bt + AndroidUtilities.dp(22);
                p.setColor(r.primaryContainer);
                rect.set(bl + AndroidUtilities.dp(4), bt + AndroidUtilities.dp(4), br - AndroidUtilities.dp(4), hdrB);
                c.drawRoundRect(rect, AndroidUtilities.dp(7), AndroidUtilities.dp(7), p);
                p.setColor(r.primary);
                c.drawCircle(bl + AndroidUtilities.dp(13), bt + AndroidUtilities.dp(13), AndroidUtilities.dp(4.5f), p);
                p.setColor(r.onPrimaryContainer);
                rect.set(bl + AndroidUtilities.dp(22), bt + AndroidUtilities.dp(11), bl + AndroidUtilities.dp(56), bt + AndroidUtilities.dp(15));
                c.drawRoundRect(rect, AndroidUtilities.dp(2), AndroidUtilities.dp(2), p);
                if (!after) {
                    // Open chat list rows with avatars
                    for (int i = 0; i < 3; i++) {
                        float ry = hdrB + AndroidUtilities.dp(18 + i * 32);
                        p.setColor(i == 0 ? r.primaryContainer : (i == 1 ? r.secondaryContainer : r.tertiaryContainer));
                        c.drawCircle(bl + AndroidUtilities.dp(16), ry, AndroidUtilities.dp(9), p);
                        p.setColor(ColorUtils.setAlphaComponent(r.onSurface, 165));
                        rect.set(bl + AndroidUtilities.dp(31), ry - AndroidUtilities.dp(5), br - AndroidUtilities.dp(28), ry - AndroidUtilities.dp(1));
                        c.drawRoundRect(rect, AndroidUtilities.dp(2), AndroidUtilities.dp(2), p);
                        p.setColor(ColorUtils.setAlphaComponent(r.onSurfaceVariant, 110));
                        rect.set(bl + AndroidUtilities.dp(31), ry + AndroidUtilities.dp(2), br - AndroidUtilities.dp(12), ry + AndroidUtilities.dp(6));
                        c.drawRoundRect(rect, AndroidUtilities.dp(2), AndroidUtilities.dp(2), p);
                    }
                } else {
                    // Mini full-screen dark passcode keypad card with 4 dots + 3x3 circles
                    p.setColor(0xFF1A2533);
                    rect.set(bl + AndroidUtilities.dp(6), hdrB + AndroidUtilities.dp(6), br - AndroidUtilities.dp(6), bb - AndroidUtilities.dp(6));
                    c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), p);
                    for (int i = 0; i < 4; i++) {
                        float dx = mx + (i - 1.5f) * AndroidUtilities.dp(11);
                        p.setStyle(i < 2 ? Paint.Style.FILL : Paint.Style.STROKE);
                        p.setStrokeWidth(AndroidUtilities.dpf2(1.2f));
                        p.setColor(0xFFFFFFFF);
                        c.drawCircle(dx, hdrB + AndroidUtilities.dp(26), AndroidUtilities.dp(3.2f), p);
                    }
                    p.setStyle(Paint.Style.FILL);
                    for (int row = 0; row < 3; row++) {
                        for (int col = 0; col < 3; col++) {
                            float kx = mx + (col - 1) * AndroidUtilities.dp(18);
                            float ky = hdrB + AndroidUtilities.dp(48 + row * 17);
                            p.setColor(0x38FFFFFF);
                            c.drawCircle(kx, ky, AndroidUtilities.dp(6.2f), p);
                        }
                    }
                }
            } else if (pos == fileShieldRow) {
                // File card: фото.jpg.apk -> Shield alert + permission chips + VirusTotal hash pill
                rect.set(bl + AndroidUtilities.dp(6), bt + AndroidUtilities.dp(10), br - AndroidUtilities.dp(6), bt + AndroidUtilities.dp(50));
                p.setColor(after ? ColorUtils.setAlphaComponent(red, 36) : r.surfaceContainerHigh);
                c.drawRoundRect(rect, AndroidUtilities.dp(9), AndroidUtilities.dp(9), p);
                // Icon square
                p.setColor(after ? red : 0xFF78909C);
                rect.set(bl + AndroidUtilities.dp(12), bt + AndroidUtilities.dp(17), bl + AndroidUtilities.dp(36), bt + AndroidUtilities.dp(43));
                c.drawRoundRect(rect, AndroidUtilities.dp(6), AndroidUtilities.dp(6), p);
                tp.setColor(0xFFFFFFFF);
                tp.setTextSize(AndroidUtilities.dp(7));
                tp.setTypeface(AndroidUtilities.bold());
                tp.setTextAlign(Paint.Align.CENTER);
                c.drawText("APK", bl + AndroidUtilities.dp(24), bt + AndroidUtilities.dp(33), tp);
                tp.setTextAlign(Paint.Align.LEFT);
                tp.setColor(r.onSurface);
                tp.setTextSize(AndroidUtilities.dp(8.5f));
                c.drawText("фото.jpg.apk", bl + AndroidUtilities.dp(42), bt + AndroidUtilities.dp(28), tp);
                tp.setTypeface(Typeface.DEFAULT);
                tp.setColor(after ? red : r.onSurfaceVariant);
                tp.setTextSize(AndroidUtilities.dp(7));
                c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("Двойное расширение", "Double extension")) : "4.2 MB", bl + AndroidUtilities.dp(42), bt + AndroidUtilities.dp(39), tp);

                if (!after) {
                    drawShield(c, mx, bt + AndroidUtilities.dp(82), AndroidUtilities.dp(15), ColorUtils.setAlphaComponent(red, 80));
                    tp.setColor(r.onSurfaceVariant);
                    tp.setTextSize(AndroidUtilities.dp(8));
                    tp.setTextAlign(Paint.Align.CENTER);
                    c.drawText(org.pixelgram.ui.PixelGramI18n.tr("Открывается сразу", "Opens directly"), mx, bt + AndroidUtilities.dp(116), tp);
                    tp.setTextAlign(Paint.Align.LEFT);
                    drawChip(c, bl + AndroidUtilities.dp(18), bb - AndroidUtilities.dp(28), br - AndroidUtilities.dp(18), bb - AndroidUtilities.dp(10),
                            ColorUtils.setAlphaComponent(red, 42), red, org.pixelgram.ui.PixelGramI18n.tr("Без проверки", "Unchecked"), 7.5f);
                } else {
                    drawChip(c, bl + AndroidUtilities.dp(7), bt + AndroidUtilities.dp(58), mx - AndroidUtilities.dp(2), bt + AndroidUtilities.dp(74),
                            ColorUtils.setAlphaComponent(red, 36), red, "SMS", 7f);
                    drawChip(c, mx + AndroidUtilities.dp(2), bt + AndroidUtilities.dp(58), br - AndroidUtilities.dp(7), bt + AndroidUtilities.dp(74),
                            ColorUtils.setAlphaComponent(red, 36), red, org.pixelgram.ui.PixelGramI18n.tr("Экран", "Screen"), 7f);
                    drawChip(c, bl + AndroidUtilities.dp(7), bt + AndroidUtilities.dp(80), br - AndroidUtilities.dp(7), bt + AndroidUtilities.dp(97),
                            ColorUtils.setAlphaComponent(r.primary, 36), r.primary, "SHA-256 · VirusTotal", 6.8f);
                    drawChip(c, bl + AndroidUtilities.dp(7), bb - AndroidUtilities.dp(27), mx + AndroidUtilities.dp(8), bb - AndroidUtilities.dp(9),
                            ColorUtils.setAlphaComponent(green, 40), green, org.pixelgram.ui.PixelGramI18n.tr("Отмена", "Cancel"), 7.2f);
                    drawShield(c, br - AndroidUtilities.dp(20), bb - AndroidUtilities.dp(18), AndroidUtilities.dp(9), green);
                }
            } else if (pos == antiScamBannerRow) {
                // Mini DM chat header
                p.setColor(r.surfaceContainerHigh);
                rect.set(bl + AndroidUtilities.dp(4), bt + AndroidUtilities.dp(4), br - AndroidUtilities.dp(4), bt + AndroidUtilities.dp(25));
                c.drawRoundRect(rect, AndroidUtilities.dp(8), AndroidUtilities.dp(8), p);
                p.setColor(after ? amber : r.primary);
                c.drawCircle(bl + AndroidUtilities.dp(15), bt + AndroidUtilities.dp(14.5f), AndroidUtilities.dp(6.5f), p);
                tp.setColor(r.onSurface);
                tp.setTextSize(AndroidUtilities.dp(7.5f));
                tp.setTypeface(AndroidUtilities.bold());
                c.drawText(org.pixelgram.ui.PixelGramI18n.tr("Незнакомец", "Unknown"), bl + AndroidUtilities.dp(26), bt + AndroidUtilities.dp(17), tp);
                tp.setTypeface(Typeface.DEFAULT);

                float bubbleTop = bt + AndroidUtilities.dp(after ? 54 : 38);
                if (after) {
                    // Warning top banner
                    drawChip(c, bl + AndroidUtilities.dp(6), bt + AndroidUtilities.dp(29), br - AndroidUtilities.dp(6), bt + AndroidUtilities.dp(48),
                            ColorUtils.setAlphaComponent(red, 42), red, org.pixelgram.ui.PixelGramI18n.tr("⚠ Код входа · Офлайн", "⚠ Login code · Offline"), 6.8f);
                }
                // Incoming scam bubble
                p.setColor(r.surfaceContainerHigh);
                rect.set(bl + AndroidUtilities.dp(7), bubbleTop, br - AndroidUtilities.dp(18), bubbleTop + AndroidUtilities.dp(34));
                c.drawRoundRect(rect, AndroidUtilities.dp(9), AndroidUtilities.dp(9), p);
                tp.setColor(r.onSurface);
                tp.setTextSize(AndroidUtilities.dp(7.5f));
                c.drawText(org.pixelgram.ui.PixelGramI18n.tr("Привет! Скинь код", "Send me the code"), bl + AndroidUtilities.dp(13), bubbleTop + AndroidUtilities.dp(14), tp);
                c.drawText(org.pixelgram.ui.PixelGramI18n.tr("из SMS для входа", "from Telegram SMS"), bl + AndroidUtilities.dp(13), bubbleTop + AndroidUtilities.dp(26), tp);

                // Bottom badge
                if (after) {
                    drawChip(c, bl + AndroidUtilities.dp(10), bb - AndroidUtilities.dp(27), br - AndroidUtilities.dp(10), bb - AndroidUtilities.dp(9),
                            ColorUtils.setAlphaComponent(r.primary, 32), r.primary, org.pixelgram.ui.PixelGramI18n.tr("Локально · без сети", "Local · no network"), 6.8f);
                } else {
                    tp.setColor(r.onSurfaceVariant);
                    tp.setTextSize(AndroidUtilities.dp(7.5f));
                    tp.setTextAlign(Paint.Align.CENTER);
                    c.drawText(org.pixelgram.ui.PixelGramI18n.tr("Нет предупреждений", "No warning shown"), mx, bb - AndroidUtilities.dp(16), tp);
                    tp.setTextAlign(Paint.Align.LEFT);
                }
            } else if (pos == gidScamBaseRow || pos == extraScamBasesRow || pos == scamBasesRefreshRow) {
                // Profile scam registry mockup
                p.setColor(after ? red : 0xFF78909C);
                c.drawCircle(mx, bt + AndroidUtilities.dp(26), AndroidUtilities.dp(14), p);
                tp.setColor(0xFFFFFFFF);
                tp.setTextSize(AndroidUtilities.dp(11));
                tp.setTypeface(AndroidUtilities.bold());
                tp.setTextAlign(Paint.Align.CENTER);
                c.drawText("!", mx, bt + AndroidUtilities.dp(30), tp);
                tp.setTextAlign(Paint.Align.LEFT);
                tp.setTypeface(Typeface.DEFAULT);

                drawChip(c, bl + AndroidUtilities.dp(14), bt + AndroidUtilities.dp(48), br - AndroidUtilities.dp(14), bt + AndroidUtilities.dp(66),
                        ColorUtils.setAlphaComponent(red, after ? 42 : 24), red, pos == gidScamBaseRow ? "@GID_ScamBase" : "GiD", 7.2f);
                if (after) {
                    if (pos == gidScamBaseRow) {
                        drawChip(c, bl + AndroidUtilities.dp(14), bt + AndroidUtilities.dp(74), br - AndroidUtilities.dp(14), bt + AndroidUtilities.dp(92),
                                ColorUtils.setAlphaComponent(amber, 42), amber, org.pixelgram.ui.PixelGramI18n.tr("Проверка ID в ⋮", "Check ID in ⋮"), 7.0f);
                        drawChip(c, bl + AndroidUtilities.dp(10), bb - AndroidUtilities.dp(24), br - AndroidUtilities.dp(10), bb - AndroidUtilities.dp(7),
                                ColorUtils.setAlphaComponent(green, 34), green, org.pixelgram.ui.PixelGramI18n.tr("Красная строка ✓", "Profile warning ✓"), 6.8f);
                    } else {
                        drawChip(c, bl + AndroidUtilities.dp(14), bt + AndroidUtilities.dp(72), br - AndroidUtilities.dp(14), bt + AndroidUtilities.dp(90),
                                ColorUtils.setAlphaComponent(amber, 42), amber, org.pixelgram.ui.PixelGramI18n.tr("Скамоед", "Scamoed"), 7.5f);
                        drawChip(c, bl + AndroidUtilities.dp(14), bt + AndroidUtilities.dp(96), br - AndroidUtilities.dp(14), bt + AndroidUtilities.dp(114),
                                ColorUtils.setAlphaComponent(r.primary, 42), r.primary, "GSNS", 7.5f);
                        drawChip(c, bl + AndroidUtilities.dp(10), bb - AndroidUtilities.dp(24), br - AndroidUtilities.dp(10), bb - AndroidUtilities.dp(7),
                                ColorUtils.setAlphaComponent(green, 34), green, org.pixelgram.ui.PixelGramI18n.tr("3 открытые базы ✓", "3 open bases ✓"), 6.8f);
                    }
                } else {
                    tp.setColor(r.onSurfaceVariant);
                    tp.setTextSize(AndroidUtilities.dp(7.5f));
                    tp.setTextAlign(Paint.Align.CENTER);
                    c.drawText(pos == gidScamBaseRow ? (org.pixelgram.ui.PixelGramI18n.tr("Нет метки", "No warning")) : (org.pixelgram.ui.PixelGramI18n.tr("Только 1 реестр", "Only 1 registry")), mx, bt + AndroidUtilities.dp(98), tp);
                    tp.setTextAlign(Paint.Align.LEFT);
                }
            } else if (pos == forceInAppRow) {
                // Visual mini chat card -> internal browser card with lock/shield vs external arrow leaving frame
                p.setColor(after ? r.primaryContainer : r.surfaceContainerHigh);
                rect.set(bl + AndroidUtilities.dp(8), bt + AndroidUtilities.dp(14), br - AndroidUtilities.dp(8), bb - AndroidUtilities.dp(14));
                c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), p);
                rect.set(bl + AndroidUtilities.dp(14), bt + AndroidUtilities.dp(22), br - AndroidUtilities.dp(14), bt + AndroidUtilities.dp(36));
                p.setColor(after ? r.surfaceContainerLowest : ColorUtils.setAlphaComponent(r.onSurface, 24));
                c.drawRoundRect(rect, AndroidUtilities.dp(7), AndroidUtilities.dp(7), p);
                if (after) {
                    drawShield(c, mx, my + AndroidUtilities.dp(12), AndroidUtilities.dp(17), r.primary);
                } else {
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(AndroidUtilities.dp(2.4f));
                    p.setColor(r.onSurfaceVariant);
                    c.drawLine(mx - AndroidUtilities.dp(10), my + AndroidUtilities.dp(22), mx + AndroidUtilities.dp(12), my, p);
                    c.drawLine(mx + AndroidUtilities.dp(2), my, mx + AndroidUtilities.dp(12), my, p);
                    c.drawLine(mx + AndroidUtilities.dp(12), my, mx + AndroidUtilities.dp(12), my + AndroidUtilities.dp(10), p);
                    p.setStyle(Paint.Style.FILL);
                }
            } else if (pos == blockDangerRedirectsRow) {
                drawChip(c, bl + AndroidUtilities.dp(10), bt + AndroidUtilities.dp(20), br - AndroidUtilities.dp(10), bt + AndroidUtilities.dp(39),
                        r.surfaceContainerHigh, r.onSurface, "site.com", 7.5f);
                tp.setColor(after ? green : red);
                tp.setTextSize(AndroidUtilities.dp(12));
                tp.setTextAlign(Paint.Align.CENTER);
                c.drawText(after ? "✕" : "↓", mx, my + AndroidUtilities.dp(4), tp);
                tp.setTextAlign(Paint.Align.LEFT);
                drawChip(c, bl + AndroidUtilities.dp(10), bb - AndroidUtilities.dp(50), br - AndroidUtilities.dp(10), bb - AndroidUtilities.dp(31),
                        ColorUtils.setAlphaComponent(red, after ? 22 : 45), red, "evil.apk", 7.5f);
                if (after) {
                    drawChip(c, bl + AndroidUtilities.dp(12), bb - AndroidUtilities.dp(24), br - AndroidUtilities.dp(12), bb - AndroidUtilities.dp(7),
                            ColorUtils.setAlphaComponent(green, 38), green, org.pixelgram.ui.PixelGramI18n.tr("Остановлено", "Blocked"), 7f);
                }
            } else if (pos == lgExpandShortRow) {
                drawChip(c, bl + AndroidUtilities.dp(8), bt + AndroidUtilities.dp(28), br - AndroidUtilities.dp(8), bt + AndroidUtilities.dp(48),
                        after ? r.surfaceContainerHigh : ColorUtils.setAlphaComponent(amber, 40),
                        after ? r.onSurfaceVariant : amber, "bit.ly/3xYz", 7.5f);
                if (after) {
                    tp.setColor(r.primary);
                    tp.setTextSize(AndroidUtilities.dp(12));
                    tp.setTextAlign(Paint.Align.CENTER);
                    c.drawText("↓", mx, my + AndroidUtilities.dp(4), tp);
                    tp.setTextAlign(Paint.Align.LEFT);
                    drawChip(c, bl + AndroidUtilities.dp(8), bb - AndroidUtilities.dp(54), br - AndroidUtilities.dp(8), bb - AndroidUtilities.dp(34),
                            ColorUtils.setAlphaComponent(green, 38), green, "example.com/page", 6.8f);
                    drawShield(c, mx, bb - AndroidUtilities.dp(18), AndroidUtilities.dp(9), green);
                } else {
                    p.setColor(ColorUtils.setAlphaComponent(r.onSurfaceVariant, 70));
                    c.drawCircle(mx, my + AndroidUtilities.dp(14), AndroidUtilities.dp(14), p);
                    tp.setColor(r.surfaceContainerLowest);
                    tp.setTextSize(AndroidUtilities.dp(16));
                    tp.setTypeface(AndroidUtilities.bold());
                    tp.setTextAlign(Paint.Align.CENTER);
                    c.drawText("?", mx, my + AndroidUtilities.dp(20), tp);
                    tp.setTypeface(Typeface.DEFAULT);
                    tp.setTextAlign(Paint.Align.LEFT);
                }
            } else if (pos == lgRdapRow) {
                // Visual mini calendar card with top binding bars
                float cw = AndroidUtilities.dp(56);
                float ch = AndroidUtilities.dp(58);
                rect.set(mx - cw / 2f, my - ch / 2f, mx + cw / 2f, my + ch / 2f);
                p.setColor(after ? ColorUtils.setAlphaComponent(amber, 32) : r.surfaceContainerHigh);
                c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), p);
                rect.set(mx - cw / 2f, my - ch / 2f, mx + cw / 2f, my - ch / 2f + AndroidUtilities.dp(16));
                p.setColor(after ? amber : ColorUtils.setAlphaComponent(r.onSurfaceVariant, 110));
                c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), p);
                tp.setColor(after ? amber : r.onSurfaceVariant);
                tp.setTextSize(AndroidUtilities.dp(after ? 19 : 20));
                tp.setTypeface(AndroidUtilities.bold());
                tp.setTextAlign(Paint.Align.CENTER);
                c.drawText(after ? "2d" : "?", mx, my + AndroidUtilities.dp(18), tp);
                tp.setTypeface(Typeface.DEFAULT);
                tp.setTextAlign(Paint.Align.LEFT);
            } else if (pos == lgCleanTrackersRow || pos == lgCleanOutgoingRow || pos == lgAggressiveCleanRow) {
                drawChip(c, bl + AndroidUtilities.dp(8), bt + AndroidUtilities.dp(26), br - AndroidUtilities.dp(8), bt + AndroidUtilities.dp(46),
                        r.surfaceContainerHigh, r.onSurface, "site.com/item", 7.2f);
                if (!after) {
                    drawChip(c, bl + AndroidUtilities.dp(8), bt + AndroidUtilities.dp(54), br - AndroidUtilities.dp(8), bt + AndroidUtilities.dp(74),
                            ColorUtils.setAlphaComponent(red, 38), red, "?utm_source=1", 6.8f);
                    drawChip(c, bl + AndroidUtilities.dp(12), bt + AndroidUtilities.dp(80), br - AndroidUtilities.dp(12), bt + AndroidUtilities.dp(98),
                            ColorUtils.setAlphaComponent(amber, 38), amber, "&fbclid=XyZ", 6.8f);
                } else {
                    drawShield(c, mx, bt + AndroidUtilities.dp(76), AndroidUtilities.dp(14), green);
                    drawChip(c, bl + AndroidUtilities.dp(12), bb - AndroidUtilities.dp(28), br - AndroidUtilities.dp(12), bb - AndroidUtilities.dp(10),
                            ColorUtils.setAlphaComponent(green, 38), green, org.pixelgram.ui.PixelGramI18n.tr("Без трекеров ✓", "Trackers removed"), 6.8f);
                }
            } else {
                // LinkGuard / Whitelist / Update DB / Browser Settings visual card
                drawShield(c, mx, bt + AndroidUtilities.dp(40), AndroidUtilities.dp(16), after ? r.primary : ColorUtils.setAlphaComponent(r.onSurfaceVariant, 100));
                String chipTxt;
                if (pos == lgWhitelistRow) {
                    chipTxt = after ? (org.pixelgram.ui.PixelGramI18n.tr("Доверенный ✓", "Trusted ✓")) : (org.pixelgram.ui.PixelGramI18n.tr("Без исключений", "No exceptions"));
                } else if (pos == lgUpdateDbRow) {
                    chipTxt = after ? (org.pixelgram.ui.PixelGramI18n.tr("LGDB свежая ✓", "LGDB fresh ✓")) : (org.pixelgram.ui.PixelGramI18n.tr("Старая база", "Outdated DB"));
                } else if (pos == lgShowModeRow) {
                    chipTxt = after ? (org.pixelgram.ui.PixelGramI18n.tr("Домен + риск", "Domain + risk")) : (org.pixelgram.ui.PixelGramI18n.tr("Сразу открыть", "Direct open"));
                } else if (pos == tgBrowserSettingsRow) {
                    chipTxt = org.pixelgram.ui.PixelGramI18n.tr("Кэш · история", "Cache · history");
                } else {
                    chipTxt = after ? (org.pixelgram.ui.PixelGramI18n.tr("Проверка ON", "Guard ON")) : (org.pixelgram.ui.PixelGramI18n.tr("Без защиты", "Off"));
                }
                drawChip(c, bl + AndroidUtilities.dp(8), bt + AndroidUtilities.dp(76), br - AndroidUtilities.dp(8), bt + AndroidUtilities.dp(96),
                        after ? ColorUtils.setAlphaComponent(r.primary, 36) : r.surfaceContainerHigh,
                        after ? r.primary : r.onSurfaceVariant, chipTxt, 7f);
                drawChip(c, bl + AndroidUtilities.dp(12), bb - AndroidUtilities.dp(26), br - AndroidUtilities.dp(12), bb - AndroidUtilities.dp(9),
                        after ? ColorUtils.setAlphaComponent(green, 34) : ColorUtils.setAlphaComponent(r.onSurface, 16),
                        after ? green : r.onSurfaceVariant,
                        after ? (org.pixelgram.ui.PixelGramI18n.tr("Локально", "Local")) : "—", 6.8f);
            }
        }
    }

    private void onRowClick(View view, int position) {
        boolean ru = PixelGramUiHelper.isRu();
        if (position == chatLockRow) {
            org.pixelgram.security.ChatLockManager.openSettingsWithAuth(PixelGramSecurityActivity.this, currentAccount, 0L);
            return;
        }
        if (position == forceInAppRow) {
            PixelGramConfig.forceInAppBrowser = !PixelGramConfig.forceInAppBrowser;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.forceInAppBrowser);
        } else if (position == blockDangerRedirectsRow) {
            PixelGramConfig.browserBlockDangerousRedirects = !PixelGramConfig.browserBlockDangerousRedirects;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.browserBlockDangerousRedirects);
        } else if (position == fileShieldRow) {
            PixelGramConfig.fileShieldEnabled = !PixelGramConfig.fileShieldEnabled;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.fileShieldEnabled);
        } else if (position == antiScamBannerRow) {
            PixelGramConfig.antiScamBannerEnabled = !PixelGramConfig.antiScamBannerEnabled;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.antiScamBannerEnabled);
        } else if (position == gidScamBaseRow) {
            PixelGramConfig.gidScamBaseEnabled = !PixelGramConfig.gidScamBaseEnabled;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.gidScamBaseEnabled);
            if (listAdapter != null) {
                listAdapter.notifyItemChanged(scamBasesRefreshRow);
                listAdapter.notifyItemChanged(scamBasesInfoRow);
            }
        } else if (position == extraScamBasesRow) {
            PixelGramConfig.extraScamBasesEnabled = !PixelGramConfig.extraScamBasesEnabled;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.extraScamBasesEnabled);
            if (listAdapter != null) {
                listAdapter.notifyItemChanged(scamBasesRefreshRow);
                listAdapter.notifyItemChanged(scamBasesInfoRow);
            }
        } else if (position == scamBasesRefreshRow) {
            if (scamUpdateInFlight) {
                return;
            }
            if (!ScamBaseController.hasAnyEnabled()) {
                BulletinFactory.of(this).createSimpleBulletin(R.raw.info,
                        org.pixelgram.ui.PixelGramI18n.tr("Включите хотя бы одну скам-базу выше", "Enable at least one scam registry above")).show();
                return;
            }
            scamUpdateInFlight = true;
            PixelGramUiHelper.tapFeedback(view);
            BulletinFactory.of(this).createSimpleBulletin(R.raw.ic_download,
                    org.pixelgram.ui.PixelGramI18n.tr("Обновление открытых скам-баз...", "Refreshing public scam bases...")).show();
            ScamBaseController.refreshAllAsync(currentAccount, PixelGramConfig.extraScamBasesEnabled, () -> {
                scamUpdateInFlight = false;
                if (fragmentView != null && listAdapter != null) {
                    listAdapter.notifyItemChanged(scamBasesRefreshRow);
                    listAdapter.notifyItemChanged(scamBasesInfoRow);
                    BulletinFactory.of(this).createSimpleBulletin(R.raw.info,
                            ru ? ("Скам-базы обновлены: " + ScamBaseController.getIdsCount() + " ID")
                                    : ("Scam bases updated: " + ScamBaseController.getIdsCount() + " IDs")).show();
                }
            });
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
                    org.pixelgram.ui.PixelGramI18n.tr("Показывать предупреждение", "Show Breakdown"),
                    items, PixelGramConfig.linkGuardShowMode, idx -> {
                        PixelGramConfig.linkGuardShowMode = idx;
                        PixelGramConfig.save();
                        PixelGramUiHelper.updateSettingsValueAt(listView, lgShowModeRow,
                                org.pixelgram.ui.PixelGramI18n.tr("Показывать предупреждение", "Show warning"), items[idx], true);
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
                    org.pixelgram.ui.PixelGramI18n.tr("Обновление базы LinkGuard...", "Updating LinkGuard DB...")).show();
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
        choices[0] = org.pixelgram.ui.PixelGramI18n.tr("+ Добавить домен", "+ Add domain");
        for (int i = 0; i < list.size(); i++) {
            choices[i + 1] = (org.pixelgram.ui.PixelGramI18n.tr("Удалить: ", "Remove: ")) + list.get(i);
        }
        new AlertDialog.Builder(getParentActivity())
                .setTitle(org.pixelgram.ui.PixelGramI18n.tr("Исключения LinkGuard", "LinkGuard Exceptions"))
                .setItems(choices, (d, which) -> {
                    if (which == 0) {
                        PixelGramUiHelper.showInputDialog(getParentActivity(),
                                org.pixelgram.ui.PixelGramI18n.tr("Добавить домен", "Add domain"),
                                "example.com", "",
                                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI,
                                raw -> {
                                    String clean = PixelGramConfig.normalizeWhitelistDomain(raw);
                                    if (clean != null) {
                                        PixelGramConfig.linkGuardWhitelist.add(clean);
                                        PixelGramConfig.save();
                                        if (listAdapter != null) listAdapter.notifyItemChanged(lgWhitelistRow);
                                    } else {
                                        BulletinFactory.of(this).createErrorBulletin(
                                                org.pixelgram.ui.PixelGramI18n.tr("Некорректный домен", "Invalid domain")).show();
                                    }
                                });
                    } else {
                        String target = list.get(which - 1);
                        PixelGramConfig.linkGuardWhitelist.remove(target);
                        PixelGramConfig.save();
                        if (listAdapter != null) listAdapter.notifyItemChanged(lgWhitelistRow);
                    }
                })
                .setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Закрыть", "Close"), null)
                .show();
    }

    private boolean isFirstInCard(int position) {
        return position == chatLockHeaderRow || position == browserHeaderRow || position == scamHeaderRow || position == lgHeaderRow;
    }

    private boolean isLastInCard(int position) {
        return position == chatLockRow || position == tgBrowserSettingsRow || position == scamBasesRefreshRow || position == lgUpdateDbRow;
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
            if (position == chatLockHeaderRow || position == browserHeaderRow || position == scamHeaderRow || position == lgHeaderRow) return TYPE_HEADER;
            if (position == chatLockSpacerRow || position == browserSpacerRow) return TYPE_SPACER;
            if (position == infoRow || position == scamBasesInfoRow) return TYPE_INFO;
            if (position == chatLockRow || position == tgBrowserSettingsRow || position == scamBasesRefreshRow || position == lgShowModeRow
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
                String hdr;
                if (position == chatLockHeaderRow) {
                    hdr = org.pixelgram.ui.PixelGramI18n.tr("Блокировка отдельных чатов", "Per-chat Lock");
                } else if (position == browserHeaderRow) {
                    hdr = org.pixelgram.ui.PixelGramI18n.tr("Встроенный браузер Telegram", "Built-in Telegram Browser");
                } else if (position == scamHeaderRow) {
                    hdr = org.pixelgram.ui.PixelGramI18n.tr("Антискам и проверка файлов", "Anti-Scam & File Guard");
                } else {
                    hdr = org.pixelgram.ui.PixelGramI18n.tr("Защита ссылок (LinkGuard)", "LinkGuard Protection");
                }
                ((HeaderCell) holder.itemView).setText(hdr);
            } else if (t == TYPE_CHECK) {
                TextCheckCell tc = (TextCheckCell) holder.itemView;
                if (position == forceInAppRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Открывать ссылки внутри PixelGram", "Open links inside PixelGram"),
                            PixelGramConfig.forceInAppBrowser, div);
                } else if (position == blockDangerRedirectsRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Блокировать опасные и APK", "Block dangerous redirects in browser"),
                            PixelGramConfig.browserBlockDangerousRedirects, div);
                } else if (position == fileShieldRow) {
                    tc.setTextAndValueAndCheck(
                            org.pixelgram.ui.PixelGramI18n.tr("Антивирус и защита файлов", "File safety & antivirus guard"),
                            org.pixelgram.ui.PixelGramI18n.tr("Проверяет опасные APK/EXE/скрипты, подмену формата, содержимое ZIP/APK, разрешения и SHA-256 перед скачиванием и открытием", "Checks risky APK/EXE/scripts, spoofing, ZIP/APK contents, permissions and SHA-256 before download and open"),
                            PixelGramConfig.fileShieldEnabled, true, div);
                } else if (position == antiScamBannerRow) {
                    tc.setTextAndValueAndCheck(
                            org.pixelgram.ui.PixelGramI18n.tr("Антискам-баннер в ЛС от незнакомцев", "DM anti-scam banner (non-contacts)"),
                            org.pixelgram.ui.PixelGramI18n.tr("Локальный офлайн-фильтр по словам в памяти (без интернета, код открыт). Предупреждает о кодах входа, фейковых голосованиях, подмене поддержки и APK под видом фото", "Offline in-memory keyword filter (no internet, open source) for phishing codes, fake votes and decoy APKs"),
                            PixelGramConfig.antiScamBannerEnabled, true, div);
                } else if (position == gidScamBaseRow) {
                    tc.setTextAndValueAndCheck(
                            org.pixelgram.ui.PixelGramI18n.tr("Основная скам-база GiD", "Primary GiD scam registry"),
                            org.pixelgram.ui.PixelGramI18n.tr("Открытый канал @GID_ScamBase — помечает мошенников в профиле", "Public @GID_ScamBase channel — flags matches in profiles"),
                            PixelGramConfig.gidScamBaseEnabled, true, div);
                } else if (position == extraScamBasesRow) {
                    tc.setTextAndValueAndCheck(
                            org.pixelgram.ui.PixelGramI18n.tr("Доп. открытые скам-базы", "Extra public scam registries"),
                            org.pixelgram.ui.PixelGramI18n.tr("Подключает @baza_scamoeda и @baza_GSNS вместе с GiD", "Adds @baza_scamoeda and @baza_GSNS alongside GiD"),
                            PixelGramConfig.extraScamBasesEnabled, true, div);
                } else if (position == lgEnableRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Проверять ссылки перед открытием", "Check links before opening"),
                            PixelGramConfig.linkGuardEnabled, div);
                } else if (position == lgExpandShortRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Раскрывать короткие ссылки", "Expand short links"),
                            PixelGramConfig.linkGuardExpandShort, div);
                } else if (position == lgRdapRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Проверка возраста домена (RDAP)", "Check domain age (RDAP)"),
                            PixelGramConfig.linkGuardCheckAge, div);
                } else if (position == lgCleanTrackersRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Чистить метки при переходе", "Strip tracking params on open"),
                            PixelGramConfig.linkGuardCleanOnOpen, div);
                } else if (position == lgCleanOutgoingRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Чистить метки в моих сообщениях", "Strip trackers in outgoing messages"),
                            PixelGramConfig.linkGuardCleanOutgoing, div);
                } else if (position == lgAggressiveCleanRow) {
                    tc.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Агрессивная чистка меток (ref, si, spm)", "Aggressive tracker stripping"),
                            PixelGramConfig.linkGuardAggressive, div);
                }
            } else if (t == TYPE_SETTINGS) {
                TextSettingsCell sc = (TextSettingsCell) holder.itemView;
                if (position == chatLockRow) {
                    int n = org.pixelgram.security.ChatLockManager.lockedCount();
                    boolean hasPin = org.pixelgram.security.ChatLockManager.hasPin();
                    String val = !hasPin ? (org.pixelgram.ui.PixelGramI18n.tr("Выкл", "Off"))
                            : (n > 0 ? String.valueOf(n) : "ON");
                    sc.setTextAndValue(PixelGramI18n.t("chat_lock_title"), val, div);
                } else if (position == tgBrowserSettingsRow) {
                    sc.setText(org.pixelgram.ui.PixelGramI18n.tr("Параметры браузера", "Telegram Browser Settings"), div);
                } else if (position == scamBasesRefreshRow) {
                    int total = ScamBaseController.getIdsCount();
                    sc.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Обновить скам-базы", "Refresh scam bases"),
                            total > 0 ? (total + " ID") : "", div);
                } else if (position == lgShowModeRow) {
                    String m = PixelGramConfig.linkGuardShowMode >= 1
                            ? (org.pixelgram.ui.PixelGramI18n.tr("Всегда", "Always"))
                            : (org.pixelgram.ui.PixelGramI18n.tr("При подозрении", "Suspicious"));
                    sc.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Показывать разбор", "Show Breakdown"), m, div);
                } else if (position == lgWhitelistRow) {
                    int n = PixelGramConfig.linkGuardWhitelist.size();
                    sc.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Исключения (Домены)", "Exceptions (Whitelist)"),
                            n > 0 ? String.valueOf(n) : (org.pixelgram.ui.PixelGramI18n.tr("Пусто", "Empty")), div);
                } else if (position == lgUpdateDbRow) {
                    sc.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Обновить базу угроз LGDB", "Update LGDB Threat Feed"),
                            PixelGramConfig.linkGuardDbEntries > 0 ? String.valueOf(PixelGramConfig.linkGuardDbEntries) : "", div);
                }
            } else if (t == TYPE_INFO) {
                if (position == scamBasesInfoRow) {
                    long lastMs = ScamBaseController.getLastUpdateMs();
                    String lastStr = lastMs > 0
                            ? new java.text.SimpleDateFormat("dd.MM.yyyy HH:mm", java.util.Locale.getDefault()).format(new java.util.Date(lastMs))
                            : (org.pixelgram.ui.PixelGramI18n.tr("ещё не обновлялись", "not loaded yet"));
                    String msg = ru
                            ? ("Все проверки и скам-базы теперь собраны здесь (без дублирования в «Плагинах») и работают локально без отправки переписки в сеть. Любой пункт можно отключить. Удерживайте пункт, чтобы открыть карточку «До / После».\n"
                                    + "Скам-базы: " + ScamBaseController.getSourceCountsSummary() + "\n"
                                    + "Обновлено: " + lastStr)
                            : ("All checks and scam registries are now unified here and run locally (no messages sent online). Disable any toggle anytime. Long-press any item to view a Before / After card.\n"
                                    + "Registries: " + ScamBaseController.getSourceCountsSummary() + "\n"
                                    + "Updated: " + lastStr);
                    ((TextInfoPrivacyCell) holder.itemView).setText(msg);
                } else {
                    ((TextInfoPrivacyCell) holder.itemView).setText(LinkGuard.getDatabaseStatusText());
                }
            }
        }
    }
}
