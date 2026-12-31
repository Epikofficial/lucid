// warning a lot is slop

// All Rights Reserved © Epik 2026


package dev.epik.gui;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.lwjgl.nanovg.NVGColor;
import org.lwjgl.nanovg.NVGPaint;
import org.lwjgl.nanovg.NanoVG;
import org.lwjgl.nanovg.NanoVGGL3;
import org.lwjgl.opengl.GL33C;

public final class NvgRenderer implements AutoCloseable {
    private final long context;
    private final List<ByteBuffer> fonts = new ArrayList<>();
    private final Set<Integer> images = new HashSet<>();
    private final GaussianBlur blur = new GaussianBlur();
    private final NVGColor hudColor;
    private final NVGPaint hudPaint;
    private final float[] textBounds = new float[4];
    private int backdrop;
    private int backdropWidth;
    private int backdropHeight;
    private int cacheBuster;
    private NanoGlState state;
    private int vertexArray;
    private float pixelRatio;
    private boolean closed;
    private float backdropScale = 1;
    private int layer;
    private int layerFramebuffer;
    private int layerStencil;
    private int layerWidth;
    private int layerHeight;

    public NvgRenderer() {
        try (NanoGlState ignored = new NanoGlState()) {
            prepareTextureUpload();
            context = NanoVGGL3.nvgCreate(NanoVGGL3.NVG_ANTIALIAS);
        }
        if (context == 0) {
            throw new IllegalStateException("Unable to create NanoVG context");
        }
        hudColor = NVGColor.calloc();
        hudPaint = NVGPaint.calloc();
    }

    public void beginFrame(float width, float height, float pixelRatio) {
        beginFrame(width, height, pixelRatio, 0);
    }

    public void beginFrame(float width, float height, float pixelRatio, int framebuffer) {
        requireOpen();
        if (state != null) {
            throw new IllegalStateException("Frame already open");
        }
        if (!Float.isFinite(width) || !Float.isFinite(height) || !Float.isFinite(pixelRatio) || width <= 0
            || height <= 0 || pixelRatio <= 0) {
            throw new IllegalArgumentException("Invalid frame size");
        }
        state = new NanoGlState();
        this.pixelRatio = pixelRatio;
        try {
            prepareTextureUpload();
            if (vertexArray == 0) {
                vertexArray = GL33C.glGenVertexArrays();
            }
            GL33C.glBindVertexArray(vertexArray);
            GL33C.glBindFramebuffer(GL33C.GL_FRAMEBUFFER, framebuffer);
            GL33C.glViewport(0, 0, Math.round(width * pixelRatio), Math.round(height * pixelRatio));
            GL33C.glDisable(GL33C.GL_SCISSOR_TEST);
            GL33C.glDisable(GL33C.GL_DEPTH_TEST);
            GL33C.glDisable(GL33C.GL_STENCIL_TEST);
            GL33C.glDisable(GL33C.GL_CULL_FACE);
            GL33C.glDisable(GL33C.GL_FRAMEBUFFER_SRGB);
            GL33C.glEnable(GL33C.GL_DITHER);
            GL33C.glDisable(GL33C.GL_SAMPLE_ALPHA_TO_COVERAGE);
            GL33C.glDisable(GL33C.GL_POLYGON_OFFSET_FILL);
            GL33C.glDepthMask(false);
            GL33C.glColorMask(true, true, true, true);
            GL33C.glEnable(GL33C.GL_BLEND);
            GL33C.glBlendFuncSeparate(
                GL33C.GL_ONE, GL33C.GL_ONE_MINUS_SRC_ALPHA, GL33C.GL_ONE, GL33C.GL_ONE_MINUS_SRC_ALPHA);
            GL33C.glBlendEquationSeparate(GL33C.GL_FUNC_ADD, GL33C.GL_FUNC_ADD);
            GL33C.glBindSampler(0, 0);
            NanoVG.nvgBeginFrame(context, width, height, pixelRatio);
            if (cacheBuster != 0) {
                try (NVGPaint paint = NVGPaint.calloc()) {
                    NanoVG.nvgImagePattern(context, 0, 0, 1, 1, 0, cacheBuster, 0, paint);
                    NanoVG.nvgBeginPath(context);
                    NanoVG.nvgRect(context, 0, 0, 1, 1);
                    NanoVG.nvgFillPaint(context, paint);
                    NanoVG.nvgFill(context);
                }
            }
        } catch (RuntimeException | Error failure) {
            state.close();
            state = null;
            throw failure;
        }
    }

