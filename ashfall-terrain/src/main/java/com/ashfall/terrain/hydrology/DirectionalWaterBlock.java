package com.ashfall.terrain.hydrology;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Clean-room lightweight flowing stream & waterfall block for Ashfall Terrain hydrology.
 *
 * <p>Key design invariants:
 * <ul>
 *   <li>Carries an 8-way compass {@link #FLOW_DIR} ({@code 0..7}: N, NE, E, SE, S, SW, W, NW),
 *       {@link #CASCADE} waterfall/rapids flag, and {@link #DEPTH} ({@code 1..8}).</li>
 *   <li>ZERO tick-storm vanilla water updates: never schedules fluid spread ticks in {@link #updateShape}
 *       and never randomly ticks on the server.</li>
 *   <li>Provides authentic downhill entity pushing and client-side foam/splash/mist particles.</li>
 * </ul>
 */
public class DirectionalWaterBlock extends Block {

    /** 8-way flow direction: 0=N, 1=NE, 2=E, 3=SE, 4=S, 5=SW, 6=W, 7=NW. */
    public static final IntegerProperty FLOW_DIR = IntegerProperty.create("flow_dir", 0, 7);
    /** True on waterfalls, cascades, and steep rapids. */
    public static final BooleanProperty CASCADE = BooleanProperty.create("cascade");
    /** Visual water column depth (1..8 eighths). */
    public static final IntegerProperty DEPTH = IntegerProperty.create("depth", 1, 8);

    private static final double STREAM_PUSH = 0.042;
    private static final double CASCADE_PUSH = 0.085;
    private static final double CASCADE_DOWN_PULL = -0.06;

    public DirectionalWaterBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(FLOW_DIR, 0)
                .setValue(CASCADE, false)
                .setValue(DEPTH, 8));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FLOW_DIR, CASCADE, DEPTH);
    }

    @Override
    protected boolean isRandomlyTicking(BlockState state) {
        return false;
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        // Exposes water fluid state for native swimming, buoyancy, underwater fog, and fluid rendering
        // without scheduling any fluid spread ticks.
        return Fluids.WATER.getSource();
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    protected BlockState updateShape(
            BlockState state,
            LevelReader level,
            ScheduledTickAccess scheduledTickAccess,
            BlockPos pos,
            Direction direction,
            BlockPos neighborPos,
            BlockState neighborState,
            RandomSource random) {
        // Deliberately do NOT call scheduledTickAccess.scheduleTick(pos, Fluids.WATER, ...)
        // to completely eliminate vanilla water tick storms across 512-chunk worlds.
        return state;
    }

    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effectApplier, boolean isPrecise) {
        int dir = state.getValue(FLOW_DIR);
        boolean isCascade = state.getValue(CASCADE);
        double speed = isCascade ? CASCADE_PUSH : STREAM_PUSH;
        double vx = WatershedGraph.UNIT_DX[dir] * speed;
        double vz = WatershedGraph.UNIT_DZ[dir] * speed;
        double vy = isCascade ? CASCADE_DOWN_PULL : 0.0;
        Vec3 delta = entity.getDeltaMovement();
        entity.setDeltaMovement(delta.x + vx, delta.y + vy, delta.z + vz);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        boolean isCascade = state.getValue(CASCADE);
        int dir = state.getValue(FLOW_DIR);
        double fx = WatershedGraph.UNIT_DX[dir] * 0.12;
        double fz = WatershedGraph.UNIT_DZ[dir] * 0.12;

        if (isCascade) {
            // Waterfall mist & heavy whitewater foam
            for (int i = 0; i < 2; i++) {
                double px = pos.getX() + random.nextDouble();
                double py = pos.getY() + 0.1 + random.nextDouble() * 0.8;
                double pz = pos.getZ() + random.nextDouble();
                level.addParticle(ParticleTypes.SPLASH, px, py, pz, fx, 0.08, fz);
            }
            if (random.nextInt(3) == 0) {
                level.addParticle(ParticleTypes.CLOUD,
                        pos.getX() + 0.5 + (random.nextDouble() - 0.5) * 0.8,
                        pos.getY() + 0.25,
                        pos.getZ() + 0.5 + (random.nextDouble() - 0.5) * 0.8,
                        fx * 0.3, 0.03, fz * 0.3);
            }
        } else if (random.nextInt(5) == 0) {
            // Subtle stream surface foam & bubbles
            double px = pos.getX() + random.nextDouble();
            double py = pos.getY() + 0.88;
            double pz = pos.getZ() + random.nextDouble();
            level.addParticle(ParticleTypes.BUBBLE, px, py, pz, fx, 0.02, fz);
            if (random.nextInt(2) == 0) {
                level.addParticle(ParticleTypes.SPLASH, px, py, pz, fx * 0.7, 0.04, fz * 0.7);
            }
        }
    }
}
