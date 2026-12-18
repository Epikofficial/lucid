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
    private static final float REFERENCE_HEIGHT = 720;
    private static final float GUI_SCALE = 0.7f;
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

        int framebufferWidth = minecraft.getWindow().getWidth();
        int framebufferHeight = minecraft.getWindow().getHeight();

        if (framebufferWidth <= 0 || framebufferHeight <= 0) {
            return;
        }

        if (renderer == null) {
            renderer = new NvgRenderer();

            try {
                gui.loadFonts(renderer);
            } catch (IOException failure) {
                renderer.close();
                renderer = null;
                throw new IllegalStateException("Could not load GUI fonts", failure);
            }
        }

        float ratio = Math.min(framebufferHeight / REFERENCE_HEIGHT, framebufferWidth / 660f) * GUI_SCALE;
        layoutWidth = framebufferWidth / ratio;
        layoutHeight = framebufferHeight / ratio;
        int backdrop = minecraft.getMainRenderTarget().getColorTexture() instanceof GlTexture texture
            ? renderer.captureBlurredBackdrop(texture.glId(), framebufferWidth, framebufferHeight)
            : renderer.captureBlurredFrame(framebufferWidth, framebufferHeight);

        renderer.beginFrame(layoutWidth, layoutHeight, ratio);

        try {
            gui.pointer(minecraft.mouseHandler.getScaledXPos(minecraft.getWindow()) * layoutWidth / width,
                minecraft.mouseHandler.getScaledYPos(minecraft.getWindow()) * layoutHeight / height);
            gui.render(renderer, layoutWidth, layoutHeight, backdrop);
        } finally {
            renderer.endFrame();
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return gui.click(event.x() * layoutWidth / width, event.y() * layoutHeight / height, event.button());
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        gui.drag(event.x() * layoutWidth / width);
        return true;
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
