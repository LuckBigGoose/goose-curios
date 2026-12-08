package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.GooseCuriosMod;
import com.luckgoose.goosecurios.mixin.client.GameRendererPostEffectAccessor;
import com.luckgoose.goosecurios.mixin.client.PostChainAccessor;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 全局后处理特效协调器
 *
 * <p>统一管理多个饰品的后处理着色器优先级与光影兼容回退，防止互相抢占 {@code GameRenderer.currentEffect()}。
 *
 * <p>性能：每个特效的 {@link PostChain} 只构建一次并缓存，切换时仅挂载/卸下 GameRenderer 的后处理槽位，
 * 不再经由 {@code loadEffect}/{@code shutdownEffect} 反复解析 JSON、编译链接 GLSL 与分配帧缓冲
 * （此前每次格挡成功都会在渲染线程上完整重建一次着色器链，造成明显卡顿）。
 */
public final class BondWillPostEffectCoordinator {
    private static final Logger LOGGER = LoggerFactory.getLogger(BondWillPostEffectCoordinator.class);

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

    /** 已构建的着色器链缓存（仅渲染线程访问）。 */
    private static final Map<Effect, PostChain> CACHE = new EnumMap<>(Effect.class);
    /** 构建失败的特效（如资源缺失/驱动不支持），在下次资源重载前不再重试，避免逐 tick 重复编译与刷日志。 */
    private static final Set<Effect> FAILED = EnumSet.noneOf(Effect.class);
    /** 当前由本协调器挂载到 GameRenderer 上的缓存链；若被外部关闭/替换则视为失效。 */
    private static PostChain attachedChain;

