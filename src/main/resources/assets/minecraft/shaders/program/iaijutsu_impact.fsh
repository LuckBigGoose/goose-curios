#version 150

uniform sampler2D DiffuseSampler;
uniform vec2 InSize;
uniform float ChromaticIntensity;
uniform float ImpactContrast;
uniform float StrainIntensity;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    float ca = clamp(ChromaticIntensity, 0.0, 1.5);
    float impact = clamp(ImpactContrast, 0.0, 1.0);
    float strain = clamp(StrainIntensity, 0.0, 1.0);

    if (ca <= 0.001 && impact <= 0.001 && strain <= 0.001) {
        vec4 passthrough = texture(DiffuseSampler, texCoord);
        passthrough.a = 1.0;
        fragColor = passthrough;
        return;
    }

    vec2 center = vec2(0.5, 0.5);
    vec2 delta = texCoord - center;
    float dist = length(delta);
    vec2 radialOffset = delta * (ca * 0.022);

    float r = texture(DiffuseSampler, clamp(texCoord + radialOffset, 0.001, 0.999)).r;
    float g = texture(DiffuseSampler, texCoord).g;
    float b = texture(DiffuseSampler, clamp(texCoord - radialOffset, 0.001, 0.999)).b;
    vec3 color = vec3(r, g, b);

    if (impact > 0.001) {
        vec2 px = 1.0 / max(InSize, vec2(1.0));
        float lumC = dot(color, vec3(0.299, 0.587, 0.114));
        float lumR = dot(texture(DiffuseSampler, clamp(texCoord + vec2(px.x * 1.5, 0.0), 0.001, 0.999)).rgb, vec3(0.299, 0.587, 0.114));
        float lumU = dot(texture(DiffuseSampler, clamp(texCoord + vec2(0.0, px.y * 1.5), 0.001, 0.999)).rgb, vec3(0.299, 0.587, 0.114));
        float edge = clamp((abs(lumC - lumR) + abs(lumC - lumU)) * 3.6, 0.0, 1.0);
        float bw = smoothstep(0.24, 0.74, lumC) * (1.0 - edge * 0.82);
        vec3 inkTone = mix(vec3(0.06, 0.08, 0.12), vec3(1.0, 0.98, 0.92), bw);
        color = mix(color, inkTone, impact * 0.58);
    }

    if (strain > 0.001) {
        float edgeMask = smoothstep(0.28, 0.86, dist);
        vec3 crimson = vec3(0.58, 0.05, 0.10);
        color = mix(color, color * 0.52 + crimson * 0.36, strain * edgeMask * 0.78);
    }

    fragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
}
