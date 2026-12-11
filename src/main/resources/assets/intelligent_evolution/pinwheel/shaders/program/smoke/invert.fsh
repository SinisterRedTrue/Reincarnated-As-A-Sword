uniform sampler2D DiffuseSampler0;
uniform float Strength;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec3 color = texture(DiffuseSampler0, texCoord).rgb;
    fragColor = vec4(mix(color, vec3(1.0) - color, Strength), 1.0);
}
