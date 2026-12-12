#version 150
in vec3 Position; in vec2 UV0; in vec4 Color; in vec3 Normal;
uniform mat4 ModelViewMat; uniform mat4 ProjMat; uniform sampler2D Sampler1;
uniform float TimeSec; uniform float BlackCrack; uniform float ShatterAmount;
uniform vec4 AnimExtra; uniform vec3 CamAxis;
out vec2 vUv; out vec4 vMeta; out vec3 vViewPos; out vec3 vViewNormal;

float easeOutCubic(float x) { float i = 1.0 - clamp(x, 0.0, 1.0); return 1.0 - i * i * i; }
vec3 rotAxis(vec3 v, vec3 a, float rad) { float c = cos(rad), s = sin(rad); return v * c + cross(a, v) * s + a * (dot(a, v) * (1.0 - c)); }

vec3 computeLateral(vec3 d, float seed01, vec3 ca) {
    vec3 p = d - ca * dot(d, ca);
    float plen = length(p);
    if (plen > 0.12) return p / plen;
    vec3 u1 = normalize(cross(abs(ca.y) < 0.9 ? vec3(0, 1, 0) : vec3(1, 0, 0), ca));
    float ang = seed01 * 6.28318530718;
    return normalize(u1 * cos(ang) + cross(ca, u1) * sin(ang));
}

void main() {
    int pid = int(floor(Color.b * 255.0 + 0.5));
    vec4 r0 = texelFetch(Sampler1, ivec2(pid, 0), 0), r1 = texelFetch(Sampler1, ivec2(pid, 1), 0);
    vec4 r2 = texelFetch(Sampler1, ivec2(pid, 2), 0), r3 = texelFetch(Sampler1, ivec2(pid, 3), 0);
    float pieceType = r3.x, seed01 = r3.z, surfaceKind = Color.g, splashAccel = AnimExtra.x, diveLin = AnimExtra.y;
    bool shattered = AnimExtra.z > 0.5;
    vec3 pos = Position, nrm = Normal;

    if (pieceType > 1.5) {
        if (!shattered || ShatterAmount <= 0.001) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; }
        float sc = max(0.05, easeOutCubic(clamp(ShatterAmount / 0.14, 0.0, 1.0)) * (1.0 + 0.055 * sin(TimeSec * 7.8) + diveLin * diveLin * 0.24));
        float rx = radians(TimeSec * 22.0), ry = radians(TimeSec * 36.0);
        pos = rotAxis(rotAxis(pos * sc, vec3(1, 0, 0), rx), vec3(0, 1, 0), ry);
        nrm = rotAxis(rotAxis(nrm, vec3(1, 0, 0), rx), vec3(0, 1, 0), ry);
    } else if (pieceType > 0.5) {
        if (!shattered) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; }
        bool isCore = r3.y > 0.5;
        float axisDot = dot(r1.xyz, CamAxis);
        float localU = ShatterAmount - ((1.0 - abs(axisDot)) * 0.12 + r1.w * 0.10);
        if (localU <= 0.0) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; }
        float expand = (easeOutCubic(min(1.0, localU * 1.05)) * 1.45 + localU * 0.72 + splashAccel * (isCore ? 0.65 : 1.85)) * r0.w * (isCore ? 0.34 : 1.05);
        vec3 tr = r1.xyz * expand;
        if (!isCore && axisDot > 0.38) {
            float cw = axisDot * (1.25 * easeOutCubic(min(1.0, localU * 1.2)) + splashAccel * 1.6);
            if (cw > 0.001) tr += computeLateral(r1.xyz, seed01, CamAxis) * cw;
        }
        float spinDeg = pow(localU, 0.90) * r2.w * 1.3 + splashAccel * r2.w * 4.0;
        if (abs(spinDeg) > 0.001) { float rad = radians(spinDeg); pos = r0.xyz + rotAxis(pos - r0.xyz, r2.xyz, rad); nrm = rotAxis(nrm, r2.xyz, rad); }
        pos += tr;
    } else {
        if (surfaceKind > 0.5 && ShatterAmount <= 0.0 && BlackCrack <= 0.02) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; }
        float tier = r3.y, axisDot = dot(r1.xyz, CamAxis);
        float localU = max(0.0, ShatterAmount - ((1.0 - abs(axisDot)) * 0.16 + r1.w * 0.08));
        vec3 tr = vec3(0.0); float spinDeg = 0.0;
        if (localU > 0.0) {
            float boost = tier < 0.5 ? 1.24 : (tier < 1.5 ? 0.96 : 0.72);
            float expand = (easeOutCubic(min(1.0, localU * 1.15)) * 2.15 + localU * 1.15 + splashAccel * 2.8) * r0.w * boost;
            tr = r1.xyz * expand;
            float peel = max(0.0, axisDot) * (expand * 0.78 + splashAccel * 3.2);
            if (peel > 0.001) tr += computeLateral(r1.xyz, seed01, CamAxis) * peel;
            spinDeg = pow(localU, 0.88) * r2.w * 1.25 + splashAccel * r2.w * 4.5;
        } else if (BlackCrack > 0.02) {
            tr = r1.xyz * (BlackCrack * BlackCrack * (tier < 0.5 ? 0.068 : 0.036) + sin(TimeSec * 72.0 + seed01 * 20.0) * BlackCrack * 0.012);
        }
        if (abs(spinDeg) > 0.001) { float rad = radians(spinDeg); pos = r0.xyz + rotAxis(pos - r0.xyz, r2.xyz, rad); nrm = rotAxis(nrm, r2.xyz, rad); }
        pos += tr;
    }
    vec4 viewPos = ModelViewMat * vec4(pos, 1.0);
    gl_Position = ProjMat * viewPos;
    vUv = UV0; vMeta = vec4(Color.r, surfaceKind, seed01, Color.a); vViewPos = viewPos.xyz; vViewNormal = normalize(mat3(ModelViewMat) * nrm);
}
