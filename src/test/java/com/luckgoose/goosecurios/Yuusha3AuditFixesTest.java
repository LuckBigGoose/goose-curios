package com.luckgoose.goosecurios;

import com.google.gson.JsonObject;
import com.luckgoose.goosecurios.compat.irons.BookburnerState;
import com.luckgoose.goosecurios.compat.playbook.PlaybookState;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState;
import com.luckgoose.goosecurios.compat.tacz.BondWillState;
import com.luckgoose.goosecurios.compat.tacz.CyberPsychosisState;
import com.luckgoose.goosecurios.config.BondWillConfig;
import com.luckgoose.goosecurios.config.CyberPsychosisConfig;
import com.luckgoose.goosecurios.config.NineCalamitiesConfig;
import com.luckgoose.goosecurios.network.CurioConfigSyncPacket;
import com.luckgoose.goosecurios.network.NineCalamitiesCastBonusSyncPacket;
import com.luckgoose.goosecurios.util.PinyinUtil;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.GsonHelper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 勇3（Chapter of Yuusha 3）全模组审核修复回归测试。
 */
class Yuusha3AuditFixesTest {

    @org.junit.jupiter.api.BeforeAll
    static void bootstrap() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @AfterEach
    void cleanup() {
        BondWillState.clearAll();
        CyberPsychosisState.clearAll();
        BookburnerState.clearAll();
    }

    @Test
    void mixinsConfigHasNoDuplicateSlimeAccessorAndShadersAreCleanlyNamespaced() throws Exception {
        String mixinsJson = Files.readString(Path.of("src/main/resources/goose_curios.mixins.json"));
        assertFalse(mixinsJson.contains("SlimeClientAccessor"),
                "Duplicate client.SlimeClientAccessor must stay removed");

        // 所有自定义后处理着色器程序必须位于 goose_curios 命名空间，不得污染 minecraft 命名空间
        assertFalse(Files.exists(Path.of("src/main/resources/assets/minecraft/shaders")),
                "assets/minecraft/shaders must be completely removed");

        String[] programs = {"bond_will_timestop_aberration", "bond_will_punch", "iaijutsu_impact", "playbook_finale"};
        Path progDir = Path.of("src/main/resources/assets/goose_curios/shaders/program");
        for (String name : programs) {
            assertTrue(Files.exists(progDir.resolve(name + ".fsh")), "Missing .fsh: " + name);
            assertTrue(Files.exists(progDir.resolve(name + ".json")), "Missing .json: " + name);
            JsonObject progJson = GsonHelper.parse(Files.readString(progDir.resolve(name + ".json")));
            assertEquals("goose_curios:" + name, progJson.get("fragment").getAsString(), name);
        }

        String[] posts = {"bond_will_punch", "iaijutsu_impact", "playbook_finale"};
        Path postDir = Path.of("src/main/resources/assets/goose_curios/shaders/post");
        for (String name : posts) {
            String content = Files.readString(postDir.resolve(name + ".json"));
            assertTrue(content.contains("\"name\": \"goose_curios:" + name + "\""),
                    "Post shader must reference goose_curios:" + name);
        }

        String aberrationFsh = Files.readString(progDir.resolve("bond_will_timestop_aberration.fsh"));
        assertTrue(aberrationFsh.contains("Blur <= 0.001"), "Early-out guard missing in aberration shader");
        assertTrue(aberrationFsh.contains("dist < 1e-5"), "Center NaN guard missing in aberration shader");
        assertFalse(aberrationFsh.contains("in vec2 oneTexel"), "Unused oneTexel varying breaks strict OpenGL Core link with blit.vsh");

        String punchJson = Files.readString(progDir.resolve("bond_will_punch.json"));
        assertTrue(punchJson.contains("\"vertex\": \"blit\""), "bond_will_punch must use blit vertex shader");

        String punchFsh = Files.readString(progDir.resolve("bond_will_punch.fsh"));
        assertTrue(punchFsh.contains("clamp("), "UV clamp guard missing in punch shader");

        // 所有 post/*.json 声明的自定义 uniform 必须同时存在于对应 program/*.json 与 .fsh 且在 main() 中实际被引用，
        // 避免被 GLSL 编译器裁掉导致 PostChain 构造抛出 "Uniform '...' does not exist" 失效
        String[] allPosts = {"bond_will_timestop_gray", "bond_will_punch", "iaijutsu_impact", "playbook_finale"};
        for (String postName : allPosts) {
            JsonObject postJson = GsonHelper.parse(Files.readString(postDir.resolve(postName + ".json")));
            for (var passElem : postJson.getAsJsonArray("passes")) {
                JsonObject passObj = passElem.getAsJsonObject();
                String passProg = passObj.get("name").getAsString();
                if (!passProg.startsWith("goose_curios:") || !passObj.has("uniforms")) {
                    continue;
                }
                String progName = passProg.substring("goose_curios:".length());
                JsonObject progJson = GsonHelper.parse(Files.readString(progDir.resolve(progName + ".json")));
                String fsh = Files.readString(progDir.resolve(progName + ".fsh"));
                int mainIdx = fsh.indexOf("void main");
                assertTrue(mainIdx >= 0, "Missing main() in " + progName + ".fsh");
                String mainBody = fsh.substring(mainIdx);

                java.util.Set<String> progUniforms = new java.util.HashSet<>();
                for (var u : progJson.getAsJsonArray("uniforms")) {
                    progUniforms.add(u.getAsJsonObject().get("name").getAsString());
                }
                for (var u : passObj.getAsJsonArray("uniforms")) {
                    String uName = u.getAsJsonObject().get("name").getAsString();
                    assertTrue(progUniforms.contains(uName),
                            postName + ".json uniform '" + uName + "' missing from program/" + progName + ".json");
                    assertTrue(java.util.regex.Pattern.compile("\\b" + java.util.regex.Pattern.quote(uName) + "\\b")
                                    .matcher(mainBody).find(),
                            postName + ".json uniform '" + uName + "' is unused in " + progName + ".fsh main() and will be stripped by GLSL");
                }
            }
        }
    }

