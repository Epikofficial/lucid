#version 330
// All Rights Reserved © Epik 2026

#moj_import <lucid:noise.glsl>
#moj_import <lucid:hand.glsl>

vec3 shade(Surface s) {
    vec3 dir = normalize(vec3(-s.view.xy * 1.5 / Scale + s.normal.xy * 0.12, -1.0));
    float drift = Time * 0.05;
    vec3 p = dir * 3.4 + vec3(drift, drift * 0.4, 0.0);
    vec3 warp = vec3(fbm3(p, 4), fbm3(p + 11.0, 4), fbm3(p + 23.0, 4)) - 0.47;
    float gas = fbm3(p + warp * 2.6, 5);
    float wisps = fbm3(p * 1.9 - warp * 3.0 + 5.0, 5);
    vec3 color = vec3(0.012, 0.012, 0.035);
    color += ColorA.rgb * smoothstep(0.28, 0.78, gas) * 0.8;
    color += ColorB.rgb * smoothstep(0.38, 0.8, wisps) * 0.95;
    for (int i = 0; i < 3; i++) {
        float layer = float(i);
        vec3 d = normalize(dir + vec3(drift * (0.5 - 0.12 * layer), layer * 0.37, 0.0));
        color += starLayer(d, 34.0 + 24.0 * layer, 0.2, Time * 1.5) * (1.2 - 0.25 * layer);
    }
    color *= 0.8 + 0.45 * s.luma;
    float fresnel = pow(1.0 - clamp(dot(s.normal, s.view), 0.0, 1.0), 3.0);
    vec3 rim = mix(ColorA.rgb, ColorB.rgb, 0.5 + 0.5 * sin(Time + s.pos.y * 6.0));
    return color + rim * (s.rim * 0.75 + fresnel * 0.3);
}
