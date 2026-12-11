package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.compat.tacz.bondwill.BondWillSettings;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BondWillSettingsScreenTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static Slot mockBondSlot() {
        CompoundTag tag = new CompoundTag();
        ItemStack stack = mock(ItemStack.class);
        when(stack.isEmpty()).thenReturn(false);
        when(stack.getTag()).thenReturn(tag);
        when(stack.getOrCreateTag()).thenReturn(tag);
        when(stack.copy()).thenAnswer(inv -> {
            CompoundTag copyTag = tag.copy();
            ItemStack copy = mock(ItemStack.class);
            when(copy.isEmpty()).thenReturn(false);
            when(copy.getTag()).thenReturn(copyTag);
            when(copy.getOrCreateTag()).thenReturn(copyTag);
            when(copy.copy()).thenReturn(copy);
            return copy;
        });
        Slot slot = mock(Slot.class);
        when(slot.getItem()).thenReturn(stack);
        return slot;
    }

    @Test
    void readOnlyGettersDoNotMutateNbtAndHitboxDefaultsFalse() {
        ItemStack stack = mock(ItemStack.class);
        when(stack.isEmpty()).thenReturn(false);
        when(stack.getTag()).thenReturn(null);

        int mask = BondWillSettings.maskOf(stack);
        assertTrue(BondWillSettings.isTimeStopDesaturationEnabled(mask));
        assertTrue(BondWillSettings.isTimeStopDistortionEnabled(mask));
        assertTrue(BondWillSettings.isShotSoundEnabled(mask));
        assertTrue(BondWillSettings.isShotEffectEnabled(mask));
        assertFalse(BondWillSettings.isHitboxDisplayEnabled(mask));

        CompoundTag copied = BondWillSettings.copySettings(stack);
        assertTrue(copied.getBoolean(BondWillSettings.TIME_STOP_DESATURATION));
        assertTrue(copied.getBoolean(BondWillSettings.TIME_STOP_DISTORTION));
        assertTrue(copied.getBoolean(BondWillSettings.SHOT_SOUND));
        assertTrue(copied.getBoolean(BondWillSettings.SHOT_EFFECT));
        assertFalse(copied.getBoolean(BondWillSettings.HITBOX_DISPLAY));

        verify(stack, never()).getOrCreateTag();
    }

    @Test
    void togglesOptionsUpdatesConfiguredStackAndResetsToDefaults() {
        BondWillSettingsScreen screen = new BondWillSettingsScreen(null, mock(AbstractContainerMenu.class), mockBondSlot());

        assertEquals(4, screen.effectiveEnabledCount());
        assertTrue(screen.isDefaultProfile());
        assertTrue(screen.isOptionIndexEnabled(0));
        assertFalse(screen.isOptionIndexEnabled(4));

        screen.toggleOptionIndex(0);
        screen.toggleOptionIndex(4);
        assertEquals(4, screen.effectiveEnabledCount());
        assertFalse(screen.isDefaultProfile());
        int mask = BondWillSettings.maskOf(screen.getConfiguredStack());
        assertFalse(BondWillSettings.isTimeStopDesaturationEnabled(mask));
        assertTrue(BondWillSettings.isHitboxDisplayEnabled(mask));

        screen.resetDefaults();
        assertTrue(screen.isDefaultProfile());
        assertEquals(4, screen.effectiveEnabledCount());
        int restored = BondWillSettings.maskOf(screen.getConfiguredStack());
        assertEquals(BondWillSettings.DEFAULT_MASK, restored);
    }

    @Test
    void categoryTabsPartitionAllFiveSettingsCleanly() {
        assertEquals(5, BondWillSettingsScreen.optionsForTab(0).size());
        assertEquals(List.of("desaturation", "distortion"),
                BondWillSettingsScreen.optionsForTab(1).stream().map(AbstractCurioSettingsScreen.OptionDef::labelKey).toList());
        assertEquals(List.of("shot_sound", "shot_effect", "hitbox_display"),
                BondWillSettingsScreen.optionsForTab(2).stream().map(AbstractCurioSettingsScreen.OptionDef::labelKey).toList());
    }

    @Test
    void tinyViewportNeverProducesNanScrollOrNegativeMaxScroll() {
        BondWillSettingsScreen screen = new BondWillSettingsScreen(null, mock(AbstractContainerMenu.class), mock(Slot.class));
        screen.listTop = 60;
        screen.listBottom = 60;
        assertEquals(0, screen.maxScroll());
        screen.dragScrollbar(60.0D);
        assertTrue(Double.isFinite(screen.scroll));
        assertEquals(0.0D, screen.scroll);

        screen.listBottom = 40;
        assertEquals(0, screen.maxScroll());
        screen.dragScrollbar(50.0D);
        assertEquals(0.0D, screen.scroll);
    }

    @Test
    void bondWillLangKeysMatchAcrossLocalesAndLovinsWrathUsesUpdatedChineseName() throws Exception {
        Path dir = Path.of("src/main/resources/assets/goose_curios/lang");
        var zh = GsonHelper.parse(Files.readString(dir.resolve("zh_cn.json")));
        var en = GsonHelper.parse(Files.readString(dir.resolve("en_us.json")));

        assertEquals("罪业怒火", zh.get("item.goose_curios.lovins_wrath").getAsString());

        var zhKeys = zh.keySet().stream().filter(k -> k.contains("bond_will_settings")).collect(Collectors.toSet());
        var enKeys = en.keySet().stream().filter(k -> k.contains("bond_will_settings")).collect(Collectors.toSet());
        assertEquals(zhKeys, enKeys);
        for (String key : zhKeys) {
            assertFalse(zh.get(key).getAsString().isBlank(), key);
            assertFalse(en.get(key).getAsString().isBlank(), key);
            assertEquals(zh.get(key).getAsString().split("%s", -1).length,
                    en.get(key).getAsString().split("%s", -1).length, key);
        }
    }

    @Test
    void allFourCurioItemTexturesHaveValidAnimatedSpriteStripsAndMcmeta() throws Exception {
        Path itemTexDir = Path.of("src/main/resources/assets/goose_curios/textures/item");
        for (String name : List.of("lovins_wrath", "bond_will", "cyber_psychosis", "nine_demons_nine_calamities")) {
            Path pngPath = itemTexDir.resolve(name + ".png");
            Path mcmetaPath = itemTexDir.resolve(name + ".png.mcmeta");
            assertTrue(Files.isRegularFile(pngPath), "Missing PNG for " + name);
            assertTrue(Files.isRegularFile(mcmetaPath), "Missing .png.mcmeta for " + name);

            BufferedImage img = ImageIO.read(pngPath.toFile());
            assertNotNull(img, name);
            assertEquals(32, img.getWidth(), name + " width");
            assertEquals(384, img.getHeight(), name + " height (12 frames of 32x32)");
            assertEquals(0, img.getHeight() % img.getWidth(), name + " frame aspect ratio");

            var meta = GsonHelper.parse(Files.readString(mcmetaPath));
            assertTrue(meta.has("animation"), name + " animation block");
            var anim = meta.getAsJsonObject("animation");
            assertTrue(anim.get("frametime").getAsInt() > 0, name + " frametime");
        }
    }
}
