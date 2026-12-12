package com.luckgoose.goosecurios.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** 空岛入场动画静态几何数据生成器（支持按需构建并释放，供 GPU 静态 VBO/LUT 上传）。 */
public final class SkyblockIntroPlanetA1 {

    public static final float PLANET_OUTER_RADIUS = 2.58F;
    public static final float PLANET_INNER_RADIUS = 1.52F;
    public static final int PLATE_COUNT = 56, MANTLE_CHUNK_COUNT = 48, CORE_CHUNK_COUNT = 28;
    public static final int STAR_COUNT = 240, PAGE_BURST_COUNT = 36, FEATHER_COUNT = 28, DEBRIS_COUNT = 180;
    public static final int LUT_WIDTH = 136;
    public static final float IMPACT_DIR_X = 0.0F, IMPACT_DIR_Y = 0.0F, IMPACT_DIR_Z = 1.0F;

    public record Tri(float x0, float y0, float z0, float nx0, float ny0, float nz0, float u0, float v0, float f0,
                      float x1, float y1, float z1, float nx1, float ny1, float nz1, float u1, float v1, float f1,
                      float x2, float y2, float z2, float nx2, float ny2, float nz2, float u2, float v2, float f2) {}
    public record TectonicPlate(float centerX, float centerY, float centerZ, float dirX, float dirY, float dirZ,
                                float spinAxisX, float spinAxisY, float spinAxisZ, float spinSpeedDeg,
                                float speedScale, float waveDelay, float seed01, int layerTier,
                                Tri[] outerTris, Tri[] wallTris, Tri[] innerTris) {}
    public record MantleChunk(float centerX, float centerY, float centerZ, float dirX, float dirY, float dirZ,
                              float spinAxisX, float spinAxisY, float spinAxisZ, float spinSpeedDeg,
                              float speedScale, float waveDelay, float seed01, float surfaceKind, Tri[] tris) {}
    public record BurstItem(float dirX, float dirY, float dirZ, float speed, float size, float spinSpeed, float phase, float driftAmp) {}
    public record DebrisShard(float startX, float startY, float startZ, float dirX, float dirY, float dirZ, float speed, float size, float spinDeg, float brightness) {}
    public record SoftCloudPuff(float baseX, float baseY, float baseZ, float radialX, float radialY, float width, float height, float alphaScale, float rollDeg) {}
    public record Star(float x, float y, float z, float size, float r, float g, float b, float brightness, float twinklePhase) {}

    private static volatile SkyblockIntroPlanetA1 instance;

    public final TectonicPlate[] plates;
    public final MantleChunk[] innerChunks;
    public final Tri[] innerCoreSphere;
    public final BurstItem[] burstPages, gooseFeathers;
    public final DebrisShard[] debrisShards;
    public final SoftCloudPuff[] cloudPuffs;
    public final Star[] stars;

    private SkyblockIntroPlanetA1(TectonicPlate[] plates, MantleChunk[] innerChunks, Tri[] innerCoreSphere,
                                  BurstItem[] burstPages, BurstItem[] gooseFeathers, DebrisShard[] debrisShards,
                                  SoftCloudPuff[] cloudPuffs, Star[] stars) {
        this.plates = plates; this.innerChunks = innerChunks; this.innerCoreSphere = innerCoreSphere;
        this.burstPages = burstPages; this.gooseFeathers = gooseFeathers;
        this.debrisShards = debrisShards; this.cloudPuffs = cloudPuffs; this.stars = stars;
    }

    public static SkyblockIntroPlanetA1 get() {
        SkyblockIntroPlanetA1 cached = instance;
        if (cached == null) {
            synchronized (SkyblockIntroPlanetA1.class) {
                if ((cached = instance) == null) instance = cached = build();
            }
        }
        return cached;
    }

    /** 释放静态单例引用，播片结束后归零常驻堆占用。 */
    public static void release() { instance = null; }

