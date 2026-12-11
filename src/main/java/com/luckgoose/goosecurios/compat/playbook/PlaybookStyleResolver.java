package com.luckgoose.goosecurios.compat.playbook;

import com.luckgoose.goosecurios.combat.CombatStyle;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/**
 * 千面戏谱全模组伤害归类器与防逃课一票否决过滤门（严格通过 ModList 软桥接可选模组）。
 */
public final class PlaybookStyleResolver {

    private static final boolean GOETY_LOADED = isModLoaded("goety");
    private static final boolean IRONS_LOADED = isModLoaded("irons_spellbooks");
    private static final boolean TACZ_LOADED = isModLoaded("tacz");
    private static final boolean SLASHBLADE_LOADED = isModLoaded("slashblade");
    private static final boolean MALUM_LOADED = isModLoaded("malum");
    private static final boolean ROUGH_BLADE_LOADED = isModLoaded("rough_blade") || isModLoaded("legendary_slash");

    public enum Kind {
        /** 彻底排除（自身反噬、召唤兽/女仆、荆棘、本模组其他饰品的链式派生、持续毒火 DoT） */
        EXCLUDED,
        /** 玩家派生的被动追伤或未达蓄力门槛的轻击（继承当前戏谱乘区，但不推进剧目队列） */
        PASSIVE_PROC,
        /** 有效的玩家主动剧目出手（推进剧目状态机） */
        ACTIVE_STYLE
    }

    public record Classification(Kind kind, @Nullable CombatStyle style) {
        public static final Classification EXCLUDED = new Classification(Kind.EXCLUDED, null);
        public static final Classification PASSIVE = new Classification(Kind.PASSIVE_PROC, null);

        private static final Classification[] ACTIVE_SINGLETONS;
        static {
            CombatStyle[] styles = CombatStyle.VALUES;
            ACTIVE_SINGLETONS = new Classification[styles.length];
            for (int i = 0; i < styles.length; i++) {
                ACTIVE_SINGLETONS[i] = new Classification(Kind.ACTIVE_STYLE, styles[i]);
            }
        }

        public static Classification active(CombatStyle style) {
            return style == null ? PASSIVE : ACTIVE_SINGLETONS[style.ordinal()];
        }
    }

    private PlaybookStyleResolver() {
    }

    public static void registerModBridges() {
        if (GOETY_LOADED) {
            try {
                PlaybookGoetyBridge.registerEvents();
            } catch (LinkageError | RuntimeException ignored) {
            }
        }
    }

    public static void clearPlayerModState(java.util.UUID playerUuid) {
        if (GOETY_LOADED) {
            PlaybookGoetyBridge.clearPlayer(playerUuid);
        }
    }

    public static void clearAllModState() {
        if (GOETY_LOADED) {
            PlaybookGoetyBridge.clearAll();
        }
    }

    @Nullable
    public static ServerPlayer resolveAttackingPlayer(@Nullable DamageSource source) {
        if (source == null) {
            return null;
        }
        if (source.getEntity() instanceof ServerPlayer player) {
            return player;
        }
        Entity direct = source.getDirectEntity();
        if (direct instanceof ServerPlayer player) {
            return player;
        }
        if (GOETY_LOADED) {
            ServerPlayer goetyPlayer = PlaybookGoetyBridge.resolveAttackingPlayer(source);
            if (goetyPlayer != null) {
                return goetyPlayer;
            }
        }
        if (direct instanceof Projectile projectile
                && projectile.getOwner() instanceof ServerPlayer player) {
            return player;
        }
        if (direct instanceof TraceableEntity traceable
                && traceable.getOwner() instanceof ServerPlayer player) {
            return player;
        }
        return null;
    }

    public static void restoreIronsFinaleMana(ServerPlayer player, double manaRatio) {
        if (IRONS_LOADED) {
            PlaybookIronsBridge.restoreMana(player, manaRatio);
        }
    }

    public static void restoreGoetySouls(ServerPlayer player, int amount) {
        if (GOETY_LOADED) {
            PlaybookGoetyBridge.restoreSoulEnergy(player, amount);
        }
    }

    public static void restoreRoughBladeIntent(ServerPlayer player, double maxRatio) {
        if (ROUGH_BLADE_LOADED) {
            PlaybookRoughBladeBridge.restoreSwordIntent(player, maxRatio);
        }
    }

