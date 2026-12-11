package com.luckgoose.goosecurios.compat.irons;

import com.luckgoose.goosecurios.util.GooseEntityExt;
import io.redspace.ironsspellbooks.api.events.SpellDamageEvent;
import io.redspace.ironsspellbooks.api.events.SpellOnCastEvent;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.api.spells.ICastData;
import io.redspace.ironsspellbooks.api.util.Utils;
import io.redspace.ironsspellbooks.capabilities.magic.CooldownInstance;
import io.redspace.ironsspellbooks.capabilities.magic.PlayerCooldowns;
import io.redspace.ironsspellbooks.capabilities.magic.PlayerRecasts;
import io.redspace.ironsspellbooks.config.ServerConfigs;
import io.redspace.ironsspellbooks.damage.DamageSources;
import io.redspace.ironsspellbooks.damage.SpellDamageSource;
import io.redspace.ironsspellbooks.entity.mobs.MagicSummon;
import io.redspace.ironsspellbooks.entity.spells.AbstractConeProjectile;
import io.redspace.ironsspellbooks.entity.spells.AbstractMagicProjectile;
import io.redspace.ironsspellbooks.entity.spells.AbstractShieldEntity;
import io.redspace.ironsspellbooks.entity.spells.AoeEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrownEnderpearl;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.entity.PartEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * 铁之咒语与魔法隔离桥接类（仅在检测到 {@code irons_spellbooks} 加载时被加载）。
 */
public final class IronsBookburnerBridge {

    private static final long TRACKED_ENTITY_TTL_TICKS = 2400L;
    private static final int MAX_ORIGIN_ENTRIES = 4096;

    private record TrackedSpellEntity(UUID ownerId, ServerLevel level, int entityId, long expireTick) {
    }

    private record OnCastScope(UUID casterId, String spellId, int spellLevel, double castTimeReduction) {
    }

    private record EntityOriginSnapshot(String spellId, int spellLevel, double castTimeReduction, int generation) {
    }

    private record HandledDamageEntry(int targetId, long gameTime) {
    }

    private static final ConcurrentLinkedQueue<TrackedSpellEntity> TRACKED_ENTITIES = new ConcurrentLinkedQueue<>();
    /** 仅无 Mixin 单测回退；实机法术实体来源信息直接附着于 GooseEntityExt 侵入式字段（O(1) 零装箱零 Map 竞争）。 */
    private static final Map<Integer, EntityOriginSnapshot> ENTITY_ORIGIN_SPELL = new ConcurrentHashMap<>();
    private static volatile int originSpellGeneration = 1;
    private static final Map<AbstractSpell, Boolean> MOBILITY_SPELL_CACHE = new ConcurrentHashMap<>();
    private static final Map<net.minecraft.world.entity.EntityType<?>, EntityTypeSpellMeta> ENTITY_TYPE_META_CACHE =
            new ConcurrentHashMap<>();

    private record CastDataAccessors(
            MethodHandle targetMh,
            MethodHandle posMh,
            MethodHandle centerMh,
            MethodHandle targetsMh
    ) {
    }

    private record EntityClassMeta(
            boolean ironsNativeByClass,
            boolean nonDissipatingByClass,
            MethodHandle ownerMethodMh,
            MethodHandle ownerFieldMh,
            MethodHandle ownerUuidFieldMh
    ) {
    }

    private record EntityTypeSpellMeta(
            boolean ironsNamespace,
            boolean nonDissipatingById,
            String inferredSpellId
    ) {
    }

