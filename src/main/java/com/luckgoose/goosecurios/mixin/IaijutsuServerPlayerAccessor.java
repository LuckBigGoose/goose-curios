package com.luckgoose.goosecurios.mixin;

import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * 寸鞘·明镜见切反击 SA 安全边界所需的 {@link ServerPlayer#spawnInvulnerableTime} 访问器。
 */
@Mixin(ServerPlayer.class)
public interface IaijutsuServerPlayerAccessor {

    @Accessor("spawnInvulnerableTime")
    int goose_curios$getSpawnInvulnerableTime();
}
