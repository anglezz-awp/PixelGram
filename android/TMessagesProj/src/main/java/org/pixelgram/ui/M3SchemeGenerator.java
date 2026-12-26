package org.pixelgram.ui;

import android.content.Context;
import android.graphics.Color;
import android.os.Build;
import android.util.SparseIntArray;

import org.pixelgram.PixelGramConfig;
import org.pixelgram.m3.contrast.Contrast;
import org.pixelgram.m3.dynamiccolor.DynamicScheme;
import org.pixelgram.m3.dynamiccolor.MaterialDynamicColors;
import org.pixelgram.m3.hct.Hct;
import org.pixelgram.m3.scheme.SchemeContent;
import org.pixelgram.m3.scheme.SchemeExpressive;
import org.pixelgram.m3.scheme.SchemeFidelity;
import org.pixelgram.m3.scheme.SchemeFruitSalad;
import org.pixelgram.m3.scheme.SchemeMonochrome;
import org.pixelgram.m3.scheme.SchemeNeutral;
import org.pixelgram.m3.scheme.SchemeRainbow;
import org.pixelgram.m3.scheme.SchemeTonalSpot;
import org.pixelgram.m3.scheme.SchemeVibrant;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.ui.ActionBar.Theme;

/**
 * Authentic Google Material 3 Color System backed by material-foundation/material-color-utilities
 * (HCT + ColorSpec2026 DynamicScheme + MaterialDynamicColors) matching Desktop pixelgram_m3_scheme.cpp.
 */
public final class M3SchemeGenerator {

    // Exact order matching PixelGram Desktop pixelgram_m3_scheme.cpp
    public static final int VARIANT_TONAL_SPOT = 0;
    public static final int VARIANT_EXPRESSIVE = 1;
    public static final int VARIANT_FRUIT_SALAD = 2;
    public static final int VARIANT_VIBRANT = 3;
    public static final int VARIANT_NEUTRAL = 4;
    public static final int VARIANT_MONOCHROME = 5;
    public static final int VARIANT_RAINBOW = 6;
    public static final int VARIANT_FIDELITY = 7;
    public static final int VARIANT_CONTENT = 8;
    public static final int VARIANT_OLED = 9;

    public static final class Roles implements Cloneable {
        private Roles copy() {
            try {
                return (Roles) super.clone();
            } catch (CloneNotSupportedException impossible) {
                throw new AssertionError(impossible);
            }
        }

        public int accentFill, onAccentFill;
        public int actionBar, onActionBar;
        public int inBubble, onInBubble, outBubble, onOutBubble;
        public int composer, composerIcon, composerSend, badge;
        public int cardBg;
        public int primary;
        public int onPrimary;
        public int primaryContainer;
        public int onPrimaryContainer;
        public int secondary;
        public int onSecondary;
        public int secondaryContainer;
        public int onSecondaryContainer;
        public int tertiary;
        public int tertiaryContainer;
        public int onTertiaryContainer;
        public int surface;
        public int surfaceDim;
        public int surfaceBright;
        public int surfaceContainerLowest;
        public int surfaceContainerLow;
        public int surfaceContainer;
        public int surfaceContainerHigh;
        public int surfaceContainerHighest;
        public int onSurface;
        public int onSurfaceVariant;
        public int outline;
        public int outlineVariant;
        public int error;
        public int onError;
        public int errorContainer;
        public int onErrorContainer;
        public int inverseSurface;
        public int inverseOnSurface;
        public int inversePrimary;
    }

    private static final MaterialDynamicColors MDC = new MaterialDynamicColors();

    private M3SchemeGenerator() {
    }

    private static int appliedSystemSeed;

    public static void refreshSystemColorIfNeeded() {
        if (PixelGramConfig.useSystemColor() && resolveEffectiveSeed() != appliedSystemSeed) {
            Theme.refreshThemeColors(true, false);
        }
    }

    public static int resolveEffectiveSeed() {
        if (PixelGramConfig.useSystemColor()) {
            try {
                Context ctx = ApplicationLoader.applicationContext;
                if (ctx != null) {
                    return ctx.getColor(android.R.color.system_accent1_500) | 0xFF000000;
                }
            } catch (Throwable ignored) {
            }
        }
        return PixelGramConfig.m3SeedColor | 0xFF000000;
    }

