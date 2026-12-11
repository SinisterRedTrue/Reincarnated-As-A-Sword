// Shared vertex shader for all VFX materials (NEW_ENTITY format). Positions are camera-relative world coordinates.
layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
layout(location = 3) in ivec2 UV1;
layout(location = 4) in ivec2 UV2;
layout(location = 5) in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec4 vColor;
out vec2 vUv;
out float vEmission;
out float vParam;
out float vSeed;
out float vLight;
out float vTime;
out vec3 vNormal;
out vec3 vPos;
out float vDist;

void main() {
    vec4 view = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * view;
    vColor = Color;
    vUv = UV0;
    vEmission = float(UV1.x) / 100.0;
    vParam = float(UV1.y) / 1000.0;
    vSeed = float(UV2.x % 1024);
    vLight = float(UV2.x / 1024) / 31.0;
    vTime = float(UV2.y) / 200.0; // seconds
    vNormal = Normal;
    vPos = Position;
    vDist = length(view.xyz);
}
