package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.compat.irons.BookburnerEventHandler;
import com.luckgoose.goosecurios.compat.irons.BookburnerState;
import com.luckgoose.goosecurios.config.GooseClientConfig;
import com.luckgoose.goosecurios.network.BookburnerFxPacket;
import com.luckgoose.goosecurios.network.BookburnerSyncPacket;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * 焚书者的舌钉客户端精简 HUD（单根层数条 + 过热时长/护盾透明遮罩 + 纯当前增伤，超距隐藏）与视觉特效渲染器
 */
public final class BookburnerClientDisplay {

    private static final int MAX_RINGS = 18;
    private static final double AIM_PREVIEW_RAY_RANGE = 48.0D;

    private static boolean equipped;
    private static int overheatStacks;
    private static int maxOverheatStacks = 6;
    private static int overheatTicks;
    private static int maxOverheatTicks = 100;
    private static float overloadShield;
    private static int shieldTicks;
    private static int maxShieldTicks = 70;
    private static float lastMultiplier = 1.0F;
    private static int bonusHoldTicks;

    private static int burnPulseTicks;
    private static int burnPulseMaxTicks = 1;
    private static float burnPulseIntensity;
    private static final List<BlastRing> BLAST_RINGS = new ArrayList<>();

    private BookburnerClientDisplay() {
    }

    public static void acceptSync(BookburnerSyncPacket packet) {
        equipped = packet.equipped();
        BookburnerState.setClientLocalEquipped(equipped);
        overheatStacks = Math.max(0, packet.overheatStacks());
        maxOverheatStacks = Math.max(1, packet.maxOverheatStacks());
        overheatTicks = Math.max(0, packet.overheatTicks());
        maxOverheatTicks = Math.max(1, packet.maxOverheatTicks());
        overloadShield = Math.max(0.0F, packet.overloadShield());
        shieldTicks = Math.max(0, packet.shieldTicks());
        maxShieldTicks = Math.max(1, packet.maxShieldTicks());
        lastMultiplier = Math.max(0.0F, packet.lastMultiplier());
        bonusHoldTicks = Math.max(0, packet.bonusHoldTicks());
    }

