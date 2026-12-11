package com.luckgoose.goosecurios.event;

import com.luckgoose.goosecurios.advancement.GooseAdvancements;
import com.luckgoose.goosecurios.command.LovinsWrathCommands;
import com.luckgoose.goosecurios.compat.irons.IronsCompat;
import com.luckgoose.goosecurios.config.LovinsWrathConfig;
import com.luckgoose.goosecurios.data.LovinsWrathProgressSync;
import com.luckgoose.goosecurios.data.LovinsWrathSavedData;
import com.luckgoose.goosecurios.item.LovinsWrathItem;
import com.luckgoose.goosecurios.network.LovinsWrathConfigPacket;
import com.luckgoose.goosecurios.network.ModNetwork;
import com.luckgoose.goosecurios.network.ShortStatusMessagePacket;
import com.luckgoose.goosecurios.util.LovinsWrathRules;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEquipmentChangeEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.server.ServerLifecycleHooks;
import top.theillusivec4.curios.api.event.CurioChangeEvent;
import top.theillusivec4.curios.api.event.CurioEquipEvent;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * lovin的愤怒事件处理器。
 *
 * <p>负责饰品互斥、护甲禁止、武器白名单、反伤和击杀成长。
 */
public class LovinsWrathEventHandler {
    private static final String IRONS_SPELLBOOKS_NAMESPACE = "irons_spellbooks";
    private static final String DAMAGE_LOCK_MESSAGE_COOLDOWN = "goose_curios.lovins_wrath.damage_lock_cooldown";
    private static final long DAMAGE_LOCK_MESSAGE_COOLDOWN_TICKS = 20L * 3L;
    private static final int DAMAGE_LOCK_MESSAGE_DURATION_TICKS = 30;
    private final Set<LivingEntity> pendingRefresh = new HashSet<>();
    /** 延后 1 tick 执行生命上限钳制，等待 Curios 完成 MAX_HEALTH 属性同步后再裁剪溢出生命值。 */
    private static final Set<LivingEntity> PENDING_HEALTH_CLAMP = ConcurrentHashMap.newKeySet();

    public static void scheduleHealthClamp(LivingEntity entity) {
        if (entity != null && entity.level() != null && !entity.level().isClientSide()) {
            PENDING_HEALTH_CLAMP.add(entity);
        }
    }
    /** 仅追踪佩戴者生成的弹射物发射时武器是否合法（内存态，离开世界/停服即清理）。 */
    private final Map<UUID, Boolean> trackedProjectiles = new ConcurrentHashMap<>();
    /** 记录佩戴者当 tick 右键使用的物品是否合法，用于识别副手弩/瞬发道具等非蓄力弹射物。 */
    private final Map<UUID, RightClickSnapshot> lastRightClick = new ConcurrentHashMap<>();

