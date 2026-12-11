// Sprite sheet frame tinted by the vertex colour. Glowing sprites use emission, others take the world light.
#include intelligent_evolution:vfx_common

uniform sampler2D Sampler0;

out vec4 fragColor;

void main() {
    ie_depth_test();
    vec4 tex = texture(Sampler0, vUv);
    float a = tex.a * vColor.a;
    float fog = ie_fog();
    if (a < 0.004) discard;
    float lit = vEmission > 0.0 ? vEmission : mix(0.3, 1.0, vLight);
    vec3 col = tex.rgb * vColor.rgb * lit;
    if (vEmission > 0.0) {
        a *= 1.0 - fog;
    } else {
        col = mix(col, FogColor.rgb, fog);
    }
    fragColor = vec4(col, clamp(a, 0.0, 1.0));
}
