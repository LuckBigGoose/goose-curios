package com.luckgoose.goosecurios.compat.receiver;

import com.luckgoose.goosecurios.compat.receiver.GunWitchsReceiverState.BreechCastOutcome;
import com.luckgoose.goosecurios.compat.receiver.GunWitchsReceiverState.PlayerInstance;
import com.luckgoose.goosecurios.compat.receiver.GunWitchsReceiverState.ReceiverGunCategory;
import com.luckgoose.goosecurios.network.ModNetwork;
import com.luckgoose.goosecurios.network.ReceiverFxPacket;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.event.common.EntityHurtByGunEvent;
import com.tacz.guns.api.event.common.GunShootEvent;
import com.tacz.guns.api.event.server.AmmoHitBlockEvent;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.entity.shooter.ShooterDataHolder;
import com.tacz.guns.resource.pojo.data.gun.Bolt;
import com.tacz.guns.resource.pojo.data.gun.BulletData;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * TACZ 枪械联动桥接层（《勇者之章Ⅲ》完全体）：
 * <ul>
 *   <li>全枪种魔导曳光染色（tacz:tracer_override）、狙击开镜破甲爆头增幅与颅裂双咏泄热</li>
 *   <li>步枪/机枪全弹流派异常、蚀魔弹痕易伤与异源冲击正面击穿勇3适应词条</li>
 *   <li>霰弹枪 2-tick 完整弹丸收束、3 发水平扇面魔弹齐射与贴脸碎甲霸体护盾</li>
 *   <li>手枪/左轮 100% 适配创造弹夹：切枪快拔死眼（必爆头+零热重咒）与双响回环魔弹反哺</li>
 *   <li>重武器/爆炸枪：落点湮灭奇点强聚群怪，抵消原版爆炸击飞</li>
 * </ul>
 */
public final class TaczReceiverBridge {

    public static final String TAG_RECEIVER_SHOT_ID = "goose_curios_receiver_shot_id";

    public record HudSnapshot(
            int gunCategoryOrdinal,
            boolean validOffhandFocus,
            boolean matchingStaff,
            float primaryRatio,
            boolean activeOrReady,
            int secondaryStacks,
            int spellColorRgb
    ) {
        public static final HudSnapshot NONE = new HudSnapshot(-1, false, false, 0.0F, false, 0, 0x62E6D8);
    }

    /**
     * 狙击枪与重武器射击上下文（保留穿透弹链状态，使勇3 +8 穿透弹命中后续敌人时也能触发免热电弧回响！）
     */
    private static final class PendingHeavyShot {
        final UUID shooterUuid;
        final long shotId;
        final long createdGameTime;
        final ReceiverGunCategory category;
        final float sniperAdsRatio;
        final double nominalBulletDamage;
        final GoetyReceiverBridge.ResolvedOffhandFocus focus;
        int hitCount;
        boolean blockTriggered;

        PendingHeavyShot(UUID shooterUuid,
                         long shotId,
                         long createdGameTime,
                         ReceiverGunCategory category,
                         float sniperAdsRatio,
                         double nominalBulletDamage,
                         GoetyReceiverBridge.ResolvedOffhandFocus focus) {
            this.shooterUuid = shooterUuid;
            this.shotId = shotId;
            this.createdGameTime = createdGameTime;
            this.category = category;
            this.sniperAdsRatio = sniperAdsRatio;
            this.nominalBulletDamage = nominalBulletDamage;
            this.focus = focus;
        }
    }

    /**
     * 霰弹枪 2-tick 完整收束聚合器（解决中距离不同弹丸飞行跨帧导致提前丢弹丸的 BUG！）
     */
    private static final class PendingShotgunCluster {
        final UUID shooterUuid;
        final long shotId;
        final long createdGameTime;
        final int maxPelletCount;
        final GoetyReceiverBridge.ResolvedOffhandFocus focus;
        int hitPelletCount;
        double totalPelletDamage;
        long firstHitGameTime = -1L;
        @Nullable
        UUID primaryTargetUuid;
        Vec3 impactSum = Vec3.ZERO;

        PendingShotgunCluster(UUID shooterUuid,
                              long shotId,
                              long createdGameTime,
                              int maxPelletCount,
                              GoetyReceiverBridge.ResolvedOffhandFocus focus) {
            this.shooterUuid = shooterUuid;
            this.shotId = shotId;
            this.createdGameTime = createdGameTime;
            this.maxPelletCount = Math.max(1, maxPelletCount);
            this.focus = focus;
        }
    }

    private static final Map<String, PendingHeavyShot> PENDING_HEAVY_SHOTS = new ConcurrentHashMap<>();
    private static final Map<String, PendingShotgunCluster> PENDING_SHOTGUN_CLUSTERS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> ACTIVE_SHOT_ID_BY_PLAYER = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> ACTIVE_SHOT_TICK_BY_PLAYER = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> ACTIVE_TRACER_RGB_BY_PLAYER = new ConcurrentHashMap<>();
    private static final Map<UUID, Float> ACTIVE_TRACER_SIZE_BY_PLAYER = new ConcurrentHashMap<>();

    private TaczReceiverBridge() {
    }

    public static boolean isLoaded() {
        ModList list = ModList.get();
        return list != null && list.isLoaded("tacz");
    }

    public static boolean isTaczGunDamage(DamageSource source) {
        if (!isLoaded() || source == null) {
            return false;
        }
        if (source.getDirectEntity() instanceof EntityKineticBullet) {
            return true;
        }
        ResourceLocation id = source.typeHolder().unwrapKey().map(net.minecraft.resources.ResourceKey::location).orElse(null);
        return (id != null && id.getNamespace().equals("tacz"))
                || source.getMsgId().toLowerCase(Locale.ROOT).contains("tacz");
    }

