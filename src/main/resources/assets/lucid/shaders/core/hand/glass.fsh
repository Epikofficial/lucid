#version 330
// All Rights Reserved © Epik 2026

#moj_import <lucid:noise.glsl>
#moj_import <lucid:hand.glsl>

vec3 shade(Surface s) {
    float ripple = valueNoise3(s.pos * 9.0 + Time * 0.25) - 0.5;
    vec2 bend = s.normal.xy * 0.045 + ripple * 0.012 + s.normal.xy * s.rim * 0.05;
    bend *= Scale;
    vec3 back = vec3(0.0);
    for (int i = 0; i < 8; i++) {
        float a = float(i) * 2.399963;
        vec2 blur = vec2(cos(a), sin(a)) * sqrt(float(i) + 0.5) * 0.0011;
        back.r += scene(s.uv - bend * 0.86 + blur).r;
        back.g += scene(s.uv - bend + blur).g;
        back.b += scene(s.uv - bend * 1.14 + blur).b;
    }
    back /= 8.0;
    float fresnel = pow(1.0 - clamp(dot(s.normal, s.view), 0.0, 1.0), 2.5);
    vec3 tint = mix(ColorA.rgb, ColorB.rgb, clamp(0.5 + s.normal.y * 0.5 + ripple * 0.6, 0.0, 1.0));
    vec3 light = normalize(vec3(-0.45, 0.75, 0.5));
    float shine = pow(max(dot(reflect(-s.view, s.normal), light), 0.0), 28.0);
    float streak = smoothstep(0.93, 1.0, sin((s.pos.x + s.pos.y) * 7.0 - Time * 0.9));
    vec3 color = back * mix(vec3(1.0), tint, 0.28) + tint * 0.06;
    color += tint * (fresnel * 0.4 + s.rim * 0.6);
    color += (s.luma - 0.4) * 0.12;
    return color + vec3(shine * 0.7 + streak * 0.13);
}
