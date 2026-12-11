package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.compat.playbook.PlaybookSettings;
import com.luckgoose.goosecurios.item.ThousandMasksPlaybookItem;
import com.luckgoose.goosecurios.network.CurioSettingsUpdatePacket;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;

import java.util.List;

/**
 * 倦怠剧场的千面戏谱设置界面（鎏金紫剧场战术主题）。
 */
public class PlaybookSettingsScreen extends AbstractCurioSettingsScreen {
    private static final String PREFIX = "gui.goose_curios.playbook_settings.";
    private static final int ACCENT = 0xFFE8B84B;
    private static final int VIOLET = 0xFFC084FC;
    private static final int COMPLETE = 0xFF6EE7B7;

    private static final Theme THEME = new Theme(
            0xFF0E0D15, 0xFF161322, 0xFF2E2840, 0xFF534870, 0xFF252035,
            0xFF151320, 0xFF211D32, 0xFF0A0910, 0xFF14121F, 0xFF231E34,
            ACCENT, 0xFF2D2212, 0xFF1A1205, COMPLETE, 0xFF132D26,
            ACCENT, 0xFF555066, 0xFFF0EDF5, 0xFFA49DB5, 0xFF6B657E, 0xFF221E30,
            0xCC07060D, 0xD80D0B18, 0x16C084FC, 0xFF9C782D,
            0xFF3E3156, 0xFF191624, 0xFF1F1B2E
    );

    private static final int[][] NAV_GLYPHS = {
            {1, 1, 1, 1, 0, 1, 1, 1, 1},
            {0, 1, 0, 1, 1, 1, 0, 1, 0},
            {1, 0, 1, 0, 1, 1, 1, 0, 1},
            {1, 0, 1, 0, 1, 0, 1, 0, 1},
    };

    static final OptionDef[] OPTIONS = {
            OptionDef.of(PREFIX, "01", "worn_mask", "worn_mask_hint", 1, 0, true, false, ACCENT),
            OptionDef.of(PREFIX, "02", "transform_vfx_master", "transform_vfx_master_hint", 1, 1, true, false, VIOLET),
            OptionDef.of(PREFIX, "03", "mask_equip_hud", "mask_equip_hud_hint", 1, 2, true, true, VIOLET),
            OptionDef.of(PREFIX, "04", "body_afterimage_tear", "body_afterimage_tear_hint", 1, 3, true, true, VIOLET),
            OptionDef.of(PREFIX, "05", "face_change_flash", "face_change_flash_hint", 1, 4, true, true, VIOLET),
            OptionDef.of(PREFIX, "06", "transform_camera_shake", "transform_camera_shake_hint", 1, 5, true, true, VIOLET),
            OptionDef.of(PREFIX, "07", "finale_stage_vfx", "finale_stage_vfx_hint", 2, 6, true, false, ACCENT),
            OptionDef.of(PREFIX, "08", "finale_screen_feedback", "finale_screen_feedback_hint", 2, 7, true, false, COMPLETE),
            OptionDef.of(PREFIX, "09", "sound_effects", "sound_effects_hint", 2, 8, true, false, COMPLETE),
            OptionDef.of(PREFIX, "10", "hud_display", "hud_display_hint", 2, 9, true, false, COMPLETE),
    };

    public PlaybookSettingsScreen(Screen parent, AbstractContainerMenu menu, Slot slot) {
        this(parent, menu, slot, slot != null ? slot.index : -1);
    }

    public PlaybookSettingsScreen(Screen parent, AbstractContainerMenu menu, Slot slot, int serverSlotIndex) {
        super(parent, menu, slot, serverSlotIndex,
                THEME, PREFIX, "item.goose_curios.thousand_masks_playbook", "MASKS // CORE",
                new String[]{"tab_all", "tab_mask_vfx", "tab_stage_hud", "back"},
                new String[]{"01 // ALL FX", "02 // MASK FX", "03 // STAGE & HUD", "ESC // BACK"},
                NAV_GLYPHS, PlaybookSettings.SCHEMA, CurioSettingsUpdatePacket.Kind.PLAYBOOK,
                ThousandMasksPlaybookItem.class, OPTIONS, 1);
    }

    static List<OptionDef> optionsForTab(int tab) {
        return filterOptionsForTab(OPTIONS, tab);
    }

    @Override
    protected void onClientSettingsChanged(int mask) {
        PlaybookClientDisplay.acceptSettingsMask(mask);
        if (minecraft != null && minecraft.player != null) {
            PlaybookMaskTransformClient.acceptLocalSettingsMask(minecraft.player.getUUID(), mask);
        }
    }
}
