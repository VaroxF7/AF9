package me.cortex.voxy.seedgen.core;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.Holder;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.util.ZeroBitStorage;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.material.FluidState;

/**
 * A chunk section of far terrain: a view of blocks other chunks may share, which copies them when the first one changes and remembers which places were written. It has
 * to be the section itself that does this and not the chunk, because ores and other features write into the section directly.
 *
 * <p>The game counts the blocks of a section whenever one is made from existing blocks, to know which sections to tick; nothing ticks here, so the only question left
 * is whether the section holds anything at all.
 */
final class SeedSection extends LevelChunkSection {
    private PalettedContainer<BlockState> blocks;
    private boolean filled;
    /** one bit per block that was written, null while the blocks are still the shared ones */
    private long[] touched;

    SeedSection(PalettedContainer<BlockState> states, PalettedContainerRO<Holder<Biome>> biomes, boolean filled) {
        super(states, biomes);
        this.blocks = states;
        this.filled = filled;
    }

    /** another view of the same blocks */
    SeedSection view() {
        return new SeedSection(this.blocks, this.getBiomes(), this.filled);
    }

    /** An independent copy. The container's own {@code copy()} is only good for reading: the palette of the copy still grows the container it came from. */
    private static PalettedContainer<BlockState> writable(PalettedContainer<BlockState> blocks) {
        var palette = blocks.data.palette();
        if (blocks.data.storage() instanceof ZeroBitStorage) return of(List.of(palette.valueFor(0)), new SimpleBitStorage(SMALLEST_BITS, 4096)); // about to hold a second kind
        List<BlockState> values = new ArrayList<>(palette.getSize());
        if (!(palette instanceof net.minecraft.world.level.chunk.GlobalPalette)) {
            for (int i = 0; i < palette.getSize(); i++) values.add(palette.valueFor(i));
        }
        return new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY, PalettedContainer.Strategy.SECTION_STATES, blocks.data.configuration(),
                blocks.data.storage().copy(), values);
    }

    /** the smallest container the game makes for more than one kind of block */
    static final int SMALLEST_BITS = 4;

    /** @param storage per block its place in {@code values} */
    static PalettedContainer<BlockState> of(List<BlockState> values, SimpleBitStorage storage) {
        return new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY, PalettedContainer.Strategy.SECTION_STATES,
                PalettedContainer.Strategy.SECTION_STATES.getConfiguration(Block.BLOCK_STATE_REGISTRY, storage.getBits()), storage, values);
    }

    long[] touched() {
        return this.touched;
    }

    /** runs inside the constructor of the game's class: there is nothing to count */
    @Override public void recalcBlockCounts() {}
    @Override public PalettedContainer<BlockState> getStates() { return this.blocks; }
    @Override public BlockState getBlockState(int x, int y, int z) { return this.blocks.get(x, y, z); }
    @Override public FluidState getFluidState(int x, int y, int z) { return this.blocks.get(x, y, z).getFluidState(); }
    @Override public boolean maybeHas(Predicate<BlockState> predicate) { return this.blocks.maybeHas(predicate); }
    @Override public boolean hasOnlyAir() { return !this.filled; }

    // one thread writes a section, and shared blocks are only read: the lock around the container would only make threads wait that do not disturb each other
    @Override public void acquire() {}
    @Override public void release() {}

    @Override
    public BlockState setBlockState(int x, int y, int z, BlockState state) {
        return this.setBlockState(x, y, z, state, false);
    }

    @Override
    public BlockState setBlockState(int x, int y, int z, BlockState state, boolean useLocks) {
        if (this.touched == null) {
            this.touched = new long[64];
            this.blocks = writable(this.blocks);
        }
        int at = y << 8 | z << 4 | x;
        this.touched[at >> 6] |= 1L << at;
        if (!state.isAir()) this.filled = true;
        return this.blocks.getAndSetUnchecked(x, y, z, state);
    }

    @Override public boolean isRandomlyTicking() { return false; }
    @Override public boolean isRandomlyTickingBlocks() { return false; }
    @Override public boolean isRandomlyTickingFluids() { return false; }
}
