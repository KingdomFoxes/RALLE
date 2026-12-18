package org.kingdomfoxes.ralle.cosmetics;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LiquidComponentTintTest {
    @Test void customFontTracksOnlyTheWholeIgnAcrossFormattingBoundaries() {
        var prefix = new FontDescription.Resource(Identifier.fromNamespaceAndPath("example", "rank"));
        var label = Component.literal("PlayerX \ue001 Pla\u00a7ayer [FOX]").withStyle(Style.EMPTY.withFont(prefix));
        var style = NameplateStyle.byId("despite").orElseThrow();
        var first = LiquidComponentTint.lettering(label, "Player", style, 0);
        assertEquals("PlayerX \ue001 Player [FOX]", first.getString());
        assertNotEquals(first, LiquidComponentTint.lettering(label, "Player", style, 1));
        assertEquals(first, LiquidComponentTint.lettering(label, "Player", style, 12));
        var fonts = new ArrayList<FontDescription>();
        first.getVisualOrderText().accept((index, s, cp) -> { fonts.add(s.getFont()); return true; });
        assertTrue(fonts.subList(0, 10).stream().allMatch(prefix::equals));
        assertTrue(fonts.subList(10, 16).stream().distinct().count() > 1);
        assertTrue(fonts.subList(16, fonts.size()).stream().allMatch(prefix::equals));
        var fallback = LiquidComponentTint.lettering(label, "Player", NameplateStyle.MISSING, 0);
        assertEquals(fallback, LiquidComponentTint.lettering(label, "Player", NameplateStyle.MISSING, 9));
        assertEquals(6f, NameplateStyle.MISSING.uMax(120, 20));
        assertEquals(1f, style.uMax(120, 20));

        assertEquals(8, LiquidComponentTint.OUTLINE_OFFSETS.length);
        assertArrayEquals(new float[]{-0.50f, 0f}, LiquidComponentTint.OUTLINE_OFFSETS[0]);
        assertArrayEquals(new float[]{-0.375f, -0.375f}, LiquidComponentTint.OUTLINE_OFFSETS[4]);

        var smooth = LiquidComponentTint.despiteSegments(label, "Player", 0.25f);
        assertEquals(8, smooth.size()); // prefix + 6 IGN chars + suffix
        assertEquals(0f, smooth.getFirst().dy());
        assertNull(smooth.getFirst().outline());
        assertEquals(0f, smooth.getLast().dy());
        assertNull(smooth.getLast().outline());
        assertEquals("PlayerX \ue001 Player [FOX]",
                smooth.stream().map(s -> s.text().getString()).collect(java.util.stream.Collectors.joining()));
        assertTrue(smooth.subList(1, 7).stream().allMatch(s -> s.outline() != null
                && s.outline().getStyle().getColor().getValue() == 0xffffff
                && s.text().getStyle().getShadowColor() != null && s.text().getStyle().getShadowColor() == 0));
        assertTrue(smooth.subList(1, 7).stream().anyMatch(s -> Math.abs(s.dy() - Math.round(s.dy())) > 0.05f));
        assertEquals(smooth, LiquidComponentTint.despiteSegments(label, "Player", 12.25f));

        var typewriter = LiquidComponentTint.outlinedSegments(label, "Player", NameplateStyle.MISSING, 0f);
        assertEquals(3, typewriter.size()); // prefix + grouped IGN + suffix
        assertNull(typewriter.getFirst().outline());
        assertNull(typewriter.getLast().outline());
        var ignSeg = typewriter.get(1);
        assertEquals("Player", ignSeg.text().getString());
        assertEquals(0f, ignSeg.dy());
        assertNotNull(ignSeg.outline());
        assertEquals("Player", ignSeg.outline().getString());
        var typewriterFont = new FontDescription.Resource(Identifier.fromNamespaceAndPath("ralle", "nothings_okay"));
        ignSeg.text().getVisualOrderText().accept((index, s, cp) -> {
            assertEquals(0xffffff, s.getColor().getValue());
            assertEquals(0, s.getShadowColor());
            assertEquals(typewriterFont, s.getFont());
            return true;
        });
        ignSeg.outline().getVisualOrderText().accept((index, s, cp) -> {
            assertEquals(0x000000, s.getColor().getValue());
            assertEquals(0, s.getShadowColor());
            assertEquals(typewriterFont, s.getFont());
            return true;
        });
    }

    @Test void decoratedLabelUsesTheNativeShadowEvenWithDeferredDrawShadowDisabled() {
        List<Integer> shadows = new ArrayList<>();
        var font = CosmeticTestFont.create(shadows::add);
        var resource = new FontDescription.Resource(Identifier.fromNamespaceAndPath("example", "icons"));
        var hover = new HoverEvent.ShowText(Component.literal("Player"));
        var original = Component.literal("§fPlayer\ue001😀")
                .withStyle(Style.EMPTY.withFont(resource).withHoverEvent(hover).withShadowColor(0));
        var decorated = LiquidComponentTint.whiteWithVanillaShadow(original);
        assertEquals("Player\ue001😀", decorated.getString());
        assertEquals(0, original.getStyle().getShadowColor());
        decorated.getVisualOrderText().accept((index, style, codepoint) -> {
            assertEquals(resource, style.getFont());
            assertSame(hover, style.getHoverEvent());
            assertEquals(0xffffff, style.getColor().getValue());
            return true;
        });

        var nativeLabel = Component.literal(decorated.getString()).withStyle(Style.EMPTY.withFont(resource));
        for (int color : new int[] {0xffffffff, 0x80ffffff}) {
            shadows.clear();
            font.prepareText(nativeLabel.getVisualOrderText(), 0, 0, color, true, false, 0);
            var expected = List.copyOf(shadows);
            assertEquals(8, expected.size());
            assertTrue(expected.stream().allMatch(shadow -> shadow != 0));
            shadows.clear();
            font.prepareText(decorated.getVisualOrderText(), 0, 0, color, false, false, 0);
            assertEquals(expected, shadows);
        }
    }

    @Test void legacyColorsNeverBecomeExtraLettersAndResetKeepsTheInheritedFontAndHover() {
        var font = CosmeticTestFont.create();
        var resource = new FontDescription.Resource(Identifier.fromNamespaceAndPath("example", "icons"));
        var hover = new HoverEvent.ShowText(Component.literal("Player"));
        var inherited = Style.EMPTY.withFont(resource).withHoverEvent(hover);
        var original = Component.literal("§fPlayer§lX§r\ue001😀").withStyle(inherited);
        var tinted = LiquidComponentTint.whiteWithVanillaShadow(original);

        assertEquals("PlayerX\ue001😀", tinted.getString());
        assertEquals(font.width(original), font.width(tinted));
        List<Style> styles = new ArrayList<>();
        tinted.getVisualOrderText().accept((index, style, codepoint) -> { styles.add(style); return true; });
        assertEquals(9, styles.size()); // Supplementary emoji remains one glyph.
        assertTrue(styles.get(6).isBold());
        assertFalse(styles.get(7).isBold());
        for (Style style : styles) {
            assertEquals(resource, style.getFont());
            assertSame(hover, style.getHoverEvent());
            assertEquals(0xffffff, style.getColor().getValue());
        }
    }

    @Test void originalComponentsStayUntouchedAndEquivalentStylesShareOneRun() {
        var original = Component.literal("§aA§fB");
        var tinted = LiquidComponentTint.whiteWithVanillaShadow(original);
        assertEquals("§aA§fB", original.getString());
        assertEquals("AB", tinted.getString());
        assertEquals(1, tinted.getSiblings().size());
        assertEquals(0xffffff, tinted.getSiblings().getFirst().getStyle().getColor().getValue());
    }
}
