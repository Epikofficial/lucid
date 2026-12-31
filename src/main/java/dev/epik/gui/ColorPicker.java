// All Rights Reserved © Epik 2026
package dev.epik.gui;

import dev.epik.setting.ColorSetting;
import java.awt.Color;
import java.io.IOException;
import java.nio.ByteBuffer;
import org.lwjgl.nanovg.NVGPaint;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.nanovg.NanoVG;

final class ColorPicker {
    static final float WIDTH = 196;
    private static final float HEIGHT = 202;
    private float x;
    private float y;
    private float progress;
    private float hue;
    private float saturation;
    private float brightness;
    private int drag;
    private ColorSetting setting;
    private int alpha;
    private String hexDraft;
    private boolean open;
    private float transitionFrom;
    private float transitionTime;
    private NvgRenderer surface;
    private int image;
    private int sharedBlur;

    void load(NvgRenderer renderer, String font) throws IOException {
        surface = new NvgRenderer();
        surface.loadFontResource(font, "/assets/lucid/fonts/inter-semibold.ttf");
        image = renderer.createImageRaw((int) WIDTH * 2, (int) HEIGHT * 2,
                ByteBuffer.allocateDirect((int) (WIDTH * HEIGHT) * 16),
                NanoVG.NVG_IMAGE_FLIPY | NanoVG.NVG_IMAGE_PREMULTIPLIED);
        if (image <= 0) {
            throw new IOException("Could not create the color picker surface");
        }
    }

    void dispose() {
        if (surface != null) {
            surface.close();
            surface = null;
        }
    }

    private void setOpen(boolean value) {
        if (open == value) {
            return;
        }
        transitionFrom = progress;
        transitionTime = 0;
        open = value;
    }

    private float parentRight;
    private float parentTop;
    private float sourceX;
    private float sourceY;

    void open(ColorSetting colorSetting, float originX, float originY) {
        sourceX = originX - parentRight;
        sourceY = originY - parentTop;
        setting = colorSetting;
        syncColor();
        hexDraft = null;
        drag = 0;
        setOpen(true);
    }

    private void syncColor() {
        Color color = setting.getValue();
        float[] hsb = Color.RGBtoHSB(color.getRed(), color.getGreen(), color.getBlue(), null);
        hue = hsb[0];
        saturation = hsb[1];
        brightness = hsb[2];
        alpha = color.getAlpha();
    }

    void close() {
        setOpen(false);
        drag = 0;
        hexDraft = null;
    }

    boolean isEditing(ColorSetting colorSetting) {
        return open && setting == colorSetting;
    }

    float progress() {
        return progress;
    }

    void update(float dt) {
        transitionTime = Math.min(1, transitionTime + dt / 0.32f);
        float eased = 1 - (float) Math.pow(1 - transitionTime, 3);
        progress = transitionFrom + ((open ? 1 : 0) - transitionFrom) * eased;
    }

    void render(NvgRenderer renderer, String font, float left, float top, int backdrop, float screenWidth, float screenHeight) {
        parentRight = left;
        parentTop = top;
        if (progress == 0) {
            return;
        }
        x = left + 10;
        y = top;
        renderer.save();
        if (progress >= 1) {
            drawContents(renderer, font, backdrop, screenWidth, screenHeight);
        } else {
            if (sharedBlur != 0) {
                surface.deleteImage(sharedBlur);
            }
            sharedBlur = backdrop == 0 ? 0 : surface.shareImage(renderer, backdrop);
            renderer.renderImage(image, surface, (int) WIDTH, (int) HEIGHT, () -> {
                surface.save();
                surface.translate(-x, -y);
                drawContents(surface, font, sharedBlur, screenWidth, screenHeight);
                surface.restore();
            });
            float originX = left + sourceX;
            float originY = top + sourceY;
            float closing = 1 - progress;
            float curve = ease(Math.min(1, closing / 0.4f));
            float slide = ease(Math.max(0, Math.min(1, (closing - 0.3f) / 0.7f)));
            float destinationX = originX + 11;
            float start = x + WIDTH + (destinationX - x - WIDTH) * slide;
            float visibleStart = Math.max(0, (destinationX - start + WIDTH) / WIDTH);
            float tipAlpha = Math.max(0, Math.min(1, (start - destinationX) / 6));
            long vg = renderer.getContext();
            NanoVG.nvgShapeAntiAlias(vg, false);
            int slices = 160;
            try (NVGPaint paint = NVGPaint.calloc()) {
                for (int i = 0; i < slices; i++) {
                    float u0 = Math.max(visibleStart, i / (float) slices), u1 = (i + 1f) / slices;
                    if (u0 >= u1) {
                        continue;
                    }
                    float[] a = edge(start - WIDTH + WIDTH * u0, destinationX, originY, curve, u0);
                    float[] b = edge(start - WIDTH + WIDTH * u1, destinationX, originY, curve, u1);
                    float middleU = (u0 + u1) / 2;
                    float[] middle = edge(start - WIDTH + WIDTH * middleU, destinationX, originY, curve, middleU);
                    float paintWidth = (b[0] - a[0]) / (u1 - u0);
                    NanoVG.nvgImagePattern(vg, a[0] - u0 * paintWidth, middle[1], paintWidth, middle[2] - middle[1], 0, image, tipAlpha, paint);
                    NanoVG.nvgBeginPath(vg);
                    NanoVG.nvgMoveTo(vg, a[0], a[1]);
                    NanoVG.nvgLineTo(vg, b[0], b[1]);
                    NanoVG.nvgLineTo(vg, b[0], b[2]);
                    NanoVG.nvgLineTo(vg, a[0], a[2]);
                    NanoVG.nvgClosePath(vg);
                    NanoVG.nvgFillPaint(vg, paint);
                    NanoVG.nvgFill(vg);
                }
            }
            NanoVG.nvgShapeAntiAlias(vg, true);
        }
        renderer.restore();
    }

