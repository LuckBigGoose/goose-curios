package com.luckgoose.goosecurios.compat.malum;

import com.luckgoose.goosecurios.config.UndertakerLanternConfig;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.CombatRules;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 葬仪师的提灯核心纯逻辑状态机（全生物 8% 最大生命活体剥魂、拾魂增益、全九系精魂横扫引爆连锁与超时吞回）
 */
public final class UndertakerState {

    /**
     * 灵灾全部 9 种精魂的专属送葬引爆类型
     */
    public enum SpiritChainKind {
        WICKED,
        SACRED,
        ARCANE,
        INFERNAL,
        EARTHEN,
        AERIAL,
        AQUEOUS,
        ELDRITCH,
        UMBRAL;

        public static SpiritChainKind fromSpiritIdentifier(String identifier) {
            if (identifier == null || identifier.isEmpty()) {
                return ARCANE;
            }
            String id = identifier.toLowerCase();
            if (id.contains("wicked")) {
                return WICKED;
            }
            if (id.contains("sacred")) {
                return SACRED;
            }
            if (id.contains("infernal")) {
                return INFERNAL;
            }
            if (id.contains("earthen")) {
                return EARTHEN;
            }
            if (id.contains("aerial")) {
                return AERIAL;
            }
            if (id.contains("aqueous")) {
                return AQUEOUS;
            }
            if (id.contains("eldritch")) {
                return ELDRITCH;
            }
            if (id.contains("umbral")) {
                return UMBRAL;
            }
            return ARCANE;
        }
    }

