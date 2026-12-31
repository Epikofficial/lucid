#version 330
// All Rights Reserved © Epik 2026

#moj_import <lucid:hand_depth.glsl>

in vec2 texCoord;
out vec4 fragColor;

void main() {
    float depth = handDepth(texCoord);
    if (depth >= 1.0) {
        discard;
    }
    gl_FragDepth = depth;
    fragColor = vec4(0.0);
}
