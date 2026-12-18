package org.kingdomfoxes.ralle.cosmetics;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import org.lwjgl.system.MemoryStack;

import java.util.OptionalInt;

/** GPU-only target. Vanilla GUI and world passes can sample it just like a resource-pack texture. */
final class NameplateMaterial extends AbstractTexture {
    private static final Identifier WIND = Identifier.fromNamespaceAndPath("ralle", "textures/nameplate/heliopolis_wind.png");
    private static final Identifier DEBRIS = Identifier.fromNamespaceAndPath("ralle", "textures/nameplate/debris.png");
    static final Identifier CHECKER = Identifier.fromNamespaceAndPath("ralle", "textures/nameplate/nothings_okay.png");
    private static final RenderPipeline PIPELINE = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("ralle", "pipeline/nameplate"))
            .withVertexShader("core/screenquad")
            .withFragmentShader(Identifier.fromNamespaceAndPath("ralle", "core/nameplate"))
            .withSampler("LayerMap").withUniform("Plate", UniformType.UNIFORM_BUFFER)
            .withDepthWrite(false).withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES).build();
    private GpuBuffer uniform;
    private final int mode;

    /** Register before Minecraft precompiles its pipelines on the initial resource load. */
    static void registerPipeline() {
        RenderPipelines.register(PIPELINE);
    }

    NameplateMaterial(NameplateStyle.Effect effect, int width, int height) {
        mode = switch (effect) {
            case DESPITE -> 1;
            case DEFEATED_CIRCLES -> 2;
            case HELIOPOLIS -> 3;
            default -> throw new IllegalArgumentException("Expected animated shader material");
        };
        var device = RenderSystem.getDevice();
        try {
            texture = device.createTexture(() -> "RALLE " + effect,
                    GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_COPY_SRC,
                    TextureFormat.RGBA8, width, height, 1, 1);
            textureView = device.createTextureView(texture);
            sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
            uniform = device.createBuffer(() -> "RALLE material parameters",
                    GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, 16);
        } catch (RuntimeException | Error failure) {
            close();
            throw failure;
        }
    }

    Identifier layers() {
        // Despite is procedural. Bind the tiny checker to keep the shared sampler complete.
        return switch (mode) {
            case 2 -> DEBRIS;
            case 3 -> WIND;
            default -> CHECKER;
        };
    }

    void draw(float seconds, GpuTextureView layers) {
        var encoder = RenderSystem.getDevice().createCommandEncoder();
        try (var stack = MemoryStack.stackPush()) {
            var data = stack.malloc(16);
            data.putFloat(seconds).putFloat(mode).putLong(0).flip();
            encoder.writeToBuffer(uniform.slice(), data);
        }
        try (var pass = encoder.createRenderPass(() -> "RALLE nameplate", getTextureView(), OptionalInt.empty())) {
            pass.setPipeline(PIPELINE);
            pass.setUniform("Plate", uniform);
            pass.bindTexture("LayerMap", layers, RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR));
            pass.draw(0, 3);
        }
    }

    @Override public void close() {
        if (uniform != null) { uniform.close(); uniform = null; }
        super.close();
    }
}
