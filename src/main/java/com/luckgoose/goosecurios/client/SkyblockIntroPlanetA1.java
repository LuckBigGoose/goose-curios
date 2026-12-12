package com.luckgoose.goosecurios.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * 空岛入场动画的只读静态几何缓存：多层次星球（地壳板块、地幔岩块、核心球）、
 * 碎书页、鹅毛、碎屑、体积云团与深空星场（渲染热路径零分配）。
 */
public final class SkyblockIntroPlanetA1 {

    public static final float PLANET_OUTER_RADIUS = 2.58F;
    public static final float PLANET_INNER_RADIUS = 1.52F;
    public static final int PLATE_COUNT = 56;
    public static final int MANTLE_CHUNK_COUNT = 48;
    public static final int CORE_CHUNK_COUNT = 28;
    public static final int STAR_COUNT = 240;
    public static final int PAGE_BURST_COUNT = 36;
    public static final int FEATHER_COUNT = 28;
    public static final int DEBRIS_COUNT = 180;

    // 撞击波纹沿正前方（+Z）向外传播的单位轴向
    public static final float IMPACT_DIR_X = 0.0F;
    public static final float IMPACT_DIR_Y = 0.0F;
    public static final float IMPACT_DIR_Z = 1.0F;

    /** 单条三角形（带顶点坐标、平滑法线、UV 与板块裂隙边缘权重 faultProximity）。 */
    public static final class Tri {
        public final float x0, y0, z0, nx0, ny0, nz0, u0, v0, f0;
        public final float x1, y1, z1, nx1, ny1, nz1, u1, v1, f1;
        public final float x2, y2, z2, nx2, ny2, nz2, u2, v2, f2;

        Tri(float x0, float y0, float z0, float nx0, float ny0, float nz0, float u0, float v0, float f0,
            float x1, float y1, float z1, float nx1, float ny1, float nz1, float u1, float v1, float f1,
            float x2, float y2, float z2, float nx2, float ny2, float nz2, float u2, float v2, float f2) {
            this.x0 = x0; this.y0 = y0; this.z0 = z0; this.nx0 = nx0; this.ny0 = ny0; this.nz0 = nz0; this.u0 = u0; this.v0 = v0; this.f0 = f0;
            this.x1 = x1; this.y1 = y1; this.z1 = z1; this.nx1 = nx1; this.ny1 = ny1; this.nz1 = nz1; this.u1 = u1; this.v1 = v1; this.f1 = f1;
            this.x2 = x2; this.y2 = y2; this.z2 = z2; this.nx2 = nx2; this.ny2 = ny2; this.nz2 = nz2; this.u2 = u2; this.v2 = v2; this.f2 = f2;
        }
    }

    /** 单个不规则 Voronoi 地质板块（外表面、侧壁断面、内壳底面）。 */
    public static final class TectonicPlate {
        public final float centerX, centerY, centerZ;
        public final float dirX, dirY, dirZ;
        public final float spinAxisX, spinAxisY, spinAxisZ;
        public final float spinSpeedDeg;
        public final float speedScale;
        public final float waveDelay;
        public final float seed01;
        /** 0 = 外圈大板块，1 = 中层板块，2 = 内圈滞后小碎块。 */
        public final int layerTier;
        public final Tri[] outerTris;
        public final Tri[] wallTris;
        public final Tri[] innerTris;

        TectonicPlate(float centerX, float centerY, float centerZ,
                      float dirX, float dirY, float dirZ,
                      float spinAxisX, float spinAxisY, float spinAxisZ,
                      float spinSpeedDeg, float speedScale, float waveDelay, float seed01,
                      int layerTier,
                      Tri[] outerTris, Tri[] wallTris, Tri[] innerTris) {
            this.centerX = centerX;
            this.centerY = centerY;
            this.centerZ = centerZ;
            this.dirX = dirX;
            this.dirY = dirY;
            this.dirZ = dirZ;
            this.spinAxisX = spinAxisX;
            this.spinAxisY = spinAxisY;
            this.spinAxisZ = spinAxisZ;
            this.spinSpeedDeg = spinSpeedDeg;
            this.speedScale = speedScale;
            this.waveDelay = waveDelay;
            this.seed01 = seed01;
            this.layerTier = layerTier;
            this.outerTris = outerTris;
            this.wallTris = wallTris;
            this.innerTris = innerTris;
        }
    }

    /** 星球内部实心碎块（中层熔岩地幔与内层晶核碎块）。 */
    public static final class MantleChunk {
        public final float centerX, centerY, centerZ;
        public final float dirX, dirY, dirZ;
        public final float spinAxisX, spinAxisY, spinAxisZ;
        public final float spinSpeedDeg;
        public final float speedScale;
        public final float waveDelay;
        public final float seed01;
        public final float surfaceKind; // 0.85 = 熔岩地幔岩块, 0.40 = 内核晶屑
        public final Tri[] tris;

        MantleChunk(float centerX, float centerY, float centerZ,
                    float dirX, float dirY, float dirZ,
                    float spinAxisX, float spinAxisY, float spinAxisZ,
                    float spinSpeedDeg, float speedScale, float waveDelay,
                    float seed01, float surfaceKind, Tri[] tris) {
            this.centerX = centerX;
            this.centerY = centerY;
            this.centerZ = centerZ;
            this.dirX = dirX;
            this.dirY = dirY;
            this.dirZ = dirZ;
            this.spinAxisX = spinAxisX;
            this.spinAxisY = spinAxisY;
            this.spinAxisZ = spinAxisZ;
            this.spinSpeedDeg = spinSpeedDeg;
            this.speedScale = speedScale;
            this.waveDelay = waveDelay;
            this.seed01 = seed01;
            this.surfaceKind = surfaceKind;
            this.tris = tris;
        }
    }

