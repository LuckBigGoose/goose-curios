package com.luckgoose.goosecurios.compat.receiver;

import com.luckgoose.goosecurios.network.ModNetwork;
import com.luckgoose.goosecurios.network.ReceiverSyncPacket;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 枪巫的机匣主 Forge 事件协调器（《勇者之章Ⅲ》深度适配）：
 * <ul>
 *   <li>封禁佩戴期间手动右键挥动魔杖施法</li>
 *   <li>为全部衍生实体与延迟子实体（冰块、深渊激光门、闪电链）挂载【枪伤融咒】、【蚀魔弹痕】易伤与无敌帧穿透</li>
 *   <li>执行【杖铳契约】非枪械非诡厄直伤惩罚、【炸膛融毁】破绽减伤，以及击杀主动泄热</li>
 * </ul>
 */
public class GunWitchsReceiverEventHandler {

    public static final String TAG_SPELL_REAL_OWNER = "goose_curios_receiver_real_owner";
    public static final String TAG_SPELL_DAMAGE_MULT = "goose_curios_receiver_dmg_mult";
    public static final String TAG_SPELL_FLAT_BONUS = "goose_curios_receiver_flat_bonus";
    public static final String TAG_SPELL_ARMOR_PEN = "goose_curios_receiver_armor_pen";
    public static final String TAG_SPELL_BYPASS_IFRAMES = "goose_curios_receiver_bypass_iframes";

    private record ActiveSpellContext(
            UUID realPlayerUuid,
            float multiplier,
            float flatBonusDamage,
            float armorPenetration,
            boolean bypassIFrames,
            @Nullable UUID homingTargetUuid
    ) {
    }

    private static final ThreadLocal<ActiveSpellContext> ACTIVE_SPELL_CTX = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> INTERNAL_BONUS_DAMAGE = ThreadLocal.withInitial(() -> false);
    private static final Map<UUID, ReceiverSyncPacket> LAST_SENT_SYNC = new ConcurrentHashMap<>();
    private static final Map<UUID, Boolean> EQUIPPED_CACHE = new ConcurrentHashMap<>();

    public static void pushSpellExecutionContext(UUID realPlayerUuid,
                                                 float multiplier,
                                                 float flatBonusDamage,
                                                 float armorPenetration,
                                                 boolean bypassIFrames,
                                                 @Nullable UUID homingTargetUuid) {
        ACTIVE_SPELL_CTX.set(new ActiveSpellContext(
                realPlayerUuid,
                multiplier,
                Math.max(0.0F, flatBonusDamage),
                Math.max(0.0F, armorPenetration),
                bypassIFrames,
                homingTargetUuid
        ));
    }

    public static void popSpellExecutionContext() {
        ACTIVE_SPELL_CTX.remove();
    }

    /**
     * 供跨饰品流派判定（如 Playbook）识别：当前伤害是否属于枪巫的机匣自动派生/链式触发的法术或附伤
     */
    public static boolean isChainSpellDamage(@Nullable DamageSource source) {
        if (INTERNAL_BONUS_DAMAGE.get() || ACTIVE_SPELL_CTX.get() != null) {
            return true;
        }
        return source != null && resolveSpellContext(source) != null;
    }

