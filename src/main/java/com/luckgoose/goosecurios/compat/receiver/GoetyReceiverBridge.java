package com.luckgoose.goosecurios.compat.receiver;

import com.Polarice3.Goety.api.items.magic.IFocus;
import com.Polarice3.Goety.api.items.magic.IWand;
import com.Polarice3.Goety.api.magic.IBlockSpell;
import com.Polarice3.Goety.api.magic.IBreathingSpell;
import com.Polarice3.Goety.api.magic.IChargingSpell;
import com.Polarice3.Goety.api.magic.ISpell;
import com.Polarice3.Goety.api.magic.ISummonSpell;
import com.Polarice3.Goety.api.magic.ITouchSpell;
import com.Polarice3.Goety.api.magic.SpellType;
import com.Polarice3.Goety.common.magic.SpellStat;
import com.Polarice3.Goety.utils.SEHelper;
import com.Polarice3.Goety.utils.WandUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 诡厄巫法（含 Goety-Cataclysm / Goety-Revelation）100% 玩家真身施法桥接层：
 * <ul>
 *   <li>严禁隐形盔甲架代施法：全程以 ServerPlayer 真身释放，100% 激活法袍、龙戒、启示录光环及勇3专属魔杖加成</li>
 *   <li>智能形态路由：投射/光束/吐息/雷电直接自玩家枪口高速射出，天降/领域锁定受击目标，霰弹投射物支持 3 发扇面齐射</li>
 *   <li>投射物微追导引：枪口射出的慢速法术弹体自动提速并平滑导引锁定受击怪，高速 Boss 绝不空大</li>
 * </ul>
 */
public final class GoetyReceiverBridge {

    private static final Set<String> EXTRA_SUMMON_OR_MINION_CLASS_NAMES = Set.of(
            "IllusionSpell",
            "CallSpell",
            "RecallSpell",
            "CommandSpell",
            "TroopSpell"
    );

    /**
     * 以施法者自身坐标为中心原地爆发的范围新星/地裂类法术关键词（仅在远距离 >8 格触发时瞬时借位并无条件还原）
     */
    private static final List<String> SELF_CENTERED_NOVA_KEYWORDS = List.of(
            "shockwave",
            "nova",
            "whirlwind",
            "cyclone",
            "monsoon",
            "quake",
            "pulverize",
            "eruption",
            "icespell",
            "roar",
            "sandstorm"
    );

    /**
     * 适合霰弹枪水平扇形齐射的单体投射物法术关键词
     */
    private static final List<String> PROJECTILE_FAN_KEYWORDS = List.of(
            "bolt",
            "spike",
            "spear",
            "ball",
            "skull",
            "arrow",
            "sword",
            "dagger",
            "dart",
            "orb",
            "bomb",
            "missile",
            "slash",
            "wave",
            "shard"
    );

    private record TrackedHomingProjectile(UUID projectileUuid, UUID targetUuid, long expireGameTime) {
    }

    private static final List<TrackedHomingProjectile> HOMING_PROJECTILES = new CopyOnWriteArrayList<>();

    public record ResolvedOffhandFocus(
            ItemStack castingWandStack,
            ItemStack rawFocusStack,
            String focusItemId,
            ISpell spell,
            SpellType spellType,
            String schoolKey,
            boolean holdingWand,
            boolean matchingSchoolStaff,
            boolean isContinuous,
            int rawSoulCost,
            int rawCastDuration,
            int rawSpellCooldown,
            int spellColorRgb
    ) {
    }

    private GoetyReceiverBridge() {
    }

    public static boolean isLoaded() {
        ModList list = ModList.get();
        return list != null && list.isLoaded("goety");
    }

    public static boolean isWandOrFocusItem(ItemStack stack) {
        if (!isLoaded() || stack == null || stack.isEmpty()) {
            return false;
        }
        Item item = stack.getItem();
        return item instanceof IWand || item instanceof IFocus;
    }

