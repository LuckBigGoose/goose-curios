package com.luckgoose.goosecurios.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static com.luckgoose.goosecurios.client.SkyblockIntroTimeline.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 校验 GPU LUT 运动学着色器与原 CPU Quaternion 路径的数值一致性（< 1e-4），
 * 以及核心着色器清单、时间轴与状态机不变量。
 */
class SkyblockIntroParityTest {

    @Test
    void gpuLutRodriguesKinematicsMatchesLegacyCpuQuaternionAcrossAllPiecesAndTimestamps() {
        SkyblockIntroPlanetA1 planet = SkyblockIntroPlanetA1.get();
        float[] lut = planet.buildKinematicsLut();
        int lw = SkyblockIntroPlanetA1.LUT_WIDTH;

        float[] times = {10.30F, 13.70F, 14.00F, 14.50F, 15.50F, 16.85F, 18.50F, 19.80F};
        float cx = 0.25F, cy = -0.15F, cz = 0.9565563F;
        Matrix4f mat = new Matrix4f();
        Quaternionf q = new Quaternionf();
        Vector3f axis = new Vector3f(), lat = new Vector3f(), cpuV = new Vector3f(), gpuV = new Vector3f();

        float maxErr = 0.0F;
        for (float t : times) {
            boolean impacted = t >= MAGGOT_IMPACT_TIME, shattered = t >= WORLD_SHATTER_TIME;
            float bCrackRaw = impacted ? smoothstep(span(t, BLACK_CRACK_START, WORLD_SHATTER_TIME - 0.04F)) : 0.0F;
            float shU = shattered ? span(t, WORLD_SHATTER_TIME, CORE_DIVE_START) : 0.0F;
            float bCrack = shU > 0.0F ? 0.0F : bCrackRaw;
            float diveLin = shattered ? span(t, CORE_DIVE_START, ACT2_END) : 0.0F;
            float splash = diveLin * diveLin * 0.45F;

            // Plates
            for (int pi = 0; pi < planet.plates.length; pi++) {
                var pl = planet.plates[pi];
                var tr = pl.outerTris()[0];
                // Simulate byte-quantized pid round-trip in VBO Color.b
                int decodedPid = Math.round(((pi & 0xFF) / 255.0F) * 255.0F);
                assertEquals(pi, decodedPid);

                boolean gpuVis = evalGpuVertex(lut, lw, decodedPid, 0.0F, tr.x0(), tr.y0(), tr.z0(),
                        t, bCrack, shU, splash, diveLin, shattered, cx, cy, cz, gpuV);
                assertTrue(gpuVis);

                // Legacy CPU Quaternion transform
                float axisDot = pl.dirX() * cx + pl.dirY() * cy + pl.dirZ() * cz;
                float localU = Math.max(0.0F, shU - ((1.0F - Math.abs(axisDot)) * 0.16F + pl.waveDelay() * 0.08F));
                float tx = 0, ty = 0, tz = 0, spin = 0;
                if (localU > 0.0F) {
                    float boost = pl.layerTier() == 0 ? 1.24F : (pl.layerTier() == 1 ? 0.96F : 0.72F);
                    float exp = (easeOutCubic(Math.min(1.0F, localU * 1.15F)) * 2.15F + localU * 1.15F + splash * 2.8F) * pl.speedScale() * boost;
                    tx = pl.dirX() * exp; ty = pl.dirY() * exp; tz = pl.dirZ() * exp;
                    float peel = Math.max(0.0F, axisDot) * (exp * 0.78F + splash * 3.2F);
                    if (peel > 0.001F) { computeLateral(pl.dirX(), pl.dirY(), pl.dirZ(), pl.seed01(), cx, cy, cz, lat); tx += lat.x * peel; ty += lat.y * peel; tz += lat.z * peel; }
                    spin = (float) Math.pow(localU, 0.88D) * pl.spinSpeedDeg() * 1.25F + splash * pl.spinSpeedDeg() * 4.5F;
                } else if (bCrack > 0.02F) {
                    float sw = bCrack * bCrack * (pl.layerTier() == 0 ? 0.068F : 0.036F) + (float) Math.sin(t * 72.0F + pl.seed01() * 20.0F) * bCrack * 0.012F;
                    tx = pl.dirX() * sw; ty = pl.dirY() * sw; tz = pl.dirZ() * sw;
                }
                mat.identity().translate(tx, ty, tz);
                if (Math.abs(spin) > 1e-3F) {
                    mat.translate(pl.centerX(), pl.centerY(), pl.centerZ());
                    mat.rotate(q.identity().fromAxisAngleDeg(axis.set(pl.spinAxisX(), pl.spinAxisY(), pl.spinAxisZ()), spin));
                    mat.translate(-pl.centerX(), -pl.centerY(), -pl.centerZ());
                }
                mat.transformPosition(cpuV.set(tr.x0(), tr.y0(), tr.z0()));
                maxErr = Math.max(maxErr, cpuV.distance(gpuV));

                // Spot-check pre-refactor golden snapshot at t=19.80, plate 0
                if (t == 19.80F && pi == 0) {
                    assertEquals(1.460046F, gpuV.x, 1e-4F);
                    assertEquals(10.628467F, gpuV.y, 1e-4F);
                    assertEquals(-0.328285F, gpuV.z, 1e-4F);
                }
            }

            // Mantle & core chunks
            for (int ci = 0; ci < planet.innerChunks.length; ci++) {
                var ch = planet.innerChunks[ci];
                var tr = ch.tris()[0];
                int pid = planet.plates.length + ci;
                boolean gpuVis = evalGpuVertex(lut, lw, pid, ch.surfaceKind(), tr.x0(), tr.y0(), tr.z0(),
                        t, bCrack, shU, splash, diveLin, shattered, cx, cy, cz, gpuV);
                boolean isCore = ch.surfaceKind() < 0.75F;
                float axisDot = ch.dirX() * cx + ch.dirY() * cy + ch.dirZ() * cz;
                float localU = Math.max(0.0F, shU - ((1.0F - Math.abs(axisDot)) * 0.12F + ch.waveDelay() * 0.10F));
                boolean cpuVis = shattered && localU > 0.0F;
                assertEquals(cpuVis, gpuVis);
                if (!cpuVis) continue;

                float exp = (easeOutCubic(Math.min(1.0F, localU * 1.05F)) * 1.45F + localU * 0.72F + splash * (isCore ? 0.65F : 1.85F))
                        * ch.speedScale() * (isCore ? 0.34F : 1.05F);
                float tx = ch.dirX() * exp, ty = ch.dirY() * exp, tz = ch.dirZ() * exp;
                if (!isCore && axisDot > 0.38F) {
                    float cw = axisDot * (1.25F * easeOutCubic(Math.min(1.0F, localU * 1.2F)) + splash * 1.6F);
                    if (cw > 0.001F) { computeLateral(ch.dirX(), ch.dirY(), ch.dirZ(), ch.seed01(), cx, cy, cz, lat); tx += lat.x * cw; ty += lat.y * cw; tz += lat.z * cw; }
                }
                float spin = (float) Math.pow(localU, 0.90D) * ch.spinSpeedDeg() * 1.3F + splash * ch.spinSpeedDeg() * 4.0F;
                mat.identity().translate(tx, ty, tz);
                if (Math.abs(spin) > 1e-3F) {
                    mat.translate(ch.centerX(), ch.centerY(), ch.centerZ());
                    mat.rotate(q.identity().fromAxisAngleDeg(axis.set(ch.spinAxisX(), ch.spinAxisY(), ch.spinAxisZ()), spin));
                    mat.translate(-ch.centerX(), -ch.centerY(), -ch.centerZ());
                }
                mat.transformPosition(cpuV.set(tr.x0(), tr.y0(), tr.z0()));
                maxErr = Math.max(maxErr, cpuV.distance(gpuV));

                if (t == 19.80F && ci == 66) {
                    assertEquals(0.385866F, gpuV.x, 1e-4F);
                    assertEquals(-0.164048F, gpuV.y, 1e-4F);
                    assertEquals(0.750166F, gpuV.z, 1e-4F);
                }
            }

            // Solid inner core sphere
            int corePid = planet.plates.length + planet.innerChunks.length;
            var coreTri = planet.innerCoreSphere[0];
            boolean coreVis = evalGpuVertex(lut, lw, corePid, 0.40F, coreTri.x0(), coreTri.y0(), coreTri.z0(),
                    t, bCrack, shU, splash, diveLin, shattered, cx, cy, cz, gpuV);
            assertEquals(shattered && shU > 0.001F, coreVis);
            if (coreVis) {
                float sc = Math.max(0.05F, easeOutCubic(span(shU, 0.0F, 0.14F)) * (1.0F + 0.055F * (float) Math.sin(t * 7.8F) + diveLin * diveLin * 0.24F));
                mat.identity().rotateY((float) Math.toRadians(t * 36.0F)).rotateX((float) Math.toRadians(t * 22.0F)).scale(sc);
                mat.transformPosition(cpuV.set(coreTri.x0(), coreTri.y0(), coreTri.z0()));
                maxErr = Math.max(maxErr, cpuV.distance(gpuV));
            }
        }
        assertTrue(maxErr < 1e-4F, "Max GPU/CPU kinematics error exceeded 1e-4: " + maxErr);
    }