    public static void registerIfLoaded() {
        if (!isLoaded()) {
            return;
        }
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGH, false, GunShootEvent.class, TaczReceiverBridge::onGunShoot);
        // LOW 优先级：排在《赛博精神病》爆头改写之后执行，完美联动伪造爆头！
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOW, false, EntityHurtByGunEvent.Pre.class, TaczReceiverBridge::onEntityHurtByGunPre);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, EntityHurtByGunEvent.Post.class, TaczReceiverBridge::onEntityHurtByGunPost);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, AmmoHitBlockEvent.class, TaczReceiverBridge::onAmmoHitBlock);
    }

    public static ReceiverGunCategory classifyHeldGun(IGun gun, ItemStack gunStack) {
        return classifyByGunIdAndMode(gun.getGunId(gunStack), gun.getFireMode(gunStack));
    }

    public static ReceiverGunCategory classifyByGunIdAndMode(@Nullable ResourceLocation gunId,
                                                             @Nullable FireMode fireMode) {
        FireMode mode = fireMode != null ? fireMode : FireMode.SEMI;
        boolean autoOrBurst = mode == FireMode.AUTO || mode == FireMode.BURST;
        if (gunId == null) {
            return autoOrBurst ? ReceiverGunCategory.RIFLE : ReceiverGunCategory.PISTOL;
        }
        return TimelessAPI.getCommonGunIndex(gunId)
                .map(idx -> {
                    String typeStr = idx.getType();
                    GunData gd = idx.getGunData();
                    BulletData bd = gd.getBulletData();
                    int pellets = bd != null ? bd.getBulletAmount() : 1;
                    boolean explosive = bd != null && bd.getExplosionData() != null && bd.getExplosionData().isExplode();
                    int rpm = gd.getRoundsPerMinute(mode);
                    return ReceiverGunCategory.classify(typeStr, pellets, explosive, autoOrBurst, rpm);
                })
                .orElse(autoOrBurst ? ReceiverGunCategory.RIFLE : ReceiverGunCategory.PISTOL);
    }

    public static int getBulletPelletCount(IGun gun, ItemStack gunStack) {
        ResourceLocation gunId = gun.getGunId(gunStack);
        return TimelessAPI.getCommonGunIndex(gunId)
                .map(idx -> {
                    BulletData bd = idx.getGunData().getBulletData();
                    return bd != null ? Math.max(1, bd.getBulletAmount()) : 1;
                })
                .orElse(6);
    }

    public static double getNominalBulletDamage(IGun gun, ItemStack gunStack) {
        ResourceLocation gunId = gun.getGunId(gunStack);
        return TimelessAPI.getCommonGunIndex(gunId)
                .map(idx -> {
                    BulletData bd = idx.getGunData().getBulletData();
                    return bd != null ? Math.max(0.0D, (double) bd.getDamageAmount()) : 12.0D;
                })
                .orElse(12.0D);
    }

    public static void instantClearBoltAndChamber(ServerPlayer player, IGun gun, ItemStack gunStack) {
        ResourceLocation gunId = gun.getGunId(gunStack);
        Bolt bolt = TimelessAPI.getCommonGunIndex(gunId)
                .map(idx -> idx.getGunData().getBolt())
                .orElse(Bolt.OPEN_BOLT);

        if (bolt != Bolt.OPEN_BOLT && !gun.hasBulletInBarrel(gunStack)) {
            gun.setBulletInBarrel(gunStack, true);
        }
        try {
            ShooterDataHolder dh = IGunOperator.fromLivingEntity(player).getDataHolder();
            if (dh != null) {
                dh.isBolting = false;
                dh.boltTimestamp = -1L;
            }
        } catch (Throwable ignored) {
        }
    }

    private static String shotKey(UUID playerUuid, long shotId) {
        return playerUuid + ":" + shotId;
    }

    /**
     * 结算【越冷增压 · 膛温系统】：按聚晶读条+原版冷却累加膛温，红温扣最大生命值百分比与倍化灵魂，满温触发炸膛融毁！
     */
    @Nullable
    public static BreechCastOutcome trySettleBreechForCast(ServerLevel level,
                                                           ServerPlayer player,
                                                           PlayerInstance state,
                                                           GoetyReceiverBridge.ResolvedOffhandFocus focus,
                                                           boolean zeroHeatFreeCast,
                                                           GunWitchsReceiverState.Params params) {
        boolean hasSouls = GoetyReceiverBridge.hasEnoughSoulEnergy(player, Math.max(4, focus.rawSoulCost()));
        BreechCastOutcome out = state.evaluateAndAdvanceBreechCast(
                focus.rawSoulCost(),
                focus.rawCastDuration(),
                focus.rawSpellCooldown(),
                focus.matchingSchoolStaff(),
                zeroHeatFreeCast,
                player.isCreative(),
                hasSouls,
                params
        );

        if (out.triggeredMeltdown()) {
            triggerBreechMeltdown(level, player, out.maxHpRatioToBurn());
            GunWitchsReceiverEventHandler.syncNow(player);
            return null;
        }
        if (!out.canCast()) {
            return null;
        }

        if (out.soulsToDeduct() > 0) {
            GoetyReceiverBridge.deductSoulEnergy(player, out.soulsToDeduct());
        }
        if (out.maxHpRatioToBurn() > 0.001F && !player.isCreative()) {
            float burnAmount = Math.max(1.0F, player.getMaxHealth() * out.maxHpRatioToBurn());
            player.setHealth(Math.max(1.0F, player.getHealth() - burnAmount));
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 0.75F, 0.80F);
            ModNetwork.CHANNEL.send(
                    PacketDistributor.PLAYER.with(() -> player),
                    new ReceiverFxPacket(ReceiverFxPacket.Kind.OVERDRAW_PULSE,
                            player.getX(), player.getY() + 1.0D, player.getZ(), 0xE62828, 1.0F)
            );
        }
        return out;
    }

    private static void triggerBreechMeltdown(ServerLevel level, ServerPlayer player, float maxHpBurnRatio) {
        if (!player.isCreative()) {
            player.setAbsorptionAmount(player.getAbsorptionAmount() * 0.35F);
            float burn = Math.max(2.0F, player.getMaxHealth() * maxHpBurnRatio);
            player.setHealth(Math.max(1.0F, player.getHealth() - burn));
        }

        Vec3 muzzle = player.getEyePosition().add(player.getLookAngle().scale(0.65D));
        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, muzzle.x, muzzle.y, muzzle.z,
                26, 0.22D, 0.22D, 0.22D, 0.09D);
        level.sendParticles(ParticleTypes.LAVA, muzzle.x, muzzle.y, muzzle.z,
                14, 0.18D, 0.18D, 0.18D, 0.05D);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, muzzle.x, muzzle.y, muzzle.z,
                16, 0.20D, 0.20D, 0.20D, 0.05D);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.75F, 1.35F);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ITEM_BREAK, SoundSource.PLAYERS, 0.90F, 0.70F);

        Vec3 backward = player.getLookAngle().normalize().scale(-1.05D);
        player.setDeltaMovement(backward.x, Math.max(0.35D, backward.y * 0.45D + 0.32D), backward.z);
        player.hurtMarked = true;

        ModNetwork.CHANNEL.send(
                PacketDistributor.NEAR.with(() -> new PacketDistributor.TargetPoint(
                        muzzle.x, muzzle.y, muzzle.z, 48.0D, level.dimension())),
                new ReceiverFxPacket(ReceiverFxPacket.Kind.BACKFIRE_JAM, muzzle.x, muzzle.y, muzzle.z, 0xFF3B2E, 2.2F)
        );
    }

    /**
     * 每服务端 tick 驱动狙击开镜充能、霰弹 2-tick 窗口聚能爆发、手枪切枪检测与 HUD 快照
     */
    public static HudSnapshot tickPlayerReceiver(ServerLevel level,
                                                 ServerPlayer player,
                                                 PlayerInstance state,
                                                 GunWitchsReceiverState.Params params) {
        if (!isLoaded()) {
            return HudSnapshot.NONE;
        }

        flushReadyShotgunClusters(level, player, state, params);

        ItemStack mainHand = player.getMainHandItem();
        if (!(mainHand.getItem() instanceof IGun gun)) {
            state.tickSniperAds(false, false, params.sniperMaxAdsTicks());
            state.onWeaponChecked("", ReceiverGunCategory.PISTOL, params);
            return HudSnapshot.NONE;
        }

        ResourceLocation gunId = gun.getGunId(mainHand);
        ReceiverGunCategory category = classifyHeldGun(gun, mainHand);
        String gunKey = (gunId != null ? gunId.toString() : "unknown") + "#" + player.getInventory().selected;
        state.onWeaponChecked(gunKey, category, params);

        GoetyReceiverBridge.ResolvedOffhandFocus offhand = GoetyReceiverBridge.resolveStrictOffhand(player, params);
        IGunOperator op = IGunOperator.fromLivingEntity(player);

        if (category == ReceiverGunCategory.SNIPER && offhand != null) {
            boolean justFull = state.tickSniperAds(true, op.getSynIsAiming(), params.sniperMaxAdsTicks());
            if (justFull) {
                level.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.55F, 1.55F);
            }
        } else {
            state.tickSniperAds(false, false, params.sniperMaxAdsTicks());
        }

        if (player.server.getTickCount() % 200 == 0) {
            long now = level.getGameTime();
            PENDING_HEAVY_SHOTS.entrySet().removeIf(e -> now - e.getValue().createdGameTime > 200L);
            PENDING_SHOTGUN_CLUSTERS.entrySet().removeIf(e -> now - e.getValue().createdGameTime > 60L);
        }

        if (offhand == null) {
            return new HudSnapshot(category.ordinal(), false, false, 0.0F, false, 0, 0x62E6D8);
        }

        float ratio;
        boolean ready;
        int stacks = 0;
        switch (category) {
            case SNIPER -> {
                ratio = state.sniperAdsRatio();
                ready = ratio >= 0.99F;
            }
            case RIFLE, SMG_MG -> {
                int cap = category == ReceiverGunCategory.RIFLE
                        ? Math.max(1, params.rifleHitsPerSpell())
                        : Math.max(1, params.smgMgHitsPerSpell());
                ratio = Mth.clamp((float) state.rapidHitCounter() / cap, 0.0F, 1.0F);
                stacks = state.lastTargetMarkStacks();
                ready = state.isGunBeamChannelActive() || stacks >= params.rapidMarkMaxStacks();
            }
            case SHOTGUN -> {
                int cdMax = Math.max(1, params.shotgunCooldownTicks());
                ratio = Mth.clamp(1.0F - ((float) state.shotgunCooldownTicks() / cdMax), 0.0F, 1.0F);
                ready = state.isShotgunReady();
            }
            case PISTOL -> {
                if (state.isPistolQuickdrawReady() || state.hasPistolFollowupBuff()) {
                    ratio = 1.0F;
                    ready = true;
                } else {
                    int cap = Math.max(1, params.pistolHitsPerSpell());
                    ratio = Mth.clamp((float) state.pistolHitCounter() / cap, 0.0F, 1.0F);
                    ready = false;
                }
            }
            case RPG -> {
                ratio = 1.0F;
                ready = true;
            }
            default -> {
                ratio = 0.0F;
                ready = false;
            }
        }
        float qRatio = Math.round(ratio * 25.0F) / 25.0F;
        return new HudSnapshot(
                category.ordinal(),
                true,
                offhand.matchingSchoolStaff(),
                qRatio,
                ready,
                stacks,
                offhand.spellColorRgb()
        );
    }

    private static void onGunShoot(GunShootEvent event) {
        if (event.getLogicalSide() != LogicalSide.SERVER) {
            return;
        }
        if (!(event.getShooter() instanceof ServerPlayer player)
                || !(player.level() instanceof ServerLevel level)
                || !ReceiverHooks.isReceiverEquipped(player)) {
            return;
        }

        PlayerInstance state = GunWitchsReceiverState.getOrCreate(player.getUUID());
        if (state.isMeltdownLocked()) {
            event.setCanceled(true);
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.DISPENSER_FAIL, SoundSource.PLAYERS, 0.75F, 1.35F);
            return;
        }

        ItemStack gunStack = event.getGunItemStack();
        if (!(gunStack.getItem() instanceof IGun gun)) {
            return;
        }

        GunWitchsReceiverState.Params params = GunWitchsReceiverState.Params.fromConfig();
        GoetyReceiverBridge.ResolvedOffhandFocus offhand = GoetyReceiverBridge.resolveStrictOffhand(player, params);
        if (offhand == null) {
            ACTIVE_SHOT_ID_BY_PLAYER.remove(player.getUUID());
            ACTIVE_TRACER_RGB_BY_PLAYER.remove(player.getUUID());
            return;
        }

        ReceiverGunCategory category = classifyHeldGun(gun, gunStack);
        long now = level.getGameTime();

        // 准备全枪系魔导曳光染色数据（供接下来生成的子弹实体挂载 tacz:tracer_override）
        float tracerSize = switch (category) {
            case SNIPER -> 1.65F + state.sniperAdsRatio() * 1.15F;
            case RPG -> 2.40F;
            case PISTOL -> state.isPistolQuickdrawReady() ? 2.00F : 1.35F;
            default -> 1.30F;
        };
        ACTIVE_TRACER_RGB_BY_PLAYER.put(player.getUUID(), offhand.spellColorRgb());
        ACTIVE_TRACER_SIZE_BY_PLAYER.put(player.getUUID(), tracerSize);
        ACTIVE_SHOT_TICK_BY_PLAYER.put(player.getUUID(), now);

        switch (category) {
            case SNIPER -> {
                float adsRatio = state.consumeSniperAdsRatio();
                double nominalDmg = getNominalBulletDamage(gun, gunStack);
                long shotId = state.nextShotId();
                PENDING_HEAVY_SHOTS.put(shotKey(player.getUUID(), shotId),
                        new PendingHeavyShot(player.getUUID(), shotId, now, ReceiverGunCategory.SNIPER, adsRatio, nominalDmg, offhand));
                ACTIVE_SHOT_ID_BY_PLAYER.put(player.getUUID(), shotId);
            }
            case RPG -> {
                double nominalDmg = getNominalBulletDamage(gun, gunStack);
                long shotId = state.nextShotId();
                PENDING_HEAVY_SHOTS.put(shotKey(player.getUUID(), shotId),
                        new PendingHeavyShot(player.getUUID(), shotId, now, ReceiverGunCategory.RPG, 1.0F, nominalDmg, offhand));
                ACTIVE_SHOT_ID_BY_PLAYER.put(player.getUUID(), shotId);
            }
            case SHOTGUN -> {
                if (!state.isShotgunReady()) {
                    ACTIVE_SHOT_ID_BY_PLAYER.remove(player.getUUID());
                    return;
                }
                long shotId = state.nextShotId();
                int pellets = getBulletPelletCount(gun, gunStack);
                PENDING_SHOTGUN_CLUSTERS.put(shotKey(player.getUUID(), shotId),
                        new PendingShotgunCluster(player.getUUID(), shotId, now, pellets, offhand));
                ACTIVE_SHOT_ID_BY_PLAYER.put(player.getUUID(), shotId);
            }
            default -> ACTIVE_SHOT_ID_BY_PLAYER.remove(player.getUUID());
        }
    }

    public static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (!isLoaded() || event.loadedFromDisk()) {
            return;
        }
        Entity entity = event.getEntity();
        if (!(entity instanceof Projectile proj)) {
            return;
        }

        // 客户端即时曳光染色：使玩家本地看到的每一发子弹都化作流派色魔导曳光！
        if (event.getLevel().isClientSide()) {
            if (entity instanceof EntityKineticBullet
                    && proj.getOwner() instanceof Player clientOwner
                    && ReceiverHooks.isReceiverEquipped(clientOwner)) {
                int rgb = ReceiverHooks.getClientTracerRgb();
                if (rgb >= 0) {
                    applyBulletTracerOverride(entity.getPersistentData(), rgb, 1.45F);
                }
            }
            return;
        }

        if (!(proj.getOwner() instanceof ServerPlayer player)) {
            return;
        }
        Long shotTick = ACTIVE_SHOT_TICK_BY_PLAYER.get(player.getUUID());
        if (shotTick == null || Math.abs(event.getLevel().getGameTime() - shotTick) > 10L) {
            return;
        }

        CompoundTag data = entity.getPersistentData();
        Integer rgb = ACTIVE_TRACER_RGB_BY_PLAYER.get(player.getUUID());
        if (rgb != null && entity instanceof EntityKineticBullet) {
            Float size = ACTIVE_TRACER_SIZE_BY_PLAYER.getOrDefault(player.getUUID(), 1.35F);
            applyBulletTracerOverride(data, rgb, size);
        }

        Long shotId = ACTIVE_SHOT_ID_BY_PLAYER.get(player.getUUID());
        if (shotId != null && !data.contains(TAG_RECEIVER_SHOT_ID)) {
            data.putLong(TAG_RECEIVER_SHOT_ID, shotId);
        }
    }

    private static void applyBulletTracerOverride(CompoundTag data, int rgb, float size) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        data.putIntArray("tacz:tracer_override", new int[]{r, g, b, 255});
        data.putFloat("tacz:tracer_size", size);
    }

    /**
     * 子弹命中结算前（Pre）：
     * - 执行【杖铳契约】空副手/竭魂枪伤惩罚（-40%）
     * - 执行【红温狂热】枪伤增幅、【狙击开镜】爆头倍率增幅、【手枪快拔死眼】必爆头与【双响回环】魔弹追伤！
     */
    private static void onEntityHurtByGunPre(EntityHurtByGunEvent.Pre event) {
        if (event.getLogicalSide() != LogicalSide.SERVER) {
            return;
        }
        if (!(event.getAttacker() instanceof ServerPlayer shooter)
                || !(shooter.level() instanceof ServerLevel level)
                || !ReceiverHooks.isReceiverEquipped(shooter)) {
            return;
        }

        PlayerInstance state = GunWitchsReceiverState.getOrCreate(shooter.getUUID());
        GunWitchsReceiverState.Params params = GunWitchsReceiverState.Params.fromConfig();
        GoetyReceiverBridge.ResolvedOffhandFocus offhand = GoetyReceiverBridge.resolveStrictOffhand(shooter, params);
        boolean hasSouls = shooter.isCreative() || (offhand != null && GoetyReceiverBridge.hasEnoughSoulEnergy(shooter, 4));

        // 【杖铳契约】：未持有效聚晶/魔杖或灵魂彻底枯竭时，改造后的魔导机匣降低 40% 纯枪伤！
        if (offhand == null || !hasSouls) {
            float pen = (float) Math.max(0.05D, 1.0D - params.unattunedGunDamagePenalty());
            event.setBaseAmount(event.getBaseAmount() * pen);
            return;
        }

        float base = event.getBaseAmount();
        float redlineMult = (float) state.currentRedlineDamageMultiplier(params);
        base *= redlineMult;

        Entity bullet = event.getBullet();
        if (bullet != null && bullet.getPersistentData().contains(TAG_RECEIVER_SHOT_ID)) {
            String key = shotKey(shooter.getUUID(), bullet.getPersistentData().getLong(TAG_RECEIVER_SHOT_ID));
            PendingHeavyShot heavy = PENDING_HEAVY_SHOTS.get(key);
            if (heavy != null && heavy.category == ReceiverGunCategory.SNIPER && heavy.sniperAdsRatio > 0.05F) {
                // 狙击开镜充能：直接提高该发子弹本体的爆头倍率与基础威力！
                float hsAdd = (float) (heavy.sniperAdsRatio * params.sniperAdsHeadshotBonus());
                event.setHeadshotMultiplier(event.getHeadshotMultiplier() + hsAdd);
                base *= (1.0F + heavy.sniperAdsRatio * 0.25F);
            }
        }

        ItemStack mainHand = shooter.getMainHandItem();
        ReceiverGunCategory category = (mainHand.getItem() instanceof IGun g)
                ? classifyHeldGun(g, mainHand)
                : classifyByGunIdAndMode(event.getGunId(), FireMode.SEMI);

        if (category == ReceiverGunCategory.PISTOL) {
            // 手枪【快拔死眼】：切枪首击必定视为爆头！
            if (state.isPistolQuickdrawReady()) {
                event.setHeadshot(true);
                event.setHeadshotMultiplier(Math.max(1.5F, event.getHeadshotMultiplier() + 0.25F));
            }
            // 手枪【双响回环】：上一发副手法术反哺本发手枪 +60% 伤害，并附带无视护甲的异源魔导割裂！
            if (state.consumePistolFollowupBuff()) {
                float bonusRatio = (float) Math.max(0.0D, params.pistolFollowupBulletBonus());
                base *= (1.0F + bonusRatio * 0.65F);
                if (event.getHurtEntity() instanceof LivingEntity victim && bonusRatio > 0.01F) {
                    float magicSplit = event.getAmount() * bonusRatio * 0.45F;
                    GunWitchsReceiverEventHandler.dealInternalBonusDamage(
                            victim,
                            level.damageSources().indirectMagic(shooter, shooter),
                            magicSplit
                    );
                }
            }
        }

        event.setBaseAmount(base);
    }

    private static void onEntityHurtByGunPost(EntityHurtByGunEvent.Post event) {
        if (event.getLogicalSide() != LogicalSide.SERVER) {
            return;
        }
        if (!(event.getAttacker() instanceof ServerPlayer shooter)
                || !(shooter.level() instanceof ServerLevel level)
                || !ReceiverHooks.isReceiverEquipped(shooter)) {
            return;
        }

        Entity hurtEnt = event.getHurtEntity();
        if (!(hurtEnt instanceof LivingEntity victim)) {
            return;
        }
        Entity bullet = event.getBullet();
        double actualGunDamage = Math.max(0.0D, event.getAmount());
        Vec3 impactPos = new Vec3(
                victim.getX(),
                bullet != null ? clampImpactY(bullet.getY(), victim) : victim.getY() + victim.getBbHeight() * 0.5D,
                victim.getZ()
        );
        Vec3 aimDir = (bullet != null && bullet.getDeltaMovement().lengthSqr() > 1.0E-5D)
                ? bullet.getDeltaMovement().normalize()
                : shooter.getLookAngle();

        PlayerInstance state = GunWitchsReceiverState.getOrCreate(shooter.getUUID());
        GunWitchsReceiverState.Params params = GunWitchsReceiverState.Params.fromConfig();

        // 1. 结算狙击弹（含穿透多目标！） / 重武器奇点 / 霰弹 2-tick 聚合簇
        if (bullet != null && bullet.getPersistentData().contains(TAG_RECEIVER_SHOT_ID)) {
            String key = shotKey(shooter.getUUID(), bullet.getPersistentData().getLong(TAG_RECEIVER_SHOT_ID));

            PendingHeavyShot heavy = PENDING_HEAVY_SHOTS.get(key);
            if (heavy != null) {
                resolveHeavyShotOnEntity(level, shooter, state, victim, impactPos, aimDir,
                        actualGunDamage, event.isHeadShot(), heavy, params);
                return;
            }

            PendingShotgunCluster cluster = PENDING_SHOTGUN_CLUSTERS.get(key);
            if (cluster != null) {
                cluster.hitPelletCount++;
                cluster.totalPelletDamage += actualGunDamage;
                if (cluster.firstHitGameTime < 0L) {
                    cluster.firstHitGameTime = level.getGameTime();
                }
                if (cluster.primaryTargetUuid == null || event.isHeadShot()) {
                    cluster.primaryTargetUuid = victim.getUUID();
                }
                cluster.impactSum = cluster.impactSum.add(impactPos);
                // 若全部弹丸已提前到齐，当帧立即结算！
                if (cluster.hitPelletCount >= cluster.maxPelletCount) {
                    flushReadyShotgunClusters(level, shooter, state, params);
                }
                return;
            }
        }

        // 2. 结算全自动（蚀魔弹痕 + 破适应倾泻）与手枪/左轮（快拔死眼 + 双响回环）
        GoetyReceiverBridge.ResolvedOffhandFocus offhand = GoetyReceiverBridge.resolveStrictOffhand(shooter, params);
        if (offhand == null) {
            return;
        }
        ItemStack mainHand = shooter.getMainHandItem();
        ReceiverGunCategory category = (mainHand.getItem() instanceof IGun g)
                ? classifyHeldGun(g, mainHand)
                : classifyByGunIdAndMode(event.getGunId(), FireMode.SEMI);

        if (category.isRapidFire()) {
            // 每发子弹实时施加副手流派异常（霜冻/灼烧/凋零/虚弱等）
            GoetyReceiverBridge.applySchoolBulletDebuff(victim, offhand.spellType());

            GunWitchsReceiverState.RapidHitOutcome out = state.onRapidFireHit(
                    victim.getUUID(), event.isHeadShot(), actualGunDamage, level.getGameTime(), category, params);

            if (out.triggerSpellAndDetonate()) {
                BreechCastOutcome cast = trySettleBreechForCast(level, shooter, state, offhand, false, params);
                if (cast == null) {
                    return;
                }

                // 异源破适应冲击：轮换伤害源结算累计枪伤，正面打断勇3适应词条的同源连续减伤！
                float breakerDmg = (float) (out.accumulatedBulletDamage() * Math.max(0.0D, params.rapidAdaptationBreakerRatio()));
                if (breakerDmg > 0.5F) {
                    DamageSource breakerSrc = GoetyReceiverBridge.createAdaptationBreakerSource(
                            level, shooter, state.nextAdaptationParity());
                    GunWitchsReceiverEventHandler.dealInternalBonusDamage(victim, breakerSrc, breakerDmg);
                }

                float fusedBonus = GunWitchsReceiverState.computeFusedGunBonusDamage(
                        Math.max(actualGunDamage * 2.0D, out.accumulatedBulletDamage() * 0.55D),
                        offhand.matchingSchoolStaff(), 1.0D, params);
                int stacks = out.currentMarkStacks();
                sendImpactFx(level, impactPos, offhand.spellColorRgb(), stacks >= 6, (float) (1.7D + stacks * 0.16D));

                GoetyReceiverBridge.executeTruePlayerSpell(
                        level, shooter, offhand, impactPos, aimDir, victim,
                        victim.blockPosition(), Direction.UP,
                        1.0D + stacks * 0.05D, cast.redlineDamageMultiplier(),
                        fusedBonus, 0.0F,
                        stacks * 0.15D, stacks / 3, 1, params
                );
            }
        } else if (category == ReceiverGunCategory.PISTOL) {
            GunWitchsReceiverState.PistolHitOutcome pOut = state.onPistolHit(event.isHeadShot(), params);
            if (!pOut.triggerSpell()) {
                return;
            }

            BreechCastOutcome cast = trySettleBreechForCast(
                    level, shooter, state, offhand, pOut.usedQuickdrawDeadeye(), params);
            if (cast == null) {
                return;
            }

            float fusedBonus = GunWitchsReceiverState.computeFusedGunBonusDamage(
                    actualGunDamage, offhand.matchingSchoolStaff(), pOut.spellMultiplier(), params);

            if (pOut.usedQuickdrawDeadeye()) {
                sendImpactFx(level, impactPos, offhand.spellColorRgb(), true, 2.7F);
                level.playSound(null, shooter.getX(), shooter.getY(), shooter.getZ(),
                        SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 0.95F, 1.50F);
                shooter.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 50, 1, false, false, true));
            } else {
                sendImpactFx(level, impactPos, offhand.spellColorRgb(), false, 1.65F);
            }

            GoetyReceiverBridge.executeTruePlayerSpell(
                    level, shooter, offhand, impactPos, aimDir, victim,
                    victim.blockPosition(), Direction.UP,
                    pOut.spellMultiplier(), cast.redlineDamageMultiplier(),
                    fusedBonus, 0.0F,
                    pOut.usedQuickdrawDeadeye() ? 1.1D : 0.2D,
                    pOut.usedQuickdrawDeadeye() ? 2 : 0,
                    1, params
            );
        }
    }

    private static void resolveHeavyShotOnEntity(ServerLevel level,
                                                 ServerPlayer shooter,
                                                 PlayerInstance state,
                                                 LivingEntity victim,
                                                 Vec3 impactPos,
                                                 Vec3 aimDir,
                                                 double actualGunDamage,
                                                 boolean isHeadshot,
                                                 PendingHeavyShot heavy,
                                                 GunWitchsReceiverState.Params params) {
        int hitIdx = heavy.hitCount++;

        // 穿透弹后续命中（第 2~4 个贯穿目标）：零额外膛温与灵魂消耗，直接降下 60% 贯穿魔导余震！
        if (hitIdx > 0) {
            if (hitIdx <= 3) {
                float echoDmg = (float) (Math.max(actualGunDamage, heavy.nominalBulletDamage) * 0.55D);
                GunWitchsReceiverEventHandler.dealInternalBonusDamage(
                        victim, level.damageSources().indirectMagic(shooter, shooter), echoDmg);
                sendImpactFx(level, impactPos, heavy.focus.spellColorRgb(), false, 1.7F);
            }
            return;
        }

        BreechCastOutcome cast = trySettleBreechForCast(level, shooter, state, heavy.focus, false, params);
        if (cast == null) {
            return;
        }
        double gunDmgForConversion = Math.max(actualGunDamage, heavy.nominalBulletDamage);

        if (heavy.category == ReceiverGunCategory.SNIPER) {
            double mult = GunWitchsReceiverState.computeSniperSpellMultiplier(heavy.sniperAdsRatio, params);
            if (isHeadshot) {
                mult *= Math.max(1.0D, params.sniperHeadshotCriticalMult());
            }
            float fusedBonus = GunWitchsReceiverState.computeFusedGunBonusDamage(
                    gunDmgForConversion, heavy.focus.matchingSchoolStaff(), mult * 0.75D, params);
            boolean grand = heavy.sniperAdsRatio >= 0.70F || isHeadshot;
            sendImpactFx(level, impactPos, heavy.focus.spellColorRgb(), grand,
                    (float) (2.0D + heavy.sniperAdsRatio * 1.1D + (isHeadshot ? 0.6D : 0.0D)));

            GoetyReceiverBridge.executeTruePlayerSpell(
                    level, shooter, heavy.focus, impactPos, aimDir, victim,
                    victim.blockPosition(), Direction.UP,
                    mult, cast.redlineDamageMultiplier(),
                    fusedBonus, 0.0F,
                    0.6D + heavy.sniperAdsRatio * 0.9D,
                    isHeadshot ? 3 : (heavy.sniperAdsRatio >= 0.75F ? 2 : 1),
                    1, params
            );

            // 【颅裂双咏】：爆头额外降下无视护甲的颅裂元素裁决、瞬间泄去大量膛温、回魂并免拉栓/返还半数开镜充能！
            if (isHeadshot) {
                float cranialBurst = (float) (gunDmgForConversion * (0.30D + heavy.sniperAdsRatio * 0.25D));
                GunWitchsReceiverEventHandler.dealInternalBonusDamage(
                        victim, level.damageSources().sonicBoom(shooter), cranialBurst);

                state.ventHeat(params.sniperHeadshotHeatVent());
                state.refundSniperAdsHalf();
                GoetyReceiverBridge.restoreSoulEnergy(shooter, 25);

                ItemStack mainHand = shooter.getMainHandItem();
                if (mainHand.getItem() instanceof IGun mainGun) {
                    instantClearBoltAndChamber(shooter, mainGun, mainHand);
                }
                level.playSound(null, shooter.getX(), shooter.getY(), shooter.getZ(),
                        SoundEvents.CROSSBOW_LOADING_END, SoundSource.PLAYERS, 0.85F, 1.45F);
                ModNetwork.CHANNEL.send(
                        PacketDistributor.PLAYER.with(() -> shooter),
                        new ReceiverFxPacket(ReceiverFxPacket.Kind.FAST_RELOAD_SNAP,
                                shooter.getX(), shooter.getY(), shooter.getZ(), 0xFFD966, 1.0F)
                );
            }
        } else if (heavy.category == ReceiverGunCategory.RPG) {
            pullHostilesIntoSingularity(level, shooter, impactPos, params.rpgPullRadiusBlocks());
            double mult = params.rpgSpellMultiplier();
            float fusedBonus = GunWitchsReceiverState.computeFusedGunBonusDamage(
                    gunDmgForConversion, heavy.focus.matchingSchoolStaff(), mult * 0.75D, params);
            sendImpactFx(level, impactPos, heavy.focus.spellColorRgb(), true, 4.0F);
            GoetyReceiverBridge.executeTruePlayerSpell(
                    level, shooter, heavy.focus, impactPos, aimDir, victim,
                    victim.blockPosition(), Direction.UP,
                    mult, cast.redlineDamageMultiplier(),
                    fusedBonus, 0.0F, 2.5D, 3, 1, params
            );
        }
    }

    /**
     * 霰弹枪 2-tick 完整弹丸收束结算：投射类 3 发水平扇射，范围/吐息类贴脸巨化破甲 + 自身霸体灵魂护盾！
     */
    private static void flushReadyShotgunClusters(ServerLevel level,
                                                  ServerPlayer shooter,
                                                  PlayerInstance state,
                                                  GunWitchsReceiverState.Params params) {
        if (PENDING_SHOTGUN_CLUSTERS.isEmpty()) {
            return;
        }
        String prefix = shooter.getUUID() + ":";
        long now = level.getGameTime();
        Iterator<Map.Entry<String, PendingShotgunCluster>> it = PENDING_SHOTGUN_CLUSTERS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, PendingShotgunCluster> entry = it.next();
            if (!entry.getKey().startsWith(prefix)) {
                continue;
            }
            PendingShotgunCluster c = entry.getValue();
            if (c.hitPelletCount <= 0) {
                if (now - c.createdGameTime > 12L) {
                    it.remove();
                }
                continue;
            }
            // 等待 2 tick 让同次发射的边缘慢速弹丸全部入账（除非所有弹丸已提前命中）
            if (c.hitPelletCount < c.maxPelletCount && now - c.firstHitGameTime < 2L) {
                continue;
            }
            it.remove();
            if (!state.isShotgunReady()) {
                continue;
            }
            BreechCastOutcome cast = trySettleBreechForCast(level, shooter, state, c.focus, false, params);
            if (cast == null) {
                continue;
            }
            state.startShotgunCooldown(params.shotgunCooldownTicks());

            LivingEntity primaryTarget = null;
            if (c.primaryTargetUuid != null) {
                Entity ent = level.getEntity(c.primaryTargetUuid);
                if (ent instanceof LivingEntity lv && lv.isAlive()) {
                    primaryTarget = lv;
                }
            }
            Vec3 avgImpact = c.impactSum.scale(1.0D / c.hitPelletCount);
            double dist = shooter.getEyePosition().distanceTo(avgImpact);
            boolean closeRange = dist <= params.shotgunCloseRangeBlocks();
            float armorPen = closeRange ? (float) params.shotgunCloseArmorPenetration() : 0.0F;

            int fanCount = GoetyReceiverBridge.isProjectileFanCandidate(c.focus.spell())
                    ? Math.max(1, params.shotgunFanProjectileCount())
                    : 1;
            // 若发射 3 发扇面齐射，单枚分摊倍率使总爆发达到 ~2.1x~3.0x，既震撼又数值健康！
            double rawScale = 0.90D + c.hitPelletCount * params.shotgunSpellBonusPerPellet();
            double perProjectileMult = fanCount > 1 ? (rawScale * 0.58D) : rawScale;
            float fusedBonus = GunWitchsReceiverState.computeFusedGunBonusDamage(
                    c.totalPelletDamage / Math.max(1.0D, fanCount * 0.55D),
                    c.focus.matchingSchoolStaff(), 1.0D, params);

            sendImpactFx(level, avgImpact, c.focus.spellColorRgb(), closeRange,
                    (float) (1.9D + c.hitPelletCount * 0.22D));

            if (closeRange) {
                // 贴脸轰杀奖励：短暂抗性霸体 + 10% 最大生命灵魂吸收盾，赋予霰弹近身肉搏资本！
                shooter.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 40, 0, false, false, true));
                float ward = shooter.getMaxHealth() * 0.10F;
                float cap = shooter.getMaxHealth() * 0.50F;
                if (shooter.getAbsorptionAmount() < cap) {
                    shooter.setAbsorptionAmount(Math.min(cap, shooter.getAbsorptionAmount() + ward));
                }
                level.playSound(null, avgImpact.x, avgImpact.y, avgImpact.z,
                        SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.42F, 1.50F);
            }

            GoetyReceiverBridge.executeTruePlayerSpell(
                    level, shooter, c.focus, avgImpact, shooter.getLookAngle(),
                    primaryTarget, BlockPos.containing(avgImpact), Direction.UP,
                    perProjectileMult, cast.redlineDamageMultiplier(),
                    fusedBonus, armorPen,
                    c.hitPelletCount * 0.26D, closeRange ? 2 : 1,
                    fanCount, params
            );
        }
    }

    private static void onAmmoHitBlock(AmmoHitBlockEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        EntityKineticBullet bullet = event.getAmmo();
        if (bullet == null
                || !(bullet.getOwner() instanceof ServerPlayer shooter)
                || !bullet.getPersistentData().contains(TAG_RECEIVER_SHOT_ID)) {
            return;
        }
        String key = shotKey(shooter.getUUID(), bullet.getPersistentData().getLong(TAG_RECEIVER_SHOT_ID));
        PendingHeavyShot heavy = PENDING_HEAVY_SHOTS.remove(key);
        if (heavy == null || heavy.hitCount > 0 || heavy.blockTriggered) {
            return;
        }
        heavy.blockTriggered = true;

        PlayerInstance state = GunWitchsReceiverState.getOrCreate(shooter.getUUID());
        GunWitchsReceiverState.Params params = GunWitchsReceiverState.Params.fromConfig();
        BreechCastOutcome cast = trySettleBreechForCast(level, shooter, state, heavy.focus, false, params);
        if (cast == null) {
            return;
        }

        BlockHitResult hit = event.getHitResult();
        Vec3 pos = hit.getLocation();
        Vec3 aimDir = bullet.getDeltaMovement().lengthSqr() > 1.0E-5D
                ? bullet.getDeltaMovement().normalize()
                : shooter.getLookAngle();

        if (heavy.category == ReceiverGunCategory.RPG) {
            pullHostilesIntoSingularity(level, shooter, pos, params.rpgPullRadiusBlocks());
        }

        double mult = heavy.category == ReceiverGunCategory.RPG
                ? params.rpgSpellMultiplier()
                : GunWitchsReceiverState.computeSniperSpellMultiplier(heavy.sniperAdsRatio, params);
        float fusedBonus = GunWitchsReceiverState.computeFusedGunBonusDamage(
                heavy.nominalBulletDamage, heavy.focus.matchingSchoolStaff(), mult * 0.75D, params);
        float fxRad = heavy.category == ReceiverGunCategory.RPG ? 3.8F : (float) (1.8D + heavy.sniperAdsRatio * 0.9D);

        sendImpactFx(level, pos, heavy.focus.spellColorRgb(),
                heavy.category == ReceiverGunCategory.RPG || heavy.sniperAdsRatio >= 0.70F, fxRad);

        // 若打在地面周围有敌人，自动锁定最近敌方目标供天降/索敌聚晶落雷！
        LivingEntity nearbyTarget = findNearestHostile(level, shooter, pos, heavy.category == ReceiverGunCategory.RPG ? 7.5D : 4.5D);
        GoetyReceiverBridge.executeTruePlayerSpell(
                level, shooter, heavy.focus, pos, aimDir, nearbyTarget,
                hit.getBlockPos(), hit.getDirection(),
                mult, cast.redlineDamageMultiplier(),
                fusedBonus, 0.0F,
                heavy.category == ReceiverGunCategory.RPG ? 2.5D : (0.5D + heavy.sniperAdsRatio * 0.8D),
                heavy.category == ReceiverGunCategory.RPG || heavy.sniperAdsRatio >= 0.75F ? 2 : 1,
                1, params
        );
    }

    /**
     * 重武器【湮灭奇点】：将落点周围全部敌对生物强行向心聚拢，彻底抵消 TACZ 爆炸把怪炸散的负配合！
     */
    private static void pullHostilesIntoSingularity(ServerLevel level, ServerPlayer shooter, Vec3 center, double radius) {
        if (radius <= 0.5D) {
            return;
        }
        AABB box = new AABB(center, center).inflate(radius);
        for (LivingEntity foe : level.getEntitiesOfClass(LivingEntity.class, box, e -> isHostileTo(shooter, e))) {
            Vec3 toCenter = center.subtract(foe.position());
            double dist = toCenter.length();
            if (dist > 0.35D) {
                Vec3 pull = toCenter.normalize().scale(Math.min(1.35D, 0.45D + dist * 0.16D));
                foe.setDeltaMovement(pull.x, Math.max(0.18D, pull.y * 0.45D), pull.z);
                foe.hurtMarked = true;
            }
        }
        level.sendParticles(ParticleTypes.PORTAL, center.x, center.y + 0.5D, center.z,
                32, 0.8D, 0.5D, 0.8D, 0.45D);
        level.playSound(null, center.x, center.y, center.z,
                SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.PLAYERS, 0.85F, 0.75F);
    }

    @Nullable
    private static LivingEntity findNearestHostile(ServerLevel level, ServerPlayer shooter, Vec3 center, double radius) {
        AABB box = new AABB(center, center).inflate(radius);
        LivingEntity best = null;
        double bestDistSqr = Double.MAX_VALUE;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, ent -> isHostileTo(shooter, ent))) {
            double d = e.position().distanceToSqr(center);
            if (d < bestDistSqr) {
                bestDistSqr = d;
                best = e;
            }
        }
        return best;
    }

    private static boolean isHostileTo(ServerPlayer shooter, LivingEntity candidate) {
        if (candidate == null || candidate == shooter || !candidate.isAlive() || candidate.isSpectator()) {
            return false;
        }
        if (candidate.isAlliedTo(shooter)) {
            return false;
        }
        if (candidate instanceof OwnableEntity own && shooter.getUUID().equals(own.getOwnerUUID())) {
            return false;
        }
        if (candidate instanceof Player other) {
            return shooter.canHarmPlayer(other);
        }
        return true;
    }

    private static double clampImpactY(double bulletY, Entity hurtEnt) {
        AABB box = hurtEnt.getBoundingBox();
        return Math.max(box.minY + 0.1D, Math.min(box.maxY - 0.1D, bulletY));
    }

    private static void sendImpactFx(ServerLevel level, Vec3 pos, int colorRgb, boolean grand, float radius) {
        ReceiverFxPacket.Kind kind = grand
                ? ReceiverFxPacket.Kind.GRAND_OVERLOAD_IMPACT
                : ReceiverFxPacket.Kind.SPELL_IMPACT;
        ModNetwork.CHANNEL.send(
                PacketDistributor.NEAR.with(() -> new PacketDistributor.TargetPoint(
                        pos.x, pos.y, pos.z, 64.0D, level.dimension())),
                new ReceiverFxPacket(kind, pos.x, pos.y, pos.z, colorRgb, radius)
        );
    }

    public static void clearPlayer(UUID playerUuid) {
        ACTIVE_SHOT_ID_BY_PLAYER.remove(playerUuid);
        ACTIVE_SHOT_TICK_BY_PLAYER.remove(playerUuid);
        ACTIVE_TRACER_RGB_BY_PLAYER.remove(playerUuid);
        ACTIVE_TRACER_SIZE_BY_PLAYER.remove(playerUuid);
        String prefix = playerUuid + ":";
        PENDING_HEAVY_SHOTS.keySet().removeIf(k -> k.startsWith(prefix));
        PENDING_SHOTGUN_CLUSTERS.keySet().removeIf(k -> k.startsWith(prefix));
    }
}
