package com.luckgoose.goosecurios.client;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Method;

/**
 * Oculus / Iris 光影运行态探测助手（供千面戏谱残影与水平切片撕裂特效做光影管线隔离）。
 */
@OnlyIn(Dist.CLIENT)
public final class PlaybookOculusCompat {

    public static final boolean LOADED;
    private static final Object API;
    private static final Method M_SHADER_PACK_IN_USE;
    private static final Method M_RENDERING_SHADOW_PASS;

    static {
        ModList list = ModList.get();
        boolean loaded = list != null && (list.isLoaded("oculus")
                || list.isLoaded("iris")
                || list.isLoaded("embeddium")
                || list.isLoaded("rubidium"));
        Object api = null;
        Method inUse = null;
        Method shadow = null;
        if (loaded) {
            String[] candidates = {
                    "net.coderbot.iris.api.v0.IrisApi",
                    "net.irisshaders.iris.api.v0.IrisApi"
            };
            for (String clsName : candidates) {
                try {
                    Class<?> cls = Class.forName(clsName);
                    api = cls.getMethod("getInstance").invoke(null);
                    inUse = cls.getMethod("isShaderPackInUse");
                    try {
                        shadow = cls.getMethod("isRenderingShadowPass");
                    } catch (NoSuchMethodException ignored) {
                    }
                    break;
                } catch (Throwable ignored) {
                }
            }
        }
        LOADED = loaded;
        API = api;
        M_SHADER_PACK_IN_USE = inUse;
        M_RENDERING_SHADOW_PASS = shadow;
    }

    private PlaybookOculusCompat() {
    }

    public static boolean isShaderPackActive() {
        if (API != null && M_SHADER_PACK_IN_USE != null) {
            try {
                return Boolean.TRUE.equals(M_SHADER_PACK_IN_USE.invoke(API));
            } catch (Throwable ignored) {
                return false;
            }
        }
        return false;
    }

    public static boolean isShadowPass() {
        if (!isShaderPackActive()) {
            return false;
        }
        if (API != null && M_RENDERING_SHADOW_PASS != null) {
            try {
                return Boolean.TRUE.equals(M_RENDERING_SHADOW_PASS.invoke(API));
            } catch (Throwable ignored) {
                return false;
            }
        }
        return false;
    }
}
