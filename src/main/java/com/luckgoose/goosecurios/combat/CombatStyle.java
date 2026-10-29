package com.luckgoose.goosecurios.combat;

public enum CombatStyle {
    VANILLA_MELEE("vanilla_melee"),
    VANILLA_ARROW("vanilla_arrow"),
    TACZ("tacz"),
    IRONS_SPELLS("irons_spells"),
    GOETY_FOCUS("goety_focus"),
    SLASHBLADE("slashblade");

    public static final CombatStyle[] VALUES = values();

    private final String id;

    CombatStyle(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }
}
