package org.pixelgram;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.ApplicationLoader;

import java.security.SecureRandom;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

public final class PixelGramConfig {

    private static final String PREFS_NAME = "pixelgram_prefs";
    private static final SecureRandom RANDOM = new SecureRandom();

    // WS-Proxy & VPN auto-pause
    public static boolean wsProxyEnabled = true;
    public static int wsProxyPort = 10808;
    public static String wsProxySecret = "";
    public static boolean wsProxyDisableTls = true;
    public static boolean wsProxyAutoDisableOnVpn = true;
    public static boolean proxyPausedByVpn = false;
    public static boolean wsProxyPreferKws = false;
    public static String wsProxyCustomDomain = "";
    public static int wsProxyConnectTimeoutMs = 6000;

    // LinkGuard & In-App Browser Safety
    public static boolean linkGuardEnabled = true;
    public static boolean linkGuardCleanOnOpen = true;
    public static boolean linkGuardCleanOutgoing = false;
    public static boolean linkGuardAggressive = false;
    public static boolean linkGuardExpandShort = true;
    public static boolean linkGuardCheckAge = false;
    public static int linkGuardShowMode = 0; // 0 = Suspicious, 1 = Always
    public static boolean linkGuardUseDatabase = true;
    public static boolean forceInAppBrowser = true;
    public static boolean browserBlockDangerousRedirects = true;
    public static boolean fileShieldEnabled = true;
    public static boolean antiScamBannerEnabled = true;
    public static boolean gidScamBaseEnabled = true;
    public static boolean extraScamBasesEnabled = true;
    public static final Set<String> linkGuardWhitelist = java.util.concurrent.ConcurrentHashMap.newKeySet();
    public static volatile long linkGuardStatsCleaned = 0L;
    public static volatile long linkGuardStatsWarned = 0L;
    public static String linkGuardDbBuilt = "";
    public static int linkGuardDbEntries = 0;

    public static synchronized void addLinkGuardCleaned(long delta) {
        if (delta > 0) linkGuardStatsCleaned += delta;
    }

    public static synchronized void incrementLinkGuardWarned() {
        linkGuardStatsWarned++;
    }

    // Ghost Mode
    public static boolean ghostMode = false;
    public static boolean dontReadMessages = false;
    public static boolean dontReadStories = false;
    public static boolean askGhostOnStoryView = true;
    public static boolean dontSendOnline = false;
    public static boolean dontSendTyping = false;
    public static boolean markReadAfterAction = false;

    // Spy Mode (Anti-Delete, Revisions, Secret TTL Media, Activity Logs & Privacy)
    public static boolean antiDelete = true;
    public static int antiDeleteMark = 0; // 0 = Text, 1 = Emoji, 2 = Hidden, 3 = Custom
    public static String antiDeleteCustomMark = "удалено";
    public static int antiDeleteMarkColor = 0; // 0 = Default time color
    public static boolean bypassForwardProtection = true;
    public static boolean saveMessageRevisions = true;
    public static boolean saveSecretMedia = true;
    public static boolean saveSecretChats = true;
    public static boolean keepSecretMediaOnExpire = true;
    public static boolean allowSecretScreenshots = false;
    public static boolean saveReadHistoryTime = true;
    public static boolean saveLastSeenHistory = true;
    public static boolean showPeerId = true;
    public static boolean disableAds = true;
    public static boolean freeLocalTranscription = true;
    public static boolean confirmStickers = false;
    public static boolean confirmVoice = false;
    public static boolean confirmRound = false;

    // Material You, Shapes, Transparency & Custom UI
    public static int uiInterfaceStyle = 0; // 0=Pixel, 1=Yougram
    public static boolean classicTelegramSettings = true;
    // Layout is global. Pixel and Yougram keep their own saved palette and background.
    public static volatile boolean fullMaterialDesign;
    public static volatile boolean materialSettings = false;
    public static volatile boolean materialChatList = false;
    public static volatile boolean materialChats = false;
    public static volatile boolean materialProfile = false;
    public static volatile boolean materialFolders = false;
    public static volatile boolean materialControls = false;
    public static volatile boolean materialMedia = false;
    public static boolean useMaterialSettings() { return materialSettings; }
    public static boolean useMaterialChatList() { return materialChatList; }
    public static boolean useMaterialChats() { return materialChats; }
    public static boolean useMaterialProfile() { return materialProfile; }
    public static boolean useMaterialFolders() { return materialFolders; }
    public static boolean useMaterialControls() { return materialControls; }
    public static boolean useMaterialMedia() { return materialMedia; }
    public static boolean hasAnyMaterialComponent() {
        return materialSettings || materialChatList || materialChats || materialProfile || materialFolders || materialControls || materialMedia;
    }
    public static boolean hasAllMaterialComponents() {
        return materialSettings && materialChatList && materialChats && materialProfile && materialFolders && materialControls && materialMedia;
    }
    public static void applyFullMaterialPreset(boolean enabled) {
        fullMaterialDesign = enabled;
        materialSettings = enabled;
        materialChatList = enabled;
        materialChats = enabled;
        materialProfile = enabled;
        materialFolders = enabled;
        materialControls = enabled;
        materialMedia = enabled;
        if (enabled) m3Enabled = true;
    }
    public static void syncFullMaterialFlag() {
        fullMaterialDesign = hasAllMaterialComponents();
    }
    public static boolean usesMaterialColors() { return fullMaterialDesign || m3Enabled; }
    public static boolean useSystemColor() {
        return usesMaterialColors() && m3UseSystemAccent && android.os.Build.VERSION.SDK_INT >= 31;
    }
    public static boolean liquidGlassEnabled = false;
    public static boolean m3Enabled = true;
    public static boolean m3UseSystemAccent = false;
    public static int m3SeedColor = 0xFF917BBD;
    public static int m3Variant = 0; // 0..9
    public static float m3ContrastLevel = 0.0f;
    public static int uiTransparency = 28; // 0 (opaque) .. 100 (liquid glass)
    public static int avatarShape = 1; // 0=Custom,1=Circle,2=Squircle,3=Cookie,4=Sunflower,5=Clover,6=Hexagon
    public static int avatarCornerRadius = 50;

    // Pixel Aesthetics, Haptics, Sounds & Motion
    public static int uiCardRadiusDp = org.pixelgram.ui.M3Tokens.CORNER_MEDIUM;
    public static int uiCardMarginDp = 12;
    public static int uiCardGapDp = 2;
    public static boolean uiCompactRows = false;
    public static boolean uiLargePixelHeader = true;
    public static boolean yougramChatGrid = false;
    public static boolean yougramSnowfall = false;
    public static boolean snowEverywhere = false;
    public static boolean chatSnowfall;
    public static int pixelHapticMode = 0; // 0=Crisp, 1=Soft, 2=Off
    public static boolean pixelRecordHaptics = true;
    public static boolean pixelSoundsEnabled = true;
    public static boolean pixelSwipeCancelSound = false;
    public static int pixelSoundVolume = 75; // 10..100
    public static boolean pixelMotionEnabled = true;
    public static int pixelMotionSpeed = 100; // 70, 100, 135
    public static volatile boolean scrollMotionBlurEnabled = false;
    public static volatile int scrollMotionBlurRadiusPx = 8; // 2..16 px
    public static volatile boolean animSlidingPill = true;
    public static volatile boolean animSpringMessages = true;
    public static volatile boolean animReactionBounce = true;
    public static volatile boolean animSoftReveal = true;
    public static volatile boolean animSpringPageDown = true;
    public static boolean customCameraEnabled = true;
    public static boolean roundKeepZoom = true;
    public static boolean uiThemedIcon = false;

    // Chat Background & Other Tweaks (21+ options & Camera)
    public static int chatBgMode = 0; // 0=Default, 1=Grid, 2=Gradient, 3=Solid, 4=Dots, 5=Diagonal, 6=Waves, 7=Image
    public static String chatBgImagePath = "";
    public static boolean dontRoundNumbers = false;
    public static int downloadPathMode = 0; // 0=Default, 1=Downloads/PixelGram, 2=AppFiles
    public static int mapProvider = 0; // 0=Ask/System, 1=Google, 2=Yandex, 3=2GIS
    public static boolean centerActionBarTitle = false;
    public static int dialogsHeaderTitleMode = 0; // 0=Telegram, 1=PixelGram, 2=First/Full Name, 3=@username, 4=Custom
    public static String dialogsHeaderCustomTitle = "";
    // Per-chat passcode lock (kept strictly local, never exported to JSON configs)
    public static String chatLockPinHash = "";
    public static String chatLockPinSalt = "";
    public static int chatLockPinLength = 0;
    public static int chatLockType = 0; // 0 = PIN 4, 1 = PIN 6, 2 = Alphanumeric password
    public static boolean chatLockBiometric = true;
    public static boolean chatLockBiometricClass3Only = true; // true = BIOMETRIC_STRONG (Class 3), false = BIOMETRIC_WEAK (Class 2)
    public static boolean chatLockOnBackground = true;
    public static long chatLockAutoLockMs = 300_000L; // -1 = timer off, 0 = immediate on exit, >0 = timeout ms
    public static final java.util.HashSet<Long> lockedChatIds = new java.util.HashSet<>();
    public static boolean hideFloatingButton = true;
    public static boolean hideSearchBar = false;
    public static boolean showDownloadBadge = true;
    public static int tabViewMode = 0; // 0=Icons+Labels, 1=Icons only, 2=Labels only
    public static boolean tabIndicatorStroke = false;
    public static boolean hideUnreadCount = false;
    public static boolean foldersAtBottom = false;
    public static int folderViewMode = 2; // 0=Icons+Labels, 1=Icons only, 2=Labels only
    public static boolean folderIndicatorStroke = false;
    public static boolean folderHideUnread = false;
    public static boolean hideAllChatsTab = false;
    public static boolean openArchiveOnPullDown = false;
    public static boolean hideNewsTab = false;
    public static boolean hideContactsTab = false;
    public static boolean hideCallsTab = false;
    public static boolean hideSettingsTab = false;
    public static boolean hideProfileTab = false;
    public static boolean drawerShowGroups = true;
    public static boolean drawerShowContacts = true;
    public static boolean drawerShowCalls = true;
    public static boolean drawerShowSaved = true;
    public static boolean menuShowDayNight = true;
    public static boolean menuShowPixelGram = true;
    public static boolean menuShowGhost = true;
    public static boolean menuShowProxy = true;
    public static boolean chatMenuShowMute = true;
    public static boolean chatMenuShowCall = true;
    public static boolean chatMenuShowSearch = true;
    public static boolean chatMenuShowDeleted = true;
    public static boolean chatMenuShowExport = true;
    public static boolean chatMenuShowLock = true;
    public static boolean chatMenuShowTranslate = true;
    public static boolean chatMenuShowColors = true;
    public static boolean chatMenuShowClearHistory = true;
    public static boolean chatMenuShowDelete = true;
    public static boolean monochromeUiIcons = false;
    public static boolean ghostHeaderIcon = true;
    public static int ghostListMode = 0; // 0 = exclude selected, 1 = only for selected
    public static boolean confirmCalls = false;
    public static int spyAutoCleanDays = 0; // 0=Off
    public static int spyAutoCleanMask = 15; // bitmask: 1=deleted, 2=edited, 4=ttl, 8=activity logs
    public static boolean localPremium = false;
    public static boolean hideBubbleTail = false;
    public static boolean showOnlineStatusInDialogs = false;
    public static boolean timeWithSeconds = false;
    public static int doubleTapInAction = 0; // 0=Reaction, 1=Reply, 2=Copy, 3=Forward, 4=Translate, 5=None
    public static int doubleTapOutAction = 0; // 0=Reaction, 1=Reply, 2=Copy, 3=Forward, 4=Edit, 5=Delete, 6=None
    // Customizable selection bar bottom buttons: 0=Reply, 1=Forward, 2=Forward without author, 3=Copy, 4=Delete, 5=Pin, 6=Hide
    public static int selBarLeftAction = 0;
    public static int selBarRightAction = 1;
    // Customizable context menu slots: 0=Reply, 1=Forward, 2=Forward without author, 3=Hide
    public static int ctxReplyAction = 0;
    public static int ctxForwardAction = 1;
    public static boolean alwaysSendHdPhotos = false;
    public static boolean autoRevealSpoilers = false;
    public static boolean unlimitedPinnedChats = true;
    public static boolean dmStreaksEnabled = true;
    public static boolean pixelgramBadgeEnabled = true;
    public static String pixelgramBadgeStyle = "cherry";
    public static String profileBannerType = "none";
    public static int profileBannerColor = 0xFF98264E;
    public static int profileBannerColor2 = 0xFF3E0019;
    public static String profileBannerPattern = "grid";
    public static String profileBannerLocalPath = "";
    public static long profileBannerUpdatedAt = 0L;
    public static String firebaseRefreshToken = "";
    public static String firebaseUid = "";
    public static boolean boostNetworkSpeed = true;
    public static boolean cameraAdvanced = false;
    public static boolean cameraSeamlessSwitch = true;
    public static boolean cameraExtendedFps = true;
    public static boolean cameraStabilization = true;
    public static int cameraRoundDefault = 0; // 0=Front, 1=Back, 2=Last, 3=Ask on record
    public static volatile int pendingRoundCameraFacing = -1; // -1=use config, 0=Front, 1=Back (one-shot)
    public static boolean cameraInAttachBar = false;
    public static boolean cameraRememberLast = false;
    public static final Set<Long> spyExcludedChats = java.util.concurrent.ConcurrentHashMap.newKeySet();
    public static final Set<Long> ghostExcludedChats = java.util.concurrent.ConcurrentHashMap.newKeySet();

    public static boolean isSpyExcluded(long dialogId) {
        load();
        return dialogId != 0 && spyExcludedChats.contains(dialogId);
    }

    public static boolean isGhostExcluded(long dialogId) {
        load();
        if (dialogId == 0) return false;
        if (ghostListMode == 1) {
            return !ghostExcludedChats.contains(dialogId);
        }
        return ghostExcludedChats.contains(dialogId);
    }

    public static void toggleSpyExcluded(long dialogId) {
        load();
        if (spyExcludedChats.contains(dialogId)) spyExcludedChats.remove(dialogId);
        else spyExcludedChats.add(dialogId);
        save();
    }

    public static void toggleGhostExcluded(long dialogId) {
        load();
        if (ghostExcludedChats.contains(dialogId)) ghostExcludedChats.remove(dialogId);
        else ghostExcludedChats.add(dialogId);
        save();
    }

    public static void setSpyExcludedChats(java.util.Collection<Long> ids) {
        load();
        spyExcludedChats.clear();
        if (ids != null) {
            for (Long id : ids) {
                if (id != null && id != 0) spyExcludedChats.add(id);
            }
        }
        save();
    }

    public static void setGhostExcludedChats(java.util.Collection<Long> ids) {
        load();
        ghostExcludedChats.clear();
        if (ids != null) {
            for (Long id : ids) {
                if (id != null && id != 0) ghostExcludedChats.add(id);
            }
        }
        save();
    }

    // Per-Element Custom Color Overrides (0 = Auto Material You)
    public static int customColorPrimary = 0;
    public static int customColorActionBarBg = 0;
    public static int customColorActionBarFg = 0;
    public static int customColorCardBg = 0;
    public static int customColorOutBubble = 0;
    public static int customColorOutBubbleText = 0;
    public static int customColorInBubble = 0;
    public static int customColorComposerBg = 0;
    public static int customColorComposerBtn = 0;
    public static int customColorBadge = 0;

    private static final class StyleProfile {
        boolean m3Enabled;
        boolean m3UseSystemAccent;
        int m3SeedColor;
        int m3Variant;
        float m3ContrastLevel;
        int uiTransparency;
        int avatarShape;
        int avatarCornerRadius;
        int bubbleRadius;
        int uiCardRadiusDp;
        int uiCardMarginDp;
        int uiCardGapDp;
        boolean uiCompactRows;
        boolean uiLargePixelHeader;
        boolean yougramChatGrid;
        boolean yougramSnowfall;
        boolean snowEverywhere;
        int customColorPrimary;
        int customColorActionBarBg;
        int customColorActionBarFg;
        int customColorCardBg;
        int customColorOutBubble;
        int customColorOutBubbleText;
        int customColorInBubble;
        int customColorComposerBg;
        int customColorComposerBtn;
        int customColorBadge;
    }

    public static final int CUSTOM_PRESET_COUNT = 5;
    public static int customPresetIndex = 0; // 0=Custom, 1=Pixel Material, 2=Yougram Snow, 3=OLED Minimal, 4=Liquid Glass

