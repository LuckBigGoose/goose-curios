package com.luckgoose.goosecurios.mixin.goety;

import com.Polarice3.Goety.api.magic.IBlockSpell;
import com.Polarice3.Goety.api.magic.IChargingSpell;
import com.Polarice3.Goety.api.magic.ISpell;
import com.Polarice3.Goety.api.magic.ITouchSpell;
import com.Polarice3.Goety.common.items.magic.DarkWand;
import com.Polarice3.Goety.common.magic.SpellStat;
import com.Polarice3.Goety.utils.SEHelper;
import com.luckgoose.goosecurios.combat.CombatStyle;
import com.luckgoose.goosecurios.compat.playbook.PlaybookGoetyBridge;
import com.luckgoose.goosecurios.compat.playbook.PlaybookQuickSwapHooks;
import com.luckgoose.goosecurios.event.NineCalamitiesVolleyManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Goety {@link DarkWand} 统一施法 Mixin：
 * <ol>
 *   <li>【千面变奏 · 切招无前摇】普通读条聚晶首咒瞬发，引导聚晶跳过 {@code castUp} 前摇；</li>
 *   <li>【九魔·九厄 · 浮杖共释】主手施法时合并计算本次最高吟唱时间（含主手），吟唱/引导与完成时同步驱动快捷栏唯一悬浮副魔杖一同释放。</li>
 * </ol>
 */
@Mixin(DarkWand.class)
public abstract class GoetyDarkWandQuickSwapMixin {

