package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.GooseCuriosMod;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 寸鞘·明镜见切四层刀锋碰撞打铁火花粒子引擎（单图集合批 + 连续丝带拖尾 + O(1) 交换删除 + 空气快路径碰撞）：
 * <ol>
 *   <li>{@code clash_flash}：接触中心瞬发高亮膨胀十字星辉（{@code sin(πt)}）</li>
 *   <li>{@code burst}：42 帧 3D 随机倾角双层十字刀芒与高速扩散斩风冲击环</li>
 *   <li>{@code streak_head}：基于真实世界射线碰撞反弹的流光弹头与连续视角对齐冷却丝带拖尾</li>
 *   <li>{@code glint}（4 帧跳变自旋星火）与 {@code ember_shard}（双正交面速度拉伸地面多次弹跳熔融火星）</li>
 * </ol>
 *
 * <p>运行时将 49 张独立精灵动态拼合进单张 {@link DynamicTexture} 图集（保留 1px 透明防渗边并随资源重载重建），
 * 使 5 层粒子合并为 <b>1 次 Draw Call</b> 提交 GPU。
 */
public final class IaijutsuParryParticleEngine {

    private static final int MAX_PARTICLES = 640;
    private static final int MAX_BURSTS = 32;

    // 经典打铁三色温黑体冷却调色板（炽白金 -> 亮橘金 -> 冷却灰银）
    private static final int GOLD_START = 0xFFEA7A;
    private static final int GOLD_MIDDLE = 0xFFB54F;
    private static final int GOLD_END = 0xD0D0D0;

    // 满剑势或续防极意格挡专属居合苍青刀气色温
    private static final int AZURE_START = 0xEAFFFF;
    private static final int AZURE_MIDDLE = 0x52E2FF;
    private static final int AZURE_END = 0x2B74C4;

    // 精灵表索引布局（共 49 张）
    private static final int IDX_CLASH_FLASH = 0;
    private static final int IDX_STREAK_HEAD = 1;
    private static final int IDX_EMBER_SHARD = 2;
    private static final int IDX_GLINT_BASE = 3;       // 3..6 (4)
    private static final int IDX_CORE_CROSS_BASE = 7;  // 7..11 (5)
    private static final int IDX_AURA_CROSS_BASE = 12; // 12..16 (5)
    private static final int IDX_CORE_WAVE_BASE = 17;  // 17..32 (2 * 8)
    private static final int IDX_AURA_WAVE_BASE = 33;  // 33..48 (2 * 8)
    private static final int TOTAL_SPRITES = 49;

    private static final ResourceLocation[] SPRITE_LOCS = new ResourceLocation[TOTAL_SPRITES];

    static {
        SPRITE_LOCS[IDX_CLASH_FLASH] = res("textures/particle/iaijutsu_ironclad/clash_flash.png");
        SPRITE_LOCS[IDX_STREAK_HEAD] = res("textures/particle/iaijutsu_ironclad/streak_head.png");
        SPRITE_LOCS[IDX_EMBER_SHARD] = res("textures/particle/iaijutsu_ironclad/ember_shard.png");
        for (int i = 0; i < 4; i++) {
            SPRITE_LOCS[IDX_GLINT_BASE + i] = res("textures/particle/iaijutsu_ironclad/glint_" + i + ".png");
        }
        for (int i = 0; i < 5; i++) {
            SPRITE_LOCS[IDX_CORE_CROSS_BASE + i] = res("textures/particle/iaijutsu_ironclad/burst/core_cross_" + i + ".png");
            SPRITE_LOCS[IDX_AURA_CROSS_BASE + i] = res("textures/particle/iaijutsu_ironclad/burst/aura_cross_" + i + ".png");
        }
        for (int v = 0; v < 2; v++) {
            for (int f = 0; f < 8; f++) {
                SPRITE_LOCS[IDX_CORE_WAVE_BASE + v * 8 + f] = res("textures/particle/iaijutsu_ironclad/burst/core_wave_" + v + "_" + f + ".png");
                SPRITE_LOCS[IDX_AURA_WAVE_BASE + v * 8 + f] = res("textures/particle/iaijutsu_ironclad/burst/aura_wave_" + v + "_" + f + ".png");
            }
        }
    }

    private static final class SpriteAtlas {
        final DynamicTexture texture;
        final int texId;
        final float[] u0 = new float[TOTAL_SPRITES];
        final float[] v0 = new float[TOTAL_SPRITES];
        final float[] u1 = new float[TOTAL_SPRITES];
        final float[] v1 = new float[TOTAL_SPRITES];

        SpriteAtlas(DynamicTexture texture) {
            this.texture = texture;
            this.texId = texture.getId();
        }
    }

    @Nullable
    private static SpriteAtlas cachedAtlas;
    private static boolean atlasBuildFailed;

    private static final List<ClashFlash> FLASHES = new ArrayList<>();
    private static final List<ClashBurst> BURSTS = new ArrayList<>();
    private static final List<SpinningGlint> GLINTS = new ArrayList<>();
    private static final List<EmberShard> EMBERS = new ArrayList<>();
    private static final List<StreakSpark> STREAKS = new ArrayList<>();

    private static final Vector3f CAM_RIGHT = new Vector3f();
    private static final Vector3f CAM_UP = new Vector3f();
    private static final Vector3f CAM_BACK = new Vector3f();
    private static final BlockPos.MutableBlockPos SCRATCH_POS = new BlockPos.MutableBlockPos();

    // 每帧缓存锚点实体眼部位置，避免 640 粒子重复 level.getEntity() + getEyePosition()
    private static int cachedAnchorId = -1;
    @Nullable
    private static Vec3 cachedAnchorEye;

    private IaijutsuParryParticleEngine() {
    }

    private static ResourceLocation res(String path) {
        return new ResourceLocation(GooseCuriosMod.MOD_ID, path);
    }

    public static void clear() {
        FLASHES.clear();
        BURSTS.clear();
        GLINTS.clear();
        EMBERS.clear();
        STREAKS.clear();
        cachedAnchorId = -1;
        cachedAnchorEye = null;
    }

    /** 资源重载或退出世界时释放动态图集显存，确保资源包替换后重新拼合。 */
    public static void invalidateAtlas() {
        SpriteAtlas old = cachedAtlas;
        cachedAtlas = null;
        atlasBuildFailed = false;
        if (old != null) {
            if (RenderSystem.isOnRenderThread()) {
                old.texture.close();
            } else {
                RenderSystem.recordRenderCall(old.texture::close);
            }
        }
    }

    public static boolean isEmpty() {
        return FLASHES.isEmpty() && BURSTS.isEmpty() && GLINTS.isEmpty()
                && EMBERS.isEmpty() && STREAKS.isEmpty();
    }

    /** 后台线程预解码与拼合结果（纯 CPU 内存图像，不含任何 OpenGL 调用）。 */
    static final class PreparedAtlas {
        final NativeImage stitched;
        final float[] u0 = new float[TOTAL_SPRITES];
        final float[] v0 = new float[TOTAL_SPRITES];
        final float[] u1 = new float[TOTAL_SPRITES];
        final float[] v1 = new float[TOTAL_SPRITES];

        PreparedAtlas(NativeImage stitched) {
            this.stitched = stitched;
        }
    }

    /** 注册至客户端异步资源重载监听器：在后台工作线程预解码 49 张 PNG 并拼接，彻底消除首次弹刀 15-60ms 渲染线程卡顿。 */
    public static net.minecraft.server.packs.resources.PreparableReloadListener createReloadListener() {
        return new net.minecraft.server.packs.resources.SimplePreparableReloadListener<PreparedAtlas>() {
            @Override
            @Nullable
            protected PreparedAtlas prepare(net.minecraft.server.packs.resources.ResourceManager resourceManager,
                                            net.minecraft.util.profiling.ProfilerFiller profiler) {
                return prepareAtlasOffThread(resourceManager);
            }

            @Override
            protected void apply(@Nullable PreparedAtlas prepared,
                                 net.minecraft.server.packs.resources.ResourceManager resourceManager,
                                 net.minecraft.util.profiling.ProfilerFiller profiler) {
                invalidateAtlas();
                if (prepared != null) {
                    applyPreparedAtlas(prepared);
                }
            }
        };
    }