    /** 打包 136×4 RGBA32F GPU 运动学 LUT（Row0=center+speed, Row1=dir+delay, Row2=spinAxis+spinSpeed, Row3=type+tier/core+seed）。 */
    public float[] buildKinematicsLut() {
        float[] lut = new float[LUT_WIDTH * 16];
        int pid = 0;
        for (TectonicPlate p : plates) {
            writeLut(lut, pid++, p.centerX, p.centerY, p.centerZ, p.speedScale, p.dirX, p.dirY, p.dirZ, p.waveDelay,
                    p.spinAxisX, p.spinAxisY, p.spinAxisZ, p.spinSpeedDeg, 0.0F, p.layerTier, p.seed01);
        }
        for (MantleChunk c : innerChunks) {
            writeLut(lut, pid++, c.centerX, c.centerY, c.centerZ, c.speedScale, c.dirX, c.dirY, c.dirZ, c.waveDelay,
                    c.spinAxisX, c.spinAxisY, c.spinAxisZ, c.spinSpeedDeg, 1.0F, c.surfaceKind < 0.75F ? 1.0F : 0.0F, c.seed01);
        }
        writeLut(lut, pid, 0, 0, 0, 1, 0, 0, 1, 0, 0, 1, 0, 0, 2.0F, 1.0F, 0.50F);
        return lut;
    }

    private static void writeLut(float[] l, int pid, float c0, float c1, float c2, float c3, float d0, float d1, float d2, float d3,
                                 float s0, float s1, float s2, float s3, float t0, float t1, float t2) {
        int b0 = pid * 4, b1 = (LUT_WIDTH + pid) * 4, b2 = (LUT_WIDTH * 2 + pid) * 4, b3 = (LUT_WIDTH * 3 + pid) * 4;
        l[b0] = c0; l[b0 + 1] = c1; l[b0 + 2] = c2; l[b0 + 3] = c3;
        l[b1] = d0; l[b1 + 1] = d1; l[b1 + 2] = d2; l[b1 + 3] = d3;
        l[b2] = s0; l[b2 + 1] = s1; l[b2 + 2] = s2; l[b2 + 3] = s3;
        l[b3] = t0; l[b3 + 1] = t1; l[b3 + 2] = t2;
    }

