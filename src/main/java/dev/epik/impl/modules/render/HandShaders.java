// All Rights Reserved © Epik 2026
package dev.epik.impl.modules.render;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.PoseStack;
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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

public final class HandShaders extends Module {
    private static final int UNIFORM_SIZE = 64;
    private static final int MAX_PLAYERS = 32;
    private static final int PLAYER_UNIFORM_SIZE = 80 + MAX_PLAYERS * 16;
    private static final float REFERENCE_HEIGHT = 1080;
    private static final Stages FIRST_PERSON = new Stages(false);
    private static final Stages THIRD_PERSON = new Stages(true);
    private static final RenderPipeline DEPTH = stage("hand_depth", "hand_depth", true)
        .withSampler("HandDepthSampler")
        .withSampler("SceneDepthSampler")
        .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
        .withDepthWrite(true)
        .withColorWrite(false)
        .build();

    private final List<AvatarRenderState> players = new ArrayList<>();

    private final ModeSetting mode = addSetting(new ModeSetting("Mode", Look.GLASS.label,
        Arrays.stream(Look.values()).map(look -> look.label).toArray(String[]::new)));
    private final BooleanSetting customColors = addSetting(new BooleanSetting("Custom Colors", false));
    private final ColorSetting primary = addSetting(new ColorSetting("Primary Color", new Color(0x9FD8FF)));
    private final ColorSetting secondary = addSetting(new ColorSetting("Secondary Color", new Color(0xC9A6FF)));
    private final NumberSetting opacity = addSetting(new NumberSetting("Opacity", 1, 0, 1, 0.05));
    private final NumberSetting speed = addSetting(new NumberSetting("Speed", 1, 0, 4, 0.05));
    private final BooleanSetting glow = addSetting(new BooleanSetting("Glow", true));
    private final NumberSetting glowStrength = addSetting(new NumberSetting("Glow Strength", 0.6, 0.1, 2, 0.05));
    private final BooleanSetting outline = addSetting(new BooleanSetting("Outline", true));
    private final NumberSetting outlineWidth = addSetting(new NumberSetting("Outline Width", 1.5, 0.5, 6, 0.25));
    private final BooleanSetting fullBody = addSetting(new BooleanSetting("Full Body", false));
    private final BooleanSetting others = addSetting(new BooleanSetting("Other Players", false));
    private final ShaderClock clock = new ShaderClock();
    private GpuBuffer uniforms;
    private GpuBuffer playerUniforms;
    private RenderTarget scene;
    private RenderTarget hand;
    private RenderTarget mask;
    private RenderTarget blur;

    private enum Look {
        GLASS("Glass", "glass", 0x9FD8FF, 0xC9A6FF),
        CHROME("Chrome", "chrome", 0x8FB4E8, 0x3B3F58),
        LAVA("Lava", "lava", 0xFFB02E, 0xF03A0C),
        GALAXY("Galaxy", "galaxy", 0x4A6BFF, 0xE255C8),
        SMOKE("Smoke", "smoke", 0xB79CFF, 0x5A2BD6),
        HOLOGRAM("Hologram", "hologram", 0x3DE6FF, 0xFF4FA3);

        private final String label;
        private final Color primary;
        private final Color secondary;
        private final RenderPipeline firstPerson;
        private final RenderPipeline thirdPerson;

        Look(String label, String shader, int primary, int secondary) {
            this.label = label;
            this.primary = new Color(primary);
            this.secondary = new Color(secondary);
            firstPerson = pipeline(shader, false);
            thirdPerson = pipeline(shader, true);
        }

        private static RenderPipeline pipeline(String shader, boolean world) {
            RenderPipeline.Builder builder = stage("hand_" + shader, "hand/" + shader, world)
                .withUniform("Projection", UniformType.UNIFORM_BUFFER)
                .withUniform("LucidHand", UniformType.UNIFORM_BUFFER)
                .withSampler("SceneSampler")
                .withSampler("HandSampler")
                .withSampler("HandDepthSampler")
                .withSampler("HandGlowSampler");
            return world ? builder.withUniform("LucidPlayers", UniformType.UNIFORM_BUFFER)
                .withSampler("SceneDepthSampler").build() : builder.build();
        }

        private static Look byLabel(String label) {
            for (Look look : values()) {
                if (look.label.equals(label)) {
                    return look;
                }
            }

            return GLASS;
        }
    }

    private static final class Stages {
        private final RenderPipeline mask;
        private final RenderPipeline blurX;
        private final RenderPipeline blurY;

        private Stages(boolean world) {
            RenderPipeline.Builder builder = stage("hand_mask", "hand_mask", world).withSampler("HandDepthSampler");
            mask = world ? builder.withSampler("SceneDepthSampler").build() : builder.build();
            blurX = stage("hand_blur_x", "hand_blur", world).withSampler("InSampler").build();
            blurY = stage("hand_blur_y", "hand_blur", world).withShaderDefine("VERTICAL")
                .withSampler("InSampler").build();
        }
    }

