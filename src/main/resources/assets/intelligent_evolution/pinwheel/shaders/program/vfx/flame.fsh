// Additive. Noise-eroded tongue (u = 0 at the leading end, v across), colour ramp from deep ember to white heat.
#include intelligent_evolution:vfx_common

out vec4 fragColor;

void main() {
    ie_depth_test();
    float across = ie_across();
    vec2 p = vec2(vUv.x * 2.5 + vTime * 2.6, vUv.y * 2.2 + vSeed * 0.37);
    float n = ie_fbm(p * 1.4);
    float shape = (1.0 - across * across) * (1.0 - vUv.x * 0.75);
    float heat = clamp(shape * 1.35 - n * 0.85 + vParam, 0.0, 1.0);
    heat *= 1.0 - ie_fog();
    if (heat < 0.02) discard;
    vec3 ember = vColor.rgb * vec3(0.6, 0.15, 0.05);
    vec3 yellow = vec3(1.0, 0.78, 0.32);
    vec3 white = vec3(1.0, 0.95, 0.8);
    vec3 col = heat < 0.55 ? mix(ember, vColor.rgb, heat / 0.55)
             : heat < 0.85 ? mix(vColor.rgb, yellow, (heat - 0.55) / 0.3)
             : mix(yellow, white, (heat - 0.85) / 0.15);
    fragColor = vec4(col * max(vEmission, 0.05), clamp(heat * 1.1, 0.0, 1.0) * vColor.a);
}