    private static SkyblockIntroPlanetA1 build() {
        Random rng = new Random(202612121L);
        double ga = Math.PI * (3.0D - Math.sqrt(5.0D));

        List<float[]> verts = new ArrayList<>(650);
        List<int[]> faces = new ArrayList<>(1280);
        buildIcosphere(3, verts, faces);

        float[][] seeds = new float[PLATE_COUNT][3];
        float[] seedBias = new float[PLATE_COUNT];
        int[] seedTier = new int[PLATE_COUNT];
        for (int i = 0; i < PLATE_COUNT; i++) {
            double y = 1.0D - (i + 0.5D) * (2.0D / PLATE_COUNT), r = Math.sqrt(Math.max(0.0D, 1.0D - y * y)), th = ga * i;
            seeds[i] = norm3((float) (Math.cos(th) * r) + (rng.nextFloat() - 0.5F) * 0.20F,
                    (float) y + (rng.nextFloat() - 0.5F) * 0.20F, (float) (Math.sin(th) * r) + (rng.nextFloat() - 0.5F) * 0.20F);
            int tier = (i % 3 == 0) ? 0 : ((i % 7 == 1) ? 2 : 1);
            seedTier[i] = tier;
            seedBias[i] = tier == 0 ? 0.042F : (tier == 2 ? -0.028F : 0.0F);
        }

        int[] facePlate = new int[faces.size()];
        @SuppressWarnings("unchecked")
        List<Integer>[] plateFaces = new List[PLATE_COUNT];
        for (int p = 0; p < PLATE_COUNT; p++) plateFaces[p] = new ArrayList<>(28);
        for (int fi = 0; fi < faces.size(); fi++) {
            int[] t = faces.get(fi);
            float[] a = verts.get(t[0]), b = verts.get(t[1]), c = verts.get(t[2]);
            float mx = (a[0] + b[0] + c[0]) / 3.0F, my = (a[1] + b[1] + c[1]) / 3.0F, mz = (a[2] + b[2] + c[2]) / 3.0F;
            int best = 0; float bestDot = -99.0F;
            for (int p = 0; p < PLATE_COUNT; p++) {
                float dot = mx * seeds[p][0] + my * seeds[p][1] + mz * seeds[p][2] + seedBias[p];
                if (dot > bestDot) { bestDot = dot; best = p; }
            }
            facePlate[fi] = best;
            plateFaces[best].add(fi);
        }

        Map<Long, int[]> edgeOwners = new HashMap<>(faces.size() * 2);
        for (int fi = 0; fi < faces.size(); fi++) {
            int[] t = faces.get(fi);
            int p = facePlate[fi];
            for (int e = 0; e < 3; e++) {
                long k = edgeKey(t[e], t[(e + 1) % 3]);
                int[] pair = edgeOwners.get(k);
                if (pair == null) edgeOwners.put(k, new int[]{p, -1}); else pair[1] = p;
            }
        }

        List<TectonicPlate> plates = new ArrayList<>(PLATE_COUNT);
        for (int p = 0; p < PLATE_COUNT; p++) {
            List<Integer> fl = plateFaces[p];
            if (fl.isEmpty()) continue;
            List<int[]> bEdges = new ArrayList<>(24);
            float cx = 0, cy = 0, cz = 0;
            for (int fi : fl) {
                int[] t = faces.get(fi);
                for (int e = 0; e < 3; e++) {
                    int v0 = t[e], v1 = t[(e + 1) % 3];
                    float[] pt = verts.get(v0); cx += pt[0]; cy += pt[1]; cz += pt[2];
                    if (isBoundary(edgeOwners, v0, v1)) bEdges.add(new int[]{v0, v1});
                }
            }
            float[] cDir = norm3(cx, cy, cz);
            int tier = seedTier[p];
            float innerR = tier == 0 ? 1.42F + rng.nextFloat() * 0.24F : (tier == 1 ? 1.58F + rng.nextFloat() * 0.22F : 1.76F + rng.nextFloat() * 0.20F);
            List<Tri> outer = new ArrayList<>(fl.size()), inner = new ArrayList<>(fl.size()), walls = new ArrayList<>(bEdges.size() * 2);
            for (int fi : fl) {
                int[] t = faces.get(fi);
                float[] a = verts.get(t[0]), b = verts.get(t[1]), c = verts.get(t[2]);
                float u0 = sphereU(a[0], a[2]), v0 = sphereV(a[1]), u1 = sphereU(b[0], b[2]), v1 = sphereV(b[1]), u2 = sphereU(c[0], c[2]), v2 = sphereV(c[1]);
                if (Math.abs(u1 - u0) > 0.5F) u1 += u1 < u0 ? 1 : -1;
                if (Math.abs(u2 - u0) > 0.5F) u2 += u2 < u0 ? 1 : -1;
                boolean eAB = isBoundary(edgeOwners, t[0], t[1]), eBC = isBoundary(edgeOwners, t[1], t[2]), eCA = isBoundary(edgeOwners, t[2], t[0]);
                if ((eAB ? 1 : 0) + (eBC ? 1 : 0) + (eCA ? 1 : 0) <= 1) {
                    addShellPair(outer, inner, a, b, c, u0, v0, u1, v1, u2, v2, (eAB || eCA) ? 1 : 0, (eAB || eBC) ? 1 : 0, (eBC || eCA) ? 1 : 0, innerR);
                } else {
                    float[] m = norm3(a[0] + b[0] + c[0], a[1] + b[1] + c[1], a[2] + b[2] + c[2]);
                    float um = (u0 + u1 + u2) / 3.0F, vm = (v0 + v1 + v2) / 3.0F;
                    addShellPair(outer, inner, a, b, m, u0, v0, u1, v1, um, vm, eAB ? 1 : 0, eAB ? 1 : 0, 0, innerR);
                    addShellPair(outer, inner, b, c, m, u1, v1, u2, v2, um, vm, eBC ? 1 : 0, eBC ? 1 : 0, 0, innerR);
                    addShellPair(outer, inner, c, a, m, u2, v2, u0, v0, um, vm, eCA ? 1 : 0, eCA ? 1 : 0, 0, innerR);
                }
            }
            float perim = 0.0F;
            for (int[] edge : bEdges) {
                float[] a = verts.get(edge[0]), b = verts.get(edge[1]);
                float axO = a[0] * PLANET_OUTER_RADIUS, ayO = a[1] * PLANET_OUTER_RADIUS, azO = a[2] * PLANET_OUTER_RADIUS;
                float bxO = b[0] * PLANET_OUTER_RADIUS, byO = b[1] * PLANET_OUTER_RADIUS, bzO = b[2] * PLANET_OUTER_RADIUS;
                float axI = a[0] * innerR, ayI = a[1] * innerR, azI = a[2] * innerR, bxI = b[0] * innerR, byI = b[1] * innerR, bzI = b[2] * innerR;
                float ex = bxO - axO, ey = byO - ayO, ez = bzO - azO;
                float[] wn = norm3(ey * (azI - azO) - ez * (ayI - ayO), ez * (axI - axO) - ex * (azI - azO), ex * (ayI - ayO) - ey * (axI - axO));
                float wu0 = perim;
                perim += (float) Math.sqrt(ex * ex + ey * ey + ez * ez);
                walls.add(new Tri(axO, ayO, azO, wn[0], wn[1], wn[2], wu0, 0, 1, axI, ayI, azI, wn[0], wn[1], wn[2], wu0, 1, 1, bxI, byI, bzI, wn[0], wn[1], wn[2], perim, 1, 1));
                walls.add(new Tri(axO, ayO, azO, wn[0], wn[1], wn[2], wu0, 0, 1, bxI, byI, bzI, wn[0], wn[1], wn[2], perim, 1, 1, bxO, byO, bzO, wn[0], wn[1], wn[2], perim, 0, 1));
            }
            float[] dir = norm3(cDir[0] * 1.18F + (rng.nextFloat() - 0.5F) * 0.14F, cDir[1] * 1.18F + (rng.nextFloat() - 0.5F) * 0.14F, cDir[2] * 0.92F + (rng.nextFloat() - 0.5F) * 0.14F);
            float[] sa = norm3((float) rng.nextGaussian(), (float) rng.nextGaussian(), (float) rng.nextGaussian());
            float seed01 = rng.nextFloat();
            float imp = Math.max(0.0F, Math.min(1.0F, (1.0F - cDir[2]) * 0.5F));
            float delay = imp * 0.14F + tier * 0.045F + rng.nextFloat() * 0.04F;
            float spd = tier == 0 ? 1.42F + rng.nextFloat() * 0.42F : (tier == 1 ? 0.88F + rng.nextFloat() * 0.30F : 0.52F + rng.nextFloat() * 0.22F);
            float spin = (rng.nextBoolean() ? 1 : -1) * (tier == 0 ? 11 + rng.nextFloat() * 14 : 6 + rng.nextFloat() * 12);
            float midR = 0.5F * (PLANET_OUTER_RADIUS + innerR);
            plates.add(new TectonicPlate(cDir[0] * midR, cDir[1] * midR, cDir[2] * midR, dir[0], dir[1], dir[2], sa[0], sa[1], sa[2],
                    spin, spd, delay, seed01, tier, outer.toArray(new Tri[0]), walls.toArray(new Tri[0]), inner.toArray(new Tri[0])));
        }

        MantleChunk[] chunks = new MantleChunk[MANTLE_CHUNK_COUNT + CORE_CHUNK_COUNT];
        for (int i = 0; i < chunks.length; i++) {
            boolean core = i >= MANTLE_CHUNK_COUNT;
            int loc = core ? i - MANTLE_CHUNK_COUNT : i, tot = core ? CORE_CHUNK_COUNT : MANTLE_CHUNK_COUNT;
            double y = 1.0D - (loc + 0.5D) * (2.0D / tot), rxz = Math.sqrt(Math.max(0.0D, 1.0D - y * y)), th = ga * loc + (core ? 1.7D : 0.4D);
            float[] u = norm3((float) (Math.cos(th) * rxz) + (rng.nextFloat() - 0.5F) * 0.24F, (float) y + (rng.nextFloat() - 0.5F) * 0.24F, (float) (Math.sin(th) * rxz) + (rng.nextFloat() - 0.5F) * 0.24F);
            float r = core ? 0.64F + rng.nextFloat() * 0.28F : 1.20F + rng.nextFloat() * 0.56F;
            float cx = u[0] * r, cy = u[1] * r, cz = u[2] * r;
            float hx = core ? 0.075F + rng.nextFloat() * 0.065F : 0.21F + rng.nextFloat() * 0.16F;
            float hy = core ? 0.070F + rng.nextFloat() * 0.060F : 0.19F + rng.nextFloat() * 0.15F;
            float hz = core ? 0.075F + rng.nextFloat() * 0.065F : 0.21F + rng.nextFloat() * 0.16F;
            float[] d = norm3(u[0] * 1.15F + (rng.nextFloat() - 0.5F) * 0.22F, u[1] * 1.15F + (rng.nextFloat() - 0.5F) * 0.22F, u[2] * 0.90F + (rng.nextFloat() - 0.5F) * 0.22F);
            float[] sa = norm3((float) rng.nextGaussian(), (float) rng.nextGaussian(), (float) rng.nextGaussian());
            float delay = (core ? 0.10F : 0.05F) + Math.max(0.0F, Math.min(1.0F, (1.0F - u[2]) * 0.5F)) * 0.08F + rng.nextFloat() * 0.04F;
            float spd = core ? 0.14F + rng.nextFloat() * 0.14F : 0.42F + rng.nextFloat() * 0.24F;
            float spin = (rng.nextBoolean() ? 1 : -1) * (core ? 18 + rng.nextFloat() * 26 : 10 + rng.nextFloat() * 18);
            Tri[] tris = buildRockBlock(cx, cy, cz, hx, hy, hz, rng);
            chunks[i] = new MantleChunk(cx, cy, cz, d[0], d[1], d[2], sa[0], sa[1], sa[2], spin, spd, delay, rng.nextFloat(),
                    core ? 0.40F : 0.85F, tris);
        }

        List<float[]> cVerts = new ArrayList<>(50); List<int[]> cFaces = new ArrayList<>(80);
        buildIcosphere(1, cVerts, cFaces);
        Tri[] coreSphere = new Tri[cFaces.size()];
        for (int fi = 0; fi < cFaces.size(); fi++) {
            int[] f = cFaces.get(fi);
            float[] a = cVerts.get(f[0]), b = cVerts.get(f[1]), c = cVerts.get(f[2]);
            coreSphere[fi] = facetTri(new float[]{a[0] * 0.64F, a[1] * 0.64F, a[2] * 0.64F},
                    new float[]{b[0] * 0.64F, b[1] * 0.64F, b[2] * 0.64F}, new float[]{c[0] * 0.64F, c[1] * 0.64F, c[2] * 0.64F}, 0, 0, 1, 0, 0.5F, 1);
        }

        BurstItem[] pages = new BurstItem[PAGE_BURST_COUNT], feathers = new BurstItem[FEATHER_COUNT];
        for (int i = 0; i < PAGE_BURST_COUNT; i++) {
            double ang = (2.0D * Math.PI * i) / PAGE_BURST_COUNT + (rng.nextDouble() - 0.5D) * 0.3D;
            float rad = 0.45F + rng.nextFloat() * 0.65F;
            float[] d = norm3((float) Math.cos(ang) * rad, (float) Math.sin(ang) * rad + 0.18F, (rng.nextFloat() - 0.35F) * 0.85F);
            pages[i] = new BurstItem(d[0], d[1], d[2], 1.2F + rng.nextFloat() * 1.9F, 0.16F + rng.nextFloat() * 0.14F,
                    (rng.nextBoolean() ? 1 : -1) * (90 + rng.nextFloat() * 140), rng.nextFloat() * 6.28F, 0.18F + rng.nextFloat() * 0.24F);
        }
        for (int i = 0; i < FEATHER_COUNT; i++) {
            double ang = (2.0D * Math.PI * i) / FEATHER_COUNT + rng.nextDouble() * 0.5D;
            float[] d = norm3((float) Math.cos(ang) * (0.6F + rng.nextFloat() * 0.5F), (float) Math.sin(ang) * (0.5F + rng.nextFloat() * 0.5F) + 0.25F, (rng.nextFloat() - 0.4F) * 0.7F);
            feathers[i] = new BurstItem(d[0], d[1], d[2], 0.85F + rng.nextFloat() * 1.45F, 0.15F + rng.nextFloat() * 0.13F,
                    (rng.nextBoolean() ? 1 : -1) * (45 + rng.nextFloat() * 85), rng.nextFloat() * 6.28F, 0.26F + rng.nextFloat() * 0.32F);
        }

        DebrisShard[] shards = new DebrisShard[DEBRIS_COUNT];
        for (int i = 0; i < DEBRIS_COUNT; i++) {
            float[] s = norm3((float) rng.nextGaussian(), (float) rng.nextGaussian(), (float) rng.nextGaussian());
            float r0 = 0.50F + rng.nextFloat() * (PLANET_OUTER_RADIUS - 0.50F);
            shards[i] = new DebrisShard(s[0] * r0, s[1] * r0, s[2] * r0, s[0], s[1], s[2], 1.2F + rng.nextFloat() * 3.6F,
                    0.075F + rng.nextFloat() * 0.115F, (rng.nextBoolean() ? 1 : -1) * (25 + rng.nextFloat() * 65), i % 3 != 0 ? 1.0F : 0.08F);
        }

        List<SoftCloudPuff> clouds = new ArrayList<>(58);
        for (int layer = 0; layer < 5; layer++) {
            float z = -2.8F - layer * 3.6F, baseRx = 2.75F + (4 - layer) * 0.20F, baseRy = 1.70F + (4 - layer) * 0.14F;
            int cnt = layer == 0 ? 10 : 12;
            for (int k = 0; k < cnt; k++) {
                double ang = (2.0D * Math.PI * k) / cnt + layer * 0.31D + (rng.nextDouble() - 0.5D) * 0.16D;
                float ca = (float) Math.cos(ang), sa = (float) Math.sin(ang), j = (rng.nextFloat() - 0.5F) * 0.65F, pw = 4.2F + rng.nextFloat() * 2.8F;
                clouds.add(new SoftCloudPuff(ca * (baseRx + j), sa * (baseRy + j * 0.65F), z + (rng.nextFloat() - 0.5F) * 0.8F,
                        ca, sa, pw, pw * (0.64F + rng.nextFloat() * 0.16F), 0.68F + rng.nextFloat() * 0.26F, (rng.nextFloat() - 0.5F) * 16.0F));
            }
        }

        Star[] stars = new Star[STAR_COUNT];
        for (int i = 0; i < STAR_COUNT; i++) {
            float[] s = norm3((float) rng.nextGaussian(), (float) rng.nextGaussian(), (float) rng.nextGaussian());
            float dist = 34.0F + rng.nextFloat() * 26.0F;
            float size = (i % 11 == 0) ? 0.24F + rng.nextFloat() * 0.14F : 0.09F + rng.nextFloat() * 0.09F;
            boolean blue = rng.nextFloat() < 0.26F;
            stars[i] = new Star(s[0] * dist, s[1] * dist, s[2] * dist, size, blue ? 0.72F : 0.97F, blue ? 0.92F : 0.98F, 1.0F,
                    0.45F + rng.nextFloat() * 0.55F, rng.nextFloat() * 6.28318F);
        }
        return new SkyblockIntroPlanetA1(plates.toArray(new TectonicPlate[0]), chunks, coreSphere, pages, feathers, shards, clouds.toArray(new SoftCloudPuff[0]), stars);
    }

