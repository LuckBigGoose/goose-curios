package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.GooseCuriosMod;
import com.luckgoose.goosecurios.combat.CombatStyle;
import com.luckgoose.goosecurios.compat.playbook.PlaybookQuickSwapHooks;
import com.luckgoose.goosecurios.config.NineCalamitiesConfig;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.ComputeFovModifierEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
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
        com.luckgoose.goosecurios.compat.irons.BookburnerState.clearClientSyncedParams();
        com.luckgoose.goosecurios.compat.playbook.PlaybookState.clearClientParams();
        NineCalamitiesConfig.clearClientSyncedParams();
        com.luckgoose.goosecurios.config.BondWillConfig.clearClientSyncedParams();
        com.luckgoose.goosecurios.config.CyberPsychosisConfig.clearClientSyncedParams();
    }

    private static void clearWorldTransientState() {
        BondWillClientDisplay.clear();
        BondWillCloakRenderState.clear();
        ClientBondWillFreezeState.clear();
        BondWillGrayPostEffect.clear();
        BondWillHeadshotRenderer.clear();
        ShortStatusMessageClient.clear();
        IaijutsuClientDisplay.clear();
        IaijutsuVfxRenderer.clear();
        BookburnerClientDisplay.clear();
        PlaybookClientDisplay.clear();
        PlaybookMaskTransformClient.clear();
        NineCalamitiesFloatingWandRenderer.clear();
        NineCalamitiesClientDisplay.clear();
        SkyblockIntroClientController.clear();
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            int entityId = event.getEntity().getId();
            ClientBondWillFreezeState.remove(event.getEntity());
            BondWillCloakRenderState.removeEntity(entityId);
            IaijutsuPoseController.removeEntity(entityId);
            IaijutsuParryEchoRenderer.removeEntity(entityId);
            com.luckgoose.goosecurios.compat.slashblade.SlashBladeIaijutsuBridge.removeClientSaSpeed(entityId);
            if (event.getEntity() instanceof net.minecraft.world.entity.player.Player leftPlayer) {
                PlaybookMaskTransformClient.removePlayer(leftPlayer.getUUID());
                NineCalamitiesFloatingWandRenderer.removePlayer(leftPlayer.getUUID());
            }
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
            SkyblockIntroClientController.clear();
            return;
        }
        SkyblockIntroClientController.tick();
        ShortStatusMessageClient.tick();
        BondWillImpactEffects.tick();
        BondWillGrayPostEffect.tick(BondWillClientDisplay.isTimeStopActive());
        ClientBondWillFreezeState.tick();
        IaijutsuClientDisplay.tick();
        IaijutsuVfxRenderer.tick();
        BookburnerClientDisplay.tick();
        PlaybookClientDisplay.tick();
        PlaybookMaskTransformClient.tick();
        NineCalamitiesFloatingWandRenderer.tick();
        NineCalamitiesClientDisplay.tick();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onClientRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (event.getLevel().isClientSide()) {
            IaijutsuClientDisplay.onClientRightClickItem(event);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onClientRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel().isClientSide()) {
            IaijutsuClientDisplay.onClientRightClickBlock(event);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onClientEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getLevel().isClientSide()) {
            IaijutsuClientDisplay.onClientEntityInteract(event);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onClientAttackEntity(AttackEntityEvent event) {
        if (PlaybookQuickSwapHooks.hasAnyClientMeleePrime()
                && event.getEntity() != null
                && event.getEntity().level().isClientSide()
                && event.getEntity().isLocalPlayer()
                && PlaybookQuickSwapHooks.isValidMeleeQuickSwapItem(event.getEntity().getMainHandItem())) {
            PlaybookQuickSwapHooks.consumePrimedMeleeIfActive(event.getEntity());
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderGuiPre(RenderGuiEvent.Pre event) {
        if (SkyblockIntroClientController.isCutsceneBlocking()) {
            return;
        }
        IaijutsuVfxRenderer.renderHudPre(event);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderGuiOverlayPre(RenderGuiOverlayEvent.Pre event) {
        SkyblockIntroClientController.onRenderGuiOverlayPre(event);
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        if (SkyblockIntroClientController.isCutsceneBlocking()) {
            return;
        }
        CrosshairHudLayout.beginFrame();
        BottomRightHudLayout.beginFrame();
        IaijutsuVfxRenderer.renderHudOverlay(event);
        ShortStatusMessageClient.render(event.getGuiGraphics());
        NineCalamitiesClientDisplay.renderHud(event);
        BondWillClientDisplay.render(event);
        IaijutsuClientDisplay.render(event);
        PlaybookClientDisplay.renderHud(event);
        PlaybookFinaleFeedback.renderFallbackOverlay(event.getGuiGraphics());
        PlaybookMaskTransformClient.renderHudEffects(event);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderGuiLowest(RenderGuiEvent.Post event) {
        SkyblockIntroClientController.advanceFrameAndRenderPost(event);
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        RenderLevelStageEvent.Stage stage = event.getStage();
        if (stage == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            BondWillImpactEffects.renderWorld(event);
            IaijutsuVfxRenderer.renderWorld(event);
            BookburnerClientDisplay.renderWorld(event);
            PlaybookClientDisplay.renderWorld(event);
            PlaybookFinaleFeedback.onRenderLevel(event);
            NineCalamitiesFloatingWandRenderer.renderWorldHalos(event);
        } else if (stage == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            PlaybookFxOverlay.onRenderStage(event);
            BondWillHeadshotRenderer.render(event);
        } else if (stage == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            // 在 GameRenderer.postEffect.process() 执行前同步当帧 Uniform，消除 1 帧滞后且 F1 隐藏 HUD 时仍平滑推进
            BondWillImpactEffects.updateFrame(event.getPartialTick());
            BondWillGrayPostEffect.updateFrame(event.getPartialTick());
            IaijutsuHitlagManager.onRenderLevel(event);
            PlaybookFinaleFeedback.onRenderLevel(event);
        }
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
        PlaybookMaskTransformClient.applyCameraAngles(event);
        SkyblockIntroClientController.applyCameraAngles(event);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onMovementInput(MovementInputUpdateEvent event) {
        SkyblockIntroClientController.onMovementInput(event);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderPlayerPreHighest(RenderPlayerEvent.Pre event) {
        PlaybookPlayerTransformRenderer.onRenderPlayerPreHighest(event);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onRenderPlayerPreLow(RenderPlayerEvent.Pre event) {
        PlaybookPlayerTransformRenderer.onRenderPlayerPreLow(event);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRenderPlayerPost(RenderPlayerEvent.Post event) {
        PlaybookPlayerTransformRenderer.onRenderPlayerPost(event);
        NineCalamitiesFloatingWandRenderer.onRenderPlayerPost(event);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRenderHandHigh(RenderHandEvent event) {
        SkyblockIntroClientController.onRenderHand(event);
        if (event.isCanceled()) {
            return;
        }
        PlaybookPlayerTransformRenderer.onRenderHandHigh(event);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderHandLowest(RenderHandEvent event) {
        PlaybookPlayerTransformRenderer.onRenderHandLowest(event);
    }

    @SubscribeEvent
    public static void onItemTooltip(ItemTooltipEvent event) {
        NineCalamitiesClientDisplay.addTooltip(event);
        PlaybookClientDisplay.addTooltip(event);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onItemTooltipLow(ItemTooltipEvent event) {
        net.minecraft.world.entity.LivingEntity viewer = event.getEntity() != null
                ? event.getEntity()
                : Minecraft.getInstance().player;
        if (com.luckgoose.goosecurios.compat.irons.BookburnerState.isClientLocalEquipped()) {
            com.luckgoose.goosecurios.compat.irons.IronsBookburnerTooltipHelper.onItemTooltip(event, viewer);
        }
    }
}
