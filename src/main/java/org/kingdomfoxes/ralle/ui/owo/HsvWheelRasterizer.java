package org.kingdomfoxes.ralle.ui.owo;

import com.mojang.blaze3d.platform.NativeImage;

/**
 * Reusable rasterizer for {@link HsvWheelTrianglePicker}.
 *
 * <p>The outer hue wheel, borders, and white triangle outline depend only on picker size, while
 * hue updates repaint only the convex interior triangle spans via linear barycentric stepping
 * with zero per-update heap allocations.</p>
 */
final class HsvWheelRasterizer {
    private static final double TRIANGLE_OUTLINE_RADIUS = .9;
    private static final double TRIANGLE_OUTLINE_RADIUS_SQ = TRIANGLE_OUTLINE_RADIUS * TRIANGLE_OUTLINE_RADIUS;
    private static final double TWO_PI = Math.PI * 2;

    private final int size;
    private final double center;
    private final double outerSq;
    private final double coloredOuterSq;
    private final double innerPlus1Sq;
    private final double innerMinus1Sq;

    private final double ax, ay, bx, by, cx, cy;
    private final double abx, aby, invAbLenSq;
    private final double bcx, bcy, invBcLenSq;
    private final double cax, cay, invCaLenSq;
    private final int triMinX, triMaxX, triMinY, triMaxY;

    private final double hDx, hDy, wDx, wDy;
    /** Packed per-row interior spans ((start << 16) | end) indexed by (yy - triMinY). */
    private final int[] triRowSpans;
    private int triSpanTop;
    private int triSpanBottom;
    private boolean spansComputed;

    HsvWheelRasterizer(int size) {
        if (size < 1 || size > Short.MAX_VALUE) {
            throw new IllegalArgumentException("Picker size must be between 1 and " + Short.MAX_VALUE);
        }
        this.size = size;
        this.center = size / 2d;
        double outer = HsvColorModel.outerRadius(size);
        double coloredOuter = HsvColorModel.coloredOuterRadius(size);
        double inner = HsvColorModel.innerRadius(size);
        this.outerSq = outer * outer;
        this.coloredOuterSq = coloredOuter * coloredOuter;
        double innerPlus1 = inner + 1;
        this.innerPlus1Sq = innerPlus1 * innerPlus1;
        double innerMinus1 = inner - 1;
        this.innerMinus1Sq = innerMinus1 <= 0 ? 0 : innerMinus1 * innerMinus1;

        this.ax = center + HsvColorModel.HUE_COS * inner;
        this.ay = center + HsvColorModel.HUE_SIN * inner;
        this.bx = center + HsvColorModel.WHITE_COS * inner;
        this.by = center + HsvColorModel.WHITE_SIN * inner;
        this.cx = center + HsvColorModel.BLACK_COS * inner;
        this.cy = center + HsvColorModel.BLACK_SIN * inner;

        this.abx = bx - ax;
        this.aby = by - ay;
        double abLenSq = abx * abx + aby * aby;
        this.invAbLenSq = abLenSq == 0 ? 0 : 1.0 / abLenSq;

        this.bcx = cx - bx;
        this.bcy = cy - by;
        double bcLenSq = bcx * bcx + bcy * bcy;
        this.invBcLenSq = bcLenSq == 0 ? 0 : 1.0 / bcLenSq;

        this.cax = ax - cx;
        this.cay = ay - cy;
        double caLenSq = cax * cax + cay * cay;
        this.invCaLenSq = caLenSq == 0 ? 0 : 1.0 / caLenSq;

        double pad = TRIANGLE_OUTLINE_RADIUS + 1.0;
        this.triMinX = Math.max(0, (int) Math.floor(Math.min(ax, Math.min(bx, cx)) - pad));
        this.triMaxX = Math.min(size - 1, (int) Math.ceil(Math.max(ax, Math.max(bx, cx)) + pad));
        this.triMinY = Math.max(0, (int) Math.floor(Math.min(ay, Math.min(by, cy)) - pad));
        this.triMaxY = Math.min(size - 1, (int) Math.ceil(Math.max(ay, Math.max(by, cy)) + pad));

        double invRadius = 1.0 / inner;
        this.hDx = HsvColorModel.UNIT_HUE_DX * invRadius;
        this.hDy = HsvColorModel.UNIT_HUE_DY * invRadius;
        this.wDx = HsvColorModel.UNIT_WHITE_DX * invRadius;
        this.wDy = HsvColorModel.UNIT_WHITE_DY * invRadius;

        this.triRowSpans = new int[Math.max(0, triMaxY - triMinY + 1)];
        this.triSpanTop = size;
        this.triSpanBottom = -1;
    }

