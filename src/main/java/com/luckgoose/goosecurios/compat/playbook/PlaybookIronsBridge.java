package com.luckgoose.goosecurios.compat.playbook;

import com.luckgoose.goosecurios.compat.irons.IronsCompat;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.damage.SpellDamageSource;
import io.redspace.ironsspellbooks.entity.mobs.MagicSummon;
import io.redspace.ironsspellbooks.entity.spells.AbstractConeProjectile;
import io.redspace.ironsspellbooks.entity.spells.AbstractMagicProjectile;
import io.redspace.ironsspellbooks.entity.spells.AbstractShieldEntity;
import io.redspace.ironsspellbooks.entity.spells.AoeEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;

/**
 * 铁之咒语隔离桥接类（仅在确认加载 {@code irons_spellbooks} 时类加载）。
 */
final class PlaybookIronsBridge {

    private PlaybookIronsBridge() {
    }

    static boolean isIronsSummon(DamageSource source) {
        return source != null && source.getDirectEntity() instanceof MagicSummon;
    }

    static boolean isIronsSpellDamage(DamageSource source) {
        if (source == null) {
            return false;
        }
        Entity direct = source.getDirectEntity();
        if (direct instanceof MagicSummon) {
            return false;
        }
        if (source instanceof SpellDamageSource) {
            return true;
        }
        if (direct instanceof AbstractMagicProjectile
                || direct instanceof AoeEntity
                || direct instanceof AbstractConeProjectile
                || direct instanceof AbstractShieldEntity) {
            return true;
        }
        return source.typeHolder().unwrapKey()
                .map(k -> "irons_spellbooks".equals(k.location().getNamespace()))
                .orElse(false);
    }

    static void restoreMana(ServerPlayer player, double manaRestoreRatio) {
        if (manaRestoreRatio <= 0.0D) {
            return;
        }
        try {
            MagicData magicData = MagicData.getPlayerMagicData(player);
            if (magicData == null || !AttributeRegistry.MAX_MANA.isPresent()) {
                return;
            }
            double maxMana = player.getAttributeValue(AttributeRegistry.MAX_MANA.get());
            if (maxMana > 0.0D) {
                float delta = (float) Math.min(Math.max(0.0D, maxMana - magicData.getMana()), maxMana * manaRestoreRatio);
                if (delta > 0.0F) {
                    IronsCompat.restoreManaSafely(player, delta);
                }
            }
        } catch (Throwable ignored) {
        }
    }
}
