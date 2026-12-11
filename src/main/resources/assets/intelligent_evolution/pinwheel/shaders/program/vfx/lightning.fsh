// Additive. Sharp white core, soft tinted glow falling off across the bolt, fast flicker.
#include intelligent_evolution:vfx_common

out vec4 fragColor;

void main() {
    ie_depth_test();
    float across = ie_across();
    float core = 1.0 - smoothstep(0.0, 0.2, across);
    float glow = exp(-across * across * 5.0) * 0.55;
    float flick = 0.7 + 0.3 * ie_hash(vec2(floor(vTime * 40.0), vSeed));
    float intensity = (core + glow) * flick * vColor.a * (1.0 - ie_fog());
    if (intensity < 0.003) discard;
    vec3 col = mix(vColor.rgb, vec3(1.0), core) * max(vEmission, 0.05);
    fragColor = vec4(col, clamp(intensity, 0.0, 1.0));
}
