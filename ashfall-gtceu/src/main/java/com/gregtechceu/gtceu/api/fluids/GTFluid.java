package com.gregtechceu.gtceu.api.fluids;

import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.chemical.material.properties.PropertyKey;
import com.gregtechceu.gtceu.api.fluids.attribute.FluidAttribute;
import com.gregtechceu.gtceu.api.fluids.attribute.IAttributedFluid;
import com.gregtechceu.gtceu.api.fluids.store.FluidStorage;
import com.gregtechceu.gtceu.api.fluids.store.FluidStorageKeys;
import com.gregtechceu.gtceu.config.ConfigHolder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.IceBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.fluids.BaseFlowingFluid;
import net.neoforged.neoforge.fluids.FluidStack;

import it.unimi.dsi.fastutil.objects.ObjectLinkedOpenHashSet;
import lombok.Getter;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

public class GTFluid extends BaseFlowingFluid implements IAttributedFluid {

    private static final double MAX_FLUID_HEIGHT = 8.0D / 9.0D;

    /**
     * @param material       the material this fluid belongs to
     * @param translationKey the translation key of the fluid's name, with the material's name as the only argument
     * @param temperature    the temperature in Kelvin
     * @param color          the ARGB tint of the fluid's texture
     */
    public record Settings(Material material, String translationKey, MaterialFluidState state, int temperature,
                           int density, int viscosity, int burnTime, int color) {}

    @Getter
    private final Material material;
    private final String translationKey;
    @Getter
    private final Set<FluidAttribute> attributes = new ObjectLinkedOpenHashSet<>();
    @Getter
    private final MaterialFluidState state;
    /** The temperature in Kelvin */
    @Getter
    private final int temperature;
    /** The density, where water is 1000 and anything at or below 0 is lighter than air */
    @Getter
    private final int density;
    /** The viscosity, where water is 1000 */
    @Getter
    private final int viscosity;
    @Getter
    private final int burnTime;
    @Getter
    private final int color;

    private final Map<FluidState, VoxelShape> upsideDownShapes = new ConcurrentHashMap<>();

    public GTFluid(Fluid.Properties properties, @Nullable Supplier<? extends LiquidBlock> block, Settings settings) {
        super(properties, block);
        this.material = settings.material();
        this.translationKey = settings.translationKey();
        this.state = settings.state();
        this.temperature = settings.temperature();
        this.density = settings.density();
        this.viscosity = settings.viscosity();
        this.burnTime = settings.burnTime();
        this.color = settings.color();
    }

    @Override
    public void addAttribute(FluidAttribute attribute) {
        attributes.add(attribute);
    }

    @Override
    public String getDescriptionId() {
        // return the material's name plainly so someone misusing this method won't show "%s"/"%s Gas"/whatever to the
        // player.
        return material.getUnlocalizedName();
    }

    @Override
    public Component getDescription() {
        return Component.translatable(this.translationKey, material.getLocalizedName());
    }

    @Override
    public Component getDescription(FluidStack stack) {
        return this.getDescription();
    }

    @Override
    public int getTickDelay(LevelReader level) {
        // limit flow rate a maximum to 1 tick per step
        // (0 or negative values don't cause issues AFAIK, but they aren't good either.)
        return Math.max(this.viscosity / 200, 1);
    }

    /** Thick fluids (lava is 6000) reach only 2 blocks down a slope and drop off by 2, like lava in the Overworld. */
    private boolean isThick() {
        return this.viscosity >= 3000;
    }

    @Override
    protected int getSlopeFindDistance(LevelReader level) {
        return isThick() ? 2 : super.getSlopeFindDistance(level);
    }

    @Override
    protected int getDropOff(LevelReader level) {
        return isThick() ? 2 : super.getDropOff(level);
    }

    @Override
    public double getFlowScale(Level level) {
        return 0.014D * ((double) FluidConstants.DEFAULT_LIQUID_VISCOSITY / Math.max(this.viscosity, 1));
    }

    @Override
    public boolean isVaporizedOnPlacement(Level level, BlockPos pos, FluidStack stack) {
        if (!ConfigHolder.INSTANCE.gameplay.gasesVaporizeOnPlacement) {
            return false;
        }

        FluidStorage fluidStorage = material.getProperty(PropertyKey.FLUID);
        if (fluidStorage == null) {
            return false;
        }
        // always vaporize plasmas and gases
        Fluid plasma = fluidStorage.get(FluidStorageKeys.PLASMA);
        if (plasma != null) {
            return !plasma.defaultFluidState().createLegacyBlock().isEmpty();
        }
        Fluid gas = fluidStorage.get(FluidStorageKeys.GAS);
        if (gas != null) {
            return !gas.defaultFluidState().createLegacyBlock().isEmpty();
        }

        return false;
    }

