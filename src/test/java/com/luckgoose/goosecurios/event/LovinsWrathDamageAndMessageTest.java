package com.luckgoose.goosecurios.event;

import com.luckgoose.goosecurios.config.LovinsWrathConfig;
import com.luckgoose.goosecurios.data.LovinsWrathSavedData;
import com.luckgoose.goosecurios.util.LovinsWrathRules;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import top.theillusivec4.curios.api.SlotResult;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LovinsWrathDamageAndMessageTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test void toggleOnlyControlsTheAdditionalSpellRestriction() {
        LovinsWrathEventHandler handler = new LovinsWrathEventHandler();
        ServerPlayer attacker = mock(ServerPlayer.class);
        ItemStack allowed = new ItemStack(Items.WOODEN_SWORD);
        ItemStack disallowed = new ItemStack(Items.DIAMOND_SWORD);
        DamageSource spellSource = mock(DamageSource.class);
        DamageSource normalSource = mock(DamageSource.class);
        try (var config = mockStatic(LovinsWrathConfig.class);
             var rules = mockStatic(LovinsWrathRules.class);
             var irons = mockStatic(com.luckgoose.goosecurios.compat.irons.IronsCompat.class)) {
            rules.when(() -> LovinsWrathRules.isAllowedWeapon(allowed)).thenReturn(true);
            rules.when(() -> LovinsWrathRules.isAllowedWeapon(disallowed)).thenReturn(false);
            irons.when(com.luckgoose.goosecurios.compat.irons.IronsCompat::isLoaded).thenReturn(true);
            irons.when(() -> com.luckgoose.goosecurios.compat.irons.IronsCompat.isIronsSpellDamage(spellSource)).thenReturn(true);
            irons.when(() -> com.luckgoose.goosecurios.compat.irons.IronsCompat.isIronsSpellDamage(normalSource)).thenReturn(false);

            config.when(LovinsWrathConfig::blockIronsSpellsDamage).thenReturn(false);
            when(attacker.getMainHandItem()).thenReturn(allowed);
            assertFalse(handler.shouldBlockDamage(attacker, spellSource));
            assertFalse(handler.shouldBlockDamage(attacker, normalSource));
            when(attacker.getMainHandItem()).thenReturn(disallowed);
            assertTrue(handler.shouldBlockDamage(attacker, spellSource));

            config.when(LovinsWrathConfig::blockIronsSpellsDamage).thenReturn(true);
            when(attacker.getMainHandItem()).thenReturn(allowed);
            assertTrue(handler.shouldBlockDamage(attacker, spellSource));
            assertFalse(handler.shouldBlockDamage(attacker, normalSource));
            when(attacker.getMainHandItem()).thenReturn(disallowed);
            assertTrue(handler.shouldBlockDamage(attacker, normalSource));
        }
    }

    @Test void reflectionRequiresAHitThatWouldHaveLanded() {
        DamageSource source = mock(DamageSource.class);
        LivingEntity target = mock(LivingEntity.class);
        assertTrue(LovinsWrathEventHandler.wouldDamage(target, source, 5.0F));
        assertFalse(LovinsWrathEventHandler.wouldDamage(target, source, 0.0F));
        assertFalse(LovinsWrathEventHandler.wouldDamage(target, source, Float.NaN));

        target.invulnerableTime = 11;
        assertFalse(LovinsWrathEventHandler.wouldDamage(target, source, 5.0F));
        when(source.is(DamageTypeTags.BYPASSES_COOLDOWN)).thenReturn(true);
        assertTrue(LovinsWrathEventHandler.wouldDamage(target, source, 5.0F));
        when(source.is(DamageTypeTags.BYPASSES_COOLDOWN)).thenReturn(false);
        target.invulnerableTime = 10;
        assertTrue(LovinsWrathEventHandler.wouldDamage(target, source, 5.0F));

        when(source.is(DamageTypeTags.IS_FIRE)).thenReturn(true);
        when(target.hasEffect(MobEffects.FIRE_RESISTANCE)).thenReturn(true);
        assertFalse(LovinsWrathEventHandler.wouldDamage(target, source, 5.0F));
        when(target.hasEffect(MobEffects.FIRE_RESISTANCE)).thenReturn(false);
        when(source.is(DamageTypeTags.IS_FIRE)).thenReturn(false);

        when(target.isInvulnerableTo(source)).thenReturn(true);
        assertFalse(LovinsWrathEventHandler.wouldDamage(target, source, 5.0F));
        when(target.isInvulnerableTo(source)).thenReturn(false);
        when(target.isDamageSourceBlocked(source)).thenReturn(true);
        assertFalse(LovinsWrathEventHandler.wouldDamage(target, source, 5.0F));
        when(target.isDamageSourceBlocked(source)).thenReturn(false);
        when(target.isDeadOrDying()).thenReturn(true);
        assertFalse(LovinsWrathEventHandler.wouldDamage(target, source, 5.0F));
    }

    @Test void milestoneSendsChatOnlyToKillerAndNotAnOverlay() {
        ServerPlayer player = mock(ServerPlayer.class);
        UUID id = UUID.randomUUID();
        when(player.getUUID()).thenReturn(id);
        LivingEntity target = mock(LivingEntity.class);
        doReturn(EntityType.ZOMBIE).when(target).getType();
        DamageSource source = mock(DamageSource.class);
        when(source.getEntity()).thenReturn(player);
        ItemStack stack = mock(ItemStack.class);
        LovinsWrathSavedData data = mock(LovinsWrathSavedData.class);
        when(data.recordKillWithResult(id, EntityType.ZOMBIE)).thenReturn(new LovinsWrathSavedData.KillResult(3, true));
        try (var storage = mockStatic(LovinsWrathSavedData.class); var rules = mockStatic(LovinsWrathRules.class)) {
            storage.when(() -> LovinsWrathSavedData.get(player.server)).thenReturn(data);
            rules.when(() -> LovinsWrathRules.getLovinsWrath(player)).thenReturn(Optional.of(new SlotResult(null, stack)));
            new LovinsWrathEventHandler().onLivingDeath(new LivingDeathEvent(target, source));
            verify(data, times(1)).updateSummary(stack, id);
            verify(player).sendSystemMessage(any(Component.class));
            verify(player, never()).displayClientMessage(any(Component.class), anyBoolean());
            when(data.recordKillWithResult(id, EntityType.ZOMBIE)).thenReturn(LovinsWrathSavedData.KillResult.NONE);
            new LovinsWrathEventHandler().onLivingDeath(new LivingDeathEvent(target, source));
            verify(data, times(1)).updateSummary(stack, id);
            verify(player, times(1)).sendSystemMessage(any(Component.class));
        }
    }

    @Test void delayedBossDeathRetainsPlayerCreditWithoutOverridingAnotherAttacker() {
        ServerPlayer credited = mock(ServerPlayer.class);
        ServerPlayer direct = mock(ServerPlayer.class);
        LivingEntity target = mock(LivingEntity.class);
        DamageSource source = mock(DamageSource.class);
        when(target.getKillCredit()).thenReturn(credited);
        assertSame(credited, LovinsWrathEventHandler.resolveKillPlayer(target, source));
        when(source.getEntity()).thenReturn(direct);
        assertSame(direct, LovinsWrathEventHandler.resolveKillPlayer(target, source));
        assertNull(LovinsWrathEventHandler.resolveKillPlayer(direct, source));
        when(source.getEntity()).thenReturn(mock(LivingEntity.class));
        assertNull(LovinsWrathEventHandler.resolveKillPlayer(target, source));
        when(source.getEntity()).thenReturn(null);
        when(target.getKillCredit()).thenReturn(null);
        assertNull(LovinsWrathEventHandler.resolveKillPlayer(target, source));
        when(credited.getKillCredit()).thenReturn(credited);
        assertNull(LovinsWrathEventHandler.resolveKillPlayer(credited, source));
    }

    @Test void selfDamageIsNotBlockedOrReflected() {
        ServerPlayer player = mock(ServerPlayer.class);
        Level level = mock(Level.class);
        when(level.isClientSide()).thenReturn(false);
        when(player.level()).thenReturn(level);
        DamageSource source = mock(DamageSource.class);
        when(source.getEntity()).thenReturn(player);

        LovinsWrathEventHandler handler = new LovinsWrathEventHandler();
        try (var rules = mockStatic(LovinsWrathRules.class)) {
            rules.when(() -> LovinsWrathRules.hasLovinsWrath(player)).thenReturn(true);
            rules.when(() -> LovinsWrathRules.isAllowedWeapon(any())).thenReturn(false);

            LivingAttackEvent attack = new LivingAttackEvent(player, source, 6.0F);
            handler.onLivingAttack(attack);
            assertFalse(attack.isCanceled());

            LivingDamageEvent damage = new LivingDamageEvent(player, source, 6.0F);
            handler.onLivingDamage(damage);
            assertEquals(6.0F, damage.getAmount());
            verify(player, never()).hurt(any(), anyFloat());
        }
    }

    @Test void offhandAndHotbarSwappedProjectilesCannotBypassWeaponLock() {
        ServerPlayer player = mock(ServerPlayer.class);
        UUID playerId = UUID.randomUUID();
        when(player.getUUID()).thenReturn(playerId);
        Level level = mock(Level.class);
        when(level.isClientSide()).thenReturn(false);
        when(level.getGameTime()).thenReturn(100L);
        when(player.level()).thenReturn(level);
        when(player.getPersistentData()).thenReturn(new CompoundTag());
        when(player.blockPosition()).thenReturn(BlockPos.ZERO);

        ItemStack allowedSword = new ItemStack(Items.DIAMOND_SWORD);
        ItemStack disallowedBow = new ItemStack(Items.BOW);
        ItemStack disallowedCrossbow = new ItemStack(Items.CROSSBOW);
        when(player.getMainHandItem()).thenReturn(allowedSword);
        when(player.isUsingItem()).thenReturn(true);
        when(player.getUseItem()).thenReturn(disallowedBow);

        Projectile arrow = mock(Projectile.class);
        when(arrow.getUUID()).thenReturn(UUID.randomUUID());
        when(arrow.getOwner()).thenReturn(player);
        doReturn(EntityType.ARROW).when(arrow).getType();

        LovinsWrathEventHandler handler = new LovinsWrathEventHandler();
        try (var rules = mockStatic(LovinsWrathRules.class)) {
            rules.when(() -> LovinsWrathRules.hasLovinsWrath(player)).thenReturn(true);
            rules.when(() -> LovinsWrathRules.blocksArmor(any(), any(), any())).thenReturn(false);
            rules.when(() -> LovinsWrathRules.isAllowedWeapon(allowedSword)).thenReturn(true);
            rules.when(() -> LovinsWrathRules.isAllowedWeapon(disallowedBow)).thenReturn(false);
            rules.when(() -> LovinsWrathRules.isAllowedWeapon(disallowedCrossbow)).thenReturn(false);

            // 使用副手/非白名单弓生成箭矢后，即使立刻切回主手白名单剑也必须拦截
            handler.onEntityJoinLevel(new EntityJoinLevelEvent(arrow, level, false));
            when(player.isUsingItem()).thenReturn(false);

            DamageSource arrowSource = mock(DamageSource.class);
            when(arrowSource.getEntity()).thenReturn(player);
            when(arrowSource.getDirectEntity()).thenReturn(arrow);
            assertFalse(handler.isAttackWeaponAllowed(player, arrowSource));

            LivingEntity victim = mock(LivingEntity.class);
            when(victim.level()).thenReturn(level);
            victim.invulnerableTime = 20;
            LivingAttackEvent attack = new LivingAttackEvent(victim, arrowSource, 8.0F);
            handler.onLivingAttack(attack);
            assertTrue(attack.isCanceled());

            // 弹射物离开世界后清理追踪记录
            handler.onEntityLeaveLevel(new EntityLeaveLevelEvent(arrow, level));
            assertTrue(handler.isAttackWeaponAllowed(player, arrowSource));

            // 副手上膛弩右键瞬发同样不能借主手白名单武器绕过
            when(player.getItemInHand(InteractionHand.OFF_HAND)).thenReturn(disallowedCrossbow);
            handler.onRightClickItem(new PlayerInteractEvent.RightClickItem(player, InteractionHand.OFF_HAND));
            Projectile bolt = mock(Projectile.class);
            when(bolt.getUUID()).thenReturn(UUID.randomUUID());
            when(bolt.getOwner()).thenReturn(player);
            handler.onEntityJoinLevel(new EntityJoinLevelEvent(bolt, level, false));

            DamageSource boltSource = mock(DamageSource.class);
            when(boltSource.getEntity()).thenReturn(player);
            when(boltSource.getDirectEntity()).thenReturn(bolt);
            assertFalse(handler.isAttackWeaponAllowed(player, boltSource));
        }
    }

    @Test void rightClickEquipableArmorIsBlockedIncludingPumpkinHeadAndAllowsShield() {
        ServerPlayer player = mock(ServerPlayer.class);
        Level level = mock(Level.class);
        when(level.isClientSide()).thenReturn(false);
        when(player.level()).thenReturn(level);
        when(player.blockPosition()).thenReturn(BlockPos.ZERO);
        when(player.getUUID()).thenReturn(UUID.randomUUID());

        LovinsWrathEventHandler handler = new LovinsWrathEventHandler();
        try (var rules = mockStatic(LovinsWrathRules.class, CALLS_REAL_METHODS)) {
            rules.when(() -> LovinsWrathRules.hasLovinsWrath(player)).thenReturn(true);
            rules.when(() -> LovinsWrathRules.isAllowedArmor(any())).thenReturn(false);
            rules.when(() -> LovinsWrathRules.isAllowedWeapon(any())).thenReturn(false);

            for (ItemStack armor : new ItemStack[]{new ItemStack(Items.DIAMOND_HELMET), new ItemStack(Items.ELYTRA)}) {
                when(player.getItemInHand(InteractionHand.MAIN_HAND)).thenReturn(armor);
                var event = new PlayerInteractEvent.RightClickItem(player, InteractionHand.MAIN_HAND);
                handler.onRightClickItem(event);
                assertTrue(event.isCanceled());
                assertEquals(InteractionResult.FAIL, event.getCancellationResult());
            }

            for (ItemStack wearableBlock : new ItemStack[]{new ItemStack(Items.CARVED_PUMPKIN), new ItemStack(Items.ZOMBIE_HEAD)}) {
                when(player.getItemInHand(InteractionHand.MAIN_HAND)).thenReturn(wearableBlock);
                var event = new PlayerInteractEvent.RightClickItem(player, InteractionHand.MAIN_HAND);
                handler.onRightClickItem(event);
                assertTrue(event.isCanceled());
                assertEquals(InteractionResult.PASS, event.getCancellationResult());
            }

            ItemStack shield = new ItemStack(Items.SHIELD);
            when(player.getItemInHand(InteractionHand.OFF_HAND)).thenReturn(shield);
            var shieldEvent = new PlayerInteractEvent.RightClickItem(player, InteractionHand.OFF_HAND);
            handler.onRightClickItem(shieldEvent);
            assertFalse(shieldEvent.isCanceled());
        }
    }
}