    @Nullable
    private static PreparedAtlas prepareAtlasOffThread(net.minecraft.server.packs.resources.ResourceManager resourceManager) {
        if (resourceManager == null) {
            return null;
        }
        NativeImage[] loaded = new NativeImage[TOTAL_SPRITES];
        try {
            int[] xs = new int[TOTAL_SPRITES];
            int[] ys = new int[TOTAL_SPRITES];
            int[] ws = new int[TOTAL_SPRITES];
            int[] hs = new int[TOTAL_SPRITES];
            int maxW = 0;
            long totalArea = 0L;

            for (int i = 0; i < TOTAL_SPRITES; i++) {
                Optional<Resource> resOpt = resourceManager.getResource(SPRITE_LOCS[i]);
                if (resOpt.isEmpty()) {
                    return null;
                }
                try (InputStream in = resOpt.get().open()) {
                    NativeImage img = NativeImage.read(in);
                    loaded[i] = img;
                    ws[i] = img.getWidth();
                    hs[i] = img.getHeight();
                    if (ws[i] + 2 > maxW) {
                        maxW = ws[i] + 2;
                    }
                    totalArea += (long) (ws[i] + 2) * (hs[i] + 2);
                }
            }

            // 按高度降序货架装箱（Shelf Packing）以获得最紧凑 2 次幂图集（默认资产稳落 1024x512）
            Integer[] order = new Integer[TOTAL_SPRITES];
            for (int i = 0; i < TOTAL_SPRITES; i++) {
                order[i] = i;
            }
            java.util.Arrays.sort(order, (a, b) -> Integer.compare(hs[b], hs[a]));

            int atlasW = nextPow2(Math.max(maxW, (int) Math.ceil(Math.sqrt(totalArea * 1.35D))));
            int curX = 1;
            int curY = 1;
            int rowH = 0;
            for (int idx : order) {
                int w = ws[idx];
                int h = hs[idx];
                if (curX + w + 1 > atlasW) {
                    curX = 1;
                    curY += rowH + 2;
                    rowH = 0;
                }
                xs[idx] = curX;
                ys[idx] = curY;
                curX += w + 2;
                if (h > rowH) {
                    rowH = h;
                }
            }
            int atlasH = nextPow2(curY + rowH + 1);
            if (atlasW > 4096 || atlasH > 4096) {
                return null;
            }

            NativeImage stitched = new NativeImage(NativeImage.Format.RGBA, atlasW, atlasH, false);
            try {
                stitched.fillRect(0, 0, atlasW, atlasH, 0);
                for (int i = 0; i < TOTAL_SPRITES; i++) {
                    NativeImage src = loaded[i];
                    int ox = xs[i];
                    int oy = ys[i];
                    int sw = ws[i];
                    int sh = hs[i];
                    for (int y = 0; y < sh; y++) {
                        for (int x = 0; x < sw; x++) {
                            stitched.setPixelRGBA(ox + x, oy + y, src.getPixelRGBA(x, y));
                        }
                    }
                }
                PreparedAtlas prepared = new PreparedAtlas(stitched);
                float invW = 1.0F / (float) atlasW;
                float invH = 1.0F / (float) atlasH;
                for (int i = 0; i < TOTAL_SPRITES; i++) {
                    prepared.u0[i] = xs[i] * invW;
                    prepared.v0[i] = ys[i] * invH;
                    prepared.u1[i] = (xs[i] + ws[i]) * invW;
                    prepared.v1[i] = (ys[i] + hs[i]) * invH;
                }
                return prepared;
            } catch (Throwable t) {
                stitched.close();
                return null;
            }
        } catch (Throwable ignored) {
            return null;
        } finally {
            for (NativeImage img : loaded) {
                if (img != null) {
                    img.close();
                }
            }
        }
    }

    @Nullable
    private static SpriteAtlas applyPreparedAtlas(PreparedAtlas prepared) {
        DynamicTexture dynTex = null;
        try {
            dynTex = new DynamicTexture(prepared.stitched);
            dynTex.setFilter(false, false);
            SpriteAtlas atlas = new SpriteAtlas(dynTex);
            System.arraycopy(prepared.u0, 0, atlas.u0, 0, TOTAL_SPRITES);
            System.arraycopy(prepared.v0, 0, atlas.v0, 0, TOTAL_SPRITES);
            System.arraycopy(prepared.u1, 0, atlas.u1, 0, TOTAL_SPRITES);
            System.arraycopy(prepared.v1, 0, atlas.v1, 0, TOTAL_SPRITES);
            cachedAtlas = atlas;
            atlasBuildFailed = false;
            return atlas;
        } catch (Throwable ignored) {
            if (dynTex != null) {
                dynTex.close();
            } else {
                prepared.stitched.close();
            }
            atlasBuildFailed = true;
            return null;
        }
    }

    @Nullable
    private static SpriteAtlas obtainAtlas() {
        if (cachedAtlas != null) {
            return cachedAtlas;
        }
        if (atlasBuildFailed) {
            return null;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getResourceManager() == null) {
            return null;
        }
        PreparedAtlas prepared = prepareAtlasOffThread(mc.getResourceManager());
        if (prepared == null) {
            atlasBuildFailed = true;
            return null;
        }
        return applyPreparedAtlas(prepared);
    }

    private static int nextPow2(int v) {
        int n = 1;
        while (n < v) {
            n <<= 1;
        }
        return n;
    }

    /**
     * 计算三层物理打铁火星数量 {@code [glints, embers, streaks]}（纯计算，带伤害温和缩放与硬上限防爆屏）。
     */
    public static int[] computeParticleCounts(float safeDmg, boolean preciseOrPerfect,
                                              boolean perfect, boolean fullStackAzure, boolean simplified) {
        double dmgFactor = 1.0D + Math.min(Math.max(0.0F, safeDmg), 20.0F) * 0.025D;
        if (simplified) {
            if (!preciseOrPerfect) {
                return new int[]{2, 4, 1};
            }
            if (!perfect) {
                return new int[]{
                        Math.min(5, (int) Math.round(3.0D * dmgFactor)),
                        Math.min(9, (int) Math.round(5.5D * dmgFactor)),
                        Math.min(4, (int) Math.round(3.0D * dmgFactor))
                };
            }
            return new int[]{
                    Math.min(6, (int) Math.round(3.8D * dmgFactor)),
                    Math.min(11, (int) Math.round(7.0D * dmgFactor)),
                    Math.min(6, (int) Math.round(4.0D * dmgFactor))
            };
        }
        if (!preciseOrPerfect) {
            return new int[]{3, 6, 2};
        }
        if (!perfect) {
            return new int[]{
                    Math.min(7, (int) Math.round(4.5D * dmgFactor)),
                    Math.min(12, (int) Math.round(8.0D * dmgFactor)),
                    Math.min(7, (int) Math.round(4.8D * dmgFactor))
            };
        }
        double perfMult = fullStackAzure ? 1.15D : 1.0D;
        return new int[]{
                Math.min(9, (int) Math.round(5.5D * perfMult * dmgFactor)),
                Math.min(15, (int) Math.round(9.5D * perfMult * dmgFactor)),
                Math.min(10, (int) Math.round(6.0D * perfMult * dmgFactor))
        };
    }

    public static void spawnClashBurst(double x, double y, double z, float impactYawDeg,
                                       float rawDamage, boolean preciseOrPerfect, boolean perfect, boolean fullStackAzure) {
        spawnClashBurst(-1, x, y, z, impactYawDeg, rawDamage, preciseOrPerfect, perfect, fullStackAzure, false);
    }

    public static void spawnClashBurst(int anchorEntityId, double x, double y, double z, float impactYawDeg,
                                       float rawDamage, boolean preciseOrPerfect, boolean perfect, boolean fullStackAzure) {
        spawnClashBurst(anchorEntityId, x, y, z, impactYawDeg, rawDamage, preciseOrPerfect, perfect, fullStackAzure, false);
    }

