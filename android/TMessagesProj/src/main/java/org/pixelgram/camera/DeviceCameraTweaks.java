package org.pixelgram.camera;

import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.os.Build;
import android.util.Range;
import android.util.SizeF;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;
import java.util.Set;

/**
 * Device-aware camera capabilities and multi-lens (Ultrawide / Main / Physical Telephoto)
 * tuning for OnePlus, Xiaomi, Samsung, Vivo, Oppo, Pixel and generic devices.
 */
public final class DeviceCameraTweaks {

    public static final class TelephotoInfo {
        public final @NonNull String cameraId;
        public final @NonNull CameraCharacteristics characteristics;
        public final float opticalZoom;
        public final float switchThreshold;
        public final float minHalZoom;
        public final float maxHalZoom;

        public TelephotoInfo(
                @NonNull String cameraId,
                @NonNull CameraCharacteristics characteristics,
                float opticalZoom,
                float switchThreshold,
                float minHalZoom,
                float maxHalZoom
        ) {
            this.cameraId = cameraId;
            this.characteristics = characteristics;
            this.opticalZoom = opticalZoom;
            this.switchThreshold = switchThreshold;
            this.minHalZoom = minHalZoom;
            this.maxHalZoom = maxHalZoom;
        }
    }

    private DeviceCameraTweaks() {
    }

    public static float getDeviceMaxZoom(boolean hasTelephoto, float hwMaxZoom) {
        String mfg = safeLower(Build.MANUFACTURER);
        String brand = safeLower(Build.BRAND);
        String model = safeLower(Build.MODEL);
        String device = safeLower(Build.DEVICE);

        // Xiaomi Ultra series (13/14/15 Ultra - strong dual tele up to 120x in stock)
        if ((mfg.contains("xiaomi") || brand.contains("xiaomi"))
                && (model.contains("ultra") || model.contains("25010pn30") || model.contains("24030pn60")
                || model.contains("2304fpn6d") || device.contains("xuanyuan") || device.contains("aurora") || device.contains("ishtar"))) {
            return 80f;
        }
        // Samsung Galaxy S22/S23/S24/S25 Ultra (100x Space Zoom -> 60x clean in TG)
        if (mfg.contains("samsung") && (model.contains("sm-s908") || model.contains("sm-s918")
                || model.contains("sm-s928") || model.contains("sm-s938") || model.contains("ultra"))) {
            return 60f;
        }
        // OnePlus 12 / 13 / Open & Oppo Find Pro/Ultra & Vivo X Pro/Ultra (100-120x stock -> 50x in TG)
        if (mfg.contains("oneplus") || brand.contains("oneplus")
                || model.contains("cph2581") || model.contains("pjd110") || model.contains("cph2653")
                || model.contains("cph2551") || model.contains("pjz110")) {
            return hasTelephoto ? 50f : 20f;
        }
        if ((mfg.contains("oppo") || mfg.contains("vivo") || mfg.contains("honor")) && hasTelephoto) {
            return 50f;
        }
        if (hasTelephoto) {
            return Math.max(hwMaxZoom, 30f);
        }
        return Math.max(hwMaxZoom, 12f);
    }

    public static float[] buildPresets(float minZoom, float maxZoom, @Nullable TelephotoInfo tele) {
        float telePreset = tele != null ? Math.round(tele.opticalZoom * 2f) / 2f : 2f;
        if (tele != null && telePreset < 2.2f && tele.opticalZoom >= 2.5f) {
            telePreset = 3f;
        }
        java.util.ArrayList<Float> list = new java.util.ArrayList<>();
        if (minZoom < 0.88f) {
            float uw = Math.round(minZoom * 10f) / 10f;
            float val = uw >= 0.8f ? 0.6f : uw;
            if (val >= minZoom && val <= maxZoom) list.add(val);
        }
        if (1f >= minZoom && 1f <= maxZoom) {
            list.add(1f);
        }
        if (tele != null) {
            if (telePreset >= 2.8f && 2f <= maxZoom) {
                list.add(2f);
            }
            if (telePreset <= maxZoom) {
                list.add(telePreset);
            }
        } else if (maxZoom >= 2f) {
            list.add(2f);
        }
        if (maxZoom >= 6f) {
            float mid = (tele != null && telePreset >= 4.5f) ? 10f : 6f;
            if (mid <= maxZoom) list.add(mid);
        }
        if (maxZoom >= 24f) {
            list.add(15f);
            list.add(maxZoom >= 45f ? Math.min(50f, maxZoom) : (float) Math.floor(maxZoom));
        } else if (maxZoom >= 12f) {
            list.add(10f);
        } else if (maxZoom >= 4.5f) {
            list.add(5f);
        }
        java.util.LinkedHashSet<Float> dedup = new java.util.LinkedHashSet<>();
        for (float v : list) {
            float clamped = Math.max(minZoom, Math.min(maxZoom, v));
            float rounded = Math.round(clamped * 10f) / 10f;
            if (rounded >= minZoom - 0.05f && rounded <= maxZoom + 0.05f) {
                dedup.add(Math.max(minZoom, Math.min(maxZoom, rounded)));
            }
        }
        if (dedup.isEmpty()) {
            dedup.add(Math.max(minZoom, Math.min(maxZoom, 1f)));
        }
        float[] out = new float[dedup.size()];
        int i = 0;
        for (float v : dedup) {
            out[i++] = v;
        }
        return out;
    }

