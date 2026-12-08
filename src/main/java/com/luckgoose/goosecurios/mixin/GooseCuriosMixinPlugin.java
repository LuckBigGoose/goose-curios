package com.luckgoose.goosecurios.mixin;

import net.minecraftforge.fml.loading.FMLLoader;
import net.minecraftforge.fml.loading.LoadingModList;
import net.minecraftforge.fml.loading.moddiscovery.ModFileInfo;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/**
 * 软依赖 Mixin 条件加载插件：未安装联动模组时自动跳过对应 Mixin，避免任何类加载警告或异常。
 */
public class GooseCuriosMixinPlugin implements IMixinConfigPlugin {

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.contains(".irons.")) {
            return hasModAndTargetClass("irons_spellbooks", targetClassName);
        }
        // 葬仪师的提灯（.malum.）与枪巫的机匣（GoetySpellTargetingMixin / GoetyMobUtilMixin）暂未完成，功能 Mixin 先注释停用
        if (mixinClassName.contains(".malum.")) {
            return false;
            /*
            if (mixinClassName.endsWith("MalumIronsSpellsCompatMixin")) {
                LoadingModList modList = FMLLoader.getLoadingModList();
                return modList != null
                        && modList.getModFileById("malum") != null
                        && modList.getModFileById("irons_spellbooks") != null;
            }
            LoadingModList modList = FMLLoader.getLoadingModList();
            return modList != null && modList.getModFileById("malum") != null;
            */
        }
        if (mixinClassName.endsWith(".GoetySpellTargetingMixin")
                || mixinClassName.endsWith(".GoetyMobUtilMixin")) {
            return false;
        }
        if (mixinClassName.contains(".goety.")) {
            return hasModAndTargetClass("goety", targetClassName);
        }
        if (mixinClassName.contains(".champions.")) {
            return hasModAndTargetClass("champions", targetClassName);
        }
        if (mixinClassName.contains(".elementalcombat.")) {
            return hasModAndTargetClass("elementalcombat", targetClassName);
        }
        if (mixinClassName.endsWith(".LayerMainBladeGuardMixin")) {
            return hasModAndTargetClass("slashblade", targetClassName)
                    && !hasModAndTargetClass("slashblade",
                    "mods.flammpfeil.slashblade.client.renderer.layers.LayerSlashBlade");
        }
        if (mixinClassName.contains(".slashblade.")) {
            return hasModAndTargetClass("slashblade", targetClassName);
        }
        if (mixinClassName.contains(".tacz.")) {
            return hasModAndTargetClass("tacz", targetClassName);
        }
        if (mixinClassName.contains(".belatedgift.")) {
            return hasModAndTargetClass("slashblade",
                    "mods.flammpfeil.slashblade.client.renderer.util.BladeRenderState")
                    && hasModAndTargetClass("a_belated_gift", targetClassName);
        }
        return true;
    }

    private static boolean hasModAndTargetClass(String modId, String targetClassName) {
        LoadingModList modList = FMLLoader.getLoadingModList();
        if (modList == null) {
            return false;
        }
        ModFileInfo modFile = modList.getModFileById(modId);
        if (modFile == null) {
            return false;
        }
        try {
            Path targetPath = modFile.getFile().findResource(targetClassName.replace('.', '/') + ".class");
            return targetPath != null && Files.exists(targetPath);
        } catch (Throwable ignored) {
            return true;
        }
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
