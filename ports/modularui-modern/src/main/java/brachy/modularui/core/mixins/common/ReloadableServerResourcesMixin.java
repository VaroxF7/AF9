package brachy.modularui.core.mixins.common;

import brachy.modularui.utils.RegistryAccessContainer;

import net.minecraft.commands.Commands;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentInitializers;
import net.minecraft.server.ReloadableServerRegistries;
import net.minecraft.server.ReloadableServerResources;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.flag.FeatureFlagSet;
import net.neoforged.neoforge.common.conditions.ICondition;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(ReloadableServerResources.class)
public abstract class ReloadableServerResourcesMixin {

    @Shadow
    public abstract ICondition.IContext getConditionContext();

    @Inject(method = "<init>", at = @At("TAIL"))
    private void mui$hookResourceLoad(ReloadableServerRegistries.LoadResult loadingContext,
                                      FeatureFlagSet enabledFeatures,
                                      Commands.CommandSelection commandSelection,
                                      List<Registry.PendingTags<?>> postponedTags,
                                      PermissionSet functionCompilationPermissions,
                                      List<DataComponentInitializers.PendingComponents<?>> newComponents,
                                      CallbackInfo ci) {
        RegistryAccessContainer.update(loadingContext.layers().compositeAccess(), getConditionContext());
    }
}
