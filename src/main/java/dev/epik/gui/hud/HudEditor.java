// All Rights Reserved © Epik 2026
package dev.epik.gui.hud;

import dev.epik.gui.NvgRenderer;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import org.lwjgl.glfw.GLFW;

public final class HudEditor {
    public static final float REFERENCE_HEIGHT = 900;
    public record Position(float x, float y) {}
    private record Rect(float x, float y, float width, float height, long seen) {}
    private static final Map<String, Position> positions = new LinkedHashMap<>();
    private static final Map<String, Rect> bounds = new LinkedHashMap<>();
    private static String dragging;
    private static float offsetX;
    private static float offsetY;
    private static NvgRenderer renderer;

    private HudEditor() {}

    public static Position position(String name, float defaultX, float defaultY, float width, float height) {
        Position saved = positions.get(name);
        return saved == null ? new Position(defaultX, defaultY) : new Position(saved.x * width, saved.y * height);
    }

    public static void report(String name, float x, float y, float width, float height) {
        bounds.put(name, new Rect(x, y, width, height, System.nanoTime()));
    }

    public static void hide(String name) {
        bounds.remove(name);
        if (name.equals(dragging)) {
            finish();
        }
    }

    public static boolean click(double x, double y, int button) {
        Minecraft client = Minecraft.getInstance();
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT || client.options.hideGui
            || client.getWindow().getGuiScaledWidth() <= 0 || client.getWindow().getGuiScaledHeight() <= 0
            || client.getWindow().getHeight() <= 0) {
            return false;
        }
        float screenWidth = client.getWindow().getWidth() * REFERENCE_HEIGHT / client.getWindow().getHeight();
        float mx = (float) x * screenWidth / client.getWindow().getGuiScaledWidth();
        float my = (float) y * REFERENCE_HEIGHT / client.getWindow().getGuiScaledHeight();
        long now = System.nanoTime();
        for (var entry : bounds.entrySet()) {
            Rect rect = entry.getValue();
            if (now - rect.seen > 500_000_000L) {
                continue;
            }
            if (mx >= rect.x && mx < rect.x + rect.width && my >= rect.y && my < rect.y + rect.height) {
                dragging = entry.getKey();
                offsetX = mx - rect.x;
                offsetY = my - rect.y;
                return true;
            }
        }
        return false;
    }

    public static void render() {
        Minecraft client = Minecraft.getInstance();
        if (!(client.screen instanceof ChatScreen) || client.options.hideGui || client.player == null
                || client.getWindow().getHeight() <= 0 || !client.isWindowActive()) {
            finish();
            return;
        }
        if (dragging == null) {
            return;
        }
        if (!dev.epik.util.input.NativeMouse.physicalButtonDown(client, GLFW.GLFW_MOUSE_BUTTON_LEFT)) {
            finish();
            return;
        }
        Rect rect = bounds.get(dragging);
        if (rect == null || System.nanoTime() - rect.seen > 500_000_000L) {
            finish();
            return;
        }
        float ratio = client.getWindow().getHeight() / REFERENCE_HEIGHT;
        float width = client.getWindow().getWidth() / ratio;
        float mx = (float) client.mouseHandler.getScaledXPos(client.getWindow()) * width / client.getWindow().getGuiScaledWidth();
        float my = (float) client.mouseHandler.getScaledYPos(client.getWindow()) * REFERENCE_HEIGHT / client.getWindow().getGuiScaledHeight();
        float sx = client.getWindow().getGuiScaledWidth() / width;
        float sy = client.getWindow().getGuiScaledHeight() / REFERENCE_HEIGHT;
        float x = snap((mx - offsetX) * sx, rect.width * sx, width * sx) / sx;
        float y = snap((my - offsetY) * sy, rect.height * sy, REFERENCE_HEIGHT * sy) / sy;
        positions.put(dragging, new Position(x / width, y / REFERENCE_HEIGHT));
        if (renderer == null) {
            renderer = new NvgRenderer();
        }
        renderer.beginFrame(width, REFERENCE_HEIGHT, ratio);
        try {
            drawGrid(renderer, width, REFERENCE_HEIGHT, x, y, rect.width, rect.height, 10 / sx, 10 / sy);
        } finally {
            renderer.endFrame();
        }
    }

    public static void drawGrid(NvgRenderer renderer, float width, float height, float x, float y, float w, float h) {
        drawGrid(renderer, width, height, x, y, w, h, 10, 10);
    }

    private static void drawGrid(NvgRenderer renderer, float width, float height, float x, float y, float w, float h,
                                 float stepX, float stepY) {
        float centerX = x + w / 2;
        float centerY = y + h / 2;
        boolean alignedX = Math.abs(centerX - width / 2) < 0.6f;
        boolean alignedY = Math.abs(centerY - height / 2) < 0.6f;
        for (float gx = width / 2 % stepX; gx < width; gx += stepX) {
            vertical(renderer, gx, height, x, y, w, h, 0.5f, 0x18ffffff);
        }
        for (float gy = height / 2 % stepY; gy < height - 24; gy += stepY) {
            horizontal(renderer, gy, width, x, y, w, h, 0.5f, 0x18ffffff);
        }
        vertical(renderer, width / 2, height, x, y, w, h, 1, alignedX ? 0xe08decc1 : 0x90ffffff);
        horizontal(renderer, height / 2, width, x, y, w, h, 1, alignedY ? 0xe08decc1 : 0x90ffffff);
        if (!alignedX) {
            vertical(renderer, centerX, height, x, y, w, h, 0.75f, 0x70ffffff);
        }
        if (!alignedY) {
            horizontal(renderer, centerY, width, x, y, w, h, 0.75f, 0x70ffffff);
        }
        renderer.roundedBorder(x - 2, y - 2, w + 4, h + 4, 6, 1.2f,
                alignedX && alignedY ? 0xe08decc1 : 0xc0ffffff);
    }

    private static void vertical(NvgRenderer renderer, float lineX, float height, float x, float y, float w, float h, float stroke, int color) {
        float bottom = Math.max(0, height - 24);
        if (lineX >= x - 2 && lineX <= x + w + 2) {
            if (y > 2) {
                renderer.line(lineX, 0, lineX, y - 2, stroke, color);
            }
            if (y + h + 2 < bottom) {
                renderer.line(lineX, y + h + 2, lineX, bottom, stroke, color);
            }
        } else {
            renderer.line(lineX, 0, lineX, bottom, stroke, color);
        }
    }

    private static void horizontal(NvgRenderer renderer, float lineY, float width, float x, float y, float w, float h, float stroke, int color) {
        if (lineY >= y - 2 && lineY <= y + h + 2) {
            if (x > 2) {
                renderer.line(0, lineY, x - 2, lineY, stroke, color);
            }
            if (x + w + 2 < width) {
                renderer.line(x + w + 2, lineY, width, lineY, stroke, color);
            }
        } else {
            renderer.line(0, lineY, width, lineY, stroke, color);
        }
    }

    private static float snap(float value, float size, float extent) {
        float center = (extent - size) / 2;
        float result = Math.abs(value - center) <= 6 ? center : extent / 2 + Math.round((value - extent / 2) / 10) * 10;
        return Math.max(0, Math.min(Math.max(0, extent - size), result));
    }

    public static void finish() {
        if (dragging == null) {
            return;
        }
        dragging = null;
    }
}
