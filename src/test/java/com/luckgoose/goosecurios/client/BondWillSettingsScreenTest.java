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
import java.lang.reflect.Field;
import java.lang.reflect.Method;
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

        assertTrue(BondWillSettings.isTimeStopDesaturationEnabled(stack));
        assertTrue(BondWillSettings.isTimeStopDistortionEnabled(stack));
        assertTrue(BondWillSettings.isShotSoundEnabled(stack));
        assertTrue(BondWillSettings.isShotEffectEnabled(stack));
        assertFalse(BondWillSettings.isHitboxDisplayEnabled(stack));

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

        assertEquals(4, screen.enabledCount());
        assertTrue(screen.isDefaultProfile());
        assertTrue(screen.isOptionEnabled(BondWillSettingsScreen.SettingOption.DESATURATION));
        assertFalse(screen.isOptionEnabled(BondWillSettingsScreen.SettingOption.HITBOX_DISPLAY));

        screen.toggleOption(BondWillSettingsScreen.SettingOption.DESATURATION);
        screen.toggleOption(BondWillSettingsScreen.SettingOption.HITBOX_DISPLAY);
        assertEquals(4, screen.enabledCount());
        assertFalse(screen.isDefaultProfile());
        ItemStack configured = screen.getConfiguredStack();
        assertFalse(BondWillSettings.isTimeStopDesaturationEnabled(configured));
        assertTrue(BondWillSettings.isHitboxDisplayEnabled(configured));

        screen.resetDefaults();
        assertTrue(screen.isDefaultProfile());
        assertEquals(4, screen.enabledCount());
        ItemStack restored = screen.getConfiguredStack();
        assertTrue(BondWillSettings.isTimeStopDesaturationEnabled(restored));
        assertTrue(BondWillSettings.isTimeStopDistortionEnabled(restored));
        assertTrue(BondWillSettings.isShotSoundEnabled(restored));
        assertTrue(BondWillSettings.isShotEffectEnabled(restored));
        assertFalse(BondWillSettings.isHitboxDisplayEnabled(restored));
    }

    @Test
    void categoryTabsPartitionAllFiveSettingsCleanly() {
        assertEquals(5, BondWillSettingsScreen.optionsForTab(0).size());
        assertEquals(
                List.of(BondWillSettingsScreen.SettingOption.DESATURATION,
                        BondWillSettingsScreen.SettingOption.DISTORTION),
                BondWillSettingsScreen.optionsForTab(1));
        assertEquals(
                List.of(BondWillSettingsScreen.SettingOption.SHOT_SOUND,
                        BondWillSettingsScreen.SettingOption.SHOT_EFFECT,
                        BondWillSettingsScreen.SettingOption.HITBOX_DISPLAY),
                BondWillSettingsScreen.optionsForTab(2));
    }

    @Test
    void tinyViewportNeverProducesNanScrollOrNegativeMaxScroll() throws Exception {
        BondWillSettingsScreen screen = new BondWillSettingsScreen(null, mock(AbstractContainerMenu.class), mock(Slot.class));
        Field listTop = BondWillSettingsScreen.class.getDeclaredField("listTop");
        Field listBottom = BondWillSettingsScreen.class.getDeclaredField("listBottom");
        Field scroll = BondWillSettingsScreen.class.getDeclaredField("scroll");
        Method maxScroll = BondWillSettingsScreen.class.getDeclaredMethod("maxScroll");
        Method dragScrollbar = BondWillSettingsScreen.class.getDeclaredMethod("dragScrollbar", double.class);
        listTop.setAccessible(true);
        listBottom.setAccessible(true);
        scroll.setAccessible(true);
        maxScroll.setAccessible(true);
        dragScrollbar.setAccessible(true);

        listTop.setInt(screen, 60);
        listBottom.setInt(screen, 60);
        assertEquals(0, (int) maxScroll.invoke(screen));
        dragScrollbar.invoke(screen, 60.0D);
        assertTrue(Double.isFinite(scroll.getDouble(screen)));
        assertEquals(0.0D, scroll.getDouble(screen));

        listBottom.setInt(screen, 40);
        assertEquals(0, (int) maxScroll.invoke(screen));
        dragScrollbar.invoke(screen, 50.0D);
        assertEquals(0.0D, scroll.getDouble(screen));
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
