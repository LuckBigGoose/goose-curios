package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.GooseCuriosMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;

/**
 * 全局后处理特效协调器
 *
 * <p>统一管理多个饰品的后处理着色器优先级与光影兼容回退，防止互相抢占 {@code GameRenderer.currentEffect()}。
 */
public final class BondWillPostEffectCoordinator {
    public enum Effect {
        TIME_STOP_GRAY(new ResourceLocation(GooseCuriosMod.MOD_ID, "shaders/post/bond_will_timestop_gray.json"), "bond_will_timestop_gray", 0),
        PUNCH(new ResourceLocation(GooseCuriosMod.MOD_ID, "shaders/post/bond_will_punch.json"), "bond_will_punch", 1),
        IAIJUTSU_IMPACT(new ResourceLocation(GooseCuriosMod.MOD_ID, "shaders/post/iaijutsu_impact.json"), "iaijutsu_impact", 2),
        PLAYBOOK_FINALE(new ResourceLocation(GooseCuriosMod.MOD_ID, "shaders/post/playbook_finale.json"), "playbook_finale", 2);

        private final ResourceLocation shader;
        private final String nameFragment;
        private final int priority;
        private boolean requested;

        Effect(ResourceLocation shader, String nameFragment, int priority) {
            this.shader = shader;
            this.nameFragment = nameFragment;
            this.priority = priority;
        }
    }

    private static Effect loaded;

    private static Boolean optiFineDetected;

    private BondWillPostEffectCoordinator() {
    }

    /**
     * 检测外部第三方光影管线是否处于启用状态（兼容 Oculus/Iris 与 Forge 1.20.1 OptiFine TransformationService）。
     * 若安装了光影模组但玩家未启用光影包，则仍允许正常渲染顿帧与冲击后处理。
     */
    public static boolean isExternalShaderModLoaded() {
        ModList modList = ModList.get();
        if (modList != null && (modList.isLoaded("oculus") || modList.isLoaded("iris"))) {
            try {
                Class<?> apiCls = Class.forName("net.irisshaders.iris.api.v0.IrisApi",
                        false, BondWillPostEffectCoordinator.class.getClassLoader());
                Object instance = apiCls.getMethod("getInstance").invoke(null);
                Object inUse = apiCls.getMethod("isShaderPackInUse").invoke(instance);
                if (inUse instanceof Boolean b) {
                    return b;
                }
            } catch (Throwable ignored) {
                return true;
            }
            return true;
        }
        if ((modList != null && modList.isLoaded("optifine")) || isOptiFinePresent()) {
            try {
                Class<?> shadersCls = Class.forName("net.optifine.shaders.Shaders",
                        false, BondWillPostEffectCoordinator.class.getClassLoader());
                return shadersCls.getField("shaderPackLoaded").getBoolean(null);
            } catch (Throwable ignored) {
                return true;
            }
        }
        return false;
    }

    private static boolean isOptiFinePresent() {
        Boolean cached = optiFineDetected;
        if (cached != null) {
            return cached;
        }
        boolean found;
        try {
            Class.forName("net.optifine.shaders.Shaders", false, BondWillPostEffectCoordinator.class.getClassLoader());
            found = true;
        } catch (Throwable ignored) {
            found = false;
        }
        optiFineDetected = found;
        return found;
    }

    public static void request(Minecraft minecraft, Effect effect) {
        if ((effect == Effect.IAIJUTSU_IMPACT || effect == Effect.PLAYBOOK_FINALE) && isExternalShaderModLoaded()) {
            return;
        }
        effect.requested = true;
        apply(minecraft);
    }

    public static void release(Minecraft minecraft, Effect effect) {
        if (!effect.requested) {
            return;
        }
        effect.requested = false;
        apply(minecraft);
    }

    public static boolean isCurrent(Minecraft minecraft, Effect effect) {
        PostChain current = minecraft.gameRenderer.currentEffect();
        return current != null && current.getName().contains(effect.nameFragment);
    }

    public static void clear(Minecraft minecraft) {
        for (Effect effect : Effect.values()) {
            effect.requested = false;
        }
        PostChain current = minecraft.gameRenderer.currentEffect();
        if (isManaged(current)) {
            minecraft.gameRenderer.shutdownEffect();
        }
        loaded = null;
    }

    private static void apply(Minecraft minecraft) {
        if (minecraft == null || minecraft.gameRenderer == null) {
            return;
        }
        Effect desired = desiredEffect();
        PostChain current = minecraft.gameRenderer.currentEffect();
        if (desired == null) {
            if (isManaged(current)) {
                minecraft.gameRenderer.shutdownEffect();
            }
            loaded = null;
            return;
        }
        if (current != null && current.getName().contains(desired.nameFragment)) {
            loaded = desired;
            return;
        }
        if (current != null && !isManaged(current)) {
            return;
        }
        if (isManaged(current)) {
            minecraft.gameRenderer.shutdownEffect();
        }
        try {
            minecraft.gameRenderer.loadEffect(desired.shader);
            loaded = desired;
        } catch (Exception ignored) {
            desired.requested = false;
            loaded = null;
        }
    }

    private static Effect desiredEffect() {
        Effect desired = null;
        for (Effect effect : Effect.values()) {
            if (effect.requested && (desired == null || effect.priority > desired.priority)) {
                desired = effect;
            }
        }
        return desired;
    }

    private static boolean isManaged(PostChain current) {
        if (current == null) {
            return false;
        }
        for (Effect effect : Effect.values()) {
            if (current.getName().contains(effect.nameFragment)) {
                return true;
            }
        }
        return loaded != null;
    }
}
