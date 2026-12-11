// NEW_ENTITY vertex format: Position(0) Color(1) UV0(2) UV1(3) UV2(4) Normal(5)
layout(location = 0) in vec3 Position;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
}
