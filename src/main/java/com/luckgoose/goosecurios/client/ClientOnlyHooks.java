package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.event.NineCalamitiesEventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import org.lwjgl.glfw.GLFW;

public final class ClientOnlyHooks {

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

    public static int getNineCalamitiesWandTypeCount() {
        Player player = Minecraft.getInstance().player;
        return player == null ? 0 : NineCalamitiesEventHandler.getWandTypeCount(player);
    }

    public static double getNineCalamitiesBaseBonusPercent() {
        Player player = Minecraft.getInstance().player;
        return player == null ? 0.0D : NineCalamitiesEventHandler.getBaseBonus(player) * 100.0D;
    }

    public static double getCyberPsychosisLuck() {
        Player player = Minecraft.getInstance().player;
        return player == null ? 0.0D : player.getAttributeValue(Attributes.LUCK);
    }
}
