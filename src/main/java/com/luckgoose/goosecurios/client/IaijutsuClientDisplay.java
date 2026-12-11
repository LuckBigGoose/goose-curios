package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.compat.slashblade.IaijutsuEventHandler;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState.GuardGrade;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState.Phase;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuSettings;
import com.luckgoose.goosecurios.compat.slashblade.SlashBladeCompat;
import com.luckgoose.goosecurios.config.GooseClientConfig;
import com.luckgoose.goosecurios.network.IaijutsuGuardInputPacket;
import com.luckgoose.goosecurios.network.IaijutsuSyncPacket;
import com.luckgoose.goosecurios.network.ModNetwork;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

/**
 * 寸鞘·明镜见切客户端零延迟输入调度、单饰品设置状态缓存与拔刀剑评分下方极简动效状态条渲染器。
 */
public final class IaijutsuClientDisplay {

    private static boolean equipped;
    private static boolean holdingBlade;
    private static Phase serverPhase = Phase.IDLE;
    private static float pressure;
    private static int maxStacks = 5;
    private static int guardElapsedTicks;
    private static int perfectWindowTicks = 6;
    private static int preciseWindowTicks = 11;
    private static int normalBlockHits;
    private static int normalGuardMaxHits = 2;
    private static int counterWindowTicksRemaining;
    private static int counterWindowMaxTicks = 60;
    private static int vulnerableTicksRemaining;
    private static int vulnerableMaxTicks = 40;
    private static int guardCooldownTicks;
    private static int guardCooldownMaxTicks = 10;
    private static GuardGrade primedGrade = GuardGrade.NONE;
    private static int chainBonusCount;
    private static int settingsMask = IaijutsuSettings.DEFAULT_MASK;

    private static long nextInputId;
    private static long activeInputId;
    private static final IaijutsuClientInputBuffer INPUT_BUFFER = new IaijutsuClientInputBuffer();
    private static boolean predictedGuarding;
    private static int predictedGuardTicks;
    private static boolean serverHoldAutoGuard;
    private static boolean holdingCounterGuard;
    private static int desyncGuardUpCooldownTicks;
    private static boolean clientRankFrozen;
    private static int rankHoldTicksRemaining;

    // 评分下状态条配色常量：满值剑势=镜银、完美格挡/窗口=蓝、精准格挡/窗口=金
    static final int FULL_PRESSURE_BORDER_COLOR = 0xEEE2EAF2;
    static final int FULL_PRESSURE_GLOW_COLOR = 0x42D4DEE8;
    static final int FULL_PRESSURE_SILVER_TOP = 0xFFF5F8FC;
    static final int FULL_PRESSURE_SILVER_MID = 0xFFC2CCD6;
    static final int FULL_PRESSURE_SILVER_BOT = 0xFF8E9AA8;

    static final int PERFECT_BLUE_LEFT = 0xFF1F74E6;
    static final int PERFECT_BLUE_RIGHT = 0xFF8CE2FF;
    static final int PERFECT_CHAIN_BLUE_LEFT = 0xFF3898FF;
    static final int PERFECT_CHAIN_BLUE_RIGHT = 0xFFD4F6FF;
    static final int PERFECT_WINDOW_BLUE_LEFT = 0xFF1F74E6;
    static final int PERFECT_WINDOW_BLUE_RIGHT = 0xFF9BE6FF;
    static final int PERFECT_BLUE_BORDER = 0xFF66C8FF;
    static final int PERFECT_CHAIN_BLUE_BORDER = 0xFFB8ECFF;
    static final int PERFECT_BLUE_FLASH = 0xFF66D4FF;

    static final int PRECISE_GOLD_LEFT = 0xFFE6A522;
    static final int PRECISE_GOLD_RIGHT = 0xFFFFEE96;
    static final int PRECISE_WINDOW_GOLD_LEFT = 0xFFE6A522;
    static final int PRECISE_WINDOW_GOLD_RIGHT = 0xFFFFF0A0;
    static final int PRECISE_GOLD_BORDER = 0xFFFFE47A;
    static final int PRECISE_GOLD_FLASH = 0xFFFFE57A;

    // 60fps+ 独立弹簧与震颤动效状态
    private static long lastFrameNanos;
    private static float animTime;
    private static float hudScale = 1.0F;
    private static float hudScaleVel;
    private static float shakeAmp;
    private static float shakePhase;
    private static float sweepProgress;
    private static float rimFlashAlpha;
    private static int rimFlashColor = PERFECT_BLUE_FLASH;
    private static int lastKnownStackInt;
    private static int stackPopIndex = -1;
    private static float stackPopTimer;
    private static float cooldownReadyFlash;

    private IaijutsuClientDisplay() {
    }

    public static boolean isEquipped() {
        return equipped;
    }

    public static void acceptSettingsMask(int mask) {
        settingsMask = mask & IaijutsuSettings.VALID_MASK;
    }

    public static boolean isHudEnabled() {
        return GooseClientConfig.iaijutsuHudEnabled()
                && IaijutsuSettings.isHudDisplayEnabled(settingsMask);
    }

    public static boolean isVfxEnabledForGrade(boolean perfect, boolean precise) {
        return GooseClientConfig.iaijutsuVfxEnabled()
                && IaijutsuSettings.isVfxEnabledForGrade(settingsMask, perfect, precise);
    }

    public static boolean isSimplifiedVfxEnabled() {
        return IaijutsuSettings.isSimplifyAllVfxEnabled(settingsMask);
    }

    public static boolean isTargetEchoVfxEnabled() {
        return GooseClientConfig.iaijutsuVfxEnabled()
                && GooseClientConfig.iaijutsuTargetEchoEnabled()
                && IaijutsuSettings.isTargetEchoVfxEnabled(settingsMask);
    }

    public static boolean isSoundEnabledForGrade(boolean perfect, boolean precise) {
        return IaijutsuSettings.isSoundEnabledForGrade(settingsMask, perfect, precise);
    }

    public static boolean isNormalSoundEnabled() {
        return IaijutsuSettings.isNormalSoundEnabled(settingsMask);
    }

    public static int getNormalBlockHitsRemaining() {
        return Math.max(0, normalGuardMaxHits - normalBlockHits);
    }

    public static boolean shouldLockActiveBladeAttack() {
        Minecraft mc = Minecraft.getInstance();
        return equipped
                && mc.player != null
                && mc.player.isAlive()
                && SlashBladeCompat.isSlashBlade(mc.player.getMainHandItem());
    }

