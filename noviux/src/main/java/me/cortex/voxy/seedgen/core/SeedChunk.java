package me.cortex.voxy.seedgen.core;

import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongSets;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.ticks.ProtoChunkTicks;

/**
 * A chunk features can write to, over a {@link SeedGround} that stays as it is: a section or height map is only copied when the first block in it changes, and the
 * places that were written are remembered, so what a decoration did can be read off afterwards. Without a ground it is one of the chunks further away, which a
 * decoration may only ask for biomes and structure starts.
 */
public final class SeedChunk extends ProtoChunk {
    private static final Heightmap.Types[] TYPES = Heightmap.Types.values();
    /** the maps the game keeps up to date while features are placed; the other two keep the bare ground */
    private static final Heightmap.Types[] DECORATING = {Heightmap.Types.MOTION_BLOCKING, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Heightmap.Types.OCEAN_FLOOR, Heightmap.Types.WORLD_SURFACE};
    /** and the ones it keeps while the ground is made */
    private static final Heightmap.Types[] CARVING = {Heightmap.Types.OCEAN_FLOOR_WG, Heightmap.Types.WORLD_SURFACE_WG};

    interface FarBiomes {
        Holder<Biome> at(int quartX, int quartY, int quartZ);
    }

    final SeedGround ground;
    private final Map<Structure, StructureStart> starts;
    private final FarBiomes farBiomes;
    private final Heightmap.Types[] live;
    private final Registry<Biome> biomes;
    private final Heightmap[] maps = new Heightmap[TYPES.length];
    private it.unimi.dsi.fastutil.longs.LongArrayList marks;
    private int lowestOpen;
    private int highestSection;
    /** asked for with every block, and three calls away in the game's class */
    private final int minY;
    private final int maxY;

    private SeedChunk(SeedGround ground, ChunkPos pos, SeedSection[] sections, LevelHeightAccessor height, Registry<Biome> biomes, Map<Structure, StructureStart> starts, FarBiomes farBiomes, Heightmap.Types[] live) {
        super(pos, UpgradeData.EMPTY, sections, new ProtoChunkTicks<>(), new ProtoChunkTicks<>(), height, biomes, null);
        this.ground = ground;
        this.starts = starts;
        this.farBiomes = farBiomes;
        this.live = live;
        this.biomes = biomes;
        this.minY = height.getMinBuildHeight();
        this.maxY = height.getMaxBuildHeight();
        this.setStatus(ChunkStatus.CARVERS);
        if (ground != null) {
            for (Heightmap.Types type : TYPES) {
                Heightmap map = new Heightmap(this, type);
                map.setRawData(this, type, ground.heights[type.ordinal()]);
                this.maps[type.ordinal()] = map;
            }
        }
    }

    /** a chunk to decorate, or to put the decorations of several chunks into */
    static SeedChunk over(SeedGround ground, LevelHeightAccessor height, Registry<Biome> biomes) {
        return new SeedChunk(ground, new ChunkPos(ground.chunkX, ground.chunkZ), ground.sections, height, biomes, ground.starts, null, DECORATING);
    }

    /** a chunk whose caves are about to be carved */
    /** the same, with other structure starts (copies the decoration may change) */
    static SeedChunk over(SeedGround ground, LevelHeightAccessor height, Registry<Biome> biomes, Map<Structure, StructureStart> starts) {
        return new SeedChunk(ground, new ChunkPos(ground.chunkX, ground.chunkZ), ground.sections, height, biomes, starts, null, DECORATING);
    }

    static SeedChunk uncarved(SeedGround ground, LevelHeightAccessor height, Registry<Biome> biomes) {
        return new SeedChunk(ground, new ChunkPos(ground.chunkX, ground.chunkZ), ground.sections, height, biomes, ground.starts, null, CARVING);
    }

    /** a new chunk over the same ground, without what was built on it */
    SeedChunk bare() {
        return new SeedChunk(this.ground, this.getPos(), this.ground.sections, this.levelHeightAccessor, this.biomes, this.starts, null, this.live);
    }

    static SeedChunk far(int chunkX, int chunkZ, SeedSection[] empty, LevelHeightAccessor height, Registry<Biome> biomes, Map<Structure, StructureStart> starts, FarBiomes farBiomes) {
        return new SeedChunk(null, new ChunkPos(chunkX, chunkZ), empty, height, biomes, starts, farBiomes, DECORATING);
    }

    /** the places of the section that were written, one bit each, null when none */
    long[] touched(int section) {
        return ((SeedSection) this.sections[section]).touched();
    }

    /** whoever is handed a section may write to it, so it gets a view of its own */
    @Override
    public LevelChunkSection getSection(int index) {
        LevelChunkSection section = this.sections[index];
        if (this.ground != null && section == this.ground.sections[index]) this.sections[index] = section = ((SeedSection) section).view();
        return section;
    }

    @Override
    public LevelChunkSection[] getSections() {
        for (int i = 0; i < this.sections.length; i++) this.getSection(i);
        return this.sections;
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        int y = pos.getY();
        if (y < this.minY || y >= this.maxY) return Blocks.VOID_AIR.defaultBlockState();
        LevelChunkSection section = this.sections[y - this.minY >> 4];
        return section.hasOnlyAir() ? Blocks.AIR.defaultBlockState() : section.getBlockState(pos.getX() & 15, y & 15, pos.getZ() & 15);
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        return this.getBlockState(pos).getFluidState();
    }

    /** the section for reading only */
    SeedSection look(int index) {
        return (SeedSection) this.sections[index];
    }