    public record Params(
            double hpRatioPerExtraction,
            int extractionMinIntervalTicks,
            int spiritsPerExtraction,
            int maxActiveFieldSpirits,
            double scatterMinRadius,
            double scatterMaxRadius,
            int pickupArmDelayTicks,
            double pickupAttractRadius,
            int maxCadenceStacks,
            int cadenceDurationTicks,
            double attackSpeedPerStack,
            double armorPenetrationPerStack,
            double minChargeForSweep,
            double sweepDetonateRadius,
            double chainEffectRadius,
            double wickedBurstAttackMultiplier,
            double wickedArmorReductionPerStack,
            double wickedVulnerabilityPerStack,
            int wickedMaxStacks,
            int wickedDurationTicks,
            double sacredHealMaxHpRatio,
            double sacredFlatHeal,
            int sacredCleanseCount,
            double sacredTargetMaxHpDamageRatio,
            double sacredMaxDamagePerSpirit,
            double arcaneBombardBaseDamage,
            double arcaneBombardAttackMultiplier,
            double infernalAttackMultiplier,
            int infernalBurnSeconds,
            double infernalMissingHpRatio,
            double infernalMaxBonusDamagePerSpirit,
            double earthenAttackMultiplier,
            double earthenShieldMaxHpRatio,
            double earthenMaxShieldMaxHpRatio,
            int earthenDurationTicks,
            double aerialAttackMultiplier,
            double aerialPullStrength,
            double aerialSpeedPerStack,
            int aerialMaxStacks,
            int aerialDurationTicks,
            double aqueousAttackMultiplier,
            double aqueousWeakenSlowPerStack,
            int aqueousMaxStacks,
            int aqueousDurationTicks,
            double eldritchAttackMultiplier,
            int eldritchEffectDurationTicks,
            double umbralAttackMultiplier,
            double umbralTargetMaxHpRatio,
            double umbralMaxHpDamageCapPerSpirit,
            int umbralEffectDurationTicks,
            boolean suppressMaterialSpiritDrops,
            int deathScatterSpiritsMax,
            int spiritExpireTicks,
            double hostDevourHealMaxHpRatio,
            double hostDevourMaxFlatHeal,
            double hostFrenzyAttackPerStack,
            double hostFrenzySpeedPerStack,
            int hostFrenzyMaxStacks,
            int hostFrenzyDurationTicks
    ) {
        public static Params defaults() {
            return new Params(
                    0.08D, 5, 2, 12, 2.8D, 5.2D, 12,
                    2.0D, 8, 160, 0.08D, 0.075D,
                    0.85D, 7.5D, 6.5D,
                    0.75D, 0.15D, 0.08D, 4, 120,
                    0.05D, 2.0D, 1, 0.025D, 90.0D,
                    6.0D, 1.65D,
                    1.10D, 6, 0.03D, 120.0D,
                    0.90D, 0.08D, 0.40D, 120,
                    0.85D, 0.55D, 0.12D, 3, 120,
                    0.80D, 0.15D, 3, 120,
                    1.25D, 100,
                    2.20D, 0.04D, 160.0D, 100,
                    true, 2, 120, 0.025D, 150.0D, 0.10D, 0.08D, 4, 160
            );
        }

        public static Params fromConfig() {
            try {
                if (!UndertakerLanternConfig.SPEC.isLoaded()) {
                    return defaults();
                }
                double minR = UndertakerLanternConfig.SCATTER_MIN_RADIUS.get();
                double maxR = Math.max(minR, UndertakerLanternConfig.SCATTER_MAX_RADIUS.get());
                return new Params(
                        UndertakerLanternConfig.HP_RATIO_PER_EXTRACTION.get(),
                        UndertakerLanternConfig.EXTRACTION_MIN_INTERVAL_TICKS.get(),
                        UndertakerLanternConfig.SPIRITS_PER_EXTRACTION.get(),
                        UndertakerLanternConfig.MAX_ACTIVE_FIELD_SPIRITS.get(),
                        minR,
                        maxR,
                        UndertakerLanternConfig.PICKUP_ARM_DELAY_TICKS.get(),
                        UndertakerLanternConfig.PICKUP_ATTRACT_RADIUS.get(),
                        UndertakerLanternConfig.MAX_CADENCE_STACKS.get(),
                        UndertakerLanternConfig.CADENCE_DURATION_TICKS.get(),
                        UndertakerLanternConfig.ATTACK_SPEED_PER_STACK.get(),
                        UndertakerLanternConfig.ARMOR_PENETRATION_PER_STACK.get(),
                        UndertakerLanternConfig.MIN_CHARGE_FOR_SWEEP.get(),
                        UndertakerLanternConfig.SWEEP_DETONATE_RADIUS.get(),
                        UndertakerLanternConfig.CHAIN_EFFECT_RADIUS.get(),
                        UndertakerLanternConfig.WICKED_BURST_ATTACK_MULTIPLIER.get(),
                        UndertakerLanternConfig.WICKED_ARMOR_REDUCTION_PER_STACK.get(),
                        UndertakerLanternConfig.WICKED_VULNERABILITY_PER_STACK.get(),
                        UndertakerLanternConfig.WICKED_MAX_STACKS.get(),
                        UndertakerLanternConfig.WICKED_DURATION_TICKS.get(),
                        UndertakerLanternConfig.SACRED_HEAL_MAX_HP_RATIO.get(),
                        UndertakerLanternConfig.SACRED_FLAT_HEAL.get(),
                        UndertakerLanternConfig.SACRED_CLEANSE_COUNT.get(),
                        UndertakerLanternConfig.SACRED_TARGET_MAX_HP_DAMAGE_RATIO.get(),
                        UndertakerLanternConfig.SACRED_MAX_DAMAGE_PER_SPIRIT.get(),
                        UndertakerLanternConfig.ARCANE_BOMBARD_BASE_DAMAGE.get(),
                        UndertakerLanternConfig.ARCANE_BOMBARD_ATTACK_MULTIPLIER.get(),
                        UndertakerLanternConfig.INFERNAL_ATTACK_MULTIPLIER.get(),
                        UndertakerLanternConfig.INFERNAL_BURN_SECONDS.get(),
                        UndertakerLanternConfig.INFERNAL_MISSING_HP_RATIO.get(),
                        UndertakerLanternConfig.INFERNAL_MAX_BONUS_DAMAGE_PER_SPIRIT.get(),
                        UndertakerLanternConfig.EARTHEN_ATTACK_MULTIPLIER.get(),
                        UndertakerLanternConfig.EARTHEN_SHIELD_MAX_HP_RATIO.get(),
                        UndertakerLanternConfig.EARTHEN_MAX_SHIELD_MAX_HP_RATIO.get(),
                        UndertakerLanternConfig.EARTHEN_DURATION_TICKS.get(),
                        UndertakerLanternConfig.AERIAL_ATTACK_MULTIPLIER.get(),
                        UndertakerLanternConfig.AERIAL_PULL_STRENGTH.get(),
                        UndertakerLanternConfig.AERIAL_SPEED_PER_STACK.get(),
                        UndertakerLanternConfig.AERIAL_MAX_STACKS.get(),
                        UndertakerLanternConfig.AERIAL_DURATION_TICKS.get(),
                        UndertakerLanternConfig.AQUEOUS_ATTACK_MULTIPLIER.get(),
                        UndertakerLanternConfig.AQUEOUS_WEAKEN_SLOW_PER_STACK.get(),
                        UndertakerLanternConfig.AQUEOUS_MAX_STACKS.get(),
                        UndertakerLanternConfig.AQUEOUS_DURATION_TICKS.get(),
                        UndertakerLanternConfig.ELDRITCH_ATTACK_MULTIPLIER.get(),
                        UndertakerLanternConfig.ELDRITCH_EFFECT_DURATION_TICKS.get(),
                        UndertakerLanternConfig.UMBRAL_ATTACK_MULTIPLIER.get(),
                        UndertakerLanternConfig.UMBRAL_TARGET_MAX_HP_RATIO.get(),
                        UndertakerLanternConfig.UMBRAL_MAX_HP_DAMAGE_CAP_PER_SPIRIT.get(),
                        UndertakerLanternConfig.UMBRAL_EFFECT_DURATION_TICKS.get(),
                        UndertakerLanternConfig.SUPPRESS_MATERIAL_SPIRIT_DROPS.get(),
                        UndertakerLanternConfig.DEATH_SCATTER_SPIRITS_MAX.get(),
                        UndertakerLanternConfig.SPIRIT_EXPIRE_TICKS.get(),
                        UndertakerLanternConfig.HOST_DEVOUR_HEAL_MAX_HP_RATIO.get(),
                        UndertakerLanternConfig.HOST_DEVOUR_MAX_FLAT_HEAL.get(),
                        UndertakerLanternConfig.HOST_FRENZY_ATTACK_PER_STACK.get(),
                        UndertakerLanternConfig.HOST_FRENZY_SPEED_PER_STACK.get(),
                        UndertakerLanternConfig.HOST_FRENZY_MAX_STACKS.get(),
                        UndertakerLanternConfig.HOST_FRENZY_DURATION_TICKS.get()
                );
            } catch (Exception ignored) {
                return defaults();
            }
        }
    }