    @Redirect(
            method = "use",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/Polarice3/Goety/common/items/magic/DarkWand;isNotInstant(Lcom/Polarice3/Goety/api/magic/ISpell;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;)Z",
                    remap = false
            ),
            require = 0
    )
    private boolean goose_curios$resolveUseIsNotInstant(DarkWand wand, ISpell spell,
                                                        LivingEntity entity, ItemStack stack,
                                                        Level level, Player player, InteractionHand hand) {
        boolean rawNotInstant = wand.isNotInstant(spell, entity, stack);
        if (!NineCalamitiesVolleyManager.isSecondaryCasting()
                && spell != null
                && hand == InteractionHand.MAIN_HAND
                && player.getMainHandItem() == stack
                && wand.notTouch(spell)
                && NineCalamitiesVolleyManager.isVolleyEligible(player)) {
            return NineCalamitiesVolleyManager.handleDarkWandUseIsNotInstant(
                    wand, spell, entity, stack, level, player, rawNotInstant
            );
        }
        boolean notInstant = rawNotInstant;
        if (notInstant && spell != null && !(spell instanceof IChargingSpell) && wand.notTouch(spell)) {
            if (PlaybookQuickSwapHooks.isQuickSwapReady(player, CombatStyle.GOETY_FOCUS)) {
                int requiredSouls = Math.max(0, wand.SoulUse(player, stack));
                boolean hasSouls = player.getAbilities().instabuild
                        || requiredSouls <= 0
                        || SEHelper.getSoulsAmount(player, requiredSouls);
                if (hasSouls && PlaybookQuickSwapHooks.consumeQuickSwap(player, CombatStyle.GOETY_FOCUS)) {
                    notInstant = false;
                }
            }
        }
        return notInstant;
    }

    @Inject(method = "use", at = @At("RETURN"), require = 0)
    private void goose_curios$onDarkWandUseReturn(Level level, Player player, InteractionHand hand,
                                                  CallbackInfoReturnable<InteractionResultHolder<ItemStack>> cir) {
        if (hand == InteractionHand.MAIN_HAND) {
            NineCalamitiesVolleyManager.onDarkWandUseReturn(level, player, player.getMainHandItem());
        }
    }

    @Inject(method = "getUseDuration", at = @At("HEAD"), cancellable = true, require = 0)
    private void goose_curios$overrideUnifiedChantDuration(ItemStack stack, CallbackInfoReturnable<Integer> cir) {
        int overridden = NineCalamitiesVolleyManager.resolveOverriddenUseDuration(stack);
        if (overridden > 0) {
            cir.setReturnValue(overridden);
        }
    }

    @Inject(method = "onUseTick", at = @At("HEAD"), cancellable = true, require = 0)
    private void goose_curios$handleSecondaryOnlyChannelingTick(Level level, LivingEntity entity, ItemStack stack,
                                                                int remainingUseDuration, CallbackInfo ci) {
        if (NineCalamitiesVolleyManager.handleOnUseTickHead(level, entity, stack, remainingUseDuration)) {
            ci.cancel();
        }
    }

    @Redirect(
            method = "onUseTick",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/Polarice3/Goety/common/items/magic/DarkWand;isNotInstant(Lcom/Polarice3/Goety/api/magic/ISpell;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;)Z",
                    remap = false
            ),
            require = 0
    )
    private boolean goose_curios$keepChantingWhenUnified(DarkWand wand, ISpell spell,
                                                         LivingEntity entity, ItemStack stack) {
        if (NineCalamitiesVolleyManager.hasActiveChantSession(entity, stack)) {
            return true;
        }
        return wand.isNotInstant(spell, entity, stack);
    }

    @Redirect(
            method = "onUseTick",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/Polarice3/Goety/api/magic/IChargingSpell;castUp(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;)I",
                    remap = false
            ),
            require = 0
    )
    private int goose_curios$resolveGoetyChargingCastUp(IChargingSpell spell, LivingEntity entity, ItemStack stack) {
        int originalCastUp = spell.castUp(entity, stack);
        if (originalCastUp > 0 && PlaybookQuickSwapHooks.shouldBypassGoetyChargingCastUp(entity, stack, originalCastUp)) {
            originalCastUp = 0;
        }
        return NineCalamitiesVolleyManager.resolveChargingCastUp(entity, stack, originalCastUp);
    }

    @Redirect(
            method = "onUseTick",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/Polarice3/Goety/api/magic/ISpell;useSpell(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;ILcom/Polarice3/Goety/common/magic/SpellStat;)V",
                    remap = false
            ),
            require = 0
    )
    private void goose_curios$wrapMainHandUseSpell(
            ISpell targetSpell, ServerLevel serverLevel,
            LivingEntity caster, ItemStack wandStack, int castTime, SpellStat stat,
            Level level, LivingEntity entity, ItemStack stack, int remainingUseDuration) {
        int resolvedCastTime = NineCalamitiesVolleyManager.resolveMainHandUseSpellCastTime(
                caster, wandStack, targetSpell, castTime);
        if (resolvedCastTime == NineCalamitiesVolleyManager.SKIP_USE_SPELL) {
            return;
        }
        targetSpell.useSpell(serverLevel, caster, wandStack, resolvedCastTime, stat);
    }

    /**
     * 兼容 Goety-Revelation / RevelationFix：{@code GoetyClassNodeProcessor} 在 {@code Phase.BEFORE}（Mixin 之前）
     * 会将 {@code DarkWand.onUseTick} 内的 {@code ISpell.useSpell} 改写为静态调用
     * {@code EventUtil.redirectUseSpell}。此处对称接管改写后的调用点，确保联合吟唱拉长主手读条时，
     * 主手法术（如 {@code PrismaBeamSpell}）收到的 {@code castTime} 始终对齐并钳制在自身 {@code castDuration} 内。
     */
    @Redirect(
            method = "onUseTick",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mega/revelationfix/util/EventUtil;redirectUseSpell(Lcom/Polarice3/Goety/api/magic/ISpell;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;ILcom/Polarice3/Goety/common/magic/SpellStat;)V",
                    remap = false
            ),
            require = 0
    )
    private void goose_curios$wrapRevelationFixMainHandUseSpell(
            ISpell targetSpell, ServerLevel serverLevel,
            LivingEntity caster, ItemStack wandStack, int castTime, SpellStat stat,
            Level level, LivingEntity entity, ItemStack stack, int remainingUseDuration) {
        int resolvedCastTime = NineCalamitiesVolleyManager.resolveMainHandUseSpellCastTime(
                caster, wandStack, targetSpell, castTime);
        if (resolvedCastTime == NineCalamitiesVolleyManager.SKIP_USE_SPELL) {
            return;
        }
        NineCalamitiesVolleyManager.invokeRevelationFixRedirectUseSpell(
                targetSpell, serverLevel, caster, wandStack, resolvedCastTime, stat);
    }

    @Inject(method = "onUseTick", at = @At("TAIL"), require = 0)
    private void goose_curios$tickNineCalamitiesVolley(Level level, LivingEntity entity, ItemStack stack,
                                                       int remainingUseDuration, CallbackInfo ci) {
        if (!level.isClientSide() && entity instanceof ServerPlayer serverPlayer) {
            NineCalamitiesVolleyManager.onServerUseTick(serverPlayer, stack, remainingUseDuration);
        }
    }

    @Redirect(
            method = "MagicResults(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/LivingEntity;Lcom/Polarice3/Goety/api/magic/ISpell;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/Polarice3/Goety/api/magic/ISpell;SpellResult(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lcom/Polarice3/Goety/common/magic/SpellStat;)V",
                    remap = false
            ),
            remap = false,
            require = 0
    )
    private void goose_curios$wrapMainHandSpellResult(ISpell targetSpell, ServerLevel serverLevel,
                                                      LivingEntity caster, ItemStack wandStack, SpellStat stat,
                                                      ItemStack stack, Level level, LivingEntity entity, ISpell spell) {
        NineCalamitiesVolleyManager.markMainSpellFired(entity, stack);
        boolean entered = PlaybookGoetyBridge.enterActiveSpellScope(caster, targetSpell);
        try {
            targetSpell.SpellResult(serverLevel, caster, wandStack, stat);
        } finally {
            if (entered) {
                PlaybookGoetyBridge.exitActiveSpellScope();
            }
        }
    }

    /**
     * 兼容 Goety-Revelation / RevelationFix：{@code GoetyClassNodeProcessor} 在 {@code Phase.BEFORE}（Mixin 之前）
     * 会将 {@code DarkWand.MagicResults} 内的 {@code ISpell.SpellResult} 改写为静态调用
     * {@code EventUtil.redirectSpellResult}，导致针对 {@code ISpell.SpellResult} 的 {@code @Redirect} 静默失配。
     * 此处对称接管改写后的调用点，保留 RevelationFix 的禁魔校验与符文反应堆修正，同时恢复九魔·九厄主手打标与千面戏谱法术作用域。
     */
    @Redirect(
            method = "MagicResults(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/LivingEntity;Lcom/Polarice3/Goety/api/magic/ISpell;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mega/revelationfix/util/EventUtil;redirectSpellResult(Lcom/Polarice3/Goety/api/magic/ISpell;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lcom/Polarice3/Goety/common/magic/SpellStat;)V",
                    remap = false
            ),
            remap = false,
            require = 0
    )
    private void goose_curios$wrapRevelationFixMainHandSpellResult(
            ISpell targetSpell, ServerLevel serverLevel,
            LivingEntity caster, ItemStack wandStack, SpellStat stat,
            ItemStack stack, Level level, LivingEntity entity, ISpell spell) {
        boolean silenced = NineCalamitiesVolleyManager.isSilencedByRevelationFix(caster);
        if (!silenced) {
            NineCalamitiesVolleyManager.markMainSpellFired(entity, stack);
        }
        boolean entered = !silenced && PlaybookGoetyBridge.enterActiveSpellScope(caster, targetSpell);
        try {
            NineCalamitiesVolleyManager.invokeRevelationFixRedirectSpellResult(
                    targetSpell, serverLevel, caster, wandStack, stat
            );
        } finally {
            if (entered) {
                PlaybookGoetyBridge.exitActiveSpellScope();
            }
        }
    }

    @Inject(method = "finishUsingItem", at = @At("TAIL"), require = 0)
    private void goose_curios$fireNineCalamitiesOnFinish(ItemStack stack, Level level, LivingEntity entity,
                                                         CallbackInfoReturnable<ItemStack> cir) {
        if (!level.isClientSide() && entity instanceof ServerPlayer serverPlayer) {
            NineCalamitiesVolleyManager.onServerFinishUsing(serverPlayer, stack);
        }
    }

    @Inject(method = "releaseUsing", at = @At("HEAD"), require = 0)
    private void goose_curios$clearOnRelease(ItemStack stack, Level level,
                                             LivingEntity entity, int timeLeft, CallbackInfo ci) {
        PlaybookQuickSwapHooks.clearGoetyChargingBypass(entity);
        if (level.isClientSide() && entity instanceof Player p && p.isLocalPlayer()) {
            NineCalamitiesVolleyManager.clearClientState();
        }
    }

    @Inject(method = "releaseUsing", at = @At("RETURN"), require = 0)
    private void goose_curios$clearVolleyOnReleaseReturn(ItemStack stack, Level level,
                                                         LivingEntity entity, int timeLeft, CallbackInfo ci) {
        if (!level.isClientSide() && entity instanceof ServerPlayer serverPlayer) {
            NineCalamitiesVolleyManager.onServerReleaseUsing(serverPlayer, stack, timeLeft);
        }
    }

    @Redirect(
            method = "interactLivingEntity",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/Polarice3/Goety/api/magic/ITouchSpell;touchResult(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lcom/Polarice3/Goety/common/magic/SpellStat;)V",
                    remap = false
            ),
            require = 0
    )
    private void goose_curios$wrapTouchResult(ITouchSpell touchSpell, ServerLevel serverLevel,
                                              LivingEntity caster, LivingEntity target,
                                              ItemStack wandStack, SpellStat stat,
                                              ItemStack stack, Player player, LivingEntity livingTarget,
                                              InteractionHand hand) {
        boolean entered = PlaybookGoetyBridge.enterActiveSpellScope(caster, touchSpell);
        try {
            touchSpell.touchResult(serverLevel, caster, target, wandStack, stat);
        } finally {
            if (entered) {
                PlaybookGoetyBridge.exitActiveSpellScope();
            }
        }
        if (hand == InteractionHand.MAIN_HAND && !player.level().isClientSide() && player instanceof ServerPlayer serverPlayer) {
            NineCalamitiesVolleyManager.onServerTouchOrBlockMainCast(serverPlayer, stack);
        }
    }

    @Redirect(
            method = "useOn",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/Polarice3/Goety/api/magic/IBlockSpell;blockResult(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)V",
                    remap = false
            ),
            require = 0
    )
    private void goose_curios$wrapBlockResult(IBlockSpell blockSpell, ServerLevel serverLevel,
                                              LivingEntity caster, ItemStack wandStack,
                                              BlockPos pos, Direction direction,
                                              UseOnContext context) {
        boolean entered = PlaybookGoetyBridge.enterActiveSpellScope(caster, blockSpell);
        try {
            blockSpell.blockResult(serverLevel, caster, wandStack, pos, direction);
        } finally {
            if (entered) {
                PlaybookGoetyBridge.exitActiveSpellScope();
            }
        }
        if (context.getHand() == InteractionHand.MAIN_HAND
                && !context.getLevel().isClientSide()
                && context.getPlayer() instanceof ServerPlayer serverPlayer) {
            NineCalamitiesVolleyManager.onServerTouchOrBlockMainCast(serverPlayer, context.getItemInHand());
        }
    }
}