    private static RenderPipeline.Builder stage(String name, String fragment, boolean world) {
        return world ? ShaderPass.pipeline(name + "_world", fragment).withShaderDefine("THIRD_PERSON")
            : ShaderPass.pipeline(name, fragment);
    }

    public HandShaders() {
        super("hand_shaders", "Hand Shaders", "Draws your hands, held items, and players with shaders", Category.RENDER);
    }

    @Override
    public boolean shouldShowSetting(Setting<?> setting) {
        if (setting == primary || setting == secondary) {
            return customColors.getValue();
        }

        if (setting == glowStrength) {
            return glow.getValue();
        }

        return setting != outlineWidth || outline.getValue();
    }

    public void splitPlayer(Entity entity, float partialTick, EntityRenderState state) {
        Minecraft client = Minecraft.getInstance();
        if (!isEnabled() || !(entity instanceof Player) || !shades(client, entity)
            || !(state instanceof AvatarRenderState original) || original.isSpectator
            || !(client.getEntityRenderDispatcher().extractEntity(entity, partialTick)
                instanceof AvatarRenderState shaded)) {
            return;
        }

        shaded.nameTag = null;
        shaded.scoreText = null;
        shaded.leashStates = null;
        shaded.displayFireAnimation = false;
        shaded.shadowPieces.clear();
        shaded.outlineColor = EntityRenderState.NO_OUTLINE;
        hideBody(original);
        players.add(shaded);
    }

    private boolean shades(Minecraft client, Entity entity) {
        if (entity == client.player) {
            return fullBody.getValue() && !client.options.getCameraType().isFirstPerson();
        }

        return others.getValue();
    }

    private static void hideBody(AvatarRenderState state) {
        state.isInvisible = true;
        state.isInvisibleToPlayer = true;
        state.isAutoSpinAttack = false;
        state.headEquipment = ItemStack.EMPTY;
        state.chestEquipment = ItemStack.EMPTY;
        state.legsEquipment = ItemStack.EMPTY;
        state.feetEquipment = ItemStack.EMPTY;
        state.rightHandItemState.clear();
        state.leftHandItemState.clear();
        state.headItem.clear();
        state.heldOnHead.clear();
        state.wornHeadType = null;
        state.arrowCount = 0;
        state.stingerCount = 0;
        state.parrotOnLeftShoulder = null;
        state.parrotOnRightShoulder = null;
    }

    private void uploadPlayers(CameraRenderState camera) {
        if (playerUniforms == null) {
            playerUniforms = ShaderPass.uniformBuffer("Lucid players", PLAYER_UNIFORM_SIZE);
        }

        Matrix4f viewToWorld = RenderSystem.getModelViewMatrix().invert(new Matrix4f());
        int count = Math.min(MAX_PLAYERS, players.size());
        ShaderPass.upload(playerUniforms, builder -> {
            builder.putMat4f(viewToWorld);
            builder.putVec4(count, 0, 0, 0);
            for (int index = 0; index < MAX_PLAYERS; index++) {
                if (index >= count) {
                    builder.putVec4(0, 0, 0, 0);
                    continue;
                }

                AvatarRenderState player = players.get(index);
                builder.putVec4((float) (player.x - camera.pos.x),
                    (float) (player.y - camera.pos.y) + player.boundingBoxHeight / 2,
                    (float) (player.z - camera.pos.z), player.id % 64);
            }
        });
    }

    public void renderWorld(CameraRenderState camera) {
        if (players.isEmpty()) {
            return;
        }

        Minecraft client = Minecraft.getInstance();
        RenderTarget main = client.getMainRenderTarget();
        MultiBufferSource.BufferSource buffers = client.renderBuffers().bufferSource();
        buffers.endBatch();
        uploadPlayers(camera);
        prepareTargets(main);
        copy(main, scene);
        scene.copyDepthFrom(main);
        RenderSystem.getDevice().createCommandEncoder()
            .clearColorAndDepthTextures(hand.getColorTexture(), 0, hand.getDepthTexture(), 1);

        GpuTextureView previousColor = RenderSystem.outputColorTextureOverride;
        GpuTextureView previousDepth = RenderSystem.outputDepthTextureOverride;
        RenderSystem.outputColorTextureOverride = hand.getColorTextureView();
        RenderSystem.outputDepthTextureOverride = hand.getDepthTextureView();
        try {
            for (AvatarRenderState player : players) {
                client.getEntityRenderDispatcher().submit(player, camera, player.x - camera.pos.x,
                    player.y - camera.pos.y, player.z - camera.pos.z, new PoseStack(),
                    client.gameRenderer.getSubmitNodeStorage());
            }

            client.gameRenderer.getFeatureRenderDispatcher().renderAllFeatures();
            buffers.endBatch();
        } finally {
            RenderSystem.outputColorTextureOverride = previousColor;
            RenderSystem.outputDepthTextureOverride = previousDepth;
            players.clear();
        }

        composite(main, hand.getDepthTextureView(), true);
        GpuSampler nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        ShaderPass.draw("Lucid hand depth", DEPTH, main.getColorTextureView(), main.getDepthTextureView(), pass -> {
            pass.bindTexture("HandDepthSampler", hand.getDepthTextureView(), nearest);
            pass.bindTexture("SceneDepthSampler", scene.getDepthTextureView(), nearest);
        });
    }

