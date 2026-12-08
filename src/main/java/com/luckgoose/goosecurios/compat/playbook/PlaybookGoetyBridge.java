package com.luckgoose.goosecurios.compat.playbook;

import com.Polarice3.Goety.api.entities.IOwned;
import com.Polarice3.Goety.api.items.magic.IWand;
import com.Polarice3.Goety.api.magic.ISpell;
import com.Polarice3.Goety.api.magic.ISummonSpell;
import com.Polarice3.Goety.common.events.spell.CastMagicEvent;
import com.Polarice3.Goety.common.events.spell.CastingMagicEvent;
import com.Polarice3.Goety.utils.ModDamageSource;
import com.Polarice3.Goety.utils.SEHelper;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 诡厄巫法隔离桥接类（仅在确认加载 {@code goety} 时类加载）。
 */
final class PlaybookGoetyBridge {

    private static final Map<UUID, Long> RECENT_CAST_TICK = new ConcurrentHashMap<>();

    private PlaybookGoetyBridge() {
    }

    static void registerEvents() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false,
                CastMagicEvent.class, PlaybookGoetyBridge::onCastMagic);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false,
                CastingMagicEvent.class, PlaybookGoetyBridge::onCastingMagic);
    }

    private static void onCastMagic(CastMagicEvent event) {
        recordIfCombatSpell(event.getEntity(), event.getSpell());
    }

    private static void onCastingMagic(CastingMagicEvent event) {
        recordIfCombatSpell(event.getEntity(), event.getSpell());
    }

    private static void recordIfCombatSpell(LivingEntity caster, ISpell spell) {
        if (!(caster instanceof ServerPlayer player) || spell == null || spell instanceof ISummonSpell) {
            return;
        }
        if (PlaybookState.isServerEquipped(player.getUUID())) {
            RECENT_CAST_TICK.put(player.getUUID(), player.level().getGameTime());
        }
    }

    static void clearPlayer(UUID playerUuid) {
        RECENT_CAST_TICK.remove(playerUuid);
    }

    static void clearAll() {
        RECENT_CAST_TICK.clear();
    }

    static boolean isGoetyWandItem(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getItem() instanceof IWand;
    }

    static boolean isSummonOrOwnedDamage(DamageSource source) {
        if (source == null) {
            return false;
        }
        if (source.is(ModDamageSource.SUMMON) || source.is(ModDamageSource.LOOT_EXPLODE_OWNED)) {
            return true;
        }
        return source.getDirectEntity() instanceof IOwned;
    }

    static boolean isGoetySpellDamage(ServerPlayer player, DamageSource source, long nowTick) {
        if (source == null || isSummonOrOwnedDamage(source)) {
            return false;
        }
        Entity direct = source.getDirectEntity();
        if (direct instanceof LivingEntity && direct != player) {
            return false;
        }
        if (source instanceof ModDamageSource) {
            return !ModDamageSource.physicalAttacks(source);
        }
        boolean goetyDamageNamespace = source.typeHolder().unwrapKey()
                .map(k -> {
                    String ns = k.location().getNamespace();
                    String path = k.location().getPath();
                    return (ns.startsWith("goety")) && !path.contains("summon");
                })
                .orElse(false);
        if (goetyDamageNamespace) {
            return true;
        }
        if (direct != null && direct != player) {
            ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(direct.getType());
            if (key != null && key.getNamespace().startsWith("goety")) {
                return true;
            }
        }
        if (source.is(DamageTypeTags.WITCH_RESISTANT_TO)) {
            long lastCast = RECENT_CAST_TICK.getOrDefault(player.getUUID(), -10000L);
            return (nowTick - lastCast) >= 0L && (nowTick - lastCast) <= 5L;
        }
        return false;
    }

    static void restoreSoulEnergy(ServerPlayer player, int amount) {
        if (amount <= 0) {
            return;
        }
        try {
            SEHelper.increaseSouls(player, amount);
        } catch (Throwable ignored) {
        }
    }
}