    public static boolean onClientStartAttack() {
        Minecraft mc = Minecraft.getInstance();
        if (!equipped || mc.player == null || !mc.player.isAlive()) {
            return false;
        }
        ItemStack mainHand = mc.player.getMainHandItem();
        if (!SlashBladeCompat.isSlashBlade(mainHand)) {
            return false;
        }

        if (effectivePhase() == Phase.COUNTER_READY && counterWindowTicksRemaining > 0) {
            INPUT_BUFFER.onParryOrInterrupt();
            boolean wasHoldingCounter = holdingCounterGuard || serverHoldAutoGuard;
            holdingCounterGuard = false;
            serverHoldAutoGuard = false;
            if (wasHoldingCounter) {
                IaijutsuPoseController.setEntityGuarding(mc.player.getId(), false);
                applyClientPredictedSlow(mc.player, false);
            }
            activeInputId = ++nextInputId;
            ModNetwork.CHANNEL.sendToServer(IaijutsuGuardInputPacket.triggerCounter(activeInputId));
            // 服务端对断刀/未开封/无 SA 刀已统一回退释放迅冲斩，客户端同步执行乐观反击清空与 HUD 闪边反馈
            boolean wasPerfect = primedGrade == GuardGrade.PERFECT_GUARD;
            serverPhase = Phase.IDLE;
            counterWindowTicksRemaining = 0;
            primedGrade = GuardGrade.NONE;
            chainBonusCount = 0;
            pressure = 0.0F;
            lastKnownStackInt = 0;
            hudScale = 1.14F;
            hudScaleVel = -0.8F;
            sweepProgress = 0.01F;
            rimFlashAlpha = 0.72F;
            rimFlashColor = wasPerfect ? PERFECT_BLUE_FLASH : PRECISE_GOLD_FLASH;
        }
        return true;
    }

    public static void onClientRightClickItem(PlayerInteractEvent.RightClickItem event) {
        Minecraft mc = Minecraft.getInstance();
        if (!equipped || mc.player == null || event.getEntity() != mc.player) {
            return;
        }
        if (event.getHand() == InteractionHand.MAIN_HAND && SlashBladeCompat.isSlashBlade(event.getItemStack())) {
            event.setCancellationResult(InteractionResult.CONSUME);
            event.setCanceled(true);
            return;
        }
        if (event.getHand() == InteractionHand.OFF_HAND && SlashBladeCompat.isSlashBlade(mc.player.getMainHandItem())) {
            event.setCancellationResult(InteractionResult.CONSUME);
            event.setCanceled(true);
        }
    }

