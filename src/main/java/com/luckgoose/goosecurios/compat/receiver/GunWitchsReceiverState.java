package com.luckgoose.goosecurios.compat.receiver;

import com.luckgoose.goosecurios.config.GunWitchsReceiverConfig;
import com.luckgoose.goosecurios.util.ComponentUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.CombatRules;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 枪巫的机匣（gun_witchs_receiver）核心状态机（《勇者之章Ⅲ》深度适配版）：
 * <ul>
 *   <li>【越冷增压 · 膛温系统】：按聚晶原版读条+冷却计算载荷升温，60%~99% 红温增伤燃血，100% 炸膛融毁锁枪破绽</li>
 *   <li>【枪伤融咒】+ 玩家短时融咒窗口：保证延迟子实体（冰块、深渊激光、闪电链）完整继承枪伤转化</li>
 *   <li>五大枪系差异化状态：狙击充能/爆头泄热、全自动蚀魔弹痕破适应、霰弹2帧聚能扇射、手枪快拔死眼+双响回环、重武器奇点聚怪</li>
 * </ul>
 */
public final class GunWitchsReceiverState {

    public enum ReceiverGunCategory {
        SNIPER,
        RIFLE,
        SMG_MG,
        SHOTGUN,
        PISTOL,
        RPG;

        public boolean isRapidFire() {
            return this == RIFLE || this == SMG_MG;
        }

        public static ReceiverGunCategory classify(@Nullable String taczType,
                                                   int pelletCount,
                                                   boolean hasExplosion,
                                                   boolean autoOrBurst,
                                                   int roundsPerMinute) {
            if (hasExplosion) {
                return RPG;
            }
            if (taczType != null && !taczType.isBlank()) {
                String norm = taczType.trim().toLowerCase(Locale.ROOT);
                switch (norm) {
                    case "sniper" -> {
                        return SNIPER;
                    }
                    case "shotgun" -> {
                        return SHOTGUN;
                    }
                    case "pistol" -> {
                        return PISTOL;
                    }
                    case "rpg" -> {
                        return RPG;
                    }
                    case "smg", "mg" -> {
                        return SMG_MG;
                    }
                    case "rifle" -> {
                        return autoOrBurst || roundsPerMinute >= 340 ? RIFLE : SNIPER;
                    }
                    default -> {
                    }
                }
            }
            if (pelletCount >= 3) {
                return SHOTGUN;
            }
            if (autoOrBurst) {
                return roundsPerMinute >= 720 ? SMG_MG : RIFLE;
            }
            return roundsPerMinute >= 240 ? PISTOL : SNIPER;
        }
    }

