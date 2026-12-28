package org.pixelgram.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.pixelgram.PixelGramConfig;
import org.pixelgram.pixel.PixelHaptics;
import org.pixelgram.pixel.PixelMotion;
import org.pixelgram.pixel.PixelSoundEngine;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.Cells.HeaderCell;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.LaunchActivity;

import java.util.Locale;

/**
 * PixelGram Customization Studio ("Кастом"):
 * - Themes (Dark Mode, Material You, M3 Themes, Contrast, Seed Color, Liquid Glass Transparency, Element Colors)
 * - Chat backgrounds & shapes
 * - Vibration, Sounds & Motion
 */
public class PixelGramThemesActivity extends BaseFragment implements NotificationCenter.NotificationCenterDelegate {

    private static final int TYPE_PREVIEW = 0;
    private static final int TYPE_HEADER = 1;
    private static final int TYPE_CHECK = 2;
    private static final int TYPE_SETTINGS = 3;
    private static final int TYPE_SPACER = 4;
    private static final int TYPE_TRANSPARENCY = 5;
    private static final int TYPE_SLIDER = 6;

    private static final String[] VARIANT_NAMES = {
            "TonalSpot", "Expressive", "FruitSalad", "Vibrant", "Neutral",
            "Monochrome", "Rainbow", "Fidelity", "Content", "OLED"
    };
    private static final String[] CUSTOM_PRESET_LABELS_RU = {
            "Свой", "Pixel Material", "Yougram Снег", "OLED Минимал", "Стекло"
    };
    private static final String[] CUSTOM_PRESET_LABELS_EN = {
            "Custom", "Pixel Material", "Yougram Snow", "OLED Minimal", "Liquid Glass"
    };

    private RecyclerListView listView;
    private ListAdapter listAdapter;
    private ThemePreviewView previewView;

    private int rowCount;
    private int previewRow;
    private int previewSpacerRow;

    private int m3HeaderRow;
    private int customPresetRow;
    private int darkModeRow;
    private int designRow, settingsLayoutRow, systemColorRow;
    private int m3EnableRow;
    private int m3VariantRow;
    private int m3ContrastRow;
    private int m3SeedRow;
    private int transparencyRow;
    private int elementColorsRow;
    private int monochromeIconsRow;
    private int themedIconRow;
    private int m3SpacerRow;

    private int shapeHeaderRow;
    private int yougramGridRow;
    private int yougramSnowRow;
    private int snowEverywhereRow;
    private int avatarShapeRow;
    private int avatarRadiusRow;
    private int bubbleRadiusRow;
    private int cardRadiusRow;
    private int cardMarginRow;
    private int shapeSpacerRow;

    private int pixelHeaderRow;
    private int pixelHapticRow;
    private int pixelHapticTestRow;
    private int pixelSoundsRow;
    private int pixelSoundVolRow;
    private int pixelMotionRow;
    private int pixelMotionSpeedRow;
    private int pixelSpacerRow;

    private int foldersHeaderRow;
    private int folderViewModeRow;
    private int folderStrokeRow;
    private int folderHideUnreadRow;
    private int hideAllChatsRow;
    private int foldersBottomRow;
    private int foldersSpacerRow;

    private int chatsHeaderRow;
    private int hideBubbleTailRow;
    private int timeWithSecondsRow;
    private int onlineStatusRow;
    private int dontRoundNumbersRow;
    private int chatsSpacerRow;

    private int uiTweaksHeaderRow;
    private int centerTitleRow;
    private int hideFabRow;
    private int hideSearchRow;
    private int downloadBadgeRow;
    private int tabViewModeRow;
    private int tabStrokeRow;
    private int hideUnreadRow;
    private int bottomBarRow;
    private int threeDotsMenuRow;
    private int resetPresetRow;
    private int resetThemeColorsRow;
    private int endSpacerRow;

