#version 150

in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec2 vUv;
out vec4 vMeta;
out vec3 vViewPos;
out vec3 vViewNormal;
out vec3 vLocalPos;

void main() {
    vec4 viewPos = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * viewPos;

    vUv = UV0;
    vMeta = Color;
    vViewPos = viewPos.xyz;
    vViewNormal = normalize(mat3(ModelViewMat) * Normal);
    vLocalPos = Position;
}
