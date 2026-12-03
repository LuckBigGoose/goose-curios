package com.luckgoose.goosecurios.combat;

/**
 * 倦怠剧场的千面戏谱 - 六大主动剧目流派枚举
 */
public enum CombatStyle {
    VANILLA_MELEE("vanilla_melee", 0xDCE6F2),
    VANILLA_ARROW("vanilla_arrow", 0x52E68C),
    TACZ("tacz", 0xFFB338),
    IRONS_SPELLS("irons_spells", 0x4DC8FF),
    GOETY_FOCUS("goety_focus", 0xC266FF),
    SLASHBLADE("slashblade", 0xFF4D6A);

    public static final CombatStyle[] VALUES = values();

    private final String id;
    private final int colorRgb;
    private final String translationKey;

    CombatStyle(String id, int colorRgb) {
        this.id = id;
        this.colorRgb = colorRgb;
        this.translationKey = "style.goose_curios." + id;
    }

    public String id() {
        return id;
    }

    public int colorRgb() {
        return colorRgb;
    }

    public String translationKey() {
        return translationKey;
    }

    public int bit() {
        return 1 << ordinal();
    }

    public static CombatStyle byOrdinal(int ordinal) {
        if (ordinal < 0 || ordinal >= VALUES.length) {
            return null;
        }
        return VALUES[ordinal];
    }
}
