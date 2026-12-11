// Preview of the impact-frame idea: dark posterised monochrome background, silhouette pushed to white
// with a thin edge. The real impact frame shader (Phase 8) builds on this.
uniform sampler2D DiffuseSampler0;
uniform sampler2D MaskSampler;

in vec2 texCoord;
out vec4 fragColor;

float maskAt(vec2 uv) {
    return texture(MaskSampler, uv).a;
}

void main() {
    vec3 color = texture(DiffuseSampler0, texCoord).rgb;
    float luma = dot(color, vec3(0.299, 0.587, 0.114));
    float poster = floor(luma * 4.0) / 4.0;
    vec3 background = vec3(poster * 0.35);

    vec2 texel = 1.0 / vec2(textureSize(MaskSampler, 0));
    float m = maskAt(texCoord);
    float edge = 0.0;
    edge += abs(m - maskAt(texCoord + vec2(texel.x * 2.0, 0.0)));
    edge += abs(m - maskAt(texCoord - vec2(texel.x * 2.0, 0.0)));
    edge += abs(m - maskAt(texCoord + vec2(0.0, texel.y * 2.0)));
    edge += abs(m - maskAt(texCoord - vec2(0.0, texel.y * 2.0)));
    edge = clamp(edge, 0.0, 1.0);

    vec3 result = mix(background, vec3(0.95), m);
    result = mix(result, vec3(0.05), edge);
    fragColor = vec4(result, 1.0);
}