    @Test
    void playerNetworkGuardRejectsNullFakeAndDisconnectedPlayers() {
        assertFalse(com.luckgoose.goosecurios.network.PlayerNetworkGuard.isRealClientPlayer(null));
        net.minecraftforge.common.util.FakePlayer fake = org.mockito.Mockito.mock(net.minecraftforge.common.util.FakePlayer.class);
        assertFalse(com.luckgoose.goosecurios.network.PlayerNetworkGuard.isRealClientPlayer(fake));
        net.minecraft.server.level.ServerPlayer disconnected = org.mockito.Mockito.mock(net.minecraft.server.level.ServerPlayer.class);
        assertFalse(com.luckgoose.goosecurios.network.PlayerNetworkGuard.isRealClientPlayer(disconnected));
        assertDoesNotThrow(() -> com.luckgoose.goosecurios.network.PlayerNetworkGuard.sendToPlayer(fake, new Object()));
    }

    @Test
    void wipCuriosExcludedFromAdvancementsAndCurioEquippedCriteriaPresent() throws Exception {
        Path advRoot = Path.of("src/main/resources/data/goose_curios/advancements");
        String rootText = Files.readString(advRoot.resolve("root.json"));
        String collectorText = Files.readString(advRoot.resolve("collector.json"));

        assertFalse(rootText.contains("undertaker_lantern"));
        assertFalse(rootText.contains("gun_witchs_receiver"));
        assertFalse(collectorText.contains("undertaker_lantern"));
        assertFalse(collectorText.contains("gun_witchs_receiver"));

        // 根成就、收集者及 7 大饰品分支均包含 Curios 佩戴兜底判据（curio_event / obtain.*）
        assertTrue(rootText.contains("goose_curios:curio_event"));
        assertTrue(collectorText.contains("obtain.lovins_wrath"));
        assertTrue(collectorText.contains("obtain.thousand_masks_playbook"));

        String[] branches = {
                "lovin/root.json",
                "cyber/root.json",
                "bond/root.json",
                "nine/root.json",
                "iaijutsu/root.json",
                "bookburner/root.json",
                "playbook/root.json"
        };
        for (String branch : branches) {
            String text = Files.readString(advRoot.resolve(branch));
            assertTrue(text.contains("goose_curios:curio_event"), "Missing curio_event fallback in " + branch);
        }
    }