    private static final class CustomPreset {
        boolean fullMaterialDesign;
        boolean classicTelegramSettings;
        boolean m3Enabled;
        boolean m3UseSystemAccent;
        int m3SeedColor;
        int m3Variant;
        float m3ContrastLevel;
        int uiTransparency;
        boolean monochromeUiIcons;
        boolean uiThemedIcon;
        int avatarShape;
        int avatarCornerRadius;
        int bubbleRadius;
        int uiCardRadiusDp;
        int uiCardMarginDp;
        int uiCardGapDp;
        boolean yougramChatGrid;
        boolean yougramSnowfall;
        boolean snowEverywhere;
        boolean chatSnowfall;
        int chatBgMode;
        String chatBgImagePath;
        boolean hideBubbleTail;
        boolean timeWithSeconds;
        boolean showOnlineStatusInDialogs;
        boolean dontRoundNumbers;
        boolean centerActionBarTitle;
        boolean hideFloatingButton;
        boolean hideSearchBar;
        boolean showDownloadBadge;
        int tabViewMode;
        boolean tabIndicatorStroke;
        boolean hideUnreadCount;
        boolean foldersAtBottom;
        int folderViewMode;
        boolean folderIndicatorStroke;
        boolean folderHideUnread;
        boolean hideAllChatsTab;
        int customColorPrimary;
        int customColorActionBarBg;
        int customColorActionBarFg;
        int customColorCardBg;
        int customColorOutBubble;
        int customColorOutBubbleText;
        int customColorInBubble;
        int customColorComposerBg;
        int customColorComposerBtn;
        int customColorBadge;
    }

    private static final CustomPreset[] customPresets = new CustomPreset[CUSTOM_PRESET_COUNT];
    static {
        for (int i = 0; i < CUSTOM_PRESET_COUNT; i++) {
            customPresets[i] = createDefaultCustomPreset(i);
        }
    }

    private static final StyleProfile pixelProfile = createDefaultProfile(0);
    private static final StyleProfile yougramProfile = createDefaultProfile(1);

    private static volatile boolean loaded = false;

    private PixelGramConfig() {
    }

    private static CustomPreset createDefaultCustomPreset(int index) {
        CustomPreset cp = new CustomPreset();
        cp.fullMaterialDesign = false;
        cp.classicTelegramSettings = (index == 0);
        cp.m3Enabled = true;
        cp.m3UseSystemAccent = false;
        cp.m3SeedColor = 0xFF917BBD;
        cp.m3Variant = 0;
        cp.m3ContrastLevel = 0.0f;
        cp.uiTransparency = 28;
        cp.monochromeUiIcons = false;
        cp.uiThemedIcon = false;
        cp.avatarShape = 1;
        cp.avatarCornerRadius = 50;
        cp.bubbleRadius = 17;
        cp.uiCardRadiusDp = org.pixelgram.ui.M3Tokens.CORNER_MEDIUM;
        cp.uiCardMarginDp = 12;
        cp.uiCardGapDp = 2;
        cp.yougramChatGrid = false;
        cp.yougramSnowfall = false;
        cp.snowEverywhere = false;
        cp.chatSnowfall = false;
        cp.chatBgMode = 0;
        cp.chatBgImagePath = "";
        cp.hideBubbleTail = false;
        cp.timeWithSeconds = false;
        cp.showOnlineStatusInDialogs = false;
        cp.dontRoundNumbers = false;
        cp.centerActionBarTitle = false;
        cp.hideFloatingButton = true;
        cp.hideSearchBar = false;
        cp.showDownloadBadge = true;
        cp.tabViewMode = 0;
        cp.tabIndicatorStroke = false;
        cp.hideUnreadCount = false;
        cp.foldersAtBottom = false;
        cp.folderViewMode = 2;
        cp.folderIndicatorStroke = false;
        cp.folderHideUnread = false;
        cp.hideAllChatsTab = false;

        if (index == 1) {
            // Pixel Material (default PixelGram icon sky blue)
            cp.fullMaterialDesign = true;
            cp.m3SeedColor = 0xFF8CCBF7;
            cp.m3Variant = 0;
            cp.uiTransparency = 0;
            cp.avatarShape = 1;
            cp.bubbleRadius = 20;
            cp.uiCardRadiusDp = 20;
            cp.chatBgMode = 0;
            cp.centerActionBarTitle = true;
        } else if (index == 2) {
            // Yougram Snow
            cp.fullMaterialDesign = false;
            cp.m3SeedColor = 0xFF5FA8EA;
            cp.m3Variant = 1;
            cp.uiTransparency = 24;
            cp.avatarShape = 3;
            cp.bubbleRadius = 18;
            cp.yougramChatGrid = true;
            cp.yougramSnowfall = true;
            cp.chatSnowfall = true;
            cp.chatBgMode = 1;
        } else if (index == 3) {
            // OLED Minimal
            cp.fullMaterialDesign = false;
            cp.m3SeedColor = 0xFFA8C7FA;
            cp.m3Variant = 9;
            cp.m3ContrastLevel = 0.5f;
            cp.uiTransparency = 10;
            cp.monochromeUiIcons = true;
            cp.avatarShape = 1;
            cp.bubbleRadius = 16;
            cp.uiCardRadiusDp = 16;
            cp.hideBubbleTail = true;
            cp.chatBgMode = 3;
        } else if (index == 4) {
            // Liquid Glass (neutral icy glass, no aquamarine)
            cp.fullMaterialDesign = false;
            cp.m3SeedColor = 0xFF7FA6D6;
            cp.m3Variant = 4;
            cp.uiTransparency = 65;
            cp.avatarShape = 2;
            cp.bubbleRadius = 22;
            cp.uiCardRadiusDp = 22;
            cp.chatBgMode = 2;
        }
        return cp;
    }

    public static int getCustomPresetDefaultSeed(int index) {
        return createDefaultCustomPreset(index).m3SeedColor;
    }

    public static int getCustomPresetPreviewSeed(int index) {
        load();
        int idx = Math.max(0, Math.min(CUSTOM_PRESET_COUNT - 1, index));
        if (idx == customPresetIndex) return m3SeedColor;
        return customPresets[idx].m3SeedColor;
    }

    public static int getCustomPresetPreviewVariant(int index) {
        load();
        int idx = Math.max(0, Math.min(CUSTOM_PRESET_COUNT - 1, index));
        if (idx == customPresetIndex) return m3Variant;
        return customPresets[idx].m3Variant;
    }

    public static float getCustomPresetPreviewContrast(int index) {
        load();
        int idx = Math.max(0, Math.min(CUSTOM_PRESET_COUNT - 1, index));
        if (idx == customPresetIndex) return m3ContrastLevel;
        return customPresets[idx].m3ContrastLevel;
    }

    private static void captureLiveToCustomPreset(CustomPreset cp) {
        cp.fullMaterialDesign = fullMaterialDesign;
        cp.classicTelegramSettings = classicTelegramSettings;
        cp.m3Enabled = m3Enabled;
        cp.m3UseSystemAccent = m3UseSystemAccent;
        cp.m3SeedColor = m3SeedColor;
        cp.m3Variant = m3Variant;
        cp.m3ContrastLevel = m3ContrastLevel;
        cp.uiTransparency = uiTransparency;
        cp.monochromeUiIcons = monochromeUiIcons;
        cp.uiThemedIcon = uiThemedIcon;
        cp.avatarShape = avatarShape;
        cp.avatarCornerRadius = avatarCornerRadius;
        cp.bubbleRadius = org.telegram.messenger.SharedConfig.bubbleRadius;
        cp.uiCardRadiusDp = uiCardRadiusDp;
        cp.uiCardMarginDp = uiCardMarginDp;
        cp.uiCardGapDp = uiCardGapDp;
        cp.yougramChatGrid = yougramChatGrid;
        cp.yougramSnowfall = yougramSnowfall;
        cp.snowEverywhere = snowEverywhere;
        cp.chatSnowfall = chatSnowfall;
        cp.chatBgMode = chatBgMode;
        cp.chatBgImagePath = chatBgImagePath != null ? chatBgImagePath : "";
        cp.hideBubbleTail = hideBubbleTail;
        cp.timeWithSeconds = timeWithSeconds;
        cp.showOnlineStatusInDialogs = showOnlineStatusInDialogs;
        cp.dontRoundNumbers = dontRoundNumbers;
        cp.centerActionBarTitle = centerActionBarTitle;
        cp.hideFloatingButton = hideFloatingButton;
        cp.hideSearchBar = hideSearchBar;
        cp.showDownloadBadge = showDownloadBadge;
        cp.tabViewMode = tabViewMode;
        cp.tabIndicatorStroke = tabIndicatorStroke;
        cp.hideUnreadCount = hideUnreadCount;
        cp.foldersAtBottom = foldersAtBottom;
        cp.folderViewMode = folderViewMode;
        cp.folderIndicatorStroke = folderIndicatorStroke;
        cp.folderHideUnread = folderHideUnread;
        cp.hideAllChatsTab = hideAllChatsTab;
        cp.customColorPrimary = customColorPrimary;
        cp.customColorActionBarBg = customColorActionBarBg;
        cp.customColorActionBarFg = customColorActionBarFg;
        cp.customColorCardBg = customColorCardBg;
        cp.customColorOutBubble = customColorOutBubble;
        cp.customColorOutBubbleText = customColorOutBubbleText;
        cp.customColorInBubble = customColorInBubble;
        cp.customColorComposerBg = customColorComposerBg;
        cp.customColorComposerBtn = customColorComposerBtn;
        cp.customColorBadge = customColorBadge;
    }

    private static void applyCustomPresetToLive(CustomPreset cp) {
        applyFullMaterialPreset(cp.fullMaterialDesign);
        classicTelegramSettings = cp.classicTelegramSettings;
        m3Enabled = cp.m3Enabled;
        m3UseSystemAccent = cp.m3UseSystemAccent;
        m3SeedColor = cp.m3SeedColor;
        m3Variant = cp.m3Variant;
        m3ContrastLevel = cp.m3ContrastLevel;
        uiTransparency = cp.uiTransparency;
        monochromeUiIcons = cp.monochromeUiIcons;
        uiThemedIcon = cp.uiThemedIcon;
        avatarShape = cp.avatarShape;
        avatarCornerRadius = cp.avatarCornerRadius;
        int br = Math.max(4, Math.min(28, cp.bubbleRadius));
        org.telegram.messenger.SharedConfig.bubbleRadius = br;
        activeProfile().bubbleRadius = br;
        if (ApplicationLoader.applicationContext != null) {
            org.telegram.messenger.MessagesController.getGlobalMainSettings()
                    .edit().putInt("bubbleRadius", br).apply();
        }
        uiCardRadiusDp = cp.uiCardRadiusDp;
        uiCardMarginDp = cp.uiCardMarginDp;
        uiCardGapDp = cp.uiCardGapDp;
        yougramChatGrid = cp.yougramChatGrid;
        yougramSnowfall = cp.yougramSnowfall;
        snowEverywhere = cp.snowEverywhere;
        chatSnowfall = cp.chatSnowfall;
        chatBgMode = cp.chatBgMode;
        chatBgImagePath = cp.chatBgImagePath != null ? cp.chatBgImagePath : "";
        hideBubbleTail = cp.hideBubbleTail;
        timeWithSeconds = cp.timeWithSeconds;
        showOnlineStatusInDialogs = cp.showOnlineStatusInDialogs;
        dontRoundNumbers = cp.dontRoundNumbers;
        centerActionBarTitle = cp.centerActionBarTitle;
        hideFloatingButton = cp.hideFloatingButton;
        hideSearchBar = cp.hideSearchBar;
        showDownloadBadge = cp.showDownloadBadge;
        tabViewMode = cp.tabViewMode;
        tabIndicatorStroke = cp.tabIndicatorStroke;
        hideUnreadCount = cp.hideUnreadCount;
        foldersAtBottom = cp.foldersAtBottom;
        folderViewMode = cp.folderViewMode;
        folderIndicatorStroke = cp.folderIndicatorStroke;
        folderHideUnread = cp.folderHideUnread;
        hideAllChatsTab = cp.hideAllChatsTab;
        customColorPrimary = cp.customColorPrimary;
        customColorActionBarBg = cp.customColorActionBarBg;
        customColorActionBarFg = cp.customColorActionBarFg;
        customColorCardBg = cp.customColorCardBg;
        customColorOutBubble = cp.customColorOutBubble;
        customColorOutBubbleText = cp.customColorOutBubbleText;
        customColorInBubble = cp.customColorInBubble;
        customColorComposerBg = cp.customColorComposerBg;
        customColorComposerBtn = cp.customColorComposerBtn;
        customColorBadge = cp.customColorBadge;
    }

    private static void loadCustomPresetFromPrefs(SharedPreferences p, String prefix, CustomPreset cp, CustomPreset def) {
        cp.fullMaterialDesign = p.getBoolean(prefix + "fullMaterialDesign", def.fullMaterialDesign);
        cp.classicTelegramSettings = p.getBoolean(prefix + "classicTelegramSettings", def.classicTelegramSettings);
        cp.m3Enabled = p.getBoolean(prefix + "m3Enabled", def.m3Enabled);
        cp.m3UseSystemAccent = p.getBoolean(prefix + "m3UseSystemAccent", def.m3UseSystemAccent);
        cp.m3SeedColor = p.getInt(prefix + "m3SeedColor", def.m3SeedColor);
        cp.m3Variant = p.getInt(prefix + "m3Variant", def.m3Variant);
        cp.m3ContrastLevel = p.getFloat(prefix + "m3ContrastLevel", def.m3ContrastLevel);
        cp.uiTransparency = Math.max(0, Math.min(100, p.getInt(prefix + "uiTransparency", def.uiTransparency)));
        cp.monochromeUiIcons = p.getBoolean(prefix + "monochromeUiIcons", def.monochromeUiIcons);
        cp.uiThemedIcon = p.getBoolean(prefix + "uiThemedIcon", def.uiThemedIcon);
        cp.avatarShape = p.getInt(prefix + "avatarShape", def.avatarShape);
        cp.avatarCornerRadius = p.getInt(prefix + "avatarCornerRadius", def.avatarCornerRadius);
        cp.bubbleRadius = p.getInt(prefix + "bubbleRadius", def.bubbleRadius);
        cp.uiCardRadiusDp = p.getInt(prefix + "uiCardRadiusDp", def.uiCardRadiusDp);
        cp.uiCardMarginDp = p.getInt(prefix + "uiCardMarginDp", def.uiCardMarginDp);
        cp.uiCardGapDp = p.getInt(prefix + "uiCardGapDp", def.uiCardGapDp);
        cp.yougramChatGrid = p.getBoolean(prefix + "yougramChatGrid", def.yougramChatGrid);
        cp.yougramSnowfall = p.getBoolean(prefix + "yougramSnowfall", def.yougramSnowfall);
        cp.snowEverywhere = p.getBoolean(prefix + "snowEverywhere", def.snowEverywhere);
        cp.chatSnowfall = p.getBoolean(prefix + "chatSnowfall", def.chatSnowfall);
        cp.chatBgMode = p.getInt(prefix + "chatBgMode", def.chatBgMode);
        cp.chatBgImagePath = p.getString(prefix + "chatBgImagePath", def.chatBgImagePath);
        cp.hideBubbleTail = p.getBoolean(prefix + "hideBubbleTail", def.hideBubbleTail);
        cp.timeWithSeconds = p.getBoolean(prefix + "timeWithSeconds", def.timeWithSeconds);
        cp.showOnlineStatusInDialogs = p.getBoolean(prefix + "showOnlineStatusInDialogs", def.showOnlineStatusInDialogs);
        cp.dontRoundNumbers = p.getBoolean(prefix + "dontRoundNumbers", def.dontRoundNumbers);
        cp.centerActionBarTitle = p.getBoolean(prefix + "centerActionBarTitle", def.centerActionBarTitle);
        cp.hideFloatingButton = p.getBoolean(prefix + "hideFloatingButton", def.hideFloatingButton);
        cp.hideSearchBar = p.getBoolean(prefix + "hideSearchBar", def.hideSearchBar);
        cp.showDownloadBadge = p.getBoolean(prefix + "showDownloadBadge", def.showDownloadBadge);
        cp.tabViewMode = p.getInt(prefix + "tabViewMode", def.tabViewMode);
        cp.tabIndicatorStroke = p.getBoolean(prefix + "tabIndicatorStroke", def.tabIndicatorStroke);
        cp.hideUnreadCount = p.getBoolean(prefix + "hideUnreadCount", def.hideUnreadCount);
        cp.foldersAtBottom = p.getBoolean(prefix + "foldersAtBottom", def.foldersAtBottom);
        cp.folderViewMode = p.getInt(prefix + "folderViewMode", def.folderViewMode);
        cp.folderIndicatorStroke = p.getBoolean(prefix + "folderIndicatorStroke", def.folderIndicatorStroke);
        cp.folderHideUnread = p.getBoolean(prefix + "folderHideUnread", def.folderHideUnread);
        cp.hideAllChatsTab = p.getBoolean(prefix + "hideAllChatsTab", def.hideAllChatsTab);
        cp.customColorPrimary = p.getInt(prefix + "customColorPrimary", 0);
        cp.customColorActionBarBg = p.getInt(prefix + "customColorActionBarBg", 0);
        cp.customColorActionBarFg = p.getInt(prefix + "customColorActionBarFg", 0);
        cp.customColorCardBg = p.getInt(prefix + "customColorCardBg", 0);
        cp.customColorOutBubble = p.getInt(prefix + "customColorOutBubble", 0);
        cp.customColorOutBubbleText = p.getInt(prefix + "customColorOutBubbleText", 0);
        cp.customColorInBubble = p.getInt(prefix + "customColorInBubble", 0);
        cp.customColorComposerBg = p.getInt(prefix + "customColorComposerBg", 0);
        cp.customColorComposerBtn = p.getInt(prefix + "customColorComposerBtn", 0);
        cp.customColorBadge = p.getInt(prefix + "customColorBadge", 0);
    }

