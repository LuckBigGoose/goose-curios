package com.luckgoose.goosecurios.network;

import net.minecraftforge.fml.loading.FMLEnvironment;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class ClientPacketHandlerInvoker {

    private static volatile Class<?> handlersClass;
    private static final Map<MethodKey, Method> METHOD_CACHE = new ConcurrentHashMap<>();

    private record MethodKey(String name, Class<?>[] paramTypes) {
        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof MethodKey other)) return false;
            return name.equals(other.name) && Arrays.equals(paramTypes, other.paramTypes);
        }

        @Override
        public int hashCode() {
            return 31 * name.hashCode() + Arrays.hashCode(paramTypes);
        }
    }

    private ClientPacketHandlerInvoker() {
    }

    public static void invoke(String methodName, Class<?>[] parameterTypes, Object... args) {
        if (!FMLEnvironment.dist.isClient()) {
            return;
        }
        try {
            Method method = METHOD_CACHE.computeIfAbsent(new MethodKey(methodName, parameterTypes), key -> {
                try {
                    Class<?> type = handlersClass;
                    if (type == null) {
                        type = Class.forName("com.luckgoose.goosecurios.client.ClientPacketHandlers");
                        handlersClass = type;
                    }
                    return type.getMethod(key.name(), key.paramTypes());
                } catch (ClassNotFoundException | NoSuchMethodException e) {
                    throw new RuntimeException("Failed to resolve client packet handler " + key.name(), e);
                }
            });
            method.invoke(null, args);
        } catch (IllegalAccessException | InvocationTargetException e) {
            throw new RuntimeException("Failed to invoke client packet handler " + methodName, e);
        }
    }
}
