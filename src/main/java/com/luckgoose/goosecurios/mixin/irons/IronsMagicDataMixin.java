package com.luckgoose.goosecurios.mixin.irons;

import com.luckgoose.goosecurios.combat.CombatStyle;
import com.luckgoose.goosecurios.compat.irons.BookburnerHooks;
import com.luckgoose.goosecurios.compat.playbook.PlaybookQuickSwapHooks;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.CastType;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 终极施法时长兜底：即使附属模组或特殊武器自定义施法入口绕过 {@code attemptInitiateCast}，
 * 只要进入 {@code MagicData#initiateCast}，读条法术（{@link CastType#LONG}）一律强制归零瞬发。
 */
@Pseudo
@Mixin(value = MagicData.class, remap = false)
public abstract class IronsMagicDataMixin {

    @Shadow
    private boolean isMob;

    @Shadow
    private ServerPlayer serverPlayer;

    @Shadow
    private int castDuration;

    @Shadow
    private int castDurationRemaining;

    @Inject(method = "initiateCast", at = @At("TAIL"), require = 0)
    private void goose_curios$clampLongCastDurationToZero(AbstractSpell spell, int spellLevel, int requestedDuration,
                                                          CastSource castSource, String castingEquipmentSlot,
                                                          CallbackInfo ci) {
        boolean skippedInAttempt = PlaybookQuickSwapHooks.consumeIronsCastTimeSkipped(this.serverPlayer);
        if (!this.isMob && spell != null && spell.getCastType() == CastType.LONG) {
            if (BookburnerHooks.isInstantCastActive(this.serverPlayer)) {
                this.castDuration = 0;
                this.castDurationRemaining = 0;
            } else if ((skippedInAttempt || requestedDuration > 0)
                    && PlaybookQuickSwapHooks.consumeQuickSwap(this.serverPlayer, CombatStyle.IRONS_SPELLS)) {
                this.castDuration = 0;
                this.castDurationRemaining = 0;
            }
        }
    }
}
