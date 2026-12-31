#version 330
// All Rights Reserved © Epik 2026

#moj_import <lucid:noise.glsl>
#moj_import <lucid:hand.glsl>

vec3 shade(Surface s) {
    float t = Time * 0.16;
    vec3 p = s.pos * 3.6 + vec3(0.0, -t, 0.0);
    vec3 a = vec3(fbm3(p + t, 4), fbm3(p + vec3(5.2, 1.3, 2.8), 4), fbm3(p + vec3(1.7, 9.2, 4.1) - t, 4)) - 0.47;
    vec3 b = vec3(fbm3(p + a * 3.4 + 8.3, 4), fbm3(p + a * 3.4 + 2.8 - t, 4), 0.47) - 0.47;
    float f = fbm3(p + b * 3.8, 5);
    float veins = pow(1.0 - abs(f * 2.0 - 0.95), 9.0);
    vec3 color = mix(vec3(0.02), ColorB.rgb * 0.75, smoothstep(0.25, 0.75, f));
    color = mix(color, ColorA.rgb, clamp(length(b) * 2.3 - 0.12, 0.0, 1.0) * 0.8);
    color += mix(ColorA.rgb, vec3(1.0), 0.45) * veins * 0.32;
    color *= 0.62 + 0.7 * s.luma;
    float light = 0.75 + 0.35 * dot(s.normal, normalize(vec3(-0.4, 0.8, 0.5)));
    return color * light + ColorA.rgb * s.rim * 0.5;
}
