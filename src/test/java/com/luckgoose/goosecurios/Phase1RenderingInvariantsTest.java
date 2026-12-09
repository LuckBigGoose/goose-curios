package com.luckgoose.goosecurios;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.luckgoose.goosecurios.client.TacticalPanelProjection;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class Phase1RenderingInvariantsTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static String readResource(String path) throws Exception {
        try (InputStream in = Phase1RenderingInvariantsTest.class.getResourceAsStream(path)) {
            assertNotNull(in, "Missing resource: " + path);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void timeStopPostChainIsFusedToTwoPassesWithIgnShader() throws Exception {
        JsonObject postJson = JsonParser.parseString(
                readResource("/assets/goose_curios/shaders/post/bond_will_timestop_gray.json")).getAsJsonObject();
        JsonArray passes = postJson.getAsJsonArray("passes");
        assertEquals(2, passes.size(), "Fused TimeStop PostChain should have exactly 2 passes (aberration+desat -> blit)");
        assertEquals("goose_curios:bond_will_timestop_aberration", passes.get(0).getAsJsonObject().get("name").getAsString());
        assertEquals("blit", passes.get(1).getAsJsonObject().get("name").getAsString());

        JsonObject progJson = JsonParser.parseString(
                readResource("/assets/goose_curios/shaders/program/bond_will_timestop_aberration.json")).getAsJsonObject();
        boolean hasSaturation = false;
        for (var elem : progJson.getAsJsonArray("uniforms")) {
            if ("Saturation".equals(elem.getAsJsonObject().get("name").getAsString())) {
                hasSaturation = true;
            }
        }
        assertTrue(hasSaturation, "Fused aberration shader program JSON must declare Saturation uniform");

        String fsh = readResource("/assets/goose_curios/shaders/program/bond_will_timestop_aberration.fsh");
        assertTrue(fsh.contains("uniform float Saturation;"), "GLSL must declare Saturation uniform");
        assertTrue(fsh.contains("const int STEPS = 12;"), "GLSL should use 12-step IGN radial loop");
        assertFalse(fsh.contains("i < 50"), "Legacy 50-tap loop should be removed");
    }

    @Test
    void impactAndFinaleProgramsUseBlitVertexShader() throws Exception {
        JsonObject finale = JsonParser.parseString(
                readResource("/assets/goose_curios/shaders/program/playbook_finale.json")).getAsJsonObject();
        JsonObject impact = JsonParser.parseString(
                readResource("/assets/goose_curios/shaders/program/iaijutsu_impact.json")).getAsJsonObject();
        assertEquals("blit", finale.get("vertex").getAsString());
        assertEquals("blit", impact.get("vertex").getAsString());
    }

    @Test
    void tacticalPanelProjectionReusesInstanceWhenUnchangedAndRoundTripsAccurately() {
        TacticalPanelProjection p1 = TacticalPanelProjection.reuseOrCreate(
                null, 640, 360, 120, 60, 260, 200, 0.0F, 0.5F, -6.5F, 1.1F, 520.0F);
        TacticalPanelProjection p2 = TacticalPanelProjection.reuseOrCreate(
                p1, 640, 360, 120, 60, 260, 200, 0.0F, 0.5F, -6.5F, 1.1F, 520.0F);
        assertSame(p1, p2, "Unchanged parameters should reuse existing TacticalPanelProjection instance");

        TacticalPanelProjection p3 = TacticalPanelProjection.reuseOrCreate(
                p1, 640, 360, 120, 60, 260, 200, 0.0F, 0.5F, -7.2F, 1.1F, 520.0F);
        assertNotSame(p1, p3, "Changed yaw must build a fresh projection");

        // Exact project -> unproject round-trip check
        TacticalPanelProjection.LocalPoint screen = p1.project(130.0F, 95.0F);
        TacticalPanelProjection.LocalPoint back = p1.unproject(screen.x(), screen.y());
        assertNotNull(back);
        assertEquals(130.0D, back.x(), 1.0E-3D);
        assertEquals(95.0D, back.y(), 1.0E-3D);
    }
}