    public record Params(
            Set<String> focusBlacklist,
            double gunDamageConversionRatio,
            double wandBaseSpellBonus,
            double matchingStaffSpellBonus,
            double matchingStaffConversionBonus,
            int sniperMaxAdsTicks,
            double sniperBaseSpellMultiplier,
            double sniperMaxAdsBonus,
            double sniperAdsHeadshotBonus,
            double sniperHeadshotCriticalMult,
            double sniperHeadshotHeatVent,
            int rifleHitsPerSpell,
            int smgMgHitsPerSpell,
            int rapidSpellMinCooldownTicks,
            double rapidMarkVulnPerStack,
            int rapidMarkMaxStacks,
            double rapidAdaptationBreakerRatio,
            int shotgunCooldownTicks,
            int shotgunFanProjectileCount,
            double shotgunSpellBonusPerPellet,
            double shotgunCloseRangeBlocks,
            double shotgunCloseArmorPenetration,
            int pistolHitsPerSpell,
            int pistolMinCooldownTicks,
            int pistolQuickdrawCooldownTicks,
            double pistolQuickdrawSpellMultiplier,
            double pistolFollowupBulletBonus,
            double rpgPullRadiusBlocks,
            double rpgSpellMultiplier,
            boolean blockDirectWandCast,
            double baseHeatPerCast,
            double spellWeightHeatScale,
            double maxHeatPerSingleCast,
            double heatCoolPerSecond,
            double redlineHeatThreshold,
            double redlineMaxDamageBonus,
            double redlineMaxHpBurnRatio,
            double meltdownMaxHpBurnRatio,
            int meltdownLockTicks,
            double unattunedGunDamagePenalty,
            double nonGunDirectDamagePenalty
    ) {
        public static Params defaults() {
            return new Params(
                    normalizeBlacklist(GunWitchsReceiverConfig.DEFAULT_BLACKLIST),
                    0.55D, 0.15D, 0.35D, 0.25D,
                    24, 1.20D, 0.90D, 0.35D, 1.45D, 30.0D,
                    4, 6, 7, 0.06D, 10, 0.35D,
                    14, 3, 0.16D, 7.0D, 0.50D,
                    2, 6, 60, 2.00D, 0.60D,
                    7.0D, 2.40D,
                    true, 7.0D, 0.55D, 46.0D, 18.0D,
                    60.0D, 0.40D, 0.06D, 0.25D, 60,
                    0.40D, 0.50D
            );
        }

        public static Params fromConfig() {
            try {
                if (!GunWitchsReceiverConfig.SPEC.isLoaded()) {
                    return defaults();
                }
                return new Params(
                        normalizeBlacklist(GunWitchsReceiverConfig.FOCUS_BLACKLIST.get()),
                        GunWitchsReceiverConfig.GUN_DAMAGE_CONVERSION_RATIO.get(),
                        GunWitchsReceiverConfig.WAND_BASE_SPELL_BONUS.get(),
                        GunWitchsReceiverConfig.MATCHING_STAFF_SPELL_BONUS.get(),
                        GunWitchsReceiverConfig.MATCHING_STAFF_CONVERSION_BONUS.get(),
                        GunWitchsReceiverConfig.SNIPER_MAX_ADS_TICKS.get(),
                        GunWitchsReceiverConfig.SNIPER_BASE_SPELL_MULTIPLIER.get(),
                        GunWitchsReceiverConfig.SNIPER_MAX_ADS_BONUS.get(),
                        GunWitchsReceiverConfig.SNIPER_ADS_HEADSHOT_BONUS.get(),
                        GunWitchsReceiverConfig.SNIPER_HEADSHOT_CRITICAL_MULT.get(),
                        GunWitchsReceiverConfig.SNIPER_HEADSHOT_HEAT_VENT.get(),
                        GunWitchsReceiverConfig.RIFLE_HITS_PER_SPELL.get(),
                        GunWitchsReceiverConfig.SMG_MG_HITS_PER_SPELL.get(),
                        GunWitchsReceiverConfig.RAPID_SPELL_MIN_COOLDOWN_TICKS.get(),
                        GunWitchsReceiverConfig.RAPID_MARK_VULN_PER_STACK.get(),
                        GunWitchsReceiverConfig.RAPID_MARK_MAX_STACKS.get(),
                        GunWitchsReceiverConfig.RAPID_ADAPTATION_BREAKER_RATIO.get(),
                        GunWitchsReceiverConfig.SHOTGUN_COOLDOWN_TICKS.get(),
                        GunWitchsReceiverConfig.SHOTGUN_FAN_PROJECTILE_COUNT.get(),
                        GunWitchsReceiverConfig.SHOTGUN_SPELL_BONUS_PER_PELLET.get(),
                        GunWitchsReceiverConfig.SHOTGUN_CLOSE_RANGE_BLOCKS.get(),
                        GunWitchsReceiverConfig.SHOTGUN_CLOSE_ARMOR_PENETRATION.get(),
                        GunWitchsReceiverConfig.PISTOL_HITS_PER_SPELL.get(),
                        GunWitchsReceiverConfig.PISTOL_MIN_COOLDOWN_TICKS.get(),
                        GunWitchsReceiverConfig.PISTOL_QUICKDRAW_COOLDOWN_TICKS.get(),
                        GunWitchsReceiverConfig.PISTOL_QUICKDRAW_SPELL_MULTIPLIER.get(),
                        GunWitchsReceiverConfig.PISTOL_FOLLOWUP_BULLET_BONUS.get(),
                        GunWitchsReceiverConfig.RPG_PULL_RADIUS_BLOCKS.get(),
                        GunWitchsReceiverConfig.RPG_SPELL_MULTIPLIER.get(),
                        GunWitchsReceiverConfig.BLOCK_DIRECT_WAND_CAST.get(),
                        GunWitchsReceiverConfig.BASE_HEAT_PER_CAST.get(),
                        GunWitchsReceiverConfig.SPELL_WEIGHT_HEAT_SCALE.get(),
                        GunWitchsReceiverConfig.MAX_HEAT_PER_SINGLE_CAST.get(),
                        GunWitchsReceiverConfig.HEAT_COOL_PER_SECOND.get(),
                        GunWitchsReceiverConfig.REDLINE_HEAT_THRESHOLD.get(),
                        GunWitchsReceiverConfig.REDLINE_MAX_DAMAGE_BONUS.get(),
                        GunWitchsReceiverConfig.REDLINE_MAX_HP_BURN_RATIO.get(),
                        GunWitchsReceiverConfig.MELTDOWN_MAX_HP_BURN_RATIO.get(),
                        GunWitchsReceiverConfig.MELTDOWN_LOCK_TICKS.get(),
                        GunWitchsReceiverConfig.UNATTUNED_GUN_DAMAGE_PENALTY.get(),
                        GunWitchsReceiverConfig.NON_GUN_DIRECT_DAMAGE_PENALTY.get()
                );
            } catch (Exception ignored) {
                return defaults();
            }
        }

        public static Set<String> normalizeBlacklist(List<? extends String> rawList) {
            Set<String> set = new HashSet<>();
            if (rawList != null) {
                for (String s : rawList) {
                    if (s != null && !s.isBlank()) {
                        set.add(s.trim().toLowerCase(Locale.ROOT));
                    }
                }
            }
            return Set.copyOf(set);
        }
    }