    public void endFrame() {
        requireFrame();
        try {
            NanoVG.nvgEndFrame(context);
        } finally {
            state.close();
            state = null;
        }
    }

    public int loadFont(String name, ByteBuffer data) {
        requireOpen();
        if (state != null) {
            throw new IllegalStateException("Cannot load fonts during a frame");
        }
        if (!data.isDirect() || !data.hasRemaining()) {
            throw new IllegalArgumentException("Font data must be a nonempty direct buffer");
        }
        int id;
        try (NanoGlState ignored = new NanoGlState()) {
            prepareTextureUpload();
            id = NanoVG.nvgCreateFontMem(context, name, data, false);
        }
        if (id >= 0) {
            fonts.add(data);
        }
        return id;
    }

    public int loadFontResource(String name, String path) throws IOException {
        try (InputStream stream = NvgRenderer.class.getResourceAsStream(path)) {
            if (stream == null) {
                throw new IOException("Font resource not found: " + path);
            }
            byte[] bytes = stream.readAllBytes();
            ByteBuffer data = ByteBuffer.allocateDirect(bytes.length);
            data.put(bytes).flip();
            return loadFont(name, data);
        }
    }

    public void save() {
        requireFrame();
        NanoVG.nvgSave(context);
    }
    public void restore() {
        requireFrame();
        NanoVG.nvgRestore(context);
    }
    public void translate(float x, float y) {
        requireFrame();
        NanoVG.nvgTranslate(context, x, y);
    }
    public void scale(float x, float y) {
        requireFrame();
        NanoVG.nvgScale(context, x, y);
    }
    public void skewX(float radians) {
        requireFrame();
        NanoVG.nvgSkewX(context, radians);
    }
    public void globalAlpha(float alpha) {
        requireFrame();
        NanoVG.nvgGlobalAlpha(context, alpha);
    }
    public void scissor(float x, float y, float width, float height) {
        requireFrame();
        NanoVG.nvgScissor(context, x, y, width, height);
    }
    public void resetScissor() {
        requireFrame();
        NanoVG.nvgResetScissor(context);
    }

    public void rect(float x, float y, float width, float height, int color) {
        requireFrame();
        try (NVGColor fill = color(color)) {
            NanoVG.nvgBeginPath(context);
            NanoVG.nvgRect(context, x, y, width, height);
            NanoVG.nvgFillColor(context, fill);
            NanoVG.nvgFill(context);
        }
    }

    public void roundedRect(float x, float y, float width, float height, float radius, int color) {
        requireFrame();
        setColor(hudColor, color);
        NanoVG.nvgBeginPath(context);
        NanoVG.nvgRoundedRect(context, x, y, width, height, radius);
        NanoVG.nvgFillColor(context, hudColor);
        NanoVG.nvgFill(context);
    }

    public void roundedBorder(float x, float y, float width, float height, float radius, float strokeWidth, int color) {
        requireFrame();
        if (strokeWidth <= 0) {
            return;
        }
        try (NVGColor stroke = color(color)) {
            NanoVG.nvgBeginPath(context);
            NanoVG.nvgRoundedRect(context, x, y, width, height, radius);
            NanoVG.nvgStrokeWidth(context, strokeWidth);
            NanoVG.nvgStrokeColor(context, stroke);
            NanoVG.nvgStroke(context);
        }
    }

    public void roundedRectVarying(float x, float y, float width, float height, float topLeft, float topRight,
        float bottomRight, float bottomLeft, int color) {
        requireFrame();
        try (NVGColor fill = color(color)) {
            NanoVG.nvgBeginPath(context);
            NanoVG.nvgRoundedRectVarying(context, x, y, width, height, topLeft, topRight, bottomRight, bottomLeft);
            NanoVG.nvgFillColor(context, fill);
            NanoVG.nvgFill(context);
        }
    }

