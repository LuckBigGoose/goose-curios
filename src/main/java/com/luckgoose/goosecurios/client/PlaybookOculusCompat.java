package com.luckgoose.goosecurios.client;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.ModList;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;

/**
 * Oculus 光影运行态探测助手（Yuusha 3 专用：仅对接 {@code oculus-1.8.0} 的 {@code net.irisshaders.iris.api.v0.IrisApi}）。
 */
@OnlyIn(Dist.CLIENT)
public final class PlaybookOculusCompat {

    public static final boolean OCULUS_LOADED;
    public static final boolean LOADED;

    private static final MethodHandle MH_SHADER_PACK_IN_USE;
    private static final MethodHandle MH_RENDERING_SHADOW_PASS;

    static {
        ModList list = ModList.get();
        boolean oculus = list != null && list.isLoaded("oculus");
        MethodHandle inUse = null;
        MethodHandle shadow = null;
        if (oculus) {
            try {
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                Class<?> cls = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                Object api = cls.getMethod("getInstance").invoke(null);
                Method mInUse = cls.getMethod("isShaderPackInUse");
                inUse = lookup.unreflect(mInUse).bindTo(api).asType(MethodType.methodType(boolean.class));
                Method mShadow = cls.getMethod("isRenderingShadowPass");
                shadow = lookup.unreflect(mShadow).bindTo(api).asType(MethodType.methodType(boolean.class));
            } catch (Throwable ignored) {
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
