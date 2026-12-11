package com.luckgoose.goosecurios.util;

import com.luckgoose.goosecurios.client.ClientOnlyHooks;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.loading.FMLEnvironment;

/**
 * 客户端工具类
 *
 * 通过 Dist-safe 函数接口桥接客户端实现，零反射、零装箱、零 ConcurrentHashMap 查询。
 *
 * @author luckgoose
 */
public final class ClientUtils {

    public interface ClientBridge {
        default boolean isShiftKeyDown() { return false; }
        default int getNineCalamitiesWandTypeCount() { return 0; }
        default double getNineCalamitiesBaseBonusPercent() { return 0.0D; }
        default double getCyberPsychosisLuck() { return 0.0D; }
        default int getLovinsWrathWrath() { return 0; }
        default int getLovinsWrathCompleted() { return 0; }
        default boolean isIaijutsuEquipped() { return false; }
        default boolean isNineCalamitiesLocalMainHandStack(net.minecraft.world.item.ItemStack stack) { return false; }
    }

    private static final ClientBridge NOOP = new ClientBridge() {};
    private static volatile ClientBridge bridge;

    private ClientUtils() {
    }

    private static ClientBridge bridge() {
        ClientBridge current = bridge;
        if (current != null) {
            return current;
        }
        ClientBridge resolved = NOOP;
        if (FMLEnvironment.dist != null && FMLEnvironment.dist.isClient()) {
            ClientBridge clientBridge = DistExecutor.unsafeCallWhenOn(Dist.CLIENT, () -> () -> ClientOnlyHooks.BRIDGE);
            if (clientBridge != null) {
                resolved = clientBridge;
            }
        }
        bridge = resolved;
        return resolved;
    }

    /**
     * 检测Shift键是否按下
     *
     * 同时检测左右Shift键，任一按下返回true
     *
     * @return Shift键是否按下
     */
    public static boolean isShiftKeyDown() {
        return bridge().isShiftKeyDown();
    }

    public static int getNineCalamitiesWandTypeCount() {
        return bridge().getNineCalamitiesWandTypeCount();
    }

    public static double getNineCalamitiesBaseBonusPercent() {
        return bridge().getNineCalamitiesBaseBonusPercent();
    }

    public static double getCyberPsychosisLuck() {
        return bridge().getCyberPsychosisLuck();
    }

    public static int getLovinsWrathWrath() {
        return bridge().getLovinsWrathWrath();
    }

    public static int getLovinsWrathCompleted() {
        return bridge().getLovinsWrathCompleted();
    }

    public static boolean isIaijutsuEquipped() {
        return bridge().isIaijutsuEquipped();
    }

    public static boolean isNineCalamitiesLocalMainHandStack(net.minecraft.world.item.ItemStack stack) {
        return bridge().isNineCalamitiesLocalMainHandStack(stack);
    }
}
