package com.luckgoose.goosecurios.mixin.irons;

import com.luckgoose.goosecurios.compat.irons.BookburnerHooks;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.util.TooltipsUtils;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 客户端法术详情面板同步：使重写了 {@code getEffectiveCastTime} 的读条法术（如「地狱浮现」「炽焰斩击」「神圣打击」「践踏」）
 * 在法术书、卷轴与注入武器（如地狱战镰）的悬浮提示中也正确显示为瞬发。
 */
@Pseudo
@Mixin(value = TooltipsUtils.class, remap = false)
public abstract class IronsTooltipsUtilsMixin {

    @Redirect(
            method = {"formatActiveSpellTooltip", "formatScrollTooltip"},
            at = @At(
                    value = "INVOKE",
                    target = "Lio/redspace/ironsspellbooks/api/spells/AbstractSpell;getEffectiveCastTime(ILnet/minecraft/world/entity/LivingEntity;)I"
            ),
            require = 0
    )
    private static int goose_curios$redirectTooltipEffectiveCastTime(AbstractSpell spell, int spellLevel, LivingEntity entity) {
        if (spell.getCastType() == CastType.LONG && BookburnerHooks.isInstantCastActive(entity)) {
            return 0;
        }
        return spell.getEffectiveCastTime(spellLevel, entity);
    }
}
