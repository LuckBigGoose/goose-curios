package com.luckgoose.goosecurios.mixin.client;

import com.luckgoose.goosecurios.combat.CombatStyle;
import com.luckgoose.goosecurios.compat.playbook.PlaybookQuickSwapHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 【千面变奏 · 切招无前摇（白刃第一人称抬手归位）】：
 * 仅在手持真实近战武器且处于白刃瞬切充能态时将抬升高度拉满，同时在 {@code tick} 首尾兜底防止首帧下沉闪烁。
 */
@Mixin(ItemInHandRenderer.class)
public abstract class PlaybookItemInHandQuickSwapMixin {

    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    private ItemStack mainHandItem;

    @Shadow
    private float mainHandHeight;

    @Shadow
    private float oMainHandHeight;

    @Inject(method = "tick", at = @At("HEAD"))
    private void goose_curios$primeMeleeBeforeHandTick(CallbackInfo ci) {
        LocalPlayer player = this.minecraft.player;
        if (player == null || player.isHandsBusy()) {
            return;
        }
        ItemStack currentMain = player.getMainHandItem();
        if (!ItemStack.isSameItem(this.mainHandItem, currentMain)
                && PlaybookQuickSwapHooks.isQuickSwapReady(player, CombatStyle.VANILLA_MELEE)
                && PlaybookQuickSwapHooks.isValidMeleeQuickSwapItem(currentMain)) {
            PlaybookQuickSwapHooks.onPlayerMainHandSwap(player);
            this.mainHandItem = currentMain;
            this.mainHandHeight = 1.0F;
            this.oMainHandHeight = 1.0F;
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void goose_curios$snapMainHandHeightOnQuickSwap(CallbackInfo ci) {
        if (!PlaybookQuickSwapHooks.hasAnyClientMeleePrime()) {
            return;
        }
        LocalPlayer player = this.minecraft.player;
        if (player == null || player.isHandsBusy()) {
            return;
        }
        if (PlaybookQuickSwapHooks.hasActiveMeleePrime(player)) {
            ItemStack currentMain = player.getMainHandItem();
            if (PlaybookQuickSwapHooks.isValidMeleeQuickSwapItem(currentMain)
                    && player.getAttackStrengthScale(1.0F) >= 1.0F) {
                this.mainHandItem = currentMain;
                this.mainHandHeight = 1.0F;
                this.oMainHandHeight = 1.0F;
            }
        }
    }
}
