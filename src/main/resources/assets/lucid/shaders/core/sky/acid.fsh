#version 330
// All Rights Reserved © Epik 2026

#moj_import <lucid:noise.glsl>
#moj_import <lucid:sky.glsl>

vec3 sky(vec3 dir) {
    float t = Time * 0.12;
    vec3 p = dir * 2.1;
    for (int i = 1; i < 6; i++) {
        float k = float(i);
        p += vec3(sin(p.y * 1.3 * k * 0.6 + t + k), cos(p.z * 1.1 * k * 0.6 - t * 0.8 + k * 2.0),
            sin(p.x * 1.2 * k * 0.6 + t * 0.6 + k * 3.0)) * (0.75 / k * 1.6);
    }
    float flow = sin(p.x + p.y * 0.7) + cos(p.z - p.x * 0.6);
    float lines = 0.5 + 0.5 * sin(flow * 7.0 + t * 4.0);
    float blend = 0.5 + 0.5 * sin(flow * 1.7 + dot(dir, vec3(1.0, 1.4, 0.6)) + t);
    vec3 color = mix(ColorA.rgb, ColorB.rgb, smoothstep(0.1, 0.9, blend));
    color *= 0.18 + 0.72 * smoothstep(0.05, 0.95, lines);
    color += mix(ColorB.rgb, vec3(1.0), 0.5) * pow(lines, 14.0) * 0.4;
    float ink = smoothstep(0.55, 0.1, abs(p.y * 0.5 + flow * 0.35));
    color = mix(color, color * color * 0.3, ink * 0.75);
    return color + stars(dir) * ink * 0.6;
}
