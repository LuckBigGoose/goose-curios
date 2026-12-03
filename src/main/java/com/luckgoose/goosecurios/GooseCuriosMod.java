package com.luckgoose.goosecurios;

import com.luckgoose.goosecurios.compat.irons.BookburnerEventHandler;
import com.luckgoose.goosecurios.compat.irons.IronsCompat;
import com.luckgoose.goosecurios.compat.malum.MalumCompat;
import com.luckgoose.goosecurios.compat.malum.UndertakerEventHandler;
import com.luckgoose.goosecurios.compat.playbook.PlaybookEventHandler;
import com.luckgoose.goosecurios.compat.playbook.PlaybookStyleResolver;
import com.luckgoose.goosecurios.compat.receiver.GunWitchsReceiverEventHandler;
import com.luckgoose.goosecurios.compat.receiver.TaczReceiverBridge;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuEventHandler;
import com.luckgoose.goosecurios.compat.slashblade.SlashBladeCompat;
import com.luckgoose.goosecurios.compat.tacz.BondWillTaczEvents;
import com.luckgoose.goosecurios.compat.tacz.CyberPsychosisTaczEvents;
import com.luckgoose.goosecurios.config.BondWillConfig;
import com.luckgoose.goosecurios.config.BookburnerConfig;
import com.luckgoose.goosecurios.config.CyberPsychosisConfig;
import com.luckgoose.goosecurios.config.GooseClientConfig;
import com.luckgoose.goosecurios.config.GunWitchsReceiverConfig;
import com.luckgoose.goosecurios.config.IaijutsuIroncladConfig;
import com.luckgoose.goosecurios.config.LovinsWrathConfig;
import com.luckgoose.goosecurios.config.NineCalamitiesConfig;
import com.luckgoose.goosecurios.config.ThousandMasksConfig;
import com.luckgoose.goosecurios.config.UndertakerLanternConfig;
import com.luckgoose.goosecurios.event.GoetyEventBridge;
import com.luckgoose.goosecurios.event.LovinsWrathEventHandler;
import com.luckgoose.goosecurios.event.NineCalamitiesEventHandler;
import com.luckgoose.goosecurios.init.ModCreativeTabs;
import com.luckgoose.goosecurios.init.ModEffects;
import com.luckgoose.goosecurios.init.ModItems;
import com.luckgoose.goosecurios.init.ModSounds;
import com.luckgoose.goosecurios.network.ModNetwork;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Goose Curios - 主模组类
 *
 * @author luckgoose
 */
@Mod(GooseCuriosMod.MOD_ID)
public class GooseCuriosMod {

    public static final String MOD_ID = "goose_curios";

    private static final Logger LOGGER = LoggerFactory.getLogger(GooseCuriosMod.class);

    public GooseCuriosMod() {
        LOGGER.info("Initializing Goose Curios Mod v{}",
                ModLoadingContext.get().getActiveContainer().getModInfo().getVersion());

        try {
            IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
            ModItems.register(modBus);
            ModEffects.register(modBus);
            ModSounds.register(modBus);
            ModCreativeTabs.register(modBus);

            ModNetwork.register();

            registerConfigs();

            registerEventHandlers();
            LOGGER.info("Goose Curios Mod initialization completed successfully");

        } catch (Exception e) {
            LOGGER.error("Failed to initialize Goose Curios Mod", e);
            throw new RuntimeException("Goose Curios Mod initialization failed", e);
        }
    }

    private void registerConfigs() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                NineCalamitiesConfig.SPEC, "goose/goose-curios/nine-calamities.toml");
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                CyberPsychosisConfig.SPEC, "goose/goose-curios/cyber-psychosis.toml");
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                BondWillConfig.SPEC, "goose/goose-curios/bond-will.toml");
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                IaijutsuIroncladConfig.SPEC, "goose/goose-curios/iaijutsu-ironclad.toml");
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                BookburnerConfig.SPEC, "goose/goose-curios/bookburner-tongue-stud.toml");
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                UndertakerLanternConfig.SPEC, "goose/goose-curios/undertaker-lantern.toml");
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                GunWitchsReceiverConfig.SPEC, "goose/goose-curios/gun-witchs-receiver.toml");
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                ThousandMasksConfig.SPEC, "goose/goose-curios/thousand-masks-playbook.toml");
        LovinsWrathConfig.load();
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT,
                GooseClientConfig.SPEC, "goose/goose-curios/client.toml");
    }

    private void registerEventHandlers() {
        NineCalamitiesEventHandler nineCalamitiesEventHandler = new NineCalamitiesEventHandler();
        MinecraftForge.EVENT_BUS.register(nineCalamitiesEventHandler);
        GoetyEventBridge.register(nineCalamitiesEventHandler);

        MinecraftForge.EVENT_BUS.register(new CyberPsychosisTaczEvents());
        MinecraftForge.EVENT_BUS.register(new BondWillTaczEvents());
        MinecraftForge.EVENT_BUS.register(new LovinsWrathEventHandler());
        MinecraftForge.EVENT_BUS.register(new IaijutsuEventHandler());
        SlashBladeCompat.registerIfLoaded();
        MinecraftForge.EVENT_BUS.register(new BookburnerEventHandler());
        IronsCompat.registerIfLoaded();
        MinecraftForge.EVENT_BUS.register(new UndertakerEventHandler());
        MalumCompat.registerIfLoaded();
        MinecraftForge.EVENT_BUS.register(new GunWitchsReceiverEventHandler());
        TaczReceiverBridge.registerIfLoaded();
        MinecraftForge.EVENT_BUS.register(new PlaybookEventHandler());
        PlaybookStyleResolver.registerModBridges();
    }
}