    private static final ClassValue<CastDataAccessors> CAST_DATA_ACCESSORS = new ClassValue<>() {
        @Override
        protected CastDataAccessors computeValue(Class<?> cls) {
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            MethodHandle targetMh = null;
            MethodHandle posMh = null;
            MethodHandle centerMh = null;
            MethodHandle targetsMh = null;
            // 单次扫描 getMethods()，彻底消除每次新 ICastData 子类初始化时 4 次 NoSuchMethodException 堆栈构造
            for (Method m : cls.getMethods()) {
                int pc = m.getParameterCount();
                String name = m.getName();
                try {
                    if (pc == 1 && m.getParameterTypes()[0] == ServerLevel.class) {
                        if (targetMh == null && "getTarget".equals(name)
                                && LivingEntity.class.isAssignableFrom(m.getReturnType())) {
                            targetMh = lookup.unreflect(m)
                                    .asType(MethodType.methodType(LivingEntity.class, Object.class, ServerLevel.class));
                        } else if (posMh == null && "getTargetPosition".equals(name)
                                && Vec3.class.isAssignableFrom(m.getReturnType())) {
                            posMh = lookup.unreflect(m)
                                    .asType(MethodType.methodType(Vec3.class, Object.class, ServerLevel.class));
                        }
                    } else if (pc == 0) {
                        if (centerMh == null && "getCenter".equals(name)
                                && Vec3.class.isAssignableFrom(m.getReturnType())) {
                            centerMh = lookup.unreflect(m)
                                    .asType(MethodType.methodType(Vec3.class, Object.class));
                        } else if (targetsMh == null && "getTargets".equals(name)
                                && Collection.class.isAssignableFrom(m.getReturnType())) {
                            targetsMh = lookup.unreflect(m)
                                    .asType(MethodType.methodType(Collection.class, Object.class));
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
            return new CastDataAccessors(targetMh, posMh, centerMh, targetsMh);
        }
    };

    private static final ClassValue<EntityClassMeta> ENTITY_CLASS_META = new ClassValue<>() {
        @Override
        protected EntityClassMeta computeValue(Class<?> cls) {
            boolean ironsByCls = AbstractMagicProjectile.class.isAssignableFrom(cls)
                    || AoeEntity.class.isAssignableFrom(cls)
                    || AbstractConeProjectile.class.isAssignableFrom(cls)
                    || AbstractShieldEntity.class.isAssignableFrom(cls)
                    || cls.getPackageName().contains("ironsspellbooks");
            String simple = cls.getSimpleName();
            boolean nonDissipatingByCls = simple.endsWith("VisualEntity")
                    || simple.contains("TargetedArea")
                    || simple.contains("Portal");
            MethodHandle ownerMethodMh = null;
            for (Method m : cls.getMethods()) {
                if (m.getParameterCount() == 0 && "getOwner".equals(m.getName())
                        && Entity.class.isAssignableFrom(m.getReturnType())) {
                    try {
                        ownerMethodMh = MethodHandles.publicLookup().unreflect(m)
                                .asType(MethodType.methodType(Entity.class, Object.class));
                    } catch (Throwable ignored) {
                    }
                    break;
                }
            }
            // 单次沿继承链遍历 getDeclaredFields()，彻底消除每类每层级 5 次 NoSuchFieldException 堆栈风暴
            Field ownerEntityField = null;
            Field ownerUuidField = null;
            for (Class<?> cur = cls;
                 cur != null && cur != Entity.class && cur != Object.class
                         && (ownerEntityField == null || ownerUuidField == null);
                 cur = cur.getSuperclass()) {
                Field bestEnt = null;
                int bestEntPrio = Integer.MAX_VALUE;
                Field bestUuid = null;
                int bestUuidPrio = Integer.MAX_VALUE;
                for (Field f : cur.getDeclaredFields()) {
                    String name = f.getName();
                    if (ownerEntityField == null && Entity.class.isAssignableFrom(f.getType())) {
                        int prio = "cachedOwner".equals(name) ? 0
                                : ("owner".equals(name) ? 1 : ("summoner".equals(name) ? 2 : Integer.MAX_VALUE));
                        if (prio < bestEntPrio) {
                            bestEntPrio = prio;
                            bestEnt = f;
                        }
                    } else if (ownerUuidField == null && UUID.class.isAssignableFrom(f.getType())) {
                        int prio = "ownerUUID".equals(name) ? 0
                                : ("summonerUUID".equals(name) ? 1 : Integer.MAX_VALUE);
                        if (prio < bestUuidPrio) {
                            bestUuidPrio = prio;
                            bestUuid = f;
                        }
                    }
                }
                if (ownerEntityField == null && bestEnt != null) {
                    try {
                        bestEnt.setAccessible(true);
                        ownerEntityField = bestEnt;
                    } catch (Throwable ignored) {
                    }
                }
                if (ownerUuidField == null && bestUuid != null) {
                    try {
                        bestUuid.setAccessible(true);
                        ownerUuidField = bestUuid;
                    } catch (Throwable ignored) {
                    }
                }
            }
            MethodHandle ownerFieldMh = unreflectFieldGetter(ownerEntityField, Entity.class);
            MethodHandle ownerUuidFieldMh = unreflectFieldGetter(ownerUuidField, UUID.class);
            return new EntityClassMeta(ironsByCls, nonDissipatingByCls, ownerMethodMh, ownerFieldMh, ownerUuidFieldMh);
        }
    };

    private static MethodHandle unreflectFieldGetter(Field field, Class<?> returnType) {
        if (field == null) {
            return null;
        }
        try {
            return MethodHandles.lookup().unreflectGetter(field)
                    .asType(MethodType.methodType(returnType, Object.class));
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static final EntityTypeSpellMeta EMPTY_ENTITY_TYPE_META = new EntityTypeSpellMeta(false, false, null);

    private static EntityTypeSpellMeta entityTypeMeta(Entity entity) {
        net.minecraft.world.entity.EntityType<?> type = entity.getType();
        if (type == null) {
            return EMPTY_ENTITY_TYPE_META;
        }
        EntityTypeSpellMeta cached = ENTITY_TYPE_META_CACHE.get(type);
        if (cached != null) {
            return cached;
        }
        ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(type);
        boolean ironsNs = key != null && "irons_spellbooks".equals(key.getNamespace());
        boolean nonDissipating = false;
        String inferred = null;
        if (key != null) {
            String p = key.getPath();
            nonDissipating = p.contains("target_area")
                    || p.contains("visual")
                    || p.contains("portal")
                    || p.contains("summoned_horse")
                    || p.contains("spectral_hammer");
            if (ironsNs || entity instanceof MagicSummon) {
                inferred = inferSpellIdFromPath(p);
            }
        }
        EntityTypeSpellMeta created = new EntityTypeSpellMeta(ironsNs, nonDissipating, inferred);
        ENTITY_TYPE_META_CACHE.putIfAbsent(type, created);
        return created;
    }

    private static final ThreadLocal<Deque<OnCastScope>> ON_CAST_SCOPES = new ThreadLocal<>();
    private static final ThreadLocal<IdentityHashMap<DamageSource, HandledDamageEntry>> HANDLED_SPELL_DAMAGES =
            ThreadLocal.withInitial(IdentityHashMap::new);

    private static long lastClientRejectSoundTick = Long.MIN_VALUE;

    private IronsBookburnerBridge() {
    }

    static void registerEvents() {
        MinecraftForge.EVENT_BUS.register(new IronsAsmListener());
    }

    /** ASM 生成事件监听器，替代 7 个 ConsumerEventHandler Lambda（Spark 实测热点）消除 EventBus.doCastFilter 强转。 */
    public static final class IronsAsmListener {
        @net.minecraftforge.eventbus.api.SubscribeEvent(priority = EventPriority.NORMAL)
        public void handleSpellOnCast(SpellOnCastEvent event) {
            onSpellOnCast(event);
        }

        @net.minecraftforge.eventbus.api.SubscribeEvent(priority = EventPriority.HIGH)
        public void handleSpellDamage(SpellDamageEvent event) {
            onSpellDamage(event);
        }

        @net.minecraftforge.eventbus.api.SubscribeEvent(priority = EventPriority.HIGH)
        public void handleLivingHurt(LivingHurtEvent event) {
            onLivingHurt(event);
        }

        @net.minecraftforge.eventbus.api.SubscribeEvent(priority = EventPriority.NORMAL)
        public void handleEntityJoinLevel(EntityJoinLevelEvent event) {
            onEntityJoinLevel(event);
        }

        @net.minecraftforge.eventbus.api.SubscribeEvent(priority = EventPriority.NORMAL)
        public void handleEntityLeaveLevel(EntityLeaveLevelEvent event) {
            onEntityLeaveLevel(event);
        }

        @net.minecraftforge.eventbus.api.SubscribeEvent(priority = EventPriority.NORMAL)
        public void handlePlayerTick(TickEvent.PlayerTickEvent event) {
            onPlayerTick(event);
        }

        @net.minecraftforge.eventbus.api.SubscribeEvent(priority = EventPriority.NORMAL)
        public void handleServerTick(TickEvent.ServerTickEvent event) {
            onServerTick(event);
        }
    }

    static boolean enterOnCastScope(Object spellObj, int spellLevel, LivingEntity entity) {
        if (!(entity instanceof ServerPlayer player) || !(spellObj instanceof AbstractSpell spell)) {
            return false;
        }
        if (!BookburnerState.isServerEquipped(player.getUUID())) {
            return false;
        }
        Deque<OnCastScope> stack = ON_CAST_SCOPES.get();
        if (stack == null) {
            stack = new ArrayDeque<>();
            ON_CAST_SCOPES.set(stack);
        }
        stack.push(new OnCastScope(player.getUUID(), spell.getSpellId(),
                Math.max(1, spellLevel), readCastTimeReduction(player)));
        return true;
    }

    static void exitOnCastScope() {
        Deque<OnCastScope> stack = ON_CAST_SCOPES.get();
        if (stack != null && !stack.isEmpty()) {
            stack.pop();
        }
    }

    static void cancelCastWithoutCooldown(ServerPlayer player) {
        if (player == null) {
            return;
        }
        MagicData magicData = MagicData.getPlayerMagicData(player);
        if (magicData != null && magicData.isCasting()) {
            Utils.serverSideCancelCast(player, false);
        }
    }

    static void cancelOutOfRangeCast(Object spellObj, ServerPlayer player) {
        if (player == null) {
            return;
        }
        MagicData magicData = MagicData.getPlayerMagicData(player);
        if (magicData == null || !magicData.isCasting()) {
            return;
        }
        boolean alreadyChanneling = spellObj instanceof AbstractSpell spell
                && spell.getCastType() == CastType.CONTINUOUS
                && magicData.getCastDuration() > 0
                && magicData.getCastDurationRemaining() < magicData.getCastDuration() - 10;
        Utils.serverSideCancelCast(player, alreadyChanneling);
    }

    static void clearPlayerState(UUID uuid) {
        if (uuid == null) {
            return;
        }
        TRACKED_ENTITIES.removeIf(t -> uuid.equals(t.ownerId()));
    }

    private static void setEntityOriginSpell(Entity entity, EntityOriginSnapshot snap) {
        if (entity instanceof GooseEntityExt ext) {
            ext.goose_curios$setEntityOriginSpell(snap);
            return;
        }
        if (ENTITY_ORIGIN_SPELL.size() >= MAX_ORIGIN_ENTRIES) {
            Iterator<Integer> it = ENTITY_ORIGIN_SPELL.keySet().iterator();
            int removed = 0;
            while (it.hasNext() && removed < 512) {
                it.next();
                it.remove();
                removed++;
            }
        }
        ENTITY_ORIGIN_SPELL.put(entity.getId(), snap);
    }

    private static EntityOriginSnapshot getEntityOriginSpell(Entity entity) {
        if (entity == null) {
            return null;
        }
        if (entity instanceof GooseEntityExt ext) {
            EntityOriginSnapshot snap = (EntityOriginSnapshot) ext.goose_curios$getEntityOriginSpell();
            return (snap != null && snap.generation() == originSpellGeneration) ? snap : null;
        }
        return ENTITY_ORIGIN_SPELL.isEmpty() ? null : ENTITY_ORIGIN_SPELL.get(entity.getId());
    }

    private static void clearEntityOriginSpell(Entity entity) {
        if (entity instanceof GooseEntityExt ext) {
            ext.goose_curios$setEntityOriginSpell(null);
            if (!ENTITY_ORIGIN_SPELL.isEmpty()) {
                ENTITY_ORIGIN_SPELL.remove(entity.getId());
            }
            return;
        }
        if (entity != null && !ENTITY_ORIGIN_SPELL.isEmpty()) {
            ENTITY_ORIGIN_SPELL.remove(entity.getId());
        }
    }

    static void clearAllRuntimeState() {
        TRACKED_ENTITIES.clear();
        ENTITY_ORIGIN_SPELL.clear();
        originSpellGeneration++;
        ON_CAST_SCOPES.remove();
        HANDLED_SPELL_DAMAGES.remove();
        lastClientRejectSoundTick = Long.MIN_VALUE;
    }

    private static boolean supportsCooldownBorrowSource(Object castSourceObj) {
        return castSourceObj == CastSource.SPELLBOOK || castSourceObj == CastSource.SWORD;
    }

    static boolean shouldRejectClientCooldownBorrow(Object cooldownsObj, Object recastsObj,
                                                    Object castSourceObj, Object spellObj, Player player) {
        if (!(cooldownsObj instanceof PlayerCooldowns cooldowns)
                || !(spellObj instanceof AbstractSpell spell)
                || player == null) {
            return false;
        }
        if (castSourceObj != null && !supportsCooldownBorrowSource(castSourceObj)) {
            return false;
        }
        if (player.isCreative() || player.isSpectator() || player.getAbilities().invulnerable) {
            return false;
        }
        String spellId = spell.getSpellId();
        if (recastsObj instanceof PlayerRecasts recasts && recasts.hasRecastForSpell(spellId)) {
            return false;
        }
        int remainingTicks = getRemainingCooldownTicks(cooldowns, spellId);
        if (remainingTicks <= 0) {
            return false;
        }
        BookburnerState.Params params = player.level().isClientSide()
                ? BookburnerState.getClientParams()
                : BookburnerState.Params.fromConfig();
        BookburnerState.CooldownBorrowOutcome outcome = BookburnerState.evaluateCooldownBorrow(
                remainingTicks, player.getHealth(), player.getMaxHealth(), params);
        if (outcome.insufficientHealth()) {
            if (player.level().isClientSide()) {
                long now = player.level().getGameTime();
                if (lastClientRejectSoundTick == Long.MIN_VALUE || Math.abs(now - lastClientRejectSoundTick) >= 6L) {
                    lastClientRejectSoundTick = now;
                    player.level().playLocalSound(player.getX(), player.getY(), player.getZ(),
                            net.minecraft.sounds.SoundEvents.BEACON_DEACTIVATE,
                            net.minecraft.sounds.SoundSource.PLAYERS, 0.65F, 0.60F, false);
                    player.level().playLocalSound(player.getX(), player.getY(), player.getZ(),
                            net.minecraft.sounds.SoundEvents.DISPENSER_FAIL,
                            net.minecraft.sounds.SoundSource.PLAYERS, 0.60F, 0.75F, false);
                }
            }
            return true;
        }
        return false;
    }

    static int computeOverriddenCooldown(Object spellObj, Player player, Object castSourceObj) {
        if (!(spellObj instanceof AbstractSpell spell)) {
            return -1;
        }
        BookburnerState.Params params = player.level().isClientSide()
                ? BookburnerState.getClientParams()
                : BookburnerState.Params.fromConfig();
        double rawCdr = 1.0D;
        if (AttributeRegistry.COOLDOWN_REDUCTION.isPresent()) {
            rawCdr = player.getAttributeValue(AttributeRegistry.COOLDOWN_REDUCTION.get());
        }
        double swordMult = 1.0D;
        if (castSourceObj == CastSource.SWORD) {
            try {
                swordMult = ServerConfigs.SWORDS_CD_MULTIPLIER.get();
            } catch (RuntimeException ignored) {
                swordMult = 1.0D;
            }
        }
        return BookburnerState.computeClampedCooldownTicks(spell.getSpellCooldown(), rawCdr, swordMult, params);
    }

    static int applyCarriedCooldownStack(Object spellObj, ServerPlayer player, int baseEffectiveCooldown) {
        if (!(spellObj instanceof AbstractSpell spell)) {
            return baseEffectiveCooldown;
        }
        String spellId = spell.getSpellId();
        BookburnerState.PlayerData data = BookburnerState.getIfPresent(player.getUUID());
        int carried = data != null
                ? data.consumeCarriedCooldown(spellId, player.level().getGameTime())
                : 0;
        if (carried <= 0) {
            if (!BookburnerState.isServerEquipped(player.getUUID())) {
                return baseEffectiveCooldown;
            }
            MagicData magicData = MagicData.getPlayerMagicData(player);
            int existingRemaining = magicData != null
                    ? getRemainingCooldownTicks(magicData.getPlayerCooldowns(), spellId)
                    : 0;
            return Math.max(baseEffectiveCooldown, existingRemaining);
        }
        BookburnerState.Params params = BookburnerState.Params.fromConfig();
        return BookburnerState.computeStackedCooldownTicks(baseEffectiveCooldown, carried, params);
    }

    static boolean shouldRejectInsufficientHpBorrow(Object spellObj, Object castSourceObj,
                                                    Object magicDataObj, ServerPlayer player) {
        if (!(spellObj instanceof AbstractSpell spell) || !(magicDataObj instanceof MagicData magicData)) {
            return false;
        }
        if (!BookburnerState.isServerEquipped(player.getUUID())) {
            return false;
        }
        if (!supportsCooldownBorrowSource(castSourceObj)) {
            return false;
        }
        if (player.isCreative() || player.isSpectator() || player.getAbilities().invulnerable) {
            return false;
        }
        String spellId = spell.getSpellId();
        if (magicData.getPlayerRecasts() != null && magicData.getPlayerRecasts().hasRecastForSpell(spellId)) {
            return false;
        }
        int remainingTicks = getRemainingCooldownTicks(magicData, spellId);
        if (remainingTicks <= 0) {
            return false;
        }
        BookburnerState.CooldownBorrowOutcome outcome = BookburnerState.evaluateCooldownBorrow(
                remainingTicks, player.getHealth(), player.getMaxHealth(), BookburnerState.Params.fromConfig());
        if (outcome.insufficientHealth()) {
            BookburnerEventHandler.playInsufficientHpRejectSound(player);
            return true;
        }
        return false;
    }

    static boolean shouldRejectCastForInsufficientHp(Object spellObj, ServerPlayer player, Object castSourceObj) {
        if (!(spellObj instanceof AbstractSpell spell) || !BookburnerState.isServerEquipped(player.getUUID())) {
            return false;
        }
        if (!supportsCooldownBorrowSource(castSourceObj)) {
            return false;
        }
        if (player.isCreative() || player.isSpectator() || player.getAbilities().invulnerable) {
            return false;
        }
        MagicData magicData = MagicData.getPlayerMagicData(player);
        if (magicData == null) {
            return false;
        }
        String spellId = spell.getSpellId();
        if (spell.getCastType() == CastType.CONTINUOUS
                && magicData.isCasting()
                && magicData.getCastDuration() > 0
                && magicData.getCastDurationRemaining() < magicData.getCastDuration() - 10) {
            return false;
        }
        if (magicData.getPlayerRecasts() != null && magicData.getPlayerRecasts().hasRecastForSpell(spellId)) {
            return false;
        }
        int remainingTicks = getRemainingCooldownTicks(magicData, spellId);
        if (remainingTicks <= 0) {
            return false;
        }
        BookburnerState.CooldownBorrowOutcome outcome = BookburnerState.evaluateCooldownBorrow(
                remainingTicks, player.getHealth(), player.getMaxHealth(), BookburnerState.Params.fromConfig());
        if (outcome.insufficientHealth()) {
            BookburnerEventHandler.playInsufficientHpRejectSound(player);
            return true;
        }
        return false;
    }

    static boolean shouldCancelOutOfRangeTargetCast(Object spellObj, Level level,
                                                    LivingEntity entity, Object magicDataObj) {
        if (!(level instanceof ServerLevel serverLevel) || !(entity instanceof ServerPlayer caster)) {
            return false;
        }
        if (!BookburnerState.isServerEquipped(caster.getUUID())) {
            return false;
        }
        if (!(spellObj instanceof AbstractSpell spell) || isMobilityOrBlinkSpell(spell)) {
            return false;
        }
        if (!(magicDataObj instanceof MagicData magicData)) {
            return false;
        }
        ICastData castData = magicData.getAdditionalCastData();
        if (castData == null) {
            return false;
        }

        double maxRange = Math.max(0.5D, BookburnerState.Params.fromConfig().maxEffectiveRangeBlocks());

        // 1. 单目标锁定（TargetEntityCastData / TargetedTargetAreaCastData / TelekinesisData 等）
        LivingEntity target = invokeCastDataTarget(castData, serverLevel);
        if (target != null) {
            if (target == caster) {
                return false;
            }
            if (target.level() != serverLevel || BookburnerEventHandler.computeSurfaceDistance(caster, target) > maxRange) {
                Vec3 fizzlePos = target.level() == serverLevel
                        ? target.getBoundingBox().getCenter()
                        : caster.getEyePosition().add(caster.getLookAngle().scale(Math.min(maxRange, 6.0D)));
                BookburnerEventHandler.dissipateSpellAt(caster, serverLevel, fizzlePos);
                return true;
            }
            return false;
        }

        // 2. 目标坐标（TargetEntityCastData#getTargetPosition）或区域中心（TargetAreaCastData#getCenter）
        Vec3 targetPos = invokeCastDataPosition(castData, serverLevel);
        if (targetPos == null) {
            targetPos = invokeCastDataCenter(castData);
        }
        if (targetPos != null && BookburnerEventHandler.computeDistanceToCaster(caster, targetPos) > maxRange) {
            BookburnerEventHandler.dissipateSpellAt(caster, serverLevel, targetPos);
            return true;
        }

        // 3. 多目标锁定（MultiTargetEntityCastData#getTargets）
        Collection<UUID> targetUuids = invokeCastDataTargets(castData);
        if (targetUuids != null && !targetUuids.isEmpty()) {
            boolean foundNonSelf = false;
            boolean anyInRange = false;
            Vec3 lastOutOfRangePos = null;
            for (UUID targetUuid : targetUuids) {
                if (targetUuid == null || targetUuid.equals(caster.getUUID())) {
                    continue;
                }
                Entity ent = serverLevel.getEntity(targetUuid);
                if (ent instanceof LivingEntity living && living.isAlive()) {
                    foundNonSelf = true;
                    if (BookburnerEventHandler.computeSurfaceDistance(caster, living) <= maxRange) {
                        anyInRange = true;
                        break;
                    }
                    lastOutOfRangePos = living.getBoundingBox().getCenter();
                }
            }
            if (foundNonSelf && !anyInRange) {
                BookburnerEventHandler.dissipateSpellAt(caster, serverLevel,
                        lastOutOfRangePos != null ? lastOutOfRangePos : caster.position());
                return true;
            }
        }
        return false;
    }

    private static LivingEntity invokeCastDataTarget(ICastData castData, ServerLevel level) {
        MethodHandle mh = CAST_DATA_ACCESSORS.get(castData.getClass()).targetMh();
        if (mh != null) {
            try {
                return (LivingEntity) mh.invokeExact((Object) castData, level);
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static Vec3 invokeCastDataPosition(ICastData castData, ServerLevel level) {
        MethodHandle mh = CAST_DATA_ACCESSORS.get(castData.getClass()).posMh();
        if (mh != null) {
            try {
                return (Vec3) mh.invokeExact((Object) castData, level);
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static Vec3 invokeCastDataCenter(ICastData castData) {
        MethodHandle mh = CAST_DATA_ACCESSORS.get(castData.getClass()).centerMh();
        if (mh != null) {
            try {
                return (Vec3) mh.invokeExact((Object) castData);
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static Collection<UUID> invokeCastDataTargets(ICastData castData) {
        MethodHandle mh = CAST_DATA_ACCESSORS.get(castData.getClass()).targetsMh();
        if (mh != null) {
            try {
                Collection<?> col = (Collection<?>) mh.invokeExact((Object) castData);
                if (col != null && !col.isEmpty()) {
                    Object first = col.iterator().next();
                    if (first instanceof UUID) {
                        return (Collection<UUID>) col;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static boolean isMobilityOrBlinkSpell(AbstractSpell spell) {
        Boolean cached = MOBILITY_SPELL_CACHE.get(spell);
        if (cached != null) {
            return cached;
        }
        String name = spell.getSpellName();
        boolean result = false;
        if (name != null) {
            String lower = name.toLowerCase(Locale.ROOT);
            result = lower.contains("step")
                    || lower.contains("teleport")
                    || lower.contains("dash")
                    || lower.contains("blink")
                    || lower.contains("portal")
                    || lower.contains("recall")
                    || lower.contains("pocket_dimension")
                    || lower.contains("ascension");
        }
        MOBILITY_SPELL_CACHE.putIfAbsent(spell, result);
        return result;
    }

    /**
     * 严格判定是否为「需吟唱类铁魔法」：仅 {@link CastType#LONG} 且基础吟唱时长 &gt; 0。
     * 瞬发（{@link CastType#INSTANT}）与持续引导（{@link CastType#CONTINUOUS}）均属于非吟唱类法术。
     */
    static boolean isChantedLongSpell(AbstractSpell spell, int spellLevel) {
        return spell != null
                && spell.getCastType() == CastType.LONG
                && spell.getCastTime(Math.max(1, spellLevel)) > 0;
    }

    private static double readCastTimeReduction(LivingEntity entity) {
        if (AttributeRegistry.CAST_TIME_REDUCTION.isPresent()) {
            return entity.getAttributeValue(AttributeRegistry.CAST_TIME_REDUCTION.get());
        }
        return 1.0D;
    }

    private static int computeEffectiveCastTicksForBonus(AbstractSpell spell, int spellLevel,
                                                         double castTimeReduction, BookburnerState.Params params) {
        if (spell == null || !isChantedLongSpell(spell, spellLevel)) {
            return 0;
        }
        int rawBaseTicks = Math.max(0, spell.getCastTime(Math.max(1, spellLevel)));
        return BookburnerState.computeInvertedCastTimeTicks(rawBaseTicks, castTimeReduction, params);
    }

    private static BookburnerState.CastSnapshot resolveCastSnapshot(DamageSource source,
                                                                    AbstractSpell spell,
                                                                    LivingEntity caster,
                                                                    BookburnerState.PlayerData data) {
        if (spell == null) {
            return null;
        }
        String spellId = spell.getSpellId();
        EntityOriginSnapshot entitySnapshot = lookupEntityOriginSnapshot(source);
        if (entitySnapshot != null && spellId.equals(entitySnapshot.spellId())) {
            return new BookburnerState.CastSnapshot(entitySnapshot.spellLevel(), entitySnapshot.castTimeReduction());
        }
        BookburnerState.CastSnapshot recorded = data.getRecordedCastSnapshot(spellId);
        if (recorded != null) {
            return recorded;
        }
        return new BookburnerState.CastSnapshot(1, readCastTimeReduction(caster));
    }

    private static EntityOriginSnapshot lookupEntityOriginSnapshot(DamageSource source) {
        if (source == null) {
            return null;
        }
        Entity direct = source.getDirectEntity();
        if (direct != null) {
            EntityOriginSnapshot snap = getEntityOriginSpell(direct);
            if (snap != null) {
                return snap;
            }
        }
        Entity causing = source.getEntity();
        if (causing != null && !(causing instanceof Player)) {
            return getEntityOriginSpell(causing);
        }
        return null;
    }

    private static int getRemainingCooldownTicks(MagicData magicData, String spellId) {
        if (magicData == null) {
            return 0;
        }
        return getRemainingCooldownTicks(magicData.getPlayerCooldowns(), spellId);
    }

    private static int getRemainingCooldownTicks(PlayerCooldowns cooldowns, String spellId) {
        if (cooldowns == null || spellId == null || spellId.isEmpty()) {
            return 0;
        }
        Map<String, CooldownInstance> spellCooldowns = cooldowns.getSpellCooldowns();
        if (spellCooldowns == null) {
            return 0;
        }
        CooldownInstance instance = spellCooldowns.get(spellId);
        return instance != null ? Math.max(0, instance.getCooldownRemaining()) : 0;
    }

    private static void onSpellOnCast(SpellOnCastEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.level().isClientSide()) {
            return;
        }
        if (!BookburnerState.isServerEquipped(player.getUUID())) {
            return;
        }
        String spellId = event.getSpellId();
        AbstractSpell spell = SpellRegistry.getSpell(spellId);
        int spellLevel = event.getSpellLevel();
        BookburnerState.PlayerData data = BookburnerState.getOrCreate(player.getUUID());
        data.recordSpellCast(spellId, spellLevel, readCastTimeReduction(player));
        // 成就：无声渎神 —— 佩戴舌钉时需吟唱的 LONG 型法术被瞬发施放
        if (isChantedLongSpell(spell, spellLevel)) {
            com.luckgoose.goosecurios.advancement.GooseAdvancements.trigger(player,
                    com.luckgoose.goosecurios.advancement.GooseAdvancements.BOOKBURNER_INSTANT);
        }

        // 仅对受冷却机制约束的来源（法术书/法杖与武器灌注）执行赊法结算，与拒放检查严格对齐
        CastSource source = event.getCastSource();
        if (!supportsCooldownBorrowSource(source)) {
            return;
        }

        MagicData magicData = MagicData.getPlayerMagicData(player);
        // 持续引导型法术每 10 tick 重复触发一次 castSpell，仅在起手首次脉冲结算冷却赊法
        if (spell != null && spell.getCastType() == CastType.CONTINUOUS) {
            if (magicData != null && magicData.isCasting()
                    && magicData.getCastDuration() > 0
                    && magicData.getCastDurationRemaining() < magicData.getCastDuration() - 10) {
                return;
            }
        }
        // 多段重施型法术同一轮施法仅首段结算一次冷却赊法
        if (magicData != null && magicData.getPlayerRecasts() != null
                && magicData.getPlayerRecasts().hasRecastForSpell(spellId)) {
            return;
        }

        int remainingCooldownTicks = getRemainingCooldownTicks(magicData, spellId);
        if (remainingCooldownTicks > 0) {
            data.recordCarriedCooldown(spellId, remainingCooldownTicks, player.level().getGameTime());
            BookburnerEventHandler.handleCooldownBorrow(player, remainingCooldownTicks);
        }
    }

    private static void onSpellDamage(SpellDamageEvent event) {
        LivingEntity target = event.getEntity();
        if (target == null || target.level().isClientSide()) {
            return;
        }
        SpellDamageSource source = event.getSpellDamageSource();
        if (source == null || !(source.getEntity() instanceof ServerPlayer caster) || target == caster) {
            return;
        }
        if (!BookburnerState.isServerEquipped(caster.getUUID())) {
            return;
        }
        if (DamageSources.isFriendlyFireBetween(caster, target) || target.isInvulnerableTo(source)) {
            return;
        }

        BookburnerState.Params params = BookburnerState.Params.fromConfig();
        BookburnerState.PlayerData data = BookburnerState.getOrCreate(caster.getUUID());
        AbstractSpell spell = source.spell();
        BookburnerState.CastSnapshot snapshot = resolveCastSnapshot(source, spell, caster, data);
        boolean isChantedLong = spell != null && snapshot != null && isChantedLongSpell(spell, snapshot.spellLevel());
        int effectiveCastTicks = isChantedLong
                ? computeEffectiveCastTicksForBonus(spell, snapshot.spellLevel(), snapshot.castTimeReduction(), params)
                : 0;

        long now = target.level().getGameTime();
        IdentityHashMap<DamageSource, HandledDamageEntry> handledMap = HANDLED_SPELL_DAMAGES.get();
        pruneStaleHandledEntries(handledMap, now);
        handledMap.put(source, new HandledDamageEntry(target.getId(), now));

        float updated = BookburnerEventHandler.applyRangeAndCastScaling(
                caster, target, event.getAmount(), effectiveCastTicks, isChantedLong);
        if (updated <= 0.0F) {
            handledMap.remove(source);
            event.setAmount(0.0F);
            event.setCanceled(true);
        } else {
            event.setAmount(updated);
        }
    }

    /**
     * 覆盖所有跳过 {@code DamageSources.applyDamage} 直接调用 {@code LivingEntity#hurt} 的铁魔法实体与召唤物
     * （如地震、毒云、火海、龙息池、铁魔法召唤物等），同时严格排除非铁魔法实体及女仆/诡厄铁魔法仆从。
     */
    private static void onLivingHurt(LivingHurtEvent event) {
        LivingEntity target = event.getEntity();
        if (target == null || target.level().isClientSide() || !BookburnerState.hasAnyServerEquipped()) {
            return;
        }
        long now = target.level().getGameTime();
        DamageSource source = event.getSource();

        IdentityHashMap<DamageSource, HandledDamageEntry> handledMap = HANDLED_SPELL_DAMAGES.get();
        if (!handledMap.isEmpty()) {
            HandledDamageEntry handled = handledMap.get(source);
            if (handled != null && handled.targetId() == target.getId() && handled.gameTime() == now) {
                handledMap.remove(source);
                return;
            }
            pruneStaleHandledEntries(handledMap, now);
        }

        ServerPlayer caster = resolveIronsDamageCaster(source);
        if (caster == null || caster == target || !BookburnerState.isServerEquipped(caster.getUUID())) {
            return;
        }
        if (!isIronsSpellOrSummonDamage(source)) {
            return;
        }
        if (DamageSources.isFriendlyFireBetween(caster, target) || target.isInvulnerableTo(source)) {
            return;
        }

        BookburnerState.Params params = BookburnerState.Params.fromConfig();
        BookburnerState.PlayerData data = BookburnerState.getOrCreate(caster.getUUID());
        AbstractSpell originSpell = resolveOriginSpell(source);
        BookburnerState.CastSnapshot snapshot = resolveCastSnapshot(source, originSpell, caster, data);
        boolean isChantedLong = originSpell != null && snapshot != null
                && isChantedLongSpell(originSpell, snapshot.spellLevel());
        int effectiveCastTicks = isChantedLong
                ? computeEffectiveCastTicksForBonus(originSpell, snapshot.spellLevel(), snapshot.castTimeReduction(), params)
                : 0;

        float updated = BookburnerEventHandler.applyRangeAndCastScaling(
                caster, target, event.getAmount(), effectiveCastTicks, isChantedLong);
        if (updated <= 0.0F) {
            event.setAmount(0.0F);
            event.setCanceled(true);
        } else {
            event.setAmount(updated);
        }
    }

    private static void pruneStaleHandledEntries(IdentityHashMap<DamageSource, HandledDamageEntry> map, long now) {
        if (map.isEmpty()) {
            return;
        }
        map.entrySet().removeIf(e -> Math.abs(now - e.getValue().gameTime()) > 1L);
    }

    private static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !BookburnerState.hasAnyServerEquipped()) {
            return;
        }
        Entity entity = event.getEntity();
        if (entity instanceof Player || entity instanceof PartEntity<?>
                || entity instanceof ItemEntity || entity instanceof ExperienceOrb
                || entity instanceof ThrownEnderpearl || entity instanceof FishingHook) {
            return;
        }

        boolean isSummon = entity instanceof MagicSummon;
        boolean ironsNative = isSummon || isIronsSpellEntity(entity);
        Deque<OnCastScope> scopeStack = ON_CAST_SCOPES.get();
        OnCastScope activeScope = scopeStack != null ? scopeStack.peek() : null;

        // 严格过滤非铁魔法实体：非铁魔法原生/召唤实体仅在同步执行 AbstractSpell#onCast 栈帧内且为非生物法术实体时才被捕获
        if (!ironsNative) {
            if (activeScope == null || entity instanceof LivingEntity) {
                return;
            }
        }

        ServerPlayer caster = resolveIronsEntityCaster(entity, level, isSummon);
        if (caster == null && activeScope != null && !(entity instanceof LivingEntity)) {
            ServerPlayer scopedPlayer = level.getServer().getPlayerList().getPlayer(activeScope.casterId());
            if (scopedPlayer != null && scopedPlayer.level() == level) {
                caster = scopedPlayer;
            }
        }
        if (caster == null || !BookburnerState.isServerEquipped(caster.getUUID())) {
            return;
        }
        if (!ironsNative && (activeScope == null || !activeScope.casterId().equals(caster.getUUID()))) {
            return;
        }

        String originSpellId;
        int originSpellLevel;
        double originCastTimeReduction;
        if (activeScope != null && activeScope.casterId().equals(caster.getUUID())) {
            // 优先使用实体自身可精确推断的法术 ID（避免延迟火海等被外层其他法术误盖），推不出时采用当前同步 onCast 栈帧的法术 ID
            String inferred = inferSpellIdFromEntity(entity);
            if (inferred != null && !inferred.equals(activeScope.spellId())) {
                originSpellId = inferred;
                BookburnerState.PlayerData casterData = BookburnerState.getIfPresent(caster.getUUID());
                BookburnerState.CastSnapshot recorded = casterData != null
                        ? casterData.getRecordedCastSnapshot(inferred)
                        : null;
                originSpellLevel = recorded != null ? recorded.spellLevel() : 1;
                originCastTimeReduction = recorded != null ? recorded.castTimeReduction() : readCastTimeReduction(caster);
            } else {
                originSpellId = activeScope.spellId();
                originSpellLevel = activeScope.spellLevel();
                originCastTimeReduction = activeScope.castTimeReduction();
            }
        } else {
            originSpellId = inferSpellIdFromEntity(entity);
            BookburnerState.PlayerData casterData = BookburnerState.getIfPresent(caster.getUUID());
            BookburnerState.CastSnapshot recorded = casterData != null
                    ? casterData.getRecordedCastSnapshot(originSpellId)
                    : null;
            originSpellLevel = recorded != null ? recorded.spellLevel() : 1;
            originCastTimeReduction = recorded != null ? recorded.castTimeReduction() : readCastTimeReduction(caster);
        }

        if (originSpellId != null && !originSpellId.isEmpty()) {
            setEntityOriginSpell(entity,
                    new EntityOriginSnapshot(originSpellId, originSpellLevel, originCastTimeReduction, originSpellGeneration));
        }

        // 召唤随从/坐骑与纯视觉光效/传送门实体不作为弹体销毁（随从超距伤害在 onLivingHurt 中统一拦截）
        if (isSummon || isVisualOrUtilityNonDissipatingEntity(entity)) {
            return;
        }

        double dist = computeSpellEntityRangeDistance(caster, entity);
        BookburnerState.Params params = BookburnerState.Params.fromConfig();
        if (dist > params.maxEffectiveRangeBlocks()) {
            clearEntityOriginSpell(entity);
            BookburnerEventHandler.dissipateSpellAt(caster, level, entity.position());
            event.setCanceled(true);
            return;
        }

        TRACKED_ENTITIES.add(new TrackedSpellEntity(
                caster.getUUID(), level, entity.getId(), level.getGameTime() + TRACKED_ENTITY_TTL_TICKS));
    }

    private static void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide()) {
            clearEntityOriginSpell(event.getEntity());
        }
    }

    /**
     * 每 tick 监测正在引导中的目标/区域锁定类铁魔法（如念力、星落等），超出最大有效射程时立刻中止并消散。
     */
    private static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) {
            return;
        }
        if (!BookburnerState.isServerEquipped(player.getUUID())) {
            return;
        }
        MagicData magicData = MagicData.getPlayerMagicData(player);
        if (magicData == null || !magicData.isCasting()) {
            return;
        }
        AbstractSpell castingSpell = SpellRegistry.getSpell(magicData.getCastingSpellId());
        if (castingSpell != null && shouldCancelOutOfRangeTargetCast(castingSpell, player.level(), player, magicData)) {
            Utils.serverSideCancelCast(player);
        }
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || TRACKED_ENTITIES.isEmpty()) {
            return;
        }
        BookburnerState.Params params = BookburnerState.Params.fromConfig();
        double maxRange = Math.max(0.5D, params.maxEffectiveRangeBlocks());

        Iterator<TrackedSpellEntity> it = TRACKED_ENTITIES.iterator();
        while (it.hasNext()) {
            TrackedSpellEntity tracked = it.next();
            ServerLevel level = tracked.level();
            if (level == null || level.getServer() == null || !level.getServer().isRunning()) {
                ENTITY_ORIGIN_SPELL.remove(tracked.entityId());
                it.remove();
                continue;
            }
            long now = level.getGameTime();
            if (now > tracked.expireTick()) {
                it.remove();
                continue;
            }
            Entity ent = level.getEntity(tracked.entityId());
            if (ent == null || !ent.isAlive() || ent.isRemoved()) {
                ENTITY_ORIGIN_SPELL.remove(tracked.entityId());
                it.remove();
                continue;
            }
            ServerPlayer caster = level.getServer().getPlayerList().getPlayer(tracked.ownerId());
            if (caster == null || !caster.isAlive() || caster.level() != level
                    || !BookburnerState.isServerEquipped(caster.getUUID())) {
                it.remove();
                continue;
            }
            if (computeSpellEntityRangeDistance(caster, ent) > maxRange) {
                BookburnerEventHandler.dissipateSpellAt(caster, level, ent.position());
                clearEntityOriginSpell(ent);
                ent.discard();
                it.remove();
            }
        }
    }

    private static double computeSpellEntityRangeDistance(ServerPlayer caster, Entity ent) {
        // 星落/万箭齐发/霜降等天降类弹体生成于目标上方高空向下坠落，飞行阶段按水平表面距离判定，命中伤害仍严格按三维表面距离结算
        if (ent.getY() - caster.getEyeY() > 6.0D && ent.getDeltaMovement().y < -0.05D) {
            return BookburnerEventHandler.computeHorizontalSurfaceDistance(caster, ent);
        }
        return BookburnerEventHandler.computeSurfaceDistance(caster, ent);
    }

    /**
     * 严格解析铁魔法伤害的施法玩家：
     * <ul>
     *   <li>玩家自身直接/间接造成的铁魔法伤害；</li>
     *   <li>玩家通过铁魔法召唤的 {@link MagicSummon}；</li>
     *   <li>明确排除车万女仆（{@code EntityMaid}）、诡厄铁魔法仆从（{@code SpellCastingSummoned}）、驯服宠物等其他归属生物施放的法术。</li>
     * </ul>
     */
    private static ServerPlayer resolveIronsDamageCaster(DamageSource source) {
        Entity causing = source.getEntity();
        if (causing instanceof ServerPlayer sp) {
            return sp;
        }
        if (causing instanceof MagicSummon summon && summon.getSummoner() instanceof ServerPlayer sp) {
            return sp;
        }
        Entity direct = source.getDirectEntity();
        if (direct instanceof MagicSummon summon && summon.getSummoner() instanceof ServerPlayer sp) {
            return sp;
        }
        // 若造成者是其他活体生物（例如女仆、诡厄仆从、狼等非 MagicSummon 的生物），绝不归属给其主人玩家
        if (causing instanceof LivingEntity) {
            return null;
        }
        if (direct != null && !(direct instanceof LivingEntity) && direct.level() instanceof ServerLevel serverLevel) {
            ServerPlayer fromDirect = resolveIronsEntityCaster(direct, serverLevel, false);
            if (fromDirect != null) {
                return fromDirect;
            }
        }
        if (causing != null && causing.level() instanceof ServerLevel serverLevel) {
            return resolveIronsEntityCaster(causing, serverLevel, false);
        }
        return null;
    }

    static ServerPlayer resolveIronsEntityCaster(Entity entity, ServerLevel level, boolean isSummon) {
        if (entity == null) {
            return null;
        }
        if (isSummon && entity instanceof MagicSummon summon) {
            LivingEntity summoner = summon.getSummoner();
            if (summoner != null) {
                return summoner instanceof ServerPlayer sp ? sp : null;
            }
        }
        // 非 MagicSummon 的活体生物仅允许铁魔法自身法术生物（如 VoidTentacle）走反射找 owner，绝不匹配女仆/仆从/宠物的 OwnableEntity
        if (entity instanceof LivingEntity && !isIronsSpellEntity(entity)) {
            return null;
        }
        if (entity instanceof Projectile proj) {
            Entity owner = proj.getOwner();
            if (owner != null) {
                return owner instanceof ServerPlayer sp ? sp : null;
            }
        }
        if (entity instanceof TraceableEntity traceable) {
            Entity owner = traceable.getOwner();
            if (owner != null) {
                return owner instanceof ServerPlayer sp ? sp : null;
            }
        }
        if (!(entity instanceof LivingEntity) && entity instanceof OwnableEntity ownable) {
            Entity owner = ownable.getOwner();
            if (owner != null) {
                return owner instanceof ServerPlayer sp ? sp : null;
            }
        }

        EntityClassMeta meta = ENTITY_CLASS_META.get(entity.getClass());
        if (meta.ownerMethodMh() != null) {
            try {
                Entity res = (Entity) meta.ownerMethodMh().invokeExact((Object) entity);
                if (res instanceof ServerPlayer sp) {
                    return sp;
                }
            } catch (Throwable ignored) {
            }
        }

        if (meta.ownerFieldMh() != null) {
            try {
                Entity res = (Entity) meta.ownerFieldMh().invokeExact((Object) entity);
                if (res instanceof ServerPlayer sp) {
                    return sp;
                }
            } catch (Throwable ignored) {
            }
        }

        if (meta.ownerUuidFieldMh() != null && level != null) {
            try {
                UUID uuid = (UUID) meta.ownerUuidFieldMh().invokeExact((Object) entity);
                if (uuid != null) {
                    return level.getServer().getPlayerList().getPlayer(uuid);
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    /** 供外部模组兼容判断伤害是否属于 Iron's Spells（覆盖 refined_mod / ias_spellbooks 等附属 SpellDamageSource）。 */
    static boolean isIronsSpellDamage(DamageSource source) {
        return source != null && isIronsSpellOrSummonDamage(source);
    }

    private static boolean isIronsSpellOrSummonDamage(DamageSource source) {
        if (source instanceof SpellDamageSource) {
            return true;
        }
        if (source.getEntity() instanceof MagicSummon || source.getDirectEntity() instanceof MagicSummon) {
            return true;
        }
        Entity direct = source.getDirectEntity();
        if (direct != null && getEntityOriginSpell(direct) != null) {
            return true;
        }
        Entity causing = source.getEntity();
        if (causing != null && !(causing instanceof Player) && getEntityOriginSpell(causing) != null) {
            return true;
        }
        ResourceLocation dmgKey = source.typeHolder().unwrapKey().map(k -> k.location()).orElse(null);
        if (dmgKey != null && "irons_spellbooks".equals(dmgKey.getNamespace())) {
            return true;
        }
        return direct != null && isIronsSpellEntity(direct);
    }

    private static AbstractSpell resolveOriginSpell(DamageSource source) {
        if (source instanceof SpellDamageSource sds && sds.spell() != null) {
            return sds.spell();
        }
        Entity direct = source.getDirectEntity();
        if (direct != null) {
            EntityOriginSnapshot tracked = getEntityOriginSpell(direct);
            String trackedId = tracked != null ? tracked.spellId() : inferSpellIdFromEntity(direct);
            AbstractSpell spell = lookupValidSpell(trackedId);
            if (spell != null) {
                return spell;
            }
        }
        Entity causing = source.getEntity();
        if (causing != null && !(causing instanceof Player)) {
            EntityOriginSnapshot tracked = getEntityOriginSpell(causing);
            String trackedId = tracked != null ? tracked.spellId() : inferSpellIdFromEntity(causing);
            AbstractSpell spell = lookupValidSpell(trackedId);
            if (spell != null) {
                return spell;
            }
        }
        return null;
    }

    private static AbstractSpell lookupValidSpell(String spellId) {
        if (spellId == null || spellId.isEmpty()) {
            return null;
        }
        AbstractSpell s = SpellRegistry.getSpell(spellId);
        return (s != null && !"irons_spellbooks:none".equals(s.getSpellId())) ? s : null;
    }

    private static String inferSpellIdFromEntity(Entity entity) {
        return entityTypeMeta(entity).inferredSpellId();
    }

    private static String inferSpellIdFromPath(String path) {
        if (path.contains("fire_eruption")) {
            return "irons_spellbooks:raise_hell";
        }
        if (path.contains("earthquake")) {
            return "irons_spellbooks:earthquake";
        }
        if (path.contains("fire_field")) {
            return "irons_spellbooks:magma_bomb";
        }
        if (path.contains("poison_cloud") || path.contains("poison_splash")) {
            return "irons_spellbooks:poison_splash";
        }
        if (path.contains("dragon_breath")) {
            return "irons_spellbooks:dragon_breath";
        }
        if (path.contains("thrown_spear")) {
            return "irons_spellbooks:throw";
        }
        if (path.contains("fiery_dagger")) {
            return "irons_spellbooks:fiery_dagger";
        }
        if (path.contains("ice_tomb")) {
            return "irons_spellbooks:ice_tomb";
        }
        if (path.contains("wisp")) {
            return "irons_spellbooks:wisp";
        }
        if (path.contains("firefly_swarm")) {
            return "irons_spellbooks:firefly_swarm";
        }
        if (path.contains("tentacle")) {
            return "irons_spellbooks:sculk_tentacles";
        }
        if (path.contains("summoned_zombie") || path.contains("summoned_skeleton")) {
            return "irons_spellbooks:raise_dead";
        }
        if (path.contains("summoned_vex")) {
            return "irons_spellbooks:summon_vex";
        }
        if (path.contains("summoned_polar_bear")) {
            return "irons_spellbooks:summon_polar_bear";
        }
        if (path.contains("summoned_sword") || path.contains("summoned_claymore") || path.contains("summoned_rapier")) {
            return "irons_spellbooks:summon_swords";
        }
        return null;
    }

    private static boolean isVisualOrUtilityNonDissipatingEntity(Entity entity) {
        return ENTITY_CLASS_META.get(entity.getClass()).nonDissipatingByClass()
                || entityTypeMeta(entity).nonDissipatingById();
    }

    /**
     * 判断是否为铁魔法或其附属模组（如 Illage and Spell-age / Power of the Void 等）的原生法术实体。
     */
    private static boolean isIronsSpellEntity(Entity entity) {
        return ENTITY_CLASS_META.get(entity.getClass()).ironsNativeByClass()
                || entityTypeMeta(entity).ironsNamespace();
    }

    private static volatile boolean manaSyncProbed;
    private static java.lang.reflect.Method legacyUpdateClientMethod;
    private static java.lang.reflect.Constructor<?> syncManaPacketCtor;
    private static java.lang.reflect.Method sendToPlayerMethod;
    private static boolean playerFirstArg;

    /**
     * 兼容 Iron's Spells 3.1.x ~ 3.15+ 全版本的法力恢复与客户端同步（避免直接引用已在 3.15+ 移除的 UpdateClient）
     */
    public static void restoreManaCrossVersion(ServerPlayer player, float amount) {
        try {
            MagicData magicData = MagicData.getPlayerMagicData(player);
            if (magicData == null) {
                return;
            }
            magicData.addMana(amount);
            syncManaToClientReflective(player, magicData);
        } catch (Throwable ignored) {
        }
    }

    private static void syncManaToClientReflective(ServerPlayer player, MagicData magicData) {
        if (!manaSyncProbed) {
            probeManaSyncHandles();
        }
        try {
            if (legacyUpdateClientMethod != null) {
                legacyUpdateClientMethod.invoke(null, player, magicData);
                return;
            }
            if (syncManaPacketCtor != null && sendToPlayerMethod != null) {
                Object packet = syncManaPacketCtor.newInstance(magicData);
                if (playerFirstArg) {
                    sendToPlayerMethod.invoke(null, player, packet);
                } else {
                    sendToPlayerMethod.invoke(null, packet, player);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static synchronized void probeManaSyncHandles() {
        if (manaSyncProbed) {
            return;
        }
        try {
            // 1. 旧版 UpdateClient#SendManaUpdate(ServerPlayer, MagicData)
            try {
                Class<?> uc = Class.forName("io.redspace.ironsspellbooks.api.util.UpdateClient");
                legacyUpdateClientMethod = uc.getMethod("SendManaUpdate", ServerPlayer.class, MagicData.class);
                return;
            } catch (Throwable ignored) {
            }

            // 2. 新版 SyncManaPacket / ClientboundSyncMana + PacketDistributor / Messages#sendToPlayer
            String[] packetClassNames = {
                    "io.redspace.ironsspellbooks.network.SyncManaPacket",
                    "io.redspace.ironsspellbooks.network.mana.SyncManaPacket",
                    "io.redspace.ironsspellbooks.network.packets.SyncManaPacket",
                    "io.redspace.ironsspellbooks.network.ClientboundSyncMana"
            };
            Class<?> packetClass = null;
            for (String name : packetClassNames) {
                try {
                    Class<?> candidate = Class.forName(name);
                    syncManaPacketCtor = candidate.getConstructor(MagicData.class);
                    packetClass = candidate;
                    break;
                } catch (Throwable ignored) {
                }
            }
            if (packetClass == null) {
                return;
            }

            String[] senderClassNames = {
                    "io.redspace.ironsspellbooks.setup.PacketDistributor",
                    "io.redspace.ironsspellbooks.setup.Messages"
            };
            for (String senderName : senderClassNames) {
                try {
                    Class<?> sender = Class.forName(senderName);
                    for (java.lang.reflect.Method m : sender.getMethods()) {
                        if (!"sendToPlayer".equals(m.getName()) || m.getParameterCount() != 2) {
                            continue;
                        }
                        Class<?>[] pts = m.getParameterTypes();
                        if (pts[0].isAssignableFrom(ServerPlayer.class) && pts[1].isAssignableFrom(packetClass)) {
                            sendToPlayerMethod = m;
                            playerFirstArg = true;
                            return;
                        }
                        if (pts[0].isAssignableFrom(packetClass) && pts[1].isAssignableFrom(ServerPlayer.class)) {
                            sendToPlayerMethod = m;
                            playerFirstArg = false;
                            return;
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        } finally {
            manaSyncProbed = true;
        }
    }
}