    /**
     * 【越冷增压】单次法术底火与膛温推进结算结果
     */
    public record BreechCastOutcome(
            boolean canCast,
            int soulsToDeduct,
            float maxHpRatioToBurn,
            double redlineDamageMultiplier,
            boolean enteredRedline,
            boolean triggeredMeltdown
    ) {
    }

    public record RapidHitOutcome(
            boolean triggerSpellAndDetonate,
            int currentMarkStacks,
            double markVulnerabilityMultiplier,
            double accumulatedBulletDamage
    ) {
    }

    public record PistolHitOutcome(
            boolean triggerSpell,
            boolean usedQuickdrawDeadeye,
            double spellMultiplier
    ) {
    }

    private record RiflingMarkEntry(int stacks, long expireGameTime) {
    }

    private static final Map<UUID, RiflingMarkEntry> ENTITY_RIFLING_MARKS = new ConcurrentHashMap<>();

    public static final class PlayerInstance {
        // 越冷增压 · 膛温系统（0 ~ 100）
        private double breechHeat;
        private int heatCoolGraceTicks;
        private int meltdownRemainingTicks;

        // 玩家真身光束维持 & 延迟子实体融咒窗口
        private int gunBeamChannelTicks;
        private int infusionWindowTicks;
        private float windowMultiplier = 1.0F;
        private float windowFlatBonus;
        private float windowArmorPen;

        // 1. 狙击平滑充能
        private int sniperAdsTicks;
        private int sniperMaxAdsTicks = 24;

        // 2. 全自动蚀魔弹痕与累计枪伤
        private int rapidHitCounter;
        private double rapidAccumulatedGunDamage;
        private int rapidIdleDecayTicks;
        private int rapidSpellCooldownTicks;
        private int lastTargetMarkStacks;
        private int adaptationParity;

        // 3. 霰弹冷却
        private int shotgunCooldownTicks;

        // 4. 手枪快拔死眼 & 双响回环
        private int pistolHitCounter;
        private int pistolCooldownTicks;
        private int pistolQuickdrawReadyTicks;
        private int pistolQuickdrawCooldownTicks;
        private int pistolFollowupBuffTicks;

        private String lastGunKey = "";
        private ReceiverGunCategory lastCategory;
        private long nextShotSeq = 1L;

        // ---------- 膛温与熔毁 ----------

        public double breechHeat() {
            return breechHeat;
        }

        public float breechHeatRatio() {
            return Mth.clamp((float) (breechHeat / 100.0D), 0.0F, 1.0F);
        }

        public boolean isInRedline(Params params) {
            return breechHeat >= params.redlineHeatThreshold();
        }

        public double currentRedlineDamageMultiplier(Params params) {
            double threshold = Mth.clamp(params.redlineHeatThreshold(), 25.0D, 95.0D);
            if (breechHeat < threshold) {
                return 1.0D;
            }
            double progress = Mth.clamp((breechHeat - threshold) / Math.max(1.0D, 100.0D - threshold), 0.0D, 1.0D);
            return 1.0D + progress * Math.max(0.0D, params.redlineMaxDamageBonus());
        }

        public void ventHeat(double amount) {
            if (amount > 0.0D) {
                this.breechHeat = Math.max(0.0D, this.breechHeat - amount);
            }
        }

        public int meltdownRemainingTicks() {
            return meltdownRemainingTicks;
        }

        public boolean isMeltdownLocked() {
            return meltdownRemainingTicks > 0;
        }

        public void triggerMeltdown(int lockTicks) {
            this.breechHeat = 35.0D;
            this.meltdownRemainingTicks = Math.max(this.meltdownRemainingTicks, Math.max(10, lockTicks));
            this.gunBeamChannelTicks = 0;
        }