    public void line(float x1, float y1, float x2, float y2, float strokeWidth, int color) {
        requireFrame();
        if (strokeWidth <= 0) {
            return;
        }
        try (NVGColor stroke = color(color)) {
            NanoVG.nvgBeginPath(context);
            NanoVG.nvgMoveTo(context, x1, y1);
            NanoVG.nvgLineTo(context, x2, y2);
            NanoVG.nvgStrokeWidth(context, strokeWidth);
            NanoVG.nvgStrokeColor(context, stroke);
            NanoVG.nvgStroke(context);
        }
    }

    public void circle(float x, float y, float radius, int color) {
        requireFrame();
        if (radius <= 0) {
            return;
        }
        setColor(hudColor, color);
        NanoVG.nvgBeginPath(context);
        NanoVG.nvgCircle(context, x, y, radius);
        NanoVG.nvgFillColor(context, hudColor);
        NanoVG.nvgFill(context);
    }

    public void circleBorder(float x, float y, float radius, float strokeWidth, int color) {
        requireFrame();
        if (radius <= 0 || strokeWidth <= 0) {
            return;
        }
        try (NVGColor stroke = color(color)) {
            NanoVG.nvgBeginPath(context);
            NanoVG.nvgCircle(context, x, y, radius);
            NanoVG.nvgStrokeWidth(context, strokeWidth);
            NanoVG.nvgStrokeColor(context, stroke);
            NanoVG.nvgStroke(context);
        }
    }

    public void boxGradientRounded(
        float x, float y, float width, float height, float radius, float feather, int inner, int outer) {
        requireFrame();
        try (NVGColor start = color(inner); NVGColor end = color(outer); NVGPaint paint = NVGPaint.calloc()) {
            NanoVG.nvgBoxGradient(context, x, y, width, height, radius, feather, start, end, paint);
            NanoVG.nvgBeginPath(context);
            NanoVG.nvgRoundedRect(context, x, y, width, height, radius);
            NanoVG.nvgFillPaint(context, paint);
            NanoVG.nvgFill(context);
        }
    }

    public void radialGradient(float x, float y, float innerRadius, float outerRadius, int inner, int outer) {
        requireFrame();
        try (NVGColor start = color(inner); NVGColor end = color(outer); NVGPaint paint = NVGPaint.calloc()) {
            NanoVG.nvgRadialGradient(context, x, y, innerRadius, outerRadius, start, end, paint);
            NanoVG.nvgBeginPath(context);
            NanoVG.nvgRect(context, x - outerRadius, y - outerRadius, outerRadius * 2, outerRadius * 2);
            NanoVG.nvgFillPaint(context, paint);
            NanoVG.nvgFill(context);
        }
    }

    public void gradientRect(float x, float y, float width, float height, float radius, int top, int bottom) {
        requireFrame();
        try (NVGColor start = color(top); NVGColor end = color(bottom); NVGPaint paint = NVGPaint.calloc()) {
            NanoVG.nvgLinearGradient(context, x, y, x, y + height, start, end, paint);
            NanoVG.nvgBeginPath(context);
            NanoVG.nvgRoundedRect(context, x, y, width, height, radius);
            NanoVG.nvgFillPaint(context, paint);
            NanoVG.nvgFill(context);
        }
    }

    public void horizontalGradientRounded(
        float x, float y, float width, float height, float radius, int left, int right) {
        requireFrame();
        try (NVGColor start = color(left); NVGColor end = color(right); NVGPaint paint = NVGPaint.calloc()) {
            NanoVG.nvgLinearGradient(context, x, y, x + width, y, start, end, paint);
            NanoVG.nvgBeginPath(context);
            NanoVG.nvgRoundedRect(context, x, y, width, height, radius);
            NanoVG.nvgFillPaint(context, paint);
            NanoVG.nvgFill(context);
        }
    }

    public void glassPanel(int backdrop, float screenWidth, float screenHeight,
                           float x, float y, float width, float height, float radius) {
        if (backdrop != 0) {
            float offset = (1 - 1 / backdropScale) / 2;
            imagePatternRounded(backdrop, screenWidth * offset, screenHeight * offset,
                screenWidth / backdropScale, screenHeight / backdropScale, x, y, width, height, radius, 1);
        }

        gradientRect(x, y, width, height, radius, 0xDE111111, 0xE3080808);
        roundedBorder(x, y, width, height, radius, 1, 0xFF292929);
    }

