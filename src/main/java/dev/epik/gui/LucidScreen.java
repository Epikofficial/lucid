// sorta slop

// All Rights Reserved © Epik 2026

package dev.epik.gui;

import dev.epik.impl.ModuleManager;
import com.mojang.blaze3d.opengl.GlTexture;
import java.io.IOException;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.network.chat.Component;

public final class LucidScreen extends Screen {
    private static final float REFERENCE_WIDTH = 1920;
    private static final float REFERENCE_HEIGHT = 1080;
    private static final float REFERENCE_PIXEL_RATIO = 1.05f;
    private float layoutWidth;
    private float layoutHeight;
    private final ClickGui gui;
    private NvgRenderer renderer;

    public LucidScreen(ModuleManager modules) {
        super(Component.literal("Lucid"));
        gui = new ClickGui(modules);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
    }

    public void renderOverlay() {
        if (gui.finished()) {
            super.onClose();
            return;
        }

        var window = minecraft.getWindow();
        int framebufferWidth = window.getWidth();
        int framebufferHeight = window.getHeight();

        if (framebufferWidth <= 0 || framebufferHeight <= 0) {
            return;
        }

        if (renderer == null) {
            renderer = new NvgRenderer();

            try {
                gui.loadFonts(renderer);
            } catch (IOException | RuntimeException failure) {
                gui.dispose();
                renderer.close();
                renderer = null;
                throw new IllegalStateException("Could not load GUI fonts", failure);
            }
        }

        float ratio = Math.min(framebufferWidth / REFERENCE_WIDTH, framebufferHeight / REFERENCE_HEIGHT)
            * REFERENCE_PIXEL_RATIO;
        layoutWidth = framebufferWidth / ratio;
        layoutHeight = framebufferHeight / ratio;
        int backdrop = minecraft.getMainRenderTarget().getColorTexture() instanceof GlTexture texture
            ? renderer.captureBlurredBackdrop(texture.glId(), framebufferWidth, framebufferHeight)
            : renderer.captureBlurredFrame(framebufferWidth, framebufferHeight);

        gui.advance();
        gui.pointer(
            toLayoutX(minecraft.mouseHandler.getScaledXPos(window)),
            toLayoutY(minecraft.mouseHandler.getScaledYPos(window))
        );
        float scale = gui.scale();
        renderer.setBackdropScale(scale);
        int layer = gui.transitioning()
            ? renderer.renderLayer(framebufferWidth, framebufferHeight, ratio,
                () -> gui.render(renderer, layoutWidth, layoutHeight, backdrop))
            : 0;

        renderer.beginFrame(layoutWidth, layoutHeight, ratio);

        try {
            if (layer == 0) {
                gui.render(renderer, layoutWidth, layoutHeight, backdrop);
            } else {
                float x = layoutWidth * (1 - scale) / 2;
                float y = layoutHeight * (1 - scale) / 2;
                renderer.imagePatternRounded(layer, x, y, layoutWidth * scale, layoutHeight * scale,
                    x, y, layoutWidth * scale, layoutHeight * scale, 0, gui.opacity());
            }
        } finally {
            renderer.endFrame();
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (layoutWidth <= 0 || layoutHeight <= 0) {
            return false;
        }

        return gui.click(toLayoutX(event.x()), toLayoutY(event.y()), event.button());
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (layoutWidth <= 0) {
            return false;
        }

        gui.drag(toLayoutX(event.x()), toLayoutY(event.y()));
        return true;
    }

    private double toLayoutX(double scaledX) {
        double x = scaledX * layoutWidth / minecraft.getWindow().getGuiScaledWidth();
        return layoutWidth / 2 + (x - layoutWidth / 2) / gui.scale();
    }

    private double toLayoutY(double scaledY) {
        double y = scaledY * layoutHeight / minecraft.getWindow().getGuiScaledHeight();
        return layoutHeight / 2 + (y - layoutHeight / 2) / gui.scale();
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        gui.release();
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        gui.scroll(vertical);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        return gui.key(event.key()) || super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        return gui.type(event.codepoint());
    }

    @Override
    public void onClose() {
        gui.close();
    }

    @Override
    public void removed() {
        gui.dispose();
        if (renderer != null) {
            renderer.close();
            renderer = null;
        }

        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
