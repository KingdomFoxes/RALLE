package org.kingdomfoxes.ralle.ui.owo;

/** Pure HSV conversion and wheel/triangle hit geometry shared by color editors. */
public final class HsvColorModel {
    private static final double HUE_ANGLE = -Math.PI / 2;
    private static final double WHITE_ANGLE = -Math.PI / 2 - Math.PI * 2 / 3;
    private static final double BLACK_ANGLE = -Math.PI / 2 + Math.PI * 2 / 3;
    static final double HUE_COS = Math.cos(HUE_ANGLE);
    static final double HUE_SIN = Math.sin(HUE_ANGLE);
    static final double WHITE_COS = Math.cos(WHITE_ANGLE);
    static final double WHITE_SIN = Math.sin(WHITE_ANGLE);
    static final double BLACK_COS = Math.cos(BLACK_ANGLE);
    static final double BLACK_SIN = Math.sin(BLACK_ANGLE);
    private static final double INV_UNIT_DENOM = 1.0 / (
            (WHITE_SIN - BLACK_SIN) * (HUE_COS - BLACK_COS)
                    + (BLACK_COS - WHITE_COS) * (HUE_SIN - BLACK_SIN)
    );
    static final double UNIT_HUE_DX = (WHITE_SIN - BLACK_SIN) * INV_UNIT_DENOM;
    static final double UNIT_HUE_DY = (BLACK_COS - WHITE_COS) * INV_UNIT_DENOM;
    static final double UNIT_WHITE_DX = (BLACK_SIN - HUE_SIN) * INV_UNIT_DENOM;
    static final double UNIT_WHITE_DY = (HUE_COS - BLACK_COS) * INV_UNIT_DENOM;

    private HsvColorModel() {}

    public static Hsv fromRgb(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        int cmax = Math.max(r, Math.max(g, b));
        int cmin = Math.min(r, Math.min(g, b));
        float brightness = cmax / 255.0f;
        float saturation = cmax != 0 ? (float) (cmax - cmin) / cmax : 0.0f;
        float hue;
        if (saturation == 0.0f) {
            hue = 0.0f;
        } else {
            float span = cmax - cmin;
            float redc = (cmax - r) / span;
            float greenc = (cmax - g) / span;
            float bluec = (cmax - b) / span;
            if (r == cmax) hue = bluec - greenc;
            else if (g == cmax) hue = 2.0f + redc - bluec;
            else hue = 4.0f + greenc - redc;
            hue /= 6.0f;
            if (hue < 0.0f) hue += 1.0f;
        }
        return new Hsv(hue, saturation, brightness);
    }

    public static int toRgb(Hsv hsv) {
        return toRgb(hsv.hue(), hsv.saturation(), hsv.value());
    }

    static int toRgb(float hue, float saturation, float brightness) {
        int r = 0, g = 0, b = 0;
        if (saturation == 0.0f) {
            r = g = b = (int) (brightness * 255.0f + 0.5f);
        } else {
            float h = (hue - (float) Math.floor(hue)) * 6.0f;
            float f = h - (float) Math.floor(h);
            float p = brightness * (1.0f - saturation);
            float q = brightness * (1.0f - saturation * f);
            float t = brightness * (1.0f - saturation * (1.0f - f));
            switch ((int) h) {
                case 0 -> {
                    r = (int) (brightness * 255.0f + 0.5f);
                    g = (int) (t * 255.0f + 0.5f);
                    b = (int) (p * 255.0f + 0.5f);
                }
                case 1 -> {
                    r = (int) (q * 255.0f + 0.5f);
                    g = (int) (brightness * 255.0f + 0.5f);
                    b = (int) (p * 255.0f + 0.5f);
                }
                case 2 -> {
                    r = (int) (p * 255.0f + 0.5f);
                    g = (int) (brightness * 255.0f + 0.5f);
                    b = (int) (t * 255.0f + 0.5f);
                }
                case 3 -> {
                    r = (int) (p * 255.0f + 0.5f);
                    g = (int) (q * 255.0f + 0.5f);
                    b = (int) (brightness * 255.0f + 0.5f);
                }
                case 4 -> {
                    r = (int) (t * 255.0f + 0.5f);
                    g = (int) (p * 255.0f + 0.5f);
                    b = (int) (brightness * 255.0f + 0.5f);
                }
                case 5 -> {
                    r = (int) (brightness * 255.0f + 0.5f);
                    g = (int) (p * 255.0f + 0.5f);
                    b = (int) (q * 255.0f + 0.5f);
                }
                default -> {}
            }
        }
        return ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
    }

    static int pureHueRgb(float hue) {
        float h = (hue - (float) Math.floor(hue)) * 6.0f;
        int sector = (int) h;
        float f = h - (float) Math.floor(h);
        int up = (int) (f * 255.0f + 0.5f);
        int down = (int) ((1.0f - f) * 255.0f + 0.5f);
        return switch (sector) {
            case 0 -> 0xFF0000 | (up << 8);
            case 1 -> (down << 16) | 0x00FF00;
            case 2 -> 0x00FF00 | up;
            case 3 -> (down << 8) | 0x0000FF;
            case 4 -> (up << 16) | 0x0000FF;
            case 5 -> 0xFF0000 | down;
            default -> 0;
        };
    }

