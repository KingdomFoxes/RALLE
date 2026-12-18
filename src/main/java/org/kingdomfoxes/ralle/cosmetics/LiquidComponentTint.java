package org.kingdomfoxes.ralle.cosmetics;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.StringDecomposer;

import java.util.ArrayList;
import java.util.List;

/** Preserves text segments, resource-pack font, and click/hover styles while coloring the complete label. */
public final class LiquidComponentTint {
    private static final java.util.regex.Pattern USERNAME = java.util.regex.Pattern.compile("[A-Za-z0-9_]{1,16}");
    private static final FontDescription TYPEWRITER = font("nothings_okay");
    private static final FontDescription[] BLOCKS = {font("despite_0"), font("despite_1"),
            font("despite_2"), font("despite_3")};

    /** Centered x=0, y=0 outline offsets (0.50px spread) for Despite white and Nothing's Okay black outlines. */
    public static final float[][] OUTLINE_OFFSETS = {
            {-0.50f, 0f}, {0.50f, 0f}, {0f, -0.50f}, {0f, 0.50f},
            {-0.375f, -0.375f}, {0.375f, -0.375f}, {-0.375f, 0.375f}, {0.375f, 0.375f}
    };

    /** One text segment, its optional centered white outline component, and continuous vertical offset in logical pixels. */
    public record WaveSegment(Component text, Component outline, float dy) {}

    private LiquidComponentTint() {}

    private static FontDescription font(String path) {
        return new FontDescription.Resource(Identifier.fromNamespaceAndPath("ralle", path));
    }

    /** Continuous vertical offset matching Despite's Sine-InOut undulating center line (12s loop). */
    public static float despiteOffset(int letter, int length, float seconds) {
        double u = (letter + 0.5) / Math.max(1, length);
        return (float) (-1.75 * Math.sin(Math.TAU * (u * 1.15 - seconds / 2.0)));
    }

    /** Exact Despite channel 55 8-color cycle with horizontal Area Tint traveling across the IGN. */
    public static int despiteColor(int letter, int length, float seconds) {
        double u = (letter + 0.5) / Math.max(1, length);
        // 8-color cycle completing 3 full rotations per 12s (0.5s per step), shifted smoothly across X.
        double frame = seconds * 2.0 + 4.4 + 2.2 * u;
        int index = (int) Math.floor(frame);
        int color = ARGB.srgbLerp((float) (frame - index),
                HUES[Math.floorMod(index, HUES.length)], HUES[Math.floorMod(index + 1, HUES.length)]);
        // Subtle darker unlit run and occasional bright beat highlight from the level's pulse triggers.
        double pulse = u * 2.2 - seconds * 0.75;
        double frac = pulse - Math.floor(pulse);
        if (frac < 0.16) {
            color = ARGB.srgbLerp(0.32f, color, 0x001220);
        } else if (frac > 0.88) {
            color = ARGB.srgbLerp(0.28f, color, 0xffffff);
        }
        return color & 0xffffff;
    }

    /** The four ascents reference the default Minecraft ASCII sheet when rendered as one flat Component. */
    private static Style glyph(Style style, NameplateStyle.Effect effect, int letter, int length, float seconds, boolean smooth) {
        style = style.withBold(false).withItalic(false);
        if (effect == NameplateStyle.Effect.NOTHINGS_OKAY)
            return style.withoutShadow().withColor(0xffffff).withFont(TYPEWRITER);
        int color = despiteColor(letter, length, seconds);
        // Despite replaces the default dark offset drop-shadow with a centered white outline.
        style = style.withoutShadow().withColor(color);
        if (smooth) return style.withFont(FontDescription.DEFAULT);
        double u = (letter + 0.5) / Math.max(1, length);
        int ascent = (int) Math.round(1.5 + 1.5 * Math.sin(Math.TAU * (u * 1.15 - seconds / 2.0)));
        return style.withFont(BLOCKS[ascent]);
    }

    // Channel 55 colors from Despite.gmd (crisp vivid fills inside the white outline).
    private static final int[] HUES = {0xff2020, 0xff6700, 0xffd800, 0x3eff00,
            0x00fff6, 0x165dff, 0xc020ff, 0xff00b8};

    public static boolean custom(NameplateStyle style) {
        return style != null && (style.effect() == NameplateStyle.Effect.DESPITE
                || style.effect() == NameplateStyle.Effect.NOTHINGS_OKAY);
    }

    /** Native glyph shadow survives deferred nametag rendering, which disables the drawShadow flag. */
    public static Component whiteWithVanillaShadow(Component original) {
        return lettering(original, null, null, 0);
    }

    /** Split a Despite label into static prefix/suffix runs and per-letter smooth floating-point wave segments. */
    public static List<WaveSegment> despiteSegments(Component original, String ign, float seconds) {
        return outlinedSegments(original, ign, NameplateStyle.Effect.DESPITE, seconds);
    }

    /** Split a custom-outlined label (Despite or Nothing's Okay) into static runs and outlined username segments. */
    public static List<WaveSegment> outlinedSegments(Component original, String ign, NameplateStyle plate, float seconds) {
        return outlinedSegments(original, ign, plate == null ? null : plate.effect(), seconds);
    }

