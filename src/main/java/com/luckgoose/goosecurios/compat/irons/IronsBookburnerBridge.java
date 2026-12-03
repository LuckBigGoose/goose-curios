package com.luckgoose.goosecurios.compat.irons;

import io.redspace.ironsspellbooks.api.events.SpellDamageEvent;
import io.redspace.ironsspellbooks.api.events.SpellOnCastEvent;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.api.spells.ICastData;
import io.redspace.ironsspellbooks.config.ServerConfigs;
import io.redspace.ironsspellbooks.damage.SpellDamageSource;
import io.redspace.ironsspellbooks.entity.mobs.MagicSummon;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.entity.PartEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * 铁之咒语与魔法隔离桥接类（仅在检测到 {@code irons_spellbooks} 加载时被加载）。
 */
final class IronsBookburnerBridge {

    private record TrackedSpellEntity(UUID ownerId, ServerLevel level, int entityId, long expireTick) {
    }

    private record ActiveSpellContext(String spellId, int spellLevel, long gameTime) {
    }

    private record HandledSpellDamage(int targetId, DamageSource source, long gameTime) {
    }

    private static final ConcurrentLinkedQueue<TrackedSpellEntity> TRACKED_ENTITIES = new ConcurrentLinkedQueue<>();
    private static final Map<UUID, ActiveSpellContext> LAST_CAST_BY_PLAYER = new ConcurrentHashMap<>();
    private static final Map<Integer, String> ENTITY_ORIGIN_SPELL = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Optional<Method>> OWNER_METHOD_CACHE = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Optional<Field>> OWNER_FIELD_CACHE = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Optional<Field>> OWNER_UUID_FIELD_CACHE = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Optional<Method>> CAST_DATA_TARGET_METHOD_CACHE = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Optional<Method>> CAST_DATA_POS_METHOD_CACHE = new ConcurrentHashMap<>();
    private static final ThreadLocal<HandledSpellDamage> LAST_HANDLED_SPELL_DAMAGE = new ThreadLocal<>();

    private IronsBookburnerBridge() {
    }

