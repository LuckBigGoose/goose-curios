package com.luckgoose.goosecurios.command;

import com.luckgoose.goosecurios.skyblockintro.SkyblockIntroServerHandler;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.Collection;
import java.util.List;

/**
 * 空岛入场动画调试与重播指令：
 * <ul>
 *   <li>{@code /goose skyintro play [<players>]}：立即在任意维度向指定玩家（默认执行者）重播空岛入场动画</li>
 *   <li>{@code /goose skyintro reset [<players>]}：重置指定玩家的首次空岛入场标记</li>
 * </ul>
 */
public final class SkyblockIntroCommands {

    private SkyblockIntroCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("goose")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("skyintro")
                        .then(Commands.literal("play")
                                .executes(ctx -> executePlay(ctx.getSource(), List.of(ctx.getSource().getPlayerOrException())))
                                .then(Commands.argument("players", EntityArgument.players())
                                        .executes(ctx -> executePlay(ctx.getSource(), EntityArgument.getPlayers(ctx, "players")))))
                        .then(Commands.literal("reset")
                                .executes(ctx -> executeReset(ctx.getSource(), List.of(ctx.getSource().getPlayerOrException())))
                                .then(Commands.argument("players", EntityArgument.players())
                                        .executes(ctx -> executeReset(ctx.getSource(), EntityArgument.getPlayers(ctx, "players")))))));
    }

    private static int executePlay(CommandSourceStack source, Collection<ServerPlayer> targets) {
        int played = 0;
        for (ServerPlayer player : targets) {
            if (SkyblockIntroServerHandler.triggerReplay(player)) {
                played++;
            }
        }
        int count = played;
        source.sendSuccess(() -> Component.literal("已为 " + count + " 名玩家触发空岛入场动画重播"), true);
        return played;
    }

    private static int executeReset(CommandSourceStack source, Collection<ServerPlayer> targets) {
        for (ServerPlayer player : targets) {
            SkyblockIntroServerHandler.resetSeen(player);
        }
        int count = targets.size();
        source.sendSuccess(() -> Component.literal("已重置 " + count + " 名玩家的空岛首次入场动画记录"), true);
        return count;
    }
}
