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
}
