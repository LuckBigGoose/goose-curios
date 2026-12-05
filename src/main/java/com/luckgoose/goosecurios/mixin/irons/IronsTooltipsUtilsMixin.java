package com.luckgoose.goosecurios.mixin.irons;

import com.luckgoose.goosecurios.compat.irons.BookburnerHooks;
import com.luckgoose.goosecurios.compat.irons.BookburnerState;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.util.TooltipsUtils;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 客户端法术详情面板同步：使需吟唱铁魔法（含重写 {@code getEffectiveCastTime} 的子类）
 * 在法术书、卷轴与注入武器的悬浮提示中正确显示为瞬发。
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

    @Redirect(
            method = {"formatActiveSpellTooltip", "formatScrollTooltip"},
            at = @At(
                    value = "INVOKE",
                    target = "Lio/redspace/ironsspellbooks/util/TooltipsUtils;getCastTimeComponent(Lio/redspace/ironsspellbooks/api/spells/CastType;Ljava/lang/String;)Lnet/minecraft/network/chat/MutableComponent;"
            ),
            require = 0
    )
    private static MutableComponent goose_curios$showInstantCastTooltip(CastType castType, String castTime) {
        if (castType == CastType.LONG && BookburnerState.isClientLocalEquipped()) {
            return TooltipsUtils.getCastTimeComponent(CastType.INSTANT, castTime);
        }
        return TooltipsUtils.getCastTimeComponent(castType, castTime);
    }
}