    public record ExtractionResult(boolean triggered, int spiritsToSpawn) {
        public static final ExtractionResult NONE = new ExtractionResult(false, 0);
    }

    public record WickedChainEval(float burstDamage, int stacksAdded, double totalArmorReduction, double totalVulnerability) {
    }

    public record SacredChainEval(float playerHeal, int cleanseCount, float targetRadiantDamage) {
    }

    public record ArcaneChainEval(float bombardDamage) {
    }

    public record InfernalChainEval(float totalDamage, int burnSeconds) {
    }

    public record EarthenChainEval(float quakeDamage, float shieldGrant, float maxShieldCap) {
    }

    public record AerialChainEval(float galeDamage, int newSpeedStacks, double totalSpeedBonus) {
    }

    public record AqueousChainEval(float tideDamage, int newChillStacks, double weakenSlowRatio) {
    }

    public record EldritchChainEval(float eldritchDamage, int effectDurationTicks) {
    }

    public record UmbralChainEval(float umbralDamage, int effectDurationTicks) {
    }

    public record HostDevourEval(float healAmount, int newFrenzyStacks, double attackBonusRatio, double speedBonusRatio) {
    }

    public static final class TargetExtractionTracker {
        private double accumulatedDamage;
        private long lastHitGameTime;
        private long lastExtractedGameTime = -9999L;

        public double accumulatedDamage() {
            return accumulatedDamage;
        }
    }

    public static final class Instance {
        private int cadenceStacks;
        private int cadenceTicks;
        private int maxCadenceTicks = 160;
        private long lastExtractionGameTime = -9999L;
        private int spiritCycleCounter;
        private final Map<UUID, TargetExtractionTracker> targetTrackers = new ConcurrentHashMap<>();

        public int cadenceStacks() {
            return cadenceStacks;
        }

        public int cadenceTicks() {
            return cadenceTicks;
        }

        public int maxCadenceTicks() {
            return maxCadenceTicks;
        }

        public int nextSpiritCycleIndex() {
            return spiritCycleCounter++;
        }

        public double currentAttackSpeedBonus(Params params) {
            if (cadenceStacks <= 0 || cadenceTicks <= 0) {
                return 0.0D;
            }
            return cadenceStacks * Math.max(0.0D, params.attackSpeedPerStack());
        }

        public double currentArmorPenetration(Params params) {
            if (cadenceStacks <= 0 || cadenceTicks <= 0) {
                return 0.0D;
            }
            return Mth.clamp(cadenceStacks * Math.max(0.0D, params.armorPenetrationPerStack()), 0.0D, 1.0D);
        }

