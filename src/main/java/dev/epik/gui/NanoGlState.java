// slop

// All Rights Reserved © Epik 2026

package dev.epik.gui;

import static org.lwjgl.opengl.GL33C.*;

final class NanoGlState implements AutoCloseable {
    private static final int[] CAPS = {
        GL_BLEND,
        GL_CULL_FACE,
        GL_DEPTH_TEST,
        GL_SCISSOR_TEST,
        GL_STENCIL_TEST,
        GL_SAMPLE_ALPHA_TO_COVERAGE,
        GL_POLYGON_OFFSET_FILL,
        GL_FRAMEBUFFER_SRGB,
        GL_DITHER
    };
    private static final int[] STENCIL = {
        GL_STENCIL_FUNC,
        GL_STENCIL_REF,
        GL_STENCIL_VALUE_MASK,
        GL_STENCIL_WRITEMASK,
        GL_STENCIL_FAIL,
        GL_STENCIL_PASS_DEPTH_FAIL,
        GL_STENCIL_PASS_DEPTH_PASS,
        GL_STENCIL_BACK_FUNC,
        GL_STENCIL_BACK_REF,
        GL_STENCIL_BACK_VALUE_MASK,
        GL_STENCIL_BACK_WRITEMASK,
        GL_STENCIL_BACK_FAIL,
        GL_STENCIL_BACK_PASS_DEPTH_FAIL,
        GL_STENCIL_BACK_PASS_DEPTH_PASS
    };
    private static final int[] PIXEL_STORE = {
        GL_UNPACK_ALIGNMENT,
        GL_UNPACK_ROW_LENGTH,
        GL_UNPACK_SKIP_ROWS,
        GL_UNPACK_SKIP_PIXELS,
        GL_PACK_ALIGNMENT,
        GL_PACK_ROW_LENGTH,
        GL_PACK_SKIP_ROWS,
        GL_PACK_SKIP_PIXELS
    };

