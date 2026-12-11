package com.luckgoose.goosecurios.mixin.client;

import com.luckgoose.goosecurios.client.BondWillSettingsScreen;
import com.luckgoose.goosecurios.client.IaijutsuSettingsScreen;
import com.luckgoose.goosecurios.client.LovinsWrathScreen;
import com.luckgoose.goosecurios.client.PlaybookSettingsScreen;
import com.luckgoose.goosecurios.init.ModItems;
import com.luckgoose.goosecurios.item.LovinsWrathItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MerchantResultSlot;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import top.theillusivec4.curios.common.inventory.CurioSlot;

import javax.annotation.Nullable;

/**
 * 统一容器界面 Shift+右键 Mixin：按饰品分发至对应设置/进度界面（替代 4 个同构 Mixin）。
 */
@Mixin(AbstractContainerScreen.class)
public abstract class CurioContainerRightClickMixin<T extends AbstractContainerMenu> {
    @Shadow
    @Nullable
    protected Slot hoveredSlot;

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void goose_curios$openCurioScreen(double mouseX, double mouseY, int button,
                                              CallbackInfoReturnable<Boolean> cir) {
        if (button != 1 || !Screen.hasShiftDown() || hoveredSlot == null || !hoveredSlot.hasItem()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return;
        }
        ItemStack stack = hoveredSlot.getItem();
        if (LovinsWrathItem.isLovinsWrath(stack)) {
            if (minecraft.player.containerMenu.getCarried().isEmpty()) {
                minecraft.setScreen(new LovinsWrathScreen(minecraft.screen, minecraft.player.containerMenu, hoveredSlot));
                cir.setReturnValue(true);
            }
            return;
        }

        boolean isBond = stack.is(ModItems.BOND_WILL.get());
        boolean isIai = !isBond && stack.is(ModItems.IAIJUTSU_IRONCLAD.get());
        boolean isPlaybook = !isBond && !isIai && stack.is(ModItems.THOUSAND_MASKS_PLAYBOOK.get());
        if (!isBond && !isIai && !isPlaybook) {
            return;
        }
        if (minecraft.player.isSpectator()) {
            return;
        }
        boolean isCurioSlot = hoveredSlot instanceof CurioSlot;
        if (hoveredSlot instanceof ResultSlot || hoveredSlot instanceof MerchantResultSlot
                || (!isCurioSlot && !hoveredSlot.mayPickup(minecraft.player))) {
            return;
        }

        AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) (Object) this;
        Slot targetSlot = hoveredSlot;
        int serverSlotIndex = hoveredSlot.index;
        if (screen instanceof CreativeModeInventoryScreen) {
            if (hoveredSlot.container != minecraft.player.getInventory()) {
                return;
            }
            Slot realInvSlot = null;
            for (Slot s : minecraft.player.inventoryMenu.slots) {
                if (s.container == minecraft.player.getInventory()
                        && s.getContainerSlot() == hoveredSlot.getContainerSlot()) {
                    realInvSlot = s;
                    break;
                }
            }
            if (realInvSlot == null) {
                return;
            }
            targetSlot = realInvSlot;
            serverSlotIndex = realInvSlot.index;
        }

        Screen next = isBond
                ? new BondWillSettingsScreen(minecraft.screen, screen.getMenu(), targetSlot, serverSlotIndex)
                : isIai
                ? new IaijutsuSettingsScreen(minecraft.screen, screen.getMenu(), targetSlot, serverSlotIndex)
                : new PlaybookSettingsScreen(minecraft.screen, screen.getMenu(), targetSlot, serverSlotIndex);
        minecraft.setScreen(next);
        cir.setReturnValue(true);
    }
}