        public int onCollectSpirit(Params params) {
            int maxStacks = Math.max(1, params.maxCadenceStacks());
            int duration = Math.max(1, params.cadenceDurationTicks());
            this.cadenceStacks = Math.min(maxStacks, this.cadenceStacks + 1);
            this.cadenceTicks = duration;
            this.maxCadenceTicks = duration;
            return this.cadenceStacks;
        }

        public ExtractionResult onScytheHitTarget(UUID targetId,
                                                  double damageDealt,
                                                  double targetMaxHp,
                                                  long gameTime,
                                                  Params params) {
            if (damageDealt <= 0.0D || targetMaxHp <= 0.0D) {
                return ExtractionResult.NONE;
            }

            TargetExtractionTracker tracker = targetTrackers.computeIfAbsent(targetId, k -> new TargetExtractionTracker());
            if (tracker.lastHitGameTime > 0L && gameTime - tracker.lastHitGameTime > 300L) {
                tracker.accumulatedDamage = 0.0D;
            }
            tracker.lastHitGameTime = gameTime;
            tracker.accumulatedDamage += damageDealt;

            if (gameTime - lastExtractionGameTime < Math.max(0, params.extractionMinIntervalTicks())) {
                return ExtractionResult.NONE;
            }

            double hpThreshold = computeDamageThreshold(targetMaxHp, params);
            if (hpThreshold <= 1.0E-4D || tracker.accumulatedDamage + 1.0E-6D < hpThreshold) {
                return ExtractionResult.NONE;
            }

            int rawTriggers = Math.max(1, (int) ((tracker.accumulatedDamage + 1.0E-6D) / hpThreshold));
            int triggerCount = Math.min(2, rawTriggers);
            tracker.accumulatedDamage %= hpThreshold;
            tracker.lastExtractedGameTime = gameTime;
            this.lastExtractionGameTime = gameTime;

            int totalSpirits = Math.min(
                    Math.max(1, params.maxActiveFieldSpirits()),
                    triggerCount * Math.max(1, params.spiritsPerExtraction())
            );
            return new ExtractionResult(true, totalSpirits);
        }

        public boolean didExtractFromTargetOnTick(UUID targetId, long gameTime) {
            TargetExtractionTracker tracker = targetTrackers.get(targetId);
            return tracker != null && tracker.lastExtractedGameTime == gameTime;
        }

        public boolean tick(long gameTime) {
            boolean changed = false;
            if (cadenceTicks > 0) {
                cadenceTicks--;
                if (cadenceTicks <= 0 && cadenceStacks > 0) {
                    cadenceStacks = 0;
                    changed = true;
                }
            }
            if (gameTime % 200L == 0L && !targetTrackers.isEmpty()) {
                targetTrackers.entrySet().removeIf(e -> gameTime - e.getValue().lastHitGameTime > 600L);
            }
            return changed;
        }

        public void reset() {
            cadenceStacks = 0;
            cadenceTicks = 0;
            targetTrackers.clear();
        }
    }

    private static final Map<UUID, Instance> INSTANCES = new ConcurrentHashMap<>();
    private static final Set<UUID> PENDING_REFRESH = ConcurrentHashMap.newKeySet();

    private UndertakerState() {
    }

    public static Instance getOrCreate(UUID playerId) {
        return INSTANCES.computeIfAbsent(playerId, k -> new Instance());
    }

    public static Instance getIfPresent(UUID playerId) {
        return INSTANCES.get(playerId);
    }

    public static void remove(UUID playerId) {
        INSTANCES.remove(playerId);
        PENDING_REFRESH.remove(playerId);
    }

    public static void requestEquipmentRefresh(UUID playerId) {
        PENDING_REFRESH.add(playerId);
    }

    public static boolean consumeEquipmentRefresh(UUID playerId) {
        return PENDING_REFRESH.remove(playerId);
    }

    public static double computeDamageThreshold(double targetMaxHp, Params params) {
        return Math.max(0.1D, targetMaxHp * Math.max(0.001D, params.hpRatioPerExtraction()));
    }

