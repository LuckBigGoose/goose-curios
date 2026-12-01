package com.luckgoose.goosecurios.command;

import com.luckgoose.goosecurios.config.LovinsWrathConfig;
import com.luckgoose.goosecurios.data.LovinsWrathSavedData;
import com.luckgoose.goosecurios.util.LovinsWrathMilestones.Milestone;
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
import net.minecraft.server.players.PlayerList;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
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
}