        /**
         * 结算单次副手法术触发的灵魂消耗、膛温暴涨、红温燃血与满温炸膛融毁
         */
        public BreechCastOutcome evaluateAndAdvanceBreechCast(int rawSoulCost,
                                                              int rawCastDuration,
                                                              int rawSpellCooldown,
                                                              boolean matchingStaff,
                                                              boolean zeroHeatFreeCast,
                                                              boolean isCreative,
                                                              boolean hasEnoughSouls,
                                                              Params params) {
            if (isMeltdownLocked()) {
                return new BreechCastOutcome(false, 0, 0.0F, 1.0D, false, false);
            }
            if (isCreative) {
                double mult = currentRedlineDamageMultiplier(params);
                return new BreechCastOutcome(true, 0, 0.0F, mult, false, false);
            }

            boolean alreadyRedline = isInRedline(params);
            double redlineMult = currentRedlineDamageMultiplier(params);
            double heatGain = zeroHeatFreeCast
                    ? 0.0D
                    : computeSpellHeatGain(rawCastDuration, rawSpellCooldown, matchingStaff, params);

            double newHeat = this.breechHeat + heatGain;
            if (!zeroHeatFreeCast && newHeat >= 100.0D) {
                triggerMeltdown(params.meltdownLockTicks());
                return new BreechCastOutcome(false, 0,
                        (float) Math.max(0.05D, params.meltdownMaxHpBurnRatio()),
                        1.0D, true, true);
            }

            this.breechHeat = Mth.clamp(newHeat, 0.0D, 99.9D);
            this.heatCoolGraceTicks = 12;

            // 红温高压区灵魂消耗指数级攀升，让 80 万魂匣也能感受到高压泄能！
            double soulScale = alreadyRedline
                    ? (1.0D + Math.pow(breechHeat / 100.0D, 2.0D) * 12.0D)
                    : 1.0D;
            int souls = Math.max(4, (int) Math.round(Math.max(4, rawSoulCost) * soulScale));

            float hpBurnRatio = 0.0F;
            if (alreadyRedline && !zeroHeatFreeCast) {
                hpBurnRatio += (float) Math.max(0.0D, params.redlineMaxHpBurnRatio());
            }
            if (!hasEnoughSouls) {
                // 灵魂枯竭强行扣扳机：额外透支 8% 最大生命值！
                hpBurnRatio += 0.08F;
                souls = 0;
            }

            return new BreechCastOutcome(true, souls, hpBurnRatio, redlineMult, isInRedline(params), false);
        }

        // ---------- 玩家真身光束维持 & 融咒窗口 ----------

        public void extendGunBeamChannel(int ticks) {
            this.gunBeamChannelTicks = Math.max(this.gunBeamChannelTicks, ticks);
        }

        public boolean isGunBeamChannelActive() {
            return gunBeamChannelTicks > 0 && meltdownRemainingTicks <= 0;
        }

        public void recordInfusionWindow(float multiplier, float flatBonus, float armorPen, int durationTicks) {
            this.infusionWindowTicks = Math.max(this.infusionWindowTicks, durationTicks);
            this.windowMultiplier = multiplier;
            this.windowFlatBonus = flatBonus;
            this.windowArmorPen = armorPen;
        }

        public boolean hasActiveInfusionWindow() {
            return infusionWindowTicks > 0;
        }

        public float windowMultiplier() {
            return windowMultiplier;
        }

        public float windowFlatBonus() {
            return windowFlatBonus;
        }

        public float windowArmorPen() {
            return windowArmorPen;
        }

        // ---------- 1. 狙击枪 ----------

        public boolean tickSniperAds(boolean holdingSniperWithFocus, boolean isAiming, int maxAdsTicks) {
            this.sniperMaxAdsTicks = Math.max(6, maxAdsTicks);
            if (!holdingSniperWithFocus) {
                this.sniperAdsTicks = 0;
                return false;
            }
            boolean wasFull = this.sniperAdsTicks >= this.sniperMaxAdsTicks;
            if (isAiming) {
                if (this.sniperAdsTicks < this.sniperMaxAdsTicks) {
                    this.sniperAdsTicks++;
                }
                return !wasFull && this.sniperAdsTicks >= this.sniperMaxAdsTicks;
            } else if (this.sniperAdsTicks > 0) {
                this.sniperAdsTicks = Math.max(0, this.sniperAdsTicks - 2);
            }
            return false;
        }

        public float sniperAdsRatio() {
            if (sniperMaxAdsTicks <= 0) {
                return 0.0F;
            }
            return Mth.clamp((float) sniperAdsTicks / sniperMaxAdsTicks, 0.0F, 1.0F);
        }