    private static Roles materialRoles(int seedArgb, boolean isDark, int variant, double contrast) {
        Hct sourceHct = Hct.fromInt(seedArgb | 0xFF000000);
        Roles r = new Roles();

        if (variant == VARIANT_OLED) {
            boolean isAchromatic = sourceHct.getChroma() < 8.0;
            if (isDark) {
                r.surface = 0xFF000000;
                r.surfaceDim = 0xFF000000;
                r.surfaceBright = 0xFF181818;
                r.surfaceContainerLowest = 0xFF000000;
                r.surfaceContainerLow = 0xFF080808;
                r.surfaceContainer = 0xFF101010;
                r.surfaceContainerHigh = 0xFF181818;
                r.surfaceContainerHighest = 0xFF222222;
                r.outline = 0xFF383838;
                r.outlineVariant = 0xFF222222;
                r.inverseSurface = 0xFFFFFFFF;
                r.inverseOnSurface = 0xFF000000;
                r.onSurface = 0xFFFFFFFF;
                r.onSurfaceVariant = 0xFFC4C4C4;
                r.error = 0xFFFF5449;
                r.onError = 0xFF690005;
                r.errorContainer = 0xFF93000A;
                r.onErrorContainer = 0xFFFFDAD6;

                if (isAchromatic) {
                    r.primary = 0xFFFFFFFF;
                    r.onPrimary = 0xFF000000;
                    r.primaryContainer = 0xFF242424;
                    r.onPrimaryContainer = 0xFFFFFFFF;
                    r.secondary = 0xFFE0E0E0;
                    r.onSecondary = 0xFF000000;
                    r.secondaryContainer = 0xFF1C1C1C;
                    r.onSecondaryContainer = 0xFFFFFFFF;
                    r.tertiary = 0xFFC0C0C0;
                    r.tertiaryContainer = 0xFF161616;
                    r.onTertiaryContainer = 0xFFFFFFFF;
                    r.inversePrimary = 0xFF000000;
                } else {
                    SchemeVibrant base = new SchemeVibrant(sourceHct, true, contrast);
                    fillAccentRolesFromScheme(r, base);
                }
            } else {
                r.surface = 0xFFFFFFFF;
                r.surfaceDim = 0xFFF5F5F5;
                r.surfaceBright = 0xFFFFFFFF;
                r.surfaceContainerLowest = 0xFFFFFFFF;
                r.surfaceContainerLow = 0xFFFAFAFA;
                r.surfaceContainer = 0xFFF0F0F0;
                r.surfaceContainerHigh = 0xFFE8E8E8;
                r.surfaceContainerHighest = 0xFFDEDEDE;
                r.outline = 0xFF606060;
                r.outlineVariant = 0xFFD0D0D0;
                r.inverseSurface = 0xFF000000;
                r.inverseOnSurface = 0xFFFFFFFF;
                r.onSurface = 0xFF000000;
                r.onSurfaceVariant = 0xFF383838;
                r.error = 0xFFBA1A1A;
                r.onError = 0xFFFFFFFF;
                r.errorContainer = 0xFFFFDAD6;
                r.onErrorContainer = 0xFF410002;

                if (isAchromatic) {
                    r.primary = 0xFF000000;
                    r.onPrimary = 0xFFFFFFFF;
                    r.primaryContainer = 0xFFE0E0E0;
                    r.onPrimaryContainer = 0xFF000000;
                    r.secondary = 0xFF2B2B2B;
                    r.onSecondary = 0xFFFFFFFF;
                    r.secondaryContainer = 0xFFEBEBEB;
                    r.onSecondaryContainer = 0xFF000000;
                    r.tertiary = 0xFF444444;
                    r.tertiaryContainer = 0xFFF0F0F0;
                    r.onTertiaryContainer = 0xFF000000;
                    r.inversePrimary = 0xFFFFFFFF;
                } else {
                    SchemeVibrant base = new SchemeVibrant(sourceHct, false, contrast);
                    fillAccentRolesFromScheme(r, base);
                }
            }
            return r;
        }

        DynamicScheme scheme;
        switch (variant) {
            case VARIANT_EXPRESSIVE:
                scheme = new SchemeExpressive(sourceHct, isDark, contrast);
                break;
            case VARIANT_FRUIT_SALAD:
                scheme = new SchemeFruitSalad(sourceHct, isDark, contrast);
                break;
            case VARIANT_VIBRANT:
                scheme = new SchemeVibrant(sourceHct, isDark, contrast);
                break;
            case VARIANT_NEUTRAL:
                scheme = new SchemeNeutral(sourceHct, isDark, contrast);
                break;
            case VARIANT_MONOCHROME:
                scheme = new SchemeMonochrome(sourceHct, isDark, contrast);
                break;
            case VARIANT_RAINBOW:
                scheme = new SchemeRainbow(sourceHct, isDark, contrast);
                break;
            case VARIANT_FIDELITY:
                scheme = new SchemeFidelity(sourceHct, isDark, contrast);
                break;
            case VARIANT_CONTENT:
                scheme = new SchemeContent(sourceHct, isDark, contrast);
                break;
            case VARIANT_TONAL_SPOT:
            default:
                scheme = new SchemeTonalSpot(sourceHct, isDark, contrast);
                break;
        }

        fillAccentRolesFromScheme(r, scheme);
        r.error = MDC.error().getArgb(scheme);
        r.onError = MDC.onError().getArgb(scheme);
        r.errorContainer = MDC.errorContainer().getArgb(scheme);
        r.onErrorContainer = MDC.onErrorContainer().getArgb(scheme);
        r.surface = MDC.surface().getArgb(scheme);
        r.surfaceDim = MDC.surfaceDim().getArgb(scheme);
        r.surfaceBright = MDC.surfaceBright().getArgb(scheme);
        r.surfaceContainerLowest = MDC.surfaceContainerLowest().getArgb(scheme);
        r.surfaceContainerLow = MDC.surfaceContainerLow().getArgb(scheme);
        r.surfaceContainer = MDC.surfaceContainer().getArgb(scheme);
        r.surfaceContainerHigh = MDC.surfaceContainerHigh().getArgb(scheme);
        r.surfaceContainerHighest = MDC.surfaceContainerHighest().getArgb(scheme);
        r.onSurface = MDC.onSurface().getArgb(scheme);
        r.onSurfaceVariant = MDC.onSurfaceVariant().getArgb(scheme);
        r.outline = MDC.outline().getArgb(scheme);
        r.outlineVariant = MDC.outlineVariant().getArgb(scheme);
        r.inverseSurface = MDC.inverseSurface().getArgb(scheme);
        r.inverseOnSurface = MDC.inverseOnSurface().getArgb(scheme);
        return r;
    }

    private static void fillAccentRolesFromScheme(Roles r, DynamicScheme s) {
        r.primary = MDC.primary().getArgb(s);
        r.onPrimary = MDC.onPrimary().getArgb(s);
        r.primaryContainer = MDC.primaryContainer().getArgb(s);
        r.onPrimaryContainer = MDC.onPrimaryContainer().getArgb(s);
        r.secondary = MDC.secondary().getArgb(s);
        r.onSecondary = MDC.onSecondary().getArgb(s);
        r.secondaryContainer = MDC.secondaryContainer().getArgb(s);
        r.onSecondaryContainer = MDC.onSecondaryContainer().getArgb(s);
        r.tertiary = MDC.tertiary().getArgb(s);
        r.tertiaryContainer = MDC.tertiaryContainer().getArgb(s);
        r.onTertiaryContainer = MDC.onTertiaryContainer().getArgb(s);
        r.inversePrimary = MDC.inversePrimary().getArgb(s);
    }

    public static Roles getCurrentRoles(boolean isDark) {
        return generateRoles(resolveEffectiveSeed(), isDark, PixelGramConfig.m3Variant, PixelGramConfig.m3ContrastLevel);
    }

    /** Preview and applied colors must go through the same overrides. */
    public static Roles generateRoles(int seed, boolean dark, int variant, double contrast) {
        return resolveRoles(seed, dark, variant, contrast, PixelGramConfig.useSystemColor() ? 0 : PixelGramConfig.customColorPrimary);
    }

    /** Override-free base scheme roles for pickers (preset, variant, contrast, accent). */
    public static Roles generateBaseRoles(int seed, boolean dark, int variant, double contrast) {
        PaletteCache entry = cache.get();
        if (entry.roles == null || entry.seed != seed || entry.dark != dark
                || entry.variant != variant || entry.contrast != contrast) {
            entry.roles = baseRoles(seed, dark, variant, contrast);
            entry.seed = seed;
            entry.dark = dark;
            entry.variant = variant;
            entry.contrast = contrast;
        }
        Roles r = entry.roles.copy();
        r.onAccentFill = contrastInkFor(r.accentFill);
        r.actionBar = r.surface;
        r.onActionBar = r.onSurface;
        r.inBubble = r.surfaceContainerHigh;
        r.onInBubble = r.onSurface;
        r.outBubble = r.primaryContainer;
        r.onOutBubble = r.onPrimaryContainer;
        r.composer = PixelGramConfig.fullMaterialDesign ? r.surfaceContainerHigh : r.surfaceContainer;
        r.composerIcon = r.onSurfaceVariant;
        r.composerSend = r.primary;
        r.badge = r.accentFill;
        r.cardBg = r.surfaceContainer;
        return r;
    }

    // Drawing list rows must not recompute the entire HCT scheme on every frame.
    private static final class PaletteCache {
        int seed, variant;
        boolean dark;
        double contrast;
        Roles roles;
    }

