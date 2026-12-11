// Shared inputs and helpers for the VFX materials. Vertex packing: see VfxRenderContext.java.
in vec4 vColor;
in vec2 vUv;
in float vEmission;
in float vParam;
in float vSeed;
in float vLight;
in float vTime;
in vec3 vNormal;
in vec3 vPos;
in float vDist;

// Depth of solid geometry, copied before translucent blocks (see VfxManager); effects test against it.
// Bound by name on each program (not a numbered SamplerN slot: vanilla render states reset those).
uniform sampler2D SolidDepth;

uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;

float ie_hash(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float ie_noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(ie_hash(i), ie_hash(i + vec2(1.0, 0.0)), u.x),
               mix(ie_hash(i + vec2(0.0, 1.0)), ie_hash(i + vec2(1.0, 1.0)), u.x), u.y);
}

float ie_fbm(vec2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 4; i++) {
        v += a * ie_noise(p);
        p = p * 2.03 + vec2(17.1, 9.2);
        a *= 0.5;
    }
    return v;
}

// 0 = clear, 1 = fully fogged. No fog when the game supplies none.
float ie_fog() {
    if (FogEnd <= FogStart) return 0.0;
    return smoothstep(FogStart, FogEnd, vDist);
}

// Distance from the centre line across the shape: 0 on the centre line, 1 at the edges.
float ie_across() {
    return abs(vUv.y * 2.0 - 1.0);
}

float ie_fresnel(float power) {
    vec3 n = normalize(vNormal);
    vec3 v = normalize(-vPos);
    return pow(1.0 - abs(dot(n, v)), power);
}

// Discards fragments behind solid blocks/entities. Water and glass are not in this depth, so effects show through.
void ie_depth_test() {
    float solid = texture(SolidDepth, gl_FragCoord.xy / vec2(textureSize(SolidDepth, 0))).r;
    if (gl_FragCoord.z > solid + 0.000002) discard;
}
