package com.luckgoose.goosecurios.compat.tacz;

import net.minecraft.util.Mth;

/** 赛博精神病内部累计分数的纯数学规则。 */
final class CyberPsychosisMath {

    private static final double STEP_EPSILON = 1.0E-9D;

    private CyberPsychosisMath() {
    }

    static double getBaseInitialScore(double initialChance, double maxChance) {
        return Math.min(initialChance, maxChance);
    }

    /**
     * 返回幸运值造成的有符号调整量：正幸运降低初始分数，负幸运提高初始分数。
     */
    static double getLuckAdjustment(double luck, double luckPerStep, double adjustmentPerStep) {
        if (!Double.isFinite(luck)
                || !Double.isFinite(luckPerStep)
                || !Double.isFinite(adjustmentPerStep)
                || luckPerStep <= 0.0D
                || adjustmentPerStep < 0.0D) {
            return 0.0D;
        }

        double stepCount = Math.abs(luck) / luckPerStep;
        double steps = Math.floor(stepCount + STEP_EPSILON);
        return Math.copySign(steps * adjustmentPerStep, luck);
    }

    /**
     * 计算幸运值影响后的内部初始分数。该值允许低于0，但不会超过最大爆头概率。
     */
    static double getInitialScore(double initialChance, double maxChance, double luck,
                                  double luckPerStep, double adjustmentPerStep) {
        double baseScore = getBaseInitialScore(initialChance, maxChance);
        double rawScore = baseScore - getLuckAdjustment(luck, luckPerStep, adjustmentPerStep);
        return Math.min(rawScore, maxChance);
    }

    /** 将内部累计分数转换为真正参与随机判定的概率。 */
    static double getRollChance(double score, double maxChance) {
        if (!Double.isFinite(score) || !Double.isFinite(maxChance)) {
            return 0.0D;
        }
        return Mth.clamp(score, 0.0D, Math.max(maxChance, 0.0D));
    }

    /** 未爆头后增加内部分数，同时保留最大概率上限。 */
    static double increaseScore(double score, double fallbackInitialScore,
                                double increment, double maxChance) {
        double currentScore = Double.isFinite(score) ? score : fallbackInitialScore;
        return Math.min(currentScore + increment, maxChance);
    }

    static boolean isExpired(Integer lastDamageTick, int currentTick, int resetAfterTicks) {
        return resetAfterTicks > 0
                && lastDamageTick != null
                && (long) currentTick - lastDamageTick >= resetAfterTicks;
    }
}
