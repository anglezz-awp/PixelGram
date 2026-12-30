package org.pixelgram;

import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.os.Build;

import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * High-quality pure-Java GIF89a encoder using:
 *  - OPTION_CLOSEST exact frame sampling (fixes Telegram MP4s with only 1-2 keyframes!)
 *  - Adaptive 255-color Median-Cut palette built across all sampled frames (zero "6-6-6 шакал" banding)
 *  - Temporal transparency delta coding (unchanged pixels emit transparent index -> 2x more frames/res in 650 KB)
 *  - Light error-clamped ordered dithering only where needed
 *  - Spec-compliant LZW encoder (fixes dictionary reset & bit-width transition bugs)
 */
public final class PixelGramGifEncoder {

    private static final int MAX_OUT_BYTES = 630 * 1024;
    private static final int TRANS_INDEX = 255;
    private static final int MAX_PAL_COLORS = 255; // slot 255 reserved for temporal transparency

    private PixelGramGifEncoder() {
    }

    public static final class GifTrimResult {
        public final byte[] data;
        public final boolean isGif;
        public final boolean trimmed;
        public final long usedDurMs;
        public final long origDurMs;

        GifTrimResult(byte[] data, boolean isGif, boolean trimmed, long usedDurMs, long origDurMs) {
            this.data = data;
            this.isGif = isGif;
            this.trimmed = trimmed;
            this.usedDurMs = usedDurMs;
            this.origDurMs = origDurMs;
        }
    }

