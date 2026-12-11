#version 150

uniform sampler2D DiffuseSampler;

uniform float Blur;
uniform float FallOff;
uniform float Saturation;
in vec2 texCoord;

out vec4 fragColor;

vec3 applySaturation(vec3 c, float sat) {
    float gray = dot(c, vec3(0.3, 0.59, 0.11));
    return mix(vec3(gray), c, sat);
}

void main()
{
    if (Blur <= 0.001) {
        vec3 base = texture(DiffuseSampler, texCoord).rgb;
        fragColor = vec4(applySaturation(base, Saturation), 1.0);
        return;
    }

    vec2 destCoord = texCoord;
    vec2 delta = destCoord - 0.5;
    float dist = length(delta);
    if (dist < 1e-5) {
        vec3 base = texture(DiffuseSampler, destCoord).rgb;
        fragColor = vec4(applySaturation(base, Saturation), 1.0);
        return;
    }

    vec2 direction = delta / dist;
    vec2 velocity = direction * Blur * pow(dist, FallOff);

    // Interleaved Gradient Noise (IGN) dithering + shared RGB channel radial integration:
    // R integrates [0, 1], G integrates [0, 2], B integrates [0, 4].
    // Sharing .rgb on [0, 1] and .gb on [1, 2] reduces 36 texture fetches to 12 fetches (3x fewer)
    // while preserving the exact continuous radial chromatic integral.
    const int STEPS = 12;
    const int BAND_STEPS = STEPS / 3;
    const float INV_BAND = 1.0 / 4.0;
    float ign = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));

    vec3 acc01 = vec3(0.0);
    vec2 acc12 = vec2(0.0);
    float acc24 = 0.0;
    for (int i = 0; i < BAND_STEPS; i++) {
        float t = (float(i) + ign) * INV_BAND;
        acc01 += texture(DiffuseSampler, clamp(destCoord - velocity * t, 0.001, 0.999)).rgb;
        acc12 += texture(DiffuseSampler, clamp(destCoord - velocity * (1.0 + t), 0.001, 0.999)).gb;
        acc24 += texture(DiffuseSampler, clamp(destCoord - velocity * (2.0 + 2.0 * t), 0.001, 0.999)).b;
    }

    vec3 blurred = vec3(
        acc01.r * INV_BAND,
        (acc01.g + acc12.x) * (INV_BAND * 0.5),
        (acc01.b + acc12.y + 2.0 * acc24) * (INV_BAND * 0.25)
    );
    fragColor = vec4(applySaturation(blurred, Saturation), 1.0);
}
