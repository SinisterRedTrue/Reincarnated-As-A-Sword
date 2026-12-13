// Impact frame: dark posterised background, attacker and target pushed to near-white with an ink outline, ink lines
// on depth edges, speed lines along the hit direction, bright emissive pixels (slash edges, sparks) kept bright.
// 0/1 legacy ink and fire, 2 converging Resonance, 3 Severance, 4 Telekinesis, 5 Parry, 6 Crystal.
uniform sampler2D DiffuseSampler0;
uniform sampler2D DiffuseDepthSampler;
uniform sampler2D MaskSampler;
uniform sampler2D MaskDepthSampler;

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
uniform float Motion;
uniform vec3 PaletteInk;
uniform vec3 PaletteLight;
uniform vec3 PaletteAccent;
uniform float Fragmentation;

in vec2 texCoord;
out vec4 fragColor;

float linearDepth(vec2 uv) {
    float z = texture(DiffuseDepthSampler, uv).r * 2.0 - 1.0;
    float near = 0.05;
    return 2.0 * near * Far / (Far + near - z * (Far - near));
}

float mask(vec2 uv) {
    float subject = texture(MaskDepthSampler, uv).r;
    float scene = texture(DiffuseDepthSampler, uv).r;
    return texture(MaskSampler, uv).a * (1.0 - smoothstep(0.00020, 0.00065, subject - scene));
}

float hash(float x) {
    return fract(sin(x * 127.1 + Seed * 0.0137) * 43758.5453);
}

vec3 fireRamp(float g) {
    vec3 c = mix(vec3(0.0), vec3(0.42, 0.03, 0.0), smoothstep(0.0, 0.3, g));
    c = mix(c, vec3(1.0, 0.45, 0.06), smoothstep(0.3, 0.7, g));
    return mix(c, vec3(1.0, 0.93, 0.72), smoothstep(0.7, 1.0, g));
}

float stroke(float dist, float width) {
    float aa = max(fwidth(dist), 0.0007);
    return 1.0 - smoothstep(max(0.0, width - aa), width + aa, abs(dist));
}

float angularFragments(vec2 point, float reach, float density) {
    float angle = (atan(point.y, point.x) + 3.14159265) / 6.2831853 * density;
    float sector = floor(angle);
    float radius = length(point);
    float center = reach * (0.32 + 0.64 * hash(sector + 71.0));
    float drift = (1.0 - Strength) * reach * 0.28;
    float lengthMask = 1.0 - abs(radius - center - drift) / max(0.001, reach * 0.18);
    float shard = (0.12 + 0.26 * hash(sector + 23.0)) * max(0.0, lengthMask);
    return Fragmentation * stroke(fract(angle) - 0.5 + 0.16 * lengthMask, shard) * step(0.0, lengthMask)
         * step(0.24, hash(sector));
}

