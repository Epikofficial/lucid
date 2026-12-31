#version 330
// All Rights Reserved © Epik 2026

uniform sampler2D HandDepthSampler;

#ifdef THIRD_PERSON
uniform sampler2D SceneDepthSampler;
#endif

float handDepth(vec2 uv) {
    float depth = texture(HandDepthSampler, uv).r;
#ifdef THIRD_PERSON
    if (depth >= texture(SceneDepthSampler, uv).r) {
        return 1.0;
    }
#endif
    return depth;
}
