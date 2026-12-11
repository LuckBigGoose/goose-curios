package com.luckgoose.goosecurios.config;

import net.minecraftforge.common.ForgeConfigSpec;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * 共享 ForgeConfigSpec 读取与服务端/客户端参数同步容器工具（复用 ForgeConfigSpec 原生缓存，零重复模板）。
 */
public final class ConfigUtil {

    private ConfigUtil() {
    }

    public static ForgeConfigSpec.Builder builder(String section) {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.push(section);
        return b;
    }

    public static ForgeConfigSpec build(ForgeConfigSpec.Builder builder) {
        builder.pop();
        return builder.build();
    }

    public static <T> T get(ForgeConfigSpec spec, ForgeConfigSpec.ConfigValue<T> value) {
        return spec.isLoaded() ? value.get() : value.getDefault();
    }

    public static String getString(ForgeConfigSpec spec, ForgeConfigSpec.ConfigValue<String> value, String fallback) {
        if (!spec.isLoaded()) {
            return fallback;
        }
        String v = value.get();
        return v != null ? v : fallback;
    }

    public static List<String> getStringList(ForgeConfigSpec spec,
                                             ForgeConfigSpec.ConfigValue<List<? extends String>> value,
                                             List<String> fallback) {
        if (!spec.isLoaded()) {
            return fallback;
        }
        List<? extends String> list = value.get();
        if (list == null) {
            return fallback;
        }
        return list.stream()
                .filter(s -> s != null && !s.isBlank())
                .map(s -> s.trim().toLowerCase(Locale.ROOT))
                .toList();
    }

    /** 服务端缓存 + 联机客户端同步快照统一持有者。 */
    public static final class SyncedParams<T> {
        private final ForgeConfigSpec spec;
        private final T defaults;
        private final Supplier<T> loader;
        private volatile @Nullable T cachedServer;
        private volatile @Nullable T clientSynced;

        public SyncedParams(ForgeConfigSpec spec, T defaults, Supplier<T> loader) {
            this.spec = spec;
            this.defaults = defaults;
            this.loader = loader;
        }

        public T defaults() {
            return defaults;
        }

        public T fromConfig() {
            T cached = cachedServer;
            if (cached != null) {
                return cached;
            }
            if (!spec.isLoaded()) {
                return defaults;
            }
            T loaded = loader.get();
            cachedServer = loaded;
            return loaded;
        }

        public T effective() {
            T synced = clientSynced;
            return synced != null ? synced : fromConfig();
        }

        public void setClientSynced(@Nullable T params) {
            clientSynced = params;
        }

        public void clearClientSynced() {
            clientSynced = null;
        }

        public void invalidate() {
            cachedServer = null;
        }
    }
}
