package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.compat.irons.BookburnerState;
import io.redspace.ironsspellbooks.api.magic.SpellSelectionManager;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.spells.SpellData;
import io.redspace.ironsspellbooks.item.CastingItem;
import io.redspace.ironsspellbooks.item.Scroll;
import io.redspace.ironsspellbooks.player.ClientMagicData;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * 铁魔法客户端隔离桥接类（仅在客户端且检测到 {@code irons_spellbooks} 加载时调用）。
 */
final class IronsClientBridge {

    private IronsClientBridge() {
    }

    static IronsClientCompat.SelectedSpellInfo querySelectedSpell(Player player) {
        ItemStack main = player.getMainHandItem();
        ItemStack off = player.getOffhandItem();
        boolean holdingImplement = isSpellImplement(main) || isSpellImplement(off);

        SpellData activeData = resolveScrollSpell(main);
        if (activeData == null) {
            activeData = resolveScrollSpell(off);
        }
        if (activeData == null) {
            SpellSelectionManager manager = ClientMagicData.getSpellSelectionManager();
            if (manager != null) {
                SpellData selected = manager.getSelectedSpellData();
                if (selected != null && selected != SpellData.EMPTY) {
                    activeData = selected;
                }
            }
        }

        if (activeData == null || activeData == SpellData.EMPTY) {
            return new IronsClientCompat.SelectedSpellInfo(holdingImplement, false, false, 0);
        }

        AbstractSpell spell = activeData.getSpell();
        if (spell == null || "irons_spellbooks:none".equals(spell.getSpellId())) {
            return new IronsClientCompat.SelectedSpellInfo(holdingImplement, false, false, 0);
        }

        int effectiveLevel = spell.getLevelFor(activeData.getLevel(), player);
        CastType type = spell.getCastType();
        boolean chantedType = type == CastType.LONG || type == CastType.CONTINUOUS;
        int rawBaseTicks = chantedType ? Math.max(0, spell.getCastTime(effectiveLevel)) : 0;
        double rawCtr = AttributeRegistry.CAST_TIME_REDUCTION.isPresent()
                ? player.getAttributeValue(AttributeRegistry.CAST_TIME_REDUCTION.get())
                : 1.0D;
        int effectiveCastTicks = rawBaseTicks > 0
                ? BookburnerState.computeInvertedCastTimeTicks(rawBaseTicks, rawCtr, BookburnerState.Params.fromConfig())
                : 0;
        // 无论是手持法杖/卷轴/注入武器（如地狱战镰），还是在饰品槽佩戴法术书选中了有效法术，均可直接按键施法并实时预览增伤
        return new IronsClientCompat.SelectedSpellInfo(true, true, rawBaseTicks > 0, effectiveCastTicks);
    }

    private static SpellData resolveScrollSpell(ItemStack stack) {
        if (stack.isEmpty() || !(stack.getItem() instanceof Scroll) || !ISpellContainer.isSpellContainer(stack)) {
            return null;
        }
        ISpellContainer container = ISpellContainer.get(stack);
        if (container == null || container.isEmpty()) {
            return null;
        }
        SpellData data = container.getSpellAtIndex(0);
        return (data != null && data != SpellData.EMPTY) ? data : null;
    }

    private static boolean isSpellImplement(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        return stack.getItem() instanceof CastingItem
                || stack.getItem() instanceof Scroll
                || ISpellContainer.isSpellContainer(stack);
    }
}
