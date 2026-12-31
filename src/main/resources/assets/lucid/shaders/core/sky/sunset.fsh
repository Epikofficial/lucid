#version 330
// All Rights Reserved © Epik 2026

#moj_import <lucid:noise.glsl>
#moj_import <lucid:sky.glsl>

const vec3 SUN = vec3(-0.9767, 0.1465, -0.1563);

float cover(vec2 p, float drift) {
    vec2 q = p + vec2(drift, drift * 0.35);
    float shape = fbm2(q + 1.6 * fbm2(q * 0.7 + 3.0, 3), 5);
    return smoothstep(0.42, 0.78, shape);
}

vec3 sky(vec3 dir) {
    float up = max(dir.y, 0.0);
    float facing = max(dot(dir, SUN), 0.0);
    vec3 low = mix(ColorA.rgb, vec3(1.0, 0.83, 0.5), 0.35 + 0.4 * pow(facing, 5.0));
    vec3 mid = mix(ColorA.rgb, ColorB.rgb, 0.55);
    vec3 high = ColorB.rgb * 0.24;
    vec3 color = mix(low, mid, smoothstep(0.0, 0.26, up));
    color = mix(color, high, smoothstep(0.14, 0.85, up));
    color *= 0.62 + 0.38 * pow(facing, 1.5);

    color += stars(dir) * smoothstep(0.35, 0.95, up) * 0.75;
    color += ColorA.rgb * (pow(facing, 9.0) * 0.35 + pow(facing, 90.0) * 0.55);
    color = mix(color, vec3(1.0, 0.95, 0.8) * 1.3, smoothstep(0.9982, 0.9988, dot(dir, SUN)));

    if (dir.y > 0.01) {
        for (int i = 0; i < 2; i++) {
            float layer = float(i);
            float height = 1.5 - layer * 0.55;
            vec2 p = dir.xz / (dir.y + 0.09) * height + layer * 37.0;
            float drift = Time * (0.025 + 0.015 * layer);
            float density = cover(p, drift);
            float toward = cover(p + SUN.xz * 0.28, drift);
            float lit = clamp(0.55 + (density - toward) * 1.5, 0.0, 1.0);
            vec3 shadow = mix(ColorB.rgb * 0.38, mid, 0.25);
            vec3 bright = mix(ColorA.rgb, vec3(1.0, 0.86, 0.68), 0.4) * (0.85 + 0.6 * pow(facing, 3.0));
            vec3 cloud = mix(shadow, bright, lit);
            cloud += ColorA.rgb * pow(facing, 12.0) * (1.0 - density) * 0.9;
            color = mix(color, cloud, density * smoothstep(0.01, 0.2, dir.y) * (0.6 + 0.25 * layer));
        }
    }

    return color;
}