    public static void dealInternalBonusDamage(LivingEntity victim, DamageSource source, float amount) {
        if (victim == null || !victim.isAlive() || amount <= 0.01F) {
            return;
        }
        INTERNAL_BONUS_DAMAGE.set(true);
        try {
            victim.invulnerableTime = 0;
            victim.hurt(source, amount);
        } finally {
            INTERNAL_BONUS_DAMAGE.set(false);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        Player player = event.getEntity();
        if (player == null || !ReceiverHooks.isReceiverEquipped(player)) {
            return;
        }
        if (!GunWitchsReceiverState.Params.fromConfig().blockDirectWandCast()) {
            return;
        }
        ItemStack stack = event.getItemStack();
        if (GoetyReceiverBridge.isWandOrFocusItem(stack)) {
            if (!player.level().isClientSide()) {
                player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.35F, 1.55F);
            }
            event.setCancellationResult(InteractionResult.FAIL);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        if (player == null || !ReceiverHooks.isReceiverEquipped(player)) {
            return;
        }
        if (!GunWitchsReceiverState.Params.fromConfig().blockDirectWandCast()) {
            return;
        }
        if (GoetyReceiverBridge.isWandOrFocusItem(event.getItemStack())) {
            event.setUseItem(net.minecraftforge.eventbus.api.Event.Result.DENY);
        }
    }

    @SubscribeEvent
    public void onEntityJoinLevel(EntityJoinLevelEvent event) {
        TaczReceiverBridge.onEntityJoinLevel(event);

        if (event.getLevel().isClientSide()) {
            return;
        }
        Entity entity = event.getEntity();
        ActiveSpellContext ctx = ACTIVE_SPELL_CTX.get();
        if (ctx != null && !(entity instanceof Player)) {
            CompoundTag data = entity.getPersistentData();
            data.putUUID(TAG_SPELL_REAL_OWNER, ctx.realPlayerUuid());
            data.putFloat(TAG_SPELL_DAMAGE_MULT, ctx.multiplier());
            if (ctx.flatBonusDamage() > 0.001F) {
                data.putFloat(TAG_SPELL_FLAT_BONUS, ctx.flatBonusDamage());
            }
            if (ctx.armorPenetration() > 0.001F) {
                data.putFloat(TAG_SPELL_ARMOR_PEN, ctx.armorPenetration());
            }
            if (ctx.bypassIFrames()) {
                data.putBoolean(TAG_SPELL_BYPASS_IFRAMES, true);
            }
            if (entity instanceof Projectile proj && !entity.getClass().getSimpleName().contains("Beam")) {
                GoetyReceiverBridge.registerHomingSpellProjectile(proj, ctx.homingTargetUuid(), event.getLevel().getGameTime());
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onLivingAttack(LivingAttackEvent event) {
        if (INTERNAL_BONUS_DAMAGE.get()) {
            return;
        }
        LivingEntity victim = event.getEntity();
        if (victim == null || victim.level().isClientSide()) {
            return;
        }
        ActiveSpellContext ctx = resolveSpellContext(event.getSource());
        if (ctx == null) {
            return;
        }
        if (ctx.realPlayerUuid().equals(victim.getUUID())) {
            event.setCanceled(true);
            return;
        }
        if (victim instanceof OwnableEntity ownable && ctx.realPlayerUuid().equals(ownable.getOwnerUUID())) {
            event.setCanceled(true);
            return;
        }
        if (ctx.bypassIFrames() && victim.invulnerableTime > 10) {
            victim.invulnerableTime = 0;
        }
    }

    @SubscribeEvent(priority = EventPriority.NORMAL)
    public void onLivingHurt(LivingHurtEvent event) {
        if (INTERNAL_BONUS_DAMAGE.get()) {
            return;
        }
        LivingEntity victim = event.getEntity();
        if (event.isCanceled() || event.getAmount() <= 0.0F || victim == null || victim.level().isClientSide()) {
            return;
        }

        DamageSource source = event.getSource();
        GunWitchsReceiverState.Params params = GunWitchsReceiverState.Params.fromConfig();
        float amount = event.getAmount();

        // 1. 检查攻击者是否佩戴机匣：应用【炸膛融毁】破绽减伤 与 【杖铳契约】非枪械非诡厄直伤惩罚
        if (source.getEntity() instanceof ServerPlayer attacker && ReceiverHooks.isReceiverEquipped(attacker)) {
            GunWitchsReceiverState.PlayerInstance st = GunWitchsReceiverState.getIfPresent(attacker.getUUID());
            if (st != null && st.isMeltdownLocked()) {
                amount *= 0.60F;
            }
            ActiveSpellContext spellCtx = resolveSpellContext(source);
            if (spellCtx == null && !TaczReceiverBridge.isTaczGunDamage(source) && !isGoetyOrMagicSpellSource(source)) {
                double pen = Math.max(0.0D, params.nonGunDirectDamagePenalty());
                if (pen > 0.001D) {
                    amount *= (float) Math.max(0.05D, 1.0D - pen);
                }
            }
        }

        // 2. 结算机匣触发的诡厄（含附属/子实体）法术伤害增幅、【枪伤融咒】、【蚀魔弹痕】易伤与贴脸破甲
        ActiveSpellContext ctx = resolveSpellContext(source);
        if (ctx != null) {
            if (ctx.multiplier() > 0.0F && Math.abs(ctx.multiplier() - 1.0F) > 1.0E-3F) {
                amount *= ctx.multiplier();
            }
            if (ctx.flatBonusDamage() > 0.001F) {
                amount += ctx.flatBonusDamage();
            }

            int marks = GunWitchsReceiverState.getRiflingMarkStacks(victim.getUUID(), victim.level().getGameTime());
            if (marks > 0) {
                amount *= (float) (1.0D + marks * Math.max(0.0D, params.rapidMarkVulnPerStack()));
            }

            if (ctx.armorPenetration() > 0.001F) {
                if (!source.is(DamageTypeTags.BYPASSES_ARMOR)) {
                    float armor = (float) victim.getArmorValue();
                    float toughness = (float) victim.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
                    amount = GunWitchsReceiverState.applyArmorPenetrationToPreArmorDamage(
                            amount, armor, toughness, ctx.armorPenetration());
                } else {
                    // 若该聚晶本身已无视护甲，贴脸额外转化为 +22% 纯粹近战压制增伤
                    amount *= 1.22F;
                }
            }
        }

        event.setAmount(amount);
    }

    @SubscribeEvent
    public void onLivingDeath(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        if (dead == null || dead.level().isClientSide() || dead instanceof Player) {
            return;
        }
        UUID killerUuid = null;
        if (event.getSource().getEntity() instanceof ServerPlayer sp) {
            killerUuid = sp.getUUID();
        } else {
            ActiveSpellContext ctx = resolveSpellContext(event.getSource());
            if (ctx != null) {
                killerUuid = ctx.realPlayerUuid();
            }
        }
        if (killerUuid == null) {
            return;
        }
        GunWitchsReceiverState.PlayerInstance st = GunWitchsReceiverState.getIfPresent(killerUuid);
        if (st != null && st.breechHeat() > 0.0D) {
            // 击杀精英/Boss（血量 >= 100）瞬间泄去 28% 膛温，普通怪泄去 10% 膛温！
            double vent = dead.getMaxHealth() >= 100.0F ? 28.0D : 10.0D;
            st.ventHeat(vent);
        }
    }

    @Nullable
    private static ActiveSpellContext resolveSpellContext(DamageSource source) {
        if (TaczReceiverBridge.isTaczGunDamage(source)) {
            return null;
        }
        ActiveSpellContext ctx = ACTIVE_SPELL_CTX.get();
        if (ctx != null) {
            return ctx;
        }
        ActiveSpellContext fromDirect = readContextFromEntity(source.getDirectEntity());
        if (fromDirect != null) {
            return fromDirect;
        }
        ActiveSpellContext fromCauser = readContextFromEntity(source.getEntity());
        if (fromCauser != null) {
            return fromCauser;
        }
        // 兜底覆盖延迟生成的二级子实体（如深渊轰炸门射出的子激光、闪电链）：利用玩家的短时融咒窗口
        if (source.getEntity() instanceof ServerPlayer sp
                && isGoetyOrMagicSpellSource(source)
                && ReceiverHooks.isReceiverEquipped(sp)) {
            GunWitchsReceiverState.PlayerInstance st = GunWitchsReceiverState.getIfPresent(sp.getUUID());
            if (st != null && st.hasActiveInfusionWindow()) {
                return new ActiveSpellContext(
                        sp.getUUID(),
                        st.windowMultiplier(),
                        st.windowFlatBonus(),
                        st.windowArmorPen(),
                        true,
                        null
                );
            }
        }
        return null;
    }

    private static boolean isGoetyOrMagicSpellSource(DamageSource source) {
        if (source.is(DamageTypeTags.IS_PROJECTILE) && source.getDirectEntity() instanceof AbstractArrow) {
            return false;
        }
        String msg = source.getMsgId().toLowerCase(Locale.ROOT);
        if (msg.equals("player") || msg.equals("mob") || msg.equals("sting") || msg.contains("thorns")) {
            return false;
        }
        ResourceLocation typeId = source.typeHolder().unwrapKey().map(net.minecraft.resources.ResourceKey::location).orElse(null);
        if (typeId != null) {
            String ns = typeId.getNamespace();
            if (ns.contains("goety") || ns.equals("cataclysm")) {
                return true;
            }
        }
        Entity direct = source.getDirectEntity();
        if (direct != null) {
            String pkg = direct.getClass().getName().toLowerCase(Locale.ROOT);
            if (pkg.contains("goety")) {
                return true;
            }
        }
        return source.is(DamageTypeTags.WITCH_RESISTANT_TO)
                || msg.contains("magic")
                || msg.contains("shock")
                || msg.contains("frost")
                || msg.contains("spell");
    }

    @Nullable
    private static ActiveSpellContext readContextFromEntity(@Nullable Entity entity) {
        if (entity == null) {
            return null;
        }
        CompoundTag data = entity.getPersistentData();
        if (!data.hasUUID(TAG_SPELL_REAL_OWNER)) {
            return null;
        }
        UUID owner = data.getUUID(TAG_SPELL_REAL_OWNER);
        float mult = data.contains(TAG_SPELL_DAMAGE_MULT) ? data.getFloat(TAG_SPELL_DAMAGE_MULT) : 1.0F;
        float flat = data.contains(TAG_SPELL_FLAT_BONUS) ? data.getFloat(TAG_SPELL_FLAT_BONUS) : 0.0F;
        float pen = data.contains(TAG_SPELL_ARMOR_PEN) ? data.getFloat(TAG_SPELL_ARMOR_PEN) : 0.0F;
        boolean bypass = data.getBoolean(TAG_SPELL_BYPASS_IFRAMES);
        return new ActiveSpellContext(owner, mult, flat, pen, bypass, null);
    }

    @SubscribeEvent
    public void onServerLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel serverLevel)) {
            return;
        }
        GoetyReceiverBridge.tickServerLevel(serverLevel);
    }

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END
                || !(event.player instanceof ServerPlayer player)
                || !(player.level() instanceof ServerLevel level)) {
            return;
        }
        UUID uuid = player.getUUID();
        boolean equipped = ReceiverHooks.isReceiverEquipped(player);
        Boolean prevEquipped = EQUIPPED_CACHE.put(uuid, equipped);
        boolean refresh = GunWitchsReceiverState.consumeEquipmentRefresh(uuid);

