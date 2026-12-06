package com.luckgoose.goosecurios.event;

import com.Polarice3.Goety.api.magic.IChargingSpell;
import com.Polarice3.Goety.api.magic.ISpell;
import com.Polarice3.Goety.api.magic.SpellType;
import com.Polarice3.Goety.common.events.spell.CastMagicEvent;
import com.Polarice3.Goety.common.events.spell.CastingMagicEvent;
import com.Polarice3.Goety.common.items.magic.DarkWand;
import com.luckgoose.goosecurios.advancement.GooseAdvancements;
import com.luckgoose.goosecurios.config.NineCalamitiesConfig;
import com.luckgoose.goosecurios.init.ModItems;
import com.luckgoose.goosecurios.network.CurioConfigSyncPacket;
import com.luckgoose.goosecurios.network.ModNetwork;
import com.luckgoose.goosecurios.network.NineCalamitiesCastBonusSyncPacket;
import com.luckgoose.goosecurios.network.ShortStatusMessagePacket;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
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
 * 基础加成 = 魔杖流派数 × 单流派基础加成
 * 施法加成 = 魔杖流派数 × 单流派加成 × 施法层数
 * 施法层数 = 已施放的不同流派数量（最多等于魔杖流派数）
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

    /** 仅追踪佩戴者生成的弹射物发射时是否为魔杖（内存态，离开世界/停服即清理）。 */
    private final Map<UUID, Boolean> trackedProjectiles = new ConcurrentHashMap<>();

    /** 记录佩戴者当 tick 右键使用的物品是否为魔杖，用于识别副手弩/瞬发法术等非蓄力弹射物。 */
    private final Map<UUID, RightClickSnapshot> lastRightClick = new ConcurrentHashMap<>();

    private record RightClickSnapshot(long gameTime, boolean wand) {
    }

    // ==================== 玩家同步与弹射物追踪 ====================

    @SubscribeEvent
    public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer && serverPlayer.connection != null) {
            CurioConfigSyncPacket.sendTo(serverPlayer);
            syncActiveCastBonusIfPresent(serverPlayer);
        }
    }

    @SubscribeEvent
    public void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer && serverPlayer.connection != null) {
            CurioConfigSyncPacket.sendTo(serverPlayer);
            syncActiveCastBonusIfPresent(serverPlayer);
        }
    }

    @SubscribeEvent
    public void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer && serverPlayer.connection != null) {
            CurioConfigSyncPacket.sendTo(serverPlayer);
            syncActiveCastBonusIfPresent(serverPlayer);
        }
    }

    @SubscribeEvent
    public void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        lastRightClick.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public void onServerStopped(ServerStoppedEvent event) {
        trackedProjectiles.clear();
        lastRightClick.clear();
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
        if (!event.getEntity().level().isClientSide()) {
            lastRightClick.remove(event.getEntity().getUUID());
        }
    }

    @SubscribeEvent
    public void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || event.loadedFromDisk()) {
            return;
        }
        if (event.getEntity() instanceof Projectile projectile
                && projectile.getOwner() instanceof ServerPlayer player
                && hasRing(player)) {
            trackedProjectiles.put(projectile.getUUID(), isFiringWeaponWand(player));
        }
    }

    @SubscribeEvent
    public void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof Projectile) {
            trackedProjectiles.remove(event.getEntity().getUUID());
        }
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
        // 检查伤害类型的注册名是否来自 irons_spellbooks
        ResourceLocation damageTypeLocation = source.typeHolder() == null ? null
                : source.typeHolder().unwrapKey()
                .map(key -> key.location())
                .orElse(null);
        
        if (damageTypeLocation != null && "irons_spellbooks".equals(damageTypeLocation.getNamespace())) {
            return true;
        }
        
        // 检查直接伤害实体是否来自 irons_spellbooks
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
        Player player = resolveDamagePlayer(event.getSource());
        if (player == null || event.getEntity() == player || !hasRing(player)) {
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

        // 检查攻击武器（弹射物按生成时记录的发射武器，近战/非弹射物按主手）
        if (isAllowedAttackWeapon(player, event.getSource())) {
            return;
        }

        // 非魔杖攻击，拦截伤害并提示玩家
        showDamageLockMessage(player);
        event.setCanceled(true);
        // 成就：背誓者
        GooseAdvancements.trigger(player, GooseAdvancements.NINE_OATHBREAKER);
    }

    /**
     * 应用伤害加成：基础加成 + 施法加成
     * 
     * <p>只有魔杖（或魔杖发出的弹射物）且装备戒指时才应用加成
     * 
     * @param event 生物伤害事件
     */
    @SubscribeEvent
    public void onLivingDamage(LivingDamageEvent event) {
        Player player = resolveDamagePlayer(event.getSource());
        if (player == null || event.getEntity() == player) {
            return;
        }
        if (!isAllowedAttackWeapon(player, event.getSource()) || !hasRing(player)) {
            return;
        }

        NineCalamitiesConfig.Params params = paramsFor(player);
        int wandCount = getWandTypeCount(player, params);

        // 成就：九杖（魔杖共鸣达到配置上限）
        checkNineWands(player, wandCount, params);

        // 单次计算总加成：基础加成 + 施法加成
        double baseBonus = getBaseBonusForCount(wandCount, params);
        double castBonus = 0.0D;
        if (getCastBonusRemainingTicks(player) > 0L) {
            int castLayers = readCastBonusTypesRaw(player).size();
            castBonus = getSingleCastLayerBonusForCount(wandCount, params) * castLayers;
        }
        double bonus = baseBonus + castBonus;
        if (bonus > 0.0D) {
            event.setAmount((float) (event.getAmount() * (1.0D + bonus)));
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
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        ItemStack useItem = event.getUseItem();
        if (!isWand(useItem)) {
            return;
        }
        if (event.castingTime() < charging.castUp(player, useItem)) {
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

        List<String> previousTypes = getCastBonusTypes(player);
        long previousUntil = player.getPersistentData().getLong(CAST_BONUS_UNTIL);
        List<SpellType> matchedSpellTypes = getMatchingSpellTypes(stack, spell);
        if (matchedSpellTypes.isEmpty()) {
            return;
        }

        long gameTime = player.level().getGameTime();
        NineCalamitiesConfig.Params params = NineCalamitiesConfig.Params.fromConfig();
        
        for (SpellType spellType : matchedSpellTypes) {
            addCastBonusType(player, spellType);
        }
        
        long until = gameTime + params.castBonusDurationTicks();
        player.getPersistentData().putLong(CAST_BONUS_UNTIL, until);
        List<String> currentTypes = getCastBonusTypes(player);
        // 成就：施法共振达到 3 层（流派变化时检查，避免持续施法每 tick 触发）
        if (!previousTypes.equals(currentTypes)) {
            if (currentTypes.size() >= 3) {
                GooseAdvancements.trigger(player, GooseAdvancements.NINE_RESONANCE);
            }
            checkNineWands(player, getWandTypeCount(player, params), params);
        }
        if (!shouldSyncCastBonus(gameTime, previousUntil, previousTypes, currentTypes, forceSync)) {
            return;
        }
        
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
        return stack != null && !stack.isEmpty() && stack.getItem() instanceof DarkWand;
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
        Set<ResourceLocation> ids = new HashSet<>();
        int count = 0;
        int max = params.maxWands();
        
        for (int i = 0; i < 9 && count < max; i++) {
            ItemStack stack = player.getInventory().items.get(i);
            if (!isWand(stack)) {
                continue;
            }
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
            if (ids.add(id)) {
                count++;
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
     * <p>施法加成 = 单层加成 × 施法层数
     * <p>单层加成 = 魔杖种类数 × 单流派施法加成百分比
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
        int wandCount = getWandTypeCount(player, params);
        return getSingleCastLayerBonusForCount(wandCount, params) * readCastBonusTypesRaw(player).size();
    }

    /**
     * 获取单层施法加成
     * 
     * <p>单层加成 = 魔杖种类数 × 单流派施法加成百分比
     * 
     * @param player 玩家
     * @return 单层施法加成百分比
     */
    public static double getSingleCastLayerBonus(Player player) {
        NineCalamitiesConfig.Params params = paramsFor(player);
        return getSingleCastLayerBonusForCount(getWandTypeCount(player, params), params);
    }

    public static double getSingleCastLayerBonusForCount(int wandCount, NineCalamitiesConfig.Params params) {
        return wandCount * params.castBonusPerWandPercent() / 100.0D;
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
        return base + getSingleCastLayerBonusForCount(wandCount, params) * readCastBonusTypesRaw(player).size();
    }

    // ==================== 匹配逻辑 ====================
    
    /**
     * 获取匹配的法术类型（魔杖流派与施法流派必须一致）
     */
    private static List<SpellType> getMatchingSpellTypes(ItemStack wandStack, ISpell spell) {
        List<SpellType> matchedSpellTypes = new ArrayList<>();
        SpellType castSpellType = spell.getSpellType();
        if (castSpellType == null) {
            return matchedSpellTypes;
        }
        
        // 获取魔杖本身的流派（不是聚晶的流派）
        if (!(wandStack.getItem() instanceof DarkWand darkWand)) {
            return matchedSpellTypes;
        }
        
        // 检查魔杖的流派类型
        SpellType wandSpellType = darkWand.getSpellType();
        
        // 只有当魔杖流派与施法流派一致时才匹配
        if (wandSpellType != null && wandSpellType == castSpellType) {
            matchedSpellTypes.add(castSpellType);
        }
        
        return matchedSpellTypes;
    }

    // ==================== 伤害来源解析 ====================
    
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

    // ==================== 消息提示 ====================
    
    private static void showDamageLockMessage(Player player) {
        long gameTime = player.level().getGameTime();
        if (player.getPersistentData().getLong(DAMAGE_LOCK_MESSAGE_COOLDOWN) > gameTime) {
            return;
        }
        
        player.getPersistentData().putLong(DAMAGE_LOCK_MESSAGE_COOLDOWN, 
                gameTime + DAMAGE_LOCK_MESSAGE_COOLDOWN_TICKS);
        
        if (player instanceof ServerPlayer serverPlayer
                && serverPlayer.connection != null
                && serverPlayer.connection.connection != null) {
            Component message = Component.translatable("message.goose_curios.nine_calamities.need_wand")
                    .withStyle(ChatFormatting.RED);
            ModNetwork.CHANNEL.sendTo(
                    new ShortStatusMessagePacket(message, DAMAGE_LOCK_MESSAGE_DURATION_TICKS),
                    serverPlayer.connection.connection,
                    net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT
            );
        }
    }

    // ==================== 施法加成数据管理 ====================
    
    private static void addCastBonusType(Player player, SpellType spellType) {
        List<String> types = getCastBonusTypes(player);
        String key = getSpellTypeKey(spellType);
        // 防止同一流派多次叠加：只添加一次
        if (!types.contains(key)) {
            types.add(key);
        }
        setCastBonusTypes(player, types);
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

    private static List<String> readCastBonusTypesRaw(Player player) {
        List<String> result = new ArrayList<>();
        CompoundTag tag = player.getPersistentData();
        
        if (!tag.contains(CAST_BONUS_TYPES, Tag.TAG_LIST)) {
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
        if (player instanceof ServerPlayer serverPlayer
                && serverPlayer.connection != null
                && serverPlayer.connection.connection != null) {
            ModNetwork.CHANNEL.sendTo(
                    new NineCalamitiesCastBonusSyncPacket(until, types, version),
                    serverPlayer.connection.connection,
                    net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT
            );
        }
    }
}
