package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.compat.irons.IronsCompat;
import net.minecraft.world.entity.player.Player;

/**
 * 客户端铁魔法当前选中法术读取安全门面（未安装 {@code irons_spellbooks} 时安全退化）。
 */
public final class IronsClientCompat {

    public record SelectedSpellInfo(boolean holdingSpellItem, boolean hasSpell, boolean wasChanted, int baseCastTicks) {
        public static final SelectedSpellInfo NONE = new SelectedSpellInfo(false, false, false, 0);
    }

    private IronsClientCompat() {
    }

    public static SelectedSpellInfo querySelectedSpell(Player player) {
        if (player == null || !IronsCompat.isLoaded()) {
            return SelectedSpellInfo.NONE;
        }
        return IronsClientBridge.querySelectedSpell(player);
    }
}
