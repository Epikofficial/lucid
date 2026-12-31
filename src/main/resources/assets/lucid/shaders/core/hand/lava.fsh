#version 330
// All Rights Reserved © Epik 2026

#moj_import <lucid:noise.glsl>
#moj_import <lucid:hand.glsl>

vec2 cells(vec3 p) {
    vec3 cell = floor(p);
    vec3 f = fract(p);
    float first = 9.0;
    float second = 9.0;
    for (int x = -1; x <= 1; x++) {
        for (int y = -1; y <= 1; y++) {
            for (int z = -1; z <= 1; z++) {
                vec3 offset = vec3(x, y, z);
                vec3 seed = hash33(cell + offset);
                vec3 point = offset + 0.5 + 0.4 * sin(Time * 0.35 + seed * 6.2832) - f;
                float d = dot(point, point);
                if (d < first) {
                    second = first;
                    first = d;
                } else if (d < second) {
                    second = d;
                }
            }
        }
    }
    return sqrt(vec2(first, second));
}

vec3 shade(Surface s) {
    vec3 p = s.pos * 6.5 + vec3(0.0, -Time * 0.12, 0.0);
    p += (fbm3(p * 1.4, 4) - 0.47) * 1.3;
    vec2 cell = cells(p);
    float gap = cell.y - cell.x;
    float crack = smoothstep(0.2, 0.0, gap);
    float heat = fbm3(p * 0.7 + Time * 0.15, 4);
    float pulse = 0.8 + 0.2 * sin(Time * 1.3 + heat * 14.0);
    float light = 0.35 + 0.65 * max(dot(s.normal, normalize(vec3(-0.4, 0.8, 0.5))), 0.0);
    vec3 rock = mix(vec3(0.045, 0.032, 0.03), ColorB.rgb * 0.24, fbm3(p * 4.0, 4)) * light;
    rock *= 0.65 + 0.8 * s.luma;
    float glow = clamp(crack + smoothstep(0.5, 0.75, heat) * 0.65, 0.0, 1.0) * pulse;
    vec3 molten = mix(ColorB.rgb, ColorA.rgb, smoothstep(0.1, 0.65, glow));
    molten = mix(molten, vec3(1.0, 0.94, 0.72), smoothstep(0.72, 1.0, glow) * 0.75);
    vec3 color = mix(rock, molten * 1.2, smoothstep(0.04, 0.55, glow));
    color += ColorB.rgb * smoothstep(0.5, 0.0, gap) * 0.24;
    return color + ColorB.rgb * s.rim * 0.55;
}
