package com.luckgoose.goosecurios.mixin.irons;

import com.luckgoose.goosecurios.compat.irons.BookburnerHooks;
import com.luckgoose.goosecurios.compat.irons.IronsBookburnerBridge;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.capabilities.magic.PlayerCooldowns;
import io.redspace.ironsspellbooks.item.CastingItem;
import io.redspace.ironsspellbooks.player.ClientMagicData;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 客户端法杖/施法物品冷却放行：允许佩戴焚书者的舌钉时右键直接使用仍在冷却中的法术。
 */
@Pseudo
@Mixin(CastingItem.class)
public abstract class IronsCastingItemMixin {

    @Redirect(
            method = "use",
            at = @At(
                    value = "INVOKE",
                    target = "Lio/redspace/ironsspellbooks/capabilities/magic/PlayerCooldowns;isOnCooldown(Lio/redspace/ironsspellbooks/api/spells/AbstractSpell;)Z",
                    remap = false
            ),
            require = 0
    )
    private boolean goose_curios$allowClientStaffCooldownCast(PlayerCooldowns cooldowns, AbstractSpell spell,
                                                              Level level, Player player, InteractionHand hand) {
        if (BookburnerHooks.isInstantCastActive(player)) {
            return IronsBookburnerBridge.shouldRejectClientCooldownBorrow(
                    cooldowns, ClientMagicData.getRecasts(), null, spell, player);
        }
        return cooldowns.isOnCooldown(spell);
    }
}
