package com.luckgoose.goosecurios.mixin.client;

import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.PostChain;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * GameRenderer 后处理槽位访问器：允许协调器挂载/卸下已缓存的 {@link PostChain}，
 * 避免每次触发特效都经由 {@code loadEffect}/{@code shutdownEffect} 重新编译着色器与分配帧缓冲。
 */
@Mixin(GameRenderer.class)
public interface GameRendererPostEffectAccessor {
    @Accessor("postEffect")
    void goose_curios$setPostEffect(PostChain chain);

    @Accessor("effectActive")
    void goose_curios$setEffectActive(boolean active);
}
