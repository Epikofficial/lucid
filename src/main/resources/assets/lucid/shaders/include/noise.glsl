#version 330
// All Rights Reserved © Epik 2026

float hash11(float p) {
    p = fract(p * 0.1031);
    p *= p + 33.33;
    return fract(p * (p + p));
}

float hash12(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

float hash13(vec3 p) {
    p = fract(p * 0.1031);
    p += dot(p, p.zyx + 31.32);
    return fract((p.x + p.y) * p.z);
}

vec3 hash33(vec3 p) {
    p = fract(p * vec3(0.1031, 0.1030, 0.0973));
    p += dot(p, p.yxz + 33.33);
    return fract((p.xxy + p.yxx) * p.zyx);
}

float valueNoise2(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash12(i), hash12(i + vec2(1, 0)), f.x),
        mix(hash12(i + vec2(0, 1)), hash12(i + vec2(1, 1)), f.x), f.y);
}

float valueNoise3(vec3 p) {
    vec3 i = floor(p);
    vec3 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(
        mix(mix(hash13(i), hash13(i + vec3(1, 0, 0)), f.x),
            mix(hash13(i + vec3(0, 1, 0)), hash13(i + vec3(1, 1, 0)), f.x), f.y),
        mix(mix(hash13(i + vec3(0, 0, 1)), hash13(i + vec3(1, 0, 1)), f.x),
            mix(hash13(i + vec3(0, 1, 1)), hash13(i + vec3(1, 1, 1)), f.x), f.y), f.z);
}

const mat2 TURN2 = mat2(0.8, 0.6, -0.6, 0.8);
const mat3 TURN3 = mat3(0.0, 0.8, 0.6, -0.8, 0.36, -0.48, -0.6, -0.48, 0.64);

float fbm2(vec2 p, int octaves) {
    float sum = 0.0;
    float weight = 0.5;
    for (int i = 0; i < octaves; i++) {
        sum += valueNoise2(p) * weight;
        p = TURN2 * p * 2.03 + 17.1;
        weight *= 0.5;
    }
    return sum;
}

float fbm3(vec3 p, int octaves) {
    float sum = 0.0;
    float weight = 0.5;
    for (int i = 0; i < octaves; i++) {
        sum += valueNoise3(p) * weight;
        p = TURN3 * p * 2.03 + 9.7;
        weight *= 0.5;
    }
    return sum;
}

vec3 starLayer(vec3 dir, float scale, float density, float time) {
    vec3 p = dir * scale;
    vec3 cell = floor(p);
    vec3 seed = hash33(cell);
    if (seed.x > density) {
        return vec3(0.0);
    }
    vec3 center = 0.3 + 0.4 * hash33(cell + 41.7);
    float d = length(fract(p) - center);
    float size = mix(0.07, 0.17, seed.y * seed.y);
    float core = smoothstep(size, 0.0, d);
    float twinkle = 0.75 + 0.25 * sin(time * (1.0 + 3.0 * seed.z) + seed.y * 40.0);
    vec3 tint = mix(vec3(0.72, 0.82, 1.0), vec3(1.0, 0.86, 0.7), seed.z);
    return tint * core * core * twinkle * (0.35 + 1.3 * seed.y);
}
