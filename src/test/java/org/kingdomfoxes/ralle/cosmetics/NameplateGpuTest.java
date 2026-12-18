package org.kingdomfoxes.ralle.cosmetics;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.junit.jupiter.api.Test;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.lwjgl.glfw.GLFW.*;

/** Isolated Minecraft renderer, opt in with RALLE_GPU_TEST=1. */
class NameplateGpuTest {
    @Test void drawsAnimatedPlatesAtAllDensities() throws Exception {
        assumeTrue("1".equals(System.getenv("RALLE_GPU_TEST")));
        assertTrue(glfwInit()); glfwDefaultWindowHints(); glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3); glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
        glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
        long window = glfwCreateWindow(320, 180, "RALLE nameplate test", 0, 0);
        assertNotEquals(0, window);
        try {
            RenderSystem.initRenderThread();
            NameplateMaterial.registerPipeline();
            RenderSystem.initRenderer(window, 0, false, (id, type) -> {
                String extension = type == com.mojang.blaze3d.shaders.ShaderType.VERTEX ? ".vsh" : ".fsh";
                try (var source = getClass().getResourceAsStream("/assets/" + id.getNamespace() + "/shaders/" + id.getPath() + extension)) {
                    if (source == null) throw new IllegalStateException("Missing vanilla shader " + id);
                    return new String(source.readAllBytes(), StandardCharsets.UTF_8);
                } catch (java.io.IOException error) { throw new IllegalStateException(error); }
            }, false);
            try {
                for (double density : new double[]{.5, 1, 2}) {
                    int w = LiquidMaterial.width(density), h = LiquidMaterial.height(density);
                    for (var effect : java.util.List.of(NameplateStyle.Effect.DESPITE,
                            NameplateStyle.Effect.DEFEATED_CIRCLES, NameplateStyle.Effect.HELIOPOLIS)) {
                        try (var target = new NameplateMaterial(effect, w, h);
                             var stream = getClass().getResourceAsStream("/assets/ralle/" + target.layers().getPath());
                             var layers = new DynamicTexture(() -> "Layers", NativeImage.read(stream))) {
                            target.draw(0, layers.getTextureView());
                            var start = pixels(target, w, h);
                            assertTrue(Arrays.stream(start).distinct().count() > 100);
                            assertTrue(Arrays.stream(start).allMatch(p -> (p >>> 24) == 255));
                            target.draw(7, layers.getTextureView());
                            var later = pixels(target, w, h);
                            assertFalse(Arrays.equals(start, later));
                            if (effect == NameplateStyle.Effect.DESPITE) {
                                assertTrue(topGreen(later) > topGreen(start) + 20);
                                for (int second : new int[]{5, 6, 11}) {
                                    target.draw(second, layers.getTextureView());
                                    double brightness = topGreen(pixels(target, w, h));
                                    if (second == 5) assertTrue(brightness < topGreen(start) + 10);
                                    else assertTrue(brightness > topGreen(start) + 20);
                                }
                                target.draw(12, layers.getTextureView());
                                assertArrayEquals(start, pixels(target, w, h));
                            }
                            if (density == .5) {
                                var dir = java.nio.file.Files.createDirectories(java.nio.file.Path.of("build/nameplates"));
                                var image = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
                                for (int i = 0; i < later.length; i++) {
                                    int p = later[i];
                                    image.setRGB(i % w, i / w, (p & 255) << 16 | p & 0xff00 | (p >>> 16) & 255);
                                }
                                javax.imageio.ImageIO.write(image, "png", dir.resolve(effect + ".png").toFile());
                            }
                        }
                    }
                }
                assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
            } finally { RenderSystem.getDevice().close(); }
        } finally { GL.setCapabilities(null); glfwDestroyWindow(window); glfwTerminate(); }
    }

    private static double topGreen(int[] frame) {
        return Arrays.stream(frame, 0, frame.length / 4).map(p -> (p >>> 8) & 255).average().orElseThrow();
    }

    private static int[] pixels(NameplateMaterial source, int width, int height) {
        var result = new AtomicReference<int[]>();
        var encoder = RenderSystem.getDevice().createCommandEncoder();
        var buffer = RenderSystem.getDevice().createBuffer(() -> "Material readback", 9, (long) width * height * 4);
        encoder.copyTextureToBuffer(source.getTexture(), buffer, 0L, () -> {
            try (buffer; var mapped = encoder.mapBuffer(buffer, true, false)) {
                int[] data = new int[width * height];
                mapped.data().asIntBuffer().get(data); result.set(data);
            }
        }, 0);
        GL11.glFinish(); RenderSystem.executePendingTasks();
        assertNotNull(result.get()); return result.get();
    }

}
