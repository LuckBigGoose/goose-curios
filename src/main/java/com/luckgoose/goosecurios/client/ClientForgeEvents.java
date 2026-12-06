package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.GooseCuriosMod;
import com.luckgoose.goosecurios.config.NineCalamitiesConfig;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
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
        // 仅在当前主客户端世界卸载时清理瞬态缓存，忽略虚拟世界（如 Create 思索）；
        // 会话级的服务端同步配置（clientParams）保留到登出时再清，避免切维度/重生丢失服务端配置。
        Minecraft mc = Minecraft.getInstance();
        if (event.getLevel().isClientSide() && event.getLevel() == mc.level) {
            clearWorldTransientState();
        }
    }

    @SubscribeEvent
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        clearWorldTransientState();
        com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState.clearClientParams();
        com.luckgoose.goosecurios.compat.playbook.PlaybookState.clearClientParams();
        NineCalamitiesConfig.clearClientSyncedParams();
    }

    private static void clearWorldTransientState() {
        BondWillClientDisplay.clear();
        BondWillCloakRenderState.clear();
        ClientBondWillFreezeState.clear();
        TaczClientCompat.clearHeadshotCache();
        ShortStatusMessageClient.clear();
        IaijutsuClientDisplay.clear();
        IaijutsuVfxRenderer.clear();
        BookburnerClientDisplay.clear();
        // 葬仪师的提灯与枪巫的机匣暂未完成，功能代码先注释停用
        // UndertakerClientDisplay.clear();
        // GunWitchsReceiverClientDisplay.clear();
        PlaybookClientDisplay.clear();
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            int entityId = event.getEntity().getId();
            ClientBondWillFreezeState.remove(event.getEntity());
            BondWillCloakRenderState.removeEntity(entityId);
            IaijutsuPoseController.removeEntity(entityId);
            IaijutsuParryEchoRenderer.removeEntity(entityId);
            com.luckgoose.goosecurios.compat.slashblade.SlashBladeCompat.removeClientSaSpeed(entityId);
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            // 标题界面不推进战斗 HUD 与后处理，防止时停着色器泄漏到主菜单
            if (BondWillClientDisplay.isEquipped() || BondWillClientDisplay.isTimeStopActive()) {
                BondWillClientDisplay.clear();
            }
            ShortStatusMessageClient.clear();
            return;
        }
        ShortStatusMessageClient.tick();
        BondWillImpactEffects.tick();
        BondWillTimeStopClientEffects.tick();
        ClientBondWillFreezeState.tick();
        IaijutsuClientDisplay.tick();
        IaijutsuVfxRenderer.tick();
        BookburnerClientDisplay.tick();
        // UndertakerClientDisplay.tick();
        // GunWitchsReceiverClientDisplay.tick();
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
        // GunWitchsReceiverClientDisplay.renderHud(event);
        PlaybookClientDisplay.renderHud(event);
        PlaybookFinaleFeedback.renderFallbackOverlay(event.getGuiGraphics());
        // UndertakerClientDisplay.renderHud(event);
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        BondWillImpactEffects.renderWorld(event);
        IaijutsuVfxRenderer.renderWorld(event);
        IaijutsuHitlagManager.onRenderLevel(event);
        BookburnerClientDisplay.renderWorld(event);
        // UndertakerClientDisplay.renderWorld(event);
        // GunWitchsReceiverClientDisplay.renderWorld(event);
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
