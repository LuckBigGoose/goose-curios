package com.luckgoose.goosecurios.compat.slashblade;

import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState.GuardGrade;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuPenetrationHandler.PenetrationPolicy;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuPenetrationHandler.ResistanceBypassMode;
import com.luckgoose.goosecurios.config.IaijutsuIroncladConfig;
import com.luckgoose.goosecurios.mixin.IaijutsuServerPlayerAccessor;
import com.luckgoose.goosecurios.mixin.LivingEntityPenetrationAccessor;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Abilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.Mockito.*;

class IaijutsuPenetrationTest {

    private static TagKey<DamageType> eeeabGeneralUnresistant;
    private static TagKey<DamageType> eeeabMagicUnresistant;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        eeeabGeneralUnresistant = TagKey.create(
                Registries.DAMAGE_TYPE, new ResourceLocation("eeeabsmobs", "general_unresistant_to"));
        eeeabMagicUnresistant = TagKey.create(
                Registries.DAMAGE_TYPE, new ResourceLocation("eeeabsmobs", "magic_unresistant_to"));
    }

    @AfterEach
    void tearDown() {
        IaijutsuPenetrationHandler.clearThreadLocalsForTest();
        IaijutsuPenetrationHandler.setTestPolicyOverride(null);
        IaijutsuPenetrationHandler.setTestGradeResolver(null);
        IaijutsuPenetrationHandler.setTestEffectLookupOverride(null);
        IaijutsuIroncladState.clearAll();
    }

    @Test
    void defaultPolicyMatchesPlanAAndProgressionPreservationContract() {
        PenetrationPolicy defaults = PenetrationPolicy.defaults();
        assertTrue(defaults.enabled());
        assertFalse(defaults.preciseCounterPenetrationEnabled(), "Precise guard penetration must default to OFF");
        assertFalse(defaults.preciseCounterFullPenetration(), "Plan A: precise guard full penetration must default to OFF");
        assertEquals(ResistanceBypassMode.TEMPORARY_ONLY, defaults.resistanceBypassMode());
        assertEquals(600, defaults.temporaryResistanceMaxDurationTicks());
        assertEquals(20, defaults.extremeResistanceAmplifierThreshold());
        assertTrue(defaults.bypassInvulnerability());
        assertTrue(defaults.bypassHardDamageCaps(), "Hard damage caps must default to enabled");
        assertTrue(defaults.bypassChampionAffixes());
        assertTrue(defaults.immuneToCounterReflection());
        assertTrue(defaults.preventElementalCombatHealing());
        assertFalse(defaults.bypassPureResistance(), "Pure Resistance must default to OFF");
        assertFalse(defaults.bypassOakskin(), "Oakskin must default to OFF");
        assertTrue(defaults.respectPhaseHealthLock());
        assertTrue(defaults.isFullTier(GuardGrade.PERFECT_GUARD));
        assertFalse(defaults.isFullTier(GuardGrade.PRECISE_GUARD));
        assertTrue(defaults.isActiveFor(GuardGrade.PERFECT_GUARD));
        assertFalse(defaults.isActiveFor(GuardGrade.PRECISE_GUARD), "Precise guard must not activate penetration by default");
        assertFalse(defaults.isActiveFor(GuardGrade.NONE));
    }

    @Test
    void temporaryResistancePeelingPreservesPermanentStarPowerAndStripsCombatSpikes() {
        PenetrationPolicy policy = PenetrationPolicy.defaults();
        Map<MobEffectInstance, MobEffectInstance> hiddenLinks = new IdentityHashMap<>();

        // 1. 常驻星灵之力（Ignis lv5 / Maledictus lv6 / Vessel lv7 / Awakened HIM lv14 / ApothBoss MAX_VALUE / Apostle -1 / Creeper 6000）绝不剥离
        MobEffectInstance permLv4 = new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 2_000_000_000, 3, true, true);
        MobEffectInstance permLv5 = new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 2_000_000_000, 4, true, true);
        MobEffectInstance permLv14 = new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 2_000_000_000, 13, true, true);
        MobEffectInstance apothBossPerm = new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, Integer.MAX_VALUE, 3, false, true);
        MobEffectInstance infinitePerm = new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, MobEffectInstance.INFINITE_DURATION, 0, false, false);
        MobEffectInstance apothCreeperPerm = new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 6000, 3, false, true);

        assertSame(permLv4, IaijutsuPenetrationHandler.resolveEffectiveResistance(null, permLv4, policy, hiddenLinks::get));
        assertSame(permLv5, IaijutsuPenetrationHandler.resolveEffectiveResistance(null, permLv5, policy, hiddenLinks::get));
        assertSame(permLv14, IaijutsuPenetrationHandler.resolveEffectiveResistance(null, permLv14, policy, hiddenLinks::get));
        assertSame(apothBossPerm, IaijutsuPenetrationHandler.resolveEffectiveResistance(null, apothBossPerm, policy, hiddenLinks::get));
        assertSame(infinitePerm, IaijutsuPenetrationHandler.resolveEffectiveResistance(null, infinitePerm, policy, hiddenLinks::get));
        assertSame(apothCreeperPerm, IaijutsuPenetrationHandler.resolveEffectiveResistance(null, apothCreeperPerm, policy, hiddenLinks::get));

        // 2. 复仇暴君：表层格挡星灵 226（amp=225, dur=60）叠在常驻星灵 IV（amp=3, dur=2e9）之上 -> 剥离 225，精准回落至常驻 IV
        MobEffectInstance fadedKingBlock = new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 60, 225, false, true);
        hiddenLinks.put(fadedKingBlock, permLv4);
        assertSame(permLv4, IaijutsuPenetrationHandler.resolveEffectiveResistance(null, fadedKingBlock, policy, hiddenLinks::get));

        // 3. 杰克：受击临时星灵 256（amp=255, dur=155）叠在常驻星灵 V（amp=4, dur=2e9）之上 -> 剥离 255，保留常驻 V 防跳级
        MobEffectInstance jackHurtInvul = new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 155, 255, false, false);
        hiddenLinks.put(jackHurtInvul, permLv5);
        assertSame(permLv5, IaijutsuPenetrationHandler.resolveEffectiveResistance(null, jackHurtInvul, policy, hiddenLinks::get));

        // 4. 迷离之眼小怪盾（amp=5, dur=1）叠在常驻星灵 V 之上 -> 剥离 1t 临时层，回落常驻 V
        MobEffectInstance eyeShield = new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 1, 5, false, false);
        hiddenLinks.put(eyeShield, permLv5);
        assertSame(permLv5, IaijutsuPenetrationHandler.resolveEffectiveResistance(null, eyeShield, policy, hiddenLinks::get));

        // 5. 墨污灵魂形态（amp=4, dur=200）叠在常驻星灵 IV 之上 -> 剥离 200t 层，回落常驻 IV
        MobEffectInstance blotSoul = new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 200, 4, false, false);
        hiddenLinks.put(blotSoul, permLv4);
        assertSame(permLv4, IaijutsuPenetrationHandler.resolveEffectiveResistance(null, blotSoul, policy, hiddenLinks::get));

        // 6. 多层叠加链表（255/20t -> 225/60t -> 常驻 IV）全部剥离到底层常驻
        MobEffectInstance outerSpike = new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 20, 255, false, false);
        hiddenLinks.put(outerSpike, fadedKingBlock);
        assertSame(permLv4, IaijutsuPenetrationHandler.resolveEffectiveResistance(null, outerSpike, policy, hiddenLinks::get));

        // 7. 仅有临时战斗抗性（无常驻底层）：返回 null（完全剥离）
        MobEffectInstance tempOnly = new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 40, 3, false, false);
        assertNull(IaijutsuPenetrationHandler.resolveEffectiveResistance(null, tempOnly, policy, hiddenLinks::get));

        // 8. ALL 模式全部穿透 / NONE 模式全部保留
        PenetrationPolicy allPolicy = new PenetrationPolicy(
                true, false, false, ResistanceBypassMode.ALL, 600, 20,
                true, true, true, true, true, false, false, true,
                List.of(), List.of(), List.of());
        PenetrationPolicy nonePolicy = new PenetrationPolicy(
                true, false, false, ResistanceBypassMode.NONE, 600, 20,
                true, true, true, true, true, false, false, true,
                List.of(), List.of(), List.of());
        assertNull(IaijutsuPenetrationHandler.resolveEffectiveResistance(null, permLv14, allPolicy, hiddenLinks::get));
        assertSame(fadedKingBlock, IaijutsuPenetrationHandler.resolveEffectiveResistance(null, fadedKingBlock, nonePolicy, hiddenLinks::get));

        // 9. 实体白黑名单特判（支持 modid:* 通配）
        Monster zombie = mock(Monster.class);
        doReturn(EntityType.ZOMBIE).when(zombie).getType();
        PenetrationPolicy forceBypass = new PenetrationPolicy(
                true, false, false, ResistanceBypassMode.TEMPORARY_ONLY, 600, 20,
                true, true, true, true, true, false, false, true,
                List.of(), List.of("minecraft:zombie"), List.of());
        assertNull(IaijutsuPenetrationHandler.resolveEffectiveResistance(zombie, permLv14, forceBypass, hiddenLinks::get));

        PenetrationPolicy preserveAll = new PenetrationPolicy(
                true, false, false, ResistanceBypassMode.TEMPORARY_ONLY, 600, 20,
                true, true, true, true, true, false, false, true,
                List.of(), List.of(), List.of("minecraft:*"));
        assertSame(fadedKingBlock, IaijutsuPenetrationHandler.resolveEffectiveResistance(zombie, fadedKingBlock, preserveAll, hiddenLinks::get));
    }

    @Test
    void planATierDifferentiationSeparatesPerfectAndPrecisePenetrationAndNeverInjectsResistanceTags() {
        ServerLevel level = mock(ServerLevel.class);
        when(level.isClientSide()).thenReturn(false);

        Monster target = mock(Monster.class);
        when(target.level()).thenReturn(level);
        when(target.isAlive()).thenReturn(true);
        when(target.getHealth()).thenReturn(200.0F);
        when(target.getAbsorptionAmount()).thenReturn(0.0F);
        when(target.getActiveEffectsMap()).thenReturn(new HashMap<>());
        doReturn(EntityType.ZOMBIE).when(target).getType();

        DamageSource perfectSrc = mock(DamageSource.class);
        DamageSource preciseSrc = mock(DamageSource.class);
        DamageSource normalSrc = mock(DamageSource.class);

        IaijutsuPenetrationHandler.setTestPolicyOverride(PenetrationPolicy.defaults());
        IaijutsuPenetrationHandler.setTestGradeResolver(src -> {
            if (src == perfectSrc) return GuardGrade.PERFECT_GUARD;
            if (src == preciseSrc) return GuardGrade.PRECISE_GUARD;
            return GuardGrade.NONE;
        });

        // 0. 无 HurtFrame 目标上下文时绝不盲注任何穿透标签（防止绕过黑名单与诡厄使徒冷却防护）
        assertFalse(IaijutsuPenetrationHandler.shouldInjectDamageTag(perfectSrc, DamageTypeTags.BYPASSES_INVULNERABILITY),
                "Must never inject BYPASSES_INVULNERABILITY blindly without target HurtFrame context");
        assertFalse(IaijutsuPenetrationHandler.shouldInjectDamageTag(perfectSrc, DamageTypeTags.BYPASSES_COOLDOWN),
                "Must never inject BYPASSES_COOLDOWN blindly without target HurtFrame context");

        // 1. 完美格挡反击 SA（在合法目标 HurtFrame 内）：注入无敌/护盾/冷却/EEEAB 标签，但绝不注入 BYPASSES_RESISTANCE / BYPASSES_EFFECTS！
        IaijutsuPenetrationHandler.onLivingHurtHead(target, perfectSrc, 100.0F);
        assertTrue(IaijutsuPenetrationHandler.shouldInjectDamageTag(perfectSrc, DamageTypeTags.BYPASSES_INVULNERABILITY));
        assertTrue(IaijutsuPenetrationHandler.shouldInjectDamageTag(perfectSrc, DamageTypeTags.BYPASSES_SHIELD));
        assertTrue(IaijutsuPenetrationHandler.shouldInjectDamageTag(perfectSrc, DamageTypeTags.BYPASSES_COOLDOWN));
        assertTrue(IaijutsuPenetrationHandler.shouldInjectDamageTag(perfectSrc, eeeabGeneralUnresistant));
        assertTrue(IaijutsuPenetrationHandler.shouldInjectDamageTag(perfectSrc, eeeabMagicUnresistant));
        assertFalse(IaijutsuPenetrationHandler.shouldInjectDamageTag(perfectSrc, DamageTypeTags.BYPASSES_RESISTANCE),
                "Must NEVER inject BYPASSES_RESISTANCE so permanent Star-Power & Sundering remain intact");
        assertFalse(IaijutsuPenetrationHandler.shouldInjectDamageTag(perfectSrc, DamageTypeTags.BYPASSES_EFFECTS),
                "Must NEVER inject BYPASSES_EFFECTS so permanent Star-Power & Sundering remain intact");
        assertFalse(IaijutsuPenetrationHandler.shouldInjectDamageTag(perfectSrc, DamageTypeTags.BYPASSES_ARMOR));
        // 图腾判定期间绝不注入 BYPASSES_INVULNERABILITY，确保不死图腾始终有效
        IaijutsuPenetrationHandler.onTotemCheckHead();
        assertFalse(IaijutsuPenetrationHandler.shouldInjectDamageTag(perfectSrc, DamageTypeTags.BYPASSES_INVULNERABILITY),
                "Totem check must never see injected BYPASSES_INVULNERABILITY");
        IaijutsuPenetrationHandler.onTotemCheckReturn();
        assertTrue(IaijutsuPenetrationHandler.shouldInjectDamageTag(perfectSrc, DamageTypeTags.BYPASSES_INVULNERABILITY));
        IaijutsuPenetrationHandler.onLivingHurtReturn(target, perfectSrc);

        // 2. 精准格挡反击 SA（默认关闭 preciseCounterPenetrationEnabled = false）：不触发任何穿透
        IaijutsuPenetrationHandler.onLivingHurtHead(target, preciseSrc, 100.0F);
        assertFalse(IaijutsuPenetrationHandler.shouldInjectDamageTag(preciseSrc, DamageTypeTags.BYPASSES_INVULNERABILITY));
        assertFalse(IaijutsuPenetrationHandler.shouldInjectDamageTag(preciseSrc, DamageTypeTags.BYPASSES_SHIELD));
        assertFalse(IaijutsuPenetrationHandler.shouldInjectDamageTag(preciseSrc, DamageTypeTags.BYPASSES_COOLDOWN));
        assertFalse(IaijutsuPenetrationHandler.shouldInjectDamageTag(preciseSrc, eeeabGeneralUnresistant));
        IaijutsuPenetrationHandler.onLivingHurtReturn(target, preciseSrc);

        // 3. 普通非反击伤害：一律不注入
        IaijutsuPenetrationHandler.onLivingHurtHead(target, normalSrc, 100.0F);
        assertFalse(IaijutsuPenetrationHandler.shouldInjectDamageTag(normalSrc, DamageTypeTags.BYPASSES_INVULNERABILITY));
        IaijutsuPenetrationHandler.onLivingHurtReturn(target, normalSrc);

        // 4. 默认关闭精准格挡穿透时：仅完美格挡穿透强敌词条，精准格挡与普通伤害一律不触发
        assertTrue(IaijutsuPenetrationHandler.shouldBypassChampionAdaptable(perfectSrc));
        assertTrue(IaijutsuPenetrationHandler.shouldBypassChampionDampening(perfectSrc));
        assertTrue(IaijutsuPenetrationHandler.shouldBlockCounterReflection(perfectSrc));
        assertTrue(IaijutsuPenetrationHandler.shouldBypassChampionShielding(perfectSrc));

        assertFalse(IaijutsuPenetrationHandler.shouldBypassChampionAdaptable(preciseSrc),
                "Default OFF: precise guard must not bypass Champions Adaptable");
        assertFalse(IaijutsuPenetrationHandler.shouldBypassChampionDampening(preciseSrc),
                "Default OFF: precise guard must not bypass Champions Dampening");
        assertFalse(IaijutsuPenetrationHandler.shouldBlockCounterReflection(preciseSrc),
                "Default OFF: precise guard must not trigger penetration reflection guard");
        assertFalse(IaijutsuPenetrationHandler.shouldBypassChampionShielding(preciseSrc),
                "Default OFF: precise guard must not pierce Champions Shielding");

        assertFalse(IaijutsuPenetrationHandler.shouldBypassChampionAdaptable(normalSrc));
        assertFalse(IaijutsuPenetrationHandler.shouldBlockCounterReflection(normalSrc));

        // 5. 仅设 preciseCounterFullPenetration = true 但 preciseCounterPenetrationEnabled = false：精准格挡仍关闭穿透
        IaijutsuPenetrationHandler.setTestPolicyOverride(new PenetrationPolicy(
                true, false, true, ResistanceBypassMode.TEMPORARY_ONLY, 600, 20,
                true, true, true, true, true, false, false, true,
                IaijutsuIroncladConfig.DEFAULT_PENETRATION_BLACKLIST, List.of(), List.of()));
        IaijutsuPenetrationHandler.onLivingHurtHead(target, preciseSrc, 100.0F);
        assertFalse(IaijutsuPenetrationHandler.shouldInjectDamageTag(preciseSrc, DamageTypeTags.BYPASSES_INVULNERABILITY));
        IaijutsuPenetrationHandler.onLivingHurtReturn(target, preciseSrc);
        assertFalse(IaijutsuPenetrationHandler.shouldBypassChampionAdaptable(preciseSrc));
        assertFalse(IaijutsuPenetrationHandler.shouldBypassChampionShielding(preciseSrc));

        // 6. 开启 preciseCounterPenetrationEnabled = true（preciseCounterFullPenetration = false）：精准格挡获得基础防卡死档位
        IaijutsuPenetrationHandler.setTestPolicyOverride(new PenetrationPolicy(
                true, true, false, ResistanceBypassMode.TEMPORARY_ONLY, 600, 20,
                true, true, true, true, true, false, false, true,
                IaijutsuIroncladConfig.DEFAULT_PENETRATION_BLACKLIST, List.of(), List.of()));
        IaijutsuPenetrationHandler.onLivingHurtHead(target, preciseSrc, 100.0F);
        assertFalse(IaijutsuPenetrationHandler.shouldInjectDamageTag(preciseSrc, DamageTypeTags.BYPASSES_INVULNERABILITY));
        IaijutsuPenetrationHandler.onLivingHurtReturn(target, preciseSrc);
        assertTrue(IaijutsuPenetrationHandler.shouldBypassChampionAdaptable(preciseSrc));
        assertTrue(IaijutsuPenetrationHandler.shouldBypassChampionDampening(preciseSrc));
        assertTrue(IaijutsuPenetrationHandler.shouldBlockCounterReflection(preciseSrc));
        assertFalse(IaijutsuPenetrationHandler.shouldBypassChampionShielding(preciseSrc),
                "Plan A: precise guard basic tier must not pierce Champions Shielding");

        // 7. 同时开启 preciseCounterPenetrationEnabled = true 与 preciseCounterFullPenetration = true：精准格挡升至完整穿透档位
        IaijutsuPenetrationHandler.setTestPolicyOverride(new PenetrationPolicy(
                true, true, true, ResistanceBypassMode.TEMPORARY_ONLY, 600, 20,
                true, true, true, true, true, false, false, true,
                IaijutsuIroncladConfig.DEFAULT_PENETRATION_BLACKLIST, List.of(), List.of()));
        IaijutsuPenetrationHandler.onLivingHurtHead(target, preciseSrc, 100.0F);
        assertTrue(IaijutsuPenetrationHandler.shouldInjectDamageTag(preciseSrc, DamageTypeTags.BYPASSES_INVULNERABILITY));
        IaijutsuPenetrationHandler.onLivingHurtReturn(target, preciseSrc);
        assertTrue(IaijutsuPenetrationHandler.shouldBypassChampionShielding(preciseSrc));
    }

    @Test
    void dispatchHurtRestoresCompressionCapsApollyonRespectsPermanentZeroAndGuardsProtectedTargets() {
        ServerLevel level = mock(ServerLevel.class);
        when(level.isClientSide()).thenReturn(false);

        ServerPlayer attacker = mock(ServerPlayer.class);
        DamageSource perfectSrc = mock(DamageSource.class);
        when(perfectSrc.getEntity()).thenReturn(attacker);
        DamageSource preciseSrc = mock(DamageSource.class);
        when(preciseSrc.getEntity()).thenReturn(attacker);

        IaijutsuPenetrationHandler.setTestPolicyOverride(PenetrationPolicy.defaults());
        IaijutsuPenetrationHandler.setTestGradeResolver(src -> src == perfectSrc ? GuardGrade.PERFECT_GUARD
                : (src == preciseSrc ? GuardGrade.PRECISE_GUARD : GuardGrade.NONE));

        // 1. 紫心刚玉影鬼式入口对数压缩（500 -> 16.78）+ 亚波伦式 onLivingDamage 后截断（500 -> 20）：完美格挡全额恢复并补齐 480 差额
        float[] hp = {1000.0F};
        Monster boss = mock(Monster.class);
        when(boss.level()).thenReturn(level);
        when(boss.isAlive()).thenAnswer(inv -> hp[0] > 0.0F);
        when(boss.isDeadOrDying()).thenAnswer(inv -> hp[0] <= 0.0F);
        when(boss.getHealth()).thenAnswer(inv -> hp[0]);
        when(boss.getAbsorptionAmount()).thenReturn(0.0F);
        when(boss.getActiveEffectsMap()).thenReturn(new HashMap<>());
        doReturn(EntityType.ZOMBIE).when(boss).getType();
        doAnswer(inv -> {
            hp[0] = inv.getArgument(0);
            return null;
        }).when(boss).setHealth(anyFloat());
        when(boss.hurt(eq(perfectSrc), anyFloat())).thenAnswer(inv -> {
            float raw = inv.getArgument(1);
            float compressed = (float) Math.log(raw) * 2.7F;
            IaijutsuPenetrationHandler.onLivingHurtHead(boss, perfectSrc, compressed);
            float restored = IaijutsuPenetrationHandler.restorePreHurtCompressedAmount(boss, perfectSrc, compressed);
            assertEquals(500.0F, restored, 1.0E-3F, "Pre-hurt log compression must be restored on Perfect Guard");
            IaijutsuPenetrationHandler.onActuallyHurtHead(boss, perfectSrc);
            // 模拟元素战斗负抗性在完美档位下被抬至 1.0，克制 1.5 保持 1.5
            assertEquals(1.0F, IaijutsuPenetrationHandler.adjustElementalCombatScaling(-0.5F), 1.0E-4F);
            assertEquals(1.0F, IaijutsuPenetrationHandler.adjustElementalCombatScaling(0.4F), 1.0E-4F);
            assertEquals(1.5F, IaijutsuPenetrationHandler.adjustElementalCombatScaling(1.5F), 1.0E-4F);
            // 模拟反伤保命在结算帧内拦截同步反射
            assertTrue(IaijutsuPenetrationHandler.isPlayerInReflectionGuard(attacker, mock(DamageSource.class)));
            // 模拟 onLivingDamage 返回 500，但亚波伦 @Redirect 截断为仅扣 20
            IaijutsuPenetrationHandler.onForgeLivingDamageHead(boss, perfectSrc);
            IaijutsuPenetrationHandler.onForgeLivingDamageReturn(boss, perfectSrc, 500.0F);
            boss.setHealth(boss.getHealth() - 20.0F);
            IaijutsuPenetrationHandler.onActuallyHurtReturn(boss, perfectSrc);
            IaijutsuPenetrationHandler.onLivingHurtReturn(boss, perfectSrc);
            return true;
        });

        assertTrue(IaijutsuPenetrationHandler.dispatchHurt(boss, perfectSrc, 500.0F));
        assertEquals(500.0F, hp[0], 1.0E-3F, "Post-cap residual must deliver full 500 post-defense damage");

        // 2. 防跳级闭环：若常驻星灵之力（无星裂）把合法伤害压为 0（onLivingDamage 返回 0），兜底绝不补伤！
        hp[0] = 1000.0F;
        when(boss.hurt(eq(perfectSrc), anyFloat())).thenAnswer(inv -> {
            IaijutsuPenetrationHandler.onLivingHurtHead(boss, perfectSrc, 500.0F);
            IaijutsuPenetrationHandler.onActuallyHurtHead(boss, perfectSrc);
            IaijutsuPenetrationHandler.onForgeLivingDamageHead(boss, perfectSrc);
            IaijutsuPenetrationHandler.onForgeLivingDamageReturn(boss, perfectSrc, 0.0F);
            IaijutsuPenetrationHandler.onActuallyHurtReturn(boss, perfectSrc);
            IaijutsuPenetrationHandler.onLivingHurtReturn(boss, perfectSrc);
            return true;
        });
        IaijutsuPenetrationHandler.dispatchHurt(boss, perfectSrc, 500.0F);
        assertEquals(1000.0F, hp[0], 1.0E-3F,
                "Anti-sequence-break: when permanent Star-Power reduces damage to 0, residual fallback must deal 0 damage");

        // 3a. 默认关闭精准格挡穿透（preciseCounterPenetrationEnabled = false）：精准格挡不建穿透帧、元素倍率保持原样、临时星灵不剥离
        Map<MobEffect, MobEffectInstance> bossEffects = new HashMap<>();
        MobEffectInstance tempResistance = new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 60, 225, false, false);
        bossEffects.put(MobEffects.DAMAGE_RESISTANCE, tempResistance);
        when(boss.getActiveEffectsMap()).thenReturn(bossEffects);
        when(boss.hurt(eq(preciseSrc), anyFloat())).thenAnswer(inv -> {
            IaijutsuPenetrationHandler.onLivingHurtHead(boss, preciseSrc, 100.0F);
            IaijutsuPenetrationHandler.onMagicAbsorbHead(boss, preciseSrc);
            assertSame(tempResistance, bossEffects.get(MobEffects.DAMAGE_RESISTANCE),
                    "Default OFF: precise guard must not strip temporary resistance");
            IaijutsuPenetrationHandler.onMagicAbsorbReturn(boss);
            assertEquals(-0.8F, IaijutsuPenetrationHandler.adjustElementalCombatScaling(-0.8F), 1.0E-4F);
            IaijutsuPenetrationHandler.onLivingHurtReturn(boss, preciseSrc);
            return true;
        });
        IaijutsuPenetrationHandler.dispatchHurt(boss, preciseSrc, 100.0F);

        // 3b. 开启精准格挡基础穿透（preciseCounterPenetrationEnabled = true, preciseCounterFullPenetration = false）：阻止 <= 0 回血/取消（抬至 0.25），保留正常部分抗性（0.5）
        IaijutsuPenetrationHandler.setTestPolicyOverride(new PenetrationPolicy(
                true, true, false, ResistanceBypassMode.TEMPORARY_ONLY, 600, 20,
                true, true, true, true, true, false, false, true,
                IaijutsuIroncladConfig.DEFAULT_PENETRATION_BLACKLIST, List.of(), List.of()));
        when(boss.hurt(eq(preciseSrc), anyFloat())).thenAnswer(inv -> {
            IaijutsuPenetrationHandler.onLivingHurtHead(boss, preciseSrc, 100.0F);
            assertEquals(0.25F, IaijutsuPenetrationHandler.adjustElementalCombatScaling(-0.8F), 1.0E-4F);
            assertEquals(0.25F, IaijutsuPenetrationHandler.adjustElementalCombatScaling(0.0F), 1.0E-4F);
            assertEquals(0.5F, IaijutsuPenetrationHandler.adjustElementalCombatScaling(0.5F), 1.0E-4F);
            assertEquals(1.4F, IaijutsuPenetrationHandler.adjustElementalCombatScaling(1.4F), 1.0E-4F);
            IaijutsuPenetrationHandler.onLivingHurtReturn(boss, preciseSrc);
            return true;
        });
        IaijutsuPenetrationHandler.dispatchHurt(boss, preciseSrc, 100.0F);
        IaijutsuPenetrationHandler.setTestPolicyOverride(PenetrationPolicy.defaults());

        // 4. 安全边界：创造/旁观玩家与黑名单目标永不被穿透
        ServerPlayer creativePlayer = mock(ServerPlayer.class);
        when(creativePlayer.level()).thenReturn(level);
        when(creativePlayer.isCreative()).thenReturn(true);
        assertTrue(IaijutsuPenetrationHandler.isTargetProtected(creativePlayer, PenetrationPolicy.defaults()));
        IaijutsuPenetrationHandler.onPlayerHurtHead(creativePlayer);
        assertFalse(IaijutsuPenetrationHandler.shouldInjectDamageTag(perfectSrc, DamageTypeTags.BYPASSES_INVULNERABILITY),
                "Creative player must never receive injected BYPASSES_INVULNERABILITY");
        IaijutsuPenetrationHandler.onPlayerHurtReturn(creativePlayer);

        assertTrue(IaijutsuIroncladConfig.matchesEntityRule(
                new ResourceLocation("illageandspillage", "magispeller"),
                PenetrationPolicy.defaults().penetrationBlacklist()));
        assertTrue(IaijutsuIroncladConfig.matchesEntityRule(
                new ResourceLocation("dummmmmmy", "target_dummy"),
                PenetrationPolicy.defaults().penetrationBlacklist()));
    }

    @Test
    void slashBladeBridgeResolvesPerfectAndPreciseCounterSaGradesCleanly() {
        Entity perfectEntity = mock(Entity.class);
        CompoundTag perfTag = new CompoundTag();
        perfTag.putBoolean("goose_curios_iaijutsu_sa_counter", true);
        perfTag.putBoolean("goose_curios_iaijutsu_sa_crit", true);
        when(perfectEntity.getPersistentData()).thenReturn(perfTag);

        DamageSource perfSrc = mock(DamageSource.class);
        when(perfSrc.getDirectEntity()).thenReturn(perfectEntity);
        assertEquals(GuardGrade.PERFECT_GUARD, SlashBladeIaijutsuBridge.resolveCounterSaGrade(perfSrc));

        Entity preciseEntity = mock(Entity.class);
        CompoundTag precTag = new CompoundTag();
        precTag.putBoolean("goose_curios_iaijutsu_sa_counter", true);
        when(preciseEntity.getPersistentData()).thenReturn(precTag);

        DamageSource precSrc = mock(DamageSource.class);
        when(precSrc.getDirectEntity()).thenReturn(preciseEntity);
        assertEquals(GuardGrade.PRECISE_GUARD, SlashBladeIaijutsuBridge.resolveCounterSaGrade(precSrc));

        // 瞬步锚点剑（doForceHit）绝不被误判为反击 SA
        Entity airTrickEntity = mock(Entity.class);
        CompoundTag airTag = new CompoundTag();
        airTag.putBoolean("doForceHit", true);
        airTag.putBoolean("goose_curios_iaijutsu_sa_counter", true);
        when(airTrickEntity.getPersistentData()).thenReturn(airTag);

        DamageSource airSrc = mock(DamageSource.class);
        when(airSrc.getDirectEntity()).thenReturn(airTrickEntity);
        assertEquals(GuardGrade.NONE, SlashBladeIaijutsuBridge.resolveCounterSaGrade(airSrc));
    }

    @Test
    void pureResistanceAndOakskinRespectIndependentConfigFlagsDefaultOffAndRestoreCleanlyWhenEnabled() {
        ServerLevel level = mock(ServerLevel.class);
        when(level.isClientSide()).thenReturn(false);

        MobEffect fakePureResistance = mock(MobEffect.class);
        MobEffect fakeOakskin = mock(MobEffect.class);
        MobEffectInstance pureInst = new MobEffectInstance(fakePureResistance, 2_000_000_000, 1);
        MobEffectInstance oakInst = new MobEffectInstance(fakeOakskin, 2_000_000_000, 4);

        IaijutsuPenetrationHandler.setTestEffectLookupOverride(id -> {
            if ("enigmaticaddons".equals(id.getNamespace()) && "pure_resistance".equals(id.getPath())) {
                return fakePureResistance;
            }
            if ("irons_spellbooks".equals(id.getNamespace()) && "oakskin".equals(id.getPath())) {
                return fakeOakskin;
            }
            return null;
        });

        DamageSource perfectSrc = mock(DamageSource.class);
        IaijutsuPenetrationHandler.setTestGradeResolver(src -> src == perfectSrc ? GuardGrade.PERFECT_GUARD : GuardGrade.NONE);

        Map<MobEffect, MobEffectInstance> activeEffects = new HashMap<>();
        activeEffects.put(fakePureResistance, pureInst);
        activeEffects.put(fakeOakskin, oakInst);

        float[] bossHp = {500.0F};
        Monster boss = mock(Monster.class);
        when(boss.level()).thenReturn(level);
        when(boss.isAlive()).thenAnswer(inv -> bossHp[0] > 0.0F);
        when(boss.getHealth()).thenAnswer(inv -> bossHp[0]);
        when(boss.getAbsorptionAmount()).thenReturn(0.0F);
        when(boss.getActiveEffectsMap()).thenReturn(activeEffects);
        doAnswer(inv -> {
            bossHp[0] = inv.getArgument(0);
            return null;
        }).when(boss).setHealth(anyFloat());
        doReturn(EntityType.ZOMBIE).when(boss).getType();

        // 1. 默认配置：纯化抗性与树皮均关闭（false），onForgeLivingDamageHead 期间两者必须保持原样
        IaijutsuPenetrationHandler.setTestPolicyOverride(PenetrationPolicy.defaults());
        IaijutsuPenetrationHandler.onLivingHurtHead(boss, perfectSrc, 200.0F);
        IaijutsuPenetrationHandler.onForgeLivingDamageHead(boss, perfectSrc);
        assertSame(pureInst, activeEffects.get(fakePureResistance), "Default OFF: pure_resistance must remain active");
        assertSame(oakInst, activeEffects.get(fakeOakskin), "Default OFF: oakskin must remain active");
        IaijutsuPenetrationHandler.onForgeLivingDamageReturn(boss, perfectSrc, 80.0F);
        boss.setHealth(boss.getHealth() - 80.0F);
        IaijutsuPenetrationHandler.onLivingHurtReturn(boss, perfectSrc);

        // 2. 单独开启 bypassPureResistance = true（oakskin 仍关闭）：仅临时移除 pure_resistance，结算后立刻原样恢复
        IaijutsuPenetrationHandler.setTestPolicyOverride(new PenetrationPolicy(
                true, false, false, ResistanceBypassMode.TEMPORARY_ONLY, 600, 20,
                true, true, true, true, true, true, false, true,
                IaijutsuIroncladConfig.DEFAULT_PENETRATION_BLACKLIST, List.of(), List.of()));
        IaijutsuPenetrationHandler.onLivingHurtHead(boss, perfectSrc, 200.0F);
        IaijutsuPenetrationHandler.onForgeLivingDamageHead(boss, perfectSrc);
        assertNull(activeEffects.get(fakePureResistance), "Enabled bypassPureResistance must hide pure_resistance during LivingDamageEvent");
        assertSame(oakInst, activeEffects.get(fakeOakskin), "Disabled bypassOakskin must keep oakskin active");
        IaijutsuPenetrationHandler.onForgeLivingDamageReturn(boss, perfectSrc, 160.0F);
        assertSame(pureInst, activeEffects.get(fakePureResistance), "pure_resistance must be restored immediately on LivingDamageEvent return");
        boss.setHealth(boss.getHealth() - 160.0F);
        IaijutsuPenetrationHandler.onLivingHurtReturn(boss, perfectSrc);

        // 3. 单独开启 bypassOakskin = true（pure_resistance 关闭）：仅临时移除 oakskin，结算后立刻原样恢复
        IaijutsuPenetrationHandler.setTestPolicyOverride(new PenetrationPolicy(
                true, false, false, ResistanceBypassMode.TEMPORARY_ONLY, 600, 20,
                true, true, true, true, true, false, true, true,
                IaijutsuIroncladConfig.DEFAULT_PENETRATION_BLACKLIST, List.of(), List.of()));
        IaijutsuPenetrationHandler.onLivingHurtHead(boss, perfectSrc, 200.0F);
        IaijutsuPenetrationHandler.onForgeLivingDamageHead(boss, perfectSrc);
        assertSame(pureInst, activeEffects.get(fakePureResistance), "Disabled bypassPureResistance must keep pure_resistance active");
        assertNull(activeEffects.get(fakeOakskin), "Enabled bypassOakskin must hide oakskin during LivingDamageEvent");
        IaijutsuPenetrationHandler.onForgeLivingDamageReturn(boss, perfectSrc, 160.0F);
        assertSame(oakInst, activeEffects.get(fakeOakskin), "oakskin must be restored immediately on LivingDamageEvent return");
        boss.setHealth(boss.getHealth() - 160.0F);
        IaijutsuPenetrationHandler.onLivingHurtReturn(boss, perfectSrc);
    }

    @Test
    void applyResidualHealthDeltaTriggersDieOnFatalNormalSetHealth() {
        DamageSource src = mock(DamageSource.class);
        float[] realHp = {50.0F};
        LivingEntity normalCapBoss = mock(LivingEntity.class);
        when(normalCapBoss.isAlive()).thenAnswer(inv -> realHp[0] > 0.0F);
        when(normalCapBoss.isDeadOrDying()).thenAnswer(inv -> realHp[0] <= 0.0F);
        when(normalCapBoss.isRemoved()).thenReturn(false);
        when(normalCapBoss.getHealth()).thenAnswer(inv -> realHp[0]);
        doAnswer(inv -> {
            realHp[0] = inv.getArgument(0);
            return null;
        }).when(normalCapBoss).setHealth(anyFloat());

        assertTrue(IaijutsuPenetrationHandler.applyResidualHealthDelta(normalCapBoss, src, 80.0F, true));
        assertEquals(0.0F, realHp[0], 1.0E-4F);
        verify(normalCapBoss).die(src);
    }

    @Test
    void cleanupLeakedThreadLocalsRestoresSwappedResistanceAndClearsProtectedPlayerStack() {
        ServerLevel level = mock(ServerLevel.class);
        when(level.isClientSide()).thenReturn(false);

        DamageSource perfectSrc = mock(DamageSource.class);
        IaijutsuPenetrationHandler.setTestPolicyOverride(PenetrationPolicy.defaults());
        IaijutsuPenetrationHandler.setTestGradeResolver(src -> src == perfectSrc ? GuardGrade.PERFECT_GUARD : GuardGrade.NONE);

        MobEffectInstance tempResistance = new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 200, 3);
        Map<MobEffect, MobEffectInstance> effects = new HashMap<>();
        effects.put(MobEffects.DAMAGE_RESISTANCE, tempResistance);

        Monster boss = mock(Monster.class);
        when(boss.level()).thenReturn(level);
        when(boss.isAlive()).thenReturn(true);
        when(boss.getActiveEffectsMap()).thenReturn(effects);
        doReturn(EntityType.ZOMBIE).when(boss).getType();

        // Simulate exception interrupting LivingEntity.hurt + getDamageAfterMagicAbsorb + Player.hurt + totem check
        IaijutsuPenetrationHandler.onLivingHurtHead(boss, perfectSrc, 100.0F);
        IaijutsuPenetrationHandler.onMagicAbsorbHead(boss, perfectSrc);
        assertNull(effects.get(MobEffects.DAMAGE_RESISTANCE));

        ServerPlayer creativePlayer = mock(ServerPlayer.class);
        when(creativePlayer.level()).thenReturn(level);
        when(creativePlayer.isCreative()).thenReturn(true);
        IaijutsuPenetrationHandler.onPlayerHurtHead(creativePlayer);
        IaijutsuPenetrationHandler.onTotemCheckHead();
        assertFalse(IaijutsuPenetrationHandler.shouldInjectDamageTag(perfectSrc, DamageTypeTags.BYPASSES_INVULNERABILITY));

        // End-of-tick cleanup restores leaked resistance and clears protected stack / totem depth / leaked frame
        IaijutsuPenetrationHandler.cleanupLeakedThreadLocals();
        assertSame(tempResistance, effects.get(MobEffects.DAMAGE_RESISTANCE));
        IaijutsuPenetrationHandler.onLivingHurtHead(boss, perfectSrc, 100.0F);
        assertTrue(IaijutsuPenetrationHandler.shouldInjectDamageTag(perfectSrc, DamageTypeTags.BYPASSES_INVULNERABILITY));
        IaijutsuPenetrationHandler.onLivingHurtReturn(boss, perfectSrc);
    }

    @Test
    void isTargetProtectedCoversInvulnerablePlayersSpawnProtectionPvpAlliesAndOwnedPets() {
        PenetrationPolicy policy = PenetrationPolicy.defaults();
        UUID attackerUuid = UUID.randomUUID();
        ServerPlayer attacker = mock(ServerPlayer.class);
        when(attacker.getUUID()).thenReturn(attackerUuid);
        DamageSource playerSrc = mock(DamageSource.class);
        when(playerSrc.getEntity()).thenReturn(attacker);

        // 1. Abilities.invulnerable 玩家受保护
        ServerPlayer invulPlayer = mock(ServerPlayer.class);
        Abilities invulAbilities = new Abilities();
        invulAbilities.invulnerable = true;
        when(invulPlayer.getAbilities()).thenReturn(invulAbilities);
        assertTrue(IaijutsuPenetrationHandler.isTargetProtected(invulPlayer, playerSrc, policy));

        // 2. 重生无敌帧（spawnInvulnerableTime > 0）受保护
        ServerPlayer spawnProtected = mock(ServerPlayer.class,
                withSettings().extraInterfaces(IaijutsuServerPlayerAccessor.class));
        when(spawnProtected.getAbilities()).thenReturn(new Abilities());
        when(((IaijutsuServerPlayerAccessor) spawnProtected).goose_curios$getSpawnInvulnerableTime()).thenReturn(40);
        assertTrue(IaijutsuPenetrationHandler.isTargetProtected(spawnProtected, playerSrc, policy));

        // 3. PvP 关闭或同队不可伤害玩家（!canHarmPlayer）受保护；允许 PvP 且无无敌则不保护
        ServerPlayer pvpPlayer = mock(ServerPlayer.class,
                withSettings().extraInterfaces(IaijutsuServerPlayerAccessor.class));
        when(pvpPlayer.getAbilities()).thenReturn(new Abilities());
        when(((IaijutsuServerPlayerAccessor) pvpPlayer).goose_curios$getSpawnInvulnerableTime()).thenReturn(0);
        when(pvpPlayer.canHarmPlayer(attacker)).thenReturn(false);
        assertTrue(IaijutsuPenetrationHandler.isTargetProtected(pvpPlayer, playerSrc, policy));
        when(pvpPlayer.canHarmPlayer(attacker)).thenReturn(true);
        assertFalse(IaijutsuPenetrationHandler.isTargetProtected(pvpPlayer, playerSrc, policy));

        // 4. 友方实体（isAlliedTo）与归属宠物/召唤物（OwnableEntity）受保护
        Monster alliedMob = mock(Monster.class);
        doReturn(EntityType.ZOMBIE).when(alliedMob).getType();
        when(alliedMob.isAlliedTo(attacker)).thenReturn(true);
        assertTrue(IaijutsuPenetrationHandler.isTargetProtected(alliedMob, playerSrc, policy));

        Mob ownedPet = mock(Mob.class, withSettings().extraInterfaces(OwnableEntity.class));
        doReturn(EntityType.WOLF).when(ownedPet).getType();
        when(((OwnableEntity) ownedPet).getOwnerUUID()).thenReturn(attackerUuid);
        assertTrue(IaijutsuPenetrationHandler.isTargetProtected(ownedPet, playerSrc, policy));

        when(((OwnableEntity) ownedPet).getOwnerUUID()).thenReturn(UUID.randomUUID());
        assertFalse(IaijutsuPenetrationHandler.isTargetProtected(ownedPet, playerSrc, policy));
    }

    @Test
    void residualRunsBeforeDeathClampsOverkillAndRespectsTotemOfUndying() {
        ServerLevel level = mock(ServerLevel.class);
        when(level.isClientSide()).thenReturn(false);

        ServerPlayer attacker = mock(ServerPlayer.class);
        DamageSource perfectSrc = mock(DamageSource.class);
        when(perfectSrc.getEntity()).thenReturn(attacker);
        IaijutsuPenetrationHandler.setTestPolicyOverride(PenetrationPolicy.defaults());
        IaijutsuPenetrationHandler.setTestGradeResolver(src -> src == perfectSrc ? GuardGrade.PERFECT_GUARD : GuardGrade.NONE);

        // 1. applyResidualHealthDelta 致命扣血前必须尊重不死图腾（checkTotemDeathProtection 返回 true 时绝不调用 die）
        float[] totemHp = {10.0F};
        LivingEntity totemHolder = mock(LivingEntity.class,
                withSettings().extraInterfaces(LivingEntityPenetrationAccessor.class));
        when(totemHolder.isAlive()).thenAnswer(inv -> totemHp[0] > 0.0F);
        when(totemHolder.isRemoved()).thenReturn(false);
        when(totemHolder.getHealth()).thenAnswer(inv -> totemHp[0]);
        doAnswer(inv -> {
            totemHp[0] = inv.getArgument(0);
            return null;
        }).when(totemHolder).setHealth(anyFloat());
        when(((LivingEntityPenetrationAccessor) totemHolder).goose_curios$invokeCheckTotemDeathProtection(perfectSrc))
                .thenAnswer(inv -> {
                    totemHp[0] = 1.0F;
                    return true;
                });

        assertTrue(IaijutsuPenetrationHandler.applyResidualHealthDelta(totemHolder, perfectSrc, 50.0F, true));
        assertEquals(1.0F, totemHp[0], 1.0E-4F);
        verify(totemHolder, never()).die(any());

        // 2. 多阶段 Boss 一阶段剩 20 血承受 500 溢出伤：在 actuallyHurt 后、die() 二阶段满血复活至 500 时，hurt() 返回后绝不二次补伤秒杀二阶段
        float[] phaseBossHp = {20.0F};
        Monster phaseBoss = mock(Monster.class);
        when(phaseBoss.level()).thenReturn(level);
        when(phaseBoss.isAlive()).thenAnswer(inv -> phaseBossHp[0] > 0.0F);
        when(phaseBoss.getHealth()).thenAnswer(inv -> phaseBossHp[0]);
        when(phaseBoss.getAbsorptionAmount()).thenReturn(0.0F);
        when(phaseBoss.getActiveEffectsMap()).thenReturn(new HashMap<>());
        doReturn(EntityType.ZOMBIE).when(phaseBoss).getType();
        doAnswer(inv -> {
            phaseBossHp[0] = inv.getArgument(0);
            return null;
        }).when(phaseBoss).setHealth(anyFloat());
        when(phaseBoss.hurt(eq(perfectSrc), anyFloat())).thenAnswer(inv -> {
            IaijutsuPenetrationHandler.onLivingHurtHead(phaseBoss, perfectSrc, 500.0F);
            IaijutsuPenetrationHandler.onActuallyHurtHead(phaseBoss, perfectSrc);
            IaijutsuPenetrationHandler.onForgeLivingDamageHead(phaseBoss, perfectSrc);
            IaijutsuPenetrationHandler.onForgeLivingDamageReturn(phaseBoss, perfectSrc, 500.0F);
            // 模拟限伤截断为仅扣 5（剩 15），onActuallyHurtReturn 应按 min(20, 500) = 20 补齐至 0（且不抢先调 die）
            phaseBoss.setHealth(15.0F);
            IaijutsuPenetrationHandler.onActuallyHurtReturn(phaseBoss, perfectSrc);
            assertEquals(0.0F, phaseBossHp[0], 1.0E-4F);
            verify(phaseBoss, never()).die(any());
            // 模拟随后原版 LivingEntity.hurt() 触发二阶段复活回满 500 HP
            phaseBossHp[0] = 500.0F;
            IaijutsuPenetrationHandler.onLivingHurtReturn(phaseBoss, perfectSrc);
            return true;
        });

        assertTrue(IaijutsuPenetrationHandler.dispatchHurt(phaseBoss, perfectSrc, 500.0F));
        assertEquals(500.0F, phaseBossHp[0], 1.0E-4F,
                "Phase-2 boss revived during hurt() must never be nuked by post-hurt residual");
    }

    @Test
    void phaseLockAtOneHpOrBossPhaseHealAbortsResidualFallback() {
        ServerLevel level = mock(ServerLevel.class);
        when(level.isClientSide()).thenReturn(false);
        DamageSource perfectSrc = mock(DamageSource.class);
        Entity counterEnt = mock(Entity.class);
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("goose_curios_iaijutsu_sa_counter", true);
        tag.putBoolean("goose_curios_iaijutsu_sa_crit", true);
        when(counterEnt.getPersistentData()).thenReturn(tag);
        when(perfectSrc.getDirectEntity()).thenReturn(counterEnt);

        IaijutsuPenetrationHandler.setTestPolicyOverride(PenetrationPolicy.defaults());

        // Case A: Boss 在 setHealth 时强制锁血 1.0F（如二阶段演出锁 1 血），补伤兜底不得越权击穿 1 血锁！
        float[] hpLock = {50.0F};
        Monster lockedBoss = mock(Monster.class);
        when(lockedBoss.level()).thenReturn(level);
        when(lockedBoss.isAlive()).thenAnswer(inv -> hpLock[0] > 0.0F);
        when(lockedBoss.getHealth()).thenAnswer(inv -> hpLock[0]);
        when(lockedBoss.getAbsorptionAmount()).thenReturn(0.0F);
        when(lockedBoss.getActiveEffectsMap()).thenReturn(new HashMap<>());
        doReturn(EntityType.ZOMBIE).when(lockedBoss).getType();
        doAnswer(inv -> {
            float requested = inv.getArgument(0);
            hpLock[0] = Math.max(1.0F, requested);
            return null;
        }).when(lockedBoss).setHealth(anyFloat());
        when(lockedBoss.hurt(eq(perfectSrc), anyFloat())).thenAnswer(inv -> {
            IaijutsuPenetrationHandler.onLivingHurtHead(lockedBoss, perfectSrc, 300.0F);
            IaijutsuPenetrationHandler.onActuallyHurtHead(lockedBoss, perfectSrc);
            IaijutsuPenetrationHandler.onForgeLivingDamageHead(lockedBoss, perfectSrc);
            IaijutsuPenetrationHandler.onForgeLivingDamageReturn(lockedBoss, perfectSrc, 300.0F);
            lockedBoss.setHealth(hpLock[0] - 300.0F); // clamped to 1.0F by boss phase lock!
            IaijutsuPenetrationHandler.onActuallyHurtReturn(lockedBoss, perfectSrc);
            IaijutsuPenetrationHandler.onLivingHurtReturn(lockedBoss, perfectSrc);
            return true;
        });

        assertTrue(IaijutsuPenetrationHandler.dispatchHurt(lockedBoss, perfectSrc, 300.0F));
        assertEquals(1.0F, hpLock[0], 1.0E-4F,
                "1 HP phase lock must be respected by residual fallback");

        // Case B: Boss 在 setHealth 期间触发换阶段回血（curHp > preSetHealth），补伤兜底不得倒扣回满的二阶段血量
        float[] hpHeal = {20.0F};
        Monster healingBoss = mock(Monster.class);
        when(healingBoss.level()).thenReturn(level);
        when(healingBoss.isAlive()).thenReturn(true);
        when(healingBoss.getHealth()).thenAnswer(inv -> hpHeal[0]);
        when(healingBoss.getAbsorptionAmount()).thenReturn(0.0F);
        when(healingBoss.getActiveEffectsMap()).thenReturn(new HashMap<>());
        doReturn(EntityType.ZOMBIE).when(healingBoss).getType();
        doAnswer(inv -> {
            float requested = inv.getArgument(0);
            if (requested <= 0.0F) {
                hpHeal[0] = 400.0F; // boss heals for phase 2!
            } else {
                hpHeal[0] = requested;
            }
            return null;
        }).when(healingBoss).setHealth(anyFloat());
        when(healingBoss.hurt(eq(perfectSrc), anyFloat())).thenAnswer(inv -> {
            IaijutsuPenetrationHandler.onLivingHurtHead(healingBoss, perfectSrc, 200.0F);
            IaijutsuPenetrationHandler.onActuallyHurtHead(healingBoss, perfectSrc);
            IaijutsuPenetrationHandler.onForgeLivingDamageHead(healingBoss, perfectSrc);
            IaijutsuPenetrationHandler.onForgeLivingDamageReturn(healingBoss, perfectSrc, 200.0F);
            healingBoss.setHealth(hpHeal[0] - 200.0F); // heals to 400.0F!
            IaijutsuPenetrationHandler.onActuallyHurtReturn(healingBoss, perfectSrc);
            IaijutsuPenetrationHandler.onLivingHurtReturn(healingBoss, perfectSrc);
            return true;
        });

        assertTrue(IaijutsuPenetrationHandler.dispatchHurt(healingBoss, perfectSrc, 200.0F));
        assertEquals(400.0F, hpHeal[0], 1.0E-4F,
                "Boss phase transition heal inside setHealth must abort residual fallback");
    }

    @Test
    void goetyApostleInvulHooksHandleNormalHitsBypassReentrancyAndLeakCleanupWithoutNpe() {
        ServerLevel level = mock(ServerLevel.class);
        when(level.isClientSide()).thenReturn(false);

        Monster apostleA = mock(Monster.class);
        when(apostleA.level()).thenReturn(level);
        doReturn(EntityType.ZOMBIE).when(apostleA).getType();

        Monster apostleB = mock(Monster.class);
        when(apostleB.level()).thenReturn(level);
        doReturn(EntityType.ZOMBIE).when(apostleB).getType();

        DamageSource normalSrc = mock(DamageSource.class);
        DamageSource perfectSrc = mock(DamageSource.class);

        IaijutsuPenetrationHandler.setTestPolicyOverride(PenetrationPolicy.defaults());
        IaijutsuPenetrationHandler.setTestGradeResolver(src -> src == perfectSrc ? GuardGrade.PERFECT_GUARD : GuardGrade.NONE);

        // 1. 普通攻击（如女仆近战/法术攻击使徒）：严禁向 ArrayDeque 压入 null 抛出 NPE，且不得篡改无敌帧
        assertFalse(IaijutsuPenetrationHandler.onGoetyApostleHurtHead(apostleA, normalSrc, 12, 7));
        assertDoesNotThrow(() -> IaijutsuPenetrationHandler.onGoetyApostleActuallyHurtHead(apostleA, normalSrc, 12, 7));
        assertNull(IaijutsuPenetrationHandler.onGoetyApostleActuallyHurtReturn(apostleA));
        assertNull(IaijutsuPenetrationHandler.onGoetyApostleHurtReturn(apostleA));

        // 2. 完整穿透攻击：hurt 暂存 {moddedInvul, obsidianInvul}，actuallyHurt 防 20t 反噬，返回后逐层精确恢复
        assertTrue(IaijutsuPenetrationHandler.onGoetyApostleHurtHead(apostleA, perfectSrc, 14, 9));
        IaijutsuPenetrationHandler.onGoetyApostleActuallyHurtHead(apostleA, perfectSrc, 0, 0);
        int[] savedActually = IaijutsuPenetrationHandler.onGoetyApostleActuallyHurtReturn(apostleA);
        assertArrayEquals(new int[]{0, 0}, savedActually);
        int[] savedHurt = IaijutsuPenetrationHandler.onGoetyApostleHurtReturn(apostleA);
        assertArrayEquals(new int[]{14, 9}, savedHurt);

        // 3. 重入场景：外层穿透命中使徒 A 期间，内层触发同一使徒 A 与另一使徒 B 的普通伤害，不得提前弹出外层快照
        assertTrue(IaijutsuPenetrationHandler.onGoetyApostleHurtHead(apostleA, perfectSrc, 18, 6));
        assertFalse(IaijutsuPenetrationHandler.onGoetyApostleHurtHead(apostleA, normalSrc, 0, 0));
        assertFalse(IaijutsuPenetrationHandler.onGoetyApostleHurtHead(apostleB, normalSrc, 5, 3));
        assertNull(IaijutsuPenetrationHandler.onGoetyApostleHurtReturn(apostleB));
        assertNull(IaijutsuPenetrationHandler.onGoetyApostleHurtReturn(apostleA));
        assertArrayEquals(new int[]{18, 6}, IaijutsuPenetrationHandler.onGoetyApostleHurtReturn(apostleA));
        assertNull(IaijutsuPenetrationHandler.onGoetyApostleHurtReturn(apostleA));

        // 4. 外层普通命中 -> 内层穿透命中：内层独立恢复，外层返回不误弹
        assertFalse(IaijutsuPenetrationHandler.onGoetyApostleHurtHead(apostleA, normalSrc, 10, 4));
        assertTrue(IaijutsuPenetrationHandler.onGoetyApostleHurtHead(apostleA, perfectSrc, 10, 4));
        assertArrayEquals(new int[]{10, 4}, IaijutsuPenetrationHandler.onGoetyApostleHurtReturn(apostleA));
        assertNull(IaijutsuPenetrationHandler.onGoetyApostleHurtReturn(apostleA));

        // 5. 异常中断兜底：cleanupLeakedThreadLocals 必须清理残留使徒栈帧
        assertTrue(IaijutsuPenetrationHandler.onGoetyApostleHurtHead(apostleA, perfectSrc, 20, 11));
        IaijutsuPenetrationHandler.onGoetyApostleActuallyHurtHead(apostleA, perfectSrc, 0, 0);
        IaijutsuPenetrationHandler.cleanupLeakedThreadLocals();
        assertNull(IaijutsuPenetrationHandler.onGoetyApostleHurtReturn(apostleA));
        assertNull(IaijutsuPenetrationHandler.onGoetyApostleActuallyHurtReturn(apostleA));
    }

    @Test
    void nestedThreadLocalStacksStayBalancedAndProxyWearerProtectsOwnerSelfAndReflection() {
        ServerLevel level = mock(ServerLevel.class);
        when(level.isClientSide()).thenReturn(false);

        DamageSource perfectSrc = mock(DamageSource.class);
        DamageSource normalSrc = mock(DamageSource.class);
        IaijutsuPenetrationHandler.setTestPolicyOverride(PenetrationPolicy.defaults());
        IaijutsuPenetrationHandler.setTestGradeResolver(src -> src == perfectSrc ? GuardGrade.PERFECT_GUARD : GuardGrade.NONE);

        // 1. 嵌套 onLivingHurtHead / Return 与 onMagicAbsorbHead / Return 不得提前弹出外层帧或恢复抗性
        MobEffectInstance tempRes = new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 100, 3);
        Map<MobEffect, MobEffectInstance> effects = new HashMap<>();
        effects.put(MobEffects.DAMAGE_RESISTANCE, tempRes);
        Monster boss = mock(Monster.class);
        when(boss.level()).thenReturn(level);
        when(boss.isAlive()).thenReturn(true);
        when(boss.getActiveEffectsMap()).thenReturn(effects);
        doReturn(EntityType.ZOMBIE).when(boss).getType();

        IaijutsuPenetrationHandler.onLivingHurtHead(boss, perfectSrc, 100.0F);
        IaijutsuPenetrationHandler.onLivingHurtHead(boss, perfectSrc, 50.0F);
        IaijutsuPenetrationHandler.onLivingHurtReturn(boss, perfectSrc);
        assertTrue(IaijutsuPenetrationHandler.shouldInjectDamageTag(perfectSrc, DamageTypeTags.BYPASSES_INVULNERABILITY),
                "Inner re-entrant hurt return must not pop outer HurtFrame");

        IaijutsuPenetrationHandler.onMagicAbsorbHead(boss, perfectSrc);
        assertNull(effects.get(MobEffects.DAMAGE_RESISTANCE));
        IaijutsuPenetrationHandler.onMagicAbsorbHead(boss, normalSrc);
        IaijutsuPenetrationHandler.onMagicAbsorbReturn(boss);
        assertNull(effects.get(MobEffects.DAMAGE_RESISTANCE),
                "Inner nested getDamageAfterMagicAbsorb return must not restore outer stripped resistance prematurely");
        IaijutsuPenetrationHandler.onMagicAbsorbReturn(boss);
        assertSame(tempRes, effects.get(MobEffects.DAMAGE_RESISTANCE));
        IaijutsuPenetrationHandler.onLivingHurtReturn(boss, perfectSrc);

        // 2. 嵌套 Player.hurt：外层受保护 -> 内层非保护返回不得提前解除外层保护
        ServerPlayer survival = mock(ServerPlayer.class);
        ServerPlayer pvpAttacker = mock(ServerPlayer.class);
        when(survival.level()).thenReturn(level);
        when(survival.getAbilities()).thenReturn(new Abilities());
        when(survival.canHarmPlayer(pvpAttacker)).thenReturn(false);
        DamageSource pvpSrc = mock(DamageSource.class);
        when(pvpSrc.getEntity()).thenReturn(pvpAttacker);

        IaijutsuPenetrationHandler.onLivingHurtHead(boss, perfectSrc, 100.0F);
        IaijutsuPenetrationHandler.onPlayerHurtHead(survival, pvpSrc);
        assertFalse(IaijutsuPenetrationHandler.shouldInjectDamageTag(perfectSrc, DamageTypeTags.BYPASSES_INVULNERABILITY));
        IaijutsuPenetrationHandler.onPlayerHurtHead(survival, normalSrc);
        IaijutsuPenetrationHandler.onPlayerHurtReturn(survival);
        assertFalse(IaijutsuPenetrationHandler.shouldInjectDamageTag(perfectSrc, DamageTypeTags.BYPASSES_INVULNERABILITY),
                "Inner unprotected Player.hurt return must not pop outer protected Player.hurt guard");
        IaijutsuPenetrationHandler.onPlayerHurtReturn(survival);
        assertTrue(IaijutsuPenetrationHandler.shouldInjectDamageTag(perfectSrc, DamageTypeTags.BYPASSES_INVULNERABILITY));
        IaijutsuPenetrationHandler.onLivingHurtReturn(boss, perfectSrc);

        // 3. 女仆 FakePlayer 代理归属穿透保护：保护女仆自身、主人与同主同伴，且反伤保命可识别代理反击帧
        UUID ownerUuid = UUID.randomUUID();
        UUID maidUuid = UUID.randomUUID();
        UUID proxyUuid = UUID.randomUUID();
        ServerPlayer owner = mock(ServerPlayer.class);
        when(owner.getUUID()).thenReturn(ownerUuid);
        when(owner.getAbilities()).thenReturn(new Abilities());
        when(owner.canHarmPlayer(any())).thenReturn(true);

        Mob maid = mock(Mob.class, withSettings().extraInterfaces(OwnableEntity.class));
        when(maid.getUUID()).thenReturn(maidUuid);
        when(maid.level()).thenReturn(level);
        when(maid.isAlive()).thenReturn(true);
        doReturn(EntityType.WOLF).when(maid).getType();
        when(((OwnableEntity) maid).getOwnerUUID()).thenReturn(ownerUuid);

        ServerPlayer proxy = mock(ServerPlayer.class);
        when(proxy.getUUID()).thenReturn(proxyUuid);
        when(proxy.level()).thenReturn(level);

        IaijutsuEventHandler.registerProxyEntity(proxy, maid);
        try {
            DamageSource proxyPerfectSrc = mock(DamageSource.class);
            when(proxyPerfectSrc.getEntity()).thenReturn(proxy);
            IaijutsuPenetrationHandler.setTestGradeResolver(src -> src == proxyPerfectSrc ? GuardGrade.PERFECT_GUARD : GuardGrade.NONE);

            assertTrue(IaijutsuPenetrationHandler.isTargetProtected(maid, proxyPerfectSrc, PenetrationPolicy.defaults()),
                    "Proxy counter SA must protect canonical wearer (maid)");
            assertTrue(IaijutsuPenetrationHandler.isTargetProtected(owner, proxyPerfectSrc, PenetrationPolicy.defaults()),
                    "Proxy counter SA must protect canonical wearer's owner");

            IaijutsuPenetrationHandler.onLivingHurtHead(boss, proxyPerfectSrc, 100.0F);
            assertTrue(IaijutsuPenetrationHandler.isLivingInReflectionGuard(maid, mock(DamageSource.class)),
                    "Canonical maid must receive reflection guard during her proxy's counter SA frame");
            IaijutsuPenetrationHandler.onLivingHurtReturn(boss, proxyPerfectSrc);
        } finally {
            IaijutsuEventHandler.clearExternalWearer(maid);
        }
    }
}