    private static void writeCustomPresetToPrefs(SharedPreferences.Editor ed, String prefix, CustomPreset cp) {
        ed.putBoolean(prefix + "fullMaterialDesign", cp.fullMaterialDesign)
                .putBoolean(prefix + "classicTelegramSettings", cp.classicTelegramSettings)
                .putBoolean(prefix + "m3Enabled", cp.m3Enabled)
                .putBoolean(prefix + "m3UseSystemAccent", cp.m3UseSystemAccent)
                .putInt(prefix + "m3SeedColor", cp.m3SeedColor)
                .putInt(prefix + "m3Variant", cp.m3Variant)
                .putFloat(prefix + "m3ContrastLevel", cp.m3ContrastLevel)
                .putInt(prefix + "uiTransparency", cp.uiTransparency)
                .putBoolean(prefix + "monochromeUiIcons", cp.monochromeUiIcons)
                .putBoolean(prefix + "uiThemedIcon", cp.uiThemedIcon)
                .putInt(prefix + "avatarShape", cp.avatarShape)
                .putInt(prefix + "avatarCornerRadius", cp.avatarCornerRadius)
                .putInt(prefix + "bubbleRadius", cp.bubbleRadius)
                .putInt(prefix + "uiCardRadiusDp", cp.uiCardRadiusDp)
                .putInt(prefix + "uiCardMarginDp", cp.uiCardMarginDp)
                .putInt(prefix + "uiCardGapDp", cp.uiCardGapDp)
                .putBoolean(prefix + "yougramChatGrid", cp.yougramChatGrid)
                .putBoolean(prefix + "yougramSnowfall", cp.yougramSnowfall)
                .putBoolean(prefix + "snowEverywhere", cp.snowEverywhere)
                .putBoolean(prefix + "chatSnowfall", cp.chatSnowfall)
                .putInt(prefix + "chatBgMode", cp.chatBgMode)
                .putString(prefix + "chatBgImagePath", cp.chatBgImagePath != null ? cp.chatBgImagePath : "")
                .putBoolean(prefix + "hideBubbleTail", cp.hideBubbleTail)
                .putBoolean(prefix + "timeWithSeconds", cp.timeWithSeconds)
                .putBoolean(prefix + "showOnlineStatusInDialogs", cp.showOnlineStatusInDialogs)
                .putBoolean(prefix + "dontRoundNumbers", cp.dontRoundNumbers)
                .putBoolean(prefix + "centerActionBarTitle", cp.centerActionBarTitle)
                .putBoolean(prefix + "hideFloatingButton", cp.hideFloatingButton)
                .putBoolean(prefix + "hideSearchBar", cp.hideSearchBar)
                .putBoolean(prefix + "showDownloadBadge", cp.showDownloadBadge)
                .putInt(prefix + "tabViewMode", cp.tabViewMode)
                .putBoolean(prefix + "tabIndicatorStroke", cp.tabIndicatorStroke)
                .putBoolean(prefix + "hideUnreadCount", cp.hideUnreadCount)
                .putBoolean(prefix + "foldersAtBottom", cp.foldersAtBottom)
                .putInt(prefix + "folderViewMode", cp.folderViewMode)
                .putBoolean(prefix + "folderIndicatorStroke", cp.folderIndicatorStroke)
                .putBoolean(prefix + "folderHideUnread", cp.folderHideUnread)
                .putBoolean(prefix + "hideAllChatsTab", cp.hideAllChatsTab)
                .putInt(prefix + "customColorPrimary", cp.customColorPrimary)
                .putInt(prefix + "customColorActionBarBg", cp.customColorActionBarBg)
                .putInt(prefix + "customColorActionBarFg", cp.customColorActionBarFg)
                .putInt(prefix + "customColorCardBg", cp.customColorCardBg)
                .putInt(prefix + "customColorOutBubble", cp.customColorOutBubble)
                .putInt(prefix + "customColorOutBubbleText", cp.customColorOutBubbleText)
                .putInt(prefix + "customColorInBubble", cp.customColorInBubble)
                .putInt(prefix + "customColorComposerBg", cp.customColorComposerBg)
                .putInt(prefix + "customColorComposerBtn", cp.customColorComposerBtn)
                .putInt(prefix + "customColorBadge", cp.customColorBadge);
    }

    public static synchronized void setCustomPreset(int index) {
        load();
        int target = Math.max(0, Math.min(CUSTOM_PRESET_COUNT - 1, index));
        if (target == customPresetIndex) {
            return;
        }
        captureLiveToCustomPreset(customPresets[customPresetIndex]);
        customPresetIndex = target;
        applyCustomPresetToLive(customPresets[customPresetIndex]);
        org.pixelgram.ui.AvatarShapeHelper.clearCache();
        save(false);
    }

    public static synchronized void resetCurrentCustomPreset() {
        load();
        customPresets[customPresetIndex] = createDefaultCustomPreset(customPresetIndex);
        applyCustomPresetToLive(customPresets[customPresetIndex]);
        org.pixelgram.ui.AvatarShapeHelper.clearCache();
        save(false);
    }

    private static StyleProfile createDefaultProfile(int style) {
        StyleProfile sp = new StyleProfile();
        sp.m3Enabled = true;
        sp.m3UseSystemAccent = false;
        sp.m3ContrastLevel = 0.0f;
        sp.uiTransparency = 28;
        sp.avatarCornerRadius = 50;
        sp.uiCardRadiusDp = org.pixelgram.ui.M3Tokens.CORNER_MEDIUM;
        sp.uiCardMarginDp = 12;
        sp.uiCardGapDp = 2;
        sp.uiCompactRows = false;
        sp.uiLargePixelHeader = true;
        if (style == 1) {
            sp.m3SeedColor = 0xFF5FA8EA;
            sp.m3Variant = 0;
            sp.avatarShape = 3; // Cookie 9-sided
            sp.bubbleRadius = 18;
            sp.yougramChatGrid = true;
            sp.yougramSnowfall = true;
        } else {
            sp.m3SeedColor = 0xFF917BBD;
            sp.m3Variant = 0;
            sp.avatarShape = 1; // Circle
            sp.bubbleRadius = 17;
            sp.yougramChatGrid = false;
            sp.yougramSnowfall = false;
        }
        return sp;
    }

    private static StyleProfile activeProfile() {
        return uiInterfaceStyle == 1 ? yougramProfile : pixelProfile;
    }

    private static void captureLiveToProfile(StyleProfile sp) {
        sp.m3Enabled = m3Enabled;
        sp.m3UseSystemAccent = m3UseSystemAccent;
        sp.m3SeedColor = m3SeedColor;
        sp.m3Variant = m3Variant;
        sp.m3ContrastLevel = m3ContrastLevel;
        sp.uiTransparency = uiTransparency;
        sp.avatarShape = avatarShape;
        sp.avatarCornerRadius = avatarCornerRadius;
        sp.uiCardRadiusDp = uiCardRadiusDp;
        sp.uiCardMarginDp = uiCardMarginDp;
        sp.uiCardGapDp = uiCardGapDp;
        sp.uiCompactRows = uiCompactRows;
        sp.uiLargePixelHeader = uiLargePixelHeader;
        sp.yougramChatGrid = yougramChatGrid;
        sp.yougramSnowfall = yougramSnowfall;
        sp.snowEverywhere = snowEverywhere;
        sp.customColorPrimary = customColorPrimary;
        sp.customColorActionBarBg = customColorActionBarBg;
        sp.customColorActionBarFg = customColorActionBarFg;
        sp.customColorCardBg = customColorCardBg;
        sp.customColorOutBubble = customColorOutBubble;
        sp.customColorOutBubbleText = customColorOutBubbleText;
        sp.customColorInBubble = customColorInBubble;
        sp.customColorComposerBg = customColorComposerBg;
        sp.customColorComposerBtn = customColorComposerBtn;
        sp.customColorBadge = customColorBadge;
    }

    private static void applyProfileToLive(StyleProfile sp) {
        m3Enabled = sp.m3Enabled;
        m3UseSystemAccent = sp.m3UseSystemAccent;
        m3SeedColor = sp.m3SeedColor;
        m3Variant = sp.m3Variant;
        m3ContrastLevel = sp.m3ContrastLevel;
        uiTransparency = sp.uiTransparency;
        avatarShape = sp.avatarShape;
        avatarCornerRadius = sp.avatarCornerRadius;
        uiCardRadiusDp = sp.uiCardRadiusDp;
        uiCardMarginDp = sp.uiCardMarginDp;
        uiCardGapDp = sp.uiCardGapDp;
        uiCompactRows = sp.uiCompactRows;
        uiLargePixelHeader = sp.uiLargePixelHeader;
        yougramChatGrid = sp.yougramChatGrid;
        yougramSnowfall = sp.yougramSnowfall;
        snowEverywhere = sp.snowEverywhere;
        customColorPrimary = sp.customColorPrimary;
        customColorActionBarBg = sp.customColorActionBarBg;
        customColorActionBarFg = sp.customColorActionBarFg;
        customColorCardBg = sp.customColorCardBg;
        customColorOutBubble = sp.customColorOutBubble;
        customColorOutBubbleText = sp.customColorOutBubbleText;
        customColorInBubble = sp.customColorInBubble;
        customColorComposerBg = sp.customColorComposerBg;
        customColorComposerBtn = sp.customColorComposerBtn;
        customColorBadge = sp.customColorBadge;
    }

    private static void loadProfileFromPrefs(SharedPreferences p, String prefix, StyleProfile sp, StyleProfile def) {
        sp.m3Enabled = p.getBoolean(prefix + "m3Enabled", def.m3Enabled);
        sp.m3UseSystemAccent = p.getBoolean(prefix + "m3UseSystemAccent", def.m3UseSystemAccent);
        sp.m3SeedColor = p.getInt(prefix + "m3SeedColor", def.m3SeedColor);
        sp.m3Variant = p.getInt(prefix + "m3Variant", def.m3Variant);
        sp.m3ContrastLevel = p.getFloat(prefix + "m3ContrastLevel", def.m3ContrastLevel);
        sp.uiTransparency = Math.max(0, Math.min(100, p.getInt(prefix + "uiTransparency", def.uiTransparency)));
        sp.avatarShape = p.getInt(prefix + "avatarShape", def.avatarShape);
        sp.avatarCornerRadius = p.getInt(prefix + "avatarCornerRadius", def.avatarCornerRadius);
        sp.bubbleRadius = p.getInt(prefix + "bubbleRadius", def.bubbleRadius);
        sp.uiCardRadiusDp = p.getInt(prefix + "uiCardRadiusDp", def.uiCardRadiusDp);
        sp.uiCardMarginDp = p.getInt(prefix + "uiCardMarginDp", def.uiCardMarginDp);
        sp.uiCardGapDp = p.getInt(prefix + "uiCardGapDp", def.uiCardGapDp);
        sp.uiCompactRows = p.getBoolean(prefix + "uiCompactRows", def.uiCompactRows);
        sp.uiLargePixelHeader = p.getBoolean(prefix + "uiLargePixelHeader", def.uiLargePixelHeader);
        sp.yougramChatGrid = p.getBoolean(prefix + "yougramChatGrid", def.yougramChatGrid);
        sp.yougramSnowfall = p.getBoolean(prefix + "yougramSnowfall", def.yougramSnowfall);
        sp.snowEverywhere = p.getBoolean(prefix + "snowEverywhere", def.snowEverywhere);
        sp.customColorPrimary = p.getInt(prefix + "customColorPrimary", 0);
        sp.customColorActionBarBg = p.getInt(prefix + "customColorActionBarBg", 0);
        sp.customColorActionBarFg = p.getInt(prefix + "customColorActionBarFg", 0);
        sp.customColorCardBg = p.getInt(prefix + "customColorCardBg", 0);
        sp.customColorOutBubble = p.getInt(prefix + "customColorOutBubble", 0);
        sp.customColorOutBubbleText = p.getInt(prefix + "customColorOutBubbleText", 0);
        sp.customColorInBubble = p.getInt(prefix + "customColorInBubble", 0);
        sp.customColorComposerBg = p.getInt(prefix + "customColorComposerBg", 0);
        sp.customColorComposerBtn = p.getInt(prefix + "customColorComposerBtn", 0);
        sp.customColorBadge = p.getInt(prefix + "customColorBadge", 0);
    }

    private static void writeProfileToPrefs(SharedPreferences.Editor ed, String prefix, StyleProfile sp) {
        ed.putBoolean(prefix + "m3Enabled", sp.m3Enabled)
                .putBoolean(prefix + "m3UseSystemAccent", sp.m3UseSystemAccent)
                .putInt(prefix + "m3SeedColor", sp.m3SeedColor)
                .putInt(prefix + "m3Variant", sp.m3Variant)
                .putFloat(prefix + "m3ContrastLevel", sp.m3ContrastLevel)
                .putInt(prefix + "uiTransparency", sp.uiTransparency)
                .putInt(prefix + "avatarShape", sp.avatarShape)
                .putInt(prefix + "avatarCornerRadius", sp.avatarCornerRadius)
                .putInt(prefix + "bubbleRadius", sp.bubbleRadius)
                .putInt(prefix + "uiCardRadiusDp", sp.uiCardRadiusDp)
                .putInt(prefix + "uiCardMarginDp", sp.uiCardMarginDp)
                .putInt(prefix + "uiCardGapDp", sp.uiCardGapDp)
                .putBoolean(prefix + "uiCompactRows", sp.uiCompactRows)
                .putBoolean(prefix + "uiLargePixelHeader", sp.uiLargePixelHeader)
                .putBoolean(prefix + "yougramChatGrid", sp.yougramChatGrid)
                .putBoolean(prefix + "yougramSnowfall", sp.yougramSnowfall)
                .putBoolean(prefix + "snowEverywhere", sp.snowEverywhere)
                .putInt(prefix + "customColorPrimary", sp.customColorPrimary)
                .putInt(prefix + "customColorActionBarBg", sp.customColorActionBarBg)
                .putInt(prefix + "customColorActionBarFg", sp.customColorActionBarFg)
                .putInt(prefix + "customColorCardBg", sp.customColorCardBg)
                .putInt(prefix + "customColorOutBubble", sp.customColorOutBubble)
                .putInt(prefix + "customColorOutBubbleText", sp.customColorOutBubbleText)
                .putInt(prefix + "customColorInBubble", sp.customColorInBubble)
                .putInt(prefix + "customColorComposerBg", sp.customColorComposerBg)
                .putInt(prefix + "customColorComposerBtn", sp.customColorComposerBtn)
                .putInt(prefix + "customColorBadge", sp.customColorBadge);
    }

    public static float getGlassAlpha() {
        if (useMaterialSettings()) return 1f;
        int t = Math.max(0, Math.min(100, uiTransparency));
        return 1.0f - (t / 100.0f) * 0.74f;
    }

    public static synchronized void setUiInterfaceStyle(int newStyle) {
        load();
        int target = (newStyle == 1) ? 1 : 0;
        StyleProfile current = activeProfile();
        captureLiveToProfile(current);
        current.bubbleRadius = org.telegram.messenger.SharedConfig.bubbleRadius;
        uiInterfaceStyle = target;
        StyleProfile next = activeProfile();
        applyProfileToLive(next);
        org.telegram.messenger.SharedConfig.bubbleRadius = next.bubbleRadius;
        if (ApplicationLoader.applicationContext != null) {
            org.telegram.messenger.MessagesController.getGlobalMainSettings()
                    .edit().putInt("bubbleRadius", next.bubbleRadius).apply();
        }
        org.pixelgram.ui.AvatarShapeHelper.clearCache();
        save(true);
    }

