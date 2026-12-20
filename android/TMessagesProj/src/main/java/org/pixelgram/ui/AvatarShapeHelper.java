package org.pixelgram.ui;

import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.LruCache;

import androidx.graphics.shapes.CornerRounding;
import androidx.graphics.shapes.RoundedPolygon;
import androidx.graphics.shapes.ShapesKt;
import androidx.graphics.shapes.Shapes_androidKt;

import org.pixelgram.PixelGramConfig;
import org.telegram.messenger.AndroidUtilities;

/**
 * Renders the 7 Material 3 avatar shapes (Custom, Circle, Squircle, Cookie,
 * Sunflower, Clover, Hexagon) and authentic Material 3 Expressive scalloped badges
 * backed by androidx.graphics.shapes.
 */
public final class AvatarShapeHelper {

    public static final int SHAPE_CUSTOM = 0;
    public static final int SHAPE_CIRCLE = 1;
    public static final int SHAPE_SQUIRCLE = 2;
    public static final int SHAPE_COOKIE = 3;
    public static final int SHAPE_SUNFLOWER = 4;
    public static final int SHAPE_CLOVER = 5;
    public static final int SHAPE_HEXAGON = 6;

    private static final int KIND_BADGE_SUNNY_8 = 108;
    private static final int KIND_BADGE_COOKIE_10 = 110;
    private static final int KIND_BADGE_BURST_12 = 112;

    private static final int STEPS = 96;
    private static final LruCache<Long, Path> PATH_CACHE = new LruCache<>(96);
    private static final ThreadLocal<Path> TMP_PATH = new ThreadLocal<Path>() {
        @Override
        protected Path initialValue() {
            return new Path();
        }
    };

    private static RoundedPolygon normCookie9;
    private static RoundedPolygon normCookie12;
    private static RoundedPolygon normClover4;
    private static RoundedPolygon normSunny8;
    private static RoundedPolygon normCookie10;
    private static RoundedPolygon normBurst12;

    private AvatarShapeHelper() {
    }

    public static void clearCache() {
        PATH_CACHE.evictAll();
    }

    public static boolean isCustomShapeActive() {
        return PixelGramConfig.avatarShape != SHAPE_CIRCLE;
    }

    public static boolean isCircularAvatar(RectF rect, int[] roundRadius, boolean isRoundVideo) {
        if (rect == null || roundRadius == null || roundRadius.length == 0 || isRoundVideo) {
            return false;
        }
        float w = rect.width();
        float h = rect.height();
        if (w < AndroidUtilities.dp(24) || Math.abs(w - h) > 2.5f) {
            return false;
        }
        return roundRadius[0] >= w * 0.44f;
    }

    public static boolean drawAvatarShape(
            Canvas canvas,
            float left,
            float top,
            float right,
            float bottom,
            Paint paint
    ) {
        int shape = PixelGramConfig.avatarShape;
        if (shape == SHAPE_CIRCLE || canvas == null || paint == null) {
            return false;
        }

        float w = right - left;
        float h = bottom - top;
        if (w <= 0f || h <= 0f) {
            return false;
        }

        if (shape == SHAPE_CUSTOM) {
            float pct = Math.max(0, Math.min(50, PixelGramConfig.avatarCornerRadius));
            float r = Math.min(w, h) * (pct / 100f);
            AndroidUtilities.rectTmp.set(left, top, right, bottom);
            if (r <= 0.5f) {
                canvas.drawRect(AndroidUtilities.rectTmp, paint);
            } else {
                canvas.drawRoundRect(AndroidUtilities.rectTmp, r, r, paint);
            }
            return true;
        }

        int sizePx = Math.max(4, Math.round(Math.min(w, h)));
        long key = (((long) shape) << 32) | (sizePx & 0xFFFFFFFFL);
        Path cached = PATH_CACHE.get(key);
        if (cached == null) {
            cached = buildNormalizedShapePath(shape, sizePx);
            PATH_CACHE.put(key, cached);
        }

        Path drawPath = TMP_PATH.get();
        drawPath.set(cached);
        drawPath.offset(left + (w - sizePx) * 0.5f, top + (h - sizePx) * 0.5f);
        canvas.drawPath(drawPath, paint);
        return true;
    }

