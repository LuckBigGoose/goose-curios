package com.luckgoose.goosecurios.mixin.client;

import com.luckgoose.goosecurios.client.LovinsWrathScreen;
import com.luckgoose.goosecurios.item.LovinsWrathItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractContainerScreen.class)
public abstract class LovinsWrathContainerScreenMixin {
    @Shadow
    protected Slot hoveredSlot;

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void goose_curios$openLovinsWrath(double x, double y, int button, CallbackInfoReturnable<Boolean> callback) {
        if (button == 1 && Screen.hasShiftDown() && hoveredSlot != null
                && LovinsWrathItem.isLovinsWrath(hoveredSlot.getItem())) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.player != null && minecraft.player.containerMenu.getCarried().isEmpty()) {
                minecraft.setScreen(new LovinsWrathScreen(minecraft.screen, minecraft.player.containerMenu, hoveredSlot));
                callback.setReturnValue(true);
            }
        }
    }
}
