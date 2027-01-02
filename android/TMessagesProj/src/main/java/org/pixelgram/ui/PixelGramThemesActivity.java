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
    private int designRow, materialComponentsToggleRow, settingsLayoutRow, systemColorRow;
    private int matSettingsRow, matChatListRow, matChatsRow, matProfileRow, matFoldersRow, matControlsRow, matMediaRow;
    private boolean materialComponentsExpanded = false;

    public PixelGramThemesActivity() {
        super();
    }

    public PixelGramThemesActivity(boolean expandComponents) {
        super();
        this.materialComponentsExpanded = expandComponents;
    }
    private int m3EnableRow;
    private int m3VariantRow;
    private int m3ContrastRow;
    private int m3SeedRow;
    private int transparencyRow;
    private int elementColorsRow;
    private int profileBannerRow;
    private int profileBadgeRow;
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
    private int scrollMotionBlurRow;
    private int scrollMotionBlurStrengthRow;
    private int animSlidingPillRow;
    private int animSpringMessagesRow;
    private int animReactionBounceRow;
    private int animSoftRevealRow;
    private int animSpringPageDownRow;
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
    private int headerTitleRow;
    private int hideFabRow;
    private int hideSearchRow;
    private int downloadBadgeRow;
    private int tabViewModeRow;
    private int tabStrokeRow;
    private int hideUnreadRow;
    private int bottomBarRow;
    private int threeDotsMenuRow;
    private int chatThreeDotsMenuRow;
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
        materialComponentsToggleRow = rowCount++;
        if (materialComponentsExpanded) {
            matSettingsRow = rowCount++;
            matChatListRow = rowCount++;
            matChatsRow = rowCount++;
            matProfileRow = rowCount++;
            matFoldersRow = rowCount++;
            matControlsRow = rowCount++;
            matMediaRow = rowCount++;
        } else {
            matSettingsRow = matChatListRow = matChatsRow = matProfileRow = matFoldersRow = matControlsRow = matMediaRow = -1;
        }
        settingsLayoutRow = rowCount++;
        m3EnableRow = PixelGramConfig.fullMaterialDesign ? -1 : rowCount++;
        m3VariantRow = rowCount++;
        m3ContrastRow = rowCount++;
        m3SeedRow = rowCount++;
        systemColorRow = android.os.Build.VERSION.SDK_INT >= 31 ? rowCount++ : -1;
        transparencyRow = PixelGramConfig.useMaterialSettings() ? -1 : rowCount++;
        elementColorsRow = rowCount++;
        profileBannerRow = rowCount++;
        profileBadgeRow = rowCount++;
        monochromeIconsRow = PixelGramConfig.fullMaterialDesign ? -1 : rowCount++;
        themedIconRow = rowCount++;
        m3SpacerRow = rowCount++;

        shapeHeaderRow = rowCount++;
        yougramGridRow = rowCount++;
        yougramSnowRow = rowCount++;
        snowEverywhereRow = rowCount++;
        avatarShapeRow = rowCount++;
        avatarRadiusRow = rowCount++;
        bubbleRadiusRow = PixelGramConfig.useMaterialChats() ? -1 : rowCount++;
        cardRadiusRow = PixelGramConfig.useMaterialSettings() ? -1 : rowCount++;
        cardMarginRow = rowCount++;
        shapeSpacerRow = rowCount++;

        pixelHeaderRow = rowCount++;
        pixelHapticRow = rowCount++;
        pixelHapticTestRow = rowCount++;
        pixelSoundsRow = rowCount++;
        pixelSoundVolRow = rowCount++;
        pixelMotionRow = rowCount++;
        pixelMotionSpeedRow = rowCount++;
        scrollMotionBlurRow = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S ? rowCount++ : -1;
        scrollMotionBlurStrengthRow = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S ? rowCount++ : -1;
        animSlidingPillRow = rowCount++;
        animSpringMessagesRow = rowCount++;
        animReactionBounceRow = rowCount++;
        animSoftRevealRow = rowCount++;
        animSpringPageDownRow = rowCount++;
        pixelSpacerRow = rowCount++;

        foldersHeaderRow = rowCount++;
        folderViewModeRow = rowCount++;
        folderStrokeRow = rowCount++;
        folderHideUnreadRow = rowCount++;
        hideAllChatsRow = rowCount++;
        foldersBottomRow = rowCount++;
        foldersSpacerRow = rowCount++;

        chatsHeaderRow = rowCount++;
        hideBubbleTailRow = PixelGramConfig.useMaterialChats() ? -1 : rowCount++;
        timeWithSecondsRow = rowCount++;
        onlineStatusRow = rowCount++;
        dontRoundNumbersRow = rowCount++;
        chatsSpacerRow = rowCount++;

        uiTweaksHeaderRow = rowCount++;
        centerTitleRow = rowCount++;
        headerTitleRow = rowCount++;
        hideFabRow = rowCount++;
        hideSearchRow = rowCount++;
        downloadBadgeRow = rowCount++;
        tabViewModeRow = rowCount++;
        tabStrokeRow = rowCount++;
        hideUnreadRow = rowCount++;
        bottomBarRow = rowCount++;
        threeDotsMenuRow = rowCount++;
        chatThreeDotsMenuRow = rowCount++;
        resetPresetRow = rowCount++;
        resetThemeColorsRow = rowCount++;
        endSpacerRow = rowCount++;
    }

    @Override
    public View createView(Context context) {
        boolean ru = PixelGramUiHelper.isRu();
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(org.pixelgram.ui.PixelGramI18n.tr("Кастом", "Custom"));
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
        updateRows();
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
        if (position < 0) return;
        android.app.Activity act = getParentActivity();
        if (act == null || act.isFinishing()) return;
        boolean ru = PixelGramUiHelper.isRu();
        String title = null;
        String desc = null;
        if (position == customPresetRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Пресет кастома", "Custom preset");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Независимые профили оформления (по умолчанию «Свой»). В каждом пресете можно свободно менять любые цвета, формы, фон, снежинки и панели — при переключении все ваши правки автоматически сохраняются.", "Independent customization profiles (defaults to Custom). Every preset remembers its own colors, shapes, background, snowfall, and bar tweaks when you switch.");
        } else if (position == darkModeRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Тёмный режим", "Dark Mode");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Переключает светлую и тёмную тему оформления приложения (отключая системное авто-переключение).", "Toggles light and dark theme.");
        } else if (position == settingsLayoutRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Вид настроек", "Settings layout");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Меняет главную вкладку настроек Telegram. Выберите обычный список или карточки PixelGram.", "Choose the standard list or PixelGram cards for the main Telegram Settings tab.");
        } else if (position == designRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Дизайн", "Design");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Обычный дизайн сохраняет эффекты Telegram. Полный Material Design использует однотонный фон, скруглённые сообщения и непрозрачные панели без стекла. При возврате восстановятся прежние настройки.", "Regular design keeps Telegram effects. Full Material Design uses solid surfaces, rounded bubbles and opaque panels. Switching back restores your layout.");
        } else if (position == materialComponentsToggleRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Настроить компоненты отдельно", "Customize components separately");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Раскрывает 7 независимых переключателей Material Design: можно включить стиль только для нужных разделов (настройки, список чатов, чаты, профиль, папки, элементы или медиаплеер), не трогая остальные.", "Expands 7 independent Material Design switches so you can style individual areas (settings, chat list, chats, profile, folders, controls, or media viewer).");
        } else if (position == matSettingsRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Настройки (карточки Material)", "Settings (Material cards)");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Включает скруглённые непрозрачные карточки Material Design на экранах настроек Telegram и PixelGram (вместо стекла и прозрачности).", "Enables solid rounded Material Design cards in Telegram and PixelGram settings screens.");
        } else if (position == matChatListRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Список чатов (карточки Material)", "Chat list (Material cards)");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Оформляет диалоги на главном экране отдельными скруглёнными карточками Material 3 с тональным контрастом и аккуратными пилюлями времени.", "Renders chat list rows as elevated rounded Material 3 cards with subtle time pills.");
        } else if (position == matChatsRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Чаты и поле ввода (Material)", "Chats & input bar (Material)");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Применяет Material Design к пузырям сообщений, шапке и панели ввода внутри переписок (скрывает ползунок скругления и хвостик пузыря).", "Applies Material Design styling to message bubbles, chat header, and input bar.");
        } else if (position == matProfileRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Профиль и диалоги (Material)", "Profile & dialogs (Material)");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Оформляет экран профиля, всплывающие окна и диалоги в едином стиле карточек Material 3.", "Applies Material 3 card styling to profiles and pop-up dialogs.");
        } else if (position == matFoldersRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Папки и нижняя панель (Material)", "Folders & bottom bar (Material)");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Переключает вкладки папок и нижнюю панель навигации на капсулы и поверхности Material 3.", "Switches folder tabs and bottom navigation bar to Material 3 pill indicators and surfaces.");
        } else if (position == matControlsRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Переключатели и элементы (Material)", "Switches & controls (Material)");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Перекрашивает тумблеры, ползунки, чекбоксы и кнопки в форму и оттенки Material 3 Expressive.", "Restyles switches, sliders, checkboxes, and buttons with Material 3 Expressive shapes.");
        } else if (position == matMediaRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Медиаплеер и просмотр (Material)", "Media viewer & player (Material)");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Оформляет элементы управления фото/видео просмотрщика и аудиоплеера в стиле Material 3.", "Applies Material 3 styling to media viewer and audio player controls.");
        } else if (position == systemColorRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Системный цвет", "System color");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Берёт акцент из настроек цвета Android. Выключите, чтобы вернуть сохранённый HEX. Выбор нового цвета вручную отключает синхронизацию.", "Uses the Android accent. Turn off to restore your saved HEX. Choosing a new color manually turns off sync.");
        } else if (position == m3EnableRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Палитра Material You", "Material You Palette");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Включает адаптивную генерацию цветов интерфейса и пузырей сообщений на основе выбранного акцента.", "Enables Material You dynamic palette.");
        } else if (position == m3VariantRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Темы", "Themes");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Стиль расчёта цветовых ролей: TonalSpot, Expressive, Vibrant, Monochrome, OLED (чистый чёрный) и другие.", "Selects M3 tonal palette style.");
        } else if (position == m3ContrastRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Контрастность M3", "M3 Contrast");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Регулирует контраст между фоном, карточками и текстом.", "Adjusts contrast level.");
        } else if (position == m3SeedRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Цветовая палитра", "Color Palette");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Выбор базовой палитры Pixel / PixelGram или своего HEX-цвета, от которого автоматически строятся кнопки, иконки и пузыри.", "Pick a Pixel palette or custom HEX color used to build buttons, icons, and bubbles.");
        } else if (position == transparencyRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Прозрачность стекла", "Glass Transparency");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Настраивает полупрозрачность карточек и элементов интерфейса (доступно при выключенном Material для настроек).", "Adjusts card translucency.");
        } else if (position == elementColorsRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Цвета кнопок и элементов", "Button & Element Colors");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Ручная настройка цветов шапки, карточек, входящих/исходящих пузырей и текста.", "Customize individual element colors.");
        } else if (position == profileBannerRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Баннер профиля", "Profile Banner");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Задайте однотон, узор, картинку или GIF для шапки вашего профиля (видно пользователям PixelGram).", "Set a solid color, pattern, image, or GIF for your profile header (visible to PixelGram users).");
        } else if (position == profileBadgeRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Значок PixelGram у ника", "PixelGram badge next to name");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Показывает фирменный значок пользователя PixelGram рядом с вашим именем.", "Displays the exclusive PixelGram user badge next to your name.");
        } else if (position == monochromeIconsRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Однотон интерфейса", "Monochrome UI Icons");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Окрашивает все значки разделов в Настройках Telegram в единый тон текущей темы вместо разноцветных иконок.", "Tints all settings icons in a single theme tone.");
        } else if (position == themedIconRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Иконка под тему", "Themed app icon");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Подстраивает цвет иконки PixelGram на рабочем столе под выбранный цвет акцента и тему.", "Adapts launcher icon colors to the current theme.");
        } else if (position == yougramGridRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Фон чата", "Chat Background");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Выбор фона переписки: стандартный, сетка, градиент темы, однотон, точки, диагональ, волны, своя картинка или узор из окружностей. Снежинки можно включить поверх любого фона.", "Choose a background and optionally add falling snow behind messages.");
        } else if (position == yougramSnowRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Снежинки в шапке и историях", "Snowfall in headers & stories");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Рисует анимированные снежинки в шапке списка чатов и настроек.", "Shows animated snowflakes in headers.");
        } else if (position == snowEverywhereRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Снежинки везде", "Snowfall everywhere");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Включает падающий снег поверх всех экранов приложения.", "Shows falling snow over the entire app.");
        } else if (position == avatarShapeRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Форма аватаров", "Avatar Shape");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Меняет форму аватарок: круг, квадрат, печенье, подсолнух, клевер, шестиугольник или свой радиус.", "Changes avatar shape across the app.");
        } else if (position == avatarRadiusRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Радиус аватара", "Avatar Radius");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Задаёт радиус скругления углов аватарок в режиме «Свой радиус».", "Custom corner radius for avatars.");
        } else if (position == bubbleRadiusRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Скругление пузырей", "Bubble Radius");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Регулирует скругление углов пузырей сообщений в чатах.", "Corner radius for message bubbles.");
        } else if (position == cardRadiusRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Скругление карточек", "Card Radius");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Регулирует скругление углов карточек в настройках PixelGram.", "Corner radius for settings cards.");
        } else if (position == cardMarginRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Отступы карточек", "Card Margins");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Регулирует боковые отступы карточек от краёв экрана.", "Horizontal margins for settings cards.");
        } else if (position == pixelHapticRow || position == pixelHapticTestRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Вибрация", "Vibration");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Настраивает силу тактильного отклика при нажатиях и позволяет протестировать вибрацию.", "Configures and tests haptic feedback.");
        } else if (position == pixelSoundsRow || position == pixelSoundVolRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Звуки интерфейса", "UI Sounds");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Включает мягкие звуки нажатий в PixelGram и регулирует их громкость.", "Controls UI sound effects and volume.");
        } else if (position == pixelMotionRow || position == pixelMotionSpeedRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Пружинные анимации", "Spring Motion");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Добавляет плавные пружинные анимации нажатий и регулирует их скорость.", "Configures spring animations and speed.");
        } else if (position == scrollMotionBlurRow || position == scrollMotionBlurStrengthRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Моушен-блюр при скролле", "Scroll motion blur");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Добавляет мягкое вертикальное размытие при быстром инерционном пролистывании списков (Android 12+) и регулирует его силу (2–16 px).", "Adds vertical motion blur during fast inertial list flings (Android 12+) and adjusts peak blur strength (2–16 px).");
        } else if (position == animSlidingPillRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Плавный переезд вкладок и папок", "Sliding M3 tab & folder pill");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Капсула активной вкладки и папки плавно переезжает с лёгким эластичным растяжением.", "Active tab and folder pill slides smoothly with elastic stretch.");
        } else if (position == animSpringMessagesRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Пружинное появление сообщений", "Spring message pop-in");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Новые сообщения мягко выпрыгивают с пружинным масштабированием.", "Incoming and sent messages pop in with a soft spring bounce.");
        } else if (position == animReactionBounceRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Живые реакции (micro-bounce)", "Bouncy reaction micro-motion");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Пилюли реакций подпрыгивают с мягким overshoot-откликом при появлении и обновлении.", "Reaction pills bounce with subtle spring overshoot when added or updated.");
        } else if (position == animSoftRevealRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Плавное проявление медиа", "Soft media reveal");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Фото, стикеры и аватары проявляются мягким fade-in вместо резкого щелчка.", "Photos, stickers, and avatars fade in softly when loaded.");
        } else if (position == animSpringPageDownRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Пружинная кнопка «Вниз»", "Spring scroll-down button");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Кнопка прокрутки вниз и кнопки упоминаний появляются с пружинным отскоком и нажатием.", "Scroll-down and jump buttons appear with spring overshoot and tactile press.");
        } else if (position == hideBubbleTailRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Убрать хвостик пузыря сообщения", "Hide message bubble tail");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Убирает нижний треугольный хвостик у пузырей сообщений, делая углы симметричными.", "Removes the corner tail from message bubbles.");
        } else if (position == timeWithSecondsRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Время с секундами", "Show time with seconds");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Добавляет секунды ко времени сообщений в чатах.", "Appends seconds to message timestamps.");
        } else if (position == centerTitleRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Заголовок по центру", "Center header title");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Выравнивает заголовок верхней панели по центру экрана.", "Centers the ActionBar title horizontally.");
        } else if (position == headerTitleRow) {
            title = PixelGramI18n.t("header_title_row");
            desc = PixelGramI18n.t("header_title_desc");
        } else if (position == hideFabRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Скрыть плавающую кнопку", "Hide floating button");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Скрывает круглую кнопку нового сообщения/истории на экране чатов.", "Hides the floating action button in chat list.");
        } else if (position == hideSearchRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Скрыть панель поиска", "Hide search bar");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Скрывает верхнюю строку поиска в списке чатов.", "Hides the top search bar in chat list.");
        } else if (position == downloadBadgeRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Показывать значок загрузки", "Show download badge");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Всегда показывает значок загрузок на верхней панели списка чатов.", "Always shows the downloads button in chat list.");
        } else if (position == folderViewModeRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Показывать на папках", "Folder tabs display");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Переключает отображение вкладок папок: значки и названия, только значки или только названия.", "Switches folder tabs between icons+labels, icons only, or labels only.");
        } else if (position == folderStrokeRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Обводка индикатора папок", "Folder indicator outline");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Добавляет контурную обводку вокруг активной вкладки папки.", "Adds an outline around the active folder tab.");
        } else if (position == folderHideUnreadRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Скрыть непрочитанные в папках", "Hide unread count on folders");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Скрывает счётчики непрочитанных сообщений только на вкладках папок.", "Hides unread badges on folder tabs only.");
        } else if (position == hideAllChatsRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Скрыть вкладку «Все чаты»", "Hide \"All Chats\" tab");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Убирает вкладку «Все» из панели папок (при наличии хотя бы одной другой папки).", "Hides the All Chats folder tab.");
        } else if (position == tabViewModeRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Вид вкладок", "Tab style");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Переключает отображение нижней панели навигации: значки и названия, только значки или только названия.", "Switches bottom navigation tabs between icons+labels, icons only, or labels only.");
        } else if (position == tabStrokeRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Обводка индикатора вкладок", "Tab indicator outline");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Добавляет контурную обводку вокруг активной вкладки нижней панели.", "Adds an outline around the active bottom tab.");
        } else if (position == hideUnreadRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Скрыть количество непрочитанных", "Hide unread count");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Скрывает счётчики непрочитанных сообщений на чатах и вкладках.", "Hides unread message counters.");
        } else if (position == foldersBottomRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Переместить папки вниз", "Move folders to bottom");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Переносит панель папок чатов в нижнюю часть экрана.", "Moves chat folders bar to the bottom.");
        } else if (position == onlineStatusRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Онлайн-статус в чатах", "Show online dot in chat list");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Показывает зелёный индикатор «в сети» на аватарках в списке чатов.", "Shows green online dot on avatars in chat list.");
        } else if (position == dontRoundNumbersRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Не округлять числа", "Do not round numbers");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Показывает точные числа просмотров и подписчиков вместо сокращений 1.2K / 3.4M.", "Shows exact numbers instead of 1.2K / 3.4M.");
        } else if (position == bottomBarRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Настройки нижней панели", "Bottom bar settings");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Позволяет скрыть лишние вкладки («Новости / Лента», «Контакты», «Звонки», «Настройки», «Профиль») в нижней панели.", "Choose which tabs (Feed, Contacts, Calls, Settings, Profile) to show in the bottom bar.");
        } else if (position == threeDotsMenuRow) {
            title = PixelGramI18n.t("menu_list_title");
            desc = PixelGramI18n.t("menu_list_desc");
        } else if (position == chatThreeDotsMenuRow) {
            title = PixelGramI18n.t("menu_chat_title");
            desc = PixelGramI18n.t("menu_chat_desc");
        } else if (position == resetPresetRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Сбросить текущий пресет", "Reset current preset");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Возвращает только активный пресет оформления к исходным настройкам. Остальные пресеты не затрагиваются.", "Restores only the active customization preset to defaults without touching others.");
        } else if (position == resetThemeColorsRow) {
            title = org.pixelgram.ui.PixelGramI18n.tr("Сбросить цвета темы", "Reset theme colors");
            desc = org.pixelgram.ui.PixelGramI18n.tr("Сбрасывает базовый акцент, вариант палитры, контрастность и все ручные цвета элементов к значениям по умолчанию.", "Resets accent seed, palette variant, contrast, and all per-element color overrides to defaults.");
        }
        if (title == null) return;
        PixelHaptics.tick(listView);

        android.widget.LinearLayout wrap = new android.widget.LinearLayout(act);
        wrap.setOrientation(android.widget.LinearLayout.VERTICAL);
        wrap.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(8), AndroidUtilities.dp(20), AndroidUtilities.dp(4));

        View previewGraphic = new CustomSettingPreviewView(act, position, ru);
        wrap.addView(previewGraphic, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 214, 0, 0, 0, 12));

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

        private void drawSnowflake(Canvas c, float cx, float cy, float rad, int color) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(AndroidUtilities.dp(1.2f));
            paint.setColor(color);
            for (int k = 0; k < 3; k++) {
                double ang = k * Math.PI / 3.0;
                float dx = (float) Math.cos(ang) * rad;
                float dy = (float) Math.sin(ang) * rad;
                c.drawLine(cx - dx, cy - dy, cx + dx, cy + dy, paint);
            }
            paint.setStyle(Paint.Style.FILL);
        }

        private void drawMiniBubbleLines(Canvas c, float l, float top, float rgt, int color) {
            paint.setColor(color);
            float h = AndroidUtilities.dp(4);
            c.drawRoundRect(new RectF(l, top, rgt, top + h), h / 2f, h / 2f, paint);
        }

        private void drawMiniChatRow(Canvas c, float l, float cy, float rgt, int avColor, M3SchemeGenerator.Roles r, boolean onlineDot, int badgeNum) {
            float avR = AndroidUtilities.dp(8.5f);
            float cx = l + avR;
            paint.setColor(avColor);
            c.drawCircle(cx, cy, avR, paint);
            if (onlineDot) {
                paint.setColor(r.surfaceContainerLowest);
                c.drawCircle(cx + avR * 0.72f, cy + avR * 0.72f, AndroidUtilities.dp(3.8f), paint);
                paint.setColor(0xFF4CAF50);
                c.drawCircle(cx + avR * 0.72f, cy + avR * 0.72f, AndroidUtilities.dp(2.6f), paint);
            }
            float tx = cx + avR + AndroidUtilities.dp(6);
            float maxR = badgeNum > 0 ? rgt - AndroidUtilities.dp(18) : rgt - AndroidUtilities.dp(4);
            drawMiniBubbleLines(c, tx, cy - AndroidUtilities.dp(5), Math.min(maxR, tx + AndroidUtilities.dp(40)), androidx.core.graphics.ColorUtils.setAlphaComponent(r.onSurface, 180));
            drawMiniBubbleLines(c, tx, cy + AndroidUtilities.dp(2), maxR, androidx.core.graphics.ColorUtils.setAlphaComponent(r.onSurfaceVariant, 110));
            if (badgeNum > 0) {
                paint.setColor(r.primary);
                float bx = rgt - AndroidUtilities.dp(8);
                c.drawCircle(bx, cy, AndroidUtilities.dp(6.5f), paint);
                textPaint.setColor(r.onPrimary);
                textPaint.setTextSize(AndroidUtilities.dp(7.5f));
                textPaint.setTextAlign(Paint.Align.CENTER);
                c.drawText(String.valueOf(badgeNum), bx, cy + AndroidUtilities.dp(2.6f), textPaint);
                textPaint.setTextAlign(Paint.Align.LEFT);
            }
        }

        private void drawMiniIcon(Canvas c, int kind, float cx, float cy, float sz, int color) {
            paint.setColor(color);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(AndroidUtilities.dp(1.4f));
            if (kind == 0) {
                // Chat bubble
                c.drawRoundRect(new RectF(cx - sz, cy - sz * 0.78f, cx + sz, cy + sz * 0.62f), sz * 0.45f, sz * 0.45f, paint);
                c.drawLine(cx - sz * 0.35f, cy + sz * 0.62f, cx - sz * 0.65f, cy + sz * 0.95f, paint);
            } else if (kind == 1) {
                // Person
                c.drawCircle(cx, cy - sz * 0.38f, sz * 0.4f, paint);
                c.drawArc(new RectF(cx - sz * 0.78f, cy + sz * 0.1f, cx + sz * 0.78f, cy + sz * 1.15f), 195, 150, false, paint);
            } else {
                // Gear
                c.drawCircle(cx, cy, sz * 0.55f, paint);
                for (int k = 0; k < 6; k++) {
                    double a = k * Math.PI / 3.0;
                    c.drawLine(cx + (float) Math.cos(a) * sz * 0.62f, cy + (float) Math.sin(a) * sz * 0.62f,
                            cx + (float) Math.cos(a) * sz * 0.92f, cy + (float) Math.sin(a) * sz * 0.92f, paint);
                }
            }
            paint.setStyle(Paint.Style.FILL);
        }

        private void drawHalf(Canvas c, float l, float t, float rgt, float btm, float rad, boolean after, M3SchemeGenerator.Roles r) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(r.surfaceContainerHigh);
            rect.set(l, t, rgt, btm);
            c.drawRoundRect(rect, rad, rad, paint);

            textPaint.setColor(after ? r.primary : r.onSurfaceVariant);
            textPaint.setTextSize(AndroidUtilities.dp(10));
            textPaint.setTypeface(after ? AndroidUtilities.bold() : Typeface.DEFAULT);
            textPaint.setTextAlign(Paint.Align.CENTER);
            c.drawText(after ? PixelGramI18n.t("after") : PixelGramI18n.t("before"), (l + rgt) / 2f, t + AndroidUtilities.dp(15), textPaint);
            textPaint.setTypeface(Typeface.DEFAULT);
            textPaint.setTextAlign(Paint.Align.LEFT);

            float bodyL = l + AndroidUtilities.dp(9);
            float bodyR = rgt - AndroidUtilities.dp(9);
            float bodyTop = t + AndroidUtilities.dp(22);
            float bodyBtm = btm - AndroidUtilities.dp(9);
            float midX = (bodyL + bodyR) / 2f;
            float midY = (bodyTop + bodyBtm) / 2f;
            float bodyW = bodyR - bodyL;
            float bodyH = bodyBtm - bodyTop;

            if (pos == customPresetRow) {
                // Realistic mini-phone: Custom lavender vs Pixel Material sky blue + centered header + rounded cards
                paint.setColor(after ? 0xFF0E1B2A : r.surfaceContainerLowest);
                c.drawRoundRect(new RectF(bodyL, bodyTop, bodyR, bodyBtm), AndroidUtilities.dp(12), AndroidUtilities.dp(12), paint);
                // Top bar
                paint.setColor(after ? 0xFF1A2D42 : r.surfaceContainerHigh);
                c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(5), bodyTop + AndroidUtilities.dp(5), bodyR - AndroidUtilities.dp(5), bodyTop + AndroidUtilities.dp(22)), AndroidUtilities.dp(7), AndroidUtilities.dp(7), paint);
                textPaint.setColor(after ? 0xFF8CCBF7 : 0xFF917BBD);
                textPaint.setTextSize(AndroidUtilities.dp(7.5f));
                textPaint.setTypeface(AndroidUtilities.bold());
                if (after) {
                    textPaint.setTextAlign(Paint.Align.CENTER);
                    c.drawText("PixelGram", midX, bodyTop + AndroidUtilities.dp(16), textPaint);
                    textPaint.setTextAlign(Paint.Align.LEFT);
                } else {
                    c.drawText("Telegram", bodyL + AndroidUtilities.dp(11), bodyTop + AndroidUtilities.dp(16), textPaint);
                }
                textPaint.setTypeface(Typeface.DEFAULT);
                // Color palette dots
                int[] dots = after ? new int[]{0xFF8CCBF7, 0xFF2F5E87, 0xFFC2E7FF} : new int[]{0xFF917BBD, 0xFF5D468C, 0xFFEADDFF};
                for (int i = 0; i < 3; i++) {
                    paint.setColor(dots[i]);
                    c.drawCircle(bodyL + AndroidUtilities.dp(16 + i * 14), bodyTop + AndroidUtilities.dp(34), AndroidUtilities.dp(5), paint);
                }
                // Incoming & outgoing bubbles
                paint.setColor(after ? 0xFF1E3246 : r.surfaceContainerHigh);
                c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(7), bodyTop + AndroidUtilities.dp(48), bodyR - AndroidUtilities.dp(28), bodyTop + AndroidUtilities.dp(68)), AndroidUtilities.dp(after ? 10 : 5), AndroidUtilities.dp(after ? 10 : 5), paint);
                paint.setColor(after ? 0xFF8CCBF7 : 0xFF917BBD);
                c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(24), bodyTop + AndroidUtilities.dp(74), bodyR - AndroidUtilities.dp(7), bodyTop + AndroidUtilities.dp(94)), AndroidUtilities.dp(after ? 10 : 5), AndroidUtilities.dp(after ? 10 : 5), paint);
                // Bottom pill nav
                paint.setColor(after ? 0xFF1A2D42 : r.surfaceContainerHigh);
                c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(6), bodyBtm - AndroidUtilities.dp(24), bodyR - AndroidUtilities.dp(6), bodyBtm - AndroidUtilities.dp(6)), AndroidUtilities.dp(9), AndroidUtilities.dp(9), paint);
                paint.setColor(after ? 0xFF8CCBF7 : 0xFF917BBD);
                c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(11), bodyBtm - AndroidUtilities.dp(20), bodyL + AndroidUtilities.dp(36), bodyBtm - AndroidUtilities.dp(10)), AndroidUtilities.dp(5), AndroidUtilities.dp(5), paint);
                paint.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(after ? 0xFFC2E7FF : r.onSurfaceVariant, 130));
                c.drawCircle(midX + AndroidUtilities.dp(6), bodyBtm - AndroidUtilities.dp(15), AndroidUtilities.dp(3.5f), paint);
                c.drawCircle(bodyR - AndroidUtilities.dp(19), bodyBtm - AndroidUtilities.dp(15), AndroidUtilities.dp(3.5f), paint);
            } else if (pos == designRow) {
                // Before: Regular translucent glass over subtle background dots; After: Full Material opaque solid surfaces + high-radius bubbles
                paint.setColor(r.surfaceContainerLowest);
                c.drawRoundRect(new RectF(bodyL, bodyTop, bodyR, bodyBtm), AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                if (!after) {
                    paint.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(r.primary, 55));
                    c.drawCircle(bodyL + AndroidUtilities.dp(18), bodyTop + AndroidUtilities.dp(24), AndroidUtilities.dp(12), paint);
                    paint.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(r.tertiary, 55));
                    c.drawCircle(bodyR - AndroidUtilities.dp(18), bodyBtm - AndroidUtilities.dp(34), AndroidUtilities.dp(15), paint);
                    paint.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(r.surfaceContainerHigh, 165));
                } else {
                    paint.setColor(r.surfaceContainerHigh);
                }
                // Top bar
                c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(5), bodyTop + AndroidUtilities.dp(5), bodyR - AndroidUtilities.dp(5), bodyTop + AndroidUtilities.dp(27)), AndroidUtilities.dp(after ? 11 : 7), AndroidUtilities.dp(after ? 11 : 7), paint);
                if (!after) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(AndroidUtilities.dp(0.9f));
                    paint.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(r.onSurface, 75));
                    c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(5), bodyTop + AndroidUtilities.dp(5), bodyR - AndroidUtilities.dp(5), bodyTop + AndroidUtilities.dp(27)), AndroidUtilities.dp(7), AndroidUtilities.dp(7), paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                textPaint.setColor(r.onSurface);
                textPaint.setTextSize(AndroidUtilities.dp(7.5f));
                textPaint.setTextAlign(Paint.Align.CENTER);
                c.drawText(after ? "Material" : (org.pixelgram.ui.PixelGramI18n.tr("Стекло", "Glass")), midX, bodyTop + AndroidUtilities.dp(19), textPaint);
                textPaint.setTextAlign(Paint.Align.LEFT);
                // Bubbles
                paint.setColor(after ? r.secondaryContainer : androidx.core.graphics.ColorUtils.setAlphaComponent(r.secondaryContainer, 180));
                c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(6), bodyTop + AndroidUtilities.dp(38), bodyR - AndroidUtilities.dp(26), bodyTop + AndroidUtilities.dp(60)), AndroidUtilities.dp(after ? 11 : 6), AndroidUtilities.dp(after ? 11 : 6), paint);
                paint.setColor(after ? r.primary : androidx.core.graphics.ColorUtils.setAlphaComponent(r.primary, 195));
                c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(22), bodyTop + AndroidUtilities.dp(67), bodyR - AndroidUtilities.dp(6), bodyTop + AndroidUtilities.dp(89)), AndroidUtilities.dp(after ? 11 : 6), AndroidUtilities.dp(after ? 11 : 6), paint);
                // Composer bar
                paint.setColor(after ? r.surfaceContainerHigh : androidx.core.graphics.ColorUtils.setAlphaComponent(r.surfaceContainerHigh, 165));
                c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(5), bodyBtm - AndroidUtilities.dp(25), bodyR - AndroidUtilities.dp(29), bodyBtm - AndroidUtilities.dp(6)), AndroidUtilities.dp(after ? 10 : 7), AndroidUtilities.dp(after ? 10 : 7), paint);
                paint.setColor(r.primary);
                c.drawCircle(bodyR - AndroidUtilities.dp(15), bodyBtm - AndroidUtilities.dp(15.5f), AndroidUtilities.dp(9), paint);
            } else if (pos == settingsLayoutRow) {
                // EXACT 1:1 mirror of SettingsActivity.java: classic Telegram (Before) vs PixelGram hero + pill + 2-card grid + Spy (After)
                paint.setColor(r.surface);
                c.drawRoundRect(new RectF(bodyL, bodyTop, bodyR, bodyBtm), AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                if (!after) {
                    // Classic Telegram: QR left, search+dots right, centered avatar w/ camera dot, name+phone, Accounts row, flat colorful list
                    // Mini top bar icons
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(AndroidUtilities.dp(1));
                    paint.setColor(r.onSurfaceVariant);
                    c.drawRect(bodyL + AndroidUtilities.dp(7), bodyTop + AndroidUtilities.dp(6), bodyL + AndroidUtilities.dp(13), bodyTop + AndroidUtilities.dp(12), paint);
                    c.drawCircle(bodyR - AndroidUtilities.dp(17), bodyTop + AndroidUtilities.dp(8.5f), AndroidUtilities.dp(2.6f), paint);
                    c.drawLine(bodyR - AndroidUtilities.dp(15), bodyTop + AndroidUtilities.dp(10.5f), bodyR - AndroidUtilities.dp(13), bodyTop + AndroidUtilities.dp(12.5f), paint);
                    paint.setStyle(Paint.Style.FILL);
                    for (int d = -1; d <= 1; d++) c.drawCircle(bodyR - AndroidUtilities.dp(8), bodyTop + AndroidUtilities.dp(9 + d * 2.8f), AndroidUtilities.dp(0.9f), paint);

                    // Centered avatar + camera badge
                    float avY = bodyTop + AndroidUtilities.dp(27);
                    float avR = AndroidUtilities.dp(14);
                    paint.setColor(0xFF2AABEE);
                    c.drawCircle(midX, avY, avR, paint);
                    textPaint.setColor(0xFFFFFFFF);
                    textPaint.setTextSize(AndroidUtilities.dp(8f));
                    textPaint.setTypeface(AndroidUtilities.bold());
                    textPaint.setTextAlign(Paint.Align.CENTER);
                    c.drawText("TG", midX, avY + AndroidUtilities.dp(2.8f), textPaint);
                    textPaint.setTypeface(Typeface.DEFAULT);
                    textPaint.setTextAlign(Paint.Align.LEFT);
                    paint.setColor(r.surface);
                    c.drawCircle(midX + AndroidUtilities.dp(10), avY + AndroidUtilities.dp(10), AndroidUtilities.dp(5.5f), paint);
                    paint.setColor(0xFF2AABEE);
                    c.drawCircle(midX + AndroidUtilities.dp(10), avY + AndroidUtilities.dp(10), AndroidUtilities.dp(4.3f), paint);

                    // Centered name & phone
                    drawMiniBubbleLines(c, midX - AndroidUtilities.dp(22), avY + AndroidUtilities.dp(17), midX + AndroidUtilities.dp(22), androidx.core.graphics.ColorUtils.setAlphaComponent(r.onSurface, 195));
                    drawMiniBubbleLines(c, midX - AndroidUtilities.dp(15), avY + AndroidUtilities.dp(23.5f), midX + AndroidUtilities.dp(15), androidx.core.graphics.ColorUtils.setAlphaComponent(r.onSurfaceVariant, 115));

                    // Flat section divider + "Аккаунты" row
                    float accTop = bodyTop + AndroidUtilities.dp(58);
                    paint.setColor(r.surfaceContainerHigh);
                    c.drawRect(bodyL + AndroidUtilities.dp(2), accTop, bodyR - AndroidUtilities.dp(2), accTop + AndroidUtilities.dp(5), paint);
                    float accRowY = accTop + AndroidUtilities.dp(14);
                    paint.setColor(r.primaryContainer);
                    c.drawCircle(bodyL + AndroidUtilities.dp(14), accRowY, AndroidUtilities.dp(6), paint);
                    drawMiniBubbleLines(c, bodyL + AndroidUtilities.dp(25), accRowY - AndroidUtilities.dp(2), bodyR - AndroidUtilities.dp(24), androidx.core.graphics.ColorUtils.setAlphaComponent(r.onSurface, 165));

                    // Flat settings list with colorful icons & thin dividers
                    float listTop = accTop + AndroidUtilities.dp(25);
                    paint.setColor(r.surfaceContainerHigh);
                    c.drawRect(bodyL + AndroidUtilities.dp(2), listTop - AndroidUtilities.dp(4), bodyR - AndroidUtilities.dp(2), listTop, paint);
                    int[] tgCols = {r.primary, 0xFF2AABEE, 0xFFFF9500, 0xFF34C759};
                    float listBtm = bodyBtm - AndroidUtilities.dp(13);
                    float rowH = (listBtm - listTop) / 4f;
                    for (int i = 0; i < 4; i++) {
                        float ry = listTop + i * rowH + rowH * 0.5f;
                        paint.setColor(tgCols[i]);
                        c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(8), ry - AndroidUtilities.dp(4.8f), bodyL + AndroidUtilities.dp(18), ry + AndroidUtilities.dp(4.8f)), AndroidUtilities.dp(2.5f), AndroidUtilities.dp(2.5f), paint);
                        drawMiniBubbleLines(c, bodyL + AndroidUtilities.dp(24), ry - AndroidUtilities.dp(1.8f), bodyR - AndroidUtilities.dp(14), androidx.core.graphics.ColorUtils.setAlphaComponent(r.onSurface, 155));
                        if (i < 3) {
                            paint.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(r.outlineVariant, 105));
                            c.drawRect(bodyL + AndroidUtilities.dp(24), listTop + (i + 1) * rowH, bodyR - AndroidUtilities.dp(4), listTop + (i + 1) * rowH + AndroidUtilities.dp(0.7f), paint);
                        }
                    }
                    textPaint.setColor(r.onSurfaceVariant);
                    textPaint.setTextSize(AndroidUtilities.dp(7.5f));
                    textPaint.setTextAlign(Paint.Align.CENTER);
                    c.drawText("Telegram", midX, bodyBtm - AndroidUtilities.dp(3), textPaint);
                    textPaint.setTextAlign(Paint.Align.LEFT);
                } else {
                    // PixelGram SettingsActivity.java exact layout:
                    // 1) "Настройки" header bar
                    textPaint.setColor(r.onSurface);
                    textPaint.setTextSize(AndroidUtilities.dp(8.5f));
                    textPaint.setTypeface(AndroidUtilities.bold());
                    c.drawText(org.pixelgram.ui.PixelGramI18n.tr("Настройки", "Settings"), bodyL + AndroidUtilities.dp(7), bodyTop + AndroidUtilities.dp(11), textPaint);
                    textPaint.setTypeface(Typeface.DEFAULT);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(AndroidUtilities.dp(1));
                    paint.setColor(r.onSurfaceVariant);
                    c.drawCircle(bodyR - AndroidUtilities.dp(17), bodyTop + AndroidUtilities.dp(8), AndroidUtilities.dp(2.4f), paint);
                    c.drawLine(bodyR - AndroidUtilities.dp(15), bodyTop + AndroidUtilities.dp(10), bodyR - AndroidUtilities.dp(13), bodyTop + AndroidUtilities.dp(12), paint);
                    paint.setStyle(Paint.Style.FILL);
                    for (int d = -1; d <= 1; d++) c.drawCircle(bodyR - AndroidUtilities.dp(8), bodyTop + AndroidUtilities.dp(8.5f + d * 2.6f), AndroidUtilities.dp(0.9f), paint);

                    // 2) Hero profile card (primaryContainer, rounded 14dp): avatar LEFT w/ camera badge, name+phone+split pill buttons RIGHT
                    RectF hero = new RectF(bodyL + AndroidUtilities.dp(4), bodyTop + AndroidUtilities.dp(15), bodyR - AndroidUtilities.dp(4), bodyTop + AndroidUtilities.dp(53));
                    paint.setColor(r.primaryContainer);
                    c.drawRoundRect(hero, AndroidUtilities.dp(12), AndroidUtilities.dp(12), paint);
                    float avCx = hero.left + AndroidUtilities.dp(17);
                    float avCy = hero.centerY();
                    paint.setColor(r.primary);
                    c.drawCircle(avCx, avCy, AndroidUtilities.dp(12), paint);
                    textPaint.setColor(r.onPrimary);
                    textPaint.setTextSize(AndroidUtilities.dp(7f));
                    textPaint.setTypeface(AndroidUtilities.bold());
                    textPaint.setTextAlign(Paint.Align.CENTER);
                    c.drawText("PG", avCx, avCy + AndroidUtilities.dp(2.4f), textPaint);
                    textPaint.setTypeface(Typeface.DEFAULT);
                    textPaint.setTextAlign(Paint.Align.LEFT);
                    // camera badge on bottom-right of avatar
                    paint.setColor(r.primaryContainer);
                    c.drawCircle(avCx + AndroidUtilities.dp(8.8f), avCy + AndroidUtilities.dp(8.8f), AndroidUtilities.dp(4.8f), paint);
                    paint.setColor(r.primary);
                    c.drawCircle(avCx + AndroidUtilities.dp(8.8f), avCy + AndroidUtilities.dp(8.8f), AndroidUtilities.dp(3.8f), paint);
                    paint.setColor(r.onPrimary);
                    c.drawRect(avCx + AndroidUtilities.dp(7.1f), avCy + AndroidUtilities.dp(7.6f), avCx + AndroidUtilities.dp(10.5f), avCy + AndroidUtilities.dp(10f), paint);

                    // Right column: name, phone, split pills ("Аккаунты (1)" + Edit pencil button)
                    float colL = hero.left + AndroidUtilities.dp(34);
                    float colR = hero.right - AndroidUtilities.dp(5);
                    drawMiniBubbleLines(c, colL, hero.top + AndroidUtilities.dp(6), colR - AndroidUtilities.dp(10), androidx.core.graphics.ColorUtils.setAlphaComponent(r.onPrimaryContainer, 215));
                    drawMiniBubbleLines(c, colL, hero.top + AndroidUtilities.dp(12.5f), colR - AndroidUtilities.dp(24), androidx.core.graphics.ColorUtils.setAlphaComponent(r.onPrimaryContainer, 125));
                    int pillBg = Theme.isCurrentThemeDark()
                            ? r.primary
                            : androidx.core.graphics.ColorUtils.blendARGB(r.primaryContainer, r.primary, 0.45f);
                    int pillFg = M3SchemeGenerator.contrastInkFor(pillBg);
                    float pTop = hero.bottom - AndroidUtilities.dp(16);
                    float pBtm = hero.bottom - AndroidUtilities.dp(4.5f);
                    float editW = AndroidUtilities.dp(13);
                    // Left pill (rounded left, tight right)
                    RectF accPill = new RectF(colL, pTop, colR - editW - AndroidUtilities.dp(2), pBtm);
                    paint.setColor(pillBg);
                    android.graphics.Path accPath = new android.graphics.Path();
                    float prL = AndroidUtilities.dp(5.7f), prS = AndroidUtilities.dp(2);
                    accPath.addRoundRect(accPill, new float[]{prL, prL, prS, prS, prS, prS, prL, prL}, android.graphics.Path.Direction.CW);
                    c.drawPath(accPath, paint);
                    textPaint.setColor(pillFg);
                    textPaint.setTextSize(AndroidUtilities.dp(5.5f));
                    textPaint.setTypeface(AndroidUtilities.bold());
                    textPaint.setTextAlign(Paint.Align.CENTER);
                    c.drawText(org.pixelgram.ui.PixelGramI18n.tr("Аккаунты (1)", "Accounts (1)"), accPill.centerX(), accPill.centerY() + AndroidUtilities.dp(2f), textPaint);
                    textPaint.setTypeface(Typeface.DEFAULT);
                    textPaint.setTextAlign(Paint.Align.LEFT);
                    // Right Edit button (tight left, rounded right)
                    RectF editPill = new RectF(colR - editW, pTop, colR, pBtm);
                    android.graphics.Path editPath = new android.graphics.Path();
                    editPath.addRoundRect(editPill, new float[]{prS, prS, prL, prL, prL, prL, prS, prS}, android.graphics.Path.Direction.CW);
                    c.drawPath(editPath, paint);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(AndroidUtilities.dp(1.1f));
                    paint.setColor(pillFg);
                    c.drawLine(editPill.centerX() - AndroidUtilities.dp(2.3f), editPill.centerY() + AndroidUtilities.dp(2.3f), editPill.centerX() + AndroidUtilities.dp(2.3f), editPill.centerY() - AndroidUtilities.dp(2.3f), paint);
                    paint.setStyle(Paint.Style.FILL);

                    // 3) Standalone "PixelGram" row ("Настройки мода · Открыть")
                    RectF pgCard = new RectF(bodyL + AndroidUtilities.dp(4), hero.bottom + AndroidUtilities.dp(4), bodyR - AndroidUtilities.dp(4), hero.bottom + AndroidUtilities.dp(20));
                    paint.setColor(r.surfaceContainerLowest);
                    c.drawRoundRect(pgCard, AndroidUtilities.dp(8), AndroidUtilities.dp(8), paint);
                    paint.setColor(r.primary);
                    c.drawRoundRect(new RectF(pgCard.left + AndroidUtilities.dp(5), pgCard.centerY() - AndroidUtilities.dp(4.8f), pgCard.left + AndroidUtilities.dp(14.5f), pgCard.centerY() + AndroidUtilities.dp(4.8f)), AndroidUtilities.dp(3), AndroidUtilities.dp(3), paint);
                    textPaint.setColor(r.onSurface);
                    textPaint.setTextSize(AndroidUtilities.dp(6.6f));
                    textPaint.setTypeface(AndroidUtilities.bold());
                    c.drawText("PixelGram", pgCard.left + AndroidUtilities.dp(18), pgCard.centerY() + AndroidUtilities.dp(2.2f), textPaint);
                    textPaint.setTypeface(Typeface.DEFAULT);
                    textPaint.setColor(r.primary);
                    textPaint.setTextSize(AndroidUtilities.dp(5.6f));
                    textPaint.setTextAlign(Paint.Align.RIGHT);
                    c.drawText(org.pixelgram.ui.PixelGramI18n.tr("Открыть", "Open"), pgCard.right - AndroidUtilities.dp(6), pgCard.centerY() + AndroidUtilities.dp(2f), textPaint);
                    textPaint.setTextAlign(Paint.Align.LEFT);

                    // 4) EXACT 2 side-by-side tall cards (getYougramQuickGridView: "Темы и вид" & "Плагины" w/ scalloped badges!)
                    float gTop = pgCard.bottom + AndroidUtilities.dp(4);
                    float gGap = AndroidUtilities.dp(4.5f);
                    float gW = (bodyW - AndroidUtilities.dp(8) - gGap) / 2f;
                    float gH = AndroidUtilities.dp(36);
                    for (int col = 0; col < 2; col++) {
                        float tl = bodyL + AndroidUtilities.dp(4) + col * (gW + gGap);
                        RectF tile = new RectF(tl, gTop, tl + gW, gTop + gH);
                        paint.setColor(r.surfaceContainer);
                        c.drawRoundRect(tile, AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                        int badgeCol = androidx.core.graphics.ColorUtils.blendARGB(r.surfaceContainer, col == 0 ? r.primaryContainer : r.tertiaryContainer, 0.78f);
                        paint.setColor(badgeCol);
                        AvatarShapeHelper.drawScallopedBadge(c, tl + AndroidUtilities.dp(11), gTop + AndroidUtilities.dp(11), AndroidUtilities.dp(6.5f), col == 0 ? 12 : 4, paint);
                        textPaint.setColor(r.onSurface);
                        textPaint.setTextSize(AndroidUtilities.dp(6.1f));
                        textPaint.setTypeface(AndroidUtilities.bold());
                        c.drawText(col == 0 ? (org.pixelgram.ui.PixelGramI18n.tr("Темы и вид", "Themes")) : (org.pixelgram.ui.PixelGramI18n.tr("Плагины", "Plugins")), tl + AndroidUtilities.dp(5.5f), gTop + AndroidUtilities.dp(25), textPaint);
                        textPaint.setTypeface(Typeface.DEFAULT);
                        drawMiniBubbleLines(c, tl + AndroidUtilities.dp(5.5f), gTop + AndroidUtilities.dp(28.5f), tl + gW - AndroidUtilities.dp(7), androidx.core.graphics.ColorUtils.setAlphaComponent(r.onSurfaceVariant, 110));
                    }

                    // 5) Standalone "Шпион" row
                    float sTop = gTop + gH + AndroidUtilities.dp(4);
                    float sBtm = Math.min(bodyBtm - AndroidUtilities.dp(13), sTop + AndroidUtilities.dp(17));
                    if (sBtm > sTop + AndroidUtilities.dp(8)) {
                        RectF spy = new RectF(bodyL + AndroidUtilities.dp(4), sTop, bodyR - AndroidUtilities.dp(4), sBtm);
                        paint.setColor(r.surfaceContainerLowest);
                        c.drawRoundRect(spy, AndroidUtilities.dp(8), AndroidUtilities.dp(8), paint);
                        paint.setColor(r.secondaryContainer);
                        c.drawRoundRect(new RectF(spy.left + AndroidUtilities.dp(5), spy.centerY() - AndroidUtilities.dp(4.2f), spy.left + AndroidUtilities.dp(13.5f), spy.centerY() + AndroidUtilities.dp(4.2f)), AndroidUtilities.dp(2.5f), AndroidUtilities.dp(2.5f), paint);
                        textPaint.setColor(r.onSurface);
                        textPaint.setTextSize(AndroidUtilities.dp(6.4f));
                        textPaint.setTypeface(AndroidUtilities.bold());
                        c.drawText(org.pixelgram.ui.PixelGramI18n.tr("Шпион", "Spy"), spy.left + AndroidUtilities.dp(17), spy.centerY() + AndroidUtilities.dp(2.3f), textPaint);
                        textPaint.setTypeface(Typeface.DEFAULT);
                    }
                    textPaint.setColor(r.primary);
                    textPaint.setTextSize(AndroidUtilities.dp(7.5f));
                    textPaint.setTextAlign(Paint.Align.CENTER);
                    c.drawText("PixelGram", midX, bodyBtm - AndroidUtilities.dp(3), textPaint);
                    textPaint.setTextAlign(Paint.Align.LEFT);
                }
            } else if (pos == systemColorRow) {
                // Before: manual HEX badge; After: Android wallpaper mountains feeding dynamic green accent
                int sysAccent = after ? 0xFF34A853 : 0xFF917BBD;
                paint.setColor(r.surfaceContainerLowest);
                c.drawRoundRect(new RectF(bodyL, bodyTop, bodyR, bodyBtm), AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                // Top source card (HEX box vs mini wallpaper)
                RectF src = new RectF(midX - AndroidUtilities.dp(26), bodyTop + AndroidUtilities.dp(10), midX + AndroidUtilities.dp(26), bodyTop + AndroidUtilities.dp(50));
                if (after) {
                    paint.setColor(0xFF1F3B2C);
                    c.drawRoundRect(src, AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                    paint.setColor(0xFF81C995);
                    c.drawCircle(src.right - AndroidUtilities.dp(14), src.top + AndroidUtilities.dp(13), AndroidUtilities.dp(5.5f), paint);
                    android.graphics.Path mtn = new android.graphics.Path();
                    mtn.moveTo(src.left + AndroidUtilities.dp(4), src.bottom - AndroidUtilities.dp(6));
                    mtn.lineTo(src.left + AndroidUtilities.dp(20), src.top + AndroidUtilities.dp(18));
                    mtn.lineTo(src.left + AndroidUtilities.dp(34), src.bottom - AndroidUtilities.dp(12));
                    mtn.lineTo(src.left + AndroidUtilities.dp(44), src.top + AndroidUtilities.dp(22));
                    mtn.lineTo(src.right - AndroidUtilities.dp(4), src.bottom - AndroidUtilities.dp(6));
                    mtn.close();
                    paint.setColor(0xFF34A853);
                    c.drawPath(mtn, paint);
                } else {
                    paint.setColor(0xFF917BBD);
                    c.drawRoundRect(src, AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                    textPaint.setColor(0xFFFFFFFF);
                    textPaint.setTextSize(AndroidUtilities.dp(8.5f));
                    textPaint.setTypeface(AndroidUtilities.bold());
                    textPaint.setTextAlign(Paint.Align.CENTER);
                    c.drawText("#917BBD", midX, src.centerY() + AndroidUtilities.dp(3), textPaint);
                    textPaint.setTypeface(Typeface.DEFAULT);
                    textPaint.setTextAlign(Paint.Align.LEFT);
                }
                // Connector dot + tinted app UI preview
                paint.setColor(sysAccent);
                c.drawCircle(midX, src.bottom + AndroidUtilities.dp(11), AndroidUtilities.dp(3), paint);
                c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(10), src.bottom + AndroidUtilities.dp(20), bodyR - AndroidUtilities.dp(28), src.bottom + AndroidUtilities.dp(38)), AndroidUtilities.dp(8), AndroidUtilities.dp(8), paint);
                c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(22), src.bottom + AndroidUtilities.dp(44), bodyR - AndroidUtilities.dp(10), bodyBtm - AndroidUtilities.dp(10)), AndroidUtilities.dp(9), AndroidUtilities.dp(9), paint);
                textPaint.setColor(0xFFFFFFFF);
                textPaint.setTextSize(AndroidUtilities.dp(8.5f));
                textPaint.setTextAlign(Paint.Align.CENTER);
                c.drawText(after ? "Android" : (org.pixelgram.ui.PixelGramI18n.tr("Свой HEX", "Manual")), (bodyL + AndroidUtilities.dp(22) + bodyR - AndroidUtilities.dp(10)) / 2f, bodyBtm - AndroidUtilities.dp(17), textPaint);
                textPaint.setTextAlign(Paint.Align.LEFT);
            } else if (pos == themedIconRow) {
                float sz = AndroidUtilities.dp(26);
                paint.setColor(after ? r.primaryContainer : 0xFF2AABEE);
                rect.set(midX - sz, midY - sz - AndroidUtilities.dp(6), midX + sz, midY + sz - AndroidUtilities.dp(6));
                c.drawRoundRect(rect, AndroidUtilities.dp(14), AndroidUtilities.dp(14), paint);
                android.graphics.Path plane = new android.graphics.Path();
                float cx = rect.centerX(), cy = rect.centerY();
                plane.moveTo(cx - AndroidUtilities.dp(12), cy);
                plane.lineTo(cx + AndroidUtilities.dp(12), cy - AndroidUtilities.dp(10));
                plane.lineTo(cx + AndroidUtilities.dp(6), cy + AndroidUtilities.dp(11));
                plane.lineTo(cx - AndroidUtilities.dp(1), cy + AndroidUtilities.dp(3));
                plane.close();
                paint.setColor(after ? r.primary : 0xFFFFFFFF);
                c.drawPath(plane, paint);
                textPaint.setColor(after ? r.primary : r.onSurfaceVariant);
                textPaint.setTextSize(AndroidUtilities.dp(9.5f));
                textPaint.setTextAlign(Paint.Align.CENTER);
                c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("Под тему", "Themed")) : (org.pixelgram.ui.PixelGramI18n.tr("Сток", "Stock")), midX, btm - AndroidUtilities.dp(10), textPaint);
                textPaint.setTextAlign(Paint.Align.LEFT);
            } else if (pos == threeDotsMenuRow || pos == chatThreeDotsMenuRow) {
                // Authentic background screen mockup (Chat List with rows+bottom tabs vs Open Chat with bubbles+input bar)
                paint.setColor(r.surfaceContainerLowest);
                c.drawRoundRect(new RectF(bodyL, bodyTop, bodyR, bodyBtm), AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                // Top ActionBar
                RectF hdr = new RectF(bodyL + AndroidUtilities.dp(4), bodyTop + AndroidUtilities.dp(4), bodyR - AndroidUtilities.dp(4), bodyTop + AndroidUtilities.dp(24));
                paint.setColor(r.primaryContainer);
                c.drawRoundRect(hdr, AndroidUtilities.dp(7), AndroidUtilities.dp(7), paint);
                if (pos == chatThreeDotsMenuRow) {
                    // Inside chat header: ← + avatar + contact name bar + ⋮
                    paint.setColor(r.onPrimaryContainer);
                    textPaint.setColor(r.onPrimaryContainer);
                    textPaint.setTextSize(AndroidUtilities.dp(9f));
                    c.drawText("←", hdr.left + AndroidUtilities.dp(4), hdr.centerY() + AndroidUtilities.dp(3), textPaint);
                    paint.setColor(r.primary);
                    c.drawCircle(hdr.left + AndroidUtilities.dp(21), hdr.centerY(), AndroidUtilities.dp(6), paint);
                    paint.setColor(r.onPrimaryContainer);
                    c.drawRoundRect(new RectF(hdr.left + AndroidUtilities.dp(31), hdr.centerY() - AndroidUtilities.dp(3), hdr.left + AndroidUtilities.dp(66), hdr.centerY() + AndroidUtilities.dp(2)), AndroidUtilities.dp(2), AndroidUtilities.dp(2), paint);
                    // Background chat message bubbles + bottom input bar
                    paint.setColor(r.surfaceContainerHigh);
                    c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(8), bodyTop + AndroidUtilities.dp(60), bodyL + AndroidUtilities.dp(62), bodyTop + AndroidUtilities.dp(78)), AndroidUtilities.dp(7), AndroidUtilities.dp(7), paint);
                    paint.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(r.primaryContainer, 190));
                    c.drawRoundRect(new RectF(bodyR - AndroidUtilities.dp(64), bodyTop + AndroidUtilities.dp(88), bodyR - AndroidUtilities.dp(8), bodyTop + AndroidUtilities.dp(106)), AndroidUtilities.dp(7), AndroidUtilities.dp(7), paint);
                    paint.setColor(r.surfaceContainerHigh);
                    c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(8), bodyTop + AndroidUtilities.dp(116), bodyL + AndroidUtilities.dp(58), bodyTop + AndroidUtilities.dp(134)), AndroidUtilities.dp(7), AndroidUtilities.dp(7), paint);
                    // Bottom composer pill + send circle
                    paint.setColor(r.surfaceContainerHigh);
                    c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(6), bodyBtm - AndroidUtilities.dp(22), bodyR - AndroidUtilities.dp(26), bodyBtm - AndroidUtilities.dp(6)), AndroidUtilities.dp(8), AndroidUtilities.dp(8), paint);
                    paint.setColor(r.primary);
                    c.drawCircle(bodyR - AndroidUtilities.dp(14), bodyBtm - AndroidUtilities.dp(14), AndroidUtilities.dp(7), paint);
                } else {
                    // Chat list header: Telegram wordmark + ⋮
                    textPaint.setColor(r.onPrimaryContainer);
                    textPaint.setTextSize(AndroidUtilities.dp(8f));
                    textPaint.setTypeface(AndroidUtilities.bold());
                    c.drawText("PixelGram", hdr.left + AndroidUtilities.dp(7), hdr.centerY() + AndroidUtilities.dp(2.8f), textPaint);
                    textPaint.setTypeface(Typeface.DEFAULT);
                    // Background chat list rows (avatars + unread dot) + bottom nav bar
                    drawMiniChatRow(c, bodyL + AndroidUtilities.dp(8), bodyTop + AndroidUtilities.dp(46), bodyR - AndroidUtilities.dp(8), r.secondaryContainer, r, true, 2);
                    drawMiniChatRow(c, bodyL + AndroidUtilities.dp(8), bodyTop + AndroidUtilities.dp(78), bodyR - AndroidUtilities.dp(8), r.tertiaryContainer, r, false, 0);
                    drawMiniChatRow(c, bodyL + AndroidUtilities.dp(8), bodyTop + AndroidUtilities.dp(110), bodyR - AndroidUtilities.dp(8), r.primaryContainer, r, false, 1);
                    paint.setColor(r.surfaceContainerHigh);
                    c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(6), bodyBtm - AndroidUtilities.dp(22), bodyR - AndroidUtilities.dp(6), bodyBtm - AndroidUtilities.dp(5)), AndroidUtilities.dp(8), AndroidUtilities.dp(8), paint);
                    for (int tabIdx = 0; tabIdx < 3; tabIdx++) {
                        float ix = bodyL + (bodyW) * (tabIdx + 0.5f) / 3f;
                        drawMiniIcon(c, tabIdx, ix, bodyBtm - AndroidUtilities.dp(13.5f), AndroidUtilities.dp(4), tabIdx == 0 ? r.primary : r.onSurfaceVariant);
                    }
                }
                // ⋮ dots on right side of header
                paint.setColor(r.onPrimaryContainer);
                for (int d = -1; d <= 1; d++) c.drawCircle(hdr.right - AndroidUtilities.dp(8), hdr.centerY() + AndroidUtilities.dp(d * 3.5f), AndroidUtilities.dp(1.2f), paint);
                // Popup anchored right under ⋮
                RectF pop = new RectF(bodyL + AndroidUtilities.dp(16), bodyTop + AndroidUtilities.dp(26), bodyR - AndroidUtilities.dp(6), bodyBtm - AndroidUtilities.dp(28));
                paint.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(r.surfaceContainerHighest, 244));
                c.drawRoundRect(pop, AndroidUtilities.dp(9), AndroidUtilities.dp(9), paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(AndroidUtilities.dpf2(0.8f));
                paint.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(r.outline, 100));
                c.drawRoundRect(pop, AndroidUtilities.dp(9), AndroidUtilities.dp(9), paint);
                paint.setStyle(Paint.Style.FILL);
                String[] items = (pos == chatThreeDotsMenuRow)
                        ? (after
                                ? new String[]{"✓ " + PixelGramI18n.t("short_search"), "✓ " + PixelGramI18n.t("short_lock")}
                                : new String[]{
                                        "• " + PixelGramI18n.t("short_mute"),
                                        "• " + PixelGramI18n.t("short_call"),
                                        "• " + PixelGramI18n.t("short_search"),
                                        "• " + PixelGramI18n.t("short_deleted"),
                                        "• " + PixelGramI18n.t("short_export"),
                                        "• " + PixelGramI18n.t("short_lock")
                                })
                        : (after
                                ? new String[]{"✓ " + PixelGramI18n.t("pg_ghost"), "✓ " + PixelGramI18n.t("pg_proxy")}
                                : new String[]{
                                        "• " + PixelGramI18n.t("short_theme"),
                                        "• " + PixelGramI18n.t("menu_list_items_1"),
                                        "• " + PixelGramI18n.t("menu_list_items_2"),
                                        "• " + PixelGramI18n.t("menu_list_items_3"),
                                        "• " + PixelGramI18n.t("pg_ghost"),
                                        "• " + PixelGramI18n.t("pg_proxy")
                                });
                textPaint.setTextSize(AndroidUtilities.dp(8f));
                float step = (pop.height() - AndroidUtilities.dp(10)) / Math.max(4f, items.length);
                for (int i = 0; i < items.length; i++) {
                    textPaint.setColor(after ? r.primary : r.onSurface);
                    c.drawText(items[i], pop.left + AndroidUtilities.dp(7), pop.top + AndroidUtilities.dp(13) + i * step, textPaint);
                }
            } else if (pos == downloadBadgeRow) {
                paint.setColor(r.surfaceContainerLowest);
                c.drawRoundRect(new RectF(bodyL, bodyTop, bodyR, bodyBtm), AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                RectF hdr = new RectF(bodyL + AndroidUtilities.dp(4), bodyTop + AndroidUtilities.dp(8), bodyR - AndroidUtilities.dp(4), bodyTop + AndroidUtilities.dp(38));
                paint.setColor(r.primaryContainer);
                c.drawRoundRect(hdr, AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                textPaint.setColor(r.onPrimaryContainer);
                textPaint.setTextSize(AndroidUtilities.dp(10));
                textPaint.setTypeface(AndroidUtilities.bold());
                c.drawText(org.pixelgram.ui.PixelGramI18n.tr("Чаты", "Chats"), hdr.left + AndroidUtilities.dp(10), hdr.centerY() + AndroidUtilities.dp(3.5f), textPaint);
                textPaint.setTypeface(Typeface.DEFAULT);
                if (after) {
                    float dx = hdr.right - AndroidUtilities.dp(28), dy = hdr.centerY();
                    paint.setColor(r.primary);
                    c.drawCircle(dx, dy, AndroidUtilities.dp(8.5f), paint);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(AndroidUtilities.dp(1.6f));
                    paint.setColor(r.onPrimary);
                    c.drawLine(dx, dy - AndroidUtilities.dp(4), dx, dy + AndroidUtilities.dp(3.2f), paint);
                    c.drawLine(dx - AndroidUtilities.dp(3.2f), dy + AndroidUtilities.dp(0.3f), dx, dy + AndroidUtilities.dp(3.6f), paint);
                    c.drawLine(dx + AndroidUtilities.dp(3.2f), dy + AndroidUtilities.dp(0.3f), dx, dy + AndroidUtilities.dp(3.6f), paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(AndroidUtilities.dp(1.5f));
                paint.setColor(r.onPrimaryContainer);
                float mx = hdr.right - AndroidUtilities.dp(11), my = hdr.centerY() - AndroidUtilities.dp(1.5f);
                c.drawCircle(mx, my, AndroidUtilities.dp(3.5f), paint);
                c.drawLine(mx + AndroidUtilities.dp(2.5f), my + AndroidUtilities.dp(2.5f), mx + AndroidUtilities.dp(5.5f), my + AndroidUtilities.dp(5.5f), paint);
                paint.setStyle(Paint.Style.FILL);
                drawMiniChatRow(c, bodyL + AndroidUtilities.dp(8), bodyTop + AndroidUtilities.dp(60), bodyR - AndroidUtilities.dp(6), r.secondaryContainer, r, false, 0);
                drawMiniChatRow(c, bodyL + AndroidUtilities.dp(8), bodyTop + AndroidUtilities.dp(88), bodyR - AndroidUtilities.dp(6), r.tertiaryContainer, r, false, 0);
                drawMiniChatRow(c, bodyL + AndroidUtilities.dp(8), bodyTop + AndroidUtilities.dp(116), bodyR - AndroidUtilities.dp(6), r.primaryContainer, r, false, 0);
            } else if (pos == hideSearchRow) {
                paint.setColor(r.surfaceContainerLowest);
                c.drawRoundRect(new RectF(bodyL, bodyTop, bodyR, bodyBtm), AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                float yStart = bodyTop + AndroidUtilities.dp(8);
                if (!after) {
                    RectF sb = new RectF(bodyL + AndroidUtilities.dp(6), yStart, bodyR - AndroidUtilities.dp(6), yStart + AndroidUtilities.dp(22));
                    paint.setColor(r.surfaceContainerHigh);
                    c.drawRoundRect(sb, AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(AndroidUtilities.dp(1.3f));
                    paint.setColor(r.onSurfaceVariant);
                    c.drawCircle(sb.left + AndroidUtilities.dp(11), sb.centerY() - AndroidUtilities.dp(1), AndroidUtilities.dp(3.2f), paint);
                    c.drawLine(sb.left + AndroidUtilities.dp(13.2f), sb.centerY() + AndroidUtilities.dp(1.2f), sb.left + AndroidUtilities.dp(15.6f), sb.centerY() + AndroidUtilities.dp(3.6f), paint);
                    paint.setStyle(Paint.Style.FILL);
                    textPaint.setColor(r.onSurfaceVariant);
                    textPaint.setTextSize(AndroidUtilities.dp(9f));
                    c.drawText(org.pixelgram.ui.PixelGramI18n.tr("Поиск чатов", "Search"), sb.left + AndroidUtilities.dp(20), sb.centerY() + AndroidUtilities.dp(3f), textPaint);
                    yStart += AndroidUtilities.dp(30);
                }
                int count = after ? 4 : 3;
                for (int i = 0; i < count; i++) {
                    float cy = yStart + AndroidUtilities.dp(14 + i * 28);
                    if (cy < bodyBtm - AndroidUtilities.dp(10)) {
                        drawMiniChatRow(c, bodyL + AndroidUtilities.dp(8), cy, bodyR - AndroidUtilities.dp(6),
                                i % 2 == 0 ? r.primaryContainer : r.secondaryContainer, r, false, 0);
                    }
                }
            } else if (pos == onlineStatusRow || pos == hideUnreadRow) {
                paint.setColor(r.surfaceContainerLowest);
                c.drawRoundRect(new RectF(bodyL, bodyTop, bodyR, bodyBtm), AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                drawMiniChatRow(c, bodyL + AndroidUtilities.dp(8), midY - AndroidUtilities.dp(24), bodyR - AndroidUtilities.dp(8),
                        r.primaryContainer, r, pos == onlineStatusRow && after, pos == hideUnreadRow && !after ? 12 : 0);
                drawMiniChatRow(c, bodyL + AndroidUtilities.dp(8), midY + AndroidUtilities.dp(4), bodyR - AndroidUtilities.dp(8),
                        r.secondaryContainer, r, pos == onlineStatusRow && after, pos == hideUnreadRow && !after ? 3 : 0);
                drawMiniChatRow(c, bodyL + AndroidUtilities.dp(8), midY + AndroidUtilities.dp(32), bodyR - AndroidUtilities.dp(8),
                        r.tertiaryContainer, r, false, 0);
            } else if (pos == tabViewModeRow || pos == tabStrokeRow || pos == bottomBarRow || pos == foldersBottomRow) {
                paint.setColor(r.surfaceContainerLowest);
                c.drawRoundRect(new RectF(bodyL, bodyTop, bodyR, bodyBtm), AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                // Sample chat lines in the other area
                float contentTop = (pos == foldersBottomRow && !after) ? bodyTop + AndroidUtilities.dp(42) : bodyTop + AndroidUtilities.dp(14);
                drawMiniChatRow(c, bodyL + AndroidUtilities.dp(8), contentTop + AndroidUtilities.dp(8), bodyR - AndroidUtilities.dp(8), r.primaryContainer, r, false, 0);
                drawMiniChatRow(c, bodyL + AndroidUtilities.dp(8), contentTop + AndroidUtilities.dp(36), bodyR - AndroidUtilities.dp(8), r.secondaryContainer, r, false, 0);
                // Bar
                float barY = (pos == foldersBottomRow && !after) ? bodyTop + AndroidUtilities.dp(7) : bodyBtm - AndroidUtilities.dp(37);
                RectF bar = new RectF(bodyL + AndroidUtilities.dp(5), barY, bodyR - AndroidUtilities.dp(5), barY + AndroidUtilities.dp(31));
                paint.setColor(r.surfaceContainerHigh);
                c.drawRoundRect(bar, AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                int cnt = (pos == bottomBarRow && after) ? 2 : 3;
                float seg = (bar.width() - AndroidUtilities.dp(8)) / cnt;
                for (int i = 0; i < cnt; i++) {
                    RectF pill = new RectF(bar.left + AndroidUtilities.dp(4) + i * seg, bar.top + AndroidUtilities.dp(4), bar.left + AndroidUtilities.dp(4) + (i + 1) * seg, bar.bottom - AndroidUtilities.dp(4));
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
                    int col = (i == 0) ? r.primary : r.onSurfaceVariant;
                    if (pos == foldersBottomRow) {
                        textPaint.setColor(col);
                        textPaint.setTextSize(AndroidUtilities.dp(8.5f));
                        textPaint.setTextAlign(Paint.Align.CENTER);
                        String lbl = i == 0 ? (org.pixelgram.ui.PixelGramI18n.tr("Все", "All")) : (i == 1 ? (org.pixelgram.ui.PixelGramI18n.tr("Личн", "Priv")) : (org.pixelgram.ui.PixelGramI18n.tr("Кан", "Ch")));
                        c.drawText(lbl, pill.centerX(), pill.centerY() + AndroidUtilities.dp(3f), textPaint);
                        textPaint.setTextAlign(Paint.Align.LEFT);
                    } else if (pos == tabViewModeRow && !after) {
                        drawMiniIcon(c, i, pill.centerX(), pill.centerY() - AndroidUtilities.dp(4), AndroidUtilities.dp(4.2f), col);
                        textPaint.setColor(col);
                        textPaint.setTextSize(AndroidUtilities.dp(6.5f));
                        textPaint.setTextAlign(Paint.Align.CENTER);
                        String lbl = i == 0 ? (org.pixelgram.ui.PixelGramI18n.tr("Чаты", "Chats")) : (i == 1 ? (org.pixelgram.ui.PixelGramI18n.tr("Конт", "Cont")) : (org.pixelgram.ui.PixelGramI18n.tr("Наст", "Set")));
                        c.drawText(lbl, pill.centerX(), pill.bottom - AndroidUtilities.dp(2.5f), textPaint);
                        textPaint.setTextAlign(Paint.Align.LEFT);
                    } else {
                        drawMiniIcon(c, i, pill.centerX(), pill.centerY(), AndroidUtilities.dp(5.2f), col);
                    }
                }
            } else if (pos == darkModeRow) {
                paint.setColor(after ? 0xFF141218 : 0xFFF5F5F7);
                c.drawRoundRect(new RectF(bodyL, bodyTop, bodyR, bodyBtm), AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                // Sun / Moon icon
                float icx = midX, icy = bodyTop + AndroidUtilities.dp(20);
                if (after) {
                    paint.setColor(0xFFD0BCFF);
                    c.drawCircle(icx, icy, AndroidUtilities.dp(9), paint);
                    paint.setColor(0xFF141218);
                    c.drawCircle(icx + AndroidUtilities.dp(4), icy - AndroidUtilities.dp(3), AndroidUtilities.dp(7.5f), paint);
                } else {
                    paint.setColor(0xFFFFA000);
                    c.drawCircle(icx, icy, AndroidUtilities.dp(6.5f), paint);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(AndroidUtilities.dp(1.5f));
                    for (int k = 0; k < 8; k++) {
                        double a = k * Math.PI / 4.0;
                        c.drawLine(icx + (float) Math.cos(a) * AndroidUtilities.dp(9), icy + (float) Math.sin(a) * AndroidUtilities.dp(9),
                                icx + (float) Math.cos(a) * AndroidUtilities.dp(11.5f), icy + (float) Math.sin(a) * AndroidUtilities.dp(11.5f), paint);
                    }
                    paint.setStyle(Paint.Style.FILL);
                }
                // Mini bubbles
                paint.setColor(after ? 0xFF2B2930 : 0xFFFFFFFF);
                c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(7), bodyTop + AndroidUtilities.dp(40), bodyR - AndroidUtilities.dp(24), bodyTop + AndroidUtilities.dp(64)), AndroidUtilities.dp(9), AndroidUtilities.dp(9), paint);
                paint.setColor(after ? 0xFFD0BCFF : 0xFF2196F3);
                c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(22), bodyTop + AndroidUtilities.dp(74), bodyR - AndroidUtilities.dp(7), bodyTop + AndroidUtilities.dp(98)), AndroidUtilities.dp(9), AndroidUtilities.dp(9), paint);
                drawMiniBubbleLines(c, bodyL + AndroidUtilities.dp(14), bodyTop + AndroidUtilities.dp(50), bodyR - AndroidUtilities.dp(36), after ? 0xFFE6E0E9 : 0xFF212121);
                drawMiniBubbleLines(c, bodyL + AndroidUtilities.dp(30), bodyTop + AndroidUtilities.dp(84), bodyR - AndroidUtilities.dp(16), after ? 0xFF381E72 : 0xFFFFFFFF);
            } else if (pos == transparencyRow) {
                paint.setColor(r.surfaceContainerLowest);
                c.drawRoundRect(new RectF(bodyL, bodyTop, bodyR, bodyBtm), AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                // Bright colorful circles behind card
                paint.setColor(r.primary);
                c.drawCircle(bodyL + AndroidUtilities.dp(24), bodyTop + AndroidUtilities.dp(36), AndroidUtilities.dp(16), paint);
                paint.setColor(r.tertiary);
                c.drawCircle(bodyR - AndroidUtilities.dp(26), bodyBtm - AndroidUtilities.dp(38), AndroidUtilities.dp(18), paint);
                paint.setColor(0xFFFFA000);
                c.drawCircle(midX, midY, AndroidUtilities.dp(12), paint);
                // Overlay card: solid (Before) vs frosted translucent (After)
                RectF card = new RectF(bodyL + AndroidUtilities.dp(7), bodyTop + AndroidUtilities.dp(24), bodyR - AndroidUtilities.dp(7), bodyBtm - AndroidUtilities.dp(24));
                paint.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(r.surfaceContainerHigh, after ? 145 : 255));
                c.drawRoundRect(card, AndroidUtilities.dp(12), AndroidUtilities.dp(12), paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(AndroidUtilities.dp(1.2f));
                paint.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(r.onSurface, after ? 130 : 45));
                c.drawRoundRect(card, AndroidUtilities.dp(12), AndroidUtilities.dp(12), paint);
                paint.setStyle(Paint.Style.FILL);
                textPaint.setColor(r.onSurface);
                textPaint.setTextSize(AndroidUtilities.dp(9.5f));
                textPaint.setTextAlign(Paint.Align.CENTER);
                c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("Стекло 60%", "Glass 60%")) : (org.pixelgram.ui.PixelGramI18n.tr("Плотно 0%", "Solid 0%")), midX, midY + AndroidUtilities.dp(3), textPaint);
                textPaint.setTextAlign(Paint.Align.LEFT);
            } else if (pos == m3ContrastRow) {
                paint.setColor(after ? 0xFF000000 : r.surfaceContainerLowest);
                c.drawRoundRect(new RectF(bodyL, bodyTop, bodyR, bodyBtm), AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                textPaint.setTextSize(AndroidUtilities.dp(22));
                textPaint.setTypeface(AndroidUtilities.bold());
                textPaint.setTextAlign(Paint.Align.CENTER);
                textPaint.setColor(after ? 0xFFFFFFFF : androidx.core.graphics.ColorUtils.setAlphaComponent(r.onSurface, 125));
                c.drawText("Aa", midX, midY - AndroidUtilities.dp(2), textPaint);
                textPaint.setTypeface(Typeface.DEFAULT);
                RectF btn = new RectF(bodyL + AndroidUtilities.dp(14), midY + AndroidUtilities.dp(14), bodyR - AndroidUtilities.dp(14), midY + AndroidUtilities.dp(36));
                paint.setColor(after ? 0xFFFFFFFF : androidx.core.graphics.ColorUtils.setAlphaComponent(r.primary, 130));
                c.drawRoundRect(btn, AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                textPaint.setColor(after ? 0xFF000000 : r.onPrimary);
                textPaint.setTextSize(AndroidUtilities.dp(9.5f));
                c.drawText(after ? "1.0" : "0.0", midX, btn.centerY() + AndroidUtilities.dp(3.5f), textPaint);
                textPaint.setTextAlign(Paint.Align.LEFT);
            } else if (pos == m3SeedRow || pos == m3VariantRow || pos == elementColorsRow || pos == m3EnableRow) {
                paint.setColor(r.surfaceContainerLowest);
                c.drawRoundRect(new RectF(bodyL, bodyTop, bodyR, bodyBtm), AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                int c1 = after ? (pos == elementColorsRow ? 0xFFE91E63 : (pos == m3SeedRow ? 0xFF0EA5E9 : r.primary)) : 0xFF607D8B;
                int c2 = after ? (pos == elementColorsRow ? 0xFF00BCD4 : (pos == m3SeedRow ? 0xFF38BDF8 : r.tertiary)) : 0xFF78909C;
                int c3 = after ? (pos == elementColorsRow ? 0xFFFF9800 : (pos == m3SeedRow ? 0xFFBAE6FD : r.primaryContainer)) : 0xFF90A4AE;
                paint.setColor(c1);
                c.drawCircle(midX - AndroidUtilities.dp(20), bodyTop + AndroidUtilities.dp(20), AndroidUtilities.dp(8), paint);
                paint.setColor(c2);
                c.drawCircle(midX, bodyTop + AndroidUtilities.dp(20), AndroidUtilities.dp(8), paint);
                paint.setColor(c3);
                c.drawCircle(midX + AndroidUtilities.dp(20), bodyTop + AndroidUtilities.dp(20), AndroidUtilities.dp(8), paint);
                // Header strip
                paint.setColor(pos == elementColorsRow && after ? c2 : c3);
                c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(6), bodyTop + AndroidUtilities.dp(36), bodyR - AndroidUtilities.dp(6), bodyTop + AndroidUtilities.dp(54)), AndroidUtilities.dp(7), AndroidUtilities.dp(7), paint);
                // Bubble 1
                paint.setColor(c3);
                c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(6), bodyTop + AndroidUtilities.dp(62), bodyR - AndroidUtilities.dp(24), bodyTop + AndroidUtilities.dp(82)), AndroidUtilities.dp(9), AndroidUtilities.dp(9), paint);
                // Bubble 2
                paint.setColor(c1);
                c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(22), bodyTop + AndroidUtilities.dp(89), bodyR - AndroidUtilities.dp(6), bodyTop + AndroidUtilities.dp(109)), AndroidUtilities.dp(9), AndroidUtilities.dp(9), paint);
            } else if (pos == pixelHapticRow || pos == pixelHapticTestRow) {
                paint.setColor(r.surfaceContainerLowest);
                c.drawRoundRect(new RectF(bodyL, bodyTop, bodyR, bodyBtm), AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                paint.setColor(after ? r.primary : r.onSurfaceVariant);
                c.drawRoundRect(new RectF(midX - AndroidUtilities.dp(14), midY - AndroidUtilities.dp(26), midX + AndroidUtilities.dp(14), midY + AndroidUtilities.dp(22)), AndroidUtilities.dp(6), AndroidUtilities.dp(6), paint);
                paint.setColor(r.surfaceContainerHigh);
                c.drawRoundRect(new RectF(midX - AndroidUtilities.dp(10.5f), midY - AndroidUtilities.dp(20), midX + AndroidUtilities.dp(10.5f), midY + AndroidUtilities.dp(16)), AndroidUtilities.dp(3.5f), AndroidUtilities.dp(3.5f), paint);
                if (after) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(AndroidUtilities.dp(2f));
                    paint.setColor(r.primary);
                    for (int k = 1; k <= 2; k++) {
                        float dx = AndroidUtilities.dp(16 + k * 6);
                        c.drawLine(midX - dx, midY - AndroidUtilities.dp(14 - k * 2.5f), midX - dx - AndroidUtilities.dp(3), midY - AndroidUtilities.dp(2), paint);
                        c.drawLine(midX - dx - AndroidUtilities.dp(3), midY - AndroidUtilities.dp(2), midX - dx, midY + AndroidUtilities.dp(10 - k * 2.5f), paint);
                        c.drawLine(midX + dx, midY - AndroidUtilities.dp(14 - k * 2.5f), midX + dx + AndroidUtilities.dp(3), midY - AndroidUtilities.dp(2), paint);
                        c.drawLine(midX + dx + AndroidUtilities.dp(3), midY - AndroidUtilities.dp(2), midX + dx, midY + AndroidUtilities.dp(10 - k * 2.5f), paint);
                    }
                    paint.setStyle(Paint.Style.FILL);
                }
            } else if (pos == pixelSoundsRow || pos == pixelSoundVolRow) {
                paint.setColor(r.surfaceContainerLowest);
                c.drawRoundRect(new RectF(bodyL, bodyTop, bodyR, bodyBtm), AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                float sx = midX - AndroidUtilities.dp(10);
                float sy = midY - AndroidUtilities.dp(6);
                paint.setColor(after ? r.primary : r.onSurfaceVariant);
                android.graphics.Path spk = new android.graphics.Path();
                spk.moveTo(sx - AndroidUtilities.dp(10), sy - AndroidUtilities.dp(6));
                spk.lineTo(sx - AndroidUtilities.dp(3), sy - AndroidUtilities.dp(6));
                spk.lineTo(sx + AndroidUtilities.dp(6), sy - AndroidUtilities.dp(14));
                spk.lineTo(sx + AndroidUtilities.dp(6), sy + AndroidUtilities.dp(14));
                spk.lineTo(sx - AndroidUtilities.dp(3), sy + AndroidUtilities.dp(6));
                spk.lineTo(sx - AndroidUtilities.dp(10), sy + AndroidUtilities.dp(6));
                spk.close();
                c.drawPath(spk, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(AndroidUtilities.dp(2.2f));
                if (after) {
                    paint.setColor(r.primary);
                    c.drawArc(new RectF(sx + AndroidUtilities.dp(3), sy - AndroidUtilities.dp(10), sx + AndroidUtilities.dp(17), sy + AndroidUtilities.dp(10)), -55, 110, false, paint);
                    c.drawArc(new RectF(sx + AndroidUtilities.dp(3), sy - AndroidUtilities.dp(17), sx + AndroidUtilities.dp(25), sy + AndroidUtilities.dp(17)), -55, 110, false, paint);
                } else {
                    paint.setColor(r.error);
                    c.drawLine(sx + AndroidUtilities.dp(11), sy - AndroidUtilities.dp(8), sx + AndroidUtilities.dp(22), sy + AndroidUtilities.dp(8), paint);
                    c.drawLine(sx + AndroidUtilities.dp(22), sy - AndroidUtilities.dp(8), sx + AndroidUtilities.dp(11), sy + AndroidUtilities.dp(8), paint);
                }
                paint.setStyle(Paint.Style.FILL);
                // Volume bar
                RectF track = new RectF(bodyL + AndroidUtilities.dp(16), bodyBtm - AndroidUtilities.dp(20), bodyR - AndroidUtilities.dp(16), bodyBtm - AndroidUtilities.dp(14));
                paint.setColor(r.surfaceContainerHigh);
                c.drawRoundRect(track, AndroidUtilities.dp(3), AndroidUtilities.dp(3), paint);
                if (after) {
                    paint.setColor(r.primary);
                    c.drawRoundRect(new RectF(track.left, track.top, track.left + track.width() * 0.75f, track.bottom), AndroidUtilities.dp(3), AndroidUtilities.dp(3), paint);
                }
            } else if (pos == pixelMotionRow || pos == pixelMotionSpeedRow) {
                paint.setColor(r.surfaceContainerLowest);
                c.drawRoundRect(new RectF(bodyL, bodyTop, bodyR, bodyBtm), AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                // Subtle baseline
                paint.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(r.outlineVariant, 120));
                c.drawLine(bodyL + AndroidUtilities.dp(10), midY + AndroidUtilities.dp(14), bodyR - AndroidUtilities.dp(10), midY + AndroidUtilities.dp(14), paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(AndroidUtilities.dp(2.5f));
                android.graphics.Path curve = new android.graphics.Path();
                float lx = bodyL + AndroidUtilities.dp(12), rx = bodyR - AndroidUtilities.dp(12);
                if (after) {
                    paint.setColor(r.primary);
                    curve.moveTo(lx, midY + AndroidUtilities.dp(14));
                    curve.cubicTo(lx + (rx - lx) * 0.25f, midY - AndroidUtilities.dp(34), lx + (rx - lx) * 0.50f, midY + AndroidUtilities.dp(10), lx + (rx - lx) * 0.72f, midY - AndroidUtilities.dp(16));
                    curve.quadTo(lx + (rx - lx) * 0.86f, midY - AndroidUtilities.dp(4), rx, midY - AndroidUtilities.dp(8));
                    c.drawPath(curve, paint);
                    paint.setStyle(Paint.Style.FILL);
                    c.drawCircle(rx, midY - AndroidUtilities.dp(8), AndroidUtilities.dp(4.5f), paint);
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
                paint.setColor(r.surfaceContainerLowest);
                c.drawRoundRect(new RectF(bodyL, bodyTop, bodyR, bodyBtm), AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                float pad = (pos == cardMarginRow && after) ? AndroidUtilities.dp(16) : AndroidUtilities.dp(4);
                float rr = (pos == bubbleRadiusRow || pos == cardRadiusRow) ? AndroidUtilities.dp(after ? 18 : 3) : AndroidUtilities.dp(10);
                paint.setColor(r.primaryContainer);
                rect.set(bodyL + pad, bodyTop + AndroidUtilities.dp(18), bodyR - pad, midY - AndroidUtilities.dp(4));
                c.drawRoundRect(rect, rr, rr, paint);
                paint.setColor(r.secondaryContainer);
                rect.set(bodyL + pad, midY + AndroidUtilities.dp(6), bodyR - pad, bodyBtm - AndroidUtilities.dp(18));
                c.drawRoundRect(rect, rr, rr, paint);
            } else if (pos == monochromeIconsRow) {
                paint.setColor(r.surfaceContainerLowest);
                c.drawRoundRect(new RectF(bodyL, bodyTop, bodyR, bodyBtm), AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                int[] cols = after ? new int[]{r.primary, r.primary, r.primary, r.primary} : new int[]{0xFF2AABEE, 0xFFFF9500, 0xFF34C759, 0xFFFF3B30};
                for (int i = 0; i < 4; i++) {
                    float cy = bodyTop + AndroidUtilities.dp(18 + i * 26);
                    paint.setColor(cols[i]);
                    c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(10), cy - AndroidUtilities.dp(7), bodyL + AndroidUtilities.dp(24), cy + AndroidUtilities.dp(7)), AndroidUtilities.dp(4), AndroidUtilities.dp(4), paint);
                    drawMiniBubbleLines(c, bodyL + AndroidUtilities.dp(31), cy - AndroidUtilities.dp(2.5f), bodyR - AndroidUtilities.dp(10), androidx.core.graphics.ColorUtils.setAlphaComponent(r.onSurface, 160));
                }
            } else if (pos == hideBubbleTailRow) {
                paint.setColor(r.surfaceContainerLowest);
                c.drawRoundRect(new RectF(bodyL, bodyTop, bodyR, bodyBtm), AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                paint.setColor(r.primary);
                rect.set(bodyL + AndroidUtilities.dp(10), midY - AndroidUtilities.dp(18), bodyR - AndroidUtilities.dp(10), midY + AndroidUtilities.dp(18));
                c.drawRoundRect(rect, AndroidUtilities.dp(13), AndroidUtilities.dp(13), paint);
                if (!after) {
                    android.graphics.Path p = new android.graphics.Path();
                    p.moveTo(rect.right - AndroidUtilities.dp(11), rect.bottom);
                    p.lineTo(rect.right + AndroidUtilities.dp(5), rect.bottom);
                    p.lineTo(rect.right - AndroidUtilities.dp(2), rect.bottom - AndroidUtilities.dp(12));
                    p.close();
                    c.drawPath(p, paint);
                }
                textPaint.setColor(r.onPrimary);
                textPaint.setTextSize(AndroidUtilities.dp(11));
                c.drawText(org.pixelgram.ui.PixelGramI18n.tr("Привет!", "Hello!"), rect.left + AndroidUtilities.dp(12), midY + AndroidUtilities.dp(4), textPaint);
            } else if (pos == avatarShapeRow || pos == avatarRadiusRow) {
                paint.setColor(r.surfaceContainerLowest);
                c.drawRoundRect(new RectF(bodyL, bodyTop, bodyR, bodyBtm), AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                paint.setColor(r.primaryContainer);
                float sz = AndroidUtilities.dp(28);
                if (after) {
                    rect.set(midX - sz, midY - sz - AndroidUtilities.dp(4), midX + sz, midY + sz - AndroidUtilities.dp(4));
                    c.drawRoundRect(rect, AndroidUtilities.dp(12), AndroidUtilities.dp(12), paint);
                } else {
                    c.drawCircle(midX, midY - AndroidUtilities.dp(4), sz, paint);
                }
                textPaint.setColor(r.onPrimaryContainer);
                textPaint.setTextSize(AndroidUtilities.dp(14));
                textPaint.setTypeface(AndroidUtilities.bold());
                textPaint.setTextAlign(Paint.Align.CENTER);
                c.drawText("PG", midX, midY + AndroidUtilities.dp(1), textPaint);
                textPaint.setTypeface(Typeface.DEFAULT);
                textPaint.setTextSize(AndroidUtilities.dp(9f));
                textPaint.setColor(after ? r.primary : r.onSurfaceVariant);
                c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("Квадрат", "Rounded")) : (org.pixelgram.ui.PixelGramI18n.tr("Круг", "Circle")), midX, bodyBtm - AndroidUtilities.dp(9), textPaint);
                textPaint.setTextAlign(Paint.Align.LEFT);
            } else if (pos == yougramGridRow || pos == yougramSnowRow || pos == snowEverywhereRow) {
                paint.setColor(r.surfaceContainerLowest);
                c.drawRoundRect(new RectF(bodyL, bodyTop, bodyR, bodyBtm), AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                if (pos == yougramGridRow) {
                    if (after) {
                        paint.setStyle(Paint.Style.STROKE);
                        paint.setStrokeWidth(AndroidUtilities.dp(0.9f));
                        paint.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(r.primary, 120));
                        for (float gx = bodyL + AndroidUtilities.dp(14); gx < bodyR; gx += AndroidUtilities.dp(16)) c.drawLine(gx, bodyTop + AndroidUtilities.dp(4), gx, bodyBtm - AndroidUtilities.dp(4), paint);
                        for (float gy = bodyTop + AndroidUtilities.dp(14); gy < bodyBtm; gy += AndroidUtilities.dp(16)) c.drawLine(bodyL + AndroidUtilities.dp(4), gy, bodyR - AndroidUtilities.dp(4), gy, paint);
                        c.drawCircle(midX - AndroidUtilities.dp(18), midY + AndroidUtilities.dp(18), AndroidUtilities.dp(11), paint);
                        c.drawCircle(midX + AndroidUtilities.dp(20), bodyTop + AndroidUtilities.dp(22), AndroidUtilities.dp(9), paint);
                        paint.setStyle(Paint.Style.FILL);
                    }
                    paint.setColor(r.secondaryContainer);
                    c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(8), bodyTop + AndroidUtilities.dp(28), bodyR - AndroidUtilities.dp(28), bodyTop + AndroidUtilities.dp(50)), AndroidUtilities.dp(9), AndroidUtilities.dp(9), paint);
                    paint.setColor(r.primary);
                    c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(28), bodyTop + AndroidUtilities.dp(60), bodyR - AndroidUtilities.dp(8), bodyTop + AndroidUtilities.dp(82)), AndroidUtilities.dp(9), AndroidUtilities.dp(9), paint);
                } else {
                    // Header bar + chat rows below; snowflakes in header vs everywhere
                    paint.setColor(r.primaryContainer);
                    c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(4), bodyTop + AndroidUtilities.dp(4), bodyR - AndroidUtilities.dp(4), bodyTop + AndroidUtilities.dp(34)), AndroidUtilities.dp(8), AndroidUtilities.dp(8), paint);
                    drawMiniChatRow(c, bodyL + AndroidUtilities.dp(8), bodyTop + AndroidUtilities.dp(56), bodyR - AndroidUtilities.dp(8), r.secondaryContainer, r, false, 0);
                    drawMiniChatRow(c, bodyL + AndroidUtilities.dp(8), bodyTop + AndroidUtilities.dp(86), bodyR - AndroidUtilities.dp(8), r.tertiaryContainer, r, false, 0);
                    drawMiniChatRow(c, bodyL + AndroidUtilities.dp(8), bodyTop + AndroidUtilities.dp(114), bodyR - AndroidUtilities.dp(8), r.primaryContainer, r, false, 0);
                    if (after || pos == snowEverywhereRow) {
                        drawSnowflake(c, bodyL + AndroidUtilities.dp(20), bodyTop + AndroidUtilities.dp(18), AndroidUtilities.dp(5), r.primary);
                        drawSnowflake(c, bodyR - AndroidUtilities.dp(22), bodyTop + AndroidUtilities.dp(14), AndroidUtilities.dp(4.2f), r.primary);
                        drawSnowflake(c, midX, bodyTop + AndroidUtilities.dp(26), AndroidUtilities.dp(3.8f), r.onPrimaryContainer);
                    }
                    if (after && pos == snowEverywhereRow) {
                        drawSnowflake(c, bodyL + AndroidUtilities.dp(26), bodyTop + AndroidUtilities.dp(62), AndroidUtilities.dp(4.6f), r.primary);
                        drawSnowflake(c, bodyR - AndroidUtilities.dp(20), bodyTop + AndroidUtilities.dp(82), AndroidUtilities.dp(5f), r.primary);
                        drawSnowflake(c, midX - AndroidUtilities.dp(8), bodyTop + AndroidUtilities.dp(110), AndroidUtilities.dp(4.2f), r.primary);
                    }
                }
            } else if (pos == folderViewModeRow || pos == folderStrokeRow || pos == folderHideUnreadRow || pos == hideAllChatsRow) {
                paint.setColor(r.surfaceContainerLowest);
                c.drawRoundRect(new RectF(bodyL, bodyTop, bodyR, bodyBtm), AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                RectF fBar = new RectF(bodyL + AndroidUtilities.dp(4), bodyTop + AndroidUtilities.dp(12), bodyR - AndroidUtilities.dp(4), bodyTop + AndroidUtilities.dp(42));
                paint.setColor(r.surfaceContainerHigh);
                c.drawRoundRect(fBar, AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                if (after && pos == folderStrokeRow) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(AndroidUtilities.dp(1.5f));
                    paint.setColor(r.primary);
                    c.drawRoundRect(new RectF(fBar.left + AndroidUtilities.dp(4), fBar.top + AndroidUtilities.dp(4), fBar.left + AndroidUtilities.dp(46), fBar.bottom - AndroidUtilities.dp(4)), AndroidUtilities.dp(9), AndroidUtilities.dp(9), paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                textPaint.setColor(after ? r.primary : r.onSurfaceVariant);
                textPaint.setTextSize(AndroidUtilities.dp(9.5f));
                textPaint.setTextAlign(Paint.Align.CENTER);
                if (pos == folderViewModeRow) {
                    if (after) {
                        drawMiniIcon(c, 0, fBar.left + AndroidUtilities.dp(18), fBar.centerY(), AndroidUtilities.dp(4.5f), r.primary);
                        textPaint.setTextAlign(Paint.Align.LEFT);
                        c.drawText(org.pixelgram.ui.PixelGramI18n.tr("Чаты", "Chat"), fBar.left + AndroidUtilities.dp(27), fBar.centerY() + AndroidUtilities.dp(3.2f), textPaint);
                        drawMiniIcon(c, 1, fBar.right - AndroidUtilities.dp(22), fBar.centerY(), AndroidUtilities.dp(4.5f), r.onSurfaceVariant);
                    } else {
                        c.drawText(org.pixelgram.ui.PixelGramI18n.tr("Все  Личные", "All  Private"), midX, fBar.centerY() + AndroidUtilities.dp(3.2f), textPaint);
                    }
                } else if (pos == folderHideUnreadRow) {
                    c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("Все   Личные", "All   Private")) : (org.pixelgram.ui.PixelGramI18n.tr("Все 5  Личн 2", "All 5  Priv 2")), midX, fBar.centerY() + AndroidUtilities.dp(3.2f), textPaint);
                } else if (pos == hideAllChatsRow) {
                    c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("Личн  Каналы", "Priv  Chan")) : (org.pixelgram.ui.PixelGramI18n.tr("Все  Личные", "All  Private")), midX, fBar.centerY() + AndroidUtilities.dp(3.2f), textPaint);
                } else {
                    c.drawText(org.pixelgram.ui.PixelGramI18n.tr("Все   Личные", "All   Private"), midX, fBar.centerY() + AndroidUtilities.dp(3.2f), textPaint);
                }
                textPaint.setTextAlign(Paint.Align.LEFT);
                drawMiniChatRow(c, bodyL + AndroidUtilities.dp(8), bodyTop + AndroidUtilities.dp(68), bodyR - AndroidUtilities.dp(8), r.primaryContainer, r, false, 0);
                drawMiniChatRow(c, bodyL + AndroidUtilities.dp(8), bodyTop + AndroidUtilities.dp(98), bodyR - AndroidUtilities.dp(8), r.secondaryContainer, r, false, 0);
            } else if (pos == centerTitleRow || pos == headerTitleRow) {
                paint.setColor(r.surfaceContainerLowest);
                c.drawRoundRect(new RectF(bodyL, bodyTop, bodyR, bodyBtm), AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                RectF hdr = new RectF(bodyL + AndroidUtilities.dp(4), bodyTop + AndroidUtilities.dp(10), bodyR - AndroidUtilities.dp(4), bodyTop + AndroidUtilities.dp(38));
                paint.setColor(r.primaryContainer);
                c.drawRoundRect(hdr, AndroidUtilities.dp(9), AndroidUtilities.dp(9), paint);
                paint.setColor(r.primary);
                c.drawCircle(hdr.left + AndroidUtilities.dp(13), hdr.centerY(), AndroidUtilities.dp(7), paint);
                paint.setColor(r.onPrimaryContainer);
                for (int d = -1; d <= 1; d++) c.drawCircle(hdr.right - AndroidUtilities.dp(10), hdr.centerY() + AndroidUtilities.dp(d * 3.5f), AndroidUtilities.dp(1.2f), paint);
                textPaint.setColor(r.onPrimaryContainer);
                textPaint.setTextSize(AndroidUtilities.dp(9.5f));
                textPaint.setTypeface(AndroidUtilities.bold());
                if (pos == headerTitleRow) {
                    c.drawText(after ? "PixelGram" : "Telegram", hdr.left + AndroidUtilities.dp(25), hdr.centerY() + AndroidUtilities.dp(3.5f), textPaint);
                } else if (after) {
                    textPaint.setTextAlign(Paint.Align.CENTER);
                    c.drawText("Telegram", midX, hdr.centerY() + AndroidUtilities.dp(3.5f), textPaint);
                    textPaint.setTextAlign(Paint.Align.LEFT);
                } else {
                    c.drawText("Telegram", hdr.left + AndroidUtilities.dp(25), hdr.centerY() + AndroidUtilities.dp(3.5f), textPaint);
                }
                textPaint.setTypeface(Typeface.DEFAULT);
                drawMiniChatRow(c, bodyL + AndroidUtilities.dp(8), bodyTop + AndroidUtilities.dp(62), bodyR - AndroidUtilities.dp(8), r.secondaryContainer, r, false, 0);
                drawMiniChatRow(c, bodyL + AndroidUtilities.dp(8), bodyTop + AndroidUtilities.dp(92), bodyR - AndroidUtilities.dp(8), r.tertiaryContainer, r, false, 0);
            } else if (pos == hideFabRow) {
                paint.setColor(r.surfaceContainerLowest);
                c.drawRoundRect(new RectF(bodyL, bodyTop, bodyR, bodyBtm), AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                drawMiniChatRow(c, bodyL + AndroidUtilities.dp(8), bodyTop + AndroidUtilities.dp(24), bodyR - AndroidUtilities.dp(8), r.primaryContainer, r, false, 0);
                drawMiniChatRow(c, bodyL + AndroidUtilities.dp(8), bodyTop + AndroidUtilities.dp(54), bodyR - AndroidUtilities.dp(8), r.secondaryContainer, r, false, 0);
                drawMiniChatRow(c, bodyL + AndroidUtilities.dp(8), bodyTop + AndroidUtilities.dp(84), bodyR - AndroidUtilities.dp(8), r.tertiaryContainer, r, false, 0);
                if (!after) {
                    float fx = bodyR - AndroidUtilities.dp(18), fy = bodyBtm - AndroidUtilities.dp(18);
                    paint.setColor(r.primary);
                    c.drawCircle(fx, fy, AndroidUtilities.dp(12), paint);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(AndroidUtilities.dp(1.8f));
                    paint.setColor(r.onPrimary);
                    c.drawLine(fx - AndroidUtilities.dp(3.5f), fy + AndroidUtilities.dp(3.5f), fx + AndroidUtilities.dp(4), fy - AndroidUtilities.dp(4), paint);
                    paint.setStyle(Paint.Style.FILL);
                }
            } else if (pos == timeWithSecondsRow) {
                paint.setColor(r.surfaceContainerLowest);
                c.drawRoundRect(new RectF(bodyL, bodyTop, bodyR, bodyBtm), AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                RectF bbl = new RectF(bodyL + AndroidUtilities.dp(10), midY - AndroidUtilities.dp(20), bodyR - AndroidUtilities.dp(10), midY + AndroidUtilities.dp(20));
                paint.setColor(r.primary);
                c.drawRoundRect(bbl, AndroidUtilities.dp(13), AndroidUtilities.dp(13), paint);
                textPaint.setColor(r.onPrimary);
                textPaint.setTextSize(AndroidUtilities.dp(11));
                c.drawText(org.pixelgram.ui.PixelGramI18n.tr("Ок!", "Ok!"), bbl.left + AndroidUtilities.dp(12), bbl.centerY() - AndroidUtilities.dp(1), textPaint);
                textPaint.setTextSize(AndroidUtilities.dp(8.5f));
                textPaint.setTextAlign(Paint.Align.RIGHT);
                textPaint.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(r.onPrimary, 210));
                c.drawText(after ? "14:25:38" : "14:25", bbl.right - AndroidUtilities.dp(10), bbl.bottom - AndroidUtilities.dp(7), textPaint);
                textPaint.setTextAlign(Paint.Align.LEFT);
            } else if (pos == dontRoundNumbersRow) {
                paint.setColor(r.surfaceContainerLowest);
                c.drawRoundRect(new RectF(bodyL, bodyTop, bodyR, bodyBtm), AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                RectF post = new RectF(bodyL + AndroidUtilities.dp(10), midY - AndroidUtilities.dp(24), bodyR - AndroidUtilities.dp(10), midY + AndroidUtilities.dp(24));
                paint.setColor(r.secondaryContainer);
                c.drawRoundRect(post, AndroidUtilities.dp(12), AndroidUtilities.dp(12), paint);
                drawMiniBubbleLines(c, post.left + AndroidUtilities.dp(10), post.top + AndroidUtilities.dp(12), post.right - AndroidUtilities.dp(14), androidx.core.graphics.ColorUtils.setAlphaComponent(r.onSecondaryContainer, 180));
                drawMiniBubbleLines(c, post.left + AndroidUtilities.dp(10), post.top + AndroidUtilities.dp(21), post.right - AndroidUtilities.dp(28), androidx.core.graphics.ColorUtils.setAlphaComponent(r.onSecondaryContainer, 120));
                textPaint.setColor(r.primary);
                textPaint.setTextSize(AndroidUtilities.dp(10));
                textPaint.setTypeface(AndroidUtilities.bold());
                textPaint.setTextAlign(Paint.Align.RIGHT);
                c.drawText(after ? "12 418" : "12.4K", post.right - AndroidUtilities.dp(10), post.bottom - AndroidUtilities.dp(9), textPaint);
                textPaint.setTypeface(Typeface.DEFAULT);
                textPaint.setTextAlign(Paint.Align.LEFT);
            } else if (pos == materialComponentsToggleRow) {
                paint.setColor(r.surfaceContainerLowest);
                c.drawRoundRect(new RectF(bodyL, bodyTop, bodyR, bodyBtm), AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                if (!after) {
                    paint.setColor(r.primaryContainer);
                    c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(8), midY - AndroidUtilities.dp(15), bodyR - AndroidUtilities.dp(8), midY + AndroidUtilities.dp(15)), AndroidUtilities.dp(9), AndroidUtilities.dp(9), paint);
                    textPaint.setColor(r.onPrimaryContainer);
                    textPaint.setTextSize(AndroidUtilities.dp(9.5f));
                    textPaint.setTextAlign(Paint.Align.CENTER);
                    c.drawText(org.pixelgram.ui.PixelGramI18n.tr("Всё разом ▼", "All at once ▼"), midX, midY + AndroidUtilities.dp(3.5f), textPaint);
                    textPaint.setTextAlign(Paint.Align.LEFT);
                } else {
                    String[] chips = ru ? new String[]{"Чаты", "Папки", "Профиль", "Медиа"} : new String[]{"Chats", "Tabs", "Profile", "Media"};
                    for (int k = 0; k < 4; k++) {
                        float ry = bodyTop + AndroidUtilities.dp(11 + k * 23);
                        paint.setColor(r.surfaceContainerHigh);
                        c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(8), ry, bodyR - AndroidUtilities.dp(8), ry + AndroidUtilities.dp(18)), AndroidUtilities.dp(6), AndroidUtilities.dp(6), paint);
                        textPaint.setColor(r.onSurface);
                        textPaint.setTextSize(AndroidUtilities.dp(8.5f));
                        c.drawText(chips[k], bodyL + AndroidUtilities.dp(14), ry + AndroidUtilities.dp(12), textPaint);
                        paint.setColor(k != 3 ? r.primary : r.outline);
                        c.drawRoundRect(new RectF(bodyR - AndroidUtilities.dp(28), ry + AndroidUtilities.dp(4), bodyR - AndroidUtilities.dp(13), ry + AndroidUtilities.dp(14)), AndroidUtilities.dp(5), AndroidUtilities.dp(5), paint);
                    }
                }
            } else if (pos == matSettingsRow || pos == matChatListRow || pos == matChatsRow
                    || pos == matProfileRow || pos == matFoldersRow || pos == matControlsRow || pos == matMediaRow) {
                paint.setColor(r.surfaceContainerLowest);
                c.drawRoundRect(new RectF(bodyL, bodyTop, bodyR, bodyBtm), AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                float cr = AndroidUtilities.dp(after ? 12 : 4);
                paint.setColor(after ? r.primaryContainer : r.surfaceContainerHigh);
                if (pos == matControlsRow) {
                    c.drawRoundRect(new RectF(midX - AndroidUtilities.dp(22), midY - AndroidUtilities.dp(12), midX + AndroidUtilities.dp(22), midY + AndroidUtilities.dp(12)), AndroidUtilities.dp(12), AndroidUtilities.dp(12), paint);
                    paint.setColor(after ? r.primary : r.onSurfaceVariant);
                    c.drawCircle(after ? midX + AndroidUtilities.dp(10) : midX - AndroidUtilities.dp(10), midY, AndroidUtilities.dp(8), paint);
                } else if (pos == matFoldersRow) {
                    c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(8), midY - AndroidUtilities.dp(14), bodyR - AndroidUtilities.dp(8), midY + AndroidUtilities.dp(14)), AndroidUtilities.dp(after ? 14 : 5), AndroidUtilities.dp(after ? 14 : 5), paint);
                    paint.setColor(after ? r.primary : r.outline);
                    c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(12), midY - AndroidUtilities.dp(10), midX - AndroidUtilities.dp(2), midY + AndroidUtilities.dp(10)), AndroidUtilities.dp(after ? 10 : 4), AndroidUtilities.dp(after ? 10 : 4), paint);
                } else if (pos == matMediaRow) {
                    c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(8), bodyTop + AndroidUtilities.dp(14), bodyR - AndroidUtilities.dp(8), bodyBtm - AndroidUtilities.dp(14)), cr, cr, paint);
                    paint.setColor(after ? r.primary : r.onSurfaceVariant);
                    c.drawCircle(midX, midY, AndroidUtilities.dp(14), paint);
                } else {
                    c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(8), bodyTop + AndroidUtilities.dp(12), bodyR - AndroidUtilities.dp(8), bodyTop + AndroidUtilities.dp(46)), cr, cr, paint);
                    c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(8), bodyTop + AndroidUtilities.dp(54), bodyR - AndroidUtilities.dp(8), bodyBtm - AndroidUtilities.dp(12)), cr, cr, paint);
                    textPaint.setColor(after ? r.onPrimaryContainer : r.onSurfaceVariant);
                    textPaint.setTextSize(AndroidUtilities.dp(8.5f));
                    textPaint.setTextAlign(Paint.Align.CENTER);
                    c.drawText(after ? "Material 3" : (org.pixelgram.ui.PixelGramI18n.tr("Обычный", "Classic")), midX, bodyTop + AndroidUtilities.dp(32), textPaint);
                    textPaint.setTextAlign(Paint.Align.LEFT);
                }
            } else if (pos == profileBannerRow || pos == profileBadgeRow) {
                paint.setColor(r.surfaceContainerLowest);
                c.drawRoundRect(new RectF(bodyL, bodyTop, bodyR, bodyBtm), AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                paint.setColor(pos == profileBannerRow && after ? r.primary : r.surfaceContainerHigh);
                c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(6), bodyTop + AndroidUtilities.dp(6), bodyR - AndroidUtilities.dp(6), bodyTop + AndroidUtilities.dp(48)), AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                paint.setColor(r.primaryContainer);
                c.drawCircle(midX, bodyTop + AndroidUtilities.dp(48), AndroidUtilities.dp(16), paint);
                textPaint.setColor(r.onSurface);
                textPaint.setTextSize(AndroidUtilities.dp(10f));
                textPaint.setTypeface(AndroidUtilities.bold());
                textPaint.setTextAlign(Paint.Align.CENTER);
                c.drawText(pos == profileBadgeRow && after ? "Alex ✦" : "Alex", midX, bodyTop + AndroidUtilities.dp(82), textPaint);
                textPaint.setTypeface(Typeface.DEFAULT);
                textPaint.setTextAlign(Paint.Align.LEFT);
            } else if (pos == scrollMotionBlurRow || pos == scrollMotionBlurStrengthRow) {
                paint.setColor(r.surfaceContainerLowest);
                c.drawRoundRect(new RectF(bodyL, bodyTop, bodyR, bodyBtm), AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                for (int k = 0; k < 3; k++) {
                    float ry = bodyTop + AndroidUtilities.dp(16 + k * 28);
                    paint.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(r.primaryContainer, after ? 110 : 230));
                    c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(10), ry, bodyR - AndroidUtilities.dp(10), ry + AndroidUtilities.dp(18)), AndroidUtilities.dp(6), AndroidUtilities.dp(6), paint);
                    if (after) {
                        paint.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(r.primary, 75));
                        c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(10), ry - AndroidUtilities.dp(4), bodyR - AndroidUtilities.dp(10), ry + AndroidUtilities.dp(22)), AndroidUtilities.dp(6), AndroidUtilities.dp(6), paint);
                    }
                }
                if (pos == scrollMotionBlurStrengthRow) {
                    paint.setColor(r.primary);
                    c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(12), bodyBtm - AndroidUtilities.dp(12), after ? bodyR - AndroidUtilities.dp(16) : midX - AndroidUtilities.dp(6), bodyBtm - AndroidUtilities.dp(8)), AndroidUtilities.dp(2), AndroidUtilities.dp(2), paint);
                }
            } else if (pos == animSlidingPillRow || pos == animSpringMessagesRow || pos == animReactionBounceRow
                    || pos == animSoftRevealRow || pos == animSpringPageDownRow) {
                paint.setColor(r.surfaceContainerLowest);
                c.drawRoundRect(new RectF(bodyL, bodyTop, bodyR, bodyBtm), AndroidUtilities.dp(11), AndroidUtilities.dp(11), paint);
                if (pos == animSlidingPillRow) {
                    paint.setColor(r.surfaceContainerHigh);
                    c.drawRoundRect(new RectF(bodyL + AndroidUtilities.dp(8), midY - AndroidUtilities.dp(14), bodyR - AndroidUtilities.dp(8), midY + AndroidUtilities.dp(14)), AndroidUtilities.dp(14), AndroidUtilities.dp(14), paint);
                    paint.setColor(r.primary);
                    float pl = after ? midX - AndroidUtilities.dp(6) : bodyL + AndroidUtilities.dp(12);
                    float pr = after ? bodyR - AndroidUtilities.dp(12) : midX - AndroidUtilities.dp(2);
                    c.drawRoundRect(new RectF(pl, midY - AndroidUtilities.dp(10), pr, midY + AndroidUtilities.dp(10)), AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                } else if (pos == animSpringPageDownRow) {
                    float fx = bodyR - AndroidUtilities.dp(24), fy = bodyBtm - AndroidUtilities.dp(24);
                    paint.setColor(r.primary);
                    c.drawCircle(fx, fy - (after ? AndroidUtilities.dp(6) : 0), AndroidUtilities.dp(after ? 14 : 11), paint);
                    textPaint.setColor(r.onPrimary);
                    textPaint.setTextSize(AndroidUtilities.dp(12));
                    textPaint.setTextAlign(Paint.Align.CENTER);
                    c.drawText("↓", fx, fy + AndroidUtilities.dp(after ? -2 : 4), textPaint);
                    textPaint.setTextAlign(Paint.Align.LEFT);
                } else if (pos == animReactionBounceRow) {
                    paint.setColor(r.primaryContainer);
                    float padR = after ? AndroidUtilities.dp(2) : AndroidUtilities.dp(8);
                    c.drawRoundRect(new RectF(bodyL + padR, midY - AndroidUtilities.dp(after ? 15 : 11), bodyR - padR, midY + AndroidUtilities.dp(after ? 15 : 11)), AndroidUtilities.dp(14), AndroidUtilities.dp(14), paint);
                    textPaint.setColor(r.onPrimaryContainer);
                    textPaint.setTextSize(AndroidUtilities.dp(after ? 12 : 9.5f));
                    textPaint.setTextAlign(Paint.Align.CENTER);
                    c.drawText("👍 12", midX, midY + AndroidUtilities.dp(4), textPaint);
                    textPaint.setTextAlign(Paint.Align.LEFT);
                } else {
                    int al = (pos == animSoftRevealRow && !after) ? 255 : 230;
                    paint.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(r.primaryContainer, al));
                    float inset = (pos == animSpringMessagesRow && after) ? AndroidUtilities.dp(6) : AndroidUtilities.dp(14);
                    c.drawRoundRect(new RectF(bodyL + inset, midY - AndroidUtilities.dp(16), bodyR - inset, midY + AndroidUtilities.dp(16)), AndroidUtilities.dp(12), AndroidUtilities.dp(12), paint);
                    textPaint.setColor(r.onPrimaryContainer);
                    textPaint.setTextSize(AndroidUtilities.dp(9.5f));
                    textPaint.setTextAlign(Paint.Align.CENTER);
                    c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("Плавно", "Smooth")) : (org.pixelgram.ui.PixelGramI18n.tr("Резко", "Instant")), midX, midY + AndroidUtilities.dp(3.5f), textPaint);
                    textPaint.setTextAlign(Paint.Align.LEFT);
                }
            } else if (pos == resetPresetRow || pos == resetThemeColorsRow) {
                paint.setColor(after ? r.surfaceContainerLowest : r.primaryContainer);
                c.drawRoundRect(new RectF(bodyL, midY - AndroidUtilities.dp(18), bodyR, midY + AndroidUtilities.dp(18)), AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                textPaint.setColor(after ? r.onSurface : r.onPrimaryContainer);
                textPaint.setTextSize(AndroidUtilities.dp(10));
                textPaint.setTextAlign(Paint.Align.CENTER);
                c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("По умолчанию", "Defaults")) : (org.pixelgram.ui.PixelGramI18n.tr("Свои правки", "Customized")), midX, midY + AndroidUtilities.dp(3.5f), textPaint);
                textPaint.setTextAlign(Paint.Align.LEFT);
            } else {
                paint.setColor(after ? r.primaryContainer : r.surfaceContainerLowest);
                rect.set(bodyL, midY - AndroidUtilities.dp(18), bodyR, midY + AndroidUtilities.dp(18));
                c.drawRoundRect(rect, AndroidUtilities.dp(10), AndroidUtilities.dp(10), paint);
                textPaint.setColor(after ? r.onPrimaryContainer : r.onSurfaceVariant);
                textPaint.setTextSize(AndroidUtilities.dp(11));
                textPaint.setTextAlign(Paint.Align.CENTER);
                c.drawText(after ? (org.pixelgram.ui.PixelGramI18n.tr("Вкл ✓", "On ✓")) : (org.pixelgram.ui.PixelGramI18n.tr("Выкл", "Off")), midX, midY + AndroidUtilities.dp(4), textPaint);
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
                org.pixelgram.ui.PixelGramI18n.tr("Темы", "Themes"), v, true);

        String c = String.format(Locale.US, "%.1f", PixelGramConfig.m3ContrastLevel);
        PixelGramUiHelper.updateSettingsValueAt(listView, m3ContrastRow,
                org.pixelgram.ui.PixelGramI18n.tr("Контрастность M3", "M3 Contrast"), c, true);

        String hex = String.format("#%06X", M3SchemeGenerator.resolveEffectiveSeed() & 0xFFFFFF);
        PixelGramUiHelper.updateSettingsValueAt(listView, m3SeedRow,
                org.pixelgram.ui.PixelGramI18n.tr("Акцент", "Accent"), hex, true);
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
            showToneChoiceDialog(org.pixelgram.ui.PixelGramI18n.tr("Пресет кастома", "Custom preset"), presetLabels, PixelGramConfig.customPresetIndex, swatches, idx -> {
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
            PixelGramUiHelper.showChoiceDialog(getParentActivity(), org.pixelgram.ui.PixelGramI18n.tr("Вид настроек", "Settings layout"),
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
            PixelGramUiHelper.showChoiceDialog(getParentActivity(), org.pixelgram.ui.PixelGramI18n.tr("Дизайн", "Design"), options,
                    PixelGramConfig.hasAllMaterialComponents() ? 1 : 0, index -> {
                        boolean target = (index == 1);
                        if (PixelGramConfig.fullMaterialDesign == target
                                && PixelGramConfig.materialSettings == target
                                && PixelGramConfig.materialChatList == target
                                && PixelGramConfig.materialChats == target
                                && PixelGramConfig.materialProfile == target
                                && PixelGramConfig.materialFolders == target
                                && PixelGramConfig.materialControls == target
                                && PixelGramConfig.materialMedia == target) return;
                        PixelGramConfig.applyFullMaterialPreset(target);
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
        } else if (position == materialComponentsToggleRow) {
            PixelGramUiHelper.tapFeedback(view);
            materialComponentsExpanded = !materialComponentsExpanded;
            updateRows();
            if (listAdapter != null) listAdapter.notifyDataSetChanged();
        } else if (position == matSettingsRow || position == matChatListRow
                || position == matChatsRow || position == matProfileRow
                || position == matFoldersRow || position == matControlsRow
                || position == matMediaRow) {
            boolean newVal;
            if (position == matSettingsRow) {
                newVal = PixelGramConfig.materialSettings = !PixelGramConfig.materialSettings;
            } else if (position == matChatListRow) {
                newVal = PixelGramConfig.materialChatList = !PixelGramConfig.materialChatList;
            } else if (position == matChatsRow) {
                newVal = PixelGramConfig.materialChats = !PixelGramConfig.materialChats;
            } else if (position == matProfileRow) {
                newVal = PixelGramConfig.materialProfile = !PixelGramConfig.materialProfile;
            } else if (position == matFoldersRow) {
                newVal = PixelGramConfig.materialFolders = !PixelGramConfig.materialFolders;
            } else if (position == matControlsRow) {
                newVal = PixelGramConfig.materialControls = !PixelGramConfig.materialControls;
            } else {
                newVal = PixelGramConfig.materialMedia = !PixelGramConfig.materialMedia;
            }
            PixelGramConfig.syncFullMaterialFlag();
            PixelGramConfig.save();
            org.telegram.utils.glass.GlassEngine.getCurrentGlassSettings();
            PixelGramUiHelper.animateSwitch(view, newVal);
            updateRows();
            if (listAdapter != null) listAdapter.notifyDataSetChanged();
            Theme.refreshThemeColors(true, false);
            AndroidUtilities.runOnUIThread(() -> {
                if (LaunchActivity.instance != null) LaunchActivity.instance.rebuildAllFragments(true);
                else syncThemeUi();
            }, 140);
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
            showToneChoiceDialog(org.pixelgram.ui.PixelGramI18n.tr("Темы", "Themes"), VARIANT_NAMES, PixelGramConfig.m3Variant, swatches, idx -> {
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
            showToneChoiceDialog(org.pixelgram.ui.PixelGramI18n.tr("Контрастность M3", "M3 Contrast Level"), items, sel, swatches, idx -> {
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
        } else if (position == profileBannerRow) {
            PixelGramUiHelper.tapFeedback(view);
            org.pixelgram.PixelGramProfileManager.showBannerStudioDialog(this, () -> {
                if (listAdapter != null && profileBannerRow >= 0) {
                    listAdapter.notifyItemChanged(profileBannerRow);
                }
            });
        } else if (position == profileBadgeRow) {
            PixelGramConfig.pixelgramBadgeEnabled = !PixelGramConfig.pixelgramBadgeEnabled;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.pixelgramBadgeEnabled);
            org.pixelgram.PixelGramProfileManager.syncSelfProfileAsync(currentAccount);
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
            snow.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Снежинки на фоне", "Snow on background"), PixelGramConfig.chatSnowfall, false);
            snow.setBackground(Theme.getSelectorDrawable(false));
            snow.setOnClickListener(v -> {
                PixelGramConfig.chatSnowfall = !PixelGramConfig.chatSnowfall;
                PixelGramConfig.save();
                PixelGramUiHelper.animateSwitch(v, PixelGramConfig.chatSnowfall);
                if (listView != null && listView.getAdapter() != null) listView.getAdapter().notifyItemChanged(yougramGridRow);
            });
            PixelGramUiHelper.showChoiceDialog(getParentActivity(),
                    org.pixelgram.ui.PixelGramI18n.tr("Фон чата", "Chat Background"), bgNames, PixelGramConfig.chatBgMode, snow, idx -> {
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
                                    org.pixelgram.ui.PixelGramI18n.tr("Фон чата", "Chat Background"), bgLabels[m], true);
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
                    org.pixelgram.ui.PixelGramI18n.tr("Форма аватаров", "Avatar Shape"), items, PixelGramConfig.avatarShape, idx -> {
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
                    org.pixelgram.ui.PixelGramI18n.tr("Сила вибрации", "Vibration Strength"), items, curIdx, idx -> {
                        int mapped = modeMap[idx];
                        PixelGramConfig.pixelHapticMode = mapped;
                        PixelGramConfig.save();
                        PixelHaptics.testStrength(mapped);
                        String[] shortNames = ru
                                ? new String[]{"Чёткая", "Мягкая", "Выкл", "Сильная"}
                                : new String[]{"Crisp", "Soft", "Off", "Strong"};
                        PixelGramUiHelper.updateSettingsValueAt(listView, pixelHapticRow,
                                org.pixelgram.ui.PixelGramI18n.tr("Сила вибрации", "Vibration Strength"),
                                shortNames[mapped], true);
                    });
        } else if (position == pixelHapticTestRow) {
            showHapticsTestDialog();
        } else if (position == pixelSoundsRow) {
            PixelGramConfig.pixelSoundsEnabled = !PixelGramConfig.pixelSoundsEnabled;
            PixelGramConfig.save();
            if (!PixelGramConfig.pixelSoundsEnabled) {
                PixelSoundEngine.releaseNow();
            }
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.pixelSoundsEnabled);
        } else if (position == pixelSoundVolRow) {
            String[] items = new String[]{"35%", "75%", "100%"};
            int[] vals = new int[]{35, 75, 100};
            int sel = 1;
            for (int i = 0; i < vals.length; i++) if (PixelGramConfig.pixelSoundVolume == vals[i]) { sel = i; break; }
            PixelGramUiHelper.showChoiceDialog(getParentActivity(),
                    org.pixelgram.ui.PixelGramI18n.tr("Громкость звуков", "Sound Volume"), items, sel, idx -> {
                        PixelGramConfig.pixelSoundVolume = vals[idx];
                        PixelGramConfig.pixelSoundsEnabled = true;
                        PixelGramConfig.save();
                        PixelSoundEngine.playSuccess();
                        PixelGramUiHelper.animateSwitchAt(listView, pixelSoundsRow, true);
                        PixelGramUiHelper.updateSettingsValueAt(listView, pixelSoundVolRow,
                                org.pixelgram.ui.PixelGramI18n.tr("Громкость звуков", "Sound Volume"), vals[idx] + "%", true);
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
                    org.pixelgram.ui.PixelGramI18n.tr("Скорость анимаций", "Animation Speed"), items, sel, idx -> {
                        PixelGramConfig.pixelMotionSpeed = vals[idx];
                        PixelGramConfig.save();
                        PixelGramUiHelper.updateSettingsValueAt(listView, pixelMotionSpeedRow,
                                org.pixelgram.ui.PixelGramI18n.tr("Скорость анимаций", "Animation Speed"), vals[idx] + "%", !isLastInCard(pixelMotionSpeedRow));
                        if (previewView != null) PixelMotion.popView(previewView);
                    });
        } else if (position == scrollMotionBlurRow) {
            PixelGramConfig.scrollMotionBlurEnabled = !PixelGramConfig.scrollMotionBlurEnabled;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.scrollMotionBlurEnabled);
            if (PixelGramConfig.scrollMotionBlurEnabled) {
                ScrollMotionBlurController.attach(listView);
            } else {
                ScrollMotionBlurController.clearAllAttached();
            }
            applyUiRefresh();
        } else if (position == animSlidingPillRow) {
            PixelGramConfig.animSlidingPill = !PixelGramConfig.animSlidingPill;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.animSlidingPill);
        } else if (position == animSpringMessagesRow) {
            PixelGramConfig.animSpringMessages = !PixelGramConfig.animSpringMessages;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.animSpringMessages);
        } else if (position == animReactionBounceRow) {
            PixelGramConfig.animReactionBounce = !PixelGramConfig.animReactionBounce;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.animReactionBounce);
        } else if (position == animSoftRevealRow) {
            PixelGramConfig.animSoftReveal = !PixelGramConfig.animSoftReveal;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.animSoftReveal);
        } else if (position == animSpringPageDownRow) {
            PixelGramConfig.animSpringPageDown = !PixelGramConfig.animSpringPageDown;
            PixelGramConfig.save();
            PixelGramUiHelper.animateSwitch(view, PixelGramConfig.animSpringPageDown);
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
        } else if (position == headerTitleRow) {
            showHeaderTitleDialog();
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
                    org.pixelgram.ui.PixelGramI18n.tr("Показывать на папках", "Folder tabs display"), opts, PixelGramConfig.folderViewMode, idx -> {
                        PixelGramConfig.folderViewMode = idx;
                        PixelGramConfig.save();
                        PixelGramUiHelper.updateSettingsValueAt(listView, folderViewModeRow,
                                org.pixelgram.ui.PixelGramI18n.tr("Показывать на папках", "Folder tabs display"),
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
                    org.pixelgram.ui.PixelGramI18n.tr("Вид вкладок", "Tab View Style"), opts, PixelGramConfig.tabViewMode, idx -> {
                        PixelGramConfig.tabViewMode = idx;
                        PixelGramConfig.save();
                        PixelGramUiHelper.updateSettingsValueAt(listView, tabViewModeRow,
                                org.pixelgram.ui.PixelGramI18n.tr("Вид вкладок", "Tab style"),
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
        } else if (position == chatThreeDotsMenuRow) {
            showChatThreeDotsMenuDialog();
        } else if (position == resetPresetRow) {
            if (getParentActivity() == null) return;
            String[] presetLabels = ru ? CUSTOM_PRESET_LABELS_RU : CUSTOM_PRESET_LABELS_EN;
            String activeName = presetLabels[Math.max(0, Math.min(presetLabels.length - 1, PixelGramConfig.customPresetIndex))];
            PixelHaptics.warning();
            new AlertDialog.Builder(getParentActivity())
                    .setTitle(ru ? ("Сбросить пресет «" + activeName + "»?") : ("Reset preset \"" + activeName + "\"?"))
                    .setMessage(org.pixelgram.ui.PixelGramI18n.tr("К исходным настройкам вернётся только выбранный пресет. Остальные пресеты сохранятся.", "Only the active preset will be restored to defaults. All other presets stay untouched."))
                    .setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Сбросить", "Reset"), (d, w) -> {
                        PixelGramConfig.resetCurrentCustomPreset();
                        ScrollMotionBlurController.clearAllAttached();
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
                    .setTitle(org.pixelgram.ui.PixelGramI18n.tr("Сбросить цвета темы?", "Reset theme colors?"))
                    .setMessage(org.pixelgram.ui.PixelGramI18n.tr("Будут восстановлены стандартные цвета Material You, контраст, акцент и все ручные цвета элементов.", "This will reset Material You seed, variant, contrast, and all custom element colors to defaults."))
                    .setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Сбросить", "Reset"), (d, w) -> {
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
        String[] labels = new String[]{
                PixelGramI18n.t("menu_list_items_0"),
                PixelGramI18n.t("menu_list_items_1"),
                PixelGramI18n.t("menu_list_items_2"),
                PixelGramI18n.t("menu_list_items_3"),
                PixelGramI18n.t("menu_list_items_4"),
                "PixelGram",
                PixelGramI18n.t("menu_list_items_6"),
                PixelGramI18n.t("pg_proxy")
        };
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
                .setTitle(PixelGramI18n.t("menu_list_title"))
                .setView(box)
                .setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Сохранить", "Save"), (d, w) -> {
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

    private void showChatThreeDotsMenuDialog() {
        android.app.Activity act = getParentActivity();
        if (act == null || act.isFinishing()) return;
        boolean ru = PixelGramUiHelper.isRu();
        String[] labels = new String[]{
                PixelGramI18n.t("menu_chat_items_0"),
                PixelGramI18n.t("menu_chat_items_1"),
                PixelGramI18n.t("menu_chat_items_2"),
                PixelGramI18n.t("menu_chat_items_3"),
                PixelGramI18n.t("menu_chat_items_4"),
                PixelGramI18n.t("lock_settings_action"),
                PixelGramI18n.t("menu_chat_items_6"),
                PixelGramI18n.t("menu_chat_items_7"),
                PixelGramI18n.t("menu_chat_items_8"),
                PixelGramI18n.t("menu_chat_items_9")
        };
        boolean[] checked = new boolean[]{
                PixelGramConfig.chatMenuShowMute,
                PixelGramConfig.chatMenuShowCall,
                PixelGramConfig.chatMenuShowSearch,
                PixelGramConfig.chatMenuShowDeleted,
                PixelGramConfig.chatMenuShowExport,
                PixelGramConfig.chatMenuShowLock,
                PixelGramConfig.chatMenuShowTranslate,
                PixelGramConfig.chatMenuShowColors,
                PixelGramConfig.chatMenuShowClearHistory,
                PixelGramConfig.chatMenuShowDelete
        };
        android.widget.ScrollView scroll = new android.widget.ScrollView(act);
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
        scroll.addView(box);
        new AlertDialog.Builder(act)
                .setTitle(PixelGramI18n.t("menu_chat_title"))
                .setView(scroll)
                .setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Сохранить", "Save"), (d, w) -> {
                    PixelGramConfig.chatMenuShowMute = checked[0];
                    PixelGramConfig.chatMenuShowCall = checked[1];
                    PixelGramConfig.chatMenuShowSearch = checked[2];
                    PixelGramConfig.chatMenuShowDeleted = checked[3];
                    PixelGramConfig.chatMenuShowExport = checked[4];
                    PixelGramConfig.chatMenuShowLock = checked[5];
                    PixelGramConfig.chatMenuShowTranslate = checked[6];
                    PixelGramConfig.chatMenuShowColors = checked[7];
                    PixelGramConfig.chatMenuShowClearHistory = checked[8];
                    PixelGramConfig.chatMenuShowDelete = checked[9];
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
                .setTitle(org.pixelgram.ui.PixelGramI18n.tr("Нижняя панель", "Bottom Navigation Bar"))
                .setView(box)
                .setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Сохранить", "Save"), (d, w) -> {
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
        if (requestCode == org.pixelgram.PixelGramProfileManager.REQUEST_PICK_BANNER
                && resultCode == android.app.Activity.RESULT_OK
                && data != null && data.getData() != null && getParentActivity() != null) {
            org.pixelgram.PixelGramProfileManager.handlePickedBannerUri(getParentActivity(), data.getData());
            return;
        }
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

        final int obsidianSeed = 0xFF3E4552;
        final int[] presetColors = new int[]{
                0xFF917BBD, // Lavender (PixelGram default — kept)
                0xFFE06C75, // Coral (PixelGram / Pixel 4 — kept)
                0xFF4F93F2, // Pixel 8 Pro — Bay (Sky Blue)
                0xFF7B8E47, // Pixel 7 Pro — Hazel (Rich Olive)
                0xFFD6C09D, // Pixel 6 Pro — Sorta Sunny (Warm Champagne Beige)
                0xFFEC5E96, // Pixel 11 — Hibiscus (Pink)
                obsidianSeed, // Pixel 9 Pro — Obsidian (Smoked Graphite, Neutral)
                0xFFD86642, // Pixel 11 Pro — Canyon (Terracotta)
                0xFF4E62E0, // Pixel 10 — Indigo
                0xFF2CA8C9, // Pixel 10 — Aqua (Frost)
                0xFF2EB688, // Pixel 8 — Mint
                0xFFB068D6  // Pixel 9a — Iris (Orchid)
        };
        final String[] presetNames = ru ? new String[]{
                "Лаванда", "Коралл", "Небесный\n8 Pro", "Оливковый\n7 Pro",
                "Бежевый\n6 Pro", "Розовый\n11", "Обсидиан\n9 Pro", "Каньон\n11 Pro",
                "Индиго\n10", "Аква\n10", "Мята\n8", "Ирис\n9a"
        } : new String[]{
                "Lavender", "Coral", "Bay\n8 Pro", "Hazel\n7 Pro",
                "Sunny\n6 Pro", "Hibiscus\n11", "Obsidian\n9 Pro", "Canyon\n11 Pro",
                "Indigo\n10", "Aqua\n10", "Mint\n8", "Iris\n9a"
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
        final int[] chosenVariant = new int[]{PixelGramConfig.m3Variant};
        final boolean[] variantChanged = new boolean[]{false};
        final boolean wasObsidianPreset = currentSeed == obsidianSeed && PixelGramConfig.m3Variant == M3SchemeGenerator.VARIANT_NEUTRAL;
        refreshPreviewRef[0] = () -> {
            M3SchemeGenerator.Roles tr = M3SchemeGenerator.resolveRoles(
                    chosen[0], Theme.isCurrentThemeDark(), chosenVariant[0], PixelGramConfig.m3ContrastLevel, 0);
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
                label.setSingleLine(false);
                label.setMaxLines(2);
                label.setEllipsize(android.text.TextUtils.TruncateAt.END);
                cell.addView(label, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 0));

                cell.setBackground(Theme.createRadSelectorDrawable(Theme.getColor(Theme.key_listSelector), 12, 12));
                cell.setOnClickListener(v -> {
                    chosen[0] = color;
                    if (color == obsidianSeed) {
                        chosenVariant[0] = M3SchemeGenerator.VARIANT_NEUTRAL;
                        variantChanged[0] = true;
                    } else if (wasObsidianPreset || (variantChanged[0] && chosenVariant[0] == M3SchemeGenerator.VARIANT_NEUTRAL)) {
                        chosenVariant[0] = M3SchemeGenerator.VARIANT_TONAL_SPOT;
                        variantChanged[0] = true;
                    } else {
                        chosenVariant[0] = PixelGramConfig.m3Variant;
                        variantChanged[0] = false;
                    }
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
        paletteBtn.setText(org.pixelgram.ui.PixelGramI18n.tr("🎨  Своя палитра (HEX / HSV)", "🎨  Custom palette (HEX / HSV)"));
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
                .setTitle(org.pixelgram.ui.PixelGramI18n.tr("Цветовая палитра", "Color Palette"))
                .setView(root)
                .setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Применить", "Apply"), (d, w) -> {
                    PixelGramConfig.customColorPrimary = 0;
                    PixelGramConfig.m3UseSystemAccent = false;
                    PixelGramConfig.m3Enabled = true;
                    PixelGramConfig.m3SeedColor = chosen[0] | 0xFF000000;
                    if (variantChanged[0]) {
                        PixelGramConfig.m3Variant = chosenVariant[0];
                    }
                    PixelGramConfig.save();
                    PixelHaptics.success();
                    PixelSoundEngine.playSuccess();
                    refreshColorsAndPreview();
                })
                .setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Отмена", "Cancel"), null)
                .show();
    }

    private void showHeaderTitleDialog() {
        if (getParentActivity() == null) return;
        boolean ru = PixelGramUiHelper.isRu();
        String[] opts = new String[]{
                "Telegram",
                "PixelGram",
                PixelGramI18n.t("header_title_mode_2"),
                "@username",
                PixelGramI18n.t("header_title_mode_4")
        };
        PixelGramUiHelper.showChoiceDialog(getParentActivity(),
                PixelGramI18n.t("header_title_row"), opts, PixelGramConfig.dialogsHeaderTitleMode, idx -> {
                    if (idx == 4) {
                        android.app.Activity act = getParentActivity();
                        android.widget.EditText et = new android.widget.EditText(act);
                        et.setSingleLine(true);
                        et.setText(PixelGramConfig.dialogsHeaderCustomTitle != null ? PixelGramConfig.dialogsHeaderCustomTitle : "");
                        et.setHint(org.pixelgram.ui.PixelGramI18n.tr("Например: Мой Telegram", "e.g. My Telegram"));
                        et.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
                        et.setHintTextColor(Theme.getColor(Theme.key_dialogTextGray3));
                        android.widget.LinearLayout wrap = new android.widget.LinearLayout(act);
                        wrap.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(8), AndroidUtilities.dp(20), 0);
                        wrap.addView(et, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
                        new AlertDialog.Builder(act)
                                .setTitle(org.pixelgram.ui.PixelGramI18n.tr("Свой заголовок", "Custom title"))
                                .setView(wrap)
                                .setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Сохранить", "Save"), (d, w) -> {
                                    PixelGramConfig.dialogsHeaderTitleMode = 4;
                                    PixelGramConfig.dialogsHeaderCustomTitle = et.getText().toString().trim();
                                    PixelGramConfig.save();
                                    if (listAdapter != null) listAdapter.notifyItemChanged(headerTitleRow);
                                    applyUiRefresh();
                                })
                                .setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Отмена", "Cancel"), null)
                                .show();
                    } else {
                        PixelGramConfig.dialogsHeaderTitleMode = idx;
                        PixelGramConfig.save();
                        if (listAdapter != null) listAdapter.notifyItemChanged(headerTitleRow);
                        applyUiRefresh();
                    }
                });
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
                .setTitle(org.pixelgram.ui.PixelGramI18n.tr("Палитра цвета акцента", "Accent Color Palette"))
                .setView(root)
                .setPositiveButton(org.pixelgram.ui.PixelGramI18n.tr("Применить", "Apply"), (d, w) -> {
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
                .setNegativeButton(org.pixelgram.ui.PixelGramI18n.tr("Отмена", "Cancel"), null)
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
                hexEdit.setError(valid ? null : (org.pixelgram.ui.PixelGramI18n.tr("Нужно 6 символов HEX", "Enter six hex digits")));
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
        modeHdr.setText(org.pixelgram.ui.PixelGramI18n.tr("Выберите режим вибрации:", "Select vibration mode:"));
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
        warnHint.setText(org.pixelgram.ui.PixelGramI18n.tr("Сначала выберите режим вибрации выше", "Select a vibration mode above first"));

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
            holdBtn.setText(org.pixelgram.ui.PixelGramI18n.tr("Нажмите и удерживайте для теста", "Press and hold to test vibration"));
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
                        org.pixelgram.ui.PixelGramI18n.tr("Сила вибрации", "Vibration Strength"),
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
                .setTitle(org.pixelgram.ui.PixelGramI18n.tr("Тест вибрации", "Vibration Test"))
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
            canvas.drawText((org.pixelgram.ui.PixelGramI18n.tr("в сети · ", "online · ")) + tag,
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
            canvas.drawText(org.pixelgram.ui.PixelGramI18n.tr("Предпросмотр темы", "Theme preview"),
                    avLeft + AndroidUtilities.dp(14), inTop + AndroidUtilities.dp(22.5f), textPaint);

            float outTop = AndroidUtilities.dp(108);
            float outH = AndroidUtilities.dp(36);
            float outRight = w - margin - AndroidUtilities.dp(14);
            float outLeft = Math.max(margin + AndroidUtilities.dp(56), outRight - AndroidUtilities.dp(205));
            rect.set(outLeft, outTop, outRight, outTop + outH);
            paint.setColor(roles.outBubble);
            canvas.drawRoundRect(rect, bubbleR, bubbleR, paint);

            textPaint.setColor(roles.onOutBubble);
            canvas.drawText(org.pixelgram.ui.PixelGramI18n.tr("Плавно, ярко, по-твоему ✓✓", "Smooth, clean & yours ✓✓"),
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
            titleView.setText(org.pixelgram.ui.PixelGramI18n.tr("Прозрачность стекла", "Glass Transparency"));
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
                valueView.setText(org.pixelgram.ui.PixelGramI18n.tr("Непрозрачно (0%)", "Opaque (0%)"));
            } else if (val >= 70) {
                valueView.setText((org.pixelgram.ui.PixelGramI18n.tr("Жидкое стекло (", "Liquid Glass (")) + val + "%)");
            } else {
                valueView.setText((org.pixelgram.ui.PixelGramI18n.tr("Стекло (", "Frosted (")) + val + "%)");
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
            } else if (boundPosition == scrollMotionBlurStrengthRow) {
                int px = 2 + Math.max(0, Math.min(14, progress));
                PixelGramConfig.scrollMotionBlurRadiusPx = px;
                valueView.setText(px + " px");
                if (commit) {
                    PixelGramConfig.save();
                }
            }
        }

        private void updateShapeLabel() {
            boolean ru = PixelGramUiHelper.isRu();
            String customName = org.pixelgram.ui.PixelGramI18n.tr("Свой радиус", "Custom Radius");
            PixelGramUiHelper.updateSettingsValueAt(listView, avatarShapeRow,
                    org.pixelgram.ui.PixelGramI18n.tr("Форма аватаров", "Avatar Shape"), customName, true);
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
                titleView.setText(org.pixelgram.ui.PixelGramI18n.tr("Радиус аватара", "Avatar Radius"));
                seekBar.setMax(50);
                int v = Math.max(0, Math.min(50, PixelGramConfig.avatarCornerRadius));
                seekBar.setProgress(v);
                valueView.setText(v + "%");
            } else if (position == bubbleRadiusRow) {
                titleView.setText(org.pixelgram.ui.PixelGramI18n.tr("Скругление пузырей", "Bubble Radius"));
                seekBar.setMax(18);
                int r = Math.max(6, Math.min(24, SharedConfig.bubbleRadius));
                seekBar.setProgress(r - 6);
                valueView.setText(r + " dp");
            } else if (position == cardRadiusRow) {
                titleView.setText(org.pixelgram.ui.PixelGramI18n.tr("Скругление карточек", "Card Radius"));
                seekBar.setMax(28);
                int cr = Math.max(4, Math.min(32, PixelGramConfig.uiCardRadiusDp));
                seekBar.setProgress(cr - 4);
                valueView.setText(cr + " dp");
            } else if (position == cardMarginRow) {
                titleView.setText(org.pixelgram.ui.PixelGramI18n.tr("Отступы карточек", "Card Margins"));
                seekBar.setMax(20);
                int cm = Math.max(0, Math.min(20, PixelGramConfig.uiCardMarginDp));
                seekBar.setProgress(cm);
                valueView.setText(cm + " dp");
            } else if (position == scrollMotionBlurStrengthRow) {
                titleView.setText(org.pixelgram.ui.PixelGramI18n.tr("Сила моушен-блюра", "Motion blur intensity"));
                seekBar.setMax(14);
                int px = Math.max(2, Math.min(16, PixelGramConfig.scrollMotionBlurRadiusPx));
                seekBar.setProgress(px - 2);
                valueView.setText(px + " px");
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
                    || position == cardRadiusRow || position == cardMarginRow
                    || position == scrollMotionBlurStrengthRow) {
                return TYPE_SLIDER;
            }
            if (position == darkModeRow || position == systemColorRow || position == m3EnableRow
                    || position == matSettingsRow || position == matChatListRow
                    || position == matChatsRow || position == matProfileRow
                    || position == matFoldersRow || position == matControlsRow || position == matMediaRow
                    || position == profileBadgeRow || position == monochromeIconsRow || position == themedIconRow
                    || position == yougramSnowRow || position == snowEverywhereRow
                    || position == pixelSoundsRow || position == pixelMotionRow || position == scrollMotionBlurRow
                    || position == animSlidingPillRow || position == animSpringMessagesRow
                    || position == animReactionBounceRow || position == animSoftRevealRow
                    || position == animSpringPageDownRow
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
                if (position == m3HeaderRow) cell.setText(org.pixelgram.ui.PixelGramI18n.tr("Темы и внешний вид", "Themes & Appearance"));
                else if (position == shapeHeaderRow) cell.setText(org.pixelgram.ui.PixelGramI18n.tr("Интерфейс и формы", "Interface & Shapes"));
                else if (position == pixelHeaderRow) cell.setText(org.pixelgram.ui.PixelGramI18n.tr("Вибрация, звуки и анимации", "Vibration, Sounds & Motion"));
                else if (position == foldersHeaderRow) cell.setText(org.pixelgram.ui.PixelGramI18n.tr("Папки", "Folders"));
                else if (position == chatsHeaderRow) cell.setText(org.pixelgram.ui.PixelGramI18n.tr("Чаты и сообщения", "Chats & Messages"));
                else if (position == uiTweaksHeaderRow) cell.setText(org.pixelgram.ui.PixelGramI18n.tr("Нижняя панель и остальное", "Bottom Bar & Other"));
            } else if (type == TYPE_TRANSPARENCY) {
                ((TransparencySliderCell) holder.itemView).bind();
            } else if (type == TYPE_SLIDER) {
                ((MetricSliderCell) holder.itemView).bind(position);
            } else if (type == TYPE_CHECK) {
                TextCheckCell cell = (TextCheckCell) holder.itemView;
                if (position == darkModeRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Тёмный режим", "Dark Mode"), Theme.isCurrentThemeDark(), div);
                } else if (position == systemColorRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Системный цвет", "System color"), PixelGramConfig.useSystemColor(), div);
                } else if (position == m3EnableRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Палитра Material You", "Material You Palette"),
                            PixelGramConfig.m3Enabled, div);
                } else if (position == matSettingsRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Настройки (карточки Material)", "Settings (Material cards)"),
                            PixelGramConfig.materialSettings, div);
                } else if (position == matChatListRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Список чатов (карточки Material)", "Chat list (Material cards)"),
                            PixelGramConfig.materialChatList, div);
                } else if (position == matChatsRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Чаты и поле ввода (Material)", "Chats & input bar (Material)"),
                            PixelGramConfig.materialChats, div);
                } else if (position == matProfileRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Профиль и диалоги (Material)", "Profile & dialogs (Material)"),
                            PixelGramConfig.materialProfile, div);
                } else if (position == matFoldersRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Папки и нижняя панель (Material)", "Folders & bottom bar (Material)"),
                            PixelGramConfig.materialFolders, div);
                } else if (position == matControlsRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Переключатели и элементы (Material)", "Switches & controls (Material)"),
                            PixelGramConfig.materialControls, div);
                } else if (position == matMediaRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Медиаплеер и просмотр (Material)", "Media viewer & player (Material)"),
                            PixelGramConfig.materialMedia, div);
                } else if (position == monochromeIconsRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Однотон интерфейса", "Monochrome UI icons"),
                            PixelGramConfig.monochromeUiIcons, div);
                } else if (position == themedIconRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Иконка под тему", "Themed app icon"),
                            PixelGramConfig.uiThemedIcon, div);
                } else if (position == yougramSnowRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Снежинки в шапке и историях", "Snowfall in headers & stories"),
                            PixelGramConfig.yougramSnowfall, div);
                } else if (position == profileBadgeRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Значок PixelGram у ника", "PixelGram badge next to name"),
                            PixelGramConfig.pixelgramBadgeEnabled, div);
                } else if (position == snowEverywhereRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Снежинки везде", "Snowfall everywhere"),
                            PixelGramConfig.snowEverywhere, div);
                } else if (position == pixelSoundsRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Звуки интерфейса", "UI Sounds"),
                            PixelGramConfig.pixelSoundsEnabled, div);
                } else if (position == pixelMotionRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Пружинные анимации", "Spring Motion"),
                            PixelGramConfig.pixelMotionEnabled, div);
                } else if (position == scrollMotionBlurRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Моушен-блюр при скролле", "Scroll motion blur"),
                            PixelGramConfig.scrollMotionBlurEnabled, div);
                } else if (position == animSlidingPillRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Плавный переезд вкладок и папок", "Sliding M3 tab & folder pill"),
                            PixelGramConfig.animSlidingPill, div);
                } else if (position == animSpringMessagesRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Пружинное появление сообщений", "Spring message pop-in"),
                            PixelGramConfig.animSpringMessages, div);
                } else if (position == animReactionBounceRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Живые реакции (micro-bounce)", "Bouncy reaction micro-motion"),
                            PixelGramConfig.animReactionBounce, div);
                } else if (position == animSoftRevealRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Плавное проявление медиа", "Soft media reveal"),
                            PixelGramConfig.animSoftReveal, div);
                } else if (position == animSpringPageDownRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Пружинная кнопка «Вниз»", "Spring scroll-down button"),
                            PixelGramConfig.animSpringPageDown, div);
                } else if (position == folderStrokeRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Обводка индикатора папок", "Folder indicator outline"),
                            PixelGramConfig.folderIndicatorStroke, div);
                } else if (position == folderHideUnreadRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Скрыть непрочитанные в папках", "Hide unread count on folders"),
                            PixelGramConfig.folderHideUnread, div);
                } else if (position == hideAllChatsRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Скрыть вкладку «Все чаты»", "Hide \"All Chats\" tab"),
                            PixelGramConfig.hideAllChatsTab, div);
                } else if (position == hideBubbleTailRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Убрать хвостик пузырей", "Hide bubble tail"),
                            PixelGramConfig.hideBubbleTail, div);
                } else if (position == timeWithSecondsRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Время с секундами", "Show time with seconds"),
                            PixelGramConfig.timeWithSeconds, div);
                } else if (position == centerTitleRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Заголовок по центру", "Center header title"),
                            PixelGramConfig.centerActionBarTitle, div);
                } else if (position == hideFabRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Скрыть плавающую кнопку", "Hide floating button"),
                            PixelGramConfig.hideFloatingButton, div);
                } else if (position == hideSearchRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Скрыть панель поиска", "Hide search bar"),
                            PixelGramConfig.hideSearchBar, div);
                } else if (position == downloadBadgeRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Показывать значок загрузки", "Show download badge"),
                            PixelGramConfig.showDownloadBadge, div);
                } else if (position == tabStrokeRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Обводка активной вкладки", "Bottom bar indicator outline"),
                            PixelGramConfig.tabIndicatorStroke, div);
                } else if (position == hideUnreadRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Скрыть число непрочитанных", "Hide unread count"),
                            PixelGramConfig.hideUnreadCount, div);
                } else if (position == foldersBottomRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Переместить папки вниз", "Move folders to bottom"),
                            PixelGramConfig.foldersAtBottom, div);
                } else if (position == onlineStatusRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Онлайн-статус в чатах", "Show online dot in chat list"),
                            PixelGramConfig.showOnlineStatusInDialogs, div);
                } else if (position == dontRoundNumbersRow) {
                    cell.setTextAndCheck(org.pixelgram.ui.PixelGramI18n.tr("Не округлять числа", "Do not round numbers"),
                            PixelGramConfig.dontRoundNumbers, div);
                }
            } else if (type == TYPE_SETTINGS) {
                TextSettingsCell cell = (TextSettingsCell) holder.itemView;
                cell.setTextColor(Theme.getColor((position == resetThemeColorsRow || position == resetPresetRow) ? Theme.key_text_RedBold : Theme.key_windowBackgroundWhiteBlackText));
                if (position == customPresetRow) {
                    String[] presetLabels = ru ? CUSTOM_PRESET_LABELS_RU : CUSTOM_PRESET_LABELS_EN;
                    String activeName = presetLabels[Math.max(0, Math.min(presetLabels.length - 1, PixelGramConfig.customPresetIndex))];
                    cell.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Пресет кастома", "Custom preset"), activeName, div);
                } else if (position == m3VariantRow) {
                    String v = VARIANT_NAMES[Math.max(0, Math.min(VARIANT_NAMES.length - 1, PixelGramConfig.m3Variant))];
                    cell.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Темы", "Themes"), v, div);
                } else if (position == m3ContrastRow) {
                    String c = String.format(Locale.US, "%.1f", PixelGramConfig.m3ContrastLevel);
                    cell.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Контрастность M3", "M3 Contrast"), c, div);
                } else if (position == settingsLayoutRow) {
                    cell.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Вид настроек", "Settings layout"),
                            PixelGramConfig.classicTelegramSettings ? "Telegram" : "PixelGram", div);
                } else if (position == designRow) {
                    String designVal;
                    if (PixelGramConfig.hasAllMaterialComponents()) {
                        designVal = org.pixelgram.ui.PixelGramI18n.tr("Полный Material Design", "Full Material Design");
                    } else if (PixelGramConfig.hasAnyMaterialComponent()) {
                        designVal = org.pixelgram.ui.PixelGramI18n.tr("Свой (Material)", "Custom (Material)");
                    } else {
                        designVal = org.pixelgram.ui.PixelGramI18n.tr("Обычный дизайн", "Regular design");
                    }
                    cell.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Дизайн", "Design"), designVal, div);
                } else if (position == materialComponentsToggleRow) {
                    cell.setTextAndValue(
                            org.pixelgram.ui.PixelGramI18n.tr("Настроить компоненты отдельно", "Customize components separately"),
                            materialComponentsExpanded
                                    ? (org.pixelgram.ui.PixelGramI18n.tr("Свернуть ▲", "Collapse ▲"))
                                    : (org.pixelgram.ui.PixelGramI18n.tr("Развернуть ▼", "Expand ▼")),
                            div);
                } else if (position == m3SeedRow) {
                    String hex = String.format("#%06X", M3SchemeGenerator.resolveEffectiveSeed() & 0xFFFFFF);
                    cell.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Цветовая палитра", "Color Palette"), hex, div);
                } else if (position == elementColorsRow) {
                    cell.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Цвета кнопок и элементов", "Button & Element Colors"),
                            org.pixelgram.ui.PixelGramI18n.tr("Настроить", "Edit"), div);
                } else if (position == profileBannerRow) {
                    cell.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Баннер профиля", "Profile Banner"),
                            org.pixelgram.PixelGramProfileManager.bannerTypeLabel(PixelGramConfig.profileBannerType, ru), div);
                } else if (position == avatarShapeRow) {
                    String[] shapes = ru
                            ? new String[]{"Свой радиус", "Круг", "Квадрат", "Печенье", "Подсолнух", "Клевер", "Шестиугольник"}
                            : new String[]{"Custom Radius", "Circle", "Square", "Cookie", "Sunflower", "Clover", "Hexagon"};
                    String v = shapes[Math.max(0, Math.min(shapes.length - 1, PixelGramConfig.avatarShape))];
                    cell.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Форма аватаров", "Avatar Shape"), v, div);
                } else if (position == pixelHapticRow) {
                    String[] haptics = ru
                            ? new String[]{"Чёткая", "Мягкая", "Выкл", "Сильная"}
                            : new String[]{"Crisp", "Soft", "Off", "Strong"};
                    int hi = Math.max(0, Math.min(3, PixelGramConfig.pixelHapticMode));
                    cell.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Сила вибрации", "Vibration Strength"), haptics[hi], div);
                } else if (position == pixelHapticTestRow) {
                    cell.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Тест вибрации", "Vibration Test"),
                            org.pixelgram.ui.PixelGramI18n.tr("Открыть", "Open"), div);
                } else if (position == pixelSoundVolRow) {
                    cell.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Громкость звуков", "Sound Volume"), PixelGramConfig.pixelSoundVolume + "%", div);
                } else if (position == pixelMotionSpeedRow) {
                    cell.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Скорость анимаций", "Animation Speed"), PixelGramConfig.pixelMotionSpeed + "%", div);
                } else if (position == folderViewModeRow) {
                    String[] opts = ru ? new String[]{"Значки и названия", "Только значки", "Только названия"}
                            : new String[]{"Icons & Labels", "Icons only", "Labels only"};
                    cell.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Показывать на папках", "Folder tabs display"),
                            opts[Math.max(0, Math.min(opts.length - 1, PixelGramConfig.folderViewMode))], div);
                } else if (position == yougramGridRow) {
                    String[] bgNames = ru
                            ? new String[]{"Стандарт", "Сетка", "Градиент", "Однотон", "Точки", "Диагональ", "Волны", "Картинка", "Узор круги"}
                            : new String[]{"Default", "Grid", "Gradient", "Solid", "Dots", "Diagonal", "Waves", "Image", "Circles"};
                    int m = Math.max(0, Math.min(bgNames.length - 1, PixelGramConfig.chatBgMode));
                    cell.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Фон чата", "Chat Background"), bgNames[m] + (PixelGramConfig.chatSnowfall ? "  ❄" : ""), div);
                } else if (position == headerTitleRow) {
                    String[] titleOpts = ru
                            ? new String[]{"Telegram", "PixelGram", "Имя", "@username", "Свой текст"}
                            : new String[]{"Telegram", "PixelGram", "Name", "@username", "Custom text"};
                    int tm = Math.max(0, Math.min(titleOpts.length - 1, PixelGramConfig.dialogsHeaderTitleMode));
                    String val = tm == 4 && PixelGramConfig.dialogsHeaderCustomTitle != null && !PixelGramConfig.dialogsHeaderCustomTitle.trim().isEmpty()
                            ? PixelGramConfig.dialogsHeaderCustomTitle.trim()
                            : titleOpts[tm];
                    cell.setTextAndValue(PixelGramI18n.t("header_title_row"), val, div);
                } else if (position == tabViewModeRow) {
                    String[] opts = ru ? new String[]{"Названия и значки", "Только значки", "Только названия"}
                            : new String[]{"Labels & Icons", "Icons only", "Labels only"};
                    cell.setTextAndValue(org.pixelgram.ui.PixelGramI18n.tr("Вид вкладок", "Bottom bar style"),
                            opts[Math.max(0, Math.min(opts.length - 1, PixelGramConfig.tabViewMode))], div);
                } else if (position == bottomBarRow) {
                    cell.setText(org.pixelgram.ui.PixelGramI18n.tr("Настройки нижней панели", "Bottom bar settings"), div);
                } else if (position == threeDotsMenuRow) {
                    cell.setText(PixelGramI18n.t("menu_list_title"), div);
                } else if (position == chatThreeDotsMenuRow) {
                    cell.setText(PixelGramI18n.t("menu_chat_title"), div);
                } else if (position == resetPresetRow) {
                    cell.setTextColor(Theme.getColor(Theme.key_text_RedBold));
                    cell.setText(org.pixelgram.ui.PixelGramI18n.tr("Сбросить текущий пресет", "Reset current preset"), div);
                } else if (position == resetThemeColorsRow) {
                    cell.setTextColor(Theme.getColor(Theme.key_text_RedBold));
                    cell.setText(org.pixelgram.ui.PixelGramI18n.tr("Сбросить цвета темы", "Reset theme colors"), div);
                }
            }
        }
    }
}
