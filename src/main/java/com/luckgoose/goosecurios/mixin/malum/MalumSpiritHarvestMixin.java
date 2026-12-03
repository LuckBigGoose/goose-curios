package com.luckgoose.goosecurios.mixin.malum;

import com.luckgoose.goosecurios.compat.malum.UndertakerHooks;
import com.sammy.malum.core.handlers.SpiritHarvestHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 宿命代价【饥渴灵枢】：佩戴葬仪师的提灯时，精魂不再作为物品栏/精魂袋材料入包，但完整保留灵灾装备精魂回收被动响应。
 */
@Pseudo
@Mixin(value = SpiritHarvestHandler.class, remap = false)
public abstract class MalumSpiritHarvestMixin {

    @Inject(method = "pickupSpirit", at = @At("HEAD"), cancellable = true)
    private static void gooseCurios$interceptPickupSpirit(LivingEntity collector, ItemStack stack, CallbackInfo ci) {
        if (UndertakerHooks.onMalumPickupSpirit(collector, stack)) {
            ci.cancel();
        }
    }

    @Inject(method = "spawnSpiritsOnDeath", at = @At("HEAD"), cancellable = true)
    private static void gooseCurios$interceptDeathSpirits(LivingDeathEvent event, CallbackInfo ci) {
        if (UndertakerHooks.onMalumSpawnSpiritsOnDeath(event)) {
            ci.cancel();
        }
    }
}
