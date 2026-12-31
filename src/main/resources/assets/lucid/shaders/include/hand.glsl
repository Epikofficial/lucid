#version 330
// All Rights Reserved © Epik 2026

#moj_import <minecraft:projection.glsl>
#moj_import <lucid:hand_depth.glsl>

layout(std140) uniform LucidHand {
    vec4 ColorA;
    vec4 ColorB;
    vec4 Params;
    vec4 Edge;
};

#define Time Params.x
#define Fill Params.y
#define Glow Edge.x
#define OutlineWidth Edge.y

#ifdef THIRD_PERSON
layout(std140) uniform LucidPlayers {
    mat4 ViewToWorld;
    vec4 PlayerCount;
    vec4 Players[32];
};

#define Scale 0.35
#else
#define Scale 1.0
#endif

uniform sampler2D SceneSampler;
uniform sampler2D HandSampler;
uniform sampler2D HandGlowSampler;

in vec2 texCoord;
out vec4 fragColor;

struct Surface {
    vec2 uv;
    vec3 pos;
    vec3 normal;
    vec3 view;
    vec3 base;
    float luma;
    float rim;
};

vec3 shade(Surface s);

vec3 scene(vec2 uv) {
    return texture(SceneSampler, clamp(uv, 0.001, 0.999)).rgb;
}

vec3 viewPos(vec2 uv, float depth, mat4 unproject) {
    vec4 p = unproject * vec4(vec3(uv, depth) * 2.0 - 1.0, 1.0);
    return p.xyz / p.w;
}

vec3 slope(vec3 center, float da, float db, vec2 uv, vec2 offset, mat4 unproject) {
    bool useA = db >= 1.0 || da < 1.0 && abs(da - center.z) < abs(db - center.z);
    float depth = useA ? da : db;
    vec2 at = useA ? uv + offset : uv - offset;
    vec3 origin = viewPos(uv, center.z, unproject);
    vec3 delta = viewPos(at, depth, unproject) - origin;
    return useA ? delta : -delta;
}

vec3 surfaceNormal(vec2 uv, float depth, mat4 unproject) {
    vec2 px = 1.0 / vec2(textureSize(HandDepthSampler, 0));
    vec2 x = vec2(px.x, 0.0);
    vec2 y = vec2(0.0, px.y);
    vec3 center = vec3(uv, depth);
    vec3 dx = slope(center, handDepth(uv + x), handDepth(uv - x), uv, x, unproject);
    vec3 dy = slope(center, handDepth(uv + y), handDepth(uv - y), uv, y, unproject);
    vec3 n = cross(dx, dy);
    float len = length(n);
    return len > 0.0 ? n / len : vec3(0.0, 0.0, 1.0);
}

vec3 edgeColor(vec2 uv) {
    return mix(ColorA.rgb, ColorB.rgb, 0.5 + 0.5 * sin((uv.x - uv.y) * 7.0 + Time * 1.6));
}

#ifdef THIRD_PERSON
vec3 bodyPos(vec3 pos) {
    vec3 world = mat3(ViewToWorld) * pos;
    vec3 nearest = world;
    float best = 1.0e9;
    for (int i = 0; i < int(PlayerCount.x); i++) {
        vec3 offset = world - Players[i].xyz;
        float d = dot(offset, offset);
        if (d < best) {
            best = d;
            nearest = offset + Players[i].w;
        }
    }
    return nearest;
}
#endif

float outline(vec2 uv) {
    vec2 px = OutlineWidth / vec2(textureSize(HandDepthSampler, 0));
    float hits = 0.0;
    for (int i = 0; i < 16; i++) {
        float a = float(i) * 0.39269908;
        hits += step(handDepth(uv + vec2(cos(a), sin(a)) * px), 0.999999);
    }
    return smoothstep(0.0, 5.0, hits);
}

void main() {
    float depth = handDepth(texCoord);
    float soft = texture(HandGlowSampler, texCoord).r;
    vec3 base = depth >= 1.0 ? texture(SceneSampler, texCoord).rgb : texture(HandSampler, texCoord).rgb;

    if (depth >= 1.0) {
        vec3 tint = edgeColor(texCoord);
        vec3 color = base + tint * pow(soft, 1.4) * Glow * 1.7;
        if (OutlineWidth > 0.0) {
            color = mix(color, mix(tint, vec3(1.0), 0.2), outline(texCoord));
        }
        fragColor = vec4(color, 1.0);
        return;
    }

    mat4 unproject = inverse(ProjMat);
    Surface s;
    s.uv = texCoord;
    s.pos = viewPos(texCoord, depth, unproject);
    s.view = normalize(-s.pos);
    s.normal = surfaceNormal(texCoord, depth, unproject);
    s.base = base;
    s.luma = dot(base, vec3(0.299, 0.587, 0.114));
    s.rim = pow(clamp((1.0 - soft) * 1.9, 0.0, 1.0), 2.2);
#ifdef THIRD_PERSON
    s.rim *= min(1.0, 5.0 / length(s.pos));
    s.pos = bodyPos(s.pos);
#endif
    fragColor = vec4(mix(base, clamp(shade(s), 0.0, 1.0), Fill), 1.0);
}