    private record RightClickSnapshot(long gameTime, boolean allowedWeapon) {
    }

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event) {
        LovinsWrathCommands.register(event.getDispatcher());
    }

    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            pendingRefresh.add(player);
            ModNetwork.sendToPlayer(player,
                    new LovinsWrathConfigPacket(LovinsWrathConfig.serverJson()));
            LovinsWrathProgressSync.sendSummary(player);
            // 成就补发：已有里程碑进度（例如通过指令完成）时登录即授予
            checkMilestoneAdvancements(player);
        }
    }

    public static void checkMilestoneAdvancements(ServerPlayer player) {
        int completed = LovinsWrathSavedData.get(player.server).completed(player.getUUID());
        if (completed <= 0) {
            return;
        }
        GooseAdvancements.trigger(player, GooseAdvancements.LOVIN_FIRST_MILESTONE);
        int total = LovinsWrathConfig.milestoneCount();
        if (total > 0 && completed >= total) {
            GooseAdvancements.trigger(player, GooseAdvancements.LOVIN_ALL_MILESTONES);
        }
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            flushPendingHealthClamps();
            refreshPendingWearers();
            return;
        }
        var server = event.getServer();
        if (server != null) {
            LovinsWrathProgressSync.tick(server);
        }
    }

    private static void flushPendingHealthClamps() {
        if (PENDING_HEALTH_CLAMP.isEmpty()) {
            return;
        }
        List<LivingEntity> toClamp = List.copyOf(PENDING_HEALTH_CLAMP);
        PENDING_HEALTH_CLAMP.clear();
        for (LivingEntity entity : toClamp) {
            if (!entity.isRemoved()) {
                LovinsWrathItem.clampHealth(entity);
            }
        }
    }

    private void refreshPendingWearers() {
        if (pendingRefresh.isEmpty()) {
            return;
        }
        List<LivingEntity> pending = List.copyOf(pendingRefresh);
        pendingRefresh.clear();
        for (LivingEntity entity : pending) {
            if (entity.isRemoved()) {
                continue;
            }
            var equipped = LovinsWrathRules.getLovinsWrath(entity);
            if (equipped.isEmpty()) {
                LovinsWrathItem.clampHealth(entity);
                scheduleHealthClamp(entity);
                continue;
            }
            var result = equipped.get();
            if (entity instanceof ServerPlayer player) {
                LovinsWrathSavedData.get(player.server).updateSummary(result.stack(), player.getUUID());
            } else {
                LovinsWrathItem.refreshAttributes(result.stack());
            }
            LovinsWrathRules.dropOtherCurios(entity, result.slotContext().identifier(), result.slotContext().index());
            LovinsWrathRules.dropInvalidArmor(entity);
            LovinsWrathItem.clampHealth(entity);
            scheduleHealthClamp(entity);
        }
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        pendingRefresh.remove(event.getEntity());
        PENDING_HEALTH_CLAMP.remove(event.getEntity());
        lastRightClick.remove(event.getEntity().getUUID());
        LovinsWrathProgressSync.remove(event.getEntity().getUUID());
        LovinsWrathRules.clearStripBudget(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!event.getEntity().level().isClientSide()) {
            pendingRefresh.add(event.getEntity());
            if (event.getEntity() instanceof ServerPlayer player) {
                LovinsWrathProgressSync.sendSummary(player);
            }
        }
    }

    @SubscribeEvent
    public void onServerStopped(ServerStoppedEvent event) {
        pendingRefresh.clear();
        PENDING_HEALTH_CLAMP.clear();
        trackedProjectiles.clear();
        lastRightClick.clear();
        LovinsWrathProgressSync.clear();
        LovinsWrathRules.clearStripBudgets();
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        ItemStack stack = event.getItemStack();
        if (stack.isEmpty()) {
            return;
        }
        Player player = event.getEntity();
        // 统一拦截所有可穿戴物品（含雕南瓜、头颅及模组 Equipable）右键穿戴
        EquipmentSlot slot = LivingEntity.getEquipmentSlotForItem(stack);
        if (LovinsWrathRules.blocksArmor(player, slot, stack)) {
            event.setCancellationResult(stack.getItem() instanceof BlockItem && !(stack.getItem() instanceof Equipable)
                    ? InteractionResult.PASS
                    : InteractionResult.FAIL);
            event.setCanceled(true);
            return;
        }
        if (!event.getLevel().isClientSide() && player instanceof ServerPlayer serverPlayer
                && LovinsWrathRules.hasLovinsWrath(serverPlayer)) {
            lastRightClick.put(serverPlayer.getUUID(),
                    new RightClickSnapshot(serverPlayer.level().getGameTime(), LovinsWrathRules.isAllowedWeapon(stack)));
        }
    }

    @SubscribeEvent
    public void onAttackEntity(AttackEntityEvent event) {
        if (!event.getEntity().level().isClientSide() && !lastRightClick.isEmpty()) {
            lastRightClick.remove(event.getEntity().getUUID());
        }
    }

    @SubscribeEvent
    public void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || event.loadedFromDisk()) {
            return;
        }
        if (com.luckgoose.goosecurios.util.CurioPresenceIndex.hasTrackedPlayers()
                && !com.luckgoose.goosecurios.util.CurioPresenceIndex.hasAnyTracked(com.luckgoose.goosecurios.util.CurioPresenceIndex.BIT_LOVINS_WRATH)) {
            return;
        }
        if (event.getEntity() instanceof Projectile projectile
                && projectile.getOwner() instanceof ServerPlayer player
                && LovinsWrathRules.hasLovinsWrath(player)) {
            trackedProjectiles.put(projectile.getUUID(), isFiringWeaponAllowed(player));
        }
    }

    @SubscribeEvent
    public void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide() && !trackedProjectiles.isEmpty() && event.getEntity() instanceof Projectile) {
            trackedProjectiles.remove(event.getEntity().getUUID());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onCurioEquip(CurioEquipEvent event) {
        LivingEntity entity = event.getSlotContext().entity();
        if (entity == null || event.getSlotContext().cosmetic()) {
            return;
        }
        ItemStack stack = event.getStack();
        String slotId = event.getSlotContext().identifier();
        int slotIndex = event.getSlotContext().index();

        if (LovinsWrathItem.isLovinsWrath(stack)) {
            if (LovinsWrathRules.hasOtherLovinsWrath(entity, slotId, slotIndex)) {
                event.setResult(Event.Result.DENY);
            }
            return;
        }

        if (!LovinsWrathRules.isAllowedCurio(stack)
                && LovinsWrathRules.hasOtherLovinsWrath(entity, slotId, slotIndex)) {
            event.setResult(Event.Result.DENY);
        }
    }

    @SubscribeEvent
    public void onCurioChange(CurioChangeEvent event) {
        if (event.getEntity().level().isClientSide()) {
            return;
        }
        boolean wasLovin = LovinsWrathItem.isLovinsWrath(event.getFrom());
        boolean isLovin = LovinsWrathItem.isLovinsWrath(event.getTo());
        if (isLovin) {
            if (!wasLovin || LovinsWrathItem.needsAttributeRefresh(event.getTo())
                    || event.getEntity() instanceof ServerPlayer player
                    && LovinsWrathItem.getKillPoints(event.getTo()) != LovinsWrathSavedData.get(player.server).wrath(player.getUUID())) {
                // Curios has already sent this tick's stack packet. Refresh before
                // its next tick so both removal of old modifiers and syncing work.
                pendingRefresh.add(event.getEntity());
            }
        } else if (wasLovin) {
            pendingRefresh.add(event.getEntity());
        }
        if (event.getTo().isEmpty() || !LovinsWrathRules.hasLovinsWrath(event.getEntity())) {
            return;
        }

        if (isLovin) {
            if (!wasLovin) {
                boolean droppedCurio = LovinsWrathRules.dropOtherCurios(event.getEntity(), event.getIdentifier(), event.getSlotIndex());
                boolean droppedArmor = LovinsWrathRules.dropInvalidArmor(event.getEntity());
                if (droppedCurio || droppedArmor) {
                    // 成就：脱去旧物
                    GooseAdvancements.trigger(event.getEntity(), GooseAdvancements.LOVIN_SHED);
                }
                LovinsWrathItem.clampHealth(event.getEntity());
            }
            return;
        }

        if (!LovinsWrathRules.isAllowedCurio(event.getTo())) {
            LovinsWrathRules.dropInvalidCurioSlot(event.getEntity(), event.getIdentifier(), event.getSlotIndex());
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onLivingAttack(LivingAttackEvent event) {
        if (event.getEntity().level().isClientSide()) {
            return;
        }
        if (com.luckgoose.goosecurios.util.CurioPresenceIndex.hasTrackedPlayers()
                && !com.luckgoose.goosecurios.util.CurioPresenceIndex.hasAnyTracked(com.luckgoose.goosecurios.util.CurioPresenceIndex.BIT_LOVINS_WRATH)) {
            return;
        }
        Player attacker = resolveDamagePlayer(event.getSource());
        if (attacker == null || event.getEntity() == attacker || !LovinsWrathRules.hasLovinsWrath(attacker)) {
            return;
        }

        if (shouldBlockDamage(attacker, event.getSource())) {
            showDamageLockMessage(attacker);
            event.setCanceled(true);
            // This event fires before vanilla's own immunity checks, so only
            // reflect hits that would otherwise have damaged the target.
            if (wouldDamage(event.getEntity(), event.getSource(), event.getAmount())) {
                reflectDamage(attacker, event.getAmount());
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onLivingDamage(LivingDamageEvent event) {
        if (event.getEntity().level().isClientSide()) {
            return;
        }
        if (com.luckgoose.goosecurios.util.CurioPresenceIndex.hasTrackedPlayers()
                && !com.luckgoose.goosecurios.util.CurioPresenceIndex.hasAnyTracked(com.luckgoose.goosecurios.util.CurioPresenceIndex.BIT_LOVINS_WRATH)) {
            return;
        }
        Player attacker = resolveDamagePlayer(event.getSource());
        if (attacker == null || event.getEntity() == attacker) {
            return;
        }

        if (LovinsWrathRules.hasLovinsWrath(attacker)) {
            handleLovinDamage(event, attacker);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onLivingDeath(LivingDeathEvent event) {
        LivingEntity killed = event.getEntity();
        if (killed == null || (killed.level() != null && killed.level().isClientSide())) {
            return;
        }
        if (com.luckgoose.goosecurios.util.CurioPresenceIndex.hasTrackedPlayers()
                && !com.luckgoose.goosecurios.util.CurioPresenceIndex.hasAnyTracked(com.luckgoose.goosecurios.util.CurioPresenceIndex.BIT_LOVINS_WRATH)) {
            return;
        }
        Player killer = resolveKillPlayer(killed, event.getSource());
        if (!(killer instanceof ServerPlayer player)) {
            return;
        }
        if (Boolean.FALSE.equals(com.luckgoose.goosecurios.util.CurioPresenceIndex.getCachedServerPlayerBit(
                player.getUUID(), com.luckgoose.goosecurios.util.CurioPresenceIndex.BIT_LOVINS_WRATH))) {
            return;
        }

        LovinsWrathRules.getLovinsWrath(killer)
                .map(top.theillusivec4.curios.api.SlotResult::stack)
                .ifPresent(stack -> {
                    LovinsWrathSavedData data = LovinsWrathSavedData.get(player.server);
                    LovinsWrathSavedData.KillResult result = data.recordKillWithResult(player.getUUID(), killed.getType());
                    if (result.claimed()) {
                        if (data.updateSummary(stack, player.getUUID())) {
                            LovinsWrathProgressSync.sendSummary(player);
                        }
                        LovinsWrathItem.clampHealth(player);
                        scheduleHealthClamp(player);
                        player.sendSystemMessage(Component.translatable(
                                "message.goose_curios.lovins_wrath.milestone", killed.getType().getDescription(), result.reward()));
                        // 成就：首个里程碑 / 全部里程碑
                        checkMilestoneAdvancements(player);
                    }
                });
    }

    static Player resolveKillPlayer(LivingEntity killed, DamageSource source) {
        Player direct = resolveDamagePlayer(source);
        if (direct != null) {
            return direct == killed ? null : direct;
        }
        // Some bosses (including older Goety apostles) finish dying with a generic source.
        return source.getEntity() == null && killed.getKillCredit() instanceof Player player && player != killed ? player : null;
    }

    @SubscribeEvent
    public void onEquipmentChange(LivingEquipmentChangeEvent event) {
        if (event.getTo().isEmpty() || !LovinsWrathRules.isArmorSlot(event.getSlot())) {
            return;
        }
        LivingEntity entity = event.getEntity();
        if (entity == null || entity.level().isClientSide()) {
            return;
        }
        if (com.luckgoose.goosecurios.util.CurioPresenceIndex.hasTrackedPlayers()
                && !com.luckgoose.goosecurios.util.CurioPresenceIndex.hasAnyTracked(com.luckgoose.goosecurios.util.CurioPresenceIndex.BIT_LOVINS_WRATH)) {
            return;
        }

        EquipmentSlot slot = event.getSlot();
        if (LovinsWrathRules.blocksArmor(entity, slot, event.getTo())) {
            LovinsWrathRules.dropArmorSlot(entity, slot);
        }
    }

    private void handleLovinDamage(LivingDamageEvent event, Player attacker) {
        if (event.getAmount() <= 0.0F) {
            return;
        }

        if (!shouldBlockDamage(attacker, event.getSource())) {
            return;
        }

        float reflected = event.getAmount();
        event.setAmount(0.0F);
        showDamageLockMessage(attacker);
        reflectDamage(attacker, reflected);
    }

    private boolean shouldBlockDamage(Player attacker, DamageSource source) {
        if (!isAttackWeaponAllowed(attacker, source)) {
            return true;
        }
        return LovinsWrathConfig.blockIronsSpellsDamage() && isIronsSpellsDamage(source);
    }

    private boolean isFiringWeaponAllowed(Player player) {
        if (player.isUsingItem()) {
            return LovinsWrathRules.isAllowedWeapon(player.getUseItem());
        }
        RightClickSnapshot snapshot = lastRightClick.get(player.getUUID());
        if (snapshot != null && snapshot.gameTime() == player.level().getGameTime()) {
            return snapshot.allowedWeapon();
        }
        return LovinsWrathRules.isAllowedWeapon(player.getMainHandItem());
    }

    boolean isAttackWeaponAllowed(Player attacker, DamageSource source) {
        if (source.getDirectEntity() instanceof Projectile projectile) {
            Boolean tracked = trackedProjectiles.get(projectile.getUUID());
            if (tracked != null) {
                return tracked;
            }
            ItemStack fallback = attacker.isUsingItem() ? attacker.getUseItem() : attacker.getMainHandItem();
            return LovinsWrathRules.isAllowedWeapon(fallback);
        }
        return LovinsWrathRules.isAllowedWeapon(attacker.getMainHandItem());
    }

    static boolean blocksDamage(boolean ironsSpellsDamage, boolean allowedWeapon) {
        return !allowedWeapon || ironsSpellsDamage && LovinsWrathConfig.blockIronsSpellsDamage();
    }

    /** Mirrors the early exits of LivingEntity#hurt that LivingAttackEvent precedes. */
    static boolean wouldDamage(LivingEntity target, DamageSource source, float amount) {
        return Float.isFinite(amount) && amount > 0.0F
                && !target.isDeadOrDying()
                && !target.isInvulnerableTo(source)
                && !(source.is(DamageTypeTags.IS_FIRE) && target.hasEffect(MobEffects.FIRE_RESISTANCE))
                // Above 10 the target is still inside its post-hit immunity window unless cooldown is bypassed.
                && (target.invulnerableTime <= 10 || source.is(DamageTypeTags.BYPASSES_COOLDOWN))
                && !target.isDamageSourceBlocked(source);
    }

    private static boolean isIronsSpellsDamage(DamageSource source) {
        if (IronsCompat.isLoaded()) {
            return IronsCompat.isIronsSpellDamage(source);
        }
        ResourceLocation damageTypeLocation = source.typeHolder() == null ? null
                : source.typeHolder().unwrapKey()
                .map(key -> key.location())
                .orElse(null);
        if (damageTypeLocation != null && IRONS_SPELLBOOKS_NAMESPACE.equals(damageTypeLocation.getNamespace())) {
            return true;
        }

        Entity directEntity = source.getDirectEntity();
        if (directEntity == null) {
            return false;
        }

        ResourceLocation entityType = BuiltInRegistries.ENTITY_TYPE.getKey(directEntity.getType());
        return entityType != null && IRONS_SPELLBOOKS_NAMESPACE.equals(entityType.getNamespace());
    }

    private static void reflectDamage(Player attacker, float amount) {
        if (Float.isFinite(amount) && amount > 0.0F) {
            attacker.hurt(attacker.damageSources().magic(), amount);
            // 成就：反噬
            GooseAdvancements.trigger(attacker, GooseAdvancements.LOVIN_BACKLASH);
        }
    }

    private static void showDamageLockMessage(Player player) {
        long gameTime = player.level().getGameTime();
        if (player.getPersistentData().getLong(DAMAGE_LOCK_MESSAGE_COOLDOWN) > gameTime) {
            return;
        }

        player.getPersistentData().putLong(DAMAGE_LOCK_MESSAGE_COOLDOWN, gameTime + DAMAGE_LOCK_MESSAGE_COOLDOWN_TICKS);
        if (player instanceof ServerPlayer serverPlayer && com.luckgoose.goosecurios.network.PlayerNetworkGuard.isRealClientPlayer(serverPlayer)) {
            Component message = Component.translatable("message.goose_curios.lovins_wrath.damage_lock").withStyle(ChatFormatting.RED);
            com.luckgoose.goosecurios.network.PlayerNetworkGuard.sendToPlayer(serverPlayer,
                    new ShortStatusMessagePacket(message, DAMAGE_LOCK_MESSAGE_DURATION_TICKS));
        }
    }

    @Nullable
    private static Player resolveDamagePlayer(DamageSource source) {
        if (source.getEntity() instanceof Player player) {
            return player;
        }

        Entity direct = source.getDirectEntity();
        if (direct instanceof Projectile projectile && projectile.getOwner() instanceof Player player) {
            return player;
        }

        return direct instanceof Player player ? player : null;
    }
}