    public static void onClientRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Minecraft mc = Minecraft.getInstance();
        if (equipped && mc.player != null && event.getEntity() == mc.player
                && !mc.player.isShiftKeyDown()
                && SlashBladeCompat.isSlashBlade(mc.player.getMainHandItem())) {
            event.setCancellationResult(InteractionResult.CONSUME);
            event.setCanceled(true);
        }
    }

    public static void onClientEntityInteract(PlayerInteractEvent.EntityInteract event) {
        Minecraft mc = Minecraft.getInstance();
        if (equipped && mc.player != null && event.getEntity() == mc.player
                && !mc.player.isShiftKeyDown()
                && !SlashBladeCompat.isBladeStandEntity(event.getTarget())
                && SlashBladeCompat.isSlashBlade(mc.player.getMainHandItem())) {
            event.setCancellationResult(InteractionResult.CONSUME);
            event.setCanceled(true);
        }
    }

    public static void notifyLocalGuardResult(boolean perfect, boolean precise, boolean keepStance) {
        if (perfect || precise) {
            Minecraft mc = Minecraft.getInstance();
            boolean wasTapLatched = INPUT_BUFFER.isTapParryLatched();
            boolean stillPhysicallyHolding = keepStance
                    && mc != null && mc.player != null && mc.options != null && mc.screen == null
                    && mc.options.keyUse.isDown()
                    && !wasTapLatched;
            INPUT_BUFFER.onParryOrInterrupt();
            predictedGuarding = false;
            predictedGuardTicks = 0;
            normalBlockHits = 0;
            guardCooldownTicks = 0;
            serverPhase = Phase.COUNTER_READY;
            primedGrade = perfect ? GuardGrade.PERFECT_GUARD : GuardGrade.PRECISE_GUARD;
            counterWindowTicksRemaining = counterWindowMaxTicks;
            rankHoldTicksRemaining = Math.max(rankHoldTicksRemaining, resolveConfiguredRankHoldTicks(perfect));
            if (stillPhysicallyHolding) {
                holdingCounterGuard = true;
                serverHoldAutoGuard = true;
                applyClientPredictedSlow(mc.player, true);
            } else {
                holdingCounterGuard = false;
                serverHoldAutoGuard = false;
                if (keepStance && mc != null && mc.player != null) {
                    // 轻点弹反已在命中前松手，立刻通知服务端结束按住续挡并流畅归鞘
                    IaijutsuPoseController.setEntityGuarding(mc.player.getId(), false);
                    applyClientPredictedSlow(mc.player, false);
                    if (mc.getConnection() != null) {
                        activeInputId = ++nextInputId;
                        ModNetwork.CHANNEL.sendToServer(IaijutsuGuardInputPacket.guardUp(activeInputId));
                    }
                }
            }
            // 完美 = 澄澈苍蓝强回弹脉冲；精准 = 璀璨鎏金干脆脉冲
            hudScale = perfect ? 1.24F : 1.15F;
            hudScaleVel = perfect ? -1.2F : -0.9F;
            sweepProgress = 0.01F;
            rimFlashAlpha = perfect ? 0.95F : 0.78F;
            rimFlashColor = perfect ? PERFECT_BLUE_FLASH : PRECISE_GOLD_FLASH;
            shakeAmp = Math.max(shakeAmp, perfect ? 0.65F : 0.35F);
        } else if (keepStance) {
            normalBlockHits = Math.min(normalGuardMaxHits, normalBlockHits + 1);
            guardCooldownTicks = Math.max(guardCooldownTicks, guardCooldownMaxTicks);
            int hitsLeft = Math.max(0, normalGuardMaxHits - normalBlockHits);
            hudScale = 0.90F;
            hudScaleVel = 1.9F;
            shakeAmp = Math.max(shakeAmp, hitsLeft <= 1 ? 2.4F : 1.7F);
            rimFlashAlpha = 0.58F;
            rimFlashColor = hitsLeft <= 1 ? 0xFFFF9650 : 0xFFC8DCEB;
        }
    }

    /** 按住右键持续自动续挡命中后续攻击时，立即刷新客户端反击计时条与闪边反馈（不叠加剑势/倍率）。 */
    public static void notifyLocalHoldAutoGuard(boolean perfect) {
        serverPhase = Phase.COUNTER_READY;
        primedGrade = perfect ? GuardGrade.PERFECT_GUARD : GuardGrade.PRECISE_GUARD;
        counterWindowTicksRemaining = counterWindowMaxTicks;
        rankHoldTicksRemaining = Math.max(rankHoldTicksRemaining, resolveConfiguredRankHoldTicks(perfect));
        hudScale = perfect ? 1.15F : 1.10F;
        hudScaleVel = -0.9F;
        sweepProgress = 0.01F;
        rimFlashAlpha = perfect ? 0.82F : 0.68F;
        rimFlashColor = perfect ? PERFECT_BLUE_FLASH : PRECISE_GOLD_FLASH;
        shakeAmp = Math.max(shakeAmp, perfect ? 0.45F : 0.25F);
    }

    public static void notifyLocalGuardBroken() {
        INPUT_BUFFER.onParryOrInterrupt();
        predictedGuarding = false;
        predictedGuardTicks = 0;
        holdingCounterGuard = false;
        serverHoldAutoGuard = false;
        clientRankFrozen = false;
        rankHoldTicksRemaining = 0;
        normalBlockHits = 0;
        counterWindowTicksRemaining = 0;
        guardCooldownTicks = 0;
        primedGrade = GuardGrade.NONE;
        chainBonusCount = 0;
        pressure = 0.0F;
        lastKnownStackInt = 0;
        serverPhase = Phase.VULNERABLE;
        vulnerableTicksRemaining = vulnerableMaxTicks;
        hudScale = 1.18F;
        hudScaleVel = -1.4F;
        shakeAmp = 4.2F;
        rimFlashAlpha = 0.95F;
        rimFlashColor = 0xFFFF384B;
    }

    public static void acceptSync(IaijutsuSyncPacket packet) {
        equipped = packet.equipped();
        holdingBlade = packet.holdingBlade();
        settingsMask = packet.settingsMask() & IaijutsuSettings.VALID_MASK;
        if (!equipped) {
            activeInputId = 0L;
            desyncGuardUpCooldownTicks = 0;
        }

        Phase[] phases = Phase.VALUES;
        Phase incomingPhase = phases[Mth.clamp(packet.phaseOrdinal(), 0, phases.length - 1)];
        boolean matchesLatestInput = packet.inputId() == activeInputId;
        boolean counterReadyNotStale = incomingPhase == Phase.COUNTER_READY
                && (matchesLatestInput || packet.inputId() >= activeInputId);
        boolean acceptPhase = matchesLatestInput
                || incomingPhase == Phase.VULNERABLE
                || counterReadyNotStale
                || !equipped
                || !holdingBlade;

        IaijutsuIroncladState.Params params = IaijutsuIroncladState.getClientParams();
        maxStacks = Math.max(1, params.maxPressureStacks());
        int dynamicStacks = Math.min(maxStacks, (int) Math.floor(Math.max(0.0F, acceptPhase ? packet.pressure() : pressure) + 1.0E-4F));
        perfectWindowTicks = Math.max(1, params.computeEffectivePerfectWindowTicks(dynamicStacks));
        preciseWindowTicks = Math.max(perfectWindowTicks + 1, params.computeEffectivePreciseWindowTicks(dynamicStacks));
        normalGuardMaxHits = Math.max(1, params.normalGuardMaxHits());
        counterWindowMaxTicks = Math.max(1, params.counterLeftClickWindowTicks());
        vulnerableMaxTicks = Math.max(1, params.staggerDurationTicks());
        guardCooldownMaxTicks = Math.max(1, params.emptyReleaseCooldownTicks());

        if (acceptPhase) {
            rankHoldTicksRemaining = Math.max(0, packet.rankHoldTicksRemaining());
            float prevPressure = pressure;
            pressure = Math.max(0.0F, packet.pressure());
            int curStackInt = Math.min(maxStacks, (int) Math.floor(pressure + 1.0E-4F));
            if (equipped && holdingBlade && curStackInt > lastKnownStackInt && pressure >= prevPressure) {
                stackPopIndex = curStackInt - 1;
                stackPopTimer = 1.0F;
                hudScale = Math.max(hudScale, curStackInt >= maxStacks ? 1.09F : 1.05F);
            }
            lastKnownStackInt = curStackInt;

            guardElapsedTicks = Math.max(0, packet.guardElapsedTicks());
            normalBlockHits = Math.max(0, packet.normalBlockHits());
            counterWindowTicksRemaining = Math.max(0, packet.counterWindowTicksRemaining());
            vulnerableTicksRemaining = Math.max(0, packet.vulnerableTicksRemaining());
            GuardGrade[] grades = GuardGrade.VALUES;
            primedGrade = grades[Mth.clamp(packet.primedGradeOrdinal(), 0, grades.length - 1)];
            chainBonusCount = Math.max(0, packet.chainBonusCount());

            int prevCd = guardCooldownTicks;
            serverPhase = incomingPhase;
            serverHoldAutoGuard = packet.holdAutoGuard();
            if (!serverHoldAutoGuard || serverPhase != Phase.COUNTER_READY) {
                holdingCounterGuard = false;
            }
            guardCooldownTicks = Math.max(0, packet.guardCooldownTicks());
            if (serverPhase != Phase.GUARDING && !serverHoldAutoGuard) {
                desyncGuardUpCooldownTicks = 0;
            }
            if (prevCd > 0 && guardCooldownTicks == 0 && serverPhase == Phase.IDLE) {
                triggerCooldownReadyFlash();
            }
        }

        if (!equipped || !holdingBlade || serverPhase == Phase.VULNERABLE || serverPhase == Phase.COUNTER_READY) {
            INPUT_BUFFER.onParryOrInterrupt();
            predictedGuarding = false;
            predictedGuardTicks = 0;
            if (!equipped || !holdingBlade || serverPhase == Phase.VULNERABLE) {
                holdingCounterGuard = false;
                serverHoldAutoGuard = false;
            }
        } else if (matchesLatestInput && serverPhase == Phase.IDLE) {
            if (predictedGuarding) {
                INPUT_BUFFER.onParryOrInterrupt();
                predictedGuarding = false;
                predictedGuardTicks = 0;
                Minecraft mc = Minecraft.getInstance();
                if (mc.player != null) {
                    IaijutsuPoseController.setEntityGuarding(mc.player.getId(), false);
                }
            }
        } else if (serverPhase == Phase.GUARDING && matchesLatestInput) {
            predictedGuardTicks = Math.max(predictedGuardTicks, guardElapsedTicks);
        }
    }

    public static void clear() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null) {
            IaijutsuEventHandler.setClientPredictedGuardSlow(mc.player, false, 1.0D);
        }
        resetStateForTest();
    }

    static void resetStateForTest() {
        equipped = false;
        holdingBlade = false;
        serverPhase = Phase.IDLE;
        pressure = 0.0F;
        guardElapsedTicks = 0;
        normalBlockHits = 0;
        counterWindowTicksRemaining = 0;
        vulnerableTicksRemaining = 0;
        guardCooldownTicks = 0;
        guardCooldownMaxTicks = 10;
        primedGrade = GuardGrade.NONE;
        chainBonusCount = 0;
        settingsMask = IaijutsuSettings.DEFAULT_MASK;
        nextInputId = 0L;
        activeInputId = 0L;
        INPUT_BUFFER.reset();
        predictedGuarding = false;
        predictedGuardTicks = 0;
        serverHoldAutoGuard = false;
        holdingCounterGuard = false;
        clientGuardSlowApplied = false;
        clientGuardSlowPlayer = null;
        desyncGuardUpCooldownTicks = 0;
        clientRankFrozen = false;
        rankHoldTicksRemaining = 0;
        lastFrameNanos = 0L;
        hudScale = 1.0F;
        hudScaleVel = 0.0F;
        shakeAmp = 0.0F;
        sweepProgress = 0.0F;
        rimFlashAlpha = 0.0F;
        lastKnownStackInt = 0;
        stackPopIndex = -1;
        stackPopTimer = 0.0F;
        cooldownReadyFlash = 0.0F;
    }

    static void setClientPredictionForTest(long inputId, Phase phase, boolean predicted) {
        activeInputId = inputId;
        nextInputId = Math.max(nextInputId, inputId);
        serverPhase = phase;
        predictedGuarding = predicted;
    }

    static Phase getServerPhaseForTest() {
        return serverPhase;
    }

    static boolean isPredictedGuardingForTest() {
        return predictedGuarding;
    }

    static long getActiveInputIdForTest() {
        return activeInputId;
    }

    static boolean shouldSendDesyncGuardUp(boolean isEquipped, Phase currentServerPhase,
                                           boolean isPredictedGuarding, boolean isUseDown,
                                           boolean isTapLatched, int cooldownTicks) {
        return shouldSendDesyncGuardUp(isEquipped, currentServerPhase, isPredictedGuarding,
                false, false, isUseDown, isTapLatched, cooldownTicks);
    }

    static boolean shouldSendDesyncGuardUp(boolean isEquipped, Phase currentServerPhase,
                                           boolean isPredictedGuarding,
                                           boolean isServerHoldAutoGuard, boolean isLocalHoldingCounterGuard,
                                           boolean isUseDown, boolean isTapLatched, int cooldownTicks) {
        boolean stuckGuarding = currentServerPhase == Phase.GUARDING && !isPredictedGuarding;
        boolean stuckHoldAuto = isServerHoldAutoGuard && !isLocalHoldingCounterGuard;
        return isEquipped
                && (stuckGuarding || stuckHoldAuto)
                && !isUseDown
                && !isTapLatched
                && cooldownTicks <= 0;
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !player.isAlive() || mc.getConnection() == null) {
            clientRankFrozen = false;
            rankHoldTicksRemaining = 0;
            if (predictedGuarding || holdingCounterGuard || serverHoldAutoGuard
                    || INPUT_BUFFER.isUseKeyTrackedDown() || INPUT_BUFFER.isTapParryLatched()) {
                predictedGuarding = false;
                predictedGuardTicks = 0;
                holdingCounterGuard = false;
                serverHoldAutoGuard = false;
                INPUT_BUFFER.reset();
                if (player != null) {
                    IaijutsuPoseController.setEntityGuarding(player.getId(), false);
                    applyClientPredictedSlow(player, false);
                }
            }
            return;
        }

        if (serverPhase == Phase.COUNTER_READY && counterWindowTicksRemaining > 0) {
            counterWindowTicksRemaining--;
            if (counterWindowTicksRemaining <= 0) {
                serverPhase = Phase.IDLE;
                primedGrade = GuardGrade.NONE;
                chainBonusCount = 0;
                serverHoldAutoGuard = false;
                if (holdingCounterGuard) {
                    holdingCounterGuard = false;
                    IaijutsuPoseController.setEntityGuarding(player.getId(), false);
                    applyClientPredictedSlow(player, false);
                }
            }
        }
        if (serverPhase == Phase.VULNERABLE && vulnerableTicksRemaining > 0) {
            vulnerableTicksRemaining--;
            if (vulnerableTicksRemaining <= 0) {
                serverPhase = Phase.IDLE;
            }
        }
        if (guardCooldownTicks > 0 && effectivePhase() != Phase.GUARDING) {
            guardCooldownTicks--;
            if (guardCooldownTicks == 0) {
                triggerCooldownReadyFlash();
            }
        }
        if (serverPhase == Phase.GUARDING) {
            guardElapsedTicks++;
        }
        if (desyncGuardUpCooldownTicks > 0) {
            desyncGuardUpCooldownTicks--;
        }

        ItemStack mainHandItem = player.getMainHandItem();
        boolean nowHoldingBlade = SlashBladeCompat.isSlashBlade(mainHandItem);
        holdingBlade = nowHoldingBlade;
        // 纳刀静候期间按服务端同步速率平滑推进本地剑势条（严格钳位于下一整数层之下，留待服务端跨层同步包触发准确弹跳动效）
        if (equipped && nowHoldingBlade && effectivePhase() == Phase.IDLE && guardCooldownTicks <= 0
                && SlashBladeCompat.isBladeSheathed(player, mainHandItem)) {
            IaijutsuIroncladState.Params clientParams = IaijutsuIroncladState.getClientParams();
            int autoCap = Math.min(maxStacks, clientParams.effectiveAutoPressureCap());
            float gain = (float) (Math.max(0.0D, clientParams.pressurePerSecond()) / 20.0D);
            if (gain > 0.0F && pressure < autoCap) {
                float nextIntCeiling = (float) (Math.floor(pressure + 1.0E-4F) + 1.0D) - 0.01F;
                float predictedCap = Math.min((float) autoCap, Math.max(pressure, nextIntCeiling));
                if (pressure < predictedCap) {
                    pressure = Math.min(predictedCap, pressure + gain);
                }
            }
        }
        boolean canHoldBlade = equipped && nowHoldingBlade && mc.screen == null;
        boolean currentlyGuarding = predictedGuarding || serverPhase == Phase.GUARDING;
        boolean currentlyHoldingStance = currentlyGuarding || holdingCounterGuard;
        boolean aimingBladeStand = mc.hitResult instanceof EntityHitResult entityHit
                && SlashBladeCompat.isBladeStandEntity(entityHit.getEntity());
        boolean useDown = canHoldBlade && mc.options.keyUse.isDown() && (currentlyHoldingStance || !aimingBladeStand);
        int currentGuardElapsed = effectiveGuardElapsed();

        IaijutsuClientInputBuffer.Action inputAction = INPUT_BUFFER.step(
                useDown,
                canHoldBlade,
                serverPhase == Phase.VULNERABLE,
                currentlyGuarding,
                currentGuardElapsed,
                perfectWindowTicks,
                guardCooldownTicks <= 0
        );

        if (inputAction == IaijutsuClientInputBuffer.Action.START_GUARD) {
            holdingCounterGuard = false;
            serverHoldAutoGuard = false;
            activeInputId = ++nextInputId;
            if (serverPhase == Phase.COUNTER_READY) {
                serverPhase = Phase.GUARDING;
                counterWindowTicksRemaining = 0;
                primedGrade = GuardGrade.NONE;
            }
            predictedGuarding = true;
            predictedGuardTicks = 0;
            normalBlockHits = 0;
            guardCooldownTicks = guardCooldownMaxTicks;
            // 右键架刀立即打断正在进行的 SA 动作或收刀后摇，确保无后摇锁死、零延迟举刀
            SlashBladeCompat.interruptClientComboForGuard(player);
            // 架刀起手弹性弹入 + 完美窗口苍蓝闪边
            hudScale = 0.88F;
            hudScaleVel = 3.2F;
            sweepProgress = 0.01F;
            rimFlashAlpha = 0.65F;
            rimFlashColor = PERFECT_BLUE_FLASH;
            IaijutsuPoseController.setEntityGuarding(player.getId(), true);
            applyClientPredictedSlow(player, true);
            ModNetwork.CHANNEL.sendToServer(IaijutsuGuardInputPacket.guardDown(activeInputId));
        } else if (inputAction == IaijutsuClientInputBuffer.Action.STOP_GUARD) {
            holdingCounterGuard = false;
            serverHoldAutoGuard = false;
            activeInputId = ++nextInputId;
            predictedGuarding = false;
            predictedGuardTicks = 0;
            normalBlockHits = 0;
            guardCooldownTicks = Math.max(guardCooldownTicks, guardCooldownMaxTicks);
            if (serverPhase == Phase.GUARDING) {
                serverPhase = Phase.IDLE;
            }
            hudScale = 0.95F;
            hudScaleVel = 0.7F;
            IaijutsuPoseController.setEntityGuarding(player.getId(), false);
            applyClientPredictedSlow(player, false);
            ModNetwork.CHANNEL.sendToServer(IaijutsuGuardInputPacket.guardUp(activeInputId));
        }

        // 完美/精准格挡后按住右键持续自动续挡：维持架刀移速，松手或反击窗到期立即收刀恢复移速且不加空架冷却
        if (holdingCounterGuard) {
            boolean stillValidCounter = canHoldBlade
                    && serverPhase == Phase.COUNTER_READY
                    && counterWindowTicksRemaining > 0
                    && (primedGrade == GuardGrade.PERFECT_GUARD || primedGrade == GuardGrade.PRECISE_GUARD);
            if (!stillValidCounter || !useDown) {
                holdingCounterGuard = false;
                serverHoldAutoGuard = false;
                IaijutsuPoseController.setEntityGuarding(player.getId(), false);
                applyClientPredictedSlow(player, false);
                if (!useDown || !canHoldBlade) {
                    activeInputId = ++nextInputId;
                    ModNetwork.CHANNEL.sendToServer(IaijutsuGuardInputPacket.guardUp(activeInputId));
                }
            } else {
                applyClientPredictedSlow(player, true);
            }
        }

        if (predictedGuarding) {
            predictedGuardTicks++;
            if (!nowHoldingBlade || serverPhase == Phase.VULNERABLE) {
                INPUT_BUFFER.onParryOrInterrupt();
                predictedGuarding = false;
                predictedGuardTicks = 0;
                IaijutsuPoseController.setEntityGuarding(player.getId(), false);
                applyClientPredictedSlow(player, false);
            }
        } else if (serverPhase != Phase.GUARDING && !holdingCounterGuard) {
            applyClientPredictedSlow(player, false);
        }

        // 自愈兜底：若服务端停留在 GUARDING 或持续续挡态，而客户端已未按右键且不在轻点锁存期内，节流补发一次 GUARD_UP 防止卡死
        if (shouldSendDesyncGuardUp(equipped, serverPhase, predictedGuarding,
                serverHoldAutoGuard, holdingCounterGuard,
                useDown, INPUT_BUFFER.isTapParryLatched(), desyncGuardUpCooldownTicks)) {
            activeInputId = ++nextInputId;
            desyncGuardUpCooldownTicks = 10;
            if (serverPhase == Phase.GUARDING) {
                serverPhase = Phase.IDLE;
            }
            serverHoldAutoGuard = false;
            holdingCounterGuard = false;
            IaijutsuPoseController.setEntityGuarding(player.getId(), false);
            applyClientPredictedSlow(player, false);
            ModNetwork.CHANNEL.sendToServer(IaijutsuGuardInputPacket.guardUp(activeInputId));
        } else if (serverPhase != Phase.GUARDING && !serverHoldAutoGuard) {
            desyncGuardUpCooldownTicks = 0;
        }

        if (rankHoldTicksRemaining > 0) {
            rankHoldTicksRemaining--;
        }
        boolean shouldFreezeRank = equipped && nowHoldingBlade && effectivePhase() != Phase.VULNERABLE;
        if (!shouldFreezeRank) {
            rankHoldTicksRemaining = 0;
        }
        clientRankFrozen = SlashBladeCompat.tickClientConcentrationFreeze(
                player, shouldFreezeRank, clientRankFrozen, rankHoldTicksRemaining > 0);
        SlashBladeCompat.tickClientCounterSaSpeeds(mc.level);
    }

    static int resolveConfiguredRankHoldTicks(boolean perfect) {
        IaijutsuIroncladState.Params params = IaijutsuIroncladState.getClientParams();
        return Math.max(0, perfect
                ? params.perfectGuardRankHoldTicks()
                : params.preciseGuardRankHoldTicks());
    }

    private static void triggerCooldownReadyFlash() {
        cooldownReadyFlash = 1.0F;
        hudScale = Math.max(hudScale, 1.07F);
        hudScaleVel = Math.min(hudScaleVel, 0.4F);
    }

    private static boolean clientGuardSlowApplied;
    private static LocalPlayer clientGuardSlowPlayer;

    private static void applyClientPredictedSlow(LocalPlayer player, boolean guarding) {
        if (!guarding && !clientGuardSlowApplied && player == clientGuardSlowPlayer) {
            return;
        }
        if (!guarding && !clientGuardSlowApplied) {
            clientGuardSlowPlayer = player;
            return;
        }
        double mult = IaijutsuIroncladState.getClientParams().guardMoveSpeedMultiplier();
        IaijutsuEventHandler.setClientPredictedGuardSlow(player, guarding, mult);
        clientGuardSlowApplied = guarding;
        clientGuardSlowPlayer = player;
    }

    private static Phase effectivePhase() {
        if (predictedGuarding && serverPhase != Phase.VULNERABLE) {
            return Phase.GUARDING;
        }
        return serverPhase;
    }

    private static int effectiveGuardElapsed() {
        return predictedGuarding ? Math.max(predictedGuardTicks, guardElapsedTicks) : guardElapsedTicks;
    }

    public static void render(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || !equipped) {
            return;
        }
        if (!isHudEnabled()) {
            return;
        }
        if (!holdingBlade && effectivePhase() != Phase.VULNERABLE) {
            return;
        }

        GuiGraphics graphics = event.getGuiGraphics();
        int width = mc.getWindow().getGuiScaledWidth();
        int height = mc.getWindow().getGuiScaledHeight();
        float partialTick = event.getPartialTick();

        updateMotion();
        renderRankAnchoredBladeGauge(graphics, width, height, partialTick);
    }

    private static void updateMotion() {
        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L
                ? 0.016F
                : Mth.clamp((now - lastFrameNanos) / 1_000_000_000.0F, 0.001F, 0.05F);
        lastFrameNanos = now;
        animTime += dt;

        // 阻尼谐振弹簧驱动整体缩放弹入/回弹
        float acc = (1.0F - hudScale) * 185.0F - hudScaleVel * 16.5F;
        hudScaleVel += acc * dt;
        hudScale = Mth.clamp(hudScale + hudScaleVel * dt, 0.78F, 1.32F);
        if (Math.abs(1.0F - hudScale) < 0.0015F && Math.abs(hudScaleVel) < 0.004F) {
            hudScale = 1.0F;
            hudScaleVel = 0.0F;
        }

        shakePhase += dt * 54.0F;
        shakeAmp *= (float) Math.exp(-dt * 8.5D);
        if (shakeAmp < 0.02F) {
            shakeAmp = 0.0F;
        }

        if (sweepProgress > 0.0F) {
            sweepProgress += dt * 2.7F;
            if (sweepProgress >= 1.0F) {
                sweepProgress = 0.0F;
            }
        }
        rimFlashAlpha = Math.max(0.0F, rimFlashAlpha - dt * 2.8F);
        stackPopTimer = Math.max(0.0F, stackPopTimer - dt * 3.8F);
        cooldownReadyFlash = Math.max(0.0F, cooldownReadyFlash - dt * 2.6F);
    }

    /**
     * 方案 2（上下双条）精准锚定在拔刀剑连击评分（RankRenderer: x = 2W/3, y = H/5, 64×48）正下方：
     * <ul>
     *   <li>上条（64×6 常驻）：10 格剑势条（1~6 格自然蓄势区 + 第 6 格上限刻度 + 7~9 格弹反超充区 + 10 格镜银满势）</li>
     *   <li>下条（64×5 动态）：空闲隐藏，进入架刀前摇/普通格挡/反击窗/空架冷却/破防失衡时弹入展开</li>
     * </ul>
     */
    private static void renderRankAnchoredBladeGauge(GuiGraphics graphics, int width, int height, float partialTick) {
        int barW = 64;
        int pressureBarH = 6;
        int statusBarH = 5;
        int barGap = 3;
        int x = Mth.clamp((width * 2) / 3, 6, Math.max(6, width - barW - 6));
        int y = Mth.clamp(height / 5 + 50, 6, Math.max(6, height - (pressureBarH + barGap + statusBarH) - 6));

        Phase curPhase = effectivePhase();
        int elapsed = effectiveGuardElapsed();
        int stacks = Math.min(maxStacks, (int) Math.floor(pressure + 1.0E-4F));
        IaijutsuIroncladState.Params clientParams = IaijutsuIroncladState.getClientParams();
        int activePerfectWindow = (predictedGuarding && serverPhase != Phase.GUARDING)
                ? Math.max(1, clientParams.computeEffectivePerfectWindowTicks(stacks))
                : Math.max(1, perfectWindowTicks);
        int activePreciseWindow = (predictedGuarding && serverPhase != Phase.GUARDING)
                ? Math.max(activePerfectWindow + 1, clientParams.computeEffectivePreciseWindowTicks(stacks))
                : Math.max(activePerfectWindow + 1, preciseWindowTicks);
        boolean inPerfect = curPhase == Phase.GUARDING && elapsed < activePerfectWindow;
        boolean inPrecise = curPhase == Phase.GUARDING && !inPerfect && elapsed < activePreciseWindow;
        boolean inNormal = curPhase == Phase.GUARDING && !inPerfect && !inPrecise;
        boolean inCooldown = curPhase == Phase.IDLE && guardCooldownTicks > 0;
        boolean showReadyFlash = curPhase == Phase.IDLE && !inCooldown && cooldownReadyFlash > 0.03F;
        boolean showStatusBar = curPhase != Phase.IDLE || inCooldown || showReadyFlash;
        boolean primedPerfect = curPhase == Phase.COUNTER_READY && primedGrade == GuardGrade.PERFECT_GUARD;

        int maxHits = Math.max(1, normalGuardMaxHits);
        int hitsLeft = Math.max(0, maxHits - normalBlockHits);
        boolean lowNormalWarn = inNormal && hitsLeft <= 1 && maxHits > 1;
        float vulnRemainRatio = curPhase == Phase.VULNERABLE
                ? Mth.clamp(Math.max(0.0F, vulnerableTicksRemaining - partialTick) / vulnerableMaxTicks, 0.0F, 1.0F)
                : 0.0F;

        float extraTremorX = 0.0F;
        if (curPhase == Phase.VULNERABLE) {
            extraTremorX = Mth.sin(animTime * 62.0F) * (1.8F * vulnRemainRatio + 0.35F);
        } else if (lowNormalWarn) {
            extraTremorX = Mth.sin(animTime * 48.0F) * 0.45F;
        }
        float sx = Mth.sin(shakePhase * 1.1F) * shakeAmp + extraTremorX;
        float sy = Mth.cos(shakePhase * 1.7F) * shakeAmp * 0.45F;

        boolean full = stacks >= maxStacks;
        int autoCap = Math.max(0, Math.min(maxStacks, clientParams.effectiveAutoPressureCap()));

        // ==================== 1. 上条：常驻剑势条（64×6） ====================
        int pressureBorderCol = curPhase == Phase.VULNERABLE
                ? 0xBB8A2836
                : (full ? FULL_PRESSURE_BORDER_COLOR : 0xAA3A485C);
        int pressureGlowCol = curPhase == Phase.VULNERABLE
                ? 0
                : (full ? FULL_PRESSURE_GLOW_COLOR : 0);

        PoseStack pose = graphics.pose();
        pose.pushPose();
        float pCenterX = x + barW * 0.5F;
        float pCenterY = y + pressureBarH * 0.5F;
        float pScale = showStatusBar ? 1.0F + (hudScale - 1.0F) * 0.25F : hudScale;
        pose.translate(pCenterX + (curPhase == Phase.VULNERABLE ? sx : sx * 0.25F),
                pCenterY + (curPhase == Phase.VULNERABLE ? sy : sy * 0.25F), 0.0F);
        pose.scale(pScale, pScale, 1.0F);
        pose.translate(-pCenterX, -pCenterY, 0.0F);

        if ((pressureGlowCol >>> 24) > 2) {
            graphics.fill(x - 2, y - 2, x + barW + 2, y + pressureBarH + 2, pressureGlowCol);
        }
        graphics.fill(x - 1, y - 1, x + barW + 1, y + pressureBarH + 1, pressureBorderCol);
        graphics.fill(x, y, x + barW, y + pressureBarH, 0xD8090D14);

        int ix = x + 1;
        int iy = y + 1;
        int innerW = barW - 2;
        int pInnerH = pressureBarH - 2;
        int segGap = maxStacks > 16 ? 0 : 1;
        for (int i = 0; i < maxStacks; i++) {
            int segX = ix + (i * innerW) / maxStacks;
            int nextX = ix + ((i + 1) * innerW) / maxStacks;
            int segR = Math.max(segX + 1, i == maxStacks - 1 ? ix + innerW : nextX - segGap);
            boolean overchargeZone = i >= autoCap;
            float segFill = Mth.clamp(pressure - i, 0.0F, 1.0F);
            graphics.fill(segX, iy, segR, iy + pInnerH, overchargeZone ? 0x881A2334 : 0x66222C3A);
            if (segFill > 0.01F) {
                int fillW = Math.max(1, Math.round((segR - segX) * segFill));
                int fillR = Math.min(segR, segX + fillW);
                boolean popping = i == stackPopIndex && stackPopTimer > 0.05F;
                int extraY = popping && stackPopTimer > 0.35F ? 1 : 0;
                if (full) {
                    // 满值剑势：冷冽金属镜银（顶部镜面高光 + 中段拉丝银 + 底部冷钢阴影）
                    int topCol = popping ? lerpColor(FULL_PRESSURE_SILVER_TOP, 0xFFFFFFFF, stackPopTimer) : FULL_PRESSURE_SILVER_TOP;
                    int midCol = popping ? lerpColor(FULL_PRESSURE_SILVER_MID, 0xFFFFFFFF, stackPopTimer) : FULL_PRESSURE_SILVER_MID;
                    int botCol = popping ? lerpColor(FULL_PRESSURE_SILVER_BOT, 0xFFFFFFFF, stackPopTimer) : FULL_PRESSURE_SILVER_BOT;
                    graphics.fill(segX, iy - extraY, fillR, iy + pInnerH + extraY, midCol);
                    graphics.fill(segX, iy - extraY, fillR, iy - extraY + 1, topCol);
                    graphics.fill(segX, iy + pInnerH + extraY - 1, fillR, iy + pInnerH + extraY, botCol);
                } else if (overchargeZone) {
                    // 7~9 层弹反超充区：高亮白银 + 顶部高光棱线
                    int baseCol = 0xFFE4EFFA;
                    int col = popping ? lerpColor(baseCol, 0xFFFFFFFF, stackPopTimer) : baseCol;
                    graphics.fill(segX, iy - extraY, fillR, iy + pInnerH + extraY, col);
                    graphics.fill(segX, iy - extraY, fillR, iy - extraY + 1, 0xFFFFFFFF);
                } else {
                    // 1~6 层自然蓄势区：柔冰浅白
                    int baseCol = 0xFFB8CFE0;
                    int col = popping ? lerpColor(baseCol, 0xFFFFFFFF, stackPopTimer) : baseCol;
                    graphics.fill(segX, iy - extraY, fillR, iy + pInnerH + extraY, col);
                }
            }
        }
        // 自然上限刻度（位于第 autoCap 格右侧，直观区分自然回复区与格挡超充区）
        if (autoCap > 0 && autoCap < maxStacks) {
            int notchX = ix + (autoCap * innerW) / maxStacks - 1;
            graphics.fill(notchX, iy, notchX + 1, iy + pInnerH, 0x80FFFFFF);
        }

        if (!showStatusBar && rimFlashAlpha > 0.02F) {
            int flashCol = withAlpha(rimFlashColor, rimFlashAlpha * 0.85F);
            graphics.fill(x - 1, y - 1, x + barW + 1, y, flashCol);
            graphics.fill(x - 1, y + pressureBarH, x + barW + 1, y + pressureBarH + 1, flashCol);
            graphics.fill(x - 1, y - 1, x, y + pressureBarH + 1, flashCol);
            graphics.fill(x + barW, y - 1, x + barW + 1, y + pressureBarH + 1, flashCol);
        }
        pose.popPose();

        // ==================== 2. 下条：动态格挡/反击/冷却/失衡条（64×5） ====================
        if (!showStatusBar) {
            return;
        }

        int syPos = y + pressureBarH + barGap;
        int borderCol;
        int glowCol = 0;
        switch (curPhase) {
            case GUARDING -> {
                if (inPerfect) {
                    borderCol = PERFECT_BLUE_BORDER;
                    glowCol = 0x4C4AB8FF;
                } else if (inPrecise) {
                    borderCol = 0xDDFFE47A;
                    glowCol = 0x38FFD85A;
                } else {
                    borderCol = lowNormalWarn ? 0xEEFF9650 : 0xBB7B8FA6;
                    glowCol = lowNormalWarn ? 0x40FF8840 : 0x209AB4CC;
                }
            }
            case COUNTER_READY -> {
                float pulse = 0.24F + 0.22F * Mth.sin(animTime * 8.0F);
                if (primedPerfect) {
                    borderCol = chainBonusCount > 0 ? PERFECT_CHAIN_BLUE_BORDER : PERFECT_BLUE_BORDER;
                    glowCol = withAlpha(0x4AB8FF, pulse + (chainBonusCount > 0 ? 0.14F : 0.06F));
                } else {
                    borderCol = PRECISE_GOLD_BORDER;
                    glowCol = withAlpha(0xFFE47A, pulse);
                }
            }
            case VULNERABLE -> {
                float beat = (float) Math.pow(Math.max(0.0F, Mth.sin(animTime * 7.5F)), 4.0D);
                borderCol = 0xFFE83344;
                glowCol = withAlpha(0xE83144, 0.24F + beat * 0.44F);
            }
            default -> {
                if (inCooldown) {
                    borderCol = 0xBB6A7382;
                } else {
                    borderCol = lerpColor(0xFF47576C, 0xFFEAF6FF, cooldownReadyFlash);
                    glowCol = withAlpha(0xDCF2FF, cooldownReadyFlash * 0.45F);
                }
            }
        }

        pose.pushPose();
        float sCenterX = x + barW * 0.5F;
        float sCenterY = syPos + statusBarH * 0.5F;
        pose.translate(sCenterX + sx, sCenterY + sy, 0.0F);
        pose.scale(hudScale, hudScale, 1.0F);
        pose.translate(-sCenterX, -sCenterY, 0.0F);

        if ((glowCol >>> 24) > 2) {
            graphics.fill(x - 2, syPos - 2, x + barW + 2, syPos + statusBarH + 2, glowCol);
        }
        graphics.fill(x - 1, syPos - 1, x + barW + 1, syPos + statusBarH + 1, borderCol);
        graphics.fill(x, syPos, x + barW, syPos + statusBarH, 0xD8090D14);

        int sIy = syPos + 1;
        int sInnerH = statusBarH - 2;

        switch (curPhase) {
            case IDLE -> {
                if (inCooldown) {
                    float smoothCd = Math.max(0.0F, guardCooldownTicks - partialTick);
                    float cdRatio = Mth.clamp(smoothCd / Math.max(1, guardCooldownMaxTicks), 0.0F, 1.0F);
                    int cdW = Math.round(innerW * cdRatio);
                    if (cdW > 0) {
                        graphics.fill(ix, sIy, ix + cdW, sIy + sInnerH, 0xD4959FA8);
                        if (cdW > 1) {
                            graphics.fill(ix + cdW - 1, sIy, ix + cdW, sIy + sInnerH, 0xFFE6EFF8);
                        }
                    }
                } else if (cooldownReadyFlash > 0.03F) {
                    graphics.fill(ix, sIy, ix + innerW, sIy + sInnerH, withAlpha(0xE8F8FF, cooldownReadyFlash * 0.72F));
                }
            }
            case GUARDING -> {
                float smoothElapsed = elapsed + partialTick;
                if (smoothElapsed < activePreciseWindow) {
                    float remain = Mth.clamp(1.0F - smoothElapsed / activePreciseWindow, 0.0F, 1.0F);
                    int fillW = Math.round(innerW * remain);
                    if (fillW > 0) {
                        int[] grad = resolveGuardWindowGradient(smoothElapsed < activePerfectWindow);
                        fillHorizontalGradient(graphics, ix, sIy, fillW, sInnerH, grad[0], grad[1]);
                        if (fillW > 2) {
                            graphics.fill(ix + fillW - 1, sIy, ix + fillW, sIy + sInnerH, 0xFFFFFFFF);
                        }
                    }
                } else {
                    int hitGap = maxHits <= 1 ? 0 : (maxHits > 14 ? 1 : 2);
                    int litCol = lowNormalWarn ? 0xFFFF9650 : 0xFF9AB4CC;
                    for (int i = 0; i < maxHits; i++) {
                        int segX = ix + (i * innerW) / maxHits;
                        int nextX = ix + ((i + 1) * innerW) / maxHits;
                        int segR = Math.max(segX + 1, i == maxHits - 1 ? ix + innerW : nextX - hitGap);
                        graphics.fill(segX, sIy, segR, sIy + sInnerH, i < hitsLeft ? litCol : 0x66222C3A);
                    }
                }
            }
            case COUNTER_READY -> {
                float smoothRemain = Math.max(0.0F, counterWindowTicksRemaining - partialTick);
                float ratio = Mth.clamp(smoothRemain / counterWindowMaxTicks, 0.0F, 1.0F);
                int fillW = Math.round(innerW * ratio);
                if (fillW > 0) {
                    int[] grad = resolveCounterWindowGradient(primedPerfect, chainBonusCount);
                    fillHorizontalGradient(graphics, ix, sIy, fillW, sInnerH, grad[0], grad[1]);
                    if (fillW > 2) {
                        graphics.fill(ix + fillW - 2, sIy, ix + fillW, sIy + sInnerH, 0xFFFFFFFF);
                    }
                }
            }
            case VULNERABLE -> {
                int fillW = Math.round(innerW * vulnRemainRatio);
                if (fillW > 0) {
                    fillHorizontalGradient(graphics, ix, sIy, fillW, sInnerH, 0xFFB81D2C, 0xFFFF4D5E);
                    float beat = (float) Math.pow(Math.max(0.0F, Mth.sin(animTime * 7.5F)), 4.0D);
                    if (beat > 0.05F) {
                        graphics.fill(ix, sIy, ix + fillW, sIy + sInnerH, withAlpha(0xFFD0D6, beat * 0.58F));
                    }
                }
            }
        }

        // 水平高光扫光动效（完美/精准弹反与架刀起手触发）
        if (sweepProgress > 0.0F && sweepProgress < 1.0F) {
            int centerPx = ix - 8 + Math.round(sweepProgress * (innerW + 18));
            int sweepL = Math.max(ix, centerPx - 6);
            int sweepR = Math.min(ix + innerW, centerPx + 6);
            if (sweepR > sweepL) {
                graphics.fill(sweepL, sIy, sweepR, sIy + sInnerH, 0x66FFFFFF);
                int coreL = Math.max(ix, centerPx - 2);
                int coreR = Math.min(ix + innerW, centerPx + 2);
                if (coreR > coreL) {
                    graphics.fill(coreL, sIy, coreR, sIy + sInnerH, 0xCCFFFFFF);
                }
            }
        }

        // 外框瞬时高光闪边
        if (rimFlashAlpha > 0.02F) {
            int flashCol = withAlpha(rimFlashColor, rimFlashAlpha * 0.92F);
            graphics.fill(x - 1, syPos - 1, x + barW + 1, syPos, flashCol);
            graphics.fill(x - 1, syPos + statusBarH, x + barW + 1, syPos + statusBarH + 1, flashCol);
            graphics.fill(x - 1, syPos - 1, x, syPos + statusBarH + 1, flashCol);
            graphics.fill(x + barW, syPos - 1, x + barW + 1, syPos + statusBarH + 1, flashCol);
        }

        pose.popPose();
    }

    private static final int[] GRAD_PERFECT_WINDOW = {PERFECT_WINDOW_BLUE_LEFT, PERFECT_WINDOW_BLUE_RIGHT};
    private static final int[] GRAD_PRECISE_WINDOW = {PRECISE_WINDOW_GOLD_LEFT, PRECISE_WINDOW_GOLD_RIGHT};
    private static final int[] GRAD_PERFECT_CHAIN = {PERFECT_CHAIN_BLUE_LEFT, PERFECT_CHAIN_BLUE_RIGHT};
    private static final int[] GRAD_PERFECT_COUNTER = {PERFECT_BLUE_LEFT, PERFECT_BLUE_RIGHT};
    private static final int[] GRAD_PRECISE_COUNTER = {PRECISE_GOLD_LEFT, PRECISE_GOLD_RIGHT};

    static int[] resolveGuardWindowGradient(boolean inPerfectWindow) {
        return inPerfectWindow ? GRAD_PERFECT_WINDOW : GRAD_PRECISE_WINDOW;
    }

    static int[] resolveCounterWindowGradient(boolean primedPerfect, int chainBonus) {
        if (primedPerfect) {
            return chainBonus > 0 ? GRAD_PERFECT_CHAIN : GRAD_PERFECT_COUNTER;
        }
        return GRAD_PRECISE_COUNTER;
    }

    private static void fillHorizontalGradient(GuiGraphics graphics, int x, int y, int width, int height,
                                               int leftArgb, int rightArgb) {
        if (width <= 0 || height <= 0) {
            return;
        }
        org.joml.Matrix4f pose = graphics.pose().last().pose();
        int aL = (leftArgb >>> 24) & 0xFF, rL = (leftArgb >>> 16) & 0xFF, gL = (leftArgb >>> 8) & 0xFF, bL = leftArgb & 0xFF;
        int aR = (rightArgb >>> 24) & 0xFF, rR = (rightArgb >>> 16) & 0xFF, gR = (rightArgb >>> 8) & 0xFF, bR = rightArgb & 0xFF;
        com.mojang.blaze3d.vertex.VertexConsumer vc = graphics.bufferSource().getBuffer(net.minecraft.client.renderer.RenderType.gui());
        vc.vertex(pose, x, y, 0.0F).color(rL, gL, bL, aL).endVertex();
        vc.vertex(pose, x, y + height, 0.0F).color(rL, gL, bL, aL).endVertex();
        vc.vertex(pose, x + width, y + height, 0.0F).color(rR, gR, bR, aR).endVertex();
        vc.vertex(pose, x + width, y, 0.0F).color(rR, gR, bR, aR).endVertex();
    }

    private static int withAlpha(int rgbOrArgb, float alpha) {
        int a = Mth.clamp(Math.round(alpha * 255.0F), 0, 255);
        return (a << 24) | (rgbOrArgb & 0x00FFFFFF);
    }

    private static int lerpColor(int a, int b, float t) {
        float c = Mth.clamp(t, 0.0F, 1.0F);
        int aa = (a >>> 24) & 0xFF, ar = (a >>> 16) & 0xFF, ag = (a >>> 8) & 0xFF, ab = a & 0xFF;
        int ba = (b >>> 24) & 0xFF, br = (b >>> 16) & 0xFF, bg = (b >>> 8) & 0xFF, bb = b & 0xFF;
        return ((int) (aa + (ba - aa) * c) << 24)
                | ((int) (ar + (br - ar) * c) << 16)
                | ((int) (ag + (bg - ag) * c) << 8)
                | (int) (ab + (bb - ab) * c);
    }
}
