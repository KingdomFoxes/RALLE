package org.kingdomfoxes.ralle.ui.owo;

import com.sun.management.ThreadMXBean;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.lang.management.ManagementFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HsvWheelRasterizerTest {
    private static final double TRIANGLE_OUTLINE_RADIUS = .9;

    @Test void pureJavaRgbHsvMatchesAwtExactly() {
        for (int r = 0; r <= 255; r += 17) {
            for (int g = 0; g <= 255; g += 17) {
                for (int b = 0; b <= 255; b += 17) {
                    int rgb = (r << 16) | (g << 8) | b;
                    float[] expected = Color.RGBtoHSB(r, g, b, null);
                    var actual = HsvColorModel.fromRgb(rgb);
                    assertEquals(expected[0], actual.hue(), 1e-6f);
                    assertEquals(expected[1], actual.saturation(), 1e-6f);
                    assertEquals(expected[2], actual.value(), 1e-6f);
                    assertEquals(Color.HSBtoRGB(actual.hue(), actual.saturation(), actual.value()) & 0xFFFFFF,
                            HsvColorModel.toRgb(actual));
                }
            }
        }
        for (int step = 0; step <= 360; step++) {
            float hue = step / 360.0f;
            assertEquals(Color.HSBtoRGB(hue, 1f, 1f) & 0xFFFFFF, HsvColorModel.pureHueRgb(hue));
        }
    }

    @Test void initialRenderAndHueRefreshMatchReferencePixelsAcrossSizesAndSectors() {
        float[] hues = {0f, 1f / 12f, 1f / 6f, 0.25f, 1f / 3f, 0.5f, 2f / 3f, 5f / 6f, 0.99f, 1f};
        for (int size : new int[] {15, 16, 64, 127, 128, 150, 151, 200}) {
            var rasterizer = new HsvWheelRasterizer(size);
            int[] actual = new int[size * size];
            int[] expected = new int[size * size];

            rasterizer.renderAll(hues[0], actual);
            referenceRender(size, hues[0], expected);
            assertFramesMatch(size, expected, actual);

            // Subsequent hue changes repaint only the interior triangle and match a full reference render.
            for (int i = 1; i < hues.length; i++) {
                rasterizer.renderTriangle(hues[i], actual);
                referenceRender(size, hues[i], expected);
                assertFramesMatch(size, expected, actual);
            }
        }
    }

    @Test void triangleRefreshAndHitQueriesAllocateZeroBytes() {
        var bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        if (!bean.isThreadAllocatedMemorySupported()) return;
        bean.setThreadAllocatedMemoryEnabled(true);
        long tid = Thread.currentThread().threadId();

        int size = 150;
        var rasterizer = new HsvWheelRasterizer(size);
        int[] pixels = new int[size * size];
        rasterizer.renderAll(0.15f, pixels);

        // Warm up JIT.
        for (int i = 0; i < 64; i++) {
            rasterizer.renderTriangle((i % 36) / 36f, pixels);
            HsvColorModel.hit(75.5, 60.5, size);
            HsvColorModel.insideTriangle(75.5, 60.5, size);
        }

        long beforeRefresh = bean.getThreadAllocatedBytes(tid);
        for (int i = 0; i < 64; i++) {
            rasterizer.renderTriangle((i % 36) / 36f, pixels);
        }
        long refreshAlloc = bean.getThreadAllocatedBytes(tid) - beforeRefresh;
        assertEquals(0L, refreshAlloc, "renderTriangle must not allocate");

        long beforeHit = bean.getThreadAllocatedBytes(tid);
        int hits = 0;
        for (int i = 0; i < 1000; i++) {
            if (HsvColorModel.hit(40 + (i % 70), 40 + (i / 15), size) != HsvColorModel.Hit.NONE) hits++;
        }
        long hitAlloc = bean.getThreadAllocatedBytes(tid) - beforeHit;
        assertTrue(hits > 0);
        assertEquals(0L, hitAlloc, "hit queries must not allocate");
    }

    private static void assertFramesMatch(int size, int[] expected, int[] actual) {
        int channelMismatches = 0;
        for (int yy = 0; yy < size; yy++) {
            for (int xx = 0; xx < size; xx++) {
                int idx = yy * size + xx;
                int exp = expected[idx];
                int act = actual[idx];
                if (exp == act) continue;
                // Alpha must always match identically (static wheel, border, outline, and background).
                assertEquals(exp >>> 24, act >>> 24, "Alpha mismatch at (" + xx + "," + yy + ") size=" + size);
                int dr = Math.abs(((exp >> 16) & 0xFF) - ((act >> 16) & 0xFF));
                int dg = Math.abs(((exp >> 8) & 0xFF) - ((act >> 8) & 0xFF));
                int db = Math.abs((exp & 0xFF) - (act & 0xFF));
                assertTrue(dr <= 1 && dg <= 1 && db <= 1,
                        "Pixel mismatch >1 LSB at (" + xx + "," + yy + ") size=" + size
                                + ": expected=0x" + Integer.toHexString(exp)
                                + " actual=0x" + Integer.toHexString(act));
                channelMismatches++;
            }
        }
        // Only rare half-integer rounding boundaries inside the triangle may differ by 1 LSB.
        assertTrue(channelMismatches <= size,
                "Too many 1-LSB rounding differences (" + channelMismatches + ") for size=" + size);
    }

    /** Exact pre-optimization rasterization algorithm kept here as the oracle. */
    private static void referenceRender(int pickerSize, float hueValue, int[] pixels) {
        double center = pickerSize / 2d;
        double outer = HsvColorModel.outerRadius(pickerSize);
        double coloredOuter = HsvColorModel.coloredOuterRadius(pickerSize);
        double inner = HsvColorModel.innerRadius(pickerSize);
        var triangle = referenceTriangle(pickerSize);
        for (int yy = 0; yy < pickerSize; yy++) {
            for (int xx = 0; xx < pickerSize; xx++) {
                double sampleX = xx + .5;
                double sampleY = yy + .5;
                double dx = sampleX - center;
                double dy = sampleY - center;
                double radius = Math.hypot(dx, dy);
                int color = 0;
                if (radius <= outer && radius > coloredOuter) {
                    color = 0xFFFFFFFF;
                } else if (radius <= coloredOuter && radius >= inner + 1) {
                    double angle = Math.atan2(dy, dx);
                    float wheelHue = (float) ((angle / (Math.PI * 2) + 1.25) % 1d);
                    color = 0xFF000000 | (Color.HSBtoRGB(wheelHue, 1, 1) & 0xFFFFFF);
                } else if (radius >= inner - 1 && radius < inner + 1) {
                    color = 0xFFFFFFFF;
                }

                double edgeDistance = Math.min(
                        referenceDistanceToSegment(sampleX, sampleY, triangle.hue(), triangle.white()),
                        Math.min(
                                referenceDistanceToSegment(sampleX, sampleY, triangle.white(), triangle.black()),
                                referenceDistanceToSegment(sampleX, sampleY, triangle.black(), triangle.hue())
                        )
                );
                if (edgeDistance <= TRIANGLE_OUTLINE_RADIUS) {
                    color = 0xFFFFFFFF;
                } else if (referenceInsideTriangle(sampleX, sampleY, pickerSize)) {
                    var sample = referenceUpdateTriangle(hueValue, sampleX, sampleY, pickerSize);
                    color = 0xFF000000 | (Color.HSBtoRGB(sample.hue(), sample.saturation(), sample.value()) & 0xFFFFFF);
                }
                pixels[yy * pickerSize + xx] = color;
            }
        }
    }

    private static HsvColorModel.Triangle referenceTriangle(int size) {
        double center = size / 2d;
        double radius = HsvColorModel.innerRadius(size);
        return new HsvColorModel.Triangle(
                referencePoint(center, center, radius, -Math.PI / 2),
                referencePoint(center, center, radius, -Math.PI / 2 - Math.PI * 2 / 3),
                referencePoint(center, center, radius, -Math.PI / 2 + Math.PI * 2 / 3)
        );
    }

    private static HsvColorModel.Point referencePoint(double cx, double cy, double radius, double angle) {
        return new HsvColorModel.Point(cx + Math.cos(angle) * radius, cy + Math.sin(angle) * radius);
    }

    private static boolean referenceInsideTriangle(double x, double y, int size) {
        var t = referenceTriangle(size);
        double[] w = referenceBarycentric(x, y, t);
        return w[0] >= 0 && w[1] >= 0 && w[2] >= 0;
    }

    private static HsvColorModel.Hsv referenceUpdateTriangle(float hue, double x, double y, int size) {
        var t = referenceTriangle(size);
        double[] w = referenceBarycentric(x, y, t);
        double nh = Math.max(0, w[0]);
        double nw = Math.max(0, w[1]);
        double nb = Math.max(0, w[2]);
        double total = nh + nw + nb;
        double hw = total == 0 ? 0 : nh / total;
        double ww = total == 0 ? 0 : nw / total;
        float value = (float) Math.clamp(hw + ww, 0, 1);
        float saturation = value <= .0001f ? 0 : (float) Math.clamp(hw / value, 0, 1);
        return new HsvColorModel.Hsv(hue, saturation, value);
    }

    private static double[] referenceBarycentric(double x, double y, HsvColorModel.Triangle triangle) {
        var a = triangle.hue();
        var b = triangle.white();
        var c = triangle.black();
        double denominator = (b.y() - c.y()) * (a.x() - c.x()) + (c.x() - b.x()) * (a.y() - c.y());
        double hue = ((b.y() - c.y()) * (x - c.x()) + (c.x() - b.x()) * (y - c.y())) / denominator;
        double white = ((c.y() - a.y()) * (x - c.x()) + (a.x() - c.x()) * (y - c.y())) / denominator;
        return new double[] {hue, white, 1 - hue - white};
    }

    private static double referenceDistanceToSegment(
            double x, double y, HsvColorModel.Point start, HsvColorModel.Point end
    ) {
        double segmentX = end.x() - start.x();
        double segmentY = end.y() - start.y();
        double lengthSquared = segmentX * segmentX + segmentY * segmentY;
        double progress = lengthSquared == 0 ? 0 : Math.clamp(
                ((x - start.x()) * segmentX + (y - start.y()) * segmentY) / lengthSquared, 0, 1);
        return Math.hypot(x - (start.x() + progress * segmentX), y - (start.y() + progress * segmentY));
    }
}