    /** 大鹅拍碎书本时炸出的 3D 翻飞书页或飘落白鹅毛。 */
    public static final class BurstItem {
        public final float dirX, dirY, dirZ;
        public final float speed;
        public final float size;
        public final float spinSpeed;
        public final float phase;
        public final float driftAmp;

        BurstItem(float dirX, float dirY, float dirZ, float speed, float size, float spinSpeed, float phase, float driftAmp) {
            this.dirX = dirX;
            this.dirY = dirY;
            this.dirZ = dirZ;
            this.speed = speed;
            this.size = size;
            this.spinSpeed = spinSpeed;
            this.phase = phase;
            this.driftAmp = driftAmp;
        }
    }

    /** 飞散的微体素碎屑。 */
    public static final class DebrisShard {
        public final float startX, startY, startZ;
        public final float dirX, dirY, dirZ;
        public final float speed;
        public final float size;
        public final float spinDeg;
        public final float brightness;

        DebrisShard(float startX, float startY, float startZ,
                    float dirX, float dirY, float dirZ,
                    float speed, float size, float spinDeg, float brightness) {
            this.startX = startX;
            this.startY = startY;
            this.startZ = startZ;
            this.dirX = dirX;
            this.dirY = dirY;
            this.dirZ = dirZ;
            this.speed = speed;
            this.size = size;
            this.spinDeg = spinDeg;
            this.brightness = brightness;
        }
    }

    /** 第三幕柔边体积云海单朵云团（使用羽化贴图 cloud_puff.png）。 */
    public static final class SoftCloudPuff {
        public final float baseX, baseY, baseZ;
        public final float radialX, radialY;
        public final float width, height;
        public final float alphaScale;
        public final float rollDeg;

        SoftCloudPuff(float baseX, float baseY, float baseZ,
                      float radialX, float radialY,
                      float width, float height, float alphaScale, float rollDeg) {
            this.baseX = baseX;
            this.baseY = baseY;
            this.baseZ = baseZ;
            this.radialX = radialX;
            this.radialY = radialY;
            this.width = width;
            this.height = height;
            this.alphaScale = alphaScale;
            this.rollDeg = rollDeg;
        }
    }

    public static final class Star {
        public final float x, y, z;
        public final float size;
        public final float r, g, b, brightness;
        public final float twinklePhase;