    static void registerEvents() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false,
                SpellOnCastEvent.class, IronsBookburnerBridge::onSpellOnCast);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGH, false,
                SpellDamageEvent.class, IronsBookburnerBridge::onSpellDamage);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGH, false,
                LivingHurtEvent.class, IronsBookburnerBridge::onLivingHurt);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false,
                EntityJoinLevelEvent.class, IronsBookburnerBridge::onEntityJoinLevel);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false,
                TickEvent.ServerTickEvent.class, IronsBookburnerBridge::onServerTick);
    }

    static int computeOverriddenCooldown(Object spellObj, Player player, Object castSourceObj) {
        if (!(spellObj instanceof AbstractSpell spell)) {
            return -1;
        }
        BookburnerState.Params params = BookburnerState.Params.fromConfig();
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
        LivingEntity target = invokeCastDataTarget(castData, serverLevel);
        if (target != null) {
            if (target == caster) {
                return false;
            }
            if (BookburnerEventHandler.computeSurfaceDistance(caster, target) > maxRange) {
                BookburnerEventHandler.dissipateSpellAt(caster, serverLevel, target.getBoundingBox().getCenter());
                return true;
            }
            return false;
        }

        Vec3 targetPos = invokeCastDataPosition(castData, serverLevel);
        if (targetPos != null && BookburnerEventHandler.computeDistanceToCaster(caster, targetPos) > maxRange) {
            BookburnerEventHandler.dissipateSpellAt(caster, serverLevel, targetPos);
            return true;
        }
        return false;
    }

    private static LivingEntity invokeCastDataTarget(ICastData castData, ServerLevel level) {
        Optional<Method> method = CAST_DATA_TARGET_METHOD_CACHE.computeIfAbsent(castData.getClass(), cls -> {
            try {
                Method m = cls.getMethod("getTarget", ServerLevel.class);
                return LivingEntity.class.isAssignableFrom(m.getReturnType()) ? Optional.of(m) : Optional.empty();
            } catch (ReflectiveOperationException ignored) {
                return Optional.empty();
            }
        });
        if (method.isPresent()) {
            try {
                Object res = method.get().invoke(castData, level);
                if (res instanceof LivingEntity living) {
                    return living;
                }
            } catch (ReflectiveOperationException ignored) {
            }
        }
        return null;
    }

    private static Vec3 invokeCastDataPosition(ICastData castData, ServerLevel level) {
        Optional<Method> method = CAST_DATA_POS_METHOD_CACHE.computeIfAbsent(castData.getClass(), cls -> {
            try {
                Method m = cls.getMethod("getTargetPosition", ServerLevel.class);
                return Vec3.class.isAssignableFrom(m.getReturnType()) ? Optional.of(m) : Optional.empty();
            } catch (ReflectiveOperationException ignored) {
                return Optional.empty();
            }
        });
        if (method.isPresent()) {
            try {
                Object res = method.get().invoke(castData, level);
                if (res instanceof Vec3 pos) {
                    return pos;
                }
            } catch (ReflectiveOperationException ignored) {
            }
        }
        return null;
    }

    private static boolean isMobilityOrBlinkSpell(AbstractSpell spell) {
        String name = spell.getSpellName();
        if (name == null) {
            return false;
        }
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.contains("step")
                || lower.contains("teleport")
                || lower.contains("dash")
                || lower.contains("blink")
                || lower.contains("portal")
                || lower.contains("recall")
                || lower.contains("pocket_dimension")
                || lower.contains("ascension");
    }

    private static boolean isChantedOrContinuous(AbstractSpell spell) {
        if (spell == null) {
            return false;
        }
        CastType type = spell.getCastType();
        return type == CastType.LONG || type == CastType.CONTINUOUS;
    }

    private static double readCastTimeReduction(LivingEntity entity) {
        if (AttributeRegistry.CAST_TIME_REDUCTION.isPresent()) {
            return entity.getAttributeValue(AttributeRegistry.CAST_TIME_REDUCTION.get());
        }
        return 1.0D;
    }

    private static int computeEffectiveCastTicksForBonus(AbstractSpell spell, LivingEntity caster,
                                                         BookburnerState.PlayerData data,
                                                         BookburnerState.Params params) {
        if (!isChantedOrContinuous(spell)) {
            return 0;
        }
        int lvl = data.getRecordedSpellLevel(spell.getSpellId());
        int rawBaseTicks = Math.max(0, spell.getCastTime(lvl));
        if (rawBaseTicks <= 0) {
            return 0;
        }
        return BookburnerState.computeInvertedCastTimeTicks(rawBaseTicks, readCastTimeReduction(caster), params);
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
        data.recordSpellLevel(spellId, spellLevel);
        LAST_CAST_BY_PLAYER.put(player.getUUID(),
                new ActiveSpellContext(spellId, spellLevel, player.level().getGameTime()));

        MagicData magicData = MagicData.getPlayerMagicData(player);
        // 方案 B：持续引导型法术引导期间每 10 tick 重复触发一次 castSpell，仅在起手首次脉冲结算过热与燃血
        if (spell != null && spell.getCastType() == CastType.CONTINUOUS) {
            if (magicData != null && magicData.isCasting()
                    && magicData.getCastDuration() > 0
                    && magicData.getCastDurationRemaining() < magicData.getCastDuration() - 10) {
                return;
            }
        }
        // 多段重施型法术（如「地狱浮现」3~5 连砸、「炽焰追踪弹幕」标靶、「火墙术」定锚）同一轮施法仅首段结算一次过热与燃血
        if (magicData != null && magicData.getPlayerRecasts() != null
                && magicData.getPlayerRecasts().hasRecastForSpell(spellId)) {
            return;
        }

        int rawBaseTicks = isChantedOrContinuous(spell) ? Math.max(0, spell.getCastTime(spellLevel)) : 0;
        boolean wasOriginallyChanted = rawBaseTicks > 0;
        int effectiveCastTicks = wasOriginallyChanted
                ? BookburnerState.computeInvertedCastTimeTicks(
                        rawBaseTicks, readCastTimeReduction(player), BookburnerState.Params.fromConfig())
                : 0;

        BookburnerEventHandler.handleSpellCastBackflow(player, wasOriginallyChanted, effectiveCastTicks);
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

        BookburnerState.Params params = BookburnerState.Params.fromConfig();
        BookburnerState.PlayerData data = BookburnerState.getOrCreate(caster.getUUID());
        AbstractSpell spell = source.spell();
        int effectiveCastTicks = computeEffectiveCastTicksForBonus(spell, caster, data, params);
        boolean wasChanted = effectiveCastTicks > 0;

        LAST_HANDLED_SPELL_DAMAGE.set(new HandledSpellDamage(target.getId(), source, target.level().getGameTime()));
        float updated = BookburnerEventHandler.applyRangeAndCastScaling(
                caster, target, event.getAmount(), effectiveCastTicks, wasChanted);
        if (updated <= 0.0F) {
            LAST_HANDLED_SPELL_DAMAGE.remove();
            event.setAmount(0.0F);
            event.setCanceled(true);
        } else {
            event.setAmount(updated);
        }
    }

    /**
     * 覆盖所有跳过 {@code DamageSources.applyDamage} 直接调用 {@code LivingEntity#hurt} 的法术、领域实体与召唤物：
     * <ul>
     *   <li>「地狱浮现」({@code FireEruptionAoe})、「地震」({@code EarthquakeAoe}) 等直接传入 {@link SpellDamageSource} 的法术；</li>
     *   <li>火海 ({@code FireField})、毒云 ({@code PoisonCloud})、龙息池 ({@code DragonBreathPool})、飞刀/投矛/冰墓等衍生实体；</li>
     *   <li>亡灵/恼鬼/北极熊/召唤魔剑等 {@link MagicSummon} 魔法召唤物。</li>
     * </ul>
     */
    private static void onLivingHurt(LivingHurtEvent event) {
        LivingEntity target = event.getEntity();
        if (target == null || target.level().isClientSide()) {
            return;
        }
        long now = target.level().getGameTime();
        DamageSource source = event.getSource();

        HandledSpellDamage handled = LAST_HANDLED_SPELL_DAMAGE.get();
        if (handled != null) {
            if (handled.targetId() == target.getId() && handled.source() == source && handled.gameTime() == now) {
                LAST_HANDLED_SPELL_DAMAGE.remove();
                return;
            }
            if (handled.gameTime() != now) {
                LAST_HANDLED_SPELL_DAMAGE.remove();
            }
        }

        ServerPlayer caster = resolveDamageCaster(source);
        if (caster == null || caster == target || !BookburnerState.isServerEquipped(caster.getUUID())) {
            return;
        }
        if (!isSpellOrSummonDamage(source)) {
            return;
        }

        BookburnerState.Params params = BookburnerState.Params.fromConfig();
        BookburnerState.PlayerData data = BookburnerState.getOrCreate(caster.getUUID());
        AbstractSpell originSpell = resolveOriginSpell(source, caster.getUUID(), now);
        int effectiveCastTicks = computeEffectiveCastTicksForBonus(originSpell, caster, data, params);
        boolean wasChanted = effectiveCastTicks > 0;

        float updated = BookburnerEventHandler.applyRangeAndCastScaling(
                caster, target, event.getAmount(), effectiveCastTicks, wasChanted);
        if (updated <= 0.0F) {
            event.setAmount(0.0F);
            event.setCanceled(true);
        } else {
            event.setAmount(updated);
        }
    }

    private static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        Entity entity = event.getEntity();
        if (entity instanceof Player || entity instanceof PartEntity<?>) {
            return;
        }

        ServerPlayer caster = resolveSpellEntityCaster(entity, level);
        if (caster == null || !BookburnerState.isServerEquipped(caster.getUUID())) {
            return;
        }

        ActiveSpellContext ctx = LAST_CAST_BY_PLAYER.get(caster.getUUID());
        boolean spawnedDuringSpellCast = ctx != null && Math.abs(level.getGameTime() - ctx.gameTime()) <= 2L;
        if (!spawnedDuringSpellCast && !isIronsSpellEntity(entity) && !(entity instanceof MagicSummon)) {
            return;
        }

        if (ENTITY_ORIGIN_SPELL.size() > 1024) {
            ENTITY_ORIGIN_SPELL.clear();
        }
        String originSpellId = spawnedDuringSpellCast ? ctx.spellId() : inferSpellIdFromEntity(entity, caster.getUUID());
        if (originSpellId != null && !originSpellId.isEmpty()) {
            ENTITY_ORIGIN_SPELL.put(entity.getId(), originSpellId);
        }

        // 召唤随从/坐骑与纯视觉光效/传送门实体不作为弹体销毁（随从超距伤害在 onLivingHurt 中统一拦截）
        if (entity instanceof MagicSummon || isVisualOrUtilityNonDissipatingEntity(entity)) {
            return;
        }

        double dist = computeSpellEntityRangeDistance(caster, entity);
        BookburnerState.Params params = BookburnerState.Params.fromConfig();
        if (dist > params.maxEffectiveRangeBlocks()) {
            BookburnerEventHandler.dissipateSpellAt(caster, level, entity.position());
            event.setCanceled(true);
            return;
        }

        TRACKED_ENTITIES.add(new TrackedSpellEntity(
                caster.getUUID(), level, entity.getId(), level.getGameTime() + 300L));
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
            long now = tracked.level().getGameTime();
            if (now > tracked.expireTick()) {
                ENTITY_ORIGIN_SPELL.remove(tracked.entityId());
                it.remove();
                continue;
            }
            Entity ent = tracked.level().getEntity(tracked.entityId());
            if (ent == null || !ent.isAlive()) {
                ENTITY_ORIGIN_SPELL.remove(tracked.entityId());
                it.remove();
                continue;
            }
            ServerPlayer caster = tracked.level().getServer().getPlayerList().getPlayer(tracked.ownerId());
            if (caster == null || !caster.isAlive() || caster.level() != tracked.level()
                    || !BookburnerState.isServerEquipped(caster.getUUID())) {
                ENTITY_ORIGIN_SPELL.remove(tracked.entityId());
                it.remove();
                continue;
            }
            if (computeSpellEntityRangeDistance(caster, ent) > maxRange) {
                BookburnerEventHandler.dissipateSpellAt(caster, tracked.level(), ent.position());
                ENTITY_ORIGIN_SPELL.remove(tracked.entityId());
                ent.discard();
                it.remove();
            }
        }
    }

    private static double computeSpellEntityRangeDistance(ServerPlayer caster, Entity ent) {
        // 星落/万箭齐发/霜降等天降类弹体生成于目标上方高空向下坠落，飞行阶段按水平距离判定，命中伤害仍严格按三维表面距离结算
        if (ent.getY() - caster.getEyeY() > 6.0D && ent.getDeltaMovement().y < -0.05D) {
            return BookburnerEventHandler.computeHorizontalDistanceToCaster(caster, ent.position());
        }
        return BookburnerEventHandler.computeDistanceToCaster(caster, ent.position());
    }

    private static ServerPlayer resolveDamageCaster(DamageSource source) {
        if (source.getEntity() instanceof ServerPlayer sp) {
            return sp;
        }
        Entity direct = source.getDirectEntity();
        if (direct != null && direct.level() instanceof ServerLevel serverLevel) {
            ServerPlayer fromDirect = resolveSpellEntityCaster(direct, serverLevel);
            if (fromDirect != null) {
                return fromDirect;
            }
        }
        Entity causing = source.getEntity();
        if (causing != null && causing.level() instanceof ServerLevel serverLevel) {
            return resolveSpellEntityCaster(causing, serverLevel);
        }
        return null;
    }

    private static ServerPlayer resolveSpellEntityCaster(Entity entity, ServerLevel level) {
        if (entity == null) {
            return null;
        }
        if (entity instanceof Projectile proj && proj.getOwner() instanceof ServerPlayer sp) {
            return sp;
        }
        if (entity instanceof MagicSummon summon && summon.getSummoner() instanceof ServerPlayer sp) {
            return sp;
        }
        if (entity instanceof TraceableEntity traceable && traceable.getOwner() instanceof ServerPlayer sp) {
            return sp;
        }
        if (entity instanceof OwnableEntity ownable && ownable.getOwner() instanceof ServerPlayer sp) {
            return sp;
        }

        Class<?> cls = entity.getClass();
        Optional<Method> getOwnerMethod = OWNER_METHOD_CACHE.computeIfAbsent(cls, c -> {
            try {
                Method m = c.getMethod("getOwner");
                return Entity.class.isAssignableFrom(m.getReturnType()) ? Optional.of(m) : Optional.empty();
            } catch (ReflectiveOperationException ignored) {
                return Optional.empty();
            }
        });
        if (getOwnerMethod.isPresent()) {
            try {
                Object res = getOwnerMethod.get().invoke(entity);
                if (res instanceof ServerPlayer sp) {
                    return sp;
                }
            } catch (ReflectiveOperationException ignored) {
            }
        }

        Optional<Field> ownerField = OWNER_FIELD_CACHE.computeIfAbsent(cls, IronsBookburnerBridge::findOwnerEntityField);
        if (ownerField.isPresent()) {
            try {
                Object res = ownerField.get().get(entity);
                if (res instanceof ServerPlayer sp) {
                    return sp;
                }
            } catch (ReflectiveOperationException ignored) {
            }
        }

        Optional<Field> uuidField = OWNER_UUID_FIELD_CACHE.computeIfAbsent(cls, IronsBookburnerBridge::findOwnerUuidField);
        if (uuidField.isPresent() && level != null) {
            try {
                Object res = uuidField.get().get(entity);
                if (res instanceof UUID uuid) {
                    return level.getServer().getPlayerList().getPlayer(uuid);
                }
            } catch (ReflectiveOperationException ignored) {
            }
        }
        return null;
    }

    private static Optional<Field> findOwnerEntityField(Class<?> cls) {
        for (Class<?> cur = cls; cur != null && cur != Entity.class && cur != Object.class; cur = cur.getSuperclass()) {
            for (String fieldName : new String[]{"cachedOwner", "owner", "summoner"}) {
                try {
                    Field f = cur.getDeclaredField(fieldName);
                    if (Entity.class.isAssignableFrom(f.getType())) {
                        f.setAccessible(true);
                        return Optional.of(f);
                    }
                } catch (ReflectiveOperationException ignored) {
                }
            }
        }
        return Optional.empty();
    }

    private static Optional<Field> findOwnerUuidField(Class<?> cls) {
        for (Class<?> cur = cls; cur != null && cur != Entity.class && cur != Object.class; cur = cur.getSuperclass()) {
            for (String fieldName : new String[]{"ownerUUID", "summonerUUID"}) {
                try {
                    Field f = cur.getDeclaredField(fieldName);
                    if (UUID.class.isAssignableFrom(f.getType())) {
                        f.setAccessible(true);
                        return Optional.of(f);
                    }
                } catch (ReflectiveOperationException ignored) {
                }
            }
        }
        return Optional.empty();
    }

    private static boolean isSpellOrSummonDamage(DamageSource source) {
        if (source instanceof SpellDamageSource) {
            return true;
        }
        if (source.getEntity() instanceof MagicSummon || source.getDirectEntity() instanceof MagicSummon) {
            return true;
        }
        Entity direct = source.getDirectEntity();
        if (direct != null && ENTITY_ORIGIN_SPELL.containsKey(direct.getId())) {
            return true;
        }
        Entity causing = source.getEntity();
        if (causing != null && !(causing instanceof Player) && ENTITY_ORIGIN_SPELL.containsKey(causing.getId())) {
            return true;
        }
        ResourceLocation dmgKey = source.typeHolder().unwrapKey().map(k -> k.location()).orElse(null);
        if (dmgKey != null && "irons_spellbooks".equals(dmgKey.getNamespace())) {
            return true;
        }
        return direct != null && isIronsSpellEntity(direct);
    }

    private static AbstractSpell resolveOriginSpell(DamageSource source, UUID casterUuid, long now) {
        if (source instanceof SpellDamageSource sds && sds.spell() != null) {
            return sds.spell();
        }
        Entity direct = source.getDirectEntity();
        if (direct != null) {
            String tracked = ENTITY_ORIGIN_SPELL.get(direct.getId());
            if (tracked == null) {
                tracked = inferSpellIdFromEntity(direct, casterUuid, false);
            }
            if (tracked != null) {
                AbstractSpell s = SpellRegistry.getSpell(tracked);
                if (s != null && !"irons_spellbooks:none".equals(s.getSpellId())) {
                    return s;
                }
            }
        }
        Entity causing = source.getEntity();
        if (causing != null && !(causing instanceof Player)) {
            String tracked = ENTITY_ORIGIN_SPELL.get(causing.getId());
            if (tracked == null) {
                tracked = inferSpellIdFromEntity(causing, casterUuid, false);
            }
            if (tracked != null) {
                AbstractSpell s = SpellRegistry.getSpell(tracked);
                if (s != null && !"irons_spellbooks:none".equals(s.getSpellId())) {
                    return s;
                }
            }
        }
        ActiveSpellContext ctx = LAST_CAST_BY_PLAYER.get(casterUuid);
        if (ctx != null && Math.abs(now - ctx.gameTime()) <= 5L) {
            AbstractSpell s = SpellRegistry.getSpell(ctx.spellId());
            if (s != null && !"irons_spellbooks:none".equals(s.getSpellId())) {
                return s;
            }
        }
        return null;
    }

    private static String inferSpellIdFromEntity(Entity entity, UUID casterUuid) {
        return inferSpellIdFromEntity(entity, casterUuid, true);
    }

    private static String inferSpellIdFromEntity(Entity entity, UUID casterUuid, boolean allowRecentCastFallback) {
        ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        String path = key != null ? key.getPath() : entity.getClass().getSimpleName().toLowerCase(Locale.ROOT);

        ActiveSpellContext ctx = LAST_CAST_BY_PLAYER.get(casterUuid);
        if (path.contains("fire_eruption")) {
            return "irons_spellbooks:raise_hell";
        }
        if (path.contains("earthquake")) {
            return "irons_spellbooks:earthquake";
        }
        if (path.contains("fire_field")) {
            if (ctx != null && ("irons_spellbooks:scorch".equals(ctx.spellId())
                    || "irons_spellbooks:magma_bomb".equals(ctx.spellId()))) {
                return ctx.spellId();
            }
            return "irons_spellbooks:magma_bomb";
        }
        if (path.contains("poison_cloud") || path.contains("poison_splash")) {
            if (ctx != null && ("irons_spellbooks:poison_arrow".equals(ctx.spellId())
                    || "irons_spellbooks:poison_splash".equals(ctx.spellId()))) {
                return ctx.spellId();
            }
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
        return (allowRecentCastFallback && ctx != null) ? ctx.spellId() : null;
    }

    private static boolean isVisualOrUtilityNonDissipatingEntity(Entity entity) {
        String simple = entity.getClass().getSimpleName();
        if (simple.endsWith("VisualEntity") || simple.contains("TargetedArea") || simple.contains("Portal")) {
            return true;
        }
        ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        if (key != null) {
            String p = key.getPath();
            return p.contains("target_area")
                    || p.contains("visual")
                    || p.contains("portal")
                    || p.contains("summoned_horse")
                    || p.contains("spectral_hammer");
        }
        return false;
    }

    private static boolean isIronsSpellEntity(Entity entity) {
        ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        if (key != null && "irons_spellbooks".equals(key.getNamespace())) {
            return true;
        }
        return entity.getClass().getPackageName().contains("ironsspellbooks");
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
            manaSyncProbed = true;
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
    }
}
