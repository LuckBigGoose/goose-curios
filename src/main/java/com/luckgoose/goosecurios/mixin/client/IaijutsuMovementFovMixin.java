package com.luckgoose.goosecurios.mixin.client;

import com.luckgoose.goosecurios.client.IaijutsuClientDisplay;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuEventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 寸鞘·明镜见切架刀视野稳像 Mixin：
 * 抵消按住右键横刀格挡减速修饰符对原版 FOV 的缩放拉扯，避免频繁举刀导致画面晃动晕眩。
 */
@Mixin(AbstractClientPlayer.class)
public abstract class IaijutsuMovementFovMixin {

    @Inject(method = "getFieldOfViewModifier", at = @At("RETURN"), cancellable = true, require = 0)
    private void goose_curios$stabilizeGuardFov(CallbackInfoReturnable<Float> cir) {
        if (!IaijutsuClientDisplay.isEquipped()) {
            return;
        }
        AbstractClientPlayer self = (AbstractClientPlayer) (Object) this;
        AttributeInstance inst = self.getAttribute(Attributes.MOVEMENT_SPEED);
        if (inst == null) {
            return;
        }
        AttributeModifier guardMod = inst.getModifier(IaijutsuEventHandler.GUARD_SLOW_UUID);
        if (guardMod == null) {
            return;
        }
        double mult = 1.0D + guardMod.getAmount();
        if (mult <= 0.05D || Math.abs(guardMod.getAmount()) < 1.0E-4D) {
            return;
        }
        float walkSpeed = self.getAbilities().getWalkingSpeed();
        if (walkSpeed <= 1.0E-4F) {
            return;
        }
        double curSpeed = inst.getValue();
        double unguardedSpeed = curSpeed / mult;
        float fovEffectScale = Minecraft.getInstance().options.fovEffectScale().get().floatValue();
        float flyingFactor = self.getAbilities().flying ? 1.1F : 1.0F;
        float delta = (float) ((unguardedSpeed - curSpeed) / (2.0D * walkSpeed)) * flyingFactor * fovEffectScale;
        cir.setReturnValue(cir.getReturnValue() + delta);
    }
}