        public float consumeSniperAdsRatio() {
            float ratio = sniperAdsRatio();
            this.sniperAdsTicks = 0;
            return ratio;
        }

        public void refundSniperAdsHalf() {
            this.sniperAdsTicks = Math.max(this.sniperAdsTicks, Math.max(1, this.sniperMaxAdsTicks / 2));
        }

        // ---------- 2. 步枪 / 冲锋枪 / 机枪 ----------

        public RapidHitOutcome onRapidFireHit(UUID targetUuid,
                                              boolean isHeadshot,
                                              double bulletDamage,
                                              long gameTime,
                                              ReceiverGunCategory category,
                                              Params params) {
            int add = isHeadshot ? 2 : 1;
            int stacks = applyRiflingMark(targetUuid, add, gameTime, params);
            this.lastTargetMarkStacks = stacks;
            this.rapidIdleDecayTicks = 60;
            this.rapidHitCounter += add;
            this.rapidAccumulatedGunDamage += Math.max(0.0D, bulletDamage);

            int threshold = category == ReceiverGunCategory.RIFLE
                    ? Math.max(1, params.rifleHitsPerSpell())
                    : Math.max(1, params.smgMgHitsPerSpell());
            double vulnMult = 1.0D + stacks * Math.max(0.0D, params.rapidMarkVulnPerStack());

            if (this.rapidHitCounter >= threshold && this.rapidSpellCooldownTicks <= 0) {
                double accDmg = this.rapidAccumulatedGunDamage;
                this.rapidHitCounter = 0;
                this.rapidAccumulatedGunDamage = 0.0D;
                this.rapidSpellCooldownTicks = Math.max(2, params.rapidSpellMinCooldownTicks());
                return new RapidHitOutcome(true, stacks, vulnMult, accDmg);
            }
            return new RapidHitOutcome(false, stacks, vulnMult, 0.0D);
        }

        public int nextAdaptationParity() {
            adaptationParity = (adaptationParity + 1) & 3;
            return adaptationParity;
        }

        public int rapidHitCounter() {
            return rapidHitCounter;
        }

        public int lastTargetMarkStacks() {
            return lastTargetMarkStacks;
        }

        // ---------- 3. 霰弹枪 ----------

        public boolean isShotgunReady() {
            return shotgunCooldownTicks <= 0;
        }

        public int shotgunCooldownTicks() {
            return shotgunCooldownTicks;
        }

        public void startShotgunCooldown(int ticks) {
            this.shotgunCooldownTicks = Math.max(4, ticks);
        }

        // ---------- 4. 手枪 / 左轮 ----------

        public void onWeaponChecked(String gunKey, ReceiverGunCategory category, Params params) {
            if (!gunKey.equals(this.lastGunKey)) {
                boolean switchedFromOther = !this.lastGunKey.isEmpty();
                this.lastGunKey = gunKey;
                this.lastCategory = category;
                this.sniperAdsTicks = 0;
                if (category == ReceiverGunCategory.PISTOL && switchedFromOther && this.pistolQuickdrawCooldownTicks <= 0) {
                    this.pistolQuickdrawReadyTicks = 50;
                }
            }
        }

        public boolean isPistolQuickdrawReady() {
            return pistolQuickdrawReadyTicks > 0;
        }

        public boolean hasPistolFollowupBuff() {
            return pistolFollowupBuffTicks > 0;
        }

        public boolean consumePistolFollowupBuff() {
            if (pistolFollowupBuffTicks > 0) {
                pistolFollowupBuffTicks = 0;
                return true;
            }
            return false;
        }

        public void armPistolFollowupBuff() {
            this.pistolFollowupBuffTicks = 45;
        }

        public PistolHitOutcome onPistolHit(boolean isHeadshot, Params params) {
            if (this.pistolQuickdrawReadyTicks > 0) {
                this.pistolQuickdrawReadyTicks = 0;
                this.pistolQuickdrawCooldownTicks = Math.max(20, params.pistolQuickdrawCooldownTicks());
                this.pistolHitCounter = 0;
                this.pistolCooldownTicks = Math.max(2, params.pistolMinCooldownTicks());
                armPistolFollowupBuff();
                return new PistolHitOutcome(true, true, Math.max(1.0D, params.pistolQuickdrawSpellMultiplier()));
            }
            int threshold = Math.max(1, params.pistolHitsPerSpell());
            int add = isHeadshot ? threshold : 1;
            this.pistolHitCounter += add;
            if (this.pistolHitCounter >= threshold && this.pistolCooldownTicks <= 0) {
                this.pistolHitCounter = 0;
                this.pistolCooldownTicks = Math.max(2, params.pistolMinCooldownTicks());
                armPistolFollowupBuff();
                return new PistolHitOutcome(true, false, isHeadshot ? 1.30D : 1.0D);
            }
            return new PistolHitOutcome(false, false, 1.0D);
        }

