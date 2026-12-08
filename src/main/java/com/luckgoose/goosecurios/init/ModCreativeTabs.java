package com.luckgoose.goosecurios.init;

import com.luckgoose.goosecurios.GooseCuriosMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

/**
 * 模组创造模式标签页注册类
 *
 * @author luckgoose
 */
public class ModCreativeTabs {

    public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, GooseCuriosMod.MOD_ID);

    /** Goose Curios 创造模式标签页 */
    public static final RegistryObject<CreativeModeTab> GOOSE_CURIOS_TAB = CREATIVE_MODE_TABS.register("goose_curios_tab", () -> CreativeModeTab.builder()
            .icon(() -> {
                ItemStack icon = new ItemStack(ModItems.ADVANCEMENT_ICON.get());
                icon.getOrCreateTag().putInt("CustomModelData", 1);
                return icon;
            })
            .title(Component.translatable("itemGroup.goose_curios"))
            .displayItems((parameters, output) -> {
                output.accept(ModItems.NINE_DEMONS_NINE_CALAMITIES.get());
                output.accept(ModItems.CYBER_PSYCHOSIS.get());
                output.accept(ModItems.BOND_WILL.get());
                output.accept(ModItems.LOVINS_WRATH.get());
                output.accept(ModItems.IAIJUTSU_IRONCLAD.get());
                output.accept(ModItems.BOOKBURNER_TONGUE_STUD.get());
                output.accept(ModItems.UNDERTAKER_LANTERN.get());
                output.accept(ModItems.GUN_WITCHS_RECEIVER.get());
                output.accept(ModItems.THOUSAND_MASKS_PLAYBOOK.get());
            })
            .build());

    public static void register(IEventBus eventBus) {
        CREATIVE_MODE_TABS.register(eventBus);
    }
}