    private float[] edge(float position, float destinationX, float originY, float curve, float u) {
        float targetTop = y + (originY - 8 - y) * curve;
        float targetBottom = y + HEIGHT + (originY + 8 - y - HEIGHT) * curve;
        float mappedX = position;
        float top = targetTop, bottom = targetBottom;
        if (position < destinationX) {
            mappedX = destinationX + (position - destinationX) * 22 / WIDTH;
        } else {
            double start = x + WIDTH;
            double midpoint = (start + destinationX) / 2;
            double lower = 0, upper = 1;
            for (int i = 0; i < 24; i++) {
                double t = (lower + upper) / 2;
                double n = 1 - t;
                double axis = n * n * n * start + 3 * n * t * midpoint + t * t * t * destinationX;
                if (axis > position) {
                    lower = t;
                } else {
                    upper = t;
                }
            }
            float blend = ease((float) ((lower + upper) / 2));
            top = y + (targetTop - y) * blend;
            bottom = y + HEIGHT + (targetBottom - y - HEIGHT) * blend;
        }
        float originX = parentRight + sourceX;
        float frameX = originX - 11 + (x - originX + 11) * progress;
        float frameY = originY - 8 + (y - originY + 8) * progress;
        float frameWidth = 22 + (WIDTH - 22) * progress;
        float frameHeight = 16 + (HEIGHT - 16) * progress;
        float morph = 0.7f * ease(Math.max(0, Math.min(1, (progress - 0.2f) / 0.45f)));
        return new float[]{mappedX + (frameX + frameWidth * u - mappedX) * morph,
                top + (frameY - top) * morph, bottom + (frameY + frameHeight - bottom) * morph};
    }

    private static float ease(float value) {
        return value * value * (3 - 2 * value);
    }

    private void drawContents(NvgRenderer renderer, String font, int backdrop, float screenWidth, float screenHeight) {
        float radius = 5 + 7 * progress;
        renderer.glassPanel(backdrop, screenWidth, screenHeight, x, y, WIDTH, HEIGHT, radius);
        float flight = (float) Math.sin(Math.PI * progress);
        if (flight > 0.01f) {
            renderer.roundedBorder(x + 0.5f, y + 0.5f, WIDTH - 1, HEIGHT - 1,
                radius - 0.5f, 1, Math.round(96 * flight) << 24 | 0xB19AFB);
        }
        renderer.roundedRect(x + 9, y + 166, WIDTH - 18, 29, 7, 0xFF202023);
        renderer.roundedBorder(x + 9, y + 166, WIDTH - 18, 29, 7, 1, 0xFF303035);
        drawControls(renderer, font);
    }

