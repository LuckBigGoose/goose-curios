package com.luckgoose.goosecurios.event;

import com.Polarice3.Goety.api.entities.IOwned;
import com.Polarice3.Goety.api.items.magic.IWand;
import com.Polarice3.Goety.api.magic.IChargingSpell;
import com.Polarice3.Goety.api.magic.ISpell;
import com.Polarice3.Goety.api.magic.SpellType;
import com.Polarice3.Goety.common.entities.projectiles.AbstractBeam;
import com.Polarice3.Goety.common.entities.projectiles.GroundProjectile;
import com.Polarice3.Goety.common.entities.projectiles.ScatterMine;
import com.Polarice3.Goety.common.entities.projectiles.SpellEntity;
import com.Polarice3.Goety.common.entities.projectiles.SpellLightningBolt;
import com.Polarice3.Goety.common.entities.projectiles.TangleEntity;
import com.Polarice3.Goety.common.entities.util.AbstractTrap;
import com.Polarice3.Goety.common.events.spell.CastMagicEvent;
import com.Polarice3.Goety.common.events.spell.CastingMagicEvent;
import com.Polarice3.Goety.utils.NoKnockBackDamageSource;
import com.luckgoose.goosecurios.advancement.GooseAdvancements;
import com.luckgoose.goosecurios.compat.irons.IronsCompat;
import com.luckgoose.goosecurios.config.NineCalamitiesConfig;
import com.luckgoose.goosecurios.init.ModItems;
import com.luckgoose.goosecurios.mixin.LivingEntityLastHurtAccessor;
import com.luckgoose.goosecurios.network.CurioConfigSyncPacket;
import com.luckgoose.goosecurios.network.ModNetwork;
import com.luckgoose.goosecurios.network.NineCalamitiesCastBonusSyncPacket;
import com.luckgoose.goosecurios.network.ShortStatusMessagePacket;
import com.luckgoose.goosecurios.util.CurioPresenceIndex;
import com.luckgoose.goosecurios.util.EntityPersistentDataPeek;
import com.luckgoose.goosecurios.util.GooseEntityExt;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 九魔九厄戒指事件处理器
 * 
 * <p>实现核心游戏机制：
 * <ul>
 *   <li>伤害锁定：只有手持魔杖才能造成伤害（防止近战击杀）</li>
 *   <li>基础加成：根据装备的魔杖流派数量提供伤害加成</li>
 *   <li>施法加成：施放匹配流派的法术后，提供额外的层数加成</li>
 * </ul>
 * 
 * <p>加成计算公式：
 * <pre>
 * 总加成 = 基础加成 + 施法加成
 * 基础加成 = Σ 魔杖共鸣递减加成
 * 施法加成 = 单层施法加成（默认 5%）× 施法层数
 * 施法层数 = 已施放的不同流派数量
 * </pre>
 * 
 * <p>设计理念：
 * <ul>
 *   <li>鼓励多流派魔杖：装备越多不同流派的魔杖，基础加成越高</li>
 *   <li>施法刷新机制：施放匹配流派的法术才能刷新施法加成</li>
 *   <li>流派匹配要求：魔杖流派必须与施放的法术流派一致</li>
 * </ul>
 * 
 * <p>线程安全：使用HIGH优先级确保伤害锁定生效
 * 
 * @author luckgoose
 * @see NineCalamitiesConfig
 */
public class NineCalamitiesEventHandler {

    // ==================== NBT 键名 ====================
    
    /** NBT键：施法加成过期时间（游戏刻） */
    private static final String CAST_BONUS_UNTIL = "goose_curios.nine_calamities.cast_bonus_until";

    /** NBT键：已施放的法术流派列表 */
    private static final String CAST_BONUS_TYPES = "goose_curios.nine_calamities.cast_bonus_types";

    /** NBT键：施法加成版本号（用于客户端同步） */
    private static final String CAST_BONUS_VERSION = "goose_curios.nine_calamities.cast_bonus_version";

    /** NBT键：伤害锁定提示冷却时间 */
    private static final String DAMAGE_LOCK_MESSAGE_COOLDOWN = "goose_curios.nine_calamities.damage_lock_cooldown";

    /** 实体 PersistentData 键：副魔杖生成实体的伤害倍率（默认 0.5） */
    static final String SECONDARY_DAMAGE_SCALE_TAG = "goose_curios.nine_calamities.secondary_scale";

    /** 实体 PersistentData 键：副魔杖生成实体的施法批次号（用于跨魔杖无敌帧隔离） */
    static final String SECONDARY_CAST_NONCE_TAG = "goose_curios.nine_calamities.secondary_nonce";

    /** 实体 PersistentData 键：副魔杖生成实体的施法者 UUID */
    static final String SECONDARY_CASTER_UUID_TAG = "goose_curios.nine_calamities.secondary_caster";
    
    // ==================== 常量配置 ====================
    
    /** 
     * 伤害锁定提示的冷却时间：3秒（60 tick）
     * 防止同一提示频繁弹出干扰玩家
     */
    private static final long DAMAGE_LOCK_MESSAGE_COOLDOWN_TICKS = 20 * 3; // 3秒
    
    /** 
     * 伤害锁定提示的显示时长：1.5秒（30 tick）
     * 提示消息在屏幕上停留的时间
     */
    private static final int DAMAGE_LOCK_MESSAGE_DURATION_TICKS = 30; // 1.5秒

    /** 受击音效防爆音最小间隔（tick）：同一目标在九魔·九厄高频命中下，4 tick（0.2s）内最多播放 1 次受击音效。 */
    static final long HURT_SOUND_THROTTLE_TICKS = 4L;

    /** 原版受击无敌帧窗口（tick）：20 -> 10 共 10 tick（0.5 秒）。 */
    static final long VANILLA_IFRAME_TICKS = 10L;

    /** 主手魔杖回退无敌帧通道键（未注册/测试 Mock 魔杖使用）。 */
    static final long MAIN_WAND_CHANNEL_KEY = 0L;

    /** Goety 召唤物伤害类型键（避免静态引用 ModDamageSource 触发其类初始化）。 */
    static final ResourceKey<DamageType> GOETY_SUMMON_DAMAGE_TYPE =
            ResourceKey.create(Registries.DAMAGE_TYPE, new ResourceLocation("goety", "summon"));

    /** 仅追踪佩戴者生成的弹射物发射时是否为魔杖（内存态，离开世界/停服即清理）。 */
    private final Map<UUID, Boolean> trackedProjectiles = new ConcurrentHashMap<>();

    /** 追踪副魔杖生成的实体（仅无 Mixin 注入的单测 Mock 回退；实机通过 GooseEntityExt 侵入式字段 O(1) 直读）。 */
    private final Map<UUID, SecondaryEntityTag> trackedSecondaryEntities = new ConcurrentHashMap<>();
    private final java.util.concurrent.atomic.AtomicInteger activeSecondaryEntityCount = new java.util.concurrent.atomic.AtomicInteger();

    /** 按受害者索引的分魔杖 10-tick 无敌帧通道状态表（仅无 Mixin 单测回退；实机通过 GooseEntityExt 侵入式字段 O(1) 直读）。 */
    private static final Map<UUID, VictimIFrameState> IFRAME_STATE_BY_VICTIM = new ConcurrentHashMap<>();
    private static volatile int iframeGeneration = 1;

    /** 记录每个受害者在九魔·九厄齐射命中下的受击音效节流状态，按 victimUuid 索引实现 O(1) 离场清理。 */
    private static final Map<UUID, VictimSoundThrottle> HURT_SOUND_THROTTLE_BY_VICTIM = new ConcurrentHashMap<>();

    /** 联合齐射中批处理施法共振同步的脏标记（防止一次齐射发多次同步包）。 */
    private static final Set<UUID> DIRTY_CAST_BONUS_SYNC = ConcurrentHashMap.newKeySet();

    /** 记录佩戴者当 tick 右键使用的物品是否为魔杖，用于识别副手弩/瞬发法术等非蓄力弹射物。 */
    private final Map<UUID, RightClickSnapshot> lastRightClick = new ConcurrentHashMap<>();

    private record RightClickSnapshot(long gameTime, boolean wand) {
    }

    record SecondaryEntityTag(UUID casterUuid, float damageScale, long castNonce) {
    }

