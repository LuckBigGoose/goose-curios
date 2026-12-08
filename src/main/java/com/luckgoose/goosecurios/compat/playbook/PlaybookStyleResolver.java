package com.luckgoose.goosecurios.compat.playbook;

import com.luckgoose.goosecurios.combat.CombatStyle;
import com.luckgoose.goosecurios.compat.malum.UndertakerHooks;
import com.luckgoose.goosecurios.compat.receiver.GunWitchsReceiverEventHandler;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

/**
 * 千面戏谱全模组伤害归类器与防逃课一票否决过滤门（严格通过 ModList 软桥接可选模组）。
 */
public final class PlaybookStyleResolver {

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

        public static Classification active(CombatStyle style) {
            return new Classification(Kind.ACTIVE_STYLE, style);
        }
    }

    private PlaybookStyleResolver() {
    }

    public static void registerModBridges() {
        if (isModLoaded("goety")) {
            try {
                PlaybookGoetyBridge.registerEvents();
            } catch (LinkageError | RuntimeException ignored) {
            }
        }
    }

    public static void clearPlayerModState(java.util.UUID playerUuid) {
        if (isModLoaded("goety")) {
            PlaybookGoetyBridge.clearPlayer(playerUuid);
        }
    }

    public static void clearAllModState() {
        if (isModLoaded("goety")) {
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
        if (source.getDirectEntity() instanceof Projectile projectile
                && projectile.getOwner() instanceof ServerPlayer player) {
            return player;
        }
        return null;
    }

    public static void restoreIronsFinaleMana(ServerPlayer player, double manaRatio) {
        if (isModLoaded("irons_spellbooks")) {
            PlaybookIronsBridge.restoreMana(player, manaRatio);
        }
    }

    public static void restoreGoetySouls(ServerPlayer player, int amount) {
        if (isModLoaded("goety")) {
            PlaybookGoetyBridge.restoreSoulEnergy(player, amount);
        }
    }

    public static void restoreRoughBladeIntent(ServerPlayer player, double maxRatio) {
        if (isModLoaded("rough_blade") || isModLoaded("legendary_slash")) {
            PlaybookRoughBladeBridge.restoreSwordIntent(player, maxRatio);
        }
    }

    public static boolean isSlashBladeItem(@Nullable ItemStack stack) {
        return stack != null && !stack.isEmpty()
                && isModLoaded("slashblade")
                && PlaybookSlashBladeBridge.isSlashBladeItem(stack);
    }

    public static boolean isTaczGunItem(@Nullable ItemStack stack) {
        return stack != null && !stack.isEmpty()
                && isModLoaded("tacz")
                && PlaybookTaczBridge.isTaczGunItem(stack);
    }

    public static boolean isGoetyWandItem(@Nullable ItemStack stack) {
        return stack != null && !stack.isEmpty()
                && isModLoaded("goety")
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
        if (source.is(DamageTypes.THORNS)) {
            return Classification.EXCLUDED;
        }
        // 枪巫的机匣与葬仪师的提灯暂未完成，相关链式伤害拦截先注释停用
        // if (GunWitchsReceiverEventHandler.isChainSpellDamage(source)
        //         || UndertakerHooks.isInChainDamage()) {
        //     return Classification.EXCLUDED;
        // }

        Entity direct = source.getDirectEntity();
        // 一行通杀全模组生物型召唤兽、车万女仆与宠物，仅保留玩家自身与投射物
        if (direct instanceof LivingEntity && direct != player) {
            return Classification.EXCLUDED;
        }
        if (isModLoaded("goety") && PlaybookGoetyBridge.isSummonOrOwnedDamage(source)) {
            return Classification.EXCLUDED;
        }
        if (isModLoaded("irons_spellbooks") && PlaybookIronsBridge.isIronsSummon(source)) {
            return Classification.EXCLUDED;
        }

        // 1. 火器（TACZ）
        if (isModLoaded("tacz") && PlaybookTaczBridge.isTaczDamage(source)) {
            return Classification.active(CombatStyle.TACZ);
        }

        // 2. 铁咒（铁之咒语及附属）
        if (isModLoaded("irons_spellbooks") && PlaybookIronsBridge.isIronsSpellDamage(source)) {
            return Classification.active(CombatStyle.IRONS_SPELLS);
        }

        // 3. 诡术（诡厄巫法聚晶 / 幻梦 / 巫师重生秘术）
        if (isOccultSpellDamage(player, source, nowTick)) {
            return Classification.active(CombatStyle.GOETY_FOCUS);
        }

        // 4. 居合（拔刀剑及其全部附属斩击与幻影剑）
        if (isModLoaded("slashblade")
                && PlaybookSlashBladeBridge.isSlashBladeDamage(player, source, data, nowTick, target.getId(), consumeMeleeToken)) {
            return Classification.active(CombatStyle.SLASHBLADE);
        }

        // 5. 远矢（弓、弩、三叉戟、灾变加特林/肩炮等非魔法物理投射物）
        if (direct instanceof Projectile && !UndertakerHooks.isScytheProjectile(direct)) {
            if (direct instanceof AbstractArrow arrow) {
                double minSpd = params.minArrowSpeed();
                if (arrow.getDeltaMovement().lengthSqr() < minSpd * minSpd) {
                    return Classification.PASSIVE;
                }
            }
            return Classification.active(CombatStyle.VANILLA_ARROW);
        }

        // 6. 白刃（灵灾飞镰战技 或 持有真实满蓄挥砍令牌的非拔刀近战）
        if (UndertakerHooks.isScytheProjectile(direct)) {
            return Classification.active(CombatStyle.VANILLA_MELEE);
        }
        if (direct == player) {
            if (isModLoaded("slashblade") && PlaybookSlashBladeBridge.isHoldingSlashBlade(player)) {
                // 断刀状态或未持有效攻击凭据的被动追伤不计入有效居合剧目
                return Classification.PASSIVE;
            }
            if (source.is(DamageTypes.PLAYER_ATTACK)) {
                boolean validSwing = consumeMeleeToken
                        ? data.consumeValidMeleeSwing(nowTick, target.getId())
                        : data.hasValidMeleeSwing(nowTick);
                if (validSwing) {
                    return Classification.active(CombatStyle.VANILLA_MELEE);
                }
            }
            // 无真实挥砍令牌的 playerAttack（月之石/星月遗物被动追伤，或同帧横扫次要目标）继承当前乘区但不乱序
            return Classification.PASSIVE;
        }

        return Classification.EXCLUDED;
    }

    private static boolean isOccultSpellDamage(ServerPlayer player, DamageSource source, long nowTick) {
        if (isModLoaded("goety") && PlaybookGoetyBridge.isGoetySpellDamage(player, source, nowTick)) {
            return true;
        }
        Entity direct = source.getDirectEntity();
        if (direct != null && direct != player && !(direct instanceof LivingEntity)) {
            ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(direct.getType());
            if (key != null && isExtraOccultNamespace(key.getNamespace())) {
                return true;
            }
        }
        return source.typeHolder().unwrapKey()
                .map(k -> isExtraOccultNamespace(k.location().getNamespace()))
                .orElse(false);
    }

    private static boolean isExtraOccultNamespace(String namespace) {
        return "eidolon".equals(namespace) || "wizards_reborn".equals(namespace);
    }

    private static boolean isModLoaded(String modId) {
        ModList list = ModList.get();
        return list != null && list.isLoaded(modId);
    }
}
