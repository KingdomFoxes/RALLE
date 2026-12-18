package org.kingdomfoxes.ralle.cosmetics;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/** One reusable dynamic material texture per active style and resolution; render-thread owned. */
public final class NameplateTextures implements AutoCloseable {
    private static final long LIQUID_FRAME_NANOS = 33_333_333L;
    // Deduplicate multiple plates drawn in the same frame without beating against 60-360Hz refresh rates.
    private static final long SHADER_FRAME_NANOS = 1_000_000L;
    private static final AtomicInteger NEXT_ID = new AtomicInteger();
    private final Minecraft minecraft;
    private final Map<Key, Entry> textures = new HashMap<>();
    private final Map<NameplateStyle.Effect, Clock> clocks = new java.util.EnumMap<>(NameplateStyle.Effect.class);

    /** One shared phase across world, menu, head and preview. Restart after the style leaves view. */
    static final class Clock {
        private long start, last = Long.MIN_VALUE;

        float seconds(long now) {
            if (last == Long.MIN_VALUE || now - last > 1_000_000_000L) start = now;
            last = now;
            return (float) ((now - start) / 1_000_000_000d);
        }
    }

    public float seconds(NameplateStyle style, long now) {
        return clocks.computeIfAbsent(style.effect(), ignored -> new Clock()).seconds(now);
    }

    /** Called once during client initialization, before the first resource load. */
    public NameplateTextures(Minecraft minecraft) {
        this.minecraft = minecraft;
        NameplateMaterial.registerPipeline();
    }

    /** Call only on the render thread. Hidden surfaces do not update materials. */
    public Identifier texture(NameplateStyle style, double resolution, long nowNanos) {
        if (style.effect() == NameplateStyle.Effect.NOTHINGS_OKAY) return NameplateMaterial.CHECKER;
        Key key = new Key(style.id(), resolution);
        Entry entry = textures.get(key);
        if (entry == null) {
            int width = LiquidMaterial.width(resolution), height = LiquidMaterial.height(resolution);
            boolean liquid = style.effect() == NameplateStyle.Effect.LIQUID;
            AbstractTexture texture = liquid ? new MaterialTexture(style, new NativeImage(width, height, true))
                    : new NameplateMaterial(style.effect(), width, height);
            var id = Identifier.fromNamespaceAndPath("ralle", "dynamic/nameplate_" + NEXT_ID.incrementAndGet());
            try {
                minecraft.getTextureManager().register(id, texture);
            } catch (RuntimeException | Error failure) {
                texture.close();
                throw failure;
            }
            entry = new Entry(id, texture, liquid ? new int[width * height] : null);
            textures.put(key, entry);
        }
        float elapsed = seconds(style, nowNanos);
        long frameNanos = entry.texture instanceof NameplateMaterial ? SHADER_FRAME_NANOS : LIQUID_FRAME_NANOS;
        if (entry.lastUpdateNanos != Long.MIN_VALUE && nowNanos - entry.lastUpdateNanos < frameNanos) return entry.id;
        if (entry.texture instanceof NameplateMaterial gpu) {
            var layers = minecraft.getTextureManager().getTexture(gpu.layers());
            gpu.draw(elapsed, layers.getTextureView());
        } else {
            var liquid = (MaterialTexture) entry.texture;
            var image = liquid.getPixels();
            if (image == null) throw new IllegalStateException("Liquid nameplate texture was released");
            int width = image.getWidth(), height = image.getHeight();
            LiquidMaterial.fill(style, resolution, nowNanos / 1_000_000_000d,
                    width, height, entry.frame);
            for (int y = 0; y < height; y++) for (int x = 0; x < width; x++)
                image.setPixel(x, y, entry.frame[y * width + x]);
            liquid.upload();
        }
        entry.lastUpdateNanos = nowNanos;
        return entry.id;
    }

    /** Invalidate on disable and resource reload. */
    @Override public void close() {
        textures.values().forEach(entry -> minecraft.getTextureManager().release(entry.id));
        textures.clear();
        clocks.clear();
    }

    private record Key(String styleId, double resolution) {}

    /** Interpolate the fitted recipe rather than repeating uneven nearest-neighbor columns. */
    private static final class MaterialTexture extends DynamicTexture {
        MaterialTexture(NameplateStyle style, NativeImage image) {
            super(() -> "RALLE liquid nameplate " + style.id(), image);
            // The recipe is not tileable. Clamp edges so interpolation cannot wrap to the opposite side.
            sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        }
    }

    private static final class Entry {
        final Identifier id;
        final AbstractTexture texture;
        final int[] frame;
        long lastUpdateNanos = Long.MIN_VALUE;
        Entry(Identifier id, AbstractTexture texture, int[] frame) {
            this.id = id;
            this.texture = texture;
            this.frame = frame;
        }
    }
}