    public static int blendColors(int first, int second, double amount) {
        double blend = Math.clamp(amount, 0, 1);
        int alpha = blendChannel(first >>> 24, second >>> 24, blend);
        int red = blendChannel(first >> 16 & 255, second >> 16 & 255, blend);
        int green = blendChannel(first >> 8 & 255, second >> 8 & 255, blend);
        int blue = blendChannel(first & 255, second & 255, blend);
        return alpha << 24 | red << 16 | green << 8 | blue;
    }

    private static int blendChannel(int first, int second, double amount) {
        return (int) Math.round(first + (second - first) * amount);
    }

    public int createLogoGradient() {
        try (var stack = org.lwjgl.system.MemoryStack.stackPush()) {
            return createImageRaw(1, 64, stack.calloc(256), 0);
        }
    }

    public void flowingLetterL(int gradient, float x, float y, float width, float height, double phase,
                               int primary, int secondary) {
        requireFrame();
        float stem = width * 0.34f;
        float foot = height * 0.26f;
        try (var stack = org.lwjgl.system.MemoryStack.stackPush()) {
            ByteBuffer ramp = stack.malloc(256);
            for (int index = 0; index < 64; index++) {
                double position = (index + 0.5) / 64 * 0.60 - phase;
                double blend = (1 - Math.cos(position * Math.PI * 2)) / 2;
                int color = blendColors(primary, secondary, blend);
                ramp.put((byte) (color >> 16));
                ramp.put((byte) (color >> 8));
                ramp.put((byte) color);
                ramp.put((byte) (color >>> 24));
            }
            ramp.flip();
            NanoVG.nvgUpdateImage(context, gradient, ramp);
            NanoVG.nvgImagePattern(context, x, y, width, height, 0, gradient, 1, hudPaint);
            NanoVG.nvgBeginPath(context);
            NanoVG.nvgMoveTo(context, x, y);
            NanoVG.nvgLineTo(context, x + stem, y);
            NanoVG.nvgLineTo(context, x + stem, y + height - foot);
            NanoVG.nvgLineTo(context, x + width, y + height - foot);
            NanoVG.nvgLineTo(context, x + width, y + height);
            NanoVG.nvgLineTo(context, x, y + height);
            NanoVG.nvgClosePath(context);
            NanoVG.nvgFillPaint(context, hudPaint);
            NanoVG.nvgFill(context);
        }
    }

    public void text(String font, float size, float x, float y, int color, String text) {
        requireFrame();
        try (NVGColor fill = color(color)) {
            setFont(font, size);
            NanoVG.nvgTextAlign(context, NanoVG.NVG_ALIGN_LEFT | NanoVG.NVG_ALIGN_BASELINE);
            NanoVG.nvgFillColor(context, fill);
            NanoVG.nvgText(context, snapHalfPixel(x), snapHalfPixel(y), text);
        }
    }

    public float textWidth(String font, float size, String text) {
        requireFrame();
        setFont(font, size);
        return NanoVG.nvgTextBounds(context, 0, 0, text, (float[]) null);
    }

    public void textMiddle(String font, float size, float x, float y, int color, String text) {
        requireFrame();
        try (NVGColor fill = color(color)) {
            setFont(font, size);
            NanoVG.nvgTextAlign(context, NanoVG.NVG_ALIGN_LEFT | NanoVG.NVG_ALIGN_MIDDLE);
            NanoVG.nvgFillColor(context, fill);
            NanoVG.nvgText(context, snapHalfPixel(x), snapHalfPixel(y), text);
        }
    }

    public void textVisualMiddle(String font, float size, float x, float y, int color, String text, String reference) {
        requireFrame();
        setColor(hudColor, color);
        setFont(font, size);
        NanoVG.nvgTextAlign(context, NanoVG.NVG_ALIGN_LEFT | NanoVG.NVG_ALIGN_BASELINE);
        NanoVG.nvgTextBounds(context, 0, 0, reference, textBounds);
        NanoVG.nvgFillColor(context, hudColor);
        float baseline = y - (textBounds[1] + textBounds[3]) / 2;
        NanoVG.nvgText(context, snapHalfPixel(x), snapHalfPixel(baseline), text);
    }

