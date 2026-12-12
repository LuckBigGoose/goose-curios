package com.luckgoose.goosecurios.event;

import com.Polarice3.Goety.api.items.magic.IFocus;
import com.Polarice3.Goety.api.items.magic.IWand;
import com.Polarice3.Goety.api.magic.IChargingSpell;
import com.Polarice3.Goety.api.magic.ISpell;
import com.Polarice3.Goety.api.magic.SpellType;
import com.Polarice3.Goety.common.entities.projectiles.GroundProjectile;
import com.Polarice3.Goety.common.entities.projectiles.ScatterMine;
import com.Polarice3.Goety.common.entities.projectiles.SpellEntity;
import com.Polarice3.Goety.common.entities.util.AbstractTrap;
import com.Polarice3.Goety.common.items.magic.DarkWand;
import com.Polarice3.Goety.common.magic.Spell;
import com.Polarice3.Goety.common.magic.SpellStat;
import com.Polarice3.Goety.utils.NoKnockBackDamageSource;
import com.luckgoose.goosecurios.config.NineCalamitiesConfig;
import com.luckgoose.goosecurios.event.NineCalamitiesFormationMath.FloatingSlotPose;
import com.luckgoose.goosecurios.event.NineCalamitiesFormationMath.HotbarWandCandidate;
import com.luckgoose.goosecurios.mixin.LivingEntityAccessor;
import com.luckgoose.goosecurios.network.CurioConfigSyncPacket;
import com.luckgoose.goosecurios.network.NineCalamitiesFloatingWandsSyncPacket;
import com.luckgoose.goosecurios.network.NineCalamitiesFloatingWandsSyncPacket.FloatingWandEntry;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class NineCalamitiesVolleyTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void selectUniqueSecondaryWandsEnforcesUniqueWandAndUniqueFocusIncludingMainHand() {
        List<HotbarWandCandidate> candidates = List.of(
                new HotbarWandCandidate(0, "goety:necro_staff", "goety:soul_bolt_focus", true, false, 0), // 主手槽本身，跳过
                new HotbarWandCandidate(1, "goety:necro_staff", "goety:fireball_focus", true, false, 20), // 与主手同魔杖，拒绝
                new HotbarWandCandidate(2, "goety:frost_staff", "goety:soul_bolt_focus", true, false, 15), // 与主手同聚晶，拒绝
                new HotbarWandCandidate(3, "goety:frost_staff", "goety:ice_spike_focus", true, false, 25), // 通过 #1
                new HotbarWandCandidate(4, "goety:storm_staff", "goety:ice_spike_focus", true, false, 30), // 与槽3同聚晶，拒绝
                new HotbarWandCandidate(5, "goety:storm_staff", "goety:shocking_focus", true, true, 10),   // 冷却中，拒绝
                new HotbarWandCandidate(6, "goety:nether_staff", "goety:fireball_focus", true, false, 40), // 通过 #2
                new HotbarWandCandidate(7, "goety:void_staff", "goety:blink_focus", true, false, 0),       // 黑名单聚晶，拒绝
                new HotbarWandCandidate(8, "goety:wild_staff", null, false, false, 0),                     // 无聚晶，拒绝
                new HotbarWandCandidate(9, "goety:abyss_staff", "goety:tidal_focus", true, false, 35)      // 背包槽位(>=9)，忽略
        );

        List<HotbarWandCandidate> selected = NineCalamitiesFormationMath.selectUniqueSecondaryWands(
                0,
                "goety:necro_staff",
                "goety:soul_bolt_focus",
                candidates,
                9,
                Set.of("goety:blink_focus")
        );

        assertEquals(2, selected.size());
        assertEquals(3, selected.get(0).hotbarSlot());
        assertEquals(6, selected.get(1).hotbarSlot());
    }

    @Test
    void selectUniqueSecondaryWandsCapsAtMaxWandsMinusOne() {
        List<HotbarWandCandidate> candidates = List.of(
                new HotbarWandCandidate(1, "goety:w1", "goety:f1", true, false, 10),
                new HotbarWandCandidate(2, "goety:w2", "goety:f2", true, false, 20),
                new HotbarWandCandidate(3, "goety:w3", "goety:f3", true, false, 30),
                new HotbarWandCandidate(4, "goety:w4", "goety:f4", true, false, 40)
        );
        List<HotbarWandCandidate> selected = NineCalamitiesFormationMath.selectUniqueSecondaryWands(
                0, "goety:w0", "goety:f0", candidates, 3, Set.of()
        );
        assertEquals(2, selected.size());
        assertEquals(1, selected.get(0).hotbarSlot());
        assertEquals(2, selected.get(1).hotbarSlot());
    }

    @Test
    void computeMaxChantTicksUsesHighestIncludingMainHand() {
        assertEquals(40, NineCalamitiesFormationMath.computeMaxChantTicks(0, List.of(10, 40, 20)));
        assertEquals(60, NineCalamitiesFormationMath.computeMaxChantTicks(60, List.of(15, 35)));
        assertEquals(0, NineCalamitiesFormationMath.computeMaxChantTicks(0, List.of(0, 0)));
    }

    @Test
    void floatingFormationPlacesWandsSymmetricallyBehindPlayerAndThrustsOnRecoil() {
        Vec3 playerPos = new Vec3(0.0D, 64.0D, 0.0D);
        Vec3 lookSouth = new Vec3(0.0D, 0.0D, 1.0D); // yaw=0 朝向 +Z，背后为 -Z

        FloatingSlotPose single = NineCalamitiesFormationMath.computeFloatingPose(
                playerPos, 0.0F, false, 0, 1, 0.0F, 0.0F, 0.0F, lookSouth
        );
        assertEquals(0.0F, single.fanAngleDeg(), 1.0E-4F);
        assertTrue(single.worldPos().z < 0.0D, "Single floating wand must be behind player (-Z)");
        assertEquals(0.0D, single.worldPos().x, 1.0E-4D);

        FloatingSlotPose left = NineCalamitiesFormationMath.computeFloatingPose(
                playerPos, 0.0F, false, 0, 4, 0.0F, 0.0F, 0.0F, lookSouth
        );
        FloatingSlotPose right = NineCalamitiesFormationMath.computeFloatingPose(
                playerPos, 0.0F, false, 3, 4, 0.0F, 0.0F, 0.0F, lookSouth
        );
        assertEquals(-left.fanAngleDeg(), right.fanAngleDeg(), 1.0E-4F);
        assertEquals(-left.worldPos().x, right.worldPos().x, 1.0E-4D);
        assertEquals(left.worldPos().z, right.worldPos().z, 1.0E-4D);

        FloatingSlotPose recoiling = NineCalamitiesFormationMath.computeFloatingPose(
                playerPos, 0.0F, false, 0, 1, 0.0F, 1.0F, 0.5F, lookSouth
        );
        assertTrue(recoiling.worldPos().z > single.worldPos().z, "Recoil and chant should push wand forward along lookDir");
    }

    @Test
    void damageScalingApplies100PercentToMainHandAnd50PercentToSecondaryStackedWithOriginalBonuses() {
        ServerPlayer player = mock(ServerPlayer.class);
        Level level = mock(Level.class);
        when(level.isClientSide()).thenReturn(false);
        when(level.getGameTime()).thenReturn(500L);
        when(player.level()).thenReturn(level);
        when(player.getUUID()).thenReturn(UUID.randomUUID());
        when(player.getPersistentData()).thenReturn(new CompoundTag());

        ItemStack mainWand = mock(ItemStack.class);
        when(mainWand.isEmpty()).thenReturn(false);
        when(mainWand.getItem()).thenReturn(mock(DarkWand.class));
        when(player.getMainHandItem()).thenReturn(mainWand);

        Inventory inv = mock(Inventory.class);
        when(player.getInventory()).thenReturn(inv);

        Projectile secondaryProj = mock(Projectile.class);
        UUID projUuid = UUID.randomUUID();
        when(secondaryProj.getUUID()).thenReturn(projUuid);
        when(secondaryProj.getOwner()).thenReturn(player);
        when(secondaryProj.getPersistentData()).thenReturn(new CompoundTag());

        LivingEntity victim = mock(LivingEntity.class);
        when(victim.getUUID()).thenReturn(UUID.randomUUID());

        DamageSource mainSource = mock(DamageSource.class);
        when(mainSource.getEntity()).thenReturn(player);
        when(mainSource.getDirectEntity()).thenReturn(player);

        DamageSource secondarySource = mock(DamageSource.class);
        when(secondarySource.getEntity()).thenReturn(player);
        when(secondarySource.getDirectEntity()).thenReturn(secondaryProj);

        NineCalamitiesEventHandler handler = new NineCalamitiesEventHandler();
        handler.tagSecondaryEntity(secondaryProj, player.getUUID(), 0.5F, 42L);

        NineCalamitiesConfig.Params params = new NineCalamitiesConfig.Params(
                9, 20.0D, 0.0D, 0.0D, 0.0D, 100, 1.0D, 0.5D, 1.0D, Set.of()
        );
        try (var handlerStatic = mockStatic(NineCalamitiesEventHandler.class, CALLS_REAL_METHODS)) {
            handlerStatic.when(() -> NineCalamitiesEventHandler.hasNineCalamitiesRing(player)).thenReturn(true);
            handlerStatic.when(() -> NineCalamitiesEventHandler.paramsFor(player)).thenReturn(params);
            handlerStatic.when(() -> NineCalamitiesEventHandler.getWandTypeCount(player, params)).thenReturn(2); // +40% 基础增伤

            LivingDamageEvent mainDamage = new LivingDamageEvent(victim, mainSource, 100.0F);
            handler.onLivingDamage(mainDamage);
            // 原效果 +40% 保留叠加，主手 100% -> 140.0
            assertEquals(140.0F, mainDamage.getAmount(), 1.0E-3F);

            LivingDamageEvent secDamage = new LivingDamageEvent(victim, secondarySource, 100.0F);
            handler.onLivingDamage(secDamage);
            // 原效果 +40% 保留叠加，副魔杖 50% -> 70.0
            assertEquals(70.0F, secDamage.getAmount(), 1.0E-3F);
        }

        // 副魔杖召唤物（source.getEntity() 为召唤物本身）同样按 50% 结算
        LivingEntity summon = mock(LivingEntity.class);
        when(summon.getUUID()).thenReturn(UUID.randomUUID());
        when(summon.getPersistentData()).thenReturn(new CompoundTag());
        handler.tagSecondaryEntity(summon, player.getUUID(), 0.5F, 99L);

        DamageSource summonSource = mock(DamageSource.class);
        when(summonSource.getEntity()).thenReturn(summon);
        when(summonSource.getDirectEntity()).thenReturn(summon);

        LivingDamageEvent summonDamage = new LivingDamageEvent(victim, summonSource, 40.0F);
        handler.onLivingDamage(summonDamage);
        assertEquals(20.0F, summonDamage.getAmount(), 1.0E-3F);
    }

    @Test
    void perWandInvulnerabilityIsolatesDistinctWandsWhilePreservingSingleWandAndExternalIFrames() {
        NineCalamitiesEventHandler.clearHurtSoundThrottles();
        NineCalamitiesEventHandler.clearInvulnerabilityStates();
        try {
            ServerPlayer player = mock(ServerPlayer.class);
            Level level = mock(Level.class);
            when(level.isClientSide()).thenReturn(false);
            long[] tick = {100L};
            when(level.getGameTime()).thenAnswer(inv -> tick[0]);
            when(player.level()).thenReturn(level);
            when(player.getUUID()).thenReturn(UUID.randomUUID());
            when(player.getPersistentData()).thenReturn(new CompoundTag());

            ItemStack mainWand = mock(ItemStack.class);
            when(mainWand.isEmpty()).thenReturn(false);
            when(mainWand.getItem()).thenReturn(mock(DarkWand.class));
            when(player.getMainHandItem()).thenReturn(mainWand);

            LivingEntity victim = mock(LivingEntity.class, withSettings().extraInterfaces(LivingEntityAccessor.class));
            when(victim.getUUID()).thenReturn(UUID.randomUUID());
            when(victim.level()).thenReturn(level);
            float[] lastHurt = {0.0F};
            LivingEntityAccessor lastHurtAcc = (LivingEntityAccessor) victim;
            when(lastHurtAcc.goose_curios$getLastHurt()).thenAnswer(inv -> lastHurt[0]);
            doAnswer(inv -> {
                lastHurt[0] = inv.getArgument(0);
                return null;
            }).when(lastHurtAcc).goose_curios$setLastHurt(anyFloat());

            NineCalamitiesEventHandler handler = new NineCalamitiesEventHandler();
            DamageSource mainSource = mock(DamageSource.class);
            when(mainSource.getEntity()).thenReturn(player);
            when(mainSource.getDirectEntity()).thenReturn(player);

            // 副魔杖 #1（通道 A）与 副魔杖 #2（通道 B）
            Projectile secProjA = mock(Projectile.class);
            when(secProjA.getUUID()).thenReturn(UUID.randomUUID());
            when(secProjA.getOwner()).thenReturn(player);
            when(secProjA.getPersistentData()).thenReturn(new CompoundTag());
            long channelA = NineCalamitiesVolleyManager.stableWandChannelKey("goety:frost_staff");
            handler.tagSecondaryEntity(secProjA, player.getUUID(), 0.5F, channelA);
            DamageSource secSourceA = mock(DamageSource.class);
            when(secSourceA.getEntity()).thenReturn(player);
            when(secSourceA.getDirectEntity()).thenReturn(secProjA);

            // Goety NoKnockBackDamageSource（副魔杖 #2 寒冰花束/火柱：getEntity() 为 null，direct 为非 Projectile 实体）
            GroundProjectile iceBouquet = mock(GroundProjectile.class);
            when(iceBouquet.getUUID()).thenReturn(UUID.randomUUID());
            when(iceBouquet.getOwner()).thenReturn(player);
            when(iceBouquet.getPersistentData()).thenReturn(new CompoundTag());
            long channelB = NineCalamitiesVolleyManager.stableWandChannelKey("goety:nether_staff");
            handler.tagSecondaryEntity(iceBouquet, player.getUUID(), 0.5F, channelB);
            @SuppressWarnings("unchecked")
            Holder<DamageType> magicHolder = mock(Holder.class);
            NoKnockBackDamageSource noKbSource = new NoKnockBackDamageSource(magicHolder, iceBouquet, player);

            // 召唤物与非 Projectile 法术实体归属解析
            LivingEntity summonMob = mock(LivingEntity.class);
            NoKnockBackDamageSource summonNoKb = new NoKnockBackDamageSource(magicHolder, summonMob, player);
            DamageSource summonTagSource = mock(DamageSource.class);
            when(summonTagSource.is(NineCalamitiesEventHandler.GOETY_SUMMON_DAMAGE_TYPE)).thenReturn(true);
            when(summonTagSource.getEntity()).thenReturn(player);

            SpellEntity spellCloud = mock(SpellEntity.class);
            when(spellCloud.getOwner()).thenReturn(player);
            DamageSource cloudSource = mock(DamageSource.class);
            when(cloudSource.getDirectEntity()).thenReturn(spellCloud);

            AbstractTrap trap = mock(AbstractTrap.class);
            when(trap.getOwner()).thenReturn(player);
            DamageSource trapSource = mock(DamageSource.class);
            when(trapSource.getDirectEntity()).thenReturn(trap);

            assertSame(player, NineCalamitiesEventHandler.resolveDamagePlayer(noKbSource));
            assertSame(player, NineCalamitiesEventHandler.resolveDamagePlayer(cloudSource));
            assertSame(player, NineCalamitiesEventHandler.resolveDamagePlayer(trapSource));
            assertNull(NineCalamitiesEventHandler.resolveDamagePlayer(summonNoKb));
            assertNull(NineCalamitiesEventHandler.resolveDamagePlayer(summonTagSource));

            try (var handlerStatic = mockStatic(NineCalamitiesEventHandler.class, CALLS_REAL_METHODS)) {
                handlerStatic.when(() -> NineCalamitiesEventHandler.hasNineCalamitiesRing(player)).thenReturn(true);

                // 1. 外部无敌帧（岩浆/队友伤害导致目标 invulnerableTime=18，近 10 tick 无九魔命中）：绝不越权清零
                victim.invulnerableTime = 18;
                LivingAttackEvent extEvt = new LivingAttackEvent(victim, mainSource, 10.0F);
                handler.onLivingAttackBypassInvul(extEvt);
                assertEquals(18, victim.invulnerableTime);
                assertFalse(extEvt.isCanceled());

                // 2. t=100 首击（无敌帧为 0）：主手 20 伤害命中，记入主手通道
                victim.invulnerableTime = 0;
                LivingAttackEvent mainHit1 = new LivingAttackEvent(victim, mainSource, 20.0F);
                handler.onLivingAttackBypassInvul(mainHit1);
                assertFalse(mainHit1.isCanceled());
                victim.invulnerableTime = 20;
                lastHurt[0] = 20.0F;

                // 3. t=100 副魔杖 A（不同通道，10 伤）紧随命中：跨杖独立破无敌帧，不丢伤害
                LivingAttackEvent secHitA = new LivingAttackEvent(victim, secSourceA, 10.0F);
                handler.onLivingAttackBypassInvul(secHitA);
                assertEquals(0, victim.invulnerableTime);
                assertFalse(secHitA.isCanceled());
                victim.invulnerableTime = 20;
                lastHurt[0] = 10.0F; // 模拟原版被 50% 低伤副魔杖压低 lastHurt

                // 4. t=100 副魔杖 B（NoKnockBackDamageSource，又一独立通道）同样不吞伤
                LivingAttackEvent secHitB = new LivingAttackEvent(victim, noKbSource, 8.0F);
                handler.onLivingAttackBypassInvul(secHitB);
                assertEquals(0, victim.invulnerableTime);
                assertFalse(secHitB.isCanceled());
                victim.invulnerableTime = 20;
                lastHurt[0] = 8.0F;

                // 5. t=102 主手在 10 tick 内以等额 20 伤重复命中：严格拦截（防止被副杖压低 lastHurt 后漏伤！）
                tick[0] = 102L;
                LivingAttackEvent mainSpam = new LivingAttackEvent(victim, mainSource, 20.0F);
                handler.onLivingAttackBypassInvul(mainSpam);
                assertTrue(mainSpam.isCanceled());
                assertEquals(20, victim.invulnerableTime);

                // 6. t=103 主手以更高 25 伤在 10 tick 内命中：不破无敌帧，且恢复 lastHurt 下限至 20.0 仅允许原版差额伤害
                tick[0] = 103L;
                LivingAttackEvent mainHigher = new LivingAttackEvent(victim, mainSource, 25.0F);
                handler.onLivingAttackBypassInvul(mainHigher);
                assertFalse(mainHigher.isCanceled());
                assertEquals(20, victim.invulnerableTime);
                assertEquals(20.0F, lastHurt[0], 1.0E-4F);

                // 7. t=105 副魔杖 A（同通道）在 10 tick 内再次命中：同样被拦截
                tick[0] = 105L;
                LivingAttackEvent secSpamA = new LivingAttackEvent(victim, secSourceA, 10.0F);
                handler.onLivingAttackBypassInvul(secSpamA);
                assertTrue(secSpamA.isCanceled());
                assertEquals(20, victim.invulnerableTime);

                // 8. t=106 腐化光束自带 target.invulnerableTime = 0 连续命中：invulnerableTime <= 10 时绝不拦截
                tick[0] = 106L;
                victim.invulnerableTime = 0;
                LivingAttackEvent beamTick = new LivingAttackEvent(victim, secSourceA, 4.0F);
                handler.onLivingAttackBypassInvul(beamTick);
                assertFalse(beamTick.isCanceled());
                victim.invulnerableTime = 20;

                // 9. t=110 主手满 10 tick 冷却到期，即使目标仍被副魔杖 A 于 t=106 刷新的无敌帧覆盖，主手可干净再次命中
                tick[0] = 110L;
                LivingAttackEvent mainReadyAgain = new LivingAttackEvent(victim, mainSource, 20.0F);
                handler.onLivingAttackBypassInvul(mainReadyAgain);
                assertFalse(mainReadyAgain.isCanceled());
                assertEquals(0, victim.invulnerableTime);

                // 10. 召唤物与免疫火焰目标均不触发无敌帧穿透
                victim.invulnerableTime = 20;
                handler.onLivingAttackBypassInvul(new LivingAttackEvent(victim, summonNoKb, 8.0F));
                assertEquals(20, victim.invulnerableTime);

                DamageSource fireSource = mock(DamageSource.class);
                when(fireSource.getEntity()).thenReturn(player);
                when(fireSource.getDirectEntity()).thenReturn(player);
                when(fireSource.is(DamageTypeTags.IS_FIRE)).thenReturn(true);
                when(victim.hasEffect(MobEffects.FIRE_RESISTANCE)).thenReturn(true);
                victim.invulnerableTime = 18;
                handler.onLivingAttackBypassInvul(new LivingAttackEvent(victim, fireSource, 10.0F));
                assertEquals(18, victim.invulnerableTime);
            }
        } finally {
            NineCalamitiesEventHandler.clearHurtSoundThrottles();
            NineCalamitiesEventHandler.clearInvulnerabilityStates();
        }
    }

    @Test
    void nonProjectileSecondaryChildEntityInheritsSecondaryTagAndChannelKey() {
        ServerLevel level = mock(ServerLevel.class);
        when(level.isClientSide()).thenReturn(false);

        UUID casterUuid = UUID.randomUUID();
        long channelKey = NineCalamitiesVolleyManager.stableWandChannelKey("goety:geo_staff");

        LivingEntity parentSummon = mock(LivingEntity.class);
        when(parentSummon.getUUID()).thenReturn(UUID.randomUUID());
        when(parentSummon.getPersistentData()).thenReturn(new CompoundTag());

        ScatterMine childMine = mock(ScatterMine.class);
        when(childMine.getUUID()).thenReturn(UUID.randomUUID());
        when(childMine.getOwner()).thenReturn(parentSummon);
        when(childMine.getPersistentData()).thenReturn(new CompoundTag());

        NineCalamitiesEventHandler handler = new NineCalamitiesEventHandler();
        handler.tagSecondaryEntity(parentSummon, casterUuid, 0.5F, channelKey);

        handler.onEntityJoinLevel(new EntityJoinLevelEvent(childMine, level, false));
        NineCalamitiesEventHandler.SecondaryEntityTag inherited = handler.resolveSecondaryEntityTag(childMine);
        assertNotNull(inherited);
        assertEquals(casterUuid, inherited.casterUuid());
        assertEquals(0.5F, inherited.damageScale(), 1.0E-4F);
        assertEquals(channelKey, inherited.castNonce());
    }

    @Test
    void secondaryChargingHoldsWithNonChargingMainHandAndSurvivesStackCopyAndDuplicateUse() {
        NineCalamitiesVolleyManager.clearAll();
        try {
            ServerPlayer player = mock(ServerPlayer.class);
            ServerLevel level = mock(ServerLevel.class);
            when(level.isClientSide()).thenReturn(false);
            when(level.getGameTime()).thenReturn(200L);
            when(player.level()).thenReturn(level);
            when(player.serverLevel()).thenReturn(level);
            UUID playerUuid = UUID.randomUUID();
            when(player.getUUID()).thenReturn(playerUuid);
            when(player.isAlive()).thenReturn(true);
            when(player.isCreative()).thenReturn(true);
            Abilities abilities = new Abilities();
            abilities.instabuild = true;
            when(player.getAbilities()).thenReturn(abilities);
            when(player.position()).thenReturn(Vec3.ZERO);
            when(player.getEyePosition()).thenReturn(new Vec3(0.0D, 1.62D, 0.0D));
            when(player.getLookAngle()).thenReturn(new Vec3(0.0D, 0.0D, 1.0D));
            when(player.getBoundingBox()).thenReturn(new net.minecraft.world.phys.AABB(-0.3, 0, -0.3, 0.3, 1.8, 0.3));
            when(player.getPersistentData()).thenReturn(new CompoundTag());

            // 主手：非引导读条法术（20 tick 吟唱）
            DarkWand mainWandItem = mock(DarkWand.class);
            ISpell mainSpell = mock(ISpell.class);
            when(mainSpell.castDuration(any(), any())).thenReturn(20);
            when(mainSpell.getSpellType()).thenReturn(SpellType.NECROMANCY);
            when(mainWandItem.notTouch(mainSpell)).thenReturn(true);
            when(mainWandItem.getSpell(any())).thenReturn(mainSpell);
            when(mainWandItem.getSpellType()).thenReturn(SpellType.NECROMANCY);
            when(mainWandItem.SoulUse(any(), any())).thenReturn(0);

            ItemStack mainStack = mock(ItemStack.class);
            when(mainStack.isEmpty()).thenReturn(false);
            when(mainStack.getItem()).thenReturn(mainWandItem);
            when(mainStack.getUseDuration()).thenAnswer(inv -> {
                int over = NineCalamitiesVolleyManager.resolveOverriddenUseDuration(mainStack);
                return over > 0 ? over : 20;
            });

            // 副魔杖：持续引导/光束类法术（例如腐化光束）
            DarkWand beamWandItem = mock(DarkWand.class);
            IChargingSpell beamSpell = mock(IChargingSpell.class);
            when(beamSpell.castUp(any(), any())).thenReturn(10);
            when(beamSpell.Cooldown(any(), any(), anyInt())).thenReturn(1);
            when(beamSpell.everCharge()).thenReturn(true);
            when(beamSpell.shotsNumber(any(), any())).thenReturn(0);
            when(beamSpell.defaultStats()).thenReturn(new SpellStat(0, 0, 0, 0.0D, 0, 0.0F));
            when(beamSpell.getSpellType()).thenReturn(SpellType.VOID);
            when(beamWandItem.getSpell(any())).thenReturn(beamSpell);
            when(beamWandItem.getSpellType()).thenReturn(SpellType.VOID);
            when(beamWandItem.SoulUse(any(), any())).thenReturn(0);
            AtomicBoolean cannotCastSawSecondaryWand = new AtomicBoolean(false);
            when(beamWandItem.cannotCast(eq(player), any(), eq(beamSpell))).thenAnswer(inv -> {
                ItemStack overridden = NineCalamitiesVolleyManager.getOverriddenWand(player);
                cannotCastSawSecondaryWand.set(!overridden.isEmpty());
                return false;
            });

            ItemStack beamFocus = mock(ItemStack.class);
            when(beamFocus.isEmpty()).thenReturn(false);
            Item focusItem = mock(Item.class, withSettings().extraInterfaces(IFocus.class));
            when(beamFocus.getItem()).thenReturn(focusItem);

            ItemStack beamStack = mock(ItemStack.class);
            when(beamStack.isEmpty()).thenReturn(false);
            when(beamStack.getItem()).thenReturn(beamWandItem);

            Inventory inv = new Inventory(player);
            inv.selected = 0;
            inv.items.set(0, mainStack);
            inv.items.set(1, beamStack);
            when(player.getInventory()).thenReturn(inv);
            when(player.getMainHandItem()).thenReturn(mainStack);

            String mockItemId = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(beamWandItem).toString();
            String mockFocusId = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(focusItem).toString();
            NineCalamitiesVolleyManager.ResolvedFloatingWand resolvedBeam =
                    new NineCalamitiesVolleyManager.ResolvedFloatingWand(
                            1, beamStack, beamWandItem, beamFocus, beamSpell,
                            mockItemId, mockFocusId, 10, 0xCC44FF
                    );

            AtomicInteger beamResultCalls = new AtomicInteger(0);
            doAnswer(invocation -> {
                beamResultCalls.incrementAndGet();
                return null;
            }).when(beamSpell).SpellResult(any(), any(), any(), any());

            try (var handlerStatic = mockStatic(NineCalamitiesEventHandler.class, CALLS_REAL_METHODS);
                 var volleyStatic = mockStatic(NineCalamitiesVolleyManager.class, CALLS_REAL_METHODS);
                 var wandStatic = mockStatic(IWand.class)) {
                handlerStatic.when(() -> NineCalamitiesEventHandler.hasNineCalamitiesRing(player)).thenReturn(true);
                handlerStatic.when(() -> NineCalamitiesEventHandler.paramsFor(player)).thenReturn(NineCalamitiesConfig.Params.defaults());
                volleyStatic.when(() -> NineCalamitiesVolleyManager.collectFloatingWands(eq(player), any()))
                        .thenReturn(List.of(resolvedBeam));
                volleyStatic.when(() -> NineCalamitiesVolleyManager.raycastAimPoint(any(), any(), anyDouble()))
                        .thenReturn(new Vec3(0.0D, 1.62D, 16.0D));
                wandStatic.when(() -> IWand.getFocus(beamStack)).thenReturn(beamFocus);
                wandStatic.when(() -> IWand.getFocus(mainStack)).thenReturn(ItemStack.EMPTY);

                // 1. 按住非引导主手魔杖 + 背后携带光束副杖：强制走持续按住分支，且使用时长覆写为 72000
                boolean notInstant = NineCalamitiesVolleyManager.handleDarkWandUseIsNotInstant(
                        mainWandItem, mainSpell, player, mainStack, level, player, true
                );
                assertTrue(notInstant);
                assertEquals(72000, NineCalamitiesVolleyManager.resolveOverriddenUseDuration(mainStack));

                // 2. 服务端已在 isUsingItem 时收到重复 use() 包：保留原会话不覆写
                when(player.isUsingItem()).thenReturn(true);
                assertTrue(NineCalamitiesVolleyManager.handleDarkWandUseIsNotInstant(
                        mainWandItem, mainSpell, player, mainStack, level, player, true
                ));

                // 3. 吟唱未满 20 tick 时：handleOnUseTickHead 不抢占原版吟唱，副光束尚未开始
                assertFalse(NineCalamitiesVolleyManager.handleOnUseTickHead(level, player, mainStack, 72000 - 10));
                assertEquals(0, beamResultCalls.get());

                // 4. 达到 T_max = 20 tick 时触发主手并切入副光束持续引导
                doAnswer(invocation -> {
                    NineCalamitiesVolleyManager.markMainSpellFired(player, mainStack);
                    return null;
                }).when(mainWandItem).MagicResults(eq(mainStack), eq(level), eq(player), any());

                NineCalamitiesVolleyManager.onServerUseTick(player, mainStack, 72000 - 20);
                assertTrue(cannotCastSawSecondaryWand.get(), "cannotCast must execute inside ACTIVE_SECONDARY_CTX");
                assertEquals(1, beamResultCalls.get(), "Beam should fire on tick 20 once chant completes");

                // 5. 后续按住阶段（t=21, 22）：即使主手聚晶已进冷却且 Forge 替换了主手 ItemStack 副本引用，仍无缝接管并持续引导副光束
                ItemStack replacedMainCopy = mock(ItemStack.class);
                when(replacedMainCopy.isEmpty()).thenReturn(false);
                when(replacedMainCopy.getItem()).thenReturn(mainWandItem);
                when(replacedMainCopy.getUseDuration()).thenReturn(72000);
                wandStatic.when(() -> IWand.getFocus(replacedMainCopy)).thenReturn(ItemStack.EMPTY);
                inv.items.set(0, replacedMainCopy);
                when(player.getMainHandItem()).thenReturn(replacedMainCopy);

                when(mainWandItem.cannotCast(eq(player), any(), any())).thenReturn(true);
                assertTrue(NineCalamitiesVolleyManager.handleOnUseTickHead(level, player, replacedMainCopy, 72000 - 21));
                assertTrue(NineCalamitiesVolleyManager.handleOnUseTickHead(level, player, replacedMainCopy, 72000 - 22));
                assertEquals(3, beamResultCalls.get(), "Beam must keep channeling every tick while held even after ItemStack copy");

                // 6. 松手结束引导：调用副光束 stopSpell
                NineCalamitiesVolleyManager.onServerReleaseUsing(player, replacedMainCopy, 72000 - 23);
                verify(beamSpell, times(1)).stopSpell(eq(level), eq(player), eq(beamStack), eq(beamFocus), anyInt(), any());
            }
        } finally {
            NineCalamitiesVolleyManager.clearAll();
        }
    }

    @Test
    void nonChargingSecondarySpellExecutesStartSpellAndUseSpellLifecycle() {
        NineCalamitiesVolleyManager.clearAll();
        try {
            ServerPlayer player = mock(ServerPlayer.class);
            ServerLevel level = mock(ServerLevel.class);
            when(level.isClientSide()).thenReturn(false);
            when(level.getGameTime()).thenReturn(300L);
            when(player.level()).thenReturn(level);
            when(player.serverLevel()).thenReturn(level);
            when(player.getUUID()).thenReturn(UUID.randomUUID());
            when(player.isAlive()).thenReturn(true);
            when(player.isCreative()).thenReturn(true);
            Abilities abilities = new Abilities();
            abilities.instabuild = true;
            when(player.getAbilities()).thenReturn(abilities);
            when(player.position()).thenReturn(Vec3.ZERO);
            when(player.getEyePosition()).thenReturn(new Vec3(0.0D, 1.62D, 0.0D));
            when(player.getLookAngle()).thenReturn(new Vec3(0.0D, 0.0D, 1.0D));
            when(player.getPersistentData()).thenReturn(new CompoundTag());

            AtomicInteger startCalls = new AtomicInteger(0);
            AtomicInteger useCalls = new AtomicInteger(0);
            AtomicInteger resultCalls = new AtomicInteger(0);
            AtomicInteger stopCalls = new AtomicInteger(0);
            Spell customLifecycleSpell = new Spell() {
                @Override public int defaultSoulCost() { return 0; }
                @Override public int defaultCastDuration() { return 3; }
                @Override public int castDuration(LivingEntity entity, ItemStack stack) { return 3; }
                @Override public int defaultSpellCooldown() { return 0; }
                @Override public net.minecraft.sounds.SoundEvent CastingSound() { return null; }
                @Override public SpellType getSpellType() { return SpellType.GEOMANCY; }
                @Override public void startSpell(ServerLevel l, LivingEntity c, ItemStack s, SpellStat st) { startCalls.incrementAndGet(); }
                @Override public void useSpell(ServerLevel l, LivingEntity c, ItemStack s, int ct, SpellStat st) { useCalls.incrementAndGet(); }
                @Override public void SpellResult(ServerLevel l, LivingEntity c, ItemStack s, SpellStat st) { resultCalls.incrementAndGet(); }
                @Override public void stopSpell(ServerLevel l, LivingEntity c, ItemStack s, ItemStack f, int ct, SpellStat st) { stopCalls.incrementAndGet(); }
            };

            DarkWand mainWand = mock(DarkWand.class);
            ISpell mainSpell = mock(ISpell.class);
            when(mainSpell.castDuration(any(), any())).thenReturn(0);
            when(mainWand.notTouch(mainSpell)).thenReturn(true);
            when(mainWand.getSpell(any())).thenReturn(mainSpell);
            when(mainWand.SoulUse(any(), any())).thenReturn(0);
            ItemStack mainStack = mock(ItemStack.class);
            when(mainStack.isEmpty()).thenReturn(false);
            when(mainStack.getItem()).thenReturn(mainWand);

            DarkWand secWand = mock(DarkWand.class);
            when(secWand.getSpell(any())).thenReturn(customLifecycleSpell);
            when(secWand.getSpellType()).thenReturn(SpellType.GEOMANCY);
            when(secWand.SoulUse(any(), any())).thenReturn(0);
            ItemStack secStack = mock(ItemStack.class);
            when(secStack.isEmpty()).thenReturn(false);
            when(secStack.getItem()).thenReturn(secWand);

            ItemStack secFocus = mock(ItemStack.class);
            when(secFocus.isEmpty()).thenReturn(false);
            when(secFocus.getItem()).thenReturn(mock(Item.class, withSettings().extraInterfaces(IFocus.class)));

            Inventory inv = new Inventory(player);
            inv.selected = 0;
            inv.items.set(0, mainStack);
            inv.items.set(1, secStack);
            when(player.getInventory()).thenReturn(inv);
            when(player.getMainHandItem()).thenReturn(mainStack);

            String mockSecWandId = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(secWand).toString();
            String mockSecFocusId = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(secFocus.getItem()).toString();
            NineCalamitiesVolleyManager.ResolvedFloatingWand resolved =
                    new NineCalamitiesVolleyManager.ResolvedFloatingWand(
                            1, secStack, secWand, secFocus, customLifecycleSpell,
                            mockSecWandId, mockSecFocusId, 0, 0xAA8855
                    );

            try (var handlerStatic = mockStatic(NineCalamitiesEventHandler.class, CALLS_REAL_METHODS);
                 var volleyStatic = mockStatic(NineCalamitiesVolleyManager.class, CALLS_REAL_METHODS);
                 var wandStatic = mockStatic(IWand.class)) {
                handlerStatic.when(() -> NineCalamitiesEventHandler.hasNineCalamitiesRing(player)).thenReturn(true);
                handlerStatic.when(() -> NineCalamitiesEventHandler.paramsFor(player)).thenReturn(NineCalamitiesConfig.Params.defaults());
                volleyStatic.when(() -> NineCalamitiesVolleyManager.collectFloatingWands(eq(player), any()))
                        .thenReturn(List.of(resolved));
                volleyStatic.when(() -> NineCalamitiesVolleyManager.raycastAimPoint(any(), any(), anyDouble()))
                        .thenReturn(new Vec3(0.0D, 1.62D, 16.0D));
                wandStatic.when(() -> IWand.getFocus(secStack)).thenReturn(secFocus);

                assertFalse(NineCalamitiesVolleyManager.handleDarkWandUseIsNotInstant(
                        mainWand, mainSpell, player, mainStack, level, player, false
                ));
                NineCalamitiesVolleyManager.markMainSpellFired(player, mainStack);
                NineCalamitiesVolleyManager.onDarkWandUseReturn(level, player, mainStack);

                assertEquals(1, startCalls.get(), "startSpell must be invoked for non-charging secondary");
                assertEquals(3, useCalls.get(), "useSpell catch-up ticks must run for spells overriding useSpell");
                assertEquals(1, resultCalls.get(), "SpellResult must be invoked");
                assertEquals(1, stopCalls.get(), "stopSpell must clean up ticked non-charging secondary");
            }
        } finally {
            NineCalamitiesVolleyManager.clearAll();
        }
    }

    @Test
    void hurtSoundThrottleSuppressesSameTickAndShortIntervalRepeatsWithoutAffectingOtherSources() {
        NineCalamitiesEventHandler.clearHurtSoundThrottles();
        NineCalamitiesEventHandler.clearInvulnerabilityStates();
        try {
            Level level = mock(Level.class);
            when(level.isClientSide()).thenReturn(false);
            long[] tick = {100L};
            when(level.getGameTime()).thenAnswer(inv -> tick[0]);

            LivingEntity victim = mock(LivingEntity.class);
            when(victim.getUUID()).thenReturn(UUID.randomUUID());
            when(victim.level()).thenReturn(level);

            UUID attackerId = UUID.randomUUID();
            DamageSource hit1 = mock(DamageSource.class);
            DamageSource hit2 = mock(DamageSource.class);
            DamageSource hit3 = mock(DamageSource.class);
            DamageSource hit4 = mock(DamageSource.class);
            DamageSource unrelated = mock(DamageSource.class);

            // t=100 首击：允许播放受击音效
            NineCalamitiesEventHandler.armHurtSoundThrottle(attackerId, victim, hit1, tick[0]);
            assertFalse(NineCalamitiesEventHandler.shouldThrottleHurtSound(victim, hit1));

            // t=100 同 tick 第二击：抑制重复受击音效
            NineCalamitiesEventHandler.armHurtSoundThrottle(attackerId, victim, hit2, tick[0]);
            assertTrue(NineCalamitiesEventHandler.shouldThrottleHurtSound(victim, hit2));

            // t=102 短间隔内（< 4 tick）：继续抑制
            tick[0] = 102L;
            NineCalamitiesEventHandler.armHurtSoundThrottle(attackerId, victim, hit3, tick[0]);
            assertTrue(NineCalamitiesEventHandler.shouldThrottleHurtSound(victim, hit3));

            // 无关伤害源绝不受节流影响
            assertFalse(NineCalamitiesEventHandler.shouldThrottleHurtSound(victim, unrelated));

            // t=104 达到最小间隔（>= 4 tick）：重新允许播放受击音效
            tick[0] = 104L;
            NineCalamitiesEventHandler.armHurtSoundThrottle(attackerId, victim, hit4, tick[0]);
            assertFalse(NineCalamitiesEventHandler.shouldThrottleHurtSound(victim, hit4));

            // 目标离场后清理节流条目
            NineCalamitiesEventHandler handler = new NineCalamitiesEventHandler();
            handler.onEntityLeaveLevel(new EntityLeaveLevelEvent(victim, level));
            NineCalamitiesEventHandler.armHurtSoundThrottle(attackerId, victim, hit1, tick[0]);
            assertFalse(NineCalamitiesEventHandler.shouldThrottleHurtSound(victim, hit1));
        } finally {
            NineCalamitiesEventHandler.clearHurtSoundThrottles();
            NineCalamitiesEventHandler.clearInvulnerabilityStates();
        }
    }

    @Test
    void floatingWandsAndConfigPacketsRoundTripCleanly() {
        UUID playerUuid = UUID.randomUUID();
        NineCalamitiesFloatingWandsSyncPacket original = new NineCalamitiesFloatingWandsSyncPacket(
                playerUuid,
                true,
                List.of(
                        new FloatingWandEntry(1, new ItemStack(Items.BLAZE_ROD), 0xFF6B35),
                        new FloatingWandEntry(3, new ItemStack(Items.STICK), 0x6DE6FF)
                ),
                true,
                false,
                45,
                12,
                true,
                2
        );
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        NineCalamitiesFloatingWandsSyncPacket.encode(original, buf);
        NineCalamitiesFloatingWandsSyncPacket decoded = NineCalamitiesFloatingWandsSyncPacket.decode(buf);

        assertEquals(playerUuid, decoded.playerUuid());
        assertTrue(decoded.active());
        assertEquals(2, decoded.wands().size());
        assertEquals(1, decoded.wands().get(0).hotbarSlot());
        assertEquals(0xFF6B35, decoded.wands().get(0).spellColorRgb());
        assertEquals(3, decoded.wands().get(1).hotbarSlot());
        assertEquals(0x6DE6FF, decoded.wands().get(1).spellColorRgb());
        assertTrue(decoded.chanting());
        assertFalse(decoded.channeling());
        assertEquals(45, decoded.chantTotalTicks());
        assertEquals(12, decoded.chantElapsedTicks());
        assertTrue(decoded.burstTriggered());
        assertEquals(2, decoded.burstCount());

        NineCalamitiesConfig.Params customParams = new NineCalamitiesConfig.Params(
                8, 12.0D, 1.5D, 2.0D, 2.5D, 140, 1.0D, 0.5D, 0.75D,
                Set.of("goety:recall_focus", "goety:blink_focus")
        );
        CurioConfigSyncPacket cfgPacket = new CurioConfigSyncPacket(null, null, customParams);
        FriendlyByteBuf cfgBuf = new FriendlyByteBuf(Unpooled.buffer());
        CurioConfigSyncPacket.encode(cfgPacket, cfgBuf);
        CurioConfigSyncPacket decodedCfg = CurioConfigSyncPacket.decode(cfgBuf);

        assertEquals(customParams, decodedCfg.nineCalamitiesParams());
        assertTrue(decodedCfg.nineCalamitiesParams().isFocusBlacklisted("GOETY:RECALL_FOCUS"));
        assertFalse(decodedCfg.nineCalamitiesParams().isFocusBlacklisted("goety:fireball_focus"));
    }

    @Test
    void goetyDarkWandMixinDeclaresVanillaAndRevelationFixMagicResultsHooks() throws Exception {
        Class<?> mixinClass = com.luckgoose.goosecurios.mixin.goety.GoetyDarkWandQuickSwapMixin.class;
        String magicResultsDesc = "MagicResults(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/LivingEntity;Lcom/Polarice3/Goety/api/magic/ISpell;)V";
        String vanillaTarget = "Lcom/Polarice3/Goety/api/magic/ISpell;SpellResult(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lcom/Polarice3/Goety/common/magic/SpellStat;)V";
        String rfTarget = "Lcom/mega/revelationfix/util/EventUtil;redirectSpellResult(Lcom/Polarice3/Goety/api/magic/ISpell;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lcom/Polarice3/Goety/common/magic/SpellStat;)V";

        java.lang.reflect.Method vanillaMethod = mixinClass.getDeclaredMethod(
                "goose_curios$wrapMainHandSpellResult",
                ISpell.class, ServerLevel.class, LivingEntity.class, ItemStack.class, SpellStat.class,
                ItemStack.class, Level.class, LivingEntity.class, ISpell.class
        );
        org.spongepowered.asm.mixin.injection.Redirect vanillaRedirect =
                vanillaMethod.getAnnotation(org.spongepowered.asm.mixin.injection.Redirect.class);
        assertNotNull(vanillaRedirect);
        assertEquals(magicResultsDesc, vanillaRedirect.method()[0]);
        assertEquals(vanillaTarget, vanillaRedirect.at().target());

        java.lang.reflect.Method rfMethod = mixinClass.getDeclaredMethod(
                "goose_curios$wrapRevelationFixMainHandSpellResult",
                ISpell.class, ServerLevel.class, LivingEntity.class, ItemStack.class, SpellStat.class,
                ItemStack.class, Level.class, LivingEntity.class, ISpell.class
        );
        org.spongepowered.asm.mixin.injection.Redirect rfRedirect =
                rfMethod.getAnnotation(org.spongepowered.asm.mixin.injection.Redirect.class);
        assertNotNull(rfRedirect);
        assertEquals(magicResultsDesc, rfRedirect.method()[0]);
        assertEquals(rfTarget, rfRedirect.at().target());
    }

    @Test
    void revelationFixSilenceBlocksSecondaryVolleyEvenWhenMainHandMarkedFired() {
        NineCalamitiesVolleyManager.clearAll();
        try {
            ServerPlayer player = mock(ServerPlayer.class);
            ServerLevel level = mock(ServerLevel.class);
            when(level.isClientSide()).thenReturn(false);
            when(level.getGameTime()).thenReturn(400L);
            when(player.level()).thenReturn(level);
            when(player.serverLevel()).thenReturn(level);
            when(player.getUUID()).thenReturn(UUID.randomUUID());
            when(player.isAlive()).thenReturn(true);
            when(player.isCreative()).thenReturn(false);
            Abilities abilities = new Abilities();
            abilities.instabuild = false;
            when(player.getAbilities()).thenReturn(abilities);
            when(player.position()).thenReturn(Vec3.ZERO);
            when(player.getEyePosition()).thenReturn(new Vec3(0.0D, 1.62D, 0.0D));
            when(player.getLookAngle()).thenReturn(new Vec3(0.0D, 0.0D, 1.0D));
            when(player.getPersistentData()).thenReturn(new CompoundTag());

            DarkWand mainWand = mock(DarkWand.class);
            ISpell mainSpell = mock(ISpell.class);
            when(mainSpell.castDuration(any(), any())).thenReturn(10);
            when(mainWand.notTouch(mainSpell)).thenReturn(true);
            when(mainWand.getSpell(any())).thenReturn(mainSpell);
            when(mainWand.SoulUse(any(), any())).thenReturn(50);

            ItemStack mainStack = mock(ItemStack.class);
            when(mainStack.isEmpty()).thenReturn(false);
            when(mainStack.getItem()).thenReturn(mainWand);
            when(mainStack.getTag()).thenReturn(new CompoundTag());

            DarkWand secWand = mock(DarkWand.class);
            ISpell secSpell = mock(ISpell.class);
            when(secSpell.castDuration(any(), any())).thenReturn(20);
            when(secSpell.defaultStats()).thenReturn(new SpellStat(0, 0, 0, 0.0D, 0, 0.0F));
            when(secSpell.getSpellType()).thenReturn(SpellType.NECROMANCY);
            when(secWand.getSpell(any())).thenReturn(secSpell);
            when(secWand.getSpellType()).thenReturn(SpellType.NECROMANCY);
            when(secWand.SoulUse(any(), any())).thenReturn(0);
            when(secWand.cannotCast(eq(player), any(), eq(secSpell))).thenReturn(false);

            Item focusItem = mock(Item.class, withSettings().extraInterfaces(IFocus.class));
            ItemStack secFocus = mock(ItemStack.class);
            when(secFocus.isEmpty()).thenReturn(false);
            when(secFocus.getItem()).thenReturn(focusItem);

            ItemStack secStack = mock(ItemStack.class);
            when(secStack.isEmpty()).thenReturn(false);
            when(secStack.getItem()).thenReturn(secWand);

            Inventory inv = new Inventory(player);
            inv.selected = 0;
            inv.items.set(0, mainStack);
            inv.items.set(1, secStack);
            when(player.getInventory()).thenReturn(inv);
            when(player.getMainHandItem()).thenReturn(mainStack);

            String mockItemId = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(secWand).toString();
            String mockFocusId = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(focusItem).toString();
            NineCalamitiesVolleyManager.ResolvedFloatingWand resolvedSec =
                    new NineCalamitiesVolleyManager.ResolvedFloatingWand(
                            1, secStack, secWand, secFocus, secSpell,
                            mockItemId, mockFocusId, 20, 0xFFAA00
                    );

            AtomicInteger secResultCalls = new AtomicInteger(0);
            doAnswer(invocation -> {
                secResultCalls.incrementAndGet();
                return null;
            }).when(secSpell).SpellResult(any(), any(), any(), any());

            try (var handlerStatic = mockStatic(NineCalamitiesEventHandler.class, CALLS_REAL_METHODS);
                 var volleyStatic = mockStatic(NineCalamitiesVolleyManager.class, CALLS_REAL_METHODS);
                 var wandStatic = mockStatic(IWand.class)) {
                handlerStatic.when(() -> NineCalamitiesEventHandler.hasNineCalamitiesRing(player)).thenReturn(true);
                handlerStatic.when(() -> NineCalamitiesEventHandler.paramsFor(player)).thenReturn(NineCalamitiesConfig.Params.defaults());
                volleyStatic.when(() -> NineCalamitiesVolleyManager.collectFloatingWands(eq(player), any()))
                        .thenReturn(List.of(resolvedSec));
                volleyStatic.when(() -> NineCalamitiesVolleyManager.raycastAimPoint(any(), any(), anyDouble()))
                        .thenReturn(new Vec3(0.0D, 1.62D, 16.0D));
                wandStatic.when(() -> IWand.getFocus(secStack)).thenReturn(secFocus);
                wandStatic.when(() -> IWand.getFocus(mainStack)).thenReturn(ItemStack.EMPTY);

                // 未标记主手施法 -> 不齐射副魔杖
                assertTrue(NineCalamitiesVolleyManager.handleDarkWandUseIsNotInstant(
                        mainWand, mainSpell, player, mainStack, level, player, true));
                NineCalamitiesVolleyManager.onServerFinishUsing(player, mainStack);
                assertEquals(0, secResultCalls.get(), "Unfired main hand must not trigger secondary volley");

                // 正常由 @Redirect 标记主手已施法 -> 齐射副魔杖
                assertTrue(NineCalamitiesVolleyManager.handleDarkWandUseIsNotInstant(
                        mainWand, mainSpell, player, mainStack, level, player, true));
                NineCalamitiesVolleyManager.markMainSpellFired(player, mainStack);
                NineCalamitiesVolleyManager.onServerFinishUsing(player, mainStack);
                assertEquals(1, secResultCalls.get(), "Marked main hand cast must fire secondary volley");

                // 被 RevelationFix 禁魔时，即便主手打标也不会齐射副魔杖
                volleyStatic.when(() -> NineCalamitiesVolleyManager.isSilencedByRevelationFix(player)).thenReturn(true);
                assertTrue(NineCalamitiesVolleyManager.handleDarkWandUseIsNotInstant(
                        mainWand, mainSpell, player, mainStack, level, player, true));
                NineCalamitiesVolleyManager.markMainSpellFired(player, mainStack);
                NineCalamitiesVolleyManager.onServerFinishUsing(player, mainStack);
                assertEquals(1, secResultCalls.get(), "Silenced caster must not fire secondary wands");
            }
        } finally {
            NineCalamitiesVolleyManager.clearAll();
        }
    }

    @Test
    void unifiedChantAlignsAndClampsMainHandUseSpellCastTimePreventingPrismaBeamInfiniteLoop() {
        NineCalamitiesVolleyManager.clearAll();
        try {
            ServerPlayer player = mock(ServerPlayer.class);
            ServerLevel level = mock(ServerLevel.class);
            when(level.isClientSide()).thenReturn(false);
            when(player.level()).thenReturn(level);
            when(player.serverLevel()).thenReturn(level);
            when(player.getUUID()).thenReturn(UUID.randomUUID());
            when(player.isAlive()).thenReturn(true);
            when(player.isUsingItem()).thenReturn(true);
            when(player.getAbilities()).thenReturn(new Abilities());

            DarkWand mainWand = mock(DarkWand.class);
            ISpell prismaSpell = mock(ISpell.class);
            int[] mainDuration = {10}; // 模拟 CY3 prismaBeamTime = 10
            when(prismaSpell.castDuration(any(), any())).thenAnswer(inv -> mainDuration[0]);
            when(prismaSpell.defaultStats()).thenReturn(new SpellStat(0, 0, 0, 0.0D, 0, 0.0F));
            when(prismaSpell.getSpellType()).thenReturn(SpellType.ABYSS);
            when(mainWand.notTouch(prismaSpell)).thenReturn(true);
            when(mainWand.getSpell(any())).thenReturn(prismaSpell);

            ItemStack mainStack = mock(ItemStack.class);
            when(mainStack.isEmpty()).thenReturn(false);
            when(mainStack.getItem()).thenReturn(mainWand);

            DarkWand secWand = mock(DarkWand.class);
            ISpell longCataclysmSpell = mock(ISpell.class);
            when(longCataclysmSpell.castDuration(any(), any())).thenReturn(40);
            when(longCataclysmSpell.getSpellType()).thenReturn(SpellType.ABYSS);
            when(secWand.getSpell(any())).thenReturn(longCataclysmSpell);
            when(secWand.getSpellType()).thenReturn(SpellType.ABYSS);

            Item focusItem = mock(Item.class, withSettings().extraInterfaces(IFocus.class));
            ItemStack secFocus = mock(ItemStack.class);
            when(secFocus.isEmpty()).thenReturn(false);
            when(secFocus.getItem()).thenReturn(focusItem);

            ItemStack secStack = mock(ItemStack.class);
            when(secStack.isEmpty()).thenReturn(false);
            when(secStack.getItem()).thenReturn(secWand);

            Inventory inv = new Inventory(player);
            inv.selected = 0;
            inv.items.set(0, mainStack);
            inv.items.set(1, secStack);
            when(player.getInventory()).thenReturn(inv);
            when(player.getMainHandItem()).thenReturn(mainStack);

            NineCalamitiesVolleyManager.ResolvedFloatingWand resolvedSec =
                    new NineCalamitiesVolleyManager.ResolvedFloatingWand(
                            1, secStack, secWand, secFocus, longCataclysmSpell,
                            "goety:abyss_staff", "goety_cataclysm:abyssal_beam_focus", 40, 0x2288FF
                    );

            // 无活跃会话时原样透传
            assertEquals(19, NineCalamitiesVolleyManager.resolveMainHandUseSpellCastTime(
                    player, mainStack, prismaSpell, 19));

            try (var handlerStatic = mockStatic(NineCalamitiesEventHandler.class, CALLS_REAL_METHODS);
                 var volleyStatic = mockStatic(NineCalamitiesVolleyManager.class, CALLS_REAL_METHODS);
                 var wandStatic = mockStatic(IWand.class)) {
                handlerStatic.when(() -> NineCalamitiesEventHandler.hasNineCalamitiesRing(player)).thenReturn(true);
                handlerStatic.when(() -> NineCalamitiesEventHandler.paramsFor(player)).thenReturn(NineCalamitiesConfig.Params.defaults());
                volleyStatic.when(() -> NineCalamitiesVolleyManager.collectFloatingWands(eq(player), any()))
                        .thenReturn(List.of(resolvedSec));
                wandStatic.when(() -> IWand.getFocus(mainStack)).thenReturn(ItemStack.EMPTY);
                wandStatic.when(() -> IWand.getFocus(secStack)).thenReturn(secFocus);

                assertTrue(NineCalamitiesVolleyManager.handleDarkWandUseIsNotInstant(
                        mainWand, prismaSpell, player, mainStack, level, player, true));
                assertEquals(40, NineCalamitiesVolleyManager.resolveOverriddenUseDuration(mainStack));

                // 联合吟唱 40 tick、主手自身 10 tick -> 前 30 tick 跳过主手 useSpell
                for (int t = 0; t <= 30; t++) {
                    assertEquals(NineCalamitiesVolleyManager.SKIP_USE_SPELL,
                            NineCalamitiesVolleyManager.resolveMainHandUseSpellCastTime(player, mainStack, prismaSpell, t),
                            "Tick " + t + " before main hand chant window must skip useSpell");
                }
                // 第 31..40 tick 对齐为 1..10，d5 = mapped / 10 恒 <= 1.0（绝不达到 >= 1.8 死循环条件）
                for (int t = 31; t <= 40; t++) {
                    int mapped = NineCalamitiesVolleyManager.resolveMainHandUseSpellCastTime(player, mainStack, prismaSpell, t);
                    assertEquals(t - 30, mapped);
                    assertTrue((double) mapped / mainDuration[0] <= 1.0D);
                }
                // 超出联合吟唱时长仍钳制在 mainDuration 内
                assertEquals(10, NineCalamitiesVolleyManager.resolveMainHandUseSpellCastTime(
                        player, mainStack, prismaSpell, 60));

                // 读条中途主手 castDuration 动态减半至 5 tick（如减读条效果）仍对齐且绝不越界
                mainDuration[0] = 5;
                assertEquals(NineCalamitiesVolleyManager.SKIP_USE_SPELL,
                        NineCalamitiesVolleyManager.resolveMainHandUseSpellCastTime(player, mainStack, prismaSpell, 35));
                assertEquals(1, NineCalamitiesVolleyManager.resolveMainHandUseSpellCastTime(
                        player, mainStack, prismaSpell, 36));
                assertEquals(5, NineCalamitiesVolleyManager.resolveMainHandUseSpellCastTime(
                        player, mainStack, prismaSpell, 40));

                // 主手 castDuration <= 0（瞬发法术被副杖拉进读条）时必须跳过，防止除零
                mainDuration[0] = 0;
                assertEquals(NineCalamitiesVolleyManager.SKIP_USE_SPELL,
                        NineCalamitiesVolleyManager.resolveMainHandUseSpellCastTime(player, mainStack, prismaSpell, 10));

                // 引导类主手法术不受非引导对齐影响，原样透传
                IChargingSpell chargingSpell = mock(IChargingSpell.class);
                assertEquals(25, NineCalamitiesVolleyManager.resolveMainHandUseSpellCastTime(
                        player, mainStack, chargingSpell, 25));
            }
        } finally {
            NineCalamitiesVolleyManager.clearAll();
        }
    }
}
