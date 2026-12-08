package com.luckgoose.goosecurios.mixin.slashblade;

import com.luckgoose.goosecurios.combat.CombatStyle;
import com.luckgoose.goosecurios.compat.playbook.PlaybookQuickSwapHooks;
import mods.flammpfeil.slashblade.capability.slashblade.ISlashBladeState;
import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import mods.flammpfeil.slashblade.item.SwordType;
import mods.flammpfeil.slashblade.registry.ComboStateRegistry;
import mods.flammpfeil.slashblade.registry.SlashArtsRegistry;
import mods.flammpfeil.slashblade.registry.combo.ComboState;
import mods.flammpfeil.slashblade.slasharts.SlashArts;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;
import java.util.Objects;

/**
 * 【千面变奏 · 切招无前摇（居合 - 拔刀剑 SA 右键瞬蓄）】：
 * <ul>
 *   <li>切招进入居合且未佩戴「寸鞘·明镜见切」时，按下右键直接进入蓄力而不触发普通 {@code progressCombo} 斩击，
 *       避免平砍抢先翻转当前流派导致松手 SA 失效，也不在按下时提前推进 {@code useItemRemaining} 防止按久越过 Jackpot 完美窗口；</li>
 *   <li>松手时仅当真实按住时间短于满蓄时间（{@code realElapsed < fullCharge}）才直接补齐至精确 {@code Jackpot} 点位并消耗瞬切；
 *       手动蓄满再松手绝不误耗瞬切资格。</li>
 * </ul>
 */
@Pseudo
@Mixin(ItemSlashBlade.class)
public abstract class SlashBladeQuickSaMixin {

    @Unique
    private static final ThreadLocal<Boolean> GOOSE_CURIOS$SA_RELEASE_BOOSTED = new ThreadLocal<>();

    @Unique
    private static final ThreadLocal<Long> GOOSE_CURIOS$BEFORE_ACTION_TIME = new ThreadLocal<>();

    @Unique
    private static final ThreadLocal<ResourceLocation> GOOSE_CURIOS$BEFORE_COMBO = new ThreadLocal<>();

    @Inject(method = "use", at = @At("HEAD"), cancellable = true, require = 0)
    private void goose_curios$enterQuickSaChargeWithoutComboSlash(Level level, Player player, InteractionHand hand,
                                                                  CallbackInfoReturnable<InteractionResultHolder<ItemStack>> cir) {
        if (player == null) {
            return;
        }
        if (hand == InteractionHand.OFF_HAND && !(player.getMainHandItem().getItem() instanceof ItemSlashBlade)) {
            return;
        }
        if (PlaybookQuickSwapHooks.isIaijutsuBlockingSlashBlade(player)
                || !PlaybookQuickSwapHooks.isQuickSwapReady(player, CombatStyle.SLASHBLADE)) {
            return;
        }
        ItemStack stack = player.getItemInHand(hand);
        ISlashBladeState state = stack.getCapability(ItemSlashBlade.BLADESTATE).orElse(null);
        if (!goose_curios$canTriggerQuickSa(state, stack, player)) {
            return;
        }
        player.startUsingItem(hand);
        cir.setReturnValue(InteractionResultHolder.consume(stack));
    }

