#version 330
// All Rights Reserved © Epik 2026

#moj_import <minecraft:projection.glsl>
#moj_import <minecraft:dynamictransforms.glsl>

out vec3 skyRay;

void main() {
    vec2 ndc = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2) * 2.0 - 1.0;
    mat4 m = ProjMat * ModelViewMat;
    mat3 lens = mat3(m[0].xyw, m[1].xyw, m[2].xyw);
    skyRay = inverse(lens) * vec3(ndc, 1.0);
    gl_Position = vec4(ndc, 0.0, 1.0);
}