    @Test
    void newCurioDefaultsRemainUntouchedForModpackAuthors() {
        var iai = IaijutsuIroncladState.Params.defaults();
        assertEquals(6, iai.perfectWindowTicks());
        assertEquals(11, iai.preciseWindowTicks());
        assertEquals(8, iai.sameSourceParryMinIntervalTicks());

        var book = BookburnerState.Params.defaults();
        assertEquals(6.0D, book.peakRangeBlocks(), 1.0E-6D);
        assertEquals(14.0D, book.maxEffectiveRangeBlocks(), 1.0E-6D);
        assertEquals(0.45D, book.castTimeBonusPerStep(), 1.0E-6D);

        var play = PlaybookState.Params.defaults();
        assertEquals(24, play.actWindowTicks());
        assertEquals(4, play.finaleRequiredStyles());
        assertEquals(120, play.encoreDurationTicks());
    }

    @Test
    void curioConfigSyncRoundTripsBondWillAndCyberPsychosisAndBoundsCheckWorks() {
        BondWillConfig.Params bw = new BondWillConfig.Params(0.15D, 1.25D, 160, 0.85D, 0.80D, 40.0D, 180);
        CyberPsychosisConfig.Params cp = new CyberPsychosisConfig.Params(0.35D, 0.12D, 0.90D, 1.50D, 0.08D, 250);
        CurioConfigSyncPacket pkt = new CurioConfigSyncPacket(
                IaijutsuIroncladState.Params.defaults(),
                PlaybookState.Params.defaults(),
                NineCalamitiesConfig.Params.defaults(),
                bw,
                cp
        );

        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            CurioConfigSyncPacket.encode(pkt, buf);
            CurioConfigSyncPacket decoded = CurioConfigSyncPacket.decode(buf);
            assertEquals(bw, decoded.bondWillParams());
            assertEquals(cp, decoded.cyberPsychosisParams());
        } finally {
            buf.release();
        }

