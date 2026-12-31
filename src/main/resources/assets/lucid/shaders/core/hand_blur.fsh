#version 330
// All Rights Reserved © Epik 2026

uniform sampler2D InSampler;

#ifdef THIRD_PERSON
#define SPREAD 0.35
#else
#define SPREAD 1.0
#endif

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 size = vec2(textureSize(InSampler, 0));
#ifdef VERTICAL
    vec2 direction = vec2(0.0, SPREAD * size.y / 540.0) / size;
#else
    vec2 direction = vec2(SPREAD * size.y / 540.0, 0.0) / size;
#endif
    float sum = 0.0;
    float total = 0.0;
    for (int i = -16; i <= 16; i++) {
        float d = float(i);
        float weight = exp(-d * d / 90.0);
        sum += texture(InSampler, texCoord + direction * d).r * weight;
        total += weight;
    }
    fragColor = vec4(sum / total);
}
