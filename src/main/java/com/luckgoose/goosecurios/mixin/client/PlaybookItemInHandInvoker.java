package com.luckgoose.goosecurios.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * 暴露 {@link ItemInHandRenderer#renderArmWithItem} 以绘制千面戏谱变身期间的第一人称手部半透明残影。
 */
@Mixin(ItemInHandRenderer.class)
public interface PlaybookItemInHandInvoker {

    @Invoker("renderArmWithItem")
    void goose_curios$renderArmWithItem(
            AbstractClientPlayer player,
            float partialTicks,
            float pitch,
            InteractionHand hand,
            float swingProgress,
            ItemStack stack,
            float equipProgress,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int combinedLight
    );
}
