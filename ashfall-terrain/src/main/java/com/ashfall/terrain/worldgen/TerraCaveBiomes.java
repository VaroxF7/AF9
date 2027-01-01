package com.ashfall.terrain.worldgen;

import com.ashfall.terrain.util.GameStructures;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.entity.BrushableBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import com.ashfall.terrain.TerraBlocks;
import com.ashfall.terrain.TerraIceCaveBlocks;
import com.ashfall.terrain.TerraRibbenBlocks;
import com.ashfall.terrain.TerraRockCaveBlocks;
import com.ashfall.terrain.TerraRocks;
import com.ashfall.terrain.TerraSulfurBlocks;
import com.ashfall.terrain.block.SandLayerBlock;
import com.ashfall.terrain.config.TerraConfig;
import com.ashfall.terrain.util.NoiseGenerator;

/**
 * The look of Terra's own cave biomes (placed by {@link TerraBiomeSource#caveBiomeAt}): every rock face of a cave inside one of them is
 * dressed a few blocks deep, by the face's direction (floor, wall, ceiling), and each biome gets its own decorations. Modelled on real caves:
 * <ul>
 * <li><b>Ice Caves</b> (ice caves in rock such as the Eisriesenwelt, and glacier caves): dark frost-shattered rock with big bodies of pale and
 * blue ice in it, ash layers in the ice, floors of rime, gravel and clear frozen pools. What grows there is set by {@link TerraIceDressing}; the big
 * glacier caves are {@link TerraIceCaverns}.</li>
 * <li><b>Sand Caves</b> (sandstone caves and slot canyons like Antelope Canyon): wavy, cross-bedded bands of sandstone (red sandstone and
 * terracotta under the Highland Savanna), sand drifts on the floors smoothed with Terra's sand layers, honeycomb weathering pockets (tafoni), fossil bones
 * in the walls and now and then suspicious sand to brush. No stalactites: sandstone caves have none.</li>
 * <li><b>Volcanic Caves</b> (lava tubes, Fingal's Cave): basalt with columnar streaks, glassy smooth basalt linings, blackstone zones, thin tuff
 * ash beds, glowing magma spots, Fingal's Cave basalt column clusters on the floors and lava pools sunk into the floor where rock holds them on
 * every side and below. Basalt walls grow lavacicles in the formation pass; the lava tubes are carved by {@link TerraLavaTubes}.</li>
 * <li><b>Sulfur Caves</b> (the caves of Minecraft 26.2, Cueva de Villa Luz, Kawah Ijen): thick, tilted beds of sulfur and cinnabar in the natural rock, crusts of sulfur
 * on the floors, small pools that give off gas, crystals and blue flames. The beds and the big terrace caverns are in {@link TerraSulfurCaverns}.</li>
 * </ul>
 * The Ribben caves under the Acidic Plain have their looks from {@link TerraRibbenDressing}, their liquid and halls from {@link TerraRibbenCaverns}.
 * Every other cave is dressed by {@link TerraRockCaves}, and so are the vibrant caverns, wetter ({@link TerraVibrantCaverns}); the lush, dripstone and deep dark caves of the game keep
 * their own looks.
 * Runs after the rock layers and before the formations and the cave slabs, which then work on the new materials. The materials are pure functions
 * of the position, and a chunk only changes its own blocks: it looks at the cave air up to {@link #MARGIN} blocks into its neighbours, so a face
 * on the chunk border gets the same dressing whichever chunk was generated first. Written for Terra, no code of another mod.
 */
public final class TerraCaveBiomes {

    private TerraCaveBiomes() {}

    /** the kinds of cave a cave air block belongs to */
    static final int NONE = 0, ICE = 1, SAND = 2, RED_SAND = 3, VOLCANIC = 4, ROCK = 5, VIBRANT = 6, SULFUR = 7, RIBBEN = 8;
    /** the deepest dressing behind a face, so the neighbours' cave air this far out can reach into a chunk */
    static final int MARGIN = 3;
    /** How far (blocks) the kind lookup is pushed around at the edge of a cave biome, see {@code Pass.blendedKind}; must stay under a chunk minus {@link #MARGIN}. */
    static final float BLEND = 7f;
    private static final int FLOOR = 0, WALL = 1, CEILING = 2;

    /** Which of Terra's cave biomes holds a block, and which 16 block sections can hold one at all. */
    interface Kinds {
        int at(int x, int y, int z);

        default boolean sectionMayHold(int sectionY) {
            return true;
        }

        /** False when the kinds near a height need no blending at their edges. */
        default boolean mixedNear(int y) {
            return true;
        }
    }

    private static final BlockState CAVE_AIR = Blocks.CAVE_AIR.defaultBlockState();
    private static final BlockState SAND_BLOCK = Blocks.SAND.defaultBlockState();
    private static final BlockState RED_SAND_BLOCK = Blocks.RED_SAND.defaultBlockState();
    private static final BlockState SANDSTONE = Blocks.SANDSTONE.defaultBlockState();
    private static final BlockState SMOOTH_SANDSTONE = Blocks.SMOOTH_SANDSTONE.defaultBlockState();
    private static final BlockState RED_SANDSTONE = Blocks.RED_SANDSTONE.defaultBlockState();
    private static final BlockState SMOOTH_RED_SANDSTONE = Blocks.SMOOTH_RED_SANDSTONE.defaultBlockState();
    private static final BlockState BASALT = Blocks.BASALT.defaultBlockState();
    private static final BlockState SMOOTH_BASALT = Blocks.SMOOTH_BASALT.defaultBlockState();
    private static final BlockState BLACKSTONE = Blocks.BLACKSTONE.defaultBlockState();
    private static final BlockState TUFF = Blocks.TUFF.defaultBlockState();
    private static final BlockState CALCITE = Blocks.CALCITE.defaultBlockState();
    private static final BlockState MAGMA = Blocks.MAGMA_BLOCK.defaultBlockState();
    private static final BlockState OBSIDIAN = Blocks.OBSIDIAN.defaultBlockState();
    private static final BlockState LAVA = Blocks.LAVA.defaultBlockState();