    public static boolean isSlashBladeItem(@Nullable ItemStack stack) {
        return SLASHBLADE_LOADED && stack != null && !stack.isEmpty()
                && PlaybookSlashBladeBridge.isSlashBladeItem(stack);
    }

    public static boolean isTaczGunItem(@Nullable ItemStack stack) {
        return TACZ_LOADED && stack != null && !stack.isEmpty()
                && PlaybookTaczBridge.isTaczGunItem(stack);
    }

    public static boolean isGoetyWandItem(@Nullable ItemStack stack) {
        return GOETY_LOADED && stack != null && !stack.isEmpty()
                && PlaybookGoetyBridge.isGoetyWandItem(stack);
    }

    public static Classification classify(ServerPlayer player,
                                          LivingEntity target,
                                          DamageSource source,
                                          PlaybookState.PlayerData data,
                                          long nowTick,
                                          PlaybookState.Params params,
                                          boolean consumeMeleeToken) {
        if (player == null || target == null || source == null || target == player) {
            return Classification.EXCLUDED;
        }
        Entity direct = source.getDirectEntity();
        // 荆棘附魔反伤（direct 为玩家自身/生物实体或空）彻底排除；但非生物法术实体（如 Goety 缠绕藤蔓）不误杀
        if (source.is(DamageTypes.THORNS) && (direct == null || direct instanceof LivingEntity)) {
            return Classification.EXCLUDED;
        }
        // 一行通杀全模组生物型召唤兽、车万女仆与宠物，仅保留玩家自身与投射物
        if (direct instanceof LivingEntity && direct != player) {
            return Classification.EXCLUDED;
        }
        if (GOETY_LOADED && PlaybookGoetyBridge.isSummonOrOwnedDamage(source)) {
            return Classification.EXCLUDED;
        }
        if (IRONS_LOADED && PlaybookIronsBridge.isIronsSummon(source)) {
            return Classification.EXCLUDED;
        }

        // 单次提取伤害类型键与非玩家直接实体命名空间，供全模组桥接复用（零重复 unwrapKey / Registry 查询）
        Optional<ResourceKey<DamageType>> dmgKeyOpt = source.typeHolder() != null
                ? source.typeHolder().unwrapKey()
                : Optional.empty();
        ResourceLocation damageKey = dmgKeyOpt.isPresent() ? dmgKeyOpt.get().location() : null;
        String damageNs = damageKey != null ? damageKey.getNamespace() : null;
        String directEntityNs = null;
        if (direct != null && direct != player) {
            ResourceLocation entityKey = BuiltInRegistries.ENTITY_TYPE.getKey(direct.getType());
            if (entityKey != null) {
                directEntityNs = entityKey.getNamespace();
            }
        }

        // 1. 火器（TACZ）
        if (TACZ_LOADED && PlaybookTaczBridge.isTaczDamage(source, damageNs, directEntityNs)) {
            return Classification.active(CombatStyle.TACZ);
        }

        // 2. 铁咒（铁之咒语及附属）
        if (IRONS_LOADED && PlaybookIronsBridge.isIronsSpellDamage(source, damageNs)) {
            return Classification.active(CombatStyle.IRONS_SPELLS);
        }

        // 3. 诡术（诡厄巫法聚晶 / 幻梦 / 巫师重生秘术）
        if (isOccultSpellDamage(player, source, nowTick, damageKey, directEntityNs)) {
            return Classification.active(CombatStyle.GOETY_FOCUS);
        }

        // 4. 居合（拔刀剑及其全部附属斩击与幻影剑）
        if (SLASHBLADE_LOADED
                && PlaybookSlashBladeBridge.isSlashBladeDamage(
                        player, source, data, nowTick, target.getId(), consumeMeleeToken, damageNs, directEntityNs)) {
            return Classification.active(CombatStyle.SLASHBLADE);
        }

        // 5. 远矢（弓、弩、三叉戟、灾变加特林/肩炮等非魔法物理投射物）与 6a. 灵灾飞镰（Malum 回旋镰投射物归类白刃）
        if (direct instanceof Projectile) {
            if (MALUM_LOADED && MalumScytheHelper.isScytheProjectile(direct)) {
                return Classification.active(CombatStyle.VANILLA_MELEE);
            }
            if (direct instanceof AbstractArrow arrow) {
                double minSpd = params.minArrowSpeed();
                if (arrow.getDeltaMovement().lengthSqr() < minSpd * minSpd) {
                    return Classification.PASSIVE;
                }
            }
            return Classification.active(CombatStyle.VANILLA_ARROW);
        }

        // 6b. 白刃（持有真实满蓄挥砍令牌的非拔刀近战，兼容灵灾镰刀 malum:scythe_melee 及右键升天战技 malum:scythe_sweep）
        //     Lodestone 的 DamageTypeHelper.create(level, key, player) 会将 directEntity 置为 null、仅设置 causingEntity=player，
        //     因此必须同时允许 direct == null 时的灵灾镰刀伤害源进入白刃判定。
        if (direct == player
                || (direct == null && (source.is(DamageTypes.PLAYER_ATTACK) || isMalumScytheDamage(damageKey)))) {
            if (SLASHBLADE_LOADED && PlaybookSlashBladeBridge.isHoldingSlashBlade(player)) {
                // 断刀状态或未持有效攻击凭据的被动追伤不计入有效居合剧目
                return Classification.PASSIVE;
            }
            if (source.is(DamageTypes.PLAYER_ATTACK) || isMalumScytheMeleeDamage(damageKey)) {
                boolean validSwing = consumeMeleeToken
                        ? data.consumeValidMeleeSwing(nowTick, target.getId())
                        : data.hasValidMeleeSwing(nowTick);
                if (validSwing) {
                    return Classification.active(CombatStyle.VANILLA_MELEE);
                }
            } else if (isMalumScytheSweepDamage(damageKey) && !data.isRecentMeleeAttack(nowTick)) {
                return Classification.active(CombatStyle.VANILLA_MELEE);
            }
            // 无真实挥砍令牌的 playerAttack（月之石/星月遗物被动追伤，或同帧横扫次要目标）继承当前乘区但不乱序
            return Classification.PASSIVE;
        }

        return Classification.EXCLUDED;
    }

