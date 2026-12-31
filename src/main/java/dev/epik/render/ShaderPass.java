// All Rights Reserved © Epik 2026
package dev.epik.render;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.awt.Color;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.function.Consumer;
import net.minecraft.resources.Identifier;
import org.lwjgl.system.MemoryStack;

public final class ShaderPass {
    private ShaderPass() {
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("lucid", path);
    }

    public static RenderPipeline.Builder pipeline(String name, String fragment) {
        return RenderPipeline.builder()
            .withLocation(id("pipeline/" + name))
            .withVertexShader("core/screenquad")
            .withFragmentShader(id("core/" + fragment))
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .withoutBlend()
            .withVertexFormat(DefaultVertexFormat.EMPTY, VertexFormat.Mode.TRIANGLES);
    }

    public static GpuBuffer uniformBuffer(String name, int size) {
        return RenderSystem.getDevice().createBuffer(() -> name,
            GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, size);
    }

    public static void upload(GpuBuffer buffer, Consumer<Std140Builder> writer) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            Std140Builder builder = Std140Builder.onStack(stack, (int) buffer.size());
            writer.accept(builder);
            RenderSystem.getDevice().createCommandEncoder().writeToBuffer(buffer.slice(), builder.get());
        }
    }

    public static void putColor(Std140Builder builder, Color color) {
        builder.putVec4(color.getRed() / 255f, color.getGreen() / 255f, color.getBlue() / 255f, 1);
    }

    public static void draw(String name, RenderPipeline pipeline, GpuTextureView target, Consumer<RenderPass> bindings) {
        draw(name, pipeline, target, null, bindings);
    }

    public static void draw(String name, RenderPipeline pipeline, GpuTextureView target, GpuTextureView depth,
        Consumer<RenderPass> bindings) {
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
            .createRenderPass(() -> name, target, OptionalInt.empty(), depth, OptionalDouble.empty())) {
            pass.setPipeline(pipeline);
            RenderSystem.bindDefaultUniforms(pass);
            bindings.accept(pass);
            pass.draw(0, 3);
        }
    }
}
