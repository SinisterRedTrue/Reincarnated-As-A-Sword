// Writes a screen-space UV offset (rg) into the distortion buffer; the post pass refracts the scene by it.
// Strength = vParam.
#include intelligent_evolution:vfx_common

uniform mat4 ModelViewMat;

out vec4 fragColor;

void main() {
    ie_depth_test();
    float across = ie_across();
    float falloff = 1.0 - smoothstep(0.2, 1.0, across);
    vec3 viewNormal = mat3(ModelViewMat) * normalize(vNormal);
    vec2 dir = viewNormal.xy;
    float len = length(dir);
    dir = len > 0.001 ? dir / len : vec2(0.0, 1.0);
    float n = ie_noise(vec2(vUv.x * 6.0 - vTime * 4.0, vUv.y * 4.0 + vSeed));
    vec2 offset = dir * vParam * 0.025 * falloff * (0.6 + 0.4 * n) * vColor.a * (1.0 - ie_fog());
    fragColor = vec4(offset, 0.0, 0.0);
}
