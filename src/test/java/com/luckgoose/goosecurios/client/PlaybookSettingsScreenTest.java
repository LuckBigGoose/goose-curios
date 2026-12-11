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

        int mask = PlaybookSettings.maskOf(stack);
        assertEquals(PlaybookSettings.DEFAULT_MASK, mask);
        assertTrue(PlaybookSettings.isWornMaskEnabled(mask));
        assertTrue(PlaybookSettings.isTransformVfxMasterEnabled(mask));
        assertTrue(PlaybookSettings.isMaskEquipHudEnabled(mask));
        assertTrue(PlaybookSettings.isBodyAfterimageTearEnabled(mask));
        assertTrue(PlaybookSettings.isFaceChangeFlashEnabled(mask));
        assertTrue(PlaybookSettings.isTransformCameraShakeEnabled(mask));
        assertTrue(PlaybookSettings.isFinaleStageVfxEnabled(mask));
        assertTrue(PlaybookSettings.isFinaleScreenFeedbackEnabled(mask));
        assertTrue(PlaybookSettings.isSoundEffectsEnabled(mask));
        assertTrue(PlaybookSettings.isHudDisplayEnabled(mask));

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
        screen.toggleOptionIndex(1);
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

        // Toggling WORN_MASK (0) and HUD_DISPLAY (9) reduces effective count further (5 -> 3)
        screen.toggleOptionIndex(0);
        screen.toggleOptionIndex(9);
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
                List.of("worn_mask", "transform_vfx_master", "mask_equip_hud",
                        "body_afterimage_tear", "face_change_flash", "transform_camera_shake"),
                PlaybookSettingsScreen.optionsForTab(1).stream().map(AbstractCurioSettingsScreen.OptionDef::labelKey).toList());
        assertEquals(
                List.of("finale_stage_vfx", "finale_screen_feedback", "sound_effects", "hud_display"),
                PlaybookSettingsScreen.optionsForTab(2).stream().map(AbstractCurioSettingsScreen.OptionDef::labelKey).toList());
    }

    @Test
    void tinyViewportNeverProducesNanScrollOrNegativeMaxScroll() {
        PlaybookSettingsScreen screen = new PlaybookSettingsScreen(null, mock(AbstractContainerMenu.class), mock(Slot.class));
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

        for (AbstractCurioSettingsScreen.OptionDef opt : PlaybookSettingsScreen.OPTIONS) {
            assertTrue(zhKeys.contains("gui.goose_curios.playbook_settings." + opt.labelKey()), opt.labelKey());
            assertTrue(zhKeys.contains("gui.goose_curios.playbook_settings." + opt.hintKey()), opt.hintKey());
        }

        for (String key : zhKeys) {
            assertFalse(zh.get(key).getAsString().isBlank(), key);
            assertFalse(en.get(key).getAsString().isBlank(), key);
            assertEquals(zh.get(key).getAsString().split("%s", -1).length,
                    en.get(key).getAsString().split("%s", -1).length, key);
        }
    }
}
