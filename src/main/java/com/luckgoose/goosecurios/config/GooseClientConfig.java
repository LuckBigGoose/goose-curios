package com.luckgoose.goosecurios.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * 客户端配置类
 *
 * @author luckgoose
 */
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
    public static final ForgeConfigSpec.BooleanValue UNDERTAKER_HUD_ENABLED;
    public static final ForgeConfigSpec.BooleanValue UNDERTAKER_VFX_ENABLED;
    public static final ForgeConfigSpec.BooleanValue RECEIVER_HUD_ENABLED;
    public static final ForgeConfigSpec.BooleanValue RECEIVER_VFX_ENABLED;
    public static final ForgeConfigSpec.BooleanValue PLAYBOOK_HUD_ENABLED;
    public static final ForgeConfigSpec.BooleanValue PLAYBOOK_VFX_ENABLED;
    public static final ForgeConfigSpec.IntValue PLAYBOOK_HUD_Y_OFFSET;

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
        builder.push("undertaker_lantern");
        UNDERTAKER_HUD_ENABLED = builder.define("hud_enabled", true);
        UNDERTAKER_VFX_ENABLED = builder.define("vfx_enabled", true);
        builder.pop();
        builder.push("gun_witchs_receiver");
        RECEIVER_HUD_ENABLED = builder.define("hud_enabled", true);
        RECEIVER_VFX_ENABLED = builder.define("vfx_enabled", true);
        builder.pop();
        builder.push("thousand_masks_playbook");
        PLAYBOOK_HUD_ENABLED = builder.define("hud_enabled", true);
        PLAYBOOK_VFX_ENABLED = builder.define("vfx_enabled", true);
        PLAYBOOK_HUD_Y_OFFSET = builder.defineInRange("hud_y_offset", 0, -200, 200);
        builder.pop();
        SPEC = builder.build();
    }

    // 144 FPS 渲染热路径零解箱/零 Map 查找缓存；于 ModConfigEvent Loading/Reloading 刷新。
    private static volatile boolean cachedBondWillHeadshotGuide = true;
    private static volatile double cachedBondWillHeadshotGuideMaxDistance = 80.0D;
    private static volatile boolean cachedNineCalamitiesHudEnabled = true;
    private static volatile boolean cachedNineCalamitiesVfxEnabled = true;
    private static volatile int cachedNineCalamitiesHudYOffset = 0;
    private static volatile boolean cachedIaijutsuHudEnabled = true;
    private static volatile boolean cachedIaijutsuVfxEnabled = true;
    private static volatile boolean cachedIaijutsuTargetEchoEnabled = true;
    private static volatile boolean cachedIaijutsuHitlagEnabled = false;
    private static volatile boolean cachedIaijutsuImpactShaderEnabled = true;
    private static volatile double cachedIaijutsuCameraMotionStrength = 1.0D;
    private static volatile boolean cachedBookburnerVfxEnabled = true;
    private static volatile boolean cachedUndertakerHudEnabled = true;
    private static volatile boolean cachedUndertakerVfxEnabled = true;
    private static volatile boolean cachedReceiverHudEnabled = true;
    private static volatile boolean cachedReceiverVfxEnabled = true;
    private static volatile boolean cachedPlaybookHudEnabled = true;
    private static volatile boolean cachedPlaybookVfxEnabled = true;
    private static volatile int cachedPlaybookHudYOffset = 0;

    public static void refreshCache() {
        if (!SPEC.isLoaded()) {
            resetCacheToDefaults();
            return;
        }
        cachedBondWillHeadshotGuide = BOND_WILL_HEADSHOT_GUIDE.get();
        cachedBondWillHeadshotGuideMaxDistance = BOND_WILL_HEADSHOT_GUIDE_MAX_DISTANCE.get();
        cachedNineCalamitiesHudEnabled = NINE_CALAMITIES_HUD_ENABLED.get();
        cachedNineCalamitiesVfxEnabled = NINE_CALAMITIES_VFX_ENABLED.get();
        cachedNineCalamitiesHudYOffset = NINE_CALAMITIES_HUD_Y_OFFSET.get();
        cachedIaijutsuHudEnabled = IAIJUTSU_HUD_ENABLED.get();
        cachedIaijutsuVfxEnabled = IAIJUTSU_VFX_ENABLED.get();
        cachedIaijutsuTargetEchoEnabled = IAIJUTSU_TARGET_ECHO_ENABLED.get();
        cachedIaijutsuHitlagEnabled = IAIJUTSU_HITLAG_ENABLED.get();
        cachedIaijutsuImpactShaderEnabled = IAIJUTSU_IMPACT_SHADER_ENABLED.get();
        cachedIaijutsuCameraMotionStrength = IAIJUTSU_CAMERA_MOTION_STRENGTH.get();
        cachedBookburnerVfxEnabled = BOOKBURNER_VFX_ENABLED.get();
        cachedUndertakerHudEnabled = UNDERTAKER_HUD_ENABLED.get();
        cachedUndertakerVfxEnabled = UNDERTAKER_VFX_ENABLED.get();
        cachedReceiverHudEnabled = RECEIVER_HUD_ENABLED.get();
        cachedReceiverVfxEnabled = RECEIVER_VFX_ENABLED.get();
        cachedPlaybookHudEnabled = PLAYBOOK_HUD_ENABLED.get();
        cachedPlaybookVfxEnabled = PLAYBOOK_VFX_ENABLED.get();
        cachedPlaybookHudYOffset = PLAYBOOK_HUD_Y_OFFSET.get();
    }

    public static void resetCacheToDefaults() {
        cachedBondWillHeadshotGuide = true;
        cachedBondWillHeadshotGuideMaxDistance = 80.0D;
        cachedNineCalamitiesHudEnabled = true;
        cachedNineCalamitiesVfxEnabled = true;
        cachedNineCalamitiesHudYOffset = 0;
        cachedIaijutsuHudEnabled = true;
        cachedIaijutsuVfxEnabled = true;
        cachedIaijutsuTargetEchoEnabled = true;
        cachedIaijutsuHitlagEnabled = false;
        cachedIaijutsuImpactShaderEnabled = true;
        cachedIaijutsuCameraMotionStrength = 1.0D;
        cachedBookburnerVfxEnabled = true;
        cachedUndertakerHudEnabled = true;
        cachedUndertakerVfxEnabled = true;
        cachedReceiverHudEnabled = true;
        cachedReceiverVfxEnabled = true;
        cachedPlaybookHudEnabled = true;
        cachedPlaybookVfxEnabled = true;
        cachedPlaybookHudYOffset = 0;
    }

    public static boolean bondWillHeadshotGuide() { return cachedBondWillHeadshotGuide; }
    public static double bondWillHeadshotGuideMaxDistance() { return cachedBondWillHeadshotGuideMaxDistance; }
    public static boolean nineCalamitiesHudEnabled() { return cachedNineCalamitiesHudEnabled; }
    public static boolean nineCalamitiesVfxEnabled() { return cachedNineCalamitiesVfxEnabled; }
    public static int nineCalamitiesHudYOffset() { return cachedNineCalamitiesHudYOffset; }
    public static boolean iaijutsuHudEnabled() { return cachedIaijutsuHudEnabled; }
    public static boolean iaijutsuVfxEnabled() { return cachedIaijutsuVfxEnabled; }
    public static boolean iaijutsuTargetEchoEnabled() { return cachedIaijutsuTargetEchoEnabled; }
    public static boolean iaijutsuHitlagEnabled() { return cachedIaijutsuHitlagEnabled; }
    public static boolean iaijutsuImpactShaderEnabled() { return cachedIaijutsuImpactShaderEnabled; }
    public static double iaijutsuCameraMotionStrength() { return cachedIaijutsuCameraMotionStrength; }
    public static boolean bookburnerVfxEnabled() { return cachedBookburnerVfxEnabled; }
    public static boolean undertakerHudEnabled() { return cachedUndertakerHudEnabled; }
    public static boolean undertakerVfxEnabled() { return cachedUndertakerVfxEnabled; }
    public static boolean receiverHudEnabled() { return cachedReceiverHudEnabled; }
    public static boolean receiverVfxEnabled() { return cachedReceiverVfxEnabled; }
    public static boolean playbookHudEnabled() { return cachedPlaybookHudEnabled; }
    public static boolean playbookVfxEnabled() { return cachedPlaybookVfxEnabled; }
    public static int playbookHudYOffset() { return cachedPlaybookHudYOffset; }
}