    /**
     * Draws a Material 3 Expressive scalloped badge centered at (cx, cy).
     */
    public static void drawScallopedBadge(
            Canvas canvas,
            float cx,
            float cy,
            float radius,
            int lobes,
            Paint paint
    ) {
        if (canvas == null || paint == null || radius <= 0f) {
            return;
        }
        int shapeKind;
        if (lobes <= 4) {
            shapeKind = SHAPE_CLOVER;
        } else if (lobes == 8) {
            shapeKind = KIND_BADGE_SUNNY_8;
        } else if (lobes == 10) {
            shapeKind = KIND_BADGE_COOKIE_10;
        } else if (lobes >= 11) {
            shapeKind = KIND_BADGE_BURST_12;
        } else {
            shapeKind = SHAPE_COOKIE;
        }

        int sizePx = Math.max(8, Math.round(radius * 2f));
        long key = (((long) shapeKind) << 32) | (sizePx & 0xFFFFFFFFL);
        Path cached = PATH_CACHE.get(key);
        if (cached == null) {
            cached = buildNormalizedShapePath(shapeKind, sizePx);
            PATH_CACHE.put(key, cached);
        }
        Path drawPath = TMP_PATH.get();
        drawPath.set(cached);
        drawPath.offset(cx - sizePx * 0.5f, cy - sizePx * 0.5f);
        canvas.drawPath(drawPath, paint);
    }

    private static RoundedPolygon createNormalizedStar(
            int vertices,
            float innerRadius,
            float outerRounding,
            float innerRounding,
            float rotateDegrees
    ) {
        RoundedPolygon poly = ShapesKt.star(
                RoundedPolygon.Companion,
                vertices,
                1.0f,
                innerRadius,
                new CornerRounding(outerRounding, 0f),
                new CornerRounding(innerRounding, 0f)
        );
        if (rotateDegrees != 0f) {
            Matrix rot = new Matrix();
            rot.postRotate(rotateDegrees);
            poly = Shapes_androidKt.transformed(poly, rot);
        }
        return poly.normalized();
    }

    private static Path polygonToSizedPath(RoundedPolygon normalizedPoly, float size) {
        Matrix m = new Matrix();
        m.setScale(size, size);
        RoundedPolygon scaled = Shapes_androidKt.transformed(normalizedPoly, m);
        Path p = new Path();
        Shapes_androidKt.toPath(scaled, p);
        return p;
    }

    private static Path buildNormalizedShapePath(int shape, float size) {
        switch (shape) {
            case SHAPE_COOKIE: {
                if (normCookie9 == null) {
                    normCookie9 = createNormalizedStar(9, 0.80f, 0.50f, 0.50f, -90f);
                }
                return polygonToSizedPath(normCookie9, size);
            }
            case SHAPE_SUNFLOWER: {
                if (normCookie12 == null) {
                    normCookie12 = createNormalizedStar(12, 0.80f, 0.50f, 0.50f, -90f);
                }
                return polygonToSizedPath(normCookie12, size);
            }
            case SHAPE_CLOVER: {
                if (normClover4 == null) {
                    normClover4 = createNormalizedStar(4, 0.56f, 0.42f, 0.35f, 0f);
                }
                return polygonToSizedPath(normClover4, size);
            }
            case KIND_BADGE_SUNNY_8: {
                if (normSunny8 == null) {
                    normSunny8 = createNormalizedStar(8, 0.80f, 0.15f, 0.15f, -90f);
                }
                return polygonToSizedPath(normSunny8, size);
            }
            case KIND_BADGE_COOKIE_10: {
                if (normCookie10 == null) {
                    normCookie10 = createNormalizedStar(10, 0.82f, 0.50f, 0.50f, -90f);
                }
                return polygonToSizedPath(normCookie10, size);
            }
            case KIND_BADGE_BURST_12: {
                if (normBurst12 == null) {
                    normBurst12 = createNormalizedStar(12, 0.78f, 0.18f, 0.18f, -90f);
                }
                return polygonToSizedPath(normBurst12, size);
            }
            case SHAPE_SQUIRCLE: {
                Path path = new Path();
                float cx = size * 0.5f;
                float cy = size * 0.5f;
                float r = size * 0.5f;
                double p = 0.5;
                for (int i = 0; i <= STEPS; i++) {
                    double theta = (2.0 * Math.PI * i) / STEPS;
                    double cos = Math.cos(theta);
                    double sin = Math.sin(theta);
                    float x = (float) (cx + r * Math.signum(cos) * Math.pow(Math.abs(cos), p));
                    float y = (float) (cy + r * Math.signum(sin) * Math.pow(Math.abs(sin), p));
                    if (i == 0) path.moveTo(x, y);
                    else path.lineTo(x, y);
                }
                path.close();
                return path;
            }
            case SHAPE_HEXAGON: {
                Path path = new Path();
                float cx = size * 0.5f;
                float cy = size * 0.5f;
                float r = size * 0.5f;
                for (int i = 0; i <= STEPS; i++) {
                    double theta = (2.0 * Math.PI * i) / STEPS;
                    double rad = r * (0.88 + 0.12 * Math.cos(6.0 * theta));
                    float x = (float) (cx + rad * Math.cos(theta));
                    float y = (float) (cy + rad * Math.sin(theta));
                    if (i == 0) path.moveTo(x, y);
                    else path.lineTo(x, y);
                }
                path.close();
                return path;
            }
            default: {
                Path path = new Path();
                path.addCircle(size * 0.5f, size * 0.5f, size * 0.5f, Path.Direction.CW);
                return path;
            }
        }
    }
}
