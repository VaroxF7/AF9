package novigen.worldgen;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.imageio.ImageIO;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.junit.jupiter.api.Test;

import novigen.config.NovigenConfig;

/**
 * Cross-section images of the caves real chunks get (fillFromNoise, buildSurface, carveNoiseCaves), offline. Opt-in: set NOVIGEN_CAVE_IMAGES to
 * an output folder (and NOVIGEN_CAVE_LABEL to a name for the code being measured). Writes a side view and a top-down slice, and prints the cave
 * share, the carve time per chunk and how much of the cave ceilings and walls is dead straight. Only uses calls that do not depend on how the
 * cave field is written, so it measures any version of it.
 */
class CaveSectionImageTest {
    private static final int MIN_Y = -96;
    private static final int HEIGHT = 416;
    private static final long SEED = 42L;
    private static final int CHUNKS_X = 20;
    private static final int CHUNKS_Z = 12;

    @Test
    void images() throws Exception {
        String out = System.getenv("NOVIGEN_CAVE_IMAGES");
        assumeTrue(out != null, "set NOVIGEN_CAVE_IMAGES to a folder");
        String label = String.valueOf(System.getenv("NOVIGEN_CAVE_LABEL"));
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        Registry<Biome> registry = ColumnParityTest.moddedBiomes();
        NovigenBiomeSource source = new NovigenBiomeSource(registry.asLookup(), true);
        source.initForSeed(SEED);
        NovigenChunkGenerator generator = new NovigenChunkGenerator(source, Holder.direct(NoiseGeneratorSettings.dummy()), true);

        // a hilly land area: the first spot of a fixed walk whose ground is well above the sea everywhere and uneven
        int cx0 = 0, cz0 = 0;
        search:
        for (int i = 1; i < 4000; i++) {
            int cx = (i * 37) % 1201 - 600, cz = (i * 91) % 1201 - 600;
            int low = 999, high = -999;
            for (int x = 0; x <= CHUNKS_X * 16; x += 40) {
                for (int z = 0; z <= CHUNKS_Z * 16; z += 40) {
                    int h = source.heightAt(cx * 16 + x, cz * 16 + z, 63);
                    low = Math.min(low, h);
                    high = Math.max(high, h);
                }
            }
            if (low > 74 && high - low > 35) {
                cx0 = cx;
                cz0 = cz;
                break search;
            }
        }

        Map<Long, ProtoChunk> chunks = new HashMap<>();
        long carveNanos = 0;
        StructureManager none = new StructureManager(null, null, null) {
            @Override
            public List<StructureStart> startsForStructure(ChunkPos pos, java.util.function.Predicate<Structure> filter) {
                return List.of();
            }

            @Override
            public List<StructureStart> startsForStructure(net.minecraft.core.SectionPos pos, Structure structure) {
                return List.of();
            }
        };
        for (int round = 0; round < 2; round++) { // the first round warms the JIT up and is thrown away
            carveNanos = 0;
            for (int x = 0; x < CHUNKS_X; x++) {
                for (int z = 0; z < CHUNKS_Z; z++) {
                    ProtoChunk c = new ProtoChunk(new ChunkPos(cx0 + x, cz0 + z), UpgradeData.EMPTY, LevelHeightAccessor.create(MIN_Y, HEIGHT), registry, null);
                    generator.fillFromNoise(Runnable::run, Blender.empty(), null, none, c).join();
                    generator.buildSurface(SEED, c);
                    long t = System.nanoTime();
                    generator.carveNoiseCaves(c, SEED, false);
                    carveNanos += System.nanoTime() - t;
                    chunks.put(ChunkPos.asLong(cx0 + x, cz0 + z), c);
                }
            }
        }

        int width = CHUNKS_X * 16, depth = CHUNKS_Z * 16;
        boolean[][][] cave = new boolean[width][HEIGHT][depth];
        BlockState[][][] block = new BlockState[width][HEIGHT][depth];
        int[][] ground = new int[width][depth];
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        long caveBlocks = 0, below = 0;
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < depth; z++) {
                int wx = cx0 * 16 + x, wz = cz0 * 16 + z;
                ProtoChunk c = chunks.get(ChunkPos.asLong(wx >> 4, wz >> 4));
                ground[x][z] = source.heightAt(wx, wz, 63);
                for (int y = 0; y < HEIGHT; y++) {
                    BlockState s = c.getBlockState(p.set(wx, y + MIN_Y, wz));
                    block[x][y][z] = s;
                    if (y + MIN_Y <= ground[x][z] && y >= 8) {
                        below++;
                        if (s.isAir()) {
                            cave[x][y][z] = true;
                            caveBlocks++;
                        }
                    }
                }
            }
        }

        // straightness: a ceiling cell (cave with rock above) belongs to a flat patch when the whole 5 x 5 around it is ceiling at the same height;
        // a wall step along x or z belongs to a straight wall when it continues for 12 blocks, and straight walls are counted on 16 block borders too
        long ceilings = 0, flat = 0, walls = 0, borderWalls = 0;
        for (int x = 2; x < width - 2; x++) {
            for (int z = 2; z < depth - 2; z++) {
                for (int y = 8; y < HEIGHT - 1; y++) {
                    if (!ceiling(cave, x, y, z)) continue;
                    ceilings++;
                    boolean all = true;
                    for (int dx = -2; dx <= 2 && all; dx++) for (int dz = -2; dz <= 2 && all; dz++) all = ceiling(cave, x + dx, y, z + dz);
                    if (all) flat++;
                }
            }
        }
        for (int x = 1; x < width; x++) {
            for (int z = 0; z < depth - 12; z++) {
                for (int y = 8; y < HEIGHT; y++) {
                    boolean straight = true;
                    for (int k = 0; k < 12 && straight; k++) straight = cave[x][y][z + k] != cave[x - 1][y][z + k] && cave[x][y][z + k] == cave[x][y][z];
                    if (straight) {
                        walls++;
                        if (((cx0 * 16 + x) & 15) == 0) borderWalls++;
                    }
                }
            }
        }
        System.out.printf("CAVES %s: area chunk %d,%d (%dx%d chunks), cave share %.2f%%, carve %.2f ms per chunk, flat 5x5 ceiling %.1f%% of ceiling cells, "
                + "straight 12 block walls %d (%.1f%% of them on 16 block borders; 6%% would be chance)%n", label, cx0, cz0, CHUNKS_X, CHUNKS_Z,
                100.0 * caveBlocks / below, carveNanos / 1e6 / (CHUNKS_X * CHUNKS_Z), 100.0 * flat / Math.max(1, ceilings), walls, 100.0 * borderWalls / Math.max(1, walls));

        File dir = new File(out);
        dir.mkdirs();
        int scale = 3;
        for (int slice : new int[] {40, 120}) { // side views at two z positions
            BufferedImage img = new BufferedImage(width * scale, 260 * scale, BufferedImage.TYPE_INT_RGB);
            for (int x = 0; x < width; x++) {
                for (int row = 0; row < 260; row++) {
                    int y = 259 - row; // index from min y: shows y -96 to 163
                    paint(img, x, row, scale, colour(block[x][y][slice], y + MIN_Y, ground[x][slice]));
                }
            }
            ImageIO.write(img, "png", new File(dir, label + "-side-z" + slice + ".png"));
        }
        for (int level : new int[] {20, 50}) { // top-down slices
            BufferedImage img = new BufferedImage(width * scale, depth * scale, BufferedImage.TYPE_INT_RGB);
            for (int x = 0; x < width; x++) {
                for (int z = 0; z < depth; z++) {
                    paint(img, x, z, scale, colour(block[x][level - MIN_Y][z], level, ground[x][z]));
                }
            }
            ImageIO.write(img, "png", new File(dir, label + "-top-y" + level + ".png"));
        }
    }

    private static boolean ceiling(boolean[][][] cave, int x, int y, int z) {
        return cave[x][y][z] && !cave[x][y + 1][z];
    }

    private static void paint(BufferedImage img, int x, int y, int scale, int rgb) {
        for (int dx = 0; dx < scale; dx++) for (int dy = 0; dy < scale; dy++) img.setRGB(x * scale + dx, y * scale + dy, rgb);
    }

    private static int colour(BlockState s, int y, int ground) {
        if (s.is(Blocks.WATER)) return 0x3060c0;
        if (s.is(Blocks.LAVA)) return 0xe06010;
        if (s.isAir()) return y > ground ? 0xbfdcff : 0x101018; // sky or cave
        if (s.is(Blocks.GRASS_BLOCK)) return 0x4c8c3a;
        if (s.is(Blocks.DEEPSLATE)) return 0x55555c;
        return 0x9a9a9a;
    }
}
