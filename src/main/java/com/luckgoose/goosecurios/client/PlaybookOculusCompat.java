package com.luckgoose.goosecurios.client;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.ModList;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;

/**
 * Oculus / Iris 光影运行态探测助手（供千面戏谱残影与水平切片撕裂特效做光影管线隔离）。
 *
 * <p>严格区分真正的光影模组（Oculus / Iris）与纯渲染优化模组（Embeddium / Rubidium），
 * 并以静态 {@link MethodHandle} 直接查询光影启用态，避免仅装 Embeddium 时误触发 FBO 深度拷回与高频反射。
 */
@OnlyIn(Dist.CLIENT)
public final class PlaybookOculusCompat {

    /** 仅当真正安装了 Oculus / Iris 光影模组时为 true。 */
    public static final boolean OCULUS_LOADED;
    /** 兼容旧调用点：等同于 {@link #OCULUS_LOADED}（纯 Embeddium/Rubidium 不再误判为 Oculus 光影管线）。 */
    public static final boolean LOADED;

    private static final MethodHandle MH_SHADER_PACK_IN_USE;
    private static final MethodHandle MH_RENDERING_SHADOW_PASS;

    static {
        ModList list = ModList.get();
        boolean oculus = list != null && (list.isLoaded("oculus") || list.isLoaded("iris"));
        MethodHandle inUse = null;
        MethodHandle shadow = null;
        if (oculus) {
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            String[] candidates = {
                    "net.coderbot.iris.api.v0.IrisApi",
                    "net.irisshaders.iris.api.v0.IrisApi"
            };
            for (String clsName : candidates) {
                try {
                    Class<?> cls = Class.forName(clsName);
                    Object api = cls.getMethod("getInstance").invoke(null);
                    Method mInUse = cls.getMethod("isShaderPackInUse");
                    inUse = lookup.unreflect(mInUse).bindTo(api).asType(MethodType.methodType(boolean.class));
                    try {
                        Method mShadow = cls.getMethod("isRenderingShadowPass");
                        shadow = lookup.unreflect(mShadow).bindTo(api).asType(MethodType.methodType(boolean.class));
                    } catch (NoSuchMethodException ignored) {
                    }
                    break;
                } catch (Throwable ignored) {
                }
            }
        }
        OCULUS_LOADED = oculus;
        LOADED = oculus;
        MH_SHADER_PACK_IN_USE = inUse;
        MH_RENDERING_SHADOW_PASS = shadow;
    }

    private PlaybookOculusCompat() {
    }

    public static boolean isShaderPackActive() {
        if (MH_SHADER_PACK_IN_USE == null) {
            return false;
        }
        try {
            return (boolean) MH_SHADER_PACK_IN_USE.invokeExact();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isShadowPass() {
        if (!isShaderPackActive() || MH_RENDERING_SHADOW_PASS == null) {
            return false;
        }
        try {
            return (boolean) MH_RENDERING_SHADOW_PASS.invokeExact();
        } catch (Throwable ignored) {
            return false;
        }
    }
}
