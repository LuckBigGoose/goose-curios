package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.compat.playbook.PlaybookSettings;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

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

class PlaybookSettingsScreenTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static Slot mockPlaybookSlot() {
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
    void readOnlyGettersDoNotMutateNbtAndDefaultAllEnabled() {
        ItemStack stack = mock(ItemStack.class);
        when(stack.isEmpty()).thenReturn(false);
        when(stack.getTag()).thenReturn(null);

        assertTrue(PlaybookSettings.isWornMaskEnabled(stack));
        assertTrue(PlaybookSettings.isTransformVfxMasterEnabled(stack));
        assertTrue(PlaybookSettings.isMaskEquipHudEnabled(stack));
        assertTrue(PlaybookSettings.isBodyAfterimageTearEnabled(stack));
        assertTrue(PlaybookSettings.isFaceChangeFlashEnabled(stack));
        assertTrue(PlaybookSettings.isTransformCameraShakeEnabled(stack));
        assertTrue(PlaybookSettings.isFinaleStageVfxEnabled(stack));
        assertTrue(PlaybookSettings.isFinaleScreenFeedbackEnabled(stack));
        assertTrue(PlaybookSettings.isSoundEffectsEnabled(stack));
        assertTrue(PlaybookSettings.isHudDisplayEnabled(stack));
        assertEquals(PlaybookSettings.DEFAULT_MASK, PlaybookSettings.maskOf(stack));

        CompoundTag copied = PlaybookSettings.copySettings(stack);
        for (String key : PlaybookSettings.ORDERED_KEYS) {
            assertTrue(copied.getBoolean(key), key);
        }

        verify(stack, never()).getOrCreateTag();
    }

    @Test
    void transformMasterGatesSubOptionsAndResetRestoresAllDefaults() {
        PlaybookSettingsScreen screen = new PlaybookSettingsScreen(null, mock(AbstractContainerMenu.class), mockPlaybookSlot());

        assertEquals(10, screen.effectiveEnabledCount());
        assertTrue(screen.isDefaultProfile());

        // Turning off the transform master disables itself + 4 transform sub-options in effective count (10 -> 5)
        screen.toggleOption(PlaybookSettingsScreen.SettingOption.TRANSFORM_VFX_MASTER);
        assertEquals(5, screen.effectiveEnabledCount());
        assertFalse(screen.isDefaultProfile());

        int mask = PlaybookSettings.maskOf(screen.getConfiguredStack());
        assertTrue(PlaybookSettings.isWornMaskEnabled(mask));
        assertFalse(PlaybookSettings.isTransformVfxMasterEnabled(mask));
        assertFalse(PlaybookSettings.isMaskEquipHudEnabled(mask));
        assertFalse(PlaybookSettings.isBodyAfterimageTearEnabled(mask));
        assertFalse(PlaybookSettings.isFaceChangeFlashEnabled(mask));
        assertFalse(PlaybookSettings.isTransformCameraShakeEnabled(mask));
        assertTrue(PlaybookSettings.isFinaleStageVfxEnabled(mask));
        assertTrue(PlaybookSettings.isFinaleScreenFeedbackEnabled(mask));
        assertTrue(PlaybookSettings.isSoundEffectsEnabled(mask));
        assertTrue(PlaybookSettings.isHudDisplayEnabled(mask));

        // Toggling WORN_MASK and HUD_DISPLAY reduces effective count further (5 -> 3)
        screen.toggleOption(PlaybookSettingsScreen.SettingOption.WORN_MASK);
        screen.toggleOption(PlaybookSettingsScreen.SettingOption.HUD_DISPLAY);
        assertEquals(3, screen.effectiveEnabledCount());
        int mask2 = PlaybookSettings.maskOf(screen.getConfiguredStack());
        assertFalse(PlaybookSettings.isWornMaskEnabled(mask2));
        assertFalse(PlaybookSettings.isHudDisplayEnabled(mask2));

        // Reset restores all 10 toggles
        screen.resetDefaults();
        assertTrue(screen.isDefaultProfile());
        assertEquals(10, screen.effectiveEnabledCount());
        assertEquals(PlaybookSettings.DEFAULT_MASK, PlaybookSettings.maskOf(screen.getConfiguredStack()));
    }