    int size() {
        return size;
    }

    /** Paints the static hue wheel, borders, outline, and initial triangle interior. */
    void renderAll(float hue, NativeImage pixels) {
        resetSpans();
        // Clear full image first so callers reusing a NativeImage never retain stale pixels.
        for (int yy = 0; yy < size; yy++) {
            for (int xx = 0; xx < size; xx++) {
                pixels.setPixel(xx, yy, 0);
            }
        }
        renderWheelSymmetry(pixels);
        renderTriangleAndOutline(hue, pixels);
        spansComputed = true;
    }

    /** Paints the static hue wheel, borders, outline, and initial triangle interior into row-major ARGB. */
    void renderAll(float hue, int[] pixels) {
        if (pixels.length < size * size) {
            throw new IllegalArgumentException("Pixel buffer too small");
        }
        resetSpans();
        java.util.Arrays.fill(pixels, 0, size * size, 0);
        renderWheelSymmetry(pixels);
        renderTriangleAndOutline(hue, pixels);
        spansComputed = true;
    }

    /**
     * Exploit exact 8-fold symmetry of the centered pixel grid (xx + 0.5, yy + 0.5) around
     * (size / 2, size / 2) to evaluate radius and atan2 once per 8 symmetric ring pixels.
     */
    private void renderWheelSymmetry(NativeImage pixels) {
        int half = size / 2;
        for (int iy = half; iy < size; iy++) {
            double dy = iy + .5 - center;
            double dySq = dy * dy;
            if (dySq > outerSq) break;
            int my = size - 1 - iy;
            for (int ix = iy; ix < size; ix++) {
                double dx = ix + .5 - center;
                double rSq = dx * dx + dySq;
                if (rSq > outerSq) break;
                if (rSq < innerMinus1Sq) continue;
                int mx = size - 1 - ix;
                if (rSq > coloredOuterSq || rSq < innerPlus1Sq) {
                    stampOctantUniform(pixels, ix, iy, mx, my, 0xFFFFFFFF);
                } else {
                    double t = Math.atan2(dy, dx) / TWO_PI;
                    int c0 = 0xFF000000 | HsvColorModel.pureHueRgb((float) (0.25 + t));
                    int c1 = 0xFF000000 | HsvColorModel.pureHueRgb((float) (0.50 - t));
                    int c2 = 0xFF000000 | HsvColorModel.pureHueRgb((float) (0.50 + t));
                    int c3 = 0xFF000000 | HsvColorModel.pureHueRgb((float) (0.75 - t));
                    int c4 = 0xFF000000 | HsvColorModel.pureHueRgb((float) (0.75 + t));
                    int c5 = 0xFF000000 | HsvColorModel.pureHueRgb(t == 0.0 ? 0.0f : (float) (1.0 - t));
                    int c6 = 0xFF000000 | HsvColorModel.pureHueRgb((float) t);
                    int c7 = 0xFF000000 | HsvColorModel.pureHueRgb((float) (0.25 - t));
                    pixels.setPixel(ix, iy, c0);
                    pixels.setPixel(iy, ix, c1);
                    pixels.setPixel(my, ix, c2);
                    pixels.setPixel(mx, iy, c3);
                    pixels.setPixel(mx, my, c4);
                    pixels.setPixel(my, mx, c5);
                    pixels.setPixel(iy, mx, c6);
                    pixels.setPixel(ix, my, c7);
                }
            }
        }
    }

