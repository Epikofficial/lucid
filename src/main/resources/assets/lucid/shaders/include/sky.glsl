#version 330
// All Rights Reserved © Epik 2026

layout(std140) uniform LucidSky {
    vec4 ColorA;
    vec4 ColorB;
    vec4 Horizon;
    vec4 Params;
};

#define Time Params.x
#define Brightness Params.y
#define StarAmount Params.z
#define HorizonAmount Params.w

in vec3 skyRay;
out vec4 fragColor;

vec3 sky(vec3 dir);

vec3 stars(vec3 dir) {
    return (starLayer(dir, 90.0, 0.05, Time) * 1.4
        + starLayer(dir.zxy, 170.0, 0.06, Time) * 0.8
        + starLayer(dir.yzx, 280.0, 0.07, Time) * 0.45) * StarAmount;
}

void main() {
    vec3 dir = normalize(skyRay);
    vec3 color = max(sky(dir), 0.0) * Brightness;
    color = color / (1.0 + max(max(color.r, max(color.g, color.b)) - 0.8, 0.0));
    float haze = HorizonAmount * smoothstep(0.16, -0.06, dir.y);
    color = mix(color, Horizon.rgb, haze * haze);
    color += (hash12(gl_FragCoord.xy) - 0.5) / 255.0;
    fragColor = vec4(color, 1.0);
}