    /** Sandstone strata, one entry per band (repeats weight them); bands are 2 to 3 blocks thick and wander with the cross-bedding. */
    private static final BlockState[] YELLOW_BANDS = {SANDSTONE, SANDSTONE, SMOOTH_SANDSTONE, SANDSTONE, SANDSTONE, SMOOTH_SANDSTONE, SANDSTONE,
            SMOOTH_SANDSTONE, SANDSTONE, RED_SANDSTONE, SANDSTONE, SMOOTH_RED_SANDSTONE};
    private static final BlockState[] RED_BANDS = {RED_SANDSTONE, RED_SANDSTONE, SMOOTH_RED_SANDSTONE, Blocks.TERRACOTTA.defaultBlockState(),
            RED_SANDSTONE, Blocks.DYED_TERRACOTTA.orange().defaultBlockState(), SMOOTH_RED_SANDSTONE, Blocks.DYED_TERRACOTTA.red().defaultBlockState(), RED_SANDSTONE,
            Blocks.DYED_TERRACOTTA.yellow().defaultBlockState(), Blocks.TERRACOTTA.defaultBlockState(), Blocks.DYED_TERRACOTTA.brown().defaultBlockState(),
            Blocks.DYED_TERRACOTTA.orange().defaultBlockState(), Blocks.DYED_TERRACOTTA.white().defaultBlockState()};

    private static final Direction[] DIRECTIONS = Direction.values();

    // ------------------------------------------------------------------ entry point

    public static void populateChunk(WorldGenLevel level, ChunkPos chunkPos, TerraBiomeSource source, StructureManager structures, RandomSource rand) {
        Holder<Biome> ice = source.iceCaves().orElse(null);
        Holder<Biome> sand = source.sandCaves().orElse(null);
        Holder<Biome> volcanic = source.volcanicCaves().orElse(null), sulfur = source.sulfurCaves().orElse(null);
        TerraRockCaves rock = TerraConfig.dressRockCaves ? new TerraRockCaves(source, chunkPos.getMinBlockX(), chunkPos.getMinBlockZ()) : null;
        if (rock == null && ice == null && sand == null && volcanic == null && sulfur == null && source.ribbenCaves().isEmpty()) return;
        if (!(level instanceof WorldGenRegion region)) return;
        RegionKinds kinds = new RegionKinds(region, chunkPos, source, ice, sand, volcanic, rock);
        if (!kinds.mixed && rock == null) return;
        new Pass(level, chunkPos.getMinBlockX(), chunkPos.getMinBlockZ(), kinds, source.getTerrainNoise(), source.seedValue(), structures, rand, rock).run();
    }

    /** The kinds of the chunk's caves for the passes after this one, or null when the ordinary caves are not dressed. */
    static Kinds kindsOf(WorldGenLevel level, ChunkPos chunkPos, TerraBiomeSource source, TerraRockCaves rock) {
        if (!(level instanceof WorldGenRegion region)) return null;
        return new RegionKinds(region, chunkPos, source, source.iceCaves().orElse(null), source.sandCaves().orElse(null), source.volcanicCaves().orElse(null), rock);
    }

    /** The cave kinds read from the biome containers of the chunk and its eight neighbours (what F3 shows), with the sand palette per column. */
    private static final class RegionKinds implements Kinds {
        private final ChunkAccess[] chunks = new ChunkAccess[9];
        private final int centerX, centerZ;
        private final TerraBiomeSource source;
        private final Holder<Biome> ice, sand, volcanic, vibrant, sulfur, ribben;
        private final TerraRockCaves rock;
        private Holder<Biome> last;
        private boolean lastOrdinary;
        private final boolean[] sections;
        private final int minSection;
        private final byte[] red = new byte[(16 + 2 * MARGIN) * (16 + 2 * MARGIN)];
        /** one of the ice, sand, volcanic, sulfur and Ribben caves is near */
        final boolean mixed;