    private void renderWheelSymmetry(int[] pixels) {
        int half = size / 2;
        for (int iy = half; iy < size; iy++) {
            double dy = iy + .5 - center;
            double dySq = dy * dy;
            if (dySq > outerSq) break;
            int my = size - 1 - iy;
            int rowIy = iy * size;
            int rowMy = my * size;
            for (int ix = iy; ix < size; ix++) {
                double dx = ix + .5 - center;
                double rSq = dx * dx + dySq;
                if (rSq > outerSq) break;
                if (rSq < innerMinus1Sq) continue;
                int mx = size - 1 - ix;
                int rowIx = ix * size;
                int rowMx = mx * size;
                if (rSq > coloredOuterSq || rSq < innerPlus1Sq) {
                    pixels[rowIy + ix] = 0xFFFFFFFF;
                    pixels[rowIx + iy] = 0xFFFFFFFF;
                    pixels[rowIx + my] = 0xFFFFFFFF;
                    pixels[rowIy + mx] = 0xFFFFFFFF;
                    pixels[rowMy + mx] = 0xFFFFFFFF;
                    pixels[rowMx + my] = 0xFFFFFFFF;
                    pixels[rowMx + iy] = 0xFFFFFFFF;
                    pixels[rowMy + ix] = 0xFFFFFFFF;
                } else {
                    double t = Math.atan2(dy, dx) / TWO_PI;
                    pixels[rowIy + ix] = 0xFF000000 | HsvColorModel.pureHueRgb((float) (0.25 + t));
                    pixels[rowIx + iy] = 0xFF000000 | HsvColorModel.pureHueRgb((float) (0.50 - t));
                    pixels[rowIx + my] = 0xFF000000 | HsvColorModel.pureHueRgb((float) (0.50 + t));
                    pixels[rowIy + mx] = 0xFF000000 | HsvColorModel.pureHueRgb((float) (0.75 - t));
                    pixels[rowMy + mx] = 0xFF000000 | HsvColorModel.pureHueRgb((float) (0.75 + t));
                    pixels[rowMx + my] = 0xFF000000 | HsvColorModel.pureHueRgb(t == 0.0 ? 0.0f : (float) (1.0 - t));
                    pixels[rowMx + iy] = 0xFF000000 | HsvColorModel.pureHueRgb((float) t);
                    pixels[rowMy + ix] = 0xFF000000 | HsvColorModel.pureHueRgb((float) (0.25 - t));
                }
            }
        }
    }

    private static void stampOctantUniform(NativeImage pixels, int ix, int iy, int mx, int my, int color) {
        pixels.setPixel(ix, iy, color);
        pixels.setPixel(iy, ix, color);
        pixels.setPixel(my, ix, color);
        pixels.setPixel(mx, iy, color);
        pixels.setPixel(mx, my, color);
        pixels.setPixel(my, mx, color);
        pixels.setPixel(iy, mx, color);
        pixels.setPixel(ix, my, color);
    }

    private void renderTriangleAndOutline(float hue, NativeImage pixels) {
        float h = (hue - (float) Math.floor(hue)) * 6.0f;
        float f = h - (float) Math.floor(h);
        double hR, hG, hB;
        switch ((int) h) {
            case 0 -> { hR = 255.0; hG = f * 255.0; hB = 0.0; }
            case 1 -> { hR = (1.0f - f) * 255.0; hG = 255.0; hB = 0.0; }
            case 2 -> { hR = 0.0; hG = 255.0; hB = f * 255.0; }
            case 3 -> { hR = 0.0; hG = (1.0f - f) * 255.0; hB = 255.0; }
            case 4 -> { hR = f * 255.0; hG = 0.0; hB = 255.0; }
            case 5 -> { hR = 255.0; hG = 0.0; hB = (1.0f - f) * 255.0; }
            default -> { hR = 0.0; hG = 0.0; hB = 0.0; }
        }
        for (int yy = triMinY; yy <= triMaxY; yy++) {
            double sampleY = yy + .5;
            double sy = sampleY - cy;
            double rowWHBase = hDy * sy;
            double rowWWBase = wDy * sy;
            int rowStart = -1;
            int rowEnd = 0;
            for (int xx = triMinX; xx <= triMaxX; xx++) {
                double sampleX = xx + .5;
                if (isOnTriangleOutline(sampleX, sampleY)) {
                    pixels.setPixel(xx, yy, 0xFFFFFFFF);
                } else {
                    double sx = sampleX - cx;
                    double wH = hDx * sx + rowWHBase;
                    if (wH >= 0) {
                        double wW = wDx * sx + rowWWBase;
                        if (wW >= 0 && 1.0 - wH - wW >= 0) {
                            if (rowStart < 0) rowStart = xx;
                            rowEnd = xx + 1;
                            pixels.setPixel(xx, yy, packTriangleArgb(wH, wW, hR, hG, hB));
                        }
                    }
                }
            }
            recordRowSpan(yy, rowStart, rowEnd);
        }
    }