        public int pistolHitCounter() {
            return pistolHitCounter;
        }

        public long nextShotId() {
            return nextShotSeq++;
        }

        /**
         * 每服务端 tick 递减计时器并执行自然散热
         */
        public void tickTimers(Params params) {
            if (meltdownRemainingTicks > 0) {
                meltdownRemainingTicks--;
            }
            if (gunBeamChannelTicks > 0) {
                gunBeamChannelTicks--;
            }
            if (infusionWindowTicks > 0) {
                infusionWindowTicks--;
            }
            if (shotgunCooldownTicks > 0) {
                shotgunCooldownTicks--;
            }
            if (rapidSpellCooldownTicks > 0) {
                rapidSpellCooldownTicks--;
            }
            if (pistolCooldownTicks > 0) {
                pistolCooldownTicks--;
            }
            if (pistolQuickdrawReadyTicks > 0) {
                pistolQuickdrawReadyTicks--;
            }
            if (pistolQuickdrawCooldownTicks > 0) {
                pistolQuickdrawCooldownTicks--;
            }
            if (pistolFollowupBuffTicks > 0) {
                pistolFollowupBuffTicks--;
            }
            if (rapidHitCounter > 0 || lastTargetMarkStacks > 0) {
                if (rapidIdleDecayTicks > 0) {
                    rapidIdleDecayTicks--;
                } else {
                    rapidHitCounter = 0;
                    rapidAccumulatedGunDamage = 0.0D;
                    lastTargetMarkStacks = 0;
                }
            }

            if (breechHeat > 0.0D) {
                double coolPerTick = Math.max(1.0D, params.heatCoolPerSecond()) / 20.0D;
                if (heatCoolGraceTicks > 0) {
                    heatCoolGraceTicks--;
                    breechHeat = Math.max(0.0D, breechHeat - coolPerTick * 0.22D);
                } else {
                    breechHeat = Math.max(0.0D, breechHeat - coolPerTick);
                }
            }
        }

        public void reset() {
            breechHeat = 0.0D;
            heatCoolGraceTicks = 0;
            meltdownRemainingTicks = 0;
            gunBeamChannelTicks = 0;
            infusionWindowTicks = 0;
            windowMultiplier = 1.0F;
            windowFlatBonus = 0.0F;
            windowArmorPen = 0.0F;
            sniperAdsTicks = 0;
            rapidHitCounter = 0;
            rapidAccumulatedGunDamage = 0.0D;
            rapidIdleDecayTicks = 0;
            rapidSpellCooldownTicks = 0;
            lastTargetMarkStacks = 0;
            shotgunCooldownTicks = 0;
            pistolHitCounter = 0;
            pistolCooldownTicks = 0;
            pistolQuickdrawReadyTicks = 0;
            pistolQuickdrawCooldownTicks = 0;
            pistolFollowupBuffTicks = 0;
            lastGunKey = "";
            lastCategory = null;
        }
    }

    private static final Map<UUID, PlayerInstance> INSTANCES = new ConcurrentHashMap<>();
    private static final Set<UUID> PENDING_REFRESH = ConcurrentHashMap.newKeySet();

    private GunWitchsReceiverState() {
    }

    public static PlayerInstance getOrCreate(UUID playerId) {
        return INSTANCES.computeIfAbsent(playerId, k -> new PlayerInstance());
    }

