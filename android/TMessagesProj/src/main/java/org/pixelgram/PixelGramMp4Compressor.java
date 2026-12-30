package org.pixelgram;

import android.media.MediaMetadataRetriever;

import androidx.annotation.Nullable;

import org.telegram.messenger.VideoEditedInfo;
import org.telegram.messenger.video.MediaCodecVideoConvertor;

import java.io.File;

/**
 * Compresses oversized Telegram MP4-GIFs down to <= 640 KB using Telegram's native
 * MediaCodecVideoConvertor (hardware H.264, muted, full length, 24-30 fps).
 */
public final class PixelGramMp4Compressor {

    private static final long TARGET_MAX_BYTES = 640L * 1024L;
    private static final long MAX_DURATION_MS = 10_000L;

    private PixelGramMp4Compressor() {
    }

    public static boolean compressToBannerMp4(File src, File dst) {
        if (src == null || !src.isFile() || src.length() == 0 || dst == null) return false;
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        int origW = 0;
        int origH = 0;
        int rotation = 0;
        long durMs = 0L;
        int origBitrate = 0;
        try {
            mmr.setDataSource(src.getAbsolutePath());
            origW = parseIntSafe(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH), 0);
            origH = parseIntSafe(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT), 0);
            rotation = parseIntSafe(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION), 0);
            durMs = parseLongSafe(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION), 0L);
            origBitrate = parseIntSafe(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE), 0);
        } catch (Throwable ignored) {
            return false;
        } finally {
            try { mmr.release(); } catch (Throwable ignored) {}
        }

        if (origW <= 0 || origH <= 0 || durMs <= 0L) return false;
        // Account for display rotation so aspect ratio stays true
        int dispW = (rotation == 90 || rotation == 270) ? origH : origW;
        int dispH = (rotation == 90 || rotation == 270) ? origW : origH;

        long targetDurMs = Math.min(durMs, MAX_DURATION_MS);
        double durSec = Math.max(0.8, targetDurMs / 1000.0);
        // Reserve ~10% for MP4 container/muxer overhead
        int baseBps = (int) Math.round((560.0 * 1024.0 * 8.0) / durSec);

        int[] maxDims = {480, 384, 320, 256};
        int[] fpsList = {30, 24, 24, 20};
        double[] bitScales = {0.95, 0.78, 0.62, 0.48};

        for (int pass = 0; pass < maxDims.length; pass++) {
            int maxDim = maxDims[pass];
            int fps = fpsList[pass];
            int bitrate = Math.max(96_000, Math.min(1_200_000, (int) Math.round(baseBps * bitScales[pass])));
            int resW, resH;
            if (dispW >= dispH) {
                resW = Math.min(dispW, maxDim);
                resH = Math.round(dispH * (resW / (float) dispW));
            } else {
                resH = Math.min(dispH, maxDim);
                resW = Math.round(dispW * (resH / (float) dispH));
            }
            resW = align16(resW);
            resH = align16(resH);
            if (dst.exists()) {
                //noinspection ResultOfMethodCallIgnored
                dst.delete();
            }
            try {
                VideoEditedInfo info = new VideoEditedInfo();
                info.muted = true;
                info.volume = 0f;
                info.originalWidth = origW;
                info.originalHeight = origH;
                info.rotationValue = rotation;
                info.resultWidth = resW;
                info.resultHeight = resH;
                info.framerate = fps;
                info.bitrate = bitrate;
                info.originalBitrate = origBitrate;
                info.startTime = 0L;
                info.endTime = targetDurMs * 1000L;
                info.originalDuration = durMs * 1000L;
                info.estimatedDuration = targetDurMs;

                MediaCodecVideoConvertor convertor = new MediaCodecVideoConvertor();
                MediaCodecVideoConvertor.ConvertVideoParams params =
                        MediaCodecVideoConvertor.ConvertVideoParams.of(
                                src.getAbsolutePath(),
                                dst,
                                0L,
                                rotation,
                                false,
                                origW,
                                origH,
                                resW,
                                resH,
                                fps,
                                bitrate,
                                origBitrate,
                                0L,
                                targetDurMs * 1000L,
                                -1L,
                                true,
                                targetDurMs,
                                null,
                                info
                        );
                boolean ok = !convertor.convertVideo(params);
                if (ok && dst.isFile() && dst.length() > 0 && dst.length() <= TARGET_MAX_BYTES) {
                    return true;
                }
            } catch (Throwable ignored) {
            }
        }
        if (dst.exists() && dst.length() > TARGET_MAX_BYTES) {
            //noinspection ResultOfMethodCallIgnored
            dst.delete();
        }
        return false;
    }

    private static int align16(int v) {
        int a = Math.round(v / 16f) * 16;
        return Math.max(64, a);
    }

    private static int parseIntSafe(@Nullable String s, int def) {
        if (s == null) return def;
        try { return Integer.parseInt(s.trim()); } catch (Throwable ignored) { return def; }
    }

    private static long parseLongSafe(@Nullable String s, long def) {
        if (s == null) return def;
        try { return Long.parseLong(s.trim()); } catch (Throwable ignored) { return def; }
    }
}
