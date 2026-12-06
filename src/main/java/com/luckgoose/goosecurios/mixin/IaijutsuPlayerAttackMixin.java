package com.luckgoose.goosecurios.mixin;

import com.luckgoose.goosecurios.compat.slashblade.IaijutsuPenetrationHandler;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 零 {@code @Redirect} 冲突的 {@link Player} 保护与近战兜底钩子：
 * <ul>
 *   <li>{@code hurt}：保护创造/旁观模式玩家不被任何反击 SA 穿透标签误伤</li>
 *   <li>{@code attack}：兼容旧版拔刀剑或附属直接经由 {@code Player.attack} 发起的反击 SA 近战斩击</li>
 * </ul>
 */
@Mixin(Player.class)
public abstract class IaijutsuPlayerAttackMixin {

    @Inject(method = "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z", at = @At("HEAD"))
    private void goose_curios$protectCreativeHurtHead(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        IaijutsuPenetrationHandler.onPlayerHurtHead((Player) (Object) this, source);
    }

    @Inject(method = "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z", at = @At("RETURN"))
    private void goose_curios$protectCreativeHurtReturn(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        IaijutsuPenetrationHandler.onPlayerHurtReturn((Player) (Object) this);
    }

    @Inject(
            method = "attack(Lnet/minecraft/world/entity/Entity;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/Entity;isAttackable()Z"
            )
    )
    private void goose_curios$onPlayerAttackHead(Entity target, CallbackInfo ci) {
        IaijutsuPenetrationHandler.onPlayerAttackHead((Player) (Object) this, target);
    }

    @Inject(method = "attack(Lnet/minecraft/world/entity/Entity;)V", at = @At("RETURN"))
    private void goose_curios$onPlayerAttackReturn(Entity target, CallbackInfo ci) {
        IaijutsuPenetrationHandler.onPlayerAttackReturn((Player) (Object) this);
    }
}