    /** 缓存魔杖 Item -> 稳定 64-bit 通道键，消除每次命中与副光束 tick 的注册表查询、toString 与 FNV-1a 重算。 */
    private static final Map<net.minecraft.world.item.Item, Long> WAND_CHANNEL_KEY_CACHE = new ConcurrentHashMap<>();

    /** 节流超阈值清理扫描，防止 >2048 目标时每次命中触发全表 removeIf 风暴。 */
    private static volatile long lastIFrameSweepTick = Long.MIN_VALUE;
    private static volatile long lastSoundSweepTick = Long.MIN_VALUE;

    private static final class VictimSoundThrottle {
        long lastPlayedTick = Long.MIN_VALUE;
        long armedTick = Long.MIN_VALUE;
        @Nullable
        java.lang.ref.WeakReference<DamageSource> armedSourceRef;
        @Nullable
        UUID armedAttackerUuid;
    }

    private static final class AttackerIFrameState {
        long lastVolleyHitTick = Long.MIN_VALUE;
        private long[] keys = new long[4];
        private long[] lastTicks = new long[4];
        private float[] lastAmounts = new float[4];
        private int size;

        synchronized int findIndex(long channelKey) {
            for (int i = 0; i < size; i++) {
                if (keys[i] == channelKey) {
                    return i;
                }
            }
            return -1;
        }

        synchronized void record(long channelKey, long hitTick, float amount) {
            int idx = findIndex(channelKey);
            if (idx >= 0) {
                lastTicks[idx] = hitTick;
                lastAmounts[idx] = amount;
                return;
            }
            if (size == keys.length) {
                int next = keys.length << 1;
                keys = java.util.Arrays.copyOf(keys, next);
                lastTicks = java.util.Arrays.copyOf(lastTicks, next);
                lastAmounts = java.util.Arrays.copyOf(lastAmounts, next);
            }
            keys[size] = channelKey;
            lastTicks[size] = hitTick;
            lastAmounts[size] = amount;
            size++;
        }

        synchronized long getLastHitTick(int idx) {
            return lastTicks[idx];
        }

        synchronized float getLastAmount(int idx) {
            return lastAmounts[idx];
        }

        synchronized void setLastAmount(int idx, float amount) {
            lastAmounts[idx] = amount;
        }
    }

    private static final class VictimIFrameState {
        final int generation;
        volatile long lastActivityTick = Long.MIN_VALUE;
        @Nullable
        private UUID primaryAttackerUuid;
        @Nullable
        private AttackerIFrameState primaryAttacker;
        @Nullable
        private Map<UUID, AttackerIFrameState> extraAttackers;

        VictimIFrameState(int generation) {
            this.generation = generation;
        }

        synchronized AttackerIFrameState getOrCreateAttacker(UUID attackerUuid) {
            if (primaryAttackerUuid == null) {
                primaryAttackerUuid = attackerUuid;
                primaryAttacker = new AttackerIFrameState();
                return primaryAttacker;
            }
            if (primaryAttackerUuid.equals(attackerUuid)) {
                return primaryAttacker;
            }
            if (extraAttackers == null) {
                extraAttackers = new java.util.HashMap<>(2);
            }
            return extraAttackers.computeIfAbsent(attackerUuid, k -> new AttackerIFrameState());
        }
    }

    // ==================== 玩家同步与弹射物追踪 ====================

