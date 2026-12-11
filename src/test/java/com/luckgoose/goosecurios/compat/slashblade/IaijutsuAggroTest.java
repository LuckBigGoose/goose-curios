package com.luckgoose.goosecurios.compat.slashblade;

import com.luckgoose.goosecurios.client.IaijutsuParryEchoRenderer;
import com.luckgoose.goosecurios.config.IaijutsuIroncladConfig;
import com.luckgoose.goosecurios.network.IaijutsuFxPacket;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.Holder;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.warden.AngerLevel;
import net.minecraft.world.entity.monster.warden.AngerManagement;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.entity.projectile.ThrownEgg;
import net.minecraft.world.entity.projectile.ThrownEnderpearl;
import net.minecraft.world.entity.projectile.ThrownExperienceBottle;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class IaijutsuAggroTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @AfterEach
    void tearDown() {
        IaijutsuEventHandler.clearTauntLeasesForTest();
        IaijutsuIroncladState.clearAll();
    }

    private ServerLevel mockServerLevel(long gameTime, Difficulty difficulty) {
        ServerLevel level = mock(ServerLevel.class);
        MinecraftServer server = mock(MinecraftServer.class);
        PlayerList playerList = mock(PlayerList.class);
        when(level.isClientSide()).thenReturn(false);
        when(level.getGameTime()).thenReturn(gameTime);
        when(level.getDifficulty()).thenReturn(difficulty);
        when(level.dimension()).thenReturn(Level.OVERWORLD);
        when(level.getServer()).thenReturn(server);
        when(server.getPlayerList()).thenReturn(playerList);
        return level;
    }

    private ServerPlayer mockTauntingPlayer(ServerLevel level, UUID uuid) {
        ServerPlayer player = mock(ServerPlayer.class);
        when(player.getUUID()).thenReturn(uuid);
        when(player.getId()).thenReturn(101);
        when(player.level()).thenReturn(level);
        when(player.isAlive()).thenReturn(true);
        when(player.isCreative()).thenReturn(false);
        when(player.isSpectator()).thenReturn(false);
        when(player.canBeSeenAsEnemy()).thenReturn(true);
        when(player.getBoundingBox()).thenReturn(new AABB(-0.3D, 0.0D, -0.3D, 0.3D, 1.8D, 0.3D));
        when(player.getX()).thenReturn(0.0D);
        when(player.getY()).thenReturn(0.0D);
        when(player.getZ()).thenReturn(0.0D);
        when(level.getServer().getPlayerList().getPlayer(uuid)).thenReturn(player);
        return player;
    }

    @Test
    void candidateFilterSupportsModdedMonstersAndProtectsPetsAlliesAndCalmNeutrals() {
        ServerLevel level = mockServerLevel(100L, Difficulty.NORMAL);
        UUID playerUuid = UUID.randomUUID();
        ServerPlayer player = mockTauntingPlayer(level, playerUuid);

        // 1. 未实现 Enemy 接口但 MobCategory == MONSTER 的模组敌对生物应纳入吸引
        Mob moddedMonster = mock(Mob.class);
        @SuppressWarnings("unchecked")
        EntityType<Mob> monsterType = mock(EntityType.class);
        when(monsterType.getCategory()).thenReturn(MobCategory.MONSTER);
        when(moddedMonster.isAlive()).thenReturn(true);
        when(moddedMonster.isRemoved()).thenReturn(false);
        when(moddedMonster.isNoAi()).thenReturn(false);
        doReturn(monsterType).when(moddedMonster).getType();
        when(moddedMonster.canAttack(player)).thenReturn(true);
        assertTrue(IaijutsuEventHandler.isHostileAggroCandidate(moddedMonster, player));

        // 2. 已驯服宠物（即便属于 MONSTER 分类）必须排除
        TamableAnimal tamedMonster = mock(TamableAnimal.class);
        when(tamedMonster.isAlive()).thenReturn(true);
        doReturn(monsterType).when(tamedMonster).getType();
        when(tamedMonster.isTame()).thenReturn(true);
        when(tamedMonster.canAttack(player)).thenReturn(true);
        assertFalse(IaijutsuEventHandler.isHostileAggroCandidate(tamedMonster, player));

        // 3. 玩家召唤物（OwnableEntity 且主人非 Enemy）必须排除；敌对 Boss 的仆从（主人为 Enemy）允许吸引
        Mob playerSummon = mock(Mob.class, withSettings().extraInterfaces(Enemy.class, OwnableEntity.class));
        when(playerSummon.isAlive()).thenReturn(true);
        when(((OwnableEntity) playerSummon).getOwnerUUID()).thenReturn(playerUuid);
        when(((OwnableEntity) playerSummon).getOwner()).thenReturn(player);
        when(playerSummon.canAttack(player)).thenReturn(true);
        assertFalse(IaijutsuEventHandler.isHostileAggroCandidate(playerSummon, player));

        Monster bossOwner = mock(Monster.class);
        Mob bossMinion = mock(Mob.class, withSettings().extraInterfaces(Enemy.class, OwnableEntity.class));
        when(bossMinion.isAlive()).thenReturn(true);
        when(((OwnableEntity) bossMinion).getOwnerUUID()).thenReturn(UUID.randomUUID());
        when(((OwnableEntity) bossMinion).getOwner()).thenReturn(bossOwner);
        when(bossMinion.canAttack(player)).thenReturn(true);
        assertTrue(IaijutsuEventHandler.isHostileAggroCandidate(bossMinion, player));

        // 4. 未激怒且无目标的 NeutralMob（如末影人、僵尸猪灵）不主动拉仇恨；已激怒则纳入吸引
        Mob neutralHostile = mock(Mob.class, withSettings().extraInterfaces(Enemy.class, NeutralMob.class));
        when(neutralHostile.isAlive()).thenReturn(true);
        when(neutralHostile.canAttack(player)).thenReturn(true);
        when(((NeutralMob) neutralHostile).isAngry()).thenReturn(false);
        when(neutralHostile.getTarget()).thenReturn(null);
        assertFalse(IaijutsuEventHandler.isHostileAggroCandidate(neutralHostile, player));

        when(((NeutralMob) neutralHostile).isAngry()).thenReturn(true);
        assertTrue(IaijutsuEventHandler.isHostileAggroCandidate(neutralHostile, player));
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void idleBrainMobAngryNeutralWardenWitherAndFollowRangeGapAreAllHandled() {
        ServerLevel level = mockServerLevel(200L, Difficulty.HARD);
        UUID playerUuid = UUID.randomUUID();
        ServerPlayer player = mockTauntingPlayer(level, playerUuid);

        // 1. 空闲 Brain AI 生物（如猪灵/疣猪兽）：hasMemoryValue 为 false，但 REGISTERED 为 true，必须成功写入 ATTACK_TARGET 与 ANGRY_AT
        Monster brainMob = mock(Monster.class);
        Brain brain = mock(Brain.class);
        when(brainMob.getUUID()).thenReturn(UUID.randomUUID());
        when(brainMob.getBrain()).thenReturn(brain);
        when(brainMob.getTarget()).thenReturn(null);
        when(brain.hasMemoryValue(MemoryModuleType.ATTACK_TARGET)).thenReturn(false);
        when(brain.checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED)).thenReturn(true);
        when(brain.checkMemory(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE, MemoryStatus.REGISTERED)).thenReturn(true);
        when(brain.checkMemory(MemoryModuleType.ANGRY_AT, MemoryStatus.REGISTERED)).thenReturn(true);
        when(brain.getMemory(MemoryModuleType.ATTACK_TARGET)).thenReturn(Optional.empty());

        IaijutsuEventHandler.applyTauntToMob(brainMob, player, 10, 200L);

        verify(brainMob).setTarget(player);
        verify(brain).setMemory(MemoryModuleType.ATTACK_TARGET, player);
        verify(brain).eraseMemory(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE);
        verify(brain).setMemoryWithExpiry(MemoryModuleType.ANGRY_AT, playerUuid, 120L);

        // 2. 已激怒的中立敌对生物：同步 persistentAngerTarget 与剩余愤怒时长
        Mob angryNeutral = mock(Mob.class, withSettings().extraInterfaces(Enemy.class, NeutralMob.class));
        when(angryNeutral.getUUID()).thenReturn(UUID.randomUUID());
        when(((NeutralMob) angryNeutral).getPersistentAngerTarget()).thenReturn(UUID.randomUUID());
        when(((NeutralMob) angryNeutral).getRemainingPersistentAngerTime()).thenReturn(20);

        IaijutsuEventHandler.applyTauntToMob(angryNeutral, player, 10, 200L);

        verify((NeutralMob) angryNeutral).setPersistentAngerTarget(playerUuid);
        verify((NeutralMob) angryNeutral).setRemainingPersistentAngerTime(120);
        verify(angryNeutral).setTarget(player);

        // 3. 监守者：首次提升愤怒并 setAttackTarget；已锁定时不再重复调用 setAttackTarget（避免重置音爆冷却）
        Warden warden = mock(Warden.class);
        AngerManagement anger = mock(AngerManagement.class);
        when(warden.getUUID()).thenReturn(UUID.randomUUID());
        when(warden.getAngerManagement()).thenReturn(anger);
        when(anger.getActiveAnger(player)).thenReturn(0);
        when(warden.getTarget()).thenReturn(null);

        IaijutsuEventHandler.applyTauntToMob(warden, player, 10, 200L);
        verify(warden).increaseAngerAt(player, AngerLevel.ANGRY.getMinimumAnger() + 20, false);
        verify(warden, times(1)).setAttackTarget(player);

        when(anger.getActiveAnger(player)).thenReturn(AngerLevel.ANGRY.getMinimumAnger() + 20);
        when(warden.getTarget()).thenReturn(player);
        IaijutsuEventHandler.applyTauntToMob(warden, player, 10, 210L);
        verify(warden, times(1)).setAttackTarget(player);

        // 4. 凋灵：同步主头目标
        WitherBoss wither = mock(WitherBoss.class);
        when(wither.getUUID()).thenReturn(UUID.randomUUID());
        when(wither.getAlternativeTarget(0)).thenReturn(0);
        IaijutsuEventHandler.applyTauntToMob(wither, player, 10, 200L);
        verify(wither).setAlternativeTarget(0, 101);

        // 5. 超出生物自身 FOLLOW_RANGE（例如卫道士 12 格）但在 16 格吸引半径内：推进寻路，但硬直期间不推动
        Monster vindicator = mock(Monster.class);
        UUID vindicatorUuid = UUID.randomUUID();
        AttributeInstance followAttr = mock(AttributeInstance.class);
        PathNavigation nav = mock(PathNavigation.class);
        when(vindicator.getUUID()).thenReturn(vindicatorUuid);
        when(vindicator.getAttribute(Attributes.FOLLOW_RANGE)).thenReturn(followAttr);
        when(vindicator.getAttributeValue(Attributes.FOLLOW_RANGE)).thenReturn(12.0D);
        when(vindicator.getNavigation()).thenReturn(nav);
        when(nav.isDone()).thenReturn(true);
        when(vindicator.distanceToSqr(player)).thenReturn(15.0D * 15.0D);
        when(vindicator.getX()).thenReturn(15.0D);
        when(vindicator.getY()).thenReturn(0.0D);
        when(vindicator.getZ()).thenReturn(0.0D);

        IaijutsuEventHandler.applyTauntToMob(vindicator, player, 10, 200L);
        verify(nav, times(1)).moveTo(anyDouble(), anyDouble(), anyDouble(), eq(1.0D));

        IaijutsuIroncladState.applyTargetStagger(vindicatorUuid, 200L, 12);
        IaijutsuEventHandler.applyTauntToMob(vindicator, player, 10, 205L);
        verify(nav, times(1)).moveTo(anyDouble(), anyDouble(), anyDouble(), eq(1.0D));
    }

    @Test
    void tauntLeaseLocksTargetAgainstAiDropsAndUsesFullVerticalRadius() {
        ServerLevel level = mockServerLevel(500L, Difficulty.NORMAL);
        UUID playerUuid = UUID.randomUUID();
        ServerPlayer player = mockTauntingPlayer(level, playerUuid);

        Monster mob = mock(Monster.class);
        when(mob.getUUID()).thenReturn(UUID.randomUUID());
        when(mob.level()).thenReturn(level);
        when(mob.isAlive()).thenReturn(true);
        when(mob.isRemoved()).thenReturn(false);
        when(mob.isNoAi()).thenReturn(false);
        when(mob.canAttack(player)).thenReturn(true);
        when(mob.distanceToSqr(player)).thenReturn(14.0D * 14.0D);

        when(level.getEntitiesOfClass(eq(Mob.class), any(AABB.class), any())).thenReturn(List.of(mob));

        IaijutsuEventHandler.attractNearbyHostileAggro(player, 16.0D, 10);

        // 验证三维搜索盒垂直半径不再被截断为 8 格
        ArgumentCaptor<AABB> boxCaptor = ArgumentCaptor.forClass(AABB.class);
        verify(level).getEntitiesOfClass(eq(Mob.class), boxCaptor.capture(), any());
        AABB searchBox = boxCaptor.getValue();
        assertTrue(searchBox.maxY - searchBox.minY >= 32.0D,
                "Vertical search box must cover full +-16 blocks instead of clamping at +-8");

        // 租约期内，原版 AI 试图清空目标（null）或切换给普通村民/其他实体时必须被重定向回持刀玩家
        LivingEntity villager = mock(LivingEntity.class);
        LivingChangeTargetEvent clearEvent = new LivingChangeTargetEvent(
                mob, null, LivingChangeTargetEvent.LivingTargetType.MOB_TARGET);
        IaijutsuEventHandler.handleLivingChangeTarget(clearEvent, p -> p == player);
        assertSame(player, clearEvent.getNewTarget());

        LivingChangeTargetEvent hijackEvent = new LivingChangeTargetEvent(
                mob, villager, LivingChangeTargetEvent.LivingTargetType.MOB_TARGET);
        IaijutsuEventHandler.handleLivingChangeTarget(hijackEvent, p -> p == player);
        assertSame(player, hijackEvent.getNewTarget());

        // 玩家收刀/切走拔刀剑后，立即解除仇恨锁定，恢复原版 AI
        LivingChangeTargetEvent afterSwitchEvent = new LivingChangeTargetEvent(
                mob, villager, LivingChangeTargetEvent.LivingTargetType.MOB_TARGET);
        IaijutsuEventHandler.handleLivingChangeTarget(afterSwitchEvent, p -> false);
        assertSame(villager, afterSwitchEvent.getNewTarget());
    }

    @Test
    void peacefulDifficultySkipsAggroScanAndChineseLangUsesSwordMomentumName() throws Exception {
        ServerLevel peacefulLevel = mockServerLevel(100L, Difficulty.PEACEFUL);
        ServerPlayer player = mockTauntingPlayer(peacefulLevel, UUID.randomUUID());

        IaijutsuEventHandler.attractNearbyHostileAggro(player, 16.0D, 10);
        verify(peacefulLevel, never()).getEntitiesOfClass(eq(Mob.class), any(), any());

        String zhLang = Files.readString(
                Path.of("src/main/resources/assets/goose_curios/lang/zh_cn.json"),
                StandardCharsets.UTF_8);
        assertFalse(zhLang.contains("剑压"), "zh_cn.json must not contain legacy term 剑压");
        assertTrue(zhLang.contains("层剑势"), "zh_cn.json must contain renamed term 剑势");
        assertTrue(zhLang.contains("剑势叠层音效"), "zh_cn.json settings must use 剑势叠层音效");
    }

    @Test
    void attackEntityLockoutBlocksManualSwingsButAllowsAuthorizedMeleeCounterSAs() {
        ServerLevel level = mockServerLevel(600L, Difficulty.NORMAL);
        UUID playerUuid = UUID.randomUUID();
        ServerPlayer player = mockTauntingPlayer(level, playerUuid);
        LivingEntity target = mock(LivingEntity.class);
        IaijutsuIroncladState.setEquippedCount(playerUuid, 1);

        // 1. 未触发反击 SA 时，主动左键平砍（onClick = false）必须拦截
        AttackEntityEvent manualAttack = new AttackEntityEvent(player, target);
        IaijutsuEventHandler.handleAttackEntity(manualAttack, s -> true, (p, saAuth) -> saAuth && false);
        assertTrue(manualAttack.isCanceled(), "Manual left-click while idle must be canceled");

        // 2. 即使残留异常 onClick = true，但未处于反击 SA 授权期内，仍必须拦截
        AttackEntityEvent rogueOnClick = new AttackEntityEvent(player, target);
        IaijutsuEventHandler.handleAttackEntity(rogueOnClick, s -> true, (p, saAuth) -> saAuth && true);
        assertTrue(rogueOnClick.isCanceled(), "Unauthorized attack without counter SA buff must be canceled");

        // 3. 达成格挡并左键触发反击 SA（进入 activeSaBuffTicksRemaining > 0 授权期）
        IaijutsuIroncladState.Params params = IaijutsuIroncladState.Params.defaults();
        IaijutsuIroncladState.PlayerData data = IaijutsuIroncladState.getOrCreate(playerUuid);
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 1L, params));
        IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params);
        assertTrue(IaijutsuIroncladState.triggerLeftClickCounter(data, 2L, params).triggered());
        assertTrue(data.isExecutingSaAuthorized());

        // 3a. 反击 SA 期间玩家尝试手动左键平砍（onClick = false）：仍必须拦截
        AttackEntityEvent manualDuringSa = new AttackEntityEvent(player, target);
        IaijutsuEventHandler.handleAttackEntity(manualDuringSa, s -> true, (p, saAuth) -> saAuth && false);
        assertTrue(manualDuringSa.isCanceled(), "Manual left-click during SA window must still be canceled");

        // 3b. 反击 SA 内部经 AttackManager.doMeleeAttack 置位 onClick = true（如旋刃/平突/樱花终结/虚空斩）：必须放行！
        AttackEntityEvent counterSaMelee = new AttackEntityEvent(player, target);
        IaijutsuEventHandler.handleAttackEntity(counterSaMelee, s -> true, (p, saAuth) -> saAuth && true);
        assertFalse(counterSaMelee.isCanceled(),
                "Authorized counter SA melee hit (CircleSlash/Piercing/SakuraEnd/VoidSlash) must NOT be canceled");
    }

    @Test
    void aggroBlacklistAndUnequipTauntLeaseCleanupWorkCleanly() {
        ServerLevel level = mockServerLevel(700L, Difficulty.NORMAL);
        UUID playerUuid = UUID.randomUUID();
        ServerPlayer player = mockTauntingPlayer(level, playerUuid);

        Monster zombie = mock(Monster.class);
        when(zombie.getUUID()).thenReturn(UUID.randomUUID());
        when(zombie.level()).thenReturn(level);
        when(zombie.isAlive()).thenReturn(true);
        when(zombie.isRemoved()).thenReturn(false);
        when(zombie.isNoAi()).thenReturn(false);
        doReturn(EntityType.ZOMBIE).when(zombie).getType();
        when(zombie.canAttack(player)).thenReturn(true);
        when(zombie.distanceToSqr(player)).thenReturn(100.0D);

        assertFalse(IaijutsuEventHandler.isHostileAggroCandidate(zombie, player,
                id -> new ResourceLocation("minecraft", "zombie").equals(id)));
        assertTrue(IaijutsuEventHandler.isHostileAggroCandidate(zombie, player,
                id -> new ResourceLocation("faded_conquest_2", "faded_king").equals(id)));

        when(level.getEntitiesOfClass(eq(Mob.class), any(AABB.class), any())).thenReturn(List.of(zombie));
        IaijutsuEventHandler.attractNearbyHostileAggro(player, 16.0D, 10);

        LivingEntity villager = mock(LivingEntity.class);
        LivingChangeTargetEvent lockedEvt = new LivingChangeTargetEvent(
                zombie, villager, LivingChangeTargetEvent.LivingTargetType.MOB_TARGET);
        IaijutsuEventHandler.handleLivingChangeTarget(lockedEvt, p -> p == player);
        assertSame(player, lockedEvt.getNewTarget());

        // 摘下饰品清理该玩家全部嘲讽租约后，目标切换立即恢复自由
        IaijutsuEventHandler.clearTauntLeasesForPlayer(playerUuid);
        LivingChangeTargetEvent unlockedEvt = new LivingChangeTargetEvent(
                zombie, villager, LivingChangeTargetEvent.LivingTargetType.MOB_TARGET);
        IaijutsuEventHandler.handleLivingChangeTarget(unlockedEvt, p -> p == player);
        assertSame(villager, unlockedEvt.getNewTarget());
    }

    @Test
    @SuppressWarnings("unchecked")
    void harmlessFriendlyProjectilesAreRejectedAndAttributedBossAttacksWithin32BlocksAreBlockable() {
        ServerLevel level = mockServerLevel(800L, Difficulty.NORMAL);
        UUID playerUuid = UUID.randomUUID();
        ServerPlayer defender = mockTauntingPlayer(level, playerUuid);

        // 1. 无害道具弹射物与 0 伤害箭、自射/友伤箭均不可触发弹反
        assertTrue(IaijutsuEventHandler.isHarmlessOrFriendlyProjectile(defender, mock(Snowball.class)));
        assertTrue(IaijutsuEventHandler.isHarmlessOrFriendlyProjectile(defender, mock(ThrownEgg.class)));
        assertTrue(IaijutsuEventHandler.isHarmlessOrFriendlyProjectile(defender, mock(FishingHook.class)));
        assertTrue(IaijutsuEventHandler.isHarmlessOrFriendlyProjectile(defender, mock(ThrownEnderpearl.class)));
        assertTrue(IaijutsuEventHandler.isHarmlessOrFriendlyProjectile(defender, mock(ThrownExperienceBottle.class)));

        AbstractArrow zeroDmgArrow = mock(AbstractArrow.class);
        when(zeroDmgArrow.getBaseDamage()).thenReturn(0.0D);
        assertTrue(IaijutsuEventHandler.isHarmlessOrFriendlyProjectile(defender, zeroDmgArrow));

        Player teammate = mock(Player.class);
        when(defender.canHarmPlayer(teammate)).thenReturn(false);
        AbstractArrow teammateArrow = mock(AbstractArrow.class);
        when(teammateArrow.getBaseDamage()).thenReturn(2.0D);
        when(teammateArrow.getOwner()).thenReturn(teammate);
        assertTrue(IaijutsuEventHandler.isHarmlessOrFriendlyProjectile(defender, teammateArrow));

        Monster hostileSkeleton = mock(Monster.class);
        AbstractArrow enemyArrow = mock(AbstractArrow.class);
        when(enemyArrow.getBaseDamage()).thenReturn(2.0D);
        when(enemyArrow.getOwner()).thenReturn(hostileSkeleton);
        assertFalse(IaijutsuEventHandler.isHarmlessOrFriendlyProjectile(defender, enemyArrow));

        // 2. 无归属 MAGIC（原版中毒）/ GENERIC / THORNS 仍拒绝格挡；带 Boss 归属的 MAGIC / GENERIC / direct==null 技能在 32 格内允许格挡
        Holder<DamageType> magicHolder = mock(Holder.class);
        when(magicHolder.unwrapKey()).thenReturn(Optional.of(DamageTypes.MAGIC));
        Holder<DamageType> genericHolder = mock(Holder.class);
        when(genericHolder.unwrapKey()).thenReturn(Optional.of(DamageTypes.GENERIC));
        Holder<DamageType> sonicHolder = mock(Holder.class);
        when(sonicHolder.unwrapKey()).thenReturn(Optional.of(DamageTypes.SONIC_BOOM));

        DamageSource unattributedPoison = mock(DamageSource.class);
        when(unattributedPoison.is(DamageTypes.MAGIC)).thenReturn(true);
        when(unattributedPoison.typeHolder()).thenReturn(magicHolder);
        assertFalse(IaijutsuEventHandler.isBlockableDirectAttack(defender, unattributedPoison));

        DamageSource unattributedGeneric = mock(DamageSource.class);
        when(unattributedGeneric.is(DamageTypes.GENERIC)).thenReturn(true);
        when(unattributedGeneric.typeHolder()).thenReturn(genericHolder);
        assertFalse(IaijutsuEventHandler.isBlockableDirectAttack(defender, unattributedGeneric));

        Monster boss = mock(Monster.class);
        when(defender.distanceToSqr(boss)).thenReturn(24.0D * 24.0D);

        DamageSource bossMagicWave = mock(DamageSource.class);
        when(bossMagicWave.is(DamageTypes.MAGIC)).thenReturn(true);
        when(bossMagicWave.getEntity()).thenReturn(boss);
        when(bossMagicWave.typeHolder()).thenReturn(magicHolder);
        assertTrue(IaijutsuEventHandler.isBlockableDirectAttack(defender, bossMagicWave));

        DamageSource bossSonicBoom = mock(DamageSource.class);
        when(bossSonicBoom.getEntity()).thenReturn(boss);
        when(bossSonicBoom.getDirectEntity()).thenReturn(null);
        when(bossSonicBoom.typeHolder()).thenReturn(sonicHolder);
        assertTrue(IaijutsuEventHandler.isBlockableDirectAttack(defender, bossSonicBoom));

        // 96 格以内的超远 Boss 技能（如异界巨蛇激光 / 帝王云鲸坠石）允许格挡，超出 96 格上限仍拒绝格挡
        when(defender.distanceToSqr(boss)).thenReturn(48.0D * 48.0D);
        assertTrue(IaijutsuEventHandler.isBlockableDirectAttack(defender, bossSonicBoom));
        when(defender.distanceToSqr(boss)).thenReturn(120.0D * 120.0D);
        assertFalse(IaijutsuEventHandler.isBlockableDirectAttack(defender, bossSonicBoom));

        // 雪球即使作为 DamageSource 直击也不可格挡，而敌对箭矢可格挡
        DamageSource snowballSrc = mock(DamageSource.class);
        when(snowballSrc.getDirectEntity()).thenReturn(mock(Snowball.class));
        assertFalse(IaijutsuEventHandler.isBlockableDirectAttack(defender, snowballSrc));

        DamageSource enemyArrowSrc = mock(DamageSource.class);
        when(enemyArrowSrc.getDirectEntity()).thenReturn(enemyArrow);
        assertTrue(IaijutsuEventHandler.isBlockableDirectAttack(defender, enemyArrowSrc));
    }

    @Test
    void targetEchoPacketAndShortParryStaggerLockAndRenderTypeFilteringAllWork() {
        // 1. TARGET_ECHO 同步包编解码
        IaijutsuFxPacket perfEcho = IaijutsuFxPacket.targetEcho(42, true, true);
        FriendlyByteBuf buf1 = new FriendlyByteBuf(Unpooled.buffer());
        IaijutsuFxPacket.encode(perfEcho, buf1);
        IaijutsuFxPacket dec1 = IaijutsuFxPacket.decode(buf1);
        assertEquals(IaijutsuFxPacket.Kind.TARGET_ECHO, dec1.kind());
        assertEquals(42, dec1.actorEntityId());
        assertTrue(dec1.isPerfect());
        assertFalse(dec1.isPrecise());
        assertTrue(dec1.isFullStackAzure());

        IaijutsuFxPacket precEcho = IaijutsuFxPacket.targetEcho(99, false, false);
        FriendlyByteBuf buf2 = new FriendlyByteBuf(Unpooled.buffer());
        IaijutsuFxPacket.encode(precEcho, buf2);
        IaijutsuFxPacket dec2 = IaijutsuFxPacket.decode(buf2);
        assertEquals(IaijutsuFxPacket.Kind.TARGET_ECHO, dec2.kind());
        assertEquals(99, dec2.actorEntityId());
        assertFalse(dec2.isPerfect());
        assertTrue(dec2.isPrecise());
        assertFalse(dec2.isFullStackAzure());

        // 2. 短暂击昏（完美 12t / 精准 6t）：封锁移动修饰符、拉弓与新投射物，到期/清理后干净恢复
        ServerLevel level = mockServerLevel(900L, Difficulty.NORMAL);
        Monster skeleton = mock(Monster.class);
        UUID skelUuid = UUID.randomUUID();
        when(skeleton.getUUID()).thenReturn(skelUuid);
        when(skeleton.level()).thenReturn(level);

        AttributeInstance speedAttr = new AttributeInstance(Attributes.MOVEMENT_SPEED, a -> {});
        when(skeleton.getAttribute(Attributes.MOVEMENT_SPEED)).thenReturn(speedAttr);

        IaijutsuIroncladState.applyTargetStagger(skelUuid, level.dimension(), 900L, 6);
        IaijutsuEventHandler.applyTargetStaggerSlow(skeleton);
        AttributeModifier mod = speedAttr.getModifier(IaijutsuEventHandler.TARGET_STAGGER_SPEED_UUID);
        assertNotNull(mod);
        assertEquals(-1.0D, mod.getAmount(), 1.0E-6D);

        AbstractArrow newArrow = mock(AbstractArrow.class);
        when(newArrow.getOwner()).thenReturn(skeleton);
        EntityJoinLevelEvent liveJoin = new EntityJoinLevelEvent(newArrow, level, false);
        IaijutsuEventHandler.handleStaggeredProjectileSpawn(liveJoin);
        assertTrue(liveJoin.isCanceled(), "Short-stunned mob must not spawn projectiles");

        ItemStack bow = mock(ItemStack.class);
        when(bow.isEmpty()).thenReturn(false);
        when(bow.getUseAnimation()).thenReturn(UseAnim.BOW);
        LivingEntityUseItemEvent.Start mobUseEvt = new LivingEntityUseItemEvent.Start(skeleton, bow, 72000);
        IaijutsuEventHandler.handleStaggeredUseItemStart(mobUseEvt);
        assertTrue(mobUseEvt.isCanceled(), "Short-stunned mob must not start bow use");

        IaijutsuIroncladState.clearTargetStagger(skelUuid);
        IaijutsuEventHandler.removeTargetStaggerSlow(skeleton);
        assertNull(speedAttr.getModifier(IaijutsuEventHandler.TARGET_STAGGER_SPEED_UUID));

        // 3. 白影模型 RenderType 过滤与贴图提取实测（严防 toString 含 "texture" 被误杀！）
        ResourceLocation zombieTex = new ResourceLocation("minecraft", "textures/entity/zombie/zombie.png");
        RenderType cutoutNoCull = RenderType.entityCutoutNoCull(zombieTex);
        assertTrue(IaijutsuParryEchoRenderer.shouldAcceptRenderType(cutoutNoCull),
                "Entity cutoutNoCull must be accepted for white echo");
        assertTrue(IaijutsuParryEchoRenderer.shouldAcceptRenderType(RenderType.entityCutout(zombieTex)));
        assertTrue(IaijutsuParryEchoRenderer.shouldAcceptRenderType(RenderType.entitySolid(zombieTex)));
        assertTrue(IaijutsuParryEchoRenderer.shouldAcceptRenderType(RenderType.entityTranslucent(zombieTex)));
        assertFalse(IaijutsuParryEchoRenderer.shouldAcceptRenderType(RenderType.entityShadow(zombieTex)),
                "Entity shadow must NOT be duplicated into white echo");
        assertFalse(IaijutsuParryEchoRenderer.shouldAcceptRenderType(RenderType.armorGlint()));
        assertFalse(IaijutsuParryEchoRenderer.shouldAcceptRenderType(RenderType.leash()));
        assertFalse(IaijutsuParryEchoRenderer.shouldAcceptRenderType(RenderType.text(zombieTex)));
        assertEquals(zombieTex, IaijutsuParryEchoRenderer.extractTextureFromRenderType(cutoutNoCull, null),
                "SRG-safe reflection must extract exact entity texture from CompositeRenderType");
    }

    @Test
    void guardCancelDuringActiveCounterSaEntersGuardingWithoutClearingActiveSaBuff() {
        IaijutsuIroncladState.Params params = IaijutsuIroncladState.Params.defaults();
        IaijutsuIroncladState.PlayerData data = new IaijutsuIroncladState.PlayerData();

        // 积蓄 2 层剑势 → 完美格挡 → 左键触发反击 SA
        for (int t = 0; t < 40; t++) {
            IaijutsuIroncladState.tick(data, true, params);
        }
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 1L, params));
        IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params);
        var counter = IaijutsuIroncladState.triggerLeftClickCounter(data, 2L, params);
        assertTrue(counter.triggered());
        assertTrue(data.isExecutingSaAuthorized());
        double expectedMult = counter.multiplier();
        assertTrue(expectedMult > 3.5D);

        // SA / 收刀后摇中途立即右键架刀（Guard Cancel）：成功进入 GUARDING，同时保留已生成 SA 的增伤授权
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 3L, params));
        assertEquals(IaijutsuIroncladState.Phase.GUARDING, data.phase());
        assertTrue(data.isExecutingSaAuthorized(),
                "Guard cancel must preserve activeSaBuffTicksRemaining for already-spawned SA entities");
        assertEquals(expectedMult, data.executingSaMultiplier(), 1.0E-6D);
    }

    @Test
    void wearerModifierCleanupPreservesTargetStaggerSlowAndDeathListenerUsesLowestNonCanceledPriority() throws Exception {
        LivingEntity entity = mock(LivingEntity.class);
        UUID uuid = UUID.randomUUID();
        when(entity.getUUID()).thenReturn(uuid);
        AttributeInstance speedAttr = new AttributeInstance(Attributes.MOVEMENT_SPEED, a -> {});
        when(entity.getAttribute(Attributes.MOVEMENT_SPEED)).thenReturn(speedAttr);

        speedAttr.addTransientModifier(new AttributeModifier(
                IaijutsuEventHandler.SHEATHED_SPEED_UUID, "sheathed", 0.25D, AttributeModifier.Operation.MULTIPLY_TOTAL));
        speedAttr.addTransientModifier(new AttributeModifier(
                IaijutsuEventHandler.GUARD_SLOW_UUID, "guard_slow", -0.45D, AttributeModifier.Operation.MULTIPLY_TOTAL));
        IaijutsuEventHandler.applyTargetStaggerSlow(entity);

        IaijutsuEventHandler.removeWearerMovementModifiers(entity);
        assertNull(speedAttr.getModifier(IaijutsuEventHandler.SHEATHED_SPEED_UUID));
        assertNull(speedAttr.getModifier(IaijutsuEventHandler.GUARD_SLOW_UUID));
        assertNotNull(speedAttr.getModifier(IaijutsuEventHandler.TARGET_STAGGER_SPEED_UUID),
                "removeWearerMovementModifiers must never strip TARGET_STAGGER_SPEED_UUID");

        IaijutsuEventHandler.removeTargetStaggerSlow(entity);
        assertNull(speedAttr.getModifier(IaijutsuEventHandler.TARGET_STAGGER_SPEED_UUID));

        var onDeathMethod = IaijutsuEventHandler.class.getMethod(
                "onLivingDeath", net.minecraftforge.event.entity.living.LivingDeathEvent.class);
        var sub = onDeathMethod.getAnnotation(net.minecraftforge.eventbus.api.SubscribeEvent.class);
        assertNotNull(sub);
        assertEquals(net.minecraftforge.eventbus.api.EventPriority.LOWEST, sub.priority());
        assertFalse(sub.receiveCanceled());
    }

    @Test
    @SuppressWarnings("unchecked")
    void cy3BossGuardCompatibilityFixesWorkWithoutBreakingAntiCheeseInvariants() {
        // 1. 离散弹幕实体与伤害类型豁免（突变花孢子炸弹、帝王云鲸云球、天境云晶等），同时保留真实持续区域/吐息过滤
        assertFalse(IaijutsuEventHandler.isContinuousHazardEntityId("spore_bomb"));
        assertFalse(IaijutsuEventHandler.isContinuousHazardEntityId("cloud_shot"));
        assertFalse(IaijutsuEventHandler.isContinuousHazardEntityId("cloud_crystal"));
        assertFalse(IaijutsuEventHandler.isContinuousHazardEntityId("spore_ball"));
        assertFalse(IaijutsuEventHandler.isContinuousHazardEntityId("spore_bottle"));
        assertFalse(IaijutsuEventHandler.isContinuousHazardEntityId("spore_projectile"));
        assertFalse(IaijutsuEventHandler.isContinuousHazardEntityId("dragons_breath_arrow"));
        assertFalse(IaijutsuEventHandler.isDotDamageTypeId("cloud_crystal"));
        assertFalse(IaijutsuEventHandler.isDotDamageTypeId("spore_bomb"));
        assertFalse(IaijutsuEventHandler.isDotDamageTypeId("cloud_shot"));

        assertTrue(IaijutsuEventHandler.isContinuousHazardEntityId("spore_cloud"));
        assertTrue(IaijutsuEventHandler.isContinuousHazardEntityId("poison_aura"));
        assertTrue(IaijutsuEventHandler.isContinuousHazardEntityId("vfx_purple_aura"));
        assertTrue(IaijutsuEventHandler.isContinuousHazardEntityId("hail_cloud"));
        assertTrue(IaijutsuEventHandler.isContinuousHazardEntityId("hell_cloud"));
        assertTrue(IaijutsuEventHandler.isContinuousHazardEntityId("monsoon_cloud"));
        assertTrue(IaijutsuEventHandler.isContinuousHazardEntityId("acid_pool"));
        assertTrue(IaijutsuEventHandler.isContinuousHazardEntityId("fire_breath_projectile"));
        assertTrue(IaijutsuEventHandler.isContinuousHazardEntityId("dragon_breath_projectile"));
        assertTrue(IaijutsuEventHandler.isContinuousHazardEntityId("poison_breath_projectile"));
        assertTrue(IaijutsuEventHandler.isContinuousHazardEntityId("ashen_breath"));
        assertTrue(IaijutsuEventHandler.isDotDamageTypeId("bleeding"));
        assertTrue(IaijutsuEventHandler.isDotDamageTypeId("void_spore"));
        assertTrue(IaijutsuEventHandler.isDotDamageTypeId("dragon_breath"));
        assertTrue(IaijutsuEventHandler.isDotDamageTypeId("poison_cloud"));
        assertTrue(IaijutsuEventHandler.isDotDamageTypeId("abyssal_burn"));

        // 2. CY3 MCreator 1 参无归属战斗伤害（化石鱼、死亡到临者、巨型迷离眼、死骸船长）可格挡且可正确通过角度判定
        Player defender = mock(Player.class);
        UUID defenderUuid = UUID.randomUUID();
        when(defender.getUUID()).thenReturn(defenderUuid);
        when(defender.getX()).thenReturn(0.0D);
        when(defender.getY()).thenReturn(0.0D);
        when(defender.getZ()).thenReturn(0.0D);
        when(defender.getBbHeight()).thenReturn(1.8F);
        when(defender.getBoundingBox()).thenReturn(new AABB(-0.3D, 0.0D, -0.3D, 0.3D, 1.8D, 0.3D));
        when(defender.getEyePosition()).thenReturn(new Vec3(0.0D, 1.62D, 0.0D));
        when(defender.getLookAngle()).thenReturn(new Vec3(0.0D, 0.0D, 1.0D));
        defender.tickCount = 200;

        Holder<DamageType> mobAtkHolder = mock(Holder.class);
        when(mobAtkHolder.unwrapKey()).thenReturn(Optional.of(DamageTypes.MOB_ATTACK));
        DamageSource oneArgMobAttack = mock(DamageSource.class);
        when(oneArgMobAttack.is(DamageTypes.MOB_ATTACK)).thenReturn(true);
        when(oneArgMobAttack.typeHolder()).thenReturn(mobAtkHolder);
        assertTrue(IaijutsuEventHandler.isBlockableDirectAttack(defender, oneArgMobAttack));
        assertTrue(IaijutsuEventHandler.isInFrontGuardArc(defender, oneArgMobAttack, 180.0D));

        Holder<DamageType> explosionHolder = mock(Holder.class);
        when(explosionHolder.unwrapKey()).thenReturn(Optional.of(DamageTypes.EXPLOSION));
        DamageSource oneArgExplosion = mock(DamageSource.class);
        when(oneArgExplosion.is(DamageTypeTags.IS_EXPLOSION)).thenReturn(true);
        when(oneArgExplosion.typeHolder()).thenReturn(explosionHolder);
        assertTrue(IaijutsuEventHandler.isBlockableDirectAttack(defender, oneArgExplosion));
        assertTrue(IaijutsuEventHandler.isInFrontGuardArc(defender, oneArgExplosion, 180.0D));

        // 3. 柯尼利亚船长同 tick setLastHurtByMob + 无归属 MAGIC 放行，但过时/无归属 MAGIC（中毒/虚空化）仍拒绝
        Holder<DamageType> magicHolder = mock(Holder.class);
        when(magicHolder.unwrapKey()).thenReturn(Optional.of(DamageTypes.MAGIC));
        DamageSource unattributedMagic = mock(DamageSource.class);
        when(unattributedMagic.is(DamageTypes.MAGIC)).thenReturn(true);
        when(unattributedMagic.typeHolder()).thenReturn(magicHolder);
        assertFalse(IaijutsuEventHandler.isBlockableDirectAttack(defender, unattributedMagic));

        Monster cornelia = mock(Monster.class);
        when(cornelia.isAlive()).thenReturn(true);
        when(cornelia.getBoundingBox()).thenReturn(new AABB(-0.4D, 0.0D, 2.5D, 0.4D, 2.0D, 3.3D));
        when(defender.distanceToSqr(cornelia)).thenReturn(9.0D);
        when(defender.getLastHurtByMob()).thenReturn(cornelia);
        when(defender.getLastHurtByMobTimestamp()).thenReturn(200);
        assertTrue(IaijutsuEventHandler.isBlockableDirectAttack(defender, unattributedMagic));
        assertTrue(IaijutsuEventHandler.isInFrontGuardArc(defender, unattributedMagic, 180.0D));

        // 柯尼利亚在正背后时仍判为背刺
        when(cornelia.getBoundingBox()).thenReturn(new AABB(-0.4D, 0.0D, -3.3D, 0.4D, 2.0D, -2.5D));
        assertFalse(IaijutsuEventHandler.isInFrontGuardArc(defender, unattributedMagic, 180.0D));

        // 时间戳滞后 1 tick（如后续 tick 的中毒/虚空化 DoT）立即拒绝
        when(defender.getLastHurtByMobTimestamp()).thenReturn(199);
        assertFalse(IaijutsuEventHandler.isBlockableDirectAttack(defender, unattributedMagic));
        when(defender.getLastHurtByMob()).thenReturn(null);

        // 4. 无归属 GENERIC：隔离环境拒绝，存在近身交战敌对目标时放行
        Holder<DamageType> genericHolder = mock(Holder.class);
        when(genericHolder.unwrapKey()).thenReturn(Optional.of(DamageTypes.GENERIC));
        DamageSource unattributedGeneric = mock(DamageSource.class);
        when(unattributedGeneric.is(DamageTypes.GENERIC)).thenReturn(true);
        when(unattributedGeneric.typeHolder()).thenReturn(genericHolder);
        assertFalse(IaijutsuEventHandler.isBlockableDirectAttack(defender, unattributedGeneric));

        ServerLevel level = mockServerLevel(500L, Difficulty.HARD);
        when(defender.level()).thenReturn(level);
        Monster nearbyMob = mock(Monster.class);
        when(nearbyMob.isAlive()).thenReturn(true);
        when(nearbyMob.getTarget()).thenReturn(defender);
        when(nearbyMob.getBoundingBox()).thenReturn(new AABB(-0.4D, 0.0D, 1.5D, 0.4D, 2.0D, 2.3D));
        when(defender.distanceToSqr(nearbyMob)).thenReturn(4.0D);
        when(level.getEntitiesOfClass(eq(LivingEntity.class), any(AABB.class), any())).thenReturn(List.of(nearbyMob));
        assertTrue(IaijutsuEventHandler.isBlockableDirectAttack(defender, unattributedGeneric));
        assertTrue(IaijutsuEventHandler.isInFrontGuardArc(defender, oneArgMobAttack, 180.0D));

        // 若场上唯一敌对目标完全位于正后方，1 参无归属 MOB_ATTACK 仍严格判定为背刺
        when(nearbyMob.getBoundingBox()).thenReturn(new AABB(-0.4D, 0.0D, -2.5D, 0.4D, 2.0D, -1.7D));
        assertFalse(IaijutsuEventHandler.isInFrontGuardArc(defender, oneArgMobAttack, 180.0D));

        // 5. 角度几何修复：头顶坠石（云鲸）、脚下引爆（巨蛇）、高大贴脸重叠（渊眼苍龙），且真背刺绝不误放行
        Monster aerwhaleBehind = mock(Monster.class);
        when(aerwhaleBehind.getBoundingBox()).thenReturn(new AABB(-2.0D, 4.0D, -12.0D, 2.0D, 8.0D, -8.0D));
        DamageSource fallingRock = mock(DamageSource.class);
        when(fallingRock.is(DamageTypes.FALLING_BLOCK)).thenReturn(true);
        when(fallingRock.getDirectEntity()).thenReturn(aerwhaleBehind);
        when(fallingRock.getEntity()).thenReturn(aerwhaleBehind);
        assertTrue(IaijutsuEventHandler.isInFrontGuardArc(defender, fallingRock, 180.0D));

        DamageSource footExplosion = mock(DamageSource.class);
        when(footExplosion.is(DamageTypeTags.IS_EXPLOSION)).thenReturn(true);
        when(footExplosion.getSourcePosition()).thenReturn(new Vec3(0.0D, 0.0D, 0.0D));
        assertTrue(IaijutsuEventHandler.isInFrontGuardArc(defender, footExplosion, 180.0D));

        DamageSource rearExplosion = mock(DamageSource.class);
        when(rearExplosion.is(DamageTypeTags.IS_EXPLOSION)).thenReturn(true);
        when(rearExplosion.getSourcePosition()).thenReturn(new Vec3(0.0D, 0.5D, -3.5D));
        assertFalse(IaijutsuEventHandler.isInFrontGuardArc(defender, rearExplosion, 180.0D));

        // 渊眼苍龙（1.0 x 7.6 狭长高大碰撞箱）贴脸冲刺半身滑过眼位，或玩家微俯视时仍判正面可挡
        Monster jabberwock = mock(Monster.class);
        when(jabberwock.getBoundingBox()).thenReturn(new AABB(-0.5D, 0.0D, -0.7D, 0.5D, 7.6D, 0.3D));
        DamageSource jabberHit = mock(DamageSource.class);
        when(jabberHit.getDirectEntity()).thenReturn(jabberwock);
        when(jabberHit.getEntity()).thenReturn(jabberwock);
        assertTrue(IaijutsuEventHandler.isInFrontGuardArc(defender, jabberHit, 180.0D));

        when(defender.getLookAngle()).thenReturn(new Vec3(0.0D, -0.34D, 0.94D));
        when(jabberwock.getBoundingBox()).thenReturn(new AABB(-0.5D, 0.0D, 0.1D, 0.5D, 7.6D, 1.1D));
        assertTrue(IaijutsuEventHandler.isInFrontGuardArc(defender, jabberHit, 180.0D));

        // 真背刺：高大 Boss 完全站在身后 2 格时，即便玩家抬头 45° 仍必须判为背刺
        when(defender.getLookAngle()).thenReturn(new Vec3(0.0D, 0.707D, 0.707D));
        when(jabberwock.getBoundingBox()).thenReturn(new AABB(-0.5D, 0.0D, -2.5D, 0.5D, 8.0D, -1.5D));
        assertFalse(IaijutsuEventHandler.isInFrontGuardArc(defender, jabberHit, 180.0D));

        // 6. 精准/完美格挡同 tick 受击负面状态护盾与击退护盾（精确单 tick 生效、不拦截增益/中性效果、未格挡立即清除）
        assertTrue(Boolean.TRUE.equals(IaijutsuIroncladConfig.PRECISE_GUARD_BLOCKS_ON_HIT_HARMFUL_EFFECTS.getDefault()));
        try {
            IaijutsuEventHandler.armGuardDebuffShield(defenderUuid, 500L);
            IaijutsuEventHandler.armGuardKnockbackShield(defenderUuid, 500L);

            assertTrue(IaijutsuEventHandler.shouldDenyGuardedHarmfulEffect(
                    defender, new MobEffectInstance(MobEffects.POISON, 100, 1), 500L));
            assertTrue(IaijutsuEventHandler.shouldDenyGuardedHarmfulEffect(
                    defender, new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 0), 500L));
            assertFalse(IaijutsuEventHandler.shouldDenyGuardedHarmfulEffect(
                    defender, new MobEffectInstance(MobEffects.REGENERATION, 100, 0), 500L));
            assertFalse(IaijutsuEventHandler.shouldDenyGuardedHarmfulEffect(
                    defender, new MobEffectInstance(MobEffects.GLOWING, 100, 0), 500L));
            assertFalse(IaijutsuEventHandler.shouldDenyGuardedHarmfulEffect(
                    defender, new MobEffectInstance(MobEffects.POISON, 100, 1), 501L));

            assertTrue(IaijutsuEventHandler.shouldCancelGuardedKnockback(defender, 500L));
            assertFalse(IaijutsuEventHandler.shouldCancelGuardedKnockback(defender, 501L));

            IaijutsuEventHandler.clearGuardHitShields(defenderUuid);
            assertFalse(IaijutsuEventHandler.shouldDenyGuardedHarmfulEffect(
                    defender, new MobEffectInstance(MobEffects.POISON, 100, 1), 500L));
            assertFalse(IaijutsuEventHandler.shouldCancelGuardedKnockback(defender, 500L));
        } finally {
            IaijutsuEventHandler.clearGuardHitShields(defenderUuid);
        }
    }
}