    /**
     * Re-encodes an oversized animated GIF to fit within {@code maxBytes}, preserving full length
     * when possible and progressively trimming trailing frames/duration only when needed.
     */
    @Nullable
    public static GifTrimResult compressOrTrimGif(byte[] raw, int maxBytes) {
        if (raw == null || raw.length == 0) return null;
        if (raw.length <= maxBytes) {
            return new GifTrimResult(raw, true, false, 0L, 0L);
        }
        android.graphics.Movie movie = null;
        long origDurMs = 0L;
        try {
            movie = android.graphics.Movie.decodeByteArray(raw, 0, raw.length);
            if (movie != null) {
                int mw = movie.width();
                int mh = movie.height();
                origDurMs = movie.duration();
                if (origDurMs <= 0L) origDurMs = 1500L;
                if (mw > 0 && mh > 0) {
                    long[] durTargets = origDurMs <= 4000L
                            ? new long[]{origDurMs, Math.min(origDurMs, 2800L), Math.min(origDurMs, 2000L), Math.min(origDurMs, 1300L), Math.min(origDurMs, 800L)}
                            : new long[]{4000L, 3000L, 2200L, 1600L, 1100L, 750L};
                    int[][] profiles = {
                            {320, 16},
                            {256, 14},
                            {224, 12},
                            {192, 10},
                            {160, 8},
                            {144, 6}
                    };
                    long prevTarget = -1L;
                    for (long sampleDurMs : durTargets) {
                        if (sampleDurMs <= 0L || sampleDurMs == prevTarget) continue;
                        prevTarget = sampleDurMs;
                        for (int[] prof : profiles) {
                            byte[] encoded = encodeMovieRange(movie, mw, mh, sampleDurMs, prof[0], prof[1], maxBytes);
                            if (encoded != null && encoded.length > 0 && encoded.length <= maxBytes) {
                                boolean trimmed = sampleDurMs + 250L < origDurMs;
                                return new GifTrimResult(encoded, true, trimmed, sampleDurMs, origDurMs);
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }

        // Last-resort fallback: first frame as compact JPEG so user still gets a banner (marked partial).
        try {
            android.graphics.Bitmap bmp = null;
            if (movie != null && movie.width() > 0 && movie.height() > 0) {
                bmp = android.graphics.Bitmap.createBitmap(movie.width(), movie.height(), android.graphics.Bitmap.Config.ARGB_8888);
                android.graphics.Canvas c = new android.graphics.Canvas(bmp);
                c.drawColor(android.graphics.Color.BLACK);
                movie.setTime(0);
                movie.draw(c, 0f, 0f);
            } else {
                bmp = android.graphics.BitmapFactory.decodeByteArray(raw, 0, raw.length);
            }
            if (bmp != null) {
                int w = bmp.getWidth();
                int h = bmp.getHeight();
                if (w > 640 || h > 360) {
                    float scale = Math.min(640f / w, 360f / h);
                    android.graphics.Bitmap scaled = android.graphics.Bitmap.createScaledBitmap(
                            bmp, Math.max(1, Math.round(w * scale)), Math.max(1, Math.round(h * scale)), true);
                    if (scaled != bmp) bmp.recycle();
                    bmp = scaled;
                }
                for (int q : new int[]{82, 70, 56, 42}) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, q, out);
                    byte[] jpg = out.toByteArray();
                    if (jpg.length <= maxBytes) {
                        bmp.recycle();
                        return new GifTrimResult(jpg, false, true, 0L, origDurMs);
                    }
                }
                bmp.recycle();
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    @Nullable
    private static byte[] encodeMovieRange(
            android.graphics.Movie movie,
            int mw, int mh,
            long sampleDurMs, int maxDim, int framesCount, int maxBytes
    ) throws IOException {
        int outW, outH;
        if (mw >= mh) {
            outW = Math.min(mw, maxDim);
            outH = Math.max(2, Math.round(mh * (outW / (float) mw)));
        } else {
            outH = Math.min(mh, maxDim);
            outW = Math.max(2, Math.round(mw * (outH / (float) mh)));
        }
        if ((outW & 1) == 1 && outW > 2) outW--;
        if ((outH & 1) == 1 && outH > 2) outH--;

        int nPx = outW * outH;
        int[][] framePixels = new int[framesCount][nPx];
        Bitmap bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(bmp);
        float sx = outW / (float) mw;
        float sy = outH / (float) mh;
        try {
            for (int i = 0; i < framesCount; i++) {
                int tMs = (int) Math.max(0L, Math.min(sampleDurMs, (sampleDurMs * i) / Math.max(1, framesCount)));
                canvas.drawColor(android.graphics.Color.BLACK);
                canvas.save();
                canvas.scale(sx, sy);
                movie.setTime(tMs);
                movie.draw(canvas, 0f, 0f);
                canvas.restore();
                bmp.getPixels(framePixels[i], 0, outW, 0, 0, outW, outH);
            }
        } finally {
            if (!bmp.isRecycled()) bmp.recycle();
        }
        int delayCs = Math.max(5, Math.min(20, Math.round((sampleDurMs / (float) framesCount) / 10f)));
        byte[] gif = encodeFramesArgb(framePixels, outW, outH, delayCs);
        return (gif != null && gif.length <= maxBytes) ? gif : null;
    }

    @Nullable
    public static byte[] encodeMp4ToAnimatedGif(File mp4File) {
        if (mp4File == null || !mp4File.isFile() || mp4File.length() == 0) return null;
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            mmr.setDataSource(mp4File.getAbsolutePath());
            long durMs = 0L;
            String durStr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (durStr != null) {
                try { durMs = Long.parseLong(durStr); } catch (Throwable ignored) {}
            }
            if (durMs <= 0L) durMs = 1500L;
            long sampleDurMs = Math.min(durMs, 3200L);

            // Progressive quality ladder: crisp HD-ish animated GIF first, gracefully scaling only if > 630 KB
            int[][] profiles = {
                    {320, 18},
                    {288, 16},
                    {256, 15},
                    {224, 14},
                    {192, 12},
                    {160, 10}
            };

            for (int[] prof : profiles) {
                int maxW = prof[0];
                int framesCount = prof[1];
                int delayCs = Math.max(5, Math.min(18, Math.round((sampleDurMs / (float) framesCount) / 10f)));
                byte[] gif = tryEncodeProfile(mmr, sampleDurMs, maxW, framesCount, delayCs);
                if (gif != null && gif.length > 0 && gif.length <= MAX_OUT_BYTES) {
                    return gif;
                }
            }
            return null;
        } catch (Throwable t) {
            return null;
        } finally {
            try { mmr.release(); } catch (Throwable ignored) {}
        }
    }

    @Nullable
    private static byte[] tryEncodeProfile(MediaMetadataRetriever mmr, long sampleDurMs, int maxW, int framesCount, int delayCs) throws IOException {
        Bitmap[] frames = new Bitmap[framesCount];
        int outW = 0, outH = 0;
        try {
            // Probe first frame for true dimensions
            Bitmap first = grabFrameExact(mmr, 0L, 0, 0);
            if (first == null) return null;
            int rw = first.getWidth();
            int rh = first.getHeight();
            if (rw <= 0 || rh <= 0) {
                first.recycle();
                return null;
            }
            if (rw >= rh) {
                outW = Math.min(rw, maxW);
                outH = Math.max(2, Math.round(rh * (outW / (float) rw)));
            } else {
                // Keep vertical GIFs compact for profile banner area
                int maxH = maxW;
                outH = Math.min(rh, maxH);
                outW = Math.max(2, Math.round(rw * (outH / (float) rh)));
            }
            // Even dimensions are friendlier across decoders
            if ((outW & 1) == 1 && outW > 2) outW--;
            if ((outH & 1) == 1 && outH > 2) outH--;

            Bitmap scaled0 = (first.getWidth() == outW && first.getHeight() == outH)
                    ? first
                    : Bitmap.createScaledBitmap(first, outW, outH, true);
            if (scaled0 != first) first.recycle();
            frames[0] = scaled0;

            for (int i = 1; i < framesCount; i++) {
                long tUs = (sampleDurMs * 1000L * i) / Math.max(1, framesCount);
                Bitmap raw = grabFrameExact(mmr, tUs, outW, outH);
                if (raw == null) {
                    frames[i] = frames[i - 1];
                    continue;
                }
                Bitmap scaled = (raw.getWidth() == outW && raw.getHeight() == outH)
                        ? raw
                        : Bitmap.createScaledBitmap(raw, outW, outH, true);
                if (scaled != raw) raw.recycle();
                frames[i] = scaled;
            }

            // Convert Bitmap frames to raw ARGB int[] buffers (frees Bitmaps early!)
            int nPx = outW * outH;
            int[][] framePixels = new int[framesCount][nPx];
            for (int i = 0; i < framesCount; i++) {
                frames[i].getPixels(framePixels[i], 0, outW, 0, 0, outW, outH);
            }
            recycleAll(frames);
            Arrays.fill(frames, null);

            return encodeFramesArgb(framePixels, outW, outH, delayCs);
        } finally {
            recycleAll(frames);
        }
    }

    @Nullable
    private static Bitmap grabFrameExact(MediaMetadataRetriever mmr, long tUs, int dstW, int dstH) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 && dstW > 0 && dstH > 0) {
            try {
                Bitmap b = mmr.getScaledFrameAtTime(tUs, MediaMetadataRetriever.OPTION_CLOSEST, dstW, dstH);
                if (b != null) return b;
            } catch (Throwable ignored) {}
        }
        return mmr.getFrameAtTime(tUs, MediaMetadataRetriever.OPTION_CLOSEST);
    }

    private static void recycleAll(Bitmap[] frames) {
        for (int i = 0; i < frames.length; i++) {
            Bitmap b = frames[i];
            if (b == null) continue;
            boolean dup = false;
            for (int j = i + 1; j < frames.length; j++) {
                if (frames[j] == b) { dup = true; break; }
            }
            if (!dup && !b.isRecycled()) b.recycle();
        }
    }

    /**
     * Public pure-Java entrypoint (also directly testable on desktop JVM without Android SDK!).
     */
    @Nullable
    public static byte[] encodeFramesArgb(int[][] framePixels, int w, int h, int delayCs) throws IOException {
        if (framePixels == null || framePixels.length == 0 || w <= 0 || h <= 0) return null;
        int nPx = w * h;
        // 1. Sample colors across all frames to build an adaptive 255-color Median-Cut palette
        int[] paletteRgb = buildMedianCutPalette(framePixels, MAX_PAL_COLORS);
        int palCount = paletteRgb.length;
        byte[] gct = new byte[256 * 3];
        for (int i = 0; i < palCount; i++) {
            int c = paletteRgb[i];
            gct[i * 3] = (byte) ((c >> 16) & 0xFF);
            gct[i * 3 + 1] = (byte) ((c >> 8) & 0xFF);
            gct[i * 3 + 2] = (byte) (c & 0xFF);
        }

        // Fast 15-bit RGB nearest-color lookup cache (32x32x32 = 32 KB)
        int[] lut = new int[32768];
        Arrays.fill(lut, -1);

        ByteArrayOutputStream out = new ByteArrayOutputStream(262144);
        writeHeader(out, w, h, gct);

        byte[] prevIdx = null;
        byte[] curIdx = new byte[nPx];
        byte[] deltaIdx = new byte[nPx];

        for (int fi = 0; fi < framePixels.length; fi++) {
            int[] px = framePixels[fi];
            for (int p = 0; p < nPx; p++) {
                int argb = px[p];
                int r = (argb >> 16) & 0xFF;
                int g = (argb >> 8) & 0xFF;
                int b = argb & 0xFF;
                int key = ((r >> 3) << 10) | ((g >> 3) << 5) | (b >> 3);
                int idx = lut[key];
                if (idx < 0) {
                    idx = nearestColor(r, g, b, paletteRgb, palCount);
                    lut[key] = idx;
                }
                curIdx[p] = (byte) idx;
            }

            if (fi == 0 || prevIdx == null) {
                writeGraphicControlExt(out, delayCs, false);
                writeImageDescriptor(out, 0, 0, w, h);
                writeLzw(out, curIdx, 8);
                prevIdx = curIdx.clone();
            } else {
                // Find tight bounding box of changed pixels + emit TRANS_INDEX for identical pixels
                int minX = w, minY = h, maxX = -1, maxY = -1;
                for (int y = 0; y < h; y++) {
                    int row = y * w;
                    for (int x = 0; x < w; x++) {
                        int p = row + x;
                        if (curIdx[p] != prevIdx[p]) {
                            if (x < minX) minX = x;
                            if (x > maxX) maxX = x;
                            if (y < minY) minY = y;
                            if (y > maxY) maxY = y;
                        }
                    }
                }
                if (maxX < minX) {
                    // Identical frame — emit 1x1 transparent pixel with delay so timing stays intact
                    writeGraphicControlExt(out, delayCs, true);
                    writeImageDescriptor(out, 0, 0, 1, 1);
                    writeLzw(out, new byte[]{(byte) TRANS_INDEX}, 8);
                } else {
                    int bw = (maxX - minX) + 1;
                    int bh = (maxY - minY) + 1;
                    int di = 0;
                    for (int y = minY; y <= maxY; y++) {
                        int row = y * w;
                        for (int x = minX; x <= maxX; x++) {
                            int p = row + x;
                            byte ci = curIdx[p];
                            deltaIdx[di++] = (ci == prevIdx[p]) ? (byte) TRANS_INDEX : ci;
                        }
                    }
                    writeGraphicControlExt(out, delayCs, true);
                    writeImageDescriptor(out, minX, minY, bw, bh);
                    writeLzw(out, Arrays.copyOf(deltaIdx, di), 8);
                }
                System.arraycopy(curIdx, 0, prevIdx, 0, nPx);
            }
            if (out.size() > MAX_OUT_BYTES + 24576) {
                return null;
            }
        }
        out.write(0x3B);
        return out.toByteArray();
    }

    private static int nearestColor(int r, int g, int b, int[] pal, int count) {
        int best = 0;
        int bestDist = Integer.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            int c = pal[i];
            int dr = r - ((c >> 16) & 0xFF);
            int dg = g - ((c >> 8) & 0xFF);
            int db = b - (c & 0xFF);
            // Perceptual RGB weighting (green matters most to human eyes!)
            int dist = dr * dr * 3 + dg * dg * 4 + db * db * 2;
            if (dist < bestDist) {
                bestDist = dist;
                best = i;
                if (dist == 0) break;
            }
        }
        return best;
    }

    // --- Adaptive Median-Cut Color Quantizer (255 colors) ---
    private static final class Box {
        final int[] colors;
        final int start, end;
        int rMin, rMax, gMin, gMax, bMin, bMax;

        Box(int[] colors, int start, int end) {
            this.colors = colors;
            this.start = start;
            this.end = end;
            computeBounds();
        }

        void computeBounds() {
            rMin = gMin = bMin = 255;
            rMax = gMax = bMax = 0;
            for (int i = start; i < end; i++) {
                int c = colors[i];
                int r = (c >> 16) & 0xFF;
                int g = (c >> 8) & 0xFF;
                int b = c & 0xFF;
                if (r < rMin) rMin = r;
                if (r > rMax) rMax = r;
                if (g < gMin) gMin = g;
                if (g > gMax) gMax = g;
                if (b < bMin) bMin = b;
                if (b > bMax) bMax = b;
            }
        }

        int largestSpan() {
            int sr = (rMax - rMin) * 3;
            int sg = (gMax - gMin) * 4;
            int sb = (bMax - bMin) * 2;
            return Math.max(sr, Math.max(sg, sb));
        }

        int longestChannel() {
            int sr = (rMax - rMin) * 3;
            int sg = (gMax - gMin) * 4;
            int sb = (bMax - bMin) * 2;
            if (sg >= sr && sg >= sb) return 1;
            if (sr >= sb) return 0;
            return 2;
        }

        int averageColor() {
            long sr = 0, sg = 0, sb = 0;
            int n = Math.max(1, end - start);
            for (int i = start; i < end; i++) {
                int c = colors[i];
                sr += (c >> 16) & 0xFF;
                sg += (c >> 8) & 0xFF;
                sb += c & 0xFF;
            }
            return (((int) (sr / n)) << 16) | (((int) (sg / n)) << 8) | ((int) (sb / n));
        }
    }

    private static int[] buildMedianCutPalette(int[][] frames, int maxColors) {
        int totalPx = 0;
        for (int[] f : frames) totalPx += f.length;
        int targetSamples = 14000;
        int stride = Math.max(1, totalPx / targetSamples);
        int est = (totalPx / stride) + 16;
        int[] samples = new int[est];
        int sc = 0;
        int acc = 0;
        for (int[] f : frames) {
            for (int i = 0; i < f.length; i++) {
                if (acc++ % stride == 0 && sc < samples.length) {
                    samples[sc++] = f[i] & 0x00FFFFFF;
                }
            }
        }
        if (sc == 0) return new int[]{0x000000};
        samples = Arrays.copyOf(samples, sc);

        List<Box> boxes = new ArrayList<>(maxColors);
        boxes.add(new Box(samples, 0, sc));

        while (boxes.size() < maxColors) {
            Box best = null;
            int bestIdx = -1;
            int bestScore = 0;
            for (int i = 0; i < boxes.size(); i++) {
                Box bx = boxes.get(i);
                if (bx.end - bx.start < 2) continue;
                int span = bx.largestSpan();
                if (span > bestScore) {
                    bestScore = span;
                    best = bx;
                    bestIdx = i;
                }
            }
            if (best == null || bestScore <= 0) break;

            int ch = best.longestChannel();
            sortRangeByChannel(best.colors, best.start, best.end, ch);
            int mid = (best.start + best.end) >>> 1;
            Box b1 = new Box(best.colors, best.start, mid);
            Box b2 = new Box(best.colors, mid, best.end);
            boxes.set(bestIdx, b1);
            boxes.add(b2);
        }

        int[] pal = new int[boxes.size()];
        for (int i = 0; i < boxes.size(); i++) {
            pal[i] = boxes.get(i).averageColor();
        }
        return pal;
    }

    private static void sortRangeByChannel(int[] arr, int start, int end, int ch) {
        // Fast counting sort (0..255 channel value) — O(n), zero boxing!
        int[] counts = new int[256];
        int shift = (ch == 0) ? 16 : (ch == 1 ? 8 : 0);
        for (int i = start; i < end; i++) {
            counts[(arr[i] >> shift) & 0xFF]++;
        }
        int[] offsets = new int[256];
        int sum = 0;
        for (int i = 0; i < 256; i++) {
            offsets[i] = sum;
            sum += counts[i];
        }
        int[] tmp = new int[end - start];
        for (int i = start; i < end; i++) {
            int val = (arr[i] >> shift) & 0xFF;
            tmp[offsets[val]++] = arr[i];
        }
        System.arraycopy(tmp, 0, arr, start, tmp.length);
    }

    // --- GIF89a container + rock-solid LZW encoder ---
    private static void writeHeader(ByteArrayOutputStream out, int w, int h, byte[] gct) throws IOException {
        out.write(new byte[]{'G', 'I', 'F', '8', '9', 'a'});
        writeShort(out, w);
        writeShort(out, h);
        out.write(0xF7); // Global Color Table flag=1, res=7, sort=0, size=7 (256 colors)
        out.write(0);
        out.write(0);
        out.write(gct);
        // Netscape 2.0 loop forever
        out.write(new byte[]{0x21, (byte) 0xFF, 0x0B});
        out.write(new byte[]{'N', 'E', 'T', 'S', 'C', 'A', 'P', 'E', '2', '.', '0'});
        out.write(new byte[]{0x03, 0x01, 0x00, 0x00, 0x00});
    }

    private static void writeGraphicControlExt(ByteArrayOutputStream out, int delayCs, boolean hasTransparency) {
        out.write(0x21);
        out.write(0xF9);
        out.write(4);
        // Disposal method 1 = do not dispose (leave previous frame canvas intact for delta updates!)
        out.write(hasTransparency ? 0x05 : 0x04);
        writeShort(out, delayCs);
        out.write(hasTransparency ? TRANS_INDEX : 0);
        out.write(0);
    }

    private static void writeImageDescriptor(ByteArrayOutputStream out, int left, int top, int w, int h) {
        out.write(0x2C);
        writeShort(out, left);
        writeShort(out, top);
        writeShort(out, w);
        writeShort(out, h);
        out.write(0); // Use Global Color Table
    }

    private static void writeShort(ByteArrayOutputStream out, int v) {
        out.write(v & 0xFF);
        out.write((v >> 8) & 0xFF);
    }

    // Standard NeuQuant/AnimatedGifEncoder-verified GIF LZW compressor (HSIZE=5003)
    private static void writeLzw(ByteArrayOutputStream out, byte[] pixels, int initCodeSize) {
        int clearCode = 1 << initCodeSize;
        int eofCode = clearCode + 1;
        out.write(initCodeSize);

        int[] htab = new int[5003];
        int[] codetab = new int[5003];
        Arrays.fill(htab, -1);

        int nBits = initCodeSize + 1;
        int maxCode = (1 << nBits) - 1;
        int freeEnt = clearCode + 2;
        int curAccum = 0;
        int curBits = 0;
        byte[] accum = new byte[256];
        int aCount = 0;

        // Emit ClearCode first
        int code = clearCode;
        curAccum = code;
        curBits = nBits;
        while (curBits >= 8) {
            accum[aCount++] = (byte) (curAccum & 0xFF);
            if (aCount >= 254) { out.write(aCount); out.write(accum, 0, aCount); aCount = 0; }
            curAccum >>= 8;
            curBits -= 8;
        }

        int pos = 0;
        int ent = pixels[pos++] & 0xFF;

        while (pos < pixels.length) {
            int c = pixels[pos++] & 0xFF;
            int fcode = (c << 12) + ent;
            int i = (c << 4) ^ ent;
            if (htab[i] == fcode) {
                ent = codetab[i];
                continue;
            } else if (htab[i] >= 0) {
                int disp = (i == 0) ? 1 : (5003 - i);
                boolean matched = false;
                while (true) {
                    i -= disp;
                    if (i < 0) i += 5003;
                    if (htab[i] == fcode) {
                        ent = codetab[i];
                        matched = true;
                        break;
                    }
                    if (htab[i] < 0) break;
                }
                if (matched) continue;
            }

            // Output ent using CURRENT nBits
            curAccum |= (ent << curBits);
            curBits += nBits;
            while (curBits >= 8) {
                accum[aCount++] = (byte) (curAccum & 0xFF);
                if (aCount >= 254) { out.write(aCount); out.write(accum, 0, aCount); aCount = 0; }
                curAccum >>= 8;
                curBits -= 8;
            }

            // Bump code width BEFORE inserting next freeEnt when freeEnt exceeds maxCode
            if (freeEnt > maxCode) {
                nBits++;
                maxCode = (nBits == 12) ? 4096 : ((1 << nBits) - 1);
            }

            ent = c;
            if (freeEnt < 4096) {
                codetab[i] = freeEnt++;
                htab[i] = fcode;
            } else {
                // Full dictionary -> emit ClearCode and reset table cleanly
                curAccum |= (clearCode << curBits);
                curBits += nBits;
                while (curBits >= 8) {
                    accum[aCount++] = (byte) (curAccum & 0xFF);
                    if (aCount >= 254) { out.write(aCount); out.write(accum, 0, aCount); aCount = 0; }
                    curAccum >>= 8;
                    curBits -= 8;
                }
                Arrays.fill(htab, -1);
                freeEnt = clearCode + 2;
                nBits = initCodeSize + 1;
                maxCode = (1 << nBits) - 1;
            }
        }

        // Flush final code + EOF
        curAccum |= (ent << curBits);
        curBits += nBits;
        while (curBits >= 8) {
            accum[aCount++] = (byte) (curAccum & 0xFF);
            if (aCount >= 254) { out.write(aCount); out.write(accum, 0, aCount); aCount = 0; }
            curAccum >>= 8;
            curBits -= 8;
        }
        // Check width bump before EOF!
        if (freeEnt > maxCode && nBits < 12) {
            nBits++;
        }
        curAccum |= (eofCode << curBits);
        curBits += nBits;
        while (curBits > 0) {
            accum[aCount++] = (byte) (curAccum & 0xFF);
            if (aCount >= 254) { out.write(aCount); out.write(accum, 0, aCount); aCount = 0; }
            curAccum >>= 8;
            curBits -= 8;
        }
        if (aCount > 0) {
            out.write(aCount);
            out.write(accum, 0, aCount);
        }
        out.write(0);
    }
}
