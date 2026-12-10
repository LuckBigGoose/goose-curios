package com.luckgoose.goosecurios.command;

import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState.AutoGuardMode;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * 寸鞘·明镜见切自动格挡测试指令：
 * <ul>
 *   <li>{@code /goose i am luckgoose [<players>]}：切换指定玩家（默认执行者）自动完美格挡</li>
 *   <li>{@code /goose i am huanghuang [<players>]}：切换指定玩家（默认执行者）自动精准格挡</li>
 *   <li>{@code /goose i am off [<players>]}：关闭指定玩家（默认执行者）的自动格挡测试模式</li>
 * </ul>
 */
public final class GooseIaijutsuCommands {
    private GooseIaijutsuCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("goose")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("i")
                        .then(Commands.literal("am")
                                .then(buildModeBranch("luckgoose", AutoGuardMode.PERFECT))
                                .then(buildModeBranch("huanghuang", AutoGuardMode.PRECISE))
                                .then(buildOffBranch()))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> buildModeBranch(String literal, AutoGuardMode mode) {
        return Commands.literal(literal)
                .executes(ctx -> executeToggle(ctx.getSource(), List.of(ctx.getSource().getPlayerOrException()), mode))
                .then(Commands.argument("players", EntityArgument.players())
                        .executes(ctx -> executeToggle(ctx.getSource(), EntityArgument.getPlayers(ctx, "players"), mode)));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> buildOffBranch() {
        return Commands.literal("off")
                .executes(ctx -> executeDisable(ctx.getSource(), List.of(ctx.getSource().getPlayerOrException())))
                .then(Commands.argument("players", EntityArgument.players())
                        .executes(ctx -> executeDisable(ctx.getSource(), EntityArgument.getPlayers(ctx, "players"))));
    }

    private static int executeToggle(CommandSourceStack source, Collection<ServerPlayer> targets, AutoGuardMode requestedMode) {
        if (targets.isEmpty()) {
            return 0;
        }
        List<UUID> uuids = new ArrayList<>(targets.size());
        for (ServerPlayer player : targets) {
            uuids.add(player.getUUID());
        }
        AutoGuardMode applied = applyModeToggle(uuids, requestedMode);
        String targetLabel = describeTargets(targets);
        String message = formatToggleFeedback(targetLabel, requestedMode, applied);
        source.sendSuccess(() -> Component.literal(message), true);
        return targets.size();
    }

    private static int executeDisable(CommandSourceStack source, Collection<ServerPlayer> targets) {
        if (targets.isEmpty()) {
            return 0;
        }
        List<UUID> uuids = new ArrayList<>(targets.size());
        for (ServerPlayer player : targets) {
            uuids.add(player.getUUID());
        }
        disableModes(uuids);
        String targetLabel = describeTargets(targets);
        source.sendSuccess(() -> Component.literal("已为 " + targetLabel + " 关闭寸鞘自动格挡测试模式"), true);
        return targets.size();
    }

    static AutoGuardMode applyModeToggle(Collection<UUID> targetUuids, AutoGuardMode requestedMode) {
        boolean allAlreadyInRequestedMode = !targetUuids.isEmpty();
        for (UUID uuid : targetUuids) {
            if (IaijutsuIroncladState.getAutoGuardMode(uuid) != requestedMode) {
                allAlreadyInRequestedMode = false;
                break;
            }
        }
        AutoGuardMode applied = allAlreadyInRequestedMode ? AutoGuardMode.NONE : requestedMode;
        for (UUID uuid : targetUuids) {
            IaijutsuIroncladState.setAutoGuardMode(uuid, applied);
        }
        return applied;
    }

    static void disableModes(Collection<UUID> targetUuids) {
        for (UUID uuid : targetUuids) {
            IaijutsuIroncladState.clearAutoGuardMode(uuid);
        }
    }

    static String formatToggleFeedback(String targetLabel, AutoGuardMode requestedMode, AutoGuardMode appliedMode) {
        String modeLabel = requestedMode == AutoGuardMode.PERFECT
                ? "自动完美格挡（luckgoose）"
                : "自动精准格挡（huanghuang）";
        if (appliedMode == AutoGuardMode.NONE) {
            return "已为 " + targetLabel + " 关闭" + modeLabel;
        }
        return "已为 " + targetLabel + " 开启" + modeLabel + "（佩戴寸鞘·明镜见切且手持拔刀剑时生效）";
    }

    private static String describeTargets(Collection<ServerPlayer> targets) {
        if (targets.size() == 1) {
            ServerPlayer only = targets.iterator().next();
            Component name = only.getName();
            return name != null ? name.getString() : only.getUUID().toString();
        }
        return targets.size() + " 名玩家";
    }
}