    private static void addShellPair(List<Tri> outer, List<Tri> inner, float[] a, float[] b, float[] c,
                                     float u0, float v0, float u1, float v1, float u2, float v2, float f0, float f1, float f2, float inR) {
        float o = PLANET_OUTER_RADIUS;
        outer.add(new Tri(a[0] * o, a[1] * o, a[2] * o, a[0], a[1], a[2], u0, v0, f0,
                b[0] * o, b[1] * o, b[2] * o, b[0], b[1], b[2], u1, v1, f1, c[0] * o, c[1] * o, c[2] * o, c[0], c[1], c[2], u2, v2, f2));
        inner.add(new Tri(a[0] * inR, a[1] * inR, a[2] * inR, -a[0], -a[1], -a[2], u0, v0, 1,
                c[0] * inR, c[1] * inR, c[2] * inR, -c[0], -c[1], -c[2], u2, v2, 1, b[0] * inR, b[1] * inR, b[2] * inR, -b[0], -b[1], -b[2], u1, v1, 1));
    }

    private static boolean isBoundary(Map<Long, int[]> m, int a, int b) { int[] o = m.get(edgeKey(a, b)); return o != null && (o[1] == -1 || o[0] != o[1]); }

    private static Tri[] buildRockBlock(float cx, float cy, float cz, float hx, float hy, float hz, Random rng) {
        float[][] v = new float[8][3];
        for (int i = 0; i < 8; i++) {
            v[i][0] = cx + (((i & 1) != 0) ? 1 : -1) * hx * (0.78F + rng.nextFloat() * 0.42F);
            v[i][1] = cy + (((i & 2) != 0) ? 1 : -1) * hy * (0.78F + rng.nextFloat() * 0.42F);
            v[i][2] = cz + (((i & 4) != 0) ? 1 : -1) * hz * (0.78F + rng.nextFloat() * 0.42F);
        }
        int[][] qs = {{4, 5, 7, 6}, {1, 0, 2, 3}, {5, 1, 3, 7}, {0, 4, 6, 2}, {6, 7, 3, 2}, {0, 1, 5, 4}};
        Tri[] tris = new Tri[12];
        for (int i = 0; i < 6; i++) {
            int[] q = qs[i];
            tris[i * 2] = facetTri(v[q[0]], v[q[1]], v[q[2]], 0, 0, 1, 0, 1, 1);
            tris[i * 2 + 1] = facetTri(v[q[0]], v[q[2]], v[q[3]], 0, 0, 1, 1, 0, 1);
        }
        return tris;
    }

