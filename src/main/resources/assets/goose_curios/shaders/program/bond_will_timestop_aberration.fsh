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

    // Interleaved Gradient Noise (IGN) dithering: 12 stratified taps (~36 fetches)
    // closely reproduce the smooth 50-tap radial chromatic aberration integral at 4.2x lower GPU cost.
    const int STEPS = 12;
    const float INV_STEPS = 1.0 / 12.0;
    float ign = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));

    vec3 accumulator = vec3(0.0);
    for (int i = 0; i < STEPS; i++) {
        float t = (float(i) + ign) * INV_STEPS;
        vec2 offR = velocity * t;
        vec2 offG = offR * 2.0;
        vec2 offB = offR * 4.0;
        accumulator.r += texture(DiffuseSampler, clamp(destCoord - offR, 0.001, 0.999)).r;
        accumulator.g += texture(DiffuseSampler, clamp(destCoord - offG, 0.001, 0.999)).g;
        accumulator.b += texture(DiffuseSampler, clamp(destCoord - offB, 0.001, 0.999)).b;
    }

    vec3 blurred = accumulator * INV_STEPS;
    fragColor = vec4(applySaturation(blurred, Saturation), 1.0);
}
