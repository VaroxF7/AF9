package com.ashfall.core.client.skin;

import com.ashfall.core.AshfallCore;
import com.ashfall.core.machine.OrbitalLithographyMachine;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.multiblock.util.RelativeDirection;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ExtractBlockOutlineRenderStateEvent;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The wheels of the Orbital Array Mk2 ({@link OrbitalLithographyMachine#BANDS_MK2}): which stations draw them turning, and
 * which blocks of them the chunks leave out meanwhile.
 * <p>
 * A formed and powered Mk2 hides its wheels' plain blocks: the chunk builders see air in their place
 * ({@link #shown}, asked by the mixins of {@code com.ashfall.core.mixin.client}), so the blocks round them draw their faces
 * and get their light as if nothing were there, and the chunks are rebuilt when the set changes. The machine blocks stay
 * (the controller and the hatches). {@link OrbitalTowerRender} draws the wheels. Only the client's picture changes: the
 * world and the physics never see a hidden block.
 */
@EventBusSubscriber(modid = AshfallCore.MOD_ID, value = Dist.CLIENT)
public final class TurningRings {

    /** How often (ticks) the stations are looked for, and how often the blocks of one's wheels are walked. */
    private static final int SCAN_PERIOD = 10, RING_SCAN_TICKS = 60;
    /** How far (blocks) a station is looked for. */
    private static final int SCAN_RADIUS = 256;

    /** Controller position (packed) -> the positions it hides. Client thread only, as the maps below. */
    private static final Map<Long, long[]> TRACKED = new HashMap<>();
    /** The Mk2 controllers that are formed but not powered: the blocks stay, only the wafer floats in the chamber. */
    private static final Set<Long> IDLE = new HashSet<>();
    /** When each Mk2's rings were last walked (client ticks). */
    private static final Map<Long, Integer> RING_SCANS = new HashMap<>();
    /** Every hidden position, replaced as a whole when it changes (the chunk builders read it from their threads). */
    private static volatile LongSet hidden = new LongOpenHashSet();
    private static ClientLevel trackedLevel;
    private static int ticks;

    private TurningRings() {}

    /** What a chunk builder shall see at the position: the block, or air where a wheel turns in its place. */
    public static BlockState shown(BlockState state, int x, int y, int z) {
        LongSet now = hidden;
        return !now.isEmpty() && now.contains(BlockPos.asLong(x, y, z)) ? AIR : state;
    }

    private static final BlockState AIR = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();

    static boolean isTracked(BlockPos controller) {
        return TRACKED.containsKey(controller.asLong());
    }

    /** Whether the controller is formed and has no power yet (not tracked). */
    static boolean isIdle(BlockPos controller) {
        return IDLE.contains(controller.asLong());
    }

    /** The block of the pattern that is {@code right}, {@code up}, {@code back} from the controller. */
    public static BlockPos at(MetaMachine controller, int right, int up, int back) {
        Direction front = controller.getFrontFacing(), upwards = controller.getUpwardsFacing();
        Direction r = RelativeDirection.RIGHT.getRelativeFacing(front, upwards, false);
        Direction u = RelativeDirection.UP.getRelativeFacing(front, upwards, false);
        Direction b = RelativeDirection.BACK.getRelativeFacing(front, upwards, false);
        return controller.getBlockPos().offset(
                r.getStepX() * right + u.getStepX() * up + b.getStepX() * back,
                r.getStepY() * right + u.getStepY() * up + b.getStepY() * back,
                r.getStepZ() * right + u.getStepZ() * up + b.getStepZ() * back);
    }

    //////////////////////////////////////
    // ********* Tracking *************//
    //////////////////////////////////////

    /**
     * A formed Mk2: the blocks of every band, of its spokes and of the big wheel's shield hide. Which blocks turn is the
     * band's ({@link OrbitalLithographyMachine.Band}); the blocks are the pattern's (OrbitalMk2Layout).
     */
    private static void track(ClientLevel level, OrbitalLithographyMachine controller) {
        BlockPos origin = controller.getBlockPos();
        long key = origin.asLong();
        // the rings stay the real blocks (with their connected textures) until the station has power; then they take
        // over and spin up (an already spinning skin stays until the station is not formed any more). The wafer floats
        // in the chamber from the start, though: the controller is listed as idle for it
        if (!controller.isAuxPowered() && !TRACKED.containsKey(key)) {
            IDLE.add(key);
            return;
        }
        IDLE.remove(key);
        // the wheels' blocks are walked (a few thousand cells) every 3 seconds, not at every scan
        Integer lastScan = RING_SCANS.get(key);
        if (lastScan != null && ticks - lastScan < RING_SCAN_TICKS && TRACKED.containsKey(key)) return;
        RING_SCANS.put(key, ticks);
        // the wheels are drawn in place of their blocks only once the whole tower stands
        Boolean built = ringsBuilt(level, controller);
        // a part of it is out of the loaded chunks: leave things as they are
        if (built == null) return;
        if (!built) {
            untrack(key);
            return;
        }
        LongArrayList positions = new LongArrayList();
        var bands = OrbitalLithographyMachine.BANDS_MK2;
        Direction front = controller.getFrontFacing(), upwards = controller.getUpwardsFacing();
        Direction axisRight = RelativeDirection.RIGHT.getRelativeFacing(front, upwards, false);
        Direction axisUp = RelativeDirection.UP.getRelativeFacing(front, upwards, false);
        Direction axisBack = RelativeDirection.BACK.getRelativeFacing(front, upwards, false);
        for (int bandIndex = 0; bandIndex < bands.size(); bandIndex++) {
            OrbitalLithographyMachine.Band band = bands.get(bandIndex);
            List<RingBlocks.Cell> ring = new ArrayList<>();
            boolean shield = band.shieldFrom() >= 0;
            int reach = band.radius() + 1, mid = band.mid();
            int from = shield ? Math.min(band.d0(), band.shieldFrom()) : band.d0();
            int to = shield ? Math.max(band.d0() + band.t() - 1, band.shieldTo()) : band.d0() + band.t() - 1;
            double inner = band.radius() - band.width();
            for (int d = from; d <= to; d++) {
                boolean bandLevel = d >= band.d0() && d < band.d0() + band.t();
                for (int right = -reach; right <= reach; right++) {
                    for (int up = -reach; up <= reach; up++) {
                        double r = Math.sqrt(right * right + up * up);
                        boolean rim = bandLevel && r >= inner && r <= band.radius() + 0.3;
                        boolean spoke = false;
                        if (r >= band.hub() && r < inner) {
                            if (shield) spoke = true;
                            else spoke = d == mid && (Math.abs(right) <= band.strip() || Math.abs(up) <= band.strip());
                        }
                        // only the spokes' own blocks turn, never the casings that stand near them
                        if (spoke && !isSpokeBlock(level.getBlockState(at(controller, right, up, d)))) spoke = false;
                        if (!rim && !spoke) continue;
                        BlockPos pos = at(controller, right, up, d);
                        if (pos.equals(origin)) continue;
                        if (level.getBlockState(pos).isAir()) continue;
                        if (MetaMachine.getMachine(level, pos) != null || level.getBlockEntity(pos) != null) continue;
                        positions.add(pos.asLong());
                        // the wheel's own blocks are drawn turning with their own models
                        ring.add(new RingBlocks.Cell(right, up, d, pos, level.getBlockState(pos)));
                    }
                }
            }
            RingBlocks.update(origin.asLong(), bands.size(), bandIndex, band.d0() + band.t() / 2F, ring, level, origin,
                    axisRight, axisUp, axisBack);
        }
        long[] now = positions.toLongArray();
        Arrays.sort(now);
        long[] before = TRACKED.put(key, now);
        if (before != null && Arrays.equals(before, now)) return;
        publish();
        dirty(before, now);
    }

    private static boolean isSpokeBlock(BlockState state) {
        Identifier id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return SPOKE_BLOCKS.contains(id.toString());
    }

    /** The blocks a wheel's spokes and shield are made of (the pattern's F and H). */
    private static final Set<String> SPOKE_BLOCKS = Set.of("gtceu:tungsten_carbide_frame", "gtceu:atomic_casing");

    /**
     * Whether the tower is standing, by samples: the core column's shell, the four arms of the halo, each wheel's
     * spokes on the four sides and its rim at the four points of the compass. {@code null} when a sample lies in a chunk
     * that is not loaded.
     */
    private static Boolean ringsBuilt(ClientLevel level, OrbitalLithographyMachine controller) {
        List<BlockPos> samples = new ArrayList<>();
        // the core tube's superconducting coils, all the way down (its 5 x 5 shell, to the foot)
        for (int back : new int[] { 26, 60, 85 }) samples.add(at(controller, 2, 0, back));
        for (int[] side : new int[][] { { 1, 0 }, { -1, 0 }, { 0, 1 }, { 0, -1 } }) {
            // the tips of the halo's arms
            samples.add(at(controller, side[0] * 14, side[1] * 14, 2));
            for (OrbitalLithographyMachine.Band band : OrbitalLithographyMachine.BANDS_MK2) {
                int out = Math.round(band.hub()) + 4, mean = band.radius() - band.width() / 2;
                samples.add(at(controller, side[0] * out, side[1] * out, band.mid()));
                samples.add(at(controller, side[0] * mean, side[1] * mean, band.d0()));
            }
        }
        for (BlockPos pos : samples) {
            if (!level.hasChunkAt(pos)) return null;
            if (level.getBlockState(pos).isAir()) return false;
        }
        return true;
    }

    private static void untrack(long controller) {
        IDLE.remove(controller);
        RING_SCANS.remove(controller);
        RingDraw.forget(controller);
        RingBlocks.forget(controller);
        long[] before = TRACKED.remove(controller);
        if (before == null) return;
        publish();
        dirty(before, null);
    }

    private static void publish() {
        LongSet all = new LongOpenHashSet();
        for (long[] positions : TRACKED.values()) {
            for (long position : positions) all.add(position);
        }
        hidden = all;
    }

    /** The chunk sections holding the positions that changed are drawn again. */
    private static void dirty(long[] a, long[] b) {
        int[] box = { Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE,
                Integer.MIN_VALUE };
        for (long[] positions : new long[][] { a == null ? new long[0] : a, b == null ? new long[0] : b }) {
            for (long packed : positions) {
                BlockPos pos = BlockPos.of(packed);
                box[0] = Math.min(box[0], pos.getX());
                box[1] = Math.min(box[1], pos.getY());
                box[2] = Math.min(box[2], pos.getZ());
                box[3] = Math.max(box[3], pos.getX());
                box[4] = Math.max(box[4], pos.getY());
                box[5] = Math.max(box[5], pos.getZ());
            }
        }
        if (box[0] == Integer.MAX_VALUE) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        // a block round them too: its faces and shade depend on the hidden ones
        level.setSectionRangeDirty(SectionPos.blockToSectionCoord(box[0] - 1), SectionPos.blockToSectionCoord(box[1] - 1),
                SectionPos.blockToSectionCoord(box[2] - 1), SectionPos.blockToSectionCoord(box[3] + 1),
                SectionPos.blockToSectionCoord(box[4] + 1), SectionPos.blockToSectionCoord(box[5] + 1));
    }

    private static void clear() {
        IDLE.clear();
        RING_SCANS.clear();
        TRACKED.clear();
        RingDraw.clear();
        RingBlocks.clear();
        hidden = new LongOpenHashSet();
    }

    //////////////////////////////////////
    // ************ Events ************//
    //////////////////////////////////////

    /** Every client tick: looks for formed Mk2 stations round the player and keeps what they hide current. */
    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        RingDraw.carry(mc);
        if (++ticks % SCAN_PERIOD != 0) return;
        ClientLevel level = mc.level;
        if (level != trackedLevel || mc.player == null) {
            clear();
            trackedLevel = level;
        }
        if (level == null || mc.player == null) return;

        Set<Long> seen = new HashSet<>();
        // GT's machines with a renderer are all in this set: no need to walk the chunks' block entities
        for (BlockEntity be : List.copyOf(level.getGloballyRenderedBlockEntities())) {
            if (!(be instanceof OrbitalLithographyMachine station) || be.isRemoved()) continue;
            if (!station.isFormed() || !station.isExtended()) continue;
            if (!be.getBlockPos().closerThan(mc.player.blockPosition(), SCAN_RADIUS)) continue;
            seen.add(be.getBlockPos().asLong());
            track(level, station);
        }
        for (long controller : new ArrayList<>(TRACKED.keySet())) {
            if (!seen.contains(controller)) untrack(controller);
        }
        IDLE.retainAll(seen);
    }

    /** No selection box on a block that is not drawn: it would float in the wheel. */
    @SubscribeEvent
    public static void onHighlight(ExtractBlockOutlineRenderStateEvent event) {
        if (hidden.contains(event.getBlockPos().asLong())) event.setCanceled(true);
    }
}
