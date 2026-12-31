#version 330
// All Rights Reserved © Epik 2026

#moj_import <lucid:noise.glsl>
#moj_import <lucid:hand.glsl>

vec3 room(vec3 r) {
    float warp = fbm3(r * 2.2 + vec3(Time * 0.12, 0.0, Time * 0.07), 4) - 0.47;
    float h = r.y + warp * 0.9;
    vec3 floorTint = mix(ColorB.rgb * 0.05, ColorB.rgb * 0.75, smoothstep(-0.9, 0.0, h));
    vec3 skyTint = mix(vec3(1.0), ColorA.rgb * 0.45, smoothstep(0.0, 0.75, h));
    vec3 color = mix(floorTint, skyTint, smoothstep(-0.025, 0.025, h));
    float bands = smoothstep(0.75, 1.0, sin(h * 13.0 + r.x * 3.0));
    return color + bands * 0.22;
}

vec3 shade(Surface s) {
    float bump = 0.22;
    vec3 q = s.pos * 5.0;
    vec3 wobble = vec3(valueNoise3(q), valueNoise3(q + 7.0), valueNoise3(q + 13.0)) - 0.5;
    vec3 n = normalize(s.normal + wobble * bump);
    vec3 r = reflect(-s.view, n);
    float fresnel = pow(1.0 - clamp(dot(n, s.view), 0.0, 1.0), 4.0);
    vec3 color = room(r) * (0.72 + 0.5 * s.luma);
    vec3 mirror = scene(s.uv + r.xy * 0.22 * Scale);
    color = mix(color, mirror * 1.25, 0.22);
    color += mix(ColorA.rgb, vec3(1.0), 0.6) * fresnel * 0.55;
    return color + ColorA.rgb * s.rim * 0.25;
}