vec3 specialty(vec3 scene, vec2 p, vec2 aspect, vec2 dir, float m, float edge, float parallel, float radialLines) {
    float radius = length(p);
    vec2 side = vec2(-dir.y, dir.x);
    float along = dot(p, dir);
    float crosswise = dot(p, side);
    float local = 1.0 - smoothstep(0.10, 0.47, radius);
    vec3 shine = PaletteLight * Flash;
    if (Variant < 2.5) {
        // Two separate ribbons steepen into the same point. Leading edges travel inward as the frame peaks.
        float shear = 0.63 * abs(along) + 1.7 * along * along;
        float taper = 1.0 - smoothstep(0.15, 0.35, abs(along));
        float cyanLine = stroke(crosswise - shear, 0.005 + 0.008 * taper) * taper;
        float goldLine = stroke(crosswise + shear, 0.005 + 0.008 * taper) * taper;
        vec3 cold = PaletteLight * Flash;
        vec3 warm = PaletteAccent * Flash;
        vec3 c = scene * (0.47 + 0.13 * (1.0 - local)) + vec3(0.01, 0.035, 0.07);
        c = mix(c, vec3(0.15, 0.34, 0.43) * Flash, m * 0.62);
        c += cyanLine * cold + goldLine * warm;
        c += (1.0 - smoothstep(0.008, 0.037, radius)) * shine;
        return c + angularFragments(p, 0.28, 27.0) * mix(cold, warm, step(0.0, crosswise)) * 0.46;
    }
    if (Variant < 3.5) {
        float lengthMask = 1.0 - smoothstep(0.12, 0.43, abs(along));
        float blade = stroke(crosswise + 0.17 * along * along, 0.0045 * lengthMask) * lengthMask;
        vec3 inked = scene * (0.31 + 0.19 * (1.0 - Contrast));
        vec3 c = mix(inked, shine, m * 0.83);
        c = mix(c, PaletteInk + vec3(Ink * 0.4), edge * 0.62);
        c += angularFragments(p, 0.28, 22.0) * shine * (0.18 + 0.45 * local);
        return mix(c, shine, blade);
    }
    if (Variant < 4.5) {
        // Local compression and a two-pixel-scale lateral wake; the rest of the scene stays in place.
        float impulse = local * local * Motion * (0.42 + 0.58 * Strength);
        vec2 shift = (dir * along * 0.15 + side * sin(along * 72.0) * 0.006) * impulse / aspect;
        vec3 bent = texture(DiffuseSampler0, clamp(texCoord + shift, 0.0, 1.0)).rgb;
        vec3 c = mix(scene * 0.55, bent * vec3(0.54, 0.71, 0.91), local);
        float line = mix(parallel, radialLines, Radial * 0.7);
        c += vec3(0.43, 0.65, 0.92) * line * (0.45 + local * 0.55) * Flash;
        float compression = 1.0 - smoothstep(0.015, 0.09, length(vec2(along * 0.5, crosswise * 1.7)));
        return mix(c, shine, max(m * (0.2 + local * 0.55), compression * 0.85));
    }
    if (Variant < 5.5) {
        float angle = atan(p.y, p.x);
        float pressure = 0.071 + (1.0 - Strength) * 0.12;
        float split = stroke(radius - pressure - 0.005 * sin(angle * 13.0), 0.0018);
        split *= step(0.22, hash(floor(angle * 9.0)));
        float thin = stroke(crosswise + 0.28 * along, 0.0018) * (1.0 - smoothstep(0.04, 0.15, abs(along)));
        float notch = stroke(crosswise - 1.4 * along, 0.0012) * (1.0 - smoothstep(0.02, 0.063, abs(along)));
        vec3 c = scene * (0.85 - local * 0.54);
        c += shine * (0.75 * split + 0.88 * thin + 0.65 * notch);
        return c + angularFragments(p, 0.17, 26.0) * vec3(1.0, 0.86, 0.64) * 0.38 * Flash;
    }
    // The mask contains the stone's faceted crown. Angular cracks split its interior and fragments leave its outline.
    if (Variant < 6.5) {
        float zig = abs(fract(p.y * 19.0 + 0.1) - 0.5) * 0.028;
        float branches = max(stroke(p.x + zig - p.y * 0.38, 0.0016), stroke(p.x - zig + p.y * 0.87, 0.0011));
        vec3 c = mix(scene * (0.41 + 0.14 * (1.0 - local)), shine, m * 0.9);
        c *= 1.0 - m * branches * 0.88;
        return c + PaletteAccent * (edge * 0.28 + angularFragments(p, 0.26, 34.0) * 0.62);
    }

    float reach = 1.0 - smoothstep(0.12, 0.46, abs(along));
    float falloff = exp(-12.0 * abs(crosswise)) * reach;
    vec2 shift = dir * tanh(along * 7.0) * falloff * 0.025 * Motion / aspect;
    vec3 bent = texture(DiffuseSampler0, clamp(texCoord + shift, 0.0, 1.0)).rgb;
    vec3 base = mix(bent * (0.48 - 0.19 * local), PaletteInk + bent * 0.4, local);
    base = mix(base, shine, m * 0.63);
    base = mix(base, PaletteInk, edge * 0.42);
    if (Variant < 7.5) {
        float cleft = stroke(crosswise - 0.16 * along * abs(along), 0.003 * reach) * reach;
        float wake = stroke(crosswise + 0.025, 0.009 * reach) * reach * 0.36;
        return base + shine * cleft + PaletteAccent * (wake + parallel * 0.12 + angularFragments(p, 0.22, 23.0) * 0.4);
    }
    if (Variant < 8.5) {
        float fork = floor(along * 18.0);
        float zig = mix(hash(fork), hash(fork + 1.0), fract(along * 18.0)) * 0.091 - 0.045;
        float primary = stroke(crosswise - zig, 0.0039) * reach;
        float branch = stroke(abs(crosswise - zig) - abs(along) * 0.55, 0.0019) * falloff;
        return base + shine * primary + PaletteAccent * (branch + angularFragments(p, 0.32, 39.0) * 0.54);
    }
    if (Variant < 9.5) {
        float focus = exp(-90.0 * (crosswise * crosswise * 4.0 + along * along));
        float beam = stroke(crosswise + 0.002 * sin(along * 160.0), 0.006) * exp(-16.0 * abs(along));
        float ring = stroke(radius - (0.065 + 0.09 * (1.0 - Strength)), 0.0017);
        return base + PaletteAccent * (focus * 0.36 + ring * 0.82) + shine * beam;
    }
    if (Variant < 10.5) {
        float crossA = stroke(crosswise + along * 0.81, 0.0037) * reach;
        float crossB = stroke(crosswise - along * 0.61, 0.0037) * reach;
        float corona = stroke(radius - 0.13 - 0.05 * (1.0 - Strength), 0.0017);
        return base + shine * (crossA + corona * 0.43) + PaletteAccent * (crossB + angularFragments(p, 0.26, 36.0) * 0.58);
    }
    if (Variant < 11.5) {
        float drift = 0.14 * sin(along * 6.0) * reach;
        float outer = stroke(crosswise - drift - 0.05, 0.009) * reach;
        float inner = stroke(crosswise - drift + 0.052, 0.003) * reach;
        return base + PaletteAccent * (outer + angularFragments(p, 0.24, 28.0) * 0.54) + shine * inner;
    }
    float angle = atan(p.y, p.x);
    float ringA = stroke(radius - 0.18 - (1.0 - Strength) * 0.11, 0.0035) * step(0.22, fract(angle * 3.8197));
    float ringB = stroke(radius - 0.253, 0.002) * step(0.36, fract(angle * 7.6394));
    return base + shine * (ringA + angularFragments(p, 0.35, 40.0) * 0.46) + PaletteAccent * ringB;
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

    vec3 effect = Variant > 1.5 ? specialty(scene, p, aspect, dir, m, edge, parallel, focus)
            : Variant > 0.5 ? mix(fireRamp(g), mix(PaletteInk, PaletteLight, g), 0.44)
                : mix(PaletteInk * 0.65, PaletteLight, g) + PaletteAccent * angularFragments(p, 0.32, 18.0) * 0.34;
    effect += PaletteLight * emissive * 0.22;
    fragColor = vec4(mix(scene, clamp(effect, 0.0, 1.0), clamp(Strength, 0.0, 1.0)), 1.0);
}
