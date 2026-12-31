#version 330

#moj_import <lucid:hand_depth.glsl>

in vec2 texCoord;
out vec4 fragColor;

void main() {
    fragColor = vec4(step(handDepth(texCoord), 0.999999));
}
