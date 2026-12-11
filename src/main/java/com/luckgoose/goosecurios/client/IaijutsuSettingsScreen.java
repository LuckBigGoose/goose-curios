package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.compat.slashblade.IaijutsuSettings;
import com.luckgoose.goosecurios.item.IaijutsuIroncladItem;
import com.luckgoose.goosecurios.network.CurioSettingsUpdatePacket;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;

/**
 * 寸鞘·明镜见切特效、音效与 HUD 设置界面（苍青鎏金战术主题）。
 */
public class IaijutsuSettingsScreen extends AbstractCurioSettingsScreen {
    private static final String PREFIX = "gui.goose_curios.iaijutsu_settings.";
    private static final int ACCENT = 0xFF56E4FF;
    private static final int COMPLETE = 0xFF6EE7B7;
    private static final int GOLD = 0xFFFFE066;

    private static final Theme THEME = new Theme(
            0xFF0D1015, 0xFF131822, 0xFF283240, 0xFF47576C, 0xFF212936,
            0xFF141A24, 0xFF1E2736, 0xFF0A0D12, 0xFF131922, 0xFF1E2938,
            ACCENT, 0xFF102A36, 0xFF06161E, COMPLETE, 0xFF132D26,
            GOLD, 0xFF4F5D6E, 0xFFE9EFF5, 0xFF9AA5B4, 0xFF637082, 0xFF202733,
            0xCC06090F, 0xD80A1018, 0x1656E4FF, 0xFF2889A8,
            0xFF284840, 0xFF151C24, 0xFF1D2430
    );

    private static final int[][] NAV_GLYPHS = {
            {1, 1, 1, 1, 0, 1, 1, 1, 1},
            {0, 1, 0, 1, 1, 1, 0, 1, 0},
            {1, 0, 1, 0, 1, 1, 1, 0, 1},
            {1, 0, 1, 0, 1, 0, 1, 0, 1},
    };

    static final OptionDef[] OPTIONS = {
            OptionDef.of(PREFIX, "01", "parry_vfx_master", "parry_vfx_master_hint", 1, 0, true, false, COMPLETE),
            OptionDef.of(PREFIX, "02", "simplify_all_vfx", "simplify_all_vfx_hint", 1, 9, false, true, ACCENT),
            OptionDef.of(PREFIX, "03", "perfect_vfx", "perfect_vfx_hint", 1, 1, true, true, GOLD),
            OptionDef.of(PREFIX, "04", "precise_vfx", "precise_vfx_hint", 1, 2, true, true, COMPLETE),
            OptionDef.of(PREFIX, "05", "normal_vfx", "normal_vfx_hint", 1, 3, true, true, COMPLETE),
            OptionDef.of(PREFIX, "06", "target_echo_vfx", "target_echo_vfx_hint", 1, 10, true, true, COMPLETE),
            OptionDef.of(PREFIX, "07", "perfect_sound", "perfect_sound_hint", 2, 4, true, false, GOLD),
            OptionDef.of(PREFIX, "08", "precise_sound", "precise_sound_hint", 2, 5, true, false, COMPLETE),
            OptionDef.of(PREFIX, "09", "normal_sound", "normal_sound_hint", 2, 6, true, false, COMPLETE),
            OptionDef.of(PREFIX, "10", "stack_chime_sound", "stack_chime_sound_hint", 2, 7, true, false, COMPLETE),
            OptionDef.of(PREFIX, "11", "hud_display", "hud_display_hint", 2, 8, true, false, COMPLETE),
    };

    public IaijutsuSettingsScreen(Screen parent, AbstractContainerMenu menu, Slot slot) {
        this(parent, menu, slot, slot != null ? slot.index : -1);
    }

    public IaijutsuSettingsScreen(Screen parent, AbstractContainerMenu menu, Slot slot, int serverSlotIndex) {
        super(parent, menu, slot, serverSlotIndex,
                THEME, PREFIX, "item.goose_curios.iaijutsu_ironclad", "MIKIRI // CORE",
                new String[]{"tab_all", "tab_parry_vfx", "tab_audio_hud", "back"},
                new String[]{"01 // ALL", "02 // PARRY FX", "03 // AUDIO & HUD", "ESC // BACK"},
                NAV_GLYPHS, IaijutsuSettings.SCHEMA, CurioSettingsUpdatePacket.Kind.IAIJUTSU,
                IaijutsuIroncladItem.class, OPTIONS, 0);
    }

    static java.util.List<OptionDef> optionsForTab(int tab) {
        return filterOptionsForTab(OPTIONS, tab);
    }

    @Override
    protected void onClientSettingsChanged(int mask) {
        IaijutsuClientDisplay.acceptSettingsMask(mask);
    }
}
