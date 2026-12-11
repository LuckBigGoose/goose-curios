package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.GooseCuriosMod;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 后处理着色器链缓存的生命周期管理：断开连接或资源重载时释放缓存，保证资源包更换后重新编译。
 */
@Mod.EventBusSubscriber(modid = GooseCuriosMod.MOD_ID, value = Dist.CLIENT)
public final class PostEffectClientEvents {
    private PostEffectClientEvents() {
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        BondWillPostEffectCoordinator.invalidateCache(Minecraft.getInstance());
        BondWillGrayPostEffect.resetUniformCache();
        BondWillImpactEffects.resetUniformCache();
        PlaybookFinaleFeedback.resetUniformCache();
        PlaybookFxOverlay.resetBlitProbe();
        PlaybookPlayerTransformRenderer.resetBlitProbe();
        IaijutsuHitlagManager.resetBlitProbe();
    }

    @Mod.EventBusSubscriber(modid = GooseCuriosMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ModBus {
        private ModBus() {
        }

        @SubscribeEvent
        public static void onRegisterReloadListeners(RegisterClientReloadListenersEvent event) {
            event.registerReloadListener((ResourceManagerReloadListener) resourceManager -> {
                BondWillPostEffectCoordinator.invalidateCache(Minecraft.getInstance());
                BondWillGrayPostEffect.resetUniformCache();
                BondWillImpactEffects.resetUniformCache();
                PlaybookFinaleFeedback.resetUniformCache();
                PlaybookMaskModels.invalidateCache();
                PlaybookFxOverlay.resetBlitProbe();
                PlaybookPlayerTransformRenderer.resetBlitProbe();
                IaijutsuHitlagManager.resetBlitProbe();
            });
            event.registerReloadListener(IaijutsuParryParticleEngine.createReloadListener());
        }
    }
}