    private void setFont(String font, float size) {
        NanoVG.nvgFontFace(context, font);
        NanoVG.nvgFontSize(context, size);
        NanoVG.nvgFontBlur(context, 0);
        NanoVG.nvgTextLetterSpacing(context, 0);
    }

    private float snapHalfPixel(float value) {
        return Math.round(value * pixelRatio * 2) / (pixelRatio * 2);
    }

    private float snapPixel(float value) {
        return Math.round(value * pixelRatio) / pixelRatio;
    }

    public int createImage(String resourcePath, boolean nearest) throws IOException {
        try (InputStream stream = NvgRenderer.class.getResourceAsStream(resourcePath)) {
            if (stream == null) {
                throw new IOException("Image resource not found: " + resourcePath);
            }
            return createImage(stream.readAllBytes(), nearest);
        }
    }

    public int createImageMipmapped(String resourcePath) throws IOException {
        try (InputStream stream = NvgRenderer.class.getResourceAsStream(resourcePath)) {
            if (stream == null) {
                throw new IOException("Image resource not found: " + resourcePath);
            }
            byte[] bytes = stream.readAllBytes();
            ByteBuffer data = ByteBuffer.allocateDirect(bytes.length);
            data.put(bytes).flip();
            requireOpen();
            if (state != null) {
                throw new IllegalStateException("Cannot create images during a frame");
            }
            int handle;
            try (NanoGlState ignored = new NanoGlState()) {
                prepareTextureUpload();
                handle = NanoVG.nvgCreateImageMem(context, NanoVG.NVG_IMAGE_GENERATE_MIPMAPS, data);
            }
            if (handle > 0) {
                images.add(handle);
            }
            return handle;
        }
    }

    public int createImage(byte[] bytes, boolean nearest) {
        requireOpen();
        if (state != null) {
            throw new IllegalStateException("Cannot create images during a frame");
        }
        if (bytes.length == 0) {
            throw new IllegalArgumentException("Image data is empty");
        }
        ByteBuffer data = ByteBuffer.allocateDirect(bytes.length);
        data.put(bytes).flip();
        int image;
        try (NanoGlState ignored = new NanoGlState()) {
            prepareTextureUpload();
            image = NanoVG.nvgCreateImageMem(context, nearest ? NanoVG.NVG_IMAGE_NEAREST : 0, data);
        }
        if (image > 0) {
            images.add(image);
        }
        return image;
    }

    public int createImageRaw(int width, int height, ByteBuffer rgba, int flags) {
        requireOpen();
        if (state != null) {
            throw new IllegalStateException("Cannot create images during a frame");
        }
        if (width <= 0 || height <= 0 || !rgba.isDirect() || (long) width * height > rgba.remaining() / 4) {
            throw new IllegalArgumentException("Invalid image data");
        }
        int image;
        try (NanoGlState ignored = new NanoGlState()) {
            prepareTextureUpload();
            image = NanoVG.nvgCreateImageRGBA(context, width, height, flags, rgba);
        }
        if (image > 0) {
            images.add(image);
        }
        return image;
    }

    public int captureBlurredBackdrop(int sourceTexture, int width, int height) {
        return captureBlurredBackdrop(sourceTexture, width, height, width, height);
    }

    public int shareImage(NvgRenderer source, int image) {
        requireOpen();
        try (NanoGlState ignored = new NanoGlState(); var stack = org.lwjgl.system.MemoryStack.stackPush()) {
            var width = stack.mallocInt(1);
            var height = stack.mallocInt(1);
            NanoVG.nvgImageSize(source.context, image, width, height);
            int texture = NanoVGGL3.nvglImageHandle(source.context, image);
            int shared = NanoVGGL3.nvglCreateImageFromHandle(
                context, texture, width.get(0), height.get(0), NanoVGGL3.NVG_IMAGE_NODELETE | NanoVG.NVG_IMAGE_FLIPY);
            if (shared <= 0) {
                throw new IllegalStateException("Could not share backdrop");
            }
            images.add(shared);
            return shared;
        }
    }

