#version 330
// All Rights Reserved © Epik 2026

#moj_import <lucid:hand_depth.glsl>

in vec2 texCoord;
out vec4 fragColor;

void main() {
    fragColor = vec4(step(handDepth(texCoord), 0.999999));
}