    private static Tri facetTri(float[] a, float[] b, float[] c, float u0, float v0, float u1, float v1, float u2, float v2) {
        float ex = b[0] - a[0], ey = b[1] - a[1], ez = b[2] - a[2], fx = c[0] - a[0], fy = c[1] - a[1], fz = c[2] - a[2];
        float[] n = norm3(ey * fz - ez * fy, ez * fx - ex * fz, ex * fy - ey * fx);
        return new Tri(a[0], a[1], a[2], n[0], n[1], n[2], u0, v0, 1, b[0], b[1], b[2], n[0], n[1], n[2], u1, v1, 1, c[0], c[1], c[2], n[0], n[1], n[2], u2, v2, 1);
    }

    private static float[] norm3(float x, float y, float z) { float l = Math.max(1e-5F, (float) Math.sqrt(x * x + y * y + z * z)); return new float[]{x / l, y / l, z / l}; }
    private static long edgeKey(int a, int b) { return (((long) Math.min(a, b)) << 32) | (Math.max(a, b) & 0xFFFFFFFFL); }
    private static float sphereU(float x, float z) { float u = (float) (Math.atan2(z, x) / (2.0D * Math.PI)); return u < 0 ? u + 1 : u; }
    private static float sphereV(float y) { return (float) (0.5D - Math.asin(Math.max(-1.0D, Math.min(1.0D, y))) / Math.PI); }