    public void renderImage(int image, NvgRenderer surface, int width, int height, Runnable draw) {
        try (NanoGlState ignored = new NanoGlState()) {
            int framebuffer = GL33C.glGenFramebuffers();
            int stencil = GL33C.glGenRenderbuffers();
            try {
                GL33C.glBindFramebuffer(GL33C.GL_FRAMEBUFFER, framebuffer);
                GL33C.glFramebufferTexture2D(GL33C.GL_FRAMEBUFFER, GL33C.GL_COLOR_ATTACHMENT0, GL33C.GL_TEXTURE_2D,
                    NanoVGGL3.nvglImageHandle(context, image), 0);
                GL33C.glBindRenderbuffer(GL33C.GL_RENDERBUFFER, stencil);
                GL33C.glRenderbufferStorage(GL33C.GL_RENDERBUFFER, GL33C.GL_STENCIL_INDEX8, width * 2, height * 2);
                GL33C.glFramebufferRenderbuffer(
                    GL33C.GL_FRAMEBUFFER, GL33C.GL_STENCIL_ATTACHMENT, GL33C.GL_RENDERBUFFER, stencil);
                if (GL33C.glCheckFramebufferStatus(GL33C.GL_FRAMEBUFFER) != GL33C.GL_FRAMEBUFFER_COMPLETE) {
                    throw new IllegalStateException("Picker framebuffer incomplete");
                }
                surface.beginFrame(width, height, 2, framebuffer);
                GL33C.glClearColor(0, 0, 0, 0);
                GL33C.glClear(GL33C.GL_COLOR_BUFFER_BIT | GL33C.GL_STENCIL_BUFFER_BIT);
                try {
                    draw.run();
                } finally {
                    surface.endFrame();
                }
            } finally {
                GL33C.glDeleteRenderbuffers(stencil);
                GL33C.glDeleteFramebuffers(framebuffer);
            }
        }
    }

    public void setBackdropScale(float scale) {
        backdropScale = scale;
    }

    public int renderLayer(int width, int height, float ratio, Runnable draw) {
        requireOpen();
        if (state != null) {
            throw new IllegalStateException("Cannot render a layer during a frame");
        }
        ensureLayer(width, height);
        beginFrame(width / ratio, height / ratio, ratio, layerFramebuffer);
        try {
            GL33C.glClearColor(0, 0, 0, 0);
            GL33C.glStencilMask(-1);
            GL33C.glClear(GL33C.GL_COLOR_BUFFER_BIT | GL33C.GL_STENCIL_BUFFER_BIT);
            draw.run();
        } finally {
            endFrame();
        }
        return layer;
    }

    private void ensureLayer(int width, int height) {
        if (layer != 0 && layerWidth == width && layerHeight == height) {
            return;
        }
        releaseLayer();
        try (NanoGlState ignored = new NanoGlState()) {
            prepareTextureUpload();
            int texture = GL33C.glGenTextures();
            GL33C.glBindTexture(GL33C.GL_TEXTURE_2D, texture);
            GL33C.glTexParameteri(GL33C.GL_TEXTURE_2D, GL33C.GL_TEXTURE_MIN_FILTER, GL33C.GL_LINEAR);
            GL33C.glTexParameteri(GL33C.GL_TEXTURE_2D, GL33C.GL_TEXTURE_MAG_FILTER, GL33C.GL_LINEAR);
            GL33C.glTexParameteri(GL33C.GL_TEXTURE_2D, GL33C.GL_TEXTURE_WRAP_S, GL33C.GL_CLAMP_TO_EDGE);
            GL33C.glTexParameteri(GL33C.GL_TEXTURE_2D, GL33C.GL_TEXTURE_WRAP_T, GL33C.GL_CLAMP_TO_EDGE);
            GL33C.glTexImage2D(GL33C.GL_TEXTURE_2D, 0, GL33C.GL_RGBA8, width, height, 0, GL33C.GL_RGBA,
                GL33C.GL_UNSIGNED_BYTE, (ByteBuffer) null);
            layer = NanoVGGL3.nvglCreateImageFromHandle(context, texture, width, height,
                NanoVG.NVG_IMAGE_FLIPY | NanoVG.NVG_IMAGE_PREMULTIPLIED);
            if (layer <= 0) {
                layer = 0;
                GL33C.glDeleteTextures(texture);
                throw new IllegalStateException("Unable to create layer image");
            }
            images.add(layer);
            layerFramebuffer = GL33C.glGenFramebuffers();
            layerStencil = GL33C.glGenRenderbuffers();
            GL33C.glBindFramebuffer(GL33C.GL_FRAMEBUFFER, layerFramebuffer);
            GL33C.glFramebufferTexture2D(
                GL33C.GL_FRAMEBUFFER, GL33C.GL_COLOR_ATTACHMENT0, GL33C.GL_TEXTURE_2D, texture, 0);
            GL33C.glBindRenderbuffer(GL33C.GL_RENDERBUFFER, layerStencil);
            GL33C.glRenderbufferStorage(GL33C.GL_RENDERBUFFER, GL33C.GL_STENCIL_INDEX8, width, height);
            GL33C.glFramebufferRenderbuffer(
                GL33C.GL_FRAMEBUFFER, GL33C.GL_STENCIL_ATTACHMENT, GL33C.GL_RENDERBUFFER, layerStencil);
            if (GL33C.glCheckFramebufferStatus(GL33C.GL_FRAMEBUFFER) != GL33C.GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("Layer framebuffer incomplete");
            }
            layerWidth = width;
            layerHeight = height;
        }
    }

