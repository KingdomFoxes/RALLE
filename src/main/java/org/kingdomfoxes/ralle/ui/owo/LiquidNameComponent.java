package org.kingdomfoxes.ralle.ui.owo;

import io.wispforest.owo.ui.base.BaseUIComponent;
import io.wispforest.owo.ui.core.OwoUIGraphics;
import io.wispforest.owo.ui.core.Sizing;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.kingdomfoxes.ralle.RalleClient;
import org.kingdomfoxes.ralle.cosmetics.LiquidComponentTint;
import org.kingdomfoxes.ralle.cosmetics.NameplateStyle;

/** RALLE-owned LFG name surface; native font and row hit geometry remain authoritative. */
final class LiquidNameComponent extends BaseUIComponent {
    private final Component star;
    private final Component username;
    private final NameplateStyle style;

    LiquidNameComponent(String ign, boolean host, NameplateStyle style) {
        this.style = style;
        this.star = host ? RalleTheme.ui(Component.literal("★ ")) : Component.empty();
        this.username = RalleTheme.ui(Component.literal(ign));
        var font = Minecraft.getInstance().font;
        var measured = lettering(username, style);
        sizing(Sizing.fixed(Math.min(104, font.width(star) + font.width(measured) + 4)),
                Sizing.fixed(font.lineHeight + 4));
    }

    @Override public void draw(OwoUIGraphics graphics, int mouseX, int mouseY, float partialTicks, float delta) {
        drawName(graphics, star, lettering(username, style), style, x + 2, y + 2, 100);
    }

    /** Resolve once so the settings preview measures the exact glyphs it draws. */
    static Component lettering(Component username, NameplateStyle style) {
        if (!LiquidComponentTint.custom(style)) return username;
        try {
            float seconds = RalleClient.context().cosmeticTextures().seconds(style, System.nanoTime());
            return LiquidComponentTint.lettering(username, username.getString(), style, seconds);
        } catch (RuntimeException unavailable) {
            // A cosmetic failure must leave the roster readable.
            return username;
        }
    }

    static void drawName(GuiGraphics graphics, Component star, Component username,
                         NameplateStyle style, int textX, int textY, int available) {
        var font = Minecraft.getInstance().font;
        graphics.drawString(font, star, textX, textY, 0xffffffff, true);
        int prefix = font.width(star);
        float fit = Math.clamp((float) (available - prefix) / Math.max(1, font.width(username)), 0f, 1f);
        graphics.pose().pushMatrix();
        try {
            graphics.pose().translate(textX + prefix, textY);
            graphics.pose().scale(fit, 1f);
            if (LiquidComponentTint.custom(style)) {
                try {
                    float seconds = RalleClient.context().cosmeticTextures().seconds(style, System.nanoTime());
                    var segments = LiquidComponentTint.outlinedSegments(username, username.getString(), style, seconds);
                    float cx = 0f;
                    for (var seg : segments) {
                        if (seg.outline() != null) {
                            for (float[] offset : LiquidComponentTint.OUTLINE_OFFSETS) {
                                graphics.pose().pushMatrix();
                                graphics.pose().translate(cx + offset[0], seg.dy() + offset[1]);
                                graphics.drawString(font, seg.outline(), 0, 0, 0xffffffff, false);
                                graphics.pose().popMatrix();
                            }
                        }
                        cx += font.width(seg.text());
                    }
                    cx = 0f;
                    for (var seg : segments) {
                        graphics.pose().pushMatrix();
                        graphics.pose().translate(cx, seg.dy());
                        graphics.drawString(font, seg.text(), 0, 0, 0xffffffff, seg.outline() == null);
                        graphics.pose().popMatrix();
                        cx += font.width(seg.text());
                    }
                    return;
                } catch (RuntimeException unavailable) {
                    // Fall back to standard string draw if textures/clock are unavailable.
                }
            }
            graphics.drawString(font, username, 0, 0, 0xffffffff, true);
        } finally { graphics.pose().popMatrix(); }
    }
}
