#version 150

// Spatial-shatter rift shader driven by space_shatter.png + space_shatter_mask.png:
// Pass 0 (EnergyPass = 0, normal alpha): fracture walls, cracks, shards & opaque parallax abyss.
// Pass 1 (EnergyPass = 1, additive):     crimson vein pulse, cyan edge shimmer, shockwaves & seal flash.

uniform sampler2D Sampler0; // space_shatter.png (512x512 RGBA)
uniform sampler2D Sampler1; // space_shatter_mask.png (R=interiorAbyss, G=radialDist, B=cyanEdge, A=crimsonVein)

uniform vec4 PortalParams;  // x=localTime, y=stage1U, z=stage2U, w=healU
uniform float PortalSeed;
uniform float EnergyPass;
uniform vec2 PortalView;    // bounded local eye slope for interior parallax
uniform vec2 CutProgress;   // x=shock1U, y=shock2U

in vec2 portalUV;           // [-1.5, +1.5] so shockwaves expand past [-1, +1] artwork bounds

out vec4 fragColor;

float line(float d, float width) {
    return exp(-abs(d) / max(width, 0.0001));
}

void main() {
    vec2 p = portalUV;
    float t = PortalParams.x;
    float stage1U = PortalParams.y;
    float stage2U = PortalParams.z;
    float healU = PortalParams.w;
    float alive = smoothstep(0.0, 0.04, stage1U) * (1.0 - smoothstep(0.92, 1.48, healU));
    if (alive <= 0.001) {
        fragColor = vec4(0.0);
        return;
    }

    float aa = max(max(fwidth(p.x), fwidth(p.y)) * 0.55, 0.0025);
    float rad = length(p);

    // 3-stage opening/closing stretch: punch slit -> full tear -> zipper seal
    float healPinch = smoothstep(0.0, 0.88, healU);
    float healHeight = smoothstep(0.32, 0.98, healU);
    float xStretch = max(0.025, (0.44 + 0.56 * stage2U) * (1.0 - healPinch * 0.96));
    float yStretch = max(0.06, (0.80 + 0.20 * stage2U) * (1.0 - healHeight * 0.92));

    vec2 stretched = vec2(p.x / xStretch, p.y / yStretch);
    vec2 uv = vec2(stretched.x * 0.5 + 0.5, 0.5 - stretched.y * 0.5);
    float inBounds = step(0.002, uv.x) * step(uv.x, 0.998) * step(0.002, uv.y) * step(uv.y, 0.998);

    vec4 tex = texture(Sampler0, clamp(uv, 0.0, 1.0)) * inBounds;
    vec4 mask = texture(Sampler1, clamp(uv, 0.0, 1.0)) * inBounds;

    float interiorMask = mask.r;
    float radialDist = mask.g;
    float cyanEdgeMask = mask.b;
    float crimsonMask = mask.a;

    float growFront = clamp(stage1U * 0.82 + stage2U * 0.30, 0.0, 1.15) * (1.0 - smoothstep(0.24, 0.96, healU));
    float reveal = smoothstep(radialDist - 0.14, radialDist + 0.03, growFront);
    reveal = max(reveal, interiorMask * smoothstep(0.0, 0.15, stage1U) * (1.0 - smoothstep(0.75, 0.96, healU)));

    // Pass 0: base artwork & opaque parallax abyss
    if (EnergyPass < 0.5) {
        vec3 baseCol = tex.rgb;

        if (interiorMask > 0.5) {
            vec2 parallaxUv = clamp(uv + vec2(PortalView.x, -PortalView.y) * 0.022, 0.0, 1.0);
            vec4 innerTex = texture(Sampler0, parallaxUv);
            vec4 innerMask = texture(Sampler1, parallaxUv);
            float validInner = innerMask.r;
            vec3 parallaxAbyss = mix(vec3(0.012, 0.004, 0.008), innerTex.rgb, validInner);
            baseCol = mix(baseCol, parallaxAbyss, interiorMask);
        }

        float outAlpha = max(tex.a, interiorMask * 0.996) * reveal * alive;
        fragColor = vec4(baseCol, outAlpha);
        return;
    }

    // Pass 1: additive energy highlights, shockwaves & seal flash
    float veinWave = 0.65 + 0.45 * sin(t * 7.5 + p.y * 9.0 + PortalSeed);
    vec3 crimsonGlow = vec3(1.00, 0.08, 0.16) * crimsonMask * interiorMask * veinWave * (0.45 + 0.55 * stage2U) * reveal;

    float scanWave = pow(max(0.0, 0.5 + 0.5 * sin(p.y * 10.0 - t * 8.5 + p.x * 4.0)), 4.0);
    float edgeBoost = cyanEdgeMask * (0.14 + 0.34 * scanWave) * reveal;
    vec3 cyanGlow = mix(vec3(0.28, 0.88, 1.00), vec3(0.92, 1.00, 1.00), scanWave) * edgeBoost;

    float shockLight = 0.0;
    float s1 = CutProgress.x;
    if (s1 > 0.001 && s1 < 0.999) {
        float inv1 = 1.0 - s1;
        float sr1 = 0.08 + (1.0 - inv1 * inv1 * inv1) * 1.18;
        float sw1 = 0.028 + s1 * 0.052;
        shockLight += line(rad - sr1, sw1) * pow(inv1, 1.40) * 0.78;
    }
    float s2 = CutProgress.y;
    if (s2 > 0.001 && s2 < 0.999) {
        float inv2 = 1.0 - s2;
        float sr2 = 0.12 + (1.0 - inv2 * inv2 * inv2) * 1.38;
        float sw2 = 0.034 + s2 * 0.060;
        shockLight += line(rad - sr2, sw2) * pow(inv2, 1.35) * 0.86;
    }
    vec3 shockCol = mix(vec3(0.32, 0.86, 1.00), vec3(0.96, 1.00, 1.00), 0.55) * shockLight;

    float hd = (healU - 0.84) * 10.0;
    float healFlash = exp(-(hd * hd)) * step(0.01, healU)
                    * (line(p.x, 0.006 + aa) * smoothstep(0.92, 0.0, abs(p.y)) * 2.2
                     + exp(-dot(p, p) * 48.0) * 1.4);
    vec3 sealCol = vec3(0.72, 0.96, 1.00) * healFlash;

    float edgeFade = 1.0 - smoothstep(1.30, 1.49, max(abs(p.x), abs(p.y)));
    fragColor = vec4((crimsonGlow + cyanGlow + shockCol + sealCol) * edgeFade, alive * edgeFade);
}