    public static Hit hit(double x, double y, int size) {
        double center = size / 2d;
        double dx = x - center;
        double dy = y - center;
        double radiusSq = dx * dx + dy * dy;
        double outer = outerRadius(size);
        double inner = innerRadius(size);
        if (radiusSq >= inner * inner && radiusSq <= outer * outer) return Hit.WHEEL;
        return insideTriangle(x, y, size) ? Hit.TRIANGLE : Hit.NONE;
    }

    public static boolean insideTriangle(double x, double y, int size) {
        double center = size / 2d;
        double invRadius = 1.0 / innerRadius(size);
        double ux = (x - center) * invRadius - BLACK_COS;
        double uy = (y - center) * invRadius - BLACK_SIN;
        double hue = UNIT_HUE_DX * ux + UNIT_HUE_DY * uy;
        if (hue < 0) return false;
        double white = UNIT_WHITE_DX * ux + UNIT_WHITE_DY * uy;
        return white >= 0 && 1.0 - hue - white >= 0;
    }

    static Hsv updateWheel(Hsv current, double x, double y, int size) {
        double angle = Math.atan2(y - size / 2d, x - size / 2d);
        double turns = angle / (Math.PI * 2) + 1.25;
        float hue = (float) (turns >= 1.0 ? turns - 1.0 : turns);
        return new Hsv(hue, current.saturation(), current.value());
    }

    static Hsv updateTriangle(Hsv current, double x, double y, int size) {
        double center = size / 2d;
        double invRadius = 1.0 / innerRadius(size);
        double ux = (x - center) * invRadius - BLACK_COS;
        double uy = (y - center) * invRadius - BLACK_SIN;
        double rawHue = UNIT_HUE_DX * ux + UNIT_HUE_DY * uy;
        double rawWhite = UNIT_WHITE_DX * ux + UNIT_WHITE_DY * uy;
        double rawBlack = 1.0 - rawHue - rawWhite;
        double nextHue = Math.max(0, rawHue);
        double nextWhite = Math.max(0, rawWhite);
        double nextBlack = Math.max(0, rawBlack);
        double total = nextHue + nextWhite + nextBlack;
        double hueWeight = total == 0 ? 0 : nextHue / total;
        double whiteWeight = total == 0 ? 0 : nextWhite / total;
        float value = (float) Math.clamp(hueWeight + whiteWeight, 0, 1);
        float saturation = value <= .0001f ? 0 : (float) Math.clamp(hueWeight / value, 0, 1);
        return new Hsv(current.hue(), saturation, value);
    }

    static SelectionPoint triangleSelection(Hsv hsv, int size) {
        return new SelectionPoint(triangleSelectionX(hsv, size), triangleSelectionY(hsv, size));
    }

    static double triangleSelectionX(Hsv hsv, int size) {
        double center = size / 2d;
        double radius = innerRadius(size);
        double hueWeight = hsv.saturation() * hsv.value();
        double whiteWeight = (1 - hsv.saturation()) * hsv.value();
        double blackWeight = 1 - hsv.value();
        return center + radius * (HUE_COS * hueWeight + WHITE_COS * whiteWeight + BLACK_COS * blackWeight);
    }

    static double triangleSelectionY(Hsv hsv, int size) {
        double center = size / 2d;
        double radius = innerRadius(size);
        double hueWeight = hsv.saturation() * hsv.value();
        double whiteWeight = (1 - hsv.saturation()) * hsv.value();
        double blackWeight = 1 - hsv.value();
        return center + radius * (HUE_SIN * hueWeight + WHITE_SIN * whiteWeight + BLACK_SIN * blackWeight);
    }

    static Triangle triangle(int size) {
        double center = size / 2d;
        double radius = innerRadius(size);
        return new Triangle(
                new Point(center + HUE_COS * radius, center + HUE_SIN * radius),
                new Point(center + WHITE_COS * radius, center + WHITE_SIN * radius),
                new Point(center + BLACK_COS * radius, center + BLACK_SIN * radius)
        );
    }

    static double outerRadius(int size) {
        return Math.max(1, size / 2d - .5);
    }

    static double coloredOuterRadius(int size) {
        return Math.max(1, outerRadius(size) - 2);
    }

    static double innerRadius(int size) {
        return coloredOuterRadius(size) * .72;
    }

    public enum Hit { NONE, WHEEL, TRIANGLE }

    public record Hsv(float hue, float saturation, float value) {
        public Hsv {
            hue = Math.clamp(hue, 0, 1);
            saturation = Math.clamp(saturation, 0, 1);
            value = Math.clamp(value, 0, 1);
        }
    }

    record SelectionPoint(double x, double y) {}
    record Triangle(Point hue, Point white, Point black) {}
    record Point(double x, double y) {}
}
