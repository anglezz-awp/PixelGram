package org.pixelgram.ui;

import android.content.Context;
import android.graphics.Color;
import android.os.Build;
import android.util.SparseIntArray;

import org.pixelgram.PixelGramConfig;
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

    public static final class Roles {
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

    public static int resolveEffectiveSeed() {
        if (PixelGramConfig.m3UseSystemAccent && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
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

    public static Roles generateRoles(int seedArgb, boolean isDark, int variant, double contrast) {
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
                    adaptPrimaryToSeed(r, sourceHct, true, variant);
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
                    adaptPrimaryToSeed(r, sourceHct, false, variant);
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
        adaptPrimaryToSeed(r, sourceHct, isDark, variant);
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

    private static void adaptPrimaryToSeed(Roles r, Hct sourceHct, boolean isDark, int variant) {
        if (variant == VARIANT_MONOCHROME || variant == VARIANT_NEUTRAL) {
            return;
        }
        double chroma = sourceHct.getChroma();
        double tone = sourceHct.getTone();
        double pChroma = Math.max(8.0, Math.min(84.0, chroma));
        double pTone = isDark
                ? Math.max(66.0, Math.min(90.0, 78.0 + (tone - 55.0) * 0.22))
                : Math.max(28.0, Math.min(58.0, 42.0 + (tone - 55.0) * 0.22));
        r.primary = Hct.from(sourceHct.getHue(), pChroma, pTone).toInt();
        r.onPrimary = contrastInkFor(r.primary);

        double cChroma = Math.max(6.0, Math.min(64.0, chroma * 0.72));
        double cTone = isDark
                ? Math.max(18.0, Math.min(38.0, 26.0 + (tone - 55.0) * 0.14))
                : Math.max(80.0, Math.min(95.0, 88.0 + (tone - 55.0) * 0.08));
        r.primaryContainer = Hct.from(sourceHct.getHue(), cChroma, cTone).toInt();
        r.onPrimaryContainer = contrastInkFor(r.primaryContainer);
    }

    public static Roles getCurrentRoles(boolean isDark) {
        Roles r = generateRoles(resolveEffectiveSeed(), isDark, PixelGramConfig.m3Variant, PixelGramConfig.m3ContrastLevel);
        boolean isYougramDark = isDark && PixelGramConfig.uiInterfaceStyle == 1
                && PixelGramConfig.m3Variant != VARIANT_OLED
                && PixelGramConfig.m3Variant != VARIANT_MONOCHROME;
        if (isYougramDark) {
            // Yougram Dark: crisp slate-navy canvas (#0B0F15) + #151B24 cards + user's chosen theme colors
            r.surfaceContainerLowest = blend(0xFF070A0E, r.primary, 0.04f);
            r.surfaceContainerLow = blend(0xFF0B0F15, r.primary, 0.05f);
            r.surface = blend(0xFF0B0F15, r.primary, 0.05f);
            r.surfaceDim = blend(0xFF090D12, r.primary, 0.05f);
            r.surfaceBright = blend(0xFF1A222E, r.primary, 0.08f);
            r.surfaceContainer = blend(0xFF151B24, r.primary, 0.08f);
            r.surfaceContainerHigh = blend(0xFF1C2430, r.primary, 0.10f);
            r.surfaceContainerHighest = blend(0xFF232C3A, r.primary, 0.12f);
            boolean defaultYougramBlue = (PixelGramConfig.m3SeedColor & 0xFFFFFF) == 0x5FA8EA
                    && PixelGramConfig.m3Variant == VARIANT_TONAL_SPOT;
            if (defaultYougramBlue) {
                r.primary = blend(r.primary, 0xFF72B5F2, 0.42f);
                r.onPrimary = 0xFF061B2E;
                r.primaryContainer = blend(0xFF174F7B, r.primary, 0.28f);
                r.secondaryContainer = blend(0xFF1F3245, r.primary, 0.22f);
            } else {
                r.primaryContainer = blend(0xFF151F2B, r.primary, 0.46f);
                r.secondaryContainer = blend(0xFF18222F, r.secondary, 0.34f);
                r.onPrimary = contrastInkFor(r.primary);
            }
            r.onSurface = 0xFFF2F5FA;
            r.onSurfaceVariant = 0xFFAAB4C4;
            r.onPrimaryContainer = 0xFFFFFFFF;
            r.onSecondaryContainer = 0xFFEAF2FA;
            r.outline = blend(0xFF2D394A, r.primary, 0.18f);
            r.outlineVariant = blend(0xFF1E2734, r.primary, 0.14f);
        } else if (PixelGramConfig.m3Variant != VARIANT_OLED && PixelGramConfig.m3Variant != VARIANT_MONOCHROME) {
            if (isDark) {
                // Balanced dark slate + clear accent personality & guaranteed text legibility
                r.surfaceContainerLowest = blend(0xFF0A0D12, r.primary, 0.06f);
                r.surfaceContainerLow = blend(0xFF0E1218, r.primary, 0.08f);
                r.surface = blend(0xFF121720, r.primary, 0.09f);
                r.surfaceDim = blend(0xFF0C1016, r.primary, 0.07f);
                r.surfaceBright = blend(0xFF1E2633, r.primary, 0.12f);
                r.surfaceContainer = blend(0xFF181F2A, r.primary, 0.12f);
                r.surfaceContainerHigh = blend(0xFF212A37, r.primary, 0.15f);
                r.surfaceContainerHighest = blend(0xFF2B3544, r.primary, 0.18f);
                r.primaryContainer = blend(0xFF192434, r.primary, 0.45f);
                r.onPrimaryContainer = contrastInkFor(r.primaryContainer);
                r.onPrimary = contrastInkFor(r.primary);
                r.onSurface = 0xFFF2F5FA;
                r.onSurfaceVariant = 0xFFAAB4C4;
            } else {
                // Crisp Day hierarchy: clean lifted cards over softly tinted canvas (never muddy cream)
                r.surface = blend(0xFFF6F8FC, r.primary, 0.045f);
                r.surfaceDim = blend(0xFFE7ECF3, r.primary, 0.08f);
                r.surfaceBright = 0xFFFFFFFF;
                r.surfaceContainerLowest = 0xFFFFFFFF;
                r.surfaceContainerLow = blend(0xFFEEF2F7, r.primary, 0.07f);
                r.surfaceContainer = blend(0xFFFFFFFF, r.primary, 0.025f);
                r.surfaceContainerHigh = blend(0xFFF1F5FA, r.primary, 0.085f);
                r.surfaceContainerHighest = blend(0xFFE3EAF4, r.primary, 0.12f);
                r.primaryContainer = blend(r.primaryContainer, r.primary, 0.14f);
                r.onPrimaryContainer = contrastInkFor(r.primaryContainer);
                r.onPrimary = contrastInkFor(r.primary);
                r.onSurface = 0xFF141820;
                r.onSurfaceVariant = 0xFF535D6B;
            }
        }
        if (PixelGramConfig.customColorPrimary != 0) {
            r.primary = PixelGramConfig.customColorPrimary | 0xFF000000;
            r.onPrimary = contrastInkFor(r.primary);
        }
        if (PixelGramConfig.customColorActionBarBg != 0) {
            r.surface = PixelGramConfig.customColorActionBarBg | 0xFF000000;
        }
        if (PixelGramConfig.customColorActionBarFg != 0) {
            r.onSurface = PixelGramConfig.customColorActionBarFg | 0xFF000000;
        }
        if (PixelGramConfig.customColorCardBg != 0) {
            r.surfaceContainer = PixelGramConfig.customColorCardBg | 0xFF000000;
        }
        if (PixelGramConfig.customColorOutBubble != 0) {
            r.primaryContainer = PixelGramConfig.customColorOutBubble | 0xFF000000;
            r.onPrimaryContainer = PixelGramConfig.customColorOutBubbleText != 0
                    ? (PixelGramConfig.customColorOutBubbleText | 0xFF000000)
                    : contrastInkFor(r.primaryContainer);
        } else if (PixelGramConfig.customColorOutBubbleText != 0) {
            r.onPrimaryContainer = PixelGramConfig.customColorOutBubbleText | 0xFF000000;
        }
        if (PixelGramConfig.customColorInBubble != 0) {
            r.surfaceContainerHigh = PixelGramConfig.customColorInBubble | 0xFF000000;
        }
        return r;
    }

    public static int contrastInkFor(int bgArgb) {
        double lum = (0.299 * Color.red(bgArgb) + 0.587 * Color.green(bgArgb) + 0.114 * Color.blue(bgArgb)) / 255.0;
        return lum > 0.58 ? 0xFF111111 : 0xFFFFFFFF;
    }

    public static void applyToThemeColors(SparseIntArray colors, boolean isDark) {
        if (!PixelGramConfig.m3Enabled) {
            return;
        }
        if (colors == null) {
            return;
        }
        Roles r = getCurrentRoles(isDark);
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
        colors.put(Theme.key_dialogFloatingButton, r.primary);
        colors.put(Theme.key_dialogFloatingIcon, r.onPrimary);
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
        colors.put(Theme.key_divider, withAlpha(r.outlineVariant, 96));
        colors.put(Theme.key_listSelector, withAlpha(r.onSurface, 22));

        // TopAppBar & Native Navigation Bars
        int abBg = PixelGramConfig.customColorActionBarBg != 0
                ? (PixelGramConfig.customColorActionBarBg | 0xFF000000)
                : r.surface;
        int abFg = PixelGramConfig.customColorActionBarFg != 0 ? (PixelGramConfig.customColorActionBarFg | 0xFF000000) : r.onSurface;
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

        colors.put(Theme.key_glass_targetMainTabs, r.surfaceContainer);
        colors.put(Theme.key_glass_targetMainTopPanel, mainSurface);
        colors.put(Theme.key_glass_tabSelected, r.primary);
        colors.put(Theme.key_glass_tabSelectedText, r.primary);
        colors.put(Theme.key_glass_tabUnselected, r.onSurfaceVariant);
        colors.put(Theme.key_glass_defaultIcon, r.onSurfaceVariant);
        colors.put(Theme.key_glass_defaultText, r.onSurfaceVariant);

        // Chats List & Navigation Elements
        int badgeColor = PixelGramConfig.customColorBadge != 0 ? (PixelGramConfig.customColorBadge | 0xFF000000) : r.primary;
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
        colors.put(Theme.key_chats_actionBackground, PixelGramConfig.customColorPrimary != 0 ? r.primary : r.primaryContainer);
        colors.put(Theme.key_chats_actionPressedBackground, r.secondaryContainer);
        colors.put(Theme.key_chats_actionIcon, PixelGramConfig.customColorPrimary != 0 ? r.onPrimary : r.onPrimaryContainer);
        colors.put(Theme.key_chats_unreadCounter, badgeColor);
        colors.put(Theme.key_chats_unreadCounterText, contrastInkFor(badgeColor));
        colors.put(Theme.key_chats_archiveBackground, r.surfaceContainerHigh);
        colors.put(Theme.key_chats_archivePullDownBackgroundActive, r.primary);
        colors.put(Theme.key_chats_archiveText, r.onSurfaceVariant);

        // Controls (Switches, Checkboxes, Radios, Primary Buttons)
        colors.put(Theme.key_switchTrack, r.outline);
        colors.put(Theme.key_switchTrackChecked, r.primary);
        colors.put(Theme.key_switchTrackBlue, r.outline);
        colors.put(Theme.key_switchTrackBlueChecked, r.primary);
        colors.put(Theme.key_switch2TrackChecked, r.primary);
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
        int inBubbleBase = (PixelGramConfig.uiInterfaceStyle == 1 && isDark) ? r.surfaceContainer : r.surfaceContainerHigh;
        int outBubbleBase = r.primaryContainer;
        int outGrad1 = blend(outBubbleBase, r.secondaryContainer, 0.18f);
        int outGrad2 = outBubbleBase;
        int outGrad3 = blend(outBubbleBase, r.primary, isDark ? 0.16f : 0.06f);

        colors.put(Theme.key_chat_inBubble, inBubbleBase);
        colors.put(Theme.key_chat_inBubbleSelected, blend(r.surfaceContainerHigh, r.primary, 0.12f));
        colors.put(Theme.key_chat_inBubbleShadow, withAlpha(r.outlineVariant, 48));
        colors.put(Theme.key_chat_outBubble, outBubbleBase);
        colors.put(Theme.key_chat_outBubbleGradient1, outGrad1);
        colors.put(Theme.key_chat_outBubbleGradient2, outGrad2);
        colors.put(Theme.key_chat_outBubbleGradient3, outGrad3);
        colors.put(Theme.key_chat_outBubbleGradientAnimated, 0);
        colors.put(Theme.key_chat_outBubbleSelected, blend(outBubbleBase, r.primary, 0.16f));
        colors.put(Theme.key_chat_outBubbleShadow, withAlpha(r.primary, 48));

        int outInk = r.onPrimaryContainer;
        colors.put(Theme.key_chat_messageTextIn, r.onSurface);
        colors.put(Theme.key_chat_messageTextOut, outInk);
        colors.put(Theme.key_chat_messageLinkIn, r.primary);
        colors.put(Theme.key_chat_messageLinkOut, r.primary);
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
        colors.put(Theme.key_chat_outSentCheck, r.primary);
        colors.put(Theme.key_chat_outSentCheckSelected, outInk);
        colors.put(Theme.key_chat_outSentCheckRead, r.primary);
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

        // Chat Panels, Composer, GoDown & Emoji Panel
        int compBg = PixelGramConfig.customColorComposerBg != 0
                ? (PixelGramConfig.customColorComposerBg | 0xFF000000)
                : r.surfaceContainer;
        int compBtn = PixelGramConfig.customColorComposerBtn != 0 ? (PixelGramConfig.customColorComposerBtn | 0xFF000000) : r.onSurfaceVariant;
        int compSend = PixelGramConfig.customColorComposerBtn != 0 ? (PixelGramConfig.customColorComposerBtn | 0xFF000000) : r.primary;
        colors.put(Theme.key_chat_messagePanelBackground, compBg);
        colors.put(Theme.key_chat_messagePanelText, r.onSurface);
        colors.put(Theme.key_chat_messagePanelHint, r.onSurfaceVariant);
        colors.put(Theme.key_chat_messagePanelIcons, compBtn);
        colors.put(Theme.key_chat_messagePanelSend, compSend);
        colors.put(Theme.key_chat_messagePanelCursor, r.primary);
        colors.put(Theme.key_chat_messagePanelVoiceBackground, compSend);
        colors.put(Theme.key_chat_messagePanelVoicePressed, r.onPrimary);
        colors.put(Theme.key_chat_recordedVoiceBackground, r.primary);
        colors.put(Theme.key_chat_recordedVoiceDarkerBackground, r.secondary);
        colors.put(Theme.key_chat_recordedVoicePlayPause, r.onPrimary);

        colors.put(Theme.key_chat_topPanelBackground, mainSurface);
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

        colors.put(Theme.key_chat_compact_background, compBg);
        colors.put(Theme.key_chat_compact_actionText, r.onSurface);
        colors.put(Theme.key_chat_compact_actionIcon, r.onSurface);
        colors.put(Theme.key_chat_compact_outAccent, r.primary);
        colors.put(Theme.key_chat_compact_outAccentFill, r.primary);
        colors.put(Theme.key_chat_compact_outAccentIcon, r.onPrimary);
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