    @Override
    public boolean onFragmentCreate() {
        super.onFragmentCreate();
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.didSetNewTheme);
        updateRows();
        return true;
    }

    @Override
    public void onFragmentDestroy() {
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.didSetNewTheme);
        super.onFragmentDestroy();
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.didSetNewTheme) {
            AndroidUtilities.runOnUIThread(this::syncThemeUi);
        }
    }

    private void updateRows() {
        rowCount = 0;
        previewRow = rowCount++;
        previewSpacerRow = rowCount++;

        m3HeaderRow = rowCount++;
        customPresetRow = rowCount++;
        darkModeRow = rowCount++;
        designRow = rowCount++;
        settingsLayoutRow = rowCount++;
        m3EnableRow = PixelGramConfig.fullMaterialDesign ? -1 : rowCount++;
        m3VariantRow = rowCount++;
        m3ContrastRow = rowCount++;
        m3SeedRow = rowCount++;
        systemColorRow = android.os.Build.VERSION.SDK_INT >= 31 ? rowCount++ : -1;
        transparencyRow = PixelGramConfig.fullMaterialDesign ? -1 : rowCount++;
        elementColorsRow = rowCount++;
        monochromeIconsRow = PixelGramConfig.fullMaterialDesign ? -1 : rowCount++;
        themedIconRow = rowCount++;
        m3SpacerRow = rowCount++;

        shapeHeaderRow = rowCount++;
        yougramGridRow = rowCount++;
        yougramSnowRow = rowCount++;
        snowEverywhereRow = rowCount++;
        avatarShapeRow = rowCount++;
        avatarRadiusRow = rowCount++;
        bubbleRadiusRow = PixelGramConfig.fullMaterialDesign ? -1 : rowCount++;
        cardRadiusRow = PixelGramConfig.fullMaterialDesign ? -1 : rowCount++;
        cardMarginRow = rowCount++;
        shapeSpacerRow = rowCount++;

        pixelHeaderRow = rowCount++;
        pixelHapticRow = rowCount++;
        pixelHapticTestRow = rowCount++;
        pixelSoundsRow = rowCount++;
        pixelSoundVolRow = rowCount++;
        pixelMotionRow = rowCount++;
        pixelMotionSpeedRow = rowCount++;
        pixelSpacerRow = rowCount++;

        foldersHeaderRow = rowCount++;
        folderViewModeRow = rowCount++;
        folderStrokeRow = rowCount++;
        folderHideUnreadRow = rowCount++;
        hideAllChatsRow = rowCount++;
        foldersBottomRow = rowCount++;
        foldersSpacerRow = rowCount++;

        chatsHeaderRow = rowCount++;
        hideBubbleTailRow = PixelGramConfig.fullMaterialDesign ? -1 : rowCount++;
        timeWithSecondsRow = rowCount++;
        onlineStatusRow = rowCount++;
        dontRoundNumbersRow = rowCount++;
        chatsSpacerRow = rowCount++;

        uiTweaksHeaderRow = rowCount++;
        centerTitleRow = rowCount++;
        hideFabRow = rowCount++;
        hideSearchRow = rowCount++;
        downloadBadgeRow = rowCount++;
        tabViewModeRow = rowCount++;
        tabStrokeRow = rowCount++;
        hideUnreadRow = rowCount++;
        bottomBarRow = rowCount++;
        threeDotsMenuRow = rowCount++;
        resetPresetRow = rowCount++;
        resetThemeColorsRow = rowCount++;
        endSpacerRow = rowCount++;
    }

    @Override
    public View createView(Context context) {
        boolean ru = PixelGramUiHelper.isRu();
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(ru ? "Кастом" : "Custom");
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
        listView.setLayoutManager(new LinearLayoutManager(context, LinearLayoutManager.VERTICAL, false));
        listAdapter = new ListAdapter(context);
        listView.setAdapter(listAdapter);
        ((FrameLayout) fragmentView).addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        listView.setOnItemClickListener((view, position) -> onRowClick(view, position));
        listView.setOnItemLongClickListener((view, position) -> {
            showCustomSettingInfo(position);
            return true;
        });
        return fragmentView;
    }

    private void showCustomSettingInfo(int position) {
        android.app.Activity act = getParentActivity();
        if (act == null || act.isFinishing()) return;
        boolean ru = PixelGramUiHelper.isRu();
        String title = null;
        String desc = null;
        if (position == customPresetRow) {
            title = ru ? "Пресет кастома" : "Custom preset";
            desc = ru ? "Независимые профили оформления (по умолчанию «Свой»). В каждом пресете можно свободно менять любые цвета, формы, фон, снежинки и панели — при переключении все ваши правки автоматически сохраняются."
                    : "Independent customization profiles (defaults to Custom). Every preset remembers its own colors, shapes, background, snowfall, and bar tweaks when you switch.";
        } else if (position == darkModeRow) {
            title = ru ? "Тёмный режим" : "Dark Mode";
            desc = ru ? "Переключает светлую и тёмную тему оформления приложения (отключая системное авто-переключение)." : "Toggles light and dark theme.";
        } else if (position == settingsLayoutRow) {
            title = ru ? "Вид настроек" : "Settings layout";
            desc = ru ? "Меняет главную вкладку настроек Telegram. Выберите обычный список или карточки PixelGram." : "Choose the standard list or PixelGram cards for the main Telegram Settings tab.";
        } else if (position == designRow) {
            title = ru ? "Дизайн" : "Design";
            desc = ru ? "Обычный дизайн сохраняет эффекты Telegram. Полный Material Design использует однотонный фон, скруглённые сообщения и непрозрачные панели без стекла. При возврате восстановятся прежние настройки."
                    : "Regular design keeps Telegram effects. Full Material Design uses solid surfaces, rounded bubbles and opaque panels. Switching back restores your layout.";
        } else if (position == systemColorRow) {
            title = ru ? "Системный цвет" : "System color";
            desc = ru ? "Берёт акцент из настроек цвета Android. Выключите, чтобы вернуть сохранённый HEX. Выбор нового цвета вручную отключает синхронизацию."
                    : "Uses the Android accent. Turn off to restore your saved HEX. Choosing a new color manually turns off sync.";
        } else if (position == m3EnableRow) {
            title = ru ? "Палитра Material You" : "Material You Palette";
            desc = ru ? "Включает адаптивную генерацию цветов интерфейса и пузырей сообщений на основе выбранного акцента." : "Enables Material You dynamic palette.";
        } else if (position == m3VariantRow) {
            title = ru ? "Темы" : "Themes";
            desc = ru ? "Стиль расчёта цветовых ролей: TonalSpot, Expressive, Vibrant, Monochrome, OLED (чистый чёрный) и другие." : "Selects M3 tonal palette style.";
        } else if (position == m3ContrastRow) {
            title = ru ? "Контрастность M3" : "M3 Contrast";
            desc = ru ? "Регулирует контраст между фоном, карточками и текстом." : "Adjusts contrast level.";
        } else if (position == m3SeedRow) {
            title = ru ? "Акцент" : "Accent";
            desc = ru ? "Выбор базового цвета акцента из палитры или по HEX-коду, от которого строятся кнопки, иконки и пузыри." : "Pick base accent color.";
        } else if (position == transparencyRow) {
            title = ru ? "Прозрачность карточек" : "Transparency";
            desc = ru ? "Настраивает полупрозрачность карточек и элементов интерфейса." : "Adjusts card translucency.";
        } else if (position == elementColorsRow) {
            title = ru ? "Цвета кнопок и элементов" : "Button & Element Colors";
            desc = ru ? "Ручная настройка цветов шапки, карточек, входящих/исходящих пузырей и текста." : "Customize individual element colors.";
        } else if (position == monochromeIconsRow) {
            title = ru ? "Однотон интерфейса" : "Monochrome UI Icons";
            desc = ru ? "Окрашивает все значки разделов в Настройках Telegram в единый тон текущей темы вместо разноцветных иконок." : "Tints all settings icons in a single theme tone.";
        } else if (position == themedIconRow) {
            title = ru ? "Иконка под тему" : "Themed app icon";
            desc = ru ? "Подстраивает цвет иконки PixelGram на рабочем столе под выбранный цвет акцента и тему." : "Adapts launcher icon colors to the current theme.";
        } else if (position == yougramGridRow) {
            title = ru ? "Фон чата" : "Chat Background";
            desc = ru ? "Выбор фона переписки: стандартный, сетка, градиент темы, однотон, точки, диагональ, волны, своя картинка или узор из окружностей. Снежинки можно включить поверх любого фона." : "Choose a background and optionally add falling snow behind messages.";
        } else if (position == yougramSnowRow) {
            title = ru ? "Снежинки в шапке и историях" : "Snowfall in headers & stories";
            desc = ru ? "Рисует анимированные снежинки в шапке списка чатов и настроек." : "Shows animated snowflakes in headers.";
        } else if (position == snowEverywhereRow) {
            title = ru ? "Снежинки везде" : "Snowfall everywhere";
            desc = ru ? "Включает падающий снег поверх всех экранов приложения." : "Shows falling snow over the entire app.";
        } else if (position == avatarShapeRow) {
            title = ru ? "Форма аватаров" : "Avatar Shape";
            desc = ru ? "Меняет форму аватарок: круг, квадрат, печенье, подсолнух, клевер, шестиугольник или свой радиус." : "Changes avatar shape across the app.";
        } else if (position == avatarRadiusRow) {
            title = ru ? "Скругление аватаров" : "Avatar Radius";
            desc = ru ? "Задаёт радиус скругления углов аватарок в режиме «Свой радиус»." : "Custom corner radius for avatars.";
        } else if (position == bubbleRadiusRow) {
            title = ru ? "Скругление пузырей" : "Bubble Radius";
            desc = ru ? "Регулирует скругление углов пузырей сообщений в чатах." : "Corner radius for message bubbles.";
        } else if (position == cardRadiusRow) {
            title = ru ? "Скругление карточек" : "Card Radius";
            desc = ru ? "Регулирует скругление углов карточек в настройках PixelGram." : "Corner radius for settings cards.";
        } else if (position == cardMarginRow) {
            title = ru ? "Отступы карточек" : "Card Margins";
            desc = ru ? "Регулирует боковые отступы карточек от краёв экрана." : "Horizontal margins for settings cards.";
        } else if (position == pixelHapticRow || position == pixelHapticTestRow) {
            title = ru ? "Вибрация" : "Vibration";
            desc = ru ? "Настраивает силу тактильного отклика при нажатиях и позволяет протестировать вибрацию." : "Configures and tests haptic feedback.";
        } else if (position == pixelSoundsRow || position == pixelSoundVolRow) {
            title = ru ? "Звуки интерфейса" : "UI Sounds";
            desc = ru ? "Включает мягкие звуки нажатий в PixelGram и регулирует их громкость." : "Controls UI sound effects and volume.";
        } else if (position == pixelMotionRow || position == pixelMotionSpeedRow) {
            title = ru ? "Пружинные анимации" : "Spring Motion";
            desc = ru ? "Добавляет плавные пружинные анимации нажатий и регулирует их скорость." : "Configures spring animations and speed.";
        } else if (position == hideBubbleTailRow) {
            title = ru ? "Убрать хвостик пузыря сообщения" : "Hide message bubble tail";
            desc = ru ? "Убирает нижний треугольный хвостик у пузырей сообщений, делая углы симметричными." : "Removes the corner tail from message bubbles.";
        } else if (position == timeWithSecondsRow) {
            title = ru ? "Время с секундами" : "Show time with seconds";
            desc = ru ? "Добавляет секунды ко времени сообщений в чатах." : "Appends seconds to message timestamps.";
        } else if (position == centerTitleRow) {
            title = ru ? "Заголовок по центру" : "Center header title";
            desc = ru ? "Выравнивает заголовок верхней панели по центру экрана." : "Centers the ActionBar title horizontally.";
        } else if (position == hideFabRow) {
            title = ru ? "Скрыть плавающую кнопку" : "Hide floating button";
            desc = ru ? "Скрывает круглую кнопку нового сообщения/истории на экране чатов." : "Hides the floating action button in chat list.";
        } else if (position == hideSearchRow) {
            title = ru ? "Скрыть панель поиска" : "Hide search bar";
            desc = ru ? "Скрывает верхнюю строку поиска в списке чатов." : "Hides the top search bar in chat list.";
        } else if (position == downloadBadgeRow) {
            title = ru ? "Показывать значок загрузки" : "Show download badge";
            desc = ru ? "Всегда показывает значок загрузок на верхней панели списка чатов." : "Always shows the downloads button in chat list.";
        } else if (position == folderViewModeRow) {
            title = ru ? "Показывать на папках" : "Folder tabs display";
            desc = ru ? "Переключает отображение вкладок папок: значки и названия, только значки или только названия." : "Switches folder tabs between icons+labels, icons only, or labels only.";
        } else if (position == folderStrokeRow) {
            title = ru ? "Обводка индикатора папок" : "Folder indicator outline";
            desc = ru ? "Добавляет контурную обводку вокруг активной вкладки папки." : "Adds an outline around the active folder tab.";
        } else if (position == folderHideUnreadRow) {
            title = ru ? "Скрыть непрочитанные в папках" : "Hide unread count on folders";
            desc = ru ? "Скрывает счётчики непрочитанных сообщений только на вкладках папок." : "Hides unread badges on folder tabs only.";
        } else if (position == hideAllChatsRow) {
            title = ru ? "Скрыть вкладку «Все чаты»" : "Hide \"All Chats\" tab";
            desc = ru ? "Убирает вкладку «Все» из панели папок (при наличии хотя бы одной другой папки)." : "Hides the All Chats folder tab.";
        } else if (position == tabViewModeRow) {
            title = ru ? "Вид вкладок" : "Tab style";
            desc = ru ? "Переключает отображение нижней панели навигации: значки и названия, только значки или только названия." : "Switches bottom navigation tabs between icons+labels, icons only, or labels only.";
        } else if (position == tabStrokeRow) {
            title = ru ? "Обводка индикатора вкладок" : "Tab indicator outline";
            desc = ru ? "Добавляет контурную обводку вокруг активной вкладки нижней панели." : "Adds an outline around the active bottom tab.";
        } else if (position == hideUnreadRow) {
            title = ru ? "Скрыть количество непрочитанных" : "Hide unread count";
            desc = ru ? "Скрывает счётчики непрочитанных сообщений на чатах и вкладках." : "Hides unread message counters.";
        } else if (position == foldersBottomRow) {
            title = ru ? "Переместить папки вниз" : "Move folders to bottom";
            desc = ru ? "Переносит панель папок чатов в нижнюю часть экрана." : "Moves chat folders bar to the bottom.";
        } else if (position == onlineStatusRow) {
            title = ru ? "Онлайн-статус в чатах" : "Show online dot in chat list";
            desc = ru ? "Показывает зелёный индикатор «в сети» на аватарках в списке чатов." : "Shows green online dot on avatars in chat list.";
        } else if (position == dontRoundNumbersRow) {
            title = ru ? "Не округлять числа" : "Do not round numbers";
            desc = ru ? "Показывает точные числа просмотров и подписчиков вместо сокращений 1.2K / 3.4M." : "Shows exact numbers instead of 1.2K / 3.4M.";
        } else if (position == bottomBarRow) {
            title = ru ? "Настройки нижней панели" : "Bottom bar settings";
            desc = ru ? "Позволяет скрыть лишние вкладки («Контакты», «Звонки», «Настройки», «Профиль») в нижней панели." : "Choose which tabs to show in the bottom bar.";
        } else if (position == threeDotsMenuRow) {
            title = ru ? "Меню трёх точек (чаты)" : "Chats 3-dot menu";
            desc = ru ? "Позволяет выбрать, какие пункты будут показаны в меню трёх точек на экране чатов." : "Customize items shown in the chats 3-dot menu.";
        }
        if (title == null) return;
        PixelHaptics.tick(listView);

        android.widget.LinearLayout wrap = new android.widget.LinearLayout(act);
        wrap.setOrientation(android.widget.LinearLayout.VERTICAL);
        wrap.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(8), AndroidUtilities.dp(20), AndroidUtilities.dp(4));

        View previewGraphic = new CustomSettingPreviewView(act, position, ru);
        wrap.addView(previewGraphic, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 152, 0, 0, 0, 12));

        android.widget.TextView msgTv = new android.widget.TextView(act);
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

    private final class CustomSettingPreviewView extends View {
        private final int pos;
        private final boolean ru;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        CustomSettingPreviewView(Context context, int pos, boolean ru) {
            super(context);
            this.pos = pos;
            this.ru = ru;
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            super.onDraw(canvas);
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;
            M3SchemeGenerator.Roles r = PixelGramUiHelper.getRoles();
            float gap = AndroidUtilities.dp(10);
            float cardW = (w - gap) / 2f;
            float rad = AndroidUtilities.dp(14);

            drawHalf(canvas, 0, 0, cardW, h, rad, false, r);
            drawHalf(canvas, cardW + gap, 0, w, h, rad, true, r);

            textPaint.setColor(r.primary);
            textPaint.setTextSize(AndroidUtilities.dp(14));
            textPaint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText("→", w / 2f, h / 2f + AndroidUtilities.dp(5), textPaint);
            textPaint.setTextAlign(Paint.Align.LEFT);
        }

        private void drawHalf(Canvas c, float l, float t, float rgt, float btm, float rad, boolean after, M3SchemeGenerator.Roles r) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(r.surfaceContainerHigh);
            rect.set(l, t, rgt, btm);
            c.drawRoundRect(rect, rad, rad, paint);

            textPaint.setColor(after ? r.primary : r.onSurfaceVariant);
            textPaint.setTextSize(AndroidUtilities.dp(10));
            textPaint.setTextAlign(Paint.Align.CENTER);
            c.drawText(after ? (ru ? "После" : "After") : (ru ? "До" : "Before"), (l + rgt) / 2f, t + AndroidUtilities.dp(16), textPaint);
            textPaint.setTextAlign(Paint.Align.LEFT);

            float bodyL = l + AndroidUtilities.dp(10);
            float bodyR = rgt - AndroidUtilities.dp(10);
            float bodyTop = t + AndroidUtilities.dp(24);
            float bodyBtm = btm - AndroidUtilities.dp(10);
            float midX = (bodyL + bodyR) / 2f;
            float midY = (bodyTop + bodyBtm) / 2f;

            if (pos == customPresetRow) {
                // Before: neutral lavender preset; After: distinct preset palette with rounded header & pill
                paint.setColor(after ? 0xFF0E1B2A : r.surfaceContainerLowest);
                rect.set(bodyL, bodyTop + AndroidUtilities.dp(2), bodyR, bodyBtm - AndroidUtilities.dp(2));
                c.drawRoundRect(rect, AndroidUtilities.dp(after ? 14 : 8), AndroidUtilities.dp(after ? 14 : 8), paint);
                int[] dots = after ? new int[]{0xFF8CCBF7, 0xFF1D3B56, 0xFFC2E7FF} : new int[]{0xFF917BBD, 0xFF4F378B, 0xFFEADDFF};
                for (int i = 0; i < 3; i++) {
                    paint.setColor(dots[i]);
                    c.drawCircle(bodyL + AndroidUtilities.dp(16 + i * 16), bodyTop + AndroidUtilities.dp(18), AndroidUtilities.dp(6), paint);
                }
                paint.setColor(after ? 0xFF8CCBF7 : 0xFF917BBD);
                c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(8), bodyTop + AndroidUtilities.dp(34), bodyR - AndroidUtilities.dp(8), bodyTop + AndroidUtilities.dp(56)), AndroidUtilities.dp(after ? 11 : 6), AndroidUtilities.dp(after ? 11 : 6), paint);
                paint.setColor(after ? 0xFF1E3246 : r.surfaceContainerHigh);
                c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(16), bodyTop + AndroidUtilities.dp(64), bodyR - AndroidUtilities.dp(8), bodyBtm - AndroidUtilities.dp(8)), AndroidUtilities.dp(after ? 10 : 6), AndroidUtilities.dp(after ? 10 : 6), paint);
            } else if (pos == designRow) {
                // Before: Regular translucent glass over subtle pattern; After: Full Material opaque solid surfaces + rounded bubbles
                paint.setColor(r.surfaceContainerLowest);
                rect.set(bodyL, bodyTop + AndroidUtilities.dp(2), bodyR, bodyBtm - AndroidUtilities.dp(2));
                c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                if (!after) {
                    paint.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(r.primary, 40));
                    c.drawCircle(bodyL + AndroidUtilities.dp(14), bodyTop + AndroidUtilities.dp(22), AndroidUtilities.dp(10), paint);
                    c.drawCircle(bodyR - AndroidUtilities.dp(14), bodyBtm - AndroidUtilities.dp(18), AndroidUtilities.dp(12), paint);
                    paint.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(r.surfaceContainerHigh, 175));
                } else {
                    paint.setColor(r.surfaceContainerHigh);
                }
                c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(6), bodyTop + AndroidUtilities.dp(10), bodyR - AndroidUtilities.dp(6), bodyTop + AndroidUtilities.dp(34)), AndroidUtilities.dp(after ? 12 : 6), AndroidUtilities.dp(after ? 12 : 6), paint);
                paint.setColor(after ? r.primary : androidx.core.graphics.ColorUtils.setAlphaComponent(r.primary, 200));
                c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(20), bodyTop + AndroidUtilities.dp(46), bodyR - AndroidUtilities.dp(6), bodyBtm - AndroidUtilities.dp(10)), AndroidUtilities.dp(after ? 14 : 7), AndroidUtilities.dp(after ? 14 : 7), paint);
                if (!after) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(AndroidUtilities.dp(1));
                    paint.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(r.onSurface, 60));
                    c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(6), bodyTop + AndroidUtilities.dp(10), bodyR - AndroidUtilities.dp(6), bodyTop + AndroidUtilities.dp(34)), AndroidUtilities.dp(6), AndroidUtilities.dp(6), paint);
                    paint.setStyle(Paint.Style.FILL);
                }
            } else if (pos == settingsLayoutRow) {
                // Before: classic flat Telegram list with thin dividers; After: grouped rounded PixelGram cards
                if (!after) {
                    paint.setColor(r.surfaceContainerLowest);
                    rect.set(bodyL, bodyTop + AndroidUtilities.dp(4), bodyR, bodyBtm - AndroidUtilities.dp(4));
                    c.drawRoundRect(rect, AndroidUtilities.dp(4), AndroidUtilities.dp(4), paint);
                    for (int i = 0; i < 3; i++) {
                        float ry = bodyTop + AndroidUtilities.dp(18 + i * 24);
                        paint.setColor(r.primary);
                        c.drawCircle(bodyL + AndroidUtilities.dp(14), ry, AndroidUtilities.dp(5), paint);
                        paint.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(r.onSurface, 120));
                        c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(26), ry - AndroidUtilities.dp(3), bodyR - AndroidUtilities.dp(12), ry + AndroidUtilities.dp(3)), AndroidUtilities.dp(2), AndroidUtilities.dp(2), paint);
                        if (i < 2) {
                            paint.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(r.outlineVariant, 110));
                            c.drawRect(bodyL + AndroidUtilities.dp(26), ry + AndroidUtilities.dp(11), bodyR - AndroidUtilities.dp(6), ry + AndroidUtilities.dp(12), paint);
                        }
                    }
                } else {
                    for (int i = 0; i < 3; i++) {
                        float top = bodyTop + AndroidUtilities.dp(6 + i * 26);
                        paint.setColor(r.surfaceContainerLowest);
                        float crTop = (i == 0) ? AndroidUtilities.dp(12) : AndroidUtilities.dp(4);
                        float crBtm = (i == 2) ? AndroidUtilities.dp(12) : AndroidUtilities.dp(4);
                        android.graphics.Path cardPath = new android.graphics.Path();
                        float[] radii = {crTop, crTop, crTop, crTop, crBtm, crBtm, crBtm, crBtm};
                        cardPath.addRoundRect(new RectF(bodyL + AndroidUtilities.dp(3), top, bodyR - AndroidUtilities.dp(3), top + AndroidUtilities.dp(22)), radii, android.graphics.Path.Direction.CW);
                        c.drawPath(cardPath, paint);
                        paint.setColor(r.primary);
                        c.drawCircle(bodyL + AndroidUtilities.dp(16), top + AndroidUtilities.dp(11), AndroidUtilities.dp(5), paint);
                        paint.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(r.onSurface, 130));
                        c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(28), top + AndroidUtilities.dp(8), bodyR - AndroidUtilities.dp(14), top + AndroidUtilities.dp(14)), AndroidUtilities.dp(3), AndroidUtilities.dp(3), paint);
                    }
                }
            } else if (pos == systemColorRow) {
                // Before: manual HEX badge; After: Android wallpaper palette dot driving UI color
                int sysAccent = after ? 0xFF34A853 : 0xFF917BBD;
                paint.setColor(r.surfaceContainerLowest);
                rect.set(bodyL, bodyTop + AndroidUtilities.dp(4), bodyR, bodyBtm - AndroidUtilities.dp(4));
                c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                paint.setColor(sysAccent);
                c.drawCircle(midX, bodyTop + AndroidUtilities.dp(28), AndroidUtilities.dp(14), paint);
                if (after) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(AndroidUtilities.dp(2));
                    paint.setColor(0xFFA8DAB5);
                    c.drawCircle(midX, bodyTop + AndroidUtilities.dp(28), AndroidUtilities.dp(18), paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                paint.setColor(sysAccent);
                c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(12), bodyBtm - AndroidUtilities.dp(28), bodyR - AndroidUtilities.dp(12), bodyBtm - AndroidUtilities.dp(12)), AndroidUtilities.dp(8), AndroidUtilities.dp(8), paint);
                textPaint.setColor(0xFFFFFFFF);
                textPaint.setTextSize(AndroidUtilities.dp(8.5f));
                textPaint.setTextAlign(Paint.Align.CENTER);
                c.drawText(after ? "Android" : "#917BBD", midX, bodyBtm - AndroidUtilities.dp(17), textPaint);
                textPaint.setTextAlign(Paint.Align.LEFT);
            } else if (pos == themedIconRow) {
                float sz = AndroidUtilities.dp(24);
                paint.setColor(after ? r.primaryContainer : 0xFF2AABEE);
                rect.set(midX - sz, midY - sz - AndroidUtilities.dp(4), midX + sz, midY + sz - AndroidUtilities.dp(4));
                c.drawRoundRect(rect, AndroidUtilities.dp(13), AndroidUtilities.dp(13), paint);
                // Paper plane icon inside
                android.graphics.Path plane = new android.graphics.Path();
                float cx = rect.centerX(), cy = rect.centerY();
                plane.moveTo(cx - AndroidUtilities.dp(11), cy);
                plane.lineTo(cx + AndroidUtilities.dp(11), cy - AndroidUtilities.dp(9));
                plane.lineTo(cx + AndroidUtilities.dp(6), cy + AndroidUtilities.dp(10));
                plane.lineTo(cx - AndroidUtilities.dp(1), cy + AndroidUtilities.dp(3));
                plane.close();
                paint.setColor(after ? r.primary : 0xFFFFFFFF);
                c.drawPath(plane, paint);
                textPaint.setColor(after ? r.primary : r.onSurfaceVariant);
                textPaint.setTextSize(AndroidUtilities.dp(9.5f));
                textPaint.setTextAlign(Paint.Align.CENTER);
                c.drawText(after ? (ru ? "Под тему (Вкл)" : "Themed (On)") : (ru ? "Сток (Выкл)" : "Stock (Off)"), midX, btm - AndroidUtilities.dp(6), textPaint);
                textPaint.setTextAlign(Paint.Align.LEFT);
            } else if (pos == threeDotsMenuRow) {
                paint.setColor(r.surfaceContainerLowest);
                rect.set(bodyL + AndroidUtilities.dp(8), bodyTop + AndroidUtilities.dp(2), bodyR - AndroidUtilities.dp(4), bodyBtm - AndroidUtilities.dp(2));
                c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                String[] items = after
                        ? (ru ? new String[]{"✓ Призрак", "✓ Прокси"} : new String[]{"✓ Ghost", "✓ Proxy"})
                        : (ru ? new String[]{"• Тема", "• Контакты", "• Звонки", "• Призрак"} : new String[]{"• Theme", "• Contacts", "• Calls", "• Ghost"});
                textPaint.setTextSize(AndroidUtilities.dp(9.5f));
                for (int i = 0; i < items.length; i++) {
                    textPaint.setColor(after ? r.primary : r.onSurface);
                    c.drawText(items[i], rect.left + AndroidUtilities.dp(8), rect.top + AndroidUtilities.dp(16 + i * 16), textPaint);
                }
            } else if (pos == downloadBadgeRow) {
                paint.setColor(r.primaryContainer);
                rect.set(bodyL, bodyTop + AndroidUtilities.dp(4), bodyR, bodyTop + AndroidUtilities.dp(34));
                c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                textPaint.setColor(r.onPrimaryContainer);
                textPaint.setTextSize(AndroidUtilities.dp(10));
                c.drawText(ru ? "Чаты" : "Chats", rect.left + AndroidUtilities.dp(10), rect.centerY() + AndroidUtilities.dp(3.5f), textPaint);
                if (after) {
                    paint.setColor(r.primary);
                    c.drawCircle(rect.right - AndroidUtilities.dp(26), rect.centerY(), AndroidUtilities.dp(8), paint);
                    textPaint.setColor(r.onPrimary);
                    textPaint.setTextAlign(Paint.Align.CENTER);
                    c.drawText("↓", rect.right - AndroidUtilities.dp(26), rect.centerY() + AndroidUtilities.dp(3.5f), textPaint);
                    textPaint.setTextAlign(Paint.Align.LEFT);
                }
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(AndroidUtilities.dp(1.5f));
                paint.setColor(r.onPrimaryContainer);
                float mx = rect.right - AndroidUtilities.dp(11), my = rect.centerY() - AndroidUtilities.dp(1.5f);
                c.drawCircle(mx, my, AndroidUtilities.dp(3.5f), paint);
                c.drawLine(mx + AndroidUtilities.dp(2.5f), my + AndroidUtilities.dp(2.5f), mx + AndroidUtilities.dp(5.5f), my + AndroidUtilities.dp(5.5f), paint);
                paint.setStyle(Paint.Style.FILL);
            } else if (pos == hideSearchRow) {
                if (!after) {
                    paint.setColor(r.surfaceContainerLowest);
                    rect.set(bodyL, bodyTop + AndroidUtilities.dp(2), bodyR, bodyTop + AndroidUtilities.dp(24));
                    c.drawRoundRect(rect, AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                    textPaint.setColor(r.onSurfaceVariant);
                    textPaint.setTextSize(AndroidUtilities.dp(9.5f));
                    c.drawText(ru ? "🔍 Поиск..." : "🔍 Search...", rect.left + AndroidUtilities.dp(8), rect.centerY() + AndroidUtilities.dp(3.5f), textPaint);
                }
                paint.setColor(r.surfaceContainerLowest);
                float y1 = after ? bodyTop + AndroidUtilities.dp(4) : bodyTop + AndroidUtilities.dp(30);
                c.drawRoundRect(new RectF(bodyL, y1, bodyR, y1 + AndroidUtilities.dp(22)), AndroidUtilities.dp(7), AndroidUtilities.dp(7), paint);
                c.drawRoundRect(new RectF(bodyL, y1 + AndroidUtilities.dp(26), bodyR, y1 + AndroidUtilities.dp(48)), AndroidUtilities.dp(7), AndroidUtilities.dp(7), paint);
            } else if (pos == onlineStatusRow || pos == hideUnreadRow) {
                paint.setColor(r.surfaceContainerLowest);
                rect.set(bodyL, midY - AndroidUtilities.dp(20), bodyR, midY + AndroidUtilities.dp(20));
                c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                float ax = bodyL + AndroidUtilities.dp(18);
                paint.setColor(r.primaryContainer);
                c.drawCircle(ax, midY, AndroidUtilities.dp(12), paint);
                if (pos == onlineStatusRow && after) {
                    paint.setColor(0xFF4CAF50);
                    c.drawCircle(ax + AndroidUtilities.dp(9), midY + AndroidUtilities.dp(9), AndroidUtilities.dp(4), paint);
                }
                textPaint.setColor(r.onSurface);
                textPaint.setTextSize(AndroidUtilities.dp(10.5f));
                c.drawText(ru ? "Влад" : "Alex", ax + AndroidUtilities.dp(17), midY + AndroidUtilities.dp(4), textPaint);
                if (pos == hideUnreadRow && !after) {
                    paint.setColor(r.primary);
                    c.drawCircle(bodyR - AndroidUtilities.dp(14), midY, AndroidUtilities.dp(9), paint);
                    textPaint.setColor(r.onPrimary);
                    textPaint.setTextSize(AndroidUtilities.dp(8.5f));
                    textPaint.setTextAlign(Paint.Align.CENTER);
                    c.drawText("12", bodyR - AndroidUtilities.dp(14), midY + AndroidUtilities.dp(3), textPaint);
                    textPaint.setTextAlign(Paint.Align.LEFT);
                }
            } else if (pos == tabViewModeRow || pos == tabStrokeRow || pos == bottomBarRow || pos == foldersBottomRow) {
                paint.setColor(r.surfaceContainerLowest);
                float barY = (pos == foldersBottomRow && !after) ? bodyTop + AndroidUtilities.dp(6) : bodyBtm - AndroidUtilities.dp(34);
                rect.set(bodyL, barY, bodyR, barY + AndroidUtilities.dp(30));
                c.drawRoundRect(rect, AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                int cnt = (pos == bottomBarRow && after) ? 2 : 3;
                float seg = (rect.width() - AndroidUtilities.dp(8)) / cnt;
                for (int i = 0; i < cnt; i++) {
                    RectF pill = new RectF(rect.left + AndroidUtilities.dp(4) + i * seg, rect.top + AndroidUtilities.dp(4), rect.left + AndroidUtilities.dp(4) + (i + 1) * seg, rect.bottom - AndroidUtilities.dp(4));
                    if (i == 0) {
                        paint.setColor(r.secondaryContainer);
                        c.drawRoundRect(pill, AndroidUtilities.dp(8), AndroidUtilities.dp(8), paint);
                        if (pos == tabStrokeRow && after) {
                            paint.setStyle(Paint.Style.STROKE);
                            paint.setStrokeWidth(AndroidUtilities.dp(1.5f));
                            paint.setColor(r.primary);
                            c.drawRoundRect(pill, AndroidUtilities.dp(8), AndroidUtilities.dp(8), paint);
                            paint.setStyle(Paint.Style.FILL);
                        }
                    }
                    textPaint.setColor(i == 0 ? r.primary : r.onSurfaceVariant);
                    textPaint.setTextSize(AndroidUtilities.dp(pos == tabViewModeRow && !after ? 7.5f : 9.5f));
                    textPaint.setTextAlign(Paint.Align.CENTER);
                    String lbl;
                    if (pos == foldersBottomRow) {
                        lbl = i == 0 ? (ru ? "Все" : "All") : (i == 1 ? (ru ? "Личн" : "Priv") : (ru ? "Кан" : "Ch"));
                    } else if (pos == tabViewModeRow && !after) {
                        lbl = i == 0 ? (ru ? "💬Чат" : "💬Chat") : (i == 1 ? (ru ? "👤Кон" : "👤Con") : "⚙️");
                    } else {
                        lbl = i == 0 ? "💬" : (i == 1 ? "👤" : "⚙️");
                    }
                    c.drawText(lbl, pill.centerX(), pill.centerY() + AndroidUtilities.dp(3.5f), textPaint);
                }
                textPaint.setTextAlign(Paint.Align.LEFT);
            } else if (pos == darkModeRow) {
                paint.setColor(after ? 0xFF141218 : 0xFFF5F5F7);
                rect.set(bodyL, bodyTop + AndroidUtilities.dp(4), bodyR, bodyBtm - AndroidUtilities.dp(4));
                c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                paint.setColor(after ? 0xFF2B2930 : 0xFFFFFFFF);
                c.drawRoundRect(new RectF(rect.left + AndroidUtilities.dp(8), rect.top + AndroidUtilities.dp(10), rect.right - AndroidUtilities.dp(8), rect.top + AndroidUtilities.dp(34)), AndroidUtilities.dp(8), AndroidUtilities.dp(8), paint);
                paint.setColor(after ? 0xFFD0BCFF : 0xFF2196F3);
                c.drawRoundRect(new RectF(rect.left + AndroidUtilities.dp(16), rect.bottom - AndroidUtilities.dp(24), rect.right - AndroidUtilities.dp(8), rect.bottom - AndroidUtilities.dp(8)), AndroidUtilities.dp(7), AndroidUtilities.dp(7), paint);
            } else if (pos == transparencyRow) {
                // Solid opaque card vs translucent glass showing background pattern underneath
                paint.setColor(r.surfaceContainerLowest);
                rect.set(bodyL, bodyTop + AndroidUtilities.dp(4), bodyR, bodyBtm - AndroidUtilities.dp(4));
                c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                paint.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(r.primary, 150));
                c.drawCircle(bodyL + AndroidUtilities.dp(22), midY - AndroidUtilities.dp(8), AndroidUtilities.dp(14), paint);
                paint.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(r.tertiary, 150));
                c.drawCircle(bodyR - AndroidUtilities.dp(22), midY + AndroidUtilities.dp(12), AndroidUtilities.dp(14), paint);
                paint.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(r.surfaceContainerHigh, after ? 150 : 255));
                c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(6), bodyTop + AndroidUtilities.dp(18), bodyR - AndroidUtilities.dp(6), bodyBtm - AndroidUtilities.dp(18)), AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(AndroidUtilities.dp(1));
                paint.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(r.onSurface, after ? 110 : 40));
                c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(6), bodyTop + AndroidUtilities.dp(18), bodyR - AndroidUtilities.dp(6), bodyBtm - AndroidUtilities.dp(18)), AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                paint.setStyle(Paint.Style.FILL);
            } else if (pos == m3ContrastRow) {
                paint.setColor(after ? 0xFF000000 : r.surfaceContainerLowest);
                rect.set(bodyL, bodyTop + AndroidUtilities.dp(4), bodyR, bodyBtm - AndroidUtilities.dp(4));
                c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                paint.setColor(after ? 0xFFFFFFFF : androidx.core.graphics.ColorUtils.setAlphaComponent(r.onSurface, 120));
                c.drawRoundRect(new RectF(rect.left + AndroidUtilities.dp(10), rect.top + AndroidUtilities.dp(14), rect.right - AndroidUtilities.dp(10), rect.top + AndroidUtilities.dp(26)), AndroidUtilities.dp(5), AndroidUtilities.dp(5), paint);
                paint.setColor(after ? 0xFFFFFFFF : androidx.core.graphics.ColorUtils.setAlphaComponent(r.primary, 130));
                c.drawRoundRect(new RectF(rect.left + AndroidUtilities.dp(16), rect.bottom - AndroidUtilities.dp(26), rect.right - AndroidUtilities.dp(10), rect.bottom - AndroidUtilities.dp(10)), AndroidUtilities.dp(7), AndroidUtilities.dp(7), paint);
                textPaint.setColor(after ? 0xFF000000 : r.onPrimary);
                textPaint.setTextSize(AndroidUtilities.dp(9));
                textPaint.setTextAlign(Paint.Align.CENTER);
                c.drawText(after ? "1.0" : "0.0", midX + AndroidUtilities.dp(3), rect.bottom - AndroidUtilities.dp(15), textPaint);
                textPaint.setTextAlign(Paint.Align.LEFT);
            } else if (pos == m3SeedRow || pos == m3VariantRow || pos == elementColorsRow || pos == m3EnableRow) {
                paint.setColor(r.surfaceContainerLowest);
                rect.set(bodyL, bodyTop + AndroidUtilities.dp(4), bodyR, bodyBtm - AndroidUtilities.dp(4));
                c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                int c1 = after ? (pos == elementColorsRow ? 0xFFE91E63 : r.primary) : 0xFF607D8B;
                int c2 = after ? (pos == elementColorsRow ? 0xFF00BCD4 : r.tertiary) : 0xFF78909C;
                int c3 = after ? (pos == elementColorsRow ? 0xFFFF9800 : r.primaryContainer) : 0xFF90A4AE;
                paint.setColor(c1);
                c.drawCircle(bodyL + AndroidUtilities.dp(18), bodyTop + AndroidUtilities.dp(22), AndroidUtilities.dp(8), paint);
                paint.setColor(c2);
                c.drawCircle(midX, bodyTop + AndroidUtilities.dp(22), AndroidUtilities.dp(8), paint);
                paint.setColor(c3);
                c.drawCircle(bodyR - AndroidUtilities.dp(18), bodyTop + AndroidUtilities.dp(22), AndroidUtilities.dp(8), paint);
                paint.setColor(c3);
                c.drawRoundRect(new RectF(rect.left + AndroidUtilities.dp(8), rect.top + AndroidUtilities.dp(38), rect.right - AndroidUtilities.dp(16), rect.top + AndroidUtilities.dp(54)), AndroidUtilities.dp(7), AndroidUtilities.dp(7), paint);
                paint.setColor(c1);
                c.drawRoundRect(new RectF(rect.left + AndroidUtilities.dp(18), rect.bottom - AndroidUtilities.dp(24), rect.right - AndroidUtilities.dp(8), rect.bottom - AndroidUtilities.dp(8)), AndroidUtilities.dp(7), AndroidUtilities.dp(7), paint);
            } else if (pos == pixelHapticRow || pos == pixelHapticTestRow) {
                // Phone rectangle with or without haptic wave arcs
                paint.setColor(r.surfaceContainerLowest);
                rect.set(bodyL, bodyTop + AndroidUtilities.dp(4), bodyR, bodyBtm - AndroidUtilities.dp(4));
                c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                paint.setColor(after ? r.primary : r.onSurfaceVariant);
                c.drawRoundRect(new RectF(midX - AndroidUtilities.dp(12), midY - AndroidUtilities.dp(20), midX + AndroidUtilities.dp(12), midY + AndroidUtilities.dp(20)), AndroidUtilities.dp(5), AndroidUtilities.dp(5), paint);
                paint.setColor(r.surfaceContainerHigh);
                c.drawRoundRect(new RectF(midX - AndroidUtilities.dp(9), midY - AndroidUtilities.dp(15), midX + AndroidUtilities.dp(9), midY + AndroidUtilities.dp(15)), AndroidUtilities.dp(3), AndroidUtilities.dp(3), paint);
                if (after) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(AndroidUtilities.dp(1.8f));
                    paint.setColor(r.primary);
                    for (int k = 1; k <= 2; k++) {
                        float dx = AndroidUtilities.dp(15 + k * 5);
                        c.drawLine(midX - dx, midY - AndroidUtilities.dp(10 - k * 2), midX - dx - AndroidUtilities.dp(2), midY, paint);
                        c.drawLine(midX - dx - AndroidUtilities.dp(2), midY, midX - dx, midY + AndroidUtilities.dp(10 - k * 2), paint);
                        c.drawLine(midX + dx, midY - AndroidUtilities.dp(10 - k * 2), midX + dx + AndroidUtilities.dp(2), midY, paint);
                        c.drawLine(midX + dx + AndroidUtilities.dp(2), midY, midX + dx, midY + AndroidUtilities.dp(10 - k * 2), paint);
                    }
                    paint.setStyle(Paint.Style.FILL);
                }
            } else if (pos == pixelSoundsRow || pos == pixelSoundVolRow) {
                // Speaker shape with mute slash vs clean sound waves
                paint.setColor(r.surfaceContainerLowest);
                rect.set(bodyL, bodyTop + AndroidUtilities.dp(4), bodyR, bodyBtm - AndroidUtilities.dp(4));
                c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                float sx = midX - AndroidUtilities.dp(12);
                paint.setColor(after ? r.primary : r.onSurfaceVariant);
                android.graphics.Path spk = new android.graphics.Path();
                spk.moveTo(sx - AndroidUtilities.dp(8), midY - AndroidUtilities.dp(5));
                spk.lineTo(sx - AndroidUtilities.dp(2), midY - AndroidUtilities.dp(5));
                spk.lineTo(sx + AndroidUtilities.dp(6), midY - AndroidUtilities.dp(12));
                spk.lineTo(sx + AndroidUtilities.dp(6), midY + AndroidUtilities.dp(12));
                spk.lineTo(sx - AndroidUtilities.dp(2), midY + AndroidUtilities.dp(5));
                spk.lineTo(sx - AndroidUtilities.dp(8), midY + AndroidUtilities.dp(5));
                spk.close();
                c.drawPath(spk, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(AndroidUtilities.dp(2));
                if (after) {
                    paint.setColor(r.primary);
                    c.drawArc(new RectF(sx + AndroidUtilities.dp(4), midY - AndroidUtilities.dp(9), sx + AndroidUtilities.dp(16), midY + AndroidUtilities.dp(9)), -55, 110, false, paint);
                    c.drawArc(new RectF(sx + AndroidUtilities.dp(4), midY - AndroidUtilities.dp(15), sx + AndroidUtilities.dp(24), midY + AndroidUtilities.dp(15)), -55, 110, false, paint);
                } else {
                    paint.setColor(r.error);
                    c.drawLine(sx + AndroidUtilities.dp(10), midY - AndroidUtilities.dp(7), sx + AndroidUtilities.dp(20), midY + AndroidUtilities.dp(7), paint);
                    c.drawLine(sx + AndroidUtilities.dp(20), midY - AndroidUtilities.dp(7), sx + AndroidUtilities.dp(10), midY + AndroidUtilities.dp(7), paint);
                }
                paint.setStyle(Paint.Style.FILL);
            } else if (pos == pixelMotionRow || pos == pixelMotionSpeedRow) {
                // Static step line vs smooth damped spring curve + popped button
                paint.setColor(r.surfaceContainerLowest);
                rect.set(bodyL, bodyTop + AndroidUtilities.dp(4), bodyR, bodyBtm - AndroidUtilities.dp(4));
                c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(AndroidUtilities.dp(2.2f));
                android.graphics.Path curve = new android.graphics.Path();
                float lx = bodyL + AndroidUtilities.dp(12), rx = bodyR - AndroidUtilities.dp(12);
                if (after) {
                    paint.setColor(r.primary);
                    curve.moveTo(lx, midY + AndroidUtilities.dp(14));
                    curve.cubicTo(lx + (rx - lx) * 0.25f, midY - AndroidUtilities.dp(26), lx + (rx - lx) * 0.50f, midY + AndroidUtilities.dp(10), lx + (rx - lx) * 0.72f, midY - AndroidUtilities.dp(12));
                    curve.quadTo(lx + (rx - lx) * 0.86f, midY - AndroidUtilities.dp(2), rx, midY - AndroidUtilities.dp(6));
                    c.drawPath(curve, paint);
                    paint.setStyle(Paint.Style.FILL);
                    c.drawCircle(rx, midY - AndroidUtilities.dp(6), AndroidUtilities.dp(4), paint);
                } else {
                    paint.setColor(r.onSurfaceVariant);
                    curve.moveTo(lx, midY + AndroidUtilities.dp(14));
                    curve.lineTo(midX, midY + AndroidUtilities.dp(14));
                    curve.lineTo(midX, midY - AndroidUtilities.dp(10));
                    curve.lineTo(rx, midY - AndroidUtilities.dp(10));
                    c.drawPath(curve, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
            } else if (pos == bubbleRadiusRow || pos == cardRadiusRow || pos == cardMarginRow) {
                paint.setColor(r.primaryContainer);
                float pad = (pos == cardMarginRow && after) ? AndroidUtilities.dp(12) : AndroidUtilities.dp(2);
                float rr = (pos == bubbleRadiusRow || pos == cardRadiusRow) ? AndroidUtilities.dp(after ? 18 : 4) : AndroidUtilities.dp(10);
                rect.set(bodyL + pad, midY - AndroidUtilities.dp(20), bodyR - pad, midY + AndroidUtilities.dp(20));
                c.drawRoundRect(rect, rr, rr, paint);
                textPaint.setColor(r.onPrimaryContainer);
                textPaint.setTextSize(AndroidUtilities.dp(10));
                textPaint.setTextAlign(Paint.Align.CENTER);
                c.drawText(after ? (pos == cardMarginRow ? (ru ? "Отступ" : "Margin") : "18 dp") : (pos == cardMarginRow ? (ru ? "Узко" : "Narrow") : "4 dp"), midX, midY + AndroidUtilities.dp(3.5f), textPaint);
                textPaint.setTextAlign(Paint.Align.LEFT);
            } else if (pos == monochromeIconsRow) {
                int[] cols = after ? new int[]{r.primary, r.primary, r.primary} : new int[]{0xFF2196F3, 0xFFFF9800, 0xFF4CAF50};
                for (int i = 0; i < 3; i++) {
                    float cy = bodyTop + AndroidUtilities.dp(16 + i * 24);
                    paint.setColor(cols[i]);
                    c.drawCircle(bodyL + AndroidUtilities.dp(14), cy, AndroidUtilities.dp(9), paint);
                    paint.setColor(r.surfaceContainerLowest);
                    rect.set(bodyL + AndroidUtilities.dp(28), cy - AndroidUtilities.dp(5), bodyR - AndroidUtilities.dp(4), cy + AndroidUtilities.dp(5));
                    c.drawRoundRect(rect, AndroidUtilities.dp(4), AndroidUtilities.dp(4), paint);
                }
            } else if (pos == hideBubbleTailRow) {
                paint.setColor(r.primary);
                rect.set(bodyL + AndroidUtilities.dp(10), midY - AndroidUtilities.dp(16), bodyR - AndroidUtilities.dp(4), midY + AndroidUtilities.dp(16));
                c.drawRoundRect(rect, AndroidUtilities.dp(12), AndroidUtilities.dp(12), paint);
                if (!after) {
                    android.graphics.Path p = new android.graphics.Path();
                    p.moveTo(rect.right - AndroidUtilities.dp(10), rect.bottom);
                    p.lineTo(rect.right + AndroidUtilities.dp(4), rect.bottom);
                    p.lineTo(rect.right - AndroidUtilities.dp(2), rect.bottom - AndroidUtilities.dp(10));
                    p.close();
                    c.drawPath(p, paint);
                }
                textPaint.setColor(r.onPrimary);
                textPaint.setTextSize(AndroidUtilities.dp(11));
                c.drawText(ru ? "Привет!" : "Hello!", rect.left + AndroidUtilities.dp(10), midY + AndroidUtilities.dp(4), textPaint);
            } else if (pos == avatarShapeRow || pos == avatarRadiusRow) {
                paint.setColor(r.primaryContainer);
                float sz = AndroidUtilities.dp(24);
                if (after) {
                    rect.set(midX - sz, midY - sz, midX + sz, midY + sz);
                    c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                } else {
                    c.drawCircle(midX, midY, sz, paint);
                }
                textPaint.setColor(r.onPrimaryContainer);
                textPaint.setTextAlign(Paint.Align.CENTER);
                c.drawText("PG", midX, midY + AndroidUtilities.dp(4), textPaint);
                textPaint.setTextAlign(Paint.Align.LEFT);
            } else if (pos == yougramGridRow || pos == yougramSnowRow || pos == snowEverywhereRow) {
                paint.setColor(r.surfaceContainerLowest);
                rect.set(bodyL, bodyTop, bodyR, bodyBtm);
                c.drawRoundRect(rect, AndroidUtilities.dp(8), AndroidUtilities.dp(8), paint);
                if (after) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(AndroidUtilities.dp(1));
                    paint.setColor(r.primary);
                    if (pos == yougramGridRow) {
                        c.drawCircle(midX - AndroidUtilities.dp(16), midY, AndroidUtilities.dp(10), paint);
                        c.drawCircle(midX + AndroidUtilities.dp(16), midY - AndroidUtilities.dp(8), AndroidUtilities.dp(7), paint);
                        c.drawCircle(midX + AndroidUtilities.dp(10), midY + AndroidUtilities.dp(16), AndroidUtilities.dp(8), paint);
                    } else {
                        paint.setStyle(Paint.Style.FILL);
                        c.drawCircle(midX - AndroidUtilities.dp(16), midY - AndroidUtilities.dp(10), AndroidUtilities.dp(3), paint);
                        c.drawCircle(midX + AndroidUtilities.dp(12), midY + AndroidUtilities.dp(6), AndroidUtilities.dp(2.5f), paint);
                        c.drawCircle(midX - AndroidUtilities.dp(4), midY + AndroidUtilities.dp(16), AndroidUtilities.dp(3), paint);
                    }
                    paint.setStyle(Paint.Style.FILL);
                }
            } else if (pos == folderViewModeRow || pos == folderStrokeRow || pos == folderHideUnreadRow || pos == hideAllChatsRow) {
                paint.setColor(r.surfaceContainerLowest);
                rect.set(bodyL, bodyTop + AndroidUtilities.dp(14), bodyR, bodyTop + AndroidUtilities.dp(44));
                c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                if (after && pos == folderStrokeRow) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(AndroidUtilities.dp(1.5f));
                    paint.setColor(r.primary);
                    rect.set(bodyL + AndroidUtilities.dp(6), bodyTop + AndroidUtilities.dp(18),
                            Math.min(bodyR - AndroidUtilities.dp(6), bodyL + AndroidUtilities.dp(54)), bodyTop + AndroidUtilities.dp(40));
                    c.drawRoundRect(rect, AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                textPaint.setColor(after ? r.primary : r.onSurfaceVariant);
                textPaint.setTextSize(AndroidUtilities.dp(10));
                textPaint.setTextAlign(Paint.Align.CENTER);
                if (pos == folderViewModeRow) {
                    c.drawText(after ? (ru ? "📁 Чаты  👤" : "📁 Chats  👤") : (ru ? "Все  Личные" : "All  Private"), midX, bodyTop + AndroidUtilities.dp(33), textPaint);
                } else if (pos == folderHideUnreadRow) {
                    c.drawText(after ? (ru ? "Все   Личные" : "All   Private") : (ru ? "Все 5  Личные 2" : "All 5  Priv 2"), midX, bodyTop + AndroidUtilities.dp(33), textPaint);
                } else if (pos == hideAllChatsRow) {
                    c.drawText(after ? (ru ? "Личные  Каналы" : "Priv  Channels") : (ru ? "Все  Личные" : "All  Private"), midX, bodyTop + AndroidUtilities.dp(33), textPaint);
                } else {
                    c.drawText(ru ? "Все   Личные" : "All   Private", midX, bodyTop + AndroidUtilities.dp(33), textPaint);
                }
                textPaint.setTextAlign(Paint.Align.LEFT);
            } else if (pos == centerTitleRow) {
                paint.setColor(r.primaryContainer);
                rect.set(bodyL, bodyTop + AndroidUtilities.dp(4), bodyR, bodyTop + AndroidUtilities.dp(30));
                c.drawRoundRect(rect, AndroidUtilities.dp(8), AndroidUtilities.dp(8), paint);
                textPaint.setColor(r.onPrimaryContainer);
                textPaint.setTextSize(AndroidUtilities.dp(11));
                if (after) {
                    textPaint.setTextAlign(Paint.Align.CENTER);
                    c.drawText(ru ? "Чаты" : "Chats", midX, rect.centerY() + AndroidUtilities.dp(4), textPaint);
                    textPaint.setTextAlign(Paint.Align.LEFT);
                } else {
                    c.drawText(ru ? "← Чаты" : "← Chats", rect.left + AndroidUtilities.dp(8), rect.centerY() + AndroidUtilities.dp(4), textPaint);
                }
            } else if (pos == hideFabRow) {
                paint.setColor(r.surfaceContainerLowest);
                rect.set(bodyL, bodyTop + AndroidUtilities.dp(4), bodyR, bodyTop + AndroidUtilities.dp(26));
                c.drawRoundRect(rect, AndroidUtilities.dp(8), AndroidUtilities.dp(8), paint);
                if (!after) {
                    paint.setColor(r.primary);
                    c.drawCircle(bodyR - AndroidUtilities.dp(14), bodyBtm - AndroidUtilities.dp(14), AndroidUtilities.dp(12), paint);
                }
            } else {
                paint.setColor(after ? r.primaryContainer : r.surfaceContainerLowest);
                rect.set(bodyL, midY - AndroidUtilities.dp(18), bodyR, midY + AndroidUtilities.dp(18));
                c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                textPaint.setColor(after ? r.onPrimaryContainer : r.onSurfaceVariant);
                textPaint.setTextSize(AndroidUtilities.dp(11));
                textPaint.setTextAlign(Paint.Align.CENTER);
                String txt = pos == timeWithSecondsRow ? (after ? "14:25:38" : "14:25")
                        : pos == dontRoundNumbersRow ? (after ? "12 418" : "12.4K")
                        : (after ? (ru ? "Вкл ✓" : "On ✓") : (ru ? "Выкл" : "Off"));
                c.drawText(txt, midX, midY + AndroidUtilities.dp(4), textPaint);
                textPaint.setTextAlign(Paint.Align.LEFT);
            }
        }
    }

    private void syncThemeUi() {
        if (fragmentView == null) {
            return;
        }
        PixelGramUiHelper.applyActionBarAndCanvas(actionBar, fragmentView);
        ThemeBind.updateTree(fragmentView, true);
        if (previewView != null) {
            previewView.invalidate();
        }
        if (listAdapter != null) {
            listAdapter.notifyDataSetChanged();
        }
    }

    private void refreshColorsAndPreview() {
        Theme.refreshThemeColors(true, false);
        // Theme.refreshThemeColors dispatches didSetNewTheme and updates the launcher icon.
        org.telegram.messenger.NotificationsService.refreshIfEnabled(org.telegram.messenger.ApplicationLoader.applicationContext);
        if (LaunchActivity.instance != null) {
            LaunchActivity.instance.rebuildAllFragments(false);
        }
        syncThemeUi();
        if (previewView != null) {
            PixelMotion.popView(previewView);
        }
    }

    private void updateSettingsLabels() {
        boolean ru = PixelGramUiHelper.isRu();
        String v = VARIANT_NAMES[Math.max(0, Math.min(VARIANT_NAMES.length - 1, PixelGramConfig.m3Variant))];
        PixelGramUiHelper.updateSettingsValueAt(listView, m3VariantRow,
                ru ? "Темы" : "Themes", v, true);

        String c = String.format(Locale.US, "%.1f", PixelGramConfig.m3ContrastLevel);
        PixelGramUiHelper.updateSettingsValueAt(listView, m3ContrastRow,
                ru ? "Контрастность M3" : "M3 Contrast", c, true);

        String hex = String.format("#%06X", M3SchemeGenerator.resolveEffectiveSeed() & 0xFFFFFF);
        PixelGramUiHelper.updateSettingsValueAt(listView, m3SeedRow,
                ru ? "Акцент" : "Accent", hex, true);
    }

    private void onRowClick(View view, int position) {
        boolean ru = PixelGramUiHelper.isRu();
        if (position == customPresetRow) {
            String[] presetLabels = ru ? CUSTOM_PRESET_LABELS_RU : CUSTOM_PRESET_LABELS_EN;
            boolean dark = Theme.isCurrentThemeDark();
            int[][] swatches = new int[PixelGramConfig.CUSTOM_PRESET_COUNT][];
            for (int i = 0; i < PixelGramConfig.CUSTOM_PRESET_COUNT; i++) {
                int s = PixelGramConfig.getCustomPresetPreviewSeed(i);
                int v = PixelGramConfig.getCustomPresetPreviewVariant(i);
                float c = PixelGramConfig.getCustomPresetPreviewContrast(i);
                M3SchemeGenerator.Roles r = M3SchemeGenerator.generateBaseRoles(s, dark, v, c);
                swatches[i] = new int[]{r.primary, r.primaryContainer, r.tertiary, r.surface};
            }
            showToneChoiceDialog(ru ? "Пресет кастома" : "Custom preset", presetLabels, PixelGramConfig.customPresetIndex, swatches, idx -> {
                if (idx == PixelGramConfig.customPresetIndex) return;
                PixelGramConfig.setCustomPreset(idx);
                org.telegram.utils.glass.GlassEngine.getCurrentGlassSettings();
                LocaleController.getInstance().recreateFormatters();
                org.telegram.ui.LauncherIconController.applyThemedIcon(Theme.isCurrentThemeDark(), M3SchemeGenerator.resolveEffectiveSeed());
                updateRows();
                if (listAdapter != null) listAdapter.notifyDataSetChanged();
                Theme.refreshThemeColors(true, false);
                if (LaunchActivity.instance != null) {
                    LaunchActivity.instance.updateSnowOverlay();
                    LaunchActivity.instance.rebuildAllFragments(true);
                } else {
                    syncThemeUi();
                }
            });
        } else if (position == darkModeRow) {
            boolean targetDark = !Theme.isCurrentThemeDark();
            Theme.selectedAutoNightType = Theme.AUTO_NIGHT_TYPE_NONE;
            Theme.saveAutoNightThemeConfig();
            android.content.SharedPreferences prefs = org.telegram.messenger.MessagesController.getGlobalMainSettings();
            if (targetDark && Theme.getActiveTheme() != null) {
                prefs.edit().putString("pixelgramLastLightTheme", Theme.getActiveTheme().getKey()).apply();
            }
            Theme.ThemeInfo target = targetDark ? Theme.getCurrentNightTheme()
                    : Theme.getTheme(prefs.getString("pixelgramLastLightTheme", "Blue"));
            if (target == null || target.isDark() != targetDark) {
                target = Theme.getTheme(targetDark ? "Dark Blue" : "Blue");
            }
            if (target == null) {
                target = Theme.getActiveTheme();
            }
            if (target != null) {
                // A manual selection is the persistent theme, even when it is dark.
                // The night slot is reserved for automatic day/night switching.
                Theme.cancelAutoNightThemeCallbacks();
                Theme.switchThemeWithReveal(target, false, -1, view);
            }
            PixelGramUiHelper.animateSwitch(view, targetDark);
            AndroidUtilities.runOnUIThread(this::syncThemeUi, 120);
        } else if (position == settingsLayoutRow) {
            PixelGramUiHelper.showChoiceDialog(getParentActivity(), ru ? "Вид настроек" : "Settings layout",
                    new String[]{"Telegram", "PixelGram"}, PixelGramConfig.classicTelegramSettings ? 0 : 1, index -> {
                        if (PixelGramConfig.classicTelegramSettings == (index == 0)) return;
                        PixelGramConfig.classicTelegramSettings = index == 0;
                        PixelGramConfig.save();
                        syncThemeUi();
                        if (LaunchActivity.instance != null) LaunchActivity.instance.rebuildAllFragments(true);
                    });
        } else if (position == designRow) {
            String[] options = ru ? new String[]{"Обычный дизайн", "Полный Material Design"}
                    : new String[]{"Regular design", "Full Material Design"};
            PixelGramUiHelper.showChoiceDialog(getParentActivity(), ru ? "Дизайн" : "Design", options,
                    PixelGramConfig.fullMaterialDesign ? 1 : 0, index -> {
                        if (PixelGramConfig.fullMaterialDesign == (index == 1)) return;
                        PixelGramConfig.fullMaterialDesign = index == 1;
                        PixelGramConfig.save();
                        org.telegram.utils.glass.GlassEngine.getCurrentGlassSettings();
                        updateRows();
                        if (listAdapter != null) listAdapter.notifyDataSetChanged();
                        Theme.refreshThemeColors(true, false);
                        AndroidUtilities.runOnUIThread(() -> {
                            if (LaunchActivity.instance != null) LaunchActivity.instance.rebuildAllFragments(true);
                            else syncThemeUi();
                        });
                    });
        } else if (position == systemColorRow) {
            PixelGramConfig.m3UseSystemAccent = !PixelGramConfig.useSystemColor();
            if (PixelGramConfig.m3UseSystemAccent) PixelGramConfig.m3Enabled = true;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.useSystemColor());
            refreshColorsAndPreview();
        } else if (position == m3EnableRow) {
            PixelGramConfig.m3Enabled = !PixelGramConfig.m3Enabled;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.m3Enabled);
            refreshColorsAndPreview();
        } else if (position == m3VariantRow) {
            int seed = M3SchemeGenerator.resolveEffectiveSeed();
            boolean dark = Theme.isCurrentThemeDark();
            int[][] swatches = new int[VARIANT_NAMES.length][];
            for (int i = 0; i < VARIANT_NAMES.length; i++) {
                M3SchemeGenerator.Roles r = M3SchemeGenerator.generateBaseRoles(seed, dark, i, PixelGramConfig.m3ContrastLevel);
                swatches[i] = new int[]{r.primary, r.primaryContainer, r.tertiary, r.surface};
            }
            showToneChoiceDialog(ru ? "Темы" : "Themes", VARIANT_NAMES, PixelGramConfig.m3Variant, swatches, idx -> {
                PixelGramConfig.m3Variant = idx;
                PixelGramConfig.m3Enabled = true;
                PixelGramConfig.save();
                refreshColorsAndPreview();
            });
        } else if (position == m3ContrastRow) {
            String[] items = ru
                    ? new String[]{"Мягкий (-0.3)", "Стандарт (0.0)", "Повышенный (+0.5)", "Высокий (+1.0)"}
                    : new String[]{"Soft (-0.3)", "Default (0.0)", "Medium (+0.5)", "High (+1.0)"};
            float[] vals = new float[]{-0.3f, 0.0f, 0.5f, 1.0f};
            int sel = 1;
            for (int i = 0; i < vals.length; i++) {
                if (Math.abs(PixelGramConfig.m3ContrastLevel - vals[i]) < 0.08f) {
                    sel = i;
                    break;
                }
            }
            int seed = M3SchemeGenerator.resolveEffectiveSeed();
            boolean dark = Theme.isCurrentThemeDark();
            int[][] swatches = new int[vals.length][];
            for (int i = 0; i < vals.length; i++) {
                M3SchemeGenerator.Roles r = M3SchemeGenerator.generateBaseRoles(seed, dark, PixelGramConfig.m3Variant, vals[i]);
                swatches[i] = new int[]{r.primary, r.onSurface, r.secondaryContainer, r.surface};
            }
            showToneChoiceDialog(ru ? "Контрастность M3" : "M3 Contrast Level", items, sel, swatches, idx -> {
                PixelGramConfig.m3ContrastLevel = vals[idx];
                PixelGramConfig.m3Enabled = true;
                PixelGramConfig.save();
                refreshColorsAndPreview();
            });
        } else if (position == m3SeedRow) {
            showAccentPresetsDialog();
        } else if (position == elementColorsRow) {
            PixelGramUiHelper.tapFeedback(view);
            presentFragment(new PixelGramColorEditorActivity());
        } else if (position == monochromeIconsRow) {
            PixelGramConfig.monochromeUiIcons = !PixelGramConfig.monochromeUiIcons;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.monochromeUiIcons);
            applyUiRefresh();
        } else if (position == themedIconRow) {
            PixelGramConfig.uiThemedIcon = !PixelGramConfig.uiThemedIcon;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.uiThemedIcon);
            org.telegram.ui.LauncherIconController.applyThemedIcon(
                    Theme.isCurrentThemeDark(), M3SchemeGenerator.resolveEffectiveSeed());
        } else if (position == yougramGridRow) {
            String[] bgNames = ru
                    ? new String[]{"Стандартный (тема)", "Сетка", "Градиент темы", "Однотонный", "Узор: Точки", "Узор: Диагональ", "Узор: Волны", "Своя картинка...", "Узор: Круги"}
                    : new String[]{"Default (Theme)", "Grid", "Theme Gradient", "Solid", "Pattern: Dots", "Pattern: Diagonal", "Pattern: Waves", "Custom Image...", "Pattern: Circles"};
            TextCheckCell snow = new TextCheckCell(getParentActivity());
            snow.setTextAndCheck(ru ? "Снежинки на фоне" : "Snow on background", PixelGramConfig.chatSnowfall, false);
            snow.setBackground(Theme.getSelectorDrawable(false));
            snow.setOnClickListener(v -> {
                PixelGramConfig.chatSnowfall = !PixelGramConfig.chatSnowfall;
                PixelGramConfig.save();
                PixelGramUiHelper.animateSwitch(v, PixelGramConfig.chatSnowfall);
                if (listView != null && listView.getAdapter() != null) listView.getAdapter().notifyItemChanged(yougramGridRow);
            });
            PixelGramUiHelper.showChoiceDialog(getParentActivity(),
                    ru ? "Фон чата" : "Chat Background", bgNames, PixelGramConfig.chatBgMode, snow, idx -> {
                        if (idx == 7) {
                            android.content.Intent intent = new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT);
                            intent.addCategory(android.content.Intent.CATEGORY_OPENABLE);
                            intent.setType("image/*");
                            try {
                                startActivityForResult(intent, 7301);
                            } catch (Throwable ignored) {
                            }
                        } else {
                            PixelGramConfig.chatBgMode = idx;
                            PixelGramConfig.yougramChatGrid = (idx == 1);
                            PixelGramConfig.save();
                            String[] bgLabels = ru
                                    ? new String[]{"Стандарт", "Сетка", "Градиент", "Однотон", "Точки", "Диагональ", "Волны", "Картинка", "Узор круги"}
                                    : new String[]{"Default", "Grid", "Gradient", "Solid", "Dots", "Diagonal", "Waves", "Image", "Circles"};
                            int m = Math.max(0, Math.min(bgLabels.length - 1, PixelGramConfig.chatBgMode));
                            PixelGramUiHelper.updateSettingsValueAt(listView, yougramGridRow,
                                    ru ? "Фон чата" : "Chat Background", bgLabels[m], true);
                            refreshColorsAndPreview();
                        }
                    });
        } else if (position == yougramSnowRow) {
            PixelGramConfig.yougramSnowfall = !PixelGramConfig.yougramSnowfall;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.yougramSnowfall);
            refreshColorsAndPreview();
        } else if (position == avatarShapeRow) {
            String[] items = ru
                    ? new String[]{"Свой радиус", "Круг", "Квадрат", "Печенье", "Подсолнух", "Клевер", "Шестиугольник"}
                    : new String[]{"Custom Radius", "Circle", "Square", "Cookie", "Sunflower", "Clover", "Hexagon"};
            PixelGramUiHelper.showChoiceDialog(getParentActivity(),
                    ru ? "Форма аватаров" : "Avatar Shape", items, PixelGramConfig.avatarShape, idx -> {
                        PixelGramConfig.avatarShape = idx;
                        if (idx == 0 && PixelGramConfig.avatarCornerRadius >= 48) {
                            PixelGramConfig.avatarCornerRadius = 24;
                        }
                        PixelGramConfig.save();
                        AvatarShapeHelper.clearCache();
                        updateRows();
                        refreshColorsAndPreview();
                    });
        } else if (position == pixelHapticRow) {
            String[] items = ru
                    ? new String[]{"Мягкая (Soft)", "Чёткая (Pixel Crisp)", "Сильная (Strong)", "Выключена"}
                    : new String[]{"Soft", "Pixel Crisp", "Strong", "Off"};
            int[] modeMap = new int[]{1, 0, 3, 2};
            int curIdx = PixelGramConfig.pixelHapticMode == 1 ? 0 : (PixelGramConfig.pixelHapticMode == 3 ? 2 : (PixelGramConfig.pixelHapticMode == 2 ? 3 : 1));
            PixelGramUiHelper.showChoiceDialog(getParentActivity(),
                    ru ? "Сила вибрации" : "Vibration Strength", items, curIdx, idx -> {
                        int mapped = modeMap[idx];
                        PixelGramConfig.pixelHapticMode = mapped;
                        PixelGramConfig.save();
                        PixelHaptics.testStrength(mapped);
                        String[] shortNames = ru
                                ? new String[]{"Чёткая", "Мягкая", "Выкл", "Сильная"}
                                : new String[]{"Crisp", "Soft", "Off", "Strong"};
                        PixelGramUiHelper.updateSettingsValueAt(listView, pixelHapticRow,
                                ru ? "Сила вибрации" : "Vibration Strength",
                                shortNames[mapped], true);
                    });
        } else if (position == pixelHapticTestRow) {
            showHapticsTestDialog();
        } else if (position == pixelSoundsRow) {
            PixelGramConfig.pixelSoundsEnabled = !PixelGramConfig.pixelSoundsEnabled;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.pixelSoundsEnabled);
        } else if (position == pixelSoundVolRow) {
            String[] items = new String[]{"35%", "75%", "100%"};
            int[] vals = new int[]{35, 75, 100};
            int sel = 1;
            for (int i = 0; i < vals.length; i++) if (PixelGramConfig.pixelSoundVolume == vals[i]) { sel = i; break; }
            PixelGramUiHelper.showChoiceDialog(getParentActivity(),
                    ru ? "Громкость звуков" : "Sound Volume", items, sel, idx -> {
                        PixelGramConfig.pixelSoundVolume = vals[idx];
                        PixelGramConfig.pixelSoundsEnabled = true;
                        PixelGramConfig.save();
                        PixelSoundEngine.playSuccess();
                        PixelGramUiHelper.animateSwitchAt(listView, pixelSoundsRow, true);
                        PixelGramUiHelper.updateSettingsValueAt(listView, pixelSoundVolRow,
                                ru ? "Громкость звуков" : "Sound Volume", vals[idx] + "%", true);
                    });
        } else if (position == pixelMotionRow) {
            PixelGramConfig.pixelMotionEnabled = !PixelGramConfig.pixelMotionEnabled;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.pixelMotionEnabled);
        } else if (position == pixelMotionSpeedRow) {
            String[] items = ru
                    ? new String[]{"Плавнее (70%)", "Стандарт (100%)", "Быстрее (135%)"}
                    : new String[]{"Relaxed (70%)", "Default (100%)", "Fast (135%)"};
            int[] vals = new int[]{70, 100, 135};
            int sel = 1;
            for (int i = 0; i < vals.length; i++) if (PixelGramConfig.pixelMotionSpeed == vals[i]) { sel = i; break; }
            PixelGramUiHelper.showChoiceDialog(getParentActivity(),
                    ru ? "Скорость анимаций" : "Animation Speed", items, sel, idx -> {
                        PixelGramConfig.pixelMotionSpeed = vals[idx];
                        PixelGramConfig.save();
                        PixelGramUiHelper.updateSettingsValueAt(listView, pixelMotionSpeedRow,
                                ru ? "Скорость анимаций" : "Animation Speed", vals[idx] + "%", !isLastInCard(pixelMotionSpeedRow));
                        if (previewView != null) PixelMotion.popView(previewView);
                    });
        } else if (position == hideBubbleTailRow) {
            PixelGramConfig.hideBubbleTail = !PixelGramConfig.hideBubbleTail;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.hideBubbleTail);
            applyUiRefresh();
        } else if (position == timeWithSecondsRow) {
            PixelGramConfig.timeWithSeconds = !PixelGramConfig.timeWithSeconds;
            PixelGramConfig.save();
            LocaleController.getInstance().recreateFormatters();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.timeWithSeconds);
        } else if (position == centerTitleRow) {
            PixelGramConfig.centerActionBarTitle = !PixelGramConfig.centerActionBarTitle;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.centerActionBarTitle);
            applyUiRefresh();
        } else if (position == hideFabRow) {
            PixelGramConfig.hideFloatingButton = !PixelGramConfig.hideFloatingButton;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.hideFloatingButton);
            applyUiRefresh();
        } else if (position == hideSearchRow) {
            PixelGramConfig.hideSearchBar = !PixelGramConfig.hideSearchBar;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.hideSearchBar);
            applyUiRefresh();
        } else if (position == downloadBadgeRow) {
            PixelGramConfig.showDownloadBadge = !PixelGramConfig.showDownloadBadge;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.showDownloadBadge);
        } else if (position == folderViewModeRow) {
            String[] opts = ru
                    ? new String[]{"Значки и названия", "Только значки", "Только названия"}
                    : new String[]{"Icons & Labels", "Icons only", "Labels only"};
            PixelGramUiHelper.showChoiceDialog(getParentActivity(),
                    ru ? "Показывать на папках" : "Folder tabs display", opts, PixelGramConfig.folderViewMode, idx -> {
                        PixelGramConfig.folderViewMode = idx;
                        PixelGramConfig.save();
                        PixelGramUiHelper.updateSettingsValueAt(listView, folderViewModeRow,
                                ru ? "Показывать на папках" : "Folder tabs display",
                                opts[Math.max(0, Math.min(opts.length - 1, idx))], true);
                        NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.dialogFiltersUpdated);
                        applyUiRefresh();
                    });
        } else if (position == folderStrokeRow) {
            PixelGramConfig.folderIndicatorStroke = !PixelGramConfig.folderIndicatorStroke;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.folderIndicatorStroke);
            applyUiRefresh();
        } else if (position == folderHideUnreadRow) {
            PixelGramConfig.folderHideUnread = !PixelGramConfig.folderHideUnread;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.folderHideUnread);
            NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.dialogFiltersUpdated);
            applyUiRefresh();
        } else if (position == hideAllChatsRow) {
            PixelGramConfig.hideAllChatsTab = !PixelGramConfig.hideAllChatsTab;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.hideAllChatsTab);
            NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.dialogFiltersUpdated);
            applyUiRefresh();
        } else if (position == tabViewModeRow) {
            String[] opts = ru
                    ? new String[]{"Названия и значки", "Только значки", "Только названия"}
                    : new String[]{"Labels & Icons", "Icons only", "Labels only"};
            PixelGramUiHelper.showChoiceDialog(getParentActivity(),
                    ru ? "Вид вкладок" : "Tab View Style", opts, PixelGramConfig.tabViewMode, idx -> {
                        PixelGramConfig.tabViewMode = idx;
                        PixelGramConfig.save();
                        PixelGramUiHelper.updateSettingsValueAt(listView, tabViewModeRow,
                                ru ? "Вид вкладок" : "Tab style",
                                opts[Math.max(0, Math.min(opts.length - 1, idx))], true);
                        applyUiRefresh();
                    });
        } else if (position == tabStrokeRow) {
            PixelGramConfig.tabIndicatorStroke = !PixelGramConfig.tabIndicatorStroke;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.tabIndicatorStroke);
            applyUiRefresh();
        } else if (position == hideUnreadRow) {
            PixelGramConfig.hideUnreadCount = !PixelGramConfig.hideUnreadCount;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.hideUnreadCount);
            applyUiRefresh();
        } else if (position == foldersBottomRow) {
            PixelGramConfig.foldersAtBottom = !PixelGramConfig.foldersAtBottom;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.foldersAtBottom);
            applyUiRefresh();
        } else if (position == onlineStatusRow) {
            PixelGramConfig.showOnlineStatusInDialogs = !PixelGramConfig.showOnlineStatusInDialogs;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.showOnlineStatusInDialogs);
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.dialogsNeedReload);
        } else if (position == snowEverywhereRow) {
            PixelGramConfig.snowEverywhere = !PixelGramConfig.snowEverywhere;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.snowEverywhere);
            if (LaunchActivity.instance != null) {
                LaunchActivity.instance.updateSnowOverlay();
            }
        } else if (position == dontRoundNumbersRow) {
            PixelGramConfig.dontRoundNumbers = !PixelGramConfig.dontRoundNumbers;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.dontRoundNumbers);
        } else if (position == bottomBarRow) {
            showBottomBarDialog();
        } else if (position == threeDotsMenuRow) {
            showThreeDotsMenuDialog();
        } else if (position == resetPresetRow) {
            if (getParentActivity() == null) return;
            String[] presetLabels = ru ? CUSTOM_PRESET_LABELS_RU : CUSTOM_PRESET_LABELS_EN;
            String activeName = presetLabels[Math.max(0, Math.min(presetLabels.length - 1, PixelGramConfig.customPresetIndex))];
            PixelHaptics.warning();
            new AlertDialog.Builder(getParentActivity())
                    .setTitle(ru ? ("Сбросить пресет «" + activeName + "»?") : ("Reset preset \"" + activeName + "\"?"))
                    .setMessage(ru ? "К исходным настройкам вернётся только выбранный пресет. Остальные пресеты сохранятся."
                            : "Only the active preset will be restored to defaults. All other presets stay untouched.")
                    .setPositiveButton(ru ? "Сбросить" : "Reset", (d, w) -> {
                        PixelGramConfig.resetCurrentCustomPreset();
                        org.telegram.utils.glass.GlassEngine.getCurrentGlassSettings();
                        LocaleController.getInstance().recreateFormatters();
                        org.telegram.ui.LauncherIconController.applyThemedIcon(Theme.isCurrentThemeDark(), M3SchemeGenerator.resolveEffectiveSeed());
                        updateRows();
                        if (listAdapter != null) listAdapter.notifyDataSetChanged();
                        PixelHaptics.success();
                        PixelSoundEngine.playSuccess();
                        Theme.refreshThemeColors(true, false);
                        if (LaunchActivity.instance != null) {
                            LaunchActivity.instance.updateSnowOverlay();
                            LaunchActivity.instance.rebuildAllFragments(true);
                        } else {
                            syncThemeUi();
                        }
                    })
                    .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                    .show();
        } else if (position == resetThemeColorsRow) {
            if (getParentActivity() == null) return;
            PixelHaptics.warning();
            new AlertDialog.Builder(getParentActivity())
                    .setTitle(ru ? "Сбросить цвета темы?" : "Reset theme colors?")
                    .setMessage(ru ? "Будут восстановлены стандартные цвета Material You, контраст, акцент и все ручные цвета элементов."
                            : "This will reset Material You seed, variant, contrast, and all custom element colors to defaults.")
                    .setPositiveButton(ru ? "Сбросить" : "Reset", (d, w) -> {
                        PixelGramConfig.m3SeedColor = 0xFF917BBD;
                        PixelGramConfig.m3Variant = 0;
                        PixelGramConfig.m3ContrastLevel = 0.0f;
                        PixelGramConfig.m3UseSystemAccent = false;
                        PixelGramConfig.monochromeUiIcons = false;
                        PixelGramConfig.customColorPrimary = 0;
                        PixelGramConfig.customColorActionBarBg = 0;
                        PixelGramConfig.customColorActionBarFg = 0;
                        PixelGramConfig.customColorCardBg = 0;
                        PixelGramConfig.customColorOutBubble = 0;
                        PixelGramConfig.customColorOutBubbleText = 0;
                        PixelGramConfig.customColorInBubble = 0;
                        PixelGramConfig.customColorComposerBg = 0;
                        PixelGramConfig.customColorComposerBtn = 0;
                        PixelGramConfig.customColorBadge = 0;
                        PixelGramConfig.save();
                        PixelHaptics.success();
                        PixelSoundEngine.playSuccess();
                        refreshColorsAndPreview();
                        if (listAdapter != null) listAdapter.notifyDataSetChanged();
                    })
                    .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                    .show();
        }
    }

    private void showThreeDotsMenuDialog() {
        android.app.Activity act = getParentActivity();
        if (act == null || act.isFinishing()) return;
        boolean ru = PixelGramUiHelper.isRu();
        String[] labels = ru
                ? new String[]{"Дневной / Ночной режим", "Контакты", "Звонки", "Создать группу", "Избранное", "PixelGram", "Призрак (быстрый тумблер)", "Прокси"}
                : new String[]{"Day / Night Mode", "Contacts", "Calls", "New Group", "Saved Messages", "PixelGram", "Ghost Mode toggle", "Proxy"};
        boolean[] checked = new boolean[]{
                PixelGramConfig.menuShowDayNight,
                PixelGramConfig.drawerShowContacts,
                PixelGramConfig.drawerShowCalls,
                PixelGramConfig.drawerShowGroups,
                PixelGramConfig.drawerShowSaved,
                PixelGramConfig.menuShowPixelGram,
                PixelGramConfig.menuShowGhost,
                PixelGramConfig.menuShowProxy
        };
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
                .setTitle(ru ? "Меню трёх точек (чаты)" : "Chats 3-dot Menu")
                .setView(box)
                .setPositiveButton(ru ? "Сохранить" : "Save", (d, w) -> {
                    PixelGramConfig.menuShowDayNight = checked[0];
                    PixelGramConfig.drawerShowContacts = checked[1];
                    PixelGramConfig.drawerShowCalls = checked[2];
                    PixelGramConfig.drawerShowGroups = checked[3];
                    PixelGramConfig.drawerShowSaved = checked[4];
                    PixelGramConfig.menuShowPixelGram = checked[5];
                    PixelGramConfig.menuShowGhost = checked[6];
                    PixelGramConfig.menuShowProxy = checked[7];
                    PixelGramConfig.save();
                    applyUiRefresh();
                })
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .show();
    }

    private void applyUiRefresh() {
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.mainUserInfoChanged);
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.dialogsNeedReload);
        if (LaunchActivity.instance != null) {
            LaunchActivity.instance.rebuildAllFragments(false);
        }
    }

    private void showBottomBarDialog() {
        android.app.Activity act = getParentActivity();
        if (act == null || act.isFinishing()) return;
        boolean ru = PixelGramUiHelper.isRu();
        String[] labels = ru
                ? new String[]{"Скрыть вкладку «Новости / Лента»", "Скрыть вкладку «Контакты»", "Скрыть вкладку «Звонки»", "Скрыть вкладку «Настройки»", "Скрыть вкладку «Профиль»"}
                : new String[]{"Hide News / Feed tab", "Hide Contacts tab", "Hide Calls tab", "Hide Settings tab", "Hide Profile tab"};
        boolean[] checked = new boolean[]{
                PixelGramConfig.hideNewsTab,
                PixelGramConfig.hideContactsTab,
                PixelGramConfig.hideCallsTab,
                PixelGramConfig.hideSettingsTab,
                PixelGramConfig.hideProfileTab
        };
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
                .setTitle(ru ? "Нижняя панель" : "Bottom Navigation Bar")
                .setView(box)
                .setPositiveButton(ru ? "Сохранить" : "Save", (d, w) -> {
                    PixelGramConfig.hideNewsTab = checked[0];
                    PixelGramConfig.hideContactsTab = checked[1];
                    PixelGramConfig.hideCallsTab = checked[2];
                    PixelGramConfig.hideSettingsTab = checked[3];
                    PixelGramConfig.hideProfileTab = checked[4];
                    PixelGramConfig.save();
                    applyUiRefresh();
                })
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .show();
    }

    @Override
    public void onActivityResultFragment(int requestCode, int resultCode, android.content.Intent data) {
        super.onActivityResultFragment(requestCode, resultCode, data);
        if (requestCode == 7301 && resultCode == android.app.Activity.RESULT_OK && data != null && data.getData() != null && getParentActivity() != null) {
            final android.net.Uri pickedUri = data.getData();
            final android.content.ContentResolver cr = getParentActivity().getContentResolver();
            final java.io.File filesDir = getParentActivity().getFilesDir();
            final int presetIdx = PixelGramConfig.customPresetIndex;
            org.telegram.messenger.Utilities.globalQueue.postRunnable(() -> {
                java.io.File target = new java.io.File(filesDir, "pixelgram_chat_bg_p" + presetIdx + ".jpg");
                java.io.File tmp = new java.io.File(filesDir, "pixelgram_chat_bg_p" + presetIdx + ".jpg.tmp");
                boolean ok = false;
                try (java.io.InputStream is = cr.openInputStream(pickedUri)) {
                    if (is != null) {
                        try (java.io.FileOutputStream fos = new java.io.FileOutputStream(tmp)) {
                            byte[] buf = new byte[8192];
                            int r;
                            long total = 0;
                            while ((r = is.read(buf)) != -1) {
                                total += r;
                                if (total > 20L * 1024L * 1024L) throw new java.io.IOException("BG too large");
                                fos.write(buf, 0, r);
                            }
                            fos.flush();
                            fos.getFD().sync();
                        }
                        if (tmp.renameTo(target)) {
                            ok = true;
                        } else {
                            tmp.delete();
                        }
                    }
                } catch (Throwable ignored) {
                    if (tmp.exists()) tmp.delete();
                }
                final boolean copied = ok;
                AndroidUtilities.runOnUIThread(() -> {
                    if (!copied || fragmentView == null || getParentActivity() == null) return;
                    PixelGramConfig.setChatBgImageForPreset(presetIdx, target.getAbsolutePath());
                    if (PixelGramConfig.customPresetIndex == presetIdx) {
                        PixelGramUiHelper.updateSettingsValueAt(listView, yougramGridRow,
                                PixelGramUiHelper.isRu() ? "Фон чата" : "Chat Background",
                                PixelGramUiHelper.isRu() ? "Картинка" : "Image", true);
                        refreshColorsAndPreview();
                    }
                });
            });
        }
    }

    private void showAccentPresetsDialog() {
        if (getParentActivity() == null) return;
        android.app.Activity act = getParentActivity();
        boolean ru = PixelGramUiHelper.isRu();
        M3SchemeGenerator.Roles curRoles = PixelGramUiHelper.getRoles();
        int currentSeed = M3SchemeGenerator.resolveEffectiveSeed() | 0xFF000000;

        final int[] presetColors = new int[]{
                0xFF917BBD, // Lavender (default)
                0xFFE06C75, // Coral
                0xFF3B82F6, // Ocean Blue
                0xFF0EA5E9, // Sky
                0xFF10B981, // Emerald
                0xFF65A30D, // Lime
                0xFFF59E0B, // Amber
                0xFFF97316, // Peach
                0xFFEC4899, // Pink
                0xFFE11D48, // Crimson
                0xFF6366F1, // Indigo
                0xFF64748B  // Graphite
        };
        final String[] presetNames = ru ? new String[]{
                "Лавандовый", "Коралловый", "Океан", "Небесный",
                "Изумрудный", "Лайм", "Янтарный", "Персиковый",
                "Розовый", "Малиновый", "Индиго", "Графит"
        } : new String[]{
                "Lavender", "Coral", "Ocean", "Sky",
                "Emerald", "Lime", "Amber", "Peach",
                "Pink", "Crimson", "Indigo", "Graphite"
        };

        android.widget.LinearLayout root = new android.widget.LinearLayout(act);
        root.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = AndroidUtilities.dp(16);
        root.setPadding(pad, AndroidUtilities.dp(8), pad, AndroidUtilities.dp(6));

        android.widget.LinearLayout tonesStrip = new android.widget.LinearLayout(act);
        tonesStrip.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        tonesStrip.setGravity(Gravity.CENTER_VERTICAL);
        TextView[] samples = new TextView[3];
        android.graphics.drawable.GradientDrawable[] shapes = new android.graphics.drawable.GradientDrawable[3];
        String[] labels = ru ? new String[]{"Кнопка", "Ссылка", "Чат ✓✓"} : new String[]{"Button", "Link", "Chat ✓✓"};
        for (int i = 0; i < samples.length; i++) {
            TextView sample = samples[i] = new TextView(act);
            sample.setText(labels[i]);
            sample.setGravity(Gravity.CENTER);
            sample.setSingleLine(true);
            sample.setTextSize(TypedValue.COMPLEX_UNIT_SP, M3Tokens.LABEL_LARGE);
            sample.setTypeface(AndroidUtilities.bold());
            shapes[i] = new android.graphics.drawable.GradientDrawable();
            shapes[i].setCornerRadius(AndroidUtilities.dp(i == 0 ? 20 : M3Tokens.CORNER_MEDIUM));
            sample.setBackground(shapes[i]);
            tonesStrip.addView(sample, LayoutHelper.createLinear(0, 40, 1f, 0, 0, i == 2 ? 0 : 6, 0));
        }
        final Runnable[] refreshPreviewRef = new Runnable[1];
        final int[] chosen = new int[]{currentSeed};
        refreshPreviewRef[0] = () -> {
            M3SchemeGenerator.Roles tr = M3SchemeGenerator.resolveRoles(
                    chosen[0], Theme.isCurrentThemeDark(), PixelGramConfig.m3Variant, PixelGramConfig.m3ContrastLevel, 0);
            shapes[0].setColor(tr.accentFill);
            samples[0].setTextColor(tr.onAccentFill);
            shapes[1].setColor(tr.surface);
            samples[1].setTextColor(tr.primary);
            shapes[2].setColor(tr.outBubble);
            samples[2].setTextColor(tr.onOutBubble);
        };
        refreshPreviewRef[0].run();
        root.addView(tonesStrip, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));

        final android.graphics.drawable.GradientDrawable[] ringBgs = new android.graphics.drawable.GradientDrawable[presetColors.length];
        android.widget.LinearLayout grid = new android.widget.LinearLayout(act);
        grid.setOrientation(android.widget.LinearLayout.VERTICAL);
        int cols = 4;
        for (int rowIdx = 0; rowIdx < (presetColors.length + cols - 1) / cols; rowIdx++) {
            android.widget.LinearLayout row = new android.widget.LinearLayout(act);
            row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            for (int c = 0; c < cols; c++) {
                int idx = rowIdx * cols + c;
                if (idx >= presetColors.length) {
                    row.addView(new View(act), LayoutHelper.createLinear(0, 1, 1f));
                    continue;
                }
                final int color = presetColors[idx] | 0xFF000000;
                android.widget.LinearLayout cell = new android.widget.LinearLayout(act);
                cell.setOrientation(android.widget.LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setPadding(AndroidUtilities.dp(4), AndroidUtilities.dp(8), AndroidUtilities.dp(4), AndroidUtilities.dp(8));

                View dot = new View(act);
                android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
                bg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                bg.setColor(color);
                if (color == currentSeed) {
                    bg.setStroke(AndroidUtilities.dp(3), curRoles.onSurface);
                } else {
                    bg.setStroke(AndroidUtilities.dp(1), Color.argb(45, 0, 0, 0));
                }
                ringBgs[idx] = bg;
                dot.setBackground(bg);
                cell.addView(dot, LayoutHelper.createLinear(38, 38));

                TextView label = new TextView(act);
                label.setText(presetNames[idx]);
                label.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11);
                label.setTextColor(curRoles.onSurfaceVariant);
                label.setGravity(Gravity.CENTER);
                label.setSingleLine(true);
                label.setEllipsize(android.text.TextUtils.TruncateAt.END);
                cell.addView(label, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 0));

                cell.setBackground(Theme.createRadSelectorDrawable(Theme.getColor(Theme.key_listSelector), 12, 12));
                cell.setOnClickListener(v -> {
                    chosen[0] = color;
                    for (int k = 0; k < presetColors.length; k++) {
                        boolean sel = (presetColors[k] | 0xFF000000) == color;
                        ringBgs[k].setStroke(AndroidUtilities.dp(sel ? 3 : 1), sel ? curRoles.onSurface : Color.argb(45, 0, 0, 0));
                    }
                    refreshPreviewRef[0].run();
                    PixelHaptics.tick(v);
                    PixelSoundEngine.playTap();
                });
                row.addView(cell, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));
            }
            grid.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }
        root.addView(grid, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        final AlertDialog[] dlgRef = new AlertDialog[1];
        TextView paletteBtn = new TextView(act);
        paletteBtn.setText(ru ? "🎨  Своя палитра (HEX / HSV)" : "🎨  Custom palette (HEX / HSV)");
        paletteBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        paletteBtn.setTypeface(AndroidUtilities.bold());
        paletteBtn.setGravity(Gravity.CENTER);
        paletteBtn.setTextColor(curRoles.primary);
        paletteBtn.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(11), AndroidUtilities.dp(14), AndroidUtilities.dp(11));
        android.graphics.drawable.GradientDrawable pbg = new android.graphics.drawable.GradientDrawable();
        pbg.setCornerRadius(AndroidUtilities.dp(14));
        pbg.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(curRoles.primary, 28));
        paletteBtn.setBackground(pbg);
        paletteBtn.setOnClickListener(v -> {
            PixelHaptics.tick(v);
            PixelSoundEngine.playMenu();
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            showPaletteColorPickerDialog();
        });
        root.addView(paletteBtn, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 12, 0, 2));

        dlgRef[0] = new AlertDialog.Builder(act)
                .setTitle(ru ? "Цвет акцента" : "Accent Color")
                .setView(root)
                .setPositiveButton(ru ? "Применить" : "Apply", (d, w) -> {
                    PixelGramConfig.customColorPrimary = 0;
                    PixelGramConfig.m3UseSystemAccent = false;
                    PixelGramConfig.m3Enabled = true;
                    PixelGramConfig.m3SeedColor = chosen[0] | 0xFF000000;
                    PixelGramConfig.save();
                    PixelHaptics.success();
                    PixelSoundEngine.playSuccess();
                    refreshColorsAndPreview();
                })
                .setNegativeButton(ru ? "Отмена" : "Cancel", null)
                .show();
    }

    private void showPaletteColorPickerDialog() {
        if (getParentActivity() == null) return;
        boolean ru = PixelGramUiHelper.isRu();
        final float[] hsv = new float[3];
        android.graphics.Color.colorToHSV(M3SchemeGenerator.resolveEffectiveSeed(), hsv);
        final int[] picked = new int[]{android.graphics.Color.HSVToColor(hsv)};
        final boolean[] updatingHex = new boolean[]{false};

        android.widget.LinearLayout root = new android.widget.LinearLayout(getParentActivity());
        root.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = AndroidUtilities.dp(18);
        root.setPadding(pad, AndroidUtilities.dp(12), pad, AndroidUtilities.dp(8));

        final EditText hexEdit = new EditText(getParentActivity());
        hexEdit.setSingleLine(true);
        hexEdit.setHint("#RRGGBB");
        hexEdit.setTextDirection(View.TEXT_DIRECTION_LTR);
        hexEdit.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        hexEdit.setText(String.format("#%06X", picked[0] & 0xFFFFFF));
        hexEdit.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));

        final View previewSwatch = new View(getParentActivity());
        previewSwatch.setBackgroundColor(picked[0]);

        final android.widget.LinearLayout tonesStrip = new android.widget.LinearLayout(getParentActivity());
        tonesStrip.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        tonesStrip.setGravity(Gravity.CENTER_VERTICAL);
        // A live example shows which colors are literal fills and which have adjusted contrast.
        final TextView[] samples = new TextView[3];
        final android.graphics.drawable.GradientDrawable[] shapes = new android.graphics.drawable.GradientDrawable[3];
        String[] labels = ru ? new String[]{"Кнопка", "Ссылка", "Чат ✓✓"} : new String[]{"Button", "Link", "Chat ✓✓"};
        for (int i = 0; i < samples.length; i++) {
            TextView sample = samples[i] = new TextView(getParentActivity());
            sample.setText(labels[i]);
            sample.setGravity(Gravity.CENTER);
            sample.setSingleLine(true);
            sample.setTextSize(TypedValue.COMPLEX_UNIT_SP, M3Tokens.LABEL_LARGE);
            sample.setTypeface(AndroidUtilities.bold());
            shapes[i] = new android.graphics.drawable.GradientDrawable();
            shapes[i].setCornerRadius(AndroidUtilities.dp(i == 0 ? 20 : M3Tokens.CORNER_MEDIUM));
            sample.setBackground(shapes[i]);
            tonesStrip.addView(sample, LayoutHelper.createLinear(0, 40, 1f, 0, 0, i == 2 ? 0 : 6, 0));
        }
        final Runnable refreshTones = () -> {
            M3SchemeGenerator.Roles tr = M3SchemeGenerator.resolveRoles(
                    picked[0], Theme.isCurrentThemeDark(), PixelGramConfig.m3Variant, PixelGramConfig.m3ContrastLevel, 0);
            shapes[0].setColor(tr.accentFill);
            samples[0].setTextColor(tr.onAccentFill);
            shapes[1].setColor(tr.surface);
            samples[1].setTextColor(tr.primary);
            shapes[2].setColor(tr.outBubble);
            samples[2].setTextColor(tr.onOutBubble);
        };
        refreshTones.run();

        final View svBox = new View(getParentActivity()) {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override
            protected void onDraw(@NonNull Canvas canvas) {
                int w = getWidth(), h = getHeight();
                if (w <= 0 || h <= 0) return;
                int hueColor = android.graphics.Color.HSVToColor(new float[]{hsv[0], 1f, 1f});
                p.setShader(new LinearGradient(0, 0, w, 0, Color.WHITE, hueColor, Shader.TileMode.CLAMP));
                canvas.drawRect(0, 0, w, h, p);
                p.setShader(new LinearGradient(0, 0, 0, h, Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP));
                canvas.drawRect(0, 0, w, h, p);
                p.setShader(null);
                float cx = hsv[1] * w;
                float cy = (1f - hsv[2]) * h;
                dot.setStyle(Paint.Style.STROKE);
                dot.setStrokeWidth(AndroidUtilities.dp(2.5f));
                dot.setColor(M3SchemeGenerator.contrastInkFor(picked[0]));
                float inset = AndroidUtilities.dp(10);
                canvas.drawCircle(Math.max(inset, Math.min(w - inset, cx)),
                        Math.max(inset, Math.min(h - inset, cy)), AndroidUtilities.dp(8), dot);
            }

            @Override
            public boolean onTouchEvent(MotionEvent ev) {
                if (ev.getAction() == MotionEvent.ACTION_DOWN || ev.getAction() == MotionEvent.ACTION_MOVE) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                    hsv[1] = Math.max(0f, Math.min(1f, ev.getX() / Math.max(1, getWidth())));
                    hsv[2] = Math.max(0f, Math.min(1f, 1f - ev.getY() / Math.max(1, getHeight())));
                    picked[0] = android.graphics.Color.HSVToColor(hsv);
                    previewSwatch.setBackgroundColor(picked[0]);
                    tonesStrip.removeCallbacks(refreshTones);
                    tonesStrip.postOnAnimation(refreshTones);
                    updatingHex[0] = true;
                    hexEdit.setText(String.format("#%06X", picked[0] & 0xFFFFFF));
                    updatingHex[0] = false;
                    invalidate();
                    return true;
                }
                return super.onTouchEvent(ev);
            }
        };
        root.addView(svBox, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 180));

        final View hueBar = new View(getParentActivity()) {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            final Paint ind = new Paint(Paint.ANTI_ALIAS_FLAG);
            final int[] hues = new int[]{Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED};

            @Override
            protected void onDraw(@NonNull Canvas canvas) {
                int w = getWidth(), h = getHeight();
                if (w <= 0 || h <= 0) return;
                p.setShader(new LinearGradient(0, 0, w, 0, hues, null, Shader.TileMode.CLAMP));
                canvas.drawRoundRect(new RectF(0, 0, w, h), h / 2f, h / 2f, p);
                p.setShader(null);
                float cx = (hsv[0] / 360f) * w;
                ind.setStyle(Paint.Style.STROKE);
                ind.setStrokeWidth(AndroidUtilities.dp(2.5f));
                ind.setColor(M3SchemeGenerator.contrastInkFor(Color.HSVToColor(new float[]{hsv[0], 1f, 1f})));
                canvas.drawCircle(Math.max(h / 2f, Math.min(w - h / 2f, cx)), h / 2f, h / 2f - AndroidUtilities.dp(2), ind);
            }

            @Override
            public boolean onTouchEvent(MotionEvent ev) {
                if (ev.getAction() == MotionEvent.ACTION_DOWN || ev.getAction() == MotionEvent.ACTION_MOVE) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                    hsv[0] = Math.max(0f, Math.min(359.9f, (ev.getX() / Math.max(1, getWidth())) * 360f));
                    picked[0] = android.graphics.Color.HSVToColor(hsv);
                    previewSwatch.setBackgroundColor(picked[0]);
                    tonesStrip.removeCallbacks(refreshTones);
                    tonesStrip.postOnAnimation(refreshTones);
                    updatingHex[0] = true;
                    hexEdit.setText(String.format("#%06X", picked[0] & 0xFFFFFF));
                    updatingHex[0] = false;
                    svBox.invalidate();
                    invalidate();
                    return true;
                }
                return super.onTouchEvent(ev);
            }
        };
        root.addView(hueBar, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 24, 0, 12, 0, 10));
        root.addView(tonesStrip, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        android.widget.LinearLayout hexRow = new android.widget.LinearLayout(getParentActivity());
        hexRow.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        hexRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
        hexRow.addView(previewSwatch, LayoutHelper.createLinear(36, 36, 0, 0, 12, 0));
        hexRow.addView(hexEdit, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        root.addView(hexRow);

        AlertDialog picker = new AlertDialog.Builder(getParentActivity())
                .setTitle(ru ? "Палитра цвета акцента" : "Accent Color Palette")
                .setView(root)
                .setPositiveButton(ru ? "Применить" : "Apply", (d, w) -> {
                    // A manual accent replaces the previous primary override only.
                    PixelGramConfig.customColorPrimary = 0;
                    PixelGramConfig.m3UseSystemAccent = false;
                    PixelGramConfig.m3Enabled = true;
                    PixelGramConfig.m3SeedColor = picked[0] | 0xFF000000;
                    PixelGramConfig.save();
                    PixelHaptics.success();
                    PixelSoundEngine.playSuccess();
                    refreshColorsAndPreview();
                })
                .setNegativeButton(ru ? "Отмена" : "Cancel", null)
                .show();
        View apply = picker.getButton(android.content.DialogInterface.BUTTON_POSITIVE);
        hexEdit.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(android.text.Editable s) {
                if (updatingHex[0]) return;
                String raw = s.toString().trim();
                if (raw.startsWith("#")) raw = raw.substring(1);
                boolean valid = raw.matches("[0-9a-fA-F]{6}");
                apply.setEnabled(valid);
                apply.setAlpha(valid ? 1f : 0.38f);
                hexEdit.setError(valid ? null : (ru ? "Нужно 6 символов HEX" : "Enter six hex digits"));
                if (!valid) return;
                int color = Color.parseColor("#" + raw);
                if (picked[0] == color) return; // Slider already updated HSV, including hue at zero saturation.
                picked[0] = color;
                Color.colorToHSV(color, hsv);
                previewSwatch.setBackgroundColor(color);
                refreshTones.run();
                svBox.invalidate();
                hueBar.invalidate();
            }
        });
    }

    private void showToneChoiceDialog(String title, String[] labels, int selectedIdx, int[][] swatches, org.telegram.messenger.Utilities.Callback<Integer> onPick) {
        if (getParentActivity() == null) return;
        android.app.Activity act = getParentActivity();
        M3SchemeGenerator.Roles r = PixelGramUiHelper.getRoles();
        android.widget.ScrollView scroll = new android.widget.ScrollView(act);
        android.widget.LinearLayout list = new android.widget.LinearLayout(act);
        list.setOrientation(android.widget.LinearLayout.VERTICAL);
        list.setPadding(AndroidUtilities.dp(8), AndroidUtilities.dp(4), AndroidUtilities.dp(8), AndroidUtilities.dp(4));
        scroll.addView(list);

        final AlertDialog[] dlgRef = new AlertDialog[1];
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            android.widget.LinearLayout row = new android.widget.LinearLayout(act);
            row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(11), AndroidUtilities.dp(16), AndroidUtilities.dp(11));

            android.widget.TextView tv = new android.widget.TextView(act);
            tv.setText((i == selectedIdx ? "✓  " : "    ") + labels[i]);
            tv.setTextSize(15);
            tv.setTypeface(i == selectedIdx ? AndroidUtilities.bold() : null);
            tv.setTextColor(i == selectedIdx ? r.primary : r.onSurface);
            row.addView(tv, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

            if (swatches != null && i < swatches.length && swatches[i] != null) {
                for (int c : swatches[i]) {
                    View dot = new View(act);
                    android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable();
                    gd.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                    gd.setColor(c);
                    gd.setStroke(AndroidUtilities.dp(1), 0x44888888);
                    dot.setBackground(gd);
                    row.addView(dot, LayoutHelper.createLinear(16, 16, 4, 0, 0, 0));
                }
            }

            row.setOnClickListener(v -> {
                PixelHaptics.tick(v);
                if (dlgRef[0] != null) dlgRef[0].dismiss();
                onPick.run(idx);
            });
            list.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }

        dlgRef[0] = new AlertDialog.Builder(act)
                .setTitle(title)
                .setView(scroll)
                .setNegativeButton(PixelGramUiHelper.isRu() ? "Отмена" : "Cancel", null)
                .create();
        dlgRef[0].show();
    }

    private void showHapticsTestDialog() {
        if (getParentActivity() == null) return;
        android.app.Activity act = getParentActivity();
        boolean ru = PixelGramUiHelper.isRu();
        M3SchemeGenerator.Roles r = PixelGramUiHelper.getRoles();

        android.widget.ScrollView scroll = new android.widget.ScrollView(act);
        android.widget.LinearLayout root = new android.widget.LinearLayout(act);
        root.setOrientation(android.widget.LinearLayout.VERTICAL);
        root.setPadding(AndroidUtilities.dp(18), AndroidUtilities.dp(8), AndroidUtilities.dp(18), AndroidUtilities.dp(8));
        scroll.addView(root);

        android.widget.TextView modeHdr = new android.widget.TextView(act);
        modeHdr.setText(ru ? "Выберите режим вибрации:" : "Select vibration mode:");
        modeHdr.setTextSize(13.5f);
        modeHdr.setTypeface(AndroidUtilities.bold());
        modeHdr.setTextColor(r.primary);
        root.addView(modeHdr, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));

        final int[] modeVals = new int[]{0, 1, 3, 2};
        final String[] modeNames = ru
                ? new String[]{"Чёткая (Crisp)", "Мягкая (Soft)", "Сильная (Strong)", "Выключена (Off)"}
                : new String[]{"Crisp", "Soft", "Strong", "Off"};
        final String[] shortNames = ru
                ? new String[]{"Чёткая", "Мягкая", "Выкл", "Сильная"}
                : new String[]{"Crisp", "Soft", "Off", "Strong"};

        final android.widget.TextView[] modeViews = new android.widget.TextView[modeVals.length];
        final android.widget.TextView holdBtn = new android.widget.TextView(act);
        final android.widget.TextView warnHint = new android.widget.TextView(act);
        warnHint.setTextSize(12.5f);
        warnHint.setGravity(Gravity.CENTER);
        warnHint.setTextColor(r.error);
        warnHint.setVisibility(View.GONE);
        warnHint.setText(ru ? "Сначала выберите режим вибрации выше" : "Select a vibration mode above first");

        final Runnable refreshModesUi = () -> {
            if (PixelGramConfig.pixelHapticMode != 2) {
                warnHint.setVisibility(View.GONE);
            }
            for (int i = 0; i < modeVals.length; i++) {
                boolean active = PixelGramConfig.pixelHapticMode == modeVals[i];
                modeViews[i].setText((active ? "✓  " : "    ") + modeNames[i]);
                modeViews[i].setTextColor(active ? r.onPrimary : r.onSurface);
                modeViews[i].setTypeface(active ? AndroidUtilities.bold() : null);
                android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
                bg.setColor(active ? r.primary : r.surfaceContainerHigh);
                bg.setCornerRadius(AndroidUtilities.dp(12));
                modeViews[i].setBackground(bg);
            }
            holdBtn.setText(ru ? "Нажмите и удерживайте для теста" : "Press and hold to test vibration");
            android.graphics.drawable.GradientDrawable cbg = new android.graphics.drawable.GradientDrawable();
            cbg.setColor(r.secondaryContainer);
            cbg.setCornerRadius(AndroidUtilities.dp(14));
            holdBtn.setTextColor(r.onSecondaryContainer);
            holdBtn.setBackground(cbg);
        };

        for (int i = 0; i < modeVals.length; i++) {
            final int m = modeVals[i];
            android.widget.TextView mv = new android.widget.TextView(act);
            mv.setTextSize(14.5f);
            mv.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(11), AndroidUtilities.dp(14), AndroidUtilities.dp(11));
            PixelMotion.attachPressSpring(mv);
            mv.setOnClickListener(v -> {
                PixelGramConfig.pixelHapticMode = m;
                PixelGramConfig.save();
                PixelGramUiHelper.updateSettingsValueAt(listView, pixelHapticRow,
                        ru ? "Сила вибрации" : "Vibration Strength",
                        shortNames[m], true);
                PixelHaptics.testStrength(m);
                refreshModesUi.run();
            });
            modeViews[i] = mv;
            root.addView(mv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 6));
        }

        holdBtn.setTextSize(14.5f);
        holdBtn.setTypeface(AndroidUtilities.bold());
        holdBtn.setGravity(Gravity.CENTER);
        holdBtn.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(15), AndroidUtilities.dp(14), AndroidUtilities.dp(15));
        holdBtn.setOnTouchListener((v, ev) -> {
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                if (v.getParent() != null) {
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (PixelGramConfig.pixelHapticMode == 2) {
                    warnHint.setVisibility(View.VISIBLE);
                    return true;
                }
                warnHint.setVisibility(View.GONE);
                v.setPressed(true);
                android.graphics.drawable.GradientDrawable cbg = new android.graphics.drawable.GradientDrawable();
                cbg.setColor(r.primary);
                cbg.setCornerRadius(AndroidUtilities.dp(14));
                holdBtn.setTextColor(r.onPrimary);
                holdBtn.setBackground(cbg);
                PixelHaptics.startContinuousTest(PixelGramConfig.pixelHapticMode);
                return true;
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (v.getParent() != null) {
                    v.getParent().requestDisallowInterceptTouchEvent(false);
                }
                v.setPressed(false);
                PixelHaptics.stopContinuousTest();
                refreshModesUi.run();
                return true;
            }
            return false;
        });
        root.addView(holdBtn, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 10, 0, 4));
        root.addView(warnHint, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 4));

        refreshModesUi.run();

        AlertDialog dlg = new AlertDialog.Builder(act)
                .setTitle(ru ? "Тест вибрации" : "Vibration Test")
                .setView(scroll)
                .setPositiveButton("OK", null)
                .create();
        dlg.setOnDismissListener(d -> PixelHaptics.stopContinuousTest());
        dlg.show();
    }

    private boolean isFirstInCard(int pos) {
        return pos == m3HeaderRow || pos == shapeHeaderRow || pos == pixelHeaderRow
                || pos == foldersHeaderRow || pos == chatsHeaderRow || pos == uiTweaksHeaderRow;
    }

    private boolean isLastInCard(int pos) {
        return pos == m3SpacerRow - 1 || pos == shapeSpacerRow - 1 || pos == pixelSpacerRow - 1
                || pos == foldersSpacerRow - 1 || pos == chatsSpacerRow - 1 || pos == endSpacerRow - 1;
    }

    private static final class ThemePreviewView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        ThemePreviewView(Context context) {
            super(context);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(AndroidUtilities.dp(196), MeasureSpec.EXACTLY));
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            super.onDraw(canvas);
            boolean isDark = Theme.isCurrentThemeDark();
            M3SchemeGenerator.Roles roles = M3SchemeGenerator.getCurrentRoles(isDark);
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            int margin = AndroidUtilities.dp(Math.max(4, PixelGramConfig.uiCardMarginDp));
            float cardR = AndroidUtilities.dp(PixelGramConfig.fullMaterialDesign ? 20 : Math.max(6, Math.min(32, PixelGramConfig.uiCardRadiusDp)));
            rect.set(margin, AndroidUtilities.dp(8), w - margin, h);

            paint.setShader(null);
            float cardAlpha = PixelGramConfig.fullMaterialDesign ? 1f : 1f - (Math.max(0, Math.min(100, PixelGramConfig.uiTransparency)) / 100f) * 0.30f;
            paint.setColor(Theme.multAlpha(roles.cardBg, cardAlpha));
            canvas.drawRoundRect(rect, cardR, cardR, paint);

            if (!PixelGramConfig.fullMaterialDesign && (PixelGramConfig.chatBgMode == 1 || PixelGramConfig.yougramChatGrid)) {
                canvas.save();
                android.graphics.Path clip = new android.graphics.Path();
                clip.addRoundRect(rect, cardR, cardR, android.graphics.Path.Direction.CW);
                canvas.clipPath(clip);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(AndroidUtilities.dp(0.8f));
                paint.setColor(isDark ? 0x16FFFFFF : 0x10000000);
                float step = AndroidUtilities.dp(18);
                for (float gx = rect.left + step; gx < rect.right; gx += step) {
                    canvas.drawLine(gx, rect.top, gx, rect.bottom, paint);
                }
                for (float gy = rect.top + step; gy < rect.bottom; gy += step) {
                    canvas.drawLine(rect.left, gy, rect.right, gy, paint);
                }
                paint.setStyle(Paint.Style.FILL);
                canvas.restore();
            }

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(AndroidUtilities.dp(1));
            paint.setColor((roles.outlineVariant & 0x00FFFFFF) | (PixelGramConfig.uiTransparency >= 35 ? 0x77000000 : 0x44000000));
            canvas.drawRoundRect(rect, cardR, cardR, paint);
            paint.setStyle(Paint.Style.FILL);

            float avSize = AndroidUtilities.dp(36);
            float avLeft = margin + AndroidUtilities.dp(14);
            float avTop = AndroidUtilities.dp(20);
            paint.setShader(new LinearGradient(avLeft, avTop, avLeft + avSize, avTop + avSize,
                    roles.primary, roles.tertiary, Shader.TileMode.CLAMP));
            if (!AvatarShapeHelper.drawAvatarShape(canvas, avLeft, avTop, avLeft + avSize, avTop + avSize, paint)) {
                canvas.drawCircle(avLeft + avSize * 0.5f, avTop + avSize * 0.5f, avSize * 0.5f, paint);
            }
            paint.setShader(null);

            textPaint.setTypeface(Typeface.DEFAULT_BOLD);
            textPaint.setTextSize(AndroidUtilities.dp(14.5f));
            textPaint.setColor(roles.onSurface);
            canvas.drawText("PixelGram", avLeft + avSize + AndroidUtilities.dp(10), avTop + AndroidUtilities.dp(15), textPaint);

            textPaint.setTypeface(Typeface.DEFAULT);
            textPaint.setTextSize(AndroidUtilities.dp(11.5f));
            textPaint.setColor(roles.primary);
            boolean ru = PixelGramUiHelper.isRu();
            String vName = VARIANT_NAMES[Math.max(0, Math.min(VARIANT_NAMES.length - 1, PixelGramConfig.m3Variant))];
            String tag = vName + (PixelGramConfig.fullMaterialDesign ? " · MD3" : " · " + PixelGramConfig.uiTransparency + "%");
            canvas.drawText((ru ? "в сети · " : "online · ") + tag,
                    avLeft + avSize + AndroidUtilities.dp(10), avTop + AndroidUtilities.dp(31), textPaint);

            float bubbleR = AndroidUtilities.dp(PixelGramConfig.fullMaterialDesign ? 20 : Math.max(6, Math.min(24, SharedConfig.bubbleRadius)));

            float inTop = AndroidUtilities.dp(66);
            float inH = AndroidUtilities.dp(36);
            float inRight = Math.min(w - margin - AndroidUtilities.dp(56), avLeft + AndroidUtilities.dp(200));
            rect.set(avLeft, inTop, inRight, inTop + inH);
            paint.setColor(roles.inBubble);
            canvas.drawRoundRect(rect, bubbleR, bubbleR, paint);

            textPaint.setTextSize(AndroidUtilities.dp(13));
            textPaint.setColor(roles.onInBubble);
            canvas.drawText(ru ? "Предпросмотр темы" : "Theme preview",
                    avLeft + AndroidUtilities.dp(14), inTop + AndroidUtilities.dp(22.5f), textPaint);

            float outTop = AndroidUtilities.dp(108);
            float outH = AndroidUtilities.dp(36);
            float outRight = w - margin - AndroidUtilities.dp(14);
            float outLeft = Math.max(margin + AndroidUtilities.dp(56), outRight - AndroidUtilities.dp(205));
            rect.set(outLeft, outTop, outRight, outTop + outH);
            paint.setColor(roles.outBubble);
            canvas.drawRoundRect(rect, bubbleR, bubbleR, paint);

            textPaint.setColor(roles.onOutBubble);
            canvas.drawText(ru ? "Плавно, ярко, по-твоему ✓✓" : "Smooth, clean & yours ✓✓",
                    outLeft + AndroidUtilities.dp(14), outTop + AndroidUtilities.dp(22.5f), textPaint);

            int[] swatches = new int[]{
                    roles.accentFill, roles.primary, roles.primaryContainer, roles.secondary, roles.tertiary, roles.surfaceContainerHigh
            };
            float dotR = AndroidUtilities.dp(9.5f);
            float dotY = h - AndroidUtilities.dp(20);
            float spacing = AndroidUtilities.dp(28);
            float startX = (w - (swatches.length - 1) * spacing) * 0.5f;
            for (int i = 0; i < swatches.length; i++) {
                float cx = startX + i * spacing;
                paint.setColor(swatches[i]);
                canvas.drawCircle(cx, dotY, dotR, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(AndroidUtilities.dp(1));
                paint.setColor((roles.outlineVariant & 0x00FFFFFF) | 0x88000000);
                canvas.drawCircle(cx, dotY, dotR, paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }
    }

    private SeekBar createMetricBar(Context context) {
        SeekBar bar = new SeekBar(context);
        if (PixelGramConfig.fullMaterialDesign) {
            android.graphics.drawable.GradientDrawable thumb = new android.graphics.drawable.GradientDrawable();
            thumb.setSize(AndroidUtilities.dp(4), AndroidUtilities.dp(36));
            thumb.setCornerRadius(AndroidUtilities.dp(2));
            thumb.setColor(PixelGramUiHelper.getRoles().primary);
            bar.setThumb(thumb);
            bar.setThumbOffset(AndroidUtilities.dp(2));
            bar.setMinimumHeight(AndroidUtilities.dp(48));
            bar.setSplitTrack(true);
        }
        return bar;
    }

    private final class TransparencySliderCell extends LinearLayout {
        private final TextView titleView;
        private final TextView valueView;
        private final SeekBar seekBar;
        private boolean updating;

        TransparencySliderCell(Context context) {
            super(context);
            setOrientation(VERTICAL);
            setPadding(AndroidUtilities.dp(21), AndroidUtilities.dp(10), AndroidUtilities.dp(21), AndroidUtilities.dp(12));

            LinearLayout topRow = new LinearLayout(context);
            topRow.setOrientation(HORIZONTAL);
            topRow.setGravity(Gravity.CENTER_VERTICAL);

            titleView = new TextView(context);
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
            titleView.setSingleLine();
            titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
            topRow.addView(titleView, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 0, 0, 12, 0));

            valueView = new TextView(context);
            valueView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
            valueView.setSingleLine();
            topRow.addView(valueView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
            addView(topRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 4));

            seekBar = createMetricBar(context);
            seekBar.setMax(100);
            seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                    updateTextLabel(progress);
                    if (fromUser && !updating) {
                        PixelGramConfig.uiTransparency = progress;
                        if (previewView != null) {
                            previewView.invalidate();
                        }
                    }
                }

                @Override
                public void onStartTrackingTouch(SeekBar bar) {
                    PixelHaptics.tick(bar);
                }

                @Override
                public void onStopTrackingTouch(SeekBar bar) {
                    PixelGramConfig.uiTransparency = bar.getProgress();
                    PixelGramConfig.m3Enabled = true;
                    PixelGramConfig.save();
                    PixelHaptics.tick(bar);
                    refreshColorsAndPreview();
                }
            });
            addView(seekBar, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }

        void bind() {
            M3SchemeGenerator.Roles roles = PixelGramUiHelper.getRoles();
            boolean ru = PixelGramUiHelper.isRu();
            titleView.setText(ru ? "Прозрачность стекла" : "Glass Transparency");
            titleView.setTextColor(roles.onSurface);
            valueView.setTextColor(roles.primary);
            ColorStateList tint = ColorStateList.valueOf(roles.primary);
            seekBar.setThumbTintList(tint);
            seekBar.setProgressTintList(tint);
            seekBar.setProgressBackgroundTintList(ColorStateList.valueOf((roles.outline & 0x00FFFFFF) | 0x55000000));
            updating = true;
            seekBar.setProgress(Math.max(0, Math.min(100, PixelGramConfig.uiTransparency)));
            updating = false;
            updateTextLabel(PixelGramConfig.uiTransparency);
        }

        private void updateTextLabel(int val) {
            boolean ru = PixelGramUiHelper.isRu();
            if (val <= 2) {
                valueView.setText(ru ? "Непрозрачно (0%)" : "Opaque (0%)");
            } else if (val >= 70) {
                valueView.setText((ru ? "Жидкое стекло (" : "Liquid Glass (") + val + "%)");
            } else {
                valueView.setText((ru ? "Стекло (" : "Frosted (") + val + "%)");
            }
        }
    }

    private final class MetricSliderCell extends LinearLayout {
        private final TextView titleView;
        private final TextView valueView;
        private final SeekBar seekBar;
        private boolean updating;
        private int boundPosition = -1;

        MetricSliderCell(Context context) {
            super(context);
            setOrientation(VERTICAL);
            setPadding(AndroidUtilities.dp(21), AndroidUtilities.dp(8), AndroidUtilities.dp(21), AndroidUtilities.dp(10));

            LinearLayout topRow = new LinearLayout(context);
            topRow.setOrientation(HORIZONTAL);
            topRow.setGravity(Gravity.CENTER_VERTICAL);

            titleView = new TextView(context);
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15.5f);
            topRow.addView(titleView, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

            valueView = new TextView(context);
            valueView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
            valueView.setTypeface(Typeface.DEFAULT_BOLD);
            topRow.addView(valueView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
            addView(topRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 4));

            seekBar = createMetricBar(context);
            seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                    if (!fromUser || updating) return;
                    applySliderValue(progress, false);
                }

                @Override
                public void onStartTrackingTouch(SeekBar bar) {
                    PixelHaptics.tick(bar);
                }

                @Override
                public void onStopTrackingTouch(SeekBar bar) {
                    applySliderValue(bar.getProgress(), true);
                    PixelHaptics.tick(bar);
                }
            });
            addView(seekBar, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }

        private void applySliderValue(int progress, boolean commit) {
            if (boundPosition == avatarRadiusRow) {
                PixelGramConfig.avatarShape = AvatarShapeHelper.SHAPE_CUSTOM;
                PixelGramConfig.avatarCornerRadius = Math.max(0, Math.min(50, progress));
                valueView.setText(PixelGramConfig.avatarCornerRadius + "%");
                if (previewView != null) previewView.invalidate();
                if (commit) {
                    AvatarShapeHelper.clearCache();
                    PixelGramConfig.save();
                    updateShapeLabel();
                    if (LaunchActivity.instance != null) {
                        LaunchActivity.instance.rebuildAllFragments(false);
                    }
                }
            } else if (boundPosition == bubbleRadiusRow) {
                int r = 6 + Math.max(0, Math.min(18, progress));
                org.telegram.messenger.SharedConfig.bubbleRadius = r;
                valueView.setText(r + " dp");
                if (previewView != null) previewView.invalidate();
                if (commit) {
                    PixelGramConfig.setBubbleRadius(r);
                    NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.didSetNewTheme, Theme.isCurrentThemeDark(), false);
                }
            } else if (boundPosition == cardRadiusRow) {
                int cr = 4 + Math.max(0, Math.min(28, progress));
                PixelGramConfig.uiCardRadiusDp = cr;
                valueView.setText(cr + " dp");
                if (previewView != null) previewView.invalidate();
                if (commit) {
                    PixelGramConfig.save();
                    refreshColorsAndPreview();
                }
            } else if (boundPosition == cardMarginRow) {
                int cm = Math.max(0, Math.min(20, progress));
                PixelGramConfig.uiCardMarginDp = cm;
                valueView.setText(cm + " dp");
                if (previewView != null) previewView.invalidate();
                if (commit) {
                    PixelGramConfig.save();
                    refreshColorsAndPreview();
                }
            }
        }

        private void updateShapeLabel() {
            boolean ru = PixelGramUiHelper.isRu();
            String customName = ru ? "Свой радиус" : "Custom Radius";
            PixelGramUiHelper.updateSettingsValueAt(listView, avatarShapeRow,
                    ru ? "Форма аватаров" : "Avatar Shape", customName, true);
        }

        void bind(int position) {
            this.boundPosition = position;
            M3SchemeGenerator.Roles roles = PixelGramUiHelper.getRoles();
            boolean ru = PixelGramUiHelper.isRu();
            titleView.setTextColor(roles.onSurface);
            valueView.setTextColor(roles.primary);
            ColorStateList tint = ColorStateList.valueOf(roles.primary);
            seekBar.setThumbTintList(tint);
            seekBar.setProgressTintList(tint);
            seekBar.setProgressBackgroundTintList(ColorStateList.valueOf((roles.outline & 0x00FFFFFF) | 0x55000000));
            updating = true;
            if (position == avatarRadiusRow) {
                titleView.setText(ru ? "Радиус аватара" : "Avatar Radius");
                seekBar.setMax(50);
                int v = Math.max(0, Math.min(50, PixelGramConfig.avatarCornerRadius));
                seekBar.setProgress(v);
                valueView.setText(v + "%");
            } else if (position == bubbleRadiusRow) {
                titleView.setText(ru ? "Скругление пузырей" : "Bubble Radius");
                seekBar.setMax(18);
                int r = Math.max(6, Math.min(24, SharedConfig.bubbleRadius));
                seekBar.setProgress(r - 6);
                valueView.setText(r + " dp");
            } else if (position == cardRadiusRow) {
                titleView.setText(ru ? "Скругление карточек" : "Card Radius");
                seekBar.setMax(28);
                int cr = Math.max(4, Math.min(32, PixelGramConfig.uiCardRadiusDp));
                seekBar.setProgress(cr - 4);
                valueView.setText(cr + " dp");
            } else if (position == cardMarginRow) {
                titleView.setText(ru ? "Отступы карточек" : "Card Margins");
                seekBar.setMax(20);
                int cm = Math.max(0, Math.min(20, PixelGramConfig.uiCardMarginDp));
                seekBar.setProgress(cm);
                valueView.setText(cm + " dp");
            }
            updating = false;
        }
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
            if (position == previewRow) return TYPE_PREVIEW;
            if (position == m3HeaderRow || position == shapeHeaderRow || position == pixelHeaderRow
                    || position == foldersHeaderRow || position == chatsHeaderRow || position == uiTweaksHeaderRow) {
                return TYPE_HEADER;
            }
            if (position == previewSpacerRow || position == m3SpacerRow
                    || position == shapeSpacerRow || position == pixelSpacerRow
                    || position == foldersSpacerRow || position == chatsSpacerRow || position == endSpacerRow) {
                return TYPE_SPACER;
            }
            if (position == transparencyRow) {
                return TYPE_TRANSPARENCY;
            }
            if (position == avatarRadiusRow || position == bubbleRadiusRow
                    || position == cardRadiusRow || position == cardMarginRow) {
                return TYPE_SLIDER;
            }
            if (position == darkModeRow || position == systemColorRow || position == m3EnableRow || position == monochromeIconsRow || position == themedIconRow
                    || position == yougramSnowRow || position == snowEverywhereRow
                    || position == pixelSoundsRow || position == pixelMotionRow
                    || position == folderStrokeRow || position == folderHideUnreadRow || position == hideAllChatsRow
                    || position == hideBubbleTailRow || position == timeWithSecondsRow
                    || position == centerTitleRow || position == hideFabRow
                    || position == hideSearchRow || position == downloadBadgeRow
                    || position == tabStrokeRow || position == hideUnreadRow
                    || position == foldersBottomRow || position == onlineStatusRow
                    || position == dontRoundNumbersRow) {
                return TYPE_CHECK;
            }
            return TYPE_SETTINGS;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view;
            switch (viewType) {
                case TYPE_PREVIEW:
                    previewView = new ThemePreviewView(mContext);
                    PixelMotion.attachPressSpring(previewView);
                    view = previewView;
                    break;
                case TYPE_HEADER:
                    view = new HeaderCell(mContext);
                    break;
                case TYPE_TRANSPARENCY:
                    view = new TransparencySliderCell(mContext);
                    break;
                case TYPE_SLIDER:
                    view = new MetricSliderCell(mContext);
                    break;
                case TYPE_SETTINGS:
                    view = new TextSettingsCell(mContext);
                    PixelMotion.attachPressSpring(view);
                    break;
                case TYPE_SPACER:
                    View spacer = new View(mContext);
                    spacer.setLayoutParams(new RecyclerView.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(12)));
                    return new RecyclerListView.Holder(spacer);
                case TYPE_CHECK:
                default:
                    view = new TextCheckCell(mContext);
                    PixelMotion.attachPressSpring(view);
                    break;
            }
            view.setLayoutParams(new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return new RecyclerListView.Holder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            boolean ru = PixelGramUiHelper.isRu();
            int type = holder.getItemViewType();
            if (type == TYPE_HEADER || type == TYPE_CHECK || type == TYPE_SETTINGS
                    || type == TYPE_TRANSPARENCY || type == TYPE_SLIDER) {
                PixelGramUiHelper.styleCardItem(holder.itemView, isFirstInCard(position), isLastInCard(position));
            }
            boolean div = !isLastInCard(position);

            if (type == TYPE_HEADER) {
                HeaderCell cell = (HeaderCell) holder.itemView;
                if (position == m3HeaderRow) cell.setText(ru ? "Темы и внешний вид" : "Themes & Appearance");
                else if (position == shapeHeaderRow) cell.setText(ru ? "Интерфейс и формы" : "Interface & Shapes");
                else if (position == pixelHeaderRow) cell.setText(ru ? "Вибрация, звуки и анимации" : "Vibration, Sounds & Motion");
                else if (position == foldersHeaderRow) cell.setText(ru ? "Папки" : "Folders");
                else if (position == chatsHeaderRow) cell.setText(ru ? "Чаты и сообщения" : "Chats & Messages");
                else if (position == uiTweaksHeaderRow) cell.setText(ru ? "Нижняя панель и остальное" : "Bottom Bar & Other");
            } else if (type == TYPE_TRANSPARENCY) {
                ((TransparencySliderCell) holder.itemView).bind();
            } else if (type == TYPE_SLIDER) {
                ((MetricSliderCell) holder.itemView).bind(position);
            } else if (type == TYPE_CHECK) {
                TextCheckCell cell = (TextCheckCell) holder.itemView;
                if (position == darkModeRow) {
                    cell.setTextAndCheck(ru ? "Тёмный режим" : "Dark Mode", Theme.isCurrentThemeDark(), div);
                } else if (position == systemColorRow) {
                    cell.setTextAndCheck(ru ? "Системный цвет" : "System color", PixelGramConfig.useSystemColor(), div);
                } else if (position == m3EnableRow) {
                    cell.setTextAndCheck(ru ? "Палитра Material You" : "Material You Palette",
                            PixelGramConfig.m3Enabled, div);
                } else if (position == monochromeIconsRow) {
                    cell.setTextAndCheck(ru ? "Однотон интерфейса" : "Monochrome UI icons",
                            PixelGramConfig.monochromeUiIcons, div);
                } else if (position == themedIconRow) {
                    cell.setTextAndCheck(ru ? "Иконка под тему" : "Themed app icon",
                            PixelGramConfig.uiThemedIcon, div);
                } else if (position == yougramSnowRow) {
                    cell.setTextAndCheck(ru ? "Снежинки в шапке и историях" : "Snowfall in headers & stories",
                            PixelGramConfig.yougramSnowfall, div);
                } else if (position == snowEverywhereRow) {
                    cell.setTextAndCheck(ru ? "Снежинки везде" : "Snowfall everywhere",
                            PixelGramConfig.snowEverywhere, div);
                } else if (position == pixelSoundsRow) {
                    cell.setTextAndCheck(ru ? "Звуки интерфейса" : "UI Sounds",
                            PixelGramConfig.pixelSoundsEnabled, div);
                } else if (position == pixelMotionRow) {
                    cell.setTextAndCheck(ru ? "Пружинные анимации" : "Spring Motion",
                            PixelGramConfig.pixelMotionEnabled, div);
                } else if (position == folderStrokeRow) {
                    cell.setTextAndCheck(ru ? "Обводка индикатора папок" : "Folder indicator outline",
                            PixelGramConfig.folderIndicatorStroke, div);
                } else if (position == folderHideUnreadRow) {
                    cell.setTextAndCheck(ru ? "Скрыть непрочитанные в папках" : "Hide unread count on folders",
                            PixelGramConfig.folderHideUnread, div);
                } else if (position == hideAllChatsRow) {
                    cell.setTextAndCheck(ru ? "Скрыть вкладку «Все чаты»" : "Hide \"All Chats\" tab",
                            PixelGramConfig.hideAllChatsTab, div);
                } else if (position == hideBubbleTailRow) {
                    cell.setTextAndCheck(ru ? "Убрать хвостик пузырей" : "Hide bubble tail",
                            PixelGramConfig.hideBubbleTail, div);
                } else if (position == timeWithSecondsRow) {
                    cell.setTextAndCheck(ru ? "Время с секундами" : "Show time with seconds",
                            PixelGramConfig.timeWithSeconds, div);
                } else if (position == centerTitleRow) {
                    cell.setTextAndCheck(ru ? "Заголовок по центру" : "Center header title",
                            PixelGramConfig.centerActionBarTitle, div);
                } else if (position == hideFabRow) {
                    cell.setTextAndCheck(ru ? "Скрыть плавающую кнопку" : "Hide floating button",
                            PixelGramConfig.hideFloatingButton, div);
                } else if (position == hideSearchRow) {
                    cell.setTextAndCheck(ru ? "Скрыть панель поиска" : "Hide search bar",
                            PixelGramConfig.hideSearchBar, div);
                } else if (position == downloadBadgeRow) {
                    cell.setTextAndCheck(ru ? "Показывать значок загрузки" : "Show download badge",
                            PixelGramConfig.showDownloadBadge, div);
                } else if (position == tabStrokeRow) {
                    cell.setTextAndCheck(ru ? "Обводка активной вкладки" : "Bottom bar indicator outline",
                            PixelGramConfig.tabIndicatorStroke, div);
                } else if (position == hideUnreadRow) {
                    cell.setTextAndCheck(ru ? "Скрыть число непрочитанных" : "Hide unread count",
                            PixelGramConfig.hideUnreadCount, div);
                } else if (position == foldersBottomRow) {
                    cell.setTextAndCheck(ru ? "Переместить папки вниз" : "Move folders to bottom",
                            PixelGramConfig.foldersAtBottom, div);
                } else if (position == onlineStatusRow) {
                    cell.setTextAndCheck(ru ? "Онлайн-статус в чатах" : "Show online dot in chat list",
                            PixelGramConfig.showOnlineStatusInDialogs, div);
                } else if (position == dontRoundNumbersRow) {
                    cell.setTextAndCheck(ru ? "Не округлять числа" : "Do not round numbers",
                            PixelGramConfig.dontRoundNumbers, div);
                }
            } else if (type == TYPE_SETTINGS) {
                TextSettingsCell cell = (TextSettingsCell) holder.itemView;
                cell.setTextColor(Theme.getColor((position == resetThemeColorsRow || position == resetPresetRow) ? Theme.key_text_RedBold : Theme.key_windowBackgroundWhiteBlackText));
                if (position == customPresetRow) {
                    String[] presetLabels = ru ? CUSTOM_PRESET_LABELS_RU : CUSTOM_PRESET_LABELS_EN;
                    String activeName = presetLabels[Math.max(0, Math.min(presetLabels.length - 1, PixelGramConfig.customPresetIndex))];
                    cell.setTextAndValue(ru ? "Пресет кастома" : "Custom preset", activeName, div);
                } else if (position == m3VariantRow) {
                    String v = VARIANT_NAMES[Math.max(0, Math.min(VARIANT_NAMES.length - 1, PixelGramConfig.m3Variant))];
                    cell.setTextAndValue(ru ? "Темы" : "Themes", v, div);
                } else if (position == m3ContrastRow) {
                    String c = String.format(Locale.US, "%.1f", PixelGramConfig.m3ContrastLevel);
                    cell.setTextAndValue(ru ? "Контрастность M3" : "M3 Contrast", c, div);
                } else if (position == settingsLayoutRow) {
                    cell.setTextAndValue(ru ? "Вид настроек" : "Settings layout",
                            PixelGramConfig.classicTelegramSettings ? "Telegram" : "PixelGram", div);
                } else if (position == designRow) {
                    cell.setTextAndValue(ru ? "Дизайн" : "Design", PixelGramConfig.fullMaterialDesign
                            ? (ru ? "Полный Material Design" : "Full Material Design")
                            : (ru ? "Обычный дизайн" : "Regular design"), div);
                } else if (position == m3SeedRow) {
                    String hex = String.format("#%06X", M3SchemeGenerator.resolveEffectiveSeed() & 0xFFFFFF);
                    cell.setTextAndValue(ru ? "Акцент" : "Accent", hex, div);
                } else if (position == elementColorsRow) {
                    cell.setTextAndValue(ru ? "Цвета кнопок и элементов" : "Button & Element Colors",
                            ru ? "Настроить" : "Edit", div);
                } else if (position == avatarShapeRow) {
                    String[] shapes = ru
                            ? new String[]{"Свой радиус", "Круг", "Квадрат", "Печенье", "Подсолнух", "Клевер", "Шестиугольник"}
                            : new String[]{"Custom Radius", "Circle", "Square", "Cookie", "Sunflower", "Clover", "Hexagon"};
                    String v = shapes[Math.max(0, Math.min(shapes.length - 1, PixelGramConfig.avatarShape))];
                    cell.setTextAndValue(ru ? "Форма аватаров" : "Avatar Shape", v, div);
                } else if (position == pixelHapticRow) {
                    String[] haptics = ru
                            ? new String[]{"Чёткая", "Мягкая", "Выкл", "Сильная"}
                            : new String[]{"Crisp", "Soft", "Off", "Strong"};
                    int hi = Math.max(0, Math.min(3, PixelGramConfig.pixelHapticMode));
                    cell.setTextAndValue(ru ? "Сила вибрации" : "Vibration Strength", haptics[hi], div);
                } else if (position == pixelHapticTestRow) {
                    cell.setTextAndValue(ru ? "Тест вибрации" : "Vibration Test",
                            ru ? "Открыть" : "Open", div);
                } else if (position == pixelSoundVolRow) {
                    cell.setTextAndValue(ru ? "Громкость звуков" : "Sound Volume", PixelGramConfig.pixelSoundVolume + "%", div);
                } else if (position == pixelMotionSpeedRow) {
                    cell.setTextAndValue(ru ? "Скорость анимаций" : "Animation Speed", PixelGramConfig.pixelMotionSpeed + "%", div);
                } else if (position == folderViewModeRow) {
                    String[] opts = ru ? new String[]{"Значки и названия", "Только значки", "Только названия"}
                            : new String[]{"Icons & Labels", "Icons only", "Labels only"};
                    cell.setTextAndValue(ru ? "Показывать на папках" : "Folder tabs display",
                            opts[Math.max(0, Math.min(opts.length - 1, PixelGramConfig.folderViewMode))], div);
                } else if (position == yougramGridRow) {
                    String[] bgNames = ru
                            ? new String[]{"Стандарт", "Сетка", "Градиент", "Однотон", "Точки", "Диагональ", "Волны", "Картинка", "Узор круги"}
                            : new String[]{"Default", "Grid", "Gradient", "Solid", "Dots", "Diagonal", "Waves", "Image", "Circles"};
                    int m = Math.max(0, Math.min(bgNames.length - 1, PixelGramConfig.chatBgMode));
                    cell.setTextAndValue(ru ? "Фон чата" : "Chat Background", bgNames[m] + (PixelGramConfig.chatSnowfall ? "  ❄" : ""), div);
                } else if (position == tabViewModeRow) {
                    String[] opts = ru ? new String[]{"Названия и значки", "Только значки", "Только названия"}
                            : new String[]{"Labels & Icons", "Icons only", "Labels only"};
                    cell.setTextAndValue(ru ? "Вид вкладок" : "Bottom bar style",
                            opts[Math.max(0, Math.min(opts.length - 1, PixelGramConfig.tabViewMode))], div);
                } else if (position == bottomBarRow) {
                    cell.setText(ru ? "Настройки нижней панели" : "Bottom bar settings", div);
                } else if (position == threeDotsMenuRow) {
                    cell.setText(ru ? "Меню трёх точек (чаты)" : "Chats 3-dot menu", div);
                } else if (position == resetPresetRow) {
                    cell.setTextColor(Theme.getColor(Theme.key_text_RedBold));
                    cell.setText(ru ? "Сбросить текущий пресет" : "Reset current preset", div);
                } else if (position == resetThemeColorsRow) {
                    cell.setTextColor(Theme.getColor(Theme.key_text_RedBold));
                    cell.setText(ru ? "Сбросить цвета темы" : "Reset theme colors", div);
                }
            }
        }
    }
}
