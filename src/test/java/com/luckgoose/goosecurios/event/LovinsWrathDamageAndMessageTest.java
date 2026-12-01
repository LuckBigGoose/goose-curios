package com.luckgoose.goosecurios.event;

import com.luckgoose.goosecurios.config.LovinsWrathConfig;
import com.luckgoose.goosecurios.data.LovinsWrathSavedData;
import com.luckgoose.goosecurios.util.LovinsWrathRules;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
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
        try (var config = mockStatic(LovinsWrathConfig.class)) {
            config.when(LovinsWrathConfig::blockIronsSpellsDamage).thenReturn(false);
            assertFalse(LovinsWrathEventHandler.blocksDamage(true, true));
            assertFalse(LovinsWrathEventHandler.blocksDamage(false, true));
            assertTrue(LovinsWrathEventHandler.blocksDamage(true, false));
            config.when(LovinsWrathConfig::blockIronsSpellsDamage).thenReturn(true);
            assertTrue(LovinsWrathEventHandler.blocksDamage(true, true));
            assertFalse(LovinsWrathEventHandler.blocksDamage(false, true));
            assertTrue(LovinsWrathEventHandler.blocksDamage(false, false));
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
}