    private void renderTriangleAndOutline(float hue, int[] pixels) {
        float h = (hue - (float) Math.floor(hue)) * 6.0f;
        float f = h - (float) Math.floor(h);
        double hR, hG, hB;
        switch ((int) h) {
            case 0 -> { hR = 255.0; hG = f * 255.0; hB = 0.0; }
            case 1 -> { hR = (1.0f - f) * 255.0; hG = 255.0; hB = 0.0; }
            case 2 -> { hR = 0.0; hG = 255.0; hB = f * 255.0; }
            case 3 -> { hR = 0.0; hG = (1.0f - f) * 255.0; hB = 255.0; }
            case 4 -> { hR = f * 255.0; hG = 0.0; hB = 255.0; }
            case 5 -> { hR = 255.0; hG = 0.0; hB = (1.0f - f) * 255.0; }
            default -> { hR = 0.0; hG = 0.0; hB = 0.0; }
        }
        for (int yy = triMinY; yy <= triMaxY; yy++) {
            int rowOffset = yy * size;
            double sampleY = yy + .5;
            double sy = sampleY - cy;
            double rowWHBase = hDy * sy;
            double rowWWBase = wDy * sy;
            int rowStart = -1;
            int rowEnd = 0;
            for (int xx = triMinX; xx <= triMaxX; xx++) {
                double sampleX = xx + .5;
                if (isOnTriangleOutline(sampleX, sampleY)) {
                    pixels[rowOffset + xx] = 0xFFFFFFFF;
                } else {
                    double sx = sampleX - cx;
                    double wH = hDx * sx + rowWHBase;
                    if (wH >= 0) {
                        double wW = wDx * sx + rowWWBase;
                        if (wW >= 0 && 1.0 - wH - wW >= 0) {
                            if (rowStart < 0) rowStart = xx;
                            rowEnd = xx + 1;
                            pixels[rowOffset + xx] = packTriangleArgb(wH, wW, hR, hG, hB);
                        }
                    }
                }
            }
            recordRowSpan(yy, rowStart, rowEnd);
        }
    }

    /** Repaints only the hue-dependent interior triangle pixels in-place with zero allocations. */
    void renderTriangle(float hue, NativeImage pixels) {
        if (!spansComputed) {
            renderAll(hue, pixels);
            return;
        }
        float h = (hue - (float) Math.floor(hue)) * 6.0f;
        float f = h - (float) Math.floor(h);
        double hR, hG, hB;
        switch ((int) h) {
            case 0 -> { hR = 255.0; hG = f * 255.0; hB = 0.0; }
            case 1 -> { hR = (1.0f - f) * 255.0; hG = 255.0; hB = 0.0; }
            case 2 -> { hR = 0.0; hG = 255.0; hB = f * 255.0; }
            case 3 -> { hR = 0.0; hG = (1.0f - f) * 255.0; hB = 255.0; }
            case 4 -> { hR = f * 255.0; hG = 0.0; hB = 255.0; }
            case 5 -> { hR = 255.0; hG = 0.0; hB = (1.0f - f) * 255.0; }
            default -> { hR = 0.0; hG = 0.0; hB = 0.0; }
        }

        double stepW = wDx * 255.0;
        double stepR = hDx * hR + stepW;
        double stepG = hDx * hG + stepW;
        double stepB = hDx * hB + stepW;

        for (int yy = triSpanTop; yy <= triSpanBottom; yy++) {
            int span = triRowSpans[yy - triMinY];
            int start = span >>> 16;
            int end = span & 0xFFFF;
            if (start >= end) continue;
            double sx = start + .5 - cx;
            double sy = yy + .5 - cy;
            double wH = hDx * sx + hDy * sy;
            double wW = wDx * sx + wDy * sy;
            double white = wW * 255.0 + 0.5;
            double r = wH * hR + white;
            double g = wH * hG + white;
            double b = wH * hB + white;
            for (int xx = start; xx < end; xx++) {
                pixels.setPixel(xx, yy, packClampedArgb(r, g, b));
                r += stepR;
                g += stepG;
                b += stepB;
            }
        }
    }

