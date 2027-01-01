package org.pixelgram.ui;

import android.graphics.Color;

import org.pixelgram.PixelGramConfig;

/**
 * Official Google Material 3 / Material 3 Expressive design tokens
 * (md.sys.shape, md.sys.elevation, md.sys.typescale, md.sys.state, md.comp.*).
 * Keep Telegram defaults in classic mode.
 */
public final class M3Tokens {
    private M3Tokens() {}

    // md.sys.shape.corner.* (dp)
    public static final int CORNER_NONE = 0;
    public static final int CORNER_EXTRA_SMALL = 4;
    public static final int CORNER_SMALL = 8;
    public static final int CORNER_MEDIUM = 12;
    public static final int CORNER_LARGE = 16;
    public static final int CORNER_LARGE_INCREASED = 20;
    public static final int CORNER_EXTRA_LARGE = 28;
    public static final int CORNER_EXTRA_LARGE_INCREASED = 32;
    public static final int CORNER_EXTRA_EXTRA_LARGE = 48;

    // md.sys.elevation.level* (dp)
    public static final int ELEVATION_LEVEL_0 = 0;
    public static final int ELEVATION_LEVEL_1 = 1;
    public static final int ELEVATION_LEVEL_2 = 3;
    public static final int ELEVATION_LEVEL_3 = 6;
    public static final int ELEVATION_LEVEL_4 = 8;
    public static final int ELEVATION_LEVEL_5 = 12;

    // md.sys.typescale.* (sp)
    public static final int HEADLINE_SMALL = 24;
    public static final int TITLE_LARGE = 22;
    public static final int TITLE_MEDIUM = 16;
    public static final int TITLE_SMALL = 14;
    public static final int BODY_LARGE = 16;
    public static final int BODY_MEDIUM = 14;
    public static final int LABEL_LARGE = 14;
    public static final int LABEL_MEDIUM = 12;

    // md.sys.state.* layer opacities (0..255)
    public static final int STATE_HOVER_ALPHA = 20;    // 8%
    public static final int STATE_FOCUS_ALPHA = 26;    // 10%
    public static final int STATE_PRESSED_ALPHA = 26;  // 10%
    public static final int STATE_DRAGGED_ALPHA = 41;  // 16%
    public static final int OUTLINE_HAIRLINE_ALPHA = 46; // 18%

    // md.comp.floating-toolbar / floating chat chrome (dp)
    public static final int CHAT_BAR_HORIZONTAL_INSET = 10;
    public static final int CHAT_BAR_VERTICAL_INSET = 4;
    public static final int CHAT_HEADER_RADIUS = CORNER_EXTRA_LARGE; // 28dp
    public static final int CHAT_PANEL_RADIUS = CORNER_LARGE_INCREASED; // 20dp
    public static final int CHAT_PANEL_GAP = 4;

    // GCam / Pixel Camera M3 Expressive tokens (dp)
    public static final int GCAM_SIDE_BTN_SIZE = 52;
    public static final int GCAM_SIDE_BTN_RADIUS = CORNER_LARGE; // 16dp squircle
    public static final int GCAM_SHUTTER_OUTER = 68;
    public static final int GCAM_SHUTTER_INNER = 54;
    public static final int GCAM_STOP_SQUARE = 22;
    public static final int GCAM_STOP_RADIUS = CORNER_SMALL; // 8dp

    public static int size(int material, int classic) {
        return PixelGramConfig.useMaterialControls() ? material : classic;
    }

    public static float size(int material, float classic) {
        return PixelGramConfig.useMaterialControls() ? material : classic;
    }

    public static int withAlpha(int color, int alpha) {
        return Color.argb(Math.max(0, Math.min(255, alpha)), Color.red(color), Color.green(color), Color.blue(color));
    }
}
