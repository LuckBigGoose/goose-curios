package com.luckgoose.goosecurios.mixin.irons;

import com.luckgoose.goosecurios.compat.irons.BookburnerHooks;
import com.luckgoose.goosecurios.compat.irons.IronsCompat;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.CastType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 【无声渎神 & 零距殉爆】：
 * <ul>
 *   <li>拦截 {@code AbstractSpell#getEffectiveCastTime} 及 {@code attemptInitiateCast} 内的虚方法调用点，
 *       确保「地狱浮现 (Raise Hell)」「炽焰斩击」「神圣打击」「践踏」「投矛」等直接重写了
 *       {@code getEffectiveCastTime} 的子类法术同样 100% 强制 0 秒瞬发；</li>
 *   <li>在 {@code onCast} 入口校验目标锁定类法术（如枯萎术、迟缓、念力等），超出最大有效射程时直接消散失效。</li>
 * </ul>
 */
@Pseudo
@Mixin(value = AbstractSpell.class, remap = false)
public abstract class IronsAbstractSpellMixin {

    @Shadow
    public abstract CastType getCastType();

    @Inject(method = "getEffectiveCastTime", at = @At("HEAD"), cancellable = true)
    private void goose_curios$forceInstantCast(int spellLevel, LivingEntity entity, CallbackInfoReturnable<Integer> cir) {
        if (this.getCastType() == CastType.LONG && BookburnerHooks.isInstantCastActive(entity)) {
            cir.setReturnValue(0);
        }
    }

    @Redirect(
            method = "attemptInitiateCast",
            at = @At(
                    value = "INVOKE",
                    target = "Lio/redspace/ironsspellbooks/api/spells/AbstractSpell;getEffectiveCastTime(ILnet/minecraft/world/entity/LivingEntity;)I"
            ),
            require = 0
    )
    private int goose_curios$redirectSubclassEffectiveCastTime(AbstractSpell spell, int spellLevel, LivingEntity entity) {
        if (spell.getCastType() == CastType.LONG && BookburnerHooks.isInstantCastActive(entity)) {
            return 0;
        }
        return spell.getEffectiveCastTime(spellLevel, entity);
    }

    @Inject(method = "onCast", at = @At("HEAD"), cancellable = true, require = 0)
    private void goose_curios$dissipateOutOfRangeTargetCast(Level level, int spellLevel, LivingEntity entity,
                                                            CastSource castSource, MagicData playerMagicData,
                                                            CallbackInfo ci) {
        if (IronsCompat.shouldCancelOutOfRangeTargetCast(this, level, entity, playerMagicData)) {
            ci.cancel();
        }
    }
}
