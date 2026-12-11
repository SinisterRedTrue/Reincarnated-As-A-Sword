// Translucent ground mark. vParam selects the shape: 0 soft disc, 1 ring, 2 scorch.
#include intelligent_evolution:vfx_common

out vec4 fragColor;

void main() {
    ie_depth_test();
    vec2 c = vUv * 2.0 - 1.0;
    float r = length(c);
    if (r > 1.0) discard;
    int shape = int(vParam + 0.5);
    float a;
    float glow = 0.0;
    vec3 glowColor = vColor.rgb;
    if (shape == 1) {
        float ring = 1.0 - smoothstep(0.0, 0.12, abs(r - 0.85));
        a = ring + (1.0 - r) * 0.15;
        glow = ring;
    } else if (shape == 2) {
        float n = ie_fbm(c * 2.5 + vSeed * 0.21);
        a = 1.0 - smoothstep(0.35, 1.0, r + (n - 0.5) * 0.6);
        glow = a * (1.0 - smoothstep(0.0, 0.5, r)) * n;
        glowColor = vec3(1.0, 0.55, 0.25);
    } else {
        a = pow(1.0 - r, 2.0);
    }
    a *= vColor.a;
    if (a < 0.004) discard;
    vec3 col = vColor.rgb * mix(0.35, 1.0, vLight) + glowColor * glow * vEmission;
    col = mix(col, FogColor.rgb, ie_fog());
    fragColor = vec4(col, clamp(a, 0.0, 1.0));
}
