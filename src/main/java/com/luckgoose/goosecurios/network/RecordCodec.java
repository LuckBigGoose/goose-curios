package com.luckgoose.goosecurios.network;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;

import java.lang.reflect.Constructor;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 轻量 Java Record 网络编解码器（按类缓存 {@link RecordComponent} 与规范构造器，用于多字段配置同步包）。
 */
final class RecordCodec {

    private static final int MAX_COLLECTION_SIZE = 256;
    private static final int MAX_STRING_LEN = 128;

    private record Meta(RecordComponent[] components, Constructor<?> constructor) {}

    private static final ClassValue<Meta> CACHE = new ClassValue<>() {
        @Override
        protected Meta computeValue(Class<?> type) {
            RecordComponent[] comps = type.getRecordComponents();
            Class<?>[] paramTypes = new Class<?>[comps.length];
            for (int i = 0; i < comps.length; i++) {
                comps[i].getAccessor().setAccessible(true);
                paramTypes[i] = comps[i].getType();
            }
            try {
                Constructor<?> ctor = type.getDeclaredConstructor(paramTypes);
                ctor.setAccessible(true);
                return new Meta(comps, ctor);
            } catch (NoSuchMethodException e) {
                throw new IllegalStateException("No canonical constructor for record " + type.getName(), e);
            }
        }
    };

    private RecordCodec() {
    }

    static <T extends Record> void encode(T value, FriendlyByteBuf buf) {
        Meta meta = CACHE.get(value.getClass());
        try {
            for (RecordComponent c : meta.components()) {
                writeValue(c.getType(), c.getAccessor().invoke(value), buf);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Failed to encode record " + value.getClass().getName(), e);
        }
    }

    @SuppressWarnings("unchecked")
    static <T extends Record> T decode(Class<T> type, FriendlyByteBuf buf) {
        Meta meta = CACHE.get(type);
        RecordComponent[] comps = meta.components();
        Object[] args = new Object[comps.length];
        for (int i = 0; i < comps.length; i++) {
            args[i] = readValue(comps[i].getType(), buf);
        }
        try {
            return (T) meta.constructor().newInstance(args);
        } catch (ReflectiveOperationException e) {
            throw new DecoderException("Failed to decode record " + type.getName(), e);
        }
    }

    private static void writeValue(Class<?> type, Object val, FriendlyByteBuf buf) {
        if (type == int.class || type == Integer.class) {
            buf.writeVarInt((Integer) val);
        } else if (type == long.class || type == Long.class) {
            buf.writeVarLong((Long) val);
        } else if (type == double.class || type == Double.class) {
            buf.writeDouble((Double) val);
        } else if (type == float.class || type == Float.class) {
            buf.writeFloat((Float) val);
        } else if (type == boolean.class || type == Boolean.class) {
            buf.writeBoolean((Boolean) val);
        } else if (type == byte.class || type == Byte.class) {
            buf.writeByte((Byte) val);
        } else if (type == String.class) {
            buf.writeUtf(val == null ? "" : (String) val, MAX_STRING_LEN);
        } else if (type.isEnum()) {
            buf.writeVarInt(((Enum<?>) val).ordinal());
        } else if (Set.class.isAssignableFrom(type) || List.class.isAssignableFrom(type)) {
            @SuppressWarnings("unchecked")
            java.util.Collection<String> col = (java.util.Collection<String>) val;
            int n = col == null ? 0 : Math.min(MAX_COLLECTION_SIZE, col.size());
            buf.writeVarInt(n);
            if (col != null) {
                int written = 0;
                for (String s : col) {
                    if (written++ >= n) break;
                    buf.writeUtf(s == null ? "" : s, MAX_STRING_LEN);
                }
            }
        } else if (type.isRecord()) {
            encode((Record) val, buf);
        } else {
            throw new IllegalArgumentException("Unsupported record field type: " + type.getName());
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object readValue(Class<?> type, FriendlyByteBuf buf) {
        if (type == int.class || type == Integer.class) return buf.readVarInt();
        if (type == long.class || type == Long.class) return buf.readVarLong();
        if (type == double.class || type == Double.class) return buf.readDouble();
        if (type == float.class || type == Float.class) return buf.readFloat();
        if (type == boolean.class || type == Boolean.class) return buf.readBoolean();
        if (type == byte.class || type == Byte.class) return buf.readByte();
        if (type == String.class) return buf.readUtf(MAX_STRING_LEN);
        if (type.isEnum()) {
            Object[] constants = type.getEnumConstants();
            int ord = buf.readVarInt();
            return (ord >= 0 && ord < constants.length) ? constants[ord] : constants[0];
        }
        if (Set.class.isAssignableFrom(type) || List.class.isAssignableFrom(type)) {
            int n = buf.readVarInt();
            if (n < 0 || n > MAX_COLLECTION_SIZE) {
                throw new DecoderException("Invalid collection size: " + n);
            }
            if (Set.class.isAssignableFrom(type)) {
                Set<String> set = new LinkedHashSet<>(n);
                for (int i = 0; i < n; i++) set.add(buf.readUtf(MAX_STRING_LEN));
                return set;
            }
            List<String> list = new ArrayList<>(n);
            for (int i = 0; i < n; i++) list.add(buf.readUtf(MAX_STRING_LEN));
            return list;
        }
        if (type.isRecord()) {
            return decode((Class<? extends Record>) type, buf);
        }
        throw new DecoderException("Unsupported record field type: " + type.getName());
    }
}