    @Nullable
    public static TelephotoInfo discoverTelephoto(
            @NonNull CameraManager manager,
            @NonNull String primaryBackId,
            @Nullable CameraCharacteristics primaryChars,
            @Nullable Set<String> unopenableIds
    ) {
        if (primaryChars == null) return null;
        float mainFocal = readFocalLength(primaryChars);
        float mainSensorW = readSensorWidth(primaryChars);
        if (mainFocal <= 0f) return null;

        java.util.LinkedHashSet<String> allIds = new java.util.LinkedHashSet<>();
        try {
            for (String id : manager.getCameraIdList()) {
                allIds.add(id);
            }
        } catch (Throwable ignored) {
        }
        for (int i = 0; i <= 9; i++) {
            allIds.add(String.valueOf(i));
        }

        String bestId = null;
        CameraCharacteristics bestChars = null;
        float bestOptZoom = 0f;
        float bestMinHal = 1f;
        float bestMaxHal = 1f;

        for (String id : allIds) {
            if (primaryBackId.equals(id)) continue;
            if (unopenableIds != null && unopenableIds.contains(id)) continue;
            try {
                CameraCharacteristics cc = manager.getCameraCharacteristics(id);
                Integer facing = cc.get(CameraCharacteristics.LENS_FACING);
                if (facing == null || facing != CameraCharacteristics.LENS_FACING_BACK) continue;
                StreamConfigurationMap map = cc.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
                android.util.Size[] sizes = map != null ? map.getOutputSizes(SurfaceTexture.class) : null;
                if (sizes == null || sizes.length == 0) continue;

                // Skip multi-camera composite IDs if they contain the primary sensor
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    try {
                        Set<String> phys = cc.getPhysicalCameraIds();
                        if (phys != null && phys.size() > 1) {
                            continue;
                        }
                    } catch (Throwable ignored) {
                    }
                }

                float candFocal = readFocalLength(cc);
                if (candFocal <= 0f) continue;
                float candSensorW = readSensorWidth(cc);

                float focalRatio = candFocal / mainFocal;
                float optZoom = focalRatio;
                if (mainSensorW > 0f && candSensorW > 0f) {
                    optZoom = (candFocal / candSensorW) / (mainFocal / mainSensorW);
                }
                if (focalRatio < 1.6f && optZoom < 1.8f) {
                    continue;
                }

                // Prefer true optical range ~2.5x..5x over macro/weird auxiliary lenses
                float normalizedZoom = Math.max(1.8f, Math.min(10f, optZoom));
                if (bestId == null || normalizedZoom > bestOptZoom) {
                    bestId = id;
                    bestChars = cc;
                    bestOptZoom = normalizedZoom;
                    bestMinHal = readMinHalZoom(cc);
                    bestMaxHal = readMaxHalZoom(cc);
                }
            } catch (Throwable ignored) {
            }
        }

        if (bestId == null || bestChars == null) {
            return null;
        }
        float displayOptical = bestOptZoom;
        // OnePlus 12 / Find X7 periscope reports ~3.1x–3.3x FOV factor -> 3.0x optical equivalent
        if (displayOptical >= 2.75f && displayOptical <= 3.55f) {
            displayOptical = 3.0f;
        } else if (displayOptical >= 1.85f && displayOptical <= 2.35f) {
            displayOptical = 2.0f;
        } else if (displayOptical >= 4.6f && displayOptical <= 5.5f) {
            displayOptical = 5.0f;
        }
        // Switch right at the optical telephoto focal ratio (dynamic per device, no vendor hardcoding)
        float switchThresh = Math.max(1.8f, displayOptical);
        return new TelephotoInfo(bestId, bestChars, displayOptical, switchThresh, bestMinHal, bestMaxHal);
    }

    public static float readFocalLength(@NonNull CameraCharacteristics cc) {
        float[] focals = cc.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
        if (focals == null || focals.length == 0) return 0f;
        if (focals.length == 1) return focals[0];
        // On logical cameras this array may list multiple focal lengths; prefer primary wide (4.2..9.0mm), else median.
        for (float f : focals) {
            if (f >= 4.2f && f <= 9.0f) {
                return f;
            }
        }
        float[] sorted = focals.clone();
        java.util.Arrays.sort(sorted);
        return sorted[sorted.length / 2];
    }

    private static float readSensorWidth(@NonNull CameraCharacteristics cc) {
        SizeF size = cc.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
        return size != null ? size.getWidth() : 0f;
    }

    public static float readMinHalZoom(@NonNull CameraCharacteristics cc) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Range<Float> range = cc.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
            if (range != null && range.getLower() > 0.25f) {
                return Math.max(0.4f, Math.min(1f, range.getLower()));
            }
        }
        return 1f;
    }

    public static float readMaxHalZoom(@NonNull CameraCharacteristics cc) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Range<Float> range = cc.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
            if (range != null) return Math.max(1f, range.getUpper());
        }
        Float dig = cc.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM);
        return dig != null ? Math.max(1f, dig) : 1f;
    }

    private static String safeLower(String s) {
        return s == null ? "" : s.toLowerCase(Locale.US);
    }
}
