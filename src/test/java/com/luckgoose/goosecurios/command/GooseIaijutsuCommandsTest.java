package com.luckgoose.goosecurios.command;

import com.luckgoose.goosecurios.compat.slashblade.IaijutsuEventHandler;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState.AutoGuardMode;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class GooseIaijutsuCommandsTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @AfterEach
    void cleanup() {
        IaijutsuIroncladState.clearAll();
    }

    @Test
    void selfTargetLuckgooseAndHuanghuangSwitchAndToggleCleanly() throws Exception {
        var dispatcher = new CommandDispatcher<CommandSourceStack>();
        GooseIaijutsuCommands.register(dispatcher);

        UUID selfId = UUID.randomUUID();
        ServerPlayer self = mockPlayer(selfId, "Tester");
        CommandSourceStack source = mockAdminSource(self);

        assertEquals(AutoGuardMode.NONE, IaijutsuIroncladState.getAutoGuardMode(selfId));

        // 1. /goose i am luckgoose -> PERFECT
        assertEquals(1, dispatcher.execute("goose i am luckgoose", source));
        assertEquals(AutoGuardMode.PERFECT, IaijutsuIroncladState.getAutoGuardMode(selfId));

        // 2. /goose i am huanghuang -> 直接切换为 PRECISE
        assertEquals(1, dispatcher.execute("goose i am huanghuang", source));
        assertEquals(AutoGuardMode.PRECISE, IaijutsuIroncladState.getAutoGuardMode(selfId));

        // 3. 再次执行 /goose i am huanghuang -> 关闭（NONE）
        assertEquals(1, dispatcher.execute("goose i am huanghuang", source));
        assertEquals(AutoGuardMode.NONE, IaijutsuIroncladState.getAutoGuardMode(selfId));

        // 4. 再次开启 luckgoose 后使用 /goose i am off 关闭
        assertEquals(1, dispatcher.execute("goose i am luckgoose", source));
        assertEquals(AutoGuardMode.PERFECT, IaijutsuIroncladState.getAutoGuardMode(selfId));
        assertEquals(1, dispatcher.execute("goose i am off", source));
        assertEquals(AutoGuardMode.NONE, IaijutsuIroncladState.getAutoGuardMode(selfId));
    }

    @Test
    void specifiedPlayersSupportSingleAndMultiTargetSelectors() throws Exception {
        var dispatcher = new CommandDispatcher<CommandSourceStack>();
        GooseIaijutsuCommands.register(dispatcher);

        UUID p1Id = UUID.randomUUID();
        UUID p2Id = UUID.randomUUID();
        ServerPlayer p1 = mockPlayer(p1Id, "LuckGoose");
        ServerPlayer p2 = mockPlayer(p2Id, "HuangHuang");
        CommandSourceStack source = mockAdminSource(p1);

        try (var entities = mockStatic(EntityArgument.class, CALLS_REAL_METHODS)) {
            entities.when(() -> EntityArgument.getPlayers(any(), eq("players"))).thenReturn(List.of(p2));
            assertEquals(1, dispatcher.execute("goose i am luckgoose HuangHuang", source));
            assertEquals(AutoGuardMode.NONE, IaijutsuIroncladState.getAutoGuardMode(p1Id));
            assertEquals(AutoGuardMode.PERFECT, IaijutsuIroncladState.getAutoGuardMode(p2Id));

            // 多目标：p1 未开启、p2 已开启 PERFECT -> 全体统一开启 PERFECT
            entities.when(() -> EntityArgument.getPlayers(any(), eq("players"))).thenReturn(List.of(p1, p2));
            assertEquals(2, dispatcher.execute("goose i am luckgoose @a", source));
            assertEquals(AutoGuardMode.PERFECT, IaijutsuIroncladState.getAutoGuardMode(p1Id));
            assertEquals(AutoGuardMode.PERFECT, IaijutsuIroncladState.getAutoGuardMode(p2Id));

            // 全体均已开启 PERFECT -> 再次执行统一关闭
            assertEquals(2, dispatcher.execute("goose i am luckgoose @a", source));
            assertEquals(AutoGuardMode.NONE, IaijutsuIroncladState.getAutoGuardMode(p1Id));
            assertEquals(AutoGuardMode.NONE, IaijutsuIroncladState.getAutoGuardMode(p2Id));

            // 多目标切换为 huanghuang 并通过 off 关闭
            assertEquals(2, dispatcher.execute("goose i am huanghuang @a", source));
            assertEquals(AutoGuardMode.PRECISE, IaijutsuIroncladState.getAutoGuardMode(p1Id));
            assertEquals(AutoGuardMode.PRECISE, IaijutsuIroncladState.getAutoGuardMode(p2Id));

            assertEquals(2, dispatcher.execute("goose i am off @a", source));
            assertEquals(AutoGuardMode.NONE, IaijutsuIroncladState.getAutoGuardMode(p1Id));
            assertEquals(AutoGuardMode.NONE, IaijutsuIroncladState.getAutoGuardMode(p2Id));
        }
    }

    @Test
    void nonAdminCannotRunGooseAutoGuardCommands() {
        var dispatcher = new CommandDispatcher<CommandSourceStack>();
        GooseIaijutsuCommands.register(dispatcher);
        CommandSourceStack nonAdmin = mock(CommandSourceStack.class);
        when(nonAdmin.hasPermission(2)).thenReturn(false);

        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("goose i am luckgoose", nonAdmin));
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("goose i am huanghuang @a", nonAdmin));
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("goose i am off", nonAdmin));
    }

    @Test
    void iaijutsuEventHandlerRegistersGooseCommands() throws Exception {
        var dispatcher = new CommandDispatcher<CommandSourceStack>();
        RegisterCommandsEvent event = mock(RegisterCommandsEvent.class);
        when(event.getDispatcher()).thenReturn(dispatcher);

        new IaijutsuEventHandler().onRegisterCommands(event);

        UUID id = UUID.randomUUID();
        ServerPlayer player = mockPlayer(id, "Admin");
        CommandSourceStack source = mockAdminSource(player);
        assertEquals(1, dispatcher.execute("goose i am luckgoose", source));
        assertEquals(AutoGuardMode.PERFECT, IaijutsuIroncladState.getAutoGuardMode(id));
    }

    private static ServerPlayer mockPlayer(UUID uuid, String name) {
        ServerPlayer player = mock(ServerPlayer.class);
        when(player.getUUID()).thenReturn(uuid);
        when(player.getName()).thenReturn(Component.literal(name));
        return player;
    }

    private static CommandSourceStack mockAdminSource(ServerPlayer executor) throws Exception {
        CommandSourceStack source = mock(CommandSourceStack.class);
        when(source.hasPermission(2)).thenReturn(true);
        when(source.getPlayerOrException()).thenReturn(executor);
        return source;
    }
}
