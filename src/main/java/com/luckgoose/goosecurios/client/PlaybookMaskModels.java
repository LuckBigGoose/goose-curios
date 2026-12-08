package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.GooseCuriosMod;
import com.luckgoose.goosecurios.combat.CombatStyle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.ModelEvent;
import org.jetbrains.annotations.Nullable;

/**
 * 千面戏谱 6+1 枚 3D 戏剧脸谱模型注册与查询表（6 大流派脸谱 + 1 枚默认素面）。
 */
@OnlyIn(Dist.CLIENT)
public final class PlaybookMaskModels {

    public static final ResourceLocation BLANK_MODEL =
            new ResourceLocation(GooseCuriosMod.MOD_ID, "item/playbook_mask/blank");

    private static final ResourceLocation[] STYLE_MODELS = new ResourceLocation[CombatStyle.VALUES.length];

    static {
        for (CombatStyle style : CombatStyle.VALUES) {
            STYLE_MODELS[style.ordinal()] = new ResourceLocation(
                    GooseCuriosMod.MOD_ID, "item/playbook_mask/" + style.id());
        }
    }

    private PlaybookMaskModels() {
    }

    public static ResourceLocation modelLocationForStyle(int styleOrdinal) {
        if (styleOrdinal >= 0 && styleOrdinal < STYLE_MODELS.length) {
            return STYLE_MODELS[styleOrdinal];
        }
        return BLANK_MODEL;
    }

    public static void registerAdditional(ModelEvent.RegisterAdditional event) {
        event.register(BLANK_MODEL);
        for (ResourceLocation loc : STYLE_MODELS) {
            event.register(loc);
        }
    }

    @Nullable
    public static BakedModel getBakedModel(int styleOrdinal) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return null;
        }
        ModelManager manager = mc.getModelManager();
        ResourceLocation loc = modelLocationForStyle(styleOrdinal);
        BakedModel model = manager.getModel(loc);
        if (model == null || model == manager.getMissingModel()) {
            return null;
        }
        return model;
    }
}
