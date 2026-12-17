package novigen.worldgen;

import com.mojang.serialization.Lifecycle;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Snow left floating where a crown was ("snow where a tree is supposed to be"). The freeze pass or {@link NovigenSnowCleanup#coverCanopies}
 * snows a crown; the decoration of another chunk (Dynamic Trees growing a new tree into the old crown) then takes the leaves away without
 * clearing the snow. The last pass must find that snow although it lies above the generation heightmap (which only knows the terrain) and
 * in a neighbouring chunk.
 */
class NovigenFloatingSnowTest {
    /** the terrain top the generation heightmap reports: the ground at y 64, the first free block 65, crowns above it are unknown to it */
    private static final int TERRAIN_TOP = 65;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        bindTag(Blocks.OAK_LOG, BlockTags.LOGS);
        bindTag(Blocks.OAK_LEAVES, BlockTags.LEAVES);
        bindTag(Blocks.SPRUCE_LEAVES, BlockTags.LEAVES);
        biomes = new MappedRegistry<>(Registries.BIOME, Lifecycle.stable(), false);
        biomes.register(Biomes.PLAINS, new Biome.BiomeBuilder()
                .hasPrecipitation(true)
                .temperature(0.0f)
                .downfall(0.5f)
                .specialEffects(new BiomeSpecialEffects.Builder().fogColor(0).waterColor(0).waterFogColor(0).skyColor(0).build())
                .mobSpawnSettings(MobSpawnSettings.EMPTY)
                .generationSettings(BiomeGenerationSettings.EMPTY)
                .build(), Lifecycle.stable());
        biomes.freeze();
    }

    @SuppressWarnings("deprecation")
    private static void bindTag(Block block, TagKey<Block> tag) {
        block.builtInRegistryHolder().bindTags(List.of(tag));
    }

    private static final int MIN_Y = -64;
    private static final int HEIGHT = 384;

    private static MappedRegistry<Biome> biomes;

    /** Chunks -1..2 by -1..2 (the pass of chunk 0,0 may write to -1..1; chunk 2 is beyond its ring) as real proto chunks. */
    private static final class ChunkWorld {
        final Map<Long, ProtoChunk> chunks = new HashMap<>();
        final WorldGenLevel level;

        ChunkWorld() {
            for (int cx = -1; cx <= 2; cx++) {
                for (int cz = -1; cz <= 2; cz++) {
                    this.chunks.put(ChunkPos.asLong(cx, cz), new ProtoChunk(new ChunkPos(cx, cz), UpgradeData.EMPTY,
                            LevelHeightAccessor.create(MIN_Y, HEIGHT), biomes, null));
                }
            }
            this.level = (WorldGenLevel) Proxy.newProxyInstance(
                    NovigenFloatingSnowTest.class.getClassLoader(),
                    new Class<?>[]{WorldGenLevel.class, NovigenSections.Source.class},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "chunkAt" -> chunk((Integer) args[0], (Integer) args[1]);
                        case "getBlockState", "m_8055_" -> get((BlockPos) args[0]);
                        case "setBlock", "m_7731_" -> {
                            BlockPos pos = (BlockPos) args[0];
                            chunk(pos.getX() >> 4, pos.getZ() >> 4).setBlockState(pos, (BlockState) args[1], false);
                            yield true;
                        }
                        // stale, like a decorated chunk's generation heightmap: it never saw the trees
                        case "getHeight", "m_6924_" -> TERRAIN_TOP;
                        case "getMinBuildHeight", "m_141937_" -> MIN_Y;
                        case "getMaxBuildHeight", "m_151558_" -> MIN_Y + HEIGHT;
                        default -> throw new UnsupportedOperationException(method.getName());
                    }
            );
        }

        ProtoChunk chunk(int cx, int cz) {
            return this.chunks.get(ChunkPos.asLong(cx, cz));
        }

        BlockState get(BlockPos pos) {
            ProtoChunk chunk = chunk(pos.getX() >> 4, pos.getZ() >> 4);
            return chunk == null ? Blocks.AIR.defaultBlockState() : chunk.getBlockState(pos);
        }

        BlockState get(int x, int y, int z) {
            return get(new BlockPos(x, y, z));
        }

        void set(int x, int y, int z, BlockState state) {
            chunk(x >> 4, z >> 4).setBlockState(new BlockPos(x, y, z), state, false);
        }
    }

    private static BlockState snow(int layers) {
        return Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, layers);
    }

    /** ground at y 64 over the chunk and its ring */
    private static ChunkWorld ground() {
        ChunkWorld world = new ChunkWorld();
        for (int x = -16; x < 48; x++) {
            for (int z = -16; z < 48; z++) {
                world.set(x, 64, z, Blocks.DIRT.defaultBlockState());
            }
        }
        return world;
    }

    @Test
    void snowOfACrownWhoseLeavesWereTakenAwayIsDropped() {
        ChunkWorld world = ground();
        // a crown at y 70-72 was snowed, then its leaves went away (as when Dynamic Trees grows a new tree into it), the snow stayed at y 73
        for (int x = 4; x <= 8; x++) {
            for (int z = 4; z <= 8; z++) {
                world.set(x, 73, z, snow(1));
            }
        }
        NovigenSnowCleanup.dropUnsupported(world.level, new ChunkPos(0, 0));
        for (int x = 4; x <= 8; x++) {
            for (int z = 4; z <= 8; z++) {
                assertTrue(world.get(x, 73, z).isAir(), "floating crown snow at " + x + "," + z + " (above the generation heightmap)");
            }
        }
    }

    @Test
    void floatingSnowInTheNeighbourChunksIsDropped() {
        ChunkWorld world = ground();
        // a crown that hung over into the neighbours, taken away in this chunk's decoration after the neighbours were finished
        world.set(-3, 75, 7, snow(1));
        world.set(20, 71, -5, snow(1));
        world.set(31, 80, 31, snow(1));
        // two chunks away: not this pass's to touch (it may not write there)
        world.set(40, 75, 7, snow(1));
        NovigenSnowCleanup.dropUnsupported(world.level, new ChunkPos(0, 0));
        assertTrue(world.get(-3, 75, 7).isAir());
        assertTrue(world.get(20, 71, -5).isAir());
        assertTrue(world.get(31, 80, 31).isAir());
        assertEquals(Blocks.SNOW, world.get(40, 75, 7).getBlock(), "outside the ring stays untouched");
    }

    @Test
    void snowStackedOnFloatingSnowGoesWithIt() {
        ChunkWorld world = ground();
        // across a section border (y 80 is the bottom of a section)
        world.set(6, 79, 6, snow(8));
        world.set(6, 80, 6, snow(1));
        NovigenSnowCleanup.dropUnsupported(world.level, new ChunkPos(0, 0));
        assertTrue(world.get(6, 79, 6).isAir());
        assertTrue(world.get(6, 80, 6).isAir(), "the top snow must not stay on the air the lower one left");
    }

    @Test
    void supportedSnowStays() {
        ChunkWorld world = ground();
        // ground snow
        world.set(1, 65, 1, snow(3));
        // a one-layer snow (no collision) carrying another layer
        world.set(2, 65, 2, snow(1));
        world.set(2, 66, 2, snow(1));
        // a snowed crown that is still there, in this chunk and in a neighbour
        for (int y = 65; y <= 70; y++) world.set(8, y, 8, Blocks.OAK_LOG.defaultBlockState());
        world.set(8, 71, 8, Blocks.OAK_LEAVES.defaultBlockState());
        world.set(8, 72, 8, snow(1));
        world.set(-4, 74, -4, Blocks.SPRUCE_LEAVES.defaultBlockState());
        world.set(-4, 75, -4, snow(1));
        // a leaf at the top of a section holds the snow at the bottom of the next one
        world.set(10, 95, 3, Blocks.OAK_LEAVES.defaultBlockState());
        world.set(10, 96, 3, snow(1));
        // sea ice carries snow on purpose
        world.set(12, 63, 12, Blocks.ICE.defaultBlockState());
        world.set(12, 64, 12, snow(1));
        // powder snow
        world.set(13, 65, 13, Blocks.POWDER_SNOW.defaultBlockState());
        world.set(13, 66, 13, snow(1));

        NovigenSnowCleanup.dropUnsupported(world.level, new ChunkPos(0, 0));

        assertEquals(snow(3), world.get(1, 65, 1));
        assertEquals(snow(1), world.get(2, 65, 2));
        assertEquals(snow(1), world.get(2, 66, 2));
        assertEquals(snow(1), world.get(8, 72, 8));
        assertEquals(snow(1), world.get(-4, 75, -4));
        assertEquals(snow(1), world.get(10, 96, 3));
        assertEquals(snow(1), world.get(12, 64, 12));
        assertEquals(snow(1), world.get(13, 66, 13));
    }
}
