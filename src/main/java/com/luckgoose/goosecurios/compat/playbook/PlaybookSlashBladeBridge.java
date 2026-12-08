package com.luckgoose.goosecurios.compat.playbook;

import mods.flammpfeil.slashblade.entity.Projectile;
import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * 拔刀剑：重锋及整合包拔刀附属（RoughBlade / 尼格洛兹 / SJAP 等）隔离桥接类（仅在确认加载 {@code slashblade} 时类加载）。
 */
final class PlaybookSlashBladeBridge {

    private static final long ACTIVE_COMBO_WINDOW_TICKS = 15L;

    private PlaybookSlashBladeBridge() {
    }

    static boolean isHoldingSlashBlade(LivingEntity entity) {
        return entity != null && isSlashBladeItem(entity.getMainHandItem());
    }

    static boolean isSlashBladeItem(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getItem() instanceof ItemSlashBlade;
    }

    static boolean isSlashBladeDamage(ServerPlayer player, DamageSource source,
                                      PlaybookState.PlayerData data, long nowTick,
                                      int targetEntityId, boolean consumeMeleeToken) {
        if (source == null || player == null) {
            return false;
        }
        Entity direct = source.getDirectEntity();
        // 覆盖幻影剑、剑气 Drive、次元斩 JudgementCut、斩击特效 SlashEffect 及所有附属继承实体
        if (direct instanceof Projectile) {
            return true;
        }
        if (direct != null && direct != player) {
            ResourceLocation entityKey = BuiltInRegistries.ENTITY_TYPE.getKey(direct.getType());
            if (entityKey != null && isSlashBladeAddonNamespace(entityKey.getNamespace())) {
                return true;
            }
        }
        boolean slashbladeNamespace = source.typeHolder().unwrapKey()
                .map(k -> isSlashBladeAddonNamespace(k.location().getNamespace()))
                .orElse(false);
        if (slashbladeNamespace) {
            return isMainHandBladeIntact(player);
        }
        // 严格要求近战伤害类型 + 拔刀真实攻击凭据（onClick 斩击 / 近期连段 / 满蓄挥砍令牌），避免手持拔刀时其他饰品被动追伤误算作居合
        if (direct == player && isHoldingSlashBlade(player) && source.is(DamageTypes.PLAYER_ATTACK)) {
            return isActiveSlashBladeMelee(player, data, nowTick, targetEntityId, consumeMeleeToken);
        }
        return false;
    }

    private static boolean isActiveSlashBladeMelee(ServerPlayer player, PlaybookState.PlayerData data,
                                                   long nowTick, int targetEntityId, boolean consumeMeleeToken) {
        ItemStack main = player.getMainHandItem();
        if (!(main.getItem() instanceof ItemSlashBlade)) {
            return false;
        }
        return main.getCapability(ItemSlashBlade.BLADESTATE).map(state -> {
            if (state.isBroken()) {
                return false;
            }
            if (state.onClick()) {
                return true;
            }
            long lastAction = state.getLastActionTime();
            if (lastAction > 0L && nowTick >= lastAction && (nowTick - lastAction) <= ACTIVE_COMBO_WINDOW_TICKS) {
                return true;
            }
            if (data != null) {
                return consumeMeleeToken
                        ? data.consumeValidMeleeSwing(nowTick, targetEntityId)
                        : data.hasValidMeleeSwing(nowTick);
            }
            return false;
        }).orElse(false);
    }

    private static boolean isSlashBladeAddonNamespace(String ns) {
        return ns.startsWith("slashblade")
                || "rough_blade".equals(ns)
                || "legendary_slash".equals(ns)
                || "prinegorerouse".equals(ns)
                || "cialloblade".equals(ns)
                || "shizuku".equals(ns)
                || "endless_slash_curse".equals(ns);
    }

    private static boolean isMainHandBladeIntact(LivingEntity player) {
        ItemStack main = player.getMainHandItem();
        if (!(main.getItem() instanceof ItemSlashBlade)) {
            return true;
        }
        return main.getCapability(ItemSlashBlade.BLADESTATE)
                .map(state -> !state.isBroken())
                .orElse(false);
    }
}
