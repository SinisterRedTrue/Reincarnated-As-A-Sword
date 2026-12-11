// Impact frame: dark posterised background, attacker and target pushed to near-white with an ink outline, ink lines
// on depth edges, speed lines along the hit direction, bright emissive pixels (slash edges, sparks) kept bright.
// Variant 0 = monochrome, 1 = fire (black → red → orange → pale yellow ramp).
uniform sampler2D DiffuseSampler0;
uniform sampler2D DiffuseDepthSampler;
uniform sampler2D MaskSampler;

uniform float Strength;   // 0..1 blend from the normal frame
uniform float Variant;
uniform float Flash;      // silhouette brightness (mid-grey with reduced flashing)
uniform float Ink;        // outline / line darkness
uniform float Contrast;   // 1 = full, lower lifts the background (reduced flashing)
uniform vec2 HitPos;      // screen uv of the hit
uniform vec2 HitDir;      // screen-space hit direction (aspect corrected, unit)
uniform float Radial;     // 0 = lines along HitDir, 1 = focus lines converging on the hit (hit goes into the screen)
uniform float Seed;
uniform float Far;

in vec2 texCoord;
out vec4 fragColor;

float linearDepth(vec2 uv) {
    float z = texture(DiffuseDepthSampler, uv).r * 2.0 - 1.0;
    float near = 0.05;
    return 2.0 * near * Far / (Far + near - z * (Far - near));
}

float mask(vec2 uv) {
    return texture(MaskSampler, uv).a;
}

float hash(float x) {
    return fract(sin(x * 127.1 + Seed * 0.0137) * 43758.5453);
}

vec3 fireRamp(float g) {
    vec3 c = mix(vec3(0.0), vec3(0.42, 0.03, 0.0), smoothstep(0.0, 0.3, g));
    c = mix(c, vec3(1.0, 0.45, 0.06), smoothstep(0.3, 0.7, g));
    return mix(c, vec3(1.0, 0.93, 0.72), smoothstep(0.7, 1.0, g));
}

void main() {
    vec3 scene = texture(DiffuseSampler0, texCoord).rgb;
    vec2 texel = 1.0 / vec2(textureSize(DiffuseSampler0, 0));
    float luma = dot(scene, vec3(0.299, 0.587, 0.114));

    // Silhouette mask and its outline.
    float m = mask(texCoord);
    float edge = 0.0;
    edge += abs(m - mask(texCoord + vec2(texel.x * 2.0, 0.0)));
    edge += abs(m - mask(texCoord - vec2(texel.x * 2.0, 0.0)));
    edge += abs(m - mask(texCoord + vec2(0.0, texel.y * 2.0)));
    edge += abs(m - mask(texCoord - vec2(0.0, texel.y * 2.0)));
    edge = clamp(edge, 0.0, 1.0);

    // Ink on depth discontinuities in the background (relative to distance, so far edges are not all black).
    float d = linearDepth(texCoord);
    float dd = 0.0;
    dd += abs(linearDepth(texCoord + vec2(texel.x * 1.5, 0.0)) - d);
    dd += abs(linearDepth(texCoord - vec2(texel.x * 1.5, 0.0)) - d);
    dd += abs(linearDepth(texCoord + vec2(0.0, texel.y * 1.5)) - d);
    dd += abs(linearDepth(texCoord - vec2(0.0, texel.y * 1.5)) - d);
    float depthInk = smoothstep(0.06, 0.2, dd / max(d, 0.05)) * (1.0 - m);

    // Background: posterised, pushed dark.
    float poster = floor(luma * 4.0 + 0.5) / 4.0;
    float g = mix(0.24, poster * 0.34, Contrast);

    // Speed lines: parallel to a sideways hit, or focus lines converging on a hit that goes into the screen.
    vec2 aspect = vec2(texel.y / texel.x, 1.0);
    vec2 p = (texCoord - HitPos) * aspect;
    float r = length(p);
    vec2 dir = normalize(HitDir + vec2(1.0e-5));
    float across = dot(p, vec2(-dir.y, dir.x));
    float along = dot(p, dir);
    float lane = floor(across * 110.0);
    float h = hash(lane);
    float width = 0.12 + 0.25 * hash(lane + 31.0);
    float line = 1.0 - smoothstep(0.0, width, abs(fract(across * 110.0) - 0.5));
    float span = smoothstep(-0.9, -0.2, along - h * 0.6) * (1.0 - smoothstep(0.2, 0.9, along + h * 0.4));
    float parallel = line * step(0.78, h) * span * smoothstep(0.06, 0.3, r);

    float a = (atan(p.y, p.x) / 6.2831853 + 0.5) * 220.0;
    float rl = floor(a);
    float rh = hash(rl + 517.0);
    float rw = 0.1 + 0.3 * hash(rl + 911.0);
    float spoke = 1.0 - smoothstep(0.0, rw, abs(fract(a) - 0.5));
    float inner = 0.12 + 0.22 * hash(rl + 77.0);
    float focus = spoke * step(0.7, rh) * smoothstep(inner, inner + 0.12, r);

    float lines = mix(parallel, focus, Radial) * (1.0 - m);
    g = mix(g, Flash * 0.85, lines);

    // Emissive pixels (slash cores, sparks) stay bright. By luminance (a blue sky has a bright blue channel but is
    // not emissive) and never the sky itself (far plane).
    float sky = step(0.99999, texture(DiffuseDepthSampler, texCoord).r);
    float emissive = smoothstep(0.9, 1.0, luma) * (1.0 - sky) * (1.0 - m);
    g = mix(g, Flash, emissive);

    // Silhouettes and ink.
    g = mix(g, Flash, m);
    g = mix(g, Ink, max(edge, depthInk * 0.85));

    vec3 effect = Variant > 0.5 ? fireRamp(g) : vec3(g);
    fragColor = vec4(mix(scene, effect, clamp(Strength, 0.0, 1.0)), 1.0);
}
