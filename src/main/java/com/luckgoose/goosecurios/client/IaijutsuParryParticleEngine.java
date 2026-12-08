package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.GooseCuriosMod;
import com.mojang.blaze3d.platform.GlStateManager;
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
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * 寸鞘·明镜见切四层刀锋碰撞打铁火花粒子引擎：
 * <ol>
 *   <li>{@code clash_flash}：接触中心瞬发高亮膨胀十字星辉（{@code sin(πt)}）</li>
 *   <li>{@code burst}：42 帧 3D 随机倾角双层十字刀芒与高速扩散斩风冲击环</li>
 *   <li>{@code streak_head}：基于 {@code ClipContext.Block.COLLIDER} 真实世界射线碰撞反弹的流光弹头与逐段冷却拖尾</li>
 *   <li>{@code glint}（4 帧跳变自旋星火）与 {@code ember_shard}（双正交面速度拉伸地面多次弹跳熔融火星）</li>
 * </ol>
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

    private static final ResourceLocation TEX_CLASH_FLASH = res("textures/particle/iaijutsu_ironclad/clash_flash.png");
    private static final ResourceLocation TEX_STREAK_HEAD = res("textures/particle/iaijutsu_ironclad/streak_head.png");
    private static final ResourceLocation TEX_EMBER_SHARD = res("textures/particle/iaijutsu_ironclad/ember_shard.png");
    private static final ResourceLocation[] TEX_GLINTS = {
            res("textures/particle/iaijutsu_ironclad/glint_0.png"),
            res("textures/particle/iaijutsu_ironclad/glint_1.png"),
            res("textures/particle/iaijutsu_ironclad/glint_2.png"),
            res("textures/particle/iaijutsu_ironclad/glint_3.png")
    };
    private static final ResourceLocation[] TEX_CORE_CROSS = new ResourceLocation[5];
    private static final ResourceLocation[] TEX_AURA_CROSS = new ResourceLocation[5];
    private static final ResourceLocation[][] TEX_CORE_WAVE = new ResourceLocation[2][8];
    private static final ResourceLocation[][] TEX_AURA_WAVE = new ResourceLocation[2][8];

    static {
        for (int i = 0; i < 5; i++) {
            TEX_CORE_CROSS[i] = res("textures/particle/iaijutsu_ironclad/burst/core_cross_" + i + ".png");
            TEX_AURA_CROSS[i] = res("textures/particle/iaijutsu_ironclad/burst/aura_cross_" + i + ".png");
        }
        for (int v = 0; v < 2; v++) {
            for (int f = 0; f < 8; f++) {
                TEX_CORE_WAVE[v][f] = res("textures/particle/iaijutsu_ironclad/burst/core_wave_" + v + "_" + f + ".png");
                TEX_AURA_WAVE[v][f] = res("textures/particle/iaijutsu_ironclad/burst/aura_wave_" + v + "_" + f + ".png");
            }
        }
    }

    private static final List<ClashFlash> FLASHES = new ArrayList<>();
    private static final List<ClashBurst> BURSTS = new ArrayList<>();
    private static final List<SpinningGlint> GLINTS = new ArrayList<>();
    private static final List<EmberShard> EMBERS = new ArrayList<>();
    private static final List<StreakSpark> STREAKS = new ArrayList<>();

    private static final Vector3f CAM_RIGHT = new Vector3f();
    private static final Vector3f CAM_UP = new Vector3f();
    private static final Vector3f CAM_BACK = new Vector3f();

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
    }

    public static boolean isEmpty() {
        return FLASHES.isEmpty() && BURSTS.isEmpty() && GLINTS.isEmpty()
                && EMBERS.isEmpty() && STREAKS.isEmpty();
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

        // 简化模式始终保持纯粹原版打铁金橘银色温；完整模式默认炽金，满层剑势或续防完美时整体切为纯净苍青（绝不蓝黄混杂）
        boolean useAzurePalette = !simplified && perfect && fullStackAzure;
        int mainStart = useAzurePalette ? AZURE_START : GOLD_START;
        int mainMid = useAzurePalette ? AZURE_MIDDLE : GOLD_MIDDLE;
        int mainEnd = useAzurePalette ? AZURE_END : GOLD_END;

        // 1. 中心瞬发刀锋点状高光核（仅精准/完美生成，克制尺寸不遮挡第一人称视野）
        if (preciseOrPerfect) {
            if (FLASHES.size() >= 24) {
                FLASHES.remove(0);
            }
            FLASHES.add(new ClashFlash(anchorEntityId, anchorEye, x, y, z, perfect, useAzurePalette, simplified, viewScale));
        }

        // 2. 3D 十字刀芒与斩风冲击环（普通格挡仅干脆溅火不叠巨型星环；精准出十字刀芒；完美加紧致斩风环）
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

        // 3. 层次分明的打铁火星量级与刀面切向迸射锥（双档均带硬上限防爆屏）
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

            // 单次碰撞严格保持统一色温（炽金打铁 或 满势纯净苍青），杜绝蓝黄混杂显得杂乱
            int cStart = mainStart;
            int cMid = mainMid;
            int cEnd = mainEnd;

            double sample = rng.nextDouble();
            if (isGlint) {
                double spd = 0.34D + sample * 0.19D;
                GLINTS.add(new SpinningGlint(anchorEntityId, anchorEye, x, y, z,
                        dirX * spd, dirY * spd, dirZ * spd, viewScale, simplified, cStart, cMid, rng));
            } else if (isEmber) {
                double baseEmber = 0.18D + sample * sample * 0.80D;
                double spd = baseEmber * 1.65D;
                EMBERS.add(new EmberShard(anchorEntityId, anchorEye, x, y, z,
                        dirX * spd, dirY * spd, dirZ * spd, viewScale, simplified, cMid, cEnd, rng));
            } else {
                double var = 1.0D + (sample * 2.0D - 1.0D) * 0.50D;
                double spd = 1.28D * var * (1.0D + 0.6D * sample * sample);
                STREAKS.add(new StreakSpark(anchorEntityId, anchorEye, x, y, z,
                        dirX * spd, dirY * spd, dirZ * spd, viewScale, simplified, cStart, cMid, cEnd, rng));
            }
        }
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;
        if (level == null || player == null) {
            clear();
            return;
        }
        // 顿帧冻结期间粒子位置跟随角色刀锋同步微调，解冻帧再从真实刀锋位置集中迸射
        if (IaijutsuHitlagManager.isFreezeActive()) {
            syncAnchoredPositions(level, 1.0F, true);
            return;
        }
        syncAnchoredPositions(level, 1.0F, false);

        tickList(FLASHES, ClashFlash::tick);
        tickList(BURSTS, ClashBurst::tick);
        tickList(GLINTS, p -> p.tick(level, player));
        tickList(EMBERS, p -> p.tick(level, player));
        tickList(STREAKS, p -> p.tick(level, player));
    }

    private static void syncAnchoredPositions(ClientLevel level, float partialTick, boolean freezeActive) {
        for (ClashFlash flash : FLASHES) {
            flash.followAnchor(level, partialTick, freezeActive);
        }
        for (ClashBurst burst : BURSTS) {
            burst.followAnchor(level, partialTick, freezeActive);
        }
        if (freezeActive) {
            for (SpinningGlint sp : GLINTS) {
                sp.followAnchorWhileFrozen(level, partialTick);
            }
            for (EmberShard deb : EMBERS) {
                deb.followAnchorWhileFrozen(level, partialTick);
            }
            for (StreakSpark tr : STREAKS) {
                tr.followAnchorWhileFrozen(level, partialTick);
            }
        } else {
            for (SpinningGlint sp : GLINTS) {
                sp.releaseFreezeAnchor();
            }
            for (EmberShard deb : EMBERS) {
                deb.releaseFreezeAnchor();
            }
            for (StreakSpark tr : STREAKS) {
                tr.releaseFreezeAnchor();
            }
        }
    }

    private interface Ticker<T> {
        boolean tick(T item);
    }

    private static <T> void tickList(List<T> list, Ticker<T> ticker) {
        Iterator<T> it = list.iterator();
        while (it.hasNext()) {
            if (!ticker.tick(it.next())) {
                it.remove();
            }
        }
    }

    public static void render(PoseStack poseStack, Camera camera, float partialTick) {
        if (isEmpty()) {
            return;
        }
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null) {
            syncAnchoredPositions(level, partialTick, IaijutsuHitlagManager.isFreezeActive());
        }
        Vec3 camPos = camera.getPosition();
        CAM_RIGHT.set(1.0F, 0.0F, 0.0F).rotate(camera.rotation());
        CAM_UP.set(0.0F, 1.0F, 0.0F).rotate(camera.rotation());
        CAM_BACK.set(
                CAM_RIGHT.y * CAM_UP.z - CAM_RIGHT.z * CAM_UP.y,
                CAM_RIGHT.z * CAM_UP.x - CAM_RIGHT.x * CAM_UP.z,
                CAM_RIGHT.x * CAM_UP.y - CAM_RIGHT.y * CAM_UP.x
        );

        poseStack.pushPose();
        try {
            Matrix4f mat = poseStack.last().pose();
            Tesselator tess = Tesselator.getInstance();
            BufferBuilder buf = tess.getBuilder();

            RenderSystem.disableCull();
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.enableBlend();
            // 使用源透明叠加混合（SRC_ALPHA, ONE），自带金属炽白高光辉光感且兼容全部显卡与优化模组
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);

            // 1. 中心十字闪光
            if (!FLASHES.isEmpty()) {
                RenderSystem.setShaderTexture(0, TEX_CLASH_FLASH);
                buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
                for (ClashFlash flash : FLASHES) {
                    flash.render(mat, buf, camPos, partialTick);
                }
                tess.end();
            }

            // 2. 3D 倾角十字刀芒与斩风冲击环
            if (!BURSTS.isEmpty()) {
                for (ClashBurst burst : BURSTS) {
                    burst.render(mat, tess, buf, camPos, partialTick);
                }
            }

            // 3. 物理反弹流光弹头与逐段冷却拖尾
            if (!STREAKS.isEmpty()) {
                RenderSystem.setShaderTexture(0, TEX_STREAK_HEAD);
                buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
                for (StreakSpark streak : STREAKS) {
                    streak.render(mat, buf, camPos, partialTick);
                }
                tess.end();
            }

            // 4. 速度拉伸弹跳熔融火星
            if (!EMBERS.isEmpty()) {
                RenderSystem.setShaderTexture(0, TEX_EMBER_SHARD);
                buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
                for (EmberShard ember : EMBERS) {
                    ember.render(mat, buf, camPos, partialTick);
                }
                tess.end();
            }

            // 5. 4 帧跳变自旋星火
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
                    RenderSystem.setShaderTexture(0, TEX_GLINTS[frame]);
                    buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
                    for (SpinningGlint sp : GLINTS) {
                        if (sp.frame == frame) {
                            sp.render(mat, buf, camPos, partialTick);
                        }
                    }
                    tess.end();
                }
            }
        } finally {
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            poseStack.popPose();
        }
    }

    // ===================== 物理与色温插值工具 =====================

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
                                          boolean mirrorU, int rgb, float alpha) {
        int a = Mth.clamp(Math.round(alpha * 255.0F), 0, 255);
        if (a <= 2) {
            return;
        }
        int r = (rgb >> 16) & 255;
        int g = (rgb >> 8) & 255;
        int b = rgb & 255;
        float u0 = mirrorU ? 1.0F : 0.0F;
        float u1 = mirrorU ? 0.0F : 1.0F;

        buf.vertex(mat, cx - rx - ux, cy - ry - uy, cz - rz - uz).uv(u1, 1.0F).color(r, g, b, a).endVertex();
        buf.vertex(mat, cx - rx + ux, cy - ry + uy, cz - rz + uz).uv(u1, 0.0F).color(r, g, b, a).endVertex();
        buf.vertex(mat, cx + rx + ux, cy + ry + uy, cz + rz + uz).uv(u0, 0.0F).color(r, g, b, a).endVertex();
        buf.vertex(mat, cx + rx - ux, cy + ry - uy, cz + rz - uz).uv(u0, 1.0F).color(r, g, b, a).endVertex();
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
            Entity actor = level.getEntity(anchorId);
            if (actor == null) {
                hasAnchor = false;
                return;
            }
            Vec3 eye = actor.getEyePosition(partialTick);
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

        void render(Matrix4f mat, BufferBuilder buf, Vec3 camPos, float partial) {
            boolean frozen = IaijutsuHitlagManager.isFreezeActive();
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
                    false, tintRgb, alpha);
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
            Entity actor = level.getEntity(anchorId);
            if (actor == null) {
                hasAnchor = false;
                return;
            }
            Vec3 eye = actor.getEyePosition(partialTick);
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

        void render(Matrix4f mat, Tesselator tess, BufferBuilder buf, Vec3 camPos, float partial) {
            boolean frozen = IaijutsuHitlagManager.isFreezeActive();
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

            // 冲击扩散斩波（阶段 >= 3）
            if (showRing && phaseIdx >= 3) {
                float ringProg = (f1 * 11.0F - 3.0F) * 1.6F / 8.0F;
                if (ringProg >= 0.0F && ringProg < 1.0F) {
                    int ringFrame = Math.min(7, (int) (ringProg * 8.0F));
                    float[] ax = computeAxes(ringTilt, ringHalf);
                    drawImpactLayer(mat, tess, buf, TEX_CORE_WAVE[ringVariant][ringFrame], ringMirrored, coreCol, 0.95F, cx, cy, cz, ax);
                    drawImpactLayer(mat, tess, buf, TEX_AURA_WAVE[ringVariant][ringFrame], ringMirrored, tintCol, 0.90F, cx, cy, cz, ax);
                }
            }

            // 5 阶段旋转十字刀芒（阶段 < 5）
            if (phaseIdx >= 0 && phaseIdx < 5) {
                float rot = initialRot + f * spinPerTick;
                starTilt[4] = Mth.sin(rot);
                starTilt[5] = Mth.cos(rot);
                float[] ax = computeAxes(starTilt, starHalf);
                drawImpactLayer(mat, tess, buf, TEX_CORE_CROSS[phaseIdx], starMirrored, coreCol, 1.0F, cx, cy, cz, ax);
                drawImpactLayer(mat, tess, buf, TEX_AURA_CROSS[phaseIdx], starMirrored, tintCol, 0.95F, cx, cy, cz, ax);
            }
        }

        private void drawImpactLayer(Matrix4f mat, Tesselator tess, BufferBuilder buf,
                                     ResourceLocation tex, boolean mirror, int col, float alpha,
                                     float cx, float cy, float cz, float[] ax) {
            RenderSystem.setShaderTexture(0, tex);
            buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            emitBillboardQuad(mat, buf, cx, cy, cz, ax[0], ax[1], ax[2], ax[3], ax[4], ax[5], mirror, col, alpha);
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

    // ===================== L3: 流光弹头与环形缓冲拖尾 =====================

    private static final class StreakSpark {
        private static final int SQUARES_PER_TICK = 20;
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

        // 环形缓冲区保存拖尾采样点
        private final double[] trailPts;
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
            this.width = (simplified ? 0.0075F : 0.0095F) * viewScale;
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
            this.trailPts = new double[groupCap * SQUARES_PER_TICK * 3];
            this.groupBorn = new int[groupCap];
            this.groupCooling = new float[groupCap];
        }

        void followAnchorWhileFrozen(ClientLevel level, float partialTick) {
            if (!freezeAnchored || age > 0 || anchorId < 0) {
                return;
            }
            Entity actor = level.getEntity(anchorId);
            if (actor == null) {
                freezeAnchored = false;
                return;
            }
            Vec3 eye = actor.getEyePosition(partialTick);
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
                    emitTrailGroup(startX, startY, startZ, x, y, z, age - 1,
                            1.0F - fadeOpacity(age - 1, headLife, 4.0F));
                }
            }
            return true;
        }

        private void moveWithWorldBounce(ClientLevel level, LocalPlayer player) {
            double rem = 1.0D;
            for (int b = 0; b < 2 && rem > 1.0E-4D; b++) {
                Vec3 from = new Vec3(x, y, z);
                Vec3 to = from.add(xd * rem, yd * rem, zd * rem);
                BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                if (hit.getType() != HitResult.Type.BLOCK) {
                    x = to.x; y = to.y; z = to.z;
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

        private void emitTrailGroup(double ax, double ay, double az, double bx, double by, double bz, int bornTick, float cool) {
            if (activeGroups == groupCap) {
                activeGroups--;
            }
            int idx = groupCursor;
            groupBorn[idx] = bornTick;
            groupCooling[idx] = cool;
            int base = idx * SQUARES_PER_TICK * 3;
            for (int s = 0; s < SQUARES_PER_TICK; s++) {
                double t = (double) s / SQUARES_PER_TICK;
                int p = base + s * 3;
                trailPts[p] = ax + (bx - ax) * t;
                trailPts[p + 1] = ay + (by - ay) * t;
                trailPts[p + 2] = az + (bz - az) * t;
            }
            groupCursor = (groupCursor + 1) % groupCap;
            activeGroups++;
        }

        void render(Matrix4f mat, BufferBuilder buf, Vec3 camPos, float partial) {
            float now = Math.max(0.0F, (age - 1) + partial);
            for (int g = 0; g < activeGroups; g++) {
                int idx = (groupCursor - activeGroups + g + groupCap) % groupCap;
                int born = groupBorn[idx];
                float trailAge = now - born;
                if (trailAge >= trailLife) {
                    continue;
                }
                float fade = fadeOpacity(trailAge, trailLife, 4.0F);
                if (fade <= 0.02F) {
                    continue;
                }
                float cool = groupCooling[idx] + (1.0F - groupCooling[idx]) * (1.0F - fade);
                int col = coolingGradient(cool, startCol, midCol, endCol);
                float shrink = 1.0F - 0.50F * Mth.clamp(trailAge / trailLife, 0.0F, 1.0F);
                float sz = width * shrink;
                float rx = CAM_RIGHT.x * sz, ry = CAM_RIGHT.y * sz, rz = CAM_RIGHT.z * sz;
                float ux = CAM_UP.x * sz, uy = CAM_UP.y * sz, uz = CAM_UP.z * sz;

                int base = idx * SQUARES_PER_TICK * 3;
                for (int s = 0; s < SQUARES_PER_TICK; s++) {
                    int p = base + s * 3;
                    emitBillboardQuad(mat, buf,
                            (float) (trailPts[p] - camPos.x),
                            (float) (trailPts[p + 1] - camPos.y),
                            (float) (trailPts[p + 2] - camPos.z),
                            rx, ry, rz, ux, uy, uz, false, col, fade);
                }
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
                            false, col, headFade);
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
            Entity actor = level.getEntity(anchorId);
            if (actor == null) {
                freezeAnchored = false;
                return;
            }
            Vec3 eye = actor.getEyePosition(partialTick);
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
                double speedSq = xd * xd + yd * yd + zd * zd;
                if (speedSq > 0.25D) {
                    Vec3 from = new Vec3(x, y, z);
                    Vec3 to = from.add(xd, yd, zd);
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
                        x = to.x; y = to.y; z = to.z;
                    }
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

        void render(Matrix4f mat, BufferBuilder buf, Vec3 camPos, float partial) {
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

            emitStreakFace(mat, buf, pHead, pTail, side1, r, g, b, a);
            emitStreakFace(mat, buf, pHead, pTail, side2, r, g, b, a);
        }

        private static void emitStreakFace(Matrix4f mat, BufferBuilder buf,
                                           Vector3f head, Vector3f tail, Vector3f side,
                                           int r, int g, int b, int a) {
            buf.vertex(mat, head.x - side.x, head.y - side.y, head.z - side.z).uv(0.0F, 1.0F).color(r, g, b, a).endVertex();
            buf.vertex(mat, tail.x - side.x, tail.y - side.y, tail.z - side.z).uv(0.0F, 0.0F).color(r, g, b, a).endVertex();
            buf.vertex(mat, tail.x + side.x, tail.y + side.y, tail.z + side.z).uv(1.0F, 0.0F).color(r, g, b, a).endVertex();
            buf.vertex(mat, head.x + side.x, head.y + side.y, head.z + side.z).uv(1.0F, 1.0F).color(r, g, b, a).endVertex();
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
            Entity actor = level.getEntity(anchorId);
            if (actor == null) {
                freezeAnchored = false;
                return;
            }
            Vec3 eye = actor.getEyePosition(partialTick);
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
            Vec3 from = new Vec3(x, y, z);
            Vec3 to = from.add(xd, yd, zd);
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
                x = to.x; y = to.y; z = to.z;
            }
            xd *= 0.98D; yd *= 0.98D; zd *= 0.98D;

            if (age >= nextFrameTick) {
                frame = level.random.nextInt(4);
                nextFrameTick = age + 2 + level.random.nextInt(3);
            }
            return true;
        }

        void render(Matrix4f mat, BufferBuilder buf, Vec3 camPos, float partial) {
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
                    false, col, alpha);
        }
    }
}
