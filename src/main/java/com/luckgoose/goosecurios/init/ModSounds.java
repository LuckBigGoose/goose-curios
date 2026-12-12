package com.luckgoose.goosecurios.init;

import com.luckgoose.goosecurios.GooseCuriosMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * 模组音效注册类
 *
 * <p>负责注册所有自定义音效
 *
 * @author luckgoose
 */
public class ModSounds {

    public static final DeferredRegister<SoundEvent> SOUND_EVENTS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, GooseCuriosMod.MOD_ID);

    /** 邦德的意志射击冲击音效 */
    public static final RegistryObject<SoundEvent> BOND_WILL_BOOM = SOUND_EVENTS.register("bond_will_boom",
            () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(GooseCuriosMod.MOD_ID, "bond_will_boom")));

    /** 寸鞘·明镜见切：普通格挡刀脊招架金属音 */
    public static final RegistryObject<SoundEvent> IAIJUTSU_GUARD_NORMAL = SOUND_EVENTS.register("iaijutsu_guard_normal",
            () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(GooseCuriosMod.MOD_ID, "iaijutsu_guard_normal")));

    /** 寸鞘·明镜见切：精准格挡清脆弹刀金属音 */
    public static final RegistryObject<SoundEvent> IAIJUTSU_GUARD_PRECISE = SOUND_EVENTS.register("iaijutsu_guard_precise",
            () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(GooseCuriosMod.MOD_ID, "iaijutsu_guard_precise")));

    /** 寸鞘·明镜见切：完美格挡悠长刀鸣共鸣音 */
    public static final RegistryObject<SoundEvent> IAIJUTSU_GUARD_PERFECT = SOUND_EVENTS.register("iaijutsu_guard_perfect",
            () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(GooseCuriosMod.MOD_ID, "iaijutsu_guard_perfect")));

    public static final RegistryObject<SoundEvent> SKYBLOCK_INTRO_PAGE_TURN = SOUND_EVENTS.register("skyblock_intro_page_turn",
            () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(GooseCuriosMod.MOD_ID, "skyblock_intro_page_turn")));

    public static final RegistryObject<SoundEvent> SKYBLOCK_INTRO_STAMP = SOUND_EVENTS.register("skyblock_intro_stamp",
            () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(GooseCuriosMod.MOD_ID, "skyblock_intro_stamp")));

    public static final RegistryObject<SoundEvent> SKYBLOCK_INTRO_PLANET_SHATTER = SOUND_EVENTS.register("skyblock_intro_planet_shatter",
            () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(GooseCuriosMod.MOD_ID, "skyblock_intro_planet_shatter")));

    public static final RegistryObject<SoundEvent> SKYBLOCK_INTRO_VOID_FOCUS = SOUND_EVENTS.register("skyblock_intro_void_focus",
            () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(GooseCuriosMod.MOD_ID, "skyblock_intro_void_focus")));

    public static final RegistryObject<SoundEvent> SKYBLOCK_INTRO_GOOSE_HONK = SOUND_EVENTS.register("skyblock_intro_goose_honk",
            () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(GooseCuriosMod.MOD_ID, "skyblock_intro_goose_honk")));

    public static final RegistryObject<SoundEvent> SKYBLOCK_INTRO_GOOSE_KICK_HONK = SOUND_EVENTS.register("skyblock_intro_goose_kick_honk",
            () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(GooseCuriosMod.MOD_ID, "skyblock_intro_goose_kick_honk")));

    public static final RegistryObject<SoundEvent> SKYBLOCK_INTRO_BOOK_SMASH = SOUND_EVENTS.register("skyblock_intro_book_smash",
            () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(GooseCuriosMod.MOD_ID, "skyblock_intro_book_smash")));

    public static void register(IEventBus eventBus) {
        SOUND_EVENTS.register(eventBus);
    }
}
