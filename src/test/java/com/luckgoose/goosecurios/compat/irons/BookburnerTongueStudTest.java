package com.luckgoose.goosecurios.compat.irons;

import com.luckgoose.goosecurios.compat.irons.BookburnerState.Params;
import com.luckgoose.goosecurios.compat.irons.BookburnerState.PlayerData;
import com.luckgoose.goosecurios.network.BookburnerFxPacket;
import com.luckgoose.goosecurios.network.BookburnerSyncPacket;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.GsonHelper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class BookburnerTongueStudTest {

    private final Params params = Params.defaults();

    @AfterEach
    void cleanup() {
        BookburnerState.clearAll();
    }

    @Test
    void silentBlasphemyAndPointBlankDetonationScaleDamageAndDissipateBeyondRange() {
        // 2.0s (40 ticks) original chanted spell at 3.5m point-blank:
        // Cast bonus = 1 + 2.0 * 0.45 = 1.90x; Range bonus = 1 + 0.80 = 1.80x; Total = 3.42x
        var peakHit = BookburnerState.evaluateSpellDamage(40, true, 3.5D, params);
        assertFalse(peakHit.dissipated());
        assertTrue(peakHit.pointBlankPeak());
        assertEquals(1.90D, peakHit.castTimeMultiplier(), 1.0E-5D);
        assertEquals(1.80D, peakHit.rangeMultiplier(), 1.0E-5D);
        assertEquals(3.42D, peakHit.totalMultiplier(), 1.0E-5D);

        // Mid-falloff at 10.0m (halfway between 6m peak=1.80x and 14m edge=0.35x -> 1.075x)
        var midHit = BookburnerState.evaluateSpellDamage(0, false, 10.0D, params);
        assertFalse(midHit.dissipated());
        assertFalse(midHit.pointBlankPeak());
        assertEquals(1.075D, midHit.totalMultiplier(), 1.0E-5D);

        // Beyond 14.0m -> completely dissipated (0x)
        var farHit = BookburnerState.evaluateSpellDamage(60, true, 14.2D, params);
        assertTrue(farHit.dissipated());
        assertEquals(0.0D, farHit.totalMultiplier(), 1.0E-5D);

        // Cast Time Reduction inverts into extra cast duration for higher burst scaling:
        // Base 40t (2.0s) with +50% Cast Time Reduction (raw attr 1.50) -> 60t (3.0s)
        // Cast bonus = 1 + 3.0 * 0.45 = 2.35x; Point-blank = 1.80x -> Total = 4.23x (+323%)
        assertEquals(0, BookburnerState.computeInvertedCastTimeTicks(0, 1.50D, params));
        assertEquals(40, BookburnerState.computeInvertedCastTimeTicks(40, 1.00D, params));
        int invertedTicks = BookburnerState.computeInvertedCastTimeTicks(40, 1.50D, params);
        assertEquals(60, invertedTicks);
        var ctrBoostedHit = BookburnerState.evaluateSpellDamage(invertedTicks, true, 3.0D, params);
        assertEquals(2.35D, ctrBoostedHit.castTimeMultiplier(), 1.0E-5D);
        assertEquals(4.23D, ctrBoostedHit.totalMultiplier(), 1.0E-5D);

        // Subclass-overridden melee/slam LONG spells like Raise Hell (16t = 0.8s):
        // Base 16t at point-blank: (1 + 0.8 * 0.45) * 1.80 = 1.36 * 1.80 = 2.448x (+145%)
        // With +50% Cast Time Reduction (raw 1.50 -> 24t = 1.2s): (1 + 1.2 * 0.45) * 1.80 = 1.54 * 1.80 = 2.772x (+177%)
        var raiseHellBase = BookburnerState.evaluateSpellDamage(16, true, 2.5D, params);
        assertEquals(2.448D, raiseHellBase.totalMultiplier(), 1.0E-5D);
        int raiseHellInverted = BookburnerState.computeInvertedCastTimeTicks(16, 1.50D, params);
        assertEquals(24, raiseHellInverted);
        var raiseHellCtr = BookburnerState.evaluateSpellDamage(raiseHellInverted, true, 2.5D, params);
        assertEquals(2.772D, raiseHellCtr.totalMultiplier(), 1.0E-5D);

        // Long/continuous spell reaching cast-time bonus cap: (1 + 2.50) * (1 + 0.80) = 6.30x (+530%)
        var maxHit = BookburnerState.evaluateSpellDamage(160, true, 2.0D, params);
        assertEquals(6.30D, maxHit.totalMultiplier(), 1.0E-5D);
    }

    @Test
    void manaBackflowAbolishesCdrAndBurnsHpIntoDecayingOverloadShieldWithSelfImmolationRisk() {
        // Abolishes +80% CDR gear (raw attribute 1.80 -> clamped to 1.0 -> full 100-tick cooldown)
        assertEquals(100, BookburnerState.computeClampedCooldownTicks(100, 1.80D, 1.0D, params));

        PlayerData data = new PlayerData();
        // First instant chanted cast at 20 HP: no prior overheat -> 0 HP burned, gains 1 overheat stack
        var cast1 = BookburnerState.onSpellCast(data, true, 20.0F, params);
        assertFalse(cast1.burnedHealth());
        assertEquals(1, data.overheatStacks());

        // Second chanted cast while overheated (1 stack, 20 HP): burns 15% = 3.0 HP -> grants 3.0 * 1.6 = 4.8 shield
        var cast2 = BookburnerState.onSpellCast(data, true, 20.0F, params);
        assertTrue(cast2.burnedHealth());
        assertFalse(cast2.lethalSelfImmolation());
        assertEquals(3.0F, cast2.hpBurned(), 1.0E-4F);
        assertEquals(17.0F, cast2.targetRemainingHealth(), 1.0E-4F);
        assertEquals(4.8F, cast2.shieldGranted(), 1.0E-4F);
        assertEquals(2, data.overheatStacks());

        // Third chanted cast -> reaches 3 overheat stacks
        var cast3 = BookburnerState.onSpellCast(data, true, 17.0F, params);
        assertEquals(3, data.overheatStacks());
        assertFalse(cast3.lethalSelfImmolation());

        // Forcing another cast at 1.2 HP while at 3 overheat stacks -> triggers lethal Self-Immolation!
        var fatalCast = BookburnerState.onSpellCast(data, true, 1.2F, params);
        assertTrue(fatalCast.burnedHealth());
        assertTrue(fatalCast.lethalSelfImmolation());
        assertEquals(0.0F, fatalCast.targetRemainingHealth(), 1.0E-4F);

        // Shield expiration removes remaining unspent overload shield
        float activeShield = data.overloadShield();
        assertTrue(activeShield > 0.0F);
        BookburnerState.TickResult expired = null;
        for (int t = 0; t < params.shieldDurationTicks(); t++) {
            expired = BookburnerState.tick(data, activeShield);
        }
        assertNotNull(expired);
        assertTrue(expired.shieldExpired());
        assertEquals(activeShield, expired.shieldToRemoveFromAbsorption(), 1.0E-4F);
        assertEquals(0.0F, data.overloadShield(), 1.0E-4F);
    }

    @Test
    void packetsRoundTripAndAssetsAndLangAreConsistent() throws Exception {
        PlayerData data = new PlayerData();
        BookburnerState.onSpellCast(data, true, 20.0F, params);
        BookburnerState.onSpellCast(data, true, 20.0F, params);
        data.recordDamageFeedback(3.42F, 40);

        BookburnerSyncPacket sync = BookburnerSyncPacket.fromState(true, data, params);
        assertEquals(3.42F, sync.lastMultiplier(), 1.0E-4F);
        assertEquals(40, sync.bonusHoldTicks());
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            BookburnerSyncPacket.encode(sync, buf);
            assertEquals(sync, BookburnerSyncPacket.decode(buf));

            BookburnerFxPacket fx = BookburnerFxPacket.pointBlank(7, 1.5D, 64.0D, -2.5D, 1.4F);
            BookburnerFxPacket.encode(fx, buf);
            assertEquals(fx, BookburnerFxPacket.decode(buf));
        } finally {
            buf.release();
        }

        // Lang parity check
        Path langDir = Path.of("src/main/resources/assets/goose_curios/lang");
        var zh = GsonHelper.parse(Files.readString(langDir.resolve("zh_cn.json")));
        var en = GsonHelper.parse(Files.readString(langDir.resolve("en_us.json")));
        var zhKeys = zh.keySet().stream().filter(k -> k.contains("bookburner")).collect(Collectors.toSet());
        var enKeys = en.keySet().stream().filter(k -> k.contains("bookburner")).collect(Collectors.toSet());
        assertFalse(zhKeys.isEmpty());
        assertEquals(zhKeys, enKeys);
        for (String key : zhKeys) {
            assertFalse(zh.get(key).getAsString().isBlank(), key);
            assertFalse(en.get(key).getAsString().isBlank(), key);
            assertEquals(zh.get(key).getAsString().split("%s", -1).length,
                    en.get(key).getAsString().split("%s", -1).length, key);
        }

        // Texture & mcmeta validation
        Path texDir = Path.of("src/main/resources/assets/goose_curios/textures/item");
        BufferedImage img = ImageIO.read(texDir.resolve("bookburner_tongue_stud.png").toFile());
        assertNotNull(img);
        assertEquals(32, img.getWidth());
        assertEquals(384, img.getHeight());
        // Verify non-round asymmetric silhouette: top-left & bottom-right circle ring points are transparent,
        // while piercing crown (23, 8) and center (15, 16) are opaque
        assertEquals(0, (img.getRGB(16, 2) >>> 24) & 0xFF);
        assertEquals(0, (img.getRGB(2, 16) >>> 24) & 0xFF);
        assertTrue(((img.getRGB(23, 8) >>> 24) & 0xFF) > 200);
        assertTrue(((img.getRGB(15, 16) >>> 24) & 0xFF) > 200);
        var mcmeta = GsonHelper.parse(Files.readString(texDir.resolve("bookburner_tongue_stud.png.mcmeta")));
        assertTrue(mcmeta.getAsJsonObject("animation").get("frametime").getAsInt() > 0);

        // Mixin config registration check
        var mixinsJson = GsonHelper.parse(Files.readString(Path.of("src/main/resources/goose_curios.mixins.json")));
        String commonMixins = mixinsJson.getAsJsonArray("mixins").toString();
        String clientMixins = mixinsJson.getAsJsonArray("client").toString();
        assertTrue(commonMixins.contains("irons.IronsAbstractSpellMixin"));
        assertTrue(commonMixins.contains("irons.IronsMagicDataMixin"));
        assertTrue(commonMixins.contains("irons.IronsMagicManagerMixin"));
        assertTrue(clientMixins.contains("irons.IronsTooltipsUtilsMixin"));
    }
}
