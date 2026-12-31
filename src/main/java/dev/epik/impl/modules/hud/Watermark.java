// All Rights Reserved © Epik 2026
package dev.epik.impl.modules.hud;

import com.mojang.blaze3d.opengl.GlTexture;
import dev.epik.gui.NvgRenderer;
import dev.epik.gui.hud.HudEditor;
import dev.epik.impl.Category;
import dev.epik.impl.Module;
import dev.epik.setting.BooleanSetting;
import dev.epik.setting.ColorSetting;
import dev.epik.setting.NumberSetting;
import java.awt.Color;
import java.io.IOException;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;

public final class Watermark extends Module {
    private static final String FONT = "watermark";
    private static final String ICONS = "/assets/lucid/icons/";
    private static final float HEIGHT = 30;
    private static final float GAP = 6;
    private static final float PADDING = 10;
    private static final float TEXT_SIZE = 14;
    private static final float ICON_SIZE = 14;

    private static ClientLevel timeLevel;
    private static long lastGameTime;
    private static long lastTimeReceived;
    private static double tps = 20;

    private final NumberSetting scale = addSetting(new NumberSetting("Scale", 1, 0.5, 2, 0.05));
    private final ColorSetting primary = addSetting(new ColorSetting("Primary Color", new Color(0x76A4FF)));
    private final ColorSetting secondary = addSetting(new ColorSetting("Secondary Color", new Color(0x7FECE6)));
    private final ColorSetting background = addSetting(new ColorSetting("Background Color", new Color(0, 0, 0, 102)));
    private final BooleanSetting playerName = addSetting(new BooleanSetting("Player name", true));
    private final BooleanSetting showFps = addSetting(new BooleanSetting("FPS", true));
    private final AnimatedWidth nameWidth = new AnimatedWidth();
    private final AnimatedWidth fpsWidth = new AnimatedWidth();
    private final AnimatedWidth[] statWidths = {new AnimatedWidth(), new AnimatedWidth(), new AnimatedWidth()};
    private NvgRenderer renderer;
    private int gradient;
    private int[] icons;
    private float gradientStart;
    private long lastFrame;

    private static final class AnimatedWidth {
        private float value;
        private boolean initialized;

        float update(float target, float elapsed) {
            if (!initialized) {
                value = target;
                initialized = true;
                return value;
            }

            float blend = 1 - (float) Math.exp(-12 * elapsed);
            value += (target - value) * blend;
            if (Math.abs(target - value) < 0.05f) {
                value = target;
            }

            return value;
        }

        void reset() {
            initialized = false;
        }
    }

    public Watermark() {
        super("watermark", "Watermark", "Shows Lucid, FPS, speed, TPS, and coordinates", Category.HUD);
    }

    public static void recordServerTime(ClientLevel level, long time) {
        if (level == null) {
            return;
        }

        long now = System.nanoTime();
        if (timeLevel != level || lastTimeReceived == 0 || time < lastGameTime) {
            tps = 20;
        } else if (time > lastGameTime && now > lastTimeReceived) {
            tps = Math.min(20, (time - lastGameTime) * 1_000_000_000d / (now - lastTimeReceived));
        } else {
            return;
        }

        timeLevel = level;
        lastGameTime = time;
        lastTimeReceived = now;
    }

    public void render(Minecraft client) {
        if (!isEnabled() || client.player == null || client.level == null || client.options.hideGui) {
            return;
        }

        int width = client.getWindow().getWidth();
        int height = client.getWindow().getHeight();
        if (width <= 0 || height <= 0) {
            return;
        }

        if (renderer == null) {
            loadRenderer();
        }

        float referenceRatio = height / HudEditor.REFERENCE_HEIGHT;
        float hudScale = scale.getValue().floatValue();
        float ratio = referenceRatio * hudScale;
        float viewportWidth = width / referenceRatio;
        float layoutWidth = width / ratio;
        float layoutHeight = height / ratio;
        HudEditor.Position position = HudEditor.position(getId(), PADDING * hudScale, PADDING * hudScale,
            viewportWidth, HudEditor.REFERENCE_HEIGHT);
        float x = position.x() / hudScale;
        float y = position.y() / hudScale;
        int blur = 0;
        if (client.getMainRenderTarget().getColorTexture() instanceof GlTexture texture) {
            blur = renderer.captureBlurredBackdrop(texture.glId(), width, height,
                Math.round((x + 620) * ratio), Math.round((y + 105) * ratio));
        }

        renderer.beginFrame(layoutWidth, layoutHeight, ratio);
        try {
            draw(client, layoutWidth, layoutHeight, blur, x, y, hudScale);
        } finally {
            renderer.endFrame();
        }
    }

