package com.luckgoose.goosecurios.event;

import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 九魔·九厄纯数学与规则模块（服务端与客户端共享）：
 * <ul>
 *   <li>快捷栏魔杖+聚晶双维度唯一去重（主手先占位、最多 9 根含主手、不看副手）</li>
 *   <li>联合施法最高吟唱时间聚合</li>
 *   <li>玩家背后半圆扇翼阵列世界坐标计算（渲染位置 == 服务端投射物发射位置）</li>
 *   <li>贴墙安全发射点裁剪（防止投射物出生在方块内自爆）</li>
 * </ul>
 */
public final class NineCalamitiesFormationMath {

    public static final int HOTBAR_SIZE = 9;
    public static final int MAX_FLOATING_SLOTS = 8;

    private NineCalamitiesFormationMath() {
    }

    /**
     * 单个快捷栏魔杖槽位的纯数据快照，便于去重与单元测试。
     */
    public record HotbarWandCandidate(
            int hotbarSlot,
            String wandItemId,
            @Nullable String focusItemId,
            boolean hasSpell,
            boolean onCooldown,
            int effectiveChantTicks
    ) {
    }

    /**
     * 悬浮槽位空间姿态（世界坐标 + 扇形张角）。
     */
    public record FloatingSlotPose(
            Vec3 worldPos,
            float fanAngleDeg,
            Vec3 forwardHorizontal,
            Vec3 rightHorizontal
    ) {
    }

    /**
     * 按快捷栏顺序（0..8，跳过主手槽）筛选唯一的悬浮副魔杖：
     * <ul>
     *   <li>主手魔杖物品 ID 与主手聚晶物品 ID 先占位；</li>
     *   <li>副魔杖必须嵌有合法聚晶且不在冷却中，且不在黑名单中；</li>
     *   <li>副魔杖的魔杖 ID 必须唯一、聚晶 ID 也必须唯一；</li>
     *   <li>总计最多 {@code maxWands} 根（含主手），即最多 {@code maxWands - 1} 根悬浮副魔杖。</li>
     * </ul>
     */
    public static List<HotbarWandCandidate> selectUniqueSecondaryWands(
            int mainHandSlot,
            @Nullable String mainWandItemId,
            @Nullable String mainFocusItemId,
            List<HotbarWandCandidate> hotbarCandidates,
            int maxWands,
            Set<String> focusBlacklist
    ) {
        int maxSecondaries = Mth.clamp(maxWands - 1, 0, MAX_FLOATING_SLOTS);
        if (maxSecondaries == 0 || mainWandItemId == null || mainWandItemId.isBlank() || hotbarCandidates == null) {
            return List.of();
        }

        Set<String> usedWands = new HashSet<>();
        Set<String> usedFocuses = new HashSet<>();
        usedWands.add(normalizeId(mainWandItemId));
        if (mainFocusItemId != null && !mainFocusItemId.isBlank()) {
            usedFocuses.add(normalizeId(mainFocusItemId));
        }

        List<HotbarWandCandidate> selected = new ArrayList<>(maxSecondaries);
        for (HotbarWandCandidate candidate : hotbarCandidates) {
            if (selected.size() >= maxSecondaries) {
                break;
            }
            if (candidate == null || candidate.hotbarSlot() == mainHandSlot) {
                continue;
            }
            if (candidate.hotbarSlot() < 0 || candidate.hotbarSlot() >= HOTBAR_SIZE) {
                continue;
            }
            if (!candidate.hasSpell() || candidate.onCooldown()) {
                continue;
            }
            if (candidate.wandItemId() == null || candidate.wandItemId().isBlank()
                    || candidate.focusItemId() == null || candidate.focusItemId().isBlank()) {
                continue;
            }
            String wandId = normalizeId(candidate.wandItemId());
            String focusId = normalizeId(candidate.focusItemId());
            if (focusBlacklist != null && focusBlacklist.contains(focusId)) {
                continue;
            }
            if (usedWands.contains(wandId) || usedFocuses.contains(focusId)) {
                continue;
            }
            usedWands.add(wandId);
            usedFocuses.add(focusId);
            selected.add(candidate);
        }
        return selected;
    }

    /**
     * 计算本次联合释放的最高吟唱时间（含主手）。
     */
    public static int computeMaxChantTicks(int mainHandEffectiveChantTicks, List<Integer> secondaryEffectiveChantTicks) {
        int max = Math.max(0, mainHandEffectiveChantTicks);
        if (secondaryEffectiveChantTicks != null) {
            for (Integer ticks : secondaryEffectiveChantTicks) {
                if (ticks != null && ticks > max) {
                    max = ticks;
                }
            }
        }
        return max;
    }

    /**
     * 计算某槽位在扇形阵列中的对称偏转角（度，左负右正）。
     */
    public static float computeFanAngleDeg(int index, int totalCount) {
        if (totalCount <= 1) {
            return 0.0F;
        }
        int clampedIndex = Mth.clamp(index, 0, totalCount - 1);
        float maxSpread = Math.min(74.0F, 20.0F * (totalCount - 1));
        float norm = (2.0F * clampedIndex / (totalCount - 1)) - 1.0F;
        return norm * maxSpread;
    }

