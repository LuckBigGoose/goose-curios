package com.luckgoose.goosecurios.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkyblockIntroPlanetA1Test {

    @Test
    void highSubdivisionPlanetSplitsCleanlyIntoThickPlatesAndSolidInteriorMantleChunks() {
        SkyblockIntroPlanetA1 planet = SkyblockIntroPlanetA1.get();
        assertSame(planet, SkyblockIntroPlanetA1.get());

        assertTrue(planet.plates.length >= 48 && planet.plates.length <= SkyblockIntroPlanetA1.PLATE_COUNT);
        int totalOuterTris = 0;
        for (SkyblockIntroPlanetA1.TectonicPlate plate : planet.plates) {
            assertTrue(plate.outerTris().length > 0);
            assertEquals(plate.outerTris().length, plate.innerTris().length);
            assertTrue(plate.wallTris().length >= 6, "Every plate must have extruded side walls along its Voronoi boundary");
            totalOuterTris += plate.outerTris().length;

            double dirLen = Math.sqrt(plate.dirX() * plate.dirX() + plate.dirY() * plate.dirY() + plate.dirZ() * plate.dirZ());
            assertEquals(1.0D, dirLen, 1e-3D);
            double axisLen = Math.sqrt(plate.spinAxisX() * plate.spinAxisX()
                    + plate.spinAxisY() * plate.spinAxisY() + plate.spinAxisZ() * plate.spinAxisZ());
            assertEquals(1.0D, axisLen, 1e-3D);
            assertTrue(plate.speedScale() > 0.0F);
        }
        assertTrue(totalOuterTris >= 1280, "Expected at least 1280 outer triangles, got " + totalOuterTris);

        int expectedInner = SkyblockIntroPlanetA1.MANTLE_CHUNK_COUNT + SkyblockIntroPlanetA1.CORE_CHUNK_COUNT;
        assertEquals(expectedInner, planet.innerChunks.length);
        int coreCount = 0;
        for (SkyblockIntroPlanetA1.MantleChunk chunk : planet.innerChunks) {
            assertEquals(12, chunk.tris().length, "Each interior chunk must be a closed 12-triangle solid rock block");
            double r = Math.sqrt(chunk.centerX() * chunk.centerX() + chunk.centerY() * chunk.centerY() + chunk.centerZ() * chunk.centerZ());
            assertTrue(r > 0.05D && r < SkyblockIntroPlanetA1.PLANET_OUTER_RADIUS);
            double dirLen = Math.sqrt(chunk.dirX() * chunk.dirX() + chunk.dirY() * chunk.dirY() + chunk.dirZ() * chunk.dirZ());
            assertEquals(1.0D, dirLen, 1e-3D);
            assertTrue(chunk.speedScale() > 0.0F);
            if (chunk.surfaceKind() < 0.75F) coreCount++;
        }
        assertEquals(SkyblockIntroPlanetA1.CORE_CHUNK_COUNT, coreCount);

        assertEquals(SkyblockIntroPlanetA1.PAGE_BURST_COUNT, planet.burstPages.length);
        assertEquals(SkyblockIntroPlanetA1.FEATHER_COUNT, planet.gooseFeathers.length);
        assertEquals(SkyblockIntroPlanetA1.DEBRIS_COUNT, planet.debrisShards.length);
        assertEquals(SkyblockIntroPlanetA1.STAR_COUNT, planet.stars.length);

        assertTrue(planet.cloudPuffs.length >= 40);
        for (SkyblockIntroPlanetA1.SoftCloudPuff puff : planet.cloudPuffs) {
            assertTrue(Math.hypot(puff.baseX(), puff.baseY()) > 1.0D);
            assertTrue(puff.width() > 0.0F && puff.height() > 0.0F);
        }

        float[] lut = planet.buildKinematicsLut();
        assertEquals(SkyblockIntroPlanetA1.LUT_WIDTH * 4 * 4, lut.length);
        int corePid = planet.plates.length + planet.innerChunks.length;
        assertEquals(2.0F, lut[(SkyblockIntroPlanetA1.LUT_WIDTH * 3 + corePid) * 4], 1e-6F);

        SkyblockIntroPlanetA1.release();
        SkyblockIntroPlanetA1 rebuilt = SkyblockIntroPlanetA1.get();
        assertNotSame(planet, rebuilt);
        assertEquals(planet.plates.length, rebuilt.plates.length);
        assertEquals(planet.plates[0].centerX(), rebuilt.plates[0].centerX(), 1e-6F);
    }
}