    private static final ThreadLocal<PaletteCache> cache = new ThreadLocal<PaletteCache>() {
        @Override protected PaletteCache initialValue() { return new PaletteCache(); }
    };

    private static Roles baseRoles(int seed, boolean dark, int variant, double contrast) {
        Hct hct = Hct.fromInt(seed | 0xff000000);
        boolean gray = hct.getChroma() < 4.0;
        Roles r = materialRoles(seed, dark, gray && variant == VARIANT_TONAL_SPOT
                ? VARIANT_MONOCHROME : variant, contrast);
        // Keep the exact picker color for filled controls. Text needs a contrasting tone.
        boolean direct = variant == VARIANT_TONAL_SPOT || variant == VARIANT_FIDELITY
                || variant == VARIANT_CONTENT || variant == VARIANT_OLED;
        r.accentFill = direct ? seed | 0xff000000 : r.primary;
        if (direct && !(variant == VARIANT_OLED && Hct.fromInt(seed).getChroma() < 8)) {
            double chroma = hct.getChroma();
            double surfaceTone = Hct.fromInt(dark ? r.surfaceContainerHigh : r.surfaceContainerHighest).getTone();
            double ratio = contrast < 0 ? 3.2 : 4.6 + contrast * 2.5;
            double target = dark
                    ? Math.max(hct.getTone(), Contrast.lighterUnsafe(surfaceTone, ratio))
                    : Math.min(hct.getTone(), Contrast.darkerUnsafe(surfaceTone, ratio));
            r.primary = Hct.from(hct.getHue(), chroma, target).toInt();
            r.onPrimary = contrastInkFor(r.primary);
            // Preserve saturation and lightness differences even at the edge of sRGB.
            float strength = (float) Math.min(1, chroma / 100);
            float weight = (0.12f + 0.48f * strength) * (float) (1 - Math.max(0, contrast));
            r.primaryContainer = blend(r.primaryContainer, r.accentFill, weight);
            r.onPrimaryContainer = contrastInkFor(r.primaryContainer);
        }
        return r;
    }

    static Roles resolveRoles(int seed, boolean dark, int variant, double contrast, int primaryOverride) {
        PaletteCache entry = cache.get();
        if (entry.roles == null || entry.seed != seed || entry.dark != dark
                || entry.variant != variant || entry.contrast != contrast) {
            entry.roles = baseRoles(seed, dark, variant, contrast);
            entry.seed = seed;
            entry.variant = variant;
            entry.dark = dark;
            entry.contrast = contrast;
        }
        // Never mutate cached roles when applying per-element overrides.
        Roles r = entry.roles.copy();
        if (primaryOverride != 0) {
            r.primary = r.accentFill = primaryOverride | 0xff000000;
            r.onPrimary = contrastInkFor(r.primary);
        }
        r.onAccentFill = contrastInkFor(r.accentFill);
        // A per-element override must not recolor every component using its base role.
        r.actionBar = custom(PixelGramConfig.customColorActionBarBg, r.surface);
        r.onActionBar = custom(PixelGramConfig.customColorActionBarFg,
                r.actionBar == r.surface ? r.onSurface : contrastInkFor(r.actionBar));
        r.inBubble = custom(PixelGramConfig.customColorInBubble, r.surfaceContainerHigh);
        r.onInBubble = r.inBubble == r.surfaceContainerHigh ? r.onSurface : contrastInkFor(r.inBubble);
        r.outBubble = custom(PixelGramConfig.customColorOutBubble, r.primaryContainer);
        r.onOutBubble = custom(PixelGramConfig.customColorOutBubbleText,
                r.outBubble == r.primaryContainer ? r.onPrimaryContainer : contrastInkFor(r.outBubble));
        r.composer = custom(PixelGramConfig.customColorComposerBg, PixelGramConfig.fullMaterialDesign ? r.surfaceContainerHigh : r.surfaceContainer);
        r.composerIcon = custom(PixelGramConfig.customColorComposerBtn, r.onSurfaceVariant);
        r.composerSend = custom(PixelGramConfig.customColorComposerBtn, r.primary);
        r.badge = custom(PixelGramConfig.customColorBadge, r.accentFill);
        r.cardBg = custom(PixelGramConfig.customColorCardBg, r.surfaceContainer);
        return r;
    }

    private static int custom(int override, int fallback) {
        return override == 0 ? fallback : override | 0xff000000;
    }

    public static int contrastInkFor(int bgArgb) {
        double y = org.pixelgram.m3.utils.ColorUtils.xyzFromArgb(bgArgb)[1] / 100.0;
        return (y + 0.05) / 0.05 >= 1.05 / (y + 0.05) ? Color.BLACK : Color.WHITE;
    }

