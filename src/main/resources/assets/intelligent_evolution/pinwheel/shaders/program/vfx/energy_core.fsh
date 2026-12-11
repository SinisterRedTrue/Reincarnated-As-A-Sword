// Additive. Bright white-hot centre line, tinted body with flowing noise, fresnel rim.
#include intelligent_evolution:vfx_common

out vec4 fragColor;

void main() {
    ie_depth_test();
    float across = ie_across();
    float core = pow(1.0 - across, 7.0);
    float body = pow(1.0 - across, 1.8);
    float flow = ie_fbm(vec2(vUv.x * 5.0 - vTime * 3.0, vUv.y * 3.0 + vSeed * 0.071));
    float rim = ie_fresnel(2.0);
    float intensity = (core * 1.5 + body * (0.25 + 0.75 * flow) + rim * 0.35 * body) * vColor.a;
    intensity *= 1.0 - ie_fog();
    if (intensity < 0.003) discard;
    vec3 col = mix(vColor.rgb, vec3(1.0), clamp(core * 0.9, 0.0, 1.0)) * max(vEmission, 0.05);
    fragColor = vec4(col, clamp(intensity, 0.0, 1.0));
}
