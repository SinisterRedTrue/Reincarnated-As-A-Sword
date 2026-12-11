// Translucent. Scrolling flow noise, streaks along the motion, edges eroded by turbulence. Lit by the world.
#include intelligent_evolution:vfx_common

out vec4 fragColor;

void main() {
    ie_depth_test();
    float across = ie_across();
    vec2 p = vec2(vUv.x * 3.5 - vTime * 2.2, vUv.y * 2.0 + vSeed * 0.113);
    float n = ie_fbm(p);
    float edge = 1.0 - smoothstep(0.35 + 0.45 * n, 1.0, across);
    float streak = ie_noise(vec2(vUv.x * 10.0 - vTime * 5.0, vUv.y * 24.0 + vSeed));
    float a = vColor.a * edge * (0.35 + 0.65 * n) * (0.65 + 0.35 * streak);
    float fog = ie_fog();
    a *= 1.0 - fog * 0.6;
    if (a < 0.004) discard;
    vec3 col = vColor.rgb * mix(0.35, 1.0, vLight) + vColor.rgb * vEmission * streak * 0.6;
    col = mix(col, FogColor.rgb, fog);
    fragColor = vec4(col, clamp(a, 0.0, 1.0));
}