    /**
     * 严格只识别玩家副手（Offhand）持有的非召唤聚晶或嵌有聚晶的诡厄魔杖/法杖
     */
    @Nullable
    public static ResolvedOffhandFocus resolveStrictOffhand(LivingEntity player, GunWitchsReceiverState.Params params) {
        if (!isLoaded() || player == null) {
            return null;
        }
        ItemStack offhand = player.getOffhandItem();
        if (offhand.isEmpty()) {
            return null;
        }

        ItemStack focusStack;
        ItemStack castingWand;
        ISpell spell;
        boolean holdingWand;
        boolean matchingStaff = false;

        if (offhand.getItem() instanceof IWand wand) {
            focusStack = IWand.getFocus(offhand);
            spell = wand.getSpell(offhand);
            if (focusStack.isEmpty() || spell == null) {
                return null;
            }
            castingWand = offhand.copy();
            holdingWand = true;
            SpellType wandType = wand.getSpellType();
            SpellType spellType = spell.getSpellType();
            matchingStaff = wandType != null && wandType != SpellType.NONE && wandType == spellType;
        } else if (offhand.getItem() instanceof IFocus focus) {
            focusStack = offhand.copy();
            spell = focus.getSpell();
            if (spell == null) {
                return null;
            }
            castingWand = wrapBareFocusInNeutralWand(focusStack);
            if (castingWand.isEmpty()) {
                return null;
            }
            holdingWand = false;
        } else {
            return null;
        }

        ResourceLocation key = BuiltInRegistries.ITEM.getKey(focusStack.getItem());
        String focusId = key != null ? key.toString() : "";
        if (!GunWitchsReceiverState.isFocusAllowed(focusId, isSummonOrMinionControlSpell(spell), params.focusBlacklist())) {
            return null;
        }

        SpellType sType = spell.getSpellType() != null ? spell.getSpellType() : SpellType.NONE;
        String schoolKey = sType.name().toLowerCase(Locale.ROOT);
        boolean continuous = spell instanceof IChargingSpell;
        int rawCost = Math.max(2, spell.soulCost(player, castingWand));
        int rawCastDur = Math.max(0, spell.defaultCastDuration());
        int rawCd = Math.max(0, spell.defaultSpellCooldown());
        int color = colorForSpellType(sType);

        return new ResolvedOffhandFocus(
                castingWand,
                focusStack,
                focusId,
                spell,
                sType,
                schoolKey,
                holdingWand,
                matchingStaff,
                continuous,
                rawCost,
                rawCastDur,
                rawCd,
                color
        );
    }

    private static ItemStack wrapBareFocusInNeutralWand(ItemStack focusStack) {
        try {
            ItemStack wand = new ItemStack(com.Polarice3.Goety.common.items.ModItems.DARK_WAND.get());
            IItemHandler handler = IWand.getItemHandler(wand);
            handler.insertItem(0, focusStack.copyWithCount(1), false);
            if (wand.getItem() instanceof IWand iw) {
                CompoundTag share = iw.getShareTag(wand);
                if (share != null) {
                    wand.setTag(share);
                }
            }
            return wand;
        } catch (Throwable t) {
            return ItemStack.EMPTY;
        }
    }

    public static boolean isSummonOrMinionControlSpell(ISpell spell) {
        if (spell == null || spell instanceof ISummonSpell) {
            return true;
        }
        String name = spell.getClass().getSimpleName();
        return EXTRA_SUMMON_OR_MINION_CLASS_NAMES.contains(name)
                || name.toLowerCase(Locale.ROOT).contains("summon")
                || name.toLowerCase(Locale.ROOT).contains("servant");
    }

