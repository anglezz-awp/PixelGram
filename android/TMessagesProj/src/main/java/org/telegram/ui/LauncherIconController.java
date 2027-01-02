package org.telegram.ui;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.R;

public class LauncherIconController {
    public static void tryFixLauncherIconIfNeeded() {
        for (LauncherIcon icon : LauncherIcon.values()) {
            if (isEnabled(icon)) {
                return;
            }
        }

        setIcon(LauncherIcon.DEFAULT);
    }

    public static boolean isEnabled(LauncherIcon icon) {
        Context ctx = ApplicationLoader.applicationContext;
        int i = ctx.getPackageManager().getComponentEnabledSetting(icon.getComponentName(ctx));
        return i == PackageManager.COMPONENT_ENABLED_STATE_ENABLED || i == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && icon == LauncherIcon.DEFAULT;
    }

    private static volatile LauncherIcon cachedCurrentIcon = null;

    public static LauncherIcon getCurrentIcon() {
        LauncherIcon cached = cachedCurrentIcon;
        if (cached != null) {
            return cached;
        }
        try {
            for (LauncherIcon icon : LauncherIcon.values()) {
                if (isEnabled(icon)) {
                    cachedCurrentIcon = icon;
                    return icon;
                }
            }
        } catch (Throwable ignored) {
        }
        return LauncherIcon.DEFAULT;
    }

    public static int getNotificationIconRes() {
        return R.drawable.notification;
    }

    public static int getNotificationColor() {
        try {
            LauncherIcon current = getCurrentIcon();
            boolean isThemeDynamicIcon = current == LauncherIcon.DEFAULT || current.key.startsWith("Theme");
            if (!isThemeDynamicIcon) {
                return current.notificationColor | 0xFF000000;
            }
            if (org.pixelgram.PixelGramConfig.usesMaterialColors()) {
                int color = org.pixelgram.ui.M3SchemeGenerator.getCurrentRoles(
                        org.telegram.ui.ActionBar.Theme.isCurrentThemeDark()).primary;
                if (color != 0) {
                    return color | 0xFF000000;
                }
            }
            if (org.pixelgram.PixelGramConfig.uiThemedIcon) {
                int accent = org.telegram.ui.ActionBar.Theme.getColor(
                        org.telegram.ui.ActionBar.Theme.key_chats_actionBackground);
                if (accent != 0) {
                    return accent | 0xFF000000;
                }
            }
            return current.notificationColor | 0xFF000000;
        } catch (Throwable ignored) {
        }
        return 0xff2aabee;
    }

    public static void setIcon(LauncherIcon icon) {
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null || icon == null) {
            return;
        }
        cachedCurrentIcon = icon;
        if (isEnabled(icon)) {
            return;
        }
        PackageManager pm = ctx.getPackageManager();
        for (LauncherIcon i : LauncherIcon.values()) {
            try {
                pm.setComponentEnabledSetting(i.getComponentName(ctx), i == icon ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED :
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
            } catch (Throwable ignored) {
            }
        }
    }

    private static volatile LauncherIcon pendingIcon = null;

    public static void flushPendingIcon() {
        LauncherIcon p = pendingIcon;
        if (p != null) {
            pendingIcon = null;
            setIcon(p);
        }
    }

    public static void applyThemedIcon(boolean isDark, int seedArgb) {
        try {
            pendingIcon = resolveThemedIcon(isDark, seedArgb);
        } catch (Throwable ignored) {
        }
    }

    private static LauncherIcon resolveThemedIcon(boolean isDark, int seedArgb) {
        if (!org.pixelgram.PixelGramConfig.uiThemedIcon) {
            return LauncherIcon.DEFAULT;
        }
        int effectiveColor = seedArgb;
        if (!org.pixelgram.PixelGramConfig.usesMaterialColors()) {
            int barColor = org.telegram.ui.ActionBar.Theme.getColor(
                    org.telegram.ui.ActionBar.Theme.key_chats_actionBackground);
            if (barColor == 0) {
                barColor = org.telegram.ui.ActionBar.Theme.getColor(
                        org.telegram.ui.ActionBar.Theme.key_actionBarDefault);
            }
            if (barColor != 0) {
                effectiveColor = barColor;
            }
        }
        float[] hsv = new float[3];
        android.graphics.Color.colorToHSV(effectiveColor | 0xFF000000, hsv);
        float hue = hsv[0];
        float sat = hsv[1];
        if (org.pixelgram.PixelGramConfig.usesMaterialColors() && isDark
                && org.pixelgram.PixelGramConfig.m3Variant == org.pixelgram.ui.M3SchemeGenerator.VARIANT_OLED
                && sat < 0.14f) {
            return LauncherIcon.THEME_OLED_DARK;
        }
        if (org.pixelgram.PixelGramConfig.usesMaterialColors()
                && org.pixelgram.PixelGramConfig.m3Variant == org.pixelgram.ui.M3SchemeGenerator.VARIANT_MONOCHROME) {
            return isDark ? LauncherIcon.THEME_NEUTRAL_DARK : LauncherIcon.THEME_NEUTRAL_LIGHT;
        }
        if (sat < 0.14f) {
            return isDark ? LauncherIcon.THEME_NEUTRAL_DARK : LauncherIcon.THEME_NEUTRAL_LIGHT;
        } else if (hue >= 72f && hue < 175f) {
            return isDark ? LauncherIcon.THEME_MINT_DARK : LauncherIcon.THEME_MINT_LIGHT;
        } else if (hue >= 175f && hue < 252f) {
            return isDark ? LauncherIcon.THEME_BLUE_DARK : LauncherIcon.THEME_BLUE_LIGHT;
        } else if (hue >= 252f && hue < 322f) {
            return isDark ? LauncherIcon.THEME_LAVENDER_DARK : LauncherIcon.THEME_LAVENDER_LIGHT;
        } else if (hue >= 28f && hue < 72f) {
            return isDark ? LauncherIcon.THEME_GOLD_DARK : LauncherIcon.THEME_GOLD_LIGHT;
        } else {
            return isDark ? LauncherIcon.THEME_CORAL_DARK : LauncherIcon.THEME_CORAL_LIGHT;
        }
    }

