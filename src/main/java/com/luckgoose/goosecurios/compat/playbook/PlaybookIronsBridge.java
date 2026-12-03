package com.luckgoose.goosecurios.compat.playbook;

import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.capabilities.magic.CooldownInstance;
import io.redspace.ironsspellbooks.capabilities.magic.PlayerCooldowns;
import io.redspace.ironsspellbooks.damage.SpellDamageSource;
import io.redspace.ironsspellbooks.entity.mobs.MagicSummon;
import io.redspace.ironsspellbooks.network.ClientboundSyncMana;
import io.redspace.ironsspellbooks.setup.Messages;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;

import java.util.Iterator;
import java.util.Map;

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
        if (source == null || source.getDirectEntity() instanceof MagicSummon) {
            return false;
        }
        if (source instanceof SpellDamageSource) {
            return true;
        }
        return source.typeHolder().unwrapKey()
                .map(k -> "irons_spellbooks".equals(k.location().getNamespace()))
                .orElse(false);
    }

    static void applyFinaleReward(ServerPlayer player, double manaRestoreRatio, double cooldownReductionRatio) {
        try {
            MagicData magicData = MagicData.getPlayerMagicData(player);
            if (magicData == null) {
                return;
            }

            if (manaRestoreRatio > 0.0D && AttributeRegistry.MAX_MANA.isPresent()) {
                double maxMana = player.getAttributeValue(AttributeRegistry.MAX_MANA.get());
                if (maxMana > 0.0D) {
                    float restored = (float) Math.min(maxMana, magicData.getMana() + maxMana * manaRestoreRatio);
                    magicData.setMana(restored);
                    Messages.sendToPlayer(new ClientboundSyncMana(magicData), player);
                }
            }

            if (cooldownReductionRatio > 0.0D) {
                PlayerCooldowns cooldowns = magicData.getPlayerCooldowns();
                Map<String, CooldownInstance> map = cooldowns.getSpellCooldowns();
                if (map != null && !map.isEmpty()) {
                    boolean changed = false;
                    Iterator<Map.Entry<String, CooldownInstance>> it = map.entrySet().iterator();
                    while (it.hasNext()) {
                        CooldownInstance inst = it.next().getValue();
                        int rem = inst.getCooldownRemaining();
                        if (rem <= 0) {
                            continue;
                        }
                        int cut = Math.max(1, (int) Math.round(rem * cooldownReductionRatio));
                        if (cooldowns.decrementCooldown(inst, cut)) {
                            it.remove();
                        }
                        changed = true;
                    }
                    if (changed) {
                        cooldowns.syncToPlayer(player);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }
}
