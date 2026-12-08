package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.GooseCuriosMod;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = GooseCuriosMod.MOD_ID, value = Dist.CLIENT)
public final class TaczQuickReloadClientEvents {

    private static Boolean taczLoaded;

    private TaczQuickReloadClientEvents() {
    }

    private static boolean isTaczLoaded() {
        Boolean cached = taczLoaded;
        if (cached != null) {
            return cached;
        }
        ModList list = ModList.get();
        if (list == null) {
            return false;
        }
        boolean result = list.isLoaded("tacz");
        taczLoaded = result;
        return result;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (isTaczLoaded()) {
            TaczQuickReload.onClientTick(event);
        }
        BondWillLocalImpactClient.onClientTick(event);
    }
}