    private final int program = glGetInteger(GL_CURRENT_PROGRAM);
    private final int drawFramebuffer = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
    private final int readFramebuffer = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
    private final int vertexArray = glGetInteger(GL_VERTEX_ARRAY_BINDING);
    private final int arrayBuffer = glGetInteger(GL_ARRAY_BUFFER_BINDING);
    private final int renderbuffer = glGetInteger(GL_RENDERBUFFER_BINDING);
    private final int uniformBuffer = glGetInteger(GL_UNIFORM_BUFFER_BINDING);
    private final int uniformBufferZero = glGetIntegeri(GL_UNIFORM_BUFFER_BINDING, 0);
    private final long uniformBufferStart = glGetInteger64i(GL_UNIFORM_BUFFER_START, 0);
    private final long uniformBufferSize = glGetInteger64i(GL_UNIFORM_BUFFER_SIZE, 0);
    private final int activeTexture = glGetInteger(GL_ACTIVE_TEXTURE);
    private final int unpackBuffer = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);
    private final int packBuffer = glGetInteger(GL_PIXEL_PACK_BUFFER_BINDING);
    private final int blendSource = glGetInteger(GL_BLEND_SRC_RGB);
    private final int blendDestination = glGetInteger(GL_BLEND_DST_RGB);
    private final int blendAlphaSource = glGetInteger(GL_BLEND_SRC_ALPHA);
    private final int blendAlphaDestination = glGetInteger(GL_BLEND_DST_ALPHA);
    private final int blendEquation = glGetInteger(GL_BLEND_EQUATION_RGB);
    private final int blendAlphaEquation = glGetInteger(GL_BLEND_EQUATION_ALPHA);
    private final int cullFace = glGetInteger(GL_CULL_FACE_MODE);
    private final int frontFace = glGetInteger(GL_FRONT_FACE);
    private final int depthFunction = glGetInteger(GL_DEPTH_FUNC);
    private final boolean depthMask = glGetBoolean(GL_DEPTH_WRITEMASK);
    private final int[] viewport = new int[4];
    private final int[] scissor = new int[4];
    private final int[] colorMask = new int[4];
    private final int[] stencilValues = new int[STENCIL.length];
    private final int[] pixelStoreValues = new int[PIXEL_STORE.length];
    private final boolean[] enabledCapabilities = new boolean[CAPS.length];
    private final int[] textures = new int[2];
    private final int[] samplers = new int[2];
    private boolean restored;

    NanoGlState() {
        glGetIntegerv(GL_VIEWPORT, viewport);
        glGetIntegerv(GL_SCISSOR_BOX, scissor);
        glGetIntegerv(GL_COLOR_WRITEMASK, colorMask);

        for (int index = 0; index < CAPS.length; index++) {
            enabledCapabilities[index] = glIsEnabled(CAPS[index]);
        }

        for (int index = 0; index < STENCIL.length; index++) {
            stencilValues[index] = glGetInteger(STENCIL[index]);
        }

        for (int index = 0; index < PIXEL_STORE.length; index++) {
            pixelStoreValues[index] = glGetInteger(PIXEL_STORE[index]);
        }

        try {
            for (int index = 0; index < 2; index++) {
                glActiveTexture(GL_TEXTURE0 + index);
                textures[index] = glGetInteger(GL_TEXTURE_BINDING_2D);
                samplers[index] = glGetInteger(GL_SAMPLER_BINDING);
            }
        } finally {
            glActiveTexture(activeTexture);
        }
    }

    @Override
    public void close() {
        if (restored) {
            return;
        }

        restored = true;
        glUseProgram(program);
        glBindVertexArray(vertexArray);
        glBindBuffer(GL_ARRAY_BUFFER, arrayBuffer);
        glBindRenderbuffer(GL_RENDERBUFFER, renderbuffer);

        if (uniformBufferZero != 0 && uniformBufferSize > 0) {
            glBindBufferRange(GL_UNIFORM_BUFFER, 0, uniformBufferZero, uniformBufferStart, uniformBufferSize);
        } else {
            glBindBufferBase(GL_UNIFORM_BUFFER, 0, uniformBufferZero);
        }

        glBindBuffer(GL_UNIFORM_BUFFER, uniformBuffer);

        for (int index = 0; index < 2; index++) {
            glActiveTexture(GL_TEXTURE0 + index);
            glBindTexture(GL_TEXTURE_2D, textures[index]);
            glBindSampler(index, samplers[index]);
        }

        glActiveTexture(activeTexture);
        glBindBuffer(GL_PIXEL_UNPACK_BUFFER, unpackBuffer);
        glBindBuffer(GL_PIXEL_PACK_BUFFER, packBuffer);

        for (int index = 0; index < PIXEL_STORE.length; index++) {
            glPixelStorei(PIXEL_STORE[index], pixelStoreValues[index]);
        }

        glBlendFuncSeparate(blendSource, blendDestination, blendAlphaSource, blendAlphaDestination);
        glBlendEquationSeparate(blendEquation, blendAlphaEquation);
        glCullFace(cullFace);
        glFrontFace(frontFace);
        glDepthFunc(depthFunction);
        glDepthMask(depthMask);

        for (int index = 0; index < 2; index++) {
            int face = index == 0 ? GL_FRONT : GL_BACK;
            int stencilOffset = index * 7;
            glStencilFuncSeparate(face, stencilValues[stencilOffset], stencilValues[stencilOffset + 1],
                stencilValues[stencilOffset + 2]);
            glStencilMaskSeparate(face, stencilValues[stencilOffset + 3]);
            glStencilOpSeparate(face, stencilValues[stencilOffset + 4], stencilValues[stencilOffset + 5],
                stencilValues[stencilOffset + 6]);
        }

        glColorMask(colorMask[0] != 0, colorMask[1] != 0, colorMask[2] != 0, colorMask[3] != 0);
        glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
        glScissor(scissor[0], scissor[1], scissor[2], scissor[3]);

        for (int index = 0; index < CAPS.length; index++) {
            if (enabledCapabilities[index]) {
                glEnable(CAPS[index]);
            } else {
                glDisable(CAPS[index]);
            }
        }

        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, drawFramebuffer);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, readFramebuffer);
    }
}