    private static List<WaveSegment> outlinedSegments(Component original, String ign, NameplateStyle.Effect effect, float seconds) {
        boolean wave = effect == NameplateStyle.Effect.DESPITE;
        boolean typewriter = effect == NameplateStyle.Effect.NOTHINGS_OKAY;
        int start = (wave || typewriter) && ign != null && USERNAME.matcher(ign).matches()
                ? NameplateRenderScope.usernameStart(StringDecomposer.getPlainText(original), ign) : -1;
        var segments = new ArrayList<WaveSegment>();
        var staticRun = new StringBuilder();
        Style[] runStyle = {null};
        MutableComponent[] staticComp = {null};
        var outlinedRun = new StringBuilder();
        Style[] outlinedStyle = {null};
        MutableComponent[] outlinedText = {null};
        MutableComponent[] outlinedStroke = {null};
        int[] cursor = {0};

        Runnable flushStatic = () -> {
            if (!staticRun.isEmpty()) {
                if (staticComp[0] == null) staticComp[0] = Component.empty();
                staticComp[0].append(Component.literal(staticRun.toString()).withStyle(runStyle[0]));
                staticRun.setLength(0);
                runStyle[0] = null;
            }
            if (staticComp[0] != null) {
                segments.add(new WaveSegment(staticComp[0], null, 0f));
                staticComp[0] = null;
            }
        };

        Runnable appendOutlinedRun = () -> {
            if (!outlinedRun.isEmpty()) {
                String text = outlinedRun.toString();
                Style letterStyle = outlinedStyle[0];
                Style outlineStyle = letterStyle.withColor(0x000000).withoutShadow();
                if (outlinedText[0] == null) outlinedText[0] = Component.empty();
                if (outlinedStroke[0] == null) outlinedStroke[0] = Component.empty();
                outlinedText[0].append(Component.literal(text).withStyle(letterStyle));
                outlinedStroke[0].append(Component.literal(text).withStyle(outlineStyle));
                outlinedRun.setLength(0);
                outlinedStyle[0] = null;
            }
        };

        Runnable flushOutlined = () -> {
            appendOutlinedRun.run();
            if (outlinedText[0] != null) {
                segments.add(new WaveSegment(outlinedText[0], outlinedStroke[0], 0f));
                outlinedText[0] = null;
                outlinedStroke[0] = null;
            }
        };

        StringDecomposer.iterateFormatted(original, Style.EMPTY, (index, style, codepoint) -> {
            int position = cursor[0] - start;
            cursor[0] += Character.charCount(codepoint);
            if (start >= 0 && position >= 0 && position < ign.length()) {
                flushStatic.run();
                if (wave) {
                    String ch = new String(Character.toChars(codepoint));
                    Style letterStyle = glyph(style, NameplateStyle.Effect.DESPITE, position, ign.length(), seconds, true);
                    Style outlineStyle = letterStyle.withColor(0xffffff).withoutShadow();
                    segments.add(new WaveSegment(
                            Component.literal(ch).withStyle(letterStyle),
                            Component.literal(ch).withStyle(outlineStyle),
                            despiteOffset(position, ign.length(), seconds)));
                } else {
                    Style letterStyle = glyph(style, NameplateStyle.Effect.NOTHINGS_OKAY, position, ign.length(), seconds, true);
                    if (!letterStyle.equals(outlinedStyle[0])) {
                        appendOutlinedRun.run();
                        outlinedStyle[0] = letterStyle;
                    }
                    outlinedRun.appendCodePoint(codepoint);
                }
            } else {
                flushOutlined.run();
                Style tinted = style.withColor(0xffffff).withShadowColor(0xff3f3f3f);
                if (!tinted.equals(runStyle[0])) {
                    if (!staticRun.isEmpty()) {
                        if (staticComp[0] == null) staticComp[0] = Component.empty();
                        staticComp[0].append(Component.literal(staticRun.toString()).withStyle(runStyle[0]));
                        staticRun.setLength(0);
                    }
                    runStyle[0] = tinted;
                }
                staticRun.appendCodePoint(codepoint);
            }
            return true;
        });
        flushOutlined.run();
        flushStatic.run();
        return segments;
    }

    public static Component lettering(Component original, String ign, NameplateStyle plate, float seconds) {
        int start = custom(plate) && ign != null && USERNAME.matcher(ign).matches()
                ? NameplateRenderScope.usernameStart(StringDecomposer.getPlainText(original), ign) : -1;
        int[] cursor = {0};
        MutableComponent result = Component.empty();
        var run = new StringBuilder();
        Style[] runStyle = {null};
        // Decode legacy section-sign codes before splitting glyphs: splitting "§f" would display an extra f.
        StringDecomposer.iterateFormatted(original, Style.EMPTY, (index, style, codepoint) -> {
            Style tinted = style.withColor(0xffffff).withShadowColor(0xff3f3f3f);
            int position = cursor[0] - start;
            if (start >= 0 && position >= 0 && position < ign.length())
                tinted = glyph(tinted, plate.effect(), position, ign.length(), seconds, false);
            cursor[0] += Character.charCount(codepoint);
            if (!tinted.equals(runStyle[0])) {
                if (!run.isEmpty()) result.append(Component.literal(run.toString()).withStyle(runStyle[0]));
                run.setLength(0);
                runStyle[0] = tinted;
            }
            run.appendCodePoint(codepoint);
            return true;
        });
        if (!run.isEmpty()) result.append(Component.literal(run.toString()).withStyle(runStyle[0]));
        return result;
    }
}