    private void releaseLayer() {
        if (layer != 0) {
            deleteImage(layer);
            layer = 0;
        }
        if (layerFramebuffer != 0) {
            GL33C.glDeleteFramebuffers(layerFramebuffer);
            layerFramebuffer = 0;
        }
        if (layerStencil != 0) {
            GL33C.glDeleteRenderbuffers(layerStencil);
            layerStencil = 0;
        }
    }

    public int captureBlurredBackdrop(int sourceTexture, int width, int height, int regionWidth, int regionHeight) {
        requireOpen();
        if (state != null || sourceTexture <= 0 || width <= 0 || height <= 0) {
            throw new IllegalStateException("Invalid backdrop capture");
        }
        if (backdrop != 0 && (width != backdropWidth || height != backdropHeight)) {
            deleteImage(backdrop);
            backdrop = 0;
        }
        int texture = blur.apply(sourceTexture, width, height, Math.max(1, Math.min(width, regionWidth)),
            Math.max(1, Math.min(height, regionHeight)));
        if (backdrop == 0) {
            try (NanoGlState ignored = new NanoGlState()) {
                backdrop = NanoVGGL3.nvglCreateImageFromHandle(
                    context, texture, GaussianBlur.textureSize(width), GaussianBlur.textureSize(height),
                    NanoVGGL3.NVG_IMAGE_NODELETE | NanoVG.NVG_IMAGE_FLIPY);
            }
            if (backdrop <= 0) {
                throw new IllegalStateException("Unable to create backdrop image");
            }
            images.add(backdrop);
            backdropWidth = width;
            backdropHeight = height;
        }
        ensureCacheBuster();
        return backdrop;
    }

    private void ensureCacheBuster() {
        if (cacheBuster == 0) {
            ByteBuffer pixel = ByteBuffer.allocateDirect(4);
            pixel.putInt(-1).flip();
            cacheBuster = createImageRaw(1, 1, pixel, 0);
            if (cacheBuster <= 0) {
                throw new IllegalStateException("Unable to create texture state image");
            }
        }
    }

    public int captureBlurredFrame(int width, int height) {
        requireOpen();
        try (NanoGlState ignored = new NanoGlState()) {
            int texture = org.lwjgl.opengl.GL33C.glGenTextures();
            try {
                org.lwjgl.opengl.GL33C.glBindTexture(org.lwjgl.opengl.GL33C.GL_TEXTURE_2D, texture);
                org.lwjgl.opengl.GL33C.glCopyTexImage2D(
                    org.lwjgl.opengl.GL33C.GL_TEXTURE_2D, 0, org.lwjgl.opengl.GL33C.GL_RGBA8, 0, 0, width, height, 0);
                return captureBlurredBackdrop(texture, width, height);
            } finally {
                org.lwjgl.opengl.GL33C.glDeleteTextures(texture);
            }
        }
    }