        // NineCalamitiesCastBonusSyncPacket 位掩码精确往返编解码
        FriendlyByteBuf maskBuf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            NineCalamitiesCastBonusSyncPacket expected = new NineCalamitiesCastBonusSyncPacket(250L, 0b10101);
            NineCalamitiesCastBonusSyncPacket.encode(expected, maskBuf);
            assertEquals(expected, NineCalamitiesCastBonusSyncPacket.decode(maskBuf));
        } finally {
            maskBuf.release();
        }
    }

    @Test
    void bondWillDeferredExposedCancelsOnKillAndCyberPsychosisResetsToLiveInitialChance() {
        UUID uuid = UUID.randomUUID();
        long ver = BondWillState.markDamageDealt(uuid, 100);
        BondWillState.schedulePendingExposed(uuid, ver, 101);
        assertFalse(BondWillState.consumeDuePendingExposed(uuid, 100));

        // 穿甲拆伤后续段击杀目标调用 clearCombatHistory：延迟破绽必须被取消
        BondWillState.clearCombatHistory(uuid, ver);
        assertFalse(BondWillState.consumeDuePendingExposed(uuid, 101));

        // 未击杀时到达 triggerTick 正常触发
        long ver2 = BondWillState.markDamageDealt(uuid, 200);
        BondWillState.schedulePendingExposed(uuid, ver2, 201);
        assertTrue(BondWillState.consumeDuePendingExposed(uuid, 201));

        // 赛博精神病：脱战（无 LAST_DAMAGE_TICKS）时将 CHANCES 刷新为最新初始概率
        CyberPsychosisState.setEquippedCount(uuid, 1, 0.05D);
        assertEquals(0.05D, CyberPsychosisState.getChance(uuid, 0.05D), 1.0E-6D);
        CyberPsychosisState.resetChanceIfExpired(uuid, 500, 0.20D);
        assertEquals(0.20D, CyberPsychosisState.getChance(uuid, 0.05D), 1.0E-6D);

        // 负幸运减免计算（应返回负值以代表概率增加）
        CyberPsychosisConfig.Params cpParams = CyberPsychosisConfig.Params.defaults();
        assertEquals(-0.30D, CyberPsychosisState.getLuckReduction(-3.0D, cpParams), 1.0E-6D);
    }

    @Test
    void bookburnerCastSnapshotAndPinyinCacheCapacityWorkCleanly() {
        BookburnerState.PlayerData data = new BookburnerState.PlayerData();
        data.recordSpellCast("irons_spellbooks:sunbeam", 7, 1.35D);
        BookburnerState.CastSnapshot snap = data.getRecordedCastSnapshot("irons_spellbooks:sunbeam");
        assertNotNull(snap);
        assertEquals(7, snap.spellLevel());
        assertEquals(1.35D, snap.castTimeReduction(), 1.0E-6D);

        // 拼音缓存扩容后可稳定处理超 1000 个独立词条
        for (int i = 0; i < 1200; i++) {
            String py = PinyinUtil.toPinyin("测试生物" + i);
            assertTrue(py.startsWith("ceshishengwu"));
        }
    }

    @Test
    void confirmedTooltipKeysExistInBothLangFilesWithMatchingPlaceholders() throws Exception {
        Path langDir = Path.of("src/main/resources/assets/goose_curios/lang");
        JsonObject zh = GsonHelper.parse(Files.readString(langDir.resolve("zh_cn.json")));
        JsonObject en = GsonHelper.parse(Files.readString(langDir.resolve("en_us.json")));
        assertEquals(zh.keySet(), en.keySet(), "zh_cn and en_us must contain identical keys");

        for (String key : zh.keySet()) {
            String zhVal = zh.get(key).getAsString();
            String enVal = en.get(key).getAsString();
            assertFalse(zhVal.isBlank(), "Blank zh_cn key: " + key);
            assertFalse(enVal.isBlank(), "Blank en_us key: " + key);
            assertEquals(zhVal.split("%s", -1).length, enVal.split("%s", -1).length,
                    "Placeholder count mismatch for " + key);
        }
        String[] keys = {
                "tooltip.goose_curios.wip",
                "tooltip.goose_curios.cyber_psychosis.effect.4",
                "tooltip.goose_curios.cyber_psychosis.effect.4.bonus",
                "tooltip.goose_curios.playbook.ability.1.detail3",
                "tooltip.goose_curios.playbook.ability.3.detail3"
        };
        for (String key : keys) {
            assertTrue(zh.has(key), "Missing zh_cn key: " + key);
            assertTrue(en.has(key), "Missing en_us key: " + key);
        }
    }

    @Test
    void modsTomlDependencyRangesAcceptAllYuusha3ModVersions() throws Exception {
        String toml = Files.readString(Path.of("src/main/resources/META-INF/mods.toml"));
        java.util.Map<String, String> actualVersions = java.util.Map.ofEntries(
                java.util.Map.entry("forge", "47.3.0"),
                java.util.Map.entry("minecraft", "1.20.1"),
                java.util.Map.entry("curios", "5.14.1+1.20.1"),
                java.util.Map.entry("goety", "2.5.36.1"),
                java.util.Map.entry("tacz", "1.1.4-hotfix"),
                java.util.Map.entry("irons_spellbooks", "1.20.1-3.4.0.9"),
                java.util.Map.entry("slashblade", "1.9.65"),
                java.util.Map.entry("malum", "1.20.1-1.6.6"),
                java.util.Map.entry("champions", "1.20.1-2.1.7.0-alpha+0"),
                java.util.Map.entry("elementalcombat", "1.3.6.1"),
                java.util.Map.entry("a_belated_gift", "1.0.1"),
                java.util.Map.entry("rough_blade", "0.14.84"),
                java.util.Map.entry("oculus", "1.8.0"),
                java.util.Map.entry("skyblockbuilder", "1.20.1-5.1.33")
        );

        String[] blocks = toml.split("\\[\\[dependencies\\.goose_curios\\]\\]");
        assertTrue(blocks.length > 1, "Expected dependency blocks in mods.toml");
        java.util.regex.Pattern modIdPat = java.util.regex.Pattern.compile("modId\\s*=\\s*\"([^\"]+)\"");
        java.util.regex.Pattern rangePat = java.util.regex.Pattern.compile("versionRange\\s*=\\s*\"([^\"]+)\"");

        int checked = 0;
        for (int i = 1; i < blocks.length; i++) {
            var mId = modIdPat.matcher(blocks[i]);
            var mRange = rangePat.matcher(blocks[i]);
            assertTrue(mId.find() && mRange.find(), "Malformed dependency block #" + i);
            String modId = mId.group(1);
            String rangeSpec = mRange.group(1);
            String actual = actualVersions.get(modId);
            assertNotNull(actual, "Unexpected dependency in mods.toml without test sample: " + modId);
            var range = org.apache.maven.artifact.versioning.VersionRange.createFromVersionSpec(rangeSpec);
            var version = new org.apache.maven.artifact.versioning.DefaultArtifactVersion(actual);
            assertTrue(range.containsVersion(version),
                    "Dependency " + modId + " range " + rangeSpec + " must accept Yuusha3 version " + actual);
            checked++;
        }
        assertEquals(actualVersions.size(), checked);
    }
}
