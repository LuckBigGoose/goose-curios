package com.luckgoose.goosecurios.mixin.tacz;

import com.luckgoose.goosecurios.combat.CombatStyle;
import com.luckgoose.goosecurios.compat.playbook.PlaybookQuickSwapHooks;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.client.animation.statemachine.LuaAnimationStateMachine;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.client.animation.statemachine.GunAnimationStateContext;
import com.tacz.guns.client.gameplay.LocalPlayerDataHolder;
import com.tacz.guns.client.gameplay.LocalPlayerDraw;
import com.tacz.guns.client.sound.SoundPlayManager;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 【千面变奏 · 切招无前摇（火器客户端拔枪解锁与同步状态机初始化）】：
 * 切枪进入火器且满足千面戏谱瞬切资格时：
 * <ul>
 *   <li>跳过旧枪 {@code doPutAway} 延迟与异步收枪音（仍安全退出旧枪动画状态机）；</li>
 *   <li>主线程同步初始化新枪动画状态机，彻底消除异步 {@code drawFuture} 延迟执行 {@code stopPlayGunSound()} 截断首枪音效/重置动画的问题；</li>
 *   <li>登记客户端真实拔枪窗口时长，供 {@link TaczLocalPlayerShootMixin} 精准判断是否真正跳过了拔枪前摇。</li>
 * </ul>
 */
@Pseudo
@Mixin(value = LocalPlayerDraw.class, remap = false)
public abstract class TaczLocalPlayerDrawMixin {

    @Shadow
    @Final
    private LocalPlayerDataHolder data;

    @Shadow
    @Final
    private LocalPlayer player;

    @Inject(method = "getDrawTime", at = @At("HEAD"), cancellable = true, require = 0)
    private void goose_curios$zeroPutAwayDelayOnQuickSwap(ItemStack lastItem, IGun lastGun, long drawTime,
                                                          CallbackInfoReturnable<Long> cir) {
        if (this.player != null
                && IGun.getIGunOrNull(this.player.getMainHandItem()) != null
                && PlaybookQuickSwapHooks.isQuickSwapReady(this.player, CombatStyle.TACZ)) {
            this.data.clientDrawTimestamp = System.currentTimeMillis();
            cir.setReturnValue(0L);
        }
    }

    @Inject(method = "doPutAway", at = @At("HEAD"), cancellable = true, require = 0)
    private void goose_curios$skipPutAwayOnQuickSwap(ItemStack lastItem, IGun lastGun, long putAwayTime,
                                                     CallbackInfo ci) {
        if (this.player != null
                && IGun.getIGunOrNull(this.player.getMainHandItem()) != null
                && PlaybookQuickSwapHooks.isQuickSwapReady(this.player, CombatStyle.TACZ)) {
            if (lastGun != null && lastItem != null && !lastItem.isEmpty()) {
                TimelessAPI.getGunDisplay(lastItem).ifPresent(display -> {
                    LuaAnimationStateMachine<GunAnimationStateContext> sm = display.getAnimationStateMachine();
                    if (sm != null && sm.isInitialized()) {
                        sm.exit();
                    }
                });
            }
            ci.cancel();
        }
    }

    @Inject(method = "doDraw", at = @At("HEAD"), cancellable = true, require = 0)
    private void goose_curios$syncDrawAnimationOnQuickSwap(ItemStack currentItem, long putAwayTime,
                                                           CallbackInfo ci) {
        if (this.player != null
                && IGun.getIGunOrNull(currentItem) != null
                && PlaybookQuickSwapHooks.isQuickSwapReady(this.player, CombatStyle.TACZ)) {
            if (this.data.drawFuture != null) {
                this.data.drawFuture.cancel(false);
                this.data.drawFuture = null;
            }
            TimelessAPI.getGunDisplay(currentItem).ifPresent(display -> {
                LuaAnimationStateMachine<GunAnimationStateContext> sm = display.getAnimationStateMachine();
                if (sm == null) {
                    return;
                }
                if (sm.isInitialized()) {
                    sm.exit();
                }
                GunAnimationStateContext context = new GunAnimationStateContext();
                context.setCurrentGunItem(currentItem);
                sm.setContext(context);
                sm.initialize();
                SoundPlayManager.stopPlayGunSound();
                sm.trigger("draw");
            });
            ci.cancel();
        }
    }

    @Inject(method = "draw", at = @At("TAIL"), require = 0)
    private void goose_curios$unlockDrawStateOnQuickSwap(ItemStack lastItem, CallbackInfo ci) {
        if (this.player == null) {
            return;
        }
        ItemStack currentItem = this.player.getMainHandItem();
        IGun currentGun = IGun.getIGunOrNull(currentItem);
        if (currentGun != null && PlaybookQuickSwapHooks.isQuickSwapReady(this.player, CombatStyle.TACZ)) {
            this.data.clientStateLock = false;
            this.data.lockedCondition = null;
            this.data.clientDrawTimestamp = 0L;
            long expectedDrawMs = goose_curios$estimateDrawDurationMs(lastItem, currentItem, currentGun);
            if (expectedDrawMs > 0L) {
                PlaybookQuickSwapHooks.markClientTaczQuickDraw(expectedDrawMs);
            } else {
                PlaybookQuickSwapHooks.clearClientTaczQuickDraw();
            }
        } else {
            PlaybookQuickSwapHooks.clearClientTaczQuickDraw();
        }
    }

    @Unique
    private static long goose_curios$estimateDrawDurationMs(ItemStack lastItem, ItemStack currentItem, IGun currentGun) {
        float drawTimeS = TimelessAPI.getCommonGunIndex(currentGun.getGunId(currentItem))
                .map(index -> index.getGunData().getDrawTime())
                .orElse(0.6F);
        float putAwayTimeS = 0.0F;
        IGun lastGun = IGun.getIGunOrNull(lastItem);
        if (lastGun != null) {
            putAwayTimeS = TimelessAPI.getCommonGunIndex(lastGun.getGunId(lastItem))
                    .map(index -> index.getGunData().getPutAwayTime())
                    .orElse(0.0F);
        }
        float totalSeconds = Math.max(0.0F, drawTimeS) + Math.max(0.0F, putAwayTimeS);
        return (long) Math.ceil(totalSeconds * 1000.0F);
    }
}
