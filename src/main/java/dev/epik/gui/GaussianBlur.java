// slop

// All Rights Reserved © Epik 2026

package dev.epik.gui;

import static org.lwjgl.opengl.GL33C.*;

final class GaussianBlur implements AutoCloseable {
    private static final String VERTEX = "\u0023version 150\n"
        + "out vec2 uv; void main(){vec2 p=vec2((gl_VertexID<<1)&2,gl_VertexID&2);"
        + "uv=p;gl_Position=vec4(p*2.0-1.0,0.0,1.0);}";
    private static final String FRAGMENT = "\u0023version 150\n"
        + "uniform sampler2D image; uniform vec2 direction; in vec2 uv; out vec4 color;"
        + "void main(){vec4 sum=vec4(0.0);float total=0.0;"
        + "for(int i=-20;i<=20;i++){float d=float(i);float w=exp(-d*d/100.0);"
        + "sum+=texture(image,uv+direction*d)*w;total+=w;}color=vec4(sum.rgb/total,1.0);}";

    static int textureSize(int sourceSize) {
        return Math.ceilDiv(sourceSize, 2);
    }

    private final int[] textures = new int[2];
    private final int[] framebuffers = new int[2];
    private int width;
    private int height;
    private int program;
    private int vertexArray;
    private int sampler;

    int apply(int sourceTexture, int width, int height) {
        return apply(sourceTexture, width, height, width, height);
    }

    int apply(int sourceTexture, int width, int height, int regionWidth, int regionHeight) {
        try (NanoGlState ignored = new NanoGlState()) {
            glActiveTexture(GL_TEXTURE0);
            ensureProgram();
            int blurWidth = textureSize(width);
            int blurHeight = textureSize(height);
            resize(blurWidth, blurHeight);
            glActiveTexture(GL_TEXTURE0);
            glBindSampler(0, sampler);
            glDisable(GL_BLEND);
            glDisable(GL_DEPTH_TEST);
            glEnable(GL_SCISSOR_TEST);
            int blurRegionWidth = textureSize(regionWidth);
            int blurRegionHeight = textureSize(regionHeight);
            glScissor(0, blurHeight - blurRegionHeight, blurRegionWidth, blurRegionHeight);
            glDisable(GL_STENCIL_TEST);
            glDisable(GL_CULL_FACE);
            glDisable(GL_FRAMEBUFFER_SRGB);
            glColorMask(true, true, true, true);
            glViewport(0, 0, blurWidth, blurHeight);
            glUseProgram(program);
            glUniform1i(glGetUniformLocation(program, "image"), 0);
            glBindVertexArray(vertexArray);
            int direction = glGetUniformLocation(program, "direction");

            for (int pass = 0; pass < 4; pass++) {
                int source = pass == 0 ? sourceTexture : textures[(pass - 1) % 2];
                int target = pass % 2;
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffers[target]);
                glBindTexture(GL_TEXTURE_2D, source);
                glUniform2f(direction, pass % 2 == 0 ? 3f / width : 0, pass % 2 == 1 ? 3f / height : 0);
                glDrawArrays(GL_TRIANGLES, 0, 3);
            }

            return textures[1];
        }
    }

    private void ensureProgram() {
        if (program != 0) {
            return;
        }

        int vertex = compile(GL_VERTEX_SHADER, VERTEX);
        int fragment = 0;
        int linked = 0;

        try {
            fragment = compile(GL_FRAGMENT_SHADER, FRAGMENT);
            linked = glCreateProgram();
            glAttachShader(linked, vertex);
            glAttachShader(linked, fragment);
            glBindFragDataLocation(linked, 0, "color");
            glLinkProgram(linked);

            if (glGetProgrami(linked, GL_LINK_STATUS) == 0) {
                throw new IllegalStateException(glGetProgramInfoLog(linked));
            }

            vertexArray = glGenVertexArrays();
            sampler = glGenSamplers();
            glSamplerParameteri(sampler, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
            glSamplerParameteri(sampler, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
            glSamplerParameteri(sampler, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glSamplerParameteri(sampler, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
            program = linked;
            linked = 0;
        } finally {
            glDeleteShader(vertex);

            if (fragment != 0) {
                glDeleteShader(fragment);
            }

            if (linked != 0) {
                glDeleteProgram(linked);
            }
        }
    }

    private int compile(int type, String source) {
        int shader = glCreateShader(type);
        glShaderSource(shader, source);
        glCompileShader(shader);

        if (glGetShaderi(shader, GL_COMPILE_STATUS) == 0) {
            String error = glGetShaderInfoLog(shader);
            glDeleteShader(shader);
            throw new IllegalStateException(error);
        }

        return shader;
    }

    private void resize(int width, int height) {
        if (this.width == width && this.height == height) {
            return;
        }

        releaseTextures();

        for (int index = 0; index < 2; index++) {
            textures[index] = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, textures[index]);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, width, height, 0, GL_RGBA, GL_UNSIGNED_BYTE,
                (java.nio.ByteBuffer) null);
            framebuffers[index] = glGenFramebuffers();
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffers[index]);
            glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, textures[index], 0);

            if (glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("Blur framebuffer is incomplete");
            }
        }

        this.width = width;
        this.height = height;
    }

    private void releaseTextures() {
        for (int index = 0; index < 2; index++) {
            if (framebuffers[index] != 0) {
                glDeleteFramebuffers(framebuffers[index]);
            }

            if (textures[index] != 0) {
                glDeleteTextures(textures[index]);
            }

            framebuffers[index] = 0;
            textures[index] = 0;
        }

        width = 0;
        height = 0;
    }

    @Override
    public void close() {
        try (NanoGlState ignored = new NanoGlState()) {
            releaseTextures();

            if (vertexArray != 0) {
                glDeleteVertexArrays(vertexArray);
            }

            if (sampler != 0) {
                glDeleteSamplers(sampler);
            }

            if (program != 0) {
                glDeleteProgram(program);
            }

            vertexArray = 0;
            sampler = 0;
            program = 0;
        }
    }
}
