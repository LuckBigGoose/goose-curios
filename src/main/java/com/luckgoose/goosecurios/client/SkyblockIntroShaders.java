package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.GooseCuriosMod;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/** 空岛入场动画核心着色器注册器。 */
@Mod.EventBusSubscriber(modid = GooseCuriosMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class SkyblockIntroShaders {

    @Nullable
    private static ShaderInstance planetShader;
    @Nullable
    private static ShaderInstance riftDarkShader;
    @Nullable
    private static ShaderInstance riftEnergyShader;

    private SkyblockIntroShaders() {
    }

    @SubscribeEvent
    public static void onRegisterShaders(RegisterShadersEvent event) throws IOException {
        event.registerShader(
                new ShaderInstance(
                        event.getResourceProvider(),
                        new ResourceLocation(GooseCuriosMod.MOD_ID, "skyblock_planet"),
                        DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL),
                shader -> planetShader = shader);

        event.registerShader(
                new ShaderInstance(
                        event.getResourceProvider(),
                        new ResourceLocation(GooseCuriosMod.MOD_ID, "skyblock_rift_dark"),
                        DefaultVertexFormat.POSITION_TEX),
                shader -> riftDarkShader = shader);

        event.registerShader(
                new ShaderInstance(
                        event.getResourceProvider(),
                        new ResourceLocation(GooseCuriosMod.MOD_ID, "skyblock_rift_energy"),
                        DefaultVertexFormat.POSITION_TEX),
                shader -> riftEnergyShader = shader);
    }

    @Nullable
    public static ShaderInstance getPlanetShader() {
        return planetShader;
    }

    @Nullable
    public static ShaderInstance getRiftDarkShader() {
        return riftDarkShader;
    }

    @Nullable
    public static ShaderInstance getRiftEnergyShader() {
        return riftEnergyShader;
    }
}
