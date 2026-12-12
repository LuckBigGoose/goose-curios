#version 150

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float TimeSec;
uniform float CrackProgress;
uniform float BlackCrack;
uniform float ShatterAmount;
uniform vec3 ImpactDir;

in vec2 vUv;
in vec4 vMeta;
in vec3 vViewPos;
in vec3 vViewNormal;
in vec3 vLocalPos;

out vec4 fragColor;

float hash31(vec3 p) {
    p = fract(p * 0.1031);
    p += dot(p, p.yzx + 33.33);
    return fract((p.x + p.y) * p.z);
}

float noise3(vec3 p) {
    vec3 i = floor(p);
    vec3 f = fract(p);
    vec3 u = f * f * (3.0 - 2.0 * f);
    float n000 = hash31(i + vec3(0.0, 0.0, 0.0));
    float n100 = hash31(i + vec3(1.0, 0.0, 0.0));
    float n010 = hash31(i + vec3(0.0, 1.0, 0.0));
    float n110 = hash31(i + vec3(1.0, 1.0, 0.0));
    float n001 = hash31(i + vec3(0.0, 0.0, 1.0));
    float n101 = hash31(i + vec3(1.0, 0.0, 1.0));
    float n011 = hash31(i + vec3(0.0, 1.0, 1.0));
    float n111 = hash31(i + vec3(1.0, 1.0, 1.0));
    float nx00 = mix(n000, n100, u.x);
    float nx10 = mix(n010, n110, u.x);
    float nx01 = mix(n001, n101, u.x);
    float nx11 = mix(n011, n111, u.x);
    float nxy0 = mix(nx00, nx10, u.y);
    float nxy1 = mix(nx01, nx11, u.y);
    return mix(nxy0, nxy1, u.z);
}

float fbm3(vec3 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 4; i++) {
        v += a * noise3(p);
        p = p * 2.07 + vec3(11.3, 7.1, 5.7);
        a *= 0.5;
    }
    return v;
}