    public static synchronized void setChatBgImageForPreset(int presetIdx, String imagePath) {
        load();
        if (presetIdx == customPresetIndex) {
            chatBgImagePath = imagePath;
            chatBgMode = 7;
            yougramChatGrid = false;
            save(true);
        } else if (presetIdx >= 0 && presetIdx < CUSTOM_PRESET_COUNT && customPresets[presetIdx] != null) {
            customPresets[presetIdx].chatBgImagePath = imagePath;
            customPresets[presetIdx].chatBgMode = 7;
            customPresets[presetIdx].yougramChatGrid = false;
            save(false);
        }
    }

    public static synchronized void setBubbleRadius(int radiusDp) {
        load();
        int r = Math.max(4, Math.min(28, radiusDp));
        org.telegram.messenger.SharedConfig.bubbleRadius = r;
        if (ApplicationLoader.applicationContext != null) {
            org.telegram.messenger.MessagesController.getGlobalMainSettings()
                    .edit().putInt("bubbleRadius", r).apply();
        }
        activeProfile().bubbleRadius = r;
        save();
    }

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static synchronized void load() {
        if (loaded || ApplicationLoader.applicationContext == null) {
            return;
        }
        loaded = true;
        SharedPreferences p = prefs();

        wsProxyEnabled = p.getBoolean("wsProxyEnabled", true);
        wsProxyPort = p.getInt("wsProxyPort", 10808);
        if (wsProxyPort < 1024 || wsProxyPort > 65535) {
            wsProxyPort = 10808;
        }
        wsProxySecret = p.getString("wsProxySecret", "");
        if (!p.getBoolean("wsProxyWsDefault_v2", false)) {
            wsProxyDisableTls = true;
            p.edit()
                    .putBoolean("wsProxyDisableTls", true)
                    .putBoolean("wsProxyWsDefault_v2", true)
                    .apply();
        } else {
            wsProxyDisableTls = p.getBoolean("wsProxyDisableTls", true);
        }
        wsProxyAutoDisableOnVpn = p.getBoolean("wsProxyAutoDisableOnVpn", true);
        proxyPausedByVpn = p.getBoolean("proxyPausedByVpn", false);
        wsProxyPreferKws = p.getBoolean("wsProxyPreferKws", false);
        wsProxyCustomDomain = p.getString("wsProxyCustomDomain", "");
        if (!isValidCustomDomain(wsProxyCustomDomain)) {
            wsProxyCustomDomain = "";
        }
        wsProxyConnectTimeoutMs = Math.max(2000, Math.min(20000, p.getInt("wsProxyConnectTimeoutMs", 6000)));
        if (wsProxySecret == null || !wsProxySecret.matches("^[0-9a-fA-F]{32}$")
                || wsProxySecret.matches("^0{32}$")) {
            wsProxySecret = generateRandomSecret();
            p.edit().putString("wsProxySecret", wsProxySecret).apply();
        }

        linkGuardEnabled = p.getBoolean("linkGuardEnabled", true);
        linkGuardCleanOnOpen = p.getBoolean("linkGuardCleanOnOpen", true);
        linkGuardCleanOutgoing = p.getBoolean("linkGuardCleanOutgoing", false);
        linkGuardAggressive = p.getBoolean("linkGuardAggressive", false);
        linkGuardExpandShort = p.getBoolean("linkGuardExpandShort", true);
        linkGuardCheckAge = p.getBoolean("linkGuardCheckAge", false);
        linkGuardShowMode = p.getInt("linkGuardShowMode", 0);
        linkGuardUseDatabase = p.getBoolean("linkGuardUseDatabase", true);
        forceInAppBrowser = p.getBoolean("forceInAppBrowser", true);
        browserBlockDangerousRedirects = p.getBoolean("browserBlockDangerousRedirects", true);
        fileShieldEnabled = p.getBoolean("fileShieldEnabled", true);
        antiScamBannerEnabled = p.getBoolean("antiScamBannerEnabled", true);
        gidScamBaseEnabled = p.getBoolean("gidScamBaseEnabled", true);
        extraScamBasesEnabled = p.getBoolean("extraScamBasesEnabled", true);
        linkGuardWhitelist.clear();
        Set<String> storedWl = p.getStringSet("linkGuardWhitelist", Collections.emptySet());
        if (storedWl != null) {
            for (String item : storedWl) {
                String norm = normalizeWhitelistDomain(item);
                if (norm != null && linkGuardWhitelist.size() < 500) {
                    linkGuardWhitelist.add(norm);
                }
            }
        }
        linkGuardStatsCleaned = p.getLong("linkGuardStatsCleaned", 0L);
        linkGuardStatsWarned = p.getLong("linkGuardStatsWarned", 0L);
        linkGuardDbBuilt = p.getString("linkGuardDbBuilt", "");
        linkGuardDbEntries = p.getInt("linkGuardDbEntries", 0);

        ghostMode = p.getBoolean("ghostMode", false);
        dontReadMessages = p.getBoolean("dontReadMessages", false);
        dontReadStories = p.getBoolean("dontReadStories", false);
        askGhostOnStoryView = p.getBoolean("askGhostOnStoryView", true);
        dontSendOnline = p.getBoolean("dontSendOnline", false);
        dontSendTyping = p.getBoolean("dontSendTyping", false);
        markReadAfterAction = p.getBoolean("markReadAfterAction", false);
        if (!p.getBoolean("ghostReadDefaultMigrated", false)) {
            markReadAfterAction = false;
            p.edit().putBoolean("markReadAfterAction", false).putBoolean("ghostReadDefaultMigrated", true).apply();
        }

        antiDelete = p.getBoolean("antiDelete", true);
        antiDeleteMark = p.getInt("antiDeleteMark", 0);
        antiDeleteCustomMark = p.getString("antiDeleteCustomMark", "удалено");
        antiDeleteMarkColor = p.getInt("antiDeleteMarkColor", 0);
        bypassForwardProtection = p.getBoolean("bypassForwardProtection", true);
        saveMessageRevisions = p.getBoolean("saveMessageRevisions", true);
        saveSecretMedia = p.getBoolean("saveSecretMedia", true);
        saveSecretChats = p.getBoolean("saveSecretChats", true);
        keepSecretMediaOnExpire = p.getBoolean("keepSecretMediaOnExpire", true);
        allowSecretScreenshots = p.getBoolean("allowSecretScreenshots", false);
        saveReadHistoryTime = p.getBoolean("saveReadHistoryTime", true);
        saveLastSeenHistory = p.getBoolean("saveLastSeenHistory", true);
        showPeerId = p.getBoolean("showPeerId", true);
        disableAds = p.getBoolean("disableAds", true);
        freeLocalTranscription = p.getBoolean("freeLocalTranscription", true);
        confirmStickers = p.getBoolean("confirmStickers", false);
        confirmVoice = p.getBoolean("confirmVoice", false);
        confirmRound = p.getBoolean("confirmRound", false);

        fullMaterialDesign = p.getBoolean("fullMaterialDesign", false);
        materialSettings = p.getBoolean("materialSettings", fullMaterialDesign);
        materialChatList = p.getBoolean("materialChatList", fullMaterialDesign);
        materialChats = p.getBoolean("materialChats", fullMaterialDesign);
        materialProfile = p.getBoolean("materialProfile", fullMaterialDesign);
        materialFolders = p.getBoolean("materialFolders", fullMaterialDesign);
        materialControls = p.getBoolean("materialControls", fullMaterialDesign || materialSettings);
        materialMedia = p.getBoolean("materialMedia", fullMaterialDesign);
        classicTelegramSettings = p.getBoolean("classicTelegramSettings", true);
        uiInterfaceStyle = (p.getInt("uiInterfaceStyle", 0) == 1) ? 1 : 0;
        liquidGlassEnabled = false;
        StyleProfile defPixel = createDefaultProfile(0);
        StyleProfile defYougram = createDefaultProfile(1);
        if (p.getBoolean("styleProfilesInit_v1", false)) {
            loadProfileFromPrefs(p, "pixel_", pixelProfile, defPixel);
            loadProfileFromPrefs(p, "yg_", yougramProfile, defYougram);
        } else {
            loadProfileFromPrefs(p, "pixel_", pixelProfile, defPixel);
            loadProfileFromPrefs(p, "yg_", yougramProfile, defYougram);
            loadProfileFromPrefs(p, "", activeProfile(), uiInterfaceStyle == 1 ? defYougram : defPixel);
            if (uiInterfaceStyle == 0) {
                pixelProfile.yougramChatGrid = false;
                pixelProfile.yougramSnowfall = false;
            }
            activeProfile().bubbleRadius = org.telegram.messenger.MessagesController.getGlobalMainSettings()
                    .getInt("bubbleRadius", activeProfile().bubbleRadius);
            p.edit().putBoolean("styleProfilesInit_v1", true).apply();
        }
        applyProfileToLive(activeProfile());

        pixelHapticMode = Math.max(0, Math.min(3, p.getInt("pixelHapticMode", 0)));
        pixelRecordHaptics = p.getBoolean("pixelRecordHaptics", true);
        pixelSoundsEnabled = p.getBoolean("pixelSoundsEnabled", true);
        pixelSwipeCancelSound = false;
        pixelSoundVolume = Math.max(10, Math.min(100, p.getInt("pixelSoundVolume", 75)));
        pixelMotionEnabled = p.getBoolean("pixelMotionEnabled", true);
        pixelMotionSpeed = Math.max(50, Math.min(200, p.getInt("pixelMotionSpeed", 100)));
        scrollMotionBlurEnabled = p.getBoolean("scrollMotionBlurEnabled", false);
        scrollMotionBlurRadiusPx = Math.max(2, Math.min(16, p.getInt("scrollMotionBlurRadiusPx", 8)));
        animSlidingPill = p.getBoolean("animSlidingPill", true);
        animSpringMessages = p.getBoolean("animSpringMessages", true);
        animReactionBounce = p.getBoolean("animReactionBounce", true);
        animSoftReveal = p.getBoolean("animSoftReveal", true);
        animSpringPageDown = p.getBoolean("animSpringPageDown", true);
        customCameraEnabled = p.getBoolean("customCameraEnabled", true);
        roundKeepZoom = p.getBoolean("roundKeepZoom", true);
        uiThemedIcon = p.getBoolean("uiThemedIcon", false);
        chatSnowfall = p.getBoolean("chatSnowfall", false);
        chatBgMode = p.getInt("chatBgMode", yougramChatGrid ? 1 : 0);
        chatBgImagePath = p.getString("chatBgImagePath", "");
        dontRoundNumbers = p.getBoolean("dontRoundNumbers", false);
        downloadPathMode = p.getInt("downloadPathMode", 0);
        mapProvider = p.getInt("mapProvider", 0);
        centerActionBarTitle = p.getBoolean("centerActionBarTitle", false);
        dialogsHeaderTitleMode = Math.max(0, Math.min(4, p.getInt("dialogsHeaderTitleMode", 0)));
        dialogsHeaderCustomTitle = p.getString("dialogsHeaderCustomTitle", "");
        chatLockPinHash = p.getString("chatLockPinHash", "");
        chatLockPinSalt = p.getString("chatLockPinSalt", "");
        chatLockPinLength = Math.max(0, p.getInt("chatLockPinLength", 0));
        chatLockType = Math.max(0, Math.min(2, p.getInt("chatLockType", 0)));
        chatLockBiometric = p.getBoolean("chatLockBiometric", true);
        chatLockBiometricClass3Only = p.getBoolean("chatLockBiometricClass3Only", true);
        chatLockOnBackground = p.getBoolean("chatLockOnBackground", true);
        chatLockAutoLockMs = p.getLong("chatLockAutoLockMs", 300_000L);
        lockedChatIds.clear();
        String lockedRaw = p.getString("lockedChatIdsCsv", "");
        if (!lockedRaw.isEmpty()) {
            for (String part : lockedRaw.split(",")) {
                try {
                    long id = Long.parseLong(part.trim());
                    if (id != 0) lockedChatIds.add(id);
                } catch (NumberFormatException ignored) {
                }
            }
        }
        hideFloatingButton = p.getBoolean("hideFloatingButton", true);
        hideSearchBar = p.getBoolean("hideSearchBar", false);
        showDownloadBadge = p.getBoolean("showDownloadBadge", true);
        tabViewMode = p.getInt("tabViewMode", 0);
        tabIndicatorStroke = p.getBoolean("tabIndicatorStroke", false);
        hideUnreadCount = p.getBoolean("hideUnreadCount", false);
        foldersAtBottom = p.getBoolean("foldersAtBottom", false);
        folderViewMode = p.getInt("folderViewMode", 2);
        folderIndicatorStroke = p.getBoolean("folderIndicatorStroke", false);
        folderHideUnread = p.getBoolean("folderHideUnread", false);
        hideAllChatsTab = p.getBoolean("hideAllChatsTab", false);
        openArchiveOnPullDown = p.getBoolean("openArchiveOnPullDown", false);
        hideNewsTab = p.getBoolean("hideNewsTab", false);
        hideContactsTab = p.getBoolean("hideContactsTab", false);
        hideCallsTab = p.getBoolean("hideCallsTab", false);
        hideSettingsTab = p.getBoolean("hideSettingsTab", false);
        hideProfileTab = p.getBoolean("hideProfileTab", false);
        drawerShowGroups = p.getBoolean("drawerShowGroups", true);
        drawerShowContacts = p.getBoolean("drawerShowContacts", true);
        drawerShowCalls = p.getBoolean("drawerShowCalls", true);
        drawerShowSaved = p.getBoolean("drawerShowSaved", true);
        menuShowDayNight = p.getBoolean("menuShowDayNight", true);
        menuShowPixelGram = p.getBoolean("menuShowPixelGram", true);
        menuShowGhost = p.getBoolean("menuShowGhost", true);
        menuShowProxy = p.getBoolean("menuShowProxy", true);
        chatMenuShowMute = p.getBoolean("chatMenuShowMute", true);
        chatMenuShowCall = p.getBoolean("chatMenuShowCall", true);
        chatMenuShowSearch = p.getBoolean("chatMenuShowSearch", true);
        chatMenuShowDeleted = p.getBoolean("chatMenuShowDeleted", true);
        chatMenuShowExport = p.getBoolean("chatMenuShowExport", true);
        chatMenuShowLock = p.getBoolean("chatMenuShowLock", true);
        chatMenuShowTranslate = p.getBoolean("chatMenuShowTranslate", true);
        chatMenuShowColors = p.getBoolean("chatMenuShowColors", true);
        chatMenuShowClearHistory = p.getBoolean("chatMenuShowClearHistory", true);
        chatMenuShowDelete = p.getBoolean("chatMenuShowDelete", true);
        monochromeUiIcons = p.getBoolean("monochromeUiIcons", false);
        ghostHeaderIcon = p.getBoolean("ghostHeaderIcon_v2", true);
        ghostListMode = Math.max(0, Math.min(1, p.getInt("ghostListMode", 0)));
        confirmCalls = p.getBoolean("confirmCalls", false);
        spyAutoCleanDays = Math.max(0, p.getInt("spyAutoCleanDays", 0));
        spyAutoCleanMask = p.getInt("spyAutoCleanMask", 15);
        localPremium = p.getBoolean("localPremium", false);
        hideBubbleTail = p.getBoolean("hideBubbleTail", false);
        showOnlineStatusInDialogs = p.getBoolean("showOnlineStatusInDialogs", false);
        timeWithSeconds = p.getBoolean("timeWithSeconds", false);
        doubleTapInAction = Math.max(0, Math.min(5, p.getInt("doubleTapInAction", 0)));
        doubleTapOutAction = Math.max(0, Math.min(6, p.getInt("doubleTapOutAction", 0)));
        selBarLeftAction = Math.max(0, Math.min(6, p.getInt("selBarLeftAction", 0)));
        selBarRightAction = Math.max(0, Math.min(6, p.getInt("selBarRightAction", 1)));
        ctxReplyAction = Math.max(0, Math.min(3, p.getInt("ctxReplyAction", 0)));
        ctxForwardAction = Math.max(0, Math.min(3, p.getInt("ctxForwardAction", 1)));
        alwaysSendHdPhotos = p.getBoolean("alwaysSendHdPhotos", false);
        autoRevealSpoilers = p.getBoolean("autoRevealSpoilers", false);
        unlimitedPinnedChats = p.getBoolean("unlimitedPinnedChats", true);
        dmStreaksEnabled = p.getBoolean("dmStreaksEnabled", true);
        loadLocalPinnedDialogsFromPrefs(p);
        pixelgramBadgeEnabled = p.getBoolean("pixelgramBadgeEnabled", true);
        pixelgramBadgeStyle = p.getString("pixelgramBadgeStyle", "cherry");
        profileBannerType = p.getString("profileBannerType", "none");
        profileBannerColor = p.getInt("profileBannerColor", 0xFF98264E);
        profileBannerColor2 = p.getInt("profileBannerColor2", 0xFF3E0019);
        profileBannerPattern = p.getString("profileBannerPattern", "grid");
        profileBannerLocalPath = p.getString("profileBannerLocalPath", "");
        profileBannerUpdatedAt = p.getLong("profileBannerUpdatedAt", 0L);
        firebaseRefreshToken = p.getString("firebaseRefreshToken", "");
        firebaseUid = p.getString("firebaseUid", "");
        if (!p.getBoolean("boostNetworkSpeedDefault_v1", false)) {
            boostNetworkSpeed = true;
            p.edit()
                    .putBoolean("boostNetworkSpeed", true)
                    .putBoolean("boostNetworkSpeedDefault_v1", true)
                    .apply();
        } else {
            boostNetworkSpeed = p.getBoolean("boostNetworkSpeed", true);
        }
        cameraAdvanced = p.getBoolean("cameraAdvanced", false);
        cameraSeamlessSwitch = p.getBoolean("cameraSeamlessSwitch", true);
        cameraExtendedFps = p.getBoolean("cameraExtendedFps", true);
        cameraStabilization = p.getBoolean("cameraStabilization", true);
        cameraRoundDefault = p.getInt("cameraRoundDefault", 0);
        cameraInAttachBar = p.getBoolean("cameraInAttachBar", false);
        cameraRememberLast = p.getBoolean("cameraRememberLast", false);
        if (cameraRememberLast) {
            cameraRoundDefault = 2;
        } else if (cameraRoundDefault == 2) {
            cameraRememberLast = true;
        } else if (cameraRoundDefault < 0 || cameraRoundDefault > 3) {
            cameraRoundDefault = 0;
        }
        spyExcludedChats.clear();
        for (String s : p.getStringSet("spyExcludedChats", new HashSet<>())) {
            try { spyExcludedChats.add(Long.parseLong(s)); } catch (Throwable ignored) {}
        }
        ghostExcludedChats.clear();
        for (String s : p.getStringSet("ghostExcludedChats", new HashSet<>())) {
            try { ghostExcludedChats.add(Long.parseLong(s)); } catch (Throwable ignored) {}
        }

        customPresetIndex = Math.max(0, Math.min(CUSTOM_PRESET_COUNT - 1, p.getInt("customPresetIndex", 0)));
        if (p.getBoolean("customPresetsInit_v1", false)) {
            for (int i = 0; i < CUSTOM_PRESET_COUNT; i++) {
                loadCustomPresetFromPrefs(p, "custom_p" + i + "_", customPresets[i], createDefaultCustomPreset(i));
            }
            applyCustomPresetToLive(customPresets[customPresetIndex]);
        } else {
            for (int i = 0; i < CUSTOM_PRESET_COUNT; i++) {
                customPresets[i] = createDefaultCustomPreset(i);
            }
            // Keep all existing user customizations inside preset 0 ("Свой")
            captureLiveToCustomPreset(customPresets[0]);
            SharedPreferences.Editor mig = p.edit()
                    .putBoolean("customPresetsInit_v1", true)
                    .putInt("customPresetIndex", 0);
            for (int i = 0; i < CUSTOM_PRESET_COUNT; i++) {
                writeCustomPresetToPrefs(mig, "custom_p" + i + "_", customPresets[i]);
            }
            mig.apply();
            customPresetIndex = 0;
        }
    }