    private static void buildIcosphere(int subdivs, List<float[]> verts, List<int[]> faces) {
        float t = (float) ((1.0D + Math.sqrt(5.0D)) * 0.5D);
        for (float[] v : new float[][]{{-1, t, 0}, {1, t, 0}, {-1, -t, 0}, {1, -t, 0}, {0, -1, t}, {0, 1, t},
                {0, -1, -t}, {0, 1, -t}, {t, 0, -1}, {t, 0, 1}, {-t, 0, -1}, {-t, 0, 1}}) verts.add(norm3(v[0], v[1], v[2]));
        List<int[]> cur = new ArrayList<>(List.of(new int[][]{{0, 11, 5}, {0, 5, 1}, {0, 1, 7}, {0, 7, 10}, {0, 10, 11},
                {1, 5, 9}, {5, 11, 4}, {11, 10, 2}, {10, 7, 6}, {7, 1, 8}, {3, 9, 4}, {3, 4, 2}, {3, 2, 6}, {3, 6, 8},
                {3, 8, 9}, {4, 9, 5}, {2, 4, 11}, {6, 2, 10}, {8, 6, 7}, {9, 8, 1}}));
        Map<Long, Integer> cache = new HashMap<>();
        for (int s = 0; s < subdivs; s++) {
            List<int[]> next = new ArrayList<>(cur.size() * 4);
            for (int[] f : cur) {
                int a = mid(f[0], f[1], verts, cache), b = mid(f[1], f[2], verts, cache), c = mid(f[2], f[0], verts, cache);
                next.add(new int[]{f[0], a, c}); next.add(new int[]{f[1], b, a}); next.add(new int[]{f[2], c, b}); next.add(new int[]{a, b, c});
            }
            cur = next;
        }
        faces.addAll(cur);
    }

    private static int mid(int i0, int i1, List<float[]> verts, Map<Long, Integer> cache) {
        return cache.computeIfAbsent(edgeKey(i0, i1), k -> {
            float[] a = verts.get(i0), b = verts.get(i1);
            verts.add(norm3((a[0] + b[0]) * 0.5F, (a[1] + b[1]) * 0.5F, (a[2] + b[2]) * 0.5F));
            return verts.size() - 1;
        });
    }
}
