package com.gregtechceu.gtceu.common.block;

import com.gregtechceu.gtceu.api.fluids.GTFluid;
import com.gregtechceu.gtceu.api.fluids.attribute.FluidAttributes;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.InsideBlockEffectType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The block a material's fluid is placed in the world as. The fluid's attributes work on whoever stands in it: a hot
 * fluid ignites and burns like lava, a cryogenic one freezes, an acid hurts.
 */
public class MaterialFluidBlock extends LiquidBlock {

    /** At and above this temperature (Kelvin) a fluid ignites and burns what is in it. */
    public static final int HOT_KELVIN = 450;
    /** At and above this temperature it burns as much as lava does. */
    public static final int SCALDING_KELVIN = 1000;
    /** At and below this temperature (liquid oxygen and colder) a fluid freezes what is in it. */
    public static final int CRYOGENIC_KELVIN = 120;

    private final GTFluid gtFluid;

    public MaterialFluidBlock(GTFluid fluid, Properties properties) {
        super(fluid, properties);
        this.gtFluid = fluid;
    }

    @Override
    public MutableComponent getName() {
        return this.fluid.getDescription().copy();
    }

    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity,
                                InsideBlockEffectApplier effectApplier, boolean isPrecise) {
        super.entityInside(state, level, pos, entity, effectApplier, isPrecise);
        // only what is below the surface of the fluid
        var shape = state.getFluidState().getShape(level, pos);
        if (shape.isEmpty() || !shape.bounds().move(pos).intersects(entity.getBoundingBox())) return;

        int temperature = gtFluid.getTemperature();
        if (temperature >= SCALDING_KELVIN) {
            effectApplier.apply(InsideBlockEffectType.CLEAR_FREEZE);
            effectApplier.apply(InsideBlockEffectType.LAVA_IGNITE);
            effectApplier.runAfter(InsideBlockEffectType.LAVA_IGNITE, Entity::lavaHurt);
        } else if (temperature >= HOT_KELVIN) {
            effectApplier.apply(InsideBlockEffectType.CLEAR_FREEZE);
            effectApplier.apply(InsideBlockEffectType.FIRE_IGNITE);
            effectApplier.runAfter(InsideBlockEffectType.FIRE_IGNITE, e -> {
                if (!e.fireImmune()) e.hurt(e.damageSources().lava(), 2.0F);
            });
        } else if (temperature <= CRYOGENIC_KELVIN) {
            effectApplier.apply(InsideBlockEffectType.FREEZE);
        }
        if (!level.isClientSide() && entity instanceof LivingEntity && entity.tickCount % 20 == 0 &&
                gtFluid.getAttributes().contains(FluidAttributes.ACID)) {
            entity.hurt(entity.damageSources().magic(), 2.0F);
        }
    }
}
