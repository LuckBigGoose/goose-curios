package com.luckgoose.goosecurios.mixin;

import com.luckgoose.goosecurios.util.LovinsWrathRules;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.extensions.IForgeItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * lovin的愤怒装备判定统一拦截 Mixin。
 *
 * <p>在 {@link ItemStack} 上覆写 {@link IForgeItemStack#canEquip(EquipmentSlot, Entity)}，
 * 统一覆盖原版背包 ({@code InventoryMenu$1})、Curios ({@code CuriosContainer$1} / {@code CuriosContainerV2$1})
 * 及所有模组护甲槽；同时在 {@link ItemStack#use} 处兜底拦截任意 {@link Equipable}（含雕南瓜、头颅与模组可穿戴物）直接调用右键穿戴。
 */
@Mixin(ItemStack.class)
public abstract class LovinsWrathItemCanEquipMixin implements IForgeItemStack {

    @Override
    public boolean canEquip(EquipmentSlot armorType, Entity entity) {
        ItemStack self = (ItemStack) (Object) this;
        if (!self.isEmpty() && entity instanceof LivingEntity living && LovinsWrathRules.blocksArmor(living, armorType, self)) {
            return false;
        }
        return self.getItem().canEquip(self, armorType, entity);
    }

    @Inject(method = "use", at = @At("HEAD"), cancellable = true)
    private void goose_curios$blockEquipableUse(Level level, Player player, InteractionHand hand,
                                                CallbackInfoReturnable<InteractionResultHolder<ItemStack>> cir) {
        ItemStack self = (ItemStack) (Object) this;
        if (self.isEmpty() || player == null) {
            return;
        }
        EquipmentSlot slot = LivingEntity.getEquipmentSlotForItem(self);
        if (LovinsWrathRules.blocksArmor(player, slot, self)) {
            cir.setReturnValue(self.getItem() instanceof BlockItem && !(self.getItem() instanceof Equipable)
                    ? InteractionResultHolder.pass(self)
                    : InteractionResultHolder.fail(self));
        }
    }
}