    /**
     * 计算悬浮魔杖在世界空间中的位置与朝向基准。
     */
    public static FloatingSlotPose computeFloatingPose(
            Vec3 playerPos,
            float bodyYawDeg,
            boolean crouching,
            int index,
            int totalCount,
            float animTimeSec,
            float chantProgress,
            float recoilProgress,
            Vec3 lookDir
    ) {
        float clampedChant = Mth.clamp(chantProgress, 0.0F, 1.0F);
        float clampedRecoil = Mth.clamp(recoilProgress, 0.0F, 1.0F);
        double yawRad = Math.toRadians(bodyYawDeg);

        // Minecraft 坐标系：yaw=0 朝向 +Z；前=(-sin, 0, cos)，后=(sin, 0, -cos)，右=(-cos, 0, -sin)
        Vec3 forward = new Vec3(-Math.sin(yawRad), 0.0D, Math.cos(yawRad));
        Vec3 back = new Vec3(Math.sin(yawRad), 0.0D, -Math.cos(yawRad));
        Vec3 right = new Vec3(-Math.cos(yawRad), 0.0D, -Math.sin(yawRad));

        float fanAngleDeg = computeFanAngleDeg(index, totalCount);
        double angleRad = Math.toRadians(fanAngleDeg);

        double arcRadius = 0.72D + 0.038D * Math.min(MAX_FLOATING_SLOTS, Math.max(1, totalCount)) + 0.14D * clampedChant;
        double backDist = 0.78D - 0.20D * (1.0D - Math.cos(angleRad)) - 0.14D * clampedChant;
        double baseY = crouching ? 1.04D : 1.32D;

        double lateral = Math.sin(angleRad) * arcRadius;
        double vertical = Math.cos(angleRad) * (arcRadius * 0.58D) - 0.06D;
        double bobAmp = 0.052D * (1.0D - 0.45D * clampedChant);
        double bobY = Math.sin(animTimeSec * 2.7D + index * 1.05D) * bobAmp;

        Vec3 aim = lookDir.lengthSqr() > 1.0E-5D ? lookDir.normalize() : forward;
        double thrust = Math.sin(clampedRecoil * Math.PI) * 0.34D;

        Vec3 worldPos = new Vec3(
                playerPos.x + back.x * backDist + right.x * lateral + aim.x * thrust,
                playerPos.y + baseY + vertical + bobY + aim.y * thrust,
                playerPos.z + back.z * backDist + right.z * lateral + aim.z * thrust
        );
        return new FloatingSlotPose(worldPos, fanAngleDeg, forward, right);
    }

    /**
     * 计算服务端安全的投射物发射起点（沿玩家眼部到浮杖杖尖做方块碰撞裁剪，防止贴墙穿模自爆）。
     */
    public static Vec3 computeSafeLaunchPosition(Level level, Vec3 eyePos, Vec3 desiredWandPos, Vec3 aimDir) {
        Vec3 normalizedAim = aimDir.lengthSqr() > 1.0E-5D ? aimDir.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
        Vec3 desiredTip = desiredWandPos.add(normalizedAim.scale(0.32D));
        if (level == null) {
            return desiredTip;
        }
        Vec3 delta = desiredTip.subtract(eyePos);
        double dist = delta.length();
        if (dist < 0.15D) {
            return desiredTip;
        }
        BlockHitResult hit = level.clip(new ClipContext(
                eyePos,
                desiredTip,
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                null
        ));
        if (hit == null || hit.getType() == HitResult.Type.MISS) {
            return desiredTip;
        }
        Vec3 toHit = hit.getLocation().subtract(eyePos);
        double hitDist = toHit.length();
        if (hitDist <= 0.25D) {
            return eyePos.add(normalizedAim.scale(0.35D));
        }
        return eyePos.add(toHit.normalize().scale(hitDist - 0.18D));
    }

    /**
     * 将 Goety SpellType 枚举名映射为流派主色调 RGB（无 Goety 类硬依赖，客户端/测试通用）。
     */
    public static int colorForSpellTypeName(@Nullable String spellTypeName) {
        if (spellTypeName == null || spellTypeName.isBlank()) {
            return 0xC45CFF;
        }
        return switch (spellTypeName.toUpperCase(Locale.ROOT)) {
            case "NECROMANCY" -> 0x45F2C6;
            case "NETHER" -> 0xFF6B35;
            case "FROST" -> 0x6DE6FF;
            case "GEOMANCY" -> 0xE6A14A;
            case "WIND" -> 0xD8FBFF;
            case "STORM" -> 0xFFE15E;
            case "ABYSS" -> 0x3B8EFF;
            case "WILD" -> 0x5EE072;
            case "VOID" -> 0xB84DFF;
            case "ILL" -> 0xA2B8D4;
            default -> 0xD65CFF;
        };
    }

    private static String normalizeId(String id) {
        return id.trim().toLowerCase(Locale.ROOT);
    }
}
