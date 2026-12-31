#version 330
// All Rights Reserved © Epik 2026

#moj_import <lucid:noise.glsl>
#moj_import <lucid:sky.glsl>

float curtain(vec2 p, float drift) {
    vec2 warp = vec2(valueNoise2(p * 0.55 + drift), valueNoise2(p * 0.55 - drift + 31.0)) - 0.5;
    p += warp * 2.6;
    float wave = p.y + 0.7 * sin(p.x * 0.8 + drift * 2.0) + 0.3 * sin(p.x * 2.1 - drift * 3.0);
    float fold = abs(fract(wave * 0.32) - 0.5) * 2.0;
    float band = exp(-fold * fold * 42.0);
    float rays = 0.45 + 0.55 * valueNoise2(vec2(p.x * 7.0, drift * 5.0));
    float patches = smoothstep(0.3, 0.7, valueNoise2(p * 0.35 + drift * 0.6 + 7.0));
    return band * rays * patches;
}

vec3 sky(vec3 dir) {
    float up = max(dir.y, 0.0);
    vec3 color = mix(ColorA.rgb * 0.05 + vec3(0.004, 0.010, 0.022), vec3(0.003, 0.005, 0.016), sqrt(up));
    float shade = 0.0;

    if (dir.y > 0.015) {
        vec3 glow = vec3(0.0);
        float drift = Time * 0.05;
        float jitter = hash12(gl_FragCoord.xy);
        for (int i = 0; i < 36; i++) {
            float t = (float(i) + jitter) / 36.0;
            float height = 1.0 + t * 0.85;
            vec2 p = dir.xz / (dir.y + 0.12) * height * 1.7;
            float density = curtain(p, drift);
            float fade = smoothstep(0.0, 0.07, t) * exp(-t * 3.0);
            vec3 tint = mix(ColorA.rgb, ColorB.rgb, smoothstep(0.08, 0.7, t));
            glow += tint * density * fade;
            shade += density * fade;
        }
        float mask = smoothstep(0.015, 0.22, dir.y);
        color += glow * 0.34 * mask;
        shade *= mask;
    }

    return color + stars(dir) * exp(-shade * 0.35);
}
