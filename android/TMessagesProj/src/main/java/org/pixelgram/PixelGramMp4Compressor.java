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

    public static final class CompressResult {
        public final boolean ok;
        public final boolean trimmed;
        public final long usedDurMs;
        public final long origDurMs;

        CompressResult(boolean ok, boolean trimmed, long usedDurMs, long origDurMs) {
            this.ok = ok;
            this.trimmed = trimmed;
            this.usedDurMs = usedDurMs;
            this.origDurMs = origDurMs;
        }
    }

    public static boolean compressToBannerMp4(File src, File dst) {
        return compressToBannerMp4WithInfo(src, dst).ok;
    }

    public static CompressResult compressToBannerMp4WithInfo(File src, File dst) {
        if (src == null || !src.isFile() || src.length() == 0 || dst == null) {
            return new CompressResult(false, false, 0L, 0L);
        }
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
            return new CompressResult(false, false, 0L, 0L);
        } finally {
            try { mmr.release(); } catch (Throwable ignored) {}
        }

        if (origW <= 0 || origH <= 0 || durMs <= 0L) {
            return new CompressResult(false, false, 0L, durMs);
        }
        // Account for display rotation so aspect ratio stays true
        int dispW = (rotation == 90 || rotation == 270) ? origH : origW;
        int dispH = (rotation == 90 || rotation == 270) ? origW : origH;

        // Pass 1: try keeping full length (up to 10s) by stepping down resolution/bitrate.
        long fullTargetMs = Math.min(durMs, MAX_DURATION_MS);
        int[][] fullPasses = {
                {480, 30, 95},
                {384, 24, 78},
                {320, 24, 62},
                {256, 20, 48}
        };
        for (int[] pass : fullPasses) {
            if (tryConvertPass(src, dst, origW, origH, dispW, dispH, rotation, origBitrate, durMs, fullTargetMs, pass[0], pass[1], pass[2] / 100.0)) {
                boolean trimmed = fullTargetMs + 250L < durMs;
                return new CompressResult(true, trimmed, fullTargetMs, durMs);
            }
        }

        // Pass 2: progressively trim duration shorter so heavy/long clips always fit under 640 KB.
        long[] trimTargets = {6000L, 4500L, 3500L, 2500L, 1800L, 1200L, 800L};
        for (long targetDurMs : trimTargets) {
            if (targetDurMs >= fullTargetMs - 200L) continue;
            int[][] trimPasses = targetDurMs >= 3500L
                    ? new int[][]{{320, 24, 80}, {256, 20, 62}, {224, 18, 48}}
                    : new int[][]{{320, 24, 82}, {256, 20, 64}, {192, 16, 46}};
            for (int[] pass : trimPasses) {
                if (tryConvertPass(src, dst, origW, origH, dispW, dispH, rotation, origBitrate, durMs, targetDurMs, pass[0], pass[1], pass[2] / 100.0)) {
                    return new CompressResult(true, true, targetDurMs, durMs);
                }
            }
        }
        if (dst.exists() && dst.length() > TARGET_MAX_BYTES) {
            //noinspection ResultOfMethodCallIgnored
            dst.delete();
        }
        return new CompressResult(false, false, 0L, durMs);
    }

    private static boolean tryConvertPass(
            File src, File dst,
            int origW, int origH, int dispW, int dispH, int rotation, int origBitrate,
            long origDurMs, long targetDurMs, int maxDim, int fps, double bitScale
    ) {
        double durSec = Math.max(0.6, targetDurMs / 1000.0);
        // Reserve ~12% for MP4 container/muxer overhead
        int baseBps = (int) Math.round((560.0 * 1024.0 * 8.0) / durSec);
        int bitrate = Math.max(64_000, Math.min(1_200_000, (int) Math.round(baseBps * bitScale)));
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
            info.originalDuration = origDurMs * 1000L;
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
            return ok && dst.isFile() && dst.length() > 0 && dst.length() <= TARGET_MAX_BYTES;
        } catch (Throwable ignored) {
            return false;
        }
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