    public static void acceptFx(BookburnerFxPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !GooseClientConfig.BOOKBURNER_VFX_ENABLED.get()) {
            return;
        }
        Vec3 pos = new Vec3(packet.x(), packet.y(), packet.z());
        switch (packet.kind()) {
            case OVERHEAT_BURN -> {
                if (BLAST_RINGS.size() >= MAX_RINGS) {
                    BLAST_RINGS.remove(0);
                }
                BLAST_RINGS.add(new BlastRing(pos, 0.35F, 1.85F, 10, 255, 58, 36));
                if (packet.actorEntityId() == mc.player.getId()) {
                    burnPulseTicks = 10;
                    burnPulseMaxTicks = 10;
                    burnPulseIntensity = Mth.clamp(0.22F + 0.25F * packet.intensity(), 0.20F, 0.50F);
                }
            }
            case POINT_BLANK_DETONATION -> {
                if (BLAST_RINGS.size() >= MAX_RINGS) {
                    BLAST_RINGS.remove(0);
                }
                float maxR = Mth.clamp(2.2F + packet.intensity() * 0.85F, 2.0F, 3.8F);
                BLAST_RINGS.add(new BlastRing(pos, 0.30F, maxR, 11, 255, 128, 42));
            }
            case SPELL_FIZZLE -> {
                if (BLAST_RINGS.size() >= MAX_RINGS) {
                    BLAST_RINGS.remove(0);
                }
                BLAST_RINGS.add(new BlastRing(pos, 0.85F, 0.12F, 8, 130, 145, 175));
            }
        }
    }

    public static void clear() {
        equipped = false;
        BookburnerState.setClientLocalEquipped(false);
        overheatStacks = 0;
        overheatTicks = 0;
        overloadShield = 0.0F;
        shieldTicks = 0;
        lastMultiplier = 1.0F;
        bonusHoldTicks = 0;
        burnPulseTicks = 0;
        BLAST_RINGS.clear();
    }

    public static void tick() {
        if (burnPulseTicks > 0) {
            burnPulseTicks--;
        }
        if (overheatTicks > 0) {
            overheatTicks--;
        }
        if (shieldTicks > 0) {
            shieldTicks--;
        }
        if (bonusHoldTicks > 0) {
            bonusHoldTicks--;
        }
        Iterator<BlastRing> it = BLAST_RINGS.iterator();
        while (it.hasNext()) {
            BlastRing ring = it.next();
            ring.age++;
            if (ring.age >= ring.maxAge) {
                it.remove();
            }
        }
    }

    public static void renderHud(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || !equipped) {
            return;
        }
        GuiGraphics g = event.getGuiGraphics();
        int width = mc.getWindow().getGuiScaledWidth();
        int height = mc.getWindow().getGuiScaledHeight();

        if (burnPulseTicks > 0 && GooseClientConfig.BOOKBURNER_VFX_ENABLED.get()) {
            renderBurnEdgePulse(g, width, height, event.getPartialTick());
        }

        if (!GooseClientConfig.BOOKBURNER_HUD_ENABLED.get()) {
            return;
        }

        IronsClientCompat.SelectedSpellInfo spellInfo = IronsClientCompat.querySelectedSpell(mc.player);
        LivingEntity aimedTarget = spellInfo.holdingSpellItem()
                ? raycastAimedLivingTarget(mc.player, event.getPartialTick())
                : null;

        boolean hasShield = overloadShield > 0.05F && shieldTicks > 0;
        boolean hasGauge = overheatStacks > 0 || hasShield;
        if (!hasGauge && bonusHoldTicks <= 0 && aimedTarget == null) {
            return;
        }

        renderCrosshairGaugeAndBonus(g, mc, width, height, spellInfo, aimedTarget, hasGauge, hasShield);
    }

    private static void renderBurnEdgePulse(GuiGraphics g, int width, int height, float partialTick) {
        float ratio = Mth.clamp((burnPulseTicks - partialTick) / burnPulseMaxTicks, 0.0F, 1.0F);
        int alpha = Mth.clamp(Math.round(ratio * ratio * burnPulseIntensity * 255.0F), 0, 180);
        if (alpha <= 2) {
            return;
        }
        int solid = (alpha << 24) | 0xD9261C;
        int trans = 0x00D9261C;
        int band = Math.max(20, Math.round(height * 0.20F));
        g.fillGradient(0, 0, width, band, solid, trans);
        g.fillGradient(0, height - band, width, height, trans, solid);
    }

    private static void renderCrosshairGaugeAndBonus(GuiGraphics g,
                                                     Minecraft mc,
                                                     int width,
                                                     int height,
                                                     IronsClientCompat.SelectedSpellInfo spellInfo,
                                                     LivingEntity aimedTarget,
                                                     boolean hasGauge,
                                                     boolean hasShield) {
        BookburnerState.Params params = BookburnerState.Params.fromConfig();

        // 计算当前有效增伤（超出有效射程时不显示任何文字）
        String bonusText = null;
        int textCol = 0xFFFFC875;
        if (aimedTarget != null) {
            double dist = BookburnerEventHandler.computeSurfaceDistance(mc.player, aimedTarget);
            BookburnerState.DamageEval eval = BookburnerState.evaluateSpellDamage(
                    spellInfo.baseCastTicks(), spellInfo.wasChanted(), dist, params);
            if (!eval.dissipated()) {
                long curPct = Math.round((eval.totalMultiplier() - 1.0D) * 100.0D);
                bonusText = (curPct >= 0 ? "+" : "") + curPct + "%";
                textCol = curPct < 0 ? 0xFFFF6E63 : (eval.pointBlankPeak() ? 0xFFFFE680 : 0xFFFFC875);
            }
        } else if (bonusHoldTicks > 0 && lastMultiplier > 0.001F) {
            long curPct = Math.round((lastMultiplier - 1.0D) * 100.0D);
            bonusText = (curPct >= 0 ? "+" : "") + curPct + "%";
            textCol = curPct < 0 ? 0xFFFF6E63 : (lastMultiplier >= 1.75F ? 0xFFFFE680 : 0xFFFFC875);
        }

        if (!hasGauge && bonusText == null) {
            return;
        }

        int totalHudH = (hasGauge && bonusText != null) ? 16 : (hasGauge ? 7 : 8);
        int curY = CrosshairHudLayout.allocate(height / 2 + 16, totalHudH);
        if (hasGauge) {
            int barW = 82;
            int barH = 6;
            int x = width / 2 - barW / 2;
            int innerX = x + 1;
            int innerY = curY + 1;
            int innerW = barW - 2;
            int innerH = barH - 2;

            boolean danger = overheatStacks >= 3;
            int borderCol = danger ? 0xDDFF4D38 : (hasShield && overheatStacks == 0 ? 0xBBAA8228 : 0x99331B1E);
            g.fill(x - 1, curY - 1, x + barW + 1, curY + barH + 1, borderCol);
            g.fill(x, curY, x + barW, curY + barH, 0xCC100709);

            // 底层：离散过热层数格（固定格宽，不随倒计时缩短）
            int gap = 1;
            int totalGap = gap * (maxOverheatStacks - 1);
            int segW = Math.max(2, (innerW - totalGap) / maxOverheatStacks);
            for (int i = 0; i < maxOverheatStacks; i++) {
                int sx = innerX + i * (segW + gap);
                int sr = i == maxOverheatStacks - 1 ? innerX + innerW : Math.min(innerX + innerW, sx + segW);
                g.fill(sx, innerY, sr, innerY + innerH, 0x662B151A);
                if (i < overheatStacks) {
                    int fillCol = danger ? 0xFFE6352B : (i >= 1 ? 0xFFF2852E : 0xFFF5B83D);
                    g.fill(sx, innerY, sr, innerY + innerH, fillCol);
                }
            }

            // 透明遮盖层 1：过热剩余时长（在层数条上做半透明明暗遮盖，既看清亮了几格又能直观看见冷却进度）
            if (overheatStacks > 0) {
                float timeRatio = Mth.clamp((float) overheatTicks / maxOverheatTicks, 0.0F, 1.0F);
                int timeW = Mth.clamp(Math.round(innerW * timeRatio), 0, innerW);
                if (timeW > 0) {
                    int activeVeil = danger ? 0x36FF9E8A : 0x30FFEAB3;
                    g.fill(innerX, innerY, innerX + timeW, innerY + innerH, activeVeil);
                }
                if (timeW < innerW) {
                    g.fill(innerX + timeW, innerY, innerX + innerW, innerY + innerH, 0x82070305);
                }
                if (timeW > 0 && timeW < innerW) {
                    g.fill(innerX + timeW - 1, innerY, innerX + timeW, innerY + innerH, 0xB0FFD98E);
                }
            }

            // 透明遮盖层 2：过载护盾（在同一根层数条上叠加半透明熔金遮罩与顶边金辉，随护盾剩余时长收缩）
            if (hasShield) {
                float shieldRatio = Mth.clamp((float) shieldTicks / maxShieldTicks, 0.0F, 1.0F);
                int shieldW = Mth.clamp(Math.round(innerW * shieldRatio), 0, innerW);
                if (shieldW > 0) {
                    g.fill(innerX, innerY, innerX + shieldW, innerY + innerH, 0x58FFE259);
                    g.fill(innerX, innerY, innerX + shieldW, innerY + 1, 0xB8FFF6AD);
                    if (shieldW < innerW) {
                        g.fill(innerX + shieldW - 1, innerY, innerX + shieldW, innerY + innerH, 0xCCFFE670);
                    }
                }
            }

            curY += barH + 3;
        }

        if (bonusText != null) {
            PoseStack pose = g.pose();
            pose.pushPose();
            float scale = 0.80F;
            int tw = Math.round(mc.font.width(bonusText) * scale);
            pose.translate(width / 2.0F - tw / 2.0F, curY, 0.0F);
            pose.scale(scale, scale, 1.0F);
            g.drawString(mc.font, bonusText, 0, 0, textCol, true);
            pose.popPose();
        }
    }

    private static LivingEntity raycastAimedLivingTarget(Player player, float partialTick) {
        Vec3 start = player.getEyePosition(partialTick);
        Vec3 look = player.getViewVector(partialTick);
        Vec3 end = start.add(look.scale(AIM_PREVIEW_RAY_RANGE));
        AABB searchBox = player.getBoundingBox().expandTowards(look.scale(AIM_PREVIEW_RAY_RANGE)).inflate(1.25D);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(
                player.level(),
                player,
                start,
                end,
                searchBox,
                e -> e instanceof LivingEntity living && living.isAlive() && !living.isSpectator() && e != player,
                0.35F
        );
        if (hit != null && hit.getEntity() instanceof LivingEntity living) {
            return living;
        }
        return null;
    }

    public static void renderWorld(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || BLAST_RINGS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        Camera camera = event.getCamera();
        Vec3 camPos = camera.getPosition();
        float partialTick = event.getPartialTick();

        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        Matrix4f matrix = poseStack.last().pose();

        RenderSystem.disableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (BlastRing ring : BLAST_RINGS) {
            ring.render(matrix, buf, camPos, partialTick);
        }
        tess.end();

        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        poseStack.popPose();
    }

    private static final class BlastRing {
        private static final int SEGMENTS = 24;
        private final Vec3 center;
        private final float startRadius;
        private final float endRadius;
        private final int maxAge;
        private final int r, g, b;
        private int age;

        private BlastRing(Vec3 center, float startRadius, float endRadius, int maxAge, int r, int g, int b) {
            this.center = center;
            this.startRadius = startRadius;
            this.endRadius = endRadius;
            this.maxAge = maxAge;
            this.r = r;
            this.g = g;
            this.b = b;
        }

        private void render(Matrix4f matrix, BufferBuilder buf, Vec3 camPos, float partialTick) {
            float t = Mth.clamp((age + partialTick) / maxAge, 0.0F, 1.0F);
            float ease = 1.0F - (1.0F - t) * (1.0F - t);
            float radius = Mth.lerp(ease, startRadius, endRadius);
            float width = Math.max(0.06F, 0.24F * (1.0F - t));
            int alpha = Mth.clamp(Math.round(215.0F * (1.0F - t)), 0, 255);
            if (alpha <= 2) {
                return;
            }

            float cx = (float) (center.x - camPos.x);
            float cy = (float) (center.y - camPos.y);
            float cz = (float) (center.z - camPos.z);
            float rIn = Math.max(0.02F, radius - width);
            float rOut = radius + width;

            for (int i = 0; i < SEGMENTS; i++) {
                float a0 = Mth.TWO_PI * i / SEGMENTS;
                float a1 = Mth.TWO_PI * (i + 1) / SEGMENTS;
                float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
                float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

                buf.vertex(matrix, cx + c0 * rIn, cy, cz + s0 * rIn).color(255, 240, 220, alpha).endVertex();
                buf.vertex(matrix, cx + c0 * rOut, cy, cz + s0 * rOut).color(r, g, b, alpha / 3).endVertex();
                buf.vertex(matrix, cx + c1 * rOut, cy, cz + s1 * rOut).color(r, g, b, alpha / 3).endVertex();
                buf.vertex(matrix, cx + c1 * rIn, cy, cz + s1 * rIn).color(255, 240, 220, alpha).endVertex();
            }
        }
    }
}