    private void draw(Minecraft client, float width, float height, int blur, float x, float y, float hudScale) {
        long now = System.nanoTime();
        float elapsed = lastFrame == 0 ? 0 : Math.min(0.1f, (now - lastFrame) * 1e-9f);
        lastFrame = now;
        float originX = x;
        gradientStart = x;
        float centerY = y + HEIGHT / 2;
        panel(blur, width, height, x, y, HEIGHT);
        double phase = Math.floorMod(now, 5_500_000_000L) / 5_500_000_000.0;
        renderer.flowingLetterL(gradient, x + 7, y + 5, 16, 20, phase, primary.getRGB(), secondary.getRGB());

        String name = playerName.getValue() ? client.player.getName().getString() : "";
        String fpsText = client.getFps() + " FPS";
        float nameSize = 0;
        if (!name.isEmpty()) {
            nameSize = nameWidth.update(renderer.textWidth(FONT, TEXT_SIZE, name), elapsed);
        } else {
            nameWidth.reset();
        }

        float fpsSize = 0;
        if (showFps.getValue()) {
            fpsSize = fpsWidth.update(renderer.textWidth(FONT, TEXT_SIZE, fpsText), elapsed);
        } else {
            fpsWidth.reset();
        }

        float titleWidth = renderer.textWidth(FONT, TEXT_SIZE, "Lucid");
        float barWidth = 24 + titleWidth;
        if (!name.isEmpty()) {
            barWidth += 18 + ICON_SIZE + GAP + nameSize;
        }
        if (showFps.getValue()) {
            barWidth += 18 + ICON_SIZE + GAP + fpsSize;
        }

        float left = x + HEIGHT + GAP;
        panel(blur, width, height, left, y, barWidth);
        float cursor = left + 12;
        label(cursor, centerY, "Lucid", titleWidth);
        cursor += titleWidth;
        if (!name.isEmpty()) {
            cursor = dividerIcon(cursor, centerY, icons[0]);
            label(cursor, centerY, name, nameSize);
            cursor += nameSize;
        }
        if (showFps.getValue()) {
            cursor = dividerIcon(cursor, centerY, icons[1]);
            label(cursor, centerY, fpsText, fpsSize);
        }

        var player = client.player;
        double speed = Math.hypot(player.getX() - player.xo, player.getZ() - player.zo) * 20;
        String[] stats = {
            String.format(Locale.ROOT, "%.1f BPS", speed),
            String.format(Locale.ROOT, "%.1f TPS", timeLevel == client.level ? tps : 20),
            Mth.floor(player.getX()) + ", " + Mth.floor(player.getY()) + ", " + Mth.floor(player.getZ())
        };
        float rowY = y + HEIGHT + GAP;
        for (int i = 0; i < stats.length; i++) {
            float textWidth = statWidths[i].update(renderer.textWidth(FONT, TEXT_SIZE, stats[i]), elapsed);
            float tileWidth = PADDING * 2 + ICON_SIZE + GAP + textWidth;
            panel(blur, width, height, x, rowY, tileWidth);
            icon(icons[i + 2], x + PADDING, rowY + HEIGHT / 2);
            label(x + PADDING + ICON_SIZE + GAP, rowY + HEIGHT / 2, stats[i], textWidth);
            x += tileWidth + GAP;
        }

        float boundsWidth = Math.max(left + barWidth, x - GAP) - originX;
        HudEditor.report(getId(), originX * hudScale, y * hudScale,
            boundsWidth * hudScale, (HEIGHT * 2 + GAP) * hudScale);
    }

    private void loadRenderer() {
        renderer = new NvgRenderer();
        try {
            renderer.loadFontResource(FONT, "/assets/lucid/fonts/inter-semibold.ttf");
            gradient = renderer.createLogoGradient();
            icons = new int[] {
                renderer.createImageMipmapped(ICONS + "watermark/user-round.png"),
                renderer.createImageMipmapped(ICONS + "monitor.png"),
                renderer.createImageMipmapped(ICONS + "watermark/gauge.png"),
                renderer.createImageMipmapped(ICONS + "watermark/chart-no-axes-column-increasing.png"),
                renderer.createImageMipmapped(ICONS + "watermark/compass.png")
            };
        } catch (IOException | RuntimeException failure) {
            renderer.close();
            renderer = null;
            throw new IllegalStateException("Could not load the watermark assets", failure);
        }
    }

    private void panel(int blur, float width, float height, float x, float y, float panelWidth) {
        if (blur != 0) {
            renderer.imagePatternRounded(blur, 0, 0, width, height, x, y, panelWidth, HEIGHT, 5, 1);
        }
        renderer.roundedRect(x, y, panelWidth, HEIGHT, 5, background.getRGB());
    }

    private void label(float x, float centerY, String text, float availableWidth) {
        renderer.save();
        renderer.scissor(x - 1, centerY - HEIGHT / 2, availableWidth + 2, HEIGHT);
        for (int start = 0; start < text.length();) {
            int end = start + Character.charCount(text.codePointAt(start));
            String glyph = text.substring(start, end);
            float glyphX = x + renderer.textWidth(FONT, TEXT_SIZE, text.substring(0, start));
            float center = glyphX + renderer.textWidth(FONT, TEXT_SIZE, glyph) / 2;
            renderer.textVisualMiddle(FONT, TEXT_SIZE, glyphX, centerY, foregroundAt(center), glyph, "Lucid");
            start = end;
        }
        renderer.restore();
    }

    private void icon(int handle, float x, float centerY) {
        int color = foregroundAt(x + ICON_SIZE / 2);
        renderer.tintedImage(handle, x, centerY - ICON_SIZE / 2, ICON_SIZE, ICON_SIZE,
            color, (color >>> 24) / 255f);
    }

    private float dividerIcon(float x, float centerY, int handle) {
        int color = foregroundAt(x + 9);
        int alpha = (color >>> 24) / 2;
        renderer.circle(x + 9, centerY, 1.5f, alpha << 24 | (color & 0xFFFFFF));
        icon(handle, x + 18, centerY);
        return x + 18 + ICON_SIZE + GAP;
    }

    private int foregroundAt(double x) {
        return NvgRenderer.blendColors(primary.getRGB(), secondary.getRGB(), (x - gradientStart) / 280);
    }

    @Override
    protected void onDisable() {
        HudEditor.hide(getId());
        lastFrame = 0;
        nameWidth.reset();
        fpsWidth.reset();
        for (AnimatedWidth width : statWidths) {
            width.reset();
        }

        if (renderer != null) {
            renderer.close();
            renderer = null;
        }
    }
}
