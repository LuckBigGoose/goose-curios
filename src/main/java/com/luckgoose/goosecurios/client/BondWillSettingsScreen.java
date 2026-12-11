package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.compat.tacz.bondwill.BondWillSettings;
import com.luckgoose.goosecurios.item.BondWillItem;
import com.luckgoose.goosecurios.network.CurioSettingsUpdatePacket;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;

import java.util.List;

/**
 * 承载着邦德的意志特效设置界面（黑曜绯红战术主题）。
 */
public class BondWillSettingsScreen extends AbstractCurioSettingsScreen {
    private static final String PREFIX = "gui.goose_curios.bond_will_settings.";
    private static final int COMPLETE = 0xFF6EE7B7;

    private static final Theme THEME = new Theme(
            0xFF0D1015, 0xFF131720, 0xFF2B313C, 0xFF475060, 0xFF232833,
            0xFF151922, 0xFF202735, 0xFF0A0C11, 0xFF141820, 0xFF212836,
            0xFFFF4D5A, 0xFF33171D, 0xFF140708, COMPLETE, 0xFF132D26,
            0xFFFF4D5A, 0xFF4F5D6E, 0xFFE9EDF2, 0xFF9AA3B2, 0xFF646E7E, 0xFF222731,
            0xCC06080C, 0xD80A0D13, 0x16FF4D5A, 0xFF9E333C,
            0xFF284840, 0xFF191624, 0xFF1F242D
    );

    private static final int[][] NAV_GLYPHS = {
            {1, 1, 1, 1, 0, 1, 1, 1, 1},
            {0, 1, 0, 1, 1, 1, 0, 1, 0},
            {1, 0, 0, 1, 1, 0, 1, 1, 1},
            {1, 0, 1, 0, 1, 0, 1, 0, 1},
    };

    static final OptionDef[] OPTIONS = {
            OptionDef.of(PREFIX, "01", "desaturation", "desaturation_hint", 1, 0, true, false, COMPLETE),
            OptionDef.of(PREFIX, "02", "distortion", "distortion_hint", 1, 1, true, false, COMPLETE),
            OptionDef.of(PREFIX, "03", "shot_sound", "shot_sound_hint", 2, 2, true, false, COMPLETE),
            OptionDef.of(PREFIX, "04", "shot_effect", "shot_effect_hint", 2, 3, true, false, COMPLETE),
            OptionDef.of(PREFIX, "05", "hitbox_display", "hitbox_display_hint", 2, 4, false, false, COMPLETE),
    };

    public BondWillSettingsScreen(Screen parent, AbstractContainerMenu menu, Slot slot) {
        this(parent, menu, slot, slot != null ? slot.index : -1);
    }

    public BondWillSettingsScreen(Screen parent, AbstractContainerMenu menu, Slot slot, int serverSlotIndex) {
        super(parent, menu, slot, serverSlotIndex,
                THEME, PREFIX, "item.goose_curios.bond_will", "BOND // CORE",
                new String[]{"tab_all", "tab_timestop", "tab_combat", "back"},
                new String[]{"01 // ALL FX", "02 // TIME STOP", "03 // COMBAT", "ESC // BACK"},
                NAV_GLYPHS, BondWillSettings.SCHEMA, CurioSettingsUpdatePacket.Kind.BOND_WILL,
                BondWillItem.class, OPTIONS, -1);
    }

    static List<OptionDef> optionsForTab(int tab) {
        return filterOptionsForTab(OPTIONS, tab);
    }
}