    public static boolean isProjectileFanCandidate(ISpell spell) {
        if (spell == null || spell instanceof IChargingSpell || spell instanceof ITouchSpell || spell instanceof IBlockSpell) {
            return false;
        }
        String lower = spell.getClass().getSimpleName().toLowerCase(Locale.ROOT);
        for (String kw : PROJECTILE_FAN_KEYWORDS) {
            if (lower.contains(kw)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isSelfCenteredNovaSpell(ISpell spell) {
        String lower = spell.getClass().getSimpleName().toLowerCase(Locale.ROOT);
        for (String kw : SELF_CENTERED_NOVA_KEYWORDS) {
            if (lower.contains(kw)) {
                return true;
            }
        }
        return false;
    }

    public static int colorForSpellType(@Nullable SpellType type) {
        if (type == null) {
            return 0x4CE8D6;
        }
        return switch (type) {
            case FROST -> 0x6BE4FF;
            case STORM -> 0xFFE066;
            case VOID -> 0xB44CFF;
            case NETHER -> 0xFF6E2E;
            case ABYSS -> 0x3A88FF;
            case GEOMANCY -> 0xE09B48;
            case WILD -> 0x5CE06E;
            case WIND -> 0xDCFAFF;
            case NECROMANCY -> 0x48F0C8;
            default -> 0x62E6D8;
        };
    }

    public static boolean hasEnoughSoulEnergy(Player player, int cost) {
        if (!isLoaded() || cost <= 0 || player.isCreative()) {
            return true;
        }
        try {
            return SEHelper.getSoulsAmount(player, cost);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void deductSoulEnergy(Player player, int cost) {
        if (!isLoaded() || cost <= 0 || player.isCreative()) {
            return;
        }
        try {
            SEHelper.decreaseSouls(player, cost);
        } catch (Throwable ignored) {
        }
    }

    public static void restoreSoulEnergy(Player player, int amount) {
        if (!isLoaded() || amount <= 0) {
            return;
        }
        try {
            SEHelper.increaseSouls(player, amount);
        } catch (Throwable ignored) {
        }
    }

    /**
     * 全自动枪械子弹附带副手流派异常（蚀魔弹痕）
     */
    public static void applySchoolBulletDebuff(LivingEntity victim, SpellType type) {
        if (victim == null || !victim.isAlive() || type == null) {
            return;
        }
        switch (type) {
            case FROST -> {
                victim.setTicksFrozen(Math.min(200, victim.getTicksFrozen() + 38));
                victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 50, 0, false, false));
            }
            case NETHER -> victim.setSecondsOnFire(4);
            case STORM -> victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 14, 2, false, false));
            case VOID, ABYSS -> victim.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 60, 0, false, false));
            case NECROMANCY -> victim.addEffect(new MobEffectInstance(MobEffects.WITHER, 50, 1, false, false));
            case WILD -> victim.addEffect(new MobEffectInstance(MobEffects.POISON, 50, 1, false, false));
            default -> {
            }
        }
    }

    /**
     * 构建异源元素破甲冲击源（轮换伤害类型，专门用于正面击穿《勇者之章Ⅲ》核心的同源伤害适应词条！）
     */
    public static DamageSource createAdaptationBreakerSource(ServerLevel level, ServerPlayer shooter, int parity) {
        return switch (parity & 3) {
            case 0 -> level.damageSources().indirectMagic(shooter, shooter);
            case 1 -> level.damageSources().sonicBoom(shooter);
            case 2 -> level.damageSources().wither();
            default -> level.damageSources().freeze();
        };
    }

    public static SpellStat buildInheritedSpellStat(LivingEntity player,
                                                    ResolvedOffhandFocus resolved,
                                                    double extraRadius,
                                                    int extraPotency,
                                                    int minRange) {
        ISpell spell = resolved.spell();
        SpellStat base = spell.defaultStats();
        int basePotency = base != null ? base.getPotency() : 0;
        int baseDuration = base != null ? base.getDuration() : 0;
        int baseRange = base != null ? base.getRange() : 0;
        double baseRadius = base != null ? base.getRadius() : 0.0D;
        int baseBurning = base != null ? base.getBurning() : 0;
        float baseVelocity = base != null ? base.getVelocity() : 0.0F;
        int safeExtraPotency = Math.max(0, extraPotency);
        double safeExtraRadius = Math.max(0.0D, extraRadius);
        try {
            ItemStack focus = resolved.rawFocusStack();
            int pot = Math.max(
                    WandUtil.getLevels(com.Polarice3.Goety.common.enchantments.ModEnchantments.POTENCY.get(), player),
                    focus.getEnchantmentLevel(com.Polarice3.Goety.common.enchantments.ModEnchantments.POTENCY.get())
            );
            int dur = Math.max(
                    WandUtil.getLevels(com.Polarice3.Goety.common.enchantments.ModEnchantments.DURATION.get(), player),
                    focus.getEnchantmentLevel(com.Polarice3.Goety.common.enchantments.ModEnchantments.DURATION.get())
            );
            int rng = Math.max(
                    WandUtil.getLevels(com.Polarice3.Goety.common.enchantments.ModEnchantments.RANGE.get(), player),
                    focus.getEnchantmentLevel(com.Polarice3.Goety.common.enchantments.ModEnchantments.RANGE.get())
            );
            double rad = Math.max(
                    WandUtil.getLevels(com.Polarice3.Goety.common.enchantments.ModEnchantments.RADIUS.get(), player),
                    focus.getEnchantmentLevel(com.Polarice3.Goety.common.enchantments.ModEnchantments.RADIUS.get())
            );
            int brn = Math.max(
                    WandUtil.getLevels(com.Polarice3.Goety.common.enchantments.ModEnchantments.BURNING.get(), player),
                    focus.getEnchantmentLevel(com.Polarice3.Goety.common.enchantments.ModEnchantments.BURNING.get())
            );
            float vel = Math.max(
                    WandUtil.getLevels(com.Polarice3.Goety.common.enchantments.ModEnchantments.VELOCITY.get(), player),
                    focus.getEnchantmentLevel(com.Polarice3.Goety.common.enchantments.ModEnchantments.VELOCITY.get())
            );
            // 兼容《勇者之章Ⅲ》的 Goety 2.5.36.1（该版本 SpellStat 无 increasePotency 等方法），统一使用全版本通用的构造器与 getter
            return new SpellStat(
                    basePotency + pot + safeExtraPotency,
                    baseDuration + dur,
                    baseRange + Math.max(minRange, rng),
                    baseRadius + rad + safeExtraRadius,
                    baseBurning + brn,
                    baseVelocity + 0.45F + vel * 0.30F
            );
        } catch (Throwable ignored) {
            return new SpellStat(
                    basePotency + safeExtraPotency,
                    baseDuration,
                    baseRange + minRange,
                    baseRadius + safeExtraRadius,
                    baseBurning,
                    baseVelocity
            );
        }
    }

    /**
     * 以玩家真身执行副手法术释放（支持枪口直发、霰弹多弹扇射、真身腐化/灾厄激光维持、龙息锥喷射与远端目标锁定）
     */
    public static void executeTruePlayerSpell(ServerLevel level,
                                              ServerPlayer shooter,
                                              ResolvedOffhandFocus resolved,
                                              Vec3 impactPos,
                                              Vec3 fallbackAimDir,
                                              @Nullable LivingEntity hitEntity,
                                              @Nullable BlockPos hitBlockPos,
                                              @Nullable Direction hitFace,
                                              double baseSpellMultiplier,
                                              double redlineMultiplier,
                                              float flatBonusDamage,
                                              float armorPenetration,
                                              double extraRadiusBonus,
                                              int extraPotencyBonus,
                                              int projectileFanCount,
                                              GunWitchsReceiverState.Params params) {
        if (!isLoaded() || shooter == null || !shooter.isAlive()) {
            return;
        }

        ISpell spell = resolved.spell();
        if (spell.getClass().getSimpleName().toLowerCase(Locale.ROOT).contains("blink")) {
            executeBlinkTeleport(level, shooter, impactPos, hitFace);
            return;
        }

        double carrierMult = GunWitchsReceiverState.computeOffhandCarrierMultiplier(
                resolved.holdingWand(), resolved.matchingSchoolStaff(), params);
        float finalMult = (float) (baseSpellMultiplier * carrierMult * redlineMultiplier);

        GunWitchsReceiverState.PlayerInstance state = GunWitchsReceiverState.getOrCreate(shooter.getUUID());
        // 持续光束/吐息类每次只叠加 40% 单脉冲融咒伤，瞬发/大招叠加 100% 融咒伤
        float effectiveFlatBonus = resolved.isContinuous() ? flatBonusDamage * 0.42F : flatBonusDamage;
        // 写入 65 tick 玩家融咒窗口，确保延迟下砸的冰块、深渊激光门、闪电链 100% 吃到枪伤融咒！
        state.recordInfusionWindow(finalMult, effectiveFlatBonus, armorPenetration, 65);

        if (hitEntity != null && hitEntity.isAlive()) {
            hitEntity.invulnerableTime = 0;
        }

        double distToImpact = shooter.getEyePosition().distanceTo(impactPos);
        int dynamicRange = Math.max(48, Mth.ceil(distToImpact) + 18);
        ItemStack castingWand = resolved.castingWandStack().copy();
        SpellStat stat = buildInheritedSpellStat(shooter, resolved, extraRadiusBonus, extraPotencyBonus, dynamicRange);

        Vec3 targetCenter = hitEntity != null
                ? hitEntity.getBoundingBox().getCenter()
                : impactPos;
        Vec3 toTarget = targetCenter.subtract(shooter.getEyePosition());
        Vec3 baseAim = toTarget.lengthSqr() > 1.0E-4D
                ? toTarget.normalize()
                : (fallbackAimDir.lengthSqr() > 1.0E-4D ? fallbackAimDir.normalize() : shooter.getLookAngle());
        float[] baseYp = computeYawPitch(baseAim);

        BlockPos effBlockPos = hitBlockPos != null ? hitBlockPos : BlockPos.containing(impactPos);
        Direction effFace = hitFace != null ? hitFace : Direction.UP;
        BlockHitResult fakeBlockHit = new BlockHitResult(impactPos, effFace, effBlockPos, false);

        // 保存玩家真实姿态（仅对远距离原地新星类法术做安全瞬时借位，并在 finally 中 100% 无条件还原！）
        ItemStack prevOffhand = shooter.getOffhandItem();
        boolean swappedOffhand = !(prevOffhand.getItem() instanceof IWand);
        double origX = shooter.getX();
        double origY = shooter.getY();
        double origZ = shooter.getZ();
        AABB origBox = shooter.getBoundingBox();
        float origYRot = shooter.getYRot();
        float origXRot = shooter.getXRot();
        float origHeadRot = shooter.getYHeadRot();
        float origBodyRot = shooter.yBodyRot;

        boolean temporaryNovaBorrow = distToImpact > 8.0D && isSelfCenteredNovaSpell(spell);
        Vec3 borrowFootPos = hitEntity != null ? hitEntity.position() : impactPos;

        int actualFan = (projectileFanCount > 1 && isProjectileFanCandidate(spell))
                ? Mth.clamp(projectileFanCount, 1, 5)
                : 1;
        UUID homingId = (hitEntity != null && hitEntity.isAlive()) ? hitEntity.getUUID() : null;

        GunWitchsReceiverEventHandler.pushSpellExecutionContext(
                shooter.getUUID(),
                finalMult,
                effectiveFlatBonus,
                armorPenetration,
                !resolved.isContinuous(),
                homingId
        );
        ReceiverHooks.pushSpellOverrides(hitEntity, fakeBlockHit);
        try {
            if (swappedOffhand) {
                shooter.setItemInHand(InteractionHand.OFF_HAND, castingWand);
            }
            if (temporaryNovaBorrow) {
                setRawTransformWithoutSync(shooter, borrowFootPos, baseYp[0], baseYp[1]);
            } else {
                setRawRotationOnly(shooter, baseYp[0], baseYp[1]);
            }

            SoundEvent castSnd = spell.CastingSound(shooter);
            if (castSnd != null) {
                level.playSound(null, shooter.getX(), shooter.getY(), shooter.getZ(),
                        castSnd, SoundSource.PLAYERS, 0.72F, spell.castingPitch());
            }

            if (spell instanceof IChargingSpell charging) {
                // 真身维持腐化光束/灾厄死亡激光与龙息锥，零盔甲架！
                state.extendGunBeamChannel(32);
                charging.startSpell(level, shooter, castingWand, stat);
                spell.useSpell(level, shooter, castingWand, charging.castUp(shooter, castingWand) + 10, stat);
                spell.SpellResult(level, shooter, castingWand, stat);
                if (spell instanceof IBreathingSpell breathing) {
                    try {
                        breathing.showWandBreath(shooter);
                    } catch (Throwable ignored) {
                    }
                    spawnMuzzleBreathConeParticles(level, shooter, spell, baseAim);
                }
            } else if (spell instanceof ITouchSpell touchSpell && hitEntity != null) {
                touchSpell.touchResult(level, shooter, hitEntity, castingWand, stat);
            } else if (spell instanceof IBlockSpell blockSpell) {
                if (blockSpell.rightBlock(level, shooter, effBlockPos, effFace)) {
                    blockSpell.blockResult(level, shooter, castingWand, effBlockPos, effFace);
                } else {
                    spell.SpellResult(level, shooter, castingWand, stat);
                }
            } else if (actualFan > 1) {
                // 霰弹枪水平扇面齐射加速魔弹（如 3 发冰矛 / 3 发灾厄炎球齐射！）
                float stepDeg = 8.5F;
                float startOffset = -stepDeg * (actualFan - 1) * 0.5F;
                for (int i = 0; i < actualFan; i++) {
                    float yawOff = baseYp[0] + startOffset + i * stepDeg;
                    setRawRotationOnly(shooter, yawOff, baseYp[1]);
                    if (hitEntity != null && hitEntity.isAlive()) {
                        hitEntity.invulnerableTime = 0;
                    }
                    spell.SpellResult(level, shooter, castingWand, stat);
                }
            } else {
                spell.SpellResult(level, shooter, castingWand, stat);
            }
        } catch (Throwable ignored) {
        } finally {
            ReceiverHooks.clearSpellOverrides();
            GunWitchsReceiverEventHandler.popSpellExecutionContext();
            if (swappedOffhand) {
                shooter.setItemInHand(InteractionHand.OFF_HAND, prevOffhand);
            }
            // 100% 无条件精确还原玩家坐标与朝向，彻底根绝人物瞬移卡地底 BUG！
            if (temporaryNovaBorrow) {
                shooter.setPosRaw(origX, origY, origZ);
                shooter.setBoundingBox(origBox);
            }
            shooter.setYRot(origYRot);
            shooter.setXRot(origXRot);
            shooter.setYHeadRot(origHeadRot);
            shooter.yBodyRot = origBodyRot;
        }
    }

    private static void spawnMuzzleBreathConeParticles(ServerLevel level,
                                                       ServerPlayer shooter,
                                                       ISpell spell,
                                                       Vec3 aimDir) {
        ParticleOptions p = null;
        try {
            p = spell.getParticle(shooter);
        } catch (Throwable ignored) {
        }
        if (p == null) {
            p = ParticleTypes.SOUL_FIRE_FLAME;
        }
        Vec3 muzzle = shooter.getEyePosition().add(aimDir.scale(0.9D)).subtract(0.0D, 0.15D, 0.0D);
        for (int step = 1; step <= 6; step++) {
            double dist = step * 1.15D;
            double spread = 0.10D + step * 0.12D;
            Vec3 pt = muzzle.add(aimDir.scale(dist));
            level.sendParticles(p, pt.x, pt.y, pt.z, 3, spread, spread * 0.65D, spread, 0.03D);
        }
    }

    /**
     * 注册由机匣射出的法术投射物，为其提供高速飞行与平滑微追导引
     */
    public static void registerHomingSpellProjectile(Projectile proj, @Nullable UUID targetUuid, long currentGameTime) {
        Vec3 v = proj.getDeltaMovement();
        double speed = v.length();
        if (speed > 0.02D && speed < 3.2D) {
            proj.setDeltaMovement(v.scale(1.75D));
            proj.hurtMarked = true;
        }
        if (targetUuid == null) {
            return;
        }
        if (HOMING_PROJECTILES.size() >= 36) {
            HOMING_PROJECTILES.remove(0);
        }
        HOMING_PROJECTILES.add(new TrackedHomingProjectile(proj.getUUID(), targetUuid, currentGameTime + 60L));
    }

    /**
     * 每服务端 tick 驱动机匣法术投射物的平滑微追导引（最多跟踪 36 枚，零性能负担）
     */
    public static void tickServerLevel(ServerLevel level) {
        if (HOMING_PROJECTILES.isEmpty()) {
            return;
        }
        long now = level.getGameTime();
        Iterator<TrackedHomingProjectile> it = HOMING_PROJECTILES.iterator();
        while (it.hasNext()) {
            TrackedHomingProjectile entry = it.next();
            if (now > entry.expireGameTime()) {
                HOMING_PROJECTILES.remove(entry);
                continue;
            }
            Entity pe = level.getEntity(entry.projectileUuid());
            if (!(pe instanceof Projectile proj) || !proj.isAlive()) {
                continue;
            }
            Entity te = level.getEntity(entry.targetUuid());
            if (!(te instanceof LivingEntity target) || !target.isAlive()) {
                HOMING_PROJECTILES.remove(entry);
                continue;
            }
            Vec3 curVel = proj.getDeltaMovement();
            double speed = Math.max(0.85D, curVel.length());
            Vec3 desired = target.getBoundingBox().getCenter().subtract(proj.position());
            if (desired.lengthSqr() < 0.25D) {
                continue;
            }
            Vec3 curDir = curVel.lengthSqr() > 1.0E-5D ? curVel.normalize() : desired.normalize();
            Vec3 steered = curDir.lerp(desired.normalize(), 0.30D).normalize().scale(speed);
            proj.setDeltaMovement(steered);
            float[] yp = computeYawPitch(steered);
            proj.setYRot(yp[0]);
            proj.setXRot(yp[1]);
        }
    }

    private static void executeBlinkTeleport(ServerLevel level,
                                             ServerPlayer shooter,
                                             Vec3 impactPos,
                                             @Nullable Direction hitFace) {
        Vec3 offset = hitFace != null
                ? Vec3.atLowerCornerOf(hitFace.getNormal()).scale(0.65D)
                : new Vec3(0.0D, 0.5D, 0.0D);
        Vec3 candidate = impactPos.add(offset);
        BlockPos bp = BlockPos.containing(candidate);
        for (int dy = 0; dy <= 2; dy++) {
            BlockPos check = bp.above(dy);
            BlockState s0 = level.getBlockState(check);
            BlockState s1 = level.getBlockState(check.above());
            if (s0.getCollisionShape(level, check).isEmpty() && s1.getCollisionShape(level, check.above()).isEmpty()) {
                candidate = new Vec3(check.getX() + 0.5D, check.getY(), check.getZ() + 0.5D);
                break;
            }
        }
        level.sendParticles(ParticleTypes.PORTAL, shooter.getX(), shooter.getY() + 1.0D, shooter.getZ(),
                20, 0.35D, 0.65D, 0.35D, 0.15D);
        shooter.fallDistance = 0.0F;
        shooter.teleportTo(level, candidate.x, candidate.y, candidate.z, shooter.getYRot(), shooter.getXRot());
        level.sendParticles(ParticleTypes.PORTAL, candidate.x, candidate.y + 1.0D, candidate.z,
                24, 0.35D, 0.65D, 0.35D, 0.15D);
        level.playSound(null, candidate.x, candidate.y, candidate.z,
                SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.90F, 1.05F);
    }

    private static void setRawRotationOnly(LivingEntity entity, float yaw, float pitch) {
        entity.setYRot(yaw);
        entity.setXRot(pitch);
        entity.setYHeadRot(yaw);
        entity.yBodyRot = yaw;
    }

    private static void setRawTransformWithoutSync(LivingEntity entity, Vec3 pos, float yaw, float pitch) {
        double halfW = entity.getBbWidth() * 0.5D;
        double h = entity.getBbHeight();
        entity.setPosRaw(pos.x, pos.y, pos.z);
        entity.setBoundingBox(new AABB(pos.x - halfW, pos.y, pos.z - halfW, pos.x + halfW, pos.y + h, pos.z + halfW));
        setRawRotationOnly(entity, yaw, pitch);
    }

    public static float[] computeYawPitch(Vec3 dir) {
        double horiz = Math.sqrt(dir.x * dir.x + dir.z * dir.z);
        float yaw = (float) (Mth.atan2(dir.z, dir.x) * (180.0D / Math.PI)) - 90.0F;
        float pitch = (float) (-(Mth.atan2(dir.y, horiz) * (180.0D / Math.PI)));
        return new float[]{yaw, pitch};
    }
}