    @Test
    void shaderManifestsDeclareRequiredUniformsAndBlendModes() throws Exception {
        JsonObject planet = loadShaderJson("skyblock_planet.json");
        assertEquals(2, planet.getAsJsonArray("samplers").size());
        assertEquals(10, planet.getAsJsonArray("uniforms").size());

        JsonObject riftDark = loadShaderJson("skyblock_rift_dark.json");
        assertEquals("1-srcalpha", riftDark.getAsJsonObject("blend").get("dstrgb").getAsString());

        JsonObject riftEnergy = loadShaderJson("skyblock_rift_energy.json");
        assertEquals("1", riftEnergy.getAsJsonObject("blend").get("dstrgb").getAsString());
    }

    @Test
    void idleControllerDoesNotSuppressWorldRender() {
        assertEquals(SkyblockIntroClientController.State.IDLE, SkyblockIntroClientController.getState());
        assertFalse(SkyblockIntroClientController.shouldSuppressWorldRender());
    }

    private static JsonObject loadShaderJson(String name) throws Exception {
        try (InputStream is = SkyblockIntroParityTest.class.getResourceAsStream("/assets/goose_curios/shaders/core/" + name)) {
            assertNotNull(is, "Missing shader resource: " + name);
            return JsonParser.parseReader(new InputStreamReader(is, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    /** Exact Java port of skyblock_planet.vsh vertex math for parity testing. */
    private static boolean evalGpuVertex(float[] lut, int lw, int pid, float surfaceKind, float x, float y, float z,
                                         float timeSec, float blackCrack, float shatterAmount, float splashAccel, float diveLin,
                                         boolean shattered, float caX, float caY, float caZ, Vector3f out) {
        int b0 = pid * 4, b1 = (lw + pid) * 4, b2 = (lw * 2 + pid) * 4, b3 = (lw * 3 + pid) * 4;
        float cX = lut[b0], cY = lut[b0 + 1], cZ = lut[b0 + 2], speed = lut[b0 + 3];
        float dX = lut[b1], dY = lut[b1 + 1], dZ = lut[b1 + 2], delay = lut[b1 + 3];
        float sX = lut[b2], sY = lut[b2 + 1], sZ = lut[b2 + 2], spinSpd = lut[b2 + 3];
        float type = lut[b3], tierOrCore = lut[b3 + 1], seed01 = lut[b3 + 2];

        Vector3f pos = new Vector3f(x, y, z), lat = new Vector3f();
        if (type > 1.5F) {
            if (!shattered || shatterAmount <= 0.001F) return false;
            float sc = Math.max(0.05F, easeOutCubic(Math.min(1.0F, Math.max(0.0F, shatterAmount / 0.14F)))
                    * (1.0F + 0.055F * (float) Math.sin(timeSec * 7.8F) + diveLin * diveLin * 0.24F));
            pos.mul(sc);
            rotAxis(pos, 1, 0, 0, (float) Math.toRadians(timeSec * 22.0F));
            rotAxis(pos, 0, 1, 0, (float) Math.toRadians(timeSec * 36.0F));
        } else if (type > 0.5F) {
            if (!shattered) return false;
            boolean isCore = tierOrCore > 0.5F;
            float axisDot = dX * caX + dY * caY + dZ * caZ;
            float localU = shatterAmount - ((1.0F - Math.abs(axisDot)) * 0.12F + delay * 0.10F);
            if (localU <= 0.0F) return false;
            float exp = (easeOutCubic(Math.min(1.0F, localU * 1.05F)) * 1.45F + localU * 0.72F + splashAccel * (isCore ? 0.65F : 1.85F)) * speed * (isCore ? 0.34F : 1.05F);
            float tx = dX * exp, ty = dY * exp, tz = dZ * exp;
            if (!isCore && axisDot > 0.38F) {
                float cw = axisDot * (1.25F * easeOutCubic(Math.min(1.0F, localU * 1.2F)) + splashAccel * 1.6F);
                if (cw > 0.001F) { computeLateral(dX, dY, dZ, seed01, caX, caY, caZ, lat); tx += lat.x * cw; ty += lat.y * cw; tz += lat.z * cw; }
            }
            float spinDeg = (float) Math.pow(localU, 0.90D) * spinSpd * 1.3F + splashAccel * spinSpd * 4.0F;
            if (Math.abs(spinDeg) > 0.001F) {
                pos.sub(cX, cY, cZ);
                rotAxis(pos, sX, sY, sZ, (float) Math.toRadians(spinDeg));
                pos.add(cX, cY, cZ);
            }
            pos.add(tx, ty, tz);
        } else {
            if (surfaceKind > 0.5F && shatterAmount <= 0.0F && blackCrack <= 0.02F) return false;
            float axisDot = dX * caX + dY * caY + dZ * caZ;
            float localU = Math.max(0.0F, shatterAmount - ((1.0F - Math.abs(axisDot)) * 0.16F + delay * 0.08F));
            float tx = 0, ty = 0, tz = 0, spinDeg = 0;
            if (localU > 0.0F) {
                float boost = tierOrCore < 0.5F ? 1.24F : (tierOrCore < 1.5F ? 0.96F : 0.72F);
                float exp = (easeOutCubic(Math.min(1.0F, localU * 1.15F)) * 2.15F + localU * 1.15F + splashAccel * 2.8F) * speed * boost;
                tx = dX * exp; ty = dY * exp; tz = dZ * exp;
                float peel = Math.max(0.0F, axisDot) * (exp * 0.78F + splashAccel * 3.2F);
                if (peel > 0.001F) { computeLateral(dX, dY, dZ, seed01, caX, caY, caZ, lat); tx += lat.x * peel; ty += lat.y * peel; tz += lat.z * peel; }
                spinDeg = (float) Math.pow(localU, 0.88D) * spinSpd * 1.25F + splashAccel * spinSpd * 4.5F;
            } else if (blackCrack > 0.02F) {
                float sw = blackCrack * blackCrack * (tierOrCore < 0.5F ? 0.068F : 0.036F) + (float) Math.sin(timeSec * 72.0F + seed01 * 20.0F) * blackCrack * 0.012F;
                tx = dX * sw; ty = dY * sw; tz = dZ * sw;
            }
            if (Math.abs(spinDeg) > 0.001F) {
                pos.sub(cX, cY, cZ);
                rotAxis(pos, sX, sY, sZ, (float) Math.toRadians(spinDeg));
                pos.add(cX, cY, cZ);
            }
            pos.add(tx, ty, tz);
        }
        out.set(pos);
        return true;
    }

    private static void rotAxis(Vector3f v, float ax, float ay, float az, float rad) {
        float c = (float) Math.cos(rad), s = (float) Math.sin(rad);
        float cx = ay * v.z - az * v.y, cy = az * v.x - ax * v.z, cz = ax * v.y - ay * v.x;
        float d = (ax * v.x + ay * v.y + az * v.z) * (1.0F - c);
        v.set(v.x * c + cx * s + ax * d, v.y * c + cy * s + ay * d, v.z * c + cz * s + az * d);
    }

    private static void computeLateral(float dx, float dy, float dz, float seed01, float cx, float cy, float cz, Vector3f out) {
        float dot = dx * cx + dy * cy + dz * cz, px = dx - cx * dot, py = dy - cy * dot, pz = dz - cz * dot;
        float plen = (float) Math.sqrt(px * px + py * py + pz * pz);
        if (plen > 0.12F) { out.set(px / plen, py / plen, pz / plen); return; }
        float ax = Math.abs(cy) < 0.9F ? 0 : 1, ay = Math.abs(cy) < 0.9F ? 1 : 0;
        float u1x = ay * cz, u1y = -ax * cz, u1z = ax * cy - ay * cx;
        float l = Math.max(1e-4F, (float) Math.sqrt(u1x * u1x + u1y * u1y + u1z * u1z));
        u1x /= l; u1y /= l; u1z /= l;
        float u2x = cy * u1z - cz * u1y, u2y = cz * u1x - cx * u1z, u2z = cx * u1y - cy * u1x;
        double ang = seed01 * Math.PI * 2.0D;
        out.set(u1x * (float) Math.cos(ang) + u2x * (float) Math.sin(ang),
                u1y * (float) Math.cos(ang) + u2y * (float) Math.sin(ang),
                u1z * (float) Math.cos(ang) + u2z * (float) Math.sin(ang)).normalize();
    }
}
