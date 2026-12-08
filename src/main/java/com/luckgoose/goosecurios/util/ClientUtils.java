package com.luckgoose.goosecurios.util;

import net.minecraftforge.fml.loading.FMLEnvironment;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 客户端工具类
 *
 * 提供客户端专用的辅助方法（缓存反射句柄，避免 Tooltip 每帧重复 Class.forName / getMethod）
 *
 * @author luckgoose
 */
public final class ClientUtils {

    private static final Logger LOGGER = LoggerFactory.getLogger(ClientUtils.class);
    private static volatile Class<?> clientHooksClass;
    private static final Map<String, Method> HOOK_METHOD_CACHE = new ConcurrentHashMap<>();

    private ClientUtils() {
    }

    /**
     * 检测Shift键是否按下
     *
     * 同时检测左右Shift键，任一按下返回true
     *
     * @return Shift键是否按下
     */
    public static boolean isShiftKeyDown() {
        return invokeBoolean("isShiftKeyDown", false);
    }

    public static int getNineCalamitiesWandTypeCount() {
        return invokeInt("getNineCalamitiesWandTypeCount", 0);
    }

    public static double getNineCalamitiesBaseBonusPercent() {
        return invokeDouble("getNineCalamitiesBaseBonusPercent", 0.0D);
    }

    public static double getCyberPsychosisLuck() {
        return invokeDouble("getCyberPsychosisLuck", 0.0D);
    }

    public static int getLovinsWrathWrath() { return invokeInt("getLovinsWrathWrath", 0); }
    public static int getLovinsWrathCompleted() { return invokeInt("getLovinsWrathCompleted", 0); }
    public static boolean isIaijutsuEquipped() { return invokeBoolean("isIaijutsuEquipped", false); }

    private static boolean invokeBoolean(String methodName, boolean fallback) {
        Object result = invokeClientHook(methodName);
        return result instanceof Boolean value ? value : fallback;
    }

    private static int invokeInt(String methodName, int fallback) {
        Object result = invokeClientHook(methodName);
        return result instanceof Integer value ? value : fallback;
    }

    private static double invokeDouble(String methodName, double fallback) {
        Object result = invokeClientHook(methodName);
        return result instanceof Double value ? value : fallback;
    }

    private static Object invokeClientHook(String methodName) {
        if (!FMLEnvironment.dist.isClient()) {
            return null;
        }
        try {
            Method method = HOOK_METHOD_CACHE.computeIfAbsent(methodName, name -> {
                try {
                    Class<?> type = clientHooksClass;
                    if (type == null) {
                        type = Class.forName("com.luckgoose.goosecurios.client.ClientOnlyHooks");
                        clientHooksClass = type;
                    }
                    return type.getMethod(name);
                } catch (ClassNotFoundException | NoSuchMethodException e) {
                    throw new IllegalStateException("Failed to resolve client hook " + name, e);
                }
            });
            return method.invoke(null);
        } catch (IllegalAccessException | InvocationTargetException | RuntimeException e) {
            LOGGER.warn("Failed to invoke client hook {}; falling back to default value", methodName, e);
            return null;
        }
    }
}
