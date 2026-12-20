package org.pixelgram.ui;

import org.pixelgram.PixelGramConfig;

/** Material type scale and shape sizes, in logical units. Keep Telegram defaults in classic mode. */
public final class M3Tokens {
    private M3Tokens() {}

    public static final int CORNER_SMALL = 8;
    public static final int CORNER_MEDIUM = 12;
    public static final int CORNER_LARGE = 16;
    public static final int CORNER_EXTRA_LARGE = 28;
    public static final int HEADLINE_SMALL = 24;
    public static final int TITLE_MEDIUM = 16;
    public static final int BODY_MEDIUM = 14;
    public static final int LABEL_LARGE = 14;

    public static int size(int material, int classic) {
        return PixelGramConfig.fullMaterialDesign ? material : classic;
    }

    public static float size(int material, float classic) {
        return PixelGramConfig.fullMaterialDesign ? material : classic;
    }
}