    @Test
    void categoryTabsPartitionAllTenSettingsCleanly() {
        assertEquals(10, PlaybookSettingsScreen.optionsForTab(0).size());
        assertEquals(
                List.of(
                        PlaybookSettingsScreen.SettingOption.WORN_MASK,
                        PlaybookSettingsScreen.SettingOption.TRANSFORM_VFX_MASTER,
                        PlaybookSettingsScreen.SettingOption.MASK_EQUIP_HUD,
                        PlaybookSettingsScreen.SettingOption.BODY_AFTERIMAGE_TEAR,
                        PlaybookSettingsScreen.SettingOption.FACE_CHANGE_FLASH,
                        PlaybookSettingsScreen.SettingOption.TRANSFORM_CAMERA_SHAKE
                ),
                PlaybookSettingsScreen.optionsForTab(1));
        assertEquals(
                List.of(
                        PlaybookSettingsScreen.SettingOption.FINALE_STAGE_VFX,
                        PlaybookSettingsScreen.SettingOption.FINALE_SCREEN_FEEDBACK,
                        PlaybookSettingsScreen.SettingOption.SOUND_EFFECTS,
                        PlaybookSettingsScreen.SettingOption.HUD_DISPLAY
                ),
                PlaybookSettingsScreen.optionsForTab(2));
    }

    @Test
    void tinyViewportNeverProducesNanScrollOrNegativeMaxScroll() throws Exception {
        PlaybookSettingsScreen screen = new PlaybookSettingsScreen(null, mock(AbstractContainerMenu.class), mock(Slot.class));
        Field listTop = PlaybookSettingsScreen.class.getDeclaredField("listTop");
        Field listBottom = PlaybookSettingsScreen.class.getDeclaredField("listBottom");
        Field scroll = PlaybookSettingsScreen.class.getDeclaredField("scroll");
        Method maxScroll = PlaybookSettingsScreen.class.getDeclaredMethod("maxScroll");
        Method dragScrollbar = PlaybookSettingsScreen.class.getDeclaredMethod("dragScrollbar", double.class);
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
    void playbookSettingsLangKeysMatchAcrossLocales() throws Exception {
        Path dir = Path.of("src/main/resources/assets/goose_curios/lang");
        var zh = GsonHelper.parse(Files.readString(dir.resolve("zh_cn.json")));
        var en = GsonHelper.parse(Files.readString(dir.resolve("en_us.json")));

        assertTrue(zh.has("tooltip.goose_curios.playbook.open_settings"));
        assertTrue(en.has("tooltip.goose_curios.playbook.open_settings"));

        var zhKeys = zh.keySet().stream().filter(k -> k.contains("playbook_settings")).collect(Collectors.toSet());
        var enKeys = en.keySet().stream().filter(k -> k.contains("playbook_settings")).collect(Collectors.toSet());
        assertFalse(zhKeys.isEmpty());
        assertEquals(zhKeys, enKeys);

        for (PlaybookSettingsScreen.SettingOption opt : PlaybookSettingsScreen.SettingOption.values()) {
            assertTrue(zhKeys.contains("gui.goose_curios.playbook_settings." + opt.labelKey), opt.labelKey);
            assertTrue(zhKeys.contains("gui.goose_curios.playbook_settings." + opt.hintKey), opt.hintKey);
        }

        for (String key : zhKeys) {
            assertFalse(zh.get(key).getAsString().isBlank(), key);
            assertFalse(en.get(key).getAsString().isBlank(), key);
            assertEquals(zh.get(key).getAsString().split("%s", -1).length,
                    en.get(key).getAsString().split("%s", -1).length, key);
        }
    }
}