        /** @param rock null when the ordinary caves are left as they are */
        RegionKinds(WorldGenRegion region, ChunkPos center, TerraBiomeSource source, Holder<Biome> ice, Holder<Biome> sand, Holder<Biome> volcanic, TerraRockCaves rock) {
            this.centerX = center.x();
            this.centerZ = center.z();
            this.source = source;
            this.ice = ice;
            this.sand = sand;
            this.volcanic = volcanic;
            this.vibrant = source.vibrantCaverns().orElse(null);
            this.ribben = source.ribbenCaves().orElse(null);
            Holder<Biome> sulfur = this.sulfur = source.sulfurCaves().orElse(null);
            this.rock = rock;
            ChunkAccess c = region.getChunk(center.x(), center.z());
            this.minSection = c.getMinSectionY();
            this.sections = new boolean[c.getSectionsCount()];
            boolean found = false;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (!region.hasChunk(center.x() + dx, center.z() + dz)) continue;
                    ChunkAccess chunk = region.getChunk(center.x() + dx, center.z() + dz);
                    this.chunks[(dx + 1) * 3 + dz + 1] = chunk;
                    LevelChunkSection[] list = chunk.getSections();
                    for (int i = 0; i < list.length && i < this.sections.length; i++) {
                        if (list[i].getBiomes().maybeHas(h -> h == ice || h == sand || h == volcanic || h == sulfur || h == this.ribben)) {
                            this.sections[i] = true;
                            found = true;
                        }
                    }
                }
            }
            this.mixed = found;
        }

        @Override
        public boolean mixedNear(int y) {
            return this.mixed && (climateCave((y - 8) >> 4) || climateCave((y + 8) >> 4));
        }

        /** True when the 16 blocks high section holds one of the ice, sand, volcanic, sulfur and Ribben caves. */
        private boolean climateCave(int sectionY) {
            int i = sectionY - this.minSection;
            return i >= 0 && i < this.sections.length && this.sections[i];
        }

        @Override
        public boolean sectionMayHold(int sectionY) {
            return this.rock != null || climateCave(sectionY);
        }

        @Override
        public int at(int x, int y, int z) {
            int dx = (x >> 4) - this.centerX;
            int dz = (z >> 4) - this.centerZ;
            if (dx < -1 || dx > 1 || dz < -1 || dz > 1) return NONE;
            ChunkAccess chunk = this.chunks[(dx + 1) * 3 + dz + 1];
            if (chunk == null) return NONE;
            Holder<Biome> h = this.source.cellBiomeAt(x, y, z);
            if (h == this.ice) return ICE;
            if (h == this.volcanic) return VOLCANIC;
            if (h == this.ribben) return h == null ? NONE : RIBBEN;
            if (h == this.sulfur) return SULFUR;
            if (h == this.sand) return redAt(x, z) ? RED_SAND : SAND;
            if (this.rock == null || !ordinary(h)) return NONE;
            return h == this.vibrant ? VIBRANT : y <= this.rock.limit(x, z) ? ROCK : NONE;
        }

        private boolean ordinary(Holder<Biome> h) {
            if (h != this.last) {
                this.last = h;
                this.lastOrdinary = !this.source.hasOwnCaveLook(h);
            }
            return this.lastOrdinary;
        }

        private boolean redAt(int x, int z) {
            int lx = x - (this.centerX << 4) + MARGIN;
            int lz = z - (this.centerZ << 4) + MARGIN;
            if (lx < 0 || lz < 0 || lx >= 16 + 2 * MARGIN || lz >= 16 + 2 * MARGIN) return this.source.redSandCavesAt(x, z);
            int i = lx * (16 + 2 * MARGIN) + lz;
            if (this.red[i] == 0) this.red[i] = (byte) (this.source.redSandCavesAt(x, z) ? 2 : 1);
            return this.red[i] == 2;
        }
    }

    // ------------------------------------------------------------------ the pass

    /** A face cell this chunk dressed: the rock block, the cave air block in front of it and the kind. */
    private record Face(int x, int y, int z, int ax, int ay, int az, int kind, int face) {}

    static final class Pass {
        private final WorldGenLevel level;
        private final int minX, minZ;
        private final Kinds kinds;
        private final NoiseGenerator n;
        private final int seed;
        private final StructureManager structures;
        private final RandomSource rand;
        private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        private final List<Face> faces = new ArrayList<>();
        private final Predicate<BlockState> caveSpace = TerraSections.remembering(TerraCaveBiomes::isCaveSpace);
        private final Predicate<BlockState> natural = TerraSections.remembering(TerraCaveBiomes::isRock), dressing = TerraSections.remembering(TerraCaveBiomes::isDressing);
        /** the chunks near the pass, for its reads */
        private final TerraSections space;
        private final TerraRockCaves rock;

        Pass(WorldGenLevel level, int minX, int minZ, Kinds kinds, NoiseGenerator n, long seed, StructureManager structures, RandomSource rand) {
            this(level, minX, minZ, kinds, n, seed, structures, rand, null);
        }

        /** @param rock the look of the ordinary caves, null when there are none among the kinds */
        Pass(WorldGenLevel level, int minX, int minZ, Kinds kinds, NoiseGenerator n, long seed, StructureManager structures, RandomSource rand, TerraRockCaves rock) {
            this.rock = rock;
            this.level = level;
            this.minX = minX;
            this.minZ = minZ;
            this.kinds = kinds;
            this.n = n;
            this.seed = (int) (seed ^ (seed >>> 32));
            this.structures = structures;
            this.rand = rand;
            this.space = new TerraSections(level, this.caveSpace);
        }

        BlockState get(int x, int y, int z) {
            return this.space.get(this.pos.set(x, y, z));
        }

        void set(int x, int y, int z, BlockState state) {
            this.level.setBlock(this.pos.set(x, y, z), state, 2);
        }

        boolean inChunk(int x, int z) {
            return x >= this.minX && x < this.minX + 16 && z >= this.minZ && z < this.minZ + 16;
        }

        void run() {
            dress();
            decorate();
        }

        /** The dressing of every face (no decorations): what the chunk-order test compares. */
        void dress() {
            int bottom = this.level.getMinY() + TerraCaveField.FLOOR_MARGIN - 1;
            int highest = 50 + MARGIN; // the ice, sand, volcanic and sulfur caves end at y=50 (the ice caverns bring their own skin); vibrant caverns and ordinary caves do not
            int top = Math.min(this.rock == null ? highest : Math.max(highest, this.rock.highest()), this.level.getMaxY());
            for (int y = top; y >= bottom; y--) {
                if (!this.kinds.sectionMayHold(y >> 4) && !this.kinds.sectionMayHold((y - 8) >> 4) && !this.kinds.sectionMayHold((y + 8) >> 4)) {
                    continue;
                }
                boolean mixed = this.kinds.mixedNear(y);
                for (int x = this.minX - MARGIN; x < this.minX + 16 + MARGIN; x++) {
                    LevelChunkSection section = null;
                    for (int z = this.minZ - MARGIN; z < this.minZ + 16 + MARGIN; z++) {
                        if (z == this.minZ - MARGIN || (z & 15) == 0) {
                            if (!this.space.mayHold(x, y, z)) {
                                z |= 15; // the rest of this chunk's row lies in the same full section
                                continue;
                            }
                            section = this.space.section(x, y, z);
                        }
                        if (!this.caveSpace.test(section == null ? get(x, y, z) : section.getBlockState(x & 15, y & 15, z & 15))) continue;
                        if (y > highest && y > this.rock.limit(x, z) || !besideRock(x, y, z)) continue;
                        int kind = mixed ? blendedKind(x, y, z) : this.kinds.at(x, y, z);
                        if (kind != NONE && (y <= highest || kind == ROCK || kind == VIBRANT)) dressAround(x, y, z, kind);
                    }
                }
            }
        }

        /** True when a neighbour is a block that {@link #dressAround} starts at: most of the cells of a big cave have none. */
        private boolean besideRock(int x, int y, int z) {
            for (Direction d : DIRECTIONS) {
                int nx = x + d.getStepX(), nz = z + d.getStepZ();
                BlockState s = get(nx, y + d.getStepY(), nz);
                if (this.natural.test(s) || !inChunk(nx, nz) && this.dressing.test(s)) return true;
            }
            return false;
        }

        /**
         * The cave kind that dresses a cave block. Next to the edge of another cave biome the lookup position is pushed around by a smooth
         * noise (up to {@link #BLEND} blocks), so the rock changes from one kind to the other over a band of patches and tongues instead of at a
         * straight plane. A pure function of the position and the biome containers, so it does not depend on the chunk order.
         */
        int blendedKind(int x, int y, int z) {
            int kind = this.kinds.at(x, y, z);
            float jx = n3(x / 9.0f, y / 9.0f, z / 9.0f, 101) * BLEND;
            float jy = n3(x / 9.0f, y / 9.0f, z / 9.0f, 103) * BLEND * 0.6f;
            float jz = n3(x / 9.0f, y / 9.0f, z / 9.0f, 107) * BLEND;
            int moved = this.kinds.at(x + Math.round(jx), y + Math.round(jy), z + Math.round(jz));
            if (moved == kind) return kind;
            // the two kinds meet here: a second, finer noise picks which one dresses this block, so the mix is patchy and gradual
            float pick = n3(x / 3.5f, y / 3.5f, z / 3.5f, 109);
            return pick > 0f ? moved : kind;
        }

        /** Dresses the rock around one cave air block: each of the six faces, a few blocks deep. */
        private void dressAround(int x, int y, int z, int kind) {
            for (Direction d : DIRECTIONS) {
                int face = d == Direction.DOWN ? FLOOR : d == Direction.UP ? CEILING : WALL;
                int depth = depth(kind, face, x, y, z);
                for (int k = 1; k <= depth; k++) {
                    int tx = x + d.getStepX() * k;
                    int ty = y + d.getStepY() * k;
                    int tz = z + d.getStepZ() * k;
                    BlockState t = get(tx, ty, tz);
                    boolean mine = inChunk(tx, tz);
                    // a neighbour's block that its own pass dressed already counts as rock, so the result does not depend on which chunk came first
                    if (!(this.natural.test(t) || (!mine && this.dressing.test(t)))) break;
                    if (!mine) continue;
                    boolean plain = kind == ROCK || kind == VIBRANT;
                    if (plain && k == 1 && face == FLOOR) this.faces.add(new Face(tx, ty, tz, x, y, z, kind, face));
                    BlockState m = plain ? this.rock.material(kind == VIBRANT, face == FLOOR, face == WALL, k, tx, ty, tz, t) : material(kind, face, k, tx, ty, tz);
                    if (m == null) break; // this face stays bare rock
                    if (plain) {
                        if (TerraRockCaves.falls(m) && !holdsSand(tx, ty - 1, tz)) break;
                        set(tx, ty, tz, m);
                        continue;
                    }
                    if (isFalling(m) && !holdsSand(tx, ty - 1, tz)) m = band(tx, ty, tz, kind == RED_SAND);
                    set(tx, ty, tz, m);
                    if (k == 1) this.faces.add(new Face(tx, ty, tz, x, y, z, kind, face));
                }
            }
        }

        /** True when the block below a sand block will carry it: rock, a dressing, or the next cell of the same floor (dressed right after). */
        private boolean holdsSand(int x, int y, int z) {
            return TerraRockCaves.carries(get(x, y, z));
        }

        int depth(int kind, int face, int x, int y, int z) {
            int h = hash(x, y, z) >>> 8;
            switch (kind) {
                case ICE:
                    return face == FLOOR ? 2 : 1 + (h & 1);
                case VOLCANIC, SULFUR:
                    return face == WALL ? 2 + (h & 1) : 2;
                case ROCK, VIBRANT, RIBBEN:
                    return 2;
                default: // sand: drifts up to three deep on the floors, the sandstone bands two or three blocks into the walls
                    return face == FLOOR ? 3 : face == WALL ? 2 + (h & 1) : 2;
            }
        }

        private float n3(float x, float y, float z, float salt) {
            return this.n.noise3(x + salt * 131.7f, y - salt * 17.3f, z + salt * 71.1f);
        }

        private float n2(float x, float z, float salt) {
            return this.n.noise2(x + salt * 113.3f, z - salt * 59.9f);
        }

        int hash(int x, int y, int z) {
            int h = x * 0x27d4eb2d ^ y * 0x165667b1 ^ z * 0x1b873593 ^ this.seed;
            h ^= h >>> 15;
            h *= 0x85ebca6b;
            h ^= h >>> 13;
            h *= 0xc2b2ae35;
            return h ^ (h >>> 16);
        }

        /** The block a face of a cave gets, k blocks behind the face (1 = the face itself); null leaves the rock bare. */
        BlockState material(int kind, int face, int k, int x, int y, int z) {
            switch (kind) {
                case ICE:
                    return ice(face, k, x, y, z);
                case VOLCANIC:
                    return volcanic(face, k, x, y, z);
                case RIBBEN:
                    return TerraRibbenDressing.material(this.n, face, k, x, y, z);
                case SULFUR:
                    return face == FLOOR && TerraSulfurCaverns.crust(this.n, x, y, z) ? TerraSulfurCaverns.sulfur() : TerraSulfurCaverns.bed(this.n, x, y, z);
                default:
                    return sand(face, k, x, y, z, kind == RED_SAND);
            }
        }

        // ---- ice caves: dark rock with big bodies of ice, rime and gravel floors, frozen pools (the materials of TerraIceSystem)

        private BlockState ice(int face, int k, int x, int y, int z) {
            byte cell;
            float cover = n3(x / 13.0f, y / 13.0f, z / 13.0f, 23); // where the ice lies; the rock around it is rimed
            if (face == FLOOR) {
                float f = n3(x / 9.0f, y / 6.0f, z / 9.0f, 11);
                if (f > 0.30f) cell = k == 1 ? TerraIceSystem.LAKE : TerraIceSystem.DEEP; // a clear frozen pool
                else if (k > 1) return null;
                else if (cover > 0.02f) cell = TerraIceSystem.RIME;
                else cell = f < -0.12f ? TerraIceSystem.TILL : TerraIceSystem.ROCK;
            } else if (cover > 0.14f) {
                float bed = (y + n2(x / 40.0f, z / 40.0f, 29) * 4.0f) / 13.0f; // an ash fall is one layer in all the ice of a place
                if (bed - Mth.floor(bed) < 0.09f) cell = TerraIceSystem.ASH;
                else cell = cover > 0.42f ? TerraIceSystem.DEEP : TerraIceSystem.GLACIER;
            } else {
                cell = cover > 0.02f ? TerraIceSystem.RIMED : TerraIceSystem.ROCK;
            }
            return TerraIceCaverns.block(cell);
        }

        // ---- sand caves: cross-bedded sandstone, sand drifts

        private BlockState sand(int face, int k, int x, int y, int z, boolean red) {
            if (face == FLOOR) {
                int drift = 1 + (n3(x / 9.0f, y / 9.0f, z / 9.0f, 51) > 0.10f ? 1 : 0) + (n3(x / 5.0f, y / 5.0f, z / 5.0f, 53) > 0.40f ? 1 : 0);
                if (k <= drift) return red ? RED_SAND_BLOCK : SAND_BLOCK;
            }
            return band(x, y, z, red);
        }

        /** The sandstone band at a block: strata about 2.6 blocks thick that wave over tens of blocks and wobble locally (cross-bedding). */
        BlockState band(int x, int y, int z, boolean red) {
            float warp = n2(x / 52.0f, z / 52.0f, 61) * 5.0f + n3(x / 15.0f, y / 15.0f, z / 15.0f, 67) * 1.7f;
            int band = Mth.floor((y + warp) / 2.6f);
            BlockState[] palette = red ? RED_BANDS : YELLOW_BANDS;
            return palette[Math.floorMod(hash(band, 7919, red ? 1 : 0) >>> 4, palette.length)];
        }

        // ---- volcanic caves: basalt, ash beds, magma

        private BlockState volcanic(int face, int k, int x, int y, int z) {
            boolean blackstone = n3(x / 20.0f, y / 20.0f, z / 20.0f, 81) > 0.30f;
            BlockState body = blackstone ? BLACKSTONE : tfcBasalt();
            if (k > 1) return body;
            float hot = n3(x / 5.0f, y / 5.0f, z / 5.0f, 83);
            if (hot > (face == FLOOR ? 0.42f : 0.56f)) return MAGMA;
            if (face == FLOOR) {
                if (blackstone) return BLACKSTONE;
                return n3(x / 6.0f, y / 6.0f, z / 6.0f, 85) > -0.10f ? SMOOTH_BASALT : BASALT; // glassy flow floor, columns
            }
            if (face == WALL) {
                float bed = (y + n2(x / 40.0f, z / 40.0f, 87) * 4.0f) / 9.0f;
                if (bed - Mth.floor(bed) < 0.15f) return TUFF; // thin beds of volcanic ash
                if (n3(x / 3.5f, y / 40.0f, z / 3.5f, 89) > 0.25f) return BASALT; // columnar jointing
            }
            if (n3(x / 6.0f, y / 6.0f, z / 6.0f, 91) < -0.28f) return SMOOTH_BASALT; // glassy lining of the tube walls
            if (face == CEILING && (hash(x, y, z) & 31) == 0) return CALCITE; // white mineral crust
            return body;
        }

        private static BlockState tfcBasalt() {
            var rock = TerraRocks.BLOCKS.get("basalt");
            return rock != null && rock.isPresent() ? rock.get().defaultBlockState() : SMOOTH_BASALT;
        }

        // ------------------------------------------------------------------ decorations

        void decorate() {
            List<Face> sandFloors = new ArrayList<>(), sandWalls = new ArrayList<>(),
                    volcanicFloors = new ArrayList<>(), sulfur = new ArrayList<>();
            boolean pools = TerraConfig.rockCavePools;
            for (Face f : this.faces) {
                if (f.kind() == ICE || f.kind() == RIBBEN) continue; // dressed by TerraIceDressing and TerraRibbenDressing, once the whole chunk has its materials
                if (f.kind() == ROCK || f.kind() == VIBRANT) {
                    if (pools && this.rock.pool(f.x(), f.y(), f.z(), f.kind() == VIBRANT)) pool(f);
                    continue; // the rest is TerraCaveLife's
                }
                if (f.kind() == SULFUR) {
                    sulfur.add(f);
                } else if (f.kind() == VOLCANIC) {
                    if (f.face() == FLOOR) volcanicFloors.add(f);
                } else if (f.face() == FLOOR) {
                    sandFloors.add(f);
                } else if (f.face() == WALL) {
                    sandWalls.add(f);
                }
            }
            pockets(sandWalls);
            fossils(sandWalls);
            suspiciousSand(sandFloors);
            layers(sandFloors);
            columns(volcanicFloors);
            if (TerraConfig.volcanicCaveLava) lavaPools(volcanicFloors);
            if (pools) sulfurPools(sulfur);
            sulfurGrowths(sulfur);
        }

        /** Small pools in the floors of the sulfur caves, held on every side; in some a vent gives off gas, and over magma it is a small geyser. */
        private void sulfurPools(List<Face> faces) {
            for (Face f : faces) {
                int x = f.x(), y = f.y(), z = f.z();
                if (f.face() != FLOOR || n3(x / 7.0f, y / 7.0f, z / 7.0f, 121) < 0.36f || !get(f.ax(), f.ay(), f.az()).is(Blocks.CAVE_AIR)) continue;
                if (!TerraRockCaves.held(this.level, this.pos, x, y, z) || structureAt(x, y, z)) continue;
                set(x, y, z, Blocks.WATER.defaultBlockState());
                int h = hash(x, y, z) >>> 9;
                boolean solid = isRock(get(x, y - 2, z)) || isDressing(get(x, y - 2, z));
                if (h % 11 != 0 || !solid) continue;
                set(x, y - 1, z, TerraSulfurCaverns.potent());
                if (h % 3 == 0 && !isFalling(get(x, y - 3, z))) set(x, y - 2, z, MAGMA);
            }
        }

        /** Crystals in groups on every face of the sulfur, and blue flames where the gas burns: rare, a few together on the floor. */
        private void sulfurGrowths(List<Face> faces) {
            for (Face f : faces) {
                int x = f.ax(), y = f.ay(), z = f.az();
                if (!inChunk(x, z) || !get(x, y, z).is(Blocks.CAVE_AIR) || !get(f.x(), f.y(), f.z()).is(TerraSulfurCaverns.sulfur().getBlock())) continue;
                int h = hash(x, y, z) >>> 8;
                float group = n3(x / 9.0f, y / 9.0f, z / 9.0f, 131);
                if (f.face() == FLOOR && n3(x / 6.0f, y / 6.0f, z / 6.0f, 137) > 0.50f) {
                    if (h % 5 < 2) TerraSulfurCaverns.flame().ifPresent(s -> set(x, y, z, s));
                } else if (group > 0.30f && h % 100 < (group - 0.30f) * 160) {
                    Direction out = com.ashfall.terrain.util.GameMath.nearest(x - f.x(), y - f.y(), z - f.z());
                    TerraSulfurCaverns.crystal((group - 0.30f) * 1.3f + (h >>> 8 & 255) / 400f, out).ifPresent(s -> set(x, y, z, s));
                }
            }
        }

        private boolean structureAt(int x, int y, int z) {
            return this.structures != null && GameStructures.anyAt(this.structures, this.pos.set(x, y, z));
        }

        /** Water in the place of a floor block that everything around it keeps in; its bed is gravel. */
        private void pool(Face f) {
            int x = f.x(), y = f.y(), z = f.z();
            if (!get(f.ax(), f.ay(), f.az()).is(Blocks.CAVE_AIR) || !TerraRockCaves.held(this.level, this.pos, x, y, z) || structureAt(x, y, z)) return;
            int more = 0; // no lone tiles of water on the steps of a slope
            for (Direction d : Direction.Plane.HORIZONTAL) {
                int sx = x + d.getStepX(), sz = z + d.getStepZ();
                if (this.rock.pool(sx, y, sz, f.kind() == VIBRANT) && isCaveSpace(get(sx, y + 1, sz)) && !isCaveSpace(get(sx, y, sz))) more++;
            }
            if (more < 2) return;
            set(x, y, z, Blocks.WATER.defaultBlockState());
            TerraRockCaveBlocks.Rock bed = TerraRockCaveBlocks.rockOf(get(x, y - 1, z));
            if (bed != null && holdsSand(x, y - 2, z)) set(x, y - 1, z, bed.gravel());
        }

        /**
         * Sand layers on sand floors: deeper against a step up (a full block beside the air cell), a thin drift on the
         * open floor, so the floors are smooth to walk like Terra's snow and sand on the surface.
         */
        private void layers(List<Face> floors) {
            for (Face f : floors) {
                int x = f.ax(), y = f.ay(), z = f.az();
                if (!inChunk(x, z) || !get(x, y, z).is(Blocks.CAVE_AIR)) continue;
                BlockState ground = get(f.x(), f.y(), f.z());
                boolean red = ground.is(Blocks.RED_SAND);
                if (!red && !ground.is(Blocks.SAND)) continue;
                var block = red ? TerraBlocks.RED_SAND_LAYER : TerraBlocks.SAND_LAYER;
                if (!block.isPresent()) continue;
                BlockState layer = block.get().defaultBlockState();
                int steps = 0;
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    BlockState side = get(x + d.getStepX(), y, z + d.getStepZ());
                    if (!side.isAir() && side.getFluidState().isEmpty() && !side.canBeReplaced()) steps++;
                }
                int h = hash(x, y, z) >>> 6;
                int layers = steps == 0 ? ((h & 3) == 0 ? 0 : 1 + (h >>> 2 & 1)) : Math.min(7, 1 + steps * 2 + (h >>> 2 & 1));
                if (layers <= 0) continue;
                if (!get(x, y + 1, z).isAir() && layers > 4) layers = 4; // keep a gap under a low ceiling
                set(x, y, z, layer.setValue(SandLayerBlock.LAYERS, layers));
            }
        }

        /** Honeycomb weathering (tafoni): small pockets in the sandstone walls, clustered where a fine noise is high. */
        private void pockets(List<Face> walls) {
            for (Face f : walls) {
                int x = f.x(), y = f.y(), z = f.z();
                // away from the chunk border: a pocket's own faces must stay inside this chunk
                if (x < this.minX + MARGIN || x >= this.minX + 16 - MARGIN || z < this.minZ + MARGIN || z >= this.minZ + 16 - MARGIN) continue;
                if (n3(x / 2.3f, y / 2.3f, z / 2.3f, 71) < 0.55f || (hash(x, y, z) & 3) == 0) continue;
                if (isFalling(get(x, y + 1, z)) || !isSandstone(get(x, y, z))) continue;
                // the pocket's back and sides are sandstone too: the band continues behind the face
                set(x, y, z, CAVE_AIR);
                for (Direction d : DIRECTIONS) {
                    int bx = x + d.getStepX(), by = y + d.getStepY(), bz = z + d.getStepZ();
                    if (isRock(get(bx, by, bz))) set(bx, by, bz, band(bx, by, bz, f.kind() == RED_SAND));
                }
            }
        }

        /** Fossil bones in the sandstone walls: now and then a short spine of bone blocks lies along the wall. */
        private void fossils(List<Face> walls) {
            for (Face f : walls) {
                int x = f.x(), y = f.y(), z = f.z();
                if (Math.floorMod(hash(x, y, z), 600) != 0) continue;
                // along the wall: perpendicular to the direction from the air to the face (or upright, one time in three)
                boolean upright = (hash(x, y, z) >>> 20) % 3 == 0;
                Direction.Axis axis = upright ? Direction.Axis.Y : (f.x() != f.ax() ? Direction.Axis.Z : Direction.Axis.X);
                int length = 3 + ((hash(x, y, z) >>> 24) & 1);
                for (int i = 0; i < length; i++) {
                    int bx = x + (axis == Direction.Axis.X ? i : 0), by = y + (axis == Direction.Axis.Y ? i : 0), bz = z + (axis == Direction.Axis.Z ? i : 0);
                    if (!inChunk(bx, bz) || !isSandstone(get(bx, by, bz))) break;
                    set(bx, by, bz, Blocks.BONE_BLOCK.defaultBlockState().setValue(RotatedPillarBlock.AXIS, axis));
                }
            }
        }

        /** About one sand floor block in 400 hides a find for the brush (the desert pyramid's archaeology loot). */
        private void suspiciousSand(List<Face> floors) {
            if (!(this.level instanceof WorldGenRegion)) return;
            for (Face f : floors) {
                int x = f.x(), y = f.y(), z = f.z();
                if (Math.floorMod(hash(x, y, z) ^ 0x5bd1e995, 400) != 0 || !get(x, y, z).is(Blocks.SAND)) continue;
                set(x, y, z, Blocks.SUSPICIOUS_SAND.defaultBlockState());
                if (this.level.getBlockEntity(this.pos.set(x, y, z)) instanceof BrushableBlockEntity brushable) {
                    brushable.setLootTable(BuiltInLootTables.DESERT_PYRAMID_ARCHAEOLOGY, (long) hash(x, y, z) << 16 ^ this.seed);
                }
            }
        }

        /** Fingal's Cave columns: on some volcanic floors a cluster of upright basalt columns of different heights, like steps of a causeway. */
        private void columns(List<Face> floors) {
            if (floors.size() < 24) return;
            int clusters = 1 + (this.rand.nextInt(3) == 0 ? 1 : 0);
            for (int c = 0; c < clusters; c++) {
                if (this.rand.nextInt(2) != 0) continue;
                Face center = floors.get(this.rand.nextInt(floors.size()));
                if (structureAt(center.ax(), center.ay(), center.az())) continue;
                int radius = 2 + this.rand.nextInt(2);
                for (int dx = -radius; dx <= radius; dx++) {
                    for (int dz = -radius; dz <= radius; dz++) {
                        int d2 = dx * dx + dz * dz;
                        if (d2 > radius * radius + 1) continue;
                        int x = center.ax() + dx, z = center.az() + dz;
                        if (!inChunk(x, z)) continue;
                        // the floor of this column near the cluster's height
                        int base = center.ay() + 2;
                        int down = 0;
                        while (down < 5 && get(x, base - 1, z).isAir()) {
                            base--;
                            down++;
                        }
                        if (!get(x, base, z).is(Blocks.CAVE_AIR) || get(x, base - 1, z).isAir() || !get(x, base - 1, z).getFluidState().isEmpty()) continue;
                        int height = 1 + ((hash(x, base, z) >>> 10) & 3) + (radius - (int) Math.sqrt(d2));
                        for (int i = 0; i < height; i++) {
                            if (!get(x, base + i, z).is(Blocks.CAVE_AIR) || !get(x, base + i + 1, z).isAir()) break; // keep a gap under the ceiling
                            set(x, base + i, z, BASALT);
                        }
                    }
                }
            }
        }

        /**
         * Lava pools sunk into the volcanic floors where a noise is high. A floor block becomes lava only when every side and the block below
         * hold it (solid, or lava already), so the lava cannot spill or flow; some blocks of the rim turn to obsidian and magma.
         */
        private void lavaPools(List<Face> floors) {
            List<Face> pools = new ArrayList<>();
            for (Face f : floors) {
                int x = f.x(), y = f.y(), z = f.z();
                if (!inChunk(x, z) || n3(x / 8.0f, y / 8.0f, z / 8.0f, 95) < 0.48f) continue;
                if (!get(f.ax(), f.ay(), f.az()).isAir() || structureAt(x, y, z)) continue;
                if (!holdsLava(x, y - 1, z)) continue;
                boolean held = true;
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    if (!holdsLava(x + d.getStepX(), y, z + d.getStepZ())) {
                        held = false;
                        break;
                    }
                }
                if (!held) continue;
                set(x, y, z, LAVA);
                pools.add(f);
            }
            for (Face f : pools) {
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    int x = f.x() + d.getStepX(), y = f.y(), z = f.z() + d.getStepZ();
                    if (!inChunk(x, z) || !isVolcanicDressing(get(x, y, z))) continue;
                    int h = (hash(x, y, z) >>> 12) & 7;
                    if (h < 2) set(x, y, z, OBSIDIAN); // quenched rim
                    else if (h < 4) set(x, y, z, MAGMA);
                }
            }
        }

        private boolean holdsLava(int x, int y, int z) {
            BlockState s = get(x, y, z);
            if (s.is(Blocks.LAVA)) return true;
            return !s.isAir() && s.getFluidState().isEmpty() && s.isCollisionShapeFullBlock(this.level, this.pos.set(x, y, z));
        }
    }

    // ------------------------------------------------------------------ block classes

    private static volatile java.util.Set<Block> rocks;

    /** The natural rock a cave biome may dress: the overworld stones, the TFC rocks of the rock layers, and loose cave floor (gravel, dirt). */
    static boolean isRock(BlockState state) {
        java.util.Set<Block> set = rocks;
        if (set == null) {
            set = new java.util.HashSet<>(java.util.List.of(Blocks.STONE, Blocks.DEEPSLATE, Blocks.TUFF, Blocks.GRANITE, Blocks.DIORITE, Blocks.ANDESITE,
                    Blocks.CALCITE, Blocks.GRAVEL, Blocks.DIRT, Blocks.COBBLED_DEEPSLATE));
            for (var e : TerraRocks.BLOCKS.entrySet()) {
                String id = e.getKey();
                if (id.contains("_")) continue; // the raw rocks only (no cobble, smooth, bricks, stairs...)
                if (e.getValue().isPresent()) set.add(e.getValue().get());
            }
            rocks = set;
        }
        return set.contains(state.getBlock());
    }

    /**
     * Open cave space a face can look into: air, and what the later passes (or a neighbour chunk's passes, when it was decorated first) put into
     * cave air: snow and sand layers, formations, cave slabs. Lava too (the tubes' rivers and the pools) and
     * Ribben Lites, so their beds are dressed, and the shards that stand in the halls.
     */
    static boolean isCaveSpace(BlockState s) {
        if (s.isAir() || s.is(Blocks.LAVA) || TerraIceCaveBlocks.isGrowth(s) || TerraIceDressing.Weathering.isGrowth(s)
                || TerraRockCaveBlocks.isGrowth(s) || TerraSulfurBlocks.isGrowth(s) || TerraCaveLife.isGrowth(s) || TerraLushLife.isGrowth(s)
                || TerraRibbenBlocks.isGrowth(s) || TerraRibbenBlocks.isFilling(s)) return true;
        Block b = s.getBlock();
        return b instanceof SnowLayerBlock || b instanceof SandLayerBlock || b instanceof com.ashfall.terrain.block.CaveFormationBlock
                || b instanceof net.minecraft.world.level.block.SlabBlock;
    }

    /** The blocks the dressing puts on faces (so a neighbour chunk's dressed block still counts as part of the rock). */
    static boolean isDressing(BlockState s) {
        return s.is(Blocks.PACKED_ICE) || s.is(Blocks.BLUE_ICE) || s.is(Blocks.ICE) || s.is(Blocks.SNOW_BLOCK) || isSandstone(s) || s.is(Blocks.SAND)
                || s.is(Blocks.RED_SAND) || TerraIceCaveBlocks.isMaterial(s) || isVolcanicDressing(s) || s.is(Blocks.BONE_BLOCK) || TerraRockCaveBlocks.isMaterial(s) || TerraSulfurBlocks.isMaterial(s) || TerraRibbenBlocks.isMaterial(s)
                || !s.isAir() && s == TerraIceDressing.Weathering.PERMAFROST;
    }

    static boolean isSandstone(BlockState s) {
        for (BlockState b : YELLOW_BANDS) if (s.is(b.getBlock())) return true;
        for (BlockState b : RED_BANDS) if (s.is(b.getBlock())) return true;
        return false;
    }

    static boolean isVolcanicDressing(BlockState s) {
        return s.is(Blocks.BASALT) || s.is(Blocks.SMOOTH_BASALT) || s.is(Blocks.BLACKSTONE) || s.is(Blocks.MAGMA_BLOCK) || s.is(tfcBasaltBlock());
    }

    private static Block tfcBasaltBlock() {
        var rock = TerraRocks.BLOCKS.get("basalt");
        return rock != null && rock.isPresent() ? rock.get() : Blocks.SMOOTH_BASALT;
    }

    private static boolean isFalling(BlockState s) {
        return s.is(Blocks.SAND) || s.is(Blocks.RED_SAND) || s.is(Blocks.GRAVEL) || s.is(Blocks.SUSPICIOUS_SAND);
    }
}
