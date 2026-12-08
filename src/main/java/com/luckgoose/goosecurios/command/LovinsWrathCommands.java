package com.luckgoose.goosecurios.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.luckgoose.goosecurios.config.LovinsWrathConfig;
import com.luckgoose.goosecurios.data.LovinsWrathProgressSync;
import com.luckgoose.goosecurios.data.LovinsWrathSavedData;
import com.luckgoose.goosecurios.event.LovinsWrathEventHandler;
import com.luckgoose.goosecurios.item.LovinsWrathItem;
import com.luckgoose.goosecurios.network.LovinsWrathConfigPacket;
import com.luckgoose.goosecurios.network.ModNetwork;
import com.luckgoose.goosecurios.util.LovinsWrathRules;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.PacketDistributor;

import java.util.List;

public final class LovinsWrathCommands {
    private LovinsWrathCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("goosecurios")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("lovins_wrath")
                        .then(Commands.literal("reload").executes(LovinsWrathCommands::reload))
                        .then(change("complete", true))
                        .then(change("cancel", false))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> change(String name, boolean complete) {
        return Commands.literal(name).then(Commands.argument("players", GameProfileArgument.gameProfile())
                .then(Commands.literal("all").executes(context -> change(context, complete, null, null)))
                .then(Commands.literal("target")
                        .then(Commands.argument("target", StringArgumentType.string())
                                .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                        LovinsWrathConfig.growthTargets().stream()
                                                .map(target -> StringArgumentType.escapeIfRequired(target.key())), builder))
                                .executes(context -> change(context, complete, StringArgumentType.getString(context, "target"), null))
                                .then(Commands.argument("kills", IntegerArgumentType.integer(1))
                                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                                LovinsWrathConfig.growthTargets().stream()
                                                        .filter(target -> target.key().equals(StringArgumentType.getString(context, "target")))
                                                        .flatMap(target -> target.milestones().stream())
                                                        .map(milestone -> Integer.toString(milestone.kills())), builder))
                                        .executes(context -> change(context, complete,
                                                StringArgumentType.getString(context, "target"), IntegerArgumentType.getInteger(context, "kills")))))));
    }

    private static int change(CommandContext<CommandSourceStack> context, boolean complete,
                              String key, Integer threshold) throws CommandSyntaxException {
        List<LovinsWrathConfig.GrowthTarget> targets = LovinsWrathConfig.growthTargets().stream()
                .filter(target -> key == null || target.key().equals(key)).toList();
        if (targets.isEmpty() || threshold != null && targets.stream()
                .noneMatch(target -> target.milestones().stream().anyMatch(m -> m.kills() == threshold))) {
            throw new SimpleCommandExceptionType(Component.translatable("commands.goose_curios.lovins_wrath.unknown")).create();
        }
        var server = context.getSource().getServer();
        var profiles = GameProfileArgument.getGameProfiles(context, "players");
        var data = LovinsWrathSavedData.get(server);
        int changed = 0;
        for (var profile : profiles) {
            changed += data.setMilestones(profile.getId(), targets, threshold, complete);
            ServerPlayer player = server.getPlayerList().getPlayer(profile.getId());
            if (player != null) {
                refreshPlayer(player);
            }
        }
        int count = changed;
        context.getSource().sendSuccess(() -> Component.translatable(
                complete ? "commands.goose_curios.lovins_wrath.completed" : "commands.goose_curios.lovins_wrath.canceled",
                profiles.size(), count), true);
        return profiles.size();
    }

    private static int reload(CommandContext<CommandSourceStack> context) {
        if (!LovinsWrathConfig.reload()) {
            context.getSource().sendFailure(Component.translatable("commands.goose_curios.lovins_wrath.reload_failed"));
            return 0;
        }
        var server = context.getSource().getServer();
        LovinsWrathSavedData.get(server).refreshAllRecords();
        ModNetwork.CHANNEL.send(PacketDistributor.ALL.noArg(), new LovinsWrathConfigPacket(LovinsWrathConfig.serverJson()));
        server.getPlayerList().getPlayers().forEach(LovinsWrathCommands::refreshPlayer);
        context.getSource().sendSuccess(() -> Component.translatable("commands.goose_curios.lovins_wrath.reloaded"), true);
        return 1;
    }

    private static void refreshPlayer(ServerPlayer player) {
        LovinsWrathRules.getLovinsWrath(player).ifPresent(result -> {
            LovinsWrathSavedData.get(player.server).updateSummary(result.stack(), player.getUUID());
            LovinsWrathRules.dropOtherCurios(player, result.slotContext().identifier(), result.slotContext().index());
            LovinsWrathRules.dropInvalidArmor(player);
            LovinsWrathItem.clampHealth(player);
            LovinsWrathEventHandler.scheduleHealthClamp(player);
        });
        LovinsWrathProgressSync.sendSummary(player);
        LovinsWrathEventHandler.checkMilestoneAdvancements(player);
    }
}