    /** Repaints only the hue-dependent interior triangle pixels into row-major ARGB with zero allocations. */
    void renderTriangle(float hue, int[] pixels) {
        if (!spansComputed) {
            renderAll(hue, pixels);
            return;
        }
        float h = (hue - (float) Math.floor(hue)) * 6.0f;
        float f = h - (float) Math.floor(h);
        double hR, hG, hB;
        switch ((int) h) {
            case 0 -> { hR = 255.0; hG = f * 255.0; hB = 0.0; }
            case 1 -> { hR = (1.0f - f) * 255.0; hG = 255.0; hB = 0.0; }
            case 2 -> { hR = 0.0; hG = 255.0; hB = f * 255.0; }
            case 3 -> { hR = 0.0; hG = (1.0f - f) * 255.0; hB = 255.0; }
            case 4 -> { hR = f * 255.0; hG = 0.0; hB = 255.0; }
            case 5 -> { hR = 255.0; hG = 0.0; hB = (1.0f - f) * 255.0; }
            default -> { hR = 0.0; hG = 0.0; hB = 0.0; }
        }

        double stepW = wDx * 255.0;
        double stepR = hDx * hR + stepW;
        double stepG = hDx * hG + stepW;
        double stepB = hDx * hB + stepW;

        for (int yy = triSpanTop; yy <= triSpanBottom; yy++) {
            int span = triRowSpans[yy - triMinY];
            int start = span >>> 16;
            int end = span & 0xFFFF;
            if (start >= end) continue;
            int rowOffset = yy * size;
            double sx = start + .5 - cx;
            double sy = yy + .5 - cy;
            double wH = hDx * sx + hDy * sy;
            double wW = wDx * sx + wDy * sy;
            double white = wW * 255.0 + 0.5;
            double r = wH * hR + white;
            double g = wH * hG + white;
            double b = wH * hB + white;
            for (int xx = start; xx < end; xx++) {
                pixels[rowOffset + xx] = packClampedArgb(r, g, b);
                r += stepR;
                g += stepG;
                b += stepB;
            }
        }
    }

    private void resetSpans() {
        triSpanTop = size;
        triSpanBottom = -1;
    }

    private void recordRowSpan(int yy, int rowStart, int rowEnd) {
        int index = yy - triMinY;
        if (rowStart >= 0) {
            triRowSpans[index] = (rowStart << 16) | rowEnd;
            if (yy < triSpanTop) triSpanTop = yy;
            triSpanBottom = yy;
        } else {
            triRowSpans[index] = 0;
        }
    }

    private boolean isOnTriangleOutline(double x, double y) {
        return distanceToSegmentSq(x, y, ax, ay, abx, aby, invAbLenSq) <= TRIANGLE_OUTLINE_RADIUS_SQ
                || distanceToSegmentSq(x, y, bx, by, bcx, bcy, invBcLenSq) <= TRIANGLE_OUTLINE_RADIUS_SQ
                || distanceToSegmentSq(x, y, cx, cy, cax, cay, invCaLenSq) <= TRIANGLE_OUTLINE_RADIUS_SQ;
    }

    private static double distanceToSegmentSq(
            double x, double y,
            double startX, double startY,
            double segmentX, double segmentY,
            double invLengthSq
    ) {
        double px = x - startX;
        double py = y - startY;
        double progress = (px * segmentX + py * segmentY) * invLengthSq;
        if (progress < 0) progress = 0;
        else if (progress > 1) progress = 1;
        double dx = px - progress * segmentX;
        double dy = py - progress * segmentY;
        return dx * dx + dy * dy;
    }

    private static int packTriangleArgb(double wH, double wW, double hR, double hG, double hB) {
        double white = wW * 255.0 + 0.5;
        return packClampedArgb(wH * hR + white, wH * hG + white, wH * hB + white);
    }

    private static int packClampedArgb(double r, double g, double b) {
        int ri = (int) r;
        int gi = (int) g;
        int bi = (int) b;
        if (((ri | gi | bi) & ~0xFF) != 0) {
            ri = Math.clamp(ri, 0, 255);
            gi = Math.clamp(gi, 0, 255);
            bi = Math.clamp(bi, 0, 255);
        }
        return 0xFF000000 | (ri << 16) | (gi << 8) | bi;
    }
}
