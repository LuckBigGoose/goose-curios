package com.luckgoose.goosecurios.mixin.client;

import com.luckgoose.goosecurios.client.BondWillSettingsScreen;
import com.luckgoose.goosecurios.init.ModItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import javax.annotation.Nullable;

/**
 * 邦德的意志容器界面右键Mixin
 * 
 * <p>在容器界面按住 Shift 右键点击邦德的意志物品时打开设置界面
 * 
 * @author luckgoose
 */
@Mixin(AbstractContainerScreen.class)
public abstract class BondWillContainerScreenRightClickMixin<T extends AbstractContainerMenu> {
    @Shadow
    @Nullable
    protected Slot hoveredSlot;

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void goose_curios$openBondWillSettings(double mouseX, double mouseY, int button, CallbackInfoReturnable<Boolean> cir) {
        if (button != 1 || !Screen.hasShiftDown() || hoveredSlot == null || !hoveredSlot.hasItem()
                || !hoveredSlot.getItem().is(ModItems.BOND_WILL.get())) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) (Object) this;
        minecraft.setScreen(new BondWillSettingsScreen(minecraft.screen, screen.getMenu(), hoveredSlot));
        cir.setReturnValue(true);
    }
}
