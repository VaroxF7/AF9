package com.gregtechceu.gtceu.core.mixins;

import com.gregtechceu.gtceu.config.ConfigHolder;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.rule.RuleEvaluator;
import net.minecraft.world.level.levelgen.material.rule.OreVeinRule;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(OreVeinRule.class)
public class OreVeinRuleMixin {

    @Shadow
    @Final
    private BlockState oreBlock;

    @Inject(method = "compile", at = @At("HEAD"), cancellable = true)
    private void gtceu$removeVanillaVeins(MaterialRuleContext context, CallbackInfoReturnable<RuleEvaluator> cir) {
        if (ConfigHolder.INSTANCE == null || !ConfigHolder.INSTANCE.worldgen.oreVeins.removeVanillaLargeOreVeins) {
            return;
        }
        for (OreVeinRule.VeinType type : OreVeinRule.VeinType.values()) {
            if (((OreVeinTypeAccessor) (Object) type).gtceu$getOreBlock() == this.oreBlock) {
                cir.setReturnValue((x, y, z) -> null);
                return;
            }
        }
    }
}
