package com.luckgoose.goosecurios.compat.irons;

import com.luckgoose.goosecurios.compat.irons.BookburnerState.Params;
import com.luckgoose.goosecurios.compat.irons.BookburnerState.PlayerData;
import com.luckgoose.goosecurios.network.BookburnerFxPacket;
import com.luckgoose.goosecurios.network.BookburnerSyncPacket;
import io.netty.buffer.Unpooled;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.capabilities.magic.PlayerCooldowns;
import net.minecraft.SharedConstants;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BookburnerTongueStudTest {

    private final Params params = Params.defaults();

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @AfterEach
    void cleanup() {
        BookburnerState.clearAll();
        IronsBookburnerBridge.clearAllRuntimeState();
    }

    @Test
    void chantedLongSpellsScaleWithCastTimeStepAndPointBlankAndDissipateBeyondRange() {
        // Default 1.0s step, +45%/step: 2.0s (40 ticks) chanted LONG spell at 3.5m point-blank -> 1.90 * 1.80 = 3.42x
        var peakHit = BookburnerState.evaluateSpellDamage(40, true, 3.5D, params);
        assertFalse(peakHit.dissipated());
        assertTrue(peakHit.pointBlankPeak());
        assertEquals(1.90D, peakHit.castTimeMultiplier(), 1.0E-5D);
        assertEquals(1.80D, peakHit.rangeMultiplier(), 1.0E-5D);
        assertEquals(1.00D, peakHit.nonChantedMultiplier(), 1.0E-5D);
        assertEquals(3.42D, peakHit.totalMultiplier(), 1.0E-5D);

        // Configurable 0.1s step: +5% per 0.1s -> 2.0s (40t = 20 steps) gives +100% (2.00x); * 1.80x = 3.60x
        Params tenthSecCastParams = new Params(0.1D, 0.05D, 2.50D, 1.0D,
                6.0D, 0.80D, 14.0D, 0.35D,
                0.0D, 0.1D, 0.01D, 0.60D, 12000);
        var tenthStepHit = BookburnerState.evaluateSpellDamage(40, true, 3.0D, tenthSecCastParams);
        assertEquals(2.00D, tenthStepHit.castTimeMultiplier(), 1.0E-5D);
        assertEquals(3.60D, tenthStepHit.totalMultiplier(), 1.0E-5D);

        // Chanted LONG spell at 10.0m mid-falloff (halfway between 6m=1.80x and 14m=0.35x -> 1.075x)
        var midHit = BookburnerState.evaluateSpellDamage(40, true, 10.0D, params);
        assertFalse(midHit.dissipated());
        assertFalse(midHit.pointBlankPeak());
        assertEquals(1.075D, midHit.rangeMultiplier(), 1.0E-5D);
        assertEquals(1.90D * 1.075D, midHit.totalMultiplier(), 1.0E-5D);

        // Beyond 14.0m -> completely dissipated (0x)
        var farHit = BookburnerState.evaluateSpellDamage(60, true, 14.2D, params);
        assertTrue(farHit.dissipated());
        assertEquals(0.0D, farHit.totalMultiplier(), 1.0E-5D);

        // Cast Time Reduction inverts into extra cast duration for higher burst scaling:
        // Base 40t (2.0s) with +50% CTR (raw attr 1.50) -> 60t (3.0s) -> 2.35 * 1.80 = 4.23x
        assertEquals(0, BookburnerState.computeInvertedCastTimeTicks(0, 1.50D, params));
        assertEquals(40, BookburnerState.computeInvertedCastTimeTicks(40, 1.00D, params));
        int invertedTicks = BookburnerState.computeInvertedCastTimeTicks(40, 1.50D, params);
        assertEquals(60, invertedTicks);
        var ctrBoostedHit = BookburnerState.evaluateSpellDamage(invertedTicks, true, 3.0D, params);
        assertEquals(2.35D, ctrBoostedHit.castTimeMultiplier(), 1.0E-5D);
        assertEquals(4.23D, ctrBoostedHit.totalMultiplier(), 1.0E-5D);

        // Long spell reaching cast-time bonus cap: (1 + 2.50) * (1 + 0.80) = 6.30x
        var maxHit = BookburnerState.evaluateSpellDamage(160, true, 2.0D, params);
        assertEquals(6.30D, maxHit.totalMultiplier(), 1.0E-5D);

        // Degenerate config where peakRange > maxRange clamps safely without NaN
        Params degenerate = new Params(1.0D, 0.45D, 2.50D, 1.0D,
                20.0D, 0.80D, 10.0D, 0.35D,
                0.0D, 1.0D, 0.10D, 0.60D, 12000);
        var degHit = BookburnerState.evaluateSpellDamage(20, true, 9.5D, degenerate);
        assertFalse(degHit.dissipated());
        assertTrue(degHit.pointBlankPeak());
        assertEquals(1.45D * 1.80D, degHit.totalMultiplier(), 1.0E-5D);

        // Chanted LONG spell under severe cast-slow debuff (invertedTicks == 0) must stay in chanted branch
        assertEquals(0, BookburnerState.computeInvertedCastTimeTicks(40, 0.0D, params));
        var slowedLongHit = BookburnerState.evaluateSpellDamage(0, true, 3.0D, params);
        assertFalse(slowedLongHit.dissipated());
        assertTrue(slowedLongHit.pointBlankPeak());
        assertEquals(1.00D, slowedLongHit.castTimeMultiplier(), 1.0E-5D);
        assertEquals(1.80D, slowedLongHit.rangeMultiplier(), 1.0E-5D);
        assertEquals(1.00D, slowedLongHit.nonChantedMultiplier(), 1.0E-5D);
        assertEquals(1.80D, slowedLongHit.totalMultiplier(), 1.0E-5D);
    }

    @Test
    void nonChantedSpellsReceiveNoPositiveBonusesAndTakeSixtyPercentPenalty() {
        var instantClose = BookburnerState.evaluateSpellDamage(0, false, 2.0D, params);
        assertFalse(instantClose.dissipated());
        assertFalse(instantClose.pointBlankPeak());
        assertEquals(1.00D, instantClose.castTimeMultiplier(), 1.0E-5D);
        assertEquals(1.00D, instantClose.rangeMultiplier(), 1.0E-5D);
        assertEquals(0.40D, instantClose.nonChantedMultiplier(), 1.0E-5D);
        assertEquals(0.40D, instantClose.totalMultiplier(), 1.0E-5D);

        // CONTINUOUS spell (100t, isChantedLongSpell=false) receives zero positive bonus and -60% penalty
        var continuousClose = BookburnerState.evaluateSpellDamage(100, false, 3.0D, params);
        assertFalse(continuousClose.pointBlankPeak());
        assertEquals(1.00D, continuousClose.castTimeMultiplier(), 1.0E-5D);
        assertEquals(0.40D, continuousClose.totalMultiplier(), 1.0E-5D);

        // Mid-falloff at 10.0m: range decays 1.0 -> 0.35 halfway = 0.675; * 0.40 = 0.27x
        var instantMid = BookburnerState.evaluateSpellDamage(0, false, 10.0D, params);
        assertEquals(0.675D, instantMid.rangeMultiplier(), 1.0E-5D);
        assertEquals(0.27D, instantMid.totalMultiplier(), 1.0E-5D);

        // Beyond 14m still dissipates
        var instantFar = BookburnerState.evaluateSpellDamage(0, false, 15.0D, params);
        assertTrue(instantFar.dissipated());
        assertEquals(0.0D, instantFar.totalMultiplier(), 1.0E-5D);

        AbstractSpell longSpell = mock(AbstractSpell.class);
        when(longSpell.getCastType()).thenReturn(CastType.LONG);
        when(longSpell.getCastTime(1)).thenReturn(40);
        assertTrue(IronsBookburnerBridge.isChantedLongSpell(longSpell, 1));

        AbstractSpell zeroLongSpell = mock(AbstractSpell.class);
        when(zeroLongSpell.getCastType()).thenReturn(CastType.LONG);
        when(zeroLongSpell.getCastTime(1)).thenReturn(0);
        assertFalse(IronsBookburnerBridge.isChantedLongSpell(zeroLongSpell, 1));

        AbstractSpell continuousSpell = mock(AbstractSpell.class);
        when(continuousSpell.getCastType()).thenReturn(CastType.CONTINUOUS);
        when(continuousSpell.getCastTime(1)).thenReturn(100);
        assertFalse(IronsBookburnerBridge.isChantedLongSpell(continuousSpell, 1));

        AbstractSpell instantSpell = mock(AbstractSpell.class);
        when(instantSpell.getCastType()).thenReturn(CastType.INSTANT);
        when(instantSpell.getCastTime(1)).thenReturn(0);
        assertFalse(IronsBookburnerBridge.isChantedLongSpell(instantSpell, 1));
    }

    @Test
    void manaBackflowAbolishesCdrBlocksBorrowWhenHpInsufficientAndSupportsSubSecondStep() {
        assertEquals(100, BookburnerState.computeClampedCooldownTicks(100, 1.80D, 1.0D, params));
        assertEquals(120, BookburnerState.computeClampedCooldownTicks(100, 0.80D, 1.0D, params));

        // 3.0s (60 ticks) remaining cooldown at 20/20 HP -> consumes 30% max HP = 6.0 HP -> 14.0 HP left
        var borrow1 = BookburnerState.evaluateCooldownBorrow(60, 20.0F, 20.0F, params);
        assertTrue(borrow1.borrowedCooldown());
        assertFalse(borrow1.insufficientHealth());
        assertEquals(60, borrow1.remainingCooldownTicks());
        assertEquals(6.0F, borrow1.hpCost(), 1.0E-4F);
        assertEquals(14.0F, borrow1.targetRemainingHealth(), 1.0E-4F);

        // Configurable 0.1s borrow step: 2% max HP per 0.1s -> 0.5s (10t = 5 steps) at 100 max HP consumes 10 HP
        Params tenthSecBorrowParams = new Params(1.0D, 0.45D, 2.50D, 1.0D,
                6.0D, 0.80D, 14.0D, 0.35D,
                0.0D, 0.1D, 0.02D, 0.60D, 12000);
        var borrowSubSec = BookburnerState.evaluateCooldownBorrow(10, 50.0F, 100.0F, tenthSecBorrowParams);
        assertTrue(borrowSubSec.borrowedCooldown());
        assertFalse(borrowSubSec.insufficientHealth());
        assertEquals(10.0F, borrowSubSec.hpCost(), 1.0E-4F);
        assertEquals(40.0F, borrowSubSec.targetRemainingHealth(), 1.0E-4F);

        // Insufficient HP (cost >= current HP): MUST be blocked without dropping HP to 0
        var exactHpBlocked = BookburnerState.evaluateCooldownBorrow(60, 6.0F, 20.0F, params);
        assertTrue(exactHpBlocked.borrowedCooldown());
        assertTrue(exactHpBlocked.insufficientHealth());
        assertEquals(6.0F, exactHpBlocked.targetRemainingHealth(), 1.0E-4F);

        var lowHpBlocked = BookburnerState.evaluateCooldownBorrow(120, 10.0F, 20.0F, params);
        assertTrue(lowHpBlocked.borrowedCooldown());
        assertTrue(lowHpBlocked.insufficientHealth());
        assertEquals(10.0F, lowHpBlocked.targetRemainingHealth(), 1.0E-4F);

        // Cooldown stacking adds carried remaining ticks onto new cooldown and respects cap
        assertEquals(260, BookburnerState.computeStackedCooldownTicks(200, 60, params));
        assertEquals(params.maxStackedCooldownTicks(),
                BookburnerState.computeStackedCooldownTicks(10000, 5000, params));

        // Quick-unequipping mid-recast/channel preserves pending carried cooldowns
        UUID playerId = UUID.randomUUID();
        BookburnerState.setServerEquippedCount(playerId, 1);
        PlayerData data = BookburnerState.getOrCreate(playerId);
        data.recordCarriedCooldown("irons_spellbooks:wall_of_fire", 80, 1000L);
        BookburnerState.setServerEquippedCount(playerId, 0);
        assertNotNull(BookburnerState.getIfPresent(playerId));
        assertEquals(80, BookburnerState.getIfPresent(playerId).consumeCarriedCooldown("irons_spellbooks:wall_of_fire", 1050L));

        // Death clears pending carried cooldowns
        data.recordCarriedCooldown("irons_spellbooks:fireball", 120, 2000L);
        BookburnerState.onPlayerDeath(playerId);
        assertNull(BookburnerState.getIfPresent(playerId));

        // Expired unequipped carried cooldowns are pruned cleanly
        UUID unequippedId = UUID.randomUUID();
        BookburnerState.setServerEquippedCount(unequippedId, 1);
        BookburnerState.getOrCreate(unequippedId).recordCarriedCooldown("irons_spellbooks:fireball", 60, 500L);
        BookburnerState.setServerEquippedCount(unequippedId, 0);
        BookburnerState.pruneExpiredUnequipped(1000L);
        assertNotNull(BookburnerState.getIfPresent(unequippedId));
        BookburnerState.pruneExpiredUnequipped(2000L);
        assertNull(BookburnerState.getIfPresent(unequippedId));

        // FX & reject sound throttles
        BookburnerState.setServerEquippedCount(playerId, 1);
        PlayerData activeData = BookburnerState.getOrCreate(playerId);
        assertTrue(activeData.tryConsumePointBlankFx(100L, 3));
        assertFalse(activeData.tryConsumePointBlankFx(102L, 3));
        assertTrue(activeData.tryConsumePointBlankFx(103L, 3));
        assertTrue(activeData.tryConsumeRejectSound(200L, 6));
        assertFalse(activeData.tryConsumeRejectSound(205L, 6));
        assertTrue(activeData.tryConsumeRejectSound(206L, 6));
    }

    @Test
    void clientHooksOnlyMatchLocalPlayerAndPacketsAndAssetsAreConsistent() throws Exception {
        BookburnerState.setClientLocalEquipped(true);
        Level clientLevel = mock(Level.class);
        when(clientLevel.isClientSide()).thenReturn(true);
        Player localPlayer = mock(Player.class);
        when(localPlayer.level()).thenReturn(clientLevel);
        when(localPlayer.isLocalPlayer()).thenReturn(true);
        Player remotePlayer = mock(Player.class);
        when(remotePlayer.level()).thenReturn(clientLevel);
        when(remotePlayer.isLocalPlayer()).thenReturn(false);

        assertTrue(BookburnerHooks.isInstantCastActive(localPlayer));
        assertFalse(BookburnerHooks.isInstantCastActive(remotePlayer));

        // Minimal sync packet round-trip including configurable step seconds
        Params customParams = new Params(0.1D, 0.05D, 3.00D, 1.25D,
                5.5D, 0.90D, 18.0D, 0.30D,
                0.15D, 0.1D, 0.02D, 0.65D, 9000);
        BookburnerSyncPacket sync = BookburnerSyncPacket.of(true, customParams);
        assertEquals(customParams, sync.params());

        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            BookburnerSyncPacket.encode(sync, buf);
            assertEquals(sync, BookburnerSyncPacket.decode(buf));

            BookburnerFxPacket borrowFx = BookburnerFxPacket.cooldownBorrow(4, 1.0D, 65.0D, 2.0D, 0.7F);
            BookburnerFxPacket.encode(borrowFx, buf);
            assertEquals(borrowFx, BookburnerFxPacket.decode(buf));

            BookburnerFxPacket pbFx = BookburnerFxPacket.pointBlank(7, 1.5D, 64.0D, -2.5D, 1.4F);
            BookburnerFxPacket.encode(pbFx, buf);
            assertEquals(pbFx, BookburnerFxPacket.decode(buf));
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
        assertFalse(zhKeys.contains("tooltip.goose_curios.bookburner.ability.3.detail4"));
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
        assertTrue(clientMixins.contains("irons.IronsCastingItemMixin"));
    }

    @Test
    void onCastScopeCastSourceFilterAndEntityCasterResolutionWorkCleanly() {
        AbstractSpell spell = mock(AbstractSpell.class);
        when(spell.getSpellId()).thenReturn("irons_spellbooks:fireball");

        // Issue 6: enterOnCastScope only pushes for equipped Bookburner ServerPlayer
        UUID equippedId = UUID.randomUUID();
        UUID unequippedId = UUID.randomUUID();
        ServerPlayer equippedPlayer = mock(ServerPlayer.class);
        when(equippedPlayer.getUUID()).thenReturn(equippedId);
        ServerPlayer unequippedPlayer = mock(ServerPlayer.class);
        when(unequippedPlayer.getUUID()).thenReturn(unequippedId);
        Player genericPlayer = mock(Player.class);

        BookburnerState.setServerEquippedCount(equippedId, 1);
        assertFalse(IronsBookburnerBridge.enterOnCastScope(spell, 1, unequippedPlayer));
        assertFalse(IronsBookburnerBridge.enterOnCastScope(spell, 1, genericPlayer));
        assertTrue(IronsBookburnerBridge.enterOnCastScope(spell, 3, equippedPlayer));
        assertFalse(IronsBookburnerBridge.enterOnCastScope(spell, 1, unequippedPlayer));
        IronsBookburnerBridge.exitOnCastScope();

        // Issue 7: client cooldown borrow respects CastSource filter (SCROLL / COMMAND bypass, SPELLBOOK / SWORD check)
        PlayerCooldowns cooldowns = new PlayerCooldowns();
        cooldowns.addCooldown("irons_spellbooks:fireball", 60);
        Level serverLikeLevel = mock(Level.class);
        when(serverLikeLevel.isClientSide()).thenReturn(false);
        Player lowHpPlayer = mock(Player.class);
        when(lowHpPlayer.level()).thenReturn(serverLikeLevel);
        when(lowHpPlayer.getAbilities()).thenReturn(new Abilities());
        when(lowHpPlayer.getHealth()).thenReturn(4.0F);
        when(lowHpPlayer.getMaxHealth()).thenReturn(20.0F);

        assertFalse(IronsBookburnerBridge.shouldRejectClientCooldownBorrow(
                cooldowns, null, CastSource.SCROLL, spell, lowHpPlayer));
        assertFalse(IronsBookburnerBridge.shouldRejectClientCooldownBorrow(
                cooldowns, null, CastSource.COMMAND, spell, lowHpPlayer));
        assertTrue(IronsBookburnerBridge.shouldRejectClientCooldownBorrow(
                cooldowns, null, CastSource.SPELLBOOK, spell, lowHpPlayer));
        assertTrue(IronsBookburnerBridge.shouldRejectClientCooldownBorrow(
                cooldowns, null, CastSource.SWORD, spell, lowHpPlayer));
        assertTrue(IronsBookburnerBridge.shouldRejectClientCooldownBorrow(
                cooldowns, null, null, spell, lowHpPlayer));

        // Issue 9: resolveIronsEntityCaster stops when standard owner getter returns a non-player Entity
        LivingEntity mobOwner = mock(LivingEntity.class);
        Projectile playerProj = mock(Projectile.class);
        when(playerProj.getOwner()).thenReturn(equippedPlayer);
        assertSame(equippedPlayer, IronsBookburnerBridge.resolveIronsEntityCaster(playerProj, null, false));

        Projectile mobProj = mock(Projectile.class);
        when(mobProj.getOwner()).thenReturn(mobOwner);
        assertNull(IronsBookburnerBridge.resolveIronsEntityCaster(mobProj, null, false));
        verify(mobProj, times(1)).getOwner();

        AreaEffectCloud playerCloud = mock(AreaEffectCloud.class);
        when(playerCloud.getOwner()).thenReturn(equippedPlayer);
        assertSame(equippedPlayer, IronsBookburnerBridge.resolveIronsEntityCaster(playerCloud, null, false));

        AreaEffectCloud mobCloud = mock(AreaEffectCloud.class);
        when(mobCloud.getOwner()).thenReturn(mobOwner);
        assertNull(IronsBookburnerBridge.resolveIronsEntityCaster(mobCloud, null, false));
        verify(mobCloud, times(1)).getOwner();

        Projectile orphanProj = mock(Projectile.class);
        when(orphanProj.getOwner()).thenReturn(null);
        assertNull(IronsBookburnerBridge.resolveIronsEntityCaster(orphanProj, null, false));

        // Issue 11: config cache invalidation works cleanly when ForgeConfigSpec is unloaded
        BookburnerState.invalidateConfigCache();
        assertEquals(Params.defaults(), Params.fromConfig());
    }
}