    public static synchronized void save() {
        save(true);
    }

    public static synchronized void save(boolean syncActivePreset) {
        if (ApplicationLoader.applicationContext == null) {
            return;
        }
        captureLiveToProfile(activeProfile());
        if (syncActivePreset && customPresetIndex >= 0 && customPresetIndex < CUSTOM_PRESET_COUNT && customPresets[customPresetIndex] != null) {
            captureLiveToCustomPreset(customPresets[customPresetIndex]);
        }
        SharedPreferences.Editor ed = prefs().edit()
                .putBoolean("styleProfilesInit_v1", true)
                .putBoolean("customPresetsInit_v1", true)
                .putInt("customPresetIndex", customPresetIndex)
                .putBoolean("wsProxyEnabled", wsProxyEnabled)
                .putInt("wsProxyPort", wsProxyPort)
                .putString("wsProxySecret", wsProxySecret)
                .putBoolean("wsProxyDisableTls", wsProxyDisableTls)
                .putBoolean("wsProxyAutoDisableOnVpn", wsProxyAutoDisableOnVpn)
                .putBoolean("proxyPausedByVpn", proxyPausedByVpn)
                .putBoolean("wsProxyPreferKws", wsProxyPreferKws)
                .putString("wsProxyCustomDomain", wsProxyCustomDomain != null ? wsProxyCustomDomain : "")
                .putInt("wsProxyConnectTimeoutMs", wsProxyConnectTimeoutMs)
                .putBoolean("linkGuardEnabled", linkGuardEnabled)
                .putBoolean("linkGuardCleanOnOpen", linkGuardCleanOnOpen)
                .putBoolean("linkGuardCleanOutgoing", linkGuardCleanOutgoing)
                .putBoolean("linkGuardAggressive", linkGuardAggressive)
                .putBoolean("linkGuardExpandShort", linkGuardExpandShort)
                .putBoolean("linkGuardCheckAge", linkGuardCheckAge)
                .putInt("linkGuardShowMode", linkGuardShowMode)
                .putBoolean("linkGuardUseDatabase", linkGuardUseDatabase)
                .putBoolean("forceInAppBrowser", forceInAppBrowser)
                .putBoolean("browserBlockDangerousRedirects", browserBlockDangerousRedirects)
                .putBoolean("fileShieldEnabled", fileShieldEnabled)
                .putBoolean("antiScamBannerEnabled", antiScamBannerEnabled)
                .putBoolean("gidScamBaseEnabled", gidScamBaseEnabled)
                .putBoolean("extraScamBasesEnabled", extraScamBasesEnabled)
                .putStringSet("linkGuardWhitelist", new HashSet<>(linkGuardWhitelist))
                .putLong("linkGuardStatsCleaned", linkGuardStatsCleaned)
                .putLong("linkGuardStatsWarned", linkGuardStatsWarned)
                .putString("linkGuardDbBuilt", linkGuardDbBuilt)
                .putInt("linkGuardDbEntries", linkGuardDbEntries)
                .putBoolean("ghostMode", ghostMode)
                .putBoolean("dontReadMessages", dontReadMessages)
                .putBoolean("dontReadStories", dontReadStories)
                .putBoolean("askGhostOnStoryView", askGhostOnStoryView)
                .putBoolean("dontSendOnline", dontSendOnline)
                .putBoolean("dontSendTyping", dontSendTyping)
                .putBoolean("markReadAfterAction", markReadAfterAction)
                .putBoolean("antiDelete", antiDelete)
                .putInt("antiDeleteMark", antiDeleteMark)
                .putString("antiDeleteCustomMark", antiDeleteCustomMark)
                .putInt("antiDeleteMarkColor", antiDeleteMarkColor)
                .putBoolean("bypassForwardProtection", bypassForwardProtection)
                .putBoolean("saveMessageRevisions", saveMessageRevisions)
                .putBoolean("saveSecretMedia", saveSecretMedia)
                .putBoolean("saveSecretChats", saveSecretChats)
                .putBoolean("keepSecretMediaOnExpire", keepSecretMediaOnExpire)
                .putBoolean("allowSecretScreenshots", allowSecretScreenshots)
                .putBoolean("saveReadHistoryTime", saveReadHistoryTime)
                .putBoolean("saveLastSeenHistory", saveLastSeenHistory)
                .putBoolean("showPeerId", showPeerId)
                .putBoolean("disableAds", disableAds)
                .putBoolean("freeLocalTranscription", freeLocalTranscription)
                .putBoolean("confirmStickers", confirmStickers)
                .putBoolean("confirmVoice", confirmVoice)
                .putBoolean("confirmRound", confirmRound)
                .putBoolean("fullMaterialDesign", fullMaterialDesign)
                .putBoolean("materialSettings", materialSettings)
                .putBoolean("materialChatList", materialChatList)
                .putBoolean("materialChats", materialChats)
                .putBoolean("materialProfile", materialProfile)
                .putBoolean("materialFolders", materialFolders)
                .putBoolean("materialControls", materialControls)
                .putBoolean("materialMedia", materialMedia)
                .putBoolean("classicTelegramSettings", classicTelegramSettings)
                .putInt("uiInterfaceStyle", uiInterfaceStyle)
                .putBoolean("liquidGlassEnabled", liquidGlassEnabled)
                .putInt("pixelHapticMode", pixelHapticMode)
                .putBoolean("pixelRecordHaptics", pixelRecordHaptics)
                .putBoolean("pixelSoundsEnabled", pixelSoundsEnabled)
                .putBoolean("pixelSwipeCancelSound", pixelSwipeCancelSound)
                .putInt("pixelSoundVolume", pixelSoundVolume)
                .putBoolean("pixelMotionEnabled", pixelMotionEnabled)
                .putInt("pixelMotionSpeed", pixelMotionSpeed)
                .putBoolean("scrollMotionBlurEnabled", scrollMotionBlurEnabled)
                .putInt("scrollMotionBlurRadiusPx", scrollMotionBlurRadiusPx)
                .putBoolean("animSlidingPill", animSlidingPill)
                .putBoolean("animSpringMessages", animSpringMessages)
                .putBoolean("animReactionBounce", animReactionBounce)
                .putBoolean("animSoftReveal", animSoftReveal)
                .putBoolean("animSpringPageDown", animSpringPageDown)
                .putBoolean("customCameraEnabled", customCameraEnabled)
                .putBoolean("roundKeepZoom", roundKeepZoom)
                .putBoolean("uiThemedIcon", uiThemedIcon)
                .putBoolean("chatSnowfall", chatSnowfall)
                .putInt("chatBgMode", chatBgMode)
                .putString("chatBgImagePath", chatBgImagePath != null ? chatBgImagePath : "")
                .putBoolean("dontRoundNumbers", dontRoundNumbers)
                .putInt("downloadPathMode", downloadPathMode)
                .putInt("mapProvider", mapProvider)
                .putBoolean("centerActionBarTitle", centerActionBarTitle)
                .putInt("dialogsHeaderTitleMode", dialogsHeaderTitleMode)
                .putString("dialogsHeaderCustomTitle", dialogsHeaderCustomTitle != null ? dialogsHeaderCustomTitle : "")
                .putBoolean("hideFloatingButton", hideFloatingButton)
                .putBoolean("hideSearchBar", hideSearchBar)
                .putBoolean("showDownloadBadge", showDownloadBadge)
                .putInt("tabViewMode", tabViewMode)
                .putBoolean("tabIndicatorStroke", tabIndicatorStroke)
                .putBoolean("hideUnreadCount", hideUnreadCount)
                .putBoolean("foldersAtBottom", foldersAtBottom)
                .putInt("folderViewMode", folderViewMode)
                .putBoolean("folderIndicatorStroke", folderIndicatorStroke)
                .putBoolean("folderHideUnread", folderHideUnread)
                .putBoolean("hideAllChatsTab", hideAllChatsTab)
                .putBoolean("openArchiveOnPullDown", openArchiveOnPullDown)
                .putBoolean("hideNewsTab", hideNewsTab)
                .putBoolean("hideContactsTab", hideContactsTab)
                .putBoolean("hideCallsTab", hideCallsTab)
                .putBoolean("hideSettingsTab", hideSettingsTab)
                .putBoolean("hideProfileTab", hideProfileTab)
                .putBoolean("drawerShowGroups", drawerShowGroups)
                .putBoolean("drawerShowContacts", drawerShowContacts)
                .putBoolean("drawerShowCalls", drawerShowCalls)
                .putBoolean("drawerShowSaved", drawerShowSaved)
                .putBoolean("menuShowDayNight", menuShowDayNight)
                .putBoolean("menuShowPixelGram", menuShowPixelGram)
                .putBoolean("menuShowGhost", menuShowGhost)
                .putBoolean("menuShowProxy", menuShowProxy)
                .putBoolean("chatMenuShowMute", chatMenuShowMute)
                .putBoolean("chatMenuShowCall", chatMenuShowCall)
                .putBoolean("chatMenuShowSearch", chatMenuShowSearch)
                .putBoolean("chatMenuShowDeleted", chatMenuShowDeleted)
                .putBoolean("chatMenuShowExport", chatMenuShowExport)
                .putBoolean("chatMenuShowLock", chatMenuShowLock)
                .putBoolean("chatMenuShowTranslate", chatMenuShowTranslate)
                .putBoolean("chatMenuShowColors", chatMenuShowColors)
                .putBoolean("chatMenuShowClearHistory", chatMenuShowClearHistory)
                .putBoolean("chatMenuShowDelete", chatMenuShowDelete)
                .putBoolean("monochromeUiIcons", monochromeUiIcons)
                .putBoolean("ghostHeaderIcon_v2", ghostHeaderIcon)
                .putInt("ghostListMode", ghostListMode)
                .putBoolean("confirmCalls", confirmCalls)
                .putInt("spyAutoCleanDays", spyAutoCleanDays)
                .putInt("spyAutoCleanMask", spyAutoCleanMask)
                .putBoolean("localPremium", localPremium)
                .putBoolean("hideBubbleTail", hideBubbleTail)
                .putBoolean("showOnlineStatusInDialogs", showOnlineStatusInDialogs)
                .putBoolean("timeWithSeconds", timeWithSeconds)
                .putInt("doubleTapInAction", doubleTapInAction)
                .putInt("doubleTapOutAction", doubleTapOutAction)
                .putInt("selBarLeftAction", selBarLeftAction)
                .putInt("selBarRightAction", selBarRightAction)
                .putInt("ctxReplyAction", ctxReplyAction)
                .putInt("ctxForwardAction", ctxForwardAction)
                .putBoolean("alwaysSendHdPhotos", alwaysSendHdPhotos)
                .putBoolean("autoRevealSpoilers", autoRevealSpoilers)
                .putBoolean("unlimitedPinnedChats", unlimitedPinnedChats)
                .putBoolean("dmStreaksEnabled", dmStreaksEnabled)
                .putBoolean("pixelgramBadgeEnabled", pixelgramBadgeEnabled)
                .putString("pixelgramBadgeStyle", pixelgramBadgeStyle)
                .putString("profileBannerType", profileBannerType)
                .putInt("profileBannerColor", profileBannerColor)
                .putInt("profileBannerColor2", profileBannerColor2)
                .putString("profileBannerPattern", profileBannerPattern)
                .putString("profileBannerLocalPath", profileBannerLocalPath)
                .putLong("profileBannerUpdatedAt", profileBannerUpdatedAt)
                .putString("firebaseRefreshToken", firebaseRefreshToken)
                .putString("firebaseUid", firebaseUid)
                .putBoolean("boostNetworkSpeed", boostNetworkSpeed)
                .putBoolean("cameraAdvanced", cameraAdvanced)
                .putBoolean("cameraSeamlessSwitch", cameraSeamlessSwitch)
                .putBoolean("cameraExtendedFps", cameraExtendedFps)
                .putBoolean("cameraStabilization", cameraStabilization)
                .putInt("cameraRoundDefault", cameraRoundDefault)
                .putBoolean("cameraInAttachBar", cameraInAttachBar)
                .putBoolean("cameraRememberLast", cameraRememberLast);
        Set<String> spyEx = new HashSet<>();
        for (Long id : spyExcludedChats) spyEx.add(String.valueOf(id));
        Set<String> ghostEx = new HashSet<>();
        for (Long id : ghostExcludedChats) ghostEx.add(String.valueOf(id));
        ed.putStringSet("spyExcludedChats", spyEx);
        ed.putStringSet("ghostExcludedChats", ghostEx);
        writeProfileToPrefs(ed, "", activeProfile());
        writeProfileToPrefs(ed, "pixel_", pixelProfile);
        writeProfileToPrefs(ed, "yg_", yougramProfile);
        for (int i = 0; i < CUSTOM_PRESET_COUNT; i++) {
            writeCustomPresetToPrefs(ed, "custom_p" + i + "_", customPresets[i]);
        }
        ed.apply();
    }

