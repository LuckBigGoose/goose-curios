package com.luckgoose.goosecurios.mixin.tacz;

import com.luckgoose.goosecurios.combat.CombatStyle;
import com.luckgoose.goosecurios.compat.playbook.PlaybookQuickSwapHooks;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ShootResult;
import com.tacz.guns.client.gameplay.LocalPlayerDataHolder;
import com.tacz.guns.client.gameplay.LocalPlayerShoot;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Predicate;

/**
 * 【千面变奏 · 切招无前摇（火器客户端零延迟击发与乐观消耗）】：
 * <ul>
 *   <li>仅解开拔枪相关的状态锁，严格保留射击锁（{@code SHOOT_LOCKED_CONDITION}）、换弹、拉栓与刺刀近战冷却；</li>
 *   <li>仅在本次开火确实跳过拔枪前摇且返回 {@link ShootResult#SUCCESS} 时才乐观消耗客户端瞬切资格。</li>
 * </ul>
 */
@Pseudo
@Mixin(value = LocalPlayerShoot.class, remap = false)
public abstract class TaczLocalPlayerShootMixin {

    @Shadow
    @Final
    private static Predicate<IGunOperator> SHOOT_LOCKED_CONDITION;

    @Shadow
    @Final
    private LocalPlayerDataHolder data;

    @Shadow
    @Final
    private LocalPlayer player;

    @Unique
    private static final ThreadLocal<Boolean> GOOSE_CURIOS$CLIENT_SKIPPED_DRAW = new ThreadLocal<>();

    @Inject(method = "shoot", at = @At("HEAD"), require = 0)
    private void goose_curios$releaseDrawLockBeforeShoot(CallbackInfoReturnable<ShootResult> cir) {
        GOOSE_CURIOS$CLIENT_SKIPPED_DRAW.remove();
        if (this.player == null || !PlaybookQuickSwapHooks.isQuickSwapReady(this.player, CombatStyle.TACZ)) {
            return;
        }
        boolean withinQuickDraw = PlaybookQuickSwapHooks.isClientWithinTaczQuickDrawWindow();
        if (withinQuickDraw) {
            GOOSE_CURIOS$CLIENT_SKIPPED_DRAW.set(Boolean.TRUE);
        }
        if (this.data.clientStateLock
                && this.data.lockedCondition != null
                && this.data.lockedCondition != SHOOT_LOCKED_CONDITION) {
            IGunOperator operator = IGunOperator.fromLivingEntity(this.player);
            boolean drawInProgress = withinQuickDraw || operator.getSynDrawCoolDown() > 0L;
            if (drawInProgress
                    && !operator.getSynReloadState().getStateType().isReloading()
                    && !operator.getSynIsBolting()
                    && operator.getSynMeleeCoolDown() <= 0L) {
                this.data.clientStateLock = false;
                this.data.lockedCondition = null;
                GOOSE_CURIOS$CLIENT_SKIPPED_DRAW.set(Boolean.TRUE);
            }
        }
    }

    @Redirect(
            method = "shoot",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/tacz/guns/api/entity/IGunOperator;getSynDrawCoolDown()J"
            ),
            require = 0
    )
    private long goose_curios$bypassClientSynDrawCooldown(IGunOperator operator) {
        long synDrawCd = operator.getSynDrawCoolDown();
        if (synDrawCd > 0L && PlaybookQuickSwapHooks.isQuickSwapReady(this.player, CombatStyle.TACZ)) {
            GOOSE_CURIOS$CLIENT_SKIPPED_DRAW.set(Boolean.TRUE);
            return 0L;
        }
        return synDrawCd;
    }

    @Inject(method = "shoot", at = @At("RETURN"), require = 0)
    private void goose_curios$consumeClientQuickSwapOnShoot(CallbackInfoReturnable<ShootResult> cir) {
        Boolean skippedDraw = GOOSE_CURIOS$CLIENT_SKIPPED_DRAW.get();
        GOOSE_CURIOS$CLIENT_SKIPPED_DRAW.remove();
        if (Boolean.TRUE.equals(skippedDraw) && cir.getReturnValue() == ShootResult.SUCCESS) {
            PlaybookQuickSwapHooks.consumeQuickSwap(this.player, CombatStyle.TACZ);
            PlaybookQuickSwapHooks.clearClientTaczQuickDraw();
        }
    }
}
