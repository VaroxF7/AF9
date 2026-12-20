package novigen.worldgen;

import java.util.ArrayList;
import java.util.List;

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
import novigen.NovigenBlocks;
import novigen.NovigenRocks;
import novigen.block.SandLayerBlock;
import novigen.config.NovigenConfig;
import novigen.util.NoiseGenerator;

/**
 * The look of Novigen's own cave biomes (placed by {@link NovigenBiomeSource#caveBiomeAt}): every rock face of a cave inside one of them is
 * dressed a few blocks deep, by the face's direction (floor, wall, ceiling), and each biome gets its own decorations. Modelled on real caves:
 * <ul>
 * <li><b>Ice Caves</b> (ice caves in rock such as the Eisriesenwelt, and glacier caves): packed ice and blue ice drapes on the walls with bare rock
 * showing through, snow floors smoothed with snow layers, clear frozen pools, frozen waterfalls down the walls. Icicles come from the formation
 * pass (ice walls grow {@code novigen:formation_ice}).</li>
 * <li><b>Sand Caves</b> (sandstone caves and slot canyons like Antelope Canyon): wavy, cross-bedded bands of sandstone (red sandstone and
 * terracotta under badlands), sand drifts on the floors smoothed with Novigen's sand layers, honeycomb weathering pockets (tafoni), fossil bones
 * in the walls and now and then suspicious sand to brush. No stalactites: sandstone caves have none.</li>
 * <li><b>Volcanic Caves</b> (lava tubes, Fingal's Cave): basalt with columnar streaks, glassy smooth basalt linings, blackstone zones, thin tuff
 * ash beds, glowing magma spots, Fingal's Cave basalt column clusters on the floors and lava pools sunk into the floor where rock holds them on
 * every side and below. Basalt walls grow lavacicles in the formation pass; the lava tubes are carved by {@link NovigenLavaTubes}.</li>
 * </ul>
 * Runs after the rock layers and before the formations and the cave slabs, which then work on the new materials. The materials are pure functions
 * of the position, and a chunk only changes its own blocks: it looks at the cave air up to {@link #MARGIN} blocks into its neighbours, so a face
 * on the chunk border gets the same dressing whichever chunk was generated first. Written for Novigen, no code of another mod.
 */
public final class NovigenCaveBiomes {

    private NovigenCaveBiomes() {}

    /** the kinds of cave a cave air block belongs to */
    static final int NONE = 0, ICE = 1, SAND = 2, RED_SAND = 3, VOLCANIC = 4;
    /** the deepest dressing behind a face, so the neighbours' cave air this far out can reach into a chunk */
    static final int MARGIN = 3;
    /** How far (blocks) the kind lookup is pushed around at the edge of a cave biome, see {@code Pass.blendedKind}; must stay under a chunk minus {@link #MARGIN}. */
    static final float BLEND = 7f;
    private static final int FLOOR = 0, WALL = 1, CEILING = 2;

    /** Which of Novigen's cave biomes holds a block, and which 16 block sections can hold one at all. */
    interface Kinds {
        int at(int x, int y, int z);

        default boolean sectionMayHold(int sectionY) {
            return true;
        }
    }