    private void drawControls(NvgRenderer renderer, String font) {
        float resetX = x + WIDTH - 57;
        renderer.save();
        renderer.scissor(x + 14, y + 5, resetX - x - 19, 28);
        renderer.textVisualMiddle(font, 12, x + 14, y + 19, 0xFFF1F1F8, setting.getName(), "Primary");
        renderer.restore();
        int resetColor = setting.isDefault() ? 0xFF77777F : 0xFFB19AFB;
        renderer.roundedRect(resetX, y + 9, 43, 20, 6, 0xFF202023);
        renderer.roundedBorder(resetX, y + 9, 43, 20, 6, 1, 0xFF303035);
        float resetWidth = renderer.textWidth(font, 10, "Reset");
        renderer.textVisualMiddle(font, 10, resetX + (43 - resetWidth) / 2, y + 19, resetColor, "Reset", "Reset");
        float leftEdge = x + 14;
        float size = WIDTH - 28;
        float topEdge = y + 35;
        renderer.horizontalGradientRounded(leftEdge, topEdge, size, 105, 6, 0xffffffff, Color.HSBtoRGB(hue, 1, 1));
        renderer.gradientRect(leftEdge, topEdge, size, 105, 6, 0x00000000, 0xff000000);
        float markerX = leftEdge + 4 + saturation * (size - 8);
        float markerY = topEdge + 4 + (1 - brightness) * 97;
        renderer.circleBorder(markerX, markerY, 5, 2, 0xff202020);
        renderer.circleBorder(markerX, markerY, 4, 1.2f, 0xffffffff);
        float hueY = y + 151;
        for (int i = 0; i < 6; i++) {
            renderer.horizontalGradientRounded(leftEdge + i * size / 6, hueY, size / 6 + 0.5f, 9, 0,
                    Color.HSBtoRGB(i / 6f, 1, 1), Color.HSBtoRGB((i + 1) / 6f, 1, 1));
        }
        renderer.circle(leftEdge + 4 + hue * (size - 8), hueY + 4.5f, 5.5f, 0xff222222);
        renderer.circle(leftEdge + 4 + hue * (size - 8), hueY + 4.5f, 3.8f, 0xffffffff);
        renderer.roundedRect(leftEdge, y + 171, 23, 19, 5, setting.getRGB());
        renderer.textVisualMiddle(font, 10, leftEdge + 32, y + 180.5f, 0xFFDADAE4,
                hexDraft == null ? setting.getHex() : "#" + hexDraft + "|", "#FFFFFF");
    }

    boolean click(double mx, double my, int button) {
        if (!open) {
            return false;
        }

        if (mx < x || mx >= x + WIDTH || my < y || my >= y + HEIGHT) {
            close();
            return false;
        }

        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT || progress < 0.95f) {
            return true;
        }

        hexDraft = null;
        if (mx >= x + WIDTH - 57 && mx < x + WIDTH - 14 && my >= y + 9 && my < y + 29) {
            setting.reset();
            syncColor();
            drag = 0;
            return true;
        }

        if (mx >= x + 14 && mx <= x + WIDTH - 14) {
            if (my >= y + 35 && my <= y + 140) {
                drag = 1;
            } else if (my >= y + 147 && my <= y + 164) {
                drag = 2;
            } else if (my >= y + 166 && my <= y + 195) {
                hexDraft = setting.getHex().substring(1);
            }

            if (drag != 0) {
                updateColor(mx, my);
            }
        }

        return true;
    }

    boolean drag(double mx, double my) {
        if (drag == 0) {
            return false;
        }

        updateColor(mx, my);
        return true;
    }

    void release() {
        drag = 0;
    }

    boolean type(int codepoint) {
        if (hexDraft == null) {
            return false;
        }

        if (hexDraft.length() < 8 && Character.digit(codepoint, 16) >= 0) {
            hexDraft += Character.toString(codepoint);
        }
        return true;
    }

    boolean key(int key) {
        if (key == GLFW.GLFW_KEY_ESCAPE && open) {
            close();
            return true;
        }
        if (hexDraft == null) {
            return false;
        }

        if (key == GLFW.GLFW_KEY_BACKSPACE && !hexDraft.isEmpty()) {
            hexDraft = hexDraft.substring(0, hexDraft.length() - 1);
        } else if (key == GLFW.GLFW_KEY_DELETE) {
            hexDraft = "";
        } else if (key == GLFW.GLFW_KEY_ENTER && (hexDraft.length() == 6 || hexDraft.length() == 8)) {
            int value = Integer.parseUnsignedInt(hexDraft, 16);
            if (hexDraft.length() == 8) {
                alpha = value >>> 24;
            }
            Color color = new Color(alpha << 24 | value & 0xFFFFFF, true);
            float[] hsb = Color.RGBtoHSB(color.getRed(), color.getGreen(), color.getBlue(), null);
            hue = hsb[0];
            saturation = hsb[1];
            brightness = hsb[2];
            setting.setValue(color);
            hexDraft = null;
        }
        return true;
    }

    private void updateColor(double mx, double my) {
        float position = (float) Math.max(0, Math.min(1, (mx - x - 18) / (WIDTH - 36)));
        if (drag == 2) {
            hue = position;
        } else {
            saturation = position;
            brightness = (float) Math.clamp(1 - (my - y - 39) / 97, 0, 1);
        }
        setting.setValue(new Color(alpha << 24 | Color.HSBtoRGB(hue, saturation, brightness) & 0xFFFFFF, true));
    }
}
