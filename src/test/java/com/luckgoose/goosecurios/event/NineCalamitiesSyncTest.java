package com.luckgoose.goosecurios.event;

import com.Polarice3.Goety.api.magic.IChargingSpell;
import com.Polarice3.Goety.api.magic.ISpell;
import com.Polarice3.Goety.common.events.spell.CastingMagicEvent;
import com.Polarice3.Goety.common.items.magic.DarkWand;
import com.luckgoose.goosecurios.config.NineCalamitiesConfig;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import top.theillusivec4.curios.api.CuriosApi;

import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class NineCalamitiesSyncTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void expiredEffectKeepsVersionAndAcceptsNextCastWhileHudWasHidden() throws Exception {
        Level level = mock(Level.class);
        when(level.getGameTime()).thenReturn(100L);
        Player server = mock(Player.class);
        Player client = mock(Player.class);
        CompoundTag serverData = new CompoundTag();
        CompoundTag clientData = new CompoundTag();
        when(server.level()).thenReturn(level);
        when(client.level()).thenReturn(level);
        when(server.getPersistentData()).thenReturn(serverData);
        when(client.getPersistentData()).thenReturn(clientData);
        NineCalamitiesEventHandler.syncCastBonus(server, 110L, List.of("necromancy"), 20L);
        NineCalamitiesEventHandler.syncCastBonus(client, 110L, List.of("necromancy"), 20L);

        when(level.getGameTime()).thenReturn(120L);
        assertEquals(0, NineCalamitiesEventHandler.getCastBonusRemainingTicks(server));
        Method next = NineCalamitiesEventHandler.class.getDeclaredMethod("nextCastBonusVersion", Player.class);
        next.setAccessible(true);
        long version = (long) next.invoke(null, server);
        assertEquals(21L, version);
        NineCalamitiesEventHandler.syncCastBonus(client, 220L, List.of("wind"), version);
        assertEquals(100L, NineCalamitiesEventHandler.getCastBonusRemainingTicks(client));
        assertEquals(1, NineCalamitiesEventHandler.getCastBonusLayerCount(client));
    }

    @Test
    void shouldSyncCastBonusForcesSyncForInstantAndThrottlesContinuous() {
        List<String> same = List.of("wind");
        assertFalse(NineCalamitiesEventHandler.shouldSyncCastBonus(103L, 200L, same, same, false));
        assertTrue(NineCalamitiesEventHandler.shouldSyncCastBonus(103L, 200L, same, same, true));
        assertTrue(NineCalamitiesEventHandler.shouldSyncCastBonus(110L, 200L, same, same, false));
        assertTrue(NineCalamitiesEventHandler.shouldSyncCastBonus(103L, 100L, same, same, false));
        assertTrue(NineCalamitiesEventHandler.shouldSyncCastBonus(103L, 200L, List.of("wind"), List.of("wind", "frost"), false));
    }

    @Test
    void handleCastingMagicIgnoresNonChargingAndPreCastUpSpells() {
        Player player = mock(Player.class);
        Level level = mock(Level.class);
        when(level.isClientSide()).thenReturn(false);
        when(player.level()).thenReturn(level);
        CompoundTag data = new CompoundTag();
        when(player.getPersistentData()).thenReturn(data);

        ItemStack wand = mock(ItemStack.class);
        when(wand.isEmpty()).thenReturn(false);
        when(wand.getItem()).thenReturn(mock(DarkWand.class));

        NineCalamitiesEventHandler handler = new NineCalamitiesEventHandler();
        // 非 IChargingSpell（普通长吟唱法术）在 CastingMagicEvent 中必须忽略
        ISpell nonCharging = mock(ISpell.class);
        handler.handleCastingMagic(new CastingMagicEvent(player, wand, nonCharging, 1));
        assertTrue(data.isEmpty());

        // IChargingSpell 未达到 castUp 前摇阈值时也必须忽略
        IChargingSpell charging = mock(IChargingSpell.class);
        when(charging.castUp(player, wand)).thenReturn(15);
        handler.handleCastingMagic(new CastingMagicEvent(player, wand, charging, 14));
        assertTrue(data.isEmpty());
    }

    @Test
    void resolveCastWandPrefersActiveUseItemThenMainHandThenOffhand() {
        Player player = mock(Player.class);
        ItemStack useWand = mock(ItemStack.class);
        ItemStack mainWand = mock(ItemStack.class);
        ItemStack offWand = mock(ItemStack.class);
        ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        when(useWand.isEmpty()).thenReturn(false);
        when(useWand.getItem()).thenReturn(mock(DarkWand.class));
        when(mainWand.isEmpty()).thenReturn(false);
        when(mainWand.getItem()).thenReturn(mock(DarkWand.class));
        when(offWand.isEmpty()).thenReturn(false);
        when(offWand.getItem()).thenReturn(mock(DarkWand.class));

        when(player.isUsingItem()).thenReturn(true);
        when(player.getUseItem()).thenReturn(useWand);
        when(player.getMainHandItem()).thenReturn(mainWand);
        when(player.getOffhandItem()).thenReturn(offWand);
        assertSame(useWand, NineCalamitiesEventHandler.resolveCastWand(player));

        when(player.isUsingItem()).thenReturn(false);
        assertSame(mainWand, NineCalamitiesEventHandler.resolveCastWand(player));

        when(player.getMainHandItem()).thenReturn(sword);
        assertSame(offWand, NineCalamitiesEventHandler.resolveCastWand(player));
    }

    @Test
    void selfDamageIsIgnoredInAttackAndDamageEvents() {
        ServerPlayer player = mock(ServerPlayer.class);
        DamageSource source = mock(DamageSource.class);
        when(source.getEntity()).thenReturn(player);

        NineCalamitiesEventHandler handler = new NineCalamitiesEventHandler();
        try (var curios = mockStatic(CuriosApi.class)) {
            LivingAttackEvent attack = new LivingAttackEvent(player, source, 5.0F);
            handler.onLivingAttack(attack);
            assertFalse(attack.isCanceled());

            LivingDamageEvent damage = new LivingDamageEvent(player, source, 5.0F);
            handler.onLivingDamage(damage);
            assertEquals(5.0F, damage.getAmount());
            curios.verifyNoInteractions();
        }
    }

    @Test
    void trackedProjectileBlocksOffhandAndHotbarSwapBypassAndCleansUp() {
        ServerPlayer player = mock(ServerPlayer.class);
        Level level = mock(Level.class);
        when(level.isClientSide()).thenReturn(false);
        when(level.getGameTime()).thenReturn(200L);
        when(player.level()).thenReturn(level);
        when(player.getUUID()).thenReturn(UUID.randomUUID());
        when(player.getPersistentData()).thenReturn(new CompoundTag());

        ItemStack wand = mock(ItemStack.class);
        when(wand.isEmpty()).thenReturn(false);
        when(wand.getItem()).thenReturn(mock(DarkWand.class));
        ItemStack bow = new ItemStack(Items.BOW);

        when(player.getMainHandItem()).thenReturn(wand);
        when(player.isUsingItem()).thenReturn(true);
        when(player.getUseItem()).thenReturn(bow);

        Projectile arrow = mock(Projectile.class);
        when(arrow.getUUID()).thenReturn(UUID.randomUUID());
        when(arrow.getOwner()).thenReturn(player);
        doReturn(EntityType.ARROW).when(arrow).getType();

        NineCalamitiesEventHandler handler = new NineCalamitiesEventHandler();
        try (var handlerStatic = mockStatic(NineCalamitiesEventHandler.class, CALLS_REAL_METHODS)) {
            handlerStatic.when(() -> NineCalamitiesEventHandler.hasNineCalamitiesRing(player)).thenReturn(true);

            handler.onEntityJoinLevel(new EntityJoinLevelEvent(arrow, level, false));
            when(player.isUsingItem()).thenReturn(false);

            DamageSource source = mock(DamageSource.class);
            when(source.getEntity()).thenReturn(player);
            when(source.getDirectEntity()).thenReturn(arrow);
            assertFalse(handler.isAllowedAttackWeapon(player, source));

            LivingEntity victim = mock(LivingEntity.class);
            LivingAttackEvent attack = new LivingAttackEvent(victim, source, 10.0F);
            handler.onLivingAttack(attack);
            assertTrue(attack.isCanceled());

            handler.onEntityLeaveLevel(new EntityLeaveLevelEvent(arrow, level));
            assertTrue(handler.isAllowedAttackWeapon(player, source));
        }
    }

    @Test
    void clientSideParamsUseSyncedServerSnapshotAndNonWandShortCircuitsDamage() {
        Level clientLevel = mock(Level.class);
        when(clientLevel.isClientSide()).thenReturn(true);
        Player clientPlayer = mock(Player.class);
        when(clientPlayer.level()).thenReturn(clientLevel);
        CompoundTag tag = new CompoundTag();
        when(clientPlayer.getPersistentData()).thenReturn(tag);

        NineCalamitiesConfig.Params synced = new NineCalamitiesConfig.Params(5, 20.0D, 5.0D, 2.0D, 3.0D, 160);
        try {
            NineCalamitiesConfig.setClientSyncedParams(synced);
            assertEquals(synced, NineCalamitiesEventHandler.paramsFor(clientPlayer));
            assertEquals(0.35D, NineCalamitiesEventHandler.getBaseBonusForCount(2, synced), 1.0E-6D);
            // 施法共振移除快捷栏魔杖数乘区：每层固定为 castBonusPerLayerPercent%，与魔杖数无关
            assertEquals(0.03D, NineCalamitiesEventHandler.getSingleCastLayerBonus(synced), 1.0E-6D);
            assertEquals(0.03D, NineCalamitiesEventHandler.getSingleCastLayerBonusForCount(2, synced), 1.0E-6D);
            assertEquals(0.05D, NineCalamitiesEventHandler.getSingleCastLayerBonus(NineCalamitiesConfig.Params.defaults()), 1.0E-6D);
            assertEquals(0L, NineCalamitiesEventHandler.getCastBonusRemainingTicks(clientPlayer));
            assertTrue(tag.isEmpty());
        } finally {
            NineCalamitiesConfig.clearClientSyncedParams();
        }

        // onLivingDamage 应先于 Curios 查询短路非魔杖攻击
        Player attacker = mock(Player.class);
        when(attacker.getMainHandItem()).thenReturn(new ItemStack(Items.DIAMOND_SWORD));
        LivingEntity target = mock(LivingEntity.class);
        DamageSource melee = mock(DamageSource.class);
        when(melee.getEntity()).thenReturn(attacker);
        try (var curios = mockStatic(CuriosApi.class)) {
            LivingDamageEvent damage = new LivingDamageEvent(target, melee, 10.0F);
            new NineCalamitiesEventHandler().onLivingDamage(damage);
            assertEquals(10.0F, damage.getAmount());
            curios.verifyNoInteractions();
        }
    }
}