void main() {
    vec3 N = normalize(vViewNormal);
    vec3 V = normalize(-vViewPos);
    vec3 L = normalize(vec3(-0.36, 0.48, 0.80));
    float NdotL = max(dot(N, L), 0.0);
    float NdotV = max(dot(N, V), 0.0);

    // vMeta: r = plate edge proximity (0..1), g = surface kind (0=crust, 0.4=inner core, 0.85=mantle, 1.0=sidewall), b = seed, a = alpha
    float faultEdge = vMeta.r;
    float surfaceKind = vMeta.g;
    float plateSeed = vMeta.b;

    vec3 outColor;

    if (surfaceKind < 0.25) {
        // Outer crust surface
        vec4 tex = texture(Sampler0, vUv);
        vec3 albedo = tex.rgb;
        float isOcean = smoothstep(0.82, 0.98, tex.a);

        float diffuse = 0.26 + 0.88 * pow(NdotL, 0.86);
        vec3 ambientTint = mix(vec3(0.16, 0.34, 0.68), vec3(1.0, 0.99, 0.97), NdotL);
        vec3 lit = albedo * diffuse * ambientTint;

        vec3 H = normalize(L + V);
        float spec = pow(max(dot(N, H), 0.0), 28.0) * isOcean * 0.42;
        lit += vec3(0.76, 0.95, 1.0) * spec;

        float fresnel = pow(1.0 - NdotV, 3.0);
        float rimStrength = mix(0.62, 0.18, ShatterAmount);
        lit += mix(vec3(0.24, 0.74, 1.0), vec3(0.84, 0.97, 1.0), fresnel) * fresnel * rimStrength;

        if (CrackProgress > 0.005) {
            vec3 impNorm = normalize(ImpactDir);
            float impDist = clamp((1.0 - dot(N, impNorm)) * 0.5, 0.0, 1.0);
            float exitDist = clamp((1.0 - dot(N, -impNorm)) * 0.5, 0.0, 1.0);

            float waveRadius = CrackProgress * 1.38;
            float waveFront = smoothstep(impDist - 0.10, impDist + 0.10, waveRadius);
            float sr = (impDist - waveRadius * 0.86) * 16.0;
            float shockRing = exp(-(sr * sr)) * (1.0 - smoothstep(0.82, 1.0, CrackProgress));
            float exitReveal = smoothstep(0.20, 0.36, CrackProgress);
            float exitWave = smoothstep(exitDist - 0.12, exitDist + 0.12, max(0.0, (CrackProgress - 0.22) * 1.25)) * exitReveal;
            float combinedWave = max(waveFront, exitWave);

            vec3 sp = vec3(vUv.x * 16.0, vUv.y * 8.0, plateSeed * 5.0);
            float warp = fbm3(sp * 1.15 + vec3(0.0, 0.0, TimeSec * 0.10));
            float ridge1 = 1.0 - abs(fbm3(sp * 2.2 + vec3(warp * 1.5)) * 2.0 - 1.0);
            float ridge2 = 1.0 - abs(fbm3(sp * 4.6 - vec3(warp * 1.2)) * 2.0 - 1.0);
            float microVein = pow(clamp(ridge1, 0.0, 1.0), 10.0) * 1.05
                            + pow(clamp(ridge2, 0.0, 1.0), 13.0) * 0.72;

            if (ShatterAmount <= 0.001) {
                float seamGlow = smoothstep(0.84, 0.97, faultEdge + warp * 0.03) * combinedWave;
                float seamSharp = smoothstep(0.92, 0.995, faultEdge + warp * 0.02) * combinedWave;
                float entryHot = exp(-impDist * 48.0) * (0.55 + 0.45 * CrackProgress);
                float exitHot = exp(-exitDist * 44.0) * (0.55 + 0.45 * CrackProgress) * exitReveal;
                float craterHot = max(entryHot, exitHot);

                vec3 deepLavaRed = vec3(0.92, 0.18, 0.02);
                vec3 brightMagma = vec3(1.0, 0.46, 0.06);
                vec3 hotCore = vec3(1.0, 0.82, 0.40);

                float scorch = smoothstep(0.74, 0.92, faultEdge + warp * 0.03) * combinedWave;
                lit *= (1.0 - scorch * 0.48);

                float veinMix = clamp(microVein * combinedWave * 0.48 + shockRing * 0.45, 0.0, 0.85);
                lit = mix(lit, deepLavaRed, clamp(seamGlow * 0.65 + veinMix * 0.55, 0.0, 0.88));
                lit = mix(lit, brightMagma, clamp(seamSharp * 0.92 + craterHot * 0.78 + shockRing * 0.35, 0.0, 0.95));
                lit = mix(lit, hotCore, clamp(pow(seamSharp, 2.5) * 0.65 + pow(craterHot, 2.4) * 0.85, 0.0, 0.92));

                if (BlackCrack > 0.005) {
                    float blackChasm = smoothstep(0.84 - BlackCrack * 0.04, 0.93 - BlackCrack * 0.03, faultEdge + warp * 0.02) * BlackCrack;
                    float lavaEdge = smoothstep(0.94, 0.995, faultEdge + warp * 0.015) * BlackCrack;
                    lit = mix(lit, vec3(0.025, 0.008, 0.008), blackChasm * 0.95);
                    lit = mix(lit, brightMagma, lavaEdge * 0.92);
                }
            } else {
                float edgeRim = smoothstep(0.91, 0.995, faultEdge);
                float edgeGlow = smoothstep(0.82, 0.96, faultEdge);
                float veinFade = mix(0.28, 0.06, ShatterAmount);
                lit = mix(lit, vec3(0.92, 0.24, 0.03), edgeGlow * 0.32 + microVein * veinFade * 0.18);
                lit = mix(lit, vec3(1.0, 0.58, 0.14), edgeRim * mix(0.88, 0.58, ShatterAmount));
            }
        }

        outColor = lit;
    } else if (surfaceKind > 0.92) {
        // Crust basalt sidewalls
        float depth = clamp(vUv.y, 0.0, 1.0);
        float strata = fbm3(vec3(vUv.x * 11.0, depth * 10.0, plateSeed * 9.0));
        float layerBand = floor(depth * 5.0 + strata * 0.85) / 5.0;

        vec3 upperCharcoal = vec3(0.30, 0.32, 0.36);
        vec3 midBasalt = vec3(0.18, 0.18, 0.21);
        vec3 deepScorched = vec3(0.10, 0.08, 0.09);

        vec3 rock = mix(upperCharcoal, midBasalt, smoothstep(0.0, 0.42, layerBand));
        rock = mix(rock, deepScorched, smoothstep(0.42, 0.85, layerBand));

        float wallLit = 0.28 + 0.76 * pow(max(NdotL, 0.06), 0.90);
        float topRim = pow(1.0 - depth, 12.0) * 0.38;
        float botMagmaGlow = pow(depth, 3.8) * 1.15;
        outColor = rock * wallLit
                 + vec3(0.86, 0.92, 0.98) * topRim
                 + vec3(0.98, 0.26, 0.04) * botMagmaGlow;
    } else if (surfaceKind > 0.75) {
        // Volcanic mantle boulders
        vec3 mp = vec3(vUv.x * 5.5 + plateSeed * 11.0, vUv.y * 5.5 + plateSeed * 7.0, plateSeed * 9.0);
        float n1 = fbm3(mp);
        float n2 = fbm3(mp * 2.1 + vec3(3.7, 5.1, 1.9));
        float crack1 = pow(clamp(1.0 - abs(n1 * 2.0 - 1.0), 0.0, 1.0), 7.5);
        float crack2 = pow(clamp(1.0 - abs(n2 * 2.0 - 1.0), 0.0, 1.0), 10.5);
        float crk = clamp(crack1 * 1.25 + crack2 * 0.70, 0.0, 1.0);
        float edgeDist = min(min(vUv.x, 1.0 - vUv.x), min(vUv.y, 1.0 - vUv.y));
        float edgeHot = clamp((0.10 - edgeDist) / 0.10, 0.0, 1.0);

        vec3 darkVolcanic = vec3(0.15, 0.045, 0.04) * (0.28 + 0.76 * pow(max(NdotL, 0.05), 0.90));
        vec3 deepCrimsonLava = vec3(0.96, 0.16, 0.02);
        vec3 brightOrangeMagma = vec3(1.0, 0.48, 0.07);
        float heatPulse = 0.90 + 0.14 * sin(TimeSec * 5.2 + plateSeed * 14.0);
        outColor = darkVolcanic
                 + deepCrimsonLava * (crk * 1.35 + edgeHot * 0.72) * heatPulse
                 + brightOrangeMagma * (crk * crk * 0.95) * heatPulse;
    } else {
        // Solid 3D incandescent inner core & splinters
        float grain = fbm3(vec3(vUv * 7.0, plateSeed * 7.0 + TimeSec * 0.25));
        float pulse = 0.94 + 0.10 * sin(TimeSec * 7.5 + plateSeed * 12.56);
        vec3 whiteGold = vec3(1.0, 0.97, 0.86);
        vec3 warmGold = vec3(1.0, 0.80, 0.34);
        vec3 coreColor = mix(warmGold, whiteGold, 0.62 + 0.38 * grain) * pulse;
        float rim = pow(1.0 - NdotV, 2.0);
        outColor = coreColor * (0.82 + 0.30 * NdotL) + vec3(1.0, 0.88, 0.48) * rim * 0.85;
    }

    fragColor = vec4(outColor, vMeta.a) * ColorModulator;
}