    public static synchronized void setMasterGhostMode(boolean enabled) {
        load();
        ghostMode = enabled;
        dontReadMessages = enabled;
        dontReadStories = enabled;
        dontSendOnline = enabled;
        dontSendTyping = enabled;
        save();
        for (int a = 0; a < org.telegram.messenger.UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (!org.telegram.messenger.UserConfig.getInstance(a).isClientActivated()) continue;
            if (enabled) {
                org.pixelgram.ghost.GhostHelper.enforceOfflineIfEnabled(a);
            } else {
                org.pixelgram.ghost.GhostHelper.restoreOnlineIfDisabled(a);
            }
        }
    }

    public static int activeGhostCount() {
        load();
        int c = 0;
        if (dontReadMessages) c++;
        if (dontReadStories) c++;
        if (dontSendOnline) c++;
        if (dontSendTyping) c++;
        return c;
    }

    public static synchronized String ensureSecret() {
        load();
        if (wsProxySecret == null || !wsProxySecret.matches("^[0-9a-fA-F]{32}$")
                || "00000000000000000000000000000001".equals(wsProxySecret)
                || "00000000000000000000000000000000".equals(wsProxySecret)) {
            wsProxySecret = generateRandomSecret();
            save();
        }
        return wsProxySecret;
    }

