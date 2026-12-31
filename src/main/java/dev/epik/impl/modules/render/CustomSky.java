// All Rights Reserved © Epik 2026
package dev.epik.impl.modules.render;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.epik.impl.Category;
import dev.epik.impl.Module;
import dev.epik.render.ShaderClock;
import dev.epik.render.ShaderPass;
import dev.epik.setting.BooleanSetting;
import dev.epik.setting.ColorSetting;
import dev.epik.setting.ModeSetting;
import dev.epik.setting.NumberSetting;
import dev.epik.setting.Setting;
import java.awt.Color;
import java.util.Arrays;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.material.FogType;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

public final class CustomSky extends Module {
    private static final int UNIFORM_SIZE = 64;

    private final ModeSetting mode = addSetting(new ModeSetting("Mode", Look.NORTHERN_LIGHTS.label,
        Arrays.stream(Look.values()).map(look -> look.label).toArray(String[]::new)));
    private final BooleanSetting customColors = addSetting(new BooleanSetting("Custom Colors", false));
    private final ColorSetting primary = addSetting(new ColorSetting("Primary Color", new Color(0x3DFFA0)));
    private final ColorSetting secondary = addSetting(new ColorSetting("Secondary Color", new Color(0x9A4DFF)));
    private final NumberSetting speed = addSetting(new NumberSetting("Speed", 1, 0, 4, 0.05));
    private final NumberSetting brightness = addSetting(new NumberSetting("Brightness", 1, 0.2, 2, 0.05));
    private final NumberSetting stars = addSetting(new NumberSetting("Stars", 1, 0, 2, 0.05));
    private final BooleanSetting fog = addSetting(new BooleanSetting("Match Fog", true));
    private final BooleanSetting clouds = addSetting(new BooleanSetting("Hide Clouds", true));
    private final ShaderClock clock = new ShaderClock();
    private GpuBuffer uniforms;

    private enum Look {
        NORTHERN_LIGHTS("Northern Lights", "northern_lights", 0x3DFFA0, 0x9A4DFF, 0.07f, 0.03f),
        GALAXY("Galaxy", "galaxy", 0x4F7BFF, 0xFF5FA8, 0.07f, 0.03f),
        SUNSET("Sunset", "sunset", 0xFF8A3C, 0x6A3FC8, 0.62f, 0.12f),
        ACID("Acid", "acid", 0xFF4FD8, 0x36E0FF, 0.2f, 0.2f);

        private final String label;
        private final Color primary;
        private final Color secondary;
        private final float primaryFog;
        private final float secondaryFog;
        private final RenderPipeline pipeline;

        Look(String label, String shader, int primary, int secondary, float primaryFog, float secondaryFog) {
            this.label = label;
            this.primary = new Color(primary);
            this.secondary = new Color(secondary);
            this.primaryFog = primaryFog;
            this.secondaryFog = secondaryFog;
            pipeline = ShaderPass.pipeline("sky_" + shader, "sky/" + shader)
                .withVertexShader(ShaderPass.id("core/sky"))
                .withUniform("Projection", UniformType.UNIFORM_BUFFER)
                .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
                .withUniform("LucidSky", UniformType.UNIFORM_BUFFER)
                .build();
        }

        private static Look byLabel(String label) {
            for (Look look : values()) {
                if (look.label.equals(label)) {
                    return look;
                }
            }

            return NORTHERN_LIGHTS;
        }
    }

    public CustomSky() {
        super("custom_sky", "Custom Sky", "Replaces the sky with animated shaders", Category.RENDER);
    }

    @Override
    public boolean shouldShowSetting(Setting<?> setting) {
        return setting != primary && setting != secondary || customColors.getValue();
    }

    public void render() {
        if (uniforms == null) {
            uniforms = ShaderPass.uniformBuffer("Lucid sky", UNIFORM_SIZE);
        }

        Look look = Look.byLabel(mode.getValue());
        float time = clock.advance(speed.getValue());
        Vector3f horizon = horizon(look);
        ShaderPass.upload(uniforms, builder -> {
            ShaderPass.putColor(builder, primaryColor(look));
            ShaderPass.putColor(builder, secondaryColor(look));
            builder.putVec4(horizon.x, horizon.y, horizon.z, 1);
            builder.putVec4(time, brightness.getValue().floatValue(), stars.getValue().floatValue(),
                fog.getValue() ? 1 : 0);
        });

        GpuBufferSlice transforms = RenderSystem.getDynamicUniforms().writeTransform(
            RenderSystem.getModelViewMatrix(), new Vector4f(1), new Vector3f(), new Matrix4f());
        ShaderPass.draw("Lucid sky", look.pipeline,
            Minecraft.getInstance().getMainRenderTarget().getColorTextureView(), pass -> {
                pass.setUniform("DynamicTransforms", transforms);
                pass.setUniform("LucidSky", uniforms);
            });
    }

    public Vector4f tintFog(Vector4f original, Camera camera) {
        Minecraft client = Minecraft.getInstance();
        if (!isEnabled() || !fog.getValue() || client.level == null
            || client.level.dimensionType().skybox() == DimensionType.Skybox.NONE
            || camera.getFluidInCamera() != FogType.NONE
            || camera.entity() instanceof LivingEntity entity
            && (entity.hasEffect(MobEffects.BLINDNESS) || entity.hasEffect(MobEffects.DARKNESS))) {
            return original;
        }

        Vector3f horizon = horizon(Look.byLabel(mode.getValue()));
        return new Vector4f(horizon.x, horizon.y, horizon.z, original.w);
    }

    public boolean hidesClouds() {
        return isEnabled() && clouds.getValue();
    }

    private Vector3f horizon(Look look) {
        float[] first = primaryColor(look).getRGBColorComponents(null);
        float[] second = secondaryColor(look).getRGBColorComponents(null);
        float light = brightness.getValue().floatValue();
        Vector3f color = new Vector3f();
        for (int channel = 0; channel < 3; channel++) {
            float value = first[channel] * look.primaryFog + second[channel] * look.secondaryFog;
            color.setComponent(channel, Math.min(1, value * light));
        }

        return color;
    }

    private Color primaryColor(Look look) {
        return customColors.getValue() ? primary.getValue() : look.primary;
    }

    private Color secondaryColor(Look look) {
        return customColors.getValue() ? secondary.getValue() : look.secondary;
    }

    @Override
    protected void onDisable() {
        clock.pause();
        if (uniforms != null) {
            uniforms.close();
            uniforms = null;
        }
    }
}