    private static final BlockState CAVE_AIR = Blocks.CAVE_AIR.defaultBlockState();
    private static final BlockState ICE_BLOCK = Blocks.ICE.defaultBlockState();
    private static final BlockState PACKED_ICE = Blocks.PACKED_ICE.defaultBlockState();
    private static final BlockState BLUE_ICE = Blocks.BLUE_ICE.defaultBlockState();
    private static final BlockState SNOW_BLOCK = Blocks.SNOW_BLOCK.defaultBlockState();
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
            RED_SANDSTONE, Blocks.ORANGE_TERRACOTTA.defaultBlockState(), SMOOTH_RED_SANDSTONE, Blocks.RED_TERRACOTTA.defaultBlockState(), RED_SANDSTONE,
            Blocks.YELLOW_TERRACOTTA.defaultBlockState(), Blocks.TERRACOTTA.defaultBlockState(), Blocks.BROWN_TERRACOTTA.defaultBlockState(),
            Blocks.ORANGE_TERRACOTTA.defaultBlockState(), Blocks.WHITE_TERRACOTTA.defaultBlockState()};

    private static final Direction[] DIRECTIONS = Direction.values();

    // ------------------------------------------------------------------ entry point

    public static void populateChunk(WorldGenLevel level, ChunkPos chunkPos, NovigenBiomeSource source, StructureManager structures, RandomSource rand) {
        Holder<Biome> ice = source.iceCaves().orElse(null);
        Holder<Biome> sand = source.sandCaves().orElse(null);
        Holder<Biome> volcanic = source.volcanicCaves().orElse(null);
        if (ice == null && sand == null && volcanic == null) return;
        if (!(level instanceof WorldGenRegion region)) return;
        RegionKinds kinds = new RegionKinds(region, chunkPos, source, ice, sand, volcanic);
        if (!kinds.any) return;
        new Pass(level, chunkPos.getMinBlockX(), chunkPos.getMinBlockZ(), kinds, source.getTerrainNoise(), source.seedValue(), structures, rand).run();
    }

    /** The cave kinds read from the biome containers of the chunk and its eight neighbours (what F3 shows), with the sand palette per column. */
    private static final class RegionKinds implements Kinds {
        private final ChunkAccess[] chunks = new ChunkAccess[9];
        private final int centerX, centerZ;
        private final NovigenBiomeSource source;
        private final Holder<Biome> ice, sand, volcanic;
        private final boolean[] sections;
        private final int minSection;
        private final byte[] red = new byte[(16 + 2 * MARGIN) * (16 + 2 * MARGIN)];
        final boolean any;

        RegionKinds(WorldGenRegion region, ChunkPos center, NovigenBiomeSource source, Holder<Biome> ice, Holder<Biome> sand, Holder<Biome> volcanic) {
            this.centerX = center.x;
            this.centerZ = center.z;
            this.source = source;
            this.ice = ice;
            this.sand = sand;
            this.volcanic = volcanic;
            ChunkAccess c = region.getChunk(center.x, center.z);
            this.minSection = c.getMinSection();
            this.sections = new boolean[c.getSectionsCount()];
            boolean found = false;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (!region.hasChunk(center.x + dx, center.z + dz)) continue;
                    ChunkAccess chunk = region.getChunk(center.x + dx, center.z + dz);
                    this.chunks[(dx + 1) * 3 + dz + 1] = chunk;
                    LevelChunkSection[] list = chunk.getSections();
                    for (int i = 0; i < list.length && i < this.sections.length; i++) {
                        if (list[i].getBiomes().maybeHas(h -> h == ice || h == sand || h == volcanic)) {
                            this.sections[i] = true;
                            found = true;
                        }
                    }
                }
            }
            this.any = found;
        }

        @Override
        public boolean sectionMayHold(int sectionY) {
            int i = sectionY - this.minSection;
            return i >= 0 && i < this.sections.length && this.sections[i];
        }

        @Override
        public int at(int x, int y, int z) {
            int dx = (x >> 4) - this.centerX;
            int dz = (z >> 4) - this.centerZ;
            if (dx < -1 || dx > 1 || dz < -1 || dz > 1) return NONE;
            ChunkAccess chunk = this.chunks[(dx + 1) * 3 + dz + 1];
            if (chunk == null) return NONE;
            Holder<Biome> h = chunk.getNoiseBiome(x >> 2, y >> 2, z >> 2);
            if (h == this.ice) return ICE;
            if (h == this.volcanic) return VOLCANIC;
            if (h == this.sand) return redAt(x, z) ? RED_SAND : SAND;
            return NONE;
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

        Pass(WorldGenLevel level, int minX, int minZ, Kinds kinds, NoiseGenerator n, long seed, StructureManager structures, RandomSource rand) {
            this.level = level;
            this.minX = minX;
            this.minZ = minZ;
            this.kinds = kinds;
            this.n = n;
            this.seed = (int) (seed ^ (seed >>> 32));
            this.structures = structures;
            this.rand = rand;
        }

        BlockState get(int x, int y, int z) {
            return this.level.getBlockState(this.pos.set(x, y, z));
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
            int bottom = this.level.getMinBuildHeight() + NovigenCaveField.FLOOR_MARGIN - 1;
            int top = Math.min(this.level.getMaxBuildHeight() - 1, 50 + MARGIN); // cave biomes end at y=50
            for (int y = top; y >= bottom; y--) {
                if (!this.kinds.sectionMayHold(y >> 4) && !this.kinds.sectionMayHold((y - 8) >> 4) && !this.kinds.sectionMayHold((y + 8) >> 4)) {
                    continue;
                }
                for (int x = this.minX - MARGIN; x < this.minX + 16 + MARGIN; x++) {
                    for (int z = this.minZ - MARGIN; z < this.minZ + 16 + MARGIN; z++) {
                        if (!isCaveSpace(get(x, y, z))) continue;
                        int kind = blendedKind(x, y, z);
                        if (kind != NONE) dressAround(x, y, z, kind);
                    }
                }
            }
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
                    if (!(isRock(t) || (!mine && isDressing(t)))) break;
                    if (!mine) continue;
                    BlockState m = material(kind, face, k, tx, ty, tz);
                    if (m == null) break; // this face stays bare rock
                    if (isFalling(m) && !holdsSand(tx, ty - 1, tz)) m = band(tx, ty, tz, kind == RED_SAND);
                    set(tx, ty, tz, m);
                    if (k == 1) this.faces.add(new Face(tx, ty, tz, x, y, z, kind, face));
                }
            }
        }

        /** True when the block below a sand block will carry it: rock, a dressing, or the next cell of the same floor (dressed right after). */
        private boolean holdsSand(int x, int y, int z) {
            BlockState s = get(x, y, z);
            return !s.isAir() && s.getFluidState().isEmpty() && !s.canBeReplaced();
        }

        int depth(int kind, int face, int x, int y, int z) {
            int h = hash(x, y, z) >>> 8;
            switch (kind) {
                case ICE:
                    return face == FLOOR ? 2 : 1 + (h & 1);
                case VOLCANIC:
                    return face == WALL ? 2 + (h & 1) : 2;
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
                default:
                    return sand(face, k, x, y, z, kind == RED_SAND);
            }
        }

        // ---- ice caves: ice drapes on rock, snow floors, frozen pools

        private BlockState ice(int face, int k, int x, int y, int z) {
            if (face == FLOOR) {
                if (k > 1) return PACKED_ICE;
                float f = n3(x / 7.0f, y / 5.0f, z / 7.0f, 11);
                if (f > 0.28f) return ICE_BLOCK; // a clear frozen pool
                if (f < -0.34f) return PACKED_ICE;
                return SNOW_BLOCK;
            }
            // walls and ceilings: big patches of ice with the rock showing between them (an icy floor and rocky walls, as in the Eisriesenwelt)
            float cover = n3(x / 11.0f, y / 11.0f, z / 11.0f, 23);
            if (cover < (face == CEILING ? -0.40f : -0.20f)) return null;
            if (k == 1 && n3(x / 4.0f, y / 13.0f, z / 4.0f, 37) > 0.22f) return BLUE_ICE; // vertical drapes of old blue ice
            return PACKED_ICE;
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
            var rock = NovigenRocks.BLOCKS.get("basalt");
            return rock != null && rock.isPresent() ? rock.get().defaultBlockState() : SMOOTH_BASALT;
        }

        // ------------------------------------------------------------------ decorations

        void decorate() {
            List<Face> iceFloors = new ArrayList<>(), iceCeilings = new ArrayList<>(), sandFloors = new ArrayList<>(), sandWalls = new ArrayList<>(),
                    volcanicFloors = new ArrayList<>();
            for (Face f : this.faces) {
                if (f.kind() == ICE) {
                    if (f.face() == FLOOR) iceFloors.add(f);
                    else if (f.face() == CEILING) iceCeilings.add(f);
                } else if (f.kind() == VOLCANIC) {
                    if (f.face() == FLOOR) volcanicFloors.add(f);
                } else if (f.face() == FLOOR) {
                    sandFloors.add(f);
                } else if (f.face() == WALL) {
                    sandWalls.add(f);
                }
            }
            frozenFalls(iceCeilings);
            layers(iceFloors, true);
            pockets(sandWalls);
            fossils(sandWalls);
            suspiciousSand(sandFloors);
            layers(sandFloors, false);
            columns(volcanicFloors);
            if (NovigenConfig.volcanicCaveLava) lavaPools(volcanicFloors);
        }

        private boolean structureAt(int x, int y, int z) {
            return this.structures != null && this.structures.hasAnyStructureAt(this.pos.set(x, y, z));
        }

        /**
         * Snow layers on snow floors and sand layers on sand floors: deeper against a step up (a full block beside the air cell), a thin drift on the
         * open floor, so the floors are smooth to walk like Novigen's snow and sand on the surface.
         */
        private void layers(List<Face> floors, boolean snow) {
            for (Face f : floors) {
                int x = f.ax(), y = f.ay(), z = f.az();
                if (!inChunk(x, z) || !get(x, y, z).is(Blocks.CAVE_AIR)) continue;
                BlockState ground = get(f.x(), f.y(), f.z());
                BlockState layer;
                if (snow) {
                    if (!ground.is(Blocks.SNOW_BLOCK)) continue;
                    layer = Blocks.SNOW.defaultBlockState();
                } else {
                    boolean red = ground.is(Blocks.RED_SAND);
                    if (!red && !ground.is(Blocks.SAND)) continue;
                    var block = red ? NovigenBlocks.RED_SAND_LAYER : NovigenBlocks.SAND_LAYER;
                    if (!block.isPresent()) continue;
                    layer = block.get().defaultBlockState();
                }
                int steps = 0;
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    BlockState side = get(x + d.getStepX(), y, z + d.getStepZ());
                    if (!side.isAir() && side.getFluidState().isEmpty() && !side.canBeReplaced()) steps++;
                }
                int h = hash(x, y, z) >>> 6;
                int layers = steps == 0 ? ((h & 3) == 0 ? 0 : 1 + (h >>> 2 & 1)) : Math.min(7, 1 + steps * 2 + (h >>> 2 & 1));
                if (layers <= 0) continue;
                if (!get(x, y + 1, z).isAir() && layers > 4) layers = 4; // keep a gap under a low ceiling
                set(x, y, z, snow ? layer.setValue(SnowLayerBlock.LAYERS, layers) : layer.setValue(SandLayerBlock.LAYERS, layers));
            }
        }

        /** Frozen waterfalls: from a ceiling next to a wall down to the floor, a curtain of clear ice that bulges out at its foot. */
        private void frozenFalls(List<Face> ceilings) {
            int made = 0;
            for (int attempt = 0; attempt < 6 && made < 2 && !ceilings.isEmpty(); attempt++) {
                Face f = ceilings.get(this.rand.nextInt(ceilings.size()));
                int x = f.ax(), y = f.ay(), z = f.az();
                Direction wall = null;
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    BlockState s = get(x + d.getStepX(), y, z + d.getStepZ());
                    if (!s.isAir() && s.getFluidState().isEmpty()) {
                        wall = d;
                        break;
                    }
                }
                // away from the chunk border, like the pockets: the ice fills cave air a neighbour's dressing pass looks at up to MARGIN blocks in
                if (wall == null || x < this.minX + MARGIN || x >= this.minX + 16 - MARGIN || z < this.minZ + MARGIN || z >= this.minZ + 16 - MARGIN
                        || structureAt(x, y, z)) {
                    continue;
                }
                int length = 0;
                while (length < 16 && get(x, y - length, z).is(Blocks.CAVE_AIR)) length++;
                if (length < 4 || length >= 16) continue; // no floor within reach: no fall
                BlockState foot = get(x, y - length, z);
                if (foot.isAir() || !foot.getFluidState().isEmpty() || foot.canBeReplaced()) continue; // the fall stands on rock, not on water
                for (int i = 0; i < length; i++) set(x, y - i, z, ICE_BLOCK);
                Direction out = wall.getOpposite();
                for (int i = length - 2; i < length; i++) {
                    int bx = x + out.getStepX(), by = y - i, bz = z + out.getStepZ();
                    if (inChunk(bx, bz) && get(bx, by, bz).is(Blocks.CAVE_AIR)) set(bx, by, bz, ICE_BLOCK);
                }
                made++;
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
            for (var e : NovigenRocks.BLOCKS.entrySet()) {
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
     * cave air: snow and sand layers, formations, cave slabs. Lava too (the tubes' rivers and the pools), so their beds are dressed.
     */
    static boolean isCaveSpace(BlockState s) {
        if (s.isAir() || s.is(Blocks.LAVA)) return true;
        Block b = s.getBlock();
        return b instanceof SnowLayerBlock || b instanceof SandLayerBlock || b instanceof novigen.block.CaveFormationBlock
                || b instanceof net.minecraft.world.level.block.SlabBlock;
    }

    /** The blocks the dressing puts on faces (so a neighbour chunk's dressed block still counts as part of the rock). */
    static boolean isDressing(BlockState s) {
        return s.is(Blocks.PACKED_ICE) || s.is(Blocks.BLUE_ICE) || s.is(Blocks.ICE) || s.is(Blocks.SNOW_BLOCK) || isSandstone(s) || s.is(Blocks.SAND)
                || s.is(Blocks.RED_SAND) || isVolcanicDressing(s) || s.is(Blocks.BONE_BLOCK);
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
        var rock = NovigenRocks.BLOCKS.get("basalt");
        return rock != null && rock.isPresent() ? rock.get() : Blocks.SMOOTH_BASALT;
    }

    private static boolean isFalling(BlockState s) {
        return s.is(Blocks.SAND) || s.is(Blocks.RED_SAND) || s.is(Blocks.GRAVEL) || s.is(Blocks.SUSPICIOUS_SAND);
    }
}
