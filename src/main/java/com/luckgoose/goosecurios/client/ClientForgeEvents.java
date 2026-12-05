package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.GooseCuriosMod;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ComputeFovModifierEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 客户端Forge事件处理器
 *
 * @author luckgoose
 */
@Mod.EventBusSubscriber(modid = GooseCuriosMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public class ClientForgeEvents {

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            ClientBondWillFreezeState.clear();
            IaijutsuClientDisplay.clear();
            com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState.clearClientParams();
            IaijutsuVfxRenderer.clear();
            BookburnerClientDisplay.clear();
            UndertakerClientDisplay.clear();
            GunWitchsReceiverClientDisplay.clear();
            PlaybookClientDisplay.clear();
            com.luckgoose.goosecurios.compat.playbook.PlaybookState.clearClientParams();
        }
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            ClientBondWillFreezeState.remove(event.getEntity());
            IaijutsuPoseController.removeEntity(event.getEntity().getId());
            IaijutsuParryEchoRenderer.removeEntity(event.getEntity().getId());
            com.luckgoose.goosecurios.compat.slashblade.SlashBladeCompat.removeClientSaSpeed(event.getEntity().getId());
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        ShortStatusMessageClient.tick();
        BondWillImpactEffects.tick();
        BondWillTimeStopClientEffects.tick();
        ClientBondWillFreezeState.tick();
        IaijutsuClientDisplay.tick();
        IaijutsuVfxRenderer.tick();
        BookburnerClientDisplay.tick();
        UndertakerClientDisplay.tick();
        GunWitchsReceiverClientDisplay.tick();
        PlaybookClientDisplay.tick();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onClientRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (event.getLevel().isClientSide()) {
            IaijutsuClientDisplay.onClientRightClickItem(event);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderGuiPre(RenderGuiEvent.Pre event) {
        IaijutsuVfxRenderer.renderHudPre(event);
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        CrosshairHudLayout.beginFrame();
        BottomRightHudLayout.beginFrame();
        BondWillImpactEffects.updateFrame(event.getPartialTick());
        BondWillGrayPostEffect.updateFrame(event.getPartialTick());
        IaijutsuVfxRenderer.renderHudOverlay(event);
        ShortStatusMessageClient.render(event.getGuiGraphics());
        NineCalamitiesClientDisplay.renderHud(event);
        BondWillClientDisplay.render(event);
        IaijutsuClientDisplay.render(event);
        GunWitchsReceiverClientDisplay.renderHud(event);
        PlaybookClientDisplay.renderHud(event);
        PlaybookFinaleFeedback.renderFallbackOverlay(event.getGuiGraphics());
        UndertakerClientDisplay.renderHud(event);
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        BondWillImpactEffects.renderWorld(event);
        IaijutsuVfxRenderer.renderWorld(event);
        IaijutsuHitlagManager.onRenderLevel(event);
        BookburnerClientDisplay.renderWorld(event);
        UndertakerClientDisplay.renderWorld(event);
        GunWitchsReceiverClientDisplay.renderWorld(event);
        PlaybookClientDisplay.renderWorld(event);
        PlaybookFinaleFeedback.onRenderLevel(event);
        TaczClientCompat.renderHeadshot(event);
    }

    @SubscribeEvent
    public static void onComputeFov(ComputeFovModifierEvent event) {
        IaijutsuVfxRenderer.onComputeFov(event);
        PlaybookFinaleFeedback.applyFovModifier(event);
    }

    @SubscribeEvent
    public static void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        IaijutsuVfxRenderer.onComputeCameraAngles(event);
        PlaybookFinaleFeedback.applyCameraAngles(event);
    }

    @SubscribeEvent
    public static void onItemTooltip(ItemTooltipEvent event) {
        NineCalamitiesClientDisplay.addTooltip(event);
        PlaybookClientDisplay.addTooltip(event);
    }
}