    public void beforeHand() {
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        prepareTargets(main);
        copy(main, scene);
    }

    public void afterHand() {
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        if (scene == null || scene.width != main.width || scene.height != main.height) {
            return;
        }

        copy(main, hand);
        composite(main, main.getDepthTextureView(), false);
    }

    private void prepareTargets(RenderTarget main) {
        int halfWidth = Math.max(1, main.width / 2);
        int halfHeight = Math.max(1, main.height / 2);
        scene = fit(scene, "Lucid hand scene", main.width, main.height, true);
        hand = fit(hand, "Lucid hand color", main.width, main.height, true);
        mask = fit(mask, "Lucid hand mask", halfWidth, halfHeight, false);
        blur = fit(blur, "Lucid hand blur", halfWidth, halfHeight, false);
    }

    private void composite(RenderTarget main, GpuTextureView handDepth, boolean world) {
        if (uniforms == null) {
            uniforms = ShaderPass.uniformBuffer("Lucid hand", UNIFORM_SIZE);
        }

        Stages stages = world ? THIRD_PERSON : FIRST_PERSON;
        GpuSampler nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        GpuSampler linear = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        ShaderPass.draw("Lucid hand mask", stages.mask, mask.getColorTextureView(), pass -> {
            pass.bindTexture("HandDepthSampler", handDepth, nearest);
            if (world) {
                pass.bindTexture("SceneDepthSampler", scene.getDepthTextureView(), nearest);
            }
        });
        ShaderPass.draw("Lucid hand blur", stages.blurX, blur.getColorTextureView(),
            pass -> pass.bindTexture("InSampler", mask.getColorTextureView(), linear));
        ShaderPass.draw("Lucid hand blur", stages.blurY, mask.getColorTextureView(),
            pass -> pass.bindTexture("InSampler", blur.getColorTextureView(), linear));

        Look look = Look.byLabel(mode.getValue());
        float time = clock.advance(speed.getValue());
        float width = outline.getValue() ? outlineWidth.getValue().floatValue() * main.height / REFERENCE_HEIGHT : 0;
        ShaderPass.upload(uniforms, builder -> {
            ShaderPass.putColor(builder, customColors.getValue() ? primary.getValue() : look.primary);
            ShaderPass.putColor(builder, customColors.getValue() ? secondary.getValue() : look.secondary);
            builder.putVec4(time, opacity.getValue().floatValue(), 0, 0);
            builder.putVec4(glow.getValue() ? glowStrength.getValue().floatValue() : 0, width, 0, 0);
        });
        ShaderPass.draw("Lucid hand", world ? look.thirdPerson : look.firstPerson, main.getColorTextureView(), pass -> {
            pass.setUniform("LucidHand", uniforms);
            pass.bindTexture("SceneSampler", scene.getColorTextureView(), linear);
            pass.bindTexture("HandSampler", hand.getColorTextureView(), linear);
            pass.bindTexture("HandDepthSampler", handDepth, nearest);
            pass.bindTexture("HandGlowSampler", mask.getColorTextureView(), linear);
            if (world) {
                pass.setUniform("LucidPlayers", playerUniforms);
                pass.bindTexture("SceneDepthSampler", scene.getDepthTextureView(), nearest);
            }
        });
    }

    private static RenderTarget fit(RenderTarget target, String name, int width, int height, boolean depth) {
        if (target == null) {
            return new TextureTarget(name, width, height, depth);
        }

        if (target.width != width || target.height != height) {
            target.resize(width, height);
        }

        return target;
    }

    private static void copy(RenderTarget from, RenderTarget to) {
        RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(
            from.getColorTexture(), to.getColorTexture(), 0, 0, 0, 0, 0, from.width, from.height);
    }

    private static RenderTarget release(RenderTarget target) {
        if (target != null) {
            target.destroyBuffers();
        }

        return null;
    }

    @Override
    protected void onDisable() {
        clock.pause();
        players.clear();
        if (playerUniforms != null) {
            playerUniforms.close();
            playerUniforms = null;
        }

        scene = release(scene);
        hand = release(hand);
        mask = release(mask);
        blur = release(blur);
        if (uniforms != null) {
            uniforms.close();
            uniforms = null;
        }
    }
}
