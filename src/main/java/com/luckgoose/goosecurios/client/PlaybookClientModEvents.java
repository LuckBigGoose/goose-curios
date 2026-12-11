package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.GooseCuriosMod;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 千面戏谱客户端 MOD 总线事件：注册 6+1 枚 3D 戏剧脸谱模型并为所有玩家皮肤挂载面部渲染层。
 */
@Mod.EventBusSubscriber(modid = GooseCuriosMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class PlaybookClientModEvents {

    private PlaybookClientModEvents() {
    }

    @SubscribeEvent
    public static void onRegisterAdditionalModels(ModelEvent.RegisterAdditional event) {
        PlaybookMaskModels.invalidateCache();
        PlaybookMaskModels.registerAdditional(event);
    }

    @SubscribeEvent
    public static void onBakingCompleted(ModelEvent.BakingCompleted event) {
        PlaybookMaskModels.invalidateCache();
    }

    @SubscribeEvent
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        for (String skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof PlayerRenderer playerRenderer) {
                playerRenderer.addLayer(new PlaybookMaskHeadLayer(playerRenderer));
            }
        }
    }
}
