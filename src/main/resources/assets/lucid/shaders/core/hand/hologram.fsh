#version 330
// All Rights Reserved © Epik 2026

#moj_import <lucid:noise.glsl>
#moj_import <lucid:hand.glsl>

vec3 shade(Surface s) {
    float rows = float(textureSize(HandSampler, 0).y);
    float beat = floor(Time * 7.0);
    float slice = floor(s.uv.y * 34.0);
    float tear = step(0.93, hash12(vec2(slice, beat))) * (hash12(vec2(beat, slice)) - 0.5) * 0.035 * Scale;
    vec2 uv = s.uv + vec2(tear, 0.0);
    float split = 0.0022 * Scale + abs(tear) * 0.3;
    float left = dot(texture(HandSampler, uv - vec2(split, 0.0)).rgb, vec3(0.333));
    float right = dot(texture(HandSampler, uv + vec2(split, 0.0)).rgb, vec3(0.333));
    float lines = 0.62 + 0.38 * sin(s.uv.y * rows * 1.2566 - Time * 5.0);
    float sweep = pow(1.0 - fract(s.uv.y * 1.4 + Time * 0.28), 7.0);
    float fresnel = pow(1.0 - clamp(dot(s.normal, s.view), 0.0, 1.0), 2.0);
    float flicker = 0.93 + 0.07 * hash11(floor(Time * 18.0));
    vec3 color = scene(s.uv + vec2(tear, 0.0)) * 0.42;
    color += (ColorA.rgb * left + ColorB.rgb * right) * 0.75 * lines;
    color += ColorA.rgb * (0.08 + sweep * 0.32);
    color += mix(ColorA.rgb, ColorB.rgb, s.uv.y) * (fresnel * 0.35 + s.rim * 0.95);
    return color * flicker;
}
