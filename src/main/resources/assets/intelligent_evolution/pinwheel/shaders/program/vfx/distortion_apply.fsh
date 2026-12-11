// Post pass: offsets the scene lookup by the accumulated distortion buffer.
uniform sampler2D DiffuseSampler0;
uniform sampler2D DistortionSampler;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 offset = texture(DistortionSampler, texCoord).rg;
    vec2 uv = clamp(texCoord + offset, vec2(0.001), vec2(0.999));
    fragColor = vec4(texture(DiffuseSampler0, uv).rgb, 1.0);
}
