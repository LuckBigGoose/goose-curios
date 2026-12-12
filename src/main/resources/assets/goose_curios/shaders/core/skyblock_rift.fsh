#version 150
uniform sampler2D Sampler0; uniform sampler2D Sampler1;
uniform vec4 PortalParams; uniform float PortalSeed; uniform float EnergyPass; uniform vec2 PortalView; uniform vec2 CutProgress;
in vec2 portalUV;
out vec4 fragColor;

float line(float d, float w) { return exp(-abs(d) / max(w, 0.0001)); }
float shockWave(float rad, float s, float r0, float rAmp, float w0, float wSlope, float p, float gain) {
    if (s <= 0.001 || s >= 0.999) return 0.0;
    float inv = 1.0 - s;
    return line(rad - (r0 + (1.0 - inv * inv * inv) * rAmp), w0 + s * wSlope) * pow(inv, p) * gain;
}

void main() {
    vec2 p = portalUV;
    float t = PortalParams.x, s1U = PortalParams.y, s2U = PortalParams.z, healU = PortalParams.w;
    float alive = smoothstep(0.0, 0.04, s1U) * (1.0 - smoothstep(0.92, 1.48, healU));
    if (alive <= 0.001) { fragColor = vec4(0.0); return; }

    float aa = max(max(fwidth(p.x), fwidth(p.y)) * 0.55, 0.0025), rad = length(p);
    float xSt = max(0.025, (0.44 + 0.56 * s2U) * (1.0 - smoothstep(0.0, 0.88, healU) * 0.96));
    float ySt = max(0.06, (0.80 + 0.20 * s2U) * (1.0 - smoothstep(0.32, 0.98, healU) * 0.92));
    vec2 uv = vec2((p.x / xSt) * 0.5 + 0.5, 0.5 - (p.y / ySt) * 0.5);
    float inB = step(0.002, uv.x) * step(uv.x, 0.998) * step(0.002, uv.y) * step(uv.y, 0.998);
    vec4 tex = texture(Sampler0, clamp(uv, 0.0, 1.0)) * inB, mask = texture(Sampler1, clamp(uv, 0.0, 1.0)) * inB;
    float innerM = mask.r, radD = mask.g, cyanM = mask.b, crimM = mask.a;
    float grow = clamp(s1U * 0.82 + s2U * 0.30, 0.0, 1.15) * (1.0 - smoothstep(0.24, 0.96, healU));
    float reveal = max(smoothstep(radD - 0.14, radD + 0.03, grow), innerM * smoothstep(0.0, 0.15, s1U) * (1.0 - smoothstep(0.75, 0.96, healU)));

    if (EnergyPass < 0.5) {
        vec3 col = tex.rgb;
        if (innerM > 0.5) {
            vec2 puv = clamp(uv + vec2(PortalView.x, -PortalView.y) * 0.022, 0.0, 1.0);
            col = mix(col, mix(vec3(0.012, 0.004, 0.008), texture(Sampler0, puv).rgb, texture(Sampler1, puv).r), innerM);
        }
        fragColor = vec4(col, max(tex.a, innerM * 0.996) * reveal * alive);
        return;
    }

    vec3 crimsonGlow = vec3(1.00, 0.08, 0.16) * crimM * innerM * (0.65 + 0.45 * sin(t * 7.5 + p.y * 9.0 + PortalSeed)) * (0.45 + 0.55 * s2U) * reveal;
    float scan = pow(max(0.0, 0.5 + 0.5 * sin(p.y * 10.0 - t * 8.5 + p.x * 4.0)), 4.0);
    vec3 cyanGlow = mix(vec3(0.28, 0.88, 1.00), vec3(0.92, 1.00, 1.00), scan) * cyanM * (0.14 + 0.34 * scan) * reveal;
    float sL = shockWave(rad, CutProgress.x, 0.08, 1.18, 0.028, 0.052, 1.40, 0.78) + shockWave(rad, CutProgress.y, 0.12, 1.38, 0.034, 0.060, 1.35, 0.86);
    float hd = (healU - 0.84) * 10.0;
    vec3 sealCol = vec3(0.72, 0.96, 1.00) * exp(-(hd * hd)) * step(0.01, healU) * (line(p.x, 0.006 + aa) * smoothstep(0.92, 0.0, abs(p.y)) * 2.2 + exp(-dot(p, p) * 48.0) * 1.4);
    float edgeFade = 1.0 - smoothstep(1.30, 1.49, max(abs(p.x), abs(p.y)));
    fragColor = vec4((crimsonGlow + cyanGlow + mix(vec3(0.32, 0.86, 1.00), vec3(0.96, 1.00, 1.00), 0.55) * sL + sealCol) * edgeFade, alive * edgeFade);
}