    @SubscribeEvent
    public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer && serverPlayer.connection != null) {
            NineCalamitiesVolleyManager.clearPlayer(serverPlayer.getUUID());
            CurioConfigSyncPacket.sendTo(serverPlayer);
            syncActiveCastBonusIfPresent(serverPlayer);
        }
    }

    @SubscribeEvent
    public void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer && serverPlayer.connection != null) {
            // 客户端切维度会通过 LevelEvent.Unload 清空浮空法杖状态，必须重置服务端增量同步指纹以触发全量重发
            NineCalamitiesVolleyManager.clearPlayer(serverPlayer.getUUID());
            CurioConfigSyncPacket.sendTo(serverPlayer);
            syncActiveCastBonusIfPresent(serverPlayer);
        }
    }

    @SubscribeEvent
    public void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer && serverPlayer.connection != null) {
            NineCalamitiesVolleyManager.clearPlayer(serverPlayer.getUUID());
            CurioConfigSyncPacket.sendTo(serverPlayer);
            syncActiveCastBonusIfPresent(serverPlayer);
        }
    }

    @SubscribeEvent
    public void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID uuid = event.getEntity().getUUID();
        lastRightClick.remove(uuid);
        DIRTY_CAST_BONUS_SYNC.remove(uuid);
        NineCalamitiesVolleyManager.clearPlayer(uuid);
    }

    @SubscribeEvent
    public void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer viewer && event.getTarget() instanceof ServerPlayer target) {
            NineCalamitiesVolleyManager.syncToTrackingViewer(viewer, target);
        }
    }

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.player instanceof ServerPlayer serverPlayer) {
            NineCalamitiesVolleyManager.tickServerPlayer(serverPlayer);
        }
    }

    @SubscribeEvent
    public void onServerStopped(ServerStoppedEvent event) {
        trackedProjectiles.clear();
        trackedSecondaryEntities.clear();
        activeSecondaryEntityCount.set(0);
        IFRAME_STATE_BY_VICTIM.clear();
        iframeGeneration++;
        HURT_SOUND_THROTTLE_BY_VICTIM.clear();
        lastRightClick.clear();
        DIRTY_CAST_BONUS_SYNC.clear();
        NineCalamitiesVolleyManager.clearAll();
    }

    @SubscribeEvent
    public void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (!event.getLevel().isClientSide()
                && event.getEntity() instanceof ServerPlayer serverPlayer
                && hasRing(serverPlayer)) {
            lastRightClick.put(serverPlayer.getUUID(),
                    new RightClickSnapshot(serverPlayer.level().getGameTime(), isWand(event.getItemStack())));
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
        // 1. 副魔杖协同施法上下文内生成的法术实体（投射物、法术云、召唤物等）：
        //    过滤掉落物、经验球与其他实体的投射物/非施法者所属实体，避免劫持击杀掉落或反击弹幕。
        NineCalamitiesVolleyManager.SecondaryExecutionContext secCtx =
                NineCalamitiesVolleyManager.getActiveSecondaryContext();
        if (secCtx != null) {
            Entity entity = event.getEntity();
            if (isBelongingSecondarySpawn(entity, secCtx.casterUuid())) {
                tagSecondaryEntity(entity, secCtx.casterUuid(), secCtx.damageScale(), secCtx.castNonce());
                if (entity instanceof Projectile projectile) {
                    trackedProjectiles.put(projectile.getUUID(), true);
                    Player caster = event.getLevel() instanceof net.minecraft.server.level.ServerLevel sl && sl.getServer() != null
                            ? sl.getServer().getPlayerList().getPlayer(secCtx.casterUuid())
                            : event.getLevel().getPlayerByUUID(secCtx.casterUuid());
                    if (caster != null && caster.level() == event.getLevel()) {
                        NineCalamitiesVolleyManager.relocateProjectileToFloatingWand(projectile, caster, secCtx);
                    }
                }
                return;
            }
        }

        // 零佩戴者且无活跃副杖实体时 O(1) 立即短路，避免对全图实体生成执行 9 次 instanceof 与 NBT 探查
        boolean noTrackedWearer = com.luckgoose.goosecurios.util.CurioPresenceIndex.hasTrackedPlayers()
                && !com.luckgoose.goosecurios.util.CurioPresenceIndex.hasAnyTracked(
                        com.luckgoose.goosecurios.util.CurioPresenceIndex.BIT_NINE_CALAMITIES);
        if (noTrackedWearer && activeSecondaryEntityCount.get() <= 0 && trackedSecondaryEntities.isEmpty()) {
            return;
        }

        Entity entity = event.getEntity();
        // 2. 副魔杖召唤物/母实体派生的二次子实体（弹射物与 Goety 非弹射物法术实体）均继承 50% 倍率与无敌帧通道键
        Entity owner = resolveEntityOwner(entity);
        if (owner != null && !(owner instanceof Player)) {
            SecondaryEntityTag ownerTag = resolveSecondaryEntityTag(owner);
            if (ownerTag != null) {
                tagSecondaryEntity(entity, ownerTag.casterUuid(), ownerTag.damageScale(), ownerTag.castNonce());
                if (entity instanceof Projectile projectile) {
                    trackedProjectiles.put(projectile.getUUID(), true);
                }
                return;
            }
        }
        if (entity instanceof Projectile projectile && owner instanceof ServerPlayer player && hasRing(player)) {
            trackedProjectiles.put(projectile.getUUID(), isFiringWeaponWand(player));
        }
    }

    @Nullable
    private static Entity resolveEntityOwner(@Nullable Entity entity) {
        if (entity == null || entity instanceof Player || entity instanceof ItemEntity || entity instanceof ExperienceOrb) {
            return null;
        }
        if (entity instanceof Projectile projectile) {
            return projectile.getOwner();
        }
        if (entity instanceof SpellEntity spellEntity) {
            return spellEntity.getOwner();
        }
        if (entity instanceof AbstractTrap trap) {
            return trap.getOwner();
        }
        if (entity instanceof GroundProjectile groundProj) {
            return groundProj.getOwner();
        }
        if (entity instanceof TangleEntity tangle) {
            return tangle.getOwner();
        }
        if (entity instanceof AbstractBeam beam) {
            return beam.getOwner();
        }
        if (entity instanceof SpellLightningBolt bolt) {
            return bolt.getOwner();
        }
        if (entity instanceof ScatterMine mine) {
            return mine.getOwner();
        }
        if (entity instanceof IOwned owned) {
            return owned.getTrueOwner();
        }
        return null;
    }

    @SubscribeEvent
    public void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide()) {
            Entity entity = event.getEntity();
            if (entity instanceof GooseEntityExt ext) {
                if (ext.goose_curios$getSecondaryEntityTag() != null) {
                    ext.goose_curios$setSecondaryEntityTag(null);
                    activeSecondaryEntityCount.updateAndGet(v -> v > 0 ? v - 1 : 0);
                }
                ext.goose_curios$setVictimIFrameState(null);
            }
            boolean needProj = !trackedProjectiles.isEmpty() && entity instanceof Projectile;
            boolean needSec = !trackedSecondaryEntities.isEmpty();
            boolean needIFrame = !IFRAME_STATE_BY_VICTIM.isEmpty();
            boolean needSound = !HURT_SOUND_THROTTLE_BY_VICTIM.isEmpty();
            if (!needProj && !needSec && !needIFrame && !needSound) {
                return;
            }
            UUID uuid = entity.getUUID();
            if (needProj) {
                trackedProjectiles.remove(uuid);
            }
            if (needSec) {
                trackedSecondaryEntities.remove(uuid);
            }
            if (needIFrame) {
                IFRAME_STATE_BY_VICTIM.remove(uuid);
            }
            if (needSound) {
                HURT_SOUND_THROTTLE_BY_VICTIM.remove(uuid);
            }
        }
    }

    private static boolean isBelongingSecondarySpawn(Entity entity, UUID casterUuid) {
        if (entity == null || entity instanceof Player || entity instanceof ItemEntity || entity instanceof ExperienceOrb) {
            return false;
        }
        if (entity instanceof Projectile projectile) {
            Entity owner = projectile.getOwner();
            if (owner != null && !casterUuid.equals(owner.getUUID())) {
                return false;
            }
        }
        if (entity instanceof IOwned owned) {
            UUID ownerId = owned.getOwnerId();
            if (ownerId != null && !casterUuid.equals(ownerId)) {
                return false;
            }
        }
        return true;
    }

    void tagSecondaryEntity(Entity entity, UUID casterUuid, float damageScale, long castNonce) {
        if (entity == null) {
            return;
        }
        CompoundTag data = entity.getPersistentData();
        data.putFloat(SECONDARY_DAMAGE_SCALE_TAG, damageScale);
        data.putLong(SECONDARY_CAST_NONCE_TAG, castNonce);
        if (casterUuid != null) {
            data.putUUID(SECONDARY_CASTER_UUID_TAG, casterUuid);
        }
        SecondaryEntityTag tag = new SecondaryEntityTag(casterUuid, damageScale, castNonce);
        if (entity instanceof GooseEntityExt ext) {
            if (ext.goose_curios$getSecondaryEntityTag() == null) {
                activeSecondaryEntityCount.incrementAndGet();
            }
            ext.goose_curios$setSecondaryEntityTag(tag);
        } else {
            trackedSecondaryEntities.put(entity.getUUID(), tag);
        }
    }

    @Nullable
    static SecondaryEntityTag peekSecondaryEntityTag(@Nullable Entity entity) {
        if (entity == null || entity instanceof Player) {
            return null;
        }
        if (entity instanceof GooseEntityExt ext) {
            SecondaryEntityTag attached = (SecondaryEntityTag) ext.goose_curios$getSecondaryEntityTag();
            if (attached != null) {
                return attached;
            }
        }
        CompoundTag data = EntityPersistentDataPeek.peek(entity);
        if (data != null && data.contains(SECONDARY_DAMAGE_SCALE_TAG)) {
            float scale = data.getFloat(SECONDARY_DAMAGE_SCALE_TAG);
            long nonce = data.getLong(SECONDARY_CAST_NONCE_TAG);
            UUID caster = data.hasUUID(SECONDARY_CASTER_UUID_TAG) ? data.getUUID(SECONDARY_CASTER_UUID_TAG) : null;
            SecondaryEntityTag tag = new SecondaryEntityTag(caster, scale, nonce);
            if (entity instanceof GooseEntityExt ext) {
                ext.goose_curios$setSecondaryEntityTag(tag);
            }
            return tag;
        }
        return null;
    }

    @Nullable
    SecondaryEntityTag resolveSecondaryEntityTag(@Nullable Entity entity) {
        if (entity == null || entity instanceof Player) {
            return null;
        }
        if (entity instanceof GooseEntityExt ext) {
            SecondaryEntityTag attached = (SecondaryEntityTag) ext.goose_curios$getSecondaryEntityTag();
            if (attached != null) {
                return attached;
            }
        } else if (!trackedSecondaryEntities.isEmpty()) {
            UUID uuid = entity.getUUID();
            if (uuid != null) {
                SecondaryEntityTag cached = trackedSecondaryEntities.get(uuid);
                if (cached != null) {
                    return cached;
                }
            }
        }
        CompoundTag data = EntityPersistentDataPeek.peek(entity);
        if (data != null && data.contains(SECONDARY_DAMAGE_SCALE_TAG)) {
            float scale = data.getFloat(SECONDARY_DAMAGE_SCALE_TAG);
            long nonce = data.getLong(SECONDARY_CAST_NONCE_TAG);
            UUID caster = data.hasUUID(SECONDARY_CASTER_UUID_TAG) ? data.getUUID(SECONDARY_CASTER_UUID_TAG) : null;
            SecondaryEntityTag tag = new SecondaryEntityTag(caster, scale, nonce);
            if (entity instanceof GooseEntityExt ext) {
                if (ext.goose_curios$getSecondaryEntityTag() == null) {
                    activeSecondaryEntityCount.incrementAndGet();
                }
                ext.goose_curios$setSecondaryEntityTag(tag);
            } else {
                UUID uuid = entity.getUUID();
                if (uuid != null) {
                    trackedSecondaryEntities.put(uuid, tag);
                }
            }
            return tag;
        }
        return null;
    }

    @Nullable
    SecondaryEntityTag resolveSecondaryTagFromDamageSource(DamageSource source) {
        if (source == null) {
            return null;
        }
        NineCalamitiesVolleyManager.SecondaryExecutionContext activeCtx =
                NineCalamitiesVolleyManager.getActiveSecondaryContext();
        if (activeCtx != null) {
            return new SecondaryEntityTag(activeCtx.casterUuid(), activeCtx.damageScale(), activeCtx.castNonce());
        }
        Entity direct = source.getDirectEntity();
        SecondaryEntityTag tag = resolveSecondaryEntityTag(direct);
        if (tag != null) {
            return tag;
        }
        if (direct instanceof Projectile proj) {
            tag = resolveSecondaryEntityTag(proj.getOwner());
            if (tag != null) {
                return tag;
            }
        }
        return resolveSecondaryEntityTag(source.getEntity());
    }

    static long cachedWandChannelKey(@Nullable net.minecraft.world.item.Item item) {
        if (item == null) {
            return MAIN_WAND_CHANNEL_KEY;
        }
        Long cached = WAND_CHANNEL_KEY_CACHE.get(item);
        if (cached != null) {
            return cached;
        }
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        long computed = MAIN_WAND_CHANNEL_KEY;
        if (id != null) {
            String str = id.toString();
            if (!str.isEmpty() && !"minecraft:air".equals(str)) {
                computed = NineCalamitiesVolleyManager.stableWandChannelKey(str);
            }
        }
        WAND_CHANNEL_KEY_CACHE.put(item, computed);
        return computed;
    }

    /**
     * 解析本次命中的无敌帧通道键：副魔杖使用其稳定通道键，主手魔杖使用主手魔杖物品 ID 派生键（回退 0L）。
     */
    static long resolveWandChannelKey(Player player, @Nullable SecondaryEntityTag secTag) {
        if (secTag != null) {
            return secTag.castNonce() != 0L ? secTag.castNonce() : 1L;
        }
        ItemStack wandStack = resolveCastWand(player);
        if (isWand(wandStack)) {
            return cachedWandChannelKey(wandStack.getItem());
        }
        return MAIN_WAND_CHANNEL_KEY;
    }

    /**
     * 按魔杖分通道的 10-tick 独立无敌帧隔离：
     * <ul>
     *   <li>仅在目标确实处于原版无敌帧（{@code invulnerableTime > 10}）时介入，绝不干扰原本 {@code invulnerableTime <= 10} 的命中（如腐化光束自带每 tick 清零）；</li>
     *   <li>不同魔杖通道在齐射窗口内互不吞伤：若当前目标无敌帧由本玩家九魔·九厄造成，且本通道近 10 tick 未命中过该目标，则仅清零 {@code invulnerableTime}（绝不注入 {@code BYPASSES_COOLDOWN}，保障 Goety Boss 安全）；</li>
     *   <li>同一魔杖通道 10 tick 内再次命中：不破无敌帧，并校验本通道记录的 {@code lastAmount}，阻止 50% 副魔杖压低原版 {@code lastHurt} 后导致的同杖差额漏伤；</li>
     *   <li>外部无敌帧（岩浆/队友/其他模组）：原样保留，不越权穿透。</li>
     * </ul>
     *
     * @return {@code true} 表示本次命中应由上层 {@code LivingAttackEvent} 取消（同通道 10 tick 内重复低/等额命中）。
     */
    static boolean processPerWandInvulnerability(@Nullable UUID attackerUuid, LivingEntity victim,
                                                 DamageSource source, float amount, long channelKey, long gameTime) {
        if (victim == null || source == null || attackerUuid == null) {
            return false;
        }
        VictimIFrameState victimState;
        int gen = iframeGeneration;
        if (victim instanceof GooseEntityExt ext) {
            VictimIFrameState existing = (VictimIFrameState) ext.goose_curios$getVictimIFrameState();
            if (existing == null || existing.generation != gen) {
                existing = new VictimIFrameState(gen);
                ext.goose_curios$setVictimIFrameState(existing);
            }
            victimState = existing;
        } else {
            UUID victimId = victim.getUUID();
            if (victimId == null) {
                return false;
            }
            if (IFRAME_STATE_BY_VICTIM.size() > 2048 && (gameTime - lastIFrameSweepTick) >= 40L) {
                lastIFrameSweepTick = gameTime;
                IFRAME_STATE_BY_VICTIM.entrySet().removeIf(e -> (gameTime - e.getValue().lastActivityTick) > 80L);
            }
            victimState = IFRAME_STATE_BY_VICTIM.computeIfAbsent(victimId, k -> new VictimIFrameState(gen));
        }
        victimState.lastActivityTick = gameTime;
        AttackerIFrameState attackerState = victimState.getOrCreateAttacker(attackerUuid);

        // 目标当前不处于原版无敌帧（含首击、无敌帧已过期、或腐化光束自带 invulnerableTime=0）：绝不拦截
        if (victim.invulnerableTime <= 10) {
            attackerState.record(channelKey, gameTime, amount);
            attackerState.lastVolleyHitTick = gameTime;
            armHurtSoundThrottle(attackerUuid, victim, source, gameTime);
            return false;
        }

        // 目标当前处于原版无敌帧（invulnerableTime > 10）
        int idx = attackerState.findIndex(channelKey);
        boolean sameChannelInCooldown = idx >= 0
                && gameTime >= attackerState.getLastHitTick(idx)
                && (gameTime - attackerState.getLastHitTick(idx)) < VANILLA_IFRAME_TICKS;
        if (sameChannelInCooldown) {
            // 同一魔杖 10 tick 内再次命中：严格遵守原版 10 tick 无敌帧，并修复被其他低伤副杖覆盖的 lastHurt 下限
            float prevAmount = attackerState.getLastAmount(idx);
            if (amount <= prevAmount) {
                return true;
            }
            if (victim instanceof LivingEntityLastHurtAccessor lastHurtAcc
                    && lastHurtAcc.goose_curios$getLastHurt() < prevAmount) {
                lastHurtAcc.goose_curios$setLastHurt(prevAmount);
            }
            attackerState.setLastAmount(idx, amount);
            return false;
        }

        // 本魔杖通道近 10 tick 未命中过该目标：仅当目标当前无敌帧源自本玩家的九魔·九厄齐射时，放行跨杖独立命中
        boolean iframeOwnedByThisVolley = attackerState.lastVolleyHitTick != Long.MIN_VALUE
                && gameTime >= attackerState.lastVolleyHitTick
                && (gameTime - attackerState.lastVolleyHitTick) < VANILLA_IFRAME_TICKS;
        if (iframeOwnedByThisVolley) {
            victim.invulnerableTime = 0;
            attackerState.record(channelKey, gameTime, amount);
            attackerState.lastVolleyHitTick = gameTime;
            armHurtSoundThrottle(attackerUuid, victim, source, gameTime);
        }
        return false;
    }

    /**
     * 登记本次九魔·九厄命中的受击音效防爆音节流上下文。
     */
    static void armHurtSoundThrottle(@Nullable UUID attackerUuid, LivingEntity victim,
                                     DamageSource source, long gameTime) {
        if (victim == null) {
            return;
        }
        UUID victimId = victim.getUUID();
        if (victimId == null || source == null) {
            return;
        }
        if (HURT_SOUND_THROTTLE_BY_VICTIM.size() > 2048 && (gameTime - lastSoundSweepTick) >= 40L) {
            lastSoundSweepTick = gameTime;
            HURT_SOUND_THROTTLE_BY_VICTIM.entrySet().removeIf(e -> {
                VictimSoundThrottle st = e.getValue();
                return (gameTime - st.armedTick) > 80L && (gameTime - st.lastPlayedTick) > 80L;
            });
        }
        VictimSoundThrottle state = HURT_SOUND_THROTTLE_BY_VICTIM.computeIfAbsent(victimId, k -> new VictimSoundThrottle());
        state.armedTick = gameTime;
        state.armedSourceRef = new java.lang.ref.WeakReference<>(source);
        state.armedAttackerUuid = attackerUuid;
    }

    /**
     * 供 {@code NineCalamitiesHurtSoundThrottleMixin} 在 {@link LivingEntity#playHurtSound(DamageSource)} 入口调用：
     * 同一 tick 或短间隔（{@link #HURT_SOUND_THROTTLE_TICKS}）内由九魔·九厄触发的重复受击音效予以抑制，防止齐射与持续引导爆音。
     */
    public static boolean shouldThrottleHurtSound(@Nullable LivingEntity victim, @Nullable DamageSource source) {
        if (victim == null || source == null || HURT_SOUND_THROTTLE_BY_VICTIM.isEmpty()) {
            return false;
        }
        Level level = victim.level();
        if (level == null || level.isClientSide()) {
            return false;
        }
        UUID victimId = victim.getUUID();
        if (victimId == null) {
            return false;
        }
        VictimSoundThrottle state = HURT_SOUND_THROTTLE_BY_VICTIM.get(victimId);
        if (state == null) {
            return false;
        }
        long gameTime = level.getGameTime();
        if (state.armedTick != gameTime) {
            state.armedSourceRef = null;
            return false;
        }
        DamageSource armed = state.armedSourceRef != null ? state.armedSourceRef.get() : null;
        if (armed == source) {
            state.armedSourceRef = null;
        } else {
            // 兼容同 tick 内重入伤害：仅当确实来自同一施法者的九魔·九厄命中且本 tick 已放过音效时抑制
            if (state.lastPlayedTick != gameTime || state.armedAttackerUuid == null) {
                return false;
            }
            Player attacker = resolveDamagePlayer(source);
            if (attacker == null || !state.armedAttackerUuid.equals(attacker.getUUID())) {
                return false;
            }
        }
        if (state.lastPlayedTick != Long.MIN_VALUE
                && gameTime >= state.lastPlayedTick
                && (gameTime - state.lastPlayedTick) < HURT_SOUND_THROTTLE_TICKS) {
            return true;
        }
        state.lastPlayedTick = gameTime;
        return false;
    }

    static void clearHurtSoundThrottles() {
        HURT_SOUND_THROTTLE_BY_VICTIM.clear();
    }

    static void clearInvulnerabilityStates() {
        IFRAME_STATE_BY_VICTIM.clear();
        iframeGeneration++;
    }

    private boolean isFiringWeaponWand(Player player) {
        if (player.isUsingItem()) {
            return isWand(player.getUseItem());
        }
        RightClickSnapshot snapshot = lastRightClick.get(player.getUUID());
        if (snapshot != null && snapshot.gameTime() == player.level().getGameTime()) {
            return snapshot.wand();
        }
        return isWand(player.getMainHandItem());
    }

    boolean isAllowedAttackWeapon(Player player, DamageSource source) {
        return isAllowedAttackWeapon(player, source, resolveSecondaryTagFromDamageSource(source));
    }

    private boolean isAllowedAttackWeapon(Player player, DamageSource source, @Nullable SecondaryEntityTag preResolvedSecTag) {
        if (preResolvedSecTag != null) {
            return true;
        }
        if (source.getDirectEntity() instanceof Projectile projectile) {
            Boolean tracked = trackedProjectiles.get(projectile.getUUID());
            if (tracked != null) {
                return tracked;
            }
            ItemStack fallback = player.isUsingItem() ? player.getUseItem() : player.getMainHandItem();
            return isWand(fallback);
        }
        return isWand(player.getMainHandItem());
    }

    static void syncActiveCastBonusIfPresent(ServerPlayer player) {
        if (getCastBonusRemainingTicks(player) <= 0L) {
            return;
        }
        List<String> types = readCastBonusTypesRaw(player);
        if (types.isEmpty()) {
            return;
        }
        CompoundTag tag = player.getPersistentData();
        long until = tag.getLong(CAST_BONUS_UNTIL);
        long version = tag.getLong(CAST_BONUS_VERSION);
        syncCastBonusToClient(player, until, types, version);
    }
    
    // ==================== 伤害拦截 ====================
    
    /**
     * 检查是否为 Irons Spells 的伤害
     * 
     * <p>检查两个维度：
     * <ul>
     *   <li>伤害类型的命名空间是否为 irons_spellbooks</li>
     *   <li>直接伤害实体的类型是否来自 irons_spellbooks</li>
     * </ul>
     * 
     * @param source 伤害来源
     * @return 是否为 Irons Spells 的伤害
     */
    private static boolean isIronsSpellsDamage(DamageSource source) {
        if (IronsCompat.isLoaded()) {
            return IronsCompat.isIronsSpellDamage(source);
        }
        // 未加载 Iron's Spells 时走纯注册表回退（供无 Iron's Spells 测试或自定义伤害类型兼容）
        ResourceLocation damageTypeLocation = source.typeHolder() == null ? null
                : source.typeHolder().unwrapKey()
                .map(key -> key.location())
                .orElse(null);

        if (damageTypeLocation != null && "irons_spellbooks".equals(damageTypeLocation.getNamespace())) {
            return true;
        }

        Entity directEntity = source.getDirectEntity();
        if (directEntity != null) {
            ResourceLocation entityType = BuiltInRegistries.ENTITY_TYPE.getKey(directEntity.getType());
            if (entityType != null && "irons_spellbooks".equals(entityType.getNamespace())) {
                return true;
            }
        }

        return false;
    }

    /**
     * 拦截不允许的伤害
     * 
     * <p>伤害拦截规则（按优先级）：
     * <ol>
     *   <li>Irons Spells 伤害 → 始终拦截（防止使用铁魔法绕过限制）</li>
     *   <li>主手持魔杖 → 允许造成伤害</li>
     *   <li>非手持魔杖 → 拦截伤害（防止近战击杀）</li>
     * </ol>
     * 
     * <p>优先级说明：使用HIGH优先级，确保伤害锁定在其他mod的默认优先级处理器
     * 之前生效——必须在伤害实际结算前取消，否则近战/铁魔法的伤害已经应用。
     * 这会阻止后续较低优先级的伤害处理，是有意为之（本饰品限制只能用魔杖战斗）。
     *
     * @param event 生物攻击事件
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onLivingAttack(LivingAttackEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim == null || (victim.level() != null && victim.level().isClientSide())) {
            return;
        }
        if (com.luckgoose.goosecurios.util.CurioPresenceIndex.hasTrackedPlayers()
                && !com.luckgoose.goosecurios.util.CurioPresenceIndex.hasAnyTracked(
                        com.luckgoose.goosecurios.util.CurioPresenceIndex.BIT_NINE_CALAMITIES)) {
            return;
        }
        Player player = resolveDamagePlayer(event.getSource());
        if (player == null || victim == player || !hasRing(player)) {
            return;
        }

        // 如果是 Irons Spells 的伤害，直接拦截
        if (isIronsSpellsDamage(event.getSource())) {
            showDamageLockMessage(player);
            event.setCanceled(true);
            // 成就：背誓者
            GooseAdvancements.trigger(player, GooseAdvancements.NINE_OATHBREAKER);
            return;
        }

        // 检查攻击武器（弹射物按生成时记录的发射武器，近战/非弹射物按主手，副魔杖生成实体自动放行）
        if (isAllowedAttackWeapon(player, event.getSource())) {
            return;
        }

        // 非魔杖攻击，拦截伤害并提示玩家
        showDamageLockMessage(player);
        event.setCanceled(true);
        // 成就：背誓者
        GooseAdvancements.trigger(player, GooseAdvancements.NINE_OATHBREAKER);
    }

    /** 仅在攻击未被其他模组（护盾、格挡、无敌阶段等）取消且目标可受该伤害时，于 LOWEST 阶段执行按魔杖分通道的 10-tick 无敌帧隔离与受击音效节流。 */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onLivingAttackBypassInvul(LivingAttackEvent event) {
        LivingEntity victim = event.getEntity();
        DamageSource source = event.getSource();
        if (victim == null || source == null || event.getAmount() <= 0.0F
                || (victim.level() != null && victim.level().isClientSide())) {
            return;
        }
        if (com.luckgoose.goosecurios.util.CurioPresenceIndex.hasTrackedPlayers()
                && !com.luckgoose.goosecurios.util.CurioPresenceIndex.hasAnyTracked(
                        com.luckgoose.goosecurios.util.CurioPresenceIndex.BIT_NINE_CALAMITIES)) {
            return;
        }
        Player player = resolveDamagePlayer(source);
        if (player == null || player.level().isClientSide() || victim == player || !hasRing(player)) {
            return;
        }
        SecondaryEntityTag secTag = resolveSecondaryTagFromDamageSource(source);
        if (isIronsSpellsDamage(source) || !isAllowedAttackWeapon(player, source, secTag)) {
            return;
        }
        if (victim.isDeadOrDying() || victim.isInvulnerableTo(source)
                || (source.is(DamageTypeTags.IS_FIRE) && victim.hasEffect(MobEffects.FIRE_RESISTANCE))) {
            return;
        }
        long channelKey = resolveWandChannelKey(player, secTag);
        if (processPerWandInvulnerability(player.getUUID(), victim, source, event.getAmount(),
                channelKey, player.level().getGameTime())) {
            event.setCanceled(true);
        }
    }

    /**
     * 应用伤害加成与主副魔杖倍率：
     * <ul>
     *   <li>原效果保留叠加：基础加成（魔杖共鸣）+ 施法加成（施法共振）</li>
     *   <li>主手魔杖乘以 {@code primary_damage_multiplier}（默认 100%）</li>
     *   <li>悬浮副魔杖（含同步直伤、延迟实体、召唤物）乘以 {@code secondary_damage_multiplier}（默认 50%）</li>
     * </ul>
     * 
     * @param event 生物伤害事件
     */
    @SubscribeEvent
    public void onLivingDamage(LivingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim == null || (victim.level() != null && victim.level().isClientSide())) {
            return;
        }
        boolean noTrackedWearer = com.luckgoose.goosecurios.util.CurioPresenceIndex.hasTrackedPlayers()
                && !com.luckgoose.goosecurios.util.CurioPresenceIndex.hasAnyTracked(
                        com.luckgoose.goosecurios.util.CurioPresenceIndex.BIT_NINE_CALAMITIES);
        if (noTrackedWearer && activeSecondaryEntityCount.get() <= 0 && trackedSecondaryEntities.isEmpty()) {
            return;
        }
        SecondaryEntityTag secTag = resolveSecondaryTagFromDamageSource(event.getSource());
        Player player = resolveDamagePlayer(event.getSource());

        // 副魔杖召唤物造成的伤害（source.getEntity() 为召唤物而非玩家）：仍需应用 50% 副魔杖伤害倍率
        if (player == null) {
            if (secTag != null && secTag.damageScale() >= 0.0F && Math.abs(secTag.damageScale() - 1.0F) > 1.0E-4F) {
                event.setAmount(event.getAmount() * secTag.damageScale());
            }
            return;
        }
        if (victim == player) {
            return;
        }
        if (!isAllowedAttackWeapon(player, event.getSource(), secTag) || !hasRing(player)) {
            if (secTag != null && secTag.damageScale() >= 0.0F && Math.abs(secTag.damageScale() - 1.0F) > 1.0E-4F) {
                event.setAmount(event.getAmount() * secTag.damageScale());
            }
            return;
        }

        NineCalamitiesConfig.Params params = paramsFor(player);
        int wandCount = getWandTypeCount(player, params);

        // 成就：九杖（魔杖共鸣达到配置上限）
        checkNineWands(player, wandCount, params);

        // 单次计算总加成：基础加成 + 施法加成（保留叠加）
        double baseBonus = getBaseBonusForCount(wandCount, params);
        double castBonus = 0.0D;
        if (getCastBonusRemainingTicks(player) > 0L) {
            int castLayers = countCastBonusTypesRaw(player);
            castBonus = getSingleCastLayerBonus(params) * castLayers;
        }
        double bonus = baseBonus + castBonus;
        double wandMultiplier = secTag != null ? secTag.damageScale() : params.primaryDamageMultiplier();
        double finalFactor = (1.0D + Math.max(0.0D, bonus)) * Math.max(0.0D, wandMultiplier);
        if (Math.abs(finalFactor - 1.0D) > 1.0E-6D) {
            event.setAmount((float) (event.getAmount() * finalFactor));
        }
    }

    // ==================== 施法事件处理 ====================
    
    /**
     * 处理瞬发施法事件（施法完成时触发）
     * 
     * @param event 施法事件
     */
    public void handleCastMagic(CastMagicEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        processSpellCast(player, event.getSpell(), resolveCastWand(player), true);
    }
    
    /**
     * 处理持续施法事件（仅蓄力引导类法术在完成前摇后触发，避免 1-tick 点按空刷层数）
     * 
     * <p>使用节流机制避免频繁同步
     * 
     * @param event 持续施法事件
     */
    public void handleCastingMagic(CastingMagicEvent event) {
        ISpell spell = event.getSpell();
        if (!(spell instanceof IChargingSpell charging)) {
            return;
        }
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide()) {
            return;
        }
        if (!hasRing(player)) {
            return;
        }
        ItemStack useItem = event.getUseItem();
        if (!isWand(useItem)) {
            return;
        }
        int requiredCastUp = NineCalamitiesVolleyManager.resolveChargingCastUp(
                player, useItem, charging.castUp(player, useItem));
        if (event.castingTime() < requiredCastUp) {
            return;
        }
        processSpellCast(player, spell, useItem, false);
    }

    static ItemStack resolveCastWand(Player player) {
        if (player.isUsingItem() && isWand(player.getUseItem())) {
            return player.getUseItem();
        }
        ItemStack mainHand = player.getMainHandItem();
        if (isWand(mainHand)) {
            return mainHand;
        }
        return player.getOffhandItem();
    }
    
    /**
     * 处理Goety施法：只有魔杖流派与法术流派一致时刷新加成
     * 
     * <p>核心逻辑：
     * <ol>
     *   <li>检查玩家是否装备戒指且使用魔杖施法</li>
     *   <li>获取匹配的流派（魔杖流派 = 法术流派）</li>
     *   <li>刷新施法加成持续时间</li>
     *   <li>添加新的流派层数（去重）</li>
     *   <li>按需同步到客户端（瞬发/完成施法强制同步，持续施法节流同步）</li>
     * </ol>
     * 
     * @param player 施法玩家
     * @param spell 法术
     * @param stack 实际施法魔杖
     * @param forceSync 是否强制同步（瞬发/完成施法为 true，持续引导为 false）
     */
    private void processSpellCast(Player player, ISpell spell, ItemStack stack, boolean forceSync) {
        if (player == null || player.level().isClientSide() || !hasRing(player)) {
            return;
        }

        if (!isWand(stack) || spell == null) {
            return;
        }

        SpellType matchedSpellType = getMatchingSpellType(stack, spell);
        if (matchedSpellType == null) {
            return;
        }

        long gameTime = player.level().getGameTime();
        long previousUntil = player.getPersistentData().getLong(CAST_BONUS_UNTIL);
        List<String> types = getCastBonusTypes(player);
        boolean typesChanged = addCastBonusTypeIfAbsent(player, types, matchedSpellType);

        NineCalamitiesConfig.Params params = NineCalamitiesConfig.Params.fromConfig();
        long until = gameTime + params.castBonusDurationTicks();
        player.getPersistentData().putLong(CAST_BONUS_UNTIL, until);
        // 成就：施法共振达到 3 层（流派变化时检查，避免持续施法每 tick 触发）
        if (typesChanged) {
            if (types.size() >= 3) {
                GooseAdvancements.trigger(player, GooseAdvancements.NINE_RESONANCE);
            }
            checkNineWands(player, getWandTypeCount(player, params), params);
        }
        if (!(forceSync || typesChanged || previousUntil <= gameTime || gameTime % 10L == 0L)) {
            return;
        }

        long version = nextCastBonusVersion(player);
        syncCastBonusToClient(player, until, types, version);
    }

    /**
     * 联合齐射中副魔杖施法时同步叠加「施法共振」，延迟至本波齐射结束统一发一次同步包。
     */
    static void recordSpellCastFromVolley(ServerPlayer player, ISpell spell, ItemStack wandStack, boolean forceSync) {
        if (player == null || spell == null || !isWand(wandStack) || !hasRing(player)) {
            return;
        }
        SpellType matchedSpellType = getMatchingSpellType(wandStack, spell);
        if (matchedSpellType == null) {
            return;
        }
        long gameTime = player.level().getGameTime();
        NineCalamitiesConfig.Params params = NineCalamitiesConfig.Params.fromConfig();
        List<String> types = getCastBonusTypes(player);
        boolean typesChanged = addCastBonusTypeIfAbsent(player, types, matchedSpellType);
        long until = gameTime + params.castBonusDurationTicks();
        player.getPersistentData().putLong(CAST_BONUS_UNTIL, until);
        if (typesChanged) {
            if (types.size() >= 3) {
                GooseAdvancements.trigger(player, GooseAdvancements.NINE_RESONANCE);
            }
            checkNineWands(player, getWandTypeCount(player, params), params);
        }
        if (forceSync || typesChanged || gameTime % 10L == 0L) {
            DIRTY_CAST_BONUS_SYNC.add(player.getUUID());
        }
    }

    static void flushCastBonusSyncIfDirty(ServerPlayer player) {
        if (player == null || !DIRTY_CAST_BONUS_SYNC.remove(player.getUUID())) {
            return;
        }
        List<String> currentTypes = getCastBonusTypes(player);
        long until = player.getPersistentData().getLong(CAST_BONUS_UNTIL);
        long version = nextCastBonusVersion(player);
        syncCastBonusToClient(player, until, currentTypes, version);
    }

    // ==================== 成就 ====================

    /** 快捷栏魔杖种类数达到配置上限时触发成就 */
    private static void checkNineWands(Player player, int wandCount, NineCalamitiesConfig.Params params) {
        if (player.level().isClientSide()) {
            return;
        }
        int max = params.maxWands();
        if (max > 0 && wandCount >= max) {
            GooseAdvancements.trigger(player, GooseAdvancements.NINE_NINE_WANDS);
        }
    }

    // ==================== 配置快照 ====================

    /** 根据玩家所在端返回对应配置快照：客户端读取服务端同步快照，服务端读取本地缓存快照。 */
    public static NineCalamitiesConfig.Params paramsFor(@Nullable Player player) {
        if (player != null && player.level() != null && player.level().isClientSide()) {
            return NineCalamitiesConfig.getClientParams();
        }
        return NineCalamitiesConfig.Params.fromConfig();
    }

    // ==================== 加成计算 ====================
    
    /**
     * 检查玩家是否装备九魔九厄戒指
     * 
     * @param player 玩家
     * @return 是否装备戒指
     */
    private static boolean hasRing(Player player) {
        return hasNineCalamitiesRing(player);
    }

    /**
     * 公开API：检查玩家是否装备九魔九厄戒指
     * 
     * @param player 玩家
     * @return 是否装备戒指
     */
    public static boolean hasNineCalamitiesRing(Player player) {
        if (player == null) {
            return false;
        }
        if (player instanceof ServerPlayer serverPlayer && (serverPlayer.level() == null || !serverPlayer.level().isClientSide())) {
            Boolean cached = CurioPresenceIndex.getCachedServerPlayerBit(serverPlayer.getUUID(), CurioPresenceIndex.BIT_NINE_CALAMITIES);
            if (cached != null) {
                return cached;
            }
            if (serverPlayer.connection != null) {
                return CurioPresenceIndex.isServerPlayerEquipped(serverPlayer, CurioPresenceIndex.BIT_NINE_CALAMITIES);
            }
        }
        return top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(player)
                .map(handler -> handler.findFirstCurio(ModItems.NINE_DEMONS_NINE_CALAMITIES.get()).isPresent())
                .orElse(false);
    }

    /**
     * 公开API：检查物品是否为Goety魔杖
     * 
     * @param stack 物品堆
     * @return 是否为魔杖
     */
    public static boolean isGoetyWand(ItemStack stack) {
        return isWand(stack);
    }

    /**
     * 检查物品是否为魔杖
     * 
     * @param stack 物品堆
     * @return 是否为魔杖
     */
    private static boolean isWand(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getItem() instanceof IWand;
    }

    /**
     * 统计快捷栏内不同魔杖的种类数量
     * 
     * <p>用作基础加成的层数计算依据，上限由配置控制
     * 
     * @param player 玩家
     * @return 不同魔杖种类数量
     */
    public static int getWandTypeCount(Player player) {
        return getWandTypeCount(player, paramsFor(player));
    }

    public static int getWandTypeCount(Player player, NineCalamitiesConfig.Params params) {
        int max = params.maxWands();
        if (max <= 0 || player == null || player.getInventory() == null) {
            return 0;
        }
        // 使用固定长度栈上引用数组去重（至多 9 格），消除每次伤害触发时的 HashSet + 注册表查找分配
        net.minecraft.world.item.Item[] seen = new net.minecraft.world.item.Item[Math.min(max, 9)];
        int count = 0;
        var items = player.getInventory().items;
        for (int i = 0; i < 9 && count < max; i++) {
            ItemStack stack = items.get(i);
            if (!isWand(stack)) {
                continue;
            }
            net.minecraft.world.item.Item item = stack.getItem();
            boolean dup = false;
            for (int j = 0; j < count; j++) {
                if (seen[j] == item) {
                    dup = true;
                    break;
                }
            }
            if (!dup) {
                seen[count++] = item;
            }
        }
        return count;
    }

    /**
     * 获取基础伤害加成
     * 
     * <p>基础加成 = Σ(第i个魔杖加成)，其中每个魔杖加成会递减
     * 
     * @param player 玩家
     * @return 基础加成百分比（例如0.2表示20%）
     */
    public static double getBaseBonus(Player player) {
        NineCalamitiesConfig.Params params = paramsFor(player);
        int count = getWandTypeCount(player, params);
        return getBaseBonusForCount(count, params);
    }

    /**
     * 根据魔杖数量计算基础加成
     * 
     * <p>使用递减公式：第i个魔杖加成 = max(首个加成 - 递减 × i, 最小加成)
     * 
     * @param count 魔杖数量
     * @return 基础加成百分比
     */
    public static double getBaseBonusForCount(int count) {
        return getBaseBonusForCount(count, NineCalamitiesConfig.Params.fromConfig());
    }

    public static double getBaseBonusForCount(int count, NineCalamitiesConfig.Params params) {
        double first = params.firstWandBonusPercent() / 100.0D;
        double decay = params.bonusDecayPerWandPercent() / 100.0D;
        double min = params.minWandBonusPercent() / 100.0D;
        double total = 0.0D;
        
        for (int i = 0; i < count; i++) {
            total += Math.max(first - decay * i, min);
        }
        return total;
    }

    /**
     * 获取施法加成
     * 
     * <p>施法加成 = 单层加成（默认 5%）× 施法层数
     * <p>施法层数 = 已施放的不同流派数量
     * 
     * @param player 玩家
     * @return 施法加成百分比
     */
    public static double getCastBonus(Player player) {
        if (getCastBonusRemainingTicks(player) <= 0L) {
            return 0.0D;
        }
        NineCalamitiesConfig.Params params = paramsFor(player);
        return getSingleCastLayerBonus(params) * readCastBonusTypesRaw(player).size();
    }

    /**
     * 获取单层施法加成
     * 
     * <p>单层加成 = 单层施法共振百分比（不再乘以快捷栏魔杖数）
     * 
     * @param player 玩家
     * @return 单层施法加成百分比
     */
    public static double getSingleCastLayerBonus(Player player) {
        return getSingleCastLayerBonus(paramsFor(player));
    }

    public static double getSingleCastLayerBonus(NineCalamitiesConfig.Params params) {
        return params.castBonusPerLayerPercent() / 100.0D;
    }

    public static double getSingleCastLayerBonusForCount(int wandCount, NineCalamitiesConfig.Params params) {
        return getSingleCastLayerBonus(params);
    }

    /**
     * 获取当前激活的施法共振流派列表（只读副本，供 HUD 按流派色渲染叠层宝石）。
     */
    public static List<String> getActiveCastBonusTypes(Player player) {
        if (player == null) {
            return List.of();
        }
        return readCastBonusTypesRaw(player);
    }

    /**
     * 获取施法加成层数
     * 
     * <p>层数 = 已施放的不同流派数量（最多等于魔杖种类数）
     * 
     * @param player 玩家
     * @return 施法加成层数
     */
    public static int getCastBonusLayerCount(Player player) {
        if (getCastBonusRemainingTicks(player) <= 0L) {
            return 0;
        }
        return readCastBonusTypesRaw(player).size();
    }

    /** 调用方已确认剩余时间 > 0 时直接读取激活层数，避免重复检查并修改 NBT。 */
    public static int getActiveCastBonusLayerCount(Player player) {
        return readCastBonusTypesRaw(player).size();
    }

    /**
     * 获取施法加成剩余时间
     * 
     * <p>如果已过期则自动清理NBT数据
     * 
     * @param player 玩家
     * @return 剩余游戏刻数
     */
    public static long getCastBonusRemainingTicks(Player player) {
        long remainingTicks = player.getPersistentData().getLong(CAST_BONUS_UNTIL) - player.level().getGameTime();
        if (remainingTicks <= 0L) {
            clearCastBonus(player);
            return 0L;
        }
        return remainingTicks;
    }

    /**
     * 获取总加成：基础加成 + 施法加成
     * 
     * @param player 玩家
     * @return 总加成百分比
     */
    public static double getTotalBonus(Player player) {
        NineCalamitiesConfig.Params params = paramsFor(player);
        int wandCount = getWandTypeCount(player, params);
        double base = getBaseBonusForCount(wandCount, params);
        if (getCastBonusRemainingTicks(player) <= 0L) {
            return base;
        }
        return base + getSingleCastLayerBonus(params) * readCastBonusTypesRaw(player).size();
    }

    // ==================== 匹配逻辑 ====================
    
    @Nullable
    private static SpellType getMatchingSpellType(ItemStack wandStack, ISpell spell) {
        SpellType castSpellType = spell.getSpellType();
        if (castSpellType == null || !(wandStack.getItem() instanceof IWand wand)) {
            return null;
        }
        SpellType wandSpellType = wand.getSpellType();
        return (wandSpellType != null && wandSpellType == castSpellType) ? castSpellType : null;
    }

    // ==================== 伤害来源解析 ====================
    
    /**
     * 解析伤害归属的施法玩家（补齐 Goety {@link NoKnockBackDamageSource} 与非 {@link Projectile} 法术实体，
     * 同时排除召唤物本体伤害）。
     */
    @Nullable
    static Player resolveDamagePlayer(@Nullable DamageSource source) {
        if (source == null || source.is(GOETY_SUMMON_DAMAGE_TYPE)) {
            return null;
        }
        Entity direct = source.getDirectEntity();
        if (direct instanceof LivingEntity && !(direct instanceof Player)) {
            return null;
        }
        if (source.getEntity() instanceof Player player) {
            return player;
        }
        if (source.getEntity() instanceof Projectile projectile && projectile.getOwner() instanceof Player player) {
            return player;
        }
        if (direct instanceof Player player) {
            return player;
        }
        if (source instanceof NoKnockBackDamageSource noKb && noKb.getOwner() instanceof Player player) {
            return player;
        }
        if (direct instanceof Projectile projectile && projectile.getOwner() instanceof Player player) {
            return player;
        }
        if (direct instanceof SpellEntity spellEntity && spellEntity.getOwner() instanceof Player player) {
            return player;
        }
        if (direct instanceof AbstractTrap trap && trap.getOwner() instanceof Player player) {
            return player;
        }
        if (direct instanceof GroundProjectile groundProj && groundProj.getOwner() instanceof Player player) {
            return player;
        }
        if (direct instanceof TangleEntity tangle && tangle.getOwner() instanceof Player player) {
            return player;
        }
        if (direct instanceof AbstractBeam beam && beam.getOwner() instanceof Player player) {
            return player;
        }
        if (direct instanceof SpellLightningBolt bolt && bolt.getOwner() instanceof Player player) {
            return player;
        }
        if (direct instanceof ScatterMine mine && mine.getOwner() instanceof Player player) {
            return player;
        }
        return null;
    }

    // ==================== 消息提示 ====================
    
    private static void showDamageLockMessage(Player player) {
        long gameTime = player.level().getGameTime();
        if (player.getPersistentData().getLong(DAMAGE_LOCK_MESSAGE_COOLDOWN) > gameTime) {
            return;
        }
        
        player.getPersistentData().putLong(DAMAGE_LOCK_MESSAGE_COOLDOWN, 
                gameTime + DAMAGE_LOCK_MESSAGE_COOLDOWN_TICKS);
        
        if (player instanceof ServerPlayer serverPlayer && com.luckgoose.goosecurios.network.PlayerNetworkGuard.isRealClientPlayer(serverPlayer)) {
            Component message = Component.translatable("message.goose_curios.nine_calamities.need_wand")
                    .withStyle(ChatFormatting.RED);
            com.luckgoose.goosecurios.network.PlayerNetworkGuard.sendToPlayer(serverPlayer,
                    new ShortStatusMessagePacket(message, DAMAGE_LOCK_MESSAGE_DURATION_TICKS));
        }
    }

    // ==================== 施法加成数据管理 ====================
    
    private static boolean addCastBonusTypeIfAbsent(Player player, List<String> types, SpellType spellType) {
        String key = getSpellTypeKey(spellType);
        if (types.contains(key)) {
            return false;
        }
        types.add(key);
        setCastBonusTypes(player, types);
        return true;
    }

    private static String getSpellTypeKey(SpellType spellType) {
        return spellType.name().toLowerCase(java.util.Locale.ROOT);
    }

    private static List<String> getCastBonusTypes(Player player) {
        if (getCastBonusRemainingTicks(player) <= 0L) {
            return new ArrayList<>();
        }
        return readCastBonusTypesRaw(player);
    }

    private static int countCastBonusTypesRaw(Player player) {
        CompoundTag tag = com.luckgoose.goosecurios.util.EntityPersistentDataPeek.peek(player);
        if (tag == null || !tag.contains(CAST_BONUS_TYPES, Tag.TAG_LIST)) {
            return 0;
        }
        ListTag stored = tag.getList(CAST_BONUS_TYPES, Tag.TAG_STRING);
        int len = stored.size();
        if (len == 0) {
            return 0;
        }
        int count = 0;
        for (int i = 0; i < len; i++) {
            String value = stored.getString(i);
            if (value.isBlank()) {
                continue;
            }
            boolean dup = false;
            for (int j = 0; j < i; j++) {
                if (value.equals(stored.getString(j))) {
                    dup = true;
                    break;
                }
            }
            if (!dup) {
                count++;
            }
        }
        return count;
    }

    private static List<String> readCastBonusTypesRaw(Player player) {
        List<String> result = new ArrayList<>();
        CompoundTag tag = com.luckgoose.goosecurios.util.EntityPersistentDataPeek.peek(player);
        
        if (tag == null || !tag.contains(CAST_BONUS_TYPES, Tag.TAG_LIST)) {
            return result;
        }
        
        ListTag stored = tag.getList(CAST_BONUS_TYPES, Tag.TAG_STRING);
        for (int i = 0; i < stored.size(); i++) {
            String value = stored.getString(i);
            if (!value.isBlank() && !result.contains(value)) {
                result.add(value);
            }
        }
        return result;
    }

    private static void setCastBonusTypes(Player player, List<String> types) {
        ListTag tag = new ListTag();
        for (String type : types) {
            tag.add(StringTag.valueOf(type));
        }
        player.getPersistentData().put(CAST_BONUS_TYPES, tag);
    }

    /**
     * 清理施法加成相关的NBT数据
     */
    private static void clearCastBonus(Player player) {
        CompoundTag tag = player.getPersistentData();
        if (tag.contains(CAST_BONUS_UNTIL) || tag.contains(CAST_BONUS_TYPES)) {
            tag.remove(CAST_BONUS_UNTIL);
            tag.remove(CAST_BONUS_TYPES);
        }
        // Keep the connection's ordering watermark after the effect expires.
    }

    private static long nextCastBonusVersion(Player player) {
        long version = player.getPersistentData().getLong(CAST_BONUS_VERSION) + 1L;
        player.getPersistentData().putLong(CAST_BONUS_VERSION, version);
        return version;
    }

    /**
     * 同步施法加成到客户端
     */
    public static void syncCastBonus(Player player, long until, List<String> types, long version) {
        if (player.getPersistentData().getLong(CAST_BONUS_VERSION) > version) {
            return;
        }
        if (until <= player.level().getGameTime() || types.isEmpty()) {
            clearCastBonus(player);
            player.getPersistentData().putLong(CAST_BONUS_VERSION, version);
            return;
        }
        player.getPersistentData().putLong(CAST_BONUS_VERSION, version);
        player.getPersistentData().putLong(CAST_BONUS_UNTIL, until);
        setCastBonusTypes(player, types);
    }

    static boolean shouldSyncCastBonus(long gameTime, long previousUntil, List<String> previousTypes, List<String> currentTypes, boolean forceSync) {
        return forceSync || !previousTypes.equals(currentTypes) || previousUntil <= gameTime || gameTime % 10L == 0L;
    }

    private static void syncCastBonusToClient(Player player, long until, List<String> types, long version) {
        if (player instanceof ServerPlayer serverPlayer) {
            com.luckgoose.goosecurios.network.PlayerNetworkGuard.sendToPlayer(serverPlayer,
                    new NineCalamitiesCastBonusSyncPacket(until, types, version));
        }
    }
}
