#include intelligent_evolution:vfx_common

out vec4 fragColor;

void main() {
    ie_depth_test();
    float grain = ie_fbm(vUv * vec2(5.0, 7.0) + vSeed * 0.073);
    vec3 surface = vColor.rgb * (0.32 + grain * 0.56) * mix(0.55, 1.0, vLight);
    surface += vColor.rgb * ie_fresnel(3.0) * 0.5;

    // Branches meet at the edges of each facet, including along the cap. Split from the belt outward.
    float across = vUv.y;
    float zag = 1.0 - abs(fract(across * 2.5) * 2.0 - 1.0);
    float primary = abs(vUv.x - 0.49 - 0.11 * zag);
    float fork = abs(vUv.x - 0.51 + 0.47 * (across - 0.25));
    fork = mix(1.0, fork, step(0.25, across) * step(across, 0.91));
    float width = max(fwidth(primary), 0.008);
    float seam = 1.0 - smoothstep(width * 0.4, width * 1.4, min(primary, fork));
    float propagation = smoothstep(abs(across - 0.42), abs(across - 0.42) + 0.22, vParam);
    vec3 light = mix(vColor.rgb, vec3(1.0, 0.97, 0.88), 0.65);
    vec3 color = surface + light * seam * propagation * (0.5 + vEmission * 0.8);
    fragColor = vec4(mix(color, FogColor.rgb, ie_fog()), vColor.a);
}
