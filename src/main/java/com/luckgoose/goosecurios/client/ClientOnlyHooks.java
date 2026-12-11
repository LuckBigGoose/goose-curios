package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.config.NineCalamitiesConfig;
import com.luckgoose.goosecurios.event.NineCalamitiesEventHandler;
import com.luckgoose.goosecurios.util.ClientUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

public final class ClientOnlyHooks {

    public static final ClientUtils.ClientBridge BRIDGE = new ClientUtils.ClientBridge() {
        @Override
        public boolean isShiftKeyDown() {
            Minecraft mc = Minecraft.getInstance();
            if (!mc.isSameThread() || mc.getWindow() == null) {
                return false;
            }
            long window = mc.getWindow().getWindow();
            return GLFW.glfwGetKey(window, GLFW.GLFW_KEY_LEFT_SHIFT) == GLFW.GLFW_PRESS
                    || GLFW.glfwGetKey(window, GLFW.GLFW_KEY_RIGHT_SHIFT) == GLFW.GLFW_PRESS;
        }

        @Override
        public int getNineCalamitiesWandTypeCount() {
            Player p = Minecraft.getInstance().player;
            return p == null ? 0 : NineCalamitiesEventHandler.getWandTypeCount(p, NineCalamitiesConfig.getClientParams());
        }

        @Override
        public double getNineCalamitiesBaseBonusPercent() {
            Player p = Minecraft.getInstance().player;
            if (p == null) {
                return 0.0D;
            }
            NineCalamitiesConfig.Params params = NineCalamitiesConfig.getClientParams();
            return NineCalamitiesEventHandler.getBaseBonusForCount(
                    NineCalamitiesEventHandler.getWandTypeCount(p, params), params) * 100.0D;
        }

        @Override
        public double getCyberPsychosisLuck() {
            Player p = Minecraft.getInstance().player;
            return p == null ? 0.0D : p.getAttributeValue(Attributes.LUCK);
        }

        @Override
        public int getLovinsWrathWrath() {
            return LovinsWrathClientState.wrath();
        }

        @Override
        public int getLovinsWrathCompleted() {
            return LovinsWrathClientState.completed();
        }

        @Override
        public boolean isIaijutsuEquipped() {
            return IaijutsuClientDisplay.isEquipped();
        }

        @Override
        public boolean isNineCalamitiesLocalMainHandStack(ItemStack stack) {
            return NineCalamitiesClientDisplay.isLocalMainHandStack(stack);
        }
    };

    private ClientOnlyHooks() {
    }
}