    public void image(int handle, float x, float y, float width, float height, float alpha) {
        float imageX = snapPixel(x);
        float imageY = snapPixel(y);
        float imageWidth = snapPixel(x + width) - imageX;
        float imageHeight = snapPixel(y + height) - imageY;
        imagePatternRounded(handle, imageX, imageY, imageWidth, imageHeight,
            imageX, imageY, imageWidth, imageHeight, 0, alpha);
    }

    public void tintedImage(int handle, float x, float y, float width, float height, int tint, float alpha) {
        requireFrame();
        if (!images.contains(handle)) {
            throw new IllegalArgumentException("Unknown image");
        }
        if (alpha <= 0) {
            return;
        }
        float imageX = snapPixel(x);
        float imageY = snapPixel(y);
        float imageWidth = snapPixel(x + width) - imageX;
        float imageHeight = snapPixel(y + height) - imageY;
        NanoVG.nvgImagePattern(context, imageX, imageY, imageWidth, imageHeight, 0, handle, alpha, hudPaint);
        float red = ((tint >> 16) & 255) / 255f;
        float green = ((tint >> 8) & 255) / 255f;
        float blue = (tint & 255) / 255f;
        hudPaint.innerColor().r(red).g(green).b(blue);
        hudPaint.outerColor().r(red).g(green).b(blue);
        NanoVG.nvgBeginPath(context);
        NanoVG.nvgRect(context, imageX, imageY, imageWidth, imageHeight);
        NanoVG.nvgFillPaint(context, hudPaint);
        NanoVG.nvgFill(context);
    }

    public void imagePatternRounded(int handle, float px, float py, float pw, float ph, float x, float y, float width,
        float height, float radius, float alpha) {
        requireFrame();
        if (!images.contains(handle)) {
            throw new IllegalArgumentException("Unknown image");
        }
        if (alpha <= 0) {
            return;
        }
        NanoVG.nvgImagePattern(context, px, py, pw, ph, 0, handle, alpha, hudPaint);
        NanoVG.nvgBeginPath(context);
        NanoVG.nvgRoundedRect(context, x, y, width, height, radius);
        NanoVG.nvgFillPaint(context, hudPaint);
        NanoVG.nvgFill(context);
    }

    public void deleteImage(int handle) {
        requireOpen();
        if (state != null) {
            throw new IllegalStateException("Cannot delete images during a frame");
        }
        if (!images.contains(handle)) {
            return;
        }
        try (NanoGlState ignored = new NanoGlState()) {
            NanoVG.nvgDeleteImage(context, handle);
        }
        images.remove(handle);
    }

    private static NVGColor color(int argb) {
        return setColor(NVGColor.calloc(), argb);
    }

    private static NVGColor setColor(NVGColor color, int argb) {
        return color.r(((argb >>> 16) & 255) / 255f)
            .g(((argb >>> 8) & 255) / 255f)
            .b((argb & 255) / 255f)
            .a(((argb >>> 24) & 255) / 255f);
    }

    public long getContext() {
        requireOpen();
        return context;
    }

    private void requireOpen() {
        if (closed) {
            throw new IllegalStateException("NanoVG context is closed");
        }
    }

    private static void prepareTextureUpload() {
        GL33C.glActiveTexture(GL33C.GL_TEXTURE0);
        GL33C.glBindBuffer(GL33C.GL_PIXEL_UNPACK_BUFFER, 0);
        GL33C.glPixelStorei(GL33C.GL_UNPACK_ALIGNMENT, 1);
        GL33C.glPixelStorei(GL33C.GL_UNPACK_ROW_LENGTH, 0);
        GL33C.glPixelStorei(GL33C.GL_UNPACK_SKIP_ROWS, 0);
        GL33C.glPixelStorei(GL33C.GL_UNPACK_SKIP_PIXELS, 0);
    }

    private void requireFrame() {
        requireOpen();
        if (state == null) {
            throw new IllegalStateException("No frame open");
        }
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        if (state != null) {
            endFrame();
        }
        releaseLayer();
        try (NanoGlState ignored = new NanoGlState()) {
            NanoVGGL3.nvgDelete(context);
            if (vertexArray != 0) {
                GL33C.glDeleteVertexArrays(vertexArray);
            }
        }
        blur.close();
        hudColor.free();
        hudPaint.free();
        fonts.clear();
        images.clear();
        closed = true;
    }
}