    // region up-flowing gas handling
    // all of these should have early return conditions that invoke the superclass's method if the config is disabled or
    // the fluid is "heavier than air".
    // The horizontal spreading (getSpread, getSlopeDistance) of the superclass is used as-is: it asks isWaterHole where
    // the fluid could go next, which looks at the block above for these.

    /**
     * {@return {@code true} if this fluid should flow up instead of down}
     */
    protected boolean shouldFlowUpward() {
        if (!ConfigHolder.INSTANCE.gameplay.lowDensityFluidsFlowUp) {
            return false;
        }
        return this.density <= 0;
    }

    @Override
    protected boolean canBeReplacedWith(FluidState state, BlockGetter level,
                                        BlockPos pos, FluidState other, Direction direction) {
        if (!shouldFlowUpward()) {
            return super.canBeReplacedWith(state, level, pos, other, direction);
        }

        // same implementation was WaterFluid. LavaFluid has a different one, but we don't need to change this rn.
        // super method uses Direction.DOWN here
        return direction == Direction.UP && !other.is(this);
    }

    @Override
    public Vec3 getFlow(BlockGetter level, BlockPos pos, FluidState myState) {
        if (!shouldFlowUpward()) {
            return super.getFlow(level, pos, myState);
        }

        double xMotion = 0.0D;
        double zMotion = 0.0D;

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            cursor.setWithOffset(pos, dir);
            FluidState otherState = level.getFluidState(cursor);
            if (!this.affectsFlow(otherState)) {
                continue;
            }
            float otherFluidHeight = otherState.getOwnHeight();
            double speedMultiplier = 0.0D;

            if (otherFluidHeight == 0.0f) {
                // no fluid here, look at the block the fluid would rise into

                if (!level.getBlockState(cursor).is(BlockTags.BLOCKS_FLUID_FLOW)) {
                    FluidState aboveState = level.getFluidState(cursor.above());
                    if (this.affectsFlow(aboveState)) {
                        otherFluidHeight = aboveState.getOwnHeight();
                        if (otherFluidHeight > 0.0f) {
                            speedMultiplier = myState.getOwnHeight() - (otherFluidHeight - MAX_FLUID_HEIGHT);
                        }
                    }
                }
            } else if (otherFluidHeight > 0.0f) {
                speedMultiplier = myState.getOwnHeight() - otherFluidHeight;
            }

            if (speedMultiplier != 0.0D) {
                xMotion += dir.getStepX() * speedMultiplier;
                zMotion += dir.getStepZ() * speedMultiplier;
            }
        }