    public static void applyToThemeColors(SparseIntArray colors, boolean isDark) {
        if (!PixelGramConfig.usesMaterialColors()) {
            return;
        }
        if (colors == null) {
            return;
        }
        Roles r = getCurrentRoles(isDark);
        appliedSystemSeed = PixelGramConfig.useSystemColor() ? resolveEffectiveSeed() : 0;
        boolean oled = PixelGramConfig.m3Variant == VARIANT_OLED;

        // Global Telegram brand & accent keys (eliminates residual Telegram blue)
        colors.put(Theme.key_telegram_color, r.primary);
        colors.put(Theme.key_telegram_color_text, r.primary);
        colors.put(Theme.key_telegram_color_dialogsLogo, r.primary);
        colors.put(Theme.key_avatar_backgroundArchivedHidden, r.primary);
        colors.put(Theme.key_fastScrollActive, r.primary);
        colors.put(Theme.key_profile_creatorIcon, r.primary);
        colors.put(Theme.key_profile_verifiedBackground, r.primary);
        colors.put(Theme.key_profile_tabSelectedText, r.primary);
        colors.put(Theme.key_profile_tabSelectedLine, r.primary);

        // Surfaces & Containers (M3 Tinted Surface Hierarchy — matches PixelGram screens 1:1)
        int mainSurface = r.surfaceContainer;
        int graySurface = r.surfaceContainerLow;
        int dialogSurface = r.surfaceContainerHigh;
        int dialogGraySurface = r.surfaceContainer;

        colors.put(Theme.key_windowBackgroundWhite, mainSurface);
        colors.put(Theme.key_windowBackgroundGray, graySurface);
        colors.put(Theme.key_graySection, r.surfaceContainer);
        colors.put(Theme.key_graySectionText, r.onSurfaceVariant);
        colors.put(Theme.key_dialogBackground, dialogSurface);
        colors.put(Theme.key_dialogBackgroundGray, dialogGraySurface);
        colors.put(Theme.key_dialogTopBackground, mainSurface);
        colors.put(Theme.key_dialogSearchBackground, r.surfaceContainer);
        colors.put(Theme.key_dialogSearchText, r.onSurface);
        colors.put(Theme.key_dialogSearchHint, r.onSurfaceVariant);
        colors.put(Theme.key_dialogSearchIcon, r.onSurfaceVariant);
        colors.put(Theme.key_dialogTextBlack, r.onSurface);
        colors.put(Theme.key_dialogTextBlue, r.primary);
        colors.put(Theme.key_dialogTextBlue2, r.primary);
        colors.put(Theme.key_dialogTextBlue4, r.primary);
        colors.put(Theme.key_dialogTextLink, r.primary);
        colors.put(Theme.key_dialogButton, r.primary);
        colors.put(Theme.key_dialogTextGray, r.onSurfaceVariant);
        colors.put(Theme.key_dialogTextGray2, r.onSurfaceVariant);
        colors.put(Theme.key_dialogTextGray3, r.onSurfaceVariant);
        colors.put(Theme.key_dialogIcon, r.onSurfaceVariant);
        colors.put(Theme.key_dialogFloatingButton, r.accentFill);
        colors.put(Theme.key_dialogFloatingIcon, r.onAccentFill);
        colors.put(Theme.key_dialogCheckboxSquareBackground, r.primary);
        colors.put(Theme.key_dialogRadioBackgroundChecked, r.primary);
        colors.put(Theme.key_chats_menuBackground, r.surfaceContainerLow);
        colors.put(Theme.key_chats_menuItemText, r.onSurface);
        colors.put(Theme.key_chats_menuItemIcon, r.onSurfaceVariant);
        colors.put(Theme.key_chats_menuItemCheck, r.primary);
        colors.put(Theme.key_chats_menuTopBackground, r.surfaceContainer);
        colors.put(Theme.key_chats_menuTopBackgroundCats, r.surfaceContainerHigh);
        colors.put(Theme.key_iv_background, mainSurface);

        // Typography Ink Hierarchy (onSurface / onSurfaceVariant / outlineVariant)
        colors.put(Theme.key_windowBackgroundWhiteBlackText, r.onSurface);
        colors.put(Theme.key_windowBackgroundWhiteGrayText, r.onSurfaceVariant);
        colors.put(Theme.key_windowBackgroundWhiteGrayText2, r.onSurfaceVariant);
        colors.put(Theme.key_windowBackgroundWhiteGrayText3, r.onSurfaceVariant);
        colors.put(Theme.key_windowBackgroundWhiteGrayText4, r.onSurfaceVariant);
        colors.put(Theme.key_windowBackgroundWhiteGrayText5, r.onSurfaceVariant);
        colors.put(Theme.key_windowBackgroundWhiteGrayText6, r.onSurfaceVariant);
        colors.put(Theme.key_windowBackgroundWhiteGrayText7, r.onSurfaceVariant);
        colors.put(Theme.key_windowBackgroundWhiteGrayText8, r.onSurfaceVariant);
        colors.put(Theme.key_emptyListPlaceholder, r.onSurfaceVariant);
        colors.put(Theme.key_windowBackgroundWhiteValueText, r.primary);
        colors.put(Theme.key_windowBackgroundWhiteLinkText, r.primary);
        colors.put(Theme.key_windowBackgroundWhiteBlueText, r.primary);
        colors.put(Theme.key_windowBackgroundWhiteBlueText2, r.primary);
        colors.put(Theme.key_windowBackgroundWhiteBlueText3, r.primary);
        colors.put(Theme.key_windowBackgroundWhiteBlueText4, r.primary);
        colors.put(Theme.key_windowBackgroundWhiteBlueText5, r.primary);
        colors.put(Theme.key_windowBackgroundWhiteBlueText6, r.primary);
        colors.put(Theme.key_windowBackgroundWhiteBlueText7, r.primary);
        colors.put(Theme.key_windowBackgroundWhiteBlueHeader, r.primary);
        colors.put(Theme.key_windowBackgroundWhiteBlueButton, r.primary);
        colors.put(Theme.key_windowBackgroundWhiteGrayIcon, r.onSurfaceVariant);
        colors.put(Theme.key_windowBackgroundWhiteBlueIcon, r.primary);
        colors.put(Theme.key_windowBackgroundWhiteInputFieldActivated, r.primary);
        colors.put(Theme.key_divider, withAlpha(r.outlineVariant, PixelGramConfig.fullMaterialDesign ? 205 : 96));
        colors.put(Theme.key_listSelector, withAlpha(r.onSurface, 22));

        // TopAppBar & Native Navigation Bars
        int abBg = r.actionBar;
        int abFg = r.onActionBar;
        colors.put(Theme.key_actionBarDefault, abBg);
        colors.put(Theme.key_actionBarActionModeDefault, abBg);
        colors.put(Theme.key_actionBarDefaultArchived, abBg);
        colors.put(Theme.key_actionBarBrowser, mainSurface);
        colors.put(Theme.key_actionBarDefaultTitle, abFg);
        colors.put(Theme.key_actionBarDefaultArchivedTitle, abFg);
        colors.put(Theme.key_actionBarDefaultSubtitle, withAlpha(abFg, 195));
        colors.put(Theme.key_actionBarDefaultIcon, abFg);
        colors.put(Theme.key_actionBarDefaultArchivedIcon, abFg);
        colors.put(Theme.key_actionBarActionModeDefaultIcon, abFg);
        colors.put(Theme.key_actionBarDefaultSearch, abFg);
        colors.put(Theme.key_actionBarDefaultSearchPlaceholder, withAlpha(abFg, 165));
        colors.put(Theme.key_actionBarDefaultSelector, withAlpha(abFg, 24));
        colors.put(Theme.key_actionBarDefaultSubmenuBackground, dialogSurface);
        colors.put(Theme.key_actionBarDefaultSubmenuItem, r.onSurface);
        colors.put(Theme.key_actionBarDefaultSubmenuItemIcon, r.onSurfaceVariant);

        colors.put(Theme.key_actionBarTabActiveText, r.primary);
        colors.put(Theme.key_actionBarTabUnactiveText, r.onSurfaceVariant);
        colors.put(Theme.key_actionBarTabLine, r.primary);
        colors.put(Theme.key_actionBarTabSelector, withAlpha(r.onSurface, 20));
        colors.put(Theme.key_chats_tabUnreadActiveBackground, r.primary);
        colors.put(Theme.key_chats_tabUnreadUnactiveBackground, r.outline);

        colors.put(Theme.key_glass_targetMainTabs, r.surfaceContainerHigh);
        colors.put(Theme.key_glass_targetMainTopPanel, mainSurface);
        colors.put(Theme.key_glass_tabSelected, r.primary);
        colors.put(Theme.key_glass_tabSelectedText, r.primary);
        colors.put(Theme.key_glass_tabUnselected, r.onSurfaceVariant);
        colors.put(Theme.key_glass_defaultIcon, r.onSurfaceVariant);
        colors.put(Theme.key_glass_defaultText, r.onSurfaceVariant);

        // Chats List & Navigation Elements
        int badgeColor = r.badge;
        colors.put(Theme.key_chats_name, r.onSurface);
        colors.put(Theme.key_chats_nameArchived, r.onSurface);
        colors.put(Theme.key_chats_message, r.onSurfaceVariant);
        colors.put(Theme.key_chats_messageArchived, r.onSurfaceVariant);
        colors.put(Theme.key_chats_nameMessage, r.primary);
        colors.put(Theme.key_chats_actionMessage, r.primary);
        colors.put(Theme.key_chats_attachMessage, r.primary);
        colors.put(Theme.key_chats_date, r.onSurfaceVariant);
        colors.put(Theme.key_chats_pinnedIcon, r.onSurfaceVariant);
        colors.put(Theme.key_chats_onlineCircle, r.primary);
        colors.put(Theme.key_chats_sentCheck, r.primary);
        colors.put(Theme.key_chats_sentReadCheck, r.primary);
        colors.put(Theme.key_chats_actionBackground, r.accentFill);
        colors.put(Theme.key_chats_actionPressedBackground, blend(r.accentFill, r.onAccentFill, 0.10f));
        colors.put(Theme.key_chats_actionIcon, r.onAccentFill);
        // The archive glyph sits on a neutral archive surface; keep it neutral instead of
        // inheriting the accent tint used by other action chips.
        colors.put(Theme.key_chats_archiveIcon, r.onSurfaceVariant);
        colors.put(Theme.key_chats_unreadCounter, badgeColor);
        colors.put(Theme.key_chats_unreadCounterText, contrastInkFor(badgeColor));
        colors.put(Theme.key_chats_archiveBackground, r.surfaceContainerHigh);
        colors.put(Theme.key_chats_archivePullDownBackgroundActive, r.primary);
        colors.put(Theme.key_chats_archiveText, r.onSurfaceVariant);

        // Controls (Switches, Checkboxes, Radios, Primary Buttons)
        colors.put(Theme.key_switchTrackBlueSelector, withAlpha(r.onSurface, 30));
        colors.put(Theme.key_switchTrackBlueSelectorChecked, withAlpha(r.primary, 30));
        colors.put(Theme.key_switchTrack, r.outline);
        colors.put(Theme.key_switchTrackChecked, r.accentFill);
        colors.put(Theme.key_switchTrackBlue, r.outline);
        colors.put(Theme.key_switchTrackBlueChecked, r.primary);
        colors.put(Theme.key_switch2TrackChecked, r.primary);
        colors.put(Theme.key_windowBackgroundChecked, r.primaryContainer);
        colors.put(Theme.key_windowBackgroundCheckText, r.onPrimaryContainer);
        colors.put(Theme.key_windowBackgroundUnchecked, r.surfaceContainerHigh);
        colors.put(Theme.key_checkboxCheck, r.onPrimary);
        colors.put(Theme.key_checkboxSquareBackground, r.primary);
        colors.put(Theme.key_checkboxSquareCheck, r.onPrimary);
        colors.put(Theme.key_checkboxSquareUnchecked, r.onSurfaceVariant);
        colors.put(Theme.key_radioBackground, r.onSurfaceVariant);
        colors.put(Theme.key_radioBackgroundChecked, r.primary);
        colors.put(Theme.key_featuredStickers_addButton, r.primary);
        colors.put(Theme.key_featuredStickers_addButton2, r.primary);
        colors.put(Theme.key_featuredStickers_addButtonPressed, r.primaryContainer);
        colors.put(Theme.key_featuredStickers_buttonText, r.onPrimary);
        colors.put(Theme.key_buttonNeutral, r.secondaryContainer);
        colors.put(Theme.key_buttonNeutralText, r.onSecondaryContainer);

        // Chat Screen Wallpaper
        int wallBg;
        int wall1;
        int wall2;
        int wall3;
        if (oled && isDark) {
            wallBg = 0xFF000000;
            wall1 = 0xFF050507;
            wall2 = 0xFF000000;
            wall3 = blend(0xFF000000, r.primary, 0.08f);
        } else if (PixelGramConfig.uiInterfaceStyle == 1 && isDark) {
            // Yougram slate chat backdrop
            wallBg = r.surfaceContainerLow;
            wall1 = r.surface;
            wall2 = r.surfaceContainerLowest;
            wall3 = r.surfaceContainerLow;
        } else {
            float tone = isDark ? 0.28f : 0.22f;
            wallBg = blend(r.surfaceContainerLowest, r.primaryContainer, tone);
            wall1 = blend(r.surfaceContainerLow, r.tertiaryContainer, tone);
            wall2 = blend(r.surfaceContainerLowest, r.secondaryContainer, tone * 0.85f);
            wall3 = blend(r.surfaceDim, r.primary, isDark ? 0.22f : 0.14f);
        }
        if (PixelGramConfig.fullMaterialDesign) {
            wallBg = r.surface;
            wall1 = wall2 = wall3 = 0;
        }
        colors.put(Theme.key_chat_wallpaper, wallBg);
        colors.put(Theme.key_chat_wallpaper_gradient_to1, wall1);
        colors.put(Theme.key_chat_wallpaper_gradient_to2, wall2);
        colors.put(Theme.key_chat_wallpaper_gradient_to3, wall3);
        colors.put(Theme.key_chat_wallpaper_gradient_rotation, 45);

        colors.put(Theme.key_chat_serviceText, r.onSurface);
        colors.put(Theme.key_chat_serviceLink, r.onSurface);
        colors.put(Theme.key_chat_serviceIcon, r.onSurface);
        colors.put(Theme.key_chat_serviceBackground, withAlpha(r.surfaceContainerHighest, 205));
        colors.put(Theme.key_chat_serviceBackgroundSelected, withAlpha(r.primaryContainer, 180));

        // Incoming & Outgoing Chat Bubbles
        int inBubbleBase = r.inBubble;
        int outBubbleBase = r.outBubble;

        colors.put(Theme.key_chat_inBubble, inBubbleBase);
        colors.put(Theme.key_chat_inBubbleSelected, blend(inBubbleBase, r.primary, 0.12f));
        colors.put(Theme.key_chat_inBubbleShadow, withAlpha(r.outlineVariant, 48));
        colors.put(Theme.key_chat_outBubble, outBubbleBase);
        colors.put(Theme.key_chat_outBubbleGradient1, 0);
        colors.put(Theme.key_chat_outBubbleGradient2, 0);
        colors.put(Theme.key_chat_outBubbleGradient3, 0);
        colors.put(Theme.key_chat_outBubbleGradientAnimated, 0);
        colors.put(Theme.key_chat_outBubbleSelected, blend(outBubbleBase, r.onOutBubble, 0.08f));
        colors.put(Theme.key_chat_outBubbleShadow, withAlpha(r.primary, 48));

        int outInk = r.onOutBubble;
        int inInk = r.onInBubble;
        colors.put(Theme.key_chat_messageTextIn, inInk);
        colors.put(Theme.key_chat_messageTextOut, outInk);
        colors.put(Theme.key_chat_messageLinkIn, r.primary);
        colors.put(Theme.key_chat_messageLinkOut, outInk);
        colors.put(Theme.key_chat_inReplyNameText, r.primary);
        colors.put(Theme.key_chat_outReplyNameText, outInk);
        colors.put(Theme.key_chat_inReplyMessageText, r.onSurface);
        colors.put(Theme.key_chat_outReplyMessageText, outInk);
        colors.put(Theme.key_chat_inReplyMediaMessageText, r.onSurfaceVariant);
        colors.put(Theme.key_chat_outReplyMediaMessageText, withAlpha(outInk, 210));
        colors.put(Theme.key_chat_inQuote, r.primary);
        colors.put(Theme.key_chat_outQuote, outInk);

        colors.put(Theme.key_chat_inTimeText, withAlpha(r.onSurfaceVariant, 200));
        colors.put(Theme.key_chat_inTimeSelectedText, r.onSurfaceVariant);
        colors.put(Theme.key_chat_outTimeText, withAlpha(outInk, 195));
        colors.put(Theme.key_chat_outTimeSelectedText, outInk);
        colors.put(Theme.key_chat_outSentCheck, outInk);
        colors.put(Theme.key_chat_outSentCheckSelected, outInk);
        colors.put(Theme.key_chat_outSentCheckRead, outInk);
        colors.put(Theme.key_chat_outSentCheckReadSelected, outInk);
        colors.put(Theme.key_chat_outSentClock, withAlpha(outInk, 185));
        colors.put(Theme.key_chat_inReplyLine, r.primary);
        colors.put(Theme.key_chat_outReplyLine, outInk);
        colors.put(Theme.key_chat_outReplyLine2, outInk);

        // Voice / Audio waveforms inside bubbles
        colors.put(Theme.key_chat_inVoiceSeekbar, withAlpha(r.onSurfaceVariant, 75));
        colors.put(Theme.key_chat_inVoiceSeekbarFill, r.primary);
        colors.put(Theme.key_chat_outVoiceSeekbar, withAlpha(outInk, 85));
        colors.put(Theme.key_chat_outVoiceSeekbarFill, outInk);
        colors.put(Theme.key_chat_inAudioTitleText, r.primary);
        colors.put(Theme.key_chat_outAudioTitleText, outInk);
        colors.put(Theme.key_chat_outAudioPerformerText, outInk);

        colors.put(Theme.key_profile_actionBackground, r.accentFill);
        colors.put(Theme.key_profile_actionIcon, r.onAccentFill);
        colors.put(Theme.key_profile_actionPressedBackground, blend(r.accentFill, r.onAccentFill, 0.10f));
        colors.put(Theme.key_profile_verifiedCheck, r.onPrimary);
        colors.put(Theme.key_chats_verifiedCheck, r.onPrimary);
        colors.put(Theme.key_switchTrackBlueThumbChecked, r.onAccentFill);
        colors.put(Theme.key_switchTrackBlueThumb, contrastInkFor(r.outline));
        colors.put(Theme.key_chat_inFileProgress, r.onPrimary);
        colors.put(Theme.key_chat_inFileProgressSelected, r.onPrimary);
        colors.put(Theme.key_chat_inAudioProgress, r.onPrimary);
        colors.put(Theme.key_chat_inAudioSelectedProgress, r.onPrimary);
        colors.put(Theme.key_profile_title, r.onSurface);
        colors.put(Theme.key_chat_inFileNameText, r.onSurface);
        colors.put(Theme.key_chat_inAudioPerformerText, r.onSurface);
        colors.put(Theme.key_chat_inAudioPerformerSelectedText, r.onSurface);
        colors.put(Theme.key_profile_status, r.onSurfaceVariant);
        colors.put(Theme.key_profile_tabText, r.onSurfaceVariant);
        colors.put(Theme.key_chat_inFileInfoText, r.onSurfaceVariant);
        colors.put(Theme.key_chat_inFileInfoSelectedText, r.onSurfaceVariant);
        colors.put(Theme.key_chat_inAudioDurationText, r.onSurfaceVariant);
        colors.put(Theme.key_chat_inAudioDurationSelectedText, r.onSurfaceVariant);
        colors.put(Theme.key_chat_emojiPanelIcon, r.onSurfaceVariant);
        colors.put(Theme.key_profile_tabSelector, withAlpha(r.primary, 30));
        colors.put(Theme.key_chats_tabletSelectedOverlay, withAlpha(r.primary, 30));
        colors.put(Theme.key_chat_textSelectBackground, withAlpha(r.primary, 30));
        colors.put(Theme.key_chats_verifiedBackground, r.primary);
        colors.put(Theme.key_chats_draft, r.error);
        colors.put(Theme.key_chats_sentClock, r.primary);
        colors.put(Theme.key_checkbox, r.primary);
        colors.put(Theme.key_progressCircle, r.primary);
        colors.put(Theme.key_contextProgressInner2, r.primary);
        colors.put(Theme.key_chat_inAudioSeekbarFill, r.primary);
        colors.put(Theme.key_chat_inLoader, r.primary);
        colors.put(Theme.key_chat_inLoaderSelected, r.primary);
        colors.put(Theme.key_chat_inFileBackground, r.surfaceContainerHighest);
        colors.put(Theme.key_chat_inFileBackgroundSelected, r.secondaryContainer);
        colors.put(Theme.key_chat_inViaBotNameText, r.primary);
        colors.put(Theme.key_chat_inForwardedNameText, r.primary);
        colors.put(Theme.key_chat_inPreviewLine, r.primary);
        colors.put(Theme.key_chat_inSiteNameText, r.primary);
        colors.put(Theme.key_chat_inContactNameText, r.primary);
        colors.put(Theme.key_chat_inContactPhoneText, r.primary);
        colors.put(Theme.key_chat_inInstant, r.primary);
        colors.put(Theme.key_chat_inMenu, r.primary);
        colors.put(Theme.key_chat_inMenuSelected, r.primary);
        colors.put(Theme.key_chat_emojiPanelStickerSetNameIcon, r.primary);
        colors.put(Theme.key_chat_emojiPanelBackspace, r.primary);
        colors.put(Theme.key_chat_emojiPanelTrendingTitle, r.primary);
        colors.put(Theme.key_chat_addContact, r.primary);
        colors.put(Theme.key_chat_attachActiveTab, r.primary);
        colors.put(Theme.key_chat_botButtonText, r.primary);
        colors.put(Theme.key_chat_inReactionButtonText, r.primary);
        colors.put(Theme.key_chat_outAudioSeekbarFill, outInk);
        colors.put(Theme.key_chat_outAudioDurationText, outInk);
        colors.put(Theme.key_chat_outAudioDurationSelectedText, outInk);
        colors.put(Theme.key_chat_outFileInfoText, outInk);
        colors.put(Theme.key_chat_outFileNameText, outInk);
        colors.put(Theme.key_chat_outFileInfoSelectedText, outInk);
        colors.put(Theme.key_chat_outLoader, outInk);
        colors.put(Theme.key_chat_outLoaderSelected, outInk);
        // Keep the play/pause glyph visibly distinct from the loader disk in
        // outgoing voice notes on light schemes.
        colors.put(Theme.key_chat_outMediaIcon, outBubbleBase);
        colors.put(Theme.key_chat_outMediaIconSelected, outBubbleBase);
        colors.put(Theme.key_chat_outFileBackground, blend(outBubbleBase, outInk, 0.08f));
        colors.put(Theme.key_chat_outFileBackgroundSelected, blend(outBubbleBase, outInk, 0.15f));
        colors.put(Theme.key_chat_outViaBotNameText, outInk);
        colors.put(Theme.key_chat_outForwardedNameText, outInk);
        colors.put(Theme.key_chat_outPreviewLine, outInk);
        colors.put(Theme.key_chat_outSiteNameText, outInk);
        colors.put(Theme.key_chat_outContactNameText, outInk);
        colors.put(Theme.key_chat_outContactPhoneText, outInk);
        colors.put(Theme.key_chat_outInstant, outInk);
        colors.put(Theme.key_chat_outMenu, outInk);
        colors.put(Theme.key_chat_outMenuSelected, outInk);
        colors.put(Theme.key_chat_outAudioPerformerSelectedText, outInk);
        colors.put(Theme.key_chat_outSentClockSelected, outInk);
        colors.put(Theme.key_chat_outReactionButtonText, outInk);
        colors.put(Theme.key_chat_outFileProgress, outBubbleBase);
        colors.put(Theme.key_chat_outFileProgressSelected, outBubbleBase);
        // The play/pause control uses this color for its glyph and progress. Using
        // the outgoing bubble surface here makes the control look like a solid white disk
        // on light themes; use the contrasting foreground as Telegram does.
        colors.put(Theme.key_chat_outAudioProgress, outInk);
        colors.put(Theme.key_chat_outAudioSelectedProgress, outInk);
        colors.put(Theme.key_chat_outAudioSeekbar, withAlpha(outInk, 80));
        colors.put(Theme.key_chat_outAudioSeekbarSelected, withAlpha(outInk, 80));
        colors.put(Theme.key_chat_outVoiceSeekbarSelected, withAlpha(outInk, 80));
        colors.put(Theme.key_chat_inAudioSeekbar, withAlpha(r.primary, 80));
        colors.put(Theme.key_chat_inAudioSeekbarSelected, withAlpha(r.primary, 80));
        colors.put(Theme.key_chat_inVoiceSeekbarSelected, withAlpha(r.primary, 80));

        colors.put(Theme.key_chat_inReactionButtonBackground, r.primary);
        colors.put(Theme.key_chat_inReactionButtonTextSelected, r.onPrimary);
        colors.put(Theme.key_chat_outReactionButtonBackground, outInk);
        colors.put(Theme.key_chat_outReactionButtonTextSelected, outBubbleBase);

        colors.put(Theme.key_dialogLineProgress, r.primary);
        colors.put(Theme.key_contextProgressOuter1, r.primary);
        colors.put(Theme.key_chat_inInstantSelected, r.primary);
        colors.put(Theme.key_chat_unreadMessagesStartText, r.primary);
        colors.put(Theme.key_chat_emojiPanelNewTrending, r.primary);
        colors.put(Theme.key_chat_inlineResultIcon, r.primary);
        colors.put(Theme.key_player_background, r.surfaceContainerHigh);
        colors.put(Theme.key_player_time, r.onSurfaceVariant);
        colors.put(Theme.key_player_buttonActive, r.primary);
        colors.put(Theme.key_files_folderIconBackground, r.primary);
        colors.put(Theme.key_location_sendLocationBackground, r.primary);
        colors.put(Theme.key_location_sendLocationText, r.primary);
        colors.put(Theme.key_location_liveLocationProgress, r.primary);
        colors.put(Theme.key_location_placeLocationBackground, r.primary);
        colors.put(Theme.key_location_actionActiveIcon, r.primary);
        colors.put(Theme.key_dialog_liveLocationProgress, r.primary);
        colors.put(Theme.key_featuredStickers_removeButtonText, r.primary);
        colors.put(Theme.key_featuredStickers_unread, r.primary);
        colors.put(Theme.key_sharedMedia_startStopLoadIcon, r.primary);
        colors.put(Theme.key_groupcreate_cursor, r.primary);
        colors.put(Theme.key_login_progressOuter, r.primary);
        colors.put(Theme.key_picker_enabledButton, r.primary);
        colors.put(Theme.key_picker_badge, r.primary);
        colors.put(Theme.key_chat_botSwitchToInlineText, r.primary);
        colors.put(Theme.key_undo_cancelColor, r.primary);
        colors.put(Theme.key_dialogInputFieldActivated, r.primary);
        colors.put(Theme.key_dialogRoundCheckBox, r.primary);
        colors.put(Theme.key_chat_attachCheckBoxBackground, r.primary);
        colors.put(Theme.key_chat_status, r.primary);
        colors.put(Theme.key_chat_inPreviewInstantText, r.primary);
        colors.put(Theme.key_chat_inContactBackground, r.primary);
        colors.put(Theme.key_chat_fieldOverlayText, r.primary);
        colors.put(Theme.key_featuredStickers_addedIcon, r.primary);
        colors.put(Theme.key_inappPlayerPlayPause, r.primary);
        colors.put(Theme.key_inappPlayerTitle, r.onSurface);
        colors.put(Theme.key_inappPlayerPerformer, r.primary);
        colors.put(Theme.key_inappPlayerClose, r.onSurfaceVariant);
        colors.put(Theme.key_inappPlayerBackground, r.surfaceContainerHigh);
        colors.put(Theme.key_player_progress, r.primary);
        colors.put(Theme.key_player_progressBackground, r.outlineVariant);
        colors.put(Theme.key_player_progressCachedBackground, withAlpha(r.primary, 105));
        colors.put(Theme.key_player_button, r.onSurfaceVariant);
        colors.put(Theme.key_chat_msgIvButtonPrimaryIn, r.primary);
        colors.put(Theme.key_chat_msgIvButtonPrimaryInPressed, r.primary);
        colors.put(Theme.key_chat_msgIvButtonDefaultInlineInText, r.primary);
        colors.put(Theme.key_iv_ab_progress, r.primary);
        colors.put(Theme.key_botKeyboard_button_primary, r.primary);
        colors.put(Theme.key_dialogRoundCheckBoxCheck, r.onPrimary);
        colors.put(Theme.key_chat_attachCheckBoxCheck, r.onPrimary);
        colors.put(Theme.key_chat_inContactIcon, r.onPrimary);
        colors.put(Theme.key_picker_badgeText, r.onPrimary);
        colors.put(Theme.key_chat_inReplyMediaMessageSelectedText, r.onSurfaceVariant);
        colors.put(Theme.key_chat_inAdminSelectedText, r.onSurfaceVariant);
        colors.put(Theme.key_chat_inVenueInfoSelectedText, r.onSurfaceVariant);
        colors.put(Theme.key_chat_outPreviewInstantText, outInk);
        colors.put(Theme.key_chat_outContactBackground, outInk);
        colors.put(Theme.key_chat_outInstantSelected, outInk);
        colors.put(Theme.key_chat_msgIvButtonPrimaryOut, outInk);
        colors.put(Theme.key_chat_msgIvButtonPrimaryOutPressed, outInk);
        colors.put(Theme.key_chat_msgIvButtonDefaultInlineOutText, outInk);
        colors.put(Theme.key_chat_outReplyMediaMessageSelectedText, outInk);
        colors.put(Theme.key_chat_outAdminSelectedText, outInk);
        colors.put(Theme.key_chat_outVenueInfoSelectedText, outInk);
        colors.put(Theme.key_chat_outContactIcon, outBubbleBase);

        // Chat Panels, Composer, GoDown & Emoji Panel
        int compBg = r.composer;
        int compBtn = r.composerIcon;
        int compSend = r.composerSend;
        int compInk = PixelGramConfig.customColorComposerBg == 0 ? r.onSurface : contrastInkFor(compBg);
        colors.put(Theme.key_chat_messagePanelBackground, compBg);
        colors.put(Theme.key_chat_messagePanelText, compInk);
        colors.put(Theme.key_chat_messagePanelHint, PixelGramConfig.customColorComposerBg == 0 ? r.onSurfaceVariant : ((compInk & 0x00FFFFFF) | 0x99000000));
        colors.put(Theme.key_chat_messagePanelIcons, compBtn);
        colors.put(Theme.key_chat_messagePanelSend, compSend);
        colors.put(Theme.key_chat_messagePanelCursor, r.primary);
        colors.put(Theme.key_chat_messagePanelVoiceBackground, compSend);
        colors.put(Theme.key_chat_messagePanelVoicePressed, contrastInkFor(compSend));
        colors.put(Theme.key_chat_recordedVoiceBackground, r.primary);
        colors.put(Theme.key_chat_recordedVoiceDarkerBackground, r.secondary);
        colors.put(Theme.key_chat_recordedVoicePlayPause, r.onPrimary);

        colors.put(Theme.key_chat_topPanelBackground, PixelGramConfig.fullMaterialDesign ? r.surfaceContainerHighest : mainSurface);
        colors.put(Theme.key_chat_topPanelTitle, r.primary);
        colors.put(Theme.key_chat_topPanelMessage, r.onSurfaceVariant);
        colors.put(Theme.key_chat_topPanelLine, r.primary);
        colors.put(Theme.key_chat_topPanelClose, r.onSurfaceVariant);

        colors.put(Theme.key_chat_goDownButton, r.surfaceContainerHigh);
        colors.put(Theme.key_chat_goDownButtonCounter, r.onPrimary);
        colors.put(Theme.key_chat_goDownButtonCounterBackground, r.primary);

        colors.put(Theme.key_chat_emojiPanelBackground, r.surfaceContainerLow);
        colors.put(Theme.key_chat_emojiPanelIconSelected, r.primary);
        colors.put(Theme.key_chat_emojiPanelStickerPackSelectorLine, r.primary);
        colors.put(Theme.key_chat_emojiPanelStickerSetNameHighlight, r.primary);
        colors.put(Theme.key_chat_replyPanelIcons, r.primary);
        colors.put(Theme.key_chat_replyPanelName, r.primary);

        colors.put(Theme.key_chat_compact_background, r.surface);
        colors.put(Theme.key_chat_compact_topicSeparatorText, r.onSurface);
        colors.put(Theme.key_chat_compact_botButtonText, r.onSurface);
        colors.put(Theme.key_chat_compact_pullingDownText, r.onSurface);
        colors.put(Theme.key_chat_compact_topicEmptyText, r.onSurface);
        colors.put(Theme.key_chat_compact_sideButtonIcon, r.onSurface);
        colors.put(Theme.key_chat_compact_spokenWord, r.onSurface);
        colors.put(Theme.key_chat_compact_fadeEdge, r.surface);
        colors.put(Theme.key_chat_compact_fadeMiddle, withAlpha(r.surface, 163));
        colors.put(Theme.key_chat_compact_actionBackground, withAlpha(r.onSurface, 18));
        colors.put(Theme.key_chat_compact_progress, r.primary);
        colors.put(Theme.key_chat_compact_inWaveform, r.primary);
        colors.put(Theme.key_chat_compact_inTranscribeButton, r.primary);
        colors.put(Theme.key_chat_compact_reactionBackgroundSelected, r.primary);
        colors.put(Theme.key_chat_compact_reactionTextSelected, r.onPrimary);
        colors.put(Theme.key_chat_compact_reactionBackground, withAlpha(r.primary, 32));
        colors.put(Theme.key_chat_compact_inTimeText, r.onSurfaceVariant);
        colors.put(Theme.key_chat_compact_replyText, r.onSurfaceVariant);
        colors.put(Theme.key_chat_compact_inAudioDuration, r.onSurfaceVariant);
        colors.put(Theme.key_chat_compact_outBackground, outBubbleBase);
        colors.put(Theme.key_chat_compact_outCheck, outInk);
        colors.put(Theme.key_chat_compact_outReplyLine, outInk);
        colors.put(Theme.key_chat_compact_outReplyText, outInk);
        colors.put(Theme.key_chat_compact_outTranscribeButton, outInk);
        colors.put(Theme.key_chat_compact_outTimeText, withAlpha(outInk, 204));
        colors.put(Theme.key_chat_compact_outSecondaryText, withAlpha(outInk, 204));
        colors.put(Theme.key_chat_compact_outReplyBackground, withAlpha(outInk, 35));
        colors.put(Theme.key_chat_compact_outAccentLight, withAlpha(outInk, 35));
        colors.put(Theme.key_chat_compact_outAccentBorder, withAlpha(outInk, 64));
        colors.put(Theme.key_chat_compact_inWaveformBackground, withAlpha(r.onSurface, 80));
        colors.put(Theme.key_chat_compact_reactionText, r.onSurface);
        colors.put(Theme.key_chat_compact_actionText, r.onSurface);
        colors.put(Theme.key_chat_compact_actionIcon, r.onSurface);
        colors.put(Theme.key_chat_compact_outAccent, outInk);
        colors.put(Theme.key_chat_compact_outAccentFill, outInk);
        colors.put(Theme.key_chat_compact_outAccentIcon, outBubbleBase);
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }

    private static int blend(int c1, int c2, float ratio) {
        float inv = 1f - ratio;
        return Color.argb(
                Math.round(Color.alpha(c1) * inv + Color.alpha(c2) * ratio),
                Math.round(Color.red(c1) * inv + Color.red(c2) * ratio),
                Math.round(Color.green(c1) * inv + Color.green(c2) * ratio),
                Math.round(Color.blue(c1) * inv + Color.blue(c2) * ratio)
        );
    }
}