        Star(float x, float y, float z, float size, float r, float g, float b, float brightness, float twinklePhase) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.size = size;
            this.r = r;
            this.g = g;
            this.b = b;
            this.brightness = brightness;
            this.twinklePhase = twinklePhase;
        }
    }

    private static volatile SkyblockIntroPlanetA1 instance;

    public final TectonicPlate[] plates;
    public final MantleChunk[] innerChunks;
    public final Tri[] innerCoreSphere;
    public final BurstItem[] burstPages;
    public final BurstItem[] gooseFeathers;
    public final DebrisShard[] debrisShards;
    public final SoftCloudPuff[] cloudPuffs;
    public final Star[] stars;

    private SkyblockIntroPlanetA1(TectonicPlate[] plates,
                                  MantleChunk[] innerChunks,
                                  Tri[] innerCoreSphere,
                                  BurstItem[] burstPages,
                                  BurstItem[] gooseFeathers,
                                  DebrisShard[] debrisShards,
                                  SoftCloudPuff[] cloudPuffs,
                                  Star[] stars) {
        this.plates = plates;
        this.innerChunks = innerChunks;
        this.innerCoreSphere = innerCoreSphere;
        this.burstPages = burstPages;
        this.gooseFeathers = gooseFeathers;
        this.debrisShards = debrisShards;
        this.cloudPuffs = cloudPuffs;
        this.stars = stars;
    }

    public static SkyblockIntroPlanetA1 get() {
        SkyblockIntroPlanetA1 cached = instance;
        if (cached == null) {
            synchronized (SkyblockIntroPlanetA1.class) {
                cached = instance;
                if (cached == null) {
                    cached = build();
                    instance = cached;
                }
            }
        }
        return cached;
    }

    private static SkyblockIntroPlanetA1 build() {
        Random rng = new Random(202612121L);

        // 1. 3 级细分二十面体（1280 三角形）
        List<float[]> verts = new ArrayList<>(650);
        List<int[]> faces = new ArrayList<>(1280);
        buildSubdividedIcosphere(3, verts, faces);

        // 2. 黄金螺旋 + 加权偏移生成 56 个 Voronoi 板块种子
        float[][] seeds = new float[PLATE_COUNT][3];
        float[] seedBias = new float[PLATE_COUNT];
        int[] seedTier = new int[PLATE_COUNT];
        double goldenAngle = Math.PI * (3.0D - Math.sqrt(5.0D));
        for (int i = 0; i < PLATE_COUNT; i++) {
            double y = 1.0D - (i + 0.5D) * (2.0D / PLATE_COUNT);
            double r = Math.sqrt(Math.max(0.0D, 1.0D - y * y));
            double theta = goldenAngle * i;
            float sx = (float) (Math.cos(theta) * r) + (rng.nextFloat() - 0.5F) * 0.20F;
            float sy = (float) y + (rng.nextFloat() - 0.5F) * 0.20F;
            float sz = (float) (Math.sin(theta) * r) + (rng.nextFloat() - 0.5F) * 0.20F;
            float sl = Math.max(1e-5F, (float) Math.sqrt(sx * sx + sy * sy + sz * sz));
            seeds[i][0] = sx / sl;
            seeds[i][1] = sy / sl;
            seeds[i][2] = sz / sl;
            // 0 = 外圈大板块，1 = 中层板块，2 = 内圈小碎块
            int tier = (i % 3 == 0) ? 0 : ((i % 7 == 1) ? 2 : 1);
            seedTier[i] = tier;
            seedBias[i] = (tier == 0) ? 0.042F : ((tier == 2) ? -0.028F : 0.0F);
        }

        // 将三角形按加权 Voronoi 分配到各板块
        int[] facePlate = new int[faces.size()];
        @SuppressWarnings("unchecked")
        List<Integer>[] plateFaceLists = new List[PLATE_COUNT];
        for (int p = 0; p < PLATE_COUNT; p++) {
            plateFaceLists[p] = new ArrayList<>(28);
        }

        for (int fi = 0; fi < faces.size(); fi++) {
            int[] tri = faces.get(fi);
            float[] a = verts.get(tri[0]);
            float[] b = verts.get(tri[1]);
            float[] c = verts.get(tri[2]);
            float mx = (a[0] + b[0] + c[0]) / 3.0F;
            float my = (a[1] + b[1] + c[1]) / 3.0F;
            float mz = (a[2] + b[2] + c[2]) / 3.0F;
            int bestP = 0;
            float bestDot = -99.0F;
            for (int p = 0; p < PLATE_COUNT; p++) {
                float dot = mx * seeds[p][0] + my * seeds[p][1] + mz * seeds[p][2] + seedBias[p];
                if (dot > bestDot) {
                    bestDot = dot;
                    bestP = p;
                }
            }
            facePlate[fi] = bestP;
            plateFaceLists[bestP].add(fi);
        }

        // 统计每条无向边两侧所属板块，识别板块断裂边界
        Map<Long, int[]> edgeOwners = new HashMap<>(faces.size() * 2);
        for (int fi = 0; fi < faces.size(); fi++) {
            int[] tri = faces.get(fi);
            int p = facePlate[fi];
            for (int e = 0; e < 3; e++) {
                int v0 = tri[e];
                int v1 = tri[(e + 1) % 3];
                long key = edgeKey(v0, v1);
                int[] pair = edgeOwners.get(key);
                if (pair == null) {
                    edgeOwners.put(key, new int[]{p, -1});
                } else {
                    pair[1] = p;
                }
            }
        }

        // 为每个板块构建外表面、厚地壳侧壁与内壳底面
        List<TectonicPlate> builtPlates = new ArrayList<>(PLATE_COUNT);
        for (int p = 0; p < PLATE_COUNT; p++) {
            List<Integer> fl = plateFaceLists[p];
            if (fl.isEmpty()) {
                continue;
            }
            Set<Integer> boundaryVerts = new HashSet<>(fl.size() * 2);
            List<int[]> boundaryDirectedEdges = new ArrayList<>(24);

            float cx = 0.0F, cy = 0.0F, cz = 0.0F;
            for (int fi : fl) {
                int[] tri = faces.get(fi);
                for (int e = 0; e < 3; e++) {
                    int v0 = tri[e];
                    int v1 = tri[(e + 1) % 3];
                    float[] pt = verts.get(v0);
                    cx += pt[0];
                    cy += pt[1];
                    cz += pt[2];
                    int[] owners = edgeOwners.get(edgeKey(v0, v1));
                    if (owners != null && (owners[1] == -1 || owners[0] != owners[1])) {
                        boundaryVerts.add(v0);
                        boundaryVerts.add(v1);
                        boundaryDirectedEdges.add(new int[]{v0, v1});
                    }
                }
            }
            float cl = Math.max(1e-5F, (float) Math.sqrt(cx * cx + cy * cy + cz * cz));
            cx /= cl;
            cy /= cl;
            cz /= cl;

            // 按层级区分地壳内径厚度
            int layerTier = seedTier[p];
            float plateInnerR = (layerTier == 0)
                    ? (1.42F + rng.nextFloat() * 0.24F)
                    : ((layerTier == 1) ? (1.58F + rng.nextFloat() * 0.22F) : (1.76F + rng.nextFloat() * 0.20F));

            List<Tri> outerTris = new ArrayList<>(fl.size());
            List<Tri> innerTris = new ArrayList<>(fl.size());
            for (int fi : fl) {
                int[] tri = faces.get(fi);
                float[] a = verts.get(tri[0]);
                float[] b = verts.get(tri[1]);
                float[] c = verts.get(tri[2]);

                // 球面经纬度 UV（修正跨日界线 0/1 接缝）
                float u0 = sphereU(a[0], a[2]);
                float v0 = sphereV(a[1]);
                float u1 = sphereU(b[0], b[2]);
                float v1 = sphereV(b[1]);
                float u2 = sphereU(c[0], c[2]);
                float v2 = sphereV(c[1]);
                if (Math.abs(u1 - u0) > 0.5F) u1 += (u1 < u0 ? 1.0F : -1.0F);
                if (Math.abs(u2 - u0) > 0.5F) u2 += (u2 < u0 ? 1.0F : -1.0F);

                // 含 >=2 条边界边的角三角按球面质心 M（f=0）一分为三，使裂纹权重仅沿真实边界保持 f=1.0 并向内衰减
                int[] oAB = edgeOwners.get(edgeKey(tri[0], tri[1]));
                int[] oBC = edgeOwners.get(edgeKey(tri[1], tri[2]));
                int[] oCA = edgeOwners.get(edgeKey(tri[2], tri[0]));
                boolean eAB = oAB != null && (oAB[1] == -1 || oAB[0] != oAB[1]);
                boolean eBC = oBC != null && (oBC[1] == -1 || oBC[0] != oBC[1]);
                boolean eCA = oCA != null && (oCA[1] == -1 || oCA[0] != oCA[1]);
                int edgeCnt = (eAB ? 1 : 0) + (eBC ? 1 : 0) + (eCA ? 1 : 0);

                if (edgeCnt <= 1) {
                    float f0 = (eAB || eCA) ? 1.0F : 0.0F;
                    float f1 = (eAB || eBC) ? 1.0F : 0.0F;
                    float f2 = (eBC || eCA) ? 1.0F : 0.0F;
                    outerTris.add(new Tri(
                            a[0] * PLANET_OUTER_RADIUS, a[1] * PLANET_OUTER_RADIUS, a[2] * PLANET_OUTER_RADIUS,
                            a[0], a[1], a[2], u0, v0, f0,
                            b[0] * PLANET_OUTER_RADIUS, b[1] * PLANET_OUTER_RADIUS, b[2] * PLANET_OUTER_RADIUS,
                            b[0], b[1], b[2], u1, v1, f1,
                            c[0] * PLANET_OUTER_RADIUS, c[1] * PLANET_OUTER_RADIUS, c[2] * PLANET_OUTER_RADIUS,
                            c[0], c[1], c[2], u2, v2, f2));
                    innerTris.add(new Tri(
                            a[0] * plateInnerR, a[1] * plateInnerR, a[2] * plateInnerR,
                            -a[0], -a[1], -a[2], u0, v0, 1.0F,
                            c[0] * plateInnerR, c[1] * plateInnerR, c[2] * plateInnerR,
                            -c[0], -c[1], -c[2], u2, v2, 1.0F,
                            b[0] * plateInnerR, b[1] * plateInnerR, b[2] * plateInnerR,
                            -b[0], -b[1], -b[2], u1, v1, 1.0F));
                } else {
                    float mx = a[0] + b[0] + c[0];
                    float my = a[1] + b[1] + c[1];
                    float mz = a[2] + b[2] + c[2];
                    float ml = Math.max(1e-5F, (float) Math.sqrt(mx * mx + my * my + mz * mz));
                    mx /= ml; my /= ml; mz /= ml;
                    float um = (u0 + u1 + u2) / 3.0F;
                    float vm = (v0 + v1 + v2) / 3.0F;

                    float fAB = eAB ? 1.0F : 0.0F;
                    float fBC = eBC ? 1.0F : 0.0F;
                    float fCA = eCA ? 1.0F : 0.0F;

                    outerTris.add(new Tri(
                            a[0] * PLANET_OUTER_RADIUS, a[1] * PLANET_OUTER_RADIUS, a[2] * PLANET_OUTER_RADIUS,
                            a[0], a[1], a[2], u0, v0, fAB,
                            b[0] * PLANET_OUTER_RADIUS, b[1] * PLANET_OUTER_RADIUS, b[2] * PLANET_OUTER_RADIUS,
                            b[0], b[1], b[2], u1, v1, fAB,
                            mx * PLANET_OUTER_RADIUS, my * PLANET_OUTER_RADIUS, mz * PLANET_OUTER_RADIUS,
                            mx, my, mz, um, vm, 0.0F));
                    outerTris.add(new Tri(
                            b[0] * PLANET_OUTER_RADIUS, b[1] * PLANET_OUTER_RADIUS, b[2] * PLANET_OUTER_RADIUS,
                            b[0], b[1], b[2], u1, v1, fBC,
                            c[0] * PLANET_OUTER_RADIUS, c[1] * PLANET_OUTER_RADIUS, c[2] * PLANET_OUTER_RADIUS,
                            c[0], c[1], c[2], u2, v2, fBC,
                            mx * PLANET_OUTER_RADIUS, my * PLANET_OUTER_RADIUS, mz * PLANET_OUTER_RADIUS,
                            mx, my, mz, um, vm, 0.0F));
                    outerTris.add(new Tri(
                            c[0] * PLANET_OUTER_RADIUS, c[1] * PLANET_OUTER_RADIUS, c[2] * PLANET_OUTER_RADIUS,
                            c[0], c[1], c[2], u2, v2, fCA,
                            a[0] * PLANET_OUTER_RADIUS, a[1] * PLANET_OUTER_RADIUS, a[2] * PLANET_OUTER_RADIUS,
                            a[0], a[1], a[2], u0, v0, fCA,
                            mx * PLANET_OUTER_RADIUS, my * PLANET_OUTER_RADIUS, mz * PLANET_OUTER_RADIUS,
                            mx, my, mz, um, vm, 0.0F));

                    innerTris.add(new Tri(
                            a[0] * plateInnerR, a[1] * plateInnerR, a[2] * plateInnerR,
                            -a[0], -a[1], -a[2], u0, v0, 1.0F,
                            mx * plateInnerR, my * plateInnerR, mz * plateInnerR,
                            -mx, -my, -mz, um, vm, 1.0F,
                            b[0] * plateInnerR, b[1] * plateInnerR, b[2] * plateInnerR,
                            -b[0], -b[1], -b[2], u1, v1, 1.0F));
                    innerTris.add(new Tri(
                            b[0] * plateInnerR, b[1] * plateInnerR, b[2] * plateInnerR,
                            -b[0], -b[1], -b[2], u1, v1, 1.0F,
                            mx * plateInnerR, my * plateInnerR, mz * plateInnerR,
                            -mx, -my, -mz, um, vm, 1.0F,
                            c[0] * plateInnerR, c[1] * plateInnerR, c[2] * plateInnerR,
                            -c[0], -c[1], -c[2], u2, v2, 1.0F));
                    innerTris.add(new Tri(
                            c[0] * plateInnerR, c[1] * plateInnerR, c[2] * plateInnerR,
                            -c[0], -c[1], -c[2], u2, v2, 1.0F,
                            mx * plateInnerR, my * plateInnerR, mz * plateInnerR,
                            -mx, -my, -mz, um, vm, 1.0F,
                            a[0] * plateInnerR, a[1] * plateInnerR, a[2] * plateInnerR,
                            -a[0], -a[1], -a[2], u0, v0, 1.0F));
                }
            }

            // 沿板块边界挤出地壳断面侧壁
            List<Tri> wallTris = new ArrayList<>(boundaryDirectedEdges.size() * 2);
            float perimeterCursor = 0.0F;
            for (int[] edge : boundaryDirectedEdges) {
                float[] a = verts.get(edge[0]);
                float[] b = verts.get(edge[1]);
                float axO = a[0] * PLANET_OUTER_RADIUS, ayO = a[1] * PLANET_OUTER_RADIUS, azO = a[2] * PLANET_OUTER_RADIUS;
                float bxO = b[0] * PLANET_OUTER_RADIUS, byO = b[1] * PLANET_OUTER_RADIUS, bzO = b[2] * PLANET_OUTER_RADIUS;
                float axI = a[0] * plateInnerR, ayI = a[1] * plateInnerR, azI = a[2] * plateInnerR;
                float bxI = b[0] * plateInnerR, byI = b[1] * plateInnerR, bzI = b[2] * plateInnerR;

                // 计算外向侧壁法线：(edgeVec) × (inwardVec)
                float ex = bxO - axO, ey = byO - ayO, ez = bzO - azO;
                float ix = axI - axO, iy = ayI - ayO, iz = azI - azO;
                float nx = ey * iz - ez * iy;
                float ny = ez * ix - ex * iz;
                float nz = ex * iy - ey * ix;
                float nl = Math.max(1e-5F, (float) Math.sqrt(nx * nx + ny * ny + nz * nz));
                nx /= nl;
                ny /= nl;
                nz /= nl;

                float segLen = (float) Math.sqrt(ex * ex + ey * ey + ez * ez);
                float wu0 = perimeterCursor;
                float wu1 = perimeterCursor + segLen;
                perimeterCursor = wu1;

                // v=0 为地表上缘，v=1 为地幔下缘
                wallTris.add(new Tri(
                        axO, ayO, azO, nx, ny, nz, wu0, 0.0F, 1.0F,
                        axI, ayI, azI, nx, ny, nz, wu0, 1.0F, 1.0F,
                        bxI, byI, bzI, nx, ny, nz, wu1, 1.0F, 1.0F));
                wallTris.add(new Tri(
                        axO, ayO, azO, nx, ny, nz, wu0, 0.0F, 1.0F,
                        bxI, byI, bzI, nx, ny, nz, wu1, 1.0F, 1.0F,
                        bxO, byO, bzO, nx, ny, nz, wu1, 0.0F, 1.0F));
            }

            // 径向炸裂方向（略微外扩 XY 留出中心视野）
            float dx = cx * 1.18F + (rng.nextFloat() - 0.5F) * 0.14F;
            float dy = cy * 1.18F + (rng.nextFloat() - 0.5F) * 0.14F;
            float dz = cz * 0.92F + (rng.nextFloat() - 0.5F) * 0.14F;
            float dl = Math.max(1e-5F, (float) Math.sqrt(dx * dx + dy * dy + dz * dz));

            float sax = (float) rng.nextGaussian();
            float say = (float) rng.nextGaussian();
            float saz = (float) rng.nextGaussian();
            float sal = Math.max(1e-5F, (float) Math.sqrt(sax * sax + say * say + saz * saz));

            float seed01 = rng.nextFloat();
            // 按距撞击轴角度与层级设置连锁延迟和飞散速度
            float impDot = cx * IMPACT_DIR_X + cy * IMPACT_DIR_Y + cz * IMPACT_DIR_Z;
            float impDist01 = Math.max(0.0F, Math.min(1.0F, (1.0F - impDot) * 0.5F));
            float waveDelay = impDist01 * 0.14F + layerTier * 0.045F + rng.nextFloat() * 0.04F;
            float speedScale = (layerTier == 0)
                    ? (1.42F + rng.nextFloat() * 0.42F)
                    : ((layerTier == 1) ? (0.88F + rng.nextFloat() * 0.30F) : (0.52F + rng.nextFloat() * 0.22F));
            float spinSpeed = (rng.nextBoolean() ? 1.0F : -1.0F)
                    * ((layerTier == 0) ? (11.0F + rng.nextFloat() * 14.0F) : (6.0F + rng.nextFloat() * 12.0F));

            float midR = 0.5F * (PLANET_OUTER_RADIUS + plateInnerR);
            builtPlates.add(new TectonicPlate(
                    cx * midR, cy * midR, cz * midR,
                    dx / dl, dy / dl, dz / dl,
                    sax / sal, say / sal, saz / sal,
                    spinSpeed, speedScale, waveDelay, seed01, layerTier,
                    outerTris.toArray(new Tri[0]),
                    wallTris.toArray(new Tri[0]),
                    innerTris.toArray(new Tri[0])));
        }

        // 2b. 内部实心岩块（48 块中层熔岩地幔 + 28 块内层晶核碎块）
        MantleChunk[] innerChunks = new MantleChunk[MANTLE_CHUNK_COUNT + CORE_CHUNK_COUNT];
        for (int i = 0; i < innerChunks.length; i++) {
            boolean isCore = i >= MANTLE_CHUNK_COUNT;
            int localIdx = isCore ? (i - MANTLE_CHUNK_COUNT) : i;
            int layerCount = isCore ? CORE_CHUNK_COUNT : MANTLE_CHUNK_COUNT;

            double y = 1.0D - (localIdx + 0.5D) * (2.0D / layerCount);
            double radXZ = Math.sqrt(Math.max(0.0D, 1.0D - y * y));
            double theta = goldenAngle * localIdx + (isCore ? 1.7D : 0.4D);
            float ux = (float) (Math.cos(theta) * radXZ) + (rng.nextFloat() - 0.5F) * 0.24F;
            float uy = (float) y + (rng.nextFloat() - 0.5F) * 0.24F;
            float uz = (float) (Math.sin(theta) * radXZ) + (rng.nextFloat() - 0.5F) * 0.24F;
            float ul = Math.max(1e-5F, (float) Math.sqrt(ux * ux + uy * uy + uz * uz));
            ux /= ul; uy /= ul; uz /= ul;

            // 同心半径分层：内核碎块 0.64~0.92，熔岩地幔 1.20~1.76
            float radius = isCore
                    ? (0.64F + rng.nextFloat() * 0.28F)
                    : (1.20F + rng.nextFloat() * 0.56F);
            float cx = ux * radius;
            float cy = uy * radius;
            float cz = uz * radius;

            float hx = isCore ? (0.075F + rng.nextFloat() * 0.065F) : (0.21F + rng.nextFloat() * 0.16F);
            float hy = isCore ? (0.070F + rng.nextFloat() * 0.060F) : (0.19F + rng.nextFloat() * 0.15F);
            float hz = isCore ? (0.075F + rng.nextFloat() * 0.065F) : (0.21F + rng.nextFloat() * 0.16F);

            float dx = ux * 1.15F + (rng.nextFloat() - 0.5F) * 0.22F;
            float dy = uy * 1.15F + (rng.nextFloat() - 0.5F) * 0.22F;
            float dz = uz * 0.90F + (rng.nextFloat() - 0.5F) * 0.22F;
            float dl = Math.max(1e-5F, (float) Math.sqrt(dx * dx + dy * dy + dz * dz));

            float sax = (float) rng.nextGaussian();
            float say = (float) rng.nextGaussian();
            float saz = (float) rng.nextGaussian();
            float sal = Math.max(1e-5F, (float) Math.sqrt(sax * sax + say * say + saz * saz));

            float impDot = ux * IMPACT_DIR_X + uy * IMPACT_DIR_Y + uz * IMPACT_DIR_Z;
            float impDist01 = Math.max(0.0F, Math.min(1.0F, (1.0F - impDot) * 0.5F));
            float waveDelay = (isCore ? 0.10F : 0.05F) + impDist01 * 0.08F + rng.nextFloat() * 0.04F;
            float speedScale = isCore
                    ? (0.14F + rng.nextFloat() * 0.14F)
                    : (0.42F + rng.nextFloat() * 0.24F);
            float spinSpeed = (rng.nextBoolean() ? 1.0F : -1.0F) * (isCore ? (18.0F + rng.nextFloat() * 26.0F) : (10.0F + rng.nextFloat() * 18.0F));
            // 0.85 = 暗黑熔岩地幔，0.40 = 炽白金内核晶屑，1.0 = 地壳侧壁
            float surfaceKind = isCore ? 0.40F : 0.85F;

            Tri[] tris = buildChunkyRockBlock(cx, cy, cz, hx, hy, hz, rng);
            innerChunks[i] = new MantleChunk(
                    cx, cy, cz,
                    dx / dl, dy / dl, dz / dl,
                    sax / sal, say / sal, saz / sal,
                    spinSpeed, speedScale, waveDelay, rng.nextFloat(), surfaceKind, tris);
        }

        // 2c. 80 面实体 3D 内核球
        List<float[]> coreVerts = new ArrayList<>(50);
        List<int[]> coreFaces = new ArrayList<>(80);
        buildSubdividedIcosphere(1, coreVerts, coreFaces);
        Tri[] innerCoreSphere = new Tri[coreFaces.size()];
        for (int fi = 0; fi < coreFaces.size(); fi++) {
            int[] f = coreFaces.get(fi);
            float[] a = coreVerts.get(f[0]);
            float[] b = coreVerts.get(f[1]);
            float[] c = coreVerts.get(f[2]);
            innerCoreSphere[fi] = makeFacetTri(
                    new float[]{a[0] * 0.64F, a[1] * 0.64F, a[2] * 0.64F},
                    new float[]{b[0] * 0.64F, b[1] * 0.64F, b[2] * 0.64F},
                    new float[]{c[0] * 0.64F, c[1] * 0.64F, c[2] * 0.64F},
                    0.0F, 0.0F, 1.0F, 0.0F, 0.5F, 1.0F);
        }

        // 3. 爆散书页与鹅毛
        BurstItem[] pages = new BurstItem[PAGE_BURST_COUNT];
        for (int i = 0; i < PAGE_BURST_COUNT; i++) {
            double ang = (2.0D * Math.PI * i) / PAGE_BURST_COUNT + (rng.nextDouble() - 0.5D) * 0.3D;
            float rad = 0.45F + rng.nextFloat() * 0.65F;
            float dx = (float) Math.cos(ang) * rad;
            float dy = (float) Math.sin(ang) * rad + 0.18F;
            float dz = (rng.nextFloat() - 0.35F) * 0.85F;
            float dl = Math.max(1e-4F, (float) Math.sqrt(dx * dx + dy * dy + dz * dz));
            pages[i] = new BurstItem(dx / dl, dy / dl, dz / dl,
                    1.2F + rng.nextFloat() * 1.9F,
                    0.16F + rng.nextFloat() * 0.14F,
                    (rng.nextBoolean() ? 1.0F : -1.0F) * (90.0F + rng.nextFloat() * 140.0F),
                    rng.nextFloat() * 6.28F,
                    0.18F + rng.nextFloat() * 0.24F);
        }

        BurstItem[] feathers = new BurstItem[FEATHER_COUNT];
        for (int i = 0; i < FEATHER_COUNT; i++) {
            double ang = (2.0D * Math.PI * i) / FEATHER_COUNT + rng.nextDouble() * 0.5D;
            float dx = (float) Math.cos(ang) * (0.6F + rng.nextFloat() * 0.5F);
            float dy = (float) Math.sin(ang) * (0.5F + rng.nextFloat() * 0.5F) + 0.25F;
            float dz = (rng.nextFloat() - 0.4F) * 0.7F;
            float dl = Math.max(1e-4F, (float) Math.sqrt(dx * dx + dy * dy + dz * dz));
            feathers[i] = new BurstItem(dx / dl, dy / dl, dz / dl,
                    0.85F + rng.nextFloat() * 1.45F,
                    0.15F + rng.nextFloat() * 0.13F,
                    (rng.nextBoolean() ? 1.0F : -1.0F) * (45.0F + rng.nextFloat() * 85.0F),
                    rng.nextFloat() * 6.28F,
                    0.26F + rng.nextFloat() * 0.32F);
        }

        // 4. 180 枚飞散微体素碎屑
        DebrisShard[] shards = new DebrisShard[DEBRIS_COUNT];
        for (int i = 0; i < DEBRIS_COUNT; i++) {
            float sx = (float) rng.nextGaussian();
            float sy = (float) rng.nextGaussian();
            float sz = (float) rng.nextGaussian();
            float sl = Math.max(1e-4F, (float) Math.sqrt(sx * sx + sy * sy + sz * sz));
            sx /= sl; sy /= sl; sz /= sl;
            float r0 = 0.50F + rng.nextFloat() * (PLANET_OUTER_RADIUS - 0.50F);
            boolean whiteCube = (i % 3 != 0);
            shards[i] = new DebrisShard(
                    sx * r0, sy * r0, sz * r0,
                    sx, sy, sz,
                    1.2F + rng.nextFloat() * 3.6F,
                    0.075F + rng.nextFloat() * 0.115F,
                    (rng.nextBoolean() ? 1.0F : -1.0F) * (25.0F + rng.nextFloat() * 65.0F),
                    whiteCube ? 1.0F : 0.08F);
        }

        // 5. 第三幕 5 层体积云团
        List<SoftCloudPuff> puffList = new ArrayList<>(56);
        int layers = 5;
        for (int layer = 0; layer < layers; layer++) {
            float z = -2.8F - layer * 3.6F;
            int count = (layer == 0) ? 10 : 12;
            float baseRx = 2.75F + (layers - 1 - layer) * 0.20F;
            float baseRy = 1.70F + (layers - 1 - layer) * 0.14F;
            for (int k = 0; k < count; k++) {
                double ang = (2.0D * Math.PI * k) / count + layer * 0.31D + (rng.nextDouble() - 0.5D) * 0.16D;
                float ca = (float) Math.cos(ang);
                float sa = (float) Math.sin(ang);
                float jitter = (rng.nextFloat() - 0.5F) * 0.65F;
                float bx = ca * (baseRx + jitter);
                float by = sa * (baseRy + jitter * 0.65F);
                float pw = 4.2F + rng.nextFloat() * 2.8F;
                float ph = pw * (0.64F + rng.nextFloat() * 0.16F);
                float alphaScale = 0.68F + rng.nextFloat() * 0.26F;
                float roll = (rng.nextFloat() - 0.5F) * 16.0F;
                puffList.add(new SoftCloudPuff(bx, by, z + (rng.nextFloat() - 0.5F) * 0.8F,
                        ca, sa, pw, ph, alphaScale, roll));
            }
        }

        // 6. 深空星场
        Star[] stars = new Star[STAR_COUNT];
        for (int i = 0; i < STAR_COUNT; i++) {
            float sx = (float) rng.nextGaussian();
            float sy = (float) rng.nextGaussian();
            float sz = (float) rng.nextGaussian();
            float sl = Math.max(1e-4F, (float) Math.sqrt(sx * sx + sy * sy + sz * sz));
            float dist = 34.0F + rng.nextFloat() * 26.0F;
            float size = (i % 11 == 0) ? (0.24F + rng.nextFloat() * 0.14F) : (0.09F + rng.nextFloat() * 0.09F);
            float tint = rng.nextFloat();
            float r = tint < 0.26F ? 0.72F : 0.97F;
            float g = tint < 0.26F ? 0.92F : 0.98F;
            stars[i] = new Star(sx / sl * dist, sy / sl * dist, sz / sl * dist,
                    size, r, g, 1.0F, 0.45F + rng.nextFloat() * 0.55F, rng.nextFloat() * 6.28318F);
        }

        return new SkyblockIntroPlanetA1(
                builtPlates.toArray(new TectonicPlate[0]),
                innerChunks,
                innerCoreSphere,
                pages,
                feathers,
                shards,
                puffList.toArray(new SoftCloudPuff[0]),
                stars);
    }

    /** 构建一块带微扰切面的闭合 3D 岩块（12 三角形，外向法线）。 */
    private static Tri[] buildChunkyRockBlock(float cx, float cy, float cz,
                                              float hx, float hy, float hz, Random rng) {
        float[][] v = new float[8][3];
        for (int i = 0; i < 8; i++) {
            float sx = ((i & 1) != 0) ? 1.0F : -1.0F;
            float sy = ((i & 2) != 0) ? 1.0F : -1.0F;
            float sz = ((i & 4) != 0) ? 1.0F : -1.0F;
            float jx = 0.78F + rng.nextFloat() * 0.42F;
            float jy = 0.78F + rng.nextFloat() * 0.42F;
            float jz = 0.78F + rng.nextFloat() * 0.42F;
            v[i][0] = cx + sx * hx * jx;
            v[i][1] = cy + sy * hy * jy;
            v[i][2] = cz + sz * hz * jz;
        }
        // 6 faces, CCW outward winding:
        // +Z (4,5,7,6), -Z (1,0,2,3), +X (5,1,3,7), -X (0,4,6,2), +Y (6,7,3,2), -Y (0,1,5,4)
        int[][] quads = {
                {4, 5, 7, 6}, {1, 0, 2, 3},
                {5, 1, 3, 7}, {0, 4, 6, 2},
                {6, 7, 3, 2}, {0, 1, 5, 4}
        };
        Tri[] tris = new Tri[12];
        int ti = 0;
        for (int[] q : quads) {
            float[] a = v[q[0]], b = v[q[1]], c = v[q[2]], d = v[q[3]];
            tris[ti++] = makeFacetTri(a, b, c, 0.0F, 0.0F, 1.0F, 0.0F, 1.0F, 1.0F);
            tris[ti++] = makeFacetTri(a, c, d, 0.0F, 0.0F, 1.0F, 1.0F, 0.0F, 1.0F);
        }
        return tris;
    }

    private static Tri makeFacetTri(float[] a, float[] b, float[] c,
                                    float u0, float v0, float u1, float v1, float u2, float v2) {
        float ex = b[0] - a[0], ey = b[1] - a[1], ez = b[2] - a[2];
        float fx = c[0] - a[0], fy = c[1] - a[1], fz = c[2] - a[2];
        float nx = ey * fz - ez * fy;
        float ny = ez * fx - ex * fz;
        float nz = ex * fy - ey * fx;
        float nl = Math.max(1e-5F, (float) Math.sqrt(nx * nx + ny * ny + nz * nz));
        nx /= nl; ny /= nl; nz /= nl;
        return new Tri(
                a[0], a[1], a[2], nx, ny, nz, u0, v0, 1.0F,
                b[0], b[1], b[2], nx, ny, nz, u1, v1, 1.0F,
                c[0], c[1], c[2], nx, ny, nz, u2, v2, 1.0F);
    }

    private static long edgeKey(int a, int b) {
        int lo = Math.min(a, b);
        int hi = Math.max(a, b);
        return (((long) lo) << 32) | (hi & 0xFFFFFFFFL);
    }

    private static float sphereU(float x, float z) {
        float u = (float) (Math.atan2(z, x) / (2.0D * Math.PI));
        return u < 0.0F ? u + 1.0F : u;
    }

    private static float sphereV(float y) {
        return (float) (0.5D - Math.asin(Math.max(-1.0D, Math.min(1.0D, y))) / Math.PI);
    }

    private static void buildSubdividedIcosphere(int subdivisions, List<float[]> verts, List<int[]> faces) {
        float t = (float) ((1.0D + Math.sqrt(5.0D)) * 0.5D);
        float[][] rawV = {
                {-1, t, 0}, {1, t, 0}, {-1, -t, 0}, {1, -t, 0},
                {0, -1, t}, {0, 1, t}, {0, -1, -t}, {0, 1, -t},
                {t, 0, -1}, {t, 0, 1}, {-t, 0, -1}, {-t, 0, 1}
        };
        for (float[] v : rawV) {
            float l = (float) Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
            verts.add(new float[]{v[0] / l, v[1] / l, v[2] / l});
        }
        int[][] rawF = {
                {0, 11, 5}, {0, 5, 1}, {0, 1, 7}, {0, 7, 10}, {0, 10, 11},
                {1, 5, 9}, {5, 11, 4}, {11, 10, 2}, {10, 7, 6}, {7, 1, 8},
                {3, 9, 4}, {3, 4, 2}, {3, 2, 6}, {3, 6, 8}, {3, 8, 9},
                {4, 9, 5}, {2, 4, 11}, {6, 2, 10}, {8, 6, 7}, {9, 8, 1}
        };
        List<int[]> cur = new ArrayList<>(rawF.length);
        for (int[] f : rawF) {
            cur.add(f);
        }

        Map<Long, Integer> midCache = new HashMap<>();
        for (int s = 0; s < subdivisions; s++) {
            List<int[]> next = new ArrayList<>(cur.size() * 4);
            for (int[] f : cur) {
                int a = midpoint(f[0], f[1], verts, midCache);
                int b = midpoint(f[1], f[2], verts, midCache);
                int c = midpoint(f[2], f[0], verts, midCache);
                next.add(new int[]{f[0], a, c});
                next.add(new int[]{f[1], b, a});
                next.add(new int[]{f[2], c, b});
                next.add(new int[]{a, b, c});
            }
            cur = next;
        }
        faces.addAll(cur);
    }

    private static int midpoint(int i0, int i1, List<float[]> verts, Map<Long, Integer> cache) {
        long key = edgeKey(i0, i1);
        Integer existing = cache.get(key);
        if (existing != null) {
            return existing;
        }
        float[] a = verts.get(i0);
        float[] b = verts.get(i1);
        float mx = (a[0] + b[0]) * 0.5F;
        float my = (a[1] + b[1]) * 0.5F;
        float mz = (a[2] + b[2]) * 0.5F;
        float l = (float) Math.sqrt(mx * mx + my * my + mz * mz);
        int idx = verts.size();
        verts.add(new float[]{mx / l, my / l, mz / l});
        cache.put(key, idx);
        return idx;
    }
}
