package com.luckgoose.goosecurios.mixin.irons;

import com.luckgoose.goosecurios.compat.irons.BookburnerHooks;
import com.luckgoose.goosecurios.compat.irons.BookburnerState;
import com.luckgoose.goosecurios.compat.irons.IronsBookburnerTooltipHelper;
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
 * 客户端法术详情面板同步：佩戴焚书者的舌钉时，在卷轴、法术书、法杖与灌注武器上
 * 标明需吟唱法术的有效吟唱时间与增伤（满值特殊高亮），并对非吟唱法术标明减伤。
 * <p>
 * 仅使用不绑定外层方法参数列表的 {@code @Redirect}，避免在不同版本 Iron's Spells（3.1.x / 3.4.x / 3.15+）
 * 变更 {@code formatActiveSpellTooltip} / {@code formatScrollTooltip} 签名时触发 {@code InvalidInjectionException}。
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
        if (BookburnerState.isClientLocalEquipped()) {
            IronsBookburnerTooltipHelper.recordCastTimeContext(spell, spellLevel, entity);
        }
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
        if (!BookburnerState.isClientLocalEquipped()) {
            IronsBookburnerTooltipHelper.clearCastTimeContext();
            return TooltipsUtils.getCastTimeComponent(castType, castTime);
        }
        return IronsBookburnerTooltipHelper.formatCapturedCastTime(castType, castTime);
    }
}
