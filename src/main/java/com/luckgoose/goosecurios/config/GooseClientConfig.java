package com.luckgoose.goosecurios.config;

import net.minecraftforge.common.ForgeConfigSpec;

import java.util.List;

/** 客户端配置类（直接复用 ForgeConfigSpec.ConfigValue 内置缓存，零额外 volatile 副本）。 */
public class GooseClientConfig {

    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.BooleanValue BOND_WILL_HEADSHOT_GUIDE;
    public static final ForgeConfigSpec.DoubleValue BOND_WILL_HEADSHOT_GUIDE_MAX_DISTANCE;
    public static final ForgeConfigSpec.BooleanValue NINE_CALAMITIES_HUD_ENABLED;
    public static final ForgeConfigSpec.BooleanValue NINE_CALAMITIES_VFX_ENABLED;
    public static final ForgeConfigSpec.IntValue NINE_CALAMITIES_HUD_Y_OFFSET;
    public static final ForgeConfigSpec.BooleanValue IAIJUTSU_HUD_ENABLED;
    public static final ForgeConfigSpec.BooleanValue IAIJUTSU_VFX_ENABLED;
    public static final ForgeConfigSpec.BooleanValue IAIJUTSU_TARGET_ECHO_ENABLED;
    public static final ForgeConfigSpec.BooleanValue IAIJUTSU_HITLAG_ENABLED;
    public static final ForgeConfigSpec.BooleanValue IAIJUTSU_IMPACT_SHADER_ENABLED;
    public static final ForgeConfigSpec.DoubleValue IAIJUTSU_CAMERA_MOTION_STRENGTH;
    public static final ForgeConfigSpec.BooleanValue BOOKBURNER_VFX_ENABLED;
    public static final ForgeConfigSpec.BooleanValue PLAYBOOK_HUD_ENABLED;
    public static final ForgeConfigSpec.BooleanValue PLAYBOOK_VFX_ENABLED;
    public static final ForgeConfigSpec.IntValue PLAYBOOK_HUD_Y_OFFSET;
    public static final ForgeConfigSpec.BooleanValue SKYBLOCK_INTRO_ENABLED;
    public static final ForgeConfigSpec.BooleanValue SKYBLOCK_INTRO_ALLOW_SKIP;
    public static final ForgeConfigSpec.DoubleValue SKYBLOCK_INTRO_AUDIO_VOLUME;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> SKYBLOCK_INTRO_BOOK_PAGES;
    public static final ForgeConfigSpec.ConfigValue<String> SKYBLOCK_INTRO_END_TITLE;
    public static final ForgeConfigSpec.ConfigValue<String> SKYBLOCK_INTRO_END_SUBTITLE;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.push("bond_will");
        BOND_WILL_HEADSHOT_GUIDE = builder.define("headshot_guide", true);
        BOND_WILL_HEADSHOT_GUIDE_MAX_DISTANCE = builder.defineInRange("headshot_guide_max_distance", 80.0D, 1.0D, 256.0D);
        builder.pop();
        builder.push("nine_calamities");
        NINE_CALAMITIES_HUD_ENABLED = builder.define("hud_enabled", true);
        NINE_CALAMITIES_VFX_ENABLED = builder.define("vfx_enabled", true);
        NINE_CALAMITIES_HUD_Y_OFFSET = builder.defineInRange("hud_y_offset", 0, -200, 200);
        builder.pop();
        builder.push("iaijutsu_ironclad");
        IAIJUTSU_HUD_ENABLED = builder.define("hud_enabled", true);
        IAIJUTSU_VFX_ENABLED = builder.define("vfx_enabled", true);
        IAIJUTSU_TARGET_ECHO_ENABLED = builder.define("target_echo_enabled", true);
        IAIJUTSU_HITLAG_ENABLED = builder
                .comment("Hitlag freeze frame on precise/perfect guard (screen briefly freezes 45-140ms). Default: false",
                        "精准/完美格挡成功时的顿帧（画面短暂定格 45~140ms）。默认关闭。")
                .define("hitlag_enabled", false);
        IAIJUTSU_IMPACT_SHADER_ENABLED = builder.define("impact_shader_enabled", true);
        IAIJUTSU_CAMERA_MOTION_STRENGTH = builder.defineInRange("camera_motion_strength", 1.0D, 0.0D, 2.0D);
        builder.pop();
        builder.push("bookburner_tongue_stud");
        BOOKBURNER_VFX_ENABLED = builder.define("vfx_enabled", true);
        builder.pop();
        builder.push("thousand_masks_playbook");
        PLAYBOOK_HUD_ENABLED = builder.define("hud_enabled", true);
        PLAYBOOK_VFX_ENABLED = builder.define("vfx_enabled", true);
        PLAYBOOK_HUD_Y_OFFSET = builder.defineInRange("hud_y_offset", 0, -200, 200);
        builder.pop();
        builder.push("skyblock_intro");
        SKYBLOCK_INTRO_ENABLED = builder
                .comment("Play the custom first-join Skyblock intro cutscene when entering a Skyblock world.",
                        "首次进入空岛世界时播放自定义入场动画。")
                .define("enabled", true);
        SKYBLOCK_INTRO_ALLOW_SKIP = builder
                .comment("Allow holding Space or ESC to skip the Skyblock intro cutscene.",
                        "允许长按 Space 或 ESC 跳过空岛入场动画。")
                .define("allow_skip", true);
        SKYBLOCK_INTRO_AUDIO_VOLUME = builder
                .comment("Volume multiplier for custom Skyblock intro sound cues (0.0 - 2.0).",
                        "空岛入场动画自定义音效音量倍率（0.0 ~ 2.0）。")
                .defineInRange("audio_volume", 1.0D, 0.0D, 2.0D);
        SKYBLOCK_INTRO_BOOK_PAGES = builder
                .comment("Catchphrases displayed sequentially across the first-person book pages.",
                        "第一幕翻书依次展示的文案列表。")
                .defineListAllowEmpty(List.of("book_pages"),
                        () -> List.of("有空再改", "啥意思", "这是设定", "不重要", "不想改", "再说吧", "修不了"),
                        o -> o instanceof String s && !s.isBlank());
        SKYBLOCK_INTRO_END_TITLE = builder
                .comment("Main title shown when returning to first-person on the skyblock island.",
                        "切回空岛第一人称时展示的主标题。")
                .define("end_title", "Chapter of Yuusha 3");
        SKYBLOCK_INTRO_END_SUBTITLE = builder
                .comment("Subtitle shown beneath the main title when the intro finishes.",
                        "收尾副标题。")
                .define("end_subtitle", "祝你所向披靡，或者至少带回一个好听的故事。");
        builder.pop();
        SPEC = builder.build();
    }

    private static <T> T read(ForgeConfigSpec.ConfigValue<T> v) {
        return ConfigUtil.get(SPEC, v);
    }

    public static boolean bondWillHeadshotGuide() { return read(BOND_WILL_HEADSHOT_GUIDE); }
    public static double bondWillHeadshotGuideMaxDistance() { return read(BOND_WILL_HEADSHOT_GUIDE_MAX_DISTANCE); }
    public static boolean nineCalamitiesHudEnabled() { return read(NINE_CALAMITIES_HUD_ENABLED); }
    public static boolean nineCalamitiesVfxEnabled() { return read(NINE_CALAMITIES_VFX_ENABLED); }
    public static int nineCalamitiesHudYOffset() { return read(NINE_CALAMITIES_HUD_Y_OFFSET); }
    public static boolean iaijutsuHudEnabled() { return read(IAIJUTSU_HUD_ENABLED); }
    public static boolean iaijutsuVfxEnabled() { return read(IAIJUTSU_VFX_ENABLED); }
    public static boolean iaijutsuTargetEchoEnabled() { return read(IAIJUTSU_TARGET_ECHO_ENABLED); }
    public static boolean iaijutsuHitlagEnabled() { return read(IAIJUTSU_HITLAG_ENABLED); }
    public static boolean iaijutsuImpactShaderEnabled() { return read(IAIJUTSU_IMPACT_SHADER_ENABLED); }
    public static double iaijutsuCameraMotionStrength() { return read(IAIJUTSU_CAMERA_MOTION_STRENGTH); }
    public static boolean bookburnerVfxEnabled() { return read(BOOKBURNER_VFX_ENABLED); }
    public static boolean playbookHudEnabled() { return read(PLAYBOOK_HUD_ENABLED); }
    public static boolean playbookVfxEnabled() { return read(PLAYBOOK_VFX_ENABLED); }
    public static int playbookHudYOffset() { return read(PLAYBOOK_HUD_Y_OFFSET); }
    public static boolean skyblockIntroEnabled() { return read(SKYBLOCK_INTRO_ENABLED); }
    public static boolean skyblockIntroAllowSkip() { return read(SKYBLOCK_INTRO_ALLOW_SKIP); }
    public static double skyblockIntroAudioVolume() { return read(SKYBLOCK_INTRO_AUDIO_VOLUME); }
    public static List<? extends String> skyblockIntroBookPages() { return read(SKYBLOCK_INTRO_BOOK_PAGES); }
    public static String skyblockIntroEndTitle() { return read(SKYBLOCK_INTRO_END_TITLE); }
    public static String skyblockIntroEndSubtitle() { return read(SKYBLOCK_INTRO_END_SUBTITLE); }
}