    // Iris / OptiFine API 反射句柄缓存，避免每 tick/帧重复 Class.forName / getMethod / getField
    private static boolean irisReflectionResolved;
    private static Object irisApiInstance;
    private static Method irisIsShaderPackInUse;
    private static Field optiFineShaderPackLoadedField;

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
                if (!irisReflectionResolved) {
                    irisReflectionResolved = true;
                    String[] apiCandidates = {
                            "net.coderbot.iris.api.v0.IrisApi",
                            "net.irisshaders.iris.api.v0.IrisApi"
                    };
                    for (String apiName : apiCandidates) {
                        try {
                            Class<?> apiCls = Class.forName(apiName,
                                    false, BondWillPostEffectCoordinator.class.getClassLoader());
                            irisApiInstance = apiCls.getMethod("getInstance").invoke(null);
                            irisIsShaderPackInUse = apiCls.getMethod("isShaderPackInUse");
                            break;
                        } catch (Throwable ignored) {
                        }
                    }
                }
                if (irisIsShaderPackInUse == null) {
                    return true;
                }
                Object inUse = irisIsShaderPackInUse.invoke(irisApiInstance);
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
                if (optiFineShaderPackLoadedField == null) {
                    Class<?> shadersCls = Class.forName("net.optifine.shaders.Shaders",
                            false, BondWillPostEffectCoordinator.class.getClassLoader());
                    optiFineShaderPackLoadedField = shadersCls.getField("shaderPackLoaded");
                }
                return optiFineShaderPackLoadedField.getBoolean(null);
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
            Class<?> shadersCls = Class.forName("net.optifine.shaders.Shaders",
                    false, BondWillPostEffectCoordinator.class.getClassLoader());
            optiFineShaderPackLoadedField = shadersCls.getField("shaderPackLoaded");
            found = true;
        } catch (Throwable ignored) {
            found = false;
        }
        optiFineDetected = found;
        return found;
    }

    public static void request(Minecraft minecraft, Effect effect) {
        if (isExternalShaderModLoaded()) {
            if (loaded != null || attachedChain != null) {
                apply(minecraft);
            }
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

    /**
     * 仅清除指定饰品自己的特效请求，不影响其他饰品正在播放的后处理（例如邦德同步包不应打断见切冲击）。
     */
    public static void clear(Minecraft minecraft, Effect... effects) {
        boolean changed = false;
        for (Effect effect : effects) {
            if (effect.requested) {
                effect.requested = false;
                changed = true;
            }
        }
        if (changed) {
            apply(minecraft);
        }
    }

    public static void clear(Minecraft minecraft) {
        for (Effect effect : Effect.values()) {
            effect.requested = false;
        }
        if (minecraft == null || minecraft.gameRenderer == null) {
            return;
        }
        dropStaleAttachment(minecraft);
        PostChain current = minecraft.gameRenderer.currentEffect();
        if (isManaged(current)) {
            detach(minecraft, current);
        }
        loaded = null;
    }

    /**
     * 预构建指定特效的着色器链（编译一次即缓存），在饰品装备时调用即可把首帧编译开销移出战斗瞬间。
     */
    public static void prewarm(Minecraft minecraft, Effect effect) {
        if (minecraft == null || minecraft.gameRenderer == null || CACHE.containsKey(effect) || FAILED.contains(effect)) {
            return;
        }
        if (isExternalShaderModLoaded()) {
            return;
        }
        obtainChain(minecraft, effect);
    }

    /** 释放全部缓存的着色器链（资源重载 / 断开连接时调用）。 */
    public static void invalidateCache(Minecraft minecraft) {
        if (minecraft != null && minecraft.gameRenderer != null) {
            dropStaleAttachment(minecraft);
            if (attachedChain != null && minecraft.gameRenderer.currentEffect() == attachedChain) {
                ((GameRendererPostEffectAccessor) minecraft.gameRenderer).goose_curios$setPostEffect(null);
            }
        }
        attachedChain = null;
        loaded = null;
        for (PostChain cached : CACHE.values()) {
            try {
                cached.close();
            } catch (Exception ignored) {
            }
        }
        CACHE.clear();
        FAILED.clear();
        for (Effect effect : Effect.values()) {
            effect.requested = false;
        }
    }

    private static void apply(Minecraft minecraft) {
        if (minecraft == null || minecraft.gameRenderer == null) {
            return;
        }
        dropStaleAttachment(minecraft);
        Effect desired = isExternalShaderModLoaded() ? null : desiredEffect();
        PostChain current = minecraft.gameRenderer.currentEffect();
        if (desired == null) {
            if (isManaged(current)) {
                detach(minecraft, current);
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
            detach(minecraft, current);
        }
        if (attach(minecraft, desired)) {
            loaded = desired;
        } else {
            desired.requested = false;
            loaded = null;
        }
    }

    /**
     * 若我们挂载的缓存链已被外部替换或关闭（原版 loadEffect/shutdownEffect、资源重载、旁观实体视角等），
     * 则该实例已被 close，必须从缓存中剔除，绝不可再次挂载。
     */
    private static void dropStaleAttachment(Minecraft minecraft) {
        if (attachedChain == null) {
            return;
        }
        if (minecraft.gameRenderer.currentEffect() != attachedChain) {
            PostChain stale = attachedChain;
            CACHE.values().removeIf(cached -> cached == stale);
            attachedChain = null;
            loaded = null;
            // 若是被外部模组直接覆盖槽位而未调用 shutdownEffect/close，主动释放离屏缓冲防止显存泄漏；
            // 若原版已 close（swap target frameBufferId == -1），绝不二次 close 以免重复 memFree 崩溃。
            if (hasOpenCustomTarget(stale, minecraft.getMainRenderTarget())) {
                try {
                    stale.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private static boolean hasOpenCustomTarget(PostChain chain, RenderTarget mainTarget) {
        try {
            List<PostPass> passes = ((PostChainAccessor) chain).goose_curios$getPasses();
            if (passes == null) {
                return false;
            }
            for (PostPass pass : passes) {
                if (pass == null) {
                    continue;
                }
                if (pass.inTarget != null && pass.inTarget != mainTarget && pass.inTarget.frameBufferId > 0) {
                    return true;
                }
                if (pass.outTarget != null && pass.outTarget != mainTarget && pass.outTarget.frameBufferId > 0) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static void detach(Minecraft minecraft, PostChain current) {
        if (current != null && current == attachedChain) {
            // 仅卸下槽位，保留已编译的着色器链以供下次直接复用
            ((GameRendererPostEffectAccessor) minecraft.gameRenderer).goose_curios$setPostEffect(null);
            attachedChain = null;
        } else {
            minecraft.gameRenderer.shutdownEffect();
        }
    }

    private static boolean attach(Minecraft minecraft, Effect effect) {
        PostChain chain = obtainChain(minecraft, effect);
        if (chain == null) {
            return false;
        }
        int w = minecraft.getWindow().getWidth();
        int h = minecraft.getWindow().getHeight();
        PostChainAccessor sizeAccessor = (PostChainAccessor) chain;
        if (sizeAccessor.goose_curios$getScreenWidth() != w || sizeAccessor.goose_curios$getScreenHeight() != h) {
            runPreservingFramebuffer(minecraft, () -> chain.resize(w, h));
        }
        GameRendererPostEffectAccessor accessor = (GameRendererPostEffectAccessor) minecraft.gameRenderer;
        accessor.goose_curios$setPostEffect(chain);
        accessor.goose_curios$setEffectActive(true);
        attachedChain = chain;
        return true;
    }

    private static PostChain obtainChain(Minecraft minecraft, Effect effect) {
        PostChain cached = CACHE.get(effect);
        if (cached != null) {
            return cached;
        }
        if (FAILED.contains(effect)) {
            return null;
        }
        int prevReadFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int prevDrawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int[] prevViewport = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, prevViewport);
        try {
            PostChain chain = new PostChain(minecraft.getTextureManager(), minecraft.getResourceManager(),
                    minecraft.getMainRenderTarget(), effect.shader);
            chain.resize(minecraft.getWindow().getWidth(), minecraft.getWindow().getHeight());
            CACHE.put(effect, chain);
            return chain;
        } catch (Exception e) {
            LOGGER.warn("Failed to build post effect {}", effect.shader, e);
            FAILED.add(effect);
            return null;
        } finally {
            restoreFramebuffer(minecraft, prevReadFbo, prevDrawFbo, prevViewport);
        }
    }

    private static void runPreservingFramebuffer(Minecraft minecraft, Runnable action) {
        int prevReadFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int prevDrawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int[] prevViewport = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, prevViewport);
        try {
            action.run();
        } finally {
            restoreFramebuffer(minecraft, prevReadFbo, prevDrawFbo, prevViewport);
        }
    }

    private static void restoreFramebuffer(Minecraft minecraft, int prevReadFbo, int prevDrawFbo, int[] prevViewport) {
        RenderTarget main = minecraft.getMainRenderTarget();
        if (main != null && (prevDrawFbo <= 0 || prevDrawFbo == main.frameBufferId)) {
            main.bindWrite(true);
        } else {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, prevReadFbo);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, prevDrawFbo);
            if (prevViewport[2] > 0 && prevViewport[3] > 0) {
                RenderSystem.viewport(prevViewport[0], prevViewport[1], prevViewport[2], prevViewport[3]);
            }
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
        if (current == attachedChain) {
            return true;
        }
        for (Effect effect : Effect.values()) {
            if (current.getName().contains(effect.nameFragment)) {
                return true;
            }
        }
        return false;
    }
}
