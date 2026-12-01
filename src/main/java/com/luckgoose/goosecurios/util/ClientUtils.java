package com.luckgoose.goosecurios.util;

import net.minecraftforge.fml.loading.FMLEnvironment;

import java.lang.reflect.InvocationTargetException;

/**
 * 客户端工具类
 * 
 * 提供客户端专用的辅助方法
 * 
 * @author luckgoose
 */
public final class ClientUtils {
    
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
            Class<?> type = Class.forName("com.luckgoose.goosecurios.client.ClientOnlyHooks");
            return type.getMethod(methodName).invoke(null);
        } catch (ClassNotFoundException | NoSuchMethodException | IllegalAccessException | InvocationTargetException e) {
            throw new RuntimeException("Failed to invoke client hook " + methodName, e);
        }
    }
}