        Vec3 flowVector = new Vec3(xMotion, 0.0D, zMotion);
        if (myState.isFalling()) {
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                cursor.setWithOffset(pos, dir);
                if (this.isSolidFace(level, cursor, dir) || this.isSolidFace(level, cursor.below(), dir)) {
                    // make it flow UP instead of DOWN :tr:
                    flowVector = flowVector.normalize().add(0.0D, 6.0D, 0.0D);
                    break;
                }
            }
        }

        return flowVector.normalize();
    }

    @Override
    protected boolean isSolidFace(BlockGetter level, BlockPos neighborPos, Direction side) {
        if (!shouldFlowUpward()) {
            return super.isSolidFace(level, neighborPos, side);
        }

        BlockState neighborBlock = level.getBlockState(neighborPos);
        if (neighborBlock.getFluidState().is(this)) {
            return false;
        } else if (side == Direction.DOWN) {
            return true;
        } else if (neighborBlock.getBlock() instanceof IceBlock) {
            return false;
        } else {
            return neighborBlock.isFaceSturdy(level, neighborPos, side);
        }
    }

    @Override
    protected void spread(ServerLevel level, BlockPos pos, BlockState blockState, FluidState state) {
        // we can safely do this here because the parent method does the same
        if (state.isEmpty()) {
            return;
        }
        if (!shouldFlowUpward()) {
            super.spread(level, pos, blockState, state);
            return;
        }

        BlockPos spreadPos = pos.above();
        BlockState spreadState = level.getBlockState(spreadPos);
        FluidState spreadFluid = spreadState.getFluidState();
        if (this.canMaybePassThrough(level, pos, blockState, Direction.UP, spreadPos, spreadState, spreadFluid)) {
            FluidState newFluid = this.getNewLiquid(level, spreadPos, spreadState);
            if (spreadFluid.canBeReplacedWith(level, spreadPos, newFluid, Direction.UP) &&
                    canHoldSpecificFluid(level, spreadPos, spreadState, newFluid)) {
                this.spreadTo(level, spreadPos, spreadState, Direction.UP, newFluid);
                if (this.sourceNeighborCount(level, pos) >= 3) {
                    this.spreadToSides(level, pos, state, blockState);
                }
                return;
            }
        }

        if (state.isSource() || !this.isWaterHole(level, pos, blockState, spreadPos, spreadState)) {
            this.spreadToSides(level, pos, state, blockState);
        }
    }

    @Override
    protected FluidState getNewLiquid(ServerLevel level, BlockPos pos, BlockState blockState) {
        if (!shouldFlowUpward()) {
            return super.getNewLiquid(level, pos, blockState);
        }

        int highestAdjacentLevel = 0;
        int adjacentSourceCount = 0;

        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos spreadPos = pos.relative(direction);
            BlockState spreadState = level.getBlockState(spreadPos);
            FluidState spreadStateFluid = spreadState.getFluidState();
            if (spreadStateFluid.is(this) &&
                    canPassThroughWall(direction, level, pos, blockState, spreadPos, spreadState)) {
                if (spreadStateFluid.isSource() &&
                        EventHooks.canCreateFluidSource(this, level, spreadPos, spreadState)) {
                    adjacentSourceCount++;
                }

                highestAdjacentLevel = Math.max(highestAdjacentLevel, spreadStateFluid.getAmount());
            }
        }

        if (adjacentSourceCount >= 2) {
            // >=2 adjacent source blocks can create a new source block if canConvertToSource is true for them
            BlockState aboveBlock = level.getBlockState(pos.above());
            FluidState aboveFluid = aboveBlock.getFluidState();
            // noinspection deprecation
            if (aboveBlock.isSolid() || this.isSourceBlockOfThisType(aboveFluid)) {
                return this.getSource();
            }
        }

        BlockPos spreadPos = pos.below();
        BlockState spreadState = level.getBlockState(spreadPos);
        FluidState spreadStateFluid = spreadState.getFluidState();
        if (!spreadStateFluid.isEmpty() && spreadStateFluid.is(this) &&
                canPassThroughWall(Direction.DOWN, level, pos, blockState, spreadPos, spreadState)) {
            return this.getFlowing(8);
        } else {
            int actualLevel = highestAdjacentLevel - this.getDropOff(level);
            return actualLevel <= 0 ? Fluids.EMPTY.defaultFluidState() : this.getFlowing(actualLevel);
        }
    }

    @Override
    protected boolean isWaterHole(BlockGetter level, BlockPos pos, BlockState state,
                                  BlockPos spreadPos, BlockState spreadState) {
        if (!shouldFlowUpward()) {
            return super.isWaterHole(level, pos, state, spreadPos, spreadState);
        }

        // inverted direction. The superclass passes the block below, so that can't be used here.
        spreadPos = pos.above();
        spreadState = level.getBlockState(spreadPos);
        if (!canPassThroughWall(Direction.UP, level, pos, state, spreadPos, spreadState)) {
            return false;
        } else if (spreadState.getFluidState().is(this)) {
            return true;
        } else {
            return canHoldFluid(level, spreadPos, spreadState, this.getFlowing(8));
        }
    }

    protected static boolean hasSameBelow(FluidState fluidState, BlockGetter level, BlockPos pos) {
        return fluidState.is(level.getFluidState(pos.below()).getType());
    }

    @Override
    public float getHeight(FluidState state, BlockGetter level, BlockPos pos) {
        if (!shouldFlowUpward()) {
            return super.getHeight(state, level, pos);
        }
        return hasSameBelow(state, level, pos) ? 1.0f : state.getOwnHeight();
    }

    @Override
    public VoxelShape getShape(FluidState state, BlockGetter level, BlockPos pos) {
        if (!shouldFlowUpward()) {
            return super.getShape(state, level, pos);
        }
        if (state.getAmount() == FluidState.AMOUNT_MAX && hasSameBelow(state, level, pos)) {
            return Shapes.block();
        }
        // we know the fluid should flow up and that it doesn't have the same block below it, so we can safely skip
        // calling FluidState#getHeight here and shortcut to getOwnHeight
        return this.upsideDownShapes.computeIfAbsent(state,
                fluidState -> Shapes.box(0.0D, 1.0D - fluidState.getOwnHeight(), 0.0D, 1.0D, 1.0D, 1.0D));
    }

    // endregion upside down gas handling
}
