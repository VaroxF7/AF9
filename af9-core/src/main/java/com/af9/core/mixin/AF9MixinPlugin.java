package com.af9.core.mixin;

import com.af9.core.compat.MergedMods;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** Leaves the mixins that took over another mod's job out while that mod is still installed ({@link MergedMods}). */
public final class AF9MixinPlugin implements IMixinConfigPlugin {

    private static final String PACKAGE = "com.af9.core.mixin.";

    /** Mixin (without the package) to the mod that did the same before. */
    private static final Map<String, String> TOOK_OVER = Map.of(
            "client.MenuBlurMixin", MergedMods.BLUR,
            "client.MenuBackgroundMixin", MergedMods.BLUR,
            "world.SnowUnderTreesTickMixin", MergedMods.SNOW_UNDER_TREES,
            "tconstruct.CraftingStationMenuMixin", MergedMods.CRAFTING_STATION_FIX,
            "kubejs.ModifyRecipeGridMixin", MergedMods.CRAFTING_STATION_FIX);

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        String mod = mixinClassName.startsWith(PACKAGE) ? TOOK_OVER.get(mixinClassName.substring(PACKAGE.length())) : null;
        return mod == null || MergedMods.replaces(mod);
    }

    @Override
    public void onLoad(String mixinPackage) {}

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
