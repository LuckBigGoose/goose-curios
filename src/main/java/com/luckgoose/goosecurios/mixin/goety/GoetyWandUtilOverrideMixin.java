package com.luckgoose.goosecurios.mixin.goety;

import com.Polarice3.Goety.utils.WandUtil;
import com.luckgoose.goosecurios.event.NineCalamitiesVolleyManager;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 九魔·九厄副魔杖代施法上下文代理：
 * 在悬浮副魔杖执行 {@code SpellResult} 期间，使 {@link WandUtil#findWand(LivingEntity)} 返回当前副魔杖，
 * 从而让 {@code WandUtil.findFocus / enchantedFocus / getLevels} 精准读取副魔杖自身的聚晶与附魔，无需篡改玩家手槽。
 */
@Pseudo
@Mixin(WandUtil.class)
public abstract class GoetyWandUtilOverrideMixin {

    @Inject(method = "findWand", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void goose_curios$overrideFindWand(LivingEntity entity, CallbackInfoReturnable<ItemStack> cir) {
        ItemStack overridden = NineCalamitiesVolleyManager.getOverriddenWand(entity);
        if (!overridden.isEmpty()) {
            cir.setReturnValue(overridden);
        }
    }

    @Inject(method = "findWandOnHand", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void goose_curios$overrideFindWandOnHand(LivingEntity entity, InteractionHand hand,
                                                            CallbackInfoReturnable<ItemStack> cir) {
        ItemStack overridden = NineCalamitiesVolleyManager.getOverriddenWand(entity);
        if (!overridden.isEmpty()) {
            cir.setReturnValue(overridden);
        }
    }
}
