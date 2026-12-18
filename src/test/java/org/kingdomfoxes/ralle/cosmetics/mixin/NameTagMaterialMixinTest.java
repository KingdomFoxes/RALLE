package org.kingdomfoxes.ralle.cosmetics.mixin;

import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.network.chat.Component;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.kingdomfoxes.ralle.cosmetics.CosmeticAppearance;
import org.kingdomfoxes.ralle.cosmetics.CosmeticTestFont;
import org.kingdomfoxes.ralle.cosmetics.LiquidComponentTint;
import org.kingdomfoxes.ralle.cosmetics.NameplateRenderScope;
import org.kingdomfoxes.ralle.cosmetics.NameplateStyle;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class NameTagMaterialMixinTest {
    private final NameTagMaterialMixin hook = new NameTagMaterialMixin() {};

    @Test void materialReplacesBackgroundInEveryPassWithoutAffectingOtherLabels() throws Exception {
        var label = Component.literal("Player");
        var finalLabel = Component.literal("\ue001 Player [Fox]");
        var score = Component.literal("123 points");
        var style = NameplateStyle.byId("supporter-gold").orElseThrow();
        var appearance = new CosmeticAppearance(1);
        Method background = NameTagMaterialMixin.class.getDeclaredMethod("ralle$replaceVanillaBackground",
                Matrix4f.class, float.class, float.class, Component.class,
                int.class, int.class, int.class, double.class);
        background.setAccessible(true);
        assertEquals(0x40000000, background(background, finalLabel, 0x40000000));
        try (var scope = NameplateRenderScope.open(style, appearance, "Player", label, score, null)) {
            assertEquals(0x40000000, background(background, finalLabel, 0x40000000));
            scope.submit(finalLabel, () -> {
                for (int opacity : new int[] {0, 0x40000000, 0xff000000}) {
                    // Vanilla defaults and externally overridden opacity must all yield no rectangle.
                    assertEquals(0, background(background, finalLabel, opacity));
                    assertEquals(opacity, background(background, score, opacity));
                    assertEquals(opacity, background(background, Component.literal("Other"), opacity));
                }
                try (var nested = NameplateRenderScope.open(null, null, "Other", null, null, null)) {
                    assertEquals(0x40000000, background(background, finalLabel, 0x40000000));
                }
                assertEquals(0, background(background, finalLabel, 0x40000000));
            });
            assertEquals(0x40000000, background(background, finalLabel, 0x40000000));
        }
        assertEquals(0x40000000, background(background, finalLabel, 0x40000000));
    }

    @Test void outlinedNameTagsEmitAllOutlinesBehindAllForegroundGlyphs() throws Exception {
        var font = CosmeticTestFont.create();
        var label = Component.literal("\ue001 Player");
        var style = NameplateStyle.byId("despite").orElseThrow();
        var segments = LiquidComponentTint.outlinedSegments(label, "Player", style, 0.25f);
        var basePose = new Matrix4f().scale(0.025f, -0.025f, 0.025f);
        var normal = new ArrayList<>(List.of(
                new SubmitNodeStorage.NameTagSubmit(basePose, -20f, 0f, label, 240, 0xffffffff, 0, 16d)));
        var seethrough = new ArrayList<>(List.of(
                new SubmitNodeStorage.NameTagSubmit(basePose, -20f, 0f, label, 240, 0x80ffffff, 0, 16d)));

        Method expand = NameTagMaterialMixin.class.getDeclaredMethod("ralle$expandOutlinedSegments",
                List.class, Component.class, List.class, Font.class, boolean.class);
        expand.setAccessible(true);
        expand.invoke(null, normal, label, segments, font, false);
        expand.invoke(null, seethrough, label, segments, font, true);

        int outlineCount = 6 * LiquidComponentTint.OUTLINE_OFFSETS.length;
        assertEquals(outlineCount + segments.size(), normal.size());
        for (int i = 0; i < outlineCount; i++) {
            float z = normal.get(i).pose().transformPosition(new Vector3f(0, 0, 0)).z;
            assertEquals(0f, z, 1e-6f);
            assertEquals(0xffffffff, normal.get(i).color());
            assertTrue((seethrough.get(i).color() >>> 24) < 0x80);
        }
        // Static prefix stays at base Z (vanilla shadow lifts its own face), outlined IGN letters lift by +0.03f.
        assertEquals(0f, normal.get(outlineCount).pose().transformPosition(new Vector3f(0, 0, 0)).z, 1e-6f);
        for (int i = outlineCount + 1; i < normal.size(); i++) {
            float z = normal.get(i).pose().transformPosition(new Vector3f(0, 0, 0)).z;
            assertEquals(0.03f * 0.025f, z, 1e-6f);
        }
    }

    private int background(Method method, Component label, int opacity) {
        try {
            return (int) method.invoke(hook, new Matrix4f(), 0f, 0f, label, 0, -1, opacity, 0d);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }
}
