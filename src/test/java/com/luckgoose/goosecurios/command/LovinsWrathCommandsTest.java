package com.luckgoose.goosecurios.command;

import com.luckgoose.goosecurios.advancement.GooseAdvancements;
import com.luckgoose.goosecurios.config.LovinsWrathConfig;
import com.luckgoose.goosecurios.data.LovinsWrathProgressSync;
import com.luckgoose.goosecurios.data.LovinsWrathSavedData;
import com.luckgoose.goosecurios.util.LovinsWrathMilestones.Milestone;
import com.luckgoose.goosecurios.util.LovinsWrathRules;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.SlotResult;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LovinsWrathCommandsTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test void adminCanChangeOfflineProfileProgressAndInvalidThresholdDoesNotMutate() throws Exception {
        var dispatcher = new CommandDispatcher<CommandSourceStack>();
        LovinsWrathCommands.register(dispatcher);
        CommandSourceStack source = mock(CommandSourceStack.class);
        MinecraftServer server = mock(MinecraftServer.class);
        when(source.hasPermission(2)).thenReturn(true);
        when(source.getServer()).thenReturn(server);
        when(server.getPlayerList()).thenReturn(mock(PlayerList.class));
        GameProfile profile = new GameProfile(UUID.randomUUID(), "Tester");
        var target = new LovinsWrathConfig.GrowthTarget(new ResourceLocation("minecraft:zombie"), false,
                List.of(new Milestone(10, 3), new Milestone(20, 5)));
        LovinsWrathSavedData data = new LovinsWrathSavedData();
        try (var config = mockStatic(LovinsWrathConfig.class); var storage = mockStatic(LovinsWrathSavedData.class);
             var profiles = mockStatic(GameProfileArgument.class, CALLS_REAL_METHODS)) {
            config.when(LovinsWrathConfig::growthTargets).thenReturn(List.of(target));
            config.when(LovinsWrathConfig::revision).thenReturn("commands-test");
            storage.when(() -> LovinsWrathSavedData.get(server)).thenReturn(data);
            profiles.when(() -> GameProfileArgument.getGameProfiles(any(), eq("players"))).thenReturn(List.of(profile));
            assertEquals(1, dispatcher.execute("goosecurios lovins_wrath complete Tester target \"minecraft:zombie\" 10", source));
            assertEquals(3, data.wrath(profile.getId()));
            assertThrows(CommandSyntaxException.class, () -> dispatcher.execute(
                    "goosecurios lovins_wrath complete Tester target \"minecraft:zombie\" 11", source));
            assertEquals(3, data.wrath(profile.getId()));
            assertEquals(1, dispatcher.execute("goosecurios lovins_wrath complete Tester all", source));
            assertEquals(8, data.wrath(profile.getId()));
            assertEquals(1, dispatcher.execute("goosecurios lovins_wrath cancel Tester target \"minecraft:zombie\"", source));
            assertEquals(0, data.wrath(profile.getId()));
            dispatcher.execute("goosecurios lovins_wrath complete Tester all", source);
            dispatcher.execute("goosecurios lovins_wrath cancel Tester all", source);
            assertEquals(0, data.completed(profile.getId()));
            config.when(LovinsWrathConfig::reload).thenReturn(false);
            assertEquals(0, dispatcher.execute("goosecurios lovins_wrath reload", source));
            verify(source).sendFailure(any(Component.class));
        }
    }

    @Test void nonAdminCannotRunCommands() {
        var dispatcher = new CommandDispatcher<CommandSourceStack>();
        LovinsWrathCommands.register(dispatcher);
        CommandSourceStack source = mock(CommandSourceStack.class);
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("goosecurios lovins_wrath reload", source));
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("goosecurios lovins_wrath complete @a all", source));
    }

    @Test void completingMilestonesForOnlinePlayerGrantsAdvancementsAndClampsHealth() throws Exception {
        var dispatcher = new CommandDispatcher<CommandSourceStack>();
        LovinsWrathCommands.register(dispatcher);
        CommandSourceStack source = mock(CommandSourceStack.class);
        MinecraftServer server = mock(MinecraftServer.class);
        PlayerList playerList = mock(PlayerList.class);
        when(source.hasPermission(2)).thenReturn(true);
        when(source.getServer()).thenReturn(server);
        when(server.getPlayerList()).thenReturn(playerList);

        UUID playerId = UUID.randomUUID();
        GameProfile profile = new GameProfile(playerId, "OnlineTester");
        ServerPlayer player = mock(ServerPlayer.class);
        Level level = mock(Level.class);
        when(level.isClientSide()).thenReturn(false);
        when(player.level()).thenReturn(level);
        when(player.getUUID()).thenReturn(playerId);
        when(player.getMaxHealth()).thenReturn(20.0F);
        when(player.getHealth()).thenReturn(40.0F);
        when(playerList.getPlayer(playerId)).thenReturn(player);

        var target = new LovinsWrathConfig.GrowthTarget(new ResourceLocation("minecraft:zombie"), false,
                List.of(new Milestone(10, 3)));
        LovinsWrathSavedData data = new LovinsWrathSavedData();
        ItemStack ringStack = new ItemStack(Items.STICK);
        SlotContext slotContext = new SlotContext("ring", player, 0, false, true);

        try (var config = mockStatic(LovinsWrathConfig.class);
             var storage = mockStatic(LovinsWrathSavedData.class);
             var profiles = mockStatic(GameProfileArgument.class, CALLS_REAL_METHODS);
             var rules = mockStatic(LovinsWrathRules.class);
             var sync = mockStatic(LovinsWrathProgressSync.class);
             var adv = mockStatic(GooseAdvancements.class)) {
            config.when(LovinsWrathConfig::growthTargets).thenReturn(List.of(target));
            config.when(LovinsWrathConfig::milestoneCount).thenReturn(1);
            config.when(LovinsWrathConfig::revision).thenReturn("commands-online-test");
            config.when(LovinsWrathConfig::attributes).thenReturn(List.of());
            storage.when(() -> LovinsWrathSavedData.get(server)).thenReturn(data);
            storage.when(() -> LovinsWrathSavedData.get(player.server)).thenReturn(data);
            profiles.when(() -> GameProfileArgument.getGameProfiles(any(), eq("players"))).thenReturn(List.of(profile));
            rules.when(() -> LovinsWrathRules.getLovinsWrath(player)).thenReturn(Optional.of(new SlotResult(slotContext, ringStack)));

            assertEquals(1, dispatcher.execute("goosecurios lovins_wrath complete OnlineTester all", source));
            verify(player).setHealth(20.0F);
            sync.verify(() -> LovinsWrathProgressSync.sendSummary(player));
            adv.verify(() -> GooseAdvancements.trigger(player, GooseAdvancements.LOVIN_FIRST_MILESTONE));
            adv.verify(() -> GooseAdvancements.trigger(player, GooseAdvancements.LOVIN_ALL_MILESTONES));
        }
    }
}
