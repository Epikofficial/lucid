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
    private final ColorSetting primary = addSetting(new ColorSetting("Primary Color", Color.WHITE));
    private final ColorSetting background = addSetting(new ColorSetting("Background Color", Color.BLACK));
    private final BooleanSetting playerName = addSetting(new BooleanSetting("Player name", true));
    private final BooleanSetting showFps = addSetting(new BooleanSetting("FPS", true));
    private NvgRenderer renderer;
    private int gradient;
    private int[] icons;
    private float gradientStart;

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
        float originX = x;
        gradientStart = x;
        float centerY = y + HEIGHT / 2;
        panel(blur, width, height, x, y, HEIGHT);
        double phase = Math.floorMod(now, 5_500_000_000L) / 5_500_000_000.0;
        renderer.flowingLetterL(gradient, x + 7, y + 5, 16, 20, phase);

        String name = playerName.getValue() ? client.player.getName().getString() : "";
        String fpsText = client.getFps() + " FPS";
        float nameWidth = renderer.textWidth(FONT, TEXT_SIZE, name);
        float titleWidth = renderer.textWidth(FONT, TEXT_SIZE, "Lucid");
        float barWidth = 24 + titleWidth;
        if (!name.isEmpty()) {
            barWidth += 18 + ICON_SIZE + GAP + nameWidth;
        }
        if (showFps.getValue()) {
            barWidth += 18 + ICON_SIZE + GAP + renderer.textWidth(FONT, TEXT_SIZE, fpsText);
        }

        float left = x + HEIGHT + GAP;
        panel(blur, width, height, left, y, barWidth);
        float cursor = left + 12;
        label(cursor, centerY, "Lucid");
        cursor += titleWidth;
        if (!name.isEmpty()) {
            cursor = dividerIcon(cursor, centerY, icons[0]);
            label(cursor, centerY, name);
            cursor += nameWidth;
        }
        if (showFps.getValue()) {
            cursor = dividerIcon(cursor, centerY, icons[1]);
            label(cursor, centerY, fpsText);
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
            float tileWidth = PADDING * 2 + ICON_SIZE + GAP + renderer.textWidth(FONT, TEXT_SIZE, stats[i]);
            panel(blur, width, height, x, rowY, tileWidth);
            icon(icons[i + 2], x + PADDING, rowY + HEIGHT / 2);
            label(x + PADDING + ICON_SIZE + GAP, rowY + HEIGHT / 2, stats[i]);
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
        renderer.roundedRect(x, y, panelWidth, HEIGHT, 5,
            (blur == 0 ? 0xFF000000 : 0x66000000) | (background.getRGB() & 0xFFFFFF));
    }

    private void label(float x, float centerY, String text) {
        for (int start = 0; start < text.length();) {
            int end = start + Character.charCount(text.codePointAt(start));
            String glyph = text.substring(start, end);
            float glyphX = x + renderer.textWidth(FONT, TEXT_SIZE, text.substring(0, start));
            float center = glyphX + renderer.textWidth(FONT, TEXT_SIZE, glyph) / 2;
            renderer.textVisualMiddle(FONT, TEXT_SIZE, glyphX, centerY, foregroundAt(center), glyph, "Lucid");
            start = end;
        }
    }

    private void icon(int handle, float x, float centerY) {
        renderer.tintedImage(handle, x, centerY - ICON_SIZE / 2, ICON_SIZE, ICON_SIZE,
            foregroundAt(x + ICON_SIZE / 2), 1);
    }

    private float dividerIcon(float x, float centerY, int handle) {
        renderer.circle(x + 9, centerY, 1.5f, 0x80000000 | (foregroundAt(x + 9) & 0xFFFFFF));
        icon(handle, x + 18, centerY);
        return x + 18 + ICON_SIZE + GAP;
    }

    private int foregroundAt(double x) {
        double amount = Mth.clamp((x - gradientStart) / 280, 0, 1);
        int red = (int) Math.round(118 + 9 * amount) * primary.getRed() / 255;
        int green = (int) Math.round(164 + 72 * amount) * primary.getGreen() / 255;
        int blue = (int) Math.round(255 - 25 * amount) * primary.getBlue() / 255;
        return 0xFF000000 | red << 16 | green << 8 | blue;
    }

    @Override
    protected void onDisable() {
        HudEditor.hide(getId());
        if (renderer != null) {
            renderer.close();
            renderer = null;
        }
    }
}
