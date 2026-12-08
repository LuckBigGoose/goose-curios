package com.luckgoose.goosecurios.init;

import com.luckgoose.goosecurios.GooseCuriosMod;
import com.luckgoose.goosecurios.item.BondWillItem;
import com.luckgoose.goosecurios.item.BookburnerTongueStudItem;
import com.luckgoose.goosecurios.item.CyberPsychosisItem;
import com.luckgoose.goosecurios.item.GunWitchsReceiverItem;
import com.luckgoose.goosecurios.item.IaijutsuIroncladItem;
import com.luckgoose.goosecurios.item.LovinsWrathItem;
import com.luckgoose.goosecurios.item.NineDemonsNineCalamitiesRingItem;
import com.luckgoose.goosecurios.item.ThousandMasksPlaybookItem;
import com.luckgoose.goosecurios.item.UndertakerLanternItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * 模组物品注册类
 *
 * @author luckgoose
 */
public class ModItems {

    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, GooseCuriosMod.MOD_ID);

    /** 九魔·九厄戒指 */
    public static final RegistryObject<Item> NINE_DEMONS_NINE_CALAMITIES = ITEMS.register("nine_demons_nine_calamities",
            () -> new NineDemonsNineCalamitiesRingItem(new Item.Properties().stacksTo(1)));

    /** 赛博精神病戒指 */
    public static final RegistryObject<Item> CYBER_PSYCHOSIS = ITEMS.register("cyber_psychosis",
            () -> new CyberPsychosisItem(new Item.Properties().stacksTo(1)));

    /** 邦德的意志戒指 */
    public static final RegistryObject<Item> BOND_WILL = ITEMS.register("bond_will",
            () -> new BondWillItem(new Item.Properties().stacksTo(1)));

    /** lovin的愤怒戒指 */
    public static final RegistryObject<Item> LOVINS_WRATH = ITEMS.register("lovins_wrath",
            () -> new LovinsWrathItem(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));

    /** 寸鞘·明镜见切 */
    public static final RegistryObject<Item> IAIJUTSU_IRONCLAD = ITEMS.register("iaijutsu_ironclad",
            () -> new IaijutsuIroncladItem(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));

    /** 焚书者的舌钉 */
    public static final RegistryObject<Item> BOOKBURNER_TONGUE_STUD = ITEMS.register("bookburner_tongue_stud",
            () -> new BookburnerTongueStudItem(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));

    /** 葬仪师的提灯 */
    public static final RegistryObject<Item> UNDERTAKER_LANTERN = ITEMS.register("undertaker_lantern",
            () -> new UndertakerLanternItem(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));

    /** 枪巫的机匣 */
    public static final RegistryObject<Item> GUN_WITCHS_RECEIVER = ITEMS.register("gun_witchs_receiver",
            () -> new GunWitchsReceiverItem(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));

    /** 倦怠剧场的千面戏谱 */
    public static final RegistryObject<Item> THOUSAND_MASKS_PLAYBOOK = ITEMS.register("thousand_masks_playbook",
            () -> new ThousandMasksPlaybookItem(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));

    /** 成就与创造标签页图标承载物品（不进创造物品列表，按 CustomModelData 切换贴图） */
    public static final RegistryObject<Item> ADVANCEMENT_ICON = ITEMS.register("advancement_icon",
            () -> new Item(new Item.Properties().stacksTo(1)));

    public static void register(IEventBus eventBus) {
        ITEMS.register(eventBus);
    }
}
