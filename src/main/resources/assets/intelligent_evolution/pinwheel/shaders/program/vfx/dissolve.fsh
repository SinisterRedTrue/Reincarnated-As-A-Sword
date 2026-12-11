// Translucent. Surface eaten away where noise falls below the threshold (vParam 0..1), with a glowing edge.
#include intelligent_evolution:vfx_common

out vec4 fragColor;

void main() {
    ie_depth_test();
    float n = ie_fbm(vUv * vec2(5.0, 7.0) + vec2(vSeed * 0.091, vTime * 0.15));
    if (n < vParam) discard;
    float edge = (1.0 - smoothstep(vParam, vParam + 0.07, n)) * step(0.001, vParam);
    float rim = ie_fresnel(2.5);
    float swirl = ie_fbm(vUv * vec2(3.0, 4.0) + vec2(vTime * 0.3, vSeed * 0.05));
    vec3 base = vColor.rgb * (0.6 + 0.8 * swirl) * mix(0.3, 1.0, vLight) + vec3(0.6, 0.85, 1.0) * rim * 0.55;
    vec3 glow = vec3(1.0, 0.85, 0.55) * vEmission;
    float fog = ie_fog();
    vec3 col = mix(mix(base, glow, edge), FogColor.rgb, fog);
    fragColor = vec4(col, vColor.a);
}
