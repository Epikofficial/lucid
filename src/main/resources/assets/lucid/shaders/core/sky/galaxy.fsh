#version 330
// All Rights Reserved © Epik 2026

#moj_import <lucid:noise.glsl>
#moj_import <lucid:sky.glsl>

vec3 sky(vec3 dir) {
    float drift = Time * 0.012;
    float c = cos(drift * 0.6);
    float s = sin(drift * 0.6);
    vec3 d = vec3(c * dir.x - s * dir.z, dir.y, s * dir.x + c * dir.z);
    vec3 axis = normalize(vec3(0.55, 0.62, 0.56));
    float lat = dot(d, axis);

    vec3 p = d * 2.6;
    vec3 warp = vec3(fbm3(p + drift, 4), fbm3(p + 11.3, 4), fbm3(p + 23.9 - drift, 4)) - 0.47;
    float gas = fbm3(p + warp * 2.4, 6);
    float wisps = fbm3(p * 2.2 - warp * 3.2 + 5.0, 5);
    float dust = fbm3(d * 5.5 + warp * 2.0 + 40.0, 5);

    float band = exp(-pow(lat + warp.x * 0.45, 2.0) * 9.0);
    float core = exp(-pow(lat + warp.y * 0.2, 2.0) * 46.0);
    float lane = smoothstep(0.42, 0.62, dust) * core;

    vec3 color = vec3(0.005, 0.006, 0.016);
    color += ColorA.rgb * pow(max(gas, 0.0), 2.4) * (0.35 + 2.1 * band);
    color += ColorB.rgb * pow(max(wisps, 0.0), 3.2) * (0.2 + 3.6 * band);
    color += mix(ColorB.rgb, vec3(1.0, 0.9, 0.78), 0.65) * core * (0.12 + 0.75 * gas * gas);
    color *= 1.0 - 0.72 * lane;

    vec3 points = stars(d) * (0.8 + band);
    points += starLayer(d, 380.0, 0.2, Time) * band * 0.55 * StarAmount;
    return color + points * (1.0 - 0.7 * lane);
}