    public static float applyArmorPenetrationToPreArmorDamage(float rawDamage,
                                                              float armor,
                                                              float toughness,
                                                              double penetrationRatio) {
        if (rawDamage <= 0.0F || armor <= 0.0F || penetrationRatio <= 1.0E-4D) {
            return rawDamage;
        }
        float pen = (float) Mth.clamp(penetrationRatio, 0.0D, 1.0D);
        float normalAfter = CombatRules.getDamageAfterAbsorb(rawDamage, armor, toughness);
        float piercedAfter = CombatRules.getDamageAfterAbsorb(rawDamage, armor * (1.0F - pen), toughness * (1.0F - pen));
        if (normalAfter <= 1.0E-4F || piercedAfter <= normalAfter) {
            return rawDamage;
        }
        float lo = rawDamage;
        float hi = rawDamage * 6.0F;
        while (CombatRules.getDamageAfterAbsorb(hi, armor, toughness) < piercedAfter && hi < rawDamage * 64.0F) {
            hi *= 2.0F;
        }
        for (int i = 0; i < 16; i++) {
            float mid = 0.5F * (lo + hi);
            if (CombatRules.getDamageAfterAbsorb(mid, armor, toughness) < piercedAfter) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        return 0.5F * (lo + hi);
    }

    public static WickedChainEval evaluateWickedChain(int count,
                                                      int existingWickedStacks,
                                                      double playerAttackDamage,
                                                      Params params) {
        int n = Math.max(1, count);
        float burst = (float) (Math.max(1.0D, playerAttackDamage) * Math.max(0.0D, params.wickedBurstAttackMultiplier()) * n);
        int newStacks = Math.min(Math.max(1, params.wickedMaxStacks()), Math.max(0, existingWickedStacks) + n);
        double armorRed = Mth.clamp(newStacks * Math.max(0.0D, params.wickedArmorReductionPerStack()), 0.0D, 0.95D);
        double vuln = newStacks * Math.max(0.0D, params.wickedVulnerabilityPerStack());
        return new WickedChainEval(burst, newStacks, armorRed, vuln);
    }

    public static SacredChainEval evaluateSacredChain(int count,
                                                      double playerMaxHp,
                                                      double targetMaxHp,
                                                      Params params) {
        int n = Math.max(1, count);
        float healPer = (float) (Math.max(1.0D, playerMaxHp) * Math.max(0.0D, params.sacredHealMaxHpRatio())
                + Math.max(0.0D, params.sacredFlatHeal()));
        int cleanse = n * Math.max(0, params.sacredCleanseCount());
        double perSpiritDmg = Math.min(
                Math.max(0.0D, params.sacredMaxDamagePerSpirit()),
                Math.max(0.0D, targetMaxHp) * Math.max(0.0D, params.sacredTargetMaxHpDamageRatio())
        );
        return new SacredChainEval(healPer * n, cleanse, (float) (perSpiritDmg * n));
    }

    public static ArcaneChainEval evaluateArcaneChain(int count,
                                                      double playerAttackDamage,
                                                      Params params) {
        int n = Math.max(1, count);
        double single = Math.max(0.0D, params.arcaneBombardBaseDamage())
                + Math.max(1.0D, playerAttackDamage) * Math.max(0.0D, params.arcaneBombardAttackMultiplier());
        return new ArcaneChainEval((float) (single * n));
    }

    /**
     * 狱火焚脉：基础烈焰冲击 + 对燃烧中（或被多枚狱火连炸）目标结算已损生命比例伤害
     */
    public static InfernalChainEval evaluateInfernalChain(int count,
                                                          double playerAttackDamage,
                                                          double targetCurrentHp,
                                                          double targetMaxHp,
                                                          boolean alreadyOnFire,
                                                          Params params) {
        int n = Math.max(1, count);
        double base = Math.max(1.0D, playerAttackDamage) * Math.max(0.0D, params.infernalAttackMultiplier()) * n;
        // 若目标本就在燃烧，或单次引爆了 >=2 枚狱火精魂（首枚点燃、后续触发爆燃），结算已损生命比例伤害
        int bonusTriggers = alreadyOnFire ? n : Math.max(0, n - 1);
        double missingHp = Math.max(0.0D, targetMaxHp - Math.max(0.0D, targetCurrentHp));
        double perSpiritExecute = Math.min(
                Math.max(0.0D, params.infernalMaxBonusDamagePerSpirit()),
                missingHp * Math.max(0.0D, params.infernalMissingHpRatio())
        );
        int burnSecs = Math.max(1, params.infernalBurnSeconds()) * n;
        return new InfernalChainEval((float) (base + perSpiritExecute * bonusTriggers), Math.min(30, burnSecs));
    }

    /**
     * 大地震垒：重锤冲击伤害 + 玩家按最大生命值比例获得岩甲吸收护盾
     */
    public static EarthenChainEval evaluateEarthenChain(int count,
                                                        double playerAttackDamage,
                                                        double playerMaxHp,
                                                        Params params) {
        int n = Math.max(1, count);
        float dmg = (float) (Math.max(1.0D, playerAttackDamage) * Math.max(0.0D, params.earthenAttackMultiplier()) * n);
        float maxCap = (float) (Math.max(1.0D, playerMaxHp) * Math.max(0.05D, params.earthenMaxShieldMaxHpRatio()));
        float grant = (float) Math.min(maxCap, Math.max(1.0D, playerMaxHp) * Math.max(0.0D, params.earthenShieldMaxHpRatio()) * n);
        return new EarthenChainEval(dmg, grant, maxCap);
    }

    /**
     * 澄空裂风：真空裂风伤害 + 牵引聚怪 + 玩家叠加高额疾风移速
     */
    public static AerialChainEval evaluateAerialChain(int count,
                                                      int existingSpeedStacks,
                                                      double playerAttackDamage,
                                                      Params params) {
        int n = Math.max(1, count);
        float dmg = (float) (Math.max(1.0D, playerAttackDamage) * Math.max(0.0D, params.aerialAttackMultiplier()) * n);
        int newStacks = Math.min(Math.max(1, params.aerialMaxStacks()), Math.max(0, existingSpeedStacks) + n);
        double speedBonus = newStacks * Math.max(0.0D, params.aerialSpeedPerStack());
        return new AerialChainEval(dmg, newStacks, speedBonus);
    }

    /**
     * 碧水凝滞：寒潮冲击伤害 + 削减敌人攻击力与移动速度
     */
    public static AqueousChainEval evaluateAqueousChain(int count,
                                                        int existingChillStacks,
                                                        double playerAttackDamage,
                                                        Params params) {
        int n = Math.max(1, count);
        float dmg = (float) (Math.max(1.0D, playerAttackDamage) * Math.max(0.0D, params.aqueousAttackMultiplier()) * n);
        int newStacks = Math.min(Math.max(1, params.aqueousMaxStacks()), Math.max(0, existingChillStacks) + n);
        double ratio = Mth.clamp(newStacks * Math.max(0.0D, params.aqueousWeakenSlowPerStack()), 0.0D, 0.85D);
        return new AqueousChainEval(dmg, newStacks, ratio);
    }

    /**
     * 邪术蚀魂：异界巫毒重击 + 对敌静默与凋零 + 赋予自身奥术回响
     */
    public static EldritchChainEval evaluateEldritchChain(int count,
                                                          double playerAttackDamage,
                                                          Params params) {
        int n = Math.max(1, count);
        float dmg = (float) (Math.max(1.0D, playerAttackDamage) * Math.max(0.0D, params.eldritchAttackMultiplier()) * n);
        int dur = Math.max(20, params.eldritchEffectDurationTicks());
        return new EldritchChainEval(dmg, dur);
    }

    /**
     * 幽影断命：高倍率暗影吞噬 + 目标最大生命值百分比重创 + 失明虚弱
     */
    public static UmbralChainEval evaluateUmbralChain(int count,
                                                      double playerAttackDamage,
                                                      double targetMaxHp,
                                                      Params params) {
        int n = Math.max(1, count);
        double atkPart = Math.max(1.0D, playerAttackDamage) * Math.max(0.0D, params.umbralAttackMultiplier());
        double hpPart = Math.min(
                Math.max(0.0D, params.umbralMaxHpDamageCapPerSpirit()),
                Math.max(0.0D, targetMaxHp) * Math.max(0.0D, params.umbralTargetMaxHpRatio())
        );
        int dur = Math.max(20, params.umbralEffectDurationTicks());
        return new UmbralChainEval((float) ((atkPart + hpPart) * n), dur);
    }

    public static HostDevourEval evaluateHostDevour(double hostMaxHp,
                                                    int currentFrenzyStacks,
                                                    Params params) {
        double heal = Math.min(
                Math.max(0.0D, params.hostDevourMaxFlatHeal()),
                Math.max(1.0D, hostMaxHp) * Math.max(0.0D, params.hostDevourHealMaxHpRatio())
        );
        int stacks = Math.min(Math.max(1, params.hostFrenzyMaxStacks()), Math.max(0, currentFrenzyStacks) + 1);
        double atk = stacks * Math.max(0.0D, params.hostFrenzyAttackPerStack());
        double spd = stacks * Math.max(0.0D, params.hostFrenzySpeedPerStack());
        return new HostDevourEval((float) heal, stacks, atk, spd);
    }
}
