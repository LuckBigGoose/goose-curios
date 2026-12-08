#version 150

uniform sampler2D DiffuseSampler;

uniform float Blur;
uniform float FallOff;
in vec2 texCoord;

out vec4 fragColor;
void main()
{
    if (Blur <= 0.001) {
        fragColor = vec4(texture(DiffuseSampler, texCoord).rgb, 1.0);
        return;
    }

    vec2 destCoord = texCoord;
    vec2 delta = destCoord - 0.5;
    float dist = length(delta);
    if (dist < 1e-5) {
        fragColor = vec4(texture(DiffuseSampler, destCoord).rgb, 1.0);
        return;
    }
    vec2 direction = delta / dist;
    vec2 velocity = direction * Blur * pow(dist, FallOff);
    float inverseSampleCount = 1.0 / 50.0;

    vec2 v1 = velocity * inverseSampleCount;
    mat3x2 increments = mat3x2(v1.x, v1.y,
    v1.x * 2.0, v1.y * 2.0,
    v1.x * 4.0, v1.y * 4.0);

    vec3 accumulator = vec3(0);
    mat3x2 offsets = mat3x2(0);

    for (int i = 0; i < 50; i++) {
        accumulator.r += texture(DiffuseSampler, clamp(destCoord + offsets[0], 0.001, 0.999)).r;
        accumulator.g += texture(DiffuseSampler, clamp(destCoord + offsets[1], 0.001, 0.999)).g;
        accumulator.b += texture(DiffuseSampler, clamp(destCoord + offsets[2], 0.001, 0.999)).b;
        offsets -= increments;
    }

    fragColor = vec4(accumulator / 50.0, 1.0);
}
