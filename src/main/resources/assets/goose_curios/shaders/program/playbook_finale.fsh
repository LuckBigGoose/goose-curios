#version 150

uniform sampler2D DiffuseSampler;
uniform vec2 Center;
uniform float Aspect;
uniform float ShockwaveRadius;
uniform float DistortionPower;
uniform float ChromaticAmount;
uniform float ZoomBlur;
uniform float VignetteAmount;
uniform vec3 RingTint;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    float ca = clamp(ChromaticAmount, 0.0, 0.06);
    float distPow = clamp(DistortionPower, -0.04, 0.04);
    float zoom = clamp(ZoomBlur, -0.08, 0.08);
    float vigAmt = clamp(VignetteAmount, 0.0, 1.0);

    if (ca <= 0.0004 && abs(distPow) <= 0.0004 && abs(zoom) <= 0.0004 && vigAmt <= 0.0004) {
        fragColor = vec4(texture(DiffuseSampler, texCoord).rgb, 1.0);
        return;
    }

    float aspect = max(Aspect, 0.25);
    vec2 diff = texCoord - Center;
    vec2 aspectDiff = vec2(diff.x * aspect, diff.y);
    float dist = length(aspectDiff);

    float wave = 0.0;
    float ringGlow = 0.0;
    if (ShockwaveRadius > 0.01 && abs(distPow) > 0.0004) {
        float d = dist - ShockwaveRadius;
        float w1 = exp(-(d * d) / (0.036 * 0.036));
        float w2 = exp(-((d + 0.040) * (d + 0.040)) / (0.046 * 0.046)) * 0.42;
        wave = w1 + w2;
        ringGlow = (w1 * 0.85 + w2 * 0.32) * clamp(abs(distPow) * 28.0, 0.0, 0.55);
    }

    vec2 dir = dist > 0.0001 ? normalize(aspectDiff) : vec2(0.0);
    vec2 uvOffset = vec2(dir.x / aspect, dir.y) * wave * distPow;
    vec2 baseUV = clamp(texCoord + uvOffset, 0.001, 0.999);

    vec3 col = texture(DiffuseSampler, baseUV).rgb;

    if (abs(zoom) > 0.0004) {
        vec3 acc = col;
        float weightSum = 1.0;
        for (int i = 1; i <= 4; i++) {
            float k = float(i) / 4.0;
            vec2 suv = clamp(Center + (baseUV - Center) * (1.0 - zoom * 0.16 * k), 0.001, 0.999);
            float w = 1.0 - k * 0.55;
            acc += texture(DiffuseSampler, suv).rgb * w;
            weightSum += w;
        }
        col = acc / weightSum;
    }

    if (ca > 0.0004) {
        vec2 caDelta = baseUV - vec2(0.5);
        float edgeScale = 0.35 + 0.95 * length(caDelta);
        vec2 caShift = caDelta * edgeScale * ca * (1.0 + wave * 1.9);
        float r = texture(DiffuseSampler, clamp(baseUV + caShift, 0.001, 0.999)).r;
        float b = texture(DiffuseSampler, clamp(baseUV - caShift, 0.001, 0.999)).b;
        col.r = mix(col.r, r, 0.82);
        col.b = mix(col.b, b, 0.82);
    }

    if (ringGlow > 0.001) {
        vec3 crestCol = mix(RingTint, vec3(0.86, 0.96, 1.0), 0.32);
        col += crestCol * ringGlow * 0.44;
    }

    if (vigAmt > 0.001) {
        float edge = smoothstep(0.36, 1.08, length(texCoord - vec2(0.5)) * 1.42);
        col *= (1.0 - edge * vigAmt * 0.34);
        col += RingTint * edge * vigAmt * 0.11;
    }

    fragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
}
