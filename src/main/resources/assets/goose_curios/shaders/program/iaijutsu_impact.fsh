#version 150

uniform sampler2D DiffuseSampler;
uniform float ChromaticIntensity;
uniform float StrainIntensity;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    float ca = clamp(ChromaticIntensity, 0.0, 1.2);
    float strain = clamp(StrainIntensity, 0.0, 1.0);

    if (ca <= 0.001 && strain <= 0.001) {
        vec4 passthrough = texture(DiffuseSampler, texCoord);
        passthrough.a = 1.0;
        fragColor = passthrough;
        return;
    }

    vec2 center = vec2(0.5, 0.5);
    vec2 delta = texCoord - center;
    float dist = length(delta);

    vec3 color;
    if (ca > 0.001) {
        // 中心准星区域保持锐利清晰，向外缘自然递进径向 RGB 色散，绝不产生黑白墨帧或糊屏杂色
        vec2 radialOffset = delta * (0.42 + 0.88 * dist) * (ca * 0.016);
        float r = texture(DiffuseSampler, clamp(texCoord + radialOffset, 0.001, 0.999)).r;
        float g = texture(DiffuseSampler, texCoord).g;
        float b = texture(DiffuseSampler, clamp(texCoord - radialOffset, 0.001, 0.999)).b;
        color = vec3(r, g, b);
    } else {
        color = texture(DiffuseSampler, texCoord).rgb;
    }

    if (strain > 0.001) {
        float edgeMask = smoothstep(0.30, 0.88, dist);
        vec3 crimson = vec3(0.58, 0.05, 0.10);
        color = mix(color, color * 0.55 + crimson * 0.34, strain * edgeMask * 0.72);
    }

    fragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
}