    @ModifyVariable(method = "releaseUsing", at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
    private int goose_curios$instantSaOnRelease(int timeLeft, ItemStack stack, Level level,
                                                LivingEntity entity, int originalTimeLeft) {
        GOOSE_CURIOS$SA_RELEASE_BOOSTED.remove();
        GOOSE_CURIOS$BEFORE_ACTION_TIME.remove();
        GOOSE_CURIOS$BEFORE_COMBO.remove();
        if (!(entity instanceof Player player)
                || PlaybookQuickSwapHooks.isIaijutsuBlockingSlashBlade(player)
                || !PlaybookQuickSwapHooks.isQuickSwapReady(player, CombatStyle.SLASHBLADE)) {
            return timeLeft;
        }
        ISlashBladeState state = stack.getCapability(ItemSlashBlade.BLADESTATE).orElse(null);
        if (!goose_curios$canTriggerQuickSa(state, stack, player)) {
            return timeLeft;
        }
        int useDuration = ((ItemSlashBlade) (Object) this).getUseDuration(stack);
        int realElapsed = Math.max(0, useDuration - timeLeft);
        int fullCharge = Math.max(3, state.getFullChargeTicks(player));
        if (realElapsed >= fullCharge) {
            // 玩家已手动蓄满，无需跳过前摇，保留瞬切资格
            return timeLeft;
        }
        GOOSE_CURIOS$SA_RELEASE_BOOSTED.set(Boolean.TRUE);
        GOOSE_CURIOS$BEFORE_ACTION_TIME.set(state.getLastActionTime());
        GOOSE_CURIOS$BEFORE_COMBO.set(state.getComboSeq());
        // 精确落入 [fullCharge, fullCharge + justSpan) 的 Jackpot 完美窗口
        return useDuration - fullCharge;
    }

    @Inject(method = "releaseUsing", at = @At("RETURN"), require = 0)
    private void goose_curios$consumeQuickSwapAfterSaRelease(ItemStack stack, Level level,
                                                             LivingEntity entity, int timeLeft, CallbackInfo ci) {
        Boolean boosted = GOOSE_CURIOS$SA_RELEASE_BOOSTED.get();
        if (!Boolean.TRUE.equals(boosted)) {
            return;
        }
        Long beforeTime = GOOSE_CURIOS$BEFORE_ACTION_TIME.get();
        ResourceLocation beforeCombo = GOOSE_CURIOS$BEFORE_COMBO.get();
        GOOSE_CURIOS$SA_RELEASE_BOOSTED.remove();
        GOOSE_CURIOS$BEFORE_ACTION_TIME.remove();
        GOOSE_CURIOS$BEFORE_COMBO.remove();
        if (!(entity instanceof Player player)) {
            return;
        }
        if (level.isClientSide()) {
            PlaybookQuickSwapHooks.consumeQuickSwap(player, CombatStyle.SLASHBLADE);
            return;
        }
        ISlashBladeState state = stack.getCapability(ItemSlashBlade.BLADESTATE).orElse(null);
        if (state != null) {
            ResourceLocation afterCombo = state.getComboSeq();
            boolean changedAction = (beforeTime != null && state.getLastActionTime() != beforeTime)
                    || !Objects.equals(afterCombo, beforeCombo);
            if (changedAction && afterCombo != null && !afterCombo.equals(ComboStateRegistry.NONE.getId())) {
                PlaybookQuickSwapHooks.consumeQuickSwap(player, CombatStyle.SLASHBLADE);
            }
        }
    }

    @Unique
    private static boolean goose_curios$canTriggerQuickSa(ISlashBladeState state, ItemStack stack, LivingEntity entity) {
        if (state == null || state.isBroken() || state.isSealed()
                || !SwordType.from(stack).contains(SwordType.ENCHANTED)) {
            return false;
        }
        ResourceLocation saKey = state.getSlashArtsKey();
        if (saKey == null || saKey.equals(SlashArtsRegistry.NONE.getId())) {
            return false;
        }
        SlashArts arts = state.getSlashArts();
        if (arts == null || arts == SlashArtsRegistry.NONE.get()) {
            return false;
        }
        Map.Entry<Integer, ResourceLocation> currentLoc = state.resolvCurrentComboStateTicks(entity);
        ResourceLocation currentId = currentLoc.getValue();
        ComboState current = ComboStateRegistry.REGISTRY.get().getValue(currentId);
        if (current == null) {
            return false;
        }
        ResourceLocation noneCombo = ComboStateRegistry.NONE.getId();
        return noneCombo.equals(currentId) || !currentId.equals(current.getNext(entity));
    }
}
