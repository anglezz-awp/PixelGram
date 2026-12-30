package org.pixelgram;

import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;

import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;

/**
 * Compact pure-Java animated GIF encoder (GIF89a, LZW, Netscape 2.0 infinite loop).
 * Converts Telegram's MP4-backed saved GIFs into real looping animated GIFs under 650 KB
 * so both Android (Movie) and Windows (QMovie) animate them without changing server rules.
 */
public final class PixelGramGifEncoder {

    private static final int MAX_OUT_BYTES = 625 * 1024;
    private static final int[] BAYER_4X4 = {
             0,  8,  2, 10,
            12,  4, 14,  6,
             3, 11,  1,  9,
            15,  7, 13,  5
    };

    private PixelGramGifEncoder() {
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
            // Cap loop capture to first 3.6s so frames stay smooth and compact
            long sampleDurMs = Math.min(durMs, 3600L);

            int[][] profiles = {
                    {288, 12},
                    {240, 10},
                    {208, 9},
                    {176, 8},
                    {144, 6}
            };

            for (int[] prof : profiles) {
                int maxW = prof[0];
                int framesCount = prof[1];
                int delayCs = Math.max(6, Math.min(20, Math.round((sampleDurMs / (float) framesCount) / 10f)));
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
            for (int i = 0; i < framesCount; i++) {
                long tUs = (sampleDurMs * 1000L * i) / Math.max(1, framesCount);
                Bitmap raw = mmr.getFrameAtTime(tUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if (raw == null && i > 0) {
                    raw = mmr.getFrameAtTime(tUs, MediaMetadataRetriever.OPTION_CLOSEST);
                }
                if (raw == null) {
                    if (i == 0) return null;
                    frames[i] = frames[i - 1];
                    continue;
                }
                if (outW == 0) {
                    int rw = raw.getWidth();
                    int rh = raw.getHeight();
                    if (rw > maxW) {
                        outW = maxW;
                        outH = Math.max(1, Math.round(rh * (maxW / (float) rw)));
                    } else {
                        outW = rw;
                        outH = rh;
                    }
                    // Keep height reasonable for banner aspect ratio
                    if (outH > maxW) {
                        outW = Math.max(1, Math.round(outW * (maxW / (float) outH)));
                        outH = maxW;
                    }
                }
                Bitmap scaled = (raw.getWidth() == outW && raw.getHeight() == outH)
                        ? raw
                        : Bitmap.createScaledBitmap(raw, outW, outH, true);
                if (scaled != raw) raw.recycle();
                frames[i] = scaled;
            }
            if (outW <= 0 || outH <= 0 || frames[0] == null) return null;

            // Build uniform 6-6-6 RGB palette (216 colors) + 40 neutral/midtone slots = 256 colors
            byte[] palette = buildPalette256();
            ByteArrayOutputStream out = new ByteArrayOutputStream(262144);
            writeHeader(out, outW, outH, palette);

            int[] pixels = new int[outW * outH];
            byte[] indices = new byte[outW * outH];
            for (int i = 0; i < framesCount; i++) {
                Bitmap f = frames[i];
                if (f == null) continue;
                f.getPixels(pixels, 0, outW, 0, 0, outW, outH);
                quantizeDither(pixels, outW, outH, indices);
                writeGraphicControlExt(out, delayCs);
                writeImageDescriptor(out, outW, outH);
                writeLzwData(out, indices, 8);
                if (out.size() > MAX_OUT_BYTES + 16384) {
                    return null;
                }
            }
            out.write(0x3B); // GIF trailer
            return out.toByteArray();
        } finally {
            for (int i = 0; i < frames.length; i++) {
                Bitmap b = frames[i];
                if (b != null) {
                    boolean dup = false;
                    for (int j = i + 1; j < frames.length; j++) {
                        if (frames[j] == b) { dup = true; break; }
                    }
                    if (!dup && !b.isRecycled()) b.recycle();
                }
            }
        }
    }

    private static byte[] buildPalette256() {
        byte[] pal = new byte[256 * 3];
        int idx = 0;
        // 6x6x6 RGB cube = 216 entries
        for (int r = 0; r < 6; r++) {
            for (int g = 0; g < 6; g++) {
                for (int b = 0; b < 6; b++) {
                    pal[idx++] = (byte) (r * 51);
                    pal[idx++] = (byte) (g * 51);
                    pal[idx++] = (byte) (b * 51);
                }
            }
        }
        // Extra 40 grayscale ramp entries for smooth skin & shadows
        for (int i = 0; i < 40; i++) {
            int v = Math.min(255, Math.round((i / 39f) * 255f));
            pal[idx++] = (byte) v;
            pal[idx++] = (byte) v;
            pal[idx++] = (byte) v;
        }
        return pal;
    }

    private static void quantizeDither(int[] argb, int w, int h, byte[] outIdx) {
        for (int y = 0; y < h; y++) {
            int rowOff = y * w;
            int by = (y & 3) << 2;
            for (int x = 0; x < w; x++) {
                int c = argb[rowOff + x];
                int dither = (BAYER_4X4[by | (x & 3)] - 8) * 2;
                int r = clampByte(((c >> 16) & 0xFF) + dither);
                int g = clampByte(((c >> 8) & 0xFF) + dither);
                int b = clampByte((c & 0xFF) + dither);

                // Near-neutral pixels snap to smooth grayscale ramp (216..255)
                int maxC = Math.max(r, Math.max(g, b));
                int minC = Math.min(r, Math.min(g, b));
                if ((maxC - minC) <= 10) {
                    int gray = (r * 77 + g * 150 + b * 29) >> 8;
                    int gi = 216 + Math.min(39, Math.round((gray / 255f) * 39f));
                    outIdx[rowOff + x] = (byte) gi;
                } else {
                    int qr = (r + 25) / 51;
                    int qg = (g + 25) / 51;
                    int qb = (b + 25) / 51;
                    if (qr > 5) qr = 5;
                    if (qg > 5) qg = 5;
                    if (qb > 5) qb = 5;
                    outIdx[rowOff + x] = (byte) (qr * 36 + qg * 6 + qb);
                }
            }
        }
    }

    private static int clampByte(int v) {
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }

    private static void writeHeader(ByteArrayOutputStream out, int w, int h, byte[] pal) throws IOException {
        out.write(new byte[]{'G', 'I', 'F', '8', '9', 'a'});
        writeShort(out, w);
        writeShort(out, h);
        out.write(0xF7); // Global Color Table flag=1, color res=7, sort=0, size=7 (256 colors)
        out.write(0);    // Background color index
        out.write(0);    // Pixel aspect ratio
        out.write(pal);
        // Netscape 2.0 loop forever extension
        out.write(new byte[]{0x21, (byte) 0xFF, 0x0B});
        out.write(new byte[]{'N', 'E', 'T', 'S', 'C', 'A', 'P', 'E', '2', '.', '0'});
        out.write(new byte[]{0x03, 0x01, 0x00, 0x00, 0x00});
    }

    private static void writeGraphicControlExt(ByteArrayOutputStream out, int delayCs) {
        out.write(0x21);
        out.write(0xF9);
        out.write(4);
        out.write(0x04); // Disposal: do not dispose
        writeShort(out, delayCs);
        out.write(0);
        out.write(0);
    }

    private static void writeImageDescriptor(ByteArrayOutputStream out, int w, int h) {
        out.write(0x2C);
        writeShort(out, 0);
        writeShort(out, 0);
        writeShort(out, w);
        writeShort(out, h);
        out.write(0); // Use Global Color Table
    }

    private static void writeShort(ByteArrayOutputStream out, int v) {
        out.write(v & 0xFF);
        out.write((v >> 8) & 0xFF);
    }

    // Classic fast GIF LZW compressor (hash table 5003)
    private static void writeLzwData(ByteArrayOutputStream out, byte[] pixels, int initCodeSize) {
        out.write(initCodeSize);
        int clearCode = 1 << initCodeSize;
        int eofCode = clearCode + 1;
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

        int pos = 0;
        int ent = pixels[pos++] & 0xFF;

        // Emit ClearCode
        curAccum = clearCode;
        curBits = nBits;
        while (curBits >= 8) {
            accum[aCount++] = (byte) (curAccum & 0xFF);
            if (aCount >= 254) {
                out.write(aCount);
                out.write(accum, 0, aCount);
                aCount = 0;
            }
            curAccum >>= 8;
            curBits -= 8;
        }

        while (pos < pixels.length) {
            int c = pixels[pos++] & 0xFF;
            int fcode = (c << 12) + ent;
            int i = (c << 4) ^ ent;
            if (htab[i] == fcode) {
                ent = codetab[i];
                continue;
            }
            if (htab[i] >= 0) {
                int disp = (i == 0) ? 1 : (5003 - i);
                boolean hit = false;
                do {
                    i -= disp;
                    if (i < 0) i += 5003;
                    if (htab[i] == fcode) {
                        ent = codetab[i];
                        hit = true;
                        break;
                    }
                } while (htab[i] > 0);
                if (hit) continue;
            }

            // Output ent
            curAccum |= (ent << curBits);
            curBits += nBits;
            while (curBits >= 8) {
                accum[aCount++] = (byte) (curAccum & 0xFF);
                if (aCount >= 254) {
                    out.write(aCount);
                    out.write(accum, 0, aCount);
                    aCount = 0;
                }
                curAccum >>= 8;
                curBits -= 8;
            }

            if (freeEnt > maxCode) {
                nBits++;
                maxCode = (nBits == 12) ? 4096 : ((1 << nBits) - 1);
            }

            ent = c;
            if (freeEnt < 4096) {
                codetab[i] = freeEnt++;
                htab[i] = fcode;
            } else {
                Arrays.fill(htab, -1);
                freeEnt = clearCode + 2;
                curAccum |= (clearCode << curBits);
                curBits += nBits;
                while (curBits >= 8) {
                    accum[aCount++] = (byte) (curAccum & 0xFF);
                    if (aCount >= 254) {
                        out.write(aCount);
                        out.write(accum, 0, aCount);
                        aCount = 0;
                    }
                    curAccum >>= 8;
                    curBits -= 8;
                }
                nBits = initCodeSize + 1;
                maxCode = (1 << nBits) - 1;
            }
        }

        // Flush final ent + EOF
        curAccum |= (ent << curBits);
        curBits += nBits;
        while (curBits >= 8) {
            accum[aCount++] = (byte) (curAccum & 0xFF);
            if (aCount >= 254) {
                out.write(aCount);
                out.write(accum, 0, aCount);
                aCount = 0;
            }
            curAccum >>= 8;
            curBits -= 8;
        }
        curAccum |= (eofCode << curBits);
        curBits += nBits;
        while (curBits > 0) {
            accum[aCount++] = (byte) (curAccum & 0xFF);
            if (aCount >= 254) {
                out.write(aCount);
                out.write(accum, 0, aCount);
                aCount = 0;
            }
            curAccum >>= 8;
            curBits -= 8;
        }
        if (aCount > 0) {
            out.write(aCount);
            out.write(accum, 0, aCount);
        }
        out.write(0); // Block terminator
    }
}