    public static PlayerInstance getIfPresent(UUID playerId) {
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

    public static int applyRiflingMark(UUID entityUuid, int addStacks, long gameTime, Params params) {
        if (entityUuid == null) {
            return addStacks;
        }
        if (ENTITY_RIFLING_MARKS.size() > 512) {
            ENTITY_RIFLING_MARKS.entrySet().removeIf(e -> e.getValue().expireGameTime() < gameTime);
        }
        RiflingMarkEntry prev = ENTITY_RIFLING_MARKS.get(entityUuid);
        int base = (prev != null && prev.expireGameTime() >= gameTime) ? prev.stacks() : 0;
        int next = Math.min(Math.max(1, params.rapidMarkMaxStacks()), base + Math.max(1, addStacks));
        ENTITY_RIFLING_MARKS.put(entityUuid, new RiflingMarkEntry(next, gameTime + 100L));
        return next;
    }

    public static int getRiflingMarkStacks(UUID entityUuid, long gameTime) {
        if (entityUuid == null) {
            return 0;
        }
        RiflingMarkEntry e = ENTITY_RIFLING_MARKS.get(entityUuid);
        return (e != null && e.expireGameTime() >= gameTime) ? e.stacks() : 0;
    }

    public static boolean isFocusAllowed(String focusItemId, boolean isSummonSpell, Set<String> blacklist) {
        if (isSummonSpell || focusItemId == null || focusItemId.isBlank()) {
            return false;
        }
        return blacklist == null || !blacklist.contains(focusItemId.trim().toLowerCase(Locale.ROOT));
    }

    /**
     * 按聚晶原本的读条时间与法术冷却时间计算单次越冷增压膛温（轻法术低热可连发，终极聚晶高热需控温！）
     */
    public static double computeSpellHeatGain(int rawCastDuration,
                                              int rawSpellCooldown,
                                              boolean matchingStaff,
                                              Params params) {
        // 持续类聚晶 defaultCastDuration 为 72000，封顶按 40 tick 折算单脉冲载荷
        int clampedDur = Mth.clamp(rawCastDuration, 0, 100);
        if (rawCastDuration >= 1000) {
            clampedDur = 16;
        }
        int clampedCd = Mth.clamp(rawSpellCooldown, 0, 600);
        double weighted = (clampedDur * 0.35D + clampedCd * 0.20D) * Math.max(0.0D, params.spellWeightHeatScale());
        double total = Math.max(1.0D, params.baseHeatPerCast()) + weighted;
        if (matchingStaff) {
            total *= 0.80D;
        }
        return Mth.clamp(total, Math.max(1.0D, params.baseHeatPerCast() * 0.8D), Math.max(10.0D, params.maxHeatPerSingleCast()));
    }

    public static double computeOffhandCarrierMultiplier(boolean holdingWand,
                                                         boolean matchingSchoolStaff,
                                                         Params params) {
        if (!holdingWand) {
            return 1.0D;
        }
        if (matchingSchoolStaff) {
            return 1.0D + Math.max(params.wandBaseSpellBonus(), params.matchingStaffSpellBonus());
        }
        return 1.0D + Math.max(0.0D, params.wandBaseSpellBonus());
    }

    public static float computeFusedGunBonusDamage(double triggerGunDamage,
                                                   boolean matchingSchoolStaff,
                                                   double extraScale,
                                                   Params params) {
        if (triggerGunDamage <= 0.0D) {
            return 0.0F;
        }
        double ratio = Math.max(0.0D, params.gunDamageConversionRatio())
                + (matchingSchoolStaff ? Math.max(0.0D, params.matchingStaffConversionBonus()) : 0.0D);
        return (float) Math.max(0.0D, triggerGunDamage * ratio * Math.max(0.0D, extraScale));
    }

    public static double computeSniperSpellMultiplier(float adsRatio, Params params) {
        return Math.max(0.5D, params.sniperBaseSpellMultiplier())
                + Mth.clamp(adsRatio, 0.0F, 1.0F) * Math.max(0.0D, params.sniperMaxAdsBonus());
    }

    public static float applyArmorPenetrationToPreArmorDamage(float rawDamage,
                                                              float armor,
                                                              float toughness,
                                                              double penRatio) {
        double p = Mth.clamp(penRatio, 0.0D, 0.90D);
        if (rawDamage <= 0.0F || p <= 1.0E-4D || armor <= 0.0F) {
            return rawDamage;
        }
        float targetPost = CombatRules.getDamageAfterAbsorb(
                rawDamage, (float) (armor * (1.0D - p)), (float) (toughness * (1.0D - p)));
        float low = rawDamage;
        float high = Math.max(rawDamage * 1.25F, targetPost * 5.0F + 2.0F);
        while (CombatRules.getDamageAfterAbsorb(high, armor, toughness) < targetPost && high < rawDamage * 20.0F) {
            high *= 2.0F;
        }
        for (int i = 0; i < 16; i++) {
            float mid = (low + high) * 0.5F;
            if (CombatRules.getDamageAfterAbsorb(mid, armor, toughness) < targetPost) {
                low = mid;
            } else {
                high = mid;
            }
        }
        return high;
    }

    private static Component tooltipPercent(double ratio, ChatFormatting color) {
        double v = ratio * 100.0D;
        String text = Math.abs(v - Math.rint(v)) < 1.0E-4D
                ? String.format(Locale.ROOT, "%.0f%%", v)
                : String.format(Locale.ROOT, "%.1f%%", v);
        return Component.literal(text).withStyle(color);
    }

    private static Component tooltipNumber(double value, ChatFormatting color) {
        String text = Math.abs(value - Math.rint(value)) < 1.0E-4D
                ? String.format(Locale.ROOT, "%.0f", value)
                : String.format(Locale.ROOT, "%.1f", value);
        return Component.literal(text).withStyle(color);
    }

    /**
     * 构建 Shift 展开后的详细物品提示（所有动态数字均显式返回带颜色的 Component，防止 § 代码在 %s 分段后丢失着色）
     */
    public static void appendDetailedTooltip(List<Component> tooltip, Params params) {
        double sniperBase = params.sniperBaseSpellMultiplier();
        double sniperMax = sniperBase + params.sniperMaxAdsBonus();

        tooltip.add(Component.translatable("tooltip.goose_curios.receiver.ability.1"));
        tooltip.add(Component.translatable("tooltip.goose_curios.receiver.ability.1.detail1"));
        tooltip.add(Component.translatable("tooltip.goose_curios.receiver.ability.1.detail2",
                tooltipPercent(params.gunDamageConversionRatio(), ChatFormatting.GOLD),
                tooltipPercent(params.matchingStaffConversionBonus(), ChatFormatting.GOLD)));
        tooltip.add(Component.translatable("tooltip.goose_curios.receiver.ability.1.detail3",
                tooltipPercent(params.wandBaseSpellBonus(), ChatFormatting.GOLD),
                tooltipPercent(params.matchingStaffSpellBonus(), ChatFormatting.GOLD)));
        tooltip.add(Component.empty());

        tooltip.add(Component.translatable("tooltip.goose_curios.receiver.ability.2"));
        tooltip.add(Component.translatable("tooltip.goose_curios.receiver.ability.2.sniper",
                tooltipPercent(sniperBase, ChatFormatting.GOLD),
                tooltipPercent(sniperMax, ChatFormatting.GOLD),
                tooltipPercent(params.sniperHeadshotHeatVent() / 100.0D, ChatFormatting.GOLD)));
        tooltip.add(Component.translatable("tooltip.goose_curios.receiver.ability.2.rapid",
                tooltipPercent(params.rapidMarkVulnPerStack(), ChatFormatting.GOLD),
                ComponentUtils.gold(params.rifleHitsPerSpell()),
                ComponentUtils.gold(params.smgMgHitsPerSpell())));
        tooltip.add(Component.translatable("tooltip.goose_curios.receiver.ability.2.shotgun",
                ComponentUtils.gold(params.shotgunFanProjectileCount()),
                tooltipPercent(params.shotgunSpellBonusPerPellet(), ChatFormatting.GOLD),
                tooltipPercent(params.shotgunCloseArmorPenetration(), ChatFormatting.GOLD)));
        tooltip.add(Component.translatable("tooltip.goose_curios.receiver.ability.2.pistol",
                tooltipPercent(params.pistolQuickdrawSpellMultiplier(), ChatFormatting.GOLD),
                ComponentUtils.gold(params.pistolHitsPerSpell()),
                tooltipPercent(params.pistolFollowupBulletBonus(), ChatFormatting.GOLD)));
        tooltip.add(Component.translatable("tooltip.goose_curios.receiver.ability.2.rpg",
                tooltipNumber(params.rpgPullRadiusBlocks(), ChatFormatting.GOLD),
                tooltipPercent(params.rpgSpellMultiplier(), ChatFormatting.GOLD)));
        tooltip.add(Component.empty());

        tooltip.add(Component.translatable("tooltip.goose_curios.receiver.ability.3"));
        tooltip.add(Component.translatable("tooltip.goose_curios.receiver.ability.3.detail1"));
        tooltip.add(Component.translatable("tooltip.goose_curios.receiver.ability.3.detail2",
                tooltipPercent(params.redlineHeatThreshold() / 100.0D, ChatFormatting.GOLD),
                tooltipPercent(params.redlineMaxDamageBonus(), ChatFormatting.GREEN),
                tooltipPercent(params.redlineMaxHpBurnRatio(), ChatFormatting.RED)));
        tooltip.add(Component.translatable("tooltip.goose_curios.receiver.ability.3.detail3",
                tooltipPercent(params.meltdownMaxHpBurnRatio(), ChatFormatting.RED),
                tooltipNumber(params.meltdownLockTicks() / 20.0D, ChatFormatting.GOLD)));
        tooltip.add(Component.translatable("tooltip.goose_curios.receiver.ability.3.detail4",
                tooltipPercent(params.unattunedGunDamagePenalty(), ChatFormatting.RED),
                tooltipPercent(params.nonGunDirectDamagePenalty(), ChatFormatting.RED)));
    }
}
