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
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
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
class NovigenTallPlantSweepTest {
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
                    NovigenTallPlantSweepTest.class.getClassLoader(),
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

    private static BlockState tall(DoubleBlockHalf half) {
        return Blocks.TALL_GRASS.defaultBlockState().setValue(DoublePlantBlock.HALF, half);
    }

    @Test
    void topHalfWithoutBottomHalfIsRemoved() {
        ChunkWorld world = ground();
        world.set(5, 66, 5, tall(DoubleBlockHalf.UPPER)); // the bottom half at 65 was overwritten by a trunk that is gone now
        NovigenTallPlantSweep.sweep(world.level, new ChunkPos(0, 0));
        assertTrue(world.get(5, 66, 5).isAir());
    }

    @Test
    void bottomHalfWithoutTopHalfAndPlantWithoutGroundGo() {
        ChunkWorld world = ground();
        world.set(5, 65, 5, tall(DoubleBlockHalf.LOWER));
        world.set(-3, 65, 7, tall(DoubleBlockHalf.LOWER)); // neighbour chunk, ring
        world.set(8, 70, 8, tall(DoubleBlockHalf.LOWER)); // the ground below is gone
        world.set(8, 71, 8, tall(DoubleBlockHalf.UPPER));
        NovigenTallPlantSweep.sweep(world.level, new ChunkPos(0, 0));
        assertTrue(world.get(5, 65, 5).isAir());
        assertTrue(world.get(-3, 65, 7).isAir());
        assertTrue(world.get(8, 70, 8).isAir());
        assertTrue(world.get(8, 71, 8).isAir());
    }

    @Test
    void completePlantsStay() {
        ChunkWorld world = ground();
        world.set(5, 65, 5, tall(DoubleBlockHalf.LOWER));
        world.set(5, 66, 5, tall(DoubleBlockHalf.UPPER));
        world.set(15, 79, 3, tall(DoubleBlockHalf.LOWER)); // across a section border
        world.set(15, 80, 3, tall(DoubleBlockHalf.UPPER));
        world.set(15, 78, 3, Blocks.DIRT.defaultBlockState());
        NovigenTallPlantSweep.sweep(world.level, new ChunkPos(0, 0));
        assertEquals(tall(DoubleBlockHalf.LOWER), world.get(5, 65, 5));
        assertEquals(tall(DoubleBlockHalf.UPPER), world.get(5, 66, 5));
        assertEquals(tall(DoubleBlockHalf.LOWER), world.get(15, 79, 3));
        assertEquals(tall(DoubleBlockHalf.UPPER), world.get(15, 80, 3));
    }
}