    public static boolean requiresMeleeSwingToken(@Nullable DamageSource source) {
        if (source == null) {
            return false;
        }
        if (source.is(DamageTypes.PLAYER_ATTACK)) {
            return true;
        }
        Optional<ResourceKey<DamageType>> keyOpt = source.typeHolder() != null
                ? source.typeHolder().unwrapKey()
                : Optional.empty();
        return keyOpt.isPresent() && isMalumScytheMeleeDamage(keyOpt.get().location());
    }

    static boolean isMalumScytheDamage(@Nullable ResourceLocation damageKey) {
        return isMalumScytheMeleeDamage(damageKey) || isMalumScytheSweepDamage(damageKey);
    }

    static boolean isMalumScytheMeleeDamage(@Nullable ResourceLocation damageKey) {
        return damageKey != null
                && "malum".equals(damageKey.getNamespace())
                && "scythe_melee".equals(damageKey.getPath());
    }

    static boolean isMalumScytheSweepDamage(@Nullable ResourceLocation damageKey) {
        return damageKey != null
                && "malum".equals(damageKey.getNamespace())
                && "scythe_sweep".equals(damageKey.getPath());
    }

    private static boolean isOccultSpellDamage(ServerPlayer player, DamageSource source, long nowTick,
                                               @Nullable ResourceLocation damageKey,
                                               @Nullable String directEntityNs) {
        if (GOETY_LOADED && PlaybookGoetyBridge.isGoetySpellDamage(player, source, nowTick, damageKey, directEntityNs)) {
            return true;
        }
        if (directEntityNs != null && isExtraOccultNamespace(directEntityNs)) {
            return true;
        }
        return damageKey != null && isExtraOccultNamespace(damageKey.getNamespace());
    }

    private static boolean isExtraOccultNamespace(String namespace) {
        return "eidolon".equals(namespace) || "wizards_reborn".equals(namespace);
    }

    private static final class MalumScytheHelper {
        static boolean isScytheProjectile(Entity entity) {
            return entity instanceof com.sammy.malum.common.entity.scythe.AbstractScytheProjectileEntity;
        }
    }

    private static boolean isModLoaded(String modId) {
        ModList list = ModList.get();
        return list != null && list.isLoaded(modId);
    }
}
