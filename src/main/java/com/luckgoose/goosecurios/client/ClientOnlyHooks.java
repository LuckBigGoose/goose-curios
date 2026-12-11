package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.config.NineCalamitiesConfig;
import com.luckgoose.goosecurios.event.NineCalamitiesEventHandler;
import com.luckgoose.goosecurios.util.ClientUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import org.lwjgl.glfw.GLFW;

public final class ClientOnlyHooks {

    public static final ClientUtils.ClientBridge BRIDGE = new ClientUtils.ClientBridge() {
        @Override
        public boolean isShiftKeyDown() {
            return ClientOnlyHooks.isShiftKeyDown();
        }

        @Override
        public int getNineCalamitiesWandTypeCount() {
            return ClientOnlyHooks.getNineCalamitiesWandTypeCount();
        }

        @Override
        public double getNineCalamitiesBaseBonusPercent() {
            return ClientOnlyHooks.getNineCalamitiesBaseBonusPercent();
        }

        @Override
        public double getCyberPsychosisLuck() {
            return ClientOnlyHooks.getCyberPsychosisLuck();
        }

        @Override
        public int getLovinsWrathWrath() {
            return ClientOnlyHooks.getLovinsWrathWrath();
        }

        @Override
        public int getLovinsWrathCompleted() {
            return ClientOnlyHooks.getLovinsWrathCompleted();
        }

        @Override
        public boolean isIaijutsuEquipped() {
            return ClientOnlyHooks.isIaijutsuEquipped();
        }

        @Override
        public boolean isNineCalamitiesLocalMainHandStack(net.minecraft.world.item.ItemStack stack) {
            return NineCalamitiesClientDisplay.isLocalMainHandStack(stack);
        }
    };

    private ClientOnlyHooks() {
    }

    public static boolean isShiftKeyDown() {
        Minecraft minecraft = Minecraft.getInstance();
        if (!minecraft.isSameThread() || minecraft.getWindow() == null) {
            return false;
        }
        long window = minecraft.getWindow().getWindow();
        return GLFW.glfwGetKey(window, GLFW.GLFW_KEY_LEFT_SHIFT) == GLFW.GLFW_PRESS
                || GLFW.glfwGetKey(window, GLFW.GLFW_KEY_RIGHT_SHIFT) == GLFW.GLFW_PRESS;
    }

    public static int getLovinsWrathWrath() { return LovinsWrathClientState.wrath(); }
    public static int getLovinsWrathCompleted() { return LovinsWrathClientState.completed(); }
    public static boolean isIaijutsuEquipped() { return IaijutsuClientDisplay.isEquipped(); }

    public static int getNineCalamitiesWandTypeCount() {
        Player player = Minecraft.getInstance().player;
        return player == null ? 0 : NineCalamitiesEventHandler.getWandTypeCount(player, NineCalamitiesConfig.getClientParams());
    }

    public static double getNineCalamitiesBaseBonusPercent() {
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return 0.0D;
        }
        NineCalamitiesConfig.Params params = NineCalamitiesConfig.getClientParams();
        int count = NineCalamitiesEventHandler.getWandTypeCount(player, params);
        return NineCalamitiesEventHandler.getBaseBonusForCount(count, params) * 100.0D;
    }

    public static double getCyberPsychosisLuck() {
        Player player = Minecraft.getInstance().player;
        return player == null ? 0.0D : player.getAttributeValue(Attributes.LUCK);
    }
}