    public static String generateRandomSecret() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        StringBuilder sb = new StringBuilder(32);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b & 0xFF));
        }
        return sb.toString();
    }

    public static synchronized void resetToDefaults() {
        if (ApplicationLoader.applicationContext != null) {
            prefs().edit().clear().apply();
        }
        loaded = false;
        wsProxyEnabled = true;
        wsProxyPort = 10808;
        wsProxySecret = generateRandomSecret();
        wsProxyDisableTls = true;
        wsProxyAutoDisableOnVpn = true;
        proxyPausedByVpn = false;
        wsProxyPreferKws = false;
        wsProxyCustomDomain = "";
        wsProxyConnectTimeoutMs = 6000;

        linkGuardEnabled = true;
        linkGuardCleanOnOpen = true;
        linkGuardCleanOutgoing = false;
        linkGuardAggressive = false;
        linkGuardExpandShort = true;
        linkGuardCheckAge = false;
        linkGuardShowMode = 0;
        linkGuardUseDatabase = true;
        forceInAppBrowser = true;
        browserBlockDangerousRedirects = true;
        fileShieldEnabled = true;
        antiScamBannerEnabled = true;
        gidScamBaseEnabled = true;
        extraScamBasesEnabled = true;

        ghostMode = false;
        dontReadMessages = false;
        dontReadStories = false;
        askGhostOnStoryView = true;
        dontSendOnline = false;
        dontSendTyping = false;
        markReadAfterAction = false;

        antiDelete = true;
        antiDeleteMark = 0;
        antiDeleteCustomMark = "удалено";
        antiDeleteMarkColor = 0;
        linkGuardDbBuilt = "";
        linkGuardDbEntries = 0;
        bypassForwardProtection = true;
        saveMessageRevisions = true;
        saveSecretMedia = true;
        saveSecretChats = true;
        keepSecretMediaOnExpire = true;
        allowSecretScreenshots = false;
        saveReadHistoryTime = true;
        saveLastSeenHistory = true;
        showPeerId = true;
        disableAds = true;
        freeLocalTranscription = true;
        confirmStickers = false;
        confirmVoice = false;
        confirmRound = false;

        StyleProfile defPixel = createDefaultProfile(0);
        StyleProfile defYougram = createDefaultProfile(1);
        copyProfile(defPixel, pixelProfile);
        copyProfile(defYougram, yougramProfile);

        applyFullMaterialPreset(false);
        classicTelegramSettings = true;
        chatSnowfall = false;
        chatBgMode = 0;
        chatBgImagePath = "";
        uiThemedIcon = false;
        customCameraEnabled = true;
        uiInterfaceStyle = 0;
        liquidGlassEnabled = false;
        applyProfileToLive(pixelProfile);
        org.telegram.messenger.SharedConfig.bubbleRadius = pixelProfile.bubbleRadius;
        if (ApplicationLoader.applicationContext != null) {
            org.telegram.messenger.MessagesController.getGlobalMainSettings()
                    .edit().putInt("bubbleRadius", pixelProfile.bubbleRadius).apply();
        }
        pixelHapticMode = 0;
        pixelRecordHaptics = true;
        pixelSoundsEnabled = true;
        pixelSwipeCancelSound = false;
        pixelSoundVolume = 75;
        pixelMotionEnabled = true;
        pixelMotionSpeed = 100;
        scrollMotionBlurEnabled = false;
        scrollMotionBlurRadiusPx = 8;
        animSlidingPill = true;
        animSpringMessages = true;
        animReactionBounce = true;
        animSoftReveal = true;
        animSpringPageDown = true;

        linkGuardWhitelist.clear();
        linkGuardStatsCleaned = 0L;
        linkGuardStatsWarned = 0L;
        roundKeepZoom = true;
        dontRoundNumbers = false;
        downloadPathMode = 0;
        mapProvider = 0;
        centerActionBarTitle = false;
        dialogsHeaderTitleMode = 0;
        dialogsHeaderCustomTitle = "";
        hideFloatingButton = true;
        hideSearchBar = false;
        showDownloadBadge = true;
        tabViewMode = 0;
        tabIndicatorStroke = false;
        hideUnreadCount = false;
        foldersAtBottom = false;
        folderViewMode = 2;
        folderIndicatorStroke = false;
        folderHideUnread = false;
        hideAllChatsTab = false;
        openArchiveOnPullDown = false;
        hideNewsTab = false;
        hideContactsTab = false;
        hideCallsTab = false;
        hideSettingsTab = false;
        hideProfileTab = false;
        drawerShowGroups = true;
        drawerShowContacts = true;
        drawerShowCalls = true;
        drawerShowSaved = true;
        menuShowDayNight = true;
        menuShowPixelGram = true;
        menuShowGhost = true;
        menuShowProxy = true;
        chatMenuShowMute = true;
        chatMenuShowCall = true;
        chatMenuShowSearch = true;
        chatMenuShowDeleted = true;
        chatMenuShowExport = true;
        chatMenuShowLock = true;
        chatMenuShowTranslate = true;
        chatMenuShowColors = true;
        chatMenuShowClearHistory = true;
        chatMenuShowDelete = true;
        monochromeUiIcons = false;
        ghostHeaderIcon = true;
        ghostListMode = 0;
        confirmCalls = false;
        spyAutoCleanDays = 0;
        spyAutoCleanMask = 15;
        localPremium = false;
        hideBubbleTail = false;
        showOnlineStatusInDialogs = false;
        timeWithSeconds = false;
        doubleTapInAction = 0;
        doubleTapOutAction = 0;
        selBarLeftAction = 0;
        selBarRightAction = 1;
        ctxReplyAction = 0;
        ctxForwardAction = 1;
        alwaysSendHdPhotos = false;
        autoRevealSpoilers = false;
        unlimitedPinnedChats = true;
        dmStreaksEnabled = true;
        boostNetworkSpeed = true;
        cameraAdvanced = false;
        cameraSeamlessSwitch = true;
        cameraExtendedFps = true;
        cameraStabilization = true;
        cameraRoundDefault = 0;
        cameraInAttachBar = false;
        cameraRememberLast = false;
        spyExcludedChats.clear();
        ghostExcludedChats.clear();

        customPresetIndex = 0;
        for (int i = 0; i < CUSTOM_PRESET_COUNT; i++) {
            customPresets[i] = createDefaultCustomPreset(i);
        }
        captureLiveToCustomPreset(customPresets[0]);

        loaded = true;
        save();
    }

    private static void copyProfile(StyleProfile src, StyleProfile dst) {
        dst.m3Enabled = src.m3Enabled;
        dst.m3UseSystemAccent = src.m3UseSystemAccent;
        dst.m3SeedColor = src.m3SeedColor;
        dst.m3Variant = src.m3Variant;
        dst.m3ContrastLevel = src.m3ContrastLevel;
        dst.uiTransparency = src.uiTransparency;
        dst.avatarShape = src.avatarShape;
        dst.avatarCornerRadius = src.avatarCornerRadius;
        dst.bubbleRadius = src.bubbleRadius;
        dst.uiCardRadiusDp = src.uiCardRadiusDp;
        dst.uiCardMarginDp = src.uiCardMarginDp;
        dst.uiCardGapDp = src.uiCardGapDp;
        dst.uiCompactRows = src.uiCompactRows;
        dst.uiLargePixelHeader = src.uiLargePixelHeader;
        dst.yougramChatGrid = src.yougramChatGrid;
        dst.yougramSnowfall = src.yougramSnowfall;
        dst.snowEverywhere = src.snowEverywhere;
        dst.customColorPrimary = src.customColorPrimary;
        dst.customColorActionBarBg = src.customColorActionBarBg;
        dst.customColorActionBarFg = src.customColorActionBarFg;
        dst.customColorCardBg = src.customColorCardBg;
        dst.customColorOutBubble = src.customColorOutBubble;
        dst.customColorOutBubbleText = src.customColorOutBubbleText;
        dst.customColorInBubble = src.customColorInBubble;
        dst.customColorComposerBg = src.customColorComposerBg;
        dst.customColorComposerBtn = src.customColorComposerBtn;
        dst.customColorBadge = src.customColorBadge;
    }

    public static String exportConfigJson() {
        load();
        try {
            JSONObject root = new JSONObject();
            root.put("format", "pixelgram-config");
            root.put("version", 2);
            root.put("exportedAt", System.currentTimeMillis());

            JSONObject proxy = new JSONObject();
            proxy.put("wsProxyEnabled", wsProxyEnabled);
            proxy.put("wsProxyPort", wsProxyPort);
            proxy.put("wsProxyDisableTls", wsProxyDisableTls);
            proxy.put("wsProxyAutoDisableOnVpn", wsProxyAutoDisableOnVpn);
            proxy.put("wsProxyPreferKws", wsProxyPreferKws);
            proxy.put("wsProxyCustomDomain", wsProxyCustomDomain != null ? wsProxyCustomDomain : "");
            proxy.put("wsProxyConnectTimeoutMs", wsProxyConnectTimeoutMs);
            root.put("proxy", proxy);

            JSONObject ghost = new JSONObject();
            ghost.put("ghostMode", ghostMode);
            ghost.put("dontReadMessages", dontReadMessages);
            ghost.put("dontReadStories", dontReadStories);
            ghost.put("askGhostOnStoryView", askGhostOnStoryView);
            ghost.put("dontSendOnline", dontSendOnline);
            ghost.put("dontSendTyping", dontSendTyping);
            ghost.put("markReadAfterAction", markReadAfterAction);
            ghost.put("confirmStickers", confirmStickers);
            ghost.put("confirmVoice", confirmVoice);
            ghost.put("confirmRound", confirmRound);
            ghost.put("ghostListMode", ghostListMode);
            root.put("ghost", ghost);

            JSONObject spy = new JSONObject();
            spy.put("antiDelete", antiDelete);
            spy.put("antiDeleteMark", antiDeleteMark);
            spy.put("antiDeleteCustomMark", antiDeleteCustomMark != null ? antiDeleteCustomMark : "удалено");
            spy.put("antiDeleteMarkColor", antiDeleteMarkColor);
            spy.put("bypassForwardProtection", bypassForwardProtection);
            spy.put("saveMessageRevisions", saveMessageRevisions);
            spy.put("saveSecretMedia", saveSecretMedia);
            spy.put("saveSecretChats", saveSecretChats);
            spy.put("keepSecretMediaOnExpire", keepSecretMediaOnExpire);
            spy.put("allowSecretScreenshots", allowSecretScreenshots);
            spy.put("saveReadHistoryTime", saveReadHistoryTime);
            spy.put("saveLastSeenHistory", saveLastSeenHistory);
            spy.put("showPeerId", showPeerId);
            spy.put("disableAds", disableAds);
            spy.put("freeLocalTranscription", freeLocalTranscription);
            root.put("spy", spy);

            JSONObject linkGuard = new JSONObject();
            linkGuard.put("enabled", linkGuardEnabled);
            linkGuard.put("cleanOnOpen", linkGuardCleanOnOpen);
            linkGuard.put("cleanOutgoing", linkGuardCleanOutgoing);
            linkGuard.put("aggressive", linkGuardAggressive);
            linkGuard.put("expandShort", linkGuardExpandShort);
            linkGuard.put("checkAge", linkGuardCheckAge);
            linkGuard.put("showMode", linkGuardShowMode);
            linkGuard.put("useDatabase", linkGuardUseDatabase);
            linkGuard.put("forceInAppBrowser", forceInAppBrowser);
            linkGuard.put("browserBlockDangerousRedirects", browserBlockDangerousRedirects);
            linkGuard.put("fileShieldEnabled", fileShieldEnabled);
            linkGuard.put("antiScamBannerEnabled", antiScamBannerEnabled);
            linkGuard.put("gidScamBaseEnabled", gidScamBaseEnabled);
            linkGuard.put("extraScamBasesEnabled", extraScamBasesEnabled);
            JSONArray wl = new JSONArray();
            for (String s : linkGuardWhitelist) {
                wl.put(s);
            }
            linkGuard.put("whitelist", wl);
            root.put("linkGuard", linkGuard);

            JSONObject visual = new JSONObject();
            visual.put("classicTelegramSettings", classicTelegramSettings);
            visual.put("fullMaterialDesign", fullMaterialDesign);
            visual.put("materialSettings", materialSettings);
            visual.put("materialChatList", materialChatList);
            visual.put("materialChats", materialChats);
            visual.put("materialProfile", materialProfile);
            visual.put("materialFolders", materialFolders);
            visual.put("materialControls", materialControls);
            visual.put("materialMedia", materialMedia);
            visual.put("uiInterfaceStyle", uiInterfaceStyle);
            visual.put("liquidGlassEnabled", liquidGlassEnabled);
            visual.put("m3Enabled", m3Enabled);
            visual.put("m3UseSystemAccent", m3UseSystemAccent);
            visual.put("m3SeedColor", String.format("#%06X", m3SeedColor & 0xFFFFFF));
            visual.put("m3Variant", m3Variant);
            visual.put("m3ContrastLevel", m3ContrastLevel);
            visual.put("uiTransparency", uiTransparency);
            visual.put("avatarShape", avatarShape);
            visual.put("avatarCornerRadius", avatarCornerRadius);
            visual.put("uiCardRadiusDp", uiCardRadiusDp);
            visual.put("uiCardMarginDp", uiCardMarginDp);
            visual.put("uiCardGapDp", uiCardGapDp);
            visual.put("uiCompactRows", uiCompactRows);
            visual.put("uiLargePixelHeader", uiLargePixelHeader);
            visual.put("yougramChatGrid", yougramChatGrid);
            visual.put("yougramSnowfall", yougramSnowfall);
            visual.put("snowEverywhere", snowEverywhere);
            visual.put("chatSnowfall", chatSnowfall);
            visual.put("chatBgMode", chatBgMode);
            visual.put("pixelHapticMode", pixelHapticMode);
            visual.put("pixelRecordHaptics", pixelRecordHaptics);
            visual.put("pixelSoundsEnabled", pixelSoundsEnabled);
            visual.put("pixelSwipeCancelSound", pixelSwipeCancelSound);
            visual.put("pixelSoundVolume", pixelSoundVolume);
            visual.put("pixelMotionEnabled", pixelMotionEnabled);
            visual.put("pixelMotionSpeed", pixelMotionSpeed);
            visual.put("scrollMotionBlurEnabled", scrollMotionBlurEnabled);
            visual.put("scrollMotionBlurRadiusPx", scrollMotionBlurRadiusPx);
            visual.put("animSlidingPill", animSlidingPill);
            visual.put("animSpringMessages", animSpringMessages);
            visual.put("animReactionBounce", animReactionBounce);
            visual.put("animSoftReveal", animSoftReveal);
            visual.put("animSpringPageDown", animSpringPageDown);
            visual.put("customColorPrimary", customColorPrimary);
            visual.put("customColorActionBarBg", customColorActionBarBg);
            visual.put("customColorActionBarFg", customColorActionBarFg);
            visual.put("customColorCardBg", customColorCardBg);
            visual.put("customColorOutBubble", customColorOutBubble);
            visual.put("customColorOutBubbleText", customColorOutBubbleText);
            visual.put("customColorInBubble", customColorInBubble);
            visual.put("customColorComposerBg", customColorComposerBg);
            visual.put("customColorComposerBtn", customColorComposerBtn);
            visual.put("customColorBadge", customColorBadge);
            visual.put("monochromeUiIcons", monochromeUiIcons);
            visual.put("hideNewsTab", hideNewsTab);
            visual.put("hideContactsTab", hideContactsTab);
            visual.put("hideCallsTab", hideCallsTab);
            visual.put("hideSettingsTab", hideSettingsTab);
            visual.put("hideProfileTab", hideProfileTab);
            visual.put("menuShowDayNight", menuShowDayNight);
            visual.put("menuShowPixelGram", menuShowPixelGram);
            visual.put("menuShowGhost", menuShowGhost);
            visual.put("menuShowProxy", menuShowProxy);
            visual.put("chatMenuShowMute", chatMenuShowMute);
            visual.put("chatMenuShowCall", chatMenuShowCall);
            visual.put("chatMenuShowSearch", chatMenuShowSearch);
            visual.put("chatMenuShowDeleted", chatMenuShowDeleted);
            visual.put("chatMenuShowExport", chatMenuShowExport);
            visual.put("chatMenuShowLock", chatMenuShowLock);
            visual.put("chatMenuShowTranslate", chatMenuShowTranslate);
            visual.put("chatMenuShowColors", chatMenuShowColors);
            visual.put("chatMenuShowClearHistory", chatMenuShowClearHistory);
            visual.put("chatMenuShowDelete", chatMenuShowDelete);
            visual.put("drawerShowGroups", drawerShowGroups);
            visual.put("drawerShowContacts", drawerShowContacts);
            visual.put("drawerShowCalls", drawerShowCalls);
            visual.put("drawerShowSaved", drawerShowSaved);
            visual.put("ghostHeaderIcon", ghostHeaderIcon);
            visual.put("confirmCalls", confirmCalls);
            visual.put("spyAutoCleanDays", spyAutoCleanDays);
            visual.put("spyAutoCleanMask", spyAutoCleanMask);
            visual.put("folderViewMode", folderViewMode);
            visual.put("folderIndicatorStroke", folderIndicatorStroke);
            visual.put("folderHideUnread", folderHideUnread);
            visual.put("hideAllChatsTab", hideAllChatsTab);
            visual.put("customPresetIndex", customPresetIndex);
            visual.put("bubbleRadius", org.telegram.messenger.SharedConfig.bubbleRadius);
            visual.put("customCameraEnabled", customCameraEnabled);
            visual.put("roundKeepZoom", roundKeepZoom);
            visual.put("uiThemedIcon", uiThemedIcon);
            visual.put("dontRoundNumbers", dontRoundNumbers);
            visual.put("downloadPathMode", downloadPathMode);
            visual.put("mapProvider", mapProvider);
            visual.put("centerActionBarTitle", centerActionBarTitle);
            visual.put("dialogsHeaderTitleMode", dialogsHeaderTitleMode);
            visual.put("dialogsHeaderCustomTitle", dialogsHeaderCustomTitle != null ? dialogsHeaderCustomTitle : "");
            visual.put("hideFloatingButton", hideFloatingButton);
            visual.put("hideSearchBar", hideSearchBar);
            visual.put("showDownloadBadge", showDownloadBadge);
            visual.put("tabViewMode", tabViewMode);
            visual.put("tabIndicatorStroke", tabIndicatorStroke);
            visual.put("hideUnreadCount", hideUnreadCount);
            visual.put("foldersAtBottom", foldersAtBottom);
            visual.put("openArchiveOnPullDown", openArchiveOnPullDown);
            visual.put("localPremium", localPremium);
            visual.put("hideBubbleTail", hideBubbleTail);
            visual.put("showOnlineStatusInDialogs", showOnlineStatusInDialogs);
            visual.put("timeWithSeconds", timeWithSeconds);
            visual.put("doubleTapInAction", doubleTapInAction);
            visual.put("doubleTapOutAction", doubleTapOutAction);
            visual.put("selBarLeftAction", selBarLeftAction);
            visual.put("selBarRightAction", selBarRightAction);
            visual.put("ctxReplyAction", ctxReplyAction);
            visual.put("ctxForwardAction", ctxForwardAction);
            visual.put("alwaysSendHdPhotos", alwaysSendHdPhotos);
            visual.put("autoRevealSpoilers", autoRevealSpoilers);
            visual.put("unlimitedPinnedChats", unlimitedPinnedChats);
            visual.put("dmStreaksEnabled", dmStreaksEnabled);
            visual.put("boostNetworkSpeed", boostNetworkSpeed);
            visual.put("cameraAdvanced", cameraAdvanced);
            visual.put("cameraSeamlessSwitch", cameraSeamlessSwitch);
            visual.put("cameraExtendedFps", cameraExtendedFps);
            visual.put("cameraStabilization", cameraStabilization);
            visual.put("cameraRoundDefault", cameraRoundDefault);
            visual.put("cameraInAttachBar", cameraInAttachBar);
            visual.put("cameraRememberLast", cameraRememberLast);
            root.put("visual", visual);

            return root.toString(2);
        } catch (Throwable e) {
            return "{}";
        }
    }

    public static boolean isValidCustomDomain(String raw) {
        if (raw == null) return true;
        String s = raw.trim();
        if (s.isEmpty()) return true;
        if (s.length() > 253) return false;
        // Reject scheme, path, port, query, fragment, userinfo, whitespace
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == ':' || c == '/' || c == '\\' || c == '?' || c == '#' || c == '@' || c <= ' ' || c == '%') {
                return false;
            }
        }
        String check = s.replace("{dc}", "2").toLowerCase(java.util.Locale.US);
        if (check.contains("{") || check.contains("}")) return false;
        if (check.startsWith(".") || check.endsWith(".") || check.contains("..")) return false;
        if ("localhost".equals(check)
                || check.endsWith(".localhost")
                || check.endsWith(".local")
                || check.endsWith(".internal")
                || check.endsWith(".arpa")) {
            return false;
        }
        // Reject IPv4 literals (decimal, octal, hex, short-form like 127.1 or 0177.0.0.1)
        if (check.matches("^\\d{1,3}(\\.\\d{1,3}){3}$")
                || check.matches("^0x[0-9a-f]+$")
                || check.matches("^\\d+$")) {
            return false;
        }
        String[] labels = check.split("\\.");
        if (labels.length < 2) return false;
        if (labels[labels.length - 1].matches("^\\d+$")) return false;
        boolean allNumericOrHex = true;
        for (String label : labels) {
            if (label.isEmpty() || label.length() > 63) return false;
            if (!label.matches("^[a-z0-9](?:[a-z0-9-]*[a-z0-9])?$")) return false;
            if (label.matches("^0x[0-9a-f]+$")) return false;
            if (!label.matches("^\\d+$")) allNumericOrHex = false;
        }
        if (allNumericOrHex) return false;
        return true;
    }

    public static String normalizeWhitelistDomain(String raw) {
        if (raw == null) return null;
        String s = raw.trim().toLowerCase(java.util.Locale.US);
        if (s.startsWith("https://")) s = s.substring(8);
        else if (s.startsWith("http://")) s = s.substring(7);
        int slash = s.indexOf('/');
        if (slash > 0) s = s.substring(0, slash);
        int q = s.indexOf('?');
        if (q > 0) s = s.substring(0, q);
        int h = s.indexOf('#');
        if (h > 0) s = s.substring(0, h);
        while (s.endsWith(".")) s = s.substring(0, s.length() - 1);
        while (s.startsWith("www.")) s = s.substring(4);
        if (s.isEmpty() || s.length() > 253 || s.contains(" ") || s.contains("@") || s.contains(":")) {
            return null;
        }
        return s.contains(".") ? s : null;
    }

    public static synchronized boolean importConfigJson(String jsonText) {
        if (jsonText == null || jsonText.trim().isEmpty()) {
            return false;
        }
        try {
            load();
            JSONObject root = new JSONObject(jsonText);
            if (!"pixelgram-config".equals(root.optString("format"))) {
                return false;
            }
            JSONObject proxy = root.optJSONObject("proxy");
            if (proxy != null) {
                wsProxyEnabled = proxy.optBoolean("wsProxyEnabled", wsProxyEnabled);
                wsProxyPort = Math.max(1024, Math.min(65535, proxy.optInt("wsProxyPort", wsProxyPort)));
                wsProxyDisableTls = proxy.optBoolean("wsProxyDisableTls", wsProxyDisableTls);
                wsProxyAutoDisableOnVpn = proxy.optBoolean("wsProxyAutoDisableOnVpn", wsProxyAutoDisableOnVpn);
                wsProxyPreferKws = proxy.optBoolean("wsProxyPreferKws", wsProxyPreferKws);
                String candidateDomain = proxy.optString("wsProxyCustomDomain", wsProxyCustomDomain);
                if (isValidCustomDomain(candidateDomain)) {
                    wsProxyCustomDomain = candidateDomain != null ? candidateDomain.trim() : "";
                }
                wsProxyConnectTimeoutMs = Math.max(2000, Math.min(20000, proxy.optInt("wsProxyConnectTimeoutMs", wsProxyConnectTimeoutMs)));
            }
            JSONObject ghost = root.optJSONObject("ghost");
            if (ghost != null) {
                ghostMode = ghost.optBoolean("ghostMode", ghostMode);
                dontReadMessages = ghost.optBoolean("dontReadMessages", dontReadMessages);
                dontReadStories = ghost.optBoolean("dontReadStories", dontReadStories);
                askGhostOnStoryView = ghost.optBoolean("askGhostOnStoryView", askGhostOnStoryView);
                dontSendOnline = ghost.optBoolean("dontSendOnline", dontSendOnline);
                dontSendTyping = ghost.optBoolean("dontSendTyping", dontSendTyping);
                markReadAfterAction = ghost.optBoolean("markReadAfterAction", markReadAfterAction);
                confirmStickers = ghost.optBoolean("confirmStickers", confirmStickers);
                confirmVoice = ghost.optBoolean("confirmVoice", confirmVoice);
                confirmRound = ghost.optBoolean("confirmRound", confirmRound);
                ghostListMode = Math.max(0, Math.min(1, ghost.optInt("ghostListMode", ghostListMode)));
            }
            JSONObject spy = root.optJSONObject("spy");
            if (spy != null) {
                antiDelete = spy.optBoolean("antiDelete", antiDelete);
                antiDeleteMark = Math.max(0, Math.min(3, spy.optInt("antiDeleteMark", antiDeleteMark)));
                String customMark = spy.optString("antiDeleteCustomMark", antiDeleteCustomMark);
                if (customMark != null && !customMark.trim().isEmpty()) {
                    antiDeleteCustomMark = customMark.trim().substring(0, Math.min(customMark.trim().length(), 32));
                }
                antiDeleteMarkColor = spy.optInt("antiDeleteMarkColor", antiDeleteMarkColor);
                bypassForwardProtection = spy.optBoolean("bypassForwardProtection", bypassForwardProtection);
                saveMessageRevisions = spy.optBoolean("saveMessageRevisions", saveMessageRevisions);
                saveSecretMedia = spy.optBoolean("saveSecretMedia", saveSecretMedia);
                saveSecretChats = spy.optBoolean("saveSecretChats", saveSecretChats);
                keepSecretMediaOnExpire = spy.optBoolean("keepSecretMediaOnExpire", keepSecretMediaOnExpire);
                allowSecretScreenshots = spy.optBoolean("allowSecretScreenshots", allowSecretScreenshots);
                saveReadHistoryTime = spy.optBoolean("saveReadHistoryTime", saveReadHistoryTime);
                saveLastSeenHistory = spy.optBoolean("saveLastSeenHistory", saveLastSeenHistory);
                showPeerId = spy.optBoolean("showPeerId", showPeerId);
                disableAds = spy.optBoolean("disableAds", disableAds);
                freeLocalTranscription = spy.optBoolean("freeLocalTranscription", freeLocalTranscription);
            }
            JSONObject lg = root.optJSONObject("linkGuard");
            if (lg != null) {
                linkGuardEnabled = lg.optBoolean("enabled", linkGuardEnabled);
                linkGuardCleanOnOpen = lg.optBoolean("cleanOnOpen", linkGuardCleanOnOpen);
                linkGuardCleanOutgoing = lg.optBoolean("cleanOutgoing", linkGuardCleanOutgoing);
                linkGuardAggressive = lg.optBoolean("aggressive", linkGuardAggressive);
                linkGuardExpandShort = lg.optBoolean("expandShort", linkGuardExpandShort);
                linkGuardCheckAge = lg.optBoolean("checkAge", linkGuardCheckAge);
                linkGuardShowMode = Math.max(0, Math.min(1, lg.optInt("showMode", linkGuardShowMode)));
                linkGuardUseDatabase = lg.optBoolean("useDatabase", linkGuardUseDatabase);
                forceInAppBrowser = lg.optBoolean("forceInAppBrowser", forceInAppBrowser);
                browserBlockDangerousRedirects = lg.optBoolean("browserBlockDangerousRedirects", browserBlockDangerousRedirects);
                fileShieldEnabled = lg.optBoolean("fileShieldEnabled", fileShieldEnabled);
                antiScamBannerEnabled = lg.optBoolean("antiScamBannerEnabled", antiScamBannerEnabled);
                gidScamBaseEnabled = lg.optBoolean("gidScamBaseEnabled", gidScamBaseEnabled);
                extraScamBasesEnabled = lg.optBoolean("extraScamBasesEnabled", extraScamBasesEnabled);
                JSONArray wl = lg.optJSONArray("whitelist");
                if (wl != null) {
                    linkGuardWhitelist.clear();
                    int cap = Math.min(wl.length(), 500);
                    for (int i = 0; i < cap; i++) {
                        String norm = normalizeWhitelistDomain(wl.optString(i, null));
                        if (norm != null) {
                            linkGuardWhitelist.add(norm);
                        }
                    }
                }
            }
            JSONObject visual = root.optJSONObject("visual");
            if (visual != null) {
                classicTelegramSettings = visual.optBoolean("classicTelegramSettings", classicTelegramSettings);
                fullMaterialDesign = visual.optBoolean("fullMaterialDesign", fullMaterialDesign);
                materialSettings = visual.optBoolean("materialSettings", fullMaterialDesign);
                materialChatList = visual.optBoolean("materialChatList", fullMaterialDesign);
                materialChats = visual.optBoolean("materialChats", fullMaterialDesign);
                materialProfile = visual.optBoolean("materialProfile", fullMaterialDesign);
                materialFolders = visual.optBoolean("materialFolders", fullMaterialDesign);
                materialControls = visual.optBoolean("materialControls", fullMaterialDesign || materialSettings);
                materialMedia = visual.optBoolean("materialMedia", fullMaterialDesign);
                uiInterfaceStyle = Math.max(0, Math.min(1, visual.optInt("uiInterfaceStyle", uiInterfaceStyle)));
                liquidGlassEnabled = false;
                m3Enabled = visual.optBoolean("m3Enabled", m3Enabled);
                m3UseSystemAccent = visual.optBoolean("m3UseSystemAccent", m3UseSystemAccent);
                String seedHex = visual.optString("m3SeedColor", "");
                if (!seedHex.isEmpty()) {
                    try {
                        m3SeedColor = android.graphics.Color.parseColor(seedHex);
                    } catch (IllegalArgumentException ignored) {
                    }
                }
                m3Variant = Math.max(0, Math.min(9, visual.optInt("m3Variant", m3Variant)));
                m3ContrastLevel = Math.max(-1f, Math.min(1f, (float) visual.optDouble("m3ContrastLevel", m3ContrastLevel)));
                uiTransparency = Math.max(0, Math.min(100, visual.optInt("uiTransparency", uiTransparency)));
                avatarShape = Math.max(0, Math.min(6, visual.optInt("avatarShape", avatarShape)));
                avatarCornerRadius = Math.max(0, Math.min(50, visual.optInt("avatarCornerRadius", avatarCornerRadius)));
                uiCardRadiusDp = Math.max(4, Math.min(32, visual.optInt("uiCardRadiusDp", uiCardRadiusDp)));
                uiCardMarginDp = Math.max(0, Math.min(20, visual.optInt("uiCardMarginDp", uiCardMarginDp)));
                uiCardGapDp = Math.max(0, Math.min(8, visual.optInt("uiCardGapDp", uiCardGapDp)));
                uiCompactRows = visual.optBoolean("uiCompactRows", uiCompactRows);
                uiLargePixelHeader = visual.optBoolean("uiLargePixelHeader", uiLargePixelHeader);
                boolean hasGrid = visual.has("yougramChatGrid");
                yougramChatGrid = visual.optBoolean("yougramChatGrid", yougramChatGrid);
                yougramSnowfall = visual.optBoolean("yougramSnowfall", yougramSnowfall);
                chatSnowfall = visual.optBoolean("chatSnowfall", chatSnowfall);
                chatBgMode = Math.max(0, Math.min(8, visual.optInt("chatBgMode", chatBgMode)));
                if (chatBgMode == 7 && (chatBgImagePath == null || !new java.io.File(chatBgImagePath).isFile())) chatBgMode = 0;
                if (!hasGrid) {
                    yougramChatGrid = chatBgMode == 1;
                }
                snowEverywhere = visual.optBoolean("snowEverywhere", snowEverywhere);
                pixelHapticMode = Math.max(0, Math.min(3, visual.optInt("pixelHapticMode", pixelHapticMode)));
                pixelRecordHaptics = visual.optBoolean("pixelRecordHaptics", pixelRecordHaptics);
                pixelSoundsEnabled = visual.optBoolean("pixelSoundsEnabled", pixelSoundsEnabled);
                pixelSwipeCancelSound = visual.optBoolean("pixelSwipeCancelSound", pixelSwipeCancelSound);
                pixelSoundVolume = Math.max(10, Math.min(100, visual.optInt("pixelSoundVolume", pixelSoundVolume)));
                pixelMotionEnabled = visual.optBoolean("pixelMotionEnabled", pixelMotionEnabled);
                pixelMotionSpeed = Math.max(50, Math.min(200, visual.optInt("pixelMotionSpeed", pixelMotionSpeed)));
                scrollMotionBlurEnabled = visual.optBoolean("scrollMotionBlurEnabled", scrollMotionBlurEnabled);
                scrollMotionBlurRadiusPx = Math.max(2, Math.min(16, visual.optInt("scrollMotionBlurRadiusPx", scrollMotionBlurRadiusPx)));
                animSlidingPill = visual.optBoolean("animSlidingPill", animSlidingPill);
                animSpringMessages = visual.optBoolean("animSpringMessages", animSpringMessages);
                animReactionBounce = visual.optBoolean("animReactionBounce", animReactionBounce);
                animSoftReveal = visual.optBoolean("animSoftReveal", animSoftReveal);
                animSpringPageDown = visual.optBoolean("animSpringPageDown", animSpringPageDown);
                customColorPrimary = visual.optInt("customColorPrimary", customColorPrimary);
                customColorActionBarBg = visual.optInt("customColorActionBarBg", customColorActionBarBg);
                customColorActionBarFg = visual.optInt("customColorActionBarFg", customColorActionBarFg);
                customColorCardBg = visual.optInt("customColorCardBg", customColorCardBg);
                customColorOutBubble = visual.optInt("customColorOutBubble", customColorOutBubble);
                customColorOutBubbleText = visual.optInt("customColorOutBubbleText", customColorOutBubbleText);
                customColorInBubble = visual.optInt("customColorInBubble", customColorInBubble);
                customColorComposerBg = visual.optInt("customColorComposerBg", customColorComposerBg);
                customColorComposerBtn = visual.optInt("customColorComposerBtn", customColorComposerBtn);
                customColorBadge = visual.optInt("customColorBadge", customColorBadge);
                monochromeUiIcons = visual.optBoolean("monochromeUiIcons", monochromeUiIcons);
                hideNewsTab = visual.optBoolean("hideNewsTab", hideNewsTab);
                hideContactsTab = visual.optBoolean("hideContactsTab", hideContactsTab);
                hideCallsTab = visual.optBoolean("hideCallsTab", hideCallsTab);
                hideSettingsTab = visual.optBoolean("hideSettingsTab", hideSettingsTab);
                hideProfileTab = visual.optBoolean("hideProfileTab", hideProfileTab);
                menuShowDayNight = visual.optBoolean("menuShowDayNight", menuShowDayNight);
                menuShowPixelGram = visual.optBoolean("menuShowPixelGram", menuShowPixelGram);
                menuShowGhost = visual.optBoolean("menuShowGhost", menuShowGhost);
                menuShowProxy = visual.optBoolean("menuShowProxy", menuShowProxy);
                chatMenuShowMute = visual.optBoolean("chatMenuShowMute", chatMenuShowMute);
                chatMenuShowCall = visual.optBoolean("chatMenuShowCall", chatMenuShowCall);
                chatMenuShowSearch = visual.optBoolean("chatMenuShowSearch", chatMenuShowSearch);
                chatMenuShowDeleted = visual.optBoolean("chatMenuShowDeleted", chatMenuShowDeleted);
                chatMenuShowExport = visual.optBoolean("chatMenuShowExport", chatMenuShowExport);
                chatMenuShowLock = visual.optBoolean("chatMenuShowLock", chatMenuShowLock);
                chatMenuShowTranslate = visual.optBoolean("chatMenuShowTranslate", chatMenuShowTranslate);
                chatMenuShowColors = visual.optBoolean("chatMenuShowColors", chatMenuShowColors);
                chatMenuShowClearHistory = visual.optBoolean("chatMenuShowClearHistory", chatMenuShowClearHistory);
                chatMenuShowDelete = visual.optBoolean("chatMenuShowDelete", chatMenuShowDelete);
                drawerShowGroups = visual.optBoolean("drawerShowGroups", drawerShowGroups);
                drawerShowContacts = visual.optBoolean("drawerShowContacts", drawerShowContacts);
                drawerShowCalls = visual.optBoolean("drawerShowCalls", drawerShowCalls);
                drawerShowSaved = visual.optBoolean("drawerShowSaved", drawerShowSaved);
                ghostHeaderIcon = visual.optBoolean("ghostHeaderIcon", ghostHeaderIcon);
                confirmCalls = visual.optBoolean("confirmCalls", confirmCalls);
                spyAutoCleanDays = Math.max(0, visual.optInt("spyAutoCleanDays", spyAutoCleanDays));
                folderViewMode = Math.max(0, Math.min(2, visual.optInt("folderViewMode", folderViewMode)));
                folderIndicatorStroke = visual.optBoolean("folderIndicatorStroke", folderIndicatorStroke);
                folderHideUnread = visual.optBoolean("folderHideUnread", folderHideUnread);
                hideAllChatsTab = visual.optBoolean("hideAllChatsTab", hideAllChatsTab);
                spyAutoCleanMask = visual.optInt("spyAutoCleanMask", spyAutoCleanMask);
                // Do not jump customPresetIndex to the exporter's slot (would overwrite another preset on save())
                if (visual.has("bubbleRadius")) {
                    int br = Math.max(4, Math.min(28, visual.optInt("bubbleRadius", org.telegram.messenger.SharedConfig.bubbleRadius)));
                    org.telegram.messenger.SharedConfig.bubbleRadius = br;
                    activeProfile().bubbleRadius = br;
                    if (ApplicationLoader.applicationContext != null) {
                        org.telegram.messenger.MessagesController.getGlobalMainSettings()
                                .edit().putInt("bubbleRadius", br).apply();
                    }
                }
                customCameraEnabled = visual.optBoolean("customCameraEnabled", customCameraEnabled);
                roundKeepZoom = visual.optBoolean("roundKeepZoom", roundKeepZoom);
                uiThemedIcon = visual.optBoolean("uiThemedIcon", uiThemedIcon);
                dontRoundNumbers = visual.optBoolean("dontRoundNumbers", dontRoundNumbers);
                downloadPathMode = Math.max(0, Math.min(2, visual.optInt("downloadPathMode", downloadPathMode)));
                mapProvider = Math.max(0, Math.min(3, visual.optInt("mapProvider", mapProvider)));
                centerActionBarTitle = visual.optBoolean("centerActionBarTitle", centerActionBarTitle);
                dialogsHeaderTitleMode = Math.max(0, Math.min(4, visual.optInt("dialogsHeaderTitleMode", dialogsHeaderTitleMode)));
                dialogsHeaderCustomTitle = visual.optString("dialogsHeaderCustomTitle", dialogsHeaderCustomTitle);
                hideFloatingButton = visual.optBoolean("hideFloatingButton", hideFloatingButton);
                hideSearchBar = visual.optBoolean("hideSearchBar", hideSearchBar);
                showDownloadBadge = visual.optBoolean("showDownloadBadge", showDownloadBadge);
                tabViewMode = Math.max(0, Math.min(2, visual.optInt("tabViewMode", tabViewMode)));
                tabIndicatorStroke = visual.optBoolean("tabIndicatorStroke", tabIndicatorStroke);
                hideUnreadCount = visual.optBoolean("hideUnreadCount", hideUnreadCount);
                foldersAtBottom = visual.optBoolean("foldersAtBottom", foldersAtBottom);
                openArchiveOnPullDown = visual.optBoolean("openArchiveOnPullDown", openArchiveOnPullDown);
                localPremium = visual.optBoolean("localPremium", localPremium);
                hideBubbleTail = visual.optBoolean("hideBubbleTail", hideBubbleTail);
                showOnlineStatusInDialogs = visual.optBoolean("showOnlineStatusInDialogs", showOnlineStatusInDialogs);
                timeWithSeconds = visual.optBoolean("timeWithSeconds", timeWithSeconds);
                doubleTapInAction = Math.max(0, Math.min(5, visual.optInt("doubleTapInAction", doubleTapInAction)));
                doubleTapOutAction = Math.max(0, Math.min(6, visual.optInt("doubleTapOutAction", doubleTapOutAction)));
                selBarLeftAction = Math.max(0, Math.min(6, visual.optInt("selBarLeftAction", selBarLeftAction)));
                selBarRightAction = Math.max(0, Math.min(6, visual.optInt("selBarRightAction", selBarRightAction)));
                ctxReplyAction = Math.max(0, Math.min(3, visual.optInt("ctxReplyAction", ctxReplyAction)));
                ctxForwardAction = Math.max(0, Math.min(3, visual.optInt("ctxForwardAction", ctxForwardAction)));
                alwaysSendHdPhotos = visual.optBoolean("alwaysSendHdPhotos", alwaysSendHdPhotos);
                autoRevealSpoilers = visual.optBoolean("autoRevealSpoilers", autoRevealSpoilers);
                unlimitedPinnedChats = visual.optBoolean("unlimitedPinnedChats", unlimitedPinnedChats);
                dmStreaksEnabled = visual.optBoolean("dmStreaksEnabled", dmStreaksEnabled);
                boostNetworkSpeed = visual.optBoolean("boostNetworkSpeed", boostNetworkSpeed);
                cameraAdvanced = visual.optBoolean("cameraAdvanced", cameraAdvanced);
                cameraSeamlessSwitch = visual.optBoolean("cameraSeamlessSwitch", cameraSeamlessSwitch);
                cameraExtendedFps = visual.optBoolean("cameraExtendedFps", cameraExtendedFps);
                cameraStabilization = visual.optBoolean("cameraStabilization", cameraStabilization);
                boolean hasRoundDef = visual.has("cameraRoundDefault");
                boolean hasRemember = visual.has("cameraRememberLast");
                cameraRoundDefault = Math.max(0, Math.min(3, visual.optInt("cameraRoundDefault", cameraRoundDefault)));
                cameraInAttachBar = visual.optBoolean("cameraInAttachBar", cameraInAttachBar);
                cameraRememberLast = visual.optBoolean("cameraRememberLast", cameraRememberLast);
                if (hasRemember && !hasRoundDef) {
                    if (cameraRememberLast) {
                        cameraRoundDefault = 2;
                    } else if (cameraRoundDefault == 2) {
                        cameraRoundDefault = 0;
                    }
                } else if (hasRoundDef && !hasRemember) {
                    cameraRememberLast = (cameraRoundDefault == 2);
                } else if (cameraRememberLast) {
                    cameraRoundDefault = 2;
                } else if (cameraRoundDefault == 2) {
                    cameraRememberLast = true;
                }
            }
            ghostMode = activeGhostCount() > 0;
            org.pixelgram.ui.AvatarShapeHelper.clearCache();
            save();
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    // =========================================================================
    // Local Unlimited Pinned Chats (beyond Telegram's server pin limit)
    // =========================================================================
    private static final java.util.Map<String, java.util.ArrayList<Long>> localPinnedDialogsMap = new java.util.HashMap<>();

    private static synchronized void loadLocalPinnedDialogsFromPrefs(SharedPreferences p) {
        localPinnedDialogsMap.clear();
        if (p == null) return;
        String raw = p.getString("localPinnedDialogsJson", "");
        if (raw == null || raw.isEmpty()) return;
        try {
            JSONObject obj = new JSONObject(raw);
            java.util.Iterator<String> keys = obj.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                JSONArray arr = obj.optJSONArray(k);
                if (arr == null) continue;
                java.util.ArrayList<Long> list = new java.util.ArrayList<>(arr.length());
                for (int i = 0; i < arr.length(); i++) {
                    long did = arr.optLong(i, 0L);
                    if (did != 0L && !list.contains(did)) {
                        list.add(did);
                    }
                }
                if (!list.isEmpty()) {
                    localPinnedDialogsMap.put(k, list);
                }
            }
        } catch (Throwable ignored) {}
    }

    private static synchronized void saveLocalPinnedDialogsToPrefs() {
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) return;
        try {
            JSONObject obj = new JSONObject();
            for (java.util.Map.Entry<String, java.util.ArrayList<Long>> e : localPinnedDialogsMap.entrySet()) {
                JSONArray arr = new JSONArray();
                for (Long did : e.getValue()) {
                    if (did != null && did != 0L) arr.put(did.longValue());
                }
                if (arr.length() > 0) {
                    obj.put(e.getKey(), arr);
                }
            }
            ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString("localPinnedDialogsJson", obj.toString())
                    .apply();
        } catch (Throwable ignored) {}
    }

    public static synchronized boolean isLocallyPinnedDialog(int account, int folderId, long dialogId) {
        java.util.ArrayList<Long> list = localPinnedDialogsMap.get(account + ":" + folderId);
        return list != null && list.contains(dialogId);
    }

    public static synchronized void setLocallyPinnedDialog(int account, int folderId, long dialogId, boolean pinned) {
        String key = account + ":" + folderId;
        java.util.ArrayList<Long> list = localPinnedDialogsMap.get(key);
        if (pinned) {
            if (list == null) {
                list = new java.util.ArrayList<>();
                localPinnedDialogsMap.put(key, list);
            }
            list.remove(Long.valueOf(dialogId));
            list.add(0, dialogId);
        } else {
            if (list != null) {
                list.remove(Long.valueOf(dialogId));
                if (list.isEmpty()) {
                    localPinnedDialogsMap.remove(key);
                }
            }
        }
        saveLocalPinnedDialogsToPrefs();
    }

    public static synchronized java.util.ArrayList<Long> getLocallyPinnedDialogs(int account, int folderId) {
        java.util.ArrayList<Long> list = localPinnedDialogsMap.get(account + ":" + folderId);
        return list != null ? new java.util.ArrayList<>(list) : new java.util.ArrayList<>();
    }

    public static synchronized void saveChatLockPrefs() {
        StringBuilder sb = new StringBuilder();
        for (Long id : lockedChatIds) {
            if (id == null || id == 0) continue;
            if (sb.length() > 0) sb.append(',');
            sb.append(id);
        }
        prefs().edit()
                .putString("chatLockPinHash", chatLockPinHash != null ? chatLockPinHash : "")
                .putString("chatLockPinSalt", chatLockPinSalt != null ? chatLockPinSalt : "")
                .putInt("chatLockPinLength", chatLockPinLength)
                .putInt("chatLockType", chatLockType)
                .putBoolean("chatLockBiometric", chatLockBiometric)
                .putBoolean("chatLockBiometricClass3Only", chatLockBiometricClass3Only)
                .putBoolean("chatLockOnBackground", chatLockOnBackground)
                .putLong("chatLockAutoLockMs", chatLockAutoLockMs)
                .putString("lockedChatIdsCsv", sb.toString())
                .apply();
    }

    /** Returns null for default Telegram wordmark logo, or custom title text for DialogsActivity header. */
    public static String resolveDialogsHeaderTitle(int currentAccount) {
        switch (dialogsHeaderTitleMode) {
            case 1:
                return "PixelGram";
            case 2: {
                org.telegram.tlgen.TLGen_User me = org.telegram.messenger.UserConfig.getInstance(currentAccount).getCurrentUser();
                if (me != null) {
                    String name = org.telegram.messenger.UserObject.getUserName(me);
                    if (name != null && !name.trim().isEmpty()) return name.trim();
                }
                return "PixelGram";
            }
            case 3: {
                org.telegram.tlgen.TLGen_User me = org.telegram.messenger.UserConfig.getInstance(currentAccount).getCurrentUser();
                if (me != null) {
                    String un = org.telegram.messenger.UserObject.getPublicUsername(me);
                    if (un != null && !un.trim().isEmpty()) return "@" + un.trim();
                    String name = org.telegram.messenger.UserObject.getUserName(me);
                    if (name != null && !name.trim().isEmpty()) return name.trim();
                }
                return "PixelGram";
            }
            case 4: {
                String t = dialogsHeaderCustomTitle != null ? dialogsHeaderCustomTitle.trim() : "";
                return t.isEmpty() ? "PixelGram" : t;
            }
            default:
                return null;
        }
    }
}
