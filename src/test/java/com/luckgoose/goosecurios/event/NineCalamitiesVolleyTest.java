package com.luckgoose.goosecurios.event;

import com.Polarice3.Goety.common.entities.projectiles.GroundProjectile;
import com.Polarice3.Goety.common.entities.projectiles.SpellEntity;
import com.Polarice3.Goety.common.entities.util.AbstractTrap;
import com.Polarice3.Goety.common.items.magic.DarkWand;
import com.Polarice3.Goety.utils.NoKnockBackDamageSource;
import com.luckgoose.goosecurios.config.NineCalamitiesConfig;
import com.luckgoose.goosecurios.event.NineCalamitiesFormationMath.FloatingSlotPose;
import com.luckgoose.goosecurios.event.NineCalamitiesFormationMath.HotbarWandCandidate;
import com.luckgoose.goosecurios.network.CurioConfigSyncPacket;
import com.luckgoose.goosecurios.network.NineCalamitiesFloatingWandsSyncPacket;
import com.luckgoose.goosecurios.network.NineCalamitiesFloatingWandsSyncPacket.FloatingWandEntry;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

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
    void fullInvulnerabilityBypassCoversRepeatedHitsAndGoetyNoKnockBackWhileSkippingSummonsAndImmuneTargets() {
        NineCalamitiesEventHandler.clearHurtSoundThrottles();
        try {
            ServerPlayer player = mock(ServerPlayer.class);
            Level level = mock(Level.class);
            when(level.isClientSide()).thenReturn(false);
            when(level.getGameTime()).thenReturn(100L);
            when(player.level()).thenReturn(level);
            when(player.getUUID()).thenReturn(UUID.randomUUID());
            when(player.getPersistentData()).thenReturn(new CompoundTag());

            ItemStack mainWand = mock(ItemStack.class);
            when(mainWand.isEmpty()).thenReturn(false);
            when(mainWand.getItem()).thenReturn(mock(DarkWand.class));
            when(player.getMainHandItem()).thenReturn(mainWand);

            LivingEntity victim = mock(LivingEntity.class);
            when(victim.getUUID()).thenReturn(UUID.randomUUID());
            when(victim.level()).thenReturn(level);

            NineCalamitiesEventHandler handler = new NineCalamitiesEventHandler();
            DamageSource mainSource = mock(DamageSource.class);
            when(mainSource.getEntity()).thenReturn(player);
            when(mainSource.getDirectEntity()).thenReturn(player);

            // Goety NoKnockBackDamageSource（如寒冰花束/火柱/冰雹云：getEntity() 为 null，direct 为非 Projectile 实体，owner 为 player）
            GroundProjectile iceBouquet = mock(GroundProjectile.class);
            when(iceBouquet.getOwner()).thenReturn(player);
            @SuppressWarnings("unchecked")
            Holder<DamageType> magicHolder = mock(Holder.class);
            NoKnockBackDamageSource noKbSource = new NoKnockBackDamageSource(magicHolder, iceBouquet, player);

            // 召唤物攻击（direct 为非玩家 LivingEntity）与 SUMMON 伤害类型均不得归属玩家
            LivingEntity summonMob = mock(LivingEntity.class);
            NoKnockBackDamageSource summonNoKb = new NoKnockBackDamageSource(magicHolder, summonMob, player);
            DamageSource summonTagSource = mock(DamageSource.class);
            when(summonTagSource.is(NineCalamitiesEventHandler.GOETY_SUMMON_DAMAGE_TYPE)).thenReturn(true);
            when(summonTagSource.getEntity()).thenReturn(player);

            // 其他 Goety 非 Projectile 实体（SpellEntity / AbstractTrap）也能正常归属玩家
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

                // 1. 首次命中且目标已带无敌帧（如刚吃过火伤/环境伤）：全程无视，直接清零
                victim.invulnerableTime = 20;
                handler.onLivingAttackBypassInvul(new LivingAttackEvent(victim, mainSource, 10.0F));
                assertEquals(0, victim.invulnerableTime);

                // 2. 同一来源连续同 tick 命中：依然清零无敌帧（选项 A 全程无视）
                victim.invulnerableTime = 20;
                handler.onLivingAttackBypassInvul(new LivingAttackEvent(victim, mainSource, 10.0F));
                assertEquals(0, victim.invulnerableTime);

                // 3. NoKnockBackDamageSource（实体型）同样无视无敌帧
                victim.invulnerableTime = 16;
                handler.onLivingAttackBypassInvul(new LivingAttackEvent(victim, noKbSource, 8.0F));
                assertEquals(0, victim.invulnerableTime);

                // 4. 召唤物不纳入无敌帧穿透
                victim.invulnerableTime = 20;
                handler.onLivingAttackBypassInvul(new LivingAttackEvent(victim, summonNoKb, 8.0F));
                assertEquals(20, victim.invulnerableTime);

                // 5. 目标免疫火焰伤害时不得误清无敌帧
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
        }
    }

    @Test
    void hurtSoundThrottleSuppressesSameTickAndShortIntervalRepeatsWithoutAffectingOtherSources() {
        NineCalamitiesEventHandler.clearHurtSoundThrottles();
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
            NineCalamitiesEventHandler.bypassInvulnerabilityAndArmSoundThrottle(attackerId, victim, hit1, tick[0]);
            assertFalse(NineCalamitiesEventHandler.shouldThrottleHurtSound(victim, hit1));

            // t=100 同 tick 第二击：抑制重复受击音效
            NineCalamitiesEventHandler.bypassInvulnerabilityAndArmSoundThrottle(attackerId, victim, hit2, tick[0]);
            assertTrue(NineCalamitiesEventHandler.shouldThrottleHurtSound(victim, hit2));

            // t=102 短间隔内（< 4 tick）：继续抑制
            tick[0] = 102L;
            NineCalamitiesEventHandler.bypassInvulnerabilityAndArmSoundThrottle(attackerId, victim, hit3, tick[0]);
            assertTrue(NineCalamitiesEventHandler.shouldThrottleHurtSound(victim, hit3));

            // 无关伤害源绝不受节流影响
            assertFalse(NineCalamitiesEventHandler.shouldThrottleHurtSound(victim, unrelated));

            // t=104 达到最小间隔（>= 4 tick）：重新允许播放受击音效
            tick[0] = 104L;
            NineCalamitiesEventHandler.bypassInvulnerabilityAndArmSoundThrottle(attackerId, victim, hit4, tick[0]);
            assertFalse(NineCalamitiesEventHandler.shouldThrottleHurtSound(victim, hit4));

            // 目标离场后清理节流条目
            NineCalamitiesEventHandler handler = new NineCalamitiesEventHandler();
            handler.onEntityLeaveLevel(new EntityLeaveLevelEvent(victim, level));
            NineCalamitiesEventHandler.bypassInvulnerabilityAndArmSoundThrottle(attackerId, victim, hit1, tick[0]);
            assertFalse(NineCalamitiesEventHandler.shouldThrottleHurtSound(victim, hit1));
        } finally {
            NineCalamitiesEventHandler.clearHurtSoundThrottles();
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
}
