#version 150
uniform sampler2D Sampler0; uniform vec4 ColorModulator;
uniform float TimeSec; uniform float CrackProgress; uniform float BlackCrack; uniform float ShatterAmount; uniform vec3 ImpactDir;
in vec2 vUv; in vec4 vMeta; in vec3 vViewPos; in vec3 vViewNormal;
out vec4 fragColor;

float hash21(vec2 p) { p = fract(p * vec2(123.34, 456.21)); p += dot(p, p + 45.32); return fract(p.x * p.y); }
float noise2(vec2 p) {
    vec2 i = floor(p), f = fract(p), u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash21(i), hash21(i + vec2(1, 0)), u.x), mix(hash21(i + vec2(0, 1)), hash21(i + vec2(1, 1)), u.x), u.y);
}
float fbm2(vec2 p) { return 0.55 * noise2(p) + 0.30 * noise2(p * 2.07 + vec2(11.3, 7.1)) + 0.15 * noise2(p * 4.21 + vec2(5.7, 17.9)); }

void main() {
    vec3 N = normalize(vViewNormal), V = normalize(-vViewPos), L = normalize(vec3(-0.36, 0.48, 0.80));
    float NdotL = max(dot(N, L), 0.0), NdotV = max(dot(N, V), 0.0);
    float faultEdge = vMeta.r, surfaceKind = vMeta.g, plateSeed = vMeta.b;
    vec2 seedOff = vec2(plateSeed * 13.7, plateSeed * 7.3);
    vec3 outColor;

    if (surfaceKind < 0.25) {
        vec4 tex = texture(Sampler0, vUv);
        vec3 lit = tex.rgb * (0.26 + 0.88 * pow(NdotL, 0.86)) * mix(vec3(0.16, 0.34, 0.68), vec3(1.0, 0.99, 0.97), NdotL);
        lit += vec3(0.76, 0.95, 1.0) * (pow(max(dot(N, normalize(L + V)), 0.0), 28.0) * smoothstep(0.82, 0.98, tex.a) * 0.42);
        float fr = pow(1.0 - NdotV, 3.0);
        lit += mix(vec3(0.24, 0.74, 1.0), vec3(0.84, 0.97, 1.0), fr) * fr * mix(0.62, 0.18, ShatterAmount);

        if (CrackProgress > 0.005) {
            if (ShatterAmount > 0.001) {
                float vein = 0.0;
                if (ShatterAmount < 0.35) {
                    float r1 = 1.0 - abs(noise2((vec2(vUv.x * 16.0, vUv.y * 8.0) + seedOff) * 2.2) * 2.0 - 1.0);
                    vein = pow(clamp(r1, 0.0, 1.0), 10.0) * mix(0.28, 0.0, ShatterAmount / 0.35) * 0.18;
                }
                lit = mix(lit, vec3(0.92, 0.24, 0.03), smoothstep(0.82, 0.96, faultEdge) * 0.32 + vein);
                lit = mix(lit, vec3(1.0, 0.58, 0.14), smoothstep(0.91, 0.995, faultEdge) * mix(0.88, 0.58, ShatterAmount));
            } else {
                vec3 impN = normalize(ImpactDir);
                float impD = clamp((1.0 - dot(N, impN)) * 0.5, 0.0, 1.0), exitD = clamp((1.0 - dot(N, -impN)) * 0.5, 0.0, 1.0);
                float waveR = CrackProgress * 1.38, exitRev = smoothstep(0.20, 0.36, CrackProgress);
                float cw = max(smoothstep(impD - 0.10, impD + 0.10, waveR), smoothstep(exitD - 0.12, exitD + 0.12, max(0.0, (CrackProgress - 0.22) * 1.25)) * exitRev);
                if (cw > 0.001 || impD < 0.15) {
                    float sr = (impD - waveR * 0.86) * 16.0, shockRing = exp(-(sr * sr)) * (1.0 - smoothstep(0.82, 1.0, CrackProgress));
                    vec2 sp = vec2(vUv.x * 16.0, vUv.y * 8.0) + seedOff;
                    float warp = fbm2(sp * 1.15 + vec2(TimeSec * 0.08, -TimeSec * 0.06));
                    float microVein = pow(clamp(1.0 - abs(fbm2(sp * 2.2 + vec2(warp * 1.5)) * 2.0 - 1.0), 0.0, 1.0), 10.0) * 1.05
                                    + pow(clamp(1.0 - abs(noise2(sp * 4.6 - vec2(warp * 1.2)) * 2.0 - 1.0), 0.0, 1.0), 13.0) * 0.72;
                    float sGlow = smoothstep(0.84, 0.97, faultEdge + warp * 0.03) * cw, sSharp = smoothstep(0.92, 0.995, faultEdge + warp * 0.02) * cw;
                    float cHot = max(exp(-impD * 48.0), exp(-exitD * 44.0) * exitRev) * (0.55 + 0.45 * CrackProgress);
                    vec3 magma = vec3(1.0, 0.46, 0.06);
                    lit *= 1.0 - smoothstep(0.74, 0.92, faultEdge + warp * 0.03) * cw * 0.48;
                    lit = mix(lit, vec3(0.92, 0.18, 0.02), clamp(sGlow * 0.65 + clamp(microVein * cw * 0.48 + shockRing * 0.45, 0.0, 0.85) * 0.55, 0.0, 0.88));
                    lit = mix(lit, magma, clamp(sSharp * 0.92 + cHot * 0.78 + shockRing * 0.35, 0.0, 0.95));
                    lit = mix(lit, vec3(1.0, 0.82, 0.40), clamp(pow(sSharp, 2.5) * 0.65 + pow(cHot, 2.4) * 0.85, 0.0, 0.92));
                    if (BlackCrack > 0.005) {
                        lit = mix(lit, vec3(0.025, 0.008, 0.008), smoothstep(0.84 - BlackCrack * 0.04, 0.93 - BlackCrack * 0.03, faultEdge + warp * 0.02) * BlackCrack * 0.95);
                        lit = mix(lit, magma, smoothstep(0.94, 0.995, faultEdge + warp * 0.015) * BlackCrack * 0.92);
                    }
                }
            }
        }
        outColor = lit;
    } else if (surfaceKind > 0.92) {
        float depth = clamp(vUv.y, 0.0, 1.0), band = floor(depth * 5.0 + noise2(vec2(vUv.x * 11.0, depth * 10.0) + seedOff) * 0.85) / 5.0;
        vec3 rock = mix(mix(vec3(0.30, 0.32, 0.36), vec3(0.18, 0.18, 0.21), smoothstep(0.0, 0.42, band)), vec3(0.10, 0.08, 0.09), smoothstep(0.42, 0.85, band));
        outColor = rock * (0.28 + 0.76 * pow(max(NdotL, 0.06), 0.90)) + vec3(0.86, 0.92, 0.98) * (pow(1.0 - depth, 12.0) * 0.38) + vec3(0.98, 0.26, 0.04) * (pow(depth, 3.8) * 1.15);
    } else if (surfaceKind > 0.75) {
        vec2 mp = vUv * 5.5 + seedOff;
        float crk = clamp(pow(clamp(1.0 - abs(fbm2(mp) * 2.0 - 1.0), 0.0, 1.0), 7.5) * 1.25 + pow(clamp(1.0 - abs(noise2(mp * 2.1 + vec2(3.7, 5.1)) * 2.0 - 1.0), 0.0, 1.0), 10.5) * 0.70, 0.0, 1.0);
        float eHot = clamp((0.10 - min(min(vUv.x, 1.0 - vUv.x), min(vUv.y, 1.0 - vUv.y))) / 0.10, 0.0, 1.0), hp = 0.90 + 0.14 * sin(TimeSec * 5.2 + plateSeed * 14.0);
        outColor = vec3(0.15, 0.045, 0.04) * (0.28 + 0.76 * pow(max(NdotL, 0.05), 0.90)) + (vec3(0.96, 0.16, 0.02) * (crk * 1.35 + eHot * 0.72) + vec3(1.0, 0.48, 0.07) * (crk * crk * 0.95)) * hp;
    } else {
        float grain = noise2(vUv * 7.0 + seedOff + vec2(TimeSec * 0.25, 0.0)), pulse = 0.94 + 0.10 * sin(TimeSec * 7.5 + plateSeed * 12.56);
        outColor = mix(vec3(1.0, 0.80, 0.34), vec3(1.0, 0.97, 0.86), 0.62 + 0.38 * grain) * pulse * (0.82 + 0.30 * NdotL) + vec3(1.0, 0.88, 0.48) * (pow(1.0 - NdotV, 2.0) * 0.85);
    }
    fragColor = vec4(outColor, vMeta.a) * ColorModulator;
}