    public enum LauncherIcon {
        DEFAULT("DefaultIcon", R.drawable.icon_background_sa, R.mipmap.icon_foreground_sa, R.string.AppIconDefault, false, 0xff2aabee),
        VINTAGE("VintageIcon", R.drawable.icon_6_background_sa, R.mipmap.icon_6_foreground_sa, R.string.AppIconVintage, false, 0xff3b5998),
        AQUA("AquaIcon", R.drawable.icon_4_background_sa, R.mipmap.icon_foreground_sa, R.string.AppIconAqua, false, 0xff00acc1),
        PREMIUM("PremiumIcon", R.drawable.icon_3_background_sa, R.mipmap.icon_3_foreground_sa, R.string.AppIconPremium, true, 0xff9b51e0),
        TURBO("TurboIcon", R.drawable.icon_5_background_sa, R.mipmap.icon_5_foreground_sa, R.string.AppIconTurbo, true, 0xffff6d00),
        NOX("NoxIcon", R.mipmap.icon_2_background_sa, R.mipmap.icon_foreground_sa, R.string.AppIconNox, true, 0xff2c2c34),
        THEME_BLUE_LIGHT("ThemeBlueLight", R.drawable.icon_theme_blue_light_bg, R.mipmap.icon_foreground_sa, R.string.AppIconDefault, false, 0xff2b7de9),
        THEME_LAVENDER_LIGHT("ThemeLavenderLight", R.drawable.icon_theme_lavender_light_bg, R.mipmap.icon_foreground_sa, R.string.AppIconDefault, false, 0xff8e63d2),
        THEME_MINT_LIGHT("ThemeMintLight", R.drawable.icon_theme_mint_light_bg, R.mipmap.icon_foreground_sa, R.string.AppIconDefault, false, 0xff2fa876),
        THEME_CORAL_LIGHT("ThemeCoralLight", R.drawable.icon_theme_coral_light_bg, R.mipmap.icon_foreground_sa, R.string.AppIconDefault, false, 0xffe55365),
        THEME_GOLD_LIGHT("ThemeGoldLight", R.drawable.icon_theme_gold_light_bg, R.mipmap.icon_foreground_sa, R.string.AppIconDefault, false, 0xffd69e2e),
        THEME_NEUTRAL_LIGHT("ThemeNeutralLight", R.drawable.icon_theme_neutral_light_bg, R.mipmap.icon_foreground_sa, R.string.AppIconDefault, false, 0xff606770),
        THEME_BLUE_DARK("ThemeBlueDark", R.drawable.icon_theme_blue_dark_bg, R.mipmap.icon_foreground_sa, R.string.AppIconDefault, false, 0xff4a90e2),
        THEME_LAVENDER_DARK("ThemeLavenderDark", R.drawable.icon_theme_lavender_dark_bg, R.mipmap.icon_foreground_sa, R.string.AppIconDefault, false, 0xffb69df8),
        THEME_MINT_DARK("ThemeMintDark", R.drawable.icon_theme_mint_dark_bg, R.mipmap.icon_foreground_sa, R.string.AppIconDefault, false, 0xff6dd5a3),
        THEME_CORAL_DARK("ThemeCoralDark", R.drawable.icon_theme_coral_dark_bg, R.mipmap.icon_foreground_sa, R.string.AppIconDefault, false, 0xfff28b96),
        THEME_GOLD_DARK("ThemeGoldDark", R.drawable.icon_theme_gold_dark_bg, R.mipmap.icon_foreground_sa, R.string.AppIconDefault, false, 0xffe8c060),
        THEME_NEUTRAL_DARK("ThemeNeutralDark", R.drawable.icon_theme_neutral_dark_bg, R.mipmap.icon_foreground_sa, R.string.AppIconDefault, false, 0xff8e949d),
        THEME_OLED_DARK("ThemeOledDark", R.drawable.icon_theme_oled_dark_bg, R.mipmap.icon_foreground_sa, R.string.AppIconDefault, false, 0xff1c1c1e);

        public final String key;
        public final int background;
        public final int foreground;
        public final int title;
        public final boolean premium;
        public final int notificationColor;

        private ComponentName componentName;

        public ComponentName getComponentName(Context ctx) {
            if (componentName == null) {
                componentName = new ComponentName(ctx.getPackageName(), "org.telegram.messenger." + key);
            }
            return componentName;
        }

        LauncherIcon(String key, int background, int foreground, int title, boolean premium, int notificationColor) {
            this.key = key;
            this.background = background;
            this.foreground = foreground;
            this.title = title;
            this.premium = premium;
            this.notificationColor = notificationColor;
        }
    }
}
