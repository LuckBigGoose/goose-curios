package com.luckgoose.goosecurios.compat.playbook;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraftforge.common.capabilities.Capability;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.function.Supplier;

/**
 * RoughBlade（兼容 {@code rough_blade} 与 {@code legendary_slash} 两个包名/版本）剑意软桥接类。
 */
final class PlaybookRoughBladeBridge {

    private static final double FALLBACK_MAX_POWER = 200.0D;
    private static final String[][] CANDIDATE_BINDINGS = {
            {"net.exmo.rough_blade.network.LSVARB", "net.exmo.rough_blade.init.RBAttribute"},
            {"net.exmo.legendary_slash.network.LSVARB", "net.exmo.legendary_slash.init.LSAttribute"}
    };

    private static volatile boolean initialized;
    private static volatile boolean available;
    private static Capability<?> playerVarsCap;
    private static Supplier<?> maxSlashPowerSupplier;
    private static Field simpleVarsField;
    private static Method syncPlayerVarsMethod;
    private static Field varNameField;
    private static Method varGetValueMethod;
    private static Method varSetValueMethod;

    private PlaybookRoughBladeBridge() {
    }

    private static void ensureInit() {
        if (initialized) {
            return;
        }
        synchronized (PlaybookRoughBladeBridge.class) {
            if (initialized) {
                return;
            }
            try {
                for (String[] binding : CANDIDATE_BINDINGS) {
                    if (tryBind(binding[0], binding[1])) {
                        available = true;
                        return;
                    }
                }
                available = false;
            } finally {
                initialized = true;
            }
        }
    }

    private static boolean tryBind(String varbClassName, String attrClassName) {
        try {
            Class<?> lsvarb = Class.forName(varbClassName);
            Field capField = lsvarb.getField("PLAYER_VARIABLES_CAPABILITY");
            Capability<?> cap = (Capability<?>) capField.get(null);
            if (cap == null) {
                return false;
            }

            Class<?> playerVarsClass = Class.forName(varbClassName + "$PlayerVariables");
            Field varsField = playerVarsClass.getField("playerSimpleVars");
            Method syncMethod = playerVarsClass.getMethod("syncPlayerVariables", Entity.class);

            Class<?> simpleVarClass = Class.forName(varbClassName + "$playerSimpleVar");
            Field nameField = simpleVarClass.getField("name");
            Method getValMethod = simpleVarClass.getMethod("getValue");
            Method setValMethod = simpleVarClass.getMethod("setValue", Object.class);

            Supplier<?> maxSupplier = null;
            try {
                Class<?> attrClass = Class.forName(attrClassName);
                Field maxField = attrClass.getField("Max_Slash_Power");
                Object obj = maxField.get(null);
                if (obj instanceof Supplier<?> supplier) {
                    maxSupplier = supplier;
                }
            } catch (Throwable ignored) {
            }

            playerVarsCap = cap;
            simpleVarsField = varsField;
            syncPlayerVarsMethod = syncMethod;
            varNameField = nameField;
            varGetValueMethod = getValMethod;
            varSetValueMethod = setValMethod;
            maxSlashPowerSupplier = maxSupplier;
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static void restoreSwordIntent(ServerPlayer player, double maxRatio) {
        if (player == null || maxRatio <= 0.0D) {
            return;
        }
        ensureInit();
        if (!available || playerVarsCap == null) {
            return;
        }
        try {
            Object vars = player.getCapability((Capability) playerVarsCap, null).orElse(null);
            if (vars == null) {
                return;
            }
            Object rawList = simpleVarsField.get(vars);
            if (!(rawList instanceof List<?> list) || list.isEmpty()) {
                return;
            }

            Object targetVar = null;
            for (Object entry : list) {
                if (entry != null && "slash_sa_power".equals(varNameField.get(entry))) {
                    targetVar = entry;
                    break;
                }
            }
            if (targetVar == null) {
                return;
            }

            double maxPower = FALLBACK_MAX_POWER;
            if (maxSlashPowerSupplier != null) {
                Object attrObj = maxSlashPowerSupplier.get();
                if (attrObj instanceof Attribute attr && player.getAttributes().hasAttribute(attr)) {
                    double attrVal = player.getAttributeValue(attr);
                    if (attrVal > 0.0D) {
                        maxPower = attrVal;
                    }
                }
            }

            Object curObj = varGetValueMethod.invoke(targetVar);
            int curPower = curObj instanceof Number n ? n.intValue() : 0;
            int cap = (int) Math.round(maxPower);
            if (curPower >= cap) {
                return;
            }
            int nextPower = computeRestoredSwordIntent(curPower, maxPower, maxRatio);
            if (nextPower <= curPower) {
                return;
            }
            varSetValueMethod.invoke(targetVar, nextPower);
            syncPlayerVarsMethod.invoke(vars, player);
        } catch (Throwable ignored) {
        }
    }

    static int computeRestoredSwordIntent(int curPower, double maxPower, double maxRatio) {
        int cap = (int) Math.round(maxPower);
        if (curPower >= cap || maxRatio <= 0.0D) {
            return curPower;
        }
        int gain = Math.max(1, (int) Math.round(maxPower * maxRatio));
        return Math.min(cap, curPower + gain);
    }
}