    @Override
    public BlockState setBlockState(BlockPos pos, BlockState state, boolean isMoving) {
        int y = pos.getY();
        if (y < this.minY || y >= this.maxY) return Blocks.VOID_AIR.defaultBlockState();
        int index = y - this.minY >> 4;
        if (state.is(Blocks.AIR) && this.sections[index].hasOnlyAir()) return state;
        int x = pos.getX() & 15;
        int z = pos.getZ() & 15;
        BlockState before = this.put(index, x, y & 15, z, state);
        if (before != state && this.ground != null) {
            for (Heightmap.Types type : this.live) this.maps[type.ordinal()].update(x, y, z, state);
        }
        return before;
    }

    /** the highest block that is not air, read from the blocks themselves (the finished chunk keeps no height maps) */
    public int getHighestBlock(int x, int z) {
        for (int s = this.sections.length - 1; s >= 0; s--) {
            if (this.sections[s].hasOnlyAir()) continue;
            for (int y = 15; y >= 0; y--) {
                if (!this.sections[s].getBlockState(x, y, z).isAir()) return this.getSectionYFromSectionIndex(s) * 16 + y;
            }
        }
        return this.getMinBuildHeight() - 1;
    }

    /** measures the finished chunk, see {@link #lowestOpen()} and {@link #highestSection()} */
    void finish() {
        int highest = this.sections.length - 1;
        while (highest > 0 && this.sections[highest].hasOnlyAir()) highest--;
        this.highestSection = highest;
        // only columns that were built on can be open deeper than the bare ground was, so only their upper part has to be looked at
        int lowest = this.ground.lowestOpen;
        for (int s = 0; s <= highest; s++) {
            long[] touched = this.touched(s);
            if (touched == null) continue;
            int bottom = this.getSectionYFromSectionIndex(s) << 4;
            for (int column = 0; column < 256; column++) {
                int x = column & 15, z = column >> 4;
                int open = bottom + 15;
                if (open < lowest || !this.openAbove(x, bottom + 16, z)) continue;
                while (open >= bottom && !this.sections[s].getBlockState(x, open & 15, z).blocksMotion()) open--;
                if (open < bottom) open = this.below(x, bottom - 1, z);
                lowest = Math.min(lowest, open);
            }
        }
        this.lowestOpen = lowest;
    }

    private boolean openAbove(int x, int y, int z) {
        for (int top = (this.getSectionYFromSectionIndex(this.highestSection) << 4) + 15; y <= top; y++) {
            if (this.sections[this.getSectionIndex(y)].getBlockState(x, y & 15, z).blocksMotion()) return false;
        }
        return true;
    }

    private int below(int x, int y, int z) {
        while (y > this.getMinBuildHeight() && !this.sections[this.getSectionIndex(y)].getBlockState(x, y & 15, z).blocksMotion()) y--;
        return y;
    }

    /** the lowest solid block seen from straight above, of the finished chunk */
    int lowestOpen() {
        return this.lowestOpen;
    }

    /** the highest section that is not empty, of the finished chunk */
    int highestSection() {
        return this.highestSection;
    }

    /** writes a block without keeping the height maps */
    BlockState put(int index, int x, int y, int z, BlockState state) {
        return this.getSection(index).setBlockState(x, y, z, state, false);
    }

    @Override
    public void markPosForPostprocessing(BlockPos pos) {
        if (this.isOutsideBuildHeight(pos)) return;
        if (this.marks == null) this.marks = new it.unimi.dsi.fastutil.longs.LongArrayList();
        this.marks.add(pos.asLong());
    }

    /** the blocks the game would fit to their neighbours when the chunk is first ticked (fences, panes, stairs of structures), null when none */
    it.unimi.dsi.fastutil.longs.LongArrayList marks() {
        return this.marks;
    }

    @Override
    public int getHeight(Heightmap.Types type, int x, int z) {
        Heightmap map = this.maps[type.ordinal()];
        return map == null ? this.getMinBuildHeight() - 1 : map.getHighestTaken(x & 15, z & 15);
    }

    @Override
    public Heightmap getOrCreateHeightmapUnprimed(Heightmap.Types type) {
        Heightmap map = this.maps[type.ordinal()];
        if (map == null) this.maps[type.ordinal()] = map = new Heightmap(this, type);
        return map;
    }

    @Override public boolean hasPrimedHeightmap(Heightmap.Types type) { return this.maps[type.ordinal()] != null; }

    @Override
    public Collection<Map.Entry<Heightmap.Types, Heightmap>> getHeightmaps() {
        EnumMap<Heightmap.Types, Heightmap> all = new EnumMap<>(Heightmap.Types.class);
        for (Heightmap.Types type : TYPES) {
            if (this.maps[type.ordinal()] != null) all.put(type, this.maps[type.ordinal()]);
        }
        return Collections.unmodifiableSet(all.entrySet());
    }

    @Override
    public Holder<Biome> getNoiseBiome(int quartX, int quartY, int quartZ) {
        return this.ground != null ? this.ground.biomes[(quartZ & 3) << 2 | quartX & 3] : this.farBiomes.at(quartX, quartY, quartZ);
    }

    @Override public StructureStart getStartForStructure(Structure structure) { return this.starts.get(structure); }
    @Override public Map<Structure, StructureStart> getAllStarts() { return this.starts; }
    @Override public void setStartForStructure(Structure structure, StructureStart start) {}
    @Override public Map<Structure, LongSet> getAllReferences() { return this.ground == null ? Map.of() : this.ground.references; }
    @Override public boolean hasAnyStructureReferences() { return this.ground != null && !this.ground.references.isEmpty(); }
    @Override public void addReferenceForStructure(Structure structure, long reference) {}

    @Override
    public LongSet getReferencesForStructure(Structure structure) {
        LongSet found = this.ground == null ? null : this.ground.references.get(structure);
        return found == null ? LongSets.EMPTY_SET : found;
    }

    Set<Structure> structures() {
        return this.starts.keySet();
    }
}