    public static void spawnClashBurst(int anchorEntityId, double x, double y, double z, float impactYawDeg,
                                       float rawDamage, boolean preciseOrPerfect, boolean perfect,
                                       boolean fullStackAzure, boolean simplified) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            return;
        }
        RandomSource rng = level.random;
        float safeDmg = Float.isFinite(rawDamage) ? Mth.clamp(rawDamage, 1.0F, 40.0F) : 6.0F;
        Entity anchor = anchorEntityId >= 0 ? level.getEntity(anchorEntityId) : null;
        Vec3 anchorEye = anchor != null ? anchor.getEyePosition(1.0F) : null;
        boolean localFirstPerson = anchor != null
                && anchor == mc.player
                && mc.options.getCameraType().isFirstPerson();
        float viewScale = simplified
                ? (localFirstPerson ? 0.68F : 0.86F)
                : (localFirstPerson ? 0.78F : 0.96F);

        boolean useAzurePalette = !simplified && perfect && fullStackAzure;
        int mainStart = useAzurePalette ? AZURE_START : GOLD_START;
        int mainMid = useAzurePalette ? AZURE_MIDDLE : GOLD_MIDDLE;
        int mainEnd = useAzurePalette ? AZURE_END : GOLD_END;

        if (preciseOrPerfect) {
            if (FLASHES.size() >= 24) {
                FLASHES.remove(0);
            }
            FLASHES.add(new ClashFlash(anchorEntityId, anchorEye, x, y, z, perfect, useAzurePalette, simplified, viewScale));
        }

        float rad = impactYawDeg * Mth.DEG_TO_RAD;
        float facingX = -Mth.sin(rad);
        float facingZ = Mth.cos(rad);
        if (preciseOrPerfect) {
            if (BURSTS.size() >= MAX_BURSTS) {
                BURSTS.remove(0);
            }
            BURSTS.add(new ClashBurst(anchorEntityId, anchorEye, x, y, z, facingX, facingZ,
                    true, perfect, useAzurePalette, simplified, viewScale, mainStart, mainMid, mainEnd, rng));
        }

        int[] counts = computeParticleCounts(safeDmg, preciseOrPerfect, perfect, useAzurePalette, simplified);
        int wantGlints = counts[0];
        int wantEmbers = counts[1];
        int wantStreaks = counts[2];

        int activeTotal = GLINTS.size() + EMBERS.size() + STREAKS.size();
        int room = Math.max(0, MAX_PARTICLES - activeTotal);
        int totalReq = wantGlints + wantEmbers + wantStreaks;
        if (totalReq > room && totalReq > 0) {
            double ratio = (double) room / totalReq;
            wantGlints = (int) Math.floor(wantGlints * ratio);
            wantEmbers = (int) Math.floor(wantEmbers * ratio);
            wantStreaks = (int) Math.floor(wantStreaks * ratio);
        }

        double upBias = rng.nextDouble() * 0.5D;
        double horizScale = Math.sqrt(Math.max(0.0D, 1.0D - upBias * upBias));
        double sideSign = rng.nextBoolean() ? 1.0D : -1.0D;
        double coneAngle = Math.toRadians((rng.nextDouble() * 2.0D - 1.0D) * 25.0D);
        double cosA = Math.cos(coneAngle);
        double sinA = Math.sin(coneAngle);
        double tangentX = -facingZ * sideSign;
        double tangentZ = facingX * sideSign;
        double prefX = (tangentX * cosA + facingX * sinA) * horizScale;
        double prefZ = (tangentZ * cosA + facingZ * sinA) * horizScale;

        int totalSpawn = wantGlints + wantEmbers + wantStreaks;
        for (int i = 0; i < totalSpawn; i++) {
            boolean isGlint = i < wantGlints;
            boolean isEmber = !isGlint && i < wantGlints + wantEmbers;

            double dirX;
            double dirY;
            double dirZ;
            int guardTries = 0;
            do {
                dirY = sampleUpwardElevation(rng.nextDouble());
                double az = rng.nextDouble() * Math.PI * 2.0D;
                double h = Math.sqrt(Math.max(0.0D, 1.0D - dirY * dirY));
                dirX = Math.cos(az) * h;
                dirZ = Math.sin(az) * h;
                double accept = coneBiasWeight(dirX * prefX + dirY * upBias + dirZ * prefZ, 0.55D)
                        * lateralSprayWeight(dirX * facingX + dirZ * facingZ);
                if (rng.nextDouble() <= accept) {
                    break;
                }
            } while (++guardTries < 8);

            double sample = rng.nextDouble();
            if (isGlint) {
                double spd = 0.34D + sample * 0.19D;
                GLINTS.add(new SpinningGlint(anchorEntityId, anchorEye, x, y, z,
                        dirX * spd, dirY * spd, dirZ * spd, viewScale, simplified, mainStart, mainMid, rng));
            } else if (isEmber) {
                double baseEmber = 0.18D + sample * sample * 0.80D;
                double spd = baseEmber * 1.65D;
                EMBERS.add(new EmberShard(anchorEntityId, anchorEye, x, y, z,
                        dirX * spd, dirY * spd, dirZ * spd, viewScale, simplified, mainMid, mainEnd, rng));
            } else {
                double var = 1.0D + (sample * 2.0D - 1.0D) * 0.50D;
                double spd = 1.28D * var * (1.0D + 0.6D * sample * sample);
                STREAKS.add(new StreakSpark(anchorEntityId, anchorEye, x, y, z,
                        dirX * spd, dirY * spd, dirZ * spd, viewScale, simplified, mainStart, mainMid, mainEnd, rng));
            }
        }
    }

    public static void tick() {
        if (isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;
        if (level == null || player == null) {
            clear();
            return;
        }
        if (IaijutsuHitlagManager.isFreezeActive()) {
            syncAnchoredPositions(level, 1.0F, true);
            return;
        }
        syncAnchoredPositions(level, 1.0F, false);

        tickSwapPop(FLASHES, ClashFlash::tick);
        tickSwapPop(BURSTS, ClashBurst::tick);
        tickSwapPop(GLINTS, p -> p.tick(level, player));
        tickSwapPop(EMBERS, p -> p.tick(level, player));
        tickSwapPop(STREAKS, p -> p.tick(level, player));
    }

    @Nullable
    private static Vec3 lookupAnchorEye(ClientLevel level, int anchorId, float partialTick) {
        if (anchorId < 0) {
            return null;
        }
        if (anchorId == cachedAnchorId) {
            return cachedAnchorEye;
        }
        Entity actor = level.getEntity(anchorId);
        cachedAnchorId = anchorId;
        cachedAnchorEye = actor != null ? actor.getEyePosition(partialTick) : null;
        return cachedAnchorEye;
    }

    private static void syncAnchoredPositions(ClientLevel level, float partialTick, boolean freezeActive) {
        cachedAnchorId = -1;
        cachedAnchorEye = null;
        for (int i = 0; i < FLASHES.size(); i++) {
            FLASHES.get(i).followAnchor(level, partialTick, freezeActive);
        }
        for (int i = 0; i < BURSTS.size(); i++) {
            BURSTS.get(i).followAnchor(level, partialTick, freezeActive);
        }
        if (freezeActive) {
            for (int i = 0; i < GLINTS.size(); i++) {
                GLINTS.get(i).followAnchorWhileFrozen(level, partialTick);
            }
            for (int i = 0; i < EMBERS.size(); i++) {
                EMBERS.get(i).followAnchorWhileFrozen(level, partialTick);
            }
            for (int i = 0; i < STREAKS.size(); i++) {
                STREAKS.get(i).followAnchorWhileFrozen(level, partialTick);
            }
        } else {
            for (int i = 0; i < GLINTS.size(); i++) {
                GLINTS.get(i).releaseFreezeAnchor();
            }
            for (int i = 0; i < EMBERS.size(); i++) {
                EMBERS.get(i).releaseFreezeAnchor();
            }
            for (int i = 0; i < STREAKS.size(); i++) {
                STREAKS.get(i).releaseFreezeAnchor();
            }
        }
        cachedAnchorId = -1;
        cachedAnchorEye = null;
    }

    private interface Ticker<T> {
        boolean tick(T item);
    }

    /** O(1) 尾部交换删除（swap-and-pop），彻底消除 ArrayList.Iterator.remove() 的 O(N²) 内存搬移。 */
    static <T> void tickSwapPop(List<T> list, Ticker<T> ticker) {
        int i = 0;
        while (i < list.size()) {
            if (!ticker.tick(list.get(i))) {
                int last = list.size() - 1;
                if (i != last) {
                    list.set(i, list.get(last));
                }
                list.remove(last);
            } else {
                i++;
            }
        }
    }

    public static void render(PoseStack poseStack, Camera camera, float partialTick) {
        if (isEmpty()) {
            return;
        }
        ClientLevel level = Minecraft.getInstance().level;
        boolean frozen = IaijutsuHitlagManager.isFreezeActive();
        if (level != null) {
            syncAnchoredPositions(level, partialTick, frozen);
        }
        Vec3 camPos = camera.getPosition();
        CAM_RIGHT.set(1.0F, 0.0F, 0.0F).rotate(camera.rotation());
        CAM_UP.set(0.0F, 1.0F, 0.0F).rotate(camera.rotation());
        CAM_BACK.set(
                CAM_RIGHT.y * CAM_UP.z - CAM_RIGHT.z * CAM_UP.y,
                CAM_RIGHT.z * CAM_UP.x - CAM_RIGHT.x * CAM_UP.z,
                CAM_RIGHT.x * CAM_UP.y - CAM_RIGHT.y * CAM_UP.x
        );

        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        poseStack.pushPose();
        try {
            Matrix4f mat = poseStack.last().pose();

            RenderSystem.disableCull();
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);

            SpriteAtlas atlas = obtainAtlas();
            if (atlas != null) {
                // 单图集 1-Draw-Call 极速路径：5 层 49 张精灵全量合批为一次绘制提交！
                RenderSystem.setShaderTexture(0, atlas.texId);
                buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
                for (int i = 0; i < FLASHES.size(); i++) {
                    FLASHES.get(i).renderAtlas(mat, buf, atlas, camPos, partialTick, frozen);
                }
                for (int i = 0; i < BURSTS.size(); i++) {
                    BURSTS.get(i).renderAtlas(mat, buf, atlas, camPos, partialTick, frozen);
                }
                for (int i = 0; i < STREAKS.size(); i++) {
                    STREAKS.get(i).renderAtlas(mat, buf, atlas, camPos, partialTick);
                }
                for (int i = 0; i < EMBERS.size(); i++) {
                    EMBERS.get(i).renderAtlas(mat, buf, atlas, camPos, partialTick);
                }
                for (int i = 0; i < GLINTS.size(); i++) {
                    GLINTS.get(i).renderAtlas(mat, buf, atlas, camPos, partialTick);
                }
                tess.end();
            } else {
                renderFallbackIndividualTextures(mat, tess, buf, camPos, partialTick, frozen);
            }
        } finally {
            if (buf.building()) {
                buf.discard();
            }
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            poseStack.popPose();
        }
    }

    private static void renderFallbackIndividualTextures(Matrix4f mat, Tesselator tess, BufferBuilder buf,
                                                         Vec3 camPos, float partialTick, boolean frozen) {
        if (!FLASHES.isEmpty()) {
            RenderSystem.setShaderTexture(0, SPRITE_LOCS[IDX_CLASH_FLASH]);
            buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            for (ClashFlash flash : FLASHES) {
                flash.renderUV(mat, buf, camPos, partialTick, frozen, 0.0F, 0.0F, 1.0F, 1.0F);
            }
            tess.end();
        }
        if (!BURSTS.isEmpty()) {
            for (ClashBurst burst : BURSTS) {
                burst.renderFallback(mat, tess, buf, camPos, partialTick, frozen);
            }
        }
        if (!STREAKS.isEmpty()) {
            RenderSystem.setShaderTexture(0, SPRITE_LOCS[IDX_STREAK_HEAD]);
            buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            for (StreakSpark streak : STREAKS) {
                streak.renderUV(mat, buf, camPos, partialTick, 0.0F, 0.0F, 1.0F, 1.0F);
            }
            tess.end();
        }
        if (!EMBERS.isEmpty()) {
            RenderSystem.setShaderTexture(0, SPRITE_LOCS[IDX_EMBER_SHARD]);
            buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            for (EmberShard ember : EMBERS) {
                ember.renderUV(mat, buf, camPos, partialTick, 0.0F, 0.0F, 1.0F, 1.0F);
            }
            tess.end();
        }
        if (!GLINTS.isEmpty()) {
            for (int frame = 0; frame < 4; frame++) {
                boolean any = false;
                for (SpinningGlint sp : GLINTS) {
                    if (sp.frame == frame) {
                        any = true;
                        break;
                    }
                }
                if (!any) {
                    continue;
                }
                RenderSystem.setShaderTexture(0, SPRITE_LOCS[IDX_GLINT_BASE + frame]);
                buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
                for (SpinningGlint sp : GLINTS) {
                    if (sp.frame == frame) {
                        sp.renderUV(mat, buf, camPos, partialTick, 0.0F, 0.0F, 1.0F, 1.0F);
                    }
                }
                tess.end();
            }
        }
    }

    // ===================== 物理与色温插值工具 =====================

    /** 快速判断短线段起终点是否均位于同一空气方块内（>90% 空中飞行 tick 直接绕过昂贵的 level.clip 与 VoxelShape 分配）。 */
    private static boolean isSameAirBlock(ClientLevel level, double x0, double y0, double z0, double x1, double y1, double z1) {
        int bx0 = Mth.floor(x0);
        int by0 = Mth.floor(y0);
        int bz0 = Mth.floor(z0);
        int bx1 = Mth.floor(x1);
        int by1 = Mth.floor(y1);
        int bz1 = Mth.floor(z1);
        if (bx0 == bx1 && by0 == by1 && bz0 == bz1) {
            return level.getBlockState(SCRATCH_POS.set(bx0, by0, bz0)).isAir();
        }
        // 跨越相邻 1 格且起终点两格均为空气时（曼哈顿距离 1），直线段必只经过这两格
        if (Math.abs(bx1 - bx0) + Math.abs(by1 - by0) + Math.abs(bz1 - bz0) == 1) {
            return level.getBlockState(SCRATCH_POS.set(bx0, by0, bz0)).isAir()
                    && level.getBlockState(SCRATCH_POS.set(bx1, by1, bz1)).isAir();
        }
        return false;
    }

    /**
     * 快速判断带半宽 {@code halfExtent} 的微小碰撞盒起终点是否严格处于同一空气方块内，
     * 且正下方邻格亦为空气（规避栅栏/墙等 1.5 格高碰撞箱及贴地 AABB 边界穿模）。
     */
    private static boolean isSameAirBox(ClientLevel level, double x0, double y0, double z0,
                                        double x1, double y1, double z1, double halfExtent) {
        int bx = Mth.floor(Math.min(x0, x1) - halfExtent);
        if (bx != Mth.floor(Math.max(x0, x1) + halfExtent)) {
            return false;
        }
        int by = Mth.floor(Math.min(y0, y1) - halfExtent);
        if (by != Mth.floor(Math.max(y0, y1) + halfExtent)) {
            return false;
        }
        int bz = Mth.floor(Math.min(z0, z1) - halfExtent);
        if (bz != Mth.floor(Math.max(z0, z1) + halfExtent)) {
            return false;
        }
        return level.getBlockState(SCRATCH_POS.set(bx, by, bz)).isAir()
                && level.getBlockState(SCRATCH_POS.set(bx, by - 1, bz)).isAir();
    }

    private static double sampleUpwardElevation(double sample) {
        double bias = 0.8D;
        return (Math.sqrt((1.0D - bias) * (1.0D - bias) + 4.0D * bias * sample) - 1.0D) / bias;
    }

    private static double coneBiasWeight(double dot, double bias) {
        return (1.0D + bias * Mth.clamp(dot, -1.0D, 1.0D)) / (1.0D + bias);
    }

    private static double lateralSprayWeight(double forwardDot) {
        double d = Mth.clamp(forwardDot, -1.0D, 1.0D);
        return 1.0D - 0.35D * d * d;
    }

    private static double reflectWithFriction(double velocity, double normal, double dot, double rebound, double surfaceRetention) {
        return (velocity - dot * normal) * surfaceRetention - dot * normal * rebound;
    }

    private static float fadeOpacity(float time, float lifetime, float span) {
        if (span <= 0.0F) {
            return time < lifetime ? 1.0F : 0.0F;
        }
        return Mth.clamp((lifetime - time) / Math.min(span, lifetime), 0.0F, 1.0F);
    }

    private static int blendColor(int a, int b, double t) {
        t = Mth.clamp(t, 0.0D, 1.0D);
        int r = (int) Math.round(((a >> 16) & 255) * (1.0D - t) + ((b >> 16) & 255) * t);
        int g = (int) Math.round(((a >> 8) & 255) * (1.0D - t) + ((b >> 8) & 255) * t);
        int bl = (int) Math.round((a & 255) * (1.0D - t) + (b & 255) * t);
        return (r << 16) | (g << 8) | bl;
    }

    private static int coolingGradient(double cooling, int start, int middle, int end) {
        return cooling <= 0.5D
                ? blendColor(start, middle, cooling * 2.0D)
                : blendColor(middle, end, (cooling - 0.5D) * 2.0D);
    }

    private static void emitBillboardQuad(Matrix4f mat, BufferBuilder buf,
                                          float cx, float cy, float cz,
                                          float rx, float ry, float rz,
                                          float ux, float uy, float uz,
                                          boolean mirrorU, int rgb, float alpha,
                                          float su0, float sv0, float su1, float sv1) {
        int a = Mth.clamp(Math.round(alpha * 255.0F), 0, 255);
        if (a <= 2) {
            return;
        }
        int r = (rgb >> 16) & 255;
        int g = (rgb >> 8) & 255;
        int b = rgb & 255;
        float u0 = mirrorU ? su1 : su0;
        float u1 = mirrorU ? su0 : su1;

        buf.vertex(mat, cx - rx - ux, cy - ry - uy, cz - rz - uz).uv(u1, sv1).color(r, g, b, a).endVertex();
        buf.vertex(mat, cx - rx + ux, cy - ry + uy, cz - rz + uz).uv(u1, sv0).color(r, g, b, a).endVertex();
        buf.vertex(mat, cx + rx + ux, cy + ry + uy, cz + rz + uz).uv(u0, sv0).color(r, g, b, a).endVertex();
        buf.vertex(mat, cx + rx - ux, cy + ry - uy, cz + rz - uz).uv(u0, sv1).color(r, g, b, a).endVertex();
    }

    // ===================== L1: 接触十字闪光 =====================

    private static final class ClashFlash {
        private final int anchorId;
        private double anchorX, anchorY, anchorZ;
        private boolean hasAnchor;
        private double x, y, z;
        private final float baseSize;
        private final int tintRgb;
        private final int lifetime = 3;
        private int age;

        ClashFlash(int anchorId, Vec3 anchorEye, double x, double y, double z,
                   boolean perfect, boolean azure, boolean simplified, float viewScale) {
            this.anchorId = anchorId;
            if (anchorEye != null) {
                this.anchorX = anchorEye.x;
                this.anchorY = anchorEye.y;
                this.anchorZ = anchorEye.z;
                this.hasAnchor = true;
            }
            this.x = x;
            this.y = y;
            this.z = z;
            float rawSize = simplified
                    ? (perfect ? 0.20F : 0.16F)
                    : (azure ? 0.30F : (perfect ? 0.26F : 0.20F));
            this.baseSize = rawSize * viewScale;
            this.tintRgb = azure ? 0xECFFFF : 0xFFFBE6;
        }

        void followAnchor(ClientLevel level, float partialTick, boolean freezeActive) {
            if (!hasAnchor || anchorId < 0 || (!freezeActive && age >= 2)) {
                return;
            }
            Vec3 eye = lookupAnchorEye(level, anchorId, partialTick);
            if (eye == null) {
                hasAnchor = false;
                return;
            }
            x += eye.x - anchorX;
            y += eye.y - anchorY;
            z += eye.z - anchorZ;
            anchorX = eye.x;
            anchorY = eye.y;
            anchorZ = eye.z;
        }

        boolean tick() {
            return ++age < lifetime;
        }

        void renderAtlas(Matrix4f mat, BufferBuilder buf, SpriteAtlas atlas, Vec3 camPos, float partial, boolean frozen) {
            renderUV(mat, buf, camPos, partial, frozen,
                    atlas.u0[IDX_CLASH_FLASH], atlas.v0[IDX_CLASH_FLASH],
                    atlas.u1[IDX_CLASH_FLASH], atlas.v1[IDX_CLASH_FLASH]);
        }

        void renderUV(Matrix4f mat, BufferBuilder buf, Vec3 camPos, float partial, boolean frozen,
                      float u0, float v0, float u1, float v1) {
            float rawT = (age + (frozen ? 0.65F : partial)) / lifetime;
            float t = Mth.clamp(Math.max(age == 0 ? 0.26F : 0.0F, rawT), 0.0F, 1.0F);
            float alpha = 0.68F * (1.0F - 0.45F * t);
            float size = baseSize * Mth.sin(t * (float) Math.PI);
            if (size <= 0.01F || alpha <= 0.02F) {
                return;
            }
            float cx = (float) (x - camPos.x);
            float cy = (float) (y - camPos.y);
            float cz = (float) (z - camPos.z);
            emitBillboardQuad(mat, buf, cx, cy, cz,
                    CAM_RIGHT.x * size, CAM_RIGHT.y * size, CAM_RIGHT.z * size,
                    CAM_UP.x * size, CAM_UP.y * size, CAM_UP.z * size,
                    false, tintRgb, alpha, u0, v0, u1, v1);
        }
    }

    // ===================== L2: 十字刀芒与斩风冲击环 =====================

    private static final class ClashBurst {
        private final int anchorId;
        private double anchorX, anchorY, anchorZ;
        private boolean hasAnchor;
        private double x, y, z;
        private final float starHalf;
        private final float ringHalf;
        private final float durationTicks;
        private final int lifetime;
        private final boolean showRing;
        private final int ringVariant;
        private final boolean starMirrored;
        private final boolean ringMirrored;
        private final float initialRot;
        private final float spinPerTick;
        private final float[] ringTilt = new float[6];
        private final float[] starTilt = new float[6];
        private final float planeBX, planeBZ;
        private final boolean hasPlane;
        private final int startColor, middleColor, endColor;
        private final float[] scratchAxes = new float[6];
        private int age;

        ClashBurst(int anchorId, Vec3 anchorEye, double x, double y, double z, float facingX, float facingZ,
                   boolean preciseOrPerfect, boolean perfect, boolean apex, boolean simplified, float viewScale,
                   int startCol, int midCol, int endCol, RandomSource rng) {
            this.anchorId = anchorId;
            if (anchorEye != null) {
                this.anchorX = anchorEye.x;
                this.anchorY = anchorEye.y;
                this.anchorZ = anchorEye.z;
                this.hasAnchor = true;
            }
            this.x = x;
            this.y = y;
            this.z = z;
            this.durationTicks = simplified ? 9.5F : 10.5F;
            if (simplified) {
                this.starHalf = (perfect ? 0.42F : 0.35F) * viewScale;
                this.ringHalf = 0.56F * viewScale;
            } else {
                this.starHalf = (apex ? 0.60F : (perfect ? 0.54F : 0.46F)) * viewScale;
                this.ringHalf = (apex ? 0.78F : 0.70F) * viewScale;
            }
            this.showRing = perfect;
            this.ringVariant = rng.nextInt(2);
            this.starMirrored = rng.nextBoolean();
            this.ringMirrored = rng.nextBoolean();
            this.initialRot = rng.nextFloat() * Mth.TWO_PI;
            this.spinPerTick = (rng.nextBoolean() ? 1.0F : -1.0F) * ((float) Math.toRadians(90.0D) / 20.0F);

            float rtA = (rng.nextBoolean() ? 1.0F : -1.0F) * (float) Math.toRadians(rng.nextFloat() * 55.0F);
            float rtB = (rng.nextBoolean() ? 1.0F : -1.0F) * (float) Math.toRadians(rng.nextFloat() * 45.0F);
            float rtC = rng.nextFloat() * Mth.TWO_PI;
            ringTilt[0] = Mth.sin(rtA); ringTilt[1] = Mth.cos(rtA);
            ringTilt[2] = Mth.sin(rtB); ringTilt[3] = Mth.cos(rtB);
            ringTilt[4] = Mth.sin(rtC); ringTilt[5] = Mth.cos(rtC);

            float stA = (rng.nextBoolean() ? 1.0F : -1.0F) * (float) Math.toRadians(rng.nextFloat() * 55.0F);
            float stB = (rng.nextBoolean() ? 1.0F : -1.0F) * (float) Math.toRadians(rng.nextFloat() * 45.0F);
            starTilt[0] = Mth.sin(stA); starTilt[1] = Mth.cos(stA);
            starTilt[2] = Mth.sin(stB); starTilt[3] = Mth.cos(stB);

            float flen = Mth.sqrt(facingX * facingX + facingZ * facingZ);
            if (flen > 1.0E-4F) {
                this.planeBX = -facingZ / flen;
                this.planeBZ = facingX / flen;
                this.hasPlane = true;
            } else {
                this.planeBX = 1.0F;
                this.planeBZ = 0.0F;
                this.hasPlane = false;
            }
            this.startColor = startCol;
            this.middleColor = midCol;
            this.endColor = endCol;
            this.lifetime = (int) Math.ceil(durationTicks * 8.0F / 11.0F);
        }

        void followAnchor(ClientLevel level, float partialTick, boolean freezeActive) {
            if (!hasAnchor || anchorId < 0 || (!freezeActive && age >= 2)) {
                return;
            }
            Vec3 eye = lookupAnchorEye(level, anchorId, partialTick);
            if (eye == null) {
                hasAnchor = false;
                return;
            }
            x += eye.x - anchorX;
            y += eye.y - anchorY;
            z += eye.z - anchorZ;
            anchorX = eye.x;
            anchorY = eye.y;
            anchorZ = eye.z;
        }

        boolean tick() {
            return ++age < lifetime;
        }

        void renderAtlas(Matrix4f mat, BufferBuilder buf, SpriteAtlas atlas, Vec3 camPos, float partial, boolean frozen) {
            float f = age + (frozen ? 1.25F : partial);
            if (f >= durationTicks * 8.0F / 11.0F) {
                return;
            }
            float f1 = f / durationTicks;
            int phaseIdx = (int) (f1 * 11.0F);
            float cx = (float) (x - camPos.x) + CAM_BACK.x * 0.006F;
            float cy = (float) (y - camPos.y) + CAM_BACK.y * 0.006F;
            float cz = (float) (z - camPos.z) + CAM_BACK.z * 0.006F;

            int tintCol = coolingGradient(f1, startColor, middleColor, endColor);
            int coreCol = blendColor(0xFFFFFF, tintCol, 0.55D);

            if (showRing && phaseIdx >= 3) {
                float ringProg = (f1 * 11.0F - 3.0F) * 1.6F / 8.0F;
                if (ringProg >= 0.0F && ringProg < 1.0F) {
                    int ringFrame = Math.min(7, (int) (ringProg * 8.0F));
                    float[] ax = computeAxes(ringTilt, ringHalf);
                    int cIdx = IDX_CORE_WAVE_BASE + ringVariant * 8 + ringFrame;
                    int aIdx = IDX_AURA_WAVE_BASE + ringVariant * 8 + ringFrame;
                    emitBillboardQuad(mat, buf, cx, cy, cz, ax[0], ax[1], ax[2], ax[3], ax[4], ax[5],
                            ringMirrored, coreCol, 0.95F, atlas.u0[cIdx], atlas.v0[cIdx], atlas.u1[cIdx], atlas.v1[cIdx]);
                    emitBillboardQuad(mat, buf, cx, cy, cz, ax[0], ax[1], ax[2], ax[3], ax[4], ax[5],
                            ringMirrored, tintCol, 0.90F, atlas.u0[aIdx], atlas.v0[aIdx], atlas.u1[aIdx], atlas.v1[aIdx]);
                }
            }

            if (phaseIdx >= 0 && phaseIdx < 5) {
                float rot = initialRot + f * spinPerTick;
                starTilt[4] = Mth.sin(rot);
                starTilt[5] = Mth.cos(rot);
                float[] ax = computeAxes(starTilt, starHalf);
                int cIdx = IDX_CORE_CROSS_BASE + phaseIdx;
                int aIdx = IDX_AURA_CROSS_BASE + phaseIdx;
                emitBillboardQuad(mat, buf, cx, cy, cz, ax[0], ax[1], ax[2], ax[3], ax[4], ax[5],
                        starMirrored, coreCol, 1.0F, atlas.u0[cIdx], atlas.v0[cIdx], atlas.u1[cIdx], atlas.v1[cIdx]);
                emitBillboardQuad(mat, buf, cx, cy, cz, ax[0], ax[1], ax[2], ax[3], ax[4], ax[5],
                        starMirrored, tintCol, 0.95F, atlas.u0[aIdx], atlas.v0[aIdx], atlas.u1[aIdx], atlas.v1[aIdx]);
            }
        }

        void renderFallback(Matrix4f mat, Tesselator tess, BufferBuilder buf, Vec3 camPos, float partial, boolean frozen) {
            float f = age + (frozen ? 1.25F : partial);
            if (f >= durationTicks * 8.0F / 11.0F) {
                return;
            }
            float f1 = f / durationTicks;
            int phaseIdx = (int) (f1 * 11.0F);
            float cx = (float) (x - camPos.x) + CAM_BACK.x * 0.006F;
            float cy = (float) (y - camPos.y) + CAM_BACK.y * 0.006F;
            float cz = (float) (z - camPos.z) + CAM_BACK.z * 0.006F;

            int tintCol = coolingGradient(f1, startColor, middleColor, endColor);
            int coreCol = blendColor(0xFFFFFF, tintCol, 0.55D);

            if (showRing && phaseIdx >= 3) {
                float ringProg = (f1 * 11.0F - 3.0F) * 1.6F / 8.0F;
                if (ringProg >= 0.0F && ringProg < 1.0F) {
                    int ringFrame = Math.min(7, (int) (ringProg * 8.0F));
                    float[] ax = computeAxes(ringTilt, ringHalf);
                    drawImpactLayerFallback(mat, tess, buf, SPRITE_LOCS[IDX_CORE_WAVE_BASE + ringVariant * 8 + ringFrame], ringMirrored, coreCol, 0.95F, cx, cy, cz, ax);
                    drawImpactLayerFallback(mat, tess, buf, SPRITE_LOCS[IDX_AURA_WAVE_BASE + ringVariant * 8 + ringFrame], ringMirrored, tintCol, 0.90F, cx, cy, cz, ax);
                }
            }
            if (phaseIdx >= 0 && phaseIdx < 5) {
                float rot = initialRot + f * spinPerTick;
                starTilt[4] = Mth.sin(rot);
                starTilt[5] = Mth.cos(rot);
                float[] ax = computeAxes(starTilt, starHalf);
                drawImpactLayerFallback(mat, tess, buf, SPRITE_LOCS[IDX_CORE_CROSS_BASE + phaseIdx], starMirrored, coreCol, 1.0F, cx, cy, cz, ax);
                drawImpactLayerFallback(mat, tess, buf, SPRITE_LOCS[IDX_AURA_CROSS_BASE + phaseIdx], starMirrored, tintCol, 0.95F, cx, cy, cz, ax);
            }
        }

        private void drawImpactLayerFallback(Matrix4f mat, Tesselator tess, BufferBuilder buf,
                                             ResourceLocation tex, boolean mirror, int col, float alpha,
                                             float cx, float cy, float cz, float[] ax) {
            RenderSystem.setShaderTexture(0, tex);
            buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            emitBillboardQuad(mat, buf, cx, cy, cz, ax[0], ax[1], ax[2], ax[3], ax[4], ax[5], mirror, col, alpha, 0.0F, 0.0F, 1.0F, 1.0F);
            tess.end();
        }

        private float[] computeAxes(float[] t, float size) {
            float upX = hasPlane ? 0.0F : CAM_UP.x;
            float upY = hasPlane ? 1.0F : CAM_UP.y;
            float upZ = hasPlane ? 0.0F : CAM_UP.z;
            float rtX = hasPlane ? planeBX : CAM_RIGHT.x;
            float rtY = hasPlane ? 0.0F : CAM_RIGHT.y;
            float rtZ = hasPlane ? planeBZ : CAM_RIGHT.z;

            float nX = upY * rtZ - upZ * rtY;
            float nY = upZ * rtX - upX * rtZ;
            float nZ = upX * rtY - upY * rtX;

            float aX = rtX * t[1] + nX * t[0];
            float aY = rtY * t[1] + nY * t[0];
            float aZ = rtZ * t[1] + nZ * t[0];

            float bX = nX * t[1] - rtX * t[0];
            float bY = nY * t[1] - rtY * t[0];
            float bZ = nZ * t[1] - rtZ * t[0];

            float cX = upX * t[3] + bX * t[2];
            float cY = upY * t[3] + bY * t[2];
            float cZ = upZ * t[3] + bZ * t[2];

            scratchAxes[0] = (aX * t[5] - cX * t[4]) * size;
            scratchAxes[1] = (aY * t[5] - cY * t[4]) * size;
            scratchAxes[2] = (aZ * t[5] - cZ * t[4]) * size;
            scratchAxes[3] = (cX * t[5] + aX * t[4]) * size;
            scratchAxes[4] = (cY * t[5] + aY * t[4]) * size;
            scratchAxes[5] = (cZ * t[5] + aZ * t[4]) * size;
            return scratchAxes;
        }
    }

    // ===================== L3: 流光弹头与连续丝带拖尾（20x 顶点与 32x 内存缩减） =====================

    private static final class StreakSpark {
        private final int anchorId;
        private double anchorX, anchorY, anchorZ;
        private boolean freezeAnchored;
        private double x, y, z, xo, yo, zo;
        private double xd, yd, zd;
        private final int headLife;
        private final int trailLife;
        private final int lifetime;
        private final double gravity;
        private final double retention;
        private final float width;
        private final float headWidth;
        private final int startCol, midCol, endCol;

        // 环形缓冲区仅保存每 tick 起终点 [ax, ay, az, bx, by, bz]（1 条连续丝带 Quad 替代原 20 个重叠方块）
        private final double[] segEndpoints;
        private final int[] groupBorn;
        private final float[] groupCooling;
        private final int groupCap;
        private int groupCursor;
        private int activeGroups;

        private int impacts;
        private int groundImpacts;
        private boolean stopped;
        private int age;

        StreakSpark(int anchorId, Vec3 anchorEye, double x, double y, double z, double dx, double dy, double dz,
                    float viewScale, boolean simplified, int startCol, int midCol, int endCol, RandomSource rng) {
            this.anchorId = anchorId;
            if (anchorEye != null) {
                this.anchorX = anchorEye.x;
                this.anchorY = anchorEye.y;
                this.anchorZ = anchorEye.z;
                this.freezeAnchored = true;
            }
            this.x = this.xo = x;
            this.y = this.yo = y;
            this.z = this.zo = z;
            this.xd = dx;
            this.yd = dy;
            this.zd = dz;
            this.trailLife = simplified ? 3 : 4;
            this.width = (simplified ? 0.0085F : 0.0108F) * viewScale;
            this.headWidth = (simplified ? 0.0115F : 0.0145F) * viewScale;
            this.startCol = startCol;
            this.midCol = midCol;
            this.endCol = endCol;

            double lifeVar = 0.65D + rng.nextDouble() * 0.70D;
            this.headLife = Math.max(3, (int) Math.round(9 * lifeVar));
            this.lifetime = this.headLife + this.trailLife + 1;
            this.gravity = 0.018D * (0.75D + rng.nextDouble() * 0.50D);
            this.retention = 0.78D + (rng.nextDouble() - 0.5D) * 0.06D;

            this.groupCap = Math.min(headLife, trailLife + 1);
            this.segEndpoints = new double[groupCap * 6];
            this.groupBorn = new int[groupCap];
            this.groupCooling = new float[groupCap];
        }

        void followAnchorWhileFrozen(ClientLevel level, float partialTick) {
            if (!freezeAnchored || age > 0 || anchorId < 0) {
                return;
            }
            Vec3 eye = lookupAnchorEye(level, anchorId, partialTick);
            if (eye == null) {
                freezeAnchored = false;
                return;
            }
            double dx = eye.x - anchorX;
            double dy = eye.y - anchorY;
            double dz = eye.z - anchorZ;
            x += dx; xo += dx;
            y += dy; yo += dy;
            z += dz; zo += dz;
            anchorX = eye.x;
            anchorY = eye.y;
            anchorZ = eye.z;
        }

        void releaseFreezeAnchor() {
            freezeAnchored = false;
        }

        boolean tick(ClientLevel level, LocalPlayer player) {
            xo = x; yo = y; zo = z;
            if (age++ >= lifetime) {
                return false;
            }
            while (activeGroups > 0) {
                int oldestIdx = (groupCursor - activeGroups + groupCap) % groupCap;
                if (age - 1 - groupBorn[oldestIdx] >= trailLife) {
                    activeGroups--;
                } else {
                    break;
                }
            }

            if (!stopped && age <= headLife) {
                yd -= gravity;
                double startX = x, startY = y, startZ = z;
                moveWithWorldBounce(level, player);
                xd *= retention;
                yd *= retention;
                zd *= retention;

                double segDx = x - startX, segDy = y - startY, segDz = z - startZ;
                if (segDx * segDx + segDy * segDy + segDz * segDz > 1.0E-6D) {
                    emitTrailSegment(startX, startY, startZ, x, y, z, age - 1,
                            1.0F - fadeOpacity(age - 1, headLife, 4.0F));
                }
            }
            return true;
        }

        private void moveWithWorldBounce(ClientLevel level, LocalPlayer player) {
            double rem = 1.0D;
            for (int b = 0; b < 2 && rem > 1.0E-4D; b++) {
                double nxPos = x + xd * rem;
                double nyPos = y + yd * rem;
                double nzPos = z + zd * rem;
                if (isSameAirBlock(level, x, y, z, nxPos, nyPos, nzPos)) {
                    x = nxPos;
                    y = nyPos;
                    z = nzPos;
                    return;
                }
                Vec3 from = new Vec3(x, y, z);
                Vec3 to = new Vec3(nxPos, nyPos, nzPos);
                BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                if (hit.getType() != HitResult.Type.BLOCK) {
                    x = nxPos; y = nyPos; z = nzPos;
                    return;
                }
                if (hit.isInside()) {
                    stopped = true;
                    xd = yd = zd = 0.0D;
                    return;
                }
                Vec3 loc = hit.getLocation();
                double nx = hit.getDirection().getStepX();
                double ny = hit.getDirection().getStepY();
                double nz = hit.getDirection().getStepZ();
                x = loc.x + nx * 0.003D;
                y = loc.y + ny * 0.003D;
                z = loc.z + nz * 0.003D;

                double rebound = 0.30D * Math.pow(0.50D, Math.min(impacts++, 8));
                double dot = xd * nx + yd * ny + zd * nz;
                xd = reflectWithFriction(xd, nx, dot, rebound, 0.86D);
                yd = reflectWithFriction(yd, ny, dot, rebound, 0.86D);
                zd = reflectWithFriction(zd, nz, dot, rebound, 0.86D);

                if (ny > 0.0D && ++groundImpacts >= 3 && Math.abs(yd) <= gravity * 1.6D && xd * xd + zd * zd < 0.01D) {
                    stopped = true;
                    xd = yd = zd = 0.0D;
                    return;
                }
                double frac = from.distanceTo(loc) / Math.max(1.0E-5D, from.distanceTo(to));
                rem *= Math.max(0.0D, 1.0D - frac);
            }
        }

        private void emitTrailSegment(double ax, double ay, double az, double bx, double by, double bz, int bornTick, float cool) {
            if (activeGroups == groupCap) {
                activeGroups--;
            }
            int idx = groupCursor;
            groupBorn[idx] = bornTick;
            groupCooling[idx] = cool;
            int p = idx * 6;
            segEndpoints[p] = ax;
            segEndpoints[p + 1] = ay;
            segEndpoints[p + 2] = az;
            segEndpoints[p + 3] = bx;
            segEndpoints[p + 4] = by;
            segEndpoints[p + 5] = bz;
            groupCursor = (groupCursor + 1) % groupCap;
            activeGroups++;
        }

        void renderAtlas(Matrix4f mat, BufferBuilder buf, SpriteAtlas atlas, Vec3 camPos, float partial) {
            renderUV(mat, buf, camPos, partial,
                    atlas.u0[IDX_STREAK_HEAD], atlas.v0[IDX_STREAK_HEAD],
                    atlas.u1[IDX_STREAK_HEAD], atlas.v1[IDX_STREAK_HEAD]);
        }

        void renderUV(Matrix4f mat, BufferBuilder buf, Vec3 camPos, float partial,
                      float u0, float v0, float u1, float v1) {
            float now = Math.max(0.0F, (age - 1) + partial);
            float uMid = (u0 + u1) * 0.5F;
            float vMid = (v0 + v1) * 0.5F;
            float uHalf = (u1 - u0) * 0.35F;
            float vHalf = (v1 - v0) * 0.35F;
            float ru0 = uMid - uHalf;
            float ru1 = uMid + uHalf;
            float rv0 = vMid - vHalf;
            float rv1 = vMid + vHalf;

            for (int g = 0; g < activeGroups; g++) {
                int idx = (groupCursor - activeGroups + g + groupCap) % groupCap;
                int born = groupBorn[idx];
                float trailAge = now - born;
                if (trailAge >= trailLife) {
                    continue;
                }
                float fade = fadeOpacity(trailAge, trailLife, 4.0F);
                int a = Mth.clamp(Math.round(fade * 255.0F), 0, 255);
                if (a <= 2) {
                    continue;
                }
                float cool = groupCooling[idx] + (1.0F - groupCooling[idx]) * (1.0F - fade);
                int col = coolingGradient(cool, startCol, midCol, endCol);
                int r = (col >> 16) & 255;
                int gr = (col >> 8) & 255;
                int b = col & 255;
                float shrink = 1.0F - 0.50F * Mth.clamp(trailAge / trailLife, 0.0F, 1.0F);
                float halfW = width * shrink;

                int p = idx * 6;
                float ax = (float) (segEndpoints[p] - camPos.x);
                float ay = (float) (segEndpoints[p + 1] - camPos.y);
                float az = (float) (segEndpoints[p + 2] - camPos.z);
                float bx = (float) (segEndpoints[p + 3] - camPos.x);
                float by = (float) (segEndpoints[p + 4] - camPos.y);
                float bz = (float) (segEndpoints[p + 5] - camPos.z);

                float dx = bx - ax;
                float dy = by - ay;
                float dz = bz - az;
                // 相机空间垂直侧向量 = dir × viewVec（其中 mid 点即为相机到丝带的向量）
                float mx = (ax + bx) * 0.5F;
                float my = (ay + by) * 0.5F;
                float mz = (az + bz) * 0.5F;
                float sx = dy * mz - dz * my;
                float sy = dz * mx - dx * mz;
                float sz = dx * my - dy * mx;
                float slenSq = sx * sx + sy * sy + sz * sz;
                if (slenSq < 1.0E-8F) {
                    sx = CAM_RIGHT.x * halfW;
                    sy = CAM_RIGHT.y * halfW;
                    sz = CAM_RIGHT.z * halfW;
                } else {
                    float inv = halfW / Mth.sqrt(slenSq);
                    sx *= inv;
                    sy *= inv;
                    sz *= inv;
                }
                // 尾端微淡、首端全亮，形成流畅热冷却流光丝带
                int aTail = Math.max(2, (a * 7) / 10);
                buf.vertex(mat, ax - sx, ay - sy, az - sz).uv(ru0, rv1).color(r, gr, b, aTail).endVertex();
                buf.vertex(mat, ax + sx, ay + sy, az + sz).uv(ru0, rv0).color(r, gr, b, aTail).endVertex();
                buf.vertex(mat, bx + sx, by + sy, bz + sz).uv(ru1, rv0).color(r, gr, b, a).endVertex();
                buf.vertex(mat, bx - sx, by - sy, bz - sz).uv(ru1, rv1).color(r, gr, b, a).endVertex();
            }

            if (now < headLife) {
                float headFade = fadeOpacity(now, headLife, 4.0F);
                if (headFade > 0.02F) {
                    float sz = headWidth * (1.0F - 0.30F * Mth.clamp(now / headLife, 0.0F, 1.0F));
                    int col = coolingGradient(1.0F - headFade, startCol, midCol, endCol);
                    float hx = (float) (Mth.lerp(partial, xo, x) - camPos.x);
                    float hy = (float) (Mth.lerp(partial, yo, y) - camPos.y);
                    float hz = (float) (Mth.lerp(partial, zo, z) - camPos.z);
                    emitBillboardQuad(mat, buf, hx, hy, hz,
                            CAM_RIGHT.x * sz, CAM_RIGHT.y * sz, CAM_RIGHT.z * sz,
                            CAM_UP.x * sz, CAM_UP.y * sz, CAM_UP.z * sz,
                            false, col, headFade, u0, v0, u1, v1);
                }
            }
        }
    }

    // ===================== L4a: 速度拉伸熔融火星 =====================

    private static final class EmberShard {
        private static final Vector3f SCRATCH_DIR = new Vector3f();
        private static final Vector3f SCRATCH_HEAD = new Vector3f();
        private static final Vector3f SCRATCH_TAIL = new Vector3f();
        private static final Vector3f SCRATCH_SIDE1 = new Vector3f();
        private static final Vector3f SCRATCH_SIDE2 = new Vector3f();

        private final int anchorId;
        private double anchorX, anchorY, anchorZ;
        private boolean freezeAnchored;
        private double x, y, z, xo, yo, zo, olderX, olderY, olderZ;
        private double xd, yd, zd;
        private final int lifetime;
        private final int fadeTicks;
        private final double retention = 0.97D;
        private final double gravity;
        private final float quadSize;
        private final float stretchFactor;
        private final float crossA, crossB;
        private final int hotColor, coolColor;
        private int impacts;
        private boolean stopped;
        private int age;

        EmberShard(int anchorId, Vec3 anchorEye, double x, double y, double z, double dx, double dy, double dz,
                   float viewScale, boolean simplified, int hotCol, int coolCol, RandomSource rng) {
            this.anchorId = anchorId;
            if (anchorEye != null) {
                this.anchorX = anchorEye.x;
                this.anchorY = anchorEye.y;
                this.anchorZ = anchorEye.z;
                this.freezeAnchored = true;
            }
            this.x = this.xo = this.olderX = x;
            this.y = this.yo = this.olderY = y;
            this.z = this.zo = this.olderZ = z;
            this.xd = dx;
            this.yd = dy;
            this.zd = dz;
            this.hotColor = hotCol;
            this.coolColor = coolCol;
            this.lifetime = Math.max(8, (int) Math.round(28 * (0.75D + rng.nextDouble() * 0.50D)));
            this.fadeTicks = Math.min(lifetime, 7);
            this.gravity = 0.076D * (0.85D + rng.nextDouble() * 0.30D);
            this.quadSize = (simplified
                    ? 0.019F * (0.80F + rng.nextFloat() * 0.40F)
                    : 0.0235F * (0.80F + rng.nextFloat() * 0.45F)) * viewScale;
            this.stretchFactor = simplified ? 30.0F : 35.0F;
            this.crossA = 0.45F + rng.nextFloat() * 0.65F;
            this.crossB = 0.45F + rng.nextFloat() * 0.65F;
        }

        void followAnchorWhileFrozen(ClientLevel level, float partialTick) {
            if (!freezeAnchored || age > 0 || anchorId < 0) {
                return;
            }
            Vec3 eye = lookupAnchorEye(level, anchorId, partialTick);
            if (eye == null) {
                freezeAnchored = false;
                return;
            }
            double dx = eye.x - anchorX;
            double dy = eye.y - anchorY;
            double dz = eye.z - anchorZ;
            x += dx; xo += dx; olderX += dx;
            y += dy; yo += dy; olderY += dy;
            z += dz; zo += dz; olderZ += dz;
            anchorX = eye.x;
            anchorY = eye.y;
            anchorZ = eye.z;
        }

        void releaseFreezeAnchor() {
            freezeAnchored = false;
        }

        boolean tick(ClientLevel level, LocalPlayer player) {
            olderX = xo; olderY = yo; olderZ = zo;
            xo = x; yo = y; zo = z;
            if (age++ >= lifetime) {
                return false;
            }
            if (!stopped) {
                yd -= gravity;
                double nxPos = x + xd;
                double nyPos = y + yd;
                double nzPos = z + zd;
                double speedSq = xd * xd + yd * yd + zd * zd;
                if (speedSq > 0.25D) {
                    if (isSameAirBlock(level, x, y, z, nxPos, nyPos, nzPos)) {
                        x = nxPos;
                        y = nyPos;
                        z = nzPos;
                    } else {
                        Vec3 from = new Vec3(x, y, z);
                        Vec3 to = new Vec3(nxPos, nyPos, nzPos);
                        BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                        if (hit.getType() == HitResult.Type.BLOCK) {
                            Vec3 loc = hit.getLocation();
                            double nx = hit.getDirection().getStepX();
                            double ny = hit.getDirection().getStepY();
                            double nz = hit.getDirection().getStepZ();
                            x = loc.x + nx * 0.003D;
                            y = loc.y + ny * 0.003D;
                            z = loc.z + nz * 0.003D;
                            double rebound = 0.64D * Math.pow(0.82D, Math.min(impacts++, 8));
                            double dot = xd * nx + yd * ny + zd * nz;
                            xd = reflectWithFriction(xd, nx, dot, rebound, 0.86D);
                            yd = reflectWithFriction(yd, ny, dot, rebound, 0.86D);
                            zd = reflectWithFriction(zd, nz, dot, rebound, 0.86D);
                        } else {
                            x = nxPos; y = nyPos; z = nzPos;
                        }
                    }
                } else if (isSameAirBox(level, x, y, z, nxPos, nyPos, nzPos, 0.005D)) {
                    x = nxPos;
                    y = nyPos;
                    z = nzPos;
                } else {
                    AABB box = new AABB(x - 0.005D, y - 0.005D, z - 0.005D, x + 0.005D, y + 0.005D, z + 0.005D);
                    Vec3 moved = Entity.collideBoundingBox(null, new Vec3(xd, yd, zd), box, level, List.of());
                    x += moved.x; y += moved.y; z += moved.z;
                    boolean cx = Math.abs(xd - moved.x) > 1.0E-7D;
                    boolean cy = Math.abs(yd - moved.y) > 1.0E-7D;
                    boolean cz = Math.abs(zd - moved.z) > 1.0E-7D;
                    if (cx || cy || cz) {
                        if (cy && yd < 0.0D && impacts >= 2 && Math.abs(yd) <= gravity * 1.6D && xd * xd + zd * zd < 0.01D) {
                            stopped = true;
                            xd = yd = zd = 0.0D;
                        } else {
                            double rebound = 0.64D * Math.pow(0.82D, Math.min(impacts++, 8));
                            xd = cx ? -xd * rebound : xd * 0.86D;
                            yd = cy ? -yd * rebound : yd * 0.86D;
                            zd = cz ? -zd * rebound : zd * 0.86D;
                        }
                    }
                }
                xd *= retention;
                yd *= retention;
                zd *= retention;
            }
            return true;
        }

        void renderAtlas(Matrix4f mat, BufferBuilder buf, SpriteAtlas atlas, Vec3 camPos, float partial) {
            renderUV(mat, buf, camPos, partial,
                    atlas.u0[IDX_EMBER_SHARD], atlas.v0[IDX_EMBER_SHARD],
                    atlas.u1[IDX_EMBER_SHARD], atlas.v1[IDX_EMBER_SHARD]);
        }

        void renderUV(Matrix4f mat, BufferBuilder buf, Vec3 camPos, float partial,
                      float u0, float v0, float u1, float v1) {
            float now = Math.max(0.0F, (age - 1) + partial);
            float alpha = fadeOpacity(now, lifetime, fadeTicks);
            if (alpha <= 0.02F) {
                return;
            }
            int col = blendColor(hotColor, coolColor, Mth.clamp(now / lifetime, 0.0F, 1.0F));
            int a = Mth.clamp(Math.round(alpha * 255.0F), 0, 255);
            int r = (col >> 16) & 255, g = (col >> 8) & 255, b = col & 255;

            float hx = (float) (Mth.lerp(partial, xo, x) - camPos.x);
            float hy = (float) (Mth.lerp(partial, yo, y) - camPos.y);
            float hz = (float) (Mth.lerp(partial, zo, z) - camPos.z);
            float tx = (float) (Mth.lerp(partial, olderX, xo) - camPos.x);
            float ty = (float) (Mth.lerp(partial, olderY, yo) - camPos.y);
            float tz = (float) (Mth.lerp(partial, olderZ, zo) - camPos.z);

            Vector3f dir = SCRATCH_DIR.set(hx - tx, hy - ty, hz - tz);
            float len = dir.length();
            if (len < 0.001F) {
                dir.set(0.0F, 1.0F, 0.0F);
            } else {
                dir.normalize();
            }
            float halfLen = quadSize * (1.0F + Math.max(0.0F, len - 0.16F) * stretchFactor) * 0.5F;
            float mx = (hx + tx) * 0.5F, my = (hy + ty) * 0.5F, mz = (hz + tz) * 0.5F;

            Vector3f pHead = SCRATCH_HEAD.set(mx + dir.x * halfLen, my + dir.y * halfLen, mz + dir.z * halfLen);
            Vector3f pTail = SCRATCH_TAIL.set(mx - dir.x * halfLen, my - dir.y * halfLen, mz - dir.z * halfLen);
            Vector3f side1 = SCRATCH_SIDE1.set(dir).cross(0.0F, 0.0F, 1.0F);
            if (side1.lengthSquared() < 0.001F) {
                side1.set(dir).cross(0.0F, 1.0F, 0.0F);
            }
            side1.normalize().mul(quadSize * crossA * 0.5F);
            Vector3f side2 = SCRATCH_SIDE2.set(dir).cross(side1).normalize().mul(quadSize * crossB * 0.5F);

            emitStreakFace(mat, buf, pHead, pTail, side1, r, g, b, a, u0, v0, u1, v1);
            emitStreakFace(mat, buf, pHead, pTail, side2, r, g, b, a, u0, v0, u1, v1);
        }

        private static void emitStreakFace(Matrix4f mat, BufferBuilder buf,
                                           Vector3f head, Vector3f tail, Vector3f side,
                                           int r, int g, int b, int a,
                                           float u0, float v0, float u1, float v1) {
            buf.vertex(mat, head.x - side.x, head.y - side.y, head.z - side.z).uv(u0, v1).color(r, g, b, a).endVertex();
            buf.vertex(mat, tail.x - side.x, tail.y - side.y, tail.z - side.z).uv(u0, v0).color(r, g, b, a).endVertex();
            buf.vertex(mat, tail.x + side.x, tail.y + side.y, tail.z + side.z).uv(u1, v0).color(r, g, b, a).endVertex();
            buf.vertex(mat, head.x + side.x, head.y + side.y, head.z + side.z).uv(u1, v1).color(r, g, b, a).endVertex();
        }
    }

    // ===================== L4b: 4 帧跳变自旋星火 =====================

    private static final class SpinningGlint {
        private final int anchorId;
        private double anchorX, anchorY, anchorZ;
        private boolean freezeAnchored;
        private double x, y, z, xo, yo, zo;
        private double xd, yd, zd;
        private final int lifetime;
        private final float quadSize;
        private final float spin;
        private final float spinPerTick;
        private final int hotColor, coolColor;
        int frame;
        private int nextFrameTick;
        private int impacts;
        private int age;

        SpinningGlint(int anchorId, Vec3 anchorEye, double x, double y, double z, double dx, double dy, double dz,
                      float viewScale, boolean simplified, int hotCol, int coolCol, RandomSource rng) {
            this.anchorId = anchorId;
            if (anchorEye != null) {
                this.anchorX = anchorEye.x;
                this.anchorY = anchorEye.y;
                this.anchorZ = anchorEye.z;
                this.freezeAnchored = true;
            }
            this.x = this.xo = x;
            this.y = this.yo = y;
            this.z = this.zo = z;
            this.xd = dx;
            this.yd = dy;
            this.zd = dz;
            this.hotColor = hotCol;
            this.coolColor = coolCol;
            this.lifetime = 16 + rng.nextInt(8);
            float var = (rng.nextFloat() * 2.0F - 1.0F) * 0.45F;
            this.quadSize = (simplified ? 0.068F : 0.086F) * (1.0F + var) * viewScale;
            this.spin = rng.nextFloat() * Mth.TWO_PI;
            this.spinPerTick = (rng.nextBoolean() ? 1.0F : -1.0F) * (0.15F + rng.nextFloat() * 0.45F);
            this.frame = rng.nextInt(4);
            this.nextFrameTick = 2 + rng.nextInt(3);
        }

        void followAnchorWhileFrozen(ClientLevel level, float partialTick) {
            if (!freezeAnchored || age > 0 || anchorId < 0) {
                return;
            }
            Vec3 eye = lookupAnchorEye(level, anchorId, partialTick);
            if (eye == null) {
                freezeAnchored = false;
                return;
            }
            double dx = eye.x - anchorX;
            double dy = eye.y - anchorY;
            double dz = eye.z - anchorZ;
            x += dx; xo += dx;
            y += dy; yo += dy;
            z += dz; zo += dz;
            anchorX = eye.x;
            anchorY = eye.y;
            anchorZ = eye.z;
        }

        void releaseFreezeAnchor() {
            freezeAnchored = false;
        }

        boolean tick(ClientLevel level, LocalPlayer player) {
            xo = x; yo = y; zo = z;
            if (age++ >= lifetime) {
                return false;
            }
            yd -= 0.036D;
            double nxPos = x + xd;
            double nyPos = y + yd;
            double nzPos = z + zd;
            if (isSameAirBlock(level, x, y, z, nxPos, nyPos, nzPos)) {
                x = nxPos;
                y = nyPos;
                z = nzPos;
            } else {
                Vec3 from = new Vec3(x, y, z);
                Vec3 to = new Vec3(nxPos, nyPos, nzPos);
                BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                if (hit.getType() == HitResult.Type.BLOCK) {
                    if (impacts++ >= 1) {
                        return false;
                    }
                    Vec3 loc = hit.getLocation();
                    double nx = hit.getDirection().getStepX();
                    double ny = hit.getDirection().getStepY();
                    double nz = hit.getDirection().getStepZ();
                    x = loc.x + nx * 0.003D;
                    y = loc.y + ny * 0.003D;
                    z = loc.z + nz * 0.003D;
                    double dot = xd * nx + yd * ny + zd * nz;
                    xd = (xd - 2.0D * dot * nx) * 0.6D;
                    yd = (yd - 2.0D * dot * ny) * 0.6D;
                    zd = (zd - 2.0D * dot * nz) * 0.6D;
                } else {
                    x = nxPos; y = nyPos; z = nzPos;
                }
            }
            xd *= 0.98D; yd *= 0.98D; zd *= 0.98D;

            if (age >= nextFrameTick) {
                frame = level.random.nextInt(4);
                nextFrameTick = age + 2 + level.random.nextInt(3);
            }
            return true;
        }

        void renderAtlas(Matrix4f mat, BufferBuilder buf, SpriteAtlas atlas, Vec3 camPos, float partial) {
            int idx = IDX_GLINT_BASE + (frame & 3);
            renderUV(mat, buf, camPos, partial, atlas.u0[idx], atlas.v0[idx], atlas.u1[idx], atlas.v1[idx]);
        }

        void renderUV(Matrix4f mat, BufferBuilder buf, Vec3 camPos, float partial,
                      float u0, float v0, float u1, float v1) {
            float now = Math.max(0.0F, (age - 1) + partial);
            float alpha = fadeOpacity(now, lifetime, 3.0F);
            if (alpha <= 0.02F) {
                return;
            }
            float prog = Mth.clamp(now / lifetime, 0.0F, 1.0F);
            int col = blendColor(hotColor, coolColor, prog);
            float ang = spin + now * spinPerTick;
            float c = Mth.cos(ang), s = Mth.sin(ang);
            float sz = quadSize * (1.0F - 0.5F * prog);

            float cx = (float) (Mth.lerp(partial, xo, x) - camPos.x);
            float cy = (float) (Mth.lerp(partial, yo, y) - camPos.y);
            float cz = (float) (Mth.lerp(partial, zo, z) - camPos.z);

            emitBillboardQuad(mat, buf, cx, cy, cz,
                    (CAM_RIGHT.x * c + CAM_UP.x * s) * sz,
                    (CAM_RIGHT.y * c + CAM_UP.y * s) * sz,
                    (CAM_RIGHT.z * c + CAM_UP.z * s) * sz,
                    (CAM_UP.x * c - CAM_RIGHT.x * s) * sz,
                    (CAM_UP.y * c - CAM_RIGHT.y * s) * sz,
                    (CAM_UP.z * c - CAM_RIGHT.z * s) * sz,
                    false, col, alpha, u0, v0, u1, v1);
        }
    }
}
