package com.luckgoose.goosecurios.mixin.client;

import com.luckgoose.goosecurios.client.PlaybookSettingsScreen;
import com.luckgoose.goosecurios.init.ModItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MerchantResultSlot;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import top.theillusivec4.curios.common.inventory.CurioSlot;

import javax.annotation.Nullable;

/**
 * 倦怠剧场的千面戏谱容器界面右键 Mixin：在背包或 Curios 栏按住 Shift 右键点击饰品时打开面具与特效设置界面。
 */
@Mixin(AbstractContainerScreen.class)
public abstract class PlaybookContainerScreenRightClickMixin<T extends AbstractContainerMenu> {
    @Shadow
    @Nullable
    protected Slot hoveredSlot;

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void goose_curios$openPlaybookSettings(double mouseX, double mouseY, int button,
                                                   CallbackInfoReturnable<Boolean> cir) {
        if (button != 1 || !Screen.hasShiftDown() || hoveredSlot == null || !hoveredSlot.hasItem()
                || !hoveredSlot.getItem().is(ModItems.THOUSAND_MASKS_PLAYBOOK.get())) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.player.isSpectator()) {
            return;
        }
        boolean isCurioSlot = hoveredSlot instanceof CurioSlot;
        if (hoveredSlot instanceof ResultSlot || hoveredSlot instanceof MerchantResultSlot
                || (!isCurioSlot && !hoveredSlot.mayPickup(minecraft.player))) {
            return;
        }
        AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) (Object) this;
        if (!screen.getMenu().getCarried().isEmpty()) {
            return;
        }
        Slot targetSlot = hoveredSlot;
        int serverSlotIndex = hoveredSlot.index;

        // 创造模式背包界面客户端使用 ItemPickerMenu（containerId=0），仅放行玩家真实背包页签并映射至 InventoryMenu 真实槽位号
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

        minecraft.setScreen(new PlaybookSettingsScreen(minecraft.screen, screen.getMenu(), targetSlot, serverSlotIndex));
        cir.setReturnValue(true);
    }
}
