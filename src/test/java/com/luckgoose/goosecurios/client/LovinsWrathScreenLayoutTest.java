package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.config.LovinsWrathConfig.GrowthTarget;
import com.luckgoose.goosecurios.util.LovinsWrathMilestones.Milestone;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class LovinsWrathScreenLayoutTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @AfterEach
    void cleanup() {
        LovinsWrathClientState.clear();
    }

    @Test
    void tinyViewportNeverProducesNanScrollOrNegativeMaxScroll() throws Exception {
        LovinsWrathScreen screen = new LovinsWrathScreen(null, mock(AbstractContainerMenu.class), mock(Slot.class));
        Field listTop = LovinsWrathScreen.class.getDeclaredField("listTop");
        Field listBottom = LovinsWrathScreen.class.getDeclaredField("listBottom");
        Field scroll = LovinsWrathScreen.class.getDeclaredField("scroll");
        Method maxScroll = LovinsWrathScreen.class.getDeclaredMethod("maxScroll");
        Method dragScrollbar = LovinsWrathScreen.class.getDeclaredMethod("dragScrollbar", double.class);
        listTop.setAccessible(true);
        listBottom.setAccessible(true);
        scroll.setAccessible(true);
        maxScroll.setAccessible(true);
        dragScrollbar.setAccessible(true);

        listTop.setInt(screen, 106);
        listBottom.setInt(screen, 106);
        assertEquals(0, (int) maxScroll.invoke(screen));
        dragScrollbar.invoke(screen, 106.0D);
        double currentScroll = scroll.getDouble(screen);
        assertTrue(Double.isFinite(currentScroll));
        assertEquals(0.0D, currentScroll);

        listBottom.setInt(screen, 90);
        assertEquals(0, (int) maxScroll.invoke(screen));
        dragScrollbar.invoke(screen, 100.0D);
        assertEquals(0.0D, scroll.getDouble(screen));
    }

    @Test
    void clientStateSnapshotClampsAndClearsAtomically() {
        LovinsWrathClientState.update(42, 7);
        assertEquals(42, LovinsWrathClientState.wrath());
        assertEquals(7, LovinsWrathClientState.completed());

        LovinsWrathClientState.update(-5, -3);
        assertEquals(0, LovinsWrathClientState.wrath());
        assertEquals(0, LovinsWrathClientState.completed());

        LovinsWrathClientState.clear();
        assertEquals(0, LovinsWrathClientState.completed());
    }

    @Test
    void dualWing3DProjectionTiltsInwardAndUnprojectsAccurately() {
        TacticalPanelProjection leftWing = new TacticalPanelProjection(
                640, 360, 50, 70, 140, 220, 1.0F, 0.5F, 8.5F, 1.2F, 928.0F);
        TacticalPanelProjection mainWing = new TacticalPanelProjection(
                640, 360, 202, 70, 388, 220, 0.0F, 0.5F, -6.0F, 1.2F, 928.0F);

        // Positive yaw on left wing: left edge is closer (taller) than right edge
        double leftEdgeH = leftWing.project(0, 220).y() - leftWing.project(0, 0).y();
        double leftInnerH = leftWing.project(140, 220).y() - leftWing.project(140, 0).y();
        assertTrue(leftEdgeH > leftInnerH, "Left wing should tilt inward toward the viewer");

        // Negative yaw on main wing: right edge is closer (taller) than left edge
        double mainInnerH = mainWing.project(0, 220).y() - mainWing.project(0, 0).y();
        double mainOuterH = mainWing.project(388, 220).y() - mainWing.project(388, 0).y();
        assertTrue(mainOuterH > mainInnerH, "Main wing should tilt inward symmetrically");

        // Exact forward -> inverse homography round-trip for corners and interior points
        for (TacticalPanelProjection proj : List.of(leftWing, mainWing)) {
            for (float u : new float[]{0.0F, 0.25F, 0.5F, 0.85F, 1.0F}) {
                for (float v : new float[]{0.0F, 0.3F, 0.5F, 0.9F, 1.0F}) {
                    float lx = u * proj.panelWidth();
                    float ly = v * proj.panelHeight();
                    var screen = proj.project(lx, ly);
                    var restored = proj.unproject(screen.x(), screen.y());
                    assertNotNull(restored);
                    assertEquals(lx, restored.x(), 1.0E-3D);
                    assertEquals(ly, restored.y(), 1.0E-3D);
                }
            }
            var outside = proj.project(-15.0F, 10.0F);
            assertNull(proj.hitTest(outside.x(), outside.y()));
        }
    }

    @Test
    void huntRowsSupportMultiModFilterAndSearchQuery() {
        List<GrowthTarget> configured = List.of(
                new GrowthTarget(new ResourceLocation("minecraft:zombie"), false, List.of(new Milestone(10, 1))),
                new GrowthTarget(new ResourceLocation("goety:apostle"), false, List.of(new Milestone(1, 15))),
                new GrowthTarget(new ResourceLocation("cataclysm:ignis"), false, List.of(new Milestone(1, 20)))
        );
        Map<String, String> names = Map.of("minecraft", "Minecraft", "goety", "Goety", "cataclysm", "Cataclysm");
        var options = LovinsWrathHuntRows.modOptions(configured, id -> names.getOrDefault(id, id));
        assertEquals(List.of("minecraft", "goety", "cataclysm"), options.stream().map(LovinsWrathHuntRows.ModOption::id).toList());
        assertEquals(1, options.get(1).count());

        CompoundTag progress = new CompoundTag();
        var multiMod = LovinsWrathHuntRows.targets(configured, progress, 0, Set.of("goety", "cataclysm"), "", names::get);
        assertEquals(List.of("goety:apostle", "cataclysm:ignis"), multiMod.stream().map(GrowthTarget::key).toList());

        var byId = LovinsWrathHuntRows.targets(configured, progress, 0, Set.of(), "ignis", names::get);
        assertEquals(List.of("cataclysm:ignis"), byId.stream().map(GrowthTarget::key).toList());

        var byModName = LovinsWrathHuntRows.targets(configured, progress, 0, Set.of(), "goety", names::get);
        assertEquals(List.of("goety:apostle"), byModName.stream().map(GrowthTarget::key).toList());

        var combinedEmpty = LovinsWrathHuntRows.targets(configured, progress, 0, Set.of("minecraft"), "apostle", names::get);
        assertTrue(combinedEmpty.isEmpty());
    }

    @Test
    void huntRowsSupportPinyinFullInitialsAndMultiTermSearch() {
        GrowthTarget zombie = new GrowthTarget(new ResourceLocation("minecraft:zombie"), false, List.of(new Milestone(10, 1)));
        GrowthTarget dragon = new GrowthTarget(new ResourceLocation("minecraft:ender_dragon"), false, List.of(new Milestone(1, 25)));
        GrowthTarget witch = new GrowthTarget(new ResourceLocation("minecraft:witch"), false, List.of(new Milestone(10, 2)));
        GrowthTarget apostle = new GrowthTarget(new ResourceLocation("goety:apostle"), false, List.of(new Milestone(1, 15)));
        List<GrowthTarget> configured = List.of(zombie, dragon, witch, apostle);

        Map<String, String> labels = Map.of(
                zombie.key(), "僵尸",
                dragon.key(), "§5末影龙",
                witch.key(), "女巫",
                apostle.key(), "使徒"
        );
        Map<String, String> modNames = Map.of("minecraft", "我的世界", "goety", "诡厄巫法");
        CompoundTag progress = new CompoundTag();

        // Full pinyin, uppercase pinyin, and space-separated syllables
        assertEquals(List.of(zombie.key()), LovinsWrathHuntRows.targets(
                configured, progress, 0, Set.of(), "jiangshi", modNames::get, t -> labels.get(t.key()))
                .stream().map(GrowthTarget::key).toList());
        assertEquals(List.of(zombie.key()), LovinsWrathHuntRows.targets(
                configured, progress, 0, Set.of(), "JIANG SHI", modNames::get, t -> labels.get(t.key()))
                .stream().map(GrowthTarget::key).toList());
        assertEquals(List.of(witch.key()), LovinsWrathHuntRows.targets(
                configured, progress, 0, Set.of(), "nvwu", modNames::get, t -> labels.get(t.key()))
                .stream().map(GrowthTarget::key).toList());

        // Pinyin initials (including labels wrapped in § formatting codes)
        assertEquals(List.of(dragon.key()), LovinsWrathHuntRows.targets(
                configured, progress, 0, Set.of(), "MYL", modNames::get, t -> labels.get(t.key()))
                .stream().map(GrowthTarget::key).toList());
        assertEquals(List.of(zombie.key()), LovinsWrathHuntRows.targets(
                configured, progress, 0, Set.of(), "js", modNames::get, t -> labels.get(t.key()))
                .stream().map(GrowthTarget::key).toList());

        // Multi-term cross-field search (Chinese mod name pinyin + target initials)
        assertEquals(List.of(apostle.key()), LovinsWrathHuntRows.targets(
                configured, progress, 0, Set.of(), "gewf st", modNames::get, t -> labels.get(t.key()))
                .stream().map(GrowthTarget::key).toList());
        assertEquals(List.of(apostle.key()), LovinsWrathHuntRows.targets(
                configured, progress, 0, Set.of(), "guie shitu", modNames::get, t -> labels.get(t.key()))
                .stream().map(GrowthTarget::key).toList());

        // Non-matching multi-term and non-subsequence queries must not falsely match
        assertTrue(LovinsWrathHuntRows.targets(
                configured, progress, 0, Set.of(), "js boss", modNames::get, t -> labels.get(t.key())).isEmpty());
        assertTrue(LovinsWrathHuntRows.targets(
                configured, progress, 0, Set.of(), "me", modNames::get, t -> labels.get(t.key())).isEmpty());
    }

    @Test
    void customIconSpriteSheetExistsWithExpectedDimensions() throws Exception {
        Path iconPath = Path.of("src/main/resources/assets/goose_curios/textures/gui/lovins_wrath_icons.png");
        BufferedImage image = ImageIO.read(iconPath.toFile());
        assertNotNull(image);
        assertEquals(128, image.getWidth());
        assertEquals(32, image.getHeight());
    }

    @Test
    void easeOutCubicClampsAndIsMonotonic() {
        assertEquals(0.0F, LovinsWrathScreen.easeOutCubic(-0.5F), 1.0E-6F);
        assertEquals(0.0F, LovinsWrathScreen.easeOutCubic(0.0F), 1.0E-6F);
        assertTrue(LovinsWrathScreen.easeOutCubic(0.5F) > 0.8F);
        assertEquals(1.0F, LovinsWrathScreen.easeOutCubic(1.0F), 1.0E-6F);
        assertEquals(1.0F, LovinsWrathScreen.easeOutCubic(2.0F), 1.0E-6F);
    }
}