        if (!equipped) {
            if (Boolean.TRUE.equals(prevEquipped) || refresh) {
                GunWitchsReceiverState.PlayerInstance st = GunWitchsReceiverState.getIfPresent(uuid);
                if (st != null) {
                    st.reset();
                }
                TaczReceiverBridge.clearPlayer(uuid);
                LAST_SENT_SYNC.remove(uuid);
                ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), ReceiverSyncPacket.empty());
            }
            return;
        }

        GunWitchsReceiverState.Params params = GunWitchsReceiverState.Params.fromConfig();
        GunWitchsReceiverState.PlayerInstance state = GunWitchsReceiverState.getOrCreate(uuid);
        state.tickTimers(params);

        TaczReceiverBridge.HudSnapshot snap = TaczReceiverBridge.tickPlayerReceiver(level, player, state, params);
        float qHeat = Math.round(state.breechHeatRatio() * 40.0F) / 40.0F;
        ReceiverSyncPacket packet = new ReceiverSyncPacket(
                true,
                snap.gunCategoryOrdinal(),
                snap.validOffhandFocus(),
                snap.matchingStaff(),
                snap.primaryRatio(),
                snap.activeOrReady(),
                snap.secondaryStacks(),
                qHeat,
                state.isInRedline(params),
                state.isGunBeamChannelActive(),
                snap.spellColorRgb(),
                state.meltdownRemainingTicks(),
                Math.max(1, params.meltdownLockTicks())
        );

        ReceiverSyncPacket last = LAST_SENT_SYNC.get(uuid);
        if (refresh || !packet.equals(last)) {
            LAST_SENT_SYNC.put(uuid, packet);
            ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
        }
    }

    public static void syncNow(ServerPlayer player) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        UUID uuid = player.getUUID();
        GunWitchsReceiverState.Params params = GunWitchsReceiverState.Params.fromConfig();
        GunWitchsReceiverState.PlayerInstance state = GunWitchsReceiverState.getOrCreate(uuid);
        TaczReceiverBridge.HudSnapshot snap = TaczReceiverBridge.tickPlayerReceiver(level, player, state, params);
        float qHeat = Math.round(state.breechHeatRatio() * 40.0F) / 40.0F;
        ReceiverSyncPacket packet = new ReceiverSyncPacket(
                ReceiverHooks.isReceiverEquipped(player),
                snap.gunCategoryOrdinal(),
                snap.validOffhandFocus(),
                snap.matchingStaff(),
                snap.primaryRatio(),
                snap.activeOrReady(),
                snap.secondaryStacks(),
                qHeat,
                state.isInRedline(params),
                state.isGunBeamChannelActive(),
                snap.spellColorRgb(),
                state.meltdownRemainingTicks(),
                Math.max(1, params.meltdownLockTicks())
        );
        LAST_SENT_SYNC.put(uuid, packet);
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }

    @SubscribeEvent
    public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        Player player = event.getEntity();
        if (player != null) {
            UUID id = player.getUUID();
            EQUIPPED_CACHE.remove(id);
            LAST_SENT_SYNC.remove(id);
            TaczReceiverBridge.clearPlayer(id);
            GunWitchsReceiverState.remove(id);
        }
    }
}
